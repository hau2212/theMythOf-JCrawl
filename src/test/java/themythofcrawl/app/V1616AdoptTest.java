package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.View;
import themythofcrawl.core.Config;
import themythofcrawl.core.Decisions;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;
import themythofcrawl.store.FileStorage;

/** V_16.16: "Thêm vào extension" takes the call as it was. Nothing is sent, also with everything automatic switched on. */
class V1616AdoptTest extends CompareBase {
    private static final String USER = "{\"id\":%s,\"ten\":\"An\",\"mail\":\"a@x.test\",\"vai\":\"nv\"}";

    static Adopt.Take take(Entry x) {
        return new Adopt.Take(x.best().id(), x.addresses(), x.branch());
    }

    private Adopt.Done add(List<Entry> of) {
        return new Adopt(e, h).take(of.stream().map(V1616AdoptTest::take).toList(), () -> false, n -> { });
    }

    private void automatic() {
        Config k = e.config().copy();
        k.autoSend = true;
        k.autoRepeater = true;
        k.confirmNewApis = true;
        e.applyConfig(k);
        e.roles().setAll(List.of(new Role("Quản lý", true, List.of(new HeaderRule("Authorization", "Bearer QL", RuleMode.REPLACE)))));
    }

    @Test
    void theCallAsItWas() throws Exception {
        open();
        automatic();
        past(1, "POST", "/api/don", 200, "{\"ma\":5}");
        past(2, "POST", "/api/don", 400, "{\"loi\":1}");
        past(3, "DELETE", "/api/don/7", 0, "");
        View v = look();
        assertEquals(2, v.count(Group.HISTORY));
        Adopt.Done d = add(v.groups().get(Group.HISTORY));
        assertEquals(2, d.added().size());
        ApiGroup g = d.added().stream().filter(x -> x.method().equals("POST")).findFirst().orElseThrow();
        assertEquals(200, g.origStatus(), "bản 2xx mới nhất");
        assertArrayEquals(ask("POST", HOST, "/api/don"), g.origRequest().bytes());
        assertTrue(new String(g.origResponse().bytes()).endsWith("{\"ma\":5}"));
        assertEquals(T + 60_000, g.createdMillis());
        assertEquals(themythofcrawl.model.Clock.hms(T + 60_000), g.created());
        assertEquals(Compare.NOWHERE, g.branch());
        assertFalse(g.pending());
        ApiGroup none = d.added().stream().filter(x -> x.method().equals("DELETE")).findFirst().orElseThrow();
        assertNull(none.origResponse());
        Thread.sleep(300);
        View n = look();
        assertEquals("HISTORY 0, PUSH 2, SERVER 0, UNSURE 0, SAME 0, LATER 0, IGNORED 0", counts(n));
        // again: nothing twice
        Adopt.Done two = add(v.groups().get(Group.HISTORY));
        assertEquals(0, two.added().size());
        assertEquals(2, two.had());
        assertEquals(2, e.groups().size());
        // close() looks that nothing was sent
    }

    @Test
    void itsOtherValuesAreItsOwn() {
        open();
        for (int i = 101; i < 106; i++) {
            past(i - 100, "GET", "/api/users/" + i, 200, USER.formatted(i));
        }
        View v = look();
        assertEquals(1, v.count(Group.HISTORY));
        Adopt.Done d = add(v.groups().get(Group.HISTORY));
        ApiGroup g = d.added().get(0);
        assertEquals("/api/users/105", g.path());
        assertEquals("/api/users/{id}", themythofcrawl.core.ApiIndex.common(themythofcrawl.core.ApiIndex.template(g.bookKey())));
        assertEquals(5, g.calls().size());
        // the browser calls yet another one: the same line
        e.setActiveBranch(g.branchId());
        assertNull(browse(9, "GET", "/api/users/300", 200, USER.formatted(300)));
        e.sameApi().settleNow();
        assertEquals(1, e.groups().size(), e.groups().stream().map(x -> x.bookKey() + " " + x.calls()).toList().toString());
        h.again();
        h.await();
        assertEquals(6, h.times(g));
    }

    @Test
    void takenBackNothingIsLeft() {
        open();
        browse(1, "GET", "/api/co-san", 200, "[]");
        past(1, "GET", "/api/a", 200, "[]");
        past(1, "GET", "/api/b", 200, "[]");
        View v = look();
        Adopt.Done d = add(v.groups().get(Group.HISTORY));
        assertEquals(3, e.groups().size());
        new Adopt(e, h).undo(d);
        assertEquals(1, e.groups().size());
        assertEquals(counts(v), counts(look()));
        d.added().forEach(g -> assertNull(e.book().get(g.bookKey()), "không nhớ chỗ của API đã gỡ"));
        // and once more
        assertEquals(2, add(look().groups().get(Group.HISTORY)).added().size());
    }

