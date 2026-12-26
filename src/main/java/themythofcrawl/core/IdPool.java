package themythofcrawl.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * V_16.22 "Kho ID": the IDs that were seen, by the collection they belong to, and which of them are gone. Saved with the workspace. An ID is found at
 * once however many there are. Old ones make room; one that was made here or typed by hand stays longest.
 *
 * <p>Nobody is asked what a path looks like ({@code template}) while the lock is held: whoever answers has a lock of its own.
 */
public final class IdPool {
    public static final String MADE = "tạo mới", LISTED = "danh sách", READ = "đọc được", CHANGED = "sửa được", TYPED = "nhập tay";
    /** Where it is kept in the workspace. */
    public static final String STATE = "ids";
    /** What is gone of any kind. */
    static final String ANY = "*";
    static final int PER_KIND = 5_000, IN_ALL = 40_000, GONE = 40_000;

    /** Where an ID was seen; {@code how} "" = typed or read from a file. */
    record Seen(String how, String api, int status, long atMs) {
        static final Seen NOWHERE = new Seen("", "", 0, 0);

        /** The site may not name it again: this one is not dropped while there are others. */
        boolean dear() {
            return how.isEmpty() || MADE.equals(how) || TYPED.equals(how);
        }
    }

    /** One line of the pool. {@code how} "" = nobody saw it, it was typed or read from a file, or it is only known as gone. */
    public record Entry(String family, String id, String how, String api, int status, long atMs, boolean gone) {
    }

    private final UnaryOperator<String> template;
    private final Map<String, LinkedHashMap<String, Seen>> kinds = new LinkedHashMap<>();
    /** ID -> the kinds it is gone from; the sets are never changed. */
    private final LinkedHashMap<String, Set<String>> gone = new LinkedHashMap<>();
    private int size;
    private final AtomicLong turn = new AtomicLong();
    private volatile long saved;

    IdPool(UnaryOperator<String> template) {
        this.template = template;
    }

    static String kind(String family) {
        return family == null || family.isBlank() ? "default" : family.trim().toLowerCase(Locale.ROOT);
    }

    /** Goes up with every change. */
    public long turn() {
        return turn.get();
    }

    /** Something changed since it was written down. */
    public boolean dirty() {
        return turn.get() != saved;
    }

    // ------------------------------------------------------------------ what belongs together
    /** Two names of one kind: the same collection captured with other IDs in front, or "orders" typed by hand for "/api/v1/orders". */
    boolean same(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        boolean path = a.startsWith("/"), other = b.startsWith("/");
        if (path && other) {
            return ActionEngine.couldBe(a, b) && template.apply(a).equalsIgnoreCase(b) || ActionEngine.couldBe(b, a) && template.apply(b).equalsIgnoreCase(a);
        }
        return !IdSwap.noun(a).isEmpty() && IdSwap.noun(a).equals(IdSwap.noun(b));
    }

    private List<String> names() {
        synchronized (this) {
            return new ArrayList<>(kinds.keySet());
        }
    }

    /** The kinds that may be the one of {@code mine}, itself first. */
    private List<String> like(String mine) {
        return names().stream().filter(k -> same(k, mine)).toList();
    }

    // ------------------------------------------------------------------ in and out
    /** It works (again). One that is there stays where it stands; one that was made here is still that when a list names it later. */
    void add(String family, String id, Seen seen) {
        if (id == null || id.isBlank()) {
            return;
        }
        String k = kind(family);
        back(k, id);
        synchronized (this) {
            LinkedHashMap<String, Seen> of = kinds.computeIfAbsent(k, x -> new LinkedHashMap<>());
            Seen was = of.get(id);
            Seen now = seen == null ? was == null ? Seen.NOWHERE : was : was != null && MADE.equals(was.how) && !MADE.equals(seen.how) ? was : seen;
            if (now.equals(was) || was != null && now.how.equals(was.how) && now.api.equals(was.api) && now.status == was.status && now.atMs - was.atMs < 60_000) {
                return;                                                              // a page that asks every few seconds is nothing new to save
            }
            of.put(id, now);
            if (was == null) {
                size++;
                room(k, of);
            }
            turn.incrementAndGet();
        }
    }

    private void room(String k, LinkedHashMap<String, Seen> of) {
        if (of.size() > PER_KIND) {
            oldest(k, of);
        } else if (size > IN_ALL) {
            kinds.entrySet().stream().max(Map.Entry.comparingByValue(java.util.Comparator.comparingInt(Map::size))).ifPresent(e -> oldest(e.getKey(), e.getValue()));
        }
    }

