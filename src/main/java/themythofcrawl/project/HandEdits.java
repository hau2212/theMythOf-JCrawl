package themythofcrawl.project;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.XlsxText;
import themythofcrawl.export.Labels;
import themythofcrawl.model.QaItem;

/**
 * V_16.18 (Q6): what somebody typed into the file of the project ("file tổng"). {@link Base} is what JCrawl wrote; a cell that says something else now was
 * typed by hand. Rows and columns may have been sorted, filtered, moved, added or taken out in the meantime: a row counts as the API it
 * was only when it still says the same number, method and path, else what is typed in it is shown but not ticked.
 */
public final class HandEdits {
    /** What an edit changes in the project. */
    public enum Field {
        STATUS, NOTE, NAME, WHO, QUESTION, ANSWER, DUE, Q_STATUS, SEVERITY, ASK_TO, NONE
    }

    /**
     * One cell.
     *
     * @param line  the row number in Excel, 0 = about the sheet
     * @param row   the API or the question, "" = none that JCrawl wrote
     * @param col   what the column is (see {@link Columns}), "" = none that JCrawl wrote
     * @param sure  it is certain that this is about that row and that column
     */
    public record Cell(String sheet, int line, String row, String col, String head, String was, String typed, boolean sure) {
    }

    /** What is in the file and not from JCrawl. {@code own}: the sheets for one's own notes, by their number among those. */
    public record Found(List<Cell> cells, Map<Integer, List<List<Object>>> own) {
    }

    /**
     * What one edit means for the project as it is now.
     *
     * @param what  the API or the question it is about
     * @param now   what the project says
     * @param moved the project has changed as well since the file was written
     * @param rival the same thing was typed differently at another place of the file
     * @param no    why it cannot be taken into the project, "" = it can
     */
    public record Change(Cell cell, List<String> sheets, Field field, String letter, String what, String now, boolean moved, boolean rival, String no) {
        public boolean can() {
            return no.isEmpty();
        }

        /** Nothing speaks against it. */
        public boolean clear() {
            return can() && !moved && !rival && cell.sure();
        }

        /** What the project says afterwards. */
        public String says() {
            if (field != Field.STATUS) {
                return field == Field.DUE ? day(cell.typed()) : cell.typed();
            }
            AccStatus st = AccStatus.parse(cell.typed());
            return st == null ? "" : st.say;
        }

        String at() {
            return cell.row() + "|" + cell.col();
        }
    }

    private static final String CALC = "\u0001";
    /** That many lines of a sheet that is no list are shown one by one. */
    private static final int LINES = 100;
    /** Longer words are cut by Excel. */
    private static final int LONGEST = 32_000;
    private static final Set<String> HELPERS = Set.of(Columns.KEY, ProjectWorkbook.IN_LIST, ProjectWorkbook.REACHED_N);
    /** What tells an API or a question in the eyes of the reader. Never a cell that can be taken into the project. */
    private static final Set<String> IDENTITY = Set.of(Columns.STT, Columns.FOUND, Columns.METHOD, Columns.PATH, Columns.HOST, Columns.Q_NO, Columns.Q_CODE, Columns.Q_KIND);

    private HandEdits() {
    }

    // ------------------------------------------------------------------ what JCrawl wrote
    record Page(String name, SheetDef.Type type, List<String> cols, List<String> header, List<List<String>> rows) {
        boolean keyed() {
            return cols.contains(Columns.KEY);
        }
    }

    record Base(String id, int pictures, List<Page> pages) {
        static Base of(String id, List<ProjectWorkbook.Table> tables) {
            List<Page> pages = new ArrayList<>();
            int pictures = 0;
            for (ProjectWorkbook.Table t : tables) {
                String name = t.name().length() > 31 ? t.name().substring(0, 31) : t.name();
                pages.add(new Page(name, t.type(), t.cols(), t.headerRow() ? t.header() : List.of(), t.rows().stream().map(r -> r.stream().map(Base::says).toList()).toList()));
                pictures += t.pictures().size();
            }
            return new Base(id, pictures, pages);
        }

