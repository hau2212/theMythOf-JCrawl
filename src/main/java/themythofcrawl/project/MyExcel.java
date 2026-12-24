package themythofcrawl.project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.stream.Stream;

import themythofcrawl.core.AppVersion;
import themythofcrawl.core.Json;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.XlsxText;

/**
 * "File tổng" ({@code excel/BangLamViec.xlsx}): the whole project in one workbook, written again whenever something changed. V_16.18
 * (Q6): what the user types into it is found and offered to the project; until that is decided the file is not written over, and a copy
 * of what was typed is always kept in {@code excel/ban-sua-tay}. Used on the sync thread and from background threads, never on the EDT.
 */
public final class MyExcel {
    /** @param file what the file was when it was read, see {@link #accept} */
    public record Hand(String file, long at, List<HandEdits.Cell> cells) {
    }

    /** {@code size}, {@code time}: to see at a glance that nobody touched it. */
    private record Seen(String sha, long size, long time) {
    }

    private static final String TAG = "jcrawl-excel-cua-toi:";
    private static final long BETWEEN_MS = 15_000, LOCK_MS = 24 * 3_600_000L, KEEP_MS = 48 * 3_600_000L;
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm");

    private final ProjectStore store;
    private final BiFunction<ProjectData.QaRef, String, byte[]> pictures;
    private final Consumer<String> say;

    /** The file as JCrawl wrote it or has read it last. */
    private Seen seen;
    private String wrote = "", signature = "", decided = "";
    /** The file has something that is not from JCrawl, and the user has decided about it. */
    private boolean again;
    /** A sheet for one's own notes has changed: the words go into the next file, the colours do not. */
    private boolean typed;
    private int bad;
    private long lastMs;
    private volatile Hand hand;
    private volatile String note = "";

    MyExcel(ProjectStore store, BiFunction<ProjectData.QaRef, String, byte[]> pictures, Consumer<String> say) {
        this.store = store;
        this.pictures = pictures;
        this.say = say;
        try {
            Path f = state();
            if (Files.isRegularFile(f)) {
                Map<String, Object> m = Json.parseObject(Files.readString(f));
                wrote = Json.str(m, "base", "");
                signature = Json.str(m, "signature", "");
                decided = Json.str(m, "decided", "");
                seen = new Seen(Json.str(m, "sha", ""), Json.num(m, "size", -1), Json.num(m, "time", -1));
                again = !decided.isEmpty() && decided.equals(seen.sha);
                typed = Json.bool(m, "typed", false);
            }
        } catch (IOException | RuntimeException e) {
            seen = null;                                              // the file is compared by its tag then
        }
    }

    /** What the user typed and has not decided about, null = nothing. */
    public Hand hand() {
        return hand;
    }

    /** Where the file stands, for the user. */
    public String note() {
        return note;
    }

    private Path dir() {
        return store.folder(ProjectStore.SYNC, "excel-goc");
    }

    private Path state() {
        return dir().resolve("dang-co.json");
    }

    // ------------------------------------------------------------------ one turn
    /** Looks at the file and writes it when the project has changed. @param now what tells one state of the project from another */
    synchronized void turn(ProjectData d, String now) {
        Path f = store.mirrorFile();
        try {
            if (Files.isRegularFile(f)) {
                look(f);
            } else {
                hand = null;
                again = true;
            }
            if (hand != null) {
                if (HandEdits.changes(hand.cells(), d).isEmpty()) {
                    hand = null;                                      // the project says all of it by now
                } else {
                    note = "Có chỗ bạn sửa tay nên JCrawl chưa ghi đè";
                    return;
                }
            }
            String want = now + "|" + AppVersion.NAME;
            if (!again && want.equals(signature)) {
                return;
            }
            if (openElsewhere(f)) {
                note = "File đang mở trong Excel. Đóng lại thì JCrawl ghi tiếp";
            } else if (bad == 0 && System.currentTimeMillis() - lastMs >= BETWEEN_MS) {
                write(f, d, want);
            }
        } catch (IOException | RuntimeException e) {
            note = "Chưa ghi được, có thể file đang mở trong Excel. JCrawl sẽ thử lại";
        }
    }

    /** The user wants to see it: the next turn does not wait until some time has passed since the last one. */
    synchronized void soon() {
        lastMs = 0;
    }

    /** Now, without waiting for the next turn. Reads the file when it has changed. */
    public synchronized Hand look() throws IOException {
        Path f = store.mirrorFile();
        if (Files.isRegularFile(f)) {
            look(f);
        } else {
            hand = null;
        }
        return hand;
    }

