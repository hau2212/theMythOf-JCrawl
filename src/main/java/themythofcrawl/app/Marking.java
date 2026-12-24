package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMarks;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.ApiMatch.Rule;
import themythofcrawl.core.MarkDraft;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/**
 * V_16.14: what the user does with the parts of a path that change: highlight, answer a question, take apart again, and bring a
 * workspace of before V_16.14 to the new way of comparing. Everything here is slow: not on the EDT.
 */
public final class Marking {
    /** One path of one site. */
    public record Where(String host, String path) {
        public static Where of(ApiGroup g) {
            return new Where(ApiIndex.host(g.protocol(), g.host(), g.port()), g.path());
        }

        public static Where of(Service s, String path) {
            return new Where(ApiIndex.host(s.protocol(), s.host(), s.port()), path);
        }
    }

    /**
     * One row of "Các mẫu đã đánh dấu".
     *
     * @param template "/api/users/{user}", or the pattern of a workspace of before V_16.14
     * @param host     "*" = every host
     * @param paths    how many paths are one API because of it
     * @param itself   how many of them came by themselves after the mark was made
     * @param odd      approved values whose reply is another kind
     * @param apart    values kept apart; a row without paths only says "not the same"
     * @param marks    the marks that go when it is taken apart
     * @param example  a path to open the dialog with, null = none captured
     */
    public record Line(String template, String host, int paths, int itself, Set<String> odd, int apart, Set<String> marks, Where example) {
    }

    private final Engine e;
    private final SameApi same;

    public Marking(Engine e) {
        this.e = e;
        this.same = e.sameApi();
    }

    /** What is known about this path now. */
    public MarkDraft draft(Where w) {
        return draft(w, List.of());
    }

    /** {@code also}: calls of Burp's history that were not captured. */
    public MarkDraft draft(Where w, Collection<ApiMatch.Call> also) {
        return same.index().draft(w.host(), w.path(), also);
    }

    /** What the list of APIs becomes. {@code look} comes from {@link #draft}. */
    public MarkDraft.Effect effect(MarkDraft.Look look) {
        ApiIndex x = same.index();
        List<Rule> now = x.rules(), then = look.all(now);
        Set<String> hosts = new HashSet<>();
        for (Rule r : then) {
            if (!now.contains(r)) {
                hosts.add(r.host());
            }
        }
        for (Rule r : now) {
            if (!then.contains(r)) {
                hosts.add(r.host());
            }
        }
        Map<String, String> before = x.keys();
        Set<String> names = new HashSet<>();
        before.keySet().forEach(k -> names.add(site(k)));
        names.removeIf(n -> !hosts.contains("*") && !hosts.contains(ApiMatch.host(n)));
        return MarkDraft.Effect.of(before, x.preview(then, names));
    }

    /** Saves what the user saw: worked out again with what is known at that moment. */
    public SameApi.Edit save(Where w, MarkDraft.Choice c) {
        return save(w, c, List.of());
    }

    public SameApi.Edit save(Where w, MarkDraft.Choice c, Collection<ApiMatch.Call> also) {
        MarkDraft.Choice strict = new MarkDraft.Choice(c.marks(), c.off(), c.ticks(), c.everyHost(), c.all(), true);
        return same.edit(now -> draft(w, also).look(strict).all(now), "đánh dấu " + w.path());
    }

    /** "Gộp thành một API": what the question is about is one variable. */
    public SameApi.Edit accept(ApiMatch.Ask q, String name) {
        return same.edit(now -> {
            List<Rule> out = new ArrayList<>(now);
            ApiMarks.join(out, q.rule(name));
            return out;
        }, "gộp thành một API ở " + q.prefix());
    }

    /** V_16.17: "GET /api/u/{id}/orders": the paths that match each of these are one API, all in one change. */
    public SameApi.Edit templates(List<String> of) {
        if (same.old()) {
            int n = 0;
            for (String pp : of) {
                n += same.addPattern(pp.substring(0, pp.indexOf(' ')), pp.substring(pp.indexOf(' ') + 1));
            }
            return new SameApi.Edit(List.of(), List.of(), n);
        }
        return same.edit(now -> {
            List<Rule> out = new ArrayList<>(now);
            of.forEach(pp -> same.marksOf(pp).forEach(r -> ApiMarks.join(out, r)));
            return out;
        }, "gộp theo " + of.size() + " mẫu gợi ý");
    }

