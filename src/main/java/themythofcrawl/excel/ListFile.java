package themythofcrawl.excel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetList.Columns;

/** V_16.17: an Excel file looked at before it is taken as the standard list: its sheets, and which column is what. */
public final class ListFile {
    /** What a list has, in the order it is asked. */
    public static final List<String> FIELDS = List.of("path", "method", "stt", "position");

    public final Path path;
    public final List<String> sheets;
    public final int sheet;
    public final List<List<Object>> rows;
    public final Columns guess;

    private ListFile(Path path, List<String> sheets, int sheet, List<List<Object>> rows, Columns guess) {
        this.path = path;
        this.sheets = sheets;
        this.sheet = sheet;
        this.rows = rows;
        this.guess = guess;
    }

    /** Off the EDT. The sheet with the list is found; {@code was} (may be null) is the list in use: its sheet and its columns come first. */
    public static ListFile open(Path file, TargetList was) throws IOException {
        List<String> names;
        try {
            if (!Files.isRegularFile(file)) {
                throw new NoSuchFileException(file.toString());
            }
            names = Xlsx.sheetNames(file);
        } catch (NoSuchFileException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new IOException(why(file), e);
        }
        ListFile best = null;
        int most = -1, known = was == null ? -1 : names.indexOf(was.sheet());
        for (int i = 0; i < names.size(); i++) {
            ListFile f = sheet(file, names, i, was);
            int n = f.rowsWith(f.guess);
            if (i == known && n > 0) {
                return f;
            }
            if (n > most) {
                best = f;
                most = n;
            }
        }
        if (best == null) {
            throw new IOException("File này không có sheet nào.");
        }
        return best;
    }

    public static ListFile sheet(Path file, List<String> names, int i, TargetList was) throws IOException {
        List<List<Object>> rows;
        try {
            rows = Xlsx.read(file, i).rows();
        } catch (IOException | RuntimeException e) {
            throw new IOException(why(file), e);
        }
        return new ListFile(file, List.copyOf(names), i, rows, guess(rows, was));
    }

    /** V_16.18: the same file with the columns the user says. */
    public ListFile as(Columns c) {
        return new ListFile(path, sheets, sheet, rows, c);
    }

    private static String why(Path file) {
        String n = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (n.endsWith(".xls") || n.endsWith(".csv") || n.endsWith(".xlsb") || n.endsWith(".ods")) {
            return "Chỉ đọc được file .xlsx. Mở file này bằng Excel rồi lưu lại thành .xlsx.";
        }
        return "Không đọc được file này. File có thể bị hỏng, đang được lưu dở, hoặc có đặt mật khẩu.";
    }

    // ------------------------------------------------------------------ columns
    /** By the headers it was read with before, by usual headers, or by what the cells look like. */
    static Columns guess(List<List<Object>> rows, TargetList was) {
        Columns usual = TargetList.detectColumns(rows);
        if (was != null && was.headers().size() == 4) {
            Columns same = byHeaders(rows, was.headers());
            if (same != null && (usual.headerRow() < 0 || same.cols().size() >= usual.cols().size())) {
                return same;
            }
        }
        return usual.headerRow() >= 0 && look(rows, usual.headerRow() + 1, usual.cols().get("path")) ? usual : byCells(rows);
    }

    /** A column named "API" may hold names while the paths stand elsewhere. */
    private static boolean look(List<List<Object>> rows, int from, int col) {
        for (int r = from; r < rows.size(); r++) {
            if (path(cell(rows.get(r), col))) {
                return true;
            }
        }
        return false;
    }

    /** The order of {@link TargetList#headers}: STT, method, path, position. */
    private static Columns byHeaders(List<List<Object>> rows, List<String> headers) {
        String[] f = {"stt", "method", "path", "position"};
        for (int r = 0; r < Math.min(30, rows.size()); r++) {
            Map<String, Integer> cols = new HashMap<>();
            for (int c = 0; c < rows.get(r).size(); c++) {
                String h = Text.nz(cell(rows.get(r), c)).trim();
                for (int i = 0; i < f.length; i++) {
                    if (!h.isEmpty() && h.equalsIgnoreCase(headers.get(i).trim())) {
                        cols.putIfAbsent(f[i], c);
                    }
                }
            }
            if (cols.containsKey("path") && look(rows, r + 1, cols.get("path"))) {
                return new Columns(r, cols, texts(rows.get(r)));
            }
        }
        return null;
    }

