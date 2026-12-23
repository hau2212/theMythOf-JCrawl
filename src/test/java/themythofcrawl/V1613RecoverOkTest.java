package themythofcrawl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;

/**
 * V_16.13 (G4): workspaces written before V_16.13, where a resend put its 400 over the status while {@code orig.resp} still
 * held the captured 200. The 200 is offered back, never put back by itself, and survives whatever is done meanwhile.
 */
class V1613RecoverOkTest {
    static final byte[] OK = V1613KeepOkTest.resp(200, "{\"deleted\":1001}");
    static final byte[] BAD = V1613KeepOkTest.resp(400, "{\"loi\":1}");

    /** The files V_16.12 left behind: no first_ok, status and row of the resend, orig.resp from the capture. */
    static int oldWorkspace(Path dir, V1613KeepOkTest.Site site, boolean answered) throws Exception {
        return oldWorkspace(dir, site, answered, 400, BAD);
    }

    static int oldWorkspace(Path dir, V1613KeepOkTest.Site site, boolean answered, int status, byte[] bad) throws Exception {
        Engine e = V1613KeepOkTest.engine(site, dir);
        ApiGroup g = V1613KeepOkTest.capture(e, "DELETE", "/api/orders/1001", OK);
        site.answer = r -> answered ? bad : null;
        e.forceRawReplay(g, List.of(g.origResult()));
        V1613KeepOkTest.waitSends(e);
        int gid = g.gid();
        e.close();
        Path api = dir.resolve("apis").resolve(String.valueOf(gid));
        Path meta = api.resolve("meta.json");
        Map<String, Object> m = Json.parseObject(Files.readString(meta));
        m.remove("first_ok");
        m.remove("exchange");
        m.remove("versions");
        if (answered) {
            m.put("orig_status", status);
            m.put("orig_length", 9);
        } else {
            m.put("orig_status", null);
            m.put("orig_length", null);
        }
        Files.writeString(meta, Json.write(m), StandardCharsets.UTF_8);
        assertArrayEquals(OK, Files.readAllBytes(api.resolve("orig.resp")));
        site.sent.clear();
        return gid;
    }

    @Test
    void theLost200IsOfferedAndComesBackOnlyWhenAsked(@TempDir Path dir) throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        int gid = oldWorkspace(dir, site, true);
        for (int round = 0; round < 3; round++) {
            Engine e = V1613KeepOkTest.engine(site, dir);
            ApiGroup g = e.group(gid);
            assertTrue(g.recoverableOk(), "round " + round);
            assertEquals(400, g.origStatus(), "never changed by itself");
            assertArrayEquals(BAD, Blob.bytesOf(g.origResponse()), "what is shown is what the status says");
            assertArrayEquals(OK, Blob.bytesOf(g.firstOkResponse()));
            assertArrayEquals(OK, Blob.bytesOf(g.exchangeToPush().response()));
            g.setActiveIdNote("sua gi do " + round);
            e.touch(g);   // saved again in the new format
            e.close();
        }
        Engine e = V1613KeepOkTest.engine(site, dir);
        ApiGroup g = e.group(gid);
        assertTrue(e.restoreInitial2xx(g));
        e.close();
        e = V1613KeepOkTest.engine(site, dir);
        g = e.group(gid);
        assertFalse(g.recoverableOk());
        assertEquals(200, g.origStatus());
        assertEquals(200, g.origResult().status());
        assertArrayEquals(OK, Blob.bytesOf(g.origResponse()));
        assertEquals(1, g.versions().size());
        assertEquals(400, g.versions().get(0).exchange().status());
        assertArrayEquals(BAD, Blob.bytesOf(g.versions().get(0).exchange().response()));
        assertEquals(0, site.sent.size());
        e.close();
    }

    @Test
    void theLost200SurvivesAnEditAndAnotherFailedSend(@TempDir Path dir) throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        int gid = oldWorkspace(dir, site, true);
        Engine e = V1613KeepOkTest.engine(site, dir);
        ApiGroup g = e.group(gid);
        site.answer = r -> V1613KeepOkTest.resp(404, "{\"x\":2}");
        e.replaceIdAndSend(g, "1001", "3003", true, List.of(g.origResult()));
        V1613KeepOkTest.waitSends(e);
        for (int round = 0; round < 2; round++) {
            assertEquals(400, g.origStatus(), "an error does not replace the shown one");
            assertArrayEquals(BAD, Blob.bytesOf(g.origResponse()));
            assertArrayEquals(OK, Blob.bytesOf(g.firstOkResponse()));
            assertTrue(V1613KeepOkTest.text(g.firstOkRequest()).startsWith("DELETE /api/orders/1001 "));
            assertTrue(g.recoverableOk());
            e.close();
            e = V1613KeepOkTest.engine(site, dir);
            g = e.group(gid);
        }
        assertTrue(e.restoreInitial2xx(g));
        assertEquals("/api/orders/1001", g.path());
        e.close();
    }

    @Test
    void aResendThatNeverAnsweredIsRecoverableToo(@TempDir Path dir) throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        int gid = oldWorkspace(dir, site, false);
        for (int round = 0; round < 2; round++) {
            Engine e = V1613KeepOkTest.engine(site, dir);
            ApiGroup g = e.group(gid);
            assertTrue(g.recoverableOk());
            assertNull(g.origResponse());
            assertArrayEquals(OK, Blob.bytesOf(g.exchangeToPush().response()));
            g.setActiveIdNote("n" + round);
            e.touch(g);
            e.close();
        }
    }

    /** Seen with a workspace made by the released V_16.12: the session had expired, the resend was sent to the login page. */
    @Test
    void aRedirectToTheLoginPageLostThe200Too(@TempDir Path dir) throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        int gid = oldWorkspace(dir, site, true, 302, V1613KeepOkTest.resp(302, "{}"));
        Engine e = V1613KeepOkTest.engine(site, dir);
        ApiGroup g = e.group(gid);
        assertEquals(302, g.origStatus());
        assertTrue(g.recoverableOk());
        assertTrue(e.restoreInitial2xx(g));
        assertArrayEquals(OK, Blob.bytesOf(g.origResponse()));
        e.close();
    }

    @Test
    void anotherAccounts200IsNotTheLostOne(@TempDir Path dir) throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        Engine e = V1613KeepOkTest.engine(site, dir);
        ApiGroup g = V1613KeepOkTest.capture(e, "GET", "/api/admin", V1613KeepOkTest.resp(403, "{}"));
        e.replay(g, List.of(g.results().get(0)));
        V1613KeepOkTest.waitSends(e);
        assertFalse(g.recoverableOk(), "the crawl account never had a 200 here");
        assertEquals("USER", g.exchangeToPush().by(), "but a push may offer it, naming whose it is");
        e.close();
    }

    @Test
    void anErrorThatAlwaysWasAnErrorIsNotOffered(@TempDir Path dir) throws Exception {
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        Engine e = V1613KeepOkTest.engine(site, dir);
        int gid = V1613KeepOkTest.capture(e, "GET", "/api/x", V1613KeepOkTest.resp(404, "{}")).gid();
        int red = V1613KeepOkTest.capture(e, "GET", "/api/y", V1613KeepOkTest.resp(302, "{}")).gid();
        e.close();
        e = V1613KeepOkTest.engine(site, dir);
        assertFalse(e.group(gid).recoverableOk());
        assertFalse(e.group(gid).hasFirstOkSnapshot());
        assertFalse(e.group(red).recoverableOk());
        e.close();
    }
}