    /** "These are not one variable": nothing is merged there, and it is not asked again. */
    public SameApi.Edit refuse(ApiMatch.Ask q) {
        Set<String> no = new TreeSet<>(q.values());
        no.addAll(q.apart().keySet());
        no.addAll(q.others());
        return same.edit(now -> {
            List<Rule> out = new ArrayList<>(now);
            ApiMarks.join(out, Rule.whole(q.host(), q.prefix(), q.var().isEmpty() ? "id" : q.var(), Set.of(), no, Set.of()));
            return out;
        }, "để riêng các giá trị ở " + q.prefix());
    }

    /** "Tách lại". */
    public SameApi.Edit remove(Line l) {
        if (same.old()) {
            int n = same.removePattern(l.template());
            return new SameApi.Edit(List.of(), List.of(), n);
        }
        return same.edit(now -> now.stream().filter(r -> !l.marks().contains(ApiIndex.id(r))).toList(), "tách lại " + l.template());
    }

    /** Takes one change back; marks changed by somebody else since stay as they are now. */
    public SameApi.Edit undo(SameApi.Edit d) {
        Map<String, Rule> was = byId(d.before()), then = byId(d.after());
        return same.edit(now -> {
            if (Set.copyOf(now).equals(Set.copyOf(d.after()))) {
                return d.before();
            }
            Map<String, Rule> out = new LinkedHashMap<>(byId(now));
            Set<String> all = new TreeSet<>(was.keySet());
            all.addAll(then.keySet());
            for (String id : all) {
                if (java.util.Objects.equals(was.get(id), then.get(id)) || !still(out.get(id), then.get(id))) {
                    continue;
                }
                if (was.containsKey(id)) {
                    out.put(id, was.get(id));
                } else {
                    out.remove(id);
                }
            }
            return new ArrayList<>(out.values());
        }, "hoàn tác");
    }

    /** The mark as this change left it, but for values that came by themselves since. */
    private boolean still(Rule now, Rule then) {
        if (now == null || then == null || now.equals(then)) {
            return now == then || now != null && now.equals(then);
        }
        Set<String> more = new HashSet<>(now.yes());
        more.removeAll(then.yes());
        more.removeAll(same.index().grown(ApiIndex.id(now)));
        boolean apart = !then.all() && then.yes().isEmpty();     // it only keeps values apart: what stands behind them does not matter
        return more.isEmpty() && now.equals(new Rule(then.host(), then.prefix(), then.name(), then.pieces(), now.yes(), then.keep(), apart ? now.next() : then.next(), then.all()));
    }

    /** {@link #undo} left something as it is because somebody else changed it meanwhile. */
    public static boolean kept(SameApi.Edit d, SameApi.Edit undone) {
        return !Set.copyOf(d.before()).equals(Set.copyOf(d.after())) && Set.copyOf(undone.before()).equals(Set.copyOf(undone.after()));
    }

    private static Map<String, Rule> byId(List<Rule> l) {
        Map<String, Rule> out = new LinkedHashMap<>();
        l.forEach(r -> out.put(ApiIndex.id(r), r));
        return out;
    }

