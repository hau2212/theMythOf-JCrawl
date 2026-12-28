package themythofcrawl.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

import themythofcrawl.core.Json;
import themythofcrawl.excel.Book;
import themythofcrawl.excel.BookRead;
import themythofcrawl.project.ProjectStore;

/**
 * V_16.25: the one file the client answers in. It is written again and again into itself, so a link to it stays good. The order is always the same:
 * read what the client has written, keep a copy, build the new one with every word of the client back in its place, see whether he has written
 * more in the meantime, write, read it again. When something is wrong in between, what was there before comes back.
 *
 * <p>Slow: never on the EDT.
 */
public final class SharedFile {
    /** What touches the file. A test puts its own in to break it off at every step. */
    public static class Disk {
        public boolean there(Path f) {
            return Files.isRegularFile(f);
        }

        /** Size and time: another one when it was written. */
        public String stamp(Path f) throws IOException {
            return Files.size(f) + " " + Files.getLastModifiedTime(f).toMillis();
        }

        public long changed(Path f) throws IOException {
            return Files.getLastModifiedTime(f).toMillis();
        }

        public void get(Path f, Path local) throws IOException {
            Files.createDirectories(local.getParent());
            try (InputStream in = Files.newInputStream(f)) {
                Files.copy(in, local, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        /** Into the same file: it is never deleted or moved, a link to it would be dead then. */
        public void put(Path local, Path f) throws IOException {
            try (FileChannel in = FileChannel.open(local, StandardOpenOption.READ); FileChannel out = FileChannel.open(f, StandardOpenOption.WRITE, StandardOpenOption.CREATE)) {
                long n = in.size(), at = 0;
                while (at < n) {
                    at += in.transferTo(at, n - at, out.position(at));
                }
                out.truncate(n);
                out.force(true);
            }
        }

        public List<Path> beside(Path f) throws IOException {
            List<Path> l = new ArrayList<>();
            Path dir = f.toAbsolutePath().getParent();
            if (dir != null && Files.isDirectory(dir)) {
                try (DirectoryStream<Path> s = Files.newDirectoryStream(dir)) {
                    s.forEach(l::add);
                } catch (java.nio.file.DirectoryIteratorException e) {
                    throw e.getCause();
                }
            }
            return l;
        }
    }

    /** Somebody has it open, or has written a moment ago. {@code who} "" = not known. {@code locked}: it cannot be written now whatever one wants. */
    public static final class Busy extends IOException {
        public final String who;
        public final boolean locked;

        Busy(String said, String who, boolean locked) {
            super(said);
            this.who = who;
            this.locked = locked;
        }
    }

    /** It is not where it was. */
    public static final class Gone extends IOException {
        Gone(Path f) {
            super("Không thấy file " + f);
        }
    }

    /** Somebody of the team has put in questions this machine does not know. */
    public static final class Unknown extends IOException {
        public final int count;

        Unknown(int count) {
            super("File có " + count + " câu do người khác trong nhóm thêm mà máy này chưa có. Đồng bộ nhóm rồi bấm lại.");
            this.count = count;
        }
    }

    public enum At {
        /** No file was made yet. */
        NONE, GONE, SAME, READ, BROKEN
    }

    /** @param changed when somebody wrote it last. @param open who has it open, null = nobody as far as one can see, "" = not known who. @param team written by somebody of the team */
    public record Seen(At at, Shared.Found found, long changed, String open, boolean team, String wrong) {
    }

    /** @param again how often the client wrote while the new one was built */
    public record Written(Path file, Asks.Plan plan, Shared.Found found, Path kept, int again) {
    }

    public static final String FOLDER = "chung", STATE = "chung.json", KEPT = "ban-luu", GIFTS = "anh-khach";
    private static final String NEXT = "dang-ghi.xlsx", NEXT_STATE = "dang-ghi.json", READ = "dang-doc.xlsx";
    /** So long after the client has saved he may still be writing. */
    public static final long QUIET = 5 * 60_000;
    private static final int KEEP = 20, TRIES = 5;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());

    public final Path dir;
    private final Disk disk;
    private volatile Shared now;
    /** Why {@link #now} could not be read, null = it could: nothing is written over the file of the client then. */
    private String broken;
    private final Map<String, String> stamps = new HashMap<>();
    private Shared.Found late;

    private SharedFile(Path dir, Disk disk) {
        this.dir = dir;
        this.disk = disk;
    }

    public static SharedFile of(ProjectStore store) {
        return of(store.dir().resolve("bao-cao").resolve("khach-hang").resolve(FOLDER), new Disk());
    }

    /** Whether that project has ever had one, without reading it. */
    public static boolean any(ProjectStore store) {
        return Files.exists(store.dir().resolve("bao-cao").resolve("khach-hang").resolve(FOLDER).resolve(STATE));
    }

    static SharedFile of(Path dir, Disk disk) {
        SharedFile f = new SharedFile(dir, disk);
        f.load();
        return f;
    }

    private void load() {
        Path f = dir.resolve(STATE);
        now = new Shared();
        now.id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        broken = null;
        if (Files.isRegularFile(f)) {
            try {
                now = Shared.of(Files.readString(f, StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException e) {
                broken = "Không đọc được " + f + ": " + e.getMessage();
            }
        }
    }

    /** What is known now. It is never changed, only replaced: any thread may read it. */
    public Shared state() {
        return now;
    }

    public boolean made() {
        return !now.path.isEmpty();
    }

    private void save(Shared s) {
        ProjectStore.write(dir.resolve(STATE), s.toJson().getBytes(StandardCharsets.UTF_8));
        now = s;
    }

    /** Changes something of it, and keeps that. */
    public synchronized void change(Consumer<Shared> f) throws IOException {
        sound();
        Shared s = now.copy();
        f.accept(s);
        save(s);
    }

    /** As it was: for "Hoàn tác". What was read since stays. */
    public synchronized void back(Shared was, Set<String> ids) throws IOException {
        sound();
        Shared s = now.copy(), w = was.copy();
        for (String id : ids) {
            Shared.Talk t = s.talks.get(id), o = w.talks.get(id);
            if (t == null || o == null) {
                continue;
            }
            t.taken = o.taken;
            t.moved = o.moved;
            t.erased = o.erased;
            if (t.answer.isBlank() || !ClientRead.same(t.answer, o.answer) && t.at <= o.at) {
                t.answer = o.answer;
                t.by = o.by;
                t.at = o.at;
            }
            t.others.clear();
            t.others.addAll(o.others);
        }
        for (Shared.Stray x : s.strays) {
            w.strays.stream().filter(y -> y.key.equals(x.key)).forEach(y -> {
                x.state = y.state;
                x.id = y.id;
            });
        }
        for (Shared.Gift x : s.gifts) {
            w.gifts.stream().filter(y -> y.sha.equals(x.sha)).forEach(y -> {
                x.state = y.state;
                x.id = y.id;
            });
        }
        save(s);
    }

    private void sound() throws IOException {
        if (broken != null) {
            throw new IOException(broken);
        }
    }

    public byte[] gift(String file) {
        try {
            return Files.readAllBytes(dir.resolve(GIFTS).resolve(file));
        } catch (IOException e) {
            return null;
        }
    }

    private void keep(String file, byte[] b) {
        ProjectStore.write(dir.resolve(GIFTS).resolve(file), b);
    }

    private static String sha(Path f) throws IOException {
        try (InputStream in = Files.newInputStream(f)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0;) {
                d.update(b, 0, n);
            }
            return HexFormat.of().formatHex(d.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ reading
    /** Takes in what the client has written since. {@code all}: also when the file looks as it did. */
    public synchronized Seen look(boolean all) throws IOException {
        sound();
        finish();
        if (now.path.isEmpty()) {
            return new Seen(At.NONE, late(null), 0, null, false, "");
        }
        Path f = Path.of(now.path);
        if (!disk.there(f)) {
            return new Seen(At.GONE, late(null), 0, null, false, "Không thấy file ở " + f.getParent());
        }
        Shared.Found others = copies(f);
        try {
            String stamp = disk.stamp(f);
            long changed = disk.changed(f);
            String open = open(f);
            if (!all && stamp.equals(stamps.get(f.toString()))) {
                return new Seen(others == null ? At.SAME : At.READ, late(others), changed, open, false, "");
            }
            Path local = dir.resolve(READ);
            disk.get(f, local);
            int turn = now.turn;
            Shared.Found found;
            try {
                found = learn(local, sha(local), changed);
            } catch (Stranger e) {
                return new Seen(At.BROKEN, late(others), changed, open, false, e.getMessage());
            } catch (IOException e) {                                                      // half of it has arrived
                return new Seen(At.BROKEN, late(others), changed, open, false, "Chưa đọc được file, JCrawl sẽ tự đọc lại sau: " + said(e));
            } finally {
                Files.deleteIfExists(local);
            }
            stamps.put(f.toString(), stamp);
            Shared.Found both = both(both(others, found), late(null));
            return new Seen(both == null || both.nothing() && both.missing().isEmpty() ? At.SAME : At.READ, both, changed, open, now.turn > turn, "");
        } catch (NoSuchFileException e) {
            return new Seen(At.GONE, late(others), 0, null, false, "Không thấy file ở " + f.getParent());
        }
    }

    /** What an update has read by the way and nobody has been told of. */
    private Shared.Found late(Shared.Found also) {
        Shared.Found f = both(late, also);
        late = null;
        return f;
    }

    private static Shared.Found both(Shared.Found a, Shared.Found b) {
        if (a == null || b == null) {
            return a == null ? b : a;
        }
        Set<String> ids = new java.util.LinkedHashSet<>(a.answers()), missing = new java.util.LinkedHashSet<>(b.missing());
        ids.addAll(b.answers());
        List<Shared.Stray> strays = new ArrayList<>(a.strays());
        strays.addAll(b.strays());
        List<Shared.Gift> gifts = new ArrayList<>(a.gifts());
        gifts.addAll(b.gifts());
        return new Shared.Found(ids, strays, gifts, missing);
    }

    static String said(Throwable e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    /** The file is of another project, or no file of this kind. */
    public static final class Stranger extends IOException {
        Stranger(String s) {
            super(s);
        }
    }

    /** The file itself, already copied here. Null = it is as JCrawl left it. */
    private Shared.Found learn(Path local, String sha, long changed) throws IOException {
        if (sha.equals(now.sha)) {
            return null;
        }
        BookRead b = BookRead.of(local);
        Shared s = now.copy();
        ClientRead r = ClientRead.of(b, s.ours(b.pics));
        String[] tag = Shared.tag(b.tag);
        if (tag != null && !tag[0].equals(s.id)) {
            throw new Stranger("File này là file hỏi đáp của dự án khác. Chọn lại file.");
        }
        if (tag == null && r.answers.isEmpty()) {
            throw new Stranger("File này không có câu hỏi nào của JCrawl. Có thể ai đó đã thay bằng file khác.");
        }
        int turn = tag == null ? s.turn : Integer.parseInt(tag[1]);
        boolean team = turn > s.turn;
        if (team) {
            s.newer(r, turn);
        }
        Shared.Found f = s.learn(r, turn < s.turn ? Shared.From.COPY : Shared.From.FILE, "", System.currentTimeMillis(), this::keep);
        s.seen = team ? s.seen : Math.max(s.seen, turn);
        s.clientAt = team || f.nothing() ? s.clientAt : changed;
        s.sha = sha;                                                                      // read as far as this
        save(s);
        return f;
    }

    /** What OneDrive or somebody else has put beside it: another file with the same questions. Null = nothing new. */
    private Shared.Found copies(Path f) {
        Shared.Found all = null;
        List<Path> beside;
        try {
            beside = disk.beside(f);
        } catch (IOException e) {
            return null;
        }
        for (Path p : beside) {
            String name = p.getFileName().toString();
            if (!name.toLowerCase(Locale.ROOT).endsWith(".xlsx") || name.startsWith("~$") || p.toAbsolutePath().normalize().equals(f.toAbsolutePath().normalize()) || !disk.there(p)) {
                continue;
            }
            try {
                String stamp = disk.stamp(p);
                if (stamp.equals(stamps.get(p.toString()))) {
                    continue;
                }
                String[] tag = Shared.tag(themythofcrawl.excel.Xlsx.readTag(p));
                stamps.put(p.toString(), stamp);
                if (tag != null && tag[0].equals(now.id)) {
                    all = both(all, copy(p));
                }
            } catch (IOException | RuntimeException e) {
                // another time, when it is whole
            }
        }
        return all;
    }

    /** A file that came back by mail, or a copy. Null = it was read before. */
    public synchronized Shared.Found copy(Path p) throws IOException {
        sound();
        Path local = dir.resolve("dang-doc-ban-sao.xlsx");
        try {
            disk.get(p, local);
            String sha = sha(local).substring(0, 24);
            if (now.copies.contains(sha)) {
                return null;
            }
            BookRead b = BookRead.of(local);
            Shared s = now.copy();
            ClientRead r = ClientRead.of(b, s.ours(b.pics));
            String[] tag = Shared.tag(b.tag);
            if (tag != null && !tag[0].equals(s.id)) {
                throw new Stranger("File này là file hỏi đáp của dự án khác.");
            }
            if (r.answers.keySet().stream().noneMatch(s.talks::containsKey)) {
                throw new Stranger("Trong file này không có câu hỏi nào của dự án.");
            }
            Shared.Found f = s.learn(r, Shared.From.COPY, p.getFileName().toString(), System.currentTimeMillis(), this::keep);
            s.seen = tag == null ? s.seen : Math.max(s.seen, Math.min(s.turn, Integer.parseInt(tag[1])));
            s.clientAt = f.nothing() ? s.clientAt : System.currentTimeMillis();
            s.copies.add(sha);
            save(s);
            return f;
        } finally {
            Files.deleteIfExists(local);
        }
    }

    /** Is it a file with questions of this project, whatever its name is? */
    public boolean mine(Path p) {
        try {
            String[] tag = Shared.tag(themythofcrawl.excel.Xlsx.readTag(p));
            return tag != null && tag[0].equals(now.id);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The file lies somewhere else now, or somebody of the team has made it: from now on it is this one.
     *
     * @throws Stranger when it is no file of this project
     */
    public synchronized Seen adopt(Path p) throws IOException {
        sound();
        String[] tag = Shared.tag(themythofcrawl.excel.Xlsx.readTag(p));
        Shared s = now.copy();
        if (tag == null || !tag[0].equals(s.id)) {
            if (tag == null || s.turn > 0) {
                throw new Stranger(tag == null ? "File này không phải file hỏi đáp do JCrawl tạo." : "File này là file hỏi đáp của dự án khác.");
            }
            s.id = tag[0];                                                                    // made on another machine of the team
        }
        s.path = p.toAbsolutePath().normalize().toString();
        s.sha = "";
        save(s);
        stamps.clear();
        return look(true);
    }

    // ------------------------------------------------------------------ who has it open
    /** Null = nobody as far as one can see here. A browser leaves no trace beside the file. */
    private String open(Path f) {
        String name = f.getFileName().toString();
        for (String n : new String[] {"~$" + name, "~$" + (name.length() > 2 ? name.substring(2) : name), ".~lock." + name + "#"}) {
            Path p = f.resolveSibling(n);
            if (!disk.there(p)) {
                continue;
            }
            try {
                byte[] b = Files.readAllBytes(p);
                if (n.startsWith(".")) {
                    String[] w = new String(b, StandardCharsets.UTF_8).split(",");
                    return w.length > 1 ? w[1].strip().isEmpty() ? w[0].strip() : w[1].strip() : "";
                }
                int k = b.length == 0 ? 0 : b[0];
                return k > 0 && k < b.length && k < 55 ? new String(b, 1, k, StandardCharsets.ISO_8859_1).strip() : "";
            } catch (IOException | RuntimeException e) {
                return "";                                                                    // Excel lets nobody read it
            }
        }
        return null;
    }

    private void quiet(Path f, boolean anyway) throws IOException {
        String who = open(f);
        if (who != null && !anyway) {
            throw new Busy((who.isEmpty() ? "Có người" : who) + " đang mở file", who, false);
        }
        long since = System.currentTimeMillis() - disk.changed(f);                           // below 0: the clock of the other machine is ahead
        if (!anyway && !stamp(f).equals(wroteStamp) && Math.abs(since) < QUIET && disk.changed(f) > now.wroteAt + 2_000) {
            throw new Busy("File vừa đổi " + (since < 90_000 ? "một phút trước" : since / 60_000 + " phút trước") + ", khách có thể đang ghi", "", false);
        }
    }

    private String wroteStamp = "";

    private String stamp(Path f) {
        try {
            return disk.stamp(f);
        } catch (IOException e) {
            return "?";
        }
    }

    // ------------------------------------------------------------------ writing
    /**
     * Writes the file anew.
     *
     * @param to     where; null = where it is
     * @param plan   made from what is known at that moment: it is asked again when the client has written something in between
     * @param anyway also when somebody seems to be writing
     * @param say    which step it is at
     */
    public synchronized Written write(Path to, Function<Shared, Asks.Plan> plan, String by, boolean anyway, Consumer<String> say, BooleanSupplier stop) throws IOException {
        sound();
        finish();
        Path f = to != null ? to.toAbsolutePath().normalize() : now.path.isEmpty() ? null : Path.of(now.path);
        if (f == null) {
            throw new IOException("Chưa chọn chỗ để file");
        }
        if (f.getParent() == null || !Files.isDirectory(f.getParent())) {
            throw new Gone(f.getParent() == null ? f : f.getParent());
        }
        Path next = dir.resolve(NEXT), old = dir.resolve(READ);
        Shared.Found found = null;
        try {
            Path last = now.path.isEmpty() ? null : Path.of(now.path);
            if (last != null && !last.equals(f) && disk.there(last)) {                   // a new file every time: what is in the last one is read first
                look(false);
            }
            for (int again = 0; again < TRIES; again++) {
                String was = "";
                Set<String> strangers = new HashSet<>();
                if (disk.there(f)) {
                    say.accept("Đang đọc file khách");
                    quiet(f, anyway);
                    disk.get(f, old);
                    was = sha(old);
                    found = both(found, learn(old, was, disk.changed(f)));
                    strangers = new HashSet<>(now.talks.values().stream().filter(t -> t.in && t.question.isEmpty()).map(t -> t.id).toList());
                }
                stop(stop);
                say.accept("Đang dựng file mới");
                Shared s = now.copy();
                Asks.Plan p = plan.apply(s);
                strangers.removeAll(p.signs().keySet());
                strangers.removeAll(p.content().over().stream().map(Quest.Over::id).toList());
                if (!strangers.isEmpty()) {
                    throw new Unknown(strangers.size());
                }
                s.turn++;
                Book b = ClientBook.of(p.content());
                Files.createDirectories(dir);
                try (OutputStream o = Files.newOutputStream(next)) {
                    b.write(o, p.content().project(), "JCrawl", s.tag());
                }
                stop(stop);
                say.accept("Đang kiểm lại file mới");
                settle(s, p, next);
                String sha = sha(next);
                s.path = f.toString();
                s.name = f.getFileName().toString();
                s.layout = p.content().layout();
                s.lang = p.content().lang();
                s.sha = sha;
                s.wroteAt = System.currentTimeMillis();
                Path kept = was.isEmpty() ? null : keep(old);
                List<String> waits = s.talks.values().stream().filter(t -> t.news() != Shared.New.NONE).map(t -> t.id).toList();
                s.updates.add(new Shared.Update(s.turn, s.wroteAt, by, f.toString(), kept == null ? "" : kept.getFileName().toString(), p.asked(), p.fresh().size(), p.content().over().size(), waits));
                ProjectStore.write(dir.resolve(KEPT).resolve("lan-" + s.turn + ".json"), Asks.kept(p.content()).getBytes(StandardCharsets.UTF_8));
                ProjectStore.write(dir.resolve(NEXT_STATE), Json.write(Map.of("was", was, "is", sha, "state", s.toJson())).getBytes(StandardCharsets.UTF_8));
                stop(stop);
                if (!was.isEmpty() ? !disk.there(f) || !was.equals(now(f)) : disk.there(f)) {
                    Files.deleteIfExists(dir.resolve(NEXT_STATE));
                    continue;                                                            // the client has saved in the meantime: from the start
                }
                say.accept("Đang ghi vào file");
                put(next, f, sha, was, kept);
                save(s);
                Files.deleteIfExists(dir.resolve(NEXT_STATE));
                wroteStamp = stamp(f);
                stamps.put(f.toString(), wroteStamp);
                tidy();
                late = both(late, found);
                return new Written(f, p, found, kept, again);
            }
            throw new Busy("Khách đang ghi liên tục, chưa chen vào được", "", false);
        } finally {
            if (!Files.exists(dir.resolve(NEXT_STATE))) {
                Files.deleteIfExists(next);
            }
            Files.deleteIfExists(old);
        }
    }

    private static void stop(BooleanSupplier s) {
        if (s.getAsBoolean()) {
            throw new java.util.concurrent.CancellationException();
        }
    }

    private String now(Path f) throws IOException {
        Path local = dir.resolve("dang-so.xlsx");
        try {
            disk.get(f, local);
            return sha(local);
        } finally {
            Files.deleteIfExists(local);
        }
    }

    /** Reads what was built before anybody else gets it: every question, every word, every picture. Then {@code s} knows what stands in the file. */
    private static void settle(Shared s, Asks.Plan p, Path file) throws IOException {
        BookRead b = BookRead.of(file);
        Map<String, String> cells = new LinkedHashMap<>();
        Set<String> theirs = new HashSet<>();
        for (Quest q : p.content().asks()) {
            cells.put(q.id(), q.answer());
            theirs.add(ClientRead.plain(q.answer()));
            theirs.add(ClientRead.plain(q.by()));
        }
        theirs.remove("");
        List<String> words = new ArrayList<>(ClientBook.sayings(p.content()));
        for (BookRead.Page x : b.pages) {
            for (int r = 0; r < x.rows().size(); r++) {
                for (int c = 0; c < x.rows().get(r).size(); c++) {
                    String t = x.at(r, c);
                    if (!t.isBlank() && !theirs.contains(ClientRead.plain(t))) {
                        words.add(t);
                    }
                }
            }
        }
        s.wrote(words);
        b.pics.forEach(x -> s.placed(x.name(), x.data()));
        ClientRead r = ClientRead.of(b, s.ours(b.pics));
        Set<String> names = new HashSet<>();
        for (Quest q : p.content().asks()) {
            ClientRead.Answer a = r.answers.get(q.id());
            if (a == null || !a.text().equals(q.answer().replace("\r\n", "\n").replace('\r', '\n')) || !a.by().equals(q.by().strip())) {
                throw new IOException("File vừa dựng thiếu chữ ở câu " + q.no() + ". Chưa ghi gì vào file của khách.");
            }
            for (int i = 1; i <= q.pics().size(); i++) {
                names.add(q.id() + ":" + i);
            }
            for (int i = 1; i <= q.theirs().size(); i++) {
                names.add(q.id() + ":" + ClientBook.THEIRS + ":" + i);
            }
        }
        names.removeAll(r.pictures);
        if (!names.isEmpty() || !r.gifts.isEmpty() || r.answers.size() != p.content().asks().size()) {
            throw new IOException("File vừa dựng thiếu " + names.size() + " ảnh. Chưa ghi gì vào file của khách.");
        }
        s.written(cells);
        for (Quest q : p.content().asks()) {
            Shared.Talk t = s.talk(q.id());
            String sign = p.signs().getOrDefault(q.id(), "");
            if (t.since == 0) {
                t.since = s.turn;
            } else if (!t.sign.equals(sign) && !sign.isEmpty()) {
                t.changed = Asks.asked(t.sign).equals(Asks.asked(sign)) ? t.changed : s.turn;
                t.told = Asks.told(t.sign).equals(Asks.told(sign)) ? t.told : s.turn;
            }
            t.no = q.no();
            t.question = q.question();
            t.sign = sign;
        }
        s.put.clear();
        s.put.putAll(p.gifts());
    }

    private void put(Path next, Path f, String sha, String was, Path kept) throws IOException {
        IOException wrong = null;
        try {
            disk.put(next, f);
            if (sha.equals(now(f))) {
                return;
            }
            wrong = new IOException("Ghi xong đọc lại thì không khớp");
        } catch (IOException | RuntimeException e) {
            wrong = e instanceof IOException i ? i : new IOException(said(e), e);
        }
        String is = "?";
        try {
            is = disk.there(f) ? now(f) : "";
        } catch (IOException e) {
            // it cannot even be read
        }
        if (is.equals(was)) {                                                             // nothing has happened to it
            Files.deleteIfExists(dir.resolve(NEXT_STATE));
            if (locked(wrong)) {
                String who = open(f);
                throw new Busy((who == null || who.isEmpty() ? "Excel" : who) + " đang giữ file, chưa ghi được. Đóng file rồi bấm lại.", who == null ? "" : who, true);
            }
            throw new IOException("Chưa ghi được: " + said(wrong) + ". File của khách còn nguyên.", wrong);
        }
        try {
            if (kept != null) {
                disk.put(kept, f);
                if (was.equals(now(f))) {
                    Files.deleteIfExists(dir.resolve(NEXT_STATE));
                    throw new Back("Chưa ghi được: " + said(wrong) + ". Đã trả lại file như trước khi ghi.", wrong);
                }
            } else {
                Files.deleteIfExists(f);                                                  // it was not there before
                Files.deleteIfExists(dir.resolve(NEXT_STATE));
                throw new Back("Chưa ghi được: " + said(wrong), wrong);
            }
        } catch (Back e) {
            throw e;
        } catch (IOException e) {
            wrong.addSuppressed(e);
        }
        throw new IOException("File của khách đang ghi dở: " + said(wrong) + ". JCrawl sẽ tự ghi lại khi đọc được file." + (kept == null ? "" : " Bản trước khi ghi nằm ở " + kept), wrong);
    }

    private static final class Back extends IOException {
        Back(String s, Throwable why) {
            super(s, why);
        }
    }

    private static boolean locked(IOException e) {
        String s = said(e).toLowerCase(Locale.ROOT);
        return e instanceof java.nio.file.AccessDeniedException || e instanceof FileSystemException && (s.contains("another process") || s.contains("being used") || s.contains("tiến trình khác"));
    }

    /** Burp was closed, or the disk was full, while the file was being written. */
    private void finish() throws IOException {
        Path note = dir.resolve(NEXT_STATE), next = dir.resolve(NEXT);
        if (!Files.isRegularFile(note)) {
            return;
        }
        Map<String, Object> m = Json.parseObject(Files.readString(note, StandardCharsets.UTF_8));
        Shared s;
        try {
            s = Shared.of(Json.str(m, "state", ""));
        } catch (RuntimeException e) {                                                    // not even this was written: the file was not touched
            Files.deleteIfExists(note);
            Files.deleteIfExists(next);
            return;
        }
        Path f = Path.of(s.path);
        String is = disk.there(f) ? now(f) : "", was = Json.str(m, "was", ""), sha = Json.str(m, "is", "");
        boolean done = is.equals(sha);
        if (!done && !is.equals(was)) {
            Path local = dir.resolve(READ);
            try {
                disk.get(f, local);
                String[] tag = Shared.tag(BookRead.of(local).tag);
                done = tag != null && Integer.parseInt(tag[1]) >= s.turn;                 // the client has gone on in the new one; else in the old one
            } catch (IOException e) {
                if (!Files.isRegularFile(next) || !sha.equals(sha(next))) {
                    throw new IOException("File của khách bị ghi dở ở lần trước. Mở thư mục bản lưu để lấy bản gần nhất: " + dir.resolve(KEPT), e);
                }
                disk.put(next, f);
                if (!sha.equals(now(f))) {
                    throw new IOException("File của khách bị ghi dở ở lần trước và chưa ghi lại được", e);
                }
                done = true;
            } finally {
                Files.deleteIfExists(local);
            }
        }
        if (done) {
            save(s);
        }
        Files.deleteIfExists(note);
        Files.deleteIfExists(next);
    }

    // ------------------------------------------------------------------ copies of what was there
    private Path keep(Path local) throws IOException {
        Path to = dir.resolve(KEPT).resolve("lan-" + now.turn + "_" + TIME.format(Instant.now()) + ".xlsx");
        Files.createDirectories(to.getParent());
        Files.copy(local, to, StandardCopyOption.REPLACE_EXISTING);
        return to;
    }

    /** The last ones stay, and every one with an answer nobody has taken yet. */
    private void tidy() {
        Shared s = now;
        List<Shared.Update> u = s.updates.stream().filter(x -> !x.kept().isEmpty()).sorted(Comparator.comparingInt(Shared.Update::turn).reversed()).toList();
        for (int i = KEEP; i < u.size(); i++) {
            Shared.Update x = u.get(i);
            if (x.waits().stream().noneMatch(id -> s.talks.containsKey(id) && s.talks.get(id).news() != Shared.New.NONE)) {
                try {
                    Files.deleteIfExists(dir.resolve(KEPT).resolve(x.kept()));
                    Files.deleteIfExists(dir.resolve(KEPT).resolve("lan-" + x.turn() + ".json"));
                } catch (IOException e) {
                    // next time
                }
            }
        }
    }

    /** What was asked in that update, null = it is not kept any more. */
    public String asked(int turn) {
        try {
            return Files.readString(dir.resolve(KEPT).resolve("lan-" + turn + ".json"), StandardCharsets.UTF_8);
        } catch (IOException | UncheckedIOException e) {
            return null;
        }
    }

    /** The file as it was before that update, null = there was none or it is not kept any more. */
    public Path kept(Shared.Update u) {
        Path f = u.kept().isEmpty() ? null : dir.resolve(KEPT).resolve(u.kept());
        return f != null && Files.isRegularFile(f) ? f : null;
    }
}
