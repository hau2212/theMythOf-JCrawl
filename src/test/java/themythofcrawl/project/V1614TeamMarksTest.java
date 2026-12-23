package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.V1614LinesTest;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMarks;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.ApiMatch.Rule;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.Service;
import themythofcrawl.store.FileStorage;

/** V_16.14: several people crawl one site, each with their own JCrawl, and mark what changes in the paths. */
class V1614TeamMarksTest {
    /** One person: a workspace and the project's records, connected the way ProjectService does it. */
    static final class Person implements ProjectSync.Host {
        final String name;
        final Path ws;
        final ProjectStore store;
        final MarkSync marks;
        final Engine e;
        final List<SiteTraffic.Sent> seen = new ArrayList<>();
        Path open;

        Person(Path dir, String name) {
            this.name = name;
            this.ws = dir.resolve(name).resolve("ws");
            this.open = ws;
            this.store = ProjectStore.open(dir.resolve(name).resolve("prj"));
            this.marks = new MarkSync(store, this);
            this.e = V1614LinesTest.engine(new FileStorage(ws, "ws"));
        }

        void capture(SiteTraffic.Sent c) {
            V1614LinesTest.capture(e, c);
            seen.add(c);
        }

        void cycle(V1614MarkSyncTest.Hub hub) {
            marks.run(name, ws);
            hub.pull(store);
            marks.run(name, ws);
            hub.push(store, () -> { });
        }

        Set<String> decisions() {
            Set<String> out = new TreeSet<>();
            e.sameApi().index().rules().forEach(r -> out.add(ApiIndex.id(r) + " giữ riêng " + new TreeSet<>(r.keep()) + (r.all() ? " tất cả" : "")));
            return out;
        }

        @Override public Path workspaceDir() { return open; }
        @Override public void flush() { e.flush(); }
        @Override public boolean applyAnswer(String qaId, QaItem.Msg msg) { return false; }
        @Override public List<String> patterns() { return e.pathPatterns(); }
        @Override public void patternsChanged(Set<String> add, Set<String> remove) { e.sameApi().teamPatterns(add, remove); }
        @Override public long marksChanged() { return e.sameApi().marksChanged(); }
        @Override public List<Rule> marks(Path at, UnaryOperator<List<Rule>> change) { return e.sameApi().changeMarks(() -> at.equals(open), change); }
    }

    @Test
    void everybodySeesTheSameApis(@TempDir Path dir) {
        int from = Integer.getInteger("from", 1), sites = Integer.getInteger("sites", 8);
        List<String> bad = Collections.synchronizedList(new ArrayList<>());
        IntStream.range(from, from + sites).parallel().forEach(seed -> {
            List<Person> all = new ArrayList<>();
            try {
                play(seed, dir.resolve("s" + seed), all);
            } catch (Throwable t) {
                StackTraceElement at = java.util.Arrays.stream(t.getStackTrace()).filter(x -> x.getClassName().startsWith("themythofcrawl")).findFirst().orElse(null);
                bad.add("trang " + seed + ": " + t.toString().substring(0, Math.min(900, t.toString().length())) + " @" + at);
            } finally {
                all.forEach(p -> p.e.close());
            }
        });
        assertTrue(bad.isEmpty(), bad.size() + " lỗi, ví dụ " + bad.stream().limit(3).toList());
        assertTrue(DIFFER.get() < 12 * sites, "quá nhiều chỗ khác nhau: " + DIFFER.get());
    }

    private static final java.util.concurrent.atomic.AtomicInteger DIFFER = new java.util.concurrent.atomic.AtomicInteger();

    private static String key(Person p, SiteTraffic.Sent c) {
        return p.e.sameApi().key(c.method(), new Service(c.host(), 443, true), c.path(), c.request());
    }

    /** This computer has a question about a piece of the path of the call. */
    private static boolean asked(Person p, SiteTraffic.Sent c) {
        String[] k = key(p, c).split("\\|", 3), at = k[2].split("/", -1), path = ApiIndex.clean(c.path()).split("/", -1);
        StringBuilder prefix = new StringBuilder();
        for (int i = 1; i < path.length && i < at.length; i++) {
            String v = ApiMatch.decode(path[i]), before = prefix.toString();
            if (p.e.sameApi().index().asks().stream().anyMatch(q -> q.prefix().equals(before) && (q.values().contains(v) || q.apart().containsKey(v)))) {
                return true;
            }
            prefix.append('/').append(at[i]);
        }
        return false;
    }

