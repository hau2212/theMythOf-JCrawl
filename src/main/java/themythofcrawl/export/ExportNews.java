package themythofcrawl.export;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.Xlsx.CellTone;
import themythofcrawl.excel.Xlsx.StyledCell;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.ProjectWorkbook.Table;
import themythofcrawl.project.SheetDef;

/**
 * V_16.20 (Q2): one file beside the last one of the same design. A row is the same row by its code, whatever its number is now; a column is
 * the same one by what it is, whatever it is called. What changes by itself, a time or a running number, is no news.
 */
public final class ExportNews {
    private static final String ROW = "Dòng mới", CELL = "Ô đổi", GONE = "Không còn", SHEET = "Sheet mới";

    /** Something that is new. {@code col} "" = the whole row, {@code row} -1 = it is not there any more. */
    private record Line(String key, CellTone tone, String what, String title, int row, String heading, int at, String col, String before, String after) {
    }

    private final LastExports.Past past;
    private final long since;
    private final List<Long> all;
    /** The other codes a row can have had: it was not a row of the Excel list yet. */
    private final Function<String, List<String>> once;
    /** What is new in a table, by its name in the file. */
    private final Map<String, List<Line>> lines = new LinkedHashMap<>();
    private int fresh, changed, gone, sheets;

    ExportNews(LastExports.Past past, long since, List<Long> all, Function<String, List<String>> once) {
        this.past = past;
        this.since = since;
        this.all = all;
        this.once = once;
    }

    /** What is new is a list by itself there, or it is about the file. */
    static boolean compared(SheetDef.Type t) {
        return switch (t) {
            case LOG, HITS, PLACE_LOG, R_HISTORY, R_CHANGES, NEWS, CONTENTS -> false;
            default -> t.group != SheetDef.Type.Group.DAY && !Columns.of(t).isEmpty();
        };
    }

    /** They say something else because an account has another result, and that is told already. */
    private static final Set<String> FOLLOWS = Set.of(Columns.REACHED, Columns.TESTER, Columns.WHO);

    /** The sheet shows rows of another one of the file once more: what is new in them is said there. */
    private static boolean again(SheetDef.Type t, Set<SheetDef.Type> in) {
        return switch (t) {
            case ACCOUNT -> in.contains(SheetDef.Type.SUMMARY);
            case DIFF, ONLY, FILTER, BAC -> in.contains(SheetDef.Type.SUMMARY) || in.contains(SheetDef.Type.ACCOUNT);
            default -> false;
        };
    }

    /**
     * The table with what is new in it coloured.
     *
     * @param only the file is about some questions only: the others are not gone
     */
    Table look(String of, Table t, List<String> keys, boolean only) {
        if (past == null) {
            return t;
        }
        LastExports.Sheet was = past.sheets().get(of);
        List<Line> l = new ArrayList<>();
        lines.put(t.name(), l);
        if (was == null) {
            l.add(new Line("sheet " + of, CellTone.FRESH, SHEET, "", 0, "", 0, "", "", ""));
            return t;
        }
        List<Integer> seen = LastExports.cols(t), then = new ArrayList<>();
        for (int c : seen) {
            then.add(Columns.passing(t.cols().get(c)) ? -1 : was.cols().indexOf(t.cols().get(c)));
        }
        List<String> cols = seen.stream().map(c -> t.cols().get(c)).toList(), titles = new ArrayList<>();
        for (List<Object> row : t.rows()) {
            titles.add(LastExports.title(cols, says(row, seen)));
        }
        Map<String, Integer> often = LastExports.often(titles);
        Set<String> there = new HashSet<>();
        Before before = new Before(was.rows().keySet(), new HashSet<>(keys), once);
        List<List<Object>> rows = new ArrayList<>(t.rows().size());
        for (int r = 0; r < t.rows().size(); r++) {
            List<Object> row = t.rows().get(r);
            String k = keys.get(r);
            List<String> olds = before.of(k);
            String title = titles.get(r), host = often.get(title) > 1 ? LastExports.host(cols, says(row, seen)) : "";
            title = host.isEmpty() ? title : title + " (" + host + ")";
            if (olds.isEmpty()) {
                List<Object> now = new ArrayList<>(row);
                for (int c : seen) {
                    if (c < now.size()) {
                        now.set(c, Xlsx.marked(now.get(c), CellTone.FRESH));
                    }
                }
                rows.add(now);
                l.add(new Line(k, CellTone.FRESH, ROW, title, r, "", seen.isEmpty() ? 0 : seen.get(0), "", "", ""));
                continue;
            }
            there.addAll(olds);
            List<String> said = was.rows().get(olds.get(0));
            List<Object> now = row;
            for (int i = 0; i < seen.size(); i++) {
                int c = seen.get(i), p = then.get(i);
                if (p < 0 || c >= row.size()) {
                    continue;
                }
                String said1 = p < said.size() ? said.get(p) : "", after = ExportRunner.text(row.get(c));
                if (!said1.strip().equals(after.strip())) {
                    now = now == row ? new ArrayList<>(row) : now;
                    now.set(c, Xlsx.marked(row.get(c), CellTone.CHANGED));
                    l.add(new Line(k, CellTone.CHANGED, CELL, title, r, t.header().get(c), c, t.cols().get(c), said1, after));
                }
            }
            rows.add(now);
        }
        if (!only) {
            was.rows().forEach((k, cells) -> {
                if (!there.contains(k)) {
                    l.add(new Line(k, CellTone.OOS_GRAY, GONE, LastExports.title(was.cols(), cells), -1, "", 0, "", "", ""));
                }
            });
        }
        return new Table(t.name(), t.type(), t.header(), rows, t.widths(), t.hidden(), t.pictures(), t.chart(), t.headerRow(), t.heights(), t.editable(), t.cols(), t.locked(), t.choices(), t.frozen());
    }

