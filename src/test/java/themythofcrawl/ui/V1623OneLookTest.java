package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import javax.swing.Icon;
import javax.swing.JTable;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.BranchColors;
import themythofcrawl.core.IconStyle;
import themythofcrawl.core.TreeSpacing;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/** V_16.23: rows, headings, icons and words look the same on every page, and one place says how. */
class V1623OneLookTest {
    @AfterEach
    void usual() throws Exception {
        TreeSite.onEdt(() -> {
            RowSize.keeper(null);
            RowSize.use(TreeSpacing.NORMAL.size);
            Icons.style(IconStyle.LINE);
            HeadPaint.style(BranchColors.Style.RAIL_TINT);
        });
    }

    // =================================================================== one height of rows
    private static List<ThemedTable> tables(Component c, List<ThemedTable> out) {
        if (c instanceof ThemedTable t) {
            out.add(t);
        }
        if (c instanceof Container k) {
            for (Component x : k.getComponents()) {
                tables(x, out);
            }
        }
        return out;
    }

    @Test
    void everyTableOfEveryPageHasRowsOfTheSameHeightNowAndAfterAChange(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            List<ThemedTable> all = tables(ui.root(), new ArrayList<>());
            assertTrue(all.size() >= 12, "tables found: " + all.size());
            for (TreeSpacing p : new TreeSpacing[] {TreeSpacing.NORMAL, TreeSpacing.WIDE, TreeSpacing.COMPACT}) {
                ui.update(c -> c.treeSpacing = p.name());
                assertEquals(Theme.current().scaled(p.size.row()), RowSize.row());
                List<String> other = new ArrayList<>();
                for (ThemedTable t : all) {
                    if (t.getRowHeight() != RowSize.row() && !"Xem trước file".equals(t.getAccessibleContext().getAccessibleName())) {      // the file as Excel shows it
                        other.add(t.getAccessibleContext().getAccessibleName() + " " + t.getRowHeight() + " in " + t.getParent().getParent().getClass() + " " + (t.getColumnCount() > 0 ? t.getColumnName(0) : ""));
                    }
                }
                assertEquals(List.of(), other, p + ", " + RowSize.row());
                assertEquals(RowSize.row(), ui.treeTab.side.tree.tree.getRowBounds(1).height, "the list of branches");
            }
        });
    }

    @Test
    void aTableThatIsMadeLaterHasTheHeightOfThatMoment() throws Exception {
        TreeSite.onEdt(() -> {
            RowSize.use(TreeSpacing.WIDE.size);
            ThemedTable t = new ThemedTable(new javax.swing.table.DefaultTableModel(3, 2));
            RowSize.follow(t);
            assertEquals(Theme.current().scaled(TreeSpacing.WIDE.size.row()), t.getRowHeight());
            RowSize.use(TreeSpacing.COMPACT.size);
            assertEquals(Theme.current().scaled(TreeSpacing.COMPACT.size.row()), t.getRowHeight());
        });
    }

    @Test
    void whatIsTriedOutIsSeenAtOnceAndSavedOnceWhenItRests() throws Exception {
        List<TreeSpacing.Size> saved = new ArrayList<>();
        TreeSite.onEdt(() -> {
            RowSize.use(TreeSpacing.NORMAL.size);
            RowSize.keeper((s, wheel) -> saved.add(s));
            ThemedTable t = new ThemedTable(new javax.swing.table.DefaultTableModel(3, 2));
            RowSize.follow(t);
            for (int row = 33; row <= 40; row++) {
                RowSize.attempt(new TreeSpacing.Size(row, 24, 8), false);
                assertEquals(Theme.current().scaled(row), t.getRowHeight());
            }
            assertEquals(List.of(), saved, "nothing is written while the knob moves");
            RowSize.use(TreeSpacing.NORMAL.size);            // the page is refreshed every second
            assertEquals(Theme.current().scaled(40), t.getRowHeight(), "a refresh does not take it back");
            assertEquals(40, RowSize.shown(TreeSpacing.NORMAL.size).row());
        });
        long until = System.currentTimeMillis() + 5_000;
        while (saved.isEmpty() && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }
        TreeSite.onEdt(() -> {
            assertEquals(List.of(new TreeSpacing.Size(40, 24, 8)), saved);
            RowSize.keep();
            assertEquals(1, saved.size(), "and only once");
        });
    }

    @Test
    void theWheelStaysWithinTheLimitsAndLeavesOtherThingsAlone() throws Exception {
        TreeSite.onEdt(() -> {
            RowSize.use(TreeSpacing.NORMAL.size);
            RowSize.keeper((s, wheel) -> { });
            ThemedTable t = new ThemedTable(new javax.swing.table.DefaultTableModel(3, 2));
            RowSize.follow(t);
            for (int i = 0; i < 40; i++) {
                assertTrue(RowSize.turn(t, -1));
            }
            assertEquals(Theme.current().scaled(46), t.getRowHeight());
            for (int i = 0; i < 40; i++) {
                assertTrue(RowSize.turn(t, 1));
            }
            assertEquals(Theme.current().scaled(24), t.getRowHeight());
            assertFalse(RowSize.turn(new javax.swing.JTextArea(), 1), "words scroll as always");
            RowSize.keep();
        });
    }

    @Test
    void theWheelOverTheListIsSavedInTheWorkspace(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            int was = e.config().treeSize().row(), indent = e.config().treeSize().indent(), gap = e.config().treeSize().gap();
            assertTrue(RowSize.turn(ui.treeTab.side.tree.tree, -1));
            assertEquals(was, e.config().treeSize().row(), "not yet");
            for (BranchTree t : List.of(ui.treeTab.side.tree, ui.treeTab.tree, ui.api.side.tree)) {
                assertEquals(Theme.current().scaled(was + 2), t.tree.getRowBounds(t.tree.getRowCount() - 1).height, "each of them at once");
            }
            RowSize.keep();
            assertEquals(new TreeSpacing.Size(was + 2, indent, gap), e.config().treeSize());
            assertEquals(Theme.current().scaled(was + 2), ui.treeTab.side.tree.tree.getRowBounds(1).height);
        });
    }

    // =================================================================== headings
    @Test
    void theHeadingOfABranchHasTheSameGroundAndStripInTheTreeAndInATable() throws Exception {
        try (TreeSite s = new TreeSite().shop()) {
            TreeSite.onEdt(() -> {
                s.page();
                for (BranchColors.Style how : BranchColors.Style.values()) {
                    s.set(c -> c.treeColorStyle = how.name());
                    HeadPaint.style(how);
                    s.bt.rebuild(false);
                    s.size();
                    BufferedImage img = s.paint();
                    Theme th = s.th();
                    int seen = 0;
                    for (int r = 0; r < s.tree.getRowCount(); r++) {
                        if (s.node(r).kind != Node.Kind.FOLDER) {
                            continue;
                        }
                        seen++;
                        Theme.Token tone = s.bt.look().iconToken(th, s.node(r).branch());
                        Rectangle b = s.tree.getRowBounds(r);
                        int gap = s.bt.look().gap(th, s.node(r)), high = b.height;
                        BufferedImage row = new BufferedImage(img.getWidth(), high, BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = row.createGraphics();
                        HeadPaint.table(g, th, new HeadPaint.Head("", "", "", "", th.slate, tone, null, false, false), 0, row.getWidth(), row.getWidth(), high, gap, r == 0);
                        g.dispose();
                        int y = gap + (high - gap) / 2;
                        assertEquals(hex(s.ground(img, r)), hex(row.getRGB(row.getWidth() - 3, y)), how + ": the ground of " + s.node(r).branch());
                        assertEquals(hex(s.strip(img, r)), hex(row.getRGB(1, y)), how + ": the strip of " + s.node(r).branch());
                    }
                    assertTrue(seen >= 5, "headings: " + seen);
                }
            });
        }
    }

    private static String hex(int rgb) {
        return Integer.toHexString(rgb & 0xffffff);
    }

    // =================================================================== icons
    @Test
    void everyKindOfBranchHasALineIconInsideItsField() throws Exception {
        TreeSite.onEdt(() -> {
            TreeSet<String> drawn = new TreeSet<>(Glyphs.all());
            for (NodeTypeCatalog.NodeType nt : new NodeTypeCatalog().all()) {
                assertTrue(drawn.contains(nt.iconKind()), "no picture for " + nt.iconKind());
            }
            assertTrue(drawn.size() >= 42, "pictures: " + drawn.size());
            for (String kind : drawn) {
                Rectangle2D b = Glyphs.LINE.createStrokedShape(Glyphs.of(kind)).getBounds2D();
                assertTrue(b.getMinX() >= 0 && b.getMinY() >= 0 && b.getMaxX() <= 16 && b.getMaxY() <= 16, kind + " leaves the field: " + b);
                assertTrue(Math.max(b.getWidth(), b.getHeight()) >= 10, kind + " is too small: " + b);
                assertTrue(Math.abs(b.getCenterX() - 8) <= 1.6 && Math.abs(b.getCenterY() - 8) <= 1.6, kind + " is not in the middle: " + b);
            }
            assertEquals(Glyphs.of("folder"), Glyphs.of("something new"), "what nobody knows is a folder");
        });
    }

    @Test
    void theThreeStylesAreDrawnAndAllOfThemInsideTheRow() throws Exception {
        TreeSite.onEdt(() -> {
            Theme th = Theme.current();
            NodeTypeCatalog.NodeType nt = new NodeTypeCatalog().all().get(0);
            List<BufferedImage> pictures = new ArrayList<>();
            for (IconStyle how : IconStyle.values()) {
                Icons.style(how);
                Icon i = Icons.nodeIcon(nt, th, 16);
                assertTrue(i.getIconHeight() <= th.scaled(24), how + " is " + i.getIconHeight() + " high");
                BufferedImage img = new BufferedImage(Math.max(1, i.getIconWidth()), i.getIconHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = img.createGraphics();
                i.paintIcon(null, g, 0, 0);
                g.dispose();
                int dots = 0;
                for (int x = 0; x < img.getWidth(); x++) {
                    for (int y = 0; y < img.getHeight(); y++) {
                        dots += img.getRGB(x, y) >>> 24 != 0 ? 1 : 0;
                    }
                }
                assertTrue(dots > 20, how + " draws something");
                pictures.add(img);
                assertNotNull(Icons.kindIcon(nt, th, 16));
                assertTrue(Icons.kindIcon(nt, th, 16).getIconWidth() <= th.scaled(24), "where a kind is picked its name stands beside the picture: " + how);
            }
            assertNotEquals(pictures.get(0).getWidth(), pictures.get(2).getWidth(), "words need more room");
        });
    }

    // =================================================================== the popover "Hiển thị"
    @Test
    void theKnobOfASliderGoesWhereOneClicksAndTheKeysWork() throws Exception {
        TreeSite.onEdt(() -> {
            themythofcrawl.ui.kit.Slide s = new themythofcrawl.ui.kit.Slide("Cao mỗi dòng", 24, 46, 32);
            s.setSize(s.getPreferredSize());
            s.doLayout();
            for (int at : new int[] {2, s.getWidth() / 2, s.getWidth() - 3}) {
                for (int id : new int[] {java.awt.event.MouseEvent.MOUSE_PRESSED, java.awt.event.MouseEvent.MOUSE_RELEASED}) {
                    s.dispatchEvent(new java.awt.event.MouseEvent(s, id, 1, java.awt.event.InputEvent.BUTTON1_DOWN_MASK, at, s.getHeight() / 2, 1, false, java.awt.event.MouseEvent.BUTTON1));
                }
                int want = Math.round(24 + 22f * at / s.getWidth());
                assertTrue(Math.abs(s.getValue() - want) <= 1, "at " + at + " it says " + s.getValue() + ", not " + want);
            }
        });
    }

    @Test
    void everythingInThePopoverIsSavedAndShownAgain(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            LookPanel p = new LookPanel(ui);
            assertEquals(1, p.ready.selectedIndex(), "usual");
            p.ready.setSelectedIndex(2, true);
            RowSize.keep();
            assertEquals(TreeSpacing.WIDE.size, e.config().treeSize());
            assertEquals(TreeSpacing.WIDE.name(), e.config().treeSpacing);
            p.row.setValue(31);
            assertEquals(-1, p.ready.selectedIndex(), "none of the three fits any more");
            RowSize.keep();
            assertEquals(31, e.config().treeSize().row());
            assertEquals(TreeSpacing.WIDE.size.indent(), e.config().treeSize().indent());
            p.icons.setSelectedIndex(IconStyle.WORD.ordinal(), true);
            p.others.setSelectedIndex(1, true);
            p.statics.setSelectedIndex(1, true);
            assertEquals("WORD", e.config().treeIcons);
            assertEquals(IconStyle.WORD, Icons.style());
            assertEquals("NONE", e.config().treeWorkMode);
            assertFalse(e.config().treeStatics);
            LookPanel q = new LookPanel(ui);
            assertEquals(31, q.row.getValue());
            assertEquals(2, q.icons.selectedIndex());
            assertEquals(1, q.others.selectedIndex());
            assertEquals(1, q.statics.selectedIndex());
        });
    }

    /** "Chưa gửi" was black in the tree and grey in the tables: the pages ask the theme now, nobody decides alone. */
    @Test
    void wordsWithNothingToSayAreGreyOnEveryPage(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Theme t = Theme.current();
            assertEquals(t.muted, t.words(t.neutral));
            assertEquals(t.danger.text(), t.words(t.danger));
            themythofcrawl.model.ApiGroup g = e.groups().stream().filter(x -> x.results().stream().allMatch(r -> r.status() == null)).findFirst().orElseThrow();
            assertEquals(t.muted, t.words(ApiCells.ink(t, g)));
        });
        try (var all = java.nio.file.Files.walk(Path.of("src/main/java/themythofcrawl/ui"))) {
            List<String> own = all.filter(p -> p.toString().endsWith(".java") && !p.endsWith("Theme.java")).filter(p -> {
                try {
                    return java.util.regex.Pattern.compile("== t[h]?\\.neutral \\? t[h]?\\.muted").matcher(java.nio.file.Files.readString(p)).find();
                } catch (java.io.IOException x) {
                    throw new java.io.UncheckedIOException(x);
                }
            }).map(p -> p.getFileName().toString()).toList();
            assertEquals(List.of(), own, "Theme.words says it");
        }
    }

    // =================================================================== the same branch on both pages
    @Test
    void theChosenBranchAndWhatIsOpenFollowFromPageToPage(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ui.showView(MainPanel.VIEW_BRANCH);
            ui.treeTab.look(List.of("Trang chủ"), false);
            ui.showView(MainPanel.VIEW_API);
            assertEquals(List.of("Trang chủ"), ui.api.branches());
            assertFalse(ui.api.head.deep());
            JTable t = ui.api.table;
            assertEquals(e.groups().stream().filter(g -> g.branch().equals("Trang chủ")).count(), t.getRowCount());
            ui.api.look(List.of(V1615MenuTest.LONG), true);
            ui.showView(MainPanel.VIEW_BRANCH);
            assertEquals(1, ui.treeTab.side.chosen().size());
            assertTrue(ui.treeTab.head.deep());
            ui.treeTab.look(List.of(), true);
            ui.showView(MainPanel.VIEW_API);
            assertEquals(List.of(), ui.api.branches());
            assertEquals(e.groups().size(), t.getRowCount());
        });
    }

    @Test
    void whatIsPickedOnAPageThatIsNotShownIsNeverSentOrDeleted(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ui.showView(MainPanel.VIEW_API);
            ui.api.look(List.of(), true);
            ui.api.table.setRowSelectionInterval(0, 1);
            ui.useSource(ui.api.table);
            assertEquals(2, ui.scope().groups().size());
            ui.showView(MainPanel.VIEW_BRANCH);
            ui.treeTab.look(List.of(), true);
            ui.treeTab.tree.tree.clearSelection();
            ui.useSource(ui.treeTab.tree);
            assertEquals(List.of(), ui.scope().groups(), "two APIs are picked on the other page, and nothing on this one");
        });
    }
}
