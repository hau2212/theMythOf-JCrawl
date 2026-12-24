package themythofcrawl.app;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.ToIntFunction;

import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Decisions;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.Decisions.Mark;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.16 "Đối chiếu": Burp's history, the workspace and the tracking server side by side. Every API of the chosen hosts is in exactly one
 * group, so the numbers of the groups add up to all of them; what cannot be told apart yet is a question and never counted as missing.
 * Only reads; what the user decides goes to {@link Decisions}, {@link Adopt} and {@link Marking}. Slow: not on the EDT.
 */
public final class Compare {
    public enum Group { HISTORY, PUSH, SERVER, UNSURE, SAME, LATER, IGNORED }

    /** Where an API goes when nothing tells better. */
    public static final String NOWHERE = "Từ history (chưa xếp)";
    public static final String HIDDEN = "Đã ẩn trong extension";
    /** Copies of one API that can be chosen from. */
    static final int COPIES = 5;

    /** One line of the tracking server. {@code item}: what the caller knows it by. */
    public record Remote(Object item, String method, Service service, String path, String name, String branch, String user, int status) {
    }

    /**
     * @param server null = the round is not known, nothing is said about it
     * @param sent   how often the round was read since this API was pushed, -1 = it was not pushed
     * @param seen   the last row of the history that was looked at; an API only later rows have is announced, not shown
     */
    public record Want(List<Remote> server, ToIntFunction<ApiGroup> sent, int seen) {
        public static final ToIntFunction<ApiGroup> NOTHING = g -> -1;
    }

    /** One API, or a question about several. */
    public static final class Entry {
        final String key;
        final String method;
        final String host;
        final String op;
        String template;
        final Set<String> addresses = new LinkedHashSet<>();
        final List<BurpHistory.Call> calls = new ArrayList<>();
        final List<ApiGroup> lines = new ArrayList<>();
        final List<Remote> remote = new ArrayList<>();
        final List<String> notes = new ArrayList<>();
        Service service;
        String path;
        Group group;
        List<BurpHistory.Call> copies = List.of();
        BurpHistory.Call best;
        TargetEntry listed;
        String branch = NOWHERE;
        String like = "";
        String why;
        boolean dir;
        String address;
        boolean released;
        final Set<String> decided = new TreeSet<>();
        int sent = -1;
        ApiMatch.Ask ask;
        List<Entry> members = List.of();
        /** The members and what is matched already at the same place: what the question is really about. */
        List<Entry> around = List.of();

        Entry(String key, Service service, String path) {
            this.key = key;
            this.method = key.substring(0, Math.max(0, key.indexOf('|')));
            this.template = Text.stripQuery(ApiIndex.template(key));
            this.op = ApiIndex.operation(key);
            this.service = service;
            this.host = label(service);
            this.path = path;
        }

        /** What stays the same when it is worked out again. */
        public String key() { return ask == null ? key : "? " + ask.host() + " " + ask.prefix() + " " + ask.pieces() + new TreeSet<>(ask.values()); }
        /** "" = a question about APIs of several methods. */
        public String method() { return around.stream().allMatch(m -> m.method.equals(method)) ? method : ""; }
        public List<String> methods() { return ask == null ? List.of(method) : around.stream().map(m -> m.method).distinct().sorted().toList(); }
        public String host() { return host; }
        public Service service() { return service; }
        /** With its variables. */
        public String template() {
            if (ask == null) {
                return template;
            }
            List<String> behind = around.stream().map(this::tail).distinct().toList();
            return ask.prefix() + "/" + (ask.var().isEmpty() ? "{?}" : ask.var()) + (behind.size() == 1 ? behind.get(0) : "/...");
        }

        /** What stands behind the place the question is about. */
        private String tail(Entry m) {
            List<String> t = pieces(m.template);
            int at = depth(ask.prefix()) + 1;
            return t.size() <= at ? "" : "/" + String.join("/", t.subList(at, t.size()));
        }

        /** "DELETE /api/orders/{?}/items": the APIs a question is about, were its values one. */
        public List<String> forms() {
            return ask == null ? List.of() : around.stream().map(m -> m.method + " " + ask.prefix() + "/{?}" + tail(m)).distinct().sorted().toList();
        }

