package themythofcrawl.web;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import themythofcrawl.core.Json;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * V_15.11 WCrawl web UI (beta): a tiny HTTP server on 127.0.0.1 and a random port, serving the static page from
 * {@code /web/} on the classpath and JSON from a {@link WebModel}. Started on demand, stopped on unload. Every request
 * passes {@link WebGuard}. Threads are named {@code JCrawl-web-N}.
 */
public final class WebServer {
    /** URL path -> classpath resource. Nothing else is served. */
    private static final int REST = 64 << 20;

    static final Map<String, String> FILES = Map.ofEntries(
            Map.entry("/", "/web/index.html"), Map.entry("/index.html", "/web/index.html"),
            Map.entry("/app.css", "/web/app.css"), Map.entry("/app.js", "/web/app.js"), Map.entry("/pages.js", "/web/pages.js"),
            Map.entry("/compare.js", "/web/compare.js"), Map.entry("/names.js", "/web/names.js"),
            Map.entry("/bang", "/web/sheet.html"), Map.entry("/sheet.css", "/web/sheet.css"), Map.entry("/sheet.js", "/web/sheet.js"),
            Map.entry("/picture.js", "/web/picture.js"),
            Map.entry("/favicon.svg", "/web/favicon.svg"),
            Map.entry("/fonts/be-400.ttf", "/fonts/BeVietnamPro-Regular.ttf"),
            Map.entry("/fonts/be-500.ttf", "/fonts/BeVietnamPro-Medium.ttf"),
            Map.entry("/fonts/be-600.ttf", "/fonts/BeVietnamPro-SemiBold.ttf"),
            Map.entry("/fonts/mono-400.ttf", "/fonts/JetBrainsMono-Regular.ttf"),
            Map.entry("/fonts/mono-600.ttf", "/fonts/JetBrainsMono-SemiBold.ttf"));

    private final WebModel model;
    private final String secret;
    private final Map<String, byte[]> assets = new LinkedHashMap<>();
    private HttpServer server;
    private ExecutorService pool;
    private int port;

    public WebServer(WebModel model) {
        this(model, WebGuard.newSecret());
    }

    /** Tests pass a known secret. */
    public WebServer(WebModel model, String secret) {
        this.model = model;
        this.secret = secret;
    }

    public synchronized boolean running() {
        return server != null;
    }

