package themythofcrawl.core;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V_16.14: which calls are the same API (docs/NHAN_DIEN_API_PLAN.md). The one place that decides it; pure, no state.
 * Rule of thumb: a wrong merge hides an API nobody will test, a wrong split only costs one question. So a segment
 * becomes {id} by itself only when its value cannot be a route name; everything else is a question with its evidence.
 */
public final class ApiMatch {
    // ------------------------------------------------------------------ input and output
    /**
     * One observed call: only what the decision needs, so that a call can be kept without its messages. {@code op}: see
     * {@link #operation}; {@code echoes}: pieces of its own path that its reply repeats as data; {@code fields}: see {@link #fields}
     * (only needed to find an address that hides several functions).
     */
    public record Call(String method, String host, String path, String op, Shape shape, Set<String> echoes, Map<String, String> fields) {
        /** Reply not known: a line of the tracking server or of the Excel list, or a request on its way to the site. */
        public static Call line(String method, String host, String path) {
            return new Call(method, host, path, operation(method, path, null, Map.of()), Shape.NONE, Set.of(), Map.of());
        }

        /** status 0 / body null = no reply. {@code headers}: only the few that name an operation. */
        public static Call of(String method, String host, String path, int status, String type, String body, String reqBody, Map<String, String> headers) {
            return of(method, host, path, reply(status, type, body), reqBody, headers);
        }

        public static Call of(String method, String host, String path, Reply reply, String reqBody, Map<String, String> headers) {
            Shape sh = reply.shape;
            Set<String> echo = new TreeSet<>(), said = reply.said;
            if (!sh.kind.isEmpty()) {
                segments(path).stream().filter(v -> said.contains(v) || said.contains(stem(v, tail(v))) || reply.ids.contains(stem(v, tail(v)))).forEach(echo::add);
            }
            return new Call(method, host, path, operation(method, path, reqBody, headers), sh, echo, ApiMatch.fields(path, reqBody));
        }
    }

    /**
     * One answer of the user: below {@code prefix} the next segment is a variable. {@code pieces}: the fixed text around the
     * marked part(s) of the segment, ["",""] = the whole segment. {@code yes}: values approved; {@code keep}: values that stay
     * their own API; {@code next}: what may follow a value never seen before ("$" = nothing, "*" = anything);
     * {@code all}: the user wants every new value taken in, also without proof. {@code listed}: said by the Excel list: a new
     * value needs no proof, but one that sounds like a function or answers in another way stays an API of its own.
     * {@code only}: a Regex the whole segment has to fit ({num} is digits only), "" = any value; another value is no business of
     * this rule. {@code rank}: of two rules of the list at one place the lower one is asked first.
     */
    public record Rule(String host, String prefix, String name, List<String> pieces, Set<String> yes, Set<String> keep, Set<String> next, boolean all,
                       boolean listed, String only, int rank) {
        public Rule(String host, String prefix, String name, List<String> pieces, Set<String> yes, Set<String> keep, Set<String> next, boolean all) {
            this(host, prefix, name, pieces, yes, keep, next, all, false, "", 0);
        }

        public static Rule whole(String host, String prefix, String name, Set<String> yes, Set<String> keep, Set<String> next) {
            return new Rule(host, prefix, name, List.of("", ""), yes, keep, next, false);
        }

        public Rule everything() {
            return new Rule(host, prefix, name, pieces, yes, keep, Set.of("*"), true);
        }

        public String seg() {
            return String.join("{" + name + "}", pieces);
        }

        /** The marked part of a value: "a" of "don-a.json" under don-{so}.json. */
        String inner(String v) {
            String a = pieces.get(0), z = pieces.get(pieces.size() - 1);
            return v.length() >= a.length() + z.length() ? v.substring(a.length(), v.length() - z.length()) : v;
        }

        boolean follows(String after) {
            return next.contains("*") || next.contains(after);
        }

        boolean fits(String v) {
            StringBuilder rx = new StringBuilder();
            for (int i = 0; i < pieces.size(); i++) {
                rx.append(i == 0 ? "" : "(.+?)").append(Pattern.quote(pieces.get(i)));
            }
            return Pattern.compile(rx.toString(), Pattern.DOTALL).matcher(v).matches() && (only.isEmpty() || Pattern.compile(only, Pattern.CASE_INSENSITIVE).matcher(v).matches());
        }
    }

    /** One API: every call it holds, the values seen in each variable, and whether the replies prove the merge. */
    public static final class Api {
        public String method, host, template, op;
        public final List<Integer> calls = new ArrayList<>();
        public final Map<Integer, Set<String>> values = new TreeMap<>();
        public boolean unproven;

        public String key() {
            return method + " " + host + " " + template + (op.isEmpty() ? "" : " [" + op + "]");
        }
    }

    /**
     * A question: "are these values of one variable?". var = the variable already standing there ("" = none yet);
     * apart = values proposed to stay their own API, with the reason; others = what else stands at that place. The user sees
     * all of them: a value that is not ticked stays its own API. likely = the evidence is good enough to propose ticks; else the
     * user ticks by hand.
     */
    public record Ask(String host, String prefix, String var, List<String> pieces, Set<String> values, Map<String, String> apart, Set<String> others, int score, List<String> why, Set<String> next,
                      boolean likely) {
        /** Tells two questions apart: their place and their first value. */
        String order() {
            return host + " " + prefix + " " + pieces + (values.isEmpty() ? "" : " " + values.iterator().next());
        }

        public Rule rule(String name) {
            Set<String> keep = new TreeSet<>(others);
            keep.addAll(apart.keySet());
            return new Rule(host, prefix, var.isEmpty() ? name : var, pieces, values, keep, next, false);
        }
    }

    /** The other direction: one address whose replies fall into groups decided by one parameter (?type=, {"cmd":..}). */
    public record Split(String host, String template, String param, Set<String> values) {
    }

    public static final class Result {
        public final Map<String, Api> apis = new TreeMap<>();
        public final List<Ask> asks = new ArrayList<>();
        /** Questions that wait for the answer of one above them in the same path (it may make them the same question). */
        public final List<Ask> later = new ArrayList<>();
        public final Map<Integer, String> keyOf = new HashMap<>();
        public final List<Split> splits = new ArrayList<>();
        /** Values a rule took in although nobody approved them one by one: shown, never silent. true = its reply agrees. */
        public final Map<String, Map<String, Boolean>> absorbed = new TreeMap<>();
        /** The same by mark: values a reply proves to belong to it. */
        public final Map<Rule, Set<String>> proven = new HashMap<>();
        /** Values the user approved whose replies contradict the others: shown before and after saving. */
        public final Map<String, Set<String>> conflicts = new TreeMap<>();
    }

    // ------------------------------------------------------------------ 1. what a value looks like
    public enum Kind { EMPTY, VERSION, NUMBER, RANDOM, EMAIL, DATE, LIST, COORD, CODE, MAYBE_RANDOM, LOCALE, JUNK, TEXT, WORD }

    private static final Pattern NUMBER = Pattern.compile("[+-]?\\d+"), // 2.0, 3.1, 1.10 without a "v" as well: /1.0/users and /2.0/users taken for one coordinate would be two APIs in one line
            VERSION = Pattern.compile("[vV]\\d{1,3}([._]\\d+)*([-_]?(alpha|beta|rc)\\d*)?|\\d{1,2}\\.\\d{1,2}"),
            UUID = Pattern.compile("\\{?[0-9a-fA-F]{8}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{12}\\}?"),
            HEX = Pattern.compile("(0x)?(?=.*\\d)[0-9a-fA-F]{16,}"), ULID = Pattern.compile("[0-7](?=.*\\d)[0-9A-HJKMNP-TV-Z]{25}"), JWT = Pattern.compile("eyJ[\\w-]{5,}\\.[\\w-]+\\.[\\w-]*"),
            EMAIL = Pattern.compile("[^@\\s/]+@[^@\\s/]+\\.[^@\\s/]+"),
            DATE = Pattern.compile("(19|20)\\d\\d([-_.]?)(0[1-9]|1[0-2])(\\2(0[1-9]|[12]\\d|3[01]))?([T ]\\d\\d[:.-]?\\d\\d.*)?|(0[1-9]|[12]\\d|3[01])[-.](0[1-9]|1[0-2])[-.](19|20)\\d\\d"),
            LIST = Pattern.compile("\\d+([,;|+]\\d+)+"), COORD = Pattern.compile("-?\\d+\\.\\d+(,-?\\d+\\.\\d+)*"),
            LOCALE = Pattern.compile("(vi|en|ja|ko|zh|fr|de|es|th|id|ru|pt|it)([-_][A-Za-z]{2,4})?"),
            JUNK = Pattern.compile("(?i)undefined|null|nan|none|\\[object object\\]|\\{\\w*\\}|:id|\\$\\{.*\\}|<\\w+>"),
            CHUNK = Pattern.compile("[A-Z]?[a-z]+|[A-Z]+|\\d+");

    /**
     * V_16.15: {@link #kind} and {@link #mask} look only at the value and are asked about the same few thousand values over
     * and over (every capture, every row of a big site): remembered, up to a limit.
     */
    private static final int REMEMBERED = 60_000, REMEMBERED_LENGTH = 120;
    private static final Map<String, Kind> KINDS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, java.util.Optional<String>> MASKS = new java.util.concurrent.ConcurrentHashMap<>();

    private static <T> T remembered(Map<String, T> of, String v, java.util.function.Function<String, T> work) {
        if (v.length() > REMEMBERED_LENGTH) {
            return work.apply(v);
        }
        T known = of.get(v);
        if (known == null) {
            known = work.apply(v);
            if (of.size() >= REMEMBERED) {
                of.clear();
            }
            of.put(v, known);
        }
        return known;
    }

    public static Kind kind(String v) {
        return remembered(KINDS, v, ApiMatch::kindOf);
    }

