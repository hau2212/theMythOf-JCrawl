package themythofcrawl.carry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.server.NameStyle;
import themythofcrawl.store.Machine;

/**
 * V_16.13 (P4): the settings that belong to the work and not to the computer, in {@code cau-hinh-may.json} of the project
 * folder. Only the parts named in {@link Part} are ever read, so the token of the tracking server, the Elastic password and the
 * Google Sheet link cannot get into the file. The login tokens of the roles are left out unless the user asked for them.
 */
public final class SharedSettings {
    public static final String FILE = "cau-hinh-may.json";

    public enum Part {
        ROLES("roles", "Vai trò"),
        FILTERS("filters", "Bộ lọc bắt request"),
        SENDING("sending", "Tốc độ và cách gửi"),
        BLOCKING("blocking", "Chặn request"),
        NODE_TYPES("node_types", "Loại nhánh"),
        TAGS("tags", "Tag"),
        PLACEHOLDERS("placeholders", "Placeholder trong đường dẫn"),
        NAMES("names", "Kiểu tên và kiểu chép");

        public final String key;
        public final String title;

        Part(String key, String title) {
            this.key = key;
            this.title = title;
        }
    }

    /** One part as one computer had it. */
    public record Piece(String machineId, String machine, long at, Map<String, Object> data) {
    }

    /** One thing that is not the same: its name, how it is there, how it is here ("" = not there). */
    public record Line(String what, String there, String here) {
    }

    /** One part that differs. {@code there} is what would be taken. */
    public record Difference(Part part, Piece there, List<Line> lines) {
    }

    private static final Map<String, String> FILTER_KEYS = names(
            "in_scope_only", "Chỉ bắt trong Scope của Burp",
            "ignore_static", "Bỏ qua file tĩnh",
            "static_ext", "Đuôi file tĩnh",
            "api_regex_enabled", "Lọc theo mẫu API",
            "api_regex", "Mẫu API",
            "ignore_options_head", "Bỏ qua OPTIONS, HEAD",
            "dedup", "Gộp API trùng",
            "dedup_normalize_ids", "Coi ID trong đường dẫn là một",
            "dedup_per_feature", "Gộp trùng riêng từng nhánh",
            "confirm_new_apis", "Hỏi vị trí khi có API mới",
            "restore_known_place", "Trả API về vị trí đã xếp",
            "dup_new_place", "Báo khi API trùng ở chỗ mới",
            "refresh_policy", "API làm mới trang",
            "auto_detect_refresh", "Tự nhận API làm mới trang",
            "target_only", "Chỉ bắt API có trong Excel",
            "target_use_position", "Xếp nhánh theo Excel",
            "target_allow_prefix", "Khớp Excel theo phần đầu đường dẫn",
            "target_ids_as_params", "Khớp ID với tham số trong Excel",
            "target_query_mode", "Khớp phần sau dấu hỏi");
    private static final Map<String, String> SENDING_KEYS = names(
            "send_profile", "Tốc độ gửi",
            "send_delay_ms", "Nghỉ giữa hai lần gửi (ms)",
            "send_jitter_pct", "Dao động thời gian nghỉ (%)",
            "host_concurrency", "Số request cùng lúc mỗi host",
            "max_retries", "Số lần thử lại",
            "threads", "Số luồng gửi",
            "quiet_send", "Gửi riêng (Logger++ không thấy)",
            "held_forward_via_proxy", "Request giữ lại: đi tiếp qua Proxy",
            "held_push_direct", "Request giữ lại: gửi thẳng",
            "held_wait_minutes", "Chờ duyệt tối đa (phút)");
    private static final Map<String, String> BLOCK_KEYS = names(
            "action_mode", "Cách xử lý request ghi, xóa",
            "lock_2xx_strategy", "Cách giữ kết quả 200",
            "hold_action_at_proxy", "Giữ mọi request ghi, xóa ở Proxy",
            "gate_burp_scope", "Chỉ chặn trong Scope của Burp",
            "gate_hosts", "Chỉ chặn các host",
            "gate_exclude", "Không chặn các host",
            "gate_paths", "Chỉ chặn các đường dẫn",
            "gate_excel_only", "Chỉ chặn API có trong Excel");
    private static final Map<String, String> NAME_KEYS = names(
            "copy_format", "Kiểu chép",
            "copy_stt_fallback", "STT khi không có trong Excel",
            "excel_position_copy_format", "Chép theo vị trí trong Excel",
            "number_roles_in_tab", "Đánh số vai trò trong tên tab Repeater",
            "include_feature_in_tab", "Thêm nhánh vào tên tab Repeater");

