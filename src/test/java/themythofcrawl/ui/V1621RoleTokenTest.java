package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;
import themythofcrawl.app.Bridge;
import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ExpectedAccess;
import themythofcrawl.export.HarExport;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.model.Service;
import themythofcrawl.rolereq.RoleRules;

/**
 * V_16.21: a new token given to a role is what the next request carries, also for the APIs that were captured before; the answer that is
 * there keeps the request it came from. And a role that gets another name takes everything along.
 */
class V1621RoleTokenTest {
    /** Answers 200 to the tokens it knows, 401 to the others; the answer repeats the token. */
    static final class Site implements Bridge {
        final List<String> sent = new CopyOnWriteArrayList<>();
        final List<String> tabs = new CopyOnWriteArrayList<>();
        final Set<String> good = java.util.concurrent.ConcurrentHashMap.newKeySet();
        volatile int next;
        volatile Runnable during = () -> { };

        @Override public boolean inScope(String url) {
            return true;
        }

        @Override public Sent send(Service s, byte[] request) {
            String raw = text(request), t = token(raw);
            sent.add(raw);
            during.run();
            int st = next > 0 ? next : good.contains(t) ? 200 : 401;
            next = 0;
            return new Sent(("HTTP/1.1 " + st + " X\r\nContent-Type: application/json\r\n\r\n{\"token\":\"" + t + "\"}").getBytes(StandardCharsets.UTF_8), 3, null);
        }

        @Override public void toRepeater(Service service, byte[] request, String tabName) {
            tabs.add(tabName + "|" + token(text(request)));
        }

        @Override public void out(String line) { }

        @Override public void err(String line) { }
    }

    @TempDir
    java.nio.file.Path dir;

    private static String text(byte[] b) {
        return b == null ? "" : new String(b, StandardCharsets.UTF_8);
    }

    private static String token(String raw) {
        for (String l : raw.split("\r\n")) {
            if (l.regionMatches(true, 0, "Authorization: Bearer ", 0, 22)) {
                return l.substring(22);
            }
        }
        return "";
    }

    private static Engine engine(Bridge b, String... paths) throws Exception {
        Engine e = V70MultiRoleTeamTest.engine(b, "An");
        for (String p : paths) {
            e.process(V70MultiRoleTeamTest.msg("GET", p, "CRAWL"), "Proxy", true, e.activeBranch().id());
        }
        assertEquals(paths.length, e.groups().size());
        return e;
    }

    private static RoleResult row(ApiGroup g, String role) {
        return g.results().stream().filter(r -> r.roleKey().equals(role)).findFirst().orElse(null);
    }

    private static void token(Engine e, String role, String token) {
        for (int i = 0; i < e.roles().count(); i++) {
            if (e.roles().get(i).name().equals(role)) {
                e.roles().update(i, e.roles().get(i).withRules(List.of(HeaderRule.of("Authorization", "Bearer " + token, "REPLACE"))));
            }
        }
        e.saveRoles();
    }

    private static void send(Engine e, ApiGroup g, RoleResult r) throws Exception {
        e.replay(g, List.of(r));
        V70MultiRoleTeamTest.waitSends(e);
    }

    @Test
    void aNewTokenIsWhatIsSentNext() throws Exception {
        Site site = new Site();
        site.good.addAll(Set.of("ADMIN_TOKEN", "NEW"));
        Engine e = engine(site, "/api/a");
        ApiGroup g = e.groups().get(0);
        RoleResult r = row(g, "01_Admin");
        assertEquals("ADMIN_TOKEN", token(text(e.requestOf(g, r))));
        send(e, g, r);
        assertEquals("ADMIN_TOKEN", token(site.sent.get(0)));
        assertEquals(200, r.status());

        token(e, "01_Admin", "NEW");
        assertEquals("NEW", token(text(e.requestOf(g, r))), "what will be sent");
        assertEquals("ADMIN_TOKEN", token(text(e.shownRequestOf(g, r))), "what the answer on the screen was got with");
        send(e, g, r);
        assertEquals("NEW", token(site.sent.get(1)));
        assertEquals("NEW", token(text(e.shownRequestOf(g, r))));
        assertTrue(text(e.responseOf(g, r)).contains("NEW"));
        e.close();
    }

    @Test
    void alsoWhenNothingWasSentYet() throws Exception {
        Site site = new Site();
        Engine e = engine(site, "/api/a", "/api/b");
        token(e, "02_User", "U2");
        for (ApiGroup g : e.groups()) {
            RoleResult r = row(g, "02_User");
            assertEquals("U2", token(text(e.shownRequestOf(g, r))), "nothing was sent, so it shows what would be sent");
            send(e, g, r);
        }
        assertEquals(List.of("U2", "U2"), site.sent.stream().map(V1621RoleTokenTest::token).toList());
        e.close();
    }

