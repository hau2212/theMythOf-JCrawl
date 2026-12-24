package themythofcrawl.export;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.ListFile;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.XlsxFill;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectWorkbook;

/**
 * V_16.18 (Q1): the results go into the columns the user picks of a copy of the client's own file. A cell that works something out, or that is
 * joined over several rows, is never written; one that already has something in it only when the user says so. Not for the EDT.
 */
public final class ClientFill {
    /** The result of every web account in one cell. */
    public static final String EVERY = "ALL";
    /** A column that is not in the file yet. */
    public static final int NEW = -1;
    public static final String FILE = "dien-file-khach.json";
    private static final int KEPT = 40;

    /** @param heading of the column in the file, or the one a new column gets */
    public record Put(int col, String heading, String what) {
    }

    /**
     * @param over  what stands in a cell is replaced
     * @param cover what looks like a secret is covered
     * @param words how each result is said; an empty one leaves the cell alone
     */
    public record Design(List<Put> puts, boolean over, boolean cover, String lang, Map<AccStatus, String> words) {
        public Design {
            puts = List.copyOf(puts);
            Map<AccStatus, String> m = new EnumMap<>(AccStatus.class);
            m.putAll(words);
            words = java.util.Collections.unmodifiableMap(m);
        }

        public Labels labels() {
            return Labels.of(lang);
        }

        public Design puts(List<Put> l) {
            return new Design(l, over, cover, lang, words);
        }

        public Design words(Map<AccStatus, String> w) {
            return new Design(puts, over, cover, lang, w);
        }

        public Design with(boolean o, boolean c) {
            return new Design(puts, o, c, lang, words);
        }

        public Design lang(String l, Map<AccStatus, String> w) {
            return new Design(puts, over, cover, l, w);
        }
    }

    public enum State {
        /** Nothing stood there. */
        NEW,
        SAME,
        /** Something else stands there and stays. */
        KEPT,
        OVER,
        FORMULA,
        JOINED;

        public boolean written() {
            return this == NEW || this == OVER;
        }
    }

    public record Cell(String was, String now, State state) {
    }

    /** One API of the file. {@code cells} are in the order of {@link Plan#puts}, null = JCrawl has nothing to say there. */
    public record Line(TargetEntry api, boolean known, List<Cell> cells) {
        public boolean has(State... any) {
            return cells.stream().anyMatch(c -> c != null && List.of(any).contains(c.state()));
        }
    }

    /**
     * @param at      the column each of the puts goes to
     * @param covered how many cells had something covered
     */
    public record Plan(ListFile file, XlsxFill.Look look, Design design, List<Integer> at, List<Line> lines, int covered) {
        public List<Put> puts() {
            return design.puts();
        }

        public int cells(State s) {
            return (int) lines.stream().flatMap(l -> l.cells().stream()).filter(c -> c != null && c.state() == s).count();
        }

        public int written() {
            return cells(State.NEW) + cells(State.OVER);
        }

        public int unknown() {
            return (int) lines.stream().filter(l -> !l.known()).count();
        }

        /** The words the column takes that JCrawl would not write, "" = all is well. For columns with a list to pick from. */
        public String refused(int put) {
            List<String> ok = look.allowed().get(at.get(put));
            if (ok == null) {
                return "";
            }
            Set<String> no = new LinkedHashSet<>();
            lines.forEach(l -> {
                Cell c = l.cells().get(put);
                if (c != null && c.state().written() && ok.stream().noneMatch(w -> w.equalsIgnoreCase(c.now()))) {
                    no.add(c.now());
                }
            });
            return no.isEmpty() ? "" : String.join(", ", ok);
        }
    }

    private ClientFill() {
    }

    // ------------------------------------------------------------------ what there is to say
    /** Everything that can go into a column, the results first. */
    public static List<String> all(ProjectData d) {
        List<String> l = new ArrayList<>();
        if (d.letters().size() > 1) {
            l.add(EVERY);
        }
        d.letters().forEach(x -> l.add(Columns.ACC_PREFIX + x));
        l.addAll(List.of(Columns.NOTE, Columns.Q_QUESTION, Columns.Q_ANSWER, Columns.BUGS, Columns.BAC, Columns.FN, Columns.BRANCH, Columns.HOST, Columns.TESTED_AT, Columns.TESTER, Columns.FOUND));
        return l;
    }

