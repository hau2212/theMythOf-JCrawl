package themythofcrawl.web;

import org.junit.jupiter.api.Test;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.ProxyInterceptQueue;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V_15.11 the short WCrawl names. */
class V1511WebNamesTest {

    @Test
    void everyVerdictHasAShortName() {
        Set<String> tones = Set.of("ok", "no", "ri", "ba", "wa", "na");
        List<String> old = List.of("Nghi BAC", "Vi phạm", "Khác nội dung", "Chưa rõ", "Đúng", "Bị chặn", "ID đã dùng", "Chưa gửi");
        for (AccessMatrix.Verdict v : AccessMatrix.Verdict.values()) {
            WebNames.Name n = WebNames.verdict(v);
            assertTrue(tones.contains(n.tone()), v + " tone");
            assertTrue(n.label().length() <= 13, v + " label is short: " + n.label());
            assertFalse(old.contains(n.label()), v + " still uses the old name " + n.label());
        }
        assertEquals("OK", WebNames.verdict(AccessMatrix.Verdict.SEEN_OK).label());
        assertEquals("Nghi lỗi", WebNames.verdict(AccessMatrix.Verdict.BAC).label());
        assertEquals("Lỗi quyền", WebNames.verdict(AccessMatrix.Verdict.VIOLATION).label());
        assertEquals("Chưa test", WebNames.verdict(null).label());
    }

    @Test
    void heldButtonsMapToTheSwingKinds() {
        assertEquals(ProxyInterceptQueue.ResolutionKind.FORWARD, WebNames.HELD_ACTIONS.get("pass"));
        assertEquals(ProxyInterceptQueue.ResolutionKind.FORWARD_QUIET, WebNames.HELD_ACTIONS.get("pass-quiet"));
        assertEquals(ProxyInterceptQueue.ResolutionKind.HOLD_AND_SPOOF, WebNames.HELD_ACTIONS.get("later"));
        assertEquals(ProxyInterceptQueue.ResolutionKind.DROP, WebNames.HELD_ACTIONS.get("cancel"));
        assertEquals(4, WebNames.HELD_ACTIONS.size());
        assertEquals("Cho qua", WebNames.held(ProxyInterceptQueue.ResolutionKind.FORWARD));
        assertEquals("Để sau", WebNames.held(ProxyInterceptQueue.ResolutionKind.HOLD_AND_SPOOF));
        assertEquals("Hủy request", WebNames.held(ProxyInterceptQueue.ResolutionKind.DROP));
    }

    @Test
    void serverStates() {
        assertEquals("Thiếu trên server", WebNames.server("MISSING").label());
        assertEquals("Đã có", WebNames.server("SYNCED").label());
        assertEquals("Chưa đọc", WebNames.server(null).label());
    }
}
