package themythofcrawl.carry;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;

import themythofcrawl.app.Engine;
import themythofcrawl.app.GroupCodec;
import themythofcrawl.app.SameApi;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.Json;
import themythofcrawl.core.PushMemory;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * V_16.16 (R5): what of a workspace goes into a file. A child made from a part knows only that part; its parent keeps the rest and,
 * when the child comes back, takes nothing that did not go along for deleted ({@link Merge.Known}).
 *
 * @param branches with everything in them; empty, and {@code own} too = all
 * @param own      only the APIs right in these branches, not what is below them
 * @param messages requests and responses; without them an API is only its address, status, notes and place ({@code bare})
 * @param excel    the client's Excel list
 */
public record Part(List<String> branches, List<String> own, boolean messages, boolean excel) {
    public static final Part ALL = new Part(List.of(), true, true);

    public Part {
        branches = List.copyOf(branches);
        own = List.copyOf(own);
    }

    public Part(List<String> branches, boolean messages, boolean excel) {
        this(branches, List.of(), messages, excel);
    }

    public boolean all() {
        return everywhere() && messages && excel;
    }

    /** No branch was chosen: all go. */
    boolean everywhere() {
        return branches.isEmpty() && own.isEmpty();
    }

    /** What to call it in a list of children. */
    List<String> names() {
        List<String> l = new ArrayList<>(branches);
        l.addAll(own);
        return l;
    }

    /** Whether APIs of this branch go along. */
    public boolean takes(String branch) {
        return everywhere() || branches.stream().anyMatch(b -> Hierarchy.matchesPrefix(branch, b)) || own.stream().anyMatch(b -> Hierarchy.same(branch, b));
    }

    /** The branch goes along, with or without APIs: one that goes, or one that is above. */
    private boolean named(String branch) {
        return takes(branch) || names().stream().anyMatch(b -> Hierarchy.matchesPrefix(b, branch));
    }

    /** A document of its own; {@code d} does not change. */
    WsDoc of(WsDoc d) {
        if (all()) {
            return d;
        }
        WsDoc out = new WsDoc(messages ? d.messages : (g, n) -> n.equals(GroupCodec.ORIG_REQ) && d.apis.containsKey(g) ? line(d.apis.get(g)) : null);
        for (int g : gids(d.apis)) {
            out.apis.put(g, messages ? d.apis.get(g) : bare(d, g));
        }
        out.numbers.addAll(out.apis.keySet());
        out.state = state(d.state, out.apis);
        return out;
    }

    // ------------------------------------------------------------------ APIs
    /** Those of the branches, and with each the line it is shown in and what is shown inside it. */
    private TreeSet<Integer> gids(Map<Integer, Map<String, Object>> apis) {
        TreeSet<Integer> in = new TreeSet<>();
        apis.forEach((g, a) -> {
            if (takes(Json.str(a, "branch", ""))) {
                in.add(g);
            }
        });
        for (boolean more = !everywhere(); more; ) {
            more = false;
            for (Map.Entry<Integer, Map<String, Object>> a : apis.entrySet()) {
                int into = (int) Json.num(a.getValue(), "folded_into", 0);
                if (into != 0 && apis.containsKey(into) && in.contains(into) != in.contains(a.getKey())) {
                    in.add(into);
                    in.add(a.getKey());
                    more = true;
                }
            }
        }
        return in;
    }

    private static final List<String> OF_MESSAGES = List.of("first_ok", "exchange", "versions", "captured_req", "captured_host", "captured_port", "captured_secure");

    private static Map<String, Object> bare(WsDoc d, int gid) {
        Map<String, Object> a = new LinkedHashMap<>(d.apis.get(gid));
        if (Json.str(a, "op", "").isEmpty()) {               // what it does stands in the body only
            byte[] req = d.messages.read(gid, GroupCodec.ORIG_REQ);
            String op = req == null || Text.blank(Json.str(a, "host", "")) ? "" : SameApi.call(Json.str(a, "method", "GET"),
                    new Service(Json.str(a, "host", ""), (int) Json.num(a, "port", 443), Json.bool(a, "secure", true)), Json.str(a, "path", "/"), req,
                    SameApi.reply(null)).op();
            if (!op.isEmpty()) {
                a.put("op", op);
            }
        }
        a.keySet().removeAll(OF_MESSAGES);
        a.put("has_orig_resp", false);
        a.put(GroupCodec.BARE, true);
        a.put("orig", row(Json.obj(a, "orig")));
        a.put("results", new ArrayList<Object>(Json.list(a, "results").stream().map(r -> row(Prints.map(r))).toList()));
        return a;
    }

