package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;

/** V_16.22: "Kho ID" is saved, quick with many IDs, says the same as before, and every change of it can be taken back. */
class V1622IdPoolTest {
    private static final String ORDERS = "/api/orders";

    private static IdPool pool() {
        return new IdPool(ActionEngine::normalizePathTemplate);
    }

    private static IdPool.Seen seen(String how) {
        return new IdPool.Seen(how, "GET /api/orders", 200, 1_700_000_000_000L);
    }

    private static Map<String, Object> over(Map<String, Object> m) {
        return Json.parseObject(Json.write(m));
    }

    // ------------------------------------------------------------------ easy
    @Test
    void whatWasMadeHereComesFirstAlsoAfterAListNamedIt() {
        IdPool p = pool();
        p.add(ORDERS, "1", seen(IdPool.LISTED));
        p.add(ORDERS, "2", seen(IdPool.MADE));
        p.add(ORDERS, "3", seen(IdPool.LISTED));
        assertEquals(List.of("2", "3", "1"), p.live(ORDERS, null));
        p.add(ORDERS, "2", seen(IdPool.LISTED));                               // the page reads its list again right after the POST
        assertEquals(List.of("2", "3", "1"), p.live(ORDERS, null), "before, that made it one of many");
        assertEquals(IdPool.MADE, p.source(ORDERS, "2").how());
        assertEquals(List.of("3", "1"), p.live(ORDERS, "2"));
    }

    @Test
    void aFileKeepsEveryIdAndWhatIsGone() {
        IdPool p = pool();
        for (String id : List.of("5", "a,b", "say \"hi\"", "=1+1", "-7", "'x", "@a", "00012", "Đơn-1", "x;y")) {
            p.add(ORDERS, id, seen(IdPool.LISTED));
        }
        p.gone(ORDERS, "5");
        p.gone("/api/users", "9");
        p.gone(IdPool.ANY, "77");
        String csv = p.csv(e -> true);
        assertTrue(csv.startsWith("resource,id,status\n"), csv);
        assertFalse(csv.contains(",=1"), "a sheet would count it: " + csv);
        ActionEngine a = new ActionEngine();
        assertEquals(12, a.importPoolCsv(csv));
        assertEquals(p.all(), Map.of(ORDERS, a.pool().all().get(ORDERS)));
        assertTrue(a.isConsumed(ORDERS, "5") && a.isConsumed("/api/users", "9") && a.isConsumed("/whatever", "77"));
        assertFalse(a.isConsumed(ORDERS, "a,b"));
        assertEquals(new HashSet<>(p.live(ORDERS, null)), new HashSet<>(a.pool().live(ORDERS, null)));
        assertEquals(2, a.importPoolCsv("\uFEFForders;101;alive\r\n\r\norders;102;consumed\r\nnothing\r\n"), "as Excel saves it here");
        assertTrue(a.isConsumed("orders", "102"));
        for (String odd : List.of("", ",", ",,", "\"", "\"a", "a", "resource,id,status", "\n\n", "a,\"b")) {
            Assertions.assertDoesNotThrow(() -> IdPool.read(odd), odd);
        }
        assertEquals(List.of(), IdPool.read(null));
    }

    @Test
    void entriesSayEverythingOnce() {
        IdPool p = pool();
        p.add(ORDERS, "1", seen(IdPool.LISTED));
        p.add(ORDERS, "2", null);
        p.gone(ORDERS, "2");
        p.gone(ORDERS, "3");
        p.gone("/api/users", "1");
        List<String> l = p.entries().stream().map(e -> e.family() + " " + e.id() + " " + e.how() + " " + e.gone()).toList();
        assertEquals(List.of("/api/orders 2  true", "/api/orders 1 danh sách false", "/api/orders 3  true", "/api/users 1  true"), l);
        assertEquals(Set.of(ORDERS, "/api/users"), p.kindsKnown());
    }

