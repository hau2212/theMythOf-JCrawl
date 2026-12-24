package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static themythofcrawl.project.V1617TwoHostsTest.account;
import static themythofcrawl.project.V1617TwoHostsTest.fact;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.ListFile;
import themythofcrawl.excel.TargetList;
import themythofcrawl.project.ProjectData.ApiFact;
import themythofcrawl.project.ProjectData.LocalAccount;
import themythofcrawl.project.ProjectData.Row;

/** V_16.17: accounts of one project that go by different lists: no API may land on the row of another API, none may be counted twice. */
class V1617ListInUseTest {
    private static TargetList list(String name, long at, String... apis) {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of("STT", "Method", "Path"));
        for (int i = 0; i < apis.length; i++) {
            String[] k = apis[i].split(" ", 2);
            rows.add(List.of(i + 1, k[0], k[1]));
        }
        return TargetList.fromRows(rows, name, "API").loadedAt(at);
    }

    private static ProjectData build(ProjectConfig c, LocalAccount... l) {
        return ProjectData.build(c, List.of(l), Map.of(), "An");
    }

    private static Row row(ProjectData d, String key) {
        List<Row> l = d.rows().stream().filter(r -> (r.method + " " + r.path).equals(key)).toList();
        assertEquals(1, l.size(), key + " in " + d.rows().stream().map(r -> r.id + " " + r.path).toList());
        return l.get(0);
    }

    @Test
    void anAccountWithoutTheListIsMatchedWithIt() {
        TargetList t = list("a.xlsx", 5, "GET /api/cart", "GET /api/users/{id}");
        ProjectData d = build(new ProjectConfig(), account("A", t, fact(1, "GET /api/cart", "shop.test", 200, 2)),
                account("B", null, fact(1, "GET /api/cart", "shop.test", 403, null), fact(2, "GET /api/users/7", "shop.test", 200, null), fact(3, "GET /api/other", "shop.test", 200, null)));
        assertEquals(3, d.rows().size());
        assertEquals(AccStatus.DONE, row(d, "GET /api/cart").cell("A").status);
        assertEquals(AccStatus.DENIED, row(d, "GET /api/cart").cell("B").status);
        assertEquals(AccStatus.DONE, row(d, "GET /api/users/{id}").cell("B").status);
        assertEquals(ProjectData.Source.OUTSIDE.inList(), row(d, "GET /api/other").source.inList());
    }

    /** Row 2 of the other list is another API: its number must not count. */
    @Test
    void theRowNumberOfAnotherListMeansNothing() {
        TargetList now = list("moi.xlsx", 9, "GET /api/a", "GET /api/b", "GET /api/c"), old = list("cu.xlsx", 3, "GET /api/c", "GET /api/a", "GET /api/gone");
        ProjectData d = build(new ProjectConfig(), account("A", now, fact(1, "GET /api/b", "shop.test", 200, 3)),
                account("B", old, fact(1, "GET /api/c", "shop.test", 200, 2), fact(2, "GET /api/a", "shop.test", 403, 3), fact(3, "GET /api/gone", "shop.test", 200, 4)));
        assertSame(now, d.list());
        assertEquals(AccStatus.DENIED, row(d, "GET /api/a").cell("B").status);
        assertEquals(AccStatus.MISSING, row(d, "GET /api/b").cell("B").status);
        assertEquals(AccStatus.DONE, row(d, "GET /api/c").cell("B").status);
        assertTrue(!row(d, "GET /api/gone").source.inList() && row(d, "GET /api/gone").cell("B").status == AccStatus.DONE);
    }

    @Test
    void theListLoadedLastIsUsedWhicheverAccountIsFirst() {
        TargetList old = list("cu.xlsx", 3, "GET /api/a"), now = list("moi.xlsx", 9, "GET /api/a", "GET /api/b"), undated = list("xua.xlsx", 0, "GET /api/z");
        assertSame(now, build(new ProjectConfig(), account("A", old), account("B", now), account("C", undated)).list());
        assertSame(now, build(new ProjectConfig(), account("A", now), account("B", old)).list());
        TargetList second = list("xua2.xlsx", 0, "GET /api/y");
        assertSame(undated, build(new ProjectConfig(), account("A", undated), account("B", second)).list(), "as before when neither says when");
        ProjectConfig c = new ProjectConfig();
        c.targetsJson = now.toJson();
        assertEquals("moi.xlsx", build(c, account("A", old)).list().source(), "what the team shares is newer");
        c.targetsJson = old.toJson();
        assertSame(now, build(c, account("A", now)).list());
        c.targetsJson = "{hỏng";
        assertSame(now, build(c, account("A", now)).list());
        assertNull(build(c, account("A", null)).list());
    }

    @Test
    void aDroppedListIsDroppedForEveryAccountUntilANewOneIsLoaded() {
        TargetList old = list("cu.xlsx", 3, "GET /api/a", "GET /api/b"), undated = list("xua.xlsx", 0, "GET /api/a");
        ProjectConfig c = ProjectConfig.fromMap(new ProjectConfig().toMap(false));
        c.noListUntil = 7;
        c = ProjectConfig.fromMap(c.toMap(true));       // the others of the team hear it too
        assertEquals(7, c.noListUntil);
        ProjectData d = build(c, account("A", old, fact(1, "GET /api/a", "shop.test", 200, 2)), account("B", undated, fact(1, "GET /api/a", "shop.test", 403, 2)));
        assertNull(d.list());
        assertEquals(List.of("K:GET /api/a"), d.rows().stream().map(r -> r.id).toList());
        TargetList next = list("moi.xlsx", 8, "GET /api/a");
        assertSame(next, build(c, account("A", old), account("B", next)).list());
    }

    @Test
    void theSameTextIsTheSameList() {
        String json = list("a.xlsx", 5, "GET /api/a").toJson();
        assertSame(TargetList.parsed(json), TargetList.parsed(new String(json)));
        assertEquals(5, TargetList.parsed(json).loadedAt());
    }

    /** One list, or each account on its own older copy: the numbers must be the same. */
    @Test
    void accountsWithTheirOwnCopiesGiveTheSameNumbersAsWithOneList() {
        Random r = new Random(1617);
        for (int round = 0; round < 60; round++) {
            List<String> apis = new ArrayList<>();
            for (int i = 0; i < 30; i++) {
                apis.add((r.nextInt(3) == 0 ? "POST" : "GET") + " /api/k" + i % 6 + "/m" + i + (r.nextInt(4) == 0 ? "/{id}" : ""));
            }
            TargetList now = list("moi.xlsx", 100, apis.toArray(new String[0]));
            List<LocalAccount> one = new ArrayList<>(), own = new ArrayList<>();
            for (String letter : List.of("A", "B", "C")) {
                List<String> mixed = new ArrayList<>(apis.subList(0, 10 + r.nextInt(20)));
                java.util.Collections.shuffle(mixed, r);
                TargetList other = letter.equals("A") ? now : r.nextInt(3) == 0 ? null : list("cu.xlsx", r.nextInt(100), mixed.toArray(new String[0]));
                List<ApiFact> a = new ArrayList<>(), b = new ArrayList<>();
                for (int i = 0; i < 40; i++) {
                    String key = i < 30 ? apis.get(i).replace("{id}", String.valueOf(r.nextInt(900) + 100)) : "GET /api/ngoai/" + (char) ('a' + i - 30) + "x";
                    if (r.nextBoolean()) {
                        String[] k = key.split(" ", 2);
                        int http = r.nextInt(3) == 0 ? 403 : 200;
                        a.add(fact(i + 1, key, "shop.test", http, no(now, k)));
                        b.add(fact(i + 1, key, "shop.test", http, other == null ? null : no(other, k)));
                    }
                }
                one.add(account(letter, now, a.toArray(new ApiFact[0])));
                own.add(account(letter, other, b.toArray(new ApiFact[0])));
            }
            assertEquals(say(build(new ProjectConfig(), one.toArray(new LocalAccount[0]))), say(build(new ProjectConfig(), own.toArray(new LocalAccount[0]))), "round " + round);
        }
    }

    private static Integer no(TargetList t, String[] k) {
        var e = t.match(k[0], k[1], false, "shop.test", true, TargetList.QueryMode.IGNORE);
        return e == null ? null : e.rowNo();
    }

    private static List<String> say(ProjectData d) {
        return d.rows().stream().map(r -> r.id + " " + List.of("A", "B", "C").stream().map(l -> r.cell(l).status + ":" + r.cell(l).gids).toList()).sorted().toList();
    }

    /** The list found becomes the file: every API stays one line, also a path that two hosts have. */
    @Test
    void theListAsAFileMatchesTheSameApis(@TempDir Path dir) throws Exception {
        LocalAccount a = account("A", null, fact(1, "GET /api/cart", "shop.test", 200, null), fact(2, "GET /api/cart", "admin.shop.test", 403, null), fact(3, "POST /api/login", "shop.test", 200, null));
        ProjectData d = build(new ProjectConfig(), a);
        assertEquals(3, d.rows().size());
        Path f = dir.resolve("own.xlsx");
        Files.write(f, ListMembers.asFile(d));
        ListFile read = ListFile.open(f, null);
        ListFile.Plan p = read.plan(read.guess, null);
        assertEquals(3, p.list().size());
        assertEquals(0, p.wrong(), p.problems().toString());
        TargetList t = p.list().loadedAt(4);
        ProjectData again = build(new ProjectConfig(), account("A", t, fact(1, "GET /api/cart", "shop.test", 200, no(t, "shop.test", "GET /api/cart")),
                fact(2, "GET /api/cart", "admin.shop.test", 403, no(t, "admin.shop.test", "GET /api/cart")), fact(3, "POST /api/login", "shop.test", 200, no(t, "shop.test", "POST /api/login"))),
                account("B", null, fact(9, "GET /api/cart", "admin.shop.test", 200, null)));
        assertEquals(3, again.rows().size(), again.rows().stream().map(r -> r.id + r.path).toList().toString());
        assertTrue(again.rows().stream().allMatch(r -> r.source == ProjectData.Source.STANDARD && r.cell("A").gids.size() == 1));
        assertEquals(1, again.rows().stream().filter(r -> r.cell("B").status == AccStatus.DONE).filter(r -> r.path.contains("admin.")).count());
        assertEquals(List.of("1", "2", "3"), again.rows().stream().map(r -> r.stt).sorted().toList(), "the two hosts had one number");
    }

    private static Integer no(TargetList t, String host, String key) {
        String[] k = key.split(" ", 2);
        return t.match(k[0], k[1], false, host, true, TargetList.QueryMode.IGNORE).rowNo();
    }
}