    /** What a column with this in it is called in the file. */
    public static String heading(ProjectData d, String what, Labels lb) {
        return what.equals(EVERY) ? lb.t("fill.results") : what.startsWith(Columns.ACC_PREFIX)
                ? d.letters().size() == 1 ? lb.t("fill.result") : lb.t("fill.resultOf", account(d, what.substring(Columns.ACC_PREFIX.length()))) : lb.t("col." + what);
    }

    /** The client knows "Quản lý", not that we call it A; the letter only where two have one name or there is none. */
    private static String account(ProjectData d, String letter) {
        String n = d.config().account(letter) == null ? "" : Text.nz(d.config().account(letter).name()).strip();
        return n.isEmpty() || d.letters().stream().anyMatch(x -> !x.equals(letter) && d.config().account(x) != null && n.equalsIgnoreCase(Text.nz(d.config().account(x).name()).strip()))
                ? d.config().accountDisplay(letter) : n;
    }

    /** The usual words of a language. */
    public static Map<AccStatus, String> words(Labels lb) {
        Map<AccStatus, String> m = new EnumMap<>(AccStatus.class);
        for (AccStatus s : AccStatus.values()) {
            m.put(s, lb.t("fill." + s.name()));
        }
        return m;
    }

    private static final Map<AccStatus, List<String>> MEAN = Map.of(
            AccStatus.DONE, List.of("done", "pass", "passed", "ok", "dat", "da test", "da kiem tra", "da goi", "hoan thanh", "xong", "tested", "completed", "complete", "success", "yes", "co", "y"),
            AccStatus.DENIED, List.of("denied", "blocked", "bi chan", "chan", "khong co quyen", "forbidden", "no access", "block"),
            AccStatus.ERROR, List.of("error", "loi", "fail", "failed", "khong dat", "nok", "not ok", "ng", "issue"),
            AccStatus.MISSING, List.of("missing", "not tested", "chua test", "chua kiem tra", "chua goi", "chua lam", "untested", "pending", "todo", "to do", "not started", "open", "no", "n"),
            AccStatus.DOING, List.of("doing", "in progress", "dang lam", "dang test", "dang kiem tra", "wip", "ongoing"),
            AccStatus.OOS, List.of("oos", "out of scope", "khong test", "ngoai pham vi", "na", "n a", "not applicable", "skip", "skipped", "bo qua"));

    /** The words of the file for the results, as far as they can be told; what cannot be told is left alone. */
    public static Map<AccStatus, String> words(Collection<String> allowed) {
        Map<AccStatus, String> m = new EnumMap<>(AccStatus.class);
        for (AccStatus s : AccStatus.values()) {
            m.put(s, "");
            for (String mean : MEAN.get(s)) {
                String w = allowed.stream().filter(a -> Labels.plain(a).equals(mean)).findFirst().orElse("");
                if (!w.isEmpty()) {
                    m.put(s, w);
                    break;
                }
            }
        }
        return m;
    }

    private static final Map<String, List<String>> USUAL = new LinkedHashMap<>();

    static {
        USUAL.put(EVERY, List.of("ket qua", "result", "results", "test result", "status", "trang thai", "tinh trang", "ket qua test", "ket qua kiem tra", "pass fail", "actual result"));
        USUAL.put(Columns.NOTE, List.of("ghi chu", "note", "notes", "remark", "remarks", "comment", "comments", "nhan xet", "mo ta ket qua"));
        USUAL.put(Columns.TESTER, List.of("nguoi test", "tester", "tested by", "nguoi kiem tra", "nguoi thuc hien", "assignee"));
        USUAL.put(Columns.TESTED_AT, List.of("ngay test", "tested on", "test date", "ngay kiem tra", "ngay thuc hien", "date"));
        USUAL.put(Columns.Q_QUESTION, List.of("cau hoi", "question", "questions", "q a", "hoi dap"));
        USUAL.put(Columns.Q_ANSWER, List.of("tra loi", "answer", "answers", "cau tra loi", "khach hang tra loi"));
        USUAL.put(Columns.BUGS, List.of("loi", "bug", "bugs", "issue", "issues", "defect", "lo hong"));
    }

