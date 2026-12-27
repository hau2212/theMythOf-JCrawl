package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.core.AccessLook;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;

/** V_16.21 (W2) "So hai vai trò" on the web: the lines, the words, what is hidden, what can be done from there. */
@SuppressWarnings("unchecked")
class V1621WebCompareTest {
    @TempDir
    Path dir;

    private static Blob rq(ApiGroup g, String more, String body) {
        return Blob.of((g.method() + " " + g.path() + " HTTP/1.1\r\nHost: shop.example.test\r\n" + more + "\r\n" + body).getBytes(StandardCharsets.UTF_8));
    }

    private static Blob rs(int status, String more, String body) {
        return Blob.of(("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\n" + more + "\r\n" + body).getBytes(StandardCharsets.UTF_8));
    }

    private static void crawl(ApiGroup g, String body) {
        g.setOriginal(rq(g, "Authorization: Bearer synthetic-crawl\r\n", ""), rs(200, "", body));
        g.setOrigMeta(200, body.length());
    }

    private static RoleResult got(ApiGroup g, String role, int status, String body) {
        RoleResult r = g.results().stream().filter(x -> x.roleKey().equals(role)).findFirst().orElseThrow();
        r.setStatus(status);
        r.setSentRequest(rq(g, "Authorization: Bearer synthetic-" + role + "\r\n", ""));
        r.setResponse(rs(status, "", body));
        r.setLength(body.length());
        r.setElapsedMs(84L);
        r.setState(ResultState.DONE);
        return r;
    }