    private static Kind kindOf(String v) {
        if (v.isEmpty()) {
            return Kind.EMPTY;
        }
        if (JUNK.matcher(v).matches()) {
            return Kind.JUNK;
        }
        if (VERSION.matcher(v).matches()) {
            return Kind.VERSION;
        }
        if (DATE.matcher(v).matches() && !(NUMBER.matcher(v).matches() && v.length() == 6)) {
            return Kind.DATE;
        }
        if (NUMBER.matcher(v).matches()) {
            return Kind.NUMBER;
        }
        if (UUID.matcher(v).matches() || HEX.matcher(v).matches() || ULID.matcher(v).matches() || JWT.matcher(v).matches() || random(v, 16)) {
            return Kind.RANDOM;
        }
        if (EMAIL.matcher(v).matches()) {
            return Kind.EMAIL;
        }
        if (LIST.matcher(v).matches()) {
            return Kind.LIST;
        }
        if (COORD.matcher(v).matches()) {
            return Kind.COORD;
        }
        if (random(v, 8)) {
            return Kind.MAYBE_RANDOM;
        }
        if (LOCALE.matcher(v).matches()) {
            return Kind.LOCALE;
        }
        if (v.chars().anyMatch(c -> c > 126 || c == ' ' || c == '@' || c == '~' || c == '/')) {
            return Kind.TEXT;
        }
        return v.chars().anyMatch(Character::isDigit) && v.chars().filter(Character::isDigit).count() >= 2 ? Kind.CODE : Kind.WORD;
    }

    /** Letters and digits shuffled like a key, not like a name: many short runs. "getOrderHistoryV2" has long ones. */
    static boolean random(String v, int min) {
        if (v.length() < min || !v.matches("[A-Za-z0-9_+=.-]+")) {
            return false;
        }
        int letters = 0, runs = 0, digitRuns = 0;
        Matcher m = CHUNK.matcher(v);
        while (m.find()) {
            if (Character.isDigit(m.group().charAt(0))) {
                digitRuns++;
            } else {
                runs++;
                letters += m.group().length();
            }
        }
        return digitRuns >= 2 && runs >= 3 && letters < 2.6 * runs;
    }

    static boolean sure(Kind k) {
        return switch (k) {
            case NUMBER, RANDOM, EMAIL, DATE, LIST, COORD -> true;
            default -> false;
        };
    }

    private static final Pattern ODATA = Pattern.compile("([A-Za-z_][\\w.]*)\\((.+)\\)"), VERB = Pattern.compile("(.+)(:[a-zA-Z]\\w*)"),
            NAMED = Pattern.compile("([A-Za-z_]\\w*[:=])(.+)"),
            EXT = Pattern.compile("(.+?)((?:\\.(?:schema|tar|min|ks|rw))?\\.(?:json|jsonld|geojson|ndjson|xml|rdf|ttl|atom|rss|ya?ml|html?|md|pdf|csv|tsv|xlsx?|docx?|pptx?|txt|diff|patch|zip|rar|gz"
                    + "|png|jpe?g|gif|svg|webp|do|action|aspx?|php|jsp|ics|kml|gpx|mp[34]|wav|ogg))");

    /** series-507f1f77..., cus_9s6XKzkNRiz8i3: the word in front says what the key is of. */
    private static final Pattern SORT = Pattern.compile("([a-z]{2,}[-_])([A-Za-z0-9-]+)");
    private static final Pattern FILE = Pattern.compile("(.+)\\.(?:pdf|csv|xlsx?|docx?|pptx?|txt|zip|rar|png|jpe?g|gif|svg|webp|ics|mp[34])");

    /** The segment with its certain ID replaced ("1042" -> "{id}", "1042.pdf", "Orders(1042)", "1042:cancel"), or null. */
    static String mask(String v) {
        return remembered(MASKS, v, x -> java.util.Optional.ofNullable(maskOf(x))).orElse(null);
    }

    private static String maskOf(String v) {
        Matcher m = EXT.matcher(v);
        if (m.matches() && sure(kind(m.group(1)))) {        // first: 507f1f77bcf86cd799439011.rdf looks like one long key
            return mask(m.group(1)) + m.group(2);
        }
        Kind k = kind(v);
        if (sure(k)) {
            m = k == Kind.RANDOM ? SORT.matcher(v) : null;
            return m != null && m.matches() && kind(m.group(2)) == Kind.RANDOM ? m.group(1) + "{key}" : "{" + label(k) + "}";
        }
        m = ODATA.matcher(v);
        if (m.matches()) {
            return m.group(1) + "({id})";
        }
        m = VERB.matcher(v);
        if (m.matches() && sure(kind(m.group(1)))) {
            return "{" + label(kind(m.group(1))) + "}" + m.group(2);
        }
        m = NAMED.matcher(v);
        if (m.matches() && sure(kind(m.group(2)))) {
            return m.group(1) + "{" + label(kind(m.group(2))) + "}";
        }
        return null;
    }

    /** What stands behind the value: ":cancel" of "binh:cancel", ".json" of "binh.json", or "". */
    static String tail(String v) {
        for (Pattern p : new Pattern[] {VERB, EXT}) {
            Matcher m = p.matcher(v);
            if (m.matches()) {
                return m.group(2);
            }
        }
        return "";
    }