    /** A good answer that a worse one replaces goes to "Bản cũ" with the request it really came from. */
    @Test
    void theOldAnswerKeepsItsOldToken() throws Exception {
        Site site = new Site();
        site.good.add("ADMIN_TOKEN");
        Engine e = engine(site, "/api/a");
        ApiGroup g = e.groups().get(0);
        RoleResult r = row(g, "01_Admin");
        send(e, g, r);
        token(e, "01_Admin", "EXPIRED");
        send(e, g, r);
        assertEquals(401, r.status());
        assertEquals("EXPIRED", token(text(e.shownRequestOf(g, r))));
        assertEquals(1, g.versions().size());
        assertEquals("ADMIN_TOKEN", token(text(g.versions().get(0).exchange().request().bytes())));
        assertTrue(text(g.versions().get(0).exchange().response().bytes()).contains("ADMIN_TOKEN"));
        String har = HarExport.build(e, List.of(g), true, true);
        assertTrue(har.contains("EXPIRED"), har);
        e.close();
    }

    /** The token is changed while the request is on its way: the answer belongs to the one that was sent. */
    @Test
    void changedWhileItIsOnItsWay() throws Exception {
        Site site = new Site();
        site.good.addAll(Set.of("ADMIN_TOKEN", "NEW"));
        Engine e = engine(site, "/api/a");
        ApiGroup g = e.groups().get(0);
        RoleResult r = row(g, "01_Admin");
        site.during = () -> token(e, "01_Admin", "NEW");
        send(e, g, r);
        site.during = () -> { };
        assertEquals("ADMIN_TOKEN", token(text(e.shownRequestOf(g, r))));
        assertTrue(text(e.responseOf(g, r)).contains("ADMIN_TOKEN"));
        assertEquals("NEW", token(text(e.requestOf(g, r))));
        e.close();
    }

