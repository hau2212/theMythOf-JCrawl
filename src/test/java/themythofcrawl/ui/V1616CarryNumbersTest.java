package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.carry.Pack;
import themythofcrawl.model.ApiGroup;

/** V_16.16 (D): the STT of an API on the company PC and on the laptop at home. */
class V1616CarryNumbersTest {
    private static final char[] PASS = "mat khau 123".toCharArray();
    @TempDir
    Path tmp;
    private V1613TwoComputersUiTest.Computer pc;
    private V1613TwoComputersUiTest.Computer laptop;
    private int files;

    @BeforeEach
    void open() throws Exception {
        pc = new V1613TwoComputersUiTest.Computer(tmp.resolve("pc"), "PC công ty");
        laptop = new V1613TwoComputersUiTest.Computer(tmp.resolve("laptop"), "Laptop");
        pc.get("/api/zebra");
        pc.get("/api/apple");
        settle(pc);
    }

    @AfterEach
    void close() throws Exception {
        pc.close();
        laptop.close();
    }

    private static void settle(V1613TwoComputersUiTest.Computer c) throws Exception {
        SwingUtilities.invokeAndWait(() -> c.ui.tick(true));
        c.ui.project.sync().cycle();
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static String stt(V1613TwoComputersUiTest.Computer c, String path) {
        return c.engine.numbers().of(c.api(path));
    }

    private static Map<String, String> all(V1613TwoComputersUiTest.Computer c) {
        Map<String, String> m = new TreeMap<>();
        for (ApiGroup g : c.engine.groups()) {
            m.put(g.path(), c.engine.numbers().of(g));
        }
        return m;
    }

    private Path file() {
        return tmp.resolve("f" + files++ + Pack.EXT);
    }

    private static void bring(V1613TwoComputersUiTest.Computer c, Path file) throws Exception {
        try (Pack.Opened p = c.ui.carry.open(file, PASS.clone())) {
            for (Carry.Item i : c.ui.carry.look(p)) {
                if (i.what() == Carry.What.RETURN) {
                    c.ui.carry.merge(p, i);
                } else {
                    c.ui.carry.add(p, List.of(i), true);
                }
            }
        }
        Path ws = Path.of(c.engine.workspaceLocation());
        SwingUtilities.invokeAndWait(() -> c.ui.workspaceOpened(c.ws.open(ws)));
        settle(c);
    }

    private void home() throws Exception {
        Path f = file();
        pc.ui.carry.makeChild(f, PASS.clone(), List.of(pc.ui.carry.here()), "Laptop", true, false);
        bring(laptop, f);
    }

    private void back() throws Exception {
        Path f = file();
        assertNotNull(laptop.ui.carry.giveBack(f, PASS.clone(), false, true));
        bring(pc, f);
    }

    private static void type(V1613TwoComputersUiTest.Computer c, String path, int n) throws Exception {
        SwingUtilities.invokeAndWait(() -> SttDialog.typed(c.ui, c.api(path), String.valueOf(n)));
        for (int i = 0; i < 200 && !stt(c, path).equals(String.valueOf(n)); i++) {
            Thread.sleep(20);
        }
        assertEquals(String.valueOf(n), stt(c, path));
        settle(c);
    }

    @Test
    void homeAndBackWithNewApisOnBothSides() throws Exception {
        pc.get("/api/just-now");                              // caught a moment before, nothing was read since
        home();
        assertEquals(Map.of("/api/zebra", "1", "/api/apple", "2", "/api/just-now", "3"), all(laptop), "the same numbers at home");
        laptop.get("/api/home1");
        laptop.get("/api/home2");
        settle(laptop);
        assertEquals("4", stt(laptop, "/api/home1"));
        pc.get("/api/office");
        SwingUtilities.invokeAndWait(() -> pc.ui.tick(true));
        assertEquals("4", stt(pc, "/api/office"));
        back();
        assertEquals("4", stt(pc, "/api/office"), "a number of the parent does not change");
        assertEquals("1", stt(pc, "/api/zebra"));
        assertEquals("5", stt(pc, "/api/home2"), "it was free");
        assertEquals("6", stt(pc, "/api/home1"), "its number was taken: the next one");
        home();
        assertEquals(all(pc), all(laptop), "the next child has all of them");
        assertFalse(Files.exists(pc.ui.project.store().syncDir().resolve("stt-den").resolve("x")));
        try (var s = Files.list(pc.ui.project.store().syncDir().resolve("stt-den"))) {
            assertEquals(0, s.count(), "taken in");
        }
    }

    @Test
    void numbersTypedAtHomeComeBackOnTheirOwn() throws Exception {
        settle(pc);
        home();
        type(laptop, "/api/apple", 12);
        back();
        assertEquals("12", stt(pc, "/api/apple"));
        assertEquals("1", stt(pc, "/api/zebra"));
        type(laptop, "/api/apple", 14);
        back();
        assertEquals("14", stt(pc, "/api/apple"), "compared with what was given back last");
        type(pc, "/api/zebra", 30);
        type(laptop, "/api/zebra", 40);
        back();
        assertEquals("30", stt(pc, "/api/zebra"), "both changed it: that of the parent stays");
    }

    @Test
    void lockedNumbersStayWhenAChildComesBack() throws Exception {
        settle(pc);
        home();
        type(laptop, "/api/apple", 12);
        laptop.get("/api/home");
        settle(laptop);
        SwingUtilities.invokeAndWait(() -> pc.ui.project.lockNumbers("đã gửi khách hàng"));
        back();
        assertEquals("2", stt(pc, "/api/apple"));
        assertEquals("13", stt(pc, "/api/home"), "a new one still gets its number");
    }

    /** V_16.17: seen once in a hundred runs, when the project was read at the very moment a child came back. */
    @Test
    void aChildThatComesBackWhileTheProjectIsReadKeepsItsNumbers() throws Exception {
        settle(pc);
        home();
        type(laptop, "/api/apple", 12);
        laptop.get("/api/home");
        settle(laptop);
        SwingUtilities.invokeAndWait(() -> pc.ui.project.lockNumbers("đã gửi khách hàng"));
        Path f = file();
        assertNotNull(laptop.ui.carry.giveBack(f, PASS.clone(), false, true));
        var store = pc.ui.project.store();
        pc.ui.project.sync().close();
        for (boolean whole : new boolean[] {true, false}) {
            boolean[] merged = new boolean[1];
            var sync = new themythofcrawl.project.ProjectSync(store, new themythofcrawl.project.ProjectSync.Host() {
                @Override
                public Path workspaceDir() {
                    return Path.of(pc.engine.workspaceLocation());
                }

                @Override
                public void flush() {                         // between "what came along" and "which APIs are there"
                    if (!merged[0] && whole) {
                        merged[0] = true;
                        try (Pack.Opened p = pc.ui.carry.open(f, PASS.clone())) {
                            pc.ui.carry.merge(p, pc.ui.carry.look(p).get(0));
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    }
                }

                @Override
                public boolean applyAnswer(String qaId, themythofcrawl.model.QaItem.Msg msg) {
                    return false;
                }
            });
            if (whole) {
                sync.cycle();
            } else {
                sync.keepNumbers();
            }
            sync.close();
            var all = themythofcrawl.project.Numbers.of(store.records().values());
            assertEquals(13, all.entrySet().stream().filter(x -> x.getKey().contains("/api/home")).findFirst().orElseThrow().getValue().n(), all.toString());
        }
    }

    @Test
    void aColleagueGetsTheNumbersToo() throws Exception {
        pc.get("/api/third");
        Path f = file();
        pc.ui.carry.export(f, PASS.clone(), false, themythofcrawl.carry.Part.ALL);
        bring(laptop, f);
        assertEquals(Map.of("/api/zebra", "1", "/api/apple", "2", "/api/third", "3"), all(laptop));
    }

    @Test
    void severalWaysThereAndBack() throws Exception {
        List<String> paths = new ArrayList<>(pc.paths());
        for (int round = 0; round < 4; round++) {
            home();
            Map<String, String> before = all(pc);
            assertEquals(before, all(laptop), "round " + round);
            for (int i = 0; i < 5; i++) {
                String a = "/api/h" + round + "x" + i, b = "/api/p" + round + "x" + i;
                laptop.get(a);
                pc.get(b);
                paths.add(a);
                paths.add(b);
            }
            settle(laptop);
            settle(pc);
            before = all(pc);
            back();
            Map<String, String> now = all(pc);
            assertEquals(paths.size(), now.size());
            assertEquals(paths.size(), now.values().stream().distinct().count(), now.toString());
            for (Map.Entry<String, String> x : before.entrySet()) {
                assertEquals(x.getValue(), now.get(x.getKey()), x.getKey());
            }
            assertTrue(now.values().stream().mapToInt(Integer::parseInt).max().orElse(0) <= paths.size() + 5 * (round + 1), "few gaps");
        }
    }
}
