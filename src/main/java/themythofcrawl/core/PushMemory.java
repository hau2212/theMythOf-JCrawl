package themythofcrawl.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * V_16.16: what was written to the tracking server, by round, so that closing Burp does not forget it: the server only adds, and the same
 * copy written twice stays there twice. Holds a hash of the messages, the address of the API and the time, never a message. Part of the
 * workspace.
 */
public final class PushMemory {
    /** After so many readings of the round without it, the API is said to be not showing up. */
    public static final int LONG = 3;
    static final int MAX = 20_000;

    /** {@code address}: see {@link ApiIndex#exact}. */
    public record Sent(String address, long at) {
    }

    private final Runnable changed;
    /** By round, by hash of the messages. */
    private final Map<String, Map<String, Sent>> rounds = new TreeMap<>();
    /** How often the round was read since, up to {@link #LONG}; by round and hash. */
    private final Map<String, Map<String, Integer>> reads = new HashMap<>();

    /** {@link #sent}, by round, until something changes. */
    private final Map<String, Map<String, Integer>> apis = new HashMap<>();

    public PushMemory(Runnable changed) {
        this.changed = changed;
    }

    public void add(String round, String hash, String address, long at) {
        synchronized (this) {
            Map<String, Sent> m = rounds.computeIfAbsent(round, k -> new LinkedHashMap<>());
            m.remove(hash);
            m.put(hash, new Sent(address, at));
            if (m.size() > MAX) {
                m.remove(m.keySet().iterator().next());
            }
            reads.computeIfAbsent(round, k -> new HashMap<>()).put(hash, 0);
            apis.clear();
        }
        changed.run();
    }

    /** This very copy is in the round. */
    public synchronized boolean has(String round, String hash) {
        return rounds.getOrDefault(round, Map.of()).containsKey(hash);
    }

    /** When something was pushed into the round last; 0 = never. */
    public synchronized long lastAt(String round) {
        return rounds.getOrDefault(round, Map.of()).values().stream().mapToLong(Sent::at).max().orElse(0);
    }

    /** The round was read from the server just now. */
    public void read(String round) {
        boolean[] any = {false};
        synchronized (this) {
            Map<String, Integer> r = reads.computeIfAbsent(round, k -> new HashMap<>());
            rounds.getOrDefault(round, Map.of()).keySet().forEach(h -> {
                int n = r.getOrDefault(h, 0);
                if (n < LONG) {
                    r.put(h, n + 1);
                    any[0] = true;
                }
            });
            apis.clear();
        }
        if (any[0]) {
            changed.run();
        }
    }

    /** Address of every API pushed into this round -> how often the round was read since the last time. */
    public synchronized Map<String, Integer> sent(String round) {
        return apis.computeIfAbsent(round, k -> {
            Map<String, Integer> out = new HashMap<>(), r = reads.getOrDefault(round, Map.of());
            rounds.getOrDefault(round, Map.of()).forEach((h, s) -> out.merge(s.address, r.getOrDefault(h, 0), Math::min));
            return Map.copyOf(out);
        });
    }

    // ------------------------------------------------------------------ on disk
    /** Null = nothing was pushed. */
    public synchronized Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        rounds.forEach((round, hs) -> {
            Map<String, Object> x = new LinkedHashMap<>();
            hs.forEach((h, s) -> x.put(h, List.of(s.address, s.at)));
            m.put(round, x);
        });
        return m.isEmpty() ? null : m;
    }

    /** Apart from the rest: reading the round is no change to the workspace. */
    public synchronized Map<String, Object> readsToMap() {
        Map<String, Object> m = new TreeMap<>();
        reads.forEach((round, hs) -> {
            Map<String, Object> x = new TreeMap<>();
            hs.forEach((h, n) -> {
                if (n > 0) {
                    x.put(h, (long) n);
                }
            });
            if (!x.isEmpty()) {
                m.put(round, x);
            }
        });
        return m.isEmpty() ? null : m;
    }

    public synchronized void open(Map<String, Object> m, Map<String, Object> read) {
        rounds.clear();
        reads.clear();
        apis.clear();
        m.forEach((round, v) -> {
            Map<String, Sent> hs = new LinkedHashMap<>();
            Map<String, Integer> r = new HashMap<>();
            Json.obj(m, round).forEach((h, s) -> {
                if (s instanceof List<?> l && l.size() == 2 && l.get(1) instanceof Number at) {
                    hs.put(h, new Sent(String.valueOf(l.get(0)), at.longValue()));
                    r.put(h, (int) Json.num(Json.obj(read, round), h, 0));
                }
            });
            rounds.put(round, hs);
            reads.put(round, r);
        });
    }

    /** What both computers pushed. */
    public static Map<String, Object> join(Map<String, Object> a, Map<String, Object> b) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map<String, Object> m : List.of(a, b)) {
            m.keySet().forEach(round -> {
                Map<String, Object> x = new LinkedHashMap<>(Json.obj(out, round));
                Json.obj(m, round).forEach(x::putIfAbsent);
                out.put(round, x);
            });
        }
        return out;
    }

    /** Only what is about these addresses. */
    public static Map<String, Object> only(Map<String, Object> m, Set<String> addresses) {
        Map<String, Object> out = new LinkedHashMap<>();
        m.keySet().forEach(round -> {
            Map<String, Object> x = new LinkedHashMap<>(Json.obj(m, round));
            x.values().removeIf(s -> !(s instanceof List<?> l) || l.isEmpty() || !addresses.contains(String.valueOf(l.get(0))));
            if (!x.isEmpty()) {
                out.put(round, x);
            }
        });
        return out;
    }

    /** Whether any of these addresses is in {@code sent}; how often the round was read since, -1 = none is. */
    public static int since(Map<String, Integer> sent, Collection<String> addresses) {
        int n = -1;
        for (String a : addresses) {
            Integer r = sent.get(a);
            n = r == null ? n : n < 0 ? r : Math.min(n, r);
        }
        return n;
    }
}
