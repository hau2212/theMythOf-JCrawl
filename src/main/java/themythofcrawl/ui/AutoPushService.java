package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.server.AutoPush;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TokenStore;

/**
 * V_14.10 "Tự đẩy lên server": every browser exchange that just happened on the Proxy is checked against the user's
 * rules ({@link AutoPush}); a match is written to the Elastic index of the round (as Logger++ would), a duplicate is
 * asked about (without holding the browser), the rest is left alone. Off by default. Runs on its own bounded thread;
 * never sends anything to the tested web site, never changes a request.
 */
final class AutoPushService {
    static final String PREF_SETTINGS = "tmoc.autopush.settings";
    static final String PREF_ELASTIC = "tmoc.elastic.config";
    static final String PREF_SECRET = "tmoc.elastic.secret";
    static final String PREF_ALWAYS = "tmoc.autopush.always";
    static final String PREF_NEVER = "tmoc.autopush.never";
    static final int MAX_PENDING = 500;
    static final long PENDING_TTL_MS = 2 * 60 * 60 * 1000L;

    /** An exchange waiting for "Đẩy / Bỏ". */
    record Pending(long id, long atMs, Service service, byte[] request, byte[] response, String method, String path, int status,
                   String reason, String apiKey) {
    }

    private final MainPanel ui;
    final TokenStore secret;
    private volatile AutoPush.Settings settings;
    private volatile ElasticPush.Config elastic;
    private volatile ElasticPush.Format format;
    private volatile String formatIndex = "";
    private final CopyOnWriteArrayList<Pending> pending = new CopyOnWriteArrayList<>();
    /** V_16.15: one memory for each round. It was one for all: after a change of round, what the old one had was never pushed. */
    private final Map<String, Written> written = new ConcurrentHashMap<>();

    /** What this session wrote into one round. */
    private static final class Written {
        private final Set<String> exact = ConcurrentHashMap.newKeySet();
        /** V_16.14: "same API" key -> the path it was pushed with. */
        private final Map<String, String> same = new ConcurrentHashMap<>();
        private final Set<String> apis = ConcurrentHashMap.newKeySet();
        private final Set<String> rows = ConcurrentHashMap.newKeySet();
    }

    private Written written(String round) {
        return written.computeIfAbsent(round, k -> new Written());
    }

    private final AtomicInteger seq = new AtomicInteger();
    final AtomicInteger pushed = new AtomicInteger();
    final AtomicInteger failed = new AtomicInteger();
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final ThreadPoolExecutor exec;
    /** How the Elastic client is made (tests put a fake transport here). */
    volatile java.util.function.Function<ElasticPush.Config, ElasticPush> elasticFactory = ElasticPush::http;