        /** What the address is asked to do, "" for most. */
        public String op() { return op; }
        /** One real address of it. */
        public String path() { return path; }
        public Group group() { return group; }
        /** How often the browser called it. */
        public int times() { return calls.size(); }
        /** Newest first. */
        public List<BurpHistory.Call> calls() { return calls; }
        /** The few worth choosing from, the one that is used by itself first. */
        public List<BurpHistory.Call> copies() { return copies; }
        /** The newest 2xx, else the newest with a reply, else the newest. Null = the history does not have it. */
        public BurpHistory.Call best() { return best; }
        /** Its line in the workspace, null = none. */
        public ApiGroup line() { return lines.stream().filter(g -> !g.hidden()).findFirst().orElse(lines.isEmpty() ? null : lines.get(0)); }
        public List<Remote> remote() { return remote; }
        /** Its row of the Excel list, or null. */
        public TargetEntry listed() { return listed; }
        /** "Cùng đường dẫn với GET, DELETE"... */
        public List<String> notes() { return notes; }
        /** The branch it would go to, and the API that says so ("" = no API like it). */
        public String branch() { return branch; }
        public String like() { return like; }
        /** Why it is passed over; {@code dir}: because of its directory. */
        public String why() { return why; }
        public boolean byDir() { return dir; }
        /** It was put aside, then became one API with others the user has not decided on. */
        public boolean released() { return released; }
        /** How often the round was read since it was pushed, -1 = not pushed. */
        public int sent() { return sent; }
        /** Under what the decision about it is kept: addresses, or the directory. */
        public Set<String> decided() { return decided; }
        /** Address a new decision about it is kept by. */
        public String address() { return address; }
        public Set<String> addresses() { return addresses; }
        /** The question; the APIs that wait for it are {@link #members}. */
        public ApiMatch.Ask ask() { return ask; }
        public List<Entry> members() { return members; }
        public List<Entry> around() { return around; }
        /** The user has something to do. */
        public boolean todo() { return group.compareTo(Group.UNSURE) <= 0 && sent < 0; }
        public String url() { return service.protocol() + "://" + service.hostLabel() + path; }

        @Override
        public String toString() {
            return group + " " + key + (ask == null ? "" : " " + ask.values());
        }
    }

    /**
     * @param groups every group, also empty ones
     * @param apis   how many APIs there are; a question holds several
     * @param hosts  the hosts that count
     * @param known  how many hosts there are
     * @param fresh  hosts that turned up since the user chose
     * @param later  APIs only rows newer than {@link Want#seen} have
     * @param seen   the newest row of the history there is
     * @param chosen false = the hosts are a proposal
     */
    public record View(Map<Group, List<Entry>> groups, int apis, Set<String> hosts, int known, List<String> fresh, int later, int seen,
                       boolean chosen, boolean server, boolean history, int lines) {
        public int count(Group g) {
            return groups.get(g).size();
        }

        /** "Còn n việc". */
        public int todo() {
            int n = 0;
            for (List<Entry> l : groups.values()) {
                n += (int) l.stream().filter(Entry::todo).count();
            }
            return n;
        }

        /** Where {@code x} of an earlier look is now: a new line of the round may have given its path other variables. Null = nowhere. */
        public Entry now(Entry x) {
            Entry same = find(x.key());
            return same != null ? same : groups.values().stream().flatMap(List::stream).filter(e -> !Collections.disjoint(e.addresses, x.addresses)).findFirst().orElse(null);
        }

        public Entry find(String key) {
            return groups.values().stream().flatMap(List::stream).filter(e -> e.key().equals(key)).findFirst().orElse(null);
        }
    }

    /** One host of "Chọn host". {@code apis}: in the history. */
    public record Host(String name, boolean scope, int requests, int apis, boolean here, boolean server) {
    }

    private record Placed(List<Object> stamp, int turn, Object server, Set<String> hosts, SameApi.Wide wide, Map<String, SameApi.Place> of) {
    }

    private final Engine e;
    private final SameApi same;
    private final BurpHistory history;
    private Placed placed;

    public Compare(Engine e, BurpHistory history) {
        this.e = e;
        this.same = e.sameApi();
        this.history = history;
    }

    static String label(Service s) {
        return s.hostLabel().toLowerCase(Locale.ROOT);
    }

    private static String site(Service s) {
        return ApiIndex.host(s.protocol(), s.host(), s.port());
    }

    private boolean scope(Service s, String path) {
        return e.inBurpScope(s.protocol() + "://" + s.hostLabel() + path);
    }

