package themythofcrawl.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * V_16.21: the IDs of the objects an answer is about. {"orders":[{"id":78,"customer":{"id":5}}]} from /orders gives 78, never 5: an ID of
 * another kind of object in the pool would send a DELETE to the wrong one. Pure.
 */
final class OwnIds {
    /** Around the objects, says nothing about them. */
    private static final Set<String> WRAPS = Set.of("data", "items", "item", "results", "result", "content", "contents", "list", "rows", "records", "record", "entities", "payload",
            "response", "docs", "hits", "value", "values", "body", "page", "edges", "node", "nodes", "elements", "embedded", "objects", "collection");
    private static final Set<String> MADE = Set.of("insert", "inserted", "lastinsert", "created", "new");
    /** Lists that come along with the objects. */
    private static final Set<String> ASIDE = Set.of("filters", "columns", "facets", "sorts", "links", "errors", "warnings", "actions", "permissions", "roles", "menus", "tabs", "options",
            "breadcrumbs", "messages", "tags", "categories", "statuses", "users", "logs");
    private static final int DEEP = 6;

    private OwnIds() {
    }

    /** The objects of the list, in the order of the answer; an answer that is one object gives that one. */
    static List<String> listed(byte[] body, String family) {
        Object root = parse(body);
        Set<String> out = new LinkedHashSet<>();
        List<Object> at = root == null ? List.of() : List.of(root);
        for (int depth = 0; depth < DEEP && !at.isEmpty(); depth++) {
            List<List<?>> own = new ArrayList<>(), plain = new ArrayList<>(), other = new ArrayList<>();
            List<Object> next = new ArrayList<>();
            for (Object x : at) {
                if (list(x) != null) {
                    own.add(list(x));
                } else if (x instanceof Map<?, ?> m) {
                    m.forEach((k, v) -> {
                        List<?> l = list(v);
                        if (l != null) {
                            (own(k, family) ? own : wraps(k) ? plain : other).add(l);
                        } else if (v instanceof Map && (own(k, family) || wraps(k))) {
                            next.add(v);
                        }
                        if (l == null && v instanceof List<?> e && !e.isEmpty()) {
                            other.add(List.of());                            // a list of words: not the only one any more
                        }
                    });
                }
            }
            // {"campaigns":[...]} as the only list of /promotions is the list of /promotions, "filters" never is
            List<List<?>> use = !own.isEmpty() ? own : !plain.isEmpty() ? plain : next.isEmpty() && other.size() == 1 && !aside(at, other.get(0)) ? other : List.of();
            use.forEach(l -> l.forEach(e -> add(out, e, family)));
            if (!out.isEmpty()) {
                return new ArrayList<>(out);
            }
            at = next;
        }
        String one = made(body, family);
        return one == null ? List.of() : List.of(one);
    }

    private static boolean aside(List<Object> at, List<?> l) {
        return at.stream().anyMatch(x -> x instanceof Map<?, ?> m && m.entrySet().stream().anyMatch(e -> e.getValue() == l && ASIDE.contains(plain(e.getKey()))));
    }

    /** The object that was just made; null = the answer does not say it. */
    static String made(byte[] body, String family) {
        Object root = parse(body);
        List<Object> at = root == null ? List.of() : List.of(root);
        for (int depth = 0; depth < DEEP && !at.isEmpty(); depth++) {
            List<Object> next = new ArrayList<>();
            for (Object x : at) {
                if (x instanceof Map<?, ?> m) {
                    String id = id(m, family, true);
                    if (id != null) {
                        return id;
                    }
                    m.forEach((k, v) -> {
                        if (own(k, family)) {
                            next.add(0, v);
                        } else if (wraps(k)) {
                            next.add(v);
                        }
                    });
                } else if (x instanceof List<?> l && !l.isEmpty()) {
                    next.add(l.get(0));
                }
            }
            at = next;
        }
        return null;
    }

