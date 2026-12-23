package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.ApiMatch;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.QaItem;

/**
 * Lines go into one another and out again while the user works in them: a bug, a question and its pictures are always in the line
 * the user sees, exactly once, and go home with the address they were written for.
 */
class V1614MergeRowsTest {
    private static final List<String> USERS = List.of("an", "binh", "chi", "dung", "hoa", "khanh", "lan");
    private static final List<String> UNDER = List.of("/api/users/%s", "/api/users/%s/orders");

    private static void call(Engine e, String path) {
        String who = path.split("/")[3];
        V1614LinesTest.capture(e, V1614ExcelRowTest.call("GET", path, path.endsWith("orders") ? "{\"orders\":[],\"total\":1}"
                : "{\"name\":\"" + who + "\",\"mail\":\"m\",\"role\":\"r\"}"));
    }

    private static ApiGroup line(Engine e, String path) {
        List<ApiGroup> l = e.groups().stream().filter(g -> g.calls().stream().anyMatch(c -> c.path().equals(path))).toList();
        assertEquals(1, l.size(), path + " ở " + l.size() + " dòng");
        return l.get(0);
    }

    private static List<ApiMatch.Rule> mark(Set<String> yes, Set<String> keep) {
        return yes.isEmpty() ? List.of() : List.of(new ApiMatch.Rule("*", "/api/users", "user", List.of("", ""), yes, keep, Set.of("$", "orders"), false));
    }

    private static byte[] picture(Random r) {
        byte[] b = new byte[50 + r.nextInt(100)];
        r.nextBytes(b);
        b[0] = (byte) 0x89;
        b[1] = 'P';
        return b;
    }

    /** What the user wrote: id -> the address it was written for. */
    private static final class Work {
        final Map<String, String> home = new TreeMap<>();
        final Map<String, String> text = new HashMap<>();
        final Map<String, Map<String, byte[]>> pictures = new HashMap<>();

        void check(Engine e, String when) {
            Map<String, ApiGroup> at = new HashMap<>();
            List<ApiGroup> all = new ArrayList<>(e.groups());
            all.addAll(e.hiddenGroups());
            for (ApiGroup g : all) {
                g.bugs().forEach(b -> assertTrue(at.put(b.id(), g) == null, when + ": một lỗi ở hai dòng"));
                g.qa().forEach(q -> assertTrue(at.put(q.id(), g) == null, when + ": một câu hỏi ở hai dòng"));
                if (!g.hidden()) {
                    assertEquals(g.openBugCount() > 0, g.hasTag(ApiTagCatalog.TAG_BUG), when + ": nhãn lỗi của " + g.path() + " " + g.tags());
                    assertEquals(g.hasQa(QaItem.Kind.QA), g.hasTag(ApiTagCatalog.TAG_QA), when + ": nhãn câu hỏi của " + g.path());
                }
            }
            assertEquals(home.keySet(), new TreeSet<>(at.keySet()), when);
            home.forEach((id, address) -> {
                ApiGroup g = at.get(id);
                assertFalse(g.hidden(), when + ": " + id + " nằm trong dòng ẩn");
                assertTrue(g.calls().stream().anyMatch(c -> c.path().equals(address)), when + ": " + id + " của " + address + " đang ở " + g.path());
                String now = g.bugs().stream().filter(b -> b.id().equals(id)).map(BugMark::note)
                        .findFirst().orElseGet(() -> g.qa().stream().filter(q -> q.id().equals(id)).map(QaItem::question).findFirst().orElseThrow());
                assertEquals(text.get(id), now, when);
                pictures.getOrDefault(id, Map.of()).forEach((n, b) -> assertArrayEquals(b, e.qaImage(g, n), when + ": ảnh " + n + " của " + address + " ở " + g.path()));
            });
        }
    }

