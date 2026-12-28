package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.swing.AbstractButton;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.client.ClientBook;
import themythofcrawl.client.Shared;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.project.ClientBoard.Group;
import themythofcrawl.project.ClientBoard.Say;
import themythofcrawl.project.ClientRound;

/** V_16.25: the windows of the page Khách hàng, clicked as a person does. */
class V1625ClientDialogTest {
    @TempDir
    Path dir;

    @BeforeEach
    void aScreenIsNeeded() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
    }

    @AfterEach
    void nothingStaysOpen() throws Exception {
        if (!GraphicsEnvironment.isHeadless()) {
            FakeTracking.edt(() -> {
                for (Window w : Window.getWindows()) {
                    w.dispose();
                }
            });
        }
    }

    private static List<AbstractButton> buttons(Container c) {
        List<AbstractButton> l = new ArrayList<>();
        for (Component k : c.getComponents()) {
            if (k instanceof AbstractButton b && b.isShowing()) {
                l.add(b);
            }
            if (k instanceof Container i) {
                l.addAll(buttons(i));
            }
        }
        return l;
    }

    private static JDialog top() {
        JDialog t = null;
        for (Window w : Window.getWindows()) {
            t = w instanceof JDialog d && d.isShowing() && !buttons(d).isEmpty() ? d : t;
        }
        return t;
    }

    /** Waits for the button in the window on top, and clicks it. */
    private static void click(String text) throws Exception {
        AbstractButton[] b = new AbstractButton[1];
        for (int i = 0; i < 500 && b[0] == null; i++) {
            FakeTracking.edt(() -> {
                JDialog d = top();
                b[0] = d == null ? null : buttons(d).stream().filter(x -> text.equals(x.getText()) && x.isEnabled()).findFirst().orElse(null);
            });
            Thread.sleep(10);
        }
        assertNotNull(b[0], "no button " + text + " in " + shown());
        SwingUtilities.invokeLater(() -> b[0].doClick(0));
        Thread.sleep(30);
        FakeTracking.edt(() -> { });
    }

    /** Chooses in the {@code n}-th row of words of the window on top. */
    private static void toggle(int n, int to) throws Exception {
        FakeTracking.edt(() -> all(top()).stream().filter(themythofcrawl.ui.kit.SegmentedToggle.class::isInstance).map(themythofcrawl.ui.kit.SegmentedToggle.class::cast).toList().get(n)
                .setSelectedIndex(to, true));
    }

    private static List<String> shown() throws Exception {
        return ListWorld.get(() -> top() == null ? List.<String>of() : ListWorld.texts(top()));
    }

    private static void until(java.util.concurrent.Callable<Boolean> c) throws Exception {
        for (int i = 0; i < 600 && !c.call(); i++) {
            Thread.sleep(10);
        }
        assertTrue(c.call(), "" + shown());
    }

    @Test
    void theFirstFileByMailFromTheFirstClick() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            SwingUtilities.invokeLater(() -> d.page().start.mail.doClick(0));
            until(() -> shown().contains("+5"));
            assertTrue(shown().stream().anyMatch(s -> s != null && s.startsWith("Câu 2, ảnh 2: chữ sẽ nhỏ")), "" + shown());
            click("Xem thử file");
            until(() -> shown().stream().anyMatch(s -> s != null && s.startsWith("Đã mở bản xem thử")));
            assertFalse(d.file().made(), "a look writes nothing");
            try (var l = Files.list(d.file().dir.resolve("xem-thu"))) {
                Path t = l.findFirst().orElseThrow();
                assertTrue(Shared.tag(Xlsx.readTag(t)) == null, "and is never taken for the real one");
            }
            toggle(0, 1);
            until(() -> shown().stream().anyMatch(s -> s != null && s.contains("chưa có bản tiếng Anh")));
            toggle(0, 0);
            until(() -> shown().stream().noneMatch(s -> s != null && s.contains("chưa có bản tiếng Anh")));
            click("Bảng");
            click("Tạo file");
            until(() -> d.file().made() && shown().contains("Mở thư mục có file"));
            Path f = Path.of(d.file().state().path);
            assertEquals(d.w.t.ui.project.store().dir().resolve("bao-cao").resolve("khach-hang").resolve("gui-khach").toRealPath(), f.getParent().toRealPath());
            assertEquals(ClientBook.Layout.TABLE, d.file().state().layout);
            assertEquals(Boolean.FALSE, d.file().state().online);
            assertTrue(shown().stream().anyMatch(s -> s != null && s.contains("kéo file vào mail")), "how it gets to the client: " + shown());
            toggle(1, 1);
            d.w.idle();
            assertTrue(d.file().state().each);
            click("Đóng");
            d.w.idle();
            assertEquals(5, d.count(Group.ASKED));

            d.ask("/api/v1/cart", "Câu thứ sáu?", 0);
            SwingUtilities.invokeLater(() -> d.page().update.doClick(0));
            until(() -> shown().contains("+1"));
            click("Cập nhật file");
            until(() -> d.file().state().turn == 2);
            d.w.idle();
            Path second = Path.of(d.file().state().path);
            assertTrue(second.getFileName().toString().endsWith("_lan2.xlsx"), second.toString());
            assertTrue(Files.exists(f), "the first one is still there");
            d.client(f, h -> h.answer(d.id(3), "Được, trong 24 giờ.", "Chị Hoa"));
            d.w.act(() -> d.page().take(f));
            d.w.idle();
            assertEquals(Say.ANSWER, ListWorld.get(() -> d.page().board().byId(d.id(3)).say()), "an answer in an older file counts too");
        }
    }

    @Test
    void aPictureWithSmallLettersIsCutToWhatMatters() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            SwingUtilities.invokeLater(() -> d.page().start.mail.doClick(0));
            until(() -> shown().contains("Cắt lấy phần chính..."));
            click("Cắt lấy phần chính...");
            click("Dùng ảnh đã cắt");
            until(() -> shown().contains("+5") && shown().stream().noneMatch(s -> s != null && s.contains("chữ sẽ nhỏ")));
            String two = d.item(2).images().get(1);
            byte[] shown = ListWorld.get(d.page()::album).shown(d.id(2), two), was = ListWorld.get(d.page()::album).picture(d.id(2), two);
            assertTrue(QaPictures.decode(shown).getWidth() < QaPictures.decode(was).getWidth(), "the picture of the project is as it was");
            click("Hủy");
        }
    }

    @Test
    void somebodyIsWritingSoItWaitsOrIsWrittenAnyway() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.write(Set.of(d.id(1)));
            click("Đóng");
            d.client(h -> h.answer(d.id(1), "Đúng.", "Chị Hoa"));
            SwingUtilities.invokeLater(() -> d.page().update.doClick(0));
            click("Cập nhật file");
            until(() -> shown().contains("Đợi rồi tự ghi"));
            click("Đợi rồi tự ghi");
            until(() -> top() == null);
            assertTrue(ListWorld.get(() -> ListWorld.texts(d.page().notices)).contains("Thôi, chưa ghi"));
            assertEquals(1, d.file().state().turn);
            SwingUtilities.invokeLater(() -> d.page().update.doClick(0));
            click("Cập nhật file");
            click("Vẫn ghi ngay");
            until(() -> d.file().state().turn == 2);
            d.w.idle();
            assertFalse(ListWorld.get(() -> ListWorld.texts(d.page().notices)).contains("Thôi, chưa ghi"));
            assertEquals("Đúng.", d.file().state().talks.get(d.id(1)).answer);
        }
    }

    @Test
    void questionsOfAnOldRoundComeAlongAndItsAnswersStillCount() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            Path round = d.round(4, 5);
            assertEquals(Say.ROUND, ListWorld.get(() -> d.page().board().byId(d.id(4)).say()));
            assertEquals(3, d.count(Group.OUT));
            SwingUtilities.invokeLater(() -> d.page().start.mail.doClick(0));
            until(() -> shown().contains("Đưa cả 2 câu đang chờ ở Vòng 1 vào file này") && shown().contains("+5"));
            click("Đưa cả 2 câu đang chờ ở Vòng 1 vào file này");
            until(() -> shown().contains("+3"));
            click("Đưa cả 2 câu đang chờ ở Vòng 1 vào file này");
            until(() -> shown().contains("+5"));
            click("Tạo file");
            until(() -> d.file().made());
            click("Đóng");
            d.w.idle();
            assertEquals(5, d.count(Group.ASKED), "one file for all of them");
            SwingUtilities.invokeLater(() -> d.page().round(d.id(4)));
            until(() -> ListWorld.get(() -> d.page().onRounds()));
            assertTrue(ListWorld.get(() -> d.page().rounds.list.getModel().getSize()) >= 1, round.toString());
            d.w.act(() -> d.page().back.doClick(0));
            assertFalse(ListWorld.get(() -> d.page().onRounds()));
        }
    }

    @Test
    void askingAgainPutsBothWordsIntoTheFile() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.writeAll();
            click("Đóng");
            d.client(h -> h.answer(d.id(3), "Hủy ở bước nào em?", "Anh Nam"));
            SwingUtilities.invokeLater(() -> d.page().reply(ListWorldLine.of(d, 3)));
            until(() -> shown().contains("Đưa vào lần cập nhật tới"));
            FakeTracking.edt(() -> {
                for (Component c : all(top())) {
                    if (c instanceof SidePane.Area a) {
                        a.setText("Khi đơn vị vận chuyển đã lấy hàng.");
                    }
                }
            });
            click("Đưa vào lần cập nhật tới");
            d.w.idle();
            assertEquals(Say.EDITED, ListWorld.get(() -> d.page().board().byId(d.id(3)).say()), "the client has not seen it yet");
            assertTrue(ListWorld.get(() -> d.page().update.getText()).startsWith("Cập nhật file"));
            assertEquals(2, d.item(3).thread().size());
            d.writeAll();
            assertEquals("", d.file().state().talks.get(d.id(3)).answer, "the cell is empty again");
            d.client(h -> h.answer(d.id(3), "Lúc đó thì không.", "Anh Nam"));
            assertEquals(Say.ANSWER, ListWorld.get(() -> d.page().board().byId(d.id(3)).say()));
        }
    }

    @Test
    void filesDroppedOnThePageGoWhereTheyBelong() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            Path round = d.round(4, 5);
            d.write(Set.of(d.id(1), d.id(2), d.id(3)));
            click("Đóng");
            Path back = dir.resolve("khách gửi lại.xlsx");
            V1617ClientStepsTest.excel(ClientRound.sharedFile(round), back, (sheet, rows) -> { });
            SwingUtilities.invokeLater(() -> d.page().take(back));
            until(() -> ListWorld.get(() -> d.page().onRounds()));
            d.w.idle();
            FakeTracking.edt(() -> {
                for (Window w : Window.getWindows()) {
                    if (w instanceof JDialog x) {
                        x.dispose();
                    }
                }
                d.page().back.doClick(0);
            });
            Path other = dir.resolve("bảng khác.xlsx");
            Files.write(other, Xlsx.write(List.of(new Xlsx.OutSheet("A", List.of("Tên"), List.of(List.of("x")), new int[] {20}))));
            SwingUtilities.invokeLater(() -> d.page().take(other));
            until(() -> shown().stream().anyMatch(s -> s != null && s.contains("Trong file này không có câu hỏi nào của dự án")));
            assertEquals(5, d.count(Group.ASKED), "three in the shared file, two in the one of their own, as before");
        }
    }

    @Test
    void aFileOfAnotherMachineOfTheTeamIsTakenOver() throws Exception {
        Path made;
        try (ClientDesk d = new ClientDesk(Files.createDirectories(dir.resolve("a"))).five().show()) {
            d.write(Set.of(d.id(1), d.id(2)));
            click("Đóng");
            made = Path.of(d.file().state().path);
        }
        try (ClientDesk d = new ClientDesk(Files.createDirectories(dir.resolve("b"))).five().show()) {
            SwingUtilities.invokeLater(() -> d.page().take(made));
            until(() -> shown().stream().anyMatch(s -> s != null && s.contains("một máy khác trong nhóm")));
            click("Dùng");
            until(() -> d.file().made());
            d.w.idle();
            assertEquals(made.toString(), d.file().state().path);
        }
    }

    private static List<Component> all(Container c) {
        List<Component> l = new ArrayList<>();
        for (Component k : c.getComponents()) {
            l.add(k);
            if (k instanceof Container i) {
                l.addAll(all(i));
            }
        }
        return l;
    }

    private static final class ListWorldLine {
        static themythofcrawl.project.ClientBoard.Line of(ClientDesk d, int no) {
            return d.page().board().byId(d.id(no));
        }
    }
}
