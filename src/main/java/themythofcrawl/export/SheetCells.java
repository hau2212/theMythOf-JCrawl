package themythofcrawl.export;

import java.util.List;

import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectWorkbook.Table;

/**
 * V_16.19: what the cells of a sheet say with the changes of now, and how a change of one is written down. The review in Burp and the table on the
 * web both ask here, so that the same cell is the same in both.
 *
 * @param look  null = nothing can be changed in the sheet
 * @param words the language it was made in
 * @param edits the changes of now, which can be newer than the table
 */
public record SheetCells(Table table, ExportRunner.Look look, Labels words, ExportEdits edits) {
    /** What it is in the design: all accounts are one there, all pictures too. */
    public static String group(String col) {
        return col.startsWith(Columns.ACC_PREFIX) ? Columns.ACCOUNTS : col.startsWith(Columns.Q_IMG) ? Columns.Q_IMAGES : col;
    }

    /** Something can be changed in it. */
    public boolean open() {
        return look != null && !table.cols().isEmpty();
    }

    public String key(int row) {
        return look == null || row < 0 || row >= look.keys().size() ? "" : look.keys().get(row);
    }

    /** The name of the column in {@link ExportEdits}. */
    public String in(String col) {
        return ExportRunner.in(words, col);
    }

    public boolean gone(String key) {
        return !key.isEmpty() && (edits.dropped().contains(key) || key.startsWith(ExportEdits.ADDED) && edits.added().stream().noneMatch(a -> a.id().equals(key)));
    }

    /** What the user wrote there, null = nothing. */
    public ExportEdits.Cell changed(String key, String col) {
        ExportEdits.Cell c = edits.cell(key, in(col));
        return c == null && key.startsWith(ExportEdits.ADDED) ? edits.cell(key, col) : c;
    }

    private String raw(int row, int c) {
        List<Object> l = table.rows().get(row);
        return c < l.size() ? ExportRunner.text(l.get(c)) : "";
    }

    /** What the file will say there; what was typed a moment ago is there before the file is worked out again. */
    public String says(int row, int c) {
        if (!open()) {
            return raw(row, c);
        }
        String k = key(row), col = table.cols().get(c);
        if (k.isEmpty() || !ExportRunner.canChange(col)) {
            return raw(row, c);
        }
        ExportEdits.Cell e = changed(k, col);
        return e != null ? e.now() : look.before().getOrDefault(ExportEdits.at(k, in(col)), raw(row, c));
    }

    /** What the project says there. */
    public String was(int row, int c) {
        String k = key(row), col = table.cols().get(c);
        return k.startsWith(ExportEdits.ADDED) ? "" : look.before().getOrDefault(ExportEdits.at(k, in(col)), raw(row, c));
    }

    public boolean canType(int row, int c) {
        String k = key(row);
        return open() && !k.isEmpty() && !gone(k) && ExportRunner.canChange(table.cols().get(c));
    }

    public ExportEdits.Change change(int row, int c, String now) {
        return new ExportEdits.Change(key(row), in(table.cols().get(c)), was(row, c), now);
    }

    /** Where the changes of a cell are kept: a row the user wrote has them in the language it was written in too. */
    public List<String> at(int row, int c) {
        String k = key(row), col = table.cols().get(c);
        return k.startsWith(ExportEdits.ADDED) && !in(col).equals(col) ? List.of(ExportEdits.at(k, in(col)), ExportEdits.at(k, col)) : List.of(ExportEdits.at(k, in(col)));
    }
}
