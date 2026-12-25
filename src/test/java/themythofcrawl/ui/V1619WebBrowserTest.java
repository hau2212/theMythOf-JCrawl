package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.export.ExportSpec;

/** V_16.19: the page "Bảng Excel" in a real browser: clicked, dragged and typed into. Needs Node with Playwright and its Chromium; without them it is left out. */
class V1619WebBrowserTest {
    @TempDir
    Path dir;

    private static boolean browser() throws Exception {
        try {
            Process p = WebSheetRun.node("-e", "require('playwright').chromium.launch().then((b) => b.close()).then(() => process.exit(0), () => process.exit(3))").start();
            try {
                return p.waitFor(40, TimeUnit.SECONDS) && p.exitValue() == 0;
            } finally {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
            }
        } catch (IOException e) {
            return false;                                                  // no node here
        }
    }

    @Test
    void aPictureIsMadeReadyForTheClient() throws Exception {
        Assumptions.assumeTrue(browser(), "no browser to try the page in");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        try (WebSheetRun x = new WebSheetRun(dir, 0, 0)) {
            assertEquals(0, x.script(Path.of("src/test/js/anh_gui_khach.js"), ExportSpec.ASK, new PrintStream(said, true, StandardCharsets.UTF_8)), () -> said.toString(StandardCharsets.UTF_8));
        }
    }

    /** V_16.20: every kind of file, every sheet of it, in both languages. */
    @Test
    void everyFileOpensAndIsWhatThePageShows() throws Exception {
        Assumptions.assumeTrue(browser(), "no browser to try the page in");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        try (WebSheetRun x = new WebSheetRun(dir, -1, 0)) {
            assertEquals(0, x.script(Path.of("src/test/js/moi_mau.js"), ExportSpec.TEAM, new PrintStream(said, true, StandardCharsets.UTF_8)), () -> said.toString(StandardCharsets.UTF_8));
        }
    }

    @Test
    @themythofcrawl.NoHiddenErrors.Expected                                // the page is told that Burp has gone in the end
    void everythingOnThePageDoesWhatItSays() throws Exception {
        Assumptions.assumeTrue(browser(), "no browser to try the page in");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        try (WebSheetRun x = new WebSheetRun(dir, 0, 0)) {
            assertEquals(0, x.script(Path.of("src/test/js/bang_excel.js"), ExportSpec.TEAM, new PrintStream(said, true, StandardCharsets.UTF_8)), () -> said.toString(StandardCharsets.UTF_8));
        }
    }
}
