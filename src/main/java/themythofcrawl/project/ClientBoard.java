package themythofcrawl.project;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.client.Asks;
import themythofcrawl.client.Shared;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.QaItem;

/**
 * V_16.25: every question for the client and how far it is, from the project, the shared file and the files that went out one by one. The four groups
 * are in the order a question goes through them.
 */
public final class ClientBoard {
    public enum Group {
        OUT("Chưa vào file"), ASKED("Đang hỏi khách"), NEWS("Có trả lời mới"), DONE("Đã xong");

        public final String label;

        Group(String label) {
            this.label = label;
        }
    }

    public enum Say {
        ANSWER(Group.NEWS, "Có trả lời mới"), CHANGED(Group.NEWS, "Khách sửa câu trả lời"), TWO(Group.NEWS, "Có hai câu trả lời"), ASKS_BACK(Group.NEWS, "Khách hỏi lại"),
        OUTSIDE(Group.NEWS, "Khách ghi ngoài ô"), PICTURE(Group.NEWS, "Khách gửi ảnh"), ERASED(Group.NEWS, "Khách xóa câu trả lời"), LOST(Group.NEWS, "Không rõ câu nào"),
        WAITS(Group.ASKED, "Đang hỏi khách"), EDITED(Group.ASKED, "Đã sửa, chưa vào file"), GONE(Group.ASKED, "Khách xóa khỏi file"), LEAVES(Group.ASKED, "Sẽ rút khỏi file"), DELETED(Group.ASKED, "Đã xóa trong dự án"),
        ROUND(Group.ASKED, "Đang hỏi khách"), FRESH(Group.OUT, "Chưa vào file"), DONE(Group.DONE, "Đã xong");

        public final Group group;
        public final String label;

        Say(Group group, String label) {
            this.group = group;
            this.label = label;
        }
    }

    /**
     * One line of the page.
     *
     * @param id    the question; of words or a picture nobody knows the question of: what they are known by
     * @param topic the function it is about
     * @param ask   null = not in the project
     * @param talk  null = the file does not know it
     * @param round the file of its own it lies in ("Vòng 2"), "" = none
     * @param can   may be ticked
     */
    public record Line(String id, int no, String topic, Questions.Ask ask, Shared.Talk talk, Say say, String round, boolean can, Shared.Stray stray, Shared.Gift gift) {
        public String question() {
            return ask != null ? ask.item().question() : talk != null ? talk.question : "";
        }

        /** What the client says now, or has said. */
        public String answer() {
            if (stray != null) {
                return stray.text;
            }
            if (talk != null && !talk.answer.isBlank()) {
                return talk.answer;
            }
            if (talk != null && !talk.erased.isBlank()) {
                return talk.erased;
            }
            return ask == null ? "" : ask.item().answer();
        }
    }

    public final List<Line> all;
    private final Map<Group, Integer> count = new EnumMap<>(Group.class);
    private final Map<String, Line> byId = new HashMap<>();

    /**
     * @param d      for the names of the functions, null = not read
     * @param s      null = there is no shared file
     * @param edited questions that say something else now than they do in the file
     * @param rounds questions that wait for an answer in a file of their own: which one
     */
    public static ClientBoard of(Questions q, ProjectData d, Shared s, Collection<String> edited, Map<String, String> rounds) {
        List<Line> l = new ArrayList<>();
        Set<String> had = new HashSet<>();
        for (Questions.Ask a : q.all) {
            QaItem i = a.item();
            Shared.Talk t = s == null ? null : s.talks.get(i.id());
            boolean news = t != null && says(s, t) != null;
            if (i.kind() != QaItem.Kind.QA || i.question().isEmpty() && t == null || i.askTo() != QaItem.AskTo.CUSTOMER && !news && (t == null || !t.in)) {
                continue;
            }
            had.add(i.id());
            String round = rounds.getOrDefault(i.id(), "");
            Say say = news ? says(s, t) : !i.status().waiting() ? Say.DONE : t != null && t.in ? s.held.contains(i.id()) ? Say.LEAVES : t.gone ? Say.GONE : edited.contains(i.id()) ? Say.EDITED : Say.WAITS
                    : !round.isEmpty() ? Say.ROUND : Say.FRESH;
            l.add(new Line(i.id(), a.no(), topic(a, d), a, t, say, round, say == Say.FRESH || say == Say.ROUND || say.group == Group.NEWS && takes(say), null, null));
        }
        if (s != null) {
            for (Shared.Talk t : s.talks.values()) {
                if (!had.contains(t.id) && (t.in || says(s, t) != null)) {
                    l.add(new Line(t.id, t.no, "", null, t, says(s, t) != null ? says(s, t) : Say.DELETED, "", false, null, null));
                }
            }
            for (Shared.Stray x : s.strays) {
                if (x.state == Shared.State.WAITS && !s.talks.containsKey(x.id)) {
                    l.add(new Line(x.key, 0, "", null, null, Say.LOST, "", false, x, null));
                }
            }
            for (Shared.Gift g : s.gifts) {
                if (g.state == Shared.State.WAITS && !s.talks.containsKey(g.id)) {
                    l.add(new Line(g.sha, 0, "", null, null, Say.LOST, "", false, null, g));
                }
            }
        }
        return new ClientBoard(l);
    }