    /**
     * The endings that say WHAT is done and never belong to a value here: every ":cancel" (but not "team:red" when a reply shows
     * it as data), and ".json" next to a value without it or to the same value with ".xml".
     */
    private Set<String> endings(Collection<String> values) {
        Map<String, Set<String>> stems = new TreeMap<>(), tails = new HashMap<>();
        boolean plain = false;
        for (String v : values) {
            String t = tail(v), stem = v.substring(0, v.length() - t.length());
            tails.computeIfAbsent(stem, k -> new HashSet<>()).add(t);
            if (t.isEmpty()) {
                plain |= routeWord(v) == 0;
            } else if (t.charAt(0) == '.' || !data.contains(v)) {
                stems.computeIfAbsent(t, k -> new TreeSet<>()).add(stem);
            }
        }
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, Set<String>> e : stems.entrySet()) {
            if (e.getKey().charAt(0) == ':' || plain || e.getValue().stream().anyMatch(x -> tails.get(x).size() > 1)) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    /** Different sorts of ID at one place may be different functions (/orders/1001, /orders/2026-12-01): kept apart until proven. */
    private static String label(Kind k) {
        return switch (k) {
            case NUMBER -> "id";
            case RANDOM -> "key";
            default -> k.name().toLowerCase(Locale.ROOT);
        };
    }

    // ------------------------------------------------------------------ 2. route words
    private static final Set<String> VERBS = words("get list search find filter query lookup export import create add new insert update edit modify "
            + "delete remove destroy clear reset save submit send resend approve reject cancel confirm verify validate check test ping login logout "
            + "signin signout signup register refresh discover flag unflag upvote downvote ban unban mute unmute purge repair diagnose undelete upload download print preview sync copy clone move merge split assign unassign lock unlock "
            + "enable disable activate deactivate start stop pause resume retry run execute process calculate count sum init load fetch view show open close publish "
            + "restore archive follow unfollow like unlike subscribe unsubscribe read mark pay refund checkout apply generate convert track "
            + "xem tim timkiem loc xuat nhap tao them sua xoa luu gui duyet tuchoi huy xacnhan kiemtra dangnhap dangxuat dangky tai in dongbo capnhat phanquyen saochep khoa mokhoa thanhtoan hoantien");
    private static final Set<String> ROUTES = words("upcoming overdue expired unread unassigned me self mine my all current latest newest oldest recent nearby random today yesterday daily weekly monthly yearly active inactive pending history stats statistics summary total totals detail details info "
            + "dashboard overview report reports config settings setting options metadata schema status state health version profile avatar password permissions roles "
            + "menu tree nodes children parent items batch bulk multi default draft drafts trash archived popular top trending featured related suggest suggestions autocomplete "
            + "thongke baocao danhsach chitiet lichsu tongquan tonghop cauhinh cuatoi tatca moinhat hientai phobien goiy dropdown combobox select template templates sample form graphql callback webhook token "
            + "sha1 sha256 sha512 md5 oauth1 oauth2 ipv4 ipv6 utf8 http2 aes128 aes256 rsa2048 mp3 mp4 h264 h265 base64 i18n l10n k8s s3 ec2 web2 web3 b2b b2c c2c x509 3ds 3ds2 2fa");
    /** After these a number or a hash is often the function itself (/step/1, /func/1045, /persisted/<hash>). */
    private static final Set<String> RISKY = words("api rest step steps stage phase wizard buoc screen manhinh tab form func function fn cmd command action op operation opcode rpc call "
            + "exec execute invoke svc service gateway gw method proc procedure msg message event trans transaction tran code graphql gql persisted query queries handler dispatch xuly nghiepvu chucnang");

    private static Set<String> words(String s) {
        return Set.of(s.split(" "));
    }

    private static final Pattern HUMP = Pattern.compile("([a-z])([A-Z])"), BETWEEN = Pattern.compile("[-_. ]+"), NOT_DIGIT = Pattern.compile("\\D"), DIGITS = Pattern.compile("\\d+"),
            HTTP = Pattern.compile("(?i)https?://.*"), SESSION = Pattern.compile("(?i)jsessionid|phpsessid|sid"), NAMED_PART = Pattern.compile("/\\{[^/{}]*\\}(?=/|$)");
    private static final Set<String> GATES = Set.of("api", "apis", "rest", "gateway", "svc", "service");

    /** The digits of a value, nothing else. */
    private static int digits(String v) {
        return NOT_DIGIT.matcher(v).replaceAll("").length();
    }

    static String plain(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 128) {
                return folded(s);
            }
            if (c >= 'A' && c <= 'Z') {
                sb.append((char) (c + 32));
            } else if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String folded(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** 2 = the name of a function for sure enough (export, me, danh-sach), 1 = starts like one (export-excel, getList), 0 = no. */
    public static int routeWord(String v) {
        if (v.indexOf('@') > 0 && EMAIL.matcher(v).matches()) {
            return 0;
        }
        String p = plain(v);
        if (VERBS.contains(p) || ROUTES.contains(p)) {
            return 2;
        }
        List<String> parts = new ArrayList<>();
        for (String w : BETWEEN.split(HUMP.matcher(v).replaceAll("$1-$2"))) {
            if (!w.isEmpty()) {
                parts.add(plain(w));
            }
        }
        if (parts.size() < 2 || parts.size() > 4) {
            return 0;
        }
        boolean verb = VERBS.contains(parts.get(0)) || ROUTES.contains(parts.get(0)) || VERBS.contains(parts.get(0) + parts.get(1)) || ROUTES.contains(parts.get(0) + parts.get(1))
                || VERBS.contains(parts.get(parts.size() - 1)) || ROUTES.contains(parts.get(parts.size() - 1));
        return verb ? 1 : 0;
    }

    // ------------------------------------------------------------------ 3. what a reply looks like
    /** keys = the names in a JSON reply down to 3 levels, without the envelope (code, message, data...). */
    public record Shape(String kind, Set<String> keys) implements Comparable<Shape> {
        public static final Shape NONE = new Shape("", Set.of());

        @Override
        public int compareTo(Shape o) {     // a fixed order, so that the order of capture never matters
            int c = kind.compareTo(o.kind);
            return c != 0 ? c : new TreeSet<>(keys).toString().compareTo(new TreeSet<>(o.keys).toString());
        }
    }

    private static final Set<String> ENVELOPE = Set.of("code", "status", "statuscode", "message", "msg", "success", "ok", "error", "errors", "timestamp", "time", "traceid",
            "requestid", "path", "errorcode", "errormessage", "resultcode", "resultdesc", "responsecode", "total", "page", "size", "limit", "offset", "totalpages", "totalelements"),
            CARRIER = Set.of("data", "result", "results", "payload", "response", "content", "items", "records", "list", "rows", "body", "value");

    static Shape shape(int status, String type, String body) {
        return reply(status, type, body).shape;
    }

    /**
     * What one reply says: its look, the values it holds as data ({@link #dataOf}), and the numbers it calls an ID ("orderId":1001):
     * those say something about its own request only, a number is in too many replies.
     */
    public record Reply(Shape shape, Set<String> said, Set<String> ids) {
        public static final Reply NONE = new Reply(Shape.NONE, Set.of(), Set.of());
    }

    /** An error, an empty reply or no reply says nothing. */
    public static Reply reply(int status, String type, String body) {
        if (status < 200 || status > 299 || body == null || body.isBlank()) {
            return Reply.NONE;
        }
        String t = type == null ? "" : type.toLowerCase(Locale.ROOT), b = body.trim();
        if (b.startsWith("{") || b.startsWith("[")) {
            try {
                Object o = Json.parse(b);
                TreeSet<String> keys = new TreeSet<>();
                keys("", o, 0, true, keys);
                while (keys.size() > NAMES) {
                    keys.pollLast();
                }
                Set<String> said = new HashSet<>(), ids = new HashSet<>();
                scalars("", o, 0, said, ids);
                return new Reply(new Shape("json", keys), said, ids);
            } catch (RuntimeException e) {
                return new Reply(new Shape("text", Set.of()), Set.of(), Set.of());
            }
        }
        for (String k : List.of("csv", "pdf", "html", "xml", "image", "excel", "spreadsheet", "zip", "octet")) {
            if (t.contains(k)) {
                return new Reply(new Shape(k, Set.of()), Set.of(), Set.of());
            }
        }
        return Reply.NONE;
    }

    private static final int NAMES = 200;

    private static void keys(String at, Object o, int depth, boolean top, Set<String> out) {
        if (o instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = String.valueOf(e.getKey()), low = k.toLowerCase(Locale.ROOT);
                if (top && ENVELOPE.contains(low)) {
                    continue;
                }
                if (top && CARRIER.contains(low)) {
                    if (e.getValue() instanceof Map || e.getValue() instanceof List) {
                        keys(at, e.getValue(), depth, true, out);
                    }
                    continue;
                }
                String n = at + (sure(kind(k)) ? "{}" : k);
                out.add(n);
                if (depth < 2) {
                    keys(n + ".", e.getValue(), depth + 1, false, out);
                }
            }
        } else if (o instanceof List<?> l) {
            for (Object x : l.subList(0, Math.min(5, l.size()))) {
                if (x instanceof Map) {
                    keys(at + "[].", x, depth, false, out);
                }
            }
        }
    }

    /** 1 = same sort of reply, -1 = clearly another sort, 0 = cannot tell. */
    static int compare(Shape a, Shape b) {
        if (a.kind.isEmpty() || b.kind.isEmpty()) {
            return 0;
        }
        if (!a.kind.equals(b.kind)) {
            return -1;
        }
        if (a.keys.isEmpty() || b.keys.isEmpty()) {
            return 0;
        }
        int both = 0;
        for (String k : a.keys) {
            both += b.keys.contains(k) ? 1 : 0;
        }
        int min = Math.min(a.keys.size(), b.keys.size()), max = Math.max(a.keys.size(), b.keys.size());
        if (both >= 3 && both * 10 >= min * 8 && both * 10 >= max * 4) {
            return 1;
        }
        return both * 3 < min ? -1 : 0;
    }

    private static final Pattern NAMES_FUNCTIONS = Pattern.compile("(?i).*(menu|permission|privilege|authorit|role|scope|route|url|uri|path|link|href|action|func|feature|module|screen|command|quyen|chucnang).*|.*(type|kind|verb|event|mode|method|status|state)s?");

    /** Values said as data in a JSON reply: names, slugs, codes. Menus and permission lists hold function names: left out. */
    public static Set<String> dataOf(int status, String body) {
        return reply(status, null, body).said;
    }

    private static final Pattern NAMES_ID = Pattern.compile("(?i:id|no|number|key)|.*(Id|ID|_id|-id|No|_no|Number|_number|Key|_key|Code|_code)|(ma|so|MA|SO)([A-Z_].*)?");

    private static void scalars(String key, Object o, int depth, Set<String> out, Set<String> ids) {
        if (NAMES_FUNCTIONS.matcher(key).matches() || depth > 6) {
            return;
        }
        if (o instanceof Map<?, ?> m) {
            m.forEach((k, v) -> scalars(String.valueOf(k), v, depth + 1, out, ids));
        } else if (o instanceof List<?> l) {
            l.forEach(x -> scalars(key, x, depth + 1, out, ids));
        } else if (o instanceof String s && !s.isBlank() && s.length() <= 80) {
            out.add(s);
        } else if (o instanceof Number n && n.doubleValue() == n.longValue() && ids.size() < 2_000 && NAMES_ID.matcher(key).matches()) {
            ids.add(String.valueOf(n.longValue()));
        }
    }

    /** /users/minh answers {"username":"minh"}: a value repeats itself in its own reply, a function name does not. */
    private static boolean echo(List<Item> l, String v) {
        return l.stream().anyMatch(it -> it.call.echoes.contains(v));
    }

    // ------------------------------------------------------------------ 4. one address, several operations
    private static final Set<String> SWITCH = words("action act cmd command op operation method do func function fn task handler route transcode funccode functioncode");
    private static final Pattern GQL = Pattern.compile("(?s)\\s*(?:#[^\\n]*\\n\\s*)*(?:fragment\\b.*?\\}\\s*)*(query|mutation|subscription)?\\s*(\\w+)?[^{]*\\{\\s*(?:\\w+\\s*:\\s*)?(\\w+).*");

    /** GraphQL operation, JSON-RPC method, SOAP action, ?action=..., method override: each one is an API of its own. */
    public static String operation(String method, String path, String reqBody, Map<String, String> headers) {
        Set<String> ops = new TreeSet<>();
        Map<String, String> h = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        h.putAll(headers);
        String over = h.get("X-HTTP-Method-Override");
        if (over != null && !over.isBlank() && !over.equalsIgnoreCase(method)) {
            ops.add("as " + over.trim().toUpperCase(Locale.ROOT));
        }
        String target = h.get("X-Amz-Target");
        if (target != null && !target.isBlank()) {
            ops.add("target " + target.trim());
        }
        String soap = h.get("SOAPAction"), b = reqBody == null ? "" : reqBody.trim();
        if (soap != null && !soap.replace("\"", "").isBlank()) {
            ops.add("soap " + soap.replace("\"", "").trim());
        } else if (b.startsWith("<")) {
            Matcher m = Pattern.compile("(?s)<(?:\\w+:)?Body[^>]*>\\s*<(?:\\w+:)?(\\w+)").matcher(b);
            if (m.find()) {
                ops.add("soap " + m.group(1));
            }
        }
        if (b.startsWith("{") || b.startsWith("[")) {
            try {
                Object o = Json.parse(b);
                for (Object x : o instanceof List<?> l ? l : List.of(o)) {
                    if (x instanceof Map<?, ?> m) {
                        jsonOperation(m, ops);
                    }
                }
            } catch (RuntimeException ignored) {
                // a broken body names no operation
            }
        } else if (!b.startsWith("<")) {
            params(b, false, ops);
        }
        int q = path.indexOf('?');
        if (q >= 0) {
            params(path.substring(q + 1).split("#", 2)[0], true, ops);
        }
        return String.join(" + ", ops);
    }

    private static void jsonOperation(Map<?, ?> m, Set<String> ops) {
        Object method = m.get("method"), query = m.get("query"), name = m.get("operationName");
        if (method instanceof String s && (m.containsKey("jsonrpc") || m.containsKey("params"))) {
            ops.add("rpc " + s);
        } else if (query instanceof String s && s.contains("{")) {
            ops.add(gql(s, name instanceof String n ? n : ""));
        } else if (name instanceof String n && !n.isBlank()) {
            ops.add("graphql " + n);
        } else if (m.get("extensions") instanceof Map<?, ?> x && x.get("persistedQuery") instanceof Map<?, ?> p) {
            ops.add("graphql #" + p.get("sha256Hash"));
        } else {
            m.forEach((k, v) -> {
                if ((v instanceof String || v instanceof Number) && names(String.valueOf(k), number(v))) {
                    ops.add(k + "=" + number(v));
                }
            });
        }
    }

    private static String number(Object v) {
        return v instanceof Number n && n.doubleValue() == n.longValue() ? String.valueOf(n.longValue()) : String.valueOf(v);
    }

    private static String gql(String doc, String name) {
        if (!name.isBlank()) {
            return "graphql " + name;
        }
        Matcher m = GQL.matcher(doc);
        return !m.matches() ? "graphql ?" : m.group(2) != null && m.group(1) != null ? "graphql " + m.group(2) : "graphql {" + m.group(3) + "}";
    }

    /** ?action=delete, {"cmd":"getUser"}, funcCode=1045 name a function; ?task=<uuid> does not. */
    private static boolean names(String param, String value) {
        Kind k = kind(value);
        boolean id = k == Kind.RANDOM || k == Kind.EMAIL || k == Kind.DATE || k == Kind.JUNK || k == Kind.NUMBER && value.length() > 6;
        return SWITCH.contains(plain(param)) && !value.isBlank() && value.length() <= 60 && !id;
    }

    private static void params(String s, boolean query, Set<String> ops) {
        for (String p : s.split("&")) {
            int eq = p.indexOf('=');
            if (eq < 0 && query && kind(decode(p)) == Kind.WORD && p.length() <= 40) {
                ops.add("?" + decode(p));       // /bucket?acl, /bucket?lifecycle, /service?wsdl
            }
            if (eq <= 0) {
                continue;
            }
            String n = decode(p.substring(0, eq)), v = decode(p.substring(eq + 1));
            if ("_method".equals(n) && !v.isBlank()) {
                ops.add("as " + v.toUpperCase(Locale.ROOT));
            } else if ("operationName".equals(n) && !v.isBlank()) {
                ops.add("graphql " + v);
            } else if (names(n, v)) {
                ops.add(n + "=" + v);
            }
        }
    }

    // ------------------------------------------------------------------ 5. the walk
    public static String decode(String s) {
        if (s.indexOf('%') < 0) {
            return s;
        }
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s;
        }
    }