    /** Which rows of before a row is. */
    static final class Before {
        private final Set<String> was;
        private final Set<String> now;
        private final Function<String, List<String>> once;
        /** The APIs that are not there under the same path any more, by all of their code that has no name in it. */
        private Map<String, List<String>> gone;

        /** @param once the codes a row had before the Excel list was loaded */
        Before(Set<String> was, Set<String> now, Function<String, List<String>> once) {
            this.was = was;
            this.now = now;
            this.once = once;
        }

        List<String> of(String key) {
            if (was.contains(key)) {
                return List.of(key);
            }
            List<String> l = new ArrayList<>(once.apply(key));
            List<String> known = l.stream().filter(was::contains).toList();
            if (!known.isEmpty()) {
                return known;
            }
            l.add(key);
            // "/carts/7" and "/carts/8" are "/carts/{id}" since JCrawl has seen both
            return l.stream().filter(k -> k.contains("{")).flatMap(k -> covered(k).stream()).distinct().toList();
        }

        private List<String> covered(String key) {
            if (gone == null) {
                gone = new HashMap<>();
                was.stream().filter(k -> !now.contains(k) && k.startsWith("K:")).forEach(k -> gone.computeIfAbsent(like(k), x -> new ArrayList<>()).add(k));
            }
            String[] is = key.split("/", -1);
            return gone.getOrDefault(like(key), List.of()).stream().filter(k -> {
                String[] old = k.split("/", -1);
                for (int i = 0; i < is.length; i++) {
                    if (!is[i].equals(old[i]) && !is[i].matches("\\{[^{}]*}")) {
                        return false;
                    }
                }
                return true;
            }).toList();
        }

        private static String like(String key) {
            int path = key.indexOf('/');
            return path < 0 ? key : key.substring(0, path) + key.chars().filter(c -> c == '/').count();
        }
    }

    private static List<String> says(List<Object> row, List<Integer> cols) {
        return cols.stream().map(c -> c < row.size() ? ExportRunner.text(row.get(c)) : "").toList();
    }

    /**
     * The sheet "Có gì mới", each thing once although it stands in more than one sheet.
     *
     * @param tables those of the file in their order
     */
    Given given(List<Table> tables, Labels words) {
        if (past == null) {
            return null;
        }
        Set<SheetDef.Type> in = tables.stream().map(Table::type).collect(java.util.stream.Collectors.toSet());
        Given.Rows rows = new Given.Rows();
        Set<String> said = new LinkedHashSet<>();
        fresh = changed = gone = sheets = 0;
        Set<String> result = new HashSet<>();                     // of these rows an account has another result
        lines.values().forEach(l -> l.stream().filter(n -> n.col.startsWith(Columns.ACC_PREFIX)).forEach(n -> result.add(n.key)));
        for (Table t : tables) {
            boolean api = t.cols().contains(Columns.KEY);
            for (Line n : lines.getOrDefault(t.name(), List.of())) {
                if (FOLLOWS.contains(n.col) && result.contains(n.key) || again(t.type(), in) && n.tone != CellTone.CHANGED || api && !said.add(n.key + "\t" + n.what + "\t" + n.col + "\t" + n.before + "\t" + n.after)) {
                    continue;
                }
                fresh += n.what.equals(ROW) ? 1 : 0;
                changed += n.what.equals(CELL) ? 1 : 0;
                gone += n.what.equals(GONE) ? 1 : 0;
                sheets += n.what.equals(SHEET) ? 1 : 0;
                Object where = n.row < 0 ? t.name() : new Xlsx.Link(t.name(), ProjectWorkbook.q(t.name()) + "!" + ExportRunner.col(n.at) + (n.what.equals(SHEET) ? 1 : n.row + 2));
                rows.add("new:" + t.type() + "/" + n.key + "/" + n.col, where, StyledCell.of(n.what, n.tone), StyledCell.of(n.title, CellTone.WRAP), n.heading, StyledCell.of(n.before, CellTone.WRAP),
                        StyledCell.of(n.after, CellTone.WRAP));
            }
        }
        if (rows.isEmpty()) {
            rows.add("new:", "", "Không có gì đổi", "", "", "", "");
        }
        return rows.of(Columns.of(SheetDef.Type.NEWS), List.of("", "", "", "", words.t("news.before", LastExports.day(since)), ""), new int[] {24, 16, 60, 24, 40, 40});
    }

    /**
     * How much is new.
     *
     * @param on    the file shows it; without that nothing is counted
     * @param since when the file it is compared with was made, 0 = there was none
     * @param all   the files there are to compare with, the last one first
     */
    public record Sum(boolean on, long since, int fresh, int changed, int gone, int sheets, List<Long> all) {
        public boolean nothing() {
            return fresh + changed + gone + sheets == 0;
        }
    }

    Sum sum() {
        return new Sum(true, past == null ? 0 : since, fresh, changed, gone, sheets, all);
    }

    /** {@link ExportEdits#at} to what the cell said, for those that say something else now. */
    Map<String, String> were(String table) {
        Map<String, String> m = new HashMap<>();
        lines.getOrDefault(table, List.of()).stream().filter(l -> l.what.equals(CELL)).forEach(l -> m.put(ExportEdits.at(l.key, l.col), l.before));
        return m;
    }
}