    private static void one(int seed, Path dir) {
        Random r = new Random(seed);
        Engine e = V1614LinesTest.engine(new themythofcrawl.store.FileStorage(dir.resolve("m" + seed), "ws"));
        Work w = new Work();
        Set<String> yes = new TreeSet<>(), keep = new TreeSet<>(), seen = new TreeSet<>();
        int most = 0;
        try {
            for (int i = 0; i < 6; i++) {
                String p = UNDER.get(r.nextInt(2)).formatted(USERS.get(r.nextInt(USERS.size())));
                call(e, p);
                seen.add(p);
            }
            for (int step = 0; step < 70; step++) {
                String p = new ArrayList<>(seen).get(r.nextInt(seen.size()));
                ApiGroup g = line(e, p);
                int k = r.nextInt(12);
                String when = "lượt " + seed + ", bước " + step + " (" + k + ")";
                switch (k) {
                    case 0 -> {
                        p = UNDER.get(r.nextInt(2)).formatted(USERS.get(r.nextInt(USERS.size())));
                        call(e, p);
                        seen.add(p);
                        e.sameApi().settleNow();
                    }
                    case 1, 2 -> {
                        BugMark b = BugMark.create(BugMark.Type.OTHER, null, r.nextInt(4) == 0 ? BugMark.Status.FIXED : null, "", "lỗi " + step, "an");
                        e.putBug(g, b);
                        w.home.put(b.id(), g.path());
                        w.text.put(b.id(), b.note());
                    }
                    case 3 -> {
                        if (!g.bugs().isEmpty()) {
                            BugMark b = g.bugs().get(r.nextInt(g.bugs().size()));
                            b = b.with(b.type(), b.severity(), r.nextBoolean() ? BugMark.Status.FIXED : b.status(), b.role(), "sửa " + step);
                            e.putBug(g, b);
                            w.text.put(b.id(), b.note());
                        }
                    }
                    case 4 -> {
                        if (!g.bugs().isEmpty()) {
                            String id = g.bugs().get(r.nextInt(g.bugs().size())).id();
                            e.removeBug(g, id);
                            w.home.remove(id);
                        }
                    }
                    case 5, 6 -> {
                        Map<String, byte[]> pics = new TreeMap<>();
                        for (int n = r.nextInt(3); n > 0; n--) {
                            byte[] b = picture(r);
                            pics.put(e.addQaImage(g, b), b);
                        }
                        QaItem q = QaItem.create(QaItem.Kind.QA, "hỏi " + step, new ArrayList<>(pics.keySet()), "", "an");
                        e.putQa(g, q);
                        w.home.put(q.id(), g.path());
                        w.text.put(q.id(), q.question());
                        w.pictures.put(q.id(), pics);
                    }
                    case 7 -> {
                        if (!g.qa().isEmpty()) {
                            QaItem q = g.qa().get(r.nextInt(g.qa().size()));
                            if (r.nextInt(3) == 0) {
                                e.removeQa(g, q.id());
                                w.home.remove(q.id());
                            } else {                                  // another picture, added where it is now
                                byte[] b = picture(r);
                                w.pictures.get(q.id()).put(e.addQaImage(g, b), b);
                                q = q.with(q.kind(), "sửa hỏi " + step, new ArrayList<>(w.pictures.get(q.id()).keySet()));
                                e.putQa(g, q);
                                w.text.put(q.id(), q.question());
                            }
                        }
                    }
                    case 8, 9, 10 -> {
                        for (String u : USERS) {
                            switch (r.nextInt(6)) {
                                case 0, 1 -> {
                                    yes.add(u);
                                    keep.remove(u);
                                }
                                case 2 -> {
                                    yes.remove(u);
                                    keep.add(u);
                                }
                                case 3 -> {
                                    yes.remove(u);
                                    keep.remove(u);
                                }
                                default -> { }
                            }
                        }
                        e.sameApi().setMarks(mark(yes, keep), "thử");
                    }
                    default -> {
                        assertTrue(e.flush(), when);
                        e.open(new themythofcrawl.store.FileStorage(dir.resolve("m" + seed), "ws"));
                        e.sameApi().awaitRead();
                        e.sameApi().settleNow();
                    }
                }
                w.check(e, when);
                most = Math.max(most, seen.size() - e.groups().size());
            }
            assertTrue(most > 0, "lượt " + seed + ": chưa gộp dòng nào");
            // nothing marked any more: everything is where it was written
            e.sameApi().setMarks(List.of(), "bỏ hết");
            w.check(e, "lượt " + seed + ", bỏ hết");
            assertEquals(seen.size(), e.groups().size(), "lượt " + seed);
            w.home.forEach((id, address) -> assertEquals(address, e.groups().stream().filter(g -> g.bugs().stream().anyMatch(b -> b.id().equals(id))
                    || g.qa().stream().anyMatch(q -> q.id().equals(id))).findFirst().orElseThrow().path(), "lượt " + seed + ": " + id));
        } finally {
            e.close();
        }
    }