    /** What the headings of the file ask for: "Kết quả", "Ghi chú", the name of a web account. Never a column the list itself is read from. */
    public static Design first(ProjectData d, ListFile f, XlsxFill.Look look) {
        List<Put> l = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        List<String> heads = f.guess.headerRow() < 0 ? List.of() : f.guess.headers();
        for (int c = 0; c < heads.size(); c++) {
            String h = Labels.plain(heads.get(c));
            if (h.isEmpty() || f.guess.cols().containsValue(c)) {
                continue;
            }
            String what = null;
            for (String x : d.letters()) {
                String name = Labels.plain(d.config().accountDisplay(x)), at = d.config().account(x) == null ? "" : Labels.plain(Text.nz(d.config().account(x).name()));
                if (h.equals(name) || !at.isEmpty() && (h.equals(at) || h.endsWith(" " + at) && USUAL.get(EVERY).contains(h.substring(0, h.length() - at.length() - 1)))) {
                    what = Columns.ACC_PREFIX + x;
                }
            }
            for (Map.Entry<String, List<String>> e : USUAL.entrySet()) {
                if (what == null && e.getValue().contains(h)) {
                    what = e.getKey().equals(EVERY) && d.letters().size() == 1 ? Columns.ACC_PREFIX + d.letters().get(0) : e.getKey();
                }
            }
            if (what != null && !Columns.internal(what) && used.add(what)) {
                l.add(new Put(c, heads.get(c), what));
            }
        }
        if (l.stream().noneMatch(p -> result(p.what())) && !d.letters().isEmpty()) {          // the file has no place for results: at its right side
            String what = d.letters().size() == 1 ? Columns.ACC_PREFIX + d.letters().get(0) : EVERY;
            l.add(0, new Put(NEW, heading(d, what, Labels.VI), what));
        }
        Design x = new Design(l, false, true, "vi", words(Labels.VI));
        return fitted(x, look);
    }

    static boolean result(String what) {
        return what.equals(EVERY) || what.startsWith(Columns.ACC_PREFIX);
    }

    /** A column for results that only takes certain words: those are used. */
    private static Design fitted(Design x, XlsxFill.Look look) {
        for (Put p : x.puts()) {
            List<String> ok = p.col() == NEW || !result(p.what()) ? null : look.allowed().get(p.col());
            Map<AccStatus, String> w = ok == null ? Map.of() : words(ok);
            if (!Text.nz(w.get(AccStatus.DONE)).isEmpty()) {
                return x.words(w);
            }
        }
        return x;
    }

    /** A design made for another version of the file: a column is known by its heading, whatever its place is now. */
    public static Design again(Design x, ProjectData d, ListFile f) {
        List<Put> l = new ArrayList<>();
        List<String> heads = f.guess.headerRow() < 0 ? List.of() : f.guess.headers(), can = all(d);
        for (Put p : x.puts()) {
            if (!can.contains(p.what())) {
                continue;
            }
            int c = p.col();
            if (c != NEW && !p.heading().isBlank()) {
                String h = Labels.plain(p.heading());
                if (c >= heads.size() || !Labels.plain(heads.get(c)).equals(h)) {
                    c = -2;
                    for (int i = 0; i < heads.size() && c < 0; i++) {
                        c = Labels.plain(heads.get(i)).equals(h) ? i : c;
                    }
                }
            }
            int to = c;
            if (c >= NEW && !f.guess.cols().containsValue(c) && (c == NEW || l.stream().noneMatch(q -> q.col() == to))) {
                l.add(new Put(c, p.heading(), p.what()));
            }
        }
        return x.puts(l);
    }

