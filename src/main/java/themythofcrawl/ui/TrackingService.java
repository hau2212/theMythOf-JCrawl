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
 * snapshots, reconciles with the open workspace, guards the round (X-JCrawl-Skip) and confirms that what JCrawl sent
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
    private volatile String status = "Chưa cấu hình server tracking";
    private volatile boolean error;
    private volatile long fetchedAt;
    private volatile boolean busy;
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
        guard.config(cfg);
        current = this;
        ui.engine.setTrackingGuard(this);
        BranchTree.serverOnlySource = this::serverOnlyForTree;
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

    void setConfig(TrackingConfig c) {
        boolean roundChanged = !c.round().equals(cfg.round());
        cfg = c;
        c.save(prefs(), projectPrefs());
        guard.config(c);
        if (roundChanged) {
            items = List.of();
            result = null;
            changes = List.of();
            loadOffline();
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

    private void loadOffline() {
        if (!cfg.ready()) {
            return;
        }
        Path ws = workspace();
        if (ws == null) {
            return;
        }
        List<Path> snaps = RoundStore.list(ws, cfg.round());
        if (!snaps.isEmpty()) {
            List<ServerItem> it = RoundStore.read(snaps.get(0));
            apply(it, false, snaps.size() > 1 ? RoundStore.read(snaps.get(1)) : null);
            status = "Dữ liệu round " + cfg.round() + " lúc " + snaps.get(0).getFileName().toString().replace(".json", "")
                    + " (bấm Lấy ngay để cập nhật)";
        }
    }

    private Path workspace() {
        try {
            return Path.of(ui.engine.workspaceLocation());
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
        timer.execute(() -> {
            try {
                TrackingClient.Result r = TrackingClient.http(c).fetch(c, tokens.get());
                if (!r.ok()) {
                    status = r.error();
                    error = true;
                    ui.engine.log("Server tracking: " + r.error() + " (token " + TokenStore.mask(tokens.get()) + ")", null);
                    fire();
                    return;
                }
                if (!c.round().equals(cfg.round())) {
                    return;                                         // round changed meanwhile
                }
                if (interactive && !confirmRound(c, r)) {
                    status = "Đã hủy: round " + c.round() + " chưa được xác nhận";
                    error = true;
                    fire();
                    return;
                }
                apply(r.items(), true, items);
                fetchedAt = System.currentTimeMillis();
                // V_13.9: read-only status counts (Todo / Doing / Reviewed...)
                TrackingClient.Status st = TrackingClient.http(c).status(c, tokens.get());
                statusCounts = st.ok() ? st.counts() : Map.of();
                error = false;
                status = "Round " + c.round() + ": " + r.items().size() + " API · lấy lúc " + themythofcrawl.project.ProjectStore.time(fetchedAt)
                        + (r.rejectedOtherRound() > 0 ? " · đã loại " + r.rejectedOtherRound() + " dòng của round khác" : "");
                ActivityLog.add(ActivityLog.Kind.ENGINE, "Server tracking: " + status, "");
                fire();
            } catch (RuntimeException e) {
                status = "Lỗi: " + e.getMessage();
                error = true;
                fire();
            } finally {
                busy = false;
            }
        });
    }

    // ------------------------------------------------------------------ V_13.9 status counts, writes, name styles
    private volatile Map<String, Integer> statusCounts = Map.of();
    static final String PREF_NAME_STYLES = "tmoc.server.nameStyles";
    static final String PREF_NAME_STYLE = "tmoc.server.nameStyle";

    /** One write that can be undone: the values before it. */
    record Undo(ServerItem item, Map<String, String> before) {
    }

    private final java.util.Deque<Undo> undos = new java.util.concurrent.ConcurrentLinkedDeque<>();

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
        return String.join(" · ", on) + (zero.isEmpty() ? "" : "  (0: " + String.join(", ", zero.stream()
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
        }
    }

    /** Last writes, newest first (for "Hoàn tác"). */
    List<Undo> undos() {
        return List.copyOf(undos);
    }

    /**
     * V_13.9: writes name / note / owner of ONE item (the caller asked the user first). Off the EDT: reads the item
     * again, refuses when someone changed one of these fields since it was shown, PATCHes, logs old -> new, keeps the
     * old values for "Hoàn tác". {@code done} gets null on success, else the reason (on the EDT).
     */
    void write(ServerItem shown, Map<String, String> fields, boolean undoing, java.util.function.Consumer<String> done) {
        TrackingConfig c = cfg;
        if (!tokens.present()) {
            SwingUtilities.invokeLater(() -> done.accept("Chưa nhập token"));
            return;
        }
        timer.execute(() -> {
            String err = writeNow(c, shown, fields, undoing);
            SwingUtilities.invokeLater(() -> done.accept(err));
        });
    }

    /** Blocking; on the tracking thread. */
    String writeNow(TrackingConfig c, ServerItem shown, Map<String, String> fields, boolean undoing) {
        try {
            TrackingClient client = TrackingClient.http(c);
            ServerItem now = client.item(c, tokens.get(), shown.id());
            if (now != null) {
                for (String k : fields.keySet()) {
                    if (!field(now, k).equals(field(shown, k))) {
                        return "Item vừa bị đổi trên server (" + k + ": \"" + field(shown, k) + "\" -> \"" + field(now, k)
                                + "\"). Lấy lại round rồi thử lại.";
                    }
                }
            }
            Map<String, String> before = new java.util.LinkedHashMap<>();
            for (String k : fields.keySet()) {
                before.put(k, field(now != null ? now : shown, k));
            }
            TrackingClient.Update u = client.update(c, tokens.get(), shown.id(), fields);
            if (!u.ok()) {
                ui.engine.log("Server tracking: không sửa được " + shown.method() + " " + shown.pathWithQuery() + ": " + u.error(), null);
                return u.error();
            }
            if (!undoing) {
                undos.addFirst(new Undo(u.item() != null ? u.item() : shown, before));
                while (undos.size() > 200) {
                    undos.removeLast();
                }
            }
            StringBuilder sb = new StringBuilder();
            fields.forEach((k, v) -> sb.append(k).append(": \"").append(before.get(k)).append("\" -> \"").append(v).append("\"  "));
            String line = "Server tracking " + (undoing ? "(hoàn tác) " : "") + "round " + c.round() + ": " + shown.method() + " "
                    + shown.pathWithQuery() + " · " + sb.toString().trim();
            ui.engine.log(line, null);
            ActivityLog.add(ActivityLog.Kind.ENGINE, line, "");
            if (u.item() != null) {
                List<ServerItem> next = new java.util.ArrayList<>(items);
                next.replaceAll(x -> x.id().equals(shown.id()) ? u.item() : x);
                apply(next, false, null);
            }
            fire();
            return null;
        } catch (RuntimeException e) {
            return "Lỗi: " + e.getMessage();
        }
    }

    static String field(ServerItem i, String k) {
        return switch (k) {
            case "name" -> i.name();
            case "note" -> i.note();
            case "owner" -> i.owner();
            default -> "";
        };
    }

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
            warn += "\n\nCẢNH BÁO: không host nào của round trùng với host JCrawl đã bắt. Có thể là round của dự án khác.";
        }
        if (!Text.blank(c.myServerUser()) && r.items().size() > 20
                && r.items().stream().noneMatch(i -> i.user().equalsIgnoreCase(c.myServerUser()))) {
            warn += "\n\nCẢNH BÁO: round có " + r.items().size() + " API nhưng không có API nào của bạn (" + c.myServerUser() + ").";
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
            SwingUtilities.invokeAndWait(() -> ok[0] = JOptionPane.showConfirmDialog(ui.root(), text, "Xác nhận round " + c.round(),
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

    private void apply(List<ServerItem> fresh, boolean save, List<ServerItem> previous) {
        if (save) {
            Path ws = workspace();
            if (ws != null) {
                try {
                    RoundStore.save(ws, cfg.round(), RoundStore.toJson(fresh));
                } catch (Exception e) {
                    ui.engine.log("Không lưu được bản round: " + e.getMessage(), null);
                }
            }
        }
        if (previous != null && !previous.isEmpty()) {
            changes = RoundStore.diff(previous, fresh);
        }
        items = List.copyOf(fresh);
        guard.server(items);
        reconcile();
        RoundGuard.Check ch = guard.check(System.currentTimeMillis(), (cfg.loggerDelaySec() + 15) * 1000L);
        for (RoundGuard.Pending p : ch.arrived()) {
            confirmations.put(p.urlKey(), "đã lên server");
            ui.engine.log("Đã lên server " + p.label(), null);
        }
        for (RoundGuard.Pending p : ch.missing()) {
            confirmations.put(p.urlKey(), "chưa thấy trên server");
            ui.engine.log("CHƯA thấy trên server sau " + (cfg.loggerDelaySec() + 15) + " giây: " + p.label()
                    + " (Logger++ có ghi tool Extensions không? Ô Index có đúng round " + cfg.round()
                    + "? Bộ lọc Elastic có loại request này không?)", null);
            SwingUtilities.invokeLater(() -> ui.flash("Chưa thấy trên server: " + p.label() + " - xem tab Server"));
        }
        if (!ch.arrived().isEmpty() && ch.missing().isEmpty()) {
            SwingUtilities.invokeLater(() -> ui.flash("Đã lên server: " + ch.arrived().size() + " request vừa gửi"));
        }
    }

    /** Shows these lines without fetching or saving (previews / tests). */
    void loadItems(List<ServerItem> it) {
        apply(it, false, null);
        fetchedAt = System.currentTimeMillis();
        error = false;
        status = "Round " + cfg.round() + ": " + it.size() + " API (dữ liệu mẫu)";
        fire();
    }

    void reconcile() {
        Engine e = ui.engine;
        result = Reconcile.run(cfg.round(), items, new Reconcile.Side() {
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
    public boolean skipUpload(String method, Service s, String pathWithQuery, boolean test) {
        return guard.skip(method, s, pathWithQuery, test);
    }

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

    @Override
    public void seen(String method, Service s, String pathWithQuery) {
        guard.seen(method, s, pathWithQuery);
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
