package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;

/** V_16.17: a copy of an earlier day against now, and a place two people wrote differently: said in words, taken back without losing anything. */
class V1617SavedTest {
    private static SyncRecord rec(String id, String account, Map<String, Object> data, String by, long at, boolean gone) {
        return new SyncRecord(id, SyncRecord.typeOf(id), by, account, data, at, by, gone, 0L);
    }

    private static SyncRecord mark(String row, String letter, String status, String note) {
        return rec("mark:" + row + ":" + letter, letter, Map.of("row", row, "status", status, "note", note), "an", 1, false);
    }

    private static Map<String, SyncRecord> map(SyncRecord... of) {
        Map<String, SyncRecord> m = new LinkedHashMap<>();
        for (SyncRecord r : of) {
            m.put(r.id(), r);
        }
        return m;
    }

    private static List<String> ids(List<Saved.Diff> l) {
        return l.stream().map(d -> d.was().id()).toList();
    }

    @Test
    void onlyWhatAPersonWroteAndOnlyWhatIsNotTheSameNow() {
        SyncRecord same = mark("R1", "A", "DONE", ""), other = mark("R2", "A", "DONE", "đã xem"), gone = rec("note:R3", "", Map.of("row", "R3", "note", "xem lại"), "an", 1, false);
        SyncRecord cell = rec("cell:R1:A:an", "A", Map.of("http", 200), "an", 1, false), empty = rec("note:R5", "", Map.of("row", "R5", "note", ""), "an", 1, false);
        SyncRecord wiped = rec("who:R6", "", Map.of("row", "R6"), "an", 1, true);
        Map<String, SyncRecord> now = map(new SyncRecord(same.id(), same.type(), "an", "A", same.data(), 99, "an", false, 5), mark("R2", "A", "DENIED", ""));
        List<Saved.Diff> l = Saved.differences(map(same, other, gone, cell, empty, wiped), now);
        assertEquals(List.of("mark:R2:A", "note:R3"), ids(l), "the time alone is no difference, an empty one says nothing, calls are found again");
        assertFalse(l.get(0).lost(), "somebody set another status since");
        assertTrue(l.get(1).lost());
        // what was empty then and is set now: taking that back empties it
        assertEquals(List.of("who:R6"), ids(Saved.differences(map(wiped), map(rec("who:R6", "", Map.of("row", "R6", "who", "Bình"), "an", 9, false)))));
        // written then, taken away since
        List<Saved.Diff> d = Saved.differences(map(gone), map(rec("note:R3", "", Map.of("row", "R3", "note", ""), "an", 9, true)));
        assertTrue(d.size() == 1 && d.get(0).lost());
    }

    @Test
    void theSettingsAreTheSameAfterAFileAndTheDifferentOnesAreNamed() {
        ProjectConfig c = new ProjectConfig();
        c.name = "Cửa hàng";
        c.putMember(new ProjectConfig.Member("An", ProjectConfig.Role.PIC, List.of("A"), ""));
        c.touch("An");
        SyncRecord was = rec(SyncRecord.PROJECT, "", Json.parseObject(Json.write(c.toMap(true))), "An", 1, false);
        assertTrue(Saved.differences(map(was), map(rec(SyncRecord.PROJECT, "", c.toMap(true), "An", 1, false))).isEmpty(), "a copy that went through a file is no change");
        c.touch("Bình");
        assertTrue(Saved.differences(map(was), map(rec(SyncRecord.PROJECT, "", c.toMap(true), "Bình", 1, false))).isEmpty(), "who saved it last is no setting");
        c.putMember(new ProjectConfig.Member("Bình", ProjectConfig.Role.MEMBER, List.of("B"), ""));
        c.shareDetails = !c.shareDetails;
        SyncRecord is = rec(SyncRecord.PROJECT, "", c.toMap(true), "Bình", 1, false);
        assertEquals(1, Saved.differences(map(was), map(is)).size());
        assertEquals(List.of("thành viên", "chia sẻ chi tiết"), Saved.settings(was, is));
        assertTrue(Saved.says(was).startsWith("An lưu lúc "), Saved.says(was));
        assertEquals("Cài đặt dự án", Saved.kind(SyncRecord.PROJECT));
    }