    // ------------------------------------------------------------------ saved
    @Test
    void savedAndReadAgainItIsTheSame() {
        for (int seed = 0; seed < 60; seed++) {
            IdPool p = pool();
            walk(p, null, new Random(seed), 200);
            IdPool q = pool();
            q.load(over(p.toMap()));
            assertEquals(p.entries(), q.entries(), "seed " + seed);
            assertEquals(p.all(), q.all());
            assertFalse(q.dirty() || p.dirty());
            assertEquals(Json.write(p.toMap().get("kinds")), Json.write(q.toMap().get("kinds")));
        }
    }

    @Test
    void nonsenseInTheFileIsLeftOut() {
        IdPool p = pool();
        for (String s : List.of("{}", "{\"kinds\":5,\"gone\":\"x\"}", "{\"kinds\":{\"/a\":{\"ids\":[1]}},\"gone\":{\"/a\":7}}",
                "{\"kinds\":{\"/a\":[5,null,{\"ids\":7},{\"how\":4,\"ids\":[null,{},[],\"\"]}]},\"gone\":{\"/a\":[null,{}]}}")) {
            p.load(Json.parseObject(s));
            assertEquals(List.of(), p.entries(), s);
        }
        p.load(Json.parseObject("{\"kinds\":{\"/A\":[{\"how\":\"tạo mới\",\"ids\":[7,\"8\"]}]},\"gone\":{\"/a\":[8]}}"));
        assertEquals(List.of("7"), p.live("/a", null));
        p.load(null);
        assertTrue(p.all().isEmpty() && !p.isGone("8"));
    }

    @Test
    void aBigListIsFewBytes() {
        IdPool p = pool();
        for (int i = 0; i < 4000; i++) {
            p.add(ORDERS, String.valueOf(1_000_000 + i), new IdPool.Seen(IdPool.LISTED, "GET /api/orders", 200, 1_700_000_000_000L + i / 100));
        }
        assertTrue(Json.write(p.toMap()).length() < 60_000, "ten bytes an ID: " + Json.write(p.toMap()).length());
    }

    // ------------------------------------------------------------------ as before
    /** The new pool and the one of V_16.21 are told the same and asked the same. */
    @Test
    void itSaysWhatItSaidBefore() {
        for (int seed = 0; seed < 300; seed++) {
            Random r = new Random(seed);
            IdPool now = pool();
            PoolAsItWas was = new PoolAsItWas(ActionEngine::normalizePathTemplate);
            walk(now, was, r, 120);
            for (String k : KINDS) {
                for (String but : new String[] {null, "3", "u7"}) {
                    List<String> a = was.live(k, but), b = now.live(k, but), own = was.getAllResourceLiveIds().getOrDefault(IdPool.kind(k), List.of());
                    String at = "seed " + seed + " " + k + " but " + but;
                    assertEquals(new HashSet<>(a), new HashSet<>(b), at);
                    assertEquals(a.size(), b.size(), at);
                    assertEquals(a.stream().filter(own::contains).toList(), b.subList(0, (int) b.stream().filter(own::contains).count()), at);
                }
                for (String id : IDS) {
                    assertEquals(was.isConsumed(k, id), now.isGone(k, id), "seed " + seed + " " + k + " " + id);
                }
            }
            for (String id : IDS) {
                assertEquals(was.isConsumed(id), now.isGone(id));
            }
            was.getAllResourceLiveIds().forEach((k, l) -> assertEquals(l, now.all().getOrDefault(k, List.of())));
        }
    }

    private static final List<String> KINDS = List.of("/api/orders", "/api/users", "/shops/3/orders", "/shops/{id}/orders", "/shops/4/orders", "orders", "order", "users", "/v2/users",
            "/API/Orders", "default");
    private static final List<String> IDS = List.of("1", "2", "3", "4", "5", "u7", "u8", "u9");

