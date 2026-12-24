package themythofcrawl.excel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import themythofcrawl.core.Text;

/**
 * Normalisation and templates used on both sides of the Excel comparison. A path parameter is any
 * bracketed token whatever its name: {id} [id] (id) &lt;id&gt; ${id} {{id}} %id%, a whole ':name' segment, or '*'.
 */
public final class PathMatch {
    static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{[^{}/]*\\}\\}|\\$\\{[^{}/]*\\}|\\{[^{}/]*\\}|\\[[^\\[\\]/]*\\]|"
            + "\\([^()/]*\\)|<[^<>/]*>|%[A-Za-z_][A-Za-z0-9_\\-]*%|\\*");

    private PathMatch() {
    }

    /**
     * 'https://h/a/b;jsessionid=1/?q#f' -> '/a/b': host, query and fragment dropped, %XX decoded (except
     * %2F), ';matrix' parameters removed, '//' collapsed, trailing '/' removed. Placeholders are kept.
     */
    public static String normalize(String raw) {
        String p = Text.nz(raw).trim();
        String low = p.toLowerCase(Locale.ROOT);
        if (low.startsWith("http://") || low.startsWith("https://")) {
            int idx = p.indexOf('/', p.indexOf("://") + 3);
            p = idx >= 0 ? p.substring(idx) : "/";
        }
        int q = p.indexOf('?');
        if (q >= 0) {
            p = p.substring(0, q);
        }
        int h = p.indexOf('#');
        if (h >= 0) {
            p = p.substring(0, h);
        }
        p = Text.pctDecode(p.trim());
        List<String> segs = new ArrayList<>();
        for (String seg : p.split("/")) {
            int semi = seg.indexOf(';');
            if (semi >= 0) {
                seg = seg.substring(0, semi);
            }
            if (!seg.isEmpty()) {
                segs.add(seg);
            }
        }
        return "/" + String.join("/", segs);
    }

    public static List<String> segments(String raw) {
        List<String> out = new ArrayList<>();
        for (String s : normalize(raw).split("/")) {
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    /** Host (lower case, no port) and declared query parameters of an Excel PATH cell. */
    public record HostQuery(String host, List<String[]> query) {
    }

    public static HostQuery hostAndQuery(String raw) {
        String text = Text.nz(raw).trim();
        String host = null;
        String low = text.toLowerCase(Locale.ROOT);
        if (low.startsWith("http://") || low.startsWith("https://")) {
            String rest = text.substring(text.indexOf("://") + 3);
            rest = rest.split("/", 2)[0].split("\\?", 2)[0];
            rest = rest.substring(rest.lastIndexOf('@') + 1).split(":", 2)[0].toLowerCase(Locale.ROOT);
            host = rest.isEmpty() ? null : rest;
        }
        List<String[]> query = new ArrayList<>();
        int qi = text.indexOf('?');
        if (qi >= 0) {
            String qs = text.substring(qi + 1).split("#", 2)[0];
            for (String part : qs.split("&")) {
                if (part.isEmpty()) {
                    continue;
                }
                int eq = part.indexOf('=');
                String name = Text.pctDecode(eq >= 0 ? part.substring(0, eq) : part).trim();
                if (!name.isEmpty()) {
                    query.add(new String[] {name, eq >= 0 ? Text.pctDecode(part.substring(eq + 1)) : null});
                }
            }
        }
        return new HostQuery(host, query);
    }

    /** name -> values of a request's query string. */
    public static Map<String, List<String>> parseQuery(String path) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        String p = Text.nz(path);
        int qi = p.indexOf('?');
        if (qi < 0) {
            return out;
        }
        for (String part : p.substring(qi + 1).split("#", 2)[0].split("&")) {
            if (part.isEmpty()) {
                continue;
            }
            int eq = part.indexOf('=');
            String name = Text.pctDecode(eq >= 0 ? part.substring(0, eq) : part);
            out.computeIfAbsent(name, k -> new ArrayList<>()).add(Text.pctDecode(eq >= 0 ? part.substring(eq + 1) : ""));
        }
        return out;
    }

    private static volatile PlaceholderCatalog activeCatalog;
    private static final java.util.concurrent.atomic.AtomicInteger CATALOG_VERSION = new java.util.concurrent.atomic.AtomicInteger(1);

    public static void setActiveCatalog(PlaceholderCatalog catalog) {
        activeCatalog = catalog;
        CATALOG_VERSION.incrementAndGet();
    }

    public static PlaceholderCatalog activeCatalog() {
        return activeCatalog;
    }

    public static void notifyCatalogChanged() {
        CATALOG_VERSION.incrementAndGet();
    }

    public static int catalogVersion() {
        return CATALOG_VERSION.get();
    }

    /** Regex of one documented segment and whether it is literal (no parameter). */
    public record Segment(String regex, boolean literal) {
    }

    public static Segment segment(String seg, boolean idsAsParams) {
        return segment(seg, idsAsParams, activeCatalog);
    }

    public static Segment segment(String seg, boolean idsAsParams, PlaceholderCatalog catalog) {
        if (seg.startsWith(":") && seg.length() > 1) {
            String rx = catalog != null ? catalog.regexForToken(seg.substring(1))
                    : "[^/]+";
            return new Segment(rx, false);
        }
        if (idsAsParams && Text.isIdSegment(seg)) {
            return new Segment("[^/]+", false);
        }
        StringBuilder sb = new StringBuilder();
        int pos = 0;
        boolean param = false;
        Matcher m = PLACEHOLDER.matcher(seg);
        while (m.find()) {
            sb.append(Pattern.quote(seg.substring(pos, m.start())));
            String token = m.group();
            if (token.equals("*")) {
                sb.append("[^/]*");
            } else if (catalog != null) {
                String cleanName = PlaceholderCatalog.sanitizeName(token);
                sb.append(cleanName.isEmpty() ? "[^/]+" : catalog.regexForToken(cleanName));
            } else {
                String cleanName = PlaceholderCatalog.sanitizeName(token);
                sb.append("[^/]+");
            }
            pos = m.end();
            param = true;
        }
        sb.append(Pattern.quote(seg.substring(pos)));
        return new Segment(sb.toString().replace("\\Q\\E", ""), !param);
    }

    /** Exact and prefixed (any leading base path) patterns + number of literal segments; {@code head}: what an exact match begins with. */
    public record Template(Pattern exact, Pattern prefixed, int literal, String head) {
        /** {@link #exact} fits this normalized path; with thousands of rows most are told apart by their beginning. */
        public boolean is(String norm) {
            return norm.regionMatches(true, 0, head, 0, head.length()) && exact.matcher(norm).matches();
        }
    }

    public static Template template(String rawPath, boolean idsAsParams) {
        return template(rawPath, idsAsParams, activeCatalog);
    }

    public static Template template(String rawPath, boolean idsAsParams, PlaceholderCatalog catalog) {
        List<String> parts = new ArrayList<>();
        int literal = 0;
        StringBuilder head = new StringBuilder();
        for (String seg : segments(rawPath)) {
            Segment s = segment(seg, idsAsParams, catalog);
            if (literal == parts.size()) {              // only literal ones until now
                head.append('/').append(s.literal() ? seg : "");
            }
            parts.add(s.regex());
            literal += s.literal() ? 1 : 0;
        }
        String body = parts.isEmpty() ? "" : "/" + String.join("/", parts);
        int flags = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        return new Template(Pattern.compile("^" + body + "/?$", flags),
                Pattern.compile("^(?:/[^/]+)*" + body + "/?$", flags), literal, head.toString());
    }

    /**
     * V_10.4: the request path with every segment that falls on a placeholder of {@code templatePath} replaced by
     * that placeholder, e.g. template {@code /api/a/b/{ID}} + {@code /api/a/b/old} -> {@code /api/a/b/{ID}}. Two
     * requests with the same result are the same API (the second one is a duplicate). Null when the template has
     * no placeholder or does not match.
     */
    public static String canonical(String templatePath, String requestPath, boolean idsAsParams) {
        List<String> tpl = segments(templatePath);
        String reqNoQuery = Text.stripQuery(Text.nz(requestPath));
        List<String> req = segments(reqNoQuery);
        if (tpl.isEmpty() || req.size() < tpl.size()) {
            return null;
        }
        int offset = req.size() - tpl.size();
        List<String> out = new ArrayList<>(req);
        boolean any = false;
        // V_11.6: IDs in a base path in front of the template (/tenant/55/api/...) do not make another API
        for (int i = 0; i < offset; i++) {
            if (Text.isIdSegment(out.get(i))) {
                out.set(i, "{id}");
            }
        }
        for (int i = 0; i < tpl.size(); i++) {
            Segment s = segment(tpl.get(i), idsAsParams);
            if (s.literal()) {
                continue;
            }
            if (!Pattern.compile("^" + s.regex() + "$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                    .matcher(req.get(offset + i)).matches()) {
                return null;
            }
            String t = tpl.get(i);
            String name = t.matches(".*[{:<\\[*].*") ? PlaceholderCatalog.sanitizeName(t).toLowerCase(java.util.Locale.ROOT) : "id";
            out.set(offset + i, "{" + (name.isEmpty() ? "id" : name) + "}");
            any = true;
        }
        return any ? "/" + String.join("/", out) : null;
    }

    /** Result of verifying a sample request path against a template path, including extracted {placeholder} values. */
    public record MatchVerification(boolean matched, boolean exact, Map<String, String> capturedValues) {
    }

    /**
     * Live-verifies whether {@code samplePath} matches {@code templatePath} and extracts each placeholder's matched value
     * (e.g. {@code /api/a/{session}/c} against {@code /api/a/rand99/c} -> {@code {"{session}": "rand99"}}).
     */
    public static MatchVerification verifyMatch(String templatePath, String samplePath,
                                                boolean allowPrefix, boolean idsAsParams,
                                                PlaceholderCatalog catalog) {
        String normSample = normalize(samplePath);
        Template tpl = template(templatePath, idsAsParams, catalog);
        boolean exact = tpl.exact().matcher(normSample).matches();
        boolean prefixed = !exact && allowPrefix && tpl.prefixed().matcher(normSample).matches();
        if (!exact && !prefixed) {
            return new MatchVerification(false, false, Map.of());
        }
        List<String> tplSegs = segments(templatePath);
        List<String> smpSegs = segments(samplePath);
        int offset = Math.max(0, smpSegs.size() - tplSegs.size());
        Map<String, String> captured = new LinkedHashMap<>();
        for (int i = 0; i < tplSegs.size() && (offset + i) < smpSegs.size(); i++) {
            String ts = tplSegs.get(i);
            String ss = smpSegs.get(offset + i);
            if (hasPlaceholder(ts) || (ts.startsWith(":") && ts.length() > 1) || (idsAsParams && Text.isIdSegment(ts))) {
                String key = ts;
                if (captured.containsKey(key)) {
                    key = ts + " (#" + (i + 1) + ")";
                }
                captured.put(key, ss);
            }
        }
        return new MatchVerification(true, exact, captured);
    }

    public static final String ANY_METHOD = "ANY";
    public static final List<String> HTTP_METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD",
            "OPTIONS", "TRACE", "CONNECT");

    /** 'GET' / 'get, post' / 'GET/POST' / '' -> methods, or [ANY]. */
    public static List<String> methods(Object raw) {
        List<String> out = new ArrayList<>();
        for (String w : Text.nz(raw).split("[\\s,;/|]+")) {
            String u = w.trim().toUpperCase(Locale.ROOT);
            if (HTTP_METHODS.contains(u) && !out.contains(u)) {
                out.add(u);
            }
        }
        if (out.isEmpty()) {
            out.add(ANY_METHOD);
        }
        return out;
    }

    public static boolean hasPlaceholder(String value) {
        return value != null && PLACEHOLDER.matcher(value).find();
    }

    public static String bareHost(String host) {
        String h = Text.nz(host).toLowerCase(Locale.ROOT).trim();
        if (h.startsWith("[") && h.contains("]")) {
            return h.substring(0, h.indexOf(']') + 1);
        }
        return h.split(":", 2)[0];
    }
}
