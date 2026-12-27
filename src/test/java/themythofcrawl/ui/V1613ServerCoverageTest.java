package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.server.ServerItem;

/** V_16.13 (V1): which Excel rows the round has: the same answer as asking row by row, without stopping Burp. */
class V1613ServerCoverageTest {
    private static List<ServerItem> items(int n, Random r) {
        List<ServerItem> out = new ArrayList<>();
        String[] m = {"GET", "POST", "PUT", "DELETE"};
        for (int i = 0; i < n; i++) {
            int k = r.nextInt(n);
            out.add(ServerItem.from(V117ServerTest.line("s" + i, "100", m[k % 4], "https://shop.example.test/api/v1/muc" + k % 700 + "/"
                    + r.nextInt(9999) + (k % 3 == 0 ? "/ct?trang=" + k : ""), 200, "an", i % 3 == 0 ? "" : "Home -> Mục " + k % 40, 1)));
        }
        return out;
    }

    private static TargetList excel(int n) {
        List<TargetEntry> l = new ArrayList<>();
        String[] m = {"GET", "POST", "PUT", "DELETE"};
        for (int i = 0; i < n; i++) {
            l.add(new TargetEntry(i + 1, List.of(m[i % 4]), "/api/v1/muc" + i + "/{id}" + (i % 3 == 0 ? "/ct" : ""), "Mục " + i % 40, i + 2));
        }
        return new TargetList(l, "mau.xlsx", "API", List.of());
    }

    /** The way of V_16.12, kept here to compare with. */
    private static boolean rowByRow(Engine e, List<ServerItem> items, TargetEntry t) {
        for (ServerItem i : items) {
            TargetEntry m = e.targetMatch(i.method(), i.pathWithQuery(), i.host());
            if (m != null && m.rowNo() == t.rowNo()) {
                return true;
            }
        }
        return false;
    }

    @Test
    void sameAnswerAsRowByRow(@TempDir Path dir) throws Exception {
        try (FakeTracking s = new FakeTracking().open(dir, "100")) {
            for (int seed = 0; seed < 12; seed++) {
                List<ServerItem> it = items(120, new Random(seed));
                TargetList t = excel(60);
                s.engine.setTargets(t);
                Set<Integer> want = new HashSet<>();
                for (TargetEntry e : t.entries()) {
                    if (rowByRow(s.engine, it, e)) {
                        want.add(e.rowNo());
                    }
                }
                assertEquals(want, ServerFacts.covered(it, s.engine), "seed " + seed);
                assertFalse(want.isEmpty());
            }
        }
    }

    @Test
    @Speed
    void aBigRoundDoesNotStopBurp(@TempDir Path dir) throws Exception {
        try (FakeTracking s = new FakeTracking().open(dir, "100")) {
            s.engine.setTargets(excel(500));
            List<ServerItem> it = items(2000, new Random(7));
            FakeTracking.edt(() -> s.ui.tracking.loadItems(it));
            FakeTracking.edt(() -> ServerFacts.of(ServerFacts.from(s.ui)));  // classes loaded
            long[] ms = new long[3];
            FakeTracking.edt(() -> {
                long t0 = System.nanoTime();
                ServerFacts.covered(it, s.engine);
                ms[0] = (System.nanoTime() - t0) / 1_000_000;
                t0 = System.nanoTime();
                s.ui.server.reload();
                ms[2] = (System.nanoTime() - t0) / 1_000_000;
            });
            settled(s);
            assertEquals(2000, s.ui.server.facts().lines);
            FakeTracking.edt(() -> {
                long t0 = System.nanoTime();
                s.ui.server.tab(ServerPage.Tab.LIST);
                ms[1] = (System.nanoTime() - t0) / 1_000_000;
            });
            System.out.println("2,000 x 500: covered " + ms[0] + " ms, whole page " + ms[1] + " ms, asked for on the EDT " + ms[2] + " ms");
            assertTrue(ms[0] < 500, ms[0] + " ms");
            assertTrue(ms[1] < 500, ms[1] + " ms");
            assertTrue(ms[2] < 200, ms[2] + " ms");
        }
    }

    @Test
    void aHiddenPageCountsNothing(@TempDir Path dir) throws Exception {
        try (FakeTracking s = new FakeTracking().open(dir, "100")) {
            s.engine.setTargets(excel(50));
            FakeTracking.edt(() -> s.ui.tracking.loadItems(items(50, new Random(1))));
            assertTrue(s.ui.server.isStale(), "nobody looks at it: nothing was counted");
            assertEquals(0, s.ui.server.rows());
            for (int i = 0; i < 50 && s.ui.server.isStale(); i++) {      // the project is still being read when the page counts for the first time
                Thread.sleep(20);
                FakeTracking.edt(s.ui.server::reload);
                settled(s);
            }
            assertFalse(s.ui.server.isStale());
            FakeTracking.edt(() -> s.ui.server.tab(ServerPage.Tab.LIST));
            assertEquals(50, s.ui.server.rows());
        }
    }

    private static void settled(FakeTracking s) throws Exception {
        boolean[] idle = new boolean[1];
        for (int i = 0; i < 500 && !idle[0]; i++) {
            Thread.sleep(10);
            FakeTracking.edt(() -> idle[0] = s.ui.server.idle());
        }
        assertTrue(idle[0]);
    }
}
