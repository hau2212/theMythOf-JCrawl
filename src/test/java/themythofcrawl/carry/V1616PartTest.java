package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.carry.TwoMachines.Side;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.Service;

/** V_16.16 (R5): only some branches go along. */
class V1616PartTest {
    static IntStream seeds() {
        int from = Integer.getInteger("gop.tu", 1);
        return IntStream.range(from, from + Integer.getInteger("gop.luot", 10));
    }

    static Part branches(String... b) {
        return new Part(List.of(b), true, true);
    }

    static Path carry(Side parent, Path tmp, String name, Part part) {
        try {
            Path file = tmp.resolve(name + Pack.EXT);
            parent.e.whileStill(() -> Clones.carry(file, TwoMachines.PASS, List.of(parent.dir), TwoMachines.PC,
                    new Clones.Options("Laptop", true, null, part)));
            try (Pack.Opened o = Pack.open(file, TwoMachines.PASS, tmp.resolve("may-kia"))) {
                return Clones.unpack(o, o.items().get(0), tmp.resolve("may-kia"));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ApiGroup at(Side s, String branch, String path) {
        s.e.setDestination(branch);
        return s.get(path);
    }

    private static List<String> paths(Side s) {
        return s.e.groups().stream().map(ApiGroup::path).sorted().toList();
    }

    private static Merge.Result back(Side p, Side c, Path tmp, String name, boolean all) throws IOException {
        try (Pack.Opened b = TwoMachines.giveBack(c, tmp, name, all)) {
            assertNotNull(b, name + " has something to give back");
            Merge.Result r = p.merge(b).result();
            TwoMachines.sound(p);
            return r;
        }
    }

    // ------------------------------------------------------------------ easy
    @Test
    void onlyTheChosenBranchesGoAlong(@TempDir Path tmp) {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            at(p, "Kho", "/api/kho");
            at(p, "Kho > Nhập", "/api/kho/nhap");
            at(p, "Đơn", "/api/don");
            at(p, "Kho lạnh", "/api/kho-lanh");
            Path cd = carry(p, tmp, "con", branches("Kho"));
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                assertEquals(List.of("/api/kho", "/api/kho/nhap"), paths(c), "a branch with a longer name is another one");
                assertFalse(c.e.branches().stream().anyMatch(b -> b.name().contains("Đơn") || b.name().contains("lạnh")));
                TwoMachines.sound(c);
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false), "opened and closed: nothing to give back");
            }
            Clones.Child known = Clones.children(p.dir).get(0);
            assertEquals(List.of("Kho"), known.part());
            assertFalse(known.light());
            assertEquals(2, known.gids().size());
            String text = String.join("", TwoMachines.files(cd).values()) + read(cd);
            assertFalse(text.contains("/api/don") || text.contains("kho-lanh"), "nothing in the folder names what stayed");
        }
    }

    private static String read(Path dir) {
        StringBuilder b = new StringBuilder();
        try (var s = Files.walk(dir)) {
            for (Path f : s.filter(Files::isRegularFile).toList()) {
                byte[] x = Files.readAllBytes(f);
                b.append(new String(f.toString().endsWith(".gz") ? new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(x)).readAllBytes() : x,
                        StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return b.toString();
    }

    /** What did not go along is not taken for deleted, not even with "Gửi lại tất cả". */
    @Test
    void whatStayedIsNeverTakenForDeleted(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            at(p, "Kho", "/api/kho");
            ApiGroup gone = at(p, "Kho", "/api/kho/cu");
            at(p, "Đơn", "/api/don");
            at(p, "Khách > Sửa", "/api/khach");
            p.e.setBranchColor("Đơn", "#112233");
            p.e.createCluster("Đơn", "Cụm", "BLUE", p.e.groups().stream().filter(g -> g.path().equals("/api/don")).toList());
            Path cd = carry(p, tmp, "con", branches("Kho"));
            Map<String, String> tree = TwoMachines.tree(p.e);
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                c.e.remove(c.e.groups().stream().filter(g -> g.path().equals("/api/kho/cu")).toList(), "");
                at(c, "Kho > Xuất", "/api/kho/xuat");
                Merge.Result r = back(p, c, tmp, "ve1", false);
                assertEquals(1, r.delete.size(), "deleted there and carried: goes");
                assertTrue(r.delete.contains(gone.gid()));
                assertEquals(List.of("/api/don", "/api/khach", "/api/kho", "/api/kho/xuat"), paths(p));
                assertTrue(p.e.branches().stream().anyMatch(b -> b.name().equals("Khách > Sửa")));
                assertEquals(tree.get("cum"), TwoMachines.tree(p.e).get("cum"));
                assertEquals("#112233", p.e.explicitBranchColor("Đơn"));
                at(c, "Kho", "/api/kho/ton");
                r = back(p, c, tmp, "ve2", true);
                assertTrue(r.delete.isEmpty());
                assertEquals(List.of("/api/don", "/api/khach", "/api/kho", "/api/kho/ton", "/api/kho/xuat"), paths(p));
            }
        }
    }

    /** Called again at home though it stayed: it is the parent's API, not a second one, and the parent's own is kept. */
    @Test
    void whatStayedAndWasCaughtAgainIsTheSameApi(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            at(p, "Kho", "/api/kho");
            ApiGroup g = at(p, "Đơn", "/api/don/1001");
            String mine = TwoMachines.text(g.origResponse());
            p.e.putBug(g, BugMark.create(BugMark.Type.OTHER, null, null, "USER", "lỗi ở công ty", "a"));
            Path cd = carry(p, tmp, "con", branches("Kho"));
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                ApiGroup there = at(c, "Đơn", "/api/don/1001");
                c.e.putBug(there, BugMark.create(BugMark.Type.OTHER, null, null, "USER", "lỗi ở nhà", "b"));
                Merge.Result r = back(p, c, tmp, "ve1", false);
                assertEquals(0, r.newLines(), "no new line");
                assertEquals(2, p.e.groups().size());
                ApiGroup now = p.e.group(g.gid());
                assertEquals(2, now.bugs().size());
                String all = TwoMachines.seen(now).toString();
                assertTrue(all.contains(mine.substring(mine.indexOf('{'))), "the parent's response is there");
                assertTrue(all.contains(TwoMachines.text(there.origResponse()).substring(mine.indexOf('{'))), "and the one of home");
                assertNull(TwoMachines.giveBack(c, tmp, "ve2", false));
            }
        }
    }

    /** Several times there and back, new work on both sides each time. */
    @Test
    void moreThanOneRound(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            at(p, "Kho", "/api/kho");
            at(p, "Đơn", "/api/don");
            Path cd = carry(p, tmp, "con", branches("Kho"));
            List<String> want = new ArrayList<>(List.of("/api/kho", "/api/don"));
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                for (int i = 0; i < 4; i++) {
                    at(c, "Kho", "/api/nha" + (char) ('a' + i));
                    at(p, "Đơn", "/api/cong-ty" + (char) ('a' + i));
                    want.add("/api/nha" + (char) ('a' + i));
                    want.add("/api/cong-ty" + (char) ('a' + i));
                    assertEquals(1, back(p, c, tmp, "ve" + i, i == 2).newLines(), "round " + i);
                    assertEquals(want.stream().sorted().toList(), paths(p));
                }
            }
        }
    }

    // ------------------------------------------------------------------ hard
    /** Every carried API of "Cha > Kho" moved with a new name of the parent; the ones that stayed were not renamed by anybody. */
    @Test
    void aRenameThereDoesNotReachWhatStayed(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            at(p, "Toppage > Kho", "/api/kho");
            at(p, "Toppage > Kho > Nhập", "/api/kho/nhap");
            at(p, "Toppage > Đơn", "/api/don");
            Path cd = carry(p, tmp, "con", branches("Toppage > Kho"));
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                c.e.renamePrefix("Toppage > Kho", "Toppage > Kho hàng");
                back(p, c, tmp, "ve1", false);
                assertEquals("Toppage > Kho hàng", branchOf(p, "/api/kho"));
                assertEquals("Toppage > Kho hàng > Nhập", branchOf(p, "/api/kho/nhap"));
                assertEquals("Toppage > Đơn", branchOf(p, "/api/don"));
                c.e.renamePrefix("Toppage", "Trang đầu");
                back(p, c, tmp, "ve2", false);
                assertEquals("Trang đầu > Kho hàng", branchOf(p, "/api/kho"));
                assertEquals("Toppage > Đơn", branchOf(p, "/api/don"), "stayed, so it is where it was");
            }
        }
    }

    private static String branchOf(Side s, String path) {
        return s.e.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow().branch();
    }

    /** The same API kept twice, one copy in a branch that stays. */
    @Test
    void aCopyThatStayedKeepsItsPlace(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            at(p, "Kho", "/api/kho");
            at(p, "Đơn", "/api/don");
            at(p, "Đơn", "/api/kho");
            assertEquals(3, p.e.groups().size());
            Path cd = carry(p, tmp, "con", branches("Đơn"));
            Map<Integer, String> was = new TreeMap<>();
            p.e.groups().forEach(g -> was.put(g.gid(), g.branch() + g.dupNo()));
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                assertEquals(2, c.e.groups().size());
                TwoMachines.sound(c);
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false));
                at(c, "Đơn", "/api/moi");
                back(p, c, tmp, "ve1", false);
                Map<Integer, String> now = new TreeMap<>();
                p.e.groups().stream().filter(g -> !g.path().equals("/api/moi")).forEach(g -> now.put(g.gid(), g.branch() + g.dupNo()));
                assertEquals(was, now);
            }
        }
    }

    private static void call(Side s, String path, int times) {
        for (int i = 0; i < times; i++) {
            s.e.process(new Engine.Message(new Service("api.example.test", 443, true), V1613KeepOkTest.req("GET", path), V1613KeepOkTest.resp(200, "{\"n\":" + i + "}"),
                    "https://api.example.test" + path), "Proxy", true, s.e.activeBranch().id());
        }
    }

    private static int calls(Side s, int row) {
        return s.e.hits().count(s.e.targets().entries().get(row));
    }

    /** How often each row of the Excel list was called: what was called on both sides adds up, whichever part went along. */
    @Test
    void callsOfBothSidesAddUp(@TempDir Path tmp) throws IOException {
        for (boolean whole : new boolean[] {true, false}) {
            Path at = Files.createDirectories(tmp.resolve("" + whole));
            try (Side p = new Side(at.resolve("cha"), TwoMachines.PC)) {
                p.e.setTargets(new TargetList(List.of(new TargetEntry(1L, List.of("GET"), "/api/kho", "", 5), new TargetEntry(2L, List.of("GET"), "/api/don", "", 6)),
                        "chuan.xlsx", "API", List.of("STT", "PROTOCOL", "PATH", "POSITION")));
                p.e.setDestination("Kho");
                call(p, "/api/kho", 3);
                p.e.setDestination("Đơn");
                call(p, "/api/don", 5);
                Path cd = carry(p, at, "con", whole ? Part.ALL : branches("Kho"));
                int kho = 3;
                int don = 5;
                try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                    assertEquals(3, calls(c, 0));
                    assertEquals(whole ? 5 : 0, calls(c, 1), "the calls of an API that stayed are not told");
                    for (int round = 1; round <= 4; round++) {
                        int hereKho = round % 2, hereDon = round, thereKho = 2, thereDon = round % 3;
                        call(p, "/api/kho", hereKho);
                        call(p, "/api/don", hereDon);
                        c.e.setDestination("Kho");
                        call(c, "/api/kho", thereKho);
                        call(c, "/api/don", thereDon);
                        back(p, c, at, "ve" + round, false);
                        kho += hereKho + thereKho;
                        don += hereDon + thereDon;
                        assertEquals(kho, calls(p, 0), whole + " round " + round + ", Kho");
                        assertEquals(don, calls(p, 1), whole + " round " + round + ", Đơn");
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ very hard
    /** Anything at all on both sides, three rounds, checked field by field without the code of the merge. */
    @ParameterizedTest
    @MethodSource("seeds")
    void anyWorkOnBothSides(int seed, @TempDir Path tmp) throws IOException {
        Random r = new Random(seed * 104_729L);
        boolean names = seed % 2 == 0;
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            TwoMachines.work(p, r, 45, names);
            List<String> all = p.e.groups().stream().map(ApiGroup::branch).distinct().toList();
            List<String> some = new ArrayList<>(List.of(all.get(r.nextInt(all.size()))));
            if (r.nextBoolean()) {
                some.add(all.get(r.nextInt(all.size())));
            }
            Part part = new Part(some, true, r.nextBoolean());
            Path cd = carry(p, tmp, "con", part);
            String id = Clones.parent(cd).cloneId();
            Map<Integer, Map<String, String>> mainWas = TwoMachines.seen(p.e);
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                Map<Integer, Map<String, String>> otherWas = TwoMachines.seen(c.e);
                assertEquals(Clones.child(p.dir, id).gids().keySet(), otherWas.keySet());
                for (int g : mainWas.keySet()) {
                    if (part.takes(mainWas.get(g).get("nhanh"))) {
                        assertTrue(otherWas.containsKey(g), g + " is in " + some);
                    }
                }
                Map<Integer, Map<String, String>> want = new TreeMap<>(mainWas);
                want.keySet().retainAll(otherWas.keySet());
                TwoMachines.same(want, otherWas, "carried");
                TwoMachines.sound(c);
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false), "nothing was done yet");
                for (int round = 1; round <= 3; round++) {
                    Map<Integer, Integer> mapWas = Clones.child(p.dir, id).gids();
                    TwoMachines.work(p, r, 5 + r.nextInt(25), names);
                    TwoMachines.work(c, r, 5 + r.nextInt(25), names);
                    Map<Integer, Map<String, String>> main = TwoMachines.seen(p.e);
                    Map<Integer, Map<String, String>> other = TwoMachines.seen(c.e);
                    Clones.Outcome o;
                    try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve" + round, r.nextInt(4) == 0)) {
                        if (back == null) {
                            continue;
                        }
                        o = p.merge(back);
                        if (r.nextBoolean()) {
                            assertTrue(p.undo().kept().isEmpty());
                            TwoMachines.same(main, TwoMachines.seen(p.e), "undone");
                            o = p.merge(back);
                        }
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
}
