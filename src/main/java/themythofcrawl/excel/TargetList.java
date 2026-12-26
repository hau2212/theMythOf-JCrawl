package themythofcrawl.excel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/** The API list from the user's Excel file: answers 'which row does METHOD /path belong to?'. */
public final class TargetList {
    public enum QueryMode { IGNORE, NAMES, VALUES }

    private static final Map<String, Set<String>> ALIASES = Map.of(
            "stt", Set.of("stt", "no", "no.", "#", "so thu tu", "so tt", "index", "idx", "order", "id"),
            "method", Set.of("method", "protocol", "phuong thuc", "http method", "verb", "methods", "request method"),
            "path", Set.of("path", "url", "endpoint", "api", "uri", "duong dan", "link", "route", "api path"),
            "position", Set.of("position", "vi tri", "location", "vi tri tim thay", "man hinh", "screen", "feature",
                    "chuc nang", "nhanh", "branch"));
    private static final String[] FIELDS = {"stt", "method", "path", "position"};

    private final List<TargetEntry> entries;
    private final String source;
    private final String sheet;
    private final List<String> headers;
    private final Map<String, List<TargetEntry>> byMethod = new HashMap<>();
    /** V_11.6: where the file lives (full path), a copy kept in the project folder, and the sheet index. */
    private volatile String file = "";
    private volatile String copy = "";
    private volatile int sheetIndex;
    /** V_16.17: what the counters of this file are kept under, "" = worked out. The file can be loaded again with other rows. */
    private volatile String sign = "";
    /** V_16.17: the next number a new row of the file is known by; one of a row that is gone is not used again. */
    private volatile int nextRow = 1;
    /** V_16.17: "12:SAME" the user said that row 12 is right as it is. */
    private final Set<String> kept = new java.util.TreeSet<>();
    /** V_16.17: what was put right here; the file itself is never written. */
    private final List<Edit> edits = new ArrayList<>();

    private volatile long loadedAt;
    private volatile Map<Integer, TargetEntry> byRow;

    /** Just read: lines of the file without a number, which got one here. */
    private Set<Integer> auto = Set.of();

    Set<Integer> auto() {
        return auto;
    }

    /** One thing put right: {@code was} is what the file says, {@code now} "" = the row was taken out. */
    public record Edit(int row, String field, String path, String was, String now) {
    }

    public TargetList(List<TargetEntry> entries, String source, String sheet, List<String> headers) {
        this.entries = List.copyOf(entries);
        this.source = Text.nz(source);
        this.sheet = Text.nz(sheet);
        this.headers = headers == null ? List.of("STT", "PROTOCOL", "PATH", "POSITION") : List.copyOf(headers);
        for (TargetEntry e : this.entries) {
            nextRow = Math.max(nextRow, e.rowNo() + 1);
            for (String m : e.methods()) {
                byMethod.computeIfAbsent(m, k -> new ArrayList<>()).add(e);
            }
        }
    }

    public List<TargetEntry> entries() { return entries; }
    public String source() { return source; }
    public String file() { return file; }
    public String copy() { return copy; }
    public int sheetIndex() { return sheetIndex; }

    /** V_11.6: remembers the file this list was read from (so an API can open it at its row). */
    public TargetList withFile(String path, String projectCopy, int index) {
        file = Text.nz(path);
        copy = Text.nz(projectCopy);
        sheetIndex = Math.max(0, index);
        return this;
    }

    /** V_16.17: when the file was loaded, 0 = not known. */
    public long loadedAt() { return loadedAt; }

    public TargetList loadedAt(long ms) {
        loadedAt = ms;
        return this;
    }

    public String sheet() { return sheet; }
    public List<String> headers() { return headers; }
    public int size() { return entries.size(); }

    /** Identity used to keep the hit counters of this file across reloads. */
    public String signature() {
        return sign.isEmpty() ? source + "|" + sheet + "|" + entries.size() : sign;
    }

    public Set<String> kept() { return java.util.Collections.unmodifiableSet(kept); }
    public List<Edit> edits() { return java.util.Collections.unmodifiableList(edits); }
    public int nextRow() { return nextRow; }

