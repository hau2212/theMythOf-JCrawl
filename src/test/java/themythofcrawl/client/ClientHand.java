package themythofcrawl.client;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Does to a workbook what somebody with Excel does: writes into cells, pastes pictures, throws pages away, saves it. */
public final class ClientHand {
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private final Map<String, byte[]> parts = new LinkedHashMap<>();

    public ClientHand(Path f) throws IOException {
        try (ZipInputStream z = new ZipInputStream(Files.newInputStream(f))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null;) {
                parts.put(e.getName(), z.readAllBytes());
            }
        }
        if (parts.containsKey("xl/sharedStrings.xml")) {
            List<String> all = new ArrayList<>();
            Matcher m = Pattern.compile("<si>(.*?)</si>", Pattern.DOTALL).matcher(part("xl/sharedStrings.xml"));
            while (m.find()) {
                all.add(m.group(1));
            }
            for (String p : sheets()) {
                part(p, Pattern.compile(" t=\"s\"><v>(\\d+)</v></c>").matcher(part(p)).replaceAll(x -> Matcher.quoteReplacement(" t=\"inlineStr\"><is>" + all.get(Integer.parseInt(x.group(1))) + "</is></c>")));
            }
            parts.remove("xl/sharedStrings.xml");
        }
    }

    public void save(Path f) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            for (Map.Entry<String, byte[]> e : parts.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        Files.write(f, b.toByteArray());
    }

    private String part(String name) {
        return new String(parts.get(name), StandardCharsets.UTF_8);
    }

    private void part(String name, String s) {
        parts.put(name, s.getBytes(StandardCharsets.UTF_8));
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private List<String> sheets() {
        return parts.keySet().stream().filter(k -> k.matches("xl/worksheets/sheet\\d+\\.xml")).toList();
    }

    /** The sheet and the row with the yellow cell of a question. */
    String[] place(String id) {
        for (String p : sheets()) {
            Matcher m = Pattern.compile("<c r=\"A(\\d+)\"[^>]*><is><t[^>]*>" + Pattern.quote(esc(id)) + "#tra-loi</t>").matcher(part(p));
            if (m.find()) {
                return new String[] {p, m.group(1)};
            }
        }
        return null;
    }

    public boolean has(String id) {
        return place(id) != null;
    }

    private void cell(String sheet, String ref, String text) {
        String s = part(sheet), row = ref.replaceAll("[A-Z]", "");
        Matcher m = Pattern.compile("<c r=\"" + ref + "\"([^>]*?)(/>|>.*?</c>)", Pattern.DOTALL).matcher(s);
        String body = text == null ? "/>" : " t=\"inlineStr\"><is><t xml:space=\"preserve\">" + esc(text) + "</t></is></c>";
        if (m.find()) {
            String style = m.group(1).replaceAll("\\s*t=\"[^\"]*\"", "");
            part(sheet, s.substring(0, m.start()) + "<c r=\"" + ref + "\"" + style + body + s.substring(m.end()));
            return;
        }
        Matcher r = Pattern.compile("<row r=\"" + row + "\"[^>]*?(/>|>)").matcher(s);
        String c = "<c r=\"" + ref + "\"" + body;
        if (r.find()) {
            boolean empty = r.group(1).equals("/>");
            String open = empty ? r.group().substring(0, r.group().length() - 2) + ">" : r.group();
            int end = empty ? r.end() : s.indexOf("</row>", r.end());
            part(sheet, s.substring(0, r.start()) + open + (empty ? "" : s.substring(r.end(), end)) + c + (empty ? "</row>" : "") + s.substring(end));
        } else {
            part(sheet, s.replace("</sheetData>", "<row r=\"" + row + "\">" + c + "</row></sheetData>"));
        }
    }

    public void answer(String id, String text, String by) {
        String[] p = place(id);
        cell(p[0], "G" + p[1], text);
        cell(p[0], "H" + p[1], by);
    }

    /** Beside the yellow cell: far to the right, in the row of the question. */
    public void outside(String id, String text) {
        String[] p = place(id);
        cell(p[0], "L" + p[1], text);
    }

    public void at(int sheet, String ref, String text) {
        cell("xl/worksheets/sheet" + sheet + ".xml", ref, text);
    }

    public void paste(String id, byte[] png, String name) {
        String[] p = place(id);
        String rels = p[0].replace("sheets/", "sheets/_rels/") + ".rels", media = "xl/media/khach" + parts.size() + ".png";
        parts.put(media, png);
        String drawing;
        if (parts.containsKey(rels)) {
            drawing = "xl/drawings/" + part(rels).replaceAll("(?s).*drawings/(drawing\\d+\\.xml).*", "$1");
        } else {
            drawing = "xl/drawings/drawing" + (900 + parts.size()) + ".xml";
            part(rels, "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"" + REL + "/drawing\" Target=\"../drawings/"
                    + drawing.substring(12) + "\"/></Relationships>");
            String s = part(p[0]);
            int i = s.indexOf("<legacyDrawing");
            part(p[0], (i < 0 ? s.replace("</worksheet>", "") : s.substring(0, i)) + "<drawing xmlns:r=\"" + REL + "\" r:id=\"rId1\"/></worksheet>");
            part(drawing, "<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"></xdr:wsDr>");
            part(drawing.replace("drawings/", "drawings/_rels/") + ".rels", "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"></Relationships>");
            part("[Content_Types].xml", part("[Content_Types].xml").replace("</Types>", "<Default Extension=\"png\" ContentType=\"image/png\"/><Override PartName=\"/" + drawing
                    + "\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/></Types>"));
        }
        String dr = drawing.replace("drawings/", "drawings/_rels/") + ".rels", rid = "rId" + (7000 + parts.size());
        part(dr, part(dr).replace("</Relationships>", "<Relationship Id=\"" + rid + "\" Type=\"" + REL + "/image\" Target=\"../media/" + media.substring(9) + "\"/></Relationships>"));
        part(drawing, part(drawing).replace("</xdr:wsDr>", "<xdr:twoCellAnchor><xdr:from><xdr:col>6</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>" + (Integer.parseInt(p[1]) + 1)
                + "</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:to><xdr:col>8</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>" + (Integer.parseInt(p[1]) + 9)
                + "</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to><xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"99\" name=\"" + name + "\"/><xdr:cNvPicPr/></xdr:nvPicPr><xdr:blipFill><a:blip xmlns:r=\"" + REL
                + "\" r:embed=\"" + rid + "\"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill><xdr:spPr><a:prstGeom prst=\"rect\"/></xdr:spPr></xdr:pic><xdr:clientData/></xdr:twoCellAnchor></xdr:wsDr>"));
    }

    /** All pictures packed anew, as Excel does when it makes a file smaller. */
    void pack(java.util.function.UnaryOperator<byte[]> how) {
        for (String k : List.copyOf(parts.keySet())) {
            if (k.startsWith("xl/media/")) {
                parts.put(k, how.apply(parts.get(k)));
            }
        }
    }

    public void takeOut(String picture) {
        for (String k : List.copyOf(parts.keySet())) {
            if (k.matches("xl/drawings/drawing\\d+\\.xml")) {
                part(k, Pattern.compile("<xdr:oneCellAnchor>(?:(?!</xdr:oneCellAnchor>).)*name=\"" + Pattern.quote(picture) + "\"(?:(?!</xdr:oneCellAnchor>).)*</xdr:oneCellAnchor>", Pattern.DOTALL)
                        .matcher(part(k)).replaceAll(""));
            }
        }
    }

    public void nameless() {
        for (String k : List.copyOf(parts.keySet())) {
            if (k.matches("xl/drawings/drawing\\d+\\.xml")) {
                part(k, part(k).replaceAll("name=\"[^\"]*\"", "name=\"Image\""));
            }
        }
    }

    private String[] entry(String id) {
        String n = place(id)[0].replaceAll("\\D", "");
        Matcher m = Pattern.compile("<Relationship Id=\"([^\"]+)\"[^>]*Target=\"worksheets/sheet" + n + "\\.xml\"/>").matcher(part("xl/_rels/workbook.xml.rels"));
        m.find();
        Matcher w = Pattern.compile("<sheet name=\"([^\"]*)\"[^>]*r:id=\"" + m.group(1) + "\"/>").matcher(part("xl/workbook.xml"));
        w.find();
        return new String[] {w.group(), w.group(1)};
    }

    public void rename(String id, String name) {
        String[] e = entry(id);
        part("xl/workbook.xml", part("xl/workbook.xml").replace(e[0], e[0].replace("name=\"" + e[1] + "\"", "name=\"" + name + "\"")));
    }

    public void delete(String id) {
        String sheet = place(id)[0];
        part("xl/workbook.xml", part("xl/workbook.xml").replace(entry(id)[0], ""));
        parts.remove(sheet);
    }

    /** So many empty rows above everything. */
    public void down(String id, int by) {
        String p = place(id)[0];
        part(p, Pattern.compile("(<(?:row|c) r=\"[A-Z]*)(\\d+)\"").matcher(part(p)).replaceAll(m -> m.group(1) + (Integer.parseInt(m.group(2)) + by) + "\""));
    }

    public void note(String id, String text) {
        String[] p = place(id);
        String rels = p[0].replace("sheets/", "sheets/_rels/") + ".rels", c = "xl/comments9.xml";
        String r = parts.containsKey(rels) ? part(rels) : "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"></Relationships>";
        part(rels, r.replace("</Relationships>", "<Relationship Id=\"rId900\" Type=\"" + REL + "/comments\" Target=\"../comments9.xml\"/></Relationships>"));
        part(c, "<comments xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><authors><author>K</author></authors><commentList><comment ref=\"D" + p[1]
                + "\" authorId=\"0\"><text><r><t>" + esc(text) + "</t></r></text></comment></commentList></comments>");
    }

    /** Words in a table of their own, as Excel keeps them when it saves. */
    void sharedWords() {
        List<String> all = new ArrayList<>();
        for (String p : sheets()) {
            part(p, Pattern.compile(" t=\"inlineStr\"><is>(.*?)</is></c>", Pattern.DOTALL).matcher(part(p)).replaceAll(m -> {
                all.add(m.group(1));
                return " t=\"s\"><v>" + (all.size() - 1) + "</v></c>";
            }));
        }
        part("xl/sharedStrings.xml", "<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><si>" + String.join("</si><si>", all) + "</si></sst>");
    }
}