    private void oldest(String k, LinkedHashMap<String, Seen> of) {
        String out = null;
        for (Map.Entry<String, Seen> e : of.entrySet()) {
            if (!e.getValue().dear()) {
                out = e.getKey();
                break;
            }
            out = out == null ? e.getKey() : out;
        }
        if (of.remove(out) != null) {
            size--;
        }
        if (of.isEmpty()) {
            kinds.remove(k);
        }
    }

    boolean remove(String family, String id) {
        synchronized (this) {
            LinkedHashMap<String, Seen> of = id == null ? null : kinds.get(kind(family));
            if (of == null || of.remove(id) == null) {
                return false;
            }
            size--;
            if (of.isEmpty()) {
                kinds.remove(kind(family));
            }
            turn.incrementAndGet();
            return true;
        }
    }

    // ------------------------------------------------------------------ gone
    /** Order 5 is gone: that says nothing about user 5. */
    void gone(String family, String id) {
        if (id == null || id.isBlank()) {
            return;
        }
        String k = ANY.equals(family) ? ANY : kind(family);
        synchronized (this) {
            Set<String> was = gone.get(id);
            if (was != null && was.contains(k)) {
                return;
            }
            Set<String> now = new LinkedHashSet<>(was == null ? Set.of() : was);
            now.add(k);
            gone.put(id, Collections.unmodifiableSet(now));
            if (gone.size() > GONE) {
                Iterator<String> first = gone.keySet().iterator();
                first.next();
                first.remove();
            }
            turn.incrementAndGet();
        }
    }

    private Set<String> goneOf(String id) {
        synchronized (this) {
            return id == null ? null : gone.get(id);
        }
    }

    boolean isGone(String family, String id) {
        Set<String> of = goneOf(id);
        if (of == null) {
            return false;
        }
        String mine = kind(family);
        return of.contains(ANY) || of.contains(mine) || of.stream().anyMatch(f -> same(f, mine));
    }

    /** Of whatever kind. */
    boolean isGone(String id) {
        return goneOf(id) != null;
    }

    Set<String> goneIds() {
        synchronized (this) {
            return new LinkedHashSet<>(gone.keySet());
        }
    }

    /** It is there again, of every kind. */
    void back(String id) {
        synchronized (this) {
            if (id != null && gone.remove(id) != null) {
                turn.incrementAndGet();
            }
        }
    }

    /** It is there again, of this kind. */
    void back(String family, String id) {
        String mine = kind(family);
        while (true) {
            Set<String> was = goneOf(id);
            if (was == null) {
                return;
            }
            Set<String> now = new LinkedHashSet<>(was);
            if (!now.removeIf(f -> f.equals(ANY) || same(f, mine))) {
                return;
            }
            synchronized (this) {
                if (gone.get(id) != was) {
                    continue;                                                    // somebody else was quicker
                }
                if (now.isEmpty()) {
                    gone.remove(id);
                } else {
                    gone.put(id, Collections.unmodifiableSet(now));
                }
                turn.incrementAndGet();
                return;
            }
        }
    }

    /** These work from now on, or they do not any more. What is only known as gone gets a line of its own, unless nobody knows its kind. */
    public void turn(Collection<Entry> of, boolean works) {
        for (Entry e : of) {
            if (!works) {
                gone(e.family, e.id);
            } else if (ANY.equals(e.family)) {
                back(e.id);
            } else {
                add(e.family, e.id, null);
            }
        }
    }

    /** Nothing is known of these any more, also not that they are gone. */
    public void forget(Collection<Entry> of) {
        for (Entry e : of) {
            remove(e.family, e.id);
            if (ANY.equals(e.family)) {
                back(e.id);
            } else {
                back(e.family, e.id);
            }
        }
    }

    void nothingGone() {
        synchronized (this) {
            if (!gone.isEmpty()) {
                gone.clear();
                turn.incrementAndGet();
            }
        }
    }

