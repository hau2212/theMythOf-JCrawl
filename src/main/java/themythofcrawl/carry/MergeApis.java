package themythofcrawl.carry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import themythofcrawl.app.SameApi;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * V_16.14: which API is which, by what both sides together have seen: /orders/15 of one computer and /orders/27 of the other are
 * one API although neither side could know. The calls and the marks are put together here as well.
 */
final class MergeApis {
    /** Calls one API keeps, as {@link themythofcrawl.model.ApiGroup#MAX_CALLS}. */
    private static final int MAX = themythofcrawl.model.ApiGroup.MAX_CALLS;
    /** In {@link Prints#CALLS}: calls that found no room. */
    static final String MORE = "";

    /** At least one side compares APIs the way of V_16.14, so the result does. */
    final boolean joint;
    private final Map<Integer, String> main = new HashMap<>();
    private final Map<Integer, String> other = new HashMap<>();
    /** The own request of an API whose document does not list it as a call: captured before V_16.14. */
    private final Map<Integer, Map<String, Object>> mainOwn = new HashMap<>(), otherOwn = new HashMap<>();

    /** The side already compares APIs the way of V_16.14. */
    static boolean knows(WsDoc d) {
        return Json.num(d.state, "api_identity", 1) >= 2;
    }

    MergeApis(WsDoc a, WsDoc b, List<ApiMatch.Rule> marks) {
        ApiIndex index = new ApiIndex();
        Map<Integer, String> inA = new LinkedHashMap<>();
        Map<Integer, String> inB = new LinkedHashMap<>();
        joint = knows(a) || knows(b);
        if (joint) {
            index.setRules(marks);
            for (WsDoc d : List.of(a, b)) {
                index.learn(Json.list(d.state, "api_data").stream().map(String::valueOf).toList());
            }
            a.apis.forEach((g, doc) -> read(index, a, g, doc, inA, mainOwn));
            b.apis.forEach((g, doc) -> read(index, b, g, doc, inB, otherOwn));
            for (int i = 0; i < 20 && index.unsettled(); i++) {
                index.settle();
            }
        }
        fill(a, inA, index, main);
        fill(b, inB, index, other);
    }

    private static void fill(WsDoc d, Map<Integer, String> own, ApiIndex index, Map<Integer, String> to) {
        d.apis.forEach((g, doc) -> {
            String k = Json.str(doc, "book_key", null);
            String exact = own.get(g);
            if (k != null && exact != null && !(doc.get("target_row") instanceof Number)) {     // a row of the Excel list decides first
                String now = index.keyOf(exact);
                k = now == null ? k : now;
            }
            to.put(g, k);
        });
    }

