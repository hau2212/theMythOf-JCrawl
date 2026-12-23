package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import javax.swing.AbstractButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Bridge;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.SelfCheck;
import themythofcrawl.core.SelfCheck.Facts;
import themythofcrawl.core.SelfCheck.Item;
import themythofcrawl.core.SelfCheck.Level;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;
import themythofcrawl.model.Service;
import themythofcrawl.store.Workspaces;

/**
 * V_16.12 "Tự kiểm tra": each rule gives the right status and a way to fix it, the facts come from the live engine
 * (scope, disk, roles), no token ever reaches the result, and the window opens from Cài đặt and Ctrl+K.
 * Synthetic data only.
 */
class V1612SelfCheckTest {

    private static Facts good() {
        return new Facts("Burp Suite Professional 2026.7.1", "16.12-beta", "/w/p", true, true, false, false,
                2, List.of(), true, "Chặn hỏi trước: POST", 0, 10, 3, 2, List.of(), true, "123", true, 0);
    }

    private static Item item(List<Item> items, String area) {
        return items.stream().filter(i -> i.area().equals(area)).findFirst().orElseThrow();
    }

    @Test
    void healthySetupIsAllOk() {
        List<Item> items = SelfCheck.run(good());
        assertEquals(9, items.size());
        assertEquals(Level.OK, SelfCheck.worst(items), SelfCheck.report(items));
        assertEquals("Đạt 9, Cần xem 0, Lỗi 0", SelfCheck.summary(items));
        assertTrue(item(items, SelfCheck.BURP).message().contains("Burp Suite Professional 2026.7.1"));
        assertTrue(item(items, SelfCheck.ROUTE).fix().contains("tìm path của nó trong Logger++"), "OK lines still say how to prove it");
    }

    @Test
    void eachProblemHasItsStatusAndAFix() {
        Facts g = good();
        List<Item> outside = SelfCheck.run(new Facts(null, "x", "/w", true, true, false, false, 0, List.of(), false, "", 0, 10,
                0, 0, List.of(), false, "", false, 0));
        assertEquals(Level.WARN, item(outside, SelfCheck.BURP).level());
        assertEquals(Level.WARN, item(outside, SelfCheck.ROLES).level(), "no roles");
        assertEquals(Level.OK, item(outside, SelfCheck.TRACKING).level(), "tracking server is optional");

        List<Item> memory = SelfCheck.run(new Facts("b", "x", null, false, false, true, false, 0, List.of(), false, "", 0, 10,
                2, 0, List.of(), true, "77", false, 8765));
        assertEquals(Level.WARN, item(memory, SelfCheck.STORAGE).level());
        assertEquals(Level.WARN, item(memory, SelfCheck.CAPTURE).level());
        assertEquals(Level.WARN, item(memory, SelfCheck.ROUTE).level());
        assertTrue(item(memory, SelfCheck.ROUTE).message().contains("Gửi riêng"));
        assertEquals(Level.WARN, item(memory, SelfCheck.ROLES).level(), "roles but none on");
        assertEquals(Level.WARN, item(memory, SelfCheck.TRACKING).level(), "round without a token");
        assertTrue(item(memory, SelfCheck.WEB).message().contains("127.0.0.1:8765"));

        List<Item> bad = SelfCheck.run(new Facts("b", "x", "/ro", false, true, false, true, 5,
                List.of("https://a.test", "https://b.test", "https://c.test", "https://d.test"), true, "s", 2, 7,
                2, 2, List.of("admin"), true, "9", true, 0));
        assertEquals(Level.ERROR, item(bad, SelfCheck.STORAGE).level());
        assertEquals(Level.WARN, item(bad, SelfCheck.ROUTE).level());
        assertTrue(item(bad, SelfCheck.ROUTE).message().contains("Proxy"));
        Item scope = item(bad, SelfCheck.SCOPE);
        assertEquals(Level.WARN, scope.level());
        assertTrue(scope.message().startsWith("4/5 host"), scope.message());
        assertTrue(scope.message().contains("https://c.test") && !scope.message().contains("https://d.test")
                && scope.message().contains("1 host khác"), "three names, then a count");
        assertTrue(scope.fix().contains("In scope items only"));
        Item gate = item(bad, SelfCheck.GATE);
        assertEquals(Level.WARN, gate.level());
        assertTrue(gate.message().contains("2 request") && gate.message().contains("7 phút"));
        assertEquals(Level.ERROR, item(bad, SelfCheck.ROLES).level());
        assertTrue(item(bad, SelfCheck.ROLES).message().contains("admin"));
        assertEquals(Level.ERROR, SelfCheck.worst(bad));
        for (Item i : bad) {
            if (i.level() != Level.OK) {
                assertFalse(i.fix().isBlank(), "every problem says how to fix it: " + i.area());
            }
        }
        String report = SelfCheck.report(bad);
        assertTrue(report.startsWith("JCrawl tự kiểm tra: Đạt"));
        assertTrue(report.contains("[Lỗi] " + SelfCheck.STORAGE));
        assertNotNull(g);
    }

