package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.carry.Clones;
import themythofcrawl.carry.Pack;
import themythofcrawl.carry.SharedSettings;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.store.Workspaces;

/** Pictures of the V_16.13 windows for two computers (synthetic data): {@code CarryPreview <outDir>}, under Xvfb. */
final class CarryPreview {
    private static final char[] PASS = "mat khau 123".toCharArray();
    private final Path out;
    private final Workspaces ws;
    private final Engine e;
    private MainPanel ui;
    private JFrame frame;

    private CarryPreview(Path out, Path root, String machine) throws Exception {
        this.out = out;
        ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(root);
        e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        e.open(ws.create("Cong DVC", "admin"));
        SwingUtilities.invokeAndWait(() -> {
            ui = new MainPanel(e, ws, new UiPreview.PlainHost(), "demo");
            frame = new JFrame("preview");
            frame.getContentPane().add(ui.root(), BorderLayout.CENTER);
            frame.setSize(new Dimension(Integer.getInteger("w", 1500), Integer.getInteger("h", 900)));
            frame.setVisible(true);
        });
        if (machine != null) {
            ui.carry.renameMachine(machine);
        }
    }

    private void api(String branch, String method, String path) {
        e.setDestination(branch);
        V1613KeepOkTest.capture(e, method, path, V1613KeepOkTest.resp(200, "{\"p\":\"" + path + "\"}"));
    }

    private ApiGroup find(String path) {
        return e.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow();
    }

    private void shot(String name) throws Exception {
        Thread.sleep(900);
        for (Window w : Window.getWindows()) {
            if (w instanceof JDialog d && d.isVisible()) {
                UiPreview.shotWindow(d, out.resolve(name + ".png").toFile());
            }
        }
    }

