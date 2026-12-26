package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.Json;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;
import themythofcrawl.web.WebGuard;

/** V_16.19: who may ask for the table, what is never in an answer, and which files can be had. Over the wire, the way a browser does it. */
class V1619WebSafetyTest {
    @TempDir
    Path dir;

    record Reply(int code, String head, byte[] body) {
        String text() {
            return new String(body, StandardCharsets.UTF_8);
        }

        Map<String, Object> json() {
            return Json.parseObject(text());
        }
    }

    /** The answers of the whole test. */
    private final List<String> heard = new ArrayList<>();
    private int port;
    private String cookie;

    private Reply raw(String method, String path, Map<String, String> headers, byte[] b) throws Exception {
        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), port)) {
            s.setSoTimeout(20_000);
            StringBuilder h = new StringBuilder(method + " " + path + " HTTP/1.1\r\n");
            Map<String, String> all = new LinkedHashMap<>(Map.of("Host", "127.0.0.1:" + port));
            all.putAll(headers);
            all.put("Connection", "close");
            all.put("Content-Length", "" + b.length);
            all.forEach((k, v) -> h.append(k).append(": ").append(v).append("\r\n"));
            s.getOutputStream().write(h.append("\r\n").toString().getBytes(StandardCharsets.UTF_8));
            try {
                s.getOutputStream().write(b);
                s.getOutputStream().flush();
            } catch (java.io.IOException e) {
                // refused before it had all of it
            }
            ByteArrayOutputStream all2 = new ByteArrayOutputStream();
            s.getInputStream().transferTo(all2);
            byte[] a = all2.toByteArray();
            String t = new String(a, StandardCharsets.ISO_8859_1);
            int split = t.indexOf("\r\n\r\n");
            Reply r = new Reply(Integer.parseInt(t.split(" ")[1]), t.substring(0, split), Arrays.copyOfRange(a, split + 4, a.length));
            heard.add(r.head + "\n" + r.text());
            return r;
        }
    }

    private Reply get(String path) throws Exception {
        return raw("GET", path, Map.of("Cookie", cookie), new byte[0]);
    }

    private Reply post(Map<String, Object> body, Map<String, String> more) throws Exception {
        Map<String, String> h = new LinkedHashMap<>(Map.of("Cookie", cookie, "X-WCrawl", "1", "Origin", "http://127.0.0.1:" + port));
        h.putAll(more);
        return raw("POST", "/api/sheet-do", h, Json.write(body).getBytes(StandardCharsets.UTF_8));
    }

    private Reply go(String what, Object... kv) throws Exception {
        Map<String, Object> b = new LinkedHashMap<>(Map.of("id", ExportSpec.TEAM, "do", what));
        for (int i = 0; i < kv.length; i += 2) {
            b.put((String) kv[i], kv[i + 1]);
        }
        return post(b, Map.of());
    }

    /** Until nothing is going on any more; what the page is told. */
    private Map<String, Object> now() throws Exception {
        long end = System.currentTimeMillis() + 20_000;
        while (true) {
            Map<String, Object> a = get("/api/sheet?id=" + ExportSpec.TEAM).json();
            Map<String, Object> n = a.containsKey("now") ? Json.obj(a, "now") : Map.of("busy", true);
            // a sheet that is there, and of the last change
            if (!Json.bool(n, "busy", true) && Json.num(Json.obj(a, "table"), "rev", -1) == Json.num(n, "rev", -2) && !"run".equals(Json.obj(n, "job").get("state"))) {
                n.put("rows", Json.list(Json.obj(a, "table"), "rows"));
                return n;
            }
            assertTrue(System.currentTimeMillis() < end, "still working: " + n);
            Thread.sleep(50);
        }
    }

    @Test
    void onlyTheBrowserThatWasOpenedFromBurpGetsAnything() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            URI u = URI.create(x.ui.web.ensureStarted());
            port = u.getPort();
            String secret = WebGuard.param(u.getRawQuery(), "k");
            cookie = "wcrawl_" + port + "=" + secret;
            for (String p : List.of("/bang", "/sheet.js", "/sheet.css", "/api/sheet?id=doi", "/api/sheet-rows?id=doi", "/api/sheet-file?id=doi&n=0", "/api/sheet-pic?id=doi")) {
                assertEquals(401, raw("GET", p, Map.of(), new byte[0]).code, p);
            }
            Reply r = raw("GET", "/?k=" + secret + "&bang=" + ExportSpec.TEAM, Map.of(), new byte[0]);
            assertEquals(303, r.code);
            assertTrue(r.head.contains("/bang#" + ExportSpec.TEAM), r.head);
            assertFalse(raw("GET", "/?k=" + secret + "&bang=x%0d%0aSet-Cookie:%20a=b", Map.of(), new byte[0]).head.contains("a=b"), "nothing of ours is taken into a header");
            assertFalse(raw("GET", "/?k=" + secret + "&bang=//evil.test", Map.of(), new byte[0]).head.contains("evil"), "and no way to another site");
            assertTrue(raw("GET", "/?k=" + secret + "&bang=" + ExportSpec.ASK + "&anh=q1-2%2Fanh.png", Map.of(), new byte[0]).head.contains("/bang#" + ExportSpec.ASK + "&anh=q1-2/anh.png"), "straight to a picture");
            assertFalse(raw("GET", "/?k=" + secret + "&bang=" + ExportSpec.ASK + "&anh=a%0d%0aSet-Cookie:%20a=b/c", Map.of(), new byte[0]).head.contains("a=b"));
            assertEquals(401, raw("GET", "/?k=wrong&bang=doi", Map.of(), new byte[0]).code);

            now();
            Map<String, Object> undo = Map.of("id", ExportSpec.TEAM, "do", "undo");
            assertEquals(200, post(undo, Map.of()).code);
            assertEquals(403, post(undo, Map.of("Origin", "https://evil.test")).code);
            assertEquals(403, post(undo, Map.of("X-WCrawl", "0")).code);
            assertEquals(401, post(undo, Map.of("Cookie", "wcrawl_" + port + "=x")).code);
            assertEquals(421, post(undo, Map.of("Host", "evil.test:" + port)).code);
            assertEquals(404, go("delete-everything").code);
            assertEquals(404, get("/api/sheet-all?id=" + ExportSpec.TEAM).code);
            // many cells in one go, but not without an end; the other actions keep their small room
            Reply big = go("cells", "cells", List.of(List.of("x", "NOTE", "a".repeat(1 << 20))));
            assertEquals(200, big.code);
            assertEquals(1L, big.json().get("left"), big.text());
            assertEquals(413, go("cells", "cells", List.of(List.of("x", "NOTE", "a".repeat(5 << 20)))).code);
            assertEquals(413, raw("POST", "/api/capture", Map.of("Cookie", cookie, "X-WCrawl", "1", "Origin", "http://127.0.0.1:" + port), new byte[100_000]).code);
            // broken questions are answered, and nothing in Burp breaks
            for (String s : List.of("", "?id=", "?id=../../etc/passwd", "?id=%00", "?id=" + ExportSpec.TEAM + "&ver=abc&have=-1", "?id=khong-co")) {
                assertEquals(200, get("/api/sheet" + s).code, s);
            }
            assertTrue(get("/api/sheet?id=khong-co").json().containsKey("no"));
            assertFalse(heard.stream().anyMatch(t -> t.contains(dir.toString())), "where the project lies is nobody's business");
            assertFalse(heard.stream().filter(t -> !t.contains("303")).anyMatch(t -> t.contains(secret)), "the secret is in the cookie only");
        }
    }

    @Test
    void onlyWhatWasJustMadeCanBeDownloaded() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            URI u = URI.create(x.ui.web.ensureStarted());
            port = u.getPort();
            cookie = "wcrawl_" + port + "=" + WebGuard.param(u.getRawQuery(), "k");
            now();
            assertEquals(404, get("/api/sheet-file?id=" + ExportSpec.TEAM + "&n=0").code, "there is no file yet");
            Reply made0 = go("export");
            assertEquals(true, made0.json().get("ok"), made0.text());
            Map<String, Object> n = now();
            String name = String.valueOf(Json.list(Json.obj(n, "job"), "files").get(0));
            Reply f = get("/api/sheet-file?id=" + ExportSpec.TEAM + "&n=0");
            assertEquals(200, f.code);
            assertTrue(f.head.contains("filename*=UTF-8''" + java.net.URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20")), f.head);
            Path made;
            try (var l = Files.walk(x.dir())) {
                made = l.filter(p -> p.getFileName().toString().equals(name)).findFirst().orElseThrow();
            }
            assertTrue(Arrays.equals(Files.readAllBytes(made), f.body));
            for (String s : List.of("1", "-1", "../0", "2147483648", "0&name=../../state.json")) {
                Reply r = get("/api/sheet-file?id=" + ExportSpec.TEAM + "&n=" + s);
                assertTrue(r.code == 404 || Arrays.equals(r.body, f.body), s + ": " + r.code);
            }
            Files.delete(made);
            Reply gone = get("/api/sheet-file?id=" + ExportSpec.TEAM + "&n=0");
            assertEquals(404, gone.code);
        }
    }

    @Test
    void noAnswerHasATokenAPasswordOrTheHeadersOfARole() throws Exception {
        try (ExportDeskWorld x = new ExportDeskWorld(dir)) {
            String token = "tk_live_9f8e7d6c5b4a39281706", pass = "MatKhau-Elastic-77", header = "vai-tro-bi-mat-123456";
            ListWorld.get(() -> {
                x.ui.tracking.tokens.set(token, false);
                x.ui.autoPush.secret.set(pass, false);
                x.ui.engine.roles().add(new Role("Khách", true, List.of(new HeaderRule("X-Vai-Tro", header, RuleMode.REPLACE)), Role.Tier.values()[0]));
                return null;
            });
            assertTrue(x.ui.tracking.tokens.present());
            URI u = URI.create(x.ui.web.ensureStarted());
            port = u.getPort();
            cookie = "wcrawl_" + port + "=" + WebGuard.param(u.getRawQuery(), "k");
            Map<String, Object> n = now();
            // written by hand into a cell: it is marked, what the page is told about it is covered
            String row = String.valueOf(((List<?>) ((List<?>) n.get("rows")).get(0)).get(0));
            assertEquals(1L, go("cells", "cells", List.of(List.of(row, "NOTE", "Gọi bằng Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.abcdefghijklmnopqrstuvwxyz012345"))).json().get("done"));
            n = now();
            assertTrue(!Json.list(n, "bad").isEmpty(), "" + n.get("notes"));
            assertFalse(Json.write(Json.list(n, "bad")).contains("abcdefghijklmnopqrstuvwxyz012345"));
            for (Object t : Json.list(n, "tabs")) {
                Map<String, Object> m = WebPage.wire(t);
                go("tab", "sheet", m.get("sheet"), "nth", m.get("nth"), "name", m.get("name"));
                now();
            }
            assertEquals(true, go("cover", "all", true).json().get("ok"));
            n = now();
            assertEquals(List.of(), Json.list(n, "bad"));
            heard.clear();
            assertEquals(200, get("/api/sheet?id=" + ExportSpec.TEAM).code);
            for (String s : List.of("summary", "apis", "branches", "matrix", "bugs", "roles", "inbox", "excel", "server", "names", "log", "settings")) {
                get("/api/" + s);
            }
            for (themythofcrawl.model.ApiGroup g : x.ui.engine.groups()) {
                for (int part = 0; part < 3; part++) {
                    assertEquals(200, get("/api/compare?id=" + g.gid() + "&bare=1&part=" + part).code);
                }
            }
            for (String no : List.of(token, pass, header, "abcdefghijklmnopqrstuvwxyz012345", "Bearer synthetic")) {
                assertFalse(heard.stream().anyMatch(t -> t.contains(no)), no);
            }
        }
    }
}
