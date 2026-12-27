package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.Speed;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.Workspaces;

/** V_16.21 (S16): one window before requests go out: which APIs, by whom, how many. Only what is ticked goes. */
@ExtendWith(NoHiddenErrors.class)
class V1621SendFormTest {
    @TempDir
    Path dir;

    private static final class World implements AutoCloseable {
        final V1621RoleTokenTest.Site site = new V1621RoleTokenTest.Site();
        final Engine e = new Engine(site, Prefs.memory(), RoleRules.INSTANCE);
        final MainPanel ui;

        World(Path dir, String... calls) throws Exception {
            e.open(new themythofcrawl.app.MemoryStorage());
            themythofcrawl.core.Config c = e.config().copy();
            c.captureEnabled = true;
            c.autoSend = false;
            c.confirmNewApis = false;
            c.sendProfile = themythofcrawl.core.Config.SendProfile.CUSTOM;
            c.sendDelayMs = 0;
            c.sendJitterPct = 0;
            e.applyConfig(c);
            e.roles().setAll(List.of(role("Admin"), role("NhanVien"), role("Khach")));
            e.saveRoles();
            site.good.addAll(List.of("Admin", "NhanVien", "CRAWL"));
            for (String x : calls) {
                String[] p = x.split(" ");
                e.process(V70MultiRoleTeamTest.msg(p[0], p[1], "CRAWL"), "Proxy", true, e.activeBranch().id());
            }
            Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
            ws.setRoot(dir);
            MainPanel[] p = {null};
            act(() -> p[0] = new MainPanel(e, ws, new UiSmokeTest.HeadlessHost(), "send"));
            ui = p[0];
        }

        static Role role(String name) {
            return new Role(name, true, List.of(HeaderRule.of("Authorization", "Bearer " + name, "REPLACE")));
        }

        void act(Runnable r) throws Exception {
            FakeTracking.edt(r::run);
        }

        <T> T get(Supplier<T> s) throws Exception {
            List<T> l = new ArrayList<>();
            act(() -> l.add(s.get()));
            return l.get(0);
        }

        ApiGroup api(String end) {
            return e.groups().stream().filter(g -> g.path().endsWith(end)).findFirst().orElseThrow();
        }

        RoleResult row(ApiGroup g, String role) {
            return g.results().stream().filter(r -> r.roleKey().equals(role)).findFirst().orElseThrow();
        }

        /** "DELETE /api/x Admin" of all that reached the site, sorted. */
        List<String> sent(int n) throws Exception {
            for (long end = System.currentTimeMillis() + 10_000; site.sent.size() < n && System.currentTimeMillis() < end; Thread.sleep(3)) {
                // on its way
            }
            V70MultiRoleTeamTest.waitSends(e);
            return site.sent.stream().map(s -> s.substring(0, s.indexOf(" HTTP")) + " " + s.replaceAll("(?s).*Authorization: Bearer (\\w+).*", "$1")).sorted().toList();
        }

        @Override
        public void close() throws Exception {
            act(ui::dispose);
            e.close();
        }
    }

    @BeforeEach
    @AfterEach
    void askAgain() {
        SiteSend.askAgain();
        SiteSend.asker = p -> SiteSend.Answer.CANCEL;
    }

    private static final String[] SHOP = {"GET /api/v1/don/danh-sach", "POST /api/v1/don/tao", "DELETE /api/v1/don/xoa"};

