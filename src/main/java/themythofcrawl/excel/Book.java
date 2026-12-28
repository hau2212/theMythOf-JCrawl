package themythofcrawl.excel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * V_16.25: a workbook that is laid out cell by cell, for people who read and write in it: words of several looks in one cell, colours that
 * change when something is written, a hint at the cell to write in, pictures at their place. {@link Xlsx#write} stays what it is, for tables:
 * not one byte of the other files changes.
 *
 * <p>Rows count from 1 and columns are letters, as people see them in Excel. All sizes are pixels at 100 percent. No cell is ever merged:
 * pasting into a merged cell fails, and Excel does not fit the height of its row. Not for several threads.
 */
public final class Book {
    private static final String NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String NS_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String NS_PKG = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
    /** What Excel allows. */
    public static final int CHARS = 32_767, ROW = 545, FORMULA = 8_192, NAME = 31;
    private static final int EMU = 9525;

    public enum H {
        LEFT, CENTER, RIGHT
    }

    public enum V {
        TOP, CENTER
    }

    /** One look of a cell; made from another one with the methods. Colours are RRGGBB, null = none. A line round the cell is "thin CBD5E1". */
    public record Style(double size, boolean bold, boolean underline, String color, String fill, H h, V v, boolean wrap, int indent, String left, String right, String top, String bottom,
                        boolean open, Kind kind) {
        public enum Kind {
            GENERAL, TEXT, DATE
        }

        public static final Style NONE = new Style(11, false, false, "0F172A", null, H.LEFT, V.CENTER, false, 0, null, null, null, null, false, Kind.GENERAL);

        public Style font(double points, boolean thick, String c) {
            return new Style(points, thick, underline, c, fill, h, v, wrap, indent, left, right, top, bottom, open, kind);
        }

        public Style line(boolean under) {
            return new Style(size, bold, under, color, fill, h, v, wrap, indent, left, right, top, bottom, open, kind);
        }

        public Style on(String ground) {
            return new Style(size, bold, underline, color, ground, h, v, wrap, indent, left, right, top, bottom, open, kind);
        }

        public Style at(H across, V down) {
            return new Style(size, bold, underline, color, fill, across, down, wrap, across == H.CENTER ? 0 : indent, left, right, top, bottom, open, kind);
        }

        public Style in(int steps) {
            return new Style(size, bold, underline, color, fill, h, v, wrap, steps, left, right, top, bottom, open, kind);
        }

        public Style wraps() {
            return new Style(size, bold, underline, color, fill, h, v, true, indent, left, right, top, bottom, open, kind);
        }

        public Style edges(String l, String r, String t, String b) {
            return new Style(size, bold, underline, color, fill, h, v, wrap, indent, l, r, t, b, open, kind);
        }

        /** It can be written in although the sheet is locked. */
        public Style opened() {
            return new Style(size, bold, underline, color, fill, h, v, wrap, indent, left, right, top, bottom, true, kind);
        }

        public Style as(Kind k) {
            return new Style(size, bold, underline, color, fill, h, v, wrap, indent, left, right, top, bottom, open, k);
        }
    }

    /** Words in a cell with a look of their own. */
    public record Run(String text, double size, boolean bold, String color) {
    }

    /** Several looks in one cell. */
    public record Rich(List<Run> runs) {
        public static Rich of(Run... r) {
            return new Rich(List.of(r));
        }

        public String plain() {
            StringBuilder b = new StringBuilder();
            runs.forEach(r -> b.append(r.text));
            return b.toString();
        }
    }

    /** @param now what it gives at this moment: shown by programs that do not calculate, and by Excel until it has */
    public record Formula(String expr, String now) {
    }

    /** The bytes of a picture, read when they are written: a thousand pictures are never in memory together. */
    public interface Bytes {
        byte[] get() throws IOException;
    }

    /** @param key the same for the same picture: it is in the file once */
    public record Image(String key, String ext, Bytes data) {
    }

    private record Cell(Object value, Style style) {
    }

    private record Pic(int row, int col, int dx, int dy, int w, int h, Image image, String name, String says) {
    }

    private record Turn(String range, String when, String fill, String color) {
    }

    private record Go(String ref, String page, String cell, String tip) {
    }

    private record Hint(String ref, String title, String text) {
    }

    /** One sheet. The first column (A) is hidden: it holds the marks. */
    public final class Page {
        public final String name;
        private final String ground;
        private final int[] widths;
        private final TreeMap<Integer, TreeMap<Integer, Cell>> rows = new TreeMap<>();
        private final Map<Integer, Integer> heights = new LinkedHashMap<>();
        private final Map<Integer, Style> bands = new LinkedHashMap<>();
        private final List<Pic> pics = new ArrayList<>();
        private final List<Turn> turns = new ArrayList<>();
        private final Map<String, Go> links = new LinkedHashMap<>();
        private final List<Hint> hints = new ArrayList<>();
        private final List<Integer> breaks = new ArrayList<>();
        private String tab, cursor = "A1", filter, repeat, texts = "";
        private int frozen;

        private Page(String name, String ground, int... widths) {
            this.name = name;
            this.ground = ground;
            this.widths = widths;
        }

        /** Of what comes after it in the row nothing is changed; {@code value} null = only the look. */
        public Page put(int row, char col, Object value, Style style) {
            rows.computeIfAbsent(row, r -> new TreeMap<>()).put(col - 'A', new Cell(value, style.fill == null ? style.on(ground) : style));     // a cell with a look of its own does not take the ground of its column
            return this;
        }

        /** Changes the look of what is there, or of an empty cell. */
        public Page look(int row, char col, UnaryOperator<Style> how) {
            TreeMap<Integer, Cell> r = rows.computeIfAbsent(row, x -> new TreeMap<>());
            Cell c = r.get(col - 'A');
            r.put(col - 'A', new Cell(c == null ? null : c.value, how.apply(c == null ? Style.NONE.on(ground) : c.style)));
            return this;
        }

        /** The mark in the hidden column. */
        public Page mark(int row, String mark) {
            return put(row, 'A', mark, Style.NONE);
        }

        public Page height(int row, int px) {
            heights.put(row, Math.clamp(px, 1, ROW));
            return this;
        }

        public int height(int row) {
            return heights.getOrDefault(row, 20);
        }

        /** The whole row, as far as it goes. */
        public Page band(int row, int px, String fill) {
            height(row, px);
            Style s = Style.NONE.on(fill);
            bands.put(row, s);
            for (int c = 1; c <= widths.length; c++) {
                put(row, (char) ('A' + c), null, s);
            }
            return this;
        }

        /** A card: its ground, and a line round all of it, none inside. What is in the cells already stays. */
        public Page card(int from, int to, char left, char right, String fill, String line) {
            for (int r = from; r <= to; r++) {
                for (char c = left; c <= right; c++) {
                    boolean l = c == left, e = c == right, t = r == from, b = r == to;
                    look(r, c, s -> (s.fill == null || s.fill.equals(ground) ? s.on(fill) : s).edges(l ? line : s.left, e ? line : s.right, t ? line : s.top, b ? line : s.bottom));
                }
            }
            return this;
        }

        /** The cell jumps to a place in the same file. */
        public Page link(int row, char col, String page, String cell, String tip) {
            String ref = "" + col + row;
            links.put(ref, new Go(ref, page, cell, tip));
            return this;
        }

        /** Said next to the cell when it is chosen. */
        public Page hint(int row, char col, String title, String text) {
            hints.add(new Hint("" + col + row, cut(title, 32), cut(text, 255)));
            return this;
        }

        /** While {@code when} is true these cells have another ground and other letters. The formula may only look at this sheet: old Excel refuses others. */
        public Page turns(String range, String when, String fill, String color) {
            turns.add(new Turn(range, when, fill, color));
            return this;
        }

        public Page picture(int row, char col, int dx, int dy, int w, int h, Image image, String id, String says) {
            pics.add(new Pic(row, col - 'A', dx, dy, w, h, image, id, says));
            return this;
        }

        /** So many rows stay when the rest is scrolled. */
        public Page freeze(int first) {
            frozen = first;
            return this;
        }

        /** Where one is when the sheet is opened. */
        public Page cursor(int row, char col) {
            cursor = "" + col + row;
            return this;
        }

        public Page tab(String color) {
            tab = color;
            return this;
        }

        public Page filter(int from, int to, char left, char right) {
            filter = "" + left + from + ":" + right + to;
            return this;
        }

        /** On paper: a new page after this row. */
        public Page breakAfter(int row) {
            breaks.add(row);
            return this;
        }

        /** On paper: these rows are on every page. */
        public Page repeat(int from, int to) {
            repeat = "$" + from + ":$" + to;
            return this;
        }

        public int rows() {
            return rows.isEmpty() ? 0 : rows.lastKey();
        }

        /** What the cell says now, "" = nothing. */
        public String said(int row, char col) {
            Cell c = rows.containsKey(row) ? rows.get(row).get(col - 'A') : null;
            return c == null || c.value == null ? "" : words(c.value);
        }
    }

    private final List<Page> pages = new ArrayList<>();
    private final Map<Style, Integer> styles = new LinkedHashMap<>();
    private final List<String> fonts = new ArrayList<>(), fills = new ArrayList<>(), borders = new ArrayList<>(), dxfs = new ArrayList<>();
    private int first;

    public Book() {
        fonts.add("<font><sz val=\"11\"/><name val=\"Calibri\"/><family val=\"2\"/></font>");      // the usual one: the widths of the columns are counted in its digits
        fills.add("<fill><patternFill patternType=\"none\"/></fill>");
        fills.add("<fill><patternFill patternType=\"gray125\"/></fill>");
        borders.add("<border><left/><right/><top/><bottom/><diagonal/></border>");
    }

    /**
     * @param ground the colour of every cell without one
     * @param widths of the columns from B on; everything to the right of them has the same ground
     */
    public Page page(String name, String ground, int... widths) {
        Page p = new Page(name(name), ground, widths.clone());
        pages.add(p);
        return p;
    }

    /** The sheet one sees first. */
    public void open(Page p) {
        first = Math.max(0, pages.indexOf(p));
    }

    public List<Page> pages() {
        return List.copyOf(pages);
    }

    /** A name that Excel takes and that no other sheet has. */
    private String name(String wanted) {
        String n = cut(wanted.replaceAll("[\\\\/?*\\[\\]:]", " ").replaceAll("^'+|'+$", "").strip(), NAME);
        n = n.isEmpty() ? "Sheet" : n;
        String s = n;
        for (int i = 2; has(s); i++) {
            String end = " (" + i + ")";
            s = cut(n, NAME - end.length()) + end;
        }
        return s;
    }

    private boolean has(String n) {
        return pages.stream().anyMatch(p -> p.name.equalsIgnoreCase(n));
    }

    private static String cut(String s, int n) {
        if (s.length() <= n) {
            return s;
        }
        return s.substring(0, Character.isHighSurrogate(s.charAt(n - 1)) ? n - 1 : n);
    }

    // ------------------------------------------------------------------ writing
    private static String words(Object v) {
        return v instanceof Rich r ? r.plain() : v instanceof Formula f ? f.now : String.valueOf(v);
    }

    /** What stands in a cell: Excel reads _x000A_ as a line end, so words that look like that are written another way. */
    static String text(String s) {
        String t = cut(s, CHARS).replace("\r\n", "\n").replace('\r', '\n');
        if (t.contains("_x")) {
            t = t.replaceAll("_(?=x[0-9A-Fa-f]{4}_)", "_x005F_");
        }
        return Xlsx.esc(t);
    }

    private static int add(List<String> l, String xml) {
        int i = l.indexOf(xml);
        if (i < 0) {
            l.add(xml);
            i = l.size() - 1;
        }
        return i;
    }

    private static String edge(String side, String line) {
        if (line == null) {
            return "<" + side + "/>";
        }
        int at = line.indexOf(' ');
        return "<" + side + " style=\"" + line.substring(0, at) + "\"><color rgb=\"FF" + line.substring(at + 1) + "\"/></" + side + ">";
    }

    private final List<String> xfs = new ArrayList<>(List.of("<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"));

    private int id(Style s) {
        return styles.computeIfAbsent(s, k -> {
            int font = add(fonts, "<font>" + (k.bold ? "<b/>" : "") + (k.underline ? "<u/>" : "") + "<sz val=\"" + num(k.size) + "\"/><color rgb=\"FF" + k.color
                    + "\"/><name val=\"Arial\"/><family val=\"2\"/></font>");
            int fill = k.fill == null ? 0 : add(fills, "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF" + k.fill + "\"/><bgColor indexed=\"64\"/></patternFill></fill>");
            int border = add(borders, "<border>" + edge("left", k.left) + edge("right", k.right) + edge("top", k.top) + edge("bottom", k.bottom) + "<diagonal/></border>");
            int format = k.kind == Style.Kind.TEXT ? 49 : k.kind == Style.Kind.DATE ? 164 : 0;
            xfs.add("<xf numFmtId=\"" + format + "\" fontId=\"" + font + "\" fillId=\"" + fill + "\" borderId=\"" + border + "\" xfId=\"0\" applyFont=\"1\""
                    + (format == 0 ? "" : " applyNumberFormat=\"1\"") + (fill == 0 ? "" : " applyFill=\"1\"") + (border == 0 ? "" : " applyBorder=\"1\"") + " applyAlignment=\"1\" applyProtection=\"1\">"
                    + "<alignment" + (k.h == H.LEFT ? k.indent > 0 ? " horizontal=\"left\"" : "" : " horizontal=\"" + k.h.name().toLowerCase(java.util.Locale.ROOT) + "\"")
                    + " vertical=\"" + k.v.name().toLowerCase(java.util.Locale.ROOT) + "\"" + (k.wrap ? " wrapText=\"1\"" : "") + (k.indent > 0 ? " indent=\"" + k.indent + "\"" : "") + "/>"
                    + "<protection locked=\"" + (k.open ? 0 : 1) + "\"/></xf>");
            return xfs.size() - 1;
        });
    }

    private static String num(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(Math.round(d * 10000) / 10000.0);
    }

    private void cell(StringBuilder x, String ref, Cell c) {
        x.append("<c r=\"").append(ref).append("\" s=\"").append(c.style == null ? 0 : id(c.style)).append('"');
        switch (c.value) {
            case null -> x.append("/>");
            case Rich r -> {
                x.append(" t=\"inlineStr\"><is>");
                for (Run n : r.runs) {
                    x.append("<r><rPr>").append(n.bold ? "<b/>" : "").append("<sz val=\"").append(num(n.size)).append("\"/><color rgb=\"FF").append(n.color)
                            .append("\"/><rFont val=\"Arial\"/><family val=\"2\"/></rPr><t xml:space=\"preserve\">").append(text(n.text)).append("</t></r>");
                }
                x.append("</is></c>");
            }
            case Formula f -> x.append(" t=\"str\"><f>").append(Xlsx.esc(f.expr)).append("</f><v>").append(text(f.now)).append("</v></c>");
            case Number n -> x.append("><v>").append(n instanceof Double || n instanceof Float ? num(n.doubleValue()) : n.toString()).append("</v></c>");
            default -> {
                String s = String.valueOf(c.value);
                if (s.isEmpty()) {
                    x.append("/>");
                } else {
                    x.append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(text(s)).append("</t></is></c>");
                }
            }
        }
    }

    private String sheet(Page p, boolean shown) {
        StringBuilder x = new StringBuilder(XML).append("<worksheet xmlns=\"").append(NS_MAIN).append("\" xmlns:r=\"").append(NS_REL).append("\"><sheetPr>")
                .append(p.tab == null ? "" : "<tabColor rgb=\"FF" + p.tab + "\"/>").append("<pageSetUpPr fitToPage=\"1\"/></sheetPr>");
        x.append("<sheetViews><sheetView showGridLines=\"0\" showRowColHeaders=\"0\"").append(shown ? " tabSelected=\"1\"" : "").append(" workbookViewId=\"0\">");
        if (p.frozen > 0) {
            x.append("<pane ySplit=\"").append(p.frozen).append("\" topLeftCell=\"A").append(p.frozen + 1).append("\" activePane=\"bottomLeft\" state=\"frozen\"/>");
        }
        x.append("<selection").append(p.frozen > 0 ? " pane=\"bottomLeft\"" : "").append(" activeCell=\"").append(p.cursor).append("\" sqref=\"").append(p.cursor)
                .append("\"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"15\"/>");
        int back = id(Style.NONE.on(p.ground));
        x.append("<cols><col min=\"1\" max=\"1\" width=\"2\" hidden=\"1\" customWidth=\"1\"/>");
        for (int c = 0; c < p.widths.length; c++) {
            x.append("<col min=\"").append(c + 2).append("\" max=\"").append(c + 2).append("\" width=\"").append(num(p.widths[c] / 7.0)).append("\" style=\"").append(back)
                    .append("\" customWidth=\"1\"/>");
        }
        x.append("<col min=\"").append(p.widths.length + 2).append("\" max=\"16384\" width=\"10\" style=\"").append(back).append("\" customWidth=\"1\"/></cols><sheetData>");
        java.util.TreeSet<Integer> all = new java.util.TreeSet<>(p.rows.keySet());
        all.addAll(p.heights.keySet());
        for (int r : all) {
            x.append("<row r=\"").append(r).append('"');
            Style band = p.bands.get(r);
            if (band != null) {
                x.append(" s=\"").append(id(band)).append("\" customFormat=\"1\"");
            }
            if (p.heights.containsKey(r)) {
                x.append(" ht=\"").append(num(p.heights.get(r) * 0.75)).append("\" customHeight=\"1\"");
            }
            x.append('>');
            p.rows.getOrDefault(r, new TreeMap<>()).forEach((c, v) -> cell(x, Xlsx.column(c) + r, v));
            x.append("</row>");
        }
        x.append("</sheetData><sheetProtection sheet=\"1\" formatColumns=\"0\" formatRows=\"0\" sort=\"0\" autoFilter=\"0\"/>");
        if (p.filter != null) {
            x.append("<autoFilter ref=\"").append(p.filter).append("\"/>");
        }
        int rank = 1;
        for (Turn t : p.turns) {
            int d = add(dxfs, "<dxf>" + (t.color == null ? "" : "<font><color rgb=\"FF" + t.color + "\"/></font>")
                    + (t.fill == null ? "" : "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF" + t.fill + "\"/><bgColor rgb=\"FF" + t.fill + "\"/></patternFill></fill>") + "</dxf>");
            x.append("<conditionalFormatting sqref=\"").append(t.range).append("\"><cfRule type=\"expression\" dxfId=\"").append(d).append("\" priority=\"").append(rank++)
                    .append("\"><formula>").append(Xlsx.esc(t.when)).append("</formula></cfRule></conditionalFormatting>");
        }
        if (!p.hints.isEmpty()) {
            x.append("<dataValidations count=\"").append(p.hints.size()).append("\">");
            for (Hint h : p.hints) {
                x.append("<dataValidation allowBlank=\"1\" showInputMessage=\"1\" promptTitle=\"").append(Xlsx.esc(h.title)).append("\" prompt=\"").append(Xlsx.esc(h.text).replace("\n", "&#10;"))
                        .append("\" sqref=\"").append(h.ref).append("\"/>");
            }
            x.append("</dataValidations>");
        }
        if (!p.links.isEmpty()) {
            x.append("<hyperlinks>");
            for (Go g : p.links.values()) {
                x.append("<hyperlink ref=\"").append(g.ref).append("\" location=\"").append(Xlsx.esc("'" + g.page.replace("'", "''") + "'!" + g.cell)).append('"')
                        .append(g.tip == null ? "" : " tooltip=\"" + Xlsx.esc(cut(g.tip, 255)) + "\"").append("/>");
            }
            x.append("</hyperlinks>");
        }
        x.append("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>")
                .append("<pageSetup paperSize=\"9\" orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/><headerFooter><oddFooter>&amp;C&amp;P / &amp;N</oddFooter></headerFooter>");
        if (!p.breaks.isEmpty()) {
            x.append("<rowBreaks count=\"").append(p.breaks.size()).append("\" manualBreakCount=\"").append(p.breaks.size()).append("\">");
            p.breaks.forEach(b -> x.append("<brk id=\"").append(b).append("\" max=\"16383\" man=\"1\"/>"));
            x.append("</rowBreaks>");
        }
        String texts = texts(p);
        if (!texts.isEmpty()) {
            x.append("<ignoredErrors><ignoredError sqref=\"").append(texts).append("\" numberStoredAsText=\"1\"/></ignoredErrors>");
        }
        return x.append(p.pics.isEmpty() ? "" : "<drawing r:id=\"rId1\"/>").append("</worksheet>").toString();
    }

    /** An answer like "5" is words here: Excel does not have to say so with a green corner. */
    private static String texts(Page p) {
        StringBuilder b = new StringBuilder();
        p.rows.forEach((r, m) -> m.forEach((c, v) -> {
            if (v.style != null && v.style.kind == Style.Kind.TEXT) {
                b.append(b.length() == 0 ? "" : " ").append(Xlsx.column(c)).append(r);
            }
        }));
        return b.toString();
    }

    private static String drawing(Page p, Map<String, String> rel) {
        StringBuilder d = new StringBuilder(XML).append("<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\"")
                .append(" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"").append(NS_REL).append("\">");
        int i = 1;
        for (Pic c : p.pics) {
            long w = (long) c.w * EMU, h = (long) c.h * EMU;
            d.append("<xdr:oneCellAnchor><xdr:from><xdr:col>").append(c.col).append("</xdr:col><xdr:colOff>").append((long) c.dx * EMU).append("</xdr:colOff><xdr:row>").append(c.row - 1)
                    .append("</xdr:row><xdr:rowOff>").append((long) c.dy * EMU).append("</xdr:rowOff></xdr:from><xdr:ext cx=\"").append(w).append("\" cy=\"").append(h)
                    .append("\"/><xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"").append(++i).append("\" name=\"").append(Xlsx.esc(c.name)).append("\" descr=\"").append(Xlsx.esc(c.says))
                    .append("\"/><xdr:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></xdr:cNvPicPr></xdr:nvPicPr><xdr:blipFill><a:blip r:embed=\"").append(rel.get(c.image.key))
                    .append("\"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill><xdr:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(w).append("\" cy=\"").append(h)
                    .append("\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom><a:ln w=\"9525\"><a:solidFill><a:srgbClr val=\"CBD5E1\"/></a:solidFill></a:ln></xdr:spPr></xdr:pic>")
                    .append("<xdr:clientData/></xdr:oneCellAnchor>");
        }
        return d.append("</xdr:wsDr>").toString();
    }

    private static void put(ZipOutputStream z, String name, String text) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    /**
     * @param title what the file says it is, {@code author} who made it
     * @param tag   see {@link Xlsx#withTag}: the file is known by it under any name
     */
    public void write(OutputStream to, String title, String author, String tag) throws IOException {
        if (pages.isEmpty()) {
            throw new IOException("File không có trang nào");
        }
        try (ZipOutputStream z = new ZipOutputStream(to)) {
            z.setLevel(Deflater.BEST_SPEED);
            StringBuilder types = new StringBuilder(), sheets = new StringBuilder(), rels = new StringBuilder(), names = new StringBuilder();
            Map<String, String> media = new LinkedHashMap<>();                             // key to the part in the file
            java.util.TreeSet<String> exts = new java.util.TreeSet<>();
            int drawings = 0;
            for (int i = 0; i < pages.size(); i++) {
                Page p = pages.get(i);
                int n = i + 1;
                put(z, "xl/worksheets/sheet" + n + ".xml", sheet(p, i == first));
                if (!p.pics.isEmpty()) {
                    drawings++;
                    put(z, "xl/worksheets/_rels/sheet" + n + ".xml.rels", XML + "<Relationships xmlns=\"" + NS_PKG + "\"><Relationship Id=\"rId1\" Type=\"" + NS_REL
                            + "/drawing\" Target=\"../drawings/drawing" + drawings + ".xml\"/></Relationships>");
                    Map<String, String> rel = new LinkedHashMap<>();
                    StringBuilder dr = new StringBuilder(XML).append("<Relationships xmlns=\"").append(NS_PKG).append("\">");
                    for (Pic c : p.pics) {
                        String part = media.get(c.image.key);
                        if (part == null) {
                            part = "image" + (media.size() + 1) + "." + c.image.ext;
                            media.put(c.image.key, part);
                            exts.add(c.image.ext);
                            z.setLevel(Deflater.NO_COMPRESSION);                             // it is small already
                            z.putNextEntry(new ZipEntry("xl/media/" + part));
                            z.write(c.image.data.get());
                            z.closeEntry();
                            z.setLevel(Deflater.BEST_SPEED);
                        }
                        if (!rel.containsKey(c.image.key)) {
                            rel.put(c.image.key, "rId" + (rel.size() + 1));
                            dr.append("<Relationship Id=\"").append(rel.get(c.image.key)).append("\" Type=\"").append(NS_REL).append("/image\" Target=\"../media/").append(part).append("\"/>");
                        }
                    }
                    put(z, "xl/drawings/drawing" + drawings + ".xml", drawing(p, rel));
                    put(z, "xl/drawings/_rels/drawing" + drawings + ".xml.rels", dr.append("</Relationships>").toString());
                    types.append("<Override PartName=\"/xl/drawings/drawing").append(drawings).append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>");
                }
                types.append("<Override PartName=\"/xl/worksheets/sheet").append(n).append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
                sheets.append("<sheet name=\"").append(Xlsx.esc(p.name)).append("\" sheetId=\"").append(n).append("\" r:id=\"rId").append(n).append("\"/>");
                rels.append("<Relationship Id=\"rId").append(n).append("\" Type=\"").append(NS_REL).append("/worksheet\" Target=\"worksheets/sheet").append(n).append(".xml\"/>");
                String q = Xlsx.esc("'" + p.name.replace("'", "''") + "'!");
                if (p.filter != null) {
                    names.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"").append(i).append("\" hidden=\"1\">").append(q)
                            .append(p.filter.replaceAll("([A-Z]+)(\\d+)", "\\$$1\\$$2")).append("</definedName>");
                }
                if (p.repeat != null) {
                    names.append("<definedName name=\"_xlnm.Print_Titles\" localSheetId=\"").append(i).append("\">").append(q).append(p.repeat).append("</definedName>");
                }
            }
            int n = pages.size() + 1;
            rels.append("<Relationship Id=\"rId").append(n).append("\" Type=\"").append(NS_REL).append("/styles\" Target=\"styles.xml\"/>");
            StringBuilder kinds = new StringBuilder();
            exts.forEach(e -> kinds.append("<Default Extension=\"").append(e).append("\" ContentType=\"image/").append(e.equals("jpg") ? "jpeg" : e.equals("emf") || e.equals("wmf") ? "x-" + e : e).append("\"/>"));
            put(z, "xl/styles.xml", stylesXml());
            put(z, "xl/workbook.xml", XML + "<workbook xmlns=\"" + NS_MAIN + "\" xmlns:r=\"" + NS_REL + "\"><bookViews><workbookView activeTab=\"" + first
                    + "\" tabRatio=\"800\"/></bookViews><sheets>" + sheets + "</sheets>" + (names.length() == 0 ? "" : "<definedNames>" + names + "</definedNames>")
                    + "<calcPr calcId=\"191029\" fullCalcOnLoad=\"1\"/></workbook>");
            put(z, "xl/_rels/workbook.xml.rels", XML + "<Relationships xmlns=\"" + NS_PKG + "\">" + rels + "</Relationships>");
            put(z, "docProps/core.xml", XML + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                    + "<dc:title>" + Xlsx.esc(title) + "</dc:title><dc:creator>" + Xlsx.esc(author) + "</dc:creator><cp:keywords>" + Xlsx.esc(tag) + "</cp:keywords></cp:coreProperties>");
            put(z, "_rels/.rels", XML + "<Relationships xmlns=\"" + NS_PKG + "\"><Relationship Id=\"rId1\" Type=\"" + NS_REL + "/officeDocument\" Target=\"xl/workbook.xml\"/>"
                    + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/></Relationships>");
            put(z, "[Content_Types].xml", XML + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" + kinds
                    + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                    + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                    + "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>" + types + "</Types>");
        }
    }

    public byte[] bytes(String title, String author, String tag) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        write(b, title, author, tag);
        return b.toByteArray();
    }

    private String stylesXml() {
        return XML + "<styleSheet xmlns=\"" + NS_MAIN + "\"><numFmts count=\"1\"><numFmt numFmtId=\"164\" formatCode=\"dd/mm/yyyy\"/></numFmts>" + list("fonts", fonts) + list("fills", fills)
                + list("borders", borders) + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" + list("cellXfs", xfs)
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" + (dxfs.isEmpty() ? "" : list("dxfs", dxfs)) + "</styleSheet>";
    }

    private static String list(String name, List<String> l) {
        return "<" + name + " count=\"" + l.size() + "\">" + String.join("", l) + "</" + name + ">";
    }
}
