package themythofcrawl.excel;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.w3c.dom.Element;

/**
 * V_16.25: everything a person may have put into a workbook: words in cells, notes and comments beside them, text in shapes, pictures over the
 * cells and (new Excel) in them. What a client wrote must not get lost because he wrote it in another way than was meant.
 */
public final class BookRead {
    /** @param name of the picture in the workbook: what was given when it was written, "Picture 3" when somebody pasted it */
    public record Pic(String sheet, int row, int col, String name, String ext, byte[] data) {
    }

    /** Words that are in no cell. */
    public record Note(String sheet, int row, int col, String text) {
    }

    /**
     * One sheet. Rows and columns count from 0. A date or a percentage stands there as Excel shows it, not as the number behind it.
     *
     * @param made cells with a formula, see {@link #made}
     */
    public record Page(String name, List<List<Object>> rows, Set<Long> made) {
        /** Excel works the cell out: nobody has typed what stands in it. */
        public boolean made(int row, int col) {
            return made.contains(key(row, col));
        }

        public String at(int row, int col) {
            return BookRead.at(rows, row, col);
        }
    }

    private static final long MOST = 60L * 1024 * 1024;
    private static final Pattern UNWRITTEN = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF\\p{Cs}]");
    private static final Pattern ESCAPED = Pattern.compile("_x([0-9A-Fa-f]{4})_"), REF = Pattern.compile("([A-Z]{1,3})(\\d{1,7})");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy"), TIME = DateTimeFormatter.ofPattern("HH:mm"), BOTH = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** See {@link Xlsx#withTag}, "" = none. */
    public final String tag;
    public final List<Page> pages;
    public final List<Pic> pics;
    public final List<Note> notes;

    private BookRead(String tag, List<Page> pages, List<Pic> pics, List<Note> notes) {
        this.tag = tag;
        this.pages = pages;
        this.pics = pics;
        this.notes = notes;
    }

    private static long key(int row, int col) {
        return (long) row << 20 | col;
    }

    /** What stands in the cell as it was typed, "" = nothing. */
    static String at(List<List<Object>> rows, int row, int col) {
        List<Object> r = row < 0 || row >= rows.size() ? List.of() : rows.get(row);
        Object v = col < 0 || col >= r.size() ? null : r.get(col);
        if (v == null) {
            return "";
        }
        if (v instanceof Boolean b) {
            return b ? "TRUE" : "FALSE";
        }
        if (v instanceof Double d) {                                        // 15 digits, as Excel shows it: 0.1 + 0.2 is 0.3
            return Double.isNaN(d) || Double.isInfinite(d) ? "" : new BigDecimal(d).round(new MathContext(15)).stripTrailingZeros().toPlainString();
        }
        String s = String.valueOf(v);
        if (s.contains("_x")) {
            s = ESCAPED.matcher(s).replaceAll(m -> Matcher.quoteReplacement(Character.toString((char) Integer.parseInt(m.group(1), 16))));
            s = UNWRITTEN.matcher(s).replaceAll("");                         // what no cell can hold: written again it would look like another answer
        }
        return s.replace("\r\n", "\n").replace('\r', '\n');
    }

    public static BookRead of(Path file) throws IOException {
        String tag = Xlsx.readTag(file);
        try (ZipFile z = new ZipFile(file.toFile())) {
            List<String> shared = Xlsx.shared(z);
            char[] kinds = kinds(z);
            List<Page> pages = new ArrayList<>();
            List<Pic> pics = new ArrayList<>();
            List<Note> notes = new ArrayList<>();
            boolean rich = z.getEntry("xl/richData/richValueRel.xml") != null;
            List<byte[]> inCells = null;
            List<String> exts = new ArrayList<>();
            for (Xlsx.Part p : Xlsx.parts(z)) {
                Element root = Xlsx.part(z, p.name());
                List<List<Object>> rows = Xlsx.rows(root, shared);
                Set<Long> made = new HashSet<>();
                for (Element c : Xlsx.descendants(root, "c")) {
                    Matcher m = REF.matcher(c.getAttribute("r"));
                    if (!m.matches()) {
                        continue;
                    }
                    int row = Integer.parseInt(m.group(2)) - 1, col = Xlsx.columnIndex(m.group(1));
                    if (!Xlsx.children(c, "f").isEmpty()) {
                        made.add(key(row, col));
                    }
                    if (row >= rows.size() || col >= rows.get(row).size()) {
                        continue;
                    }
                    if (rich && c.getAttribute("vm").matches("\\d{1,6}")) {
                        if (inCells == null) {
                            inCells = inCells(z, exts);
                        }
                        int k = Integer.parseInt(c.getAttribute("vm")) - 1;
                        if (k >= 0 && k < inCells.size() && inCells.get(k) != null) {
                            pics.add(new Pic(p.sheet(), row, col, "", exts.get(k), inCells.get(k)));
                            rows.get(row).set(col, null);                                  // it says #VALUE! for programs that do not know such pictures
                        }
                    } else if (rows.get(row).get(col) instanceof Number n && c.getAttribute("s").matches("\\d{1,6}")) {
                        int k = Integer.parseInt(c.getAttribute("s"));
                        String shown = k < kinds.length ? shown(n.doubleValue(), kinds[k]) : null;
                        if (shown != null) {
                            rows.get(row).set(col, shown);
                        }
                    }
                }
                pages.add(new Page(p.sheet(), rows, made));
                around(z, p, pics, notes);
            }
            return new BookRead(tag, pages, pics, notes);
        } catch (IllegalArgumentException | ArrayStoreException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------ dates and percentages
    /** For every look of a cell: d = a date, t = a time, b = both, % = a percentage, 0 = as it is. */
    private static char[] kinds(ZipFile z) throws IOException {
        if (Xlsx.entry(z, "xl/styles.xml") == null) {
            return new char[0];
        }
        Element root = Xlsx.part(z, "xl/styles.xml");
        Map<String, String> own = new HashMap<>();
        for (Element f : Xlsx.descendants(root, "numFmt")) {
            own.put(f.getAttribute("numFmtId"), f.getAttribute("formatCode"));
        }
        List<Element> xfs = Xlsx.descendants(root, "cellXfs");
        List<Element> all = xfs.isEmpty() ? List.of() : Xlsx.children(xfs.get(0), "xf");
        char[] out = new char[all.size()];
        for (int i = 0; i < out.length; i++) {
            String id = all.get(i).getAttribute("numFmtId"), code = own.get(id);
            int n = id.matches("\\d{1,6}") ? Integer.parseInt(id) : 0;
            if (code != null) {
                String c = code.split(";", 2)[0].replaceAll("\"[^\"]*\"|\\\\.|_.|\\*.|\\[[^\\]]*\\]", "").toLowerCase(Locale.ROOT);
                boolean day = c.contains("d") || c.contains("y"), time = c.contains("h") || c.contains("s");
                out[i] = c.contains("general") ? 0 : day ? time ? 'b' : 'd' : time ? 't' : c.contains("%") ? '%' : c.contains("mmm") ? 'd' : 0;
            } else {
                out[i] = n >= 14 && n <= 17 || n >= 27 && n <= 31 || n >= 34 && n <= 36 || n >= 50 && n <= 58 ? 'd' : n >= 18 && n <= 21 || n == 32 || n == 33 || n >= 45 && n <= 47 ? 't'
                        : n == 22 ? 'b' : n == 9 || n == 10 ? '%' : 0;
            }
        }
        return out;
    }

    private static String shown(double v, char kind) {
        if (kind == 0 || kind != '%' && (v < 0 || v > 2_958_465.99)) {
            return null;
        }
        if (kind == '%') {
            return new BigDecimal(v).multiply(BigDecimal.valueOf(100)).round(new MathContext(12)).stripTrailingZeros().toPlainString() + "%";
        }
        long minutes = Math.round((v - Math.floor(v)) * 1440);
        LocalDateTime t = LocalDateTime.of(1899, 12, 30, 0, 0).plusDays((long) Math.floor(v)).plusMinutes(minutes);
        return t.format(kind == 't' || v < 1 ? TIME : minutes > 0 ? BOTH : DAY);
    }

    // ------------------------------------------------------------------ what lies over the cells
    private static Map<String, String[]> rels(ZipFile z, String part) throws IOException {
        Map<String, String[]> m = new HashMap<>();
        String at = Xlsx.relsOf(part);
        if (Xlsx.entry(z, at) != null) {
            for (Element r : Xlsx.descendants(Xlsx.part(z, at), "Relationship")) {
                if (!"External".equals(r.getAttribute("TargetMode"))) {
                    m.put(r.getAttribute("Id"), new String[] {r.getAttribute("Type"), Xlsx.resolve(part, r.getAttribute("Target"))});
                }
            }
        }
        return m;
    }

    private static byte[] bytes(ZipFile z, String part) throws IOException {
        ZipEntry e = part == null ? null : Xlsx.entry(z, part);
        if (e == null || e.getSize() > MOST) {
            return null;
        }
        try (InputStream in = z.getInputStream(e)) {
            return in.readAllBytes();
        }
    }

    private static String ext(String part) {
        return part.substring(part.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    private static void around(ZipFile z, Xlsx.Part p, List<Pic> pics, List<Note> notes) throws IOException {
        Set<String> threads = new HashSet<>();
        List<Note> plain = new ArrayList<>();
        for (String[] r : rels(z, p.name()).values()) {
            if (Xlsx.entry(z, r[1]) == null) {
                continue;
            }
            if (r[0].endsWith("/drawing")) {
                over(z, p.sheet(), r[1], pics, notes);
            } else if (r[0].endsWith("/threadedComment")) {
                for (Element c : Xlsx.descendants(Xlsx.part(z, r[1]), "threadedComment")) {
                    threads.add(c.getAttribute("ref"));
                    note(p.sheet(), c.getAttribute("ref"), Xlsx.allText(c, "text"), notes);
                }
            } else if (r[0].endsWith("/comments")) {
                for (Element c : Xlsx.descendants(Xlsx.part(z, r[1]), "comment")) {
                    note(p.sheet(), c.getAttribute("ref"), Xlsx.allText(c, "t"), plain);
                }
            }
        }
        for (Note n : plain) {
            if (!threads.contains(Xlsx.column(n.col) + (n.row + 1))) {                 // new Excel keeps a second one for the old Excel
                notes.add(n);
            }
        }
    }

    private static void note(String sheet, String ref, String text, List<Note> to) {
        Matcher m = REF.matcher(ref);
        if (m.lookingAt() && !text.isBlank()) {
            to.add(new Note(sheet, Integer.parseInt(m.group(2)) - 1, Xlsx.columnIndex(m.group(1)), text.replace("\r\n", "\n").replace('\r', '\n').strip()));
        }
    }

    private static void over(ZipFile z, String sheet, String part, List<Pic> pics, List<Note> notes) throws IOException {
        Map<String, String[]> media = rels(z, part);
        for (String kind : new String[] {"oneCellAnchor", "twoCellAnchor", "absoluteAnchor"}) {
            for (Element a : Xlsx.descendants(Xlsx.part(z, part), kind)) {
                List<Element> from = Xlsx.children(a, "from");
                int row = from.isEmpty() ? 0 : Xlsx.intText(Xlsx.children(from.get(0), "row")), col = from.isEmpty() ? 0 : Xlsx.intText(Xlsx.children(from.get(0), "col"));
                for (Element pic : Xlsx.descendants(a, "pic")) {
                    List<Element> named = Xlsx.descendants(pic, "cNvPr"), blips = Xlsx.descendants(pic, "blip");
                    String[] to = blips.isEmpty() ? null : media.get(blips.get(0).getAttributeNS(Xlsx.NS_REL, "embed"));
                    byte[] b = to == null ? null : bytes(z, to[1]);
                    if (b != null) {
                        pics.add(new Pic(sheet, row, col, named.isEmpty() ? "" : named.get(0).getAttribute("name"), ext(to[1]), b));
                    }
                }
                for (Element t : Xlsx.descendants(a, "txBody")) {
                    StringBuilder s = new StringBuilder();
                    for (Element line : Xlsx.descendants(t, "p")) {
                        s.append(s.length() == 0 ? "" : "\n").append(Xlsx.allText(line, "t"));
                    }
                    if (!s.toString().isBlank()) {
                        notes.add(new Note(sheet, row, col, s.toString().strip()));
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ pictures in a cell: the cell points to a value, that one to a picture
    /** The picture of every value a cell may point to, null = it is no picture. */
    private static List<byte[]> inCells(ZipFile z, List<String> exts) throws IOException {
        List<Integer> rich = new ArrayList<>(), values = new ArrayList<>();
        Element meta = Xlsx.part(z, "xl/metadata.xml");
        for (Element f : Xlsx.descendants(meta, "futureMetadata")) {
            if (f.getAttribute("name").equals("XLRICHVALUE")) {
                for (Element b : Xlsx.descendants(f, "rvb")) {
                    rich.add(Integer.parseInt(b.getAttribute("i")));
                }
            }
        }
        for (Element v : Xlsx.descendants(meta, "valueMetadata")) {
            for (Element b : Xlsx.children(v, "bk")) {
                List<Element> rc = Xlsx.children(b, "rc");
                values.add(rc.isEmpty() ? -1 : Integer.parseInt(rc.get(0).getAttribute("v")));
            }
        }
        List<Integer> which = new ArrayList<>();                                         // of a rich value: the number of its picture
        for (Element rv : Xlsx.descendants(Xlsx.part(z, "xl/richData/rdrichvalue.xml"), "rv")) {
            List<Element> v = Xlsx.children(rv, "v");
            String s = v.isEmpty() ? "" : v.get(0).getTextContent().trim();
            which.add(s.matches("\\d{1,6}") ? Integer.parseInt(s) : -1);
        }
        Map<String, String[]> media = rels(z, "xl/richData/richValueRel.xml");
        List<String> parts = new ArrayList<>();
        for (Element r : Xlsx.descendants(Xlsx.part(z, "xl/richData/richValueRel.xml"), "rel")) {
            String[] to = media.get(r.getAttributeNS(Xlsx.NS_REL, "id"));
            parts.add(to == null ? "" : to[1]);
        }
        List<byte[]> out = new ArrayList<>();
        for (int v : values) {
            int r = v < 0 || v >= rich.size() ? -1 : rich.get(v), w = r < 0 || r >= which.size() ? -1 : which.get(r);
            String part = w < 0 || w >= parts.size() || parts.get(w).isEmpty() ? null : parts.get(w);
            out.add(bytes(z, part));
            exts.add(part == null ? "" : ext(part));
        }
        return out;
    }
}
