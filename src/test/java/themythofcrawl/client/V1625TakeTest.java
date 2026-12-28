package themythofcrawl.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.client.Shared.New;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.RoundTake;
import themythofcrawl.project.SharedTake;
import themythofcrawl.project.SyncRecord;

/** V_16.25: what the client has written goes into the project, and every step comes back whole. */
class V1625TakeTest {
    @TempDir
    Path dir;
    private World w;
    private ProjectStore store;
    /** Questions of somebody else. */
    private final Set<String> theirs = new java.util.HashSet<>();

    private World world() throws Exception {
        w = new World(dir, new SharedFile.Disk());
        store = ProjectStore.open(Files.createDirectories(dir.resolve("du-an")));
        return w;
    }

    private final RoundTake.Local local = new RoundTake.Local() {
        @Override
        public QaItem get(String id) {
            return theirs.contains(id) ? null : w.items.get(id);
        }

        @Override
        public void put(QaItem q) {
            w.items.put(q.id(), q);
        }

        @Override
        public boolean picture(String id, byte[] image) {
            QaItem q = get(id);
            if (q == null) {
                return false;
            }
            String name = "khach" + w.pictures.size() + ".png";
            w.pictures.put(id + "/" + name, image);
            List<QaItem.QaImage> l = new ArrayList<>(q.imgs());
            l.add(new QaItem.QaImage(name, QaItem.QaImage.Role.CUSTOMER, 0, "Ảnh khách hàng gửi", "", ""));
            w.items.put(id, q.withImages(l));
            return true;
        }
    };

    private Shared.Talk talk(String id) {
        return w.shared.state().talks.get(id);
    }

    private RoundTake.Done take(String... ids) {
        List<Shared.Gift> gifts = new ArrayList<>();
        List<SharedTake.Answer> l = new ArrayList<>();
        for (String id : ids) {
            l.add(SharedTake.Answer.of(talk(id)));
            gifts.addAll(w.shared.state().gifts(id).stream().filter(g -> g.state == Shared.State.WAITS).toList());
        }
        return SharedTake.take(store, w.shared, l, gifts, "An", local);
    }

    @Test
    void anAnswerWithAPictureGoesIntoTheQuestionAndComesBackOut() throws Exception {
        world();
        String a = w.ask("Xóa đơn có đúng không?", 1).id(), b = w.ask("Câu hai", 0).id();
        w.write();
        QaItem was = w.items.get(a);
        byte[] shot = World.picture(77, 500, 300);
        w.client(c -> {
            c.answer(a, "Đúng thiết kế", "Chị Hoa");
            c.paste(a, shot, "png");
        });
        w.shared.look(false);
        assertEquals(New.ANSWER, talk(a).news());

        RoundTake.Done d = take(a);
        QaItem q = w.items.get(a);
        assertEquals("Đúng thiết kế", q.answer());
        assertEquals("Chị Hoa", q.answeredBy());
        assertEquals(QaItem.Status.ANSWERED, q.status());
        assertEquals(2, q.imgs().size());
        assertEquals(New.NONE, talk(a).news());
        assertEquals(0, w.shared.state().waiting());
        SyncRecord r = store.records().get(SyncRecord.QANS + ":" + a);
        assertEquals("Đúng thiết kế", r.str("answer"));

        assertEquals(0, RoundTake.undo(store, d, "An", local));
        assertEquals(was.status(), w.items.get(a).status());
        assertEquals("", w.items.get(a).answer());
        assertEquals(1, w.items.get(a).imgs().size());
        assertTrue(store.records().get(SyncRecord.QANS + ":" + a).deleted());
        assertEquals(New.ANSWER, talk(a).news(), "it is new again");
        assertEquals("Đúng thiết kế", talk(a).answer);
        assertEquals(1, w.shared.state().gifts(a).stream().filter(g -> g.state == Shared.State.WAITS).count());
        assertEquals(QaItem.Status.SENT, w.items.get(b).status());
    }

    /** Between looking and pressing the button the client goes on writing. */
    @Test
    void whatTheUserHasNotSeenIsNotTaken() throws Exception {
        world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Có", "Hoa"));
        w.shared.look(false);
        SharedTake.Answer seen = SharedTake.Answer.of(talk(a));
        w.client(c -> c.answer(a, "Có, nhưng chỉ quản lý", "Hoa"));
        w.shared.look(false);
        SharedTake.take(store, w.shared, List.of(seen), List.of(), "An", local);
        assertEquals("Có", w.items.get(a).answer());
        assertEquals(New.CHANGED, talk(a).news());
        assertEquals("Có, nhưng chỉ quản lý", talk(a).answer);

        SharedTake.reply(w.shared, seen, "Quản lý nào?", "An", local);
        assertEquals("Có, nhưng chỉ quản lý", talk(a).answer, "only what was seen goes into the conversation");
    }