    private void look(Path f) throws IOException {
        long size = Files.size(f), time = Files.getLastModifiedTime(f).toMillis();
        if (seen != null && seen.size == size && seen.time == time && bad == 0) {
            return;
        }
        String sha = sha(f);
        if (seen != null && seen.sha.equals(sha) && bad == 0) {
            seen = new Seen(sha, size, time);                         // copied back, or only touched
            return;
        }
        if (sha.equals(decided)) {
            hand = null;
            known(sha, size, time);
            again = true;
            return;
        }
        HandEdits.Found found;
        try {
            HandEdits.Base base = base(Xlsx.readTag(f));
            if (base == null) {                                       // written before V_16.18: nobody knows what was typed
                keep(f);
                decided = sha;
                known(sha, size, time);
                again = true;
                return;
            }
            found = HandEdits.compare(base, f);
        } catch (IOException | RuntimeException e) {
            if (++bad < 3) {                                          // perhaps it is just being saved
                note = "Chưa đọc được file, JCrawl sẽ thử lại";
                return;
            }
            Path copy = keep(f);
            say.accept("Không đọc được file tổng nên JCrawl ghi lại file. Bản cũ giữ ở " + copy.getParent().getFileName() + "/" + copy.getFileName());
            decided = sha;
            hand = null;
            known(sha, size, time);
            again = true;
            return;
        }
        if (Files.size(f) != size || Files.getLastModifiedTime(f).toMillis() != time) {
            bad = 0;
            return;                                                   // saved once more in the meantime: next time
        }
        if (!found.own().isEmpty()) {
            notes(found.own());
            typed = true;
        }
        hand = found.cells().isEmpty() ? null : new Hand(sha, System.currentTimeMillis(), found.cells());
        known(sha, size, time);
    }

    private void known(String sha, long size, long time) throws IOException {
        bad = 0;
        seen = new Seen(sha, size, time);
        save();
    }

    private void write(Path f, ProjectData d, String want) throws IOException {
        List<ProjectWorkbook.Table> tables = own(ProjectWorkbook.tables(d, store.config().sheets, ProjectWorkbook.Options.internal(d).withLog(store.logTail(300)).withRemote(pictures)));
        long now = System.currentTimeMillis();
        String id = String.format("%013d", now);
        Path base = dir().resolve(id + ".gz");
        byte[] x = Xlsx.withTag(ProjectWorkbook.xlsx(tables), TAG + id);
        ProjectStore.write(base, HandEdits.Base.of(id, tables).bytes());
        try {
            Seen s = seen;
            if (s != null && Files.isRegularFile(f) && (Files.size(f) != s.size || Files.getLastModifiedTime(f).toMillis() != s.time)) {
                Files.deleteIfExists(base);
                return;                                               // the user has saved it since it was looked at
            }
            if (typed && Files.isRegularFile(f)) {
                keep(f);
            }
            ProjectStore.write(f, x);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(base);
            throw e;
        }
        wrote = id;
        signature = want;
        decided = "";
        again = false;
        typed = false;
        lastMs = now;
        note = "Ghi lúc " + ProjectStore.time(now);
        known(sha(x), Files.size(f), Files.getLastModifiedTime(f).toMillis());
        prune(now);
    }

