package themythofcrawl.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import themythofcrawl.model.QaItem;

/**
 * V_16.17: what happens to the questions when a round goes on: sent, answered, asked again, finished. Every step can be taken back as a whole.
 * An answer goes into the question itself when it is in the open workspace, and always into a record for the workspace it belongs to.
 */
public final class RoundTake {
    /** The questions of the open workspace. */
    public interface Local {
        /** Null = it is in another workspace. */
        QaItem get(String id);

        void put(QaItem q);

        /** @return false = the question is in another workspace */
        boolean picture(String id, byte[] image);
    }

    /** Two states of a question. */
    record Was(QaItem before, QaItem after) {
    }

    /** What was done, and all that is needed to take it back. */
    public static final class Done {
        public final String what;
        public final int count;
        final List<Was> items = new ArrayList<>();
        RowEdits.Step records;
        private final Map<Path, byte[]> files = new LinkedHashMap<>();
        /** V_16.25: what else has to go back, see {@link SharedTake}. */
        Runnable also = () -> { };

        Done(String what, int count) {
            this.what = what;
            this.count = count;
        }
    }

    private RoundTake() {
    }

    private static byte[] content(Path f) {
        try {
            return Files.isRegularFile(f) ? Files.readAllBytes(f) : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static Done begin(String what, int count, Path round) {
        Done d = new Done(what, count);
        for (String f : new String[] {ClientRound.INFO, ClientRound.TAKEN}) {
            d.files.put(round.resolve(f), content(round.resolve(f)));
        }
        return d;
    }

    static void change(Local local, Done d, String id, UnaryOperator<QaItem> f) {
        QaItem q = local.get(id);
        QaItem now = q == null ? null : f.apply(q);
        if (now != null && now != q) {
            local.put(now);
            d.items.add(new Was(q, now));
        }
    }

    // ------------------------------------------------------------------ the steps
    /** The file went out. Questions that were not sent before now wait for the client. */
    public static Done sent(Path round, Collection<String> ids, long at, Local local) {
        Done d = begin("Đánh dấu đã gửi", ids.size(), round);
        ClientRound.note(round, "sent_at", at);
        for (String id : ids) {
            change(local, d, id, q -> q.status() == QaItem.Status.OPEN ? q.withStatus(QaItem.Status.SENT) : q);
        }
        return d;
    }

    /** Takes answers, and what else is ticked. {@code matched}: answers the user has said the question of, by question. */
    public static Done take(ProjectStore store, RoundAnswers r, Collection<RoundAnswers.Line> lines, Map<RoundAnswers.Lost, String> matched,
                            Collection<RoundAnswers.Extra> extras, String by, Local local) {
        List<ClientRound.Change> changes = new ArrayList<>();
        lines.forEach(l -> changes.add(l.change()));
        matched.forEach((l, id) -> changes.add(new ClientRound.Change(ClientRound.Kind.ANSWER, l.sheet(), id, ProjectWorkbook.ANSWER_HEADER, "", "", l.answer(), null, null)));
        extras.stream().filter(RoundAnswers.Extra::can).forEach(e -> changes.add(e.change()));
        Done d = begin("Nhận " + changes.size() + " mục khách trả lời", changes.size(), r.round);
        if (r.sentAt == 0) {
            ClientRound.note(r.round, "sent_at", r.fileAt > 0 ? r.fileAt : System.currentTimeMillis());
        }
        Set<String> touched = new LinkedHashSet<>();
        Map<String, QaItem> before = new LinkedHashMap<>();
        for (ClientRound.Change c : changes) {
            QaItem q = c.kind() == ClientRound.Kind.ANSWER || c.kind() == ClientRound.Kind.IMAGE ? local.get(c.target()) : null;
            if (q != null && touched.add(q.id())) {
                before.put(q.id(), q);
            }
        }
        Map<String, SyncRecord> records = new LinkedHashMap<>(store.records());
        ClientRound.apply(store, changes, r.name(), by, local::picture);
        long now = System.currentTimeMillis();
        for (ClientRound.Change c : changes) {
            QaItem q = c.kind() == ClientRound.Kind.ANSWER ? local.get(c.target()) : null;
            if (q != null && !q.answer().equals(c.after())) {
                local.put(q.withMessage(new QaItem.Msg(c.letter().isEmpty() ? "Khách hàng" : c.letter(), now, c.after(), true)));
            }
        }
        before.forEach((id, q) -> {
            QaItem x = local.get(id);
            if (x != null && !x.equals(q)) {
                d.items.add(new Was(q, x));
            }
        });
        if (!matched.isEmpty()) {
            ClientRound.took(r.round, matched.keySet().stream().map(RoundAnswers.Lost::key).toList());
        }
        d.records = RowEdits.back(d.what, records, store.records(), by);
        store.saveRecords();
        return d;
    }

    /** The client asked something: both go into the conversation, and the question goes out again with the next round. */
    public static Done askAgain(RoundAnswers r, RoundAnswers.Line l, String reply, String by, Local local) {
        Done d = begin("Hỏi tiếp", 1, r.round);
        long now = System.currentTimeMillis();
        change(local, d, l.id(), q -> {
            QaItem.Edit e = q.edit().say(new QaItem.Msg("Khách hàng", now, l.answer(), true));
            if (!reply.isBlank()) {
                e.say(new QaItem.Msg(by, now + 1, reply.strip(), false, true));
            }
            return e.status(QaItem.Status.OPEN).done();
        });
        ClientRound.markAccepted(r.round, List.of(l.change()));
        return d;
    }

    /** No more answers are waited for. {@code free}: questions without an answer that no other round waits for; they may be sent again. */
    public static Done close(RoundAnswers r, Collection<String> free, Local local) {
        Done d = begin("Kết thúc " + r.title().toLowerCase(java.util.Locale.ROOT), free.size(), r.round);
        ClientRound.note(r.round, "closed_at", System.currentTimeMillis());
        for (String id : free) {
            change(local, d, id, q -> q.status() == QaItem.Status.SENT ? q.withStatus(QaItem.Status.OPEN) : q);
        }
        return d;
    }

    public static Done reopen(RoundAnswers r) {
        Done d = begin("Mở lại " + r.title().toLowerCase(java.util.Locale.ROOT), 0, r.round);
        ClientRound.note(r.round, "closed_at", 0L);
        return d;
    }

    /** @return how many questions or rows were changed again in the meantime and stay as they are */
    public static int undo(ProjectStore store, Done d, String by, Local local) {
        int left = 0;
        for (Was w : d.items) {
            QaItem now = local.get(w.after.id());
            if (now == null || !now.withNo(0).equals(w.after.withNo(0))) {
                left++;
                continue;
            }
            local.put(w.before.edit().done().withNo(now.no()));
        }
        if (d.records != null) {
            left += RowEdits.undo(store, d.records, by);
            store.saveRecords();
        }
        d.also.run();
        d.files.forEach((f, b) -> {
            try {
                if (b == null) {
                    Files.deleteIfExists(f);
                } else {
                    ProjectStore.write(f, b);
                }
            } catch (IOException e) {
                // it says taken although it is not: the answer can still be read in the file
            }
        });
        return left;
    }
}