    // ------------------------------------------------------------------ hosts
    /** Every host anything is known of, the busiest first. Asks for the scope once for each API. */
    public List<Host> hosts(List<Remote> server) {
        class Sum {
            boolean scope, here, there;
            int requests;
            final Set<String> apis = new HashSet<>();
        }
        Map<String, Sum> all = new TreeMap<>();
        for (BurpHistory.Row r : history.rows()) {
            Service s = r.call().service();
            Sum h = all.computeIfAbsent(label(s), k -> new Sum());
            h.requests++;
            if (h.apis.add(r.place().key()) && !h.scope) {
                h.scope = scope(s, r.call().path());
            }
        }
        for (ApiGroup g : e.groups()) {
            if (g.service() != null) {
                Sum h = all.computeIfAbsent(label(g.service()), k -> new Sum());
                h.here = true;
                h.scope |= !h.scope && scope(g.service(), g.path());
            }
        }
        for (Remote r : server == null ? List.<Remote>of() : server) {
            Sum h = all.computeIfAbsent(label(r.service), k -> new Sum());
            h.there = true;
            h.scope |= !h.scope && scope(r.service, r.path);
        }
        List<Host> out = new ArrayList<>();
        all.forEach((n, h) -> out.add(new Host(n, h.scope, h.requests, h.apis.size(), h.here, h.there)));
        out.sort(Comparator.comparing((Host h) -> !h.scope).thenComparing(h -> !h.here).thenComparing(h -> -h.requests).thenComparing(Host::name));
        return out;
    }

    /** What counts before the user chose: hosts of the workspace, of the round, and what the scope takes. */
    public Set<String> proposal(List<Remote> server) {
        Set<String> out = new TreeSet<>();
        hosts(server).stream().filter(h -> h.here || h.server || h.scope).forEach(h -> out.add(h.name));
        return out;
    }

    // ------------------------------------------------------------------ comparing
    public synchronized View look(Want w) {
        if (placed == null || !placed.stamp.equals(same.stamp())) {
            same.settleNow();                // a line is where its calls are
        }
        Decisions d = e.decisions();
        Look how = d.look();
        boolean chosen = d.chosen();
        Set<String> hosts = !chosen ? proposal(w.server) : how.byScope() ? null : d.picked();
        if (hosts == null) {
            Set<String> in = new TreeSet<>();
            hosts(w.server).stream().filter(Host::scope).forEach(h -> in.add(h.name));
            hosts = in;
        }
        history.compares(hosts);
        List<BurpHistory.Row> rows = history.rows();
        Set<String> there = new TreeSet<>();
        int newest = 0;
        for (BurpHistory.Row r : rows) {
            there.add(label(r.call().service()));
            newest = Math.max(newest, r.call().id());
        }
        List<Remote> server = w.server == null ? List.of() : w.server;
        List<ApiGroup> lines = new ArrayList<>();
        for (ApiGroup g : e.allGroups()) {
            if (g.service() != null) {
                there.add(label(g.service()));
                if (hosts.contains(label(g.service())) && g.foldedInto() == 0) {
                    lines.add(g);
                }
            }
        }
        server.forEach(r -> there.add(label(r.service)));
        List<String> fresh = chosen && !how.byScope() ? there.stream().filter(h -> !d.hosts().containsKey(h)).toList() : List.of();

        Map<String, Entry> all = new LinkedHashMap<>();
        Placed p = place(rows, lines, server, w.server, hosts);
        Map<String, Entry> at = lines(all, p, lines);
        history(all, at, p, rows, hosts, how, d.readBefore());
        remote(all, p, server, hosts);
        schemes(all);
        List<Entry> in = new ArrayList<>(new LinkedHashSet<>(all.values()));
        in.removeIf(x -> x.lines.isEmpty() && x.remote.isEmpty() && (!how.options() && (x.method.equals("OPTIONS") || x.method.equals("HEAD"))
                || !how.files() && x.calls.stream().allMatch(c -> e.isStaticPath(c.path()))));
        for (Entry x : in) {
            copies(x);
            x.listed = same.row(x.method, x.path, x.service);
        }
        in.removeIf(x -> how.byScope() && !scope(x.service, x.path) || how.listed() && x.listed == null);
        int before = in.size();
        in.removeIf(x -> x.lines.isEmpty() && x.remote.isEmpty() && x.calls.stream().allMatch(c -> c.id() > w.seen));
        int late = before - in.size();

        Map<Entry, Mark> aside = decided(all, in, p, d);
        List<Decisions.Form> dirs = List.copyOf(d.forms().values());
        for (Entry x : in) {
            sort(x, aside.get(x), dirs, w);
        }
        List<Entry> asked = questions(in, p);
        notes(in);
        suggest(in);
        Map<Group, List<Entry>> groups = new EnumMap<>(Group.class);
        for (Group g : Group.values()) {
            groups.put(g, new ArrayList<>());
        }
        in.forEach(x -> groups.get(x.group).add(x));
        groups.get(Group.UNSURE).addAll(asked);
        Comparator<Entry> order = Comparator.comparing(Entry::host).thenComparing(Entry::template).thenComparing(x -> x.op).thenComparing(x -> x.method);
        groups.values().forEach(l -> l.sort(order));
        groups.replaceAll((g, l) -> Collections.unmodifiableList(l));
        int apis = in.size() + asked.stream().mapToInt(a -> a.members.size()).sum();
        return new View(Collections.unmodifiableMap(groups), apis, Collections.unmodifiableSet(hosts), there.size(), fresh, late, newest, chosen, w.server != null,
                history.state() == BurpHistory.State.READY, (int) lines.stream().filter(g -> !g.hidden()).count());
    }

