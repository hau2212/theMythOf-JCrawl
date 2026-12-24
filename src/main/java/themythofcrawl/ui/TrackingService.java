package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.project.ProjectData;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.RoundGuard;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TokenStore;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;

/**
 * V_11.7 "Server tracking": the round on the server is the source of truth. Reads it (never through Burp), keeps
 * snapshots, reconciles with the open workspace and confirms that what JCrawl sent
 * really arrived. One per MainPanel.
 */
final class TrackingService implements Engine.TrackingGuard {
    static volatile TrackingService current;

    private final MainPanel ui;
    final TokenStore tokens;
    final RoundGuard guard = new RoundGuard();
    private volatile TrackingConfig cfg;
    private volatile List<ServerItem> items = List.of();
    private volatile Reconcile.Result result;
    private volatile List<RoundStore.Change> changes = List.of();
    private volatile String status = "Chưa cấu hình server theo dõi";
    private volatile boolean error;
    private volatile long fetchedAt;
    /** V_16.13 (V6): whether {@link #items} know their note and owner. */
    private volatile boolean notesKnown = true;
    /** Goes up whenever the lines shown are replaced, so a slow read of older ones is dropped. */
    private int shown;
    /** The client of a configuration; tests put their own here. */
    java.util.function.Function<TrackingConfig, TrackingClient> clients = TrackingClient::http;
    private volatile boolean busy;
    /** V_16.17: what must not wait until a round is read; done between two pages. */
    private final java.util.concurrent.LinkedBlockingQueue<Runnable> urgent = new java.util.concurrent.LinkedBlockingQueue<>();
    /** Lines written or read one by one since the reading of the round began, by their id; null = nothing is read. Tracking thread. */
    private Map<String, ServerItem> meanwhile;
    /** How far the reading is. {@code of} 0 = not known; {@code trying}: "" or why the page is asked for again. */
    record Reading(int page, int of, String trying, boolean stopping) {
    }

