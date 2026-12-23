package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import themythofcrawl.carry.TwoMachines.Side;

/** V_16.13 (P3): the work of a child comes back into its parent. */
class V1613ReturnToParentTest {
    /** -Dgop.luot=200 for a long run. */
    static IntStream seeds() {
        int from = Integer.getInteger("gop.tu", 1);
        return IntStream.range(from, from + Integer.getInteger("gop.luot", 12));
    }

    /** Only the child worked: afterwards the parent is what the child is. Undone, it is what it was. */
    @ParameterizedTest
    @MethodSource("seeds")
    void onlyTheChildWorked(int seed, @TempDir Path tmp) {
        Random r = new Random(seed);
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            TwoMachines.work(p, r, 40);
            Path cd = TwoMachines.carry(p, tmp, "con");
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                TwoMachines.same(TwoMachines.seen(p.e), TwoMachines.seen(c.e), "carried");
                TwoMachines.same(TwoMachines.tree(p.e), TwoMachines.tree(c.e), "carried tree");
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false), "nothing was done yet");
                TwoMachines.work(c, r, 60);
                themythofcrawl.app.Quiet.flush(p.e);
                Map<String, String> filesBefore = TwoMachines.files(p.dir);
                Map<Integer, Map<String, String>> before = TwoMachines.seen(p.e);
                Map<String, String> treeBefore = TwoMachines.tree(p.e);
                try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve1", false)) {
                    assertNotNull(back);
                    Clones.Outcome o = p.merge(back);
                    assertTrue(o.result().conflicts.isEmpty(), o.result().conflicts.toString());
                    assertTrue(o.result().kept.isEmpty());
                }
                TwoMachines.same(TwoMachines.seen(c.e), TwoMachines.seen(p.e), "merged");
                TwoMachines.same(TwoMachines.tree(c.e), TwoMachines.tree(p.e), "merged tree");
                assertNull(p.e.saveHold());
                assertFalse(p.e.openNotes().stream().anyMatch(n -> n.contains("Thiếu")), p.e.openNotes().toString());
                Clones.Undone u = p.undo();
                assertTrue(u.kept().isEmpty(), u.kept().toString());
                TwoMachines.same(before, TwoMachines.seen(p.e), "undone");
                TwoMachines.same(treeBefore, TwoMachines.tree(p.e), "undone tree");
                TwoMachines.same(filesBefore, p.undone, "to the last byte");
            }
        }
    }

    /**
     * Both worked, several times. Checked field by field against what each side shows, without the code of the merge: what one
     * side changed is there, what both changed is one of the two with the other in "Bản cũ", nobody's API is lost, the parent's
     * numbers stay.
     */
    @ParameterizedTest
    @MethodSource("seeds")
    void bothWorked(int seed, @TempDir Path tmp) {
        Random r = new Random(seed * 7919L);
        boolean names = seed % 2 == 0;
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            TwoMachines.work(p, r, 25, names);
            Path cd = TwoMachines.carry(p, tmp, "con");
            String id = Clones.parent(cd).cloneId();
            Map<Integer, Map<String, String>> mainWas = TwoMachines.seen(p.e);
            Map<Integer, Map<String, String>> otherWas = mainWas;
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                for (int round = 1; round <= 3; round++) {
                    Map<Integer, Integer> mapWas = Clones.child(p.dir, id).gids();
                    TwoMachines.work(p, r, 5 + r.nextInt(30), names);
                    TwoMachines.work(c, r, 5 + r.nextInt(30), names);
                    Map<Integer, Map<String, String>> main = TwoMachines.seen(p.e);
                    Map<Integer, Map<String, String>> other = TwoMachines.seen(c.e);
                    themythofcrawl.app.Quiet.flush(p.e);
                    Map<String, String> files = TwoMachines.files(p.dir);
                    Map<String, String> tree = TwoMachines.tree(p.e);
                    boolean all = r.nextInt(4) == 0;
                    Clones.Outcome o;
                    try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve" + round, all)) {
                        if (back == null) {
                            continue;
                        }
                        o = p.merge(back);
                        if (r.nextBoolean()) {               // regretted, and merged again
                            assertTrue(p.undo().kept().isEmpty());
                            TwoMachines.same(main, TwoMachines.seen(p.e), "undone");
                            TwoMachines.same(tree, TwoMachines.tree(p.e), "undone tree");
                            TwoMachines.same(files, p.undone, "undone, to the last byte");
                            assertEquals(round == 1 ? 0 : Clones.child(p.dir, id).merged().size(), Clones.child(p.dir, id).merged().size());
                            o = p.merge(back);
                        }
                        assertThrows(Clones.Already.class, () -> cause(() -> p.merge(back)));
                    }
                    Map<Integer, Map<String, String>> got = TwoMachines.seen(p.e);
                    ThreeWay.check(mainWas, otherWas, mapWas, main, other, o.result().gids, got, names);
                    TwoMachines.sound(p);
                    mainWas = got;
                    otherWas = other;
                }
            }
        }
    }

    private static void cause(Runnable r) throws Throwable {
        try {
            r.run();
        } catch (RuntimeException e) {
            throw e.getCause() == null ? e : e.getCause();
        }
    }

    /** Only the parent worked: a return with nothing new for it changes nothing. */
    @ParameterizedTest
    @ValueSource(ints = {21, 22, 23, 24})
    void onlyTheParentWorked(int seed, @TempDir Path tmp) {
        Random r = new Random(seed);
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            TwoMachines.work(p, r, 30);
            Path cd = TwoMachines.carry(p, tmp, "con");
            TwoMachines.work(p, r, 50);
            Map<Integer, Map<String, String>> before = TwoMachines.seen(p.e);
            Map<String, String> tree = TwoMachines.tree(p.e);
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                c.e.setDestination("Riêng của laptop");
                c.get("/api/chi-laptop");
                try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve", false)) {
                    Clones.Outcome o = p.merge(back);
                    assertEquals(1, o.result().added.size());
                    assertTrue(o.result().updated.isEmpty());
                    int gid = o.result().added.get(0).gid();
                    Map<Integer, Map<String, String>> now = TwoMachines.seen(p.e);
                    assertEquals("Riêng của laptop", now.remove(gid).get("nhanh"));
                    TwoMachines.same(before, now, "parent work kept");
                }
                p.undo();
                TwoMachines.same(before, TwoMachines.seen(p.e), "undone");
                TwoMachines.same(tree, TwoMachines.tree(p.e), "undone tree");
            }
        }
    }
}
