package themythofcrawl.project;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;

/**
 * V_16.16 (D): the number (STT) of an API of the project. It is given once, in the order the APIs were found, and stays: a new API
 * takes the next one, a removed API leaves a gap, and the same API has the same number in every account and on every computer.
 * With a standard Excel list its rows keep the number of the file; what is not in the file gets "+1", "+2"..., kept in the same way.
 * Pure: nothing is read or written here.
 */
public final class Numbers {
    public static final int MAX = 999_999;
    /** Stands for the APIs that stayed on another computer: holds their highest number, so that a new API here comes after them. */
    public static final String REST = "*";

    /**
     * What is known about one API.
     *
     * @param key  "GET /api/users/{id}", see {@link Engine#endpointKey}
     * @param n    its place in the order found, 0 = none yet
     * @param plus its place among the APIs outside the Excel list, 0 = none yet
     * @param hand typed or pasted by a person
     * @param at   when the number was given
     */
    public record Num(String key, int n, int plus, boolean hand, long at) {
        Num with(int no, int outside, boolean byHand) {
            return new Num(key, no, outside, byHand, at);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", key);
            m.put("n", n);
            m.put("plus", plus);
            m.put("hand", hand);
            return m;
        }

        public SyncRecord record(String by) {
            return SyncRecord.of(id(key), by, "", toMap(), by);
        }
    }

    /**
     * One API of the project as it is now.
     *
     * @param first    when it was found, see {@link #when}, {@link Long#MAX_VALUE} = nobody called it yet
     * @param standard it is a row of the Excel list
     * @param mine     found in a workspace on this computer
     * @param seenMs   for what others found: when they last said so
     */
    public record Api(String key, long first, boolean standard, boolean mine, long seenMs) {
    }

    /**
     * @param hand     new APIs wait for a number typed by a person
     * @param lockedAt numbers given before this do not change any more, 0 = not locked
     * @param list     there is an Excel list
     * @param team     others give numbers too: they have to be asked first, see {@link ProjectSync}
     * @param manager  this person looks after the project
     */
    public record How(boolean hand, long lockedAt, boolean list, boolean team, boolean manager, long now) {
    }

    /**
     * @param shown what everybody should see, by key
     * @param write what is new and has to be stored here
     * @param twice keys whose number another API has too, both given by hand
     * @param next  the number the next new API gets; {@code nextPlus} the same outside the Excel list
     */
    public record Given(Map<String, Num> shown, List<Num> write, Set<String> twice, int next, int nextPlus, Map<String, Num> have) {
    }

    /** One line of a change to look at before it is made. */
    public record Change(String key, int before, int after) {
    }

    /** One line somebody pasted. {@code key} "" = no API found for it. */
    public record Pasted(int line, int n, String method, String path, String key) {
    }

    /** What another member found and has no number: this computer waits so long for theirs, then gives one. */
    static final long WAIT_MS = 10 * 60_000;

    private Numbers() {
    }

    /**
     * When an API was found, only to be compared. A page calls several in the same millisecond: then the number in the workspace says which
     * one came first. One stored before JCrawl kept the time has only that number: they come before all others, in that order.
     */
    public static long when(long ms, int gid) {
        long no = Math.max(0, Math.min(gid, (1 << 20) - 1));
        return ms > 0 ? Math.min(ms, 1L << 42) << 20 | no : gid > 0 ? gid : Long.MAX_VALUE;
    }

    /** V_16.20: the time in {@link #when}, 0 = nobody kept it. */
    public static long ms(long when) {
        return when == Long.MAX_VALUE ? 0 : when >> 20;
    }

    /** What is shown for an API that is not a row of the Excel list. */
    public static String text(Num n, boolean list) {
        int v = n == null ? 0 : list ? n.plus : n.n;
        return v == 0 ? "" : (list ? "+" : "") + v;
    }

    public static String id(String key) {
        return SyncRecord.STT + ":" + key;
    }