    // ------------------------------------------------------------------ working it out
    public static Plan plan(ProjectData d, ListFile f, XlsxFill.Look look, Design x) {
        List<Integer> at = new ArrayList<>();
        int free = Math.max(look.free(), 1);
        for (Put p : x.puts()) {
            at.add(p.col() == NEW ? free++ : p.col());
        }
        ListFile.Plan read = f.plan(f.guess, d.list());
        Map<TargetEntry, List<ProjectData.Row>> rows = rows(d, read);
        Set<Integer> apis = new LinkedHashSet<>();
        read.list().entries().forEach(e -> apis.add(e.line()));
        Map<String, List<ProjectData.QaRef>> asked = new HashMap<>();
        Labels lb = x.labels();
        List<Line> lines = new ArrayList<>();
        int covered = 0;
        for (TargetEntry e : read.list().entries()) {
            List<ProjectData.Row> of = rows.getOrDefault(e, List.of());
            List<Object> has = e.line() <= f.rows.size() ? f.rows.get(e.line() - 1) : List.of();
            List<Cell> cells = new ArrayList<>();
            for (int i = 0; i < at.size(); i++) {
                int c = at.get(i);
                Set<String> say = new LinkedHashSet<>();
                for (ProjectData.Row r : of) {
                    say.add(says(d, r, x.puts().get(i).what(), x, asked));
                }
                say.removeIf(String::isBlank);
                String now = String.join("; ", say), was = c < has.size() && has.get(c) != null ? String.valueOf(has.get(c)).strip() : "";
                if (x.cover() && !now.isEmpty() && !SecretScan.of(now).isEmpty()) {
                    now = SecretScan.covered(now, lb);
                    covered++;
                }
                cells.add(now.isEmpty() ? null : new Cell(was, now, state(look, apis, e.line(), c, was, now, x.over())));
            }
            lines.add(new Line(e, !of.isEmpty(), java.util.Collections.unmodifiableList(cells)));
        }
        return new Plan(f, look, x, List.copyOf(at), List.copyOf(lines), covered);
    }

    private static State state(XlsxFill.Look look, Set<Integer> apis, int line, int col, String was, String now, boolean over) {
        if (look.formula(line, col)) {
            return State.FORMULA;
        }
        XlsxFill.Area a = look.merged(line, col);
        if (a != null && (a.top() != line || a.left() != col || apis.stream().anyMatch(l -> l != line && l >= a.top() && l <= a.bottom()))) {
            return State.JOINED;
        }
        return was.isEmpty() ? State.NEW : was.equals(now.strip()) ? State.SAME : over ? State.OVER : State.KEPT;
    }

    /** What the project knows of each API of the file. */
    private static Map<TargetEntry, List<ProjectData.Row>> rows(ProjectData d, ListFile.Plan read) {
        Map<TargetEntry, List<ProjectData.Row>> out = new LinkedHashMap<>();
        Map<TargetEntry, TargetEntry> first = new HashMap<>();
        TargetList now = read.list();
        now.duplicates().stream().filter(x -> after(x[0]).equals(after(x[1]))).forEach(x -> first.put(x[0], x[1]));
        Set<Integer> fresh = new LinkedHashSet<>();
        read.again().added().forEach(e -> fresh.add(e.rowNo()));
        read.again().changed().stream().filter(c -> c.what().contains("path") || c.what().contains("method")).forEach(c -> fresh.add(c.now().rowNo()));    // the same number is no proof that it is the same API
        List<TargetEntry> open = new ArrayList<>();
        for (TargetEntry e : now.entries()) {
            boolean same = d.hasList() && d.list() != null && !read.other() && !fresh.contains(e.rowNo());
            ProjectData.Row r = same ? d.row(ProjectData.stdRowId(e.rowNo())) : null;
            if (r != null) {
                out.put(e, List.of(r));
            } else {
                open.add(e);
            }
        }
        if (!open.isEmpty()) {                               // not a row of the list in use: by what it calls
            TargetList l = now.with(open, List.of(), List.of());
            for (ProjectData.Row r : d.rows()) {
                for (String m : Text.nz(r.method).split("[^A-Za-z*]+")) {
                    TargetEntry e = m.isEmpty() ? null : l.match(m, r.path, false, r.host, true, TargetList.QueryMode.IGNORE);
                    if (e != null) {
                        List<ProjectData.Row> of = out.computeIfAbsent(e, k -> new ArrayList<>());
                        if (!of.contains(r)) {
                            of.add(r);
                        }
                    }
                }
            }
        }
        if (d.list() != null) {                              // a row that is twice in the list in use: the calls stand at the first, the second says nothing
            for (TargetEntry[] x : d.list().duplicates()) {
                ProjectData.Row twice = d.row(ProjectData.stdRowId(x[0].rowNo())), one = d.row(ProjectData.stdRowId(x[1].rowNo()));
                if (twice != null && one != null && nothing(twice)) {
                    out.values().stream().filter(of -> of.size() > 1 && of.contains(one)).forEach(of -> of.remove(twice));
                }
            }
        }
        first.forEach((twice, e) -> {                        // the same API again: the calls are counted for the first of the two
            List<ProjectData.Row> own = out.getOrDefault(twice, List.of());
            if (out.containsKey(e) && own.stream().allMatch(ClientFill::nothing)) {
                out.put(twice, out.get(e));
            }
        });
        return out;
    }

