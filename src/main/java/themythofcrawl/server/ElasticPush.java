package themythofcrawl.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * V_14.10: writes an exchange that ALREADY happened into the Elastic index Logger++ uploads to (Index = round), the way
 * Logger++'s Elastic exporter does (one document per exchange, fields named by their Logger++ full label
 * {@code Request.Method}, {@code Response.Status}...). Only reads one sample document and adds documents: never
 * updates or deletes, never goes through Burp, never touches the tested web site.
 */
public final class ElasticPush {

    /** Connection, as in Logger++ > Elastic Exporter. The password / API key secret is passed separately. */
    public record Config(String protocol, String host, int port, String auth, String username, String apiKeyId, String proxy) {
        public Config {
            protocol = "http".equalsIgnoreCase(Text.nz(protocol).trim()) ? "http" : "https";
            host = Text.nz(host).trim().replaceAll("^https?://", "").replaceAll("/.*$", "");
            port = port <= 0 ? ("https".equals(protocol) ? 443 : 9200) : port;
            auth = "APIKEY".equalsIgnoreCase(Text.nz(auth)) ? "APIKEY" : "BASIC";
            username = Text.nz(username).trim();
            apiKeyId = Text.nz(apiKeyId).trim();
            proxy = Text.nz(proxy).trim();
        }

        public static Config defaults() {
            return new Config("https", "", 443, "BASIC", "", "", "");
        }

        public boolean ready() {
            return !host.isEmpty();
        }

        public String base() {
            boolean def = port == ("https".equals(protocol) ? 443 : 80);
            return protocol + "://" + host + (def ? "" : ":" + port);
        }

        public String toJson() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("protocol", protocol);
            m.put("host", host);
            m.put("port", port);
            m.put("auth", auth);
            m.put("username", username);
            m.put("api_key_id", apiKeyId);
            m.put("proxy", proxy);
            return Json.write(m);
        }

