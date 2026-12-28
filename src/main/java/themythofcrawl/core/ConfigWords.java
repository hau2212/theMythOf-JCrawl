package themythofcrawl.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;

/**
 * V_16.21: what every setting of {@link Config} is called and what its values are called, by the key it is stored with. Read by the page Cài đặt, the
 * menu of the top bar, the comparison of two machines and the log, so that one setting has one name everywhere.
 */
public final class ConfigWords {
    public enum Kind { SWITCH, CHOICE, NUMBER, TEXT }

    /** One value that can be picked. {@code say}: what it does, in one short sentence. */
    public record Choice(String value, String label, String say) {
    }

    /** {@code hint}: what it does; {@code old}: other words somebody may look for it with; {@code least}, {@code most}, {@code unit}: of a number. */
    public record Word(String key, String name, Kind kind, String hint, String old, int least, int most, String unit, List<Choice> choices) {
        public Choice choice(Object value) {
            String v = String.valueOf(value);
            return choices.stream().filter(c -> c.value().equals(v)).findFirst().orElse(null);
        }
    }

    private static final Map<String, Word> WORDS = new LinkedHashMap<>();

    static {
        // --- what is captured
        flip("capture_enabled", "Bắt request", "Ghi mọi request API đi qua Proxy vào cây", "capture");
        flip("in_scope_only", "Chỉ bắt trong Target scope của Burp", "Tắt thì bắt cả host ngoài scope", "chỉ bắt API nằm trong scope");
        flip("ignore_static", "Bỏ qua file tĩnh", "Ảnh, css, js: theo đuôi file ở dòng dưới", "static");
        text("static_ext", "Đuôi của file tĩnh", "Cách nhau bằng dấu phẩy", "static css js png ảnh");
        flip("api_regex_enabled", "Chỉ bắt đường dẫn khớp mẫu", "Mẫu ở dòng dưới. Tắt thì bắt mọi đường dẫn", "regex URL path lọc");
        text("api_regex", "Mẫu của đường dẫn", "Viết bằng Regex, không tính phần sau dấu \"?\". Để trống thì bắt hết", "regex URL path lọc");
        flip("ignore_options_head", "Bỏ qua OPTIONS và HEAD", "Trình duyệt tự gửi để hỏi trước, không phải API", "CORS preflight");
        flip("auto_repeater", "Mở luôn trong Repeater", "Mỗi API vừa bắt có thêm một tab ở Repeater", "tab");
        // --- the same API again, and where a new one goes
        flip("dedup", "Mỗi API chỉ bắt một lần", "So theo Method, host và đường dẫn", "trùng lặp nhân bản endpoint gộp");
        flip("dedup_normalize_ids", "Số và UUID luôn là phần thay đổi", "/users/123 và /users/456 là một API, không cần hỏi", "id hex path trùng");
        flip("dedup_per_feature", "Tính trùng riêng từng nhánh", "Sang nhánh khác thì API đã có được bắt lại", "chống trùng");
        flip("confirm_new_apis", "Hỏi vị trí của API mới", "API mới màu xám cho tới khi bạn xác nhận vị trí", "xác nhận nhánh");
        flip("restore_known_place", "API đã xóa quay về chỗ cũ", "Khi bắt lại được đúng API đó", "giữ chỗ vị trí");
        flip("dup_new_place", "Gặp API trùng ở chỗ mới thì hỏi", "Có thêm một bản màu tím để chọn giữ hay ẩn", "bản #2 #3 giữ ẩn");
        flip("show_ghosts", "Hiện API đã xóa trong cây", "Chữ mờ, để biết chỗ đó từng có API gì", "giữ chỗ");
        pick("refresh_policy", "API tải lại sau hành động", "Trang tự gọi lại GET sau khi thêm, sửa, xóa", "refresh lam moi trang",
                "TAG_ONLY", "Chỉ gắn nhãn Tải lại", "Không đổi gì khác",
                "AUTO_SKIP_DUP", "Chỉ giữ bản gốc", "Nên dùng. Bỏ qua lần bắt lại ở nhánh khác",
                "AUTO_CLUSTER", "Gom vào một cụm", "Các API tải lại nằm chung một cụm trong nhánh",
                "AUTO_HIDE", "Ẩn lần bắt lại", "Vẫn lưu ở Cần xử lý");
        flip("auto_detect_refresh", "Tự nhận ra API tải lại", "GET xuất hiện trong 2,5 giây sau một hành động", "refresh goi y nhan");
        // --- the file of the client
        flip("target_only", "Chỉ bắt API có trong file", "Dùng file chuẩn thay cho mẫu của đường dẫn", "excel danh sách");
        flip("target_use_position", "Xếp nhánh theo cột POSITION", "Dòng nào có POSITION thì API vào đúng nhánh đó", "excel");
        flip("target_allow_prefix", "Đường dẫn thật có thể dài hơn ở đầu", "File ghi /users vẫn khớp /api/v1/users", "tiền tố excel path");
        flip("target_ids_as_params", "Số và UUID trong file là phần thay đổi", "File ghi /users/123 vẫn khớp /users/456", "tham số id hex excel");
        pick("target_query_mode", "Phần sau dấu \"?\" trong file", "", "query excel tham số",
                "ignore", "Bỏ qua", "Chỉ so đường dẫn",
                "names", "Phải có đủ tên", "Request phải có đúng các tên tham số của dòng đó",
                "values", "Phải đúng cả giá trị", "Cho web kiểu ?action=getUser");
        // --- sending
        flip("auto_send", "Tự gửi bằng các vai trò", "Bắt xong thì gửi tới site bằng mọi vai trò đang bật", "crawl gửi luôn");
        pick("send_profile", "Tốc độ gửi", "", "chế độ gửi 429 503 profile",
                "HUMAN", "Như người dùng thật", "Nên dùng, ít bị chặn nhất",
                "BALANCED", "Cân bằng", "Nhanh hơn, vẫn vừa phải",
                "FAST", "Nhanh", "Dễ bị site chặn (429)",
                "CUSTOM", "Tự chỉnh", "Theo các số bên dưới");
        number("send_delay_ms", "Nghỉ giữa hai request", 0, 60000, "ms", "1.000 ms là 1 giây", "khoảng nghỉ delay 429");
        number("send_jitter_pct", "Nghỉ dài ngắn khác nhau", 0, 100, "%", "Nghỉ dài hơn hoặc ngắn hơn chừng này", "dao động jitter");
        number("host_concurrency", "Gửi cùng lúc tới một host", 1, 16, "request", "1 là gửi lần lượt", "song song");
        number("max_retries", "Tự gửi lại khi gặp 429 hoặc 503", 0, 10, "lần", "0 là không gửi lại", "retry thử lại quá tải");
        number("threads", "Gửi cùng lúc tất cả", 1, 64, "request", "Cộng mọi host", "tổng luồng gửi thread");
        flip("auto_send_original", "Tự gửi cả tài khoản đang crawl", "Khi Gửi vai trò đang là Tự gửi", "original");
        flip("quiet_send", "Gửi riêng, không qua Burp", "Logger và Logger++ không thấy các request này", "quiet");
        // --- holding requests back
        flip("held_forward_via_proxy", "Trả request về Proxy (cách cũ)", "Tắt thì JCrawl tự gửi qua Burp, Logger++ thấy được", "chặn chờ duyệt gửi tới site");
        flip("held_push_direct", "Gửi xong thì đẩy lên server", "Đẩy đúng bản vừa gửi, không gửi lại lần nữa", "chặn chờ duyệt elastic logger++");
        number("held_wait_minutes", "Chờ duyệt tối đa", 1, 120, "phút", "Hết giờ thì không gửi, request nằm lại trên cây", "chặn giữ timeout");
        pick("action_mode", "Cách gửi lại", "Dùng cho POST, PUT, PATCH, DELETE khi bản ghi có thể đã bị xóa hoặc đã đổi", "chế độ thao tác đổi id tạo trước bằng chứng 200 gửi lại api có bản 200",
                Arrays.stream(Resend.values()).flatMap(r -> Stream.of(r.mode.name(), r.label, r.says)).toArray(String[]::new));
        flip("harvest_ids", "Tự lấy ID vào Kho ID", "Lấy ID từ response 2xx của API tạo và API danh sách, để có ID thay khi gửi lại", "kho id thu thap live id");
        flip("hold_action_at_proxy", "Giữ lại mọi API thao tác", "Khi crawl, site không bị đổi gì", "hold proxy POST PUT PATCH DELETE");
        flip("gate_burp_scope", "Chỉ chặn trong Target scope của Burp", "Scope đặt ở Target > Scope settings của Burp", "scope chan cong");
        text("gate_hosts", "Chỉ chặn các host này", "Cách nhau bằng dấu phẩy, dùng được *.shop.vn. Bỏ trống là mọi host", "danh sach host chan");
        text("gate_exclude", "Trừ ra", "Host, đường dẫn hoặc loại file, cách nhau bằng dấu phẩy. Các request này luôn đi thẳng", "khong chan bo qua ngoai tru host path file");
        text("gate_paths", "Chỉ chặn các đường dẫn này", "Cách nhau bằng dấu phẩy, /api/orders tính cả mọi đường dẫn ở dưới nó. Bỏ trống là mọi đường dẫn", "path chan");
        flip("gate_excel_only", "Chỉ chặn API có trong file chuẩn", "API không có trong file thì đi thẳng", "excel target chan");
        // --- copying, tabs in Repeater
        text("copy_format", "Mẫu khi chép", "Dùng được {stt} {path} {method} {endpoint} {url} {api}", "copy stt path dinh dang");
        pick("copy_stt_fallback", "API không có STT trong file", "", "copy so thu tu",
                "found", "Thứ tự tìm thấy", "Giống số trên cây",
                "none", "Không đánh số", "Chỉ chép đường dẫn",
                "counter", "Số tăng dần", "Mỗi lần chép thêm một: 1, 2, 3",
                "api", "Số của API", "Ví dụ 18 của API 18");
        number("copy_counter", "Số tăng dần tiếp theo", 1, Integer.MAX_VALUE, "", "", "bo dem stt copy");
        flip("excel_position_copy_format", "Ô POSITION trống thì ghi mẫu chép", "Khi xuất Excel", "copy");
        flip("number_roles_in_tab", "Thêm số thứ tự của vai trò", "01_admin, 02_user. Tên đã có số thì giữ nguyên", "repeater tab");
        flip("include_feature_in_tab", "Thêm mã của nhánh", "F01-G01 thay vì G01", "repeater tab");
        number("short_path_len", "Độ dài tối đa của đường dẫn", 8, 200, "ký tự", "Dài hơn thì rút gọn", "repeater tab path");
        // --- the tree
        pick("tree_spacing", "Khoảng cách dòng", "Cho danh sách nhánh và mọi bảng. Kéo tay từng số ở nút Hiển thị của trang Thu thập", "thoáng gọn khít cao dòng thụt",
                "COMPACT", "Khít", "", "NORMAL", "Vừa", "", "WIDE", "Thoáng", "", "CUSTOM", "Tự chỉnh", "Ba số bạn đã kéo");
        number("tree_row", "Cao mỗi dòng", TreeSpacing.ROW_LEAST, TreeSpacing.ROW_MOST, "px", "", "khoảng cách dòng");
        number("tree_indent", "Thụt mỗi cấp", TreeSpacing.INDENT_LEAST, TreeSpacing.INDENT_MOST, "px", "", "khoảng cách dòng");
        number("tree_gap", "Cách giữa các tên", TreeSpacing.GAP_LEAST, TreeSpacing.GAP_MOST, "px", "", "khoảng cách dòng");
        pick("tree_icons", "Icon của nhánh", "Ở mọi cây, bảng và hộp thoại", "kiểu icon nét ô màu chữ",
                "LINE", IconStyle.LINE.label, IconStyle.LINE.says, "TILE", IconStyle.TILE.label, IconStyle.TILE.says, "WORD", IconStyle.WORD.label, IconStyle.WORD.says);
        flip("tree_statics", "Gộp file tĩnh thành một dòng", "Ảnh, font, css, js trong một nhánh. Bấm vào dòng đó để mở", "gom css js font ảnh");
        pick("tree_color_style", "Màu của nhánh", "Mỗi cụm chức năng một màu", "tô màu nhánh",
                "OFF", BranchColors.Style.OFF.label, "", "RAIL", BranchColors.Style.RAIL.label, "", "RAIL_TINT", BranchColors.Style.RAIL_TINT.label, "");
        pick("tree_branch_color", "Màu lấy theo", "", "tô màu nhánh",
                "CLUSTER", "Cụm chức năng", "Mỗi cụm một màu",
                "ICON", "Icon của nhánh", "Nhánh cùng loại thì cùng màu",
                "CUSTOM", "Màu tôi chọn", "Chuột phải vào nhánh, chọn Màu nhánh");
        pick("tree_cluster_level", "Cụm chức năng nằm ở", "Mỗi nhánh ở cấp này có một màu riêng", "cấp màu nhánh",
                "1", "Nhánh trên cùng", "", "2", "Ngay dưới nhánh trên cùng", "", "3", "Cấp 3", "", "4", "Cấp 4", "");
        pick("tree_work_mode", "Nhánh không chọn", "Khi đang chọn một nhánh hoặc một API", "xám mờ ẩn tập trung phần còn lại",
                "DIM", "Làm xám", "", "NONE", "Để nguyên", "");
        flip("tree_chains", "Gộp nhánh chỉ có một con", "Ở hộp chọn nhánh: viết A > B > C trên một dòng, đường dẫn thật không đổi", "chung một dòng cây");
        flip("tree_api_row", "Gom API của nhánh vào một dòng", "Khi nhánh đó còn có nhánh con", "dòng riêng cây");
        flip("tree_chips", "Hàng lọc nhanh", "Tất cả, Cần xem, Chưa gửi... ngay dưới tên nhánh ở trang Theo nhánh", "lọc nhanh chip theo nhánh");
        flip("tree_follow", "Đi theo nhánh đang bắt", "Danh sách tự mở nhánh trình duyệt đang gọi. Nút tâm ngắm dưới danh sách nhánh cũng bật tắt", "tự nhảy theo dõi");
        flip("tree_accordion", "Chỉ mở một nhánh", "Mở nhánh này thì đóng các nhánh bên cạnh", "cây đóng mở");
    }