    @Test
    void whatTheUserWroteIsAlwaysInTheLineTheySee(@TempDir Path dir) {
        int from = Integer.getInteger("from", 0), runs = Integer.getInteger("runs", 40);
        List<String> bad = Collections.synchronizedList(new ArrayList<>());
        IntStream.range(from, from + runs).parallel().forEach(s -> {
            try {
                one(s, dir);
            } catch (Exception | AssertionError x) {
                StackTraceElement at = java.util.Arrays.stream(x.getStackTrace()).filter(t -> t.getClassName().startsWith("themythofcrawl")).findFirst().orElse(null);
                bad.add(x.toString().substring(0, Math.min(400, x.toString().length())) + " @" + at);
            }
        });
        assertTrue(bad.isEmpty(), bad.size() + " lượt: " + String.join("\n", bad));
    }

    /** What was got by sending for a role is never put out of sight; a tag the user set by hand stays where it was set. */
    @Test
    void aLineWithResultsStaysAndTagsGoHome() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        try {
            List.of("an", "binh", "chi", "dung").forEach(u -> call(e, "/api/users/" + u));
            assertEquals(4, e.groups().size());
            ApiGroup an = line(e, "/api/users/an"), binh = line(e, "/api/users/binh"), chi = line(e, "/api/users/chi");
            e.setApiTag(List.of(binh, chi), "CHECK", true);
            ApiGroup dung = line(e, "/api/users/dung");
            dung.setRoleOverride("USER", true);              // the user's own work on this very request
            e.sameApi().setMarks(mark(new TreeSet<>(USERS), Set.of()), "thử");
            assertEquals(2, e.groups().size(), e.groups().stream().map(g -> g.gid() + " " + g.path() + " " + g.bookKey() + " " + g.dupNo() + " " + g.branch()).toList() + " " + e.sameApi().index().rules());
            assertEquals(List.of(an, dung), e.groups().stream().sorted(java.util.Comparator.comparingInt(ApiGroup::gid)).toList());
            assertEquals(an.bookKey(), dung.bookKey());
            assertEquals(2, dung.dupNo());
            assertTrue(e.isOrigin(an));
            assertTrue(an.tags().contains("CHECK"));
            assertEquals(Boolean.TRUE, dung.roleOverrides().get("USER"));

            // binh is another API after all: it takes its tag along, chi still gives it to the line
            e.sameApi().setMarks(mark(new TreeSet<>(List.of("an", "chi", "dung")), Set.of("binh")), "tách");
            assertEquals(3, e.groups().size());
            assertTrue(binh.tags().contains("CHECK"));
            assertTrue(an.tags().contains("CHECK"));
            e.sameApi().setMarks(List.of(), "bỏ hết");
            assertEquals(4, e.groups().size());
            assertFalse(an.tags().contains("CHECK"));
            assertTrue(chi.tags().contains("CHECK"));
            e.groups().forEach(g -> assertEquals(1, g.dupNo()));
            assertNotNull(e.originOf(dung.bookKey()));
        } finally {
            e.close();
        }
    }
}