    private static void play(int seed, Path dir, List<Person> all) {
        Random rnd = new Random(seed);
        V1614MarkSyncTest.Hub hub = new V1614MarkSyncTest.Hub(System.currentTimeMillis());
        for (int i = 0; i < 2 + rnd.nextInt(2); i++) {
            all.add(new Person(dir, "p" + i));
        }
        List<SiteTraffic.Sent> traffic = new ArrayList<>(SiteTraffic.of(seed));
        Collections.shuffle(traffic, rnd);
        for (Person p : all) {                               // everybody has seen another part of the site
            traffic.stream().filter(c -> rnd.nextInt(3) > 0).forEach(p::capture);
            p.e.sameApi().settleNow();
        }
        for (int step = 0; step < 14; step++) {
            Person p = all.get(rnd.nextInt(all.size()));
            ApiIndex index = p.e.sameApi().index();
            List<Rule> now = new ArrayList<>(index.rules());
            List<ApiMatch.Ask> asks = index.asks();
            switch (rnd.nextInt(5)) {
                case 0, 1 -> {
                    if (!asks.isEmpty()) {
                        ApiMarks.join(now, asks.get(rnd.nextInt(asks.size())).rule(rnd.nextBoolean() ? "x" : "ten"));
                        p.e.sameApi().setMarks(now, "đánh dấu");
                    }
                }
                case 2 -> {                                  // one value is another API after all
                    if (!now.isEmpty()) {
                        int i = rnd.nextInt(now.size());
                        Rule r = now.get(i);
                        if (!r.yes().isEmpty()) {
                            Set<String> yes = new TreeSet<>(r.yes()), keep = new TreeSet<>(r.keep());
                            String v = new ArrayList<>(yes).get(rnd.nextInt(yes.size()));
                            yes.remove(v);
                            keep.add(v);
                            now.set(i, new Rule(r.host(), r.prefix(), r.name(), r.pieces(), yes, keep, r.next(), r.all()));
                            p.e.sameApi().setMarks(now, "giữ riêng");
                        }
                    }
                }
                case 3 -> {
                    if (!now.isEmpty() && rnd.nextInt(3) == 0) {
                        now.remove(rnd.nextInt(now.size()));
                        p.e.sameApi().setMarks(now, "bỏ dấu");
                    }
                }
                default -> p.cycle(hub);
            }
        }
        for (int i = 0; i < 4; i++) {
            all.forEach(p -> p.cycle(hub));
        }
        for (Person p : all) {
            p.e.sameApi().settleNow();
            V1614LinesTest.check(p.e, p.seen, "trang " + seed + ", " + p.name);
            assertEquals(all.get(0).decisions(), p.decisions(), p.name);
        }
        // the same calls on every computer: the same APIs, but for what one of them asks about and another has the proof for
        int differ = 0;
        for (Person p : all) {
            traffic.forEach(p::capture);
            p.e.sameApi().settleNow();
        }
        for (int i = 0; i < 2; i++) {
            all.forEach(p -> p.cycle(hub));
        }
        for (Person p : all) {
            p.e.sameApi().settleNow();
            Map<String, Set<String>> mine = V1614LinesTest.check(p.e, traffic, "trang " + seed + ", " + p.name + ", đủ");
            for (SiteTraffic.Sent c : traffic) {
                String here = key(p, c), there = key(all.get(0), c);
                assertTrue(here.equals(there) || asked(p, c) || asked(all.get(0), c),
                        "trang " + seed + ", " + c.path() + ": " + p.name + " " + here + ", máy đầu " + there + ", mà không máy nào hỏi");
                differ += here.equals(there) ? 0 : 1;
            }
            assertEquals(new TreeSet<>(p.e.groups().stream().map(g -> g.bookKey()).toList()), mine.keySet());
        }
        DIFFER.addAndGet(differ);
        long at = hub.clock;
        all.forEach(p -> p.cycle(hub));
        assertEquals(at, hub.clock, "vẫn còn gửi");
    }

    /** Another workspace is opened, or an old one that still compares the way of before: its marks are neither read nor changed. */
    @Test
    void otherWorkspacesStayAsTheyAre(@TempDir Path dir) {
        V1614MarkSyncTest.Hub hub = new V1614MarkSyncTest.Hub(System.currentTimeMillis());
        Person a = new Person(dir, "a"), b = new Person(dir, "b");
        try {
            a.e.sameApi().setMarks(List.of(V1614MarkSyncTest.mark("/api/users", "user", Set.of("an"), Set.of("export"))), "thử");
            a.cycle(hub);
            b.open = dir.resolve("khac");
            b.cycle(hub);
            assertEquals(List.of(), b.e.sameApi().index().rules());
            assertEquals(1, hub.records.size());
            b.open = b.ws;
            b.cycle(hub);
            assertEquals(a.decisions(), b.decisions());
        } finally {
            a.e.close();
            b.e.close();
        }
    }

