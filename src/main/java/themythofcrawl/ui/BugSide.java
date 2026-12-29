package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Audit;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: what proves the bug that is picked: how to do it again, what the role sent and got back, the questions and pictures of its API. EDT. */
final class BugSide {
    /** What the page does for it. */
    interface Does {
        void edit();

        void open();

        void status(BugMark.Status s);

        void close();
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final OneRow head = new OneRow(Theme.BAR_PAGE);
    final BarButton status = new BarButton("").before("Tình trạng:");
    final BarButton role = new BarButton("").before("Gọi bằng:");
    private final Pill level = Pill.badge(" ", t -> t.neutral);
    private final JLabel title = Ui.bold(" ");
    private final JLabel got = Ui.muted("");
    private final SidePane.Column column = new SidePane.Column();
    private final JScrollPane facts = MainPanel.scroll(column);
    private final MessagePair pair;
    private final JSplitPane parts;
    private final JComponent said;
    private final MainPanel ui;
    private final Does does;
    private final Thumbs small;
    private Engine.BugRow row;
    private RoleResult shown;
    /** What stands there now, so that a reload that changes nothing does not scroll the messages up. */
    private List<Object> sign = List.of();

    BugSide(MainPanel ui, Does does) {
        this.ui = ui;
        this.does = does;
        Theme t = Theme.current();
        small = new Thumbs(ui, 2 * t.scaled(150), 2 * t.scaled(90), column::repaint);
        pair = new MessagePair(ui, PairLook.BUGS, false);
        status.setToolTipText("Đổi tình trạng của lỗi này");
        status.opens(() -> statusMenu(row == null ? null : row.bug().status(), does::status).menu());
        role.setToolTipText("Xem request và response của vai trò khác");
        role.opens(this::roleMenu);
        BarButton edit = new BarButton("Sửa...").glyph(Icons::edit);
        edit.setToolTipText("Sửa loại, mức độ, vai trò, cách làm lại (F2)");
        edit.addActionListener(Ui.safe(e -> does.edit()));
        BarButton open = new BarButton("Mở API").glyph(Icons::api);
        open.setToolTipText("Mở API của lỗi này ở Bảng API (Enter)");
        open.addActionListener(Ui.safe(e -> does.open()));
        BarButton close = BarButton.icon(ListSide::x, "Đóng khung bằng chứng");
        close.setToolTipText("Đóng khung này. Mở lại bằng thanh mỏng ở đáy trang");
        close.addActionListener(Ui.safe(e -> does.close()));
        for (JButton b : List.of(status, role, edit, open, close)) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        head.left(level).middle(title).right(got, role, status, edit, open, close);
        head.fold("got", got).squeeze("words", edit, open).squeeze("role", role);
        facts.setBorder(BorderFactory.createEmptyBorder());
        said = small(facts);
        parts = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, said, small(pair.panel));
        parts.setResizeWeight(0.3);
        parts.setBorder(BorderFactory.createEmptyBorder());
        panel.add(ListPage.framed(head, x -> x.surfaceAlt), BorderLayout.NORTH);
        panel.add(parts, BorderLayout.CENTER);
    }

    /** V_16.24: the messages can take the room of the list of bugs and of the words about this one. */
    void grows(SideSplit page) {
        pair.panel.grows(page::grown, on -> {
            page.grow(on);
            said.setVisible(!page.grown());
            parts.setDividerSize(page.grown() ? 0 : 6);
            parts.resetToPreferredSizes();
        });
    }

    TwoSides pair() {
        return pair.panel;
    }

    /** May get as narrow as the window wants. */
    private static JComponent small(Component c) {
        JPanel p = new JPanel(new BorderLayout());
        p.add(c);
        p.setMinimumSize(new Dimension(Theme.current().scaled(120), 0));
        p.setPreferredSize(new Dimension(Theme.current().scaled(300), 0));
        return p;
    }

    static ClusterMenu statusMenu(BugMark.Status now, Consumer<BugMark.Status> set) {
        ClusterMenu m = ClusterMenu.popup();
        for (BugMark.Status s : BugMark.Status.values()) {
            m.pick(s.label, s.open() ? null : "không tính là đang mở", s == now, () -> set.accept(s));
        }
        return m;
    }

    private javax.swing.JPopupMenu roleMenu() {
        ClusterMenu m = ClusterMenu.popup();
        if (row != null) {
            for (RoleResult r : row.group().entries()) {
                String w = ApiLook.roleWords(row.group(), r);
                m.pick(name(r), w.substring(w.indexOf(": ") + 2), r == shown, () -> message(r));
            }
        }
        return m.menu();
    }

    private static String name(RoleResult r) {
        return r.original() ? "Lúc crawl" : r.roleName();
    }

    /** The one it was found with; when nothing says which, or it has sent nothing, the crawl itself. */
    static RoleResult proof(Engine.BugRow b) {
        for (RoleResult r : b.group().results()) {
            if (!b.bug().role().isEmpty() && (r.roleName().equalsIgnoreCase(b.bug().role()) || Text.nz(r.roleKey()).equalsIgnoreCase(b.bug().role())) && r.status() != null) {
                return r;
            }
        }
        return b.group().origResult();
    }

