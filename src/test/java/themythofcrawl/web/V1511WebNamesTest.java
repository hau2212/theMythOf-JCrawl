package themythofcrawl.web;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** V_15.11 what the page may do with a held request. V_16.21: in the words of Burp. */
class V1511WebNamesTest {

    @Test
    void heldButtonsMapToTheSwingKinds() {
        assertEquals(ResolutionKind.FORWARD, WebNames.HELD_ACTIONS.get("pass"));
        assertEquals(ResolutionKind.FORWARD_QUIET, WebNames.HELD_ACTIONS.get("pass-quiet"));
        assertEquals(ResolutionKind.HOLD_AND_SPOOF, WebNames.HELD_ACTIONS.get("later"));
        assertEquals(ResolutionKind.DROP, WebNames.HELD_ACTIONS.get("cancel"));
        assertEquals(4, WebNames.HELD_ACTIONS.size());
        assertEquals("Gửi tới site", WebNames.held(ResolutionKind.FORWARD));
        assertEquals("Gửi riêng", WebNames.held(ResolutionKind.FORWARD_QUIET));
        assertEquals("Giữ trên cây", WebNames.held(ResolutionKind.HOLD_AND_SPOOF));
        assertEquals("Hủy request", WebNames.held(ResolutionKind.DROP));
    }

    @Test
    void whatWasDoneSaysWhereTheRequestWent() {
        for (ResolutionKind k : ResolutionKind.values()) {
            String said = WebNames.done(k, "GET /api/cart");
            assertEquals(k == ResolutionKind.FORWARD, said.contains("tới site"), said);
            assertFalse(said.contains("server"), "the site is not the tracking server: " + said);
        }
    }
}
