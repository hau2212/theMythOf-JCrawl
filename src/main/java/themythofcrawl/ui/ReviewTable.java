package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EventObject;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.swing.AbstractAction;
import javax.swing.AbstractCellEditor;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.core.Text;
import themythofcrawl.core.Tsv;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.SheetCells;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Columns;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.SheetDef;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.18: one sheet of a file before it is written. What is typed here changes the file and nothing else: cells, rows that stay out, rows that are
 * added, the order of rows and columns, the width of columns. It works as people know it from Excel: typing starts a cell, Enter goes down, Tab to
 * the right, whole ranges are copied and pasted. EDT.
 */
final class ReviewTable {
    interface Does {
        /** @param col what the column is, as in the design */
        void columnMenu(String col, Component on, Point at);

        void rename(String col);

        void cellMenu(Component on, Point at);

        void pictures(String question);

        /** What came of it, for the line below the table. */
        void said(String text);
    }

    /** Which rows are shown. */
    enum Show {
        ALL("Tất cả dòng"), EDITED("Dòng đã sửa"), ADDED("Dòng bạn thêm"), DROPPED("Dòng đã bỏ"), ASKED("Dòng cần xem lại"), NEWS("Dòng mới hoặc có ô đổi");

        final String label;

        Show(String label) {
            this.label = label;
        }
    }

    /** One cell that stands in the project under this code. */
    record Spot(String row, String col) {
    }

    private static final int PAD = 8, TALL = 5, MANY = 1500, AT_ONCE = 50_000;

    final Grid table = new Grid();
    final JScrollPane pane = MainPanel.scroll(table);
    private final ExportDesk desk;
    private final Does does;
    private final Thumbs thumbs;
    private ExportDesk.Seen seen;
    /** The columns that are shown, as they stand in the sheet. */
    private int[] at = {};
    /** The rows that are shown. */
    private int[] rows = {};
    private boolean tall, ticks;
    /** Came while a cell was typed in. */
    private ExportDesk.Seen waits;
    private String[] search = {};
    private Show show = Show.ALL;
    private final Map<String, ProjectData.QaRef> asked = new HashMap<>();
    private ProjectData askedOf;
    private Set<Spot> odd = Set.of(), secret = Set.of();
    private Set<String> touched = Set.of();
    private Object marksOf;

