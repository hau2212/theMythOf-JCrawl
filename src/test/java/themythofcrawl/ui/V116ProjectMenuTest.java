package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Prefs;
import themythofcrawl.excel.PatternSuggest;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_11.6: Dự án mới / Mở dự án, no silent reuse of another Burp project's workspace, merge suggestions. */
class V116ProjectMenuTest {
    @Test
    void newProjectFolderRulesAndStartReason(@TempDir Path dir) {
        Prefs prefs = Prefs.memory();
        Workspaces w = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        w.setRoot(dir);
        FileStorage first = w.start("burp-1", "Shop");
        assertEquals(Workspaces.StartReason.NEW, w.lastStartReason());
        w.remember("burp-1", first);
        // another Burp project, never linked: the last workspace is only a guess
        Workspaces w2 = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        w2.setRoot(dir);
        w2.start("burp-2", "Bank");
        assertEquals(Workspaces.StartReason.LAST_ANY, w2.lastStartReason());

        Path cur = first.dir();
        Path prj = cur.getParent();
        assertNotNull(MainPanel.newProjectProblem(prj, cur), "the open project itself");
        assertNotNull(MainPanel.newProjectProblem(prj.resolve("sub"), cur), "inside the open project");
        assertNotNull(MainPanel.newProjectProblem(cur, cur), "a workspace folder");
        Path fresh = dir.resolve("BankProject");
        assertNull(MainPanel.newProjectProblem(fresh, cur));
        FileStorage b = w.createIn(fresh, "Bank", "system");
        assertEquals(fresh, b.dir().getParent());
        assertNotNull(MainPanel.newProjectProblem(fresh, cur), "already a project");
        w.createIn(fresh, "Bank", "staff");
        assertEquals(List.of("staff", "system"), Workspaces.inProject(fresh).stream().map(Workspaces.Info::name).toList());
        w.rememberProject(fresh);
        w.rememberProject(prj);
        assertEquals(prj.toAbsolutePath().normalize(), w.recentProjects().get(0).toAbsolutePath().normalize());
        assertEquals(2, w.recentProjects().size());
        assertTrue(Files.isDirectory(fresh.resolve("staff")));
    }

    @Test
    void suggestsWordIdPatterns() {
        List<String[]> apis = List.of(new String[] {"GET", "/api/u/alice/orders"}, new String[] {"GET", "/api/u/bob/orders"},
                new String[] {"GET", "/api/u/carol/orders"}, new String[] {"GET", "/api/list"}, new String[] {"POST", "/api/u/alice/orders"},
                new String[] {"GET", "/api/items"});
        List<PatternSuggest.Suggestion> s = PatternSuggest.suggest(apis, 2, Set.of());
        assertEquals("GET /api/u/{id}/orders", s.get(0).line());
        assertEquals(3, s.get(0).paths().size());
        assertTrue(s.stream().noneMatch(x -> x.line().startsWith("POST")), "one POST alone is no pattern");
        assertTrue(PatternSuggest.suggest(apis, 2, Set.of("GET /api/u/{id}/orders")).stream()
                .noneMatch(x -> x.line().equals("GET /api/u/{id}/orders")), "known patterns are not suggested again");
    }
}
