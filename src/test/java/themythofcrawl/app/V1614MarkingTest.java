package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.util.TreeSet;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Marking.Line;
import themythofcrawl.app.Marking.Where;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.ApiMatch.Rule;
import themythofcrawl.core.MarkDraft;
import themythofcrawl.core.MarkDraft.Choice;
import themythofcrawl.core.MarkDraft.Effect;
import themythofcrawl.core.MarkDraft.Look;
import themythofcrawl.core.MarkDraft.Part;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.14: highlighting, answering, taking back and the change of an old workspace, on a whole engine with its files. */
class V1614MarkingTest {
    private static final String H = "https://shop.test:443";
    private static final String ITEM = "{\"ma\":\"x\",\"ten\":\"Sản phẩm mẫu\",\"gia\":1,\"kho\":2}";

    static List<SiteTraffic.Sent> shop() {
        List<SiteTraffic.Sent> l = new ArrayList<>();
        for (String p : List.of("kx72ab/shelf/sach/item/but-chi", "kx72ab/shelf/sach/item/vo-ghi", "kx72ab/shelf/do-choi/item/xe-go", "pq19zt/shelf/sach/item/tu-dien",
                "mm40vd/shelf/nha-bep/item/dao-thai")) {
            l.add(V1614ExcelRowTest.call("GET", "/api/" + p, ITEM));
        }
        l.add(V1614ExcelRowTest.call("GET", "/api/kx72ab/shelf/export", "{\"file\":\"a\",\"nang\":1,\"kieu\":\"csv\"}"));
        l.add(V1614ExcelRowTest.call("GET", "/api/orders", "[{\"don\":1,\"tong\":2,\"ngay\":3}]"));
        return l;
    }

    private static Set<String> paths(Engine e) {
        Set<String> s = new TreeSet<>();
        e.groups().forEach(g -> s.add(e.sameApi().template(g)));
        return s;
    }

    private static Choice three(boolean everyHost, boolean all) {
        return new Choice(new TreeMap<>(Map.of(1, Part.whole("session"), 3, Part.whole("danhmuc"), 5, Part.whole("sanpham"))), Set.of(), Map.of(), everyHost, all, false);
    }

    /** The dialog says of every row it showed whether it was ticked. */
    private static Choice seen(Look l, Choice c) {
        Map<String, Boolean> t = new HashMap<>();
        l.rows().forEach(r -> t.put(r.key(), r.ticked()));
        return new Choice(c.marks(), c.off(), t, c.everyHost(), c.all(), false);
    }

    @Test
    void savedListedOpenedTakenApartAndTakenBack(@TempDir Path dir) throws Exception {
        Engine e = V1614LinesTest.engine(new FileStorage(dir.resolve("ws"), "ws"));
        try {
            Marking m = new Marking(e);
            List<SiteTraffic.Sent> all = shop();
            all.forEach(c -> V1614LinesTest.capture(e, c));
            e.sameApi().settleNow();
            Set<String> before = paths(e);
            assertEquals(7, e.groups().size());
            assertEquals(List.of(), m.lines());

            Where w = new Where(H, "/api/kx72ab/shelf/sach/item/but-chi");
            Look look = m.draft(w).look(three(false, false));
            Effect says = m.effect(look);
            assertEquals(5, says.before());
            assertEquals(1, says.after());
            assertEquals(before, paths(e), "xem trước không đổi gì");
            SameApi.Edit done = m.save(w, seen(look, three(false, false)));
            assertEquals(4, done.folded());
            assertEquals(3, e.groups().size());
            assertTrue(paths(e).contains("/api/{session}/shelf/{danhmuc}/item/{sanpham}"), paths(e).toString());
            V1614LinesTest.check(e, all, "sau khi gộp");

            List<Line> l = m.lines();
            assertEquals(1, l.size(), l.toString());
            assertEquals("/api/{session}/shelf/{danhmuc}/item/{sanpham}", l.get(0).template());
            assertEquals(5, l.get(0).paths());
            assertEquals(3, l.get(0).marks().size());
            assertEquals(H, l.get(0).example().host());

            // opened with the list's own example: highlighted as it was saved
            MarkDraft again = m.draft(l.get(0).example());
            assertEquals(Set.of(1, 3, 5), again.marked().keySet());

            // the workspace is closed and opened: still one line, the same row in the list
            assertTrue(e.flush());
            e.open(new FileStorage(dir.resolve("ws"), "ws"));
            e.sameApi().awaitRead();
            e.sameApi().settleNow();
            assertEquals(3, e.groups().size());
            assertEquals(l, m.lines());

            // more is crawled: the value goes into the mark by itself, and must not keep it from being taken back
            SiteTraffic.Sent more = V1614ExcelRowTest.call("GET", "/api/zz91qt/shelf/sach/item/vo-ghi", ITEM);
            V1614LinesTest.capture(e, more);
            e.sameApi().settleNow();
            assertEquals(3, e.groups().size());
            // a plain word nobody has seen as data is not enough: it has its own line and is asked about
            SiteTraffic.Sent word = V1614ExcelRowTest.call("GET", "/api/kx72ab/shelf/sach/item/thuocke", ITEM);
            V1614LinesTest.capture(e, word);
            e.sameApi().settleNow();
            assertEquals(4, e.groups().size());
            assertTrue(m.asks().stream().anyMatch(q -> q.values().contains("thuocke") || q.apart().containsKey("thuocke")), m.asks().toString());
            all.add(word);
            before.add(word.path());
            all.add(more);
            before.add(more.path());

            // somebody of the team adds a mark meanwhile: undo takes back only what this change did
            Rule other = Rule.whole("https://shop.test", "/api/khac", "ma", Set.of("a1", "b2"), Set.of(), Set.of("$"));
            e.sameApi().edit(now -> {
                List<Rule> x = new ArrayList<>(now);
                x.add(other);
                return x;
            }, "nhóm");
            m.undo(done);
            assertEquals(List.of(other), e.sameApi().index().rules());
            assertEquals(before, paths(e));
            V1614LinesTest.check(e, all, "sau khi hoàn tác");

            // again, then "Tách lại" in the list
            m.save(w, seen(m.draft(w).look(three(false, false)), three(false, false)));
            assertEquals(3, e.groups().size(), paths(e).toString());
            Line mine = m.lines().stream().filter(x -> x.paths() == 7).findFirst().orElseThrow();
            m.remove(mine);
            assertEquals(before, paths(e));
            assertEquals(List.of(other), e.sameApi().index().rules());
        } finally {
            e.close();
        }
    }