    // ------------------------------------------------------------------ to choose
    @Test
    void whatIsTickedIsWhatGoes() throws Exception {
        try (World w = new World(dir, SHOP)) {
            SendForm f = w.get(() -> SendForm.choosing(w.ui, w.e.groups(), "3 API", true));
            assertEquals(List.of(SendForm.CRAWL, "Admin", "NhanVien", "Khach"), f.accounts.rows().stream().map(TickTable.Row::key).toList(), "in the order of the roles");
            assertEquals(Set.of("Admin", "NhanVien", "Khach"), f.accounts.ticked(), "the crawl account only when it is wanted");
            assertEquals("Gửi 9 request", f.go.getText());
            assertEquals("3 API", f.count.getText());
            assertTrue(f.about.getText().contains("2 API có thể tạo, sửa hoặc xóa dữ liệu thật"), f.about.getText());

            w.act(() -> f.accounts.flip("Khach"));
            assertEquals("Gửi 6 request", f.go.getText());
            w.act(() -> f.apis.flip(w.api("/xoa").gid()));
            assertEquals("Gửi 4 request", f.go.getText());
            assertEquals("2 API", f.count.getText());
            assertTrue(f.about.getText().contains("1 API có thể tạo"), f.about.getText());
            assertTrue(w.site.sent.isEmpty(), "nothing goes before the button");
            w.act(() -> f.go.doClick(0));
            assertEquals(List.of("GET /api/v1/don/danh-sach Admin", "GET /api/v1/don/danh-sach NhanVien", "POST /api/v1/don/tao Admin", "POST /api/v1/don/tao NhanVien"), w.sent(4));
            assertEquals("Đã xếp hàng gửi 4 request", w.ui.toastPane.lastMessage());
        }
    }

    @Test
    void theNextTimeItBeginsWithWhatWasChosen() throws Exception {
        try (World w = new World(dir, SHOP)) {
            SendForm f = w.get(() -> SendForm.choosing(w.ui, List.of(w.api("/tao")), "API", false));
            w.act(() -> {
                f.accounts.flip(SendForm.CRAWL);
                f.accounts.flip("NhanVien");
                f.names.setSelectedIndex(1, true);
                f.tabs.doClick(0);
            });
            w.e.flush();
            SendForm again = w.get(() -> SendForm.choosing(w.ui, w.e.groups(), "API", true));
            assertEquals(Set.of(SendForm.CRAWL, "Admin", "Khach"), again.accounts.ticked());
            assertEquals(1, again.names.selectedIndex());
            w.act(() -> w.e.roles().setAll(List.of(World.role("Admin"), World.role("Khach"), World.role("Moi"))));
            w.act(() -> w.e.groups().forEach(w.e::syncRoles));
            SendForm more = w.get(() -> SendForm.choosing(w.ui, w.e.groups(), "API", true));
            assertTrue(more.accounts.ticked().contains("Moi"), "a role that came later is not off without being asked");
        }
    }

    @Test
    void onlyWhatNeedsALookLeavesTheOthersOut() throws Exception {
        try (World w = new World(dir, SHOP)) {
            SendForm none = w.get(() -> SendForm.choosing(w.ui, w.e.groups(), "3 API", true));
            assertFalse(none.panel.isAncestorOf(none.flagged) && none.flagged.getParent().isVisible(), "nothing to look at: no such switch");
            w.act(() -> w.e.replay(w.api("/danh-sach"), w.api("/danh-sach").results()));
            w.sent(3);
            w.site.sent.clear();
            assertTrue(w.e.groups().stream().anyMatch(g -> g.results().stream().anyMatch(r -> themythofcrawl.core.Audit.level(g, r).flagged())), "Khach got 401 where the others got 200");
            SendForm f = w.get(() -> SendForm.choosing(w.ui, w.e.groups(), "3 API", true));
            assertTrue(f.flagged.getParent().isVisible());
            long bad = w.e.groups().stream().flatMap(g -> g.results().stream().filter(r -> themythofcrawl.core.Audit.level(g, r).flagged())).count();
            w.act(() -> f.flagged.setOn(true, true));
            assertEquals("Gửi " + bad + " request", f.go.getText());
            TickTable.Row<Integer> empty = f.apis.rows().stream().filter(r -> r.key() == w.api("/xoa").gid()).findFirst().orElseThrow();
            assertFalse(empty.can(), "nothing of this API would go");
            w.act(() -> f.go.doClick(0));
            assertEquals(bad, w.sent((int) bad).size());
        }
    }

