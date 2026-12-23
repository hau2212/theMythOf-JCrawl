package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.carry.TwoMachines.Side;
import themythofcrawl.core.Config;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleScopes;

/** V_16.13 (P3): the table of the plan, row by row, and everything outside the APIs. */
class V1613MergeTableTest {
    /** Split, work on both computers, return, look. */
    private static void run(Path tmp, Consumer<Side> start, Consumer<Side> onChild, Consumer<Side> onParent, Consumer<Side> look) {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            start.accept(p);
            try (Side c = new Side(TwoMachines.carry(p, tmp, "con"), TwoMachines.LAPTOP)) {
                onParent.accept(p);
                pause();                                     // the child works later: "newer" is the child
                onChild.accept(c);
                try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve", false)) {
                    p.merge(back);
                }
                TwoMachines.sound(p);
                look.accept(p);
            }
        }
    }

    private static void pause() {
        try {
            Thread.sleep(15);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiGroup api(Side s, String path) {
        return s.e.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElse(null);
    }

    private static void tag(Side s, String path, String tag) {
        s.e.setApiTag(List.of(api(s, path)), tag, true);
    }

    @Test
    void onlyTheChildChanged(@TempDir Path tmp) {
        run(tmp, p -> List.of("/api/a", "/api/b", "/api/c").forEach(p::get), c -> {
            tag(c, "/api/a", "BUG");
            c.send(api(c, "/api/a"), 403);
            c.e.remove(List.of(api(c, "/api/b")), "");
            c.get("/api/d");
        }, p -> { }, p -> {
            assertTrue(api(p, "/api/a").tags().contains("BUG"));
            assertEquals(403, api(p, "/api/a").results().get(0).status());
            assertNull(api(p, "/api/b"));
            assertNotNull(api(p, "/api/c"));
            assertNotNull(api(p, "/api/d"));
            assertTrue(p.e.groups().stream().allMatch(g -> g.mergeNotes().isEmpty()), "nothing to decide");
            assertTrue(api(p, "/api/d").machines().contains(TwoMachines.LAPTOP.id()));
            assertEquals("Laptop", p.e.machineName(TwoMachines.LAPTOP.id()));
            assertEquals(List.of(TwoMachines.PC.id()), List.copyOf(api(p, "/api/c").machines()));
        });
    }

    @Test
    void theSameChangeOnBothIsOne(@TempDir Path tmp) {
        run(tmp, p -> p.get("/api/a"), c -> tag(c, "/api/a", "BUG"), p -> tag(p, "/api/a", "BUG"), p -> {
            assertEquals(List.of("BUG"), api(p, "/api/a").tags().stream().filter("BUG"::equals).toList());
            assertTrue(api(p, "/api/a").mergeNotes().isEmpty());
        });
    }

    @Test
    void bothSentTheSameRoleTheNewerIsShownTheOtherIsKept(@TempDir Path tmp) {
        run(tmp, p -> p.get("/api/a"), c -> c.send(api(c, "/api/a"), 403), p -> p.send(api(p, "/api/a"), 200), p -> {
            ApiGroup a = api(p, "/api/a");
            assertEquals(403, a.results().get(0).status(), "sent later");
            assertTrue(a.versions().stream().anyMatch(v -> v.exchange().status() == 200 && "USER".equals(v.row())), "the other one is in Bản cũ");
            assertEquals(1, a.mergeNotes().size());
            assertTrue(a.mergeNotes().get(0).text().contains("USER"));
            assertEquals("Laptop", a.mergeNotes().get(0).from());
        });
    }

    @Test
    void deletedOnOneSideWorkedOnOnTheOtherStays(@TempDir Path tmp) {
        run(tmp, p -> List.of("/api/a", "/api/b").forEach(p::get), c -> {
            c.e.remove(List.of(api(c, "/api/a")), "");
            tag(c, "/api/b", "BUG");
        }, p -> {
            tag(p, "/api/a", "BUG");
            p.e.remove(List.of(api(p, "/api/b")), "");
        }, p -> {
            assertTrue(api(p, "/api/a").mergeNotes().get(0).text().contains("Laptop đã xóa API này"));
            assertTrue(api(p, "/api/b").mergeNotes().get(0).text().contains("Bản chính đã xóa API này"));
            assertEquals(2, api(p, "/api/b").gid(), "its old number, nobody else had it");
        });
    }

    /** The example of the plan: both captured on, so a number of the child is taken here. The parent's stays, the child's moves on. */
    @Test
    void newOnBothSidesKeepsTheParentsNumbers(@TempDir Path tmp) {
        run(tmp, p -> p.get("/api/a"), c -> {
            c.get("/api/cua-laptop-1");
            c.get("/api/chung");
            c.get("/api/cua-laptop-2");
        }, p -> {
            p.get("/api/cua-pc");
            p.get("/api/chung");
        }, p -> {
            assertEquals(2, api(p, "/api/cua-pc").gid());
            assertEquals(3, api(p, "/api/chung").gid(), "met on both: one API");
            assertEquals(1, p.e.groups().stream().filter(g -> g.path().equals("/api/chung")).count());
            assertEquals(4, api(p, "/api/cua-laptop-2").gid(), "nobody had 4 here: kept");
            assertEquals(5, api(p, "/api/cua-laptop-1").gid());
            assertTrue(api(p, "/api/cua-laptop-1").origResult().tabName().contains("G05:"), api(p, "/api/cua-laptop-1").origResult().tabName());
            assertEquals(6, p.get("/api/sau-khi-gop").gid());
        });
    }

    /** Renamed on the laptop while the parent went on in the old branch: one branch with the new name, not two. */
    @Test
    void aRenamedBranchTakesTheParentsNewWorkAlong(@TempDir Path tmp) {
        run(tmp, p -> {
            p.e.setDestination("Toppage > Khách");
            p.get("/api/a");
            p.e.setDestination("Toppage > Khách > Sửa");
            p.get("/api/b");
        }, c -> c.e.renamePrefix("Toppage > Khách", "Toppage > Khách hàng"), p -> {
            p.e.setDestination("Toppage > Khách > Xóa");
            p.get("/api/c");
        }, p -> {
            assertEquals("Toppage > Khách hàng", api(p, "/api/a").branch());
            assertEquals("Toppage > Khách hàng > Sửa", api(p, "/api/b").branch());
            assertEquals("Toppage > Khách hàng > Xóa", api(p, "/api/c").branch());
            assertFalse(p.e.knownPaths().contains("Toppage > Khách"), p.e.knownPaths().toString());
        });
    }

    @Test
    void coloursRulesGroupsAndPatterns(@TempDir Path tmp) {
        run(tmp, p -> {
            for (String b : List.of("A", "B", "C", "D")) {
                p.e.setDestination(b);
                p.get("/api/" + b.toLowerCase());
            }
            p.e.setBranchColor("A", "#111111");
            p.e.setBranchColor("B", "#222222");
        }, c -> {
            c.e.setBranchColor("A", "#aaaaaa");              // only here
            c.e.setBranchColor("C", "#cccccc");              // both
            c.e.setPathNodeType("A", "button");
            c.e.applyRoleScope(List.of("USER"), false, RoleScopes.Scope.BRANCH, List.of("D"), false);
            c.e.addPathPattern("GET", "/api/hang/{id}");
            c.e.createCluster("A", "Cụm laptop", "BLUE", List.of(api(c, "/api/a")));
        }, p -> {
            p.e.setBranchColor("B", "#bbbbbb");              // only there
            p.e.setBranchColor("C", "#c0c0c0");
            p.e.applyRoleScope(List.of("USER"), false, RoleScopes.Scope.BRANCH, List.of("B"), false);
            p.e.addPathPattern("GET", "/api/don/{id}");
            p.e.createCluster("B", "Cụm PC", "GREEN", List.of(api(p, "/api/b")));
        }, p -> {
            assertEquals("#aaaaaa", p.e.explicitBranchColor("A"));
            assertEquals("#bbbbbb", p.e.explicitBranchColor("B"));
            assertEquals("#c0c0c0", p.e.explicitBranchColor("C"), "both: the parent's");
            assertEquals("button", p.e.explicitNodeTypeId("A"));
            assertEquals(List.of("B", "D"), p.e.branchRules().stream().map(r -> r.prefix()).sorted().toList());
            assertTrue(p.e.branchRules().stream().allMatch(r -> Boolean.FALSE.equals(r.roles().get("USER"))));
            assertEquals(2, p.e.pathPatterns().size());
            assertEquals(List.of("Cụm PC", "Cụm laptop"), p.e.clusters().stream().map(c -> c.name()).sorted().toList());
        });
    }

    static TargetList excel(String... paths) {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of("No", "Method", "Path"));
        for (int i = 0; i < paths.length; i++) {
            rows.add(List.of(i + 1, "GET", paths[i]));
        }
        return TargetList.fromRows(rows, "danh_sach.xlsx", "Sheet1");
    }

    /** The same Excel list on both: the counters of a row add up, the child's API numbers in the events are the parent's. */
    @Test
    void excelCountersAddUp(@TempDir Path tmp) {
        run(tmp, p -> {
            p.e.setTargets(excel("/api/a", "/api/b", "/api/c"));
            p.get("/api/a");
        }, c -> {
            c.get("/api/khac");
            c.get("/api/b");
        }, p -> {
            p.get("/api/khac-nua");
            p.get("/api/c");
        }, p -> {
            assertEquals(3, p.e.hits().rowsSeen());
            for (String x : List.of("/api/a", "/api/b", "/api/c")) {
                Integer gid = api(p, x).gid();
                var row = p.e.targets().entries().stream().filter(t -> t.path().equals(x)).findFirst().orElseThrow();
                assertEquals(1, p.e.hits().count(row), x);
                assertEquals(gid, p.e.hits().events(row).get(0).gid(), x);
                assertNotNull(api(p, x).target(), x);
            }
        });
    }

    /** The laptop got a newer Excel list: it comes along, and every API is matched with it again. */
    @Test
    void aNewerExcelListComesAlong(@TempDir Path tmp) {
        run(tmp, p -> {
            p.e.setTargets(excel("/api/a"));
            p.get("/api/a");
            p.get("/api/b");
        }, c -> c.e.setTargets(excel("/api/moi", "/api/b", "/api/a")), p -> p.get("/api/moi"), p -> {
            assertEquals(3, p.e.targets().entries().size());
            p.e.retag();
            assertEquals(3, p.e.groups().stream().filter(g -> g.target() != null).count());
        });
    }

    /** "Trùng theo từng nhánh": what the laptop captured is not captured again here, in the branch it belongs to. */
    @Test
    void whatTheLaptopCapturedIsKnownHere(@TempDir Path tmp) {
        for (boolean perBranch : new boolean[] {false, true}) {
            Path d = tmp.resolve("nhanh-" + perBranch);
            Consumer<Side> set = s -> {
                Config k = s.e.config().copy();
                k.dedupPerBranch = perBranch;
                s.e.applyConfig(k);
            };
            run(d, p -> {
                set.accept(p);
                p.e.setDestination("Kho");
                p.get("/api/a");
            }, c -> {
                set.accept(c);
                c.e.setDestination("Nhánh laptop");
                c.get("/api/b");
            }, p -> {
                p.e.setDestination("Nhánh PC");
                p.get("/api/c");
            }, p -> {
                int before = p.e.groups().size();
                for (String[] x : new String[][] {{"Nhánh laptop", "/api/b"}, {"Nhánh PC", "/api/c"}, {"Kho", "/api/a"}}) {
                    p.e.setDestination(x[0]);
                    p.e.process(new Engine.Message(themythofcrawl.V1613Access.SVC, themythofcrawl.V1613KeepOkTest.req("GET", x[1]),
                            themythofcrawl.V1613KeepOkTest.resp(200, "{}"), "https://api.example.test" + x[1]), "Proxy", true, p.e.activeBranch().id());
                }
                assertEquals(before, p.e.groups().size(), "met before, on either computer");
            });
        }
    }
}
