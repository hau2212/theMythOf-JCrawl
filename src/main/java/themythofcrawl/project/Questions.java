package themythofcrawl.project;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Text;
import themythofcrawl.model.QaItem;

/**
 * V_16.17: every question of the project, those of the others too, in one list with one number each. The number is what people say to each
 * other ("Câu 5"); the code QA-... stays inside and is what answers are matched by.
 */
public final class Questions {
    public enum Group {
        NEW("Chưa gửi"), SENT("Chờ khách"), ANSWERED("Đã trả lời"), NOTE("Ghi chú"), CLOSED("Đã đóng");

        public final String label;

        Group(String label) {
            this.label = label;
        }

        public static Group of(QaItem q) {
            return q.kind() == QaItem.Kind.INFO ? NOTE : switch (q.status()) {
                case OPEN -> NEW;
                case SENT -> SENT;
                case ANSWERED -> ANSWERED;
                case CLOSED -> CLOSED;
            };
        }
    }

    /**
     * @param mine of the open workspace: may be changed here
     * @param ref  how the project sees it, null = not read yet
     */
    public record Ask(QaItem item, int no, String method, String path, String stt, String branch, String letter, String member, boolean mine, int gid,
                      ProjectData.QaRef ref) {
        public Group group() {
            return Group.of(item);
        }

        public String title() {
            return title(item, no);
        }

        public static String title(QaItem item, int no) {
            return item.kind() == QaItem.Kind.INFO ? "Ghi chú" : no > 0 ? "Câu " + no : "Câu hỏi";
        }

        /** Nobody waits any more for what is answered. */
        public boolean over(LocalDate today) {
            return item.kind() == QaItem.Kind.QA && item.status().waiting() && Due.over(item.due(), today);
        }

        boolean has(String folded) {
            return Text.fold(title() + " " + item.code() + " " + method + " " + path + " " + stt + " " + branch + " " + item.question() + " " + item.english() + " "
                    + item.answer() + " " + member).contains(folded);
        }
    }

    public final List<Ask> all;
    private final Map<Group, Integer> count = new EnumMap<>(Group.class);
    private final Map<String, Ask> byId = new HashMap<>();

    /** @param mine the questions of the open workspace, as they are this moment; the others come from {@code d} (null = not read) */
    public static Questions of(List<Ask> mine, ProjectData d, String openLetter, int used) {
        List<Ask> l = new ArrayList<>();
        Set<String> had = new HashSet<>();
        Map<String, ProjectData.QaRef> refs = new HashMap<>();
        if (d != null) {
            d.allQa().forEach(r -> refs.put(r.item().id(), r));
        }
        for (Ask a : mine) {
            if (had.add(a.item().id())) {
                ProjectData.QaRef r = refs.get(a.item().id());
                l.add(new Ask(a.item(), 0, a.method(), a.path(), a.stt(), a.branch(), a.letter(), a.member(), true, a.gid(), r));
            }
        }
        if (d != null) {
            for (ProjectData.QaRef r : d.allQa()) {
                if (r.local() && r.raw().equals(openLetter) || !had.add(r.item().id())) {
                    continue;                       // of the open workspace and no longer in it: deleted since the project was read
                }
                ProjectData.Row row = d.row(r.rowId());
                l.add(new Ask(r.item(), 0, row == null ? "" : row.method, row == null ? "" : row.path, row == null ? "" : row.stt, row == null ? "" : row.branch,
                        r.letter(), Text.nz(r.member()), false, r.gid(), r));
            }
        }
        Map<String, Integer> no = numbers(l.stream().map(Ask::item).toList(), used);
        return new Questions(l.stream().map(a -> new Ask(a.item(), no.getOrDefault(a.item().id(), 0), a.method(), a.path(), a.stt(), a.branch(), a.letter(), a.member(),
                a.mine(), a.gid(), a.ref())).sorted(Comparator.comparing(Ask::group).thenComparingInt(Ask::no).thenComparingLong(a -> a.item().atMs())
                        .thenComparing(a -> a.item().id())).toList());
    }

    private Questions(List<Ask> all) {
        this.all = all;
        for (Ask a : all) {
            count.merge(a.group(), 1, Integer::sum);
            byId.put(a.item().id(), a);
        }
    }

    public int count(Group g) {
        return g == null ? all.size() : count.getOrDefault(g, 0);
    }

    public Ask byId(String id) {
        return byId.get(id);
    }

    public List<Ask> shown(Group g, String search) {
        String s = Text.fold(Text.nz(search)).trim();
        return all.stream().filter(a -> (g == null || a.group() == g) && (s.isEmpty() || a.has(s))).toList();
    }

    /** What may go to the client: not sent yet, and the client is who should answer. */
    public List<Ask> toSend() {
        return all.stream().filter(a -> a.group() == Group.NEW && a.item().askTo() == QaItem.AskTo.CUSTOMER && !a.item().question().isEmpty()).toList();
    }

    /** The numbers of every question of the project. */
    public static Map<String, Integer> numbers(ProjectData d) {
        return d.numbersKept != null ? d.numbersKept : numbers(d.allQa().stream().map(ProjectData.QaRef::item).toList(), d.config().qaTop);
    }

    // ------------------------------------------------------------------ numbers
    /**
     * Id to number, the same on every machine that has the same questions. A number that was given stays; of two with the same one the one
     * the client has read keeps it, else the older one, and the other gets the next free number.
     *
     * @param used the highest number of a question that is gone
     */
    public static Map<String, Integer> numbers(Collection<QaItem> items, int used) {
        List<QaItem> asks = items.stream().filter(q -> q.kind() == QaItem.Kind.QA)
                .sorted(Comparator.comparingInt((QaItem q) -> q.status() == QaItem.Status.OPEN ? 1 : 0).thenComparingLong(QaItem::atMs).thenComparing(QaItem::id)).toList();
        Map<String, Integer> out = new LinkedHashMap<>();
        Set<Integer> taken = new HashSet<>();
        int top = used;
        for (QaItem q : asks) {
            top = Math.max(top, q.no());
            if (q.no() > 0 && taken.add(q.no())) {
                out.put(q.id(), q.no());
            }
        }
        for (QaItem q : asks.stream().filter(q -> !out.containsKey(q.id())).sorted(Comparator.comparingLong(QaItem::atMs).thenComparing(QaItem::id)).toList()) {
            out.put(q.id(), ++top);
        }
        return out;
    }
}
