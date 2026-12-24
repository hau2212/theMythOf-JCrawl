package themythofcrawl.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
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

import themythofcrawl.core.ApiMarks;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.CallSeen;
import themythofcrawl.model.Service;
import themythofcrawl.store.FileStorage;

import static org.junit.jupiter.api.Assertions.*;

/** V_16.14: the lines of the workspace follow what is known about the APIs, and nothing that was captured is ever lost. */
public class V1614LinesTest {
    public static final Bridge NO_BURP = new Bridge() {
        @Override
        public Sent send(Service s, byte[] r) {
            throw new AssertionError("không được gửi gì tới site");
        }

        @Override
        public void toRepeater(Service s, byte[] r, String tab) {
        }

        @Override
        public void out(String line) {
        }

        @Override
        public void err(String line) {
        }

        @Override
        public boolean inScope(String url) {
            return true;
        }
    };

    /** A workspace as V_16.13 left it: nothing of what V_16.14 writes. */
    @SuppressWarnings("unchecked")
    public static void asBefore(Path ws) throws java.io.IOException {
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

    public static Engine engine(Storage st) {
        return engine(NO_BURP, st);
    }

    public static Engine engine(Bridge burp, Storage st) {
        Engine e = new Engine(burp, Prefs.memory(), null);
        e.open(st);
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.autoSend = false;
        c.confirmNewApis = false;
        c.ignoreStatic = false;
        c.ignoreOptionsHead = false;
        c.apiRegexEnabled = false;
        e.applyConfig(c);
        return e;
    }

    public static ApiGroup capture(Engine e, SiteTraffic.Sent c) {
        return e.process(new Engine.Message(new Service(c.host(), 443, true), c.request(), c.response(), null), "Proxy", true, e.activeBranch().id());
    }

    private static String key(Engine e, SiteTraffic.Sent c) {
        return e.sameApi().key(c.method(), new Service(c.host(), 443, true), c.path(), c.op());
    }

    /** Every call captured is in exactly one line, the line of its API; no line without a call, no two lines for one API. */
    public static Map<String, Set<String>> check(Engine e, List<SiteTraffic.Sent> seen, String when) {
        Map<String, Set<String>> want = new TreeMap<>(), have = new TreeMap<>();
        seen.forEach(c -> want.computeIfAbsent(key(e, c), k -> new TreeSet<>()).add(c.exact()));
        for (ApiGroup g : e.groups()) {
            Set<String> mine = new TreeSet<>();
            g.calls().stream().map(CallSeen::id).forEach(mine::add);
            assertTrue(mine.contains(SameApi.exact(g)), when + ": dòng thiếu chính request của nó " + g.path());
            assertNull(have.put(g.bookKey(), mine), when + ": hai dòng cho một API " + g.bookKey() + " "
                    + e.copiesOf(g.bookKey()).stream().map(c -> "#" + c.gid() + " " + c.branch() + " " + c.path()).toList());
            assertEquals(0, g.foldedInto(), when);
            assertEquals(1, g.dupNo(), when);
            assertTrue(e.isOrigin(g), when + ": " + g.bookKey());
        }
        Map<String, Set<String>> more = new TreeMap<>(want), less = new TreeMap<>(have);
        more.entrySet().removeAll(have.entrySet());
        less.entrySet().removeAll(want.entrySet());
        more.forEach((k, v) -> v.removeAll(have.getOrDefault(k, Set.of())));
        less.forEach((k, v) -> v.removeAll(want.getOrDefault(k, Set.of())));
        assertTrue(more.isEmpty() && less.isEmpty(), when + ": thiếu " + more + ", thừa " + less);
        for (ApiGroup g : e.hiddenGroups()) {
            ApiGroup o = e.sameApi().lineOf(g);
            assertNotSame(g, o, when);
            assertFalse(o.hidden(), when);
            assertEquals(o.bookKey(), g.bookKey(), when);
        }
        return have;
    }

    private static void site(long seed, Path dir) {
        List<SiteTraffic.Sent> all = new ArrayList<>(SiteTraffic.of(seed));
        Collections.shuffle(all, new Random(seed));
        Engine e = engine(new FileStorage(dir.resolve("ws" + seed), "ws"));
        String site = "trang " + seed;
        try {
            for (int i = 0; i < all.size(); i++) {
                capture(e, all.get(i));
                if (i % 20 == 19) {
                    e.sameApi().settleNow();
                    check(e, all.subList(0, i + 1), site + ", sau " + (i + 1));
                }
            }
            e.sameApi().settleNow();
            Map<String, Set<String>> plain = check(e, all, site);

            // the same traffic again changes nothing
            all.forEach(c -> assertNull(capture(e, c), site));
            e.sameApi().settleNow();
            assertEquals(plain, check(e, all, site + ", bắt lại"));

            // closed and opened
            e.open(new FileStorage(dir.resolve("ws" + seed), "ws"));
            assertFalse(e.sameApi().old(), site);
            e.sameApi().settleNow();
            assertEquals(plain, check(e, all, site + ", mở lại"));
            all.forEach(c -> assertNull(capture(e, c), site + ", mở lại rồi bắt lại: " + c.path()));

            // the user answers every question, right or wrong: lines go together and nothing is lost
            List<ApiMatch.Rule> marks = new ArrayList<>();
            for (int round = 0; round < 6 && !e.sameApi().index().asks().isEmpty(); round++) {
                e.sameApi().index().asks().forEach(q -> ApiMarks.join(marks, q.rule("x")));
                e.sameApi().setMarks(marks, "thử");
                check(e, all, site + ", đánh dấu lần " + round);
            }
            e.open(new FileStorage(dir.resolve("ws" + seed), "ws"));
            e.sameApi().settleNow();
            Map<String, Set<String>> marked = check(e, all, site + ", đánh dấu rồi mở lại");
            assertTrue(marked.size() <= plain.size(), site);

            // and takes everything back: each API has its line again
            e.sameApi().setMarks(List.of(), "bỏ hết");
            assertEquals(plain, check(e, all, site + ", bỏ hết dấu"));
        } finally {
            e.close();
        }
    }

    @Test
    void linesFollowTheApisAndNothingIsLost(@TempDir Path dir) {
        List<Long> seeds = new ArrayList<>();
        for (long s = Integer.getInteger("from", 1); s <= Integer.getInteger("sites", 24); s++) {
            seeds.add(s);
        }
        List<String> bad = Collections.synchronizedList(new ArrayList<>());
        seeds.parallelStream().forEach(s -> {
            try {
                site(s, dir);
            } catch (Throwable t) {
                StackTraceElement at = java.util.Arrays.stream(t.getStackTrace()).filter(x -> x.getClassName().startsWith("themythofcrawl")).findFirst().orElse(null);
                bad.add("trang " + s + ": " + t.toString().substring(0, Math.min(700, t.toString().length())) + " @" + at);
            }
        });
        assertEquals(List.of(), bad);
    }

    /** Lines that turn out to be two true APIs must never have been one. */
    @Test
    void noLineHidesAnotherApi(@TempDir Path dir) {
        for (long seed = 101; seed <= 110; seed++) {
            List<SiteTraffic.Sent> all = SiteTraffic.of(seed);
            Engine e = engine(new MemoryStorage());
            Map<String, String> truth = new HashMap<>();
            all.forEach(c -> truth.put(c.exact(), c.truth()));
            all.forEach(c -> capture(e, c));
            e.sameApi().settleNow();
            for (ApiGroup g : e.groups()) {
                Set<String> of = new HashSet<>();
                g.calls().forEach(c -> of.add(truth.get(c.id())));
                assertEquals(1, of.size(), "trang " + seed + ", " + g.bookKey() + " chứa " + of);
            }
            e.close();
        }
    }
}
