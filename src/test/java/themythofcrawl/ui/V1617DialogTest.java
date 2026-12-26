package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: every window closes with Esc, fits a 1366 x 768 screen, and Enter in it neither sends nor deletes. */
class V1617DialogTest {
    // ------------------------------------------------------------------ the rules, without a screen
    @Test
    void enterPressesTheOneMainButtonAndNeverWhatSendsOrDeletes() {
        JPanel p = new JPanel();
        JButton save = Ui.solidPrimary("Lưu", null, () -> { }), send = Ui.solidSend("Tiếp", null, () -> { }), close = Ui.secondaryBtn("Đóng", null, () -> { });
        p.add(close);
        assertNull(WindowHabits.main(p), "nothing filled, nothing to press");
        p.add(send);
        assertNull(WindowHabits.main(p), "orange sends");
        JPanel in = new JPanel();
        in.add(save);
        p.add(in);
        assertSame(save, WindowHabits.main(p));
        JButton other = Ui.accent("Áp dụng", t -> t.accent, () -> { });
        p.add(other);
        assertNull(WindowHabits.main(p), "two of them: which one is a guess");
        p.remove(other);
        for (String s : List.of("Lưu và gửi", "Gửi ngay", "Đẩy 3 request", "Ghi lên server", "Xóa hẳn", "Khôi phục mục đã chọn", "Đổi ID & Gửi")) {
            save.setText(s);
            assertNull(WindowHabits.main(p), s);
        }
        for (String s : List.of("Lưu", "Tạo file", "Áp dụng", "Đổi STT", "Nạp file")) {
            save.setText(s);
            assertSame(save, WindowHabits.main(p), s);
        }
        save.setVisible(false);
        assertNull(WindowHabits.main(p));
    }

    @Test
    void aSizeIsKeptUnderTheNameWithoutNumbersAndNonsenseIsNotTaken() {
        Map<String, String> m = new HashMap<>();
        WindowHabits.sizes(m::get, m::put);
        try {
            assertEquals("tao-file-gui-khach", WindowHabits.name("Tạo file gửi khách, vòng 3"));
            assertEquals(WindowHabits.name("Tạo file gửi khách, vòng 3"), WindowHabits.name("Tạo file gửi khách, vòng 12"));
            assertEquals("", WindowHabits.name(""));
            assertNull(WindowHabits.kept("a"));
            WindowHabits.keep("a", new Dimension(800, 500));
            assertEquals(new Dimension(800, 500), WindowHabits.kept("a"));
            for (String bad : List.of("", "x", "800", "800x", "ax5", "10x10", "-900x-900", "99999999999x5")) {
                m.replaceAll((k, v) -> bad);
                assertNull(WindowHabits.kept("a"), bad);
            }
            Rectangle small = new Rectangle(0, 0, 1000, 600);
            assertEquals(new Dimension(1000, 600), WindowHabits.within(new Dimension(1200, 900), small));
            assertEquals(new Dimension(300, 200), WindowHabits.within(new Dimension(300, 200), small));
        } finally {
            WindowHabits.sizes(k -> null, (k, v) -> { });
        }
    }

    @Test
    void whatIsHalfTypedComesBackAndASavedOrSecretOneDoesNot() {
        WindowHabits.saved("");
        JTextArea a = new JTextArea("cũ");
        assertFalse(WindowHabits.draft(a, "note:1"));
        a.setText("cũ, thêm chữ");
        JTextArea again = new JTextArea("cũ");
        assertTrue(WindowHabits.draft(again, "note:1"));
        assertEquals("cũ, thêm chữ", again.getText());
        JTextArea other = new JTextArea("");
        assertFalse(WindowHabits.draft(other, "note:2"), "another thing has its own words");
        assertEquals("", other.getText());
        again.setText("cũ");
        JTextArea third = new JTextArea("cũ");
        assertFalse(WindowHabits.draft(third, "note:1"), "typed back to what it was: no draft");
        third.setText("mới");
        WindowHabits.saved("note:1");
        assertFalse(WindowHabits.draft(new JTextArea("cũ"), "note:1"));
        JPasswordField p = new JPasswordField();
        WindowHabits.draft(p, "pass");
        p.setText("bi-mat");
        JPasswordField q = new JPasswordField();
        assertFalse(WindowHabits.draft(q, "pass"));
        assertEquals(0, q.getPassword().length, "a password is never kept");
    }

