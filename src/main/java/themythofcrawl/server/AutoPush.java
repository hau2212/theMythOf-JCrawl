package themythofcrawl.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_14.10 "Tự đẩy lên server": which request / response that just happened on the Proxy JCrawl uploads itself
 * (straight to the Elastic index Logger++ uploads to), which it asks about, which it leaves. Pure rules, no I/O.
 * Nothing here ever sends a request to the tested web site or changes one.
 */
public final class AutoPush {

    /** What to do with a request that is not plain "push": ask, push anyway, or leave it. */
    public enum Choice {
        ASK("Hỏi tôi"), PUSH("Luôn đẩy"), SKIP("Không đẩy");

        public final String label;

        Choice(String label) {
            this.label = label;
        }

        public static Choice of(String s, Choice def) {
            for (Choice c : values()) {
                if (c.name().equalsIgnoreCase(Text.nz(s))) {
                    return c;
                }
            }
            return def;
        }
    }

    /** Which statuses may be pushed. */
    public enum StatusRule {
        OK_2XX("Chỉ 2xx"), OK_2XX_3XX("2xx và 3xx"), ANY("Mọi status");

        public final String label;

        StatusRule(String label) {
            this.label = label;
        }

        boolean allows(int st) {
            return switch (this) {
                case OK_2XX -> st >= 200 && st < 300;
                case OK_2XX_3XX -> st >= 200 && st < 400;
                case ANY -> st > 0;
            };
        }
    }

