package themythofcrawl.ui;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V_15.11 what the web bridge lets out of Burp. */
class V1511WebBridgeTest {

    @Test
    void requestTextHidesTokensAndCookies() {
        String raw = "GET /api/v1/me?access_token=SYNTH123 HTTP/1.1\r\nHost: api.example.test\r\n"
                + "Authorization: Bearer synthetic.jwt.value\r\nCookie: sid=SYNTHCOOKIE; other=1\r\n\r\n";
        String out = WebBridge.text(raw.getBytes(StandardCharsets.ISO_8859_1));
        assertFalse(out.contains("synthetic.jwt.value"), out);
        assertFalse(out.contains("SYNTHCOOKIE"), out);
        assertFalse(out.contains("SYNTH123"), out);
        assertTrue(out.contains("Host: api.example.test"));
    }

    @Test
    void longBodiesAreCut() {
        byte[] big = ("POST /x HTTP/1.1\r\n\r\n" + "a".repeat(50_000)).getBytes(StandardCharsets.UTF_8);
        String out = WebBridge.text(big);
        assertTrue(out.length() < 13_000);
        assertTrue(out.contains("cắt bớt"));
        assertEquals("", WebBridge.text(null));
    }

    @Test
    void edtCallIsBoundedAndReturnsTheValue() throws Exception {
        assertEquals(42, (int) WebBridge.onEdt(() -> 42));
        assertTrue(WebBridge.WAIT_MS <= 5000, "a web thread never waits long on the EDT");
    }
}
