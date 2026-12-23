package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.server.RoundStore;
import themythofcrawl.server.RoundStore.Change;
import themythofcrawl.server.RoundStore.ChangeKind;
import themythofcrawl.server.ServerItem;

/** V_16.13 (V6): what teammates changed stays until the user has seen it, with who and when. */
class V1613ServerChangesTest {
    private static FakeTracking server() {
        FakeTracking s = new FakeTracking();
        for (int i = 1; i <= 4; i++) {
            s.put("100", V117ServerTest.line("a" + i, "100", "GET", "https://shop.example.test/api/v1/a" + i, 200, "an", "", 1));
        }
        return s;
    }

    private static void by(Map<String, Object> line, String who, String field, Object value) {
        line.put(field, value);
        line.put("updated_by", who);
        line.put("updated_at", "2026-12-01T03:04:05Z");
    }

    private static List<String> said(FakeTracking s) {
        return s.ui.tracking.changes().stream().filter(c -> !c.seen()).map(c -> c.kind() + " " + c.item().id() + " " + c.before() + ">"
                + c.after() + " " + c.by()).sorted().toList();
    }

    @Test
    void fetchingAgainLosesNothing(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            assertTrue(s.ui.tracking.changes().isEmpty(), "the first look is not a change");
            by(s.line("a1"), "binh", "name", "Home -> A");
            by(s.line("a2"), "chi", "note", "xem lại");
            s.fetch();
            s.fetch();
            by(s.line("a3"), "chi", "owner", "chi");
            by(s.line("a1"), "chi", "name", "Home -> B");
            s.line("a4").put("es_requests_len", 3);
            s.fetch();
            s.line("a4").put("es_requests_len", 5);
            s.put("100", V117ServerTest.line("a9", "100", "POST", "https://shop.example.test/api/v1/a9", 200, "binh", "", 1));
            by(s.line("a2"), "binh", "vulnerable", true);
            s.fetch();
            s.fetch();
            assertEquals(List.of("MORE a4 1>5 an", "NAME a1 >Home -> A binh", "NAME a1 Home -> A>Home -> B chi", "NEW a9 >binh binh",
                    "NOTE a2 >xem lại chi", "OWNER a3 >chi chi", "VULN a2 > binh").stream().filter(x -> !x.startsWith("MORE")).toList(), said(s));
            assertEquals(6, s.ui.tracking.unseen());

            FakeTracking.edt(s.ui.tracking::markSeen);
            s.settle();
            assertEquals(0, s.ui.tracking.unseen());
            s.fetch();
            assertEquals(0, s.ui.tracking.unseen());
            by(s.line("a3"), "binh", "status", "Doing");
            s.fetch();
            assertEquals(List.of("STATUS a3 Todo>Doing binh"), said(s));
        }
    }

    /** Sent again five times is one line; mine is not news to me. */
    @Test
    void oneLinePerApiForMoreAndMineIsSeen() {
        ServerItem before = ServerItem.from(V117ServerTest.line("a1", "100", "GET", "https://shop.example.test/a", 200, "binh", "", 1));
        List<Change> log = List.of();
        ServerItem was = before;
        for (int n = 2; n <= 6; n++) {
            ServerItem now = ServerItem.from(V117ServerTest.line("a1", "100", "GET", "https://shop.example.test/a", 200, "binh", "", n));
            log = RoundStore.add(log, RoundStore.diff(List.of(was), List.of(now), true, n), "an");
            was = now;
        }
        assertEquals(1, log.size());
        assertEquals("1>6", log.get(0).before() + ">" + log.get(0).after());
        List<Change> mine = RoundStore.add(List.of(), RoundStore.diff(List.of(before), List.of(was), true, 1), "BINH");
        assertTrue(mine.get(0).seen());
    }

    @Test
    void theOldSeenGoFirstTheUnseenStay() {
        List<Change> log = List.of();
        for (int i = 0; i < 700; i++) {
            ServerItem it = ServerItem.from(V117ServerTest.line("s" + i, "100", "GET", "https://shop.example.test/" + i, 200, "binh", "", 1));
            log = RoundStore.add(log, List.of(new Change(ChangeKind.NEW, it, "", "", i, i % 10 != 0)), "");
        }
        assertEquals(70, log.stream().filter(c -> !c.seen()).count());
        assertEquals(500, log.stream().filter(Change::seen).count());
        assertEquals("s699", log.get(0).item().id());
    }

    @Test
    void stillThereAfterRestart(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server().open(dir, "100")) {
            s.fetch();
            by(s.line("a1"), "binh", "note", "dòng \"một\"\nhai");
            s.fetch();
            Path ws = Path.of(s.engine.workspaceLocation());
            List<Change> kept = RoundStore.readChanges(ws, "100");
            assertEquals(s.ui.tracking.changes().stream().map(Change::item).map(ServerItem::note).toList(),
                    kept.stream().map(Change::item).map(ServerItem::note).toList());
            assertEquals(2, RoundStore.list(ws, "100").size(), "the log is not taken for a snapshot");
            FakeTracking.edt(() -> s.ui.tracking.setConfig(FakeTracking.cfg("200")));
            s.settle();
            assertEquals(0, s.ui.tracking.unseen());
            FakeTracking.edt(() -> s.ui.tracking.setConfig(FakeTracking.cfg("100")));
            s.settle();
            assertEquals(1, s.ui.tracking.unseen(), "read back from the disk");
            assertEquals(4, s.ui.tracking.items().size());
            s.fetch();
            assertEquals(1, s.ui.tracking.unseen(), "a kept note is not a new one");
        }
    }

    /** Files of V_16.12 do not hold notes: the first fetch after the update must not call every note a change. */
    @Test
    void anOldSnapshotDoesNotMakeEveryNoteAChange(@TempDir Path dir) throws Exception {
        try (FakeTracking s = server()) {
            for (Map<String, Object> m : s.rounds.get("100")) {
                m.put("note", "có từ trước");
                m.put("owner", "binh");
            }
            s.open(dir, "200");
            Path ws = Path.of(s.engine.workspaceLocation());
            List<ServerItem> items = s.rounds.get("100").stream().map(ServerItem::from).toList();
            String old = RoundStore.toJson(items).replaceAll(",\"note\":\"[^\"]*\",\"owner\":\"[^\"]*\"", "");
            assertFalse(old.contains("note"), old);
            Path f = RoundStore.save(ws, "100", old);
            assertFalse(RoundStore.hasNotes(f));
            FakeTracking.edt(() -> s.ui.tracking.setConfig(FakeTracking.cfg("100")));
            s.settle();
            assertEquals(4, s.ui.tracking.items().size());
            by(s.line("a1"), "binh", "name", "Home");
            s.fetch();
            assertEquals(List.of("NAME a1 >Home binh"), said(s));
            by(s.line("a2"), "chi", "note", "mới");
            s.fetch();
            assertEquals(2, s.ui.tracking.unseen());
            assertTrue(RoundStore.hasNotes(RoundStore.list(ws, "100").get(0)));
        }
    }

    /** Fetched twice in a second (a click while the timer runs): the later one is the newest. */
    @Test
    void theNewestSnapshotIsTheLastWritten(@TempDir Path dir) throws Exception {
        List<Path> made = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            made.add(0, RoundStore.save(dir, "100", "[]"));
        }
        assertEquals(made, RoundStore.list(dir, "100"));
        for (int i = 0; i < 20; i++) {
            made.add(0, RoundStore.save(dir, "100", "[]"));
        }
        assertEquals(made.subList(0, RoundStore.KEEP), RoundStore.list(dir, "100"), "the oldest are the ones removed");
    }

    @Test
    void aBrokenLineIsSkipped(@TempDir Path dir) throws Exception {
        List<Change> log = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            log.add(new Change(ChangeKind.NOTE, ServerItem.from(V117ServerTest.line("s" + i, "100", "GET", "https://shop.example.test/", 200, "b",
                    "", 1)), "x", "y", 5, i == 1));
        }
        RoundStore.saveChanges(dir, "100", log);
        Path f = RoundStore.dir(dir, "100").resolve("thay-doi.jsonl");
        assertEquals(log.stream().map(Change::seen).collect(Collectors.toList()),
                RoundStore.readChanges(dir, "100").stream().map(Change::seen).collect(Collectors.toList()));
        Files.writeString(f, Files.readString(f) + "{\"kind\":\"NO\nabc\n{\"kind\":\"KHAC\",\"item\":{}}\n");
        assertEquals(3, RoundStore.readChanges(dir, "100").size());
        assertNull(RoundStore.readChanges(dir, "101"));
    }
}
