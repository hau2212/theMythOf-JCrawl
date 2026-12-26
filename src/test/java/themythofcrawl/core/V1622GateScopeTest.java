package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** V_16.22: "Trừ ra" and the other ways to narrow what the gate looks at. What is left out goes to the site, so nothing may be left out by mistake. */
class V1622GateScopeTest {
    /** In the scope of Burp and in the file, or in neither. */
    private record Facts(boolean inBurpScope, boolean inExcel) implements GateScope.Facts {
    }

    private static boolean out(String exclude, String host, int port, String path) {
        Config c = new Config();
        c.gateExclude = exclude;
        GateScope s = GateScope.of(c);
        return s.active() && s.rejects(host, port, path, new Facts(true, true)) != null;
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "cdn.shop.vn|cdn.shop.vn|/a|true", "cdn.shop.vn|shop.vn|/a|false", "cdn.shop.vn|cdn.shop.vn.evil.test|/a|false",
        "/health|shop.vn|/health|true", "/health|shop.vn|/health/live|true", "/health|shop.vn|/healthy|false", "/health|shop.vn|/api/health|false",
        "/health|other.vn|/health?x=1|true",
        "shop.vn/health|shop.vn|/health|true", "shop.vn/health|shop.vn|/api/orders|false", "shop.vn/health|other.vn|/health|false",
        "shop.vn/|shop.vn|/api/orders|true", "shop.vn/*|shop.vn|/api/orders|true", "shop.vn/**|shop.vn|/|true", "shop.vn/*|other.vn|/api|false",
        "https://shop.vn/health|shop.vn|/health|true", "https://shop.vn/health|shop.vn|/api|false",
        "*.css|shop.vn|/a/b.css|true", "*.css|shop.vn|/a/b.css?v=2|true", "*.css|shop.vn|/a/b.css/x|false", "*.css|shop.vn|/api/css|false",
        "*.shop.vn|cdn.shop.vn|/a|true", "*.shop.vn|cdn.shop.vn|/a.js|true", "*.shop.vn|shop.com|/a|false",
        "/|shop.vn|/|true", "/|shop.vn|/api/orders|false", "/*|shop.vn|/api/orders|true",
        "?x|shop.vn|/api/orders|false", "#x|shop.vn|/api/orders|false", "' , ;'|shop.vn|/api/orders|false",
        "shop.vn:8443|shop.vn|/a|false", "shop.vn:443|shop.vn|/a|true",
        "/api/*/view|shop.vn|/api/5/view|true", "/api/*/view|shop.vn|/api/5/delete|false",
    })
    void whatIsLeftOut(String exclude, String host, String path, boolean left) {
        assertEquals(left, out(exclude, host, 443, path), exclude + " and " + host + path);
    }

    @Test
    void severalAtOnceInAnyWriting() {
        for (String raw : List.of("/health, *.css, cdn.shop.vn", "/health\n*.css\ncdn.shop.vn", "/health;*.css;;cdn.shop.vn;", "  /health ,\n *.css , cdn.shop.vn  ")) {
            assertEquals(List.of("/health", "*.css", "cdn.shop.vn"), GateScope.lines(raw), raw);
            assertEquals(true, out(raw, "cdn.shop.vn", 443, "/api/a"));
            assertEquals(true, out(raw, "shop.vn", 443, "/health"));
            assertEquals(true, out(raw, "shop.vn", 443, "/m/a.css"));
            assertEquals(false, out(raw, "shop.vn", 443, "/api/orders"));
        }
    }

    /** Very hard: whatever is typed, a request is left out only when some entry shares something with it. */
    @Test
    void nonsenseLetsNothingThrough() {
        String chars = "ab./*?#:%[](){}+^$|\\- ,;\n";
        Random r = new Random(5);
        for (int i = 0; i < 60_000; i++) {
            StringBuilder b = new StringBuilder();
            for (int n = r.nextInt(9); n > 0; n--) {
                b.append(chars.charAt(r.nextInt(chars.length())));
            }
            String raw = b.toString();
            boolean left = out(raw, "xyz.test", 443, "/qq/orders");
            if (left) {
                assertEquals(true, raw.contains("*"), "only a star can mean this request: [" + raw + "]");
            }
        }
    }

    @Test
    void nothingTypedIsNoLimit() {
        assertEquals(false, GateScope.of(new Config()).active());
        assertNull(GateScope.of(new Config()).rejects("a", 1, "/", new Facts(false, false)));
    }
}
