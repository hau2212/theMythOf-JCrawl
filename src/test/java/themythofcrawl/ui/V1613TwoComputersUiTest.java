package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.carry.Clones;
import themythofcrawl.carry.Merge;
import themythofcrawl.carry.Pack;
import themythofcrawl.carry.SharedSettings;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.project.ProjectData;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.13 (P3 to P5): the way over two computers as the windows do it, each with its own JCrawl, settings and folders. */
class V1613TwoComputersUiTest {
    private static final String PASS = "mat khau 123";
    @TempDir
    Path tmp;
    private Computer pc;
    private Computer laptop;

    /** One computer: its settings, its folders, its window. */
    static final class Computer implements AutoCloseable {
        final Workspaces ws;
        final Engine engine;
        final V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        MainPanel ui;

        Computer(Path root, String machine) throws Exception {
            ws = new Workspaces(Prefs.memory(), Prefs.memory(), null);
            ws.setRoot(root);
            engine = V1613KeepOkTest.engine(site, null);
            engine.open(ws.create("Cong thu", "admin"));
            SwingUtilities.invokeAndWait(() -> ui = new MainPanel(engine, ws, new UiSmokeTest.HeadlessHost(), "p"));
            if (machine != null) {
                ui.carry.renameMachine(machine);
            }
        }

        ApiGroup get(String path) {
            ApiGroup g = V1613KeepOkTest.capture(engine, "GET", path, V1613KeepOkTest.resp(200, "{\"o\":\"" + ui.carry.me().name() + path + "\"}"));
            engine.flush();
            return g;
        }

        List<String> paths() {
            return engine.groups().stream().map(ApiGroup::path).sorted().toList();
        }

        ApiGroup api(String path) {
            return engine.groups().stream().filter(g -> g.path().equals(path)).findFirst().orElseThrow();
        }

        Carry.State state() throws Exception {
            return ui.carry.read(ui.carry.here(), ui.carry.settings(false));
        }

        @Override
        public void close() throws Exception {
            SwingUtilities.invokeAndWait(() -> ui.dispose());
            engine.close();
        }
    }

    @BeforeEach
    void open() throws Exception {
        pc = new Computer(tmp.resolve("pc"), "PC công ty");
        laptop = new Computer(tmp.resolve("laptop"), "Laptop");
        pc.get("/api/a");
        pc.get("/api/b");
    }

    @AfterEach
    void close() throws Exception {
        pc.close();
        laptop.close();
    }

    private static char[] pass() {
        return PASS.toCharArray();
    }

    private Path child(boolean tokens) {
        Path f = tmp.resolve("con-" + System.nanoTime() + Pack.EXT);
        pc.ui.carry.makeChild(f, pass(), List.of(pc.ui.carry.here()), "Laptop", true, tokens);
        return f;
    }

    private static List<Carry.Item> bring(Computer c, Path file, boolean older) throws Exception {
        try (Pack.Opened p = c.ui.carry.open(file, pass())) {
            List<Carry.Item> items = c.ui.carry.look(p);
            c.ui.carry.add(p, items.stream().filter(i -> i.what() != Carry.What.CHILD_HERE).toList(), older);
            return items;
        }
    }

    private Path giveBack(boolean all) {
        Path f = tmp.resolve("tra-" + System.nanoTime() + Pack.EXT);
        return laptop.ui.carry.giveBack(f, pass(), all, true) == null ? null : f;
    }

    private static Clones.Outcome merge(Computer c, Path file) throws Exception {
        try (Pack.Opened p = c.ui.carry.open(file, pass())) {
            Carry.Item i = c.ui.carry.look(p).get(0);
            assertEquals(Carry.What.RETURN, i.what());
            return c.ui.carry.merge(p, i);
        }
    }

