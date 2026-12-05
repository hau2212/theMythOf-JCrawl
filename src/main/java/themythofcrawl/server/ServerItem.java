package themythofcrawl.server;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import themythofcrawl.core.Text;

/**
 * V_11.7: one line of a round on the tracking server ("path" item). Server is the source of truth: this is what counts.
 */
public record ServerItem(String id, String round, String method, String url, String host, int port, boolean secure, String path,
                         String query, int statusCode, String user, String name, String status, boolean vulnerable,
                         int esCount, String time, double order, String updatedAt, String updatedBy, String hash,
                         List<Map<String, Object>> history, boolean deleted, String note, String owner) {

    /** "GET host/path" without the query. */
    public String pathKey() {
        return method + " " + host.toLowerCase(Locale.ROOT) + ":" + port + path;
    }

    /** "GET host/path?query" (the full request line the server counts as its own line). */
    public String urlKey() {
        return method + " " + host.toLowerCase(Locale.ROOT) + ":" + port + path + (query.isEmpty() ? "" : "?" + query);
    }

    public String pathWithQuery() {
        return path + (query.isEmpty() ? "" : "?" + query);
    }

    public boolean nameEmpty() {
        return Text.blank(name);
    }

    /** Branch segments from the server name ("Home -> A -> B", "Section \"X\" > tab 2 > ..."). */
    public List<String> branch() {
        List<String> out = new ArrayList<>();
        for (String s : Text.nz(name).split("\\s*(?:->|>)\\s*")) {
            if (!s.isBlank()) {
                out.add(s.trim());
            }
        }
        return out;
    }

    public String branchPath() {
        return String.join(" > ", branch());
    }

    @SuppressWarnings("unchecked")
    public static ServerItem from(Map<String, Object> m) {
        String url = str(m.get("url"));
        String host = "";
        int port = 443;
        boolean secure = true;
        String path = "/";
        String query = "";
        try {
            URI u = URI.create(url.replace(" ", "%20"));
            secure = !"http".equalsIgnoreCase(u.getScheme());
            host = Text.nz(u.getHost());
            port = u.getPort() > 0 ? u.getPort() : secure ? 443 : 80;
            path = Text.blank(u.getRawPath()) ? "/" : u.getRawPath();
            query = Text.nz(u.getRawQuery());
        } catch (RuntimeException ignored) {
            int q = url.indexOf('?');
            query = q < 0 ? "" : url.substring(q + 1);
        }
        int code = 0;
        try {
            code = (int) Double.parseDouble(str(m.get("status_code")));
        } catch (RuntimeException ignored) {
            // empty
        }
        Object es = m.get("es_requests");
        int esLen = es instanceof List<?> l ? l.size() : 0;
        Object len = m.get("es_requests_len");
        if (len instanceof Number n) {
            esLen = Math.max(esLen, n.intValue());
        }
        double order = 0;
        try {
            order = Double.parseDouble(str(m.get("round_order")));
        } catch (RuntimeException ignored) {
            // none
        }
        List<Map<String, Object>> hist = new ArrayList<>();
        if (m.get("history") instanceof List<?> hl) {
            for (Object o : hl) {
                if (o instanceof Map<?, ?> hm) {
                    hist.add(new LinkedHashMap<>((Map<String, Object>) hm));
                }
            }
        }
        boolean deleted = m.get("testcase_delete_history") instanceof List<?> dl && !dl.isEmpty()
                || Boolean.TRUE.equals(m.get("deleted")) || Boolean.TRUE.equals(m.get("is_deleted"));
        return new ServerItem(str(m.get("id")), str(m.get("round")), str(m.get("method")).toUpperCase(Locale.ROOT), url, host, port,
                secure, path, query, code, str(m.get("user")), str(m.get("name")), str(m.get("status")),
                Boolean.TRUE.equals(m.get("vulnerable")), esLen, str(m.get("time")), order, str(m.get("updated_at")),
                str(m.get("updated_by")), str(m.get("hash")), List.copyOf(hist), deleted, str(m.get("note")), str(m.get("owner")));
    }

    static String str(Object o) {
        if (o == null) {
            return "";
        }
        if (o instanceof Double d && d == Math.rint(d)) {
            return String.valueOf(d.longValue());
        }
        return String.valueOf(o);
    }
}