    /** The same file with other rows. */
    public TargetList with(List<TargetEntry> rows, Collection<String> right, List<Edit> changed) {
        TargetList t = new TargetList(rows, source, sheet, headers).withFile(file, copy, sheetIndex).loadedAt(loadedAt);
        t.sign = signature();
        t.nextRow = Math.max(t.nextRow, nextRow);
        t.kept.addAll(right);
        t.edits.addAll(changed);
        return t;
    }

    /** V_16.20: the same rows, known by other numbers. */
    TargetList numbered(List<TargetEntry> rows, Map<Integer, Integer> to, int next, String signature) {
        TargetList t = with(rows, kept, edits.stream().map(e -> new Edit(to.getOrDefault(e.row(), e.row()), e.field(), e.path(), e.was(), e.now())).toList());
        t.sign = signature;
        t.nextRow = Math.max(t.nextRow, next);
        return t;
    }

    /** This file goes on where {@code before} stopped: its counters, what was put right in it, and the numbers of its rows. */
    public TargetList after(TargetList before, List<TargetEntry> rows, Collection<String> right, List<Edit> changed) {
        TargetList t = with(rows, right, changed);
        t.sign = before.signature();
        t.nextRow = Math.max(t.nextRow, before.nextRow);
        return t;
    }

    public TargetEntry row(int rowNo) {
        Map<Integer, TargetEntry> m = byRow;
        if (m == null) {
            m = new HashMap<>();
            for (TargetEntry e : entries) {
                m.putIfAbsent(e.rowNo(), e);
            }
            byRow = m;
        }
        return m.get(rowNo);
    }

    /** Returns a copy of this TargetList with the specified row's path updated (preserving STT, methods, position). */
    public TargetList withReplacedPath(int rowNo, String newPath) {
        List<TargetEntry> next = new ArrayList<>(entries.size());
        List<Edit> changed = new ArrayList<>(edits);
        for (TargetEntry e : entries) {
            if (e.rowNo() == rowNo && !e.path().equals(newPath)) {
                changed.add(new Edit(rowNo, "path", e.path(), e.path(), newPath));
                next.add(e.withPath(newPath));
            } else {
                next.add(e);
            }
        }
        return with(next, kept, changed);
    }

    /**
     * Best row for this request. A row only matches if its host (full URL in the file) agrees and, with
     * query mode NAMES / VALUES, if the request carries the row's query parameters. Ranking: exact before
     * prefixed, then rows naming this host, more query constraints, more literal segments, earlier rows.
     */
    public TargetEntry match(String method, String path, boolean allowPrefix, String host, boolean idsAsParams,
                             QueryMode queryMode) {
        String p = PathMatch.normalize(path);
        Map<String, List<String>> params = Text.nz(path).contains("?") ? PathMatch.parseQuery(path) : Map.of();
        String reqHost = Text.blank(host) ? null : PathMatch.bareHost(host);
        String m = Text.nz(method).toUpperCase(Locale.ROOT);
        List<TargetEntry> candidates = new ArrayList<>();
        if (allowPrefix) {
            candidates.addAll(byMethod.getOrDefault(m, List.of()));
            candidates.addAll(byMethod.getOrDefault(PathMatch.ANY_METHOD, List.of()));
        } else {
            Heads h = heads(idsAsParams);
            h.fit(m, p, candidates);
            h.fit(PathMatch.ANY_METHOD, p, candidates);
        }
        TargetEntry best = null;
        int[] bestKey = null;
        for (TargetEntry e : candidates) {
            if (e.host() != null && reqHost != null && !e.host().equals(reqHost)) {
                continue;
            }
            PathMatch.Template t = e.patterns(idsAsParams);
            int kind;
            if (t.is(p)) {
                kind = 2;
            } else if (allowPrefix && t.prefixed().matcher(p).matches()) {
                kind = 1;
            } else {
                continue;
            }
            boolean useQuery = queryMode != QueryMode.IGNORE && !e.query().isEmpty();
            // V_11.6: the query only CHOOSES between rows of the same path; a row whose query does not fit still
            // matches when no better row does (so /x?type=2 is not a "new API" when the sheet only lists /x?type=1)
            boolean queryFits = !useQuery || e.queryOk(params, queryMode == QueryMode.NAMES ? "names" : "values");
            int[] key = {queryFits ? 1 : 0, kind, e.host() != null && reqHost != null ? 1 : 0, useQuery && queryFits ? e.query().size() : 0,
                e.patterns(idsAsParams).literal(), -e.line()};
            if (bestKey == null || compare(key, bestKey) > 0) {
                best = e;
                bestKey = key;
            }
        }
        return best;
    }

