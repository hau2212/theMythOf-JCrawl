package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.swing.JComponent;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.ActivityLog.Kind;
import themythofcrawl.core.LogSort;
import themythofcrawl.core.SelfCheck;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;

/** V_16.21 (S13): Nhật ký, Tự kiểm tra, Báo lỗi in the page Cài đặt. */
class V1621LogPageTest {
    @TempDir
    Path dir;

    @BeforeEach
    @AfterEach
    void empty() {
        ActivityLog.clear();
    }

    private V1621SettingsPageTest.World open(String... paths) throws Exception {
        V1621SettingsPageTest.World w = new V1621SettingsPageTest.World(dir, paths);
        ActivityLog.clear();
        w.act(() -> {
            w.p.go(Setting.Part.LOG);
            size(w.p.panel, 1280, 760);
        });
        return w;
    }

    private static void size(JComponent c, int width, int height) {
        c.setSize(width, height);
        lay(c);
        lay(c);
    }

    private static void lay(java.awt.Container c) {
        c.doLayout();
        for (java.awt.Component x : c.getComponents()) {
            if (x instanceof java.awt.Container k) {
                lay(k);
            }
        }
    }

    private static List<String> words(LogPage p) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < p.table.table.getRowCount(); i++) {
            if (!p.table.head(i)) {
                out.add(String.valueOf(p.table.table.getValueAt(i, 3)).strip());
            }
        }
        return out;
    }

    private static List<String> heads(LogPage l) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.table.table.getRowCount(); i++) {
            if (l.table.head(i)) {
                out.add(String.valueOf(l.table.table.getValueAt(i, 0)).strip());
            }
        }
        return out;
    }

    private static List<String> lines(ClusterMenu m) {
        return V1615MenuTest.words(m.menu());
    }

    // ------------------------------------------------------------------ easy
    @Test
    void theNewestIsFirstAndClicksAreApart() throws Exception {
        try (var w = open("/api/a")) {
            int gid = w.e.groups().get(0).gid();
            ActivityLog.add(Kind.ENGINE, "[API " + gid + "] Bắt từ Proxy: GET /api/a", "", 0, gid, null);
            ActivityLog.add(Kind.UI, "Bấm: Gửi", "");
            ActivityLog.add(Kind.SEND, "API " + gid + " GET /api/a, B1 thành 200", "", 345, gid, "B1");
            ActivityLog.add(Kind.ENGINE, "Không đọc được x", "");
            w.act(() -> {
                LogPage l = w.p.log;
                l.fill();
                assertEquals(List.of("Không đọc được x", "GET /api/a, B1 thành 200", "Bắt từ Proxy: GET /api/a"), words(l), "the number of the API has a column");
                assertEquals(String.valueOf(gid), String.valueOf(l.table.table.getValueAt(1, 2)).strip());
                assertEquals("345 ms", String.valueOf(l.table.table.getValueAt(1, 4)).strip());
                assertEquals("Lỗi", String.valueOf(l.table.table.getValueAt(0, 1)).strip());
                assertTrue(l.count.getText().startsWith("3 dòng, từ "), l.count.getText());
                l.sort(LogSort.CLICK);
                assertEquals(List.of("Bấm: Gửi"), words(l));
                assertTrue(l.count.getText().startsWith("Thao tác: 1 dòng, từ "));
                l.sorts.get(LogSort.ERROR).doClick(0);
                assertEquals(List.of("Không đọc được x"), words(l));
                l.sorts.get(LogSort.ERROR).doClick(0);
                assertNull(l.sort(), "a second click ends it");
                l.sort(LogSort.MOVE);
                assertTrue(words(l).isEmpty());
                assertEquals("Không có dòng nào khớp", l.empty.title());
                l.emptyMain.doClick(0);
                assertEquals(3, words(l).size());
            });
        }
    }

    @Test
    void theSearchLooksAtTheApiAndTheHour() throws Exception {
        try (var w = open("/api/gio-hang", "/api/don-hang")) {
            for (ApiGroup g : w.e.groups()) {
                ActivityLog.add(Kind.ENGINE, "[" + Text.apiLabel(g.gid()) + "] Dựng lại request của 3 vai trò đang bật.", "", 0, g.gid(), null);
            }
            ActivityLog.add(Kind.ENGINE, "Đã xóa nhánh 'Cũ'.", "");
            w.act(() -> {
                LogPage l = w.p.log;
                for (String[] x : new String[][] {{"gio-hang", "1"}, {"DUNG LAI", "2"}, {"dựng lại", "2"}, {"nhanh", "1"}, {"api " + w.e.groups().get(1).gid(), "1"}, {"khong co gi", "0"}, {":", "3"}, {"", "3"}}) {
                    l.search.setText(x[0]);
                    l.fill();
                    assertEquals(Integer.parseInt(x[1]), words(l).size(), x[0]);
                }
                l.search.setText("khong co gi");
                l.sort(LogSort.SEND);
                assertEquals("Không có dòng nào khớp", l.empty.title());
                l.emptyMain.doClick(0);
                assertEquals("", l.search.getText());
                assertEquals(3, words(l).size());
                l.only(w.e.groups().get(0));
                assertEquals(1, words(l).size());
            });
        }
    }

    @Test
    void byApiPutsTheLinesTogether() throws Exception {
        try (var w = open("/api/a", "/api/b")) {
            int a = w.e.groups().get(0).gid(), b = w.e.groups().get(1).gid();
            ActivityLog.add(Kind.ENGINE, "Đã xác nhận vị trí của 2 API.", "");
            for (int i = 0; i < 3; i++) {
                ActivityLog.add(Kind.SEND, "API " + a + " GET /api/a, lần " + i, "", 0, a, "B1");
                ActivityLog.add(Kind.SEND, "API " + b + " GET /api/b, lần " + i, "", 0, b, "B1");
            }
            ActivityLog.add(Kind.SEND, "API 9999 GET /api/z", "", 0, 9999, "B1");
            w.act(() -> {
                LogPage l = w.p.log;
                l.groups(true);
                List<String> heads = heads(l);
                assertEquals(4, heads.size(), heads.toString());
                assertTrue(heads.get(0).startsWith("API 9999, không còn"), "the newest first: " + heads);
                assertTrue(heads.get(1).startsWith("API " + b + ": GET /api/b"));
                assertTrue(heads.get(2).startsWith("API " + a + ": GET /api/a"));
                assertTrue(heads.get(3).startsWith("Không thuộc API nào"));
                assertEquals("on", w.ui.uiPrefs.get("tmoc.log.api"), "kept for the next time");
                paint(w.p.panel);
                l.groups(false);
                assertEquals(8, l.table.table.getRowCount());
            });
        }
    }

    /** Numbers of another workspace mean other APIs: such a line never opens one of this workspace. */
    @Test
    void aLineOfAnotherWorkspaceOpensNothing() throws Exception {
        try (var w = open("/api/a")) {
            int gid = w.e.groups().get(0).gid();
            ActivityLog.add(Kind.SEND, "API " + gid + " GET /cu/x", "", 0, gid, "B1");
            ActivityLog.opened();
            ActivityLog.add(Kind.SEND, "API " + gid + " GET /api/a", "", 0, gid, "B1");
            w.act(() -> {
                LogPage l = w.p.log;
                l.groups(true);
                List<String> heads = heads(l);
                assertEquals(2, heads.size(), heads.toString());
                assertTrue(heads.get(0).startsWith("API " + gid + ": GET /api/a") && heads.get(1).startsWith("Của workspace mở trước đó"), heads.toString());
                l.groups(false);
                l.table.pick(l.table.ids().get(1));
                assertFalse(lines(l.menu()).contains("Mở API"), lines(l.menu()).toString());
                V1621SettingsPageTest.press(l.table.table, "ENTER");
                assertSame(w.p.panel, w.ui.selectedTab(), "stays here and says why");
                l.table.pick(l.table.ids().get(0));
                assertTrue(lines(l.menu()).stream().anyMatch(s -> s.startsWith("Mở API")), lines(l.menu()).toString());
                V1621SettingsPageTest.press(l.table.table, "ENTER");
                assertNotNull(w.ui.api.currentGroup());
                assertEquals(gid, w.ui.api.currentGroup().gid());
            });
        }
    }

    /** Only what the user pressed is a click: a timer, an answer of the server, a table that shows its menu by itself are not. */
    @Test
    void onlyWhatWasPressedIsAClick() throws Exception {
        try (var w = open("/api/a")) {
            w.act(() -> {
                ActivityLog.clear();
                Ui.runSafe("Server", () -> { });
                Ui.runSafe(null, () -> { });
                Ui.runSafe(new javax.swing.JPanel(), () -> { });
                Ui.runSafe(new javax.swing.JTextField("x"), () -> { });
                Ui.safe(e -> { }).actionPerformed(new java.awt.event.ActionEvent(new javax.swing.Timer(5, null), 1, ""));
                assertTrue(ActivityLog.recent(50).stream().noneMatch(e -> ActivityLog.click(e.kind())), ActivityLog.recent(50).toString());
                Ui.runSafe(new javax.swing.JButton("Gửi 5 request"), () -> { });
                Ui.runSafe(new javax.swing.JMenuItem("Chép"), () -> { });
                Ui.runSafe(w.p.log.table.table, () -> { });
                assertEquals(List.of("Bấm: Gửi 5 request", "Menu: Chép", "Bấm trong Nhật ký"),
                        ActivityLog.recent(50).stream().filter(e -> ActivityLog.click(e.kind())).map(ActivityLog.Event::text).toList());
            });
        }
    }

    @Test
    @themythofcrawl.NoHiddenErrors.Expected
    void anErrorSaysWhereItWas() throws Exception {
        try (var w = open("/api/a")) {
            w.act(() -> {
                Ui.runSafe("Server", () -> {
                    throw new IllegalStateException("x");
                });
                Ui.runSafe(new javax.swing.JButton("Gửi"), () -> {
                    throw new IllegalStateException("y");
                });
            });
            List<String> l = ActivityLog.errors(10).stream().map(ActivityLog.Event::text).filter(s -> s.startsWith("Lỗi khi")).toList();
            assertEquals(List.of("Lỗi khi cập nhật \"Server\": x", "Lỗi khi bấm \"Gửi\": y"), l);
        }
    }

    // ------------------------------------------------------------------ hiding, copying
    @Test
    void hidingTheOlderOnesDeletesNothing() throws Exception {
        try (var w = open("/api/a")) {
            for (int i = 0; i < 5; i++) {
                ActivityLog.add(Kind.ENGINE, "Đã xác nhận vị trí của " + i + " API.", "");
            }
            w.act(() -> {
                LogPage l = w.p.log;
                l.fill();
                l.from(ActivityLog.last());
                assertTrue(words(l).isEmpty());
                assertTrue(l.older.getText().contains("5 dòng cũ"), l.older.getText());
                ActivityLog.add(Kind.ENGINE, "Đã xác nhận vị trí của 9 API.", "");
                l.fill();
                assertEquals(1, words(l).size());
                w.ui.toastPane.triggerAction();
                assertEquals(6, words(l).size());
                l.from(ActivityLog.last());
                l.older.doClick(0);
                assertEquals(6, words(l).size());
                assertEquals(6, ActivityLog.recent(100).stream().filter(e -> e.text().startsWith("Đã xác nhận")).count());
            });
        }
    }

    @Test
    void theDetailShowsWhatIsMarked() throws Exception {
        try (var w = open("/api/a")) {
            ActivityLog.add(Kind.ENGINE, "dòng một", "");
            ActivityLog.add(Kind.ERROR, "lỗi hai", "tại A\ntại B");
            w.act(() -> {
                LogPage l = w.p.log;
                l.fill();
                l.table.pick(l.table.ids().get(0));
                assertEquals("lỗi hai\n\ntại A\ntại B", l.words.getText());
                l.table.pickAll(l.table.ids());
                assertEquals("lỗi hai\n\ntại A\ntại B\ndòng một", l.words.getText());
                assertEquals("2 dòng đang bôi", l.what.getText());
                String before = l.words.getText();
                ActivityLog.add(Kind.ENGINE, "dòng ba", "");
                l.fill();
                assertEquals(before, l.words.getText(), "a new line does not change what is marked");
                assertEquals(2, l.table.pickedIds().size());
            });
        }
    }

    // ------------------------------------------------------------------ hard: many lines, narrow windows
    @Test
    @Speed
    void sixteenThousandLinesAreQuick() throws Exception {
        try (var w = open("/api/a", "/api/b", "/api/c")) {
            Random rnd = new Random(5);
            List<Integer> gids = w.e.groups().stream().map(ApiGroup::gid).toList();
            String[] say = {"Bắt từ Proxy: GET /api/x", "Dựng lại request của 3 vai trò", "Đã xác nhận vị trí của 1 API.", "Không đọc được x"};
            for (int i = 0; i < 12_000; i++) {
                ActivityLog.add(rnd.nextInt(3) == 0 ? Kind.SEND : Kind.ENGINE, say[rnd.nextInt(say.length)] + " " + i, "", 0, rnd.nextInt(4) == 0 ? null : gids.get(rnd.nextInt(3)), null);
                if (i % 3 == 0) {
                    ActivityLog.add(Kind.UI, "Bấm: nút " + i, "");
                }
            }
            w.act(() -> {
                LogPage l = w.p.log;
                l.fill();
                assertEquals(LogPage.MOST, words(l).size());
                assertTrue(l.count.getText().startsWith("Đang hiện 2.000 dòng mới nhất trong 12.000"), l.count.getText());
                long best = Long.MAX_VALUE;
                for (int i = 0; i < 6; i++) {
                    ActivityLog.add(Kind.ENGINE, "Đã xác nhận vị trí của 1 API. " + i, "");
                    long t = System.nanoTime();
                    l.fill();
                    best = Math.min(best, (System.nanoTime() - t) / 1_000_000);
                }
                assertTrue(best < 120, "new lines with 16.000 there: " + best + " ms");
                best = Long.MAX_VALUE;
                for (int i = 0; i < 4; i++) {
                    l.search.setText("doc duoc x " + i);
                    long t = System.nanoTime();
                    l.fill();
                    best = Math.min(best, (System.nanoTime() - t) / 1_000_000);
                }
                assertTrue(best < 200, "searching: " + best + " ms");
                l.search.setText("");
                l.rest.doClick(0);
                assertEquals(12_000, words(l).size());
                l.groups(true);
                paint(w.p.panel);
            });
        }
    }

    /** What has no room in the bar is in the menu, with its number; what is there is whole and lies over nothing. */
    @Test
    void theBarFoldsInsteadOfCutting() throws Exception {
        try (var w = open("/api/a")) {
            String[] say = {"Bắt từ Proxy: GET /api/x", "Dựng lại request của 3 vai trò", "Đã xác nhận vị trí của 1 API.", "Không đọc được x", "Đổi cài đặt: x", "Đang dùng workspace x"};
            for (int i = 0; i < 1_800; i++) {
                ActivityLog.add(Kind.ENGINE, say[i % say.length], "");
                ActivityLog.add(Kind.UI, "Bấm: nút", "");
            }
            for (int width : new int[] {1600, 1280, 1100, 960, 820, 720, 640}) {
                w.act(() -> size(w.p.panel, width, 700));
                w.act(() -> {
                    LogPage l = w.p.log;
                    l.fill();
                    size(w.p.panel, width, 700);
                    List<java.awt.Component> on = new ArrayList<>();
                    for (java.awt.Component c : l.bar.getComponents()) {
                        if (c.isVisible() && c.getWidth() > 0) {
                            on.add(c);
                        }
                    }
                    int x = 0;
                    on.sort(java.util.Comparator.comparingInt(java.awt.Component::getX));
                    for (java.awt.Component c : on) {
                        assertTrue(c.getX() >= x, width + ": " + c.getClass().getSimpleName() + " lies over the one before it");
                        x = c.getX() + c.getWidth();
                        if (c instanceof javax.swing.AbstractButton) {
                            Dimension want = c.getPreferredSize();
                            assertTrue(c.getWidth() >= want.width, width + ": " + c + " cut, wants " + want.width);
                        }
                    }
                    assertTrue(x <= l.bar.getWidth(), width + ": over the edge");
                    List<String> menu = lines(l.pageMenu());
                    for (LogSort s : LogSort.values()) {
                        boolean there = on.contains(l.sorts.get(s));
                        assertEquals(!there, menu.stream().anyMatch(m -> m.equals("Chỉ xem " + s.label)), width + " " + s + " " + menu);
                    }
                });
            }
        }
    }

    // ------------------------------------------------------------------ self check
    @Test
    void theSelfCheckSaysWhatToDo() throws Exception {
        try (var w = open("/api/a")) {
            List<SelfCheck.Item> all = List.of(new SelfCheck.Item(SelfCheck.CAPTURE, SelfCheck.Level.ERROR, "Đang tắt bắt", "Bật Bắt ở thanh trên"),
                    new SelfCheck.Item(SelfCheck.ROLES, SelfCheck.Level.OK, "Có 3 vai trò", ""));
            w.act(() -> {
                w.ui.update(c -> c.captureEnabled = false);
                w.p.open(Setting.Part.CHECK);
                CheckPage c = w.p.check;
                c.show(all, "Vừa kiểm tra, ");
                assertEquals(2, c.rows().size());
                assertNull(c.rows().get(1).does, "nothing to do about what is fine");
                for (int width : new int[] {1400, 900, 600, 420}) {
                    size(w.p.panel, width, 700);
                    for (CheckPage.Row r : c.rows()) {
                        int inner = r.getWidth();
                        assertTrue(r.found.getHeight() >= r.found.heightAt(r.found.getWidth()), width + "");
                        assertTrue(r.found.getX() + r.found.getWidth() <= inner && (r.does == null || r.does.getX() + r.does.getWidth() <= inner), width + "");
                        assertTrue(r.does == null || !r.does.getBounds().intersects(r.found.getBounds()), width + " the button lies over the words");
                        assertTrue(r.does == null || r.fix.getHeight() == 0 || !r.does.getBounds().intersects(r.fix.getBounds()), width + "");
                    }
                }
                c.rows().get(0).does.doClick(0);
                assertTrue(w.e.config().captureEnabled);
            });
            long end = System.currentTimeMillis() + 10_000;
            boolean[] on = {true};
            while (on[0] && System.currentTimeMillis() < end) {
                Thread.sleep(20);
                w.act(() -> on[0] = w.p.check.running());
            }
            w.act(() -> {
                assertFalse(w.p.check.running());
                assertTrue(w.p.check.items().size() > 5);
                assertSame(SelfCheck.Level.OK, w.p.check.items().stream().filter(i -> i.area().equals(SelfCheck.CAPTURE)).findFirst().orElseThrow().level(), "looked at again after it was put right");
            });
        }
    }

    // ------------------------------------------------------------------ report
    @Test
    void theReportHasEverythingButSecrets() throws Exception {
        String token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.c2lnbmF0dXJl", sid = "phien-rat-bi-mat-123456";
        try (var w = open("/api/a")) {
            w.e.roles().setAll(List.of(new Role("B1", true, List.of(new HeaderRule("Authorization", "Bearer " + token, RuleMode.REPLACE)), null),
                    new Role("B2", false, List.of(new HeaderRule("SID", sid, RuleMode.COOKIE_SET)), null)));
            w.act(() -> {
                w.p.open(Setting.Part.REPORT);
                ReportPage r = w.p.report;
                r.keep();
                assertEquals("Viết vài chữ mô tả vấn đề đã", r.said.getText());
                r.form.text.setText("Bấm Gửi mà không thấy gì\nAuthorization: Bearer " + token);
                r.keep();
                assertEquals("", r.form.text.getText());
                assertTrue(r.said.getText().startsWith("Đã lưu lúc "), r.said.getText());
            });
            String s = LogReport.build(w.e, List.of(new SelfCheck.Item(SelfCheck.ROLES, SelfCheck.Level.OK, "Có 2 vai trò", "")), 500);
            for (String want : List.of("Bấm Gửi mà không thấy gì", "## Tự kiểm tra", "## Đang thế nào", "B1 (", "đăng nhập bằng token", "cookie SID", "Nơi: trang Báo lỗi", "## Dòng thời gian")) {
                assertTrue(s.contains(want), want + "\n" + s);
            }
            assertFalse(s.contains(token) || s.contains("eyJzdWIiOiJ0ZXN0In0") || s.contains(sid), s);
            Path f = dir.resolve("bao-cao.md");
            Files.writeString(f, s);
            assertTrue(Files.size(f) < 200_000);
        }
    }

    static void paint(JComponent c) {
        size(c, 1280, 760);
        BufferedImage im = new BufferedImage(1280, 760, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = im.createGraphics();
        c.printAll(g);
        g.dispose();
    }
}
