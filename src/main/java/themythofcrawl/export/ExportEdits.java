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

/**
 * V_16.18: what the user changed by hand in one file: words of a cell, rows left out, rows added, their order, pictures left out. The project
 * itself is not touched. Kept by the code of the row, so that the next file has the same changes even when the rows have moved. A row that is left
 * out in one sheet is in no sheet of the file. Never changed, every change is a new one.
 *
 * @param cells   {@link #at} of the row and the column
 * @param order   sheet to the codes of its rows; a row that is not named stays behind the one it stood behind
 * @param hidden  "code of the question/name of the picture"
 * @param allowed what looked like a secret and was looked at (see {@link SecretScan})
 */
public record ExportEdits(Map<String, Cell> cells, Set<String> dropped, List<Row> added, Map<String, List<String>> order, Set<String> hidden, Map<String, String> captions,
                          Set<String> allowed) {
    public static final ExportEdits NONE = new ExportEdits(Map.of(), Set.of(), List.of(), Map.of(), Set.of(), Map.of(), Set.of());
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
    }

    public static String at(String row, String col) {
        return row + "\t" + col;
    }

    public boolean none() {
        return equals(NONE);
    }

    public Cell cell(String row, String col) {
        return cells.get(at(row, col));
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
        return new ExportEdits(m, dropped, added, order, hidden, captions, allowed);
    }

    /** @param at see {@link #at} */
    public ExportEdits without(Collection<String> at) {
        Map<String, Cell> m = new LinkedHashMap<>(cells);
        m.keySet().removeAll(new LinkedHashSet<>(at));
        return new ExportEdits(m, dropped, added, order, hidden, captions, allowed);
    }

    public ExportEdits without(String row, String col) {
        Map<String, Cell> m = new LinkedHashMap<>(cells);
        m.remove(at(row, col));
        return new ExportEdits(m, dropped, added, order, hidden, captions, allowed);
    }

    /** A row that was added is gone for good, any other one can come back. */
    public ExportEdits drop(Collection<String> rows) {
        Set<String> mine = addedIds(), d = new LinkedHashSet<>(dropped);
        List<Row> a = new ArrayList<>(added);
        Map<String, Cell> m = new LinkedHashMap<>(cells);
        for (String r : rows) {
            if (mine.contains(r)) {
                a.removeIf(x -> x.id().equals(r));
                m.keySet().removeIf(k -> k.startsWith(r + "\t"));
            } else {
                d.add(r);
            }
        }
        return new ExportEdits(m, d, a, order, hidden, captions, allowed);
    }

    public ExportEdits back(Collection<String> rows) {
        Set<String> d = new LinkedHashSet<>(dropped);
        d.removeAll(rows);
        return new ExportEdits(cells, d, added, order, hidden, captions, allowed);
    }

    /** What was said about the rows of one round is over with that round; the words that were changed are kept. */
    public ExportEdits nextRound() {
        Set<String> mine = addedIds();
        Map<String, Cell> m = new LinkedHashMap<>(cells);
        m.keySet().removeIf(k -> mine.contains(k.substring(0, k.indexOf('\t'))));
        return new ExportEdits(m, Set.of(), List.of(), Map.of(), hidden, captions, allowed);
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
        return new ExportEdits(cells, dropped, a, order, hidden, captions, allowed);
    }

    public ExportEdits order(String sheet, List<String> rows) {
        Map<String, List<String>> o = new LinkedHashMap<>(order);
        if (rows == null || rows.isEmpty()) {
            o.remove(sheet);
        } else {
            o.put(sheet, List.copyOf(rows));
        }
        return new ExportEdits(cells, dropped, added, o, hidden, captions, allowed);
    }

    public ExportEdits picture(String question, String name, boolean shown) {
        Set<String> h = new LinkedHashSet<>(hidden);
        if (shown) {
            h.remove(question + "/" + name);
        } else {
            h.add(question + "/" + name);
        }
        return new ExportEdits(cells, dropped, added, order, h, captions, allowed);
    }

    /** "" = the one it has in the project. */
    public ExportEdits caption(String question, String name, String words) {
        Map<String, String> c = new LinkedHashMap<>(captions);
        if (Text.blank(words)) {
            c.remove(question + "/" + name);
        } else {
            c.put(question + "/" + name, words.strip());
        }
        return new ExportEdits(cells, dropped, added, order, hidden, c, allowed);
    }

    public ExportEdits allow(Collection<String> secrets, boolean yes) {
        Set<String> a = new LinkedHashSet<>(allowed);
        if (yes) {
            a.addAll(secrets);
        } else {
            a.removeAll(secrets);
        }
        return new ExportEdits(cells, dropped, added, order, hidden, captions, a);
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
        return m;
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
        Map<String, String> captions = new LinkedHashMap<>();
        Json.obj(m, "captions").forEach((k, v) -> captions.put(k, String.valueOf(v)));
        return new ExportEdits(cells, words(m, "dropped"), added, order, words(m, "hidden"), captions, words(m, "allowed"));
    }

    private static Set<String> words(Map<String, Object> m, String key) {
        Set<String> s = new LinkedHashSet<>();
        Json.list(m, key).forEach(o -> s.add(String.valueOf(o)));
        return s;
    }
}