    private static final Pattern LOGIN_NAME = Pattern.compile("(?i)auth|token|cookie|session|jwt|csrf|xsrf|secret|credential|passw|api-?key|(^|[-_])sid($|[-_])");
    private static final Pattern LOGIN_VALUE = Pattern.compile("(?i)^(bearer|basic|token|digest)\\s+\\S.*|.*eyJ[A-Za-z0-9_-]{8,}.*|[A-Za-z0-9+/_=.~-]{32,}");

    private final EnumMap<Part, Piece> parts = new EnumMap<>(Part.class);

    private static Map<String, String> names(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    public Piece get(Part p) {
        return parts.get(p);
    }

    public Set<Part> parts() {
        return parts.keySet();
    }

    public void put(Part p, Piece piece) {
        parts.put(p, piece);
    }

    // ------------------------------------------------------------------ this computer
    /** Is this rule a login: its value then stays on this computer unless the user says otherwise. */
    public static boolean login(HeaderRule r) {
        return !r.mode().removes() && (r.mode().cookie() || LOGIN_NAME.matcher(r.name()).find() || LOGIN_VALUE.matcher(r.value()).matches());
    }

    private static Map<String, Object> role(Role r, boolean tokens) {
        Map<String, Object> m = r.toMap();
        List<Object> hs = new ArrayList<>();
        for (HeaderRule h : r.rules()) {
            Map<String, Object> x = h.toMap();
            if (!tokens && login(h)) {
                x.put("value", "");
                x.put("login", true);
            }
            hs.add(x);
        }
        m.put("headers", hs);
        return m;
    }

    /** @param names where the naming styles are kept (Burp project or Burp itself); null = left out */
    public static SharedSettings of(Engine e, Prefs names, Machine me, boolean tokens) {
        SharedSettings s = new SharedSettings();
        long now = System.currentTimeMillis();
        Map<String, Object> cfg = e.config().toMap();
        Map<String, Object> roles = new LinkedHashMap<>();
        roles.put("tokens", tokens);
        roles.put("roles", new ArrayList<Object>(e.roles().all().stream().map(r -> role(r, tokens)).toList()));
        roles.put("crawl", role(e.originalProfile(), tokens));
        roles.put("crawling_as", Text.nz(e.crawlRoleOverride()));
        roles.put("expected", Json.parse(e.expectedAccess().toJson()));
        s.put(Part.ROLES, new Piece(me.id(), me.name(), now, roles));
        s.put(Part.FILTERS, new Piece(me.id(), me.name(), now, only(cfg, FILTER_KEYS)));
        s.put(Part.SENDING, new Piece(me.id(), me.name(), now, only(cfg, SENDING_KEYS)));
        Map<String, Object> block = only(cfg, BLOCK_KEYS);
        block.put("policies", Json.parse(e.actionPolicyLedger().toJson()));
        block.put("rules", Json.list(Json.parseObject(e.actionEngine().interceptRulesToJson()), "rules"));
        s.put(Part.BLOCKING, new Piece(me.id(), me.name(), now, block));
        s.put(Part.NODE_TYPES, new Piece(me.id(), me.name(), now, Json.parseObject(e.nodeTypes().toJson())));
        s.put(Part.TAGS, new Piece(me.id(), me.name(), now, Json.parseObject(e.tagCatalog().toJson())));
        s.put(Part.PLACEHOLDERS, new Piece(me.id(), me.name(), now, Json.parseObject(e.placeholders().toJson())));
        Map<String, Object> n = only(cfg, NAME_KEYS);
        if (names != null) {
            String own = names.get(PREF_NAME_STYLES);
            n.put("styles", Text.blank(own) ? new ArrayList<>() : Json.parse(own));
            n.put("style", Text.blank(names.get(PREF_NAME_STYLE)) ? NameStyle.JCRAWL : names.get(PREF_NAME_STYLE));
        }
        s.put(Part.NAMES, new Piece(me.id(), me.name(), now, n));
        return s;
    }

    public static final String PREF_NAME_STYLES = "tmoc.server.nameStyles";
    public static final String PREF_NAME_STYLE = "tmoc.server.nameStyle";

    private static Map<String, Object> only(Map<String, Object> cfg, Map<String, String> keys) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String k : keys.keySet()) {
            m.put(k, cfg.get(k));
        }
        return m;
    }

    // ------------------------------------------------------------------ the file
    public byte[] bytes() {
        Map<String, Object> ps = new LinkedHashMap<>();
        parts.forEach((p, x) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("by", x.machineId());
            m.put("by_name", x.machine());
            m.put("at", x.at());
            m.put("data", x.data());
            ps.put(p.key, m);
        });
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 1);
        root.put("parts", ps);
        return Json.pretty(root).getBytes(StandardCharsets.UTF_8);
    }

    /** Parts this version does not know, or that cannot be read, are left out. */
    public static SharedSettings from(byte[] data) {
        SharedSettings s = new SharedSettings();
        Map<String, Object> ps = Json.obj(Json.parseObject(new String(data, StandardCharsets.UTF_8)), "parts");
        for (Part p : Part.values()) {
            if (ps.get(p.key) instanceof Map<?, ?>) {
                Map<String, Object> m = Json.obj(ps, p.key);
                Map<String, Object> d = Json.obj(m, "data");
                if (!d.isEmpty()) {
                    s.put(p, new Piece(Json.str(m, "by", ""), Json.str(m, "by_name", ""), Json.num(m, "at", 0), d));
                }
            }
        }
        return s;
    }

    /** Null = there is none, or it cannot be read. */
    public static SharedSettings read(Path file) {
        try {
            return Files.isRegularFile(file) ? from(Files.readAllBytes(file)) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The same without the login tokens. */
    public SharedSettings withoutTokens() {
        SharedSettings s = new SharedSettings();
        parts.forEach((p, x) -> s.put(p, p != Part.ROLES ? x : new Piece(x.machineId(), x.machine(), x.at(), stripped(x.data()))));
        return s;
    }

    public boolean tokens() {
        Piece r = get(Part.ROLES);
        return r != null && Json.bool(r.data(), "tokens", false);
    }

    private static Map<String, Object> stripped(Map<String, Object> d) {
        Map<String, Object> m = new LinkedHashMap<>(d);
        List<Object> l = new ArrayList<>();
        for (Object o : Json.list(d, "roles")) {
            l.add(role(Role.fromMap(o, 0), false, Prints.map(o)));
        }
        m.put("roles", l);
        if (d.get("crawl") != null) {
            m.put("crawl", role(Role.fromMap(d.get("crawl"), 0), false, Prints.map(d.get("crawl"))));
        }
        m.put("tokens", false);
        return m;
    }

    /** A role that was stripped before keeps its mark. */
    private static Map<String, Object> role(Role r, boolean tokens, Map<String, Object> was) {
        Map<String, Object> m = role(r, tokens);
        List<Object> now = Json.list(m, "headers");
        List<Object> old = Json.list(was, "headers");
        for (int i = 0; i < now.size() && now.size() == old.size(); i++) {
            if (Json.bool(Prints.map(old.get(i)), "login", false)) {
                Prints.map(now.get(i)).put("login", true);
            }
        }
        return m;
    }

    // ------------------------------------------------------------------ comparing
    /** Named things of a part: name to a text that is equal when the thing is. */
    private static Map<String, String> named(Part p, Map<String, Object> d, boolean tokens) {
        Map<String, String> m = new LinkedHashMap<>();
        switch (p) {
            case ROLES -> {
                for (Object o : Json.list(d, "roles")) {
                    Map<String, Object> r = Prints.map(o);
                    m.put(Json.str(r, "name", ""), rules(r, tokens));
                }
                String crawl = rules(Json.obj(d, "crawl"), tokens);
                if (!crawl.isEmpty()) {
                    m.put(Role.ORIGINAL_LABEL, crawl);
                }
                for (Object o : Json.list(d, "expected")) {
                    Map<String, Object> r = Prints.map(o);
                    m.put("Nhánh " + Json.str(r, "branch", "") + " chỉ dành cho", String.join(", ", Json.list(r, "roles").stream().map(String::valueOf).sorted().toList()));
                }
            }
            case BLOCKING -> {
                for (Object o : Json.list(d, "policies")) {
                    Map<String, Object> r = new LinkedHashMap<>(Prints.map(o));
                    boolean on = Json.bool(r, "enabled", true);
                    COUNTERS.forEach(r::remove);
                    m.put(unique(m, "Luật: " + Json.str(r, "name", "")), (on ? "đang bật" : "đang tắt") + HIDDEN + canon(r));
                }
                for (Object o : Json.list(d, "rules")) {
                    Map<String, Object> r = new LinkedHashMap<>(Prints.map(o));
                    COUNTERS.forEach(r::remove);
                    m.put(unique(m, "Luật cũ: " + Json.str(r, "name", "")), "có" + HIDDEN + canon(r));
                }
            }
            case NODE_TYPES -> list(m, Json.list(d, "types"), "label", "id");
            case TAGS -> list(m, Json.list(d, "tags"), "label", "id");
            case PLACEHOLDERS -> list(m, Json.list(d, "placeholders"), "name", "name");
            case NAMES -> list(m, Json.list(d, "styles"), "label", "id");
            default -> { }
        }
        return m;
    }

    /** What changes by itself while working. */
    private static final Set<String> COUNTERS = Set.of("hit_count", "last_hit_at", "last_hit_summary", "updated_at", "created_at", "priority");
    /** After this mark comes what is compared but not shown. */
    private static final String HIDDEN = "\u0000";

    private static String unique(Map<String, String> m, String name) {
        String n = name;
        for (int i = 2; m.containsKey(n); i++) {
            n = name + " (" + i + ")";
        }
        return n;
    }

    private static void list(Map<String, String> m, List<Object> l, String label, String id) {
        for (Object o : l) {
            Map<String, Object> r = Prints.map(o);
            m.put(unique(m, Json.str(r, label, Json.str(r, id, ""))), "có" + HIDDEN + canon(r));
        }
    }

    private static String rules(Map<String, Object> role, boolean tokens) {
        List<String> out = new ArrayList<>();
        for (Object o : Json.list(role, "headers")) {
            Map<String, Object> h = Prints.map(o);
            HeaderRule r = HeaderRule.of(h.get("name"), h.get("value"), h.get("mode"));
            if (r == null) {
                continue;
            }
            boolean login = Json.bool(h, "login", false) || login(r);
            out.add(r.mode().label() + " " + r.name() + (r.mode().removes() ? "" : login ? (tokens ? HIDDEN + r.value() + HIDDEN : "") : " = " + Text.nz(r.value())));
        }
        return String.join(", ", out);
    }

    private static String canon(Map<String, Object> m) {
        return Json.write(sorted(m));
    }

    private static Object sorted(Object o) {
        if (o instanceof Map<?, ?> m) {
            Map<String, Object> t = new TreeMap<>();
            m.forEach((k, v) -> t.put(String.valueOf(k), sorted(v)));
            return t;
        }
        if (o instanceof List<?> l) {
            return new ArrayList<Object>(l.stream().map(SharedSettings::sorted).toList());
        }
        return o instanceof Number n ? (Object) String.valueOf(n.doubleValue()) : o;
    }

    private static Map<String, String> single(Part p) {
        return switch (p) {
            case FILTERS -> FILTER_KEYS;
            case SENDING -> SENDING_KEYS;
            case BLOCKING -> BLOCK_KEYS;
            case NAMES -> NAME_KEYS;
            default -> Map.of();
        };
    }

    private static String shown(String v) {
        String s = v.replaceAll(HIDDEN + "[^" + HIDDEN + "]*" + HIDDEN, "");
        int i = s.indexOf(HIDDEN);
        return i < 0 ? s : s.substring(0, i);
    }

    private static String value(String key, Object v) {
        if (v instanceof Boolean b) {
            return b ? "bật" : "tắt";
        }
        String s = Text.nz(v);
        try {
            switch (key) {
                case "action_mode" -> s = ActionEngine.ActionMode.valueOf(s).shortTitle();
                case "send_profile" -> s = Config.SendProfile.valueOf(s).label;
                case "refresh_policy" -> s = Config.RefreshPolicy.valueOf(s).label;
                case "lock_2xx_strategy" -> s = ActionEngine.Lock2xxStrategy.valueOf(s).label;
                default -> { }
            }
        } catch (RuntimeException e) {
            // an unknown value is shown as it is
        }
        return s.isBlank() ? "(trống)" : s;
    }

    /** What of {@code there} is not the same here. Compared without login tokens when {@code there} has none. */
    public static List<Difference> compare(SharedSettings there, SharedSettings here) {
        List<Difference> out = new ArrayList<>();
        for (Part p : there.parts()) {
            Piece a = there.get(p);
            Piece b = here.get(p);
            if (b == null) {
                continue;
            }
            List<Line> lines = lines(p, a.data(), b.data());
            if (!lines.isEmpty()) {
                out.add(new Difference(p, a, lines));
            }
        }
        return out;
    }

    private static List<Line> lines(Part p, Map<String, Object> a, Map<String, Object> b) {
        List<Line> lines = new ArrayList<>();
        for (Map.Entry<String, String> k : single(p).entrySet()) {
            if (a.containsKey(k.getKey()) && !Objects.equals(sorted(a.get(k.getKey())), sorted(b.get(k.getKey())))) {
                lines.add(new Line(k.getValue(), value(k.getKey(), a.get(k.getKey())), value(k.getKey(), b.get(k.getKey()))));
            }
        }
        if (p == Part.NAMES && a.containsKey("style") && !Objects.equals(a.get("style"), b.get("style"))) {
            lines.add(new Line("Kiểu tên khi đẩy", style(a), style(b)));
        }
        boolean tokens = p == Part.ROLES && Json.bool(a, "tokens", false);
        Map<String, String> x = named(p, a, tokens);
        Map<String, String> y = named(p, b, tokens);
        Set<String> all = new LinkedHashSet<>(x.keySet());
        all.addAll(y.keySet());
        for (String n : all) {
            String s = x.get(n);
            String t = y.get(n);
            if (Objects.equals(s, t)) {
                continue;
            }
            String l = s == null ? "" : Text.blank(shown(s)) ? "có" : shown(s);
            String r = t == null ? "" : Text.blank(shown(t)) ? "có" : shown(t);
            if (l.equals(r)) {
                l += p == Part.ROLES ? " (token khác)" : " (nội dung khác)";
            }
            lines.add(new Line(n, l, r));
        }
        if (p == Part.ROLES && lines.isEmpty() && !new ArrayList<>(x.keySet()).equals(new ArrayList<>(y.keySet()))) {
            lines.add(new Line("Thứ tự vai trò", String.join(", ", x.keySet()), String.join(", ", y.keySet())));
        }
        return lines;
    }

    private static String style(Map<String, Object> d) {
        String id = Json.str(d, "style", "");
        List<NameStyle> all = NameStyle.load(Json.write(d.get("styles") == null ? List.of() : d.get("styles")));
        NameStyle s = NameStyle.byId(all, id);
        return s == null ? id : s.label();
    }

    /** Equal for two pieces no difference would be shown for: what the user has decided about is remembered by it. */
    public static String print(Part p, Piece x) {
        StringBuilder sb = new StringBuilder();
        for (String k : single(p).keySet()) {
            sb.append(k).append('=').append(sorted(x.data().get(k))).append('\n');
        }
        sb.append(Text.nz(x.data().get("style"))).append('\n');
        named(p, x.data(), p == Part.ROLES && Json.bool(x.data(), "tokens", false)).forEach((n, v) -> sb.append(n).append('=').append(v).append('\n'));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8)), 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ taking over
    /** What was taken over. {@code login}: roles that were turned off, their login has to be typed in on this computer. */
    public record Applied(List<Part> parts, List<String> login) {
    }

    /**
     * Takes these parts over. Nothing of this computer is deleted: a role that only exists here is kept but not sent any more, and
     * types, tags, placeholders and block rules that only exist here stay.
     *
     * @param gids numbers of the APIs there to the numbers here; null = the same numbers
     */
    public static Applied apply(SharedSettings from, Set<Part> which, Engine e, Prefs names, Map<Integer, Integer> gids) {
        List<Part> done = new ArrayList<>();
        List<String> login = new ArrayList<>();
        Map<String, Object> cfg = e.config().toMap();
        boolean config = false;
        ActionEngine.ActionMode mode = e.config().actionMode;
        for (Part p : Part.values()) {
            Piece x = from.get(p);
            if (x == null || !which.contains(p)) {
                continue;
            }
            Map<String, Object> d = x.data();
            for (String k : single(p).keySet()) {
                if (d.get(k) != null) {
                    cfg.put(k, d.get(k));
                    config = true;
                }
            }
            switch (p) {
                case ROLES -> roles(d, e, login);
                case BLOCKING -> {
                    e.actionPolicyLedger().loadJson(Json.write(union(numbered(Json.list(d, "policies"), gids),
                            list(Json.parse(e.actionPolicyLedger().toJson())), "id")));
                    e.actionEngine().loadInterceptRulesJson(Json.write(Map.of("rules", union(Json.list(d, "rules"),
                            Json.list(Json.parseObject(e.actionEngine().interceptRulesToJson()), "rules"), "id"))));
                }
                case NODE_TYPES -> {
                    e.nodeTypes().loadJson(Json.write(joined(d, Json.parseObject(e.nodeTypes().toJson()), "types", "id")));
                    e.saveNodeTypes();
                }
                case TAGS -> {
                    e.tagCatalog().loadJson(Json.write(joined(d, Json.parseObject(e.tagCatalog().toJson()), "tags", "id")));
                    e.saveTagCatalog();
                }
                case PLACEHOLDERS -> {
                    e.placeholders().loadJson(Json.write(joined(d, Json.parseObject(e.placeholders().toJson()), "placeholders", "name")));
                    e.savePlaceholders();
                }
                case NAMES -> {
                    if (names != null && d.containsKey("styles")) {
                        List<Object> mine = Text.blank(names.get(PREF_NAME_STYLES)) ? List.of() : list(Json.parse(names.get(PREF_NAME_STYLES)));
                        names.set(PREF_NAME_STYLES, Json.write(union(Json.list(d, "styles"), mine, "id")));
                        names.set(PREF_NAME_STYLE, Json.str(d, "style", NameStyle.JCRAWL));
                    }
                }
                default -> { }
            }
            done.add(p);
        }
        if (config) {
            Config next = Config.fromMap(cfg);
            e.applyConfig(next);
            if (next.actionMode != mode) {                   // not applyQuickActionMode: turning off throws the block rules away
                boolean wait = next.actionMode == ActionEngine.ActionMode.INTERCEPT_WAIT;
                e.actionEngine().setInterceptWaitEnabled(wait);
                if (wait) {
                    e.actionEngine().setInterceptWaitAllScope(true);
                }
            }
        }
        if (done.contains(Part.BLOCKING)) {
            e.saveInterceptRules();
            e.saveActionPolicies();
        }
        return new Applied(done, login);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        return o instanceof List<?> l ? (List<Object>) l : List.of();
    }

    /** The login rules of a role whose value was left out. */
    private static Set<HeaderRule> without(Object role) {
        Set<HeaderRule> out = new LinkedHashSet<>();
        for (Object o : Json.list(Prints.map(role), "headers")) {
            Map<String, Object> m = Prints.map(o);
            HeaderRule h = HeaderRule.of(m.get("name"), m.get("value"), m.get("mode"));
            if (h != null && h.value().isBlank() && !h.mode().removes() && (Json.bool(m, "login", false) || login(h))) {
                out.add(h);
            }
        }
        return out;
    }

    private static void roles(Map<String, Object> d, Engine e, List<String> login) {
        Map<String, Role> mine = new LinkedHashMap<>();
        e.roles().all().forEach(r -> mine.put(r.name(), r));
        List<Role> out = new ArrayList<>();
        int i = 0;
        for (Object o : Json.list(d, "roles")) {
            Role r = Role.fromMap(o, i++);
            Role here = mine.remove(r.name());
            List<HeaderRule> rules = new ArrayList<>();
            boolean missing = false;
            Set<HeaderRule> without = without(o);
            for (HeaderRule h : r.rules()) {
                HeaderRule keep = h;
                if (without.contains(h)) {
                    keep = here == null ? null : here.rules().stream().filter(q -> q.name().equalsIgnoreCase(h.name()) && q.mode() == h.mode()
                            && !q.value().isBlank()).findFirst().orElse(null);
                    missing |= keep == null;
                }
                rules.add(keep == null ? h : keep);
            }
            boolean on = here == null ? r.enabled() : here.enabled();
            if (missing && r.enabled()) {
                login.add(r.name());
            }
            out.add(new Role(r.name(), on && !missing, rules, r.tier()));
        }
        mine.values().forEach(r -> out.add(r.withEnabled(false)));
        e.roles().setAll(out);
        e.saveRoles();
        if (d.get("crawl") != null) {
            Role c = Role.fromMap(d.get("crawl"), 0);
            List<HeaderRule> rules = new ArrayList<>();
            Set<HeaderRule> without = without(d.get("crawl"));
            for (HeaderRule h : c.rules()) {
                if (!without.contains(h)) {
                    rules.add(h);
                } else {                                     // an empty value here would be written into every captured API
                    e.originalProfile().rules().stream().filter(q -> q.name().equalsIgnoreCase(h.name()) && q.mode() == h.mode()).findFirst()
                            .ifPresent(rules::add);
                }
            }
            e.saveOriginalProfile(c.withRules(rules));
        }
        if (d.containsKey("crawling_as") && !Objects.equals(Text.nz(e.crawlRoleOverride()), Json.str(d, "crawling_as", ""))) {
            e.setCrawlRoleOverride(Json.str(d, "crawling_as", ""));
        }
        if (d.containsKey("expected")) {
            e.expectedAccess().loadJson(Json.write(union(Json.list(d, "expected"), list(Json.parse(e.expectedAccess().toJson())), "branch")));
            e.saveExpectedAccess();
        }
    }

    /** Rules made for one API follow it to its number here; one whose API is not here goes by its path only. */
    private static List<Object> numbered(List<Object> policies, Map<Integer, Integer> gids) {
        if (gids == null) {
            return policies;
        }
        List<Object> out = new ArrayList<>();
        for (Object o : policies) {
            Map<String, Object> m = new LinkedHashMap<>(Prints.map(o));
            for (String k : List.of("target_api_gid", "producer_gid")) {
                if (m.get(k) instanceof Number n) {
                    Integer to = gids.get(n.intValue());
                    if (to == null) {
                        m.remove(k);
                    } else {
                        m.put(k, (long) to);
                    }
                }
            }
            out.add(m);
        }
        return out;
    }

    private static List<Object> union(List<Object> first, List<Object> second, String id) {
        List<Object> out = new ArrayList<>(first);
        Set<String> ids = new LinkedHashSet<>();
        first.forEach(o -> ids.add(Json.str(Prints.map(o), id, "").toLowerCase(java.util.Locale.ROOT)));
        for (Object o : second) {
            if (ids.add(Json.str(Prints.map(o), id, "").toLowerCase(java.util.Locale.ROOT))) {
                out.add(o);
            }
        }
        return out;
    }

    private static Map<String, Object> joined(Map<String, Object> first, Map<String, Object> second, String list, String id) {
        Map<String, Object> m = new LinkedHashMap<>(first);
        m.put(list, union(Json.list(first, list), Json.list(second, list), id));
        return m;
    }

    // ------------------------------------------------------------------ the project folder
    private static final String PREF_DECIDED = "tmoc.settings.decided";

    /** What the project folder holds for another computer's settings: what differs and was not decided yet. */
    public static List<Difference> open(Path project, SharedSettings here, Machine me, Prefs prefs) {
        SharedSettings there = read(project.resolve(FILE));
        if (there == null) {
            return List.of();
        }
        List<Difference> out = new ArrayList<>();
        for (Difference d : compare(there, here)) {
            if (!d.there().machineId().equals(me.id()) && !decided(prefs, project, d)) {
                out.add(d);
            }
        }
        return out;
    }

    public static boolean decided(Prefs prefs, Path project, Difference d) {
        return print(d.part(), d.there()).equals(Json.str(Json.obj(decisions(prefs), at(project)), d.part().key, ""));
    }

    public static void decide(Prefs prefs, Path project, Difference d) {
        Map<String, Object> all = new LinkedHashMap<>(decisions(prefs));
        Map<String, Object> mine = new LinkedHashMap<>(Json.obj(all, at(project)));
        mine.put(d.part().key, print(d.part(), d.there()));
        all.remove(at(project));
        all.put(at(project), mine);                          // the newest last
        while (all.size() > 60) {
            all.remove(all.keySet().iterator().next());
        }
        prefs.set(PREF_DECIDED, Json.write(all));
    }

    private static Map<String, Object> decisions(Prefs prefs) {
        String raw = prefs == null ? null : prefs.get(PREF_DECIDED);
        try {
            return Text.blank(raw) ? Map.of() : Json.parseObject(raw);
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    private static String at(Path project) {
        return project.toAbsolutePath().normalize().toString();
    }

    /**
     * Writes the settings of this computer into the project folder. A part another computer wrote and the user has not decided
     * about stays as it is.
     *
     * @return whether the file was written
     */
    public static boolean save(Path project, SharedSettings here, Machine me, Prefs prefs) {
        Path f = project.resolve(FILE);
        SharedSettings there = read(f);
        if (there == null && Files.exists(f)) {
            return false;                                    // damaged, or of a newer version: not ours to overwrite
        }
        SharedSettings mine = here.withoutTokens();
        SharedSettings next = new SharedSettings();
        boolean write = there == null;
        Set<Part> waiting = new LinkedHashSet<>();
        open(project, mine, me, prefs).forEach(d -> waiting.add(d.part()));
        for (Part p : Part.values()) {
            Piece a = there == null ? null : there.get(p);
            Piece b = mine.get(p);
            boolean keep = a != null && (b == null || waiting.contains(p) || print(p, a).equals(print(p, b)));
            if (keep || b != null) {
                next.put(p, keep ? a : b);
                write |= !keep;
            }
        }
        if (write) {
            ProjectStore.write(f, next.bytes());
        }
        return write;
    }

    // ------------------------------------------------------------------ in a child
    private static final String AT_SPLIT = Clones.PARENT + "/" + FILE;

    /**
     * What the child changed since it was given its settings, for the file it gives back; null = nothing.
     *
     * @param open parts the user has not decided about yet: this computer's own settings, no work for the parent
     */
    public static byte[] changedSince(Path child, SharedSettings now, Set<Part> open) {
        SharedSettings was = read(child.resolve(AT_SPLIT));
        SharedSettings out = new SharedSettings();
        for (Part p : now.parts()) {
            Piece a = was == null ? null : was.get(p);
            if (a != null && !open.contains(p) && !print(p, a).equals(print(p, strip(p, now.get(p), a)))) {
                out.put(p, now.get(p));
            }
        }
        return out.parts.isEmpty() ? null : out.bytes();
    }

    private static Piece strip(Part p, Piece now, Piece was) {
        return p != Part.ROLES || Json.bool(was.data(), "tokens", false) ? now : new Piece(now.machineId(), now.machine(), now.at(), stripped(now.data()));
    }

    /** What both knew last; null = this child came without settings. */
    public static SharedSettings agreedOn(Path child) {
        return read(child.resolve(AT_SPLIT));
    }

    /** What the child has now is what both know. */
    public static void agreed(Path child, SharedSettings now) {
        ProjectStore.write(child.resolve(AT_SPLIT), now.withoutTokens().bytes());
    }
}