    /** The object of this kind in an answer about something else: {"id":5,"orderId":91} or {"id":5,"order":{"id":91}} for /orders; null = none is named. */
    static String named(byte[] body, String family) {
        String noun = IdSwap.noun(family);
        Object root = noun.isEmpty() ? null : parse(body);
        List<Object> at = root == null ? List.of() : List.of(root);
        for (int depth = 0; depth < DEEP && !at.isEmpty(); depth++) {
            List<Object> next = new ArrayList<>();
            for (Object x : at) {
                if (x instanceof List<?> l && !l.isEmpty()) {
                    next.add(l.get(0));
                } else if (x instanceof Map<?, ?> m) {
                    for (Map.Entry<?, ?> e : m.entrySet()) {
                        String key = String.valueOf(e.getKey()), stem = IdSwap.stem(key), v = scalar(e.getValue());
                        if (v != null && stem != null && !stem.isEmpty() && IdSwap.one(stem).equals(noun) && !key.toLowerCase(Locale.ROOT).endsWith("code")) {
                            return v;
                        }
                    }
                    for (Map.Entry<?, ?> e : m.entrySet()) {
                        Object v = e.getValue() instanceof List<?> l && !l.isEmpty() ? l.get(0) : e.getValue();
                        String id = own(e.getKey(), family) && v instanceof Map<?, ?> o ? id(o, family, true) : null;
                        if (id != null) {
                            return id;
                        }
                        if (wraps(e.getKey())) {
                            next.add(v);
                        }
                    }
                }
            }
            at = next;
        }
        return null;
    }

    private static void add(Set<String> out, Object x, String family) {
        if (x instanceof Map<?, ?> m) {
            Object inner = m.get("node");                                    // GraphQL: {"node":{"id":...}}
            String id = id(inner instanceof Map<?, ?> n && m.size() <= 2 ? n : m, family, false);
            if (id != null) {
                out.add(id);
            }
        }
    }

    /** "id" first, then the name of the object with "id" behind it. */
    private static String id(Map<?, ?> m, String family, boolean made) {
        String noun = IdSwap.noun(family), best = null;
        int rank = 9;
        for (Map.Entry<?, ?> e : m.entrySet()) {
            String stem = IdSwap.stem(String.valueOf(e.getKey())), v = scalar(e.getValue());
            if (stem == null || v == null) {
                continue;
            }
            boolean code = String.valueOf(e.getKey()).toLowerCase(Locale.ROOT).endsWith("code");
            int r = stem.isEmpty() && !code ? 0 : !noun.isEmpty() && IdSwap.one(stem).equals(noun) && !code ? 1 : made && MADE.contains(stem) ? 2 : 9;
            if (r < rank) {
                rank = r;
                best = v;
            }
        }
        return best;
    }

    private static String scalar(Object v) {
        if (v instanceof Map<?, ?> m && m.get("$oid") instanceof String s) {
            return s;
        }
        String s = v instanceof String || v instanceof Number && !(v instanceof Double) ? String.valueOf(v) : null;
        return s == null || s.isBlank() || s.length() > 128 || s.chars().anyMatch(Character::isWhitespace) || "0".equals(s) ? null : s;
    }

    private static List<?> list(Object v) {
        return v instanceof List<?> l && !l.isEmpty() && l.get(0) instanceof Map ? l : null;
    }

    /** "orders", "orderList", "order" of /orders. */
    private static boolean own(Object key, String family) {
        String k = plain(key), noun = IdSwap.noun(family);
        if (noun.isEmpty()) {
            return false;
        }
        for (String end : new String[] {"list", "items", "data", "page", "set"}) {
            if (k.endsWith(end) && IdSwap.one(k.substring(0, k.length() - end.length())).equals(noun)) {
                return true;
            }
        }
        return IdSwap.one(k).equals(noun);
    }

    private static boolean wraps(Object key) {
        return WRAPS.contains(plain(key));
    }

    private static String plain(Object key) {
        return String.valueOf(key).replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }

    private static Object parse(byte[] body) {
        if (body == null || body.length == 0) {
            return null;
        }
        String s = new String(body, StandardCharsets.UTF_8).strip();
        if (s.startsWith(")]}'")) {
            s = s.substring(s.startsWith(")]}',") ? 5 : 4).stripLeading();
        }
        if (!s.startsWith("{") && !s.startsWith("[")) {
            return null;
        }
        try {
            return Json.parse(s);
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }
}
