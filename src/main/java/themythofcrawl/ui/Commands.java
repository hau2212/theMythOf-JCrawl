package themythofcrawl.ui;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * V_14.10 Ctrl+K commands (plan V13_9 mục 5.6): every area, every old tab (by its old name, so habits still work) and
 * the main actions, including the server / Logger++ / Tự đẩy features. Searched without accents ("tu day" finds
 * "Tự đẩy").
 */
final class Commands {

    /** One command: what the user reads, extra words it is found by, its shortcut, what it does. */
    record Command(String title, String hint, String keywords, String keys, Runnable run) {
        String haystack() {
            return fold(title + " " + Commands.nz(keywords));
        }
    }

    private Commands() {
    }

    static String nz(String s) {
        return s == null ? "" : s;
    }

    /** Lower case, no Vietnamese accents (đ -> d). */
    static String fold(String s) {
        String n = Normalizer.normalize(nz(s), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT);
    }

    /** -1 = no match; lower = better. */
    static int score(Command c, String query) {
        String q = fold(query).trim();
        if (q.isEmpty()) {
            return -1;
        }
        String t = fold(c.title());
        if (t.equals(q)) {
            return 1;
        }
        if (t.startsWith(q)) {
            return 4;
        }
        String h = c.haystack();
        if (h.contains(q)) {
            return 9;
        }
        // every word somewhere
        for (String w : q.split("\\s+")) {
            if (!h.contains(w)) {
                return -1;
            }
        }
        return 13;
    }

