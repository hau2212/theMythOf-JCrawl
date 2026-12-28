package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.IdSwap;
import themythofcrawl.core.IdSwap.In;
import themythofcrawl.core.IdSwap.Place;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Clock;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Đổi ID rồi gửi": which ID of the request, the one it becomes (from the pool or typed), what goes out then and by whom. The API itself
 * keeps the request that was captured unless one says otherwise. EDT.
 */
final class SwapIdForm {
    private static final String CRAWL = SendForm.CRAWL;
    private static final int MOST = 40;

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_3));
    final JComboBox<Place> old = new ThemedCombo<>();
    final JTextField fresh = new JTextField(24);
    final GroupTable pool = new GroupTable("Kho ID", this::taken).free();
    final TickLine also = new TickLine(this::along);
    final TickTable<String> who;
    final SegmentedToggle keep = new SegmentedToggle(
            SegmentedToggle.Option.of("Chỉ lần gửi này", "Request đã bắt của API giữ nguyên", t -> t.accent, null),
            SegmentedToggle.Option.of("Dùng luôn cho API này", "Các lần gửi sau cũng dùng ID mới, cho mọi vai trò", t -> t.accent, null));
    final JCheckBox add = new JCheckBox("Thêm ID này vào Kho ID");
    final WrappedText out = new WrappedText(" ", t -> t.monoFont, t -> t.fg, 560);
    final WrappedText about = new WrappedText(" ", t -> t.baseFont, t -> this.warns() ? t.warning.text() : t.muted, 560);
    final LinkButton each = new LinkButton("Cho mỗi vai trò một bản ghi riêng", () -> each());
    final JButton go = Ui.solidSend("Gửi", t -> Icons.send(t.send.onSolid()), () -> done());
    private final MainPanel ui;
    private final Engine engine;
    private final ApiGroup g;
    private final IdSwap ids;
    private final Runnable after;
    private final Set<String> keys = new HashSet<>(), expired;
    private final JPanel poolBox = new JPanel(new java.awt.CardLayout());
    private final JPanel more = new JPanel(new BorderLayout(0, Theme.SPACE_1)), eachLine = Ui.flow(FlowLayout.LEFT, each);
    private boolean ready, filling;
    private String shape = "";
    private Runnable changed = () -> { }, close = () -> { };

    SwapIdForm(MainPanel ui, ApiGroup g, Collection<RoleResult> targets, Runnable after) {
        this.ui = ui;
        this.engine = ui.engine;
        this.g = g;
        this.after = after;
        ids = engine.actionEngine().ids(g.path(), Blob.bytesOf(g.origRequest()));
        choices(ids).forEach(old::addItem);
        expired = new HashSet<>(ui.roles.expiredEnabledRoles());
        expired.retainAll(rows().stream().map(SwapIdForm::name).toList());
        who = new TickTable<>("Tài khoản để gửi", expired.isEmpty() ? new String[] {"Tài khoản"} : new String[] {"Tài khoản", "Đăng nhập"}, expired.isEmpty() ? new int[] {190} : new int[] {190, 92}, this::told);
        build();
        accounts();
        who.tick(targets.stream().map(SwapIdForm::name).toList());
        old.addActionListener(Ui.safe(e -> other()));
        Ui.onType(fresh, this::typed);
        fresh.addActionListener(Ui.safe(e -> go.requestFocusInWindow()));
        keep.onChange(i -> told());
        add.addActionListener(Ui.safe(e -> told()));
        ready = true;
        other();
    }

    /** The IDs of the request, each object once: the one the API acts on, then the others of the path from the end, then those of the query and the body. */
    static List<Place> choices(IdSwap s) {
        List<Place> l = new ArrayList<>(), all = new ArrayList<>();
        if (s.current() != null) {
            all.add(s.current());
        }
        List<Place> path = new ArrayList<>(s.places().stream().filter(p -> p.in() == In.PATH).toList());
        java.util.Collections.reverse(path);
        all.addAll(path);
        s.places().stream().filter(p -> p.in() != In.PATH).forEach(all::add);
        Set<Place> had = new HashSet<>();
        for (Place p : all) {
            if (had.add(p) && l.size() < MOST) {
                l.add(p);
                had.addAll(s.with(p));
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ how it stands
    private void build() {
        panel.setOpaque(false);
        old.getAccessibleContext().setAccessibleName("ID cần thay");
        old.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean picked, boolean focus) {
                return super.getListCellRendererComponent(l, v instanceof Place p ? Text.cut(p.value(), 44) + ", " + where(p) : "", i, picked, focus);
            }
        });
        fresh.getAccessibleContext().setAccessibleName("ID mới");
        fresh.setFont(Theme.current().monoFont);
        keep.setFixedHeight(Theme.CONTROL);
        keep.getAccessibleContext().setAccessibleName("Dùng ID mới tới khi nào");
        add.setOpaque(false);
        add.setSelected(true);
        add.setToolTipText("Lần sau có sẵn trong danh sách ở trên");
        pool.columns(List.of(new Column("ID", 160, 110, 0), new Column("Lấy từ", 96, 84, 170), new Column("API đã thấy ID này", 260, 120, 0), new Column("Giờ", 80, 80, 90)));
        Ui.onDoubleClick(pool.table, () -> go.requestFocusInWindow());

        JPanel two = new JPanel(new java.awt.GridLayout(1, 2, Theme.SPACE_4, 0));
        two.setOpaque(false);
        two.add(field("Thay ID", Ui.high(old)));
        two.add(field("Bằng ID mới", Ui.high(fresh)));
        more.setOpaque(false);
        more.add(Ui.muted("Cùng ID đó còn nằm ở"), BorderLayout.NORTH);
        more.add(also, BorderLayout.CENTER);
        SidePane.Stack top = new SidePane.Stack(Theme.SPACE_3);
        top.add(two);
        top.add(more);

        JScrollPane s = MainPanel.scroll(pool.table), w = MainPanel.scroll(who.table);
        WrappedText none = WrappedText.muted("Chưa có ID nào khác cùng loại. Kho tự nhặt ID từ các danh sách và API tạo mới khi bạn crawl, hoặc gõ thẳng ID mới vào ô ở trên.", 420);
        JPanel empty = new JPanel(new BorderLayout());
        empty.setOpaque(false);
        empty.add(none, BorderLayout.NORTH);
        poolBox.setOpaque(false);
        poolBox.add(s, "pool");
        poolBox.add(empty, "none");
        poolBox.setPreferredSize(new Dimension(10, Theme.current().scaled(34 + 30 * 5)));
        poolBox.setMinimumSize(new Dimension(10, Theme.current().scaled(110)));
        w.setPreferredSize(new Dimension(Theme.current().scaled(expired.isEmpty() ? 246 : 320), 10));
        w.setMinimumSize(new Dimension(Theme.current().scaled(200), 10));
        JPanel tables = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
        tables.setOpaque(false);
        tables.add(field("Kho ID, bấm một dòng để lấy", poolBox), BorderLayout.CENTER);
        tables.add(field("Gửi bằng", w), BorderLayout.EAST);

        JPanel times = Ui.flow(FlowLayout.LEFT, keep, add);
        times.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        eachLine.setBorder(BorderFactory.createEmptyBorder(-4, -7, 0, 0));
        SidePane.Stack low = new SidePane.Stack(Theme.SPACE_3);
        low.add(times);
        low.add(field("Request sẽ gửi", out));
        low.add(about);
        low.add(eachLine);
        panel.add(top, BorderLayout.NORTH);
        panel.add(tables, BorderLayout.CENTER);
        panel.add(low, BorderLayout.SOUTH);
    }

    private static JComponent field(String words, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        p.setOpaque(false);
        p.add(Ui.bold(words), BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    /** "sau products trên đường dẫn", "orderId trong body". */
    static String where(Place p) {
        return switch (p.in()) {
            case PATH -> p.name().isEmpty() ? "đoạn đầu của đường dẫn" : "sau " + Text.cut(p.name(), 30) + " trên đường dẫn";
            case QUERY -> Text.cut(p.name(), 40) + " trên đường dẫn, sau dấu hỏi";
            case BODY -> Text.cut(p.name(), 40) + " trong body" + (p.nth() > 0 ? ", lần thứ " + (p.nth() + 1) : "");
        };
    }

    private static String name(RoleResult r) {
        return r.original() ? CRAWL : Text.nz(r.roleKey());
    }

    private void accounts() {
        List<TickTable.Row<String>> l = new ArrayList<>();
        for (RoleResult r : rows()) {
            List<TickTable.Cell> cells = new ArrayList<>(List.of(TickTable.Cell.of(r.original() ? "Tài khoản crawl" : r.roleName())));
            if (!expired.isEmpty()) {
                cells.add(expired.contains(name(r)) ? TickTable.Cell.chip("Hết hạn", t -> t.danger) : TickTable.Cell.of(""));
            }
            l.add(new TickTable.Row<>(name(r), true, cells, null));
        }
        who.show(l);
    }

    private List<RoleResult> rows() {
        List<RoleResult> l = new ArrayList<>(List.of(g.origResult()));
        l.addAll(g.results());
        return l;
    }

    // ------------------------------------------------------------------ what is chosen
    Place main() {
        return (Place) old.getSelectedItem();
    }

    /** Another ID is to be replaced: the pool of its own kind, and the places that go along with it. */
    private void other() {
        Place p = main();
        keys.clear();
        ids.with(p).forEach(x -> keys.add(x.key()));
        places();
        List<Line> l = new ArrayList<>();
        ActionEngine a = engine.actionEngine();
        for (String id : a.live(p)) {
            ActionEngine.LiveIdSource s = a.source(p, id);
            l.add(new Line(id, "", List.of(Cell.mono(id), Cell.of(s == null ? "nhập tay" : s.how()), Cell.mono(s == null ? "" : Text.nz(s.api())),
                    Cell.of(s == null ? "" : Clock.hms(s.atMs())).by(s == null ? 0L : s.atMs())), s == null || s.status() == 0 ? null : "Site trả " + s.status()));
        }
        filling = true;
        pool.show(l);
        ((java.awt.CardLayout) poolBox.getLayout()).show(poolBox, l.isEmpty() ? "none" : "pool");
        String typed = fresh.getText().trim();
        if (!l.isEmpty() && (typed.isEmpty() || !typed.equals(own))) {
            fresh.setText(l.get(0).id());
            pool.pick(l.get(0).id());
        } else if (l.isEmpty() && !typed.equals(own)) {
            fresh.setText("");
        }
        filling = false;
        told();
    }

    /** What the user typed: another ID to replace does not wipe it. */
    private String own = "\0";

    private void typed() {
        if (filling) {
            return;
        }
        own = fresh.getText().trim();
        filling = true;
        if (pool.ids().contains(own)) {
            pool.pick(own);
        } else {
            pool.table.clearSelection();
        }
        filling = false;
        told();
    }

    private void taken() {
        if (!ready || filling || pool.current() == null) {
            return;
        }
        filling = true;
        fresh.setText(pool.current());
        own = "\0";
        filling = false;
        told();
    }

    private void places() {
        Place p = main();
        List<TickLine.Item> l = new ArrayList<>();
        for (Place x : ids.places()) {
            if (!x.equals(p) && x.value().equals(p.value()) && l.size() < MOST) {
                l.add(new TickLine.Item(x.key(), where(x), "Bỏ chọn nếu chỉ trùng số, không phải cùng một bản ghi", keys.contains(x.key())));
            }
        }
        also.show(l);
        more.setVisible(!l.isEmpty());
    }

    private void along(String key, boolean yes) {
        if (yes) {
            keys.add(key);
        } else {
            keys.remove(key);
        }
        places();
        told();
    }

    String id() {
        return fresh.getText().trim();
    }

    List<RoleResult> chosen() {
        return rows().stream().filter(r -> who.ticked().contains(name(r))).toList();
    }

    private boolean known() {
        return pool.ids().contains(id());
    }

    private boolean warns() {
        return ready && (!go.isEnabled() || ActionEngine.isActionMethod(g.method()));
    }

    // ------------------------------------------------------------------ what it would do
    private void told() {
        if (!ready) {
            return;
        }
        Place p = main();
        String id = id();
        int n = chosen().size();
        boolean same = id.equals(p.value());
        go.setEnabled(!id.isEmpty() && !same && n > 0);
        go.setText(n == 0 ? "Gửi" : "Gửi " + HistoryPane.number(n) + " request");
        List<Place> at = ids.places().stream().filter(x -> x.equals(p) || x.value().equals(p.value()) && keys.contains(x.key())).toList();
        byte[] sent = ids.put(at, id.isEmpty() ? p.value() : id);
        out.setText(g.method() + " " + Text.cut(target(sent), 400) + (at.stream().noneMatch(x -> x.in() == In.BODY) ? ""
                : "\nBody đổi ở " + String.join(", ", at.stream().filter(x -> x.in() == In.BODY).map(Place::name).distinct().limit(6).toList())));
        add.setVisible(!known() && !id.isEmpty() && !same && !p.family().isEmpty());
        boolean once = ("DELETE".equals(g.method()) || engine.actionEngine().ends(g.path())) && n > 1;
        List<String> s = new ArrayList<>();
        if (id.isEmpty()) {
            s.add(pool.ids().isEmpty() ? "Gõ ID mới vào ô ở trên." : "Chọn hoặc gõ ID mới.");
        } else if (same) {
            s.add("Request đang dùng đúng ID này rồi.");
        } else if (n == 0) {
            s.add("Chưa chọn ai để gửi.");
        } else {
            if (!known() && engine.actionEngine().isConsumed(p.family().isEmpty() ? p.noun() : p.family(), id)) {
                s.add("ID " + Text.cut(id, 40) + " đã bị xóa hoặc đã dùng rồi, site có thể trả 404.");
            }
            if (once) {
                s.add("Một ID chỉ xóa hoặc hủy được một lần, người gửi sau sẽ nhận 404.");
            } else if (ActionEngine.isActionMethod(g.method())) {
                s.add("API này có thể sửa hoặc xóa dữ liệu thật trên site.");
            }
            s.add(keep.selectedIndex() == 0 ? "Request đã bắt vẫn giữ ID " + Text.cut(p.value(), 40) + "." : "Từ giờ API này dùng ID mới, bản 200 đã bắt vẫn được giữ.");
        }
        about.setText(String.join(" ", s));
        eachLine.setVisible(once && go.isEnabled());
        String now = about.getText().length() / 90 + " " + eachLine.isVisible() + more.isVisible() + out.getText().length() / 80;
        if (!now.equals(shape)) {
            shape = now;
            changed.run();
        }
    }

    private static String target(byte[] request) {
        String s = new String(request, 0, Math.min(request.length, 16_384), StandardCharsets.UTF_8);
        int a = s.indexOf(' ') + 1, b = s.indexOf(" HTTP/", a);
        return s.substring(a, b < 0 ? s.length() : b);
    }

    private void each() {
        close.run();
        SendMenus.eachItsOwn(ui, List.of(g));
    }

    void done() {
        if (!go.isEnabled()) {
            return;
        }
        List<RoleResult> l = new SiteSend.Plan(java.util.Map.of(g, chosen()), "").still(engine).rows().getOrDefault(g, List.of());
        Place p = main();
        String id = id();
        boolean always = keep.selectedIndex() == 1;
        if (add.isVisible() && add.isSelected()) {
            engine.actionEngine().addLiveId(p.family(), id, "nhập tay", g.method() + " " + g.path(), 0);
        }
        close.run();
        if (!l.isEmpty() && engine.sendWithId(g, p, Set.copyOf(keys), id, always, l)) {
            ui.flash("Đã xếp hàng gửi " + HistoryPane.number(l.size()) + " request với ID " + Text.cut(id, 40));
        } else {
            ui.flash("API này không còn trong cây, chưa gửi gì");
        }
        if (after != null) {
            after.run();
        }
    }

    // ------------------------------------------------------------------ the window
    static void open(MainPanel ui, ApiGroup g, Collection<RoleResult> targets, Runnable after) {
        if (choices(ui.engine.actionEngine().ids(g.path(), Blob.bytesOf(g.origRequest()))).isEmpty()) {
            ui.flash("Request này không có ID nào để đổi");
            return;
        }
        SwapIdForm f = new SwapIdForm(ui, g, targets, after);
        DialogFrame d = new DialogFrame(ui, "Đổi ID rồi gửi", Text.apiLabel(g.gid()) + ", " + g.method() + " " + Text.shortPath(g.path(), 80), 900);
        d.fill(f.panel, 0);
        JButton cancel = d.closeButton("Hủy");
        d.right(cancel, f.go).enter(cancel);
        f.close = d::close;
        f.changed = d::fit;
        d.dialog.getRootPane().registerKeyboardAction(Ui.safe(e -> f.done()), KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.begin(f.fresh).show();
    }
}
