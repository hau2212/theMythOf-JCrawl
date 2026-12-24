package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.SheetDef;

/** V_16.17: how far the project is says the same everywhere: the page, the menu above, the report by time, the web and the workbook. */
class V1617SameNumbersTest {
    @TempDir
    Path dir;

    @SuppressWarnings("unchecked")
    private static int[] web(ListWorld w, String what) throws Exception {
        Map<String, Object> m = (Map<String, Object>) w.t.ui.web.read(what, Map.of());
        if (what.equals("summary")) {
            Map<String, Object> x = (Map<String, Object>) m.get("excel");
            return new int[] {((Number) x.get("covered")).intValue(), ((Number) x.get("rows")).intValue()};
        }
        List<Map<String, Object>> rows = (List<Map<String, Object>>) m.get("rows");
        assertEquals(((Number) m.get("covered")).longValue(), rows.stream().filter(r -> (Boolean) r.get("found")).count());
        return new int[] {((Number) m.get("covered")).intValue(), rows.size()};
    }

    private void same(ListWorld w, int met, int of, int outside) throws Exception {
        String want = met + "/" + of;
        CoverageStats st = ListWorld.get(() -> w.page().facts().list.stats());
        assertEquals(want + " " + outside, st.met() + "/" + st.listed() + " " + st.outside(), "page");
        assertEquals(want, ListWorld.get(() -> w.t.ui.project.met()[0] + "/" + w.t.ui.project.met()[1]), "menu, report");
        assertEquals(met + " / " + of + " dòng", ListWorld.get(() -> w.t.ui.project.metText()));
        for (String what : List.of("summary", "excel")) {
            int[] n = web(w, what);
            assertEquals(want, n[0] + "/" + n[1], "web " + what);
        }
        assertEquals((long) outside, ((Number) ((Map<?, ?>) w.t.ui.web.read("excel", Map.of())).get("notInExcel")).longValue());
        int chip = ListWorld.get(() -> w.page().table.shown().chips().stream().filter(c -> c.id().equals(ApiList.OUTSIDE)).mapToInt(ApiList.Chip::count).findFirst().orElse(-1));
        assertEquals(outside, chip, "chip");
        // each account: the bar above its column, the project's own count, the cells of the workbook
        ProjectData d = ListWorld.get(() -> w.page().facts().data);
        Path f = dir.resolve("so.xlsx");
        Files.write(f, ProjectWorkbook.xlsx(d, SheetDef.defaults(), ProjectWorkbook.Options.internal(d)));
        Xlsx.Sheet sheet = null;
        for (int i = 0; i < Xlsx.sheetNames(f).size(); i++) {
            Xlsx.Sheet s = Xlsx.read(f, i);
            sheet = s.name().equals("Tổng hợp") ? s : sheet;
        }
        assertNotNull(sheet, Xlsx.sheetNames(f).toString());
        for (String l : d.letters()) {
            assertEquals(st.account(l).text(), d.stats(l).done() + "/" + d.stats(l).list(), l);
        }
        int all = sheet.rows().stream().mapToInt(r -> (int) r.stream().filter(v -> String.valueOf(v).startsWith(AccStatus.DONE.word)).count()).sum();
        assertTrue(all >= d.letters().stream().mapToInt(l -> d.stats(l).done()).sum(), "cells of the workbook: " + all);
    }

    @Test
    void everyPlaceSaysTheSame() throws Exception {
        try (ListWorld w = new ListWorld().open(dir)) {
            same(w, 10, 20, 2);
            ProjectData.Row out = ListWorld.get(() -> w.page().facts().data.rows().stream().filter(r -> r.path.endsWith("/invoice")).findFirst().orElseThrow());
            ProjectData.Row left = ListWorld.get(() -> w.page().facts().data.rows().stream().filter(r -> r.path.equals("/api/v1/products")).findFirst().orElseThrow());
            w.act(() -> w.page().add(List.of(out)));
            w.act(() -> w.page().leaveOut(List.of(left)));
            w.read();
            same(w, 10, 20, 1);
        }
    }

    /** Before the project is read the open account's own rows are told, and with no file nothing is said. */
    @Test
    void withoutAFileNoNumberIsMadeUp() throws Exception {
        try (ListWorld w = new ListWorld().bare(dir)) {
            assertNull(ListWorld.get(() -> w.t.ui.project.coverage()));
            assertEquals("", ListWorld.get(() -> w.t.ui.project.metText()));
            assertEquals("0/0", web(w, "summary")[0] + "/" + web(w, "summary")[1]);
        }
    }
}