    private static void until(BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 250 && !ok.getAsBoolean(); i++) {
            Thread.sleep(20);
        }
        assertTrue(ok.getAsBoolean());
    }

    @Test
    void thereAndBackThreeTimes() throws Exception {
        Path parent = pc.ui.carry.here();
        List<Carry.Item> items = bring(laptop, child(false), false);
        assertEquals(Carry.What.NEW_CHILD, items.get(0).what());
        assertEquals(List.of("/api/a", "/api/b"), laptop.paths());
        assertEquals("PC công ty", laptop.state().parent().machine());
        assertNull(giveBack(false), "nothing to give back yet");

        for (int round = 1; round <= 3; round++) {
            laptop.get("/api/nha-" + round);
            pc.get("/api/cong-ty-" + round);
            assertEquals(1, laptop.state().waiting().apis().size());
            Clones.Outcome o = merge(pc, giveBack(false));
            assertEquals(1, o.result().added.size());
            assertEquals(0, o.result().conflicts.size());
            assertEquals(0, laptop.state().waiting().apis().size());
            assertTrue(pc.paths().contains("/api/nha-" + round));
        }
        assertEquals(8, pc.engine.groups().size());
        assertEquals(parent, pc.ui.carry.here());
        assertEquals(3, pc.state().children().get(0).merged().size());
        assertEquals("Laptop", pc.engine.machineName(pc.api("/api/nha-2").machines().iterator().next()));
    }

    @Test
    void theSameFileTwiceDoesNothingAndSaysWhen() throws Exception {
        bring(laptop, child(false), false);
        laptop.get("/api/nha");
        Path back = giveBack(false);
        merge(pc, back);
        List<String> before = pc.paths();
        RuntimeException e = assertThrows(RuntimeException.class, () -> merge(pc, back));
        assertTrue(CarryDialogs.cause(e) instanceof Clones.Already a && a.at > 0, String.valueOf(e));
        assertEquals(before, pc.paths());
        assertNull(pc.engine.saveHold());
        pc.get("/api/van-luu-duoc");
        assertEquals(before.size() + 1, pc.engine.groups().size());
    }

    @Test
    void theChildTwiceOpensTheOneThatIsThere() throws Exception {
        Path f = child(false);
        bring(laptop, f, false);
        Path dir = laptop.ui.carry.here();
        laptop.get("/api/nha");
        try (Pack.Opened p = laptop.ui.carry.open(f, pass())) {
            Carry.Item i = laptop.ui.carry.look(p).get(0);
            assertEquals(Carry.What.CHILD_HERE, i.what());
            assertTrue(Carry.same(dir, i.dir()));
        }
        assertEquals(List.of("/api/a", "/api/b", "/api/nha"), laptop.paths());
    }

    @Test
    void theChildOnTheComputerOfItsParentIsNoticed() throws Exception {
        try (Pack.Opened p = pc.ui.carry.open(child(false), pass())) {
            assertEquals(Carry.What.PARENT_HERE, pc.ui.carry.look(p).get(0).what());
        }
    }

    @Test
    void aNewerChildTakesWhatTheOlderOneHasNotGivenBack() throws Exception {
        bring(laptop, child(false), false);
        Path old = laptop.ui.carry.here();
        laptop.get("/api/chua-tra");
        pc.get("/api/moi-o-cong-ty");
        List<Carry.Item> items = bring(laptop, child(false), true);
        assertEquals(1, items.get(0).older().size());
        assertFalse(Carry.same(old, laptop.ui.carry.here()));
        assertEquals(List.of("/api/a", "/api/b", "/api/chua-tra", "/api/moi-o-cong-ty"), laptop.paths());
        assertEquals(1, laptop.state().waiting().apis().size());
        merge(pc, giveBack(false));
        assertEquals(List.of("/api/a", "/api/b", "/api/chua-tra", "/api/moi-o-cong-ty"), pc.paths());
        // the older one has nothing left to say, and the project does not count it as one more account
        assertTrue(laptop.ui.carry.read(old, laptop.ui.carry.settings(false)).waiting().nothing());
        try (Pack.Opened p = laptop.ui.carry.open(child(false), pass())) {
            assertEquals(List.of(), laptop.ui.carry.look(p).get(0).older());
        }
    }

    @Test
    void mergeOpensTheParentWhenAnotherWorkspaceIsOpen() throws Exception {
        bring(laptop, child(false), false);
        laptop.get("/api/nha");
        Path parent = pc.ui.carry.here();
        FileStorage other = pc.ws.create("Du an khac", "user");
        pc.engine.open(other);
        pc.get("/api/khong-lien-quan");
        merge(pc, giveBack(false));
        assertTrue(Carry.same(parent, pc.ui.carry.here()));
        assertEquals(List.of("/api/a", "/api/b", "/api/nha"), pc.paths());
        pc.engine.open(pc.ws.open(other.dir()));
        assertEquals(List.of("/api/khong-lien-quan"), pc.paths());
    }

    @Test
    void undoAfterMoreWorkKeepsThatWork() throws Exception {
        bring(laptop, child(false), false);
        laptop.get("/api/nha");
        merge(pc, giveBack(false));
        pc.get("/api/sau-khi-gop");
        assertNotNull(pc.state().last());
        Clones.Undone u = pc.ui.carry.undo();
        assertEquals(List.of(), u.kept());
        assertEquals(List.of("/api/a", "/api/b", "/api/sau-khi-gop"), pc.paths());
        assertNull(pc.state().last());
    }

    @Test
    void anotherWorkspaceIsShownFirstAndTheChoiceCounts() throws Exception {
        FileStorage other = pc.ws.create("Cong thu", "ban rieng");
        Path main = pc.ui.carry.here();
        pc.engine.setApiTag(List.of(pc.api("/api/a")), "NEW", true);
        pc.engine.open(other);
        pc.get("/api/a");
        pc.get("/api/rieng");
        pc.engine.moveToPath(List.of(pc.api("/api/a")), "Toppage > Noi khac", "");
        pc.engine.open(pc.ws.open(main));
        pc.engine.moveToPath(List.of(pc.api("/api/a")), "Toppage > O day", "");
        pc.engine.flush();
        Clones.Source src = new Clones.Source(other.dir(), "ban rieng", "");
        Clones.Outcome p = pc.ui.carry.preview(src);
        assertEquals(1, p.result().added.size());
        assertEquals(List.of("/api/a", "/api/b"), pc.paths(), "nothing written by looking");
        assertFalse(p.result().conflicts.isEmpty());
        pc.ui.carry.mergeOther(src, c -> Merge.Take.MAIN);
        assertEquals(List.of("/api/a", "/api/b", "/api/rieng"), pc.paths());
        ApiGroup a = pc.api("/api/a");
        assertEquals("Toppage > O day", a.branch());
        assertEquals(3, pc.engine.groups().size());
    }

    @Test
    void theTableShowsWhatWasDoneOnWhichComputer() throws Exception {
        bring(laptop, child(false), false);
        laptop.get("/api/nha");
        merge(pc, giveBack(false));
        SwingUtilities.invokeAndWait(() -> {
            GroupTableModel m = new GroupTableModel(pc.engine, g -> 0);
            m.setAll(pc.engine.groups());
            assertEquals(2, m.machines().size());
            m.setMachineFilter(laptop.ui.carry.me().id());
            assertEquals(1, m.getRowCount());
            assertEquals("/api/nha", m.at(0).path());
            m.setMachineFilter(pc.ui.carry.me().id());
            assertEquals(2, m.getRowCount());
            m.setMachineFilter(null);
            assertEquals(3, m.getRowCount());
        });
    }

    @Test
    void aReturnWithoutItsParentSaysSo() throws Exception {
        bring(laptop, child(false), false);
        laptop.get("/api/nha");
        Path back = giveBack(false);
        try (Computer third = new Computer(tmp.resolve("may-ba"), "Máy ba"); Pack.Opened p = third.ui.carry.open(back, pass())) {
            assertEquals(Carry.What.RETURN_LOST, third.ui.carry.look(p).get(0).what());
        }
    }

    @Test
    void wrongPasswordAndOtherFilesLeaveNothingBehind() throws Exception {
        Path f = child(false);
        Exception e = assertThrows(Exception.class, () -> laptop.ui.carry.open(f, "sai mat khau".toCharArray()));
        assertFalse(DialogFrame.message(e).isBlank());
        Path cut = tmp.resolve("cut" + Pack.EXT);
        byte[] all = Files.readAllBytes(f);
        Files.write(cut, java.util.Arrays.copyOf(all, all.length - 40));
        assertThrows(Exception.class, () -> laptop.ui.carry.open(cut, pass()));
        try (var s = Files.list(laptop.ws.base())) {
            assertEquals(List.of("Cong thu"), s.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test
    void workGoesOnWhileSendingIsRefused() throws Exception {
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        pc.site.answer = r -> {
            try {
                go.await(10, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            return V1613KeepOkTest.resp(200, "{}");
        };
        ApiGroup a = pc.api("/api/a");
        pc.engine.forceRawReplay(a, List.of(a.results().get(0)));
        String no = pc.ui.carry.notNow();
        go.countDown();
        assertNotNull(no);
        assertTrue(no.contains("Đang gửi lại 1 request"), no);
        until(() -> pc.ui.carry.notNow() == null);
    }

    @Test
    void theChildBesideItsParentIsNotOneMoreAccount() throws Exception {
        bring(laptop, child(false), false);
        Path kid = laptop.ui.carry.here();
        // the same project folder on one computer holds both (copied by hand)
        Path beside = pc.ui.carry.here().resolveSibling("ban-con");
        try (var s = Files.walk(kid)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                Files.copy(p, beside.resolve(kid.relativize(p).toString()));
            }
        }
        pc.engine.flush();
        assertEquals(1, ProjectData.loadLocal(pc.ui.carry.here()).size());
        assertEquals(1, ProjectData.loadLocal(beside).size());
    }

    @Test
    void settingsFollowTheProjectAndAreAskedForOnce() throws Exception {
        pc.engine.roles().setAll(List.of(new Role("Quan tri", true, List.of(HeaderRule.of("Authorization", "Bearer bi-mat-pc", "REPLACE")))));
        pc.engine.saveRoles();
        Path project = Carry.project(pc.ui.carry.here());
        // saved by itself a moment after the change
        until(() -> {
            SharedSettings s = SharedSettings.read(project.resolve(SharedSettings.FILE));
            return s != null && new String(s.bytes(), java.nio.charset.StandardCharsets.UTF_8).contains("Quan tri");
        });
        assertFalse(Files.readString(project.resolve(SharedSettings.FILE)).contains("bi-mat-pc"), "no login in the project folder");

        bring(laptop, child(false), false);
        List<SharedSettings.Difference> open = laptop.state().settings();
        assertTrue(open.stream().anyMatch(d -> d.part() == SharedSettings.Part.ROLES), String.valueOf(open));
        SharedSettings.Applied[] a = new SharedSettings.Applied[1];
        Path there = Carry.project(laptop.ui.carry.here());
        SwingUtilities.invokeAndWait(() -> a[0] = laptop.ui.carry.decide(there, open, EnumSet.of(SharedSettings.Part.ROLES), null));
        assertEquals(List.of("Quan tri"), a[0].login());
        Role r = laptop.engine.roles().all().stream().filter(x -> x.name().equals("Quan tri")).findFirst().orElseThrow();
        assertFalse(r.enabled(), "never sent without its login");
        assertEquals(List.of(), laptop.state().settings(), "decided, not asked again");
    }

    @Test
    void theLineThatRemindsAndTheChip() throws Exception {
        bring(laptop, child(false), false);
        laptop.get("/api/nha");
        SwingUtilities.invokeAndWait(() -> laptop.ui.workspaceOpened(laptop.ws.open(laptop.ui.carry.here())));
        until(() -> laptop.ui.carry.state.child());
        assertEquals("Chưa trả về PC công ty: 1 API", laptop.ui.carryLine());
        SwingUtilities.invokeAndWait(() -> pc.ui.findCopies());
        until(() -> !pc.ui.carry.state.children().isEmpty());
        assertNull(pc.ui.carryLine(), "a child that just left is no news");
        Clones.Child c = pc.ui.carry.state.children().get(0);
        assertFalse(CarryDialogs.late(c));
        Clones.drop(pc.ui.carry.here(), c.id());
        assertEquals(List.of(), pc.state().out());
        // and it still comes back
        merge(pc, giveBack(false));
        assertTrue(pc.paths().contains("/api/nha"));
    }
}
