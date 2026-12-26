package themythofcrawl.carry;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_16.13 (P3): what each API was at the moment two workspaces separated, part by part, so that later one can tell which side
 * changed which part. A part that is a plain fact is a hash; tags, bugs and questions are listed one by one, because adding one
 * on each side is not a conflict.
 *
 * <p>Empty values are left out before hashing: a newer JCrawl that writes one more field does not make every API "changed".
 */
public final class Prints {
    /** When the API was captured: the same number with another one of these is another API. */
    public static final String BORN = "born";
    /** Request, response, the crawl account's row: one whole, half of it from each side would be wrong. */
    public static final String MSG = "msg";
    public static final String VERSIONS = "old";
    public static final String MISC = "misc";
    public static final String PLACE = "place";
    public static final String TAGS = "tags";
    public static final String BUGS = "bugs";
    public static final String QA = "qa";
    public static final String ROLES = "roles";
    public static final String OVERRIDES = "over";
    /** What an earlier merge wrote for "Cần xử lý" and nobody looked at yet. */
    public static final String NOTES = "notes";
    /** V_16.14: the addresses an API was called with, and how often. Another call is not work on the API. */
    public static final String CALLS = "calls";
    /** {@link #MSG} of an API whose messages stayed on the other computer. */
    static final String BARE = "nhe";
    /** V_16.14: the API whose line this one was put into; JCrawl does that by itself. */
    public static final String FOLD = "fold";
    private static final List<String> NOT_WORK = List.of(NOTES, CALLS, FOLD);
    /** Stands for the crawl account's own row in {@link #rowFiles}. */
    public static final String ORIGINAL = "@goc";

    static final List<String> MSG_KEYS = List.of("host", "port", "secure", "method", "path", "orig_status", "orig_length", "has_orig_resp",
            "first_ok", "exchange", "captured_req", "captured_host", "captured_port", "captured_secure", themythofcrawl.app.GroupCodec.BARE);
    static final List<String> MSG_FILES = List.of("orig.req", "orig.resp", "orig.captured.req", "orig.pair.req", "ok.req", "ok.resp");
    /** What a role's row says about its last send; when and how long it took is not a difference. */
    static final List<String> MISC_KEYS = List.of("suspected_refresh", "triggered_by_action", "copy_stt", "copied", themythofcrawl.app.GroupCodec.RESEND);
    static final List<String> ROW_KEYS = List.of("status", "length", "error", "custom_req", "sent_req", "resp");

    private Prints() {
    }

    public static Map<Integer, Map<String, Object>> of(WsDoc d) {
        Map<Integer, Map<String, Object>> out = new TreeMap<>();
        for (Integer gid : d.apis.keySet()) {
            out.put(gid, of(d, gid));
        }
        return out;
    }

    public static Map<String, Object> of(WsDoc d, int gid) {
        Map<String, Object> doc = d.apis.get(gid);
        Map<String, Object> p = new LinkedHashMap<>();
        p.put(BORN, born(doc));
        MessageDigest h = sha();
        for (String k : MSG_KEYS) {
            add(h, k, doc.get(k));
        }
        java.util.Set<String> has = themythofcrawl.app.GroupCodec.fileNames(doc);
        for (String f : MSG_FILES) {
            if (has.contains(f)) {
                bytes(h, f, d.messages.read(gid, f));
            }
        }
        add(h, "row", row(d, gid, ORIGINAL, Json.obj(doc, "orig")));
        p.put(MSG, Json.bool(doc, themythofcrawl.app.GroupCodec.BARE, false) ? BARE : hex(h));
        List<Object> old = new ArrayList<>();
        for (Object o : Json.list(doc, "versions")) {
            old.add(version(d, gid, map(o)));
        }
        p.put(VERSIONS, old);
        p.put(PLACE, place(doc));
        p.put(TAGS, new ArrayList<>(Json.list(doc, "tags")));
        p.put(BUGS, items(doc, "bugs"));
        p.put(QA, items(doc, "qa"));
        Map<String, Object> over = new LinkedHashMap<>(Json.obj(doc, "overrides"));
        over.values().removeIf(java.util.Objects::isNull);
        p.put(OVERRIDES, over);
        Map<String, Object> rows = new LinkedHashMap<>();
        rowsOf(doc).forEach((key, row) -> rows.put(key, blank(row) ? "" : row(d, gid, key, row)));
        p.put(ROLES, rows);
        Map<String, Object> misc = new LinkedHashMap<>();
        for (String k : MISC_KEYS) {
            misc.put(k, doc.get(k));
        }
        p.put(MISC, misc);
        List<Object> notes = new ArrayList<>();
        Json.list(doc, "merge_notes").forEach(n -> notes.add(hash(n)));
        p.put(NOTES, notes);
        p.put(CALLS, MergeApis.print(doc));
        p.put(FOLD, Json.num(doc, "folded_into", 0));
        return p;
    }

    static String born(Map<String, Object> doc) {
        long ms = Json.num(doc, "created_ms", 0);
        return ms > 0 ? String.valueOf(ms) : Json.str(doc, "created", "");
    }

    /** An exchange in "Bản cũ", whatever number it has and whenever it was put there. */
    static String version(WsDoc d, int gid, Map<String, Object> v) {
        long id = Json.num(v, "id", 0);
        MessageDigest h = sha();
        for (String k : List.of("row", "method", "path", "host", "status")) {
            add(h, k, v.get(k));
        }
        bytes(h, "req", d.messages.read(gid, "v" + id + ".req"));
        bytes(h, "resp", d.messages.read(gid, "v" + id + ".resp"));
        return hex(h);
    }

