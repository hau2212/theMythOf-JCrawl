package themythofcrawl.export;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import themythofcrawl.app.Engine;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;

/**
 * V_7.0: HAR 1.2 export of captured APIs (original request + response, optionally every role) so the
 * test-management server can import them directly, without replaying anything. Each entry carries the
 * JCrawl test-case fields in {@code _jcrawl} (API #, branch, Thấy bởi, role, verdict). V_16.21: the address is the one that was really
 * called, a packed answer is unpacked, and what is no text (pictures, files) goes in as base64 instead of being spoilt.
 */
public final class HarExport {
    private static final int UNPACKED = 32 * 1024 * 1024;

    private HarExport() {
    }

    /** One API goes in when a message of it is on this computer, and it answered 2xx when only those are wanted. */
    public static boolean holds(ApiGroup g, boolean onlyOrig2xx) {
        Integer st = g.origStatus();
        return !g.bare() && (!onlyOrig2xx || st != null && st >= 200 && st < 300);
    }

    public static String build(Engine engine, Collection<ApiGroup> groups, boolean onlyOrig2xx, boolean includeRoles) {
        List<Object> entries = new ArrayList<>();
        for (ApiGroup g : groups) {
            if (!holds(g, onlyOrig2xx)) {
                continue;
            }
            List<RoleResult> rows = new ArrayList<>();
            rows.add(g.origResult());
            if (includeRoles) {
                rows.addAll(g.results());
            }
            for (RoleResult r : rows) {
                byte[] req = engine.shownRequestOf(g, r);
                byte[] resp = engine.responseOf(g, r);
                if (req == null) {
                    continue;
                }
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("startedDateTime", Instant.ofEpochMilli(g.createdMillis()).toString());
                e.put("time", 0);
                e.put("request", request(g, req));
                e.put("response", response(resp));
                e.put("cache", Map.of());
                e.put("timings", Map.of("send", 0, "wait", 0, "receive", 0));
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("api", g.gid());
                meta.put("branch", g.branch());
                meta.put("seen_by", new ArrayList<>(g.seenBy()));
                meta.put("role", r.original() ? Engine.CRAWL_ACCOUNT : r.roleKey());
                meta.put("verdict", Text.nz(r.auditBadge()));
                meta.put("tags", new ArrayList<>(g.tags()));
                e.put("_jcrawl", meta);
                entries.add(e);
            }
        }
        Map<String, Object> log = new LinkedHashMap<>();
        log.put("version", "1.2");
        log.put("creator", Map.of("name", "theMythOf-JCrawl", "version", themythofcrawl.core.AppVersion.NAME));
        log.put("entries", entries);
        return Json.write(Map.of("log", log));
    }

    private static Map<String, Object> request(ApiGroup g, byte[] raw) {
        String head = head(raw);
        String[] lines = head.split("\r?\n");
        String[] rl = lines.length > 0 ? lines[0].split(" ") : new String[0];
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("method", rl.length > 0 ? rl[0] : g.method());
        String url = rl.length > 1 && g.service() != null ? address(g, rl[1]) : g.url();
        m.put("url", url);
        m.put("httpVersion", rl.length > 2 ? rl[2] : "HTTP/1.1");
        m.put("cookies", List.of());
        m.put("headers", headers(lines));
        m.put("queryString", query(url));
        byte[] body = body(raw);
        if (body.length > 0) {
            m.put("postData", content(raw, body, false));
        }
        m.put("headersSize", -1);
        m.put("bodySize", body.length);
        return m;
    }

