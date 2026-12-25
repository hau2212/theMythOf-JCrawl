package themythofcrawl.project;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * One sheet of the project workbook ("Sổ dự án"): the same list drives the .xlsx reports, the personal Excel copy
 * and the team Google Sheet. {@code account} "*" on an ACCOUNT sheet = one sheet per account.
 *
 * @param filter for FILTER sheets: missing:B / done:A / denied:B / diff / only / qa / info / bac / text:abc
 */
public record SheetDef(String id, String name, Type type, String account, String filter, String profile, boolean enabled) {

    public enum Type {
        OVERVIEW("Tổng quan", "Số liệu theo tài khoản, so sánh, biểu đồ (công thức tự tính)"),
        SUMMARY("Tổng hợp", "Mỗi API 1 dòng, mỗi tài khoản 1 cột"),
        ACCOUNT("Tài khoản", "API của 1 tài khoản (\"*\" = mỗi tài khoản 1 sheet)"),
        DIFF("Chênh lệch", "API mà không phải tài khoản nào cũng gọi được"),
        ONLY("Ngoài danh sách", "API chỉ một số tài khoản có / chưa có trong danh sách chuẩn"),
        QA("Q&A", "Câu hỏi, ảnh theo bước, câu trả lời"),
        QA_DETAIL("Chi tiết Q&A", "Mỗi Q&A 1 khối: câu hỏi, các bước kèm ảnh, ô trả lời"),
        INFO("Info", "Ghi chú Info"),
        BAC("Phân quyền", "Nghi BAC: tài khoản thấp gọi được thứ tài khoản cao bị chặn"),
        LOG("Nhật ký thay đổi", "Ai sửa gì, lúc nào"),
        FILTER("Lọc", "Dòng của Tổng hợp theo bộ lọc (ví dụ còn thiếu của B)"),
        BLANK("Trống", "Sheet trống để ghi tay"),

        // V_16.20: what the project does not have in its records, but JCrawl has open on this computer
        BUGS(Group.ACCESS, "Lỗi", "Mỗi lỗi đã đánh dấu 1 dòng"),
        ACCESS(Group.ACCESS, "Test case BAC", "Chỗ nghi sai quyền, mỗi chỗ 1 dòng"),
        MATRIX(Group.ACCESS, "Ma trận vai trò", "Vai trò nào gọi được API nào"),
        ROLE(Group.ACCESS, "Kết quả Role", "Mỗi lần gửi lại theo vai trò 1 dòng"),

        COVERAGE(Group.LIST, "Độ phủ", "Từng dòng file chuẩn: đã gặp ở đâu, mấy lần"),
        HITS(Group.LIST, "Nhật ký lượt gặp", "Mỗi lần gặp 1 dòng của file chuẩn"),
        OUTSIDE(Group.LIST, "API ngoài danh sách", "API đã gặp mà file chuẩn không có"),
        APIS(Group.LIST, "API", "API của tài khoản đang mở"),
        LISTED(Group.LIST, "Danh sách API", "Đúng các dòng đang xem ở trang Danh sách API"),
        PLACES(Group.LIST, "Vị trí API (giữ chỗ)", "API nào giữ chỗ ở nhánh nào"),
        PLACE_LOG(Group.LIST, "Nhật ký vị trí", "Mỗi lần chuyển, xóa, gặp lại 1 dòng"),
        INVENTORY(Group.LIST, "Bảng kiểm kê", "Mỗi API 1 dòng, gộp theo mẫu đường dẫn"),
        CRUD(Group.LIST, "Bộ thao tác", "Mỗi loại dữ liệu đã thấy GET, POST, PUT, DELETE chưa"),
        PEOPLE(Group.LIST, "Thống kê nhóm", "Mỗi người 1 dòng: test bao nhiêu API, hỏi bao nhiêu câu"),

