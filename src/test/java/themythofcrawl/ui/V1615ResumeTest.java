package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.15 (Q4) "Làm tiếp chỗ dở": the branch being filled, the last API caught, roles that need a new token, what waits. */
class V1615ResumeTest {
    private static Role jwt(String name, boolean on, long exp) {
        Base64.Encoder b = Base64.getUrlEncoder().withoutPadding();
        String t = b.encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + b.encodeToString(("{\"sub\":\"x\",\"exp\":" + exp + "}").getBytes(StandardCharsets.UTF_8)) + ".sig";
        return new Role(name, on, List.of(HeaderRule.of("Authorization", "Bearer " + t, "REPLACE")));
    }

    @Test
    void saysWhereTheWorkStopped(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            Resume.Left l = Resume.read(ui);
            List<ApiGroup> gs = e.groups();
            assertSame(gs.get(gs.size() - 1), l.last());
            assertEquals(e.activeBranch().name(), l.branch());
            assertTrue(l.inside());
            assertTrue(l.apis() >= 2 && l.apis() < gs.size(), "only the ones in that branch: " + l.apis());
            assertTrue(l.when().startsWith("Lần cuối bắt GET /api/faq lúc ") && l.when().endsWith("hôm nay"), l.when());
            assertEquals(e.pendingGroups().size(), l.place());

            // another branch is the destination now, the last API stays where it was
            e.setDestination("Khuyến mãi > Tháng 12");
            Resume.Left other = Resume.read(ui);
            assertEquals(0, other.apis());
            assertFalse(other.inside());
            assertTrue(other.where().equals("Nhánh đích Khuyến mãi > Tháng 12, chưa có API nào"), other.where());
            assertTrue(other.when().contains(", ở nhánh "), other.when());
            assertTrue(other.notice().startsWith("Làm tiếp ở Tháng 12"), other.notice());
        });
    }

    @Test
    void namesTheRoleThatNeedsAToken(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            e.roles().setAll(List.of(jwt("01_Admin", true, 4_110_000_000L), jwt("02_User", true, 1_600_000_000L), jwt("03_Off", false, 1_600_000_000L)));
            assertEquals(List.of("02_User"), Resume.read(ui).expired(), "one that is switched off is not used");
            assertTrue(Resume.read(ui).notice().contains("vai trò 02_User hết hạn đăng nhập"), Resume.read(ui).notice());
            ui.inbox.recount(true);
            int i = ui.inbox.kinds().stream().map(Inbox.Kind::title).toList().indexOf("Vai trò hết hạn đăng nhập");
            assertEquals(1, ui.inbox.counts()[i]);
            int total = ui.inbox.total();
            ui.roles.reload();
            ui.inbox.kinds().get(i).open().run();
            assertSame(ui.roles.panel, ui.selectedTab());
            assertEquals(2, ui.roles.roleTable().getSelectedRow(), "row 0 is Tài khoản crawl");
            e.roles().setAll(List.of(jwt("01_Admin", true, 1_600_000_000L), jwt("02_User", true, 1_600_000_000L)));
            assertTrue(Resume.read(ui).notice().contains("2 vai trò hết hạn đăng nhập"));
            ui.inbox.recount(true);
            assertEquals(total + 1, ui.inbox.total(), "it is work that waits");
        });
    }

    @Test
    void goOpensTheTreeAtTheLastApi(@TempDir Path dir) throws Exception {
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ui.selectTab(ui.settings.panel);
            ui.inbox.resume.say("");
            assertTrue(ui.toastPane.isToastVisible());
            assertTrue(ui.toastPane.lastMessage().startsWith("Làm tiếp ở "), ui.toastPane.lastMessage());
            int before = e.groups().size();
            ui.toastPane.triggerAction();
            assertSame(ui.treeTab.panel, ui.selectedTab());
            assertEquals(before, e.groups().size());
            ui.inbox.recount(true);
            assertTrue(ui.inbox.resume.panel.isVisible());
        });
    }

    /** A workspace on disk, opened again: the notice names the workspace and where to go on. An empty one says only its name. */
    @Test
    void openingAWorkspaceSaysItOnce(@TempDir Path dir) throws Exception {
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        FileStorage one = ws.start("p", "Project");
        e.open(one);
        e.setDestination("Đơn hàng > Chi tiết");
        V1613KeepOkTest.capture(e, "GET", "/api/orders/1", V1613KeepOkTest.resp(200, "{}"));
        FileStorage empty = ws.createIn(one.dir().getParent(), "Project", "Trống");
        String[] said = new String[2];
        boolean[] card = new boolean[2];
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "p");
            try {
                assertFalse(ui.toastPane.isToastVisible(), "not before somebody looks at the tab");
                ui.openWorkspace(ws.open(empty.dir()));
                said[0] = ui.toastPane.lastMessage();
                ui.inbox.recount(true);
                card[0] = ui.inbox.resume.panel.isVisible();
                ui.openWorkspace(ws.open(one.dir()));
                said[1] = ui.toastPane.lastMessage();
                ui.inbox.recount(true);
                card[1] = ui.inbox.resume.panel.isVisible();
            } finally {
                ui.dispose();
            }
        });
        e.close();
        assertTrue(said[0].startsWith("Đang dùng workspace Trống (0 API)") && !said[0].contains("Làm tiếp"), said[0]);
        assertTrue(said[1].contains("(1 API)") && said[1].contains("Làm tiếp ở Chi tiết"), said[1]);
        assertFalse(card[0]);
        assertTrue(card[1]);
    }
}
