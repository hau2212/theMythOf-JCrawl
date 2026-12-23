package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.carry.TwoMachines.Side;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.FolderSteps;

/** V_16.13 (P3): whatever happens during or after a merge, no work is lost. */
class V1613MergeSafetyTest {
    @AfterEach
    void noStep() {
        FolderSteps.at(null);
    }

    static void copy(Path from, Path to) {
        try (var s = Files.walk(from)) {
            for (Path p : s.toList()) {
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(t);
                } else {
                    Files.copy(p, t);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The computer stops at any moment of a merge: the next start has all of the workspace as before, or all of it merged. */
    @Test
    void stoppedAtEachStep(@TempDir Path tmp) throws Exception {
        Random r = new Random(77);
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            TwoMachines.work(p, r, 30);
            Path cd = TwoMachines.carry(p, tmp, "con");
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                TwoMachines.work(c, r, 40);
                TwoMachines.work(p, r, 10);
                Map<Integer, Map<String, String>> before = TwoMachines.seen(p.e);
                Map<String, String> treeBefore = TwoMachines.tree(p.e);
                List<Path> cut = new ArrayList<>();
                try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve", false)) {
                    FolderSteps.at(() -> {
                        Path x = tmp.resolve("ngat/" + cut.size());
                        copy(p.dir, x);
                        cut.add(x);
                    });
                    p.merge(back);
                    FolderSteps.at(null);
                    assertTrue(cut.size() > 20, "steps " + cut.size());
                    Path done = tmp.resolve("ngat/xong");
                    copy(p.dir, done);
                    cut.add(done);
                    Map<Integer, Map<String, String>> after = TwoMachines.seen(p.e);
                    Map<String, String> treeAfter = TwoMachines.tree(p.e);
                    int merged = 0;
                    for (Path x : cut) {
                        try (Side s = new Side(x, TwoMachines.PC)) {
                            boolean all = x.equals(done);
                            merged += all ? 1 : 0;
                            TwoMachines.same(all ? after : before, TwoMachines.seen(s.e), "stopped at " + x.getFileName());
                            TwoMachines.same(all ? treeAfter : treeBefore, TwoMachines.tree(s.e), "stopped at " + x.getFileName());
                            assertEquals(!all, s.e.openNotes().stream().anyMatch(n -> n.contains("Lần gộp trước bị ngắt")));
                            assertEquals(all ? 1 : 0, Clones.children(x).get(0).merged().size());
                            assertNull(s.e.saveHold());
                        }
                        // and once more: nothing is said the second time, and the same file can be merged now
                        try (Side s = new Side(x, TwoMachines.PC)) {
                            assertFalse(s.e.openNotes().stream().anyMatch(n -> n.contains("Lần gộp trước bị ngắt")));
                            if (!x.equals(done) && Integer.parseInt(x.getFileName().toString()) % 9 == 0) {
                                s.merge(back);
                                TwoMachines.same(after, TwoMachines.seen(s.e), "merged after stop");
                            }
                        }
                    }
                    assertEquals(1, merged);
                }
            }
        }
    }

