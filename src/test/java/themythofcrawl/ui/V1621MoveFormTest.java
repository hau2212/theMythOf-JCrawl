package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.21: "Chuyển dự án sang thư mục khác" while the work goes on. */
@ExtendWith(NoHiddenErrors.class)
class V1621MoveFormTest {
    @TempDir
    Path dir;
    private Workspaces ws;
    private Engine engine;
    private MainPanel ui;
    private Path project, root;

    @BeforeEach
    void open() throws Exception {
        ws = new Workspaces(Prefs.memory(), null, null);
        ws.setRoot(Files.createDirectories(dir.resolve("cu")));
        root = Files.createDirectories(dir.resolve("moi"));
        FileStorage st = ws.create("DuAn", "admin");
        project = st.dir().getParent();
        engine = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        engine.open(st);
        capture("/api/a");
        FakeTracking.edt(() -> ui = new MainPanel(engine, ws, new UiSmokeTest.HeadlessHost(), "p1"));
        FakeTracking.edt(() -> {
            ui.project.config().name = "Dự án thử";
            ui.project.saveConfig("Đặt tên");
        });
    }

    @AfterEach
    void close() throws Exception {
        FakeTracking.edt(() -> ui.dispose());
        engine.close();
    }

    private ApiGroup capture(String path) {
        return V1613KeepOkTest.capture(engine, "GET", path, V1613KeepOkTest.resp(200, "{\"p\":\"" + path + "\"}"));
    }

    private static void until(BooleanSupplier ok) throws Exception {
        boolean[] b = {false};
        for (long end = System.currentTimeMillis() + 20_000; !b[0]; Thread.sleep(5)) {
            assertTrue(System.currentTimeMillis() < end, "takes too long");
            FakeTracking.edt(() -> b[0] = ok.getAsBoolean());
        }
    }

    private MoveForm form(String to) throws Exception {
        MoveForm[] f = {null};
        FakeTracking.edt(() -> {
            f[0] = new MoveForm(ui);
            f[0].root.setText(to);
        });
        return f[0];
    }

    private static List<String> paths(Engine e) {
        return e.groups().stream().map(ApiGroup::path).sorted().toList();
    }

