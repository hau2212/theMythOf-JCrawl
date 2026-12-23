package themythofcrawl.carry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;

import themythofcrawl.app.Engine;
import themythofcrawl.app.SameApi;
import themythofcrawl.app.V1614LinesTest;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.CallSeen;
import themythofcrawl.store.FileStorage;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V_16.14: one workspace on two computers, each calling the APIs with other values. After the child came back the parent must show
 * what one computer that captured everything would show, with every call, bug and mark in its place.
 */
class V1614CarryTest {
    private static Engine open(TwoMachines.Side s) {
        Config c = s.e.config().copy();
        c.captureEnabled = true;
        c.autoSend = false;
        c.confirmNewApis = false;
        c.ignoreStatic = false;
        c.ignoreOptionsHead = false;
        c.apiRegexEnabled = false;
        s.e.applyConfig(c);
        return s.e;
    }

    /** Address -> bug, set on the line that shows the address. */
    private static void bugs(Engine e, Random r, String who, Map<String, String> bugs) {
        List<ApiGroup> gs = e.groups();
        for (int i = 0; i < 6 && !gs.isEmpty(); i++) {
            ApiGroup g = gs.get(r.nextInt(gs.size()));
            BugMark b = BugMark.create(BugMark.Type.OTHER, null, null, "USER", "loi " + who + i, who);
            e.putBug(g, b);
            bugs.put(b.id(), SameApi.exact(g));
        }
    }

    private static void checkBugs(Engine e, Map<String, String> bugs, String when) {
        Map<String, ApiGroup> at = new TreeMap<>();
        e.groups().forEach(g -> g.bugs().forEach(b -> assertNull(at.put(b.id(), g), when + ": một lỗi ở hai API")));
        e.hiddenGroups().stream().filter(g -> g.foldedInto() != 0).forEach(g -> assertTrue(g.bugs().isEmpty(), when + ": lỗi nằm trong dòng ẩn"));
        bugs.forEach((id, address) -> {
            assertTrue(at.containsKey(id), when + ": mất lỗi của " + address);
            assertTrue(at.get(id).calls().stream().map(CallSeen::id).anyMatch(address::equals), when + ": lỗi của " + address + " sang API khác: " + at.get(id).path());
        });
    }

    /** The lines of every API that has not exactly one, for a failed check. */
    private static String lines(Engine e, Clones.Outcome o) {
        Map<String, List<ApiGroup>> by = new TreeMap<>();
        e.groups().forEach(g -> by.computeIfAbsent(g.bookKey(), k -> new ArrayList<>()).add(g));
        StringBuilder sb = new StringBuilder();
        by.forEach((k, l) -> {
            if (l.size() > 1 || l.get(0).dupNo() != 1) {
                l.addAll(e.hiddenGroups().stream().filter(g -> k.equals(g.bookKey())).toList());
                sb.append("\n").append(k);
                l.forEach(g -> sb.append("\n   ").append(g.gid()).append(' ').append(g.path()).append(" số ").append(g.dupNo()).append(g.hidden() ? " ẩn" : "")
                        .append(" trong ").append(g.foldedInto()).append(" vai ").append(g.origStatus()).append(" lần gọi ").append(g.calls().size())
                        .append(o.result().added.stream().filter(a -> a.gid() == g.gid()).map(a -> " mới, bên kia là " + a.from()).findFirst().orElse("")));
            }
        });
        return sb.toString();
    }

    private static void checked(Engine e, List<SiteTraffic.Sent> seen, String when, Clones.Outcome o) {
        try {
            V1614LinesTest.check(e, seen, when);
        } catch (AssertionError x) {
            throw new AssertionError(x.getMessage().substring(0, Math.min(2500, x.getMessage().length())) + lines(e, o), x);
        }
    }

    private static void answer(Engine e, Random r, String name) {
        List<ApiMatch.Rule> marks = new ArrayList<>(e.sameApi().index().rules());
        for (ApiMatch.Ask q : e.sameApi().index().asks()) {
            if (r.nextInt(3) > 0) {
                SameApi.join(marks, q.rule(name));
            }
        }
        e.sameApi().setMarks(marks, "thử");
    }

    private static void add(Engine e, List<SiteTraffic.Sent> l) {
        l.forEach(c -> V1614LinesTest.capture(e, c));
        e.sameApi().settleNow();
    }

    private static List<SiteTraffic.Sent> some(List<SiteTraffic.Sent> all, Random r) {
        return new ArrayList<>(all.stream().filter(c -> r.nextInt(100) < 35).toList());
    }