    private static void closeAll() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d) {
                    d.dispose();
                }
            }
        });
    }

    private static void click(String text) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isVisible()) {
                    JButton b = UiPreview.findButton(d.getContentPane(), text);
                    if (b != null) {
                        b.doClick();
                        return;
                    }
                }
            }
            throw new IllegalStateException("Không có nút " + text);
        });
    }

    private static void tick(String text, java.util.function.Consumer<BranchTicks> then) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isVisible()) {
                    all(d.getContentPane(), javax.swing.JToggleButton.class).stream().filter(b -> b.getText().equals(text)).forEach(b -> b.doClick(0));
                    if (then != null) {
                        all(d.getContentPane(), BranchTicks.class).forEach(then);
                    }
                }
            }
        });
    }

    private static <T> List<T> all(Container c, Class<T> of) {
        List<T> out = new java.util.ArrayList<>();
        for (Component k : c.getComponents()) {
            if (of.isInstance(k)) {
                out.add(of.cast(k));
            } else if (k instanceof Container ct) {
                out.addAll(all(ct, of));
            }
        }
        return out;
    }

    private void open(Runnable r) {
        SwingUtilities.invokeLater(r);
    }

    private static void fill(Container c, String pass, String text) {
        for (Component k : c.getComponents()) {
            if (k instanceof JPasswordField p) {
                p.setText(pass);
            } else if (k instanceof JTextField t && t.isEditable() && t.getText().isEmpty()) {
                t.setText(text);
            } else if (k instanceof Container ct) {
                fill(ct, pass, text);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        String laf = System.getProperty("laf");
        if (laf != null) {
            javax.swing.UIManager.setLookAndFeel(laf);
            themythofcrawl.ui.theme.Theme.onThemeChanged();
        }
        Path root = Files.createTempDirectory("jcrawl-hai-may");
        CarryPreview pc = new CarryPreview(out, root.resolve("pc"), null);
        for (int i = 1; i <= 12; i++) {
            pc.api("Toppage > Khách hàng" + (i % 3 == 0 ? " > Chi tiết" : ""), i % 4 == 0 ? "POST" : "GET", "/api/v1/khach/" + (char) ('a' + i));
        }
        pc.e.flush();
        pc.open(() -> CarryDialogs.makeChild(pc.ui));
        pc.shot("1_tao_ban_con");
        click("Tạo file...");
        pc.shot("1_tao_ban_con_loi");
        closeAll();
        for (int i = 1; i <= 9; i++) {
            pc.api("Toppage > Đơn hàng" + (i % 2 == 0 ? " > Hủy" : i % 3 == 0 ? " > Lịch sử giao hàng" : ""), "GET", "/api/v1/don/" + (char) ('a' + i));
            pc.api("Kho", "GET", "/api/v1/kho/" + (char) ('a' + i));
        }
        pc.open(() -> CarryDialogs.makeChild(pc.ui));
        Thread.sleep(400);
        tick("Chọn nhánh", b -> {
            b.tick("Toppage > Đơn hàng");
            b.untick("Toppage > Đơn hàng > Hủy");
        });
        pc.shot("1_mang_vai_nhanh");
        tick("Kèm request và response", null);
        pc.shot("1_goi_nhe");
        closeAll();
        if ("part".equals(System.getProperty("only"))) {
            System.exit(0);
        }
        pc.ui.carry.renameMachine("PC công ty");
        pc.e.roles().setAll(List.of(new Role("Quản trị", true, List.of(HeaderRule.of("Authorization", "Bearer mau", "REPLACE"))),
                new Role("Khách", true, List.of(HeaderRule.of("Cookie", "sid=mau", "REPLACE")))));
        pc.e.saveRoles();
        Path f1 = root.resolve("cong-dvc-mang-di" + Pack.EXT);
        pc.ui.carry.makeChild(f1, PASS.clone(), List.of(pc.ui.carry.here()), "Laptop", true, false);

        CarryPreview lap = new CarryPreview(out, root.resolve("laptop"), null);
        lap.open(() -> CarryDialogs.add(lap.ui, f1));
        lap.shot("2_mat_khau");
        SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isVisible()) {
                    fill(d.getContentPane(), "sai mat khau", "");
                }
            }
        });
        click("Mở file");
        lap.shot("2_mat_khau_sai");
        SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isVisible()) {
                    fill(d.getContentPane(), new String(PASS), "");
                }
            }
        });
        click("Mở file");
        lap.shot("2_ban_con");
        SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
                if (w instanceof JDialog d && d.isVisible()) {
                    fill(d.getContentPane(), "", "Laptop");
                }
            }
        });
        click("Thêm và mở");
        Thread.sleep(800);
        lap.shot("5_cai_dat");
        closeAll();
        for (int i = 1; i <= 4; i++) {
            lap.api("Toppage > Đơn hàng", "GET", "/api/v1/don/" + (char) ('a' + i));
        }
        lap.e.moveToPath(List.of(lap.find("/api/v1/khach/b")), "Toppage > Ở nhà", "");
        lap.e.flush();
        SwingUtilities.invokeAndWait(() -> lap.ui.findCopies());
        Thread.sleep(1200);
        UiPreview.shot(lap.frame, out.resolve("0_cua_so_ban_con.png").toFile());
        lap.open(() -> CarryDialogs.giveBack(lap.ui));
        lap.shot("3_tra_ve");
        closeAll();
        Path f2 = root.resolve("cong-dvc-tra-ve" + Pack.EXT);
        lap.ui.carry.giveBack(f2, PASS.clone(), false, true);
        pc.api("Toppage > Báo cáo", "GET", "/api/v1/bao-cao");
        pc.e.moveToPath(List.of(pc.find("/api/v1/khach/b")), "Toppage > Ở công ty", "");
        pc.e.flush();
        Pack.Opened p = pc.ui.carry.open(f2, PASS.clone());
        List<Carry.Item> items = pc.ui.carry.look(p);
        pc.open(() -> CarryDialogs.found(pc.ui, p, items));
        pc.shot("4_file_tra_ve");
        click("Gộp vào bản cha");
        Thread.sleep(1200);
        pc.shot("4_da_gop");
        closeAll();
        pc.open(() -> CarryDialogs.differences(pc.ui));
        pc.shot("4_khac_nhau");
        closeAll();
        pc.open(() -> CarryDialogs.undo(pc.ui));
        pc.shot("4_hoan_tac");
        closeAll();
        pc.ui.carry.state = pc.ui.carry.read(pc.ui.carry.here(), pc.ui.carry.settings(false));
        pc.open(() -> CarryDialogs.children(pc.ui));
        pc.shot("6_ban_con_o_ngoai");
        closeAll();
        pc.ws.create("Cong DVC", "Tài khoản người dân");
        pc.ws.create("Trang quản trị nội bộ có tên rất dài để thử bảng", "Tài khoản cán bộ một cửa cấp xã phường");
        pc.open(() -> CarryDialogs.mergeOther(pc.ui));
        pc.shot("7_chon_workspace");
        closeAll();
        Path other = lap.ui.carry.here();
        pc.e.setApiTag(List.of(pc.find("/api/v1/khach/c")), "NEW", true);
        pc.open(() -> CarryDialogs.preview(pc.ui, new Clones.Source(other, "Workspace của Laptop", ""), null));
        pc.shot("7_xem_truoc");
        closeAll();
        lap.open(() -> CarryDialogs.deleteChild(lap.ui));
        lap.shot("8_xoa_ban_con");
        closeAll();
        SwingUtilities.invokeAndWait(() -> pc.ui.findCopies());
        Thread.sleep(1000);
        UiPreview.shot(pc.frame, out.resolve("0_cua_so_ban_cha.png").toFile());
        System.out.println("xong " + SharedSettings.FILE);
        System.exit(0);
    }
}
