package themythofcrawl.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_11.7: reads a round from the tracking server. Never through Burp (Logger++ would log - and upload - the token),
 * never follows a redirect (the token only goes to the configured host), accepts a plain array or a paginated object.
 */
public final class TrackingClient {
    public static final int MAX_ITEMS = 50_000;
    public static final int MAX_PAGES = 500;

    /** Fetches raw pages; replaceable in tests. */
    public interface Transport {
        Page get(String url, String headerName, String headerValue) throws IOException;
    }

    public record Page(int status, String body, String location) {
    }

    /**
     * V_13.9: the ONLY write JCrawl does on the tracking server: {@code PATCH .../path/{id}/} with some of
     * {@link #WRITABLE}. Never PUT, never DELETE (the server allows both; JCrawl must not use them).
     */
    public interface Writer {
        Page patch(String url, String headerName, String headerValue, String jsonBody) throws IOException;
    }

    /** Fields JCrawl may change on an item, nothing else. */
    public static final Set<String> WRITABLE = Set.of("name", "note", "owner");

    /** Result of one item update. */
    public record Update(boolean ok, int httpStatus, String error, ServerItem item) {
    }

    public record Result(List<ServerItem> items, int rejectedOtherRound, int total, String error, int httpStatus) {
        public boolean ok() {
            return error == null;
        }
    }

    private final Transport transport;
    private final Writer writer;

    public TrackingClient(Transport transport) {
        this(transport, null);
    }

    public TrackingClient(Transport transport, Writer writer) {
        this.transport = transport;
        this.writer = writer;
    }