    private static Map<String, Object> response(byte[] raw) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (raw == null) {
            m.put("status", 0);
            m.put("statusText", "");
            m.put("httpVersion", "HTTP/1.1");
            m.put("cookies", List.of());
            m.put("headers", List.of());
            m.put("content", Map.of("size", 0, "mimeType", "", "text", ""));
            m.put("redirectURL", "");
            m.put("headersSize", -1);
            m.put("bodySize", 0);
            return m;
        }
        String head = head(raw);
        String[] lines = head.split("\r?\n");
        String[] sl = lines.length > 0 ? lines[0].split(" ", 3) : new String[0];
        Integer code = HttpBytes.statusCode(raw);
        byte[] body = body(raw);
        m.put("status", code == null ? 0 : code);
        m.put("statusText", sl.length > 2 ? sl[2] : "");
        m.put("httpVersion", sl.length > 0 ? sl[0] : "HTTP/1.1");
        m.put("cookies", List.of());
        m.put("headers", headers(lines));
        m.put("content", content(raw, body, true));
        String to = HttpBytes.header(raw, "Location");
        m.put("redirectURL", to == null ? "" : to);
        m.put("headersSize", -1);
        m.put("bodySize", body.length);
        return m;
    }

    private static List<Object> headers(String[] lines) {
        List<Object> out = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            int c = lines[i].indexOf(':');
            if (c > 0) {
                out.add(Map.of("name", lines[i].substring(0, c).trim(), "value", lines[i].substring(c + 1).trim()));
            }
        }
        return out;
    }

    private static String head(byte[] raw) {
        int off = Math.max(0, Math.min(HttpBytes.bodyOffset(raw), raw.length));
        return new String(raw, 0, off, StandardCharsets.ISO_8859_1).trim();
    }

    private static byte[] body(byte[] raw) {
        int off = Math.max(0, Math.min(HttpBytes.bodyOffset(raw), raw.length));
        return Arrays.copyOfRange(raw, off, raw.length);
    }

    /** The body as {@code postData} or {@code content}; {@code size} only belongs to an answer. */
    private static Map<String, Object> content(byte[] raw, byte[] sent, boolean answer) {
        byte[] body = answer ? unpacked(sent, HttpBytes.header(raw, "Content-Encoding")) : sent;
        String ct = HttpBytes.header(raw, "Content-Type"), text = text(body);
        Map<String, Object> m = new LinkedHashMap<>();
        if (answer) {
            m.put("size", body.length);
        }
        m.put("mimeType", ct == null ? "" : ct);
        m.put("text", text == null ? Base64.getEncoder().encodeToString(body) : text);
        if (text == null) {
            m.put("encoding", "base64");
        }
        return m;
    }

    /** Null when the bytes are no UTF-8 text: a picture must come out as it went in. */
    private static String text(byte[] b) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private static byte[] unpacked(byte[] b, String how) {
        if (how == null || !how.trim().equalsIgnoreCase("gzip") || b.length < 2 || (b[0] & 0xff) != 0x1f || (b[1] & 0xff) != 0x8b) {
            return b;
        }
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(b))) {
            byte[] out = in.readNBytes(UNPACKED + 1);
            return out.length > UNPACKED ? b : out;
        } catch (IOException e) {
            return b;
        }
    }

    /** What was called: the address of the request itself, not the one the API was first seen with. */
    private static String address(ApiGroup g, String target) {
        if (target.regionMatches(true, 0, "http://", 0, 7) || target.regionMatches(true, 0, "https://", 0, 8)) {
            return target;
        }
        String root = g.service().protocol() + "://" + g.service().host();
        int port = g.service().port();
        return root + (port == (g.service().secure() ? 443 : 80) ? "" : ":" + port) + (target.startsWith("/") ? "" : "/") + target;
    }

    private static List<Object> query(String url) {
        List<Object> out = new ArrayList<>();
        int q = url.indexOf('?');
        for (String p : q < 0 ? new String[0] : url.substring(q + 1).split("&")) {
            if (!p.isEmpty()) {
                int e = p.indexOf('=');
                out.add(Map.of("name", plain(e < 0 ? p : p.substring(0, e)), "value", e < 0 ? "" : plain(p.substring(e + 1))));
            }
        }
        return out;
    }

    private static String plain(String s) {
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s;                                        // a % that stands for itself
        }
    }
}
