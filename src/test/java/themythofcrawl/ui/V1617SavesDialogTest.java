package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.Saved;
import themythofcrawl.project.SyncRecord;

/** V_16.17: "Bản lưu của dự án", "Hai người ghi khác nhau" and "Gợi ý gộp API" from the click to what the project says afterwards. */
class V1617SavesDialogTest {
    @TempDir
    Path dir;

    @BeforeEach
    void aScreenIsNeeded() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
    }

    static ProjectData.Row row(ListWorld w, String path) {
        return w.t.ui.project.data().rows().stream().filter(r -> r.path.equals(path) && r.method.equals("GET")).findFirst().orElseThrow();
    }

    /** What the team sheet writes when An and Bình set the same cell without seeing each other; Bình was last. */
    static void conflict(ListWorld w, String path, String an, String binh) {
        String row = row(w, path).id, id = ProjectStore.markId(row, "A");
        ProjectStore store = w.t.ui.project.store();
        Map<String, Object> a = Map.of("row", row, "status", an, "note", ""), b = Map.of("row", row, "status", binh, "note", "");
        store.putLocal(new SyncRecord(id, SyncRecord.MARK, "An", "A", b, System.currentTimeMillis(), "Bình", false, 0));
        store.putLocal(new SyncRecord("conflict:" + id + ":1", SyncRecord.CONFLICT, "An", "A", Map.of("target", id, "theirs", Json.write(a), "theirsBy", "An",
                "mine", Json.write(b), "mineBy", "Bình"), 1, "Bình", false, 0));
        w.t.ui.project.sync().again();
    }

    private static SavesDialog open(ListWorld w) throws Exception {
        SavesDialog[] d = new SavesDialog[1];
        w.act(() -> {
            d[0] = new SavesDialog(w.t.ui);
            d[0].show();
        });
        return d[0];
    }

    private static List<String> lines(SavesDialog d) throws Exception {
        return ListWorld.get(() -> d.what.rows().stream().map(r -> String.join(" | ", r.cells().stream().map(TickTable.Cell::text).toList())).toList());
    }

    @Test
    void whatWasLostIsTickedTakenBackAndGivenUpAgain() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ProjectService ps = w.t.ui.project;
            ProjectStore store = ps.store();
            String cart = row(w, "/api/v1/cart").id, users = row(w, "/api/v1/users").id;
            store.rowNote(cart, "Xem lại giá", "An");
            store.mark(users, "A", AccStatus.OOS, "", "An", "JCrawl");
            store.snapshot(true);
            store.rowNote(cart, "", "An");                   // somebody wiped it
            store.mark(users, "A", AccStatus.DENIED, "", "An", "JCrawl");
            store.rowNote(users, "mới viết", "An");          // written since: stays whatever happens

            SavesDialog d = open(w);
            List<String> l = lines(d);
            assertTrue(l.contains("Ghi chú | GET /api/v1/cart | Xem lại giá | Để trống"), l.toString());
            assertTrue(l.contains("Trạng thái | GET /api/v1/users, tài khoản A | Không test | Bị chặn"), l.toString());
            assertTrue(l.stream().noneMatch(x -> x.contains("mới viết")), l.toString());
            assertEquals(java.util.Set.of("note:" + cart), ListWorld.get(d.what::ticked), "only what writes over nothing is ticked by itself");
            assertEquals("Lấy lại 1 chỗ", ListWorld.get(d.back::getText));

            w.act(() -> d.what.tick(d.what.rows().stream().map(TickTable.Row::key).toList()));
            assertEquals("Lấy lại " + l.size() + " chỗ", ListWorld.get(d.back::getText));
            w.act(() -> d.back.doClick(0));
            assertFalse(d.frame.dialog.isShowing());
            assertEquals("Xem lại giá", store.record("note:" + cart).str("note"));
            assertEquals("OOS", store.record(ProjectStore.markId(users, "A")).str("status"));
            assertEquals("mới viết", store.record("note:" + users).str("note"));
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals("Để trống", Saved.says(store.record("note:" + cart)));
            assertEquals("DENIED", store.record(ProjectStore.markId(users, "A")).str("status"));
        }
    }

    @Test
    void theSettingsOfTheProjectReallyComeBack() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ProjectService ps = w.t.ui.project;
            w.act(() -> ps.saveConfig("trước"));
            ps.sync().cycle();
            Map<String, Object> m = ps.config().toMap(true);
            ps.store().putLocal(SyncRecord.of(SyncRecord.PROJECT, "An", "", m, "An"));
            ps.store().snapshot(true);
            w.act(() -> {
                ps.config().members.removeIf(x -> x.name().equals("Bình"));
                ps.config().name = "Tên nhầm";
                ps.saveConfig("nhầm");
            });
            ps.store().putLocal(SyncRecord.of(SyncRecord.PROJECT, "An", "", ps.config().toMap(true), "An"));
            SavesDialog d = open(w);
            String line = lines(d).stream().filter(x -> x.startsWith("Cài đặt dự án")).findFirst().orElseThrow();
            assertTrue(line.endsWith("Khác ở tên dự án, thành viên"), line);
            assertTrue(ListWorld.get(d.what::ticked).isEmpty(), "it would write over what is there");
            w.act(() -> d.what.tick(List.of(SyncRecord.PROJECT)));
            w.act(() -> d.back.doClick(0));
            assertEquals("Cửa hàng ABC", ps.config().name);
            assertTrue(ps.config().member("Bình") != null, "V_11.0 put the record back and left the settings as they were");
            assertEquals(20, w.list().size(), "the standard file is the same one");
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals("Tên nhầm", ps.config().name);

            // a member sees them but does not change them
            w.act(() -> ps.config().putMember(new ProjectConfig.Member("An", ProjectConfig.Role.MEMBER, List.of("A"), "")));
            SavesDialog b = open(w);
            assertTrue(ListWorld.get(() -> b.what.rows().stream().filter(r -> r.key().equals(SyncRecord.PROJECT)).noneMatch(TickTable.Row::can)));
            w.act(b.frame::close);
        }
    }

    @Test
    void aBrokenFileIsSaidAndTheNextOneStillWorks() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ProjectStore store = w.t.ui.project.store();
            Path at = store.folder("sao-luu", "google-sheet");
            try (var s = Files.list(at)) {
                for (Path p : s.toList()) {
                    Files.delete(p);
                }
            }
            SavesDialog none = open(w);
            assertTrue(ListWorld.texts(none.frame.dialog.getContentPane()).toString().contains("Chưa có bản lưu nào"));
            assertFalse(ListWorld.get(none.back::isEnabled));
            w.act(() -> V1617OverviewTest.button(none.frame.dialog.getContentPane(), "Lưu ngay").doClick(0));
            assertTrue(none.saves.getRowCount() > 0);
            w.act(none.frame::close);

            Path bad = at.resolve("tay-2099-01-01_00-1.json.gz");
            Files.writeString(bad, "không phải gzip");
            Files.setLastModifiedTime(bad, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 60_000));
            SavesDialog d = open(w);
            assertTrue(ListWorld.texts(d.frame.dialog.getContentPane()).toString().contains("Không đọc được bản lưu này"), "the newest is the broken one");
            w.act(() -> d.list.getSelectionModel().setSelectionInterval(1, 1));
            String t = ListWorld.texts(d.frame.dialog.getContentPane()).toString();
            assertFalse(t.contains("Không đọc được"), t);
            for (int i = 0; i < 20; i++) {                   // the user runs through them faster than they are read
                int r = i % d.saves.getRowCount();
                FakeTracking.edt(() -> d.list.getSelectionModel().setSelectionInterval(r, r));
            }
            w.act(() -> d.list.getSelectionModel().setSelectionInterval(0, 0));
            assertTrue(ListWorld.texts(d.frame.dialog.getContentPane()).toString().contains("Không đọc được bản lưu này"), "only the last one counts");
            w.act(d.frame::close);
        }
    }

    @Test
    void theChosenSideCountsAndTheQuestionIsGoneUntilItIsTakenBack() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            ProjectService ps = w.t.ui.project;
            conflict(w, "/api/v1/cart", "DONE", "DENIED");
            conflict(w, "/api/v1/users", "OOS", "DONE");
            ProjectData d = ps.data();
            List<Saved.Odd> l = Saved.odd(d, ps.store().records());
            assertEquals(2, l.size());
            OddDialog[] x = new OddDialog[1];
            w.act(() -> {
                x[0] = new OddDialog(w.t.ui, d, l);
                x[0].frame.show();
            });
            String t = ListWorld.texts(x[0].frame.dialog.getContentPane()).toString();
            assertTrue(t.contains("An: Đã gọi") && t.contains("Bình: Bị chặn") && t.contains("Trạng thái của GET /api/v1/cart, tài khoản A"), t);
            assertTrue(ListWorld.get(() -> x[0].second.values().stream().allMatch(javax.swing.AbstractButton::isSelected)), "Bình's is in use: nothing changes by pressing the button");
            String cart = ProjectStore.markId(row(w, "/api/v1/cart").id, "A"), users = ProjectStore.markId(row(w, "/api/v1/users").id, "A");
            w.act(() -> V1617OverviewTest.buttons(x[0].frame.dialog.getContentPane()).stream().filter(b -> b.getText().equals("An: Đã gọi")).findFirst().orElseThrow().doClick(0));
            w.act(() -> x[0].go.doClick(0));
            assertEquals("DONE", ps.store().record(cart).str("status"));
            assertEquals("Bình", ps.store().record(users).by(), "the other one was not written again");
            assertTrue(ps.data().conflicts().isEmpty());
            w.act(() -> w.t.ui.toastPane.triggerAction());
            assertEquals("DENIED", ps.store().record(cart).str("status"));
            assertEquals(2, ps.data().conflicts().size());

            // a member only looks
            w.act(() -> ps.config().putMember(new ProjectConfig.Member("An", ProjectConfig.Role.MEMBER, List.of("A"), "")));
            w.act(() -> x[0] = new OddDialog(w.t.ui, d, l));
            assertFalse(x[0].go.isEnabled());
            assertTrue(x[0].second.values().stream().noneMatch(javax.swing.AbstractButton::isEnabled));
        }
    }

    @Test
    void nothingIsMergedByItselfAndAMergeCanBeTakenBack() throws Exception {
        try (ListWorld w = new ListWorld().bare(dir)) {
            for (String who : List.of("lan", "minh", "tuan")) {
                ListWorld.cap(w.t.engine, ListWorld.USER, "GET", "/api/v1/khach/" + who + "/diem", 404);
            }
            w.t.engine.awaitCaptures();
            w.read();
            long before = w.t.engine.groups().stream().filter(g -> g.path().contains("/khach/")).count();
            Assumptions.assumeTrue(before == 3, "they are kept apart until somebody says so");
            MergeDialog[] x = new MergeDialog[1];
            var sug = themythofcrawl.excel.PatternSuggest.suggest(w.t.ui.project.data().listRows().stream().map(r -> new String[] {r.method, r.path}).toList(), 2, java.util.Set.of());
            var one = sug.stream().filter(s -> s.pattern().equals("/api/v1/khach/{id}/diem")).findFirst().orElseThrow();
            assertEquals(java.util.Set.of("lan", "minh", "tuan"), MergeDialog.values(one));
            w.act(() -> {
                x[0] = new MergeDialog(w.t.ui, sug);
                x[0].frame.show();
            });
            assertTrue(ListWorld.get(x[0].table::ticked).isEmpty());
            assertFalse(ListWorld.get(x[0].go::isEnabled));
            w.act(() -> x[0].table.tick(List.of(one.line())));
            w.act(() -> x[0].go.doClick(0));
            for (int i = 0; i < 200 && x[0].frame.dialog.isShowing(); i++) {
                Thread.sleep(20);
            }
            w.idle();
            assertEquals(1, w.t.engine.groups().stream().filter(g -> g.path().contains("/khach/")).count());
            w.act(() -> w.t.ui.toastPane.triggerAction());
            for (int i = 0; i < 200 && w.t.engine.groups().stream().filter(g -> g.path().contains("/khach/")).count() != 3; i++) {
                Thread.sleep(20);
            }
            assertEquals(3, w.t.engine.groups().stream().filter(g -> g.path().contains("/khach/")).count(), "every call was kept");
        }
    }
}