    /** What the dialog showed is what is saved, also when more was captured between the look and the button. */
    @Test
    void aPathThatCameAfterTheLookIsNotMergedUnseen(@TempDir Path dir) throws Exception {
        Engine e = V1614LinesTest.engine(new FileStorage(dir.resolve("ws"), "ws"));
        try {
            Marking m = new Marking(e);
            for (String u : List.of("binh", "chi", "dung")) {
                V1614LinesTest.capture(e, V1614ExcelRowTest.call("GET", "/api/nguoi/" + u, "{\"hoTen\":\"a\",\"tuoi\":1,\"noi\":\"b\"}"));
            }
            e.sameApi().settleNow();
            Where w = new Where(H, "/api/nguoi/binh");
            Choice c = new Choice(new TreeMap<>(Map.of(2, Part.whole("nguoi"))), Set.of(), Map.of(), false, false, false);
            Look look = m.draft(w).look(c);
            Map<String, Boolean> seen = new HashMap<>();
            look.rows().forEach(r -> seen.put(r.key(), r.ticked()));
            assertEquals(Set.of("binh", "chi", "dung"), seen.keySet());
            V1614LinesTest.capture(e, V1614ExcelRowTest.call("GET", "/api/nguoi/thongke", "{\"dem\":[1,2],\"theoThang\":{\"a\":1}}"));
            m.save(w, new Choice(c.marks(), c.off(), seen, false, false, false));
            assertEquals(Set.of("/api/nguoi/{nguoi}", "/api/nguoi/thongke"), paths(e));
            Rule r = e.sameApi().index().rules().get(0);
            assertFalse(r.keep().contains("thongke"), "chưa ai trả lời về giá trị này");
            assertFalse(r.yes().contains("thongke"));
        } finally {
            e.close();
        }
    }

    @Test
    void aRefusedQuestionIsNotAskedAgain(@TempDir Path dir) throws Exception {
        Engine e = V1614LinesTest.engine(new FileStorage(dir.resolve("ws"), "ws"));
        try {
            Marking m = new Marking(e);
            shop().forEach(c -> V1614LinesTest.capture(e, c));
            e.sameApi().settleNow();
            List<ApiMatch.Ask> open = m.asks();
            assertFalse(open.isEmpty());
            assertEquals(open.size(), e.sameApi().asked());
            Set<String> before = paths(e);
            int guard = 0;
            while (!m.asks().isEmpty() && guard++ < 10) {
                ApiMatch.Ask q = m.asks().get(0);
                assertNotNull(m.open(q));
                m.refuse(q);
                assertFalse(m.asks().stream().anyMatch(o -> o.host().equals(q.host()) && o.prefix().equals(q.prefix()) && o.values().equals(q.values())), q.toString());
            }
            assertEquals(List.of(), m.asks());
            assertEquals(before, paths(e), "trả lời không thì không gộp gì");
            assertTrue(e.flush());
            e.open(new FileStorage(dir.resolve("ws"), "ws"));
            e.sameApi().awaitRead();
            e.sameApi().settleNow();
            assertEquals(List.of(), m.asks());
            assertEquals(0, e.sameApi().asked());
            assertTrue(m.lines().stream().allMatch(l -> l.paths() == 0 && l.apart() > 0), m.lines().toString());
        } finally {
            e.close();
        }
    }

