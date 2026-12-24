package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;

/** V_16.16 "Đối chiếu" in a real window: the three dialogs, found and pressed the way a user finds them, and mouse and keys on the page. */
class V1616CompareDialogTest extends ComparePageBase {
    private JFrame f;

    @BeforeEach
    void window() throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless(), "cần màn hình");
        FakeTracking.edt(() -> {
            f = new JFrame("JCrawl");
            f.add(w.t.ui.root());
            f.setSize(1440, 820);
            f.setVisible(true);
        });
        w.idle();
    }

    @AfterEach
    void shut() throws Exception {
        if (f != null) {
            FakeTracking.edt(() -> {
                for (Window x : Window.getWindows()) {
                    x.dispose();
                }
            });
        }
    }

    // ------------------------------------------------------------------ finding things
    private static <T extends Component> List<T> all(Container in, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Component c : in.getComponents()) {
            if (type.isInstance(c) && c.isVisible()) {
                out.add(type.cast(c));
            }
            if (c instanceof Container k && c.isVisible()) {
                out.addAll(all(k, type));
            }
        }
        return out;
    }

    private static JButton button(Container in, String start) {
        return all(in, JButton.class).stream().filter(b -> b.getText() != null && b.getText().startsWith(start)).findFirst()
                .orElseThrow(() -> new AssertionError("không có nút " + start + ": " + all(in, JButton.class).stream().map(AbstractButton::getText).toList()));
    }

    private static String words(Container in) {
        StringBuilder s = new StringBuilder();
        for (JComponent c : all(in, JComponent.class)) {
            s.append(c instanceof JLabel l ? l.getText() : c instanceof javax.swing.text.JTextComponent t ? t.getText() : c instanceof AbstractButton b ? b.getText() : "").append('\n');
        }
        return s.toString();
    }

    /** The one dialog on the screen. */
    private JDialog dialog() throws Exception {
        w.idle();
        long end = System.currentTimeMillis() + 10_000;
        while (true) {
            JDialog d = CompareWorld.get(V1616CompareDialogTest::showing);
            if (d != null) {
                return d;
            }
            assertTrue(System.currentTimeMillis() < end, "không có hộp thoại nào mở");
            Thread.sleep(25);
        }
    }

    private static JDialog showing() {
        List<JDialog> l = new ArrayList<>();
        for (Window x : Window.getWindows()) {
            if (x instanceof JDialog d && d.isShowing()) {
                l.add(d);
            }
        }
        assertTrue(l.size() < 2, "một lúc chỉ một hộp thoại");
        return l.isEmpty() ? null : l.get(0);
    }

    private void closed(JDialog d) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        while (CompareWorld.get(d::isShowing)) {
            assertTrue(System.currentTimeMillis() < end, "hộp thoại không đóng: " + CompareWorld.get(() -> words(d)));
            Thread.sleep(25);
        }
        w.idle();
    }

    private static void enter(JDialog d) throws Exception {
        FakeTracking.edt(() -> d.getRootPane().getDefaultButton().doClick(0));
    }

    private static void esc(JDialog d) throws Exception {
        FakeTracking.edt(() -> {
            Object k = d.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke("ESCAPE"));
            assertNotNull(k, "Esc phải đóng hộp thoại");
            d.getRootPane().getActionMap().get(k).actionPerformed(null);
        });
    }

    private static void mouse(JTable t, int row, int column, int mods) {
        Rectangle c = t.getCellRect(row, column, true);
        for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
            t.dispatchEvent(new MouseEvent(t, id, System.currentTimeMillis(), InputEvent.BUTTON1_DOWN_MASK | mods, c.x + c.width / 2, c.y + c.height / 2, 1, false, MouseEvent.BUTTON1));
        }
    }

    private static int row(JTable t, int column, String text) {
        for (int r = 0; r < t.getRowCount(); r++) {
            if (String.valueOf(t.getValueAt(r, column)).contains(text)) {
                return r;
            }
        }
        throw new AssertionError("không có dòng " + text);
    }

    /** Nothing in the dialog is cut off or lies on something else. */
    private static void whole(JDialog d) {
        Rectangle in = new Rectangle(0, 0, d.getContentPane().getWidth(), d.getContentPane().getHeight());
        List<AbstractButton> l = new ArrayList<>(all(d.getContentPane(), AbstractButton.class));
        l.removeIf(b -> b.getText() == null || b.getText().isEmpty());
        List<Rectangle> at = new ArrayList<>();
        for (AbstractButton b : l) {
            Rectangle r = javax.swing.SwingUtilities.convertRectangle(b.getParent(), b.getBounds(), d.getContentPane());
            assertTrue(in.contains(r), b.getText() + " " + r + " ngoài " + in);
            assertTrue(b.getWidth() >= b.getPreferredSize().width, "chữ bị cắt: " + b.getText());
            at.forEach(o -> assertFalse(o.intersects(r), b.getText() + " đè lên nút khác"));
            at.add(r);
        }
    }

    // ------------------------------------------------------------------ hosts
    @Test
    void hosts() throws Exception {
        press(p.hosts);
        JDialog d = dialog();
        FakeTracking.edt(() -> whole(d));
        JTable t = all(d, JTable.class).get(0);
        SearchField s = all(d, SearchField.class).get(0);
        SegmentedToggle which = all(d, SegmentedToggle.class).get(0);
        assertEquals(100, CompareWorld.get(t::getRowCount).intValue());
        assertEquals("Đối chiếu 10 host", CompareWorld.get(() -> button(d, "Đối chiếu").getText()));

        FakeTracking.edt(() -> s.setText("*.example.test"));
        assertEquals(11, CompareWorld.get(t::getRowCount).intValue(), "mười host của dự án và host đăng nhập");
        FakeTracking.edt(() -> {
            Rectangle h = t.getTableHeader().getHeaderRect(0);
            t.getTableHeader().dispatchEvent(new MouseEvent(t.getTableHeader(), MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), InputEvent.BUTTON1_DOWN_MASK, h.x + 5, h.y + 5, 1, false, MouseEvent.BUTTON1));
            assertEquals("Đối chiếu 11 host", button(d, "Đối chiếu").getText());
            s.setText("khong co host nay");
            assertEquals(0, t.getRowCount());
            assertTrue(words(d).contains("Không có host nào khớp"));
            s.setText("sso");
            mouse(t, 0, 1, 0);
            assertEquals("Đối chiếu 10 host", button(d, "Đối chiếu").getText(), "bấm vào dòng là bỏ chọn");
            mouse(t, 0, 1, 0);
            s.setText("");
            which.setSelectedIndex(2, true);
            assertEquals(11, t.getRowCount(), "Đang chọn");
            which.setSelectedIndex(1, true);
            assertEquals(6, t.getRowCount(), "Trong scope");
        });
        FakeTracking.edt(() -> button(d, "Đối chiếu").doClick(0));
        closed(d);
        assertEquals(11, w.view().hosts().size());
        assertEquals("13/5/5/1/55 0 0", w.counts(), "ba API của host đăng nhập");
        assertEquals(11, w.t.engine.decisions().picked().size(), "nhớ cho workspace này");
        press(p.undo);
        assertEquals("10/5/5/1/55 0 0", w.counts());

        // by scope: the six hosts that are in it, and new ones by themselves later
        press(p.hosts);
        JDialog e = dialog();
        FakeTracking.edt(() -> button(e, "Chọn theo scope").doClick(0));
        assertEquals("Đối chiếu 6 host", CompareWorld.get(() -> button(e, "Đối chiếu").getText()));
        assertTrue(CompareWorld.get(() -> words(e)).contains("Đang theo scope của Burp"));
        enter(e);
        closed(e);
        assertTrue(w.t.engine.decisions().look().byScope());
        assertEquals(6, w.view().hosts().size());

        // nothing chosen: nothing to press; and going away changes nothing
        press(p.hosts);
        JDialog g = dialog();
        FakeTracking.edt(() -> {
            JTable h = all(g, JTable.class).get(0);
            all(g, SegmentedToggle.class).get(0).setSelectedIndex(2, true);
            for (int r = 0; r < h.getRowCount(); r++) {
                mouse(h, r, 1, 0);
            }
            assertFalse(button(g, "Chọn ít nhất 1 host").isEnabled());
            assertTrue(words(g).contains("Tính cả host đã chọn"), "chọn tay thì không còn theo scope");
        });
        esc(g);
        closed(g);
        assertEquals(6, w.view().hosts().size());
        assertTrue(w.t.engine.decisions().look().byScope());
    }

    /** What is left out of the history: files, OPTIONS, no reply. */
    @Test
    void whatCountsInTheHistory() throws Exception {
        w.past("12:00", "OPTIONS", CompareWorld.A, "/api/v1/preflight", 204, "");
        w.past("12:00", "GET", CompareWorld.A, "/static/app.js", 200, "");
        w.past("12:00", "GET", CompareWorld.A, "/api/v1/hangs", 0, "An");
        press(p.readNew);
        assertEquals("11/5/5/1/55 0 0", w.counts(), "request không có trả lời vẫn tính, trừ khi bỏ");
        press(p.hosts);
        JDialog a = dialog();
        FakeTracking.edt(() -> {
            all(a, JCheckBox.class).stream().filter(b -> b.getText().startsWith("Bỏ request không")).findFirst().orElseThrow().doClick(0);
            button(a, "Đối chiếu").doClick(0);
        });
        closed(a);
        assertEquals("10/5/5/1/55 0 0", w.counts());
        press(p.hosts);
        JDialog d = dialog();
        FakeTracking.edt(() -> {
            all(d, JCheckBox.class).forEach(b -> {
                assertTrue(b.isSelected(), b.getText());
                b.doClick(0);
            });
            button(d, "Đối chiếu").doClick(0);
        });
        closed(d);
        assertEquals("13/5/5/1/55 0 0", w.counts());
        for (String s : List.of("/api/v1/preflight", "/static/app.js", "/api/v1/hangs")) {
            assertNotNull(w.view().groups().get(Group.HISTORY).stream().filter(x -> x.template().equals(s)).findFirst().orElse(null), s);
        }
        press(p.hosts);
        JDialog e = dialog();
        assertTrue(CompareWorld.get(() -> all(e, JCheckBox.class).stream().noneMatch(AbstractButton::isSelected)), "nhớ lần chọn trước");
        esc(e);
        closed(e);
    }

    // ------------------------------------------------------------------ passing over
    @Test
    void ignoring() throws Exception {
        Entry x = w.must("POST", "/api/v1/coupons/check");
        w.act(() -> p.askIgnore(List.of(x)));
        JDialog d = dialog();
        FakeTracking.edt(() -> {
            whole(d);
            assertTrue(words(d).contains("Chỉ ẩn khỏi trang Đối chiếu, không xóa ở đâu cả"));
            assertTrue(words(d).contains("POST /api/v1/coupons/check"));
            assertTrue(all(d, JTextField.class).isEmpty(), "ô lý do chỉ hiện khi cần");
            all(d, SegmentedToggle.class).get(0).setSelectedIndex(3, true);
            JTextField t = all(d, JTextField.class).get(0);
            assertTrue(t.isEnabled());
            t.setText("đã có trong đợt trước");
            whole(d);
            button(d, "Bỏ qua").doClick(0);
        });
        closed(d);
        assertEquals("9/5/5/1/55 0 1", w.counts());
        assertEquals("đã có trong đợt trước", w.must("POST", "/api/v1/coupons/check").why());
        press(p.undo);
        assertEquals("10/5/5/1/55 0 0", w.counts());

        // the whole directory, also what comes later
        w.act(() -> p.askIgnore(List.of(w.view0().groups().get(Group.HISTORY).stream().filter(y -> y.template().equals("/api/v1/coupons/check")).findFirst().orElseThrow())));
        JDialog e = dialog();
        FakeTracking.edt(() -> {
            JRadioButton form = all(e, JRadioButton.class).get(1);
            assertEquals("Mọi API dạng này", form.getText());
            assertTrue(words(e).contains("/api/v1/coupons/*, mọi method, 2 API đang có"), words(e));
            form.doClick(0);
        });
        enter(e);
        closed(e);
        assertEquals("9/4/5/1/55 0 2", w.counts());
        w.past("14:31", "GET", CompareWorld.A, "/api/v1/coupons/mine", 200, "An");
        press(p.readNew);
        assertEquals("9/4/5/1/55 0 3", w.counts(), "API mới của thư mục đó cũng bỏ qua");

        // several at once: no directory is offered; leaving changes nothing
        w.act(() -> p.askIgnore(w.view0().groups().get(Group.SERVER)));
        JDialog g = dialog();
        FakeTracking.edt(() -> {
            assertEquals(1, all(g, JRadioButton.class).size());
            assertTrue(words(g).contains("Bỏ qua 5 API"));
        });
        esc(g);
        closed(g);
        assertEquals("9/4/5/1/55 0 3", w.counts());
    }

    // ------------------------------------------------------------------ pushing
    private JDialog pushing() throws Exception {
        group(Group.PUSH);
        w.act(() -> p.push(w.view0().groups().get(Group.PUSH)));
        return dialog();
    }

    @Test
    void pushingIsSeenFirst() throws Exception {
        JDialog d = pushing();
        FakeTracking.edt(() -> {
            whole(d);
            JTable t = all(d, JTable.class).get(0);
            assertEquals(5, t.getRowCount());
            assertEquals("Đẩy 3 API", button(d, "Đẩy").getText(), "bản 403 và bản chưa có response không tích sẵn");
            int bad = row(t, 2, "/api/v1/orders/{id}/refund"), none = row(t, 2, "/admin/api/users/{id}/role");
            assertTrue(String.valueOf(t.getValueAt(bad, 4)).contains("Chỉ có bản bị từ chối"));
            assertTrue(String.valueOf(t.getValueAt(none, 4)).contains("Chưa có response"));
            mouse(t, none, 1, 0);
            assertEquals("Đẩy 3 API", button(d, "Đẩy").getText(), "không có response thì không đẩy được");
            mouse(t, bad, 1, 0);
            assertEquals("Đẩy 4 API", button(d, "Đẩy").getText());
            mouse(t, bad, 1, 0);
            assertSame(button(d, "Hủy"), d.getRootPane().getDefaultButton(), "Enter lỡ tay không đẩy gì");
            assertTrue(words(d).contains("không xóa được từ JCrawl"));
        });
        enter(d);
        closed(d);
        assertEquals(List.of(), w.posts);
        JDialog e = pushing();
        esc(e);
        closed(e);
        assertEquals(List.of(), w.posts);
        assertEquals("10/5/5/1/55 0 0", w.counts());

        JDialog g = pushing();
        FakeTracking.edt(() -> button(g, "Đẩy").doClick(0));
        closed(g);
        w.until(v -> v.count(Group.SAME) == 58);
        assertEquals("10/2/5/1/58 0 0", w.counts());
        assertEquals(3, w.posts.size());
    }

    /** Between opening the page and pressing the button somebody else pushed one of them. */
    @Test
    void whatSomebodyElsePushedIsLeftOut() throws Exception {
        JDialog d = pushing();
        w.server("GET", CompareWorld.A, "/api/v1/notifications", "Thông báo", "Bình");
        FakeTracking.edt(() -> button(d, "Đẩy").doClick(0));
        List<String> told = new ArrayList<>();
        w.until(v -> {
            told.add(w.t.ui.toastPane.lastMessage());
            return v.count(Group.SAME) == 58;
        });
        closed(d);
        assertEquals("10/2/5/1/58 0 0", w.counts());
        assertEquals(2, w.posts.size(), "không đẩy trùng: " + w.posts);
        assertTrue(w.posts.stream().noneMatch(x -> x.contains("notifications")));
        assertTrue(told.stream().anyMatch(x -> x.contains("1 API người khác vừa đẩy nên đã bỏ ra")), told.toString());
    }

    @Test
    void theRoundCannotBeRead() throws Exception {
        JDialog d = pushing();
        w.t.down = true;
        FakeTracking.edt(() -> button(d, "Đẩy").doClick(0));
        long end = System.currentTimeMillis() + 15_000;
        while (!CompareWorld.get(() -> words(d)).contains("Chưa đẩy gì")) {
            assertTrue(System.currentTimeMillis() < end, CompareWorld.get(() -> words(d)));
            Thread.sleep(25);
        }
        assertTrue(CompareWorld.get(d::isShowing), "hộp thoại ở lại để thử tiếp");
        assertEquals(List.of(), w.posts);
        w.t.down = false;
        FakeTracking.edt(() -> {
            whole(d);
            assertTrue(button(d, "Đẩy").isEnabled());
            button(d, "Đẩy").doClick(0);
        });
        closed(d);
        assertEquals(3, w.posts.size());
    }

    @Test
    void nothingSetUpForPushing() throws Exception {
        FakeTracking.edt(() -> w.t.ui.autoPush.setElastic(new themythofcrawl.server.ElasticPush.Config("https", "", 443, "BASIC", "", "", "")));
        JDialog d = pushing();
        FakeTracking.edt(() -> {
            whole(d);
            assertTrue(words(d).contains("Chưa đẩy thẳng được: chưa có"), words(d));
            assertNotNull(button(d, "Mở cấu hình..."));
            assertEquals("Xuất 3 API ra file Logger++", button(d, "Xuất").getText());
        });
        esc(d);
        closed(d);
    }

    // ------------------------------------------------------------------ the page itself
    @Test
    void mouseAndKeys() throws Exception {
        FakeTracking.edt(() -> {
            JTable t = p.table.table;
            assertEquals(CompareWorld.D, t.getValueAt(0, CompareTable.METHOD));
            mouse(t, 0, CompareTable.TICK, 0);
            assertEquals(2, p.table.ticked().size(), "ô của host chọn cả host");
            mouse(t, 1, CompareTable.TICK, 0);
            assertEquals(1, p.table.ticked().size());
            mouse(t, 2, CompareTable.PATH, 0);
            assertEquals(1, p.table.ticked().size(), "bấm vào chữ chỉ để xem");
            Rectangle h = t.getTableHeader().getHeaderRect(CompareTable.TICK);
            t.getTableHeader().dispatchEvent(new MouseEvent(t.getTableHeader(), MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), InputEvent.BUTTON1_DOWN_MASK, h.x + 5, h.y + 5, 1, false, MouseEvent.BUTTON1));
            assertEquals(10, p.table.ticked().size());
        });
        w.idle();
        FakeTracking.edt(() -> {
            assertTrue(p.main.isShowing());
            assertEquals("Thêm 10 API vào extension", p.main.getText());
            p.table.untick();
        });
        w.idle();
        FakeTracking.edt(() -> assertFalse(p.main.isShowing(), "không chọn gì thì không có nút để bấm nhầm"));
        // typing in the search box: the page must not take the keys
        Predicate<Component> keeps = c -> c == p.search;
        FakeTracking.edt(() -> p.search.requestFocusInWindow());
        w.idle();
        if (CompareWorld.get(() -> p.search.isFocusOwner())) {           // needs a window that can have the focus
            for (char c : "cart".toCharArray()) {
                FakeTracking.edt(() -> p.search.dispatchEvent(new KeyEvent(p.search, KeyEvent.KEY_TYPED, System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, c)));
                w.idle();
                assertTrue(CompareWorld.get(() -> keeps.test(java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner())), "ô tìm mất chỗ gõ");
            }
            assertEquals("cart", CompareWorld.get(() -> p.search.getText()));
            assertEquals(2, CompareWorld.get(() -> p.table.shown()).size());
        }
    }

    /** Dark or light, wide or narrow: the bars stay one line and nothing is cut in half. */
    @Test
    void narrowWindows() throws Exception {
        for (int width : new int[] {1440, 1180, 1000, 860}) {
            FakeTracking.edt(() -> f.setSize(width, 720));
            w.act(() -> p.cards.choose(Group.PUSH));
            w.act(() -> p.table.tickAll());
            FakeTracking.edt(() -> {
                for (Container bar : new Container[] {p.source, p.bottom}) {
                    int last = 0;
                    List<Component> l = new ArrayList<>(List.of(bar.getComponents()));
                    l.removeIf(c -> !c.isVisible() || c.getWidth() == 0);
                    l.sort(java.util.Comparator.comparingInt(Component::getX));
                    for (Component c : l) {
                        assertTrue(c.getX() >= last, width + ": " + c + " đè lên cái trước");
                        assertTrue(c.getX() + c.getWidth() <= bar.getWidth(), width + ": " + c + " tràn ra ngoài");
                        last = c.getX() + c.getWidth();
                    }
                }
                assertTrue(p.main.isShowing() && p.main.getWidth() >= p.main.getPreferredSize().width, width + ": nút chính phải đủ chữ");
            });
            w.act(() -> p.table.untick());
        }
    }
}
