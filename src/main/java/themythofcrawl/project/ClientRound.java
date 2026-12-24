package themythofcrawl.project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.Labels;

/**
 * V_11.4 client rounds: "Gửi khách hàng" writes the report twice into bao-cao/khach-hang/vong-N_date/ - goc/ (kept,
 * never shared) and chia-se/ (the copy shared with the client, who may write in it). "Nhập phản hồi" compares the two
 * and lists every change the client made (answers, statuses, notes, new rows, pasted screenshots) for the PIC to
 * accept one by one. The original is never touched, so nothing the client deletes or overwrites is lost.
 */
public final class ClientRound {
    public static final String ORIGINAL = "goc";
    public static final String SHARED = "chia-se";
    static final String INFO = "vong.json", TAKEN = "da-nhan.json";

    private ClientRound() {
    }

    public record Sent(Path dir, Path original, Path shared) {
    }

    public static Sent send(ProjectStore store, byte[] workbook, String fileName, String by, Map<String, Object> info) {
        Path dir = store.nextRoundDir();
        String name = Text.blank(fileName) ? "BaoCao_" + ProjectStore.safe(store.config().name) + ".xlsx" : fileName;
        Path goc = dir.resolve(ORIGINAL).resolve(name);
        Path share = dir.resolve(SHARED).resolve(name);
        // V_11.6: the round is written inside the file, so a copy mailed back under another name is still recognised
        String tag = tagOf(store.config().id, dir.getFileName().toString());
        try {
            workbook = Xlsx.withTag(workbook, tag);
        } catch (IOException ignored) {
            // untagged: the file name / manual pick still works
        }
        ProjectStore.write(goc, workbook);
        ProjectStore.write(share, workbook);
        Map<String, Object> m = new LinkedHashMap<>(info == null ? Map.of() : info);
        m.put("file", name);
        m.put("tag", tag);
        m.put("by", Text.nz(by));
        m.put("at", System.currentTimeMillis());
        m.put("made", true);                // V_16.17: the file is there; it has gone out when "sent_at" says so
        ProjectStore.write(dir.resolve(INFO), Json.pretty(m).getBytes(StandardCharsets.UTF_8));
        try {
            goc.toFile().setReadOnly();
        } catch (RuntimeException ignored) {
            // best effort
        }
        store.log(by, "round", dir.getFileName().toString(), "Tạo file gửi khách: " + name);
        return new Sent(dir, goc, share);
    }

    /** What is noted about a round, empty = nothing. */
    static Map<String, Object> info(Path round) {
        try {
            Path f = round.resolve(INFO);
            return Files.isRegularFile(f) ? Json.parseObject(Files.readString(f, StandardCharsets.UTF_8)) : new LinkedHashMap<>();
        } catch (IOException | RuntimeException e) {
            return new LinkedHashMap<>();
        }
    }

