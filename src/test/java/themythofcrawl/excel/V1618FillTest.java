package themythofcrawl.excel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.Speed;

/** V_16.18 (Q1): words go into chosen cells of a copy of somebody else's workbook, and nothing else changes. */
class V1618FillTest {
    @TempDir
    Path dir;

    private static final String NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    /** A workbook of two sheets, the first one with this between its tags. */
    static Map<String, byte[]> book(String px, String sheet, Charset cs) {
        String ns = px.isEmpty() ? "xmlns=\"" + NS + "\"" : "xmlns:" + px.replace(":", "") + "=\"" + NS + "\"";
        Map<String, byte[]> m = new LinkedHashMap<>();
        m.put("[Content_Types].xml", ("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/></Types>").getBytes(StandardCharsets.UTF_8));
        m.put("xl/workbook.xml", ("<?xml version=\"1.0\"?><workbook xmlns=\"" + NS + "\" xmlns:r=\"" + REL + "\"><sheets><sheet name=\"API\" sheetId=\"1\" r:id=\"rId7\"/><sheet name=\"Khác\" sheetId=\"2\" r:id=\"rId2\"/></sheets>"
                + "<definedNames><definedName name=\"x\">API!$A$1</definedName></definedNames></workbook>").getBytes(StandardCharsets.UTF_8));
        m.put("xl/_rels/workbook.xml.rels", ("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId7\" Type=\"" + REL + "/worksheet\" Target=\"worksheets/bang.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"" + REL + "/worksheet\" Target=\"/xl/worksheets/khac.xml\"/></Relationships>").getBytes(StandardCharsets.UTF_8));
        String xml = "<?xml version=\"1.0\" encoding=\"" + cs.name() + "\" standalone=\"yes\"?>\r\n<" + px + "worksheet " + ns + ">" + sheet + "</" + px + "worksheet>";
        m.put("xl/worksheets/bang.xml", xml.getBytes(cs));
        m.put("xl/worksheets/khac.xml", ("<worksheet xmlns=\"" + NS + "\"><sheetData><row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>nguyên</t></is></c></row></sheetData></worksheet>").getBytes(StandardCharsets.UTF_8));
        m.put("xl/media/anh.png", new byte[] {1, 2, 3, 0, -1, 13, 10});
        return m;
    }

