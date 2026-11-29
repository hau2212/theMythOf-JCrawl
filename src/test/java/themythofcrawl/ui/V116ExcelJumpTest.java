package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;

/** V_11.6: the Excel chip opens a copy of the standard file with the API's row selected. */
class V116ExcelJumpTest {
    static String part(Path f, String name) throws Exception {
        try (ZipFile z = new ZipFile(f.toFile())) {
            return new String(z.getInputStream(z.getEntry(name)).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void copyOpensOnTheRowAndOriginalIsUntouched(@TempDir Path dir) throws Exception {
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 1; i <= 60; i++) {
            rows.add(List.of(String.valueOf(i), "GET", "/api/x/" + i));
        }
        byte[] wb = Xlsx.write(List.of(
                new Xlsx.OutSheet("Info", List.of("A"), List.of(List.of("x")), new int[] {10}),
                new Xlsx.OutSheet("API", List.of("STT", "PROTOCOL", "PATH"), rows, new int[] {6, 8, 30})));
        Path src = dir.resolve("chuan.xlsx");
        Files.write(src, wb);
        byte[] before = Files.readAllBytes(src);

        Xlsx.Sheet s = Xlsx.read(src, 1);
        TargetList tl = TargetList.fromRows(s.rows(), "chuan.xlsx", s.name()).withFile(src.toString(), "", 1);
        TargetEntry e57 = tl.entries().stream().filter(e -> e.path().equals("/api/x/57")).findFirst().orElseThrow();
        assertEquals(58, e57.rowNo(), "header row 1 + data: /api/x/57 is Excel row 58");

        Path out = ExcelJump.prepare(tl, e57, dir.resolve("tmp"));
        assertNotNull(out);
        assertTrue(out.getFileName().toString().contains("dong 58"));
        String sheet = part(out, "xl/worksheets/sheet2.xml");
        assertTrue(sheet.contains("activeCell=\"A58\""), sheet.substring(0, Math.min(600, sheet.length())));
        assertTrue(sheet.contains("sqref=\"A58:XFD58\""));
        assertTrue(sheet.contains("tabSelected=\"1\""));
        assertFalse(part(out, "xl/worksheets/sheet1.xml").contains("tabSelected=\"1\""));
        assertTrue(part(out, "xl/workbook.xml").contains("activeTab=\"1\""));
        // the copy is still a readable workbook with the same data
        assertEquals(s.rows().size(), Xlsx.read(out, 1).rows().size());
        assertArrayEquals(before, Files.readAllBytes(src), "original untouched");
        assertEquals("'API'!A58", ExcelJump.where(tl, e57));

        // list saved / loaded keeps the file
        TargetList back = TargetList.fromJson(tl.toJson());
        assertEquals(src.toString(), back.file());
        assertEquals(1, back.sheetIndex());

        // missing original -> project copy, then none
        Path copy = dir.resolve("copy.xlsx");
        Files.copy(src, copy);
        TargetList moved = TargetList.fromRows(s.rows(), "x", s.name()).withFile(dir.resolve("gone.xlsx").toString(), copy.toString(), 1);
        assertEquals(copy, ExcelJump.source(moved));
        TargetList none = TargetList.fromRows(s.rows(), "x", s.name()).withFile(dir.resolve("gone.xlsx").toString(), "", 1);
        assertNull(ExcelJump.prepare(none, e57, dir.resolve("tmp")));
    }

    @Test
    void frozenPaneAndBlankRowsKeepRealRowNumbers() {
        String xml = "<worksheet><dimension ref=\"A1:C9\"/><sheetViews><sheetView workbookViewId=\"0\">"
                + "<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>"
                + "<sheetData/></worksheet>";
        String out = Xlsx.selectRowForTest(xml, 30);
        assertTrue(out.contains("state=\"frozen\""), out);
        assertTrue(out.contains("topLeftCell=\"A26\""), out);
        assertTrue(out.contains("pane=\"bottomLeft\" activeCell=\"A30\""), out);
        String bare = Xlsx.selectRowForTest("<worksheet><dimension ref=\"A1\"/><sheetData/></worksheet>", 3);
        assertTrue(bare.indexOf("<sheetViews>") > bare.indexOf("<dimension") && bare.indexOf("<sheetViews>") < bare.indexOf("<sheetData"), bare);
    }
}
