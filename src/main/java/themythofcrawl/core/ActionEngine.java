package themythofcrawl.core;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Engine xử lý 4 cơ chế bảo vệ & tái tạo trạng thái cho các Action API (POST / PUT / PATCH / DELETE)
 * trong quá trình Crawl và Gửi lại:
 * <ol>
 *   <li><b>HOLD_AT_PROXY</b>: Chặn trình duyệt thực thi tại Proxy (Spoof 200 OK về trình duyệt,
 *       giữ nguyên trạng thái trên Server để khi bấm Gửi trong Extension mới thực thi thật).</li>
 *   <li><b>LOCK_2XX</b>: Khóa bảo vệ kết quả 2xx ban đầu (Snapshot 200 OK) kèm 3 chế độ gửi lại:
 *       (2A) Kế thừa Response 200 OK ban đầu, (2B) Đẩy thật lên Server kèm đổi ID sống / gọi Producer,
 *       (2C) Cưỡng bức gửi lại nguyên bản + nút Khôi phục 200 OK bất kỳ lúc nào.</li>
 *   <li><b>LIVE_ID_POOL</b>: Tự động thu thập Giỏ ID sống từ các API GET/POST và cho phép chọn/đổi
 *       ID sống khác bất kỳ lúc nào (tự động hoặc qua menu Chuột phải).</li>
 *   <li><b>PRODUCER_RECREATE</b>: Tự động gọi lại API Tạo mới (Producer POST) để sinh ID mới trên
 *       Server rồi thay vào API hiện tại trước khi đẩy lên Server, kèm làm mới các trường Unique.</li>
 * </ol>
 */
public final class ActionEngine {

    public enum ActionMode {
        // V_8.2: short noun names (label) + one human sentence (description) shown on hover.
        NONE("Tắt", "Không can thiệp: request đi thẳng tới site, hiện đúng kết quả thật (200 thành 400 vẫn hiện 400)."),
        AUTO_SMART("Tự động", "Giữ bằng chứng 200 nếu có; gặp 4xx thì đổi ID cùng họ API hoặc tạo trước rồi gửi."),
        HOLD_AT_PROXY("Giữ lại", "Không gửi tới site lúc crawl: trình duyệt nhận 200 giả. Chỉ gửi thật khi bạn bấm Gửi."),
        LOCK_2XX("Bằng chứng 200", "Lưu response 2xx đầu tiên. Gửi lại ra 4xx vẫn còn bằng chứng 200 để báo cáo."),
        LIVE_ID_POOL("Đổi ID", "Thay ID đã dùng / đã xóa bằng ID còn sống của cùng họ API (lấy từ response 2xx)."),
        PRODUCER_RECREATE("Tạo trước", "Gọi API tạo (POST cùng họ) để có ID mới, rồi mới gửi DELETE / PUT."),
        INTERCEPT_WAIT("Chờ duyệt", "Request dừng ở Burp, hiện trong Hàng chặn; bạn xem / sửa rồi bấm Gửi.");

        public final String label;
        public final String description;

        ActionMode(String label, String description) {
            this.label = label;
            this.description = description;
        }

        public String shortTitle() {
            return label;
        }
    }

    public static final Set<String> ACTION_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private static final Pattern ACTION_PATH_HINT = Pattern.compile(
            "(?i)/(delete|remove|destroy|cancel|revoke|archive|close|approve|reject|update|edit|create|add|submit|confirm|pay|checkout)(/|$|\\?)");

    // Pattern nhận diện ID trên URL path: số nguyên >= 1 chữ số, UUID, hoặc chuỗi hex/mongo ObjectId 16-36 ký tự
    private static final Pattern PATH_SEGMENT_ID = Pattern.compile(
            "^(\\d+|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}|[0-9a-fA-F]{16,32})$");

    // Pattern nhận diện ID trong JSON response/request: "id": 123, "order_id": "78", "userId": 15, "uuid": "..."
    private static final Pattern JSON_ID_FIELD = Pattern.compile(
            "\"([a-zA-Z0-9_]*(?:id|Id|ID|uuid|Uuid|code|Code))\"\\s*:\\s*(?:\"([0-9a-zA-Z_-]{1,36})\"|(\\d+))");

    // Pattern nhận diện các trường unique trong JSON cần làm mới khi gửi lại POST tạo mới
    private static final Pattern JSON_UNIQUE_FIELD = Pattern.compile(
            "\"(email|username|user_name|code|slug|phone|nonce|idempotency_key|client_req_id|reference|sku|serial)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)++)\"");

    private final IdPool pool = new IdPool(this::template);
    // Bản đồ tài nguyên -> GID của API Producer (POST tạo mới tài nguyên đó)
    private final ConcurrentHashMap<String, Integer> resourceProducers = new ConcurrentHashMap<>();
    private final AtomicInteger uniqueSeq = new AtomicInteger(100);

