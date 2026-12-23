package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.QaItem;
import themythofcrawl.store.FileStorage;

/** A workspace of V_16.13 is opened, looked at, and agreed to: what the preview says is what happens, and nothing is lost. */
class V1614MigrateTest {

    private static String raw(byte[] b) {
        return new String(b, java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    /** Captured with V_16.13 from the first request on. Returns the traffic that has a line in it. */
    private static List<SiteTraffic.Sent> before(Path ws, List<SiteTraffic.Sent> all) throws Exception {
        Engine e = V1614LinesTest.engine(new FileStorage(ws, "ws"));
        V1614LinesTest.capture(e, all.get(0));
        e.close();
        V1614LinesTest.asBefore(ws);
        e = V1614LinesTest.engine(new FileStorage(ws, "ws"));
        try {
            assertTrue(e.sameApi().old());
            for (SiteTraffic.Sent c : all.subList(1, all.size())) {
                V1614LinesTest.capture(e, c);
            }
            Set<String> has = new HashSet<>();
            e.allGroups().forEach(g -> has.add(raw(g.origRequest().bytes())));
            return all.stream().filter(c -> has.contains(raw(c.request()))).toList();
        } finally {
            e.close();
        }
    }

    private static void one(int seed, Path dir) throws Exception {
        Random r = new Random(seed);
        String site = "trang " + seed;
        List<SiteTraffic.Sent> all = new ArrayList<>(SiteTraffic.of(seed));
        Collections.shuffle(all, r);
        Path ws = dir.resolve("cu" + seed);
        List<SiteTraffic.Sent> seen = before(ws, all.subList(0, all.size() / 2));
        Map<String, String> home = new TreeMap<>();
        Map<String, byte[]> pics = new HashMap<>();
        Engine e = V1614LinesTest.engine(new FileStorage(ws, "ws"));
        try {
            assertTrue(e.sameApi().old(), site);
            for (int i = 0; i < 6; i++) {
                ApiGroup g = e.groups().get(r.nextInt(e.groups().size()));
                BugMark b = BugMark.create(BugMark.Type.OTHER, null, null, "", "lỗi " + i, "an");
                e.putBug(g, b);
                home.put(b.id(), SameApi.exact(g));
                ApiGroup h = e.groups().get(r.nextInt(e.groups().size()));
                byte[] pic = {(byte) 0x89, 'P', 'N', 'G', (byte) i, (byte) seed};
                String n = e.addQaImage(h, pic);
                pics.put(n, pic);
                QaItem q = QaItem.create(QaItem.Kind.QA, "hỏi " + i, List.of(n), "", "an");
                e.putQa(h, q);
                home.put(q.id(), SameApi.exact(h));
            }
            if (seed % 3 == 0) {                                 // a pattern of before, from a real path
                ApiGroup g = e.groups().get(r.nextInt(e.groups().size()));
                String p = SameApi.exact(g).substring(SameApi.exact(g).lastIndexOf('|') + 1);
                if (p.lastIndexOf('/') > 0) {
                    e.addPathPattern("*", p.substring(0, p.lastIndexOf('/')) + "/{ma}");
                }
            }
            for (ApiGroup g : e.groups()) {
                if (r.nextInt(12) == 0) {                        // the user's own work on this very request
                    g.setRoleOverride("USER", true);
                    e.touch(g);
                }
            }
            assertTrue(e.sameApi().old(), site);

            // looking changes nothing
            Map<Integer, String> lines = lines(e);
            SameApi.Preview p = e.sameApi().preview();
            assertEquals(lines, lines(e), site);
            assertTrue(e.sameApi().old(), site);
            assertEquals(e.groups().size(), p.before(), site);

            Map<Integer, String> keys = new HashMap<>();
            e.allGroups().forEach(g -> keys.put(g.gid(), g.bookKey()));

            // agreed: that is what happens
            Map<Integer, Integer> into = new TreeMap<>();
            p.into().forEach((o, l) -> l.forEach(c -> into.put(c.gid(), o.gid())));
            e.sameApi().upgrade();
            assertFalse(e.sameApi().old(), site);
            assertEquals(p.after(), e.groups().size(), site);
            Map<Integer, Integer> did = new TreeMap<>();
            e.hiddenGroups().stream().filter(g -> g.foldedInto() != 0).forEach(g -> did.put(g.gid(), g.foldedInto()));
            assertEquals(into, did, site);
            assertEquals(p.asks(), e.sameApi().index().asks().size(), site);
            for (ApiGroup g : p.apart()) {                       // no longer with the line it was a further capture of
                assertTrue(e.allGroups().stream().anyMatch(x -> keys.get(x.gid()).equals(keys.get(g.gid())) && !x.bookKey().equals(g.bookKey())), site + ": " + g.path());
            }
            whole(e, seen, home, pics, site);
            assertEquals(0, e.sameApi().upgrade(), site + ": một lần là đủ");

            // closed and opened: the same, and the next capture finds its line
            Map<Integer, String> now = lines(e);
            assertTrue(e.flush());
            e.open(new FileStorage(ws, "ws"));
            assertFalse(e.sameApi().old(), site);
            e.sameApi().awaitRead();
            e.sameApi().settleNow();
            assertEquals(now, lines(e), site + ", mở lại");
            whole(e, seen, home, pics, site + ", mở lại");
            int n = e.groups().size();
            seen.forEach(c -> V1614LinesTest.capture(e, c));
            e.sameApi().settleNow();
            assertTrue(e.groups().size() <= n, site + ", bắt lại");      // another reply to the same request may prove more
            whole(e, seen, home, pics, site + ", bắt lại");
        } finally {
            e.close();
        }
    }

    private static Map<Integer, String> lines(Engine e) {
        Map<Integer, String> m = new TreeMap<>();
        e.allGroups().forEach(g -> m.put(g.gid(), g.bookKey() + " " + g.dupNo() + " " + g.hidden() + " " + g.foldedInto() + " " + g.branch() + " "
                + g.bugs().size() + " " + g.qa().size() + " " + g.tags()));
        return m;
    }

    /** Every address is in one line of its API; what the user wrote is there with it. */
    private static void whole(Engine e, List<SiteTraffic.Sent> seen, Map<String, String> home, Map<String, byte[]> pics, String when) {
        Map<String, Integer> at = new HashMap<>();
        e.groups().forEach(g -> g.calls().forEach(c -> at.merge(c.id(), 1, Integer::sum)));
        seen.forEach(c -> assertEquals(1, at.getOrDefault(c.exact(), 0), when + ": " + c.exact()));
        home.forEach((id, address) -> {
            List<ApiGroup> l = e.allGroups().stream().filter(g -> g.bugs().stream().anyMatch(b -> b.id().equals(id)) || g.qa().stream().anyMatch(q -> q.id().equals(id))).toList();
            assertEquals(1, l.size(), when + ": " + id);
            assertFalse(l.get(0).hidden(), when + ": " + id + " bị ẩn");
            assertTrue(l.get(0).calls().stream().anyMatch(c -> c.id().equals(address)), when + ": " + id + " sang API khác");
            l.get(0).qa().forEach(q -> q.images().forEach(n -> assertArrayEquals(pics.get(n), e.qaImage(l.get(0), n), when + ": ảnh")));
        });
    }

    @Test
    void whatThePreviewSaysIsWhatHappens(@TempDir Path dir) {
        int from = Integer.getInteger("from", 0), runs = Integer.getInteger("runs", 15);
        List<String> bad = Collections.synchronizedList(new ArrayList<>());
        IntStream.range(from, from + runs).parallel().forEach(s -> {
            try {
                one(s, dir);
            } catch (Exception | AssertionError x) {
                StackTraceElement at = java.util.Arrays.stream(x.getStackTrace()).filter(t -> t.getClassName().startsWith("themythofcrawl")).findFirst().orElse(null);
                bad.add(x.toString().substring(0, Math.min(700, x.toString().length())) + " @" + at);
            }
        });
        assertTrue(bad.isEmpty(), bad.size() + " trang: " + String.join("\n", bad));
    }

    /** Until the user agrees, everything is compared as before: the same requests give the same lines as in V_16.13. */
    @Test
    void nothingChangesUntilTheUserAgrees(@TempDir Path dir) throws Exception {
        List<SiteTraffic.Sent> l = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            l.add(V1614ExcelRowTest.call("GET", "/api/orders/7000" + i, "{\"id\":7000" + i + ",\"total\":5}"));
        }
        before(dir.resolve("ws"), l);
        Engine e = V1614LinesTest.engine(new FileStorage(dir.resolve("ws"), "ws"));
        try {
            assertTrue(e.sameApi().old());
            int n = e.groups().size();
            assertEquals(5, n);
            V1614LinesTest.capture(e, V1614ExcelRowTest.call("GET", "/api/orders/70009", "{\"id\":70009,\"total\":5}"));
            e.sameApi().settleNow();
            assertEquals(6, e.groups().size());
            assertTrue(e.groups().stream().allMatch(g -> g.calls().isEmpty()));
            assertTrue(e.flush());
            e.open(new FileStorage(dir.resolve("ws"), "ws"));
            assertTrue(e.sameApi().old(), "vẫn là cách cũ sau khi đóng mở");
            SameApi.Preview p = e.sameApi().preview();
            assertEquals(6, p.before());
            assertEquals(1, p.after());
            assertEquals(5, p.folded());
            e.sameApi().upgrade();
            assertEquals(1, e.groups().size());
            assertEquals(6, e.groups().get(0).calls().size());
            assertEquals("/api/orders/{id}", e.sameApi().template(e.groups().get(0)));
            assertTrue(e.sameApi().index().asks().stream().map(ApiMatch.Ask::values).allMatch(Set::isEmpty));
        } finally {
            e.close();
        }
    }
}
