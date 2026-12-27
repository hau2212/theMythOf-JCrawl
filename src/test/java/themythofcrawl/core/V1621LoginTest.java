package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.RuleMode;
import themythofcrawl.rolereq.RoleRules;

/** V_16.21: what a login pasted into a role is taken for, what a role logs in with, how long that lasts. All names and tokens are made up. */
class V1621LoginTest {
    private static final long NOW = 1_800_000_000_000L;

    static String jwt(String payload) {
        Base64.Encoder b = Base64.getUrlEncoder().withoutPadding();
        return b.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8)) + "." + b.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".c2lnbmF0dXJl";
    }

    private static HeaderRule set(String n, String v) {
        return new HeaderRule(n, v, RuleMode.REPLACE);
    }

    private static HeaderRule cookie(String n, String v) {
        return new HeaderRule(n, v, RuleMode.COOKIE_SET);
    }

    private static HeaderRule off(String n) {
        return new HeaderRule(n, "", RuleMode.REMOVE);
    }

    private static List<HeaderRule> read(String s) {
        return LoginPaste.read(s).items().stream().map(LoginPaste.Item::rule).toList();
    }

    // ------------------------------------------------------------------ pasted
    private static final String T = jwt("{\"sub\":\"an\",\"exp\":1800000600}");

    @Test
    void aTokenHoweverItWasCopied() {
        List<HeaderRule> want = List.of(set("Authorization", "Bearer " + T));
        for (String s : List.of(T, "  " + T + "\n", "Bearer " + T, "bearer " + T, "\"" + T + "\"", "'" + T + "'", "Authorization: Bearer " + T, "authorization: Bearer " + T,
                "\uFEFF" + T, T.substring(0, 40) + "\n" + T.substring(40), T.substring(0, 40) + "\r\n   " + T.substring(40) + "\r\n",
                "Authorization: Bearer " + T.substring(0, 30) + "\n" + T.substring(30), "authorization\nBearer " + T, "authorization:\nBearer " + T + "\n",
                "{\"access_token\":\"" + T + "\",\"expires_in\":3600}", "{\"id_token\":\"" + jwt("{\"n\":1}") + "\",\"data\":{\"accessToken\" : \"" + T + "\"}}",
                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{\"token\":\"" + T + "\"}", "{\"token\":\"Bearer " + T + "\"}")) {
            List<HeaderRule> got = read(s);
            assertEquals(1, got.size(), s);
            assertTrue(got.get(0).name().equalsIgnoreCase("Authorization"), s);
            assertEquals(want.get(0).value(), got.get(0).value().replaceFirst("^bearer", "Bearer"), s);
            assertEquals(RuleMode.REPLACE, got.get(0).mode(), s);
        }
        assertEquals(set("Authorization", "Bearer 0123456789abcdef0123456789abcdef"), read("0123456789abcdef0123456789abcdef").get(0), "an opaque token");
        assertEquals(set("Authorization", "Bearer c29tZXRoaW5nIGxvbmc="), read("c29tZXRoaW5nIGxvbmc=").get(0), "the = at the end is no cookie");
        assertEquals("Basic YW46YW4=", read("Basic YW46YW4=").get(0).value());
        assertEquals("Token", LoginPaste.read(T).what());
        assertEquals("Câu trả lời đăng nhập", LoginPaste.read("{\"token\":\"" + T + "\"}").what());
    }

    @Test
    void cookies() {
        List<HeaderRule> two = List.of(cookie("JSESSIONID", "A1"), cookie("lang", "vi"));
        for (String s : List.of("JSESSIONID=A1; lang=vi", "Cookie: JSESSIONID=A1; lang=vi", "cookie: JSESSIONID=A1; lang=vi;", "JSESSIONID=A1\nlang=vi", "JSESSIONID=A1;\nlang=vi;",
                "cookie\nJSESSIONID=A1; lang=vi", "cookie: JSESSIONID=A1\ncookie: lang=vi")) {
            assertEquals(two, read(s), s);
        }
        assertEquals(List.of(cookie("s", "a=b==")), read("s=a=b=="), "a value may have = in it");
        assertEquals(List.of(cookie("e", "")), read("Cookie: e="));
        assertEquals(List.of(cookie("a", "2")), read("a=1; a=2"), "the last one of a name counts");
        assertEquals(List.of(cookie("SID", "zz")), read("HTTP/1.1 302 Found\r\nLocation: /home\r\nSet-Cookie: SID=zz; Path=/; HttpOnly; SameSite=Lax\r\n\r\n"));
        assertEquals("Cookie", LoginPaste.read("a=1; b=2").what());
        LoginPaste.Read both = LoginPaste.read("HTTP/1.1 200 OK\r\nSet-Cookie: SID=zz; Path=/\r\nSet-Cookie: old=; Max-Age=0\r\nSet-Cookie: gone=deleted\r\nSet-Cookie: empty=\"\"\r\n\r\n{\"accessToken\":\"" + T + "\"}\nSet-Cookie: body=1");
        assertEquals(List.of(set("Authorization", "Bearer " + T), cookie("SID", "zz")), both.items().stream().map(LoginPaste.Item::rule).toList(), "the token and the cookie of one answer");
    }

    @Test
    void whatOnlyCountsVisitorsIsNotPickedByItself() {
        for (String c : List.of("_ga", "_ga_ABC123", "_gid", "_gat_UA-1", "_gcl_au", "_fbp", "_hjSessionUser_1", "_ym_uid", "_clck", "__utma", "ajs_user_id", "OptanonConsent", "cookie_consent")) {
            assertEquals(List.of(cookie("SID", "1"), cookie(c, "2")), read("SID=1; " + c + "=2"), c);
            assertEquals(List.of(cookie("SID", "1")), LoginPaste.read("SID=1; " + c + "=2").login(), c);
        }
        for (String c : List.of("JSESSIONID", "sid", "PHPSESSID", "ASP.NET_SessionId", "laravel_session", "remember_token", "ga", "theme", "XSRF-TOKEN", "__Host-session", "connect.sid", "hj")) {
            assertEquals(1, LoginPaste.read(c + "=2").login().size(), c);
        }
    }

    @Test
    void aWholeRequest() {
        String r = "POST /api/orders?x=1 HTTP/2\r\nHost: shop.example\r\nCookie: SESSION=abc; _ga=GA1.2\r\nSec-Ch-Ua: \"Chromium\";v=\"1\"\r\nUser-Agent: Mozilla/5.0\r\n"
                + "Authorization: Bearer " + T + "\r\nX-Tenant-Id: 7\r\nX-Request-Id: 99\r\nContent-Length: 25\r\nReferer: https://shop.example/a: b\r\n\r\nAuthorization: Bearer body";
        LoginPaste.Read got = LoginPaste.read(r);
        assertEquals("Request", got.what());
        assertEquals(List.of(set("Authorization", "Bearer " + T), set("X-Tenant-Id", "7"), cookie("SESSION", "abc"), cookie("_ga", "GA1.2"), set("X-Request-Id", "99")),
                got.items().stream().map(LoginPaste.Item::rule).toList(), "nothing of the body, nothing the browser adds");
        assertEquals(3, got.login().size(), "the number of the request is no login, nor is a cookie that counts visitors");
        assertTrue(got.cookies());
    }

    @Test
    void asTheBrowserCopiesIt() {
        String bash = "curl 'https://shop.example/api/me' \\\n  -H 'accept: */*' \\\n  -H 'authorization: Bearer " + T + "' \\\n  -b 'SESSION=abc; name=O'\\''Neil' \\\n"
                + "  -H $'x-note: it\\'s \\u0041' \\\n  --data-raw '{\"authorization\":\"Bearer no\"}' \\\n  --compressed";
        List<HeaderRule> got = read(bash);
        assertEquals("Bearer " + T, got.get(0).value());
        assertTrue(got.contains(cookie("SESSION", "abc")) && got.contains(cookie("name", "O'Neil")), "" + got);
        assertEquals(1, got.stream().filter(r -> r.name().equalsIgnoreCase("authorization")).count(), "the body is no header");
        String cmd = "curl ^\"https://shop.example/api/me^\" ^\r\n  -H ^\"authorization: Bearer " + T + "^\" ^\r\n  -b ^\"SESSION=abc; t=a^%^26b^\" ^\r\n  -H ^\"x-api-key: k^\\^\"1^\"";
        got = read(cmd);
        assertEquals("Bearer " + T, got.get(0).value());
        assertTrue(got.contains(set("x-api-key", "k\"1")) && got.contains(cookie("SESSION", "abc")) && got.contains(cookie("t", "a%26b")), "" + got);
        String fetch = "fetch(\"https://shop.example/api/me\", {\n  \"headers\": {\n    \"accept\": \"*/*\",\n    \"authorization\": \"Bearer " + T + "\",\n    \"x-tenant-id\": \"7\",\n"
                + "    \"sec-ch-ua\": \"\\\"Chromium\\\";v=\\\"1\\\"\"\n  },\n  \"body\": null,\n  \"method\": \"GET\"\n});";
        assertEquals(List.of(set("authorization", "Bearer " + T), set("x-tenant-id", "7")), read(fetch));
        String shell = "$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession\n$session.Cookies.Add((New-Object System.Net.Cookie(\"SESSION\", \"abc\", \"/\", \"shop.example\")))\n"
                + "Invoke-WebRequest -UseBasicParsing -Uri \"https://shop.example/api/me\" `\n-WebSession $session `\n-Headers @{\n\"authorization\"=\"Bearer " + T + "\"\n  \"accept\"=\"*/*\"\n}";
        assertEquals(List.of(set("authorization", "Bearer " + T), cookie("SESSION", "abc")), read(shell));
        assertEquals(List.of(set("Authorization", "Basic YW46cHc=")), read("curl -u an:pw https://shop.example/"));
        assertEquals("Lệnh cURL", LoginPaste.read(bash).what());
    }

    @Test
    void linesOfHeaders() {
        assertEquals(List.of(set("X-Api-Key", "k1"), set("X-Tenant-ID", "7"), set("X-Trace", "1")), read("X-Trace: 1\nX-Api-Key: k1\n\nX-Tenant-ID: 7\nAccept-Language: vi\n"));
        assertEquals(List.of(new HeaderRule("Authorization", "[REMOVE]", RuleMode.REMOVE)), read("Authorization: [REMOVE]"));
    }

    @Test
    void nothingIsMadeUp() {
        for (String s : new String[] {null, "", "   \n ", "xin chào các bạn", "https://shop.example/api/me", "{\"error\":\"sai mật khẩu\"}", "abc", "GET /api/me", "<html><body>login</body></html>",
                "HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Bearer\r\n\r\n", "Host: shop.example\nAccept: */*", "curl https://shop.example/", "[]", "{", "a b=c d", "12345"}) {
            assertEquals(LoginPaste.Read.NOTHING, LoginPaste.read(s), "" + s);
        }
    }

    /** Whatever is pasted: an answer, no error, no line break that would break a request, and quickly. */
    @Test
    @Speed
    void anythingAtAll() {
        Random r = new Random(1621);
        String[] bits = {"curl ", "-H ", "'", "\"", "\\", "^", "\n", "\r\n", ": ", ":", "=", ";", "Bearer ", T, "Cookie", "Authorization", "{", "}", "\"token\"", "$'", "ă", "\uD83D\uDE00", " ",
            "GET / HTTP/1.1\r\n", "HTTP/1.1 200 OK\r\n", "Set-Cookie: ", "fetch(", "Invoke-WebRequest ", "`", "\\u0041", "x-api-key", "\t", "\u0000", "a", "1"};
        long t0 = System.nanoTime();
        for (int i = 0; i < 40_000; i++) {
            StringBuilder b = new StringBuilder();
            for (int k = r.nextInt(14); k >= 0; k--) {
                b.append(bits[r.nextInt(bits.length)]);
            }
            for (LoginPaste.Item x : LoginPaste.read(b.toString()).items()) {
                assertFalse(x.rule().name().isEmpty() || x.rule().name().matches("(?s).*[\\r\\n:\\s].*") || x.rule().value().matches("(?s).*[\\r\\n].*"), b.toString());
            }
        }
        for (String big : List.of("a".repeat(2_000_000), "a=".repeat(500_000), "\"".repeat(200_000), "a=b; ".repeat(200_000), "{" + "\"a\":\"b\",".repeat(200_000), "curl " + "-H 'a: b' ".repeat(100_000),
                "x: y\n".repeat(200_000), "eyJ".repeat(300_000), "eyJa.eyJb.".repeat(100_000), " ".repeat(1_000_000) + "=", "a ".repeat(400_000) + "=", "fetch(" + "\"a\\".repeat(200_000))) {
            LoginPaste.read(big);
            LoginLook.session(List.of(set("Authorization", big)), NOW);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(ms < 20_000, ms + " ms");
    }

    /** The way the tokens were found before, on short texts of every kind. */
    @Test
    void theSameTokensAsBefore() {
        java.util.regex.Pattern was = java.util.regex.Pattern.compile("(eyJ[A-Za-z0-9_\\-]+\\.eyJ[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]*)");
        String[] bits = {"eyJ", "a", ".", "eyJb", ".eyJ", " ", "-", "_", "=", "ă", "%20", ".eyJc.", "\n"};
        Random r = new Random(7);
        int found = 0;
        for (int i = 0; i < 200_000; i++) {
            StringBuilder b = new StringBuilder();
            for (int k = r.nextInt(10); k >= 0; k--) {
                b.append(bits[r.nextInt(bits.length)]);
            }
            List<String> want = was.matcher(b).results().map(java.util.regex.MatchResult::group).toList();
            assertEquals(want, Jwt.tokens(b.toString()), b.toString());
            found += want.size();
        }
        assertTrue(found > 10_000, "" + found);
    }

    // ------------------------------------------------------------------ into a role
    @Test
    void theCookiesOfOneAccountOnly() {
        List<HeaderRule> both = List.of(set("Authorization", "Bearer x"), cookie("SESSION", "u"), cookie("lang", "en"));
        List<HeaderRule> only = LoginPaste.rules(both, true), some = LoginPaste.rules(both, false);
        assertEquals(List.of(set("Authorization", "Bearer x"), set("Cookie", "SESSION=u; lang=en")), only);
        assertEquals(both, some);
        byte[] crawl = "GET /me HTTP/1.1\r\nHost: a\r\nAuthorization: Bearer crawl\r\nCookie: SESSION=c; admin_session=c2\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1);
        String sent = new String(RoleRules.INSTANCE.build(crawl, only), StandardCharsets.ISO_8859_1);
        assertFalse(sent.contains("c2") || sent.contains("crawl"), sent);
        assertTrue(sent.contains("Cookie: SESSION=u; lang=en"), sent);
        assertTrue(new String(RoleRules.INSTANCE.build(crawl, some), StandardCharsets.ISO_8859_1).contains("admin_session=c2"));
    }

    @Test
    void aNewLoginTakesThePlaceOfTheOldOne() {
        List<HeaderRule> had = List.of(set("X-Tenant-ID", "7"), set("authorization", "Bearer old"), cookie("SESSION", "o"), cookie("lang", "vi"), set("X-Note", "n"));
        assertEquals(List.of(set("X-Tenant-ID", "7"), set("Authorization", "Bearer new"), cookie("SESSION", "o"), cookie("lang", "vi"), set("X-Note", "n")),
                LoginPaste.into(had, List.of(set("Authorization", "Bearer new"))));
        assertEquals(List.of(set("X-Tenant-ID", "7"), set("authorization", "Bearer old"), set("Cookie", "SESSION=n"), set("X-Note", "n")), LoginPaste.into(had, List.of(set("Cookie", "SESSION=n"))));
        assertEquals(List.of(off("Authorization")), LoginPaste.into(List.of(set("Authorization", "x"), new HeaderRule("AUTHORIZATION", "y", RuleMode.ADD)), List.of(off("Authorization"))), "never two of them");
        assertEquals(List.of(set("Cookie", "a=1"), cookie("b", "2")), LoginPaste.into(List.of(set("Cookie", "a=1")), List.of(cookie("b", "2"))));
        assertEquals(List.of(cookie("Sid", "1"), cookie("sid", "2")), LoginPaste.into(List.of(cookie("Sid", "1")), List.of(cookie("sid", "2"))), "cookies are told apart by capitals");
        assertEquals(had, LoginPaste.into(had, List.of()));
    }

    // ------------------------------------------------------------------ in words
    @Test
    void whatItLogsInWith() {
        assertEquals("", LoginLook.with(List.of()));
        assertEquals("Token", LoginLook.with(List.of(set("Authorization", "Bearer x"))));
        assertEquals("Mật khẩu (Basic)", LoginLook.with(List.of(set("authorization", "basic eA=="))));
        assertEquals("Token, X-Tenant-ID", LoginLook.with(List.of(set("Authorization", "Bearer x"), set("X-Tenant-ID", "7"))));
        assertEquals("Cookie JSESSIONID", LoginLook.with(List.of(cookie("JSESSIONID", "1"))));
        assertEquals("Token, 2 cookie", LoginLook.with(List.of(cookie("a", "1"), set("Authorization", "Bearer x"), cookie("b", "1"))));
        assertEquals("Cookie", LoginLook.with(List.of(set("Cookie", "a=1; b=2"))));
        assertEquals("Bỏ token và cookie", LoginLook.with(List.of(off("Authorization"), off("Cookie"))));
        assertEquals("Bỏ token", LoginLook.with(List.of(off("Authorization"))));
        assertEquals("Bỏ X-Api-Key, cookie sid", LoginLook.with(List.of(off("X-Api-Key"), new HeaderRule("sid", "", RuleMode.COOKIE_REMOVE))));
        assertEquals("Cookie sid", LoginLook.with(List.of(off("Authorization"), cookie("sid", "1"))), "what it gives counts more");
    }

    @Test
    void howLongItLasts() {
        List<HeaderRule> soon = List.of(set("Authorization", "Bearer " + jwt("{\"exp\":1800000480}"))), far = List.of(set("Authorization", "Bearer " + jwt("{\"exp\":1800002520}")));
        assertEquals(new LoginLook.Session(LoginLook.State.SOON, NOW + 480_000, "Còn 8 phút"), LoginLook.session(soon, NOW));
        assertEquals("Còn 42 phút", LoginLook.session(far, NOW).words());
        assertEquals(LoginLook.State.GOOD, LoginLook.session(far, NOW).state());
        assertEquals("Hết hạn", LoginLook.session(far, NOW + 2_520_000).words());
        assertEquals("Còn 1 giây", LoginLook.session(far, NOW + 2_519_001).words(), "never 0 while it still works");
        assertEquals("Còn 42 phút", LoginLook.session(List.of(cookie("t", jwt("{\"exp\":1800002520000}"))), NOW).words(), "milliseconds, in a cookie");
        assertEquals("Còn 42 phút", LoginLook.session(List.of(cookie("t", jwt("{\"exp\":\"1800002520\"}"))), NOW).words(), "as words");
        assertEquals("Còn 8 phút", LoginLook.session(List.of(far.get(0), cookie("s", jwt("{\"exp\":1800000480}"))), NOW).words(), "the first that ends");
        assertEquals("Còn 3 ngày", LoginLook.session(List.of(cookie("t", jwt("{\"exp\":" + (NOW / 1000 + 3 * 86_400 + 5) + "}"))), NOW).words());
        assertEquals("Còn 23 giờ", LoginLook.session(List.of(cookie("t", jwt("{\"exp\":" + (NOW / 1000 + 86_399) + "}"))), NOW).words());
        for (String odd : List.of("{\"exp\":null}", "{\"exp\":true}", "{\"exp\":-5}", "{\"exp\":\"mai\"}", "{\"exp\":1e300}", "{}", "[]", "{\"exp\":0}")) {
            assertEquals("Không rõ hạn", LoginLook.session(List.of(cookie("t", jwt(odd))), NOW).words(), odd);
        }
        assertEquals(LoginLook.State.NONE, LoginLook.session(List.of(), NOW).state());
        assertEquals(LoginLook.State.NONE, LoginLook.session(List.of(off("Authorization")), NOW).state());
        assertEquals(LoginLook.State.NONE, LoginLook.session(List.of(set("Accept-Language", "vi")), NOW).state());
        assertEquals(LoginLook.State.UNKNOWN, LoginLook.session(List.of(cookie("a", "b")), NOW).state());
        assertEquals(LoginLook.State.NONE, LoginLook.session(List.of(new HeaderRule("Authorization", "Bearer " + jwt("{\"exp\":1}"), RuleMode.REMOVE)), NOW).state(), "a value that is not sent has no end");
    }

    @Test
    void aSecretIsNeverShownInFull() {
        assertEquals("Bearer eyJh••••••••dXJl", LoginLook.mask("Bearer " + T));
        assertEquals("SUPP••••••••SION", LoginLook.mask("SUPPORT_LONG_SESSION"));
        for (String s : List.of("a", "secret", "12345678901")) {
            assertEquals("••••••••", LoginLook.mask(s), "a short one says nothing at all, not even its length");
        }
        assertEquals("", LoginLook.mask(""));
        assertEquals("", LoginLook.mask(null));
        String odd = "\uD83D\uDE00".repeat(20);
        assertEquals("\uD83D\uDE00".repeat(4) + "••••••••" + "\uD83D\uDE00".repeat(4), LoginLook.mask(odd), "no half characters");
        assertEquals("vi", LoginLook.shown(set("Accept-Language", "vi")));
        assertEquals("7", LoginLook.shown(set("X-Tenant-ID", "7")));
        assertFalse(LoginLook.shown(set("X-Api-Key", "0123456789abcdef")).contains("456789"));
        assertFalse(LoginLook.shown(cookie("lang", "0123456789abcdef")).contains("456789"));
        assertEquals("", LoginLook.shown(off("Authorization")));
        Random r = new Random(5);
        for (int i = 0; i < 20_000; i++) {
            StringBuilder b = new StringBuilder();
            for (int k = r.nextInt(60); k > 0; k--) {
                b.append((char) (33 + r.nextInt(90)));
            }
            String m = LoginLook.mask(b.toString());
            assertTrue(m.replace("•", "").length() <= 8 + 7, m);
        }
    }

    // ------------------------------------------------------------------ what is left of the crawl account
    @Test
    void theCrawlAccountMustNotGoAlong() {
        Set<String> crawl = LoginLook.carried("GET /me HTTP/1.1\r\nHost: a\r\nAuthorization: Bearer c\r\nCookie: SESSION=1; _ga=2; XSRF-TOKEN=3; lang=vi; ASP.NET_SessionId=4\r\nX-CSRF-Token: 5\r\nX-Api-Key: 6\r\n\r\nCookie: no=1");
        assertEquals(List.of("Authorization", "cookie SESSION", "cookie ASP.NET_SessionId", "X-Api-Key"), new ArrayList<>(crawl));
        assertEquals(List.of("cookie SESSION", "cookie ASP.NET_SessionId", "X-Api-Key"), LoginLook.left(crawl, List.of(set("authorization", "Bearer u"))));
        assertEquals(List.of("cookie ASP.NET_SessionId"), LoginLook.left(crawl, List.of(set("authorization", "x"), cookie("SESSION", "u"), off("x-api-key"))));
        assertEquals(List.of("Authorization", "X-Api-Key"), LoginLook.left(crawl, List.of(set("Cookie", "a=1"))));
        assertEquals(List.of(), LoginLook.left(crawl, List.of(off("Cookie"), off("Authorization"), off("X-API-KEY"))));
        assertEquals(new ArrayList<>(crawl), LoginLook.left(crawl, List.of(new HeaderRule("Authorization", "x", RuleMode.ADD))), "a second line does not take the first one away");
        assertEquals(Set.of(), LoginLook.carried("GET / HTTP/1.1\r\nHost: a\r\n\r\n"));
        assertEquals(Set.of(), LoginLook.carried(""));
        assertEquals(Set.of(), LoginLook.carried(null));
    }
}
