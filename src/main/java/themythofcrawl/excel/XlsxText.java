package themythofcrawl.excel;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * V_16.18: what somebody sees in the cells of a workbook, read as a stream: a sheet with some hundred thousand cells is no problem. Other
 * than {@link Xlsx#read} it tells a formula from a typed value and gives a date as a date.
 */
public final class XlsxText implements AutoCloseable {
    /** A calculated cell. {@code expr} "" = the file does not say how. */
    public record Calc(String expr, Object value) {
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy"), DAY_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"),
            TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern ESCAPED = Pattern.compile("_x([0-9A-Fa-f]{4})_");
    private static final Pattern REF = Pattern.compile("(?<![A-Za-z0-9_.$])(\\$?)([A-Z]{1,3})(\\$?)([0-9]{1,7})(?![A-Za-z0-9_.(!])");

    private final ZipFile zip;
    private final List<Xlsx.Part> sheets = new ArrayList<>();
    private final List<String> shared = new ArrayList<>();
    /** By the number of the cell style: it shows a date. */
    private final List<Boolean> dates = new ArrayList<>();
    private boolean from1904;

    public XlsxText(Path file) throws IOException {
        List<String> names = Xlsx.sheetNames(file);
        zip = new ZipFile(file.toFile());
        try {
            for (int i = 0; i < names.size(); i++) {
                sheets.add(Xlsx.partOf(zip, i));
            }
            read("xl/workbook.xml", (x, name) -> from1904 |= name.equals("workbookPr") && on(x.getAttributeValue(null, "date1904")));
            read("xl/sharedStrings.xml", (x, name) -> {
                if (name.equals("si")) {
                    shared.add(text(x, "si"));
                }
            });
            styles();
        } catch (IOException | RuntimeException e) {
            zip.close();
            throw e;
        }
    }

    @Override
    public void close() throws IOException {
        zip.close();
    }

    public List<String> names() {
        return sheets.stream().map(Xlsx.Part::sheet).toList();
    }

    /** Pictures in the cells and the drawings of all sheets. */
    public int pictures() throws IOException {
        return count("xl/drawings/drawing", "pic");
    }

    /** Notes stuck to cells (the old kind and threads). */
    public int comments() throws IOException {
        return Math.max(count("xl/comments", "comment"), count("xl/threadedcomments/", "threadedComment"));
    }

    private int count(String path, String tag) throws IOException {
        int[] n = {0};
        for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements();) {
            String at = all.nextElement().getName(), low = at.replace('\\', '/').toLowerCase(Locale.ROOT);
            if (low.startsWith(path) && low.endsWith(".xml")) {
                read(at, (x, name) -> n[0] += name.equals(tag) ? 1 : 0);
            }
        }
        return n[0];
    }

    // ------------------------------------------------------------------ cells
    /** Row by row, index + 1 = the number Excel shows. A cell: String, Long, Double, Boolean, {@link Calc}, null = nothing there. */
    public List<List<Object>> rows(int sheet) throws IOException {
        List<List<Object>> out = new ArrayList<>();
        Map<String, String[]> fill = new HashMap<>();
        int[] col = {0};
        read(sheets.get(sheet).name(), (x, name) -> {
            if (name.equals("row")) {
                String r = x.getAttributeValue(null, "r");
                int want = r != null && r.matches("[0-9]{1,7}") ? Integer.parseInt(r) - 1 : out.size();
                while (out.size() < want && out.size() < 1_048_576) {
                    out.add(new ArrayList<>());
                }
                out.add(new ArrayList<>());
                col[0] = 0;
            } else if (name.equals("c") && !out.isEmpty()) {
                String ref = x.getAttributeValue(null, "r");
                int c = ref == null || ref.isEmpty() ? col[0] : Xlsx.columnIndex(ref);
                col[0] = c + 1;
                Object v = cell(x, out.size(), c, fill);
                List<Object> row = out.get(out.size() - 1);
                if (v != null && c >= 0 && c < 16_384) {
                    while (row.size() <= c) {
                        row.add(null);
                    }
                    row.set(c, v);
                }
            }
        });
        return out;
    }

    private Object cell(XMLStreamReader x, int row, int col, Map<String, String[]> fill) throws XMLStreamException {
        String kind = x.getAttributeValue(null, "t"), style = x.getAttributeValue(null, "s"), v = null, f = null;
        kind = kind == null ? "" : kind;
        for (int e = x.next(); !(e == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("c")); e = x.next()) {
            if (e != XMLStreamConstants.START_ELEMENT) {
                continue;
            }
            switch (x.getLocalName()) {
                case "v" -> v = x.getElementText();
                case "is" -> v = text(x, "is");
                case "f" -> {
                    String si = "shared".equals(x.getAttributeValue(null, "t")) ? x.getAttributeValue(null, "si") : null;
                    f = x.getElementText();
                    if (si != null && !f.isEmpty()) {
                        fill.put(si, new String[] {f, String.valueOf(row), String.valueOf(col)});
                    } else if (si != null && fill.containsKey(si)) {
                        String[] first = fill.get(si);
                        f = moved(first[0], row - Integer.parseInt(first[1]), col - Integer.parseInt(first[2]));
                    }
                }
                default -> {
                }
            }
        }
        int st = style != null && style.matches("[0-9]{1,6}") ? Integer.parseInt(style) : 0;
        Object is = value(kind, v, st);
        return f == null ? is : new Calc(f, is);
    }

    private Object value(String kind, String v, int style) {
        switch (kind) {
            case "s" -> {
                int i = v != null && v.trim().matches("[0-9]{1,9}") ? Integer.parseInt(v.trim()) : -1;
                return i >= 0 && i < shared.size() && !shared.get(i).isEmpty() ? shared.get(i) : null;
            }
            case "b" -> {
                return v == null ? null : (Object) on(v.trim());
            }
            case "str", "inlineStr", "e" -> {
                return v == null || v.isEmpty() ? null : plain(v);
            }
            case "d" -> {
                return v;
            }
            default -> {
            }
        }
        if (v == null || v.isBlank()) {
            return null;
        }
        double n;
        try {
            n = Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return v;
        }
        if (style < dates.size() && dates.get(style) && n >= 0 && n < 2_958_466) {
            return date(n);
        }
        return n == Math.rint(n) && Math.abs(n) < 1e15 ? (Object) (long) n : (Object) n;
    }

    private String date(double n) {
        long sec = Math.round(n * 86_400);
        LocalDateTime at = LocalDateTime.of(1899, 12, 30, 0, 0).plusDays(from1904 ? 1462 : 0).plusSeconds(sec);
        return n < 1 ? at.format(TIME) : at.format(sec % 86_400 == 0 ? DAY : DAY_TIME);
    }

    /** What the cell says, as one would read it. */
    public static String say(Object v) {
        if (v == null) {
            return "";
        }
        if (v instanceof Calc c) {
            return say(c.value());
        }
        if (v instanceof Boolean b) {
            return b ? "TRUE" : "FALSE";
        }
        if (v instanceof Double d && !d.isNaN() && !d.isInfinite()) {
            return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(v).replace("\r\n", "\n").replace('\r', '\n');
    }

    /** The formula as it is some rows below and columns to the right of where it was written ("filled down"). */
    static String moved(String f, int down, int right) {
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (int i = 0; i <= f.length(); i++) {                    // words in quotes stay
            if (i == f.length() || f.charAt(i) == '"' || f.charAt(i) == '\'') {
                out.append(shifted(f.substring(from, i), down, right));
                if (i < f.length()) {
                    int end = f.indexOf(f.charAt(i), i + 1);
                    end = end < 0 ? f.length() - 1 : end;
                    out.append(f, i, end + 1);
                    i = end;
                }
                from = i + 1;
            }
        }
        return out.toString();
    }

    private static String shifted(String f, int down, int right) {
        return REF.matcher(f).replaceAll(m -> {
            int c = Xlsx.columnIndex(m.group(2) + "1") + (m.group(1).isEmpty() ? right : 0), r = Integer.parseInt(m.group(4)) + (m.group(3).isEmpty() ? down : 0);
            return Matcher.quoteReplacement(c < 0 || r < 1 ? "#REF!" : m.group(1) + Xlsx.column(c) + m.group(3) + r);
        });
    }

    // ------------------------------------------------------------------ parts
    private interface On {
        void start(XMLStreamReader x, String name) throws XMLStreamException;
    }

    private void read(String part, On on) throws IOException {
        ZipEntry e = Xlsx.entry(zip, part);
        if (e == null) {
            return;
        }
        XMLInputFactory f = XMLInputFactory.newDefaultFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        f.setProperty(XMLInputFactory.IS_COALESCING, true);
        try (InputStream in = zip.getInputStream(e)) {
            XMLStreamReader x = f.createXMLStreamReader(in);
            while (x.hasNext()) {
                int ev = x.next();
                if (ev == XMLStreamConstants.DTD) {
                    throw new ZipException("File Excel không hợp lệ: " + part);
                }
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    on.start(x, x.getLocalName());
                }
            }
            x.close();
        } catch (XMLStreamException ex) {
            throw new IOException("Không đọc được " + part + " trong file Excel", ex);
        }
    }

    /** All words below the tag it stands on, without the reading aid of Japanese text. Ends on the end of the tag. */
    private static String text(XMLStreamReader x, String tag) throws XMLStreamException {
        StringBuilder sb = new StringBuilder();
        boolean aid = false;
        for (int e = x.next(); !(e == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals(tag)); e = x.next()) {
            if (x.isStartElement() && x.getLocalName().equals("rPh")) {
                aid = true;
            } else if (x.isEndElement() && x.getLocalName().equals("rPh")) {
                aid = false;
            } else if (x.isStartElement() && x.getLocalName().equals("t")) {
                String t = x.getElementText();
                sb.append(aid ? "" : t);
            }
        }
        return plain(sb.toString());
    }

    private static String plain(String s) {
        return s.indexOf("_x") < 0 ? s : ESCAPED.matcher(s).replaceAll(m -> Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1), 16))));
    }

    private void styles() throws IOException {
        Map<String, String> own = new HashMap<>();
        boolean[] in = {false};
        read("xl/styles.xml", (x, name) -> {
            switch (name) {
                case "numFmt" -> own.put(x.getAttributeValue(null, "numFmtId"), x.getAttributeValue(null, "formatCode"));
                case "cellXfs" -> in[0] = true;
                case "cellStyles", "dxfs" -> in[0] = false;
                case "xf" -> {
                    if (in[0]) {
                        String id = x.getAttributeValue(null, "numFmtId");
                        dates.add(own.containsKey(id) ? isDate(own.get(id)) : builtIn(id));
                    }
                }
                default -> {
                }
            }
        });
    }

    private static boolean builtIn(String id) {
        int n = id != null && id.matches("[0-9]{1,4}") ? Integer.parseInt(id) : 0;
        return n >= 14 && n <= 22 || n >= 27 && n <= 36 || n >= 45 && n <= 47 || n >= 50 && n <= 58;
    }

    static boolean isDate(String code) {
        String c = code == null ? "" : code.replaceAll("\"[^\"]*\"|\\\\.|_.|\\*.|\\[[^\\]]*\\]", "").toLowerCase(Locale.ROOT);
        return !c.contains("general") && c.matches("(?s).*[ymdhs].*") && !c.contains("0") && !c.contains("#");
    }

    private static boolean on(String v) {
        return "1".equals(v) || "true".equalsIgnoreCase(v);
    }
}
