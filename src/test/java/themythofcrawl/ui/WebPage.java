package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

import themythofcrawl.core.Json;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.web.WebModel.WebFile;

/** What the page "Bảng Excel" of the browser knows, without a browser: it asks the same things and puts the answers together the way sheet.js does. */
final class WebPage {
    private final MainPanel ui;
    String design;
    long ver, seq;
    Map<String, Object> now = Map.of(), table = Map.of();
    /** The rows by their id, in the order of the sheet. */
    List<String> order = new ArrayList<>();
    final Map<String, List<Object>> rows = new HashMap<>();
    /** So many rows came over the wire. */
    int sent, calls;

    WebPage(MainPanel ui, String design) {
        this.ui = ui;
        this.design = design;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> wire(Object v) {
        return Json.parseObject(Json.write(v));
    }

    private static Map<String, String> q(Object... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), String.valueOf(kv[i + 1]));
        }
        return m;
    }

    /** One question to Burp; false = it is not there yet. */
    boolean poll() throws Exception {
        calls++;
        Map<String, Object> a = wire(ui.web.read("sheet", q("id", design, "ver", ver, "have", seq)));
        if (a.containsKey("wait")) {
            Thread.sleep(20);
            return false;
        }
        assertTrue(!a.containsKey("no"), () -> "refused: " + a.get("no"));
        ver = (long) Json.num(a, "ver", 0);
        if (a.containsKey("now")) {
            now = Json.obj(a, "now");
            design = Json.str(now, "id", design);
        }
        if (a.containsKey("table")) {
            take(Json.obj(a, "table"));
        }
        return true;
    }

    private void take(Map<String, Object> t) throws Exception {
        List<List<Object>> got = lines(t);
        sent += got.size();
        if (t.containsKey("base")) {
            assertEquals(seq, (long) Json.num(t, "base", 0), "told apart from what this page has");
            got.forEach(r -> rows.put((String) r.get(0), r));
            if (t.containsKey("order")) {
                order = Json.list(t, "order").stream().map(String::valueOf).toList();
                rows.keySet().retainAll(new HashSet<>(order));
            }
        } else {
            long s = (long) Json.num(t, "seq", 0);
            int total = (int) Json.num(t, "total", 0);
            List<List<Object>> all = new ArrayList<>(got);
            while (all.size() < total) {
                Map<String, Object> more = wire(ui.web.read("sheet-rows", q("id", design, "seq", s, "from", all.size())));
                if (Json.num(more, "seq", 0) == 0) {
                    seq = 0;
                    ver = 0;
                    return;                                                         // a newer one came meanwhile
                }
                List<List<Object>> part = lines(more);
                assertTrue(!part.isEmpty(), "nothing at " + all.size() + " of " + total);
                sent += part.size();
                all.addAll(part);
            }
            rows.clear();
            List<String> o = new ArrayList<>();
            all.forEach(r -> {
                assertTrue(rows.put((String) r.get(0), r) == null, () -> "twice the same id: " + r.get(0));
                o.add((String) r.get(0));
            });
            order = o;
        }
        assertEquals((int) Json.num(t, "total", 0), order.size());
        assertEquals(new HashSet<>(order), rows.keySet());
        seq = (long) Json.num(t, "seq", 0);
        table = t;
    }

    @SuppressWarnings("unchecked")
    private static List<List<Object>> lines(Map<String, Object> t) {
        List<List<Object>> l = new ArrayList<>();
        Json.list(t, "rows").forEach(r -> l.add((List<Object>) r));
        return l;
    }

    /** Until what is shown is that of the last change. */
    WebPage settle() throws Exception {
        long end = System.currentTimeMillis() + 30_000;
        while (true) {
            if (poll() && !Json.bool(now, "busy", true) && !table.isEmpty() && Json.num(table, "rev", -1) == Json.num(now, "rev", -2) && here()
                    && !"run".equals(Json.str(Json.obj(now, "job"), "state", ""))) {
                return this;
            }
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("still working: " + Json.write(now) + ", rows of change " + table.get("rev") + ", " + table.get("tab"));
            }
        }
    }

    private boolean here() {
        Map<String, Object> t = Json.obj(now, "tab");
        List<Object> is = Json.list(table, "tab");
        return is.get(0).equals(t.get("sheet")) && ((Number) is.get(1)).intValue() == (int) Json.num(t, "nth", 0) && (!is.get(0).equals("") || is.get(2).equals(t.get("name")));
    }

    Map<String, Object> run(String what, Object... kv) throws Exception {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("id", design);
        b.put("do", what);
        for (int i = 0; i < kv.length; i += 2) {
            b.put((String) kv[i], kv[i + 1]);
        }
        Map<String, Object> a = ui.web.act("sheet-do", wire(b));
        return a == null ? null : wire(a);
    }

    /** It is done, and shown. */
    Map<String, Object> ok(String what, Object... kv) throws Exception {
        Map<String, Object> a = run(what, kv);
        for (int i = 0; i < 40 && Boolean.TRUE.equals(a.get("wait")); i++) {     // as the user would
            Thread.sleep(100);
            settle();
            a = run(what, kv);
        }
        String said = what + ": " + a.get("note");
        assertEquals(true, a.get("ok"), said);
        settle();
        return a;
    }

    // ------------------------------------------------------------------ what it shows
    List<Map<String, Object>> cols() {
        List<Map<String, Object>> l = new ArrayList<>();
        for (Object o : Json.list(table, "cols")) {
            l.add(wire(o));
        }
        return l;
    }

    List<String> ids() {
        return cols().stream().map(c -> Json.str(c, "id", "")).toList();
    }

    List<String> heads() {
        return cols().stream().map(c -> Json.str(c, "name", "")).toList();
    }

    int col(String id) {
        int i = ids().indexOf(id);
        assertTrue(i >= 0, () -> id + " is not in " + ids());
        return i;
    }

    private Object raw(String row, int c) {
        List<Object> r = rows.get(row);
        return r == null || c + 2 >= r.size() ? "" : r.get(c + 2);
    }

    String text(String row, int c) {
        Object o = raw(row, c);
        return o instanceof Map<?, ?> m ? String.valueOf(m.get("t")) : String.valueOf(o);
    }

    String text(String row, String col) {
        return text(row, col(col));
    }

    Object mark(String row, int c, String what) {
        return raw(row, c) instanceof Map<?, ?> m ? m.get(what) : null;
    }

    int flags(String row) {
        return ((Number) rows.get(row).get(1)).intValue();
    }

    List<String> live() {
        return order.stream().filter(r -> (flags(r) & 1) == 0).toList();
    }

    /** All that is shown, to compare two pages. */
    String all() {
        Map<String, Object> t = new LinkedHashMap<>(table);
        t.keySet().removeAll(List.of("seq", "rev", "base", "order", "rows"));
        Map<String, Object> n = new LinkedHashMap<>(now);
        n.remove("say");
        StringBuilder b = new StringBuilder(Json.write(n)).append('\n').append(Json.write(t)).append('\n');
        order.forEach(r -> b.append(Json.write(rows.get(r))).append('\n'));
        return b.toString();
    }

    /** What is shown at this moment. */
    WebPage copy() {
        WebPage p = new WebPage(ui, design);
        p.now = now;
        p.table = table;
        p.order = order;
        p.rows.putAll(rows);
        return p;
    }

    /** A page opened just now shows the same as this one, which has only been told what is new. */
    void same() throws Exception {
        settle();
        assertEquals(new WebPage(ui, design).settle().all(), all());
    }

    WebFile file(int n) throws Exception {
        return (WebFile) ui.web.read("sheet-file", q("id", design, "n", n));
    }

    WebFile picture(String question, String name, int wide) throws Exception {
        return (WebFile) ui.web.read("sheet-pic", q("id", design, "q", question, "n", name, "w", wide));
    }

    // ------------------------------------------------------------------ the file
    private static final Map<String, String> FILLS = Map.ofEntries(Map.entry("FF2563EB", "head"), Map.entry("FFDCFCE7", "ok"), Map.entry("FFFEF9C3", "warn"), Map.entry("FFFEE2E2", "bad"),
            Map.entry("FFE2E8F0", "mute"), Map.entry("FFFFEDD5", "orange"), Map.entry("FFDBEAFE", "blue"), Map.entry("FFCBD5E1", "slate"), Map.entry("FFFCA5A5", "err"), Map.entry("FFEDE9FE", "purple"),
            Map.entry("FFF0F9FF", "ans"), Map.entry("FFFFFBEB", "other"));

    private static List<String> all(String xml, String regex) {
        List<String> l = new ArrayList<>();
        Matcher m = Pattern.compile(regex, Pattern.DOTALL).matcher(xml);
        while (m.find()) {
            l.add(m.group());
        }
        return l;
    }

    private static String part(ZipFile z, String name) throws Exception {
        return new String(z.getInputStream(z.getEntry(name)).readAllBytes(), StandardCharsets.UTF_8);
    }

    private static int number(String xml, String name, int no) {
        Matcher m = Pattern.compile(" " + name + "=\"(\\d+)\"").matcher(xml);
        return m.find() ? Integer.parseInt(m.group(1)) : no;
    }

    private static String letters(int c) {
        return c < 26 ? String.valueOf((char) ('A' + c)) : letters(c / 26 - 1) + (char) ('A' + c % 26);
    }

    /** The file says when it was made, the page when it was read: a minute can lie between them. */
    private static String noClock(String s) {
        return s.replaceFirst("^(Xuất lúc |Made at |)\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d(?= · |$)", "$1(lúc)");
    }

    /** What the page shows is what is in the sheet {@code n} of the file: words, order, colours, bold, how lines break, what stays at the left. */
    void agrees(Path f, int n) throws Exception {
        String where = f.getFileName() + ", sheet " + n + " " + table.get("tab") + ": ";
        List<List<Object>> in = Xlsx.read(f, n).rows();
        boolean open = Json.bool(table, "open", false), heads = heads().stream().anyMatch(h -> !h.isEmpty());
        try (ZipFile z = new ZipFile(f.toFile())) {
            String xml = part(z, "xl/worksheets/sheet" + (n + 1) + ".xml"), styles = part(z, "xl/styles.xml");
            Set<Integer> hidden = new HashSet<>();
            for (String c : all(xml, "<col [^>]*>")) {
                if (c.contains("hidden=\"1\"")) {
                    for (int i = number(c, "min", 0); i <= number(c, "max", 0); i++) {
                        hidden.add(i - 1);
                    }
                }
            }
            List<String> xfs = all(all(styles, "<cellXfs.*</cellXfs>").get(0), "<xf [^>]*?(/>|>.*?</xf>)"), fonts = all(styles, "<font>.*?</font>"), fills = all(styles, "<fill>.*?</fill>");
            Map<String, Integer> style = new HashMap<>();
            for (String c : all(xml, "<c r=[^>]*>")) {
                style.put(c.replaceAll("^<c r=\"([A-Z]+\\d+)\".*$", "$1"), number(c, "s", 0));
            }
            List<Integer> at = new ArrayList<>();
            for (int i = 0; at.size() < cols().size() && i < 400; i++) {
                if (!hidden.contains(i)) {
                    at.add(i);
                }
            }
            int off = heads ? 1 : 0;
            if (heads) {
                // "Trước (10:39)": once the file is made, the page goes on from that one, and by then it may be 10:40
                String clock = "\\(\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d\\)$";
                assertEquals(heads().stream().map(h -> h.replaceFirst(clock, "(lúc)")).toList(),
                        at.stream().map(i -> i < in.get(0).size() ? ExportRunner.text(in.get(0).get(i)).replaceFirst(clock, "(lúc)") : "").toList(), where + "headings");
            }
            List<String> live = live();
            for (int r = 0; r < live.size(); r++) {
                for (int c = 0; c < at.size(); c++) {
                    List<Object> l = r + off < in.size() ? in.get(r + off) : List.of();
                    Object v = at.get(c) < l.size() ? l.get(at.get(c)) : null;
                    String row = live.get(r), ref = letters(at.get(c)) + (r + off + 1), spot = where + ref + " " + row + ": ";
                    String xf = xfs.get(style.getOrDefault(ref, 0)), font = fonts.get(number(xf, "fontId", 0)), fill = fills.get(number(xf, "fillId", 0));
                    String said = number(xf, "numFmtId", 0) == 9 && v instanceof Number x ? Math.round(x.doubleValue() * 100) + "%" : ExportRunner.text(v);
                    assertEquals(noClock(said), noClock(text(row, c).replace("\r\n", "\n")), spot + "words");
                    Matcher m = Pattern.compile("fgColor rgb=\"(\\w+)\"").matcher(fill);
                    String tone = m.find() ? FILLS.get(m.group(1)) : "", mine = String.valueOf(java.util.Objects.requireNonNullElse(mark(row, c, "k"), ""));
                    assertEquals(tone, Set.of("title", "link", "hint").contains(mine) ? "" : mine, spot + "colour");
                    if (!mine.equals("title")) {
                        assertEquals(font.contains("<b/>"), mark(row, c, "b") != null, spot + "bold");
                    }
                    assertEquals(xf.contains("wrapText=\"1\""), mark(row, c, "w") != null, spot + "wrap");
                }
            }
            assertTrue(in.size() <= live.size() + off, where + "more rows in the file: " + in.size() + " of " + (live.size() + off));
            int frozen = (int) Json.num(table, "frozen", 0);
            Matcher p = Pattern.compile("<pane[^>]*>").matcher(xml);
            assertEquals(open ? frozen : 0, p.find() ? number(p.group(), "xSplit", 0) : 0, where + "what stays at the left");
        }
    }
}
