package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Logbook;
import themythofcrawl.core.AccessLook;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Config;
import themythofcrawl.core.ExpectedAccess;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.LoginLook;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.export.Reports;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Branch;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ProjectData;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 (S18): what the pages in the browser show, in the words and with the numbers of the pages in Burp. What is known is taken on the EDT;
 * what takes a while (the matrix reads bodies, the round is matched line by line) is worked out in the thread of the browser.
 */
final class WebReads {
    /** More lines than any page can use; the numbers above the tables count all. */
    static final int MAX_ROWS = 20_000;
    private static final int MAX_TEXT = 12_000;
    /** The browser asks every two seconds: two tabs share one answer. */
    private static final long FRESH_NS = TimeUnit.MILLISECONDS.toNanos(1_200);

    private final MainPanel ui;
    private final AccessMatrix.Memory memory = new AccessMatrix.Memory();
    private AccessMatrix matrix;
    private long matrixAt;
    private int matrixOf = -1;
    private ServerFacts facts;
    private long factsAt;
    /** What was known of the round then: read or written since = it is worked out again. */
    private Object factsOf;
    /** Paths with what is secret in them hidden: the same few thousand again and again. */
    private final Map<String, String> clean = new LinkedHashMap<>(256, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 2 * MAX_ROWS;
        }
    };

    /** W2 "So hai vai trò". */
    final WebCompare compare;
    /** W3 "Đặt tên trên server". */
    final WebNameDesk names;

    WebReads(MainPanel ui) {
        this.ui = ui;
        compare = new WebCompare(ui, this);
        names = new WebNameDesk(ui, this);
    }

    /** Null = there is no such page. */
    Object read(String what, Map<String, String> q) throws Exception {
        return switch (what) {
            case "summary" -> {
                AccessMatrix m = matrix();
                yield WebBridge.onEdt(() -> summary(m));
            }
            case "apis" -> apis();
            case "api" -> api(intOf(q.get("id")));
            case "matrix" -> matrixPage();
            case "compare" -> compare.read(q);
            case "names" -> names.read();
            case "server" -> server();
            case "branches" -> WebBridge.onEdt(this::branches);
            case "bugs" -> WebBridge.onEdt(this::bugs);
            case "roles" -> WebBridge.onEdt(this::roles);
            case "inbox" -> WebBridge.onEdt(this::inbox);
            case "excel" -> WebBridge.onEdt(this::excel);
            case "log" -> WebBridge.onEdt(this::log);
            case "settings" -> WebBridge.onEdt(this::settings);
            default -> null;
        };
    }

    // ------------------------------------------------------------------ helpers
    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    static int intOf(String s) {
        try {
            return Integer.parseInt(Text.nz(s).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** The colour of the extension by the name the page knows it by. EDT. */
    static String tone(Function<Theme, Theme.Token> of) {
        Theme t = Theme.current();
        Theme.Token k = of == null ? t.neutral : of.apply(t);
        return k == t.danger ? "ri" : k == t.success ? "ok" : k == t.warning ? "wa" : k == t.info || k == t.accent ? "in" : k == t.dup ? "du" : k == t.teal ? "te"
                : k == t.orange || k == t.critical ? "or" : "no";
    }

    static Map<String, Object> badge(String label, String tone) {
        return map("label", label, "tone", tone);
    }

    synchronized String clean(String path) {
        return clean.computeIfAbsent(Text.nz(path), ActivityLog::redact);
    }

    /** Raw HTTP as text, secrets masked, cut to {@link #MAX_TEXT}. */
    static String text(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return "";
        }
        String s = ActivityLog.redact(new String(raw, 0, Math.min(raw.length, MAX_TEXT), java.nio.charset.StandardCharsets.UTF_8));
        return raw.length > MAX_TEXT ? s + "\n\n[... cắt bớt, xem đủ trong Burp]" : s;
    }

    /** Of all APIs, at most a moment old. Not on the EDT: the answers are read here. */
    synchronized AccessMatrix matrix() throws Exception {
        List<ApiGroup> gs = WebBridge.onEdt(() -> ui.engine.groups());
        long now = System.nanoTime();
        if (matrix == null || now - matrixAt > FRESH_NS || matrixOf != gs.size()) {
            matrix = AccessMatrix.look(ui.engine, gs, memory);
            matrixAt = System.nanoTime();
            matrixOf = gs.size();
        }
        return matrix;
    }

    AccessMatrix matrixOf(Collection<ApiGroup> gs) {
        return AccessMatrix.look(ui.engine, gs, memory);
    }

    /** What the round and the extension say of each other, at most a moment old. */
    synchronized ServerFacts facts() throws Exception {
        Object[] now = WebBridge.onEdt(() -> new Object[] {ui.tracking.place(), ui.tracking.result()});
        if (facts == null || !facts.place.equals(now[0]) || factsOf != now[1] || System.nanoTime() - factsAt > FRESH_NS) {
            facts = ServerFacts.of(WebBridge.onEdt(() -> ServerFacts.from(ui)));
            factsOf = now[1];
            factsAt = System.nanoTime();
        }
        return facts;
    }

    /** After something was written or changed: the next look is a new one. */
    synchronized void stale() {
        matrix = null;
        facts = null;
    }

    // ------------------------------------------------------------------ pages
    private Map<String, Object> summary(AccessMatrix m) {
        Engine e = ui.engine;
        Config c = e.config();
        List<ApiGroup> gs = e.groups();
        String acc = e.crawlRoleOverride();
        int bad = (int) m.findings().stream().filter(f -> f.verdict() == AccessMatrix.Verdict.VIOLATION).count();
        String gate = e.proxyGateHeaderLabel();
        int[] met = ui.project.met();
        Reconcile.Result r = ui.tracking.ready() ? ui.tracking.result() : null;
        Map<String, Object> server = map("ready", ui.tracking.ready(), "known", r != null, "fetched", ui.tracking.fetchedAt() <= 0 ? "" : CompareLine.when(ui.tracking.fetchedAt()),
                "round", ui.tracking.ready() ? Text.nz(ui.tracking.config().round()) : "");
        if (r != null) {                                    // V_16.21: no numbers of a round that nobody asks for any more
            server.put("synced", r.count(Reconcile.State.SYNCED));
            server.put("mismatch", r.count(Reconcile.State.MISMATCH));
            server.put("missing", r.count(Reconcile.State.MISSING));
        }
        return map("version", Diagnostics.VERSION, "capture", c.captureEnabled, "branch", e.activeBranch().name(), "account", Text.blank(acc) ? "Tự nhận" : acc,
                "held", e.proxyQueue().pendingCount(), "heldWait", c.heldWaitMinutes,
                "gate", map("on", e.gate().on(), "says", gate.substring(gate.indexOf(':') + 1).trim(), "tip", e.proxyGate().sentence()),
                "counts", map("apis", gs.size(), "branches", e.branches().size(), "look", m.findings().size() - bad, "bad", bad, "bugs", openBugs(), "roles", e.roles().count(),
                        "inbox", ui.inbox.total(), "unnamed", ServerFacts.unnamed(r), "tested", (int) gs.stream().filter(g -> !ApiLook.UNSENT.is(g)).count()),
                "total", AccessLook.total(m),
                "excel", map("loaded", met[1] > 0, "rows", met[1], "covered", met[0]),
                "server", server, "autoPush", ui.autoPush.statusLine(), "work", work());
    }

    /** "Hộp việc" as in Burp: what waits, and what is only good to know. {@code to}: the page here that has it, "" = it is done in Burp. */
    private List<Object> work() {
        List<Object> out = new ArrayList<>();
        int[] n = ui.inbox.counts();
        List<Inbox.Kind> kinds = ui.inbox.kinds();
        for (int i = 0; i < n.length; i++) {
            if (n[i] > 0) {
                Inbox.Kind k = kinds.get(i);
                out.add(map("title", k.title(), "says", ActivityLog.redact(k.says().get()), "n", n[i], "tone", tone(k.tone()), "action", k.action(), "counted", k.counted(),
                        "to", HERE.getOrDefault(k.title(), "")));
            }
        }
        return out;
    }

    private static final Map<String, String> HERE = Map.of("Request chờ bạn duyệt", "cho-xu-ly", "Vai trò hết hạn đăng nhập", "vai-tro", "Chờ đẩy lên server", "cho-xu-ly",
            "API mới chờ xếp chỗ", "cho-xu-ly", "API bắt trùng", "cho-xu-ly", "Lỗi đang mở", "loi", "Server chưa đặt tên", "dat-ten");

    /** What the numbers in the cells stand for: a word and a colour once, not in every cell of every API. */
    private final class Cells {
        final List<String> roles;
        private final Map<String, Integer> words = new LinkedHashMap<>(), whys = new LinkedHashMap<>();
        private final List<Object> legend = new ArrayList<>();
        private final ExpectedAccess rules = ui.engine.expectedAccess();

        Cells(AccessMatrix m) {
            roles = m.roles();
        }

        /** [word, status, why] for every role. */
        List<Object> of(ApiGroup g, AccessMatrix.Row row) {
            boolean ruled = rules.match(g.branch()) != null;
            List<Object> out = new ArrayList<>(roles.size());
            for (String role : roles) {
                AccessMatrix.Cell c = row == null ? null : row.cells().get(role);
                String word = AccessLook.word(c);
                int w = words.computeIfAbsent(word, k -> {
                    legend.add(map("label", word, "tone", toneOf(c), "rank", AccessLook.rank(c)));
                    return legend.size() - 1;
                });
                int y = whys.computeIfAbsent(AccessLook.why(c, ruled), k -> whys.size());
                out.add(c == null || c.status() == null ? List.of(w, 0, y) : List.of(w, c.status(), y));
            }
            return out;
        }

        void into(Map<String, Object> o) {
            o.put("roles", roles);
            o.put("words", legend);
            o.put("whys", new ArrayList<>(whys.keySet()));
        }
    }

    /** The colour of a cell of the matrix; the worst one is filled. Any thread: only names, no colours. */
    static String toneOf(AccessMatrix.Cell c) {
        return c == null ? "na" : switch (c.verdict()) {
            case SEEN_OK -> "ok";
            case DENIED_OK -> "no";
            case VIOLATION -> "ba";
            case BAC, SEEN_DENIED, ERROR -> "ri";
            case DIFF -> "in";
            case UNKNOWN_OK, STALE_ID -> "wa";
            case NOT_SENT -> "na";
        };
    }

    private static Map<Integer, AccessMatrix.Row> byGid(AccessMatrix m) {
        Map<Integer, AccessMatrix.Row> by = new java.util.HashMap<>();
        m.rows().forEach(r -> by.put(r.group().gid(), r));
        return by;
    }

    private Map<String, Object> apis() throws Exception {
        AccessMatrix m = matrix();
        Map<Integer, AccessMatrix.Row> by = byGid(m);
        List<ApiGroup> gs = WebBridge.onEdt(() -> ui.engine.groups());
        Cells cells = new Cells(m);
        List<Object> rows = new ArrayList<>();
        for (ApiGroup g : gs) {
            if (rows.size() >= MAX_ROWS) {
                break;
            }
            Map<String, Object> a = apiRow(g);
            a.put("c", cells.of(g, by.get(g.gid())));
            List<Object> looks = new ArrayList<>();
            for (ApiLook l : ApiLook.values()) {
                if (l.is(g)) {
                    looks.add(l.ordinal());
                }
            }
            a.put("k", looks);
            a.put("says", ApiLook.words(g));
            rows.add(a);
        }
        List<Object> looks = new ArrayList<>();
        ApiLook.count(gs).forEach((l, n) -> looks.add(map("label", l.label, "tip", l.tip, "n", n)));
        Map<String, Object> o = map("rows", rows, "all", gs.size(), "looks", looks, "round", ui.tracking.ready() && ui.tracking.result() != null);
        cells.into(o);
        return o;
    }

    private Map<String, Object> apiRow(ApiGroup g) {
        Reconcile.GroupState st = ui.tracking.ready() ? TrackingService.stateOf(g.gid()) : null;
        return map("id", g.gid(), "stt", ui.engine.numbers().of(g), "method", g.method(), "path", clean(g.shownPath()), "host", g.host(), "branch", g.branch(),
                "status", g.origStatus(), "isNew", g.pending() && !g.dupPending(), "dup", g.dupPending(), "line", g.target() == null ? 0 : g.target().line(),
                "server", server(st), "bugs", g.openBugCount());
    }

    /** In the words of the page Server. */
    static Map<String, Object> server(Reconcile.GroupState st) {
        if (st == null) {
            return badge("Chưa đọc", "na");
        }
        return switch (st.state()) {
            case SYNCED -> badge(ServerFacts.Kind.SAME.label, "ok");
            case MISMATCH -> badge(ServerFacts.Kind.CODE.label, "or");
            case MISSING -> badge(ServerFacts.Kind.PUSH.label, "ri");
        };
    }

    private Map<String, Object> api(int gid) throws Exception {
        ApiGroup g = WebBridge.onEdt(() -> ui.engine.group(gid));
        if (g == null) {
            return null;
        }
        AccessMatrix m = matrixOf(List.of(g));
        AccessMatrix.Row row = m.rows().isEmpty() ? null : m.rows().get(0);
        String request = g.bare() ? Engine.NO_REQUEST : text(Blob.bytesOf(g.origRequest())), response = text(Blob.bytesOf(g.origResponse()));
        return WebBridge.onEdt(() -> {
            Map<String, Object> a = apiRow(g);
            a.put("url", ActivityLog.redact(g.url()));
            a.put("created", g.created());
            a.put("seen", AccessLook.seen(g));
            boolean ruled = ui.engine.expectedAccess().match(g.branch()) != null;
            List<Object> tests = new ArrayList<>();
            tests.add(map("role", Role.ORIGINAL_LABEL, "status", g.origStatus(), "crawl", true, "label", ApiLook.verdict(g, g.origResult()), "tone", ok(g.origStatus()) ? "ok" : "no", "why", "Dùng để so với các vai trò"));
            for (RoleResult r : g.results()) {
                AccessMatrix.Cell c = row == null ? null : row.cells().get(r.roleKey());
                tests.add(map("role", r.roleKey(), "status", r.status(), "crawl", false, "label", AccessLook.word(c), "tone", toneOf(c), "why", AccessLook.why(c, ruled)));
            }
            a.put("tests", tests);
            a.put("request", request);
            a.put("response", response);
            List<Object> bugs = new ArrayList<>();
            g.bugs().forEach(b -> bugs.add(bug(g, b)));
            a.put("bugList", bugs);
            List<Object> log = new ArrayList<>();
            for (Logbook.Line l : ui.engine.logbook().of(gid)) {
                log.add(map("time", Text.nz(l.time()), "text", ActivityLog.redact(l.text())));
            }
            a.put("log", log);
            return a;
        });
    }

    static boolean ok(Integer status) {
        return status != null && status >= 200 && status < 300;
    }

    /** One line of the tree: a branch, or a level above branches that is none itself. */
    private static final class Level {
        final Map<String, Level> under = new LinkedHashMap<>();
        final int[] n = new int[4];
        Branch branch;
    }

    /** As the tree of Burp stands: every level has its line, and a line counts the APIs of the branches below it too. */
    private Map<String, Object> branches() {
        Level root = new Level();
        List<Branch> all = ui.engine.branches();
        for (Branch b : all) {
            Level at = root;
            for (String part : Hierarchy.split(b.name())) {
                at = at.under.computeIfAbsent(part, k -> new Level());
            }
            at.branch = b;
        }
        for (ApiGroup g : ui.engine.groups()) {
            int bug = g.openBugCount() > 0 ? 1 : 0, wait = g.pending() ? 1 : 0, look = ApiLook.LOOK.is(g) ? 1 : 0;
            Level at = root;
            for (String part : Hierarchy.split(Text.nz(g.branch()))) {
                at = at.under.computeIfAbsent(part, k -> new Level());
                at.n[0]++;
                at.n[1] += bug;
                at.n[2] += wait;
                at.n[3] += look;
            }
        }
        List<Object> list = new ArrayList<>();
        String active = ui.engine.activeBranch().name();
        lines(root, List.of(), active, list);
        return map("active", active, "branches", all.size(), "list", list);
    }

    private static void lines(Level at, List<String> above, String active, List<Object> list) {
        at.under.forEach((part, l) -> {
            List<String> levels = new ArrayList<>(above);
            levels.add(part);
            String name = l.branch == null ? Hierarchy.join(levels) : l.branch.name();
            list.add(map("id", name, "name", name, "levels", levels, "created", l.branch == null ? "" : l.branch.created(), "apis", l.n[0], "bugs", l.n[1], "waiting", l.n[2],
                    "look", l.n[3], "active", l.branch != null && name.equals(active)));
            lines(l, levels, active, list);
        });
    }

    private Map<String, Object> matrixPage() throws Exception {
        AccessMatrix m = matrix();
        Cells cells = new Cells(m);
        Map<String, Integer> crawls = new LinkedHashMap<>();
        List<Object> rows = new ArrayList<>();
        for (AccessMatrix.Row r : m.rows()) {
            ApiGroup g = r.group();
            g.seenBy().forEach(x -> crawls.merge(x, 1, Integer::sum));
            if (rows.size() < MAX_ROWS) {
                rows.add(map("id", g.gid(), "method", g.method(), "path", clean(g.shownPath()), "branch", g.branch(), "c", cells.of(g, r), "look", r.hasFinding(),
                        "unsent", AccessLook.Part.UNSENT.is(r)));
            }
        }
        Map<String, Object> o = map("rows", rows, "crawls", crawls, "total", AccessLook.total(m));
        List<Object> parts = new ArrayList<>();
        for (AccessLook.Part p : AccessLook.Part.values()) {
            parts.add(map("label", p.label, "tip", p.about, "n", (int) m.rows().stream().filter(p::is).count()));
        }
        o.put("parts", parts);
        cells.into(o);
        return o;
    }

    private Map<String, Object> bugs() {
        List<Object> list = new ArrayList<>();
        ui.engine.bugRows().forEach(r -> list.add(bug(r.group(), r.bug())));
        return map("open", openBugs(), "list", list);
    }

    private Map<String, Object> bug(ApiGroup g, BugMark b) {
        return map("bugId", b.id(), "id", g.gid(), "method", g.method(), "path", clean(g.shownPath()), "branch", g.branch(), "type", b.type().label, "about", b.type().explain,
                "severity", badge(b.severity().label, tone(t -> BugsPage.tone(t, b.severity()))), "rank", b.severity().ordinal(),
                "status", badge(b.status().label, tone(t -> BugsPage.tone(t, b.status()))), "open", b.status().open(),
                "role", Text.nz(b.role()), "note", ActivityLog.redact(Text.nz(b.note())), "by", Text.nz(b.by()), "at", b.atMs() <= 0 ? "" : CompareLine.when(b.atMs()));
    }

    private Map<String, Object> roles() {
        List<Object> list = new ArrayList<>();
        int i = 0;
        for (Role r : ui.engine.roles().all()) {
            String with = LoginLook.with(r.rules());
            GroupTable.Cell s = ui.roles.session(r);
            // the names of the headers and how long it is good for: never the token or the cookie
            list.add(map("n", String.format(Locale.ROOT, "%02d", ++i), "name", r.name(), "enabled", r.enabled(), "tier", badge(RoleForm.word(r.tier()), tone(RolesPage.tone(r.tier()))),
                    "with", r.rules().isEmpty() ? "Chưa có, gửi như tài khoản crawl" : with.isEmpty() ? "Chỉ đổi " + String.join(", ", r.rules().stream().map(h -> h.name()).toList()) : with,
                    "bare", r.rules().isEmpty(), "session", s.text().isEmpty() ? null : badge(s.text(), tone(s.tone())), "until", Text.nz(s.tip())));
        }
        return map("list", list, "account", Text.nz(ui.engine.crawlRoleOverride()));
    }

    private Map<String, Object> inbox() {
        Engine e = ui.engine;
        List<Object> held = new ArrayList<>();
        int wait = e.config().heldWaitMinutes;
        long now = System.currentTimeMillis();
        HeldSend.keep(ui);
        for (ProxyInterceptQueue.PendingRequest pr : e.proxyQueue().pending()) {
            held.add(map("id", pr.id(), "method", pr.method(), "path", clean(pr.path()), "host", pr.service() == null ? "" : pr.service().host(), "branch", Text.nz(pr.branchName()),
                    "reason", Text.nz(pr.reason()), "time", Text.nz(pr.timeHms()), "timedOut", pr.timedOut(), "until", pr.leftMs(now) < 0 ? pr.createdAtMs() + wait * 60_000L : now + pr.leftMs(now),
                    "edited", pr.draft() != null, "request", text(pr.payload())));
        }
        List<Object> push = new ArrayList<>();
        for (AutoPushService.Pending p : ui.autoPush.pending()) {
            push.add(map("id", p.id(), "method", p.method(), "path", clean(p.path()), "status", p.status(), "reason", Text.nz(p.reason()), "at", CompareLine.when(p.atMs())));
        }
        List<Object> waiting = new ArrayList<>();
        e.pendingGroups().forEach(g -> waiting.add(apiRow(g)));
        return map("held", held, "push", push, "waiting", waiting, "work", work(), "heldWait", wait);
    }

    private Map<String, Object> excel() {
        CoverageStats all = ui.project.coverage();      // V_16.17: the same rows and numbers as the page Danh sách API
        ProjectData d = all == null ? null : ui.project.sync().data();
        TargetList t = d == null ? ui.engine.targets() : d.list();
        List<Object> rows = new ArrayList<>();
        int covered = 0;
        if (all != null) {
            for (ProjectData.Row r : d.listRows()) {
                TargetEntry te = d.entry(r);
                rows.add(row(te == null ? 0 : te.line(), r.stt, te == null ? r.method : te.methodLabel(), r.path, te == null ? "" : te.position(),
                        new ArrayList<Object>(r.cell(ui.project.myColumn()).gids), String.join(", ", r.places), !CoverageStats.never(r)));
            }
            covered = all.met();
        } else if (t != null) {
            for (Map.Entry<TargetEntry, List<ApiGroup>> en : Reports.coverage(t, ui.engine.groups()).entrySet()) {
                TargetEntry te = en.getKey();
                List<ApiGroup> found = en.getValue();
                covered += found.isEmpty() ? 0 : 1;
                rows.add(row(te.line(), te.sttText(), te.methodLabel(), te.path(), te.position(), new ArrayList<Object>(found.stream().map(ApiGroup::gid).toList()),
                        String.join(", ", found.stream().map(ApiGroup::branch).distinct().toList()), !found.isEmpty()));
            }
        }
        return map("loaded", t != null && t.size() > 0, "source", t == null ? "" : Text.nz(t.source()), "sheet", t == null ? "" : Text.nz(t.sheet()), "rows", rows, "covered", covered,
                "notInExcel", all != null ? all.outside() : (int) ui.engine.groups().stream().filter(g -> g.target() == null).count());
    }

    private Map<String, Object> row(int line, Object stt, String method, String path, String position, List<Object> apis, String branches, boolean found) {
        return map("row", line, "stt", stt, "method", method, "path", clean(path), "position", Text.nz(position), "apis", apis, "branches", branches, "found", found);
    }

    private Map<String, Object> server() throws Exception {
        if (!WebBridge.onEdt(() -> ui.tracking.ready())) {
            return map("ready", false);
        }
        ServerFacts f = facts();
        return WebBridge.onEdt(() -> {
            TrackingService tr = ui.tracking;
            TrackingConfig cfg = tr.config();
            List<Object> kinds = new ArrayList<>();
            for (ServerFacts.Kind k : ServerFacts.Kind.values()) {
                kinds.add(map("label", k.label, "tip", k.tip, "tone", tone(k.tone), "todo", k.todo, "n", f.count(k)));
            }
            List<Object> rows = new ArrayList<>();
            for (ServerFacts.Row r : f.rows) {
                if (rows.size() >= MAX_ROWS) {
                    break;
                }
                ServerItem i = r.item();
                List<Object> of = new ArrayList<>();
                r.kinds().forEach(k -> of.add(k.ordinal()));
                rows.add(map("id", r.id(), "api", r.gid(), "method", r.method(), "path", clean(r.path()), "host", r.host(), "name", r.name(), "owner", r.owner(), "branch", r.branch(),
                        "code", i == null ? 0 : i.statusCode(), "mine", r.mine(), "user", i == null ? "" : Text.nz(i.user()), "time", i == null ? "" : ServerFacts.when(i.time()),
                        "says", (r.says() + " " + r.codes()).trim(), "k", of));
            }
            // the address only, never the token or a header
            return map("ready", true, "round", Text.nz(cfg.round()), "address", Text.nz(cfg.baseUrl()).replaceFirst("//[^/@]*@", "//"), "status", Text.nz(tr.status()), "known", tr.result() != null,
                    "fetched", tr.fetchedAt() <= 0 ? "" : CompareLine.when(tr.fetchedAt()), "kinds", kinds, "rows", rows, "todo", f.todo, "lines", f.lines, "missing", f.missing,
                    "autoPush", ui.autoPush.statusLine());
        });
    }

    private List<Object> log() {
        List<Logbook.Line> lines = ui.engine.logbook().system();
        List<Object> out = new ArrayList<>();
        for (int i = lines.size() - 1; i >= 0 && out.size() < 500; i--) {
            Logbook.Line l = lines.get(i);
            out.add(map("time", Text.nz(l.time()), "text", ActivityLog.redact(l.text()), "api", l.gid()));
        }
        return out;
    }

    /** The lines of Cài đặt as they stand in Burp; they are changed there. */
    private Map<String, Object> settings() {
        List<Object> groups = new ArrayList<>();
        for (Setting.Part p : Setting.Part.values()) {
            List<Object> items = new ArrayList<>();
            for (Setting s : ui.settings.settings()) {
                if (s.part == p && !p.support() && !s.sought && s.kind != Setting.Kind.HEAD && (!s.rare || s.stays.getAsBoolean())) {
                    Object v = s.kind == Setting.Kind.DO ? null : s.get.get();
                    items.add(map("label", s.name, "value", v instanceof Boolean ? v : v == null ? "" : ActivityLog.redact(s.shown(v)), "says", ActivityLog.redact(Text.nz(s.now())),
                            "own", s.changed()));
                }
            }
            if (!items.isEmpty()) {
                groups.add(map("title", p.title, "about", p.about, "items", items));
            }
        }
        return map("groups", groups);
    }

    private int openBugs() {
        return (int) ui.engine.bugRows().stream().filter(r -> r.bug().status().open()).count();
    }
}
