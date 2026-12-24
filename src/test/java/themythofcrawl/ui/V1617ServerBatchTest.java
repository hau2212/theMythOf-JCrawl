package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.server.WriteLog;
import themythofcrawl.server.WriteLog.Batch;
import themythofcrawl.server.WriteLog.State;
import themythofcrawl.server.WriteLog.Want;

/** V_16.17: many lines are written, stopped, go on, are taken back as a whole, also after Burp was closed. */
class V1617ServerBatchTest {
    private static FakeTracking world(Path dir, int n) throws Exception {
        FakeTracking s = new FakeTracking();
        for (int i = 1; i <= n; i++) {
            Map<String, Object> m = new HashMap<>(V117ServerTest.line("a" + i, "100", "GET", "https://shop.example.test/api/v1/muc/" + i, 200, "an", "", 1));
            m.put("order", i);
            s.put("100", m);
        }
        s.open(dir, "100");
        s.fetch();
        assertEquals(n, s.ui.tracking.items().size());
        s.calls.clear();
        return s;
    }

    private static List<Want> names(FakeTracking s, String word) {
        return s.ui.tracking.items().stream().map(i -> Want.of(i, Map.of("name", word + i.id()))).toList();
    }

    private static WriteLog log(FakeTracking s) {
        return s.ui.tracking.writes.log();
    }

    private static ServerWrites.Outcome write(FakeTracking s, List<Want> l) throws Exception {
        return s.start(s.ui.tracking.place(), l, "");
    }