    @Test
    void theClientAsksBackAndReadsTheReplyAboveAnEmptyCell() throws Exception {
        world();
        String a = w.ask("Xóa đơn có đúng không?", 1).id();
        w.write();
        w.client(c -> c.answer(a, "Đơn nào vậy?", "Hoa"));
        w.shared.look(false);
        assertEquals(New.ASKS_BACK, talk(a).news());
        RoundTake.Done d = SharedTake.reply(w.shared, SharedTake.Answer.of(talk(a)), "Đơn 1024 ạ", "An", local);
        assertEquals(QaItem.Status.SENT, w.items.get(a).status());
        assertEquals(List.of("Đơn nào vậy?", "Đơn 1024 ạ"), w.items.get(a).thread().stream().map(QaItem.Msg::text).toList());
        assertEquals("", talk(a).answer);

        RoundTake.undo(store, d, "An", local);
        assertEquals(New.ASKS_BACK, talk(a).news());
        assertEquals(List.of(), w.items.get(a).thread());

        SharedTake.reply(w.shared, SharedTake.Answer.of(talk(a)), "Đơn 1024 ạ", "An", local);
        Quest q = w.write().plan().content().asks().get(0);
        assertEquals("", q.answer());
        assertEquals(Quest.Flag.TOLD, q.flag());
        assertEquals(List.of("Đơn nào vậy?", "Đơn 1024 ạ"), q.talk().stream().map(Quest.Turn::text).toList());
        assertEquals("", w.cell(a));

        w.client(c -> c.answer(a, "À đúng rồi", "Hoa"));
        w.shared.look(false);
        take(a);
        assertEquals("À đúng rồi", w.items.get(a).answer());
        assertEquals(3, w.items.get(a).thread().size());
        assertEquals(1, w.write().plan().content().over().size());
    }

    /** Asked again in Hỏi đáp after the answer was taken: the old answer is not in the yellow cell any more. */
    @Test
    void goingOnAfterTheAnswerWasTakenEmptiesTheCell() throws Exception {
        world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Có", "Hoa"));
        w.shared.look(false);
        take(a);
        w.items.put(a, w.items.get(a).edit().say(new QaItem.Msg("An", System.currentTimeMillis() + 5, "Với mọi vai trò ạ?", false, true)).status(QaItem.Status.OPEN).done());
        SharedFile.Written x = w.shared.write(w.file, s -> w.plan(SharedTake.ready(s, w.all())), "An", true, k -> { }, () -> false);
        assertEquals("", w.cell(a));
        assertEquals(Quest.Flag.TOLD, x.plan().content().asks().get(0).flag());
        assertEquals(List.of("Có", "Với mọi vai trò ạ?"), x.plan().content().asks().get(0).talk().stream().map(Quest.Turn::text).toList());
        // the same word once more is an answer to the new question
        w.client(c -> c.answer(a, "Có", "Hoa"));
        w.shared.look(false);
        assertEquals("Có", talk(a).answer);
        assertTrue(talk(a).news() != New.NONE);
        take(a);
        assertEquals(QaItem.Status.ANSWERED, w.items.get(a).status());
        assertEquals(3, w.items.get(a).thread().size());
    }

    /** The picture of the client is kept with the question; in the file it stays his, once. */
    @Test
    void hisPictureStandsInTheFileOnce() throws Exception {
        world();
        String a = w.ask("Câu một", 1).id();
        w.write();
        w.client(c -> {
            c.answer(a, "Ảnh nào ạ?", "Hoa");
            c.paste(a, World.picture(77, 500, 300), "png");
        });
        w.shared.look(false);
        take(a);
        w.items.put(a, w.items.get(a).edit().say(new QaItem.Msg("An", System.currentTimeMillis() + 5, "Ảnh đầu tiên", false, true)).status(QaItem.Status.OPEN).done());
        Quest q = w.shared.write(w.file, s -> w.plan(SharedTake.ready(s, w.all())), "An", true, k -> { }, () -> false).plan().content().asks().get(0);
        assertEquals(1, q.pics().size());
        assertEquals(1, q.theirs().size());
        assertEquals(Quest.Flag.TOLD, q.flag());
        assertTrue(w.write().plan().changed().isEmpty(), "taking his picture is no change of the question");
    }

