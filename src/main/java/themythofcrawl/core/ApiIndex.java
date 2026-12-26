package themythofcrawl.core;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * V_16.14: the calls of one workspace and which API each of them belongs to. {@link ApiMatch} decides from all calls of a host at
 * once; this class keeps the calls, answers for one more call at the moment it is captured, and works out again what a new call may
 * have changed about the others. Pure: no disk, no thread, no engine. Every method may be called from any thread.
 *
 * <p>A key is {@code METHOD|proto://host:port|/template} plus {@code " [operation]"}. The key of a call whose API is not proven is
 * its own path, written the same way: {@link #exact}.
 */
public final class ApiIndex {
    /** Up to this many calls a host is worked out again at once, with every call that brings something new. */
    static final int AT_ONCE = 300;
    private static final int REPLIES = 4, DATA = 400_000;

    /** What one more call did: the API it belongs to, and the calls (see {@link #exact}) that belong to another API than before. */
    public record Step(String key, Set<String> changed) {
    }

    private static final class Host {
        final String name;
        /** exact -> the call, once per kind of reply. */
        final Map<String, List<ApiMatch.Call>> seen = new LinkedHashMap<>();
        final Map<String, String> key = new HashMap<>();
        /** The pieces of its paths: a reply that shows one of them as data may change the answer. */
        final Set<String> words = new HashSet<>();
        ApiMatch match;
        ApiMatch.Result last;
        /** Counts what may change the answer. */
        long version;
        /** The version {@code last} was made of. */
        long done = -1;
        /** Captures at a crowded place that were answered by a glance since the last full look there. */
        int waiting;
        /** A crowded place and how many calls to tell apart were there at the last look, so that not every capture counts them again. */
        String crowded;
        int crowd;
        /** The marks of the user {@code match} was made with. */
        List<ApiMatch.Rule> own;

        Host(String name) {
            this.name = name;
        }
    }

    private final Map<String, Host> hosts = new TreeMap<>();
    /** Grows whenever an answer of {@link #place} may be another one than before. */
    private volatile long edits;
    private final Set<String> data = ConcurrentHashMap.newKeySet();
    private final Map<ApiMatch.Shape, ApiMatch.Shape> shapes = new HashMap<>();
    private List<ApiMatch.Rule> rules = List.of();
    /** What the Excel list says, see {@link ApiMatch.Rule#listed}. */
    private Map<String, ApiMatch.Rule> listed = Map.of();
    /** Answers by the marks alone, for a host of which nothing is worked out yet. */
    private ApiMatch blank;
    /** Above so many calls at one place only a few of each API are looked at again for one more capture. */
    private static final int SAMPLE = 24, PART = 300;

    // ------------------------------------------------------------------ names
    public static String host(String protocol, String host, int port) {
        return Text.nz(protocol).toLowerCase(Locale.ROOT) + "://" + Text.nz(host).toLowerCase(Locale.ROOT) + ":" + port;
    }

    public static String key(String method, String host, String template, String op) {
        return Text.nz(method).toUpperCase(Locale.ROOT) + "|" + host + "|" + template + (Text.blank(op) ? "" : " [" + op.replace('|', '/') + "]");
    }

    /** The path as ApiMatch reads it: no query, no session, no last slash, pieces written one way. */
    public static String clean(String path) {
        StringBuilder sb = new StringBuilder();
        for (String s : ApiMatch.segments(Text.nz(path))) {
            sb.append('/').append(ApiMatch.literal(s));
        }
        return sb.isEmpty() ? "/" : sb.toString();
    }

    public static String exact(String method, String host, String path, String op) {
        return key(method, host, clean(path), op);
    }

    private static String exact(ApiMatch.Call c) {
        return exact(c.method(), c.host(), c.path(), c.op());
    }

    /** "/api/users/{user}" of a key. */
    public static String template(String key) {
        String t = key.substring(key.lastIndexOf('|') + 1);
        int op = t.endsWith("]") ? t.indexOf(" [") : -1;
        return op < 0 ? t : t.substring(0, op);
    }

    /** What the address is asked to do ("mutation doiTen"), "" for most APIs. */
    public static String operation(String key) {
        String t = key.substring(key.lastIndexOf('|') + 1);
        int op = t.endsWith("]") ? t.indexOf(" [") : -1;
        return op < 0 ? "" : t.substring(op + 2, t.length() - 1);
    }

    // ------------------------------------------------------------------ calls
    /** Remembers values a reply holds as data. */
    public synchronized void learn(Collection<String> values) {
        for (String v : values) {
            if (data.size() < DATA && data.add(v)) {
                hosts.values().stream().filter(h -> h.words.contains(v)).forEach(h -> h.version++);
                edits++;
            }
        }
    }

    /** One more call. {@code said}: see {@link ApiMatch#dataOf}. */
    public synchronized Step add(ApiMatch.Call c, Collection<String> said) {
        learn(said);
        Host h = hosts.computeIfAbsent(c.host(), Host::new);
        String id = exact(c);
        if (!put(h, id, c)) {
            return new Step(h.key.getOrDefault(id, id), Set.of());
        }
        h.version++;
        edits++;
        boolean first = !h.key.containsKey(id);
        Set<String> changed = new LinkedHashSet<>();
        if (h.seen.size() <= AT_ONCE || h.match == null) {
            work(h, changed);
        } else {
            ApiMatch.Place p = h.match.place(c);
            h.key.putIfAbsent(id, key(c.method(), h.name, p.template(), c.op()));
            if (p.unseen() != null) {
                again(h, id, p.unseen(), changed);
            }
        }
        h.key.putIfAbsent(id, id);
        if (first) {
            changed.remove(id);
        }
        return new Step(h.key.get(id), changed);
    }

    /** One place of a big host again, for the new call {@code id}. What this leaves open {@link #settle} works out. */
    private void again(Host h, String id, String prefix, Set<String> changed) {
        if (prefix.equals(h.crowded) && h.waiting < h.crowd / 40) {
            h.waiting++;
            return;
        }
        List<String> here = new ArrayList<>(), few = new ArrayList<>();
        Map<List<Object>, Integer> alike = new HashMap<>();
        h.seen.forEach((i, l) -> {
            String k = h.key.getOrDefault(i, i);
            if (i.equals(id)) {
                here.add(i);
                few.add(i);
            } else if (under(template(k), prefix)) {
                here.add(i);
                if (alike.merge(List.of(k, l.get(0).shape()), 1, Integer::sum) <= SAMPLE) {
                    few.add(i);
                }
            }
        });
        h.crowded = few.size() > PART ? prefix : null;
        h.crowd = few.size();
        if (few.size() > PART && h.waiting++ < few.size() / 40) {
            return;
        }
        h.waiting = 0;
        Map<String, String> now = below(h, prefix, here.size() > PART ? few : here);
        if (few.size() < here.size() && here.size() > PART) {
            Map<String, Set<String>> moves = new HashMap<>();
            now.forEach((i, k) -> moves.computeIfAbsent(i.equals(id) ? "" : h.key.getOrDefault(i, i), x -> new HashSet<>()).add(k));
            moves.remove("");
            if (moves.values().stream().anyMatch(to -> to.size() > 1)) {
                now = below(h, prefix, here);       // an API falls apart: each of its calls counts
            } else {
                for (String i : here) {
                    Set<String> to = moves.get(h.key.getOrDefault(i, i));
                    if (to != null && !i.equals(id)) {
                        now.putIfAbsent(i, to.iterator().next());
                    }
                }
            }
        }
        now.forEach((i, k) -> {
            if (!k.equals(h.key.put(i, k))) {
                changed.add(i);
            }
        });
    }

    private static Map<String, String> below(Host h, String prefix, List<String> ids) {
        List<ApiMatch.Call> part = new ArrayList<>();
        List<String> of = new ArrayList<>();
        ids.forEach(i -> h.seen.get(i).forEach(c -> {
            part.add(c);
            of.add(i);
        }));
        ApiMatch.Result r = h.match.below(part, h.name, prefix);
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < part.size(); i++) {
            ApiMatch.Api a = r.apis.get(r.keyOf.get(i));
            out.put(of.get(i), key(a.method, h.name, a.template, a.op));
        }
        return out;
    }

    /** Calls known from before, their API known too; {@link #settle} works the rest out. */
    public synchronized void restore(ApiMatch.Call c, String key) {
        Host h = hosts.computeIfAbsent(c.host(), Host::new);
        String id = exact(c);
        put(h, id, c);
        h.key.put(id, key);
        h.version++;
        edits++;
    }

    private boolean put(Host h, String id, ApiMatch.Call c) {
        ApiMatch.Shape s = shapes.computeIfAbsent(c.shape(), k -> k);
        ApiMatch.Call x = s == c.shape() ? c : new ApiMatch.Call(c.method(), c.host(), c.path(), c.op(), s, c.echoes(), c.fields());
        List<ApiMatch.Call> l = h.seen.computeIfAbsent(id, k -> {
            for (String v : ApiMatch.segments(c.path())) {
                h.words.add(v);
                h.words.add(stem(v));
            }
            return new ArrayList<>(1);
        });
        if (l.stream().anyMatch(o -> o.shape().equals(s) && o.echoes().containsAll(x.echoes()) && (o.fields().equals(x.fields()) || l.size() >= REPLIES))) {
            return false;
        }
        if (l.size() == 1 && l.get(0).shape().equals(ApiMatch.Shape.NONE)) {
            l.set(0, x);        // now its reply is known
            return true;
        }
        if (s.equals(ApiMatch.Shape.NONE) && !l.isEmpty() || l.size() >= REPLIES) {
            return false;
        }
        return l.add(x);
    }

    public synchronized void drop(Collection<String> exacts) {
        for (String id : exacts) {
            for (Host h : hosts.values()) {
                if (h.seen.remove(id) != null) {
                    h.key.remove(id);
                    h.version++;
                    h.match = null;
                }
            }
        }
        hosts.values().removeIf(h -> h.seen.isEmpty());
        edits++;
    }

    /** See {@link #edits}. */
    public long edits() {
        return edits;
    }

    public synchronized void clear() {
        edits++;
        hosts.clear();
        data.clear();
        shapes.clear();
        rules = List.of();
        listed = Map.of();
        blank = null;
        grown.clear();
    }

    private static boolean under(String template, String prefix) {
        return prefix.isEmpty() || template.startsWith(prefix) && (template.length() == prefix.length() || template.charAt(prefix.length()) == '/');
    }

    // ------------------------------------------------------------------ answers
    /** The API of a call whose reply is not known (a request on its way, a line of the server). Not sure = its own path. */
    public synchronized String place(ApiMatch.Call c) {
        Host h = hosts.get(c.host());
        String id = exact(c), known = h == null ? null : h.key.get(id);
        if (known != null) {
            return known;
        }
        return key(c.method(), c.host(), marks(h).place(c).template(), c.op());
    }

    /** What is worked out for this host, else only the marks. */
    private ApiMatch marks(Host h) {
        if (h != null && h.match != null) {
            return h.match;
        }
        if (blank == null) {
            blank = new ApiMatch(all(rules), data);
        }
        return blank;
    }

    /**
     * A path with its variables.
     *
     * @param sure  false: a piece of it was never seen, and nobody can tell whether it is a value
     * @param names where a number or a code is known to be the name of something, see {@link ApiMatch.Place}
     */
    public record Named(String template, boolean sure, Set<Integer> names) {
        /** At this piece (0 = the first) it is known that the number or the code is the name of something, not a value. One alone says nothing. */
        public boolean fixed(int at) {
            return names.contains(at);
        }

        public boolean value(int at) {
            String[] t = template.split("/", -1);
            return at + 1 < t.length && t[at + 1].contains("{");
        }
    }

    /**
     * The path for a rule that is meant for every request like this one: each value is {id}, also a number or a code that was seen only
     * once or never, but not one that is, or may be, the name of something (/step/1).
     */
    public synchronized String spread(String bareHost, String path) {
        ApiMatch.Place p = null;
        for (Host h : hosts.values()) {
            if (bareHost == null || h.name.regionMatches(true, h.name.indexOf("://") + 3, bareHost + ":", 0, bareHost.length() + 1)) {
                ApiMatch.Place x = marks(h).place(new ApiMatch.Call("GET", h.name, path, "", ApiMatch.Shape.NONE, Set.of(), Map.of()));
                p = p == null || x.unseen() == null || p.unseen() != null && x.template().contains("{") ? x : p;
                if (x.unseen() == null) {
                    break;
                }
            }
        }
        if (p == null) {
            p = marks(null).place(new ApiMatch.Call("GET", "https://" + (bareHost == null ? "x" : bareHost) + ":443", path, "", ApiMatch.Shape.NONE, Set.of(), Map.of()));
        }
        String[] t = common(p.template()).split("/", -1);
        for (int i = 1; i < t.length; i++) {
            if (ActionEngine.idLike(t[i]) && !p.names().contains(i - 1) && !p.risky().contains(i - 1)) {
                t[i] = "{id}";
            }
        }
        return String.join("/", t);
    }

    /** For whoever knows only the name of the host ({@code null} = any). Null = nothing was captured there. */
    public synchronized Named named(String bareHost, String path) {
        Named best = null;
        ApiMatch.Call c = null;
        for (Host h : hosts.values()) {
            if (bareHost != null && !h.name.regionMatches(true, h.name.indexOf("://") + 3, bareHost + ":", 0, bareHost.length() + 1)) {
                continue;
            }
            c = c == null ? new ApiMatch.Call("GET", h.name, path, "", ApiMatch.Shape.NONE, Set.of(), Map.of()) : new ApiMatch.Call("GET", h.name, path, "", c.shape(), Set.of(), Map.of());
            ApiMatch.Place p = marks(h).place(c);
            if (p.unseen() == null) {
                return new Named(p.template(), true, p.names());
            }
            best = best == null || p.template().contains("{") ? new Named(p.template(), false, p.names()) : best;
        }
        return best;
    }

    private static final java.util.regex.Pattern VARIABLE = java.util.regex.Pattern.compile("\\{[^/{}]*\\}");

    /** One name for every variable: what two workspaces, or a rule and a request, are compared by. */
    public static String common(String template) {
        return VARIABLE.matcher(Text.nz(template)).replaceAll("{id}");
    }

    /** The API of a call seen before, or null. */
    public synchronized String keyOf(String exact) {
        for (Host h : hosts.values()) {
            String k = h.key.get(exact);
            if (k != null) {
                return k;
            }
        }
        return null;
    }

    /** Every call seen and its API. */
    public synchronized Map<String, String> keys() {
        Map<String, String> out = new LinkedHashMap<>();
        hosts.values().forEach(h -> out.putAll(h.key));
        return out;
    }

    public synchronized List<ApiMatch.Ask> asks() {
        List<ApiMatch.Ask> out = new ArrayList<>();
        hosts.values().stream().filter(h -> h.last != null).forEach(h -> out.addAll(h.last.asks));
        out.sort(Comparator.comparingInt((ApiMatch.Ask a) -> -a.score()).thenComparing(ApiMatch.Ask::order));
        return out;
    }

    /** Highlighting parts of one path: a copy of what is known, to work on without holding anybody up. */
    public synchronized MarkDraft draft(String host, String path) {
        return draft(host, path, List.of());
    }

    /** {@code also}: calls that were not captured, only seen (Burp's history): the user may say that they are this API too. */
    public synchronized MarkDraft draft(String host, String path, Collection<ApiMatch.Call> also) {
        List<MarkDraft.One> all = new ArrayList<>();
        List<ApiMatch.Ask> asks = new ArrayList<>();
        String at = ApiMatch.host(host), home = null;
        List<String> mine = ApiMatch.segments(path);
        for (Host h : hosts.values()) {
            String name = ApiMatch.host(h.name);
            h.seen.forEach((id, l) -> {
                List<String> t = pieces(template(h.key.getOrDefault(id, id)));
                l.forEach(c -> all.add(new MarkDraft.One(ApiMatch.Item.of(c, 0), name, t)));
            });
            if (name.equals(at) && h.last != null) {
                asks.addAll(h.last.asks);
                asks.addAll(h.last.later);
            }
        }
        for (ApiMatch.Call c : also) {
            Host h = hosts.get(c.host());
            if (h == null || !h.seen.containsKey(exact(c))) {
                all.add(new MarkDraft.One(ApiMatch.Item.of(c, 0), ApiMatch.host(c.host()), pieces(template(place(c)))));
            }
        }
        for (MarkDraft.One o : all) {
            if (o.host().equals(at) && o.item().segs.equals(mine)) {
                home = "/" + String.join("/", o.template());
                break;
            }
        }
        if (home == null && hosts.containsKey(host)) {      // seen in Burp's history only
            home = template(place(ApiMatch.Call.line("GET", host, path)));
        }
        return new MarkDraft(at, path, pieces(home == null ? clean(path) : home), all, rules, asks, data);
    }

    private static List<String> pieces(String template) {
        return template.length() < 2 ? List.of() : List.of(template.substring(1).split("/", -1));
    }

    /** Where a question is asked: the path to open and the pieces that may be the changing part, those of questions below it too. */
    public record Question(String host, String path, Set<Integer> places) {
    }

    public synchronized Question open(ApiMatch.Ask q) {
        Question best = null;
        for (Host h : hosts.values()) {
            if (!ApiMatch.host(h.name).equals(q.host()) || h.last == null) {
                continue;
            }
            List<ApiMatch.Ask> all = new ArrayList<>(h.last.later);
            all.add(0, q);
            for (Map.Entry<String, List<ApiMatch.Call>> e : h.seen.entrySet()) {
                List<String> t = pieces(template(h.key.getOrDefault(e.getKey(), e.getKey()))), v = ApiMatch.segments(e.getValue().get(0).path());
                Set<Integer> places = new TreeSet<>();
                for (ApiMatch.Ask a : all) {
                    int d = ApiMatch.depth(a.prefix());
                    if (d < v.size() && a.values().contains(v.get(d)) && a.prefix().equals(d == 0 ? "" : "/" + String.join("/", t.subList(0, d)))) {
                        places.add(d);
                    }
                }
                if (places.contains(ApiMatch.depth(q.prefix())) && (best == null || places.size() > best.places().size())) {
                    best = new Question(h.name, e.getValue().get(0).path(), places);
                }
            }
        }
        return best;
    }

    /** Values approved by the user whose replies contradict the others: "host prefix/{ten}" -> values. */
    public synchronized Map<String, Set<String>> conflicts() {
        Map<String, Set<String>> out = new TreeMap<>();
        hosts.values().stream().filter(h -> h.last != null).forEach(h -> out.putAll(h.last.conflicts));
        return out;
    }

    /** The values of a mark nobody approved one by one, each with "its reply agrees". */
    public synchronized Map<String, Map<String, Boolean>> absorbed() {
        Map<String, Map<String, Boolean>> out = new TreeMap<>();
        hosts.values().stream().filter(h -> h.last != null).forEach(h -> out.putAll(h.last.absorbed));
        return out;
    }

    /** Values seen as data that are also a piece of a path: enough to decide the same way after the workspace was closed. */
    public synchronized Set<String> usefulData() {
        Set<String> out = new TreeSet<>();
        for (Host h : hosts.values()) {
            h.words.stream().filter(data::contains).forEach(out::add);
        }
        return out;
    }

    private static String stem(String v) {
        return v.substring(0, v.length() - ApiMatch.tail(v).length());
    }

    /**
     * Is this piece of a path the name of a function rather than a value: it sounds like one (export, me, danh-sach) and no reply
     * showed it as data, or the user keeps it apart? {@code at}: its place, 1 = the first piece.
     */
    public synchronized boolean function(String piece, int at) {
        String v = ApiMatch.decode(piece);
        for (ApiMatch.Rule r : rules) {
            if (r.prefix().chars().filter(c -> c == '/').count() == at - 1 && (r.keep().contains(v) || r.yes().contains(v))) {
                return r.keep().contains(v);
            }
        }
        return ApiMatch.routeWord(v) > 0 && !data.contains(v);
    }

    // ------------------------------------------------------------------ marks
    public synchronized List<ApiMatch.Rule> rules() {
        return rules;
    }

    public synchronized void setRules(List<ApiMatch.Rule> rs) {
        rules = List.copyOf(rs);
        edits++;
        hosts.values().forEach(ApiIndex::again);
        blank = null;
    }

    private static void again(Host h) {
        h.version++;
        h.match = null;
    }

    /** The marks of the user, and behind them what the Excel list says. */
    private List<ApiMatch.Rule> all(Collection<ApiMatch.Rule> own) {
        List<ApiMatch.Rule> out = new ArrayList<>(own);
        out.addAll(listed.values());
        return out;
    }

    /**
     * What the Excel list says about paths that were called ({@link themythofcrawl.excel.RowMarks}). False = nothing new. What is
     * worked out already stays in use until {@link #settle}.
     */
    public synchronized boolean list(Collection<ApiMatch.Rule> rs) {
        Map<String, ApiMatch.Rule> next = null;
        List<ApiMatch.Rule> more = new ArrayList<>();
        boolean fresh = true;
        for (ApiMatch.Rule r : rs) {
            String id = id(r);
            ApiMatch.Rule had = (next == null ? listed : next).get(id);
            if (had == null || !had.next().containsAll(r.next()) || !had.keep().containsAll(r.keep())) {
                next = next == null ? new TreeMap<>(listed) : next;
                fresh &= had == null;
                more.add(r);
                next.put(id, had == null ? r : new ApiMatch.Rule(r.host(), r.prefix(), r.name(), r.pieces(), r.yes(), both(had.keep(), r.keep()),
                        both(had.next(), r.next()), r.all(), r.listed(), r.only(), r.rank()));
                hosts.values().stream().filter(h -> "*".equals(r.host()) || h.name.equals(r.host())).forEach(h -> h.version++);
            }
        }
        if (next == null) {
            return false;
        }
        listed = next;
        edits++;
        blank = fresh && blank != null && blank.add(more) ? blank : null;
        for (Host h : hosts.values()) {
            if (h.match != null && h.done != h.version && !(fresh && h.own == rules && h.match.add(more))) {
                h.match = h.match.with(all(rules));
                h.own = rules;
            }
        }
        return true;
    }

    private static Set<String> both(Set<String> a, Set<String> b) {
        Set<String> out = new TreeSet<>(a);
        out.addAll(b);
        return out;
    }

    /** Another Excel list: what the one before said does not count any more. */
    public synchronized void unlist() {
        if (!listed.isEmpty()) {
            listed = Map.of();
            edits++;
            blank = null;
            hosts.values().forEach(ApiIndex::again);
        }
    }

    public synchronized boolean knows(String host) {
        return hosts.containsKey(host);
    }

    /** This call was captured. */
    public synchronized boolean has(String host, String exact) {
        Host h = hosts.get(host);
        return h != null && h.key.containsKey(exact);
    }

    /**
     * What this index would say if these calls had been captured too: they are evidence for each other and for the calls it has. Only
     * their hosts are in the answer. A copy to look at, nothing here changes. Slow for a big host. {@code said}: values replies showed.
     */
    public ApiIndex with(Collection<ApiMatch.Call> more, Collection<String> said) {
        ApiIndex x = new ApiIndex();
        synchronized (this) {
            x.rules = rules;
            x.listed = listed;
            x.data.addAll(data);
            for (ApiMatch.Call c : more) {
                Host h = hosts.get(c.host());
                if (h != null && !x.hosts.containsKey(h.name)) {
                    Host o = new Host(h.name);
                    h.seen.forEach((id, l) -> o.seen.put(id, new ArrayList<>(l)));
                    o.key.putAll(h.key);
                    x.hosts.put(h.name, o);
                }
            }
        }
        x.data.addAll(said);
        for (ApiMatch.Call c : more) {
            Host o = x.hosts.computeIfAbsent(c.host(), Host::new);
            x.put(o, exact(c), c);
            o.version++;
        }
        x.settle();
        return x;
    }

    /** The places with an open question, whatever values stand there. */
    public synchronized Set<String> asked() {
        Set<String> out = new LinkedHashSet<>();
        hosts.values().stream().filter(h -> h.last != null).forEach(h -> h.last.asks.forEach(q -> out.add(q.host() + " " + q.prefix() + "/" + String.join("{}", q.pieces()))));
        return out;
    }

    /** What the list would look like with other marks, nothing changed: every call and its API. */
    public Map<String, String> preview(List<ApiMatch.Rule> rs, Collection<String> onlyHosts) {
        Map<String, List<ApiMatch.Call>> in = new TreeMap<>();
        synchronized (this) {
            hosts.forEach((n, h) -> {
                if (onlyHosts == null || onlyHosts.contains(n)) {
                    in.put(n, calls(h));
                }
            });
        }
        Map<String, String> out = new LinkedHashMap<>();
        in.forEach((n, l) -> keysOf(ApiMatch.run(l, all(rs), data), l, out));
        return out;
    }

    // ------------------------------------------------------------------ working out
    /** True while something was seen that is not worked out with everything else yet. */
    public synchronized boolean unsettled() {
        return hosts.values().stream().anyMatch(h -> h.done != h.version);
    }

    /**
     * Works out every host again that changed. Long for a big host, so without holding anybody up: a host that changed meanwhile
     * keeps its old answer and stays {@link #unsettled}. Returns the calls that belong to another API than before.
     */
    public Set<String> settle() {
        record Job(Host h, long version, List<ApiMatch.Call> calls, List<ApiMatch.Rule> own, List<ApiMatch.Rule> rules) {
        }
        List<Job> jobs = new ArrayList<>();
        synchronized (this) {
            for (Host h : hosts.values()) {
                if (h.done != h.version) {
                    jobs.add(new Job(h, h.version, calls(h), rules, all(rules)));
                }
            }
        }
        Set<String> changed = new LinkedHashSet<>();
        for (Job j : jobs) {
            ApiMatch m = new ApiMatch(j.rules, data);
            ApiMatch.Result r = m.run(j.calls);
            synchronized (this) {
                if (j.h.version == j.version && hosts.get(j.h.name) == j.h) {
                    done(j.h, m, j.own, r, j.calls, changed);
                }
            }
        }
        return changed;
    }

    private static List<ApiMatch.Call> calls(Host h) {
        List<ApiMatch.Call> out = new ArrayList<>();
        h.seen.values().forEach(out::addAll);
        return out;
    }

    private void work(Host h, Set<String> changed) {
        ApiMatch m = new ApiMatch(all(rules), data);
        List<ApiMatch.Call> l = calls(h);
        done(h, m, rules, m.run(l), l, changed);
    }

    private void done(Host h, ApiMatch m, List<ApiMatch.Rule> own, ApiMatch.Result r, List<ApiMatch.Call> calls, Set<String> changed) {
        h.match = m;
        h.own = own;
        h.crowded = null;
        edits++;
        h.last = r;
        h.done = h.version;
        h.waiting = 0;
        Map<String, String> now = new HashMap<>();
        keysOf(r, calls, now);
        now.forEach((id, k) -> {
            if (!k.equals(h.key.put(id, k))) {
                changed.add(id);
            }
        });
        approve(r);
    }

    private static void keysOf(ApiMatch.Result r, List<ApiMatch.Call> calls, Map<String, String> out) {
        r.apis.values().forEach(a -> a.calls.forEach(i -> {
            ApiMatch.Call c = calls.get(i);
            out.put(exact(c), key(a.method, c.host(), a.template, a.op));
        }));
    }

    /** A value proven to belong to a mark becomes one of its values, so that it still does when the proof is not at hand any more. */
    private void approve(ApiMatch.Result r) {
        if (r.proven.isEmpty()) {
            return;
        }
        Map<String, Set<String>> more = new HashMap<>();
        r.proven.forEach((x, v) -> more.computeIfAbsent(id(x), k -> new TreeSet<>()).addAll(v));
        List<ApiMatch.Rule> next = new ArrayList<>();
        for (ApiMatch.Rule x : rules) {
            Set<String> yes = new TreeSet<>(x.yes());
            yes.addAll(more.getOrDefault(id(x), Set.of()));
            yes.removeAll(x.keep());
            Set<String> came = new TreeSet<>(yes);
            came.removeAll(x.yes());
            if (!came.isEmpty()) {
                grown.computeIfAbsent(id(x), k -> new TreeSet<>()).addAll(came);
            }
            next.add(yes.size() == x.yes().size() ? x : new ApiMatch.Rule(x.host(), x.prefix(), x.name(), x.pieces(), yes, x.keep(), x.next(), x.all()));
        }
        rules = List.copyOf(next);
        blank = null;
    }

    private final Map<String, Set<String>> grown = new HashMap<>();

    /** Values of this mark ({@link #id}) that nobody chose: they were proven since the workspace was opened. */
    public synchronized Set<String> grown(String id) {
        return Set.copyOf(grown.getOrDefault(id, Set.of()));
    }

    /** What makes a mark the same mark: its place, not its values. */
    public static String id(ApiMatch.Rule r) {
        return r.host() + " " + r.prefix() + "/" + String.join("{" + r.name() + "}", r.pieces());
    }
}
