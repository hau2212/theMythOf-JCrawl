package themythofcrawl.excel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.excel.PlaceholderCatalog.MatchKind;
import themythofcrawl.excel.PlaceholderCatalog.PlaceholderDef;

/** V_16.21 (e3): the rules behind "Cách ghép path". */
class V1621PathTryTest {
    private static List<String> real() throws Exception {
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(V1621PathTryTest.class.getResourceAsStream("/nhanh_that.tsv.gz")), StandardCharsets.UTF_8))) {
            for (String s = r.readLine(); s != null; s = r.readLine()) {
                out.add(s.split("\t")[3]);
            }
        }
        return out;
    }

    @Test
    void onlyThePartThatWasMeantChanges() {
        assertEquals("/api/{id}/c", PathTry.replaced("/api/15/c", 1, "{id}"));
        assertEquals("https://shop.example.test:8443/api/{id}?tab=1#x", PathTry.replaced("https://shop.example.test:8443/api/15?tab=1#x", 1, "{id}"), "the host stays, so the row still fits only there");
        assertEquals("//api//{id}/", PathTry.replaced("//api//15/", 1, "{id}"));
        assertEquals("api/{id}", PathTry.replaced("api/15", 1, "{id}"));
        assertEquals("/a/{id}/b", PathTry.replaced("/a/15;v=1/b", 1, "{id}"));
        assertEquals("/a/b", PathTry.replaced("/a/b", 7, "{id}"), "there is no such part");
        assertEquals("https://shop.example.test", PathTry.replaced("https://shop.example.test", 0, "{id}"));
        assertEquals("", PathTry.replaced("", 0, "x"));
        assertEquals("", PathTry.replaced(null, 0, "x"));
        assertEquals("/a/{id}?next=/b/c", PathTry.replaced("/a/1?next=/b/c", 1, "{id}"));
    }

    @Test
    void inRealPathsEveryOtherPartStays() throws Exception {
        List<String> all = real();
        assertTrue(all.size() > 3000);
        Random r = new Random(5);
        for (String p : all) {
            String raw = switch (r.nextInt(4)) {
                case 0 -> "https://api.example.test" + p;
                case 1 -> p + "?a=/x/{y}&b=2";
                case 2 -> p + "/#/x";
                default -> p;
            };
            List<String> parts = PathMatch.segments(raw);
            for (int i = 0; i < parts.size(); i++) {
                String now = PathTry.replaced(raw, i, "{moi}");
                List<String> want = new ArrayList<>(parts);
                want.set(i, "{moi}");
                assertEquals(want, PathMatch.segments(now), raw + " part " + i);
                assertEquals(PathMatch.hostAndQuery(raw).host(), PathMatch.hostAndQuery(now).host());
                assertEquals(PathMatch.hostAndQuery(raw).query().size(), PathMatch.hostAndQuery(now).query().size());
            }
        }
    }

    /** Whatever kind the parts are of: the path that is made up fits its own template, also when only a piece of a part changes. */
    @Test
    void theMadeUpPathAlwaysFits() throws Exception {
        List<String> all = new ArrayList<>(real());
        all.addAll(List.of("/v{num}/a", "/file.{slug}.json", "/{id}-{num}", "/:id/x", "/a/*", "/a/<id>/[num]/(uuid)/%token%", "/${id}/{{num}}"));
        Random r = new Random(9);
        for (int round = 0; round < 6; round++) {
            PlaceholderCatalog c = new PlaceholderCatalog();
            for (String p : all) {
                for (String seg : PathMatch.segments(p)) {
                    for (String n : PathTry.names(seg)) {
                        if (c.byName(n) == null || r.nextInt(50) == 0) {
                            c.upsert(n, MatchKind.values()[r.nextInt(MatchKind.values().length)], List.of("\\d+", "[a-z]{2}", "ORD-\\d{4}", "a|new").get(r.nextInt(4)), "");
                        }
                    }
                }
                String s = PathTry.sample(p, c);
                assertNotNull(s, p);
                PathMatch.MatchVerification v = PathMatch.verifyMatch(p, s, false, false, c);
                assertTrue(v.matched() && v.exact(), p + " made " + s);
            }
        }
    }

    @Test
    void aRegexNobodyKnowsAValueForGetsNoMadeUpPath() {
        PlaceholderCatalog c = new PlaceholderCatalog();
        c.upsert("tenant", MatchKind.CUSTOM_REGEX, "org-[0-9]{4}", "");
        assertNull(PathTry.sample("/api/{tenant}/x", c));
        assertEquals("/api/x", PathTry.sample("/api/x", c));
    }

    @Test
    void whyAPathDoesNotFitNamesTheFirstPartThatDiffers() {
        PlaceholderCatalog c = new PlaceholderCatalog();
        assertEquals("Path thật có 3 đoạn, mẫu có 2 đoạn", PathTry.why("/a/{id}", "/x/a/1", false, true, c));
        assertEquals("Path thật có 1 đoạn, mẫu có 2 đoạn", PathTry.why("/a/{id}", "/a", true, true, c));
        assertEquals("Đoạn 2 là moi, mẫu cần {num} (chỉ chữ số)", PathTry.why("/a/{num}", "/a/moi", false, true, c));
        assertEquals("Đoạn 3 là moi, mẫu cần {num} (chỉ chữ số)", PathTry.why("/a/{num}", "/x/a/moi", true, true, c));
        assertEquals("Đoạn 1 là b, mẫu cần a", PathTry.why("/a/{num}", "/b/moi", false, true, c));
        assertEquals("Đoạn 2 là 1, mẫu cần {uuid} (UUID)", PathTry.why("/a/{uuid}", "/a/1", false, true, c));
    }

    /** Why is only asked when it does not fit: then there is always a part to name. */
    @Test
    void whyAlwaysFindsTheReasonOnRealPaths() throws Exception {
        List<String> all = real();
        Random r = new Random(2);
        PlaceholderCatalog c = new PlaceholderCatalog();
        int n = 0;
        for (int i = 0; i < 20_000; i++) {
            String a = all.get(r.nextInt(all.size())), b = r.nextInt(3) == 0 ? PathTry.replaced(PathTry.sample(a, c), r.nextInt(6), "khac") : all.get(r.nextInt(all.size()));
            boolean longer = r.nextBoolean(), ids = r.nextBoolean();
            if (!PathMatch.verifyMatch(a, b, longer, ids, c).matched()) {
                n++;
                String s = PathTry.why(a, b, longer, ids, c);
                assertTrue(s.startsWith("Đoạn ") || s.startsWith("Path thật có "), a + " and " + b + ": " + s);
            }
        }
        assertTrue(n > 15_000);
    }

    @Test
    @Speed
    void aRegexIsCheckedBeforeItIsKept() {
        for (String good : List.of("\\d+", "[a-z]{2}", "org-[0-9]{4}", "a|b", "(?:x|y)+", "[^/]+", "\\w+(-\\w+)*", PlaceholderCatalog.ID_LIKE_REGEX, MatchKind.UUID.defaultRegex, MatchKind.RANDOM_TOKEN.defaultRegex)) {
            assertNull(PathTry.wrong(good), good);
        }
        assertEquals("còn trống", PathTry.wrong("  "));
        assertEquals("còn trống", PathTry.wrong(null));
        for (String bad : List.of("(", "[a-", "*a", "a{2,1}")) {
            String s = PathTry.wrong(bad);
            assertNotNull(s, bad);
            assertFalse(s.contains("lâu"), s);
        }
        long t = System.nanoTime();
        for (String slow : List.of("(a+)+", "(\\w+\\s?)*", "([a-z]+)*x", "(a|aa)+", "(.*)*")) {
            String s = PathTry.wrong(slow);
            assertTrue(s == null || s.contains("lâu"), slow + ": " + s);
        }
        for (String slow : List.of("(a+)+\\1x", "(?:(a+)\\1?)+x")) {
            assertTrue(String.valueOf(PathTry.wrong(slow)).contains("lâu"), slow);
        }
        assertTrue(System.nanoTime() - t < 5_000_000_000L);
    }

    /** A request is looked up on another thread while a changing part is changed: the row must not keep the old pattern. */
    @Test
    void aRowNeverKeepsWhatItsPartsWereBefore() throws Exception {
        PlaceholderCatalog was = PathMatch.activeCatalog(), c = new PlaceholderCatalog();
        TargetEntry row = new TargetEntry(1, List.of("GET"), "/api/{id}/x", "", 2);
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        List<Thread> readers = new ArrayList<>();
        try {
            PathMatch.setActiveCatalog(c);
            for (int i = 0; i < 3; i++) {
                Thread t = new Thread(() -> {
                    while (!stop.get()) {
                        row.patterns(true);
                    }
                }, "JCrawl-test-" + i);
                readers.add(t);
                t.start();
            }
            for (int i = 0; i < 20_000; i++) {
                boolean number = i % 2 == 0;
                c.upsert("id", number ? MatchKind.NUMERIC : MatchKind.UUID, "", "");
                PathMatch.notifyCatalogChanged();
                row.patterns(true);
                Thread.onSpinWait();
                assertEquals(number, row.patterns(true).is("/api/15/x"), "round " + i);
            }
        } finally {
            stop.set(true);
            for (Thread t : readers) {
                t.join();
            }
            PathMatch.setActiveCatalog(was);
        }
    }

    @Test
    void theNamesOfAPart() {
        assertEquals(List.of("id"), PathTry.names("{id}"));
        assertEquals(List.of("id"), PathTry.names(":id"));
        assertEquals(List.of("a", "b"), PathTry.names("{a}-[b].json"));
        assertEquals(List.of(), PathTry.names("orders"));
        assertEquals(List.of(), PathTry.names("*"));
    }

    @Test
    void theWordsUntilV1620AreReplacedButNotOnesOwn() {
        PlaceholderCatalog c = new PlaceholderCatalog();
        c.loadJson("{\"version\":3,\"placeholders\":[{\"name\":\"num\",\"kind\":\"NUMERIC\",\"customRegex\":\"\",\"description\":\"Chỉ khớp chữ số nguyên (0-9)\",\"builtIn\":true},"
                + "{\"name\":\"uuid\",\"kind\":\"UUID\",\"customRegex\":\"\",\"description\":\"của tôi\",\"builtIn\":true},"
                + "{\"name\":\"don\",\"kind\":\"CUSTOM_REGEX\",\"customRegex\":\"ORD-\\\\d+\",\"description\":\"Chỉ khớp chữ số nguyên (0-9)\",\"builtIn\":false}]}");
        assertEquals(new PlaceholderCatalog().byName("num"), c.byName("num"));
        assertEquals("của tôi", c.byName("uuid").description());
        assertEquals(new PlaceholderDef("don", MatchKind.CUSTOM_REGEX, "ORD-\\d+", "Chỉ khớp chữ số nguyên (0-9)", false), c.byName("DON"));
        List<PlaceholderDef> all = c.all();
        c.remove("don");
        c.upsert("num", MatchKind.UUID, "", "");
        c.set(all);
        assertEquals(all, c.all());
        PlaceholderCatalog d = new PlaceholderCatalog();
        d.loadJson(c.toJson());
        assertEquals(all, d.all());
    }
}