    private static List<SiteTraffic.Sent> sum(List<List<SiteTraffic.Sent>> ls) {
        Map<SiteTraffic.Sent, Boolean> m = new LinkedHashMap<>();
        ls.forEach(l -> l.forEach(c -> m.put(c, true)));
        return new ArrayList<>(m.keySet());
    }

    /** What the replies on disk say is read in the background after a merge. */
    static void ready(Engine e) {
        e.sameApi().awaitRead();
        e.sameApi().settleNow();
    }

    private record Outcome(int same, int apart, int together, int lines) {
    }

    private static Outcome one(long seed, boolean marks, Path tmp) throws Exception {
        String site = "trang " + seed + (marks ? ", có đánh dấu" : "");
        Random r = new Random(seed * 31 + (marks ? 7 : 0));
        List<SiteTraffic.Sent> all = new ArrayList<>(SiteTraffic.of(seed));
        Collections.shuffle(all, r);
        Path d = tmp.resolve(seed + (marks ? "m" : ""));
        List<SiteTraffic.Sent> a = some(all, r), b = some(all, r), c = some(all, r);
        Map<String, String> bugs = new TreeMap<>();
        Map<String, Set<String>> merged;
        List<ApiMatch.Rule> rules;
        try (TwoMachines.Side pc = new TwoMachines.Side(d.resolve("cha"), TwoMachines.PC)) {
            Engine e = open(pc);
            add(e, a);
            bugs(e, r, "chung", bugs);
            if (marks) {
                answer(e, r, "chung");
            }
            Path kid = TwoMachines.carry(pc, d, "mang-di");
            try (TwoMachines.Side lap = new TwoMachines.Side(kid, TwoMachines.LAPTOP)) {
                Engine k = open(lap);
                ready(k);
                add(k, c);
                bugs(k, r, "con", bugs);
                add(e, b);
                bugs(e, r, "cha", bugs);
                if (marks) {
                    answer(k, r, "nha");
                    answer(e, r, "cty");
                }
                Map<String, Set<String>> before = V1614LinesTest.check(e, sum(List.of(a, b)), site + ", bản cha trước khi gộp");
                V1614LinesTest.check(k, sum(List.of(a, c)), site + ", bản con");
                Map<String, String> onlyHere = new TreeMap<>(bugs);
                e.groups().forEach(g -> g.bugs().forEach(x -> onlyHere.remove(x.id())));
                Pack.Opened pack = TwoMachines.giveBack(lap, d, "mang-ve", false);
                assertNotNull(pack, site);
                Clones.Outcome o = pc.merge(pack);
                ready(e);
                checked(e, sum(List.of(a, b, c)), site + ", sau khi gộp", o);
                checkBugs(e, bugs, site + ", sau khi gộp");

                // taken back: exactly what was there
                assertNotNull(pc.undo(), site);
                ready(e);
                assertEquals(before, V1614LinesTest.check(e, sum(List.of(a, b)), site + ", hoàn tác"), site);
                Map<String, String> back = new TreeMap<>(bugs);
                back.keySet().removeAll(onlyHere.keySet());
                checkBugs(e, back, site + ", hoàn tác");
                pc.merge(pack);
                ready(e);
                pack.close();

                // and once more, both sides going on
                List<SiteTraffic.Sent> b2 = some(all, r), c2 = some(all, r);
                add(k, c2);
                bugs(k, r, "con2", bugs);
                add(e, b2);
                bugs(e, r, "cha2", bugs);
                try (Pack.Opened again = TwoMachines.giveBack(lap, d, "mang-ve-2", false)) {
                    o = pc.merge(again);
                }
                ready(e);
                List<SiteTraffic.Sent> seen = sum(List.of(a, b, c, b2, c2));
                checked(e, seen, site + ", gộp lần hai", o);
                merged = V1614LinesTest.check(e, seen, site + ", gộp lần hai");
                checkBugs(e, bugs, site + ", gộp lần hai");
                rules = e.sameApi().index().rules();

                // one computer that captured all of it
                Engine one = V1614LinesTest.engine(new FileStorage(d.resolve("mot"), "ws"));
                try {
                    add(one, seen);
                    one.sameApi().setMarks(rules, "như bản cha");
                    return compare(V1614LinesTest.check(one, seen, site + ", một máy"), merged, site);
                } finally {
                    one.close();
                }
            }
        }
    }