    @Test
    void aQuestionOfSomebodyElseGetsARecord() throws Exception {
        world();
        String a = w.ask("Câu của Bình", 0).id();
        theirs.add(a);
        w.write();
        w.client(c -> {
            c.answer(a, "Đúng", "");
            c.paste(a, World.picture(9, 200, 100), "png");
        });
        w.shared.look(false);
        RoundTake.Done d = take(a);
        assertEquals("", w.items.get(a).answer(), "his JCrawl writes it into the question");
        assertEquals("Đúng", store.records().get(SyncRecord.QANS + ":" + a).str("answer"));
        assertEquals(1, store.records().values().stream().filter(r -> r.type().equals(SyncRecord.QAIMG) && !r.deleted()).count());
        assertEquals(New.NONE, talk(a).news());
        RoundTake.undo(store, d, "An", local);
        assertTrue(store.records().values().stream().filter(r -> r.type().equals(SyncRecord.QANS) || r.type().equals(SyncRecord.QAIMG)).allMatch(SyncRecord::deleted));
        assertEquals(New.ANSWER, talk(a).news());
    }

    @Test
    void whatIsInTheFileWaitsForTheClient() throws Exception {
        world();
        String a = w.ask("Câu một", 0).id(), b = w.ask("Câu hai", 0).id(), c = w.ask("Câu ba", 0).id();
        w.items.replaceAll((id, q) -> q.withStatus(QaItem.Status.OPEN));
        assertEquals(0, SharedTake.settle(w.shared.state(), Set.of(), local), "there is no file yet");
        w.write();
        assertEquals(3, SharedTake.settle(w.shared.state(), Set.of(), local));
        assertEquals(0, SharedTake.settle(w.shared.state(), Set.of(), local));
        assertEquals(QaItem.Status.SENT, w.items.get(a).status());
        w.shared.write(w.file, s -> Asks.plan(s, "X", w.all(), Set.of(a), w.layout, "vi", w.album, () -> false), "An", true, x -> { }, () -> false);
        assertEquals(1, SharedTake.settle(w.shared.state(), Set.of(c), local));
        assertEquals(QaItem.Status.OPEN, w.items.get(b).status());
        assertEquals(QaItem.Status.SENT, w.items.get(c).status(), "it lies in a file of its own");
        // answered by hand in the project: nobody touches it
        w.items.put(a, w.items.get(a).withAnswer("Hỏi qua điện thoại rồi", "An", QaItem.Status.ANSWERED));
        assertEquals(0, SharedTake.settle(w.shared.state(), Set.of(c), local));
        assertEquals(QaItem.Status.ANSWERED, w.items.get(a).status());
    }

    @Test
    void choosingAndDroppingComesBack() throws Exception {
        world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        Path mailed = dir.resolve("mail.xlsx");
        Files.copy(w.file, mailed);
        w.client(c -> c.answer(a, "Có", "Hoa"));
        w.shared.look(false);
        World.client(mailed, c -> c.answer(a, "Không", "Bình"));
        assertNotNull(w.shared.copy(mailed));
        assertEquals(New.TWO, talk(a).news());
        RoundTake.Done d = SharedTake.note(w.shared, "Chọn câu trả lời", List.of(a), s -> s.choose(a, "Không"));
        assertEquals("Không", talk(a).answer);
        assertEquals(New.ANSWER, talk(a).news());
        RoundTake.undo(store, d, "An", local);
        assertEquals(New.TWO, talk(a).news());
        assertEquals("Có", talk(a).answer);
        assertNull(w.shared.copy(mailed), "read before");

        World.client(w.file, c -> c.outside(a, "Ghi nhầm ra đây"));
        w.shared.look(false);
        String key = w.shared.state().strays.get(0).key;
        d = SharedTake.note(w.shared, "Bỏ qua", List.of(), s -> s.drop(key));
        assertTrue(w.shared.state().strays(a).isEmpty());
        RoundTake.undo(store, d, "An", local);
        assertFalse(w.shared.state().strays(a).isEmpty());
    }

    /** A drawing only Office can show cannot be kept with the question; the answer comes all the same. */
    @Test
    void anAnswerWithADrawingOfOffice() throws Exception {
        world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Có", "Hoa"));
        w.shared.look(false);
        w.shared.change(s -> {
            s.gifts.add(new Shared.Gift("abc", "emf", "Câu 1 C9", a, 1));
        });
        RoundTake.Done d = take(a);
        assertEquals("Có", w.items.get(a).answer());
        assertEquals(0, w.items.get(a).imgs().size());
        assertEquals(1, d.count);
        assertEquals(Shared.State.TAKEN, w.shared.state().gifts.get(0).state);
    }
}
