package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import javax.swing.JButton;
import javax.swing.text.JTextComponent;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.core.BranchSearch;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;

/** V_16.15 (M): one picker for every branch: it says the whole path, warns before it makes a branch, and a move can be taken back. */
class V1615BranchPickerTest {
    private static final String LONG = V1615MenuTest.LONG;

    private static void withUi(Path dir, V1615MenuTest.Body body) throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless(), "cần màn hình");
        V1615MenuTest.withUi(dir, body);
    }

    private static <T extends Component> List<T> all(Container in, Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Component c : in.getComponents()) {
            if (type.isInstance(c)) {
                out.add(type.cast(c));
            }
            if (c instanceof Container k) {
                out.addAll(all(k, type));
            }
        }
        return out;
    }

    private static String said(BranchPicker p, String name) {
        return all(p.frame.content, JTextComponent.class).stream().filter(c -> name.equals(c.getName())).findFirst().orElseThrow().getText();
    }

    private static BranchPicker open(MainPanel ui, List<ApiGroup> gs, List<BranchPicker.Pick> got) {
        BranchPicker p = new BranchPicker(ui, BranchPicker.move(ui, gs), got::add);
        p.frame.dialog.pack();
        p.frame.fit();
        return p;
    }

    private static ApiGroup in(Engine e, String branch) {
        return e.groups().stream().filter(g -> Hierarchy.same(g.branch(), branch)).findFirst().orElseThrow();
    }

    /** The name of a branch is the part that must be read: at any width all its letters are there. */
    /** On a small screen the preview below the list scrolled the search field away with every key. */
    @Test
    void aNewPreviewDoesNotScrollTheDialog() {
        themythofcrawl.ui.kit.WrappedText t = themythofcrawl.ui.kit.WrappedText.body("a", 300);
        for (int i = 0; i < 2; i++) {      // the second time: after the look was changed
            assertEquals(javax.swing.text.DefaultCaret.NEVER_UPDATE, ((javax.swing.text.DefaultCaret) t.getCaret()).getUpdatePolicy());
            t.updateUI();
        }
    }

    @Test
    void aNameIsNeverCutAtAnyWidth() {
        FontMetrics fm = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics().getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        for (String name : List.of(V1615MenuTest.LEAF, "A", "Khôngcókhoảngtrắngnàotrongtênnàycảđâunhé", "button \"Đặt hàng và thanh toán ngay bây giờ\"", "a  b   c")) {
            for (int w = 1; w <= 900; w += 7) {
                StringBuilder all = new StringBuilder();
                for (int[] l : BranchPicker.lines(name, fm, w)) {
                    String part = name.substring(l[0], l[1]);
                    assertTrue(part.length() == 1 || fm.stringWidth(part.stripTrailing()) <= w, "\"" + part + "\" at " + w);
                    all.append(part);
                }
                assertEquals(name, all.toString());
            }
        }
        assertEquals(1, BranchPicker.lines(V1615MenuTest.LEAF, fm, 900).size());
    }

    @Test
    void itOpensWhereTheApiIsAndThatBranchCanNotBePicked(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            List<BranchPicker.Pick> got = new ArrayList<>();
            BranchPicker p = open(ui, List.of(in(e, LONG)), got);
            assertEquals(LONG, p.target());
            assertFalse(p.ok.isEnabled());
            assertTrue(said(p, "head").startsWith("Đang ở đây"), said(p, "head"));
            p.choose();
            assertTrue(got.isEmpty(), "Enter does nothing here");

            p.tree.selectBranchPath("Trang chủ");
            assertTrue(p.ok.isEnabled());
            assertEquals("Trang chủ", said(p, "path"));
            assertEquals("Nhánh này đang có " + e.groups().stream().filter(g -> g.branch().equals("Trang chủ")).count() + " API.", said(p, "note"));

            p.search.setText("the quoc te");
            assertFalse(p.ok.isEnabled(), "found, but it is there already");
            p.search.setText("trang chu");
            assertEquals("Trang chủ", p.target());
            p.choose();
            assertEquals(List.of(new BranchPicker.Pick("Trang chủ", null)), got);
            assertFalse(p.frame.dialog.isDisplayable());
            assertEquals("Trang chủ", ui.pickedBranches.peekFirst());
        });
    }

    /** Only branches, every one that is known, and every part of a chain of branches with nothing of their own. */
    @Test
    void theTreeHasEveryBranchAndNothingElse(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            e.config().treeChains = true;
            BranchPicker p = open(ui, List.of(in(e, "Trang chủ")), new ArrayList<>());
            Set<String> shown = new TreeSet<>();
            for (int r = 0; r < p.tree.tree.getRowCount(); r++) {
                Node n = (Node) p.tree.tree.getPathForRow(r).getLastPathComponent();
                assertEquals(Node.Kind.FOLDER, n.kind);
                p.tree.tree.setSelectionRow(r);
                shown.addAll(Hierarchy.levels(p.tree.selectedBranch()));
            }
            assertEquals(new TreeSet<>(e.knownPaths()), shown);
            for (String b : e.knownPaths()) {
                p.tree.selectBranchPath(b);
                assertEquals(b, p.target(), "every level can be picked");
            }
        });
    }

    @Test
    void aBranchThatIsNotThereIsSaidBeforeItIsMade(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            List<BranchPicker.Pick> got = new ArrayList<>();
            BranchPicker p = open(ui, List.of(in(e, "Trang chủ")), got);
            int before = e.knownPaths().size();
            p.search.setText("khongco");
            assertNull(p.target());
            assertFalse(p.ok.isEnabled(), "a word that is found nowhere makes no branch");
            p.search.setText("Trang chủ > Khu mới > Tin nóng");
            assertEquals("Trang chủ > Khu mới > Tin nóng", p.target());
            assertEquals("Chưa có. Sẽ tạo 2 nhánh mới: Khu mới, Tin nóng", said(p, "head"));

            p.search.setText("");
            p.tree.selectBranchPath(Hierarchy.parent(LONG));
            p.newRow(true);
            assertFalse(p.ok.isEnabled());
            p.newName.setText(" > ");
            assertNull(p.target());
            p.newName.setText("menu \"The quoc te phat hanh o nuoc ngoai\"");
            assertTrue(said(p, "head").startsWith("Chưa có. Sẽ tạo 1 nhánh mới"), said(p, "head"));
            assertTrue(all(p.frame.content, JButton.class).stream().anyMatch(b -> "alike".equals(b.getName()) && LONG.equals(b.getToolTipText())), "the one it looks like");
            p.newName.setText(Hierarchy.leaf(LONG));
            assertTrue(said(p, "head").startsWith("Sẽ nằm ở"), "it exists: nothing new");
            p.newName.setText("Kho hàng");
            p.newType.setSelectedItem(e.nodeTypes().all().stream().filter(t -> t.id().equals("button")).findFirst().orElseThrow());
            assertEquals(before, e.knownPaths().size(), "nothing was made yet");
            p.choose();
            assertEquals(List.of(new BranchPicker.Pick(Hierarchy.parent(LONG) + " > Kho hàng", "button")), got);
        });
    }

    @Test
    void aMoveIsTakenBackFromTheMessage(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            ApiGroup a = in(e, LONG);
            ApiGroup there = in(e, "Trang chủ");
            ui.moveDialog(List.of(a, there));
            BranchPicker p = new BranchPicker(ui, BranchPicker.move(ui, List.of(a, there)), x -> { });
            assertTrue(p.ok.getText().contains("2 API"));
            assertEquals(LONG, p.target(), "from two branches: both can be picked");
            assertTrue(p.ok.isEnabled());

            Set<String> known = new TreeSet<>(e.knownPaths());
            ui.moveViaDragDrop(List.of(a, there), "Trang chủ");
            assertEquals("Trang chủ", a.branch());
            assertTrue(ui.toastPane.lastMessage().contains("Đã chuyển 1 API sang Trang chủ"), ui.toastPane.lastMessage());
            ui.toastPane.triggerAction();
            assertEquals(LONG, a.branch());
            assertEquals("Trang chủ", there.branch(), "it was there before");
            assertEquals(known, new TreeSet<>(e.knownPaths()));

            ui.moveViaDragDrop(List.of(a), "Kho > Kệ 1");
            assertTrue(ui.toastPane.lastMessage().contains("đã tạo 2 nhánh mới"), ui.toastPane.lastMessage());
            ui.toastPane.triggerMore();
            ui.moveViaDragDrop(List.of(a), "Kho > Kệ 1");
            assertTrue(ui.toastPane.lastMessage().contains("đã ở Kệ 1 từ trước"), ui.toastPane.lastMessage());
            DialogFrame.closeFor(ui);
        });
    }

    @Test
    void whatIsFoundIsShownWithItsWholeName(@TempDir Path dir) throws Exception {
        withUi(dir, (ui, e) -> {
            BranchPicker p = open(ui, List.of(in(e, "Trang chủ")), new ArrayList<>());
            p.search.setText("the quoc te");
            assertEquals(LONG, p.hits.get(0).path());
            int last = Integer.MAX_VALUE;
            for (int w : new int[] {120, 200, 320, 640, 900}) {
                p.list.setSize(w, 400);
                @SuppressWarnings("unchecked")
                Component row = ((javax.swing.ListCellRenderer<BranchSearch.Hit>) p.list.getCellRenderer()).getListCellRendererComponent(p.list, p.hits.get(0), 0, true, false);
                int h = row.getPreferredSize().height;
                assertTrue(h <= last, "narrower is never lower: " + w);
                last = h;
                row.setSize(w, h);
                row.paint(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).createGraphics());
            }
        });
    }
}
