package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.Timer;
import javax.swing.tree.TreePath;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: the branches beside the APIs. "Theo nhánh" and "Bảng API" have the same list: the same rows, the same width, the same branches
 * open and the same one chosen, so that nothing moves when the view is changed. A field to look for a branch on top, what can be done with
 * the list below it. The page says what a click means.
 *
 * <p>V_16.24: what the user pinned stands above the list ({@link BranchShort}), and the whole list can become a strip of pictures, on both
 * pages at once: {@link Look}.
 */
final class BranchSide {
    static final String KEY_WIDTH = "tmoc.ui.api.tree.w", KEY_NARROW = "tmoc.ui.branches.narrow";
    private static final int USUAL = 290, LEAST = 180;

    /** How much room the branches take. */
    enum Look {
        FULL("Đầy đủ"), STRIP("Dải hẹp"), HIDDEN("Ẩn");

        final String label;

        Look(String label) {
            this.label = label;
        }
    }

    private final CardLayout cards = new CardLayout();
    /** Both shapes are always in it, so that a theme that is put on the page reaches both. */
    final JPanel panel = new JPanel(cards);
    final JSplitPane split;
    final BranchTree tree;
    final SearchField find = new SearchField("Tìm nhánh", 10);
    final BarButton add = new BarButton("Thêm nhánh").glyph(Icons::plus);
    final BarButton fold = BarButton.icon(Icons::chevronsUp, "Thu hết");
    final BarButton more = BarButton.icon(Icons::more, "Việc với danh sách nhánh");
    /** V_16.24: "Đi theo nhánh đang bắt", see {@link Follow}. */
    final BarButton aim = BarButton.icon(Icons::aim, "Đi theo nhánh đang bắt");
    final BarButton less = BarButton.icon(Icons::sidebarLess, "Thu thành dải hẹp");
    /** V_16.24: "Đã ghim" above the list, and the strip that takes its place. */
    final BranchShort pins, strip;
    final StripBox stripBox;
    private final PinBox pinBox;
    private final JPanel list = new JPanel(new BorderLayout());
    private boolean narrow;
    private final MainPanel ui;
    private final Engine engine;
    private final JLabel none = Ui.muted("Không có nhánh nào có tên như vậy");
    private final Timer typing = new Timer(140, Ui.safe(e -> type()));
    private Runnable picked = () -> { };
    private Runnable everything = () -> { };
    private Consumer<List<String>> gone = l -> { };
    private Consumer<ClusterMenu> lines = m -> { };
    /** The branches the page shows; none = all of them. */
    private List<String> chosen = List.of();
    private boolean arranging, built;
    /** No user picked the branch that is shown: the list went there by itself. */
    private boolean itself;
    /** The same list on the other page. */
    private BranchSide twin;
    /** The width when the list was given its part of it, and how much that was. */
    private int divided, put;

