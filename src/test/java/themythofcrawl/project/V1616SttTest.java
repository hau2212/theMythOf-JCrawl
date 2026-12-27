package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.project.Numbers.Api;
import themythofcrawl.project.Numbers.Given;
import themythofcrawl.project.Numbers.How;
import themythofcrawl.project.Numbers.Num;

/** V_16.16 (D): the number of an API is given once, in the order found, and stays. */
class V1616SttTest {
    private static final How ALONE = new How(false, 0, false, false, true, 1_000_000);
    private static final How LIST = new How(false, 0, true, false, true, 1_000_000);

    private static Api api(String key, long at) {
        return new Api(key, at, false, true, 0);
    }

    private static Map<String, Num> keep(Map<String, Num> have, Given g) {
        Map<String, Num> out = new HashMap<>(have);
        g.write().forEach(n -> out.put(n.key(), n));
        return out;
    }

    private static Map<String, Integer> no(Given g) {
        Map<String, Integer> out = new TreeMap<>();
        g.shown().forEach((k, n) -> out.put(k, n.n()));
        return out;
    }

    @Test
    void theFirstFoundIsOneAndANewOneTakesTheNext() {
        Given a = Numbers.give(List.of(api("GET /b", 30), api("GET /a", 20), api("GET /c", 10)), Map.of(), ALONE);
        assertEquals(Map.of("GET /c", 1, "GET /a", 2, "GET /b", 3), no(a));
        Map<String, Num> have = keep(Map.of(), a);
        // found later but with an earlier time (another account of the project was added): the old numbers stay
        Given b = Numbers.give(List.of(api("GET /b", 30), api("GET /a", 20), api("GET /c", 10), api("GET /0", 5), api("GET /z", 40)), have, ALONE);
        assertEquals(Map.of("GET /c", 1, "GET /a", 2, "GET /b", 3, "GET /0", 4, "GET /z", 5), no(b));
        assertEquals(2, b.write().size());
        // the same again: nothing to write
        assertTrue(Numbers.give(List.of(api("GET /b", 30), api("GET /a", 20)), keep(have, b), ALONE).write().isEmpty());
    }

    @Test
    void aRemovedApiLeavesAGapAndGetsItsNumberBack() {
        List<Api> all = List.of(api("GET /a", 1), api("GET /b", 2), api("GET /c", 3));
        Map<String, Num> have = keep(Map.of(), Numbers.give(all, Map.of(), ALONE));
        Given gone = Numbers.give(List.of(all.get(0), api("GET /d", 9)), have, ALONE);
        assertEquals(Map.of("GET /a", 1, "GET /d", 4), no(gone));
        assertEquals(3, Numbers.give(all, keep(have, gone), ALONE).shown().get("GET /c").n());
        assertEquals(2, Numbers.gaps(gone.shown().values(), false));
    }

    @Test
    void markingAPartOfThePathKeepsTheSmallestNumberAndTakingItBackGivesAllBack() {
        List<Api> before = List.of(api("GET /x", 1), api("GET /shop/red/items", 2), api("GET /shop/blue/items", 3), api("POST /shop/red/items", 4),
                api("GET /shop/red/items/top", 5));
        Map<String, Num> have = keep(Map.of(), Numbers.give(before, Map.of(), ALONE));
        List<Api> marked = List.of(api("GET /x", 1), api("GET /shop/{colour}/items", 2), api("POST /shop/red/items", 4), api("GET /shop/red/items/top", 5));
        Given m = Numbers.give(marked, have, ALONE);
        assertEquals(Map.of("GET /x", 1, "GET /shop/{colour}/items", 2, "POST /shop/red/items", 4, "GET /shop/red/items/top", 5), no(m));
        Map<String, Num> after = keep(have, m);
        assertEquals(no(Numbers.give(before, have, ALONE)), no(Numbers.give(before, after, ALONE)));
        // one that was only ever seen under the mark: taken apart, one of them goes on with the number
        Map<String, Num> only = keep(Map.of(), Numbers.give(marked, Map.of(), ALONE));
        Given apart = Numbers.give(before, only, ALONE);
        assertEquals(1, apart.shown().values().stream().filter(n -> n.n() == only.get("GET /shop/{colour}/items").n()).count());
        assertEquals(5, new HashSet<>(no(apart).values()).size());
    }