    /** Two calls in one line here and not there, or the other way round. */
    private static Outcome compare(Map<String, Set<String>> want, Map<String, Set<String>> have, String site) {
        Map<String, String> in = new TreeMap<>();
        want.forEach((k, l) -> l.forEach(x -> in.put(x, k)));
        int same = 0, together = 0;
        for (Set<String> l : have.values()) {
            long ks = l.stream().map(in::get).distinct().count();
            if (want.containsValue(l)) {
                same++;
            } else if (ks > 1) {
                together++;
                System.out.println(site + ": gộp nhiều hơn một máy: " + l);
            }
        }
        return new Outcome(same, Math.max(0, have.size() - want.size()), together, want.size());
    }

    @Test
    void twoComputersAreAsOne(@TempDir Path tmp) {
        int from = Integer.getInteger("from", 0), sites = Integer.getInteger("sites", 2);
        List<String> bad = Collections.synchronizedList(new ArrayList<>());
        List<Outcome> all = IntStream.range(from, from + sites).parallel().boxed().flatMap(s -> List.of(false, true).stream().map(m -> {
            try {
                return one(s, m, tmp);
            } catch (Exception | AssertionError x) {
                String at = java.util.Arrays.stream(x.getStackTrace()).filter(t -> t.getClassName().contains("Carry") || t.getClassName().contains("Lines"))
                        .limit(3).map(t -> t.getFileName() + ":" + t.getLineNumber()).toList().toString();
                String text = String.valueOf(x);
                bad.add("trang " + s + (m ? " có đánh dấu" : "") + " " + at + " " + text.substring(0, Math.min(4000, text.length())));
                return new Outcome(0, 0, 0, 0);
            }
        })).toList();
        assertTrue(bad.isEmpty(), String.join("\n", bad));
        int lines = all.stream().mapToInt(Outcome::lines).sum(), same = all.stream().mapToInt(Outcome::same).sum();
        System.out.println("dòng " + lines + ", giống một máy " + same + ", thừa " + all.stream().mapToInt(Outcome::apart).sum()
                + ", gộp hơn " + all.stream().mapToInt(Outcome::together).sum());
        assertEquals(0, all.stream().mapToInt(Outcome::together).sum(), "không gộp nhầm nhiều hơn một máy");
        assertTrue(same >= lines * 97 / 100, same + " / " + lines);
    }

    /** A workspace as V_16.13 left it: nothing of what V_16.14 writes. */
    @SuppressWarnings("unchecked")
    private static void asBefore(Path ws) throws java.io.IOException {
        Path state = ws.resolve("state.json");
        Map<String, Object> s = Json.parseObject(Files.readString(state));
        s.keySet().removeAll(List.of("api_identity", "api_marks", "api_data", "api_look"));
        Files.writeString(state, Json.write(s));
        Files.deleteIfExists(ws.resolve("state.json.truoc"));
        try (var all = Files.walk(ws.resolve("apis"))) {
            for (Path p : all.filter(f -> f.endsWith("meta.json")).toList()) {
                Map<String, Object> d = Json.parseObject(Files.readString(p));
                d.keySet().removeAll(List.of("calls", "replies", "more_calls", "op"));
                Files.writeString(p, Json.write(d));
            }
        }
    }

