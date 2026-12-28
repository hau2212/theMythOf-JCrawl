package themythofcrawl.project;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import themythofcrawl.client.Asks;
import themythofcrawl.client.Shared;
import themythofcrawl.client.SharedFile;
import themythofcrawl.model.QaItem;

/**
 * V_16.25: what the client has written into the shared file goes into the project, as {@link RoundTake} does it for a round; every step can be taken
 * back with {@link RoundTake#undo}. Slow: not on the EDT.
 */
public final class SharedTake {
    /** An answer as the user saw it when he took it: what the client writes after that is new again. */
    public record Answer(String id, String text, String by) {
        public static Answer of(Shared.Talk t) {
            return new Answer(t.id, t.answer, t.by);
        }
    }

    private static final String CLIENT = "Khách hàng";

    private SharedTake() {
    }

    /** What the file knows is changed last: when anything goes wrong before, the answer is still shown as new. */
    private static void file(RoundTake.Done d, SharedFile f, Collection<String> ids, Consumer<Shared> change) {
        Shared was = f.state();
        try {
            f.change(change);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        d.also = () -> {
            try {
                f.back(was, new LinkedHashSet<>(ids));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
    }

    /** Takes answers and pictures. {@code gifts}: those the user saw; one of a question that is not among the answers comes alone. */
    public static RoundTake.Done take(ProjectStore store, SharedFile f, Collection<Answer> answers, Collection<Shared.Gift> gifts, String by, RoundTake.Local local) {
        List<ClientRound.Change> changes = new ArrayList<>();
        answers.forEach(a -> changes.add(new ClientRound.Change(ClientRound.Kind.ANSWER, "", a.id(), ProjectWorkbook.ANSWER_HEADER, a.by().strip(), "", a.text(), null, null)));
        for (Shared.Gift g : gifts) {
            byte[] b = f.gift(g.file());
            if (b != null && PictureBytes.decode(b) != null) {                          // a drawing only Office can show stays in the file
                changes.add(new ClientRound.Change(ClientRound.Kind.IMAGE, "", g.id, "", "", "", "", b, g.ext));
            }
        }
        int n = answers.size();
        RoundTake.Done d = new RoundTake.Done(n > 0 ? "Nhận " + n + " câu trả lời của khách" : "Nhận " + gifts.size() + " ảnh của khách", Math.max(n, gifts.size()));
        Set<String> ids = new LinkedHashSet<>();
        changes.forEach(c -> ids.add(c.target()));
        Map<String, QaItem> before = new LinkedHashMap<>();
        for (String id : ids) {
            QaItem q = local.get(id);
            if (q != null) {
                before.put(id, q);
            }
        }
        Map<String, SyncRecord> records = new LinkedHashMap<>(store.records());
        ClientRound.apply(store, changes, "", by, local::picture);
        long now = System.currentTimeMillis();
        for (Answer a : answers) {
            QaItem q = local.get(a.id());
            if (q != null && (!q.answer().equals(a.text().strip()) || q.status().waiting())) {
                local.put(q.withMessage(new QaItem.Msg(a.by().isBlank() ? CLIENT : a.by().strip(), now, a.text(), true)));
            }
        }
        before.forEach((id, q) -> {
            QaItem x = local.get(id);
            if (x != null && !x.equals(q)) {
                d.items.add(new RoundTake.Was(q, x));
            }
        });
        d.records = RowEdits.back(d.what, records, store.records(), by);
        store.saveRecords();
        List<String> shas = gifts.stream().map(g -> g.sha).toList();
        file(d, f, ids, s -> {
            answers.forEach(a -> s.take(a.id(), a.text()));
            s.gifts(shas, Shared.State.TAKEN, null);
        });
        return d;
    }

    /** The client asks something: both go into the conversation, and with the next update the client reads the reply above an empty cell. */
    public static RoundTake.Done reply(SharedFile f, Answer a, String reply, String by, RoundTake.Local local) {
        RoundTake.Done d = new RoundTake.Done("Trả lời khách", 1);
        long now = System.currentTimeMillis();
        RoundTake.change(local, d, a.id(), q -> {
            QaItem.Edit e = q.edit();
            boolean said = q.thread().stream().anyMatch(m -> m.fromCustomer() && m.text().strip().equals(a.text().strip()));
            if (!a.text().isBlank() && !said) {
                e.say(new QaItem.Msg(a.by().isBlank() ? CLIENT : a.by().strip(), now, a.text(), true));
            }
            if (!reply.isBlank()) {
                e.say(new QaItem.Msg(by, now + 1, reply.strip(), false, true));
            }
            return e.status(QaItem.Status.SENT).done();
        });
        file(d, f, List.of(a.id()), s -> s.moved(a.id(), a.text()));
        return d;
    }

    /** What only the file has to know: which of two answers counts, that something was seen, what words outside a cell are. */
    public static RoundTake.Done note(SharedFile f, String what, Collection<String> ids, Consumer<Shared> change) {
        RoundTake.Done d = new RoundTake.Done(what, 1);
        file(d, f, ids, change);
        return d;
    }

    /**
     * What is in the file waits for the client, what was taken out of it waits for the user again. Only questions of the open workspace can be told.
     *
     * @param elsewhere questions that lie in a file of their own
     * @return how many are told something else now
     */
    public static int settle(Shared s, Collection<String> elsewhere, RoundTake.Local local) {
        int n = 0;
        for (Shared.Talk t : s.talks.values()) {
            QaItem q = t.since == 0 ? null : local.get(t.id);
            if (q == null || !Asks.open(q)) {
                continue;
            }
            QaItem.Status is = t.in ? QaItem.Status.SENT : elsewhere.contains(t.id) ? q.status() : QaItem.Status.OPEN;
            if (!Objects.equals(is, q.status())) {
                local.put(q.withStatus(is));
                n++;
            }
        }
        return n;
    }

    /**
     * Somebody went on with a question after its answer was taken (in Hỏi đáp, or on another machine): the old answer is in the conversation, so the cell
     * of the client is empty again. For the function that makes a plan, see {@link SharedFile#write}.
     */
    public static Shared ready(Shared s, Collection<Asks.Ask> all) {
        for (Asks.Ask a : all) {
            Shared.Talk t = s.talks.get(a.item().id());
            if (t == null || t.taken.isBlank() || !Asks.open(a.item()) || t.news() != Shared.New.NONE) {
                continue;
            }
            boolean said = false, after = false;
            for (QaItem.Msg m : a.item().thread()) {
                if (m.fromCustomer()) {
                    said = m.text().strip().equals(t.taken.strip());
                    after = false;
                } else {
                    after |= said && m.shown();
                }
            }
            if (after) {
                s.moved(t.id, t.taken);
            }
        }
        return s;
    }
}
