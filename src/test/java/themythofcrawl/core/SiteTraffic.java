package themythofcrawl.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The calls of a {@link MadeUpSite} as the messages a browser would send and get. */
public final class SiteTraffic {
    private SiteTraffic() {
    }

    /** @param truth the API the call really belongs to */
    public record Sent(String method, String host, String path, byte[] request, byte[] response, String truth) {
        public String op() {
            String req = new String(request, StandardCharsets.UTF_8);
            return ApiMatch.operation(method, path, req.substring(req.indexOf("\r\n\r\n") + 4), Map.of());
        }

        /** As the index names it, for a site on https port 443. */
        public String exact() {
            return ApiIndex.exact(method, ApiIndex.host("https", host, 443), path, op());
        }
    }

    public static List<Sent> of(long seed) {
        MadeUpSite t = MadeUpSite.make(seed, false);
        List<Sent> out = new ArrayList<>();
        for (int i = 0; i < t.calls.size(); i++) {
            ApiMatchBench.Raw c = t.calls.get(i);
            out.add(sent(c.method(), c.host(), c.path(), c.status(), c.type(), c.body(), c.reqBody(), c.headers(), t.truth.get(i)));
        }
        return out;
    }

    public static Sent sent(String method, String host, String path, int status, String type, String body, String reqBody, Map<String, String> headers, String truth) {
        StringBuilder q = new StringBuilder(method + " " + path + " HTTP/1.1\r\nHost: " + host + "\r\n");
        headers.forEach((k, v) -> q.append(k).append(": ").append(v).append("\r\n"));
        q.append("\r\n").append(reqBody == null ? "" : reqBody);
        String a = status == 0 ? null : "HTTP/1.1 " + status + " X\r\n" + (type == null ? "" : "Content-Type: " + type + "\r\n") + "\r\n" + (body == null ? "" : body);
        return new Sent(method, host, path, q.toString().getBytes(StandardCharsets.UTF_8), a == null ? null : a.getBytes(StandardCharsets.UTF_8), truth);
    }
}