    /** Two workspaces that never were one: what they have in common is found, whichever of them still compares the old way. */
    @Test
    void noCommonPast(@TempDir Path tmp) {
        int from = Integer.getInteger("from", 0), sites = Integer.getInteger("sites", 2);
        List<String> bad = Collections.synchronizedList(new ArrayList<>());
        IntStream.range(from * 3, (from + sites) * 3).parallel().forEach(n -> {
            int seed = 200 + n / 3, old = n % 3;                 // 0 = both new, 1 = this one old, 2 = the other one old
            String site = "trang " + seed + (old == 0 ? "" : old == 1 ? ", bản này cũ" : ", bản kia cũ");
            try {
                Random r = new Random(n);
                List<SiteTraffic.Sent> all = new ArrayList<>(SiteTraffic.of(seed));
                Collections.shuffle(all, r);
                Path d = tmp.resolve("s" + n);
                List<SiteTraffic.Sent> a = some(all, r), b = some(all, r);
                Map<String, String> bugs = new TreeMap<>();
                for (String w : List.of("mot", "hai")) {
                    List<SiteTraffic.Sent> l = w.equals("mot") ? a : b;
                    boolean was = w.equals(old == 1 ? "mot" : old == 2 ? "hai" : "");
                    if (was) {                               // worked in with V_16.13 from its first capture on
                        try (TwoMachines.Side x = new TwoMachines.Side(d.resolve(w), TwoMachines.PC)) {
                            add(open(x), l.subList(0, 1));
                        }
                        asBefore(d.resolve(w));
                    }
                    try (TwoMachines.Side x = new TwoMachines.Side(d.resolve(w), TwoMachines.PC)) {
                        Engine e = open(x);
                        assertEquals(was, e.sameApi().old(), site);
                        add(e, was ? l.subList(1, l.size()) : l);
                        bugs(e, r, w, bugs);
                        if (was) {                           // the old way drops a capture with another number: gone before the merge
                            Set<String> has = new java.util.HashSet<>();
                            e.groups().forEach(g -> has.add(raw(g.origRequest().bytes())));
                            e.hiddenGroups().forEach(g -> has.add(raw(g.origRequest().bytes())));
                            l.removeIf(c -> !has.contains(raw(c.request())));
                        }
                    }
                    if (was) {
                        asBefore(d.resolve(w));
                    }
                }
                try (TwoMachines.Side x = new TwoMachines.Side(d.resolve("mot"), TwoMachines.PC)) {
                    Engine e = open(x);
                    if (old != 1) {
                        ready(e);
                    }
                    assertEquals(old == 1, e.sameApi().old(), site);
                    Clones.Source from2 = new Clones.Source(d.resolve("hai"), "Laptop", TwoMachines.LAPTOP.id());
                    int before = e.groups().size();
                    Clones.Outcome dry = e.whileStill(() -> Clones.mergeOther(x.dir, from2, null, false, TwoMachines.PC, e.lineUp()));
                    assertEquals(before, e.groups().size(), site + ": chỉ xem trước");
                    Clones.Outcome o = e.whileStill(() -> Clones.mergeOther(x.dir, from2, null, true, TwoMachines.PC, e.lineUp()), x::reopen);
                    assertEquals(dry.result().newLines(), o.result().newLines(), site);
                    assertEquals(old == 1, o.result().notes.stream().anyMatch(t -> t.contains("cách nhận diện API mới")), site + o.result().notes);
                    assertFalse(e.sameApi().old(), site);
                    ready(e);
                    checked(e, sum(List.of(a, b)), site, o);
                    checkBugs(e, bugs, site);
                }
            } catch (Exception | AssertionError x) {
                String text = String.valueOf(x);
                bad.add(site + " " + (x.getStackTrace().length > 0 ? x.getStackTrace()[0] : "") + " " + text.substring(0, Math.min(3000, text.length())));
            }
        });
        assertTrue(bad.isEmpty(), String.join("\n", bad));
    }

