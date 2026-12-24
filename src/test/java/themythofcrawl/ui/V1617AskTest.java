package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Text;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: one frame for every question: the title is the job, the button says it too, and Enter never does what can not be taken back. */
class V1617AskTest {
    private static List<String> buttons(Ask.Sheet s) {
        return s.buttons.stream().map(JButton::getText).toList();
    }

    private static Ask.Sheet yesNo(String q) {
        return Ask.sheet(q, Text.EXT_NAME, JOptionPane.QUESTION_MESSAGE, Ask.options(JOptionPane.YES_NO_OPTION), 0);
    }

    @Test
    void theQuestionBecomesTheTitleAndTheButtonSaysWhatItDoes() {
        Ask.Said q = Ask.question("Xóa sheet 'Còn thiếu của B' khỏi sổ?", Text.EXT_NAME);
        assertEquals("Xóa sheet 'Còn thiếu của B' khỏi sổ", q.title());
        assertEquals("", q.body());
        assertEquals("Xóa", q.button());
        assertTrue(q.risky());
        q = Ask.question("Đếm lại từ 0 số lần gặp của mọi dòng trong a.xlsx?\nSố lần cũ mất.", null);
        assertEquals("Đếm lại từ 0 số lần gặp của mọi dòng trong a.xlsx", q.title());
        assertEquals("Số lần cũ mất.", q.body());
        assertEquals("Đếm lại", q.button());
        assertFalse(q.risky());
        q = Ask.question("Xóa vĩnh viễn workspace \"Cửa hàng\"? 24 API sẽ mất.", Text.EXT_NAME);
        assertEquals("Xóa vĩnh viễn", q.button());
        assertEquals("24 API sẽ mất.", q.body());
        q = Ask.question("Đưa mọi tùy chọn về mặc định?", Text.EXT_NAME);
        assertEquals("", q.button(), "\"Đưa\" alone says nothing");
        q = Ask.question("Ghi 3 tên lên server?", "Xác nhận round 3");
        assertEquals("Xác nhận round 3", q.title());
        assertEquals("Ghi 3 tên lên server?", q.body(), "a dialog with a title of its own keeps its words");
        assertEquals("Cần bạn xác nhận", Ask.question("x".repeat(200) + "?", "").title());
        assertEquals("", Ask.question("", "").body());
    }

    @Test
    void theMainButtonIsLastAndWhatCanNotBeTakenBackIsNotUnderEnter() {
        Ask.Sheet s = yesNo("Xóa bản #3?");
        assertEquals(List.of("Hủy", "Xóa"), buttons(s));
        assertEquals("Hủy", s.first.getText());
        assertEquals(Theme.current().danger.solidFill(), s.buttons.get(1).getBackground());
        s = yesNo("Gửi 12 request tới shop.example.test?");
        assertEquals("Hủy", s.first.getText());
        assertEquals(Theme.current().send.solidFill(), s.buttons.get(1).getBackground(), "orange: it really sends");
        s = yesNo("Tạo file chuẩn từ 12 API?");
        assertEquals("Tạo", s.first.getText());
        s = yesNo("Đưa mọi tùy chọn về mặc định?");
        assertEquals(List.of("Không", "Có"), buttons(s));
        s = Ask.sheet("Xóa nhánh 'A' thế nào?", "Xóa nhánh", JOptionPane.WARNING_MESSAGE, new String[] {"Xóa cả API", "Chuyển API lên trên", "Hủy"}, 1);
        assertEquals(List.of("Hủy", "Xóa cả API", "Chuyển API lên trên"), buttons(s), "the main one last, the way out first");
        assertEquals("Chuyển API lên trên", s.first.getText());
        s = Ask.sheet("Không nối được", Text.EXT_NAME, JOptionPane.ERROR_MESSAGE, Ask.options(JOptionPane.DEFAULT_OPTION), 0);
        assertEquals("Không làm được", s.root.getName());
        assertEquals(List.of("Đóng"), buttons(s));
        assertEquals("Đóng", s.first.getText());
    }