    /** @param does null = only to look at */
    ReviewTable(MainPanel ui, ExportDesk desk, Does does) {
        this.desk = desk;
        this.does = does;
        Theme t = Theme.current();
        thumbs = new Thumbs(ui, 2 * t.scaled(THUMB_W), 2 * t.scaled(THUMB_H), table::repaint);
        Ui.style(table);
        table.setAutoCreateColumnsFromModel(false);
        table.setShowHorizontalLines(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setRowHeight(t.scaled(30));
        table.setExtensionHeaderRenderer(new Head());
        table.setDefaultRenderer(Object.class, new Cell());
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.getAccessibleContext().setAccessibleName(does == null ? "Xem trước file" : "Nội dung file");
        table.getTableHeader().setReorderingAllowed(does != null);
        pane.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                stretch();
                if (tall && table.getColumnCount() > 0 && table.getAutoResizeMode() != JTable.AUTO_RESIZE_OFF && !table.isEditing()) {
                    heights();
                }
            }
        });
        if (does == null) {
            table.setRowSelectionAllowed(true);
            table.setColumnSelectionAllowed(false);
            Ui.key(table, "ENTER", () -> { });
        } else {
            table.setCellSelectionEnabled(true);
            table.setDefaultEditor(Object.class, new Editor());
            table.setSurrendersFocusOnKeystroke(true);
            table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
            keys();
            mouse();
        }
        Ui.key(table, "ctrl C", this::copy);
    }

    // ------------------------------------------------------------------ what is shown
    void look(ExportDesk.Seen now) {
        if (table.isEditing()) {
            waits = now;
            return;
        }
        waits = null;
        marks();
        if (now == seen) {
            table.repaint();
            table.getTableHeader().repaint();
            if (show != Show.ALL) {
                fill(place());
            }
            return;
        }
        ExportDesk.Seen was = seen;
        Place place = place();                                   // by name, from the rows that are still on the screen: they may be others in a moment
        seen = now;
        questions();
        boolean same = was != null && now != null && was.tab().same(now.tab()) && was.table().cols().equals(now.table().cols()) && was.table().header().equals(now.table().header())
                && java.util.Arrays.equals(was.table().widths(), now.table().widths()) && was.table().hidden().equals(now.table().hidden());
        if (!same) {
            columns(was == null || now == null || !was.tab().same(now.tab()));
        }
        fill(was != null && now != null && was.tab().same(now.tab()) ? place : null);
    }

    /** What the user has picked, by the names of rows and columns. */
    private record Place(Set<String> rows, String lead, Set<String> cols, String leadCol) {
    }

    private Place place() {
        Set<String> r = new HashSet<>(), c = new HashSet<>();
        for (int x : table.getSelectedRows()) {
            r.add(key(x));
        }
        for (int x : table.getSelectedColumns()) {
            c.add(col(x));
        }
        return new Place(r, key(table.getSelectionModel().getLeadSelectionIndex()), c, col(table.getColumnModel().getSelectionModel().getLeadSelectionIndex()));
    }

    private void questions() {
        if (desk.data() != askedOf) {
            askedOf = desk.data();
            asked.clear();
            if (askedOf != null) {
                askedOf.allQa().forEach(q -> asked.putIfAbsent(q.item().id(), q));
            }
        }
    }

    /** Cells where something is to be decided. */
    private void marks() {
        ExportRunner.Made m = desk.made();
        if (m == null || m == marksOf) {
            return;
        }
        marksOf = m;
        odd = new HashSet<>();
        m.stale().forEach(s -> odd.add(new Spot(s.row(), s.col())));
        secret = new HashSet<>();
        m.secrets().forEach(s -> secret.add(new Spot(s.row(), s.col())));
    }

    private boolean blocks() {
        return seen == null || seen.table().cols().isEmpty();
    }

    /** Something can be changed in this sheet. */
    boolean open() {
        return does != null && seen != null && seen.look() != null && !blocks();
    }

    private void columns(boolean anew) {
        List<Integer> l = new ArrayList<>();
        ticks = open();
        if (seen != null) {
            ProjectWorkbook.Table t = seen.table();
            int n = blocks() ? t.rows().stream().mapToInt(List::size).max().orElse(0) : t.cols().size();
            for (int i = 0; i < n; i++) {
                if (!t.hidden().contains(i)) {
                    l.add(i);
                }
            }
        }
        at = l.stream().mapToInt(Integer::intValue).toArray();
        SheetDef.Type type = seen == null ? null : seen.table().type();
        tall = type == SheetDef.Type.QA || type == SheetDef.Type.INFO;
        Rectangle seenPart = table.getVisibleRect();
        table.model.fireTableStructureChanged();
        table.createDefaultColumnsFromModel();
        Theme t = Theme.current();
        for (int c = 0; c < table.getColumnCount(); c++) {
            var col = table.getColumnModel().getColumn(c);
            if (c < first()) {
                col.setMinWidth(t.scaled(36));
                col.setMaxWidth(t.scaled(36));
                col.setResizable(false);
            } else {
                int w = at[c - first()] < seen.table().widths().length ? seen.table().widths()[at[c - first()]] : 12;
                col.setMinWidth(t.scaled(30));
                col.setPreferredWidth(Math.max(px(w), needs(c)));
            }
        }
        stretch();
        if (!anew) {
            table.scrollRectToVisible(seenPart);
        }
    }

    /** Until the user has chosen a width, a column is wide enough for its heading, and for the longest method it shows. */
    private int needs(int c) {
        String id = col(c);
        ExportSpec.Sheet s = desk.spec().sheet(seen.tab().sheet());
        if (id.isEmpty() || s == null || s.col(group(id)) != null && s.col(group(id)).width() > 0) {
            return 0;
        }
        Theme t = Theme.current();
        int most = table.getFontMetrics(t.boldFont).stringWidth(table.model.getColumnName(c)) + 2 * PAD + 6;
        if (id.equals(Columns.METHOD)) {
            FontMetrics fm = table.getFontMetrics(t.smallBoldFont);
            Set<String> met = new LinkedHashSet<>();
            seen.table().rows().forEach(l -> met.add(at[c - first()] < l.size() ? ExportRunner.text(l.get(at[c - first()])) : ""));
            for (String m : met) {
                most = Math.max(most, Math.min(fm.stringWidth(m), t.scaled(120)) + 12 + 2 * PAD);
            }
        }
        return most;
    }

    /** A width in Excel is so many digits of the usual font. */
    private static int px(int width) {
        return Theme.current().scaled(Math.max(4, width) * 7 + 5);
    }

    private int first() {
        return ticks ? 1 : 0;
    }

    /** What this column has once the table is laid out: it has the width of before while it is being filled. */
    private int wide(int c) {
        int w = table.getColumnModel().getColumn(c).getPreferredWidth();
        if (c == table.getColumnCount() - 1 && table.getAutoResizeMode() != JTable.AUTO_RESIZE_OFF) {
            int all = 0;
            for (int i = 0; i < c; i++) {
                all += table.getColumnModel().getColumn(i).getPreferredWidth();
            }
            w = Math.max(w, pane.getViewport().getWidth() - all);
        }
        return w;
    }

    /** The last column takes what is left; when there is more than fits it is scrolled. */
    private void stretch() {
        int all = 0;
        for (int c = 0; c < table.getColumnCount(); c++) {
            all += table.getColumnModel().getColumn(c).getPreferredWidth();
        }
        int mode = all < pane.getViewport().getWidth() && !blocks() ? JTable.AUTO_RESIZE_LAST_COLUMN : JTable.AUTO_RESIZE_OFF;
        if (table.getAutoResizeMode() != mode) {
            table.setAutoResizeMode(mode);
        }
    }

    void search(String text) {
        String s = Text.nz(text).strip().toLowerCase(Locale.ROOT);
        search = s.isEmpty() ? new String[0] : s.split("\\s+");
        fill(place());
    }

    void show(Show s) {
        show = s;
        fill(place());
    }

    Show showing() {
        return show;
    }

    /** Not all rows are shown because the user asked for some. */
    boolean narrowed() {
        return search.length > 0 || show != Show.ALL;
    }

    int shownRows() {
        return rows.length;
    }

    /** @param keep what is picked again, null = nothing */
    private void fill(Place keep) {
        stopEdit();
        List<Integer> l = new ArrayList<>();
        touched = show == Show.EDITED ? desk.draft.edits().touched() : Set.of();
        int n = seen == null ? 0 : seen.table().rows().size();
        for (int r = 0; r < n; r++) {
            if (wanted(r)) {
                l.add(r);
            }
        }
        rows = l.stream().mapToInt(Integer::intValue).toArray();
        table.model.fireTableDataChanged();
        heights();
        if (keep != null && open()) {
            pick(keep);
        }
        table.getTableHeader().repaint();
    }

    private void pick(Place p) {
        int leadRow = -1, leadCol = -1;
        for (int r = 0; r < rows.length; r++) {
            if (!key(r).isEmpty() && p.rows.contains(key(r))) {
                table.addRowSelectionInterval(r, r);
                leadRow = key(r).equals(p.lead) ? r : leadRow;
            }
        }
        table.getColumnModel().getSelectionModel().clearSelection();
        for (int c = first(); c < table.getColumnCount() && table.getSelectedRowCount() > 0; c++) {
            if (p.cols.contains(col(c))) {
                table.addColumnSelectionInterval(c, c);
                leadCol = col(c).equals(p.leadCol) ? c : leadCol;
            }
        }
        if (leadRow >= 0 && leadCol >= 0) {
            table.getSelectionModel().addSelectionInterval(leadRow, leadRow);
            table.getColumnModel().getSelectionModel().addSelectionInterval(leadCol, leadCol);
        }
    }

    private boolean wanted(int r) {
        if (!narrowed()) {
            return true;
        }
        String k = seen.look() == null ? "" : seen.look().keys().get(r);
        boolean yes = switch (show) {
            case ALL -> true;
            case EDITED -> touched.contains(k);
            case ADDED -> k.startsWith(ExportEdits.ADDED);
            case DROPPED -> gone(k);
            case NEWS -> seen.table().rows().get(r).stream().anyMatch(c -> Xlsx.mark(c) != null);
            case ASKED -> odd.stream().anyMatch(s -> s.row().equals(k)) || !k.isEmpty() && secret.stream().anyMatch(s -> s.row().equals(k));
        };
        if (!yes || search.length == 0) {
            return yes;
        }
        StringBuilder all = new StringBuilder();
        for (int c = 0; c < at.length; c++) {
            all.append(says(r, at[c])).append('\n');
        }
        String s = all.toString().toLowerCase(Locale.ROOT);
        for (String w : search) {
            if (!s.contains(w)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ what a cell says
    private String key(int view) {
        return seen == null || seen.look() == null || view < 0 || view >= rows.length ? "" : seen.look().keys().get(rows[view]);
    }

    /** What the column is, "" = the ticks, or no table. */
    private String col(int view) {
        int c = view - first();
        return blocks() || c < 0 || c >= at.length ? "" : seen.table().cols().get(at[c]);
    }

    static String group(String col) {
        return SheetCells.group(col);
    }

    private SheetCells cells() {
        return new SheetCells(seen.table(), seen.look(), seen.shape().spec().labels(), desk.draft.edits());
    }

    private String in(String col) {
        return ExportRunner.in(seen.shape().spec().labels(), col);
    }

    private boolean gone(String key) {
        return cells().gone(key);
    }

    private ExportEdits.Cell changed(String key, String col) {
        return cells().changed(key, col);
    }

    private String says(int row, int c) {
        return cells().says(row, c);
    }

    private boolean canType(int view, int column) {
        return open() && !col(column).isEmpty() && view >= 0 && view < rows.length && cells().canType(rows[view], at[column - first()]);
    }

    // ------------------------------------------------------------------ what is picked
    /** The codes of the picked rows, top down. */
    List<String> pickedRows() {
        List<String> l = new ArrayList<>();
        for (int r : table.getSelectedRows()) {
            if (!key(r).isEmpty()) {
                l.add(key(r));
            }
        }
        return l;
    }

    /** The picked cells that can be changed. */
    List<Spot> pickedCells() {
        List<Spot> l = new ArrayList<>();
        for (int r : table.getSelectedRows()) {
            for (int c : table.getSelectedColumns()) {
                if (canType(r, c)) {
                    l.add(new Spot(key(r), in(col(c))));
                }
            }
        }
        return l;
    }

    /** The one cell the keyboard is on, null = none. {@code col} as in the project. */
    Spot current() {
        int r = lead(), c = table.getColumnModel().getSelectionModel().getLeadSelectionIndex();
        return r < 0 || col(c).isEmpty() || key(r).isEmpty() ? null : new Spot(key(r), col(c));
    }

    private int lead() {
        int r = table.getSelectionModel().getLeadSelectionIndex();
        return r >= 0 && r < rows.length && table.isRowSelected(r) ? r : table.getSelectedRow();
    }

    String text(Spot s) {
        int r = seen == null || seen.look() == null ? -1 : seen.look().keys().indexOf(s.row());
        int c = r < 0 ? -1 : seen.table().cols().indexOf(s.col());
        return c < 0 ? "" : says(r, c);
    }

    /** Goes to a cell; false = it is not in this sheet. */
    boolean go(String row, String col) {
        for (int r = 0; r < rows.length; r++) {
            if (key(r).equals(row)) {
                for (int c = first(); c < table.getColumnCount(); c++) {
                    if (col(c).equals(col) || in(col(c)).equals(col) || col.isEmpty()) {
                        table.changeSelection(r, c, false, false);
                        table.scrollRectToVisible(table.getCellRect(r, c, true));
                        table.requestFocusInWindow();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ changing
    void stopEdit() {
        if (table.isEditing() && !table.getCellEditor().stopCellEditing()) {
            table.getCellEditor().cancelCellEditing();
        }
    }

    void edit() {
        int r = lead(), c = table.getColumnModel().getSelectionModel().getLeadSelectionIndex();
        if (r >= 0 && canType(r, c)) {
            if (table.editCellAt(r, c)) {
                table.getEditorComponent().requestFocusInWindow();
            }
        } else if (r >= 0 && group(col(c)).equals(Columns.Q_IMAGES) && !key(r).startsWith(ExportEdits.ADDED)) {
            does.pictures(key(r));
        }
    }

    void clear() {
        List<ExportEdits.Change> l = new ArrayList<>();
        each((r, c) -> l.add(change(r, c, "")));
        desk.draft.edit(e -> e.cells(l));
    }

    private interface Spots {
        void at(int row, int column);
    }

    private void each(Spots run) {
        for (int r : table.getSelectedRows()) {
            for (int c : table.getSelectedColumns()) {
                if (canType(r, c)) {
                    run.at(r, c);
                }
            }
        }
    }

    private ExportEdits.Change change(int row, int column, String now) {
        return cells().change(rows[row], at[column - first()], now);
    }

    /** What the project says is there again. */
    void original() {
        List<String> l = new ArrayList<>();
        each((r, c) -> l.addAll(cells().at(rows[r], at[c - first()])));
        desk.draft.edit(e -> e.without(l));
    }

    /** The picked cells the user gave a colour or bold letters, by {@link ExportEdits#at}. */
    List<String> dyed() {
        List<String> l = new ArrayList<>();
        for (int r : table.getSelectedRows()) {
            for (int c : table.getSelectedColumns()) {
                String at = ExportEdits.at(key(r), col(c));
                if (desk.draft.edits().looks().containsKey(at)) {
                    l.add(at);
                }
            }
        }
        return l;
    }

    void drop(Collection<String> keys, boolean out) {
        List<String> l = keys.stream().filter(k -> !k.isEmpty()).toList();
        desk.draft.edit(e -> out ? e.drop(l) : e.back(l));
    }

    /** The picked rows: out, or in again when they are all out. */
    void flipPicked() {
        List<String> l = pickedRows();
        if (!l.isEmpty()) {
            drop(l, !l.stream().allMatch(this::gone));
        }
    }

    boolean pickedAreOut() {
        List<String> l = pickedRows();
        return !l.isEmpty() && l.stream().allMatch(this::gone);
    }

    private void flipAll() {
        List<String> l = new ArrayList<>();
        for (int r = 0; r < rows.length; r++) {
            l.add(key(r));
        }
        drop(l, l.stream().noneMatch(this::gone));
    }

    /** One more row, behind the picked one. */
    void add() {
        if (!open()) {
            return;
        }
        stopEdit();
        int[] picked = table.getSelectedRows();
        String behind = picked.length == 0 ? null : key(picked[picked.length - 1]), sheet = seen.tab().sheet(), id = desk.draft.edits().nextRow();
        List<String> order = new ArrayList<>(seen.look().keys());
        desk.draft.edit(e -> {
            ExportEdits x = e.add(new ExportEdits.Row(id, sheet));
            if (behind != null && !behind.equals(order.isEmpty() ? null : order.get(order.size() - 1))) {
                order.add(order.indexOf(behind) + 1, id);
                x = x.order(sheet, order);
            }
            return x;
        });
        goTo = id;
    }

    /** The row to go to when it is there. */
    private String goTo;

    /** After the sheet was worked out again. */
    void arrived() {
        if (goTo != null && !table.isEditing() && seen != null && seen.look() != null && seen.look().keys().contains(goTo)) {
            String id = goTo;
            goTo = null;
            int col = first();
            while (col < table.getColumnCount() - 1 && (!ExportRunner.canChange(col(col)) || col(col).equals(Columns.STT) || col(col).equals(Columns.Q_NO))) {
                col++;
            }
            go(id, col(col));
        }
    }

    /** {@code by} -1 = one up, 1 = one down. */
    void moveRows(int by) {
        int[] r = table.getSelectedRows();
        if (r.length > 0 && !narrowed()) {
            moveRows(r, by < 0 ? r[0] - 1 : r[r.length - 1] + 2);
        }
    }

    /** The rows go before the one that stands at {@code to} now. */
    private void moveRows(int[] r, int to) {
        if (!open() || narrowed() || to < 0 || to > rows.length) {
            return;
        }
        List<String> all = new ArrayList<>(seen.look().keys()), moving = new ArrayList<>();
        for (int x : r) {
            moving.add(key(x));
        }
        String before = null;
        for (int i = to; i < rows.length && before == null; i++) {
            before = moving.contains(key(i)) ? null : key(i);
        }
        List<String> now = new ArrayList<>(all);
        now.removeAll(moving);
        now.addAll(before == null ? now.size() : now.indexOf(before), moving);
        if (!now.equals(all)) {
            desk.draft.edit(e -> e.order(seen.tab().sheet(), now));
        }
    }

    boolean ordered() {
        return seen != null && desk.draft.edits().order().containsKey(seen.tab().sheet());
    }

    void usualOrder() {
        desk.draft.edit(e -> e.order(seen.tab().sheet(), null));
    }

    // ------------------------------------------------------------------ copy and paste
    void copy() {
        List<List<String>> l = new ArrayList<>();
        int[] cols = does == null ? java.util.stream.IntStream.range(0, table.getColumnCount()).toArray() : table.getSelectedColumns();
        for (int r : table.getSelectedRows()) {
            List<String> x = new ArrayList<>();
            for (int c : cols) {
                if (c >= first()) {
                    x.add(says(rows[r], at[c - first()]));
                }
            }
            l.add(x);
        }
        if (!l.isEmpty()) {
            String s = Tsv.write(l);
            Ui.copyToClipboard(l.size() == 1 && l.get(0).size() == 1 ? l.get(0).get(0) : s);
        }
    }

    void paste() {
        String s = null;
        try {
            var c = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard();
            s = c.isDataFlavorAvailable(DataFlavor.stringFlavor) ? (String) c.getData(DataFlavor.stringFlavor) : null;
        } catch (java.awt.datatransfer.UnsupportedFlavorException | java.io.IOException | RuntimeException e) {
            // another program holds it
        }
        if (s == null || s.isEmpty()) {
            does.said("Chưa chép ô nào để dán");
        } else {
            paste(s);
        }
    }

    /** One value goes into every picked cell; several go from the first picked cell on, with new rows when there are not enough. */
    void paste(String clip) {
        int[] r = table.getSelectedRows(), c = table.getSelectedColumns();
        if (!open() || r.length == 0 || c.length == 0) {
            does.said("Bôi ô để dán vào trước");
            return;
        }
        stopEdit();
        List<List<String>> in = Tsv.read(clip);
        if ((long) in.size() * in.stream().mapToInt(List::size).max().orElse(0) > AT_ONCE) {
            does.said("Nhiều quá, mỗi lần dán được " + AT_ONCE + " ô");
            return;
        }
        List<ExportEdits.Change> l = new ArrayList<>();
        int left = 0;
        ExportEdits e = desk.draft.edits();
        int more = 0;
        if (in.size() == 1 && in.get(0).size() == 1) {
            for (int x : r) {
                for (int y : c) {
                    if (canType(x, y)) {
                        l.add(change(x, y, in.get(0).get(0)));
                    } else if (y >= first()) {
                        left++;
                    }
                }
            }
        } else {
            int from = Math.max(first(), c[0]);
            for (int i = 0; i < in.size(); i++) {
                int x = r[0] + i;
                String id = null;
                if (x >= rows.length) {
                    if (narrowed()) {
                        left += in.get(i).size();
                        continue;
                    }
                    id = e.nextRow();
                    e = e.add(new ExportEdits.Row(id, seen.tab().sheet()));
                    more++;
                }
                for (int j = 0; j < in.get(i).size(); j++) {
                    int y = from + j;
                    if (y >= table.getColumnCount()) {
                        left++;
                    } else if (id != null && ExportRunner.canChange(col(y))) {
                        l.add(new ExportEdits.Change(id, in(col(y)), "", in.get(i).get(j)));
                    } else if (id == null && canType(x, y)) {
                        l.add(change(x, y, in.get(i).get(j)));
                    } else {
                        left++;
                    }
                }
            }
        }
        ExportEdits now = e.cells(l);
        desk.draft.edit(was -> now);
        does.said("Đã dán " + l.size() + " ô" + (more > 0 ? ", thêm " + more + " dòng" : "") + (left > 0 ? ", bỏ qua " + left + " ô không sửa được hoặc nằm ngoài bảng" : ""));
    }

    // ------------------------------------------------------------------ keys and mouse
    private void keys() {
        Ui.key(table, "ENTER", this::edit);
        Ui.key(table, "F2", this::edit);
        Ui.key(table, "DELETE", () -> drop(pickedRows(), true));
        Ui.key(table, "BACK_SPACE", this::clear);
        Ui.key(table, "SPACE", this::flipPicked);
        Ui.key(table, "ctrl V", this::paste);
        Ui.key(table, "ctrl D", this::down);
        Ui.key(table, "alt UP", () -> moveRows(-1));
        Ui.key(table, "alt DOWN", () -> moveRows(1));
        Ui.key(table, "INSERT", this::add);
        Ui.key(table, "CONTEXT_MENU", this::menu);
        Ui.key(table, "shift F10", this::menu);
    }

    private void menu() {
        int r = lead(), c = table.getColumnModel().getSelectionModel().getLeadSelectionIndex();
        if (r >= 0 && c >= 0) {
            Rectangle x = table.getCellRect(r, c, true);
            does.cellMenu(table, new Point(x.x + 12, x.y + x.height));
        }
    }

    /** As in Excel: the picked cells below the first one say the same as it. */
    private void down() {
        int[] r = table.getSelectedRows(), cs = table.getSelectedColumns();
        List<ExportEdits.Change> l = new ArrayList<>();
        for (int i = 1; i < r.length; i++) {
            for (int c : cs) {
                if (canType(r[i], c)) {
                    l.add(change(r[i], c, says(rows[r[0]], at[c - first()])));
                }
            }
        }
        desk.draft.edit(e -> e.cells(l));
    }

    private int dragged = -1, dropAt = -1, down;

    private void mouse() {
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint()), c = table.columnAtPoint(e.getPoint());
                dragged = SwingUtilities.isLeftMouseButton(e) && ticks && c == 0 && !e.isShiftDown() && !e.isControlDown() ? r : -1;
                down = e.getY();
                popup(e, r, c);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragged < 0 || narrowed() || dropAt < 0 && Math.abs(e.getY() - down) < 6) {
                    return;
                }
                int r = table.rowAtPoint(e.getPoint());
                Rectangle x = r < 0 ? null : table.getCellRect(r, 0, true);
                dropAt = r < 0 ? e.getY() < 0 ? 0 : rows.length : e.getY() > x.y + x.height / 2 ? r + 1 : r;
                table.scrollRectToVisible(new Rectangle(table.getVisibleRect().x, e.getY() - 12, 1, 24));
                table.repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint()), c = table.columnAtPoint(e.getPoint()), from = dragged, to = dropAt;
                dragged = -1;
                dropAt = -1;
                if (to >= 0) {
                    table.repaint();
                    Ui.runSafe(table, () -> moveRows(table.isRowSelected(from) && !pickedRows().isEmpty() ? table.getSelectedRows() : new int[] {from}, to));
                } else if (from >= 0 && r == from && c == 0) {
                    String k = key(r);
                    Ui.runSafe(table, () -> drop(List.of(k), !gone(k)));
                } else {
                    popup(e, r, c);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint()), c = table.columnAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && r >= 0 && group(col(c)).equals(Columns.Q_IMAGES) && asked.containsKey(key(r)) && !asked.get(key(r)).item().imgs().isEmpty()) {
                    Ui.runSafe(table, () -> does.pictures(key(r)));
                }
            }

            private void popup(MouseEvent e, int r, int c) {
                if (e.isPopupTrigger() && r >= 0 && c >= 0) {
                    if (!table.isCellSelected(r, c)) {
                        table.changeSelection(r, c, false, false);
                    }
                    Ui.runSafe(table, () -> does.cellMenu(table, e.getPoint()));
                }
            }
        };
        table.addMouseListener(m);
        table.addMouseMotionListener(m);
        JTableHeader h = table.getTableHeader();
        MouseAdapter head = new MouseAdapter() {
            private int width;
            private List<String> before = List.of();

            @Override
            public void mousePressed(MouseEvent e) {
                width = h.getResizingColumn() == null ? -1 : h.getResizingColumn().getWidth();
                before = order();
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                List<String> now = order();
                if (width >= 0) {
                    int c = resized(e);
                    if (c >= first() && table.getColumnModel().getColumn(c).getWidth() != width) {
                        width(col(c), table.getColumnModel().getColumn(c).getWidth());
                    }
                } else if (!now.equals(before)) {
                    Ui.runSafe(table, () -> moved(before, now));
                } else {
                    popup(e);
                }
            }

            /** The one whose right edge is under the mouse. */
            private int resized(MouseEvent e) {
                int best = -1, near = Integer.MAX_VALUE;
                for (int c = 0; c < table.getColumnCount(); c++) {
                    Rectangle x = h.getHeaderRect(c);
                    int d = Math.abs(x.x + x.width - e.getX());
                    if (d < near) {
                        near = d;
                        best = c;
                    }
                }
                return best;
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int c = h.columnAtPoint(e.getPoint());
                if (!SwingUtilities.isLeftMouseButton(e) || c < 0) {
                    return;
                }
                if (ticks && c == 0) {
                    Ui.runSafe(table, ReviewTable.this::flipAll);
                } else if (e.getClickCount() == 2 && !col(c).isEmpty() && h.getCursor().getType() == java.awt.Cursor.DEFAULT_CURSOR) {
                    Ui.runSafe(table, () -> does.rename(group(col(c))));
                }
            }

            private void popup(MouseEvent e) {
                int c = h.columnAtPoint(e.getPoint());
                if (e.isPopupTrigger() && c >= 0 && !col(c).isEmpty()) {
                    Ui.runSafe(table, () -> does.columnMenu(group(col(c)), h, e.getPoint()));
                }
            }
        };
        h.addMouseListener(head);
    }

    /** The columns as they stand on the screen now, by what they are. */
    private List<String> order() {
        List<String> l = new ArrayList<>();
        for (int c = 0; c < table.getColumnCount(); c++) {
            l.add(col(table.convertColumnIndexToModel(c)));
        }
        return l;
    }

    private void width(String col, int px) {
        int w = Math.max(3, Math.round((px / Theme.current().scale - 5) / 7));
        ExportSpec.Sheet s = desk.spec().sheet(seen.tab().sheet());
        if (s != null && s.col(group(col)) != null) {
            desk.draft.look(sp -> sp.sheet(s.id(), x -> x.col(x.col(group(col)).width(w))));
        }
    }

    /** A heading was dragged somewhere else. */
    void moved(List<String> before, List<String> now) {
        String id = null;
        for (int i = 0; i < now.size() && id == null; i++) {
            List<String> a = new ArrayList<>(before), b = new ArrayList<>(now);
            a.remove(before.get(i));
            b.remove(before.get(i));
            id = a.equals(b) ? before.get(i) : null;
        }
        if (id != null && !id.isEmpty()) {
            String it = group(id);
            String next = null;
            for (int i = now.indexOf(id) + 1; i < now.size() && next == null; i++) {
                next = group(now.get(i)).equals(it) || now.get(i).isEmpty() ? null : group(now.get(i));
            }
            String to = next;
            if (desk.draft.look(sp -> sp.move(seen.tab().sheet(), it, to))) {
                return;
            }
        }
        Place place = place();
        columns(false);                                  // where it was
        fill(place);
    }

    // ------------------------------------------------------------------ the table
    final class Grid extends ThemedTable {
        private static final long serialVersionUID = 1L;
        final transient Model model;

        Grid() {
            super();
            model = new Model();
            setModel(model);
        }

        @Override
        public void createDefaultColumnsFromModel() {
            if (model != null) {
                super.createDefaultColumnsFromModel();
            }
        }

        @Override
        public boolean editCellAt(int row, int column, EventObject e) {
            boolean yes = super.editCellAt(row, column, e);
            if (yes) {
                grow();
            }
            return yes;
        }

        @Override
        public void removeEditor() {
            super.removeEditor();
            heights();
            if (waits != null) {
                ExportDesk.Seen s = waits;
                waits = null;
                SwingUtilities.invokeLater(() -> {
                    if (s.shape() == desk.seen().shape()) {
                        look(desk.seen());
                    }
                });
            }
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
            if (seen == null || r < 0 || c < 0) {
                return null;
            }
            if (c < first()) {
                return gone(key(r)) ? "Lấy lại dòng này" : "Bỏ dòng này khỏi file. Kéo để đổi chỗ";
            }
            String col = col(c), k = key(r);
            if (!col.isEmpty() && !k.isEmpty()) {
                if (odd.contains(new Spot(k, in(col)))) {
                    return "Chữ gốc vừa đổi: " + BarButton.clip(cells().was(rows[r], at[c - first()]), getFontMetrics(getFont()), 500) + ". Chuột phải để chọn bản nào";
                }
                ExportEdits.Cell x = changed(k, col);
                if (x != null && !k.startsWith(ExportEdits.ADDED)) {
                    return "Chữ gốc: " + (x.was().isEmpty() ? "để trống" : BarButton.clip(x.was().replace('\n', ' '), getFontMetrics(getFont()), 600));
                }
            }
            String s = says(rows[r], at[c - first()]);
            Object raw = seen.table().rows().get(rows[r]).size() > at[c - first()] ? seen.table().rows().get(rows[r]).get(at[c - first()]) : "";
            if (Xlsx.mark(raw) == Xlsx.CellTone.CHANGED && seen.look() != null) {
                String was = seen.look().last().getOrDefault(ExportEdits.at(k, col), "");
                return was.isEmpty() ? "Lần xuất trước ô này để trống" : "Lần xuất trước: " + BarButton.clip(was.replace('\n', ' '), getFontMetrics(getFont()), 600);
            }
            return !s.isEmpty() && getFontMetrics(getFont()).stringWidth(s) > getColumnModel().getColumn(c).getWidth() - 2 * PAD ? BarButton.clip(s.replace('\n', ' '), getFontMetrics(getFont()), 700) : null;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (dropAt >= 0) {
                Rectangle x = dropAt < getRowCount() ? getCellRect(dropAt, 0, true) : getCellRect(getRowCount() - 1, 0, true);
                g.setColor(Theme.current().accent.base());
                g.fillRect(0, Math.max(0, (dropAt < getRowCount() ? x.y : x.y + x.height) - 1), getWidth(), 3);
            }
        }
    }

    private final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;

        @Override
        public int getRowCount() {
            return rows == null ? 0 : rows.length;
        }

        @Override
        public int getColumnCount() {
            return at == null ? 0 : at.length + first();
        }

        @Override
        public String getColumnName(int c) {
            if (c < first()) {
                return "Xuất";
            }
            int i = at[c - first()];
            List<String> named = seen.table().header();
            return i < named.size() ? named.get(i) : letter(c);
        }

        @Override
        public Object getValueAt(int r, int c) {
            return c < first() ? (Object) !gone(key(r)) : says(rows[r], at[c - first()]);
        }

        @Override
        public boolean isCellEditable(int r, int c) {
            return canType(r, c);
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            if (r < rows.length && canType(r, c)) {
                String now = String.valueOf(v);
                if (!now.equals(says(rows[r], at[c - first()]))) {
                    ExportEdits.Change x = change(r, c, now);
                    desk.draft.edit(e -> e.cells(List.of(x)));
                }
            }
        }
    }

    static String letter(int c) {
        return (c >= 26 ? String.valueOf((char) ('A' + c / 26 - 1)) : "") + (char) ('A' + c % 26);
    }

    // ------------------------------------------------------------------ heights
    private static final int THUMB_W = 56, THUMB_H = 32;

    private boolean fixed() {
        return !tall || rows.length > MANY;
    }

    private void heights() {
        Theme t = Theme.current();
        int base = t.scaled(blocks() ? 24 : 30);
        if (fixed()) {
            if (table.getRowHeight() != base || edited) {
                table.setRowHeight(base);
                edited = false;
            }
            return;
        }
        FontMetrics fm = table.getFontMetrics(t.baseFont);
        for (int r = 0; r < rows.length; r++) {
            int h = t.scaled(THUMB_H + 12);
            for (int c = first(); c < table.getColumnCount(); c++) {
                String s = says(rows[r], at[c - first()]);
                int w = wide(c) - 2 * PAD;
                if (s.length() > 8 && !col(c).equals(Columns.PATH) && w > 20) {
                    h = Math.max(h, TickTable.lines(s, fm, w, TALL).size() * fm.getHeight() + t.scaled(12));
                }
            }
            if (table.getRowHeight(r) != h) {
                table.setRowHeight(r, h);
            }
        }
    }

    /** The row that is typed in was made higher. */
    private boolean edited;

    /** As high as what is typed. */
    private void grow() {
        if (table.isEditing() && table.getEditorComponent() instanceof JTextArea a) {
            int r = table.getEditingRow(), w = table.getColumnModel().getColumn(table.getEditingColumn()).getWidth();
            a.setSize(w, Short.MAX_VALUE);
            int h = Math.min(a.getPreferredSize().height, Theme.current().scaled(260));
            if (h > table.getRowHeight(r)) {
                table.setRowHeight(r, h);
                edited = true;
            }
            a.setBounds(table.getCellRect(r, table.getEditingColumn(), false));
        }
    }

    private final class Editor extends AbstractCellEditor implements TableCellEditor {
        private static final long serialVersionUID = 1L;
        private final JTextArea area = new JTextArea();
        private boolean fresh;

        Editor() {
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            area.getAccessibleContext().setAccessibleName("Chữ trong ô");
            key("ENTER", 1, 0);
            key("TAB", 0, 1);
            key("shift TAB", 0, -1);
            for (String s : new String[] {"alt ENTER", "shift ENTER", "ctrl ENTER"}) {
                area.getInputMap().put(KeyStroke.getKeyStroke(s), javax.swing.text.DefaultEditorKit.insertBreakAction);
            }
            Ui.onType(area, () -> {
                if (area.getParent() != null) {
                    grow();
                }
            });
        }

        /** The cell is done, and the one below or beside it is next. */
        private void key(String stroke, int down, int right) {
            area.getInputMap().put(KeyStroke.getKeyStroke(stroke), stroke);
            area.getActionMap().put(stroke, new AbstractAction() {
                private static final long serialVersionUID = 1L;

                @Override
                public void actionPerformed(java.awt.event.ActionEvent e) {
                    int r = table.getEditingRow(), c = table.getEditingColumn();
                    stopCellEditing();
                    table.changeSelection(Math.clamp(r + down, 0, Math.max(0, table.getRowCount() - 1)), Math.clamp(c + right, first(), table.getColumnCount() - 1), false, false);
                    table.requestFocusInWindow();
                }
            });
        }

        @Override
        public boolean isCellEditable(EventObject e) {
            fresh = false;
            if (e instanceof MouseEvent m) {
                return m.getClickCount() >= 2 && SwingUtilities.isLeftMouseButton(m);
            }
            if (e instanceof KeyEvent k) {
                char c = k.getKeyChar();
                fresh = c != KeyEvent.CHAR_UNDEFINED && c >= ' ' && c != 127 && (!k.isControlDown() && !k.isMetaDown() && !k.isAltDown() || k.isAltGraphDown());
                return fresh;
            }
            return true;
        }

        @Override
        public Component getTableCellEditorComponent(JTable t, Object v, boolean sel, int row, int column) {
            Theme th = Theme.current();
            area.setFont(col(column).equals(Columns.PATH) ? th.monoFont : th.baseFont);
            area.setBackground(th.surface);
            area.setForeground(th.fg);
            area.setCaretColor(th.fg);
            area.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(th.accent.base(), 2), BorderFactory.createEmptyBorder(4, PAD - 2, 4, PAD - 2)));
            area.setText(fresh ? "" : String.valueOf(v));
            if (!fresh) {
                area.selectAll();
            }
            return area;
        }

        @Override
        public Object getCellEditorValue() {
            return area.getText();
        }
    }

    // ------------------------------------------------------------------ painting
    private static Theme.Token tone(Theme t, Object cell) {
        if (!(cell instanceof Xlsx.StyledCell s)) {
            return cell instanceof Xlsx.Link ? t.accent : null;
        }
        return switch (s.look().tone() == null || Xlsx.mark(s) != null ? s.tone() : s.look().tone()) {
            case DONE_GREEN -> t.success;
            case INFO_YELLOW -> t.warning;
            case MISSING_RED, ERROR_RED -> t.danger;
            case OOS_GRAY, DENIED_SLATE -> t.neutral;
            case CONFLICT_ORANGE -> t.orange;
            case DOING_BLUE -> t.info;
            case QA_PURPLE -> t.dup;
            case LINK -> t.accent;
            default -> null;
        };
    }

    private final class Cell extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private int row;
        private int column;
        private boolean picked;
        private boolean focused;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focus, int r, int c) {
            row = r;
            column = table.convertColumnIndexToModel(c);
            picked = sel;
            focused = focus;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, 20);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            try {
                Theme t = Theme.of(table.getBackground(), table.getForeground());
                int w = getWidth(), h = getHeight();
                if (seen == null || row >= rows.length) {
                    return;
                }
                if (blocks()) {
                    block(g, t, w, h);
                    return;
                }
                String k = key(row);
                boolean out = gone(k);
                g.setColor(picked ? t.rowPick : out ? t.surfaceAlt : k.startsWith(ExportEdits.ADDED) ? t.success.fill() : AuditRenderer.isHovered(table, row) ? t.hover : t.surface);
                g.fillRect(0, 0, w, h);
                if (column < first()) {
                    int s = t.scaled(15);
                    CompareTable.box(g, t, (w - s) / 2, (h - s) / 2, s, out ? 0 : 1, k.isEmpty());
                } else {
                    cell(g, t, w, h, k, out);
                }
                g.setColor(t.grid);
                g.drawLine(0, h - 1, w, h - 1);
                g.drawLine(w - 1, 0, w - 1, h);
                if (focused && column >= first() && does != null) {
                    g.setColor(t.accent.base());
                    g.drawRect(0, 0, w - 1, h - 1);
                    g.drawRect(1, 1, w - 3, h - 3);
                }
            } finally {
                g.dispose();
            }
        }

        private void cell(Graphics2D g, Theme t, int w, int h, String k, boolean out) {
            int c = at[column - first()];
            String col = seen.table().cols().get(c), s = says(rows[row], c);
            List<Object> l = seen.table().rows().get(rows[row]);
            Object raw = c < l.size() ? l.get(c) : "";
            Spot spot = new Spot(k, in(col));
            boolean bad = !k.isEmpty() && !out && (odd.contains(spot) || secret.contains(new Spot(k, col)));
            if (!picked && !out && bad) {
                g.setColor(t.danger.fill());
                g.fillRect(0, 0, w, h);
            } else if (!picked && !out && raw instanceof Xlsx.StyledCell x && x.tone() == Xlsx.CellTone.ANSWER) {
                g.setColor(t.info.fill());                  // where the client writes
                g.fillRect(0, 0, w, h);
            }
            Xlsx.Look own = raw instanceof Xlsx.StyledCell x ? x.look() : Xlsx.Look.NONE;
            Xlsx.CellTone mark = Xlsx.mark(raw);
            if (!picked && !out && !bad && (mark != null || own.tone() != null && tone(t, raw) != null)) {
                g.setColor(mark == null ? tone(t, raw).fill() : mark == Xlsx.CellTone.CHANGED ? t.changed : t.fresh);            // a colour the user gave, else it is new
                g.fillRect(0, 0, w, h);
            }
            ProjectData.QaRef q = group(col).equals(Columns.Q_IMAGES) ? asked.get(k) : null;
            if (q != null) {
                pictures(g, t, q, col, w, h, out);
            } else if (col.equals(Columns.METHOD) && !s.isEmpty() && !out) {
                CompareTable.chip(g, t.method(s.split("[ ,/]")[0]), t.smallBoldFont, s, PAD - 2, h, w - PAD - 2);
            } else {
                Theme.Token tone = tone(t, raw);
                Font f = Boolean.TRUE.equals(own.bold()) ? t.boldFont : col.equals(Columns.PATH) ? t.monoFont : t.baseFont;
                FontMetrics fm = g.getFontMetrics(f);
                g.setFont(f);
                java.awt.Color ink = out ? t.muted : tone == null ? t.fg : tone == t.neutral ? t.muted : tone.text();
                g.setColor(mark == null || picked || out || bad ? ink : Theme.ensureContrast(ink, mark == Xlsx.CellTone.CHANGED ? t.changed : t.fresh, 4.5, !t.dark));
                List<String> lines = fixed() || col.equals(Columns.PATH) ? List.of(col.equals(Columns.PATH) ? CompareTable.clipLeft(s, fm, w - 2 * PAD) : BarButton.clip(s.replace('\n', ' '), fm, w - 2 * PAD))
                        : TickTable.lines(s, fm, w - 2 * PAD, TALL);
                int y = (h - lines.size() * fm.getHeight()) / 2 + fm.getAscent();
                for (String x : lines) {
                    g.drawString(x, PAD, y);
                    if (out && !x.isEmpty()) {
                        g.drawLine(PAD, y - fm.getAscent() / 3, PAD + fm.stringWidth(x), y - fm.getAscent() / 3);
                    }
                    y += fm.getHeight();
                }
            }
            if (!k.isEmpty() && !out && does != null && !k.startsWith(ExportEdits.ADDED) && changed(k, col) != null) {
                int d = t.scaled(9);
                g.setColor(odd.contains(spot) ? t.danger.base() : t.orange.base());
                g.fillPolygon(new int[] {w - 1 - d, w - 1, w - 1}, new int[] {0, 0, d}, 3);
            }
        }

        private void pictures(Graphics2D g, Theme t, ProjectData.QaRef q, String col, int w, int h, boolean out) {
            List<QaItem.QaImage> l = q.item().imgs();
            if (col.startsWith(Columns.Q_IMG)) {
                int n = Integer.parseInt(col.substring(Columns.Q_IMG.length())) - 1;
                l = n < l.size() ? List.of(l.get(n)) : List.of();
            }
            int tw = t.scaled(THUMB_W), th = Math.min(t.scaled(THUMB_H), h - 6), x = PAD, y = (h - th) / 2, more = 0;
            for (QaItem.QaImage i : l) {
                String key = q.item().id() + "/" + i.name(), in = key;
                PictureLook look = ReviewParts.look(desk, q, i.name());
                if (x + tw > w - (more > 0 || l.size() > 1 ? t.scaled(26) : 4) && x > PAD) {
                    more++;
                    continue;
                }
                boolean hidden = desk.draft.edits().hidden().contains(in);
                key = look == null ? key : key + "#" + look.sign();
                Image p = thumbs.of(key, () -> ReviewParts.painted(look, q.images() == null ? null : q.images().image(i.name())));
                g.setColor(t.surfaceAlt);
                g.fillRect(x, y, tw, th);
                if (p != null && !hidden && !out) {
                    double f = Math.min(tw / (double) p.getWidth(null), th / (double) p.getHeight(null));
                    int pw = (int) (p.getWidth(null) * f), ph = (int) (p.getHeight(null) * f);
                    g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(p, x + (tw - pw) / 2, y + (th - ph) / 2, pw, ph, null);
                }
                g.setColor(t.border);
                g.drawRect(x, y, tw - 1, th - 1);
                if (hidden || out || thumbs.lost(key)) {
                    g.setColor(thumbs.lost(key) && !hidden ? t.danger.text() : t.muted);
                    g.drawLine(x, y + th - 1, x + tw - 1, y);
                }
                x += tw + 6;
            }
            if (more > 0) {
                FontMetrics fm = g.getFontMetrics(t.smallFont);
                g.setFont(t.smallFont);
                g.setColor(t.muted);
                g.drawString("thêm " + more, x, (h - fm.getHeight()) / 2 + fm.getAscent());
            }
        }

        /** Words run on over empty cells beside them, as they do in Excel. */
        private void block(Graphics2D g, Theme t, int w, int h) {
            g.setColor(picked && does == null ? t.rowPick : t.surface);
            g.fillRect(0, 0, w, h);
            List<Object> l = seen.table().rows().get(rows[row]);
            int from = column, shift = 0;
            while (from > 0 && word(l, from).isEmpty()) {
                from--;
                shift += table.getColumnModel().getColumn(from).getWidth();
            }
            String s = word(l, from);
            Object raw = at[from] < l.size() ? l.get(at[from]) : "";
            Xlsx.CellTone look = raw instanceof Xlsx.StyledCell x ? x.tone() : raw instanceof Xlsx.Formula f ? f.tone() : Xlsx.CellTone.DEFAULT;
            if (look == Xlsx.CellTone.HEADER && from == column) {
                g.setColor(t.surfaceAlt);
                g.fillRect(0, 0, w, h);
            }
            Font f = look == Xlsx.CellTone.TITLE || look == Xlsx.CellTone.BOLD || look == Xlsx.CellTone.HEADER ? t.boldFont : t.baseFont;
            FontMetrics fm = g.getFontMetrics(f);
            g.setFont(f);
            Theme.Token tone = tone(t, raw);
            Color ink = look == Xlsx.CellTone.HINT ? t.muted : tone == null ? t.fg : tone == t.neutral ? t.muted : tone.text();
            g.setColor(ink);
            g.drawString(s, PAD - shift, (h - fm.getHeight()) / 2 + fm.getAscent());
            g.setColor(t.grid);
            g.drawLine(0, h - 1, w, h - 1);
        }

        private String word(List<Object> l, int view) {
            return at[view] < l.size() ? ExportRunner.text(l.get(at[view])).replace('\n', ' ') : "";
        }
    }

    private final class Head extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private final AuditRenderer.HeaderRenderer words = new AuditRenderer.HeaderRenderer();

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            return ticks && t.convertColumnIndexToModel(c) == 0 ? this : words.getTableCellRendererComponent(t, v, sel, focused, r, c);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(36, 24);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = Theme.of(table.getBackground(), table.getForeground());
            g.setColor(t.surfaceAlt);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(t.border);
            g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
            int n = 0;
            for (int r = 0; r < rows.length; r++) {
                n += gone(key(r)) ? 0 : 1;
            }
            int s = t.scaled(15);
            CompareTable.box(g, t, (getWidth() - s) / 2, (getHeight() - s) / 2, s, n == 0 ? 0 : n == rows.length ? 1 : 2, rows.length == 0);
            g.dispose();
        }
    }

    /** For a test and the page: the headings as they are shown, without the ticks. */
    List<String> headings() {
        List<String> l = new ArrayList<>();
        for (int c = first(); c < table.model.getColumnCount(); c++) {
            l.add(table.model.getColumnName(c));
        }
        return l;
    }

    Set<Spot> asksFor() {
        return new LinkedHashSet<>(odd);
    }
}