    private static String raw(byte[] b) {
        return new String(b, java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    private static SiteTraffic.Sent user(String path, String name) {
        return SiteTraffic.sent("GET", "shop.example.test", path, 200, "application/json", "{\"id\":" + path.substring(path.lastIndexOf('/') + 1) + ",\"ten\":\"" + name + "\"}", null, Map.of(), "u");
    }

    /** Taken back after going on: the merge is gone, what was called since is not. */
    @Test
    void undoKeepsWhatWasCalledSince(@TempDir Path tmp) {
        try (TwoMachines.Side pc = new TwoMachines.Side(tmp.resolve("cha"), TwoMachines.PC)) {
            Engine e = open(pc);
            add(e, List.of(user("/api/users/40411", "An"), user("/api/users/40512", "Binh")));
            assertEquals(1, e.groups().size(), e.groups().stream().map(g -> g.path() + " " + g.bookKey()).toList().toString() + e.sameApi().index().asks() + e.sameApi().old());
            Path kid = TwoMachines.carry(pc, tmp, "di");
            try (TwoMachines.Side lap = new TwoMachines.Side(kid, TwoMachines.LAPTOP); ) {
                Engine k = open(lap);
                ready(k);
                add(k, List.of(user("/api/users/40977", "Chi"), user("/api/shops/50233", "Quan")));
                try (Pack.Opened back = TwoMachines.giveBack(lap, tmp, "ve", false)) {
                    Clones.Outcome o = pc.merge(back);
                    assertEquals(1, o.result().newLines(), "chỉ /api/shops/50233 là API mới");
                }
            }
            ready(e);
            assertEquals(Set.of("/api/users/40411", "/api/users/40512", "/api/users/40977"), paths(e, "/api/users/"));
            assertEquals(2, e.groups().size());
            add(e, List.of(user("/api/users/41299", "Dung"), user("/api/users/40411", "An")));
            Clones.Undone u = pc.undo();
            assertNotNull(u);
            ready(e);
            assertEquals(1, e.groups().size(), "API của lần gộp đã đi");
            assertTrue(paths(e, "/api/users/").containsAll(Set.of("/api/users/40411", "/api/users/40512", "/api/users/41299")), paths(e, "/api/users/").toString());
            assertFalse(paths(e, "/api/users/").contains("/api/users/40977"));
            assertEquals(2, e.groups().get(0).calls().stream().filter(c -> c.path().endsWith("/40411")).findFirst().orElseThrow().times());
        }
    }

    private static Set<String> paths(Engine e, String under) {
        Set<String> out = new java.util.TreeSet<>();
        e.groups().stream().filter(g -> g.path().startsWith(under)).forEach(g -> g.calls().forEach(c -> out.add(c.path())));
        return out;
    }

    private static ApiMatch.Rule mark(String name, String yes, String keep, boolean all) {
        return new ApiMatch.Rule("*", "/api/users", name, List.of("", ""), set(yes), set(keep), Set.of("$"), all);
    }

    private static Set<String> set(String s) {
        return s.isEmpty() ? Set.of() : new java.util.TreeSet<>(List.of(s.split(" ")));
    }

    private static String text(List<ApiMatch.Rule> l) {
        return l.stream().map(r -> r.name() + " " + r.yes() + " " + r.keep() + (r.all() ? " mọi" : "")).toList().toString();
    }

    /** Every case of one mark on two sides: base yes / base keep, here, there -> result. */
    @Test
    void marksOfBothSides() {
        Object[][] cases = {
                // had in common; here; there; result; decided differently
                {mark("id", "an", "", false), mark("id", "an binh", "", false), mark("id", "an chi", "", false), "[id [an, binh, chi] []]", ""},
                {mark("id", "an binh", "", false), mark("id", "an", "", false), mark("id", "an binh chi", "", false), "[id [an, chi] []]", ""},
                {mark("id", "an", "", false), mark("id", "an moi", "", false), mark("id", "an", "moi", false), "[id [an] [moi]]", "moi"},
                {mark("id", "an", "", false), mark("id", "an", "moi", false), mark("id", "an moi", "", false), "[id [an] [moi]]", "moi"},
                {mark("id", "an moi", "", false), mark("id", "an moi", "", false), mark("id", "an", "moi", false), "[id [an] [moi]]", ""},
                {mark("id", "an", "moi", false), mark("id", "an moi", "", false), mark("id", "an", "moi", false), "[id [an, moi] []]", ""},
                {mark("id", "an", "moi", false), mark("id", "an", "", false), mark("id", "an moi", "", false), "[id [an] []]", ""},
                {mark("id", "an", "", false), null, mark("id", "an", "", false), "[]", ""},
                {mark("id", "an", "", false), mark("id", "an", "", false), null, "[]", ""},
                {mark("id", "an", "", false), mark("id", "an binh", "", false), null, "[id [an, binh] []]", ""},
                {mark("id", "an", "", false), mark("id", "an", "", true), mark("id", "an chi", "", false), "[id [an, chi] [] mọi]", ""},
                {mark("id", "an", "", true), mark("id", "an", "", true), mark("id", "an", "", false), "[id [an] []]", ""},
                // met for the first time
                {null, mark("id", "an", "", true), mark("id", "an chi", "", false), "[id [an, chi] []]", ""},
                {null, mark("id", "an", "", false), mark("user", "an chi", "", false), "[id [an, chi] []]", ""},
                {null, mark("id", "an", "", false), mark("lang", "vi en", "", false), "[id [an] [], lang [en, vi] []]", ""},
                {null, mark("id", "an vi", "", false), mark("id", "an", "vi", false), "[id [an] [vi]]", "vi"},
                {null, null, mark("id", "an", "moi", false), "[id [an] [moi]]", ""},
        };
        for (Object[] c : cases) {
            Set<String> odd = new java.util.TreeSet<>();
            List<ApiMatch.Rule> was = list(c[0]);
            assertEquals(c[3], text(MergeApis.marks(list(c[1]), list(c[2]), was, was, c[0] != null, odd)), java.util.Arrays.toString(c));
            assertEquals(c[4], String.join(" ", odd), java.util.Arrays.toString(c));
        }
    }

    private static List<ApiMatch.Rule> list(Object r) {
        return r == null ? List.of() : List.of((ApiMatch.Rule) r);
    }
}