    @Test
    void intoRepeaterNothingIsSent() throws Exception {
        try (World w = new World(dir, SHOP)) {
            SendForm f = w.get(() -> SendForm.choosing(w.ui, w.e.groups(), "3 API", false));
            assertEquals("Mở 9 tab", f.tabs.getText());
            assertTrue(f.tabs.isVisible() && !f.go.isVisible());
            assertTrue(f.names.getParent().isVisible());
            assertTrue(f.about.getText().contains("chưa gửi gì tới site"));
            w.act(() -> f.way.setSelectedIndex(0, true));
            assertTrue(!f.tabs.isVisible() && f.go.isVisible() && !f.names.getParent().isVisible());
            w.act(() -> f.way.setSelectedIndex(1, true));
            w.act(() -> f.tabs.doClick(0));
            for (int i = 0; i < 1000 && w.site.tabs.size() < 9; i++) {
                Thread.sleep(3);
            }
            assertEquals(9, w.site.tabs.size());
            assertTrue(w.site.tabs.stream().allMatch(t -> t.matches("G\\d+•.*\\|(Admin|NhanVien|Khach)")), w.site.tabs.toString());
            assertEquals(List.of(), w.sent(0));
        }
    }

    // ------------------------------------------------------------------ the question
    @Test
    void theQuestionHoldsExactlyWhatWasAskedFor() throws Exception {
        try (World w = new World(dir, SHOP)) {
            List<SiteSend.Plan> went = new ArrayList<>();
            ApiGroup get = w.api("/danh-sach"), del = w.api("/xoa");
            SiteSend.Plan p = SiteSend.Plan.of(List.of(get, del), g -> g == get ? List.of(g.origResult()) : List.of(w.row(g, "Admin"), w.row(g, "Khach")));
            SendForm f = w.get(() -> SendForm.asking(w.ui, p, went::add));
            assertEquals(Set.of(SendForm.CRAWL, "Admin", "Khach"), f.accounts.ticked());
            assertEquals("Gửi 3 request", f.go.getText());
            assertFalse(f.panel.isAncestorOf(f.way), "the way is known");
            w.act(() -> f.accounts.flip("Khach"));
            w.act(() -> f.go.doClick(0));
            assertEquals(1, went.size());
            assertEquals(List.of(get.origResult()), went.get(0).rows().get(get));
            assertEquals(List.of(w.row(del, "Admin")), went.get(0).rows().get(del));
        }
    }

    @Test
    void withoutATickNothingCanBePressed() throws Exception {
        try (World w = new World(dir, SHOP)) {
            SendForm f = w.get(() -> SendForm.asking(w.ui, SiteSend.Plan.of(w.e.groups(), ApiGroup::results), p -> { }));
            w.act(() -> f.accounts.flipAll());
            assertFalse(f.go.isEnabled());
            assertEquals("Chưa chọn tài khoản nào", f.count.getText());
            w.act(() -> f.accounts.flipAll());
            w.act(() -> f.apis.flipAll());
            assertFalse(f.go.isEnabled());
            assertEquals("Không có request nào", f.count.getText());
            w.act(() -> f.apis.flipAll());
            assertEquals("Gửi 9 request", f.go.getText());
        }
    }

    @Test
    void oneApiAndOneAccountAreTwoLines() throws Exception {
        try (World w = new World(dir, SHOP)) {
            ApiGroup g = w.api("/xoa");
            SendForm f = w.get(() -> SendForm.asking(w.ui, SiteSend.Plan.of(g, List.of(w.row(g, "Admin"))).note("Gửi request vừa sửa"), p -> { }));
            String all = String.join("|", ListWorld.texts(f.panel));
            assertTrue(all.contains(themythofcrawl.core.Text.apiLabel(g.gid())) && all.contains("/api/v1/don/xoa") && all.contains("Admin"), all);
            assertFalse(f.panel.isAncestorOf(f.accounts.table) || f.panel.isAncestorOf(f.apis.table));
            assertEquals("Gửi 1 request", f.go.getText());
            assertTrue(f.about.getText().startsWith("Gửi request vừa sửa. API này có thể tạo, sửa hoặc xóa dữ liệu thật trên site."), f.about.getText());
        }
    }

