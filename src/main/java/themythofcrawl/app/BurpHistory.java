package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;
import themythofcrawl.rolereq.CrawlRoleDetector;

/**
 * V_16.14: what the browser called, as Burp's Proxy history has it, looked up for one API at a time. Read once on a thread of its own
 * into a small table, afterwards only the rows that are new; the messages themselves only for a row the user picked. Nothing here
 * sends anything to the site.
 */
public final class BurpHistory {
    /** Source of an API that was added from here. It is never sent by itself, whatever "Gửi vai trò" says. */
    public static final String SOURCE = "Burp history";
    /** Response header the Proxy gate adds for JCrawl's own capture handler; the site never sent it. */
    private static final String RELAYED = "X-JCrawl-Sent";
    /** How long the reply may take at most for a row and a capture to be the same call. */
    private static final long SAME_MS = 120_000;
    private static final int NEAR_MAX = 500;
    /** Replies read for one address nobody captured, their size, and how many of their values are kept. */
    private static final int REPLIES = 3, REPLY_MAX = 512 * 1024, SAID_MAX = 100_000;

    public enum State { WAITING, READY, NONE, FAILED }

    /** One request of the browser. {@code who}: the account it was sent with. {@code status} 0 = no reply of the site. */
    public record Call(int id, long timeMs, Service service, String method, String path, String op, int status, int length, String type,
                       String who, boolean held, boolean relayed) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    public enum Kind { SAME, METHOD, NEAR, OTHER }

    /**
     * One row of the table of an API.
     *
     * @param at    pieces of the path to mark: the variables of the API, or for {@link Kind#NEAR} what differs
     * @param gid   the line of JCrawl it belongs to, 0 = none
     * @param shown the exchange itself when it is not a row of the history (sent by JCrawl, or the history was cleared)
     * @param now   the API uses this one
     */
    public record Line(Call call, Kind kind, Set<Integer> at, int gid, Exchange shown, boolean now) {
    }

    /** What the history has about one API. {@code same} starts with what is in use when the history does not have it. */
    public record Found(int gid, List<Line> same, List<Line> method, List<Line> near) {
        /** Requests of the browser for this API. */
        public int times() {
            return (int) same.stream().filter(l -> l.shown() == null).count();
        }
    }

    /** {@code address}: see {@link ApiIndex#exact}. */
    record Row(Call call, String address, SameApi.Place place) {
    }

    /** A call to an address that was not captured, and how many of its replies were looked at. */
    private record Loose(ApiMatch.Call call, int read) {
    }

    private final Engine e;
    private final SameApi same;
    private final ExecutorService exec = Executors.newSingleThreadExecutor(Engine.daemon("JCrawl-history"));
    private final AtomicBoolean busy = new AtomicBoolean();
    private final List<Runnable> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Burp's number -> row. Only the reading thread writes. */
    private final TreeMap<Integer, Row> rows = new TreeMap<>();
    private List<Object> stamp;
    private List<String> accounts;
    /** Only for the reading thread: what is known of addresses that were not captured, on hosts JCrawl has something of. */
    private final Map<String, Loose> loose = new HashMap<>();
    private final Set<String> said = new HashSet<>();
    private boolean moreKnown;
    /** The same for the others: address -> call, and the values in its path that a reply showed as data. */
    private volatile Map<String, ApiMatch.Call> uncaptured = Map.of();
    private volatile Set<String> shown = Set.of();
    /** Hosts whose replies are looked at although nothing of them was captured, by {@link Service#hostLabel}. */
    private volatile Set<String> hosts = Set.of();
    private volatile int turn;

    private volatile Map<String, Integer> times = Map.of();
    private volatile State state = State.WAITING;
    private volatile String error = "";
    private volatile int total;
    private volatile int looked;
    private volatile long readAt;
    private volatile long nextAt;
    private volatile boolean closed;
    private volatile boolean afresh;

    public BurpHistory(Engine e) {
        this.e = e;
        this.same = e.sameApi();
    }