    public static boolean isActionMethod(String method) {
        if (method == null) return false;
        return ACTION_METHODS.contains(method.toUpperCase(Locale.ROOT));
    }

    public static boolean isDestructiveOrMutating(String method, String path) {
        if (method == null) return false;
        String m = method.toUpperCase(Locale.ROOT);
        if ("DELETE".equals(m) || "PUT".equals(m) || "PATCH".equals(m)) return true;
        if ("POST".equals(m)) return true;
        return path != null && ACTION_PATH_HINT.matcher(path).find();
    }

    private final ActionPolicyLedger policyLedger = new ActionPolicyLedger();
    private final ActionGateAuditLog gateAuditLog = new ActionGateAuditLog();

    public ActionPolicyLedger policyLedger() {
        return policyLedger;
    }

    public ActionGateAuditLog gateAuditLog() {
        return gateAuditLog;
    }

    private volatile java.util.function.UnaryOperator<String> names = ActionEngine::normalizePathTemplate;

    /** V_16.14: what the workspace knows about its APIs: "/shops/an/orders" -> "/shops/{id}/orders" when "an" is a value. */
    public void setNames(java.util.function.UnaryOperator<String> names) {
        this.names = names;
    }

    /** {@link #normalizePathTemplate}, and the values that are words too. */
    public String template(String path) {
        return path == null || path.isEmpty() ? "/" : names.apply(path);
    }

    /** {@link #familyKey} of an API of this workspace. */
    public String family(String path) {
        return familyKey(template(path));
    }

    /** {@link #extractResourceKey} of an API of this workspace. */
    public String resource(String path) {
        return extractResourceKey(template(path));
    }

    /**
     * Chuẩn hóa path thành dạng template tài nguyên, ví dụ "/api/v1/orders/78/cancel" -> "/api/v1/orders/{id}/cancel".
     */
    /** A number or a code: taken for a value where nothing says that it is a name. */
    static boolean idLike(String segment) {
        return PATH_SEGMENT_ID.matcher(segment).matches();
    }