    static void note(Path round, String key, Object value) {
        Map<String, Object> m = new LinkedHashMap<>(info(round));
        m.put(key, value);
        ProjectStore.write(round.resolve(INFO), Json.pretty(m).getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ V_11.6: rounds board, mailed-back files
    public static final String TAG_PREFIX = "JCRAWL-VONG:";
    public static final String RETURNED = "tra-loi";

    public static String tagOf(String projectId, String roundDir) {
        return TAG_PREFIX + Text.nz(projectId) + "/" + Text.nz(roundDir);
    }

    /** The round a returned file belongs to: its hidden tag, else the same file name as a round's file. Null if none. */
    public static Path findRound(ProjectStore store, Path returned) {
        String tag = Xlsx.readTag(returned);
        List<Path> rounds = store.rounds();
        if (tag.startsWith(TAG_PREFIX)) {
            String rest = tag.substring(TAG_PREFIX.length());
            int slash = rest.indexOf('/');
            String pid = slash < 0 ? "" : rest.substring(0, slash);
            String dir = slash < 0 ? rest : rest.substring(slash + 1);
            if (pid.isEmpty() || pid.equals(store.config().id)) {
                for (Path r : rounds) {
                    if (r.getFileName().toString().equals(dir)) {
                        return r;
                    }
                }
            }
            return null;
        }
        String fn = returned.getFileName().toString();
        for (int i = rounds.size() - 1; i >= 0; i--) {
            try {
                Path o = originalFile(rounds.get(i));
                if (o != null && o.getFileName().toString().equalsIgnoreCase(fn)) {
                    return rounds.get(i);
                }
            } catch (IOException ignored) {
                // next
            }
        }
        return null;
    }

    /** Keeps a mailed-back file in the round (tra-loi/), never over the shared copy. */
    public static Path keepReturned(Path round, Path returned) throws IOException {
        Path dir = round.resolve(RETURNED);
        Files.createDirectories(dir);
        String stamp = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(java.time.LocalDateTime.now());
        Path dst = dir.resolve(stamp + "_" + returned.getFileName());
        Files.copy(returned, dst, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return dst;
    }

    /** The client's latest version of a round: the newest of the shared copy and the files mailed back. */
    public static Path latestAnswer(Path round) throws IOException {
        Path best = sharedFile(round);
        long bestAt = best == null ? Long.MIN_VALUE : Files.getLastModifiedTime(best).toMillis();
        Path dir = round.resolve(RETURNED);
        if (Files.isDirectory(dir)) {
            try (var st = Files.list(dir)) {
                for (Path p : st.filter(x -> x.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")
                        && !x.getFileName().toString().startsWith("~$")).toList()) {
                    long at = Files.getLastModifiedTime(p).toMillis();
                    if (at >= bestAt) {
                        best = p;
                        bestAt = at;
                    }
                }
            }
        }
        return best;
    }

    /** "size|mtime" of the client's latest file (what the watcher compares). */
    public static String signature(Path round) {
        try {
            Path p = latestAnswer(round);
            return p == null ? "" : p.getFileName() + "|" + Files.size(p) + "|" + Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return "";
        }
    }

    public static String key(Change c) {
        return c.kind() + "|" + c.sheet() + "|" + c.target() + "|" + c.column() + "|" + (c.kind() == Kind.ANSWER ? "" : c.letter()) + "|"
                + (c.image() != null ? sha(c.image()).substring(0, 16) : Text.nz(c.after()));
    }

    /** Keys of the changes already accepted from a round. */
    public static Set<String> accepted(Path round) {
        Set<String> out = new LinkedHashSet<>();
        Path f = round.resolve(TAKEN);
        try {
            if (Files.isRegularFile(f)) {
                for (Object o : Json.list(Json.parseObject(Files.readString(f, StandardCharsets.UTF_8)), "keys")) {
                    out.add(String.valueOf(o));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // none
        }
        return out;
    }

    static void markAccepted(Path round, Collection<Change> cs) {
        took(round, cs.stream().map(ClientRound::key).toList());
    }

    static void took(Path round, Collection<String> more) {
        if (round == null || !Files.isDirectory(round)) {
            return;
        }
        Set<String> keys = accepted(round);
        keys.addAll(more);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("keys", new ArrayList<>(keys));
        ProjectStore.write(round.resolve(TAKEN), Json.pretty(m).getBytes(StandardCharsets.UTF_8));
    }

    /** Only the changes the PIC has not accepted yet (ignored kinds: other cells / deleted rows are listed anyway). */
    public static List<Change> pending(Path round, List<Change> all) {
        Set<String> done = accepted(round);
        List<Change> out = new ArrayList<>();
        for (Change c : all) {
            if (!done.contains(key(c))) {
                out.add(c);
            }
        }
        return out;
    }

    /** One line of the rounds board. */
    public record Status(Path dir, String name, int number, long sentAt, String by, int questions, int answered, int waiting,
                         int acceptedCount, boolean clientEdited, String latestFile, String error) {
        public String state() {
            if (!error.isEmpty()) {
                return "Không đọc được file (" + error + ")";
            }
            if (waiting > 0) {
                return "Khách đã sửa file · " + waiting + " mục chờ nhận";
            }
            if (acceptedCount > 0 && answered >= questions && questions > 0) {
                return "Đã nhận hết";
            }
            if (acceptedCount > 0) {
                return "Đã nhận " + acceptedCount + " mục";
            }
            return clientEdited ? "Khách đã mở / sửa (chưa có câu trả lời mới)" : "Chờ khách trả lời";
        }
    }

    public static Status status(Path round, ProjectConfig cfg) {
        String name = round.getFileName().toString();
        int number = 0;
        try {
            int us = name.indexOf('_');
            number = Integer.parseInt(name.substring(5, us < 0 ? name.length() : us));
        } catch (RuntimeException ignored) {
            // odd folder name
        }
        long sentAt = 0;
        String by = "";
        try {
            Path info = round.resolve("vong.json");
            if (Files.isRegularFile(info)) {
                Map<String, Object> m = Json.parseObject(Files.readString(info, StandardCharsets.UTF_8));
                sentAt = Json.num(m, "at", 0);
                by = Json.str(m, "by", "");
            }
        } catch (IOException | RuntimeException ignored) {
            // no info
        }
        try {
            Path goc = originalFile(round);
            Path back = latestAnswer(round);
            if (goc == null || back == null) {
                return new Status(round, name, number, sentAt, by, 0, 0, 0, 0, false, "", "thiếu file goc/ hoặc chia-se/");
            }
            int questions = 0;
            Heads heads = Heads.of(round);
            for (Xlsx.Sheet sh : Xlsx.readAll(goc)) {
                if (!sh.rows().isEmpty() && heads.is(Columns.KEY, sh.name(), str(sh.rows().get(0), 0))) {
                    for (List<Object> r : sh.rows().subList(1, sh.rows().size())) {
                        if (str(r, 0).toUpperCase(java.util.Locale.ROOT).startsWith("Q") || str(r, 0).startsWith(ExportEdits.ADDED)) {
                            questions++;
                        }
                    }
                }
            }
            List<Change> all = diff(goc, back, cfg);
            Set<String> answeredIds = new LinkedHashSet<>();
            int waiting = 0;
            Set<String> done = accepted(round);
            for (Change c : all) {
                if (c.kind() == Kind.ANSWER) {
                    answeredIds.add(c.target());
                }
                boolean counts = c.kind() == Kind.ANSWER || c.kind() == Kind.MARK || c.kind() == Kind.NOTE || c.kind() == Kind.IMAGE;
                if (counts && !done.contains(key(c))) {
                    waiting++;
                }
            }
            boolean edited = Files.getLastModifiedTime(back).toMillis() > sentAt + 5000 || !back.startsWith(round.resolve(SHARED));
            return new Status(round, name, number, sentAt, by, Math.max(questions, answeredIds.size()), answeredIds.size(), waiting,
                    done.size(), edited, back.getFileName().toString(), "");
        } catch (IOException | RuntimeException e) {
            return new Status(round, name, number, sentAt, by, 0, 0, 0, 0, false, "", Text.nz(e.getMessage()));
        }
    }

    /** What one change means once accepted. */
    public enum Kind {
        ANSWER("Trả lời Q&A"), MARK("Trạng thái tài khoản"), NOTE("Ghi chú"), IMAGE("Ảnh khách hàng chèn"), NEW_ROW("Dòng mới"),
        DELETED_ROW("Dòng bị xóa"), OTHER("Ô khác");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /**
     * @param target Q&A id / row code ("Mã")
     * @param letter account of a MARK change; of an ANSWER the name the client put next to it
     */
    public record Change(Kind kind, String sheet, String target, String column, String letter, String before, String after,
                         byte[] image, String imageExt) {
        public String describe() {
            return switch (kind) {
                case IMAGE -> "Ảnh mới ở " + sheet + " (" + target + ")";
                case NEW_ROW -> "Dòng mới ở " + sheet + ": " + after;
                case DELETED_ROW -> "Khách hàng xóa dòng " + target + " ở " + sheet + " (bản gốc vẫn giữ)";
                default -> sheet + " · " + column + ": \"" + before + "\" thành \"" + after + "\"";
            };
        }
    }

    /** Every difference between goc/ and chia-se/ of a round (or another file the client sent back). */
    public static List<Change> diff(Path original, Path returned, ProjectConfig cfg) throws IOException {
        List<Change> out = new ArrayList<>();
        Heads heads = Heads.near(original);
        Map<String, Xlsx.Sheet> a = byName(Xlsx.readAll(original));
        Map<String, Xlsx.Sheet> b = byName(Xlsx.readAll(returned));
        for (Map.Entry<String, Xlsx.Sheet> e : b.entrySet()) {
            Xlsx.Sheet ns = e.getValue();
            Xlsx.Sheet os = a.get(e.getKey());
            if (os == null || ns.rows().isEmpty()) {
                continue;
            }
            boolean table = heads.is(Columns.KEY, e.getKey(), str(ns.rows().get(0), 0));
            if (table) {
                diffTable(e.getKey(), os, ns, cfg, heads, out);
            } else {
                diffBlocks(e.getKey(), os, ns, out);
            }
        }
        // screenshots the client pasted
        Set<String> had = new LinkedHashSet<>();
        for (Xlsx.InPicture p : Xlsx.readPictures(original)) {
            had.add(sha(p.data()));
        }
        for (Xlsx.InPicture p : Xlsx.readPictures(returned)) {
            if (had.contains(sha(p.data()))) {
                continue;
            }
            Xlsx.Sheet s = b.get(p.sheet());
            String target = "";
            if (s != null) {
                for (int r = Math.min(p.row(), s.rows().size() - 1); r >= 0 && target.isEmpty(); r--) {
                    target = str(s.rows().get(r), 0);
                    if (r == 0 && heads.is(Columns.KEY, p.sheet(), target)) {
                        target = "";
                    }
                }
            }
            out.add(new Change(Kind.IMAGE, p.sheet(), target, "", "", "", "", p.data(), p.ext()));
        }
        return out;
    }

    private static void diffTable(String sheet, Xlsx.Sheet os, Xlsx.Sheet ns, ProjectConfig cfg, Heads heads, List<Change> out) {
        List<Object> oh = os.rows().get(0);
        List<Object> nh = ns.rows().get(0);
        Map<String, List<Object>> oldRows = new LinkedHashMap<>();
        for (List<Object> r : os.rows().subList(1, os.rows().size())) {
            String id = str(r, 0);
            if (!id.isEmpty()) {
                oldRows.put(id, r);
            }
        }
        Set<String> seen = new LinkedHashSet<>();
        int answers = -1;
        for (int c = 0; c < nh.size() && answers < 0; c++) {
            answers = heads.is(Columns.Q_ANSWER, sheet, str(nh, c)) ? c : -1;
        }
        for (List<Object> r : ns.rows().subList(1, ns.rows().size())) {
            String id = str(r, 0);
            if (answers >= 0 && !oldRows.containsKey(id) && !str(r, answers).isEmpty()) {
                continue;                       // an answer without its question: RoundAnswers finds or reports it
            }
            if (id.isEmpty() || !oldRows.containsKey(id)) {
                StringBuilder sb = new StringBuilder();
                for (int c = 1; c < r.size(); c++) {
                    if (!str(r, c).isEmpty()) {
                        sb.append(sb.length() == 0 ? "" : " | ").append(str(nh, c)).append(": ").append(str(r, c));
                    }
                }
                if (sb.length() > 0) {
                    out.add(new Change(Kind.NEW_ROW, sheet, "", "", "", "", sb.toString(), null, null));
                }
                continue;
            }
            seen.add(id);
            List<Object> o = oldRows.get(id);
            for (int c = 1; c < nh.size(); c++) {
                String col = str(nh, c);
                int oc = oh.indexOf(nh.get(c));
                String before = oc < 0 ? "" : str(o, oc);
                String after = str(r, c);
                if (before.equals(after)) {
                    continue;
                }
                if (answers >= 0 && !str(r, answers).isEmpty() && (heads.is(Columns.Q_ANSWERED_BY, sheet, col) || heads.is(Columns.Q_ANSWERED_AT, sheet, col)
                        || heads.is(Columns.Q_STATE, sheet, col))) {
                    continue;                   // goes with the answer, see RoundAnswers.Line
                }
                String letter = heads.account(sheet, col, cfg);
                Kind k = c == answers ? Kind.ANSWER : answers < 0 && heads.is(Columns.NOTE, sheet, col) ? Kind.NOTE : !letter.isEmpty() ? Kind.MARK : Kind.OTHER;
                out.add(new Change(k, sheet, id, col, letter, before, after, null, null));
            }
        }
        for (String id : oldRows.keySet()) {
            if (!seen.contains(id)) {
                out.add(new Change(Kind.DELETED_ROW, sheet, id, "", "", "", "", null, null));
            }
        }
    }

    /** "Chi tiết Q&A": rows whose hidden first cell is a Q&A id hold the answer in the third column. */
    private static void diffBlocks(String sheet, Xlsx.Sheet os, Xlsx.Sheet ns, List<Change> out) {
        Map<String, String> before = new LinkedHashMap<>();
        for (List<Object> r : os.rows()) {
            if (Labels.says("col.Q_ANSWER", str(r, 1)) && !str(r, 0).isEmpty()) {
                before.put(str(r, 0), str(r, 2));
            }
        }
        for (List<Object> r : ns.rows()) {
            if (Labels.says("col.Q_ANSWER", str(r, 1)) && !str(r, 0).isEmpty()) {
                String old = before.getOrDefault(str(r, 0), "");
                if (!old.equals(str(r, 2))) {
                    out.add(new Change(Kind.ANSWER, sheet, str(r, 0), ProjectWorkbook.ANSWER_HEADER, "", old, str(r, 2), null, null));
                }
            }
        }
    }

    /**
     * Accepts the chosen changes: answers become client answers (the Q&A owner's JCrawl applies them), statuses become
     * hand marks "via Khách hàng", notes become row notes, pasted screenshots are saved under anh-qa/ (and handed to
     * {@code imageSink} for Q&A items of the open workspace).
     */
    public static int apply(ProjectStore store, List<Change> chosen, String round, String by,
                            java.util.function.BiPredicate<String, byte[]> imageSink) {
        int n = 0;
        String via = "Khách hàng" + (Text.blank(round) ? "" : " · " + round);
        for (Change c : chosen) {
            switch (c.kind()) {
                case ANSWER -> {
                    if (c.target().startsWith(ExportEdits.ADDED)) {      // V_16.18: asked in this file only, no question of the project waits for it
                        store.log(by, "round", c.target(), "Khách trả lời câu thêm riêng trong file: " + c.after());
                    } else {
                        Map<String, Object> d = new LinkedHashMap<>(Map.of("answer", c.after(), "via", via));
                        if (!c.letter().isEmpty()) {
                            d.put("who", c.letter());
                        }
                        store.putLocal(SyncRecord.of(SyncRecord.QANS + ":" + c.target(), by, "", d, via));
                    }
                    n++;
                }
                case MARK -> {
                    AccStatus st = AccStatus.parse(c.after());
                    store.mark(c.target(), c.letter(), st, st == null ? c.after() : "", via, via);
                    n++;
                }
                case NOTE -> {
                    store.rowNote(c.target(), c.after(), via);
                    n++;
                }
                case IMAGE -> {
                    String file = "khach-hang-" + System.currentTimeMillis() % 1_000_000 + "." + (c.imageExt() == null ? "png" : c.imageExt());
                    Path dir = store.qaImageDir(c.target().isEmpty() ? "khong-ro" : c.target());
                    ProjectStore.write(dir.resolve(file), c.image());
                    boolean attached = imageSink != null && !c.target().isEmpty() && imageSink.test(c.target(), c.image());
                    if (!attached && !c.target().isEmpty()) {
                        // the Q&A lives in someone else's workspace: the team sync carries it to its owner
                        Map<String, Object> d = new java.util.LinkedHashMap<>();
                        d.put("qa", c.target());
                        d.put("local", store.dir().relativize(dir.resolve(file)).toString().replace('\\', '/'));
                        d.put("file", "");
                        d.put("via", via);
                        store.putLocal(SyncRecord.of(SyncRecord.QAIMG + ":" + c.target() + ":" + sha(c.image()).substring(0, 10), by, "", d, via));
                    }
                    n++;
                }
                default -> {
                }
            }
        }
        store.log(by, "round", round, "Nhận " + n + " thay đổi của khách hàng");
        if (!Text.blank(round)) {
            markAccepted(store.reportsDir("khach-hang").resolve(round), chosen);
        }
        return n;
    }

    private static Map<String, Xlsx.Sheet> byName(List<Xlsx.Sheet> ss) {
        Map<String, Xlsx.Sheet> m = new LinkedHashMap<>();
        for (Xlsx.Sheet s : ss) {
            m.put(s.name(), s);
        }
        return m;
    }

    private static String str(List<Object> r, int i) {
        Object v = i < r.size() ? r.get(i) : null;
        if (v == null) {
            return "";
        }
        if (v instanceof Double d && d == Math.rint(d)) {
            return String.valueOf(d.longValue());
        }
        return String.valueOf(v).trim();
    }

    private static String sha(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (Exception e) {
            return String.valueOf(java.util.Arrays.hashCode(b));
        }
    }

    public static Path sharedFile(Path roundDir) throws IOException {
        return firstXlsx(roundDir.resolve(SHARED));
    }

    public static Path originalFile(Path roundDir) throws IOException {
        return firstXlsx(roundDir.resolve(ORIGINAL));
    }

    private static Path firstXlsx(Path d) throws IOException {
        if (!Files.isDirectory(d)) {
            return null;
        }
        try (var s = Files.list(d)) {
            return s.filter(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")
                    && !p.getFileName().toString().startsWith("~$")).sorted().findFirst().orElse(null);
        }
    }
}
