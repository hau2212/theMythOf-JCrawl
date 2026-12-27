package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.NoHiddenErrors;
import themythofcrawl.Speed;
import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: "Mở dự án" (list, find, open, delete workspaces) and "Dự án mới". */
@ExtendWith(NoHiddenErrors.class)
class V1621WorkspacesFormTest {
    @TempDir
    Path dir;
    private Workspaces ws;
    private Engine engine;
    private MainPanel ui;
    private Path open;
    private final List<String> said = new ArrayList<>(), asked = new ArrayList<>();
    private boolean closed, yes = true;

    @BeforeEach
    void open() throws Exception {
        ws = new Workspaces(Prefs.memory(), null, null);
        ws.setRoot(Files.createDirectories(dir.resolve("goc")));
        FileStorage st = ws.create("Cửa hàng", "admin");
        open = st.dir().toAbsolutePath().normalize();
        engine = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        engine.open(st);
        V1613KeepOkTest.capture(engine, "GET", "/api/a", V1613KeepOkTest.resp(200, "{}"));
        engine.flush();
        edt(() -> {
            ui = new MainPanel(engine, ws, new UiSmokeTest.HeadlessHost(), "p1");
            ui.setConfirmHook(q -> asked.add(q) && yes);
        });
    }

    @AfterEach
    void close() throws Exception {
        edt(() -> ui.dispose());
        engine.close();
    }

    private interface Act {
        void run() throws Exception;
    }