    @Test
    void theWorkGoesOnInTheNewFolder() throws Exception {
        MoveForm f = form(root.toString());
        Path to = root.resolve(Workspaces.FOLDER).resolve("DuAn");
        FakeTracking.edt(() -> {
            assertEquals("Dự án sẽ nằm ở " + to, f.goes.getText());
            assertTrue(f.go.isEnabled());
            f.go.doClick(0);
            assertTrue(f.running());
            assertTrue(f.stop.isVisible() && !f.go.isVisible() && !f.root.isEnabled());
        });
        until(() -> !f.running());
        FakeTracking.edt(() -> {
            assertTrue(f.size.getText().startsWith("Từ giờ workspace"), f.size.getText());
            assertFalse(f.go.isVisible() || f.stop.isVisible());
            assertEquals(to.resolve("admin"), Path.of(engine.workspaceLocation()));
            assertEquals(to, ui.project.store().dir());
            assertEquals("Dự án thử", ui.project.config().name);
            assertEquals(root, ws.root());
        });
        capture("/api/sau");
        engine.flush();
        assertTrue(Files.isRegularFile(to.resolve("admin/state.json")));
        assertEquals(List.of("/api/a", "/api/sau"), paths(engine));
        Engine old = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), project.resolve("admin"));
        assertNull(old.saveHold(), "the old one is whole and nobody has it open");
        assertEquals(List.of("/api/a"), paths(old), "what comes later goes to the new one only");
        old.close();
    }

    /** The browser goes on while the project is copied: not one call is missing in the new place. */
    @Test
    void nothingCapturedMeanwhileIsLost() throws Exception {
        for (int i = 0; i < 400; i++) {
            Files.writeString(Files.createDirectories(project.resolve("sao-luu/" + i % 7)).resolve("f" + i), "x".repeat(3000));
        }
        AtomicBoolean on = new AtomicBoolean(true);
        int[] n = {0};
        Thread browser = new Thread(() -> {
            while (on.get()) {
                int i = n[0]++;
                String path = "/api/luc-chep/" + ListWorld.word(i / 3000) + "/" + ListWorld.word(i % 3000);
                engine.onProxyMessage(new Engine.Message(new themythofcrawl.model.Service("api.example.test", 443, true), V1613KeepOkTest.req("GET", path), V1613KeepOkTest.resp(200, "{\"p\":\"" + path + "\"}"), "https://api.example.test" + path));
                java.util.concurrent.locks.LockSupport.parkNanos(200_000);
            }
        }, "JCrawl-test-browser");
        browser.start();
        MoveForm f = form(root.toString());
        FakeTracking.edt(() -> f.go.doClick(0));
        until(() -> !f.running());
        int then = n[0];
        while (n[0] < then + 5) {
            Thread.sleep(2);
        }
        on.set(false);
        browser.join();
        assertTrue(engine.awaitCaptures(), "all are worked off");
        engine.flush();
        FakeTracking.edt(() -> assertTrue(f.size.getText().startsWith("Từ giờ"), f.size.getText()));
        assertTrue(engine.workspaceLocation().startsWith(root.toString()));
        assertEquals(n[0] + 1, engine.groups().size());
        engine.awaitCaptures();
        Path at = Path.of(engine.workspaceLocation());
        FakeTracking.edt(() -> ui.project.close());
        engine.open(new themythofcrawl.app.MemoryStorage());
        Engine again = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), at);
        assertEquals(n[0] + 1, again.groups().size(), "and they are on the disk");
        for (ApiGroup g : again.groups()) {
            assertTrue(g.origResponse() != null && new String(g.origResponse().bytes()).contains(g.path()), g.path());
        }
        again.close();
    }

    @Test
    void wrongPlacesAreSaidAtOnce() throws Exception {
        MoveForm f = form("");
        FakeTracking.edt(() -> {
            assertFalse(f.go.isEnabled());
            assertTrue(f.goes.getText().startsWith("Chọn thư mục mới"));
            f.root.setText("tuong-doi");
            assertEquals("Gõ đường dẫn đầy đủ, hoặc bấm Chọn thư mục.", f.goes.getText());
            f.root.setText(project.toString());
            assertTrue(f.goes.getText().contains("nằm trong chính dự án"), f.goes.getText());
            f.root.setText(dir.resolve("cu").toString());
            assertEquals("Dự án đang nằm ở đây rồi.", f.goes.getText());
            f.root.setText("\"" + root + "\"");
            assertTrue(f.go.isEnabled(), "a path copied from Windows has quotes");
        });
    }

    /** It fails in the middle: the old folder is in use as before, nothing is left at the new place. */
    @Test
    void whenItFailsEverythingIsAsBefore() throws Exception {
        MoveForm f = form(root.toString());
        FileStorage other = ws.createIn(project, "DuAn", "staff");
        assertNull(other.attach());
        FakeTracking.edt(() -> f.go.doClick(0));
        until(() -> !f.running());
        FakeTracking.edt(() -> {
            assertEquals("Dự án vẫn ở chỗ cũ, chưa mất gì.", f.size.getText());
            assertTrue(f.go.isVisible() && f.go.isEnabled(), "it can be tried again");
            assertEquals(project, ui.project.store().dir());
        });
        assertEquals(project.resolve("admin"), Path.of(engine.workspaceLocation()));
        assertFalse(Files.exists(root.resolve(Workspaces.FOLDER)));
        other.close();
        capture("/api/b");
        engine.flush();
        FakeTracking.edt(() -> f.go.doClick(0));
        until(() -> !f.running());
        assertEquals(root.resolve(Workspaces.FOLDER).resolve("DuAn/admin"), Path.of(engine.workspaceLocation()));
        assertEquals(List.of("/api/a", "/api/b"), paths(engine));
    }

    @Test
    void stopped() throws Exception {
        for (int i = 0; i < 3000; i++) {
            Files.writeString(project.resolve("f" + i), "x");
        }
        MoveForm f = form(root.toString());
        FakeTracking.edt(() -> f.go.doClick(0));
        until(() -> f.bar.getValue() > 0);
        FakeTracking.edt(() -> f.stop.doClick(0));
        until(() -> !f.running());
        FakeTracking.edt(() -> assertTrue(f.go.isVisible()));
        if (engine.workspaceLocation().startsWith(project.toString())) {
            try (Stream<Path> l = Files.list(root.resolve(Workspaces.FOLDER))) {
                assertEquals(0, l.count());
            }
        }
    }
}
