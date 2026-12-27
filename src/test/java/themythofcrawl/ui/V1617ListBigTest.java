package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.excel.TargetList;
import themythofcrawl.project.ApiList;

/** V_16.17: the page "Danh sách API" with a big project. */
class V1617ListBigTest {
    @TempDir
    Path dir;

    /** 3,000 rows, five accounts: a filter, a search or another view within 200 ms on the EDT. */
    @Test
    @Speed
    void aBigListAnswersAtOnce() throws Exception {
        try (ListWorld w = new ListWorld().large(dir, 3000, 5)) {
            var x = themythofcrawl.excel.ListFile.open(w.file, null);
            TargetList t = x.plan(x.guess, null).list().loadedAt(System.currentTimeMillis());
            w.act(() -> w.page().use(t, "Đã nạp", null));
            w.read();
            assertEquals(3000, (int) ListWorld.get(() -> w.page().table.shown().rows()));
            long worst = 0;
            StringBuilder says = new StringBuilder();
            for (int k = 0; k < 3; k++) {
                worst = 0;
                says.setLength(0);
                for (ApiList.View v : ApiList.View.values()) {
                    worst = Math.max(worst, time(says, "view " + v.label, () -> w.page().view(v)));
                    for (ApiList.Chip c : ListWorld.get(() -> w.page().table.shown().chips())) {
                        worst = Math.max(worst, time(says, c.label(), () -> w.page().chips.get(c.id()).doClick(0)));
                    }
                    worst = Math.max(worst, time(says, "all", () -> w.page().open()));
                }
                worst = Math.max(worst, time(says, "search", () -> {
                    w.page().search.setText("kho-don-gia");
                    w.page().fill();
                }));
                worst = Math.max(worst, time(says, "all", () -> w.page().open()));
            }
            System.out.println("3000 x 5:" + says);
            assertTrue(worst < 200 * Integer.getInteger("tmoc.slow", 2), "took " + worst + " ms:" + says);
        }
    }

    private static long time(StringBuilder says, String what, Runnable r) throws Exception {
        long t0 = System.nanoTime();
        FakeTracking.edt(r);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        says.append(' ').append(what).append(' ').append(ms);
        return ms;
    }
}
