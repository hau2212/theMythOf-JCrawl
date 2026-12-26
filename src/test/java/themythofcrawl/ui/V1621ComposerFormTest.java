package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Bridge;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.ActionEngine.ActionMode;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.Service;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.store.Workspaces;

/** V_16.21 "Soạn request": what is typed goes out as it stands, no answer writes over it, and what is kept can be taken back. */
@ExtendWith(NoHiddenErrors.class)
class V1621ComposerFormTest {
    /** Answers with what it is asked: the path decides the status. */
    static final class Site implements Bridge {
        final List<byte[]> got = new CopyOnWriteArrayList<>();
        final List<Service> where = new CopyOnWriteArrayList<>();
        final List<String> tabs = new CopyOnWriteArrayList<>();
        volatile Function<String, String> answer = q -> "{\"ok\":\"" + Text.requestLine(q.getBytes(StandardCharsets.UTF_8))[1] + "\"}";
        volatile int status = 200;
        volatile boolean dead, out;
        volatile Runnable before = () -> { };

        @Override
        public Sent send(Service s, byte[] request) {
            before.run();
            got.add(request);
            where.add(s);
            return dead ? new Sent(null, 7, "Connection refused") : new Sent(resp(status, answer.apply(new String(request, StandardCharsets.UTF_8))), 12, null);
        }

        @Override
        public void toRepeater(Service s, byte[] request, String caption) {
            tabs.add(caption + "\n" + new String(request, StandardCharsets.UTF_8));
        }

        @Override
        public boolean inScope(String url) {
            return !out;
        }

        @Override
        public void out(String line) {
        }

        @Override
        public void err(String line) {
        }
    }

