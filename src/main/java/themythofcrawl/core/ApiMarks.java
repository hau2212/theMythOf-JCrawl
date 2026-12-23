package themythofcrawl.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import themythofcrawl.core.ApiMatch.Rule;

/**
 * V_16.14 "mẫu đã đánh dấu": the marks of the user, which part of a path changes. Written to disk, and those of two computers
 * put together (a team: {@code project.TeamMark}).
 */
public final class ApiMarks {
    private ApiMarks() {
    }

    // ------------------------------------------------------------------ disk
    public static Map<String, Object> toMap(Rule r) {
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("host", r.host());
        x.put("prefix", r.prefix());
        x.put("name", r.name());
        x.put("pieces", new ArrayList<Object>(r.pieces()));
        x.put("yes", new ArrayList<Object>(new TreeSet<>(r.yes())));
        x.put("keep", new ArrayList<Object>(new TreeSet<>(r.keep())));
        x.put("next", new ArrayList<Object>(new TreeSet<>(r.next())));
        x.put("all", r.all());
        return x;
    }

    public static Rule fromMap(Map<String, Object> x) {
        List<String> pieces = texts(x, "pieces");
        return new Rule(Json.str(x, "host", "*"), Json.str(x, "prefix", ""), Json.str(x, "name", "id"),
                pieces.size() < 2 ? List.of("", "") : pieces, new TreeSet<>(texts(x, "yes")), new TreeSet<>(texts(x, "keep")),
                new TreeSet<>(texts(x, "next")), Json.bool(x, "all", false));
    }

    private static List<String> texts(Map<String, Object> m, String key) {
        return Json.list(m, key).stream().map(String::valueOf).toList();
    }

    // ------------------------------------------------------------------ putting together
    /** Adds a mark, or its values to the mark that is there at the same place. */
    public static void join(List<Rule> all, Rule r) {
        for (int i = 0; i < all.size(); i++) {
            Rule x = all.get(i);
            if (ApiIndex.id(x).equals(ApiIndex.id(r))) {
                Set<String> yes = new TreeSet<>(x.yes()), keep = new TreeSet<>(x.keep()), next = new TreeSet<>(x.next());
                keep.addAll(r.keep());
                keep.removeAll(r.yes());
                yes.addAll(r.yes());
                yes.removeAll(keep);
                next.addAll(r.next());
                all.set(i, new Rule(x.host(), x.prefix(), x.name(), x.pieces(), yes, keep, next, x.all() || r.all()));
                return;
            }
        }
        all.add(r);
    }

    /**
     * The marks of both sides. A value one side approved and the other keeps apart stays apart: an API too many can be seen, one
     * that is hidden in another cannot.
     *
     * @param common both once had {@code mineWas} and {@code theirWas}
     * @param odd    gets the values both sides decided differently
     */
    public static List<Rule> merge(List<Rule> mine, List<Rule> their, List<Rule> mineWas, List<Rule> theirWas, boolean common,
                                   Set<String> odd) {
        Map<String, Rule> m = byId(mine), o = byId(their), mw = byId(mineWas), ow = byId(theirWas);
        Map<String, Rule> r = new LinkedHashMap<>(m);
        if (common) {
            for (String k : ow.keySet()) {
                if (!o.containsKey(k) && m.containsKey(k) && m.get(k).equals(mw.get(k))) {
                    r.remove(k);
                }
            }
        }
        o.forEach((k, y) -> {
            if (y.equals(ow.get(k))) {
                return;
            }
            Rule x = m.get(k);
            r.put(k, x == null ? y : both(x, y, mw.get(k), ow.get(k), odd));
        });
        // the same place under two names: one mark when they have a value in common, else nobody knows whether they mean the same
        List<Rule> out = new ArrayList<>();
        r.forEach((k, x) -> {
            for (int i = 0; i < out.size(); i++) {
                Rule z = out.get(i);
                if (!(m.containsKey(k) && m.containsKey(ApiIndex.id(z))) && place(z).equals(place(x)) && z.yes().stream().anyMatch(x.yes()::contains)) {
                    out.set(i, both(z, new Rule(x.host(), z.prefix(), z.name(), x.pieces(), x.yes(), x.keep(), x.next(), x.all()), null, null, odd));
                    return;
                }
            }
            out.add(x);
        });
        return out;
    }

    private static String place(Rule r) {
        return r.host() + " " + r.prefix().replaceAll("\\{[^/{}]*\\}", "{}") + "/" + String.join("{}", r.pieces());
    }

    private static Map<String, Rule> byId(List<Rule> l) {
        Map<String, Rule> m = new LinkedHashMap<>();
        l.forEach(r -> m.put(ApiIndex.id(r), r));
        return m;
    }

    private static Rule both(Rule x, Rule y, Rule xw, Rule yw, Set<String> odd) {
        Set<String> all = new TreeSet<>(x.yes());
        all.addAll(x.keep());
        all.addAll(y.yes());
        all.addAll(y.keep());
        Set<String> yes = new TreeSet<>(), keep = new TreeSet<>();
        for (String v : all) {
            int a = says(x, v), b = says(y, v);
            boolean mine = a != says(xw, v), their = b != says(yw, v);
            int now = !their ? a : !mine || a == b ? b : Math.min(a, b);
            if (their && mine && a * b < 0) {
                odd.add(v);
            }
            (now > 0 ? yes : now < 0 ? keep : new TreeSet<String>()).add(v);
        }
        Set<String> next = new TreeSet<>();
        next.addAll(x.next());
        next.addAll(y.next());
        boolean every = x.all() == y.all() ? x.all() : yw != null && y.all() != yw.all() ? y.all() : xw != null && x.all() != xw.all() && x.all();
        return new Rule(x.host(), x.prefix(), x.name(), x.pieces(), yes, keep, next, every);
    }

    /** 1 = one of the values, -1 = kept apart, 0 = nothing said. */
    private static int says(Rule r, String v) {
        return r == null ? 0 : r.keep().contains(v) ? -1 : r.yes().contains(v) ? 1 : 0;
    }
}
