package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;

/** V_16.24 "Ghim lên đầu": the pins are in the order the user chose, and always stand for the branch they were put on. */
@ExtendWith(NoHiddenErrors.class)
class V1624PinTest {
    private static final String CART = "Cửa hàng > Giỏ hàng", PAY = CART + " > Thanh toán", ORDER = "Cửa hàng > Đơn hàng", USER = "Quản trị > Người dùng";

    private static Engine shop(V1621BranchUndoTest.Open w) {
        int i = 0;
        for (String b : List.of(CART, PAY, ORDER, USER, "Quản trị")) {
            V1621BranchUndoTest.api(w.e(), b, "/api/n" + i++);
        }
        return w.e();
    }

    @Test
    void theOrderIsTheOneTheUserChose() {
        try (V1621BranchUndoTest.Open w = V1621BranchUndoTest.open(new MemoryStorage())) {
            BranchPins p = shop(w).pins();
            assertTrue(p.pin(CART) && p.pin(USER) && p.pin(ORDER));
            assertFalse(p.pin(" cửa hàng>GIỎ HÀNG "), "the same branch, written another way");
            assertFalse(p.pin(" ") || p.pin(null) || p.unpin(PAY) || p.move(PAY, null));
            assertEquals(List.of(CART, USER, ORDER), p.all());
            assertTrue(p.move(ORDER, CART));
            assertEquals(List.of(ORDER, CART, USER), p.all());
            assertTrue(p.move(ORDER, null));
            assertEquals(List.of(CART, USER, ORDER), p.all());
            assertFalse(p.move(ORDER, null) || p.move(CART, CART) || p.move(CART, USER) || p.move(CART, "Không có"), "nothing would change");
            assertTrue(p.move(CART, ORDER));
            assertEquals(List.of(USER, CART, ORDER), p.all());
            assertTrue(p.unpin("cửa hàng > giỏ hàng"));
            assertEquals(List.of(USER, ORDER), p.all());
            IntStream.range(0, 300).forEach(i -> p.pin("N" + i));
            assertEquals(200, p.all().size(), "a list nobody can read is no help");
        }
    }

    @Test
    void theyAreThereAfterARestartAndGoneInANewProject() {
        MemoryStorage st = new MemoryStorage();
        try (V1621BranchUndoTest.Open w = V1621BranchUndoTest.open(st)) {
            Engine e = shop(w);
            assertNull(Json.parseObject(e.stateJson()).get("pins"), "a workspace without pins is written as before");
            e.pins().pin(USER);
            e.pins().pin(CART);
            e.flush();
            e.open(new MemoryStorage());
            assertEquals(List.of(), e.pins().all(), "the pins of another project");
            e.open(st);
            assertEquals(List.of(USER, CART), e.pins().all());
            e.clearAll();
            assertEquals(List.of(), e.pins().all());
        }
    }

    @Test
    void twoBranchesThatBecomeOneHaveOnePin() {
        try (V1621BranchUndoTest.Open w = V1621BranchUndoTest.open(new MemoryStorage())) {
            Engine e = shop(w);
            List.of(PAY, ORDER, USER, CART).forEach(e.pins()::pin);
            BranchEdits.Done d = e.edits().rename(CART, ORDER);
            assertTrue(d.merged);
            assertEquals(List.of(ORDER + " > Thanh toán", ORDER, USER), e.pins().all());
            assertTrue(e.edits().undo(d));
            assertEquals(List.of(PAY, ORDER, USER, CART), e.pins().all());
        }
    }

    @Test
    void whatWasPinnedMeanwhileStays() {
        try (V1621BranchUndoTest.Open w = V1621BranchUndoTest.open(new MemoryStorage())) {
            Engine e = shop(w);
            List.of(CART, ORDER).forEach(e.pins()::pin);
            BranchEdits.Done d = e.edits().rename(CART, "Khác > Giỏ");
            e.pins().pin("Khác > Giỏ > Thanh toán");
            e.pins().unpin(ORDER);
            assertTrue(e.edits().undo(d));
            assertEquals(List.of(CART, PAY), e.pins().all());

            d = e.edits().delete(CART, true);
            assertEquals(List.of(), e.pins().all(), "nothing to go to");
            e.pins().pin(USER);
            assertTrue(e.edits().undo(d));
            assertEquals(List.of(CART, PAY, USER), e.pins().all());
        }
    }

    /** Many edits in any order, each taken back at some time: the pins are the ones a plain list of names would have. */
    @Test
    void theyFollowWhateverHappensToTheBranch() {
        for (int seed = 0; seed < 60; seed++) {
            Random r = new Random(seed);
            try (V1621BranchUndoTest.Open w = V1621BranchUndoTest.open(new MemoryStorage())) {
                Engine e = shop(w);
                List<String> want = new ArrayList<>();
                List<BranchEdits.Done> done = new ArrayList<>();
                List<List<String>> were = new ArrayList<>();
                int fresh = 0;
                for (int step = 0; step < 30; step++) {
                    List<String> every = new ArrayList<>(e.knownPaths());
                    String b = every.get(r.nextInt(every.size())), at = "seed " + seed + " step " + step + " " + b;
                    switch (r.nextInt(6)) {
                        case 0, 1 -> {
                            if (e.pins().pin(b)) {
                                want.add(b);
                                done.clear();
                                were.clear();
                            }
                        }
                        case 2 -> {
                            if (e.pins().unpin(b)) {
                                want.removeIf(p -> Hierarchy.same(p, b));
                                done.clear();
                                were.clear();
                            }
                        }
                        case 3 -> {
                            were.add(List.copyOf(want));
                            String to = (r.nextBoolean() ? "" : "Mới > ") + "Tên " + fresh++;
                            done.add(e.edits().rename(b, to));
                            want.replaceAll(p -> Hierarchy.matchesPrefix(p, b) ? Hierarchy.replacePrefix(p, b, to) : p);
                        }
                        case 4 -> {
                            if (every.size() > 3) {
                                were.add(List.copyOf(want));
                                done.add(e.edits().delete(b, r.nextBoolean()));
                                want.removeIf(p -> Hierarchy.matchesPrefix(p, b));
                            }
                        }
                        default -> {
                            if (!done.isEmpty()) {
                                assertTrue(e.edits().undo(done.remove(done.size() - 1)), at);
                                want.clear();
                                want.addAll(were.remove(were.size() - 1));
                            }
                        }
                    }
                    assertEquals(want, e.pins().all(), at);
                    if (e.knownPaths().isEmpty()) {
                        break;
                    }
                }
            }
        }
    }
}
