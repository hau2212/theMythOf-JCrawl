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
    public static final int MAX_PAGES = 5_000;
    /** The error of a round whose reading the user stopped. */
    public static final String STOPPED = "Đã dừng";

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

    /** Result of one item update. {@code unsure}: it was sent and nobody can say whether the server took it. */
    public record Update(boolean ok, int httpStatus, String error, ServerItem item, boolean unsure) {
        public Update(boolean ok, int httpStatus, String error, ServerItem item) {
            this(ok, httpStatus, error, item, false);
        }
    }

    /** {@code moved}: lines came or went while the pages were read, twice; one of them may be missing here. */
    public record Result(List<ServerItem> items, int rejectedOtherRound, int total, String error, int httpStatus, boolean moved) {
        public Result(List<ServerItem> items, int rejectedOtherRound, int total, String error, int httpStatus) {
            this(items, rejectedOtherRound, total, error, httpStatus, false);
        }

        public boolean ok() {
            return error == null;
        }

        public boolean stopped() {
            return STOPPED.equals(error);
        }
    }

    /** V_16.17: hears how far the reading of a round is and may end it. All of it on the thread that reads. */
    public interface Watch {
        /** Page {@code page} is asked for, of {@code of}; 0 = the server does not tell how many there are. */
        default void page(int page, int of) {
        }

        /** The page did not come: try {@code attempt} follows. */
        default void again(int attempt, String why) {
        }

        /** Between two pages (0 ms), or before the next try. False = stop reading. */
        default boolean pause(long ms) {
            try {
                Thread.sleep(ms);
                return true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        /** True while an answer of the server is waited for: only then the thread may be interrupted. */
        default void asking(boolean on) {
        }
    }

    private static final Watch ALONE = new Watch() {
    };

    private final Transport transport;
    private final Writer writer;
    /** V_16.17: a read that fails for a reason that passes is tried again after these. A write never is. */
    private long[] gaps = {1_000, 2_500, 6_000};

    public TrackingClient(Transport transport) {
        this(transport, null);
    }

    public TrackingClient(Transport transport, Writer writer) {
        this.transport = transport;
        this.writer = writer;
    }

    /** Other waits between the tries of a read (tests). */
    public TrackingClient gaps(long... ms) {
        gaps = ms.clone();
        return this;
    }

    /** Too busy, or something on the way is down: the same question may be answered a moment later. */
    private static boolean passes(int status) {
        return status == 408 || status == 425 || status == 429 || status >= 500 && status != 501 && status != 505;
    }

    /** One page, with the tries that a read may have. Null = stopped. */
    private Page get(String url, TrackingConfig cfg, String headerValue, Watch w) throws IOException {
        for (int n = 0;; n++) {
            Page p = null;
            IOException lost = null;
            w.asking(true);
            try {
                p = transport.get(url, cfg.headerName(), headerValue);
            } catch (IOException e) {
                lost = e;
            } finally {
                w.asking(false);
            }
            if (lost == null && !passes(p.status()) || n >= gaps.length) {
                if (lost != null) {
                    throw lost;
                }
                return p;
            }
            if (!w.pause(0)) {
                return null;                          // that is why it did not come
            }
            w.again(n + 2, lost == null ? "server trả HTTP " + p.status() : "mất kết nối");
            if (!w.pause(gaps[n])) {
                return null;
            }
        }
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
            return new Update(false, 0, "Không kết nối được server: " + Text.nz(e.getMessage()), null, true);
        }
        if (p.status() >= 300 && p.status() < 400) {
            return new Update(false, p.status(), "Server chuyển hướng: không đi theo để giữ an toàn token", null);
        }
        if (p.status() == 401 || p.status() == 403) {
            return new Update(false, p.status(), "Không có quyền sửa (HTTP " + p.status() + ")", null);
        }
        if (p.status() < 200 || p.status() >= 300) {
            return new Update(false, p.status(), "Server trả HTTP " + p.status(), null, p.status() == 408 || p.status() >= 500);
        }
        ServerItem it = null;
        try {
            Object root = Json.parse(p.body());
            if (root instanceof Map<?, ?> m) {
                it = ServerItem.from(new LinkedHashMap<>((Map<String, Object>) m));
                if (!it.round().isEmpty() && !it.round().equals(cfg.round())) {
                    return new Update(false, 200, "Server trả về dòng của round khác", null, true);
                }
                if (!it.id().equals(itemId)) {
                    it = null;                            // not the line: it is read again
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
    public Read read(TrackingConfig cfg, String token, String itemId) {
        return read(cfg, token, itemId, ALONE);
    }

    @SuppressWarnings("unchecked")
    public Read read(TrackingConfig cfg, String token, String itemId, Watch w) {
        String url = itemUrl(cfg, itemId);
        if (url == null || !cfg.baseUrl().toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
            return new Read(null, url == null ? "ID dòng không hợp lệ" : "Chưa cấu hình server HTTPS");
        }
        String headerValue = Text.blank(token) ? "" : cfg.headerValue().replace("{token}", token.trim());
        Page p;
        try {
            p = get(url, cfg, headerValue, w);
        } catch (IOException | RuntimeException e) {
            return new Read(null, "không kết nối được server: " + Text.nz(e.getMessage()));
        }
        if (p == null) {
            return new Read(null, "đã dừng");
        }
        if (p.status() == 404 || p.status() == 405 || p.status() == 501) {
            Result all = fetch(cfg, token, w);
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
    public Result fetch(TrackingConfig cfg, String token) {
        return fetch(cfg, token, ALONE);
    }

    /**
     * V_16.17: page after page. Pages are cut by number, so a line that is added or removed meanwhile moves the others: when the
     * server's own count says that something is missing, the round is read once more.
     */
    public Result fetch(TrackingConfig cfg, String token, Watch w) {
        if (!cfg.ready()) {
            return new Result(List.of(), 0, 0, "Chưa cấu hình địa chỉ server hoặc round", 0);
        }
        if (!cfg.baseUrl().toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
            return new Result(List.of(), 0, 0, "Chỉ dùng HTTPS cho server theo dõi", 0);
        }
        Result r = pages(cfg, token, w);
        return r.ok() && r.moved() ? pages(cfg, token, w) : r;
    }

    /** The next page as the server names it: without a host it is this one, and what it calls http (a proxy ends TLS) is asked for by https. */
    private static String next(String url, String said) {
        try {
            URI u = URI.create(url).resolve(said.trim());
            if (!"http".equalsIgnoreCase(u.getScheme())) {
                return u.toString();
            }
            return "https://" + u.getHost() + (u.getPort() < 0 || u.getPort() == 80 ? port(url) : ":" + u.getPort()) + u.getRawPath()
                    + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery());
        } catch (RuntimeException e) {
            return said;                               // refused with its own words
        }
    }

    private static String port(String url) {
        int p = URI.create(url).getPort();
        return p < 0 ? "" : ":" + p;
    }

    @SuppressWarnings("unchecked")
    private Result pages(TrackingConfig cfg, String token, Watch w) {
        String host = cfg.host();
        String headerValue = Text.blank(token) ? "" : cfg.headerValue().replace("{token}", token.trim());
        List<ServerItem> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Set<String> asked = new java.util.HashSet<>();
        int rejected = 0, total = 0, twice = 0, count = -1, size = 0;
        boolean fewer = false;                          // removed while it was read: the lines behind it moved up, one may be on no page
        String url = cfg.roundUrl();
        for (int page = 1; url != null; page++) {
            if (page > MAX_PAGES) {
                return new Result(out, rejected, total, "Round quá lớn: đọc " + MAX_PAGES + " trang vẫn chưa hết", 200);
            }
            if (!asked.add(url)) {
                return new Result(out, rejected, total, "Server chỉ lại trang đã đọc rồi: không biết còn thiếu dòng nào", 200);
            }
            String pageHost;
            try {
                pageHost = URI.create(url).getHost();
            } catch (RuntimeException e) {
                return new Result(out, rejected, total, "Địa chỉ trang không hợp lệ: " + url, 0);
            }
            if (!Text.nz(pageHost).equalsIgnoreCase(host) || !url.toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
                return new Result(out, rejected, total, "Server chỉ sang host khác (" + pageHost + "): dừng, không gửi token", 0);
            }
            if (!w.pause(0)) {
                return new Result(out, rejected, total, STOPPED, 0);
            }
            w.page(page, count > 0 && size > 0 ? Math.max(page, (count + size - 1) / size) : 0);
            Page p;
            try {
                p = get(url, cfg, headerValue, w);
            } catch (IOException | RuntimeException e) {
                return new Result(out, rejected, total, "Không kết nối được server: " + Text.nz(e.getMessage()), 0);
            }
            if (p == null) {
                return new Result(out, rejected, total, STOPPED, 0);
            }
            if (p.status() >= 300 && p.status() < 400) {
                return new Result(out, rejected, total, "Server chuyển hướng (" + p.status() + " tới " + p.location()
                        + "): không đi theo để giữ an toàn token. Kiểm tra lại địa chỉ server", p.status());
            }
            if (p.status() == 401 || p.status() == 403) {
                return new Result(out, rejected, total, "Token sai hoặc hết hạn (HTTP " + p.status() + ")", p.status());
            }
            if (p.status() == 404) {
                if (page > 1) {
                    break;                              // lines were removed meanwhile and this page is no more: the count tells
                }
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
                next = n instanceof String s && !s.isBlank() ? next(url, s) : null;
                int had = count;
                count = ((Map<String, Object>) m).get("count") instanceof Number c ? c.intValue() : -1;
                fewer |= count >= 0 && count < had;
                size = Math.max(size, list.size());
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
                } else {
                    twice++;
                }
                if (out.size() >= MAX_ITEMS) {
                    return new Result(out, rejected, total, "Round quá lớn: hơn " + MAX_ITEMS + " dòng", 200);
                }
            }
            url = next;
        }
        out.sort(java.util.Comparator.comparingDouble(ServerItem::order));
        return new Result(out, rejected, total, null, 200, asked.size() > 1 && (fewer || twice > 0 || count >= 0 && count != total - twice));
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
