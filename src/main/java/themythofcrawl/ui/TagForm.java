package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;

import themythofcrawl.app.Engine;
import themythofcrawl.app.PlaceMoves;
import themythofcrawl.app.TagDesk;
import themythofcrawl.core.Config.RefreshPolicy;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.ApiTagCatalog.TagDef;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.GroupTable.Column;
import themythofcrawl.ui.GroupTable.Line;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.PickGrid;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.FontManager;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Nhãn của API": the tags at the left, at the right the one that is picked with the APIs that have it. Every change counts at once and can
 * be taken back. {@link #open} puts it into a dialog. EDT.
 */
final class TagForm {
    /** Two lines of the list that are no tag: every API with one, and those the page may call again by itself. */
    static final String ALL = "", MAYBE = "?";
    private static final int STEPS = 50, LONGEST = 40;

    /** One line of the list. {@code known}: false = an API has it, but nobody here made it. */
    record Kind(String id, String name, String colour, int apis, boolean known) {
        boolean tag() {
            return !id.equals(ALL) && !id.equals(MAYBE);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private record Step(Runnable back, String at) {
    }

    /** As high for every tag: the window must not jump while one goes down the list. */
    final JPanel panel = new JPanel(new BorderLayout(Theme.SPACE_4, 0)) {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(super.getPreferredSize().width, Theme.current().scaled(540));
        }
    };
    final DefaultListModel<Kind> model = new DefaultListModel<>();
    final JList<Kind> list = new JList<>(model);
    final JTextField name = new JTextField(16), about = new JTextField(30);
    final PickGrid<String> colours = new PickGrid<>("Màu", 30, 30, false, IconForm::colourName, IconForm::drawColour);
    final JComboBox<RefreshPolicy> policy = new JComboBox<>(RefreshPolicy.values());
    final ModernToggleSwitch notice = new ModernToggleSwitch(true);
    final GroupTable table = new GroupTable("API có nhãn", this::picked);
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), this::undo);
    final JButton add = Ui.secondaryBtn("Thêm nhãn...", t -> Icons.plus(t.fg), this::add);
    final JButton off = Ui.secondaryBtn("Gỡ nhãn này", t -> Icons.minus(t.fg), this::takeOff);
    final JButton again = Ui.secondaryBtn("Gắn nhãn Tải lại", t -> Icons.refresh(t.fg), this::isAgain);
    final JButton not = Ui.secondaryBtn("Không phải tải lại", t -> Icons.error(t.fg), this::notAgain);
    final JButton first = Ui.secondaryBtn("Chỉ giữ bản gốc", t -> Icons.hide(t.fg), this::onlyFirst);
    final JButton captures = Ui.secondaryBtn("Các lần bắt...", t -> Icons.dup(t.fg), this::captures);
    private final JLabel nameSays = Ui.muted(" "), count = Ui.bold(" ");
    private final WrappedText says = WrappedText.muted("", 600);
    private final JPanel fields = stack(), again1 = stack(), top = stack();
    private final MainPanel ui;
    private final Engine engine;
    private final Consumer<String> say;
    /** Opens the captures of one API; they are a window of their own. */
    private final Consumer<ApiGroup> open;
    private final Deque<Step> steps = new ArrayDeque<>();
    private Map<String, TagDesk.Row> rows = new LinkedHashMap<>();
    private boolean filling;
    /** The tag the fields are about, null = none yet; the list may be on the next line already. */
    private String edited;

    TagForm(MainPanel ui, Consumer<String> say, Consumer<ApiGroup> open) {
        this.ui = ui;
        this.engine = ui.engine;
        this.say = say;
        this.open = open;
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Draw());
        list.getAccessibleContext().setAccessibleName("Các nhãn");
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling && list.getSelectedValue() != null) {
                other(list.getSelectedValue().id());
            }
        });
        JScrollPane s = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(Theme.current().scaled(230), 10));
        panel.setOpaque(false);
        panel.add(s, BorderLayout.WEST);
        panel.add(right(), BorderLayout.CENTER);

        typed(name, "Tên nhãn", this::named);
        typed(about, "Dùng khi nào", this::explained);
        colours.items(NodeTypeCatalog.COLOR_KEYS);
        colours.onPick(this::coloured);
        policy.setRenderer(new javax.swing.DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                return super.getListCellRendererComponent(l, v instanceof RefreshPolicy p ? p.label : v, i, sel, focus);
            }
        });
        policy.getAccessibleContext().setAccessibleName("Khi gặp lại API có nhãn Tải lại ở nhánh khác");
        policy.addActionListener(Ui.safe(e -> policy()));
        notice.getAccessibleContext().setAccessibleName("Tự nhận ra API tải lại");
        notice.onChange(v -> noticed(v));

        Ui.key(list, "DELETE", this::remove);
        Ui.key(list, "F2", () -> (current() != null && current().tag() ? name : table.table).requestFocusInWindow());
        Ui.key(table.table, "DELETE", () -> {
            if (off.isVisible() && off.isEnabled()) {
                takeOff();
            }
        });
        Ui.key(table.table, "ENTER", this::api);
        Ui.onDoubleClick(table.table, this::api);
        Ui.onPopup(table.table, e -> apiMenu().menu().show(table.table, e.getX(), e.getY()));
        for (JComponent c : List.of(table.table, panel)) {
            c.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ctrl Z"), "undo");
        }
        panel.getActionMap().put("undo", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                Ui.runSafe(panel, TagForm.this::undo);
            }
        });
        fill(ALL);
    }

    private static JPanel stack() {
        SidePane.Stack p = new SidePane.Stack(Theme.SPACE_2);
        p.setOpaque(false);
        return p;
    }

    private static JComponent field(String words, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_1));
        p.setOpaque(false);
        p.add(Ui.bold(words), BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    private JComponent right() {
        JPanel words = stack(), one = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
        words.add(field("Tên", Ui.high(name)));
        words.add(nameSays);
        words.add(field("Dùng khi nào", Ui.high(about)));
        JPanel up = new JPanel(new BorderLayout());
        up.setOpaque(false);
        up.add(words, BorderLayout.NORTH);
        one.setOpaque(false);
        one.add(up, BorderLayout.CENTER);
        one.add(field("Màu", colours), BorderLayout.EAST);
        fields.add(one);

        again1.add(field("Khi gặp lại API có nhãn này ở nhánh khác", Ui.high(policy)));
        JPanel line = Ui.flow(FlowLayout.LEFT, notice, Ui.muted("Tự nhận ra API được gọi ngay sau một thao tác và gợi ý nhãn này"));
        line.setOpaque(false);
        line.setBorder(BorderFactory.createEmptyBorder(0, -9, 0, 0));
        again1.add(line);

        top.add(says);
        top.add(fields);
        top.add(again1);
        top.add(count);
        JScrollPane s = MainPanel.scroll(table.table);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(120)));
        JPanel low = Ui.flow(FlowLayout.LEFT, off, again, not, first, captures);
        low.setOpaque(false);
        low.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        p.setOpaque(false);
        p.add(top, BorderLayout.NORTH);
        p.add(s, BorderLayout.CENTER);
        p.add(low, BorderLayout.SOUTH);
        return p;
    }

    private static void typed(JTextField f, String says, Runnable whole) {
        f.getAccessibleContext().setAccessibleName(says);
        f.addActionListener(Ui.safe(e -> whole.run()));
        f.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                Ui.runSafe(f, whole);
            }
        });
    }

    // ------------------------------------------------------------------ what is shown
    /** Everything as it is now, {@code id} picked. */
    void fill(String id) {
        rows = engine.tagDesk().rows().stream().collect(Collectors.toMap(TagDesk.Row::key, r -> r, (a, b) -> a, LinkedHashMap::new));
        Map<String, Integer> n = new HashMap<>();
        rows.values().forEach(r -> r.tags().forEach(t -> n.merge(t, 1, Integer::sum)));
        List<Kind> now = new ArrayList<>();
        now.add(new Kind(ALL, "Tất cả API có nhãn", "", (int) rows.values().stream().filter(r -> !r.tags().isEmpty()).count(), true));
        now.add(new Kind(MAYBE, "Có thể là tải lại", "", (int) rows.values().stream().filter(TagDesk.Row::maybe).count(), true));
        for (TagDef t : engine.tagCatalog().all()) {
            Integer k = n.remove(t.id());
            now.add(new Kind(t.id(), t.label(), t.colorKey(), k == null ? 0 : k, true));
        }
        n.keySet().stream().sorted().forEach(t -> now.add(new Kind(t, t, "warn", n.get(t), false)));
        filling = true;
        try {
            model.clear();
            now.forEach(model::addElement);
            int at = 0;
            for (int i = 0; i < now.size(); i++) {
                at = now.get(i).id().equals(id) ? i : at;
            }
            list.setSelectedIndex(at);
            list.ensureIndexIsVisible(at);
        } finally {
            filling = false;
        }
        undo.setEnabled(!steps.isEmpty());
        shown();
    }

    /** Something may have changed while the window was in the background. */
    void look() {
        finish();
        fill(current() == null ? ALL : current().id());
    }

    int steps() {
        return steps.size();
    }

    /** Another line was picked: what is typed still belongs to the one before. */
    private void other(String to) {
        int n = steps.size();
        finish();
        if (steps.size() > n) {
            fill(to);
        } else {
            shown();
        }
    }

    Kind current() {
        return list.getSelectedValue();
    }

    private void shown() {
        Kind k = current();
        if (k == null) {
            return;
        }
        filling = true;
        try {
            boolean turns = !k.id().equals(edited);
            edited = k.id();
            TagDef t = tag(k);
            boolean refresh = k.id().equals(ApiTagCatalog.TAG_REFRESH);
            fields.setVisible(k.tag());
            again1.setVisible(refresh || k.id().equals(MAYBE));
            again1.getComponent(0).setVisible(refresh);
            says.setVisible(!k.tag());
            says.setText(k.id().equals(MAYBE) ? "Các API này được gọi ngay sau một thao tác, có thể trang tự tải lại dữ liệu. Gắn nhãn Tải lại thì lần sau JCrawl biết cách xử lý."
                    : "Nhãn để tìm và lọc nhanh. Bấm một nhãn bên trái để đổi tên, đổi màu hoặc xem API của nhãn đó.");
            if (t != null) {
                name.setText(t.label());
                about.setText(t.description());
                colours.show(colour(t.colorKey()));
                nameSays.setText(t.label().equalsIgnoreCase(t.id()) ? "Đổi tên không làm mất nhãn đang gắn." : "Trong file Excel nhãn này ghi là " + t.id() + ".");
                nameSays.setForeground(Theme.current().muted);
            }
            policy.setSelectedItem(engine.config().refreshPolicy);
            notice.setOn(engine.config().autoDetectRefresh, false);
            table(k, turns);
        } finally {
            filling = false;
        }
        picked();
        panel.revalidate();
        panel.repaint();
    }

    private void table(Kind k, boolean turns) {
        boolean after = k.id().equals(MAYBE) || k.id().equals(ApiTagCatalog.TAG_REFRESH);
        List<TagDesk.Row> in = rows.values().stream().filter(r -> has(r, k.id())).toList();
        if (turns) {
            List<Column> c = new ArrayList<>(List.of(new Column("API", 62, 54, 90), new Column("Method", 74, 60, 86), new Column("Đường dẫn", 220, 120, 0), new Column("Nhánh", 140, 80, 0),
                    new Column(after ? "Ngay sau" : "Nhãn", 130, 80, 0), new Column("Lần bắt", 74, 70, 84)));
            if (after) {
                c.add(new Column("Tự tải lại", 82, 78, 100));
            }
            table.columns(c);
        }
        List<Line> l = new ArrayList<>();
        for (TagDesk.Row r : in) {
            ApiGroup g = r.first();
            String more = after ? String.join(", ", r.after()) : r.tags().stream().map(this::name).collect(Collectors.joining(", "));
            List<Cell> c = new ArrayList<>(List.of(g == null ? Cell.in("Đã xóa", t -> t.neutral).by(Integer.MAX_VALUE) : Cell.of(String.valueOf(g.gid())).by(g.gid()), Cell.method(r.method()),
                    Cell.path(r.path()), Cell.of(Hierarchy.normalize(r.branch())), Cell.of(more), Cell.of(String.valueOf(r.captures().size())).by(r.captures().size())));
            if (after) {
                c.add(Cell.of(r.again() == 0 ? "" : r.again() + " lần").by(r.again()));
            }
            l.add(new Line(r.key(), "", c, null));
        }
        table.show(l);
        count.setText(l.isEmpty() ? k.id().equals(MAYBE) ? "Không có gợi ý nào" : k.tag() ? "Chưa có API nào có nhãn này" : "Chưa có API nào có nhãn" : l.size() + " API" + (k.tag() ? " có nhãn này" : ""));
    }

    private static boolean has(TagDesk.Row r, String id) {
        return id.equals(ALL) ? !r.tags().isEmpty() : id.equals(MAYBE) ? r.maybe() : r.tags().contains(id);
    }

    /** As the colours to pick from call it. */
    private static String colour(String key) {
        return switch (key) {
            case "danger", "red" -> "bad";
            case "neutral", "slate" -> "muted";
            case "warning" -> "warn";
            case "success", "green" -> "ok";
            case "orange" -> "accent";
            case "dup" -> "purple";
            default -> NodeTypeCatalog.COLOR_KEYS.contains(key) ? key : "info";
        };
    }

    private String name(String id) {
        TagDef t = engine.tagCatalog().byId(id);
        return t == null ? id : t.label();
    }

    private TagDef tag(Kind k) {
        if (!k.tag()) {
            return null;
        }
        TagDef t = engine.tagCatalog().byId(k.id());
        return t == null ? new TagDef(k.id(), k.id(), "warn", "", false) : t;
    }

    List<TagDesk.Row> pickedRows() {
        return table.pickedIds().stream().map(rows::get).filter(r -> r != null).toList();
    }

    /** What the buttons under the table can do with the rows that are picked. */
    private void picked() {
        if (captures == null || current() == null) {
            return;
        }
        Kind k = current();
        List<TagDesk.Row> l = pickedRows();
        boolean maybe = k.id().equals(MAYBE), refresh = k.id().equals(ApiTagCatalog.TAG_REFRESH);
        off.setVisible(!maybe);
        off.setText(k.tag() ? "Gỡ nhãn này" : "Gỡ mọi nhãn");
        boolean can = l.stream().anyMatch(r -> r.tags().stream().filter(t -> !k.tag() || t.equals(k.id())).anyMatch(t -> r.captures().stream().noneMatch(g -> TagDesk.needed(g, t))));
        off.setEnabled(can);
        off.setToolTipText(l.isEmpty() ? "Bôi API ở bảng trên trước" : can ? null : "JCrawl tự gắn nhãn này khi API còn lỗi, câu hỏi hoặc ghi chú");
        again.setVisible(!refresh);
        again.setEnabled(l.stream().anyMatch(r -> !r.tags().contains(ApiTagCatalog.TAG_REFRESH)));
        not.setVisible(maybe);
        not.setEnabled(!l.isEmpty());
        first.setEnabled(l.stream().anyMatch(r -> r.captures().stream().filter(g -> !g.hidden()).count() > 1));
        first.setToolTipText(first.isEnabled() ? "Ẩn các lần bắt khác của API đang bôi, bản gốc vẫn hiện" : l.isEmpty() ? "Bôi API ở bảng trên trước" : "API đang bôi chỉ có một lần đang hiện");
        captures.setEnabled(l.size() == 1 && l.get(0).first() != null);
    }

    // ------------------------------------------------------------------ changes
    private void step(Runnable back) {
        steps.push(new Step(back, current() == null ? ALL : current().id()));
        while (steps.size() > STEPS) {
            steps.removeLast();
        }
        say.accept("");
    }

    private void done(String at, String words) {
        fill(at);
        ui.syncHeader();
        ui.tick(true);
        say.accept(words.isEmpty() ? "" : words + ". Bấm Hoàn tác để lấy lại.");
    }

    void undo() {
        if (!steps.isEmpty()) {
            Step s = steps.pop();
            s.back.run();
            edited = null;                                     // what is typed was about what is gone
            fill(s.at);
            ui.syncHeader();
            ui.tick(true);
            say.accept("");
        }
    }

    /** One tag looks different now. */
    private void put(TagDef t) {
        List<TagDef> was = engine.tagCatalog().all();
        String at = current() == null ? t.id() : current().id();
        step(() -> set(was));
        engine.tagCatalog().upsert(t);
        engine.saveTagCatalog();
        done(at, "");
    }

    private void set(List<TagDef> all) {
        engine.tagCatalog().set(all);
        engine.saveTagCatalog();
    }

    private TagDef edited() {
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).id().equals(edited)) {
                return tag(model.get(i));
            }
        }
        return null;
    }

    private void named() {
        TagDef t = edited();
        String s = name.getText().trim();
        if (t == null || filling || s.equals(t.label())) {
            return;
        }
        String wrong = s.isEmpty() ? "Nhãn cần có tên, tên cũ vẫn giữ nguyên." : s.length() > LONGEST ? "Tên dài nhất " + LONGEST + " chữ, tên cũ vẫn giữ nguyên."
                : engine.tagCatalog().all().stream().anyMatch(x -> !x.id().equals(t.id()) && x.label().equalsIgnoreCase(s)) ? "Đã có nhãn khác tên này, tên cũ vẫn giữ nguyên." : "";
        if (!wrong.isEmpty()) {
            nameSays.setText(wrong);
            nameSays.setForeground(Theme.current().danger.text());
            return;
        }
        put(new TagDef(t.id(), s, t.colorKey(), t.description(), t.builtIn()));
    }

    private void explained() {
        TagDef t = edited();
        String s = about.getText().trim();
        if (t != null && !filling && !s.equals(t.description())) {
            put(new TagDef(t.id(), t.label(), t.colorKey(), s, t.builtIn()));
        }
    }

    private void coloured(String key) {
        named();
        explained();
        TagDef t = edited();
        if (t != null && !filling && !key.equals(colour(t.colorKey()))) {
            put(new TagDef(t.id(), t.label(), key, t.description(), t.builtIn()));
        }
    }

    /** What was typed and not left yet. */
    boolean finish() {
        named();
        explained();
        return true;
    }

    private void policy() {
        RefreshPolicy was = engine.config().refreshPolicy, now = (RefreshPolicy) policy.getSelectedItem();
        if (!filling && now != null && now != was) {
            step(() -> ui.update(c -> c.refreshPolicy = was));
            ui.update(c -> c.refreshPolicy = now);
            undo.setEnabled(true);
        }
    }

    private void noticed(boolean on) {
        if (!filling && on != engine.config().autoDetectRefresh) {
            step(() -> ui.update(c -> c.autoDetectRefresh = !on));
            ui.update(c -> c.autoDetectRefresh = on);
            undo.setEnabled(true);
        }
    }

    // ------------------------------------------------------------------ tags
    void add() {
        finish();
        String s = ui.ask("Tên nhãn mới, ví dụ Thanh toán, Cần hỏi lại", "");
        if (!Text.blank(s)) {
            add(s);
        }
    }

    /** A new tag with this name, or the one that is called so. */
    void add(String s) {
        List<TagDef> was = engine.tagCatalog().all();
        String id = create(engine, s);
        if (!was.equals(engine.tagCatalog().all())) {
            step(() -> set(was));
            done(id, "");
        } else {
            fill(id);
            say.accept("Nhãn " + name(id) + " đã có sẵn.");
        }
        list.requestFocusInWindow();
    }

    /** The id of the tag called {@code s}; makes it when there is none. */
    static String create(Engine engine, String s) {
        String all = s.trim(), words = all.length() > LONGEST ? all.substring(0, LONGEST).trim() : all, id = engine.tagCatalog().idFor(words);
        if (engine.tagCatalog().byId(id) == null) {
            engine.tagCatalog().upsert(new TagDef(id, words, "info", "", false));
            engine.saveTagCatalog();
        }
        return id;
    }

    /** Null = it can be deleted. */
    String whyNot(Kind k) {
        return k == null || !k.tag() ? "chọn một nhãn trước" : k.id().equals(ApiTagCatalog.TAG_REFRESH) || ApiTagCatalog.automatic(k.id()) ? "JCrawl cần nhãn này" : null;
    }

    void remove() {
        Kind k = current();
        String why = whyNot(k);
        if (why != null) {
            if (k != null && k.tag()) {
                say.accept("Không xóa được nhãn " + k.name() + ", JCrawl tự dùng nhãn này.");
            }
            return;
        }
        edited = null;                                         // what is typed goes with it
        int i = list.getSelectedIndex();
        String next = model.get(i + 1 < model.size() ? i + 1 : i - 1).id();
        TagDesk.Dropped d = engine.tagDesk().drop(k.id());
        step(() -> engine.tagDesk().back(d));
        done(next, "Đã xóa nhãn " + k.name() + (d.from() == null ? "" : ", gỡ khỏi " + d.from().apis + " API"));
    }

    /** The built in ones as they were at first; those somebody made stay. */
    void asAtFirst() {
        List<TagDef> was = engine.tagCatalog().all(), now = new ArrayList<>(ApiTagCatalog.defaults());
        Set<String> built = now.stream().map(TagDef::id).collect(Collectors.toSet());
        was.stream().filter(t -> !built.contains(t.id())).forEach(now::add);
        if (now.equals(was)) {
            say.accept("Các nhãn có sẵn vẫn như ban đầu, không đổi gì.");
            return;
        }
        edited = null;
        step(() -> set(was));
        set(now);
        done(current().id(), "Các nhãn có sẵn đã về tên và màu ban đầu");
    }

    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        Kind k = current();
        String why = whyNot(k);
        m.cluster(Theme.Cluster.MINOR);
        m.item("Đưa nhãn có sẵn về ban đầu", Icons::undo, this::asAtFirst);
        m.cluster(Theme.Cluster.DANGER);
        m.item("Xóa nhãn này", Icons::trash, why == null ? "Delete" : why, why == null, this::remove);
        return m;
    }

    // ------------------------------------------------------------------ APIs
    private Collection<String> keys() {
        return pickedRows().stream().map(TagDesk.Row::key).toList();
    }

    void takeOff() {
        Kind k = current();
        List<TagDesk.Row> l = pickedRows();
        List<TagDesk.Done> d = new ArrayList<>();
        for (String t : k.tag() ? List.of(k.id()) : l.stream().flatMap(r -> r.tags().stream()).distinct().toList()) {
            TagDesk.Done x = engine.tagDesk().put(l.stream().filter(r -> r.tags().contains(t)).map(TagDesk.Row::key).toList(), t, false);
            if (x != null) {
                d.add(x);
            }
        }
        if (!d.isEmpty()) {
            step(() -> back(d));
            done(k.id(), k.tag() ? "Đã gỡ nhãn " + k.name() + " của " + d.get(0).apis + " API" : "Đã gỡ nhãn của " + l.size() + " API");
        }
    }

    private void back(List<TagDesk.Done> d) {
        for (int i = d.size() - 1; i >= 0; i--) {
            engine.tagDesk().undo(d.get(i));
        }
    }

    void isAgain() {
        TagDesk.Done d = engine.tagDesk().put(keys(), ApiTagCatalog.TAG_REFRESH, true);
        if (d != null) {
            step(() -> engine.tagDesk().undo(d));
            done(current().id(), "Đã gắn nhãn " + name(ApiTagCatalog.TAG_REFRESH) + " cho " + d.apis + " API");
        }
    }

    void notAgain() {
        TagDesk.Done d = engine.tagDesk().notAgain(keys());
        if (d != null) {
            step(() -> engine.tagDesk().undo(d));
            done(current().id(), "Không gợi ý " + d.apis + " API này nữa");
        }
    }

    void onlyFirst() {
        PlaceMoves.Done d = engine.moves().onlyFirst(keys(), "chỉ giữ bản gốc");
        if (d != null) {
            step(() -> engine.moves().undo(d));
            done(current().id(), "Chỉ giữ bản gốc, đã ẩn " + d.moved + " lần khác");
        }
    }

    private ApiGroup one() {
        List<TagDesk.Row> l = pickedRows();
        return l.isEmpty() ? null : l.get(0).first();
    }

    private void captures() {
        if (one() != null) {
            open.accept(one());
        }
    }

    private void api() {
        ApiGroup g = one();
        if (g != null && !g.hidden()) {
            ui.jumpToGroup(g);
        } else if (!pickedRows().isEmpty()) {
            say.accept(g == null ? "API này đã xóa, chỉ còn chỗ và nhãn của nó. Bắt lại được thì nhãn vẫn còn." : "API này đang ẩn. Bấm Các lần bắt rồi Hiện lại trước.");
        }
    }

    private ClusterMenu apiMenu() {
        ClusterMenu m = ClusterMenu.popup();
        List<TagDesk.Row> l = pickedRows();
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở API", Icons::api, "nhấp đúp", one() != null && !one().hidden(), this::api);
        m.item("Các lần bắt...", Icons::dup, null, captures.isEnabled(), this::captures);
        m.cluster(Theme.Cluster.ARRANGE);
        if (again.isVisible()) {
            m.item(again.getText(), Icons::refresh, null, again.isEnabled(), this::isAgain);
        }
        if (not.isVisible()) {
            m.item(not.getText(), Icons::error, null, not.isEnabled(), this::notAgain);
        }
        m.item(first.getText(), Icons::hide, null, first.isEnabled(), this::onlyFirst);
        if (off.isVisible() && !l.isEmpty()) {
            m.item(off.getText(), Icons::minus, "Delete", off.isEnabled(), this::takeOff);
        }
        return m;
    }

    // ------------------------------------------------------------------ one line of the list
    private static final class Draw extends Drawn implements ListCellRenderer<Kind> {
        private static final long serialVersionUID = 1L;
        private transient Kind kind;
        private boolean on, last;

        Draw() {
            super(javax.accessibility.AccessibleRole.LABEL);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Kind> l, Kind k, int i, boolean sel, boolean focus) {
            kind = k;
            on = sel;
            last = i == 1;                                   // the tags begin under it
            setToolTipText(k.known() ? k.name() : "Có API mang nhãn này nhưng máy này chưa có. Đổi tên hoặc màu là thêm vào.");
            getAccessibleContext().setAccessibleName(k.name() + ", " + k.apis() + " API");
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(10, Theme.current().scaled(Theme.ROW_TABLE));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Theme t = Theme.current();
            Graphics2D g = (Graphics2D) g0.create();
            try {
                FontManager.applyTextHints(g);
                g.setColor(on ? t.rowPick : t.surface);
                g.fillRect(0, 0, getWidth(), getHeight());
                if (last) {
                    g.setColor(t.border);
                    g.fillRect(0, getHeight() - 1, getWidth(), 1);
                }
                if (on) {
                    g.setColor(t.rowPickEdge);
                    g.fillRect(0, 0, t.scaled(3), getHeight());
                }
                String end = kind.apis() == 0 ? "" : HistoryPane.number(kind.apis());
                g.setFont(t.smallFont);
                FontMetrics fm = g.getFontMetrics();
                int right = getWidth() - t.scaled(10) - fm.stringWidth(end);
                g.setColor(t.muted);
                g.drawString(end, right, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                java.awt.Color c = kind.tag() ? Icons.tokenForKey(t, kind.colour()).text() : t.muted;
                Icon i = kind.id().equals(MAYBE) ? Icons.refresh(t.warning.text(), 14) : kind.tag() ? Icons.tag(c, 14) : Icons.filter(c, 14);
                i.paintIcon(this, g, t.scaled(12), (getHeight() - i.getIconHeight()) / 2);
                BranchForm.words(g, kind.name(), t.scaled(12) + t.scaled(22), new Rectangle(0, 0, right - t.scaled(4), getHeight()), on ? t.boldFont : t.baseFont, t);
            } finally {
                g.dispose();
            }
        }
    }

    // ------------------------------------------------------------------ the dialog
    static TagForm open(MainPanel ui) {
        DialogFrame d = new DialogFrame(ui, "Nhãn của API", "Đổi là lưu ngay, bấm Hoàn tác để lấy lại.", 940);
        TagForm f = new TagForm(ui, s -> d.say(s, null), g -> CopiesForm.open(ui, d, g));
        d.fill(f.panel, Theme.SPACE_2);
        JButton act = Ui.secondaryBtn("Thao tác", t -> Icons.menu(t.fg, 14));
        act.addActionListener(Ui.safe(e -> f.menu().below(act)));
        d.left(f.add, act, f.undo);
        d.right(d.closeButton("Đóng"));
        d.begin(f.list);
        d.beforeClose(f::finish);
        d.dialog.addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent e) {
                Ui.runSafe("nhãn", f::look);
            }
        });
        d.show();
        return f;
    }
}
