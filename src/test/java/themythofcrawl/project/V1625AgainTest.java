package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.model.QaItem;

/** V_16.25: a question that was asked again and gets the very same words as answer is answered. */
class V1625AgainTest {
    private static QaItem asked(ExportWorld w, long answeredAt, QaItem.Status is) throws Exception {
        long at = ExportWorld.AT;
        ExportWorld.more(w.admin, e -> e.groups().stream().filter(g -> g.path().equals("/api/admin/stats")).findFirst().ifPresent(g -> e.putQa(g,
                new QaItem("qa-0000000002", QaItem.Kind.QA, "Số liệu lấy ở đâu?", List.of(), "Có.", is, "A", "Bình", at, "Chị Hoa", at + 10,
                        QaItem.Severity.LOW, QaItem.AskTo.CUSTOMER, "", List.of(), at + 5_000, "", 0))));
        w.store.putAll(List.of(new SyncRecord(SyncRecord.QANS + ":qa-0000000002", SyncRecord.QANS, "", "", Map.of("answer", "Có.", "who", "Chị Hoa"), answeredAt, "Bình", false, 0L)), "Bình", "x");
        return w.again().rows().stream().flatMap(r -> r.qa.stream()).map(ProjectData.QaRef::item).filter(q -> q.id().equals("qa-0000000002")).findFirst().orElseThrow();
    }

    @Test
    void theSameWordsAgainAreAnAnswerWhenItWaits(@TempDir Path dir) throws Exception {
        ExportWorld w = ExportWorld.open(dir);
        assertEquals(QaItem.Status.ANSWERED, asked(w, ExportWorld.AT + 9_000, QaItem.Status.SENT).status());
        assertEquals(QaItem.Status.SENT, asked(w, ExportWorld.AT + 4_000, QaItem.Status.SENT).status(), "an answer from before it was asked again is not one");
        assertEquals(QaItem.Status.CLOSED, asked(w, ExportWorld.AT + 9_000, QaItem.Status.CLOSED).status());
    }
}
