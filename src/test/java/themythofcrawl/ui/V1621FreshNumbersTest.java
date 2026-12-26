package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.ApiNumbers;
import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;

/** V_16.21: a file that is made right after a capture says the number of the new APIs too, also before the project was read whole. */
class V1621FreshNumbersTest {
    private static List<String> blank(Engine e) {
        List<String> out = new ArrayList<>();
        for (ApiGroup g : e.groups()) {
            if (e.numbers().of(g).isBlank()) {
                out.add(g.method() + " " + g.path());
            }
        }
        return out;
    }

    @Test
    void aFileMadeRightAfterACaptureHasEveryNumber(@TempDir Path dir) throws Exception {
        ListWorld w = new ListWorld().bare(dir);
        try {
            w.idle();
            w.act(() -> {
                Engine e = w.t.engine;
                for (int i = 0; i < 40; i++) {
                    ListWorld.cap(e, ListWorld.PROD, "GET", "/api/v1/" + ListWorld.word(i) + "/things", 200);
                }
                new HereSheets(w.t.ui);
                assertEquals(List.of(), blank(e), "no tick of the page came in between");
            });
        } finally {
            w.close();
        }
    }

    /** The project says nothing yet: what builds the file from it gives the numbers first. */
    @Test
    void theProjectThatIsReadForTheFileGivesTheNumbers(@TempDir Path dir) throws Exception {
        ListWorld w = new ListWorld().bare(dir);
        try {
            w.idle();
            Engine e = w.t.engine;
            Map<Integer, String> before = new java.util.HashMap<>();
            w.act(() -> {
                e.groups().forEach(g -> before.put(g.gid(), e.numbers().of(g)));
                assertEquals(List.of(), blank(e));
                e.numbers().reset(true);                        // as when a workspace has just been opened
                assertFalse(blank(e).isEmpty(), "nobody knows the numbers yet");
            });
            w.t.ui.project.buildNow();
            w.act(() -> {
                assertEquals(List.of(), blank(e));
                e.groups().forEach(g -> assertEquals(before.get(g.gid()), e.numbers().of(g), g.method() + " " + g.path()));
                assertNotNull(ApiNumbers.ORDER);
            });
        } finally {
            w.close();
        }
    }
}