    private static void walk(IdPool now, PoolAsItWas was, Random r, int steps) {
        Set<String> made = new HashSet<>();
        for (int i = 0; i < steps; i++) {
            String k = KINDS.get(r.nextInt(KINDS.size())), id = IDS.get(r.nextInt(IDS.size()));
            switch (r.nextInt(8)) {
                case 0, 1, 2 -> {
                    String how = r.nextInt(3) == 0 ? IdPool.MADE : IdPool.LISTED;
                    if (!how.equals(IdPool.MADE) && made.contains(IdPool.kind(k) + id)) {
                        how = IdPool.MADE;                                      // the one thing that is different on purpose
                    }
                    if (how.equals(IdPool.MADE)) {
                        made.add(IdPool.kind(k) + id);
                    }
                    now.add(k, id, new IdPool.Seen(how, "GET " + k, 200, 1000L * i));
                    if (was != null) {
                        was.addLiveId(k, id, how, "GET " + k, 200);
                    }
                }
                case 3 -> {
                    if (!made.contains(IdPool.kind(k) + id)) {
                        now.add(k, id, null);
                        if (was != null) {
                            was.addLiveId(k, id);
                        }
                    }
                }
                case 4 -> {
                    now.gone(k, id);
                    if (was != null) {
                        was.markConsumed(k, id);
                    }
                }
                case 5 -> {
                    if (r.nextInt(4) == 0) {
                        now.gone(IdPool.ANY, id);
                        if (was != null) {
                            was.markConsumed(id);
                        }
                    }
                }
                case 6 -> {
                    now.back(id);
                    if (was != null) {
                        was.restoreConsumed(id);
                    }
                }
                default -> {
                    if (r.nextInt(3) == 0) {
                        now.remove(k, id);
                        made.remove(IdPool.kind(k) + id);
                        if (was != null) {
                            was.removeLiveId(k, id);
                            was.liveIdSources.remove(IdPool.kind(k) + "|" + id);
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ hard
    @Test
    void oldOnesMakeRoomAndWhatWasMadeHereStays() {
        IdPool p = pool();
        p.add(ORDERS, "made", seen(IdPool.MADE));
        p.add(ORDERS, "typed", null);
        for (int i = 0; i < IdPool.PER_KIND + 500; i++) {
            p.add(ORDERS, "n" + i, seen(IdPool.LISTED));
        }
        List<String> l = p.live(ORDERS, null);
        assertEquals(IdPool.PER_KIND, l.size());
        assertEquals("made", l.get(0));
        assertTrue(l.contains("typed") && l.contains("n" + (IdPool.PER_KIND + 499)) && !l.contains("n0"));
        for (int k = 0; k < 20; k++) {
            for (int i = 0; i < 3_000; i++) {
                p.add("/k" + (char) ('a' + k), "i" + i, seen(IdPool.LISTED));
            }
        }
        int all = p.all().values().stream().mapToInt(List::size).sum();
        assertEquals(IdPool.IN_ALL, all);
        assertTrue(p.all().get(ORDERS).contains("made"));
        assertEquals("i2999", p.live("/kt", null).get(0));
    }

    /** Before, each new ID was looked for in the whole list and the list was copied: 20,000 took minutes. */
    @Test
    @Speed
    void manyIdsAreQuick() {
        Assertions.assertTimeout(Duration.ofSeconds(8), () -> {
            IdPool p = pool();
            for (int round = 0; round < 6; round++) {
                for (int i = 0; i < 20_000; i++) {
                    p.add(ORDERS, String.valueOf(i), seen(IdPool.LISTED));
                }
            }
            for (int i = 0; i < 20_000; i++) {
                p.gone("/shops/" + i % 50 + "/orders", String.valueOf(i));
            }
            for (int i = 0; i < 20; i++) {
                p.live(ORDERS, "5");
                p.entries();
                p.toMap();
            }
        });
    }

    @Test
    void everyChangeCanBeTakenBackAndWhatCameSinceStays() {
        for (int seed = 0; seed < 200; seed++) {
            Random r = new Random(seed);
            IdPool p = pool();
            walk(p, null, r, 60);
            String was = Json.write(p.toMap());
            IdPool.Moment before = p.moment();
            walk(p, null, r, 1 + r.nextInt(12));
            IdPool.Moment after = p.moment();
            p.undo(before, after);
            assertEquals(was, Json.write(p.toMap()), "seed " + seed);
        }
        IdPool p = pool();
        List.of("1", "2", "3").forEach(id -> p.add(ORDERS, id, seen(IdPool.LISTED)));
        p.gone(ORDERS, "1");
        IdPool.Moment before = p.moment();
        p.remove(ORDERS, "2");
        p.back("1");
        IdPool.Moment after = p.moment();
        p.add(ORDERS, "4", seen(IdPool.MADE));                                  // the browser goes on
        p.gone(ORDERS, "3");
        p.undo(before, after);
        assertEquals(List.of("4", "2"), p.live(ORDERS, null));
        assertTrue(p.isGone(ORDERS, "1") && p.isGone(ORDERS, "3"));
    }

    @Test
    void twoComputersTogetherKnowWhatEachKnew() {
        IdPool a = pool(), b = pool();
        a.add(ORDERS, "1", seen(IdPool.LISTED));
        a.add(ORDERS, "2", seen(IdPool.MADE));
        b.add(ORDERS, "1", seen(IdPool.MADE));
        b.add(ORDERS, "3", seen(IdPool.LISTED));
        b.add("/api/users", "9", null);
        b.gone(ORDERS, "2");
        Map<String, Object> both = IdPool.join(over(a.toMap()), over(b.toMap()));
        IdPool c = pool();
        c.load(over(both));
        assertEquals(List.of("3", "1"), c.live(ORDERS, null));
        assertEquals(List.of("9"), c.live("/api/users", null));
        assertTrue(c.isGone(ORDERS, "2"));
        assertEquals(Json.write(both), Json.write(IdPool.join(both, over(b.toMap()))), "a second time changes nothing");
        assertEquals(Map.of(), IdPool.join(Map.of(), Map.of()));
    }

    /** Whoever knows the paths has a lock of its own, and holds it while telling the pool something: neither may wait for the other. */
    @Test
    void itNeverAsksAboutPathsWhileOthersWait() throws Exception {
        Object paths = new Object();
        IdPool p = new IdPool(x -> {
            synchronized (paths) {
                return ActionEngine.normalizePathTemplate(x);
            }
        });
        AtomicReference<Throwable> bad = new AtomicReference<>();
        List<Thread> all = new ArrayList<>();
        for (int t = 0; t < 4; t++) {
            int me = t;
            Thread th = new Thread(() -> {
                try {
                    Random r = new Random(me);
                    for (int i = 0; i < 4_000; i++) {
                        String k = "/shops/" + r.nextInt(5) + "/orders", id = String.valueOf(r.nextInt(300));
                        if (me % 2 == 0) {
                            synchronized (paths) {
                                p.add(k, id, seen(IdPool.LISTED));
                                p.gone(k, id);
                            }
                        } else if (i % 40 == 0) {
                            p.live("/shops/{id}/orders", null);
                            p.entries();
                            p.source(k, id);
                        } else {
                            p.isGone("/shops/{id}/orders", id);
                            p.back("/shops/{id}/orders", id);
                        }
                    }
                } catch (Throwable x) {
                    bad.set(x);
                }
            }, "JCrawl-test-pool");
            th.setDaemon(true);
            all.add(th);
            th.start();
        }
        for (Thread th : all) {
            th.join(20_000);
            assertFalse(th.isAlive(), "they wait for each other");
        }
        assertNull(bad.get(), () -> String.valueOf(bad.get()));
    }

    @Test
    void anotherWorkspaceStartsWithItsOwn() {
        ActionEngine a = new ActionEngine();
        a.addLiveId(ORDERS, "5", IdPool.LISTED, "GET /api/orders", 200);
        a.registerProducer(ORDERS, 7);
        Map<String, Object> saved = over(a.pool().toMap());
        a.open(null);
        assertEquals(List.of(), a.getAvailableLiveIds("/api/orders/1", "1"));
        assertNull(a.findProducerGid("/api/orders/1"), "API 7 is another one there");
        a.open(saved);
        assertEquals(List.of("5"), a.getAvailableLiveIds("/api/orders/1", "1"));
        ActionEngine.LiveIdSource s = a.liveIdSource(ORDERS, "5");
        assertNotNull(s);
        assertEquals("GET /api/orders", s.api());
        assertEquals(new LinkedHashSet<>(), a.getConsumedIds());
    }
}
