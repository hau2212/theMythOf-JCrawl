package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.carry.TwoMachines.Side;
import themythofcrawl.export.HarExport;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;

/** V_16.16 (R5): "gói nhẹ", the APIs without a request, a response or a token. */
class V1616LightTest {
    static final Part LIGHT = new Part(List.of(), false, true);

    static IntStream seeds() {
        int from = Integer.getInteger("gop.tu", 1);
        return IntStream.range(from, from + Integer.getInteger("gop.luot", 8));
    }

    private static ApiGroup only(Side s, String path) {
        return s.e.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow();
    }

    /** An API the workspace has is called once more; @return its line */
    private static ApiGroup again(Side s, String method, String path, int status) {
        s.e.process(new Engine.Message(new themythofcrawl.model.Service("api.example.test", 443, true), V1613KeepOkTest.req(method, path), V1613KeepOkTest.resp(status, "{\"lai\":\"" + status + "\"}"),
                "https://api.example.test" + path), "Proxy", true, s.e.activeBranch().id());
        return only(s, path);
    }

    private static Merge.Result back(Side p, Side c, Path tmp, String name) throws IOException {
        try (Pack.Opened b = TwoMachines.giveBack(c, tmp, name, false)) {
            assertNotNull(b, name + " has something to give back");
            Merge.Result r = p.merge(b).result();
            TwoMachines.sound(p);
            return r;
        }
    }