    private static boolean takes(Say s) {
        return s == Say.ANSWER || s == Say.CHANGED || s == Say.ASKS_BACK || s == Say.PICTURE;
    }

    /** Null = nothing new. */
    static Say says(Shared s, Shared.Talk t) {
        Say say = switch (t.news()) {
            case TWO -> Say.TWO;
            case ASKS_BACK -> Say.ASKS_BACK;
            case CHANGED -> Say.CHANGED;
            case ANSWER -> Say.ANSWER;
            case ERASED -> Say.ERASED;
            case NONE -> null;
        };
        if (say != null) {
            return say;
        }
        return !s.strays(t.id).isEmpty() ? Say.OUTSIDE : s.gifts(t.id).stream().anyMatch(g -> g.state == Shared.State.WAITS) ? Say.PICTURE : null;
    }

    private ClientBoard(List<Line> l) {
        Map<Group, Integer> order = Map.of(Group.NEWS, 0, Group.ASKED, 1, Group.OUT, 2, Group.DONE, 3);
        l.sort(Comparator.comparingInt((Line x) -> order.get(x.say.group)).thenComparing(x -> x.no == 0).thenComparingInt(Line::no).thenComparing(Line::id));
        all = List.copyOf(l);
        for (Line x : all) {
            count.merge(x.say.group, 1, Integer::sum);
            byId.put(x.id, x);
        }
    }

    public int count(Group g) {
        return g == null ? all.size() : count.getOrDefault(g, 0);
    }

    public Line byId(String id) {
        return byId.get(id);
    }

    public List<Line> shown(Group g, String search) {
        String s = Text.fold(Text.nz(search)).trim();
        return all.stream().filter(x -> (g == null || x.say.group == g) && (s.isEmpty() || has(x, s))).toList();
    }

    private static boolean has(Line x, String s) {
        String by = x.talk == null ? "" : x.talk.by;
        return Text.fold("Câu " + x.no + " " + x.topic + " " + x.question() + " " + x.answer() + " " + by + " " + x.say.label + " " + x.round).contains(s)
                || x.ask != null && Text.fold(x.ask.path() + " " + x.ask.stt() + " " + x.ask.branch() + " " + x.ask.member()).contains(s);
    }

    // ------------------------------------------------------------------ for the file
    /** The function a question is about, as the client would call it. */
    public static String topic(Questions.Ask a, ProjectData d) {
        ProjectData.Row r = d == null || a.ref() == null ? null : d.row(a.ref().rowId());
        String name = r == null ? "" : r.name, branch = Text.nz(a.branch());
        if (!name.isBlank()) {
            return name;
        }
        int i = branch.lastIndexOf(Hierarchy.SEP.trim());
        return (i < 0 ? branch : branch.substring(i + Hierarchy.SEP.trim().length())).strip();
    }

    public static List<Asks.Ask> asks(Questions q, ProjectData d) {
        return q.all.stream().filter(a -> a.item().kind() == QaItem.Kind.QA).map(a -> new Asks.Ask(a.item(), a.no(), topic(a, d))).toList();
    }
}