    // ------------------------------------------------------------------ asking
    /** Every ID of this kind that should still work, {@code but} left out: those made here first, the newest first. */
    public List<String> live(String family, String but) {
        String mine = kind(family);
        List<String> pools = new ArrayList<>(like(mine));
        pools.sort(java.util.Comparator.comparing((String k) -> !k.equals(mine)).thenComparing(k -> !k.startsWith("/")));
        if (!mine.startsWith("/") && pools.stream().filter(k -> k.startsWith("/")).count() > 1) {
            pools.removeIf(k -> k.startsWith("/"));                              // "cart" could be either of two collections
        }
        Set<String> out = new LinkedHashSet<>();
        for (String pool : pools) {
            List<Map.Entry<String, Seen>> all;
            synchronized (this) {
                LinkedHashMap<String, Seen> of = kinds.get(pool);
                all = of == null ? new ArrayList<>() : new ArrayList<>(of.entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue())).toList());
            }
            if (pool.startsWith("/")) {
                Collections.reverse(all);
            }
            for (boolean made : new boolean[] {true, false}) {
                for (Map.Entry<String, Seen> e : all) {
                    if (made == MADE.equals(e.getValue().how) && !e.getKey().equals(but) && !out.contains(e.getKey()) && !isGone(mine, e.getKey())) {
                        out.add(e.getKey());
                    }
                }
            }
        }
        return new ArrayList<>(out);
    }

    /** Where it was seen, looked up in its own kind and then in those that may be the same; null = nowhere. */
    Entry source(String family, String id) {
        String mine = kind(family);
        Entry own = at(mine, id);
        return own != null ? own : like(mine).stream().map(k -> at(k, id)).filter(Objects::nonNull).findFirst().orElse(null);
    }

    Entry at(String family, String id) {
        String k = kind(family);
        synchronized (this) {
            LinkedHashMap<String, Seen> of = id == null ? null : kinds.get(k);
            Seen s = of == null ? null : of.get(id);
            return s == null || s.how.isEmpty() ? null : new Entry(k, id, s.how, s.api, s.status, s.atMs, false);
        }
    }

    /** Kind -> its IDs, in the order they came. */
    public Map<String, List<String>> all() {
        synchronized (this) {
            Map<String, List<String>> out = new LinkedHashMap<>();
            kinds.forEach((k, of) -> out.put(k, new ArrayList<>(of.keySet())));
            return out;
        }
    }

    /** How many it holds, of how many kinds, and how many IDs are known as gone, in the pool or not. */
    public record Count(int ids, int kinds, int gone) {
    }

    public Count count() {
        synchronized (this) {
            return new Count(size, kinds.size(), gone.size());
        }
    }

    /** Everything that is known, the newest of a kind first; then what is only known as gone. */
    public List<Entry> entries() {
        Map<String, LinkedHashMap<String, Seen>> now = new TreeMap<>();
        Map<String, Set<String>> out;
        synchronized (this) {
            kinds.forEach((k, of) -> now.put(k, new LinkedHashMap<>(of)));
            out = new LinkedHashMap<>(gone);
        }
        List<Entry> l = new ArrayList<>();
        Map<String, Set<String>> told = new LinkedHashMap<>();                   // "gone" that a line of the pool says already
        now.forEach((k, of) -> {
            List<Entry> mine = new ArrayList<>();
            of.forEach((id, s) -> {
                Set<String> from = out.get(id);
                Set<String> here = new LinkedHashSet<>(from == null ? Set.of() : from);
                here.removeIf(f -> !f.equals(ANY) && !same(f, k));
                told.computeIfAbsent(id, x -> new LinkedHashSet<>()).addAll(here);
                mine.add(new Entry(k, id, s.how, s.api, s.status, s.atMs, !here.isEmpty()));
            });
            Collections.reverse(mine);
            l.addAll(mine);
        });
        List<Entry> rest = new ArrayList<>();
        out.forEach((id, from) -> from.stream().filter(f -> !told.getOrDefault(id, Set.of()).contains(f)).forEach(f -> rest.add(new Entry(f, id, "", "", 0, 0, true))));
        rest.sort(java.util.Comparator.comparing(Entry::family).thenComparing(Entry::id));
        l.addAll(rest);
        return l;
    }

    // ------------------------------------------------------------------ taking back
    /** The pool at one moment. */
    public static final class Moment {
        private final Map<String, LinkedHashMap<String, Seen>> kinds = new LinkedHashMap<>();
        private final LinkedHashMap<String, Set<String>> gone;

        private Moment(IdPool p) {
            p.kinds.forEach((k, of) -> kinds.put(k, new LinkedHashMap<>(of)));
            gone = new LinkedHashMap<>(p.gone);
        }

        private boolean has(String kind, String id) {
            return kinds.containsKey(kind) && kinds.get(kind).containsKey(id);
        }
    }

    public Moment moment() {
        synchronized (this) {
            return new Moment(this);
        }
    }

    /** As it was before a change; what was seen or used up since the change stays. */
    public void undo(Moment before, Moment after) {
        synchronized (this) {
            Moment now = new Moment(this);
            kinds.clear();
            size = 0;
            before.kinds.forEach((k, of) -> of.forEach((id, s) -> {
                if (now.has(k, id) || !after.has(k, id)) {
                    put(k, id, now.has(k, id) && !Objects.equals(now.kinds.get(k).get(id), after.has(k, id) ? after.kinds.get(k).get(id) : null) ? now.kinds.get(k).get(id) : s);
                }
            }));
            now.kinds.forEach((k, of) -> of.forEach((id, s) -> {
                if (!after.has(k, id) && !before.has(k, id)) {
                    put(k, id, s);
                }
            }));
            Set<String> ids = new LinkedHashSet<>(before.gone.keySet());
            ids.addAll(now.gone.keySet());
            gone.clear();
            for (String id : ids) {
                Set<String> x = now.gone.get(id), then = after.gone.get(id);
                Set<String> is = Objects.equals(x, then) ? before.gone.get(id) : x;
                if (is != null) {
                    gone.put(id, is);
                }
            }
            turn.incrementAndGet();
        }
    }

    // ------------------------------------------------------------------ written down
    /** Two lists of IDs that came with one answer are one line. */
    public Map<String, Object> toMap() {
        synchronized (this) {
            saved = turn.get();
            Map<String, Object> m = new LinkedHashMap<>(), of = new LinkedHashMap<>();
            kinds.forEach((k, ids) -> {
                List<Object> runs = new ArrayList<>();
                Seen last = null;
                List<Object> run = null;
                for (Map.Entry<String, Seen> e : ids.entrySet()) {
                    Seen s = e.getValue();
                    if (last == null || !s.how.equals(last.how) || !s.api.equals(last.api) || s.status != last.status || s.atMs / 1000 != last.atMs / 1000) {
                        run = new ArrayList<>();
                        Map<String, Object> r = new LinkedHashMap<>();
                        if (!s.how.isEmpty()) {
                            r.put("how", s.how);
                            r.put("api", s.api);
                            r.put("status", s.status);
                            r.put("at", s.atMs);
                        }
                        r.put("ids", run);
                        runs.add(r);
                    }
                    last = s;
                    run.add(e.getKey());
                }
                of.put(k, runs);
            });
            if (!of.isEmpty()) {
                m.put("kinds", of);
            }
            Map<String, Object> no = new TreeMap<>();
            gone.forEach((id, from) -> from.forEach(f -> list(no, f).add(id)));
            if (!no.isEmpty()) {
                m.put("gone", no);
            }
            return m;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Map<String, Object> m, String key) {
        return (List<Object>) m.computeIfAbsent(key, k -> new ArrayList<>());
    }

    /** In place of everything that is here; null = nothing. What can not be read is left out. */
    void load(Map<String, Object> m) {
        synchronized (this) {
            kinds.clear();
            gone.clear();
            size = 0;
            Map<String, Object> from = m == null ? Map.of() : m;
            Json.obj(from, "kinds").forEach((k, runs) -> {
                if (!(runs instanceof Collection<?> l) || k.isBlank()) {
                    return;
                }
                for (Object o : l) {
                    if (o instanceof Map<?, ?> r && r.get("ids") instanceof Collection<?> ids) {
                        Seen s = r.get("how") instanceof String how && !how.isBlank() ? new Seen(how, r.get("api") instanceof String a ? a : "",
                                r.get("status") instanceof Number n ? n.intValue() : 0, r.get("at") instanceof Number n ? n.longValue() : 0) : Seen.NOWHERE;
                        for (Object id : ids) {
                            put(kind(k), id, s);
                        }
                    }
                }
            });
            Json.obj(from, "gone").forEach((f, ids) -> {
                if (ids instanceof Collection<?> l) {
                    l.stream().filter(IdPool::says).forEach(id -> gone.merge(String.valueOf(id), Set.of(f), (a, b) -> {
                        Set<String> both = new LinkedHashSet<>(a);
                        both.addAll(b);
                        return Collections.unmodifiableSet(both);
                    }));
                }
            });
            saved = turn.incrementAndGet();
        }
    }

    private static boolean says(Object id) {
        return (id instanceof String || id instanceof Number) && !String.valueOf(id).isBlank();
    }

    private void put(String k, Object id, Seen s) {
        if (says(id)) {
            LinkedHashMap<String, Seen> of = kinds.computeIfAbsent(k, x -> new LinkedHashMap<>());
            if (of.put(String.valueOf(id), s) == null) {
                size++;
                room(k, of);
            }
        }
    }

    /**
     * What two computers know, written as {@link #toMap}: {@code a} as it is, and what only {@code b} knows. Gone on one side is gone: the ID was used
     * up there. Unless the other side made it anew later, nobody can tell; then a send finds out.
     */
    public static Map<String, Object> join(Map<String, Object> a, Map<String, Object> b) {
        IdPool x = new IdPool(p -> p), y = new IdPool(p -> p);
        x.load(a);
        y.load(b);
        y.kinds.forEach((k, of) -> of.forEach((id, s) -> {
            if (x.kinds.getOrDefault(k, new LinkedHashMap<>()).get(id) == null) {
                x.put(k, id, s);
            }
        }));
        y.gone.forEach((id, from) -> from.forEach(f -> x.gone(f, id)));
        return x.toMap();
    }

    // ------------------------------------------------------------------ a file
    static final String HEAD = "resource,id,status";

    /** {@code only} says which lines. */
    public String csv(Predicate<Entry> only) {
        StringBuilder sb = new StringBuilder(HEAD).append('\n');
        List<Entry> l = new ArrayList<>(entries());
        Collections.reverse(l);                                                  // read again, the newest are the newest
        for (Entry e : l) {
            if (only.test(e)) {
                sb.append(cell(e.family)).append(',').append(cell(e.id)).append(',').append(e.gone ? "consumed" : "alive").append('\n');
            }
        }
        return sb.toString();
    }

    /** A sheet must not take an ID for a formula. */
    private static String cell(String s) {
        String t = !s.isEmpty() && "=+-@'".indexOf(s.charAt(0)) >= 0 ? "'" + s : s;
        return t.chars().anyMatch(c -> c == ',' || c == '"' || c == '\n' || c == '\r') ? "\"" + t.replace("\"", "\"\"") + "\"" : t;
    }

    /** The lines of such a file, "consumed" = gone. Without a head too; what is no line is left out. */
    public static List<Entry> read(String csv) {
        List<Entry> out = new ArrayList<>();
        for (List<String> r : rows(csv == null ? "" : csv.replaceFirst("^\uFEFF", ""))) {
            if (r.size() < 2 || r.get(0).equalsIgnoreCase("resource") && r.get(1).equalsIgnoreCase("id")) {
                continue;
            }
            String k = r.get(0), id = r.get(1).startsWith("'") ? r.get(1).substring(1) : r.get(1);
            if (!k.isEmpty() && !id.isEmpty()) {
                out.add(new Entry(ANY.equals(k) ? ANY : kind(k), id, "", "", 0, 0, r.size() > 2 && r.get(2).equalsIgnoreCase("consumed")));
            }
        }
        return out;
    }

    /** Commas or semicolons, as Excel writes them here. */
    private static List<List<String>> rows(String s) {
        int end = s.indexOf('\n');
        String first = end < 0 ? s : s.substring(0, end);
        char cut = first.indexOf(',') < 0 && first.indexOf(';') >= 0 ? ';' : ',';
        List<List<String>> out = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder c = new StringBuilder();
        boolean in = false;
        for (int i = 0; i <= s.length(); i++) {
            char x = i < s.length() ? s.charAt(i) : '\n';
            if (in && i < s.length()) {
                if (x != '"') {
                    c.append(x);
                } else if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                    c.append(x);
                    i++;
                } else {
                    in = false;
                }
            } else if (x == '"' && c.toString().isBlank()) {
                c.setLength(0);
                in = true;
            } else if (x == cut || x == '\n') {
                row.add(c.toString().trim());
                c.setLength(0);
                in = false;
                if (x == '\n') {
                    if (row.stream().anyMatch(v -> !v.isEmpty())) {
                        out.add(row);
                    }
                    row = new ArrayList<>();
                }
            } else {
                c.append(x);
            }
        }
        return out;
    }

    /** Every kind that is known, for a list to choose from. */
    public Set<String> kindsKnown() {
        Set<String> s = new TreeSet<>(names());
        synchronized (this) {
            gone.values().forEach(s::addAll);
        }
        s.remove(ANY);
        return s;
    }
}