        R_OVER(Group.SERVER, "Tổng quan round", "Số liệu của round, tính từ sheet Danh sách server"),
        R_LIST(Group.SERVER, "Danh sách server", "Mỗi dòng của round trên server"),
        R_PEOPLE(Group.SERVER, "Theo người", "Mỗi người đẩy 1 dòng"),
        R_BRANCH(Group.SERVER, "Theo nhánh", "Các dòng của round xếp theo tên"),
        R_FILE(Group.SERVER, "Excel chuẩn x Server", "Dòng nào của file chuẩn đã có trên server"),
        R_MISSING(Group.SERVER, "Chưa lên server", "API của JCrawl mà round chưa có"),
        R_ONLY(Group.SERVER, "Chỉ có trên server", "Dòng của round mà JCrawl chưa có"),
        R_DIFF(Group.SERVER, "Lệch", "Có ở cả hai nơi nhưng khác nhau"),
        R_VULN(Group.SERVER, "Vulnerable", "Dòng đã đánh dấu vulnerable"),
        R_UNNAMED(Group.SERVER, "Cần đặt tên", "Dòng chưa có tên, kèm gợi ý"),
        R_HISTORY(Group.SERVER, "Lịch sử", "Ai sửa dòng nào trên server"),
        R_CHANGES(Group.SERVER, "Thay đổi", "Khác gì so với các lần lấy round trước"),
        COMPARE(Group.SERVER, "Đối chiếu", "Burp history, extension và server khác nhau chỗ nào"),
        PUSH(Group.SERVER, "Danh sách đẩy", "Các request đang chờ đẩy lên server"),

        DAY(Group.DAY, "Trong ngày", "Hôm nay làm được bao nhiêu, còn gì chờ"),
        DAY_NEW(Group.DAY, "API mới", "API gặp lần đầu trong ngày"),
        DAY_RESULTS(Group.DAY, "Kết quả đổi", "Kết quả của tài khoản nào đổi trong ngày"),
        DAY_ASKS(Group.DAY, "Câu hỏi trong ngày", "Câu mới hỏi và câu vừa có trả lời"),
        DAY_TODO(Group.DAY, "Việc còn chờ", "Những việc JCrawl đang nhắc"),

        CONTENTS(Group.FILE, "Mục lục", "Tên dự án, lúc xuất, các sheet kèm liên kết"),
        NEWS(Group.FILE, "Có gì mới", "Dòng mới và ô đổi so với lần xuất trước");

        /** V_16.20: where the rows of a sheet are from. */
        public enum Group {
            PROJECT("Dự án"), ACCESS("Lỗi và phân quyền"), LIST("API và file chuẩn"), SERVER("Server"), DAY("Trong ngày"), FILE("Về file này");

            public final String label;

            Group(String label) {
                this.label = label;
            }
        }

        public final Group group;
        public final String label;
        public final String explain;

        Type(String label, String explain) {
            this(Group.PROJECT, label, explain);
        }

        Type(Group group, String label, String explain) {
            this.group = group;
            this.label = label;
            this.explain = explain;
        }

        /** The records of the project have it: everybody on the team gets the same. Anything else is known on this computer only. */
        public boolean shared() {
            return group == Group.PROJECT;
        }

        /** Never in a file for the client. */
        public boolean teamOnly() {
            return switch (this) {
                case LOG, INFO, ROLE, HITS, OUTSIDE, APIS, LISTED, PLACES, PLACE_LOG, INVENTORY, CRUD, PEOPLE -> true;
                default -> group == Group.SERVER || group == Group.DAY;
            };
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public SheetDef {
        id = Text.blank(id) ? "sh-" + UUID.randomUUID().toString().substring(0, 8) : id;
        name = Text.nz(name).trim().isEmpty() ? (type == null ? "Sheet" : type.label) : name.trim();
        type = type == null ? Type.BLANK : type;
        account = Text.nz(account);
        filter = Text.nz(filter);
        profile = Text.nz(profile);
    }

    public static SheetDef of(Type t) {
        return new SheetDef(t.name().toLowerCase(java.util.Locale.ROOT), t.label, t, t == Type.ACCOUNT ? "*" : "", "", "", true);
    }

    public static List<SheetDef> defaults() {
        List<SheetDef> out = new ArrayList<>();
        for (Type t : List.of(Type.OVERVIEW, Type.SUMMARY, Type.ACCOUNT, Type.DIFF, Type.ONLY, Type.QA, Type.QA_DETAIL, Type.INFO,
                Type.BAC, Type.LOG)) {
            out.add(of(t));
        }
        return out;
    }

    public SheetDef with(String newName, Type t, String acc, String flt, String prof, boolean on) {
        return new SheetDef(id, newName, t, acc, flt, prof, on);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("type", type.name());
        m.put("account", account);
        m.put("filter", filter);
        m.put("profile", profile);
        m.put("enabled", enabled);
        return m;
    }

    public static SheetDef fromMap(Map<String, Object> m) {
        Type t;
        try {
            t = Type.valueOf(Json.str(m, "type", "BLANK"));
        } catch (RuntimeException e) {
            t = Type.BLANK;
        }
        return new SheetDef(Json.str(m, "id", null), Json.str(m, "name", t.label), t, Json.str(m, "account", ""),
                Json.str(m, "filter", ""), Json.str(m, "profile", ""), Json.bool(m, "enabled", true));
    }
}
