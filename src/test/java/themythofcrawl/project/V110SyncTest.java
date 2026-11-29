package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Json;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/**
 * V_11.4 "Làm chung" end to end: two people, each with their own workspace and project folder, sync through the real
 * Apps Script (run by node against a fake of the Google services); a client answers in the sheet; hand marks;
 * conflicts; the personal Excel copy and snapshots.
 */
class V110SyncTest {
    private Process node;
    private String url;

    @AfterEach
    void stop() {
        if (node != null) {
            node.destroyForcibly();
        }
    }

    void startHub(Path dir) throws Exception {
        boolean hasNode;
        try {
            hasNode = new ProcessBuilder("node", "--version").start().waitFor() == 0;
        } catch (Exception e) {
            hasNode = false;
        }
        Assumptions.assumeTrue(hasNode, "node is not installed");
        Path gs = dir.resolve("hub.gs");
        Files.writeString(gs, SheetHub.script());
        Path harness = dir.resolve("harness.js");
        try (var in = V110SyncTest.class.getResourceAsStream("/hub/harness.js")) {
            Files.write(harness, in.readAllBytes());
        }
        node = new ProcessBuilder("node", harness.toString(), gs.toString(), "0").redirectErrorStream(true).start();
        BufferedReader r = new BufferedReader(new InputStreamReader(node.getInputStream(), StandardCharsets.UTF_8));
        String line = r.readLine();
        assertNotNull(line);
        assertTrue(line.startsWith("READY "), line);
        url = "http://127.0.0.1:" + line.substring(6).trim();
    }

    static final HttpClient HTTP = HttpClient.newBuilder().proxy(java.net.ProxySelector.of(null)).build();

