package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.BarButton;

/** V_16.21 Hộp việc > Đang chờ: only the work there is, the same numbers as everywhere, one button each. */
class V1621InboxTest {
    @TempDir
    Path dir;

    private interface Body {
        void run(MainPanel ui, Engine e) throws Exception;
    }

    /** An empty workspace. */
    private void empty(Body b) throws Exception {
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        MainPanel[] ui = {null};
        FakeTracking.edt(() -> ui[0] = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "inbox"));
        try {
            b.run(ui[0], e);
        } finally {
            FakeTracking.edt(() -> ui[0].dispose());
            e.close();
        }
    }

    /** Besides the two held requests: an API without a place, one that came twice, two bugs. */
    private static void work(Engine e) {
        List<ApiGroup> gs = e.groups();
        gs.get(0).setPending(true);
        gs.get(1).setPending(true);
        gs.get(1).setDupPending(true);
        for (int i = 0; i < 2; i++) {
            e.putBug(gs.get(i), BugMark.create(BugMark.Type.values()[0], BugMark.Severity.HIGH, BugMark.Status.values()[0], "ADMIN", "", "an"));
        }
    }

    private static List<String> names(MainPanel ui) {
        return ui.inbox.shown().stream().map(r -> r.title.getText()).toList();
    }

    private static InboxRow row(MainPanel ui, String title) {
        return ui.inbox.shown().stream().filter(r -> r.title.getText().equals(title)).findFirst().orElseThrow(() -> new AssertionError(title + " in " + names(ui)));
    }

    private static void lay(Container c, int w, int h) {
        for (int i = 0; i < 2; i++) {
            c.setSize(w, h);
            lay(c);
        }
    }

    private static void lay(Container c) {
        c.doLayout();
        for (Component x : c.getComponents()) {
            if (x instanceof Container k) {
                lay(k);
            }
        }
    }

    @Test
    void onlyTheWorkThereIsWithTheNumbersOfEverywhereElse() throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            work(e);
            ui.inbox.recount(true);
            int[] n = ui.inbox.counts();
            List<Inbox.Kind> kinds = ui.inbox.kinds();
            List<String> want = new ArrayList<>(), info = new ArrayList<>(), none = new ArrayList<>();
            int sum = 0;
            for (int i = 0; i < n.length; i++) {
                (n[i] == 0 ? none : kinds.get(i).counted() ? want : info).add(kinds.get(i).title());
                sum += kinds.get(i).counted() ? n[i] : 0;
            }
            want.addAll(info);
            assertEquals(List.of("Request chờ bạn duyệt", "API mới chờ xếp chỗ", "API bắt trùng", "Lỗi đang mở"), want);
            assertEquals(want, names(ui));
            assertEquals("Request chờ bạn duyệt", names(ui).get(0), "a browser waits: first of all");
            for (InboxRow r : ui.inbox.shown()) {
                int i = kinds.stream().map(Inbox.Kind::title).toList().indexOf(r.title.getText());
                assertEquals(HistoryPane.number(n[i]), r.count(), r.title.getText());
                assertFalse(r.words.getText().isBlank());
                assertFalse(r.go.getText().isBlank());
            }
            assertEquals(sum, ui.inbox.total());
            assertEquals("Đang chờ (" + sum + ")", ui.shell.titleOf(ui.inbox.panel));
            assertEquals("Không có gì chờ ở: " + String.join(", ", none) + ".", ui.inbox.rest.getText());
            assertFalse(ui.inbox.empty.isVisible());
            assertEquals(1, ui.inbox.shown().stream().filter(r -> r.go.look() == BarButton.Look.SOLID).count(), "one main button");
            assertSame(BarButton.Look.SOLID, ui.inbox.shown().get(0).go.look());
            assertSame(BarButton.Look.PLAIN, ui.inbox.resume.panel.go.look());
        });
    }

    @Test
    void saysHowLongTheBrowserStillWaitsAndGoesOnWhenItIsDecided() throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            work(e);
            ui.inbox.recount(true);
            assertEquals("2", row(ui, "Request chờ bạn duyệt").count());
            String said = row(ui, "Request chờ bạn duyệt").words.getText();
            assertTrue(said.startsWith("Trình duyệt đang đợi, còn " + (e.config().heldWaitMinutes - 1) + " phút.") || said.startsWith("Trình duyệt đang đợi, còn " + e.config().heldWaitMinutes + " phút."), said);
            List<String> before = names(ui);
            for (var p : e.proxyQueue().pending()) {
                e.proxyQueue().resolve(p.id(), ResolutionKind.DROP, null);
            }
            ui.inbox.recount(true);
            assertEquals(before.subList(1, before.size()), names(ui));
            assertSame(BarButton.Look.SOLID, ui.inbox.shown().get(0).go.look(), "the next one has the main button now");
            assertTrue(ui.inbox.rest.getText().contains("Request chờ bạn duyệt"));
        });
    }

    @Test
    void nothingWaits() throws Exception {
        empty((ui, e) -> FakeTracking.edt(() -> {
            ui.inbox.recount(true);
            assertEquals(List.of(), names(ui));
            assertEquals(0, ui.inbox.total());
            assertEquals("Đang chờ", ui.shell.titleOf(ui.inbox.panel));
            assertTrue(ui.inbox.empty.isVisible());
            assertFalse(ui.inbox.rest.isVisible());
            assertFalse(ui.inbox.resume.panel.isVisible());
            List<String> all = ListWorld.texts(ui.inbox.empty);
            assertTrue(all.contains("Không có việc nào đang chờ") && all.contains("Mở Thu thập"), "" + all);
        }));
        empty((ui, e) -> {
            themythofcrawl.core.Config c = e.config().copy();
            c.confirmNewApis = false;
            e.applyConfig(c);
            V1613KeepOkTest.capture(e, "GET", "/api/a", V1613KeepOkTest.resp(200, "{}"));
            FakeTracking.edt(() -> {
                ui.inbox.recount(true);
                assertTrue(ui.inbox.empty.isVisible());
                assertTrue(ui.inbox.resume.panel.isVisible());
                assertSame(BarButton.Look.SOLID, ui.inbox.resume.panel.go.look(), "to go on is what is left to do");
                assertTrue(ui.inbox.resume.panel.words.getText().contains("Lần cuối bắt GET /api/a"), ui.inbox.resume.panel.words.getText());
                assertFalse(ui.inbox.panel.getComponentCount() == 0);
            });
        });
    }

    @Test
    void theLineOfTheBugsNamesTheWorstFirst() throws Exception {
        empty((ui, e) -> {
            ApiGroup a = V1613KeepOkTest.capture(e, "GET", "/api/a", V1613KeepOkTest.resp(200, "{}"));
            for (BugMark.Severity s : List.of(BugMark.Severity.LOW, BugMark.Severity.CRITICAL, BugMark.Severity.LOW)) {
                e.putBug(a, BugMark.create(BugMark.Type.values()[0], s, BugMark.Status.values()[0], "USER", "", "an"));
            }
            FakeTracking.edt(() -> {
                ui.inbox.recount(true);
                assertEquals("3", row(ui, "Lỗi đang mở").count());
                assertEquals("1 nghiêm trọng, 2 thấp", row(ui, "Lỗi đang mở").words.getText());
                row(ui, "Lỗi đang mở").go.doClick(0);
                assertSame(ui.bugs.panel, ui.selectedTab());
            });
        });
    }

    @Test
    void aClickOnTheRowDoesWhatItsButtonDoes() throws Exception {
        int[] n = {0};
        FakeTracking.edt(() -> {
            InboxRow r = new InboxRow(t -> t.warning, null, "Việc", "Làm", () -> n[0]++);
            r.show("5", "Một câu");
            lay(r, 700, r.heightAt(700));
            for (Component c : new Component[] {r, r.words}) {
                c.dispatchEvent(new java.awt.event.MouseEvent(c, java.awt.event.MouseEvent.MOUSE_CLICKED, 0, 0, 5, 5, 1, false, java.awt.event.MouseEvent.BUTTON1));
                c.dispatchEvent(new java.awt.event.MouseEvent(c, java.awt.event.MouseEvent.MOUSE_CLICKED, 0, java.awt.event.InputEvent.BUTTON3_DOWN_MASK, 5, 5, 1, true, java.awt.event.MouseEvent.BUTTON3));
            }
            assertEquals(2, n[0], "the left button only");
            r.go.doClick(0);
            assertEquals(3, n[0]);
        });
    }

    /** Any width, any size of letters: nothing lies over anything, every word is there. */
    @Test
    void nothingIsCutAtAnyWidth() throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            work(e);
            for (float scale : new float[] {0.9f, 1f, 1.2f}) {
                themythofcrawl.ui.theme.Theme.setFontScaleMultiplier(scale);
                try {
                    javax.swing.SwingUtilities.updateComponentTreeUI(ui.inbox.panel);
                    ui.inbox.recount(true);
                    for (int w : new int[] {380, 520, 700, 1000, 1800}) {
                        lay(ui.inbox.panel, w, 640);
                        int y = -1;
                        for (InboxRow r : ui.inbox.shown()) {
                            String at = r.title.getText() + " at " + w + " x" + scale;
                            Rectangle b = r.getBounds();
                            assertTrue(b.y >= y, at);
                            y = b.y + b.height;
                            assertTrue(b.width <= w && b.width > w - 40, at + " " + b);
                            assertTrue(r.title.getWidth() >= r.title.getPreferredSize().width, at + ": its name is cut");
                            assertEquals(r.words.heightAt(r.words.getWidth()), r.words.getHeight(), at);
                            assertTrue(new Rectangle(b.width, b.height).contains(r.words.getBounds()) && new Rectangle(b.width, b.height).contains(r.go.getBounds()), at);
                            assertFalse(r.words.getBounds().intersects(r.go.getBounds()), at);
                            assertFalse(r.title.getBounds().intersects(r.go.getBounds()), at);
                            Font f = r.words.getFont();
                            assertTrue(f.getSize2D() >= 10.8f * scale, at + " " + f);
                        }
                        assertTrue(ui.inbox.rest.getY() >= y, "the last line stands below them");
                    }
                } finally {
                    themythofcrawl.ui.theme.Theme.setFontScaleMultiplier(1f);
                }
            }
        });
    }

    @Test
    void theOldNamesStillFindTheWork() throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            List<Commands.Command> all = Commands.all(ui);
            for (String[] x : new String[][] {{"Lần bắt trùng", "API bắt trùng"}, {"Còn bản 200", "API còn bản 200"}, {"Chờ duyệt", "Request chờ bạn duyệt"}, {"tong hop", "Hộp việc: đang chờ"}}) {
                assertTrue(all.stream().anyMatch(c -> c.title().equals(x[1]) && Commands.score(c, x[0]) >= 0), x[0]);
            }
        });
    }

    // ------------------------------------------------------------------ Lấy lại bản 200
    @Test
    void onlyTheChosenOnesGetTheirTwoHundredBack() throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        Engine e = V1613KeepOkTest.engine(site, null);
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        List<ApiGroup> gs = new ArrayList<>();
        for (String s : List.of("mot", "hai", "ba")) {
            ApiGroup g = V1613KeepOkTest.capture(e, "GET", "/api/" + s, V1613KeepOkTest.resp(200, "{}"));
            assertTrue(e.updateApiRequestFromComposer(g, g.origResult(), new themythofcrawl.model.Service("api.example.test", 443, true),
                    V1613KeepOkTest.req("GET", "/api/" + s), V1613KeepOkTest.resp(400, "{}")));
            gs.add(g);
        }
        MainPanel[] p = {null};
        FakeTracking.edt(() -> p[0] = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "inbox"));
        MainPanel ui = p[0];
        try {
            assertEquals(3, gs.stream().filter(ApiGroup::recoverableOk).count());
            FakeTracking.edt(() -> {
                RestoreOkForm f = new RestoreOkForm(ui);
                assertEquals("Lấy lại 3 API", f.go.getText());
                f.table.flip(gs.get(1).gid());
                assertEquals("Lấy lại 2 API", f.go.getText());
                f.table.tick(List.of());
                assertFalse(f.go.isEnabled());
                f.table.tick(List.of(gs.get(0).gid(), gs.get(2).gid()));
                f.go.doClick(0);
            });
            long end = System.currentTimeMillis() + 10_000;
            while ((gs.get(0).recoverableOk() || gs.get(2).recoverableOk()) && System.currentTimeMillis() < end) {
                Thread.sleep(5);
            }
            assertEquals(List.of(false, true, false), gs.stream().map(ApiGroup::recoverableOk).toList());
            assertEquals(List.of(200, 400, 200), gs.stream().map(ApiGroup::origStatus).toList());
            assertEquals(0, site.sent.size(), "nothing is sent");
        } finally {
            FakeTracking.edt(ui::dispose);
            e.close();
        }
    }
}
