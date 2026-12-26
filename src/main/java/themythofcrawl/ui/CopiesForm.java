package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;

import themythofcrawl.app.Engine;
import themythofcrawl.app.PlaceMoves;
import themythofcrawl.app.TagDesk;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.ApiTagCatalog.TagDef;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Các lần bắt": one API was captured at several branches: which capture the others are compared with, which stay in sight. Every change
 * counts at once and can be taken back. {@link #open} puts it into a window that stays beside the tree. EDT.
 */
final class CopiesForm {
    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final GroupTable table = new GroupTable("Các lần bắt", this::picked);
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), this::undo);
    final JButton main = Ui.solidPrimary("Chỉ giữ bản gốc", null, this::main);
    final JButton origin = Ui.secondaryBtn("Đặt làm bản gốc", t -> Icons.star(t.fg, 14), this::origin);
    final JButton beside = Ui.secondaryBtn("Đưa về cạnh bản gốc", t -> Icons.move(t.fg), this::beside);
    final JButton hide = Ui.secondaryBtn("Ẩn lần này", t -> Icons.hide(t.fg), this::hide);
    final JButton go = Ui.secondaryBtn("Mở API", t -> Icons.api(t.fg), this::go);
    private final Pill method = Pill.badge("GET", t -> t.method("GET"));
    private final ApiPathLine path;
    private final WrappedText says = WrappedText.muted("", 700);
    private final MainPanel ui;
    private final Engine engine;
    private final Consumer<String> say;
    private final Runnable changed;
    private final Deque<Runnable> steps = new ArrayDeque<>();
    /** The captures shown, the first one first. */
    private List<ApiGroup> all = List.of();
    private String key = "";

    CopiesForm(MainPanel ui, Consumer<String> say, Runnable changed) {
        this.ui = ui;
        this.engine = ui.engine;
        this.say = say;
        this.changed = changed;
        path = new ApiPathLine(ui);
        table.columns(List.of(new Column("Lần", 84, 70, 110), new Column("API", 62, 54, 90), new Column("Nhánh", 260, 120, 0), new Column("Tình trạng", 112, 96, 140),
                new Column("STT", 62, 48, 90), new Column("Nhãn", 120, 70, 0), new Column("Bắt lúc", 128, 90, 170)));
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(220)));
        JPanel top = new SidePane.Stack(Theme.SPACE_2);
        JPanel line = new JPanel(new BorderLayout(Theme.SPACE_1, 0));
        line.setOpaque(false);
        line.add(method, BorderLayout.WEST);
        line.add(path, BorderLayout.CENTER);
        top.add(line);
        top.add(says);
        JPanel low = Ui.flow(FlowLayout.LEFT, go, origin, beside, hide);
        low.setOpaque(false);
        low.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        panel.setOpaque(false);
        panel.add(top, BorderLayout.NORTH);
        panel.add(s, BorderLayout.CENTER);
        panel.add(low, BorderLayout.SOUTH);
        Ui.key(table.table, "ENTER", this::go);
        Ui.key(table.table, "F2", this::move);
        Ui.key(table.table, "DELETE", this::remove);
        Ui.onDoubleClick(table.table, this::go);
        Ui.onPopup(table.table, e -> menu().menu().show(table.table, e.getX(), e.getY()));
        for (JComponent c : List.of(table.table, panel)) {
            c.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ctrl Z"), "undo");
        }
        panel.getActionMap().put("undo", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                Ui.runSafe(panel, CopiesForm.this::undo);
            }
        });
    }

    // ------------------------------------------------------------------ what is shown
    /** The captures of this API, {@code g} picked. */
    void show(ApiGroup g) {
        String now = TagDesk.keyOf(g);
        if (!now.equals(key)) {
            key = now;
            steps.clear();                                   // what was done to another API is not taken back from here
            say.accept("");
        }
        fill();
        table.pick(id(g));
    }

    private static String id(ApiGroup g) {
        return "g" + g.gid();
    }

    void fill() {
        List<ApiGroup> l = new ArrayList<>(engine.copiesOf(key).stream().filter(g -> g.foldedInto() == 0).toList());
        if (l.isEmpty()) {
            engine.groups().stream().filter(g -> TagDesk.keyOf(g).equals(key)).forEach(l::add);    // an old one that nobody remembers a place of
        }
        l.sort(Comparator.comparing((ApiGroup g) -> !engine.isOrigin(g)).thenComparingInt(ApiGroup::dupNo).thenComparingInt(ApiGroup::gid));
        all = l;
        path.show(first());
        method.setVisible(first() != null);
        if (first() != null) {
            String m = first().method();
            method.setText(m);
            method.setToken(t -> t.method(m));
        }
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            ApiGroup g = l.get(i);
            PlacesPage.Seen s = PlacesPage.seen(g);
            String stt = engine.numbers().of(g);
            out.add(new Line(id(g), "", List.of((engine.isOrigin(g) ? Cell.in("Bản gốc", t -> t.accent) : Cell.of(PlacesPage.which(engine, g))).by(i), Cell.of(String.valueOf(g.gid())).by(g.gid()),
                    Cell.of(Hierarchy.normalize(g.branch())), Cell.chip(s.label, s.tone, null), Cell.of(stt), Cell.of(tags(g)), Cell.of(CarryDialogs.when(g.createdMillis())).by(g.createdMillis())), null));
        }
        table.show(out);
        if (table.pickedIds().isEmpty() && !out.isEmpty()) {
            table.pick(out.get(0).id());
        }
        undo.setEnabled(!steps.isEmpty());
        picked();
    }

    int steps() {
        return steps.size();
    }

    private String tags(ApiGroup g) {
        return g.tags().stream().map(t -> {
            TagDef d = engine.tagCatalog().byId(t);
            return d == null ? t : d.label();
        }).collect(Collectors.joining(", "));
    }

    ApiGroup first() {
        return all.isEmpty() ? null : all.get(0);
    }

    List<ApiGroup> picks() {
        List<String> ids = table.pickedIds();
        return all.stream().filter(g -> ids.contains(id(g))).toList();
    }

    private ApiGroup one() {
        List<ApiGroup> l = picks();
        return l.size() == 1 ? l.get(0) : null;
    }

    private boolean others() {
        return all.stream().filter(g -> !engine.isOrigin(g)).anyMatch(g -> !g.hidden());
    }

    private List<ApiGroup> waiting() {
        return picks().stream().filter(ApiGroup::dupPending).toList();
    }

    private List<ApiGroup> gone() {
        return picks().stream().filter(ApiGroup::hidden).toList();
    }

    private void picked() {
        if (key == null || go == null) {
            return;
        }
        List<ApiGroup> l = picks();
        ApiGroup g = one(), o = first();
        says.setText(all.isEmpty() ? "Không còn lần bắt nào của API này." : g != null ? PlacesSide.about(engine, g) : l.isEmpty() ? "Bôi một dòng để xử lý." : "Đang bôi " + l.size() + " lần bắt.");
        boolean keeps = !waiting().isEmpty(), back = !keeps && !gone().isEmpty();
        main.setText(keeps ? waiting().size() > 1 ? "Giữ thêm " + waiting().size() + " lần này" : "Giữ thêm lần này" : back ? gone().size() > 1 ? "Hiện lại " + gone().size() + " lần này" : "Hiện lại" : "Chỉ giữ bản gốc");
        main.setEnabled(keeps || back || others());
        main.setToolTipText(keeps ? "Hiện API này ở cả hai nhánh" : back ? "Đưa trở lại Thu thập" : others() ? "Ẩn các lần khác, bản gốc vẫn hiện" : "Các lần khác đã ẩn hết");
        go.setEnabled(g != null && !g.hidden());
        go.setToolTipText(g != null && g.hidden() ? "Lần này đang ẩn, bấm Hiện lại trước" : "Mở ở Bảng API");
        origin.setEnabled(g != null && !engine.isOrigin(g));
        origin.setToolTipText(g != null && engine.isOrigin(g) ? "Lần này đã là bản gốc" : "Các lần khác so với lần này");
        beside.setEnabled(g != null && !engine.isOrigin(g) && !g.hidden() && o != null && !Hierarchy.same(o.branch(), g.branch()));
        hide.setEnabled(l.stream().anyMatch(x -> !x.hidden() && !engine.isOrigin(x)));
        hide.setToolTipText(l.stream().allMatch(engine::isOrigin) ? "Bản gốc luôn hiện. Muốn ẩn thì đặt lần khác làm bản gốc trước" : "Không hiện ở Thu thập nữa, mọi thứ vẫn lưu");
        panel.revalidate();
        panel.repaint();
    }

    // ------------------------------------------------------------------ changes
    private void did(String words, Runnable back) {
        steps.push(back);
        after();
        say.accept(words + ". Bấm Hoàn tác để lấy lại.");
    }

    private void after() {
        fill();
        ui.tick(true);
        changed.run();
    }

    private void did(String words, PlaceMoves.Done d) {
        if (d != null) {
            did(words, () -> engine.moves().undo(d));
        }
    }

    void undo() {
        if (!steps.isEmpty()) {
            steps.pop().run();
            after();
            say.accept("");
        }
    }

    void main() {
        List<ApiGroup> keep = waiting(), back = gone();
        if (!keep.isEmpty()) {
            did(keep.size() > 1 ? "Đã giữ thêm " + keep.size() + " lần" : "Đã giữ thêm ở " + Hierarchy.leaf(keep.get(0).branch()), engine.moves().keep(keep, "giữ thêm"));
        } else if (!back.isEmpty()) {
            did(back.size() > 1 ? "Đã hiện lại " + back.size() + " lần" : "Đã hiện lại ở " + Hierarchy.leaf(back.get(0).branch()), engine.moves().show(back));
        } else {
            onlyFirst();
        }
    }

    void onlyFirst() {
        PlaceMoves.Done d = engine.moves().onlyFirst(List.of(key), "chỉ giữ bản gốc");
        if (d != null) {
            did(d.moved > 0 ? "Chỉ giữ bản gốc, đã ẩn " + d.moved + " lần khác" : "Đã giữ bản gốc", d);
        }
    }

    void origin() {
        ApiGroup g = one();
        if (g != null) {
            did(Text.apiLabel(g.gid()) + " là bản gốc", engine.moves().first(g));
        }
    }

    void hide() {
        List<ApiGroup> l = picks().stream().filter(g -> !g.hidden() && !engine.isOrigin(g)).toList();
        if (!l.isEmpty()) {
            did(l.size() > 1 ? "Đã ẩn " + l.size() + " lần" : "Đã ẩn " + PlacesPage.which(engine, l.get(0)).toLowerCase(java.util.Locale.ROOT), engine.moves().hide(l, "không giữ"));
        }
    }

    void beside() {
        ApiGroup g = one(), o = first();
        if (g != null && o != null && beside.isEnabled()) {
            did(Text.apiLabel(g.gid()) + " đã sang " + Hierarchy.leaf(o.branch()), engine.moves().move(List.of(g), o.branch(), null, "về cạnh bản gốc"));
        }
    }

    /** The window that asks for the branch says itself what it did, and the page offers the way back. */
    private void move() {
        List<ApiGroup> l = picks().stream().filter(g -> !g.hidden()).toList();
        if (!l.isEmpty()) {
            ui.moveDialog(l, () -> {
                fill();
                changed.run();
            });
        }
    }

    private boolean again() {
        PlacementBook.Record r = engine.book().get(key);
        return r != null && r.tags.contains(ApiTagCatalog.TAG_REFRESH) || all.stream().anyMatch(g -> g.hasTag(ApiTagCatalog.TAG_REFRESH));
    }

    void tag() {
        boolean on = !again();
        TagDesk.Done d = engine.tagDesk().put(List.of(key), ApiTagCatalog.TAG_REFRESH, on);
        if (d != null) {
            did(on ? "Đã gắn nhãn Tải lại" : "Đã gỡ nhãn Tải lại", () -> engine.tagDesk().undo(d));
        }
    }

    void remove() {
        List<ApiGroup> l = picks();
        if (!l.isEmpty()) {
            did(l.size() > 1 ? "Đã xóa " + l.size() + " lần bắt" : "Đã xóa " + Text.apiLabel(l.get(0).gid()), remove(l));
        }
    }

    private Runnable remove(List<ApiGroup> l) {
        themythofcrawl.app.Removals.Done d = engine.removals().remove(l, "xóa ở Các lần bắt");
        return () -> {
            if (engine.removals().undo(d) == 0) {
                ui.info("Đã quá 2 phút, các lần bắt này không lấy lại được nữa.");
            }
        };
    }

    private void go() {
        ApiGroup g = one();
        if (g != null && !g.hidden()) {
            ui.jumpToGroup(g);
        } else if (g != null) {
            say.accept("Lần này đang ẩn. Bấm Hiện lại trước.");
        }
    }

    private void number() {
        ApiGroup g = one();
        if (g == null) {
            return;
        }
        if (engine.config().copySttFallback != Config.CopyFallback.COUNTER) {
            SttDialog.ask(ui, g);
            fill();
            return;
        }
        String s = ui.ask("Số của " + Text.apiLabel(g.gid()) + " khi chép, để trống thì tự tăng dần:", g.copyStt() == null ? "" : String.valueOf(g.copyStt()));
        if (s == null) {
            return;
        }
        if (!s.trim().matches("[1-9]\\d{0,7}|")) {
            say.accept("Số khi chép là số nguyên từ 1, ví dụ 15.");
            return;
        }
        Integer was = g.copyStt();
        engine.setApiCopyStt(g, s.isBlank() ? null : Integer.valueOf(s.trim()));
        did("Đã đổi số khi chép", () -> engine.setApiCopyStt(g, was));
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        List<ApiGroup> l = picks();
        ApiGroup g = one();
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở API", Icons::api, "Enter", go.isEnabled(), this::go);
        m.item("Xem chỗ đang giữ", Icons::compass, () -> ui.showPlaceOf(key));
        m.cluster(Theme.Cluster.ARRANGE);
        if (main.isEnabled()) {
            m.item(main.getText(), Icons::check, this::main);
        }
        if (!main.getText().equals("Chỉ giữ bản gốc")) {
            m.item("Chỉ giữ bản gốc", Icons::check, null, others(), this::onlyFirst);
        }
        m.item("Đặt làm bản gốc", Icons::star, null, origin.isEnabled(), this::origin);
        m.item("Đưa về cạnh bản gốc", Icons::move, null, beside.isEnabled(), this::beside);
        m.item("Chuyển sang nhánh khác...", Icons::branch, "F2", l.stream().anyMatch(x -> !x.hidden()), this::move);
        m.item(engine.config().copySttFallback == Config.CopyFallback.COUNTER ? "Sửa số khi chép..." : "Sửa STT...", Icons::edit, null, g != null, this::number);
        m.item(again() ? "Gỡ nhãn Tải lại" : "Gắn nhãn Tải lại", Icons::tag, this::tag);
        m.cluster(Theme.Cluster.DANGER);
        m.item("Ẩn", Icons::hide, null, hide.isEnabled(), this::hide);
        m.item(l.size() > 1 ? "Xóa " + l.size() + " lần này" : "Xóa lần này", Icons::trash, "Delete", !l.isEmpty(), this::remove);
        return m;
    }

    // ------------------------------------------------------------------ the window
    record Open(DialogFrame frame, CopiesForm form) {
    }

    /** One window beside the page: asked for another API it shows that one. */
    static void open(MainPanel ui, ApiGroup g) {
        if (g == null) {
            ui.info("Chọn một API trước.");
            return;
        }
        Open o = ui.captures;
        if (o != null && o.frame.dialog.isVisible()) {
            o.form.show(g);
            o.frame.dialog.toFront();
        } else {
            ui.captures = open(ui, null, g);
        }
    }

    /** @param over the window it belongs to, null = the page */
    static Open open(MainPanel ui, DialogFrame over, ApiGroup g) {
        DialogFrame d = new DialogFrame(ui, over, "Các lần bắt", "Cùng một API gặp ở nhiều nhánh: giữ lần nào, lần nào là bản gốc.", 900);
        CopiesForm f = new CopiesForm(ui, s -> d.say(s, null), () -> { });
        f.show(g);
        d.fill(f.panel, Theme.SPACE_2);
        JButton act = Ui.secondaryBtn("Thao tác", t -> Icons.menu(t.fg, 14));
        act.addActionListener(Ui.safe(e -> f.menu().below(act)));
        d.left(act, f.undo);
        d.right(d.closeButton("Đóng"), f.main);
        d.begin(f.table.table);
        d.dialog.addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent e) {
                Ui.runSafe("các lần bắt", f::fill);
            }
        });
        d.show();
        return new Open(d, f);
    }
}
