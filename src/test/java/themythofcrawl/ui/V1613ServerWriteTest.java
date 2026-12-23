package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** V_16.13: V2 not read, not written; V3 a write and an undo stay in their round; V4 nothing of the old round is left. */
class V1613ServerWriteTest {
    private static FakeTracking server() {
        FakeTracking s = new FakeTracking();
        for (int i = 1; i <= 6; i++) {
            s.put("100", V117ServerTest.line("a" + i, "100", "GET", "https://shop.example.test/api/v1/a" + i, 200, "an", "", 1));
            s.put("200", V117ServerTest.line("a" + i, "200", "GET", "https://shop.example.test/api/v1/a" + i, 200, "an", "", 1));
        }
        return s;
    }

    @Test
    void whatCannotBeReadIsNotWritten(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            String at = s.ui.tracking.place();
            for (int code : new int[] {500, 403, 302}) {
                s.single = code;
                String err = s.write(at, "a1", "name", "Home", null);
                assertTrue(err.startsWith("Chưa ghi gì") && err.contains("HTTP " + code), err);
            }
            s.single = 200;
            s.down = true;
            assertTrue(s.write(at, "a1", "name", "Home", null).contains("không kết nối được"));
            s.down = false;
            s.line("a1").put("name", "người khác vừa đặt");
            assertTrue(s.write(at, "a1", "name", "Home", null).contains("vừa bị đổi"));
            assertEquals(0, s.writes());
            assertEquals("người khác vừa đặt", s.line("a1").get("name"));
            assertTrue(s.ui.tracking.undos().isEmpty());
        }
    }

    @Test
    void aServerWithoutSingleLinesIsAskedForTheRound(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            for (int code : new int[] {404, 405, 501}) {
                s.single = code;
                assertNull(s.write(s.ui.tracking.place(), "a" + (code == 404 ? 1 : code == 405 ? 2 : 3), "name", "Home " + code, null));
            }
            assertEquals(3, s.writes());
            assertEquals("Home 405", s.line("a2").get("name"));
            s.rounds.get("100").removeIf(m -> "a4".equals(m.get("id")));
            assertTrue(s.write(s.ui.tracking.place(), "a4", "name", "x", null).contains("không còn trên server"));
            assertEquals(3, s.writes());
        }
    }

    @Test
    void aBatchStopsWhenTheRoundChanges(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            int[] n = {0};
            s.meanwhile = c -> {
                if (c.startsWith("GET 100/path/a") && ++n[0] == 3) {       // the third line is being checked
                    javax.swing.SwingUtilities.invokeLater(() -> s.ui.tracking.setConfig(FakeTracking.cfg("200")));
                    try {
                        FakeTracking.edt(() -> {
                        });
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
            };
            AtomicReference<ServerEditor.Batch> end = new AtomicReference<>();
            CountDownLatch l = new CountDownLatch(1);
            FakeTracking.edt(() -> ServerEditor.writeAll(s.ui, s.ui.tracking.place(), s.ui.tracking.items(),
                    List.of("n1", "n2", "n3", "n4", "n5", "n6"), (ui, b) -> {
                        end.set(b);
                        l.countDown();
                    }));
            assertTrue(l.await(20, TimeUnit.SECONDS));
            assertEquals(new ServerEditor.Batch(6, 2, 4, List.of()), end.get());
            assertEquals(2, s.writes());
            assertTrue(s.calls.stream().noneMatch(c -> c.startsWith("PATCH 200")), "nothing went to the other round");
            assertTrue(s.rounds.get("200").stream().allMatch(m -> "".equals(m.get("name"))));
        }
    }

    @Test
    void undoIsOnlyForItsRoundAndOneAtATime(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            String at = s.ui.tracking.place();
            assertNull(s.write(at, "a1", "name", "một", null));
            assertNull(s.write(at, "a1", "name", "hai", null));
            assertNull(s.write(at, "a2", "note", "ghi chú", null));
            FakeTracking.edt(() -> s.ui.tracking.setConfig(FakeTracking.cfg("200")));
            s.settle();
            s.fetch();
            TrackingService.Undo last = s.ui.tracking.undos().get(0);
            assertEquals("100", last.round());
            assertTrue(undo(s, last).startsWith(TrackingService.MOVED));
            assertEquals(3, s.writes());

            FakeTracking.edt(() -> s.ui.tracking.setConfig(FakeTracking.cfg("100")));
            s.settle();
            s.fetch();
            assertNull(undo(s, s.ui.tracking.undos().get(0)));
            assertEquals("", s.line("a2").get("note"));
            assertNull(undo(s, s.ui.tracking.undos().get(0)), "the one before can be undone too");
            assertEquals("một", s.line("a1").get("name"));
            assertNull(undo(s, s.ui.tracking.undos().get(0)));
            assertEquals("", s.line("a1").get("name"));
            assertTrue(s.ui.tracking.undos().isEmpty());
        }
    }

    private static String undo(FakeTracking s, TrackingService.Undo u) throws Exception {
        AtomicReference<String> err = new AtomicReference<>();
        CountDownLatch l = new CountDownLatch(1);
        FakeTracking.edt(() -> s.ui.tracking.write(u.place(), u.item(), u.before(), u, e -> {
            err.set(e);
            l.countDown();
        }));
        assertTrue(l.await(10, TimeUnit.SECONDS));
        return err.get();
    }

    @Test
    void onlyReadsAndTheThreeFields(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            String at = s.ui.tracking.place();
            for (String f : new String[] {"status", "url", "vulnerable", "round"}) {
                assertNotNull(s.write(at, "a1", f, "x", null), f);
            }
            assertEquals(0, s.writes());
            for (String f : new String[] {"name", "note", "owner"}) {
                assertNull(s.write(at, "a1", f, "x", null), f);
            }
            assertTrue(s.calls.stream().allMatch(c -> c.startsWith("GET ") || c.startsWith("PATCH ")));
        }
    }

    @Test
    void anotherRoundLeavesNothingBehind(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            assertEquals("Todo 6", s.ui.tracking.statusLine());
            assertTrue(s.ui.tracking.fetchedAt() > 0);
            FakeTracking.edt(() -> {
                s.ui.tracking.setConfig(FakeTracking.cfg("300"));
                assertEquals("", s.ui.tracking.statusLine());
                assertEquals(0, s.ui.tracking.fetchedAt());
                assertTrue(s.ui.tracking.items().isEmpty());
                assertTrue(s.ui.tracking.changes().isEmpty());
                assertTrue(s.ui.tracking.status().contains("300"), s.ui.tracking.status());
            });
        }
    }

    /** The answer for the old round comes after the new one was chosen: not shown, and not kept as the new round's file. */
    @Test
    void aLateAnswerIsDropped(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.meanwhile = c -> {
                if (c.startsWith("GET 100/status")) {
                    s.ui.tracking.setConfig(FakeTracking.cfg("200"));
                }
            };
            s.fetch();
            assertTrue(s.ui.tracking.items().isEmpty());
            assertEquals("", s.ui.tracking.statusLine());
            assertTrue(FakeTracking.files(dir).stream().noneMatch(f -> f.toString().contains("server-round")), "no file");
            s.fetch();
            assertEquals(6, s.ui.tracking.items().size());
        }
    }

    @Test
    void theTokenIsInNoFile(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            assertNull(s.write(s.ui.tracking.place(), "a1", "name", "x", null));
            s.line("a2").put("note", "y");
            s.fetch();
            s.engine.flush();
            for (Path f : FakeTracking.files(dir)) {
                assertFalse(new String(Files.readAllBytes(f), java.nio.charset.StandardCharsets.UTF_8).contains("synthetic-token"), f.toString());
            }
            assertEquals(Map.of("Todo", 6), s.ui.tracking.statusCounts());
        }
    }
}