    @Test
    void everythingIsSaidInTheWordsOfTheScreen() {
        assertEquals("Đã gọi", Saved.says(mark("R1", "A", "DONE", "")));
        assertEquals("Bị chặn, ghi chú: chờ khách", Saved.says(mark("R1", "A", "DENIED", " chờ khách ")));
        assertEquals("Không test", Saved.says(mark("R1", "A", "OOS (A)", "")), "as it is written in the sheet");
        assertEquals("chỉ có ghi chú", Saved.says(mark("R1", "A", "", "chỉ có ghi chú")));
        assertEquals("Để trống", Saved.says(mark("R1", "A", "", "")));
        assertEquals("Để trống", Saved.says(mark("R1", "A", "???", "")), "an unknown status is not shown as something else");
        assertEquals("hai dòng", Saved.says("note", Map.of("note", "hai\n  dòng")));
        assertEquals("system, tên khác: sys", Saved.says("acct", Map.of("letter", "A", "name", "system", "aliases", List.of("sys"))));
        assertEquals("Dòng 12 của file chuẩn, tài khoản B", Saved.about("mark:R12:B", "B", null));
        assertEquals("GET /api/x:y, tài khoản B", Saved.about("mark:GET /api/x:y:B", "B", null), "a colon in the path");
        assertEquals("GET /api/cart", Saved.about("note:GET /api/cart", "", null));
        assertEquals("Tài khoản C", Saved.about("acct:C", "C", null));
        for (String odd : List.of("", ":", "mark", "mark:", "mark::", "qans:", "la:1")) {
            Saved.about(odd, "", null);
            Saved.about(odd, "A", null);                     // whatever is in an old file must not stop the window
            Saved.kind(SyncRecord.typeOf(odd));
        }
    }

    // ------------------------------------------------------------------ two people
    private static SyncRecord conflict(String target, String account, Object theirs, String theirsBy, Object mine, String mineBy) {
        return rec("conflict:" + target + ":77", account, Map.of("target", target, "theirs", theirs instanceof String s ? s : Json.write(theirs), "theirsBy", theirsBy,
                "mine", mine instanceof String s ? s : Json.write(mine), "mineBy", mineBy), mineBy, 77, false);
    }

    @Test
    void bothSidesAreReadAndTheOneInUseIsKnown(@TempDir Path dir) {
        ProjectStore store = ProjectStore.open(dir);
        SyncRecord an = mark("GET /api/cart", "A", "DONE", ""), binh = mark("GET /api/cart", "A", "DENIED", "");
        store.putLocal(new SyncRecord(binh.id(), binh.type(), "an", "A", binh.data(), 5, "binh", false, 0));
        store.putLocal(conflict(an.id(), "A", an.data(), "an", binh.data(), "binh"));
        ProjectData d = ProjectData.build(store.config(), List.of(), store.records(), "an");
        List<Saved.Odd> l = Saved.odd(d, store.records());
        assertEquals(1, l.size());
        Saved.Odd o = l.get(0);
        assertEquals("GET /api/cart, tài khoản A", Saved.about(o.target(), o.account(), d));
        assertEquals("an: Đã gọi", o.first().by() + ": " + o.first().says());
        assertEquals("binh: Bị chặn", o.second().by() + ": " + o.second().says());
        assertFalse(o.first().inUse());
        assertTrue(o.second().inUse());

        // the one in use stays: only the question goes
        List<SyncRecord> keep = Saved.settle(o, o.second(), store.records(), "an");
        assertEquals(1, keep.size());
        assertTrue(keep.get(0).deleted());
        // the other one: written, and the question goes; the way back brings both back
        RowEdits.Step s = RowEdits.put(store, Saved.settle(o, o.first(), store.records(), "an"), "an", "chọn");
        assertEquals("Đã gọi", Saved.says(store.record(an.id())));
        assertEquals("an", store.record(an.id()).owner(), "still of the same person");
        assertTrue(ProjectData.build(store.config(), List.of(), store.records(), "an").conflicts().isEmpty());
        assertEquals(0, RowEdits.undo(store, s, "an"));
        assertEquals("Bị chặn", Saved.says(store.record(an.id())));
        assertEquals(1, ProjectData.build(store.config(), List.of(), store.records(), "an").conflicts().size());
    }

