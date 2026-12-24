package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.carry.Pack;
import themythofcrawl.carry.Part;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;

/** V_16.16 (R5): choosing what goes along, and the numbers and the Excel list of a part. */
class V1616PartUiTest {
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
    }

    @AfterEach
    void close() throws Exception {
        pc.close();
        laptop.close();
    }

    private void at(V1613TwoComputersUiTest.Computer c, String branch, String... paths) {
        c.engine.setDestination(branch);
        for (String p : paths) {
            c.get(p);
        }
    }

    private static void settle(V1613TwoComputersUiTest.Computer c) throws Exception {
        SwingUtilities.invokeAndWait(() -> c.ui.tick(true));
        c.ui.project.sync().cycle();
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static Map<String, String> stt(V1613TwoComputersUiTest.Computer c) {
        Map<String, String> m = new TreeMap<>();
        for (ApiGroup g : c.engine.groups()) {
            m.put(g.path(), c.engine.numbers().of(g));
        }
        return m;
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

    private void home(Part part) throws Exception {
        Path f = tmp.resolve("f" + files++ + Pack.EXT);
        pc.ui.carry.makeChild(f, PASS.clone(), List.of(pc.ui.carry.here()), "Laptop", true, false, part);
        bring(laptop, f);
    }

    private void back() throws Exception {
        Path f = tmp.resolve("f" + files++ + Pack.EXT);
        assertNotNull(laptop.ui.carry.giveBack(f, PASS.clone(), false, true));
        bring(pc, f);
    }

    // ------------------------------------------------------------------ the ticks
    @Test
    void tickingABranchTakesAllOfItAndTakingSomethingOutKeepsTheRest() throws Exception {
        at(pc, "Toppage > Đơn", "/api/a", "/api/b");
        at(pc, "Toppage > Đơn > Hủy", "/api/c");
        at(pc, "Toppage > Đơn > Lịch sử", "/api/d");
        at(pc, "Toppage > Đơn hàng", "/api/e");
        at(pc, "Kho", "/api/f");
        at(pc, "Kho (cũ)", "/api/g");
        at(pc, "Kho > Nhập", "/api/h");
        SwingUtilities.invokeAndWait(() -> {
            int[] told = new int[1];
            BranchTicks t = new BranchTicks(pc.engine, () -> told[0]++);
            assertEquals(List.of(), t.picked());
            t.tick("Toppage > Đơn");
            assertEquals(1, told[0]);
            assertEquals(List.of("Toppage > Đơn"), t.picked());
            assertEquals(4, t.apis(), "not the ones of \"Đơn hàng\"");
            assertEquals(BranchTicks.State.PART, t.state("Toppage"));
            t.untick("Toppage > Đơn > Hủy");
            assertEquals(List.of("Toppage > Đơn > Lịch sử"), t.picked());
            assertEquals(List.of("Toppage > Đơn"), t.pickedOwn());
            assertEquals(3, t.apis(), "its own two are still there");
            t.tick("Toppage > Đơn > Hủy");
            assertEquals(List.of("Toppage > Đơn"), t.picked());
            assertEquals(List.of(), t.pickedOwn());
            t.untick("Toppage > Đơn");
            assertEquals(0, t.apis());
            t.tick("Kho");
            assertEquals(List.of("Kho"), t.picked());
            assertEquals(2, t.apis(), "\"Kho (cũ)\" is another branch");
            t.search.setText("lich su");
            assertEquals(1, t.list.getModel().getSize(), "found without accents");
            assertEquals(List.of("Kho"), t.picked(), "searching does not change what is ticked");
        });
    }

    @Test
    void theOwnApisOfABranchWithoutWhatIsBelow() throws Exception {
        at(pc, "Đơn", "/api/a", "/api/b");
        at(pc, "Đơn > Hủy", "/api/c");
        at(pc, "Đơn > Lịch sử", "/api/d");
        settle(pc);
        home(new Part(List.of("Đơn > Lịch sử"), List.of("Đơn"), true, true));
        assertEquals(List.of("/api/a", "/api/b", "/api/d"), laptop.paths().stream().sorted().toList());
        at(laptop, "Đơn > Hủy", "/api/x");
        back();
        assertEquals(List.of("/api/a", "/api/b", "/api/c", "/api/d", "/api/x"), pc.paths().stream().sorted().toList());
    }

    @Test
    void aBranchWithNothingInItMakesNoFile() throws Exception {
        at(pc, "Đơn", "/api/a");
        pc.engine.setDestination("Trống");
        Exception e = assertThrows(Exception.class, () -> home(new Part(List.of("Trống"), true, true)));
        assertTrue(DialogFrame.message(e).contains("không có API trong các nhánh đã chọn"), DialogFrame.message(e));
        assertTrue(themythofcrawl.carry.Clones.children(pc.ui.carry.here()).isEmpty());
    }

    // ------------------------------------------------------------------ the numbers
    @Test
    void numbersOfAPartStayAndNewOnesDoNotCollide() throws Exception {
        at(pc, "Đơn", "/api/a", "/api/b", "/api/c");
        at(pc, "Kho", "/api/d", "/api/e");
        settle(pc);
        home(new Part(List.of("Đơn"), true, true));
        assertEquals(Map.of("/api/a", "1", "/api/b", "2", "/api/c", "3"), stt(laptop));
        at(laptop, "Đơn", "/api/new");
        settle(laptop);
        assertEquals("6", stt(laptop).get("/api/new"), "after the ones that stayed");
        back();
        assertEquals(Map.of("/api/a", "1", "/api/b", "2", "/api/c", "3", "/api/d", "4", "/api/e", "5", "/api/new", "6"), stt(pc));
    }

    @Test
    void numbersOfALightCopyAreTheSame() throws Exception {
        at(pc, "Đơn", "/api/zebra", "/api/apple");
        at(pc, "Kho", "/api/d");
        settle(pc);
        home(new Part(List.of(), false, true));
        assertEquals(stt(pc), stt(laptop));
        assertTrue(laptop.engine.groups().stream().allMatch(ApiGroup::bare));
        laptop.engine.setApiTag(List.of(laptop.api("/api/zebra")), "BUG", true);
        back();
        assertTrue(pc.api("/api/zebra").tags().contains("BUG"));
        assertFalse(pc.api("/api/zebra").bare());
    }

    // ------------------------------------------------------------------ the Excel list
    @Test
    void theExcelListStaysWhenItIsNotTicked() throws Exception {
        at(pc, "Đơn", "/api/a", "/api/b");
        TargetList l = new TargetList(List.of(new TargetEntry(1L, List.of("GET"), "/api/a", "", 5), new TargetEntry(2L, List.of("GET"), "/api/b", "", 6)),
                "chuan.xlsx", "API", List.of("STT", "PROTOCOL", "PATH", "POSITION"));
        SwingUtilities.invokeAndWait(() -> pc.engine.setTargets(l));
        settle(pc);
        assertNotNull(pc.api("/api/a").target());
        home(new Part(List.of(), true, false));
        assertNull(laptop.engine.targets());
        assertNull(laptop.api("/api/a").target());
        at(laptop, "Đơn", "/api/c");
        back();
        assertNotNull(pc.engine.targets(), "the parent's list is not touched");
        assertNotNull(pc.api("/api/a").target());
        home(new Part(List.of("Đơn"), true, true));
        assertNotNull(laptop.engine.targets());
        assertNotNull(laptop.api("/api/a").target());
    }
}