    @Test
    void rowsOfTheExcelListKeepTheirNumberAndTheOthersCountWithAPlus() {
        List<Api> l = List.of(new Api("GET /std", 50, true, true, 0), new Api("GET /never", Long.MAX_VALUE, true, false, 0), api("GET /b", 20), api("GET /a", 10));
        Given g = Numbers.give(l, Map.of(), LIST);
        assertEquals("+1", Numbers.text(g.shown().get("GET /a"), true));
        assertEquals("+2", Numbers.text(g.shown().get("GET /b"), true));
        assertEquals(3, g.shown().get("GET /std").n());
        assertEquals(0, g.shown().get("GET /std").plus());
        assertFalse(g.shown().containsKey("GET /never"), "nobody called it: not found yet");
        // first crawled without a list, the list came later: what was found keeps its place
        Map<String, Num> have = keep(Map.of(), Numbers.give(List.of(api("GET /std", 50), api("GET /b", 20), api("GET /a", 10)), Map.of(), ALONE));
        Given later = Numbers.give(l, have, LIST);
        assertEquals(Map.of("GET /a", 1, "GET /b", 2, "GET /std", 3), no(later));
        assertEquals(2, later.shown().get("GET /b").plus());
    }

    @Test
    void twoComputersThatGaveOneNumberTwiceSettleItTheSameWay() {
        Map<String, Num> have = new HashMap<>();
        have.put("GET /a", new Num("GET /a", 1, 0, false, 10));
        have.put("GET /mine", new Num("GET /mine", 2, 0, false, 30));
        have.put("GET /theirs", new Num("GET /theirs", 2, 0, false, 20));
        have.put("GET /typed", new Num("GET /typed", 1, 0, true, 40));
        List<Api> all = List.of(api("GET /a", 1), api("GET /mine", 2), api("GET /theirs", 2), api("GET /typed", 3));
        Given g = Numbers.give(all, have, ALONE);
        assertEquals(1, g.shown().get("GET /typed").n());
        assertEquals(2, g.shown().get("GET /theirs").n(), "it had the number first");
        assertEquals(Set.of(3, 4), Set.of(g.shown().get("GET /a").n(), g.shown().get("GET /mine").n()));
        assertTrue(g.twice().isEmpty());
        // both typed by hand, or locked: nothing moves, both are reported
        have.put("GET /mine", new Num("GET /mine", 2, 0, true, 30));
        have.put("GET /theirs", new Num("GET /theirs", 2, 0, true, 20));
        assertEquals(Set.of("GET /mine", "GET /theirs"), Numbers.give(all, have, ALONE).twice());
        have.put("GET /mine", new Num("GET /mine", 2, 0, false, 30));
        have.put("GET /theirs", new Num("GET /theirs", 2, 0, false, 20));
        Given locked = Numbers.give(all, have, new How(false, 35, false, false, true, 1_000_000));
        assertEquals(2, locked.shown().get("GET /mine").n());
        assertTrue(locked.twice().containsAll(Set.of("GET /mine", "GET /theirs")));
    }

    @Test
    void inATeamEachComputerNumbersWhatItFound() {
        How member = new How(false, 0, false, true, false, 1_000_000), pic = new How(false, 0, false, true, true, 1_000_000);
        List<Api> all = List.of(api("GET /mine", 9), new Api("GET /theirs", 5, false, false, 999_999), api("GET /old", 1));
        Map<String, Num> have = Map.of("GET /old", new Num("GET /old", 1, 0, false, 1));
        for (How h : List.of(member, pic)) {
            Given g = Numbers.give(all, have, h);
            assertEquals(List.of("GET /mine"), g.write().stream().map(Num::key).toList());
            assertEquals(2, g.write().get(0).n(), "no gap for what the other one still has to number");
            assertEquals(3, g.shown().get("GET /theirs").n(), "shown, but not stored");
        }
        // they never did: the one who looks after the project does it
        How later = new How(false, 0, false, true, true, 999_999 + Numbers.WAIT_MS + 1);
        assertEquals(2, Numbers.give(all, have, later).write().size());
        assertEquals(3, Numbers.give(all, Map.of(), member).write().size(), "the very first time everything gets its number");
    }