        private static String says(Object v) {
            return switch (v) {
                case null -> "";
                case Xlsx.StyledCell c -> says(c.value());
                case Xlsx.Formula f -> CALC;
                case Xlsx.Link l -> l.text();
                default -> XlsxText.say(v);
            };
        }

        byte[] bytes() throws IOException {
            List<Object> l = new ArrayList<>();
            for (Page p : pages) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", p.name);
                m.put("type", p.type.name());
                m.put("cols", p.cols);
                m.put("header", p.header);
                m.put("rows", p.rows);
                l.add(m);
            }
            Map<String, Object> all = new LinkedHashMap<>();
            all.put("id", id);
            all.put("pictures", pictures);
            all.put("pages", l);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (GZIPOutputStream z = new GZIPOutputStream(out)) {
                z.write(Json.write(all).getBytes(StandardCharsets.UTF_8));
            }
            return out.toByteArray();
        }

        static Base read(byte[] b) throws IOException {
            Map<String, Object> m;
            try (GZIPInputStream z = new GZIPInputStream(new ByteArrayInputStream(b))) {
                m = Json.parseObject(new String(z.readAllBytes(), StandardCharsets.UTF_8));
            }
            List<Page> pages = new ArrayList<>();
            for (Object o : Json.list(m, "pages")) {
                Map<?, ?> p = (Map<?, ?>) o;
                List<List<String>> rows = new ArrayList<>();
                ((List<?>) p.get("rows")).forEach(r -> rows.add(words(r)));
                pages.add(new Page(String.valueOf(p.get("name")), SheetDef.Type.valueOf(String.valueOf(p.get("type"))), words(p.get("cols")), words(p.get("header")), rows));
            }
            return new Base(Json.str(m, "id", ""), (int) Json.num(m, "pictures", 0), pages);
        }