    @Test
    void anOldWorkspaceIsCopiedBeforeItChanges(@TempDir Path dir) throws Exception {
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
        ws.setRoot(dir);
        FileStorage st = ws.create("Dự án", "cu");
        Path at = st.dir();
        Engine e = V1614LinesTest.engine(st);
        for (int i = 0; i < 1; i++) {
            V1614LinesTest.capture(e, V1614ExcelRowTest.call("GET", "/api/orders/7000" + i, "{\"id\":7000" + i + ",\"total\":5}"));
        }
        e.close();
        V1614LinesTest.asBefore(at);
        Engine n = V1614LinesTest.engine(ws.open(at));
        try {
            Marking m = new Marking(n);
            for (int i = 1; i < 9; i++) {
                V1614LinesTest.capture(n, V1614ExcelRowTest.call("GET", "/api/orders/7000" + i, "{\"id\":7000" + i + ",\"total\":5}"));
            }
            assertTrue(n.sameApi().old());
            int lines = n.groups().size();
            assertEquals(9, lines);
            Path[] copy = new Path[1];
            m.upgrade(() -> {
                FileStorage c = ws.copyBeside(at, "cu", "trước khi đổi cách nhận diện", true);
                copy[0] = c.dir();
                return c;
            });
            assertFalse(n.sameApi().old());
            assertEquals(1, n.groups().size());
            assertEquals(9, n.groups().get(0).calls().size());
            assertEquals(List.of(), Workspaces.copiesOf(at), "bản dự phòng không phải bản chờ gộp");

            Engine b = V1614LinesTest.engine(ws.open(copy[0]));
            try {
                assertTrue(b.sameApi().old(), "bản dự phòng vẫn so theo cách cũ");
                assertEquals(lines, b.groups().size());
            } finally {
                b.close();
            }
        } finally {
            n.close();
        }
    }

