package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch.Rule;
import themythofcrawl.model.QaItem;

/** V_16.14: the marks of a team end up the same on every computer, whoever changed what and whenever, and no decision gets lost. */
class V1614MarkSyncTest {
    /** The team sheet: the last one who writes wins, one clock for all. */
    static final class Hub {
        final Map<String, SyncRecord> records = new LinkedHashMap<>();
        long clock;

        Hub(long clock) {
            this.clock = clock;
        }

        void push(ProjectStore s, Runnable meanwhile) {
            List<SyncRecord> out = s.pending(), stamped = new ArrayList<>();
            for (SyncRecord r : out) {
                SyncRecord t = r.stamped(++clock);
                records.put(r.id(), t);
                stamped.add(t);
            }
            meanwhile.run();
            s.pushed(stamped);
        }

        void pull(ProjectStore s) {
            s.merge(new ArrayList<>(records.values()));
        }
    }

    static final class Person implements ProjectSync.Host {
        final String name;
        final Path ws;
        ProjectStore store;
        MarkSync sync;
        List<Rule> marks = new ArrayList<>();
        long changes;

        Person(Path dir, String name) {
            this.name = name;
            this.ws = dir.resolve(name).resolve("ws");
            this.store = ProjectStore.open(dir.resolve(name).resolve("prj"));
            this.sync = new MarkSync(store, this);
        }

        boolean late;

        void cycle(Hub hub, boolean online, Runnable meanwhile) {
            sync.run(name, ws);
            if (online) {
                hub.pull(store);
                sync.run(name, ws);
                if (late) {
                    return;                                  // the line went down, or somebody else was faster
                }
                hub.push(store, meanwhile);
            }
        }

        /** Burp closed and opened. */
        void restart() {
            store.saveRecords();
            Map<String, Object> kept = themythofcrawl.core.Json.parseObject(themythofcrawl.core.Json.write(sync.toMap()));
            store = ProjectStore.open(store.dir());
            sync = new MarkSync(store, this);
            sync.load(kept);
            changes = 0;
        }

        void set(Rule r) {
            marks.removeIf(x -> ApiIndex.id(x).equals(ApiIndex.id(r)));
            marks.add(r);
            changes++;
        }

        @Override public Path workspaceDir() { return ws; }
        @Override public void flush() { }
        @Override public boolean applyAnswer(String qaId, QaItem.Msg msg) { return false; }
        @Override public long marksChanged() { return changes; }

        @Override
        public List<Rule> marks(Path at, UnaryOperator<List<Rule>> change) {
            marks = new ArrayList<>(change.apply(List.copyOf(marks)));
            return List.copyOf(marks);
        }
    }

    static Rule mark(String prefix, String name, Set<String> yes, Set<String> keep) {
        return new Rule("*", prefix, name, List.of("", ""), yes, keep, Set.of("$"), false);
    }

    static Map<String, Rule> byId(Person p) {
        Map<String, Rule> m = new TreeMap<>();
        p.marks.forEach(r -> assertNull(m.put(ApiIndex.id(r), r), p.name + ": hai mẫu ở một chỗ"));
        return m;
    }

    private static void rounds(List<Person> all, Hub hub, int n) {
        for (int i = 0; i < n; i++) {
            all.forEach(p -> p.cycle(hub, true, () -> { }));
        }
    }

    @Test
    void aMarkReachesTheOthersAndGoesAwayAgain(@TempDir Path dir) {
        Hub hub = new Hub(System.currentTimeMillis());
        Person a = new Person(dir, "a"), b = new Person(dir, "b");
        a.set(mark("/api/users", "user", Set.of("an", "binh"), Set.of("export")));
        rounds(List.of(a, b), hub, 1);
        assertEquals(byId(a), byId(b));
        assertEquals(1, b.marks.size());

        // b keeps one more apart, a approves one more at the same time: both count
        b.set(mark("/api/users", "user", Set.of("an", "binh"), Set.of("export", "me")));
        a.set(mark("/api/users", "user", Set.of("an", "binh", "chi"), Set.of("export")));
        rounds(List.of(a, b), hub, 2);
        assertEquals(byId(a), byId(b));
        assertEquals(Set.of("export", "me"), a.marks.get(0).keep());
        assertEquals(Set.of("an", "binh", "chi"), a.marks.get(0).yes());

        // another workspace of the same project, without marks: that is not "removed"
        b.marks.clear();
        b.sync.load(Map.of());
        b.changes = 0;
        rounds(List.of(b, a), hub, 1);
        assertEquals(1, a.marks.size());
        assertEquals(byId(a), byId(b));

        a.marks.clear();
        a.changes++;
        rounds(List.of(a, b), hub, 2);
        assertEquals(List.of(), b.marks);
        assertEquals(List.of(), a.marks);
        assertTrue(hub.records.values().iterator().next().deleted());
    }