    Engine.BugRow shown() {
        return row;
    }

    void show(Engine.BugRow b) {
        boolean other = b == null || row == null || !row.bug().id().equals(b.bug().id());
        row = b;
        panel.setVisible(b != null || panel.isVisible());
        if (b == null) {
            sign = List.of();
            return;
        }
        BugMark x = b.bug();
        ApiGroup g = b.group();
        level.setText(x.severity().label);
        level.setToken(t -> BugsPage.tone(t, x.severity()));
        title.setText(x.type().label + ", " + Text.apiLabel(g.gid()));
        status.setText(x.status().label);
        status.look(BarButton.Look.TINT, t -> BugsPage.tone(t, x.status()));
        RoleResult r = other || !g.entries().contains(shown) ? proof(b) : shown;
        List<Object> now = List.of(x, g.branch(), g.qa(), Theme.current());
        if (!now.equals(sign)) {
            sign = now;
            facts(b);
        }
        message(r);
    }

    private String was = "";

    private void message(RoleResult r) {
        shown = r;
        ApiGroup g = row.group();
        role.setText(name(r));
        got.setText(r.status() == null ? "Chưa gửi" : "");
        head.want(got, r.status() == null);
        String now = g.gid() + "/" + r.id() + "/" + r.original() + "/" + r.at() + "/" + r.status() + "/" + r.length();
        if (now.equals(was)) {
            return;
        }
        was = now;
        pair.about(g, r);
        pair.req.show(g.service(), ui.engine.shownRequestOf(g, r));
        pair.resp.show(g.service(), ui.engine.responseOf(g, r));
    }

    // ------------------------------------------------------------------ the words
    private void facts(Engine.BugRow b) {
        BugMark x = b.bug();
        ApiGroup g = b.group();
        column.removeAll();
        SidePane.Stack how = new SidePane.Stack();
        how.add(x.note().isEmpty() ? SidePane.text("Chưa ghi lỗi là gì và làm lại thế nào. Bấm Sửa... để ghi.", t -> t.baseFont, t -> t.neutral) : SidePane.text(x.note(), t -> t.baseFont, null));
        column.section(SidePane.titled("Lỗi là gì, làm lại thế nào", how), false);
        SidePane.Grid l = new SidePane.Grid();
        l.line("API", g.method() + " " + g.shownPath(), null);
        l.line("Nhánh", Hierarchy.normalize(g.branch()), null);
        l.line("Loại", x.type().explain + ("-".equals(x.type().code) ? "" : " (" + x.type().code.replace(" · ", ", ") + ")"), null);
        if (!x.role().isEmpty()) {
            l.line("Vai trò", x.role(), null);
        }
        long ok = g.results().stream().filter(r -> r.status() != null).count();
        l.line("Kết quả", ok == 0 ? "Chưa gửi bằng vai trò nào" : ApiLook.words(g), ok == 0 ? t -> t.neutral : t -> t.audit(Audit.level(g)));
        l.line("Ghi bởi", (x.by().isEmpty() ? "" : x.by() + ", ") + CarryDialogs.when(x.atMs()), t -> t.neutral);
        column.section(l, false);
        List<QaItem> qa = g.qa();
        if (!qa.isEmpty()) {
            SidePane.Stack s = new SidePane.Stack(Theme.SPACE_2);
            for (QaItem q : qa) {
                question(s, g, q);
            }
            column.section(SidePane.titled("Hỏi đáp và ảnh", s), false);
        }
        column.end();
        column.revalidate();
        column.repaint();
        javax.swing.SwingUtilities.invokeLater(() -> facts.getVerticalScrollBar().setValue(0));
    }

    private void question(SidePane.Stack s, ApiGroup g, QaItem q) {
        s.add(SidePane.text(Text.blank(q.question()) ? "(chưa viết câu hỏi)" : Text.cut(q.question().strip(), 400), t -> t.baseFont, null));
        if (!Text.blank(q.answer())) {
            s.add(SidePane.text("Trả lời: " + Text.cut(q.answer().strip(), 300), t -> t.baseFont, t -> t.success));
        }
        LinkButton open = new LinkButton(q.kind() == QaItem.Kind.QA ? "Mở câu hỏi" : "Mở ghi chú", () -> ui.qaPage.open(q.id()));
        open.setToolTipText("Mở ở Dự án > Hỏi đáp");
        if (q.imgs().isEmpty()) {
            s.add(SidePane.row(open));
            return;
        }
        JPanel shots = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_2, Theme.SPACE_1));
        shots.setOpaque(false);
        shots.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_2, 0, 0));
        Theme t = Theme.current();
        for (QaItem.QaImage i : q.imgs()) {
            var shot = new ReviewParts.Shot(small, g.gid() + "/" + i.name(), () -> ui.engine.qaImage(g, i.name()), t.scaled(150), t.scaled(90));
            shot.setToolTipText(Text.blank(i.title()) ? "Mở câu hỏi có ảnh này" : i.title());
            shot.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            shot.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    Ui.runSafe(shot, () -> ui.qaPage.open(q.id()));
                }
            });
            shots.add(shot);
        }
        s.add(shots);
        s.add(SidePane.row(open));
    }
}
