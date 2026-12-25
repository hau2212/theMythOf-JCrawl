package themythofcrawl.core;

import java.util.Locale;
import java.util.regex.Pattern;

import themythofcrawl.core.ActivityLog.Event;
import themythofcrawl.core.ActivityLog.Kind;

/** V_16.21: what a line of the Nhật ký is about, in the words of the user. */
public enum LogSort {
    CATCH("Bắt", "API bắt được, bắt lại, trùng"),
    SEND("Gửi", "Mỗi lần JCrawl gửi tới site, và kết quả"),
    ERROR("Lỗi", "Việc không làm được, chỗ JCrawl bị đứng, lỗi bạn đã báo"),
    MOVE("Chuyển chỗ", "Nhánh, nhóm, vị trí của API"),
    SETTING("Cài đặt", "Tùy chọn, vai trò, mẫu đường dẫn đã đổi"),
    SYSTEM("Hệ thống", "Workspace, dự án, hỏi đáp, server, chỗ chạy chậm"),
    CLICK("Thao tác", "Nút và trang bạn đã bấm");

    /** Words with "lỗi" in them that tell of none. */
    private static final Pattern NO_ERROR = Pattern.compile("(?<![\\d.])0 lỗi|lỗi:? 0(?![\\d.])|không (có )?lỗi|(đánh )?dấu lỗi( quyền)?");

    private static final Pattern FAILED = Pattern.compile("(không|chưa) (\\p{L}+ )?(ghi|đọc|gửi|lưu|tính|đếm|đẩy|xếp|làm|mở|xuất|tải|nối|tạo|lấy) được");

    /** Paths and names are the user's: an API /api/errors is no error. */
    private static final Pattern NAMES = Pattern.compile("\\S*/\\S*|'[^']*'|\"[^\"]*\"");

    public final String label, about;

    LogSort(String label, String about) {
        this.label = label;
        this.about = about;
    }

    public static LogSort of(Event e) {
        Kind k = e.kind();
        if (ActivityLog.click(k)) {
            return CLICK;
        }
        return switch (k) {
            case CAPTURE -> CATCH;
            case CONFIG -> SETTING;
            case ERROR, STALL, REPORT -> ERROR;
            case SLOW -> SYSTEM;
            case SEND -> e.text().contains("lỗi: ") ? ERROR : SEND;
            default -> of(e.text(), e.api());
        };
    }

    /** From the words of a message of the app; {@code api} null = it is about no API. */
    public static LogSort of(String text, Integer api) {
        String s = text == null ? "" : NAMES.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ");
        if (starts(s, "đổi tên nhánh", "nhánh đích", "chuyển sang ")) {
            return MOVE;                                             // a name of the user follows, whatever it says
        }
        if (starts(s, "đã chép", "câu hỏi mới", "ghi câu trả lời", "đánh dấu lỗi", "hoàn tác")) {
            return SYSTEM;
        }
        if (FAILED.matcher(s).find() || has(NO_ERROR.matcher(s).replaceAll(""), "lỗi", "error", "exception", "thất bại", "ngừng lưu ")) {
            return ERROR;
        }
        if (s.startsWith("bỏ qua ") || has(s, "bắt từ", "bắt lại", "gặp api trùng", "quay về chỗ cũ", "cũng gọi ", "đã có request cho", "ghi thêm lần gọi", "bản gốc của", "làm bản gốc", "nhận diện lại api")) {
            return CATCH;
        }
        if (s.startsWith("vai trò: ") || has(s, "đổi cài đặt", "đổi tên vai trò", "quy tắc vai trò", "áp luật của", "cách xử lý của")) {
            return SETTING;
        }
        if (has(s, "câu hỏi", "câu trả lời", "hỏi đáp", "dấu lỗi")) {
            return SYSTEM;
        }
        if (has(s, "gửi", "repeater", "chỉ crawl", "dựng lại", "tạo trước", "soạn request")) {
            return SEND;
        }
        if (has(s, "đích", "chuyển", "đổi tên", "xóa nhánh", "đã xóa ", "xác nhận vị trí", "giữ chỗ", "vị trí")) {
            return MOVE;
        }
        return api == null ? SYSTEM : CATCH;
    }

    private static boolean starts(String s, String... words) {
        for (String w : words) {
            if (s.startsWith(w)) {
                return true;
            }
        }
        return false;
    }

    private static boolean has(String s, String... words) {
        for (String w : words) {
            if (s.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
