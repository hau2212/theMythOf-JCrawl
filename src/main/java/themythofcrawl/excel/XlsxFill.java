package themythofcrawl.excel;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import themythofcrawl.core.Text;

/**
 * V_16.18 (Q1): puts words into chosen cells of a copy of somebody else's workbook. Everything else goes over as it is: the text of the sheet is
 * changed only at those cells, so colours, formulas, pictures, macros and the other sheets are the ones of the original. The original is
 * only read.
 */
public final class XlsxFill {
    /** Excel takes no longer text in one cell. */
    public static final int LONGEST = 32_767;
    private static final int ROWS = 1_048_576, COLS = 16_384;

    /** Rows are the numbers Excel shows, from 1; columns count from 0. */
    public record Area(int top, int left, int bottom, int right) {
        public boolean has(int row, int col) {
            return row >= top && row <= bottom && col >= left && col <= right;
        }
    }

    /**
     * What has to be known about a sheet before something is put into it.
     *
     * @param formulas cells that work something out, by {@link #at}
     * @param spread   what one formula fills from its cell
     * @param allowed  the words a column takes, for columns with a list to pick from
     * @param free     the first column with nothing in it and nothing after it
     */
    public record Look(Set<Long> formulas, List<Area> spread, List<Area> merged, Map<Integer, List<String>> allowed, int free) {
        public boolean formula(int row, int col) {
            return formulas.contains(at(row, col)) || spread.stream().anyMatch(a -> a.has(row, col));
        }

        /** The joined cells this one is part of, null = it stands alone. */
        public Area merged(int row, int col) {
            return merged.stream().filter(a -> a.has(row, col)).findFirst().orElse(null);
        }
    }

    public static long at(int row, int col) {
        return (long) row * COLS + col;
    }

    private XlsxFill() {
    }

    // ------------------------------------------------------------------ looking
    public static Look look(Path file, int sheet) throws IOException {
        try (ZipFile z = new ZipFile(file.toFile())) {
            Xlsx.Part p = Xlsx.partOf(z, sheet);
            String xml = text(bytes(z, p.name())).text;
            Set<Long> formulas = new HashSet<>();
            List<Area> spread = new ArrayList<>(), merged = new ArrayList<>();
            int[] last = {-1};
            Tags t = new Tags(xml);
            int row = 0, col = -1;
            boolean data = false;
            while (t.next()) {
                switch (t.name) {
                    case "sheetData" -> data = !t.closing && !t.empty;
                    case "row" -> {
                        if (data && !t.closing) {
                            row = number(t.attr("r"), row + 1);
                            col = -1;
                        }
                    }
                    case "c" -> {
                        if (data && !t.closing) {
                            String r = t.attr("r");
                            col = r == null ? col + 1 : Xlsx.columnIndex(r);
                            if (!t.empty) {                  // a cell that only has a colour holds nothing
                                last[0] = Math.max(last[0], col);
                            }
                        }
                    }
                    case "f" -> {
                        if (data && !t.closing) {
                            formulas.add(at(row, col));
                            String kind = t.attr("t");
                            if ("array".equals(kind) || "dataTable".equals(kind)) {
                                areas(t.attr("ref"), spread);
                            }
                        }
                    }
                    case "mergeCell" -> areas(t.attr("ref"), merged);
                    default -> { }
                }
            }
            merged.forEach(a -> last[0] = Math.max(last[0], a.right));
            for (String part : tables(z, p.name().replace('\\', '/'))) {
                Tags x = new Tags(text(bytes(z, part)).text);
                List<Area> of = new ArrayList<>();
                while (x.next() && of.isEmpty()) {
                    if (x.name.equals("table")) {
                        areas(x.attr("ref"), of);
                    }
                }
                of.forEach(a -> last[0] = Math.max(last[0], a.right));
            }
            return new Look(Set.copyOf(formulas), List.copyOf(spread), List.copyOf(merged), allowed(file, xml, p.sheet()), last[0] + 1);
        }
    }

