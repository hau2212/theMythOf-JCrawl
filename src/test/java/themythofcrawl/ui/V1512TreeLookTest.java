package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.BranchColors;
import themythofcrawl.ui.theme.Theme;

/** V_15.12 tree: Excel on its own column, quiet branch rows, the colour of a branch across the whole row and still readable. */
class V1512TreeLookTest {

    @Test
    void theColumnsAreThoseOfTheTable() {
        List<TreeColumns.Col> cols = Arrays.asList(TreeColumns.Col.values());
        assertEquals(List.of("API", "STT", "Method", "Đường dẫn", "Mã", "Độ dài", "Từng vai trò", "Đánh giá"), cols.stream().map(c -> c.title).toList());
        assertEquals(cols.indexOf(TreeColumns.Col.TREE) + 1, cols.indexOf(TreeColumns.Col.EXCEL));
        assertTrue(TreeColumns.PREF_KEY.endsWith("v1623"), "old saved widths must not land on the wrong columns");
        Theme t = Theme.of(Color.WHITE, Color.BLACK);
        assertTrue(TreeColumns.start(t, TreeColumns.Col.ROLES) > TreeColumns.start(t, TreeColumns.Col.EXCEL));
    }

    @Test
    void theHeadingIsTintedAndItsWordsAreReadable() {
        assertTrue(BranchColorPainter.HEAD_TINT > 0.05, "visible, not the old near-invisible tint");
        Theme light = Theme.of(Color.WHITE, Color.BLACK);
        Theme dark = Theme.of(new Color(30, 31, 34), new Color(220, 220, 220));
        for (Theme th : List.of(light, dark)) {
            for (String key : BranchColors.PALETTE) {
                Color band = head(th, BranchColorPainter.token(th, key, 1).base());
                double c = Theme.contrast(th.fg, band);
                assertTrue(c >= 4.5, key + " heading: text contrast " + c);
                assertTrue(Theme.contrast(Theme.ensureContrast(th.muted, band, 4.5, !th.dark), band) >= 4.5, key + ": the way to the branch");
                assertNotEquals(band, th.bg);
            }
            for (int lv = 1; lv <= 4; lv++) {
                assertTrue(Theme.contrast(th.fg, head(th, th.level(lv).base())) >= 4.5, "level " + lv);
            }
        }
    }

    private static Color head(Theme th, Color cluster) {
        return Theme.mix(Theme.mix(th.bg, th.fg, 0.07), cluster, BranchColorPainter.HEAD_TINT * 1.5);
    }
}