    BranchSide(MainPanel ui, boolean apis, boolean held, Component beside) {
        this.ui = ui;
        this.engine = ui.engine;
        typing.setRepeats(false);
        tree = new BranchTree(engine);
        tree.side(apis, held);
        tree.progress(() -> ui.progress.now());
        tree.look().capturing(() -> engine.activeBranch().name(), () -> engine.config().captureEnabled);
        tree.onMove(ui::moveViaDragDrop);
        tree.onChip((c, g, t, x, y) -> ui.chip(c, g, t, x, y));
        tree.onRebuilt(this::rebuilt);
        tree.tree.getAccessibleContext().setAccessibleName("Các nhánh");
        tree.tree.addTreeSelectionListener(e -> {
            ((ThemedTree) tree.tree).repaintRow(tree.tree.getPathForRow(0));          // "Tất cả nhánh" is the one when no other is
            if (!tree.restoring() && !arranging) {
                picked.run();
            }
        });
        tree.tree.addTreeExpansionListener(new javax.swing.event.TreeExpansionListener() {
            @Override
            public void treeExpanded(javax.swing.event.TreeExpansionEvent e) {
                folds();
            }

            @Override
            public void treeCollapsed(javax.swing.event.TreeExpansionEvent e) {
                folds();
            }
        });
        tree.tree.addMouseListener(ApiTab.treePopup(tree.tree, e -> {
            ui.useSource(tree);
            TreeMenus.show(ui, tree, e.getComponent(), e.getX(), e.getY());
        }));
        Ui.key(tree.tree, "ctrl shift C", () -> {
            ui.useSource(tree);
            ui.copy(ui.scope().groups());
        });
        Ui.key(tree.tree, "ESCAPE", () -> everything.run());

        find.setToolTipText("Chỉ hiện nhánh có tên như vậy, không cần gõ dấu. Enter để xem nhánh đầu tiên");
        find.getAccessibleContext().setAccessibleName("Tìm nhánh");
        find.onChange(q -> typing.restart());
        Ui.key(find, "ENTER", this::first);
        Ui.key(find, "DOWN", () -> tree.tree.requestFocusInWindow());
        Ui.key(find, "ESCAPE", () -> find.setText(""));
        less.setToolTipText("Thu thành dải hẹp, chỉ còn hình của các nhánh ghim và nhánh gần đây (Ctrl+Alt+1)");
        less.addActionListener(Ui.safe(e -> ui.branchLook(Look.STRIP)));
        OneRow top = new OneRow(BranchHead.HEIGHT).middle(new Wide()).right(less);
        top.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_2, 0, Theme.SPACE_2));
        none.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_3, 0, Theme.SPACE_2));
        none.setVisible(false);
        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        pins = new BranchShort(ui, tree, false).onPick(this::go);
        strip = new BranchShort(ui, tree, true).onPick(this::go);
        pinBox = new PinBox();
        stripBox = new StripBox();
        north.add(ListPage.framed(top, t -> t.surface), BorderLayout.NORTH);
        north.add(pinBox, BorderLayout.CENTER);
        north.add(none, BorderLayout.SOUTH);

        add.setToolTipText("Thêm nhánh vào trong nhánh đang xem");
        add.addActionListener(Ui.safe(e -> ui.addSubfolder(chosen.size() == 1 ? chosen.get(0) : null)));
        fold.addActionListener(Ui.safe(e -> {
            tree.expandFolders(!tree.anyOpen());
            folds();
        }));
        more.setToolTipText("Mở hết, thu hết và cách hiện danh sách nhánh");
        more.opens(this::menu);
        OneRow bottom = new OneRow(BranchHead.HEIGHT);
        bottom.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_2, 0, Theme.SPACE_2));
        bottom.left(add).right(aim, fold, more).squeeze("add", add).fold("fold", fold);
        aim.addActionListener(Ui.safe(e -> ui.follow.on(!ui.follow.on())));
        follows();
        JScrollPane scroll = MainPanel.scroll(tree.tree);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        javax.swing.JScrollBar bar = scroll.getVerticalScrollBar();
        bar.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentShown(ComponentEvent e) {
                pins.edge(bar.getWidth());
            }

            @Override
            public void componentHidden(ComponentEvent e) {
                pins.edge(0);
            }

            @Override
            public void componentResized(ComponentEvent e) {
                pins.edge(bar.isVisible() ? bar.getWidth() : 0);
            }
        });
        list.add(north, BorderLayout.NORTH);
        list.add(scroll, BorderLayout.CENTER);
        list.add(new Foot(bottom), BorderLayout.SOUTH);
        narrow = "1".equals(ui.uiPrefs.get(KEY_NARROW));
        panel.add(list, "list");
        panel.add(stripBox, "strip");
        cards.show(panel, narrow ? "strip" : "list");
        panel.setMinimumSize(new Dimension(least(), 0));

        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, panel, beside);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setDividerSize(narrow ? 0 : 6);
        split.setResizeWeight(0);
        split.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                divide();
            }
        });
        split.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && split.isShowing()) {
                divide();                             // the other page may have given it another width
            }
        });
        panel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                int w = panel.getWidth();
                pinBox.revalidate();                  // it takes no more than its part of the height
                if (shown() && !narrow && w > 0 && split.isShowing() && split.getWidth() == divided && w != put && split.getDividerLocation() == w) {
                    put = w;
                    ui.uiPrefs.set(KEY_WIDTH, String.valueOf(Math.round(w / Theme.current().scale)));
                }
            }
        });
        folds();
    }

    /** The field is as wide as the list. */
    private final class Wide extends JPanel implements OneRow.Elastic {
        private static final long serialVersionUID = 1L;

        Wide() {
            super(new BorderLayout());
            setOpaque(false);
            add(find);
        }

        @Override
        public int leastWidth() {
            return Theme.current().scaled(80);
        }

        @Override
        public int bestWidth() {
            return Theme.current().scaled(2000);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(leastWidth(), Theme.current().scaled(Theme.CONTROL));
        }
    }

    /** "Đã ghim" and its rows, then the line that says that every branch follows. Nothing at all while nothing is pinned. */
    private final class PinBox extends JPanel {
        private static final long serialVersionUID = 1L;
        private final JLabel head = title("Đã ghim"), rest = title("Các nhánh");
        private final JScrollPane scroll = MainPanel.scroll(pins);

        PinBox() {
            super(new BorderLayout());
            head.setIcon(Icons.themed(t -> Icons.pin(t.muted, t.scaled(13))));
            head.setIconTextGap(Theme.SPACE_2);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            add(head, BorderLayout.NORTH);
            add(scroll, BorderLayout.CENTER);
            add(rest, BorderLayout.SOUTH);
            updateUI();
            setVisible(false);
        }

        private JLabel title(String s) {
            JLabel l = Ui.muted(s);
            l.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_4, Theme.SPACE_1, Theme.SPACE_2));
            return l;
        }

        /** The ground of the list itself. */
        @Override
        public java.awt.Color getBackground() {
            return tree == null ? super.getBackground() : tree.tree.getBackground();
        }

        /** All pins, but never more than two fifths of the list: the branches below are what the list is for. */
        @Override
        public Dimension getPreferredSize() {
            int all = pins.getPreferredSize().height, most = Math.max(3 * RowSize.row(), panel.getHeight() * 2 / 5);
            return new Dimension(0, head.getPreferredSize().height + rest.getPreferredSize().height + (panel.getHeight() == 0 ? all : Math.min(all, most)));
        }

        @Override
        public void updateUI() {
            super.updateUI();
            Theme t = Theme.current();
            if (rest != null) {
                rest.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, 0, 0, 0),
                        BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, t.grid),
                                BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_4, Theme.SPACE_1, Theme.SPACE_2))));
            }
        }
    }

    /** The strip: the button that brings the list back, then the branches at hand; two arrows where there are more than fit. */
    final class StripBox extends JPanel {
        private static final long serialVersionUID = 1L;
        final BarButton open = BarButton.icon(Icons::sidebarMore, "Mở danh sách nhánh"), up = BarButton.icon(Icons::chevronUp, "Lên"),
                down = BarButton.icon(Icons::chevronDown, "Xuống");
        final BarButton aim = BarButton.icon(Icons::aim, "Đi theo nhánh đang bắt");
        private final JScrollPane scroll = MainPanel.scroll(strip);

        StripBox() {
            super(new BorderLayout());
            open.setToolTipText("Mở lại danh sách nhánh (Ctrl+Alt+1)");
            open.addActionListener(Ui.safe(e -> BranchSide.this.ui.branchLook(Look.FULL)));
            OneRow top = new OneRow(BranchHead.HEIGHT).left(open);
            top.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_2, 0, Theme.SPACE_2));
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);           // it would take a third of the width
            scroll.setWheelScrollingEnabled(false);
            scroll.addMouseWheelListener(e -> by((int) Math.signum(e.getPreciseWheelRotation())));
            scroll.getViewport().addChangeListener(e -> arrows());
            for (BarButton b : List.of(up, down)) {
                b.look(BarButton.Look.BARE, t -> t.neutral);
                b.setPreferredSize(new Dimension(0, Theme.current().scaled(18)));
                b.setVisible(false);
            }
            up.setToolTipText("Còn nhánh ở trên");
            down.setToolTipText("Còn nhánh ở dưới");
            up.addActionListener(Ui.safe(e -> by(-4)));
            down.addActionListener(Ui.safe(e -> by(4)));
            JPanel middle = new JPanel(new BorderLayout());
            middle.setOpaque(false);
            middle.add(up, BorderLayout.NORTH);
            middle.add(scroll, BorderLayout.CENTER);
            middle.add(down, BorderLayout.SOUTH);
            aim.addActionListener(Ui.safe(e -> BranchSide.this.aim.doClick(0)));
            OneRow bottom = new OneRow(BranchHead.HEIGHT).left(aim);
            bottom.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_2, 0, Theme.SPACE_2));
            add(ListPage.framed(top, t -> t.surface), BorderLayout.NORTH);
            add(middle, BorderLayout.CENTER);
            add(new Foot(bottom), BorderLayout.SOUTH);
        }

        /** So many pictures up or down. */
        private void by(int n) {
            java.awt.Rectangle r = strip.getVisibleRect();
            int step = Theme.current().scaled(BranchShort.TILE + 4);
            r.y = Math.max(0, Math.min(strip.getHeight() - r.height, r.y + n * step));
            strip.scrollRectToVisible(r);
        }

        private void arrows() {
            java.awt.Rectangle r = scroll.getViewport().getViewRect();
            boolean over = r.y > 0, under = r.y + r.height < strip.getHeight();
            if (up.isVisible() != over || down.isVisible() != under) {
                javax.swing.SwingUtilities.invokeLater(() -> {
                    up.setVisible(over);
                    down.setVisible(under);
                });
            }
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Theme.current().scaled(BranchShort.STRIP), super.getPreferredSize().height);
        }

        /** The ground of the list itself. */
        @Override
        public java.awt.Color getBackground() {
            return tree == null ? super.getBackground() : tree.tree.getBackground();
        }
    }

    private static final class Foot extends JPanel {
        private static final long serialVersionUID = 1L;

        Foot(OneRow row) {
            super(new BorderLayout());
            add(row);
        }

        @Override
        public void updateUI() {
            super.updateUI();
            Theme t = Theme.current();
            setBackground(t.surface);
            setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, t.border));
        }
    }

    /** The list of the other page: what is opened in one of them is open in both. */
    void like(BranchSide other) {
        twin = other;
        other.twin = this;
        tree.opensWith(other.tree);
    }

    // =================================================================== what the page asks for
    /** The user clicked a row; the page reads the tree and says with {@link #shows} what it shows now. */
    BranchSide onPick(Runnable r) {
        picked = r;
        return this;
    }

    /** Esc in the list. */
    BranchSide onEverything(Runnable r) {
        everything = r;
        return this;
    }

    /** A branch that was shown is no more: what is left of them. */
    BranchSide onGone(Consumer<List<String>> r) {
        gone = r;
        return this;
    }

    /** More lines for the menu of the list. */
    BranchSide lines(Consumer<ClusterMenu> more) {
        lines = more;
        return this;
    }

    List<String> chosen() {
        return chosen;
    }

    /** A click on a pin or on the strip: like one on the branch in the list; null = every branch. */
    private void go(String branch) {
        if (branch == null) {
            everything.run();
        } else if (tree.selectBranchPath(branch) && chosen.size() == 1 && Hierarchy.same(chosen.get(0), branch)) {
            atHand();                                 // it was the one already
        }
    }

    /** V_16.24: the pins, and what the strip has room for: the pins, where new requests go, and the branches beside the one that is shown. */
    private void atHand() {
        List<String> pinned = engine.pins().all().stream().filter(tree::knows).toList();
        pins.show(pinned.stream().map(BranchShort.Row::of).toList());
        pinBox.setVisible(!pinned.isEmpty() && !tree.wants());
        pins.chosen(chosen);
        pinBox.revalidate();
        if (!narrow) {
            return;
        }
        List<BranchShort.Row> l = new ArrayList<>();
        l.add(BranchShort.Row.ALL);
        java.util.Set<String> have = new java.util.HashSet<>();
        String to = Hierarchy.normalize(engine.activeBranch().name());
        List<List<String>> parts = List.of(pinned, tree.knows(to) ? List.of(to) : List.of(), tree.beside(chosen.isEmpty() ? "" : chosen.get(0)));
        for (int i = 0; i < parts.size(); i++) {
            boolean any = false;
            for (String b : parts.get(i)) {
                // the one new requests go to stands by itself only when it is not among the others
                if ((i != 1 || parts.get(2).stream().noneMatch(x -> Hierarchy.same(x, b))) && have.add(Hierarchy.key(b))) {
                    if (!any) {
                        l.add(BranchShort.Row.LINE);
                        any = true;
                    }
                    l.add(BranchShort.Row.of(b));
                }
            }
        }
        strip.show(l);
        strip.chosen(chosen);
    }

    /** Another branch takes the new requests, or none does; or something was counted: the same rows say something else. */
    void repaint() {
        follows();
        if (narrow) {
            atHand();
        }
        panel.repaint();
    }

    /** V_16.24: the two buttons with the sight say whether the list follows. */
    private void follows() {
        boolean on = engine.config().treeFollow;
        for (BarButton b : List.of(aim, stripBox.aim)) {
            b.look(on ? BarButton.Look.TINT : BarButton.Look.PLAIN, on ? t -> t.accent : null);
            b.setToolTipText(on ? "Đi theo nhánh đang bắt: đang bật\nBắt được API ở nhánh nào thì danh sách mở nhánh đó. Bấm để tắt"
                    : "Đi theo nhánh đang bắt: đang tắt\nBấm để danh sách tự mở nhánh vừa bắt được API");
            b.getAccessibleContext().setAccessibleName("Đi theo nhánh đang bắt: " + (on ? "đang bật" : "đang tắt"));
        }
    }

    /** V_16.24: goes to this branch because the browser is at work there. */
    void follow(String branch) {
        choose(List.of(branch));
        itself = true;
    }

    /** The user did not pick the branch that is shown: a key that deletes or sends must not take it for what he means. */
    boolean itself() {
        return itself;
    }

    void itself(boolean on) {
        itself = on;
    }

    /** The page shows these branches now, because of a row the user picked. */
    void shows(List<String> branches) {
        itself = false;
        chosen = branches.stream().map(Hierarchy::normalize).distinct().toList();
        add.setToolTipText(chosen.size() == 1 ? "Thêm nhánh vào trong " + Hierarchy.leaf(chosen.get(0)) : "Thêm nhánh, chọn chỗ nằm ở hộp hiện ra");
        atHand();
    }

    /** The page shows these branches now, for another reason: their rows are picked. None = every branch. */
    void choose(List<String> branches) {
        shows(branches);
        if (!chosen.stream().allMatch(tree::knows)) {
            rebuild();                                // made since the list was drawn; one that does not exist is dropped by rebuilt()
        }
        if (!Text.blank(find.getText()) && chosen.stream().anyMatch(b -> tree.rowOfBranch(Hierarchy.key(b)) == null)) {
            find.setText("");                         // it would not be in the list
            type();
        }
        pick(true);
    }

    private void pick(boolean scroll) {
        List<TreePath> rows = new ArrayList<>();
        for (String b : chosen) {
            Node n = tree.rowOfBranch(Hierarchy.key(b));
            if (n != null) {
                rows.add(new TreePath(n.getPath()));
            }
        }
        arranging = true;
        try {
            if (rows.isEmpty()) {
                tree.tree.clearSelection();
            } else {
                tree.tree.setSelectionPaths(rows.toArray(new TreePath[0]));
                if (scroll) {
                    tree.tree.scrollPathToVisible(rows.get(0));
                }
            }
        } finally {
            arranging = false;
        }
    }

    void renamed(String from, String to) {
        tree.renamed(from, to);
        shows(chosen.stream().map(b -> Hierarchy.replacePrefix(b, from, to)).toList());
    }

    void rebuild() {
        tree.rebuild(engine.config().showGhosts);
        if (!built) {
            built = true;
            if ((twin == null || !twin.built) && UiPrefs.treeStartCollapsed(ui.uiPrefs)) {
                tree.expandFolders(false);
            }
        }
        folds();
    }

    private void rebuilt() {
        none.setVisible(tree.wants() && tree.tree.getRowCount() <= 1);
        List<String> there = chosen.stream().filter(tree::knows).toList();
        if (there.size() < chosen.size()) {
            shows(there);
            pick(false);
            gone.accept(there);
        } else if (tree.tree.isSelectionEmpty() && !chosen.isEmpty()) {
            pick(false);
        }
        atHand();
    }

    // =================================================================== looking for a branch
    private void type() {
        typing.stop();
        tree.want(find.getText());
        folds();
    }

    /** Tests: without waiting for the user to stop typing. */
    void find(String letters) {
        find.setText(letters);
        type();
    }

    private void first() {
        type();
        String b = tree.firstWanted();
        if (b != null) {
            tree.selectBranchPath(b);
        }
    }

    // =================================================================== the row below
    private void folds() {
        boolean open = tree.anyOpen();
        fold.glyph(open ? Icons::chevronsUp : Icons::chevronsDown);
        fold.setToolTipText(open ? "Thu hết: chỉ còn các nhánh ngoài cùng" : "Mở hết: thấy mọi nhánh con");
        fold.getAccessibleContext().setAccessibleName(open ? "Thu hết" : "Mở hết");
    }

    private JPopupMenu menu() {
        ClusterMenu m = ClusterMenu.popup();
        lines(m);
        return m.menu();
    }

    /** What can be done with the list, also for a menu of the page. */
    void lines(ClusterMenu m) {
        m.cluster(Theme.Cluster.VIEW);
        m.item("Mở hết", Icons::chevronsDown, () -> tree.expandFolders(true));
        m.item("Thu hết", Icons::chevronsUp, () -> tree.expandFolders(false));
        m.check("Đi theo nhánh đang bắt", ui.follow.on(), on -> ui.follow.on(on));
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Thêm mục cùng cấp với nhánh đích...", Icons::plus, ui::nextSibling);
        m.cluster(Theme.Cluster.MINOR);
        lines.accept(m);
        m.check("Khi mở JCrawl: thu hết danh sách nhánh", UiPrefs.treeStartCollapsed(ui.uiPrefs), on -> UiPrefs.setTreeStartCollapsed(ui.uiPrefs, on));
    }

    // =================================================================== its room
    boolean shown() {
        return panel.isVisible();
    }

    void show(boolean on) {
        panel.setVisible(on);
        split.setDividerSize(on && !narrow ? 6 : 0);
        divide();
        split.revalidate();
    }

    boolean narrow() {
        return narrow;
    }

    /** The list, or only its pictures; the same on the other page. */
    void narrow(boolean on) {
        if (on == narrow) {
            return;
        }
        java.awt.Component f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        boolean here = f != null && javax.swing.SwingUtilities.isDescendingFrom(f, panel);
        narrow = on;
        ui.uiPrefs.set(KEY_NARROW, on ? "1" : "0");
        if (on && !Text.blank(find.getText())) {
            find.setText("");                         // there is no field in the strip that says why branches are missing
            type();
        }
        cards.show(panel, on ? "strip" : "list");
        panel.setMinimumSize(new Dimension(least(), 0));
        atHand();
        show(shown());
        panel.repaint();
        if (here) {
            (on ? strip : tree.tree).requestFocusInWindow();
        }
        if (twin != null) {
            twin.narrow(on);
        }
    }

    private int least() {
        return Theme.current().scaled(narrow ? BranchShort.STRIP : LEAST);
    }

    /** As wide as the user made it, at first about a quarter; what stands beside it always keeps the larger part. */
    private void divide() {
        int w = split.getWidth();
        if (w <= 0 || !shown()) {
            return;
        }
        Theme t = Theme.current();
        if (narrow) {
            divided = w;
            put = t.scaled(BranchShort.STRIP);
            split.setDividerLocation(put);
            return;
        }
        String own = ui.uiPrefs.get(KEY_WIDTH);
        boolean has = own != null && own.matches("\\d{2,4}");
        divided = w;
        put = Math.max(t.scaled(LEAST), Math.min(t.scaled(has ? Integer.parseInt(own) : USUAL), w * (has ? 50 : 24) / 100));
        split.setDividerLocation(put);
    }
}
