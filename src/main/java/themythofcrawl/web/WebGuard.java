package themythofcrawl.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;

/**
 * V_15.11 the checks in front of every web request (pure, tested without a server).
 * <ul>
 *   <li>Host must be 127.0.0.1 / localhost on our port (stops DNS rebinding).</li>
 *   <li>The secret travels once in {@code ?k=}, then only in an HttpOnly SameSite=Strict cookie.</li>
 *   <li>A POST needs {@code X-WCrawl: 1} and an Origin equal to ours (stops cross-site forms and fetches).</li>
 * </ul>
 */
public final class WebGuard {
    public static final String HEADER = "X-WCrawl";
    public static final int MAX_BODY = 64 * 1024;

    private WebGuard() {
    }

    /** 32 random bytes as hex. */
    public static String newSecret() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    /** Cookie name, per port so two Burp windows on one machine do not overwrite each other. */
    public static String cookieName(int port) {
        return "wcrawl_" + port;
    }

    public static boolean hostOk(String host, int port) {
        if (host == null) {
            return false;
        }
        String h = host.trim().toLowerCase(Locale.ROOT);
        return h.equals("127.0.0.1:" + port) || h.equals("localhost:" + port);
    }

    public static boolean originOk(String origin, int port) {
        if (origin == null) {
            return false;
        }
        String o = origin.trim().toLowerCase(Locale.ROOT);
        return o.equals("http://127.0.0.1:" + port) || o.equals("http://localhost:" + port);
    }

    /** POST / state change: our header and our Origin. */
    public static boolean postOk(String xHeader, String origin, int port) {
        return "1".equals(xHeader == null ? null : xHeader.trim()) && originOk(origin, port);
    }

    /** Constant-time compare (null-safe). */
    public static boolean same(String a, String b) {
        if (a == null || b == null || a.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /** The value of cookie {@code name} in a Cookie header ("a=1; b=2"), or null. */
    public static String cookie(String header, String name) {
        if (header == null) {
            return null;
        }
        for (String part : header.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).trim().equals(name)) {
                return part.substring(eq + 1).trim();
            }
        }
        return null;
    }

    public static boolean cookieOk(String header, int port, String secret) {
        return same(cookie(header, cookieName(port)), secret);
    }

    /** Set-Cookie value for a successful {@code ?k=}. */
    public static String setCookie(int port, String secret) {
        return cookieName(port) + "=" + secret + "; Path=/; HttpOnly; SameSite=Strict";
    }

    /** Value of query parameter {@code name} (no decoding needed: our keys and values are [a-z0-9_-]). */
    public static String param(String rawQuery, String name) {
        if (rawQuery == null) {
            return null;
        }
        for (String p : rawQuery.split("&")) {
            int eq = p.indexOf('=');
            String k = eq < 0 ? p : p.substring(0, eq);
            if (k.equals(name)) {
                return eq < 0 ? "" : java.net.URLDecoder.decode(p.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    /** Content-Security-Policy: only our own files, no inline script or style, no frames, no forms elsewhere. */
    public static final String CSP = "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
            + "connect-src 'self'; font-src 'self'; object-src 'none'; base-uri 'none'; form-action 'self'; "
            + "frame-ancestors 'none'";
}