    /** V_16.16: taken back and made again before the next exchange: what was approved the first time stays gone, for everybody. */
    @Test
    void madeAgainBeforeTheNextExchange(@TempDir Path dir) {
        Hub hub = new Hub(System.currentTimeMillis());
        Person a = new Person(dir, "a"), b = new Person(dir, "b");
        a.set(mark("/api/products", "id", Set.of("ao", "quan", "giay"), Set.of()));
        rounds(List.of(a, b), hub, 1);
        assertEquals(Set.of("ao", "quan", "giay"), b.marks.get(0).yes());

        // undone, then only two of them, and only in front of "reviews"
        a.set(new Rule("*", "/api/products", "id", List.of("", ""), Set.of("ao", "quan"), Set.of(), Set.of("reviews"), false));
        rounds(List.of(a, b), hub, 2);
        assertEquals(Set.of("ao", "quan"), a.marks.get(0).yes());
        assertEquals(Set.of("reviews"), a.marks.get(0).next());
        assertEquals(byId(a), byId(b));

        // undone, then all kept apart
        a.set(new Rule("*", "/api/products", "id", List.of("", ""), Set.of(), Set.of("ao", "quan"), Set.of(), false));
        rounds(List.of(a, b), hub, 2);
        assertEquals(Set.of(), a.marks.get(0).yes());
        assertEquals(Set.of(), a.marks.get(0).next());
        assertEquals(byId(a), byId(b));

        // one more value is no new start: what b approves at the same time counts
        a.set(mark("/api/users", "user", Set.of("an"), Set.of()));
        rounds(List.of(a, b), hub, 1);
        a.set(mark("/api/users", "user", Set.of("an", "chi"), Set.of()));
        b.set(mark("/api/users", "user", Set.of("an", "binh"), Set.of()));
        rounds(List.of(a, b), hub, 2);
        assertEquals(Set.of("an", "binh", "chi"), byId(a).get(ApiIndex.id(mark("/api/users", "user", Set.of(), Set.of()))).yes());
        assertEquals(byId(a), byId(b));
    }

    /** One approves, one keeps apart, at the same time: apart, on both sides. */
    @Test
    void apartWins(@TempDir Path dir) {
        for (int first = 0; first < 2; first++) {
            Hub hub = new Hub(System.currentTimeMillis());
            Person a = new Person(dir.resolve("" + first), "a"), b = new Person(dir.resolve("" + first), "b");
            a.set(mark("/api/users", "user", Set.of("an"), Set.of()));
            rounds(List.of(a, b), hub, 2);
            a.set(mark("/api/users", "user", Set.of("an", "export"), Set.of()));
            b.set(mark("/api/users", "user", Set.of("an"), Set.of("export")));
            rounds(first == 0 ? List.of(a, b) : List.of(b, a), hub, 3);
            assertEquals(byId(a), byId(b));
            assertEquals(Set.of("export"), a.marks.get(0).keep());
            assertEquals(Set.of("an"), a.marks.get(0).yes());
        }
    }