    @Test
    void aSideThatTookTheValueAwayEmptiesItAndABrokenOneStopsNothing(@TempDir Path dir) {
        ProjectStore store = ProjectStore.open(dir);
        SyncRecord a = mark("R1", "A", "DONE", "");
        store.putLocal(a);
        store.putLocal(conflict(a.id(), "A", Map.of("row", "R1"), "an", a.data(), "binh"));
        store.putLocal(conflict("note:R2", "", "{hỏng", "an", Map.of("row", "R2", "note", "được"), ""));
        ProjectData d = ProjectData.build(store.config(), List.of(), store.records(), "an");
        List<Saved.Odd> l = Saved.odd(d, store.records());
        assertEquals(2, l.size());
        Saved.Odd one = l.stream().filter(o -> o.target().equals(a.id())).findFirst().orElseThrow();
        assertEquals("Để trống", one.first().says());
        RowEdits.put(store, Saved.settle(one, one.first(), store.records(), "an"), "an", "chọn");
        assertTrue(store.record(a.id()).deleted(), "empty is written as taken away, not as a status without a name");
        Saved.Odd two = l.stream().filter(o -> o.target().equals("note:R2")).findFirst().orElseThrow();
        assertEquals("Để trống", two.first().says());
        assertTrue(two.first().inUse(), "nothing is there now");
        RowEdits.put(store, Saved.settle(two, two.second(), store.records(), "an"), "an", "chọn");
        assertEquals("được", Saved.says(store.record("note:R2")));
    }

    /** Whatever happened since: taking back everything makes it as it was then, and the way back makes it as it is now. */
    @Test
    void thereAndBackAlwaysMeets(@TempDir Path dir) throws Exception {
        Random rnd = new Random(1617);
        String[] st = {"DONE", "DENIED", "ERROR", "OOS", ""};
        for (int round = 0; round < 40; round++) {
            ProjectStore store = ProjectStore.open(dir.resolve("p" + round));
            for (int i = 0; i < 30; i++) {
                store.putLocal(any(rnd, st));
            }
            Path file = store.snapshot(true);
            assertTrue(file != null);
            ProjectStore.Snapshot saved = store.snapshots().stream().filter(x -> x.kind().equals("Lưu tay")).findFirst().orElseThrow();
            Map<String, SyncRecord> then = ProjectStore.readSnapshot(saved.file());
            assertTrue(Saved.differences(then, store.records()).isEmpty(), "nothing changed yet, round " + round);
            for (int i = 0; i < 25; i++) {
                store.putLocal(any(rnd, st));
            }
            Map<String, String> before = words(store.records());
            List<Saved.Diff> l = Saved.differences(then, store.records());
            List<SyncRecord> back = new ArrayList<>();
            l.forEach(x -> back.add(new SyncRecord(x.was().id(), x.was().type(), x.was().owner(), x.was().account(), x.was().data(), 9, "an", x.was().deleted(), 0)));
            RowEdits.Step s = RowEdits.put(store, back, "an", "lấy lại");
            assertTrue(Saved.differences(then, store.records()).isEmpty(), "round " + round);
            Map<String, String> after = words(store.records());
            then.values().forEach(r -> assertEquals(Saved.says(r), after.getOrDefault(r.id(), "Để trống"), r.id()));
            RowEdits.undo(store, s, "an");
            assertEquals(before, words(store.records()), "round " + round);
        }
    }

    private static SyncRecord any(Random rnd, String[] st) {
        String row = "R" + (1 + rnd.nextInt(12));
        boolean gone = rnd.nextInt(5) == 0;
        return switch (rnd.nextInt(4)) {
            case 0 -> new SyncRecord("mark:" + row + ":A", "mark", "an", "A", Map.of("row", row, "status", st[rnd.nextInt(st.length)], "note", rnd.nextBoolean() ? "" : "n" + rnd.nextInt(3)), 1, "an", gone, 0);
            case 1 -> new SyncRecord("note:" + row, "note", "an", "", Map.of("row", row, "note", "g" + rnd.nextInt(3)), 1, "an", gone, 0);
            case 2 -> new SyncRecord("who:" + row, "who", "an", "", Map.of("row", row, "who", rnd.nextBoolean() ? "An" : "Bình"), 1, "an", gone, 0);
            default -> new SyncRecord("qans:q" + rnd.nextInt(5), "qans", "an", "", Map.of("answer", "t" + rnd.nextInt(4)), 1, "an", gone, 0);
        };
    }

    private static Map<String, String> words(Map<String, SyncRecord> m) {
        Map<String, String> out = new HashMap<>();
        m.forEach((k, r) -> {
            if (!Saved.says(r).equals("Để trống")) {
                out.put(k, Saved.says(r));
            }
        });
        return out;
    }
}
