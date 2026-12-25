package themythofcrawl.project;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Json;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.SharedDesigns;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** V_16.20 (A4): a design set for the team by the PIC reaches the others through the real Apps Script. */
class V1620DesignSyncTest {
    private static ExportSpec look(int n) {
        return ExportSpec.ask().sheet(ExportSpec.ask().sheets().get(0).id(), x -> x.named("Bản " + n, ""));
    }

    /** Wherever a long record is cut: no piece is read as a formula, and it is the same data. */
    @Test
    void piecesOfALongRecord() {
        assertTrue(SheetHub.script().contains("var CHUNK = " + SheetHub.CELL + ";"));
        String signs = "=+-@' \"\\\n\tạ😀9{}[],:";
        for (int seed = 0; seed < 40; seed++) {
            java.util.Random r = new java.util.Random(seed);
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            for (int i = 0; i < 6; i++) {
                StringBuilder sb = new StringBuilder();
                int n = 20_000 + r.nextInt(10_000);
                int[] all = signs.codePoints().toArray();
                for (int k = 0; k < n; k++) {
                    sb.appendCodePoint(seed < 6 ? all[seed] : all[r.nextInt(all.length)]);
                }
                m.put("k" + i, sb.toString());
                m.put("n" + i, -i * 1.5);
            }
            String was = Json.write(m), out = SheetHub.inCells(was);
            assertEquals(Json.parseObject(was), Json.parseObject(out), "seed " + seed);
            for (int i = 0; i < out.length(); i += SheetHub.CELL) {
                String p = out.substring(i, Math.min(out.length(), i + SheetHub.CELL));
                assertTrue("=+@' ".indexOf(p.charAt(0)) < 0, "seed " + seed + ": " + p.substring(0, Math.min(20, p.length())));
                assertTrue(p.chars().noneMatch(c -> Character.isSurrogate((char) c)));
                assertNotEquals(' ', p.length() == SheetHub.CELL ? p.charAt(p.length() - 1) : 'x');
            }
            assertTrue(out.length() < was.length() * 2);
        }
        assertEquals("{\"a\":\"=1\"}", SheetHub.inCells("{\"a\":\"=1\"}"), "short ones are as they were");
    }

    /** What a client or a page wrote is shown in the sheet of the team, never worked out. */
    @Test
    void textIsNoFormulaInTheSheetOfTheTeam() {
        for (String s : List.of("=IMPORTXML(\"http://x\",\"//a\")", "+84 912", "-1+2", "@SUM(A1)", "'abc", "007", "1/2", "12:30", "1.2.3", "3-4", " 5 ")) {
            assertEquals("'" + s, ProjectSync.asText(s));
        }
        for (String s : List.of("", "a=1", "GET /api/a", "2xx", "v1", "Done", "a - b", "{\"a\": 1}")) {
            assertEquals(s, ProjectSync.asText(s));
        }
        ProjectWorkbook.Table t = new ProjectWorkbook.Table("a", SheetDef.Type.LOG, List.of("x"), List.of(List.of("=1+1", 5, true, themythofcrawl.excel.Xlsx.Formula.of("COUNTA(A1)", 1),
                themythofcrawl.excel.Xlsx.StyledCell.of("=2", themythofcrawl.excel.Xlsx.CellTone.WRAP))),
                new int[]{9}, java.util.Set.of(), List.of(), null, true, Map.of(), Map.of(), List.of("x"));
        assertEquals(List.of(List.of("'=1+1", 5, true, "=COUNTA(A1)", "'=2")), ProjectSync.sheetPayload(t).get("rows"));
    }