    @Test
    void byHandANewApiWaits() {
        How hand = new How(true, 0, false, false, true, 5);
        Given g = Numbers.give(List.of(api("GET /a", 1), api("GET /b", 2)), Map.of("GET /a", new Num("GET /a", 7, 0, true, 1)), hand);
        assertEquals(Map.of("GET /a", 7), no(g));
        assertTrue(g.write().isEmpty());
    }

    @Test
    void renumberAndCloseShowWhatWouldChangeFirst() {
        Map<String, Num> now = new HashMap<>();
        now.put("a", new Num("a", 5, 0, false, 1));
        now.put("b", new Num("b", 2, 0, false, 1));
        now.put("c", new Num("c", 9, 0, true, 1));
        assertEquals(List.of(new Numbers.Change("b", 2, 1), new Numbers.Change("a", 5, 2), new Numbers.Change("c", 9, 3), new Numbers.Change("d", 0, 4)),
                Numbers.close(List.of("a", "b", "c", "d"), now, false));
        assertEquals(new Numbers.Change("c", 9, 1), Numbers.renumber(List.of("c", "a"), now, false).get(0));
    }

    @Test
    void aPastedListFindsItsApis() {
        List<String> keys = List.of("GET /api/users/{id}", "DELETE /api/users/{id}", "GET /api/users/{id}/orders", "POST /api/login", "GET /api/shop/red/items",
                "GET /api/shop/blue/items", "GET /api/only");
        String text = """
                STT\tMethod\tPath
                12\tGET\t/api/users/123
                13\tDELETE\thttps://app.example.test/api/users/{userId}
                3.0\tPOST\t/api/login?x=1

                21\t\t/api/only
                40\tGET\t/api/shop/{colour}/items
                50\tGET\t/api/khong/co
                """;
        List<Numbers.Pasted> p = Numbers.paste(text, keys);
        Map<Integer, String> got = new LinkedHashMap<>();
        p.forEach(x -> got.put(x.n(), x.key()));
        Map<Integer, String> want = new LinkedHashMap<>();
        want.put(12, "GET /api/users/{id}");
        want.put(13, "DELETE /api/users/{id}");
        want.put(3, "POST /api/login");
        want.put(21, "GET /api/only");
        want.put(40, "");                     // two could be meant: the user chooses
        want.put(50, "");
        assertEquals(want, got);
        assertEquals("GET /api/users/{id}", Numbers.paste("7;GET;/api/users/9", keys).get(0).key());
        assertEquals("GET /api/users/{id}", Numbers.paste("\"7\",\"GET\",\"/api/users/9\"", keys).get(0).key());
        assertEquals("GET /api/users/{id}", Numbers.paste("+7. GET /api/users/9", keys).get(0).key());
        assertTrue(Numbers.paste("chỉ là ghi chú\n\n7", keys).isEmpty());
        assertTrue(Numbers.paste(null, keys).isEmpty());
    }

    @Test
    void aStrangeStoredRecordDoesNoHarm() {
        List<SyncRecord> bad = List.of(SyncRecord.of("stt:GET /a", "x", "", Map.of("key", "GET /a", "n", "abc"), "x"),
                SyncRecord.of("stt:GET /b", "x", "", Map.of("key", "GET /b", "n", 99_999_999_999L), "x"),
                SyncRecord.of("stt:GET /c", "x", "", Map.of("n", 4), "x"), SyncRecord.of("stt:GET /d", "x", "", Map.of("key", "GET /d", "n", -3, "plus", 2), "x"),
                new Num("GET /e", 8, 3, true, 0).record("x"));
        Map<String, Num> m = Numbers.of(bad);
        assertEquals(Set.of("GET /d", "GET /e"), m.keySet());
        assertEquals(0, m.get("GET /d").n());
        assertTrue(m.get("GET /e").hand());
        assertEquals(8, m.get("GET /e").n());
    }

