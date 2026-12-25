package themythofcrawl.excel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import themythofcrawl.excel.Xlsx.CellTone;
import themythofcrawl.excel.Xlsx.StyledCell;

/** V_16.18: a sheet the client can only answer in, with links, words to choose from and pictures that stay with their row. */
class V1618XlsxProtectionTest {
    /** CT_Worksheet of ECMA-376: Excel says the file is damaged when the parts of a sheet come in another order. */
    private static final List<String> ORDER = List.of("sheetPr", "dimension", "sheetViews", "sheetFormatPr", "cols", "sheetData", "sheetCalcPr", "sheetProtection", "protectedRanges",
            "scenarios", "autoFilter", "sortState", "dataConsolidate", "customSheetViews", "mergeCells", "phoneticPr", "conditionalFormatting", "dataValidations", "hyperlinks",
            "printOptions", "pageMargins", "pageSetup", "headerFooter", "rowBreaks", "colBreaks", "customProperties", "cellWatches", "ignoredErrors", "smartTags", "drawing",
            "legacyDrawing", "legacyDrawingHF", "picture", "oleObjects", "controls", "webPublishItems", "tableParts", "extLst");

    static byte[] png(int w, int h) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", b);
        return b.toByteArray();
    }

    static byte[] file() throws Exception {
        List<List<Object>> rows = List.of(
                List.of("qa-1", 1, StyledCell.of("Vì sao?", CellTone.WRAP), new Xlsx.Link("Xem ảnh", "'Ảnh & \"hình\"'!B1"), StyledCell.of("", CellTone.ANSWER), StyledCell.of("", CellTone.ANSWER)),
                List.of("qa-2", 2, StyledCell.of("Why?", CellTone.OTHER_LANGUAGE), "", StyledCell.of("=không phải công thức", CellTone.ANSWER), StyledCell.of("", CellTone.ANSWER)));
        Xlsx.Layout l = new Xlsx.Layout(true, Set.of(0), Map.of(), null, true, List.of(new Xlsx.Choice(5, List.of("Đã trả lời", "Cần hỏi lại"))));
        Xlsx.OutSheet asked = new Xlsx.OutSheet("Hỏi đáp", List.of("Mã", "Câu", "Câu hỏi", "Ảnh", "Trả lời", "Tình trạng"), rows, new int[] {6, 6, 50, 30, 50, 18}, l);
        Xlsx.OutSheet images = new Xlsx.OutSheet("Ảnh & \"hình\"", List.of(), List.of(List.of("qa-1", "Câu 1"), List.of("", "")), new int[] {4, 80}, new Xlsx.Layout(false, Set.of(0), Map.of(), null));
        return Xlsx.write(List.of(asked, images), List.of(List.of(new Xlsx.Picture(1, 3, png(200, 100), "png", 200, 100, 4, true)),
                List.of(new Xlsx.Picture(1, 1, png(300, 100), "png", 300, 100, 0))));
    }

    static Map<String, byte[]> parts(byte[] x) throws Exception {
        Map<String, byte[]> m = new TreeMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(x))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null;) {
                m.put(e.getName(), z.readAllBytes());
            }
        }
        return m;
    }

    static Document xml(byte[] b) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(b));
    }

    static List<Element> all(Document d, String name) {
        List<Element> l = new ArrayList<>();
        var n = d.getElementsByTagNameNS("*", name);
        for (int i = 0; i < n.getLength(); i++) {
            l.add((Element) n.item(i));
        }
        return l;
    }

    @Test
    void thePartsOfASheetAreInTheOrderExcelWants() throws Exception {
        for (Map.Entry<String, byte[]> p : parts(file()).entrySet()) {
            if (!p.getKey().startsWith("xl/worksheets/sheet")) {
                continue;
            }
            int at = -1;
            for (Node n = xml(p.getValue()).getDocumentElement().getFirstChild(); n != null; n = n.getNextSibling()) {
                int i = ORDER.indexOf(n.getLocalName());
                assertTrue(i > at, p.getKey() + ": " + n.getLocalName() + " comes too late");
                at = i;
            }
        }
    }

    @Test
    void onlyTheAnswersAreOpen() throws Exception {
        Map<String, byte[]> p = parts(file());
        Document sheet = xml(p.get("xl/worksheets/sheet1.xml")), styles = xml(p.get("xl/styles.xml"));
        Element lock = all(sheet, "sheetProtection").get(0);
        assertEquals("1", lock.getAttribute("sheet"));
        assertFalse(lock.hasAttribute("password") || lock.hasAttribute("hashValue"), "a password nobody knows would lock the team out");
        assertFalse(lock.hasAttribute("objects"), "the client can paste a picture");
        for (String may : List.of("sort", "autoFilter", "formatColumns", "formatRows")) {
            assertEquals("0", lock.getAttribute(may), may);
        }
        List<Element> xf = new ArrayList<>();
        for (Node n = all(styles, "cellXfs").get(0).getFirstChild(); n != null; n = n.getNextSibling()) {
            xf.add((Element) n);
        }
        assertEquals(xf.size(), Integer.parseInt(all(styles, "cellXfs").get(0).getAttribute("count")));
        long own = java.util.Arrays.stream(CellTone.values()).filter(t -> t != CellTone.CHANGED && t != CellTone.FRESH).count(); // those two only colour the ground of another
        assertEquals(own, xf.size());
        assertEquals(all(styles, "fill").size(), Integer.parseInt(all(styles, "fills").get(0).getAttribute("count")));
        assertEquals(all(styles, "border").size(), Integer.parseInt(all(styles, "borders").get(0).getAttribute("count")));
        List<String> open = new ArrayList<>();
        for (Element c : all(sheet, "c")) {
            var pr = xf.get(c.getAttribute("s").isEmpty() ? 0 : Integer.parseInt(c.getAttribute("s"))).getElementsByTagNameNS("*", "protection");
            if (pr.getLength() > 0 && "0".equals(((Element) pr.item(0)).getAttribute("locked"))) {
                open.add(c.getAttribute("r"));
            }
        }
        assertEquals(List.of("E2", "F2", "E3", "F3"), open);
        assertTrue(all(xml(p.get("xl/worksheets/sheet2.xml")), "sheetProtection").isEmpty());
    }

    @Test
    void linksWordsAndPictures() throws Exception {
        Map<String, byte[]> p = parts(file());
        Document sheet = xml(p.get("xl/worksheets/sheet1.xml"));
        Element link = all(sheet, "hyperlink").get(0);
        assertEquals("D2", link.getAttribute("ref"));
        assertEquals("'Ảnh & \"hình\"'!B1", link.getAttribute("location"));
        Element choice = all(sheet, "dataValidation").get(0);
        assertEquals("F2:F3", choice.getAttribute("sqref"));
        assertEquals("\"Đã trả lời,Cần hỏi lại\"", all(sheet, "formula1").get(0).getTextContent());
        Document in = xml(p.get("xl/drawings/drawing1.xml"));
        Element anchor = all(in, "twoCellAnchor").get(0);
        assertEquals("twoCell", anchor.getAttribute("editAs"));
        for (String end : List.of("from", "to")) {
            Element e = all(in, end).get(0);
            assertEquals("3", e.getElementsByTagNameNS("*", "col").item(0).getTextContent(), end);
            assertEquals("2", e.getElementsByTagNameNS("*", "row").item(0).getTextContent(), end);
        }
        assertEquals(1, all(xml(p.get("xl/drawings/drawing2.xml")), "oneCellAnchor").size());
    }

    @Test
    void whatIsWrittenIsReadBack(@TempDir Path dir) throws Exception {
        Path f = Files.write(dir.resolve("a.xlsx"), file());
        List<Xlsx.Sheet> s = Xlsx.readAll(f);
        assertEquals("Xem ảnh", s.get(0).rows().get(1).get(3));
        assertEquals("=không phải công thức", s.get(0).rows().get(2).get(4));
        List<Xlsx.InPicture> pics = Xlsx.readPictures(f);
        assertEquals(2, pics.size());
        assertEquals("Hỏi đáp", pics.get(0).sheet());
        assertEquals(2, pics.get(0).row());
        assertTrue(new String(parts(file()).get("xl/worksheets/sheet1.xml"), StandardCharsets.UTF_8).contains("autoFilter"));
    }
}