    /** What came of a role stays; what was sent, and the token that was sent with it, does not. */
    private static Map<String, Object> row(Map<String, Object> r) {
        Map<String, Object> m = new LinkedHashMap<>(r);
        for (String k : Prints.ROW_FLAGS) {
            m.put(k, false);
        }
        m.put("rules", List.of());
        return m;
    }

    private static byte[] line(Map<String, Object> a) {
        return (Json.str(a, "method", "GET") + " " + Json.str(a, "path", "/") + " HTTP/1.1\r\nHost: " + Json.str(a, "host", "") + "\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1);
    }

    // ------------------------------------------------------------------ the project
    /** What the numbers (STT) of the APIs in {@code d} belong to, null = all go along. */
    Set<String> keys(List<WsDoc> docs) {
        if (everywhere()) {
            return null;
        }
        Set<String> out = new HashSet<>();
        for (WsDoc d : docs) {
            d.apis.values().forEach(a -> out.add(Engine.endpointKey(Json.str(a, "method", ""),
                    Engine.keyPath(Json.str(a, "book_key", null), Json.str(a, "path", "/")))));
        }
        return out;
    }

    /** The project's own file, without what is about APIs that stay. */
    Map<String, Object> config(Map<String, Object> cfg) {
        Map<String, Object> m = new LinkedHashMap<>(cfg);
        if (!excel) {
            m.remove("targets");
        }
        if (!everywhere()) {
            m.put("added", new ArrayList<>(Json.list(m, "added").stream().filter(o -> takes(Json.str(Prints.map(o), "branch", ""))).toList()));
            m.put("excluded", new ArrayList<>());
        }
        return m;
    }

    // ------------------------------------------------------------------ the tree and its books
    private Map<String, Object> state(Map<String, Object> was, TreeMap<Integer, Map<String, Object>> apis) {
        Map<String, Object> s = new LinkedHashMap<>(was);
        if (!excel) {
            s.put("targets", null);
            s.put("hits", null);
        }
        if (everywhere()) {
            return s;
        }
        s.remove(themythofcrawl.core.IdPool.STATE);
        Set<Long> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        Set<String> books = new HashSet<>();
        for (Map<String, Object> a : apis.values()) {
            ids.add(Json.num(a, "branch_id", -1));
            names.add(Hierarchy.key(Json.str(a, "branch", "")));
            books.add(Json.str(a, "book_key", ""));
        }
        Predicate<String> known = b -> named(b) || names.contains(Hierarchy.key(b));
        List<Object> list = Json.list(was, "branches").stream().filter(o -> known.test(Json.str(Prints.map(o), "name", ""))
                || ids.contains(Json.num(Prints.map(o), "id", 0))).toList();
        ids.clear();
        list.forEach(o -> ids.add(Json.num(Prints.map(o), "id", 0)));
        s.put("branches", new ArrayList<>(list));
        if (!ids.contains(Json.num(was, "active_branch", 1)) && !list.isEmpty()) {
            s.put("active_branch", list.stream().map(Prints::map).filter(b -> takes(Json.str(b, "name", ""))).findFirst()
                    .orElse(Prints.map(list.get(0))).get("id"));
        }
        s.put("recent_dest", new ArrayList<>(Json.list(was, "recent_dest").stream().filter(o -> known.test(String.valueOf(o))).toList()));
        if (!Json.list(was, "pins").isEmpty()) {
            s.put("pins", new ArrayList<>(Json.list(was, "pins").stream().filter(o -> known.test(String.valueOf(o))).toList()));
        }
        s.put("branch_rules", new ArrayList<>(Json.list(was, "branch_rules").stream().filter(o -> known.test(Json.str(Prints.map(o), "prefix", ""))).toList()));
        for (String k : List.of("path_node_types", "path_colors")) {
            Map<String, Object> m = new LinkedHashMap<>(Json.obj(was, k));
            m.keySet().removeIf(known.negate());
            s.put(k, m);
        }
        List<Object> clusters = new ArrayList<>();
        for (Object o : Json.list(was, "clusters")) {
            Map<String, Object> c = new LinkedHashMap<>(Prints.map(o));
            c.put("gids", here(Json.list(c, "gids"), apis));
            if (!Json.list(c, "gids").isEmpty()) {
                clusters.add(c);
            }
        }
        s.put("clusters", clusters);
        if (was.get("api_look") instanceof List<?>) {
            s.put("api_look", here(Json.list(was, "api_look"), apis));
        }
        s.put("seen", new ArrayList<>(Json.list(was, "seen").stream().filter(o -> seen(String.valueOf(o), books, ids)).toList()));
        Map<String, Object> sg = new LinkedHashMap<>(Json.obj(was, "seen_gid"));
        sg.entrySet().removeIf(e -> !here(e.getValue(), apis) || !seen(e.getKey(), books, ids));
        s.put("seen_gid", sg);
        if (excel) {
            s.put("hits", text(was, "hits", h -> hits(h, apis)));
        }
        s.put("places", text(was, "places", p -> places(p, apis)));
        s.remove("compare");                                // hosts and APIs of the rest
        s.remove("pushed_reads");
        if (was.get("pushed") != null) {
            s.put("pushed", PushMemory.only(Json.obj(was, "pushed"), addresses(apis)));
        }
        return s;
    }

    /** Every address of these APIs: see {@link CallSeen}. */
    private static Set<String> addresses(Map<Integer, Map<String, Object>> apis) {
        Set<String> out = new HashSet<>();
        apis.values().forEach(a -> {
            String method = Json.str(a, "method", "GET"), host = ApiIndex.host(Json.bool(a, "secure", true) ? "https" : "http", Json.str(a, "host", ""), (int) Json.num(a, "port", 443));
            out.add(ApiIndex.exact(method, host, Json.str(a, "path", "/"), Json.str(a, "op", "")));
            Json.list(a, "calls").forEach(c -> out.add(ApiIndex.exact(method, host, Json.str(Prints.map(c), "path", "/"), Json.str(Prints.map(c), "op", ""))));
        });
        return out;
    }

    private static boolean here(Object gid, Map<Integer, ?> apis) {
        return gid instanceof Number n && apis.containsKey(n.intValue());
    }

    private static List<Object> here(List<Object> gids, Map<Integer, ?> apis) {
        return new ArrayList<>(gids.stream().filter(g -> here(g, apis)).toList());
    }

    /** "Already captured" of an API that stays here is not told: called on the other computer, it must not be passed over there. */
    private static boolean seen(String key, Set<String> books, Set<Long> branches) {
        if (!key.matches("(?s)F\\d+\\|.*")) {
            return books.contains(key);
        }
        int bar = key.indexOf('|');
        return books.contains(key.substring(bar + 1)) && branches.contains(Long.parseLong(key.substring(1, bar)));
    }

    private static Object text(Map<String, Object> state, String key, Function<Map<String, Object>, Map<String, Object>> of) {
        String t = Json.str(state, key, null);
        if (t == null || t.isBlank()) {
            return state.get(key);
        }
        try {
            return Json.write(of.apply(Json.parseObject(t)));
        } catch (RuntimeException e) {
            return null;                                     // not readable: it does not go to someone else unread
        }
    }

    private static Map<String, Object> hits(Map<String, Object> h, Map<Integer, ?> apis) {
        Map<String, Object> rows = new LinkedHashMap<>();
        Json.obj(h, "rows").forEach((k, v) -> {
            Map<String, Object> r = new LinkedHashMap<>(Prints.map(v));
            r.put("events", new ArrayList<>(Json.list(r, "events").stream().filter(e -> here(Prints.map(e).get("gid"), apis)).toList()));
            if (!Json.list(r, "events").isEmpty()) {
                rows.put(k, r);
            }
        });
        Map<String, Object> out = new LinkedHashMap<>(h);
        out.put("rows", rows);
        return out;
    }

    private static Map<String, Object> places(Map<String, Object> book, Map<Integer, Map<String, Object>> apis) {
        Map<String, List<Integer>> copies = new LinkedHashMap<>();
        apis.forEach((g, a) -> copies.computeIfAbsent(Json.str(a, "book_key", ""), k -> new ArrayList<>()).add(g));
        Map<String, Object> entries = new LinkedHashMap<>();
        Json.obj(book, "entries").forEach((k, v) -> {
            if (copies.containsKey(k)) {
                Map<String, Object> r = new LinkedHashMap<>(Prints.map(v));
                int first = copies.get(k).stream().min(Comparator.comparingLong((Integer g) -> Json.num(apis.get(g), "dup_no", 1)).thenComparing(g -> g)).orElseThrow();
                Map<String, Object> a = apis.get(first);
                if (r.get("gid") != null && !here(r.get("gid"), apis)) {
                    r.put("gid", (long) first);
                    r.put("pending", Json.bool(a, "pending", false));
                    if (r.get("place") != null) {
                        r.put("place", Json.str(a, "branch", ""));
                    }
                    r.put("history", new ArrayList<>());     // names of the branches that stay
                }
                if (!here(r.get("origin_gid"), apis)) {
                    r.put("origin_gid", r.get("gid"));
                    r.put("origin_branch", Json.str(a, "branch", ""));
                }
                entries.put(k, r);
            }
        });
        Map<String, Object> out = new LinkedHashMap<>(book);
        out.put("entries", entries);
        out.put("log", new ArrayList<>(Json.list(book, "log").stream().filter(e -> here(Prints.map(e).get("gid"), apis)).toList()));
        return out;
    }
}