    @Test
    void anEditedRequestAndARoleThatIsGoneStayAsTheyAre() throws Exception {
        Site site = new Site();
        Engine e = engine(site, "/api/a", "/api/b");
        ApiGroup g = e.groups().get(0), h = e.groups().get(1);
        RoleResult own = row(g, "01_Admin");
        e.setCustomRequest(g, own, "GET /api/a?x=1 HTTP/1.1\r\nHost: shop.test\r\nAuthorization: Bearer MINE\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        token(e, "01_Admin", "NEW");
        assertEquals("MINE", token(text(e.requestOf(g, own))), "what was typed by hand is not touched");
        RoleResult gone = row(h, "02_User");
        e.roles().setAll(e.roles().all().stream().filter(x -> !x.name().equals("02_User")).toList());
        assertEquals("USER_TOKEN", token(text(e.requestOf(h, gone))));
        assertEquals("CRAWL", token(text(e.requestOf(g, g.origResult()))));
        e.close();
    }

    @Test
    void repeaterGetsTheNewOneToo() throws Exception {
        Site site = new Site();
        Engine e = engine(site, "/api/a");
        ApiGroup g = e.groups().get(0);
        token(e, "01_Admin", "NEW");
        e.toRepeater(g, List.of(row(g, "01_Admin")), false);
        for (int i = 0; i < 200 && site.tabs.isEmpty(); i++) {
            Thread.sleep(10);
        }
        assertTrue(site.tabs.get(0).endsWith("|NEW"), "" + site.tabs);
        e.close();
    }

    /** The request of the API itself is another one now ("Dùng bản này", a new value in a field): the answers of the roles keep theirs. */
    @Test
    void anotherRequestOfTheApi() throws Exception {
        Site site = new Site();
        site.good.add("ADMIN_TOKEN");
        Engine e = engine(site, "/api/a/1");
        ApiGroup g = e.groups().get(0);
        RoleResult r = row(g, "01_Admin"), none = row(g, "02_User");
        send(e, g, r);
        var x = V70MultiRoleTeamTest.msg("GET", "/api/a/2", "CRAWL");
        assertTrue(e.useExchange(g, g.origResult(), new Exchange(g.service(), "GET", "/api/a/2", Blob.of(x.request()), Blob.of(x.response()), 200, null, 5, null), "thay"));
        assertTrue(text(e.shownRequestOf(g, r)).startsWith("GET /api/a/1 "), text(e.shownRequestOf(g, r)));
        assertTrue(text(e.requestOf(g, r)).startsWith("GET /api/a/2 "), "the next one goes to the new address");
        assertTrue(text(e.shownRequestOf(g, none)).startsWith("GET /api/a/2 "), "nothing was sent for it");
        send(e, g, r);
        assertTrue(text(e.shownRequestOf(g, r)).startsWith("GET /api/a/2 "));
        e.close();
    }

    /** Closed and opened again: the same requests stand next to the same answers. */
    @Test
    void itStaysSoAfterOpeningAgain() throws Exception {
        Site site = new Site();
        site.good.add("ADMIN_TOKEN");
        Prefs prefs = Prefs.memory();
        MemoryStorage st = new MemoryStorage();
        Engine e = new Engine(site, prefs, RoleRules.INSTANCE);
        e.open(st);
        var c = e.config().copy();
        c.captureEnabled = true;
        c.confirmNewApis = false;
        c.autoSend = false;
        c.sendDelayMs = 0;
        c.sendJitterPct = 0;
        e.applyConfig(c);
        e.roles().setAll(V70MultiRoleTeamTest.roles());
        e.saveRoles();
        e.process(V70MultiRoleTeamTest.msg("GET", "/api/a", "CRAWL"), "Proxy", true, e.activeBranch().id());
        ApiGroup g = e.groups().get(0);
        send(e, g, row(g, "01_Admin"));
        token(e, "01_Admin", "NEW");
        assertTrue(e.flush());
        e.close();

        Engine again = new Engine(site, prefs, RoleRules.INSTANCE);
        again.open(st);
        ApiGroup h = again.groups().get(0);
        RoleResult r = row(h, "01_Admin");
        assertEquals(200, r.status());
        assertEquals("ADMIN_TOKEN", token(text(again.shownRequestOf(h, r))));
        assertEquals("NEW", token(text(again.requestOf(h, r))));
        again.close();
    }

    /** Many tokens in any order on many APIs: every answer stands next to the request it came from. */
    @Test
    void anyOrder() throws Exception {
        Site site = new Site();
        site.good.addAll(Set.of("T0", "T2", "T4", "T6", "T8"));
        Engine e = engine(site, "/api/a", "/api/b", "/api/c");
        Random rnd = new Random(1621);
        List<String> names = new ArrayList<>(List.of("01_Admin", "02_User"));
        for (int k = 0; k < 120; k++) {
            int who = rnd.nextInt(2);
            ApiGroup g = e.groups().get(rnd.nextInt(3));
            switch (rnd.nextInt(4)) {
                case 0 -> token(e, names.get(who), "T" + rnd.nextInt(10));
                case 1 -> {
                    String to = "Vai trò " + k;
                    assertTrue(e.renameRole(names.get(who), to));
                    names.set(who, to);
                }
                default -> send(e, g, row(g, names.get(who)));
            }
            for (ApiGroup x : e.groups()) {
                for (String n : names) {
                    RoleResult r = row(x, n);
                    assertNotNull(r, "step " + k + ", " + n);
                    String now = e.roles().all().stream().filter(q -> q.name().equals(n)).findFirst().orElseThrow().rules().get(0).value().substring(7);
                    assertEquals(now, token(text(e.requestOf(x, r))), "step " + k);
                    if (r.responseBlob() != null) {
                        assertTrue(text(e.responseOf(x, r)).contains("\"" + token(text(e.shownRequestOf(x, r))) + "\""), "step " + k);
                    }
                }
            }
        }
        for (ApiGroup g : e.groups()) {
            g.versions().forEach(v -> assertTrue(text(v.exchange().response().bytes()).contains("\"" + token(text(v.exchange().request().bytes())) + "\"")));
        }
        e.close();
    }

    // ------------------------------------------------------------------ another name
    @Test
    void theNewNameTakesEverythingAlong() throws Exception {
        Site site = new Site();
        site.good.add("ADMIN_TOKEN");
        Engine e = engine(site, "/api/a", "/api/b");
        ApiGroup g = e.groups().get(0), h = e.groups().get(1);
        g.addSeenBy("01_Admin");
        send(e, g, row(g, "01_Admin"));
        token(e, "01_Admin", "OLD");
        send(e, g, row(g, "01_Admin"));                                                  // 401: the 200 goes to "Bản cũ"
        e.putBug(g, BugMark.create(null, null, null, "01_Admin", "xem được", "An"));
        e.applyRoleScope(List.of("01_Admin"), true, RoleScopes.Scope.BRANCH, List.of(g.branch()), true);
        e.applyRoleScope(List.of("02_User"), false, RoleScopes.Scope.API, List.of(h), true);
        e.applyRoleScope(List.of("01_Admin"), true, RoleScopes.Scope.API, List.of(h), true);
        e.expectedAccess().put(new ExpectedAccess.Rule(g.branch(), Set.of("01_Admin"), "chỉ quản trị"));
        e.setCrawlRoleOverride("01_Admin");
        int id = row(g, "01_Admin").id();

        assertTrue(e.renameRole("01_Admin", "  Quản trị chi nhánh "));
        String to = "Quản trị chi nhánh";
        assertEquals(List.of(to, "02_User", "03_Guest"), e.roles().all().stream().map(Role::name).toList());
        RoleResult r = row(g, to);
        assertEquals(id, r.id());
        assertEquals(401, r.status());
        assertTrue(r.roleName().endsWith(to), r.roleName());
        assertTrue(r.tabName().endsWith(r.roleName()), r.tabName());
        assertNull(row(g, "01_Admin"));
        assertEquals("OLD", token(text(e.requestOf(g, r))));
        assertEquals(Set.of(Engine.CRAWL_ACCOUNT, to), g.seenBy());
        assertEquals(to, g.versions().get(0).row());
        assertEquals(to, g.versions().get(0).exchange().by());
        assertEquals(to, g.bugs().get(0).role());
        assertEquals(Map.of("02_User", false, to, true), h.roleOverrides());
        assertEquals(Set.of(to), e.branchRules().get(0).roles().keySet());
        assertEquals(Set.of(to), e.expectedAccess().match(g.branch()).allowedRoles());
        assertEquals(to, e.crawlRoleOverride());
        assertFalse(e.syncRoles(g), "no line is made again or dropped");
        assertEquals(401, row(g, to).status());

        assertTrue(e.renameRole(to, "01_Admin"));                                       // back again
        assertEquals(401, row(g, "01_Admin").status());
        assertEquals(Set.of(Engine.CRAWL_ACCOUNT, "01_Admin"), g.seenBy());
        assertEquals("01_Admin", e.crawlRoleOverride());
        e.close();
    }

    @Test
    void namesThatCannotBeGiven() throws Exception {
        Engine e = engine(new Site(), "/api/a");
        assertEquals("Hãy đặt tên cho vai trò.", e.wrongRoleName("  ", "01_Admin"));
        assertEquals("Đã có vai trò tên 02_User.", e.wrongRoleName("02_USER", "01_Admin"));
        assertEquals("Tên này dành cho tài khoản đang crawl.", e.wrongRoleName("tài khoản crawl", null));
        assertNull(e.wrongRoleName("01_ADMIN", "01_Admin"), "only the letters change");
        assertNull(e.wrongRoleName("01_Admin", "01_Admin"));
        assertFalse(e.renameRole("01_Admin", "02_User"));
        assertFalse(e.renameRole("01_Admin", " "));
        assertFalse(e.renameRole("không có", "X"));
        assertFalse(e.renameRole("01_Admin", "01_Admin"));
        assertEquals(3, e.groups().get(0).results().size());
        assertEquals("01_Admin", e.roles().get(0).name());
        e.close();
    }

    /** The kind of the role goes on with it: "admin" in the old name is not guessed again from the new one. */
    @Test
    void theKindStays() throws Exception {
        Engine e = engine(new Site(), "/api/a");
        assertEquals(Role.Tier.ADMIN, e.roles().get(0).tier());
        assertTrue(e.renameRole("01_Admin", "Tài khoản A"));
        assertEquals(Role.Tier.ADMIN, e.roles().get(0).tier());
        assertTrue(e.roles().get(0).enabled());
        assertEquals(ResultState.NOT_SENT, row(e.groups().get(0), "Tài khoản A").state());
        e.close();
    }

    /** Two thousand APIs follow at once. */
    @Test
    @Speed
    void manyApis() throws Exception {
        Site site = new Site();
        String[] paths = new String[2000];
        for (int i = 0; i < paths.length; i++) {
            paths[i] = "/api/" + ListWorld.word(i) + i;
        }
        Engine e = V70MultiRoleTeamTest.engine(site, "An");
        for (String p : paths) {
            e.process(V70MultiRoleTeamTest.msg("GET", p, "CRAWL"), "Proxy", true, e.activeBranch().id());
        }
        assertEquals(paths.length, e.groups().size());
        long t = System.nanoTime();
        assertTrue(e.renameRole("01_Admin", "Quản trị"));
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertTrue(e.groups().stream().allMatch(g -> row(g, "Quản trị") != null && row(g, "01_Admin") == null));
        assertTrue(ms < 1500, ms + " ms");
        e.close();
    }
}
