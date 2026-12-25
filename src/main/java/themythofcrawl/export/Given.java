package themythofcrawl.export;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.project.SheetDef;

/**
 * V_16.20: a sheet of what JCrawl has open on this computer: the APIs of the account, the findings, a round of the server, the push list... The
 * project has no record of it, so it is given to the file when that is made.
 *
 * @param cols  what each column is, see {@link themythofcrawl.project.Columns}; empty = blocks, not a table
 * @param heads the heading of each, "" = the usual one in the language of the file
 * @param rows  what JCrawl itself says is in Vietnamese; it is put into the language of the file there
 * @param keys  by what each row is known when something is changed in it, "" = by what it says. Not in the file
 */
public record Given(List<String> cols, List<String> heads, List<List<Object>> rows, int[] widths, List<String> keys) {
    /** Where the sheets come from. Asked in the background, more than once for the same; the answer stays the same. */
    public interface Source {
        Source NONE = (t, words) -> null;

        /**
         * Null = there is nothing for it, the file goes without that sheet.
         *
         * @param words the language of the file, for a source that can say things in it itself
         */
        Given of(SheetDef.Type t, Labels words);

        /** The round of the server its numbers are of, "" = none. */
        default String round() {
            return "";
        }

        /** V_16.20: the day the report of a day is about, null = there is no such report. */
        default DaySheets.About day() {
            return null;
        }

        /** Why there is nothing, "" = there is. */
        default String why(SheetDef.Type t) {
            return "";
        }
    }

    /**
     * A number that Excel counts itself in another sheet of the same file, so that it follows what is changed there; where that sheet or the column
     * is not in the file it is just the number.
     *
     * @param tests column, what is to be there, column, ...: "&gt;=200", a word, "" = nothing, {@link #ANY} = something
     */
    public record Count(SheetDef.Type in, List<String> tests, int now) {
        public static final String ANY = "*";
    }

    /** Sentences of JCrawl in a column where otherwise somebody else's words stand. */
    public record Say(List<String> parts) {
        public Say(String text) {
            this(List.of(text));
        }
    }

    public Given {
        cols = List.copyOf(cols);
        heads = heads.isEmpty() ? cols.stream().map(c -> "").toList() : List.copyOf(heads);
        keys = keys.isEmpty() ? rows.stream().map(r -> "").toList() : List.copyOf(keys);
        if (keys.size() != rows.size() || !cols.isEmpty() && (heads.size() != cols.size() || widths.length != cols.size())) {
            throw new IllegalArgumentException(cols + " with " + heads.size() + " headings, " + widths.length + " widths, " + rows.size() + " rows, " + keys.size() + " keys");
        }
    }

    /** Collects rows with their keys; no two rows have the same. */
    public static final class Rows {
        private final List<List<Object>> rows = new ArrayList<>();
        private final List<String> keys = new ArrayList<>();
        private final java.util.Map<String, Integer> often = new java.util.HashMap<>();

        /** The cells may hold null. */
        public void add(String key, Object... cells) {
            row(key, java.util.Arrays.asList(cells));
        }

        public void row(String key, List<Object> cells) {
            rows.add(cells);
            int n = key.isEmpty() ? 1 : often.merge(key, 1, Integer::sum);
            keys.add(n == 1 ? key : key + "#" + n);
        }

        public boolean isEmpty() {
            return rows.isEmpty();
        }

        public int size() {
            return rows.size();
        }

        public Given of(List<String> cols, int... widths) {
            return new Given(cols, List.of(), rows, widths, keys);
        }

        public Given of(List<String> cols, List<String> heads, int[] widths) {
            return new Given(cols, heads, rows, widths, keys);
        }
    }

    /** What a cell says goes through {@code f}, its look stays. */
    static Object said(Object cell, UnaryOperator<String> f) {
        return switch (cell) {
            case String s -> f.apply(s);
            case Say s -> String.join(". ", s.parts.stream().map(f).toList());
            case Xlsx.StyledCell s -> new Xlsx.StyledCell(said(s.value(), f), s.tone(), s.look());
            case Count c -> {
                List<String> t = new ArrayList<>(c.tests);
                for (int i = 1; i < t.size(); i += 2) {
                    t.set(i, f.apply(t.get(i)));
                }
                yield new Count(c.in, t, c.now);
            }
            case null, default -> cell;
        };
    }
}