    private static String everything(Path dir) {
        StringBuilder b = new StringBuilder();
        try (var s = Files.walk(dir)) {
            for (Path f : s.filter(Files::isRegularFile).toList()) {
                byte[] x = Files.readAllBytes(f);
                b.append(new String(f.toString().endsWith(".gz") ? new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(x)).readAllBytes() : x,
                        StandardCharsets.UTF_8)).append('\n');
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ easy
    @Test
    void noTokenAndNoBodyLeaves(@TempDir Path tmp) {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.e.setDestination("Kho");
            ApiGroup g = p.capture("POST", "/api/kho/1001?trang=2", 200);
            p.send(g, 403);
            p.send(g, 200);
            p.resend(g, 404);
            p.e.flush();
            assertTrue(everything(p.dir).contains("Bearer CRAWL") && everything(p.dir).contains("Bearer USER"), "the parent has them");
            Path cd = V1616PartTest.carry(p, tmp, "con", LIGHT);
            String all = everything(cd);
            for (String secret : List.of("Bearer CRAWL", "Bearer USER", "\"vai\"", "\"goc\"", "\"tu\":")) {
                assertFalse(all.contains(secret), secret + " is in the folder of the child");
            }
            assertTrue(Clones.children(p.dir).get(0).light());
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                ApiGroup there = only(c, "/api/kho/1001?trang=2");
                assertTrue(there.bare());
                assertEquals("Kho", there.branch());
                assertEquals(g.origStatus(), there.origStatus());
                assertEquals(g.origLength(), there.origLength());
                assertEquals(200, there.results().get(0).status());
                assertNull(c.e.responseOf(there, there.origResult()));
                TwoMachines.sound(c);
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false), "opened and closed: nothing to give back");
            }
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                assertTrue(only(c, "/api/kho/1001?trang=2").bare(), "also after a second opening");
                assertNull(TwoMachines.giveBack(c, tmp, "khong2", false));
            }
        }
    }

    /** The request line that stands in for the request is never sent. */
    @Test
    void nothingIsSentUntilItIsCaughtHere(@TempDir Path tmp) throws Exception {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.e.setDestination("Kho");
            p.capture("DELETE", "/api/kho/1001", 200);
            Path cd = V1616PartTest.carry(p, tmp, "con", LIGHT);
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                AtomicInteger sent = new AtomicInteger();
                c.site.answer = r -> {
                    sent.incrementAndGet();
                    return V1613KeepOkTest.resp(200, "{}");
                };
                ApiGroup g = only(c, "/api/kho/1001");
                c.e.replay(g, g.results());
                c.e.replayQuiet(g, g.results());
                c.e.forceRawReplay(g, List.of(g.origResult()));
                c.e.sendEachRoleOwnObject(g, g.results());
                assertFalse(c.e.sendWithUniqueRefresh(g, g.results()));
                c.e.probeRole(g, c.e.roles().all().get(0));
                V1613KeepOkTest.waitSends(c.e);
                assertEquals(0, sent.get());
                assertEquals("", c.e.toRepeater(g, g.results(), false));
                assertTrue(g.bare());
                assertEquals(200, g.origStatus(), "and what is shown did not change");
                assertFalse(HarExport.build(c.e, List.of(g), false, true).contains("/api/kho/1001"));
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false));

                ApiGroup again = again(c, "DELETE", "/api/kho/1001", 200);
                assertEquals(g.gid(), again.gid(), "the same line");
                assertFalse(g.bare());
                assertTrue(TwoMachines.text(g.origRequest()).contains("Bearer CRAWL"));
                c.e.forceRawReplay(g, g.results());
                V1613KeepOkTest.waitSends(c.e);
                assertEquals(g.results().size(), sent.get());
                assertTrue(c.site.sent.stream().anyMatch(x -> x.contains("Bearer USER")), "with the roles of this computer");
            }
        }
    }

    // ------------------------------------------------------------------ hard
    @Test
    void theParentKeepsItsOwnWhenNothingWasCaughtThere(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.e.setDestination("Kho");
            ApiGroup g = p.get("/api/kho");
            p.send(g, 403);
            Map<String, String> was = TwoMachines.seen(g);
            Path cd = V1616PartTest.carry(p, tmp, "con", LIGHT);
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                ApiGroup there = only(c, "/api/kho");
                c.e.putBug(there, BugMark.create(BugMark.Type.OTHER, null, null, "USER", "lỗi ở nhà", "b"));
                c.e.moveToPath(List.of(there), "Kho > Tồn", "");
                Merge.Result r = back(p, c, tmp, "ve1");
                assertTrue(r.conflicts.isEmpty(), r.conflicts.toString());
                Map<String, String> now = TwoMachines.seen(p.e.group(g.gid()));
                assertEquals("Kho > Tồn", now.get("nhanh"));
                assertEquals(1, p.e.group(g.gid()).bugs().size());
                for (String k : List.of("api", "msg", "ok", "goc", "vai USER", "cu")) {
                    assertEquals(was.get(k), now.get(k), k);
                }
                assertFalse(p.e.group(g.gid()).bare());
            }
        }
    }

    /** Caught again there with an error: the parent's 200 stays in use, the other one is in "Bản cũ". */
    @Test
    void aCaptureThereDoesNotReplaceTheGoodOneHere(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.e.setDestination("Kho");
            ApiGroup g = p.get("/api/kho");
            String mine = TwoMachines.text(g.origResponse());
            Path cd = V1616PartTest.carry(p, tmp, "con", LIGHT);
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                again(c, "GET", "/api/kho", 500);
                ApiGroup there = only(c, "/api/kho");
                assertEquals(200, there.origStatus(), "an error does not take the place of what was a 200");
                ApiGroup ok = again(c, "GET", "/api/kho", 200);
                assertFalse(ok.bare());
                String theirs = TwoMachines.text(ok.origResponse());
                back(p, c, tmp, "ve1");
                ApiGroup now = p.e.group(g.gid());
                assertEquals(200, now.origStatus());
                assertEquals(mine, TwoMachines.text(now.origResponse()), "the parent's own");
                assertTrue(TwoMachines.seen(now).get("cu").contains(theirs.substring(theirs.indexOf('{'))), "the other one is kept beside it");
                assertNull(TwoMachines.giveBack(c, tmp, "ve2", false));
            }
        }
    }

    /** The parent had only an error, home got a 200: that one is used. */
    @Test
    void theGoodOneOfHomeIsUsed(@TempDir Path tmp) throws IOException {
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            p.e.setDestination("Kho");
            ApiGroup g = p.capture("GET", "/api/kho", 500);
            Path cd = V1616PartTest.carry(p, tmp, "con", LIGHT);
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                ApiGroup there = again(c, "GET", "/api/kho", 200);
                assertFalse(there.bare());
                String theirs = TwoMachines.text(there.origResponse());
                back(p, c, tmp, "ve1");
                assertEquals(200, p.e.group(g.gid()).origStatus());
                assertEquals(theirs, TwoMachines.text(p.e.group(g.gid()).origResponse()));
            }
        }
    }

    /**
     * Each computer caught the API on its own, the parent has a 200 and home a 302. Something sent at home later is made from that
     * 302: it does not put it in the place of the 200, in no round.
     */
    @Test
    void theParentsGoodOneStaysWhenHomeGoesOnWithItsOwn(@TempDir Path tmp) throws IOException {
        for (boolean light : new boolean[] {false, true}) {
            Path at = Files.createDirectories(tmp.resolve("" + light));
            try (Side p = new Side(at.resolve("cha"), TwoMachines.PC)) {
                p.e.setDestination("Kho");
                p.get("/api/kho");
                Path cd = V1616PartTest.carry(p, at, "con", light ? LIGHT : Part.ALL);
                p.e.setDestination("Đơn");
                ApiGroup g = p.get("/api/don");
                String mine = TwoMachines.text(g.origResponse());
                try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                    c.e.setDestination("Đơn");
                    ApiGroup there = c.capture("GET", "/api/don", 302);
                    back(p, c, at, "ve1");
                    assertEquals(mine, TwoMachines.text(p.e.group(g.gid()).origResponse()));
                    c.send(there, 200);
                    back(p, c, at, "ve2");
                    ApiGroup now = p.e.group(g.gid());
                    assertEquals(200, now.origStatus());
                    assertEquals(mine, TwoMachines.text(now.origResponse()), "light " + light);
                    assertEquals(200, now.results().get(0).status(), "what home sent is there");
                    c.resend(there, 404);
                    back(p, c, at, "ve3");
                    now = p.e.group(g.gid());
                    assertEquals(mine, TwoMachines.text(now.origResponse()));
                    assertEquals(1, now.versions().stream().filter(v -> v.exchange().status() == 302).count(), "home's own is kept once");
                }
            }
        }
    }

    // ------------------------------------------------------------------ very hard
    /** Anything at all on both sides, three rounds: no API, no number and no message of the parent is ever lost. */
    @ParameterizedTest
    @MethodSource("seeds")
    void anyWorkOnBothSides(int seed, @TempDir Path tmp) throws IOException {
        Random r = new Random(seed * 15_485_863L);
        try (Side p = new Side(tmp.resolve("cha"), TwoMachines.PC)) {
            TwoMachines.work(p, r, 40, false);
            List<String> all = p.e.groups().stream().map(ApiGroup::branch).distinct().toList();
            Part part = new Part(r.nextBoolean() ? List.of() : List.of(all.get(r.nextInt(all.size()))), false, true);
            Path cd = V1616PartTest.carry(p, tmp, "con", part);
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                TwoMachines.sound(c);
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false), "nothing was done yet");
                for (int round = 1; round <= 3; round++) {
                    TwoMachines.work(p, r, 4 + r.nextInt(15), false);
                    TwoMachines.work(c, r, 10 + r.nextInt(25), false);
                    Map<Integer, Map<String, String>> main = TwoMachines.seen(p.e);
                    Map<Integer, String> bodies = new TreeMap<>();
                    main.forEach((g, m) -> bodies.put(g, body(m.get("msg"))));
                    List<Integer> without = p.e.groups().stream().filter(ApiGroup::bare).map(ApiGroup::gid).toList();   // deleted here, changed there
                    List<Integer> bare = c.e.groups().stream().filter(ApiGroup::bare).map(ApiGroup::gid).toList();
                    try (Pack.Opened back = TwoMachines.giveBack(c, tmp, "ve" + round, r.nextInt(4) == 0)) {
                        if (back == null) {
                            continue;
                        }
                        Merge.Result res = p.merge(back).result();
                        List<String> bad = new ArrayList<>();
                        for (int g : main.keySet()) {
                            ApiGroup now = group(p.e, g);
                            if (now == null) {
                                if (!res.delete.contains(g)) {
                                    bad.add("lost " + g);
                                }
                                continue;
                            }
                            if (now.bare() && !without.contains(g)) {
                                bad.add(g + " lost its messages");
                            }
                            String text = TwoMachines.seen(now).toString();
                            if (!text.contains(bodies.get(g))) {
                                bad.add(g + " lost " + bodies.get(g));
                            }
                        }
                        for (int g : bare) {
                            Integer m = res.gids.get(g);
                            if (m != null && main.containsKey(m) && !main.get(m).get("msg").equals(TwoMachines.seen(group(p.e, m)).get("msg"))) {
                                bad.add(m + " changed though it was not caught there");
                            }
                        }
                        assertTrue(bad.isEmpty(), bad.toString());
                    }
                    TwoMachines.sound(p);
                }
            }
        }
    }

    private static String body(String msg) {
        int i = msg.lastIndexOf("\r\n\r\n");
        return i < 0 ? "" : msg.substring(i + 4);
    }

    private static ApiGroup group(Engine e, int gid) {
        ApiGroup g = e.group(gid);
        return g != null ? g : e.hiddenGroups().stream().filter(x -> x.gid() == gid).findFirst().orElse(null);
    }
}