    /** Two computers of one team work for weeks: APIs come and go, parts are marked and taken apart, somebody types numbers. */
    @Test
    void nothingEverChangesANumberByItself() {
        for (long seed = 1; seed <= 400; seed++) {
            Random r = new Random(seed);
            Map<String, Num> store = new HashMap<>();
            Map<String, Integer> given = new HashMap<>();
            Set<String> there = new LinkedHashSet<>();
            Map<String, Long> first = new HashMap<>();
            boolean list = r.nextInt(3) == 0;
            long now = 1000;
            for (int step = 0; step < 60; step++) {
                now += 1 + r.nextInt(50);
                switch (r.nextInt(6)) {
                    case 0, 1, 2 -> {
                        for (int i = r.nextInt(4); i >= 0; i--) {
                            String k = (r.nextBoolean() ? "GET" : "POST") + " /p" + r.nextInt(6) + "/v" + r.nextInt(12) + "/x";
                            if (!there.contains(k) && there.stream().noneMatch(w -> Numbers.covers(w, k))) {
                                there.add(k);
                                first.putIfAbsent(k, now + r.nextInt(3) - 500L * r.nextInt(2));
                            }
                        }
                    }
                    case 3 -> {
                        if (!there.isEmpty()) {
                            there.remove(new ArrayList<>(there).get(r.nextInt(there.size())));
                        }
                    }
                    case 4 -> {                                        // a part is marked
                        String wide = (r.nextBoolean() ? "GET" : "POST") + " /p" + r.nextInt(6) + "/{v}/x";
                        List<String> in = there.stream().filter(k -> Numbers.covers(wide, k)).toList();
                        if (!in.isEmpty()) {
                            there.removeAll(in);
                            there.add(wide);
                            first.put(wide, in.stream().mapToLong(first::get).min().orElse(now));
                        }
                    }
                    default -> {                                       // and taken apart
                        there.stream().filter(k -> k.contains("{v}")).findFirst().ifPresent(k -> {
                            there.remove(k);
                            first.keySet().stream().filter(x -> Numbers.covers(k, x)).toList().forEach(there::add);
                        });
                    }
                }
                List<Api> apis = new ArrayList<>();
                for (String k : there) {
                    apis.add(new Api(k, first.get(k), false, true, 0));
                }
                java.util.Collections.shuffle(apis, r);
                Given g = Numbers.give(apis, store, new How(false, 0, list, false, true, now));
                store = keep(store, g);
                assertEquals(there.size(), g.shown().size(), "seed " + seed);
                assertEquals(there.size(), new HashSet<>(no(g).values()).size(), "a number twice, seed " + seed + " " + no(g));
                for (Map.Entry<String, Integer> e : no(g).entrySet()) {
                    Integer was = given.put(e.getKey(), e.getValue());
                    // two lines of one mark that both had been numbered through it: only then the later one gives way
                    if (was != null && !was.equals(e.getValue())) {
                        assertTrue(e.getKey().contains("/v") || e.getKey().contains("{v}"), "seed " + seed);
                        assertTrue(cause(e.getKey(), was, no(g), store), "seed " + seed + " step " + step + ": " + e.getKey() + " " + was + " > " + e.getValue());
                    }
                }
                Collection<Num> again = Numbers.give(apis, store, new How(false, 0, list, false, true, now)).write();
                assertTrue(again.isEmpty(), "asked again nothing moves, seed " + seed);
            }
        }
    }

    /** Its old number is now with a relative: the wide line it came from, or a value of it. */
    private static boolean cause(String key, int was, Map<String, Integer> now, Map<String, Num> store) {
        return now.entrySet().stream().anyMatch(e -> e.getValue() == was && !e.getKey().equals(key)
                && (Numbers.covers(e.getKey(), key) || Numbers.covers(key, e.getKey()) || store.keySet().stream().anyMatch(w -> Numbers.covers(w, key)
                && Numbers.covers(w, e.getKey()))));
    }

