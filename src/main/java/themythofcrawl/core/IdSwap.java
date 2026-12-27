package themythofcrawl.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V_16.21: the IDs of one request, where each of them stands, and the same request with another ID in the places that were chosen. Works on
 * bytes: whatever is not one of these places stays exactly as it was, also in a body that is a file or a form with pictures. Pure.
 */
public final class IdSwap {
    public enum In {
        PATH, QUERY, BODY
    }

    /** How the value is written at its place. */
    public enum As {
        SEGMENT, PARAM, STRING, NUMBER, TEXT, XML
    }

    /**
     * One place. {@code name}: the field, or for a piece of the path the piece before it. {@code nth}: which piece of the path, or which field of
     * that name. {@code family}: the collection the ID belongs to ("/shops/{id}/products"), "" = only the name of the field says something
     * ("cart", see {@link #noun}). {@code code}: a number, a UUID or the like; false = a word JCrawl learned to be a value.
     */
    public record Place(In in, String name, int nth, String value, String family, String noun, boolean code, int from, int to, As how) {
        /** Finds the same place in another request of this API. */
        public String key() {
            return in + ":" + (in == In.PATH ? "" : name) + ":" + nth;
        }
    }

    private static final Pattern CODE = Pattern.compile(
            "\\d+|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}|[0-9a-fA-F]{16,32}");
    private static final Pattern JSON = Pattern.compile("\"([\\w$.\\-]{1,64})\"\\s*:\\s*(?:\"([^\"\\\\\\s]{1,128})\"|(\\d{1,40})(?![\\d.eE]))");
    private static final Pattern PARAM = Pattern.compile("(?<=^|&)([\\w.%\\[\\]\\-]{1,64})=([^&#\\s]{1,128})(?=&|#|\\s|$)");
    /** What was read up to the end of a line is never given back ("+"): a long line of nothing else took seconds before. */
    private static final Pattern PART = Pattern.compile("(?i)content-disposition:[^\\r\\n]{0,200}?\\bname=\"([^\"\\r\\n]{1,64}+)\"([^\\r\\n]{0,400}+)\\r?\\n(?:[^\\r\\n]{1,400}+\\r?\\n){0,8}+\\r?\\n([^\\r\\n]{1,128}+)(?=\\r?\\n--)");
    private static final Pattern XML = Pattern.compile("<(?:[\\w.\\-]{1,40}:)?([\\w.\\-]{1,64})>([^<>\\s]{1,128})</");
    /** Fields of these names say nothing about whose ID it is: it is the one of the object the path speaks of. */
    private static final Set<String> ANY = Set.of("", "target", "object", "resource", "entity", "record", "ref", "item", "selected", "current", "model", "row");
    /** Words that only end like "id". */
    private static final Set<String> NOT_IDS = Set.of("paid", "unpaid", "prepaid", "postpaid", "valid", "invalid", "isvalid", "grid", "void", "avoid", "solid", "rapid",
            "liquid", "fluid", "android", "hybrid", "mid", "said", "aid", "kid", "lid", "acid", "humid", "covid", "ispaid", "overpaid", "repaid", "maid", "raid", "druid");

    /** "/api/2/orders": a small number right after these is a version. */
    private static final Set<String> VERSIONED = Set.of("api", "rest", "v", "version", "ver");

    /** Something is done to the object whose ID comes along. */
    private static final Set<String> ACTS = Set.of("delete", "remove", "destroy", "cancel", "revoke", "archive", "restore", "close", "reopen", "approve", "reject", "update", "edit",
            "confirm", "pay", "refund", "lock", "unlock", "ban", "unban", "block", "unblock", "activate", "deactivate", "enable", "disable", "assign", "complete", "finish",
            "publish", "unpublish", "suspend", "resume", "verify", "detail", "details", "get", "view", "change", "set", "move", "rename", "reset");

    private final byte[] raw;
    private final List<Place> places;
    private final String family;
    private final boolean others;

    private IdSwap(byte[] raw, List<Place> places, String family, boolean others) {
        this.raw = raw;
        this.others = others;
        this.places = Collections.unmodifiableList(places);
        this.family = family;
    }