    public static String literal(String v) {
        return v.replace("%", "%25").replace("/", "%2F").replace("{", "%7B").replace("}", "%7D");
    }

    public static List<String> segments(String path) {
        String p = path;
        for (char c : new char[] {'#', '?'}) {
            int i = p.indexOf(c);
            p = i >= 0 ? p.substring(0, i) : p;
        }
        if (HTTP.matcher(p).matches()) {
            int i = p.indexOf('/', p.indexOf("://") + 3);
            p = i < 0 ? "/" : p.substring(i);
        }
        p = p.startsWith("/") ? p.substring(1) : p;
        p = p.endsWith("/") ? p.substring(0, p.length() - 1) : p;
        List<String> out = new ArrayList<>();
        if (p.isEmpty()) {
            return out;
        }
        for (String s : p.split("/", -1)) {
            String[] matrix = s.split(";", -1);
            StringBuilder sb = new StringBuilder(decode(matrix[0]));
            for (int i = 1; i < matrix.length; i++) {
                String n = matrix[i].split("=", 2)[0];
                if (!n.isEmpty() && !SESSION.matcher(n).matches()) {
                    sb.append(';').append(decode(n));
                }
            }
            out.add(sb.toString());
        }
        return out;
    }

    static final class Item {
        int no;
        Call call;
        List<String> segs;
        String[] masks;     // mask() of every segment, null = plain word
        Shape shape;
        String op;

        static Item of(Call c, int no) {
            Item it = new Item();
            it.no = no;
            it.call = c;
            it.segs = segments(c.path);
            it.masks = it.segs.stream().map(ApiMatch::mask).toArray(String[]::new);
            it.shape = c.shape;
            it.op = c.op;
            return it;
        }

        String form(int i) {
            return masks[i] != null ? masks[i] : segs.get(i);
        }

        String tail(int d) {
            StringBuilder sb = new StringBuilder(head());
            for (int i = d; i < masks.length; i++) {
                sb.append('/').append(form(i));
            }
            return sb.toString();
        }

        String head() {
            return call.method.toUpperCase(Locale.ROOT) + ' ' + op;
        }

        /** The next segment and the length only: "GET /a/*2". */
        String loose(int d) {
            return head() + '/' + form(d) + "/*" + (masks.length - d);
        }

        String next(int d) {
            return d + 1 >= masks.length ? "$" : masks[d + 1] != null ? "{}" : segs.get(d + 1);
        }
    }

    private final Map<String, List<Rule>> rules;
    private final Map<Rule, Rule> given;        // the mark as it is used here -> as it was given
    private final Set<String> through;          // places somebody's mark lies below: a mark put there can move that one
    private final Set<String> data;
    private final Result out = new Result();

    private ApiMatch(ApiMatch same) {
        rules = same.rules;
        given = same.given;
        through = same.through;
        data = same.data;
    }

    ApiMatch(Collection<Rule> rs, Set<String> data) {
        this.data = data;
        this.rules = new HashMap<>();
        this.given = new HashMap<>();
        this.through = new HashSet<>();
        List<Rule> sorted = new ArrayList<>(rs);
        sorted.sort(ORDER);
        for (Rule r : sorted) {
            Rule used = used(r);
            given.put(used, r);
            rules.computeIfAbsent(at(used.host, used.prefix), k -> new ArrayList<>()).add(used);
        }
    }

    /** Who is asked first, at one place and before the places below it. */
    private static final Comparator<Rule> ORDER = Comparator.comparingInt((Rule r) -> depth(r.prefix))
            .thenComparingInt(r -> -r.pieces.stream().mapToInt(String::length).sum()).thenComparing(Rule::listed).thenComparingInt(Rule::rank)
            .thenComparing(Rule::toString);

    /** A deeper rule may have been written before the one above it existed: it is carried below the variable. */
    private Rule used(Rule r) {
        return new Rule(r.host, rebase(r), r.name, r.pieces, r.yes, r.keep, r.next, r.all, r.listed, r.only, r.rank);
    }

    /**
     * V_16.21: marks that come on top, without reading all the others again: a big Excel list says one more thing with every call.
     * False = one of them changes where another one belongs; then this one is of no use any more, take {@link #with}.
     */
    boolean add(Collection<Rule> more) {
        List<Rule> sorted = new ArrayList<>(more);
        sorted.sort(ORDER);
        for (Rule r : sorted) {
            Rule used = used(r);
            String place = at(used.host, used.prefix);
            if (through.contains(place) || given.putIfAbsent(used, r) != null) {
                return false;
            }
            List<Rule> here = rules.computeIfAbsent(place, k -> new ArrayList<>());
            int i = here.size();
            while (i > 0 && ORDER.compare(given.get(here.get(i - 1)), r) > 0) {
                i--;
            }
            here.add(i, used);
        }
        return true;
    }

    /** What is asked at each place, in order: for the tests. */
    String marks() {
        return new TreeMap<>(rules).toString();
    }

    /** The same, with other marks from now on; what was decided at each place stays until it is worked out again. */
    ApiMatch with(Collection<Rule> rs) {
        ApiMatch m = new ApiMatch(rs, data);
        m.nodes.putAll(nodes);
        m.opened.putAll(opened);
        return m;
    }

    /** {id}, {key}, {session}: the name of a variable above does not decide whether a rule below applies. */
    static String at(String host, String prefix) {
        return host + " " + (prefix.indexOf('{') < 0 ? prefix : NAMED_PART.matcher(prefix).replaceAll("/{}"));
    }

    static int depth(String prefix) {
        return prefix.length() - prefix.replace("/", "").length();
    }

    private String rebase(Rule r) {
        String at = "";
        for (String s : r.prefix.isEmpty() ? new String[0] : r.prefix.substring(1).split("/", -1)) {
            String to = s;
            if (!s.contains("{")) {
                String v = decode(s);
                through.add(at(r.host, at));
                through.add(at("*", at));
                for (Rule up : rulesAt(r.host, at)) {
                    if (up.fits(v) && up.yes.contains(v)) {
                        to = up.seg();
                        break;
                    }
                }
            }
            at += "/" + to;
        }
        return at;
    }

    private List<Rule> rulesAt(String host, String prefix) {
        List<Rule> own = rules.getOrDefault(at(host, prefix), List.of()), any = "*".equals(host) ? List.of() : rules.getOrDefault(at("*", prefix), List.of());
        if (any.isEmpty()) {
            return own;
        }
        List<Rule> all = new ArrayList<>(own);
        all.addAll(any);
        return all;
    }

    /**
     * @param data values seen as data in replies (names, slugs, user names): a segment found there is no route name
     */
    public static Result run(List<Call> calls, Collection<Rule> rules, Set<String> data) {
        return new ApiMatch(rules, data).run(calls);
    }

    Result run(List<Call> calls) {
        ApiMatch m = this;
        Map<String, List<Item>> byHost = new TreeMap<>();
        for (int i = 0; i < calls.size(); i++) {
            Item it = Item.of(calls.get(i), i);
            byHost.computeIfAbsent(host(it.call.host), k -> new ArrayList<>()).add(it);
        }
        byHost.forEach((h, l) -> m.node(h, "", "", l, 0));
        return finish(calls);
    }

    /**
     * Only the calls below one place of the tree, again: {@code prefix} is the template in front of it. What is remembered for
     * {@link #place} is brought up to date; the result holds these calls only.
     */
    Result below(List<Call> calls, String host, String prefix) {
        ApiMatch m = new ApiMatch(this);
        List<Item> l = new ArrayList<>();
        for (int i = 0; i < calls.size(); i++) {
            l.add(Item.of(calls.get(i), i));
        }
        m.node(host(host), prefix, prefix.substring(prefix.lastIndexOf('/') + 1), l, depth(prefix));
        nodes.putAll(m.nodes);
        opened.putAll(m.opened);
        return m.finish(calls);
    }

    private Result finish(List<Call> calls) {
        ApiMatch m = this;
        m.out.apis.values().forEach(a -> m.split(a, calls));
        for (Ask q : List.copyOf(m.out.asks)) {
            if (m.out.asks.stream().anyMatch(up -> up != q && up.host.equals(q.host) && below(q.prefix, up))) {
                m.out.later.add(q);
            }
        }
        m.out.asks.removeAll(m.out.later);
        m.out.asks.sort(Comparator.comparingInt((Ask a) -> -a.score).thenComparing(Ask::order));
        return m.out;
    }

    private static boolean below(String prefix, Ask up) {
        if (!prefix.startsWith(up.prefix + "/")) {
            return false;
        }
        String s = prefix.substring(up.prefix.length() + 1);
        s = s.indexOf('/') < 0 ? s : s.substring(0, s.indexOf('/'));
        return s.contains("{") || up.values.contains(decode(s));
    }

    /** Without the port when it is the usual one: of the scheme when the host carries one ("https://a.test:443"). */
    public static String host(String h) {
        String l = h.toLowerCase(Locale.ROOT);
        l = l.startsWith("https://") ? l.replaceAll(":443$", "") : l.startsWith("http://") ? l.replaceAll(":80$", "") : l.replaceAll(":(80|443)$", "");
        return l.replaceAll("\\.$", "");
    }

