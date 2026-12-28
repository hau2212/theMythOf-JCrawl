package themythofcrawl.carry;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

import themythofcrawl.core.ApiMarks;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.IdPool;
import themythofcrawl.core.Json;
import themythofcrawl.core.PushMemory;
import themythofcrawl.core.Text;

/**
 * V_16.13 (P3): the second half of a {@link Merge}: branches, colours, groups, the Excel list with its counters, what was already
 * captured, and the placement book. Runs after the APIs are decided and follows them.
 */
final class MergeState {
    private final Merge merge;
    private final Merge.Result out;
    private final TreeMap<Integer, Map<String, Object>> docs;
    private final boolean common;
    /** The four states with branches called what they are called after the merge. */
    private final Map<String, Object> main;
    private final Map<String, Object> other;
    private final Map<String, Object> mainWas;
    private final Map<String, Object> otherWas;
    private final Map<String, Object> state;
    private final Merge.Known known;
    private final WsDoc mainDoc;
    private final Names names;

    MergeState(Merge merge, WsDoc main, WsDoc other, Merge.Known known, Names names, TreeMap<Integer, Map<String, Object>> docs,
               Merge.Result out) {
        this.merge = merge;
        this.out = out;
        this.docs = docs;
        this.known = known;
        this.mainDoc = main;
        this.names = names;
        this.common = known != null;
        this.main = new LinkedHashMap<>(main.state);
        this.other = new LinkedHashMap<>(other.state);
        this.mainWas = new LinkedHashMap<>(known == null ? Map.of() : known.mainState());
        this.otherWas = new LinkedHashMap<>(known == null ? Map.of() : known.otherState());
        names.mainNow.rewriteState(this.main);
        names.otherNow.rewriteState(this.other);
        names.rewriteMainWas(this.mainWas);
        names.rewriteOtherWas(this.otherWas);
        this.state = new LinkedHashMap<>(this.main);
    }

    Map<String, Object> run() {
        branches();
        for (String k : List.of("path_node_types", "path_colors")) {
            int[] both = {0};
            state.put(k, map3(Json.obj(main, k), Json.obj(other, k), Json.obj(mainWas, k), Json.obj(otherWas, k), v -> v, (a, b) -> {
                both[0]++;
                return a;
            }));
            if (both[0] > 0) {
                out.notes.add((k.equals("path_colors") ? "Màu" : "Loại") + " của " + both[0] + " nhánh khác nhau: giữ của bản chính.");
            }
        }
        rules();
        state.put("path_patterns", Merge.three(Json.list(main, "path_patterns"), Json.list(other, "path_patterns"),
                Json.list(otherWas, "path_patterns")));
        if (common && Prints.same(main.get("recent_dest"), mainWas.get("recent_dest"))) {
            state.put("recent_dest", new ArrayList<>(Json.list(other, "recent_dest")));
        }
        pins();
        apis();
        clusters();
        state.put("skipped", Json.num(main, "skipped", 0) + Math.max(0, Json.num(other, "skipped", 0) - Json.num(otherWas, "skipped", 0)));
        excel();
        seen();
        places();
        compare();
        for (String k : List.of("pushed", "pushed_reads")) {
            Map<String, Object> both = PushMemory.join(Json.obj(main, k), Json.obj(other, k));
            if (!both.isEmpty()) {
                state.put(k, both);
            }
        }
        if (other.get(IdPool.STATE) != null) {
            state.put(IdPool.STATE, IdPool.join(Json.obj(main, IdPool.STATE), Json.obj(other, IdPool.STATE)));
        }
        Map<String, Object> pcs = new TreeMap<>(Json.obj(main, "machines"));
        Json.obj(other, "machines").forEach(pcs::putIfAbsent);
        state.put("machines", pcs);
        long next = Json.num(main, "next_gid", 1);
        for (int g : docs.keySet()) {
            next = Math.max(next, g + 1L);
        }
        state.put("next_gid", next);
        if (!Prints.same(state, main) || !out.write.isEmpty() || !out.delete.isEmpty()) {
            state.put("save", Json.num(main, "save", 0) + 1);
        }
        return state;
    }