    private static void edt(Act r) throws Exception {
        FakeTracking.edt(() -> {
            try {
                r.run();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static void until(BooleanSupplier ok) throws Exception {
        boolean[] b = {false};
        for (long end = System.currentTimeMillis() + 20_000; !b[0]; Thread.sleep(5)) {
            assertTrue(System.currentTimeMillis() < end, "takes too long");
            edt(() -> b[0] = ok.getAsBoolean());
        }
    }

    private TeamForm.Frame frame() {
        return new TeamForm.Frame() {
            @Override
            public void say(String text, Function<Theme, Theme.Token> tone) {
                said.add(text);
            }

            @Override
            public <T> void work(String doing, Callable<T> work, Consumer<T> done) {
                try {
                    done.accept(work.call());
                } catch (Exception e) {
                    said.add("Lỗi: " + DialogFrame.message(e));
                }
            }

            @Override
            public void close() {
                closed = true;
            }
        };
    }

    private WorkspacesForm form() throws Exception {
        WorkspacesForm[] f = {null};
        edt(() -> f[0] = new WorkspacesForm(ui, frame()));
        until(() -> !f[0].table.ids().isEmpty());
        return f[0];
    }

    private String last() {
        return said.isEmpty() ? "" : said.get(said.size() - 1);
    }

    /** What is behind it: two workspaces that look the same in a list of names, one of them full of work. */
    @Test
    void theOneThatWasPickedIsDeletedAndNoOther() throws Exception {
        Path a = ws.create("Kho", "staff").dir(), b = ws.create("Kho", "staff").dir();
        Files.createDirectories(a.resolve("apis/1"));
        Files.createDirectories(b.resolve("apis/1"));
        Files.createDirectories(b.resolve("apis/2"));
        assertEquals(Workspaces.info(a).name(), Workspaces.info(b).name());
        WorkspacesForm f = form();
        edt(() -> {
            assertEquals(3, f.table.ids().size());
            assertTrue(f.table.pick(b.toAbsolutePath().normalize().toString()));
            assertTrue(f.delete.isEnabled());
            yes = false;
            f.delete.doClick(0);
            assertTrue(Files.isDirectory(b), "Hủy leaves it");
            yes = true;
            f.delete.doClick(0);
        });
        assertTrue(asked.get(0).startsWith("Xóa vĩnh viễn workspace staff?") && asked.get(0).contains(b.toString()) && asked.get(0).contains("2 API"), asked.get(0));
        assertTrue(Files.isDirectory(a.resolve("apis/1")));
        assertFalse(Files.exists(b));
        assertEquals(List.of(a.getFileName().toString()), names(a.getParent()), "nothing is left beside it");
        assertEquals("Đã xóa 1 workspace.", last());
        edt(() -> assertEquals(List.of(open.toString(), a.toAbsolutePath().normalize().toString()), f.table.ids()));
    }

    private static List<String> names(Path in) throws Exception {
        try (var s = Files.list(in)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void whatIsOpenIsNeverDeleted() throws Exception {
        FileStorage other = ws.create("Kho", "dang-dung");
        other.saveState("{}");
        assertEquals(null, other.attach());                  // as another Burp would hold it
        Path free = ws.create("Kho", "ranh").dir().toAbsolutePath().normalize(), held = other.dir().toAbsolutePath().normalize();
        Path link = Files.createSymbolicLink(open.getParent().resolve("loi-tat"), open);
        WorkspacesForm f = form();
        edt(() -> {
            f.table.pick(open.toString());
            assertFalse(f.delete.isEnabled() || f.go.isEnabled());
            assertEquals("Không xóa được workspace đang mở", f.delete.getToolTipText());
            f.delete();
            f.go();
            assertTrue(asked.isEmpty() && !closed);
            f.table.pickAll(List.of(held.toString(), free.toString()));
            assertFalse(f.delete.isEnabled(), "the open one is still among them");
            f.table.table.clearSelection();
            f.table.pickAll(List.of(held.toString(), free.toString()));
            assertEquals("Xóa 2 workspace...", f.delete.getText());
            f.delete.doClick(0);
        });
        assertTrue(Files.isRegularFile(held.resolve(FileStorage.STATE)));
        assertFalse(Files.exists(free));
        assertEquals("Đã xóa 1 workspace. dang-dung: Workspace này đang mở ở một cửa sổ Burp khác. Đóng ở đó trước.", last());
        edt(() -> {
            assertTrue(f.table.pick(link.toString()), "" + f.table.ids());
            f.delete();
        });
        assertTrue(last().contains("đây là workspace đang mở, qua một đường dẫn khác"), last());
        assertTrue(Files.isRegularFile(open.resolve(FileStorage.META)));
        other.close();
        ws.delete(held);
        assertFalse(Files.exists(held));
        assertThrows(IllegalArgumentException.class, () -> ws.delete(dir), "only a workspace");
    }

    @Test
    void theListIsFilteredAndOpens() throws Exception {
        Path kho = ws.create("Kho", "staff").dir().toAbsolutePath().normalize();
        Path copy = ws.copyBeside(open, "admin", "chưa lưu").dir().toAbsolutePath().normalize(), backup = ws.copyBeside(open, "admin", "trước khi gộp", true).dir().toAbsolutePath().normalize();
        WorkspacesForm f = form();
        edt(() -> {
            assertEquals(4, f.table.ids().size());
            assertEquals(open.toString(), f.table.ids().get(0), "the open project comes first, its copies last");
            assertEquals(open.toString(), f.table.current());
            assertEquals("4 workspace", f.count.getText());
            assertEquals("admin đang mở", cell(f, open, 0));
            assertTrue(cell(f, copy, 0).endsWith("bản chưa gộp lại"), cell(f, copy, 0));
            assertTrue(cell(f, backup, 0).endsWith("bản giữ trước khi gộp"), cell(f, backup, 0));
            assertEquals("1", cell(f, open, 1));
            f.search.setText("kho");
            assertEquals(List.of(kho.toString()), f.table.ids());
            assertEquals("1 trên 4 workspace", f.count.getText());
            f.search.setText("không có đâu");
            assertTrue(f.table.ids().isEmpty() && !f.go.isEnabled() && !f.delete.isEnabled());
            f.search.setText("STAFF");
            f.table.pick(kho.toString());
            assertTrue(f.go.isEnabled());
            f.go.doClick(0);
            assertTrue(closed);
            assertEquals(kho, Path.of(engine.workspaceLocation()).toAbsolutePath().normalize());
            assertEquals(kho.getParent(), ws.recentProjects().get(0));
        });
    }

    private static String cell(WorkspacesForm f, Path row, int c) {
        for (int r = 0; r < f.table.table.getRowCount(); r++) {
            f.table.table.setRowSelectionInterval(r, r);
            if (row.toString().equals(f.table.current())) {
                return String.valueOf(f.table.table.getValueAt(r, c));
            }
        }
        return "";
    }

    @Test
    void theDiskIsSearchedAndCanBeStopped() throws Exception {
        Path far = Files.createDirectories(dir.resolve("o-khac/viec/nam-ngoai"));
        Workspaces old = new Workspaces(Prefs.memory(), null, null);
        old.setRoot(far);
        Path found = old.create("Ngân hàng", "gdv").dir().toAbsolutePath().normalize();
        Workspaces hidden = new Workspaces(Prefs.memory(), null, null);
        hidden.setRoot(Files.createDirectories(dir.resolve("o-khac/node_modules")));
        hidden.create("Rác", "x");
        Files.createSymbolicLink(far.resolve("vong"), dir.resolve("o-khac"));                // goes round and round
        for (int i = 0; i < 300; i++) {
            Files.createDirectories(dir.resolve("o-khac/nhieu/" + i + "/a/b"));
        }
        WorkspacesForm f = form();
        edt(() -> {
            assertEquals(1, f.table.ids().size());
            f.scan(List.of(dir.resolve("o-khac"), dir.resolve("khong-co")));
            assertTrue(f.searching());
            assertEquals("Dừng tìm", f.scan.getText());
        });
        until(() -> !f.searching());
        edt(() -> {
            assertEquals(List.of(open.toString(), found.toString()), f.table.ids());
            assertTrue(last().endsWith("thư mục. Thấy thêm 1 workspace."), last());
            assertEquals("Tìm thêm trên máy", f.scan.getText());
            f.scan(List.of(dir.resolve("o-khac")));
            f.scan.doClick(0);
            assertFalse(f.searching());
            assertFalse(f.scan.isEnabled());
        });
        until(f.scan::isEnabled);
        edt(() -> {
            assertEquals("Đã dừng. Không thấy thêm workspace nào.", last());
            f.scan(List.of(dir.resolve("o-khac")));
            f.close();
        });
    }

    @Test
    void anyFolderCanBeOpened() throws Exception {
        Workspaces old = new Workspaces(Prefs.memory(), null, null);
        old.setRoot(Files.createDirectories(dir.resolve("usb")));
        Path one = old.create("Ngân hàng", "gdv").dir().toAbsolutePath().normalize(), two = old.create("Ngân hàng", "ksv").dir().toAbsolutePath().normalize(), three = old.create("Bảo hiểm", "x").dir().toAbsolutePath().normalize();
        Files.createDirectories(dir.resolve("trong"));
        WorkspacesForm f = form();
        edt(() -> {
            f.folder(dir.resolve("trong"));
            assertTrue(last().startsWith("Lỗi: Không có workspace nào trong") && !closed, last());
            f.folder(dir.resolve("usb"));
            assertTrue(f.table.ids().containsAll(List.of(one.toString(), two.toString(), three.toString())));
            assertTrue(last().startsWith("Có 3 workspace") && !closed, last());
            ui.uiPrefs.set("tmoc.project.last." + two.getParent(), two.toString());
            f.folder(two.getParent());
            assertTrue(closed);
            assertEquals(two, Path.of(engine.workspaceLocation()).toAbsolutePath().normalize(), "the one used last");
        });
    }

    @Test
    @Speed
    void manyWorkspacesStayQuick() throws Exception {
        for (int p = 0; p < 60; p++) {
            for (int i = 0; i < 25; i++) {
                ws.create("Dự án " + p, "tài khoản " + i);
            }
        }
        WorkspacesForm f = form();
        edt(() -> assertEquals(1501, f.table.ids().size()));
        long[] best = {Long.MAX_VALUE};
        edt(() -> {
            for (int k = 0; k < 10; k++) {
                long at = System.nanoTime();
                f.search.setText("khoản " + k);
                best[0] = Math.min(best[0], System.nanoTime() - at);
            }
        });
        assertTrue(best[0] < 100_000_000L, best[0] / 1_000_000 + " ms");
    }

    // ------------------------------------------------------------------ a new one
    @Test
    void aNewProjectGetsItsOwnFolder() throws Exception {
        edt(() -> {
            NewProjectForm f = new NewProjectForm(ui, frame());
            assertEquals("Đặt tên cho dự án.", f.goes.getText());
            assertFalse(f.go.isEnabled());
            f.name.setText("Ngân hàng: thử/nghiệm");
            assertEquals(ws.base().resolve("Ngân hàng_ thử_nghiệm").toString(), f.folder.getText(), "the folder follows the name");
            assertTrue(f.go.isEnabled());
            f.name.setText("con");
            assertEquals("_con", Path.of(f.folder.getText()).getFileName().toString(), "a name Windows does not allow");
            f.name.setText("cửa hàng");
            f.folder.setText(open.getParent().toString());
            assertEquals("Thư mục này là của dự án đang mở. Chọn thư mục khác để hai dự án không trộn vào nhau.", f.goes.getText());
            f.folder.setText(open.getParent().resolve("con").toString());
            assertFalse(f.go.isEnabled(), "inside the open project");
            f.folder.setText("tuong/doi");
            assertFalse(f.go.isEnabled());
            Path full = Files.createDirectories(dir.resolve("tai-lieu"));
            Files.writeString(full.resolve("ghi-chu.txt"), "của tôi");
            f.folder.setText(full.toString());
            assertEquals(full.resolve("cửa hàng"), f.target(), "beside the files of the user, not among them");
            f.name.setText("Bảo hiểm");
            assertEquals(full.toString(), f.folder.getText(), "a chosen folder stays");
            Path empty = Files.createDirectories(dir.resolve("trong"));
            f.folder.setText(empty.toString());
            assertEquals(empty, f.target());
            f.account.setText(" ");
            assertFalse(f.go.isEnabled());
            f.account.setText("system");
            f.go.doClick(0);
            assertTrue(closed);
            assertEquals(empty.resolve("system"), Path.of(engine.workspaceLocation()));
            assertEquals("Bảo hiểm", ui.project.config().name);
            assertTrue(engine.groups().isEmpty());
        });
        assertEquals(1, Workspaces.info(open).apis(), "the old project is as it was");
        assertNotEquals(open.getParent(), ws.recentProjects().get(0));
    }

    @Test
    void aFolderThatCanNotBeWrittenIsSaid() throws Exception {
        Path file = Files.writeString(dir.resolve("la-file"), "x");
        edt(() -> {
            NewProjectForm f = new NewProjectForm(ui, frame());
            f.name.setText("Thử");
            f.folder.setText(file.resolve("duoi").toString());
            f.create();
            assertTrue(last().startsWith("Lỗi: Không ghi được vào") && !closed, last());
            assertEquals(open, Path.of(engine.workspaceLocation()).toAbsolutePath().normalize());
        });
    }
}