    private static String expiredJwt() {
        Base64.Encoder b = Base64.getUrlEncoder().withoutPadding();
        return b.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + b.encodeToString("{\"sub\":\"u1\",\"exp\":1000000000}".getBytes(StandardCharsets.UTF_8)) + ".sig";
    }

    @Test
    void factsComeFromTheEngineAndNoTokenLeaks(@TempDir java.nio.file.Path dir) throws Exception {
        Bridge scoped = new Bridge() {
            @Override
            public boolean inScope(String url) {
                return url != null && url.startsWith("https://api.example.test");
            }

            @Override
            public Sent send(Service s, byte[] request) {
                return new Sent(null, 0, "không gửi trong test");
            }

            @Override
            public void toRepeater(Service s, byte[] request, String tabName) {
            }

            @Override
            public void out(String line) {
            }

            @Override
            public void err(String line) {
            }
        };
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        Engine e = new Engine(scoped, prefs, null);
        e.open(ws.start("p", "Project"));
        e.config().inScopeOnly = false;   // capture outside Burp's scope too, so one host is out of scope
        e.setDestination("Toppage > users");
        e.process(UiSmokeTest.msg("GET", "/api/v1/users/1"), "Proxy", true, e.activeBranch().id());
        Service other = new Service("other.example.test", 8443, true);
        byte[] req = "GET /api/v2/items HTTP/1.1\r\nHost: other.example.test:8443\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1);
        e.process(new Engine.Message(other, req, "HTTP/1.1 200 OK\r\n\r\n{}".getBytes(StandardCharsets.ISO_8859_1),
                "https://other.example.test:8443/api/v2/items"), "Proxy", true, e.activeBranch().id());
        String jwt = expiredJwt();
        e.roles().setAll(List.of(new Role("admin", true, List.of(new HeaderRule("Authorization", "Bearer " + jwt, RuleMode.REPLACE))),
                new Role("user", false, List.of(new HeaderRule("Authorization", "Bearer " + jwt, RuleMode.REPLACE)))));
        Workspaces wsf = ws;
        SelfCheckDialog.Snapshot[] snap = new SelfCheckDialog.Snapshot[1];
        SwingUtilities.invokeAndWait(() -> {
            MainPanel ui = new MainPanel(e, wsf, new UiSmokeTest.HeadlessHost(), "p");
            try {
                snap[0] = SelfCheckDialog.snapshot(ui);

                AbstractButton btn = find(ui.settings.panel, "Tự kiểm tra");
                assertNotNull(btn, "Cài đặt has a Tự kiểm tra button");
                assertTrue(Commands.all(ui).stream().anyMatch(c -> c.title().equals("Tự kiểm tra")), "Ctrl+K command");

                JPanel list = new JPanel();
                SelfCheckDialog.fill(list, SelfCheck.run(good()));
                assertEquals(9, list.getComponentCount(), "one row per line");
            } finally {
                ui.dispose();
            }
        });
        SelfCheckDialog.Snapshot s = snap[0];
        assertNull(s.burpVersion(), "the headless host is not Burp");
        assertEquals(List.of("https://api.example.test", "https://other.example.test:8443"), s.origins());
        assertEquals(List.of("admin"), s.rolesExpired(), "only enabled roles with an expired JWT");
        assertEquals(2, s.rolesTotal());
        assertEquals(1, s.rolesEnabled());

        Facts f = SelfCheckDialog.finish(s, e);
        assertEquals(List.of("https://other.example.test:8443"), f.hostsOutOfScope());
        assertTrue(f.workspaceWritable(), "temp workspace folder takes writes");
        List<Item> items = SelfCheck.run(f);
        assertEquals(Level.WARN, item(items, SelfCheck.SCOPE).level());
        assertEquals(Level.ERROR, item(items, SelfCheck.ROLES).level());
        String report = SelfCheck.report(items);
        assertFalse(report.contains("eyJ"), "no token in the result");
        assertFalse(report.contains(jwt.substring(0, 20)));
        try (var files = java.nio.file.Files.walk(dir)) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().startsWith(".jcrawl-selfcheck-")),
                    "the write test leaves no file behind");
        }
        assertFalse(SelfCheckDialog.writable(dir.resolve("missing")), "a missing folder is not writable");
        e.close();
    }

    private static AbstractButton find(java.awt.Component c, String text) {
        if (c instanceof AbstractButton b && text.equals(b.getText())) {
            return b;
        }
        if (c instanceof java.awt.Container k) {
            for (java.awt.Component ch : k.getComponents()) {
                AbstractButton r = find(ch, text);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    @Test
    void factsHoldNoSecretField() {
        for (var rc : Facts.class.getRecordComponents()) {
            String n = rc.getName().toLowerCase(java.util.Locale.ROOT);
            assertFalse((n.contains("token") || n.contains("secret") || n.contains("password")) && rc.getType() == String.class,
                    "facts never carry a secret value: " + rc.getName());
        }
        assertNotNull(JTextArea.class);
    }
}