    /** The parts of the tables on a sheet. */
    private static List<String> tables(ZipFile z, String sheetPart) throws IOException {
        List<String> l = new ArrayList<>();
        int cut = sheetPart.lastIndexOf('/');
        String rels = sheetPart.substring(0, cut + 1) + "_rels/" + sheetPart.substring(cut + 1) + ".rels";
        if (Xlsx.entry(z, rels) == null) {
            return l;
        }
        Tags t = new Tags(text(bytes(z, rels)).text);
        while (t.next()) {
            String to = t.name.equals("Relationship") && Text.nz(t.attr("Type")).endsWith("/table") ? t.attr("Target") : null;
            if (to != null) {
                String name = to.startsWith("/") ? to.substring(1) : Path.of("/" + sheetPart.substring(0, cut)).resolve(to).normalize().toString().replace('\\', '/').replaceFirst("^.*?/xl/", "xl/");
                if (Xlsx.entry(z, name) != null) {
                    l.add(name);
                }
            }
        }
        return l;
    }

    /** Columns with a list to pick from: written there, or standing in cells of the file. */
    private static Map<Integer, List<String>> allowed(Path file, String xml, String sheet) {
        Map<Integer, List<String>> out = new TreeMap<>();
        Matcher m = Pattern.compile("<(?:\\w+:)?dataValidation\\s[^<>]*>").matcher(xml);
        while (m.find()) {
            Tags t = new Tags(m.group());
            if (!t.next() || !"list".equals(t.attr("type")) || t.empty) {
                continue;
            }
            int end = xml.indexOf("dataValidation>", m.end());
            String in = end < 0 ? "" : xml.substring(m.end(), end);
            String formula = inside(in, "formula1"), where = t.attr("sqref") != null ? t.attr("sqref") : inside(in, "sqref");
            List<String> words = words(file, sheet, plain(formula));
            List<Area> on = new ArrayList<>();
            areas(plain(where), on);
            for (Area a : on) {
                for (int c = a.left; c <= Math.min(a.right, a.left + 200) && !words.isEmpty(); c++) {
                    out.putIfAbsent(c, words);
                }
            }
        }
        return out;
    }

    private static String inside(String xml, String tag) {
        Matcher m = Pattern.compile("<(?:\\w+:)?" + tag + "\\b[^<>]*>(.*?)</(?:\\w+:)?" + tag + ">", Pattern.DOTALL).matcher(xml);
        return m.find() ? m.group(1).replaceAll("<[^<>]*>", "") : "";
    }