    private static Map<String, Object> read(MainPanel ui, Object... q) throws Exception {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < q.length; i += 2) {
            m.put((String) q[i], String.valueOf(q[i + 1]));
        }
        return (Map<String, Object>) ui.web.read("compare", m);
    }

    private static List<List<Object>> lines(Map<String, Object> o) {
        return (List<List<Object>>) o.get("lines");
    }

    /** All lines, piece by piece. */
    private static List<List<Object>> all(MainPanel ui, Object... q) throws Exception {
        Map<String, Object> first = read(ui, q);
        List<List<Object>> out = new ArrayList<>(lines(first));
        while (out.size() < n(first, "rows")) {
            Object[] more = java.util.Arrays.copyOf(q, q.length + 2);
            more[q.length] = "from";
            more[q.length + 1] = out.size();
            Map<String, Object> o = read(ui, more);
            assertEquals(first.get("pair"), o.get("pair"));
            assertFalse(lines(o).isEmpty());
            out.addAll(lines(o));
        }
        return out;
    }

    private static int n(Map<String, Object> m, String key) {
        return ((Number) m.get(key)).intValue();
    }

    private static ServerWorld world(Path dir) throws Exception {
        return V1620ExportSameTest.world(dir);
    }

    private static String role(MainPanel ui, int i) {
        return ui.engine.roles().all().get(i).name();
    }

    @Test
    void theLinesAreThoseOfTheTwoAnswers() throws Exception {
        try (ServerWorld w = world(dir)) {
            MainPanel ui = w.t.ui;
            ApiGroup g = ui.engine.group(3);
            String b = role(ui, 1);
            crawl(g, "{\"b\":2,\"a\":1,\"list\":[1,2]}");
            got(g, b, 200, "{\"a\":1,\"b\":3,\"list\":[1],\"new\":true}");
            Map<String, Object> o = read(ui, "id", 3, "b", b);
            assertEquals(Role.ORIGINAL_LABEL, ((Map<String, Object>) o.get("a")).get("key"));
            assertEquals(b, ((Map<String, Object>) o.get("b")).get("key"));
            assertEquals("35 byte, 84 ms", ((Map<String, Object>) o.get("b")).get("size"));
            List<List<Object>> l = lines(o);
            assertEquals(n(o, "rows"), l.size());
            assertEquals("[1, {, 1, {, 0]", l.get(0).toString());
            assertEquals("[2,   \"a\": 1,, 2,   \"a\": 1,, 0]", l.get(1).toString(), "fields stand in the order of their names");
            assertEquals("[3,   \"b\": 2,, 3,   \"b\": 3,, 3]", l.get(2).toString());
            int added = l.stream().filter(x -> x.get(3).toString().contains("\"new\"")).mapToInt(x -> n(x.get(4))).findFirst().orElseThrow();
            assertEquals(2 | 4, added, "a line only the right side has");
            long same = l.stream().filter(x -> (n(x.get(4)) & 3) == 0).count();
            assertEquals(same, n(o, "total") - n(o, "different"));
            assertEquals(l.stream().filter(x -> n(x.get(0)) > 0).count(), l.stream().mapToInt(x -> n(x.get(0))).max().orElseThrow());
        }
    }

    private static int n(Object x) {
        return ((Number) x).intValue();
    }

    @Test
    void theWordsAreThoseOfTheMatrixInBurp() throws Exception {
        try (ServerWorld w = world(dir)) {
            MainPanel ui = w.t.ui;
            for (ApiGroup g : ui.engine.groups()) {
                AccessMatrix m = ListWorld.get(() -> AccessMatrix.look(ui.engine, List.of(g)));
                List<Map<String, Object>> roles = (List<Map<String, Object>>) read(ui, "id", g.gid()).get("roles");
                assertEquals(g.results().size() + 1, roles.size());
                assertEquals(Role.ORIGINAL_LABEL, roles.get(0).get("key"));
                int best = 99;
                for (Map<String, Object> r : roles.subList(1, roles.size())) {
                    AccessMatrix.Cell c = m.rows().get(0).cells().get(r.get("key"));
                    assertEquals(AccessLook.word(c), r.get("label"));
                    best = Math.min(best, AccessLook.rank(c));
                    Map<String, Object> o = read(ui, "id", g.gid(), "b", r.get("key"));
                    assertEquals(AccessLook.why(c, ui.engine.expectedAccess().match(g.branch()) != null), o.get("why"));
                    assertEquals(AccessLook.rank(c) <= 1, o.get("look"));
                    assertEquals(AccessLook.rank(c) <= 1 ? "Vai trò " + r.get("key") + " có được dùng API này không?" : AccessLook.said(c) + ".", o.get("ask"));
                }
                // without a choice: what is worth a look first
                String b = (String) ((Map<String, Object>) read(ui, "id", g.gid()).get("b")).get("key");
                assertEquals(best, AccessLook.rank(m.rows().get(0).cells().get(b)), "API " + g.gid());
            }
        }
    }

    @Test
    void whoNeverCalledItSaysSo() throws Exception {
        try (ServerWorld w = world(dir)) {
            MainPanel ui = w.t.ui;
            ApiGroup g = ui.engine.group(3);
            RoleResult r = g.results().get(0);
            r.setStatus(null);
            r.setResponse(null);
            r.setError("");
            Map<String, Object> o = read(ui, "id", 3, "b", r.roleKey());
            assertEquals("Vai trò này chưa gọi API này", ((Map<String, Object>) o.get("b")).get("none"));
            assertFalse(((String) o.get("question")).contains("gọi được"), "it is not known yet");
            assertTrue(lines(read(ui, "id", 3, "b", r.roleKey(), "part", 2)).stream().allMatch(x -> n(x.get(2)) == 0), "a request that was never sent is not shown as if it was");
            r.setError("Hết thời gian chờ, Authorization: Bearer synthetic-in-error");
            Map<String, Object> b = (Map<String, Object>) read(ui, "id", 3, "b", r.roleKey()).get("b");
            assertEquals("Đã gửi nhưng không có trả lời", b.get("none"));
            assertTrue(((String) b.get("error")).startsWith("Hết thời gian chờ"));
            assertFalse(((String) b.get("error")).contains("synthetic-in-error"));
            assertNull(read(ui, "id", 9_999), "an API that is not there");
            assertNull(read(ui, "id", "x"));
            assertEquals(Role.ORIGINAL_LABEL, ((Map<String, Object>) read(ui, "id", 3, "a", "Không có vai trò này").get("a")).get("key"));
        }
    }

    @Test
    void nothingSecretAndNothingPersonalGoesOut() throws Exception {
        try (ServerWorld w = world(dir)) {
            MainPanel ui = w.t.ui;
            ApiGroup g = ui.engine.group(3);
            String b = role(ui, 1);
            crawl(g, "{\"access_token\":\"SECRET-one\",\"password\":\"SECRET-two\",\"phone\":\"0912345678\",\"note\":\"gọi 0987 654 321\",\"n\":1}");
            RoleResult r = got(g, b, 200, "{\"access_token\":\"SECRET-three\",\"password\":\"SECRET-two\",\"phone\":\"0912345679\",\"note\":\"gọi 0987 654 322\",\"n\":1}");
            String own = ui.engine.roles().all().stream().flatMap(x -> x.rules().stream()).map(h -> h.name()).filter(h -> !h.equalsIgnoreCase("Authorization") && !h.equalsIgnoreCase("Cookie")).findFirst().orElse("X-Own-Key");
            r.setSentRequest(rq(g, "Authorization: Bearer SECRET-four\r\nCookie: sid=SECRET-five\r\n" + own + ": SECRET-six\r\n", "{\"refreshToken\":\"SECRET-seven\"}"));
            for (int part = 0; part < 3; part++) {
                for (int only = 0; only < 2; only++) {
                    String hidden = Json.write(read(ui, "id", 3, "b", b, "part", part, "only", only)), bare = Json.write(read(ui, "id", 3, "b", b, "part", part, "only", only, "bare", 1));
                    assertFalse(hidden.contains("SECRET") || bare.contains("SECRET"), "part " + part);
                    assertFalse(hidden.contains("091234567") || hidden.contains("0987"), hidden);
                    assertEquals(part == 0, bare.contains("0912345678") && bare.contains("0987 654 322"), "shown when asked for");
                }
            }
            // that they differ is still said
            List<List<Object>> l = lines(read(ui, "id", 3, "b", b));
            for (String f : new String[] {"access_token", "phone", "note"}) {
                List<Object> x = l.stream().filter(y -> y.get(1).toString().contains("\"" + f + "\"")).findFirst().orElseThrow();
                assertEquals(x.get(1), x.get(3), f);
                assertEquals(16 | 3, n(x.get(4)), f);
            }
            assertEquals(0, n(l.stream().filter(y -> y.get(1).toString().contains("\"password\"")).findFirst().orElseThrow().get(4)));
            // looking for something hidden finds nothing: what is hidden is not told by the back door
            assertEquals(List.of(), read(ui, "id", 3, "b", b, "find", "0912345678").get("found"));
            assertEquals(1, ((List<?>) read(ui, "id", 3, "b", b, "find", "0912345678", "bare", 1).get("found")).size());
            assertEquals(List.of(), read(ui, "id", 3, "b", b, "find", "secret-one", "bare", 1).get("found"));
        }
    }

    @Test
    void onlyTheDifferencesLeaveOutWhatIsEqualAndNothingElse() throws Exception {
        try (ServerWorld w = world(dir)) {
            MainPanel ui = w.t.ui;
            ApiGroup g = ui.engine.group(3);
            String b = role(ui, 1);
            Random rnd = new Random(7);
            for (int round = 0; round < 60; round++) {
                int n = 1 + rnd.nextInt(round < 50 ? 60 : 3_000);
                StringBuilder x = new StringBuilder("["), y = new StringBuilder("[");
                for (int i = 0; i < n; i++) {
                    x.append(i == 0 ? "" : ",").append(i);
                    y.append(i == 0 ? "" : ",").append(rnd.nextInt(14) == 0 ? "\"k" + i + "\"" : String.valueOf(i));
                }
                crawl(g, x + "]");
                got(g, b, 200, y + "]");
                List<List<Object>> all = all(ui, "id", 3, "b", b), only = all(ui, "id", 3, "b", b, "only", 1);
                // put back what was left out: the same lines again
                List<List<Object>> back = new ArrayList<>();
                for (List<Object> l : only) {
                    if (l.size() == 1) {
                        assertTrue(n(l.get(0)) < 0);
                        for (int i = 0; i < -n(l.get(0)); i++) {
                            List<Object> skipped = all.get(back.size());
                            assertEquals(0, n(skipped.get(4)), "only equal lines are left out");
                            back.add(skipped);
                        }
                    } else {
                        back.add(l);
                    }
                }
                Map<String, Object> o = read(ui, "id", 3, "b", b), p = read(ui, "id", 3, "b", b, "only", 1);
                if (n(o, "different") == 0) {
                    assertEquals(0, only.size());
                    continue;
                }
                assertEquals(all, back, "round " + round);
                assertEquals(n(o, "places"), ((List<?>) o.get("spots")).size());
                assertEquals(((List<?>) o.get("spots")).size(), ((List<?>) p.get("spots")).size());
                for (Map<String, Object> m : List.of(o, p)) {
                    for (Object at : (List<Object>) m.get("spots")) {
                        assertTrue((n((m == o ? all : only).get(n(at)).get(4)) & 3) != 0, "a place that differs");
                    }
                }
            }
        }
    }

    @Test
    @Speed
    void aBigAnswerIsReadInPiecesAndOnlyOnce() throws Exception {
        try (ServerWorld w = world(dir)) {
            MainPanel ui = w.t.ui;
            ApiGroup g = ui.engine.group(3);
            String b = role(ui, 1);
            crawl(g, WebSheetRun.people(9_000, ""));
            got(g, b, 200, WebSheetRun.people(9_000, b));
            long t = System.nanoTime();
            Map<String, Object> o = read(ui, "id", 3, "b", b);
            long first = (System.nanoTime() - t) / 1_000_000;
            assertEquals(WebCompare.PIECE, lines(o).size());
            assertTrue(n(o, "rows") > 60_000, "" + n(o, "rows"));
            assertTrue(Json.write(o).length() < 200_000, "one piece, not all: " + Json.write(o).length());
            t = System.nanoTime();
            Map<String, Object> far = read(ui, "id", 3, "b", b, "from", n(o, "rows") - 10);
            long again = (System.nanoTime() - t) / 1_000_000;
            assertEquals(10, lines(far).size());
            assertEquals(o.get("pair"), far.get("pair"));
            assertFalse(far.containsKey("roles"));
            assertTrue(first < 8_000 && again < 1_500, first + " ms, then " + again + " ms");
            assertEquals(List.of(), lines(read(ui, "id", 3, "b", b, "from", 5_000_000)));
            // over 2 MB
            crawl(g, WebSheetRun.people(30_000, ""));
            assertEquals(true, read(ui, "id", 3, "b", b).get("cut"));
        }
    }

    @Test
    void whatIsSentAgainIsComparedAgain() throws Exception {
        try (ServerWorld w = world(dir)) {
            MainPanel ui = w.t.ui;
            ApiGroup g = ui.engine.group(3);
            String b = role(ui, 1);
            crawl(g, "{\"a\":1}");
            got(g, b, 200, "{\"a\":2}");
            Map<String, Object> one = read(ui, "id", 3, "b", b);
            assertEquals(one, read(ui, "id", 3, "b", b), "nothing new: the browser is told that nothing changed");
            got(g, b, 200, "{\"a\":1}");
            Map<String, Object> two = read(ui, "id", 3, "b", b);
            assertNotEquals(one.get("pair"), two.get("pair"));
            assertEquals(0, n(two, "different"));
            // the two sides changed round
            Map<String, Object> round = read(ui, "id", 3, "a", b, "b", Role.ORIGINAL_LABEL);
            assertEquals(Role.ORIGINAL_LABEL, ((Map<String, Object>) round.get("b")).get("key"));
            assertEquals("", round.get("question"), "the crawl account is not asked about");
        }
    }

    @Test
    void aBugAndAQuestionCanBeTakenBack() throws Exception {
        try (ServerWorld w = world(dir)) {
            MainPanel ui = w.t.ui;
            ApiGroup g = ui.engine.group(3);
            String b = role(ui, 1);
            int bugs = g.bugs().size(), asked = g.qa().size();
            Map<String, Object> bug = (Map<String, Object>) read(ui, "id", 3, "b", b).get("bug");
            Map<String, Object> done = ui.web.act("bug", new HashMap<>(Map.of("id", 3L, "type", (long) n(bug, "type"), "severity", 0L, "status", 1L, "role", b, "note", "Gọi được bằng vai trò khác")));
            w.idle();
            assertEquals(true, done.get("ok"));
            assertEquals(bugs + 1, g.bugs().size());
            var mark = g.bugs().get(g.bugs().size() - 1);
            assertEquals(b, mark.role());
            assertEquals("Gọi được bằng vai trò khác", mark.note());
            assertEquals(themythofcrawl.model.BugMark.Severity.CRITICAL, mark.severity());
            assertEquals(themythofcrawl.model.BugMark.Status.CONFIRMED, mark.status());
            assertTrue(((List<?>) read(ui, "id", 3, "b", b).get("marked")).size() > 0);
            assertEquals(true, ui.web.act("undo", new HashMap<>(Map.of("no", done.get("undo")))).get("ok"));
            assertEquals(bugs, g.bugs().size());

            String text = (String) read(ui, "id", 3, "b", b).get("question");
            done = ui.web.act("ask", new HashMap<>(Map.of("id", 3L, "text", text)));
            assertEquals(asked + 1, g.qa().size());
            assertEquals(text, g.qa().get(asked).question());
            ui.web.act("undo", new HashMap<>(Map.of("no", done.get("undo"))));
            assertEquals(asked, g.qa().size());

            assertEquals(false, ui.web.act("ask", new HashMap<>(Map.of("id", 3L, "text", "  "))).get("ok"));
            assertEquals(false, ui.web.act("ask", new HashMap<>(Map.of("id", 999L, "text", "a"))).get("ok"));
            assertEquals(false, ui.web.act("bug", new HashMap<>(Map.of("id", 999L))).get("ok"));
            done = ui.web.act("bug", new HashMap<>(Map.of("id", 3L, "type", 99L, "severity", -1L)));
            assertEquals(true, done.get("ok"), "numbers out of range fall back to the usual ones");
            assertEquals(asked, g.qa().size());
        }
    }
}
