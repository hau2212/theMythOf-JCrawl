package themythofcrawl.ui;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Logbook;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.export.Reports;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ProjectData;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.web.WebModel;
import themythofcrawl.web.WebNames;
import themythofcrawl.web.WebServer;

import javax.swing.SwingUtilities;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * V_15.11 WCrawl web UI (beta): what the browser page reads from and does to the running extension.
 * <p>
 * Every call is moved onto the EDT (the same thread the Swing UI uses, so the data is never read half-changed) and the
 * web thread waits at most {@link #WAIT_MS}. Actions reuse the exact paths of the Swing buttons:
 * {@link Engine#releaseHeld} for held requests (original bytes, unchanged), {@link AutoPushService#approve} /
 * {@code reject} for the Chờ đẩy list, and {@code captureEnabled} for Ghi API. Secrets (tracking token, Elastic
 * password, role header values, Authorization / Cookie values) never leave this class.
 */
final class WebBridge implements WebModel {
    static final long WAIT_MS = 3000;
    static final int MAX_ROWS = 3000;
    private static final int MAX_TEXT = 12_000;

    private final MainPanel ui;
    /** V_16.19: the files that are open as a table in the browser. */
    final WebSheets sheets;
    private WebServer server;
    private AccessMatrix matrixCache;
    private long matrixAt;
    private int matrixSize = -1;

    WebBridge(MainPanel ui) {
        this.ui = ui;
        sheets = new WebSheets(ui);
    }

    // ------------------------------------------------------------------------------------------------ lifecycle
    /** "Mở bản web (beta)": start the server if needed (off the EDT), then open the browser. */
    void open() {
        open("");
    }

    /** V_16.19: the table of one file, {@code design} as in the project. */
    void openSheet(String design) {
        open(design.isEmpty() ? "" : "&bang=" + design);
    }

    /** V_16.19 (W4): one picture of a question, to be made ready for the client. */
    void openPicture(String design, String question, String picture) {
        open("&bang=" + design + "&anh=" + java.net.URLEncoder.encode(question + "/" + picture, java.nio.charset.StandardCharsets.UTF_8));
    }

    /** @param where what follows the key in the address, "" = the first page */
    private void open(String where) {
        Thread t = new Thread(() -> {
            String url;
            try {
                url = ensureStarted() + where;
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> ui.flash("Không mở được bản web: " + e.getMessage()));
                return;
            }
            boolean opened = false;
            try {
                if (java.awt.Desktop.isDesktopSupported()
                        && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                    java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
                    opened = true;
                }
            } catch (Exception ignored) {
                // fall back to the clipboard
            }
            final boolean ok = opened;
            SwingUtilities.invokeLater(() -> {
                if (!ok) {
                    try {
                        java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                                .setContents(new java.awt.datatransfer.StringSelection(url), null);
                    } catch (RuntimeException ignored) {
                        // headless
                    }
                }
                ui.engine.log("Bản web WCrawl (beta) chạy tại 127.0.0.1:" + port() + (ok ? "" : " (đã chép link, dán vào trình duyệt)"), null);
                ui.flash(ok ? "Đã mở bản web (beta) trong trình duyệt" : "Đã chép link bản web, dán vào trình duyệt");
            });
        }, "JCrawl-web-open");
        t.setDaemon(true);
        t.start();
    }

    synchronized String ensureStarted() throws java.io.IOException {
        if (server == null) {
            server = new WebServer(this);
        }
        server.start();
        return server.url();
    }

    synchronized int port() {
        return server == null ? 0 : server.port();
    }

    synchronized void stop() {
        if (server != null) {
            server.stop();
            server = null;
        }
    }

    // ------------------------------------------------------------------------------------------------ WebModel
    @Override
    public int most(String what) {
        return WebSheets.most(what);
    }

    @Override
    public Object read(String what, Map<String, String> q) throws Exception {
        if (what.startsWith(WebSheets.NAME)) {
            return sheets.read(what, q);                    // most of it is done here, not on the EDT
        }
        return onEdt(() -> switch (what) {
            case "summary" -> summary();
            case "apis" -> apis();
            case "api" -> api(intOf(q.get("id")));
            case "branches" -> branches();
            case "matrix" -> matrix();
            case "bugs" -> bugs();
            case "roles" -> roles();
            case "inbox" -> inbox();
            case "excel" -> excel();
            case "server" -> server();
            case "log" -> log();
            case "settings" -> settings();
            default -> null;
        });
    }

    @Override
    public Map<String, Object> act(String what, Map<String, Object> body) throws Exception {
        if (what.startsWith(WebSheets.NAME)) {
            return sheets.act(what, body);
        }
        return onEdt(() -> switch (what) {
            case "capture" -> capture(Json.bool(body, "on", false));
            case "held" -> held(Json.num(body, "id", -1), Json.str(body, "do", ""));
            case "push" -> push(Json.list(body, "ids"), Json.bool(body, "yes", false), Json.bool(body, "remember", false));
            default -> null;
        });
    }

    static <T> T onEdt(Callable<T> c) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return c.call();
        }
        FutureTask<T> f = new FutureTask<>(c);
        SwingUtilities.invokeLater(f);
        try {
            return f.get(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            f.cancel(false);
            throw e;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw cause instanceof Exception x ? x : e;
        }
    }

    // ------------------------------------------------------------------------------------------------ reads
    private Map<String, Object> summary() {
        Engine e = ui.engine;
        Config c = e.config();
        List<ApiGroup> gs = e.groups();
        AccessMatrix m = matrixOf(gs);
        int risk = 0;
        int bad = 0;
        for (AccessMatrix.Finding f : m.findings()) {
            if (f.verdict() == AccessMatrix.Verdict.VIOLATION) {
                bad++;
            } else {
                risk++;
            }
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("version", Diagnostics.VERSION);
        o.put("capture", c.captureEnabled);
        o.put("branch", e.activeBranch().name());
        String acc = e.crawlRoleOverride();
        o.put("account", Text.blank(acc) ? "tự nhận" : acc);
        o.put("held", e.proxyQueue().pendingCount());
        o.put("heldWait", c.heldWaitMinutes);
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("apis", gs.size());
        n.put("branches", e.branches().size());
        n.put("risk", risk);
        n.put("bad", bad);
        n.put("bugs", openBugs());
        n.put("roles", e.roles().count());
        n.put("inbox", inboxTotal());
        n.put("newApis", (int) e.pendingGroups().stream().filter(g -> !g.dupPending()).count());
        n.put("tested", (int) gs.stream().filter(g -> g.results().stream().anyMatch(r -> !r.original() && r.status() != null)).count());
        o.put("counts", n);
        Map<String, Object> ex = new LinkedHashMap<>();
        int[] met = ui.project.met();
        ex.put("loaded", met[1] > 0);
        ex.put("rows", met[1]);
        ex.put("covered", met[0]);
        o.put("excel", ex);
        Map<String, Object> sv = new LinkedHashMap<>();
        sv.put("ready", ui.tracking.ready());
        sv.put("line", ui.tracking.statusLine());
        Reconcile.Result r = ui.tracking.result();
        sv.put("synced", r == null ? 0 : r.count(Reconcile.State.SYNCED));
        sv.put("mismatch", r == null ? 0 : r.count(Reconcile.State.MISMATCH));
        sv.put("missing", r == null ? 0 : r.count(Reconcile.State.MISSING));
        sv.put("items", ui.tracking.items().size());
        o.put("server", sv);
        o.put("autoPush", ui.autoPush.statusLine());
        o.put("pushWaiting", ui.autoPush.pending().size());
        return o;
    }

    private List<Object> apis() {
        List<ApiGroup> gs = ui.engine.groups();
        AccessMatrix m = matrixOf(gs);
        Map<Integer, AccessMatrix.Row> byGid = new LinkedHashMap<>();
        for (AccessMatrix.Row r : m.rows()) {
            byGid.put(r.group().gid(), r);
        }
        List<Object> out = new ArrayList<>();
        for (ApiGroup g : gs) {
            if (out.size() >= MAX_ROWS) {
                break;
            }
            Map<String, Object> a = apiRow(g);
            AccessMatrix.Row row = byGid.get(g.gid());
            List<Object> cells = new ArrayList<>();
            boolean risk = false;
            for (String role : m.roles()) {
                AccessMatrix.Cell c = row == null ? null : row.cells().get(role);
                cells.add(cell(role, c));
                risk |= c != null && c.verdict().finding;
            }
            a.put("cells", cells);
            a.put("risk", risk);
            out.add(a);
        }
        return out;
    }

    private Map<String, Object> apiRow(ApiGroup g) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("id", g.gid());
        a.put("stt", ui.engine.numbers().of(g));
        a.put("method", g.method());
        a.put("path", ActivityLog.redact(g.path()));
        a.put("host", g.host());
        a.put("branch", g.branch());
        a.put("status", g.origStatus());
        a.put("isNew", g.pending() && !g.dupPending());
        a.put("dup", g.dupPending());
        a.put("excel", g.target() == null ? "" : "Dòng " + g.target().line());
        Reconcile.GroupState st = TrackingService.stateOf(g.gid());
        a.put("server", WebNames.server(st == null ? null : st.state().name()).toMap());
        a.put("bugs", g.openBugCount());
        a.put("created", g.created());
        return a;
    }

    private static Map<String, Object> cell(String role, AccessMatrix.Cell c) {
        Map<String, Object> m = WebNames.verdict(c == null ? null : c.verdict()).toMap();
        m.put("role", role);
        m.put("status", c == null ? null : c.status());
        m.put("hint", c == null ? "" : c.verdict().explain);
        return m;
    }

    private Map<String, Object> api(int gid) {
        ApiGroup g = ui.engine.group(gid);
        if (g == null) {
            return null;
        }
        Map<String, Object> a = apiRow(g);
        a.put("url", ActivityLog.redact(g.url()));
        a.put("source", g.source());
        AccessMatrix m = AccessMatrix.build(ui.engine, List.of(g));
        AccessMatrix.Row row = m.rows().isEmpty() ? null : m.rows().get(0);
        List<Object> tests = new ArrayList<>();
        for (RoleResult r : g.results()) {
            AccessMatrix.Cell c = row == null ? null : row.cells().get(r.roleName());
            Map<String, Object> t = cell(r.original() ? Role.ORIGINAL_LABEL : r.roleName(), c);
            t.put("status", r.status());
            t.put("state", r.state());
            t.put("crawl", r.original());
            tests.add(t);
        }
        a.put("tests", tests);
        a.put("request", g.bare() ? Engine.NO_REQUEST : text(Blob.bytesOf(g.origRequest())));
        a.put("response", text(Blob.bytesOf(g.origResponse())));
        List<Object> bugs = new ArrayList<>();
        for (BugMark b : g.bugs()) {
            bugs.add(bug(g, b));
        }
        a.put("bugList", bugs);
        List<Object> log = new ArrayList<>();
        for (Logbook.Line l : ui.engine.logbook().of(gid)) {
            log.add(Map.of("time", Text.nz(l.time()), "text", ActivityLog.redact(l.text())));
        }
        a.put("log", log);
        return a;
    }

    /** Raw HTTP as text, secrets masked, cut to {@link #MAX_TEXT}. */
    static String text(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return "";
        }
        String s = new String(raw, 0, Math.min(raw.length, MAX_TEXT), StandardCharsets.UTF_8);
        s = ActivityLog.redact(s);
        return raw.length > MAX_TEXT ? s + "\n\n[... cắt bớt, xem đủ trong Burp]" : s;
    }

    private Map<String, Object> branches() {
        Map<String, Object> o = new LinkedHashMap<>();
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (ApiGroup g : ui.engine.groups()) {
            int[] c = counts.computeIfAbsent(Text.nz(g.branch()), k -> new int[3]);
            c[0]++;
            if (g.openBugCount() > 0) {
                c[1]++;
            }
            if (g.pending()) {
                c[2]++;
            }
        }
        List<Object> list = new ArrayList<>();
        String active = ui.engine.activeBranch().name();
        for (themythofcrawl.model.Branch b : ui.engine.branches()) {
            int[] c = counts.getOrDefault(b.name(), new int[3]);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", b.id());
            m.put("name", b.name());
            m.put("created", b.created());
            m.put("apis", c[0]);
            m.put("bugs", c[1]);
            m.put("waiting", c[2]);
            m.put("active", b.name().equals(active));
            list.add(m);
        }
        o.put("active", active);
        o.put("list", list);
        return o;
    }

    private Map<String, Object> matrix() {
        AccessMatrix m = matrixOf(ui.engine.groups());
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("roles", m.roles());
        o.put("crawled", new ArrayList<>(m.crawledRoles()));
        List<Object> rows = new ArrayList<>();
        for (AccessMatrix.Row r : m.rows()) {
            if (rows.size() >= MAX_ROWS) {
                break;
            }
            ApiGroup g = r.group();
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", g.gid());
            a.put("method", g.method());
            a.put("path", ActivityLog.redact(Text.stripQuery(g.path())));
            a.put("branch", g.branch());
            List<Object> cells = new ArrayList<>();
            for (String role : m.roles()) {
                cells.add(cell(role, r.cells().get(role)));
            }
            a.put("cells", cells);
            a.put("risk", r.hasFinding());
            rows.add(a);
        }
        o.put("rows", rows);
        List<Object> fs = new ArrayList<>();
        for (AccessMatrix.Finding f : m.findings()) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", f.gid());
            a.put("case", f.testCaseId());
            a.put("method", f.method());
            a.put("path", ActivityLog.redact(Text.stripQuery(f.path())));
            a.put("branch", f.branch());
            a.put("role", f.role());
            a.put("status", f.status());
            a.put("similar", Math.round(f.similarity() * 100));
            a.put("verdict", WebNames.verdict(f.verdict()).toMap());
            a.put("evidence", f.evidence());
            fs.add(a);
        }
        o.put("findings", fs);
        return o;
    }

    private Map<String, Object> bugs() {
        Map<String, Object> o = new LinkedHashMap<>();
        List<Object> list = new ArrayList<>();
        int open = 0;
        for (Engine.BugRow r : ui.engine.bugRows()) {
            list.add(bug(r.group(), r.bug()));
            if (r.bug().status().open()) {
                open++;
            }
        }
        o.put("open", open);
        o.put("list", list);
        return o;
    }

    private static Map<String, Object> bug(ApiGroup g, BugMark b) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("bugId", b.id());
        a.put("id", g.gid());
        a.put("method", g.method());
        a.put("path", ActivityLog.redact(Text.stripQuery(g.path())));
        a.put("branch", g.branch());
        a.put("type", b.type().label);
        a.put("code", b.type().code);
        a.put("severity", b.severity().label);
        a.put("sevKey", b.severity().name().toLowerCase(java.util.Locale.ROOT));
        a.put("status", b.status().label);
        a.put("open", b.status().open());
        a.put("role", Text.nz(b.role()));
        a.put("note", ActivityLog.redact(Text.nz(b.note())));
        a.put("by", Text.nz(b.by()));
        a.put("at", b.atMs());
        return a;
    }

    private Map<String, Object> roles() {
        Map<String, Object> o = new LinkedHashMap<>();
        List<Object> list = new ArrayList<>();
        int i = 0;
        for (Role r : ui.engine.roles().all()) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("index", i++);
            a.put("name", r.name());
            a.put("enabled", r.enabled());
            a.put("tier", r.tier().label);
            a.put("badge", r.tier().badge);
            List<Object> headers = new ArrayList<>();
            for (HeaderRule h : r.rules()) {
                // only the header NAME and how it is applied: never the token / cookie value
                headers.add(Map.of("name", Text.nz(h.name()), "mode", String.valueOf(h.mode())));
            }
            a.put("headers", headers);
            a.put("noAuth", r.strippedAuth());
            list.add(a);
        }
        o.put("list", list);
        String acc = ui.engine.crawlRoleOverride();
        o.put("account", Text.blank(acc) ? "" : acc);
        return o;
    }

    private Map<String, Object> inbox() {
        Engine e = ui.engine;
        Map<String, Object> o = new LinkedHashMap<>();
        List<Object> held = new ArrayList<>();
        for (ProxyInterceptQueue.PendingRequest pr : e.proxyQueue().pending()) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", pr.id());
            a.put("method", pr.method());
            a.put("path", ActivityLog.redact(pr.path()));
            a.put("host", pr.service() == null ? "" : pr.service().host());
            a.put("branch", Text.nz(pr.branchName()));
            a.put("reason", Text.nz(pr.reason()));
            a.put("time", Text.nz(pr.timeHms()));
            a.put("timedOut", pr.timedOut());
            a.put("request", text(pr.originalRequest()));
            held.add(a);
        }
        o.put("held", held);
        List<Object> push = new ArrayList<>();
        for (AutoPushService.Pending p : ui.autoPush.pending()) {
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", p.id());
            a.put("method", p.method());
            a.put("path", ActivityLog.redact(p.path()));
            a.put("status", p.status());
            a.put("reason", Text.nz(p.reason()));
            a.put("at", p.atMs());
            push.add(a);
        }
        o.put("push", push);
        List<Object> waiting = new ArrayList<>();
        for (ApiGroup g : e.pendingGroups()) {
            Map<String, Object> a = apiRow(g);
            waiting.add(a);
        }
        o.put("waiting", waiting);
        Map<String, Object> n = new LinkedHashMap<>();
        Reconcile.Result r = ui.tracking.result();
        n.put("missing", r == null ? 0 : r.count(Reconcile.State.MISSING));
        n.put("unnamed", ServerFacts.unnamed(r));
        n.put("bugs", openBugs());
        o.put("counts", n);
        o.put("heldWait", e.config().heldWaitMinutes);
        return o;
    }

    private Map<String, Object> excel() {
        CoverageStats all = ui.project.coverage();      // V_16.17: the same rows and numbers as the page Danh sách API
        ProjectData d = all == null ? null : ui.project.sync().data();
        TargetList t = d == null ? ui.engine.targets() : d.list();
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("loaded", t != null && t.size() > 0);
        o.put("source", t == null ? "" : Text.nz(t.source()));
        o.put("sheet", t == null ? "" : Text.nz(t.sheet()));
        List<Object> rows = new ArrayList<>();
        int covered = 0;
        if (all != null) {
            for (ProjectData.Row r : d.listRows()) {
                TargetEntry te = d.entry(r);
                Map<String, Object> a = new LinkedHashMap<>();
                a.put("row", te == null ? 0 : te.line());
                a.put("stt", r.stt);
                a.put("method", te == null ? r.method : te.methodLabel());
                a.put("path", ActivityLog.redact(Text.nz(r.path)));
                a.put("position", te == null ? "" : Text.nz(te.position()));
                a.put("apis", new ArrayList<Object>(r.cell(ui.project.myColumn()).gids));
                a.put("branches", String.join(", ", r.places));
                a.put("found", !CoverageStats.never(r));
                rows.add(a);
            }
            covered = all.met();
        } else if (t != null) {
            for (Map.Entry<TargetEntry, List<ApiGroup>> en : Reports.coverage(t, ui.engine.groups()).entrySet()) {
                TargetEntry te = en.getKey();
                List<ApiGroup> found = en.getValue();
                Map<String, Object> a = new LinkedHashMap<>();
                a.put("row", te.line());
                a.put("stt", te.sttText());
                a.put("method", te.methodLabel());
                a.put("path", ActivityLog.redact(Text.nz(te.path())));
                a.put("position", Text.nz(te.position()));
                List<Object> ids = new ArrayList<>();
                List<String> branches = new ArrayList<>();
                for (ApiGroup g : found) {
                    ids.add(g.gid());
                    if (!branches.contains(g.branch())) {
                        branches.add(g.branch());
                    }
                }
                a.put("apis", ids);
                a.put("branches", String.join(", ", branches));
                a.put("found", !found.isEmpty());
                if (!found.isEmpty()) {
                    covered++;
                }
                rows.add(a);
            }
        }
        o.put("rows", rows);
        o.put("covered", covered);
        int extra = 0;
        for (ApiGroup g : ui.engine.groups()) {
            if (g.target() == null) {
                extra++;
            }
        }
        o.put("notInExcel", all != null ? all.outside() : extra);
        return o;
    }

    private Map<String, Object> server() {
        TrackingService tr = ui.tracking;
        TrackingConfig cfg = tr.config();
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("ready", tr.ready());
        o.put("round", cfg == null ? "" : Text.nz(cfg.round()));
        // address only, never the token / header value
        o.put("address", cfg == null ? "" : Text.nz(cfg.baseUrl()));
        o.put("status", Text.nz(tr.status()));
        o.put("line", tr.statusLine());
        o.put("fetchedAt", tr.fetchedAt());
        Reconcile.Result r = tr.result();
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("synced", r == null ? 0 : r.count(Reconcile.State.SYNCED));
        n.put("mismatch", r == null ? 0 : r.count(Reconcile.State.MISMATCH));
        n.put("missing", r == null ? 0 : r.count(Reconcile.State.MISSING));
        n.put("serverOnly", r == null ? 0 : r.serverOnly().size());
        o.put("counts", n);
        o.put("statusCounts", new LinkedHashMap<>(tr.statusCounts()));
        List<Object> items = new ArrayList<>();
        for (ServerItem it : tr.items()) {
            if (items.size() >= MAX_ROWS) {
                break;
            }
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("id", Text.nz(it.id()));
            a.put("method", Text.nz(it.method()));
            a.put("path", ActivityLog.redact(Text.nz(it.path())));
            a.put("host", Text.nz(it.host()));
            a.put("name", Text.nz(it.name()));
            a.put("status", Text.nz(it.status()));
            a.put("code", it.statusCode());
            a.put("user", Text.nz(it.user()));
            a.put("owner", Text.nz(it.owner()));
            a.put("vuln", it.vulnerable());
            a.put("es", it.esCount());
            a.put("time", Text.nz(it.time()));
            Reconcile.Link link = r == null ? null : r.linkOf(it);
            a.put("api", link == null ? null : link.gid());
            items.add(a);
        }
        o.put("items", items);
        List<Object> missing = new ArrayList<>();
        if (r != null) {
            for (ApiGroup g : ui.engine.groups()) {
                Reconcile.GroupState gs = r.of(g.gid());
                if (gs != null && gs.state() != Reconcile.State.SYNCED) {
                    Map<String, Object> a = apiRow(g);
                    a.put("note", Text.nz(gs.note()));
                    missing.add(a);
                }
            }
        }
        o.put("todo", missing);
        o.put("autoPush", ui.autoPush.statusLine());
        return o;
    }

    private List<Object> log() {
        List<Logbook.Line> lines = ui.engine.logbook().system();
        List<Object> out = new ArrayList<>();
        for (int i = lines.size() - 1; i >= 0 && out.size() < 500; i--) {
            Logbook.Line l = lines.get(i);
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("time", Text.nz(l.time()));
            a.put("text", ActivityLog.redact(l.text()));
            a.put("api", l.gid());
            out.add(a);
        }
        return out;
    }

    private Map<String, Object> settings() {
        Config c = ui.engine.config();
        List<Object> groups = new ArrayList<>();
        groups.add(section("Ghi API", List.of(
                item("Ghi API", c.captureEnabled),
                item("Chỉ ghi trong Scope của Burp", c.inScopeOnly),
                item("Bỏ file tĩnh (ảnh, css, js...)", c.ignoreStatic),
                item("Bỏ OPTIONS / HEAD", c.ignoreOptionsHead),
                item("Gộp API trùng", c.dedup),
                item("Hỏi trước khi xếp API mới vào nhánh", c.confirmNewApis))));
        groups.add(section("Chặn", List.of(
                item("Thời gian chờ quyết định (phút)", c.heldWaitMinutes),
                item("Chỉ chặn trong Scope của Burp", c.gateBurpScope),
                item("Chỉ chặn API có trong Excel", c.gateExcelOnly))));
        groups.add(section("Test quyền", List.of(
                item("Gửi riêng, ngoài Burp (Logger++ không thấy)", c.quietSend))));
        TrackingConfig t = ui.tracking.config();
        groups.add(section("Server", List.of(
                item("Địa chỉ", t == null ? "" : Text.nz(t.baseUrl())),
                item("Round", t == null ? "" : Text.nz(t.round())),
                item("Tự đọc lại (phút)", t == null ? 0 : t.refreshMinutes()),
                item("Token", ui.tracking.ready() ? "đã lưu trong Burp (không hiện ở web)" : "chưa có"),
                item("Tự đẩy", ui.autoPush.statusLine()))));
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("groups", groups);
        o.put("note", "Bản web beta chỉ xem cài đặt. Đổi cài đặt trong Burp (WCrawl > Cài đặt).");
        return o;
    }

    private static Map<String, Object> section(String title, List<Object> items) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", title);
        m.put("items", items);
        return m;
    }

    private static Map<String, Object> item(String label, Object value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("value", value);
        return m;
    }

    // ------------------------------------------------------------------------------------------------ actions
    private Map<String, Object> capture(boolean on) {
        ui.update(x -> x.captureEnabled = on);
        ui.syncHeader();
        ui.engine.log("Bản web: " + (on ? "bật" : "tắt") + " Ghi API", null);
        return result(true, on ? "Đã bật Ghi API" : "Đã tắt Ghi API");
    }

    private Map<String, Object> held(long id, String what) {
        ProxyInterceptQueue.ResolutionKind kind = WebNames.HELD_ACTIONS.get(what);
        if (kind == null) {
            return result(false, "Không rõ thao tác");
        }
        ProxyInterceptQueue.PendingRequest pr = ui.engine.proxyQueue().find(id);
        if (pr == null) {
            return result(false, "Request #" + id + " không còn trong hàng chờ");
        }
        // the original bytes, unchanged: the web page never edits a held request
        Engine.HeldRelease r = ui.engine.releaseHeld(pr, kind, pr.originalRequest(), false);
        ui.syncHeader();
        ui.engine.log("Bản web: " + WebNames.held(kind) + " request chờ duyệt " + id + " " + pr.method() + " " + Text.shortPath(pr.path(), 60), null);
        return result(r == Engine.HeldRelease.RELEASED || r == Engine.HeldRelease.SENT_LATE || r == Engine.HeldRelease.KEPT_ON_TREE,
                r == Engine.HeldRelease.RELEASED ? WebNames.held(kind) + ": #" + id : Engine.releaseNote(r, kind, pr));
    }

    private Map<String, Object> push(List<Object> ids, boolean yes, boolean remember) {
        List<Long> want = new ArrayList<>();
        for (Object o : ids) {
            if (o instanceof Number n) {
                want.add(n.longValue());
            }
        }
        List<AutoPushService.Pending> pick = new ArrayList<>();
        for (AutoPushService.Pending p : ui.autoPush.pending()) {
            if (want.contains(p.id())) {
                pick.add(p);
            }
        }
        if (pick.isEmpty()) {
            return result(false, "Không còn mục nào trong Chờ đẩy");
        }
        if (yes) {
            ui.autoPush.approve(pick, remember);
        } else {
            ui.autoPush.reject(pick, remember);
        }
        return result(true, (yes ? "Đang đẩy " : "Đã bỏ qua ") + pick.size() + " mục");
    }

    private static Map<String, Object> result(boolean ok, String note) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", ok);
        m.put("note", note);
        return m;
    }

    // ------------------------------------------------------------------------------------------------ helpers
    private AccessMatrix matrixOf(Collection<ApiGroup> gs) {
        long now = System.currentTimeMillis();
        if (matrixCache == null || now - matrixAt > 1500 || matrixSize != gs.size()) {
            matrixCache = AccessMatrix.build(ui.engine, gs);
            matrixAt = now;
            matrixSize = gs.size();
        }
        return matrixCache;
    }

    private int openBugs() {
        int n = 0;
        for (Engine.BugRow r : ui.engine.bugRows()) {
            if (r.bug().status().open()) {
                n++;
            }
        }
        return n;
    }

    private int inboxTotal() {
        Engine e = ui.engine;
        Reconcile.Result r = ui.tracking.result();
        return e.proxyQueue().pendingCount() + e.pendingGroups().size() + ui.autoPush.pending().size()
                + (r == null ? 0 : r.count(Reconcile.State.MISSING)) + openBugs();
    }

    private static int intOf(String s) {
        try {
            return Integer.parseInt(Text.nz(s).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