    /** Values that join by themselves are not worth a message each time, and never start an endless exchange. */
    @Test
    void valuesThatJoinedByThemselvesStayQuiet(@TempDir Path dir) {
        Hub hub = new Hub(System.currentTimeMillis());
        Person a = new Person(dir, "a"), b = new Person(dir, "b");
        a.set(mark("/api/users", "user", Set.of("an"), Set.of()));
        rounds(List.of(a, b), hub, 2);
        long at = hub.clock;
        a.marks = new ArrayList<>(List.of(mark("/api/users", "user", Set.of("an", "u1", "u2"), Set.of())));
        b.marks = new ArrayList<>(List.of(mark("/api/users", "user", Set.of("an", "u3"), Set.of())));
        rounds(List.of(a, b), hub, 3);
        assertEquals(at, hub.clock, "không ai sửa gì mà vẫn gửi");
        assertEquals(Set.of("an", "u1", "u2"), a.marks.get(0).yes(), "không được mất cái đã chứng minh");
    }

    /** A mark with thousands of values: what is sent fits into a cell, nothing is taken away here, nobody sends for ever. */
    @Test
    void thousandsOfValues(@TempDir Path dir) {
        Hub hub = new Hub(System.currentTimeMillis());
        Person a = new Person(dir, "a"), b = new Person(dir, "b");
        Set<String> many = new TreeSet<>();
        for (int i = 0; i < 6000; i++) {
            many.add("nguoi-dung-" + i);
        }
        a.set(mark("/api/users", "user", many, Set.of("export")));
        rounds(List.of(a, b), hub, 3);
        assertEquals(6000, a.marks.get(0).yes().size());
        assertEquals(Set.of("export"), b.marks.get(0).keep());
        assertTrue(b.marks.get(0).yes().size() > 500);
        hub.records.values().forEach(r -> assertTrue(themythofcrawl.core.Json.write(r.data()).length() < 45_000));
        long at = hub.clock;
        rounds(List.of(a, b), hub, 3);
        assertEquals(at, hub.clock);
    }

    /**
     * Three to four people, any order, computers offline, changes while the exchange is running, clocks that are wrong, Burp closed
     * and opened. In the end all have the same; a value somebody kept apart is apart unless somebody who knew that approved it.
     */
    @Test
    void anyOrderEndsUpTheSame(@TempDir Path dir) {
        int from = Integer.getInteger("from", 1), runs = Integer.getInteger("runs", 400);
        List<String> bad = java.util.Collections.synchronizedList(new ArrayList<>());
        java.util.stream.IntStream.range(from, from + runs).parallel().forEach(seed -> {
            try {
                play(seed, dir.resolve("s" + seed));
            } catch (Throwable t) {
                String s = t.toString();
                bad.add("lượt " + seed + ": " + s.substring(0, Math.min(900, s.length())));
            }
        });
        assertTrue(bad.isEmpty(), bad.size() + " lỗi, ví dụ " + bad.stream().limit(3).toList());
    }

    private static final List<String> NAMES = List.of("user", "id"), VALUES = List.of("an", "binh", "chi", "export", "me", "new");
    private static final List<String> PLACES = List.of("/api/users", "/api/{x}/docs");