    /** No header we know: the column with the most paths, beside it one with methods, before it one that counts up. */
    private static Columns byCells(List<List<Object>> rows) {
        int width = rows.stream().mapToInt(List::size).max().orElse(0), end = Math.min(rows.size(), 400);
        int path = -1, most = 0;
        for (int c = 0; c < width; c++) {
            int n = 0;
            for (int r = 0; r < end; r++) {
                n += path(cell(rows.get(r), c)) ? 1 : 0;
            }
            if (n > most) {
                path = c;
                most = n;
            }
        }
        Map<String, Integer> cols = new HashMap<>();
        if (path < 0) {
            return new Columns(-1, cols, List.of());
        }
        cols.put("path", path);
        int first = 0;
        while (!path(cell(rows.get(first), path))) {
            first++;
        }
        int methods = 0, numbers = 0;
        for (int c = 0; c < width; c++) {
            int m = 0, n = 0;
            long last = Long.MIN_VALUE;
            for (int r = first; r < end && c != path; r++) {
                if (!path(cell(rows.get(r), path))) {
                    continue;
                }
                Object v = cell(rows.get(r), c);
                m += !Text.blank(v) && !PathMatch.methods(v).equals(List.of(PathMatch.ANY_METHOD)) ? 1 : 0;
                Long w = TargetList.whole(v);
                if (w != null) {
                    n += w > last ? 1 : 0;
                    last = w;
                }
            }
            if (m > methods && m * 2 >= most) {
                cols.put("method", c);
                methods = m;
            } else if (n > numbers && n * 5 >= most * 4) {
                cols.put("stt", c);
                numbers = n;
            }
        }
        return new Columns(first - 1, cols, first > 0 ? texts(rows.get(first - 1)) : List.of());
    }

    private static boolean path(Object v) {
        String s = Text.nz(v).trim();
        return s.startsWith("/") && s.length() > 1 && !s.startsWith("//") || s.regionMatches(true, 0, "http://", 0, 7) || s.regionMatches(true, 0, "https://", 0, 8)
                || s.matches("(?i)(GET|POST|PUT|PATCH|DELETE)\\s+/\\S.*") || s.matches("[\\w{}.-]+(/[\\w{}.:-]+)+");
    }

    private static List<String> texts(List<Object> row) {
        List<String> l = new ArrayList<>();
        row.forEach(v -> l.add(Text.nz(v).trim()));
        return l;
    }

    static Object cell(List<Object> row, Integer c) {
        return c == null || c < 0 || c >= row.size() ? null : row.get(c);
    }

    /** The columns to choose from, "A: STT"; a column with no header has the letter alone. */
    public List<String> columns() {
        int width = rows.stream().mapToInt(List::size).max().orElse(0);
        List<String> l = new ArrayList<>();
        for (int c = 0; c < width; c++) {
            String h = guess.headerRow() >= 0 && c < guess.headers().size() ? guess.headers().get(c).replaceAll("\\s+", " ") : "";
            l.add(name(c) + (h.isEmpty() ? "" : ": " + Text.cut(h, 40)));
        }
        return l;
    }

    static String name(int c) {
        StringBuilder sb = new StringBuilder();
        for (int n = c + 1; n > 0; n = (n - 1) / 26) {
            sb.insert(0, (char) ('A' + (n - 1) % 26));
        }
        return sb.toString();
    }

    /** What stands in a column, taken from the first line that is an API and has something there. */
    public String example(Columns c, String field) {
        Integer col = c.cols().get(field);
        if (col == null) {
            return "";
        }
        for (int r = c.headerRow() + 1; r < rows.size(); r++) {
            Object v = cell(rows.get(r), col);
            if (!Text.blank(v) && (!"path".equals(field) || String.valueOf(v).contains("/"))) {
                return field.equals("stt") && TargetList.whole(v) != null ? String.valueOf(TargetList.whole(v)) : String.valueOf(v).trim();
            }
        }
        return "";
    }

    /** {@code col} -1 = the file does not have this. A column stands for one thing: another field that had it loses it. */
    public Columns with(Columns c, String field, int col) {
        Map<String, Integer> m = new HashMap<>(c.cols());
        m.values().removeIf(v -> v == col);
        m.remove(field);
        if (col >= 0) {
            m.put(field, col);
        }
        return new Columns(c.headerRow(), m, c.headers());
    }

    public int rowsWith(Columns c) {
        return c.cols().get("path") == null ? 0 : TargetList.fromRows(rows, "", "", c).size();
    }

    // ------------------------------------------------------------------ the list
    /** @param again what is different from the list in use; its {@code list()} is the one to take */
    public record Plan(TargetList raw, ListReload.Result again, Map<Integer, List<ListCheck.Problem>> problems, boolean other) {
        public TargetList list() {
            return again.list();
        }

        public int wrong() {
            return problems.size();
        }

        /** One answer more. */
        public Plan fixed(ListCheck.Problem p, ListCheck.Fix f) {
            TargetList now = ListCheck.fix(list(), p, f);
            return new Plan(raw, new ListReload.Result(now, left(again.added(), now), again.removed(), again.changed(), again.again()), ListCheck.of(now), other);
        }

        private static List<TargetEntry> left(List<TargetEntry> l, TargetList now) {
            Set<Integer> have = new HashSet<>();
            now.entries().forEach(e -> have.add(e.rowNo()));
            return l.stream().filter(e -> have.contains(e.rowNo())).map(e -> now.row(e.rowNo())).toList();
        }
    }

    public Plan plan(Columns c, TargetList was) {
        TargetList raw = TargetList.fromRows(c.cols().containsKey("path") ? rows : List.of(), path.getFileName().toString(), sheets.get(sheet), c)
                .withFile(path.toAbsolutePath().toString(), "", sheet);
        ListReload.Result r = ListReload.of(was, raw);
        boolean other = was != null && !raw.entries().isEmpty() && r.added().size() == r.list().size();      // nothing of the old one is in it
        if (other) {
            r = new ListReload.Result(raw, r.added(), r.removed(), List.of(), 0);
        }
        return new Plan(raw, r, ListCheck.of(r.list()), other);
    }
}