    /** {@code template}: the path with its variables, see {@link ActionEngine#template}. */
    public static IdSwap read(byte[] request, UnaryOperator<String> template) {
        byte[] raw = request == null ? new byte[0] : request;
        String s = new String(raw, StandardCharsets.ISO_8859_1);
        List<Place> out = new ArrayList<>();
        int line = 0;
        while (line < s.length() && s.charAt(line) != '\r' && s.charAt(line) != '\n') {
            line++;
        }
        int a = s.indexOf(' ');
        if (a < 0 || a >= line) {
            return new IdSwap(raw, out, "/", false);
        }
        a++;
        int b = s.lastIndexOf(' ', line - 1);
        if (b < a || !s.startsWith("HTTP/", b + 1)) {
            b = line;
        }
        int scheme = s.indexOf("://", a);
        if (scheme > 0 && scheme < b && s.charAt(a) != '/') {
            int slash = s.indexOf('/', scheme + 3);
            a = slash < 0 || slash > b ? b : slash;
        }
        int q = a;
        while (q < b && s.charAt(q) != '?' && s.charAt(q) != '#') {
            q++;
        }
        String path = s.substring(a, q);
        List<String> named = pieces(template.apply(path));
        if (named.size() != pieces(path).size()) {
            named = pieces(ActionEngine.normalizePathTemplate(path));
        }
        String family = ActionEngine.familyKey("/" + String.join("/", named));
        String before = "";
        int n = 0;
        for (int i = a; i < q; ) {
            if (s.charAt(i) == '/') {
                i++;
                continue;
            }
            int e = s.indexOf('/', i);
            e = e < 0 || e > q ? q : e;
            String seg = s.substring(i, e);
            boolean code = CODE.matcher(seg).matches(), version = code && seg.length() <= 2 && e < q && VERSIONED.contains(before.toLowerCase(Locale.ROOT));
            if (!version && n < named.size() && (code || named.get(n).startsWith("{"))) {
                String own = ActionEngine.familyKey("/" + String.join("/", named.subList(0, n + 1)));
                out.add(new Place(In.PATH, before, n, seg, own, noun(own), code, i, e, As.SEGMENT));
            } else {
                before = seg;
            }
            n++;
            i = e;
        }
        Map<String, Integer> seen = new HashMap<>();
        if (q < b && s.charAt(q) == '?') {
            find(PARAM, s.substring(q + 1, b), q + 1, In.QUERY, As.PARAM, family, seen, out);
        }
        body(s, HttpBytes.bodyOffset(raw), family, seen, out);
        String method = s.substring(0, s.indexOf(' ')).toUpperCase(Locale.ROOT);
        return new IdSwap(raw, out, family, !Set.of("POST", "PUT", "PATCH").contains(method) || ActionEngine.says(before, ACTS));
    }

    /** Only a path with its query: "/orders/78?item_id=3". */
    public static IdSwap ofPath(String target, UnaryOperator<String> template) {
        return read(("GET " + Text.nz(target) + " HTTP/1.1\r\n\r\n").getBytes(StandardCharsets.UTF_8), template);
    }

    private static void body(String s, int at, String family, Map<String, Integer> seen, List<Place> out) {
        int i = at;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        if (i >= s.length()) {
            return;
        }
        String body = s.substring(at);
        if (s.startsWith("--", i)) {
            find(PART, body, at, In.BODY, As.TEXT, family, seen, out);
        } else if (s.charAt(i) == '<') {
            find(XML, body, at, In.BODY, As.XML, family, seen, out);
        } else if (s.charAt(i) == '{' || s.charAt(i) == '[') {
            find(JSON, body, at, In.BODY, As.STRING, family, seen, out);
        } else if (body.indexOf('=') > 0 && body.indexOf('=') <= 200) {
            find(PARAM, body, at, In.BODY, As.PARAM, family, seen, out);
        }
    }

    private static void find(Pattern p, String s, int shift, In in, As as, String family, Map<String, Integer> seen, List<Place> out) {
        Matcher m = p.matcher(s);
        while (m.find()) {
            int g = p == PART ? 3 : p == JSON && m.group(2) == null ? 3 : 2;
            if (p == PART && m.group(2).toLowerCase(Locale.ROOT).contains("filename")) {
                continue;
            }
            String name = m.group(1), stem = stem(name);
            if (stem == null) {
                continue;
            }
            boolean own = ANY.contains(stem) || sameNoun(stem, noun(family));
            out.add(new Place(in, name, seen.merge(in + name, 1, Integer::sum) - 1, m.group(g), own ? family : "", own ? noun(family) : stem,
                    true, shift + m.start(g), shift + m.end(g), g == 3 && p == JSON ? As.NUMBER : as));
        }
    }

