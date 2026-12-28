package themythofcrawl.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.UIManager;

import themythofcrawl.project.ClientBoard;

/** Pictures of the page Khách hàng: {@code ClientShots <outDir> [steps]}; {@code -Dlaf=...}, {@code -Dw=1000 -Dh=700}. */
public final class ClientShots {
    public static void main(String[] a) throws Exception {
        UIManager.setLookAndFeel(System.getProperty("laf", "com.formdev.flatlaf.FlatLightLaf"));
        Path out = Files.createDirectories(Path.of(a[0]));
        int width = Integer.getInteger("w", 1440), height = Integer.getInteger("h", 820);
        JFrame[] f = new JFrame[1];
        try (ClientDesk d = new ClientDesk(Files.createTempDirectory("kh"))) {
            MainPanel ui = d.w.t.ui;
            ListShots.frame(f, d.w, width, height);
            d.five().show();
            ListShots.shot(f[0], out, "1_lan_dau");
            LinkedHashSet<String> four = new LinkedHashSet<>(List.of(d.id(1), d.id(2), d.id(3), d.id(4)));
            d.w.act(() -> ClientUpdate.open(d.page(), d.page().desk(), d.at(), true, false, four, java.util.Map.of(d.id(5), "Vòng 1")));
            Thread.sleep(1500);
            ListShots.dialog(d.w, out, "2_tao_file");
            d.write(four);
            ListShots.dialog(d.w, out, "3_cach_gui");
            ListShots.shot(f[0], out, "4_dang_hoi");
            d.client(h -> {
                h.answer(d.id(2), "Giữ 30 phút, sau đó tự hủy và trả lại số lượng về kho. Riêng khách VIP giữ 2 tiếng.", "Chị Hoa");
                h.answer(d.id(3), "Hủy ở bước nào em? Đơn đã giao cho đơn vị vận chuyển rồi hay chưa?", "Anh Nam");
            });
            Thread.sleep(1200);
            ListShots.shot(f[0], out, "5_co_tra_loi");
            d.w.act(() -> d.page().table.table.setRowSelectionInterval(1, 1));
            Thread.sleep(800);
            ListShots.shot(f[0], out, "6_khach_hoi_lai");
            d.w.act(() -> d.page().take(d.page().board().all.stream().filter(l -> l.say() == ClientBoard.Say.ANSWER).toList()));
            d.client(h -> {
                h.outside(d.id(4), "Nhân viên kho không được sửa giá, em kiểm lại giúp.");
                h.paste(d.id(1), ClientDesk.screen("Danh sách người dùng", 900, 520), "anh.png");
            });
            Thread.sleep(1200);
            d.w.act(() -> d.page().table.table.setRowSelectionInterval(2, 2));
            Thread.sleep(500);
            ListShots.shot(f[0], out, "7_ghi_ngoai_o");
            d.w.act(() -> d.page().table.table.setRowSelectionInterval(0, 0));
            Thread.sleep(800);
            ListShots.shot(f[0], out, "8_dan_anh");
            d.w.act(() -> ClientUpdate.open(d.page(), d.page().desk(), null, true, false, new LinkedHashSet<>(List.of(d.id(1), d.id(3), d.id(4), d.id(5))), java.util.Map.of()));
            Thread.sleep(1500);
            ListShots.dialog(d.w, out, "9_cap_nhat");
            d.w.act(() -> ClientFileDialogs.versions(d.page()));
            ListShots.dialog(d.w, out, "10_cac_lan");
            d.w.act(() -> ui.clientPage.menu().show(d.page().more, 0, 30));
            d.w.idle();
            Thread.sleep(300);
            javax.imageio.ImageIO.write(new java.awt.Robot().createScreenCapture(f[0].getBounds()), "png", out.resolve("11_menu.png").toFile());
            d.w.act(() -> d.page().chips.get(ClientBoard.Group.DONE).doClick());
            Thread.sleep(600);
            ListShots.shot(f[0], out, "12_da_xong");
            d.w.act(() -> d.page().open(""));
            ListShots.shot(f[0], out, "13_vong_cu");
        }
        System.exit(0);
    }
}