    /** A row and where it stands among the rows of its method. */
    private record At(int no, TargetEntry row) {
    }

    /**
     * V_16.21: the rows by what their path begins with (up to the first placeholder): a request is compared with the few rows that can
     * fit instead of with all of them.
     */
    private record Heads(int catalog, Map<String, Map<String, List<At>>> rows) {
        /** Without the case, letter by letter, as {@link String#regionMatches} looks at them. */
        static String fold(String s) {
            char[] c = s.toCharArray();
            for (int i = 0; i < c.length; i++) {
                c[i] = Character.toLowerCase(Character.toUpperCase(c[i]));
            }
            return new String(c);
        }

        /** In the order of the file. A beginning ends before a slash, behind one, or where the path ends. */
        void fit(String method, String path, List<TargetEntry> out) {
            Map<String, List<At>> by = rows.get(method);
            if (by == null) {
                return;
            }
            String p = fold(path);
            List<At> found = new ArrayList<>();
            for (int i = 0; i <= p.length(); i++) {
                if (i == p.length() || p.charAt(i) == '/') {
                    found.addAll(by.getOrDefault(p.substring(0, i), List.of()));
                    if (i < p.length()) {
                        found.addAll(by.getOrDefault(p.substring(0, i + 1), List.of()));
                    }
                }
            }
            found.sort(java.util.Comparator.comparingInt(At::no));
            found.forEach(a -> out.add(a.row));
        }
    }

    private volatile Heads plain, withIds;

    private Heads heads(boolean ids) {
        Heads h = ids ? withIds : plain;
        int catalog = PathMatch.catalogVersion();
        if (h == null || h.catalog != catalog) {
            Map<String, Map<String, List<At>>> rows = new HashMap<>();
            byMethod.forEach((m, l) -> {
                Map<String, List<At>> by = new HashMap<>();
                for (int i = 0; i < l.size(); i++) {
                    by.computeIfAbsent(Heads.fold(l.get(i).patterns(ids).head()), k -> new ArrayList<>(1)).add(new At(i, l.get(i)));
                }
                rows.put(m, by);
            });
            h = new Heads(catalog, rows);
            if (ids) {
                withIds = h;
            } else {
                plain = h;
            }
        }
        return h;
    }

