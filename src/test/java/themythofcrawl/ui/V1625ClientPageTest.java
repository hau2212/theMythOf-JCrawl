package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.client.Asks;
import themythofcrawl.client.ClientBook;
import themythofcrawl.client.SharedFile;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientBoard.Group;
import themythofcrawl.project.ClientBoard.Line;
import themythofcrawl.project.ClientBoard.Say;

/** V_16.25: the page Khách hàng with one file for all questions, from the first time to the last answer. */
class V1625ClientPageTest {
    @TempDir
    Path dir;

    private static Map<Integer, Say> says(ClientDesk d) throws Exception {
        return d.get(p -> p.board().all.stream().filter(l -> l.no() > 0).collect(Collectors.toMap(Line::no, Line::say)));
    }

    private static Line line(ClientDesk d, int no) throws Exception {
        return d.get(p -> p.board().byId(d.id(no)));
    }

    private static boolean want(ClientDesk d, java.awt.Component c) throws Exception {
        return ListWorld.get(() -> d.w.t.ui.shell.wanted(c));
    }

    private static List<String> notices(ClientDesk d) throws Exception {
        return d.get(p -> ListWorld.texts(p.notices));
    }

    @Test
    void theFirstTimeAsksHowTheClientAnswersAndNothingElse() throws Exception {
        try (ClientDesk d = new ClientDesk(dir)) {
            d.w.t.engine.removeQa(V1617QaPageTest.api(d.w, "/api/v1/users"), d.id(1));
            d.w.act(() -> d.w.t.ui.qaPage.latest());
            d.show();
            assertEquals("Viết câu hỏi", d.get(p -> p.emptyMain.getText()));
            assertTrue(d.is(p -> p.emptyMain.isVisible() && !p.start.isVisible()));
            d.five();
            assertTrue(d.is(p -> p.start.isVisible()), "both ways are offered");
            for (javax.swing.AbstractButton c : List.of(d.page().update, d.page().take, d.page().undo, d.page().back)) {
                assertFalse(want(d, c), "nothing to do with a file that is not there: " + c.getText());
            }
            assertTrue(d.get(ClientPage::ready));
            assertNull(d.file().state().online, "nobody has chosen yet");
        }
    }

    @Test
    void aQuestionGoesThroughAllFourGroups() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            assertEquals(5, d.count(Group.OUT));
            d.w.act(() -> d.page().table.flip(d.id(5)));
            d.write(Set.of(d.id(1), d.id(2), d.id(3), d.id(4)));
            assertEquals(Map.of(1, Say.WAITS, 2, Say.WAITS, 3, Say.WAITS, 4, Say.WAITS, 5, Say.FRESH), says(d));
            assertEquals(QaItem.Status.SENT, d.item(2).status(), "the project knows that it waits for the client");
            assertEquals(QaItem.Status.OPEN, d.item(5).status());
            assertFalse(want(d, d.page().take), "nothing has come yet");
            d.client(h -> {
                h.answer(d.id(2), "Giữ 30 phút.", "Chị Hoa");
                h.answer(d.id(3), "Hủy ở bước nào em?", "Anh Nam");
            });
            assertEquals(Say.ANSWER, says(d).get(2));
            assertEquals(Say.ASKS_BACK, says(d).get(3));
            assertTrue(want(d, d.page().take));
            assertEquals("Nhận 1 câu trả lời", d.get(p -> p.take.getText()), "a question of the client is not an answer");
            assertEquals(d.id(2), d.get(p -> p.table.picked().get(0)), "what comes next is picked");
            assertTrue(d.get(p -> ListWorld.texts(p.side)).containsAll(List.of("Giữ 30 phút.", "Nhận câu này", "Hỏi lại...")), "" + d.get(p -> ListWorld.texts(p.side)));

            d.w.act(() -> d.page().take.doClick(0));
            assertEquals("Giữ 30 phút.", d.item(2).answer());
            assertEquals(QaItem.Status.ANSWERED, d.item(2).status());
            assertEquals(Say.DONE, says(d).get(2));
            d.w.act(() -> d.page().undo());
            assertEquals(Say.ANSWER, says(d).get(2), "one click back");
            assertEquals("", d.item(2).answer());
            d.w.act(() -> d.page().take(List.of(d.page().board().byId(d.id(2)))));