    private static List<String> words(Path file, String sheet, String formula) {
        String f = formula.strip();
        List<String> l = new ArrayList<>();
        if (f.length() > 2 && f.startsWith("\"") && f.endsWith("\"")) {
            for (String s : f.substring(1, f.length() - 1).replace("\"\"", "\"").split(",")) {
                if (!s.isBlank()) {
                    l.add(s.strip());
                }
            }
            return l;
        }
        Matcher m = Pattern.compile("(?:(?:'((?:[^']|'')+)'|([^'!]+))!)?(\\$?[A-Za-z]{1,3}\\$?\\d+(?::\\$?[A-Za-z]{1,3}\\$?\\d+)?)").matcher(f);
        if (!m.matches()) {
            return l;                                        // a name, or something that is worked out
        }
        String of = m.group(1) != null ? m.group(1).replace("''", "'") : m.group(2) != null ? m.group(2) : sheet;
        List<Area> at = new ArrayList<>();
        areas(m.group(3).replace("$", ""), at);
        try {
            int i = Xlsx.sheetNames(file).indexOf(of);
            if (i < 0 || at.isEmpty()) {
                return l;
            }
            List<List<Object>> rows = Xlsx.read(file, i).rows();
            Area a = at.get(0);
            for (int r = a.top; r <= Math.min(a.bottom, Math.min(rows.size(), a.top + 200)); r++) {
                for (int c = a.left; c <= a.right && c < rows.get(r - 1).size(); c++) {
                    Object v = rows.get(r - 1).get(c);
                    if (!Text.blank(v)) {
                        l.add(String.valueOf(v).strip());
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            l.clear();                                       // then the words are not known, which is all this is for
        }
        return l;
    }

    // ------------------------------------------------------------------ writing
    /**
     * @param cells  what to put where: row (from 1), column (from 0); a Number stays a number, everything else is text
     * @param widths new columns and how wide they are, in characters. They look like column {@code like} of the same row
     */
    public static void write(Path from, int sheet, SortedMap<Integer, SortedMap<Integer, Object>> cells, SortedMap<Integer, Integer> widths, int like, Path to) throws IOException {
        if (Files.exists(to) && Files.isSameFile(from, to)) {
            throw new IOException("Không ghi lên chính file gốc.");
        }
        Files.createDirectories(to.toAbsolutePath().getParent());
        Path tmp = to.toAbsolutePath().resolveSibling(to.getFileName() + ".tmp");
        try {
            try (ZipFile z = new ZipFile(from.toFile()); ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(tmp))) {
                String part = Xlsx.partOf(z, sheet).name();
                boolean works = false;
                List<ZipEntry> all = new ArrayList<>();
                Set<String> names = new HashSet<>();
                for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements();) {
                    ZipEntry x = e.nextElement();
                    if (names.add(x.getName())) {
                        all.add(x);
                        String n = plainName(x);
                        works |= n.startsWith("xl/worksheets/") && n.endsWith(".xml") && FORMULA.matcher(text(bytes(z, x.getName())).text).find();
                    }
                }
                for (ZipEntry x : all) {
                    ZipEntry n = new ZipEntry(x.getName());
                    if (x.getLastModifiedTime() != null) {
                        n.setLastModifiedTime(x.getLastModifiedTime());
                    }
                    out.putNextEntry(n);
                    if (x.getName().equals(part)) {
                        Said s = text(bytes(z, part));
                        out.write(s.bytes(fill(s.text, cells, widths, like)));
                    } else if (works && plainName(x).equals("xl/workbook.xml")) {
                        Said s = text(bytes(z, x.getName()));
                        out.write(s.bytes(recalculated(s.text)));
                    } else if (!x.isDirectory()) {
                        try (InputStream in = z.getInputStream(x)) {
                            in.transferTo(out);
                        }
                    }
                    out.closeEntry();
                }
            }
            try {
                Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static String plainName(ZipEntry e) {
        return e.getName().replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
    }

    private static final Pattern FORMULA = Pattern.compile("<(?:\\w+:)?f[\\s>/]");

    /** What formulas gave is from before the cells were filled: Excel works them out when it opens the file. */
    static String recalculated(String wb) {
        Matcher m = Pattern.compile("<((?:\\w+:)?)calcPr\\b[^<>]*?(/?)>").matcher(wb);
        if (m.find()) {
            String tag = m.group().replaceAll("\\sfullCalcOnLoad\\s*=\\s*(\"[^\"]*\"|'[^']*')", "");
            int cut = tag.length() - (tag.endsWith("/>") ? 2 : 1);
            return wb.substring(0, m.start()) + tag.substring(0, cut) + " fullCalcOnLoad=\"1\"" + tag.substring(cut) + wb.substring(m.end());
        }
        for (String before : new String[] {"definedNames", "externalReferences", "functionGroups", "sheets"}) {       // the order the format asks for
            Matcher e = Pattern.compile("</((?:\\w+:)?)" + before + "\\s*>|<((?:\\w+:)?)" + before + "\\s*/>").matcher(wb);
            if (e.find()) {
                String px = Text.nz(e.group(1) != null ? e.group(1) : e.group(2));
                return wb.substring(0, e.end()) + "<" + px + "calcPr fullCalcOnLoad=\"1\"/>" + wb.substring(e.end());
            }
        }
        return wb;
    }

    /** The text of a sheet with the cells in it. */
    static String fill(String xml, SortedMap<Integer, SortedMap<Integer, Object>> cells, SortedMap<Integer, Integer> widths, int like) {
        if (cells.isEmpty()) {
            return xml;
        }
        StringBuilder out = new StringBuilder(xml.length() + 64 * cells.size());
        int done = 0;                                        // so far of xml is in out
        Tags t = new Tags(xml);
        TreeMap<Integer, SortedMap<Integer, Object>> left = new TreeMap<>(cells);
        Map<Integer, String> colStyle = new HashMap<>();
        while (t.next()) {
            if (t.name.equals("col") && !t.closing && t.attr("style") != null) {
                for (int c = number(t.attr("min"), 1); c <= Math.min(number(t.attr("max"), 0), COLS); c++) {
                    colStyle.put(c - 1, t.attr("style"));
                }
            }
            if (t.name.equals("sheetData") && !t.closing) {
                break;
            }
        }
        if (t.name == null || !t.name.equals("sheetData")) {
            throw new IllegalArgumentException("Sheet này không có ô nào để điền.");
        }
        String px = t.prefix;
        out.append(xml, 0, t.start);
        if (t.empty) {
            out.append('<').append(px).append("sheetData>");
            left.forEach((r, m) -> row(out, px, r, m, colStyle));
            out.append("</").append(px).append("sheetData>").append(xml, t.end, xml.length());
            return around(out.toString(), cells, widths, px);
        }
        out.append(xml, t.start, t.end);
        done = t.end;
        int row = 0;
        while (t.next()) {
            if (t.name.equals("sheetData")) {                // closing
                out.append(xml, done, t.start);
                left.forEach((r, m) -> row(out, px, r, m, colStyle));
                done = t.start;
                break;
            }
            if (!t.name.equals("row") || t.closing) {
                continue;
            }
            row = number(t.attr("r"), row + 1);
            out.append(xml, done, t.start);
            done = t.start;
            while (!left.isEmpty() && left.firstKey() < row) {
                Map.Entry<Integer, SortedMap<Integer, Object>> e = left.pollFirstEntry();
                row(out, px, e.getKey(), e.getValue(), colStyle);
            }
            SortedMap<Integer, Object> in = left.remove(row);
            if (in == null) {
                continue;                                    // its cells go over with the next piece
            }
            done = row(xml, t, out, new TreeMap<>(in), row, widths, like, colStyle);
        }
        out.append(xml, done, xml.length());
        return around(out.toString(), cells, widths, px);
    }

    /** One row that is there. @return where in xml it went on */
    private static int row(String xml, Tags t, StringBuilder out, TreeMap<Integer, Object> in, int row, SortedMap<Integer, Integer> fresh, int like, Map<Integer, String> colStyle) {
        String px = t.prefix, tag = xml.substring(t.start, t.end);
        String rowStyle = "1".equals(t.attr("customFormat")) || "true".equals(t.attr("customFormat")) ? t.attr("s") : null;
        tag = tag.replaceFirst("\\sspans\\s*=\\s*(\"[^\"]*\"|'[^']*')", "");         // it says which columns have cells: only a hint, and wrong now
        String[] near = {null};
        BiConsumer<Integer, Object> put = (c, v) -> {
            String s = fresh.containsKey(c) && near[0] != null ? near[0] : rowStyle != null ? rowStyle : colStyle.get(c);
            cell(out, px, row, c, s, v);
        };
        if (t.empty) {
            out.append(tag, 0, tag.length() - 2).append('>');
            in.forEach(put);
            out.append("</").append(px).append("row>");
            return t.end;
        }
        out.append(tag);
        int done = t.end, col = -1;
        while (t.next()) {
            if (t.name.equals("row") || t.name.equals("extLst") && !t.closing) {     // cells stand before it
                out.append(xml, done, t.start);
                done = t.start;
                in.forEach(put);
                in.clear();
                if (t.name.equals("row")) {
                    break;
                }
                continue;
            }
            if (!t.name.equals("c") || t.closing) {
                continue;
            }
            String r = t.attr("r"), s = t.attr("s");
            col = r == null ? col + 1 : Xlsx.columnIndex(r);
            if (col == like) {
                near[0] = s == null ? "" : s;
            }
            out.append(xml, done, t.start);
            done = t.start;
            while (!in.isEmpty() && in.firstKey() < col) {
                Map.Entry<Integer, Object> e = in.pollFirstEntry();
                put.accept(e.getKey(), e.getValue());
            }
            int from = t.start;
            boolean whole = t.empty;
            while (!whole && t.next()) {
                whole = t.name.equals("c") && t.closing;
            }
            if (in.containsKey(col)) {
                cell(out, px, row, col, fresh.containsKey(col) && near[0] != null ? near[0] : s, in.remove(col));
            } else {
                out.append(xml, from, t.end);
            }
            done = t.end;
        }
        return done;
    }

    /** A row that was not there. */
    private static void row(StringBuilder out, String px, int row, SortedMap<Integer, Object> cells, Map<Integer, String> colStyle) {
        out.append('<').append(px).append("row r=\"").append(row).append("\">");
        cells.forEach((c, v) -> cell(out, px, row, c, colStyle.get(c), v));
        out.append("</").append(px).append("row>");
    }

    private static void cell(StringBuilder out, String px, int row, int col, String style, Object v) {
        out.append('<').append(px).append("c r=\"").append(Xlsx.column(col)).append(row).append('"');
        if (style != null && !style.isEmpty()) {
            out.append(" s=\"").append(style).append('"');
        }
        if (v instanceof Number n) {
            out.append("><").append(px).append("v>").append(n).append("</").append(px).append("v></").append(px).append("c>");
            return;
        }
        String s = Text.nz(v);
        if (s.isEmpty()) {
            out.append("/>");
            return;
        }
        s = s.length() <= LONGEST ? s : s.substring(0, Character.isHighSurrogate(s.charAt(LONGEST - 1)) ? LONGEST - 1 : LONGEST);
        // Excel reads _x000D_ in a text as a character of its own: said so that it stays what was typed
        s = s.replace("\r\n", "\n").replace('\r', '\n').replaceAll("_(?=x[0-9A-Fa-f]{4}_)", "_x005F_");
        out.append(" t=\"inlineStr\"><").append(px).append("is><").append(px).append("t xml:space=\"preserve\">").append(Xlsx.esc(s))
                .append("</").append(px).append("t></").append(px).append("is></").append(px).append("c>");
    }

    /** The size of the sheet and the widths of new columns. */
    private static String around(String xml, SortedMap<Integer, SortedMap<Integer, Object>> cells, SortedMap<Integer, Integer> widths, String px) {
        int bottom = cells.lastKey(), right = cells.values().stream().mapToInt(SortedMap::lastKey).max().orElse(0);
        int top = cells.firstKey(), first = cells.values().stream().mapToInt(SortedMap::firstKey).min().orElse(0);
        Tags t = new Tags(xml);
        int from = -1, to = -1, size = -1, sizeEnd = -1;
        String dimension = null;
        List<String[]> cols = new ArrayList<>();
        while (t.next()) {
            if (t.name.equals("dimension") && !t.closing) {
                size = t.start;
                sizeEnd = t.end;
                List<Area> a = new ArrayList<>();
                areas(t.attr("ref"), a);
                if (!a.isEmpty() && t.empty) {
                    Area d = a.get(0);
                    dimension = "<" + t.prefix + "dimension ref=\"" + ref(Math.min(top, d.top), Math.min(first, d.left)) + ":" + ref(Math.max(bottom, d.bottom), Math.max(right, d.right)) + "\"/>";
                }
            } else if (t.name.equals("cols")) {
                from = t.closing || from >= 0 ? from : t.start;
                to = t.end;
            } else if (t.name.equals("col") && !t.closing) {
                cols.add(new String[] {xml.substring(t.start, t.end), t.attr("min"), t.attr("max")});
            } else if (t.name.equals("sheetData")) {
                break;
            }
        }
        StringBuilder sb = new StringBuilder(xml);
        if (!widths.isEmpty()) {
            String c = "<" + px + "cols>" + cols(cols, widths, px) + "</" + px + "cols>";
            if (from >= 0) {
                sb.replace(from, to, c);
            } else {
                sb.insert(t.start, c);
            }
        }
        if (dimension != null) {                             // stands before the columns
            sb.replace(size, sizeEnd, dimension);
        }
        return sb.toString();
    }

    /** A file may say one thing of all columns to the right, often that they are hidden: a new column is taken out of that. */
    private static String cols(List<String[]> had, SortedMap<Integer, Integer> widths, String px) {
        TreeMap<Integer, String> l = new TreeMap<>();
        for (String[] h : had) {
            int min = number(h[1], 1), max = Math.max(min, number(h[2], min)), at = min;
            for (int w : widths.keySet()) {
                int c = w + 1;
                if (c >= at && c <= max) {
                    if (c > at) {
                        l.put(at, span(h[0], at, c - 1));
                    }
                    at = c + 1;
                }
            }
            if (at <= max) {
                l.put(at, span(h[0], at, max));
            }
        }
        widths.forEach((c, w) -> l.put(c + 1, "<" + px + "col min=\"" + (c + 1) + "\" max=\"" + (c + 1) + "\" width=\"" + w + ".7109375\" customWidth=\"1\"/>"));
        return String.join("", l.values());
    }

    private static String span(String tag, int min, int max) {
        return tag.replaceFirst("\\s*/?>$", "/>").replaceFirst("\\smin\\s*=\\s*(\"[^\"]*\"|'[^']*')", " min=\"" + min + "\"").replaceFirst("\\smax\\s*=\\s*(\"[^\"]*\"|'[^']*')", " max=\"" + max + "\"");
    }

    // ------------------------------------------------------------------ small things
    static String ref(int row, int col) {
        return Xlsx.column(col) + row;
    }

    /** "B2:C5 E7" */
    static void areas(String refs, List<Area> into) {
        for (String r : Text.nz(refs).replace("$", "").trim().split("\\s+")) {
            Matcher m = Pattern.compile("([A-Za-z]{0,3})(\\d*)(?::([A-Za-z]{0,3})(\\d*))?").matcher(r);
            if (r.isEmpty() || !m.matches()) {
                continue;
            }
            boolean two = m.group(3) != null || m.group(4) != null;
            String c1 = m.group(1), r1 = m.group(2), c2 = two ? Text.nz(m.group(3)) : c1, r2 = two ? Text.nz(m.group(4)) : r1;
            int left = c1.isEmpty() ? 0 : Xlsx.columnIndex(c1), right = c2.isEmpty() ? COLS - 1 : Xlsx.columnIndex(c2);
            int top = number(r1, 1), bottom = number(r2, ROWS);
            into.add(new Area(Math.min(top, bottom), Math.min(left, right), Math.max(top, bottom), Math.max(left, right)));
        }
    }

    private static int number(String s, int or) {
        try {
            return s == null || s.isBlank() ? or : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return or;
        }
    }

    private static String plain(String s) {
        return s.replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
    }

    private static byte[] bytes(ZipFile z, String name) throws IOException {
        ZipEntry e = Xlsx.entry(z, name);
        if (e == null) {
            throw new IOException("Thiếu phần " + name + " trong file.");
        }
        try (InputStream in = z.getInputStream(e)) {
            return in.readAllBytes();
        }
    }

    /** A part as text, and back in the way it was written. */
    private record Said(String text, Charset how, int mark, byte[] was) {
        byte[] bytes(String now) {
            byte[] b = now.getBytes(how);
            if (mark == 0) {
                return b;
            }
            byte[] all = new byte[mark + b.length];
            System.arraycopy(was, 0, all, 0, mark);
            System.arraycopy(b, 0, all, mark, b.length);
            return all;
        }
    }

    private static Said text(byte[] b) {
        int a = b.length > 0 ? b[0] & 0xFF : 0, c = b.length > 1 ? b[1] & 0xFF : 0, d = b.length > 2 ? b[2] & 0xFF : 0;
        Charset how = a == 0xFE && c == 0xFF || a == 0 && c == '<' ? StandardCharsets.UTF_16BE : a == 0xFF && c == 0xFE || a == '<' && c == 0 ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_8;
        int mark = how == StandardCharsets.UTF_8 ? a == 0xEF && c == 0xBB && d == 0xBF ? 3 : 0 : a >= 0xFE ? 2 : 0;
        return new Said(new String(b, mark, b.length - mark, how), how, mark, b);
    }

    /** Goes from tag to tag; comments and the like are passed over. */
    private static final class Tags {
        private final String x;
        int start, end;
        String name, prefix;
        boolean closing, empty;

        Tags(String x) {
            this.x = x;
        }

        boolean next() {
            int i = end;
            while ((i = x.indexOf('<', i)) >= 0) {
                String skip = x.startsWith("<!--", i) ? "--" + ">" : x.startsWith("<![CDATA[", i) ? "]]>" : x.startsWith("<?", i) ? "?>" : x.startsWith("<!", i) ? ">" : null;
                if (skip != null) {
                    int e = x.indexOf(skip, i);
                    if (e < 0) {
                        break;
                    }
                    i = e + skip.length();
                    continue;
                }
                int e = i + 1;
                char quote = 0;
                for (; e < x.length(); e++) {
                    char c = x.charAt(e);
                    if (quote != 0) {
                        quote = c == quote ? 0 : quote;
                    } else if (c == '"' || c == '\'') {
                        quote = c;
                    } else if (c == '>') {
                        break;
                    }
                }
                if (e >= x.length()) {
                    break;
                }
                start = i;
                end = e + 1;
                closing = x.charAt(i + 1) == '/';
                empty = !closing && x.charAt(e - 1) == '/';
                int n = i + (closing ? 2 : 1), stop = n;
                while (stop < e && !Character.isWhitespace(x.charAt(stop)) && x.charAt(stop) != '/') {
                    stop++;
                }
                String all = x.substring(n, stop);
                int colon = all.indexOf(':');
                prefix = colon < 0 ? "" : all.substring(0, colon + 1);
                name = all.substring(colon + 1);
                return true;
            }
            name = null;
            start = end = x.length();
            return false;
        }

        /** As it is written, null = the tag does not have it. */
        String attr(String key) {
            int i = start + 1;
            while (i < end) {
                int eq = x.indexOf('=', i);
                if (eq < 0 || eq >= end) {
                    return null;
                }
                int q = eq + 1;
                while (q < end && Character.isWhitespace(x.charAt(q))) {
                    q++;
                }
                int close = q < end ? x.indexOf(x.charAt(q), q + 1) : -1;
                if (close < 0 || close >= end) {
                    return null;
                }
                int k = eq;
                while (k > i && Character.isWhitespace(x.charAt(k - 1))) {
                    k--;
                }
                int from = k;
                while (from > i && !Character.isWhitespace(x.charAt(from - 1))) {
                    from--;
                }
                if (x.regionMatches(from, key, 0, k - from) && k - from == key.length()) {
                    return x.substring(q + 1, close);
                }
                i = close + 1;
            }
            return null;
        }
    }
}