    /** Nothing was sent or edited in this row. */
    static boolean blank(Map<String, Object> row) {
        return row == null || row.get("status") == null && !Json.bool(row, "resp", false) && !Json.bool(row, "custom_req", false)
                && !Json.bool(row, "sent_req", false) && Json.str(row, "error", "").isEmpty();
    }

    static Map<String, Object> place(Map<String, Object> doc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("branch", Json.str(doc, "branch", ""));
        m.put("pending", Json.bool(doc, "pending", false));
        m.put("hidden", hidden(doc));
        return m;
    }

    /** Hidden by the user, not because it is shown inside another line. */
    static boolean hidden(Map<String, Object> doc) {
        return Json.bool(doc, "hidden", false) && Json.num(doc, "folded_into", 0) == 0;
    }

    /** Each role's row, by role; a role listed twice gets a number. The crawl account's row belongs to {@link #MSG}. */
    static Map<String, Map<String, Object>> rowsOf(Map<String, Object> doc) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Object o : Json.list(doc, "results")) {
            Map<String, Object> r = map(o);
            String key = Json.str(r, "key", "");
            key = Text.blank(key) ? Json.str(r, "name", "") : key;
            String k = key;
            for (int n = 2; out.containsKey(k); n++) {
                k = key + "#" + n;
            }
            out.put(k, r);
        }
        return out;
    }

    static String[] rowFiles(String key, Map<String, Object> row) {
        long id = Json.num(row, "id", 0);
        return ORIGINAL.equals(key) ? new String[] {"orig.custom.req", "orig.sent.req", "orig.sent.resp"}
                : new String[] {"r" + id + ".req", "r" + id + ".sent.req", "r" + id + ".resp"};
    }

    /** Whether each of {@link #rowFiles} belongs to the row. */
    static final String[] ROW_FLAGS = {"custom_req", "sent_req", "resp"};

    private static String row(WsDoc d, int gid, String key, Map<String, Object> row) {
        MessageDigest h = sha();
        for (String k : ROW_KEYS) {
            add(h, k, row.get(k));
        }
        String[] files = rowFiles(key, row);
        for (int i = 0; i < files.length; i++) {
            if (Json.bool(row, ROW_FLAGS[i], false)) {
                bytes(h, ROW_FLAGS[i], d.messages.read(gid, files[i]));
            }
        }
        return hex(h);
    }

    /** Items with an id: id -> hash of the item. */
    private static Map<String, Object> items(Map<String, Object> doc, String key) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Object o : Json.list(doc, key)) {
            Map<String, Object> item = new LinkedHashMap<>(map(o));
            item.remove("no");           // V_16.17: the number of a question is given again when two machines gave the same one
            m.put(Json.str(item, "id", ""), hash(item));
        }
        return m;
    }

    static String hash(Object value) {
        MessageDigest h = sha();
        h.update(canon(value).getBytes(StandardCharsets.UTF_8));
        return hex(h);
    }

    /**
     * Same content, whatever the key order; null, false, 0, "" and empty lists count as not there. A map of only yes and no is a
     * choice per name (roles of an API or a branch): there "no" is not the same as nothing chosen.
     */
    static boolean same(Object a, Object b) {
        return canon(a).equals(canon(b));
    }

    /** Two prints that differ at most in how often the API was called. */
    static boolean sameButTimes(Map<String, Object> a, Map<String, Object> b) {
        if (a == null || b == null) {
            return a == b;
        }
        Map<String, Object> x = new LinkedHashMap<>(a);
        Map<String, Object> y = new LinkedHashMap<>(b);
        x.remove(CALLS);
        y.remove(CALLS);
        return same(x, y) && Json.obj(a, CALLS).keySet().equals(Json.obj(b, CALLS).keySet());
    }

    /** Two prints of an API that differ at most in what was looked at or called: that is not work on the API. */
    static boolean sameWork(Map<String, Object> a, Map<String, Object> b) {
        return same(work(a), work(b));
    }

    static Map<String, Object> work(Map<String, Object> print) {
        if (print == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>(print);
        m.keySet().removeAll(NOT_WORK);
        return m;
    }

    static String canon(Object v) {
        Object c = clean(v);
        return c == null ? "" : Json.write(c);
    }

    private static Object clean(Object v) {
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> out = new TreeMap<>();
            if (!m.isEmpty() && m.values().stream().allMatch(x -> x instanceof Boolean)) {
                m.forEach((k, x) -> out.put(String.valueOf(k), x));
                return out;
            }
            m.forEach((k, x) -> {
                Object c = clean(x);
                if (c != null) {
                    out.put(String.valueOf(k), c);
                }
            });
            return out.isEmpty() ? null : out;
        }
        if (v instanceof List<?> l) {
            List<Object> out = new ArrayList<>();
            for (Object x : l) {
                Object c = clean(x);
                out.add(c == null ? "" : c);
            }
            return out.isEmpty() ? null : out;
        }
        if (v instanceof Number n) {
            return n.doubleValue() == 0 ? null : n.doubleValue() == n.longValue() ? (Object) n.longValue() : (Object) n.doubleValue();
        }
        return v == null || "".equals(v) || Boolean.FALSE.equals(v) ? null : v;
    }

    private static void add(MessageDigest h, String key, Object value) {
        String c = canon(value);
        if (!c.isEmpty()) {
            h.update((key + "=" + c + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void bytes(MessageDigest h, String name, byte[] b) {
        if (b != null) {
            h.update((name + ":" + b.length + "\n").getBytes(StandardCharsets.UTF_8));
            h.update(b);
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : new LinkedHashMap<>();
    }

    private static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(MessageDigest h) {
        return HexFormat.of().formatHex(h.digest(), 0, 16);
    }
}