    /** Starts once (idempotent). */
    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }
        for (String f : FILES.values()) {
            if (!assets.containsKey(f)) {
                assets.put(f, load(f));
            }
        }
        HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 16);
        AtomicInteger n = new AtomicInteger();
        ThreadPoolExecutor p = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(64), r -> {
            Thread t = new Thread(r, "JCrawl-web-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }, new ThreadPoolExecutor.CallerRunsPolicy());
        p.allowCoreThreadTimeOut(true);
        s.setExecutor(p);
        s.createContext("/", this::handle);
        s.start();
        server = s;
        pool = p;
        port = s.getAddress().getPort();
    }

    /** Stops the server and its threads (unload). */
    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (pool != null) {
            pool.shutdownNow();
            try {
                pool.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            pool = null;
        }
    }

    public synchronized int port() {
        return port;
    }

    /** The link Burp opens: carries the secret once; the page then lives on the cookie. */
    public synchronized String url() {
        return "http://127.0.0.1:" + port + "/?k=" + secret;
    }

    private static byte[] load(String name) throws IOException {
        try (InputStream in = WebServer.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("thiếu tài nguyên web: " + name);
            }
            return in.readAllBytes();
        }
    }

    // ------------------------------------------------------------------------------------------------ request
    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            int myPort = ex.getLocalAddress().getPort();
            Headers h = ex.getRequestHeaders();
            secure(ex.getResponseHeaders());
            if (!WebGuard.hostOk(h.getFirst("Host"), myPort)) {
                text(ex, 421, "Host không hợp lệ");
                return;
            }
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getRawPath();
            String query = ex.getRequestURI().getRawQuery();
            String k = WebGuard.param(query, "k");
            if ("GET".equals(method) && "/".equals(path) && k != null) {
                if (WebGuard.same(k, secret)) {
                    ex.getResponseHeaders().add("Set-Cookie", WebGuard.setCookie(myPort, secret));
                    String design = WebGuard.param(query, "bang");
                    String picture = WebGuard.param(query, "anh");
                    boolean table = design != null && design.matches("[A-Za-z0-9_-]{1,80}"), one = table && picture != null && picture.matches("[A-Za-z0-9_.-]{1,80}/[A-Za-z0-9_.-]{1,80}");
                    ex.getResponseHeaders().set("Location", table ? "/bang#" + design + (one ? "&anh=" + picture : "") : "/");
                    ex.sendResponseHeaders(303, -1);
                } else {
                    text(ex, 401, "Khóa không đúng. Mở lại bản web từ Burp (WCrawl > Mở bản web).");
                }
                return;
            }
            if (!WebGuard.cookieOk(h.getFirst("Cookie"), myPort, secret)) {
                text(ex, 401, "Chưa mở từ Burp. Trong Burp bấm \"Mở bản web (beta)\" để mở lại trang này.");
                return;
            }
            if (path.startsWith("/api/")) {
                api(ex, method, path.substring(5), query);
                return;
            }
            if (!"GET".equals(method)) {
                text(ex, 405, "Không hỗ trợ");
                return;
            }
            String file = FILES.get(path);
            if (file == null) {
                text(ex, 404, "Không có trang này");
                return;
            }
            if (file.endsWith(".ttf")) {
                ex.getResponseHeaders().set("Cache-Control", "private, max-age=86400");
            }
            send(ex, 200, type(file), assets.get(file));
        } catch (RuntimeException e) {
            // a broken request must not kill the server thread
        }
    }

    private void api(HttpExchange ex, String method, String what, String query) throws IOException {
        if (!what.matches("[a-z][a-z0-9-]{0,31}")) {
            json(ex, 404, Map.of("error", "Không có"));
            return;
        }
        try {
            if ("GET".equals(method)) {
                Map<String, String> q = new LinkedHashMap<>();
                if (query != null) {
                    for (String p : query.split("&")) {
                        int eq = p.indexOf('=');
                        if (eq > 0) {
                            q.put(p.substring(0, eq), java.net.URLDecoder.decode(p.substring(eq + 1), StandardCharsets.UTF_8));
                        }
                    }
                }
                Object v = model.read(what, q);
                if (v == null) {
                    json(ex, 404, Map.of("error", "Không có"));
                } else if (v instanceof WebModel.WebFile f) {
                    file(ex, f);
                } else {
                    unlessSame(ex, v);
                }
                return;
            }
            if (!"POST".equals(method)) {
                json(ex, 405, Map.of("error", "Không hỗ trợ"));
                return;
            }
            Headers h = ex.getRequestHeaders();
            if (!WebGuard.postOk(h.getFirst(WebGuard.HEADER), h.getFirst("Origin"), ex.getLocalAddress().getPort())) {
                json(ex, 403, Map.of("error", "Thiếu header của WCrawl hoặc sai nguồn"));
                return;
            }
            int most = model.most(what);
            byte[] body = ex.getRequestBody().readNBytes(most + 1);
            if (body.length > most) {
                // the rest is read away first (not kept): a connection that is cut would look as if Burp were gone
                byte[] away = new byte[1 << 16];
                for (int n = 0, r; n < REST && (r = ex.getRequestBody().read(away)) >= 0; n += r) {
                }
                json(ex, 413, Map.of("error", "Dữ liệu quá lớn"));
                return;
            }
            Map<String, Object> in = body.length == 0 ? new LinkedHashMap<>()
                    : Json.parseObject(new String(body, StandardCharsets.UTF_8));
            Map<String, Object> out = model.act(what, in == null ? new LinkedHashMap<>() : in);
            if (out == null) {
                json(ex, 404, Map.of("error", "Không có"));
            } else {
                json(ex, 200, out);
            }
        } catch (TimeoutException e) {
            json(ex, 503, Map.of("error", "Burp đang bận, thử lại sau giây lát"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            json(ex, 503, Map.of("error", "Đang dừng"));
        } catch (Exception e) {
            json(ex, 500, Map.of("error", "Lỗi xử lý (" + e.getClass().getSimpleName() + ")"));
        }
    }

    static void secure(Headers r) {
        r.set("Content-Security-Policy", WebGuard.CSP);
        r.set("X-Frame-Options", "DENY");
        r.set("X-Content-Type-Options", "nosniff");
        r.set("Cache-Control", "no-store");
        // V_16.21: a connection that was idle for long is closed by the server just when the browser wants to use it again
        r.set("Connection", "close");
        r.set("Referrer-Policy", "no-referrer");
        r.set("Cross-Origin-Resource-Policy", "same-origin");
        r.set("Cross-Origin-Opener-Policy", "same-origin");
    }

    private static String type(String file) {
        if (file.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (file.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (file.endsWith(".svg")) {
            return "image/svg+xml";
        }
        if (file.endsWith(".ttf")) {
            return "font/ttf";
        }
        return "text/javascript; charset=utf-8";
    }

    private static void file(HttpExchange ex, WebModel.WebFile f) throws IOException {
        if (!f.name().isEmpty()) {
            ex.getResponseHeaders().set("Content-Disposition", "attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(f.name(), StandardCharsets.UTF_8).replace("+", "%20"));
        }
        if (f.body() != null) {
            send(ex, 200, f.type(), f.body());
            return;
        }
        byte[] b;
        try {
            b = java.nio.file.Files.readAllBytes(f.file());          // before the answer begins: a file that is gone is said so
        } catch (IOException e) {
            json(ex, 404, Map.of("error", "File này không còn ở chỗ cũ"));
            return;
        }
        send(ex, 200, f.type(), b);
    }

    private static void json(HttpExchange ex, int code, Object v) throws IOException {
        send(ex, code, "application/json; charset=utf-8", Json.write(v).getBytes(StandardCharsets.UTF_8));
    }

    /** V_16.21: the page asks every two seconds and says what it has: an answer that is still the same is not sent again. */
    private static void unlessSame(HttpExchange ex, Object v) throws IOException {
        byte[] b = Json.write(v).getBytes(StandardCharsets.UTF_8);
        java.util.zip.CRC32C sum = new java.util.zip.CRC32C();
        sum.update(b, 0, b.length);
        String tag = "\"" + Long.toHexString(sum.getValue()) + "-" + Integer.toHexString(java.util.Arrays.hashCode(b)) + "-" + b.length + "\"";
        ex.getResponseHeaders().set("ETag", tag);
        if (tag.equals(ex.getRequestHeaders().getFirst("If-None-Match"))) {
            ex.sendResponseHeaders(304, -1);
        } else {
            send(ex, 200, "application/json; charset=utf-8", b);
        }
    }

    private static void text(HttpExchange ex, int code, String s) throws IOException {
        send(ex, code, "text/plain; charset=utf-8", s.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int code, String type, byte[] b) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
        if (b.length > 0) {
            try (OutputStream o = ex.getResponseBody()) {
                o.write(b);
            }
        }
    }
}