    /** Every address and its API, worked out once for the same history, marks, hosts and round. */
    private Placed place(List<BurpHistory.Row> rows, List<ApiGroup> lines, List<Remote> server, Object round, Set<String> hosts) {
        List<Object> stamp = same.stamp();
        int turn = history.turn();
        Placed was = placed;
        if (was != null && was.stamp.equals(stamp) && was.turn == turn && was.server == round && was.hosts.equals(hosts)) {
            return was;
        }
        Map<String, ApiMatch.Call> more = new LinkedHashMap<>();
        history.uncaptured().forEach((id, c) -> {
            if (hosts.contains(bare(c.host()))) {
                more.put(id, c);
            }
        });
        Map<String, SameApi.Asked> ask = new LinkedHashMap<>();
        for (BurpHistory.Row r : rows) {
            BurpHistory.Call c = r.call();
            if (hosts.contains(label(c.service()))) {
                ask.computeIfAbsent(r.address(), k -> new SameApi.Asked(k, c.method(), c.service(), c.path(), c.op()));
            }
        }
        for (Remote r : server) {
            if (hosts.contains(label(r.service))) {
                String id = address(r);
                if (!same.index().has(site(r.service), id)) {
                    more.putIfAbsent(id, ApiMatch.Call.line(r.method, site(r.service), r.path));
                }
                ask.computeIfAbsent(id, k -> new SameApi.Asked(k, r.method, r.service, r.path, ApiMatch.operation(r.method, r.path, null, Map.of())));
            }
        }
        SameApi.Wide wide = same.wide(more.values(), history.shownValues());
        Map<String, SameApi.Place> of = new HashMap<>();
        ask.forEach((id, a) -> of.put(id, wide.place(a)));
        placed = new Placed(stamp, turn, round, hosts, wide, of);
        return placed;
    }

    /** "h:8443" of "https://h:8443", "h" of "https://h:443". */
    private static String bare(String site) {
        String h = ApiMatch.host(site);
        return h.substring(h.indexOf("://") + 3);
    }

    private static String address(Remote r) {
        return ApiIndex.exact(r.method, site(r.service), r.path, ApiMatch.operation(r.method, r.path, null, Map.of()));
    }

    /** Returns whose calls are whose, by address. */
    private Map<String, Entry> lines(Map<String, Entry> all, Placed p, List<ApiGroup> lines) {
        Map<String, Entry> at = new HashMap<>();
        for (ApiGroup g : lines) {
            String id = SameApi.exact(g);
            SameApi.Place is = p.wide.place(new SameApi.Asked(id, g.method(), g.service(), g.path(), g.op()));
            Entry x = all.computeIfAbsent(is.api().equals(is.key()) && g.bookKey() != null ? g.bookKey() : is.api(), k -> new Entry(k, g.service(), g.path()));
            x.lines.add(g);
            x.addresses.add(id);
            x.template = is.api().equals(is.key()) ? is.shown() : Text.stripQuery(ApiIndex.template(is.api()));
            g.calls().forEach(c -> x.addresses.add(c.id()));
        }
        all.values().forEach(x -> x.addresses.removeIf(id -> at.putIfAbsent(id, x) != null));
        return at;
    }

    private static void history(Map<String, Entry> all, Map<String, Entry> at, Placed p, List<BurpHistory.Row> rows, Set<String> hosts, Look how, long before) {
        long from = switch (how.since()) {
            case ALL -> 0;
            case TODAY -> LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
            case LAST -> before;
        };
        for (BurpHistory.Row r : rows) {
            BurpHistory.Call c = r.call();
            if (!hosts.contains(label(c.service())) || from > 0 && c.timeMs() > 0 && c.timeMs() < from || c.status() == 0 && !how.silent()) {
                continue;
            }
            Entry x = at.computeIfAbsent(r.address(), k -> entry(all, p.of.get(k), c.service(), c.path()));
            x.calls.add(c);
            x.addresses.add(r.address());
        }
    }

