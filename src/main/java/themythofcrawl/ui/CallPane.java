package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;

import themythofcrawl.core.ApiMatch;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Exchange;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.14: exchanges of one API in a table, the picked one compared with the one in use, and what can be done with it below. Shared by
 * "Trong Burp history" and "Bản cũ". The table never waits: messages are read on a thread of their own.
 */
abstract class CallPane<R> extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final String TABLE = "table", EMPTY = "empty";
    private static final DateTimeFormatter TODAY = DateTimeFormatter.ofPattern("HH:mm:ss"), DAY = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    final transient MainPanel ui;
    final transient Model model = new Model();
    final ThemedTable table = new ThemedTable(model);
    final ComparePane compare;
    /** What narrows the list down, and what can be done with the picked row. */
    final OneRow top = new OneRow(40), actions = new OneRow(44);
    final JLabel foot = Ui.muted("");
    final EmptyState empty = new EmptyState(t -> Icons.search(t.muted, 24), " ", " ");
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);
    private final transient GroupTable.Column[] columns;
    private final int pathColumn;
    /** Every column; the table shows those there is room for. */
    private final transient List<TableColumn> every = new ArrayList<>();
    private final int[] first;
    transient ApiGroup api;
    /** The messages of the picked row, null while they are read. */
    transient Exchange picked;
    private transient Exchange against;
    private int turn;
    private boolean filling;

    /** {@code first}: the columns that go first when there is no room, in this order. */
    CallPane(MainPanel ui, String right, GroupTable.Column[] columns, int pathColumn, int... first) {
        super(new BorderLayout());
        this.ui = ui;
        this.columns = columns;
        this.pathColumn = pathColumn;
        this.first = first;
        compare = new ComparePane("Đang dùng", right);
        model.fireTableStructureChanged();
        Ui.style(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        RowSize.follow(table);
        table.setExtensionHeaderRenderer(new ApiCells.Top(c -> columns[table.convertColumnIndexToModel(c)].name().equals("Độ dài")));
        Cell cell = new Cell();
        for (int i = 0; i < columns.length; i++) {
            TableColumn c = table.getColumnModel().getColumn(i);
            c.setCellRenderer(cell);
            c.setMinWidth(Theme.current().scaled(columns[i].least()));
            if (columns[i].most() > 0) {
                c.setMaxWidth(Theme.current().scaled(columns[i].most()));
            }
            c.setPreferredWidth(Theme.current().scaled(columns[i].width()));
            every.add(c);
        }
        AuditRenderer.installHover(table);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling) {
                pick();
            }
        });
        Ui.onPopup(table, e -> menu(e.getComponent(), e.getX(), e.getY()));

        foot.setBorder(BorderFactory.createEmptyBorder(2, Theme.SPACE_2, 2, Theme.SPACE_2));
        JScrollPane scroll = MainPanel.scroll(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                room(scroll.getViewport().getWidth());
            }
        });
        middle.add(scroll, TABLE);
        middle.add(empty, EMPTY);
        JPanel left = new JPanel(new BorderLayout());
        bar = ListPage.framed(top, t -> t.surface);
        left.add(bar, BorderLayout.NORTH);
        left.add(middle, BorderLayout.CENTER);
        left.add(foot, BorderLayout.SOUTH);
        left.setMinimumSize(new Dimension(260, 80));
        JPanel r = new JPanel(new BorderLayout());
        r.add(compare, BorderLayout.CENTER);
        r.add(ListPage.framed(actions, t -> t.surface), BorderLayout.SOUTH);
        r.setMinimumSize(new Dimension(260, 80));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, r);
        split.setResizeWeight(0.55);
        split.setBorder(BorderFactory.createEmptyBorder());
        left.setPreferredSize(new Dimension(620, 200));
        r.setPreferredSize(new Dimension(540, 200));
        add(split, BorderLayout.CENTER);
    }

    /** The line with what narrows the list down. */
    final JComponent bar;
    private int wide;

    /** Is this column worth its room now? */
    boolean says(int column) {
        return true;
    }

    /** Which columns there is room for; the others are said beside the messages too. */
    private void room(int w) {
        wide = w;
        if (w <= 0) {
            return;
        }
        List<TableColumn> show = new ArrayList<>(every);
        show.removeIf(c -> !says(c.getModelIndex()));
        for (int i = 0; i < first.length && show.stream().mapToInt(TableColumn::getMinWidth).sum() > w; i++) {
            show.remove(every.get(first[i]));
        }
        TableColumnModel m = table.getColumnModel();
        if (!show.equals(java.util.Collections.list(m.getColumns()))) {
            for (TableColumn c : every) {
                m.removeColumn(c);
            }
            show.forEach(m::addColumn);
        }
    }

    // ------------------------------------------------------------------ what a kind of list fills in
    abstract Object value(R r, int column);

    abstract String path(R r);

    /** Pieces of the path in violet. */
    abstract Set<Integer> marked(R r);

    /** What makes a row the same row after the list was read again. */
    abstract Object id(R r);

    /** The messages, not on the EDT. Null = gone. */
    abstract Exchange read(R r);

    abstract String when(R r);

    boolean inUse(R r) {
        return false;
    }

    /** An error, shown in red. */
    boolean bad(R r, int column) {
        return false;
    }

    /** What the last column says is worth a look. */
    boolean notable(R r) {
        return false;
    }

    String tip(R r, int column) {
        return null;
    }

    /** What the picked row is compared with. */
    Exchange current() {
        return api == null ? null : api.exchange();
    }

    /** The buttons for the picked row, {@code null} = none. {@link #picked} is null while the messages are read. */
    abstract void act(R r);

    void menu(Component on, int x, int y) {
    }

    // ------------------------------------------------------------------ rows
    R selected() {
        int v = table.getSelectedRow();
        return v < 0 || v >= model.rows.size() ? null : model.rows.get(v);
    }

    /** Other rows: the picked one stays picked, else the first one that is not in use. */
    void rows(List<R> now) {
        R was = selected();
        filling = true;
        try {
            model.rows = now;
            model.fireTableDataChanged();
            int at = -1;
            for (int i = 0; i < now.size() && was != null; i++) {
                if (Objects.equals(id(was), id(now.get(i)))) {
                    at = i;
                }
            }
            boolean kept = at >= 0;
            for (int i = 0; i < now.size() && at < 0; i++) {
                if (!inUse(now.get(i))) {
                    at = i;
                }
            }
            if (at < 0 && !now.isEmpty()) {
                at = 0;
            }
            if (at >= 0) {
                table.setRowSelectionInterval(at, at);
                table.scrollRectToVisible(table.getCellRect(at, 0, true));
            }
            cards.show(middle, now.isEmpty() ? EMPTY : TABLE);
            room(wide);
            if (kept && picked != null) {
                act(selected());
                compareAgain();
                return;
            }
        } finally {
            filling = false;
        }
        pick();
    }

    /** Reads the messages of the picked row and shows them next to the exchange in use. */
    void pick() {
        int mine = ++turn;
        R r = selected();
        picked = null;
        act(r);
        if (r == null) {
            against = current();
            compare.show(against, use(against), null, "");
            return;
        }
        ui.background("history-row", () -> new Exchange[] {read(r)}, x -> {
            if (mine != turn) {
                return;
            }
            picked = x[0];
            act(r);
            against = current();
            compare.show(against, use(against), picked, picked == null ? when(r) + ", không đọc được nội dung" : when(r));
        });
    }

    /** What is in use may be another one now. */
    void compareAgain() {
        Exchange now = current();
        R r = selected();
        if (r != null && picked != null && !same(now, against)) {
            against = now;
            compare.show(now, use(now), picked, when(r));
        }
    }

    private static boolean same(Exchange a, Exchange b) {
        return a == b || a != null && b != null && a.request() == b.request() && a.response() == b.response() && a.timeMs() == b.timeMs();
    }

    private static String use(Exchange x) {
        return x == null || x.response() == null ? "chưa có" : (x.timeMs() == 0 ? "" : time(x.timeMs()) + ", ")
                + (x.by() == null ? themythofcrawl.app.Engine.CRAWL_ACCOUNT : x.by());
    }

    static String time(long ms) {
        if (ms <= 0) {
            return "";
        }
        ZonedDateTime t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
        return (t.toLocalDate().equals(LocalDate.now()) ? TODAY : DAY).format(t);
    }

    final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        transient List<R> rows = List.of();

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns == null ? 0 : columns.length;
        }

        @Override
        public String getColumnName(int c) {
            return columns[c].name();
        }

        @Override
        public Object getValueAt(int r, int c) {
            return c == pathColumn ? path(rows.get(r)) : value(rows.get(r), c);
        }
    }

    private final class Cell implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private final MarkField.Line line = new MarkField.Line();
        private final JLabel text = new JLabel();
        private final javax.swing.border.Border pad = BorderFactory.createEmptyBorder(0, 7, 0, 7);

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            R row = r < model.rows.size() ? model.rows.get(r) : null;
            JComponent out = text;
            c = t.convertColumnIndexToModel(c);
            Theme th = Theme.of(t.getBackground(), t.getForeground());
            String s = v == null ? "" : String.valueOf(v);
            if (c == pathColumn && row != null) {
                int q = s.indexOf('?');
                line.show(ApiMatch.segments(s), marked(row)).tail(q < 0 ? "" : s.substring(q));
                out = line;
            } else {
                text.setText(s);
                boolean note = c == columns.length - 1 && row != null && notable(row), method = columns[c].name().equals("Method"),
                        code = columns[c].name().equals("Mã") && v instanceof Integer, size = columns[c].name().equals("Độ dài");
                text.setFont(note || method ? th.smallBoldFont : code ? th.boldFont : th.baseFont);
                text.setBorder(pad);
                text.setHorizontalAlignment(size ? SwingConstants.RIGHT : SwingConstants.LEADING);
                text.setForeground(code ? th.statusColor((Integer) v) : row != null && bad(row, c) ? th.danger.text() : note ? th.warning.text()
                        : method && !s.isEmpty() ? CellPaint.methodInk(th, s) : size ? th.muted : th.fg);
            }
            String tip = row == null ? null : tip(row, c);
            out.setToolTipText(tip != null ? tip : s.isEmpty() ? null : s);
            out.setOpaque(true);
            out.setBackground(sel ? th.rowPick : row != null && inUse(row) ? th.warning.fill() : AuditRenderer.isHovered(t, r) ? th.hover : th.surface);
            return out;
        }
    }
}