            d.writeAll();
            assertEquals(List.of(1, 1, 3), d.get(p -> List.of(p.board().count(Group.DONE), p.board().count(Group.NEWS), p.board().count(Group.ASKED))), "" + says(d));
            assertEquals(2, d.file().state().turn);
            assertTrue(d.file().state().talks.get(d.id(5)).in);
        }
    }

    @Test
    void whatIsNotTickedStaysOutAlsoAfterBurpIsStartedAgain() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.write(Set.of(d.id(1)));
            assertEquals("Cập nhật file, thêm 4 câu...", d.get(p -> p.update.getText()));
            d.w.act(() -> d.page().table.flip(d.id(4)));
            assertEquals("Cập nhật file, thêm 3 câu...", d.get(p -> p.update.getText()));
            assertEquals(Set.of(d.id(4)), d.file().state().held);
            d.w.act(() -> d.page().reload());
            d.w.act(() -> d.page().wake());
            d.w.idle();
            assertFalse(d.is(p -> p.ticked(d.id(4))), "it is remembered with the file");
            assertTrue(d.is(p -> p.ticked(d.id(5))));
            d.w.act(() -> d.page().table.flip(d.id(4)));
            assertEquals(Set.of(), d.file().state().held);
        }
    }

    /** The project was synchronised in the very moment the file was read: the rounds have to be read again first, and then the state of a question is told. */
    @Test
    void aQuestionIsToldItsStateAlsoWhenTheProjectWasJustRead() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.write(Set.of(d.id(1)));
            assertEquals(QaItem.Status.SENT, d.item(1).status());
            d.w.act(() -> {
                QaItem q = d.item(1);
                new QaLocal(d.w.t.ui).put(q.withStatus(QaItem.Status.OPEN));
                d.page().rounds.reload();
                d.page().read();
            });
            d.w.idle();
            assertEquals(QaItem.Status.SENT, d.item(1).status());
        }
    }

    @Test
    void aQuestionCanBeTakenOutAgain() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.writeAll();
            assertFalse(d.is(p -> p.update.isEnabled() && p.update.getText().contains("thêm")));
            d.w.act(() -> d.page().hold(d.id(4), true));
            assertEquals(Say.LEAVES, says(d).get(4));
            d.w.act(() -> d.page().hold(d.id(4), false));
            assertEquals(Say.WAITS, says(d).get(4));
            d.w.act(() -> d.page().hold(d.id(4), true));
            d.write(Set.of(d.id(1), d.id(2), d.id(3), d.id(5)));
            assertEquals(Say.FRESH, says(d).get(4));
            assertFalse(d.is(p -> p.ticked(d.id(4))), "it was taken out on purpose");
            assertEquals(QaItem.Status.OPEN, d.item(4).status());
            assertEquals(List.of(d.id(4)), d.get(p -> p.candidates().stream().map(a -> a.item().id()).toList()), "only that one may go in a file of its own");
        }
    }

    @Test
    void wordsBesideTheCellAndPicturesFindTheirQuestion() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.writeAll();
            byte[] pic = ClientDesk.screen("Danh sách", 640, 360);
            d.client(h -> {
                h.outside(d.id(4), "Nhân viên kho không được sửa giá.");
                h.paste(d.id(1), pic, "anh.png");
            });
            assertEquals(Say.OUTSIDE, says(d).get(4));
            assertEquals(Say.PICTURE, says(d).get(1));
            var stray = d.file().state().strays(d.id(4)).get(0);
            d.w.act(() -> d.page().belongs(stray, d.id(4)));
            assertEquals(Say.ANSWER, says(d).get(4), "now it is the answer");
            d.w.act(() -> d.page().take(List.of(d.page().board().byId(d.id(4)), d.page().board().byId(d.id(1)))));
            assertEquals("Nhân viên kho không được sửa giá.", d.item(4).answer());
            assertEquals(1, d.item(1).images().size(), "the picture is one of the question");
            assertEquals(QaItem.Status.SENT, d.item(1).status(), "a picture alone is no answer");
            d.w.act(() -> d.page().undo());
            assertEquals(0, d.item(1).images().size());
            assertEquals("", d.item(4).answer());
            assertEquals(Say.PICTURE, says(d).get(1));
        }
    }

    @Test
    void theClientErasesSaysTwoThingsOrDeletesTheQuestion() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.writeAll();
            Path copy = dir.resolve("gửi lại.xlsx");
            Files.copy(Path.of(d.file().state().path), copy);
            d.client(h -> {
                h.answer(d.id(2), "Giữ 30 phút.", "Chị Hoa");
                h.answer(d.id(3), "Được.", "Chị Hoa");
                h.delete(d.id(5));
            });
            assertEquals(Say.GONE, says(d).get(5));
            d.w.act(() -> d.page().take(List.of(d.page().board().byId(d.id(3)))));
            d.client(h -> h.answer(d.id(3), "", ""));
            assertEquals(Say.ERASED, says(d).get(3), "what was taken is still in the project");
            assertEquals("Được.", d.item(3).answer());
            d.w.act(() -> d.page().note("x", d.id(3), s -> s.known(d.id(3))));
            assertEquals(Say.DONE, says(d).get(3));

            d.client(copy, h -> h.answer(d.id(2), "Giữ 2 tiếng.", "Anh Nam"));
            d.w.act(() -> d.page().take(copy));
            d.w.idle();
            assertEquals(Say.TWO, says(d).get(2));
            List<String> shown = d.get(p -> {
                p.table.table.setRowSelectionInterval(0, 0);
                return ListWorld.texts(p.side);
            });
            assertTrue(shown.containsAll(List.of("Giữ 30 phút.", "Giữ 2 tiếng.")), shown.toString());
            assertEquals(2, shown.stream().filter("Chọn câu này"::equals).count());
            d.w.act(() -> d.page().note("x", d.id(2), s -> s.choose(d.id(2), "Giữ 2 tiếng.")));
            assertEquals(Say.ANSWER, says(d).get(2));
            assertEquals("Giữ 2 tiếng.", line(d, 2).answer());
            d.w.act(() -> d.page().take(copy));
            assertEquals(Say.ANSWER, says(d).get(2), "the same file again changes nothing");
        }
    }

    @Test
    void theFileIsGoneBrokenOrSomewhereElse() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.writeAll();
            Path at = Path.of(d.file().state().path), away = d.drive.resolve("Đã đổi tên.xlsx");
            Files.move(at, away);
            d.read();
            assertTrue(notices(d).containsAll(List.of("Chọn file...", "Tạo lại ở chỗ cũ")), "" + notices(d));
            d.write(Set.of(d.id(1), d.id(2), d.id(3), d.id(4), d.id(5)));
            assertTrue(Files.exists(at), "made again where it was");
            assertEquals(List.of(), notices(d));
            byte[] good = Files.readAllBytes(at);
            Files.write(at, new byte[] {'P', 'K', 3, 4, 0, 0});
            Files.setLastModifiedTime(at, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 90_000));
            d.read();
            assertTrue(notices(d).contains("Đọc lại"), "" + notices(d));
            assertEquals(5, d.count(Group.ASKED), "nothing is lost meanwhile");
            Files.write(at, good);
            Files.setLastModifiedTime(at, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 120_000));
            d.read();
            assertEquals(List.of(), notices(d));
        }
    }

    @Test
    void waitingForTheClientEndsByItself() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.write(Set.of(d.id(1)));
            Path at = Path.of(d.file().state().path);
            d.client(h -> h.answer(d.id(1), "Đúng rồi em.", "Chị Hoa"));
            Set<String> all = Set.of(d.id(1), d.id(2));
            ClientUpdate.Desk desk = ListWorld.get(d.page()::desk);
            org.junit.jupiter.api.Assertions.assertThrows(SharedFile.Busy.class, () -> desk.write(d.job(all), false, x -> { }, () -> false), "saved a moment ago");
            d.w.act(() -> d.page().later(d.job(all)));
            assertTrue(notices(d).contains("Ghi ngay"), "" + notices(d));
            d.read();
            assertEquals(1, d.file().state().turn, "still busy");
            assertTrue(notices(d).contains("Ghi ngay"), "it keeps waiting");
            Files.setLastModifiedTime(at, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 10 * 60_000));
            d.read();
            for (int i = 0; i < 100 && d.file().state().turn < 2; i++) {
                Thread.sleep(20);
                d.w.idle();
            }
            assertEquals(2, d.file().state().turn, "written as soon as it was quiet");
            d.w.idle();
            assertFalse(notices(d).contains("Ghi ngay"));
            assertEquals("Đúng rồi em.", line(d, 1).answer(), "and the answer is still there");
        }
    }

    @Test
    void anOlderOneAgainKeepsWhatTheClientWrote() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.write(Set.of(d.id(1), d.id(2)));
            d.client(h -> h.answer(d.id(2), "Giữ 30 phút.", "Chị Hoa"));
            d.write(Set.of(d.id(1), d.id(2), d.id(3)));
            String asked = d.file().asked(1);
            assertNotNull(asked);
            ClientUpdate.Desk desk = ListWorld.get(d.page()::desk);
            var j = new ClientUpdate.Job(null, Set.of(), ClientBook.Layout.PAGES, "vi", true, false, asked);
            var w = desk.write(j, true, x -> { }, () -> false);
            d.w.act(() -> d.page().written(j, w));
            assertFalse(d.file().state().talks.get(d.id(3)).in, "it was not there then");
            assertEquals("Giữ 30 phút.", d.file().state().talks.get(d.id(2)).answer);
            assertEquals(3, d.file().state().updates.size());
        }
    }

    @Test
    void theMinuteTimerReadsWhileAnotherPageIsOpen() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.writeAll();
            d.w.act(() -> d.w.t.ui.selectTab(d.w.t.ui.qaPage.panel));
            d.client(Path.of(d.file().state().path), h -> h.answer(d.id(2), "Giữ 30 phút.", "Chị Hoa"));
            d.w.act(() -> d.page().watch());
            assertEquals(Say.ANSWER, says(d).get(2));
            assertTrue(String.valueOf(d.w.t.ui.toastPane.lastMessage()).contains("Khách vừa trả lời câu 2"), d.w.t.ui.toastPane.lastMessage());
            d.client(Path.of(d.file().state().path), h -> h.note(d.id(2), "chỉ là ghi chú"));
            d.w.act(() -> d.w.t.ui.toastPane.hideToast());
            d.w.act(() -> d.page().watch());
            assertEquals(Say.ANSWER, says(d).get(2), "told once");
        }
    }

    @Test
    void nobodyIsAskedWhatIsNotOpen() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five().show()) {
            d.writeAll();
            for (QaItem q : d.w.t.engine.qaRows().stream().map(r -> r.item()).toList()) {
                assertTrue(Asks.open(q), q.question());
            }
            assertEquals(List.of(), d.get(p -> p.candidates()), "all of them lie in the file");
            assertEquals(5, d.count(Group.ASKED));
        }
    }

    @Test
    @Speed
    void threeHundredQuestionsDoNotHoldTheWindow() throws Exception {
        try (ClientDesk d = new ClientDesk(dir).five()) {
            d.many(300, 60);
            d.show();
            long t0 = System.nanoTime();
            d.writeAll();
            long wrote = (System.nanoTime() - t0) / 1_000_000;
            List<String> ids = d.w.t.engine.qaRows().stream().map(r -> r.item().id()).toList();
            d.client(Path.of(d.file().state().path), h -> ids.stream().limit(40).forEach(id -> h.answer(id, "Đúng như vậy.", "Chị Hoa")));
            try (Pulse p = Pulse.start()) {
                d.read();
                assertEquals(40, d.count(Group.NEWS));
                for (String s : List.of("s", "số", "số 1", "")) {
                    d.w.act(() -> d.page().search.setText(s));
                }
                d.w.act(() -> d.page().chips.get(Group.NEWS).doClick(0));
                d.w.act(() -> d.page().take.doClick(0));
                d.w.idle();
                assertEquals(40, d.count(Group.DONE));
                d.w.act(() -> d.page().undo());
                assertEquals(40, d.count(Group.NEWS));
                long worst = p.worst();
                assertTrue(worst < 400, "the window did not answer for " + worst + " ms (writing took " + wrote + " ms in the background)");
            }
        }
    }
}
