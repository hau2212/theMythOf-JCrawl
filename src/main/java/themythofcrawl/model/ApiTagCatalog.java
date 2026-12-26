package themythofcrawl.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * The tags an API can have. An API holds the id, everything else is how it is shown. {@link #TAG_REFRESH} is always there: what the page calls
 * again by itself after an action is handled by it.
 */
public final class ApiTagCatalog {
    public static final String TAG_REFRESH = "REFRESH";
    public static final String TAG_INIT = "INIT";
    public static final String TAG_POLLING = "POLLING";
    public static final String TAG_ACTION_CORE = "ACTION-CORE";
    /** V_8.2: set automatically while an API has an open bug mark. */
    public static final String TAG_BUG = "BUG";
    /** V_10.4: an open question for the client / dev team, and a note. */
    public static final String TAG_QA = "Q&A";
    public static final String TAG_INFO = "INFO";

    public record TagDef(
            String id,
            String label,
            String colorKey,
            String description,
            boolean builtIn
    ) {
        public TagDef {
            id = normalizeId(id);
            label = Text.blank(label) ? id : label.trim();
            colorKey = Text.blank(colorKey) ? "info" : colorKey.trim().toLowerCase(Locale.ROOT);
            description = description == null ? "" : description.trim();
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("label", label);
            m.put("color_key", colorKey);
            m.put("description", description);
            m.put("built_in", builtIn);
            return m;
        }

        public static TagDef fromMap(Map<String, Object> m) {
            return new TagDef(
                    Json.str(m, "id", "TAG"),
                    Json.str(m, "label", "TAG"),
                    Json.str(m, "color_key", "info"),
                    Json.str(m, "description", ""),
                    Json.bool(m, "built_in", false)
            );
        }
    }

    private final Map<String, TagDef> tags = new LinkedHashMap<>();

    public ApiTagCatalog() {
        resetDefaults();
    }

    public static String normalizeId(String raw) {
        if (Text.blank(raw)) {
            return "TAG";
        }
        String s = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_-]", "-");
        return s.isEmpty() ? "TAG" : s;
    }

    public static List<TagDef> defaults() {
        return List.of(
                new TagDef(TAG_REFRESH, "Tải lại", "warn", "Trang tự gọi lại sau một thao tác, không phải API mới", true),
                new TagDef(TAG_INIT, "Khởi tạo", "info", "Gọi lúc mở trang để lấy cấu hình chung", true),
                new TagDef(TAG_POLLING, "Gọi định kỳ", "purple", "Trang gọi lại theo giờ: thông báo, kiểm tra trạng thái", true),
                new TagDef(TAG_ACTION_CORE, "Thao tác chính", "accent", "Thao tác quan trọng, xem phân quyền trước", true),
                new TagDef(TAG_BUG, "Có lỗi", "bad", "Đang có lỗi chưa xong ở trang Lỗi", true),
                new TagDef(TAG_QA, "Có câu hỏi", "info", "Có câu hỏi ở trang Hỏi đáp", true),
                new TagDef(TAG_INFO, "Có ghi chú", "muted", "Có ghi chú ở trang Hỏi đáp", true)
        );
    }

    /** Set and taken off by JCrawl itself, as an API has open bugs, questions or notes. */
    public static boolean automatic(String id) {
        String k = normalizeId(id);
        return k.equals(TAG_BUG) || k.equals(normalizeId(TAG_QA)) || k.equals(TAG_INFO);
    }

    /** V_16.21: what the built in ones were called and said until then; what somebody wrote himself stays. */
    private static final Map<String, String> WAS = Map.of(
            TAG_REFRESH, "API GET tự động tải lại dữ liệu sau mỗi hành động (POST/PUT/DELETE), tránh làm nhiễu danh sách API mới",
            TAG_INIT, "API khởi tạo / lấy cấu hình chung khi mở trang hoặc tải session",
            TAG_POLLING, "API chạy ngầm định kỳ (heartbeat, thông báo, kiểm tra trạng thái)",
            TAG_ACTION_CORE, "API hành động nghiệp vụ quan trọng cần ưu tiên rà soát phân quyền",
            TAG_BUG, "API đang có lỗi được đánh dấu (xem tab Lỗi)",
            "Q-A", "API có câu hỏi cần khách hàng / dev trả lời (Excel > Hỏi đáp)",
            TAG_INFO, "API có ghi chú cần lưu ý (Excel > Hỏi đáp)");

    private static TagDef today(TagDef t) {
        String was = WAS.get(t.id());
        if (was == null) {
            return t;
        }
        TagDef now = defaults().stream().filter(d -> d.id().equals(t.id())).findFirst().orElse(t);
        boolean name = t.label().equals(t.id()) || t.label().equals(TAG_QA), words = was.equals(t.description());
        return name || words ? new TagDef(t.id(), name ? now.label() : t.label(), t.colorKey(), words ? now.description() : t.description(), true) : t;
    }

    /** The id a new tag with this name gets: the one of the tag that is called so, else a free one. */
    public synchronized String idFor(String name) {
        String n = Text.nz(name).trim(), id = normalizeId(Text.fold(n));
        for (TagDef t : tags.values()) {
            if (t.label().equalsIgnoreCase(n) || t.id().equalsIgnoreCase(n)) {
                return t.id();
            }
        }
        String now = id;
        for (int i = 2; tags.containsKey(now); i++) {
            now = id + "-" + i;
        }
        return now;
    }

    /** All tags at once, in this order. */
    public synchronized void set(List<TagDef> all) {
        tags.clear();
        for (TagDef t : all) {
            tags.put(t.id(), t);
        }
        tags.computeIfAbsent(TAG_REFRESH, k -> defaults().get(0));
    }

    public synchronized void resetDefaults() {
        tags.clear();
        for (TagDef t : defaults()) {
            tags.put(t.id(), t);
        }
    }

    public synchronized List<TagDef> all() {
        return new ArrayList<>(tags.values());
    }

    public synchronized TagDef byId(String id) {
        if (Text.blank(id)) {
            return null;
        }
        return tags.get(normalizeId(id));
    }

    public synchronized void upsert(TagDef t) {
        if (t == null) {
            return;
        }
        tags.put(t.id(), t);
    }

    public synchronized boolean remove(String id) {
        if (Text.blank(id)) {
            return false;
        }
        String k = normalizeId(id);
        if (TAG_REFRESH.equals(k)) {
            return false;
        }
        return tags.remove(k) != null;
    }

    public synchronized String toJson() {
        List<Object> list = new ArrayList<>();
        for (TagDef t : tags.values()) {
            list.add(t.toMap());
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 1);
        root.put("tags", list);
        return Json.write(root);
    }

    @SuppressWarnings("unchecked")
    public synchronized void loadJson(String raw) {
        resetDefaults();
        if (Text.blank(raw)) {
            return;
        }
        try {
            Map<String, Object> root = Json.parseObject(raw);
            List<Object> list = Json.list(root, "tags");
            if (list.isEmpty()) {
                return;
            }
            tags.clear();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    TagDef t = TagDef.fromMap((Map<String, Object>) m);
                    tags.put(t.id(), today(t));
                }
            }
            if (!tags.containsKey(TAG_REFRESH)) {
                tags.put(TAG_REFRESH, defaults().get(0));
            }
        } catch (RuntimeException ignored) {
            resetDefaults();
        }
    }
}
