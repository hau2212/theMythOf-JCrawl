package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import themythofcrawl.app.SameApi;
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

    /** What this session wrote into one round; what was written before is in {@link themythofcrawl.core.PushMemory}. */
    private static final class Written {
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
            ui.engine.log("Đẩy luôn bản vừa gửi: chưa cấu hình Elastic / round nên bỏ qua.", null);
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
            ui.engine.log("Tự đẩy lên server: tắt" + (dropped > 0 ? " (bỏ " + dropped + " request đang chờ trong hàng đợi)" : ""), null);
        } else if (!was && s.enabled()) {
            ui.engine.log("Tự đẩy lên server: bật (round " + ui.tracking.config().round() + ")", null);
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

    /** The password or key; pages that say whether JCrawl is connected hear of it. */
    void setSecret(String value, boolean sessionOnly) {
        secret.set(value, sessionOnly);
        fire();
    }

    /** Ready to write: Elastic configured, a password / key, a round. */
    boolean ready() {
        return elastic.ready() && secret.present() && !Text.blank(index());
    }

    /** What has to be filled in before anything can be written; empty = nothing. */
    List<String> missing() {
        List<String> out = new ArrayList<>();
        if (!elastic.ready()) {
            out.add("địa chỉ Elastic");
        }
        if (!secret.present()) {
            out.add("mật khẩu hoặc API key của Elastic");
        }
        if (Text.blank(index())) {
            out.add("số round");
        }
        return out;
    }

    String index() {
        return Text.nz(ui.tracking.config().round()).toLowerCase(Locale.ROOT);
    }

    void addListener(Runnable r) {
        listeners.addIfAbsent(r);
    }

    void removeListener(Runnable r) {
        listeners.remove(r);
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
        return "Tự đẩy: bật, đã đẩy " + pushed.get() + (pending.isEmpty() ? "" : ", đang hỏi " + pending.size()) + (failed.get() > 0 ? ", lỗi " + failed.get() : "")
                + (ready() ? "" : ", chưa nối với server");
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
        if (here.apis.contains(key) || ui.engine.pushes().sent(index()).containsKey(SameApi.address(method, s, pq, m.request()))) {
            dup.add("JCrawl đã đẩy API này");
        }
        String same = ui.engine.sameApi().key(method, s, pq, m.request());
        if (dup.isEmpty()) {
            String before = here.same.get(same);
            ApiGroup line = ui.engine.originOf(same);
            themythofcrawl.server.Reconcile.GroupState on = line == null ? null : TrackingService.stateOf(line.gid());
            if (before != null) {
                dup.add("JCrawl đã đẩy API này trong phiên với giá trị khác: " + Text.shortPath(before, 60)
                        + (t != null && here.rows.contains(rowKey(t)) ? " (cùng dòng Excel " + t.line() + ")" : ""));
            } else if (on != null && !on.links().isEmpty()) {
                dup.add("server đã có API này với giá trị khác: " + Text.shortPath(on.links().get(0).item().path(), 60));
            }
        }
        if (t != null && here.rows.contains(rowKey(t)) && dup.isEmpty()) {
            dup.add("đã đẩy 1 API cùng dòng Excel " + t.line());
        }
        boolean always = always(true).contains(key), never = always(false).contains(key);
        AutoPush.Facts f = new AutoPush.Facts(method, s.host(), s.port(), pq, status, ui.engine.inBurpScope(m.url()),
                ui.engine.isStaticPath(path), t != null, dup, ui.engine.pushes().has(index(), ElasticPush.fingerprint(s, m.request(), m.response())),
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

    /** One exchange on its way into one round. */
    private record Item(String round, Service service, byte[] request, byte[] response, long atMs, String method, String pq, String why) {
        String label() {
            return method + " " + pq;
        }
    }

    /** DOUBT = the connection broke after it was sent: it may be there. */
    private enum How { IN, DOUBT, NO }

    /** Between two tries of one that never left this computer. */
    volatile long retryMs = 2_000;
    /** What was written shows in the round after about so long: earlier there is no use in looking for it. */
    volatile long arriveMs = 15_000;

    /**
     * Writes one exchange to Elastic (on the autopush thread). The server only adds: one that may have arrived is looked for in the
     * round before it is written a second time (up to V_16.15 it was written up to three times).
     */
    private boolean push(Service s, byte[] req, byte[] resp, long atMs, String method, String pq, String why) {
        Item i = new Item(index(), s, req, resp, atMs, method, pq, why);
        int before = before(i);
        How h = write(i);
        if (h == How.DOUBT && inARow < GIVE_UP) {
            pause(arriveMs, null);
            h = again(i, before, ui.tracking.readNow(), true);
        }
        inARow = h == How.IN ? 0 : inARow + 1;
        return h == How.IN || failed(i);
    }

    /** Failures one after another of what is pushed by itself; only on the push thread. */
    private int inARow;

    /**
     * The round was read ({@code unread} null): it is there, or it is written once more ({@code more}). {@code before} below 0: nobody
     * knows what the round had, so a line there may be an older one.
     */
    private How again(Item i, int before, String unread, boolean more) {
        int now = unread == null ? lines(i) : 0;
        if (before >= 0 && now > before) {
            arrived(i);
            return How.IN;
        }
        How h = unread == null && more && (before >= 0 || now == 0) ? write(i) : How.DOUBT;
        if (h == How.DOUBT) {
            last = new ElasticPush.Result(false, last.httpStatus(), Text.nz(last.error()) + ". Chưa rõ server đã nhận chưa, lấy lại round để xem", true);
        }
        return h;
    }

    /** How many calls the round has for this address, as last read; -1 = it was never read. */
    private int before(Item i) {
        return ui.tracking.fetchedAt() == 0 ? -1 : lines(i);
    }

    private int lines(Item i) {
        String key = apiKey(i.method, i.service, i.pq);
        int n = 0;
        for (ServerItem x : ui.tracking.items()) {
            n += x.pathKey().equalsIgnoreCase(key) ? Math.max(1, x.esCount()) : 0;
        }
        return n;
    }

    private void pause(long ms, Job job) {
        long end = System.currentTimeMillis() + ms;
        try {
            for (long left = ms; left > 0 && (job == null || !job.stop); left = end - System.currentTimeMillis()) {
                Thread.sleep(Math.min(200, left));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private How write(Item i) {
        last = null;
        if (!ready()) {
            return How.NO;
        }
        if (!i.round.equals(formatIndex)) { // learn once per index; null = Logger++ defaults
            format = elasticFactory.apply(elastic).learn(elastic, secret.get(), i.round);
            formatIndex = i.round;
        }
        Map<String, Object> doc = ElasticPush.document(i.service, i.request, i.response, i.atMs, i.atMs, "PROXY", format);
        for (int attempt = 0; attempt < 3; attempt++) {
            last = elasticFactory.apply(elastic).add(elastic, secret.get(), i.round, doc);
            if (last.ok()) {
                arrived(i);
                return How.IN;
            }
            if (last.unsure()) {
                return How.DOUBT;
            }
            if (last.httpStatus() != 0 && last.httpStatus() != 429 || Thread.currentThread().isInterrupted()) {
                return How.NO;
            }
            if (attempt < 2) {
                pause(retryMs, null);
            }
        }
        return How.NO;
    }

    private void arrived(Item i) {
        Written now = written(i.round);
        ui.engine.pushes().add(i.round, ElasticPush.fingerprint(i.service, i.request, i.response), SameApi.address(i.method, i.service, i.pq, i.request),
                System.currentTimeMillis());
        now.apis.add(apiKey(i.method, i.service, i.pq));
        now.same.putIfAbsent(ui.engine.sameApi().key(i.method, i.service, i.pq, i.request), path(i.pq));
        TargetEntry t = ui.engine.sameApi().row(i.method, i.pq, i.service);
        if (t != null) {
            now.rows.add(rowKey(t));
        }
        pushed.incrementAndGet();
        Integer st = HttpBytes.statusCode(i.response);
        String line = "Đã đẩy lên server (round " + i.round + ", không gửi lại): " + i.label() + ": " + (st == null ? "?" : st) + " · " + i.why;
        ui.engine.log(line, null);
        ActivityLog.add(ActivityLog.Kind.ENGINE, line, "");
        fire();
    }

    private boolean failed(Item i) {
        failed.incrementAndGet();
        ui.engine.log("Không đẩy được " + i.label() + ": " + reason(), null);
        fire();
        return false;
    }

    private String reason() {
        return last == null ? "chưa nối với server (địa chỉ, mật khẩu, round)" : Text.nz(last.error());
    }

    // ------------------------------------------------------------------ user decisions (EDT)
    void approve(List<Pending> items, boolean alwaysThisApi) {
        for (Pending p : items) {
            if (!pending.remove(p)) {
                continue;
            }
            if (alwaysThisApi) {
                remember(true, p.apiKey());
            }
            exec.execute(() -> push(p.service(), p.request(), p.response(), p.atMs(), p.method(), p.path(), "bạn chọn Đẩy"));
        }
        fire();
    }

    void reject(List<Pending> items, boolean neverThisApi) {
        for (Pending p : items) {
            if (pending.remove(p)) {
                if (neverThisApi) {
                    remember(false, p.apiKey());
                }
                ui.engine.log("Tự đẩy: bạn chọn không đẩy " + p.method() + " " + p.path(), null);
            }
        }
        fire();
    }

    /** Undo of {@link #reject}: they are asked about again. */
    void askAgain(List<Pending> items, boolean neverThisApi) {
        Set<String> never = always(false);
        for (Pending p : items) {
            if (!pending.contains(p)) {
                pending.add(p);
                if (neverThisApi) {
                    never.remove(p.apiKey());
                }
            }
        }
        if (neverThisApi) {
            setAlways(false, never);
        }
        pending.sort(java.util.Comparator.comparingLong(Pending::atMs));
        fire();
    }

    /** V_16.21: the APIs that are always pushed, or ({@code push} false) never: "GET host:443/path". */
    Set<String> always(boolean push) {
        Prefs p = prefs();
        return p == null ? new LinkedHashSet<>() : lines(p.get(push ? PREF_ALWAYS : PREF_NEVER));
    }

    void setAlways(boolean push, java.util.Collection<String> keys) {
        if (prefs() != null) {
            prefs().set(push ? PREF_ALWAYS : PREF_NEVER, String.join("\n", keys));
        }
    }

    /** Why the last push did not go through; only on the push thread. */
    private ElasticPush.Result last;
    /** After so many failures in a row the rest is not tried: each one waits for the network again. */
    static final int GIVE_UP = 3;

    /** How a "Đẩy ngay" went. {@code cut}: it did not run to its end because the user stopped it, or chose another round. */
    record Sum(String round, int pushed, int already, int left, String why, boolean cut) {
        String say() {
            StringBuilder sb = new StringBuilder(pushed > 0 || already == 0 ? "Đã đẩy " + pushed + " request lên round " + round
                    : "Round " + round + " đã có đúng các bản này, không ghi thêm");
            if (pushed > 0 && already > 0) {
                sb.append(", ").append(already).append(" bản đã có từ trước");
            }
            return left == 0 ? sb.toString() : sb.append(". Còn ").append(left).append(cut ? " chưa đẩy: " : " chưa đẩy được: ").append(why).toString();
        }
    }

    /** Hears on the EDT how a "Đẩy ngay" goes. */
    interface Steps {
        /** This one is on the server. */
        void there(LoggerExportDialog.Row r, String round);

        /** This one is not; {@code why} says so. */
        default void not(LoggerExportDialog.Row r, String why) {
        }

        /** This one is being written now, or, null, the round is read to see which ones arrived. */
        default void at(int done, LoggerExportDialog.Row r) {
        }

        default void end(Sum sum) {
        }
    }

    /** A "Đẩy ngay" that runs. */
    static final class Job {
        private volatile boolean stop;

        /** Ends after the one that is on its way. */
        void stop() {
            stop = true;
        }
    }

    /** True when this very copy went into the round that is set now. */
    boolean has(LoggerExportDialog.Row r) {
        return ui.engine.pushes().has(index(), ElasticPush.fingerprint(r.service(), r.request(), r.response()));
    }

    void pushNow(List<LoggerExportDialog.Row> rows) {
        pushNow(rows, false, (r, round) -> { });
    }

    void pushNow(List<LoggerExportDialog.Row> rows, boolean again, BiConsumer<LoggerExportDialog.Row, String> there) {
        push(rows, again, there::accept);
    }

    /**
     * "Đẩy lên server ngay" (the user chose these exchanges): no rules, all into the round that is set now; when the user chooses
     * another round meanwhile it ends. The same copy is not written twice unless the user asked for that ({@code again}). At the end
     * the user is told how it went.
     */
    Job push(List<LoggerExportDialog.Row> rows, boolean again, Steps steps) {
        List<LoggerExportDialog.Row> all = List.copyOf(rows);
        String round = index();
        Job job = new Job();
        exec.execute(() -> {
            Sum sum = run(all, round, again, steps, job);
            if (sum != null) {
                ui.engine.log(sum.say(), null);
                tell(() -> {
                    ui.flash(sum.say());
                    steps.end(sum);
                });
            }
        });
        return job;
    }

    private static void tell(Runnable r) {
        SwingUtilities.invokeLater(() -> Ui.runSafe("Đẩy lên server", r));
    }

    /** Null = the extension is being unloaded. */
    private Sum run(List<LoggerExportDialog.Row> all, String round, boolean again, Steps steps, Job job) {
        int done = 0, already = 0, bad = 0, at = 0;
        String why = "", cut = null;
        Map<LoggerExportDialog.Row, Item> doubt = new LinkedHashMap<>();
        Map<LoggerExportDialog.Row, Integer> before = new java.util.HashMap<>();
        Map<String, Integer> wrote = new java.util.HashMap<>();
        List<LoggerExportDialog.Row> not = new ArrayList<>();
        for (LoggerExportDialog.Row r : all) {
            if (exec.isShutdown()) {
                return null;
            }
            cut = job.stop ? "bạn đã dừng" : !round.equals(index()) ? "round đã đổi" : null;
            if (cut != null) {
                break;
            }
            int n = at++;
            String[] rl = Text.requestLine(r.request());
            Item i = new Item(round, r.service(), r.request(), r.response(), r.requestTimeMs() > 0 ? r.requestTimeMs() : System.currentTimeMillis(),
                    rl == null ? "GET" : rl[0], rl == null ? "/" : rl[1], "bạn chọn Đẩy ngay");
            if (bad >= GIVE_UP) {
                not.add(r);
                continue;
            }
            tell(() -> steps.at(n, r));
            if (!again && ui.engine.pushes().has(round, ElasticPush.fingerprint(r.service(), r.request(), r.response()))) {
                already++;
                ui.engine.log("Đẩy ngay: " + i.label() + " đã đẩy rồi, bỏ qua", null);
                tell(() -> steps.there(r, round));
                continue;
            }
            String address = apiKey(i.method, i.service, i.pq);
            before.put(r, before(i) < 0 ? -1 : lines(i) + wrote.getOrDefault(address, 0));
            How h = write(i);
            if (h == How.IN) {
                wrote.merge(address, 1, Integer::sum);
                done++;
                bad = 0;
                tell(() -> steps.there(r, round));
                continue;
            }
            why = reason();
            if (h == How.DOUBT) {
                doubt.put(r, i);
                bad++;
            } else {
                failed(i);
                not.add(r);
                bad = last == null || last.httpStatus() == 401 || last.httpStatus() == 403 ? GIVE_UP : bad + 1;
            }
        }
        List<LoggerExportDialog.Row> rest = all.subList(at, all.size());
        if (!doubt.isEmpty()) {
            // the round tells which of them arrived; only the others are written once more
            tell(() -> steps.at(all.size(), null));
            pause(arriveMs, null);
            String unread = round.equals(index()) ? ui.tracking.readNow() : "round đã đổi";
            for (Map.Entry<LoggerExportDialog.Row, Item> d : doubt.entrySet()) {
                if (exec.isShutdown()) {
                    return null;
                }
                last = new ElasticPush.Result(false, 0, "Mất kết nối giữa chừng", true);
                if (again(d.getValue(), before.get(d.getKey()), unread, !job.stop) == How.IN) {
                    done++;
                    tell(() -> steps.there(d.getKey(), round));
                } else {
                    failed(d.getValue());
                    why = reason();
                    not.add(d.getKey());
                }
            }
        }
        String because = why, cutBy = cut;
        not.forEach(r -> tell(() -> steps.not(r, because)));
        rest.forEach(r -> tell(() -> steps.not(r, cutBy)));
        return new Sum(round, done, already, not.size() + rest.size(), rest.isEmpty() ? why : cut, !rest.isEmpty());
    }

    /** An API is in one of the two lists, the one that was chosen last. */
    private void remember(boolean push, String api) {
        Set<String> to = always(push), from = always(!push);
        to.add(api);
        setAlways(push, to);
        if (from.remove(api)) {
            setAlways(!push, from);
        }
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

    /** Nothing waits to be written. */
    boolean idle() {
        return exec.getQueue().isEmpty() && exec.getActiveCount() == 0;
    }

    /** Tests: waits until the push thread has nothing left to do. */
    boolean awaitIdle(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (idle()) {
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