    private void node(String host, String prefix, String parent, List<Item> items, int d) {
        profiles.clear();
        Map<String, List<Item>> kids = new TreeMap<>();
        for (Item it : items) {
            if (it.segs.size() == d) {
                emit(host, prefix, it);
            } else {
                kids.computeIfAbsent(it.segs.get(d), k -> new ArrayList<>()).add(it);
            }
        }
        if (kids.isEmpty()) {
            return;
        }
        Map<String, String> to = new TreeMap<>();       // value -> segment of the template
        Map<String, String> doubt = new TreeMap<>();    // value -> why it was not merged
        applyRules(host, prefix, kids, d, to, doubt);
        automatic(prefix, parent, kids, d, to, doubt);
        Map<String, String> codes = codes(prefix, parent, kids, d, to, doubt);
        joinSorts(host, prefix, kids, d, to);
        junk(kids, to);
        ask(host, prefix, parent, kids, d, to, doubt);
        remember(host, prefix, kids.keySet(), to, codes);
        Map<String, List<Item>> down = new TreeMap<>();
        kids.forEach((v, l) -> down.computeIfAbsent(to.getOrDefault(v, literal(v)), k -> new ArrayList<>()).addAll(l));
        down.forEach((seg, l) -> node(host, prefix + "/" + seg, seg, l, d + 1));
    }

    private void emit(String host, String template, Item it) {
        Api a = new Api();
        a.method = it.call.method.toUpperCase(Locale.ROOT);
        a.host = host;
        a.template = template.isEmpty() ? "/" : template;
        a.op = it.op;
        a = out.apis.merge(a.key(), a, (x, y) -> x);
        a.calls.add(it.no);
        out.keyOf.put(it.no, a.key());
        String[] t = template.isEmpty() ? new String[0] : template.substring(1).split("/", -1);
        StringBuilder at = new StringBuilder();
        for (int i = 0; i < t.length; i++) {
            if (t[i].contains("{")) {
                a.values.computeIfAbsent(i, k -> new TreeSet<>()).add(it.segs.get(i));
                a.unproven |= unproven.contains(spot(host, at.toString(), it.segs.get(i)));
            }
            at.append('/').append(t[i]);
        }
    }

    private final Set<String> unproven = new HashSet<>();

    private static String spot(String host, String prefix, String value) {
        return host + " " + prefix + "\n" + value;
    }

    // ------------------------------------------------------------------ 6. answers of the user
    private void applyRules(String host, String prefix, Map<String, List<Item>> kids, int d, Map<String, String> to, Map<String, String> doubt) {
        List<Rule> rs = rulesAt(host, prefix);
        Set<String> endings = rs.isEmpty() ? Set.of() : endings(kids.keySet());
        for (Rule r : rs) {
            r.keep.stream().filter(kids::containsKey).forEach(v -> to.put(v, literal(v)));
        }
        for (Rule r : rs) {
            Map<String, List<Item>> known = new TreeMap<>();
            kids.forEach((v, l) -> {
                if (r.yes.contains(v) && r.fits(v) && !to.containsKey(v)) {
                    known.put(v, l);
                }
            });
            if (r.listed) {
                // the numbers, codes and names from the data that agree with each other: what the rest is compared with
                Map<String, List<Item>> first = new TreeMap<>();
                kids.forEach((v, l) -> {
                    if (!to.containsKey(v) && !doubt.containsKey(v) && r.fits(v) && routeWord(r.inner(v)) == 0 && l.stream().allMatch(it -> r.follows(it.next(d)))
                            && !(endings.contains(tail(v)) && !r.pieces.get(r.pieces.size() - 1).endsWith(tail(v)))
                            && (sure(kind(r.inner(v))) || known(v, "", l))) {
                        first.put(v, l);
                    }
                });
                first.keySet().retainAll(core(first, d));
                known.putAll(first);
            }
            known.keySet().forEach(v -> to.put(v, r.seg()));
            Set<String> odd = new TreeSet<>(known.keySet());
            odd.removeAll(core(known, d));
            if (!odd.isEmpty() && !r.listed) {
                out.conflicts.put(host + " " + prefix + "/" + r.seg(), odd);
            }
            Set<String> behind = new HashSet<>();
            known.values().forEach(l -> l.stream().filter(it -> it.segs.size() > d + 1).forEach(it -> behind.add(it.tail(d + 1))));
            Open open = new Open(r, behind);
            opened.computeIfAbsent(host + " " + prefix, k -> new ArrayList<>()).add(open);
            kids.forEach((v, l) -> {
                if (to.containsKey(v) || doubt.containsKey(v) || !r.fits(v)) {
                    return;
                }
                int same = against(l, known, d);
                String no = refuse(open, v, l, d, same, endings);
                if (no == null) {
                    return;
                }
                if (!no.isEmpty() && (!r.all || same < 0 || endings.contains(tail(v)))) {
                    doubt.put(v, no);
                    return;
                }
                to.put(v, r.seg());
                if (!r.listed) {
                    out.absorbed.computeIfAbsent(host + " " + prefix + "/" + r.seg(), k -> new TreeMap<>()).put(v, same > 0);
                }
                if (same > 0 && !r.listed) {
                    out.proven.computeIfAbsent(given.get(r), k -> new TreeSet<>()).add(v);
                }
            });
        }
    }

    /** A mark at work: the kinds of the values approved, and the paths seen behind them. */
    private record Open(Rule rule, Set<Kind> kinds, Set<String> behind) {
        Open(Rule r, Set<String> behind) {
            this(r, EnumSet.noneOf(Kind.class), behind);
            r.yes.forEach(v -> kinds.add(kind(v)));
        }
    }

    /** Why a value never seen is not taken into a mark: "" = it is taken, null = the mark does not concern it. */
    private String refuse(Open o, String v, List<Item> l, int d, int same, Set<String> endings) {
        Rule r = o.rule;
        String end = tail(v);
        if (endings.contains(end) && !r.pieces.get(r.pieces.size() - 1).endsWith(end)) {
            return "có đuôi " + end + ", có thể là một chức năng khác";
        }
        Set<Kind> kinds = o.kinds;
        long inside = l.stream().filter(it -> r.follows(it.next(d))).count();
        if (inside == 0 && !(r.all && r.next.contains("*"))) {
            return null;
        }
        boolean open = kinds.isEmpty() || kinds.stream().anyMatch(k -> !sure(k));
        String in = r.inner(v);
        int word = routeWord(in);
        if (r.listed) {
            return same < 0 ? "trả về khác hẳn các giá trị khác của dòng Excel" : word == 2 || word == 1 && same == 0 ? "giống tên một chức năng" : "";
        }
        boolean path = l.stream().anyMatch(it -> it.segs.size() > d + 1 && o.behind.contains(it.tail(d + 1)));
        return inside < l.size() ? "đứng ở chỗ {" + r.name + "} nhưng còn đường dẫn khác bên dưới"
                : same < 0 ? "trả về khác hẳn các giá trị đã duyệt"
                : word == 2 || word == 1 && same == 0 ? "giống tên một chức năng"
                : !open && !sure(kind(v)) ? "khác kiểu với các giá trị đã duyệt"
                : path && kinds.contains(kind(v)) || data.contains(v) || data.contains(in) || echo(l, v) || kinds.contains(kind(v)) && (sure(kind(v)) || same > 0 && kind(v) != Kind.WORD) ? ""
                : same > 0 ? "trả về giống nhau nhưng là một chữ thường, chưa thấy trong dữ liệu nào" : "giá trị mới, chưa có gì chứng minh cùng một API";
    }

    // ------------------------------------------------------------------ a call before its reply is known
    /** What was decided at one place: known value to segment, and which forms of ID are one variable there. */
    private record Node(Map<String, String> to, Map<String, String> forms, Map<String, String> codes, Set<String> vars) {
        static final Node NONE = new Node(Map.of(), Map.of(), Map.of(), Set.of());
    }

    private final Map<String, Node> nodes = new HashMap<>();
    private final Map<String, List<Open>> opened = new HashMap<>();

    private void remember(String host, String prefix, Set<String> values, Map<String, String> to, Map<String, String> codes) {
        Map<String, String> all = new HashMap<>(), forms = new HashMap<>();
        Set<String> vars = new TreeSet<>();
        for (String v : values) {
            String seg = to.get(v), m = mask(v);
            all.put(v, seg == null ? literal(v) : seg);
            if (seg != null && variable(seg)) {
                vars.add(seg);
            }
            if (seg != null && seg.contains("{") && m != null) {
                forms.put(m, seg);
            }
        }
        nodes.put(host + " " + prefix, new Node(all, forms, codes, vars));
    }

    /**
     * Where a call stands by what was decided so far, its reply not known (a request on its way, a line of the server).
     *
     * @param template the path with its variables; a value nobody could tell stays as it is
     * @param unseen the template in front of the first value never seen before, null = every piece was seen
     * @param names  where a number or a code (0 = the first piece) is known to be the name of something: marked so by the user, or it was
     *               seen there and is an API of its own next to values or to others like it
     * @param risky  where one may be the name of something by the word in front of it (/step/1)
     */
    public record Place(String host, String template, String unseen, Set<Integer> names, Set<Integer> risky) {
    }

    Place place(Call c) {
        Item it = Item.of(c, 0);
        String h = host(c.host), at = "", parent = "", unseen = null;
        Set<Integer> names = new HashSet<>(), risky = new HashSet<>();
        for (int d = 0; d < it.segs.size(); d++) {
            Node n = nodes.getOrDefault(h + " " + at, Node.NONE);
            String v = it.segs.get(d), seg = n.to.get(v);
            if (seg == null) {
                unseen = unseen == null ? at : unseen;
                seg = guess(n, h, at, parent, it, d);
            }
            if (seg.indexOf('{') < 0 && ActionEngine.idLike(v)) {
                // seen and kept apart from the values next to it: an API of its own
                boolean apart = n.to.containsKey(v) && n.to.entrySet().stream().anyMatch(x -> x.getValue().indexOf('{') >= 0 && ActionEngine.idLike(x.getKey()));
                if (apart || n.to.entrySet().stream().filter(x -> x.getValue().indexOf('{') < 0 && ActionEngine.idLike(x.getKey())).limit(2).count() > 1
                        || rulesAt(h, at).stream().anyMatch(r -> r.keep.contains(v))) {
                    names.add(d);
                } else if (doubtful(at, parent, v)) {
                    risky.add(d);
                }
            }
            at += "/" + seg;
            parent = seg;
        }
        return new Place(h, at.isEmpty() ? "/" : at, unseen, names, risky);
    }

