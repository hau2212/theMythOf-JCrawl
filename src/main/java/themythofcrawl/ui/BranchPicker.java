package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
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
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchSearch;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.NodeTypeCatalog.NodeType;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15 (M): one way to pick a branch, wherever one is asked for. The tree of the page it was opened from, a search that needs
 * no accents, and always the whole path something will end up in; a branch that does not exist yet is said before it is made.
 */
final class BranchPicker {
    /** Why a branch is asked for. {@code said}: words at the end of some rows, by {@link Hierarchy#key}. */
    static final class Ask {
        final String title;
        final String about;
        final String button;
        final Map<String, String> said = new HashMap<>();
        /** The branch it is in now: nothing would change, so it can not be picked. */
        String now;
        String nowWhy = "";
        /** The branch shown first, picked when it is allowed. */
        String start;
        /** Added below a branch that does not exist yet. */
        String whenNew = "";

        Ask(String title, String about, String button) {
            this.title = title;
            this.about = about;
            this.button = button;
        }

        Ask now(String branch, String chip, String why) {
            now = branch;
            nowWhy = why;
            start = branch;
            if (branch != null) {
                said.put(Hierarchy.key(branch), chip);
            }
            return this;
        }
    }

    /** {@code type}: the kind chosen for a new branch, null = as its name says. */
    record Pick(String path, String type) {
    }

    private static final String AUTO = "Tự nhận theo tên";

