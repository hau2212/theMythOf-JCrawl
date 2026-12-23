package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.app.SaveHold;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.project.ProjectData;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.13 (P2): every way out of "ngừng lưu" keeps everything, and the status bar says when saving does not work. */
class V1613SaveHoldUiTest {
    @TempDir
    Path root;
    private Workspaces ws;
    private Engine engine;
    private MainPanel ui;
    private Path dir;

    @BeforeEach
    void open() throws Exception {
        Prefs prefs = Prefs.memory();
        ws = new Workspaces(prefs, null, null);
        ws.setRoot(root);
        FileStorage st = ws.create("DuAn", "admin");
        dir = st.dir();
        engine = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        engine.setRescue(() -> ws.copyBeside(Path.of(engine.workspaceLocation()), engine.workspaceName(), "chưa lưu"));
        engine.open(st);
        capture("/api/a");
        capture("/api/b");
        engine.flush();
        SwingUtilities.invokeAndWait(() -> ui = new MainPanel(engine, ws, new UiSmokeTest.HeadlessHost(), "p1"));
    }

    @AfterEach
    void close() throws Exception {
        SwingUtilities.invokeAndWait(() -> ui.dispose());
        engine.close();
    }

    private ApiGroup capture(String path) {
        return V1613KeepOkTest.capture(engine, "GET", path, V1613KeepOkTest.resp(200, "{\"p\":\"" + path + "\"}"));
    }

    private static List<String> paths(Engine e) {
        return e.groups().stream().map(ApiGroup::path).sorted().toList();
    }

    private List<String> onDisk(Path d) {
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), d);
        try {
            assertNull(e.saveHold());
            for (ApiGroup g : e.groups()) {
                assertTrue(g.origRequest() != null && g.origResponse() != null && g.origResponse().bytes().length > 0, g.path());
            }
            return paths(e);
        } finally {
            e.close();
        }
    }

    private SaveHoldDialog.Choice choice(int i) {
        return SaveHoldDialog.choices(ui).get(i);
    }

    private String alert() throws Exception {
        String[] t = new String[1];
        SwingUtilities.invokeAndWait(() -> {
            ui.tick(true);
            t[0] = ui.shell.alert.isVisible() ? ui.shell.alert.getText() : null;
        });
        return t[0];
    }

    private void otherWrites() throws Exception {
        Engine other = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), dir);
        V1613KeepOkTest.capture(other, "GET", "/api/ben-kia", V1613KeepOkTest.resp(200, "{}"));
        other.close();
    }

    @Test
    void changedElsewhereOpenTheDiskOneAndMineBecomesACopyBeside() throws Exception {
        assertNull(alert());
        otherWrites();
        capture("/api/cua-toi");
        assertEquals("Ngừng lưu: workspace bị nơi khác ghi", alert());
        choice(0).work().run();
        assertNull(engine.saveHold());
        assertEquals(List.of("/api/a", "/api/b", "/api/ben-kia"), paths(engine));
        List<Workspaces.Info> copies = Workspaces.copiesOf(dir);
        assertEquals(1, copies.size());
        assertEquals(List.of("/api/a", "/api/b", "/api/cua-toi"), onDisk(copies.get(0).dir()));
        // it is a copy, not one more web account of the project
        assertEquals(1, ProjectData.loadLocal(dir).size());
        SwingUtilities.invokeAndWait(() -> ui.workspaceOpened(ws.open(dir)));
        for (int i = 0; i < 100 && ui.unmergedCopies.isEmpty(); i++) {
            Thread.sleep(20);
        }
        assertEquals("Lưu ý khi mở workspace (1)", alert());
        SwingUtilities.invokeAndWait(() -> ui.notesSeen = SaveHoldDialog.notes(ui));
        assertNull(alert());
    }

    @Test
    void changedElsewhereGoOnWithMine() throws Exception {
        otherWrites();
        capture("/api/cua-toi");
        choice(1).work().run();
        assertNull(engine.saveHold());
        Path mine = Path.of(engine.workspaceLocation());
        assertFalse(mine.equals(dir));
        capture("/api/tiep");
        engine.flush();
        assertEquals(1, Workspaces.copiesOf(dir).size(), "one copy, not two");
        assertEquals(List.of("/api/a", "/api/b", "/api/ben-kia"), onDisk(dir));
        assertEquals(List.of("/api/a", "/api/b", "/api/cua-toi", "/api/tiep"), paths(engine));
    }

    @Test
    void unreadableTryAgainAndRebuild() throws Exception {
        engine.flush();
        byte[] good = Files.readAllBytes(dir.resolve("state.json"));
        for (String f : List.of("state.json", "state.1.json", "state.2.json", "state.3.json")) {
            Files.writeString(dir.resolve(f), "{");
        }
        engine.open(ws.open(dir));
        assertEquals(SaveHold.Kind.UNREADABLE, engine.saveHold().kind());
        assertEquals("Ngừng lưu: không đọc được state.json", alert());
        assertEquals("Vẫn chưa đọc được state.json", choice(0).work().run());
        Files.write(dir.resolve("state.json"), good);
        assertEquals("Đã đọc lại được workspace", choice(0).work().run());
        assertNull(alert());
        for (String f : List.of("state.json", "state.1.json", "state.2.json", "state.3.json")) {
            Files.writeString(dir.resolve(f), "{");
        }
        engine.open(ws.open(dir));
        assertTrue(choice(1).button().contains("2 API"), choice(1).button());
        choice(1).work().run();
        assertNull(engine.saveHold());
        assertEquals(List.of("/api/a", "/api/b"), paths(engine));
        engine.open(ws.open(dir));
        assertNull(engine.saveHold());
        assertEquals(List.of("/api/a", "/api/b"), paths(engine));
        assertTrue(Workspaces.copiesOf(dir).isEmpty(), "nothing was unsaved: no copy");
    }

    @Test
    void theFolderIsGoneSaveSomewhereElse() throws Exception {
        Files.move(dir, root.resolve("noi-khac"));
        capture("/api/c");
        assertEquals("Ngừng lưu: mất thư mục workspace", alert());
        assertEquals("Vẫn chưa thấy thư mục workspace", choice(0).work().run());
        choice(1).work().run();
        assertNull(engine.saveHold());
        assertEquals(List.of("/api/a", "/api/b", "/api/c"), paths(engine));
        ApiGroup c = engine.groups().stream().filter(g -> g.path().equals("/api/c")).findFirst().orElseThrow();
        assertTrue(new String(c.origResponse().bytes()).contains("/api/c"));
    }

    @Test
    void whatWasNotSavedIsRescuedWhenBurpCloses() throws Exception {
        Files.move(dir, root.resolve("noi-khac"));
        capture("/api/c");
        engine.close();
        try (Stream<Path> w = Files.walk(root)) {
            Path meta = w.filter(p -> p.getFileName().toString().equals("workspace.json") && p.toString().contains("chưa lưu")).findFirst().orElseThrow();
            Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), meta.getParent());
            assertTrue(paths(e).contains("/api/c"));
            e.close();
        }
    }
}