    private static Entry entry(Map<String, Entry> all, SameApi.Place p, Service s, String path) {
        return all.computeIfAbsent(p.api(), k -> {
            Entry x = new Entry(k, s, path);
            x.template = p.shown();
            return x;
        });
    }

    private static void remote(Map<String, Entry> all, Placed p, List<Remote> server, Set<String> hosts) {
        // the round does not write down what a body asked for: its one line of /graphql is the line of every operation there
        Map<String, List<Entry>> asked = new HashMap<>();
        for (Entry x : all.values()) {
            if (!x.op.isEmpty() && ApiMatch.operation(x.method, x.path, null, Map.of()).isEmpty()) {
                asked.computeIfAbsent(x.key.substring(0, x.key.length() - x.op.length() - 3), k -> new ArrayList<>()).add(x);
            }
        }
        for (Remote r : server) {
            if (!hosts.contains(label(r.service))) {
                continue;
            }
            String id = address(r), key = p.of.get(id).api();
            List<Entry> of = new ArrayList<>(asked.getOrDefault(key, List.of()));
            of.forEach(x -> x.notes.add("Server không ghi thao tác nào của đường dẫn này"));
            if (of.isEmpty() || all.containsKey(key)) {
                of.add(entry(all, p.of.get(id), r.service, r.path));
            }
            for (Entry x : of) {
                x.remote.add(r);
                x.addresses.add(id);
            }
        }
    }

    /** http and https of one host are one API when each side has exactly one like it. The key of both leads to it. */
    private static void schemes(Map<String, Entry> all) {
        Map<String, List<Entry>> by = new LinkedHashMap<>();
        for (Entry x : all.values()) {
            by.computeIfAbsent(x.method + " " + x.host + ApiIndex.common(x.template) + " [" + x.op, k -> new ArrayList<>()).add(x);
        }
        for (List<Entry> l : by.values()) {
            if (l.size() != 2 || l.get(0).service.secure() == l.get(1).service.secure()) {
                continue;
            }
            boolean first = l.get(0).lines.isEmpty() == l.get(1).lines.isEmpty() ? l.get(0).service.secure() : !l.get(0).lines.isEmpty();
            Entry to = l.get(first ? 0 : 1), from = l.get(first ? 1 : 0);
            to.calls.addAll(from.calls);
            to.lines.addAll(from.lines);
            to.remote.addAll(from.remote);
            to.addresses.addAll(from.addresses);
            to.notes.addAll(from.notes);
            to.notes.add("Gọi cả bằng http và https");
            all.put(from.key, to);
        }
    }

    /** Newest first; the first copy is the one that is used by itself, then one of every other status, then the newest ones. */
    private static void copies(Entry x) {
        x.calls.sort(Comparator.comparingLong(BurpHistory.Call::timeMs).thenComparingInt(BurpHistory.Call::id).reversed());
        Set<BurpHistory.Call> out = new LinkedHashSet<>();
        x.calls.stream().filter(BurpHistory.Call::ok).findFirst().ifPresent(out::add);
        Set<Integer> had = new HashSet<>();
        out.forEach(c -> had.add(c.status()));
        for (BurpHistory.Call c : x.calls) {
            if (out.size() < COPIES && c.status() != 0 && had.add(c.status())) {
                out.add(c);
            }
        }
        for (BurpHistory.Call c : x.calls) {
            if (out.size() < COPIES && (c.status() != 0 || out.isEmpty())) {
                out.add(c);
            }
        }
        x.copies = List.copyOf(out);
        x.best = x.copies.isEmpty() ? null : x.copies.get(0);
        ApiGroup g = x.line();
        if (g != null) {
            x.service = g.service();
            x.path = g.path();
            x.address = SameApi.exact(g);
        } else if (x.best != null) {
            x.service = x.best.service();
            x.path = x.best.path();
            x.address = ApiIndex.exact(x.method, site(x.service), x.path, x.op);
        } else {
            x.address = address(x.remote.get(0));
        }
    }