    public static TrackingClient http(TrackingConfig cfg) {
        HttpClient.Builder b = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(15));
        if (Text.blank(cfg.proxy())) {
            b.proxy(ProxySelector.of(null));                  // direct: not via Burp / Logger++
        } else {
            String[] hp = cfg.proxy().split(":");
            b.proxy(ProxySelector.of(new InetSocketAddress(hp[0], hp.length > 1 ? Integer.parseInt(hp[1].trim()) : 8080)));
        }
        HttpClient c = b.build();
        Writer w = (url, hn, hv, body) -> {
            try {
                HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                        .method("PATCH", HttpRequest.BodyPublishers.ofString(body, java.nio.charset.StandardCharsets.UTF_8))
                        .header("Accept", "application/json").header("Content-Type", "application/json");
                if (!Text.blank(hv)) {
                    rb.header(hn, hv);
                }
                HttpResponse<String> r = c.send(rb.build(), HttpResponse.BodyHandlers.ofString());
                return new Page(r.statusCode(), r.body(), r.headers().firstValue("Location").orElse(""));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("bị ngắt", e);
            }
        };
        return new TrackingClient((url, hn, hv) -> {
            try {
                HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).GET()
                        .header("Accept", "application/json");
                if (!Text.blank(hv)) {
                    rb.header(hn, hv);
                }
                HttpResponse<String> r = c.send(rb.build(), HttpResponse.BodyHandlers.ofString());
                return new Page(r.statusCode(), r.body(), r.headers().firstValue("Location").orElse(""));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("bị ngắt", e);
            }
        }, w);
    }

    /** {@code .../round/{round}/path/{id}/}; null when the id is not a plain server id. */
    public static String itemUrl(TrackingConfig cfg, String id) {
        if (Text.blank(id) || !id.matches("[A-Za-z0-9_-]{1,64}")) {
            return null;
        }
        String base = cfg.roundUrl();
        return base + (base.endsWith("/") ? "" : "/") + id + "/";
    }

    /** {@code .../round/{round}/status/} (the template's {@code path/} replaced by {@code status/}). */
    public static String statusUrl(TrackingConfig cfg) {
        String base = cfg.roundUrl().replaceAll("/+$", "");
        int i = base.lastIndexOf('/');
        return (i > 0 ? base.substring(0, i) : base) + "/status/";
    }

    /**
     * V_13.9: changes {@code name} / {@code note} / {@code owner} of ONE item of the configured round. Refuses any
     * other field, an id that is not a plain id, another host or a redirect. The caller asks the user first.
     */
    @SuppressWarnings("unchecked")
    public Update update(TrackingConfig cfg, String token, String itemId, Map<String, String> fields) {
        if (writer == null) {
            return new Update(false, 0, "Không có kết nối ghi tới server", null);
        }
        if (!cfg.ready() || !cfg.baseUrl().toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
            return new Update(false, 0, "Chưa cấu hình server HTTPS hoặc round", null);
        }
        if (fields == null || fields.isEmpty()) {
            return new Update(false, 0, "Không có gì để đổi", null);
        }
        for (String k : fields.keySet()) {
            if (!WRITABLE.contains(k)) {
                return new Update(false, 0, "JCrawl không được sửa trường '" + k + "' (chỉ name, note, owner)", null);
            }
        }
        String url = itemUrl(cfg, itemId);
        if (url == null) {
            return new Update(false, 0, "ID item không hợp lệ: " + itemId, null);
        }
        String host;
        try {
            host = URI.create(url).getHost();
        } catch (RuntimeException e) {
            return new Update(false, 0, "Địa chỉ không hợp lệ", null);
        }
        if (!Text.nz(host).equalsIgnoreCase(cfg.host())) {
            return new Update(false, 0, "Sai host, không gửi token", null);
        }
        String headerValue = Text.blank(token) ? "" : cfg.headerValue().replace("{token}", token.trim());
        Map<String, Object> body = new LinkedHashMap<>(fields);
        Page p;
        try {
            p = writer.patch(url, cfg.headerName(), headerValue, Json.write(body));
        } catch (IOException | RuntimeException e) {
            return new Update(false, 0, "Không kết nối được server: " + Text.nz(e.getMessage()), null);
        }
        if (p.status() >= 300 && p.status() < 400) {
            return new Update(false, p.status(), "Server chuyển hướng: không đi theo để giữ an toàn token", null);
        }
        if (p.status() == 401 || p.status() == 403) {
            return new Update(false, p.status(), "Không có quyền sửa (HTTP " + p.status() + ")", null);
        }
        if (p.status() != 200) {
            return new Update(false, p.status(), "Server trả HTTP " + p.status(), null);
        }
        ServerItem it = null;
        try {
            Object root = Json.parse(p.body());
            if (root instanceof Map<?, ?> m) {
                it = ServerItem.from(new LinkedHashMap<>((Map<String, Object>) m));
                if (!it.round().isEmpty() && !it.round().equals(cfg.round())) {
                    return new Update(false, 200, "Server trả item của round khác", null);
                }
            }
        } catch (RuntimeException ignored) {
            // the change went through; the item is read again with the round
        }
        return new Update(true, 200, null, it);
    }

    /** V_13.9: reads ONE item again (just before a write: was it changed by someone meanwhile?). Null on any error. */
    public ServerItem item(TrackingConfig cfg, String token, String itemId) {
        return read(cfg, token, itemId).item();
    }

    /** One line as the server has it now, or why it is not known. */
    public record Read(ServerItem item, String error) {
    }

    /**
     * V_16.13 (V2): reads one line again. A server without an address for a single line (404, 405, 501) is asked for the
     * round and the line is looked up there.
     */
    @SuppressWarnings("unchecked")
    public Read read(TrackingConfig cfg, String token, String itemId) {
        String url = itemUrl(cfg, itemId);
        if (url == null || !cfg.baseUrl().toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
            return new Read(null, url == null ? "ID dòng không hợp lệ" : "Chưa cấu hình server HTTPS");
        }
        String headerValue = Text.blank(token) ? "" : cfg.headerValue().replace("{token}", token.trim());
        Page p;
        try {
            p = transport.get(url, cfg.headerName(), headerValue);
        } catch (IOException | RuntimeException e) {
            return new Read(null, "không kết nối được server: " + Text.nz(e.getMessage()));
        }
        if (p.status() == 404 || p.status() == 405 || p.status() == 501) {
            Result all = fetch(cfg, token);
            if (!all.ok()) {
                return new Read(null, all.error());
            }
            for (ServerItem i : all.items()) {
                if (i.id().equals(itemId)) {
                    return new Read(i, null);
                }
            }
            return new Read(null, "dòng này không còn trên server");
        }
        if (p.status() != 200) {
            return new Read(null, "server trả HTTP " + p.status());
        }
        try {
            if (Json.parse(p.body()) instanceof Map<?, ?> m) {
                ServerItem it = ServerItem.from(new LinkedHashMap<>((Map<String, Object>) m));
                if (it.id().isEmpty() && it.url().isEmpty() || !it.id().isEmpty() && !it.id().equals(itemId)) {
                    return new Read(null, "server trả về dòng khác");
                }
                return it.round().isEmpty() || it.round().equals(cfg.round()) ? new Read(it, null)
                        : new Read(null, "dòng này thuộc round " + it.round());
            }
        } catch (RuntimeException ignored) {
            // not JSON
        }
        return new Read(null, "server không trả JSON");
    }

    /** Result of {@code GET .../status/}: count per item status (Todo, Doing, Reviewed...). */
    public record Status(Map<String, Integer> counts, String error) {
        public boolean ok() {
            return error == null;
        }

        public int total() {
            return counts.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    /** V_13.9: read-only status counts of the round. */
    @SuppressWarnings("unchecked")
    public Status status(TrackingConfig cfg, String token) {
        if (!cfg.ready() || !cfg.baseUrl().toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
            return new Status(Map.of(), "Chưa cấu hình server HTTPS hoặc round");
        }
        String headerValue = Text.blank(token) ? "" : cfg.headerValue().replace("{token}", token.trim());
        Page p;
        try {
            p = transport.get(statusUrl(cfg), cfg.headerName(), headerValue);
        } catch (IOException | RuntimeException e) {
            return new Status(Map.of(), "Không kết nối được server: " + Text.nz(e.getMessage()));
        }
        if (p.status() != 200) {
            return new Status(Map.of(), "Server trả HTTP " + p.status());
        }
        try {
            Object root = Json.parse(p.body());
            if (!(root instanceof Map<?, ?> m)) {
                return new Status(Map.of(), "Không hiểu dữ liệu trạng thái");
            }
            Map<String, Integer> out = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : ((Map<String, Object>) m).entrySet()) {
                if (e.getValue() instanceof Number n) {
                    out.put(e.getKey(), n.intValue());
                }
            }
            return new Status(out, null);
        } catch (RuntimeException e) {
            return new Status(Map.of(), "Server không trả JSON");
        }
    }

    /** Every line of the configured round; lines of another round are dropped (and counted). */
    @SuppressWarnings("unchecked")
    public Result fetch(TrackingConfig cfg, String token) {
        if (!cfg.ready()) {
            return new Result(List.of(), 0, 0, "Chưa cấu hình địa chỉ server hoặc round", 0);
        }
        if (!cfg.baseUrl().toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
            return new Result(List.of(), 0, 0, "Chỉ dùng HTTPS cho server theo dõi", 0);
        }
        String host = cfg.host();
        String headerValue = Text.blank(token) ? "" : cfg.headerValue().replace("{token}", token.trim());
        List<ServerItem> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int rejected = 0;
        int total = 0;
        String url = cfg.roundUrl();
        for (int page = 0; page < MAX_PAGES && url != null; page++) {
            String pageHost;
            try {
                pageHost = URI.create(url).getHost();
            } catch (RuntimeException e) {
                return new Result(out, rejected, total, "Địa chỉ trang không hợp lệ: " + url, 0);
            }
            if (!Text.nz(pageHost).equalsIgnoreCase(host)) {
                return new Result(out, rejected, total, "Server chỉ sang host khác (" + pageHost + "): dừng, không gửi token", 0);
            }
            Page p;
            try {
                p = transport.get(url, cfg.headerName(), headerValue);
            } catch (IOException | RuntimeException e) {
                return new Result(out, rejected, total, "Không kết nối được server: " + Text.nz(e.getMessage()), 0);
            }
            if (p.status() >= 300 && p.status() < 400) {
                return new Result(out, rejected, total, "Server chuyển hướng (" + p.status() + " tới " + p.location()
                        + "): không đi theo để giữ an toàn token. Kiểm tra lại địa chỉ server", p.status());
            }
            if (p.status() == 401 || p.status() == 403) {
                return new Result(out, rejected, total, "Token sai hoặc hết hạn (HTTP " + p.status() + ")", p.status());
            }
            if (p.status() == 404) {
                return new Result(out, rejected, total, "Không có round " + cfg.round() + " trên server (HTTP 404)", 404);
            }
            if (p.status() != 200) {
                return new Result(out, rejected, total, "Server trả HTTP " + p.status(), p.status());
            }
            Object root;
            try {
                root = Json.parse(p.body());
            } catch (RuntimeException e) {
                return new Result(out, rejected, total, "Server không trả JSON (đăng nhập sai / trang web?)", 200);
            }
            List<Object> list;
            String next = null;
            if (root instanceof List<?> l) {
                list = (List<Object>) l;
            } else if (root instanceof Map<?, ?> m) {
                Object res = ((Map<String, Object>) m).get("results");
                if (res == null) {
                    res = ((Map<String, Object>) m).get("data");
                }
                if (!(res instanceof List<?>)) {
                    return new Result(out, rejected, total, "Không hiểu dạng dữ liệu server trả về", 200);
                }
                list = (List<Object>) res;
                Object n = ((Map<String, Object>) m).get("next");
                next = n instanceof String s && !s.isBlank() ? s : null;
            } else {
                return new Result(out, rejected, total, "Không hiểu dạng dữ liệu server trả về", 200);
            }
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> om)) {
                    continue;
                }
                total++;
                ServerItem it = ServerItem.from(new LinkedHashMap<>((Map<String, Object>) om));
                if (!it.round().isEmpty() && !it.round().equals(cfg.round())) {
                    rejected++;                         // never mix another round in
                    continue;
                }
                if (seen.add(it.id().isEmpty() ? it.urlKey() + "#" + total : it.id())) {
                    out.add(it);
                }
                if (out.size() >= MAX_ITEMS) {
                    return new Result(out, rejected, total, null, 200);
                }
            }
            url = next;
        }
        out.sort(java.util.Comparator.comparingDouble(ServerItem::order));
        return new Result(out, rejected, total, null, 200);
    }

    /** Text for the "is this the right round?" question. */
    public static String summary(String round, List<ServerItem> items, String me) {
        Map<String, Integer> users = new LinkedHashMap<>();
        Map<String, Integer> hosts = new LinkedHashMap<>();
        String first = "";
        String last = "";
        for (ServerItem i : items) {
            users.merge(i.user().isEmpty() ? "(không rõ)" : i.user(), 1, Integer::sum);
            hosts.merge(i.host(), 1, Integer::sum);
            if (!i.time().isEmpty() && (first.isEmpty() || i.time().compareTo(first) < 0)) {
                first = i.time();
            }
            if (i.time().compareTo(last) > 0) {
                last = i.time();
            }
        }
        StringBuilder sb = new StringBuilder("Round " + round + " · " + items.size() + " API");
        sb.append("\nNgười đẩy: ");
        users.forEach((k, v) -> sb.append(k).append(" (").append(v).append(")  "));
        sb.append("\nHost: ");
        hosts.forEach((k, v) -> sb.append(k).append(" (").append(v).append(")  "));
        if (!first.isEmpty()) {
            sb.append("\nThời gian: ").append(first).append(" tới ").append(last);
        }
        if (!Text.blank(me)) {
            sb.append("\nAPI của bạn (").append(me).append("): ").append(users.getOrDefault(me, 0));
        }
        return sb.toString();
    }
}