    @Test
    void aWholeWriteAndTheWholeWayBack(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 30)) {
            int[] told = new int[1];
            FakeTracking.edt(() -> s.ui.tracking.writes.onProgress(() -> told[0]++));
            ServerWrites.Outcome o = write(s, names(s, "n"));
            assertNull(FakeTracking.why(o));
            assertEquals(30, s.writes(), "each line once");
            assertEquals("na30", s.line("a30").get("name"));
            FakeTracking.edt(() -> assertEquals("na7", s.ui.tracking.items().stream().filter(i -> i.id().equals("a7")).findFirst().orElseThrow().name(), "known without reading the round again"));
            assertTrue(told[0] >= 30, told[0] + "");
            assertNull(FakeTracking.why(s.undo(log(s).last(s.ui.tracking.place()))));
            assertEquals(60, s.writes());
            for (int i = 1; i <= 30; i++) {
                assertEquals("", s.line("a" + i).get("name"));
            }
            assertNull(log(s).last(s.ui.tracking.place()), "it is taken back: there is nothing more");
        }
    }

    @Test
    void stopThenGoOnWritesEveryLineOnce(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 20)) {
            s.meanwhile = c -> {
                if (c.equals("PATCH 100/path/a7/")) {
                    s.ui.tracking.writes.stop();
                }
            };
            ServerWrites.Outcome o = write(s, names(s, "n"));
            assertEquals("", o.why(), "the user did it");
            assertEquals(7, o.batch().there());
            assertEquals(13, o.batch().rest().size());
            assertEquals(7, s.writes());
            assertNull(s.ui.tracking.writes.running());
            s.meanwhile = c -> { };
            o = s.end(e -> s.ui.tracking.writes.resume(o(s), false, e));
            assertNull(FakeTracking.why(o));
            assertEquals(20, s.writes(), "no line twice");
            assertEquals(20, o.batch().there());
            assertEquals(1, log(s).all().size(), "still the same write");
            FakeTracking.edt(() -> assertFalse(s.ui.tracking.writes.resume(o(s), true, x -> { }), "nothing is left"));
        }
    }

    private static Batch o(FakeTracking s) {
        List<Batch> l = log(s).all();
        return l.get(l.size() - 1);
    }

    @Test
    void theNetworkGoesInTheMiddle(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 10)) {
            s.meanwhile = c -> s.down |= c.equals("GET 100/path/a5/");
            ServerWrites.Outcome o = write(s, names(s, "n"));
            assertTrue(o.why().startsWith("Mất kết nối"), o.why());
            assertEquals(4, o.batch().there());
            assertEquals(6, o.batch().rest().size(), "the line it was at is not spoilt by it");
            assertTrue(s.calls.stream().filter(c -> c.equals("GET 100/path/a5/")).count() == 4, "a read is tried again");
            assertTrue(s.calls.stream().noneMatch(c -> c.contains("a6")), "the rest would end the same way");
            s.down = false;
            s.meanwhile = c -> { };
            assertNull(FakeTracking.why(s.end(e -> s.ui.tracking.writes.resume(o(s), false, e))));
            assertEquals(10, s.writes());
        }
    }

    @Test
    void anAnswerThatNeverComesIsNotAskedForTwice(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 5)) {
            s.deaf = true;
            ServerWrites.Outcome o = write(s, names(s, "n"));
            assertNull(FakeTracking.why(o), "each was read again and is there");
            assertEquals(5, s.writes());
            assertEquals(5, o.batch().there());
        }
        // and when it cannot be read either
        try (FakeTracking s = world(dir.resolve("b"), 3)) {
            s.deaf = true;
            s.meanwhile = c -> s.down |= s.writes() == 2 && c.startsWith("GET");
            ServerWrites.Outcome o = write(s, names(s, "n"));
            assertTrue(o.why().startsWith("Mất kết nối"), o.why());
            assertEquals(State.SENDING, o.batch().lines().get(1).state(), "nobody knows, and it says so");
            assertEquals(2, s.writes());
            s.deaf = false;
            s.down = false;
            s.meanwhile = c -> { };
            o = s.end(e -> s.ui.tracking.writes.resume(o(s), false, e));
            assertNull(FakeTracking.why(o));
            assertEquals(3, s.writes(), "the second one was there already: read, not written");
            assertEquals(State.SAME, o.batch().lines().get(1).state());
        }
    }

    @Test
    void whatSomebodyElseChangedIsPassedOverAndDecidedLater(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 6)) {
            List<Want> l = names(s, "n");
            s.line("a2").put("name", "cua binh");
            s.line("a2").put("updated_by", "binh");
            s.line("a4").put("name", "na4");
            s.line("a5").put("note", "ghi chú của Bình");
            ServerWrites.Outcome o = write(s, l);
            assertEquals(State.CLASH, o.batch().lines().get(1).state());
            assertEquals(State.SAME, o.batch().lines().get(3).state());
            assertEquals(State.DONE, o.batch().lines().get(4).state(), "another field is not mine to mind");
            assertEquals("ghi chú của Bình", s.line("a5").get("note"));
            assertEquals("cua binh", s.line("a2").get("name"));
            assertEquals(4, s.writes());
            Map<String, WriteLog.Clash> c = log(s).clashes(s.ui.tracking.place());
            assertEquals(List.of("a2"), List.copyOf(c.keySet()));
            assertEquals("cua binh", c.get("a2").of().now().get("name"));

            // over it, but only over what was seen
            Want over = c.get("a2").of().want().over(c.get("a2").of().now());
            s.line("a2").put("name", "binh doi nua");
            assertNotNull(FakeTracking.why(write(s, List.of(over))), "changed once more: asked once more");
            assertEquals("binh doi nua", s.line("a2").get("name"));
            c = log(s).clashes(s.ui.tracking.place());
            assertNull(FakeTracking.why(write(s, List.of(c.get("a2").of().want().over(c.get("a2").of().now())))));
            assertEquals("na2", s.line("a2").get("name"));
            assertTrue(log(s).clashes(s.ui.tracking.place()).isEmpty());

            // or left as it is
            Want again = Want.of(s.ui.tracking.items().get(0), Map.of("name", "khac"));
            s.line("a1").put("name", "cua chi");
            write(s, List.of(again));
            java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            FakeTracking.edt(() -> s.ui.tracking.writes.keep(List.copyOf(log(s).clashes(s.ui.tracking.place()).values()), done::countDown));
            assertTrue(done.await(10, java.util.concurrent.TimeUnit.SECONDS));
            assertTrue(log(s).clashes(s.ui.tracking.place()).isEmpty());
            assertEquals("cua chi", s.line("a1").get("name"));
        }
    }

    @Test
    void takingBackLeavesWhatOthersChangedLater(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 5)) {
            s.line("a3").put("name", "tên đầu");
            s.fetch();
            write(s, names(s, "n"));
            s.line("a2").put("name", "binh sua sau");
            ServerWrites.Outcome o = s.undo(log(s).last(s.ui.tracking.place()));
            assertEquals(4, o.batch().there());
            assertEquals(1, o.batch().count(State.CLASH));
            assertEquals("binh sua sau", s.line("a2").get("name"));
            assertEquals("tên đầu", s.line("a3").get("name"));
            assertTrue(log(s).clashes(s.ui.tracking.place()).isEmpty(), "a way back that is not needed is no question");
        }
    }

    @Test
    void aLineThatIsGoneDoesNotStopTheOthers(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 4)) {
            List<Want> l = names(s, "n");
            s.rounds.get("100").removeIf(m -> "a2".equals(m.get("id")));
            ServerWrites.Outcome o = write(s, l);
            assertEquals(3, o.batch().there());
            assertEquals(State.FAILED, o.batch().lines().get(1).state());
            assertTrue(o.batch().lines().get(1).why().contains("không còn trên server"));
        }
    }

    @Test
    void afterBurpWasClosedItIsStillThereAndGoesOn(@TempDir Path dir) throws Exception {
        String id;
        try (FakeTracking s = world(dir, 8)) {
            s.meanwhile = c -> {
                if (c.equals("PATCH 100/path/a3/")) {
                    s.ui.tracking.writes.stop();
                }
            };
            id = write(s, names(s, "n")).batch().id();
        }
        try (FakeTracking s = new FakeTracking()) {
            for (int i = 1; i <= 8; i++) {
                s.put("100", new HashMap<>(V117ServerTest.line("a" + i, "100", "GET", "https://shop.example.test/api/v1/muc/" + i, 200, "an", i <= 3 ? "na" + i : "", 1)));
            }
            s.open(dir, "100");
            Batch b = log(s).of(id);
            assertNotNull(b);
            assertEquals(3, b.there());
            assertEquals(5, b.rest().size());
            s.fetch();
            assertNull(FakeTracking.why(s.end(e -> s.ui.tracking.writes.resume(b, false, e))));
            assertEquals(5, s.writes());
            assertNull(FakeTracking.why(s.undo(log(s).of(id))), "and all eight can be taken back");
            assertEquals("", s.line("a1").get("name"));
            assertEquals("", s.line("a8").get("name"));
        }
    }

    @Test
    void aFileThatWasCutOffKeepsTheRest(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 4)) {
            write(s, names(s, "n"));
            write(s, names(s, "m"));
        }
        Path f = file(dir);
        String text = Files.readString(f);
        for (int cut : new int[] {1, 5, 30, 200}) {
            byte[] all = text.getBytes(StandardCharsets.UTF_8);
            Files.write(f, java.util.Arrays.copyOf(all, all.length - cut));
            WriteLog l = WriteLog.open(f.getParent().getParent().getParent(), "100");
            assertEquals(2, l.all().size(), "cut " + cut);
            assertEquals(4, l.all().get(0).there());
            assertTrue(l.all().get(1).there() >= 3 - cut / 100, "cut " + cut);
            // and it can be written on
            Batch b = l.begin("an", "Thêm", "p", "100", "", List.of(new Want("a1", "GET", "h", "/", Map.of("name", "x"), Map.of("name", "y"))));
            assertEquals(3, WriteLog.open(f.getParent().getParent().getParent(), "100").all().size());
            assertNotNull(b);
            Files.writeString(f, text);
        }
        Files.writeString(f, "rác\n{\"id\":\"x\"}\n[1,2]\n{\"lines\":[{}],\"id\":\"y\"}\n", StandardOpenOption.APPEND);
        assertEquals(2, WriteLog.open(f.getParent().getParent().getParent(), "100").all().stream().filter(b -> !b.id().equals("y")).count());
    }

    private static Path file(Path dir) throws Exception {
        try (Stream<Path> w = Files.walk(dir)) {
            return w.filter(p -> p.getFileName().toString().equals("ghi.jsonl")).findFirst().orElseThrow();
        }
    }

    @Test
    void onlyTheLastTwoHundredAreKept(@TempDir Path dir) throws Exception {
        WriteLog l = WriteLog.open(dir, "100");
        List<Want> one = List.of(new Want("a1", "GET", "h", "/", Map.of("name", "x"), Map.of("name", "y")));
        for (int i = 0; i < 300; i++) {
            Batch b = l.begin("an", "Lần " + i, "p", "100", "", one);
            l.set(b.id(), 0, new WriteLog.Line(one.get(0), State.DONE, "", Map.of("name", "y"), "an", i));
        }
        assertEquals(WriteLog.KEEP, l.all().size());
        WriteLog again = WriteLog.open(dir, "100");
        assertEquals(WriteLog.KEEP, again.all().size());
        assertEquals("Lần 299", again.all().get(199).what());
        assertEquals(l.all(), again.all());
        try (Stream<String> s = Files.lines(file(dir))) {
            assertEquals(2 * WriteLog.KEEP, s.count(), "the file does not grow for ever");
        }
    }

    @Test
    void aLineIsWrittenBetweenTwoPagesOfARoundThatIsRead(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 40)) {
            s.page = 5;
            java.util.concurrent.CountDownLatch third = new java.util.concurrent.CountDownLatch(1), go = new java.util.concurrent.CountDownLatch(1);
            s.meanwhile = c -> {
                if (c.endsWith("?page=3")) {
                    third.countDown();
                    try {
                        go.await(10, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            };
            FakeTracking.edt(() -> s.ui.tracking.refresh(false));
            assertTrue(third.await(10, java.util.concurrent.TimeUnit.SECONDS));
            FakeTracking.edt(() -> {
                assertEquals(3, s.ui.tracking.reading().page());
                assertEquals(8, s.ui.tracking.reading().of());
            });
            ServerWrites.Outcome o = s.end(e -> {
                boolean on = s.ui.tracking.writes.start("Sửa tên", s.ui.tracking.place(), List.of(Want.of(s.ui.tracking.items().get(0), Map.of("name", "giữa chừng"))), "", e);
                go.countDown();
                return on;
            });
            assertNull(FakeTracking.why(o));
            s.settle();
            int patch = 0, last = 0;
            for (int i = 0; i < s.calls.size(); i++) {
                patch = s.calls.get(i).startsWith("PATCH") ? i : patch;
                last = s.calls.get(i).endsWith("?page=8") ? i : last;
            }
            assertTrue(patch < last, "it did not wait for the whole round: " + s.calls);
            FakeTracking.edt(() -> {
                assertEquals(40, s.ui.tracking.items().size());
                assertEquals("giữa chừng", s.ui.tracking.items().stream().filter(i -> i.id().equals("a1")).findFirst().orElseThrow().name(), "the page read before does not bring the old name back");
            });
        }
    }

    @Test
    void stopReadingKeepsWhatWasShown(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 40)) {
            s.page = 5;
            s.meanwhile = c -> {
                if (c.endsWith("?page=4")) {
                    s.ui.tracking.stopReading();
                }
            };
            s.fetch();
            assertTrue(s.calls.stream().noneMatch(c -> c.endsWith("?page=6")), s.calls.toString());
            FakeTracking.edt(() -> {
                assertEquals(40, s.ui.tracking.items().size());
                assertNull(s.ui.tracking.reading());
                assertFalse(s.ui.tracking.error(), "that is no failure: " + s.ui.tracking.status());
            });
        }
    }

    @Test
    void noFileNamesTheServerOrHoldsTheToken(@TempDir Path dir) throws Exception {
        try (FakeTracking s = world(dir, 3)) {
            write(s, names(s, "n"));
        }
        String l = Files.readString(file(dir));
        assertFalse(l.contains("synthetic-token"));
        assertFalse(l.contains("tracking.example.test"));
        try (Stream<Path> w = Files.walk(dir)) {
            for (Path p : w.filter(Files::isRegularFile).toList()) {
                assertFalse(new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1).contains("synthetic-token"), p.toString());
            }
        }
    }
}