    static Path save(Path f, Map<String, byte[]> parts) throws IOException {
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(f))) {
            for (Map.Entry<String, byte[]> e : parts.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        return f;
    }

    static Map<String, byte[]> parts(Path f) throws IOException {
        Map<String, byte[]> m = new LinkedHashMap<>();
        try (ZipFile z = new ZipFile(f.toFile())) {
            for (var e = z.entries(); e.hasMoreElements();) {
                ZipEntry x = e.nextElement();
                m.put(x.getName(), z.getInputStream(x).readAllBytes());
            }
        }
        return m;
    }

    private static SortedMap<Integer, SortedMap<Integer, Object>> cells(Object... rowColValue) {
        SortedMap<Integer, SortedMap<Integer, Object>> m = new TreeMap<>();
        for (int i = 0; i < rowColValue.length; i += 3) {
            m.computeIfAbsent((Integer) rowColValue[i], k -> new TreeMap<>()).put((Integer) rowColValue[i + 1], rowColValue[i + 2]);
        }
        return m;
    }

    private static final SortedMap<Integer, Integer> NONE = new TreeMap<>();

    private String filled(String sheet, SortedMap<Integer, SortedMap<Integer, Object>> cells, SortedMap<Integer, Integer> widths, int like) throws IOException {
        Path a = save(dir.resolve("a.xlsx"), book("", sheet, StandardCharsets.UTF_8)), b = dir.resolve("b.xlsx");
        XlsxFill.write(a, 0, cells, widths, like, b);
        String x = new String(parts(b).get("xl/worksheets/bang.xml"), StandardCharsets.UTF_8);
        return x.substring(x.indexOf("<worksheet"));
    }

    @Test
    void oneCellIsChangedAndTheRestStaysAsItWasWritten() throws Exception {
        String before = "<sheetPr><tabColor rgb=\"FF00B050\"/></sheetPr><dimension ref=\"A1:C3\"/><cols><col min=\"1\" max=\"3\" width=\"20\"/></cols>"
                + "<sheetData><row r=\"1\" spans=\"1:3\" ht=\"30\" customHeight=\"1\"><c r=\"A1\" s=\"4\" t=\"s\"><v>0</v></c><c r=\"C1\" s=\"5\"><v>12.50</v></c></row>\r\n  <row r=\"3\"><c r=\"A3\" s='7'/><c r=\"C3\"><f>SUM(C1:C2)</f><v>1</v></c></row></sheetData>";
        String after = "<conditionalFormatting sqref=\"C1:C9\"><cfRule type=\"cellIs\" dxfId=\"0\" priority=\"1\" operator=\"equal\"><formula>\"Đạt\"</formula></cfRule></conditionalFormatting><pageMargins left=\"0.7\"/>";
        String x = filled(before + after, cells(3, 0, "Đạt & <xong>"), NONE, 0);
        assertEquals("<worksheet xmlns=\"" + NS + "\">" + before.replace("<c r=\"A3\" s='7'/>", "<c r=\"A3\" s=\"7\" t=\"inlineStr\"><is><t xml:space=\"preserve\">Đạt &amp; &lt;xong&gt;</t></is></c>") + after + "</worksheet>", x);
        Map<String, byte[]> a = parts(dir.resolve("a.xlsx")), b = parts(dir.resolve("b.xlsx"));
        assertEquals(new ArrayList<>(a.keySet()), new ArrayList<>(b.keySet()), "the parts stand in the same order");
        for (String n : a.keySet()) {
            if (!n.equals("xl/worksheets/bang.xml") && !n.equals("xl/workbook.xml")) {
                assertArrayEquals(a.get(n), b.get(n), n);
            }
        }
        assertTrue(new String(b.get("xl/workbook.xml"), StandardCharsets.UTF_8).contains("</definedNames><calcPr fullCalcOnLoad=\"1\"/></workbook>"), "the sum is worked out again when it is opened");
    }

    @Test
    void missingRowsAndCellsArePutWhereTheyBelong() throws Exception {
        String x = filled("<dimension ref=\"B2\"/><sheetData><row r=\"2\" spans=\"2:2\"><c r=\"B2\"><v>1</v></c></row><row r=\"5\"/><row r=\"9\" s=\"3\" customFormat=\"1\"><c r=\"D9\"><v>4</v></c><extLst><ext uri=\"x\"/></extLst></row></sheetData>",
                cells(1, 0, "trên", 2, 0, "trước", 2, 2, "sau", 4, 1, "giữa", 5, 3, 7, 9, 5, "cuối", 12, 0, "dưới"), NONE, 0);
        assertEquals("<worksheet xmlns=\"" + NS + "\"><dimension ref=\"A1:F12\"/><sheetData>"
                + "<row r=\"1\">" + text("A1", "trên") + "</row>"
                + "<row r=\"2\">" + text("A2", "trước") + "<c r=\"B2\"><v>1</v></c>" + text("C2", "sau") + "</row>"
                + "<row r=\"4\">" + text("B4", "giữa") + "</row>"
                + "<row r=\"5\"><c r=\"D5\"><v>7</v></c></row>"
                + "<row r=\"9\" s=\"3\" customFormat=\"1\"><c r=\"D9\"><v>4</v></c>" + text("F9", "cuối").replace("\"F9\"", "\"F9\" s=\"3\"") + "<extLst><ext uri=\"x\"/></extLst></row>"
                + "<row r=\"12\">" + text("A12", "dưới") + "</row></sheetData></worksheet>", x);
    }

    private static String text(String ref, String s) {
        return "<c r=\"" + ref + "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">" + s + "</t></is></c>";
    }

    @Test
    void anEmptySheetAndOneWithoutPlacesInItsTags() throws Exception {
        assertEquals("<worksheet xmlns=\"" + NS + "\"><sheetData><row r=\"2\">" + text("B2", "x") + "</row></sheetData></worksheet>", filled("<sheetData/>", cells(2, 1, "x"), NONE, 0));
        // cells and rows without r stand one after the other
        String x = filled("<sheetData><row><c><v>1</v></c><c><v>2</v></c></row><row><c><v>3</v></c></row></sheetData>", cells(2, 0, "ba", 2, 1, "bốn"), NONE, 0);
        assertEquals("<worksheet xmlns=\"" + NS + "\"><sheetData><row><c><v>1</v></c><c><v>2</v></c></row><row>" + text("A2", "ba") + text("B2", "bốn") + "</row></sheetData></worksheet>", x);
    }

    @Test
    void aNewColumnLooksLikeTheOneBesideItAndIsNeverHidden() throws Exception {
        SortedMap<Integer, Integer> w = new TreeMap<>(Map.of(2, 20, 3, 12));
        String x = filled("<sheetFormatPr defaultRowHeight=\"15\"/><cols><col min=\"1\" max=\"1\" width=\"5\"/><col min=\"2\" max=\"16384\" width=\"9\" hidden=\"1\" style=\"2\"/></cols>"
                + "<sheetData><row r=\"1\"><c r=\"A1\" s=\"8\"/><c r=\"B1\" s=\"9\" t=\"s\"><v>0</v></c></row><row r=\"2\"><c r=\"B2\" s=\"6\"/><c r=\"C2\" s=\"1\"/></row><row r=\"3\"><c r=\"A3\"><v>1</v></c></row></sheetData>",
                cells(1, 2, "Kết quả", 1, 3, "Ghi chú", 2, 2, "Đạt", 3, 2, "Lỗi"), w, 1);
        assertTrue(x.contains("<cols><col min=\"1\" max=\"1\" width=\"5\"/><col min=\"2\" max=\"2\" width=\"9\" hidden=\"1\" style=\"2\"/><col min=\"3\" max=\"3\" width=\"20.7109375\" customWidth=\"1\"/>"
                + "<col min=\"4\" max=\"4\" width=\"12.7109375\" customWidth=\"1\"/><col min=\"5\" max=\"16384\" width=\"9\" hidden=\"1\" style=\"2\"/></cols>"), x);
        assertTrue(x.contains("<c r=\"C1\" s=\"9\" t=\"inlineStr\">") && x.contains("<c r=\"D1\" s=\"9\" t=\"inlineStr\">"), "the heading looks like a heading");
        assertTrue(x.contains("<c r=\"C2\" s=\"6\" t=\"inlineStr\">"), x);
        assertTrue(x.contains("<c r=\"C3\" s=\"2\" t=\"inlineStr\">"), x);
        String y = filled("<sheetData><row r=\"1\"><c r=\"A1\"><v>1</v></c></row></sheetData>", cells(1, 1, "a"), new TreeMap<>(Map.of(1, 15)), 0);
        assertTrue(y.contains("<cols><col min=\"2\" max=\"2\" width=\"15.7109375\" customWidth=\"1\"/></cols><sheetData>"), y);
    }

    @Test
    void whatIsWrittenIsWhatIsRead() throws Exception {
        String[] says = {"một\nhai", "  đầu cuối  ", "=1+1", "_x000D_", "a_x0041_b", "\"'<>&]]>", "tab\tđây", "xuống\r\nnhà", "\uD83D\uDE00 ngôi sao", "0012", "x".repeat(40_000), "a\u0001b"};
        String[] read = {"một\nhai", "  đầu cuối  ", "=1+1", "_x005F_x000D_", "a_x005F_x0041_b", "\"'<>&]]>", "tab\tđây", "xuống\nnhà", "\uD83D\uDE00 ngôi sao", "0012", "x".repeat(XlsxFill.LONGEST), "ab"};
        for (Charset cs : List.of(StandardCharsets.UTF_8, StandardCharsets.UTF_16)) {
            for (String px : List.of("", "x:")) {
                Path a = save(dir.resolve("a.xlsx"), book(px, "<" + px + "sheetData><!-- <row r=\"1\"> --><" + px + "row r=\"1\"><" + px + "c r=\"A1\"><" + px + "v>5</" + px + "v></" + px + "c></" + px + "row></" + px + "sheetData>", cs));
                SortedMap<Integer, SortedMap<Integer, Object>> m = new TreeMap<>();
                for (int i = 0; i < says.length; i++) {
                    m.put(i + 2, new TreeMap<>(Map.of(1, says[i], 2, i * 1.5)));
                }
                XlsxFill.write(a, 0, m, NONE, 0, dir.resolve("b.xlsx"));
                Xlsx.Sheet s = Xlsx.read(dir.resolve("b.xlsx"), 0);
                assertEquals(5L, s.rows().get(0).get(0));
                for (int i = 0; i < says.length; i++) {
                    assertEquals(read[i], s.rows().get(i + 1).get(1), cs + px + i);
                    assertEquals(i * 1.5, ((Number) s.rows().get(i + 1).get(2)).doubleValue());
                }
                assertEquals("nguyên", Xlsx.read(dir.resolve("b.xlsx"), 1).rows().get(0).get(0));
            }
        }
    }

    @Test
    void aFileIsNeverWrittenOverItself() throws Exception {
        Path a = save(dir.resolve("a.xlsx"), book("", "<sheetData/>", StandardCharsets.UTF_8));
        byte[] was = Files.readAllBytes(a);
        assertThrows(IOException.class, () -> XlsxFill.write(a, 0, cells(1, 0, "x"), NONE, 0, dir.resolve("./a.xlsx")));
        assertArrayEquals(was, Files.readAllBytes(a));
        try (var l = Files.list(dir)) {
            assertEquals(1, l.count(), "nothing is left lying about");
        }
    }

    @Test
    void whatMustNotBeWrittenIsSeen() throws Exception {
        Map<String, byte[]> b = book("", "<sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\"/><c r=\"Z1\" s=\"4\"/></row>"
                + "<row r=\"2\"><c r=\"A2\"><f>1+1</f><v>2</v></c><c r=\"C2\"><f t=\"shared\" ref=\"C2:C4\" si=\"0\">A2</f></c><c r=\"D2\"><f t=\"array\" ref=\"D2:D9\">A1:A8</f></c></row><row r=\"3\"><c r=\"C3\"><f t=\"shared\" si=\"0\"/><v>1</v></c></row></sheetData>"
                + "<mergeCells count=\"2\"><mergeCell ref=\"E2:F4\"/><mergeCell ref=\"A20:H20\"/></mergeCells>"
                + "<dataValidations count=\"3\"><dataValidation type=\"list\" allowBlank=\"1\" sqref=\"G2:G9 I2\"><formula1>\"Đạt, Không đạt,N/A\"</formula1></dataValidation>"
                + "<dataValidation type=\"list\" sqref=\"J2:J9\"><formula1>'Khác'!$A$1:$A$3</formula1></dataValidation><dataValidation type=\"whole\" sqref=\"K2\"><formula1>1</formula1></dataValidation></dataValidations>"
                + "<extLst><ext xmlns:x14=\"y\"><x14:dataValidations xmlns:xm=\"z\"><x14:dataValidation type=\"list\"><x14:formula1><xm:f>Khác!$A$1</xm:f></x14:formula1><xm:sqref>L2:L5</xm:sqref></x14:dataValidation></x14:dataValidations></ext></extLst>",
                StandardCharsets.UTF_8);
        b.put("xl/worksheets/_rels/bang.xml.rels", ("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"" + REL + "/table\" Target=\"../tables/table1.xml\"/></Relationships>").getBytes(StandardCharsets.UTF_8));
        b.put("xl/tables/table1.xml", ("<table xmlns=\"" + NS + "\" id=\"1\" name=\"T\" ref=\"A1:M9\"/>").getBytes(StandardCharsets.UTF_8));
        XlsxFill.Look l = XlsxFill.look(save(dir.resolve("a.xlsx"), b), 0);
        assertTrue(l.formula(2, 0) && l.formula(2, 2) && l.formula(3, 2) && l.formula(2, 3) && l.formula(9, 3));
        assertFalse(l.formula(1, 0) || l.formula(10, 3) || l.formula(4, 2));
        assertEquals(new XlsxFill.Area(2, 4, 4, 5), l.merged(3, 5));
        assertNull(l.merged(5, 5));
        assertEquals(List.of("Đạt", "Không đạt", "N/A"), l.allowed().get(6));
        assertEquals(List.of("Đạt", "Không đạt", "N/A"), l.allowed().get(8));
        assertEquals(List.of("nguyên"), l.allowed().get(9));
        assertEquals(List.of("nguyên"), l.allowed().get(11));
        assertNull(l.allowed().get(10));
        assertEquals(13, l.free(), "the table reaches to M; Z only has a colour");
    }

    @Test
    void manySheetsOfEveryShape() throws Exception {
        for (long seed = 0; seed < 400; seed++) {
            Random r = new Random(seed);
            String px = r.nextInt(4) == 0 ? "x:" : "";
            Map<Long, Object> model = new TreeMap<>();
            StringBuilder sb = new StringBuilder();
            if (r.nextBoolean()) {
                sb.append("<").append(px).append("dimension ref=\"A1:C3\"/>");
            }
            if (r.nextBoolean()) {
                sb.append("<").append(px).append("cols><").append(px).append("col min=\"").append(1 + r.nextInt(4)).append("\" max=\"").append(5 + r.nextInt(20)).append("\" width=\"9\" style=\"1\"/></").append(px).append("cols>");
            }
            sb.append("<").append(px).append("sheetData>");
            int row = 0;
            for (int i = r.nextInt(9); i > 0; i--) {
                boolean said = r.nextInt(5) > 0;
                row += said ? 1 + r.nextInt(3) : 1;
                sb.append(r.nextInt(3) == 0 ? "\n  " : "").append("<").append(px).append("row").append(said ? " r=\"" + row + "\"" : "").append(r.nextBoolean() ? " spans=\"1:4\"" : "");
                int n = r.nextInt(6), col = -1;
                if (n == 0) {
                    sb.append("/>");
                    continue;
                }
                sb.append('>');
                for (; n > 0; n--) {
                    boolean at = r.nextInt(5) > 0;
                    col += at ? 1 + r.nextInt(3) : 1;
                    sb.append("<").append(px).append("c").append(at ? " r=\"" + Xlsx.column(col) + row + "\"" : "").append(r.nextBoolean() ? " s=\"" + r.nextInt(5) + "\"" : "");
                    int v = r.nextInt(1000);
                    switch (r.nextInt(4)) {
                        case 0 -> sb.append("/>");
                        case 1 -> {
                            sb.append(" t=\"inlineStr\"><").append(px).append("is><").append(px).append("t>c&gt;").append(v).append("</").append(px).append("t></").append(px).append("is></").append(px).append("c>");
                            model.put(XlsxFill.at(row, col), "c>" + v);
                        }
                        default -> {
                            sb.append("><").append(px).append("v>").append(v).append("</").append(px).append("v></").append(px).append("c>");
                            model.put(XlsxFill.at(row, col), (long) v);
                        }
                    }
                }
                sb.append("</").append(px).append("row>");
            }
            sb.append("</").append(px).append("sheetData>");
            SortedMap<Integer, SortedMap<Integer, Object>> put = new TreeMap<>();
            for (int i = 1 + r.nextInt(12); i > 0; i--) {
                int a = 1 + r.nextInt(16), c = r.nextInt(14);
                String s = "đ" + r.nextInt(1000);
                put.computeIfAbsent(a, k -> new TreeMap<>()).put(c, s);
                model.put(XlsxFill.at(a, c), s);
            }
            SortedMap<Integer, Integer> w = new TreeMap<>();
            if (r.nextBoolean()) {
                w.put(r.nextInt(14), 10);
            }
            Path a = save(dir.resolve("a.xlsx"), book(px, sb.toString(), StandardCharsets.UTF_8)), b = dir.resolve("b.xlsx");
            XlsxFill.write(a, 0, put, w, r.nextInt(5), b);
            Map<Long, Object> got = new TreeMap<>();
            List<List<Object>> rows = Xlsx.read(b, 0).rows();
            for (int i = 0; i < rows.size(); i++) {
                for (int c = 0; c < rows.get(i).size(); c++) {
                    if (rows.get(i).get(c) != null) {
                        got.put(XlsxFill.at(i + 1, c), rows.get(i).get(c));
                    }
                }
            }
            assertEquals(model, got, "seed " + seed + "\n" + sb);
            order(new String(parts(b).get("xl/worksheets/bang.xml"), StandardCharsets.UTF_8), seed);
        }
    }

    /** Excel refuses a sheet whose rows, cells or columns do not go up. */
    private static void order(String xml, long seed) {
        int row = 0, col = -1, to = 0;
        var m = java.util.regex.Pattern.compile("<(?:x:)?(row|c|col)\\b([^<>]*)>").matcher(xml);
        while (m.find()) {
            var ref = java.util.regex.Pattern.compile(" r=\"([A-Z]*)(\\d+)\"").matcher(m.group(2));
            boolean said = ref.find();
            switch (m.group(1)) {
                case "row" -> {
                    int n = said ? Integer.parseInt(ref.group(2)) : row + 1;
                    assertTrue(n > row, "seed " + seed + ": row " + n + " after " + row);
                    row = n;
                    col = -1;
                }
                case "c" -> {
                    int n = said ? Xlsx.columnIndex(ref.group(1)) : col + 1;
                    assertTrue(n > col && (!said || Integer.parseInt(ref.group(2)) == row), "seed " + seed + ": cell " + m.group());
                    col = n;
                }
                default -> {
                    var a = java.util.regex.Pattern.compile("min=\"(\\d+)\" max=\"(\\d+)\"").matcher(m.group(2));
                    assertTrue(a.find() && Integer.parseInt(a.group(1)) > to && Integer.parseInt(a.group(2)) >= Integer.parseInt(a.group(1)), "seed " + seed + ": " + m.group());
                    to = Integer.parseInt(a.group(2));
                }
            }
        }
    }

    @Test
    @Speed
    void aBigFileIsQuick() throws Exception {
        StringBuilder sb = new StringBuilder("<sheetData>");
        for (int r = 1; r <= 20_000; r++) {
            sb.append("<row r=\"").append(r).append("\">");
            for (int c = 0; c < 15; c++) {
                sb.append("<c r=\"").append(Xlsx.column(c)).append(r).append("\" s=\"1\" t=\"inlineStr\"><is><t>/api/v1/don-hang/").append(r).append("</t></is></c>");
            }
            sb.append("</row>");
        }
        Path a = save(dir.resolve("a.xlsx"), book("", sb.append("</sheetData>").toString(), StandardCharsets.UTF_8));
        SortedMap<Integer, SortedMap<Integer, Object>> m = new TreeMap<>();
        for (int r = 1; r <= 20_000; r++) {
            m.put(r, new TreeMap<>(Map.of(3, "Đạt", 15, "ghi")));
        }
        long t = System.nanoTime();
        XlsxFill.look(a, 0);
        XlsxFill.write(a, 0, m, new TreeMap<>(Map.of(15, 20)), 14, dir.resolve("b.xlsx"));
        long ms = (System.nanoTime() - t) / 1_000_000;
        System.out.println("20,000 rows x 15: looked at and filled in " + ms + " ms");
        assertTrue(ms < 15_000, ms + " ms");
    }
}
