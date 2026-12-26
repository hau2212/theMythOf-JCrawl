package themythofcrawl.core;

import themythofcrawl.core.ActionEngine.ActionMode;

/** "Cách gửi lại": what is done when an API that changes data is sent again and the object it is about may be gone. */
public enum Resend {
    RAW("Gửi y nguyên", ActionMode.NONE, "Request đi đúng như lúc bắt. Bản ghi đã bị xóa thì site trả 404 hoặc 400."),
    AUTO("Tự động", ActionMode.AUTO_SMART, "ID không còn dùng được thì lấy ID khác trong Kho ID, hết ID thì gọi API tạo. Gửi nhiều vai trò thì mỗi vai trò một bản ghi."),
    LIVE_ID("Đổi ID", ActionMode.LIVE_ID_POOL, "Chỉ lấy ID khác trong Kho ID, không gọi API tạo. Gửi nhiều vai trò thì mỗi vai trò một ID."),
    RECREATE("Tạo trước", ActionMode.PRODUCER_RECREATE, "Lần nào cũng gọi API tạo trước để có bản ghi mới, rồi gửi với ID mới đó."),
    REUSE_200("Dùng bản 200 cũ", ActionMode.LOCK_2XX, "Đã có bản 200 thì không gửi: dòng tài khoản crawl hiện lại bản đó, vai trò khác giữ nguyên kết quả đang có. Chưa có bản 200 thì gửi y nguyên.");

    public final String label;
    public final ActionMode mode;
    /** What is done, for every API. */
    public final String says;

    Resend(String label, ActionMode mode, String says) {
        this.label = label;
        this.mode = mode;
        this.says = says;
    }

    @Override
    public String toString() {
        return label;
    }

    /** What was held at the Proxy in a version before is sent as it is. */
    public static Resend of(ActionMode m) {
        for (Resend r : values()) {
            if (r.mode == m) {
                return r;
            }
        }
        return RAW;
    }

    /**
     * Until V_16.21 "Bằng chứng 200" came with a second question. Its answer {@code old} says which way was meant; null = it was not asked any more.
     * The 2xx of an API is kept in every way since V_16.13.
     */
    public static ActionMode meant(ActionMode mode, String old) {
        return mode != ActionMode.LOCK_2XX || old == null || old.equalsIgnoreCase("INHERIT_200") ? mode
                : old.equalsIgnoreCase("FORCE_RAW_SEND") ? ActionMode.NONE : ActionMode.AUTO_SMART;
    }
}