    /** A copy that cannot be made (disk full, folder locked): nothing is changed. */
    @Test
    void withoutTheCopyNothingChanges(@TempDir Path dir) throws Exception {
        Engine e = V1614LinesTest.engine(new FileStorage(dir.resolve("ws"), "ws"));
        V1614LinesTest.capture(e, V1614ExcelRowTest.call("GET", "/api/orders/70001", "{\"id\":70001,\"total\":5}"));
        e.close();
        V1614LinesTest.asBefore(dir.resolve("ws"));
        Engine n = V1614LinesTest.engine(new FileStorage(dir.resolve("ws"), "ws"));
        try {
            assertTrue(n.sameApi().old());
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> new Marking(n).upgrade(() -> {
                throw new IllegalStateException("đĩa đầy");
            }));
            assertTrue(n.sameApi().old());
        } finally {
            n.close();
        }
    }

    /**
     * Random sites, random highlighting: the sentence of the dialog is what happens, no call is ever lost, "Hoàn tác" brings back the
     * very same lines, and so does closing and opening.
     */
    @Test
    void whatTheDialogSaysIsWhatHappens(@TempDir Path dir) {
        List<String> bad = Collections.synchronizedList(new ArrayList<>());
        IntStream.range(Integer.getInteger("from", 0), Integer.getInteger("from", 0) + Integer.getInteger("sites", 10)).parallel().forEach(seed -> {
            String[] at = {""};
            try {
                random(seed, dir.resolve("r" + seed), at);
            } catch (Exception | AssertionError x) {
                StackTraceElement t = java.util.Arrays.stream(x.getStackTrace()).filter(k -> k.getClassName().startsWith("themythofcrawl")).findFirst().orElse(null);
                bad.add("trang " + seed + " " + at[0] + ": " + x.toString().substring(0, Math.min(600, x.toString().length())) + " @" + t);
            }
        });
        assertTrue(bad.isEmpty(), bad.size() + " trang: " + String.join("\n", bad));
    }

    private static Map<String, String> lines(Engine e) {
        Map<String, String> m = new TreeMap<>();
        e.groups().forEach(g -> m.put(g.gid() + "", g.bookKey() + " " + new TreeSet<>(g.calls().stream().map(themythofcrawl.model.CallSeen::id).toList())));
        return m;
    }

    private static Set<String> together(Engine e) {
        Set<String> m = new TreeSet<>();
        e.groups().forEach(g -> m.add(new TreeSet<>(g.calls().stream().map(themythofcrawl.model.CallSeen::id).toList()).toString()));
        return m;
    }

    private static void random(int seed, Path dir, String[] at) throws Exception {
        Random r = new Random(seed * 7919L);
        List<SiteTraffic.Sent> all = new ArrayList<>(SiteTraffic.of(seed));
        Collections.shuffle(all, r);
        all = new ArrayList<>(all.subList(0, Math.min(all.size(), 220)));
        Engine e = V1614LinesTest.engine(new FileStorage(dir, "ws"));
        try {
            all.forEach(c -> V1614LinesTest.capture(e, c));
            e.sameApi().settleNow();
            Marking m = new Marking(e);
            for (int round = 0; round < 6; round++) {
                ApiGroup g = e.groups().get(r.nextInt(e.groups().size()));
                Where w = Where.of(g);
                MarkDraft d = m.draft(w);
                List<String> s = d.pieces();
                if (s.isEmpty()) {
                    continue;
                }
                Map<Integer, Part> marks = new TreeMap<>(d.marked());
                Set<Integer> off = new TreeSet<>();
                for (int k = 0; k <= r.nextInt(3); k++) {
                    int i = r.nextInt(s.size());
                    if (marks.remove(i) == null) {
                        marks.put(i, r.nextInt(4) == 0 && s.get(i).length() > 4 ? new Part(s.get(i).substring(0, 2), "", "p" + i) : Part.whole(d.name(marks, i)));
                    }
                }
                Set<Integer> had = new HashSet<>(d.marked().keySet());
                had.removeAll(marks.keySet());
                off.addAll(had);
                Map<String, Boolean> ticks = new HashMap<>();
                boolean everyHost = r.nextInt(5) == 0, always = r.nextInt(4) == 0;
                Look first = d.look(new Choice(marks, off, Map.of(), everyHost, always, false));
                for (MarkDraft.Row x : first.rows()) {
                    if (x.choice() && r.nextInt(3) == 0) {
                        ticks.put(x.key(), r.nextBoolean());
                    }
                }
                Look look = d.look(new Choice(marks, off, ticks, everyHost, always, false));
                Map<String, Boolean> shown = new HashMap<>();
                look.rows().forEach(x -> shown.put(x.key(), x.ticked()));
                at[0] = "vòng " + round + " " + w.path() + " " + marks + " " + off + (always ? " luôn gộp" : "") + (everyHost ? " mọi host" : "");
                Effect says = m.effect(look);
                Map<String, String> before = lines(e);
                Set<String> had2 = together(e);
                Map<String, String> keys = e.sameApi().index().keys();
                Map<String, String> want = e.sameApi().index().preview(look.all(e.sameApi().index().rules()), null);
                SameApi.Edit done = m.save(w, new Choice(marks, off, shown, everyHost, always, false));
                Map<String, String> now = e.sameApi().index().keys();
                assertEquals(want, now, "điều đã hiện là điều đã làm");
                assertEquals(Effect.of(keys, now).after(), says.after());
                V1614LinesTest.check(e, all, "sau khi lưu");
                if (r.nextInt(3) > 0) {
                    m.undo(done);
                    assertEquals(done.before(), e.sameApi().index().rules());
                    assertEquals(had2, together(e), "hoàn tác");
                    assertEquals(before.keySet().size(), lines(e).size());
                    V1614LinesTest.check(e, all, "sau khi hoàn tác");
                } else if (r.nextBoolean()) {
                    for (Line l : m.lines()) {
                        assertTrue(l.example() == null || l.example().path().startsWith("/"), l.toString());
                        assertNull(l.marks().stream().filter(k -> e.sameApi().index().rules().stream().noneMatch(x -> themythofcrawl.core.ApiIndex.id(x).equals(k))).findFirst()
                                .orElse(null));
                    }
                }
            }
            Set<String> was = together(e);
            assertTrue(e.flush());
            e.open(new FileStorage(dir, "ws"));
            e.sameApi().awaitRead();
            e.sameApi().settleNow();
            assertEquals(was, together(e), "mở lại");
        } finally {
            e.close();
        }
    }
}