    private final MainPanel ui;
    private final Engine engine;
    private final Ask ask;
    private final Consumer<Pick> chosen;
    private final Collection<String> known;
    private final Map<String, Integer> apis = new HashMap<>();
    final DialogFrame frame;
    final SearchField search = new SearchField("Tìm nhánh: gõ vài chữ, không cần dấu", 30);
    final BranchTree tree;
    final DefaultListModel<BranchSearch.Hit> hits = new DefaultListModel<>();
    final JList<BranchSearch.Hit> list = new JList<>(hits);
    final JButton ok;
    final JButton addNew;
    final JTextField newName = new JTextField(24);
    final JComboBox<Object> newType = new JComboBox<>();
    private final JPanel newRow = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
    private final JLabel newLabel = new JLabel();
    private final JLabel found = Ui.muted(" ");
    private final CardLayout cards = new CardLayout();
    /** Gives its height to what is below when a branch is made: the window keeps its size and nothing is cut. */
    private final JPanel middle = new JPanel(cards) {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            Theme t = Theme.current();
            int less = newRow.isVisible() ? newRow.getPreferredSize().height + Theme.SPACE_2 : 0;
            less += box == null ? 0 : Math.max(0, box.getPreferredSize().height - box.least());
            return new Dimension(10, Math.max(t.scaled(140), t.scaled(300) - less));
        }
    };
    private final Box box = new Box();
    private JComponent chips;
    private boolean searching;
    private boolean setting;
    /** What would be picked now, or null. */
    private String target;

    static void open(MainPanel ui, Ask ask, Consumer<Pick> chosen) {
        new BranchPicker(ui, ask, chosen).frame.show();
    }

    BranchPicker(MainPanel ui, Ask ask, Consumer<Pick> chosen) {
        this.ui = ui;
        this.engine = ui.engine;
        this.ask = ask;
        this.chosen = chosen;
        known = engine.knownPaths();
        for (ApiGroup g : engine.groups()) {
            for (String p : Hierarchy.levels(g.branch())) {
                apis.merge(Hierarchy.key(p), 1, Integer::sum);
            }
        }
        frame = new DialogFrame(ui, ask.title, ask.about, 720);
        tree = BranchTree.forPicking(engine, ask.said);
        ok = Ui.solidPrimary(ask.button, t -> Icons.check(t.accent.onSolid()), this::choose);
        addNew = Ui.button("Nhánh mới...", Icons::plus, () -> newRow(!newRow.isVisible()));
        build();
        tree.rebuild(false);
        tree.expandFolders(true);
        if (ask.start == null || !tree.selectBranchPath(ask.start)) {
            tree.selectBranchPath(engine.activeBranch().name());
        }
        refresh();
    }

    private void build() {
        Theme t = Theme.current();
        search.setPreferredSize(new Dimension(10, t.scaled(Theme.CONTROL)));
        search.getAccessibleContext().setAccessibleName("Tìm nhánh");
        frame.add(search, Theme.SPACE_2);
        chips = chips();
        found.setVisible(false);
        frame.add(chips, Theme.SPACE_1);
        frame.add(found, Theme.SPACE_1);

        JScrollPane trees = new JScrollPane(tree.tree);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new HitRow());
        JScrollPane lists = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        list.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                list.setFixedCellHeight(10);                    // rows are as high as their name needs at this width
                list.setFixedCellHeight(-1);
            }
        });
        middle.add(trees, "tree");
        middle.add(lists, "list");
        middle.setMinimumSize(new Dimension(10, t.scaled(140)));
        frame.fill(middle, Theme.SPACE_2);

        newType.addItem(AUTO);
        engine.nodeTypes().all().forEach(newType::addItem);
        newType.setRenderer(new TypeRow());
        newType.getAccessibleContext().setAccessibleName("Loại của nhánh mới");
        newName.putClientProperty("JTextField.placeholderText", "Tên nhánh, ví dụ: button \"Thanh toán\"");
        newLabel.setLabelFor(newName);
        newRow.setOpaque(false);
        newRow.add(newLabel, BorderLayout.NORTH);
        newRow.add(newType, BorderLayout.WEST);
        newRow.add(newName, BorderLayout.CENTER);
        newRow.setVisible(false);
        frame.add(newRow, Theme.SPACE_2);
        frame.add(box, 0);

        frame.left(addNew);
        frame.right(frame.closeButton("Hủy"), ok);

        search.onChange(q -> searched());
        newName.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refresh();
            }
        });
        tree.tree.addTreeSelectionListener(e -> refresh());
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                refresh();
            }
        });
        Ui.onDoubleClick(list, this::choose);
        tree.tree.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && tree.tree.getPathForLocation(e.getX(), e.getY()) != null) {
                    choose();
                }
            }
        });
        tree.tree.setToggleClickCount(0);
        key(search, KeyEvent.VK_DOWN, () -> step(1));
        key(search, KeyEvent.VK_UP, () -> step(-1));
        key(tree.tree, KeyEvent.VK_ENTER, this::choose);
        key(list, KeyEvent.VK_ENTER, this::choose);
        key(newName, KeyEvent.VK_ESCAPE, () -> newRow(false));
        Theme.track(frame.dialog);
    }

    private static void key(JComponent c, int code, Runnable run) {
        String name = "pick" + code;
        c.getInputMap().put(KeyStroke.getKeyStroke(code, 0), name);
        c.getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                run.run();
            }
        });
    }

    /** Branches picked a moment ago, and the one new requests go to. */
    private JComponent chips() {
        JPanel p = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_1, Theme.SPACE_1));
        p.setOpaque(false);
        List<String> recent = recent();
        if (!recent.isEmpty()) {
            p.add(Ui.muted("Gần đây:"));
            recent.forEach(b -> p.add(chip(b, "recent")));
        }
        String dest = Hierarchy.normalize(engine.activeBranch().name());
        if (!taken(dest)) {
            JPanel two = Ui.flow(FlowLayout.LEFT);               // the words stay with their button when the row wraps
            two.add(Ui.muted("Nhánh đích:"));
            two.add(chip(dest, "target"));
            p.add(two);
        }
        p.setVisible(p.getComponentCount() > 0);
        return p;
    }

    List<String> recent() {
        Set<String> out = new LinkedHashSet<>();
        List<String> all = new ArrayList<>(ui.pickedBranches);
        all.addAll(engine.recentDestinations());
        String dest = Hierarchy.key(engine.activeBranch().name());
        Set<String> seen = new java.util.HashSet<>();
        for (String b : all) {
            if (out.size() < 5 && known.contains(b) && !taken(b) && !Hierarchy.key(b).equals(dest) && seen.add(Hierarchy.key(b))) {
                out.add(Hierarchy.normalize(b));
            }
        }
        return List.copyOf(out);
    }

    private JButton chip(String branch, String name) {
        JButton b = Ui.button(TreeRenderer.shortName(Hierarchy.leaf(branch)), t -> Icons.nodeIcon(engine.nodeTypeOf(branch), t, 14, null), () -> {
            search.setText("");
            newRow(false);
            tree.selectBranchPath(branch);
            tree.tree.requestFocusInWindow();
        });
        b.setToolTipText(branch);
        b.setName(name);
        return b;
    }

    private boolean taken(String branch) {
        return ask.now != null && Hierarchy.same(ask.now, branch);
    }

    // =================================================================== what is picked
    private void searched() {
        String q = search.getText().trim();
        setting = true;
        try {
            hits.clear();
            BranchSearch.find(q, known).stream().limit(300).forEach(hits::addElement);
            searching = !BranchSearch.fold(q).isBlank();
            long near = java.util.Collections.list(hits.elements()).stream().filter(BranchSearch.Hit::near).count();
            found.setText(!searching ? " " : (hits.size() > near ? hits.size() - near + " nhánh khớp" : "Không có nhánh khớp")
                    + (near > 0 ? ", " + near + " nhánh gần giống" : ""));
            if (searching && !hits.isEmpty() && !q.contains(">")) {
                list.setSelectedIndex(firstFree());
                list.ensureIndexIsVisible(list.getSelectedIndex());
            }
        } finally {
            setting = false;
        }
        cards.show(middle, searching ? "list" : "tree");
        found.setVisible(searching);
        chips.setVisible(!searching && ((JPanel) chips).getComponentCount() > 0);
        refresh();
    }

    private int firstFree() {
        for (int i = 0; i < hits.size() && !hits.get(i).near(); i++) {
            if (!taken(hits.get(i).path())) {
                return i;
            }
        }
        return 0;
    }

    private void step(int by) {
        if (searching) {
            if (!hits.isEmpty()) {
                int i = Math.max(0, Math.min(hits.size() - 1, list.getSelectedIndex() + by));
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
            }
            return;
        }
        int n = tree.tree.getRowCount();
        int[] now = tree.tree.getSelectionRows();
        int r = now == null || now.length == 0 ? by > 0 ? 0 : n - 1 : Math.max(0, Math.min(n - 1, now[0] + by));
        if (n > 0) {
            tree.tree.setSelectionRow(r);
            tree.tree.scrollRowToVisible(r);
        }
    }

    /** The branch picked in the tree or the list; with a whole path typed, that path. */
    private String picked() {
        if (!searching) {
            return tree.tree.isSelectionEmpty() ? null : tree.selectedBranch();
        }
        String q = search.getText().trim();
        BranchSearch.Hit h = list.getSelectedValue();
        return h != null ? h.path() : q.contains(">") && !BranchSearch.fold(q).isBlank() ? Hierarchy.normalize(q) : null;
    }

    String target() {
        return target;
    }

    private void refresh() {
        if (setting) {
            return;
        }
        String base = picked();
        String under = base != null ? base : ask.start != null ? ask.start : Hierarchy.normalize(engine.activeBranch().name());
        addNew.setText(newRow.isVisible() ? "Không tạo nhánh mới" : "Nhánh mới trong " + TreeRenderer.shortName(Hierarchy.leaf(under)));
        addNew.setIcon(newRow.isVisible() ? null : Icons.themed(Icons::plus));
        addNew.setToolTipText(under);
        newLabel.setText("Nhánh mới trong " + TreeRenderer.shortName(Hierarchy.leaf(under)));
        String name = newRow.isVisible() ? newName.getText().trim() : "";
        boolean making = newRow.isVisible();
        target = making ? name.replace(">", "").isBlank() ? null : Hierarchy.normalize(Hierarchy.append(under, name)) : base;
        say(making);
        ok.setEnabled(target != null && !taken(target));
        middle.repaint();
    }

    private void say(boolean making) {
        if (target == null) {
            boolean none = searching && hits.isEmpty();
            box.set(making ? "Gõ tên nhánh mới" : none ? "Không có nhánh nào khớp" : "Chưa chọn nhánh",
                    making ? "Chỉ cần tên nhánh, không cần gõ cả đường dẫn." : none ? "Thử ít chữ hơn, hoặc bấm nút Nhánh mới bên dưới để tạo."
                            : "Chọn 1 nhánh trong cây, hoặc gõ vài chữ để tìm.", "", t -> t.neutral, List.of());
            return;
        }
        if (taken(target)) {
            box.set("Đang ở đây: " + Hierarchy.leaf(target), target, ask.nowWhy, t -> t.neutral, List.of());
            return;
        }
        List<String> added = Hierarchy.levels(target).stream().filter(p -> !known.contains(p)).toList();
        if (added.isEmpty()) {
            box.set("Sẽ nằm ở: " + Hierarchy.leaf(target), target, "Nhánh này đang có " + count(target) + " API.", t -> t.info, List.of());
            return;
        }
        String names = String.join(", ", added.stream().map(Hierarchy::leaf).toList());
        box.set("Chưa có. Sẽ tạo " + added.size() + " nhánh mới: " + names, target, ask.whenNew, t -> t.warning, BranchSearch.alike(added.get(0), known));
    }

    int count(String branch) {
        return apis.getOrDefault(Hierarchy.key(branch), 0);
    }

    void newRow(boolean on) {
        if (on == newRow.isVisible()) {
            return;
        }
        newRow.setVisible(on);
        if (on) {
            String q = search.getText().trim();
            if (searching && hits.isEmpty() && !q.contains(">")) {
                newName.setText(q);                         // what was looked for and is not there
            }
            newName.requestFocusInWindow();
        } else {
            newName.setText("");
            search.requestFocusInWindow();
        }
        refresh();
        if (frame.dialog.isShowing()) {
            frame.dialog.validate();
        }
    }

    /** The button, Enter, a double click. */
    void choose() {
        if (target == null || taken(target)) {
            return;
        }
        String type = newRow.isVisible() && newType.getSelectedItem() instanceof NodeType nt ? nt.id() : null;
        Pick p = new Pick(target, type);
        frame.close();
        ui.pickedBranch(target);
        chosen.accept(p);
    }

    // =================================================================== parts
    /** Where it will be, always the whole path; another colour when a branch is made. */
    private final class Box extends JPanel {
        private static final long serialVersionUID = 1L;
        private final WrappedText head = new WrappedText("", t -> t.boldFont, t -> t.fg, 400);
        private final WrappedText path = new WrappedText("", t -> t.baseFont, t -> t.fg, 400);
        private final WrappedText note = new WrappedText("", t -> t.smallFont, t -> t.muted, 400);
        private final JPanel same = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_1, 0));
        private java.util.function.Function<Theme, Theme.Token> colour = t -> t.info;

        Box() {
            super();
            setLayout(new javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3 + 4, Theme.SPACE_2, Theme.SPACE_3));
            same.setOpaque(false);
            for (JComponent c : List.of(head, path, note, same)) {
                c.setAlignmentX(LEFT_ALIGNMENT);
                add(c);
            }
            head.setName("head");
            path.setName("path");
            note.setName("note");
        }

        void set(String title, String where, String more, java.util.function.Function<Theme, Theme.Token> colour, List<String> alike) {
            this.colour = colour;
            head.setText(title);
            path.setText(where);
            note.setText(more);
            note.setVisible(!more.isEmpty());
            same.removeAll();
            if (!alike.isEmpty()) {
                same.add(new JLabel("Tên gần giống đã có:"));
                alike.stream().limit(3).forEach(b -> same.add(chip(b, "alike")));
            }
            same.setVisible(!alike.isEmpty());
            revalidate();
            repaint();
        }

        /** Room for a path of three lines from the start: the tree does not jump with every branch passed. */
        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(d.width, Math.max(d.height, least()));
        }

        int least() {
            return Theme.current().scaled(104);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme.Token t = colour.apply(Theme.current());
            g.setColor(t.fill());
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(t.base());
            g.fillRect(0, 0, 4, getHeight());
        }
    }

    private static final class TypeRow extends javax.swing.DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
            super.getListCellRendererComponent(l, v instanceof NodeType nt ? nt.label() : v, i, sel, focus);
            setIcon(v instanceof NodeType nt ? Icons.nodeIcon(nt, Theme.current(), 14, null) : null);
            return this;
        }
    }

    /** A branch that was found: its own name first and whole, the way to it below. */
    private final class HitRow extends JComponent implements ListCellRenderer<BranchSearch.Hit> {
        private static final long serialVersionUID = 1L;
        private transient BranchSearch.Hit hit;
        private boolean selected;
        private int width;

        @Override
        public Component getListCellRendererComponent(JList<? extends BranchSearch.Hit> l, BranchSearch.Hit h, int i, boolean sel, boolean focus) {
            hit = h;
            selected = sel;
            width = l.getWidth() > 0 ? l.getWidth() : Theme.current().scaled(640);
            setToolTipText(h.path());
            return this;
        }

        private int nameWidth(Theme t) {
            return width - t.scaled(14) - t.scaled(12);
        }

        @Override
        public Dimension getPreferredSize() {
            Theme t = Theme.current();
            int lines = lines(leaf(), getFontMetrics(t.boldFont), nameWidth(t)).size();
            return new Dimension(t.scaled(200), 2 * t.scaled(6) + lines * getFontMetrics(t.boldFont).getHeight() + getFontMetrics(t.smallFont).getHeight());
        }

        private String leaf() {
            return Hierarchy.leaf(hit.path());
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Theme t = Theme.current();
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(selected ? t.info.fillStrong() : t.surface);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(tree.look().tokenOf(t, hit.path()).base());
                g.fillRect(0, 0, t.scaled(4), getHeight());
                g.setColor(t.grid);
                g.drawLine(t.scaled(4), getHeight() - 1, getWidth(), getHeight() - 1);
                boolean off = taken(hit.path());
                int x = t.scaled(14);
                int y = t.scaled(6);
                String leaf = leaf();
                int at = hit.path().length() - leaf.length();
                g.setFont(t.boldFont);
                FontMetrics fm = g.getFontMetrics();
                for (int[] l : lines(leaf, fm, nameWidth(t))) {
                    text(g, t, fm, at + l[0], at + l[1], x, y, off ? t.muted : t.fg);
                    y += fm.getHeight();
                }
                g.setFont(t.smallFont);
                fm = g.getFontMetrics();
                String end = off ? ask.said.get(Hierarchy.key(hit.path())) : hit.near() ? "gần giống, " + count(hit.path()) + " API" : count(hit.path()) + " API";
                int endAt = getWidth() - t.scaled(12) - fm.stringWidth(end);
                g.setColor(t.muted);
                g.drawString(end, endAt, y + fm.getAscent());
                way(g, t, fm, at, x, y, endAt - t.scaled(12));
            } finally {
                g.dispose();
            }
        }

        /** The branches above, the middle ones left out when there is no room. */
        private void way(Graphics2D g, Theme t, FontMetrics fm, int leafAt, int x, int y, int right) {
            int end = leafAt - Hierarchy.SEP.length();
            if (end <= 0) {
                g.drawString("Nhánh trên cùng", x, y + fm.getAscent());
                return;
            }
            String p = hit.path();
            if (fm.stringWidth(p.substring(0, end)) <= right - x) {
                text(g, t, fm, 0, end, x, y, t.muted);
                return;
            }
            int dots = fm.stringWidth("... ");
            int first = p.indexOf(Hierarchy.SEP);
            int from = end;
            int head = first > 0 && fm.stringWidth(p.substring(0, first + 3)) < (right - x) / 3 ? first + 3 : 0;
            int room = right - x - dots - fm.stringWidth(p.substring(0, head));
            for (int cut = p.lastIndexOf(Hierarchy.SEP, end - 1); cut > head; cut = p.lastIndexOf(Hierarchy.SEP, cut - 1)) {
                if (fm.stringWidth(p.substring(cut + 1, end)) > room) {
                    break;
                }
                from = cut + 1;
            }
            if (from == end) {                                  // not even the nearest one fits: its end
                while (from > head && fm.stringWidth(p.substring(from - 1, end)) <= room) {
                    from--;
                }
            }
            if (head > 0) {
                text(g, t, fm, 0, head, x, y, t.muted);
                x += fm.stringWidth(p.substring(0, head));
            }
            g.setColor(t.muted);
            g.drawString("...", x, y + fm.getAscent());
            text(g, t, fm, from, end, x + dots, y, t.muted);
        }

        /** Letters [from, to) of the path, the found ones on a coloured ground. */
        private void text(Graphics2D g, Theme t, FontMetrics fm, int from, int to, int x, int y, Color ink) {
            String p = hit.path();
            Color ground = selected ? t.info.fillStrong() : t.surface;
            for (int[] m : hit.marks()) {
                int a = Math.max(m[0], from);
                int b = Math.min(m[1], to);
                if (a < b) {
                    g.setColor(t.warning.fillStrong());
                    g.fillRect(x + fm.stringWidth(p.substring(from, a)), y, fm.stringWidth(p.substring(a, b)), fm.getHeight());
                }
            }
            g.setColor(tree.look().readable(t, ink, ground));
            g.drawString(p.substring(from, to), x, y + fm.getAscent());
        }
    }

    /** Where a name is cut into lines of at most {@code width}: after a space, or anywhere when one word is wider. Never loses a letter. */
    static List<int[]> lines(String s, FontMetrics fm, int width) {
        List<int[]> out = new ArrayList<>();
        int from = 0;
        while (from < s.length()) {
            int to = from + 1;
            int space = -1;
            while (to < s.length() && fm.stringWidth(s.substring(from, to + 1)) <= width) {
                to++;
                if (s.charAt(to - 1) == ' ') {
                    space = to;
                }
            }
            if (to < s.length() && space > from) {
                to = space;
            }
            out.add(new int[] {from, to});
            from = to;
        }
        return out;
    }

    // =================================================================== the questions
    static Ask move(MainPanel ui, Collection<ApiGroup> gs) {
        Map<String, List<ApiGroup>> at = new java.util.LinkedHashMap<>();
        for (ApiGroup g : gs) {
            at.computeIfAbsent(Hierarchy.normalize(g.branch()), k -> new ArrayList<>()).add(g);
        }
        ApiGroup g = gs.iterator().next();
        String what = gs.size() == 1 ? Text.apiLabel(g.gid()) + ", " + g.method() + " " + Text.shortPath(g.shownPath(), 70)
                : gs.size() + " API từ " + at.size() + " nhánh";
        Ask a = new Ask("Chuyển API sang nhánh khác", what, "Chuyển " + gs.size() + " API");
        if (at.size() == 1) {
            return a.now(at.keySet().iterator().next(), "đang ở đây", gs.size() == 1 ? "API này đang ở nhánh này." : gs.size() + " API này đang ở nhánh này.");
        }
        at.forEach((b, in) -> a.said.put(Hierarchy.key(b), in.size() + " API đang chuyển"));
        a.start = Hierarchy.normalize(g.branch());
        return a;
    }
}