    /** A pattern of someone who still has the version before: numbers and names go in, "export" is asked about, what is kept apart stays. */
    @Test
    void patternsOfAnOldVersion(@TempDir Path dir) {
        Person a = new Person(dir, "a");
        try {
            for (String v : List.of("11", "12", "nguyen.van.an", "export", "lan-anh")) {
                a.capture(SiteTraffic.sent("GET", "shop.test", "/api/khach/" + v, 200, "application/json", "{\"ten\":\"" + v + "\"}", null, Map.of(), v));
            }
            a.e.sameApi().setMarks(List.of(new Rule("*", "/api/khach", "id", List.of("", ""), Set.of("11"), Set.of("lan-anh"), Set.of("$"), false)), "thử");
            a.patternsChanged(Set.of("GET /api/khach/{id}"), Set.of());
            Rule r = a.e.sameApi().index().rules().get(0);
            assertTrue(r.yes().containsAll(Set.of("11", "12", "nguyen.van.an")), r.toString());
            assertFalse(r.yes().contains("export"), r.toString());
            assertEquals(Set.of("lan-anh"), r.keep());
            assertEquals(3, a.e.groups().size());
            V1614LinesTest.check(a.e, a.seen, "mẫu cũ");
            a.patternsChanged(Set.of(), Set.of("GET /api/khach/{id}"));
            assertEquals(List.of(), a.e.sameApi().index().rules());
            assertEquals(List.of(), a.e.pathPatterns());
            V1614LinesTest.check(a.e, a.seen, "bỏ mẫu cũ");
        } finally {
            a.e.close();
        }
    }

    /** The whole way: two JCrawls, their projects and the real script of the team sheet. */
    @Test
    void throughTheTeamSheet(@TempDir Path dir) throws Exception {
        V110SyncTest sheet = new V110SyncTest();
        Person a = new Person(dir, "a"), b = new Person(dir, "b");
        try {
            sheet.startHub(dir);
            for (String v : List.of("an", "binh", "export")) {
                for (Person p : List.of(a, b)) {
                    p.capture(SiteTraffic.sent("GET", "shop.test", "/api/users/" + v, 200, "application/json", "{\"ten\":\"x\",\"tuoi\":1}", null, Map.of(), v));
                }
            }
            a.e.sameApi().settleNow();
            b.e.sameApi().settleNow();
            assertEquals(3, b.e.groups().size());
            ProjectSync sa = new ProjectSync(sheet.store(a.ws, "a"), a), sb = new ProjectSync(sheet.store(b.ws, "b"), b);
            a.e.sameApi().setMarks(List.of(V1614MarkSyncTest.mark("/api/users", "user", Set.of("an", "binh"), Set.of("export"))), "thử");
            sa.cycle();
            assertEquals(ProjectSync.State.OK, sa.status().state(), sa.status().text());
            sb.cycle();
            assertEquals(ProjectSync.State.OK, sb.status().state(), sb.status().text());
            assertEquals(a.decisions(), b.decisions());
            assertEquals(2, b.e.groups().size(), "dòng của b đã đi theo");
            V1614LinesTest.check(b.e, b.seen, "b");
            assertTrue(TeamLog.of(sb.store().records(), sb.store().config()).stream()
                    .anyMatch(x -> x.by().equals("a") && x.text().equals("đánh dấu /api/users/{user}")));

            // both change it before they hear from each other; b's JCrawl is closed and opened in between
            b.e.sameApi().setMarks(List.of(V1614MarkSyncTest.mark("/api/users", "user", Set.of("an"), Set.of("binh", "export"))), "thử");
            a.e.sameApi().setMarks(List.of(V1614MarkSyncTest.mark("/api/users", "user", Set.of("an", "binh", "chi"), Set.of("export"))), "thử");
            sa.cycle();
            sb.close();
            sb = new ProjectSync(sheet.store(b.ws, "b"), b);
            sb.cycle();
            sa.cycle();
            assertEquals(a.decisions(), b.decisions());
            assertEquals(Set.of("binh", "export"), a.e.sameApi().index().rules().get(0).keep());
            assertEquals(3, a.e.groups().size());

            b.e.sameApi().setMarks(List.of(), "bỏ hết");
            sb.cycle();
            sa.cycle();
            assertEquals(List.of(), a.e.sameApi().index().rules());
            assertEquals(3, a.e.groups().size());
            V1614LinesTest.check(a.e, a.seen, "a");
            sa.close();
            sb.close();
        } finally {
            a.e.close();
            b.e.close();
            sheet.stop();
        }
    }
}