        private static List<String> words(Object l) {
            return ((List<?>) l).stream().map(String::valueOf).toList();
        }
    }

    // ------------------------------------------------------------------ what is in the file and was not written by JCrawl
    static Found compare(Base base, Path file) throws IOException {
        List<Cell> out = new ArrayList<>();
        Map<Integer, List<List<Object>>> own = new TreeMap<>();
        try (XlsxText x = new XlsxText(file)) {
            List<String> names = x.names();
            int[] at = new int[base.pages.size()];
            Set<Integer> used = new LinkedHashSet<>();
            for (int i = 0; i < at.length; i++) {
                at[i] = names.indexOf(base.pages.get(i).name);
                used.add(at[i]);
            }
            for (int i = 0; i < at.length; i++) {                 // a sheet with another name: the one with the same headings
                Page p = base.pages.get(i);
                for (int s = 0; s < names.size() && at[i] < 0 && !p.header.isEmpty(); s++) {
                    if (!used.contains(s) && Arrays.stream(columns(p.header, head(p.header, x.rows(s))).at).filter(c -> c >= 0).count() == p.header.size()) {
                        at[i] = s;
                        used.add(s);
                        out.add(new Cell(names.get(s), 0, "", "", "Tên sheet", p.name, names.get(s), true));
                    }
                }
            }
            int notes = 0;
            for (int i = 0; i < at.length; i++) {
                Page p = base.pages.get(i);
                int note = p.type == SheetDef.Type.BLANK ? notes++ : -1;
                if (at[i] < 0) {
                    out.add(new Cell(p.name, 0, "", "", "Sheet", p.name, "Bạn đã xóa sheet này", true));
                    continue;
                }
                List<List<Object>> rows = x.rows(at[i]);
                if (note >= 0) {
                    if (!says(rows).equals(says(p.rows))) {
                        own.put(note, rows);
                    }
                } else if (p.keyed()) {
                    keyed(p, names.get(at[i]), rows, out);
                } else {
                    lines(p, names.get(at[i]), rows, out);
                }
            }
            for (int s = 0; s < names.size(); s++) {
                if (!used.contains(s)) {
                    long n = x.rows(s).stream().filter(r -> !blank(r)).count();
                    out.add(new Cell(names.get(s), 0, "", "", "Sheet bạn thêm", "", n + " dòng", true));
                }
            }
            int pictures = x.pictures(), comments = x.comments();
            if (pictures > base.pictures) {
                out.add(new Cell("", 0, "", "", "Ảnh bạn dán", "", pictures - base.pictures + " ảnh", true));
            }
            if (comments > 0) {
                out.add(new Cell("", 0, "", "", "Ghi chú gắn vào ô", "", comments + " ghi chú", true));
            }
        }
        return new Found(out, own);
    }

    private static List<String> says(List<? extends List<?>> rows) {
        List<String> l = new ArrayList<>();
        rows.forEach(r -> l.add(line(r)));
        while (!l.isEmpty() && l.get(l.size() - 1).isEmpty()) {
            l.remove(l.size() - 1);
        }
        return l;
    }

    private static boolean blank(List<?> row) {
        return row.stream().allMatch(v -> norm(v).isEmpty());
    }

    private static String norm(Object v) {
        return v instanceof XlsxText.Calc || CALC.equals(v) ? CALC : XlsxText.say(v).strip();
    }

    private static String line(List<?> row) {
        List<String> l = new ArrayList<>(row.stream().map(HandEdits::norm).toList());
        while (!l.isEmpty() && l.get(l.size() - 1).isEmpty()) {
            l.remove(l.size() - 1);
        }
        return String.join("\t", l);
    }

    private static Object at(List<?> row, int col) {
        return col < 0 || col >= row.size() ? null : row.get(col);
    }

    /** {@code at}: where each column of JCrawl is now, -1 = taken out; {@code soft}: only guessed, its heading says something else. */
    private record Cols(int[] at, boolean[] soft) {
    }

    private static Cols columns(List<String> header, List<Object> row) {
        int[] at = new int[header.size()];
        Arrays.fill(at, -1);
        Set<Integer> used = new LinkedHashSet<>();
        for (int i = 0; i < at.length; i++) {
            String h = norm(header.get(i));
            for (int c = 0; c < row.size() && at[i] < 0; c++) {
                if (!used.contains(c) && norm(row.get(c)).equalsIgnoreCase(h)) {
                    at[i] = c;
                    used.add(c);
                }
            }
        }
        boolean[] soft = new boolean[at.length];
        for (int i = 0; i < at.length; i++) {                      // another heading between the same neighbours
            int before = i == 0 ? -1 : at[i - 1], c = before + 1;
            if (at[i] < 0 && (i == 0 || before >= 0) && !used.contains(c) && !norm(at(row, c)).isEmpty() && (i == at.length - 1 ? c >= row.size() - 1 : at[i + 1] == c + 1)) {
                at[i] = c;
                soft[i] = true;
                used.add(c);
            }
        }
        return new Cols(at, soft);
    }

    private static int headAt(List<String> header, List<List<Object>> rows) {
        int best = -1, most = Math.max(1, header.size() / 2 - 1);
        for (int r = 0; r < Math.min(30, rows.size()); r++) {
            int n = (int) Arrays.stream(columns(header, rows.get(r)).at).filter(c -> c >= 0).count();
            if (n > most) {
                most = n;
                best = r;
            }
        }
        return best;
    }

    private static List<Object> head(List<String> header, List<List<Object>> rows) {
        int r = headAt(header, rows);
        return r < 0 ? List.of() : rows.get(r);
    }

    private record Line(int row, boolean sure) {
    }

    private static void keyed(Page p, String sheet, List<List<Object>> rows, List<Cell> out) {
        int head = headAt(p.header, rows);
        if (head < 0) {
            if (rows.stream().anyMatch(r -> !blank(r)) || !p.rows.isEmpty()) {
                out.add(new Cell(sheet, 0, "", "", "Dòng tiêu đề", "", "Không còn dòng tiêu đề nên JCrawl không biết cột nào là cột nào", true));
            }
            return;
        }
        Cols cols = columns(p.header, rows.get(head));
        List<Integer> means = new ArrayList<>();                   // the columns that tell a row, as far as they are still there
        for (int i = 0; i < p.cols.size(); i++) {
            if (IDENTITY.contains(p.cols.get(i)) && cols.at[i] >= 0 && !cols.soft[i]) {
                means.add(i);
            }
            if (cols.soft[i]) {
                out.add(new Cell(sheet, head + 1, "", "", "Tên cột", p.header.get(i), norm(at(rows.get(head), cols.at[i])), true));
            }
        }
        Set<Integer> hidden = new LinkedHashSet<>();
        HELPERS.forEach(h -> hidden.add(p.cols.contains(h) ? cols.at[p.cols.indexOf(h)] : -1));
        int key = p.cols.indexOf(Columns.KEY);
        Map<String, Integer> byKey = new HashMap<>(), byLook = new HashMap<>();
        for (int r = 0; r < p.rows.size(); r++) {
            byKey.putIfAbsent(norm(at(p.rows.get(r), key)), r);
            byLook.merge(look(p.rows.get(r), means, null), r, (a, b) -> -1);
        }
        Map<Integer, List<Line>> of = new LinkedHashMap<>();
        for (int r = 0; r < rows.size(); r++) {
            List<Object> row = rows.get(r);
            if (r == head || blank(row)) {
                continue;
            }
            Integer k = r < head ? null : byKey.get(norm(at(row, cols.at[key])));
            String look = look(row, means, cols.at);
            Integer same = r < head || look.isBlank() ? null : byLook.get(look);
            if (k != null && (means.isEmpty() || look(p.rows.get(k), means, null).equals(look))) {
                of.computeIfAbsent(k, x -> new ArrayList<>()).add(new Line(r, true));
            } else if (same != null && same >= 0) {                // sorted without the hidden column
                of.computeIfAbsent(same, x -> new ArrayList<>()).add(new Line(r, true));
            } else if (k != null) {
                of.computeIfAbsent(k, x -> new ArrayList<>()).add(new Line(r, false));
            } else {
                out.add(added(sheet, r, row, hidden));
            }
        }
        int gone = 0;
        for (int b = 0; b < p.rows.size(); b++) {
            List<Line> l = of.get(b);
            if (l == null) {
                gone++;
                continue;
            }
            if (l.size() > 1 && l.stream().anyMatch(Line::sure)) {     // a copy of the row in which another API was typed
                for (Line x : l) {
                    if (!x.sure) {
                        out.add(added(sheet, x.row, rows.get(x.row), hidden));
                    }
                }
                l = l.stream().filter(Line::sure).toList();
            }
            cells(p, sheet, b, l, rows, cols, out);
        }
        if (gone > 0) {
            out.add(new Cell(sheet, 0, "", "", "Dòng bạn xóa", "", gone + " dòng", true));
        }
        beside(sheet, rows, head, cols.at, out);
    }

    private static String look(List<?> row, List<Integer> means, int[] at) {
        StringBuilder sb = new StringBuilder();
        for (int i : means) {
            sb.append(norm(at(row, at == null ? i : at[i]))).append('\n');
        }
        return sb.toString();
    }

    private static Cell added(String sheet, int r, List<Object> row, Set<Integer> hidden) {
        List<String> l = new ArrayList<>();
        for (int c = 0; c < row.size(); c++) {
            if (!hidden.contains(c) && !XlsxText.say(row.get(c)).isBlank()) {
                l.add(XlsxText.say(row.get(c)).strip());
            }
        }
        return new Cell(sheet, r + 1, "", "", "Dòng bạn thêm", "", String.join(", ", l), true);
    }

    private static void cells(Page p, String sheet, int b, List<Line> lines, List<List<Object>> rows, Cols cols, List<Cell> out) {
        List<String> was = p.rows.get(b);
        String row = norm(at(was, p.cols.indexOf(Columns.KEY)));
        for (int i = 0; i < p.cols.size(); i++) {
            if (cols.at[i] < 0 || HELPERS.contains(p.cols.get(i))) {
                continue;
            }
            String before = norm(at(was, i));
            Map<String, Integer> typed = new LinkedHashMap<>();
            for (Line l : lines) {
                Object v = at(rows.get(l.row), cols.at[i]);
                if (!before.equals(CALC) || !(v instanceof XlsxText.Calc)) {
                    String s = v instanceof XlsxText.Calc c && c.value() == null && !c.expr().isEmpty() ? "=" + c.expr() : XlsxText.say(v).strip();
                    if (!same(before, s)) {
                        typed.putIfAbsent(s, l.row);
                    }
                }
            }
            for (Map.Entry<String, Integer> t : typed.entrySet()) {
                boolean sure = typed.size() == 1 && !cols.soft[i] && lines.stream().allMatch(Line::sure);
                out.add(new Cell(sheet, t.getValue() + 1, row, p.cols.get(i), p.header.get(i), before.equals(CALC) ? "" : before, t.getKey(), sure));
            }
        }
    }

    private static boolean same(String was, String is) {
        return was.equals(is) || was.replace("\r\n", "\n").replace('\r', '\n').equals(is) || is.length() >= LONGEST && was.startsWith(is);
    }

    /** What stands in columns that are not from JCrawl. */
    private static void beside(String sheet, List<List<Object>> rows, int head, int[] at, List<Cell> out) {
        Set<Integer> ours = new LinkedHashSet<>();
        Arrays.stream(at).forEach(ours::add);
        int wide = rows.stream().mapToInt(List::size).max().orElse(0);
        for (int c = 0; c < wide; c++) {
            if (ours.contains(c)) {
                continue;
            }
            List<String> l = new ArrayList<>();
            int first = 0;
            for (int r = head + 1; r < rows.size(); r++) {
                String s = XlsxText.say(at(rows.get(r), c)).strip();
                if (!s.isEmpty()) {
                    first = first == 0 ? r + 1 : first;
                    l.add(s);
                }
            }
            String h = norm(at(rows.get(head), c));
            if (!l.isEmpty() || !h.isEmpty()) {
                out.add(new Cell(sheet, first == 0 ? head + 1 : first, "", "", "Cột bạn thêm", "", (h.isEmpty() ? "" : h + ": ")
                        + (l.isEmpty() ? "chưa có ô nào" : l.size() == 1 ? l.get(0) : l.size() + " ô, " + String.join(", ", l.subList(0, Math.min(3, l.size())))), true));
            }
        }
    }

    /** A sheet that is no list: lines that JCrawl has not written. The answer below a question is about that question. */
    private static void lines(Page p, String sheet, List<List<Object>> rows, List<Cell> out) {
        Map<String, Integer> left = new HashMap<>();
        Map<String, String> answers = new HashMap<>();
        if (!p.header.isEmpty()) {
            left.merge(line(p.header), 1, Integer::sum);
        }
        for (List<String> r : p.rows) {
            String id = p.type == SheetDef.Type.QA_DETAIL ? norm(at(r, 0)) : "";
            if (id.isEmpty()) {
                left.merge(line(r), 1, Integer::sum);
            } else {
                answers.put(id, norm(at(r, 2)));
            }
        }
        int more = 0;
        for (int r = 0; r < rows.size(); r++) {
            List<Object> row = rows.get(r);
            String id = norm(at(row, 0)), l = line(row);
            if (!id.isEmpty() && answers.containsKey(id)) {
                String s = XlsxText.say(at(row, 2)).strip();
                if (!same(answers.get(id), s)) {
                    out.add(new Cell(sheet, r + 1, id, Columns.Q_ANSWER, "Trả lời", answers.get(id), s, true));
                }
            } else if (!l.isEmpty() && left.merge(l, -1, Integer::sum) < 0 && more++ < LINES) {
                List<String> s = row.stream().map(v -> XlsxText.say(v).strip()).filter(v -> !v.isEmpty()).toList();
                out.add(new Cell(sheet, r + 1, "", "", "Dòng khác bản JCrawl ghi", "", String.join(", ", s), true));
            }
        }
        if (more > LINES) {
            out.add(new Cell(sheet, 0, "", "", "Dòng khác bản JCrawl ghi", "", more - LINES + " dòng nữa", true));
        }
    }

    // ------------------------------------------------------------------ what it means for the project
    static List<Change> changes(Collection<Cell> cells, ProjectData d) {
        return changes(cells, d, d.allQa().stream().filter(ProjectData.QaRef::local).map(q -> q.item().id()).collect(java.util.stream.Collectors.toSet()));
    }

    /**
     * Edits that the project says already are left out. In the order of the file, different edits of the same place one after the other.
     *
     * @param mine the questions that can be changed here; of the others only the answer
     */
    public static List<Change> changes(Collection<Cell> cells, ProjectData d, Set<String> mine) {
        Map<String, ProjectData.QaRef> asked = new HashMap<>();
        d.allQa().forEach(q -> asked.putIfAbsent(q.item().id(), q));
        Map<String, Change> out = new LinkedHashMap<>();
        Map<String, Set<String>> typed = new HashMap<>();
        for (Cell c : cells) {
            Change x = change(c, d, asked, mine);
            if (x == null) {
                continue;
            }
            if (c.row().isEmpty() || c.col().isEmpty()) {
                out.put("." + out.size(), x);
                continue;
            }
            typed.computeIfAbsent(x.at(), k -> new LinkedHashSet<>()).add(meant(x));
            out.merge(x.at() + "|" + meant(x), x, HandEdits::both);
        }
        Map<String, List<Change>> l = new LinkedHashMap<>();
        out.forEach((k, x) -> {
            boolean rival = x.can() && typed.getOrDefault(x.at(), Set.of()).size() > 1;
            l.computeIfAbsent(rival ? x.at() : k, y -> new ArrayList<>()).add(rival ? new Change(x.cell, x.sheets, x.field, x.letter, x.what, x.now, x.moved, true, x.no) : x);
        });
        return l.values().stream().flatMap(List::stream).toList();
    }

    private static String meant(Change x) {
        return x.can() ? x.says() : x.cell.typed();
    }

    /** The same edit in two sheets. */
    private static Change both(Change a, Change b) {
        List<String> s = new ArrayList<>(a.sheets);
        b.sheets.stream().filter(x -> !s.contains(x)).forEach(s::add);
        return new Change(a.cell.sure() ? a.cell : b.cell, s, a.field, a.letter, a.what, a.now, a.moved && b.moved, false, a.no);
    }

    private static Change change(Cell c, ProjectData d, Map<String, ProjectData.QaRef> asked, Set<String> mine) {
        List<String> in = c.sheet().isEmpty() ? List.of() : List.of(c.sheet());
        if (c.row().isEmpty() || c.col().isEmpty()) {
            return new Change(c, in, Field.NONE, "", "", "", false, false, switch (c.head()) {
                case "Dòng bạn thêm" -> "Dòng này không phải API đang có trong dự án";
                case "Dòng bạn xóa" -> "Xóa dòng trong Excel không xóa API";
                default -> "JCrawl không có chỗ cho phần này";
            });
        }
        return asked.containsKey(c.row()) ? question(c, in, d, asked.get(c.row()), mine) : api(c, in, d);
    }

    private static Change api(Cell c, List<String> in, ProjectData d) {
        ProjectData.Row r = d.row(c.row());
        if (r == null) {
            return new Change(c, in, Field.NONE, "", "", "", false, false, c.row().matches("R\\d+|K:.*") ? "API này không còn trong dự án" : "Câu hỏi này không còn trong dự án");
        }
        String what = (r.method + " " + r.path).strip(), col = c.col();
        if (col.startsWith(Columns.ACC_PREFIX)) {
            String l = col.substring(Columns.ACC_PREFIX.length());
            ProjectConfig.Account a = d.config().account(l);
            if (a == null || !d.letters().contains(l)) {
                return new Change(c, in, Field.STATUS, l, what, "", false, false, "Tài khoản này không còn trong dự án");
            }
            ProjectData.Cell is = r.cell(l);
            AccStatus was = AccStatus.parse(c.was()), typed = AccStatus.parse(c.typed());
            if (typed == is.status) {                                 // more words after the same result are no result
                return was != typed ? null : new Change(c, in, Field.NONE, "", what, "", false, false, "Kết quả vẫn vậy. Ghi thêm thì dùng cột Ghi chú");
            }
            String no = typed != null || c.typed().isEmpty() && is.manual ? "" : c.typed().isEmpty() ? "Kết quả này do JCrawl thấy khi gọi, xóa ô không đổi được"
                    : "JCrawl không hiểu chữ này. Ghi Đã gọi, Chưa gọi, Bị chặn, Lỗi, Đang làm hoặc Không test";
            return new Change(c, in, Field.STATUS, l, what, is.status.say, was != is.status, false, no);
        }
        return switch (col) {
            case Columns.NOTE -> words(c, in, Field.NOTE, what, r.note, "");
            case Columns.FN -> words(c, in, Field.NAME, what, r.name, "");
            case Columns.WHO -> words(c, in, Field.WHO, what, r.who, "");
            default -> new Change(c, in, Field.NONE, "", what, "", false, false, switch (col) {
                case Columns.STT, Columns.FOUND -> "Đổi số ở trang Danh sách API";
                case Columns.METHOD, Columns.PATH, Columns.HOST -> "Method, đường dẫn và host lấy từ request";
                case Columns.BRANCH -> "Đổi nhánh ở trang Cây";
                case Columns.TAGS -> "Đổi nhãn ở trang Cây";
                case Columns.BUGS -> "Sửa lỗi đã đánh dấu ở trang Lỗi";
                case Columns.QA, Columns.INFO -> "Sửa câu hỏi ở sheet Hỏi đáp hoặc trang Hỏi đáp";
                default -> "Cột này JCrawl tự tính";
            });
        };
    }

    private static Change question(Cell c, List<String> in, ProjectData d, ProjectData.QaRef q, Set<String> mine) {
        QaItem it = q.item();
        ProjectData.Row r = d.row(q.rowId());
        String what = Text.cut(it.question().isEmpty() ? it.code() : it.question(), 90) + (r == null ? "" : "\n" + r.method + " " + r.path);
        String no = mine.contains(it.id()) ? "" : q.local() ? "Câu hỏi của tài khoản khác. Mở workspace đó để sửa, ở đây chỉ ghi được câu trả lời"
                : "Câu hỏi của " + (q.member().isEmpty() ? "người khác" : q.member()) + ", bạn chỉ ghi được câu trả lời";
        return switch (c.col()) {
            case Columns.Q_ANSWER -> words(c, in, Field.ANSWER, what, it.answer(), "");
            case Columns.Q_QUESTION -> words(c, in, Field.QUESTION, what, it.question(), c.typed().isEmpty() ? "Câu hỏi không để trống được" : no);
            case Columns.Q_DUE -> {
                String day = day(c.typed());
                yield day.equals(it.due()) ? null : words(c, in, Field.DUE, what, it.due(), !day.isEmpty() || c.typed().isEmpty() ? no : "JCrawl không hiểu ngày này. Ghi như 31/12/2026");
            }
            case Columns.Q_STATUS -> picked(c, in, Field.Q_STATUS, what, it.status(), no);
            case Columns.Q_SEVERITY -> picked(c, in, Field.SEVERITY, what, it.severity(), no);
            case Columns.Q_ASKTO -> picked(c, in, Field.ASK_TO, what, it.askTo(), no);
            default -> new Change(c, in, Field.NONE, "", what, "", false, false, "Sửa phần này ở trang Hỏi đáp");
        };
    }

    private static Change words(Cell c, List<String> in, Field f, String what, String now, String no) {
        String is = norm(now);
        return is.equals(c.typed()) ? null : new Change(c, in, f, "", what, is, !same(c.was(), is) && !same(is, c.was()), false, no);
    }

    private static <E extends Enum<E>> Change picked(Cell c, List<String> in, Field f, String what, E now, String no) {
        E to = parse(now.getDeclaringClass(), c.typed());
        return to == now ? null : new Change(c, in, f, "", what, Labels.VI.of(now), !Labels.VI.of(now).equalsIgnoreCase(c.was()), false, to != null ? no
                : "JCrawl không hiểu chữ này. Ghi " + String.join(", ", Arrays.stream(now.getDeclaringClass().getEnumConstants()).map(Labels.VI::of).toList()));
    }

    static <E extends Enum<E>> E parse(Class<E> of, String text) {
        for (E e : of.getEnumConstants()) {
            if (Labels.VI.of(e).equalsIgnoreCase(Text.nz(text).strip())) {
                return e;
            }
        }
        return null;
    }

    /** "31/12/2026", "2026-12-31" as the project keeps days, "" = none. */
    static String day(String typed) {
        for (String f : List.of("yyyy-M-d", "d/M/yyyy", "d-M-yyyy", "d.M.yyyy")) {
            try {
                return LocalDate.parse(Text.nz(typed).strip(), DateTimeFormatter.ofPattern(f)).toString();
            } catch (DateTimeParseException e) {
                // the next way of writing it
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ into the project
    /** The records for what is said about APIs, and for answers to somebody else's questions. */
    public static List<SyncRecord> records(Collection<Change> take, ProjectData d, String by, Set<String> mine) {
        Map<String, SyncRecord> out = new LinkedHashMap<>();
        for (Change c : take) {
            ProjectData.Row r = d.row(c.cell.row());
            SyncRecord x = !c.can() ? null : switch (c.field) {
                case STATUS -> r == null ? null : RowEdits.status(r, c.letter, AccStatus.parse(c.cell.typed()), by);
                case NOTE -> r == null ? null : RowEdits.note(r, c.cell.typed(), by);
                case NAME -> r == null ? null : RowEdits.name(r, c.cell.typed(), by);
                case WHO -> r == null ? null : RowEdits.who(r, c.cell.typed(), by);
                case ANSWER -> mine.contains(c.cell.row()) ? null : SyncRecord.of(SyncRecord.QANS + ":" + c.cell.row(), by, "", Map.of("answer", c.cell.typed(), "via", "File tổng"), by);
                default -> null;
            };
            if (x != null) {
                out.put(x.id(), x);
            }
        }
        return new ArrayList<>(out.values());
    }

    /** What is said about a question of one's own; null = this is about something else. */
    public static UnaryOperator<QaItem.Edit> question(Change c, String by) {
        String s = c.cell.typed();
        return !c.can() ? null : switch (c.field) {
            case QUESTION -> e -> e.question(s);
            case ANSWER -> e -> s.isEmpty() ? e.answer("", "", 0) : e.answer(s, by, 0).answered();
            case DUE -> e -> e.due(day(s));
            case Q_STATUS -> e -> e.status(Objects.requireNonNull(parse(QaItem.Status.class, s)));
            case SEVERITY -> e -> e.severity(Objects.requireNonNull(parse(QaItem.Severity.class, s)));
            case ASK_TO -> e -> e.askTo(Objects.requireNonNull(parse(QaItem.AskTo.class, s)));
            default -> null;
        };
    }

    /** "3 trạng thái, 1 ghi chú" */
    public static String count(Collection<Change> l) {
        Map<String, Integer> n = new LinkedHashMap<>();
        Function<Field, String> says = f -> switch (f) {
            case STATUS -> "trạng thái";
            case NOTE -> "ghi chú";
            case NAME -> "tên chức năng";
            case WHO -> "người được giao";
            case ANSWER -> "câu trả lời";
            case NONE -> "phần khác";
            default -> "chỗ trong câu hỏi";
        };
        l.forEach(c -> n.merge(says.apply(c.field), 1, Integer::sum));
        List<String> out = new ArrayList<>();
        n.forEach((k, v) -> out.add(v + " " + k));
        return String.join(", ", out);
    }
}
