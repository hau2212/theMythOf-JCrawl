package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static themythofcrawl.project.V1617TwoHostsTest.account;
import static themythofcrawl.project.V1617TwoHostsTest.fact;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import themythofcrawl.excel.TargetList;
import themythofcrawl.project.ProjectData.Row;

/** V_16.17: taking APIs into the list and leaving them out, with the way back. */
class V1617ListMembersTest {
    private final TargetList file = TargetList.fromRows(List.of(List.of("STT", "Method", "Path"), List.of(1, "GET", "/api/a"), List.of(2, "GET", "/api/b")), "a.xlsx", "API");

    private ProjectData build(ProjectConfig c) {
        return ProjectData.build(c, List.of(account("A", file, fact(1, "GET /api/a", "shop.test", 200, 2), fact(2, "GET /api/x", "shop.test", 200, null), fact(3, "GET /api/cart", "shop.test", 200, null),
                fact(4, "GET /api/cart", "admin.shop.test", 200, null))), Map.of(), "An");
    }

    private static Row row(ProjectData d, String id) {
        Row r = d.row(id);
        assertTrue(r != null, id + " in " + d.rows().stream().map(x -> x.id).toList());
        return r;
    }

    private static String state(ProjectConfig c) {
        return new TreeSet<>(c.excluded) + " " + c.added.stream().map(ProjectConfig.Added::id).sorted().toList();
    }

    @Test
    void whatIsTakenInIsInTheListAndCanBeTakenOutAgain() {
        ProjectConfig c = new ProjectConfig();
        ProjectData d = build(c);
        Row x = row(d, "K:GET /api/x");
        ListMembers.Step s = ListMembers.add(c, List.of(x, row(d, ProjectData.stdRowId(2))));
        assertEquals(1, s.in().size(), "a row of the file is in the list already");
        assertTrue(row(build(c), x.id).source.inList());
        assertTrue(ListMembers.add(c, List.of(x)).nothing(), "not twice");
        ListMembers.undo(c, s);
        assertEquals("[] []", state(c));
    }

    @Test
    void whatIsLeftOutIsInNoListUntilItIsTakenBack() {
        ProjectConfig c = new ProjectConfig();
        ProjectData d = build(c);
        ListMembers.Step s = ListMembers.leaveOut(c, List.of(row(d, ProjectData.stdRowId(2)), row(d, "K:GET /api/x")));
        ProjectData now = build(c);
        assertEquals(1, now.listRows().size());
        assertTrue(row(now, "K:GET /api/x").excluded);
        ListMembers.Step back = ListMembers.takeBack(c, now, List.of(row(now, "K:GET /api/x")));
        assertTrue(!row(build(c), "K:GET /api/x").excluded && row(build(c), ProjectData.stdRowId(2)).excluded);
        ListMembers.undo(c, back);
        ListMembers.undo(c, s);
        assertEquals("[] []", state(c));
    }

    /** Left out while it was one line, on two hosts now: taking one back leaves the other out. */
    @Test
    void oneHostOfAnOldChoiceCanComeBackAlone() {
        ProjectConfig c = new ProjectConfig();
        c.excluded.add("K:GET /api/cart");
        ProjectData d = build(c);
        Row shop = row(d, "K:GET /api/cart @shop.test"), admin = row(d, "K:GET /api/cart @admin.shop.test");
        assertTrue(shop.excluded && admin.excluded);
        ListMembers.Step s = ListMembers.takeBack(c, d, List.of(shop));
        ProjectData now = build(c);
        assertTrue(!row(now, shop.id).excluded && row(now, admin.id).excluded, state(c));
        ListMembers.undo(c, s);
        assertEquals("[K:GET /api/cart] []", state(c));
        ListMembers.takeBack(c, d, List.of(shop, admin));
        assertEquals("[] []", state(c));
    }

    /** Any chain of changes, all taken back in turn, ends where it began; nothing is ever both in and out by accident. */
    @Test
    void everyChainOfChangesGoesBackToWhereItBegan() {
        Random r = new Random(7);
        for (int round = 0; round < 300; round++) {
            ProjectConfig c = new ProjectConfig();
            if (r.nextBoolean()) {
                c.excluded.add("K:GET /api/cart");
            }
            String was = state(c);
            List<ListMembers.Step> done = new ArrayList<>();
            List<String> states = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                ProjectData d = build(c);
                List<Row> of = d.rows().stream().filter(x -> r.nextInt(3) == 0).toList();
                states.add(state(c));
                done.add(switch (r.nextInt(3)) {
                    case 0 -> ListMembers.add(c, of);
                    case 1 -> ListMembers.leaveOut(c, of);
                    default -> ListMembers.takeBack(c, d, of);
                });
            }
            for (int i = done.size() - 1; i >= 0; i--) {
                ListMembers.undo(c, done.get(i));
                assertEquals(states.get(i), state(c), "round " + round + " step " + i);
            }
            assertEquals(was, state(c));
        }
    }

    @Test
    void noApiIsLostWhateverIsLeftOut() {
        ProjectConfig c = new ProjectConfig();
        List<String> all = build(c).rows().stream().map(r -> r.id).sorted().toList();
        ListMembers.leaveOut(c, build(c).rows());
        assertEquals(all, build(c).rows().stream().map(r -> r.id).sorted().toList());
        assertEquals(0, build(c).visibleRows().size());
    }
}