    public static Map<String, Num> of(Collection<SyncRecord> records) {
        Map<String, Num> out = new HashMap<>();
        for (SyncRecord r : records) {
            if (SyncRecord.STT.equals(r.type()) && !r.deleted()) {
                String key = r.str("key");
                int n = whole(r.num("n")), plus = whole(r.num("plus"));
                if (!key.isEmpty() && (n > 0 || plus > 0)) {
                    out.put(key, new Num(key, n, plus, Boolean.parseBoolean(r.str("hand")), r.at()));
                }
            }
        }
        return out;
    }

    private static int whole(long n) {
        return n < 0 || n > MAX ? 0 : (int) n;
    }

    // ------------------------------------------------------------------ giving
    public static Given give(Collection<Api> apis, Map<String, Num> have, How how) {
        Map<String, Api> there = new LinkedHashMap<>();
        for (Api a : apis) {
            there.merge(a.key(), a, (x, y) -> new Api(x.key, Math.min(x.first, y.first), x.standard && y.standard, x.mine || y.mine,
                    Math.max(x.seenMs, y.seenMs)));
        }
        List<Api> order = new ArrayList<>(there.values());
        order.sort(Comparator.comparingLong(Api::first).thenComparing(Api::key));
        Map<String, Num> shown = new LinkedHashMap<>();
        for (Api a : order) {
            Num n = have.get(a.key);
            if (n != null) {
                shown.put(a.key, n);
            }
        }
        inherit(order, have, shown, how.now);
        Set<String> twice = settle(order, shown, have, how);

        int next = 1, plus = 1;
        for (Num n : have.values()) {              // also of APIs that are gone: a number is never given a second time
            next = Math.max(next, n.n + 1);
            plus = Math.max(plus, n.plus + 1);
        }
        for (Num n : shown.values()) {
            next = Math.max(next, n.n + 1);
            plus = Math.max(plus, n.plus + 1);
        }
        boolean first = have.isEmpty();
        List<Api> give = new ArrayList<>(order);
        if (!first) {                              // what cannot be stored here goes last, so that it takes no number away
            give.sort(Comparator.comparing((Api a) -> !may(a, false, how)));
        }
        for (Api a : give) {
            if (a.first == Long.MAX_VALUE && a.standard) {
                continue;                          // a row of the list nobody has called: not found yet
            }
            Num n = shown.getOrDefault(a.key, new Num(a.key, 0, 0, false, how.now));
            int no = n.n, outside = n.plus;
            if (no == 0 && !how.hand && next <= MAX) {
                no = next++;
            }
            if (outside == 0 && how.list && !a.standard && !how.hand && plus <= MAX) {
                outside = plus++;
            }
            if (no != n.n || outside != n.plus) {
                shown.put(a.key, n.with(no, outside, n.hand));
            }
        }
        List<Num> write = new ArrayList<>();
        for (Api a : order) {
            Num n = shown.get(a.key), was = have.get(a.key);
            if (n != null && !same(n, was) && may(a, first, how)) {
                write.add(n);
            }
        }
        return new Given(shown, write, twice, next, plus, have);
    }

    static boolean same(Num a, Num b) {
        return b != null && a.n == b.n && a.plus == b.plus && a.hand == b.hand;
    }

    /** Two computers must not number one API at the same time: whoever comes first numbers all there is, later who found the API. */
    private static boolean may(Api a, boolean first, How how) {
        return !how.team || first || a.mine || how.manager && how.now - a.seenMs > WAIT_MS;
    }

