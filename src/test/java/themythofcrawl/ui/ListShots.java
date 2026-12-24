package themythofcrawl.ui;

import java.awt.Window;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import themythofcrawl.project.ApiList;
import themythofcrawl.ui.kit.ToastPane;
import themythofcrawl.ui.theme.Theme;

/** Pictures of the pages of Dự án on made-up data: {@code java -Dlaf=... [-Dwhat=list,...] -cp ... themythofcrawl.ui.ListShots <folder>}. */
final class ListShots {
    private ListShots() {
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        String laf = System.getProperty("laf");
        if (laf != null) {
            javax.swing.UIManager.setLookAndFeel(laf);
            Theme.onThemeChanged();
        }
        List<String> what = List.of(System.getProperty("what", "list,file,bare").split(","));
        JFrame[] f = new JFrame[1];
        if (what.contains("bare")) {
            try (ListWorld w = new ListWorld().bare(Files.createTempDirectory("tmoc-ds"))) {
                frame(f, w, 1440, 820);
                w.act(() -> w.t.ui.selectTab(w.page().panel));
                shot(f[0], out, "chua_file");
                w.act(() -> w.page().view(ApiList.View.FILE));
                shot(f[0], out, "chua_file_so_voi");
                FakeTracking.edt(f[0]::dispose);
            }
        }
        try (ListWorld w = new ListWorld().open(Files.createTempDirectory("tmoc-ds"))) {
            frame(f, w, 1440, 820);
            w.act(() -> w.t.ui.selectTab(w.page().panel));
            if (what.contains("list")) {
                w.act(() -> w.page().table.pick(w.page().facts().data.rows().stream().filter(r -> r.path.endsWith("/users")).findFirst().orElseThrow().id));
                shot(f[0], out, "tien_do");
                w.act(() -> w.page().view(ApiList.View.FILE));
                shot(f[0], out, "so_voi_file");
                w.act(() -> w.page().view(ApiList.View.ACCESS));
                shot(f[0], out, "phan_quyen");
                w.act(() -> {
                    w.page().view(ApiList.View.PROGRESS);
                    w.page().search.setText("zzz");
                    w.page().fill();
                });
                shot(f[0], out, "loc_het");
                w.act(() -> {
                    w.page().open();
                    w.page().table.fixed.selectAll();
                });
                shot(f[0], out, "nhieu");
                FakeTracking.edt(() -> f[0].setSize(1000, 700));
                w.idle();
                shot(f[0], out, "hep");
                FakeTracking.edt(() -> f[0].setSize(1440, 820));
                w.idle();
            }
            if (what.contains("file")) {
                w.act(() -> new BaselineDialog(w.t.ui, null).start(w.file));
                dialog(w, out, "nap_file");
                List<List<Object>> rows = new java.util.ArrayList<>(ListWorld.rows());
                rows.remove(3);
                rows.add(List.of(21, "GET", "/api/v1/reports", "Báo cáo"));
                rows.set(1, List.of(2, "GET", "/api/v2/products", ListWorld.PROD));
                ListWorld.write(w.file, List.of("STT", "PROTOCOL", "PATH", "POSITION"), rows);
                w.act(() -> new BaselineDialog(w.t.ui, w.list()).start(w.file));
                dialog(w, out, "nap_lai");
                w.act(() -> ListColumnsDialog.open(w.page()));
                dialog(w, out, "cot");
            }
            MainPanel ui = w.t.ui;
            if (what.contains("over")) {
                w.act(() -> ui.selectTab(ui.overviewPage.panel));
                shot(f[0], out, "tong_quan");
                narrow(f[0], w, () -> shot(f[0], out, "tong_quan_hep"));
                w.act(() -> {
                    ui.project.addAccount("nhân viên 2", java.util.Set.of("A", "B"));
                    AccountDialogs.list(ui, null);
                });
                dialog(w, out, "tai_khoan");
                w.act(() -> AccountDialogs.next(ui));
                dialog(w, out, "tai_khoan_moi");
                w.act(ui.overviewPage::showAll);
                dialog(w, out, "vua_thay_doi");
            }
            if (what.contains("export")) {
                Path made = Files.createDirectories(ui.project.store().reportsDir("du-an")).resolve("BaoCao_CuaHang_20261224-0930.xlsx");
                Files.copy(w.file, made);
                Files.copy(w.file, ui.project.store().reportsDir("du-an").resolve("BaoCao_CuaHang_TaiKhoan_A_20261224-0931.xlsx"));
                w.act(() -> ui.exportPage.open("project"));
                shot(f[0], out, "xuat_file");
                narrow(f[0], w, () -> shot(f[0], out, "xuat_file_hep"));
                w.act(() -> ui.exportPage.openReview("project"));
                dialog(w, out, "xuat_hoi_dap");
            }
            if (what.contains("qa")) {
                String[] asked = {"Giỏ hàng giữ bao lâu khi khách không thanh toán?", "Hủy đơn đã giao có được không?", "Ai sửa được giá sản phẩm?"}, at = {"/api/v1/cart", "/api/v1/orders", "/api/v1/products"};
                for (int i = 0; i < at.length; i++) {
                    String p = at[i];
                    w.t.engine.putQa(w.t.engine.groups().stream().filter(g -> g.path().equals(p)).findFirst().orElseThrow(),
                            themythofcrawl.model.QaItem.create(i == 2 ? themythofcrawl.model.QaItem.Kind.INFO : themythofcrawl.model.QaItem.Kind.QA, asked[i], List.of(), "A", "An"));
                    Thread.sleep(3);
                }
                w.act(() -> {
                    ui.selectTab(ui.qaPage.panel);
                    ui.qaPage.latest();
                });
                shot(f[0], out, "hoi_dap");
                w.act(() -> ui.qaPage.of(w.t.engine.groups().stream().filter(g -> g.path().equals(at[0])).findFirst().orElseThrow()));
                shot(f[0], out, "hoi_dap_mot");
                narrow(f[0], w, () -> shot(f[0], out, "hoi_dap_hep"));
                w.act(() -> ui.selectTab(ui.clientPage.panel));
                shot(f[0], out, "khach_hang");
                w.act(ui.clientPage::prepare);
                shot(f[0], out, "khach_hang_chon");
                narrow(f[0], w, () -> shot(f[0], out, "khach_hang_hep"));
            }
        }
        System.exit(0);
    }

