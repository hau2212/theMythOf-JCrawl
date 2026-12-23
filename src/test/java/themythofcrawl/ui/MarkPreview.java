package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Marking;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.Service;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** Pictures of the V_16.14 windows about the parts of a path that change (synthetic data): {@code MarkPreview <outDir>}, under Xvfb. */
final class MarkPreview {
    static final String SITE = "https://api.example.test:443";
    private final Path out;
    private final Engine e;
    private final Workspaces ws;
    private MainPanel ui;
    private JFrame frame;

    private MarkPreview(Path out, Path root) throws Exception {
        this.out = out;
        ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(root);
        e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        e.open(ws.create("Cong DVC", "admin"));
        shop(e);
        SwingUtilities.invokeAndWait(() -> {
            ui = new MainPanel(e, ws, new UiPreview.PlainHost(), "demo");
            frame = new JFrame("preview");
            frame.getContentPane().add(ui.root(), BorderLayout.CENTER);
            frame.setSize(new Dimension(Integer.getInteger("w", 1500), Integer.getInteger("h", 900)));
            frame.setVisible(true);
        });
    }

    /** The shop of the mockup: sessions, categories and names in the path, functions beside them. */
    static void shop(Engine e) {
        e.setDestination("Kho hàng > Kệ");
        String item = "{\"ma\":\"x\",\"ten\":\"Sản phẩm mẫu\",\"gia\":1,\"kho\":2}";
        for (String p : List.of("kx72ab/shelf/sach/item/but-chi", "kx72ab/shelf/sach/item/vo-ghi", "kx72ab/shelf/do-choi/item/xe-go", "pq19zt/shelf/sach/item/tu-dien",
                "mm40vd/shelf/nha-bep/item/dao-thai", "mm40vd/shelf/do-choi/item/lego-nho")) {
            api(e, "GET", "/api/" + p, 200, item);
        }
        api(e, "GET", "/api/pq19zt/shelf/nha-bep/item/noi-inox", 404, "{\"error\":\"het\"}");
        api(e, "GET", "/api/kx72ab/shelf/export", 200, "{\"file\":\"a\",\"dung_luong\":1,\"kieu\":\"csv\"}");
        api(e, "GET", "/api/orders", 200, "[{\"don\":1,\"tong\":2,\"ngay\":3}]");
        e.setDestination("Quản trị > Người dùng");
        for (String u : List.of("binh", "an.nguyen", "chi_le", "dung")) {
            api(e, "GET", "/api/users/" + u, 200, "{\"username\":\"" + u + "\",\"vaiTro\":\"a\",\"phong\":\"b\"}");
        }
        api(e, "GET", "/api/users/me", 200, "{\"username\":\"binh\",\"vaiTro\":\"a\",\"phong\":\"b\"}");
        api(e, "GET", "/api/users/roster", 204, "");
        api(e, "GET", "/api/users/search", 200, "[{\"username\":\"a\",\"vaiTro\":\"b\",\"phong\":\"c\"}]");
        for (int i = 1041; i < 1046; i++) {
            api(e, "GET", "/api/orders/" + i, 200, "{\"id\":" + i + ",\"tong\":2,\"ngay\":3}");
        }
        e.sameApi().settleNow();
    }

    static void api(Engine e, String method, String path, int status, String body) {
        e.process(new Engine.Message(new Service("api.example.test", 443, true), V1613KeepOkTest.req(method, path), V1613KeepOkTest.resp(status, body),
                "https://api.example.test" + path), "Proxy", true, e.activeBranch().id());
    }

    private void shot(String name) throws Exception {
        Thread.sleep(1100);
        for (Window w : Window.getWindows()) {
            if (w instanceof JDialog d && d.isVisible()) {
                UiPreview.shotWindow(d, out.resolve(name + ".png").toFile());
            }
        }
    }

    private void on(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    private void dialog(String name, String path, Consumer<MarkDialog> then) throws Exception {
        MarkDialog[] d = new MarkDialog[1];
        on(() -> d[0] = MarkDialog.open(ui, new Marking.Where(SITE, path)));
        Thread.sleep(800);
        on(() -> then.accept(d[0]));
        shot(name);
        on(() -> d[0].frame().dialog.dispose());
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        String laf = System.getProperty("laf");
        if (laf != null) {
            javax.swing.UIManager.setLookAndFeel(laf);
            themythofcrawl.ui.theme.Theme.onThemeChanged();
        }
        Path root = Files.createTempDirectory("jcrawl-danh-dau");
        MarkPreview p = new MarkPreview(out, root);
        p.on(() -> p.ui.tick(true));
        Thread.sleep(700);
        UiPreview.shot(p.frame, out.resolve("bang.png").toFile());
        p.dialog("chua_chon", "/api/orders/1041", d -> { });
        p.dialog("tu_nhan", "/api/orders/1041", d -> d.field.click(2));
        p.dialog("ba_phan", "/api/kx72ab/shelf/sach/item/but-chi", d -> {
            d.field.click(1);
            d.field.click(3);
            d.field.click(5);
        });
        p.dialog("ten", "/api/users/binh", d -> d.field.click(2));
        p.dialog("canh_bao", "/api/users/binh", d -> {
            d.field.click(2);
            new javax.swing.Timer(300, x -> d.apart.turn(1)) {{ setRepeats(false); }}.start();
        });
        p.on(() -> MarkDialog.questions(p.ui));
        p.shot("cau_hoi");
        p.on(() -> Window.getWindows()[Window.getWindows().length - 1].dispose());
        MarkDialog[] d = new MarkDialog[1];
        p.on(() -> d[0] = MarkDialog.open(p.ui, new Marking.Where(SITE, "/api/kx72ab/shelf/sach/item/but-chi")));
        Thread.sleep(700);
        p.on(() -> List.of(1, 3, 5).forEach(d[0].field::click));
        Thread.sleep(700);
        p.on(() -> d[0].save.doClick());
        Thread.sleep(900);
        UiPreview.shot(p.frame, out.resolve("sau_khi_gop.png").toFile());
        p.on(() -> MarkDialogs.list(p.ui));
        p.shot("cac_mau");
        p.on(() -> List.of(Window.getWindows()).forEach(w -> {
            if (w instanceof JDialog) {
                w.dispose();
            }
        }));
        p.on(() -> MarkDialogs.why(p.ui, p.e.groups().get(0)));
        p.shot("vi_sao");
        p.on(() -> List.of(Window.getWindows()).forEach(w -> {
            if (w instanceof JDialog) {
                w.dispose();
            }
        }));
        // a workspace of before V_16.14
        FileStorage st = p.ws.create("Cong DVC", "cu");
        Path at = st.dir();
        p.e.open(st);
        api(p.e, "GET", "/api/orders/70001", 200, "{\"id\":70001,\"tong\":2,\"ngay\":3}");
        p.e.flush();
        themythofcrawl.app.V1614LinesTest.asBefore(at);
        p.e.open(p.ws.open(at));
        shop(p.e);
        p.on(() -> p.ui.tick(true));
        Thread.sleep(700);
        UiPreview.shot(p.frame, out.resolve("cu_bang.png").toFile());
        p.on(() -> MarkDialogs.upgrade(p.ui, null));
        p.shot("cu_xem_truoc");
        System.exit(0);
    }
}
