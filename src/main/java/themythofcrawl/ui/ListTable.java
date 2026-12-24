package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.Icon;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.TableColumnModelEvent;
import javax.swing.event.TableColumnModelListener;
import javax.swing.table.AbstractTableModel;

import themythofcrawl.project.ApiList;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectData.Row;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.17: the APIs of the project under a row for each group. STT, Method and Path stay where they are when the rest is scrolled
 * sideways: they are a table of their own that shares the rows and what is picked. EDT.
 */
final class ListTable {
    /** What happens on the page. */
    interface Does extends ListCells.Does {
        /** Another row is picked, or none. */
        void picked();

        void open(Row r, String col);

        /** F2 or a double click on the cell of an account. */
        void status(String letter, Component on, Rectangle at);

        void write(Row r, String col, String text);

        void sort(String col);

        void menu(Component on, Point at, String col);

        void arranged(List<String> cols);

        /** A cell is no longer typed in. */
        void edited();
    }

    /** Colours and signs of a branch, as in the tree. */
    interface Branches {
        Theme.Token tone(Theme t, String branch);

        Icon icon(Theme t, String branch, int size);
    }

    final JScrollPane pane;
    private final Does does;
    private final Branches branches;
    private final Function<String, Integer> savedWidth;
    private final java.util.function.BiConsumer<String, Integer> saveWidth;
    private final Set<String> closed = new HashSet<>();
    private final Set<String> editable = new HashSet<>();
    private ListFacts facts;
    private ApiList.Ask ask = ApiList.Ask.START;
    private ApiList.Shown shown = new ApiList.Shown(List.of(), List.of(), 0);
    private List<Object> rows = List.of();
    private List<ApiList.Group> under = List.of();
    private List<String> cols = List.of();
    private boolean manage, oneHost = true, filling, laying, numbers;
    private int hover = -1, hoverPiece = -1;
    final Half fixed = new Half(true);
    final Half table = new Half(false);

