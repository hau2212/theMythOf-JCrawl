package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.filechooser.FileNameExtensionFilter;

import themythofcrawl.app.Engine;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.model.NodeTypeCatalog.NodeType;
import themythofcrawl.ui.kit.Drawn;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.theme.FontManager;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Loại nhánh và icon": the kinds a branch can have, and how each looks in the tree. Every change counts at once and can be taken back.
 * {@link #open} puts it into a dialog. EDT.
 */
final class KindsForm {
    private static final int STEPS = 50;

    /** The kinds before a change, and which one was looked at. */
    private record Before(List<NodeType> all, String at) {
    }

    final JPanel panel = new JPanel(new BorderLayout(Theme.SPACE_4, 0));
    final DefaultListModel<NodeType> model = new DefaultListModel<>();
    final ThemedList<NodeType> list = new ThemedList<>(model);
    final JTextField name = new JTextField(20);
    final IconForm look;
    final JButton undo = Ui.secondaryBtn("Hoàn tác", t -> Icons.undo(t.fg), this::undo);
    final JButton add = Ui.secondaryBtn("Thêm loại", t -> Icons.plus(t.fg), this::add);
    private final JLabel nameSays = Ui.muted(" ");
    private final Engine engine;
    private final Runnable changed;
    private final Consumer<String> say;
    private final BiConsumer<Callable<String>, Consumer<String>> slow;
    private final Deque<Before> steps = new ArrayDeque<>();
    /** How many branches are of each kind. */
    private final Map<String, Integer> used = new HashMap<>();
    private boolean filling;
    /** The kind the fields are about; the list may be on the next one already. */
    private String edited = "";

    /** @param slow runs reading a file off the EDT and says what went wrong; {@code changed} after every change */
    KindsForm(Engine engine, Runnable changed, Consumer<String> say, BiConsumer<Callable<String>, Consumer<String>> slow) {
        this.engine = engine;
        this.changed = changed;
        this.say = say;
        this.slow = slow;
        look = new IconForm(this::looked, slow);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Line());
        list.getAccessibleContext().setAccessibleName("Các loại nhánh");
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling && current() != null) {
                other(current().id());
            }
        });
        JScrollPane s = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(BorderFactory.createLineBorder(Theme.current().border));
        s.setPreferredSize(new Dimension(Theme.current().scaled(290), 10));

        name.getAccessibleContext().setAccessibleName("Tên loại");
        name.addActionListener(Ui.safe(e -> named()));
        name.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                Ui.runSafe(name, KindsForm.this::named);
            }
        });
        SidePane.Stack head = new SidePane.Stack(Theme.SPACE_1);
        head.setOpaque(false);
        head.add(Ui.bold("Tên"));
        head.add(Ui.high(name));
        head.add(nameSays);
        JPanel right = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        right.setOpaque(false);
        right.add(head, BorderLayout.NORTH);
        right.add(look, BorderLayout.CENTER);
        panel.setOpaque(false);
        panel.add(s, BorderLayout.WEST);
        panel.add(right, BorderLayout.CENTER);

        Ui.key(list, "DELETE", this::remove);
        Ui.key(list, "F2", name::requestFocusInWindow);
        Ui.key(list, "alt UP", () -> move(-1));
        Ui.key(list, "alt DOWN", () -> move(1));
        panel.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ctrl Z"), "undo");
        panel.getActionMap().put("undo", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                Ui.runSafe(panel, KindsForm.this::undo);
            }
        });
        count();
        fill(NodeTypeCatalog.DEFAULT_ID);
    }

    private void count() {
        used.clear();
        engine.knownPaths().forEach(p -> used.merge(engine.nodeTypeOf(p).id(), 1, Integer::sum));
    }

    // ------------------------------------------------------------------ what is shown
    /** The list as it is now, {@code id} picked. */
    void fill(String id) {
        filling = true;
        try {
            model.clear();
            engine.nodeTypes().all().forEach(model::addElement);
            int at = 0;
            for (int i = 0; i < model.size(); i++) {
                at = model.get(i).id().equals(id) ? i : at;
            }
            list.setSelectedIndex(at);
            list.ensureIndexIsVisible(at);
        } finally {
            filling = false;
        }
        undo.setEnabled(!steps.isEmpty());
        shown();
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

    NodeType current() {
        return list.getSelectedValue();
    }

    private void shown() {
        NodeType k = current();
        if (k != null) {
            edited = k.id();
            name.setText(k.label());
            nameSays.setText(uses(k.id()));
            nameSays.setForeground(Theme.current().muted);
            look.show(k);
        }
    }

    private String uses(String id) {
        int n = used.getOrDefault(id, 0);
        return n == 0 ? "Chưa có nhánh nào thuộc loại này." : n + " nhánh thuộc loại này.";
    }

    // ------------------------------------------------------------------ changes
    private void keep() {
        NodeType k = current();
        steps.push(new Before(engine.nodeTypes().all(), k == null ? "" : k.id()));
        while (steps.size() > STEPS) {
            steps.removeLast();
        }
        say.accept("");
    }

    private void saved(String at) {
        Icons.clearCache();
        engine.saveNodeTypes();
        count();
        fill(at);
        changed.run();
    }

    private void named() {
        NodeType k = engine.nodeTypes().contains(edited) ? engine.nodeTypes().byId(edited) : null;
        String s = name.getText().trim();
        if (k == null || filling || s.equals(k.label())) {
            return;
        }
        if (s.isEmpty()) {
            nameSays.setText("Loại nhánh cần có tên, tên cũ vẫn giữ nguyên.");
            nameSays.setForeground(Theme.current().danger.text());
            return;
        }
        put(called(k, s));
    }

    private static NodeType called(NodeType k, String name) {
        return new NodeType(k.id(), name, k.iconKind(), k.colorKey(), k.monogram(), k.imagePath(), k.builtIn(), k.customHex(), k.monogramStyle(), k.boxed());
    }

    /** A click on an icon comes before the name field is left. */
    private void looked() {
        String s = name.getText().trim();
        put(s.isEmpty() ? look.value() : called(look.value(), s));
    }

    private void put(NodeType k) {
        keep();
        engine.nodeTypes().upsert(k);
        saved(k.id());
    }

    /** What was typed and not left yet: before another kind is made, and before the window goes. */
    boolean finish() {
        named();
        look.finish();
        return true;
    }

    private String free() {
        for (int n = 1;; n++) {
            if (!engine.nodeTypes().contains("loai_" + n)) {
                return "loai_" + n;
            }
        }
    }

    private String freeName(String s) {
        List<String> names = engine.nodeTypes().all().stream().map(NodeType::label).toList();
        String now = s;
        for (int n = 2; names.contains(now); n++) {
            now = s + " " + n;
        }
        return now;
    }

    void add() {
        finish();
        put(new NodeType(free(), freeName("Loại mới"), "star", "accent", "", "", false));
        name.requestFocusInWindow();
        name.selectAll();
    }

    void again() {
        finish();
        NodeType k = current();
        if (k != null) {
            put(new NodeType(free(), freeName(k.label()), k.iconKind(), k.colorKey(), k.monogram(), k.imagePath(), false, k.customHex(), k.monogramStyle(), k.boxed()));
        }
    }

    /** One kind has to stay: branches without another are of it. */
    boolean canRemove() {
        return current() != null && !NodeTypeCatalog.DEFAULT_ID.equals(current().id());
    }

    void remove() {
        NodeType k = current();
        if (k == null) {
            return;
        }
        if (!canRemove()) {
            say.accept("Loại " + k.label() + " luôn cần có, nhánh chưa chọn loại đều thuộc loại này.");
            return;
        }
        int n = used.getOrDefault(k.id(), 0), i = list.getSelectedIndex();
        keep();
        engine.nodeTypes().remove(k.id());
        saved(model.get(i + 1 < model.size() ? i + 1 : i - 1).id());
        say.accept("Đã xóa loại " + k.label() + (n > 0 ? ". " + n + " nhánh giờ lấy loại theo tên" : "") + ". Bấm Hoàn tác để lấy lại.");
    }

    void move(int by) {
        NodeType k = current();
        int to = list.getSelectedIndex() + by;
        if (k != null && to >= 0 && to < model.size()) {
            keep();
            engine.nodeTypes().move(k.id(), by);
            saved(k.id());
        }
    }

    void first() {
        keep();
        engine.nodeTypes().resetDefaults();
        saved(NodeTypeCatalog.DEFAULT_ID);
        say.accept("Còn " + model.size() + " loại ban đầu. Bấm Hoàn tác để lấy lại các loại vừa bỏ.");
    }

    void undo() {
        if (!steps.isEmpty()) {
            Before b = steps.pop();
            engine.nodeTypes().set(b.all());
            look.fresh();
            say.accept("");
            saved(b.at());
        }
    }

    // ------------------------------------------------------------------ files
    /** The kinds of a file: new ones are added, one that is here already looks as it does in the file. The others stay. */
    void take(File f) {
        slow.accept(() -> {
            String raw = Files.size(f.toPath()) > 20_000_000 ? "" : Files.readString(f.toPath(), StandardCharsets.UTF_8);
            NodeTypeCatalog.read(raw);                       // says what is wrong with it
            return raw;
        }, this::take);
    }

    private void take(String raw) {
        List<NodeType> had = engine.nodeTypes().all(), in = NodeTypeCatalog.read(raw);
        long more = in.stream().filter(k -> !engine.nodeTypes().contains(k.id())).count(), other = in.stream().filter(k -> engine.nodeTypes().contains(k.id()) && !had.contains(k)).count();
        if (more + other == 0) {
            say.accept("Các loại trong file này đã có đủ, không đổi gì.");
            return;
        }
        keep();
        in.forEach(engine.nodeTypes()::upsert);
        saved(in.get(0).id());
        say.accept("Đã nạp " + in.size() + " loại: thêm " + more + ", đổi " + other + ".");
    }

    private void choose(MainPanel ui) {
        JFileChooser fc = Ask.fileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Loại nhánh (*.json)", "json"));
        if (fc.showOpenDialog(panel) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
            take(fc.getSelectedFile());
        }
    }

    private void give(MainPanel ui) {
        File f = ui.save("loai-nhanh.json", "Loại nhánh (*.json)", "json");
        if (f != null) {
            byte[] b = engine.nodeTypes().toJson().getBytes(StandardCharsets.UTF_8);
            ui.put(f, () -> b, model.size() + " loại nhánh");
        }
    }

    ClusterMenu menu(MainPanel ui) {
        ClusterMenu m = ClusterMenu.popup();
        NodeType k = current();
        int i = list.getSelectedIndex();
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Thêm một loại giống loại này", (c, s) -> Icons.copy(c), this::again);
        m.item("Đưa lên", Icons::arrowUp, "Alt+Lên", i > 0, () -> move(-1));
        m.item("Đưa xuống", Icons::arrowDown, "Alt+Xuống", i >= 0 && i < model.size() - 1, () -> move(1));
        m.cluster(Theme.Cluster.MINOR);
        m.item("Nạp từ file...", Icons::download, () -> choose(ui));
        m.item("Xuất ra file...", Icons::export, () -> give(ui));
        m.cluster(Theme.Cluster.DANGER);
        m.item("Xóa loại này", Icons::trash, canRemove() ? "Delete" : "luôn cần có", k != null && canRemove(), this::remove);
        m.item("Về các loại ban đầu", Icons::undo, null, !engine.nodeTypes().all().equals(NodeTypeCatalog.defaults()), this::first);
        return m;
    }

    // ------------------------------------------------------------------ one line of the list
    private final class Line extends Drawn implements ListCellRenderer<NodeType> {
        private static final long serialVersionUID = 1L;
        private transient NodeType kind;
        private boolean on;

        Line() {
            super(javax.accessibility.AccessibleRole.LABEL);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends NodeType> l, NodeType k, int i, boolean sel, boolean focus) {
            kind = k;
            on = sel;
            setToolTipText(k.label());
            getAccessibleContext().setAccessibleName(k.label());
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
                if (on) {
                    g.setColor(t.rowPickEdge);
                    g.fillRect(0, 0, t.scaled(3), getHeight());
                }
                int n = used.getOrDefault(kind.id(), 0);
                String end = n == 0 ? "" : n + " nhánh";
                g.setFont(t.smallFont);
                FontMetrics fm = g.getFontMetrics();
                int right = getWidth() - t.scaled(10) - fm.stringWidth(end);
                g.setColor(t.muted);
                g.drawString(end, right, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                Icon i = Icons.kindIcon(kind, t, 16);
                i.paintIcon(this, g, t.scaled(12), (getHeight() - i.getIconHeight()) / 2);
                BranchForm.words(g, kind.label(), t.scaled(12) + t.scaled(26), new Rectangle(0, 0, right - t.scaled(4), getHeight()), on ? t.boldFont : t.baseFont, t);
            } finally {
                g.dispose();
            }
        }
    }

    // ------------------------------------------------------------------ the dialog
    static void open(MainPanel ui) {
        open(ui, null, () -> { });
    }

    /** @param then after every change, for the window it was opened from */
    static void open(MainPanel ui, DialogFrame over, Runnable then) {
        DialogFrame d = new DialogFrame(ui, over, "Loại nhánh và icon", "Trang, tab, nút, hộp thoại: mỗi loại một icon và màu trên cây. Đổi là lưu ngay.", 860);
        KindsForm f = new KindsForm(ui.engine, () -> {
            ui.syncHeader();
            ui.tick(true);
            then.run();
        }, s -> d.say(s, null), (work, done) -> d.work("Đang đọc file...", work, done));
        d.fill(f.panel, Theme.SPACE_2);
        JButton act = Ui.secondaryBtn("Thao tác", t -> Icons.menu(t.fg, 14));
        act.addActionListener(Ui.safe(e -> f.menu(ui).below(act)));
        d.left(f.add, act, f.undo);
        d.right(d.closeButton("Đóng"));
        d.begin(f.list);
        d.beforeClose(f::finish);
        d.show();
    }
}