    // ------------------------------------------------------------------ what the user decided
    /** The decision about each API, by one of its addresses. */
    private Map<Entry, Mark> decided(Map<String, Entry> all, Collection<Entry> in, Placed p, Decisions d) {
        Map<String, Mark> marks = d.marks();
        if (marks.isEmpty()) {
            return Map.of();
        }
        Map<String, Entry> at = new HashMap<>();
        in.forEach(x -> x.addresses.forEach(id -> at.putIfAbsent(id, x)));
        Map<Entry, Map<String, Mark>> of = new LinkedHashMap<>();
        marks.forEach((id, m) -> {
            Entry x = at.get(id);
            if (x == null) {                 // its row is gone from the history: the address still is one of this API
                SameApi.Asked a = asked(id);
                x = a == null ? null : all.get(p.wide.place(a).api());
            }
            if (x != null) {
                of.computeIfAbsent(x, k -> new LinkedHashMap<>()).put(id, m);
            }
        });
        Map<Entry, Mark> out = new HashMap<>();
        of.forEach((x, ms) -> {
            x.decided.addAll(ms.keySet());
            boolean open = x.addresses.stream().anyMatch(id -> !ms.containsKey(id));
            Mark best = null;
            for (Map.Entry<String, Mark> m : ms.entrySet()) {
                // the user made it one with others that nobody put aside: better seen again than hidden
                if (open && !m.getValue().key().equals(x.key) && byHand(m.getKey(), x)) {
                    continue;
                }
                best = best == null || m.getValue().at() > best.at() ? m.getValue() : best;
            }
            if (best == null) {
                x.released = true;
            } else {
                out.put(x, best);
            }
        });
        return out;
    }

    /** The user said that this address and others are one API. */
    private boolean byHand(String id, Entry x) {
        String host = ApiMatch.host(id.substring(id.indexOf('|') + 1, id.lastIndexOf('|')));
        List<String> now = pieces(x.template), was = ApiMatch.segments(ApiIndex.template(id));
        for (ApiMatch.Rule r : same.index().rules()) {
            int at = depth(r.prefix());
            if (!r.listed() && (r.host().equals("*") || r.host().equals(host)) && at < now.size() && at < was.size() && now.get(at).contains("{")
                    && r.yes().contains(was.get(at)) && r.prefix().equals(join(now, at))) {
                return true;
            }
        }
        return false;
    }

    private static SameApi.Asked asked(String id) {
        int a = id.indexOf('|'), b = id.indexOf("|/");
        int c = id.lastIndexOf(':', b);
        if (a < 0 || b < 0 || c < a) {
            return null;
        }
        String site = id.substring(a + 1, b);
        try {
            Service s = new Service(site.substring(site.indexOf("://") + 3, site.lastIndexOf(':')), Integer.parseInt(site.substring(site.lastIndexOf(':') + 1)),
                    site.startsWith("https"));
            return new SameApi.Asked(id, id.substring(0, a), s, ApiIndex.template(id), ApiIndex.operation(id));
        } catch (NumberFormatException broken) {
            return null;
        }
    }

    private static void sort(Entry x, Mark m, List<Decisions.Form> dirs, Want w) {
        boolean here = x.lines.stream().anyMatch(g -> !g.hidden()), on = !x.remote.isEmpty();
        if (on && !x.lines.isEmpty() || here && w.server == null) {
            x.group = Group.SAME;
            return;
        }
        if (!here && !x.lines.isEmpty()) {
            x.group = Group.IGNORED;
            x.why = HIDDEN;
            return;
        }
        if (m != null && !m.later()) {
            x.group = Group.IGNORED;
            x.why = m.why();
            return;
        }
        for (Decisions.Form f : dirs) {
            if (takes(f, x)) {
                x.group = Group.IGNORED;
                x.why = f.why();
                x.dir = true;
                x.decided.add(f.id());
                return;
            }
        }
        x.group = m != null ? Group.LATER : here ? Group.PUSH : on ? Group.SERVER : Group.HISTORY;
        x.sent = here ? w.sent.applyAsInt(x.line()) : -1;
    }

    /** "/internal/" of /internal/health: what "Mọi API dạng này" takes, null = that would be the whole API of the host. */
    public static String directory(Entry x) {
        String t = ApiIndex.common(x.template);
        String dir = t.substring(0, t.lastIndexOf('/') + 1);
        return dir.length() < 2 || ApiMatch.base(dir.substring(0, dir.length() - 1)) ? null : dir;
    }

    /** Whether passing over {@code dir} of {@code host} would take this one along. */
    public static boolean below(Entry x, String host, String dir) {
        return x.ask == null && x.group != Group.SAME && x.group != Group.IGNORED && takes(new Decisions.Form(host, dir, "", 0), x);
    }

    private static boolean takes(Decisions.Form f, Entry x) {
        return f.takes(x.host, ApiIndex.common(x.template) + "/") || f.takes(x.host, x.path);
    }

    // ------------------------------------------------------------------ one API or several
    /** Good enough a question to hold back what it is about: the values look like codes, or there is evidence. */
    private static boolean strong(ApiMatch.Ask q) {
        return q.likely() || q.values().size() > 1 && q.values().stream().allMatch(v -> ApiMatch.kind(v) != ApiMatch.Kind.WORD && ApiMatch.routeWord(v) == 0);
    }