    public static String normalizePathTemplate(String path) {
        if (path == null || path.isEmpty()) return "/";
        String clean = Text.stripQuery(path);
        String[] parts = clean.split("/");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            sb.append('/');
            if (PATH_SEGMENT_ID.matcher(p).matches()) {
                sb.append("{id}");
            } else {
                sb.append(p);
            }
        }
        return sb.length() == 0 ? "/" : sb.toString();
    }

    /**
     * Trích xuất khóa tài nguyên chính từ URL path (ví dụ "/api/v1/orders/78/invoice" -> "orders").
     */
    public static String extractResourceKey(String path) {
        if (path == null || path.isEmpty()) return "default";
        String clean = Text.stripQuery(path);
        String[] parts = clean.split("/");
        String lastNoun = "default";
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.isEmpty()) continue;
            String lower = p.toLowerCase(Locale.ROOT);
            if (lower.equals("api") || lower.matches("v\\d+") || lower.equals("rest") || lower.equals("public") || lower.equals("private")) {
                continue;
            }
            if (p.startsWith("{") || PATH_SEGMENT_ID.matcher(p).matches()) {
                return lastNoun;
            }
            if (!ACTION_PATH_HINT.matcher("/" + lower).find()) {
                lastNoun = lower;
            }
        }
        return lastNoun;
    }

    private static byte[] bodyBytes(byte[] msg) {
        if (msg == null || msg.length == 0) return new byte[0];
        int off = HttpBytes.bodyOffset(msg);
        if (off >= msg.length) return new byte[0];
        return Arrays.copyOfRange(msg, off, msg.length);
    }

    private static String headerText(byte[] msg) {
        if (msg == null || msg.length == 0) return "";
        int off = HttpBytes.bodyOffset(msg);
        int end = off;
        while (end > 0 && (msg[end - 1] == '\n' || msg[end - 1] == '\r')) {
            end--;
        }
        return new String(msg, 0, end, StandardCharsets.ISO_8859_1);
    }

    // =================================================================== V_8.2 ID pool by API family
    /** Where a live ID came from (shown as "Nguồn" in the ID pool). */
    public record LiveIdSource(String family, String id, String how, String api, int status, long atMs) {
    }

    /**
     * "Họ API": the collection an endpoint acts on, from its path template. The API that CREATES an ID and
     * the APIs that USE it share it:
     * <pre>
     *   POST   /api/a/b/c            -> /api/a/b/c
     *   GET    /api/a/b/c/15         -> /api/a/b/c
     *   DELETE /api/a/b/c/15         -> /api/a/b/c
     *   POST   /api/orders/15/cancel -> /api/orders
     *   GET    /api/orders/15/items  -> /api/orders/{id}/items
     * </pre>
     */
    public static String familyKey(String path) {
        String tpl = normalizePathTemplate(path);
        List<String> segs = new ArrayList<>();
        for (String p : tpl.split("/")) {
            if (!p.isEmpty()) {
                segs.add(p);
            }
        }
        if (!segs.isEmpty() && isActionWord(segs.get(segs.size() - 1)) && segs.size() >= 2
                && "{id}".equals(segs.get(segs.size() - 2))) {
            segs.remove(segs.size() - 1);
        }
        if (!segs.isEmpty() && "{id}".equals(segs.get(segs.size() - 1))) {
            segs.remove(segs.size() - 1);
        }
        if (!segs.isEmpty() && isActionWord(segs.get(segs.size() - 1)) && segs.size() >= 2) {
            segs.remove(segs.size() - 1);
        }
        return segs.isEmpty() ? "/" : "/" + String.join("/", segs);
    }

    private static boolean isActionWord(String seg) {
        return ACTION_PATH_HINT.matcher("/" + seg.toLowerCase(Locale.ROOT)).find() || MANY.matcher(seg).matches();
    }

    /** "bulk-delete", "update-status": done to objects of the collection before it, no collection itself. */
    private static final Pattern MANY = Pattern.compile("(?i)(?:bulk|batch|mass|multi)[-_]?(?:delete|remove|update|cancel|approve|reject|archive|edit)"
            + "|(?:delete|remove|update|cancel|approve|reject|archive|change|set)[-_](?:status|state|many|all|selected|multiple|multi|bulk|batch)");

    /** True when the template has no ID after the family (a collection: list or create). */
    boolean isCollection(String path) {
        String tpl = template(path);
        return tpl.equals(familyKey(tpl));
    }

    public IdPool pool() {
        return pool;
    }

    /** Another workspace: what was seen in the one before says nothing about it. {@code saved}: what {@link IdPool} wrote; null = nothing. */
    public void open(Map<String, Object> saved) {
        resourceProducers.clear();
        pool.load(saved);
    }

    /** Adds an ID to a family with its source. */
    public void addLiveId(String family, String id, String how, String api, int status) {
        pool.add(family, id, new IdPool.Seen(Text.nz(how), Text.nz(api), status, System.currentTimeMillis()));
    }

    /** Source of an ID in a family, or null (added by hand / imported). */
    public LiveIdSource liveIdSource(String family, String id) {
        return source(pool.at(family, id));
    }

    private static LiveIdSource source(IdPool.Entry e) {
        return e == null ? null : new LiveIdSource(e.family(), e.id(), e.how(), e.api(), e.status(), e.atMs());
    }

    /**
     * Thu thập ID sống — V_8.2: CHỈ từ response 2xx, CHỈ cho đúng họ API của request (không gom ID bất kỳ):
     * <ul>
     *   <li>POST tới collection 2xx: ID vừa tạo (Location / trường id) -> "tạo mới", và API này là API tạo mới của họ;</li>
     *   <li>GET collection 2xx: các trường id / {tên}_id của chính họ đó -> "danh sách";</li>
     *   <li>GET / PUT / PATCH 1 đối tượng 2xx: ID trên path -> "đọc / sửa được";</li>
     *   <li>DELETE 2xx (hoặc POST .../delete, /cancel...): ID đó -> đã dùng hết.</li>
     * </ul>
     */
    public void harvest(String method, String path, byte[] request, byte[] response, int status, int gid) {
        if (!autoHarvest || path == null || status < 200 || status >= 300) {
            return;
        }
        String family = family(path);
        String m = method == null ? "GET" : method.toUpperCase(Locale.ROOT);
        String api = m + " " + Text.stripQuery(path);
        if ("DELETE".equals(m) || endsAnObject(path)) {
            IdSwap.Place gone = ids(path, request).current();                // DELETE /shops/3/products/41 uses up 41, never the shop
            if (gone != null) {
                markConsumed(gone);
            }
            return;
        }
        boolean collection = isCollection(path);
        if ("POST".equals(m) && creates(path, family)) {
            if (gid > 0) {                                                          // sent by hand, of no API: nothing to call again
                resourceProducers.put(family.toLowerCase(Locale.ROOT), gid);
            }
            String created = newId(response, family, gid);
            if (created != null) {
                addLiveId(family, created, IdPool.MADE, api, status);
            }
            return;
        }
        if ("GET".equals(m) && collection) {
            for (String id : OwnIds.listed(bodyBytes(response), family)) {
                if (!isConsumed(family, id)) {
                    addLiveId(family, id, IdPool.LISTED, api, status);
                }
            }
            return;
        }
        IdSwap.Place p = IdSwap.ofPath(path, this::template).current();
        if (p != null && p.in() == IdSwap.In.PATH && !isConsumed(p.family(), p.value())) {
            addLiveId(p.family(), p.value(), "GET".equals(m) ? IdPool.READ : IdPool.CHANGED, api, status);
        }
    }

    /** "/orders/78/cancel", "/orders/bulk-delete", "/deleteOrder": afterwards the object is gone. Not "/cancellations". */
    static boolean endsAnObject(String path) {
        return Arrays.stream(Text.stripQuery(path).split("/")).anyMatch(x -> says(x, ENDS));
    }

    /** {@link #endsAnObject} for a POST to it. */
    public boolean ends(String path) {
        return endsAnObject(path);
    }

    /** One of the words is in it: "bulk-delete", "deleteOrder". */
    static boolean says(String segment, Set<String> words) {
        return Arrays.stream(segment.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT).split("[^a-z0-9]+")).anyMatch(words::contains);
    }

    /** A POST there makes a new object of {@code family}: "/orders", "/orders/create"; never "/orders/78/cancel". */
    public boolean creates(String path, String family) {
        String tpl = template(path);
        return tpl.equalsIgnoreCase(family) || (tpl + "/").equalsIgnoreCase(family + "/create/") || (tpl + "/").equalsIgnoreCase(family + "/add/");
    }

    private static final Set<String> ENDS = Set.of("delete", "remove", "cancel", "destroy", "revoke");

    /** The created ID of a POST to {@code family}: Location header, then the family's own id fields; null = the answer does not name it. */
    public String extractCreatedIdForFamily(byte[] response, String family) {
        if (response == null || response.length == 0) {
            return null;
        }
        String loc = HttpBytes.header(response, "Location");
        IdSwap.Place there = loc == null || loc.isBlank() ? null : IdSwap.ofPath(loc.trim(), this::template).current();
        if (there != null && there.in() == IdSwap.In.PATH && IdSwap.sameNoun(there.noun(), IdSwap.noun(family))) {
            return there.value();
        }
        return OwnIds.made(bodyBytes(response), family);
    }

    /** The ID of an object of {@code family} in the answer of an API of another kind; null = none is named. */
    public static String namedId(byte[] response, String family) {
        return response == null || response.length == 0 ? null : OwnIds.named(bodyBytes(response), family);
    }

    /** Where the answer of an API that makes something names it, when that was told by hand: its number -> "$.data.id"; "" = not told. */
    private volatile java.util.function.IntFunction<String> told = gid -> "";

    public void setTold(java.util.function.IntFunction<String> told) {
        this.told = told;
    }

    /** The ID of what API {@code gid} just made, from where it was told to be, else found; null = the answer does not name it. */
    public String newId(byte[] response, String family, int gid) {
        String at = told.apply(gid);
        return Text.blank(at) ? extractCreatedIdForFamily(response, family) : ValueAt.id(response, at);
    }

    public void addLiveId(String resource, String id) {
        pool.add(resource, id, null);
    }

    /** Told by hand, or read from a file: of whatever kind it is. */
    public void markConsumed(String id) {
        pool.gone(IdPool.ANY, id);
    }

    /** Order 5 is gone: that says nothing about user 5. */
    public void markConsumed(String family, String id) {
        pool.gone(family, id);
    }

    public void markConsumed(IdSwap.Place p) {
        pool.gone(poolOf(p), p.value());
    }

    /** Of any kind. */
    public boolean isConsumed(String id) {
        return pool.isGone(id);
    }

    public boolean isConsumed(String family, String id) {
        return pool.isGone(family, id);
    }

    public boolean isConsumed(IdSwap.Place p) {
        return p != null && pool.isGone(poolOf(p), p.value());
    }

    public Set<String> getConsumedIds() {
        return pool.goneIds();
    }

    /** A family ("/api/orders"), or only the name of the object when that is all the request says ("cart" of {"cartId":7}). */
    private static String poolOf(IdSwap.Place p) {
        return p.family().isEmpty() ? p.noun() : IdPool.kind(p.family());
    }

    /** The kind of the ID an API acts on, as {@link IdPool} calls it. */
    public static String kindOf(IdSwap.Place p) {
        return p == null ? "" : poolOf(p);
    }

    // ------------------------------------------------------------------ V_16.21: the ID an API acts on
    /** The IDs of a request, with what this workspace knows about its paths. Without a request: those of the path. */
    public IdSwap ids(String path, byte[] request) {
        return request == null || request.length == 0 ? IdSwap.ofPath(path, this::template) : IdSwap.read(request, this::template);
    }

    /** Every ID of the same kind that should still work, the one of {@code p} left out: created ones first, the newest first. */
    public List<String> live(IdSwap.Place p) {
        return p == null ? List.of() : pool.live(poolOf(p), p.value());
    }

    /** Where that ID of the pool of {@code p} was seen; null = it was typed or read from a file. */
    public LiveIdSource source(IdSwap.Place p, String id) {
        return source(pool.source(poolOf(p), id));
    }

    /** The one {@link #live} names first; null = the pool has none. */
    public String next(IdSwap.Place p) {
        List<String> l = live(p);
        return l.isEmpty() ? null : l.get(0);
    }

    /** The API that creates such an object; null = none was seen. */
    public Integer producer(IdSwap.Place p) {
        return p == null ? null : producer(poolOf(p));
    }

    private Integer producer(String family) {
        String mine = IdPool.kind(family);
        Integer exact = resourceProducers.get(mine);
        if (exact != null) {
            return exact;
        }
        List<Integer> l = resourceProducers.entrySet().stream().filter(e -> pool.same(e.getKey(), mine)).map(Map.Entry::getValue).distinct().toList();
        return l.isEmpty() || !mine.startsWith("/") && l.size() > 1 ? null : l.get(0);
    }

    /**
     * Lấy danh sách các ID sống khả dụng cho một API (ưu tiên cùng tài nguyên, loại trừ ID đang dùng và ID đã xóa).
     */
    public List<String> getAvailableLiveIds(String path, String excludeId) {
        return pool.live(actedOn(path), excludeId);
    }

    /** The collection of the object a path acts on: "/orders/15/items" acts on order 15. */
    private String actedOn(String path) {
        IdSwap s = IdSwap.ofPath(path, this::template);
        return s.current() == null || s.current().in() != IdSwap.In.PATH ? s.family() : s.current().family();
    }

    public Map<String, List<String>> getAllResourceLiveIds() {
        return pool.all();
    }

    public Integer findProducerGid(String path) {
        return producer(actedOn(path));
    }

    /**
     * V_16.15: false when the template of {@code path} can not be {@code template}: only whole pieces turn into variables, so
     * every other piece has to be the same. Quick; {@link #template} (which asks about everything captured) is not.
     */
    static boolean couldBe(String path, String template) {
        int a = 0, b = 0;
        while (true) {
            while (a < path.length() && path.charAt(a) == '/') {
                a++;
            }
            while (b < template.length() && template.charAt(b) == '/') {
                b++;
            }
            if (a >= path.length() || b >= template.length()) {
                return a >= path.length() && b >= template.length();
            }
            int ae = path.indexOf('/', a), be = template.indexOf('/', b);
            ae = ae < 0 ? path.length() : ae;
            be = be < 0 ? template.length() : be;
            String p = path.substring(a, ae), t = template.substring(b, be);
            if (!p.equalsIgnoreCase(t) && t.indexOf('{') < 0 && t.indexOf('%') < 0 && p.indexOf('%') < 0 && p.indexOf(';') < 0) {
                return false;
            }
            a = ae;
            b = be;
        }
    }

    public void registerProducer(String resource, int gid) {
        if (resource != null && !resource.isBlank()) {
            resourceProducers.put(resource.toLowerCase(Locale.ROOT), gid);
        }
    }

    /** Every ID of a request once, those of the path first. */
    public List<String> detectIds(String path, byte[] request) {
        Set<String> out = new LinkedHashSet<>();
        for (IdSwap s : request == null || request.length == 0 ? List.of(ids(path, null)) : List.of(ids(path, null), ids(path, request))) {
            s.places().stream().filter(IdSwap.Place::code).forEach(p -> out.add(p.value()));
        }
        return new ArrayList<>(out);
    }

    public static List<String> extractPathIds(String path) {
        List<String> list = new ArrayList<>();
        if (path == null) return list;
        String clean = Text.stripQuery(path);
        for (String seg : clean.split("/")) {
            if (seg.isEmpty()) continue;
            if (PATH_SEGMENT_ID.matcher(seg).matches()) {
                list.add(seg);
            }
        }
        return list;
    }

    public static List<String> extractIdsFromBody(byte[] bodyBytes) {
        List<String> list = new ArrayList<>();
        if (bodyBytes == null || bodyBytes.length == 0) return list;
        String text = new String(bodyBytes, StandardCharsets.UTF_8);
        Matcher m = JSON_ID_FIELD.matcher(text);
        while (m.find()) {
            String val = m.group(2) != null ? m.group(2) : m.group(3);
            if (val != null && !val.isBlank() && !list.contains(val)) {
                list.add(val);
            }
        }
        return list;
    }

    /**
     * Trích xuất ID vừa được tạo từ Response của một Producer API (POST tạo mới).
     */
    public String extractCreatedId(byte[] response) {
        if (response == null || response.length == 0) return null;
        String loc = HttpBytes.header(response, "Location");
        if (loc != null && !loc.isBlank()) {
            List<String> locIds = extractPathIds(loc.trim());
            if (!locIds.isEmpty()) return locIds.get(locIds.size() - 1);
        }
        List<String> bodyIds = extractIdsFromBody(bodyBytes(response));
        if (!bodyIds.isEmpty()) {
            return bodyIds.get(0);
        }
        return null;
    }

    /** {@code newId} for {@code oldId} wherever it is the same object ({@link IdSwap#with}); the very same bytes when it is nowhere. */
    public static byte[] replaceIdInRequest(byte[] rawRequest, String oldId, String newId) {
        if (rawRequest == null || rawRequest.length == 0 || oldId == null || newId == null) {
            return rawRequest;
        }
        IdSwap s = IdSwap.read(rawRequest, ActionEngine::normalizePathTemplate);
        IdSwap.Place p = s.at(oldId);
        return p == null ? rawRequest : s.put(s.with(p), newId);
    }

    /** Another email, username, code, phone... in the JSON of a request that makes something, so the site does not say it is there already (409). */
    public byte[] refreshUniqueFields(byte[] rawRequest) {
        if (rawRequest == null || rawRequest.length == 0) {
            return rawRequest;
        }
        int at = HttpBytes.bodyOffset(rawRequest);
        String body = new String(rawRequest, at, rawRequest.length - at, StandardCharsets.ISO_8859_1);      // byte for byte: there may be a file in it
        Matcher m = JSON_UNIQUE_FIELD.matcher(body);
        StringBuilder sb = new StringBuilder();
        int from = 0, seq = 0;
        while (m.find()) {
            seq = seq == 0 ? uniqueSeq.incrementAndGet() : seq;
            sb.append(body, from, m.start(2)).append(another(m.group(2), seq));
            from = m.end(2);
        }
        if (from == 0) {
            return rawRequest;
        }
        byte[] now = sb.append(body, from, body.length()).toString().getBytes(StandardCharsets.ISO_8859_1);
        byte[] out = java.util.Arrays.copyOf(rawRequest, at + now.length);
        System.arraycopy(now, 0, out, at, now.length);
        return RawHttp.length(out);
    }

    /** "an@x.vn" becomes "an+5@x.vn", "an" "an_5"; a phone number stays a number of the same length. */
    private static String another(String value, int seq) {
        int mail = value.indexOf('@');
        if (mail >= 0) {
            return value.substring(0, mail).replaceAll("\\+\\d+$", "") + "+" + seq + value.substring(mail);
        }
        int n = value.length();
        if (n >= 6 && value.chars().skip(value.startsWith("+") ? 1 : 0).allMatch(c -> c >= '0' && c <= '9')) {
            return value.substring(0, n - 4) + String.format(Locale.ROOT, "%04d", (Integer.parseInt(value.substring(n - 4)) + seq) % 10_000);
        }
        return value.replaceAll("_\\d+$", "") + "_" + seq;
    }

    // =========================================================================
    // V2.1 Action Workbench Engine Upgrades:
    // Auto-suggest JSONPath, live extractor, multi-location swap preview, CSV pool
    // =========================================================================

    public record SuggestedPath(String expr, String sampleValue, String fieldName, boolean prioritized) {
        @Override
        public String toString() {
            return expr + "  =  " + sampleValue;
        }
    }

    public record SwapPreview(String beforeRequestLine, String afterRequestLine,
                              String beforeBodySnippet, String afterBodySnippet,
                              int replacements, List<String> locations) {
    }

    private volatile boolean autoHarvest = true;

    public boolean isAutoHarvest() {
        return autoHarvest;
    }

    public void setAutoHarvest(boolean enabled) {
        this.autoHarvest = enabled;
    }

    public void restoreConsumed(String id) {
        pool.back(id);
    }

    public void clearConsumed() {
        pool.nothingGone();
    }

    public boolean removeLiveId(String resource, String id) {
        return pool.remove(resource, id);
    }

    public int addBulkLiveIds(String resource, String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return 0;
        }
        int added = 0;
        for (String tok : rawText.split("[,;\\s\\r\\n]+")) {
            String clean = tok.trim();
            if (!clean.isEmpty()) {
                addLiveId(resource, clean);
                added++;
            }
        }
        return added;
    }

    public String exportPoolCsv() {
        return pool.csv(e -> true);
    }

    public int importPoolCsv(String csv) {
        List<IdPool.Entry> l = IdPool.read(csv);
        importPool(l);
        return l.size();
    }

    public void importPool(List<IdPool.Entry> l) {
        for (IdPool.Entry e : l) {
            if (!IdPool.ANY.equals(e.family())) {
                addLiveId(e.family(), e.id());
            }
            if (e.gone()) {
                markConsumed(e.family(), e.id());
            }
        }
    }

    public Map<String, Integer> getAllProducers() {
        return new LinkedHashMap<>(resourceProducers);
    }

    /**
     * Quét Response HTTP (Header Location + JSON body) và tự động gợi ý các đường dẫn trích xuất ID (JSONPath)
     * kèm giá trị thật tìm thấy để hiển thị trực quan trong Producer Chain Builder.
     */
    public static List<SuggestedPath> suggestJsonPaths(byte[] response) {
        List<SuggestedPath> out = new ArrayList<>();
        if (response == null || response.length == 0) {
            return out;
        }
        String loc = HttpBytes.header(response, "Location");
        if (loc != null && !loc.isBlank()) {
            List<String> ids = extractPathIds(loc.trim());
            if (!ids.isEmpty()) {
                out.add(new SuggestedPath("header:Location", ids.get(ids.size() - 1), "Location", true));
            }
        }
        byte[] body = bodyBytes(response);
        if (body.length > 0) {
            out.addAll(suggestJsonPaths(new String(body, StandardCharsets.UTF_8)));
        }
        return out;
    }

    public static List<SuggestedPath> suggestJsonPaths(String jsonBody) {
        List<SuggestedPath> out = new ArrayList<>();
        if (jsonBody == null || jsonBody.isBlank()) {
            return out;
        }
        String trimmed = jsonBody.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            try {
                Object parsed = Json.parse(trimmed);
                collectJsonSuggestions(parsed, "$", 0, out);
            } catch (RuntimeException ignored) {
                // fallback to regex below
            }
        }
        if (out.isEmpty()) {
            Matcher m = JSON_ID_FIELD.matcher(trimmed);
            Set<String> seen = new LinkedHashSet<>();
            while (m.find()) {
                String k = m.group(1);
                String v = m.group(2) != null ? m.group(2) : m.group(3);
                String expr = "$." + k;
                if (v != null && seen.add(expr)) {
                    out.add(new SuggestedPath(expr, v, k, true));
                }
            }
        }
        out.sort(Comparator.comparing((SuggestedPath s) -> !s.prioritized()).thenComparing(SuggestedPath::expr));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void collectJsonSuggestions(Object node, String path, int depth, List<SuggestedPath> out) {
        if (node == null || depth > 5 || out.size() >= 32) {
            return;
        }
        if (node instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                String key = String.valueOf(e.getKey());
                Object val = e.getValue();
                String childPath = path + "." + key;
                if (val instanceof String || val instanceof Number) {
                    String s = String.valueOf(val);
                    if (!s.isBlank() && s.length() <= 64) {
                        String kl = key.toLowerCase(Locale.ROOT);
                        boolean isIdLike = kl.equals("id") || kl.endsWith("id") || kl.endsWith("_id")
                                || kl.contains("uuid") || kl.contains("code") || kl.contains("token") || kl.contains("key");
                        if (isIdLike || depth <= 1) {
                            out.add(new SuggestedPath(childPath, s, key, isIdLike));
                        }
                    }
                } else {
                    collectJsonSuggestions(val, childPath, depth + 1, out);
                }
            }
        } else if (node instanceof List<?> list && !list.isEmpty()) {
            collectJsonSuggestions(list.get(0), path + "[0]", depth + 1, out);
        }
    }

    /**
     * Trích xuất giá trị từ HTTP Response theo biểu thức đơn giản:
     * {@code $.data.id}, {@code $.items[0].id}, {@code header:Location}, hoặc {@code regex:...}.
     */
    public static String extractByExpr(byte[] response, String expr) {
        if (response == null || response.length == 0 || expr == null || expr.isBlank()) {
            return null;
        }
        String e = expr.trim();
        if (e.toLowerCase(Locale.ROOT).startsWith("header:")) {
            String headerName = e.substring(7).trim();
            String hval = HttpBytes.header(response, headerName);
            if (hval == null || hval.isBlank()) {
                return null;
            }
            List<String> ids = extractPathIds(hval.trim());
            return ids.isEmpty() ? hval.trim() : ids.get(ids.size() - 1);
        }
        byte[] body = bodyBytes(response);
        if (body.length == 0) {
            return null;
        }
        String bodyStr = new String(body, StandardCharsets.UTF_8);
        if (e.toLowerCase(Locale.ROOT).startsWith("regex:")) {
            try {
                Matcher m = Pattern.compile(e.substring(6).trim()).matcher(bodyStr);
                if (m.find()) {
                    return m.groupCount() >= 1 ? m.group(1) : m.group(0);
                }
            } catch (RuntimeException ignored) {
                return null;
            }
            return null;
        }
        // Simple JSONPath: $.a.b[0].id
        try {
            Object cur = Json.parse(bodyStr.trim());
            String path = e.startsWith("$.") ? e.substring(2) : (e.startsWith("$") ? e.substring(1) : e);
            for (String seg : path.split("\\.")) {
                if (seg.isEmpty() || cur == null) {
                    continue;
                }
                int br = seg.indexOf('[');
                if (br >= 0 && seg.endsWith("]")) {
                    String key = seg.substring(0, br);
                    int idx = Integer.parseInt(seg.substring(br + 1, seg.length() - 1));
                    if (!key.isEmpty() && cur instanceof Map<?, ?> m) {
                        cur = m.get(key);
                    }
                    if (cur instanceof List<?> list && idx >= 0 && idx < list.size()) {
                        cur = list.get(idx);
                    } else {
                        return null;
                    }
                } else if (cur instanceof Map<?, ?> m) {
                    cur = m.get(seg);
                } else {
                    return null;
                }
            }
            return cur == null ? null : String.valueOf(cur);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /**
     * Thay ID chọn lọc theo từng vị trí (Path / Query / Body / Header) và trả về bản xem trước trực quan.
     */
    public static SwapPreview previewSwap(byte[] rawRequest, String oldId, String newId,
                                          boolean swapPath, boolean swapQuery, boolean swapBody, boolean swapHeader) {
        if (rawRequest == null || rawRequest.length == 0) {
            return new SwapPreview("", "", "", "", 0, List.of());
        }
        String beforeHead = headerText(rawRequest);
        String[] beforeLines = beforeHead.split("\r?\n");
        String beforeRl = beforeLines.length > 0 ? beforeLines[0] : "";
        String beforeBody = new String(bodyBytes(rawRequest), StandardCharsets.UTF_8);

        if (oldId == null || oldId.isEmpty() || newId == null || newId.isEmpty()) {
            return new SwapPreview(beforeRl, beforeRl, snippet(beforeBody), snippet(beforeBody), 0, List.of());
        }

        List<String> locs = new ArrayList<>();
        int count = 0;
        String[] lines = Arrays.copyOf(beforeLines, beforeLines.length);
        String escaped = Pattern.quote(oldId);

        if (lines.length > 0) {
            String[] rl = lines[0].split(" ", 3);
            if (rl.length >= 2) {
                String fullTarget = rl[1];
                int q = fullTarget.indexOf('?');
                String pathPart = q >= 0 ? fullTarget.substring(0, q) : fullTarget;
                String queryPart = q >= 0 ? fullTarget.substring(q) : "";

                if (swapPath) {
                    String np = pathPart.replaceAll("(?<=/)" + escaped + "(?=/|$)", Matcher.quoteReplacement(newId));
                    if (!np.equals(pathPart)) {
                        pathPart = np;
                        count++;
                        locs.add("URL Path");
                    }
                }
                if (swapQuery && !queryPart.isEmpty()) {
                    String nq = queryPart.replaceAll("(?<==)" + escaped + "(?=&|$)", Matcher.quoteReplacement(newId));
                    if (!nq.equals(queryPart)) {
                        queryPart = nq;
                        count++;
                        locs.add("Query");
                    }
                }
                rl[1] = pathPart + queryPart;
                lines[0] = String.join(" ", rl);
            }
        }
        if (swapHeader) {
            for (int i = 1; i < lines.length; i++) {
                String nl = lines[i].replaceAll("(?<=[:/\\s=])" + escaped + "(?=$|[/\\s;&,])", Matcher.quoteReplacement(newId));
                if (!nl.equals(lines[i])) {
                    lines[i] = nl;
                    count++;
                    if (!locs.contains("Header")) {
                        locs.add("Header");
                    }
                }
            }
        }
        String afterBody = beforeBody;
        if (swapBody && !beforeBody.isEmpty()) {
            String ub = beforeBody.replaceAll(
                    "(\"[a-zA-Z0-9_]*(?:id|Id|ID|uuid|code)\"\\s*:\\s*\")" + escaped + "(\")",
                    "$1" + Matcher.quoteReplacement(newId) + "$2");
            ub = ub.replaceAll(
                    "(\"[a-zA-Z0-9_]*(?:id|Id|ID|uuid|code)\"\\s*:\\s*)" + escaped + "(?=\\s*[,}\\]])",
                    "$1" + Matcher.quoteReplacement(newId));
            ub = ub.replaceAll(
                    "(?<=^|[?&])([a-zA-Z0-9_]*(?:id|Id|ID|uuid|code)=)" + escaped + "(?=&|$)",
                    "$1" + Matcher.quoteReplacement(newId));
            if (!ub.equals(beforeBody)) {
                afterBody = ub;
                count++;
                locs.add("Body");
            }
        }
        String afterRl = lines.length > 0 ? lines[0] : "";
        return new SwapPreview(beforeRl, afterRl, snippet(beforeBody), snippet(afterBody), count, locs);
    }

    private static String snippet(String s) {
        if (s == null || s.isBlank()) {
            return "(Không có body)";
        }
        String flat = s.replace('\r', ' ').replace('\n', ' ').trim();
        return flat.length() > 140 ? flat.substring(0, 140) + "..." : flat;
    }
}