    /** The same answers as {@link #node} would give to one more call without a reply; when in doubt the value stays as it is. */
    private String guess(Node n, String host, String prefix, String parent, Item it, int d) {
        String v = it.segs.get(d);
        List<Rule> rs = rulesAt(host, prefix);
        if (rs.stream().anyMatch(r -> r.keep.contains(v))) {
            return literal(v);
        }
        for (Rule r : rs) {
            if (r.yes.contains(v) && r.fits(v)) {
                return r.seg();
            }
        }
        List<Open> known = opened.getOrDefault(host + " " + prefix, List.of());
        for (int i = 0; i < rs.size(); i++) {
            if (rs.get(i).fits(v)) {
                Rule r = rs.get(i);
                Open o = known.stream().filter(x -> x.rule.equals(r)).findFirst().orElseGet(() -> new Open(r, Set.of()));
                Set<String> all = new HashSet<>(n.to.keySet());
                all.add(v);
                all.addAll(rs.get(i).yes);
                Set<String> endings = tail(v).isEmpty() ? Set.of() : endings(all);
                String no = refuse(o, v, List.of(it), d, 0, endings);
                if (no != null) {
                    return no.isEmpty() || o.rule.all && endings.isEmpty() ? o.rule.seg() : literal(v);
                }
            }
        }
        String m = mask(v);
        if (m != null && !doubtful(prefix, parent, v)) {
            boolean id = m.contains("{id}") && !m.contains("(");
            String seg = n.forms.getOrDefault(m, !id || !variable(m) && "{id}".equals(n.to.get(number(m, v))) ? m : null);
            return seg != null ? seg : literal(v);
        }
        if (m == null && code(v) && n.codes.containsKey(skeleton(v))) {
            return n.codes.get(skeleton(v));
        }
        return kind(v) == Kind.JUNK && n.vars.size() == 1 ? n.vars.iterator().next() : literal(v);
    }

    /** Reply of these calls against a group of values, at the same tail: 1 same, -1 different, 0 unknown. */
    private int against(List<Item> l, Map<String, List<Item>> group, int d) {
        Map<String, List<Shape>> mine = profile(l, d + 1);
        int best = 0;
        for (List<Item> g : group.values()) {
            int c = clash(mine, profile(g, d + 1));
            if (c < 0) {
                return -1;
            }
            best = Math.max(best, c);
        }
        return best;
    }

    private final Map<List<Item>, Map<String, List<Shape>>> profiles = new IdentityHashMap<>();   // of the node in hand

    /** What these calls answer, by the path behind the value: the evidence every comparison uses. */
    private Map<String, List<Shape>> profile(List<Item> l, int d) {
        return profiles.computeIfAbsent(l, k -> compute(k, d));
    }

    static Map<String, List<Shape>> compute(List<Item> l, int d) {
        Map<String, Set<Shape>> all = new TreeMap<>();
        for (Item it : l) {
            if (!it.shape.kind.isEmpty()) {
                all.computeIfAbsent(it.tail(d), k -> new TreeSet<>()).add(it.shape);
            }
        }
        Map<String, List<Shape>> out = new TreeMap<>();
        all.forEach((t, s) -> out.put(t, List.copyOf(s)));
        return out;
    }

    static int clash(Map<String, List<Shape>> a, Map<String, List<Shape>> b) {
        int res = 0;
        for (Map.Entry<String, List<Shape>> e : a.entrySet()) {
            int best = -2;
            for (Shape y : b.getOrDefault(e.getKey(), List.of())) {
                for (Shape x : e.getValue()) {
                    best = Math.max(best, compare(x, y));
                }
            }
            if (best == -1) {
                return -1;
            }
            res = Math.max(res, best);
        }
        return res;
    }

    /** Some path answers alike, whatever the others say: worth a question, never a merge. */
    private static boolean agree(Map<String, List<Shape>> a, Map<String, List<Shape>> b) {
        return a.entrySet().stream().anyMatch(e -> e.getValue().stream().anyMatch(x -> b.getOrDefault(e.getKey(), List.of()).stream().anyMatch(y -> compare(x, y) > 0)));
    }

    // ------------------------------------------------------------------ 7. certain IDs
    private void automatic(String prefix, String parent, Map<String, List<Item>> kids, int d, Map<String, String> to, Map<String, String> doubt) {
        Map<String, Map<String, List<Item>>> groups = new TreeMap<>(Comparator.comparing((String m) -> !variable(m)).thenComparing(m -> m));
        kids.forEach((v, l) -> {
            String m = to.containsKey(v) || doubt.containsKey(v) ? null : mask(v);
            if (m == null) {
                return;
            }
            if (doubtful(prefix, parent, v)) {
                doubt.put(v, base(prefix) && (v.length() <= 2 || kind(v) == Kind.DATE) ? "có thể là số phiên bản" : "đứng sau \"" + parent + "\", có thể là mã chức năng");
            } else {
                groups.computeIfAbsent(m, k -> new TreeMap<>()).put(v, l);
            }
        });
        groups.forEach((m, g) -> {
            boolean small = g.keySet().stream().allMatch(v -> digits(v) <= 2);
            if (m.contains("{id}") && !m.contains("(") && !proven(g, d) && !known(m, g, to)) {
                g.keySet().forEach(v -> doubt.put(v, small ? "số nhỏ, chưa có trả lời nào chứng minh là ID" : "là số nhưng chưa có trả lời nào chứng minh là ID"));
                return;
            }
            Set<String> core = core(g, d);
            g.keySet().forEach(v -> {
                if (core.contains(v)) {
                    to.put(v, m);
                } else {
                    doubt.put(v, "trả về khác hẳn các giá trị cùng chỗ");
                }
            });
        });
    }

    /** A number or a date (/api/2023-10/orders) right after the root may be a version, one after "step" or "func" the function itself. */
    private static boolean doubtful(String prefix, String parent, String v) {
        Kind k = kind(v);
        return (k == Kind.NUMBER && v.length() <= 2 || k == Kind.DATE) && base(prefix) || (k == Kind.NUMBER || k == Kind.RANDOM) && RISKY.contains(plain(parent));
    }

    /** "1001:cancel" and its form "{id}:cancel" -> "1001". */
    private static String number(String form, String v) {
        int before = form.indexOf('{'), after = form.length() - form.indexOf('}') - 1;
        return v.substring(before, v.length() - after);
    }

    /** "1001:cancel" needs no proof of its own when 1001 is already a proven {id} of the same place. */
    private static boolean known(String form, Map<String, List<Item>> g, Map<String, String> to) {
        if (variable(form)) {
            return false;
        }
        return g.keySet().stream().allMatch(v -> "{id}".equals(to.get(number(form, v))));
    }

    /** Nothing but the root of the API (and a session) in front: the names of the modules live here. */
    public static boolean base(String prefix) {
        for (String s : prefix.isEmpty() ? new String[0] : prefix.substring(1).split("/", -1)) {
            Kind k = kind(decode(s));
            if (!variable(s) && k != Kind.VERSION && k != Kind.DATE && k != Kind.RANDOM && k != Kind.MAYBE_RANDOM && !GATES.contains(plain(s))) {
                return false;
            }
        }
        return true;
    }

    /** The largest set of values whose replies do not contradict each other. Order of arrival does not matter. */
    private Set<String> core(Map<String, List<Item>> g, int d) {
        Map<Map<String, List<Shape>>, List<String>> by = new HashMap<>();
        g.forEach((v, l) -> by.computeIfAbsent(profile(l, d + 1), k -> new ArrayList<>()).add(v));
        List<Map<String, List<Shape>>> ps = new ArrayList<>(by.keySet());
        ps.sort(Comparator.comparingInt((Map<String, List<Shape>> p) -> -by.get(p).size()).thenComparing(p -> by.get(p).get(0)));
        List<Map<String, List<Shape>>> in = new ArrayList<>();
        Set<String> out = new TreeSet<>();
        int left = 0;
        for (Map<String, List<Shape>> p : ps) {
            if (in.stream().noneMatch(q -> clash(p, q) < 0)) {
                in.add(p);
                out.addAll(by.get(p));
            } else {
                left += by.get(p).size();
            }
        }
        // as many strangers as members: these numbers are functions, not IDs
        return left > 0 && left >= out.size() ? Set.of() : out;
    }

    // ------------------------------------------------------------------ 8. codes (ORD-10234): only with proof
    static String skeleton(String v) {
        return DIGITS.matcher(v).replaceAll("#");
    }

    private Map<String, String> codes(String prefix, String parent, Map<String, List<Item>> kids, int d, Map<String, String> to, Map<String, String> doubt) {
        Map<String, Map<String, List<Item>>> by = new TreeMap<>();
        kids.forEach((v, l) -> {
            if (!to.containsKey(v) && !doubt.containsKey(v) && code(v)) {
                by.computeIfAbsent(skeleton(v), k -> new TreeMap<>()).put(v, l);
            }
        });
        Map<String, String> found = new HashMap<>();
        by.forEach((sk, g) -> {
            if (!RISKY.contains(plain(parent)) && !base(prefix) && g.size() > 1 && proven(g, d) && core(g, d).size() == g.size()) {
                String seg = "{" + sk.replace("#", "id") + "}";
                g.keySet().forEach(v -> to.put(v, seg));
                found.put(sk, seg);
            }
        });
        return found;
    }

    private static boolean code(String v) {
        return kind(v) == Kind.CODE && routeWord(v) == 0 && digits(v) >= 4;
    }

    /**
     * At least one pair of values answers with the same rich reply, or with the same reply, however short, that names the value
     * asked for: /orders/1001 answers {"id":1001,"total":5}. A short number (page 2, status 1) may stand there by chance.
     */
    private boolean proven(Map<String, List<Item>> g, int d) {
        Set<List<Object>> own = new HashSet<>();
        for (Map.Entry<String, List<Item>> e : g.entrySet()) {
            String v = e.getKey();
            if (digits(v) >= 3 && (echo(e.getValue(), v) || echo(e.getValue(), stem(v, tail(v))))) {
                Set<List<Object>> mine = new HashSet<>();
                e.getValue().stream().filter(it -> !it.shape.keys.isEmpty()).forEach(it -> mine.add(List.of(it.tail(d + 1), it.shape)));
                if (mine.stream().anyMatch(own::contains)) {
                    return true;
                }
                own.addAll(mine);
            }
        }
        List<Map<String, List<Shape>>> ps = new ArrayList<>();
        for (List<Item> l : g.values()) {
            Map<String, List<Shape>> p = profile(l, d + 1);
            for (Map<String, List<Shape>> q : ps) {
                if (clash(p, q) > 0) {
                    return true;
                }
            }
            if (!p.isEmpty() && ps.size() < 40) {
                ps.add(p);
            }
        }
        return false;
    }

