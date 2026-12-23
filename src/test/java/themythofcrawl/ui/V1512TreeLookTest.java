package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.BranchColors;
import themythofcrawl.ui.theme.Theme;

/** V_15.12 tree: Excel on its own column, quiet branch rows, branch colour across the whole row and still readable. */
class V1512TreeLookTest {

    @Test
    void excelColumnSitsBetweenLengthAndRoles() {
        List<TreeColumns.Col> cols = Arrays.asList(TreeColumns.Col.values());
        assertEquals(cols.indexOf(TreeColumns.Col.LENGTH) + 1, cols.indexOf(TreeColumns.Col.EXCEL));
        assertEquals(cols.indexOf(TreeColumns.Col.EXCEL) + 1, cols.indexOf(TreeColumns.Col.ROLES));
        assertTrue(TreeColumns.PREF_KEY.endsWith("v1512"), "old saved widths must not land on the wrong columns");
        Theme t = Theme.of(Color.WHITE, Color.BLACK);
        assertTrue(TreeColumns.start(t, TreeColumns.Col.ROLES) > TreeColumns.start(t, TreeColumns.Col.EXCEL));
    }

    @Test
    void branchRowCountsAreOneQuietLine() {
        Node.FolderMeta m = new Node.FolderMeta("Orders", "C1", "5 API", "2/2 gọi được", "5 chờ", "1 đã xóa");
        assertEquals("5 API · 5 chờ · 1 đã xóa · 2/2 gọi được", TreeRenderer.folderTail(m, true));
        assertEquals("5 API · 5 chờ · 1 đã xóa", TreeRenderer.folderTail(m, false));
        assertEquals("3 API", TreeRenderer.folderTail(new Node.FolderMeta("x", "C1", "3 API", "-", null, ""), true));
    }

    @Test
    void bandIsStrongOnTheClusterLighterBelowAndKeepsTextReadable() {
        assertTrue(BranchColorPainter.BRANCH_ROW > BranchColorPainter.SUB_BRANCH_ROW);
        // V_16.15: API rows are white, the third tint is for branches deeper in a cluster
        assertTrue(BranchColorPainter.SUB_BRANCH_ROW > BranchColorPainter.DEEP_ROW);
        assertTrue(BranchColorPainter.DEEP_ROW > 0.05, "visible, not the old near-invisible tint");
        assertEquals("Vạch dọc và tô ngang dòng nhánh", BranchColors.Style.RAIL_TINT.label);
        Theme light = Theme.of(Color.WHITE, Color.BLACK);
        Theme dark = Theme.of(new Color(30, 31, 34), new Color(220, 220, 220));
        for (Theme th : List.of(light, dark)) {
            for (String key : BranchColors.PALETTE) {
                Color band = Theme.mix(th.bg, BranchColorPainter.token(th, key, 1).base(), BranchColorPainter.BRANCH_ROW);
                double c = Theme.contrast(th.fg, band);
                assertTrue(c >= 4.5, key + " branch row: text contrast " + c);
                Color lane = Theme.mix(th.bg, BranchColorPainter.token(th, key, 1).base(), BranchColorPainter.SOFT_LANE);
                assertNotEquals(band, lane, "the lane is visible next to the band");
            }
            for (int lv = 1; lv <= 4; lv++) {
                Color band = Theme.mix(th.bg, th.level(lv).base(), BranchColorPainter.BRANCH_ROW);
                assertTrue(Theme.contrast(th.fg, band) >= 4.5, "level " + lv);
            }
        }
    }
}