    @Test
    void aFieldIsNamedByTheTitleAndKeepsWhatWasThere() {
        Ask.Sheet s = Ask.input("Tên mẫu cột mới:", Text.EXT_NAME, null, "Mẫu của tôi");
        assertEquals("Tên mẫu cột mới", s.root.getName());
        assertEquals("Mẫu của tôi", ((JTextField) s.field).getText());
        assertEquals("Tên mẫu cột mới", s.field.getAccessibleContext().getAccessibleName());
        s = Ask.input("Tên của bạn, hiện ở cột Người làm. Máy khác trong nhóm tự đổi theo:", Text.EXT_NAME, null, null);
        assertEquals("Tên của bạn, hiện ở cột Người làm", s.root.getName());
        assertTrue(ListWorld.texts(s.root).contains("Máy khác trong nhóm tự đổi theo"), "" + ListWorld.texts(s.root));
        s = Ask.input("Sửa đường dẫn của nhánh đích (API trong nhánh này đổi theo):", Text.EXT_NAME, null, "");
        assertEquals("Sửa đường dẫn của nhánh đích", s.root.getName());
        assertTrue(ListWorld.texts(s.root).contains("(API trong nhánh này đổi theo)"), "" + ListWorld.texts(s.root));
        s = Ask.input("Mở workspace:", Text.EXT_NAME, new Object[] {"a", "b"}, "b");
        assertEquals("b", ((JComboBox<?>) s.field).getSelectedItem());
        s = Ask.input("x".repeat(300), Text.EXT_NAME, null, null);
        assertEquals("Nhập", s.root.getName());
        Ask.input("", null, null, null);
    }

    @Test
    void aFileGetsItsEndingOnlyWhenItHasNone() {
        FileNameExtensionFilter x = new FileNameExtensionFilter("Excel", "xlsx");
        assertEquals("a.xlsx", Ask.ending(new File("a"), x).getName());
        assertEquals("a.xls", Ask.ending(new File("a.xls"), x).getName());
        assertEquals("a", Ask.ending(new File("a"), null).getName());
        assertEquals(new File("thư mục", "a.xlsx"), Ask.ending(new File("thư mục", "a"), x));
    }

    // ------------------------------------------------------------------ on a screen
    private interface Look {
        void at(JDialog d) throws Exception;
    }