    private static boolean variable(String seg) {
        return seg.length() > 2 && seg.startsWith("{") && seg.indexOf('}') == seg.length() - 1;
    }

    /** {id} and {key} at one place: one variable when the replies agree, a question when nothing tells. */
    private void joinSorts(String host, String prefix, Map<String, List<Item>> kids, int d, Map<String, String> to) {
        Map<String, Map<String, List<Item>>> sorts = new TreeMap<>(Comparator.comparing((String m) -> !m.equals("{id}")).thenComparing(m -> m));
        to.forEach((v, m) -> {
            if (m.contains("{")) {
                sorts.computeIfAbsent(m, k -> new TreeMap<>()).put(v, kids.get(v));
            }
        });
        List<String> vars = sorts.keySet().stream().filter(ApiMatch::variable).toList();
        for (int i = 1; i < vars.size(); i++) {
            for (int j = 0; j < i; j++) {
                Map<String, List<Item>> g = sorts.get(vars.get(i)), first = sorts.get(vars.get(j));
                if (g == null || first == null || g.values().stream().noneMatch(l -> against(l, first, d) > 0)) {
                    continue;
                }
                Map<String, List<Item>> all = new TreeMap<>(first);
                all.putAll(g);
                if (core(all, d).size() == all.size()) {
                    String to1 = vars.get(j);
                    g.keySet().forEach(v -> to.put(v, to1));
                    sorts.put(to1, all);
                    sorts.remove(vars.get(i));
                }
            }
        }
        sorts.forEach((m, g) -> {
            if (g.size() > 1 && !proven(g, d)) {
                g.keySet().forEach(v -> unproven.add(spot(host, prefix, v)));
            }
        });
    }

    /** "undefined", "null", "{id}" typed by a broken page: the same API as the one variable of that place. */
    private static void junk(Map<String, List<Item>> kids, Map<String, String> to) {
        Set<String> vars = new TreeSet<>();
        to.values().stream().filter(ApiMatch::variable).forEach(vars::add);
        if (vars.size() == 1) {
            kids.keySet().stream().filter(v -> kind(v) == Kind.JUNK).forEach(v -> to.putIfAbsent(v, vars.iterator().next()));
        }
    }

    // ------------------------------------------------------------------ 9. questions
    /** Values that may be one variable: linked by equal replies, by the same words behind them, or by where they were seen. */
    private void ask(String host, String prefix, String parent, Map<String, List<Item>> kids, int d, Map<String, String> to, Map<String, String> doubt) {
        Map<String, Map<String, List<Item>>> byEnding = new TreeMap<>(), shaped = new TreeMap<>();
        Set<String> endings = endings(kids.keySet());
        kids.forEach((v, l) -> {
            String m = to.get(v), form = m == null && doubt.containsKey(v) ? mask(v) : null;
            if (form != null && !variable(form)) {
                shaped.computeIfAbsent(form, k -> new TreeMap<>()).put(v, l);
            } else if (m == null) {
                byEnding.computeIfAbsent(endings.contains(tail(v)) ? tail(v) : "", k -> new TreeMap<>()).put(v, l);
            } else if (m.startsWith("{") && m.indexOf('{', 1) < 0) {
                byEnding.computeIfAbsent(m.substring(m.indexOf('}') + 1), k -> new TreeMap<>()).computeIfAbsent("\u0000" + m, k -> new ArrayList<>()).addAll(l);
            }
        });
        shaped.forEach((form, g) -> {
            if (g.size() > 1 && !core(g, d).isEmpty()) {    // 1001:cancel, 1002:cancel: the number is the question, not the word
                Set<String> next = new TreeSet<>();
                g.values().forEach(l -> l.forEach(it -> next.add(it.next(d))));
                out.asks.add(new Ask(host, prefix, "id", List.of(form.split("\\{[^}]*\\}", -1)), core(g, d), Map.of(), Set.of(), 4,
                        List.of("phần chữ quanh số giống hệt nhau", "là số nhưng chưa có trả lời nào chứng minh là ID"), next, true));
            }
        });
        byEnding.forEach((end, who) -> ask(host, prefix, parent, end, who, d, doubt));
    }

    private void ask(String host, String prefix, String parent, String end, Map<String, List<Item>> who, int d, Map<String, String> doubt) {
        if (who.keySet().stream().allMatch(w -> w.startsWith("\u0000")) && who.size() < 2) {
            return;
        }
        Map<String, String> up = new HashMap<>();
        who.keySet().forEach(v -> up.put(v, v));
        Set<String> proof = new HashSet<>(), behind = new HashSet<>();
        boolean guided = guided(host, prefix);
        Map<String, Map<String, Set<Shape>>> byTail = new TreeMap<>();
        who.forEach((v, l) -> l.forEach(it -> {
            byTail.computeIfAbsent(it.tail(d + 1), k -> new TreeMap<>()).computeIfAbsent(v, k -> new TreeSet<>()).add(it.shape);
            if (it.segs.size() > d + 2) {
                // several word variables in one path (/api/{session}/a/{category}/b): the words behind differ too
                byTail.computeIfAbsent(it.loose(d + 1), k -> new TreeMap<>()).computeIfAbsent(v, k -> new TreeSet<>()).add(it.shape);
            }
            if (it.segs.size() > d + 1) {
                byTail.computeIfAbsent(it.head() + "/*" + (it.segs.size() - d), k -> new TreeMap<>())
                        .computeIfAbsent(v, k -> new TreeSet<>()).add(it.shape);
            }
        }));
        byTail.forEach((tail, vs) -> {
            List<Shape> heads = new ArrayList<>();
            List<String> owner = new ArrayList<>();
            Map<String, List<Integer>> having = new HashMap<>();    // reply field -> heads that have it
            Map<Shape, Integer> done = new HashMap<>();             // the same reply again: the same answer
            vs.forEach((v, shapes) -> shapes.forEach(s -> {
                Integer like = done.get(s);
                if (like != null) {
                    if (compare(s, heads.get(like)) > 0 && !owner.get(like).equals(v)) {
                        join(up, v, owner.get(like));
                        proof.add(v);
                        proof.add(owner.get(like));
                    }
                    return;
                }
                Set<Integer> near = new TreeSet<>();
                s.keys.forEach(k -> near.addAll(having.getOrDefault(k, List.of())));
                for (int i : near) {
                    if (compare(s, heads.get(i)) > 0) {
                        if (!owner.get(i).equals(v)) {
                            join(up, v, owner.get(i));
                            proof.add(v);
                            proof.add(owner.get(i));
                        }
                        done.put(s, i);
                        return;
                    }
                }
                s.keys.forEach(k -> having.computeIfAbsent(k, x -> new ArrayList<>()).add(heads.size()));
                done.put(s, heads.size());
                heads.add(s);
                owner.add(v);
            }));
            boolean telling = Arrays.stream(tail.substring(tail.indexOf(' ')).split("/")).skip(1).anyMatch(x -> !x.startsWith("*") && !x.contains("{") && routeWord(x) == 0);
            if ((telling || guided) && vs.size() > 1) {
                String a = vs.keySet().iterator().next();
                vs.keySet().stream().filter(b -> !b.equals(a) && clash(profile(who.get(a), d + 1), profile(who.get(b), d + 1)) >= 0).forEach(b -> {
                    join(up, a, b);
                    behind.add(a);
                    behind.add(b);
                });
            }
        });
        String seen = null;
        boolean action = end.startsWith(":");       // binh:cancel, an:cancel: the word in front is the value
        for (String v : who.keySet()) {
            if (v.startsWith("\u0000") || action || dataLike(stem(v, end)) || doubt.containsKey(v)) {
                if (seen != null) {
                    join(up, seen, v);
                }
                seen = v;
            }
        }
        Map<String, Map<String, List<Item>>> groups = new TreeMap<>();
        who.keySet().forEach(v -> groups.computeIfAbsent(root(up, v), k -> new TreeMap<>()).put(v, who.get(v)));
        Set<String> words = new TreeSet<>(who.keySet());
        words.removeIf(v -> v.startsWith("\u0000"));
        groups.values().forEach(g -> question(host, prefix, parent, end, g, words, d, doubt, proof, behind));
    }

    /** The value was said as data, by another reply or by its own. */
    private boolean known(String v, String end, List<Item> l) {
        return data.contains(v) || data.contains(stem(v, end)) || echo(l, v);
    }

    /** Looks like a code, not like a word. */
    private static boolean coded(String v, String end) {
        Kind k = kind(stem(v, end));
        return sure(k) || (k == Kind.TEXT || k == Kind.CODE || k == Kind.MAYBE_RANDOM || FILE.matcher(v).matches()) && routeWord(v) == 0;
    }

    private boolean dataLike(String v) {
        Matcher file = FILE.matcher(v);
        return data.contains(v) || switch (kind(v)) {
            case TEXT, CODE, MAYBE_RANDOM -> routeWord(v) == 0;
            case JUNK -> v.startsWith("{") || v.startsWith("<") || v.startsWith("$") || v.startsWith(":");
            default -> file.matches() && routeWord(file.group(1)) == 0;
        };
    }

    private static String root(Map<String, String> up, String v) {
        String r = v;
        while (!up.get(r).equals(r)) {
            r = up.get(r);
        }
        for (String x = v; !x.equals(r); ) {
            x = up.put(x, r);
        }
        return r;
    }

    private static void join(Map<String, String> up, String a, String b) {
        String x = root(up, a), y = root(up, b);
        up.put(x.compareTo(y) < 0 ? y : x, x.compareTo(y) < 0 ? x : y);
    }

    private static String stem(String v, String end) {
        return v.substring(0, v.length() - end.length());
    }