        @SuppressWarnings("unchecked")
        public static Config fromJson(String json) {
            if (Text.blank(json)) {
                return defaults();
            }
            try {
                Map<String, Object> m = (Map<String, Object>) Json.parse(json);
                return new Config(Json.str(m, "protocol", "https"), Json.str(m, "host", ""), (int) Json.num(m, "port", 443),
                        Json.str(m, "auth", "BASIC"), Json.str(m, "username", ""), Json.str(m, "api_key_id", ""), Json.str(m, "proxy", ""));
            } catch (RuntimeException e) {
                return defaults();
            }
        }
    }

    /** Raw HTTP; replaceable in tests. Only GET (sample) and POST (add a document) are ever used. */
    public interface Transport {
        TrackingClient.Page send(String method, String url, Map<String, String> headers, String body) throws IOException;
    }

    /** Field names (and whether times are numbers) learned from a document Logger++ already wrote; null = defaults. */
    public record Format(Set<String> fields, boolean timeAsNumber, String timePattern) {
    }

    /** {@code unsure}: the document may have been written all the same (the connection broke, or something on the way gave up). */
    public record Result(boolean ok, int httpStatus, String error, boolean unsure) {
        public Result(boolean ok, int httpStatus, String error) {
            this(ok, httpStatus, error, false);
        }
    }

    private final Transport transport;

    public ElasticPush(Transport transport) {
        this.transport = transport;
    }

    public static ElasticPush http(Config cfg) {
        HttpClient.Builder b = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(15));
        InetSocketAddress px = proxyAddress(cfg.proxy());
        b.proxy(ProxySelector.of(px));
        HttpClient c = b.build();
        return new ElasticPush((method, url, headers, body) -> {
            if (!"GET".equals(method) && !"POST".equals(method)) {
                throw new IOException("JCrawl chỉ dùng GET / POST với Elastic");
            }
            try {
                HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30));
                rb = "GET".equals(method) ? rb.GET()
                        : rb.POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body, StandardCharsets.UTF_8));
                for (Map.Entry<String, String> h : headers.entrySet()) {
                    rb.header(h.getKey(), h.getValue());
                }
                HttpResponse<String> r = c.send(rb.build(), HttpResponse.BodyHandlers.ofString());
                return new TrackingClient.Page(r.statusCode(), r.body(), r.headers().firstValue("Location").orElse(""));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("bị ngắt", e);
            }
        });
    }

    /** "10.0.0.10:8080", "http://proxy:3128/", "proxy" (port 8080); blank or unreadable = no proxy. */
    static InetSocketAddress proxyAddress(String v) {
        String p = Text.nz(v).trim().replaceAll("^[a-zA-Z]+://", "").replaceAll("/.*$", "");
        if (p.isEmpty()) {
            return null;
        }
        int c = p.lastIndexOf(':');
        int port = 8080;
        if (c > 0) {
            try {
                port = Integer.parseInt(p.substring(c + 1).trim());
            } catch (NumberFormatException e) {
                return null;
            }
            p = p.substring(0, c);
        }
        return port > 0 && port < 65536 ? new InetSocketAddress(p, port) : null;
    }

    static Map<String, String> headers(Config cfg, String secret) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        h.put("Accept", "application/json");
        if (!Text.blank(secret)) {
            if ("APIKEY".equals(cfg.auth())) {
                h.put("Authorization", "ApiKey " + Base64.getEncoder().encodeToString((cfg.apiKeyId() + ":" + secret)
                        .getBytes(StandardCharsets.UTF_8)));
            } else {
                h.put("Authorization", "Basic " + Base64.getEncoder().encodeToString((cfg.username() + ":" + secret)
                        .getBytes(StandardCharsets.UTF_8)));
            }
        }
        return h;
    }

    static boolean validIndex(String index) {
        return !Text.blank(index) && index.matches("[a-z0-9][a-z0-9._-]{0,200}");
    }

    /** Reads ONE document of the index (read-only) to learn the field names / time format Logger++ uses. */
    @SuppressWarnings("unchecked")
    public Format learn(Config cfg, String secret, String index) {
        if (!cfg.ready() || !validIndex(index)) {
            return null;
        }
        try {
            TrackingClient.Page p = transport.send("GET", cfg.base() + "/" + index + "/_search?size=1", headers(cfg, secret), null);
            if (p.status() != 200) {
                return null;
            }
            Map<String, Object> root = (Map<String, Object>) Json.parse(p.body());
            Object hits = ((Map<String, Object>) root.getOrDefault("hits", Map.of())).get("hits");
            if (!(hits instanceof java.util.List<?> l) || l.isEmpty()) {
                return null;
            }
            Object src = ((Map<String, Object>) l.get(0)).get("_source");
            if (!(src instanceof Map<?, ?>)) {
                return null;
            }
            Set<String> fields = new LinkedHashSet<>();
            flatten("", (Map<String, Object>) src, fields, new LinkedHashMap<>());
            Map<String, Object> values = new LinkedHashMap<>();
            flatten("", (Map<String, Object>) src, new LinkedHashSet<>(), values);
            Object t = values.get("Request.Time");
            boolean num = t == null || t instanceof Number;
            String pattern = num ? null : guessPattern(String.valueOf(t));
            return new Format(fields, num, pattern);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static void flatten(String prefix, Map<String, Object> m, Set<String> keys, Map<String, Object> values) {
        for (Map.Entry<String, Object> e : m.entrySet()) {
            String k = prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey();
            if (e.getValue() instanceof Map<?, ?> sub) {
                flatten(k, (Map<String, Object>) sub, keys, values);
            } else {
                keys.add(k);
                values.put(k, e.getValue());
            }
        }
    }

    static String guessPattern(String v) {
        if (v.matches("\\d{4}/\\d{2}/\\d{2} \\d{2}:\\d{2}:\\d{2}")) {
            return "yyyy/MM/dd HH:mm:ss";
        }
        if (v.matches("\\d{4}-\\d{2}-\\d{2}T.*")) {
            return "yyyy-MM-dd'T'HH:mm:ssXXX";
        }
        return "MMM d, yyyy, h:mm:ss a";
    }

    /** The document for one exchange (Logger++ field names); {@code fmt} null = Logger++ defaults. */
    public static Map<String, Object> document(Service s, byte[] req, byte[] resp, long reqTimeMs, long respTimeMs, String tool,
                                               Format fmt) {
        byte[] rq = req == null ? new byte[0] : req;
        byte[] rs = resp == null ? new byte[0] : resp;
        String[] rl = Text.requestLine(rq);
        String method = rl != null ? rl[0] : "GET";
        String pq = rl != null ? rl[1] : "/";
        int qi = pq.indexOf('?');
        String path = qi < 0 ? pq : pq.substring(0, qi);
        String query = qi < 0 ? "" : pq.substring(qi + 1);
        boolean def = s == null || s.port() == (s.secure() ? 443 : 80);
        String host = s == null ? "" : s.host();
        String url = s == null ? pq : s.protocol() + "://" + host + (def ? "" : ":" + s.port()) + pq;
        int rqBody = HttpBytes.bodyOffset(rq);
        int rsBody = rs.length == 0 ? 0 : HttpBytes.bodyOffset(rs);
        Integer st = HttpBytes.statusCode(rs);
        long now = System.currentTimeMillis();
        long t1 = reqTimeMs > 0 ? reqTimeMs : now;
        long t2 = respTimeMs > 0 ? respTimeMs : t1;
        String toolName = Text.blank(tool) ? "Proxy" : tool.substring(0, 1).toUpperCase(Locale.ROOT) + tool.substring(1).toLowerCase(Locale.ROOT);

        Map<String, Object> d = new LinkedHashMap<>();
        d.put("Entry.Tool", toolName);
        d.put("Entry.InScope", true);
        d.put("Entry.Comment", "");
        d.put("Request.AsBase64", Base64.getEncoder().encodeToString(rq));
        d.put("Request.Headers", text(rq, 0, Math.max(0, rqBody - 4)));
        d.put("Request.Body", text(rq, Math.min(rqBody, rq.length), rq.length));
        d.put("Request.BodyLength", Math.max(0, rq.length - rqBody));
        d.put("Request.Time", time(t1, fmt));
        d.put("Request.Length", Math.max(0, rq.length - rqBody));
        d.put("Request.Tool", toolName);
        d.put("Request.Complete", rs.length > 0);
        d.put("Request.URL", url);
        d.put("Request.Method", method);
        d.put("Request.Path", path);
        d.put("Request.Query", query);
        d.put("Request.PathQuery", pq);
        d.put("Request.Protocol", s == null ? "https" : s.protocol());
        d.put("Request.IsSSL", s == null || s.secure());
        d.put("Request.Hostname", host);
        d.put("Request.Host", (s == null ? "https" : s.protocol()) + "://" + host + (def ? "" : ":" + (s == null ? 443 : s.port())));
        d.put("Request.Port", s == null ? 443 : s.port());
        d.put("Request.ContentType", Text.nz(HttpBytes.header(rq, "Content-Type")));
        d.put("Response.AsBase64", Base64.getEncoder().encodeToString(rs));
        d.put("Response.Headers", rs.length == 0 ? "" : text(rs, 0, Math.max(0, rsBody - 4)));
        d.put("Response.Body", rs.length == 0 ? "" : text(rs, Math.min(rsBody, rs.length), rs.length));
        d.put("Response.BodyLength", Math.max(0, rs.length - rsBody));
        d.put("Response.Time", time(t2, fmt));
        d.put("Response.Length", Math.max(0, rs.length - rsBody));
        d.put("Response.Status", st == null ? 0 : st);
        d.put("Response.RTT", (int) Math.max(0, Math.min(Integer.MAX_VALUE, t2 - t1)));
        d.put("Response.ContentType", rs.length == 0 ? "" : Text.nz(HttpBytes.header(rs, "Content-Type")));
        if (fmt != null && fmt.fields() != null && !fmt.fields().isEmpty()) {
            // write exactly the fields Logger++ writes to this index (essentials always kept)
            Set<String> keep = new LinkedHashSet<>(fmt.fields());
            keep.addAll(Set.of("Request.URL", "Request.Method", "Response.Status", "Request.Time"));
            d.keySet().retainAll(keep);
        }
        return d;
    }

    private static Object time(long ms, Format fmt) {
        if (fmt == null || fmt.timeAsNumber() || Text.blank(fmt.timePattern())) {
            return ms;
        }
        return new SimpleDateFormat(fmt.timePattern(), Locale.getDefault()).format(new Date(ms));
    }

    private static String text(byte[] b, int from, int to) {
        if (to <= from) {
            return "";
        }
        return new String(b, from, Math.min(to, b.length) - from, StandardCharsets.ISO_8859_1);
    }

    /** Adds ONE document to the index (POST /{index}/_doc). */
    public Result add(Config cfg, String secret, String index, Map<String, Object> doc) {
        if (!cfg.ready()) {
            return new Result(false, 0, "Chưa cấu hình Elastic");
        }
        if (!validIndex(index)) {
            return new Result(false, 0, "Index không hợp lệ: " + index);
        }
        try {
            TrackingClient.Page p = transport.send("POST", cfg.base() + "/" + index + "/_doc", headers(cfg, secret), Json.write(doc));
            if (p.status() == 200 || p.status() == 201) {
                return new Result(true, p.status(), null);
            }
            if (p.status() == 401 || p.status() == 403) {
                return new Result(false, p.status(), "Elastic từ chối đăng nhập (HTTP " + p.status() + ")");
            }
            return new Result(false, p.status(), "Elastic trả HTTP " + p.status(), p.status() >= 500);
        } catch (IOException | RuntimeException e) {
            return new Result(false, 0, "Không kết nối được Elastic: " + Text.nz(e.getMessage()), !neverLeft(e));
        }
    }

    /** There was no connection to send it over. */
    private static boolean neverLeft(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.ConnectException || t instanceof java.net.http.HttpConnectTimeoutException || t instanceof java.net.UnknownHostException
                    || t instanceof java.net.NoRouteToHostException || t instanceof java.nio.channels.UnresolvedAddressException) {
                return true;
            }
        }
        return false;
    }

    /** Content fingerprint of an exchange: the very same request + response is never pushed twice. */
    public static String fingerprint(Service s, byte[] req, byte[] resp) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            md.update((s == null ? "" : s.host() + ":" + s.port()).getBytes(StandardCharsets.UTF_8));
            md.update(req == null ? new byte[0] : req);
            md.update((byte) 0);
            md.update(resp == null ? new byte[0] : resp);
            return java.util.HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            return String.valueOf(java.util.Arrays.hashCode(req)) + "/" + java.util.Arrays.hashCode(resp);
        }
    }
}