    @Test
    @Speed
    void fiveThousandApisAreNumberedAtOnce() {
        List<Api> l = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            l.add(api(Engine.endpointKey("GET", "/api/m" + i % 70 + "/k" + i), i));
        }
        long t = System.nanoTime();
        Given g = Numbers.give(l, Map.of(), ALONE);
        Map<String, Num> have = keep(Map.of(), g);
        List<Api> marked = new ArrayList<>();
        for (int i = 0; i < 70; i++) {
            marked.add(api("GET /api/m" + i + "/{k}", i));
        }
        Given m = Numbers.give(marked, have, ALONE);
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertEquals(5000, new HashSet<>(no(g).values()).size());
        for (int i = 0; i < 70; i++) {
            assertEquals(i + 1, m.shown().get("GET /api/m" + i + "/{k}").n());
        }
        assertTrue(ms < 4000, ms + " ms");
    }

    // ------------------------------------------------------------------ on two computers without a team
    private static Map<String, Numbers.Num> nums(Object... kv) {
        Map<String, Numbers.Num> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], new Numbers.Num((String) kv[i], (Integer) kv[i + 1], 0, false, 1));
        }
        return m;
    }

    private static Map<String, Integer> after(Map<String, Numbers.Num> mine, List<Numbers.Num> write) {
        Map<String, Integer> m = new java.util.TreeMap<>();
        mine.values().forEach(n -> m.put(n.key(), n.n()));
        write.forEach(n -> m.put(n.key(), n.n()));
        return m;
    }

    @Test
    void whatComesBackDoesNotChangeTheNumbersOfTheParent() {
        Map<String, Numbers.Num> base = nums("GET /a", 1, "GET /b", 2);
        Map<String, Numbers.Num> mine = nums("GET /a", 1, "GET /b", 2, "GET /pc", 3);
        Map<String, Numbers.Num> child = nums("GET /a", 1, "GET /b", 2, "GET /home", 3, "GET /home2", 4);
        Numbers.Joined j = Numbers.join(mine, child, base, 0, 5);
        assertEquals(Map.of("GET /a", 1, "GET /b", 2, "GET /pc", 3, "GET /home2", 4, "GET /home", 5), after(mine, j.write()));
        assertEquals(List.of(), j.kept());
        Map<String, Numbers.Num> merged = new java.util.LinkedHashMap<>(mine);
        j.write().forEach(n -> merged.put(n.key(), n));
        assertEquals(List.of(), Numbers.join(merged, child, base, 0, 6).write(), "a second time changes nothing");
    }

    @Test
    void aNumberChangedOnOneSideOnlyIsTaken() {
        Map<String, Numbers.Num> base = nums("GET /a", 1, "GET /b", 2, "GET /c", 3, "GET /d", 4);
        // the child swaps a and b and gives c the number 9; the parent gave d another one and so did the child
        Map<String, Numbers.Num> child = nums("GET /a", 2, "GET /b", 1, "GET /c", 9, "GET /d", 20);
        Map<String, Numbers.Num> mine = nums("GET /a", 1, "GET /b", 2, "GET /c", 3, "GET /d", 30);
        Numbers.Joined j = Numbers.join(mine, child, base, 0, 5);
        assertEquals(Map.of("GET /a", 2, "GET /b", 1, "GET /c", 9, "GET /d", 30), after(mine, j.write()));
        assertEquals(List.of("GET /d"), j.kept());
        Numbers.Joined locked = Numbers.join(mine, child, base, 77, 5);
        assertEquals(List.of(), locked.write(), "locked numbers stay");
        assertEquals(4, locked.kept().size());
        // the number is not free here: it stays, also what hangs on it
        Map<String, Numbers.Num> taken = nums("GET /a", 1, "GET /b", 2, "GET /c", 3, "GET /d", 4, "GET /pc", 9);
        Map<String, Numbers.Num> chain = nums("GET /a", 3, "GET /b", 2, "GET /c", 9, "GET /d", 4);
        Numbers.Joined k = Numbers.join(taken, chain, base, 0, 5);
        assertEquals(List.of(), k.write());
        assertEquals(List.of("GET /a", "GET /c"), k.kept());
    }

    @Test
    void theSameApiWrittenAnotherWayGetsNoSecondNumber() {
        Map<String, Numbers.Num> mine = nums("GET /u/1001/info", 5, "GET /x", 6);
        Numbers.Joined j = Numbers.join(mine, nums("GET /u/{id}/info", 5, "GET /new", 7), Map.of(), 0, 5);
        assertEquals(List.of("GET /new"), j.write().stream().map(Numbers.Num::key).toList(), "it goes on with the 5 once the mark is here too");
    }

    @Test
    void aCopyTakesTheNumbersOfItsParent() {
        Map<String, Numbers.Num> laptop = nums("GET /a", 1, "GET /old-child", 2, "GET /b", 3);
        Map<String, Numbers.Num> parent = nums("GET /a", 1, "GET /b", 2, "GET /c", 3, Numbers.REST, 40);
        Map<String, Integer> now = after(laptop, Numbers.adopt(laptop, parent, 5));
        assertEquals(1, now.get("GET /a"));
        assertEquals(2, now.get("GET /b"));
        assertEquals(3, now.get("GET /c"));
        assertEquals(41, now.get("GET /old-child"), "what is only here makes room, after everything the parent has");
        Numbers.Given g = Numbers.give(List.of(api("GET /a", 1), api("GET /b", 2), api("GET /c", 3), api("GET /new", 9)), new java.util.HashMap<>(parent), ALONE);
        assertEquals(41, g.shown().get("GET /new").n(), "a new one comes after the APIs that stayed on the other computer");
    }

    /** Split, work on both sides, come back, as often as it likes: one number each, and those of the parent never move by themselves. */
    @Test
    void anyTwoComputersEndWithOneNumberPerApi() {
        for (int seed = 0; seed < 600; seed++) {
            java.util.Random r = new java.util.Random(seed);
            Map<String, Numbers.Num> parent = new java.util.LinkedHashMap<>();
            int apis = 0;
            for (int round = 0; round < 3; round++) {
                apis = work(parent, r, apis, "p");
                Map<String, Numbers.Num> base = new java.util.LinkedHashMap<>(parent);
                Map<String, Numbers.Num> child = new java.util.LinkedHashMap<>(parent);
                apis = work(child, r, apis, "c");
                apis = work(parent, r, apis, "p");
                Map<String, Numbers.Num> before = new java.util.LinkedHashMap<>(parent);
                Numbers.Joined j = Numbers.join(parent, child, base, r.nextInt(6) == 0 ? 3 : 0, 5);
                j.write().forEach(n -> parent.put(n.key(), n));
                java.util.Set<Integer> seen = new java.util.HashSet<>();
                for (Numbers.Num n : parent.values()) {
                    assertTrue(n.n() > 0 && seen.add(n.n()), "seed " + seed + ": " + n);
                }
                assertTrue(parent.keySet().containsAll(child.keySet()), "seed " + seed);
                for (Numbers.Num n : before.values()) {
                    int now = parent.get(n.key()).n();
                    int there = child.containsKey(n.key()) ? child.get(n.key()).n() : -1, was = base.containsKey(n.key()) ? base.get(n.key()).n() : -1;
                    assertTrue(now == n.n() || now == there && was == n.n(), "seed " + seed + ": only a number changed by hand on the other side is taken");
                }
                for (String k : j.kept()) {
                    assertTrue(parent.get(k).n() != child.get(k).n(), "seed " + seed);
                }
            }
        }
    }

    private static int work(Map<String, Numbers.Num> m, java.util.Random r, int apis, String side) {
        for (int i = r.nextInt(6); i > 0; i--) {
            int next = 1 + m.values().stream().mapToInt(Numbers.Num::n).max().orElse(0);
            String k = "GET /" + side + apis++;
            m.put(k, new Numbers.Num(k, next, 0, false, 1));
        }
        List<String> keys = new java.util.ArrayList<>(m.keySet());
        for (int i = r.nextInt(3); i > 0 && !keys.isEmpty(); i--) {      // the user types a number, or swaps two
            String k = keys.get(r.nextInt(keys.size()));
            int v = 1 + r.nextInt(keys.size() + 4);
            for (Numbers.Num n : Numbers.store(Numbers.place(Map.of(k, v), m, false, r.nextBoolean(), 1 + m.values().stream().mapToInt(Numbers.Num::n).max().orElse(0)),
                    m, m, false, true, false, 1)) {
                m.put(n.key(), n);
            }
        }
        return apis;
    }
}