    private static void read(ApiIndex index, WsDoc d, int gid, Map<String, Object> doc, Map<Integer, String> own,
                             Map<Integer, Map<String, Object>> unlisted) {
        if (Text.blank(Json.str(doc, "host", ""))) {
            return;
        }
        String host = host(doc);
        String op = Json.str(doc, "op", "");
        String exact = ApiIndex.exact(method(doc), host, Json.str(doc, "path", "/"), op);
        boolean there = false;
        List<Object> replies = Json.list(doc, "replies");
        for (Object o : Json.list(doc, "calls")) {
            Map<String, Object> c = Prints.map(o);
            ApiMatch.Call x = new ApiMatch.Call(method(doc), host, Json.str(c, "path", "/"), Json.str(c, "op", ""), shape(replies, c), texts(c, "echo"), Map.of());
            String id = ApiIndex.exact(x.method(), host, x.path(), x.op());
            index.restore(x, id);
            there |= id.equals(exact) && !x.shape().equals(ApiMatch.Shape.NONE);
        }
        if (!there) {                                        // captured before V_16.14: from its messages
            ApiMatch.Reply r = SameApi.reply(Json.bool(doc, "has_orig_resp", false) ? d.messages.read(gid, "orig.resp") : null);
            ApiMatch.Call x = SameApi.call(method(doc), service(doc), Json.str(doc, "path", "/"), d.messages.read(gid, "orig.req"), r);
            exact = ApiIndex.exact(x.method(), host, x.path(), x.op());
            index.restore(x, exact);
            index.learn(r.said());
            if (Json.list(doc, "calls").isEmpty()) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("path", ApiIndex.clean(x.path()));
                if (!x.op().isEmpty()) {
                    c.put("op", x.op());
                }
                c.put("status", Json.num(doc, "orig_status", 0));
                c.put("shape", Map.of("kind", x.shape().kind(), "names", new ArrayList<Object>(new TreeSet<>(x.shape().keys()))));
                if (!x.echoes().isEmpty()) {
                    c.put("echo", new ArrayList<Object>(new TreeSet<>(x.echoes())));
                }
                c.put("last", Json.num(doc, "created_ms", 0));
                c.put("times", 1L);
                unlisted.put(gid, c);
            }
        }
        own.put(gid, exact);
    }

    private static Service service(Map<String, Object> doc) {
        return new Service(Json.str(doc, "host", ""), (int) Json.num(doc, "port", 443), Json.bool(doc, "secure", true));
    }

    private static String host(Map<String, Object> doc) {
        Service s = service(doc);
        return ApiIndex.host(s.protocol(), s.host(), s.port());
    }

    private static String method(Map<String, Object> doc) {
        return Json.str(doc, "method", "GET");
    }

    private static ApiMatch.Shape shape(List<Object> replies, Map<String, Object> call) {
        int at = (int) Json.num(call, "reply", -1);
        if (at < 0 || at >= replies.size()) {
            return ApiMatch.Shape.NONE;
        }
        Map<String, Object> r = Prints.map(replies.get(at));
        return new ApiMatch.Shape(Json.str(r, "kind", ""), texts(r, "names"));
    }

    private static Set<String> texts(Map<String, Object> m, String key) {
        Set<String> out = new TreeSet<>();
        Json.list(m, key).forEach(o -> out.add(String.valueOf(o)));
        return out;
    }

    /** The "same API" key of an API of the main side, null = it has none. */
    String main(int gid) {
        return main.get(gid);
    }

    String other(int gid) {
        return other.get(gid);
    }

    // ------------------------------------------------------------------ the calls of one API
    static String id(Map<String, Object> call) {
        String op = Json.str(call, "op", "");
        return ApiIndex.clean(Json.str(call, "path", "/")) + (op.isEmpty() ? "" : " [" + op + "]");
    }

    /** For {@link Prints}: every address and how often it was called. */
    static Map<String, Object> print(Map<String, Object> doc) {
        Map<String, Object> m = new java.util.TreeMap<>();
        for (Object o : Json.list(doc, "calls")) {
            Map<String, Object> c = Prints.map(o);
            m.merge(id(c), Math.max(1, Json.num(c, "times", 1)), (a, b) -> (Long) a + (Long) b);
        }
        if (Json.num(doc, "more_calls", 0) > 0) {
            m.put(MORE, Json.num(doc, "more_calls", 0));
        }
        return m;
    }

    /**
     * The calls of API {@code m} here and {@code c} there in one list; how often adds up. Null = the other side has nothing new.
     *
     * @param mineWas what this side had when both were the same, null = no such time
     * @param was     what the other side had then
     */
    Map<String, Object> calls(int m, Map<String, Object> ours, int c, Map<String, Object> theirs, Map<String, Object> mineWas, Map<String, Object> was) {
        return calls(ours, mainOwn.get(m), theirs, otherOwn.get(c), mineWas, was);
    }

    static Map<String, Object> calls(Map<String, Object> ours, Map<String, Object> ourOwn, Map<String, Object> theirs, Map<String, Object> theirOwn,
                                     Map<String, Object> mineWas, Map<String, Object> was) {
        boolean common = mineWas != null;
        Map<String, Map<String, Object>> all = open(ours);
        Map<String, Map<String, Object>> there = open(theirs);
        if (ourOwn != null) {
            all.putIfAbsent(id(ourOwn), ourOwn);
        }
        if (theirOwn != null) {
            there.putIfAbsent(id(theirOwn), theirOwn);
        }
        // went to another API there, which comes along; this one's own address stays
        String own = id(ours);
        boolean any = common && all.entrySet().removeIf(e -> !e.getKey().equals(own) && was.containsKey(e.getKey()) && !there.containsKey(e.getKey())
                && times(e.getValue()) == Json.num(mineWas, e.getKey(), 0));
        long more = Math.max(0, Json.num(theirs, "more_calls", 0) - Json.num(was, MORE, 0));
        for (Map.Entry<String, Map<String, Object>> e : there.entrySet()) {
            Map<String, Object> y = e.getValue();
            Map<String, Object> x = all.get(e.getKey());
            long now = times(y);
            long add = Math.max(0, now - Json.num(was, e.getKey(), 0));
            if (x == null) {
                if (was.containsKey(e.getKey()) && add == 0) {
                    continue;                                // moved to another API here since
                }
                if (all.size() >= MAX) {
                    more++;
                } else {
                    all.put(e.getKey(), y);
                    any = true;
                }
                continue;
            }
            if (!was.containsKey(e.getKey()) && x.get("last") != null && Prints.same(x.get("last"), y.get("last"))) {
                add = Math.max(0, now - times(x));           // a copy of one and the same capture
            }
            boolean shape = NO_REPLY.equals(x.get("shape")) && !NO_REPLY.equals(y.get("shape"));
            if (add == 0 && !shape) {
                continue;
            }
            Map<String, Object> n = new LinkedHashMap<>(x);
            if (shape) {
                n.put("shape", y.get("shape"));
                n.put("echo", y.get("echo"));
            }
            if (Json.num(y, "last", 0) > Json.num(x, "last", 0)) {
                n.put("last", y.get("last"));
                n.put("status", Json.num(y, "status", 0) != 0 ? y.get("status") : x.get("status"));
            }
            n.put("times", times(x) + add);
            all.put(e.getKey(), n);
            any = true;
        }
        if (!any && more == 0 || all.isEmpty()) {
            return null;
        }
        return close(all, Json.num(ours, "more_calls", 0) + more);
    }

    private static final Map<String, Object> NO_REPLY = Map.of("kind", "", "names", List.of());

    private static long times(Map<String, Object> call) {
        return Math.max(1, Json.num(call, "times", 1));
    }

    /** Each call with its own reply. */
    private static Map<String, Map<String, Object>> open(Map<String, Object> doc) {
        List<Object> replies = Json.list(doc, "replies");
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Object o : Json.list(doc, "calls")) {
            Map<String, Object> c = new LinkedHashMap<>(Prints.map(o));
            int at = (int) Json.num(c, "reply", -1);
            Map<String, Object> r = at < 0 || at >= replies.size() ? NO_REPLY : Prints.map(replies.get(at));
            c.remove("reply");
            c.put("shape", Map.of("kind", Json.str(r, "kind", ""), "names", new ArrayList<Object>(texts(r, "names"))));
            out.putIfAbsent(id(c), c);
        }
        return out;
    }

    private static Map<String, Object> close(Map<String, Map<String, Object>> all, long more) {
        List<Object> replies = new ArrayList<>();
        List<Object> calls = new ArrayList<>();
        for (Map<String, Object> c : all.values()) {
            int at = replies.indexOf(c.get("shape"));
            if (at < 0) {
                at = replies.size();
                replies.add(c.get("shape"));
            }
            Map<String, Object> n = new LinkedHashMap<>();
            for (String k : List.of("path", "op", "status", "reply", "echo", "last", "times")) {
                Object v = k.equals("reply") ? Long.valueOf(at) : c.get(k);
                if (v != null) {
                    n.put(k, v);
                }
            }
            calls.add(n);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("replies", replies);
        out.put("calls", calls);
        out.put("more_calls", more);
        return out;
    }

    // ------------------------------------------------------------------ marks
    static List<ApiMatch.Rule> rules(Map<String, Object> state) {
        List<ApiMatch.Rule> out = new ArrayList<>();
        Json.list(state, "api_marks").forEach(o -> out.add(SameApi.fromMap(Prints.map(o))));
        return out;
    }

    /**
     * The marks of both sides. A value one side approved and the other keeps apart stays apart: an API too many can be seen, one
     * that is hidden in another cannot.
     *
     * @param odd gets the values both sides decided differently
     */
    static List<ApiMatch.Rule> marks(List<ApiMatch.Rule> mine, List<ApiMatch.Rule> their, List<ApiMatch.Rule> mineWas, List<ApiMatch.Rule> theirWas,
                                     boolean common, Set<String> odd) {
        Map<String, ApiMatch.Rule> m = byId(mine), o = byId(their), mw = byId(mineWas), ow = byId(theirWas);
        Map<String, ApiMatch.Rule> r = new LinkedHashMap<>(m);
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
            ApiMatch.Rule x = m.get(k);
            r.put(k, x == null ? y : both(x, y, mw.get(k), ow.get(k), odd));
        });
        // the same place under two names: one mark when they have a value in common, else nobody knows whether they mean the same
        List<ApiMatch.Rule> out = new ArrayList<>();
        r.forEach((k, x) -> {
            for (int i = 0; i < out.size(); i++) {
                ApiMatch.Rule z = out.get(i);
                if (!(m.containsKey(k) && m.containsKey(ApiIndex.id(z))) && place(z).equals(place(x)) && z.yes().stream().anyMatch(x.yes()::contains)) {
                    ApiMatch.Rule same = new ApiMatch.Rule(x.host(), z.prefix(), z.name(), x.pieces(), x.yes(), x.keep(), x.next(), x.all());
                    out.set(i, both(z, same, null, null, odd));
                    return;
                }
            }
            out.add(x);
        });
        return out;
    }

    private static String place(ApiMatch.Rule r) {
        return r.host() + " " + r.prefix().replaceAll("\\{[^/{}]*\\}", "{}") + "/" + String.join("{}", r.pieces());
    }

    private static Map<String, ApiMatch.Rule> byId(List<ApiMatch.Rule> l) {
        Map<String, ApiMatch.Rule> m = new LinkedHashMap<>();
        l.forEach(r -> m.put(ApiIndex.id(r), r));
        return m;
    }

    private static ApiMatch.Rule both(ApiMatch.Rule x, ApiMatch.Rule y, ApiMatch.Rule xw, ApiMatch.Rule yw, Set<String> odd) {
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
        Merge.three(List.copyOf(x.next()), List.copyOf(y.next()), yw == null ? List.of() : List.copyOf(yw.next())).forEach(o -> next.add((String) o));
        boolean every = x.all() == y.all() ? x.all() : yw != null && y.all() != yw.all() ? y.all() : xw != null && x.all() != xw.all() && x.all();
        return new ApiMatch.Rule(x.host(), x.prefix(), x.name(), x.pieces(), yes, keep, next, every);
    }

    /** 1 = one of the values, -1 = kept apart, 0 = nothing said. */
    private static int says(ApiMatch.Rule r, String v) {
        return r == null ? 0 : r.keep().contains(v) ? -1 : r.yes().contains(v) ? 1 : 0;
    }
}