    private volatile Reading reading;
    private volatile boolean stopReading;
    private final CopyOnWriteArrayList<Runnable> readers = new CopyOnWriteArrayList<>();
    final ServerWrites writes;
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "JCrawl-tracking");
        t.setDaemon(true);
        return t;
    });
    private java.util.concurrent.ScheduledFuture<?> auto;
    private java.util.concurrent.ScheduledFuture<?> confirm;
    /** Last "did it arrive?" verdict per URL key (shown in the send log). */
    final Map<String, String> confirmations = new java.util.concurrent.ConcurrentHashMap<>();

    TrackingService(MainPanel ui) {
        this.ui = ui;
        this.tokens = new TokenStore(ui.workspaces == null ? null : ui.workspaces.prefs());
        this.cfg = TrackingConfig.load(prefs(), projectPrefs());
        writes = new ServerWrites(ui, this);
        current = this;
        ui.engine.setTrackingGuard(this);
        BranchTree.serverOnlySource = this::serverOnlyForTree;
        openLog();
        loadOffline();
        schedule();
    }

    private themythofcrawl.app.Prefs prefs() {
        return ui.workspaces == null ? null : ui.workspaces.prefs();
    }

    private themythofcrawl.app.Prefs projectPrefs() {
        return ui.workspaces == null ? null : ui.workspaces.projectPrefs();
    }

    void addListener(Runnable r) {
        listeners.addIfAbsent(r);
    }

    private void fire() {
        Runnable r = () -> {
            for (Runnable l : listeners) {
                Ui.runSafe("Server", l);
            }
            if (ui.treeTab != null) {
                ui.treeTab.refreshIfVisible();
            }
            ui.syncHeader();
        };
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }

    // ------------------------------------------------------------------ config
    TrackingConfig config() {
        return cfg;
    }

    /** The list a line belongs to: this server, this round. Lines and undos of one place never go to another. */
    static String place(TrackingConfig c) {
        return c.roundUrl();
    }

    String place() {
        return place(cfg);
    }

    /** The workspace is another one: its log, and which of its APIs the round has. */
    void follow() {
        openLog();
        reconcileSoon();
    }

    private void openLog() {
        Path ws = cfg.ready() ? workspace() : null;
        String round = cfg.round();
        urgent(() -> writes.open(ws, round));
    }

    void setConfig(TrackingConfig c) {
        boolean otherRound = !c.round().equals(cfg.round());
        boolean other = !place(c).equals(place());
        synchronized (this) {
            cfg = c;
            if (other) {
                // V_16.13 (V4): everything said about the old round goes at once
                shown++;
                items = List.of();
                result = null;
                changes = List.of();
                statusCounts = Map.of();
                fetchedAt = 0;
                error = false;
                notesKnown = true;
                confirmations.clear();
                guard.forget();
                status = c.ready() ? "Round " + c.round() + ": chưa lấy" : "Chưa cấu hình server theo dõi";
            }
        }
        c.save(prefs(), projectPrefs());
        if (otherRound) {
            loadOffline();
        }
        if (other) {
            openLog();
        }
        schedule();
        fire();
    }

    boolean ready() {
        return cfg.ready() && tokens.present();
    }

    String status() {
        return status;
    }

    boolean error() {
        return error;
    }

    long fetchedAt() {
        return fetchedAt;
    }

    List<ServerItem> items() {
        return items;
    }

    Reconcile.Result result() {
        return result;
    }

    /** False = a copy written by an old version is shown, which knew neither notes nor owners. */
    boolean notesKnown() {
        return notesKnown;
    }

    List<RoundStore.Change> changes() {
        return changes;
    }

    /** Header chip: "Round 4902 · 118/120" (on server / JCrawl APIs on server). */
    String chip() {
        if (!cfg.ready()) {
            return "";
        }
        Reconcile.Result r = result;
        if (r == null) {
            return "Round " + cfg.round() + (error ? " · lỗi" : "");
        }
        int on = r.count(Reconcile.State.SYNCED) + r.count(Reconcile.State.MISMATCH);
        return "Round " + cfg.round() + " · " + items.size() + " trên server · " + on + "/" + r.groups().size() + " của tôi";
    }

    static Reconcile.GroupState stateOf(int gid) {
        TrackingService t = current;
        Reconcile.Result r = t == null ? null : t.result;
        return r == null ? null : r.of(gid);
    }

    // ------------------------------------------------------------------ fetch
    private void schedule() {
        if (auto != null) {
            auto.cancel(false);
            auto = null;
        }
        int m = cfg.refreshMinutes();
        if (m > 0 && cfg.ready()) {
            auto = timer.scheduleWithFixedDelay(() -> refresh(false), m, m, TimeUnit.MINUTES);
        }
    }

    /** The last snapshot of the round, read in the background; dropped when something newer is shown meanwhile. */
    private void loadOffline() {
        TrackingConfig c = cfg;
        Path ws = c.ready() ? workspace() : null;
        if (ws == null) {
            return;
        }
        int at;
        synchronized (this) {
            at = shown;
        }
        timer.execute(() -> {
            try {
                List<Path> snaps = RoundStore.list(ws, c.round());
                if (snaps.isEmpty()) {
                    return;
                }
                List<ServerItem> it = RoundStore.read(snaps.get(0));
                boolean notes = RoundStore.hasNotes(snaps.get(0));
                List<RoundStore.Change> log = RoundStore.readChanges(ws, c.round());
                if (log == null) {                                  // written by V_16.12 or older
                    log = snaps.size() < 2 ? List.of() : RoundStore.diff(RoundStore.read(snaps.get(1)), it,
                            notes && RoundStore.hasNotes(snaps.get(1)), java.nio.file.Files.getLastModifiedTime(snaps.get(0)).toMillis());
                }
                Reconcile.Result r = reconciled(c, it);
                synchronized (this) {
                    if (at != shown) {
                        return;
                    }
                    shown++;
                    items = List.copyOf(it);
                    notesKnown = notes;
                    changes = List.copyOf(log);
                    guard.server(items);
                    result = r;
                    status = "Dữ liệu round " + c.round() + " lúc " + snaps.get(0).getFileName().toString().replace(".json", "")
                            + " (bấm Lấy round ngay để cập nhật)";
                }
                fire();
            } catch (java.io.IOException | RuntimeException e) {
                ui.engine.log("Không đọc được bản round đã lưu: " + e.getMessage(), null);
            }
        });
    }

    private Path workspace() {
        try {
            return ui.engine.savedOnDisk() ? Path.of(ui.engine.workspaceLocation()) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Fetches the round in the background. {@code interactive}: may ask "is this the right round?". */
    void refresh(boolean interactive) {
        if (busy) {
            return;
        }
        TrackingConfig c = cfg;
        if (!c.ready()) {
            status = "Chưa cấu hình server / round";
            error = true;
            fire();
            return;
        }
        if (!tokens.present()) {
            status = "Chưa nhập token";
            error = true;
            fire();
            return;
        }
        busy = true;
        timer.execute(() -> read(c, interactive));
    }

    /** Reads the round and waits for it. Null = it was read, else why it was not. Not on the EDT. */
    String readNow() {
        TrackingConfig c = cfg;
        if (!c.ready() || !tokens.present()) {
            return c.ready() ? "Chưa nhập token" : "Chưa cấu hình server / round";
        }
        try {
            return timer.submit(() -> read(c, false)).get(2, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "Đang đóng";
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | java.util.concurrent.RejectedExecutionException e) {
            return "Chưa đọc được round";
        }
    }

    // ------------------------------------------------------------------ V_16.17: seen, stopped, and work in between
    /** On the tracking thread as soon as it can: at once, or after the page that is being read. */
    void urgent(Runnable r) {
        urgent.add(r);
        try {
            timer.execute(this::drain);
        } catch (java.util.concurrent.RejectedExecutionException closing) {
            urgent.clear();
        }
    }

    /** One at a time: a round that is asked for gets its turn, and the rest is done between its pages. */
    private void drain() {
        Runnable r = urgent.poll();
        if (r != null && !timer.isShutdown()) {
            work(r);
        }
    }

    private void work(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            ui.engine.log("Server theo dõi: " + e, null);
        }
    }

    /** Null = nothing is being read. */
    Reading reading() {
        return reading;
    }

    /** Hears how far the reading is, on the EDT. */
    void onReading(Runnable r) {
        readers.addIfAbsent(r);
    }

    private void reading(Reading r) {
        reading = r;
        SwingUtilities.invokeLater(() -> readers.forEach(x -> Ui.runSafe("Server", x)));
    }

    /** "Dừng": what was shown before stays. */
    void stopReading() {
        Reading r = reading;
        if (r != null) {
            stopReading = true;
            reading(new Reading(r.page, r.of, r.trying, true));
            eyes.wake();
        }
    }

    private final Eyes eyes = new Eyes();

    /** Between two pages the tracking thread does what is urgent; "Dừng" does not wait for an answer that does not come. */
    private final class Eyes implements TrackingClient.Watch {
        private TrackingConfig of;
        private Thread asking;

        @Override
        public void page(int page, int of) {
            reading(new Reading(page, of, "", stopReading));
        }

        @Override
        public void again(int attempt, String why) {
            Reading r = reading;
            reading(new Reading(r == null ? 1 : r.page, r == null ? 0 : r.of, why + ", thử lần " + attempt, stopReading));
        }

        private boolean over() {
            return stopReading || !place(of).equals(place()) || timer.isShutdown();
        }

        @Override
        public boolean pause(long ms) {
            long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms);
            int now = ms > 0 ? 0 : urgent.size();                 // work that asks for more work goes on after the next page
            try {
                while (!over()) {
                    long left = end - System.nanoTime();
                    if (left <= 0 && now-- <= 0) {
                        return true;
                    }
                    Runnable r = left <= 0 ? urgent.poll() : urgent.poll(Math.min(left, 50_000_000L), TimeUnit.NANOSECONDS);
                    if (r != null) {
                        work(r);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return false;
        }

        @Override
        public synchronized void asking(boolean on) {
            asking = on ? Thread.currentThread() : null;
            if (!on && stopReading) {
                Thread.interrupted();                 // it was meant for the answer that is no longer waited for
            }
        }

        synchronized void wake() {
            if (asking != null) {
                asking.interrupt();
            }
        }
    }

    /** One line as the server has it now, seen while something was written. Tracking thread. */
    void seen(ServerItem i) {
        if (meanwhile != null) {
            meanwhile.put(i.id(), i);
        }
    }

    /**
     * Lines that were just written, or found changed: shown once, after the last of them. {@code mine}: what was written, by line and
     * field; everything else that is new was done by somebody else and is a change to be told of. Tracking thread.
     */
    void wrote(TrackingConfig c, Map<String, ServerItem> now, Map<String, Map<String, String>> mine) {
        List<ServerItem> before = items, next = new ArrayList<>(before);
        next.replaceAll(x -> now.getOrDefault(x.id(), x));
        if (next.equals(before)) {
            return;
        }
        List<RoundStore.Change> found = RoundStore.diff(before, next, notesKnown, System.currentTimeMillis()).stream().filter(x -> {
            String f = switch (x.kind()) {
                case NAME -> "name";
                case NOTE -> "note";
                case OWNER -> "owner";
                default -> "";
            };
            return f.isEmpty() || !x.after().equals(mine.getOrDefault(x.item().id(), Map.of()).get(f));
        }).toList();
        if (apply(c, next, found, true, false)) {
            fire();
        }
    }

    /** A page read before a line was written still has the old value; a change by somebody after that is the newer one. */
    private List<ServerItem> newest(List<ServerItem> read) {
        Map<String, ServerItem> m = meanwhile;
        if (m == null || m.isEmpty()) {
            return read;
        }
        List<ServerItem> out = new ArrayList<>(read);
        out.replaceAll(x -> {
            ServerItem w = m.get(x.id());
            return w == null || Text.nz(x.updatedAt()).compareTo(Text.nz(w.updatedAt())) > 0 ? x : w;
        });
        return out;
    }

    private final java.util.concurrent.atomic.AtomicBoolean reconcileAsked = new java.util.concurrent.atomic.AtomicBoolean();

    /** V_16.17: which APIs the round has, worked out behind the window (it was done on the EDT with every new API). */
    void reconcileSoon() {
        if (cfg.ready() && reconcileAsked.compareAndSet(false, true)) {
            urgent(() -> {
                reconcileAsked.set(false);
                if (result != null) {
                    reconcile();
                    fire();
                }
            });
        }
    }

    /** On the tracking thread. */
    private String read(TrackingConfig c, boolean interactive) {
        busy = true;
        stopReading = false;
        eyes.of = c;
        meanwhile = new java.util.HashMap<>();
        reading(new Reading(1, 0, "", false));
        try {
            TrackingClient.Result r = clients.apply(c).fetch(c, tokens.get(), eyes);
            if (!place(c).equals(place())) {
                return "Đã đổi round";
            }
            if (r.stopped()) {
                status = "Round " + c.round() + ": đã dừng đọc" + (items.isEmpty() ? "" : fetchedAt > 0 ? ", đang hiện dữ liệu lúc "
                        + themythofcrawl.project.ProjectStore.time(fetchedAt) : ", đang hiện bản lưu lần trước");
                error = false;
                fire();
                return TrackingClient.STOPPED;
            }
            if (!r.ok()) {
                status = r.error();
                error = true;
                ui.engine.log("Server theo dõi: " + r.error() + " (token " + TokenStore.mask(tokens.get()) + ")", null);
                fire();
                return r.error();
            }
            if (interactive && !confirmRound(c, r)) {
                status = "Đã hủy: round " + c.round() + " chưa được xác nhận";
                error = true;
                fire();
                return status;
            }
            // V_13.9: read-only status counts (Todo / Doing / Reviewed...)
            TrackingClient.Status st = clients.apply(c).status(c, tokens.get());
            List<ServerItem> now = newest(r.items());
            if (!apply(c, now, items.isEmpty() ? List.of() : RoundStore.diff(items, now, notesKnown, System.currentTimeMillis()), true, true)) {
                return "Đã đổi round";
            }
            ui.engine.pushes().read(c.round().toLowerCase(java.util.Locale.ROOT));
            synchronized (this) {
                if (!place(c).equals(place())) {
                    return "Đã đổi round";
                }
                fetchedAt = System.currentTimeMillis();
                statusCounts = st.ok() ? st.counts() : Map.of();
                error = false;
                left = r.rejectedOtherRound();
                moved = r.moved();
                status = "Round " + c.round() + ": " + now.size() + " API, lấy lúc " + themythofcrawl.project.ProjectStore.time(fetchedAt)
                        + (left > 0 ? ", đã loại " + left + " dòng của round khác" : "")
                        + (moved ? ". Danh sách trên server đổi trong lúc đọc, có thể còn thiếu dòng: bấm Lấy lại" : "");
            }
            ActivityLog.add(ActivityLog.Kind.ENGINE, "Server theo dõi: " + status, "");
            fire();
            return null;
        } catch (RuntimeException e) {
            status = "Lỗi: " + e.getMessage();
            error = true;
            fire();
            return status;
        } finally {
            busy = false;
            meanwhile = null;
            reading(null);
            if (!place(c).equals(place())) {
                fire();
            }
        }
    }

    /** Lines of another round that the server sent along, and whether the list moved while it was read. */
    private volatile int left;
    private volatile boolean moved;

    boolean moved() {
        return moved;
    }

    // ------------------------------------------------------------------ V_13.9 status counts, writes, name styles
    private volatile Map<String, Integer> statusCounts = Map.of();
    static final String PREF_NAME_STYLES = "tmoc.server.nameStyles";
    static final String PREF_NAME_STYLE = "tmoc.server.nameStyle";

    Map<String, Integer> statusCounts() {
        return statusCounts;
    }

    /** "Todo 718 · Doing 98 · Reviewed 274" (non-zero first), "" when unknown. */
    String statusLine() {
        Map<String, Integer> m = statusCounts;
        if (m.isEmpty()) {
            return "";
        }
        List<String> on = new java.util.ArrayList<>();
        List<String> zero = new java.util.ArrayList<>();
        m.forEach((k, v) -> (v > 0 ? on : zero).add(k + " " + v));
        return String.join(" · ", on) + (zero.isEmpty() ? "" : " (0: " + String.join(", ", zero.stream()
                .map(z -> z.substring(0, z.lastIndexOf(' '))).toList()) + ")");
    }

    List<themythofcrawl.server.NameStyle> nameStyles() {
        themythofcrawl.app.Prefs p = projectPrefs() != null ? projectPrefs() : prefs();
        return themythofcrawl.server.NameStyle.load(p == null ? null : p.get(PREF_NAME_STYLES));
    }

    void saveNameStyles(List<themythofcrawl.server.NameStyle> all) {
        themythofcrawl.app.Prefs p = projectPrefs() != null ? projectPrefs() : prefs();
        if (p != null) {
            p.set(PREF_NAME_STYLES, themythofcrawl.server.NameStyle.saveCustom(all));
            ui.carry.nameStylesChanged();
        }
    }

    String defaultNameStyle() {
        themythofcrawl.app.Prefs p = projectPrefs() != null ? projectPrefs() : prefs();
        String v = p == null ? null : p.get(PREF_NAME_STYLE);
        return v == null || v.isBlank() ? themythofcrawl.server.NameStyle.JCRAWL : v;
    }

    void setDefaultNameStyle(String id) {
        themythofcrawl.app.Prefs p = projectPrefs() != null ? projectPrefs() : prefs();
        if (p != null) {
            p.set(PREF_NAME_STYLE, id);
            ui.carry.nameStylesChanged();
        }
    }

    /** Start of the reason when the round or the server was changed after the lines were shown. */
    static final String MOVED = "Round đã đổi từ lúc bạn mở danh sách này";

    /** First fetch of a round: show what it holds and ask. Remembered per round. */
    private boolean confirmRound(TrackingConfig c, TrackingClient.Result r) {
        String key = "tmoc.tracking.ok." + c.round();
        if (prefs() != null && "1".equals(prefs().get(key))) {
            return true;
        }
        String sum = TrackingClient.summary(c.round(), r.items(), c.myServerUser());
        Set<String> mine = new LinkedHashSet<>();
        for (ApiGroup g : ui.engine.groups()) {
            mine.add(g.host().toLowerCase(java.util.Locale.ROOT));
        }
        boolean overlap = mine.isEmpty();
        for (ServerItem i : r.items()) {
            overlap |= mine.contains(i.host().toLowerCase(java.util.Locale.ROOT));
        }
        String warn = "";
        if (!overlap) {
            warn += "\n\nCảnh báo: không host nào của round trùng với host JCrawl đã bắt. Có thể là round của dự án khác.";
        }
        if (!Text.blank(c.myServerUser()) && r.items().size() > 20
                && r.items().stream().noneMatch(i -> i.user().equalsIgnoreCase(c.myServerUser()))) {
            warn += "\n\nCảnh báo: round có " + r.items().size() + " API nhưng không có API nào của bạn (" + c.myServerUser() + ").";
        }
        if (r.rejectedOtherRound() > 0) {
            warn += "\n\nĐã loại " + r.rejectedOtherRound() + " dòng ghi round khác.";
        }
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return true;
        }
        boolean[] ok = new boolean[1];
        String text = sum + warn + "\n\nĐây có đúng round bạn đang test không?";
        int kind = warn.isEmpty() ? JOptionPane.QUESTION_MESSAGE : JOptionPane.WARNING_MESSAGE;
        try {
            SwingUtilities.invokeAndWait(() -> ok[0] = Ask.showConfirmDialog(ui.root(), text, "Xác nhận round " + c.round(),
                    JOptionPane.YES_NO_OPTION, kind)
                    == JOptionPane.YES_OPTION);
        } catch (Exception e) {
            return false;
        }
        if (ok[0] && prefs() != null) {
            prefs().set(key, "1");
        }
        return ok[0];
    }

    /**
     * Shows these lines of {@code c}'s round; false when another round was chosen meanwhile. {@code found}: what is new in them.
     * {@code keep}: they are what the server has and are kept as a snapshot. {@code whole}: all of them were just read.
     */
    private boolean apply(TrackingConfig c, List<ServerItem> fresh, List<RoundStore.Change> found, boolean keep, boolean whole) {
        List<RoundStore.Change> log;
        Reconcile.Result r = reconciled(c, fresh);
        synchronized (this) {
            if (!place(c).equals(place())) {
                return false;
            }
            shown++;
            items = List.copyOf(fresh);
            notesKnown |= whole;
            log = found.isEmpty() ? changes : List.copyOf(RoundStore.add(changes, found, c.myServerUser()));
            changes = log;
            guard.server(items);
            result = r;
        }
        Path ws = keep ? workspace() : null;
        if (ws != null) {
            try {
                RoundStore.save(ws, c.round(), RoundStore.toJson(fresh));
                RoundStore.saveChanges(ws, c.round(), log);
            } catch (Exception e) {
                ui.engine.log("Không lưu được bản round: " + e.getMessage(), null);
            }
        }
        RoundGuard.Check ch = guard.check(System.currentTimeMillis(), (cfg.loggerDelaySec() + 15) * 1000L);
        for (RoundGuard.Pending p : ch.arrived()) {
            confirmations.put(p.urlKey(), "đã lên server");
            ui.engine.log("Đã lên server " + p.label(), null);
        }
        for (RoundGuard.Pending p : ch.missing()) {
            confirmations.put(p.urlKey(), "chưa thấy trên server");
            ui.engine.log("Chưa thấy trên server sau " + (cfg.loggerDelaySec() + 15) + " giây: " + p.label()
                    + " (Logger++ có ghi tool Extensions không? Ô Index có đúng round " + cfg.round()
                    + "? Bộ lọc Elastic có loại request này không?)", null);
            SwingUtilities.invokeLater(() -> ui.flash("Chưa thấy trên server: " + p.label() + ". Xem ở trang Server"));
        }
        if (!ch.arrived().isEmpty() && ch.missing().isEmpty()) {
            SwingUtilities.invokeLater(() -> ui.flash("Đã lên server: " + ch.arrived().size() + " request vừa gửi"));
        }
        return true;
    }

    /** V_16.13 (V6): how many changes the user has not looked at. */
    int unseen() {
        return (int) changes.stream().filter(x -> !x.seen()).count();
    }

    /** "Đã xem hết": what is listed now is old news from here on. */
    void markSeen() {
        TrackingConfig c = cfg;
        List<RoundStore.Change> all;
        synchronized (this) {
            all = changes.stream().map(RoundStore.Change::asSeen).toList();
            changes = all;
        }
        Path ws = workspace();
        if (ws != null && c.ready()) {
            timer.execute(() -> {
                try {
                    RoundStore.saveChanges(ws, c.round(), all);
                } catch (java.io.IOException e) {
                    ui.engine.log("Không lưu được danh sách thay đổi: " + e.getMessage(), null);
                }
            });
        }
        fire();
    }

    /** Shows these lines without fetching or saving (previews / tests). */
    void loadItems(List<ServerItem> it) {
        apply(cfg, it, List.of(), false, false);
        fetchedAt = System.currentTimeMillis();
        error = false;
        status = "Round " + cfg.round() + ": " + it.size() + " API (dữ liệu mẫu)";
        fire();
    }

    void reconcile() {
        TrackingConfig c = cfg;
        List<ServerItem> of = items;
        Reconcile.Result r = reconciled(c, of);
        synchronized (this) {
            if (of == items) {
                result = r;
            }
        }
    }

    private Reconcile.Result reconciled(TrackingConfig c, List<ServerItem> of) {
        Engine e = ui.engine;
        return Reconcile.run(c.round(), of, new Reconcile.Side() {
            @Override
            public List<ApiGroup> groups() {
                return e.groups();
            }

            @Override
            public String key(String method, Service s, String path) {
                try {
                    return e.placeKey(method, s, path);
                } catch (RuntimeException ex) {
                    return null;
                }
            }
        });
    }

    // ------------------------------------------------------------------ guard (Engine hook)
    @Override
    public void sent(int gid, String method, Service s, String pathWithQuery, boolean counted) {
        if (!cfg.ready() || !tokens.present()) {
            return;
        }
        guard.sent(method, s, pathWithQuery, counted, System.currentTimeMillis());
        if (counted && guard.known()) {
            scheduleConfirm();
        }
    }

    private synchronized void scheduleConfirm() {
        if (confirm != null && !confirm.isDone()) {
            return;
        }
        long wait = cfg.loggerDelaySec() + 15L;
        confirm = timer.schedule(() -> {
            refresh(false);
            // a second look for what was still in flight
            timer.schedule(() -> {
                if (guard.hasPending()) {
                    refresh(false);
                }
            }, wait, TimeUnit.SECONDS);
        }, wait, TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------------ tree
    private Map<String, List<ProjectData.Row>> serverOnlyForTree() {
        Reconcile.Result r = result;
        if (r == null || r.serverOnly().isEmpty()) {
            return null;
        }
        Map<String, List<ProjectData.Row>> out = new LinkedHashMap<>();
        for (ServerItem i : r.serverOnly()) {
            String branch = i.branch().isEmpty() ? Hierarchy.DEFAULT_PATH : i.branchPath();
            String note = "chỉ có trên server · " + (i.user().isEmpty() ? "?" : i.user()) + " · " + i.statusCode()
                    + (i.vulnerable() ? " · VULNERABLE" : "") + (i.nameEmpty() ? " · chưa đặt tên" : "");
            out.computeIfAbsent(Hierarchy.key(branch), k -> new ArrayList<>())
                    .add(ProjectData.Row.serverOnly(i.id(), i.method(), i.pathWithQuery(), i.host(), branch, note));
        }
        return out;
    }

    /** Runs after everything the tracking thread was given so far. */
    void whenIdle(Runnable r) {
        timer.execute(r);
    }

    void close() {
        timer.shutdownNow();
        try {
            timer.awaitTermination(5, TimeUnit.SECONDS);    // a fetch may still be writing a snapshot
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (current == this) {
            current = null;
            BranchTree.serverOnlySource = null;
        }
    }
}