    static byte[] resp(int status, String body) {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        byte[] h = ("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1);
        byte[] out = Arrays.copyOf(h, h.length + b.length);
        System.arraycopy(b, 0, out, h.length, b.length);
        return out;
    }

    static byte[] utf(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    /** Viewers as Burp's: typed text comes back only when it was changed. */
    static final class Editors implements UiHost {
        final UiHost rest = new UiSmokeTest.HeadlessHost();

        static final class Editor implements Viewer {
            final Component c = new javax.swing.JPanel();
            byte[] shown = new byte[0], typed;
            Service at;

            @Override
            public Component component() {
                return c;
            }

            @Override
            public void show(Service s, byte[] m) {
                at = s;
                shown = m == null ? new byte[0] : m;
                typed = null;
            }

            @Override
            public byte[] edited() {
                return typed;
            }
        }

        final List<Editor> made = new ArrayList<>();

        @Override
        public Viewer requestViewer(boolean editable) {
            made.add(new Editor());
            return made.get(made.size() - 1);
        }

        @Override
        public Viewer responseViewer() {
            return requestViewer(false);
        }

        @Override
        public void applyTheme(Component c) {
        }

        @Override
        public String projectName() {
            return "x";
        }
    }

    static final class World implements AutoCloseable {
        final Site site = new Site();
        final Engine e = new Engine(site, Prefs.memory(), RoleRules.INSTANCE);
        final Editors host = new Editors();
        final MainPanel ui;
        ComposerForm c;
        Editors.Editor req, resp, was;

        World(Path dir) throws Exception {
            e.open(new themythofcrawl.app.MemoryStorage());
            themythofcrawl.core.Config k = e.config().copy();
            k.captureEnabled = true;
            k.autoSend = false;
            k.confirmNewApis = false;
            k.sendProfile = themythofcrawl.core.Config.SendProfile.CUSTOM;
            k.sendDelayMs = 0;
            k.sendJitterPct = 0;
            e.applyConfig(k);
            e.roles().setAll(List.of(role("Admin", true), role("NhanVien", true), role("Khach", false)));
            e.saveRoles();
            Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
            ws.setRoot(dir);
            MainPanel[] p = {null};
            act(() -> p[0] = new MainPanel(e, ws, host, "soan"));
            ui = p[0];
        }

        static Role role(String name, boolean on) {
            return new Role(name, on, List.of(HeaderRule.of("Authorization", "Bearer " + name, "REPLACE")));
        }

        static byte[] put(String path, String body) {
            return utf("PUT " + path + " HTTP/1.1\r\nHost: app.example.com\r\nAuthorization: Bearer CRAWL\r\nContent-Type: application/json\r\nContent-Length: " + utf(body).length + "\r\n\r\n" + body);
        }

        ApiGroup api(String path, String body, int status, String answer) {
            return e.process(new Engine.Message(new Service("app.example.com", 443, true), put(path, body), answer == null ? null : resp(status, answer), "https://app.example.com" + path), "Proxy", true, e.activeBranch().id());
        }

        ComposerForm open(ApiGroup g, RoleResult r) throws Exception {
            act(() -> {
                int n = host.made.size();
                c = new ComposerForm(ui, g, r);
                req = host.made.get(n);
                resp = host.made.get(n + 1);
                was = host.made.get(n + 2);
            });
            return c;
        }

        void type(String s) {
            req.typed = utf(s);
        }

        /** Sends and waits for every answer. */
        void send() throws Exception {
            act(c.go::doClick);
            idle();
        }

        void idle() throws Exception {
            for (long end = System.currentTimeMillis() + 10_000; System.currentTimeMillis() < end; Thread.sleep(2)) {
                if (Thread.getAllStackTraces().keySet().stream().noneMatch(t -> t.getName().equals("JCrawl-dialog-composer"))) {
                    break;
                }
            }
            act(() -> { });
            act(() -> { });
        }

        void act(Runnable r) throws Exception {
            FakeTracking.edt(r::run);
        }

        <T> T get(Supplier<T> s) throws Exception {
            List<T> l = new ArrayList<>();
            act(() -> l.add(s.get()));
            return l.get(0);
        }

        RoleResult row(ApiGroup g, String role) {
            return g.results().stream().filter(r -> r.roleKey().equals(role)).findFirst().orElseThrow();
        }

        void item(ClusterMenu m, String text) throws Exception {
            javax.swing.JMenuItem i = Arrays.stream(m.menu().getComponents()).filter(javax.swing.JMenuItem.class::isInstance).map(javax.swing.JMenuItem.class::cast)
                    .filter(x -> text.equals(x.getText())).findFirst().orElseThrow(() -> new AssertionError(text + " not in " + V1615MenuTest.words(m.menu())));
            assertTrue(i.isEnabled(), text);
            act(() -> i.doClick(0));
        }

        @Override
        public void close() throws Exception {
            act(ui::dispose);
            e.close();
        }
    }

    private static String text(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    @Test
    void whatIsTypedGoesOutAndNothingReachesTheApi(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/ho-so", "{\"ten\":\"An\"}", 200, "{\"cu\":1}");
            w.open(g, null);
            assertEquals("https://app.example.com", w.c.address.getText());
            assertEquals("Lưu vào API " + g.gid(), w.c.save.getText());
            assertEquals("Gửi", w.c.go.getText());
            assertEquals(1, w.c.list().size(), "what the API has now");
            assertTrue(text(w.resp.shown).contains("{\"cu\":1}"));
            w.type("PUT /api/ho-so HTTP/1.1\nHost: app.example.com\nContent-Length: 1\n\n{\"ten\":\"Nguyễn Ánh\"}");
            byte[] typed = w.req.typed;
            w.send();
            assertEquals("PUT /api/ho-so HTTP/1.1\r\nHost: app.example.com\r\nContent-Length: 23\r\n\r\n{\"ten\":\"Nguyễn Ánh\"}", text(w.site.got.get(0)));
            assertArrayEquals(typed, w.req.typed, "the editor is left alone");
            assertTrue(text(w.resp.shown).contains("{\"ok\":\"/api/ho-so\"}"), text(w.resp.shown));
            assertTrue(w.c.got.getText().startsWith("200, "), w.c.got.getText());
            assertEquals("{\"cu\":1}", text(Blob.bytesOf(g.origResponse())).replaceAll("(?s).*\r\n\r\n", ""));
            assertTrue(text(Blob.bytesOf(g.origRequest())).contains("\"An\""));
            assertFalse(g.originalEdited());
            w.act(() -> w.c.part.setSelectedIndex(1, true));
            assertArrayEquals(w.site.got.get(0), w.was.shown, "the request that really went out");
        }
    }

    @Test
    void savedWithTheAnswerThatBelongsToItAndTakenBack(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/gio-hang", "{\"sl\":1}", 200, "{\"cu\":1}");
            byte[] req = Blob.bytesOf(g.origRequest()), resp = Blob.bytesOf(g.origResponse());
            w.open(g, null);
            byte[] now = World.put("/api/gio-hang-moi", "{\"sl\":2}");
            w.req.typed = now;
            w.site.status = 201;
            w.send();
            w.act(w.c.save::doClick);
            assertArrayEquals(now, Blob.bytesOf(g.origRequest()));
            assertEquals("/api/gio-hang-moi", g.path());
            assertEquals(201, g.origStatus());
            assertTrue(w.c.said().contains("kèm response 201"), w.c.said());
            assertTrue(g.versions().stream().anyMatch(v -> v.exchange().status() == 200), "the old answer is in Bản cũ");
            assertFalse(w.c.changed() && w.req.edited() != null, "what stands there is what is kept");

            w.act(() -> w.c.action().doClick(0));
            assertArrayEquals(req, Blob.bytesOf(g.origRequest()));
            assertArrayEquals(resp, Blob.bytesOf(g.origResponse()));
            assertEquals("/api/gio-hang", g.path());
            assertEquals(200, g.origStatus());
            assertFalse(g.originalEdited(), "as captured again");
            assertArrayEquals(req, Blob.bytesOf(g.exchange().request()));
            assertEquals(1, g.versions().size(), "only the answer of the save went to Bản cũ");
            assertEquals(201, g.versions().get(0).exchange().status());
        }
    }

    @Test
    void anAnswerToSomethingElseIsNotKeptWithIt(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/a", "{\"x\":1}", 200, "{\"cu\":1}");
            byte[] first = Blob.bytesOf(g.origRequest()), old = Blob.bytesOf(g.origResponse());
            w.open(g, null);
            w.req.typed = World.put("/api/a", "{\"x\":2}");
            w.site.status = 500;
            w.send();
            w.req.typed = World.put("/api/a", "{\"x\":3}");                 // typed on after the answer
            w.act(w.c.save::doClick);
            assertTrue(text(Blob.bytesOf(g.origRequest())).contains("\"x\":3"));
            assertArrayEquals(old, Blob.bytesOf(g.origResponse()), "a 500 to another request never takes the place of the 200");
            assertEquals(200, g.origStatus());
            assertArrayEquals(first, Blob.bytesOf(g.exchange().request()), "the 200 keeps the request it came from");
            assertTrue(w.c.said().contains("Response cũ vẫn giữ"), w.c.said());
            w.act(() -> w.c.action().doClick(0));
            assertArrayEquals(first, Blob.bytesOf(g.origRequest()));
            assertFalse(g.originalEdited());

            w.act(() -> w.c.by(Set.of("Admin")));                              // sent with another login: other bytes
            w.site.status = 200;
            w.req.typed = World.put("/api/a", "{\"x\":4}");
            w.send();
            w.act(w.c.save::doClick);
            assertArrayEquals(old, Blob.bytesOf(g.origResponse()));
        }
    }