    /** Takes what a question is about out of {@code in}. What is matched or decided stays where it is. */
    private List<Entry> questions(List<Entry> in, Placed p) {
        List<ApiMatch.Ask> asks = new ArrayList<>(same.old() ? List.of() : p.wide.index().asks());
        asks.sort(Comparator.comparing(q -> !strong(q)));
        if (asks.isEmpty()) {
            return List.of();
        }
        Set<String> places = new HashSet<>();
        asks.forEach(q -> places.add(q.host() + " " + q.prefix()));
        Map<String, List<Entry>> under = new HashMap<>();
        for (Entry x : in) {
            List<String> t = pieces(x.template);
            String site = ApiMatch.host(site(x.service));
            for (int i = 0; i < t.size(); i++) {
                String place = site + " " + join(t, i);
                if (places.contains(place)) {
                    under.computeIfAbsent(place, k -> new ArrayList<>()).add(x);
                }
            }
        }
        List<Entry> out = new ArrayList<>();
        Set<Entry> taken = new HashSet<>();
        for (ApiMatch.Ask q : asks) {
            int at = depth(q.prefix());
            List<Entry> of = new ArrayList<>(), around = new ArrayList<>();
            for (Entry x : under.getOrDefault(q.host() + " " + q.prefix(), List.of())) {
                if (x.addresses.stream().anyMatch(id -> {
                    List<String> v = ApiMatch.segments(ApiIndex.template(id));
                    return v.size() > at && q.values().contains(v.get(at));
                })) {
                    around.add(x);
                    if (!taken.contains(x) && x.group.compareTo(Group.SERVER) <= 0 && x.sent < 0) {
                        of.add(x);
                    }
                }
            }
            if (!strong(q) && of.size() > 2) {
                of.forEach(x -> x.notes.add("Có thể là một API với " + (of.size() - 1) + " đường dẫn khác"));
            }
            if (!strong(q) || of.isEmpty()) {
                continue;
            }
            taken.addAll(of);
            Entry one = of.get(0), x = new Entry(one.key, one.service, one.path);
            x.ask = q;
            x.members = List.copyOf(of);
            x.around = List.copyOf(around);
            x.group = Group.UNSURE;
            for (Entry m : of) {
                x.calls.addAll(m.calls);
                x.lines.addAll(m.lines);
                x.remote.addAll(m.remote);
                x.addresses.addAll(m.addresses);
            }
            copies(x);
            out.add(x);
        }
        in.removeAll(taken);
        return out;
    }

    // ------------------------------------------------------------------ what helps to decide
    private void notes(List<Entry> in) {
        Map<String, Set<String>> methods = new HashMap<>(), versions = new HashMap<>(), letters = new HashMap<>();
        for (Entry x : in) {
            if (!x.lines.isEmpty()) {
                String t = ApiIndex.common(x.template);
                methods.computeIfAbsent(x.host + t, k -> new TreeSet<>()).add(x.method);
                versions.computeIfAbsent(x.method + x.host + versionless(t), k -> new TreeSet<>()).add(t);
                letters.computeIfAbsent(x.method + x.host + t.toLowerCase(Locale.ROOT), k -> new TreeSet<>()).add(t);
            }
        }
        for (Entry x : in) {
            if (x.lines.isEmpty()) {
                String t = ApiIndex.common(x.template);
                Set<String> m = methods.getOrDefault(x.host + t, Set.of());
                if (!m.isEmpty() && !m.contains(x.method)) {
                    x.notes.add("Cùng đường dẫn với " + String.join(", ", m));
                }
                if (versions.getOrDefault(x.method + x.host + versionless(t), Set.of()).stream().anyMatch(o -> !o.equals(t))) {
                    x.notes.add("Khác phiên bản");
                }
                if (letters.getOrDefault(x.method + x.host + t.toLowerCase(Locale.ROOT), Set.of()).stream().anyMatch(o -> !o.equals(t))) {
                    x.notes.add("Chỉ khác chữ hoa, chữ thường");
                }
            }
            long lines = x.lines.stream().filter(g -> !g.hidden()).map(ApiGroup::bookKey).distinct().count();
            if (lines > 1) {
                x.notes.add("Đang là " + lines + " dòng trong extension");
            }
            if (x.released) {
                x.notes.add("Từng để riêng, nay gộp thêm đường dẫn khác");
            }
        }
    }