    @Test
    void notAskedAgainOnlyAfterItWasSent() throws Exception {
        try (World w = new World(dir, SHOP)) {
            SiteSend.Plan p = SiteSend.Plan.of(List.of(w.api("/xoa")), ApiGroup::results);
            List<SiteSend.Plan> asked = new ArrayList<>(), went = new ArrayList<>();
            SiteSend.asker = q -> {
                asked.add(q);
                return SiteSend.Answer.CANCEL;
            };
            SendForm f = w.get(() -> SendForm.asking(w.ui, p, went::add));
            w.act(() -> f.quiet.setSelected(true));
            w.act(() -> SiteSend.ask(w.ui, p, went::add));
            assertEquals(1, asked.size(), "a tick alone means nothing");
            w.act(() -> f.go.doClick(0));
            w.act(() -> SiteSend.ask(w.ui, p, went::add));
            assertEquals(1, asked.size());
            assertEquals(2, went.size());
        }
    }

    @Test
    void whatWasDeletedMeanwhileDoesNotGo() throws Exception {
        try (World w = new World(dir, SHOP)) {
            List<SiteSend.Plan> went = new ArrayList<>();
            ApiGroup del = w.api("/xoa"), add = w.api("/tao");
            SendForm f = w.get(() -> SendForm.asking(w.ui, SiteSend.Plan.of(List.of(del, add), ApiGroup::results), went::add));
            w.act(() -> w.e.remove(List.of(del), "thử"));
            w.act(() -> {
                w.e.roles().setAll(List.of(World.role("Admin"), World.role("Khach")));                  // NhanVien is gone, the other rows are built again
                w.e.syncRoles(add);
            });
            w.act(() -> f.go.doClick(0));
            assertEquals(List.of(add), List.copyOf(went.get(0).rows().keySet()));
            assertEquals(List.of("Admin", "Khach"), went.get(0).rows().get(add).stream().map(RoleResult::roleKey).toList());
            went.get(0).rows().get(add).forEach(r -> assertTrue(add.results().contains(r), "the row that is there now"));

            SendForm late = w.get(() -> SendForm.asking(w.ui, SiteSend.Plan.of(add, add.results()), went::add));
            w.act(() -> w.e.remove(List.of(add), "thử"));
            w.act(() -> late.go.doClick(0));
            assertEquals(1, went.size());
            assertEquals("Các API này không còn trong cây, chưa gửi gì", w.ui.toastPane.lastMessage());
        }
    }

    // ------------------------------------------------------------------ every place that sends
    @Test
    void everyWayToSendAsksAndANoSendsNothing() throws Exception {
        try (World w = new World(dir, SHOP)) {
            List<SiteSend.Plan> asked = new ArrayList<>();
            SiteSend.asker = p -> {
                asked.add(p);
                return SiteSend.Answer.CANCEL;
            };
            List<ApiGroup> all = w.e.groups();
            ApiGroup del = w.api("/xoa");
            w.act(() -> w.ui.send(all));
            assertEquals(9, asked.get(0).requests());
            w.act(() -> w.ui.sendUnsent());
            assertEquals(9, asked.get(1).requests());
            w.act(() -> w.ui.setSendMode(true));
            assertEquals(3, asked.size());
            assertTrue(w.e.config().autoSend, "from now on; what was caught before stays unsent");
            int n = asked.size();
            ClusterMenu m = w.get(() -> {
                ClusterMenu x = ClusterMenu.popup();
                SendMenus.fill(x, w.ui, List.of(del), w.row(del, "Admin"));
                return x;
            });
            List<String> pressed = new ArrayList<>();
            for (java.awt.Component c : m.menu().getComponents()) {
                if (c instanceof javax.swing.JMenuItem i && i.isEnabled() && !i.getText().contains("Repeater") && !i.getText().contains("Chọn vai trò")) {
                    pressed.add(i.getText());
                    w.act(() -> i.doClick(0));
                }
            }
            assertEquals(6, pressed.size(), pressed.toString());
            assertEquals(n + 6, asked.size(), pressed.toString());
            assertEquals(List.of(), w.sent(0));
            assertEquals(List.of(del), List.copyOf(asked.get(asked.size() - 1).rows().keySet()));
            assertTrue(asked.stream().map(SiteSend.Plan::note).anyMatch(s -> s.contains("Logger++ không thấy")));
        }
    }

