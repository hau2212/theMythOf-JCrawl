package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

import themythofcrawl.core.BranchSearch;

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

    /** Lower case, no Vietnamese accents (đ -> d). Asked for every API at every key typed. */
    static String fold(String s) {
        String n = nz(s);
        for (int i = 0; i < n.length(); i++) {
            if (n.charAt(i) >= 128) {
                return BranchSearch.fold(n);
            }
        }
        return n.toLowerCase(Locale.ROOT);
    }

    /** A name without its three dots, to see that two lists offer the same thing. */
    static String plain(String title) {
        return fold(title).replace("...", "").trim();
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
        if (t.contains(q)) {
            return 9;
        }
        String h = c.haystack();
        if (h.contains(q)) {
            return 14;
        }
        String[] words = q.split("\\s+");
        if (Arrays.stream(words).allMatch(t::contains)) {
            return 13;
        }
        return Arrays.stream(words).allMatch(h::contains) ? 16 : -1;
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
        l.add(new Command("Hoàn tác việc vừa làm", "Đổi tên, chuyển, xóa nhánh hoặc API", "undo lay lai quay lai nhanh api", "Ctrl+Z", ui::undoLast));
        l.add(new Command("Quyền mong đợi...", "Nhánh nào chỉ dành cho vai trò nào", "quyen mong doi luat expected access phan quyen vi pham", null,
                () -> ExpectedForm.open(ui)));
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
        l.add(new Command("Hộp việc: đang chờ", "Mọi việc đang chờ bạn", "inbox viec tong hop", "Alt+4", () -> ui.selectTab(ui.inbox.panel)));
        l.add(new Command("Cần xử lý", "Hộp việc > Cần xử lý (xếp chỗ, giữ chỗ, trùng)", "audit xep cho giu cho trung", "Alt+5",
                () -> ui.selectTab(ui.places.panel)));
        l.add(new Command("Lỗi", "Hộp việc > Lỗi (tab Lỗi cũ)", "bug loi vuln", "Alt+6", () -> ui.selectTab(ui.bugs.panel)));
        l.add(new Command("Danh sách API", "Dự án > Danh sách API: tiến độ, so với file chuẩn, phân quyền", "danh sach api so du an file excel chuan do phu tien do", "Alt+7",
                () -> ui.selectTab(ui.listPage.panel)));
        l.add(new Command("Nạp file chuẩn...", "Danh sách API của khách, file .xlsx", "nap excel mo file danh sach api chuan", null, ui.listPage::loadFile));
        l.add(new Command("Tổng quan", "Dự án > Tổng quan: tài khoản web, file chuẩn, nhóm, máy khác", "tong quan du an project nhom team excel so du an", null,
                () -> ui.selectTab(ui.overviewPage.panel)));
        l.add(new Command("Hỏi đáp", "Dự án > Hỏi đáp: câu hỏi, ghi chú, ảnh, câu trả lời", "hoi dap q&a cau hoi ghi chu info tra loi", null, () -> ui.selectTab(ui.qaPage.panel)));
        l.add(new Command("Khách hàng", "Dự án > Khách hàng: file hỏi đáp dùng chung với khách, câu trả lời mới, các vòng đã gửi", "khach hang file chung hoi dap cap nhat vong gui nhap phan hoi client round", null,
                () -> ui.selectTab(ui.clientPage.panel)));
        l.add(new Command("Xuất file", "Dự án > Xuất file: mọi loại file, các file đã xuất", "xuat file bao cao excel export mo excel cua toi", null,
                () -> ui.selectTab(ui.exportPage.panel)));
        l.add(new Command("Server round", "Dự án > Server: việc cần làm, danh sách, thay đổi, lịch sử ghi", "tracking server round", "Alt+8",
                () -> ui.selectTab(ui.server.panel)));
        l.add(new Command("Đối chiếu", "Dự án > Đối chiếu: Burp history, extension, server. API nào thiếu ở đâu",
                "doi chieu compare so sanh history server thieu api chua len server sot", "Alt+0", () -> ui.selectTab(ui.comparePage.panel)));
        l.add(new Command("Chọn host để đối chiếu...", "Dự án > Đối chiếu: host nào được tính, lọc ảnh, css, js", "host scope loc doi chieu compare", null, () -> {
            ui.selectTab(ui.comparePage.panel);
            ui.comparePage.chooseHosts();
        }));
        l.add(new Command("Đẩy lên server", "Dự án > Đẩy lên server: Danh sách đẩy và Tự đẩy đang hỏi",
                "day len server push list danh sach day logger", "Alt+9", () -> ui.selectTab(ui.pushPage.panel)));
        l.add(new Command("Cài đặt", "Mọi tùy chọn của JCrawl", "settings cau hinh cai dat tuy chon", "Ctrl+5", () -> ui.selectTab(ui.settings.panel)));
        l.add(new Command("Tự kiểm tra", "Kiểm cấu hình JCrawl trong Burp, mỗi dòng kèm cách sửa",
                "tu kiem tra self check chan doan logger scope loi", null, () -> ui.settings.go(Setting.Part.CHECK)));
        l.add(new Command("Nhật ký", "Cài đặt > Nhật ký: việc đã làm, lần gửi, lỗi", "log hoat dong nhat ky lich su", null, () -> ui.settings.go(Setting.Part.LOG)));
        l.add(new Command("Mở bản web (beta)", "WCrawl trong trình duyệt (127.0.0.1, chỉ máy này)", "web wcrawl trinh duyet browser beta",
                null, ui::openWeb));
        // capture / gate
        l.add(new Command("Bật / tắt Bắt request", "Bắt API qua Proxy vào Cây", "capture bat tat", null, () -> {
            boolean on = !ui.engine.config().captureEnabled;
            ui.update(x -> x.captureEnabled = on);
            ui.syncHeader();
            ui.flash(on ? "Đã bật Bắt" : "Đã tắt Bắt");
        }));
        l.add(new Command("Soạn request...", "Sửa request của API đang chọn, gửi thử, rồi mới lưu", "composer sua va gui sua roi gui trinh sua", null, () -> {
            List<themythofcrawl.model.ApiGroup> gs = ui.shortcutTargetGroups();
            if (gs.isEmpty()) {
                ui.flash("Chọn một API trước");
            } else {
                ComposerForm.open(ui.root(), ui.engine, gs.get(0), null, null);
            }
        }));
        l.add(new Command("Thiết lập chặn...", "Chặn request nào, làm gì với request bị chặn", "gate cong chan intercept proxy", null,
                () -> ui.settings.go(Setting.Part.GATE)));
        l.add(new Command("Kho ID...", "Các ID để thay khi gửi lại một API mà bản ghi cũ không còn", "live id pool id da dung csv", null, () -> IdsForm.open(ui, null)));
        l.add(new Command("Nhật ký chặn...", "Request nào đã bị giữ, bị chặn hay đi thẳng, và vì luật nào", "gate log audit nhat ky cong", null, () -> GateLogForm.open(ui)));
        l.add(new Command("Hàng chờ...", "Request đang bị giữ ở Proxy", "held cho duyet chan queue", null,
                () -> ui.queue.show()));
        exports(ui, l);
        // server tracking
        l.add(new Command("Lấy round ngay", "Đọc lại round từ server theo dõi (chỉ đọc)", "fetch refresh server", null,
                () -> ui.tracking.refresh(true)));
        l.add(new Command("Cài đặt server theo dõi...", "Địa chỉ, round, token, proxy", "server tracking token proxy", null,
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
        l.add(new Command("Loại nhánh và icon...", "Trang, tab, nút, hộp thoại: tên, icon và màu của từng loại", "loai nhanh icon mau node type kind", null, ui::openNodeTypeManager));
        l.add(new Command("Nhãn và API tải lại...", "Tên và màu của nhãn, API nào tự tải lại sau một thao tác", "nhan tag refresh tai lai", null, ui::openTagManager));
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
        l.add(new Command("Báo lỗi JCrawl...", "Ghi vấn đề vào nhật ký trên máy này, kèm các bước vừa làm", "report bug bao loi", "Ctrl+Alt+E",
                () -> IssueForm.open(ui, ui.root(), "trang " + ui.selectedTabTitle())));
        l.add(new Command("Đóng / mở khung Request / Response", "Phần dưới của trang đang mở", "khung chi tiet request response an hien tat mo lai", "Ctrl+Alt+2", ui::toggleDetail));
        l.add(new Command("Ẩn / hiện đầu trang", "Thêm chỗ cho bảng", "header dau trang", "Ctrl+Alt+H", () -> ui.setHeaderVisible(!ui.headerVisible())));
        l.add(new Command("Mở / đóng hàng nút của thanh trên", "Bắt, gửi vai trò, chặn, crawl bằng, dự án, thao tác, menu", "thanh tren cong tac bat tat mo rong thu gon toolbar",
                TopBar.KEYS, () -> {
                    ui.setHeaderVisible(true);
                    ui.top.open(!ui.top.open());
                }));
        l.add(new Command("Thu gọn / mở rộng menu trái", "Menu trái chỉ còn icon, thêm chỗ cho bảng", "rail menu sidebar icon thu gon mo rong", "Ctrl+Alt+M",
                () -> ui.shell.setRailCollapsed(!ui.shell.railCollapsed())));
        for (Inbox.Kind k : ui.inbox.kinds()) {
            l.add(new Command(k.title(), k.hint(), "hop viec can xu ly " + fold(k.old()), null, k.open()));
        }
        Set<String> seen = new HashSet<>(EXPORT_BUTTONS);
        l.forEach(c -> seen.add(plain(c.title())));
        ui.settings.commands(l, seen, false);
        l.addAll(Reachable.all(ui, seen));
        Set<String> titles = new HashSet<>();                       // not "seen": that has the names of branches and roles by now
        l.forEach(c -> titles.add(plain(c.title())));
        ui.settings.commands(l, titles, true);
        l.replaceAll(c -> OLD.containsKey(c.title()) ? new Command(c.title(), c.hint(), c.keywords() + " " + plain(OLD.get(c.title())), c.keys(), c.run()) : c);
        return l;
    }

    /** V_16.17: what the buttons of the old tab "Excel" were called, so that they are still found by the name one remembers. */
    static final Map<String, String> OLD = Map.ofEntries(Map.entry("Danh sách API", "Sổ dự án Excel chuẩn Độ phủ"), Map.entry("Đọc lại dữ liệu nhóm", "Làm mới Sổ dự án"),
            Map.entry("Cột...", "Cột của Sổ dự án"), Map.entry("Chọn sheet và cột của báo cáo...", "Sổ dự án chọn sheet, chọn cột, đổi tên cột, mẫu cột"),
            Map.entry("Thêm tài khoản...", "Tài khoản tiếp theo thêm tài khoản con"), Map.entry("Danh sách tài khoản web...", "Tên tài khoản web gộp tách tài khoản cha con"),
            Map.entry("Xem API của người khác...", "xem cua dong doi"), Map.entry("Bản lưu...", "Sao lưu khôi phục"), Map.entry("Nạp file chuẩn...", "Nạp Excel chỉ bắt API có trong file"),
            Map.entry("Cách ghép path...", "Placeholder kiểm thử khớp"), Map.entry("Gửi API trong file chưa gửi...", "Gửi các API đã bắt trong danh sách"),
            Map.entry("Đếm lại số lần gặp từ 0...", "Đặt lại bộ đếm lượt gặp"), Map.entry("Lấy danh sách này làm file chuẩn", "Lấy danh sách hiện tại làm Excel chuẩn"),
            Map.entry("Xuất hỏi đáp nội bộ...", "Xuất Q&A"), Map.entry("Mở thư mục báo cáo", "Mở thư mục báo cáo"), Map.entry("Vòng mới...", "Gửi khách hàng"),
            Map.entry("Làm chung kiểu cũ, phòng LAN...", "dong doi (cu) phong lan"), Map.entry("Đánh lại STT...", "Đánh STT"), Map.entry("Trang này đọc thế nào", "Hướng dẫn đối chiếu"),
            Map.entry("Khách hàng", "Gửi khách hàng Nhập phản hồi"),
            Map.entry("Mở dự án...", "Tìm workspace cũ trên máy Mở workspace bất kỳ trong thư mục gốc Xóa một workspace khác"),
            Map.entry("Đẩy lên server", "Danh sách đẩy Xuất cho Logger++ Chọn hết Bỏ trùng Xóa dòng đang bôi Chờ đẩy lên server"), Map.entry("Mở file tổng", "Mở Excel của tôi"), Map.entry("Xuất file", "Xuất báo cáo Xuất độ phủ Mở Excel của tôi"));

    /** The buttons that do the same as a command of {@link #exports}. */
    private static final List<String> EXPORT_BUTTONS = List.of(Reachable.key("Ma trận", "Xuất test case Excel"), Reachable.key("Ma trận", "Xuất JSON"),
            Reachable.key("Lỗi", "Xuất Excel"), Reachable.key("Lỗi", "Xuất JSON"), Reachable.key("Server", "Xuất Excel round"));

    /** V_16.15 (B10): "xuất" found nothing. Each of them asks where to save first. */
    private static void exports(MainPanel ui, List<Command> l) {
        String w = "xuat file luu export excel ";
        l.add(new Command("Xuất Excel (.xlsx)...", "Mọi API đã bắt, độ phủ so với file Excel chuẩn", w + "danh sach api do phu", null, ui::exportExcel));
        l.add(new Command("Xuất báo cáo (.txt, .md)...", "Các nhánh và API theo thứ tự", w + "bao cao lich su markdown text", null, ui::exportHistory));
        l.add(new Command("Xuất ma trận vai trò (.json)...", "Kết quả của từng vai trò với từng API", w + "json role matrix", null, ui::exportMatrix));
        l.add(new Command("Xuất HAR...", "Request và response đã lưu, cho công cụ khác đọc", w + "har http archive trinh duyet", null, () -> HarForm.open(ui)));
        l.add(new Command("Xuất ma trận phân quyền ra Excel...", "Ma trận và danh sách test case BAC", w + "bac test case matrix", null, ui.matrix::exportExcel));
        l.add(new Command("Xuất ma trận phân quyền ra JSON...", "Test case BAC cho server quản lý", w + "bac test case matrix json", null, ui.matrix::exportJson));
        l.add(new Command("Xuất danh sách lỗi ra Excel...", "Lỗi đã đánh dấu và thống kê", w + "bug vuln", null, ui.bugs::exportExcel));
        l.add(new Command("Xuất danh sách lỗi ra JSON...", "Lỗi đã đánh dấu, cho server quản lý", w + "bug vuln json", null, ui.bugs::exportJson));
        l.add(new Command("Cập nhật file gửi khách...", "Đưa câu hỏi mới vào file dùng chung với khách", w + "xuat cau hoi cho khach hang gui customer hoi dap file chung", null, ui.clientPage::prepare));
        l.add(new Command("Xuất báo cáo cho khách...", "Duyệt từng cột, từng dòng rồi tạo file", w + "khach hang gui customer bao cao report", null, () -> ui.exportPage.openReview("client")));
        l.add(new Command("Điền kết quả vào file của khách...", "Đúng cột của file khách đưa, xuất một bản sao", w + "khach hang customer dien ket qua file goc fill result", null, () -> FillDialog.open(ui)));
        l.add(new Command("Xem chỗ sửa tay trong file tổng...", "Bạn gõ thẳng vào file Excel tổng, chọn chỗ lấy vào dự án", "excel cua toi file tong sua tay go tay lay vao du an ghi de", null, () -> HandDialog.open(ui)));
        l.add(new Command("Xuất Đối chiếu ra Excel...", "Chỗ khác nhau giữa Burp history, extension và server", w + "doi chieu compare chenh lech", null, () -> ui.exportPage.export(themythofcrawl.export.ExportSpec.COMPARE)));
        l.add(new Command("Xuất Danh sách đẩy ra Excel...", "Các request đã gom để đẩy, cái nào đã đẩy", w + "danh sach day push list", null, () -> ui.exportPage.export(themythofcrawl.export.ExportSpec.PUSH)));
        l.add(new Command("Báo cáo cuối ngày...", "API mới, kết quả đổi, câu hỏi, việc còn chờ", w + "hom nay hom qua ngay tong hop daily report", null, () -> ui.exportPage.openReview("day")));
        l.add(new Command("Xuất nhiều file một lần...", "Chọn sẵn một bộ file, một nút ra cả thư mục", w + "bo file nhieu file mot lan thu muc hang tuan", null, () -> ui.exportPage.open("set:" + themythofcrawl.export.ExportSet.EACH)));
        l.add(new Command("Chọn sheet và cột của báo cáo...", "Đổi tên, đổi thứ tự, thêm cột, chọn ngôn ngữ của file", w + "cot sheet ten cot tieng anh english so du an mau cot", null, () -> ui.exportPage.openReview("project")));
        l.add(new Command("Xuất hỏi đáp nội bộ...", "Câu hỏi, câu trả lời, ghi chú cho nhóm đọc", w + "hoi dap q&a info excel q&a", null, () -> ui.exportPage.openReview("qa")));
        l.add(new Command("Xuất round trên server ra Excel...", "Các item của round đang theo dõi", w + "server theo doi tracking", null, ui.server::exportExcel));
        l.add(new Command("Xuất báo cáo dự án (.xlsx)...", "Mọi tài khoản web, theo người, theo tài khoản", w + "bao cao du an nhom", null, () -> ui.exportPage.openReview("project")));
        l.add(new Command("Xuất Danh sách đẩy cho Logger++...", "File để nhập vào Logger++, không gửi lại", w + "logger push list", null, () -> {
            ui.openPushList();
            ui.pushListPage.exportFile();
        }));
        l.add(new Command("Xuất workspace ra file...", "File .jcrawl để mở ở máy khác", w + "jcrawl mang di hai may", null, () -> CarryDialogs.export(ui)));
    }
}
