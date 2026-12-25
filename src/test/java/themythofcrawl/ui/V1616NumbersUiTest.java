package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.export.AccountSheets;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.project.Columns;
import themythofcrawl.project.Numbers;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook;

/** V_16.16 (D): one fixed STT per API, the same on every screen, in the clipboard and in the files. */
class V1616NumbersUiTest {
    @TempDir
    Path tmp;
    private V1613TwoComputersUiTest.Computer pc;

    @BeforeEach
    void open() throws Exception {
        pc = new V1613TwoComputersUiTest.Computer(tmp.resolve("pc"), "PC");
        pc.get("/api/zebra");
        pc.get("/api/apple");
        settle();
    }

    @AfterEach
    void close() throws Exception {
        pc.close();
    }

    /** What the timer and the sync do on their own. */
    private void settle() throws Exception {
        SwingUtilities.invokeAndWait(() -> pc.ui.tick(true));
        pc.ui.project.sync().cycle();
        SwingUtilities.invokeAndWait(() -> { });
    }

    private void open(themythofcrawl.store.FileStorage st) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            pc.engine.open(st);
            pc.ui.workspaceOpened(st);
        });
    }

    private String stt(String path) {
        return pc.engine.numbers().of(pc.api(path));
    }

    private String inFile(String path) {
        return pc.ui.project.sync().data().rows().stream().filter(r -> r.path.equals(path)).findFirst().orElseThrow().stt;
    }

    private String inTable(String path) throws Exception {
        String[] out = new String[1];
        SwingUtilities.invokeAndWait(() -> {
            GroupTableModel m = pc.ui.api.groupModel;
            for (int i = 0; i < m.getRowCount(); i++) {
                if (m.at(i).path().equals(path)) {
                    out[0] = String.valueOf(m.getValueAt(i, GroupTableModel.EXCEL_COL));
                }
            }
        });
        return out[0];
    }

    private void type(String path, String text) throws Exception {
        long log = pc.ui.project.store().records().values().stream().mapToLong(r -> r.at()).sum();
        SwingUtilities.invokeAndWait(() -> SttDialog.typed(pc.ui, pc.api(path), text));
        for (int i = 0; i < 200 && log == pc.ui.project.store().records().values().stream().mapToLong(r -> r.at()).sum(); i++) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    void theNumberIsTheOrderItWasFoundInAndStays() throws Exception {
        assertEquals("1", stt("/api/zebra"), "found first, though the last by name");
        assertEquals("2", stt("/api/apple"));
        pc.get("/api/mango");
        SwingUtilities.invokeAndWait(() -> pc.ui.tick(true));
        assertEquals("3", stt("/api/mango"), "at once, before the project has written it down");
        assertEquals("3", inTable("/api/mango"));
        settle();
        for (String p : pc.paths()) {
            assertEquals(stt(p), inFile(p), p);
            assertEquals(stt(p), inTable(p), p);
        }
        assertEquals("1. /api/zebra".replace("/api/zebra", pc.api("/api/zebra").branch()), pc.engine.copyLabel(pc.api("/api/zebra"), false).replaceFirst("(?s)\\n.*", ""));

        SwingUtilities.invokeAndWait(() -> pc.engine.remove(List.of(pc.api("/api/apple")), ""));
        pc.get("/api/kiwi");
        settle();
        assertEquals("4", stt("/api/kiwi"), "a number is not given twice");
        assertEquals("3", stt("/api/mango"), "and the others stay");
    }

    @Test
    void anotherAccountOfTheProjectHasTheSameNumber() throws Exception {
        Path admin = Path.of(pc.engine.workspaceLocation());
        open(pc.ws.createChild(admin, "staff", pc.engine.templateStateJson()));
        pc.get("/api/only-staff");
        pc.get("/api/apple");
        SwingUtilities.invokeAndWait(() -> pc.ui.tick(true));
        assertEquals("2", stt("/api/apple"), "known from the other account, before anything is read again");
        settle();
        assertEquals("2", stt("/api/apple"));
        assertEquals("3", stt("/api/only-staff"));
        assertEquals("3", inFile("/api/only-staff"));
    }

    @Test
    void withAnExcelListItsNumbersAreShownAndTheRestIsPlus() throws Exception {
        TargetList list = new TargetList(List.of(new TargetEntry(17L, List.of("GET"), "/api/apple", "", 5), new TargetEntry(18L, List.of("GET"), "/api/none", "", 6)),
                "chuan.xlsx", "API", List.of("STT", "PROTOCOL", "PATH", "POSITION"));
        SwingUtilities.invokeAndWait(() -> pc.engine.setTargets(list));
        settle();
        assertEquals("17", stt("/api/apple"));
        assertEquals("+1", stt("/api/zebra"));
        assertEquals("17", inFile("/api/apple"));
        assertEquals("+1", inFile("/api/zebra"));
        assertTrue(inTable("/api/apple").startsWith("17"));
        assertEquals("+1", inTable("/api/zebra"));
        assertTrue(pc.engine.numbers().ofList(pc.api("/api/apple")));
        assertFalse(pc.engine.numbers().ofList(pc.api("/api/zebra")));
        ProjectData d = pc.ui.project.sync().data();
        for (ProjectData.Row r : d.rows()) {
            Object found = ProjectWorkbook.value(d, r, Columns.FOUND, d.letters());
            assertEquals(r.path.equals("/api/zebra") ? (Object) 1 : r.path.equals("/api/apple") ? (Object) 2 : "", found, "the order found has its own column: " + r.path);
        }
        List<List<Object>> rows = AccountSheets.apis(pc.engine.groups(), null, pc.engine.numbers()::of).rows();
        assertEquals(Set.of("+1", 17), new HashSet<>(rows.stream().map(r -> r.get(0)).toList()));
        SwingUtilities.invokeAndWait(() -> pc.engine.setTargets(null));
        settle();
        assertEquals("1", stt("/api/zebra"), "without the list the numbers are the old ones");
        assertEquals("2", stt("/api/apple"));
    }

    @Test
    void aNumberIsTypedIntoTheTable() throws Exception {
        type("/api/apple", " 15 ");
        assertEquals("15", stt("/api/apple"), "at once");
        settle();
        assertEquals("15", stt("/api/apple"));
        assertEquals("15", inFile("/api/apple"));
        pc.get("/api/new");
        settle();
        assertEquals("16", stt("/api/new"), "goes on after the highest");
        for (String bad : new String[] {"", "0", "-3", "abc", "1234567", "1.5"}) {
            SwingUtilities.invokeAndWait(() -> SttDialog.typed(pc.ui, pc.api("/api/apple"), bad));
            assertEquals("15", stt("/api/apple"), bad);
        }
        SwingUtilities.invokeAndWait(() -> {
            GroupTableModel m = pc.ui.api.groupModel;
            assertTrue(m.isCellEditable(0, GroupTableModel.EXCEL_COL));
        });
    }

    @Test
    void lockedNumbersDoNotChangeAndNewOnesStillCome() throws Exception {
        assertNull(pc.ui.project.numbersFixed());
        SwingUtilities.invokeAndWait(() -> assertTrue(pc.ui.project.lockNumbers("đã gửi khách hàng")));
        assertNotNull(pc.ui.project.numbersFixed());
        assertTrue(pc.ui.project.numbersFixed().contains("đã gửi khách hàng"));
        assertFalse(pc.ui.project.lockNumbers("lần nữa"), "locked already");
        pc.get("/api/later");
        settle();
        assertEquals("3", stt("/api/later"));
        SwingUtilities.invokeAndWait(() -> pc.ui.project.unlockNumbers());
        assertNull(pc.ui.project.numbersFixed());
    }

    @Test
    void waitingForNumbersByHand() throws Exception {
        pc.ui.project.config().sttByHand = true;
        settle();
        pc.get("/api/hand");
        settle();
        assertEquals("", stt("/api/hand"));
        assertEquals("1", stt("/api/zebra"), "what has one keeps it");
        type("/api/hand", "7");
        settle();
        assertEquals("7", stt("/api/hand"));
        assertEquals("7", inFile("/api/hand"));
    }

    @Test
    void numbersAreTheSameAfterClosingAndOpening() throws Exception {
        for (int i = 0; i < 30; i++) {
            pc.get("/api/n" + (i * 7 % 30));
        }
        settle();
        Map<String, String> before = new TreeMap<>();
        pc.paths().forEach(p -> before.put(p, stt(p)));
        assertEquals(32, new HashSet<>(before.values()).size());
        Path dir = Path.of(pc.engine.workspaceLocation());
        pc.engine.flush();
        open(pc.ws.open(dir));
        Map<String, String> after = new TreeMap<>();
        pc.paths().forEach(p -> after.put(p, stt(p)));
        assertEquals(before, after);
    }

    @Test
    void manyAreCaughtWhileTheProjectIsRead() throws Exception {
        Thread sync = new Thread(() -> {
            for (int i = 0; i < 12; i++) {
                pc.ui.project.sync().cycle();
            }
        }, "test-sync");
        sync.start();
        for (int i = 0; i < 400; i++) {
            pc.get("/api/many-" + (char) ('a' + i % 26) + "-x" + Integer.toString(i, 36) + "q");
            if (i % 25 == 0) {
                SwingUtilities.invokeAndWait(() -> pc.ui.tick(true));
                Set<String> seen = new HashSet<>();
                for (ApiGroup g : pc.engine.groups()) {
                    String s = pc.engine.numbers().of(g);
                    assertTrue(s.isEmpty() || seen.add(s + ""), "twice on the screen: " + s);
                }
            }
        }
        sync.join();
        settle();
        settle();
        Set<String> all = new HashSet<>();
        for (String p : pc.paths()) {
            assertEquals(inFile(p), stt(p), p);
            assertTrue(all.add(stt(p)), "twice: " + stt(p));
        }
        assertEquals(pc.engine.groups().size(), all.size());
        assertEquals(0, Numbers.gaps(Numbers.of(pc.ui.project.store().records().values()).values(), false));
    }

    // ------------------------------------------------------------------ the dialog
    private SttDialog dialog(int way) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        ProjectData d = pc.ui.project.buildNow();
        SttDialog[] out = new SttDialog[1];
        SwingUtilities.invokeAndWait(() -> out[0] = new SttDialog(pc.ui, d, way));
        return out[0];
    }

    @Test
    void againByPathThenUndo() throws Exception {
        pc.get("/api/banana");
        settle();
        SttDialog x = dialog(SttDialog.ANEW);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(0, x.model.getRowCount(), "by the time found nothing changes");
            assertFalse(x.go.isEnabled());
            x.order.setSelectedIndex(2);
            assertEquals(List.of("/api/apple", "/api/banana", "/api/zebra"), x.model.rows.stream().map(SttDialog.Line::path).toList());
            assertEquals("Đổi 3 STT", x.go.getText());
            assertEquals("1", stt("/api/zebra"), "only shown so far");
            x.apply();
            assertEquals("3", stt("/api/zebra"));
        });
        settle();
        assertEquals("1", stt("/api/apple"));
        assertEquals("2", stt("/api/banana"));
        assertEquals("3", stt("/api/zebra"));
        assertEquals("3", inFile("/api/zebra"));
    }

    @Test
    void gapsAreClosed() throws Exception {
        for (String p : new String[] {"/api/c1", "/api/c2", "/api/c3"}) {
            pc.get(p);
        }
        settle();
        SwingUtilities.invokeAndWait(() -> pc.engine.remove(List.of(pc.api("/api/apple"), pc.api("/api/c2")), ""));
        settle();
        assertEquals("5", stt("/api/c3"));
        SttDialog x = dialog(SttDialog.CLOSE);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(2, x.model.getRowCount());
            x.apply();
        });
        settle();
        assertEquals(List.of("1", "2", "3"), List.of(stt("/api/zebra"), stt("/api/c1"), stt("/api/c3")));
        pc.get("/api/apple");
        settle();
        assertEquals("4", stt("/api/apple"), "back again: its old number belongs to another one now");
    }

    @Test
    void aListOfTheClientIsPasted() throws Exception {
        for (String p : new String[] {"/api/user/1001/info", "/api/c1"}) {
            pc.get(p);
        }
        settle();
        SttDialog x = dialog(SttDialog.PASTE);
        SwingUtilities.invokeAndWait(() -> {
            x.pasted.setText("STT\tMethod\tPath\n40\tGET\t/api/apple\n2\tGET\t/api/c1\n41\tPOST\t/api/never\n");
            x.fill();
            List<SttDialog.Line> l = x.model.rows;
            assertEquals("", l.get(0).key(), "what is not known comes first");
            assertEquals("/api/never", l.get(0).path());
            assertTrue(x.go.isEnabled());
            x.table.setRowSelectionInterval(0, 0);
            assertTrue(x.match.isEnabled());
            x.apply();
        });
        settle();
        assertEquals("40", stt("/api/apple"));
        assertEquals("2", stt("/api/c1"));
        assertEquals("1", stt("/api/zebra"));
        SttDialog y = dialog(SttDialog.PASTE);
        SwingUtilities.invokeAndWait(() -> {
            y.pasted.setText("3 GET /api/apple\n3 GET /api/c1");
            y.fill();
            assertFalse(y.go.isEnabled(), "one number twice");
        });
    }
}
