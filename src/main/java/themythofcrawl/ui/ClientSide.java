package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.client.Asks;
import themythofcrawl.client.Shared;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientBoard;
import themythofcrawl.project.ClientBoard.Line;
import themythofcrawl.project.ClientBoard.Say;
import themythofcrawl.project.ClientPicture;
import themythofcrawl.project.PictureLook;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.25: one question of the page Khách hàng: what the client says, what can be done with it, and the pictures as he gets them. EDT. */
final class ClientSide extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int PICTURES = 12, TALK = 6;

    private final transient ClientPage page;
    private final SidePane.Column column = new SidePane.Column();
    private final JScrollPane scroll;
    private transient Object shown;
    private String showing = "";
    private final transient Map<String, ClientParts.Shot> shots = new LinkedHashMap<>();
    private volatile int turn;

    ClientSide(ClientPage page) {
        super(new BorderLayout());
        this.page = page;
        scroll = MainPanel.scroll(column);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll);
        setMinimumSize(new Dimension(Theme.current().scaled(240), 0));
    }

    static Function<Theme, Theme.Token> tone(Say s) {
        return switch (s) {
            case ANSWER, CHANGED, PICTURE -> t -> t.success;
            case ASKS_BACK, TWO, OUTSIDE, LOST, ERASED, GONE, EDITED, DELETED, LEAVES -> t -> t.warning;
            case WAITS, ROUND -> t -> t.accent;
            case FRESH, DONE -> t -> t.neutral;
        };
    }

    /** {@code l} null = nothing is picked. */
    void show(Line l, Shared s, Map<String, PictureLook> looks) {
        Object sign = l == null ? null : List.of(l.id(), l.no(), l.topic(), l.say(), l.round(), l.question(), l.answer(), l.ask() == null ? "" : l.ask().item(), talk(l.talk()), news(l, s), looksOf(l, looks), page.canAct());
        if (sign == null ? shown == null && column.getComponentCount() > 0 : sign.equals(shown)) {
            return;
        }
        boolean same = l != null && l.id().equals(showing);
        int at = scroll.getVerticalScrollBar().getValue();
        shown = sign;
        showing = l == null ? "" : l.id();
        turn++;
        shots.clear();
        jobs.clear();
        column.removeAll();
        if (l == null) {
            column.alone(SidePane.text("Bấm một dòng để xem đủ câu hỏi, câu trả lời và ảnh.", t -> t.baseFont, t -> t.neutral), Theme.SPACE_4);
        } else {
            head(l);
            answer(l);
            others(l, s);
            before(l);
            pictures(l, looks);
        }
        column.end();
        column.revalidate();
        column.repaint();
        load();
        if (!same) {
            javax.swing.SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
        } else {
            scroll.getVerticalScrollBar().setValue(at);
        }
    }

    private static Object talk(Shared.Talk t) {
        return t == null ? "" : List.of(t.answer, t.by, t.at, t.taken, t.erased, List.copyOf(t.others), t.since, t.gone, t.in);
    }

    private static Object news(Line l, Shared s) {
        return s == null ? "" : List.of(s.strays(l.id()).stream().map(x -> x.key).toList(), s.gifts(l.id()).stream().map(g -> g.sha + g.state).toList(), s.turn);
    }

    private static Object looksOf(Line l, Map<String, PictureLook> looks) {
        return l.ask() == null ? "" : l.ask().item().images().stream().map(n -> looks.get(PictureLook.key(l.id(), n))).map(x -> x == null ? "" : x.sign()).toList();
    }

    // ------------------------------------------------------------------ the parts
    private void head(Line l) {
        SidePane.Stack p = new SidePane.Stack(Theme.SPACE_2);
        OneRow row = new OneRow(26);
        row.setBorder(null);
        row.left(Ui.bold(l.no() > 0 ? "Câu " + l.no() : l.say() == Say.LOST ? "Không rõ câu nào" : "Câu hỏi"));
        if (!l.topic().isEmpty()) {
            row.middle(Ui.muted(l.topic()));
        }
        row.right(new Pill(l.say().label, tone(l.say())));
        p.add(row);
        if (!l.question().isEmpty()) {
            p.add(SidePane.text(l.question(), t -> t.branchFont, null));
        }
        if (l.ask() != null) {
            p.add(SidePane.row(Ui.secondaryBtn("Mở ở Hỏi đáp", t -> Icons.chat(t.fg, 14), () -> page.openQuestion(l.id()))));
        }
        column.alone(p, Theme.SPACE_4);
    }

    private void answer(Line l) {
        SidePane.Stack p = new SidePane.Stack(Theme.SPACE_2);
        Shared.Talk t = l.talk();
        List<JButton> b = new ArrayList<>();
        switch (l.say()) {
            case ANSWER, CHANGED -> {
                p.add(who("Khách trả lời", t.by, t.at));
                p.add(ClientParts.said(t.answer, x -> x.success));
                if (l.say() == Say.CHANGED) {
                    p.add(small("Câu bạn đã nhận trước đó: " + t.taken));
                }
                b.add(Ui.solidPrimary("Nhận câu này", x -> Icons.check(x.accent.onSolid(), 14), () -> page.take(List.of(l))));
                b.add(Ui.secondaryBtn("Hỏi lại...", x -> Icons.chat(x.fg, 14), () -> page.reply(l)));
            }
            case ASKS_BACK -> {
                p.add(who("Khách viết", t.by, t.at));
                p.add(ClientParts.said(t.answer, x -> x.warning));
                b.add(Ui.solidPrimary("Trả lời khách...", x -> Icons.chat(x.accent.onSolid(), 14), () -> page.reply(l)));
                b.add(Ui.secondaryBtn("Coi là đã trả lời", x -> Icons.check(x.fg, 14), () -> page.take(List.of(l))));
            }
            case TWO -> {
                p.add(small("Khách trả lời câu này ở hai chỗ, hai câu khác nhau. Chọn câu đúng."));
                two(p, l, new Shared.Alt(t.answer, t.by, "file đang dùng"));
                t.others.forEach(o -> two(p, l, o));
            }
            case ERASED -> {
                p.add(who("Khách đã xóa câu trả lời này", t.by, t.at));
                p.add(ClientParts.said(t.erased, x -> x.warning));
                b.add(Ui.secondaryBtn("Biết rồi, vẫn giữ", x -> Icons.check(x.fg, 14), () -> page.note("Giữ câu trả lời khách đã xóa", l.id(), s -> s.known(l.id()))));
                b.add(Ui.secondaryBtn("Hỏi lại...", x -> Icons.chat(x.fg, 14), () -> page.reply(l)));
            }
            case WAITS, EDITED, GONE, LEAVES -> {
                p.add(small("Khách chưa trả lời. " + since(t)));
                if (l.say() == Say.EDITED) {
                    p.add(small("Câu này đã sửa sau lần cập nhật trước. Cập nhật file thì khách thấy bản mới."));
                } else if (l.say() == Say.GONE) {
                    p.add(small("Khách đã xóa câu này khỏi file. Cập nhật file thì câu có lại."));
                }
                if (l.say() == Say.LEAVES) {
                    p.add(small("Lần cập nhật tới câu này không còn trong file."));
                    b.add(Ui.secondaryBtn("Giữ lại trong file", x -> Icons.undo(x.fg, 14), () -> page.hold(l.id(), false)));
                } else {
                    b.add(Ui.secondaryBtn("Rút khỏi file", x -> Icons.minus(x.fg, 14), () -> page.hold(l.id(), true)));
                }
            }
            case ROUND -> {
                p.add(small("Câu này đang chờ trong file của " + l.round() + ". Tích vào thì lần cập nhật tới câu cũng nằm trong file chung."));
                b.add(Ui.secondaryBtn("Xem " + l.round(), x -> Icons.document(x.fg, 14), () -> page.round(l.id())));
            }
            case FRESH -> p.add(small(page.ticked(l.id()) ? "Câu này vào file ở lần cập nhật tới. Bỏ tích thì để sau." : "Câu này chưa được tích nên chưa vào file."));
            case DELETED -> p.add(small("Câu này đã xóa trong dự án. Lần cập nhật tới câu rời khỏi file."));
            case DONE -> {
                QaItem q = l.ask() == null ? null : l.ask().item();
                if (q != null && !q.answer().isBlank()) {
                    p.add(who("Đã trả lời", q.answeredBy(), t != null && !t.taken.isBlank() ? t.at : 0));
                    p.add(ClientParts.said(q.answer(), x -> x.neutral));
                } else {
                    p.add(small("Đã đóng, không cần trả lời."));
                }
            }
            case OUTSIDE, PICTURE, LOST -> { }
        }
        if (!b.isEmpty()) {
            p.add(buttons(b));
        }
        if (p.getComponentCount() > 0) {
            column.section(p, false);
        }
    }

    private void two(SidePane.Stack p, Line l, Shared.Alt a) {
        p.add(who("Khách trả lời" + (a.where().isBlank() ? "" : " trong " + a.where()), a.by(), 0));
        p.add(ClientParts.said(a.text(), x -> x.success));
        p.add(buttons(List.of(Ui.secondaryBtn("Chọn câu này", x -> Icons.check(x.fg, 14), () -> page.note("Chọn một trong hai câu trả lời", l.id(), s -> s.choose(l.id(), a.text()))))));
    }

    /** Words and pictures that do not stand in a yellow cell. */
    private void others(Line l, Shared s) {
        List<Shared.Stray> strays = l.stray() != null ? List.of(l.stray()) : s == null ? List.of() : s.strays(l.id());
        for (Shared.Stray x : strays) {
            SidePane.Stack p = new SidePane.Stack(Theme.SPACE_2);
            p.add(who("Khách ghi ở chỗ khác" + (x.where.isBlank() ? "" : " (" + x.where + ")"), "", x.at));
            p.add(ClientParts.said(x.text, t -> t.warning));
            List<JButton> b = new ArrayList<>();
            if (l.stray() == null) {
                b.add(Ui.secondaryBtn("Đây là câu trả lời", t -> Icons.check(t.fg, 14), () -> page.belongs(x, l.id())));
            }
            b.add(Ui.secondaryBtn(l.stray() == null ? "Của câu khác..." : "Chọn câu...", t -> Icons.move(t.fg, 14), () -> page.which(x)));
            b.add(Ui.secondaryBtn("Bỏ qua", null, () -> page.note("Bỏ qua chữ khách ghi ở chỗ khác", l.id(), z -> z.drop(x.key))));
            p.add(buttons(b));
            column.section(p, false);
        }
        List<Shared.Gift> gifts = l.gift() != null ? List.of(l.gift()) : s == null ? List.of() : s.gifts(l.id()).stream().filter(g -> g.state == Shared.State.WAITS).toList();
        if (!gifts.isEmpty()) {
            SidePane.Stack p = new SidePane.Stack(Theme.SPACE_2);
            p.add(who("Khách dán " + gifts.size() + " ảnh vào file", "", gifts.get(0).at));
            for (Shared.Gift g : gifts) {
                shot(p, "khach:" + g.file(), "Ảnh khách dán", () -> page.album().gift(g.file()));
            }
            List<JButton> b = new ArrayList<>();
            if (l.gift() == null && l.ask() != null) {
                b.add(l.say() == Say.PICTURE ? Ui.solidPrimary("Nhận " + gifts.size() + " ảnh", t -> Icons.check(t.accent.onSolid(), 14), () -> page.gifts(l.id(), gifts))
                        : Ui.secondaryBtn("Chỉ nhận ảnh", t -> Icons.check(t.fg, 14), () -> page.gifts(l.id(), gifts)));
            }
            b.add(Ui.secondaryBtn("Bỏ qua ảnh", null, () -> page.note("Bỏ qua ảnh khách dán", l.id(), z -> z.gifts(gifts.stream().map(g -> g.sha).toList(), Shared.State.DROPPED, null))));
            p.add(buttons(b));
            column.section(p, false);
        }
    }

    /** What was said before, as the client reads it. */
    private void before(Line l) {
        if (l.ask() == null) {
            return;
        }
        List<QaItem.Msg> m = l.ask().item().thread().stream().filter(QaItem.Msg::shown).toList();
        if (l.say() == Say.DONE && !m.isEmpty() && m.get(m.size() - 1).text().strip().equals(l.ask().item().answer().strip())) {
            m = m.subList(0, m.size() - 1);                                                  // it stands above
        }
        if (m.isEmpty()) {
            return;
        }
        SidePane.Stack p = new SidePane.Stack(Theme.SPACE_1);
        p.add(Ui.bold("Đã trao đổi"));
        if (m.size() > TALK) {
            p.add(small((m.size() - TALK) + " lời trước nữa xem ở Hỏi đáp"));
        }
        for (QaItem.Msg x : m.subList(Math.max(0, m.size() - TALK), m.size())) {
            p.add(small((x.fromCustomer() ? "Khách" : x.by()) + ", " + CompareLine.when(x.atMs())));
            p.add(SidePane.text(x.text(), t -> t.baseFont, null));
        }
        column.section(p, false);
    }

    private void pictures(Line l, Map<String, PictureLook> looks) {
        if (l.ask() == null || l.ask().item().images().isEmpty()) {
            return;
        }
        List<QaItem.QaImage> all = l.ask().item().orderedImages();
        SidePane.Stack p = new SidePane.Stack(Theme.SPACE_2);
        p.add(Ui.bold(l.talk() != null && l.talk().in ? "Ảnh đã gửi, đúng như khách thấy" : "Ảnh sẽ gửi, đúng như khách thấy"));
        int n = 0;
        for (QaItem.QaImage i : all.subList(0, Math.min(PICTURES, all.size()))) {
            n++;
            String of = "Ảnh " + n + (all.size() > 1 ? " trên " + all.size() : "") + (i.title().isBlank() ? "" : ": " + i.title());
            WrappedText says = small(of);
            p.add(says);
            shot(p, i.name(), of, () -> page.album().shown(l.id(), i.name()), says, of);
        }
        if (all.size() > PICTURES) {
            p.add(small("Còn " + (all.size() - PICTURES) + " ảnh nữa, xem ở Hỏi đáp"));
        }
        column.section(p, false);
    }

    private void shot(SidePane.Stack p, String key, String name, java.util.concurrent.Callable<byte[]> read) {
        shot(p, key, name, read, null, "");
    }

    private record Job(ClientParts.Shot shot, java.util.concurrent.Callable<byte[]> read, WrappedText says, String of) {
    }

    private final transient List<Job> jobs = new ArrayList<>();

    private void shot(SidePane.Stack p, String key, String name, java.util.concurrent.Callable<byte[]> read, WrappedText says, String of) {
        ClientParts.Shot s = new ClientParts.Shot(name, () -> ClientDialogs.picture(page.ui(), name, read));
        shots.put(key, s);
        p.add(s);
        jobs.add(new Job(s, read, says, of));
    }

    /** One after the other, each is shown as soon as it is there; stops when another question is shown. */
    private void load() {
        if (jobs.isEmpty()) {
            return;
        }
        List<Job> l = List.copyOf(jobs);
        jobs.clear();
        int mine = turn;
        page.ui().background("client-pictures", () -> {
            for (Job j : l) {
                if (mine != turn) {
                    break;
                }
                BufferedImage i = null, small = null;
                try {
                    i = QaPictures.decode(j.read.call());
                    small = QaPictures.shrink(i, 900, 2400);
                } catch (Exception e) {
                    page.ui().engine.log("Ảnh của câu hỏi: " + e, null);
                }
                BufferedImage s = small;
                double f = i == null ? 0 : ClientPicture.letters(i.getWidth(), i.getHeight());
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (mine == turn) {
                        j.shot.put(s);
                        if (j.says != null && s != null) {
                            j.says.setText(j.of + (f >= ClientPicture.SMALL ? ", chữ đủ to" : ", chữ nhỏ còn " + Math.round(f * 100) + "%"));
                        }
                        column.revalidate();
                    }
                });
            }
            return "";
        }, x -> { });
    }

    boolean read() {
        return shots.values().stream().allMatch(ClientParts.Shot::there);
    }

    // ------------------------------------------------------------------ words
    static WrappedText small(String s) {
        return SidePane.text(s, t -> t.smallFont, t -> t.neutral);
    }

    private static JComponent who(String what, String by, long at) {
        return SidePane.text(what + (by == null || by.isBlank() ? "" : ", " + by.strip()) + (at > 0 ? ", " + CompareLine.when(at) : ""), t -> t.smallBoldFont, t -> t.neutral);
    }

    private static String since(Shared.Talk t) {
        return t == null || t.since == 0 ? "" : "Vào file từ lần cập nhật thứ " + t.since + ".";
    }

    private JComponent buttons(List<JButton> b) {
        JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_2, Theme.SPACE_1));
        p.setOpaque(false);
        ((WrapLayout) p.getLayout()).setHgap(Theme.SPACE_2);
        p.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_2, 0, 0));
        b.forEach(x -> {
            x.setEnabled(page.canAct());
            p.add(Ui.tall(x));
        });
        return p;
    }

    /** What the question is for: a file of the round, or this one. */
    static boolean open(Line l) {
        return l.ask() != null && Asks.open(l.ask().item());
    }
}