    @Test
    void aLineOfTheServerWaitsForItsFirstCall() throws Exception {
        open();
        automatic();
        onServer(S, "POST", "/api/moi", "Đơn > Mới");
        onServer("GET", "/api/users/5");
        View v = look();
        assertEquals(2, v.count(Group.SERVER));
        Adopt.Done d = new Adopt(e, h).lines(v.groups().get(Group.SERVER).stream().map(x -> new Adopt.Line(x.method(), x.service(), x.path(), "Đơn > Mới")).toList());
        assertEquals(2, d.added().size());
        ApiGroup g = d.added().stream().filter(x -> x.method().equals("POST")).findFirst().orElseThrow();
        assertTrue(g.bare());
        assertEquals("Đơn > Mới", g.branch());
        assertEquals("HISTORY 0, PUSH 0, SERVER 0, UNSURE 0, SAME 2, LATER 0, IGNORED 0", counts(look()));
        // nothing to send, nothing to push
        e.forceRawReplay(g, List.of(g.results().get(0)));
        Thread.sleep(300);
        assertEquals(List.of(), site.sent);
        Config k = e.config().copy();
        k.autoSend = false;
        k.autoRepeater = false;
        e.applyConfig(k);
        assertNull(browse(5, "POST", "/api/moi", 201, "{\"ma\":1}"), "dòng có sẵn, không thêm dòng");
        assertEquals(2, e.groups().size());
        assertFalse(g.bare());
        assertEquals(201, g.origStatus());
        assertArrayEquals(ask("POST", HOST, "/api/moi"), g.origRequest().bytes());
        browse(5, "GET", "/api/users/77", 200, USER.formatted(77));
        browse(5, "GET", "/api/users/78", 200, USER.formatted(78));
        e.sameApi().settleNow();
        ApiGroup u = d.added().stream().filter(x -> x.method().equals("GET")).findFirst().orElseThrow();
        assertFalse(u.bare(), "số khác, cùng một API: " + e.groups().stream().map(x -> x.bookKey() + " " + x.calls()).toList());
    }

    @Test
    void theServerLineIsFilledFromTheHistoryToo(@TempDir Path dir) {
        e = V1614LinesTest.engine(site, new FileStorage(dir.resolve("ws"), "ws"));
        h = new BurpHistory(e);
        c = new Compare(e, h);
        onServer("GET", "/api/kho");
        new Adopt(e, h).lines(List.of(new Adopt.Line("GET", S, "/api/kho", "Kho")));
        h.close();
        e.close();
        e = V1614LinesTest.engine(site, new FileStorage(dir.resolve("ws"), "ws"));
        h = new BurpHistory(e);
        c = new Compare(e, h);
        ApiGroup g = e.groups().get(0);
        assertTrue(g.bare(), "vẫn là chưa gọi sau khi mở lại");
        assertEquals(Adopt.FROM_SERVER, g.source());
        int id = past(1, "GET", "/api/kho", 200, "[1]");
        View v = look();
        assertEquals(1, v.count(Group.SAME));
        Adopt.Done d = new Adopt(e, h).take(List.of(new Adopt.Take(id, Set.of(), "Kho")), () -> false, n -> { });
        assertEquals(0, d.added().size());
        assertEquals(1, d.had());
        assertFalse(g.bare());
        assertEquals(200, g.origStatus());
    }

    @Test
    void stoppedInTheMiddleAndRowsThatAreGone() {
        open();
        for (int i = 0; i < 100; i++) {
            past(1, "GET", "/api/a" + (char) ('a' + i / 26) + (char) ('a' + i % 26), 200, "[]");
        }
        View v = look();
        assertEquals(100, v.count(Group.HISTORY));
        site.items.remove(3);
        AtomicInteger at = new AtomicInteger();
        site.walks.set(0);
        Adopt.Done d = new Adopt(e, h).take(v.groups().get(Group.HISTORY).stream().map(V1616AdoptTest::take).toList(), () -> at.get() >= 50, at::set);
        assertEquals(50, d.added().size() + d.gone());
        assertEquals(1, d.gone());
        assertEquals(2, site.walks.get(), "không đi lại cả history cho từng dòng");
        assertEquals(50, new Adopt(e, h).take(v.groups().get(Group.HISTORY).stream().map(V1616AdoptTest::take).toList(), () -> false, n -> { }).added().size());
    }

    static IntStream seeds() {
        int from = Integer.getInteger("gop.tu", 1);
        return IntStream.range(from, from + Integer.getInteger("gop.luot", 8));
    }

    /** Everything added: as many lines as there were APIs, nothing is missing any more, and no line holds two APIs. */
    @Test
    void everythingOfAnySite() {
        seeds().forEach(seed -> {
            Random rnd = new Random(seed);
            HistorySite s = new HistorySite();
            Engine en = V1614LinesTest.engine(s, new MemoryStorage());
            BurpHistory bh = new BurpHistory(en);
            try {
                List<SiteTraffic.Sent> all = SiteTraffic.of(seed);
                Set<String> known = new HashSet<>();
                for (SiteTraffic.Sent x : all) {
                    s.add(T, x);
                    if (rnd.nextInt(3) == 0) {
                        V1614LinesTest.capture(en, x);
                        known.add(x.exact());
                    }
                }
                Compare cmp = new Compare(en, bh);
                en.decisions().look(new Look(false, true, true, true, Decisions.Since.ALL, false));
                for (int round = 0; round < 4; round++) {
                    bh.again();
                    bh.await();
                    cmp.look(new Compare.Want(null, Compare.Want.NOTHING, Integer.MAX_VALUE));
                    bh.again();
                    bh.await();
                    View v = whole(cmp.look(new Compare.Want(null, Compare.Want.NOTHING, Integer.MAX_VALUE)));
                    List<Entry> miss = members(v).stream().filter(x -> x.line() == null).toList();
                    if (miss.isEmpty()) {
                        break;
                    }
                    assertTrue(round < 3, "seed " + seed + " vẫn còn thiếu: " + miss);
                    miss.forEach(x -> known.addAll(x.addresses()));
                    int before = en.groups().size();
                    Adopt.Done d = new Adopt(en, bh).take(miss.stream().map(V1616AdoptTest::take).toList(), () -> false, n -> { });
                    assertEquals(miss.size(), d.added().size() + d.had());
                    assertTrue(en.groups().size() <= before + miss.size());
                }
                assertEquals(List.of(), s.sent);
                en.sameApi().settleNow();
                V1614LinesTest.check(en, all.stream().filter(x -> known.contains(x.exact())).toList(), "seed " + seed);
            } finally {
                bh.close();
                en.close();
            }
        });
    }
}