    /** "/#Action=List" and "/#Action=Get" are one address, but the client asks for two things. */
    private static String after(TargetEntry e) {
        int i = e.path().indexOf('#');
        return i < 0 ? "" : e.path().substring(i);
    }

    private static boolean nothing(ProjectData.Row r) {
        return r.cells.values().stream().allMatch(c -> c.status == AccStatus.MISSING && !c.manual) && r.note.isEmpty();
    }

    private static String says(ProjectData d, ProjectData.Row r, String what, Design x, Map<String, List<ProjectData.QaRef>> asked) {
        Labels lb = x.labels();
        if (what.startsWith(Columns.ACC_PREFIX)) {
            return x.words().getOrDefault(r.cell(what.substring(Columns.ACC_PREFIX.length())).status, "");
        }
        switch (what) {
            case EVERY -> {
                List<String> l = new ArrayList<>();
                Set<String> same = new LinkedHashSet<>();
                for (String a : d.letters()) {
                    String w = x.words().getOrDefault(r.cell(a).status, "");
                    same.add(w);
                    if (!w.isBlank()) {
                        l.add(account(d, a) + ": " + w);
                    }
                }
                return same.size() == 1 ? same.iterator().next() : String.join("; ", l);     // all accounts alike: said once
            }
            case Columns.Q_QUESTION, Columns.Q_ANSWER -> {
                List<String> l = new ArrayList<>();
                for (ProjectData.QaRef q : asked.computeIfAbsent(r.id, k -> d.qaOf(r))) {
                    QaItem it = q.item();
                    String s = it.kind() != QaItem.Kind.QA ? "" : what.equals(Columns.Q_ANSWER) ? it.answer() : lb == Labels.EN && !it.english().isEmpty() ? it.english() : it.question();
                    if (!s.isBlank() && !l.contains(s)) {
                        l.add(s);
                    }
                }
                return String.join("\n", l);
            }
            case Columns.TESTED_AT -> {
                return ProjectStore.time(r.testedAt());
            }
            default -> {
                Object v = ProjectWorkbook.value(d, r, what, d.letters(), lb, true);
                return ExportRunner.text(v);
            }
        }
    }

    // ------------------------------------------------------------------ the file
    /** "<name>_ket-qua.xlsx", with a number behind it while there is such a file. The kind of file stays, so that macros stay. */
    public static Path target(ProjectStore store, Path from, Labels lb) {
        String n = from.getFileName().toString();
        int dot = n.lastIndexOf('.');
        String base = ProjectStore.safe((dot < 0 ? n : n.substring(0, dot)) + "_" + lb.t("fill.file")), end = dot < 0 ? ".xlsx" : n.substring(dot).toLowerCase(java.util.Locale.ROOT);
        Path dir = store.reportsDir("khach-hang"), f = dir.resolve(base + end);
        for (int i = 2; Files.exists(f); i++) {
            f = dir.resolve(base + "_" + i + end);
        }
        return f;
    }

