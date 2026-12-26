package themythofcrawl.app;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMarks;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Json;
import themythofcrawl.excel.PathMatch;
import themythofcrawl.excel.RowMarks;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.Blob;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.CallSeen;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.14: which captures of the open workspace are the same API (docs/NHAN_DIEN_API_PLAN.md). {@link ApiIndex} knows; this class
 * tells it about every capture and makes the lines follow: lines that turn out to be one API are put into one, a line that turns
 * out to hold two is taken apart again. Whatever was captured always has a line, on the screen or in the list of hidden ones.
 *
 * <p>A workspace of before V_16.14 keeps its old way of comparing until the user has seen what would change ({@link #old}).
 */
public final class SameApi {
    /** Requests with another value that are kept with their messages, per API, and how big one may be. */
    private static final int CONTENTS = 10, CONTENT_MAX = 256 * 1024;
    private static final int BODY_MAX = 4 * 1024 * 1024;
    private static final List<String> NAMING = List.of("X-HTTP-Method-Override", "SOAPAction", "X-Amz-Target");

    private final Engine e;
    private final ApiIndex index = new ApiIndex();
    private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(Engine.daemon("JCrawl-nhan-dien"));
    private final AtomicBoolean waiting = new AtomicBoolean();
    /** Held while lines are moved; taken before the engine's own monitor. */
    private final Object work = new Object();
    private volatile boolean old;
    /** Counts the workspaces opened: what was started for another one is dropped. */
    private volatile int opened;
    private volatile Set<String> asked = Set.of();
    /**
     * Two workspaces were merged and the lines not looked through since; in it those that may belong into another line. Saved, so
     * that it is not forgotten. Null = no.
     */
    private volatile Set<Integer> look;

    // the way of before V_16.14
    private final List<String> patterns = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Map<String, String> canonCache = Collections.synchronizedMap(new LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> x) {
            return size() > 4000;
        }
    });

    SameApi(Engine e) {
        this.e = e;
    }

    ScheduledExecutorService exec() {
        return exec;
    }

    public ApiIndex index() {
        return index;
    }

    /** True for a workspace of before V_16.14 whose lines were not looked through yet. */
    public boolean old() {
        return old;
    }

    // ------------------------------------------------------------------ what one request is
    private static String text(byte[] msg) {
        if (msg == null) {
            return null;
        }
        int off = HttpBytes.bodyOffset(msg);
        return off < 0 || off >= msg.length ? "" : new String(msg, off, Math.min(BODY_MAX, msg.length - off), StandardCharsets.UTF_8);
    }

    public static ApiMatch.Reply reply(byte[] resp) {
        Integer st = resp == null || "true".equalsIgnoreCase(HttpBytes.header(resp, "X-JCrawl-Held")) ? null : HttpBytes.statusCode(resp);
        return st == null ? ApiMatch.Reply.NONE : ApiMatch.reply(st, HttpBytes.header(resp, "Content-Type"), text(resp));
    }

    public static ApiMatch.Call call(String method, Service s, String path, byte[] req, ApiMatch.Reply reply) {
        Map<String, String> h = new HashMap<>();
        for (String n : NAMING) {
            String v = req == null ? null : HttpBytes.header(req, n);
            if (v != null) {
                h.put(n, v);
            }
        }
        return ApiMatch.Call.of(method, ApiIndex.host(s.protocol(), s.host(), s.port()), path, reply, text(req), h);
    }

    private static CallSeen seen(ApiMatch.Call c, byte[] resp) {
        Integer st = resp == null ? null : HttpBytes.statusCode(resp);
        return new CallSeen(ApiIndex.exact(c.method(), c.host(), c.path(), c.op()), Text.stripQuery(c.path()), c.op(), st == null ? 0 : st,
                c.shape(), Set.copyOf(c.echoes()), System.currentTimeMillis(), 1);
    }

    private static ApiMatch.Call call(ApiGroup g, CallSeen c) {
        return new ApiMatch.Call(g.method(), ApiIndex.host(g.protocol(), g.host(), g.port()), c.path(), c.op(), c.shape(), c.echoes(), Map.of());
    }

    /** The address of the API's own request, as the index knows it. */
    public static String exact(ApiGroup g) {
        return ApiIndex.exact(g.method(), ApiIndex.host(g.protocol(), g.host(), g.port()), g.path(), g.op());
    }

    /** The address of a call: see {@link ApiIndex#exact}. */
    public static String address(String method, Service s, String path, byte[] request) {
        ApiMatch.Call c = call(method, s, path, request, ApiMatch.Reply.NONE);
        return ApiIndex.exact(c.method(), c.host(), c.path(), c.op());
    }

    // ------------------------------------------------------------------ keys
    /** The key of a request on its way: what it asks for is read from its body too. */
    public String key(String method, Service s, String path, byte[] request) {
        return key(method, s, path, call(method, s, path, request, ApiMatch.Reply.NONE).op());
    }

    /**
     * The "same API" key. {@code op}: what the address is asked to do, null = as far as the path tells. An Excel row the request
     * falls on decides first (V_11.6): whatever the IDs, a base path in front or the query, it is one API per host.
     */
    String key(String method, Service s, String path, String op) {
        TargetEntry t = row(method, path, s);
        if (old) {
            return t != null ? Text.dedupKey(method, s.protocol(), s.host(), s.port(), rowKeyPath(t), false)
                    : Text.dedupKey(method, s.protocol(), s.host(), s.port(), canonicalPath(method, path, s.host()), e.config.dedupNormalizeIds);
        }
        String host = ApiIndex.host(s.protocol(), s.host(), s.port());
        String o = op != null ? op : ApiMatch.operation(method, path, null, Map.of());
        if (t != null) {
            return ApiIndex.key(method, host, rowKeyPath(t), o);
        }
        return ids(index.place(new ApiMatch.Call(method, host, path, o, ApiMatch.Shape.NONE, Set.of(), Map.of())), method, host, o);
    }

    private String ids(String key, String method, String host, String op) {
        return e.config.dedupNormalizeIds ? ApiIndex.key(method, host, Text.normalizePathIds(ApiIndex.template(key)), op) : key;
    }

    /**
     * Where a call that was not captured belongs: the key and the path of its API, variables called {id}; {@code shown}: with their
     * names; {@code api}: the key, or, when the history proves that several lines are one API, the one all of them share.
     */
    record Place(String key, String host, String template, String shown, String api) {
    }

    Place place(String method, Service s, String path, String op) {
        String k = key(method, s, path, op);
        return place(k, k, ApiIndex.host(s.protocol(), s.host(), s.port()), k);
    }

    /** {@code wide}: its key with what the history knows. */
    private static Place place(String key, String wide, String host, String api) {
        String t = Text.stripQuery(ApiIndex.template(wide));
        return new Place(key, host, ApiIndex.common(t), t, api);
    }

    /** One address of Burp's history. {@code id}: see {@link ApiIndex#exact}. */
    record Asked(String id, String method, Service service, String path, String op) {
    }

    /**
     * Where addresses belong that were never captured. The calls of Burp's history ({@code more}, with what the site answered) count as
     * evidence as if they had been captured: /users/7 is in the line of /users/101 also when only the second one was. They join a line
     * only when it is the only one they could join; what was captured stays where it is. Slow, for a thread of its own.
     */
    Wide wide(Collection<ApiMatch.Call> more, Collection<String> said) {
        return new Wide(old || more.isEmpty() ? null : index.with(more, said));
    }

    /** See {@link #wide}. Good for what was known when it was made. */
    final class Wide {
        /** Null = there is nothing more than what was captured. */
        private final ApiIndex x;
        private final Map<String, String> keys;
        private final Map<String, Set<String>> lines = new HashMap<>();
        /** Its lines are nothing but this API: with the history they would have been one line. */
        private final Set<String> joined = new java.util.HashSet<>();

        private Wide(ApiIndex x) {
            this.x = x;
            this.keys = x == null ? Map.of() : x.keys();
            if (x != null) {
                Map<String, Set<String>> in = new HashMap<>();
                index.keys().forEach((id, k) -> {
                    in.computeIfAbsent(k, w -> new java.util.HashSet<>()).add(keys.getOrDefault(id, ""));
                    if (keys.containsKey(id)) {
                        lines.computeIfAbsent(keys.get(id), w -> new java.util.HashSet<>()).add(k);
                    }
                });
                lines.forEach((w, ks) -> {
                    if (ks.size() > 1 && ks.stream().allMatch(k -> in.get(k).size() == 1)) {
                        joined.add(w);
                    }
                });
            }
        }

        Place place(Asked a) {
            String host = ApiIndex.host(a.service.protocol(), a.service.host(), a.service.port());
            String w = keys.get(a.id), k, t;
            if (w == null && x != null && x.knows(host)) {
                w = x.place(new ApiMatch.Call(a.method, host, a.path, a.op, ApiMatch.Shape.NONE, Set.of(), Map.of()));
            }
            Set<String> in = w == null ? Set.of() : lines.getOrDefault(w, Set.of());
            boolean free = w != null && row(a.method, a.path, a.service) == null;
            if (free && in.size() < 2) {
                t = ids(w, a.method, host, a.op);
                k = in.isEmpty() ? t : ids(in.iterator().next(), a.method, host, a.op);
            } else {
                k = t = key(a.method, a.service, a.path, a.op);
            }
            return SameApi.place(k, t, host, free && joined.contains(w) ? ids(w, a.method, host, a.op) : k);
        }

        /** What the questions are about: with the history when it is in, else what was captured. */
        ApiIndex index() {
            return x == null ? index : x;
        }
    }

    /**
     * Calls of Burp's history that belong to the API of this line, never captured: the line has them from now on, as if they had been.
     * {@code said}: values replies showed. Before {@link #shows}, not on the EDT.
     */
    void learn(ApiGroup g, List<CallSeen> more, Collection<String> said) {
        e.betweenCaptures(() -> {
            if (old || e.closed || g.service() == null || more.isEmpty()) {
                return;
            }
            Set<String> changed = new LinkedHashSet<>();
            index.learn(said);
            for (CallSeen c : more) {
                changed.addAll(index.add(call(g, c), List.of()).changed());
                if (g.callOf(c.id()) == null) {
                    g.addCall(c);
                }
            }
            follow(changed);
        });
    }

    /** Another value = {@link #place} may say something else than before. */
    List<Object> stamp() {
        return java.util.Arrays.asList(opened, old, index.edits(), marks(), e.config.dedupNormalizeIds, patterns.size());
    }

    /**
     * The line shows another call than before ("Dùng bản này"): another address of its API, or, when the user wants it so, another
     * API. Not on the EDT.
     */
    void shows(ApiGroup g) {
        e.betweenCaptures(() -> {
            if (g.service() == null || e.closed) {
                return;
            }
            if (!old) {
                byte[] resp = Blob.bytesOf(g.origResponse());
                ApiMatch.Reply r = reply(resp);
                ApiMatch.Call c = call(g.method(), g.service(), g.path(), Blob.bytesOf(g.origRequest()), r);
                TargetEntry t = e.targetMatch(g.method(), g.path(), g.host());
                if (t != null) {
                    index.list(marks().of(t, g.path(), c.host()));
                }
                ApiIndex.Step st = index.add(c, r.said());
                if (!st.changed().isEmpty()) {
                    follow(st.changed());
                }
                g.setOp(c.op());
                String k = key(g);
                if (g.bookKey() != null && !k.equals(g.bookKey())) {
                    // the user replaced this API by another one: what was called of the old one is in "Bản cũ", not a line again
                    List<String> gone = g.calls().stream().filter(x -> !key(g.method(), g.service(), x.path(), x.op()).equals(k)).map(CallSeen::id).toList();
                    gone.forEach(g::removeCall);
                    index.drop(gone.stream().filter(x -> e.allGroups().stream().noneMatch(o -> o.callOf(x) != null)).toList());
                    g.versions().stream().filter(v -> v.call() && g.callOf(id(g, v.exchange())) == null).forEach(v -> e.exchanges.dropVersion(g, v.id()));
                }
                CallSeen seen = seen(c, resp);
                if (g.callOf(seen.id()) == null) {
                    g.addCall(seen);
                }
            }
            follow(Set.of(exact(g)));
            e.touch(g);
            news();
            if (index.unsettled()) {
                later();
            }
        });
    }

    /** The path with its variables, by what was captured on that host; null = nothing captured there, or an old workspace. */
    public ApiIndex.Named known(String host, String path) {
        return old ? null : index.named(host, path);
    }

    /** {@link #known} with every variable called {id}, and numbers and codes taken for IDs as well: for rules, ID pools and notes. */
    public String common(String host, String path) {
        ApiIndex.Named k = known(host, path);
        return ActionEngine.normalizePathTemplate(k == null ? path : ApiIndex.common(k.template()));
    }

    /** The path of a line with its variables: what is sure, no more. */
    public String template(ApiGroup g) {
        ApiIndex.Named k = g.service() == null ? null : known(g.host(), g.path());
        return k == null ? Text.stripQuery(g.path()) : k.template();
    }

    private String key(ApiGroup g) {
        return key(g.method(), g.service(), g.path(), g.op());
    }

    /** V_11.6: the path part of the "same API" key of an Excel row: its template (+ query names when it has some). */
    private static String rowKeyPath(TargetEntry t) {
        String n = t.norm();
        StringBuilder sb = new StringBuilder(n.isEmpty() ? "/" : n.startsWith("/") ? n : "/" + n);
        if (!t.query().isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String[] q : t.query()) {
                names.add(q[0]);
            }
            Collections.sort(names);
            sb.append("?").append(String.join("&", names));
        }
        return sb.toString();
    }

    /**
     * The Excel row a request belongs to. V_16.14: the row /users/{id} does not take /users/export, which is another function that
     * is missing in the file, nor a value that answers in another way than the others.
     */
    public TargetEntry row(String method, String path, Service s) {
        TargetEntry t = e.targetMatch(method, path, s.host());
        if (t == null || old) {
            return t;
        }
        RowMarks m = marks();
        List<Integer> vars = m.variables(t, path);
        if (vars.isEmpty()) {
            return t;
        }
        String host = ApiIndex.host(s.protocol(), s.host(), s.port());
        List<String> have = ApiMatch.segments(path);
        if (!index.knows(host)) {
            return vars.stream().anyMatch(i -> index.function(have.get(i), i + 1)) ? null : t;
        }
        if (index.list(m.of(t, path, host))) {
            later();
        }
        String[] now = ApiIndex.template(index.place(new ApiMatch.Call(method, host, path, ApiMatch.operation(method, path, null, Map.of()),
                ApiMatch.Shape.NONE, Set.of(), Map.of()))).split("/", -1);
        return vars.stream().allMatch(i -> i + 1 < now.length && now[i + 1].contains("{")) ? t : null;
    }

    private record Rows(TargetList list, boolean ids, int catalog, RowMarks marks) {
    }

    private volatile Rows rows;

    private RowMarks marks() {
        Rows r = rows;
        TargetList list = e.targets();
        boolean ids = e.config.targetIdsAsParams;
        int catalog = PathMatch.catalogVersion();
        if (r == null || r.list != list || r.ids != ids || r.catalog != catalog) {
            r = new Rows(list, ids, catalog, new RowMarks(list, ids));
            rows = r;
        }
        return r.marks;
    }

    /** What the Excel list says about every request of these lines. */
    private List<ApiMatch.Rule> listed(Collection<ApiGroup> gs) {
        Map<String, ApiMatch.Rule> out = new LinkedHashMap<>();
        if (e.targets() != null) {
            RowMarks m = marks();
            for (ApiGroup g : gs) {
                if (g.service() != null) {
                    String host = ApiIndex.host(g.protocol(), g.host(), g.port());
                    Set<String> paths = new LinkedHashSet<>(List.of(g.path()));
                    g.calls().forEach(c -> paths.add(c.path()));
                    for (String p : paths) {
                        TargetEntry t = e.targetMatch(g.method(), p, g.host());
                        if (t != null) {
                            m.of(t, p, host).forEach(r -> out.put(ApiIndex.id(r), r));
                        }
                    }
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    // ------------------------------------------------------------------ a capture
    /** What {@link #arrive} says about one capture. */
    record Arrival(String key, CallSeen seen) {
    }

    /** One request was captured (capture thread). Lines that turn out to be the same API because of it are put together here. */
    Arrival arrive(String method, Service s, String path, byte[] req, byte[] resp) {
        if (old) {
            return new Arrival(key(method, s, path, (String) null), null);
        }
        ApiMatch.Reply r = reply(resp);
        ApiMatch.Call c = call(method, s, path, req, r);
        TargetEntry t = e.targetMatch(method, path, s.host());
        if (t != null) {
            index.list(marks().of(t, path, c.host()));
        }
        ApiIndex.Step st = index.add(c, r.said());
        if (!st.changed().isEmpty()) {
            follow(st.changed());
        }
        news();
        if (index.unsettled()) {
            later();
        }
        return new Arrival(key(method, s, path, c.op()), seen(c, resp));
    }

    /** The capture belongs to a line that is there: remember its value, and the first few with what was said. */
    void keep(ApiGroup g, CallSeen c, byte[] req, byte[] resp) {
        if (g == null || c == null) {
            return;
        }
        ApiGroup at = lineOf(g);
        if (req != null && resp != null && e.exchanges.fill(at, new Exchange(g.service(), g.method(), c.path(), Blob.of(req), Blob.of(resp),
                c.status(), HttpBytes.bodyLength(resp), c.lastMs(), null))) {
            at.addCall(c);
            e.touch(at);
            return;
        }
        ApiGroup o = at.callOf(c.id()) != null || at.bookKey() == null ? at        // another capture of the API may be the one with this address
                : e.copiesOf(at.bookKey()).stream().filter(x -> !x.hidden() && x.callOf(c.id()) != null).findFirst().orElse(at);
        if (o.addCall(c) && req != null && resp != null && req.length <= CONTENT_MAX && resp.length <= CONTENT_MAX
                && o.versions().stream().filter(ApiVersion::call).count() < CONTENTS) {
            e.exchanges.archive(o, ApiVersion.CALL, new Exchange(g.service(), g.method(), c.path(), Blob.of(req), Blob.of(resp), c.status(),
                    HttpBytes.bodyLength(resp), c.lastMs(), null), "Cùng API, giá trị khác");
        }
        e.touch(o);
    }

    /** The line an API is shown in: its own, or the one it was put into. */
    public ApiGroup lineOf(ApiGroup g) {
        ApiGroup at = g;
        for (int i = 0; i < 50 && at.foldedInto() != 0; i++) {
            ApiGroup up = e.group(at.foldedInto());
            if (up == null) {
                break;
            }
            at = up;
        }
        return at;
    }

    // ------------------------------------------------------------------ working out in the background
    private void later() {
        if (e.closed || !waiting.compareAndSet(false, true)) {
            return;
        }
        try {
            exec.schedule(this::settle, Math.max(400, 4 * took), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException closing) {
            waiting.set(false);
        }
    }

    /** How long the last {@link #settle} took: a big site is not worked out without a break. */
    private volatile long took;

    private void settle() {
        waiting.set(false);
        int at = opened;
        try {
            long t0 = System.nanoTime();
            Set<String> changed = index.settle();
            took = (System.nanoTime() - t0) / 1_000_000;
            if (at == opened && !changed.isEmpty()) {
                e.captureExec.execute(() -> {
                    if (at == opened) {
                        follow(changed);
                    }
                });
            }
        } catch (RejectedExecutionException closing) {
            return;
        } catch (RuntimeException x) {
            e.log("Nhận diện API bị lỗi, giữ nguyên các dòng: " + x, null);
            return;
        }
        news();
        if (index.unsettled()) {
            later();
        }
    }

    /** Works out everything now, on this thread. */
    public void settleNow() {
        e.betweenCaptures(this::all);   // every line: the background may have worked something out and not moved the lines yet
    }

    /** Waits until the replies of the workspace that was opened are read. Not on the EDT. */
    public void awaitRead() {
        try {
            exec.submit(() -> { }).get(60, TimeUnit.SECONDS);
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | RejectedExecutionException x) {
            e.log("Chưa đọc xong các trả lời đã lưu: " + x, null);
        }
    }

    /** How many questions are open, as last counted. Quick. */
    public int asked() {
        return askedAt().size();
    }

    /** Where they are asked: the same place is the same question, also when more values were seen since. Quick. */
    public Set<String> askedAt() {
        return old ? Set.of() : asked;
    }

    private void news() {
        Set<String> n = Set.copyOf(index.asked());
        if (!n.equals(asked)) {
            asked = n;
            e.changes.status();
        }
    }

    // ------------------------------------------------------------------ the lines follow
    /**
     * Gives every line the key it has now ({@code changed} null = look at all of them), puts lines of one API together and takes
     * apart what does not belong together any more. Returns how many lines went into another one or became a further capture of it.
     */
    int follow(Set<String> changed) {
        synchronized (work) {
            Map<String, List<ApiGroup>> moved = new LinkedHashMap<>();
            for (ApiGroup g : e.allGroups()) {
                if (g.bookKey() == null || g.service() == null || changed != null && !changed.contains(exact(g))) {
                    continue;
                }
                String nk = key(g);
                if (!nk.equals(g.bookKey())) {
                    e.rekey(g, nk);
                    e.target(g, row(g.method(), g.path(), g.service()));
                    moved.computeIfAbsent(nk, k -> new ArrayList<>()).add(g);
                }
            }
            int n = 0;
            boolean merged = changed == null && look != null;
            if (old) {
                for (Map.Entry<String, List<ApiGroup>> m : moved.entrySet()) {
                    List<ApiGroup> cps = e.copiesOf(m.getKey());
                    if (cps.size() > 1) {
                        e.promoteToOrigin(cps.stream().min(Comparator.comparingInt(ApiGroup::gid)).orElse(cps.get(0)));
                        n += (int) m.getValue().stream().filter(g -> !e.isOrigin(g)).count();
                    }
                }
            } else {
                Set<String> keys = new LinkedHashSet<>(moved.keySet());
                if (merged) {
                    for (int gid : look) {
                        ApiGroup g = e.group(gid);
                        if (g == null || g.bookKey() == null || g.hidden()) {
                            continue;
                        }
                        // the first line of its API on one side and the first of the same API on the other: they never met.
                        // Further captures of one API that a side had on purpose stay what they are
                        if (e.copiesOf(g.bookKey()).stream().noneMatch(x -> x != g && !x.hidden() && x.dupNo() > 1 && !look.contains(x.gid()))) {
                            keys.add(g.bookKey());
                        }
                    }
                    look = null;
                    e.renameKeys(this::renamed);
                    e.markState();
                }
                for (ApiGroup c : e.hiddenGroups()) {
                    if (c.foldedInto() != 0) {
                        ApiGroup o = lineOf(c);
                        if (o == c || o.foldedInto() != 0 || !String.valueOf(o.bookKey()).equals(c.bookKey())) {
                            unfold(c);
                            keys.add(c.bookKey());
                        }
                    }
                }
                for (String k : keys) {
                    n += together(k);
                }
                if (merged) {
                    for (ApiGroup c : e.hiddenGroups()) {        // what is inside a line was called on that line
                        ApiGroup o = lineOf(c);
                        if (o != c && c.calls().stream().filter(x -> o.callOf(x.id()) == null).peek(o::addCall).count() > 0) {
                            e.touch(o);
                        }
                    }
                }
                callsHome(changed);
            }
            if (!moved.isEmpty()) {
                e.changes.structure();
                e.log("Nhận diện lại API: " + n + " dòng là lần gọi khác của một API đã có", null);
            }
            return n;
        }
    }

    /** Every visible line of one API: the best one leads, the others go into it unless something would be lost. */
    private int together(String key) {
        List<ApiGroup> lines = e.copiesOf(key).stream().filter(g -> !g.hidden()).toList();
        if (lines.isEmpty()) {
            return 0;
        }
        PlacementBook.Record rec = e.book.get(key);
        ApiGroup o = best(lines, leads != null ? leads : rec == null || rec.originGid == null ? Set.of() : Set.of(rec.originGid));
        List<ApiGroup> rest = lines.stream().filter(g -> g != o)
                .sorted(Comparator.comparing((ApiGroup g) -> plain(g, o)).thenComparingInt(ApiGroup::gid)).toList();       // those that stay: #2, #3...
        int no = 1;
        o.setDupNo(no++);
        for (ApiGroup c : rest) {
            c.setDupNo(no++);
            if (plain(c, o)) {
                fold(c, o);
            } else {
                e.touch(c);
            }
        }
        o.setDupPending(false);
        e.book.setOrigin(key, o.gid(), o.branch());
        if (!o.pending()) {
            e.book.setPlace(key, o.branch());
        }
        e.touch(o);
        return rest.size();
    }

    /** The line the others go into: one that got a good reply, then one the user made the first of its API, then the oldest. */
    private static ApiGroup best(List<ApiGroup> lines, Set<Integer> first) {
        return lines.stream().min(Comparator.comparing((ApiGroup g) -> !ok(g)).thenComparing(g -> !first.contains(g.gid()))
                .thenComparingInt(ApiGroup::gid)).orElseThrow();
    }

    /** While an old workspace is taken over: the first captures of the APIs that had several, before their keys change. */
    private Set<Integer> leads;

    private Set<Integer> firsts() {
        Map<String, Long> n = new HashMap<>();
        e.allGroups().stream().filter(g -> g.bookKey() != null).forEach(g -> n.merge(g.bookKey(), 1L, Long::sum));
        Set<Integer> out = new HashSet<>();
        n.forEach((k, many) -> {
            if (many > 1) {
                out.add(e.originOf(k).gid());
            }
        });
        return out;
    }

    private static boolean ok(ApiGroup g) {
        return g.origStatus() != null && g.origStatus() >= 200 && g.origStatus() < 300;
    }

    /** Nothing in {@code c} that would be out of sight inside {@code o}: bugs and questions move along, results of roles do not. */
    private boolean plain(ApiGroup c, ApiGroup o) {
        for (RoleResult r : c.results()) {
            if (r.sentCount() > 0 || r.customRequest() != null || r.responseBlob() != null) {
                return false;
            }
        }
        return (c.pending() || Hierarchy.same(c.branch(), o.branch())) && c.roleOverrides().isEmpty() && c.copyStt() == null
                && c.origResult().customRequest() == null && c.versions().stream().allMatch(ApiVersion::call);
    }

    private void fold(ApiGroup c, ApiGroup o) {
        List<String> gave = new ArrayList<>();
        for (BugMark b : c.bugs()) {
            o.putBug(b);
            c.removeBug(b.id());
            gave.add("bug:" + b.id());
        }
        for (QaItem q : c.qa()) {
            e.moveQa(c, o, q);
            gave.add("qa:" + q.id());
        }
        syncTags(gave, c, o);
        for (String t : c.tags()) {
            if (!o.tags().contains(t)) {
                o.addTag(t);
                gave.add("tag:" + t);
            }
        }
        c.seenBy().forEach(o::addSeenBy);
        c.machines().forEach(o::addMachine);
        own(c);
        own(o);
        c.calls().forEach(o::addCall);
        c.setFolded(o.gid(), gave);
        e.hide(List.of(c), "Cùng một API với " + Text.apiLabel(o.gid()));
    }

    /** An API of before V_16.14 does not know its own address yet. */
    private void own(ApiGroup g) {
        String id = exact(g);
        if (g.callOf(id) == null) {
            g.addCall(new CallSeen(id, Text.stripQuery(g.path()), g.op(), g.origStatus() == null ? 0 : g.origStatus(), ApiMatch.Shape.NONE,
                    Set.of(), g.createdMillis(), 1));
        }
    }

    private void unfold(ApiGroup c) {
        List<ApiGroup> all = e.allGroups();
        for (String x : c.foldedGave()) {
            String id = x.substring(x.indexOf(':') + 1);
            ApiGroup line = lineOf(c);
            for (ApiGroup g : all) {
                if (g == c) {
                    continue;
                }
                if (x.startsWith("bug:")) {
                    g.bugs().stream().filter(b -> b.id().equals(id)).findFirst().ifPresent(b -> {
                        g.removeBug(id);
                        c.putBug(b);
                        e.touch(g);
                    });
                } else if (x.startsWith("qa:")) {
                    g.qa().stream().filter(q -> q.id().equals(id)).findFirst().ifPresent(q -> {
                        e.moveQa(g, c, q);
                        e.touch(g);
                    });
                } else if (g == line) {
                    g.removeTag(id);
                    e.touch(g);
                }
            }
        }
        ApiGroup line = lineOf(c);
        List<String> had = c.foldedGave();
        c.setFolded(0, List.of());
        if (line != c) {
            for (ApiGroup x : all) {                         // a tag another line in it has too stays
                if (x.foldedInto() == line.gid()) {
                    List<String> gave = new ArrayList<>(x.foldedGave());
                    x.tags().stream().filter(t -> !line.hasTag(t)).forEach(t -> {
                        line.addTag(t);
                        gave.add("tag:" + t);
                    });
                    if (gave.size() > x.foldedGave().size()) {
                        x.setFolded(line.gid(), gave);
                        e.touch(x);
                    }
                }
            }
        }
        syncTags(had, c, line);
        e.show(List.of(c));
    }

    /** The tags for bugs and questions follow them. */
    private void syncTags(List<String> moved, ApiGroup a, ApiGroup b) {
        if (moved.stream().anyMatch(x -> x.startsWith("bug:"))) {
            e.syncBugTag(a);
            e.syncBugTag(b);
        }
        if (moved.stream().anyMatch(x -> x.startsWith("qa:"))) {
            e.syncQaTags(a);
            e.syncQaTags(b);
        }
    }

    /** A value that belongs to another API than the line it was put to: into that line, or a line of its own. */
    private void callsHome(Set<String> changed) {
        Map<String, ApiGroup> byAddress = null;
        for (ApiGroup g : e.allGroups()) {
            if (g.foldedInto() != 0 || g.service() == null || g.bookKey() == null) {
                continue;
            }
            String mine = exact(g);
            for (CallSeen c : g.calls()) {
                if (c.id().equals(mine) || changed != null && !changed.contains(c.id())) {
                    continue;
                }
                String k = key(g.method(), g.service(), c.path(), c.op());
                if (k.equals(g.bookKey())) {
                    continue;
                }
                if (byAddress == null) {
                    byAddress = new HashMap<>();
                    for (ApiGroup x : e.allGroups()) {
                        byAddress.put(exact(x), x);
                    }
                }
                g.removeCall(c.id());
                ApiVersion kept = g.versions().stream().filter(v -> v.call() && id(g, v.exchange()).equals(c.id())).findFirst().orElse(null);
                byte[] req = kept == null ? null : Blob.bytesOf(kept.exchange().request());
                byte[] resp = kept == null ? null : Blob.bytesOf(kept.exchange().response());
                if (kept != null) {
                    e.exchanges.dropVersion(g, kept.id());
                }
                e.touch(g);
                ApiGroup there = byAddress.get(c.id());
                List<ApiGroup> same = there != null ? List.of(there) : e.copiesOf(k).stream().filter(x -> x != g).toList();
                if (!same.isEmpty()) {
                    keep(same.stream().filter(x -> !x.hidden()).findFirst().orElse(same.get(0)), c, req, resp);
                } else {
                    byAddress.put(c.id(), ownLine(g, c, req, resp));
                }
            }
        }
    }

    private static String id(ApiGroup g, Exchange x) {
        String p = Text.stripQuery(x.path());
        return ApiIndex.exact(g.method(), ApiIndex.host(g.protocol(), g.host(), g.port()), p, g.op());
    }

    /** A line for a value that is an API of its own: from the messages kept with it, else from the request of {@code g}. */
    private ApiGroup ownLine(ApiGroup g, CallSeen c, byte[] req, byte[] resp) {
        byte[] r = req != null ? req : withPath(Blob.bytesOf(g.origRequest()), c.path());
        ApiGroup n = e.process(new Engine.Message(g.service(), r, resp, null), g.source(), false, g.branchId());
        if (n != null) {
            e.remember(n);
            if (req == null) {
                n.setActiveIdNote("Tách ra từ " + Text.apiLabel(g.gid()) + ", chưa có trả lời riêng");
            }
            e.log("Tách " + Text.apiLabel(n.gid()) + " " + n.method() + " " + Text.shortPath(c.path(), 60) + " ra khỏi "
                    + Text.apiLabel(g.gid()), n.gid());
        }
        return n;
    }

    private static byte[] withPath(byte[] req, String path) {
        String s = req == null ? "GET / HTTP/1.1\r\n\r\n" : new String(req, StandardCharsets.ISO_8859_1);
        int end = s.indexOf('\r') < 0 ? s.length() : s.indexOf('\r');
        String[] l = s.substring(0, end).split(" ");
        return ((l.length < 3 ? "GET " + path + " HTTP/1.1" : l[0] + " " + path + " " + l[l.length - 1]) + s.substring(end)).getBytes(StandardCharsets.ISO_8859_1);
    }

    // ------------------------------------------------------------------ marks of the user
    /** Other marks. Slow: not on the EDT. Returns how many lines went into another one. */
    public int setMarks(List<ApiMatch.Rule> next, String what) {
        return edit(now -> next, what).folded();
    }

    /** The marks before and after one change of the user, and how many lines went into another one. */
    public record Edit(List<ApiMatch.Rule> before, List<ApiMatch.Rule> after, int folded) {
    }

    /** Changes the marks that are there at that moment (the team may have changed them meanwhile). Slow: not on the EDT. */
    public Edit edit(java.util.function.UnaryOperator<List<ApiMatch.Rule>> change, String what) {
        Edit[] out = new Edit[1];
        e.betweenCaptures(() -> {
            List<ApiMatch.Rule> now = index.rules(), next = List.copyOf(change.apply(now));
            forget(next);
            index.setRules(next);
            changes++;
            int folded = all();
            out[0] = new Edit(now, index.rules(), folded);          // with the values that were proven at once
        });
        e.markState();
        themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.CONFIG, "Nhận diện API: " + what, "");
        return out[0];
    }

    /** How often the user changed the marks since the extension was loaded. */
    private volatile long changes;

    public long marksChanged() {
        return changes;
    }

    /**
     * Marks changed by a rule instead of by the user (those of the team): {@code change} gets the ones that are there. Nobody
     * captures or marks meanwhile. Returns the marks afterwards, null = {@code still} is false or the workspace compares the old way.
     */
    public List<ApiMatch.Rule> changeMarks(java.util.function.BooleanSupplier still, java.util.function.UnaryOperator<List<ApiMatch.Rule>> change) {
        List<List<ApiMatch.Rule>> out = new ArrayList<>();
        e.betweenCaptures(() -> {
            if (e.closed || old || !still.getAsBoolean()) {
                return;
            }
            List<ApiMatch.Rule> now = index.rules(), next = change.apply(now);
            if (!Set.copyOf(next).equals(Set.copyOf(now))) {
                forget(next);
                index.setRules(next);
                all();
                e.markState();
            }
            out.add(index.rules());
        });
        return out.isEmpty() ? null : out.get(0);
    }

    /** A pattern of before V_16.14 whose marks are gone is gone too. */
    private void forget(List<ApiMatch.Rule> next) {
        Set<String> had = new HashSet<>(index.rules().stream().map(ApiIndex::id).toList());
        next.forEach(r -> had.remove(ApiIndex.id(r)));
        if (!had.isEmpty()) {
            patterns.removeIf(p -> marksOf(p).stream().map(ApiIndex::id).anyMatch(had::contains));
        }
    }

    /** Everything worked out and every line looked at, on this thread. */
    private int all() {
        for (int i = 0; i < 20 && index.unsettled(); i++) {
            index.settle();
        }
        int n = follow(null);
        news();
        return n;
    }

    // ------------------------------------------------------------------ before V_16.14
    /**
     * V_10.4: the path that decides "same API or not" for a workspace of before V_16.14: the placeholder of an Excel row or of a
     * path pattern replaces the piece of the path, an Excel row with the literal path wins. Cached.
     */
    public String canonicalPath(String method, String path, String host) {
        String ck = PathMatch.catalogVersion() + "|" + method + "|" + host + "|" + path;
        String hit = canonCache.get(ck);
        if (hit != null) {
            return hit;
        }
        String out = null;
        TargetEntry t = e.targetMatch(method, path, host);
        if (t != null) {
            out = PathMatch.canonical(t.path(), path, e.config.targetIdsAsParams);
        }
        if (out == null && !patterns.isEmpty()) {
            String norm = PathMatch.normalize(path);
            for (String pp : patterns) {
                int sp = pp.indexOf(' ');
                String pm = sp > 0 ? pp.substring(0, sp) : "*";
                String ptpl = sp > 0 ? pp.substring(sp + 1) : pp;
                if ("*".equals(pm) || pm.equalsIgnoreCase(method)) {
                    out = PathMatch.template(ptpl, false).exact().matcher(norm).matches() ? PathMatch.canonical(ptpl, path, false) : null;
                    if (out != null) {
                        break;
                    }
                }
            }
        }
        String res = out != null ? out : Text.stripQuery(Text.nz(path));
        canonCache.put(ck, res);
        return res;
    }

    public List<String> patterns() {
        return List.copyOf(patterns);
    }

    /** "METHOD /path/{id}": the paths that match it are one API. Returns how many lines became another capture of one. */
    public int addPattern(String method, String template) {
        String m = Text.blank(method) ? "*" : method.trim().toUpperCase(Locale.ROOT);
        String pp = m + " " + template.trim();
        if (!patterns.contains(pp)) {
            patterns.add(pp);
        }
        themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.CONFIG, "Mẫu path: " + pp, "");
        if (!old) {
            List<ApiMatch.Rule> next = new ArrayList<>(index.rules());
            marksOf(pp).forEach(r -> ApiMarks.join(next, r));
            return setMarks(next, "mẫu " + pp);
        }
        return regroup();
    }

    public int removePattern(String pp) {
        patterns.remove(pp);
        if (!old) {
            Set<String> gone = new HashSet<>(marksOf(pp).stream().map(ApiIndex::id).toList());
            patterns.forEach(p -> marksOf(p).forEach(r -> gone.remove(ApiIndex.id(r))));
            return setMarks(index.rules().stream().filter(r -> !gone.contains(ApiIndex.id(r))).toList(), "bỏ mẫu " + pp);
        }
        return regroup();
    }

    /**
     * Patterns the team added and removed, all at once. The one who added a pattern has not seen the values of this computer: one that
     * looks like the name of a function is asked about, and one kept apart here stays apart. Returns how many lines went into others.
     */
    public int teamPatterns(java.util.Collection<String> add, java.util.Collection<String> remove) {
        int[] n = new int[1];
        e.betweenCaptures(() -> {
            if (e.closed) {
                return;
            }
            Set<String> gone = new HashSet<>();
            if (!old) {
                remove.forEach(p -> marksOf(p).forEach(r -> gone.add(ApiIndex.id(r))));
            }
            patterns.removeAll(remove);
            add.stream().filter(p -> !patterns.contains(p)).forEach(patterns::add);
            if (old) {
                n[0] = regroup();
                return;
            }
            patterns.forEach(p -> marksOf(p).forEach(r -> gone.remove(ApiIndex.id(r))));
            List<ApiMatch.Rule> next = new ArrayList<>(index.rules());
            next.removeIf(r -> gone.contains(ApiIndex.id(r)));
            for (String p : add) {
                for (ApiMatch.Rule r : marksOf(p)) {
                    Set<String> yes = new TreeSet<>(r.yes());
                    yes.removeIf(v -> ApiMatch.routeWord(v) > 0);
                    next.stream().filter(x -> ApiIndex.id(x).equals(ApiIndex.id(r))).forEach(x -> yes.removeAll(x.keep()));
                    ApiMarks.join(next, new ApiMatch.Rule(r.host(), r.prefix(), r.name(), r.pieces(), yes, r.keep(), r.next(), r.all()));
                }
            }
            index.setRules(next);
            n[0] = all();
            e.markState();
        });
        return n[0];
    }

    /** One mark per variable of the pattern, with the values seen there: a value nobody has seen is asked about. */
    List<ApiMatch.Rule> marksOf(String pattern) {
        String tpl = pattern.substring(pattern.indexOf(' ') + 1);
        String[] want = Text.stripQuery(tpl).split("/", -1);
        List<String[]> paths = new ArrayList<>();
        for (ApiGroup g : e.allGroups()) {
            Set<String> all = new LinkedHashSet<>(List.of(g.path()));
            g.calls().forEach(c -> all.add(c.path()));
            for (String p : all) {
                String[] have = ApiIndex.clean(p).split("/", -1);
                if (fits(want, have)) {
                    paths.add(have);
                }
            }
        }
        List<ApiMatch.Rule> out = new ArrayList<>();
        StringBuilder at = new StringBuilder();
        for (int i = 1; i < want.length; i++) {
            int a = want[i].indexOf('{'), z = want[i].lastIndexOf('}');
            if (a >= 0 && z > a) {
                Set<String> yes = new TreeSet<>();
                int no = i;
                paths.forEach(p -> yes.add(ApiMatch.decode(p[no])));
                String next = i + 1 >= want.length ? "$" : want[i + 1].contains("{") ? "{}" : want[i + 1];
                out.add(new ApiMatch.Rule("*", at.toString(), want[i].substring(a + 1, z), List.of(want[i].substring(0, a), want[i].substring(z + 1)),
                        yes, Set.of(), next.equals("{}") ? Set.of("*") : Set.of(next), false));
            }
            at.append('/').append(want[i]);
        }
        return out;
    }

    private static boolean fits(String[] want, String[] have) {
        if (want.length != have.length) {
            return false;
        }
        for (int i = 0; i < want.length; i++) {
            int a = want[i].indexOf('{'), z = want[i].lastIndexOf('}');
            boolean ok = a >= 0 && z > a ? have[i].length() > want[i].length() - (z - a + 1) && have[i].startsWith(want[i].substring(0, a))
                    && have[i].endsWith(want[i].substring(z + 1)) : want[i].equals(have[i]);
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /**
     * V_10.4: works out "same API" again for every line after the Excel list, a placeholder or a pattern changed, and which row
     * each belongs to. On the EDT it only starts that and returns 0.
     */
    public int regroup() {
        canonCache.clear();
        int[] n = new int[1];
        Runnable job = () -> {
            canonCache.clear();                              // what another thread was still working out from the list of before
            if (!old) {
                index.unlist();
                index.list(listed(e.allGroups()));
            }
            n[0] = all();
            e.allGroups().forEach(g -> e.target(g, g.service() == null ? null : row(g.method(), g.path(), g.service())));
        };
        if (!java.awt.EventQueue.isDispatchThread()) {
            e.betweenCaptures(job);
        } else if (!e.closed) {
            // the rows can be shown at once; which lines are one API takes longer
            e.allGroups().forEach(g -> e.target(g, e.targetMatch(g.method(), g.path(), g.host())));
            e.captureExec.execute(() -> e.safely(job));
        }
        return n[0];
    }

    void forgetCache() {
        canonCache.clear();
    }

    // ------------------------------------------------------------------ why
    /** V_11.6 "Vì sao là API mới / trùng?": the key, the Excel row (or why none matched) and the captures. */
    public String explain(ApiGroup g) {
        if (g == null || g.service() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String key = key(g);
        TargetList list = e.targets();
        TargetEntry t = row(g.method(), g.path(), g.service());
        sb.append("Khóa \"cùng 1 API\": ").append(g.method()).append(" ").append(g.host())
                .append(g.service().port() == (g.service().secure() ? 443 : 80) ? "" : ":" + g.service().port())
                .append(" ").append(key.substring(key.lastIndexOf('|') + 1)).append("\n");
        if (t != null) {
            sb.append("Khớp dòng Excel ").append(t.line()).append(" (STT ").append(t.sttText()).append("): ")
                    .append(t.path()).append(", mọi request khớp dòng này trên host ").append(g.host())
                    .append(" là cùng 1 API.\n");
        } else if (list == null) {
            sb.append("Chưa tải file Excel chuẩn: ").append(old ? "gộp theo path, số / UUID tự thành {id}; ID dạng chữ cần mẫu \"Cùng 1 API\".\n"
                    : "số và mã tự gộp khi trả lời giống nhau; chữ thì JCrawl hỏi bạn.\n");
        } else {
            sb.append("Không khớp dòng Excel nào");
            TargetEntry near = e.targetMatch(g.method(), g.path(), g.host());
            TargetEntry other = list.match(g.method(), g.path(), true, null, true, TargetList.QueryMode.IGNORE);
            TargetEntry anyMethod = list.match("*", g.path(), true, null, true, TargetList.QueryMode.IGNORE);
            if (near != null) {
                sb.append(": dòng ").append(near.line()).append(" là ").append(near.path())
                        .append(", nhưng phần này giống tên một chức năng riêng");
            } else if (other != null && other.host() != null) {
                sb.append(": dòng ").append(other.line()).append(" chỉ dành cho host ").append(other.host());
            } else if (other != null) {
                sb.append(": dòng ").append(other.line()).append(" chỉ khớp khi bật \"cho phép tiền tố\" / ID là tham số");
            } else if (anyMethod != null) {
                sb.append(": dòng ").append(anyMethod.line()).append(" khác method (").append(anyMethod.methodLabel()).append(")");
            }
            sb.append(".\n");
        }
        if (g.calls().size() > 1) {
            sb.append("Đã gọi với ").append(g.calls().size() + g.moreCalls()).append(" giá trị khác nhau.\n");
        }
        List<ApiGroup> cps = e.copiesOf(g.bookKey()).stream().filter(c -> c.foldedInto() == 0).toList();
        ApiGroup o = e.originOf(g.bookKey());
        if (cps.size() > 1) {
            sb.append("Có ").append(cps.size()).append(" lần bắt chung khóa này; bản gốc là ")
                    .append(Text.apiLabel(o != null ? o.gid() : cps.get(0).gid())).append(".");
        } else {
            sb.append("Chưa có lần bắt nào khác cùng khóa.");
        }
        if (!key.equals(g.bookKey())) {
            sb.append("\nKhóa đã lưu khác khóa hiện tại (Excel / mẫu vừa đổi): bấm \"Gộp lại theo Excel\".");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ disk
    void write(Map<String, Object> m) {
        m.put("path_patterns", new ArrayList<Object>(patterns));
        if (old) {
            return;
        }
        m.put("api_identity", 2);
        List<Object> marks = new ArrayList<>();
        index.rules().forEach(r -> marks.add(ApiMarks.toMap(r)));
        m.put("api_marks", marks);
        m.put("api_data", new ArrayList<Object>(index.usefulData()));
        Set<Integer> l = look;
        if (l != null) {
            m.put("api_look", new ArrayList<Object>(l));
        }
    }

    private static List<String> texts(Map<String, Object> m, String key) {
        return Json.list(m, key).stream().map(String::valueOf).toList();
    }

    /** The workspace that was just opened. {@code fresh}: nothing was ever captured in it. */
    @SuppressWarnings("unchecked")
    void open(Map<String, Object> m, Collection<ApiGroup> loaded, boolean fresh) {
        int at = ++opened;
        canonCache.clear();
        patterns.clear();
        texts(m, "path_patterns").forEach(patterns::add);
        index.clear();
        asked = Set.of();
        look = null;
        old = !fresh && Json.num(m, "api_identity", 1) < 2 && !(loaded.isEmpty() && patterns.isEmpty())
                && loaded.stream().allMatch(g -> g.calls().isEmpty());
        if (old) {
            return;
        }
        List<ApiMatch.Rule> marks = new ArrayList<>();
        for (Object o : Json.list(m, "api_marks")) {
            if (o instanceof Map<?, ?> x) {
                marks.add(ApiMarks.fromMap((Map<String, Object>) x));
            }
        }
        look = !(m.get("api_look") instanceof List<?>) ? null : Json.list(m, "api_look").stream().filter(Number.class::isInstance).map(o -> ((Number) o).intValue()).collect(java.util.stream.Collectors.toUnmodifiableSet());
        index.setRules(marks);
        index.learn(texts(m, "api_data"));
        index.list(listed(loaded));
        for (ApiGroup g : loaded) {
            boolean byRow = e.targetMatch(g.method(), g.path(), g.host()) != null || g.bookKey() == null;
            for (CallSeen c : g.calls()) {
                index.restore(call(g, c), byRow ? c.id() : g.bookKey());
            }
            if (g.callOf(exact(g)) == null) {
                index.restore(new ApiMatch.Call(g.method(), ApiIndex.host(g.protocol(), g.host(), g.port()), g.path(), g.op(),
                        ApiMatch.Shape.NONE, Set.of(), Map.of()), byRow ? exact(g) : g.bookKey());
            }
        }
        if (!loaded.isEmpty()) {
            List<ApiGroup> all = List.copyOf(loaded);
            try {
                exec.execute(() -> read(all, at));
            } catch (RejectedExecutionException closing) {
                // the extension is being unloaded
            }
        }
    }

    /** What the replies on disk hold as data, and the look of those that were captured before V_16.14. */
    private void read(List<ApiGroup> all, int at) {
        Set<String> changed = new HashSet<>();
        boolean every = look != null;
        for (ApiGroup g : all) {
            if (at != opened || e.closed) {
                return;
            }
            if (g.bare()) {
                continue;                                    // its messages are on another computer, what they said came along
            }
            try {
                ApiMatch.Reply r = reply(Blob.bytesOf(g.origResponse()));
                index.learn(r.said());
                CallSeen c = g.callOf(exact(g));
                if (c == null || c.shape().equals(ApiMatch.Shape.NONE) && !r.shape().equals(ApiMatch.Shape.NONE)) {
                    String was = exact(g);
                    ApiMatch.Call x = describe(g, r);
                    if (!was.equals(exact(g))) {
                        index.drop(Set.of(was));
                        every = true;
                    }
                    changed.addAll(index.add(x, Set.of()).changed());
                }
            } catch (RuntimeException broken) {
                // a message that cannot be read says nothing
            }
        }
        if (every || !changed.isEmpty()) {
            boolean whole = every;
            try {
                e.captureExec.execute(() -> {
                    if (at == opened && !e.closed) {
                        e.safely(whole ? this::all : () -> follow(changed));
                    }
                });
            } catch (RejectedExecutionException closing) {
                return;
            }
        }
        news();
        later();
    }

    /** What the own messages of a line say, for one that does not know it yet: captured before V_16.14. */
    private ApiMatch.Call describe(ApiGroup g, ApiMatch.Reply r) {
        ApiMatch.Call c = call(g.method(), g.service(), g.path(), Blob.bytesOf(g.origRequest()), r);
        if (g.calls().isEmpty()) {
            g.setOp(c.op());
        }
        CallSeen s = seen(c, Blob.bytesOf(g.origResponse()));
        g.addCall(new CallSeen(s.id(), s.path(), s.op(), s.status(), s.shape(), s.echoes(), g.createdMillis(), g.callOf(s.id()) == null ? 1 : 0));
        e.touch(g);
        return c;
    }

    // ------------------------------------------------------------------ a workspace of before V_16.14
    /**
     * What the new way of comparing would do to the lines: {@code before} lines now, {@code after} then; {@code into}: line -> lines
     * that go into it; {@code apart}: captures that become an API of their own; {@code asks}: questions afterwards.
     */
    public record Preview(int before, int after, Map<ApiGroup, List<ApiGroup>> into, List<ApiGroup> apart, int asks) {
        public int folded() {
            return into.values().stream().mapToInt(List::size).sum();
        }
    }

    /** Reads every message: not on the EDT. Nothing is changed. */
    public Preview preview() {
        ApiIndex x = new ApiIndex();
        Map<ApiGroup, String> op = new LinkedHashMap<>();
        build(x, op);
        Map<String, List<ApiGroup>> now = new LinkedHashMap<>(), then = new LinkedHashMap<>();
        op.forEach((g, o) -> {
            if (!g.hidden()) {
                String host = ApiIndex.host(g.protocol(), g.host(), g.port());
                TargetEntry t = e.targetMatch(g.method(), g.path(), g.host());
                String own = x.keyOf(ApiIndex.exact(g.method(), host, g.path(), o));
                String[] segs = ApiIndex.template(own).split("/", -1);
                boolean fits = t != null && marks().variables(t, g.path()).stream().allMatch(i -> i + 1 < segs.length && segs[i + 1].contains("{"));
                String k = fits ? ApiIndex.key(g.method(), host, rowKeyPath(t), o) : own;
                now.computeIfAbsent(String.valueOf(g.bookKey()), n -> new ArrayList<>()).add(g);
                then.computeIfAbsent(String.valueOf(k), n -> new ArrayList<>()).add(g);
            }
        });
        Map<ApiGroup, List<ApiGroup>> into = new LinkedHashMap<>();
        Set<Integer> first = firsts();
        int before = (int) op.keySet().stream().filter(g -> !g.hidden()).count(), folded = 0;
        for (List<ApiGroup> l : then.values()) {
            ApiGroup o = best(l, first);
            List<ApiGroup> in = l.stream().filter(g -> g != o && plain(g, o)).toList();
            if (!in.isEmpty()) {
                into.put(o, in);
                folded += in.size();
            }
        }
        List<ApiGroup> apart = new ArrayList<>();
        for (List<ApiGroup> l : now.values()) {
            for (ApiGroup g : l.subList(1, l.size())) {
                if (then.values().stream().noneMatch(t -> t.contains(g) && t.contains(l.get(0)))) {
                    apart.add(g);
                }
            }
        }
        return new Preview(before, before - folded, into, apart, x.asks().size());
    }

    private void build(ApiIndex x, Map<ApiGroup, String> op) {
        List<ApiMatch.Rule> marks = new ArrayList<>();
        patterns.forEach(p -> marksOf(p).forEach(r -> ApiMarks.join(marks, r)));
        x.setRules(marks);
        x.list(listed(e.allGroups()));
        for (ApiGroup g : e.allGroups()) {
            if (g.service() == null) {
                continue;
            }
            ApiMatch.Reply r = reply(Blob.bytesOf(g.origResponse()));
            ApiMatch.Call c = g.bare() ? new ApiMatch.Call(g.method(), ApiIndex.host(g.protocol(), g.host(), g.port()), g.path(), g.op(),
                    ApiMatch.Shape.NONE, Set.of(), Map.of()) : call(g.method(), g.service(), g.path(), Blob.bytesOf(g.origRequest()), r);
            x.restore(c, ApiIndex.exact(c.method(), c.host(), c.path(), c.op()));
            x.learn(r.said());
            op.put(g, c.op());
        }
        for (int i = 0; i < 20 && x.unsettled(); i++) {
            x.settle();
        }
    }

    /** The user agreed: from now on the new way. Not on the EDT; the caller has made a copy of the workspace. */
    public int upgrade() {
        int[] n = new int[1];
        e.betweenCaptures(() -> n[0] = upgradeNow());
        return n[0];
    }

    private int upgradeNow() {
        synchronized (work) {
            if (!old) {
                return 0;
            }
            index.clear();
            Map<ApiGroup, String> op = new LinkedHashMap<>();
            build(index, op);
            op.forEach((g, o) -> {
                g.setOp(o);
                describe(g, reply(Blob.bytesOf(g.origResponse())));
            });
            leads = firsts();
            old = false;
            int n;
            try {
                n = follow(null);
                // captures that shared a line's key already, because of a pattern: one line per API from now on
                Map<String, List<ApiGroup>> by = new LinkedHashMap<>();
                e.groups().stream().filter(g -> g.bookKey() != null).forEach(g -> by.computeIfAbsent(g.bookKey(), k -> new ArrayList<>()).add(g));
                for (Map.Entry<String, List<ApiGroup>> l : by.entrySet()) {
                    ApiGroup o = e.originOf(l.getKey());
                    if (l.getValue().stream().anyMatch(g -> g != o && plain(g, o))) {
                        n += together(l.getKey());
                    }
                }
            } finally {
                leads = null;
            }
            e.renameKeys(k -> renamed(k));
            e.markState();
            news();
            e.log("Workspace đã dùng cách nhận diện API mới: " + n + " dòng gộp vào API có sẵn.", null);
            return n;
        }
    }

    /** A key written the old way for which nothing is captured any more (a remembered place, a deleted API). */
    private String renamed(String k) {
        String[] p = k.split("\\|", 3);
        int sep = p.length < 3 ? -1 : p[1].indexOf("://"), port = p.length < 3 ? -1 : p[1].lastIndexOf(':');
        if (sep < 0 || port <= sep) {
            return k;
        }
        try {
            Service s = new Service(p[1].substring(sep + 3, port), Integer.parseInt(p[1].substring(port + 1)), p[1].startsWith("https"));
            return p[2].contains("{") ? k : key(p[0], s, p[2], (String) null);
        } catch (NumberFormatException odd) {
            return k;
        }
    }

    /** How lines are compared: shown in the diagnostics. */
    String state() {
        Config c = e.config;
        return (old ? "cách cũ" : "cách mới, " + index.rules().size() + " mẫu, " + index.asks().size() + " câu hỏi")
                + (c.dedupNormalizeIds ? ", số và UUID luôn là {id}" : "");
    }
}