    private void question(String host, String prefix, String parent, String end, Map<String, List<Item>> g, Set<String> all, int d, Map<String, String> doubt, Set<String> proof, Set<String> behind) {
        Set<String> core = core(g, d), values = new TreeSet<>(), next = new TreeSet<>();
        String id = "\u0000{id}" + end, main = g.containsKey(id) ? id : g.keySet().iterator().next();
        if (main.startsWith("\u0000")) {
            // the variable already there is the reference, however few or many the others are
            Map<String, List<Shape>> ref = profile(g.get(main), d + 1);
            core = new TreeSet<>(g.keySet());
            core.removeIf(v -> clash(profile(g.get(v), d + 1), ref) < 0 && !(v.startsWith("\u0000") && agree(profile(g.get(v), d + 1), ref)));
        } else if (core.isEmpty()) {
            if (g.keySet().stream().noneMatch(v -> data.contains(stem(v, end)))) {
                return;     // every value answers in its own way: functions, not values
            }
            core = g.keySet();
        }
        Map<String, String> apart = new TreeMap<>();
        String var = "";
        int score = 0, sorts = 0, known = 0, shaped = 0, echoed = 0, soft = 0, codes = 0, plain = 0;
        for (Map.Entry<String, List<Item>> e : g.entrySet()) {
            boolean var0 = e.getKey().startsWith("\u0000");
            codes += var0 ? (int) e.getValue().stream().map(it -> it.segs.get(d)).distinct().count() : coded(e.getKey(), end) ? 1 : 0;
            plain += var0 || coded(e.getKey(), end) ? 0 : 1;
        }
        for (Map.Entry<String, List<Item>> e : g.entrySet()) {
            String v = e.getKey();
            if (v.startsWith("\u0000")) {
                if (!core.contains(v)) {
                    continue;   // another sort of ID with another reply: already apart
                }
                sorts++;
                var = var.isEmpty() || v.equals(id) ? v.substring(2, v.indexOf('}')) : var;
                e.getValue().stream().map(it -> it.segs.get(d)).distinct().sorted().limit(20).forEach(values::add);
            } else if (!core.contains(v)) {
                apart.put(v, "trả về khác hẳn các giá trị còn lại");
                continue;
            } else if (routeWord(stem(v, end)) > 0 && !echo(e.getValue(), v)) {
                apart.put(v, known(v, end, e.getValue()) ? "giống tên một chức năng, dù chữ này có trong dữ liệu" : "giống tên một chức năng");
                continue;
            } else if (codes > plain && !coded(v, end) && !known(v, end, e.getValue())) {
                apart.put(v, "một chữ thường đứng giữa các mã");
                soft++;
            } else {
                values.add(v);
                known += known(v, end, e.getValue()) ? 1 : 0;
                echoed += echo(e.getValue(), v) ? 1 : 0;
                shaped += coded(v, end) ? 1 : 0;
            }
            e.getValue().forEach(it -> next.add(it.next(d)));
        }
        int words = soft + (int) g.keySet().stream().filter(v -> !v.startsWith("\u0000") && !apart.containsKey(v)).count();
        boolean twoSorts = sorts > 1 && sameTail(g, d), odd = sorts > 0 && apart.keySet().stream().anyMatch(v -> sure(kind(v)));
        if (words + sorts < 2 && !odd || words == 0 && !twoSorts && !odd) {
            return;
        }
        List<String> why = new ArrayList<>();
        score += reason(why, end.startsWith(":") && words > 1, 3, "cùng một thao tác " + end + " trên các giá trị khác nhau");
        score += reason(why, known > 0, echoed > 0 ? 6 : 4, known + " giá trị có trong dữ liệu trả về");
        score += reason(why, values.stream().anyMatch(proof::contains) || sorts > 0 && g.keySet().stream().anyMatch(proof::contains), 3, "trả về cùng một kiểu dữ liệu");
        score += reason(why, g.keySet().stream().anyMatch(behind::contains), 2, "phía sau có cùng đường dẫn");
        score += reason(why, shaped > 0, 2, "có số, dấu hoặc ký tự như một mã");
        score += reason(why, words > 1 && guided(host, prefix), 2, "đường dẫn này đã có biến dạng chữ do bạn đánh dấu");
        score += reason(why, sorts > 0, 1, "chỗ này đã có biến {" + var + "}");
        score += reason(why, twoSorts || odd, 2, twoSorts ? "hai loại ID đứng ở cùng một chỗ" : "có ID cùng loại nhưng trả về khác hẳn");
        score += reason(why, sameBehind(g, d) > 1, 3, "phía sau lặp lại cùng một khuôn đường dẫn");
        score += reason(why, words >= 8, 2, words + " giá trị khác nhau ở cùng một chỗ");
        boolean telling = echoed > 0 || shaped * 2 >= words, before = !next.isEmpty() && next.stream().allMatch("{}"::equals);
        boolean likely = telling || !base(prefix) && !variable(parent) && !before;
        score -= reason(why, base(prefix) && echoed + shaped == 0, 3, "trừ điểm: đứng ngay sau gốc API, thường là tên nhóm chức năng");
        score -= reason(why, echoed + shaped == 0 && variable(parent) && known == 0, 1, "trừ điểm: đứng ngay sau một biến, thường là tên phần con");
        score -= reason(why, echoed + shaped == 0 && before, 3, "trừ điểm: đứng ngay trước một ID, thường là tên đối tượng");
        for (String v : g.keySet()) {
            if (doubt.containsKey(v) && !why.contains(doubt.get(v))) {
                why.add(doubt.get(v));
            }
        }
        if (score >= 2) {
            Set<String> others = new TreeSet<>(all);
            others.removeAll(values);
            others.removeAll(apart.keySet());
            out.asks.add(new Ask(host, prefix, var, List.of("", end), values, apart, others, score, why, next, likely && score >= 6));
        }
    }

    private static boolean sameTail(Map<String, List<Item>> g, int d) {
        Map<String, String> first = new HashMap<>();
        for (Map.Entry<String, List<Item>> e : g.entrySet()) {
            for (Item it : e.getValue()) {
                String was = first.putIfAbsent(it.tail(d + 1), e.getKey());
                if (e.getKey().startsWith("\u0000") && was != null && !was.equals(e.getKey())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** How many places behind hold the same plain word for two values or more: /binh/a/sach/b and /an/a/but/b -> 2. */
    private static int sameBehind(Map<String, List<Item>> g, int d) {
        Map<String, Set<String>> at = new HashMap<>();
        g.forEach((v, l) -> l.forEach(it -> {
            for (int i = d + 1; i < it.segs.size(); i++) {
                String s = it.segs.get(i);
                if (it.masks[i] == null && routeWord(s) == 0) {
                    at.computeIfAbsent(it.segs.size() + " " + i + " " + s, k -> new HashSet<>()).add(v);
                }
            }
        }));
        return (int) at.entrySet().stream().filter(e -> e.getValue().size() > 1).map(e -> e.getKey().split(" ")[1]).distinct().count();
    }

    /** The user already marked a word variable higher in this path: the other words deserve a question sooner. */
    private boolean guided(String host, String prefix) {
        String at = "";
        for (String s : prefix.isEmpty() ? new String[0] : prefix.substring(1).split("/", -1)) {
            for (Rule r : rulesAt(host, at)) {
                if (r.seg().equals(s) && r.yes.stream().anyMatch(v -> !sure(kind(v)))) {
                    return true;
                }
            }
            at += "/" + s;
        }
        return false;
    }

    private static int reason(List<String> why, boolean on, int points, String text) {
        if (on) {
            why.add(text);
        }
        return on ? points : 0;
    }

    // ------------------------------------------------------------------ 10. one address that hides several functions
    private void split(Api a, List<Call> calls) {
        List<Shape> heads = new ArrayList<>();
        Map<Integer, Integer> of = new TreeMap<>();
        Map<Integer, Shape> seen = new HashMap<>();
        a.calls.forEach(no -> seen.put(no, calls.get(no).shape));
        for (int no : a.calls.stream().sorted(Comparator.comparing(seen::get)).toList()) {
            Shape s = seen.get(no);
            if (s.kind.isEmpty() || s.kind.equals("json") && s.keys.isEmpty()) {
                continue;
            }
            int at = 0;
            while (at < heads.size() && compare(s, heads.get(at)) < 0) {
                at++;
            }
            if (at == heads.size()) {
                heads.add(s);
            }
            of.put(no, at);
        }
        if (heads.size() < 2) {
            return;
        }
        Map<String, Map<String, Set<Integer>>> by = new TreeMap<>();
        Map<String, Integer> count = new HashMap<>();
        of.forEach((no, at) -> calls.get(no).fields.forEach((n, v) -> {
            by.computeIfAbsent(n, k -> new TreeMap<>()).computeIfAbsent(v, k -> new TreeSet<>()).add(at);
            count.merge(n, 1, Integer::sum);
        }));
        by.forEach((n, vs) -> {
            boolean decides = vs.values().stream().allMatch(x -> x.size() == 1);
            if (count.get(n) == of.size() && decides && vs.size() > 1 && vs.size() <= 60 && (vs.size() == heads.size() || vs.size() * 2 <= of.size())) {
                out.splits.add(new Split(a.host, a.method + " " + a.template, n, vs.keySet()));
            }
        });
    }

    /** Query parameters and the plain top-level fields of a JSON or form body. */
    public static Map<String, String> fields(String path, String reqBody) {
        Map<String, String> f = new TreeMap<>();
        int q = path.indexOf('?');
        String b = reqBody == null ? "" : reqBody.trim();
        for (String s : new String[] {q < 0 ? "" : path.substring(q + 1), b.startsWith("{") || b.startsWith("<") || b.startsWith("[") ? "" : b}) {
            for (String p : s.split("&")) {
                int eq = p.indexOf('=');
                if (eq > 0) {
                    f.put(decode(p.substring(0, eq)), decode(p.substring(eq + 1)));
                }
            }
        }
        if (b.startsWith("{")) {
            try {
                Json.parseObject(b).forEach((k, v) -> {
                    if (v instanceof String || v instanceof Number || v instanceof Boolean) {
                        f.put(k, number(v));
                    }
                });
            } catch (RuntimeException ignored) {
                // no fields in a broken body
            }
        }
        f.values().removeIf(v -> v.length() > 80);
        return f;
    }
}
