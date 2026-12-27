package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.swing.JTable;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicTableUI;
import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.plaf.metal.MetalTreeUI;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.tree.DefaultTreeCellRenderer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: what a theme puts on a tree or a table from outside (Burp does it to every extension) never moves, cuts or hides a row.
 * In V_16.15 to V_16.22 a fixed row height of 20 pixels left the lanes of the branch tree behind and made it unreadable.
 */
class V1623ForeignThemeTest {
    /** Everything a theme can do to a tree that must change nothing. */
    private static final Map<String, Consumer<ThemedTree>> TREE = new LinkedHashMap<>();
    private static final Map<String, Consumer<JTable>> TABLE = new LinkedHashMap<>();

    static {
        for (int h : new int[] {-1, 0, 1, 16, 20, 60}) {
            TREE.put("row height " + h, t -> t.setRowHeight(h));
            TREE.put("installed row height " + h, t -> LookAndFeel.installProperty(t, "rowHeight", h));
        }
        TREE.put("another delegate", t -> t.setUI(new BasicTreeUI()));
        TREE.put("another delegate without indentation", t -> t.setUI(new BasicTreeUI() {
            @Override
            protected int getRowX(int row, int depth) {
                return 0;
            }
        }));
        TREE.put("the delegate of Metal", t -> t.setUI(new MetalTreeUI()));
        TREE.put("no indentation", t -> {
            if (t.getUI() instanceof BasicTreeUI u) {
                u.setLeftChildIndent(0);
                u.setRightChildIndent(0);
            }
        });
        TREE.put("other arrows", t -> {
            if (t.getUI() instanceof BasicTreeUI u) {
                u.setExpandedIcon(UIManager.getIcon("Tree.expandedIcon"));
                u.setCollapsedIcon(null);
            }
        });
        TREE.put("another renderer", t -> t.setCellRenderer(new DefaultTreeCellRenderer()));
        TREE.put("no renderer", t -> t.setCellRenderer(null));
        TREE.put("another font", t -> t.setFont(new Font(Font.SERIF, Font.BOLD, 31)));
        TREE.put("a large model", t -> t.setLargeModel(true));
        TREE.put("lines", t -> t.putClientProperty("JTree.lineStyle", "Horizontal"));
        TREE.put("updateUI", ThemedTree::updateUI);
        TREE.put("updateComponentTreeUI", SwingUtilities::updateComponentTreeUI);

        for (int h : new int[] {1, 16, 20, 60}) {
            TABLE.put("row height " + h, t -> t.setRowHeight(h));
            TABLE.put("height of the first row " + h, t -> {
                if (t.getRowCount() > 0) {
                    t.setRowHeight(0, h);
                }
            });
        }
        TABLE.put("a grid", t -> t.setShowGrid(true));
        TABLE.put("no grid", t -> t.setShowGrid(false));
        TABLE.put("lines between columns", t -> t.setShowVerticalLines(true));
        TABLE.put("space between cells", t -> t.setIntercellSpacing(new Dimension(6, 6)));
        TABLE.put("another delegate", t -> t.setUI(new BasicTableUI()));
        TABLE.put("another renderer", t -> t.setDefaultRenderer(Object.class, new DefaultTableCellRenderer()));
        TABLE.put("another font", t -> t.setFont(new Font(Font.SERIF, Font.BOLD, 31)));
        TABLE.put("updateUI", JTable::updateUI);
        TABLE.put("updateComponentTreeUI", SwingUtilities::updateComponentTreeUI);
    }

    /** Where every row is: one line for each, so a difference can be read. */
    private static String rows(ThemedTree t) {
        StringBuilder l = new StringBuilder();
        for (int r = 0; r < t.getRowCount(); r++) {
            Rectangle b = t.getRowBounds(r);
            l.append(r).append(' ').append(t.getPathForRow(r).getLastPathComponent()).append(": ").append(b.x).append(',').append(b.y).append(' ')
                    .append(b.width).append('x').append(b.height).append('\n');
        }
        return l.toString();
    }

    /** Rows follow each other without a hole or an overlap, start where the lanes think they do, and are as high as their kind says. */
    private static void sound(ThemedTree t, String at) {
        Theme th = Theme.of(t.getBackground(), t.getForeground());
        BranchColorPainter look = BranchColorPainter.of(t);
        int y = t.getInsets().top;
        for (int r = 0; r < t.getRowCount(); r++) {
            Node n = (Node) t.getPathForRow(r).getLastPathComponent();
            Rectangle b = t.getRowBounds(r);
            assertEquals(y, b.y, at + ", row " + r);
            assertEquals(TreeColumns.nodeX(t, n.getLevel()), b.x, at + ", row " + r);
            assertEquals(look.height(th, n), b.height, at + ", row " + r);
            assertTrue(b.height - look.gap(th, n) >= t.getFontMetrics(th.boldFont).getHeight(), at + ": the letters fit, row " + r);
            y += b.height;
        }
    }