    /** The disk refuses in the middle: the merge says so, the workspace is as before and still open. */
    @Test
    void theDiskRefuses(@TempDir Path tmp) {
        Random r = new Random(78);
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            TwoMachines.work(p, r, 20);
            try (Side c = new Side(TwoMachines.carry(p, tmp, "con"), TwoMachines.LAPTOP)) {
                TwoMachines.work(c, r, 25);
                Map<Integer, Map<String, String>> before = TwoMachines.seen(p.e);
                p.e.flush();
                Map<String, String> files = TwoMachines.files(p.dir);
                try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve", false)) {
                    for (int stop : new int[] {1, 2, 5, 9}) {
                        AtomicInteger n = new AtomicInteger();
                        FolderSteps.at(() -> {
                            if (n.incrementAndGet() == stop) {
                                throw new UncheckedIOException(new IOException("ổ đĩa đầy"));
                            }
                        });
                        assertThrows(RuntimeException.class, () -> p.merge(back));
                        FolderSteps.at(null);
                        TwoMachines.same(before, TwoMachines.seen(p.e), "refused at " + stop);
                        TwoMachines.same(files, TwoMachines.files(p.dir), "refused at " + stop);
                        TwoMachines.sound(p);
                        assertTrue(Clones.children(p.dir).get(0).merged().isEmpty());
                    }
                    p.merge(back);
                    TwoMachines.same(TwoMachines.seen(c.e), TwoMachines.seen(p.e), "merged at last");
                }
            }
        }
    }

    /** "Hoàn tác" after more work: what the merge brought goes, what was done since stays. */
    @Test
    void undoKeepsLaterWork(@TempDir Path tmp) {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.e.setDestination("Kho");
            ApiGroup a = p.get("/api/a");
            ApiGroup b = p.get("/api/b");
            ApiGroup x = p.get("/api/x");
            int ag = a.gid();
            int bg = b.gid();
            int xg = x.gid();
            try (Side c = new Side(TwoMachines.carry(p, tmp, "con"), TwoMachines.LAPTOP)) {
                c.e.setApiTag(List.of(c.e.group(ag)), "BUG", true);
                c.e.setApiTag(List.of(c.e.group(bg)), "BUG", true);
                c.e.remove(List.of(c.e.group(xg)), "");
                int n1 = c.get("/api/moi-1").gid();
                int n2 = c.get("/api/moi-2").gid();
                try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve", false)) {
                    p.merge(back);
                }
                assertNull(p.e.group(xg));
                p.send(p.e.group(ag), 403);                  // worked on after the merge
                p.e.setApiTag(List.of(p.e.group(n1)), "CHECK", true);
                int later = p.get("/api/sau-khi-gop").gid();
                Clones.Undone u = p.undo();
                assertEquals(List.of(ag, n1), u.kept().stream().sorted().toList());
                assertEquals(403, p.e.group(ag).results().get(0).status(), "the result sent after the merge stays");
                assertFalse(p.e.group(bg).tags().contains("BUG"), "not touched since: as before the merge");
                assertNotNull(p.e.group(xg), "deleted there: back again");
                assertNotNull(p.e.group(n1), "brought by the merge, tagged since: stays");
                assertNull(p.e.group(n2), "brought by the merge, not touched: goes");
                assertNotNull(p.e.group(later));
                TwoMachines.sound(p);
                assertNull(Clones.last(p.dir), "the undo itself is not offered for undo");
                assertTrue(Clones.children(p.dir).get(0).merged().isEmpty(), "the file can be merged again");
            }
        }
    }

    /** Random work after a merge, then undo: sound, and every API touched since the merge is there. */
    @Test
    void undoAfterRandomWork(@TempDir Path tmp) {
        for (int seed = 0; seed < 8; seed++) {
            Random r = new Random(900 + seed);
            Path d = tmp.resolve("lan" + seed);
            try (Side p = new Side(d.resolve("cha"), TwoMachines.PC)) {
                TwoMachines.work(p, r, 25);
                try (Side c = new Side(TwoMachines.carry(p, d, "con"), TwoMachines.LAPTOP)) {
                    TwoMachines.work(c, r, 25);
                    try (Pack.Opened back = TwoMachines.giveBack(c, d, "ve", false)) {
                        if (back == null) {
                            continue;
                        }
                        p.merge(back);
                    }
                    Map<Integer, Map<String, String>> merged = TwoMachines.seen(p.e);
                    TwoMachines.work(p, r, 15, false);
                    Map<Integer, Map<String, String>> now = TwoMachines.seen(p.e);
                    p.undo();
                    Map<Integer, Map<String, String>> got = TwoMachines.seen(p.e);
                    now.forEach((g, v) -> {
                        if (!v.equals(merged.get(g))) {
                            Map<String, String> want = new java.util.LinkedHashMap<>(v);
                            Map<String, String> has = got.get(g);
                            assertNotNull(has, "worked on after the merge: " + g);
                            for (String k : List.of("api", "msg", "goc", "vai USER")) {
                                if (!want.get(k).equals(merged.getOrDefault(g, Map.of()).get(k))) {
                                    assertEquals(want.get(k), has.get(k), g + " " + k);
                                }
                            }
                        }
                    });
                    TwoMachines.sound(p);
                }
            }
        }
    }

    /** A return that needs one that never came is refused with what to do. */
    @Test
    void aMissingReturnIsAskedFor(@TempDir Path tmp) {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.get("/api/a");
            try (Side c = new Side(TwoMachines.carry(p, tmp, "con"), TwoMachines.LAPTOP)) {
                c.get("/api/b");
                Pack.Opened first = TwoMachines.giveBack(c, tmp, "ve1", false);
                c.get("/api/c");
                Pack.Opened second = TwoMachines.giveBack(c, tmp, "ve2", false);
                RuntimeException no = assertThrows(RuntimeException.class, () -> p.merge(second));
                assertTrue(String.valueOf(no.getCause() == null ? no : no.getCause()).contains("Thiếu file trả về lần 1"), no.toString());
                assertEquals(1, p.e.groups().size());
                Pack.Opened all = TwoMachines.giveBack(c, tmp, "ve3", true);
                p.merge(all);                                // "Gửi lại tất cả" needs none of the others
                assertEquals(3, p.e.groups().size());
                first.close();
                second.close();
                all.close();
                assertNull(TwoMachines.giveBack(c, tmp, "ve4", false), "nothing new");
            }
        }
    }

    /** A new child is brought while the older one still has work. */
    @Test
    void workOfAnOlderChildGoesIntoTheNewOne(@TempDir Path tmp) {
        for (int seed = 0; seed < 6; seed++) {
            Random r = new Random(700 + seed);
            Path d = tmp.resolve("lan" + seed);
            try (Side p = new Side(d.resolve("cha"), TwoMachines.PC)) {
                TwoMachines.work(p, r, 20);
                Path old = TwoMachines.carry(p, d, "con1");
                Map<Integer, Map<String, String>> split = TwoMachines.seen(p.e);
                TwoMachines.work(p, r, 12, false);
                Map<Integer, Map<String, String>> main = TwoMachines.seen(p.e);
                Map<Integer, Map<String, String>> theirs;
                try (Side c = new Side(old, TwoMachines.LAPTOP)) {
                    TwoMachines.work(c, r, 12, false);
                    theirs = TwoMachines.seen(c.e);
                }
                Path fresh = TwoMachines.carry(p, d, "con2");
                assertFalse(fresh.equals(old));
                assertEquals(List.of(old), Clones.older(List.of(old, fresh, p.dir), Clones.parent(fresh).workspaceId(), Clones.parent(fresh).cloneId()));
                Clones.Outcome o = Clones.mergeOlder(fresh, old, TwoMachines.LAPTOP, null);
                try (Side c = new Side(fresh, TwoMachines.LAPTOP)) {
                    ThreeWay.check(split, split, identity(split), main, theirs, o.result().gids, TwoMachines.seen(c.e), false);
                    TwoMachines.sound(c);
                    try (Pack.Opened back = TwoMachines.giveBack(c, d, "ve", false)) {
                        if (back != null) {
                            p.merge(back);
                            TwoMachines.same(TwoMachines.seen(c.e), TwoMachines.seen(p.e), "back at the parent");
                        }
                    }
                }
            }
        }
    }

    private static Map<Integer, Integer> identity(Map<Integer, ?> m) {
        Map<Integer, Integer> i = new java.util.TreeMap<>();
        m.keySet().forEach(k -> i.put(k, k));
        return i;
    }

    /** Two workspaces with no common past: nothing of either is lost, nothing is deleted. */
    @Test
    void twoWorkspacesWithNoCommonPast(@TempDir Path tmp) {
        for (int seed = 0; seed < 8; seed++) {
            Random r = new Random(500 + seed);
            Path d = tmp.resolve("lan" + seed);
            try (Side a = new Side(d.resolve("a"), TwoMachines.PC); Side b = new Side(d.resolve("b"), TwoMachines.LAPTOP)) {
                TwoMachines.work(a, r, 40, false);
                TwoMachines.work(b, r, 40, false);
                Map<Integer, Map<String, String>> main = TwoMachines.seen(a.e);
                Map<String, String> tree = TwoMachines.tree(a.e);
                Map<Integer, Map<String, String>> other = TwoMachines.seen(b.e);
                b.e.flush();
                Map<String, String> filesB = TwoMachines.files(b.dir);
                Clones.Source src = new Clones.Source(b.dir, "Laptop", TwoMachines.LAPTOP.id());
                Clones.Outcome dry = a.e.whileStill(() -> Clones.mergeOther(a.dir, src, null, false, TwoMachines.PC, a.e.lineUp()));
                TwoMachines.same(main, TwoMachines.seen(a.e), "only looked");
                Clones.Outcome o = a.e.whileStill(() -> Clones.mergeOther(a.dir, src, q -> q.other() % 2 == 0 ? Merge.Take.OTHER : Merge.Take.MAIN, true,
                        TwoMachines.PC, a.e.lineUp()), a::reopen);
                assertEquals(dry.result().conflicts.size(), o.result().conflicts.size());
                assertTrue(o.result().delete.isEmpty());
                ThreeWay.check(Map.of(), Map.of(), Map.of(), main, other, o.result().gids, TwoMachines.seen(a.e), false);
                TwoMachines.sound(a);
                TwoMachines.same(filesB, TwoMachines.files(b.dir), "the other workspace is only read");
                assertTrue(a.undo().kept().isEmpty());
                TwoMachines.same(main, TwoMachines.seen(a.e), "undone");
                TwoMachines.same(tree, TwoMachines.tree(a.e), "undone");
            }
        }
    }

    /** Only the last three are kept to undo; each is a full way back. */
    @Test
    void severalMergesUndoneOneAfterTheOther(@TempDir Path tmp) {
        Random r = new Random(31);
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            TwoMachines.work(p, r, 20);
            try (Side c = new Side(TwoMachines.carry(p, tmp, "con"), TwoMachines.LAPTOP)) {
                List<Map<Integer, Map<String, String>>> states = new ArrayList<>();
                for (int i = 0; i < 5; i++) {
                    states.add(TwoMachines.seen(p.e));
                    c.get("/api/vong/" + (char) ('a' + i));
                    try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve" + i, false)) {
                        p.merge(back);
                    }
                }
                for (int i = 4; i >= 2; i--) {
                    p.undo();
                    TwoMachines.same(states.get(i), TwoMachines.seen(p.e), "back to " + i);
                }
                assertNull(p.undo());
                assertFalse(Files.exists(p.dir.resolve(FileStorage.STATE + ".tmp")));
            }
        }
    }
}