    // ------------------------------------------------------------------ which of them
    public List<Place> places() {
        return places;
    }

    /** The collection the whole request is about. */
    public String family() {
        return family;
    }

    /**
     * The ID the API acts on: the last one of the path ("/shops/3/products/41": 41, not the shop); without one the field of the query or the body
     * that belongs to the path's collection. Another object's ID counts when it is the only thing the API can act on ("/approve" with
     * {"requestId":9}), not when something new is made of it (POST /orders with {"productId":5}). null = there is none.
     */
    public Place current() {
        Place last = null, own = null, first = null;
        for (Place p : places) {
            if (p.in() == In.PATH) {
                last = p.code() ? p : last;
            } else if (!isCode(p.name()) || p.family().equals(family) && !stem(p.name()).isEmpty()) {
                own = own == null && p.family().equals(family) ? p : own;
                first = first == null ? p : first;
            }
        }
        return last != null ? last : own != null ? own : others ? first : null;
    }

    /** The place of this value: the one {@link #current} means when it has it, else the last of the path, else the first; null = it is nowhere. */
    public Place at(String value) {
        Place now = current();
        if (now != null && now.value().equals(value)) {
            return now;
        }
        Place path = null, other = null;
        for (Place p : places) {
            if (p.value().equals(value)) {
                path = p.in() == In.PATH ? p : path;
                other = other == null ? p : other;
            }
        }
        return path != null ? path : other;
    }

    /**
     * The places that hold the ID of {@code main} once more and have to change along with it. A long ID or a UUID is the same one wherever it
     * stands. A short number can be there by chance ({"id":5,"userId":5}): only where the name says it is this kind of object.
     */
    public List<Place> with(Place main) {
        boolean chance = main.value().length() <= 4 && main.value().chars().allMatch(c -> c >= '0' && c <= '9');
        List<Place> out = new ArrayList<>();
        for (Place p : places) {
            if (p.equals(main) || p.value().equals(main.value()) && (!chance || p.in() != In.PATH && main.noun().equals(p.noun()))) {
                out.add(p);
            }
        }
        return out;
    }

    /** The same places in this request (another role's own version of it, with its own ID): {@code main}, then those of {@code keys} that hold the same ID. */
    public List<Place> like(Place main, Collection<String> keys) {
        Place mine = places.stream().filter(p -> p.key().equals(main.key())).findFirst().orElse(null);
        if (mine == null) {
            return List.of();
        }
        return places.stream().filter(p -> p.equals(mine) || keys.contains(p.key()) && p.value().equals(mine.value())).toList();
    }

