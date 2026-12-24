package themythofcrawl.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.Json;

/** V_16.17: a round is read page by page, a read that fails is tried again, a write never is. */
class V1617ServerRetryTest {
    private static final String BASE = "https://tracking.example.test";
    private static final TrackingConfig CFG = new TrackingConfig(BASE, "", "", "", "3", "an", 0, 0, "");

    private static Map<String, Object> line(int id) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "l" + id);
        m.put("round", "3");
        m.put("method", "GET");
        m.put("url", "https://shop.example.test/api/v1/muc/" + id);
        m.put("name", "");
        return m;
    }

    private static List<Map<String, Object>> lines(int from, int to) {
        List<Map<String, Object>> l = new ArrayList<>();
        for (int i = from; i < to; i++) {
            l.add(line(i));
        }
        return l;
    }

    private static TrackingClient.Page page(int count, String next, List<?> of) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("count", count);
        m.put("next", next);
        m.put("results", of);
        return new TrackingClient.Page(200, Json.write(m), "");
    }

    private static TrackingClient.Page status(int s) {
        return new TrackingClient.Page(s, "", "");
    }

    /** Answers in turn; writes down what was asked for. */
    private static final class Script implements TrackingClient.Transport, TrackingClient.Watch {
        final List<Object> answers = new ArrayList<>();
        final List<String> asked = new ArrayList<>(), told = new ArrayList<>();
        final List<Long> waits = new ArrayList<>();
        int stopAt = -1;
        boolean waiting;

        Script(Object... a) {
            answers.addAll(List.of(a));
        }

        @Override
        public TrackingClient.Page get(String url, String h, String v) throws IOException {
            assertTrue(waiting, "it is known that an answer is waited for");
            asked.add(url.substring(url.indexOf("/round/") + 7));
            Object o = answers.size() > 1 ? answers.remove(0) : answers.get(0);
            if (o instanceof IOException e) {
                throw e;
            }
            return (TrackingClient.Page) o;
        }

        @Override
        public void page(int page, int of) {
            told.add(page + "/" + of);
        }

        @Override
        public void again(int attempt, String why) {
            told.add("lần " + attempt + ": " + why);
        }

        @Override
        public boolean pause(long ms) {
            if (ms > 0) {
                waits.add(ms);
            }
            return stopAt < 0 || asked.size() < stopAt;
        }

        @Override
        public void asking(boolean on) {
            waiting = on;
        }

        TrackingClient client() {
            return new TrackingClient(this, (u, h, v, b) -> {
                throw new AssertionError("nothing is written here");
            });
        }

        TrackingClient.Result fetch() {
            return client().fetch(CFG, "t", this);
        }
    }

    @Test
    void pagesAreReadOneAfterTheOtherAndCounted() {
        String n = BASE + "/round/3/path/?page=";
        Script s = new Script(page(5, n + 2, lines(0, 2)), page(5, n + 3, lines(2, 4)), page(5, null, lines(4, 5)));
        TrackingClient.Result r = s.fetch();
        assertNull(r.error());
        assertEquals(5, r.items().size());
        assertEquals(5, r.total());
        assertFalse(r.moved());
        assertEquals(List.of("1/0", "2/3", "3/3"), s.told);
        assertTrue(s.waits.isEmpty());
    }

    @Test
    void aReadThatFailsIsTriedThreeMoreTimesWithLongerWaits() {
        for (Object bad : List.of(status(500), status(502), status(503), status(504), status(429), status(408), new IOException("mất mạng"))) {
            Script s = new Script(bad, bad, bad, page(1, null, lines(0, 1)));
            TrackingClient.Result r = s.fetch();
            assertTrue(r.ok(), r.error());
            assertEquals(4, s.asked.size());
            assertEquals(3, s.waits.size());
            assertTrue(s.waits.get(0) < s.waits.get(1) && s.waits.get(1) < s.waits.get(2), s.waits.toString());
            assertEquals(3, s.told.stream().filter(x -> x.startsWith("lần ")).count());

            Script never = new Script(bad);
            r = never.fetch();
            assertFalse(r.ok());
            assertFalse(r.stopped());
            assertEquals(4, never.asked.size(), "four times and no more");
            assertTrue(r.items().isEmpty(), "half a round is not a round");
        }
    }

    @Test
    void whatWillNotPassIsNotTriedAgain() {
        for (int bad : new int[] {400, 401, 403, 404, 405, 302, 501}) {
            Script s = new Script(status(bad));
            assertFalse(s.fetch().ok());
            assertEquals(1, s.asked.size(), "HTTP " + bad);
        }
        Script s = new Script(new TrackingClient.Page(200, "<!doctype html>", ""));
        assertFalse(s.fetch().ok());
        assertEquals(1, s.asked.size());
    }

    @Test
    void aFailureInTheMiddleAsksForThatPageOnly() {
        String n = BASE + "/round/3/path/?page=";
        Script s = new Script(page(4, n + 2, lines(0, 2)), status(503), new IOException("x"), page(4, null, lines(2, 4)));
        assertEquals(4, s.fetch().items().size());
        assertEquals(1, s.asked.stream().filter(x -> !x.contains("page=")).count());
        assertEquals(3, s.asked.stream().filter(x -> x.contains("page=2")).count());

        s = new Script(page(4, n + 2, lines(0, 2)), status(503));
        TrackingClient.Result r = s.fetch();
        assertFalse(r.ok());
        assertEquals(5, s.asked.size());
    }

    @Test
    void stopEndsBetweenPagesAndInsteadOfTheNextTry() {
        String n = BASE + "/round/3/path/?page=";
        Script s = new Script(page(9, n + 2, lines(0, 3)), page(9, n + 3, lines(3, 6)), page(9, null, lines(6, 9)));
        s.stopAt = 2;
        TrackingClient.Result r = s.fetch();
        assertTrue(r.stopped());
        assertFalse(r.ok());
        assertEquals(2, s.asked.size());

        s = new Script(status(503));
        s.stopAt = 1;
        assertTrue(s.fetch().stopped());
        assertEquals(1, s.asked.size());
        assertTrue(s.waits.isEmpty(), "it does not wait before it stops");
    }

    @Test
    void linesThatMoveBetweenTwoPagesAreNotLost() {
        String n = BASE + "/round/3/path/?page=";
        // one line is removed while page 1 is read: what was first on page 2 is now last on page 1 and is seen by nobody
        Script s = new Script(page(6, n + 2, lines(0, 3)), page(5, null, lines(4, 6)), page(5, n + 2, lines(1, 4)), page(5, null, lines(4, 6)));
        TrackingClient.Result r = s.fetch();
        assertTrue(r.ok());
        assertEquals(5, r.items().size());
        assertFalse(r.moved());
        assertEquals(4, s.asked.size());

        // one is added at the front: the last of page 1 comes again on page 2, once is enough
        List<Map<String, Object>> second = new ArrayList<>(lines(2, 6));
        s = new Script(page(6, n + 2, lines(0, 3)), page(7, null, second), page(7, n + 2, lines(0, 3)), page(7, null, lines(3, 7)));
        r = s.fetch();
        assertEquals(7, r.items().size());
        assertEquals(7, r.items().stream().map(ServerItem::id).distinct().count());

        // still moving the second time: what there is, and the page says so
        s = new Script(page(9, n + 2, lines(0, 3)), page(9, null, lines(4, 6)));
        s.answers.add(page(9, n + 2, lines(0, 3)));
        s.answers.add(page(9, null, lines(4, 6)));
        r = s.fetch();
        assertTrue(r.ok());
        assertTrue(r.moved());
        assertEquals(5, r.items().size());
        assertEquals(4, s.asked.size(), "twice and no more");
    }

    @Test
    void aServerThatGoesInCirclesIsLeft() {
        String n = BASE + "/round/3/path/?page=";
        Script s = new Script(page(9, n + 2, lines(0, 3)), page(9, n + 2, lines(3, 6)));
        TrackingClient.Result r = s.fetch();
        assertFalse(r.ok());
        assertEquals(2, s.asked.size());
        s = new Script(page(9, BASE + "/round/3/path/", lines(0, 3)));
        assertFalse(s.fetch().ok());
        assertTrue(s.asked.size() <= 2, s.asked.toString());
    }

    @Test
    void theNextPageMayBeNamedInEveryWayButNeverOnAnotherHost() {
        for (String next : List.of("?page=2", "/round/3/path/?page=2", BASE + "/round/3/path/?page=2", "http://tracking.example.test/round/3/path/?page=2",
                "http://tracking.example.test:80/round/3/path/?page=2")) {
            List<String> urls = new ArrayList<>();
            TrackingClient c = new TrackingClient((u, h, v) -> {
                urls.add(u);
                return urls.size() == 1 ? page(3, next, lines(0, 2)) : page(3, null, lines(2, 3));
            });
            assertEquals(3, c.fetch(CFG, "t").items().size(), next);
            assertTrue(urls.get(1).startsWith("https://tracking.example.test/"), urls.get(1));
            assertTrue(urls.get(1).endsWith("page=2"), urls.get(1));
        }
        for (String next : List.of("https://evil.example.test/round/3/path/?page=2", "//evil.example.test/x", "http://evil.example.test/", "ftp://tracking.example.test/x", "https://tracking.example.test@evil.example.test/x")) {
            List<String> urls = new ArrayList<>();
            TrackingClient c = new TrackingClient((u, h, v) -> {
                urls.add(u);
                return page(3, next, lines(0, 2));
            });
            assertFalse(c.fetch(CFG, "t").ok(), next);
            assertEquals(1, urls.size(), "the token goes nowhere else: " + next);
        }
    }

    @Test
    void aWriteIsSentOnceWhateverComesBack() {
        ServerItem i = ServerItem.from(line(1));
        for (Object bad : List.of(status(500), status(503), status(429), status(408), new IOException("mất mạng"))) {
            int[] sent = new int[1];
            TrackingClient c = new TrackingClient((u, h, v) -> new TrackingClient.Page(200, Json.write(line(1)), ""), (u, h, v, b) -> {
                sent[0]++;
                if (bad instanceof IOException e) {
                    throw e;
                }
                return (TrackingClient.Page) bad;
            }).gaps(1, 1, 1);
            TrackingClient.Update u = c.update(CFG, "t", "l1", Map.of("name", "x"));
            assertFalse(u.ok());
            assertEquals(1, sent[0]);
            boolean asks = !(bad instanceof TrackingClient.Page p) || p.status() != 429;
            assertEquals(asks, u.unsure(), String.valueOf(bad));
            WriteOne.Done d = WriteOne.run(c, CFG, "t", WriteLog.Want.of(i, Map.of("name", "x")), new TrackingClient.Watch() { }, () -> true, () -> { });
            assertEquals(2, sent[0], "once for this call too");
            assertEquals(WriteLog.State.FAILED, d.line().state(), "read again: it is not there");
        }
    }

    @Test
    void anAnswerThatIsLostIsLookedUp() {
        Map<String, Object> on = line(1);
        TrackingClient c = new TrackingClient((u, h, v) -> new TrackingClient.Page(200, Json.write(on), ""), (u, h, v, b) -> {
            on.put("name", "x");
            throw new IOException("không có trả lời");
        }).gaps(1);
        WriteOne.Done d = WriteOne.run(c, CFG, "t", WriteLog.Want.of(ServerItem.from(line(1)), Map.of("name", "x")), new TrackingClient.Watch() { }, () -> true, () -> { });
        assertEquals(WriteLog.State.DONE, d.line().state());
        assertNotNull(d.item());
    }

    @Test
    void aBigRoundIsReadToItsEnd() {
        int[] asked = new int[1];
        TrackingClient c = new TrackingClient((u, h, v) -> {
            int at = asked[0]++;
            return page(20_000, at < 199 ? "?page=" + (at + 2) : null, lines(at * 100, at * 100 + 100));
        });
        TrackingClient.Result r = c.fetch(CFG, "t");
        assertEquals(20_000, r.items().size());
        assertEquals(200, asked[0]);
        assertFalse(r.moved());
    }
}
