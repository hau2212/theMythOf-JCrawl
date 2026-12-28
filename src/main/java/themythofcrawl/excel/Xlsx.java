package themythofcrawl.excel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/**
 * Minimal .xlsx reader / writer on the JDK alone (java.util.zip + the JDK's DOM parser), so it works
 * inside Burp's extension class loader with no third-party jar.
 */
public final class Xlsx {
    private static final long MAX_PART = 40L * 1024 * 1024;
    private static final String NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    static final String NS_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String NS_PKG = "http://schemas.openxmlformats.org/package/2006/relationships";

    private Xlsx() {
    }

    /** One worksheet: name + rows (each row a list of String / Long / Double / Boolean / null). */
    public record Sheet(String name, List<List<Object>> rows) {
    }

    /** Semantic Excel cell styles rendered natively in Microsoft Excel Online, Desktop Excel, and Google Sheets. */
    public enum CellTone {
        DEFAULT(0),
        HEADER(1),
        DONE_GREEN(2),
        INFO_YELLOW(3),
        MISSING_RED(4),
        OOS_GRAY(5),
        CONFLICT_ORANGE(6),
        DOING_BLUE(7),
        DENIED_SLATE(8),
        ERROR_RED(9),
        QA_PURPLE(10),
        BOLD(11),
        WRAP(12),
        TITLE(13),
        PERCENT(14),
        LINK(15),
        HINT(16),
        /** V_16.18: where the client writes: tinted, framed, and the only kind of cell that can be typed into on a locked sheet. */
        ANSWER(17),
        /** V_16.18: said in the other language because nobody wrote it in the one of the file. */
        OTHER_LANGUAGE(18),
        /** V_16.20: not as it was in the last file, and a row that was not in it: only the ground is coloured, see {@link Xlsx#marked}. */
        CHANGED(0), FRESH(0);

        final int styleIndex;

        CellTone(int styleIndex) {
            this.styleIndex = styleIndex;
        }
    }

    /**
     * V_16.19: what the user did to the look of one cell, on top of how JCrawl writes it. Null = as it is.
     *
     * @param tone {@link CellTone#DEFAULT} = no colour
     */
    public record Look(CellTone tone, Boolean bold, Boolean wrap) {
        public static final Look NONE = new Look(null, null, null);

        public boolean none() {
            return equals(NONE);
        }
    }

    /** Wrapper for a cell value with an explicit Excel fill/font style. */
    public record StyledCell(Object value, CellTone tone, Look look) {
        public StyledCell {
            tone = tone == null ? CellTone.DEFAULT : tone;
            look = look == null ? Look.NONE : look;
        }

        public static StyledCell of(Object value, CellTone tone) {
            return new StyledCell(value, tone, Look.NONE);
        }

        public StyledCell with(Look l) {
            return new StyledCell(value, tone, l);
        }
    }

    /** V_11.4: a formula (without '=') and the value it gives now, so viewers that do not recalculate still show it. */
    public record Formula(String expr, Object cached, CellTone tone) {
        public static Formula of(String expr, Object cached) {
            return new Formula(expr, cached, CellTone.DEFAULT);
        }
    }

    /** V_16.18: jumps to a place in the same file, {@code location} like 'Ảnh'!A5. */
    public record Link(String text, String location) {
    }

    /** V_16.18: the cells of a column (below the header) offer these words to pick from; anything else may still be left empty. */
    public record Choice(int col, List<String> values) {
    }

    /** V_11.4: a clustered bar chart placed on the sheet (cells A1-style ranges like 'Tổng quan'!$B$3:$D$3). */
    public record Chart(String title, String categories, List<String[]> series, int fromCol, int fromRow, int toCol, int toRow) {
    }

    /**
     * V_11.4 sheet layout: frozen header / auto-filter (normal tables), hidden columns (the row code), explicit row
     * heights, an optional chart.
     *
     * @param locked V_16.18: only {@link CellTone#ANSWER} cells can be changed; there is no password, it is against slips, not against people
     * @param frozen V_16.19: so many columns that can be seen stay at the left while the others are scrolled
     */
    public record Layout(boolean header, Set<Integer> hiddenCols, Map<Integer, Integer> rowHeightsPx, Chart chart, boolean locked, List<Choice> choices, int frozen) {
        public Layout(boolean header, Set<Integer> hiddenCols, Map<Integer, Integer> rowHeightsPx, Chart chart, boolean locked, List<Choice> choices) {
            this(header, hiddenCols, rowHeightsPx, chart, locked, choices, 0);
        }

        public Layout(boolean header, Set<Integer> hiddenCols, Map<Integer, Integer> rowHeightsPx, Chart chart) {
            this(header, hiddenCols, rowHeightsPx, chart, false, List.of());
        }

        public static final Layout TABLE = new Layout(true, Set.of(), Map.of(), null);
    }

    // ------------------------------------------------------------------ reading
    private static DocumentBuilder builder() throws ParserConfigurationException {
        DocumentBuilderFactory f = DocumentBuilderFactory.newDefaultInstance();
        f.setNamespaceAware(true);
        // Spreadsheet parts never declare a DTD: refusing them rules out entity-expansion / XXE.
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        return f.newDocumentBuilder();
    }

    /** Some programs write "xl\\Workbook.xml": Excel opens that too. Null = the file has no such part. */
    static ZipEntry entry(ZipFile z, String name) {
        ZipEntry e = z.getEntry(name);
        if (e == null) {
            for (java.util.Enumeration<? extends ZipEntry> all = z.entries(); all.hasMoreElements();) {
                ZipEntry x = all.nextElement();
                if (x.getName().replace('\\', '/').equalsIgnoreCase(name)) {
                    return x;
                }
            }
        }
        return e;
    }

    static Element part(ZipFile z, String name) throws IOException {
        ZipEntry e = entry(z, name);
        if (e == null) {
            throw new IOException("Thiếu phần " + name + " - đây có đúng là file .xlsx không?");
        }
        if (e.getSize() > MAX_PART) {
            throw new IOException("Phần " + name + " quá lớn");
        }
        try (InputStream in = z.getInputStream(e)) {
            Document doc = builder().parse(in);
            return doc.getDocumentElement();
        } catch (SAXException | ParserConfigurationException ex) {
            throw new IOException("XML không hợp lệ trong " + name + ": " + ex.getMessage(), ex);
        }
    }

    private static String local(Node n) {
        return n.getLocalName() != null ? n.getLocalName() : n.getNodeName();
    }

    static List<Element> descendants(Element root, String localName) {
        List<Element> out = new ArrayList<>();
        collect(root, localName, out);
        return out;
    }