    public static void write(Plan p, Path to) throws IOException {
        SortedMap<Integer, SortedMap<Integer, Object>> cells = new TreeMap<>();
        SortedMap<Integer, Integer> widths = new TreeMap<>();
        for (int i = 0; i < p.at().size(); i++) {
            Put put = p.puts().get(i);
            int c = p.at().get(i), longest = put.heading().length();
            for (Line l : p.lines()) {
                Cell x = l.cells().get(i);
                if (x != null && x.state().written()) {
                    cells.computeIfAbsent(l.api().line(), k -> new TreeMap<>()).put(c, x.now());
                    longest = Math.max(longest, x.now().lines().mapToInt(String::length).max().orElse(0));
                }
            }
            if (put.col() == NEW) {
                widths.put(c, Math.max(12, Math.min(48, longest + 2)));
                if (p.file().guess.headerRow() >= 0) {
                    cells.computeIfAbsent(p.file().guess.headerRow() + 1, k -> new TreeMap<>()).put(c, put.heading());
                }
            }
        }
        XlsxFill.write(p.file().path, p.file().sheet, cells, widths, Math.max(0, p.look().free() - 1), to);
    }

    // ------------------------------------------------------------------ what was chosen the last time, by file and sheet
    private static String key(Path file, String sheet) {
        return file.getFileName().toString().toLowerCase(java.util.Locale.ROOT) + "|" + sheet;
    }

    /** Null = this file was not filled before. */
    @SuppressWarnings("unchecked")
    public static Design kept(Path projectDir, Path file, String sheet) {
        Object o = read(projectDir).get(key(file, sheet));
        if (!(o instanceof Map<?, ?> raw)) {
            return null;
        }
        Map<String, Object> m = (Map<String, Object>) raw;
        List<Put> l = new ArrayList<>();
        for (Object p : Json.list(m, "puts")) {
            if (p instanceof Map<?, ?> x) {
                Map<String, Object> y = (Map<String, Object>) x;
                l.add(new Put((int) Json.num(y, "col", NEW), Json.str(y, "heading", ""), Json.str(y, "what", "")));
            }
        }
        String lang = Json.str(m, "lang", "vi");
        Map<AccStatus, String> w = words(Labels.of(lang));
        Map<String, Object> said = Json.obj(m, "words");
        for (AccStatus s : AccStatus.values()) {
            w.put(s, Json.str(said, s.name(), w.get(s)));
        }
        return new Design(l, Json.bool(m, "over", false), Json.bool(m, "cover", true), lang, w);
    }

    public static void keep(Path projectDir, Path file, String sheet, Design x) {
        Map<String, Object> all = new LinkedHashMap<>(read(projectDir)), m = new LinkedHashMap<>(), w = new LinkedHashMap<>();
        List<Object> l = new ArrayList<>();
        x.puts().forEach(p -> l.add(new LinkedHashMap<>(Map.of("col", p.col(), "heading", p.heading(), "what", p.what()))));
        x.words().forEach((s, t) -> w.put(s.name(), t));
        m.put("puts", l);
        m.put("over", x.over());
        m.put("cover", x.cover());
        m.put("lang", x.lang());
        m.put("words", w);
        all.remove(key(file, sheet));                        // the last one used stands last
        all.put(key(file, sheet), m);
        while (all.size() > KEPT) {
            all.remove(all.keySet().iterator().next());
        }
        ProjectStore.write(projectDir.resolve(FILE), Json.pretty(all).getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, Object> read(Path projectDir) {
        try {
            return Files.exists(projectDir.resolve(FILE)) ? Json.parseObject(Files.readString(projectDir.resolve(FILE), StandardCharsets.UTF_8)) : Map.of();
        } catch (IOException | RuntimeException e) {
            return Map.of();                                 // only what was chosen before: the user is shown the usual choice
        }
    }
}