    /** An API whose path is written another way now (a part was marked as {id}, or taken apart again) goes on with its number. */
    private static void inherit(List<Api> order, Map<String, Num> have, Map<String, Num> shown, long now) {
        List<Api> without = order.stream().filter(a -> !shown.containsKey(a.key)).toList();
        if (without.isEmpty() || shown.size() == have.size()) {
            return;
        }
        Map<String, List<Num>> gone = new TreeMap<>();            // by method and number of parts: only those can be the same
        for (Num n : have.values()) {
            if (!shown.containsKey(n.key)) {
                gone.computeIfAbsent(form(n.key), k -> new ArrayList<>()).add(n);
            }
        }
        gone.values().forEach(l -> l.sort(Comparator.comparingInt((Num n) -> n.n == 0 ? Integer.MAX_VALUE : n.n).thenComparing(Num::key)));
        Set<String> taken = new HashSet<>();
        for (Api a : without) {
            Num from = null;
            int plus = 0;
            for (Num n : gone.getOrDefault(form(a.key), List.of())) {
                if (taken.contains(n.key) || !covers(a.key, n.key) && !covers(n.key, a.key)) {
                    continue;
                }
                from = from == null ? n : from;
                plus = plus == 0 || n.plus > 0 && n.plus < plus ? n.plus : plus;
                taken.add(n.key);
                if (covers(n.key, a.key)) {
                    break;                       // it was one line and is several now: each of them may not have it
                }
            }
            if (from != null) {
                shown.put(a.key, new Num(a.key, from.n, plus, from.hand, now));
            }
        }
    }

    private static String form(String key) {
        int sp = key.indexOf(' ');
        return key.substring(0, Math.max(0, sp)) + " " + key.chars().filter(c -> c == '/').count();
    }