    ListTable(Does does, Branches branches, Function<String, Integer> savedWidth, java.util.function.BiConsumer<String, Integer> saveWidth) {
        this.does = does;
        this.branches = branches;
        this.savedWidth = savedWidth;
        this.saveWidth = saveWidth;
        fixed.setSelectionModel(table.getSelectionModel());
        ListPaint paint = new ListPaint(this);
        for (Half h : new Half[] {fixed, table}) {
            Ui.style(h);
            h.setShowGrid(false);
            h.setShowHorizontalLines(true);
            h.setRowHeight(Theme.current().scaled(30));
            h.setDefaultRenderer(Object.class, paint.new Cell());
            h.setExtensionHeaderRenderer(paint.new Head());
            h.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            h.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            h.setCellSelectionEnabled(false);
            h.setRowSelectionAllowed(true);
            h.setSurrendersFocusOnKeystroke(true);
            h.putClientProperty("JTable.autoStartsEdit", Boolean.FALSE);           // a letter typed by chance changes nothing
            h.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
            h.setDefaultEditor(Object.class, new Editor());
            mouse(h);
            keys(h);
        }
        fixed.getAccessibleContext().setAccessibleName("STT, method và đường dẫn của từng API");
        table.getAccessibleContext().setAccessibleName("Các cột còn lại của từng API");
        fixed.getTableHeader().setReorderingAllowed(false);
        widths();
        pane = MainPanel.scroll(table);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.setRowHeaderView(fixed);
        pane.getRowHeader().setOpaque(false);
        pane.setCorner(JScrollPane.UPPER_LEFT_CORNER, fixed.getTableHeader());
        pane.setColumnHeaderView(table.getTableHeader());
        pane.getRowHeader().setBorder(null);
        pane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                lay();
            }
        });
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling) {
                does.picked();
            }
        });
        structure(List.of());
    }

    // ------------------------------------------------------------------ rows
    /**
     * @param numbers the STT can be typed by hand: there is no file it comes from
     * @param manage  the list can be changed by this person
     */
    void show(ListFacts f, ApiList.Ask a, ApiList.Shown s, List<String> columns, boolean numbers, boolean manage) {
        Row was = current();
        String keep = was == null ? null : was.id;
        Set<String> all = new HashSet<>();
        picked().forEach(r -> all.add(r.id));
        int at = Math.max(0, table.getSelectedRow());
        stopEdit();
        boolean same = facts != null && f != null && a.equals(ask);
        String top = same ? topRow() : null;
        int off = same ? table.getVisibleRect().y - Math.max(0, topY()) : 0;
        facts = f;
        ask = a;
        shown = s;
        this.numbers = numbers;
        this.manage = manage;
        oneHost = f == null || f.data.rows().stream().map(r -> r.host).filter(h -> !h.isEmpty()).distinct().limit(2).count() < 2;
        List<Object> now = new ArrayList<>();
        List<ApiList.Group> of = new ArrayList<>();
        for (ApiList.Group g : s.groups()) {
            if (!g.title().isEmpty()) {
                now.add(g);
                of.add(g);
            }
            if (g.title().isEmpty() || !closed(g)) {
                for (Row r : g.rows()) {
                    now.add(r);
                    of.add(g);
                }
            }
        }
        filling = true;
        try {
            rows = now;
            under = of;
            if (!columns.equals(cols)) {
                structure(columns);
            }
            for (Half h : new Half[] {fixed, table}) {
                ((AbstractTableModel) h.getModel()).fireTableDataChanged();
                int line = Theme.current().scaled(30), head = Theme.current().scaled(34), gap = Theme.current().scaled(ListPaint.GAP);
                h.setRowHeight(line);
                for (int i = 0; i < now.size(); i++) {
                    if (now.get(i) instanceof ApiList.Group) {
                        h.setRowHeight(i, i == 0 ? head : head + gap);
                    }
                }
            }
            int lead = -1;
            for (int i = 0; i < now.size(); i++) {
                if (now.get(i) instanceof Row r && all.contains(r.id)) {
                    table.addRowSelectionInterval(i, i);
                    lead = r.id.equals(keep) || lead < 0 ? i : lead;
                }
            }
            if (lead < 0) {                       // the one that took its place
                lead = next(Math.min(at, now.size() - 1), 1);
                lead = lead < 0 ? next(Math.min(at, now.size() - 1), -1) : lead;
                if (lead >= 0) {
                    table.setRowSelectionInterval(lead, lead);
                }
            }
            if (lead >= 0) {
                table.getSelectionModel().addSelectionInterval(lead, lead);
            }
            int first = top == null ? -1 : place(top);
            if (first >= 0) {                     // new data comes in all the time: what is looked at stays in sight
                Rectangle v = table.getVisibleRect();
                table.scrollRectToVisible(new Rectangle(v.x, table.getCellRect(first, 0, true).y + off, 1, Math.max(1, v.height)));
            } else if (lead >= 0) {
                seen(lead);
            }
        } finally {
            filling = false;
        }
        hover = -1;
        lay();
        heads();
        pane.repaint();
        does.picked();
    }

    private String topRow() {
        int i = table.rowAtPoint(new Point(0, table.getVisibleRect().y));
        return i < 0 ? null : row(i) != null ? row(i).id : group(i) != null ? "g" + group(i).key() : null;
    }

    private int topY() {
        int i = table.rowAtPoint(new Point(0, table.getVisibleRect().y));
        return i < 0 ? 0 : table.getCellRect(i, 0, true).y;
    }

    private int place(String id) {
        for (int i = 0; i < rows.size(); i++) {
            if (row(i) != null ? row(i).id.equals(id) : ("g" + group(i).key()).equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private void seen(int row) {
        if (table.getVisibleRect().height < table.getRowHeight() * 3) {
            return;                                        // not laid out yet
        }
        if (row > 0 && group(row - 1) != null) {
            table.scrollRectToVisible(rowRect(row - 1));
        }
        table.scrollRectToVisible(rowRect(row));
    }

    private Rectangle rowRect(int row) {
        Rectangle r = table.getCellRect(row, 0, true), seen = table.getVisibleRect();
        return new Rectangle(seen.x, r.y, 1, r.height);
    }

    private void structure(List<String> columns) {
        cols = List.copyOf(columns);
        laying = true;
        try {
            ((AbstractTableModel) table.getModel()).fireTableStructureChanged();
        } finally {
            laying = false;
        }
    }

    ListFacts facts() {
        return facts;
    }

    ApiList.View view() {
        return ask.view();
    }

    ApiList.Shown shown() {
        return shown;
    }

    List<String> columns() {
        return cols;
    }

    String sortedBy() {
        return ask.sort();
    }

    boolean sortedDown() {
        return ask.down();
    }

    boolean oneHost() {
        return oneHost;
    }

    /** There is a bar with the progress in the header. */
    boolean progress() {
        return cols.stream().anyMatch(c -> ListCells.letter(c) != null);
    }

    Row row(int i) {
        return i >= 0 && i < rows.size() && rows.get(i) instanceof Row r ? r : null;
    }

    ApiList.Group group(int i) {
        return i >= 0 && i < rows.size() && rows.get(i) instanceof ApiList.Group g ? g : null;
    }

    private int next(int from, int step) {
        for (int i = from; i >= 0 && i < rows.size(); i += step) {
            if (row(i) != null) {
                return i;
            }
        }
        return -1;
    }

    /** Null for a column that is just being taken away. */
    String column(JTable t, int view) {
        List<String> of = t == fixed ? ListCells.FROZEN : cols;
        int m = view < 0 || view >= t.getColumnCount() ? -1 : t.convertColumnIndexToModel(view);
        return m < 0 || m >= of.size() ? null : of.get(m);
    }

    /** The row the pane on the right is about. */
    Row current() {
        int lead = table.getSelectionModel().getLeadSelectionIndex();
        if (lead >= 0 && table.isRowSelected(lead) && row(lead) != null) {
            return row(lead);
        }
        List<Row> p = picked();
        return p.isEmpty() ? null : p.get(0);
    }

    List<Row> picked() {
        List<Row> out = new ArrayList<>();
        for (int i : table.getSelectedRows()) {
            if (row(i) != null) {
                out.add(row(i));
            }
        }
        return out;
    }

    /** False = it is not shown now. */
    boolean pick(String id) {
        for (int i = 0; i < rows.size(); i++) {
            if (row(i) != null && row(i).id.equals(id)) {
                table.setRowSelectionInterval(i, i);
                seen(i);
                return true;
            }
        }
        for (ApiList.Group g : shown.groups()) {
            if (closed.contains(g.key()) && g.rows().stream().anyMatch(r -> r.id.equals(id))) {
                closed.remove(g.key());
                again();
                return pick(id);
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ groups
    /** While something is searched every hit is in sight. */
    boolean closed(ApiList.Group g) {
        return !ask.filtered() && closed.contains(g.key());
    }

    void flip(ApiList.Group g) {
        if (ask.filtered()) {
            return;
        }
        if (!closed.remove(g.key())) {
            closed.add(g.key());
        }
        again();
    }

    void closeAll(boolean on) {
        closed.clear();
        if (on) {
            shown.groups().forEach(g -> closed.add(g.key()));
        }
        again();
    }

    private void again() {
        show(facts, ask, shown, cols, numbers, manage);
    }

    ApiList.Group groupOf(Row r) {
        int i = rows.indexOf(r);
        return i < 0 ? null : under.get(i);
    }

    Theme.Token tone(Theme t, ApiList.Group g) {
        Theme.Token k = g.branch().isEmpty() ? null : branches.tone(t, g.branch());
        return k == null ? t.slate : k;
    }

    Icon icon(Theme t, ApiList.Group g, int size) {
        return branches.icon(t, g.branch(), size);
    }

    Color lane(Theme t, int row) {
        ApiList.Group g = row < under.size() ? under.get(row) : null;
        return g == null || g.title().isEmpty() ? t.surface : tone(t, g).base();
    }

    // ------------------------------------------------------------------ widths
    private void widths() {
        for (int c = 0; c < ListCells.FROZEN.size(); c++) {
            fixed.getColumnModel().getColumn(c).setMinWidth(Theme.current().scaled(c == 2 ? 140 : 44));
        }
        for (Half h : new Half[] {fixed, table}) {
            h.getColumnModel().addColumnModelListener(new TableColumnModelListener() {
                /** Dragged by the user: kept for this column. */
                @Override
                public void columnMarginChanged(ChangeEvent e) {
                    var c = h.getTableHeader() == null ? null : h.getTableHeader().getResizingColumn();
                    if (!laying && c != null) {
                        String id = column(h, h.convertColumnIndexToView(c.getModelIndex()));
                        if (id != null) {
                            saveWidth.accept(id, Math.round(c.getWidth() / Theme.current().scale));
                        }
                    }
                    if (h == fixed) {
                        room();
                    }
                }

                @Override
                public void columnMoved(TableColumnModelEvent e) {
                    if (h == table && !laying && e.getFromIndex() != e.getToIndex()) {
                        moved = true;
                    }
                }

                @Override
                public void columnAdded(TableColumnModelEvent e) {
                }

                @Override
                public void columnRemoved(TableColumnModelEvent e) {
                }

                @Override
                public void columnSelectionChanged(ListSelectionEvent e) {
                }
            });
        }
    }

    private boolean moved;

    private int want(String col, int none) {
        Integer w = savedWidth.apply(col);
        return Theme.current().scaled(w == null || w < 30 ? none : Math.min(w, 1600));
    }

    /** The path takes the room the other columns leave, then the last column does. */
    private void lay() {
        Theme t = Theme.current();
        int all = pane == null ? 0 : pane.getWidth() - (pane.getVerticalScrollBar().isVisible() ? pane.getVerticalScrollBar().getWidth() : 0);
        if (all <= 0 || table.getColumnCount() != cols.size()) {
            return;
        }
        int[] w = new int[cols.size()];
        int sum = 0;
        for (int i = 0; i < w.length; i++) {
            w[i] = want(cols.get(i), ListCells.width(cols.get(i)));
            sum += w[i];
        }
        int stt = want(Columns.STT, ListCells.width(Columns.STT)), method = want(Columns.METHOD, ListCells.width(Columns.METHOD));
        Integer own = savedWidth.apply(Columns.PATH);
        int path = own != null ? t.scaled(Math.max(140, own)) : Math.max(t.scaled(230), Math.min(t.scaled(560), all - stt - method - sum));
        int left = all - stt - method - path - sum;
        if (left > 0 && w.length > 0) {
            int last = w.length - 1;
            for (int i = 0; i < w.length; i++) {
                last = List.of(Columns.NOTE, Columns.BAC, ListCells.STATE).contains(cols.get(i)) ? i : last;
            }
            w[last] += left;
        } else if (left > 0) {
            path += left;
        }
        laying = true;
        try {
            int[] f = {stt, method, path};
            for (int c = 0; c < f.length; c++) {
                size(fixed.getColumnModel().getColumn(c), f[c]);
            }
            for (int v = 0; v < w.length; v++) {
                size(table.getColumnModel().getColumn(v), w[table.convertColumnIndexToModel(v)]);
            }
        } finally {
            laying = false;
        }
        room();
    }

    private static void size(javax.swing.table.TableColumn c, int w) {
        c.setPreferredWidth(w);
        c.setWidth(w);
    }

    private void room() {
        int w = fixed.getColumnModel().getTotalColumnWidth();
        if (fixed.getPreferredScrollableViewportSize().width != w) {
            fixed.setPreferredScrollableViewportSize(new Dimension(w, 100));
            fixed.revalidate();
            if (pane != null) {
                pane.revalidate();
            }
        }
    }

    private void heads() {
        fixed.getTableHeader().resizeAndRepaint();
        table.getTableHeader().resizeAndRepaint();
    }

    // ------------------------------------------------------------------ typing in a cell
    /** What F2 changes: the status of an account, or a text. */
    boolean settable(Row r, String col) {
        return ListCells.letter(col) != null || typed(r, col);
    }

    private boolean typed(Row r, String col) {
        return switch (col == null ? "" : col) {
            case Columns.NOTE, Columns.FN, Columns.WHO -> true;
            case Columns.STT -> numbers && r.source != ProjectData.Source.STANDARD;
            default -> false;
        };
    }

    /** What is in the cell while it is typed in: not what is shown, which can be shortened. */
    private static String raw(Row r, String col) {
        return switch (col) {
            case Columns.NOTE -> r.note;
            case Columns.FN -> r.name;
            case Columns.WHO -> r.who;
            default -> r.stt;
        };
    }

    boolean editing() {
        return fixed.isEditing() || table.isEditing();
    }

    void stopEdit() {
        for (Half h : new Half[] {fixed, table}) {
            if (h.isEditing() && !h.getCellEditor().stopCellEditing()) {
                h.getCellEditor().cancelCellEditing();
            }
        }
    }

    /** F2 on this cell. */
    void edit(Half h, int row, int view) {
        Row r = row(row);
        String col = column(h, view);
        if (r == null || col == null) {
            return;
        }
        if (ListCells.letter(col) != null) {
            does.status(ListCells.letter(col), h, h.getCellRect(row, view, true));
        } else if (typed(r, col)) {
            editable.add(r.id + "\n" + col);
            try {
                if (h.editCellAt(row, view)) {
                    h.getEditorComponent().requestFocusInWindow();
                }
            } finally {
                editable.clear();
            }
        }
    }

    private final class Editor extends DefaultCellEditor {
        private static final long serialVersionUID = 1L;

        Editor() {
            super(new JTextField());
            setClickCountToStart(99);              // the double click is taken by the page
            ((JTextField) getComponent()).setBorder(BorderFactory.createLineBorder(Theme.current().accent.base()));
        }

        @Override
        public Component getTableCellEditorComponent(JTable t, Object v, boolean sel, int row, int column) {
            JTextField f = (JTextField) super.getTableCellEditorComponent(t, raw(row(row), column(t, column)), sel, row, column);
            f.setFont(Theme.current().baseFont);
            SwingUtilities.invokeLater(f::selectAll);
            return f;
        }
    }

    // ------------------------------------------------------------------ mouse and keys
    private void mouse(Half h) {
        MouseAdapter m = new MouseAdapter() {
            private int down = -1;

            @Override
            public void mousePressed(MouseEvent e) {
                int row = h.rowAtPoint(e.getPoint());
                down = SwingUtilities.isLeftMouseButton(e) ? row : -1;
                if (group(row) != null && SwingUtilities.isLeftMouseButton(e)) {
                    e.consume();
                    Ui.runSafe(h, () -> flip(group(row)));
                    down = -1;
                    return;
                }
                popup(e, row);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int row = h.rowAtPoint(e.getPoint());
                popup(e, row);
                int i = row == down && row >= 0 ? piece(h, row, e.getPoint()) : -1;
                if (i >= 0 && SwingUtilities.isLeftMouseButton(e)) {
                    ListCells.Piece p = state(row(row)).get(i);
                    Ui.runSafe(h, p.run());
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int row = h.rowAtPoint(e.getPoint()), c = h.columnAtPoint(e.getPoint());
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e) && row(row) != null && piece(h, row, e.getPoint()) < 0) {
                    String col = column(h, c);
                    Ui.runSafe(h, () -> {
                        if (settable(row(row), col)) {
                            edit(h, row, c);
                        } else {
                            does.open(row(row), col);
                        }
                    });
                }
            }

            private void popup(MouseEvent e, int row) {
                if (e.isPopupTrigger() && row(row) != null) {
                    if (!h.isRowSelected(row)) {
                        table.setRowSelectionInterval(row, row);
                    }
                    Ui.runSafe(h, () -> does.menu(h, e.getPoint(), column(h, h.columnAtPoint(e.getPoint()))));
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int row = h.rowAtPoint(e.getPoint());
                over(row, piece(h, row, e.getPoint()));
                h.setCursor(Cursor.getPredefinedCursor(hoverPiece >= 0 || group(row) != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                over(-1, -1);
            }
        };
        h.addMouseListener(m);
        h.addMouseMotionListener(m);
        MouseAdapter head = new MouseAdapter() {
            private int at = -1;

            @Override
            public void mousePressed(MouseEvent e) {
                moved = false;
                at = e.getX();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (moved) {
                    moved = false;
                    List<String> now = new ArrayList<>();
                    for (int v = 0; v < table.getColumnCount(); v++) {
                        now.add(column(table, v));
                    }
                    SwingUtilities.invokeLater(() -> Ui.runSafe(h, () -> does.arranged(now)));
                    at = -1;
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                boolean edge = h.getTableHeader().getCursor().getType() == Cursor.E_RESIZE_CURSOR;
                String col = column(h, h.columnAtPoint(e.getPoint()));
                if (SwingUtilities.isLeftMouseButton(e) && !edge && col != null && Math.abs(at - e.getX()) < 4) {
                    Ui.runSafe(h, () -> does.sort(col));
                }
            }
        };
        h.getTableHeader().addMouseListener(head);
    }

    private void over(int row, int piece) {
        if (row == hover && piece == hoverPiece) {
            return;
        }
        int was = hover;
        hover = row;
        hoverPiece = piece;
        for (Half h : new Half[] {fixed, table}) {
            for (int r : new int[] {was, row}) {
                if (r >= 0 && r < h.getRowCount()) {
                    Rectangle b = h.getCellRect(r, 0, true);
                    h.repaint(0, b.y, h.getWidth(), b.height);
                }
            }
        }
    }

    boolean hovered(int row) {
        return row == hover;
    }

    boolean pointed(int row, int piece) {
        return row == hover && piece == hoverPiece;
    }

    List<ListCells.Piece> state(Row r) {
        return ListCells.state(r, facts, manage, does);
    }

    /** The piece to click under the mouse, -1 = none. */
    private int piece(Half h, int row, Point p) {
        int c = h.columnAtPoint(p);
        if (h != table || row(row) == null || !ListCells.STATE.equals(column(h, c))) {
            return -1;
        }
        Theme t = ListPaint.theme(h);
        Rectangle cell = h.getCellRect(row, c, true);
        List<ListCells.Piece> ps = state(row(row));
        int[][] at = ListPaint.lay(ps, h.getFontMetrics(t.baseFont), h.getFontMetrics(t.smallFont), cell.width);
        for (int i = 0; i < at.length; i++) {
            if (ps.get(i).run() != null && p.x - cell.x >= at[i][0] - 4 && p.x - cell.x <= at[i][0] + at[i][1] + 4 && at[i][1] > 0) {
                return i;
            }
        }
        return -1;
    }

    private void keys(Half h) {
        // JTable binds these for its ancestors: here the table itself answers first
        Ui.key(h, "F2", () -> edit(h, h.getSelectionModel().getLeadSelectionIndex(), h.getColumnModel().getSelectionModel().getLeadSelectionIndex()));
        Ui.key(h, "ENTER", () -> {
            if (current() != null) {
                does.open(current(), column(h, h.getColumnModel().getSelectionModel().getLeadSelectionIndex()));
            }
        });
        Ui.key(h, "ctrl C", () -> Ui.copyToClipboard(copy(false)));
        Ui.key(h, "ctrl A", () -> {
            if (!rows.isEmpty()) {
                table.setRowSelectionInterval(0, rows.size() - 1);
            }
        });
        Ui.key(h, h == fixed ? "RIGHT" : "LEFT", () -> side(h));
        Ui.key(h, "CONTEXT_MENU", () -> menuKey(h));
        Ui.key(h, "shift F10", () -> menuKey(h));
    }

    private void menuKey(Half h) {
        int row = h.getSelectionModel().getLeadSelectionIndex(), c = Math.max(0, h.getColumnModel().getSelectionModel().getLeadSelectionIndex());
        if (row(row) != null) {
            Rectangle b = h.getCellRect(row, c, true);
            does.menu(h, new Point(b.x + 12, b.y + b.height - 4), column(h, c));
        }
    }

    /** The arrows go on from one half to the other. */
    private void side(Half h) {
        int c = h.getColumnModel().getSelectionModel().getLeadSelectionIndex(), row = h.getSelectionModel().getLeadSelectionIndex();
        boolean right = h == fixed;
        if (right ? c < h.getColumnCount() - 1 : c > 0) {
            h.getColumnModel().getSelectionModel().setSelectionInterval(right ? c + 1 : c - 1, right ? c + 1 : c - 1);
        } else {
            Half to = right ? table : fixed;
            int at = right ? 0 : to.getColumnCount() - 1;
            if (to.getColumnCount() > 0) {
                to.getColumnModel().getSelectionModel().setSelectionInterval(at, at);
                to.requestFocusInWindow();
            }
        }
        if (h == table && row >= 0) {
            int now = Math.max(0, h.getColumnModel().getSelectionModel().getLeadSelectionIndex());
            h.scrollRectToVisible(h.getCellRect(row, now, true));
        }
        pane.repaint();
    }

    /** The picked rows with the columns as they stand, for Excel. */
    String copy(boolean head) {
        List<String> all = new ArrayList<>(ListCells.FROZEN);
        for (int v = 0; v < table.getColumnCount(); v++) {
            all.add(column(table, v));
        }
        StringBuilder sb = new StringBuilder();
        if (head) {
            line(sb, all.stream().map(c -> ListCells.header(c, facts.data, view())).toList());
        }
        for (Row r : picked()) {
            line(sb, all.stream().map(c -> c.equals(Columns.NOTE) ? r.note : ListCells.text(r, c, facts)).toList());
        }
        return sb.toString();
    }

    private static void line(StringBuilder sb, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            String s = cells.get(i);
            boolean quote = s.indexOf('\t') >= 0 || s.indexOf('\n') >= 0 || s.startsWith("\"");
            sb.append(i == 0 ? "" : "\t").append(quote ? '"' + s.replace("\"", "\"\"") + '"' : s);
        }
        sb.append('\n');
    }

    /** One of the two tables. */
    final class Half extends ThemedTable {
        private static final long serialVersionUID = 1L;

        Half(boolean first) {
            super();
            setModel(new Model(first));
        }

        @Override
        public void changeSelection(int row, int column, boolean toggle, boolean extend) {
            int was = getSelectionModel().getLeadSelectionIndex(), to = row;
            if (group(row) != null) {             // the row of a group is passed over
                int step = row < was ? -1 : 1;
                to = next(row, step);
                to = to < 0 ? next(row, -step) : to;
            }
            if (to >= 0) {
                super.changeSelection(to, column, toggle, extend);
                seen(to);
                pane.repaint();
            }
        }

        @Override
        public void removeEditor() {
            boolean was = isEditing();
            super.removeEditor();
            if (was) {
                does.edited();
            }
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            Row r = row(row);
            return r != null && editable.contains(r.id + "\n" + column(this, column));
        }

        @Override
        public void setValueAt(Object v, int row, int column) {
            Row r = row(row);
            String col = column(this, column), now = v == null ? "" : v.toString().strip();
            if (r != null && col != null && !now.equals(raw(r, col).strip())) {
                does.write(r, col, now);
            }
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            int row = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
            Row r = row(row);
            String col = column(this, c);
            if (r == null || col == null) {
                ApiList.Group g = group(row);
                return g == null ? null : g.branch().isEmpty() ? g.title() : g.branch();
            }
            String l = ListCells.letter(col);
            if (l != null) {
                return ListCells.tip(r, l, facts.data.config().accountDisplay(l));
            }
            if (col.equals(Columns.STT) && r.sttTwice) {
                return "Số " + r.stt + " đang dùng cho hai API";
            }
            String s = col.equals(Columns.BRANCH) ? r.branch : col.equals(Columns.NOTE) ? r.note : ListCells.text(r, col, facts);
            boolean clipped = getFontMetrics(col.equals(Columns.PATH) ? Theme.current().monoFont : Theme.current().baseFont).stringWidth(s)
                    > getCellRect(row, c, true).width - 2 * ListPaint.PAD;
            return s.isEmpty() || !clipped && !col.equals(Columns.BRANCH) ? null : s;
        }

        /** Rows that are lower than the window are filled up with the ground of the page, not with the colour of a row. */
        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }

    private final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final boolean first;

        Model(boolean first) {
            this.first = first;
        }

        private List<String> columns() {
            return first ? ListCells.FROZEN : cols;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns().size();
        }

        @Override
        public String getColumnName(int c) {
            return ListCells.header(columns().get(c), facts == null ? null : facts.data, view());
        }

        @Override
        public boolean isCellEditable(int r, int c) {
            return true;                          // Half decides
        }

        @Override
        public Object getValueAt(int r, int c) {
            if (rows.get(r) instanceof ApiList.Group g) {
                return !first || c == 1 ? "" : c == 0 ? g.title() : g.rows().size() + " API";
            }
            return ListCells.text((Row) rows.get(r), columns().get(c), facts);
        }
    }
}
