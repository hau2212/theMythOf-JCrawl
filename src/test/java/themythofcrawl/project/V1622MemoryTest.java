package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.store.Workspaces;

/** V_16.22: what was read of an API file is known as long as the API is there and its project is open, and not for the rest of the day. */
class V1622MemoryTest {
    @TempDir
    Path dir;

    private Path workspace(String name, int apis) throws Exception {
        Path w = dir.resolve(name);
        for (int i = 1; i <= apis; i++) {
            Path a = Files.createDirectories(w.resolve("apis").resolve("API_" + i));
            Files.writeString(a.resolve("meta.json"), "{\"gid\":" + i + ",\"method\":\"GET\",\"path\":\"/api/v1/thing/" + i + "\",\"host\":\"shop.example.test\"}");
        }
        return w;
    }

    private static List<ProjectData.ApiFact> read(Path w) {
        return ProjectData.loadAccount(new Workspaces.Info(w, "p", "A", "", 0, null, "A"), "A").apis();
    }

    @Test
    void anApiThatIsGoneIsForgottenAndTheOthersAreNotReadAgain() throws Exception {
        Path w = workspace("one", 5);
        List<ProjectData.ApiFact> first = read(w);
        assertEquals(5, ProjectData.remembered(w));
        Files.delete(w.resolve("apis/API_3/meta.json"));
        List<ProjectData.ApiFact> then = read(w);
        assertEquals(List.of(1, 2, 4, 5), then.stream().map(ProjectData.ApiFact::gid).toList());
        assertEquals(4, ProjectData.remembered(w));
        assertSame(first.get(4), then.get(3), "not read from the disk a second time");
        Files.writeString(w.resolve("apis/API_5/meta.json"), "{\"gid\":5,\"method\":\"DELETE\",\"path\":\"/api/v1/another/5\"}");
        assertEquals("DELETE", read(w).get(3).method(), "a file that changed is read again");
    }

    @Test
    void aWorkspaceThatIsNoLongerReadIsForgotten() throws Exception {
        Path old = workspace("old", 3), now = workspace("now", 2);
        read(old);
        Thread.sleep(20);
        long since = System.currentTimeMillis();
        List<ProjectData.ApiFact> kept = read(now);
        ProjectData.forgetFolders(since);
        assertEquals(-1, ProjectData.remembered(old));
        assertEquals(2, ProjectData.remembered(now));
        assertSame(kept.get(0), read(now).get(0));
        assertEquals(3, read(old).size(), "opened again: read again");
    }
}