    /** {@code wide} says {id} where {@code narrow} has a value, and the rest is the same. */
    static boolean covers(String wide, String narrow) {
        if (wide.equals(narrow) || wide.indexOf('{') < 0) {
            return false;
        }
        String[] a = wide.split("/", -1), b = narrow.split("/", -1);
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (!a[i].equals(b[i]) && !part(a[i]).matcher(b[i]).matches()) {
                return false;
            }
        }
        return true;
    }

    private static Pattern part(String s) {
        StringBuilder sb = new StringBuilder();
        int at = 0;
        for (int i = s.indexOf('{'); i >= 0; i = s.indexOf('{', at)) {
            int end = s.indexOf('}', i);
            if (end < 0) {
                break;
            }
            sb.append(Pattern.quote(s.substring(at, i))).append(".+");
            at = end + 1;
        }
        return Pattern.compile(sb.append(Pattern.quote(s.substring(at))).toString(), Pattern.DOTALL);
    }

    /**
     * Two APIs with one number, which happens when two people or two computers found something at the same time: the one typed by hand
     * keeps it, then the one that had it first; the other gets the next free number. Two typed by hand are left for the user to settle.
     */
    private static Set<String> settle(List<Api> order, Map<String, Num> shown, Map<String, Num> have, How how) {
        Set<String> twice = new HashSet<>();
        for (boolean outside : new boolean[] {false, true}) {
            Map<Integer, List<Num>> by = new TreeMap<>();
            for (Num n : shown.values()) {
                int v = outside ? n.plus : n.n;
                if (v > 0) {
                    by.computeIfAbsent(v, k -> new ArrayList<>()).add(n);
                }
            }
            int next = 1 + Math.max(have.values().stream().mapToInt(n -> outside ? n.plus : n.n).max().orElse(0),
                    by.keySet().stream().mapToInt(Integer::intValue).max().orElse(0));
            for (List<Num> l : by.values()) {
                if (l.size() < 2) {
                    continue;
                }
                l.sort(Comparator.comparing((Num n) -> !n.hand).thenComparingLong(Num::at).thenComparing(Num::key));
                for (Num n : l.subList(1, l.size())) {
                    if (n.hand || how.lockedAt > 0 && n.at <= how.lockedAt || next > MAX) {
                        twice.add(n.key);
                        twice.add(l.get(0).key);
                    } else {
                        shown.put(n.key, outside ? shown.get(n.key).with(shown.get(n.key).n, next++, n.hand)
                                : shown.get(n.key).with(next++, shown.get(n.key).plus, n.hand));
                    }
                }
            }
        }
        return twice;
    }

    // ------------------------------------------------------------------ changes by the user: look first, then store
    /** New numbers 1, 2, 3... in this order. {@code outside}: those of the APIs that are not in the Excel list. */
    public static List<Change> renumber(List<String> inOrder, Map<String, Num> now, boolean outside) {
        List<Change> out = new ArrayList<>();
        int i = 0;
        for (String key : inOrder) {
            Num n = now.get(key);
            out.add(new Change(key, n == null ? 0 : outside ? n.plus : n.n, ++i));
        }
        return out;
    }

    /** The same order without the gaps; what has no number goes last. */
    public static List<Change> close(Collection<String> keys, Map<String, Num> now, boolean outside) {
        List<String> l = new ArrayList<>(keys);
        l.sort(Comparator.comparingInt((String k) -> {
            Num n = now.get(k);
            int v = n == null ? 0 : outside ? n.plus : n.n;
            return v == 0 ? Integer.MAX_VALUE : v;
        }).thenComparing(Comparator.naturalOrder()));
        return renumber(l, now, outside);
    }

    /**
     * The numbers a person gave. An API that has one of them already gets the one that became free ({@code swap}), else the next free one.
     *
     * @param next see {@link Given#next}
     */
    public static List<Change> place(Map<String, Integer> wanted, Map<String, Num> now, boolean outside, boolean swap, int next) {
        List<Change> out = new ArrayList<>();
        Map<Integer, String> to = new HashMap<>();
        wanted.forEach((k, v) -> {
            to.put(v, k);
            out.add(new Change(k, value(now.get(k), outside), v));
        });
        int free = Math.max(next, wanted.values().stream().mapToInt(Integer::intValue).max().orElse(0) + 1);
        List<Num> others = new ArrayList<>(now.values());
        others.sort(Comparator.comparingInt((Num n) -> value(n, outside)).thenComparing(Num::key));
        for (Num n : others) {
            int v = value(n, outside);
            if (v == 0 || wanted.containsKey(n.key) || !to.containsKey(v)) {
                continue;
            }
            int back = swap && wanted.size() == 1 ? value(now.get(to.get(v)), outside) : 0;
            out.add(new Change(n.key, v, back > 0 ? back : free++));
        }
        return out;
    }

    static int value(Num n, boolean outside) {
        return n == null ? 0 : outside ? n.plus : n.n;
    }

    /**
     * What has to be stored for a change. A number that is given again is taken away from an API that is gone, so that it does not come
     * back with it.
     *
     * @param have  all that is stored, also of APIs that are gone
     * @param there the APIs of the project
     * @param all   everything is numbered anew: what is gone keeps no number
     */
    public static List<Num> store(List<Change> changes, Map<String, Num> have, Map<String, Num> there, boolean outside, boolean hand, boolean all, long at) {
        List<Num> out = new ArrayList<>();
        Set<Integer> given = new HashSet<>();
        for (Change c : changes) {
            Num n = there.getOrDefault(c.key, new Num(c.key, 0, 0, false, at));
            given.add(c.after);
            if (c.after != value(n, outside) || hand && !n.hand) {
                out.add(new Num(c.key, outside ? n.n : c.after, outside ? c.after : n.plus, hand, at));
            }
        }
        for (Num n : have.values()) {
            int v = value(n, outside);
            if (v > 0 && !there.containsKey(n.key) && !n.key.equals(REST) && (all || given.contains(v))) {
                out.add(new Num(n.key, outside ? n.n : 0, outside ? 0 : n.plus, false, at));
            }
        }
        return out;
    }

    /** Two computers put together. {@code kept}: APIs that have another number on the other computer and keep the one they have here. */
    public record Joined(List<Num> write, List<String> kept) {
    }

    /**
     * What another computer brought. The numbers here do not change, but where the other one changed a number that nobody changed here;
     * an API that is new here keeps the number it got there when it is free, else it gets the next one.
     *
     * @param mine     all that is stored here, also of APIs that are gone
     * @param theirs   all that is stored there
     * @param base     what both had when they were last the same; empty = they never were
     * @param lockedAt &gt; 0: no number changes any more
     */
    public static Joined join(Map<String, Num> mine, Map<String, Num> theirs, Map<String, Num> base, long lockedAt, long at) {
        Map<String, Num> out = new TreeMap<>();
        Set<String> kept = new java.util.TreeSet<>();
        for (boolean outside : new boolean[] {false, true}) {
            Map<String, Integer> take = new TreeMap<>();
            List<Num> fresh = new ArrayList<>();
            for (Num t : theirs.values()) {
                int c = value(t, outside), m = value(mine.get(t.key), outside), b = value(base.get(t.key), outside);
                if (t.key.equals(REST) || c == 0 || c == m) {
                    continue;
                }
                if (m == 0) {
                    fresh.add(t);
                } else if (c != b && m == b && lockedAt == 0) {
                    take.put(t.key, c);
                } else if (c != b) {
                    kept.add(t.key);
                }
            }
            Map<Integer, String> by = new HashMap<>();
            for (boolean again = true; again;) {             // a number that is not free after all stays where it is, which may take it from another one
                again = false;
                by.clear();
                for (Num n : mine.values()) {
                    int v = take.getOrDefault(n.key, value(n, outside));
                    String other = v == 0 ? null : by.putIfAbsent(v, n.key);
                    if (other != null && (take.containsKey(n.key) || take.containsKey(other))) {
                        String back = take.containsKey(n.key) ? n.key : other;
                        take.remove(back);
                        kept.add(back);
                        again = true;
                        break;
                    }
                }
            }
            int next = 1;
            for (Map<String, Num> l : List.of(mine, theirs)) {
                next = Math.max(next, 1 + l.values().stream().mapToInt(n -> value(n, outside)).max().orElse(0));
            }
            for (Map.Entry<String, Integer> x : take.entrySet()) {
                put(out, mine, x.getKey(), x.getValue(), outside, theirs.get(x.getKey()).hand, at);
            }
            Map<String, List<Num>> forms = new HashMap<>();
            if (!fresh.isEmpty()) {
                mine.values().forEach(n -> forms.computeIfAbsent(form(n.key), k -> new ArrayList<>()).add(n));
            }
            fresh.sort(Comparator.comparingInt((Num n) -> value(n, outside)).thenComparing(Num::key));
            for (Num t : fresh) {
                if (!mine.containsKey(t.key) && forms.getOrDefault(form(t.key), List.of()).stream().anyMatch(n -> covers(t.key, n.key) || covers(n.key, t.key))) {
                    continue;                                // the same API written another way: it goes on with its number, see inherit
                }
                int v = value(t, outside);
                if (by.putIfAbsent(v, t.key) == null) {
                    put(out, mine, t.key, v, outside, t.hand, at);
                } else if (next <= MAX) {
                    by.put(next, t.key);
                    put(out, mine, t.key, next++, outside, false, at);
                }
            }
        }
        return new Joined(new ArrayList<>(out.values()), new ArrayList<>(kept));
    }

    /** The project was copied from another computer: its numbers count here, what is only here makes room. */
    public static List<Num> adopt(Map<String, Num> mine, Map<String, Num> theirs, long at) {
        Map<String, Num> out = new TreeMap<>();
        theirs.forEach((k, n) -> {
            if (!n.equals(mine.get(k))) {
                out.put(k, n);
            }
        });
        for (boolean outside : new boolean[] {false, true}) {
            Set<Integer> given = new HashSet<>();
            theirs.values().forEach(n -> given.add(value(n, outside)));
            int next = 1 + Math.max(given.stream().mapToInt(Integer::intValue).max().orElse(0),
                    mine.values().stream().mapToInt(n -> value(n, outside)).max().orElse(0));
            List<Num> only = new ArrayList<>(mine.values().stream().filter(n -> !theirs.containsKey(n.key)).toList());
            only.sort(Comparator.comparingInt((Num n) -> value(n, outside)).thenComparing(Num::key));
            for (Num n : only) {
                if (value(n, outside) > 0 && given.contains(value(n, outside)) && next <= MAX) {
                    put(out, mine, n.key, next++, outside, n.hand, at);
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    private static void put(Map<String, Num> out, Map<String, Num> mine, String key, int v, boolean outside, boolean hand, long at) {
        Num n = out.getOrDefault(key, mine.getOrDefault(key, new Num(key, 0, 0, false, at)));
        out.put(key, new Num(key, outside ? n.n : v, outside ? v : n.plus, hand || n.hand && v == value(n, outside), at));
    }

    /** How many numbers between 1 and the highest nobody has. */
    public static int gaps(Collection<Num> now, boolean outside) {
        Set<Integer> used = new HashSet<>();
        int max = 0;
        for (Num n : now) {
            int v = outside ? n.plus : n.n;
            if (v > 0) {
                used.add(v);
                max = Math.max(max, v);
            }
        }
        return max - used.size();
    }

    // ------------------------------------------------------------------ a pasted list
    /**
     * Lines "STT, Method, Path" copied from Excel, a mail or another file. A line that says no number is left out; one whose API is not
     * known comes back with an empty key, so that the user can choose.
     */
    public static List<Pasted> paste(String text, Collection<String> keys) {
        List<Pasted> out = new ArrayList<>();
        Set<String> free = new java.util.LinkedHashSet<>(keys);
        int line = 0;
        for (String raw : Text.nz(text).split("\\R")) {
            line++;
            String s = raw.strip();
            if (s.isEmpty()) {
                continue;
            }
            String[] f = split(s);
            Integer no = null;
            String method = "", path = "";
            for (String x : f) {
                String v = x.strip().replaceAll("^\"|\"$", "").strip();
                if (no == null && path.isEmpty() && v.matches("\\+?\\d{1,6}(\\.0+)?[.)]?")) {
                    no = Integer.parseInt(v.replaceAll("^\\+|\\.0+$|[.)]$", ""));
                } else if (method.isEmpty() && METHODS.contains(v.toUpperCase(Locale.ROOT))) {
                    method = v.toUpperCase(Locale.ROOT);
                } else if (path.isEmpty() && (v.startsWith("/") || v.matches("(?i)https?://.+"))) {
                    path = v.replaceFirst("(?i)^https?://[^/]+", "");
                }
            }
            if (no == null || no < 1 || path.isEmpty() && method.isEmpty()) {
                continue;                            // the heading, a note, an empty row of Excel
            }
            String key = path.isEmpty() ? "" : find(method, path, free);
            free.remove(key);
            out.add(new Pasted(line, no, method, path, key));
        }
        return out;
    }

    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "TRACE", "CONNECT");

    private static String[] split(String s) {
        if (s.indexOf('\t') >= 0) {
            return s.split("\t");
        }
        if (s.indexOf(';') >= 0) {
            return s.split(";");
        }
        return s.indexOf(',') >= 0 ? s.split(",") : s.split("\\s+");
    }

    /** The API with this method and path, "" when there is none or more than one could be meant. */
    private static String find(String method, String path, Collection<String> keys) {
        String m = method.isEmpty() ? null : method + " ";
        String mine = Engine.endpointKey(method.isEmpty() ? "GET" : method, path);
        String p = mine.substring(mine.indexOf(' ') + 1);
        for (int look = 0; look < 2; look++) {
            String hit = null;
            for (String k : keys) {
                if (m != null && !k.startsWith(m)) {
                    continue;
                }
                String kp = k.substring(k.indexOf(' ') + 1);
                if (look == 0 ? kp.equals(p) : covers(kp, p) || covers(p, kp)) {
                    if (hit != null) {
                        return "";
                    }
                    hit = k;
                }
            }
            if (hit != null) {
                return hit;
            }
        }
        return "";
    }
}