    // ------------------------------------------------------------------ writing
    /** The request with {@code id} at these places; the length of the body in the header is put right. No place: the very same bytes. */
    public byte[] put(Collection<Place> where, String id) {
        if (where.isEmpty() || id == null || id.isEmpty()) {
            return raw;
        }
        List<Place> l = new ArrayList<>(where);
        l.sort(Comparator.comparingInt(Place::from));
        ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length + 64);
        int at = 0, body = HttpBytes.bodyOffset(raw);
        boolean length = false;
        for (Place p : l) {
            byte[] v = written(p, id);
            out.write(raw, at, p.from() - at);
            out.writeBytes(v);
            at = p.to();
            length |= p.from() >= body && v.length != p.to() - p.from();
        }
        out.write(raw, at, raw.length - at);
        return length ? RawHttp.length(out.toByteArray()) : out.toByteArray();
    }

    /** Read by {@link #ofPath}: the path with {@code id} at the places of a request that are also here. */
    public String to(Place main, Collection<String> keys, String id) {
        List<Place> l = places.stream().filter(p -> p.value().equals(main.value()) && (p.key().equals(main.key()) || keys.contains(p.key()))).toList();
        return new IdSwap(put(l, id), List.of(), family, false).target();
    }

    /** The target of the request line, "/orders/78?x=1". */
    public String target() {
        String text = new String(raw, StandardCharsets.ISO_8859_1);
        int a = text.indexOf(' ') + 1, b = text.indexOf(" HTTP/", a);
        return a <= 0 ? "" : new String(raw, a, (b < 0 ? raw.length : b) - a, StandardCharsets.UTF_8);
    }

    private static byte[] written(Place p, String id) {
        return switch (p.how()) {
            case SEGMENT -> escape(id, "-._~!$&'()*+,;=:@");
            case PARAM -> escape(id, "-._~!$'()*,;:@");
            case STRING -> inJson(id).getBytes(StandardCharsets.UTF_8);
            case NUMBER -> (id.matches("0|[1-9]\\d*") ? id : "\"" + inJson(id) + "\"").getBytes(StandardCharsets.UTF_8);
            case TEXT -> id.replaceAll("[\\r\\n]", "").getBytes(StandardCharsets.UTF_8);
            case XML -> id.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").getBytes(StandardCharsets.UTF_8);
        };
    }

    private static String inJson(String id) {
        String s = Json.write(id);
        return s.substring(1, s.length() - 1);
    }

    /** Percent signs that already stand for something stay. */
    private static byte[] escape(String id, String fine) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = id.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < b.length; i++) {
            int c = b[i] & 0xFF;
            boolean done = c == '%' && i + 2 < b.length && Character.digit(b[i + 1], 16) >= 0 && Character.digit(b[i + 2], 16) >= 0;
            if (done || c < 128 && (Character.isLetterOrDigit(c) || fine.indexOf(c) >= 0)) {
                out.write(c);
            } else {
                out.writeBytes(String.format("%%%02X", c).getBytes(StandardCharsets.US_ASCII));
            }
        }
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ names
    /** What the name of an ID field says about its object: "order_id", "orderId", "OrderUUID" -> "order"; "id" -> ""; null = no ID field. */
    public static String stem(String name) {
        String s = plain(name);
        if (NOT_IDS.contains(s)) {
            return null;
        }
        if (s.equals("uid")) {
            return "user";
        }
        for (String end : new String[] {"uuid", "guid", "id", "code"}) {
            if (s.endsWith(end)) {
                return s.substring(0, s.length() - end.length());
            }
        }
        return null;
    }

    private static boolean isCode(String name) {
        return plain(name).endsWith("code");
    }

    private static String plain(String s) {
        String t = s;
        int inner = t.lastIndexOf('[');
        if (inner >= 0 && t.endsWith("]") && inner + 1 < t.length() - 1) {
            t = t.substring(inner + 1, t.length() - 1);                  // filter[order_id]
        }
        t = t.substring(t.lastIndexOf('.') + 1);
        return t.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }

    /** What one object of a collection is called: "/api/order-items" -> "orderitem", "/categories" -> "category". */
    public static String noun(String family) {
        List<String> l = pieces(family);
        for (int i = l.size() - 1; i >= 0; i--) {
            if (!l.get(i).startsWith("{")) {
                return one(plain(l.get(i)));
            }
        }
        return "";
    }

    static String one(String many) {
        if (many.endsWith("ies") && many.length() > 4) {
            return many.substring(0, many.length() - 3) + "y";
        }
        for (String end : new String[] {"sses", "xes", "ches", "shes"}) {
            if (many.endsWith(end)) {
                return many.substring(0, many.length() - 2);
            }
        }
        return many.endsWith("s") && !many.endsWith("ss") && !many.endsWith("us") && many.length() > 2 ? many.substring(0, many.length() - 1) : many;
    }

    /** "orderitem" and "item", "purchaseorder" and "order" mean the same object. */
    static boolean sameNoun(String a, String b) {
        String x = one(a), y = one(b);
        return !x.isEmpty() && !y.isEmpty() && (x.equals(y) || Math.min(x.length(), y.length()) >= 3 && (x.endsWith(y) || y.endsWith(x)));
    }

    private static List<String> pieces(String path) {
        List<String> out = new ArrayList<>();
        for (String p : Text.nz(path).split("/")) {
            if (!p.isEmpty()) {
                out.add(p);
            }
        }
        return out;
    }
}