    /** V_16.24: what is pinned on either side; the order is the one that was changed, here first. A part that was carried knows only its own pins. */
    private void pins() {
        boolean every = Prints.same(mainWas.get("pins"), otherWas.get("pins"));
        List<Object> all = common && every && Prints.same(main.get("pins"), mainWas.get("pins")) ? Json.list(other, "pins")
                : Merge.three(Json.list(main, "pins"), Json.list(other, "pins"), Json.list(otherWas, "pins"));
        if (all.isEmpty()) {
            state.remove("pins");
        } else {
            state.put("pins", new ArrayList<>(all));
        }
    }

    /** V_16.14: how the sides tell APIs apart, and which lines the workspace has to look at when it opens. */
    private void apis() {
        boolean here = Json.num(main, "api_identity", 1) >= 2;
        boolean there = Json.num(other, "api_identity", 1) >= 2;
        if (!here && !there) {
            return;
        }
        if (!here && !docs.isEmpty() && mainDoc.apis.size() > 0) {
            out.notes.add("Bên kia đã dùng cách nhận diện API mới nên bản này cũng dùng: các lần gọi của cùng một API nằm chung một dòng.");
        }
        state.put("api_identity", 2L);
        List<Object> marks = new ArrayList<>();
        merge.marks.forEach(r -> marks.add(ApiMarks.toMap(r)));
        state.put("api_marks", marks);
        if (!merge.odd.isEmpty()) {
            out.notes.add("Hai bên đánh dấu khác nhau, đang để thành API riêng: " + String.join(", ", merge.odd.stream().limit(8).toList())
                    + (merge.odd.size() > 8 ? " và " + (merge.odd.size() - 8) + " giá trị khác." : "."));
        }
        Set<String> data = new java.util.TreeSet<>();
        for (Map<String, Object> s : List.of(main, other)) {
            Json.list(s, "api_data").forEach(o -> data.add(String.valueOf(o)));
        }
        state.put("api_data", new ArrayList<Object>(data));
        Set<Long> look = new java.util.TreeSet<>();
        Json.list(main, "api_look").forEach(o -> look.add(((Number) o).longValue()));
        merge.look.forEach(g -> look.add((long) g));
        state.put("api_look", new ArrayList<Object>(look));
    }

    /** V_16.16 "Đối chiếu": every decision of both sides, of two about the same API the newer one. */
    private void compare() {
        Map<String, Object> m = Json.obj(main, "compare"), o = Json.obj(other, "compare"), mw = Json.obj(mainWas, "compare"), ow = Json.obj(otherWas, "compare");
        Map<String, Object> r = new LinkedHashMap<>(m);
        for (String k : List.of("by_scope", "files", "options", "answered_only", "since", "listed_only")) {
            if (common ? Prints.same(m.get(k), mw.get(k)) : m.isEmpty()) {
                r.remove(k);
                if (o.get(k) != null) {
                    r.put(k, o.get(k));
                }
            }
        }
        for (String k : List.of("read_at", "read_before")) {
            r.put(k, Math.max(Json.num(m, k, 0), Json.num(o, k, 0)));
        }
        r.put("hosts", map3(Json.obj(m, "hosts"), Json.obj(o, "hosts"), Json.obj(mw, "hosts"), Json.obj(ow, "hosts"), v -> v,
                (a, b) -> Boolean.TRUE.equals(a) || Boolean.TRUE.equals(b)));
        for (String k : List.of("apis", "dirs")) {
            r.put(k, map3(Json.obj(m, k), Json.obj(o, k), Json.obj(mw, k), Json.obj(ow, k), v -> v,
                    (a, b) -> Json.num(Prints.map(b), "at", 0) > Json.num(Prints.map(a), "at", 0) ? b : a));
        }
        r.values().removeIf(v -> v instanceof Map<?, ?> x && x.isEmpty() || v instanceof Long n && n == 0);
        if (r.isEmpty()) {
            state.remove("compare");
        } else {
            state.put("compare", r);
        }
    }

    // ------------------------------------------------------------------ small pieces
    interface Both {
        Object pick(Object main, Object other);
    }