    /** The user's settings (off by default). */
    public record Settings(boolean enabled, boolean burpScopeOnly, List<String> hosts, List<String> excludes, List<String> paths,
                           boolean excelOnly, Choice notInExcel, StatusRule status, List<String> methods, boolean skipStatic,
                           Choice duplicate, boolean onlyWhenCapturing) {
        public Settings {
            hosts = clean(hosts);
            excludes = clean(excludes);
            paths = clean(paths);
            methods = clean(methods).stream().map(m -> m.toUpperCase(Locale.ROOT)).toList();
            notInExcel = notInExcel == null ? Choice.SKIP : notInExcel;
            status = status == null ? StatusRule.OK_2XX : status;
            duplicate = duplicate == null ? Choice.ASK : duplicate;
        }

        public static Settings defaults() {
            return new Settings(false, true, List.of(), List.of(), List.of(), true, Choice.SKIP, StatusRule.OK_2XX, List.of(), true,
                    Choice.ASK, false);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("enabled", enabled);
            m.put("burp_scope_only", burpScopeOnly);
            m.put("hosts", hosts);
            m.put("excludes", excludes);
            m.put("paths", paths);
            m.put("excel_only", excelOnly);
            m.put("not_in_excel", notInExcel.name());
            m.put("status", status.name());
            m.put("methods", methods);
            m.put("skip_static", skipStatic);
            m.put("duplicate", duplicate.name());
            m.put("only_when_capturing", onlyWhenCapturing);
            return m;
        }

        public static Settings fromJson(String json) {
            Settings d = defaults();
            if (Text.blank(json)) {
                return d;
            }
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) Json.parse(json);
                StatusRule st = StatusRule.OK_2XX;
                for (StatusRule r : StatusRule.values()) {
                    if (r.name().equals(Json.str(m, "status", ""))) {
                        st = r;
                    }
                }
                return new Settings(Boolean.TRUE.equals(m.get("enabled")), !Boolean.FALSE.equals(m.get("burp_scope_only")),
                        strings(m.get("hosts")), strings(m.get("excludes")), strings(m.get("paths")),
                        !Boolean.FALSE.equals(m.get("excel_only")), Choice.of(Json.str(m, "not_in_excel", ""), Choice.SKIP), st,
                        strings(m.get("methods")), !Boolean.FALSE.equals(m.get("skip_static")),
                        Choice.of(Json.str(m, "duplicate", ""), Choice.ASK), Boolean.TRUE.equals(m.get("only_when_capturing")));
            } catch (RuntimeException e) {
                return d;
            }
        }

        public String toJson() {
            return Json.write(toMap());
        }

        private static List<String> strings(Object o) {
            List<String> out = new ArrayList<>();
            if (o instanceof List<?> l) {
                for (Object x : l) {
                    out.add(String.valueOf(x));
                }
            }
            return out;
        }

        private static List<String> clean(List<String> l) {
            List<String> out = new ArrayList<>();
            if (l != null) {
                for (String s : l) {
                    if (!Text.blank(s)) {
                        out.add(s.trim());
                    }
                }
            }
            return List.copyOf(out);
        }
    }

    /** Everything known about one exchange that just happened. */
    public record Facts(String method, String host, int port, String pathWithQuery, int status, boolean inBurpScope,
                        boolean staticFile, boolean inExcel, List<String> duplicateReasons, boolean exactAlreadyPushed,
                        boolean capturing, boolean apiAlwaysPush, boolean apiNeverPush) {
    }

    public enum Kind { PUSH, ASK, SKIP }

    public record Decision(Kind kind, String reason) {
    }

    private AutoPush() {
    }

    /** The decision for one exchange. Order: off / filters (SKIP), exact copy (SKIP), Excel, duplicate. */
    public static Decision decide(Settings s, Facts f) {
        if (!s.enabled()) {
            return new Decision(Kind.SKIP, "Tự đẩy đang tắt");
        }
        if (s.onlyWhenCapturing() && !f.capturing()) {
            return new Decision(Kind.SKIP, "JCrawl không đang bắt");
        }
        String m = Text.nz(f.method()).toUpperCase(Locale.ROOT);
        if (s.skipStatic() && ("OPTIONS".equals(m) || "HEAD".equals(m) || f.staticFile())) {
            return new Decision(Kind.SKIP, "file tĩnh / OPTIONS / HEAD");
        }
        if (!s.methods().isEmpty() && !s.methods().contains(m)) {
            return new Decision(Kind.SKIP, "method " + m + " không nằm trong danh sách");
        }
        if (!s.status().allows(f.status())) {
            return new Decision(Kind.SKIP, "status " + (f.status() == 0 ? "không có" : f.status()) + " (" + s.status().label + ")");
        }
        if (s.burpScopeOnly() && !f.inBurpScope()) {
            return new Decision(Kind.SKIP, "ngoài Burp Scope");
        }
        String path = pathOnly(f.pathWithQuery());
        if (!s.hosts().isEmpty() && s.hosts().stream().noneMatch(h -> hostMatches(h, f.host(), f.port()))) {
            return new Decision(Kind.SKIP, "host " + f.host() + " không có trong danh sách");
        }
        if (s.excludes().stream().anyMatch(h -> hostMatches(h, f.host(), f.port()) || pathMatches(h, path))) {
            return new Decision(Kind.SKIP, "nằm trong danh sách Trừ");
        }
        if (!s.paths().isEmpty() && s.paths().stream().noneMatch(p -> pathMatches(p, path))) {
            return new Decision(Kind.SKIP, "path không khớp mẫu");
        }
        if (f.exactAlreadyPushed()) {
            return new Decision(Kind.SKIP, "đúng request + response này đã đẩy rồi");
        }
        if (f.apiNeverPush()) {
            return new Decision(Kind.SKIP, "bạn đã chọn không bao giờ đẩy API này");
        }
        boolean dup = f.duplicateReasons() != null && !f.duplicateReasons().isEmpty();
        if (f.apiAlwaysPush()) {
            return new Decision(Kind.PUSH, "bạn đã chọn luôn đẩy API này");
        }
        if (s.excelOnly() && !f.inExcel()) {
            return switch (s.notInExcel()) {
                case SKIP -> new Decision(Kind.SKIP, "không có trong Excel");
                case ASK -> new Decision(Kind.ASK, "không có trong Excel" + (dup ? "; " + String.join("; ", f.duplicateReasons()) : ""));
                case PUSH -> dup ? duplicate(s, f) : new Decision(Kind.PUSH, "không có trong Excel (bạn cho đẩy)");
            };
        }
        if (dup) {
            return duplicate(s, f);
        }
        return new Decision(Kind.PUSH, f.inExcel() ? "có trong Excel" : "khớp điều kiện");
    }

    private static Decision duplicate(Settings s, Facts f) {
        String why = "API trùng: " + String.join("; ", f.duplicateReasons());
        return switch (s.duplicate()) {
            case ASK -> new Decision(Kind.ASK, why);
            case PUSH -> new Decision(Kind.PUSH, why + " (bạn cho luôn đẩy)");
            case SKIP -> new Decision(Kind.SKIP, why);
        };
    }

    static String pathOnly(String pq) {
        String p = Text.nz(pq);
        int q = p.indexOf('?');
        return q < 0 ? p : p.substring(0, q);
    }

    /** "*.shop.vn", "api.x.com:8443", "shop.vn" (also covers sub-domains when written as *.shop.vn). */
    static boolean hostMatches(String pattern, String host, int port) {
        String p = Text.nz(pattern).trim().toLowerCase(Locale.ROOT);
        if (p.startsWith("/")) {
            return false;
        }
        String h = Text.nz(host).toLowerCase(Locale.ROOT);
        int colon = p.lastIndexOf(':');
        if (colon > 0 && p.substring(colon + 1).matches("\\d+")) {
            if (Integer.parseInt(p.substring(colon + 1)) != port) {
                return false;
            }
            p = p.substring(0, colon);
        }
        if (p.startsWith("*.")) {
            String base = p.substring(2);
            return h.equals(base) || h.endsWith("." + base);
        }
        return h.equals(p);
    }

    /** "/api/*" (one level), "/admin/**" (any depth), "/orders" (that path and below). */
    static boolean pathMatches(String pattern, String path) {
        String p = Text.nz(pattern).trim();
        if (!p.startsWith("/")) {
            return false;
        }
        StringBuilder rx = new StringBuilder("^");
        StringBuilder lit = new StringBuilder();
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            if (c != '*') {
                lit.append(c);
                continue;
            }
            if (lit.length() > 0) {
                rx.append(java.util.regex.Pattern.quote(lit.toString()));
                lit.setLength(0);
            }
            boolean deep = i + 1 < p.length() && p.charAt(i + 1) == '*';
            rx.append(deep ? ".*" : "[^/]*");
            if (deep) {
                i++;
            }
        }
        if (lit.length() > 0) {
            rx.append(java.util.regex.Pattern.quote(lit.toString()));
        }
        if (!p.contains("*")) {
            rx.append("(/.*)?");
        }
        return java.util.regex.Pattern.compile(rx + "$", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(Text.nz(path)).matches();
    }
}
