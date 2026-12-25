package themythofcrawl.export;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.Xlsx;

/**
 * V_16.18: what the user changed by hand in one file: words of a cell, rows left out, rows added, their order, pictures left out. The project
 * itself is not touched. Kept by the code of the row, so that the next file has the same changes even when the rows have moved. A row that is left
 * out in one sheet is in no sheet of the file. Never changed, every change is a new one.
 *
 * @param cells   {@link #at} of the row and the column
 * @param order   sheet to the codes of its rows; a row that is not named stays behind the one it stood behind
 * @param hidden  "code of the question/name of the picture"
 * @param allowed what looked like a secret and was looked at (see {@link SecretScan})
 * @param looks   V_16.19: colour, bold and wrapping the user gave a cell, by {@link #at}; the same in a file of either language
 */
public record ExportEdits(Map<String, Cell> cells, Set<String> dropped, List<Row> added, Map<String, List<String>> order, Set<String> hidden, Map<String, String> captions,
                          Set<String> allowed, Map<String, Xlsx.Look> looks) {
    public static final ExportEdits NONE = new ExportEdits(Map.of(), Set.of(), List.of(), Map.of(), Set.of(), Map.of(), Set.of(), Map.of());
    /** So many signs fit into a cell of Excel. */
    public static final int LONGEST = 32_767;
    /** Rows typed into one file; an answer to one of them belongs to no question of the project. */
    public static final String ADDED = "them-";

    /** @param was what the project said when it was changed */
    public record Cell(String was, String now) {
    }

    public record Row(String id, String sheet) {
    }

    public ExportEdits {
        cells = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(cells));
        dropped = java.util.Collections.unmodifiableSet(new LinkedHashSet<>(dropped));
        added = List.copyOf(added);
        order = Map.copyOf(order);
        hidden = Set.copyOf(hidden);
        captions = Map.copyOf(captions);
        allowed = Set.copyOf(allowed);
        looks = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(looks));
    }

    public static String at(String row, String col) {
        return row + "\t" + col;
    }

    private static String row(String at) {
        return at.substring(0, Math.max(0, at.indexOf('\t')));
    }

    private static <V> Map<String, V> of(Map<String, V> all, java.util.function.Predicate<String> stays) {
        Map<String, V> m = new LinkedHashMap<>(all);
        m.keySet().removeIf(stays.negate());
        return m;
    }

    public boolean none() {
        return equals(NONE);
    }

    public Cell cell(String row, String col) {
        return cells.get(at(row, col));
    }

    /** The rows with a cell that was changed. */
    public Set<String> touched() {
        Set<String> s = new java.util.HashSet<>();
        cells.keySet().forEach(k -> s.add(row(k)));
        looks.keySet().forEach(k -> s.add(row(k)));
        return s;
    }

    public Set<String> addedIds() {
        Set<String> s = new LinkedHashSet<>();
        added.forEach(a -> s.add(a.id()));
        return s;
    }

    // ------------------------------------------------------------------ changing
    /** The same words as in the project = no change. */
    public ExportEdits cell(String row, String col, String was, String now) {
        return cells(List.of(new Change(row, col, was, now)));
    }

    public record Change(String row, String col, String was, String now) {
        public Change {
            now = now == null || now.equals(was) ? now : fits(now);
        }
    }

    /** What a cell of Excel holds of it: pasted words can have signs in them no file can have, and no cell has more than {@link #LONGEST}. */
    public static String fits(String s) {
        StringBuilder b = new StringBuilder(Math.min(s.length(), LONGEST));
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean pair = Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1));
            if (b.length() + (pair ? 2 : 1) > LONGEST) {
                break;
            }
            if (pair) {
                b.append(c).append(s.charAt(++i));
            } else if (c == '\r') {
                b.append(i + 1 < s.length() && s.charAt(i + 1) == '\n' ? "" : "\n");
            } else if ((c >= 0x20 || c == '\t' || c == '\n') && !Character.isSurrogate(c) && c != 0xFFFE && c != 0xFFFF) {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** Many cells in one go. */
    public ExportEdits cells(Collection<Change> l) {
        Map<String, Cell> m = new LinkedHashMap<>(cells);
        for (Change c : l) {
            if (Text.nz(c.was()).equals(Text.nz(c.now()))) {
                m.remove(at(c.row(), c.col()));
            } else {
                m.put(at(c.row(), c.col()), new Cell(Text.nz(c.was()), Text.nz(c.now())));
            }
        }
        return new ExportEdits(m, dropped, added, order, hidden, captions, allowed, looks);
    }

    /** @param at see {@link #at} */
    public ExportEdits without(Collection<String> at) {
        Map<String, Cell> m = new LinkedHashMap<>(cells);
        m.keySet().removeAll(new LinkedHashSet<>(at));
        return new ExportEdits(m, dropped, added, order, hidden, captions, allowed, looks);
    }

    public ExportEdits without(String row, String col) {
        Map<String, Cell> m = new LinkedHashMap<>(cells);
        m.remove(at(row, col));
        return new ExportEdits(m, dropped, added, order, hidden, captions, allowed, looks);
    }

    /** A column of the user's own is gone, with all that was done in it. */
    public ExportEdits withoutColumn(String col) {
        return new ExportEdits(of(cells, k -> !k.endsWith("\t" + col)), dropped, added, order, hidden, captions, allowed, of(looks, k -> !k.endsWith("\t" + col)));
    }

    public Xlsx.Look look(String row, String col) {
        return looks.getOrDefault(at(row, col), Xlsx.Look.NONE);
    }

    /** @param at see {@link #at}; a cell that gets {@link Xlsx.Look#NONE} looks as JCrawl writes it */
    public ExportEdits look(Collection<String> at, java.util.function.UnaryOperator<Xlsx.Look> change) {
        Map<String, Xlsx.Look> m = new LinkedHashMap<>(looks);
        for (String k : at) {
            Xlsx.Look l = change.apply(m.getOrDefault(k, Xlsx.Look.NONE));
            if (l.none()) {
                m.remove(k);
            } else {
                m.put(k, l);
            }
        }
        return new ExportEdits(cells, dropped, added, order, hidden, captions, allowed, m);
    }

    /** A row that was added is gone for good, any other one can come back. */
    public ExportEdits drop(Collection<String> rows) {
        Set<String> mine = addedIds(), d = new LinkedHashSet<>(dropped);
        List<Row> a = new ArrayList<>(added);
        Set<String> gone = new LinkedHashSet<>();
        for (String r : rows) {
            (mine.contains(r) ? gone : d).add(r);
        }
        a.removeIf(x -> gone.contains(x.id()));
        return new ExportEdits(of(cells, k -> !gone.contains(row(k))), d, a, order, hidden, captions, allowed, of(looks, k -> !gone.contains(row(k))));
    }

    public ExportEdits back(Collection<String> rows) {
        Set<String> d = new LinkedHashSet<>(dropped);
        d.removeAll(rows);
        return new ExportEdits(cells, d, added, order, hidden, captions, allowed, looks);
    }

    /** What was said about the rows of one round is over with that round; the words that were changed are kept. */
    public ExportEdits nextRound() {
        Set<String> mine = addedIds();
        return new ExportEdits(of(cells, k -> !mine.contains(row(k))), Set.of(), List.of(), Map.of(), hidden, captions, allowed, of(looks, k -> !mine.contains(row(k))));
    }

    /** The code for one more row. */
    public String nextRow() {
        int n = 0;
        for (Row r : added) {
            String x = r.id().substring(Math.min(r.id().length(), ADDED.length()));
            n = Math.max(n, x.matches("\\d{1,9}") ? Integer.parseInt(x) : 0);
        }
        return ADDED + (n + 1);
    }

    public ExportEdits add(Row r) {
        List<Row> a = new ArrayList<>(added);
        a.add(r);
        return new ExportEdits(cells, dropped, a, order, hidden, captions, allowed, looks);
    }

    public ExportEdits addAll(String sheet, List<String> ids) {
        List<Row> a = new ArrayList<>(added);
        ids.forEach(i -> a.add(new Row(i, sheet)));
        return ids.isEmpty() ? this : new ExportEdits(cells, dropped, a, order, hidden, captions, allowed, looks);
    }

    public ExportEdits order(String sheet, List<String> rows) {
        Map<String, List<String>> o = new LinkedHashMap<>(order);
        if (rows == null || rows.isEmpty()) {
            o.remove(sheet);
        } else {
            o.put(sheet, List.copyOf(rows));
        }
        return new ExportEdits(cells, dropped, added, o, hidden, captions, allowed, looks);
    }

    public ExportEdits picture(String question, String name, boolean shown) {
        Set<String> h = new LinkedHashSet<>(hidden);
        if (shown) {
            h.remove(question + "/" + name);
        } else {
            h.add(question + "/" + name);
        }
        return new ExportEdits(cells, dropped, added, order, h, captions, allowed, looks);
    }

    /** "" = the one it has in the project. */
    public ExportEdits caption(String question, String name, String words) {
        Map<String, String> c = new LinkedHashMap<>(captions);
        if (Text.blank(words)) {
            c.remove(question + "/" + name);
        } else {
            c.put(question + "/" + name, words.strip());
        }
        return new ExportEdits(cells, dropped, added, order, hidden, c, allowed, looks);
    }

    public ExportEdits allow(Collection<String> secrets, boolean yes) {
        Set<String> a = new LinkedHashSet<>(allowed);
        if (yes) {
            a.addAll(secrets);
        } else {
            a.removeAll(secrets);
        }
        return new ExportEdits(cells, dropped, added, order, hidden, captions, a, looks);
    }

    /** The order the user gave, with the rows that came since then behind the one they follow. */
    static <T> List<T> arranged(List<T> rows, java.util.function.Function<T, String> key, List<String> order) {
        if (order == null || order.isEmpty()) {
            return rows;
        }
        Map<String, List<T>> behind = new LinkedHashMap<>();
        Set<String> named = new LinkedHashSet<>(order);
        List<T> first = new ArrayList<>();
        List<T> now = first;
        Map<String, T> at = new LinkedHashMap<>();
        for (T r : rows) {
            String k = key.apply(r);
            if (named.contains(k) && !at.containsKey(k)) {
                at.put(k, r);
                now = behind.computeIfAbsent(k, x -> new ArrayList<>());
            } else {
                now.add(r);
            }
        }
        List<T> out = new ArrayList<>(first);
        for (String k : named) {
            if (at.containsKey(k)) {
                out.add(at.get(k));
                out.addAll(behind.get(k));
            }
        }
        return out;
    }

    /** The same with the rows that are left out in it: those that stay are where they are in the file, whatever is left out. */
    static <T> List<T> arranged(List<T> rows, java.util.function.Function<T, String> key, List<String> order, Set<String> without) {
        List<T> out = new ArrayList<>(arranged(rows.stream().filter(r -> !without.contains(key.apply(r))).toList(), key, order));
        if (out.size() == rows.size()) {
            return out;
        }
        List<String> named = order == null ? List.of() : List.copyOf(new LinkedHashSet<>(order));
        List<String> at = new ArrayList<>(out.stream().map(key).toList());
        Map<String, T> gone = new LinkedHashMap<>();
        rows.stream().filter(r -> without.contains(key.apply(r))).forEach(r -> gone.putIfAbsent(key.apply(r), r));
        for (int i = 0; i < named.size(); i++) {
            T r = gone.get(named.get(i));
            if (r != null) {
                int to = named.subList(i + 1, named.size()).stream().mapToInt(at::indexOf).filter(x -> x >= 0).findFirst().orElse(out.size());
                out.add(to, r);
                at.add(to, named.get(i));
            }
        }
        String before = null;
        for (T r : rows) {
            String k = key.apply(r);
            if (gone.get(k) == r && !named.contains(k)) {
                int to = before == null ? 0 : at.indexOf(before) + 1;
                out.add(to, r);
                at.add(to, k);
            }
            before = k;
        }
        return out;
    }

    // ------------------------------------------------------------------ kept
    /** So many things were changed by hand. */
    public int count() {
        return cells.size() + dropped.size() + added.size() + order.size() + hidden.size() + captions.size() + looks.size();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        Map<String, Object> c = new LinkedHashMap<>();
        cells.forEach((k, v) -> c.put(k, List.of(v.was(), v.now())));
        m.put("cells", c);
        m.put("dropped", new ArrayList<>(dropped));
        m.put("added", added.stream().map(r -> List.of(r.id(), r.sheet())).toList());
        m.put("order", order);
        m.put("hidden", new ArrayList<>(hidden));
        m.put("captions", captions);
        m.put("allowed", new ArrayList<>(allowed));
        if (!looks.isEmpty()) {
            Map<String, Object> l = new LinkedHashMap<>();
            looks.forEach((k, v) -> l.put(k, List.of(v.tone() == null ? "" : v.tone().name(), said(v.bold()), said(v.wrap()))));
            m.put("looks", l);
        }
        return m;
    }

    private static String said(Boolean b) {
        return b == null ? "" : b ? "1" : "0";
    }

    private static Boolean heard(Object o) {
        return "1".equals(o) ? Boolean.TRUE : "0".equals(o) ? Boolean.FALSE : null;
    }

    public static ExportEdits fromMap(Map<String, Object> m) {
        Map<String, Cell> cells = new LinkedHashMap<>();
        Json.obj(m, "cells").forEach((k, v) -> {
            if (v instanceof List<?> l && l.size() == 2) {
                cells.put(k, new Cell(String.valueOf(l.get(0)), String.valueOf(l.get(1))));
            }
        });
        List<Row> added = new ArrayList<>();
        for (Object o : Json.list(m, "added")) {
            if (o instanceof List<?> l && l.size() == 2) {
                added.add(new Row(String.valueOf(l.get(0)), String.valueOf(l.get(1))));
            }
        }
        Map<String, List<String>> order = new LinkedHashMap<>();
        Json.obj(m, "order").forEach((k, v) -> {
            if (v instanceof List<?> l) {
                order.put(k, l.stream().map(String::valueOf).toList());
            }
        });
        Map<String, Xlsx.Look> looks = new LinkedHashMap<>();
        Json.obj(m, "looks").forEach((k, v) -> {
            if (v instanceof List<?> l && l.size() == 3) {
                Xlsx.CellTone tone = java.util.Arrays.stream(Xlsx.CellTone.values()).filter(t -> t.name().equals(l.get(0))).findFirst().orElse(null);
                Xlsx.Look look = new Xlsx.Look(tone, heard(l.get(1)), heard(l.get(2)));
                if (!look.none()) {
                    looks.put(k, look);
                }
            }
        });
        Map<String, String> captions = new LinkedHashMap<>();
        Json.obj(m, "captions").forEach((k, v) -> captions.put(k, String.valueOf(v)));
        return new ExportEdits(cells, words(m, "dropped"), added, order, words(m, "hidden"), captions, words(m, "allowed"), looks);
    }

    private static Set<String> words(Map<String, Object> m, String key) {
        Set<String> s = new LinkedHashSet<>();
        Json.list(m, key).forEach(o -> s.add(String.valueOf(o)));
        return s;
    }
}
