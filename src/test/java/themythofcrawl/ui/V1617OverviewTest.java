package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Container;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.swing.AbstractButton;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.Lately;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.EdgeCard;

/** V_16.17: the page "Tổng quan": the same numbers as the list, a way to everything of the project, what was done lately. */
class V1617OverviewTest {
    @TempDir
    Path dir;

    private static OverviewPage page(ListWorld w) {
        return w.t.ui.overviewPage;
    }

    private static ListWorld read(ListWorld w) throws Exception {
        w.act(() -> page(w).read());
        return w;
    }

    private static String says(EdgeCard c) {
        try {
            return String.join(" | ", ListWorld.get(() -> ListWorld.texts(c)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static List<AbstractButton> buttons(Container c) {
        List<AbstractButton> l = new ArrayList<>();
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof AbstractButton b) {
                l.add(b);
            }
            if (k instanceof Container x) {
                l.addAll(buttons(x));
            }
        }
        return l;
    }

    static AbstractButton button(Container c, String text) {
        return buttons(c).stream().filter(b -> text.equals(b.getText())).findFirst().orElseThrow(() -> new AssertionError("no button \"" + text + "\" in " + ListWorld.texts(c)));
    }

    @Test
    void theNumbersAreThoseOfTheListAndEveryLineLeadsToWhatItCounts() throws Exception {
        try (ListWorld w = read(new ListWorld().open(dir))) {
            OverviewPage p = page(w);
            String file = says(p.file), acc = says(p.accounts);
            assertTrue(file.contains("danh_sach_api.xlsx, sheet Danh sách"), file);
            assertTrue(file.contains("20 dòng"), file);
            assertTrue(file.contains(p.facts().stats().met() + "/20 API"), file);
            assertTrue(ListWorld.get(() -> w.t.ui.project.metText()).startsWith(p.facts().stats().met() + " / " + p.facts().stats().listed()), "one number everywhere");
            assertTrue(acc.contains("Quản lý") && acc.contains("đang mở") && acc.contains("Nhân viên"), acc);
            assertEquals("Cửa hàng ABC, 2 tài khoản web, 2 người", ListWorld.get(p::words));
            assertFalse(ListWorld.get(() -> p.steps.isVisible()), "the needed steps are all done");

            w.act(() -> button(p.file, p.facts().wrong() + " dòng cần sửa").doClick(0));
            assertEquals(w.page().panel, ListWorld.get(() -> w.t.ui.tabs.getSelectedComponent()));
            assertEquals(ApiList.View.FILE, w.page().ask.view());
            assertEquals(p.facts().wrong(), (int) ListWorld.<Integer>get(() -> w.page().table.shown().all().size()), "the rows that are counted are the rows that are shown");
            w.act(() -> button(p.file, "Xem dòng chưa gặp").doClick(0));
            assertEquals(20 - p.facts().stats().met(), (int) ListWorld.<Integer>get(() -> w.page().table.shown().all().size()));
        }
    }

    @Test
    void aNewProjectIsToldWhatToDoFirstAndThatGoesAwayWhenDone() throws Exception {
        try (ListWorld w = read(new ListWorld().bare(dir))) {
            OverviewPage p = page(w);
            assertTrue(ListWorld.get(() -> p.steps.isVisible()));
            assertTrue(says(p.steps).contains("Nạp file chuẩn"), says(p.steps));
            assertTrue(says(p.file).contains("Chưa có. Vẫn làm việc bình thường"), says(p.file));
            assertTrue(says(p.file).contains(p.facts().stats().rows() + " API"), says(p.file));
            w.act(() -> button(p.steps, "Ẩn phần này").doClick(0));
            assertFalse(ListWorld.get(() -> p.steps.isVisible()));
            read(w);
            assertFalse(ListWorld.get(() -> p.steps.isVisible()), "it stays away");
        }
    }

    @Test
    void anEmptyPlaceSaysWhyAndTheMenuCanBeAskedForAtAnyTime() throws Exception {
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = new Engine(new themythofcrawl.V1613KeepOkTest.Site(), prefs, null);       // nothing on the disk
        FakeTracking.edt(() -> {
            MainPanel ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
            ui.overviewPage.read();
            assertTrue(ListWorld.texts(ui.overviewPage.panel).contains("Mở cài đặt lưu..."), "" + ListWorld.texts(ui.overviewPage.panel));
            assertTrue(ui.overviewPage.actions.lines().getComponentCount() > 0);
            assertTrue(ui.exportPage.sheets.lines().getComponentCount() > 0);
            assertFalse(ui.overviewPage.folder.isEnabled());
            for (ExportPage.Kind k : ui.exportPage.kinds) {
                ui.exportPage.pick(k.id());
                ui.exportPage.show();
                assertEquals(k.no().get().isEmpty(), button(ui.exportPage.card, k.button()).isEnabled(), k.name());
            }
            assertTrue(ui.spotlight.commands().size() > 100);
            ui.dispose();
        });
        e.close();
    }

    @Test
    void whatOthersDidIsCountedWhileThePageIsClosedAndLookingAtItEndsThat() throws Exception {
        try (ListWorld w = read(new ListWorld().open(dir))) {
            OverviewPage p = page(w);
            w.act(p::markSeen);
            assertEquals(0, p.unseen());
            Thread.sleep(5);
            V1617QaPageTest.other(w, e -> {
                var g = e.groups().stream().filter(x -> x.path().equals("/api/v1/products")).findFirst().orElseThrow();
                e.putQa(g, QaItem.create(QaItem.Kind.QA, "Có cần phân trang không?", List.of(), "B", "Bình"));
            });
            assertEquals(1, p.unseen(), "counted while the page is closed");
            assertTrue(p.facts().lately().stream().noneMatch(Lately.Line::fresh), "the page itself has not been read again");
            read(w);
            Lately.Line one = p.facts().lately().stream().filter(Lately.Line::fresh).findFirst().orElseThrow();
            assertEquals("Bình hỏi Câu 2", OverviewPage.says(one));
            assertTrue(says(p.lately).contains("mới") && says(p.lately).contains("Đánh dấu đã xem"), says(p.lately));
            w.act(() -> button(p.lately, "Đánh dấu đã xem").doClick(0));
            assertEquals(0, p.unseen());
            assertFalse(says(p.lately).contains("mới"), says(p.lately));
            assertTrue(says(p.lately).contains("Bình hỏi Câu 2"), "it is still there to read");
        }
    }

    @Test
    void anAccountIsNamedMergedAndTakenApartFromTheOverview() throws Exception {
        try (ListWorld w = read(new ListWorld().open(dir))) {
            OverviewPage p = page(w);
            w.act(() -> w.t.ui.project.nameAccount("B", "Thu ngân", List.of("cashier")));
            read(w);
            assertTrue(says(p.accounts).contains("Thu ngân"), says(p.accounts));
            w.act(() -> w.t.ui.project.mergeAccount("B", "A"));
            read(w);
            assertFalse(says(p.accounts).contains("Thu ngân"), says(p.accounts));
            assertEquals("Cửa hàng ABC, 1 tài khoản web, 2 người", ListWorld.get(p::words));
            w.act(() -> w.t.ui.project.splitAccount("B"));
            read(w);
            assertTrue(says(p.accounts).contains("Thu ngân"), "nothing was lost: " + says(p.accounts));
        }
    }

    @Test
    void aBackupIsMadeInTheBackgroundAndIsThenTheNewestOne() throws Exception {
        try (ListWorld w = read(new ListWorld().open(dir))) {
            OverviewPage p = page(w);
            int before = p.facts().saves().size();
            w.act(() -> button(p.machines, "Lưu ngay").doClick(0));
            read(w);
            assertTrue(p.facts().saves().size() >= Math.max(1, before), "" + p.facts().saves());
            assertTrue(says(p.machines).contains("Hôm nay"), says(p.machines));
            assertTrue(ListWorld.get(() -> button(p.machines, "Khôi phục...").isEnabled()));
        }
    }

    @Test
    void readingAgainWithNothingNewLeavesTheButtonsAlone() throws Exception {
        try (ListWorld w = read(new ListWorld().open(dir))) {
            AbstractButton was = ListWorld.get(() -> button(page(w).people, "Đổi tên"));
            read(w);
            assertTrue(was == ListWorld.<AbstractButton>get(() -> button(page(w).people, "Đổi tên")), "a button somebody has the focus on is not replaced");
        }
    }

    // ------------------------------------------------------------------ what was done lately
    private static Map<String, Object> log(String time, String kind, String by, String said) {
        return Map.of("t", time, "k", kind, "by", by, "d", said);
    }

    @Test
    void oneLineForTheSameThingDoneManyTimesAndNoDataInWords() {
        ProjectConfig c = new ProjectConfig();
        c.putMember(new ProjectConfig.Member("An", ProjectConfig.Role.PIC, List.of(), ""));
        List<Map<String, Object>> log = List.of(log("2026-12-01 09:00:00", SyncRecord.MARK, "An", "{\"s\":1}"), log("2026-12-01 09:00:10", SyncRecord.MARK, "An", "{\"s\":2}"),
                log("2026-12-01 09:01:00", SyncRecord.MARK, "Bình", "{\"s\":2}"), log("2026-12-01 09:02:00", SyncRecord.STT, "An", "Đánh STT cho 12 API"),
                log("hôm qua", SyncRecord.STT, "An", "Hỏng"), log("2026-12-01 09:03:00", SyncRecord.CELL, "An", "ô"), log("2026-12-01 09:04:00", SyncRecord.STT, "", "Sửa STT của 1 API"));
        List<Lately.Line> l = Lately.of(Map.of(), log, null, c, "An", 0);
        assertEquals(List.of("sửa STT của 1 API", "An đánh STT cho 12 API", "Bình đặt trạng thái API", "An đặt trạng thái API"), l.stream().map(OverviewPage::says).toList());
        assertEquals(List.of(false, false, true, false), l.stream().map(Lately.Line::fresh).toList(), "only what somebody else did is new");
        assertTrue(Lately.of(Map.of(), log, null, c, "An", Long.MAX_VALUE).stream().noneMatch(Lately.Line::fresh));
    }

    @Test
    void theDayIsSaidTheWayPeopleSayIt() {
        java.time.ZoneId z = java.time.ZoneId.systemDefault();
        java.time.LocalDate today = java.time.LocalDate.of(2027, 1, 1);
        java.util.function.BiFunction<java.time.LocalDate, String, String> say = (d, t) -> OverviewPage.when(d.atTime(java.time.LocalTime.parse(t)).atZone(z).toInstant().toEpochMilli(), today);
        assertEquals("Hôm nay 08:05", say.apply(today, "08:05"));
        assertEquals("Hôm qua 23:59", say.apply(today.minusDays(1), "23:59"), "over the turn of the year");
        assertTrue(say.apply(java.time.LocalDate.of(2026, 12, 30), "09:00").contains("2026"), "another year is said");
        assertFalse(say.apply(java.time.LocalDate.of(2027, 3, 2), "09:00").contains("2027"), "this one is not");
    }
}