    // ------------------------------------------------------------------ every window, on a screen
    private static Map<String, Runnable> windows(ListWorld w) {
        MainPanel ui = w.t.ui;
        Component at = ui.root();
        ApiGroup g = w.t.engine.groups().stream().filter(x -> x.path().equals("/api/v1/cart/items") && x.method().equals("POST")).findFirst().orElseThrow();
        Map<String, Runnable> m = new LinkedHashMap<>();
        m.put("lam-chung", () -> TeamForm.open(ui));
        m.put("cua-nguoi-khac", () -> TheirsForm.open(ui, null));
        m.put("bao-cao", () -> ui.exportPage.openReview("project"));
        m.put("bao-cao-khach", () -> ui.exportPage.openReview("client"));
        m.put("goi-y-gop", () -> new MergeDialog(ui, themythofcrawl.excel.PatternSuggest.suggest(java.util.stream.Stream.of("lan", "minh", "tuan", "hoa")
                .map(x -> new String[] {"GET", "/api/v1/khach/" + x + "/diem"}).toList(), 2, java.util.Set.of())).frame.show());
        m.put("sao-luu", () -> SavesDialog.open(ui));
        m.put("sheet-hong", () -> SavesDialog.SheetRepair.open(ui));
        m.put("ghi-khac-nhau", () -> {
            V1617SavesDialogTest.conflict(w, "/api/v1/cart", "DONE", "DENIED");
            OddDialog.open(ui);
        });
        m.put("stt", () -> SttDialog.open(ui, SttDialog.ANEW));
        m.put("placeholder", () -> PathRuleForm.open(ui, null, () -> { }));
        m.put("server", () -> TrackingDialog.open(ui, ui.tracking));
        m.put("tu-day", () -> AutoPushDialog.open(ui));
        m.put("kieu-ten", () -> ServerEditor.manageStyles(ui));
        m.put("ten-server", () -> ServerEditor.nameMany(ui, ui.tracking.items()));
        m.put("ghi-server", () -> ServerEditor.ask(ui, "Ghi lên server", "Sửa tên", ui.tracking.place(),
                ui.tracking.items().stream().map(i -> themythofcrawl.server.WriteLog.Want.of(i, Map.of("name", "Home > Giỏ hàng", "owner", "lan"))).toList(), ""));
        m.put("thong-ke-server", () -> new ServerDialogs.Stats(ui, ui.tracking.items(), null, (a, b) -> { }).frame.show());
        m.put("bao-loi", () -> IssueForm.open(ui, at, "test"));
        m.put("them-nhanh", () -> BranchForm.add(ui, ListWorld.CART));
        m.put("loai-nhanh", () -> BranchForm.edit(ui, ListWorld.CART, true));
        m.put("quan-ly-loai", () -> KindsForm.open(ui));
        m.put("luat-chan", () -> GateRuleForm.api(ui, g, null));
        m.put("luat-nhanh", () -> GateRuleForm.branch(ui, ListWorld.CART, null));
        m.put("nhat-ky-chan", () -> GateLogForm.open(ui));
        m.put("thu-luat", () -> GateTryForm.open(ui));
        m.put("hang-cho", () -> ui.queue.show());
        m.put("gui-vai-tro", () -> SendForm.choose(ui, List.of(g), "test", true));
        m.put("xoa-nhanh", () -> BranchDelete.ask(ui, ListWorld.CART));
        m.put("doi-ten-nhanh", () -> BranchForm.edit(ui, ListWorld.CART, false));
        m.put("soan-request", () -> ComposerForm.open(at, ui.engine, g, null, null));
        m.put("pham-vi", () -> ScopeForm.open(ui, false, themythofcrawl.model.RoleScopes.Scope.BRANCH, List.of(ListWorld.CART), List.of(g), null));
        m.put("nhan", () -> TagForm.open(ui));
        m.put("dong-bo", () -> ui.openOldTeam());
        m.put("mo-du-an", ui::openProjectDialog);
        m.put("du-an-moi", ui::newProject);
        m.put("xuat-har", () -> HarForm.open(ui));
        m.put("nguon-goc", () -> CopiesForm.open(ui, g));
        m.put("cach-gui-lai", () -> ResendForm.open(ui, g, List.of(), null));
        m.put("kho-id", () -> IdsForm.open(ui, null));
        m.put("doi-id", () -> SwapIdForm.open(ui, ui.engine.groups().stream().filter(x -> x.path().endsWith("/88")).findFirst().orElseThrow(), g.results(), null));
        m.put("cac-mau", () -> MarkDialogs.list(ui));
        m.put("ban-con", () -> CarryDialogs.makeChild(ui));
        m.put("xuat-workspace", () -> CarryDialogs.export(ui));
        m.put("ban-con-ngoai", () -> CarryDialogs.children(ui));
        m.put("gop-khac", () -> CarryDialogs.mergeOther(ui));
        m.put("tai-khoan", () -> AccountDialogs.list(ui, null));
        m.put("nap-lai", () -> BaselineDialog.open(ui));
        m.put("dien-file-khach", () -> {
            try {
                new FillDialog(ui).start(V1618FillFormTest.client(w.dir.resolve("Danh sach API dot 2.xlsx")));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        m.put("sua-tay", () -> {
            try {
                w.t.ui.project.sync().writeExcel();
                V1618HandFormTest.typed(w);
                w.t.ui.project.sync().myExcel().look();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            new HandDialog(ui).start();
        });
        m.put("chuyen-nhanh", () -> BranchPicker.open(ui, BranchPicker.move(ui, List.of(g)), x -> { }));
        m.put("cot-bang", () -> ListColumnsDialog.open(ui.listPage));
        return m;
    }

    private static List<JDialog> showing() {
        List<JDialog> l = new ArrayList<>();
        for (Window x : Window.getWindows()) {
            if (x instanceof JDialog d && d.isShowing()) {
                l.add(d);
            }
        }
        return l;
    }

    private static JDialog wait(int ms) throws Exception {
        for (int i = 0; i < ms / 20; i++) {
            List<JDialog> l = showing();
            if (!l.isEmpty()) {
                return l.get(l.size() - 1);
            }
            Thread.sleep(20);
        }
        return null;
    }

    @Test
    void everyWindowClosesWithEscFitsTheScreenAndEnterSendsNothing(@TempDir Path dir) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        String only = System.getProperty("only", ""), pics = System.getProperty("pics");
        List<String> bad = new ArrayList<>();
        try (ListWorld w = new ListWorld().open(dir)) {
            w.t.put("3", V117ServerTest.line("7001", "3", "GET", "https://shop.example.test/api/v1/cart", 200, "an", "gio-hang", 1));
            w.t.fetch();
            JFrame f = new JFrame("Burp");
            FakeTracking.edt(() -> {
                f.setContentPane((JPanel) w.t.ui.root());
                f.setBounds(0, 0, 1366, 728);
                f.setVisible(true);
            });
            try {
                for (Map.Entry<String, Runnable> x : windows(w).entrySet()) {
                    if (!only.isEmpty() && !List.of(only.split(",")).contains(x.getKey())) {
                        continue;
                    }
                    AtomicReference<Throwable> died = new AtomicReference<>();
                    SwingUtilities.invokeLater(() -> {
                        try {
                            x.getValue().run();
                        } catch (Throwable e) {
                            died.set(e);
                        }
                    });
                    JDialog d = wait(4000);
                    if (d == null) {
                        bad.add(x.getKey() + ": nothing opened " + died.get());
                        continue;
                    }
                    Thread.sleep(pics == null ? 60 : 500);
                    for (int i = 0; i < 150 && !ListWorld.get(() -> ready(d)); i++) {       // the desktop hands the focus over when it gets to it
                        Thread.sleep(20);
                    }
                    FakeTracking.edt(() -> look(x.getKey(), d, bad));
                    if (pics != null) {
                        FakeTracking.edt(() -> shot(d, new File(pics, x.getKey() + ".png")));
                    }
                    esc(d);
                    for (int i = 0; i < 100 && d.isShowing(); i++) {
                        Thread.sleep(20);
                    }
                    if (d.isShowing()) {
                        bad.add(x.getKey() + ": Esc does not close it");
                        FakeTracking.edt(d::dispose);
                    }
                    for (JDialog left : showing()) {
                        bad.add(x.getKey() + ": leaves \"" + left.getTitle() + "\" open");
                        FakeTracking.edt(left::dispose);
                    }
                }
            } finally {
                FakeTracking.edt(f::dispose);
            }
        }
        assertTrue(bad.isEmpty(), String.join("\n", bad));
    }

    /** A large Excel file takes seconds to read: nobody has to sit that out. What writes is not left unseen. */
    @Test
    void aWindowThatOnlyReadsCanBeLeftMeanwhile(@TempDir Path dir) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        try (ListWorld w = new ListWorld().open(dir)) {
            for (boolean reads : new boolean[] {true, false}) {
                java.util.concurrent.CountDownLatch slow = new java.util.concurrent.CountDownLatch(1), ran = new java.util.concurrent.CountDownLatch(1);
                java.util.concurrent.atomic.AtomicInteger done = new java.util.concurrent.atomic.AtomicInteger();
                DialogFrame f = ListWorld.get(() -> {
                    DialogFrame x = new DialogFrame(w.t.ui, "Thử", "", 400);
                    JButton close = x.closeButton("Đóng"), go = Ui.solidPrimary("Lưu", null, () -> { });
                    x.right(close, go);
                    x.show();
                    java.util.concurrent.Callable<String> long1 = () -> {
                        slow.await();
                        ran.countDown();
                        return "";
                    };
                    if (reads) {
                        x.look("Đang đọc", long1, r -> done.incrementAndGet());
                    } else {
                        x.work("Đang ghi", long1, r -> done.incrementAndGet());
                    }
                    assertEquals(reads, close.isEnabled());
                    assertFalse(go.isEnabled());
                    x.close();
                    assertEquals(!reads, x.dialog.isShowing());
                    return x;
                });
                slow.countDown();
                assertTrue(ran.await(5, java.util.concurrent.TimeUnit.SECONDS));
                for (int i = 0; i < 100 && ListWorld.get(f::busy); i++) {
                    Thread.sleep(20);
                }
                assertEquals(reads ? 0 : 1, done.get(), "what was read for a window that is gone is dropped");
                FakeTracking.edt(f::close);
                assertFalse(ListWorld.get(() -> f.dialog.isShowing()));
            }
        }
    }

    @Test
    void whatEnterMayPress() {
        for (String x : List.of("Ghi 3 dòng lên server", "Gửi tới site", "Đẩy 2 API chưa đẩy", "Xóa hẳn", "Lưu và gửi", "Khôi phục...")) {
            assertTrue(WindowHabits.sends(x), x);
        }
        for (String x : List.of("Chưa ghi", "Chưa đẩy", "Không gửi", "Để sau", "Lưu", "Đóng")) {
            assertTrue(!WindowHabits.sends(x), x);
        }
    }

    /** V_16.20: the review opens while its table is still read: the field to look for something opens later and takes the focus then, but never from the user. */
    @Test
    void aFieldThatOpensLaterIsReadyToTypeUnlessTheUserWentElsewhere(@TempDir Path dir) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        try (ListWorld w = new ListWorld().open(dir)) {
            for (boolean elsewhere : new boolean[] {false, true}) {
                javax.swing.JTextField field = new javax.swing.JTextField(10);
                JButton other = new JButton("Bảng khác");
                FakeTracking.edt(() -> {
                    JPanel p = new JPanel();
                    p.add(other);
                    p.add(field);
                    field.setEnabled(false);
                    DialogFrame f = new DialogFrame(w.t.ui, "Thử", "", 500);
                    f.add(p);
                    JButton run = new JButton("Duyệt");
                    run.setEnabled(false);
                    f.right(f.closeButton("Hủy"), run).enter(run);
                    f.show();
                });
                JDialog d = wait(4000);
                for (int i = 0; i < 100 && !ListWorld.get(() -> d.getMostRecentFocusOwner() instanceof JButton b && b.getText().equals("Hủy")); i++) {
                    Thread.sleep(20);
                }
                if (elsewhere) {
                    FakeTracking.edt(other::requestFocusInWindow);
                    for (int i = 0; i < 100 && !ListWorld.get(() -> d.getMostRecentFocusOwner() == other); i++) {
                        Thread.sleep(20);
                    }
                }
                FakeTracking.edt(() -> field.setEnabled(true));
                Component want = elsewhere ? other : field;
                for (int i = 0; i < 100 && !ListWorld.get(() -> d.getMostRecentFocusOwner() == want); i++) {
                    Thread.sleep(20);
                }
                assertTrue(ListWorld.get(() -> d.getMostRecentFocusOwner() == want), "elsewhere: " + elsewhere);
                FakeTracking.edt(d::dispose);
            }
        }
    }

    /** The user can type at once, when there is something to type in; or choose at once, where the window is about choosing. */
    private static boolean ready(JDialog d) {
        Component field = DialogFrame.firstField(d.getContentPane());
        return field == null || !field.isShowing() || d.getMostRecentFocusOwner() instanceof JTextComponent
                || d.getMostRecentFocusOwner() instanceof themythofcrawl.ui.kit.PickGrid || d.getMostRecentFocusOwner() instanceof javax.swing.JList;
    }

    private static void look(String name, JDialog d, List<String> bad) {
        Rectangle screen = d.getGraphicsConfiguration().getBounds(), b = d.getBounds();
        if (!screen.contains(b)) {
            bad.add(name + ": " + b.width + "x" + b.height + " at " + b.x + "," + b.y + " is outside the screen " + screen.width + "x" + screen.height);
        }
        JButton enter = d.getRootPane().getDefaultButton();
        if (enter != null && (WindowHabits.sends(enter.getText()) || enter.getBackground().equals(Theme.current().danger.solidFill()))) {
            bad.add(name + ": Enter presses \"" + enter.getText() + "\"");
        }
        Component focus = d.getMostRecentFocusOwner();
        if (!ready(d)) {
            bad.add(name + ": not ready to type, the focus is on " + (focus == null ? null : focus.getClass().getName() + " \"" + focus.getAccessibleContext().getAccessibleName() + "\""));
        }
        if (d.getTitle().isBlank() || d.getTitle().matches(".*(V_\\d|v\\d+\\.\\d).*")) {
            bad.add(name + ": title \"" + d.getTitle() + "\"");
        }
        cut(name, d.getContentPane(), bad);
    }

    /** A button whose words do not fit in it. */
    private static void cut(String name, Container in, List<String> bad) {
        for (Component c : in.getComponents()) {
            if (c instanceof JButton b && b.isShowing() && b.getText() != null && b.getText().length() > 1 && b.getWidth() < b.getPreferredSize().width - 1 && b.getClass().getName().contains("themythofcrawl.ui")) {
                bad.add(name + ": \"" + b.getText() + "\" is cut, " + b.getWidth() + " of " + b.getPreferredSize().width);
            }
            if (c instanceof Container k) {
                cut(name, k, bad);
            }
        }
    }

    private static void esc(JDialog d) throws Exception {
        SwingUtilities.invokeLater(() -> {
            Component c = d.getMostRecentFocusOwner() == null ? d.getRootPane() : d.getMostRecentFocusOwner();
            KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(c, new KeyEvent(c, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED));
        });
    }

    private static void shot(JDialog d, File to) {
        try {
            to.getParentFile().mkdirs();
            Container c = d.getRootPane();
            BufferedImage i = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = i.createGraphics();
            c.paint(g);
            g.dispose();
            ImageIO.write(i, "png", to);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