    private static String versionless(String template) {
        StringBuilder sb = new StringBuilder();
        for (String s : pieces(template)) {
            sb.append('/').append(ApiMatch.kind(s) == ApiMatch.Kind.VERSION ? "v" : s);
        }
        return sb.toString();
    }

    /** The branch: what the Excel list says, where it was before, the name the round has, else where the most similar API is. */
    private void suggest(List<Entry> in) {
        Map<String, Map<String, List<Entry>>> near = new HashMap<>();
        for (Entry x : in) {
            ApiGroup g = x.line();
            if (g != null) {
                x.branch = g.branch();
                List<String> t = pieces(ApiIndex.common(x.template));
                for (int i = 1; i <= t.size() && !g.hidden(); i++) {
                    near.computeIfAbsent(x.host + " " + join(t, i) + (i == t.size() ? "$" : ""), k -> new LinkedHashMap<>()).computeIfAbsent(g.branch(), k -> new ArrayList<>()).add(x);
                    if (i == t.size()) {
                        near.computeIfAbsent(x.host + " " + join(t, i), k -> new LinkedHashMap<>()).computeIfAbsent(g.branch(), k -> new ArrayList<>()).add(x);
                    }
                }
            }
        }
        for (Entry x : in) {
            if (!x.lines.isEmpty()) {
                continue;
            }
            String was = remembered(x.key);
            String named = x.remote.stream().map(Remote::branch).filter(b -> !Text.blank(b) && e.branchByName(Hierarchy.normalize(b)) != null).findFirst().orElse(null);
            if (x.listed != null && !Text.blank(x.listed.position()) && e.config().targetUsePosition) {
                x.branch = x.listed.position();
                x.like = "Theo dòng " + x.listed.rowNo() + " của file Excel";
            } else if (was != null) {
                x.branch = was;
                x.like = "API này từng ở nhánh đó";
            } else if (named != null) {
                x.branch = Hierarchy.normalize(named);
                x.like = "Theo tên trên server";
            } else {
                like(x, near);
            }
        }
    }

    private String remembered(String key) {
        PlacementBook.Record r = e.book().get(key);
        return r == null || Text.blank(r.place) ? null : r.place;
    }

    private static void like(Entry x, Map<String, Map<String, List<Entry>>> near) {
        List<String> t = pieces(ApiIndex.common(x.template));
        for (int i = t.size(); i > 0 && !ApiMatch.base(join(t, i)); i--) {
            Map<String, List<Entry>> by = i == t.size() ? near.get(x.host + " " + join(t, i) + "$") : null;
            by = by == null ? near.get(x.host + " " + join(t, i)) : by;
            if (by != null) {
                Map.Entry<String, List<Entry>> most = by.entrySet().stream().max(Comparator.comparingInt((Map.Entry<String, List<Entry>> b) -> b.getValue().size())).orElseThrow();
                Entry o = most.getValue().get(0);
                x.branch = most.getKey();
                x.like = "Gần giống " + o.method + " " + o.template;
                return;
            }
        }
    }

    /** One value of a question and where it was seen. */
    public record Seen(String value, boolean history, boolean here, boolean server) {
    }

    /** What the user looks at to answer {@code q}; empty when it is no question. */
    public static List<Seen> values(Entry q) {
        if (q.ask == null) {
            return List.of();
        }
        int at = depth(q.ask.prefix());
        Map<String, boolean[]> where = new TreeMap<>();
        q.ask.values().forEach(v -> where.put(v, new boolean[3]));
        for (Entry x : q.around) {
            x.calls.forEach(c -> seen(where, at, c.path(), 0));
            for (ApiGroup g : x.lines) {
                seen(where, at, g.path(), 1);
                g.calls().forEach(c -> seen(where, at, c.path(), 1));
            }
            x.remote.forEach(r -> seen(where, at, r.path, 2));
        }
        return where.entrySet().stream().map(v -> new Seen(v.getKey(), v.getValue()[0], v.getValue()[1], v.getValue()[2])).toList();
    }

    private static void seen(Map<String, boolean[]> where, int at, String path, int place) {
        List<String> s = ApiMatch.segments(path);
        boolean[] w = s.size() > at ? where.get(s.get(at)) : null;
        if (w != null) {
            w[place] = true;
        }
    }

    // ------------------------------------------------------------------ paths
    private static List<String> pieces(String template) {
        return template.length() < 2 ? List.of() : List.of(template.substring(1).split("/", -1));
    }

    private static String join(List<String> t, int n) {
        return n == 0 ? "" : "/" + String.join("/", t.subList(0, n));
    }

    private static int depth(String prefix) {
        return (int) prefix.chars().filter(c -> c == '/').count();
    }
}
