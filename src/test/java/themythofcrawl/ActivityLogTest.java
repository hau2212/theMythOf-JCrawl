package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.core.ActivityLog;

/** V_8.2: the activity log masks secrets before storing and keeps clicks / errors in order. */
class ActivityLogTest {
    /** V_16.21: every value goes whole, whatever its field or header is called and however it is written. */
    @Test
    @Speed
    void wholeValuesOfAnySecretFieldOrHeader() {
        for (String one : List.of("{\"token\":\"BIMAT-1\"}", "{\"accessToken\" : \"BIMAT 1, 2} x\"}", "{\"new_password\":\"a\\\"BIMAT\",\"x\":1}", "{\"pwd\":\"BIMAT\\\\\"}",
                "{\"csrfToken\":\"BIMAT", "{\"sessionId\":987654321}", "{\"body\":\"{\\\"token\\\":\\\"BIMAT\\\",\\\"y\\\":1}\"}", "token=BIMAT&x=1",
                "GET / HTTP/1.1\r\nX-Access-Token: BIMAT\r\nHost: a", "Cookie: a=1; b=BIMAT; c=BIMAT", "X-Auth: BIMAT 2 BIMAT", "Authorization: Digest a=1, b=BIMAT")) {
            String red = ActivityLog.redact(one);
            assertFalse(red.contains("BIMAT") || red.contains("987654321"), red);
            assertEquals(1, red.split("đã che", -1).length - 1, "said once: " + red);
            assertEquals(red, ActivityLog.redact(red), "hiding it again changes nothing");
        }
        assertEquals("{\"password\":\"[đã che]\",\"x\":1}", ActivityLog.redact("{\"password\":\"my pass, word\",\"x\":1}"), "what comes after it stays");
        for (String keep : List.of("{\"tokenType\":\"none\",\"hasToken\":true,\"token\":null,\"password\":\"\"}", "{\"passwordChangedAt\":\"2026-01-02\"}", "Host: token.example.test", "Lỗi 3 ở API 12")) {
            assertEquals(keep, ActivityLog.redact(keep));
        }
        String big = ("{\"ten\":\"Khách hàng\",\"token\":\"abc\\\"d\",\"n\":12},").repeat(40_000);
        long t = System.nanoTime();
        assertFalse(ActivityLog.redact(big).contains("abc"));
        long ms = (System.nanoTime() - t) / 1_000_000;
        assertTrue(ms < 4_000, ms + " ms");
        assertTrue(ActivityLog.redact("\"token\":\"" + "\\\\".repeat(300_000)).length() < 40);
    }

    @Test
    void secretsAreMasked() {
        String raw = "Authorization: Bearer abcdefghijklmnop123 Cookie: SESSION=xyz; other=1 "
                + "jwt eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0In0.sig123 {\"password\":\"hunter2\"} /api?token=SECRET123&x=1";
        String red = ActivityLog.redact(raw);
        assertFalse(red.contains("abcdefghijklmnop123"), red);
        assertFalse(red.contains("SESSION=xyz"), red);
        assertFalse(red.contains("eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0In0"), red);
        assertFalse(red.contains("hunter2"), red);
        assertFalse(red.contains("SECRET123"), red);
        assertTrue(red.contains("x=1"), red);
    }

    @Test
    @NoHiddenErrors.Expected
    void eventsAreKeptAndWrittenToWorkspace(@TempDir Path dir) throws Exception {
        ActivityLog.clear();
        ActivityLog.ui("Bấm: Gửi lại [tab Cây]");
        ActivityLog.ui("Bấm: Gửi lại");   // same click seen by a second hook
        ActivityLog.add(ActivityLog.Kind.SEND, "API #3 DELETE /api/orders/91 · R1 -> 200", "");
        ActivityLog.error("Lỗi khi bấm \"X\"", new IllegalStateException("boom"));
        // (other tests' background threads may add events too: check ours, not exact totals)
        List<ActivityLog.Event> ev = ActivityLog.recent(4000);
        assertEquals(1, ev.stream().filter(x -> x.text().startsWith("Bấm: Gửi lại")).count(), "one click, two hooks -> one event");
        assertTrue(ev.stream().anyMatch(x -> x.kind() == ActivityLog.Kind.ERROR && x.detail().contains("IllegalStateException")));
        ActivityLog.persistTo(dir);
        List<String> lines = Files.readAllLines(dir.resolve("activity.jsonl"));
        assertTrue(lines.stream().anyMatch(l -> l.contains("DELETE /api/orders/91")), lines.toString());
        assertTrue(lines.stream().anyMatch(l -> l.contains("\"kind\":\"ERROR\"")), lines.toString());
    }

    @Test
    void timingHabitsAndJsonl() throws Exception {
        ActivityLog.clear();
        for (int i = 0; i < 3; i++) {
            ActivityLog.ui("Menu: Gửi lại");
            ActivityLog.timed("Menu: Gửi lại", 5);
            Thread.sleep(450);   // past the same-label dedup window
            ActivityLog.ui("Bấm: Chỉ vai trò");
            ActivityLog.timed("Bấm: Chỉ vai trò", 420);
            Thread.sleep(450);
        }
        assertTrue(ActivityLog.habits(5).stream().anyMatch(h -> h.getKey().equals("Menu: Gửi lại, rồi Bấm: Chỉ vai trò") && h.getValue() >= 3),
                ActivityLog.habits(5).toString());
        long[] u = ActivityLog.usage().get("Bấm: Chỉ vai trò");
        assertEquals(3, u[0]);
        assertTrue(u[2] >= 420, "the slowest time is kept");
        assertTrue(ActivityLog.recent(4000).stream().anyMatch(e -> e.kind() == ActivityLog.Kind.SLOW), "clicks >= 300 ms are SLOW");
        assertTrue(ActivityLog.jsonl(50).contains("\"ms\":420"));
    }
}
