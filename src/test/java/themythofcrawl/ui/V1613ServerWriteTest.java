package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.server.WriteLog;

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
                String err = s.write(at, "a1", "name", "Home");
                assertTrue(err.startsWith("Chưa ghi gì") && err.contains("HTTP " + code), err);
            }
            s.single = 200;
            s.down = true;
            assertTrue(s.write(at, "a1", "name", "Home").contains("không kết nối được"));
            s.down = false;
            s.line("a1").put("name", "người khác vừa đặt");
            assertTrue(s.write(at, "a1", "name", "Home").contains("vừa sửa"));
            assertEquals(0, s.writes());
            assertEquals("người khác vừa đặt", s.line("a1").get("name"));
            assertNull(s.ui.tracking.writes.log().last(at), "nothing to take back");
        }
    }

    @Test
    void aServerWithoutSingleLinesIsAskedForTheRound(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            for (int code : new int[] {404, 405, 501}) {
                s.single = code;
                assertNull(s.write(s.ui.tracking.place(), "a" + (code == 404 ? 1 : code == 405 ? 2 : 3), "name", "Home " + code));
            }
            assertEquals(3, s.writes());
            assertEquals("Home 405", s.line("a2").get("name"));
            s.rounds.get("100").removeIf(m -> "a4".equals(m.get("id")));
            assertTrue(s.write(s.ui.tracking.place(), "a4", "name", "x").contains("không còn trên server"));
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
            List<WriteLog.Want> six = s.ui.tracking.items().stream().map(i -> WriteLog.Want.of(i, Map.of("name", "n" + i.id()))).toList();
            ServerWrites.Outcome end = s.start(s.ui.tracking.place(), six, "");
            assertTrue(end.why().startsWith(TrackingService.MOVED), end.why());
            assertEquals(6, end.batch().lines().size());
            assertEquals(2, end.batch().there());
            assertEquals(4, end.batch().rest().size(), "they can still be written, on their own round");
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
            assertNull(s.write(at, "a1", "name", "một"));
            assertNull(s.write(at, "a1", "name", "hai"));
            assertNull(s.write(at, "a2", "note", "ghi chú"));
            FakeTracking.edt(() -> s.ui.tracking.setConfig(FakeTracking.cfg("200")));
            s.settle();
            s.fetch();
            assertNull(s.ui.tracking.writes.log().last(s.ui.tracking.place()), "this round has nothing to take back");
            assertTrue(FakeTracking.why(s.start(at, List.of(new WriteLog.Want("a2", "GET", "h", "/", Map.of("note", "ghi chú"), Map.of("note", ""))), "")).startsWith(TrackingService.MOVED));
            assertEquals(3, s.writes());

            FakeTracking.edt(() -> s.ui.tracking.setConfig(FakeTracking.cfg("100")));
            s.settle();
            s.fetch();
            assertNull(undo(s));
            assertEquals("", s.line("a2").get("note"));
            assertNull(undo(s), "the one before can be undone too");
            assertEquals("một", s.line("a1").get("name"));
            assertNull(undo(s));
            assertEquals("", s.line("a1").get("name"));
            assertNull(s.ui.tracking.writes.log().last(at));
        }
    }

    private static String undo(FakeTracking s) throws Exception {
        return FakeTracking.why(s.undo(s.ui.tracking.writes.log().last(s.ui.tracking.place())));
    }

    @Test
    void onlyReadsAndTheThreeFields(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            String at = s.ui.tracking.place();
            for (String f : new String[] {"status", "url", "vulnerable", "round"}) {
                assertNotNull(s.write(at, "a1", f, "x"), f);
            }
            assertEquals(0, s.writes());
            for (String f : new String[] {"name", "note", "owner"}) {
                assertNull(s.write(at, "a1", f, "x"), f);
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
            assertNull(s.write(s.ui.tracking.place(), "a1", "name", "x"));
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