    String get(String path) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(url + path)).build(), HttpResponse.BodyHandlers.ofString()).body();
    }

    void post(String path, String body) throws Exception {
        HTTP.send(HttpRequest.newBuilder(URI.create(url + path)).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @SuppressWarnings("unchecked")
    List<List<Object>> sheet(String name) throws Exception {
        Object o = Json.parse(get("/__sheet?n=" + java.net.URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20")));
        assertNotNull(o, "sheet " + name);
        return (List<List<Object>>) ((Map<String, Object>) o).get("cells");
    }

    static TargetList excel() {
        return TargetList.fromRows(List.of(List.of("STT", "PROTOCOL", "PATH", "VỊ TRÍ"), List.of("1", "GET", "/api/users/{id}", "Users"),
                List.of("2", "GET", "/api/admin/stats", "Admin"), List.of("3", "GET", "/api/orders", "Orders")), "chuan.xlsx", "S");
    }

    static final class TestHost implements ProjectSync.Host {
        final Path ws;
        final List<String> answers = new CopyOnWriteArrayList<>();

        TestHost(Path ws) {
            this.ws = ws;
        }

        @Override public Path workspaceDir() { return ws; }
        @Override public void flush() { }
        @Override public boolean applyAnswer(String qaId, QaItem.Msg msg) {
            answers.add(qaId + "=" + msg.text());
            return true;
        }

        final List<String> images = new CopyOnWriteArrayList<>();

        @Override public boolean applyImage(String qaId, byte[] image) {
            images.add(qaId + ":" + image.length);
            return true;
        }
    }

    ProjectStore store(Path ws, String me) {
        ProjectStore s = ProjectStore.open(ProjectStore.projectDirOf(ws));
        ProjectConfig c = s.config();
        c.id = "prj-shop";
        c.name = "Shop";
        c.sheetUrl = url;
        c.sheetPass = "mat-khau-du-an";
        c.syncOn = true;
        c.me = me;
        return s;
    }

    static ProjectData.Row row(ProjectData d, String path) {
        return d.rows().stream().filter(r -> r.path.equals(path)).findFirst().orElseThrow();
    }

    @Test
    void twoPeopleSyncThroughTheSheet(@TempDir Path dir) throws Exception {
        startHub(dir);
        // PIC (Hậu): workspace A in their own folder
        Workspaces w1 = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("m1/x.jar").toString());
        w1.setRoot(dir.resolve("m1"));
        Engine a = V110ProjectTest.engine();
        FileStorage fa = w1.start("p", "admin");
        a.open(fa);
        a.setTargets(excel());
        ApiGroup users = V110ProjectTest.cap(a, "GET", "/api/users/15", 200);
        V110ProjectTest.cap(a, "GET", "/api/admin/stats", 200);
        String img = a.addQaImage(users, V110ProjectTest.png(320, 200));
        QaItem q = QaItem.create(QaItem.Kind.QA, "B xem được user khác?", List.of(img), "A", "Hậu");
        a.putQa(users, q);
        a.flush();
        a.close();
        // member (Bình): workspace B in their own folder, same Excel list
        Workspaces w2 = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("m2/x.jar").toString());
        w2.setRoot(dir.resolve("m2"));
        Engine b = V110ProjectTest.engine();
        FileStorage fb = w2.start("p", "staff");
        Workspaces.setMeta(fb.dir(), "letter", "B");
        b.open(fb);
        b.setTargets(excel());
        V110ProjectTest.cap(b, "GET", "/api/users/99", 200);
        V110ProjectTest.cap(b, "GET", "/api/admin/stats", 403);
        b.flush();
        b.close();

        ProjectStore s1 = store(fa.dir(), "Hậu");
        s1.config().putMember(new ProjectConfig.Member("Hậu", ProjectConfig.Role.PIC, List.of("A"), ""));
        s1.config().putMember(new ProjectConfig.Member("Bình", ProjectConfig.Role.MEMBER, List.of("B"), ""));
        s1.config().touch("Hậu");
        ProjectStore s2 = store(fb.dir(), "Bình");
        TestHost h1 = new TestHost(fa.dir());
        TestHost h2 = new TestHost(fb.dir());
        ProjectSync m1 = new ProjectSync(s1, h1);
        ProjectSync m2 = new ProjectSync(s2, h2);

        m1.cycle();
        assertEquals(ProjectSync.State.OK, m1.status().state(), m1.status().text());
        m2.cycle();
        assertEquals(ProjectSync.State.OK, m2.status().state(), m2.status().text());
        m1.cycle();

        ProjectData d1 = m1.data();
        assertEquals(AccStatus.DONE, row(d1, "/api/users/{id}").cell("B").status, "B's result reached the PIC");
        assertEquals(AccStatus.DENIED, row(d1, "/api/admin/stats").cell("B").status);
        ProjectData d2 = m2.data();
        assertEquals(AccStatus.DONE, row(d2, "/api/admin/stats").cell("A").status, "A's result reached the member");
        assertEquals(ProjectConfig.Role.PIC, s2.config().roleOf("Hậu"), "project settings came from the PIC");
        assertEquals(1, d2.allQa().size(), "the PIC's Q&A is visible to the member");
        assertTrue(Files.isRegularFile(s1.mirrorFile()) && Files.isRegularFile(s2.mirrorFile()), "each person's own Excel copy");
        assertFalse(s1.snapshots().isEmpty(), "hourly snapshot");

        // the human sheets were drawn
        List<List<Object>> sum = sheet("Tổng hợp");
        assertTrue(sum.toString().contains("Denied (Bình) 403"), sum.toString());
        List<List<Object>> qa = sheet("Q&A");
        assertTrue(qa.toString().contains("HYPERLINK(\"https://drive.google.com/file/d/"), qa.toString());
        // the member's Excel copy has the PIC's screenshot (downloaded from the team folder)
        List<themythofcrawl.excel.Xlsx.InPicture> pics = themythofcrawl.excel.Xlsx.readPictures(s2.mirrorFile());
        assertTrue(pics.stream().anyMatch(p -> p.sheet().equals("Q&A")), "teammate's screenshot in my Excel");

        // a client answers in the sheet; someone sets OOS by hand
        int ansCol = qa.get(0).indexOf(ProjectWorkbook.ANSWER_HEADER);
        post("/__edit", Json.write(Map.of("sheet", "Q&A", "row", 2, "col", ansCol + 1, "value", "Đúng thiết kế, B được xem")));
        int bCol = -1;
        for (int i = 0; i < sum.get(0).size(); i++) {
            if (String.valueOf(sum.get(0).get(i)).startsWith("B ·")) {
                bCol = i;
            }
        }
        int ordersRow = -1;
        for (int i = 0; i < sum.size(); i++) {
            if (sum.get(i).contains("/api/orders")) {
                ordersRow = i + 1;
            }
        }
        assertTrue(bCol > 0 && ordersRow > 0, sum.get(0).toString());
        post("/__edit", Json.write(Map.of("sheet", "Tổng hợp", "row", ordersRow, "col", bCol + 1, "value", "OOS (B)")));
        m1.cycle();
        m2.cycle();
        assertEquals(List.of(q.id() + "=Đúng thiết kế, B được xem"), h1.answers, "the answer goes to the Q&A owner");
        assertTrue(h2.answers.isEmpty());
        ProjectData.Cell oos = row(m2.data(), "/api/orders").cell("B");
        assertEquals(AccStatus.OOS, oos.status);
        assertTrue(oos.manual);
        assertEquals("Google Sheet", oos.manualVia);

        // two people set different values on the same cell after both saw the same version -> conflict for the PIC
        String rid = row(m1.data(), "/api/orders").id;
        s1.mark(rid, "A", AccStatus.DONE, "", "Hậu", "JCrawl");
        s2.mark(rid, "A", AccStatus.DENIED, "", "Bình", "JCrawl");
        m1.cycle();
        m2.cycle();
        m1.cycle();
        assertFalse(m1.data().conflicts().isEmpty(), "conflict recorded");
        assertEquals(m1.data().rows().size(), m2.data().rows().size());

        // lost sheet: rebuild from a person's copy
        List<SyncRecord> before = new ArrayList<>(s1.records().values());
        assertTrue(m1.rebuildSheet() >= before.size());
        m1.close();
        m2.close();
    }

    /** V_11.5: bugs / tags / role results always; request / response + tree only when the PIC turns it on; client images. */
    @Test
    void detailsBugsTagsAndClientImages(@TempDir Path dir) throws Exception {
        startHub(dir);
        Workspaces w1 = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("m1/x.jar").toString());
        w1.setRoot(dir.resolve("m1"));
        Engine a = V110ProjectTest.engine();
        FileStorage fa = w1.start("p", "admin");
        a.open(fa);
        a.setTargets(excel());
        a.setDestination("Users");
        ApiGroup users = V110ProjectTest.cap(a, "GET", "/api/users/15", 200);
        a.putBug(users, themythofcrawl.model.BugMark.create(themythofcrawl.model.BugMark.Type.IDOR, themythofcrawl.model.BugMark.Severity.HIGH,
                themythofcrawl.model.BugMark.Status.CONFIRMED, "B", "xem được user khác", "Hậu"));
        QaItem q = QaItem.create(QaItem.Kind.QA, "Đúng thiết kế?", List.of(), "A", "Hậu");
        a.putQa(users, q);
        a.flush();
        a.close();
        Workspaces w2 = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("m2/x.jar").toString());
        w2.setRoot(dir.resolve("m2"));
        Engine b = V110ProjectTest.engine();
        FileStorage fb = w2.start("p", "staff");
        Workspaces.setMeta(fb.dir(), "letter", "B");
        b.open(fb);
        b.setTargets(excel());
        V110ProjectTest.cap(b, "GET", "/api/users/99", 200);
        b.flush();
        b.close();
        ProjectStore s1 = store(fa.dir(), "Hậu");
        s1.config().putMember(new ProjectConfig.Member("Hậu", ProjectConfig.Role.PIC, List.of("A"), ""));
        s1.config().touch("Hậu");
        ProjectStore s2 = store(fb.dir(), "Bình");
        TestHost h1 = new TestHost(fa.dir());
        TestHost h2 = new TestHost(fb.dir());
        ProjectSync m1 = new ProjectSync(s1, h1);
        ProjectSync m2 = new ProjectSync(s2, h2);
        m1.cycle();
        m2.cycle();
        m1.cycle();
        // always: bug marks reach the teammate; no api records while details are off
        ProjectData.Cell ca = row(m2.data(), "/api/users/{id}").cell("A");
        assertTrue(ca.bugs.stream().anyMatch(x -> x.startsWith("Dữ liệu người khác")), ca.bugs.toString());
        assertTrue(ca.tags.contains(themythofcrawl.model.ApiTagCatalog.TAG_BUG), ca.tags.toString());
        assertEquals("Done (Hậu) · Q&A", ca.text("A"));
        assertTrue(s2.records().values().stream().noneMatch(r -> SyncRecord.API.equals(r.type())), "details off: nothing more is sent");

        // the PIC turns details on: request / response (masked) + tree reach the member
        s1.config().shareDetails = true;
        s1.config().touch("Hậu");
        m1.cycle();
        m2.cycle();
        assertTrue(s2.config().shareDetails, "the switch comes from the PIC");
        m2.cycle();
        m1.cycle();
        m2.cycle();
        SyncRecord api = s2.records().values().stream().filter(r -> SyncRecord.API.equals(r.type()) && r.owner().equals("Hậu")).findFirst()
                .orElseThrow();
        assertEquals("Users", api.str("branch"));
        assertFalse(api.str("file").isEmpty(), api.toString());
        java.util.Map<String, Object> det = m2.detail(api.str("file"));
        String req = themythofcrawl.core.Json.str(det, "request", "");
        assertTrue(req.startsWith("GET /api/users/15"), req);
        assertFalse(req.contains("Bearer T\r"), "token masked: " + req);
        assertTrue(req.contains("[đã che]"), req);
        assertTrue(s1.records().values().stream().anyMatch(r -> SyncRecord.API.equals(r.type()) && r.owner().equals("Bình")));

        // a client pastes a screenshot next to Hậu's question in a round Bình sent: it reaches Hậu's Q&A
        ClientRound.Change img = new ClientRound.Change(ClientRound.Kind.IMAGE, "Q&A", q.id(), "", "", "", "",
                V110ProjectTest.png(40, 30), "png");
        ClientRound.apply(s2, List.of(img), "vong-1", "Bình", (id, bytes) -> false);
        m2.cycle();
        m1.cycle();
        assertEquals(1, h1.images.size(), h1.images.toString());
        assertTrue(h1.images.get(0).startsWith(q.id() + ":"));
        assertTrue(h2.images.isEmpty());
        m1.close();
        m2.close();
    }

    static String jwt(String sub) {
        java.util.Base64.Encoder e = java.util.Base64.getUrlEncoder().withoutPadding();
        return "eyJhbGciOiJIUzI1NiJ9." + e.encodeToString(("{\"sub\":\"" + sub + "\",\"exp\":9999999999}").getBytes(StandardCharsets.UTF_8))
                + ".c2lnbmF0dXJl";
    }

    static ApiGroup capAs(Engine e, String method, String path, int status, String sub) {
        String req = method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\nAuthorization: Bearer " + jwt(sub) + "\r\n\r\n";
        return e.process(new Engine.Message(V110ProjectTest.SVC, req.getBytes(StandardCharsets.ISO_8859_1),
                ("HTTP/1.1 " + status + " X\r\n\r\n{}").getBytes(StandardCharsets.ISO_8859_1), "https://shop.test" + path), "Proxy", true,
                e.activeBranch().id());
    }

    record Person(String name, ProjectStore store, ProjectSync sync, Path ws) {
    }

    Person person(Path dir, String name, String letter, String account, String sub, String[][] calls) throws Exception {
        Workspaces w = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve(name + "/x.jar").toString());
        w.setRoot(dir.resolve(name));
        Engine e = V110ProjectTest.engine();
        FileStorage f = w.start("p", account);
        Workspaces.setMeta(f.dir(), "letter", letter);
        Workspaces.setMeta(f.dir(), "account", account);
        e.open(f);
        e.setTargets(excel());
        for (String[] c : calls) {
            capAs(e, c[0], c[1], Integer.parseInt(c[2]), sub);
        }
        e.flush();
        e.close();
        ProjectStore st = store(f.dir(), name);
        return new Person(name, st, new ProjectSync(st, new TestHost(f.dir())), f.dir());
    }

    /** V_11.5: web accounts are a shared list; same login = one column; letter clashes fixed; split; per-person stats. */
    @Test
    void webAccountsAreSharedAndMerged(@TempDir Path dir) throws Exception {
        startHub(dir);
        Person hau = person(dir, "hau", "A", "system", "u1", new String[][] {{"GET", "/api/users/15", "200"}});
        hau.store().config().putMember(new ProjectConfig.Member("hau", ProjectConfig.Role.PIC, List.of("A"), ""));
        hau.store().config().touch("hau");
        Person an = person(dir, "an", "A", "system", "u1", new String[][] {{"GET", "/api/users/99", "200"}, {"GET", "/api/admin/stats", "403"}});
        Person binh = person(dir, "binh", "B", "sys-tem", "u1", new String[][] {{"GET", "/api/orders", "200"}});
        Person chi = person(dir, "chi", "C", "guest", "u2", new String[][] {{"GET", "/api/users/7", "403"}});
        Person dung = person(dir, "dung", "C", "staff", "u3", new String[][] {{"GET", "/api/users/8", "200"}});
        List<Person> all = List.of(hau, an, binh, chi, dung);
        for (int round = 0; round < 4; round++) {
            for (Person p : all) {
                p.sync().cycle();
                assertEquals(ProjectSync.State.OK, p.sync().status().state(), p.name() + ": " + p.sync().status().text());
            }
        }
        ProjectData d = hau.sync().data();
        ProjectConfig cfg = hau.store().config();
        // same login (u1): B "sys-tem" merged into A "system" automatically
        assertEquals("A", cfg.resolve("B"), cfg.accounts.toString());
        assertFalse(d.letters().contains("B"), d.letters().toString());
        ProjectData.Row users = row(d, "/api/users/{id}");
        String a = users.cell("A").text("A");
        assertTrue(a.startsWith("Done (") && a.contains("hau") && a.contains("an"), a);
        assertEquals("Denied (an) 403", row(d, "/api/admin/stats").cell("A").text("A"));
        assertEquals("Done (binh)", row(d, "/api/orders").cell("A").text("A"), "bình's results show in the system column: "
                + row(d, "/api/orders").cells.keySet() + " " + hau.store().records().keySet().stream().filter(k -> k.contains("R4")).toList());
        // letter clash: chi and dung both took C for different logins -> one of them moved to another letter
        List<String> names = new java.util.ArrayList<>();
        for (String l : d.letters()) {
            names.add(cfg.account(l).name());
        }
        assertTrue(names.contains("guest") && names.contains("staff"), names.toString());
        assertEquals(3, d.letters().size(), d.letters() + " " + names);
        // every machine shows the same columns
        for (Person p : all) {
            assertEquals(d.letters(), p.sync().data().letters(), p.name());
        }
        // per-person stats
        ProjectData.PersonStats ps = d.people().stream().filter(x -> x.person().equals("an")).findFirst().orElseThrow();
        assertEquals(2, ps.apis());
        assertEquals(1, ps.denied());
        assertTrue(d.filter("person:binh").stream().anyMatch(r -> r.path.equals("/api/orders")));
        // split on purpose: B gets its own column back and is not merged again automatically
        ProjectConfig.Account b = cfg.account("B");
        hau.store().putAccount(b.withMerged("", ""), "hau", java.util.Map.of("no_auto", List.of("A")));
        for (int round = 0; round < 2; round++) {
            for (Person p : all) {
                p.sync().cycle();
            }
        }
        assertTrue(hau.sync().data().letters().contains("B"));
        assertTrue(an.sync().data().letters().contains("B"), "the split reached everyone");
        assertEquals("Done (binh)", row(an.sync().data(), "/api/orders").cell("B").text("B"), an.store().records().values().stream()
                .filter(r -> r.id().contains("R4") || r.id().startsWith("acct:B")).map(r -> r.id() + "=" + r.data() + " del=" + r.deleted()).toList()
                .toString());
        for (Person p : all) {
            p.sync().close();
        }
    }

    /** V_11.6: a person renames themself on one machine; every machine shows the new name; the PIC sees it in the team log. */
    @Test
    void renamePatternsAndTeamLog(@TempDir Path dir) throws Exception {
        startHub(dir);
        Person hau = person(dir, "hau", "A", "system", "u1", new String[][] {{"GET", "/api/users/15", "200"}});
        hau.store().config().putMember(new ProjectConfig.Member("hau", ProjectConfig.Role.PIC, List.of("A"), ""));
        hau.store().config().putMember(new ProjectConfig.Member("an", ProjectConfig.Role.MEMBER, List.of("A"), ""));
        hau.store().config().touch("hau");
        Person an = person(dir, "an", "A", "system", "u1", new String[][] {{"GET", "/api/admin/stats", "403"}});
        List<String> hauPatterns = new CopyOnWriteArrayList<>();
        List<String> anPatterns = new CopyOnWriteArrayList<>(List.of("GET /api/u/{id}/orders"));
        ProjectSync hs = new ProjectSync(hau.store(), new PatternHost(hau.ws(), hauPatterns));
        ProjectSync as = new ProjectSync(an.store(), new PatternHost(an.ws(), anPatterns));
        for (int round = 0; round < 3; round++) {
            hs.cycle();
            as.cycle();
        }
        assertEquals("Denied (an) 403", row(hs.data(), "/api/admin/stats").cell("A").text("A"));
        assertTrue(hauPatterns.contains("GET /api/u/{id}/orders"), "an's pattern reached hau: " + hauPatterns);

        // an renames themself
        ProjectConfig ac = an.store().config();
        assertTrue(ac.canRename("an", "an"));
        assertFalse(ac.canRename("an", "hau"), "a member only renames themself");
        an.store().putLocal(SyncRecord.of(SyncRecord.RENAME + ":an", "an", "", Map.of("from", "an", "to", "An Nguyễn"), "an"));
        ac.me = "An Nguyễn";
        // hau removes the pattern
        hauPatterns.clear();
        for (int round = 0; round < 3; round++) {
            hs.cycle();
            as.cycle();
        }
        assertEquals("Denied (An Nguyễn) 403", row(hs.data(), "/api/admin/stats").cell("A").text("A"), "the PIC sees the new name");
        assertEquals("Denied (An Nguyễn) 403", row(as.data(), "/api/admin/stats").cell("A").text("A"));
        assertEquals(ProjectConfig.Role.MEMBER, hau.store().config().roleOf("An Nguyễn"), "same member after the rename");
        assertTrue(hs.data().people().stream().anyMatch(x -> x.person().equals("An Nguyễn")));
        assertFalse(hs.data().people().stream().anyMatch(x -> x.person().equals("an")), "no ghost of the old name");
        assertFalse(anPatterns.contains("GET /api/u/{id}/orders"), "the removal reached an: " + anPatterns);

        List<TeamLog.Entry> log = TeamLog.of(hau.store().records(), hau.store().config());
        assertTrue(log.stream().anyMatch(e -> e.kind() == TeamLog.Kind.RENAME && e.text().contains("An Nguyễn")), log.toString());
        assertTrue(log.stream().anyMatch(e -> e.kind() == TeamLog.Kind.PATTERN && e.text().startsWith("bỏ mẫu") && e.by().equals("hau")), log.toString());
        assertTrue(log.stream().anyMatch(e -> e.kind() == TeamLog.Kind.ACCOUNT && e.text().contains("system")), log.toString());
        assertFalse(TeamLog.unseen(log, 0, "hau", hau.store().config()).isEmpty());
        assertTrue(TeamLog.unseen(log, Long.MAX_VALUE, "hau", hau.store().config()).isEmpty());
        hau.store().config().renameByPicOnly = true;
        assertFalse(hau.store().config().canRename("An Nguyễn", "An Nguyễn"), "PIC locked names");
        assertTrue(hau.store().config().canRename("hau", "An Nguyễn"));
        hs.close();
        as.close();
    }

    static final class PatternHost implements ProjectSync.Host {
        final Path ws;
        final List<String> patterns;

        PatternHost(Path ws, List<String> patterns) {
            this.ws = ws;
            this.patterns = patterns;
        }

        @Override public Path workspaceDir() { return ws; }
        @Override public void flush() { }
        @Override public boolean applyAnswer(String qaId, QaItem.Msg msg) { return false; }
        @Override public List<String> patterns() { return new ArrayList<>(patterns); }
        @Override public void patternsChanged(java.util.Set<String> add, java.util.Set<String> remove) {
            patterns.addAll(add);
            patterns.removeAll(remove);
        }
    }
}