    AutoPushService(MainPanel ui) {
        this.ui = ui;
        Prefs g = ui.workspaces == null ? null : ui.workspaces.prefs();
        this.secret = new TokenStore(g, PREF_SECRET);
        this.settings = AutoPush.Settings.fromJson(prefs() == null ? null : prefs().get(PREF_SETTINGS));
        this.elastic = ElasticPush.Config.fromJson(g == null ? null : g.get(PREF_ELASTIC));
        AtomicInteger n = new AtomicInteger();
        this.exec = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1000), r -> {
            Thread t = new Thread(r, "JCrawl-autopush-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }, (task, pool) -> ui.engine.log("Tự đẩy: hàng đợi đầy, bỏ 1 request (bật lại sau khi bớt tải)", null));
        ui.engine.setProxyTap(this::exchange);
        ui.engine.setReleasedTap(this::released);
    }

    /**
     * V_15.12 "Gửi tới site xong thì đẩy luôn lên server theo dõi": a held request JCrawl just sent (with its real
     * response) is written straight to the round's index, so it reaches the server even when Logger++ missed it.
     */
    void released(Engine.Message m, long atMs) {
        if (m == null || m.request() == null || m.response() == null || !ui.engine.config().heldPushDirect) {
            return;
        }
        if (!ready()) {
            ui.engine.log("Đẩy luôn bản vừa gửi tới site theo dõi: CHƯA cấu hình Elastic / round, bỏ qua.", null);
            return;
        }
        pushNow(List.of(new LoggerExportDialog.Row(m.service(), m.request(), m.response(), atMs, atMs, "EXTENSIONS",
                "Hàng chờ Chặn")));
    }

    private Prefs prefs() {
        try {
            Prefs p = ui.workspaces == null ? null : ui.workspaces.projectPrefs();
            return p != null ? p : ui.workspaces == null ? null : ui.workspaces.prefs();
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ settings
    AutoPush.Settings settings() {
        return settings;
    }

    void setSettings(AutoPush.Settings s) {
        boolean was = settings.enabled();
        settings = s;
        if (prefs() != null) {
            prefs().set(PREF_SETTINGS, s.toJson());
        }
        if (was && !s.enabled()) {
            int dropped = exec.getQueue().size();
            exec.getQueue().clear();
            ui.engine.log("Tự đẩy lên server: TẮT" + (dropped > 0 ? " (bỏ " + dropped + " request đang chờ trong hàng đợi)" : ""), null);
        } else if (!was && s.enabled()) {
            ui.engine.log("Tự đẩy lên server: BẬT (round " + ui.tracking.config().round() + ")", null);
        }
        fire();
    }

    ElasticPush.Config elastic() {
        return elastic;
    }

    void setElastic(ElasticPush.Config c) {
        elastic = c;
        format = null;
        formatIndex = "";
        Prefs g = ui.workspaces == null ? null : ui.workspaces.prefs();
        if (g != null) {
            g.set(PREF_ELASTIC, c.toJson());
        }
        fire();
    }

    /** Ready to write: Elastic configured, a password / key, a round. */
    boolean ready() {
        return elastic.ready() && secret.present() && !Text.blank(index());
    }

    String index() {
        return Text.nz(ui.tracking.config().round()).toLowerCase(Locale.ROOT);
    }

    void addListener(Runnable r) {
        listeners.addIfAbsent(r);
    }

    private void fire() {
        Runnable all = () -> listeners.forEach(r -> Ui.runSafe("Tự đẩy", r));
        if (SwingUtilities.isEventDispatchThread()) {
            all.run();
        } else {
            SwingUtilities.invokeLater(all);
        }
    }

    List<Pending> pending() {
        expire();
        return List.copyOf(pending);
    }

    String statusLine() {
        AutoPush.Settings s = settings;
        if (!s.enabled()) {
            return "Tự đẩy: tắt";
        }
        return "Tự đẩy: bật · đã đẩy " + pushed.get() + " · chờ quyết định " + pending.size() + (failed.get() > 0 ? " · lỗi " + failed.get() : "")
                + (ready() ? "" : " · CHƯA cấu hình Elastic");
    }

    // ------------------------------------------------------------------ the tap (Proxy thread: just queue)
    void exchange(Engine.Message m, long atMs) {
        if (!settings.enabled() || m == null || m.request() == null || m.response() == null) {
            return;
        }
        exec.execute(() -> {
            try {
                handle(m, atMs);
            } catch (RuntimeException e) {
                ui.engine.log("Tự đẩy: lỗi " + e, null);
            }
        });
    }

    static String apiKey(String method, Service s, String path) {
        String p = path;
        int q = p.indexOf('?');
        if (q >= 0) {
            p = p.substring(0, q);
        }
        return method.toUpperCase(Locale.ROOT) + " " + s.host().toLowerCase(Locale.ROOT) + ":" + s.port() + p;
    }

    /** Facts + decision for one exchange (package-private for tests). */
    AutoPush.Decision decide(Engine.Message m) {
        String[] rl = Text.requestLine(m.request());
        String method = rl == null ? "GET" : rl[0];
        String pq = rl == null ? "/" : rl[1];
        Service s = m.service();
        Integer st = HttpBytes.statusCode(m.response());
        int status = st == null ? 0 : st;
        String path = pq.indexOf('?') < 0 ? pq : pq.substring(0, pq.indexOf('?'));
        TargetEntry t = ui.engine.sameApi().row(method, pq, s);
        String key = apiKey(method, s, pq);
        List<String> dup = new ArrayList<>();
        for (ServerItem i : ui.tracking.items()) {
            if (i.pathKey().equalsIgnoreCase(key)) {
                dup.add("server đã có (" + (i.esCount() > 0 ? i.esCount() + " lần gọi" : "1 dòng") + (i.nameEmpty() ? "" : ", tên: " + i.name()) + ")");
                break;
            }
        }
        Written here = written(index());
        if (here.apis.contains(key)) {
            dup.add("JCrawl đã đẩy API này trong phiên");
        }
        String same = ui.engine.sameApi().key(method, s, pq, m.request());
        if (dup.isEmpty()) {
            String before = here.same.get(same);
            ApiGroup line = ui.engine.originOf(same);
            themythofcrawl.server.Reconcile.GroupState on = line == null ? null : TrackingService.stateOf(line.gid());
            if (before != null) {
                dup.add("JCrawl đã đẩy API này trong phiên với giá trị khác: " + Text.shortPath(before, 60)
                        + (t != null && here.rows.contains(rowKey(t)) ? " (cùng dòng Excel " + t.rowNo() + ")" : ""));
            } else if (on != null && !on.links().isEmpty()) {
                dup.add("server đã có API này với giá trị khác: " + Text.shortPath(on.links().get(0).item().path(), 60));
            }
        }
        if (t != null && here.rows.contains(rowKey(t)) && dup.isEmpty()) {
            dup.add("đã đẩy 1 API cùng dòng Excel " + t.rowNo());
        }
        Prefs p = prefs();
        boolean always = p != null && lines(p.get(PREF_ALWAYS)).contains(key);
        boolean never = p != null && lines(p.get(PREF_NEVER)).contains(key);
        AutoPush.Facts f = new AutoPush.Facts(method, s.host(), s.port(), pq, status, ui.engine.inBurpScope(m.url()),
                ui.engine.isStaticPath(path), t != null, dup, here.exact.contains(ElasticPush.fingerprint(s, m.request(), m.response())),
                ui.engine.config().captureEnabled, always, never);
        return AutoPush.decide(settings, f);
    }

    private static String path(String pq) {
        return pq.indexOf('?') < 0 ? pq : pq.substring(0, pq.indexOf('?'));
    }

    private static String rowKey(TargetEntry t) {
        return t.rowNo() + "|" + t.sttText();
    }

    private void handle(Engine.Message m, long atMs) {
        AutoPush.Decision d = decide(m);
        String[] rl = Text.requestLine(m.request());
        String method = rl == null ? "GET" : rl[0];
        String pq = rl == null ? "/" : rl[1];
        int status = HttpBytes.statusCode(m.response()) == null ? 0 : HttpBytes.statusCode(m.response());
        switch (d.kind()) {
            case PUSH -> push(m.service(), m.request(), m.response(), atMs, method, pq, d.reason());
            case ASK -> {
                expire();
                while (pending.size() >= MAX_PENDING) {
                    Pending old = pending.remove(0);
                    ui.engine.log("Tự đẩy: bỏ dòng chờ cũ nhất " + old.method() + " " + old.path(), null);
                }
                pending.add(new Pending(seq.incrementAndGet(), atMs, m.service(), m.request(), m.response(), method, pq, status,
                        d.reason(), apiKey(method, m.service(), pq)));
                ui.engine.log("Tự đẩy: chờ bạn quyết định " + method + " " + pq + " (" + d.reason() + ")", null);
                fire();
                SwingUtilities.invokeLater(() -> ui.flash("Chờ quyết định đẩy lên server: " + method + " " + Text.shortPath(pq, 50)
                        + " (" + d.reason() + ")"));
            }
            case SKIP -> {
                // filters: silent (no log spam)
            }
        }
    }

    /** Writes one exchange to Elastic (on the autopush thread), 2 retries on network errors. */
    private boolean push(Service s, byte[] req, byte[] resp, long atMs, String method, String pq, String why) {
        return push(index(), s, req, resp, atMs, method, pq, why);
    }

    private boolean push(String idx, Service s, byte[] req, byte[] resp, long atMs, String method, String pq, String why) {
        if (!ready()) {
            failed.incrementAndGet();
            ui.engine.log("Tự đẩy: chưa cấu hình Elastic (địa chỉ, mật khẩu, round) - không đẩy " + method + " " + pq, null);
            fire();
            return false;
        }
        if (!idx.equals(formatIndex)) { // learn once per index; null = Logger++ defaults
            format = elasticFactory.apply(elastic).learn(elastic, secret.get(), idx);
            formatIndex = idx;
        }
        java.util.Map<String, Object> doc = ElasticPush.document(s, req, resp, atMs, atMs, "PROXY", format);
        ElasticPush.Result r = null;
        last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            r = elasticFactory.apply(elastic).add(elastic, secret.get(), idx, doc);
            if (r.ok() || r.httpStatus() == 401 || r.httpStatus() == 403 || r.httpStatus() == 400) {
                break;
            }
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (r != null && r.ok()) {
            Written now = written(idx);
            now.exact.add(ElasticPush.fingerprint(s, req, resp));
            now.apis.add(apiKey(method, s, pq));
            now.same.putIfAbsent(ui.engine.sameApi().key(method, s, pq, req), path(pq));
            TargetEntry t = ui.engine.sameApi().row(method, pq, s);
            if (t != null) {
                now.rows.add(rowKey(t));
            }
            pushed.incrementAndGet();
            String line = "Đã đẩy lên server (round " + idx + ", không gửi lại): " + method + " " + pq + " -> "
                    + (HttpBytes.statusCode(resp) == null ? "?" : HttpBytes.statusCode(resp)) + " · " + why;
            ui.engine.log(line, null);
            ActivityLog.add(ActivityLog.Kind.ENGINE, line, "");
            fire();
            return true;
        }
        last = r;
        failed.incrementAndGet();
        ui.engine.log("Tự đẩy: KHÔNG đẩy được " + method + " " + pq + ": " + (r == null ? "?" : r.error()), null);
        fire();
        return false;
    }

    // ------------------------------------------------------------------ user decisions (EDT)
    void approve(List<Pending> items, boolean alwaysThisApi) {
        for (Pending p : items) {
            if (!pending.remove(p)) {
                continue;
            }
            if (alwaysThisApi) {
                remember(PREF_ALWAYS, p.apiKey());
            }
            exec.execute(() -> push(p.service(), p.request(), p.response(), p.atMs(), p.method(), p.path(), "bạn chọn Đẩy"));
        }
        fire();
    }

    void reject(List<Pending> items, boolean neverThisApi) {
        for (Pending p : items) {
            if (pending.remove(p)) {
                if (neverThisApi) {
                    remember(PREF_NEVER, p.apiKey());
                }
                ui.engine.log("Tự đẩy: bạn chọn KHÔNG đẩy " + p.method() + " " + p.path(), null);
            }
        }
        fire();
    }

    /** Why the last push did not go through; only on the push thread. */
    private ElasticPush.Result last;
    /** After so many failures in a row the rest is not tried: each one waits for the network again. */
    static final int GIVE_UP = 3;

    /** How a "Đẩy ngay" went. */
    record Sum(String round, int pushed, int already, int left, String why) {
        String say() {
            StringBuilder sb = new StringBuilder(pushed > 0 || already == 0 ? "Đã đẩy " + pushed + " request lên round " + round
                    : "Round " + round + " đã có đúng các bản này, không ghi thêm");
            if (pushed > 0 && already > 0) {
                sb.append(", ").append(already).append(" bản đã có từ trước");
            }
            return left == 0 ? sb.toString() : sb.append(". Còn ").append(left).append(" chưa đẩy được: ").append(why).toString();
        }
    }

    /** True when this very copy went into the round that is set now, in this session. */
    boolean has(LoggerExportDialog.Row r) {
        return written(index()).exact.contains(ElasticPush.fingerprint(r.service(), r.request(), r.response()));
    }

    void pushNow(List<LoggerExportDialog.Row> rows) {
        pushNow(rows, false, (r, round) -> { });
    }

    /**
     * "Đẩy lên server ngay" (the user chose these exchanges): no rules, all into the round that is set now. The same copy is
     * not written twice unless the user asked for that ({@code again}). {@code there} hears on the EDT of each one that is on
     * the server; at the end the user is told how it went.
     */
    void pushNow(List<LoggerExportDialog.Row> rows, boolean again, BiConsumer<LoggerExportDialog.Row, String> there) {
        List<LoggerExportDialog.Row> all = List.copyOf(rows);
        String round = index();
        exec.execute(() -> {
            int done = 0;
            int already = 0;
            int inARow = 0;
            int left = 0;
            String why = "";
            for (LoggerExportDialog.Row r : all) {
                if (exec.isShutdown()) {
                    return;
                }
                if (inARow >= GIVE_UP) {
                    left++;
                    continue;
                }
                String[] rl = Text.requestLine(r.request());
                String method = rl == null ? "GET" : rl[0];
                String pq = rl == null ? "/" : rl[1];
                if (!again && written(round).exact.contains(ElasticPush.fingerprint(r.service(), r.request(), r.response()))) {
                    already++;
                    ui.engine.log("Đẩy ngay: " + method + " " + pq + " đã đẩy rồi, bỏ qua", null);
                } else if (push(round, r.service(), r.request(), r.response(), r.requestTimeMs() > 0 ? r.requestTimeMs() : System.currentTimeMillis(),
                        method, pq, "bạn chọn Đẩy ngay")) {
                    done++;
                    inARow = 0;
                } else {
                    left++;
                    why = last == null ? "chưa nối với server" : Text.nz(last.error());
                    inARow = last == null || last.httpStatus() == 401 || last.httpStatus() == 403 ? GIVE_UP : inARow + 1;
                    continue;
                }
                SwingUtilities.invokeLater(() -> Ui.runSafe("Đẩy lên server", () -> there.accept(r, round)));
            }
            Sum sum = new Sum(round, done, already, left, why);
            ui.engine.log(sum.say(), null);
            SwingUtilities.invokeLater(() -> ui.flash(sum.say()));
        });
    }

    private void remember(String key, String api) {
        Prefs p = prefs();
        if (p == null) {
            return;
        }
        Set<String> s = new LinkedHashSet<>(lines(p.get(key)));
        s.add(api);
        p.set(key, String.join("\n", s));
    }

    static Set<String> lines(String v) {
        Set<String> out = new LinkedHashSet<>();
        for (String l : Text.nz(v).split("\n")) {
            if (!l.isBlank()) {
                out.add(l.trim());
            }
        }
        return out;
    }

    private void expire() {
        long now = System.currentTimeMillis();
        pending.removeIf(p -> now - p.atMs() > PENDING_TTL_MS);
    }

    /** Learns the Logger++ format from the index now (Kiểm tra); returns a sentence for the user. */
    String check() {
        if (!elastic.ready()) {
            return "Chưa nhập địa chỉ Elastic";
        }
        if (!secret.present()) {
            return "Chưa nhập mật khẩu / API key";
        }
        if (Text.blank(index())) {
            return "Chưa có round (Cài đặt server)";
        }
        ElasticPush.Format f = elasticFactory.apply(elastic).learn(elastic, secret.get(), index());
        if (f == null) {
            return "Không đọc được bản ghi mẫu trong index " + index()
                    + " (sai địa chỉ / mật khẩu, mạng, PKIX, hoặc index chưa có bản ghi). JCrawl sẽ dùng định dạng mặc định của Logger++.";
        }
        format = f;
        formatIndex = index();
        return "Kết nối được. Đã học định dạng từ index " + index() + ": " + f.fields().size() + " trường, thời gian "
                + (f.timeAsNumber() ? "dạng số" : "dạng chữ (" + f.timePattern() + ")") + ".";
    }

    /** Tests: waits until the push thread has nothing left to do. */
    boolean awaitIdle(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (exec.getQueue().isEmpty() && exec.getActiveCount() == 0) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    void close() {
        ui.engine.setProxyTap(null);
        ui.engine.setReleasedTap(null);
        exec.shutdownNow();
        try {
            exec.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
