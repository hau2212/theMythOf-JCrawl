package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Config;
import themythofcrawl.store.Workspaces;

/**
 * V_16.12 bản ổn định: one Thu thập page with 3 views, 10 pages in 5 areas, every old "open X" still lands, Alt+n in
 * rail order, Đẩy lên server holds the push list and the Tự đẩy queue, Cài đặt Cơ bản / Nâng cao. Synthetic data only.
 */
class V1612NavTest {

    private static Engine engine(java.nio.file.Path dir, Workspaces[] wsOut) {
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = new Engine(UiSmokeTest.BRIDGE, prefs, null);
        e.open(ws.start("p", "Project"));
        e.setDestination("Toppage > users");
        e.process(UiSmokeTest.msg("GET", "/api/v1/users/1"), "Proxy", true, e.activeBranch().id());
        wsOut[0] = ws;
        return e;
    }

    @Test
    void elevenPagesFiveAreasOneLevelOfSwitches(@TempDir java.nio.file.Path dir) throws Exception {
        Workspaces[] ws = new Workspaces[1];
        Engine e = engine(dir, ws);
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, ws[0], new UiSmokeTest.HeadlessHost(), "p");
            try {
                ui.root().setSize(1500, 900);
                ui.root().doLayout();
                assertEquals(15, ui.tabs.getTabCount(), "10 in V_16.12, Đối chiếu since V_16.16; V_16.17: five pages of Dự án in place of the tabs inside Excel");
                List<String> titles = new java.util.ArrayList<>();
                for (int i = 0; i < ui.tabs.getTabCount(); i++) {
                    titles.add(ui.tabs.getTitleAt(i));
                }
                assertEquals(List.of("Thu thập", "Ma trận", "Vai trò", "Đang chờ", "Cần xử lý", "Lỗi", "Danh sách API", "Server",
                        "Đẩy lên server", "Đối chiếu", "Hỏi đáp", "Khách hàng", "Cài đặt", "Tổng quan", "Xuất file"), titles);
                assertEquals(List.of("Tổng quan", "Danh sách API", "Hỏi đáp", "Khách hàng", "Xuất file", "Server", "Đối chiếu", "Đẩy lên server"),
                        ui.shell.pagesOf(Shell.Area.PROJECT).stream().map(p -> ui.tabs.getTitleAt(ui.tabs.indexOfComponent(p))).toList(), "the row of Dự án");
                int placed = 0;
                for (Shell.Area a : Shell.Area.values()) {
                    placed += ui.shell.pagesOf(a).size();
                    for (java.awt.Component p : ui.shell.pagesOf(a)) {
                        if (ui.shell.pagesOf(a).size() == 1) {
                            continue;   // one page: no page switch is shown, the area name is the page name
                        }
                        assertNotEquals(a.title, ui.tabs.getTitleAt(ui.tabs.indexOfComponent(p)),
                                "no page has the name of its area (old Phân quyền > Phân quyền)");
                    }
                }
                assertEquals(15, placed);
                assertEquals(1, ui.shell.pagesOf(Shell.Area.COLLECT).size(), "Thu thập is one page (no page switch)");
                assertEquals(Shell.Area.INBOX, ui.shell.areaOf(ui.bugs.panel), "Lỗi is work waiting for you");
                assertEquals(Shell.Area.PROJECT, ui.shell.areaOf(ui.pushPage.panel));

                // the 3 views of Thu thập: one switch, kept in sync on every toolbar
                ui.selectTab(ui.api.panel);
                assertSame(ui.treeViews, ui.tabs.getSelectedComponent());
                assertSame(ui.api.panel, ui.selectedTab());
                assertEquals(MainPanel.VIEW_API, ui.collectView());
                ui.selectTab(ui.history.panel);
                assertSame(ui.history.panel, ui.selectedTab());
                ui.showView(MainPanel.VIEW_BRANCH);
                assertSame(ui.treeTab.panel, ui.selectedTab());
                assertEquals(Shell.Area.COLLECT, ui.shell.current());

                // every old "open X" still lands, including parts of combined / grouped pages
                ui.selectTab(ui.pushListPage.panel);
                assertSame(ui.pushPage.panel, ui.tabs.getSelectedComponent());
                ui.selectTab(ui.autoPushQueue.panel);
                assertSame(ui.pushPage.panel, ui.tabs.getSelectedComponent());
                assertTrue(ui.pushPage.queueShown(), "opening Chờ đẩy shows the queue part even while Tự đẩy is off");
                ui.settings.go(Setting.Part.LOG);
                assertSame(ui.settings.panel, ui.selectedTab());
                assertSame(Setting.Part.LOG, ui.settings.part());
                ui.selectTab(ui.settings.panel);
                assertSame(ui.settings.panel, ui.selectedTab());
                ui.openPushList();
                assertSame(ui.pushPage.panel, ui.tabs.getSelectedComponent());

                // Alt+1..9 and Alt+0 follow the rail order and the command list says so
                java.awt.Component[] byAlt = {ui.treeViews, ui.matrix.panel, ui.roles.panel, ui.inbox.panel, ui.places.panel,
                    ui.bugs.panel, ui.listPage.panel, ui.server.panel, ui.pushPage.panel, ui.comparePage.panel};
                for (int i = 0; i < byAlt.length; i++) {
                    assertTrue(ui.dispatchShortcut("alt " + (i + 1) % 10));
                    assertSame(byAlt[i], ui.tabs.getSelectedComponent(), "Alt+" + (i + 1) % 10);
                    assertTrue(ui.tabs.getToolTipTextAt(i).contains("Alt+" + (i + 1) % 10));
                }
                for (Commands.Command c : Commands.all(ui)) {
                    if (c.keys() != null && c.keys().startsWith("Alt+")) {
                        int n = Integer.parseInt(c.keys().substring(4));
                        ui.selectTab(ui.overviewPage.panel);
                        c.run().run();
                        java.awt.Component want = byAlt[(n + 9) % 10];
                        assertSame(want, ui.tabs.getSelectedComponent(), c.title() + " says " + c.keys());
                    }
                }
            } finally {
                ui.dispose();
            }
        });
        e.close();
    }

    @Test
    void settingsBasicHidesAdvancedSearchFindsItValuesUnchanged(@TempDir java.nio.file.Path dir) throws Exception {
        Workspaces[] ws = new Workspaces[1];
        Engine e = engine(dir, ws);
        Config before = e.config();
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, ws[0], new UiSmokeTest.HeadlessHost(), "p");
            try {
                ui.root().setSize(1500, 900);
                ui.selectTab(ui.settings.panel);
                SettingsPage st = ui.settings;
                assertNotNull(st.row("in_scope_only"), "a setting that is often used is there");
                assertNull(st.row("ignore_options_head"), "a seldom one is behind \"Hiện thêm\"");
                assertTrue(st.settings().stream().filter(x -> x.rare).count() >= 15);

                st.search.setText("options");
                assertNotNull(st.row("ignore_options_head"), "the search finds it all the same");
                st.search.setText("");
                assertNull(st.row("ignore_options_head"));

                st.more.doClick();
                assertNotNull(st.row("ignore_options_head"));
                assertEquals("true", ui.uiPrefs.get(SettingsPage.KEY_SHOW_ADVANCED), "remembered per machine");
                st.more.doClick();
                assertNull(st.row("ignore_options_head"));

                st.open(Setting.Part.SEND);
                assertNotNull(st.row("quiet_send"), "Gửi riêng is always shown: it decides whether Logger++ sees anything");
                for (Setting.Part p : Setting.Part.values()) {
                    st.open(p);
                    st.load();
                }
            } finally {
                ui.dispose();
            }
        });
        assertEquals(before.toMap(), e.config().toMap(), "Cơ bản / Nâng cao only hides rows");
        e.close();
    }
}
