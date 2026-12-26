package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Json;
import themythofcrawl.export.HarExport;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_16.21: "Xuất HAR" is back (its button had gone with the old push dialog), and the file says what was really sent and answered. */
@ExtendWith(NoHiddenErrors.class)
class V1621HarTest {
    @TempDir
    Path dir;
    private final ListWorld w = new ListWorld();

    @BeforeEach
    void open() throws Exception {
        w.bare(dir);
    }

    @AfterEach
    void close() throws Exception {
        w.close();
    }

    private static byte[] join(String head, byte[] body) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.writeBytes(head.getBytes(StandardCharsets.ISO_8859_1));
        o.writeBytes(body);
        return o.toByteArray();
    }

    private static byte[] packed(String s) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(o)) {
            z.write(s.getBytes(StandardCharsets.UTF_8));
        }
        return o.toByteArray();
    }

    private static ApiGroup call(Engine e, Service at, String method, String path, byte[] body, byte[] resp) {
        byte[] req = join(method + " " + path + " HTTP/1.1\r\nHost: " + at.host() + "\r\nAuthorization: Bearer T\r\nContent-Type: application/json\r\n\r\n", body);
        return e.process(new Engine.Message(at, req, resp, at.protocol() + "://" + at.host() + path), "Proxy", false, e.activeBranch().id());
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> entries(String har) {
        Map<String, Object> log = (Map<String, Object>) ((Map<String, Object>) Json.parse(har)).get("log");
        assertEquals("1.2", log.get("version"));
        return (List<Map<String, Object>>) (List<?>) log.get("entries");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> at(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            m = (Map<String, Object>) m.get(k);
        }
        return m;
    }

    @Test
    void everyByteComesOutAsItWas() throws Exception {
        Engine e = w.t.engine;
        Service odd = new Service("api.example.test", 8443, true);
        byte[] picture = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, (byte) 0xff, (byte) 0xfe};
        ApiGroup pic = call(e, odd, "GET", "/api/anh?ten=m%C3%A8o%20con&nho&x=a%zz=1", new byte[0], join("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\n\r\n", picture));
        ApiGroup zip = call(e, odd, "POST", "/api/nen", "{\"tên\":\"Đặng\"}".getBytes(StandardCharsets.UTF_8),
                join("HTTP/1.1 201 Created\r\nContent-Type: application/json\r\nContent-Encoding: gzip\r\n\r\n", packed("{\"lời\":\"chào\"}")));
        ApiGroup moved = call(e, odd, "GET", "/api/cu", new byte[0], join("HTTP/1.1 302 Found\r\nLocation: /api/moi\r\n\r\n", new byte[0]));
        assertNotNull(pic);
        assertNotNull(zip);
        assertNotNull(moved);
        List<Map<String, Object>> l = entries(HarExport.build(e, List.of(pic, zip, moved), false, false));
        assertEquals(3, l.size());
        assertEquals("https://api.example.test:8443/api/anh?ten=m%C3%A8o%20con&nho&x=a%zz=1", at(l.get(0), "request").get("url"));
        assertEquals(List.of(Map.of("name", "ten", "value", "mèo con"), Map.of("name", "nho", "value", ""), Map.of("name", "x", "value", "a%zz=1")), at(l.get(0), "request").get("queryString"));
        Map<String, Object> c = at(l.get(0), "response", "content");
        assertEquals("base64", c.get("encoding"));
        assertArrayEquals(picture, Base64.getDecoder().decode((String) c.get("text")));
        assertEquals((long) picture.length, ((Number) c.get("size")).longValue());
        assertEquals("{\"tên\":\"Đặng\"}", at(l.get(1), "request", "postData").get("text"));
        c = at(l.get(1), "response", "content");
        assertEquals("{\"lời\":\"chào\"}", c.get("text"));
        assertFalse(c.containsKey("encoding"));
        assertEquals(201L, ((Number) at(l.get(1), "response").get("status")).longValue());
        assertEquals("/api/moi", at(l.get(2), "response").get("redirectURL"));
        assertEquals(2, entries(HarExport.build(e, List.of(pic, zip, moved), true, false)).size(), "only what answered 2xx");
    }

    @Test
    void theFormSaysHowManyAndWrites() throws Exception {
        List<ApiGroup> all = w.t.engine.groups();
        long good = all.stream().filter(g -> HarExport.holds(g, true)).count();
        assertTrue(good > 1 && good < all.size(), good + " of " + all.size());
        File f = dir.resolve("a.har").toFile();
        boolean[] closed = {false};
        w.act(() -> {
            HarForm h = new HarForm(w.t.ui, List.of(all.get(0)), () -> closed[0] = true);
            assertEquals(1, h.which.selectedIndex());
            h.only.setOn(false, true);
            assertEquals("1 API vào file.", h.holds.getText());
            h.which.setSelectedIndex(0, true);
            assertEquals(all.size() + " API vào file.", h.holds.getText());
            h.only.setOn(true, true);
            assertEquals(good + " trên " + all.size() + " API vào file.", h.holds.getText());
            h.roles.setOn(false, true);
            h.write(f);
        });
        w.idle();
        assertEquals(good, entries(Files.readString(f.toPath())).size());
        w.act(() -> {
            assertTrue(w.t.ui.toastPane.lastMessage().contains("a.har"), w.t.ui.toastPane.lastMessage());
            HarForm none = new HarForm(w.t.ui, List.of(), () -> { });
            assertEquals(0, none.which.selectedIndex());
            assertTrue(Commands.all(w.t.ui).stream().anyMatch(c -> c.title().equals("Xuất HAR...")));
            w.t.ui.exportPage.open("har");
            assertEquals("har", w.t.ui.exportPage.picked().id());
        });
    }
}