    public void close() {
        closed = true;
        exec.shutdownNow();
        try {
            exec.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------ quick answers, any thread
    public State state() {
        return state;
    }

    /** Why it could not be read. */
    public String error() {
        return error;
    }

    /** Requests in the history of this Burp project. */
    public int total() {
        return total;
    }

    /** Requests looked at since the reading that runs now began, or in the last one. */
    public int looked() {
        return looked;
    }

    /** When it was read last, 0 = never. */
    public long readAt() {
        return readAt;
    }

    /** How often the browser called this API, -1 = not known (not read yet, or the history of this project is empty). */
    public int times(ApiGroup g) {
        String k = g.bookKey();
        return state != State.READY || total == 0 || k == null ? -1 : times.getOrDefault(k, 0);
    }

    /** Told after something changed, on the reading thread. */
    public void onChange(Runnable r) {
        listeners.add(r);
    }

    // ------------------------------------------------------------------ reading
    /** Looks for new rows when the last look is some time ago. Quick: for the timer of whoever shows something. */
    public void poke() {
        if (System.currentTimeMillis() >= nextAt) {
            look();
        }
    }

    /**
     * V_16.16: on these hosts the history is compared as a whole, so what the site answered there is looked at too: it tells which
     * addresses are one API. The next look reads what is missing.
     */
    public void compares(Collection<String> labels) {
        Set<String> now = new HashSet<>();
        labels.forEach(h -> now.add(h.toLowerCase(Locale.ROOT)));
        if (!hosts.containsAll(now)) {
            nextAt = 0;
        }
        hosts = Set.copyOf(now);
    }

    /** Goes up when the rows, or the API of one of them, are others. */
    int turn() {
        return turn;
    }

    List<Row> rows() {
        synchronized (rows) {
            return new ArrayList<>(rows.values());
        }
    }

    /** Calls that were not captured, with what the site answered, by address; and the values replies showed. */
    Map<String, ApiMatch.Call> uncaptured() {
        return uncaptured;
    }

    Set<String> shownValues() {
        return shown;
    }

    /** Everything again, now. */
    public void again() {
        afresh = true;
        look();
    }

    /** Something was replaced here: looks at once, but reads only what is new. */
    public void soon() {
        nextAt = 0;
        look();
    }

    private void look() {
        if (closed || !busy.compareAndSet(false, true)) {
            return;
        }
        try {
            exec.execute(() -> {
                try {
                    read();
                } finally {
                    busy.set(false);
                }
                if (afresh) {
                    look();
                }
            });
        } catch (RejectedExecutionException closing) {
            busy.set(false);
        }
    }

    /** Waits for what was asked so far. Not on the EDT. */
    public void await() {
        try {
            exec.submit(() -> { }).get(120, TimeUnit.SECONDS);
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | RejectedExecutionException x) {
            throw new IllegalStateException("Chưa đọc xong history của Burp", x);
        }
    }

    private void read() {
        long t0 = System.currentTimeMillis();
        boolean changed = false;
        try {
            List<Role> roles = List.copyOf(e.roles().all());
            List<String> names = roles.stream().map(r -> r.name() + r.enabled()).toList();
            boolean all = afresh || !names.equals(accounts);
            afresh = false;
            accounts = names;
            Map<Integer, Row> known = new HashMap<>();
            if (all) {
                loose.clear();
                said.clear();
            } else {
                synchronized (rows) {
                    known.putAll(rows);
                }
            }
            Set<Integer> there = new HashSet<>();
            looked = 0;
            Map<Integer, Row> fresh = new TreeMap<>();
            Map<String, String> words = new HashMap<>();
            boolean has = e.bridge.readHistory(new Bridge.HistoryReader() {
                @Override
                public boolean want(int id) {
                    if (closed) {
                        return false;
                    }
                    there.add(id);
                    looked = there.size();
                    Row r = known.get(id);
                    return r == null || r.call.status == 0 && !r.call.held       // its reply may have come since
                            || wanted(r.call, r.address);
                }

                @Override
                public void row(Bridge.Past p) {
                    ApiMatch.Call c = SameApi.call(p.method(), p.service(), p.path(), p.request(), ApiMatch.Reply.NONE);
                    Row had = known.get(p.id()), now = new Row(call(p, one(words, c.op()), roles, words), one(words, ApiIndex.exact(c.method(), c.host(), c.path(), c.op())), null);
                    if (had == null || !now.call.equals(had.call)) {
                        fresh.put(p.id(), now);
                    }
                    look(p, now);
                }
            });
            if (closed) {
                return;
            }
            if (!has) {
                changed = state != State.NONE;
                state = State.NONE;
                synchronized (rows) {
                    rows.clear();
                }
                times = Map.of();
                total = 0;
                turn++;
                return;
            }
            changed = arrange(all, there, fresh) || state != State.READY;
            state = State.READY;
            readAt = System.currentTimeMillis();
        } catch (RuntimeException x) {
            changed = true;
            error = String.valueOf(x.getMessage() == null ? x : x.getMessage());
            state = State.FAILED;
            e.log("Không đọc được history của Burp: " + x, null);
        } finally {
            long now = System.currentTimeMillis();
            nextAt = now + Math.max(4_000, 40 * (now - t0));
            if (changed && !closed) {
                listeners.forEach(Runnable::run);
            }
        }
    }

    /** The reply of this row says something about an address nobody captured. */
    private boolean wanted(Call c, String address) {
        if (c.status == 0 || same.old()) {
            return false;
        }
        Loose l = loose.get(address);
        if (l != null && (l.read >= REPLIES || !l.call.shape().equals(ApiMatch.Shape.NONE))) {
            return false;
        }
        String host = ApiIndex.host(c.service.protocol(), c.service.host(), c.service.port());
        return (same.index().knows(host) || hosts.contains(c.service.hostLabel().toLowerCase(Locale.ROOT))) && !same.index().has(host, address);
    }

    private void look(Bridge.Past p, Row r) {
        if (!wanted(r.call, r.address)) {
            return;
        }
        byte[] resp = r.call.length > REPLY_MAX ? null : p.reply().get();
        ApiMatch.Reply says = resp == null ? ApiMatch.Reply.NONE : SameApi.reply(resp);
        ApiMatch.Call c = SameApi.call(p.method(), p.service(), p.path(), p.request(), says);
        Loose had = loose.get(r.address);
        loose.put(r.address, new Loose(had != null && says.shape().equals(ApiMatch.Shape.NONE) ? had.call : c, had == null ? 1 : had.read + 1));
        if (said.size() < SAID_MAX) {
            said.addAll(says.said());
        }
        moreKnown = true;
    }

    private Call call(Bridge.Past p, String op, List<Role> roles, Map<String, String> words) {
        String who = CrawlRoleDetector.detect(p.request(), roles);
        return new Call(p.id(), p.timeMs(), p.service(), one(words, p.method()), p.path(), op, p.held() ? 0 : p.status(), p.length(),
                one(words, Text.nz(p.type())), one(words, who == null ? Engine.CRAWL_ACCOUNT : who), p.held(), p.relayed());
    }

    private static String one(Map<String, String> words, String s) {
        String had = words.putIfAbsent(s, s);
        return had == null ? s : had;
    }

    /** Takes over what was read and gives every row its API. True when something is not as it was. */
    private boolean arrange(boolean all, Set<Integer> there, Map<Integer, Row> fresh) {
        List<Object> now = same.stamp();
        boolean other = all || moreKnown || !now.equals(stamp);
        Map<Integer, Row> next = new HashMap<>();
        Map<String, SameApi.Place> places = new HashMap<>();
        List<Row> old;
        synchronized (rows) {
            old = all ? List.of() : List.copyOf(rows.values());
        }
        for (Row r : old) {
            if (there.contains(r.call.id) && !fresh.containsKey(r.call.id)) {
                next.put(r.call.id, r);
                places.put(r.address, r.place);
            }
        }
        next.putAll(fresh);
        boolean changed = other || !fresh.isEmpty() || next.size() != old.size();
        if (!changed) {
            return false;
        }
        Map<String, SameApi.Asked> ask = new HashMap<>();
        for (Row r : next.values()) {
            if (other || !places.containsKey(r.address)) {
                ask.computeIfAbsent(r.address, k -> new SameApi.Asked(k, r.call.method, r.call.service, r.call.path, r.call.op));
            }
        }
        if (other) {
            Set<String> used = new HashSet<>();
            next.values().forEach(r -> used.add(r.address));
            loose.keySet().retainAll(used);
        }
        Map<String, ApiMatch.Call> more = new HashMap<>();
        loose.forEach((id, l) -> {
            if (!same.index().has(l.call.host(), id)) {
                more.put(id, l.call);
            }
        });
        SameApi.Wide wide = ask.isEmpty() ? null : same.wide(more.values(), said);
        ask.forEach((id, a) -> places.put(id, wide.place(a)));
        next.replaceAll((id, r) -> new Row(r.call, r.address, places.get(r.address)));
        Set<String> values = new HashSet<>();
        more.values().forEach(c -> ApiMatch.segments(c.path()).stream().filter(said::contains).forEach(values::add));
        uncaptured = more;
        shown = values;
        moreKnown = false;
        Map<String, Integer> n = new HashMap<>();
        next.values().forEach(r -> n.merge(r.place.key(), 1, Integer::sum));
        synchronized (rows) {
            rows.clear();
            rows.putAll(next);
        }
        stamp = now;
        times = Map.copyOf(n);
        total = next.size();
        turn++;
        return true;
    }


    // ------------------------------------------------------------------ one API, not on the EDT
    public Found of(ApiGroup g) {
        List<Row> all;
        synchronized (rows) {
            all = new ArrayList<>(rows.values());
        }
        all.sort(Comparator.comparingLong((Row r) -> r.call.timeMs).thenComparingInt(r -> r.call.id).reversed());
        SameApi.Place mineNow = same.place(g.method(), g.service(), g.path(), g.op());
        String key = g.bookKey() == null ? mineNow.key() : g.bookKey();
        SameApi.Place own = all.stream().map(Row::place).filter(p -> p.key().equals(key)).findFirst().orElse(mineNow);
        String exact = SameApi.exact(g);       // its own address is in it also right after it changed, before the next look
        List<String> mine = pieces(own.template()), plain = pieces(ActionEngine.normalizePathTemplate(own.template()));
        Set<Integer> marked = variables(mine);
        Map<String, Set<Integer>> apart = new HashMap<>();
        Exchange x = g.exchange();
        Row current = all.stream().filter(r -> is(r.call, x)).min(Comparator.comparingLong(r -> Math.abs(r.call.timeMs - x.timeMs()))).orElse(null);

        List<Line> right = new ArrayList<>(), method = new ArrayList<>(), near = new ArrayList<>();
        Map<String, Integer> gids = new HashMap<>();
        for (Row r : all) {
            Call c = r.call;
            if (r.place.key().equals(key) || r.address.equals(exact)) {
                right.add(new Line(c, Kind.SAME, marked, g.gid(), null, r == current));
            } else if (r.place.host().equals(own.host())) {
                if (r.place.template().equals(own.template())) {
                    method.add(new Line(c, Kind.METHOD, marked, gid(r.place.key(), gids), null, false));
                } else if (c.method.equalsIgnoreCase(g.method())) {
                    Set<Integer> at = apart.computeIfAbsent(r.place.template(), t -> {
                        // a number on one side and {id} on the other is no difference worth a look, unless it is the only one
                        List<String> other = pieces(ActionEngine.normalizePathTemplate(t));
                        return other.equals(plain) ? differs(mine, pieces(t)) : differs(plain, other);
                    });
                    if (!at.isEmpty() && c.op.equals(Text.nz(g.op()))) {
                        near.add(new Line(c, Kind.NEAR, at, gid(r.place.key(), gids), null, false));
                    }
                }
            }
        }
        String type = current == null ? "" : current.call.type;
        near.sort(Comparator.comparingInt((Line l) -> l.at.size()).thenComparing(l -> !l.call.type.equals(type)));     // newest first among equals
        RoleResult r = g.origResult();
        if (r.responseBlob() != null && r.status() != null) {        // the crawl account's answer of a send, next to the one that is kept
            Exchange sent = new Exchange(g.service(), g.method(), g.path(), r.sentRequest() != null ? r.sentRequest() : g.origRequest(),
                    r.responseBlob(), r.status(), r.length(), r.at(), null);
            right.add(0, new Line(own(sent, g), Kind.SAME, marked, g.gid(), sent, false));
        }
        if (current == null && x != null && x.response() != null) {
            right.add(0, new Line(own(x, g), Kind.SAME, marked, g.gid(), x, true));
        }
        return new Found(g.gid(), List.copyOf(right), List.copyOf(method), List.copyOf(near.size() > NEAR_MAX ? near.subList(0, NEAR_MAX) : near));
    }

    /** Free search over everything, newest first: every word has to be somewhere in "METHOD host/path status account". */
    public List<Line> find(String text, int max) {
        String[] words = Text.nz(text).toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Row> all;
        synchronized (rows) {
            all = new ArrayList<>(rows.values());
        }
        all.sort(Comparator.comparingLong((Row r) -> r.call.timeMs).thenComparingInt(r -> r.call.id).reversed());
        List<Line> out = new ArrayList<>();
        Map<String, Integer> gids = new HashMap<>();
        for (Row r : all) {
            Call c = r.call;
            String in = (c.method + " " + c.service.hostLabel() + c.path + " " + c.status + " " + c.op + " " + c.who).toLowerCase(Locale.ROOT);
            if (java.util.Arrays.stream(words).allMatch(in::contains)) {
                out.add(new Line(c, Kind.OTHER, variables(pieces(r.place.template())), gid(r.place.key(), gids), null, false));
                if (out.size() >= max) {
                    break;
                }
            }
        }
        return out;
    }

    private int gid(String key, Map<String, Integer> gids) {
        return gids.computeIfAbsent(key, k -> {
            ApiGroup o = e.copiesOf(k).stream().map(same::lineOf).filter(x -> !x.hidden()).min(Comparator.comparingInt(ApiGroup::dupNo)).orElse(null);
            return o == null ? 0 : o.gid();
        });
    }

    private static Call own(Exchange x, ApiGroup g) {
        return new Call(-1, x.timeMs(), x.service(), Text.nz(x.method()), Text.nz(x.path()), Text.nz(g.op()), x.status() == null ? 0 : x.status(),
                x.length() == null ? 0 : x.length(), "", x.by() == null ? Engine.CRAWL_ACCOUNT : x.by(), false, false);
    }

    private static boolean is(Call c, Exchange x) {
        return x != null && x.response() != null && c.method.equalsIgnoreCase(x.method()) && c.path.equals(x.path()) && c.service.equals(x.service())
                && x.status() != null && c.status == x.status() && x.length() != null && c.length == x.length()
                && (x.timeMs() == 0 || Math.abs(c.timeMs - x.timeMs()) <= SAME_MS);
    }

    static List<String> pieces(String path) {
        return ApiMatch.segments(path);
    }

    private static Set<Integer> variables(List<String> t) {
        Set<Integer> out = new TreeSet<>();
        for (int i = 0; i < t.size(); i++) {
            if (t.get(i).contains("{")) {
                out.add(i);
            }
        }
        return out;
    }

    /** The one or two pieces that differ, empty = too different to be worth a look. More than half has to be the same. */
    static Set<Integer> differs(List<String> a, List<String> b) {
        if (a.size() != b.size()) {
            return Set.of();
        }
        Set<Integer> out = new TreeSet<>();
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).equals(b.get(i))) {
                out.add(i);
            }
        }
        return out.size() > 2 || out.size() * 2 >= a.size() ? Set.of() : out;
    }

    // ------------------------------------------------------------------ the messages of one row, not on the EDT
    /** The exchange of a row, null = Burp does not have it any more, or the site never answered it. */
    public Exchange whole(Line l) {
        if (l.shown != null) {
            return l.shown;
        }
        return exchange(l.call, e.bridge.historyRow(l.call.id));
    }

    /** What the site answered to this row, null = it never did, or the row is gone. */
    static Exchange exchange(Call c, Bridge.Whole w) {
        if (w == null || w.request() == null || w.response() == null || c.held) {
            return null;
        }
        byte[] resp = HttpBytes.header(w.response(), RELAYED) == null ? w.response() : HttpBytes.withoutHeader(w.response(), RELAYED);
        String[] rl = Text.requestLine(w.request());
        Integer st = HttpBytes.statusCode(resp);
        return new Exchange(w.service(), rl == null ? c.method : rl[0], rl == null ? c.path : rl[1], Blob.of(w.request()), Blob.of(resp), st,
                HttpBytes.bodyLength(resp), w.timeMs(), null);
    }

    /** The request alone, also of a row that got no reply. */
    public byte[] request(Line l) {
        if (l.shown != null) {
            return Blob.bytesOf(l.shown.request());
        }
        Bridge.Whole w = e.bridge.historyRow(l.call.id);
        return w == null ? null : w.request();
    }

    /**
     * "Dùng bản này": the row becomes what the API holds, or the result of one account ({@code row}). What was there goes to "Bản cũ".
     * Bugs, questions, branch and number stay. False = the row is gone.
     */
    public boolean use(ApiGroup g, RoleResult row, Line l) {
        Exchange x = whole(l);
        if (x == null) {
            return false;
        }
        if (row != null && !row.original()) {
            x = new Exchange(x.service(), x.method(), x.path(), x.request(), x.response(), x.status(), x.length(), x.timeMs(), row.roleKey());
        }
        return put(g, row, x, more(g, l), l.shown != null ? "Thay bằng bản " + x.status() + " đã gửi lại" : "Thay từ Burp history #" + l.call.id);
    }

    /** V_16.15: the same with a message picked in Burp itself; when it is a row of the history, that row is what is used. */
    public boolean use(ApiGroup g, RoleResult row, Exchange x) {
        List<Row> all;
        synchronized (rows) {
            all = new ArrayList<>(rows.values());
        }
        Row r = all.stream().filter(o -> is(o.call, x)).min(Comparator.comparingLong(o -> Math.abs(o.call.timeMs - x.timeMs()))).orElse(null);
        if (r != null) {
            boolean mine = r.place.key().equals(g.bookKey()) || r.address.equals(SameApi.exact(g));
            Line l = new Line(r.call, mine ? Kind.SAME : Kind.OTHER, Set.of(), 0, null, false);
            Exchange there = whole(l);
            if (there != null && java.util.Arrays.equals(Blob.bytesOf(there.request()), Blob.bytesOf(x.request()))) {
                return use(g, row, l);
            }
        }
        Exchange put = row == null || row.original() ? x : new Exchange(x.service(), x.method(), x.path(), x.request(), x.response(), x.status(), x.length(),
                x.timeMs(), row.roleKey());
        return put(g, row, put, List.of(), "Thay bằng bản chọn trong Burp");
    }

    private boolean put(ApiGroup g, RoleResult row, Exchange x, List<themythofcrawl.model.CallSeen> more, String from) {
        if (!more.isEmpty()) {
            same.learn(g, more, shown);
        }
        if (!e.useExchange(g, row, x, from)) {
            return false;
        }
        e.log(from + " (" + x.status() + ") cho " + Text.apiLabel(g.gid()) + (row == null || row.original() ? "" : " của " + row.roleName())
                + ", không gửi gì.", g.gid());
        nextAt = 0;
        return true;
    }

    /** The row was never captured but belongs to the API: the line gets it, and the calls that prove it. */
    private List<themythofcrawl.model.CallSeen> more(ApiGroup g, Line l) {
        ApiMatch.Call own = l.kind != Kind.SAME ? null : uncaptured.get(ApiIndex.exact(l.call.method, ApiIndex.host(l.call.service.protocol(),
                l.call.service.host(), l.call.service.port()), l.call.path, l.call.op));
        if (own == null) {
            return List.of();
        }
        Map<String, themythofcrawl.model.CallSeen> out = new java.util.LinkedHashMap<>();
        List<Row> all;
        synchronized (rows) {
            all = new ArrayList<>(rows.values());
        }
        all.sort(Comparator.comparing((Row r) -> r.call.id != l.call.id));
        for (Row r : all) {
            ApiMatch.Call c = uncaptured.get(r.address);
            if (c != null && r.place.key().equals(g.bookKey()) && out.size() < ApiGroup.MAX_CALLS / 2) {
                out.merge(r.address, new themythofcrawl.model.CallSeen(r.address, Text.stripQuery(r.call.path), r.call.op, r.call.status, c.shape(),
                        Set.copyOf(c.echoes()), r.call.timeMs, 1), themythofcrawl.model.CallSeen::again);
            }
        }
        return List.copyOf(out.values());
    }

    /** "Thêm làm API riêng": a line for a call that JCrawl did not capture. Null = the row is gone. Never sends. */
    public ApiGroup add(Line l, int branchId) {
        byte[] req = request(l);
        if (req == null || req.length == 0) {
            return null;
        }
        Exchange x = whole(l);
        Service s = l.call.service;
        ApiGroup[] out = new ApiGroup[1];
        e.betweenCaptures(() -> out[0] = e.process(new Engine.Message(s, req, x == null ? null : Blob.bytesOf(x.response()),
                s.protocol() + "://" + s.hostLabel() + l.call.path), SOURCE, false, branchId, l.call.timeMs, false));
        nextAt = 0;
        return out[0];
    }

    /** The calls of these rows, for "Là cùng API này": see {@link Marking#draft(Marking.Where, Collection)}. */
    public List<ApiMatch.Call> calls(Collection<Line> ls) {
        Map<String, ApiMatch.Call> out = new java.util.LinkedHashMap<>();
        for (Line l : ls) {
            Call c = l.call;
            String host = ApiIndex.host(c.service.protocol(), c.service.host(), c.service.port());
            ApiMatch.Call known = uncaptured.get(ApiIndex.exact(c.method, host, c.path, c.op));
            out.putIfAbsent(ApiIndex.clean(c.path), known != null ? known : new ApiMatch.Call(c.method, host, c.path, c.op, ApiMatch.Shape.NONE, Set.of(), Map.of()));
        }
        return new ArrayList<>(out.values());
    }
}
