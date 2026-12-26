package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import themythofcrawl.app.Engine;

/**
 * V_16.12: the held-request gate and the request composer moved out of {@code Engine} into package-private classes.
 * Engine keeps every public method the UI and the Burp hooks call and does not grow back. V_16.21: the two nobody called any more
 * (sendLateHeld, includeInBurpScope) are only in the gate itself now.
 */
class V1612EngineSplitTest {

    @Test
    void partsAreInternalAndEngineKeepsItsPublicMethods() throws Exception {
        for (String n : List.of("themythofcrawl.app.HeldGate", "themythofcrawl.app.RequestComposer")) {
            Class<?> c = Class.forName(n);
            assertTrue(Modifier.isFinal(c.getModifiers()), n + " final");
            assertFalse(Modifier.isPublic(c.getModifiers()), n + " stays inside the app package");
        }
        List<String> kept = List.of("releaseHeld", "releaseNote", "sendReleased", "scopeCheckBeforeSend",
                "setScopeAsk", "loggerBlindReason", "urlOrigin", "tapProxy", "setProxyTap",
                "setReleasedTap", "sendAdHocRequest", "updateApiRequestFromComposer", "restoreCapturedRequest",
                "cloneApiFromComposer", "pushRawToRepeater");
        List<String> pub = Arrays.stream(Engine.class.getMethods()).filter(m -> m.getDeclaringClass() == Engine.class)
                .map(Method::getName).toList();
        for (String k : kept) {
            assertTrue(pub.contains(k), "Engine still has public " + k);
        }
        assertEquals(2, Arrays.stream(Engine.class.getMethods()).filter(m -> m.getName().equals("releaseHeld")).count());
    }

    @Test
    void delegatesGiveTheSameAnswers() {
        assertEquals("https://api.example.test/", Engine.urlOrigin("https://api.example.test/a/b?c=1"));
        assertEquals("http://h.test:8080/", Engine.urlOrigin("http://h.test:8080"));
        assertNull(Engine.urlOrigin("not a url"));
        assertNull(Engine.urlOrigin(null));
    }

    @Test
    void engineDoesNotGrowBack() throws Exception {
        Path src = Path.of("src/main/java/themythofcrawl/app/Engine.java");
        if (!Files.exists(src)) {
            return;   // run from another directory: nothing to measure
        }
        long lines = Files.readAllLines(src).size();
        assertTrue(lines < 5200, "Engine.java has " + lines + " lines; move new work into its own class (was 5444 in V_15.12)");
    }
}