    @Test
    void throughTheSheetAndBack(@TempDir Path dir) throws Exception {
        V110SyncTest hub = new V110SyncTest();
        try {
            hub.startHub(dir);
            ProjectStore[] st = new ProjectStore[2];
            ProjectSync[] m = new ProjectSync[2];
            String[] who = {"Hậu", "Bình"};
            for (int i = 0; i < 2; i++) {
                Workspaces w = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("m" + i + "/x.jar").toString());
                w.setRoot(dir.resolve("m" + i));
                Engine e = V110ProjectTest.engine();
                FileStorage f = w.start("p", i == 0 ? "admin" : "staff");
                Workspaces.setMeta(f.dir(), "letter", i == 0 ? "A" : "B");
                e.open(f);
                e.setTargets(V110SyncTest.excel());
                V110ProjectTest.cap(e, "GET", "/api/users/15", 200);
                e.flush();
                e.close();
                st[i] = hub.store(f.dir(), who[i]);
                m[i] = new ProjectSync(st[i], new V110SyncTest.TestHost(f.dir()));
            }
            st[0].config().putMember(new ProjectConfig.Member("Hậu", ProjectConfig.Role.PIC, List.of("A"), ""));
            st[0].config().putMember(new ProjectConfig.Member("Bình", ProjectConfig.Role.DEPUTY, List.of("B"), ""));
            st[0].config().touch("Hậu");
            m[0].cycle();
            assertEquals(ProjectSync.State.OK, m[0].status().state(), m[0].status().text());
            m[1].cycle();
            ExportStore a = ExportStore.of(st[0]), b = ExportStore.of(st[1]);
            // more than fits into one cell of a Google Sheet, with every sign that could go wrong on the way
            ExportEdits e = ExportEdits.NONE;
            for (int i = 0; i < 12; i++) {
                e = e.cell("qa-" + i, Columns.Q_QUESTION, "=1+1 \"gốc\"\n\\ " + i, "Tiếng Việt 😀 <b>&\t'" + "ừ".repeat(12_000));
            }
            st[0].putAll(a.shared().share(look(1), e, "Hậu", System.currentTimeMillis()), "Hậu", "x");
            m[0].cycle();
            assertEquals(ProjectSync.State.OK, m[0].status().state(), m[0].status().text());
            assertEquals(List.of(), st[0].pending());
            m[1].cycle();
            ExportStore.Kept k = b.get(ExportSpec.ASK, st[1].config());
            assertEquals(look(1), k.spec());
            for (Map.Entry<String, ExportEdits.Cell> c : e.cells().entrySet()) {
                ExportEdits.Cell is = k.edits().cells().get(c.getKey());
                assertNotNull(is, c.getKey());
                assertEquals(c.getValue().was(), is.was());
                assertEquals(-1, java.util.Arrays.mismatch(c.getValue().now().toCharArray(), is.now().toCharArray()), c.getKey() + ": " + is.now().length());
            }
            assertEquals(e, k.edits());
            // both set one before they hear from each other
            st[0].putAll(a.all(st[0].config()).isEmpty() ? List.of() : a.shared().share(look(2), ExportEdits.NONE, "Hậu", System.currentTimeMillis()), "Hậu", "x");
            Thread.sleep(5);
            st[1].putAll(b.shared().share(look(3), ExportEdits.NONE, "Bình", System.currentTimeMillis()), "Bình", "x");
            for (int i = 0; i < 2; i++) {
                m[0].cycle();
                m[1].cycle();
            }
            for (ProjectStore s : st) {
                SharedDesigns d = SharedDesigns.of(s.records().values());
                assertEquals(look(3), d.now(ExportSpec.ASK).spec());
                assertEquals("Bình", d.now(ExportSpec.ASK).by());
                assertEquals(List.of(look(2), look(1)), d.before(ExportSpec.ASK).stream().map(SharedDesigns.Version::spec).toList());
                assertEquals(e, d.before(ExportSpec.ASK).get(1).edits());
            }
            // taken back after it was sent: everybody has the one of before again
            RowEdits.Step step = RowEdits.put(st[1], b.all(st[1].config()).isEmpty() ? List.of() : b.shared().share(look(4), ExportEdits.NONE, "Bình", System.currentTimeMillis()), "Bình", "x");
            m[1].cycle();
            m[0].cycle();
            assertEquals(look(4), a.get(ExportSpec.ASK, st[0].config()).spec());
            assertEquals(0, RowEdits.undo(st[1], step, "Bình"));
            m[1].cycle();
            m[0].cycle();
            assertEquals(look(3), a.get(ExportSpec.ASK, st[0].config()).spec());
            // a new computer that joins gets it at once
            assertTrue(hub.sheet("_data").toString().contains("xuat:" + ExportSpec.ASK));
        } finally {
            hub.stop();
        }
    }
}