    static List<Command> all(MainPanel ui) {
        List<Command> l = new ArrayList<>();
        for (Shell.Area a : Shell.Area.values()) {
            l.add(new Command("Mở " + a.title, a.tip, "khu vuc area", "Ctrl+" + (a.ordinal() + 1), () -> ui.shell.select(a)));
        }
        // V_16.12 pages (Alt+1..9 in rail order); old tab names still find their new place
        l.add(new Command("Cây", "Thu thập > Theo nhánh (tab Cây cũ)", "tab cay nhanh branch tree thu thap", "Alt+1",
                () -> ui.selectTab(ui.treeTab.panel)));
        l.add(new Command("Theo thời gian", "Thu thập > Theo thời gian (tab Lịch sử cũ)", "lich su history time", null,
                () -> ui.selectTab(ui.history.panel)));
        l.add(new Command("Bảng API", "Thu thập > Bảng API (Bảng API cũ)", "tab api bang danh sach burp history", null,
                () -> ui.selectTab(ui.api.panel)));
        l.add(new Command("Ma trận phân quyền", "Phân quyền > Ma trận (trang Ma trận cũ)", "matrix access bac idor", "Alt+2",
                () -> ui.selectTab(ui.matrix.panel)));
        l.add(new Command("Thêm workspace từ file...", "File .jcrawl: bản con, file trả về, workspace của người khác", "mo import nhap nhan ban con may khac gop",
                null, () -> CarryDialogs.add(ui)));
        if (ui.carry.state.child()) {
            l.add(new Command("Trả về bản cha...", "Xuất phần đã làm ở máy này", "clone hai may ve cong ty xuat", null, () -> CarryDialogs.giveBack(ui)));
        } else {
            l.add(new Command("Tạo bản con mang đi...", "Làm tiếp ở máy khác rồi gộp lại", "clone hai may laptop ve nha", null, () -> CarryDialogs.makeChild(ui)));
            l.add(new Command("Bản con đang ở ngoài", "Máy nào đang giữ, đã trả chưa", "clone hai may danh sach", null, () -> CarryDialogs.children(ui)));
        }
        l.add(new Command("Gộp một workspace khác vào đây...", "Xem trước rồi mới gộp", "merge hop nhat hai may", null, () -> CarryDialogs.mergeOther(ui)));
        l.add(new Command("So cài đặt với dự án...", "Vai trò, bộ lọc, luật chặn của dự án và của máy này", "settings cau hinh hai may", null,
                () -> CarryDialogs.settingsAgain(ui)));
        l.add(new Command("Vai trò", "Phân quyền > Vai trò: token / cookie / JWT", "role token cookie jwt tai khoan", "Alt+3",
                () -> ui.selectTab(ui.roles.panel)));
        l.add(new Command("Hộp việc: tổng hợp", "Mọi việc đang chờ bạn", "inbox viec tong hop", "Alt+4", () -> ui.selectTab(ui.inbox.panel)));
        l.add(new Command("Cần xử lý", "Hộp việc > Cần xử lý (xếp chỗ, giữ chỗ, trùng)", "audit xep cho giu cho trung", "Alt+5",
                () -> ui.selectTab(ui.audit.panel)));
        l.add(new Command("Lỗi", "Hộp việc > Lỗi (tab Lỗi cũ)", "bug loi vuln", "Alt+6", () -> ui.selectTab(ui.bugs.panel)));
        l.add(new Command("File Excel", "Dự án > Excel (tab Excel cũ)", "excel du an project nhom team", "Alt+7",
                () -> ui.selectTab(ui.excel.panel)));
        l.add(new Command("Server round", "Dự án > Server (tab Server cũ)", "tracking server round", "Alt+8",
                () -> ui.selectTab(ui.server.panel)));
        l.add(new Command("Đẩy lên server", "Dự án > Đẩy lên server: Danh sách đẩy và Tự đẩy đang hỏi",
                "day len server push list danh sach day logger", "Alt+9", () -> ui.selectTab(ui.pushPage.panel)));
        l.add(new Command("Cấu hình", "Cài đặt > Cấu hình", "settings cau hinh", null, () -> ui.selectTab(ui.settings.panel)));
        l.add(new Command("Tự kiểm tra", "Kiểm cấu hình JCrawl trong Burp, mỗi dòng kèm cách sửa",
                "tu kiem tra self check chan doan logger scope loi", null, () -> SelfCheckDialog.open(ui)));
        l.add(new Command("Nhật ký", "Cài đặt > Hoạt động", "log hoat dong nhat ky", null, () -> ui.selectTab(ui.log.panel)));
        l.add(new Command("Mở bản web (beta)", "WCrawl trong trình duyệt (127.0.0.1, chỉ máy này)", "web wcrawl trinh duyet browser beta",
                null, ui::openWeb));
        // capture / gate
        l.add(new Command("Bật / tắt Bắt request", "Bắt API qua Proxy vào Cây", "capture bat tat", null, () -> {
            boolean on = !ui.engine.config().captureEnabled;
            ui.update(x -> x.captureEnabled = on);
            ui.syncHeader();
            ui.flash(on ? "Đã bật Bắt" : "Đã tắt Bắt");
        }));
        l.add(new Command("Cổng chặn Proxy...", "Chặn request nào, làm gì với request bị chặn", "gate chan intercept proxy", null,
                () -> ProxyGateDialog.show(ui)));
        l.add(new Command("Hàng chờ duyệt", "Request đang bị giữ ở Proxy", "held cho duyet chan queue", null,
                () -> ProxyInterceptDialog.showFloating(ui)));
        // server tracking
        l.add(new Command("Lấy round ngay", "Đọc lại round từ server tracking (chỉ đọc)", "fetch refresh server", null,
                () -> ui.tracking.refresh(true)));
        l.add(new Command("Cài đặt server tracking...", "Địa chỉ, round, token, proxy", "server tracking token proxy", null,
                () -> TrackingDialog.open(ui, ui.tracking)));
        l.add(new Command("Đặt tên trên server theo nhánh JCrawl...", "Đổi name các item server theo nhánh (hỏi trước)",
                "name ten server nhanh", null, () -> ServerEditor.nameMany(ui, ui.tracking.items())));
        l.add(new Command("Kiểu tên server...", "Quản lý các kiểu đặt tên (jcrawl, server-like, leaf...)", "name style kieu ten", null,
                () -> ServerEditor.manageStyles(ui)));
        l.add(new Command("Hoàn tác lần sửa server cuối", "Trả lại name / note / owner vừa sửa", "undo hoan tac server", null,
                () -> ServerEditor.undoLast(ui)));
        // auto-push
        l.add(new Command("Tự đẩy lên server...", "Bật / tắt, điều kiện, kết nối Elastic (không gửi lại)", "auto push elastic logger",
                null, () -> AutoPushDialog.open(ui)));
        l.add(new Command("Tự đẩy đang hỏi", "Dự án > Đẩy lên server: request Tự đẩy đang hỏi, Đẩy / Bỏ (trang Chờ đẩy lên server cũ)", "pending push day bo cho day len server", null,
                () -> ui.selectTab(ui.autoPushQueue.panel)));
        l.add(new Command("Các mẫu đã đánh dấu...", "Phần thay đổi trong đường dẫn: xem, sửa, tách lại", "mau id session bien path pattern danh dau gop tach", null,
                () -> MarkDialogs.list(ui)));
        l.add(new Command("Chỗ có thể là phần thay đổi...", "JCrawl hỏi: chỗ này trong đường dẫn có phải là session, tên, mã không", "cau hoi nhan dien api id session", null,
                () -> MarkDialog.questions(ui)));
        l.add(new Command("Danh sách đẩy", "Request đã xảy ra gom từ Burp history: sửa, xuất file Logger++, đẩy lên server",
                "push list danh sach day logger export", null, ui::openPushList));
        l.add(new Command("Bật / tắt Tự đẩy lên server", "Công tắc chính của Tự đẩy", "auto push on off", null, () -> {
            themythofcrawl.server.AutoPush.Settings s = ui.autoPush.settings();
            ui.autoPush.setSettings(new themythofcrawl.server.AutoPush.Settings(!s.enabled(), s.burpScopeOnly(), s.hosts(), s.excludes(),
                    s.paths(), s.excelOnly(), s.notInExcel(), s.status(), s.methods(), s.skipStatic(), s.duplicate(),
                    s.onlyWhenCapturing()));
            ui.flash(ui.autoPush.statusLine());
        }));
        // misc
        l.add(new Command("Báo lỗi JCrawl...", "Gửi mô tả lỗi kèm nhật ký (đã che dữ liệu)", "report bug bao loi", "Ctrl+Alt+E",
                () -> ReportIssueDialog.open(ui.root(), "Ctrl+K")));
        l.add(new Command("Ẩn / hiện đầu trang", "Thêm chỗ cho bảng", "header dau trang", "Ctrl+Alt+H", () -> ui.setHeaderVisible(!ui.headerVisible())));
        l.add(new Command("Thu gọn / mở rộng menu trái", "Menu trái chỉ còn icon, thêm chỗ cho bảng", "rail menu sidebar icon thu gon mo rong", "Ctrl+Alt+M",
                () -> ui.shell.setRailCollapsed(!ui.shell.railCollapsed())));
        return l;
    }
}
