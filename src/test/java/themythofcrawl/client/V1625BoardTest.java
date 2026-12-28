package themythofcrawl.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientBoard;
import themythofcrawl.project.ClientBoard.Group;
import themythofcrawl.project.ClientBoard.Say;
import themythofcrawl.project.Questions;

/** V_16.25: where every question is, and that a question goes through the four groups in their order. */
class V1625BoardTest {
    @TempDir
    Path dir;

    private World w;
    private Map<String, String> rounds = Map.of();

    private ClientBoard board() {
        List<Questions.Ask> l = w.items.values().stream().map(q -> new Questions.Ask(q, w.numbers.get(q.id()), "GET", "/api/x", "1", "Toppage > Đơn hàng", "A", "", true, 1, null)).toList();
        return ClientBoard.of(Questions.of(l, null, "A", 0), null, w.shared.state(), Asks.edited(w.shared.state(), w.all(), w.album), rounds);
    }

    private Say say(String id) {
        return board().byId(id).say();
    }

    @Test
    void aQuestionGoesThroughTheGroups() throws Exception {
        w = new World(dir, new SharedFile.Disk());
        String a = w.ask("Câu một", 0).id(), b = w.ask("Câu hai", 0).id(), c = w.ask("Câu ba", 0).id();
        w.items.replaceAll((id, q) -> q.withStatus(QaItem.Status.OPEN));
        assertEquals(3, board().count(Group.OUT));
        assertEquals("Đơn hàng", board().byId(a).topic());
        rounds = Map.of(c, "Vòng 2");
        assertEquals(Say.ROUND, say(c));
        assertTrue(board().byId(c).can(), "it may come into the shared file");

        w.shared.write(w.file, s -> Asks.plan(s, "X", w.all(), Set.of(a, b), w.layout, "vi", w.album, () -> false), "An", true, x -> { }, () -> false);
        assertEquals(Say.WAITS, say(a));
        assertFalse(board().byId(a).can());
        w.items.put(b, w.items.get(b).edit().question("Câu hai, viết lại").done());
        assertEquals(Say.EDITED, say(b));

        w.client(x -> {
            x.answer(a, "Có", "Hoa");
            x.answer(b, "Là sao?", "");
        });
        w.shared.look(false);
        assertEquals(List.of(a, b, c), board().all.stream().map(ClientBoard.Line::id).toList(), "what is new stands first");
        assertEquals(Say.ANSWER, say(a));
        assertEquals(Say.ASKS_BACK, say(b));
        assertEquals("Có", board().byId(a).answer());
        w.take(a);
        assertEquals(Say.DONE, say(a));
        assertEquals("Có", board().byId(a).answer());
        w.client(x -> x.answer(a, "Không", "Hoa"));
        w.shared.look(false);
        assertEquals(Say.CHANGED, say(a));
        w.client(x -> x.answer(a, "", ""));
        w.shared.look(false);
        assertEquals(Say.ERASED, say(a));
        assertEquals("Không", board().byId(a).answer(), "what he had written is still there to read");
        assertFalse(board().byId(a).can());
        assertEquals(4, board().count(Group.NEWS) + board().count(Group.ASKED) + board().count(Group.OUT) + board().count(Group.DONE) + 1);
    }

    @Test
    void whatStandsSomewhereElse() throws Exception {
        w = new World(dir, new SharedFile.Disk());
        String a = w.ask("Câu một", 0).id(), b = w.ask("Câu hai", 0).id(), c = w.ask("Câu ba", 0).id();
        w.write();
        w.client(x -> {
            x.outside(a, "Ghi ra ngoài ô");
            x.paste(b, World.picture(5, 300, 200), "png");
            x.delete(c);
        });
        w.shared.look(false);
        assertEquals(Say.OUTSIDE, say(a));
        assertEquals(Say.PICTURE, say(b));
        assertEquals(Say.GONE, say(c));
        w.write();
        assertEquals(Say.WAITS, say(c), "it is in the file again");

        // deleted in the project while the client was writing
        w.client(x -> x.answer(c, "Rồi", ""));
        w.items.remove(c);
        w.items.remove(b);
        w.shared.look(false);
        assertEquals(Say.ANSWER, say(c));
        assertFalse(board().byId(c).can());
        assertEquals("Câu ba", board().byId(c).question());
        assertEquals(Say.PICTURE, say(b));

        // the same file with a question of nobody
        w.shared.change(s -> s.strays.add(new Shared.Stray("k1", "Gọi lại cho tôi", "Danh sách B40", "", 3)));
        assertEquals(Say.LOST, say("k1"));
        assertEquals("Gọi lại cho tôi", board().byId("k1").answer());
    }

    @Test
    void whatIsNotForTheClientIsNotThere() throws Exception {
        w = new World(dir, new SharedFile.Disk());
        String a = w.ask("Cho khách", 0).id(), b = w.ask("Cho dev", 0).id(), c = w.ask("Ghi chú", 0).id(), d = w.ask("Đã trả lời qua điện thoại", 0).id();
        w.items.put(b, w.items.get(b).edit().askTo(QaItem.AskTo.values()[QaItem.AskTo.CUSTOMER.ordinal() == 0 ? 1 : 0]).done());
        w.items.put(c, w.items.get(c).edit().kind(QaItem.Kind.INFO).done());
        w.items.put(d, w.items.get(d).withAnswer("Rồi", "An", QaItem.Status.ANSWERED));
        assertEquals(List.of(a, d), board().all.stream().map(ClientBoard.Line::id).toList());
        assertEquals(Say.DONE, say(d));
        assertEquals(1, board().shown(null, "điện thoại").size());
        assertEquals(2, board().shown(null, "don hang").size());
        assertEquals(1, board().shown(Group.DONE, "").size());
        assertTrue(Files.notExists(w.file));
    }
}