    /**
     * Key by key: what only one side changed is taken, deletions included; what both changed goes to {@code both}. Values of the
     * other side pass through {@code in}.
     */
    private Map<String, Object> map3(Map<String, Object> m, Map<String, Object> o, Map<String, Object> mw, Map<String, Object> ow,
                                     Function<Object, Object> in, Both both) {
        Map<String, Object> r = new LinkedHashMap<>(m);
        if (common) {
            for (String k : ow.keySet()) {
                if (!o.containsKey(k) && m.containsKey(k) && Prints.same(m.get(k), mw.get(k))) {
                    r.remove(k);
                }
            }
        }
        o.forEach((k, v) -> {
            if (ow.containsKey(k) && Prints.same(v, ow.get(k))) {
                return;
            }
            Object mine = m.get(k);
            Object value = in.apply(v);
            if (!m.containsKey(k) || Prints.same(mine, value) || ow.containsKey(k) && mw.containsKey(k) && Prints.same(mine, mw.get(k))) {
                r.put(k, value);
            } else {
                r.put(k, both.pick(mine, value));
            }
        });
        return r;
    }

    private static Map<String, Object> by(List<Object> list, Function<Map<String, Object>, String> key) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Object o : list) {
            m.put(key.apply(Prints.map(o)), o);
        }
        return m;
    }

    private void rules() {
        Function<Map<String, Object>, String> key = r -> Hierarchy.key(Json.str(r, "prefix", ""));
        state.put("branch_rules", new ArrayList<>(map3(by(Json.list(main, "branch_rules"), key), by(Json.list(other, "branch_rules"), key),
                by(Json.list(mainWas, "branch_rules"), key), by(Json.list(otherWas, "branch_rules"), key), v -> v, (a, b) -> {
                    out.notes.add("Vai trò của nhánh " + Json.str(Prints.map(a), "prefix", "") + " khác nhau: giữ của bản chính.");
                    return a;
                }).values()));
    }

    // ------------------------------------------------------------------ branches
    private final Map<String, Long> idOf = new HashMap<>();

    private void branches() {
        Set<String> used = new HashSet<>();
        for (Map<String, Object> d : docs.values()) {
            used.add(Hierarchy.key(Json.str(d, "branch", "")));
        }
        Set<String> nowThere = by(Json.list(other, "branches"), b -> Hierarchy.key(Json.str(b, "name", ""))).keySet();
        List<Object> list = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        long next = Json.num(main, "next_branch", 1);
        for (Object o : Json.list(main, "branches")) {
            next = Math.max(next, Json.num(Prints.map(o), "id", 0) + 1);
        }
        for (Object o : Json.list(main, "branches")) {
            Map<String, Object> b = Prints.map(o);
            String k = Hierarchy.key(Json.str(b, "name", ""));
            boolean gone = names.goneThere.contains(Json.num(b, "id", 0)) && !nowThere.contains(k) && !used.contains(k);
            if (idOf.containsKey(k) || gone) {
                continue;
            }
            list.add(b);
            idOf.put(k, Json.num(b, "id", 0));
            ids.add(Json.num(b, "id", 0));
        }
        for (Object o : Json.list(other, "branches")) {
            Map<String, Object> b = new LinkedHashMap<>(Prints.map(o));
            String k = Hierarchy.key(Json.str(b, "name", ""));
            long id = Json.num(b, "id", 0);
            if (!idOf.containsKey(k) && (!names.goneHere.contains(id) || used.contains(k))) {
                long mine = ids.contains(id) || taken(id) ? next++ : id;
                next = Math.max(next, mine + 1);
                b.put("id", mine);
                list.add(b);
                idOf.put(k, mine);
                ids.add(mine);
            }
            if (idOf.containsKey(k)) {
                out.branches.put(id, idOf.get(k));
            }
        }
        for (Integer g : List.copyOf(docs.keySet())) {
            Map<String, Object> d = docs.get(g);
            String name = Json.str(d, "branch", "");
            String k = Hierarchy.key(name);
            boolean touched = out.write.containsKey(g);
            if (!idOf.containsKey(k) && (touched || !ids.contains(Json.num(d, "branch_id", -1)))) {
                long id = next++;
                list.add(new LinkedHashMap<>(Map.of("id", id, "name", Hierarchy.normalize(name), "created", "")));
                idOf.put(k, id);
                ids.add(id);
            }
            Long id = idOf.get(k);
            if (id != null && id != Json.num(d, "branch_id", -1) && (touched || !ids.contains(Json.num(d, "branch_id", -1)))) {
                merge.edit(g).doc().put("branch_id", id);
            }
        }
        if (list.isEmpty()) {
            list.addAll(Json.list(main, "branches"));
        }
        state.put("branches", list);
        state.put("next_branch", next);
        if (!ids.contains(Json.num(main, "active_branch", 1)) && !list.isEmpty()) {
            state.put("active_branch", Json.num(Prints.map(list.get(0)), "id", 1));
        }
    }

    /** An id some branch of the main side had: ids of deleted branches are not given to others. */
    private boolean taken(long id) {
        return id < Json.num(main, "next_branch", 1);
    }

    // ------------------------------------------------------------------ groups of APIs in a branch
    private void clusters() {
        Function<Map<String, Object>, String> id = c -> Json.str(c, "id", "");
        Map<String, Object> m = by(Json.list(main, "clusters"), id);
        Map<String, Object> o = by(Json.list(other, "clusters"), id);
        Map<String, Object> mw = by(Json.list(mainWas, "clusters"), id);
        Map<String, Object> ow = by(Json.list(otherWas, "clusters"), id);
        long next = Json.num(main, "next_cluster_id", 1);
        Map<String, Map<String, Object>> r = new LinkedHashMap<>();
        m.forEach((k, v) -> r.put(k, new LinkedHashMap<>(Prints.map(v))));
        if (common) {
            for (String k : ow.keySet()) {
                if (!o.containsKey(k) && m.containsKey(k) && mw.containsKey(k) && Prints.same(m.get(k), mw.get(k))) {
                    r.remove(k);
                }
            }
        }
        Set<String> made = new HashSet<>(m.keySet());        // groups only the main side has
        made.removeAll(ow.keySet());
        for (Map.Entry<String, Object> e : o.entrySet()) {
            String k = e.getKey();
            Map<String, Object> c = Prints.map(e.getValue());
            Map<String, Object> was = Prints.map(ow.get(k));
            boolean shared = ow.containsKey(k) && mw.containsKey(k);
            if (shared && Prints.same(c, was)) {
                continue;
            }
            Map<String, Object> mine = shared ? r.get(k) : null;
            if (mine == null) {                              // new there: the group of the same name in the same branch is that one
                mine = r.values().stream().filter(x -> made.contains(Json.str(x, "id", "")) && Hierarchy.same(Json.str(x, "branch", ""), Json.str(c, "branch", ""))
                        && Json.str(x, "name", "").equalsIgnoreCase(Json.str(c, "name", ""))).findFirst().orElse(null);
                if (mine != null) {
                    made.remove(Json.str(mine, "id", ""));
                }
                was = Map.of();
            }
            if (mine == null) {
                mine = new LinkedHashMap<>(c);
                String nid = k;
                while (r.containsKey(nid) || m.containsKey(nid) || mw.containsKey(nid)) {
                    nid = "CL-" + next++;
                }
                mine.put("id", nid);
                mine.put("gids", mapped(Json.list(c, "gids")));
                r.put(nid, mine);
                next = Math.max(next, clusterNo(nid) + 1);
                continue;
            }
            Map<String, Object> mineWas = Prints.map(mw.get(k));
            for (String f : List.of("name", "color", "collapsed", "branch")) {
                if (shared && !Prints.same(c.get(f), was.get(f)) && Prints.same(mine.get(f), mineWas.get(f))) {
                    mine.put(f, c.get(f));
                }
            }
            mine.put("gids", Merge.three(numbers(Json.list(mine, "gids")), mapped(Json.list(c, "gids")), mapped(Json.list(was, "gids"))));
        }
        Set<Object> placed = new HashSet<>();
        List<Object> list = new ArrayList<>();
        for (Map<String, Object> c : r.values()) {
            List<Object> gids = new ArrayList<>();
            for (Object g : numbers(Json.list(c, "gids"))) {
                Map<String, Object> d = docs.get(((Number) g).intValue());
                boolean elsewhere = d != null && merge.moved.contains(((Number) g).intValue())
                        && !Hierarchy.same(Json.str(d, "branch", ""), Json.str(c, "branch", ""));
                if (d != null && !elsewhere && placed.add(g)) {
                    gids.add(g);
                }
            }
            if (!gids.isEmpty()) {
                c.put("gids", gids);
                list.add(c);
            }
        }
        state.put("clusters", list);
        state.put("next_cluster_id", next);
    }

    private static long clusterNo(String id) {
        try {
            return Long.parseLong(id.substring(id.lastIndexOf('-') + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static List<Object> numbers(List<Object> gids) {
        List<Object> l = new ArrayList<>();
        for (Object o : gids) {
            if (o instanceof Number n) {
                l.add(n.longValue());
            }
        }
        return l;
    }

    /** Numbers of the other side as they are called here; APIs that are not here are left out. */
    private List<Object> mapped(List<Object> gids) {
        List<Object> l = new ArrayList<>();
        for (Object o : gids) {
            Object g = gid(o);
            if (g != null) {
                l.add(g);
            }
        }
        return l;
    }

    private Object gid(Object there) {
        if (!(there instanceof Number n)) {
            return null;
        }
        Integer g = out.gids.get(n.intValue());
        return g == null ? null : (Object) g.longValue();
    }

    // ------------------------------------------------------------------ the Excel list and its counters
    private static String listOf(Map<String, Object> st) {
        String t = Json.str(st, "targets", null);
        if (t == null) {
            return "";
        }
        try {
            Map<String, Object> m = new LinkedHashMap<>(Json.parseObject(t));
            m.keySet().removeAll(List.of("file", "copy", "sheet_index"));     // where the file is on that computer
            return Prints.hash(m);
        } catch (RuntimeException e) {
            return "?";
        }
    }

    private void excel() {
        String m = listOf(main);
        String o = listOf(other);
        boolean mine = !m.equals(listOf(mainWas));
        boolean their = !o.equals(listOf(otherWas));
        boolean takeOther = !m.equals(o) && their && (!mine || m.isEmpty());
        out.otherList = !m.equals(o);
        if (takeOther) {
            state.put("targets", other.get("targets"));
            if (!m.isEmpty()) {
                out.notes.add("Danh sách Excel chuẩn: dùng bản mới hơn của bên kia.");
            }
        } else if (!m.equals(o) && their && !o.isEmpty()) {
            out.notes.add("Danh sách Excel chuẩn khác nhau: giữ của bản chính.");
        }
        Map<String, Object> hm = hits(main);
        Map<String, Object> ho = hits(other);
        String sm = Json.str(hm, "signature", "");
        String so = Json.str(ho, "signature", "");
        if (!sm.equals(so)) {
            state.put("hits", takeOther ? Json.write(mapHits(ho)) : main.get("hits"));
            return;
        }
        Map<String, Object> hw = hits(otherWas);
        Map<String, Object> hmw = hits(mainWas);
        boolean sameThen = Json.str(hw, "signature", "").equals(so);
        Map<String, Object> was = sameThen ? Json.obj(hw, "rows") : Map.of();
        Map<String, Object> mineWas = sameThen ? Json.obj(hmw, "rows") : Map.of();
        Map<String, Object> theirs = Json.obj(ho, "rows");
        Map<String, Object> rows = new LinkedHashMap<>(Json.obj(hm, "rows"));
        boolean changed = false;
        for (String k : theirs.keySet()) {
            Map<String, Object> y = Prints.map(theirs.get(k));
            Map<String, Object> w = Prints.map(was.get(k));
            if (Prints.same(y, w)) {
                continue;
            }
            changed = true;
            Map<String, Object> x = Prints.map(rows.get(k));
            // the other side's row takes the place of ours only when both started from the same one
            boolean onlyThere = !rows.containsKey(k) || Prints.same(x, mineWas.get(k)) && Prints.same(mapRow(w), mineWas.get(k));
            rows.put(k, onlyThere ? mapRow(y) : addRow(x, y, w));
        }
        if (changed) {
            hm = new LinkedHashMap<>(hm);
            hm.put("rows", rows);
            state.put("hits", Json.write(hm));
        }
    }

    private static Map<String, Object> hits(Map<String, Object> st) {
        String h = Json.str(st, "hits", null);
        try {
            return h == null || h.isBlank() ? Map.of() : Json.parseObject(h);
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    private Map<String, Object> mapHits(Map<String, Object> h) {
        Map<String, Object> n = new LinkedHashMap<>(h);
        Map<String, Object> rows = new LinkedHashMap<>();
        Json.obj(h, "rows").forEach((k, v) -> rows.put(k, mapRow(Prints.map(v))));
        n.put("rows", rows);
        return n;
    }

    private Map<String, Object> mapRow(Map<String, Object> row) {
        Map<String, Object> n = new LinkedHashMap<>(row);
        List<Object> ev = new ArrayList<>();
        for (Object e : Json.list(row, "events")) {
            ev.add(mapEvent(Prints.map(e)));
        }
        n.put("events", ev);
        return n;
    }

    private Map<String, Object> mapEvent(Map<String, Object> e) {
        Map<String, Object> n = new LinkedHashMap<>(e);
        if (e.get("gid") != null) {
            n.put("gid", gid(e.get("gid")));
        }
        for (String k : List.of("branch", "filed")) {
            if (e.get(k) instanceof String s) {
                n.put(k, names.otherNow.apply(s));
            }
        }
        return n;
    }

    private Map<String, Object> addRow(Map<String, Object> x, Map<String, Object> y, Map<String, Object> w) {
        Map<String, Object> n = new LinkedHashMap<>(x);
        for (String k : List.of("count", "new", "dup", "filtered")) {
            n.put(k, Json.num(x, k, 0) + Math.max(0, Json.num(y, k, 0) - Json.num(w, k, 0)));
        }
        List<Object> ev = new ArrayList<>(Json.list(x, "events"));
        List<Object> old = Json.list(w, "events");
        long no = Json.num(x, "count", 0);
        for (Object e : Json.list(y, "events")) {
            if (old.stream().noneMatch(o -> Prints.same(o, e))) {
                Map<String, Object> z = mapEvent(Prints.map(e));
                z.put("n", ++no);
                ev.add(z);
            }
        }
        while (ev.size() > themythofcrawl.excel.HitLog.MAX_EVENTS) {
            ev.remove(0);
        }
        n.put("events", ev);
        return n;
    }

    // ------------------------------------------------------------------ what was already captured
    /** With "trùng theo từng nhánh" a key starts with the branch id: F12|GET ... */
    private String key(String k) {
        if (k == null || !k.matches("(?s)F\\d+\\|.*")) {
            return k;
        }
        int bar = k.indexOf('|');
        Long id = out.branches.get(Long.parseLong(k.substring(1, bar)));
        return id == null ? null : "F" + id + k.substring(bar);
    }

    private void seen() {
        for (Merge.Added a : out.added) {
            Map<String, Object> d = merge.edit(a.gid()).doc();
            String k = Json.str(d, "dedup_key", null);
            if (k != null) {
                String mine = key(k);
                d.put("dedup_key", mine == null ? "F" + Json.num(d, "branch_id", 0) + k.substring(k.indexOf('|')) : mine);
            }
        }
        Map<String, Integer> living = new HashMap<>();
        docs.forEach((g, d) -> {
            String k = Json.str(d, "dedup_key", null);
            if (k != null) {
                living.putIfAbsent(k, g);
            }
        });
        Set<Object> list = new java.util.LinkedHashSet<>(Json.list(main, "seen"));
        List<Object> theirs = Json.list(other, "seen");
        Set<Object> now = new HashSet<>(theirs);
        Set<Object> was = new HashSet<>(Json.list(otherWas, "seen"));
        for (Object k : was) {
            String mine = key(String.valueOf(k));
            if (!now.contains(k) && mine != null && !living.containsKey(mine)) {
                list.remove(mine);
            }
        }
        for (Object k : theirs) {
            String mine = key(String.valueOf(k));
            if (!was.contains(k) && mine != null) {
                list.add(mine);
            }
        }
        for (Merge.Added a : out.added) {
            String k = Json.str(docs.get(a.gid()), "dedup_key", null);
            if (k != null) {
                list.add(k);
            }
        }
        state.put("seen", new ArrayList<>(list));
        Map<String, Object> sg = new LinkedHashMap<>();
        Json.obj(main, "seen_gid").forEach((k, v) -> {
            boolean dead = v instanceof Number n && out.delete.contains(n.intValue());
            if (!dead) {
                sg.put(k, v);
            } else if (living.containsKey(k)) {
                sg.put(k, (long) living.get(k));
            }
        });
        Json.obj(other, "seen_gid").forEach((k, v) -> {
            Object g = gid(v);
            if (g != null && key(k) != null && list.contains(key(k))) {
                sg.putIfAbsent(key(k), g);
            }
        });
        state.put("seen_gid", sg);
    }

    // ------------------------------------------------------------------ the placement book
    private static Map<String, Object> book(Map<String, Object> st) {
        String p = Json.str(st, "places", null);
        try {
            return p == null || p.isBlank() ? Map.of() : Json.parseObject(p);
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    private Map<String, Object> mapRecord(Map<String, Object> r) {
        Map<String, Object> n = new LinkedHashMap<>(r);
        n.put("gid", gid(r.get("gid")));
        n.put("origin_gid", gid(r.get("origin_gid")));
        return n;
    }

    private void places() {
        Map<String, Object> bm = book(main);
        Map<String, Object> bo = book(other);
        Map<String, Object> bw = book(otherWas);
        Map<String, Object> mw = Json.obj(book(mainWas), "entries");
        Map<String, Object> em = Json.obj(bm, "entries");
        Map<String, Object> eo = Json.obj(bo, "entries");
        Map<String, Object> ew = Json.obj(bw, "entries");
        Map<String, List<Integer>> living = new HashMap<>();
        docs.forEach((g, d) -> living.computeIfAbsent(Json.str(d, "book_key", ""), k -> new ArrayList<>()).add(g));
        Map<String, Object> r = new LinkedHashMap<>(em);
        for (String k : ew.keySet()) {
            if (!eo.containsKey(k) && em.containsKey(k) && !living.containsKey(k) && Prints.same(em.get(k), mw.get(k))) {
                r.remove(k);
            }
        }
        Set<String> changed = new HashSet<>();
        Set<String> whole = new HashSet<>();                 // records that are the other side's as they are
        eo.forEach((k, v) -> {
            Map<String, Object> y = Prints.map(v);
            Map<String, Object> w = Prints.map(ew.get(k));
            if (ew.containsKey(k) && Prints.same(y, w)) {
                return;
            }
            changed.add(k);
            Map<String, Object> x = Prints.map(em.get(k));
            boolean shared = ew.containsKey(k) && mw.containsKey(k);
            boolean onlyThere = !em.containsKey(k) || shared && Prints.same(x, mw.get(k)) && Prints.same(mapRecord(w), mw.get(k));
            if (onlyThere) {
                whole.add(k);
            }
            r.put(k, onlyThere ? mapRecord(y) : both(x, mapRecord(y), mapRecord(w), shared ? Prints.map(mw.get(k)) : Map.of()));
        });
        for (int g : out.write.keySet()) {
            changed.add(Json.str(docs.get(g), "book_key", ""));
        }
        for (int g : out.delete) {
            changed.add(Json.str(mainDoc.apis.get(g), "book_key", ""));
        }
        changed.remove("");
        for (String k : changed) {
            settle(k, r, living.getOrDefault(k, List.of()), whole.contains(k));
        }
        List<Object> log = new ArrayList<>(Json.list(bm, "log"));
        long seq = Json.num(bm, "seq", 0);
        List<Object> oldLog = Json.list(bw, "log");
        Set<String> known = new HashSet<>();
        oldLog.forEach(e -> known.add(Prints.canon(e)));
        boolean any = false;
        for (Object e : Json.list(bo, "log")) {
            if (!known.contains(Prints.canon(e))) {
                Map<String, Object> z = new LinkedHashMap<>(Prints.map(e));
                z.put("id", ++seq);
                z.put("gid", gid(z.get("gid")));
                log.add(z);
                any = true;
            }
        }
        if (any || !changed.isEmpty() || !Prints.same(r, em)) {
            Map<String, Object> b = new LinkedHashMap<>(bm);
            b.put("entries", r);
            b.put("log", log);
            b.put("seq", seq);
            state.put("places", Json.write(b));
        }
    }

    /** Both sides met this API since: counters add up, the main side's place stays unless the API itself moved. */
    private static Map<String, Object> both(Map<String, Object> x, Map<String, Object> y, Map<String, Object> w, Map<String, Object> mineWas) {
        Map<String, Object> n = new LinkedHashMap<>(x);
        for (String k : List.of("seen", "skipped", "refresh_count", "deleted")) {
            n.put(k, Json.num(x, k, 0) + Math.max(0, Json.num(y, k, 0) - Json.num(w, k, 0)));
        }
        for (String k : List.of("place", "place_confirmed", "pending", "deleted_at", "gid", "origin_gid", "origin_branch", "origin_at",
                "last_seen", "last_found_at")) {
            boolean mine = !Prints.same(x.get(k), mineWas.get(k));
            boolean their = !Prints.same(y.get(k), w.get(k));
            if (their && (!mine || x.get(k) == null)) {
                n.put(k, y.get(k));
            }
        }
        n.put("next_no", Math.max(Json.num(x, "next_no", 0), Json.num(y, "next_no", 0)));
        for (String k : List.of("tags", "triggered_by")) {
            n.put(k, Merge.three(Json.list(x, k), Json.list(y, k), Json.list(w, k)));
        }
        List<Object> h = new ArrayList<>(Json.list(x, "history"));
        for (Object e : Json.list(y, "history")) {
            if (h.stream().noneMatch(o -> Prints.same(o, e))) {
                h.add(e);
            }
        }
        n.put("history", h);
        return n;
    }

    private int shownIn(int gid, List<Integer> living) {
        int at = gid;
        for (int i = 0; i < 50; i++) {
            int up = (int) Json.num(docs.get(at), "folded_into", 0);
            if (up == 0 || !living.contains(up)) {
                break;
            }
            at = up;
        }
        return at;
    }

    /** The record agrees with the APIs that are there now. */
    private void settle(String key, Map<String, Object> entries, List<Integer> living, boolean whole) {
        if (!entries.containsKey(key)) {
            if (living.isEmpty()) {
                return;
            }
            Map<String, Object> d = docs.get(living.get(0));
            Map<String, Object> n = new LinkedHashMap<>();
            n.put("key", key);
            n.put("method", d.get("method"));
            n.put("host", d.get("host"));
            n.put("path", d.get("path"));
            n.put("origin_gid", d.get("gid"));
            n.put("origin_branch", d.get("branch"));
            n.put("seen", 1L);
            entries.put(key, n);
        }
        Map<String, Object> r = new LinkedHashMap<>(Prints.map(entries.get(key)));
        entries.put(key, r);
        long no = Json.num(r, "next_no", 0);
        for (int g : living) {
            no = Math.max(no, Json.num(docs.get(g), "dup_no", 1));
        }
        r.put("next_no", no);
        for (String k : List.of("gid", "origin_gid")) {      // a line that went into another one is found there
            if (r.get(k) instanceof Number n && living.contains(n.intValue())) {
                r.put(k, (long) shownIn(n.intValue(), living));
            }
        }
        Object now = r.get("gid");
        Integer gid = now instanceof Number n && living.contains(n.intValue()) ? (Integer) n.intValue() : null;
        if (gid == null) {
            gid = living.stream().filter(g -> !Json.bool(docs.get(g), "hidden", false))
                    .min(java.util.Comparator.comparingLong((Integer g) -> Json.num(docs.get(g), "dup_no", 1)).thenComparing(g -> g)).orElse(null);
            r.put("gid", gid == null ? null : (Object) gid.longValue());
        }
        Object origin = r.get("origin_gid");
        if (origin instanceof Number n && !living.contains(n.intValue())) {
            r.put("origin_gid", r.get("gid"));
        }
        if (gid == null) {
            r.put("pending", false);
            return;
        }
        Map<String, Object> d = docs.get(gid);
        if (!whole && (merge.moved.contains(gid) || Json.str(r, "place", null) == null) || !Objects.equals(now, r.get("gid"))) {
            boolean waits = Json.bool(d, "pending", false);
            r.put("pending", waits);
            if (!waits) {
                r.put("place", Json.str(d, "branch", ""));
                r.put("place_confirmed", true);
            }
        }
    }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy/dd/MM HH:mm:ss");

    /**
     * When the API was last put somewhere, 0 = unknown. The book's times have no year: the last such moment that is not in the
     * future is meant.
     */
    static long placedAt(Map<String, Object> state, Map<String, Object> doc, long now) {
        Map<String, Object> rec = Prints.map(Json.obj(book(state), "entries").get(Json.str(doc, "book_key", "")));
        if (!(rec.get("gid") instanceof Number g) || g.longValue() != Json.num(doc, "gid", 0)) {
            return 0;
        }
        List<Object> h = Json.list(rec, "history");
        if (h.isEmpty() || !(h.get(h.size() - 1) instanceof List<?> last) || last.isEmpty()) {
            return 0;
        }
        int year = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).getYear();
        for (int y = year; y > year - 5; y--) {
            try {
                long t = LocalDateTime.parse(y + "/" + Text.nz(String.valueOf(last.get(0))), STAMP).atZone(ZoneId.systemDefault())
                        .toInstant().toEpochMilli();
                if (t <= now + 60_000L) {
                    return t;
                }
            } catch (DateTimeParseException e) {
                // 29/02 of another year, or not a time
            }
        }
        return 0;
    }
}
