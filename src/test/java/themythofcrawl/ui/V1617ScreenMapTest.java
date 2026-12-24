package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** V_16.17: the old tab "Excel" is gone; docs/GIAO_DIEN_PLAN.md 4.8 says where each thing it did is now. All of them are there and the search finds them. */
class V1617ScreenMapTest {
    @TempDir
    Path dir;

    /** What it was called; what it is called now; the place the search names. */
    private static final String[][] MAP = {
        {"Sổ dự án", "Danh sách API", ""}, {"Cột của Sổ dự án", "Cột...", "Danh sách API"}, {"Làm mới", "Đọc lại dữ liệu nhóm", "Danh sách API > Thao tác"},
        {"Sổ dự án, chọn sheet", "Chọn sheet của báo cáo...", "Xuất file > Sửa sheet và cột"}, {"Cột của báo cáo", "Chọn cột, đổi tên cột...", "Xuất file > Sửa sheet và cột"},
        {"Làm chung", "Làm chung...", "Tổng quan"}, {"Tài khoản tiếp theo", "Thêm tài khoản...", "Tổng quan"}, {"Tên tài khoản web", "Danh sách tài khoản web...", "Tổng quan > Thao tác"},
        {"Xem của đồng đội", "Xem API của người khác...", "Tổng quan > Thao tác"}, {"Sao lưu, khôi phục", "Khôi phục...", "Tổng quan"},
        {"Chuyển dự án sang thư mục khác", "Chuyển dự án sang thư mục khác...", ""}, {"Mở thư mục dự án", "Mở thư mục dự án", ""},
        {"Nạp Excel", "Nạp file chuẩn...", ""}, {"Placeholder, Kiểm thử khớp", "Cách ghép path...", "Danh sách API > Thao tác"}, {"Gợi ý gộp API", "Gợi ý gộp API...", "Danh sách API > Thao tác"},
        {"Gửi các API đã bắt trong danh sách", "Gửi API trong file chưa gửi...", "Danh sách API > Thao tác"}, {"Đặt lại bộ đếm lượt gặp", "Đếm lại số lần gặp từ 0...", "Danh sách API > Thao tác"},
        {"Lấy danh sách hiện tại làm Excel chuẩn", "Lấy danh sách này làm file chuẩn", ""}, {"Xuất Q&A", "Xuất hỏi đáp nội bộ...", ""},
        {"Mở thư mục báo cáo", "Mở thư mục báo cáo", "Xuất file"}, {"Gửi khách hàng", "Vòng mới...", "Khách hàng"}, {"Đồng đội (cũ), Phòng LAN", "Làm chung kiểu cũ, phòng LAN...", "Tổng quan > Thao tác"},
        {"Đánh STT", "Đánh lại STT...", "Danh sách API > Thao tác"}, {"Hướng dẫn đối chiếu", "Trang này đọc thế nào", ""}
    };

    private static List<Commands.Command> commands(ListWorld w) throws Exception {
        return ListWorld.get(() -> w.t.ui.spotlight.commands());
    }

    @Test
    void everythingTheOldTabDidIsStillThereAndTheSearchFindsIt() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            List<Commands.Command> all = commands(w);
            List<String> lost = new ArrayList<>();
            for (String[] m : MAP) {
                if (all.stream().noneMatch(c -> c.title().equals(m[1]) && c.hint().contains(m[2]))) {
                    lost.add(m[0] + " -> " + m[1] + " (" + m[2] + "), like it: " + all.stream().filter(c -> Commands.score(c, m[1].replace("...", "")) >= 0)
                            .map(c -> c.title() + ", " + c.hint()).limit(4).toList());
                }
            }
            for (String[] m : MAP) {                               // by the name one remembers, too
                if (all.stream().noneMatch(c -> c.title().equals(m[1]) && Commands.score(c, m[0].replace(",", " ")) >= 0)) {
                    lost.add("not found by its old name: " + m[0]);
                }
            }
            assertTrue(lost.isEmpty(), String.join("\n", lost));
        }
    }

    @Test
    void thePagesOfTheProjectStandInTheOrderOfTheWork() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            List<Component> want = List.of(ui.overviewPage.panel, ui.listPage.panel, ui.qaPage.panel, ui.clientPage.panel, ui.exportPage.panel, ui.server.panel, ui.comparePage.panel, ui.pushPage.panel);
            assertEquals(want, ListWorld.get(() -> ui.shell.pagesOf(Shell.Area.PROJECT)));
            w.act(() -> ui.selectTab(ui.listPage.panel));
            String[] keys = {"", "7", "", "", "", "8", "0", "9"};
            for (int i = 0; i < keys.length; i++) {
                if (!keys[i].isEmpty()) {
                    int at = i;
                    String tip = ListWorld.get(() -> ui.tabs.getToolTipTextAt(ui.tabs.indexOfComponent(want.get(at))));
                    assertTrue(tip != null && tip.contains("Alt+" + keys[i]), ui.shell.titleOf(want.get(i)) + ": " + tip);
                }
            }
        }
    }

    /** Narrow: the row of pages is one button with all of them in its list, and no button lies over another. */
    @Test
    void theRowOfPagesFoldsOnANarrowWindow() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            MainPanel ui = w.t.ui;
            for (Component page : List.of(ui.overviewPage.panel, ui.listPage.panel, ui.qaPage.panel, ui.clientPage.panel, ui.exportPage.panel, ui.comparePage.panel, ui.pushPage.panel)) {
                w.act(() -> ui.selectTab(page));
                for (int width : new int[] {1800, 1340, 1100, 900, 700}) {
                    w.act(() -> {
                        ui.shell.pageBar.setSize(width, 44);
                        ui.shell.pageBar.doLayout();
                        List<Component> on = new ArrayList<>(List.of(ui.shell.pageBar.getComponents()));
                        on.removeIf(c -> !c.isVisible());
                        on.sort(java.util.Comparator.comparingInt(Component::getX));
                        for (int i = 1; i < on.size(); i++) {
                            assertTrue(on.get(i - 1).getX() + on.get(i - 1).getWidth() <= on.get(i).getX(), ui.shell.titleOf(page) + " at " + width + ": " + on.get(i - 1) + " over " + on.get(i));
                        }
                    });
                }
                assertTrue(ListWorld.get(() -> ui.shell.pageBar.folded("pages")), "700 is too narrow for eight names");
                assertEquals(ListWorld.get(() -> ui.shell.titleOf(page)), ListWorld.get(() -> ui.shell.pageList.getText()));
                assertEquals(8, ListWorld.get(() -> (int) java.util.Arrays.stream(ui.shell.pageList.lines().getComponents()).filter(c -> c instanceof javax.swing.JMenuItem).count()));
            }
        }
    }
}
