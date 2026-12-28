package themythofcrawl.carry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;

/**
 * V_16.13 (P3): branches renamed or moved on one side since the split. A branch keeps its id when it is renamed, so the pair is
 * known for sure; the other side's names are then read in the new words instead of bringing the old branch back.
 */
final class Renames {
    /** Key of a name before to the name now; also names that stay, so that a renamed parent does not take them along. */
    private final Map<String, String> to = new LinkedHashMap<>();
    private boolean any;

    static Renames none() {
        return new Renames();
    }

    /** Pairs of the same key: how a branch is called on one side, and how it is called on the other. */
    static Renames between(Map<Long, String> base, Map<Long, String> now) {
        return between(base, now, java.util.Set.of());
    }

    /** @param unknown ids the other side never had: whether they moved too cannot be told, so no parent of theirs is taken as renamed */
    static Renames between(Map<Long, String> base, Map<Long, String> now, java.util.Set<Long> unknown) {
        Renames r = new Renames();
        base.forEach((id, old) -> {
            String n = now.get(id);
            if (n != null) {
                r.to.putIfAbsent(Hierarchy.key(old), Hierarchy.normalize(n));
                r.any |= !Hierarchy.normalize(n).equals(Hierarchy.normalize(old));
            }
        });
        if (r.any) {
            base.forEach((id, old) -> {
                String n = now.get(id);
                if (n != null && !Hierarchy.same(n, old)) {
                    r.parentRename(old, n, base, now, unknown);
                }
            });
        }
        return r;
    }

    /** "A > x" became "B > x" because A was renamed: true when everything that was in A is in B now. */
    private void parentRename(String old, String name, Map<Long, String> base, Map<Long, String> now, java.util.Set<Long> unknown) {
        List<String> a = new ArrayList<>(Hierarchy.split(old));
        List<String> b = new ArrayList<>(Hierarchy.split(name));
        while (a.size() > 1 && b.size() > 1 && a.get(a.size() - 1).equalsIgnoreCase(b.get(b.size() - 1))) {
            a.remove(a.size() - 1);
            b.remove(b.size() - 1);
            String from = Hierarchy.join(a);
            String to = Hierarchy.join(b);
            if (to.equals(from) || this.to.containsKey(Hierarchy.key(a))) {
                return;
            }
            for (Map.Entry<Long, String> e : base.entrySet()) {
                String n = now.get(e.getKey());
                if (unknown.contains(e.getKey()) && Hierarchy.matchesPrefix(e.getValue(), from)) {
                    return;
                }
                if (n != null && Hierarchy.matchesPrefix(e.getValue(), from) && !Hierarchy.same(Hierarchy.replacePrefix(e.getValue(), from, to), n)) {
                    return;
                }
            }
            if (now.values().stream().anyMatch(n -> Hierarchy.matchesPrefix(n, from))) {
                return;
            }
            this.to.put(Hierarchy.key(a), to);
        }
    }

    static Map<Long, String> names(Map<String, Object> state) {
        Map<Long, String> m = new LinkedHashMap<>();
        for (Object o : Json.list(state, "branches")) {
            Map<String, Object> b = Prints.map(o);
            m.put(Json.num(b, "id", 0), Json.str(b, "name", ""));
        }
        return m;
    }

    /** The name now of a branch as it was called before. */
    String apply(String path) {
        if (path == null || path.isBlank() || !any) {
            return path;
        }
        List<String> parts = Hierarchy.split(path);
        for (int n = parts.size(); n > 0; n--) {             // the deepest one that is known wins
            String t = to.get(Hierarchy.key(parts.subList(0, n)));
            if (t != null) {
                List<String> out = new ArrayList<>(Hierarchy.split(t));
                out.addAll(parts.subList(n, parts.size()));
                String r = Hierarchy.join(out);
                return Hierarchy.same(r, path) && r.equals(Hierarchy.normalize(path)) ? path : r;
            }
        }
        return path;
    }

    /** For maps keyed by {@link Hierarchy#key}. */
    String applyKey(String key) {
        String n = apply(key);
        return n == null || n.equals(key) ? key : Hierarchy.key(n);
    }

    /** All branch names in one API document. */
    void rewrite(Map<String, Object> doc) {
        if (!any) {
            return;
        }
        for (String k : List.of("branch", "captured_at_branch")) {
            if (doc.get(k) instanceof String s) {
                doc.put(k, apply(s));
            }
        }
        List<Object> h = new ArrayList<>();
        for (Object o : Json.list(doc, "history")) {
            h.add(apply(String.valueOf(o)));
        }
        doc.put("history", h);
        Map<String, Object> hint = Json.obj(doc, "hint");
        if (!hint.isEmpty()) {
            hint = new LinkedHashMap<>(hint);
            hint.put("old", apply(Json.str(hint, "old", "")));
            hint.put("found", apply(Json.str(hint, "found", "")));
            doc.put("hint", hint);
        }
    }

    /** All branch names in one state document (its places too). */
    void rewriteState(Map<String, Object> state) {
        if (!any) {
            return;
        }
        List<Object> bs = new ArrayList<>();
        for (Object o : Json.list(state, "branches")) {
            Map<String, Object> b = new LinkedHashMap<>(Prints.map(o));
            b.put("name", apply(Json.str(b, "name", "")));
            bs.add(b);
        }
        state.put("branches", bs);
        List<Object> rd = new ArrayList<>();
        for (Object o : Json.list(state, "recent_dest")) {
            rd.add(apply(String.valueOf(o)));
        }
        state.put("recent_dest", rd);
        if (!Json.list(state, "pins").isEmpty()) {
            state.put("pins", new ArrayList<Object>(Json.list(state, "pins").stream().map(o -> apply(String.valueOf(o))).distinct().toList()));
        }
        for (String k : List.of("path_node_types", "path_colors")) {
            Map<String, Object> m = new LinkedHashMap<>();
            Json.obj(state, k).forEach((p, v) -> m.put(applyKey(p), v));
            state.put(k, m);
        }
        List<Object> rules = new ArrayList<>();
        for (Object o : Json.list(state, "branch_rules")) {
            Map<String, Object> b = new LinkedHashMap<>(Prints.map(o));
            b.put("prefix", apply(Json.str(b, "prefix", "")));
            rules.add(b);
        }
        state.put("branch_rules", rules);
        List<Object> cls = new ArrayList<>();
        for (Object o : Json.list(state, "clusters")) {
            Map<String, Object> b = new LinkedHashMap<>(Prints.map(o));
            b.put("branch", apply(Json.str(b, "branch", "")));
            cls.add(b);
        }
        state.put("clusters", cls);
        String places = Json.str(state, "places", null);
        if (places != null) {
            Map<String, Object> book = Json.parseObject(places);
            Json.obj(book, "entries").forEach((k, v) -> rewritePlace(Prints.map(v)));
            state.put("places", Json.write(book));
        }
    }

    private void rewritePlace(Map<String, Object> rec) {
        for (String k : List.of("place", "origin_branch", "last_found_at")) {
            if (rec.get(k) instanceof String s) {
                rec.put(k, apply(s));
            }
        }
        List<Object> h = new ArrayList<>();
        for (Object o : Json.list(rec, "history")) {
            if (o instanceof List<?> l && l.size() == 2) {
                h.add(List.of(String.valueOf(l.get(0)), apply(String.valueOf(l.get(1)))));
            }
        }
        rec.put("history", h);
    }
}