    private ConfigWords() {
    }

    private static void flip(String key, String name, String hint, String old) {
        WORDS.put(key, new Word(key, name, Kind.SWITCH, hint, old, 0, 0, "", List.of()));
    }

    private static void text(String key, String name, String hint, String old) {
        WORDS.put(key, new Word(key, name, Kind.TEXT, hint, old, 0, 0, "", List.of()));
    }

    private static void number(String key, String name, int least, int most, String unit, String hint, String old) {
        WORDS.put(key, new Word(key, name, Kind.NUMBER, hint, old, least, most, unit, List.of()));
    }

    private static void pick(String key, String name, String hint, String old, String... of) {
        List<Choice> l = new ArrayList<>();
        for (int i = 0; i < of.length; i += 3) {
            l.add(new Choice(of[i], of[i + 1], of[i + 2]));
        }
        WORDS.put(key, new Word(key, name, Kind.CHOICE, hint, old, 0, 0, "", List.copyOf(l)));
    }

    /** Null for a key that is not a setting. */
    public static Word of(String key) {
        return WORDS.get(key);
    }

    public static String name(String key) {
        Word w = WORDS.get(key);
        return w == null ? key : w.name();
    }

    /** The names of these settings, in this order. */
    public static Map<String, String> names(String... keys) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String k : keys) {
            m.put(k, name(k));
        }
        return m;
    }

    /** "bật", "Như người dùng thật", "700 ms", "(trống)". */
    public static String value(String key, Object v) {
        if (v instanceof Boolean b) {
            return b ? "bật" : "tắt";
        }
        String s = v == null ? "" : String.valueOf(v);
        Word w = WORDS.get(key);
        Choice c = w == null ? null : w.choice(s);
        return c != null ? c.label() : s.isBlank() ? "(trống)" : w == null || w.unit().isEmpty() ? s : w.unit().equals("%") ? s + "%" : s + " " + w.unit();
    }

    /** Why a Regex cannot be used, in words and with the place; null when it can. */
    public static String wrongPattern(String typed) {
        try {
            Pattern.compile(typed == null ? "" : typed);
            return null;
        } catch (PatternSyntaxException e) {
            String d = e.getDescription() == null ? "" : e.getDescription().toLowerCase(java.util.Locale.ROOT);
            String why = d.startsWith("unclosed group") ? "thiếu dấu \")\""
                    : d.startsWith("unclosed character class") ? "thiếu dấu \"]\""
                    : d.startsWith("unmatched closing") ? "thừa dấu \")\""
                    : d.startsWith("dangling meta") ? "dấu \"*\", \"+\" hoặc \"?\" không đứng sau ký tự nào"
                    : d.contains("repetition") || d.contains("counted closure") ? "số lần lặp trong \"{}\" chưa đúng"
                    : d.contains("escape") || d.contains("backslash") ? "dấu \"\\\" không đi với ký tự này"
                    : d.contains("character range") ? "khoảng ký tự trong \"[]\" viết ngược"
                    : "viết chưa đúng";
            return why + (e.getIndex() >= 0 ? ", ở ký tự thứ " + (e.getIndex() + 1) : "");
        } catch (StackOverflowError e) {
            return "quá dài hoặc lồng nhau quá sâu";
        }
    }
}