    private interface Does {
        void run() throws Exception;
    }

    /** The smallest window that has to work. */
    private static void narrow(JFrame f, ListWorld w, Does r) throws Exception {
        FakeTracking.edt(() -> f.setSize(1000, 700));
        w.idle();
        r.run();
        FakeTracking.edt(() -> f.setSize(1440, 820));
        w.idle();
    }

    static void frame(JFrame[] f, ListWorld w, int width, int height) throws Exception {
        FakeTracking.edt(() -> {
            f[0] = new JFrame("JCrawl");
            f[0].add(w.t.ui.root());
            f[0].setSize(width, height);
            f[0].setVisible(true);
        });
        w.idle();
    }

    static void shot(JFrame f, Path out, String name) throws Exception {
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> {
            ToastPane t = UiPreview.find(f.getRootPane(), ToastPane.class);
            if (t != null && !name.contains("toast")) {
                t.hideToast();   // it stands on a part of the page the picture is about
            }
        });
        UiPreview.shot(f, out.resolve(name + ".png").toFile());
    }

    static void dialog(ListWorld w, Path out, String name) throws Exception {
        w.idle();
        Thread.sleep(400);
        for (Window x : Window.getWindows()) {
            if (x instanceof JDialog d && d.isShowing()) {
                UiPreview.shotWindow(d, new File(out.toFile(), name + ".png"));
                FakeTracking.edt(d::dispose);
            }
        }
    }
}