    @Test
    void aRequestOfOneRole(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/b", "{\"x\":1}", 200, "{\"cu\":1}");
            RoleResult r = w.row(g, "Admin");
            w.act(() -> w.e.replay(g, List.of(r)));
            V70MultiRoleTeamTest.waitSends(w.e);
            for (long end = System.currentTimeMillis() + 5000; r.status() == null && System.currentTimeMillis() < end; Thread.sleep(3)) {
                // on its way
            }
            byte[] had = r.responseBlob().bytes(), crawl = Blob.bytesOf(g.origRequest());
            w.open(g, r);
            assertTrue(text(w.req.shown).contains("Bearer Admin"), "as the role sends it");
            w.req.typed = utf(text(w.req.shown).replace("\"x\":1", "\"x\":9"));
            w.site.status = 403;
            w.site.answer = q -> "{\"cam\":true}";
            w.send();
            w.act(w.c.save::doClick);
            assertTrue(text(r.customRequest().bytes()).contains("\"x\":9"));
            assertEquals(403, r.status());
            assertArrayEquals(crawl, Blob.bytesOf(g.origRequest()), "the crawl account's request is another one");
            assertTrue(g.versions().stream().anyMatch(v -> "Admin".equals(v.row()) && v.exchange().status() == 200), "the role's 200 is not lost");
            w.act(() -> w.c.action().doClick(0));
            assertNull(r.customRequest());
            assertEquals(200, r.status());
            assertArrayEquals(had, r.responseBlob().bytes());
            assertTrue(text(w.e.requestOf(g, r)).contains("\"x\":1"), "built from the crawl account's again");

            w.act(() -> w.c.address.setText("https://other.example.com"));
            w.act(w.c.save::doClick);
            assertNull(r.customRequest());
            assertTrue(w.c.said().startsWith("Vai trò luôn gửi tới địa chỉ của API"), w.c.said());
        }
    }

    @Test
    void severalRolesEachWithItsLogin(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/c", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            w.item(w.c.accounts(), "Mọi vai trò đang bật");
            assertEquals("Gửi 2 request", w.c.go.getText());
            w.send();
            assertEquals(List.of("Admin", "NhanVien"), w.site.got.stream().map(b -> text(b).replaceAll("(?s).*Bearer (\\w+).*", "$1")).toList());
            assertEquals(List.of("Đang lưu", "Admin", "NhanVien"), w.c.list().stream().map(ComposerForm.Sent::by).toList());
            assertEquals("Gửi 2 request", w.c.go.getText(), "ready again");
            w.act(() -> w.c.by(Set.of()));
            assertEquals(Set.of(ComposerForm.TYPED), w.c.by(), "never nobody");
            w.act(() -> w.c.by(Set.of("Khach")));
            w.send();
            assertTrue(text(w.site.got.get(2)).contains("Bearer Khach"), "one that is switched off can be tried here too");
            w.e.roles().setAll(List.of(World.role("Admin", true)));
            w.send();
            assertEquals(3, w.site.got.size());
            assertTrue(w.c.said().contains("không còn nữa"), w.c.said());
        }
    }

    @Test
    void stoppedHalfWay(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/d", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            w.act(() -> w.c.by(Set.of("Admin", "NhanVien", "Khach")));
            w.site.before = () -> w.c.stop();
            w.send();
            assertEquals(1, w.site.got.size());
            assertEquals("Đã dừng, gửi 1/3 request.", w.c.said());
            assertTrue(w.c.go.isEnabled());
            assertFalse(w.c.stop.isVisible());
        }
    }

    @Test
    void anotherAddress(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/e", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            w.act(() -> w.c.address.setText("htp:/sai"));
            assertFalse(w.c.go.isEnabled());
            assertTrue(w.c.said().startsWith("Địa chỉ gửi tới chưa đúng"));
            w.act(() -> w.c.address.setText("http://10.0.0.5:8080"));
            assertTrue(w.c.said().startsWith("Header Host vẫn ghi app.example.com"), w.c.said());
            w.act(() -> w.c.action().doClick(0));
            assertTrue(text(w.c.typed()).contains("\r\nHost: 10.0.0.5:8080\r\n"), text(w.c.typed()));
            w.send();
            assertEquals(new Service("10.0.0.5", 8080, false), w.site.where.get(0));
            assertEquals("tới http://10.0.0.5:8080", w.c.list().get(1).note());
            int before = w.e.groups().size();
            w.act(w.c.fresh::doClick);
            assertEquals(before + 1, w.e.groups().size());
            ApiGroup made = w.e.groups().get(before);
            assertEquals("10.0.0.5", made.service().host());
            assertEquals(200, made.origStatus());
            assertEquals("app.example.com", g.service().host(), "the first one stays");
            assertEquals("Xem API " + made.gid(), w.c.action().getText());
        }
    }

    @Test
    void addresses() {
        Service was = new Service("a.example.com", 443, true);
        assertEquals(was, ComposerForm.address("https://a.example.com", was));
        assertEquals(new Service("b.example.com", 443, true), ComposerForm.address("  b.example.com  ", was));
        assertEquals(new Service("b.example.com", 8443, true), ComposerForm.address("b.example.com:8443/api/x?y=1", was));
        assertEquals(new Service("b.example.com", 80, false), ComposerForm.address("b.example.com:80", was));
        assertEquals(new Service("my_host.local", 443, true), ComposerForm.address("my_host.local", null), "names inside a company");
        assertEquals(new Service("::1", 8080, false), ComposerForm.address("HTTP://[::1]:8080", was));
        assertEquals(new Service("10.0.0.5", 9000, false), ComposerForm.address("10.0.0.5:9000", new Service("x", 80, false)), "without a scheme as it was");
        for (String bad : new String[] {"", " ", "https://", "ftp://a", "a:0", "a:70000", "a:x", "a b", "https://a:443:4", "user@host", "http//a"}) {
            Service s = ComposerForm.address(bad, was);
            assertTrue(s == null || bad.equals("http//a") && s.host().equals("http"), bad + " " + s);
        }
        Service odd = new Service("fe80::1%eth0", 8443, true);
        assertEquals(odd, ComposerForm.address(ComposerForm.words(odd), odd), "one that was not touched is always right");
    }

    @Test
    void requestsThatCannotGoOut(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/f", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            for (String s : new String[] {"", "abc", "{\"a\": 1} x", " \r\n"}) {
                w.type(s);
                w.send();
                w.act(w.c.save::doClick);
                w.act(w.c.fresh::doClick);
                w.act(w.c.repeater::doClick);
                assertTrue(w.c.said().startsWith("Dòng đầu của request") || w.c.said().startsWith("Request đang trống"), s + ": " + w.c.said());
            }
            assertEquals(List.of(), w.site.got);
            assertEquals(1, w.e.groups().size());
            assertFalse(g.originalEdited());
            w.site.dead = true;
            w.type("GET /x HTTP/1.1\r\nHost: a\r\n\r\n");
            w.send();
            assertEquals("Lỗi: Connection refused", w.c.got.getText());
            assertNull(w.c.list().get(1).status());
        }
    }

    /** Chunked bodies, bare line feeds: somebody who tests with broken headers must be able to send them. */
    @Test
    void everyByteAsItStandsWhenAsked(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/g", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            String raw = "POST /api/g HTTP/1.1\nHost: a\r\nContent-Length: 4\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\nGET / HTTP/1.1\r\n";
            w.item(w.c.tools(), "Tự sửa Content-Length");
            w.type(raw);
            w.send();
            assertEquals(raw, text(w.site.got.get(0)));
        }
    }

    @Test
    void anAnswerNeverTakesTheTextAwayAndThereIsAWayBack(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/h", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            String one = text(World.put("/api/h", "{\"x\":\"Đà Nẵng\"}"));
            w.type(one);
            w.act(w.c.pretty::doClick);
            assertTrue(text(w.c.typed()).contains("{\n  \"x\": \"Đà Nẵng\"\n}"), text(w.c.typed()));
            w.act(() -> w.c.action().doClick(0));
            assertEquals(one, text(w.c.typed()));
            w.item(w.c.tools(), "Trở lại như lúc mở");
            assertFalse(w.c.changed());
            w.act(() -> w.c.action().doClick(0));
            assertEquals(one, text(w.c.typed()));
            w.send();
            w.type("GET /khac HTTP/1.1\r\nHost: app.example.com\r\n\r\n");
            w.item(w.c.menu(), "Soạn tiếp từ request này");
            assertArrayEquals(w.site.got.get(0), w.c.typed());
            w.act(() -> w.c.action().doClick(0));
            assertTrue(text(w.c.typed()).startsWith("GET /khac"));
            w.type("GET /khong-json HTTP/1.1\r\nHost: a\r\n\r\n");
            w.act(w.c.pretty::doClick);
            assertEquals("Request này không có body JSON.", w.c.said());
        }
    }

    @Test
    void closedHalfWayItOpensWithIt(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/i", "{\"x\":1}", 200, "{}"), other = w.api("/api/k", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            w.type("DELETE /api/i HTTP/1.1\r\nHost: app.example.com\r\n\r\n");
            w.act(() -> {
                w.c.by(Set.of("Admin"));
                w.c.left();
            });
            w.open(other, null);
            assertFalse(w.c.changed(), "another API begins with its own");
            w.open(g, w.row(g, "Admin"));
            assertFalse(w.c.changed(), "so does another account");
            w.open(g, null);
            assertTrue(text(w.c.typed()).startsWith("DELETE /api/i"));
            assertEquals(Set.of("Admin"), w.c.by());
            assertEquals("Đây là bản đang soạn dở từ lần trước.", w.c.said());
            w.act(() -> w.c.action().doClick(0));
            assertFalse(w.c.changed());
            w.act(w.c::left);
            w.open(g, null);
            assertFalse(w.c.changed());
            assertFalse(w.c.said().contains("dở"), w.c.said());

            w.type("DELETE /api/i HTTP/1.1\r\nHost: app.example.com\r\n\r\n");
            w.act(() -> {
                w.c.save.doClick(0);
                w.c.left();
            });
            w.open(g, null);
            assertFalse(w.c.said().contains("dở"), "what is kept is no draft");
            assertTrue(text(w.c.typed()).startsWith("DELETE /api/i"));
        }
    }

    @Test
    void anApiThatIsGoneIsNotWrittenTo(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/l", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            w.type("DELETE /api/l HTTP/1.1\r\nHost: app.example.com\r\n\r\n");
            w.act(() -> w.e.remove(List.of(g), "x"));
            w.act(w.c.save::doClick);
            assertTrue(w.c.said().contains("không còn trong cây"), w.c.said());
            assertFalse(g.originalEdited());
            w.act(w.c.fresh::doClick);
            assertEquals("DELETE", w.e.groups().get(0).method());
        }
    }

    @Test
    void withoutAnAnswerBefore(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/m", "{\"x\":1}", 0, null);
            w.open(g, null);
            assertEquals(0, w.c.list().size());
            assertTrue(w.c.got.getText().startsWith("Chưa có response"));
            w.send();
            w.act(w.c.save::doClick);
            assertEquals(200, g.origStatus());
            w.act(() -> w.c.action().doClick(0));
            assertNull(g.origResponse());
            assertNull(g.origStatus());
        }
    }

    @Test
    void anIdThatIsStillThere(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/n", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            w.item(w.c.identity(), "Tạo bản ghi mới trước rồi gửi");
            assertEquals("tạo mới trước", w.c.ids.getText());
            assertTrue(w.c.said().contains("gọi API tạo"), w.c.said());
            w.act(() -> w.c.mode(ActionMode.LIVE_ID_POOL));
            assertEquals("lấy trong Kho ID", w.c.ids.getText());
            w.send();
            assertEquals(1, w.site.got.size());
        }
    }

    @Test
    void theListStaysShortAndTheFirstLineStays(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/o", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            for (int i = 0; i < ComposerForm.MOST + 5; i++) {
                w.type("GET /api/lan-" + i + " HTTP/1.1\r\nHost: a\r\n\r\n");
                w.send();
            }
            assertEquals(ComposerForm.MOST, w.c.list().size());
            assertEquals("Đang lưu", w.c.list().get(0).by());
            assertTrue(text(w.resp.shown).contains("/api/lan-" + (ComposerForm.MOST + 4)), text(w.resp.shown));
            w.act(() -> w.c.sends.pick("0"));
            assertEquals("{}", text(w.resp.shown).replaceAll("(?s).*\r\n\r\n", ""));
            w.send();
            assertEquals("0", w.get(w.c.sends::current), "a line that is being read stays");
            w.act(() -> {
                w.c.sends.table.clearSelection();
                w.c.sends.pickAll(w.c.sends.ids().subList(0, 2));
            });
            assertTrue(V1615MenuTest.words(w.c.menu().menu()).contains("So hai lần gửi..."), w.c.sends.pickedIds() + " " + V1615MenuTest.words(w.c.menu().menu()));
        }
    }

    @Test
    void aTabInRepeater(@TempDir Path dir) throws Exception {
        try (World w = new World(dir)) {
            ApiGroup g = w.api("/api/p", "{\"x\":1}", 200, "{}");
            w.open(g, null);
            w.type("GET /api/p HTTP/1.1\r\nHost: a\r\n\r\n");
            w.act(w.c.repeater::doClick);
            for (long end = System.currentTimeMillis() + 5000; w.site.tabs.isEmpty() && System.currentTimeMillis() < end; Thread.sleep(3)) {
                // on its way
            }
            assertEquals(1, w.site.tabs.size());
            assertTrue(w.site.tabs.get(0).endsWith("GET /api/p HTTP/1.1\r\nHost: a\r\n\r\n"));
            assertEquals(List.of(), w.site.got);
        }
    }

    /** The path of a request with a query of 5,000 letters was cut at 2,048. */
    @Test
    void aLongQueryStaysWhole() {
        String path = "/api/tim?q=" + "a".repeat(5000);
        assertEquals(path, Text.requestLine(utf("GET " + path + " HTTP/1.1\r\nHost: a\r\n\r\n"))[1]);
        assertNotNull(Text.requestLine(utf("GET " + path)));
        assertEquals(3, HttpBytes.bodyLength(utf("GET / HTTP/1.1\r\n\r\nabc")));
    }
}