    private void save() throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("base", wrote);
        m.put("signature", signature);
        m.put("decided", decided);
        m.put("typed", typed);
        m.put("sha", hand == null ? seen.sha : "");                   // not decided: after a restart it is compared once more
        m.put("size", hand == null ? seen.size : -1);
        m.put("time", hand == null ? seen.time : -1);
        ProjectStore.write(state(), Json.write(m).getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ what was written before
    /**
     * What JCrawl had written when the user opened the file: it may have been written again while it was open. Not kept any more: the one
     * before it, never one after it, as what JCrawl wrote in between would look like typed by hand.
     */
    private HandEdits.Base base(String tag) throws IOException {
        String id = tag.startsWith(TAG) ? tag.substring(TAG.length()) : wrote;
        Path best = null;
        for (Path p : bases()) {
            best = !id.isEmpty() && name(p).compareTo(id) <= 0 ? p : best;
        }
        return best == null ? null : HandEdits.Base.read(Files.readAllBytes(best));
    }

    private static String name(Path p) {
        return p.getFileName().toString().replace(".gz", "");
    }

    /** The oldest first. */
    private List<Path> bases() throws IOException {
        try (Stream<Path> s = Files.list(dir())) {
            return s.filter(p -> p.getFileName().toString().matches("\\d{13}\\.gz")).sorted(Comparator.comparing(MyExcel::name)).toList();
        }
    }

    /** The newest ones, and one for each hour of two days. */
    private void prune(long now) throws IOException {
        List<Path> l = bases();
        long hour = -1;
        for (int i = 0; i < l.size() - 5; i++) {
            long at = Long.parseLong(name(l.get(i)));
            if (now - at > KEEP_MS || at / 3_600_000 == hour) {
                Files.deleteIfExists(l.get(i));
            }
            hour = at / 3_600_000;
        }
    }

    // ------------------------------------------------------------------ the user has decided
    /**
     * The file may be written over; a copy of it is kept first.
     *
     * @return the copy, null = the file has changed since: what is in it has to be looked at again
     */
    public synchronized Path accept(Hand of) throws IOException {
        Path f = store.mirrorFile();
        if (!Files.isRegularFile(f) || !sha(f).equals(of.file())) {
            hand = null;
            return null;
        }
        Path copy = keep(f);
        decided = of.file();
        again = true;
        lastMs = 0;
        hand = null;
        known(of.file(), Files.size(f), Files.getLastModifiedTime(f).toMillis());
        return copy;
    }

    private Path keep(Path f) throws IOException {
        Path in = store.folder("excel", "ban-sua-tay");
        String at = AT.format(LocalDateTime.now()), name = f.getFileName().toString().replace(".xlsx", "");
        Path to = in.resolve(name + "_" + at + ".xlsx");
        for (int i = 2; Files.exists(to); i++) {
            to = in.resolve(name + "_" + at + "-" + i + ".xlsx");
        }
        Files.copy(f, to, StandardCopyOption.COPY_ATTRIBUTES);
        return to;
    }

    /** Excel and LibreOffice put a small file next to one that is open. One left behind by a crash does not count for ever. */
    private static boolean openElsewhere(Path f) {
        for (String n : List.of("~$" + f.getFileName(), ".~lock." + f.getFileName() + "#")) {
            try {
                Path p = f.resolveSibling(n);
                if (Files.exists(p) && System.currentTimeMillis() - Files.getLastModifiedTime(p).toMillis() < LOCK_MS) {
                    return true;
                }
            } catch (IOException e) {
                return true;
            }
        }
        return false;
    }

    private static String sha(Path f) throws IOException {
        return sha(Files.readAllBytes(f));
    }

    private static String sha(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);                       // every Java has it
        }
    }

    // ------------------------------------------------------------------ the sheets for one's own notes
    private Path notesFile() {
        return dir().resolve("sheet-ghi-tay.json");
    }

    /** What stands in a sheet of the kind "Trống" is from the user: it goes into the next file as it is. */
    private void notes(Map<Integer, List<List<Object>>> own) throws IOException {
        List<SheetDef> defs = blanks();
        Map<String, Object> all = kept();
        own.forEach((i, rows) -> {
            if (i < defs.size()) {
                List<Object> l = new ArrayList<>();
                rows.forEach(r -> l.add(r.stream().map(MyExcel::pack).toList()));
                all.put(defs.get(i).id(), l);
            }
        });
        ProjectStore.write(notesFile(), Json.write(all).getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, Object> kept() throws IOException {
        return Files.isRegularFile(notesFile()) ? Json.parseObject(Files.readString(notesFile())) : new LinkedHashMap<>();
    }

    private List<SheetDef> blanks() {
        return store.config().sheets.stream().filter(s -> s.enabled() && s.type() == SheetDef.Type.BLANK).toList();
    }

    private List<ProjectWorkbook.Table> own(List<ProjectWorkbook.Table> tables) throws IOException {
        List<SheetDef> defs = blanks();
        Map<String, Object> all = defs.isEmpty() ? Map.of() : kept();
        List<ProjectWorkbook.Table> out = new ArrayList<>(tables);
        int n = 0;
        for (int i = 0; i < out.size(); i++) {
            ProjectWorkbook.Table t = out.get(i);
            if (t.type() != SheetDef.Type.BLANK || n >= defs.size()) {
                continue;
            }
            if (all.get(defs.get(n++).id()) instanceof List<?> l) {
                List<List<Object>> rows = new ArrayList<>();
                l.forEach(r -> rows.add(new ArrayList<>(((List<?>) r).stream().map(MyExcel::unpack).toList())));
                out.set(i, new ProjectWorkbook.Table(t.name(), t.type(), t.header(), rows, t.widths(), t.hidden(), t.pictures(), t.chart(), t.headerRow(), t.heights(), t.editable(), t.cols()));
            }
        }
        return out;
    }

    private static Object pack(Object v) {
        if (v instanceof XlsxText.Calc c && !c.expr().isEmpty()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("f", c.expr());
            m.put("v", pack(c.value()));
            return m;
        }
        return v instanceof Long || v instanceof Double ? v : XlsxText.say(v);
    }

    private static Object unpack(Object v) {
        return v instanceof Map<?, ?> m ? Xlsx.Formula.of(String.valueOf(m.get("f")), m.get("v")) : v;
    }
}
