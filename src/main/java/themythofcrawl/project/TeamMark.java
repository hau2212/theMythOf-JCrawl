package themythofcrawl.project;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ThreadLocalRandom;

import themythofcrawl.core.ApiMatch.Rule;
import themythofcrawl.core.Json;

/**
 * V_16.14: one mark as the team knows it. Two versions of it can be put together in any order and any number of times with the same
 * result ({@link #with}), so it does not matter who wrote over whose version in the team sheet: whoever still knows something the
 * sheet does not writes it again.
 *
 * <p>A decision ("export" is kept apart, the mark exists) is a tag of its own. Taking it back names the tags it takes back, so what
 * somebody else decided meanwhile stays: apart wins over approved, an edited mark over a removed one.
 *
 * @param gen  a mark removed and made again starts anew: values approved before do not count any more
 * @param made decisions that this mark exists
 * @param keep value to the decisions that it is kept apart
 * @param ask  decisions that new values are asked about after all, against {@code all}
 */
record TeamMark(String host, String prefix, String name, List<String> pieces, long gen, Set<String> yes, Set<String> next, boolean all,
                Tags made, Map<String, Tags> keep, Tags ask) {

    /** Decisions made and taken back. */
    record Tags(Set<String> on, Set<String> off) {
        static final Tags NONE = new Tags(Set.of(), Set.of());

        boolean alive() {
            return !on.isEmpty();
        }

        Tags with(Tags o) {
            Set<String> dead = both(off, o.off), live = both(on, o.on);
            live.removeAll(dead);
            return new Tags(live, dead);
        }

        Tags decide() {
            Set<String> live = new TreeSet<>(on);
            live.add(Long.toString(ThreadLocalRandom.current().nextLong(1L << 40), 36));
            return new Tags(live, off);
        }

        Tags takeBack() {
            return new Tags(Set.of(), both(off, on));
        }

        Map<String, Object> toMap() {
            return Map.of("on", new ArrayList<Object>(on), "off", new ArrayList<Object>(off));
        }

        static Tags of(Map<String, Object> m) {
            return new Tags(set(m, "on"), set(m, "off"));
        }
    }

    static TeamMark blank(Rule r) {
        return new TeamMark(r.host(), r.prefix(), r.name(), r.pieces(), 0, Set.of(), Set.of(), false, Tags.NONE, Map.of(), Tags.NONE);
    }

    boolean alive() {
        return made.alive();
    }

    Set<String> kept() {
        Set<String> out = new TreeSet<>();
        keep.forEach((v, t) -> {
            if (t.alive()) {
                out.add(v);
            }
        });
        return out;
    }

    TeamMark with(TeamMark o) {
        TeamMark a = gen >= o.gen ? this : o, b = a == this ? o : this;
        boolean same = a.gen == b.gen;
        Map<String, Tags> k = new TreeMap<>(a.keep);
        b.keep.forEach((v, t) -> k.merge(v, t, Tags::with));
        return new TeamMark(host, prefix, name, pieces, a.gen, same ? both(a.yes, b.yes) : a.yes, same ? both(a.next, b.next) : a.next,
                a.all || same && b.all, a.made.with(b.made), k, a.ask.with(b.ask));
    }

    /**
     * What the user of this computer decided since: {@code r} is the mark as it is now, null = removed.
     *
     * @param values false = the values that are new in {@code r} joined by themselves, that is no decision
     */
    TeamMark decided(Rule r, boolean values) {
        if (r == null) {
            return alive() ? new TeamMark(host, prefix, name, pieces, gen, yes, next, all, made.takeBack(), keep, ask) : this;
        }
        boolean fresh = !alive() || values && remade(r);
        Set<String> had = kept();
        Map<String, Tags> k = new TreeMap<>(keep);
        had.stream().filter(v -> !r.keep().contains(v)).forEach(v -> k.put(v, k.get(v).takeBack()));
        r.keep().stream().filter(v -> !had.contains(v)).forEach(v -> k.put(v, k.getOrDefault(v, Tags.NONE).decide()));
        boolean every = !fresh && all && !ask.alive();
        Set<String> y = fresh ? new TreeSet<>(r.yes()) : values ? both(yes, r.yes()) : yes;
        Set<String> n = fresh ? new TreeSet<>(r.next()) : both(next, r.next());
        boolean changed = fresh || !had.equals(r.keep()) || !y.equals(yes) || !n.equals(next) || every != r.all();
        return !changed ? this : new TeamMark(host, prefix, name, pieces, fresh ? gen + 1 : gen, y, n, (!fresh && all) || r.all(), made.decide(), k,
                r.all() ? ask.takeBack() : every ? ask.decide() : ask);
    }

    /**
     * V_16.16: a value or an ending is gone and nobody keeps it apart: the mark was taken back and made again since the last time.
     * What was approved then must not come back, it would merge APIs the user has just taken apart.
     */
    private boolean remade(Rule r) {
        Set<String> y = new TreeSet<>(yes);
        y.removeAll(r.keep());
        y.removeAll(kept());
        return !r.yes().containsAll(y) || !r.next().containsAll(next);
    }

    /** The mark for the engine; {@code mine} are values that joined it here by themselves. */
    Rule rule(Set<String> mine) {
        Set<String> k = kept(), y = both(yes, mine);
        y.removeAll(k);
        return new Rule(host, prefix, name, pieces, y, k, next, all && !ask.alive());
    }

    private static Set<String> both(Set<String> a, Set<String> b) {
        Set<String> out = new TreeSet<>(a);
        out.addAll(b);
        return out;
    }

    // ------------------------------------------------------------------ disk and team sheet
    /** @param max at most so many characters of approved values: a value left out is asked about on the other computers */
    Map<String, Object> toMap(int max) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("host", host);
        m.put("prefix", prefix);
        m.put("name", name);
        m.put("pieces", new ArrayList<Object>(pieces));
        m.put("gen", gen);
        List<Object> some = new ArrayList<>();
        int n = 0;
        for (String v : new TreeSet<>(yes)) {
            n += v.length() + 3;
            if (n > max) {
                break;
            }
            some.add(v);
        }
        m.put("yes", some);
        m.put("next", new ArrayList<Object>(new TreeSet<>(next)));
        m.put("all", all);
        m.put("made", made.toMap());
        Map<String, Object> k = new LinkedHashMap<>();
        keep.forEach((v, t) -> k.put(v, t.toMap()));
        m.put("keep", k);
        m.put("ask", ask.toMap());
        return m;
    }

    @SuppressWarnings("unchecked")
    static TeamMark of(Map<String, Object> m) {
        List<String> pieces = Json.list(m, "pieces").stream().map(String::valueOf).toList();
        Map<String, Tags> keep = new TreeMap<>();
        Json.obj(m, "keep").forEach((v, t) -> {
            if (t instanceof Map<?, ?> x) {
                keep.put(v, Tags.of((Map<String, Object>) x));
            }
        });
        return new TeamMark(Json.str(m, "host", "*"), Json.str(m, "prefix", ""), Json.str(m, "name", "id"), pieces.size() < 2 ? List.of("", "") : pieces,
                Json.num(m, "gen", 0), set(m, "yes"), set(m, "next"), Json.bool(m, "all", false), Tags.of(Json.obj(m, "made")), keep,
                Tags.of(Json.obj(m, "ask")));
    }

    private static Set<String> set(Map<String, Object> m, String key) {
        Set<String> out = new TreeSet<>();
        Json.list(m, key).forEach(v -> out.add(String.valueOf(v)));
        return out;
    }
}