    private static int compare(int[] a, int[] b) {
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) {
                return Integer.compare(a[i], b[i]);
            }
        }
        return 0;
    }

    /** Rows declaring the same method(s) + path as an earlier row: [duplicate, first]. */
    public List<TargetEntry[]> duplicates() {
        Map<String, TargetEntry> seen = new HashMap<>();
        List<TargetEntry[]> out = new ArrayList<>();
        for (TargetEntry e : entries) {
            List<String> ms = new ArrayList<>(e.methods());
            ms.sort(null);
            StringBuilder q = new StringBuilder();
            for (String[] kv : e.query()) {
                q.append(kv[0]).append('=').append(kv[1]).append('&');
            }
            StringBuilder path = new StringBuilder();
            for (String s : e.segments()) {      // {id} and {ma} take the same calls, one the user limited to numbers does not
                PathMatch.Segment x = PathMatch.segment(s, false);
                path.append('/').append(x.literal() ? s.toLowerCase(Locale.ROOT) : x.regex());
            }
            String key = ms + "|" + path + "|" + q + "|" + e.host();
            TargetEntry first = seen.putIfAbsent(key, e);
            if (first != null) {
                out.add(new TargetEntry[] {e, first});
            }
        }
        return out;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", source);
        m.put("sheet", sheet);
        m.put("file", file);
        m.put("copy", copy);
        m.put("sheet_index", sheetIndex);
        if (loadedAt > 0) {
            m.put("loaded_at", loadedAt);
        }
        m.put("headers", headers);
        List<Object> es = new ArrayList<>();
        for (TargetEntry e : entries) {
            es.add(e.toMap());
        }
        m.put("entries", es);
        if (!sign.isEmpty()) {
            m.put("sign", sign);
        }
        if (nextRow > 1 + entries.stream().mapToInt(TargetEntry::rowNo).max().orElse(0)) {
            m.put("next_row", nextRow);
        }
        if (!kept.isEmpty()) {
            m.put("kept", new ArrayList<>(kept));
        }
        if (!edits.isEmpty()) {
            List<Object> l = new ArrayList<>();
            for (Edit e : edits) {
                l.add(List.of(e.row, e.field, e.path, e.was, e.now));
            }
            m.put("edits", l);
        }
        return Json.write(m);
    }

    private static final Map<String, TargetList> PARSED = new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, TargetList> e) {
            return size() > 8;
        }
    };

    /** V_16.17: as {@link #fromJson}; the same text gives the same list, so accounts with one list can be told by it. */
    public static TargetList parsed(String text) {
        synchronized (PARSED) {
            TargetList t = PARSED.get(text);
            if (t == null) {
                t = fromJson(text);
                PARSED.put(text, t);
            }
            return t;
        }
    }

    @SuppressWarnings("unchecked")
    public static TargetList fromJson(String text) {
        Map<String, Object> m = Json.parseObject(text);
        List<TargetEntry> es = new ArrayList<>();
        List<Object> raw = Json.list(m, "entries");
        for (int i = 0; i < raw.size(); i++) {
            Map<String, Object> d = (Map<String, Object>) raw.get(i);
            List<String> methods = new ArrayList<>();
            for (Object o : Json.list(d, "methods")) {
                methods.add(String.valueOf(o));
            }
            if (methods.isEmpty()) {
                methods.add(PathMatch.ANY_METHOD);
            }
            Object stt = d.get("stt");
            es.add(new TargetEntry(stt, methods, Json.str(d, "path", "/"), Json.str(d, "position", ""),
                    (int) Json.num(d, "row", i + 1), (int) Json.num(d, "line", Json.num(d, "row", i + 1)), Json.str(d, "wrong_method", "")));
        }
        List<String> headers = new ArrayList<>();
        for (Object o : Json.list(m, "headers")) {
            headers.add(String.valueOf(o));
        }
        TargetList t = new TargetList(es, Json.str(m, "source", ""), Json.str(m, "sheet", ""), headers.isEmpty() ? null : headers)
                .withFile(Json.str(m, "file", ""), Json.str(m, "copy", ""), (int) Json.num(m, "sheet_index", 0)).loadedAt(Json.num(m, "loaded_at", 0));
        t.sign = Json.str(m, "sign", "");
        t.nextRow = Math.max(t.nextRow, (int) Json.num(m, "next_row", 0));
        for (Object o : Json.list(m, "kept")) {
            t.kept.add(String.valueOf(o));
        }
        for (Object o : Json.list(m, "edits")) {
            if (o instanceof List<?> l && l.size() == 5 && l.get(0) instanceof Number n) {
                t.edits.add(new Edit(n.intValue(), String.valueOf(l.get(1)), String.valueOf(l.get(2)), String.valueOf(l.get(3)), String.valueOf(l.get(4))));
            }
        }
        return t;
    }

    /** Header row index (-1 when none), column of each field, header texts. */
    public record Columns(int headerRow, Map<String, Integer> cols, List<String> headers) {
    }

    public static Columns detectColumns(List<List<Object>> rows) {
        for (int r = 0; r < Math.min(15, rows.size()); r++) {
            List<Object> row = rows.get(r);
            Map<String, Integer> cols = new HashMap<>();
            for (int c = 0; c < row.size(); c++) {
                Object v = row.get(c);
                if (v == null) {
                    continue;
                }
                String folded = Text.fold(v);
                for (String f : FIELDS) {
                    if (!cols.containsKey(f) && ALIASES.get(f).contains(folded)) {
                        cols.put(f, c);
                    }
                }
            }
            if (cols.containsKey("path")) {
                List<String> hs = new ArrayList<>();
                for (Object v : row) {
                    hs.add(v == null ? "" : String.valueOf(v));
                }
                return new Columns(r, cols, hs);
            }
        }
        return new Columns(-1, Map.of("stt", 0, "method", 1, "path", 2, "position", 3),
                List.of("STT", "PROTOCOL", "PATH", "POSITION"));
    }

    /** Rows of a sheet -> list (rows without a path containing '/' or an http URL are skipped). */
    public static TargetList fromRows(List<List<Object>> rows, String source, String sheet) {
        return fromRows(rows, source, sheet, detectColumns(rows));
    }

    /** {@code c}: which column is what, as the user said. */
    public static TargetList fromRows(List<List<Object>> rows, String source, String sheet, Columns c) {
        List<TargetEntry> es = new ArrayList<>();
        Set<Integer> auto = new java.util.HashSet<>();
        Set<Long> used = new java.util.HashSet<>();
        long max = 0;
        for (int r = c.headerRow() + 1; r < rows.size(); r++) {
            Long n = pathOf(rows.get(r), c) == null ? null : whole(cell(rows.get(r), c.cols().get("stt")));
            if (n != null) {
                used.add(n);
                max = Math.max(max, n);
            }
        }
        for (int r = c.headerRow() + 1; r < rows.size(); r++) {
            List<Object> row = rows.get(r);
            String text = pathOf(row, c);
            if (text == null) {
                continue;
            }
            Object stt = cell(row, c.cols().get("stt"));
            if (Text.blank(stt)) {      // its place in the file, but never the number of another row
                long n = (long) es.size() + 1;
                stt = used.add(n) ? n : ++max;
                used.add((Long) stt);
                max = Math.max(max, (Long) stt);
                auto.add(r + 1);
            }
            Object method = cell(row, c.cols().get("method"));
            java.util.regex.Matcher line = REQUEST.matcher(text);
            // "GET /api/a" in one cell: as it stands no request would ever match it. With another method beside it the user is asked
            if (line.matches() && (Text.blank(method) || line.group(1).equalsIgnoreCase(String.valueOf(method).trim()))) {
                method = line.group(1);
                text = line.group(2);
            }
            List<String> ms = PathMatch.methods(method);
            es.add(new TargetEntry(stt, ms, text, Text.nz(cell(row, c.cols().get("position"))), r + 1,
                    ms.equals(List.of(PathMatch.ANY_METHOD)) && !ANY.contains(Text.fold(Text.nz(method)).trim()) ? String.valueOf(method).trim() : ""));
        }
        List<String> headers = new ArrayList<>();
        String[] defaults = {"STT", "PROTOCOL", "PATH", "POSITION"};
        for (int i = 0; i < FIELDS.length; i++) {
            Integer col = c.cols().get(FIELDS[i]);
            String h = defaults[i];
            if (c.headerRow() >= 0 && col != null && col < c.headers().size() && !c.headers().get(col).isEmpty()) {
                h = c.headers().get(col);
            }
            headers.add(h);
        }
        TargetList t = new TargetList(es, source, sheet, headers);
        t.auto = Set.copyOf(auto);
        return t;
    }

    private static final java.util.regex.Pattern REQUEST = java.util.regex.Pattern.compile(
            "(?i)[\\[(]?(" + String.join("|", PathMatch.HTTP_METHODS) + ")[\\])]?\\s*[:-]?\\s+(/\\S.*?|https?://\\S.*?|\\{\\S.*?)(\\s+HTTP/[\\d.]+)?");

    /** Null = this row is no API. */
    private static String pathOf(List<Object> row, Columns c) {
        Object raw = cell(row, c.cols().get("path"));
        String text = Text.blank(raw) ? "" : String.valueOf(raw).trim();
        return text.contains("/") || text.toLowerCase(Locale.ROOT).startsWith("http") ? text : null;
    }

    static Long whole(Object stt) {
        String s = Text.nz(stt).trim();
        return s.matches("\\d{1,9}(\\.0+)?") ? (Long) Long.parseLong(s.replaceFirst("\\..*", "")) : null;
    }

    /** What a file writes for "any method". */
    private static final Set<String> ANY = Set.of("", "*", "any", "all", "-", "tat ca");

    private static Object cell(List<Object> row, Integer c) {
        return c != null && c < row.size() ? row.get(c) : null;
    }
}