    private static int[] picture(Component c) {
        BufferedImage img = new BufferedImage(Math.max(1, c.getWidth()), Math.max(1, c.getHeight()), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        c.paint(g);
        g.dispose();
        return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
    }

    /** The three trees there are: the page, the filter beside a table, and the one to pick a branch in. */
    private static List<ThemedTree> trees(TreeSite s) {
        List<ThemedTree> l = new ArrayList<>();
        BranchTree page = new BranchTree(s.e);
        TreeColumns.enable(page.tree);
        ((ThemedTree) page.tree).setFits(true);
        BranchTree filter = new BranchTree(s.e);
        filter.filterLook(false);
        BranchTree all = new BranchTree(s.e);
        all.filterLook(true);
        BranchTree pick = BranchTree.forPicking(s.e, Map.of());
        for (BranchTree b : List.of(page, filter, all, pick)) {
            ThemedTree t = (ThemedTree) b.tree;
            t.setBackground(Color.WHITE);
            t.setForeground(new Color(30, 30, 30));
            b.rebuild(false);
            for (int r = 0; r < t.getRowCount(); r++) {
                t.expandRow(r);
            }
            t.setSize(900, 100);
            t.remeasure();          // as after every change of its width
            size(t);
            l.add(t);
        }
        return l;
    }

    private static void size(ThemedTree t) {
        t.setSize(900, t.getPreferredSize().height);
        t.doLayout();
    }

    @Test
    void nothingATreeIsGivenFromOutsideMovesARow() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                for (ThemedTree t : trees(s)) {
                    String was = rows(t);
                    int[] looked = picture(t);
                    assertTrue(t.getRowCount() > 8);
                    sound(t, "at first");
                    for (Map.Entry<String, Consumer<ThemedTree>> e : TREE.entrySet()) {
                        for (int again = 0; again < 2; again++) {
                            e.getValue().accept(t);
                            size(t);
                            assertEquals(was, rows(t), e.getKey());
                            assertTrue(Arrays.equals(looked, picture(t)), e.getKey() + ": looks the same");
                        }
                    }
                }
            });
        }
    }

    @Test
    void inAnyOrderAndAgainAndAgain() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                List<ThemedTree> trees = trees(s);
                List<String> names = new ArrayList<>(TREE.keySet());
                for (long seed = 1; seed <= 40; seed++) {
                    Random r = new Random(seed);
                    ThemedTree t = trees.get((int) seed % trees.size());
                    String was = rows(t);
                    int[] looked = picture(t);
                    StringBuilder did = new StringBuilder("seed " + seed);
                    for (int i = 0; i < 12; i++) {
                        String n = names.get(r.nextInt(names.size()));
                        did.append(", ").append(n);
                        TREE.get(n).accept(t);
                        if (r.nextInt(4) == 0) {
                            t.remeasure();
                        }
                    }
                    size(t);
                    assertEquals(was, rows(t), did.toString());
                    sound(t, did.toString());
                    assertTrue(Arrays.equals(looked, picture(t)), did + ": looks the same");
                }
            });
        }
    }

    @Test
    void theArrowStillOpensAndTheRowIsStillPicked() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "a click asks the toolkit for the menu key");
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                for (ThemedTree t : trees(s)) {
                    TREE.get("row height 20").accept(t);
                    TREE.get("another delegate").accept(t);
                    TREE.get("no indentation").accept(t);
                    size(t);
                    for (int r = 1; r < t.getRowCount(); r++) {
                        Node n = (Node) t.getPathForRow(r).getLastPathComponent();
                        Rectangle b = t.getRowBounds(r);
                        int mid = b.y + b.height - 6;
                        click(t, b.x + 6, mid);
                        assertEquals(r, t.getLeadSelectionRow(), "a click on the name picks " + n.label);
                        if (n.isLeaf()) {
                            continue;
                        }
                        boolean open = t.isExpanded(r);
                        int arrow = b.x - BranchColorPainter.of(t).arrowBack(Theme.of(t.getBackground(), t.getForeground()));
                        click(t, arrow, mid);
                        assertEquals(!open, t.isExpanded(r), "the arrow of " + n.label);
                        click(t, arrow, mid);
                        assertEquals(open, t.isExpanded(r), "and back, " + n.label);
                    }
                }
            });
        }
    }

    private static long clock = 1_000_000;

    private static void click(Component c, int x, int y) {
        clock += 5_000;             // never a double click
        for (int id : new int[] {MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
            c.dispatchEvent(new MouseEvent(c, id, clock, id == MouseEvent.MOUSE_PRESSED ? MouseEvent.BUTTON1_DOWN_MASK : 0, x, y, 1, false, MouseEvent.BUTTON1));
        }
    }

    /** A real change of theme: other colours and letters, the same rules. */
    @Test
    void everyLookAndFeelLaysTheRowsOutByTheSameRules() throws Exception {
        LookAndFeel was = UIManager.getLookAndFeel();
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                try {
                    List<ThemedTree> trees = trees(s);
                    for (String laf : List.of("com.formdev.flatlaf.FlatDarkLaf", "com.formdev.flatlaf.FlatLightLaf", "javax.swing.plaf.nimbus.NimbusLookAndFeel",
                            "javax.swing.plaf.metal.MetalLookAndFeel", "com.formdev.flatlaf.FlatDarkLaf")) {
                        UIManager.setLookAndFeel(laf);
                        UIManager.put("Tree.rowHeight", 20);
                        UIManager.put("Tree.leftChildIndent", 0);
                        UIManager.put("Tree.rightChildIndent", 0);
                        for (ThemedTree t : trees) {
                            SwingUtilities.updateComponentTreeUI(t);
                            t.setRowHeight(20);
                            size(t);
                            sound(t, laf);
                            picture(t);
                        }
                    }
                } finally {
                    for (String k : List.of("Tree.rowHeight", "Tree.leftChildIndent", "Tree.rightChildIndent")) {
                        UIManager.put(k, null);
                    }
                    UIManager.setLookAndFeel(was);
                }
            });
        }
    }

    private static void find(Component c, List<Component> out) {
        if (c instanceof ThemedTable || c instanceof ThemedTree) {
            out.add(c);
        }
        if (c instanceof Container k) {
            for (Component x : k.getComponents()) {
                find(x, out);
            }
        }
    }

    private static String state(ThemedTable t) {
        StringBuilder b = new StringBuilder(t.getRowHeight() + "/" + t.getShowHorizontalLines() + t.getShowVerticalLines() + t.getIntercellSpacing());
        for (int r = 0; r < t.getRowCount(); r++) {
            b.append(' ').append(t.getRowHeight(r));
        }
        return b.toString();
    }

    @Test
    void everyTableOfEveryPageKeepsItsRowsAndLines(@TempDir Path dir) throws Exception {
        Prefs prefs = Prefs.memory();
        Engine e = new Engine(UiSmokeTest.BRIDGE, prefs, null);
        e.open(new themythofcrawl.app.MemoryStorage());
        themythofcrawl.core.Config c = e.config().copy();
        c.captureEnabled = true;
        c.confirmNewApis = false;
        e.applyConfig(c);
        for (int i = 0; i < 12; i++) {
            e.setDestination("Toppage > " + (i % 3 == 0 ? "Orders" : "Users > Detail"));
            ApiGroup g = e.process(UiSmokeTest.msg("GET", "/api/v1/thing" + i), "Proxy", true, e.activeBranch().id());
            g.addTag("OK");
        }
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), "v1623");
        ws.setRoot(dir);
        TreeSite.onEdt(() -> {
            MainPanel ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "v1623");
            try {
                ui.tick(true);
                List<Component> all = new ArrayList<>();
                find(ui.root(), all);
                List<ThemedTable> tables = all.stream().filter(ThemedTable.class::isInstance).map(ThemedTable.class::cast).toList();
                assertTrue(tables.size() >= 8, "tables on the pages: " + tables.size());
                for (ThemedTable t : tables) {
                    String name = t.getAccessibleContext().getAccessibleName() + " " + t.getModel().getClass().getSimpleName();
                    String was = state(t);
                    for (Map.Entry<String, Consumer<JTable>> x : TABLE.entrySet()) {
                        x.getValue().accept(t);
                        assertEquals(was, state(t), name + ": " + x.getKey());
                    }
                }
                for (Component x : all) {
                    if (x instanceof ThemedTree t) {
                        String was = rows(t);
                        for (Map.Entry<String, Consumer<ThemedTree>> y : TREE.entrySet()) {
                            y.getValue().accept(t);
                            assertEquals(was, rows(t), y.getKey());
                        }
                    }
                }
            } finally {
                ui.dispose();
                e.close();
            }
        });
    }

    /** A row that was made higher stays higher when the theme is applied again. */
    @Test
    void rowsThatAreHigherThanOthersStayHigher() throws Exception {
        TreeSite.onEdt(() -> {
            ThemedTable t = new ThemedTable(new javax.swing.table.DefaultTableModel(5, 2));
            Ui.style(t);
            t.rowHeight(30);
            t.rowHeight(2, 64);
            String was = state(t);
            for (int again = 0; again < 3; again++) {
                for (Consumer<JTable> x : TABLE.values()) {
                    x.accept(t);
                }
                assertEquals(was, state(t));
            }
            t.rowHeight(34);
            assertEquals(34, t.getRowHeight(2), "the extension itself starts again");
        });
    }

    /** What a theme may call is never what the extension calls: otherwise nobody can tell them apart. */
    @Test
    void theExtensionSaysItsOwnMeasuresInItsOwnWay() throws IOException {
        Pattern bad = Pattern.compile("\\bsetRowHeight\\(|\\bsetShowGrid\\(|\\bsetShowHorizontalLines\\(|\\bsetShowVerticalLines\\(|\\bsetIntercellSpacing\\("
                + "|new J(Table|Tree)\\(|BasicTreeUI|(Left|Right)ChildIndent");
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java") && !f.endsWith("kit/ThemedTable.java") && !f.endsWith("kit/ThemedTree.java")).toList()) {
                int n = 0;
                for (String line : Files.readString(p, StandardCharsets.UTF_8).split("\n")) {
                    n++;
                    if (bad.matcher(line).find()) {
                        found.add(p.getFileName() + ":" + n + " " + line.trim());
                    }
                }
            }
        }
        assertEquals(List.of(), found);
    }
}
