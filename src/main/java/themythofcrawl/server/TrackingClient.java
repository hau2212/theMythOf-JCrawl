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

    public record Result(List<ServerItem> items, int rejectedOtherRound, int total, String error, int httpStatus) {
        public boolean ok() {
            return error == null;
        }
    }

    private final Transport transport;

    public TrackingClient(Transport transport) {
        this.transport = transport;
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
        });
    }

    /** Every line of the configured round; lines of another round are dropped (and counted). */
    @SuppressWarnings("unchecked")
    public Result fetch(TrackingConfig cfg, String token) {
        if (!cfg.ready()) {
            return new Result(List.of(), 0, 0, "Chưa cấu hình địa chỉ server hoặc round", 0);
        }
        if (!cfg.baseUrl().toLowerCase(java.util.Locale.ROOT).startsWith("https://")) {
            return new Result(List.of(), 0, 0, "Chỉ dùng HTTPS cho server tracking", 0);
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
                return new Result(out, rejected, total, "Server chuyển hướng (" + p.status() + " -> " + p.location()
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
            sb.append("\nThời gian: ").append(first).append(" -> ").append(last);
        }
        if (!Text.blank(me)) {
            sb.append("\nAPI của bạn (").append(me).append("): ").append(users.getOrDefault(me, 0));
        }
        return sb.toString();
    }
}