    private static void collect(Node n, String localName, List<Element> out) {
        for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c.getNodeType() == Node.ELEMENT_NODE) {
                if (localName.equals(local(c))) {
                    out.add((Element) c);
                }
                collect(c, localName, out);
            }
        }
    }

    static List<Element> children(Element e, String localName) {
        List<Element> out = new ArrayList<>();
        for (Node c = e.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c.getNodeType() == Node.ELEMENT_NODE && localName.equals(local(c))) {
                out.add((Element) c);
            }
        }
        return out;
    }

    static String allText(Element e, String localName) {
        StringBuilder sb = new StringBuilder();
        for (Element t : descendants(e, localName)) {
            if (!"rPh".equals(local(t.getParentNode()))) {               // V_16.25: how a Japanese word is read, beside the word itself
                sb.append(t.getTextContent());
            }
        }
        return sb.toString();
    }

    public static List<String> sheetNames(Path file) throws IOException {
        try (ZipFile z = new ZipFile(file.toFile())) {
            List<String> names = new ArrayList<>();
            for (Element s : descendants(part(z, "xl/workbook.xml"), "sheet")) {
                names.add(s.getAttribute("name"));
            }
            return names;
        }
    }

    static int columnIndex(String ref) {
        int n = 0;
        for (char ch : ref.toCharArray()) {
            char u = Character.toUpperCase(ch);
            if (u < 'A' || u > 'Z') {
                break;
            }
            n = n * 26 + (u - 'A' + 1);
        }
        return n - 1;
    }

    /** One sheet inside the file: its place, its name on the tab, and the part it stands in. */
    record Part(int index, String sheet, String name) {
    }

    /** {@code sheetIndex} beyond the last sheet means the last one. */
    static Part partOf(ZipFile z, int sheetIndex) throws IOException {
        List<Part> all = parts(z);
        if (all.isEmpty()) {
            throw new IOException("File không có sheet nào");
        }
        return all.get(Math.max(0, Math.min(sheetIndex, all.size() - 1)));
    }

    static List<Part> parts(ZipFile z) throws IOException {
        Map<String, String> targets = new java.util.HashMap<>();
        if (entry(z, "xl/_rels/workbook.xml.rels") != null) {
            for (Element rel : descendants(part(z, "xl/_rels/workbook.xml.rels"), "Relationship")) {
                targets.put(rel.getAttribute("Id"), rel.getAttribute("Target"));
            }
        }
        List<Part> out = new ArrayList<>();
        for (Element sheet : descendants(part(z, "xl/workbook.xml"), "sheet")) {
            String relId = sheet.getAttributeNS(NS_REL, "id");
            if (relId.isEmpty()) {
                relId = sheet.getAttributeNS("http://purl.oclc.org/ooxml/officeDocument/relationships", "id");
            }
            String target = targets.getOrDefault(relId, "worksheets/sheet" + (out.size() + 1) + ".xml");
            String name = target.startsWith("/") ? target.substring(1) : "xl/" + target;
            ZipEntry e = entry(z, name);
            out.add(new Part(out.size(), sheet.getAttribute("name"), e == null ? name : e.getName()));
        }
        return out;
    }

    public static Sheet read(Path file, int sheetIndex) throws IOException {
        try (ZipFile z = new ZipFile(file.toFile())) {
            Part at = partOf(z, sheetIndex);
            return new Sheet(at.sheet(), rows(z, at.name(), shared(z)));
        }
    }

    static List<String> shared(ZipFile z) throws IOException {
        List<String> shared = new ArrayList<>();
        if (entry(z, "xl/sharedStrings.xml") != null) {
            for (Element si : children(part(z, "xl/sharedStrings.xml"), "si")) {
                shared.add(allText(si, "t"));
            }
        }
        return shared;
    }

    static List<List<Object>> rows(ZipFile z, String sheetPart, List<String> shared) throws IOException {
        return rows(part(z, sheetPart), shared);
    }

    static List<List<Object>> rows(Element sheet, List<String> shared) {
        List<List<Object>> rows = new ArrayList<>();
        for (Element row : descendants(sheet, "row")) {
            // V_11.6: rows missing from the XML (blank rows) keep their place, so index + 1 = the Excel row number
            String rn = row.getAttribute("r");
            if (rn.matches("\\d+")) {
                int want = Integer.parseInt(rn) - 1;
                while (rows.size() < want && rows.size() < 1_048_576) {
                    rows.add(new ArrayList<>());
                }
            }
            List<Object> cells = new ArrayList<>();
            int seq = 0;
            for (Element c : children(row, "c")) {
                String ref = c.getAttribute("r");
                int col = ref.isEmpty() ? seq : columnIndex(ref);
                seq = col + 1;
                String kind = c.getAttribute("t");
                List<Element> vs = children(c, "v");
                String v = vs.isEmpty() ? null : vs.get(0).getTextContent();
                Object value;
                switch (kind) {
                    case "s" -> {
                        int i = v == null || v.isBlank() ? -1 : Integer.parseInt(v.trim());       // <v/> is an empty cell
                        value = i >= 0 && i < shared.size() ? shared.get(i) : null;
                    }
                    case "inlineStr" -> value = allText(c, "t");
                    case "b" -> value = "1".equals(v);
                    case "str", "e" -> value = v;
                    default -> value = number(v);
                }
                while (cells.size() <= col) {
                    cells.add(null);
                }
                cells.set(col, value);
            }
            rows.add(cells);
        }
        return rows;
    }

    /**
     * V_11.6: a copy of {@code src} that opens on sheet {@code sheetIndex} with Excel row {@code row} (1-based) selected
     * and scrolled into view. The original file is never touched. Frozen panes are kept.
     */
    public static void copyAtRow(Path src, int sheetIndex, int row, Path out) throws IOException {
        String sheetPart;
        try (ZipFile z = new ZipFile(src.toFile())) {
            Part at = partOf(z, sheetIndex);
            sheetIndex = at.index();
            sheetPart = at.name();
        }
        int r = Math.max(1, row);
        java.nio.file.Files.createDirectories(out.toAbsolutePath().getParent());
        try (java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(java.nio.file.Files.newInputStream(src));
             java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(out))) {
            java.util.zip.ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                byte[] data = in.readAllBytes();
                String name = e.getName();
                if (name.equals("xl/workbook.xml")) {
                    data = activeTab(new String(data, java.nio.charset.StandardCharsets.UTF_8), sheetIndex)
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                } else if (name.equals(sheetPart)) {
                    data = selectRow(new String(data, java.nio.charset.StandardCharsets.UTF_8), r, true)
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                } else if (name.startsWith("xl/worksheets/") && name.endsWith(".xml")) {
                    data = new String(data, java.nio.charset.StandardCharsets.UTF_8).replaceAll("\\stabSelected=\"(1|true)\"", "")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                }
                zo.putNextEntry(new java.util.zip.ZipEntry(name));
                zo.write(data);
                zo.closeEntry();
            }
        }
    }

    /**
     * V_11.6: writes {@code tag} into the workbook's document properties (keywords), which Excel desktop and Excel
     * Online keep when the client saves: a file sent back by mail is recognised even under another name.
     */
    public static byte[] withTag(byte[] xlsx, String tag) throws IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream(xlsx.length + 1024);
        boolean hadCore = false;
        try (java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(xlsx));
             java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(bo)) {
            java.util.zip.ZipEntry e;
            List<String> names = new ArrayList<>();
            List<byte[]> datas = new ArrayList<>();
            while ((e = in.getNextEntry()) != null) {
                names.add(e.getName());
                datas.add(in.readAllBytes());
            }
            hadCore = names.contains("docProps/core.xml");
            for (int i = 0; i < names.size(); i++) {
                String n = names.get(i);
                String txt = null;
                if (n.equals("docProps/core.xml")) {
                    txt = new String(datas.get(i), java.nio.charset.StandardCharsets.UTF_8)
                            .replaceAll("<cp:keywords>.*?</cp:keywords>|<cp:keywords/>", "");
                    txt = txt.replace("</cp:coreProperties>", "<cp:keywords>" + esc(tag) + "</cp:keywords></cp:coreProperties>");
                } else if (!hadCore && n.equals("[Content_Types].xml")) {
                    txt = new String(datas.get(i), java.nio.charset.StandardCharsets.UTF_8).replace("</Types>",
                            "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/></Types>");
                } else if (!hadCore && n.equals("_rels/.rels")) {
                    txt = new String(datas.get(i), java.nio.charset.StandardCharsets.UTF_8).replace("</Relationships>",
                            "<Relationship Id=\"rIdCore\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/></Relationships>");
                }
                zo.putNextEntry(new java.util.zip.ZipEntry(n));
                zo.write(txt == null ? datas.get(i) : txt.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zo.closeEntry();
            }
            if (!hadCore) {
                zo.putNextEntry(new java.util.zip.ZipEntry("docProps/core.xml"));
                zo.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><cp:coreProperties"
                        + " xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\""
                        + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>JCrawl</dc:title><cp:keywords>" + esc(tag)
                        + "</cp:keywords></cp:coreProperties>").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zo.closeEntry();
            }
        }
        return bo.toByteArray();
    }

    /** The keywords written by {@link #withTag} (or "" when the file has none). LibreOffice makes a space of the ":" when it saves. */
    public static String readTag(Path file) {
        try (ZipFile z = new ZipFile(file.toFile())) {
            if (z.getEntry("docProps/core.xml") == null) {
                return "";
            }
            List<Element> k = descendants(part(z, "docProps/core.xml"), "keywords");
            return k.isEmpty() ? "" : k.get(0).getTextContent().trim().replaceFirst("^([A-Za-z]+(?:-[A-Za-z]+)+) ", "$1:");
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    public static String selectRowForTest(String xml, int row) {
        return selectRow(xml, row, true);
    }

    static String activeTab(String wb, int index) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<(\\w+:)?workbookView\\b[^>]*?/?>").matcher(wb);
        if (!m.find()) {
            String view = "<bookViews><workbookView activeTab=\"" + index + "\"/></bookViews>";
            int sheetsAt = wb.indexOf("<sheets");
            return sheetsAt < 0 ? wb : wb.substring(0, sheetsAt) + view + wb.substring(sheetsAt);
        }
        String tag = m.group();
        String t2 = tag.replaceAll("\\sactiveTab=\"\\d+\"", "").replaceAll("\\sfirstSheet=\"\\d+\"", "");
        int cut = t2.endsWith("/>") ? t2.length() - 2 : t2.length() - 1;
        t2 = t2.substring(0, cut) + " activeTab=\"" + index + "\"" + t2.substring(cut);
        return wb.substring(0, m.start()) + t2 + wb.substring(m.end());
    }

    static String selectRow(String xml, int row, boolean selected) {
        String cell = "A" + row;
        String sq = "A" + row + ":XFD" + row;
        java.util.regex.Matcher pane = java.util.regex.Pattern.compile("<(\\w+:)?pane\\b[^>]*/>").matcher(xml);
        String paneTag = "";
        String activePane = "";
        int ySplit = 0;
        if (pane.find() && pane.group().contains("frozen")) {
            paneTag = pane.group();
            java.util.regex.Matcher ap = java.util.regex.Pattern.compile("activePane=\"(\\w+)\"").matcher(paneTag);
            activePane = ap.find() ? ap.group(1) : "bottomLeft";
            java.util.regex.Matcher ys = java.util.regex.Pattern.compile("ySplit=\"(\\d+)").matcher(paneTag);
            ySplit = ys.find() ? Integer.parseInt(ys.group(1)) : 0;
            int top = Math.max(ySplit + 1, row - 4);
            paneTag = paneTag.replaceAll("\\stopLeftCell=\"[A-Z]+\\d+\"", "");
            paneTag = paneTag.substring(0, paneTag.length() - 2) + " topLeftCell=\"A" + top + "\"/>";
            if (paneTag.startsWith("<x:")) {
                paneTag = paneTag.replace("<x:pane", "<pane");
            }
        }
        int top = Math.max(1, row - 4);
        String view = "<sheetViews><sheetView" + (selected ? " tabSelected=\"1\"" : "")
                + (paneTag.isEmpty() ? " topLeftCell=\"A" + top + "\"" : "") + " workbookViewId=\"0\">" + paneTag
                + "<selection" + (activePane.isEmpty() ? "" : " pane=\"" + activePane + "\"") + " activeCell=\"" + cell
                + "\" sqref=\"" + sq + "\"/></sheetView></sheetViews>";
        java.util.regex.Matcher sv = java.util.regex.Pattern.compile("<sheetViews\\b[^>]*?(/>|>.*?</sheetViews>)",
                java.util.regex.Pattern.DOTALL).matcher(xml);
        if (sv.find()) {
            return xml.substring(0, sv.start()) + view + xml.substring(sv.end());
        }
        // sheetViews comes after sheetPr and dimension
        int at = -1;
        for (String after : new String[] {"<dimension", "<sheetPr"}) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(after)
                    + "\\b[^>]*?(/>|>.*?</" + after.substring(1) + ">)", java.util.regex.Pattern.DOTALL).matcher(xml);
            if (m.find()) {
                at = m.end();
                break;
            }
        }
        if (at < 0) {
            java.util.regex.Matcher ws = java.util.regex.Pattern.compile("<worksheet\\b[^>]*>").matcher(xml);
            if (!ws.find()) {
                return xml;
            }
            at = ws.end();
        }
        return xml.substring(0, at) + view + xml.substring(at);
    }

    /** V_11.4: every sheet of a workbook (name + rows). */
    public static List<Sheet> readAll(Path file) throws IOException {
        List<Sheet> out = new ArrayList<>();
        try (ZipFile z = new ZipFile(file.toFile())) {
            List<String> shared = shared(z);
            for (Part at : parts(z)) {
                out.add(new Sheet(at.sheet(), rows(z, at.name(), shared)));
            }
        }
        return out;
    }

    /** A picture found in a workbook: sheet name, 0-based row / column of its top-left cell, bytes. */
    public record InPicture(String sheet, int row, int col, byte[] data, String ext) {
    }

    /** V_11.4: pictures placed on the sheets (to bring back screenshots a client pasted into a report). */
    public static List<InPicture> readPictures(Path file) throws IOException {
        List<InPicture> out = new ArrayList<>();
        try (ZipFile z = new ZipFile(file.toFile())) {
            List<Element> sheets = descendants(part(z, "xl/workbook.xml"), "sheet");
            Map<String, String> relTarget = new java.util.HashMap<>();
            if (z.getEntry("xl/_rels/workbook.xml.rels") != null) {
                for (Element rel : descendants(part(z, "xl/_rels/workbook.xml.rels"), "Relationship")) {
                    relTarget.put(rel.getAttribute("Id"), rel.getAttribute("Target"));
                }
            }
            for (int i = 0; i < sheets.size(); i++) {
                Element sh = sheets.get(i);
                String relId = sh.getAttributeNS(NS_REL, "id");
                String target = relTarget.getOrDefault(relId, "worksheets/sheet" + (i + 1) + ".xml");
                String sheetPart = resolve("xl/workbook.xml", target);
                String sheetRels = relsOf(sheetPart);
                if (z.getEntry(sheetRels) == null) {
                    continue;
                }
                for (Element rel : descendants(part(z, sheetRels), "Relationship")) {
                    if (!rel.getAttribute("Type").endsWith("/drawing")) {
                        continue;
                    }
                    String drawing = resolve(sheetPart, rel.getAttribute("Target"));
                    if (z.getEntry(drawing) == null) {
                        continue;
                    }
                    Map<String, String> media = new java.util.HashMap<>();
                    String drels = relsOf(drawing);
                    if (z.getEntry(drels) != null) {
                        for (Element r : descendants(part(z, drels), "Relationship")) {
                            media.put(r.getAttribute("Id"), resolve(drawing, r.getAttribute("Target")));
                        }
                    }
                    Element root = part(z, drawing);
                    List<Element> anchors = new ArrayList<>(descendants(root, "oneCellAnchor"));
                    anchors.addAll(descendants(root, "twoCellAnchor"));
                    anchors.addAll(descendants(root, "absoluteAnchor"));
                    for (Element a : anchors) {
                        List<Element> from = children(a, "from");
                        int row = 0;
                        int col = 0;
                        if (!from.isEmpty()) {
                            row = intText(children(from.get(0), "row"));
                            col = intText(children(from.get(0), "col"));
                        }
                        for (Element blip : descendants(a, "blip")) {
                            String emb = blip.getAttributeNS(NS_REL, "embed");
                            String mp = media.get(emb);
                            ZipEntry me = mp == null ? null : z.getEntry(mp);
                            if (me == null || me.getSize() > MAX_PART) {
                                continue;
                            }
                            try (InputStream in = z.getInputStream(me)) {
                                String ext = mp.substring(mp.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                                out.add(new InPicture(sh.getAttribute("name"), row, col, in.readAllBytes(), ext));
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    static int intText(List<Element> es) {
        try {
            return es.isEmpty() ? 0 : Integer.parseInt(es.get(0).getTextContent().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String relsOf(String part) {
        int s = part.lastIndexOf('/');
        return part.substring(0, s + 1) + "_rels/" + part.substring(s + 1) + ".rels";
    }

    /** Resolves a relationship target against the part that holds it ("../media/a.png" from xl/drawings/x.xml). */
    static String resolve(String fromPart, String target) {
        if (target.startsWith("/")) {
            return target.substring(1);
        }
        java.util.Deque<String> stack = new java.util.ArrayDeque<>();
        String base = fromPart.contains("/") ? fromPart.substring(0, fromPart.lastIndexOf('/')) : "";
        for (String seg : base.split("/")) {
            if (!seg.isEmpty()) {
                stack.addLast(seg);
            }
        }
        for (String seg : target.split("/")) {
            if (seg.equals("..")) {
                if (!stack.isEmpty()) {
                    stack.removeLast();
                }
            } else if (!seg.isEmpty() && !seg.equals(".")) {
                stack.addLast(seg);
            }
        }
        return String.join("/", stack);
    }

    private static Object number(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            double d = Double.parseDouble(v.trim());
            return d == Math.rint(d) && Math.abs(d) < 1e15 ? (Object) (long) d : (Object) d;
        } catch (NumberFormatException e) {
            return v;
        }
    }

    // ------------------------------------------------------------------ writing
    /** A sheet to write: header row (bold, blue, frozen, auto-filter) + data rows + column widths. */
    public record OutSheet(String name, List<String> header, List<List<Object>> rows, int[] widths, Layout layout) {
        public OutSheet(String name, List<String> header, List<List<Object>> rows, int[] widths) {
            this(name, header, rows, widths, Layout.TABLE);
        }

        public OutSheet {
            layout = layout == null ? Layout.TABLE : layout;
        }
    }

    /**
     * V_10.4: an image placed at a data cell (row 0 = first data row, under the header). The row grows to fit it.
     * Written as OOXML drawing parts (sheet -> xl/drawings/drawingN.xml -> xl/media/imageK.png|jpeg), one-cell anchor.
     *
     * @param inCell V_16.18: goes with its cell when rows are hidden by a filter; the column has to be as wide as the picture
     */
    public record Picture(int row, int col, byte[] data, String ext, int widthPx, int heightPx, int offsetYPx, boolean inCell) {
        public Picture(int row, int col, byte[] data, String ext, int widthPx, int heightPx, int offsetYPx) {
            this(row, col, data, ext, widthPx, heightPx, offsetYPx, false);
        }

        public Picture(int row, int col, byte[] data, String ext, int widthPx, int heightPx) {
            this(row, col, data, ext, widthPx, heightPx, 4);
        }
    }

    static String esc(Object value) {
        String s = String.valueOf(value);
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c < 0x20 && c != '\t' && c != '\n' && c != '\r') || c == 0xFFFE || c == 0xFFFF) {
                continue;
            }
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    static String column(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index + 1;
        while (n > 0) {
            int rem = (n - 1) % 26;
            sb.insert(0, (char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    /** V_16.20: the cell on another ground; the colour and the weight of its letters stay. */
    public static Object marked(Object cell, CellTone how) {
        StyledCell s = cell instanceof StyledCell x ? x : StyledCell.of(cell, CellTone.DEFAULT);
        Look is = shown(cell);
        CellTone was = s.look.tone() == null || s.tone == CellTone.ANSWER || s.tone == CellTone.PERCENT ? s.tone : s.look.tone();        // it can still be typed into, it is still a percentage
        return new StyledCell(s.value, was, new Look(how, was == s.tone ? s.look.bold() : (Boolean) is.bold(), was == s.tone ? s.look.wrap() : (Boolean) is.wrap()));
    }

    /** How it is marked, null = it is not. */
    public static CellTone mark(Object cell) {
        CellTone t = cell instanceof StyledCell s ? s.look.tone() == null ? s.tone : s.look.tone() : null;
        return t == CellTone.CHANGED || t == CellTone.FRESH ? t : null;
    }

    /** The same cell without the mark. */
    public static Object unmarked(Object cell) {
        return cell instanceof StyledCell s && mark(s) != null ? new StyledCell(s.value, s.look.tone() == null ? CellTone.DEFAULT : s.tone, new Look(null, s.look.bold(), s.look.wrap())) : cell;
    }

    /** How a cell will look in the file, nothing left open. */
    public static Look shown(Object cell) {
        return switch (cell) {
            case StyledCell s when s.value() instanceof Link -> Styles.shown(CellTone.LINK, s.look());
            case StyledCell s when s.value() instanceof Formula f && f.tone() != null && f.tone() != CellTone.DEFAULT -> Styles.shown(f.tone(), s.look());
            case StyledCell s -> Styles.shown(s.tone(), s.look());
            case Link l -> Styles.shown(CellTone.LINK, Look.NONE);
            case Formula f when f.tone() != null -> Styles.shown(f.tone(), Look.NONE);
            case null, default -> Styles.shown(CellTone.DEFAULT, Look.NONE);
        };
    }

    /** The first column that can be seen. */
    private static int first(OutSheet s) {
        int c = 0;
        while (s.layout().hiddenCols().contains(c)) {
            c++;
        }
        return c;
    }

    private static String sheetXml(OutSheet s, List<Picture> pics, Styles styles) {
        boolean table = s.layout().header() && !s.header().isEmpty();
        java.util.Map<Integer, Integer> rowPx = new java.util.HashMap<>();
        int off = table ? 1 : 0;
        for (Picture p : pics) {
            rowPx.merge(p.row() + off, p.heightPx() + p.offsetYPx() + 6, Math::max);
        }
        s.layout().rowHeightsPx().forEach((r, px) -> rowPx.merge(r + off, px, Math::max));
        StringBuilder x = new StringBuilder();
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<worksheet xmlns=\"").append(NS_MAIN).append("\" xmlns:r=\"").append(NS_REL).append("\">")
                .append("<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>")
                .append("<sheetViews><sheetView workbookViewId=\"0\"");
        int first = first(s), from = first + s.layout().frozen();
        boolean side = s.layout().frozen() > 0 && !s.header().isEmpty() && from < s.header().size();
        if (side && first > 0) {
            // "so many columns that can be seen": what stands hidden before them is no part of the pane, then there are no two ways to count
            x.append(" topLeftCell=\"").append(column(first)).append("1\"");
        }
        x.append('>');
        if (side) {
            x.append("<pane xSplit=\"").append(from - first).append('"').append(table ? " ySplit=\"1\"" : "").append(" topLeftCell=\"").append(column(from)).append(table ? 2 : 1)
                    .append("\" activePane=\"").append(table ? "bottomRight" : "topRight").append("\" state=\"frozen\"/>");
        } else if (table) {
            x.append("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>");
        }
        x.append("</sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"15\"/>");
        int cols = Math.max(s.widths().length, s.layout().hiddenCols().stream().mapToInt(i -> i + 1).max().orElse(0));
        if (cols > 0) {
            x.append("<cols>");
            for (int i = 0; i < cols; i++) {
                boolean hid = s.layout().hiddenCols().contains(i);
                int w = i < s.widths().length ? s.widths()[i] : 12;
                x.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                        .append("\" width=\"").append(w).append("\" customWidth=\"1\"").append(hid ? " hidden=\"1\"" : "").append("/>");
            }
            x.append("</cols>");
        }
        StringBuilder links = new StringBuilder();
        x.append("<sheetData>");
        List<List<Object>> all = new ArrayList<>();
        if (table) {
            all.add(new ArrayList<>(s.header()));
        }
        all.addAll(s.rows());
        for (int r = 0; r < all.size(); r++) {
            Integer px = rowPx.get(r);
            x.append("<row r=\"").append(r + 1).append('"');
            if (px != null) {
                x.append(" ht=\"").append(Math.round(px * 0.75)).append("\" customHeight=\"1\"");
            }
            x.append('>');
            List<Object> row = all.get(r);
            boolean headerRow = table && r == 0;
            for (int c = 0; c < row.size(); c++) {
                Object raw = row.get(c);
                if (raw == null) {
                    continue;
                }
                CellTone tone = headerRow ? CellTone.HEADER : CellTone.DEFAULT;
                Look look = Look.NONE;
                Object v = raw;
                String ref = column(c) + (r + 1);
                if (raw instanceof StyledCell sc) {
                    v = sc.value();
                    tone = sc.tone();
                    look = sc.look();
                    if (v == null) {
                        if (!look.none()) {
                            x.append("<c r=\"").append(ref).append("\" s=\"").append(styles.of(tone, look)).append("\"/>");
                        }
                        continue;
                    }
                }
                if (v instanceof Link k) {
                    links.append("<hyperlink ref=\"").append(ref).append("\" location=\"").append(esc(k.location())).append("\" display=\"").append(esc(k.text())).append("\"/>");
                    v = k.text();
                    tone = CellTone.LINK;
                }
                if (v instanceof Formula f) {
                    int st = styles.of(f.tone() == null || f.tone() == CellTone.DEFAULT ? tone : f.tone(), look);
                    String style = st > 0 ? " s=\"" + st + "\"" : "";
                    Object cv = f.cached();
                    boolean num = cv instanceof Integer || cv instanceof Long || cv instanceof Double;
                    x.append("<c r=\"").append(ref).append('"').append(style).append(num ? "" : " t=\"str\"").append("><f>")
                            .append(esc(f.expr())).append("</f>");
                    if (cv != null) {
                        x.append("<v>").append(esc(cv)).append("</v>");
                    }
                    x.append("</c>");
                    continue;
                }
                int styleIdx = styles.of(tone, look);
                String style = styleIdx > 0 ? " s=\"" + styleIdx + "\"" : "";
                if (!headerRow && (v instanceof Integer || v instanceof Long || v instanceof Double)) {
                    x.append("<c r=\"").append(ref).append('"').append(style).append("><v>").append(v).append("</v></c>");
                } else {
                    x.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"").append(style)
                            .append("><is><t xml:space=\"preserve\">").append(esc(v)).append("</t></is></c>");
                }
            }
            x.append("</row>");
        }
        // the order of what follows is fixed by the standard: Excel calls the file damaged otherwise (V1618XlsxProtectionTest)
        x.append("</sheetData>");
        if (s.layout().locked()) {
            x.append("<sheetProtection sheet=\"1\" formatColumns=\"0\" formatRows=\"0\" sort=\"0\" autoFilter=\"0\"/>");
        }
        if (table) {
            x.append("<autoFilter ref=\"A1:").append(column(s.header().size() - 1)).append(s.rows().size() + 1).append("\"/>");
        }
        List<Choice> choices = s.rows().isEmpty() ? List.of() : s.layout().choices();
        if (!choices.isEmpty()) {
            x.append("<dataValidations count=\"").append(choices.size()).append("\">");
            for (Choice c : choices) {
                String col = column(c.col());
                x.append("<dataValidation type=\"list\" allowBlank=\"1\" showErrorMessage=\"1\" sqref=\"").append(col).append(off + 1).append(':').append(col).append(all.size())
                        .append("\"><formula1>").append(esc("\"" + String.join(",", c.values()) + "\"")).append("</formula1></dataValidation>");
            }
            x.append("</dataValidations>");
        }
        if (!links.isEmpty()) {
            x.append("<hyperlinks>").append(links).append("</hyperlinks>");
        }
        // print: landscape, all columns on one page width
        x.append("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>")
                .append("<pageSetup orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>");
        if (!pics.isEmpty() || s.layout().chart() != null) {
            x.append("<drawing r:id=\"rId1\"/>");
        }
        x.append("</worksheet>");
        return x.toString();
    }

    private static final long EMU_PER_PX = 9525L;

    private static String drawingXml(List<Picture> pics, Chart chart, int headerRows) {
        StringBuilder d = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\" "
                + "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"" + NS_REL + "\">");
        for (int i = 0; i < pics.size(); i++) {
            Picture p = pics.get(i);
            long cx = p.widthPx() * EMU_PER_PX;
            long cy = p.heightPx() * EMU_PER_PX;
            d.append(p.inCell() ? "<xdr:twoCellAnchor editAs=\"twoCell\">" : "<xdr:oneCellAnchor>").append("<xdr:from>").append(corner(p, headerRows, 0, 0)).append("</xdr:from>")
                    .append(p.inCell() ? "<xdr:to>" + corner(p, headerRows, cx, cy) + "</xdr:to>" : "<xdr:ext cx=\"" + cx + "\" cy=\"" + cy + "\"/>")
                    .append("<xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"").append(i + 2).append("\" name=\"Ảnh ").append(i + 1)
                    .append("\"/><xdr:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></xdr:cNvPicPr></xdr:nvPicPr>")
                    .append("<xdr:blipFill><a:blip r:embed=\"rId").append(i + 1).append("\"/><a:stretch><a:fillRect/></a:stretch>")
                    .append("</xdr:blipFill><xdr:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(cx)
                    .append("\" cy=\"").append(cy).append("\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>")
                    .append("</xdr:spPr></xdr:pic><xdr:clientData/></xdr:").append(p.inCell() ? "twoCellAnchor>" : "oneCellAnchor>");
        }
        if (chart != null) {
            d.append("<xdr:twoCellAnchor><xdr:from><xdr:col>").append(chart.fromCol()).append("</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>")
                    .append(chart.fromRow()).append("</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:to><xdr:col>").append(chart.toCol())
                    .append("</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>").append(chart.toRow())
                    .append("</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to><xdr:graphicFrame macro=\"\"><xdr:nvGraphicFramePr>")
                    .append("<xdr:cNvPr id=\"").append(pics.size() + 2).append("\" name=\"Biểu đồ\"/><xdr:cNvGraphicFramePr/>")
                    .append("</xdr:nvGraphicFramePr><xdr:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/></xdr:xfrm>")
                    .append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/chart\">")
                    .append("<c:chart xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\" r:id=\"rId")
                    .append(pics.size() + 1).append("\"/></a:graphicData></a:graphic></xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor>");
        }
        return d.append("</xdr:wsDr>").toString();
    }

    private static String corner(Picture p, int headerRows, long cx, long cy) {
        return "<xdr:col>" + p.col() + "</xdr:col><xdr:colOff>" + (38100 + cx) + "</xdr:colOff><xdr:row>" + (p.row() + headerRows) + "</xdr:row><xdr:rowOff>"
                + (p.offsetYPx() * EMU_PER_PX + cy) + "</xdr:rowOff>";
    }

    private static final String[] SERIES_COLORS = {"16A34A", "64748B", "DC2626", "F59E0B", "2563EB", "7C3AED"};

    private static String chartXml(Chart ch) {
        StringBuilder c = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<c:chartSpace xmlns:c=\"http://schemas.openxmlformats.org/drawingml/2006/chart\" "
                + "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"" + NS_REL + "\">"
                + "<c:roundedCorners val=\"0\"/><c:chart><c:title><c:tx><c:rich><a:bodyPr/><a:p><a:r><a:t>")
                .append(esc(ch.title())).append("</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>")
                .append("<c:autoTitleDeleted val=\"0\"/><c:plotArea><c:layout/><c:barChart><c:barDir val=\"col\"/>")
                .append("<c:grouping val=\"clustered\"/><c:varyColors val=\"0\"/>");
        for (int i = 0; i < ch.series().size(); i++) {
            String[] s = ch.series().get(i);
            c.append("<c:ser><c:idx val=\"").append(i).append("\"/><c:order val=\"").append(i).append("\"/><c:tx><c:strRef><c:f>")
                    .append(esc(s[0])).append("</c:f></c:strRef></c:tx><c:spPr><a:solidFill><a:srgbClr val=\"")
                    .append(SERIES_COLORS[i % SERIES_COLORS.length]).append("\"/></a:solidFill></c:spPr>")
                    .append("<c:invertIfNegative val=\"0\"/><c:cat><c:strRef><c:f>").append(esc(ch.categories()))
                    .append("</c:f></c:strRef></c:cat><c:val><c:numRef><c:f>").append(esc(s[1])).append("</c:f></c:numRef></c:val></c:ser>");
        }
        c.append("<c:gapWidth val=\"80\"/><c:axId val=\"111\"/><c:axId val=\"222\"/></c:barChart>")
                .append("<c:catAx><c:axId val=\"111\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/>")
                .append("<c:axPos val=\"b\"/><c:tickLblPos val=\"nextTo\"/><c:crossAx val=\"222\"/><c:crosses val=\"autoZero\"/>")
                .append("<c:auto val=\"1\"/><c:lblAlgn val=\"ctr\"/><c:lblOffset val=\"100\"/></c:catAx>")
                .append("<c:valAx><c:axId val=\"222\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/>")
                .append("<c:axPos val=\"l\"/><c:majorGridlines/><c:numFmt formatCode=\"General\" sourceLinked=\"1\"/>")
                .append("<c:tickLblPos val=\"nextTo\"/><c:crossAx val=\"111\"/><c:crosses val=\"autoZero\"/>")
                .append("<c:crossBetween val=\"between\"/></c:valAx></c:plotArea><c:legend><c:legendPos val=\"b\"/>")
                .append("<c:overlay val=\"0\"/></c:legend><c:plotVisOnly val=\"1\"/></c:chart></c:chartSpace>");
        return c.toString();
    }

    /** The looks a cell can have: those of {@link CellTone} in their order, and behind them what the user made of them, only when there is some. */
    private static final class Styles {
        private static final List<String> FONTS = List.of(
                "<font><sz val=\"11\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FF166534\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FF854D0E\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FF991B1B\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FF475569\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FF9A3412\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FF1E40AF\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FF334155\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FFB91C1C\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><color rgb=\"FF6D28D9\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font>",
                "<font><b/><sz val=\"15\"/><color rgb=\"FF1E3A8A\"/><name val=\"Calibri\"/></font>",
                "<font><u/><sz val=\"11\"/><color rgb=\"FF2563EB\"/><name val=\"Calibri\"/></font>",
                "<font><i/><sz val=\"10\"/><color rgb=\"FF64748B\"/><name val=\"Calibri\"/></font>");
        private static final List<String> FILLS = List.of(
                "<fill><patternFill patternType=\"none\"/></fill>",
                "<fill><patternFill patternType=\"gray125\"/></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF2563EB\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFDCFCE7\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFFEF9C3\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFFEE2E2\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE2E8F0\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFFFEDD5\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFDBEAFE\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFCBD5E1\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFFCA5A5\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFEDE9FE\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF0F9FF\"/><bgColor indexed=\"64\"/></patternFill></fill>",
                "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFFFFBEB\"/><bgColor indexed=\"64\"/></patternFill></fill>");
        private static final String TOP = "<alignment wrapText=\"1\" vertical=\"top\"/>", OPEN = "<protection locked=\"0\"/>";

        /** @param inside what stands in the tag: how it wraps, whether it can be typed into on a locked sheet */
        private record Xf(int number, int font, int fill, int border, String inside) {
            String xml() {
                return "<xf numFmtId=\"" + number + "\" fontId=\"" + font + "\" fillId=\"" + fill + "\" borderId=\"" + border + "\" xfId=\"0\""
                        + (font > 0 ? " applyFont=\"1\"" : "") + (number > 0 ? " applyNumberFormat=\"1\"" : "") + (fill > 0 ? " applyFill=\"1\"" : "") + (border > 0 ? " applyBorder=\"1\"" : "")
                        + (inside.contains("<alignment") ? " applyAlignment=\"1\"" : "") + (inside.contains("<protection") ? " applyProtection=\"1\"" : "")
                        + (inside.isEmpty() ? "/>" : ">" + inside + "</xf>");
            }
        }

        private static final List<Xf> USUAL = List.of(
                new Xf(0, 0, 0, 0, ""),
                new Xf(0, 1, 2, 0, ""),
                new Xf(0, 2, 3, 0, ""),
                new Xf(0, 3, 4, 0, ""),
                new Xf(0, 4, 5, 0, ""),
                new Xf(0, 5, 6, 0, ""),
                new Xf(0, 6, 7, 0, ""),
                new Xf(0, 7, 8, 0, ""),
                new Xf(0, 8, 9, 0, ""),
                new Xf(0, 9, 10, 0, ""),
                new Xf(0, 10, 11, 0, ""),
                new Xf(0, 11, 0, 0, ""),
                new Xf(0, 0, 0, 0, TOP),
                new Xf(0, 12, 0, 0, ""),
                new Xf(9, 11, 0, 0, ""),
                new Xf(0, 13, 0, 0, ""),
                new Xf(0, 14, 0, 0, TOP),
                new Xf(49, 0, 12, 1, TOP + OPEN),
                new Xf(0, 0, 13, 0, TOP));
        private static final Map<CellTone, String> MARKS = Map.of(CellTone.CHANGED, "FFFDE68A", CellTone.FRESH, "FFFEF6D8");
        private final List<String> fonts = new ArrayList<>(FONTS);
        /** The marks come behind them, only when there are some. */
        private final List<String> fills = new ArrayList<>(FILLS);
        private final List<Xf> xfs = new ArrayList<>(USUAL);

        int of(CellTone tone, Look look) {
            String mark = MARKS.get(look.tone() == null ? tone : look.tone());
            if (look.none() && mark == null) {
                return tone.styleIndex;
            }
            Xf was = USUAL.get(tone.styleIndex);
            Xf dye = look.tone() == null || mark != null ? was : USUAL.get(look.tone().styleIndex);
            Look is = shown(tone, look);
            Xf now = new Xf(was.number, font(FONTS.get(dye.font), is.bold()), mark == null ? dye.fill : fill(mark), was.border, (is.wrap() ? TOP : "") + (was.inside.contains(OPEN) ? OPEN : ""));
            int at = xfs.indexOf(now);
            if (at < 0) {
                at = xfs.size();
                xfs.add(now);
            }
            return at;
        }

        private static Look shown(CellTone tone, Look look) {
            Xf was = USUAL.get(tone.styleIndex);
            // a colour the user gives says nothing about bold; the words JCrawl colours itself are bold with it
            boolean bold = look.bold() != null ? look.bold() : FONTS.get(was.font).contains("<b/>") && (look.tone() == null || MARKS.containsKey(look.tone()) || tone == CellTone.BOLD || tone == CellTone.TITLE);
            return new Look(look.tone() == null ? tone : look.tone(), bold, look.wrap() != null ? look.wrap() : was.inside.contains("<alignment"));
        }

        private int fill(String rgb) {
            String f = "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"" + rgb + "\"/><bgColor indexed=\"64\"/></patternFill></fill>";
            if (!fills.contains(f)) {
                fills.add(f);
            }
            return fills.indexOf(f);
        }

        private int font(String like, boolean bold) {
            String f = like.replace("<b/>", "");
            f = bold ? f.replace("<font>", "<font><b/>") : f;
            int at = fonts.indexOf(f);
            if (at < 0) {
                at = fonts.size();
                fonts.add(f);
            }
            return at;
        }

        String xml() {
            StringBuilder x = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><styleSheet xmlns=\"" + NS_MAIN + "\">");
            x.append("<fonts count=\"").append(fonts.size()).append("\">").append(String.join("", fonts)).append("</fonts>");
            x.append("<fills count=\"").append(fills.size()).append("\">").append(String.join("", fills)).append("</fills>");
            x.append("<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border>"
                    + "<border><left style=\"thin\"><color rgb=\"FF7DD3FC\"/></left><right style=\"thin\"><color rgb=\"FF7DD3FC\"/></right>"
                    + "<top style=\"thin\"><color rgb=\"FF7DD3FC\"/></top><bottom style=\"thin\"><color rgb=\"FF7DD3FC\"/></bottom><diagonal/></border></borders>"
                    + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>");
            x.append("<cellXfs count=\"").append(xfs.size()).append("\">");
            xfs.forEach(f -> x.append(f.xml()));
            return x.append("</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>").toString();
        }
    }

    public static byte[] write(List<OutSheet> sheets) throws IOException {
        return write(sheets, List.of());
    }

    /** @param pictures pictures per sheet (same index as {@code sheets}; missing / empty = none) */
    public static byte[] write(List<OutSheet> sheets, List<List<Picture>> pictures) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int media = 0;
        int drawings = 0;
        int charts = 0;
        Styles styles = new Styles();
        try (ZipOutputStream z = new ZipOutputStream(buf)) {
            StringBuilder overrides = new StringBuilder()
                    .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/")
                    .append("vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                    .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/")
                    .append("vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
            StringBuilder sheetTags = new StringBuilder();
            StringBuilder rels = new StringBuilder();
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < sheets.size(); i++) {
                OutSheet s = sheets.get(i);
                String name = s.name().length() > 31 ? s.name().substring(0, 31) : s.name();
                List<Picture> pics = i < pictures.size() && pictures.get(i) != null ? pictures.get(i) : List.of();
                put(z, "xl/worksheets/sheet" + (i + 1) + ".xml", sheetXml(s, pics, styles));
                Chart chart = s.layout().chart();
                if (!pics.isEmpty() || chart != null) {
                    drawings++;
                    put(z, "xl/worksheets/_rels/sheet" + (i + 1) + ".xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" "
                            + "standalone=\"yes\"?><Relationships xmlns=\"" + NS_PKG + "\"><Relationship Id=\"rId1\" Type=\""
                            + NS_REL + "/drawing\" Target=\"../drawings/drawing" + drawings + ".xml\"/></Relationships>");
                    boolean table = s.layout().header() && !s.header().isEmpty();
                    put(z, "xl/drawings/drawing" + drawings + ".xml", drawingXml(pics, chart, table ? 1 : 0));
                    StringBuilder drels = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Relationships xmlns=\"" + NS_PKG + "\">");
                    for (int k = 0; k < pics.size(); k++) {
                        Picture p = pics.get(k);
                        media++;
                        String ext = "jpeg".equals(p.ext()) || "jpg".equals(p.ext()) ? "jpeg" : "png";
                        String file = "image" + media + "." + ext;
                        z.putNextEntry(new ZipEntry("xl/media/" + file));
                        z.write(p.data());
                        z.closeEntry();
                        drels.append("<Relationship Id=\"rId").append(k + 1).append("\" Type=\"").append(NS_REL)
                                .append("/image\" Target=\"../media/").append(file).append("\"/>");
                    }
                    if (chart != null) {
                        charts++;
                        put(z, "xl/charts/chart" + charts + ".xml", chartXml(chart));
                        drels.append("<Relationship Id=\"rId").append(pics.size() + 1).append("\" Type=\"").append(NS_REL)
                                .append("/chart\" Target=\"../charts/chart").append(charts).append(".xml\"/>");
                        overrides.append("<Override PartName=\"/xl/charts/chart").append(charts)
                                .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawingml.chart+xml\"/>");
                    }
                    put(z, "xl/drawings/_rels/drawing" + drawings + ".xml.rels", drels.append("</Relationships>").toString());
                    overrides.append("<Override PartName=\"/xl/drawings/drawing").append(drawings)
                            .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>");
                }
                overrides.append("<Override PartName=\"/xl/worksheets/sheet").append(i + 1)
                        .append(".xml\" ContentType=\"application/")
                        .append("vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
                sheetTags.append("<sheet name=\"").append(esc(name)).append("\" sheetId=\"").append(i + 1)
                        .append("\" r:id=\"rId").append(i + 1).append("\"/>");
                rels.append("<Relationship Id=\"rId").append(i + 1).append("\" Type=\"").append(NS_REL)
                        .append("/worksheet\" Target=\"worksheets/sheet").append(i + 1).append(".xml\"/>");
                if (s.layout().header() && !s.header().isEmpty()) {
                    names.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"").append(i)
                            .append("\" hidden=\"1\">&apos;").append(esc(name).replace("'", "''")).append("&apos;!$A$1:$")
                            .append(column(s.header().size() - 1)).append('$').append(s.rows().size() + 1)
                            .append("</definedName>");
                }
            }
            rels.append("<Relationship Id=\"rId").append(sheets.size() + 1).append("\" Type=\"").append(NS_REL)
                    .append("/styles\" Target=\"styles.xml\"/>");
            put(z, "[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Default Extension=\"png\" ContentType=\"image/png\"/>"
                    + "<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>" + overrides + "</Types>");
            put(z, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\""
                    + NS_PKG + "\"><Relationship Id=\"rId1\" Type=\"" + NS_REL
                    + "/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
            put(z, "xl/workbook.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook xmlns=\""
                    + NS_MAIN + "\" xmlns:r=\"" + NS_REL + "\"><sheets>" + sheetTags + "</sheets>"
                    + (names.length() == 0 ? "" : "<definedNames>" + names + "</definedNames>")
                    + "<calcPr calcId=\"191029\" fullCalcOnLoad=\"1\"/></workbook>");
            put(z, "xl/_rels/workbook.xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Relationships xmlns=\"" + NS_PKG + "\">" + rels + "</Relationships>");
            put(z, "xl/styles.xml", styles.xml());
        }
        return buf.toByteArray();
    }

    private static void put(ZipOutputStream z, String name, String text) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }
}