    // ------------------------------------------------------------------ the list of marks
    /** One row per way through the marks: /api/{session}/shelf/{danhmuc}/item/{sanpham} is one row, not three. */
    public List<Line> lines() {
        if (same.old()) {
            return same.patterns().stream().map(p -> new Line(p, "*", 0, 0, Set.of(), 0, Set.of(p), null)).toList();
        }
        ApiIndex x = same.index();
        List<Rule> rules = x.rules();
        Map<Rule, String> full = new LinkedHashMap<>();
        rules.forEach(r -> full.put(r, r.prefix() + "/" + r.seg()));
        Map<Rule, List<Rule>> above = new HashMap<>();
        for (Rule r : rules) {
            List<Rule> up = rules.stream().filter(o -> o != r && !o.yes().isEmpty() && hosts(o, r) && (r.prefix() + "/").startsWith(full.get(o) + "/")).toList();
            above.put(r, up);
        }
        Set<Rule> inner = new HashSet<>();
        above.values().forEach(inner::addAll);
        Map<Rule, Integer> used = new HashMap<>();
        for (Rule r : rules) {
            if (!inner.contains(r)) {
                above.get(r).forEach(o -> used.merge(o, 1, Integer::sum));
            }
        }
        Map<String, String> keys = x.keys();
        Map<String, Set<String>> odd = x.conflicts();
        Map<String, Map<String, Boolean>> itself = x.absorbed();
        List<Line> out = new ArrayList<>();
        for (Rule r : rules) {
            if (inner.contains(r)) {
                continue;
            }
            Set<String> marks = new TreeSet<>(Set.of(ApiIndex.id(r))), paths = new TreeSet<>(), strange = new TreeSet<>();
            above.get(r).stream().filter(o -> used.get(o) == 1).forEach(o -> marks.add(ApiIndex.id(o)));
            String[] example = new String[1];
            String at = full.get(r) + "/";
            keys.forEach((exact, key) -> {
                String host = site(exact);
                if ((r.host().equals("*") || r.host().equals(ApiMatch.host(host))) && !r.yes().isEmpty() && (ApiIndex.template(key) + "/").startsWith(at)
                        && paths.add(host + ApiIndex.template(exact)) && (example[0] == null || exact.length() < example[0].length())) {
                    example[0] = exact;
                }
            });
            int own = 0;
            List<Rule> way = new ArrayList<>(above.get(r));
            way.add(r);
            for (Rule o : way) {
                odd.entrySet().stream().filter(c -> about(c.getKey(), o)).forEach(c -> strange.addAll(c.getValue()));
                own += itself.entrySet().stream().filter(c -> about(c.getKey(), o)).mapToInt(c -> c.getValue().size()).sum();
            }
            out.add(new Line(full.get(r), r.host(), paths.size(), own, strange, r.keep().size(), marks, example[0] == null ? place(r, keys.keySet())
                    : new Where(site(example[0]), ApiIndex.template(example[0]))));
        }
        out.sort(java.util.Comparator.comparing((Line l) -> l.paths() == 0).thenComparing(Line::template).thenComparing(Line::host));
        return out;
    }

    /** A captured path with one of the values the mark names. */
    private static Where place(Rule r, Collection<String> calls) {
        int d = (int) r.prefix().chars().filter(c -> c == '/').count();
        for (String exact : calls) {
            String host = site(exact), path = ApiIndex.template(exact);
            List<String> s = ApiMatch.segments(path);
            if ((r.host().equals("*") || r.host().equals(ApiMatch.host(host))) && s.size() > d && (r.keep().contains(s.get(d)) || r.yes().contains(s.get(d)))
                    && path.startsWith(r.prefix().contains("{") ? r.prefix().substring(0, r.prefix().indexOf('{')) : r.prefix() + "/")) {
                return new Where(host, path);
            }
        }
        return null;
    }

    /** "https://host /api/users/{user}" is about this mark. */
    private static boolean about(String place, Rule r) {
        String at = place.substring(place.indexOf(' ') + 1);
        return at.equals(r.prefix() + "/" + r.seg()) && (r.host().equals("*") || place.startsWith(r.host() + " "));
    }

    /** "https://host:443" of "GET|https://host:443|/path". */
    private static String site(String key) {
        return key.substring(key.indexOf('|') + 1, key.indexOf("|/"));
    }

    private static boolean hosts(Rule above, Rule r) {
        return above.host().equals("*") || above.host().equals(r.host());
    }

    // ------------------------------------------------------------------ questions
    /** The questions that are open and can be shown, the clearest first. */
    public List<ApiMatch.Ask> asks() {
        return same.old() ? List.of() : same.index().asks();
    }

    public ApiIndex.Question open(ApiMatch.Ask q) {
        return same.index().open(q);
    }

    // ------------------------------------------------------------------ a workspace of before V_16.14
    /** Makes a copy of the workspace ({@code copy} gives its empty storage), then compares the new way. Returns how many lines went into another one. */
    public int upgrade(Supplier<Storage> copy) {
        if (!same.old()) {
            return 0;
        }
        if (copy != null) {
            Storage st = copy.get();
            try {
                e.copyTo(st);
            } finally {
                st.close();
            }
        }
        int n = same.upgrade();
        themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.CONFIG, "Nhận diện API: chuyển sang cách mới, " + n + " dòng gộp", "");
        return n;
    }
}