    private static void play(int seed, Path dir) {
        Random rnd = new Random(seed);
        Hub hub = new Hub(System.currentTimeMillis() + (rnd.nextInt(3) - 1) * 3_600_000L);
        List<Person> all = new ArrayList<>();
        for (int i = 0; i < 2 + rnd.nextInt(3); i++) {
            all.add(new Person(dir, "p" + i));
        }
        boolean removals = rnd.nextBoolean(), names = rnd.nextBoolean();
        Map<String, Integer> kept = new HashMap<>(), approved = new HashMap<>();
        for (int step = 0; step < 25; step++) {
            Person p = all.get(rnd.nextInt(all.size()));
            int what = rnd.nextInt(10);
            if (what < 4) {
                change(rnd, p, removals, names, kept, approved);
            } else if (what == 4) {
                p.restart();
            } else {
                p.late = rnd.nextInt(4) == 0;
                if (rnd.nextInt(4) == 0) {                   // two exchange at the same time: q reads before p writes, and writes after it
                    Person q = all.get(rnd.nextInt(all.size()));
                    if (q != p) {
                        q.late = true;
                        q.cycle(hub, true, () -> { });
                        p.cycle(hub, true, () -> { });
                        hub.push(q.store, () -> { });
                        continue;
                    }
                }
                p.cycle(hub, rnd.nextInt(4) > 0, () -> {
                    if (rnd.nextInt(4) == 0) {
                        change(rnd, p, removals, names, kept, approved);
                    }
                });
            }
        }
        all.forEach(p -> p.late = false);
        rounds(all, hub, 3);
        long at = hub.clock;
        Map<String, Rule> first = byId(all.get(0));
        for (Person p : all) {
            Map<String, Rule> mine = byId(p);
            assertEquals(first.keySet(), mine.keySet(), p.name);
            first.forEach((k, r) -> assertEquals(r, mine.get(k), p.name));
        }
        rounds(all, hub, 2);
        assertEquals(at, hub.clock, "vẫn còn gửi qua gửi lại");
        if (!removals && !names) {
            // nobody took anything back: every place marked is marked, every value kept apart is apart, the others are approved
            Set<String> said = new TreeSet<>(kept.keySet());
            said.addAll(approved.keySet());
            for (String s : said) {
                String place = s.substring(0, s.indexOf('\n')), v = s.substring(s.indexOf('\n') + 1);
                Rule r = first.get(place);
                assertNotNull(r, "mất mẫu " + place);
                assertEquals(kept.containsKey(s), r.keep().contains(v), "giữ riêng " + s);
                assertEquals(!kept.containsKey(s), r.yes().contains(v), "đã duyệt " + s);
            }
        }
    }

    private static void change(Random rnd, Person p, boolean removals, boolean names, Map<String, Integer> kept, Map<String, Integer> approved) {
        if (removals && !p.marks.isEmpty() && rnd.nextInt(4) == 0) {
            p.marks.remove(rnd.nextInt(p.marks.size()));
            p.changes++;
            return;
        }
        String prefix = PLACES.get(rnd.nextInt(PLACES.size())), name = names ? NAMES.get(rnd.nextInt(NAMES.size())) : "id";
        Rule r = p.marks.stream().filter(x -> x.prefix().equals(prefix) && x.name().equals(name)).findFirst().orElse(mark(prefix, name, Set.of(), Set.of()));
        Set<String> yes = new TreeSet<>(r.yes()), keep = new TreeSet<>(r.keep());
        for (int i = 0; i <= rnd.nextInt(3); i++) {
            String v = VALUES.get(rnd.nextInt(VALUES.size())), k = ApiIndex.id(r) + "\n" + v;
            if (rnd.nextInt(3) == 0) {
                yes.remove(v);
                keep.add(v);
                kept.put(k, 1);
            } else if (!keep.contains(v)) {
                yes.add(v);
                approved.put(k, 1);
            }
        }
        p.set(new Rule("*", prefix, name, r.pieces(), yes, keep, r.next(), r.all()));
    }

    /** The clock of this computer is ahead: what the others write later still arrives, and a change made while sending is sent. */
    @Test
    void wrongClockAndChangeWhileSending(@TempDir Path dir) {
        long now = System.currentTimeMillis();
        ProjectStore s = ProjectStore.open(dir.resolve("prj"));
        s.putLocal(SyncRecord.of("note:R1", "a", "", Map.of("row", "R1", "note", "một"), "a"));
        List<SyncRecord> out = s.pending();
        s.putLocal(SyncRecord.of("note:R1", "a", "", Map.of("row", "R1", "note", "hai"), "a"));
        s.pushed(List.of(out.get(0).stamped(now - 3_600_000)));
        assertEquals("hai", s.record("note:R1").str("note"));
        assertEquals(1, s.pending().size(), "sửa trong lúc đang gửi phải còn chờ gửi");
        assertEquals(now - 3_600_000, s.pending().get(0).base());
        s.pushed(List.of(s.pending().get(0).stamped(now - 3_500_000)));
        assertEquals(0, s.pending().size());
        s.merge(List.of(new SyncRecord("note:R1", "note", "b", "", Map.of("row", "R1", "note", "ba"), now - 3_400_000, "b", false, now - 3_500_000)));
        assertEquals("ba", s.record("note:R1").str("note"), "đồng hồ máy này chạy trước thì vẫn phải nhận được");
    }
}
