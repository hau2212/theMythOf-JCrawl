package themythofcrawl.excel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Text;

/** One row of the user's Excel API list. */
public final class TargetEntry {
    private final Object stt;
    private final List<String> methods;
    private final String path;
    private final String position;
    /** What the row is known by: marks, notes and counters are kept under it. The same after the file was loaded again. */
    private final int rowNo;
    /** V_16.17: its line in the file, which changes when rows are put in above it. */
    private final int line;
    private final String host;
    private final List<String[]> query;
    private final String norm;
    private final List<String> segments;
    /** V_16.17: what the file has in its method column when that is not a method ("GETT"), "" otherwise. */
    private final String wrongMethod;
    private volatile Compiled compiled;

    /** With what the changing parts were when it was put together: two threads may do that while they are being changed, and the old one is told apart. */
    private record Compiled(int version, PathMatch.Template plain, PathMatch.Template ids) {
    }

    public TargetEntry(Object stt, List<String> methods, String path, String position, int rowNo) {
        this(stt, methods, path, position, rowNo, "");
    }

    public TargetEntry(Object stt, List<String> methods, String path, String position, int rowNo, String wrongMethod) {
        this(stt, methods, path, position, rowNo, rowNo, wrongMethod);
    }

    public TargetEntry(Object stt, List<String> methods, String path, String position, int rowNo, int line, String wrongMethod) {
        this.wrongMethod = Text.nz(wrongMethod).trim();
        this.line = line;
        this.stt = stt instanceof Double d && d == Math.rint(d) ? (Object) d.longValue() : stt;
        this.methods = List.copyOf(methods);
        this.path = Text.nz(path);
        this.position = Text.nz(position).trim();
        this.rowNo = rowNo;
        PathMatch.HostQuery hq = PathMatch.hostAndQuery(this.path);
        this.host = hq.host();
        this.query = hq.query();
        this.norm = PathMatch.normalize(this.path);
        this.segments = PathMatch.segments(this.path);
        this.compiled = compile();
    }

    private Compiled compile() {
        int version = PathMatch.catalogVersion();
        return new Compiled(version, PathMatch.template(path, false), PathMatch.template(path, true));
    }

    public TargetEntry withPath(String newPath) {
        return new TargetEntry(stt, methods, newPath, position, rowNo, line, wrongMethod);
    }

    public TargetEntry withStt(Object n) {
        return new TargetEntry(n, methods, path, position, rowNo, line, wrongMethod);
    }

    /** The same row, known by the number it had before the file was loaded again. */
    public TargetEntry knownBy(int no) {
        return no == rowNo ? this : new TargetEntry(stt, methods, path, position, no, line, wrongMethod);
    }

    public TargetEntry withMethods(List<String> m) {
        return new TargetEntry(stt, m, path, position, rowNo, line, "");
    }

    public String wrongMethod() { return wrongMethod; }

    public Object stt() { return stt; }
    public String sttText() { return stt == null ? "" : String.valueOf(stt); }
    public List<String> methods() { return methods; }
    public String path() { return path; }
    public String position() { return position; }
    public int rowNo() { return rowNo; }
    public int line() { return line; }
    public String host() { return host; }
    public List<String[]> query() { return query; }
    public String norm() { return norm; }
    public List<String> segments() { return segments; }

    public PathMatch.Template patterns(boolean idsAsParams) {
        Compiled c = compiled;
        if (c.version != PathMatch.catalogVersion()) {
            c = compile();
            compiled = c;
        }
        return idsAsParams ? c.ids : c.plain;
    }

    public String methodLabel() {
        return wrongMethod.isEmpty() ? String.join(", ", methods) : wrongMethod;
    }

    public boolean acceptsMethod(String method) {
        return methods.contains(PathMatch.ANY_METHOD) || methods.contains(Text.nz(method).toUpperCase(java.util.Locale.ROOT));
    }

    /** With query mode 'names' / 'values': the request carries the row's query parameters. */
    public boolean queryOk(Map<String, List<String>> params, String mode) {
        for (String[] q : query) {
            List<String> got = params.get(q[0]);
            if (got == null) {
                return false;
            }
            if ("names".equals(mode) || q[1] == null || PathMatch.hasPlaceholder(q[1])) {
                continue;
            }
            if (!got.contains(q[1])) {
                return false;
            }
        }
        return true;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("stt", stt);
        m.put("methods", methods);
        m.put("path", path);
        m.put("position", position);
        m.put("row", rowNo);
        if (line != rowNo) {
            m.put("line", line);
        }
        if (!wrongMethod.isEmpty()) {
            m.put("wrong_method", wrongMethod);
        }
        return m;
    }
}