    /** Opens the question on the EDT, as the pages do, and looks at it from outside. */
    private static <T> T open(java.util.function.Function<JFrame, T> ask, Look look) throws Exception {
        AtomicReference<JFrame> f = new AtomicReference<>();
        AtomicReference<T> answer = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            JFrame x = new JFrame("Burp");
            x.setContentPane(new JPanel());
            x.setBounds(50, 50, 1200, 700);
            x.setVisible(true);
            f.set(x);
        });
        try {
            SwingUtilities.invokeLater(() -> answer.set(ask.apply(f.get())));
            JDialog d = null;
            for (int i = 0; i < 200 && d == null; i++) {
                Thread.sleep(20);
                for (Window w : Window.getWindows()) {
                    d = w instanceof JDialog x && x.isShowing() && x.getContentPane().getName() != null ? x : d;
                }
            }
            assertTrue(d != null, "the question did not open");
            Thread.sleep(120);
            look.at(d);
            JDialog dd = d;
            for (int i = 0; i < 100 && dd.isShowing(); i++) {
                Thread.sleep(20);
            }
            assertFalse(dd.isShowing(), "still open");
            SwingUtilities.invokeAndWait(() -> { });
            return answer.get();
        } finally {
            SwingUtilities.invokeAndWait(() -> f.get().dispose());
        }
    }

    private static void press(JDialog d, int key) throws Exception {
        SwingUtilities.invokeLater(() -> {
            java.awt.Component c = d.getFocusOwner() == null ? d.getRootPane() : d.getFocusOwner();
            for (int id : new int[] {KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED}) {
                c.dispatchEvent(new KeyEvent(c, id, System.currentTimeMillis(), 0, key, KeyEvent.CHAR_UNDEFINED));
            }
        });
    }

    @Test
    void escAndTheCrossSayNoAndEnterOnlyWhatIsSafe() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        java.util.function.Function<String, java.util.function.Function<JFrame, Integer>> q = s -> f -> Ask.showConfirmDialog(f, s, Text.EXT_NAME, JOptionPane.YES_NO_OPTION);
        assertEquals(JOptionPane.CLOSED_OPTION, open(q.apply("Tạo file?"), d -> press(d, KeyEvent.VK_ESCAPE)));
        assertEquals(JOptionPane.CLOSED_OPTION, open(q.apply("Tạo file?"), d -> SwingUtilities.invokeLater(d::dispose)));
        assertEquals(JOptionPane.YES_OPTION, open(q.apply("Tạo file?"), d -> press(d, KeyEvent.VK_ENTER)));
        assertEquals(JOptionPane.NO_OPTION, open(q.apply("Xóa bản #3?"), d -> press(d, KeyEvent.VK_ENTER)));
        assertNull(open(f -> Ask.showInputDialog(f, "Tên:", "cũ"), d -> press(d, KeyEvent.VK_ESCAPE)));
        assertEquals("cũ", open(f -> Ask.showInputDialog(f, "Tên:", "cũ"), d -> {
            assertTrue(d.getFocusOwner() instanceof JTextField, "ready to type: " + d.getFocusOwner());
            press(d, KeyEvent.VK_ENTER);
        }));
        assertEquals("b", open(f -> Ask.showInputDialog(f, "Mở workspace:", Text.EXT_NAME, JOptionPane.QUESTION_MESSAGE, null, new Object[] {"a", "b"}, "b"), d -> SwingUtilities.invokeLater(d.getRootPane().getDefaultButton()::doClick)));
    }

    @Test
    void allWordsAreSeenAndItStaysInsideTheScreen(@TempDir Path dir) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        String many = "Dòng này dài để xuống dòng nhiều lần, xem có bị cắt không. ".repeat(12);
        open(f -> Ask.showConfirmDialog(f, "Xóa bản #3?\n" + many, Text.EXT_NAME, JOptionPane.YES_NO_OPTION), d -> SwingUtilities.invokeAndWait(() -> {
            Rectangle screen = d.getGraphicsConfiguration().getBounds();
            assertTrue(screen.contains(d.getBounds()), "" + d.getBounds());
            themythofcrawl.ui.kit.WrappedText t = find(d.getContentPane());
            assertTrue(t.getHeight() >= t.getPreferredSize().height - 2, t.getHeight() + " of " + t.getPreferredSize().height);
            d.dispose();
        }));
        Files.writeString(dir.resolve("co.xlsx"), "cũ");
        open(f -> {
            javax.swing.JFileChooser c = Ask.fileChooser(dir.toFile());
            c.setFileFilter(new FileNameExtensionFilter("Excel", "xlsx"));
            c.setDialogType(javax.swing.JFileChooser.SAVE_DIALOG);
            c.setSelectedFile(dir.resolve("co").toFile());
            boolean[] done = {false};
            c.addActionListener(e -> done[0] = true);
            c.approveSelection();                                    // asks, and "Hủy" is under Enter
            assertFalse(done[0], "nothing is written over without a yes");
            return 0;
        }, d -> {
            assertEquals("Ghi đè file", d.getTitle());
            press(d, KeyEvent.VK_ENTER);
        });
    }

    private static themythofcrawl.ui.kit.WrappedText find(java.awt.Container in) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof themythofcrawl.ui.kit.WrappedText t && t.isVisible() && t.getText().length() > 100) {
                return t;
            }
            themythofcrawl.ui.kit.WrappedText k = c instanceof java.awt.Container x ? find(x) : null;
            if (k != null) {
                return k;
            }
        }
        return null;
    }
}
