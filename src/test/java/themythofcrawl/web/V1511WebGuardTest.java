package themythofcrawl.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V_15.11 the checks in front of the WCrawl web UI. */
class V1511WebGuardTest {

    @Test
    void hostMustBeLoopbackOnOurPort() {
        assertTrue(WebGuard.hostOk("127.0.0.1:5000", 5000));
        assertTrue(WebGuard.hostOk("localhost:5000", 5000));
        assertTrue(WebGuard.hostOk("LOCALHOST:5000", 5000));
        assertFalse(WebGuard.hostOk("127.0.0.1:5001", 5000));
        assertFalse(WebGuard.hostOk("evil.test:5000", 5000), "DNS rebinding: a foreign name pointing at 127.0.0.1");
        assertFalse(WebGuard.hostOk("127.0.0.1", 5000));
        assertFalse(WebGuard.hostOk(null, 5000));
    }

    @Test
    void postNeedsOurHeaderAndOurOrigin() {
        assertTrue(WebGuard.postOk("1", "http://127.0.0.1:5000", 5000));
        assertTrue(WebGuard.postOk("1", "http://localhost:5000", 5000));
        assertFalse(WebGuard.postOk(null, "http://127.0.0.1:5000", 5000), "a plain HTML form cannot add X-WCrawl");
        assertFalse(WebGuard.postOk("1", null, 5000));
        assertFalse(WebGuard.postOk("1", "null", 5000));
        assertFalse(WebGuard.postOk("1", "http://evil.test", 5000));
        assertFalse(WebGuard.postOk("1", "https://127.0.0.1:5000", 5000));
        assertFalse(WebGuard.postOk("1", "http://127.0.0.1:5001", 5000));
    }

    @Test
    void secretIsRandomAndComparedSafely() {
        String a = WebGuard.newSecret();
        String b = WebGuard.newSecret();
        assertEquals(64, a.length());
        assertNotEquals(a, b);
        assertTrue(WebGuard.same(a, a));
        assertFalse(WebGuard.same(a, b));
        assertFalse(WebGuard.same(null, a));
        assertFalse(WebGuard.same("", ""));
    }

    @Test
    void cookieIsHttpOnlyStrictAndPerPort() {
        String set = WebGuard.setCookie(5000, "abc");
        assertTrue(set.startsWith("wcrawl_5000=abc;"));
        assertTrue(set.contains("HttpOnly"));
        assertTrue(set.contains("SameSite=Strict"));
        assertTrue(WebGuard.cookieOk("x=1; wcrawl_5000=abc; y=2", 5000, "abc"));
        assertFalse(WebGuard.cookieOk("wcrawl_5001=abc", 5000, "abc"));
        assertFalse(WebGuard.cookieOk("wcrawl_5000=abd", 5000, "abc"));
        assertFalse(WebGuard.cookieOk(null, 5000, "abc"));
        assertNull(WebGuard.cookie("a=1", "b"));
    }

    @Test
    void cspAllowsOnlyOwnFilesAndNoFrames() {
        assertTrue(WebGuard.CSP.contains("default-src 'self'"));
        assertTrue(WebGuard.CSP.contains("frame-ancestors 'none'"));
        assertFalse(WebGuard.CSP.contains("unsafe-inline"));
        assertFalse(WebGuard.CSP.contains("unsafe-eval"));
        assertFalse(WebGuard.CSP.contains("http"));
    }
}