    @Test
    void afterAYesEveryWaySendsWhatItSaid() throws Exception {
        try (World w = new World(dir, SHOP)) {
            SiteSend.asker = p -> SiteSend.Answer.SEND;
            w.act(() -> w.ui.sendUnsent());
            assertEquals(9, w.sent(9).size());
            w.act(() -> w.ui.sendUnsent());
            assertEquals("Mọi vai trò đều đã gửi", w.ui.toastPane.lastMessage());
            assertEquals(9, w.sent(9).size(), "none a second time");
            w.site.sent.clear();
            w.act(() -> w.ui.send(List.of(w.api("/xoa"))));
            assertEquals(List.of("DELETE /api/v1/don/xoa Admin", "DELETE /api/v1/don/xoa Khach", "DELETE /api/v1/don/xoa NhanVien"), w.sent(3));
            w.act(() -> w.ui.send(List.of()));
            assertTrue(w.ui.toastPane.lastMessage().startsWith("Không có API nào để gửi"));
        }
    }

    // ------------------------------------------------------------------ words and size
    @Test
    void theTimeIsSaidOnlyWhenItIsLong() {
        assertEquals("", SendForm.about(List.of(5), 700));
        assertEquals("", SendForm.about(List.of(), 700));
        assertEquals("", SendForm.about(List.of(4000), 0));
        assertEquals("6 giây", SendForm.about(List.of(10), 700));
        assertEquals("7 phút", SendForm.about(List.of(600, 20), 700), "hosts go side by side");
        assertEquals("1 giờ 45 phút", SendForm.about(List.of(9001), 700));
        assertEquals("2 giờ", SendForm.about(List.of(7201), 1000));
    }

    @Test
    void aRoleWhoseLoginIsOverIsSaid() throws Exception {
        try (World w = new World(dir, SHOP)) {
            String over = "eyJhbGciOiJIUzI1NiJ9." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("{\"sub\":\"a\",\"exp\":1700000000}".getBytes()) + ".c2ln";
            w.act(() -> {
                w.e.roles().setAll(List.of(new Role("Admin", true, List.of(HeaderRule.of("Authorization", "Bearer " + over, "REPLACE"))), World.role("NhanVien")));
                w.e.groups().forEach(w.e::syncRoles);
            });
            SendForm f = w.get(() -> SendForm.asking(w.ui, SiteSend.Plan.of(w.e.groups(), ApiGroup::results), p -> { }));
            assertTrue(f.about.getText().contains("Admin đã hết hạn đăng nhập"), f.about.getText());
            assertEquals("Hết hạn", f.accounts.rows().get(0).cells().get(2).text());
            w.act(() -> f.accounts.flip("Admin"));
            assertFalse(f.about.getText().contains("hết hạn"), f.about.getText());
        }
    }

    @Test
    @Speed
    void threeThousandApisStayQuick() throws Exception {
        String[] many = new String[3000];
        for (int i = 0; i < many.length; i++) {
            many[i] = (i % 3 == 0 ? "PUT" : "GET") + " /api/kho" + word(i) + "/" + word(i * 7 + 3);
        }
        try (World w = new World(dir, many)) {
            assertEquals(3000, w.e.groups().size());
            SendForm f = w.get(() -> SendForm.choosing(w.ui, w.e.groups(), "3.000 API", true));
            assertEquals("Gửi 9.000 request", f.go.getText());
            long best = Long.MAX_VALUE;
            for (int i = 0; i < 6; i++) {
                long t = System.nanoTime();
                w.act(() -> f.accounts.flip("Admin"));
                best = Math.min(best, System.nanoTime() - t);
            }
            assertTrue(best < 150_000_000L, best / 1_000_000 + " ms");
            assertEquals(3000, f.apis.rows().size());
        }
    }

    private static String word(int i) {
        StringBuilder s = new StringBuilder();
        for (int n = i + 1; n > 0; n /= 26) {
            s.append((char) ('a' + n % 26));
        }
        return s + "x";
    }
}
