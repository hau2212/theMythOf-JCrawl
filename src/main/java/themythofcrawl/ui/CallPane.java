package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumnModel;

import themythofcrawl.core.CallDiff;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.14: exchanges of one API in a list, the picked one compared with the one in use, and what can be done with it below. Shared by
 * "Trong Burp history" and "Bản cũ". The list never waits: messages are read on a thread of their own. V_16.23: the list is narrow, each
 * call says where it differs from the one in use, and the two messages have the room.
 */
abstract class CallPane<R> extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final String TABLE = "table", EMPTY = "empty", KEY_WIDTH = "tmoc.ui.calls.w";
    private static final int USUAL = 350, LEAST = 240, AT_ONCE = 24;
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
    /** Lines of words in one row. */
    private final int lines;
    private final JSplitPane split;
    /** Where a call differs from the one in use, by {@link #id}. */
    private final transient Map<Object, String> words = new HashMap<>();
    private volatile int wordsTurn;
    private boolean reading;
    private int divided, put;
    transient ApiGroup api;
    /** The messages of the picked row, null while they are read. */
    transient Exchange picked;
    private transient Exchange against;
    private int turn;
    private boolean filling;

    /** {@code columns}: what is known of a call, each of them drawn by {@link #card}. */
    CallPane(MainPanel ui, String right, GroupTable.Column[] columns, int pathColumn, int lines) {
        super(new BorderLayout());
        this.ui = ui;
        this.columns = columns;
        this.pathColumn = pathColumn;
        this.lines = lines;
        compare = new ComparePane(ui.uiPrefs, "Đang dùng", right);
        model.fireTableStructureChanged();
        Ui.style(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        RowSize.follow(table, () -> table.rowHeight(RowSize.row() * lines - Theme.current().scaled(4)));
        TableColumnModel cm = table.getColumnModel();
        while (cm.getColumnCount() > 1) {
            cm.removeColumn(cm.getColumn(1));       // one cell draws the whole call
        }
        cm.getColumn(0).setCellRenderer(new Cell());
        table.setTableHeader(null);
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
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getViewport().addChangeListener(e -> readWords());
        middle.add(scroll, TABLE);
        middle.add(empty, EMPTY);
        JPanel left = new JPanel(new BorderLayout());
        bar = ListPage.framed(top, t -> t.surface);
        left.add(bar, BorderLayout.NORTH);
        left.add(middle, BorderLayout.CENTER);
        left.add(foot, BorderLayout.SOUTH);
        left.setMinimumSize(new Dimension(Theme.current().scaled(160), 80));
        JPanel r = new JPanel(new BorderLayout());
        r.add(compare, BorderLayout.CENTER);
        r.add(ListPage.framed(actions, t -> t.surface), BorderLayout.SOUTH);
        r.setMinimumSize(new Dimension(Theme.current().scaled(160), 80));
        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, r);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setDividerSize(6);
        split.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                divide();
            }
        });
        left.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                int w = left.getWidth();
                if (w > 0 && split.isShowing() && split.getWidth() == divided && w != put && split.getDividerLocation() == w) {
                    put = w;
                    ui.uiPrefs.set(KEY_WIDTH, String.valueOf(Math.round(w / Theme.current().scale)));
                }
            }
        });
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) {
                divide();                                     // the other list may have been given another width
                readWords();
            }
        });
        add(split, BorderLayout.CENTER);
    }

    /** The line with what narrows the list down. */
    final JComponent bar;

    /** As wide as the user made it, in both lists the same, and never more than what the messages can spare. */
    private void divide() {
        int w = split.getWidth();
        if (w <= 0) {
            return;
        }
        Theme t = Theme.current();
        String own = ui.uiPrefs.get(KEY_WIDTH);
        int wish = t.scaled(own != null && own.matches("\\d{1,5}") ? Integer.parseInt(own) : USUAL);
        divided = w;
        put = Math.min(w * 60 / 100, Math.max(t.scaled(LEAST), Math.min(wish, w * (own == null ? 36 : 60) / 100)));
        split.setDividerLocation(put);
    }

    // ------------------------------------------------------------------ what a kind of list fills in
    abstract Object value(R r, int column);

    abstract String path(R r);

    /** Pieces of the path in violet. */
    abstract Set<Integer> marked(R r);

    /**
     * How a call is drawn.
     *
     * @param method said in front of the path, "" = the one of the API
     * @param note   more about it, before where it differs
     */
    record Card(String time, Integer code, String size, String who, String method, String note, boolean notable) {
    }

    abstract Card card(R r);

    /** Is it the API itself, so that it is worth saying where it differs from what is in use? */
    boolean comparable(R r) {
        return true;
    }

    /** What makes a row the same row after the list was read again. */
    abstract Object id(R r);

    /** The messages, not on the EDT. Null = gone. */
    abstract Exchange read(R r);

    abstract String when(R r);

    boolean inUse(R r) {
        return false;
    }

    String tip(R r) {
        return path(r);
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
            javax.swing.SwingUtilities.invokeLater(this::readWords);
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
            stands(current());
            compare.show(against, use(against), null, "");
            return;
        }
        ui.background("history-row", () -> new Exchange[] {read(r)}, x -> {
            if (mine != turn) {
                return;
            }
            picked = x[0];
            act(r);
            stands(current());
            compare.show(against, use(against), picked, picked == null ? when(r) + ", không đọc được nội dung" : when(r));
        });
    }

    /** What is in use may be another one now. */
    void compareAgain() {
        Exchange now = current();
        R r = selected();
        if (r != null && picked != null && !same(now, against)) {
            stands(now);
            compare.show(now, use(now), picked, when(r));
        }
    }

    /** This one is in use now. What was said about the others was about the one before. */
    private void stands(Exchange now) {
        if (!same(now, against)) {
            words.clear();
            wordsTurn++;
        }
        against = now;
        readWords();
    }

    /** Reads the calls that are seen, a few at a time, to say where they differ from the one in use. */
    private void readWords() {
        Exchange base = against;
        if (reading || api == null || base == null || base.response() == null || !isShowing() || model.rows.isEmpty()) {
            return;
        }
        Rectangle seen = table.getVisibleRect();
        int from = Math.max(0, table.rowAtPoint(new Point(1, seen.y))), to = table.rowAtPoint(new Point(1, seen.y + seen.height));
        List<R> want = new ArrayList<>();
        for (int i = from; i < model.rows.size() && (to < 0 || i <= to) && want.size() < AT_ONCE; i++) {
            R r = model.rows.get(i);
            if (!inUse(r) && comparable(r) && !words.containsKey(id(r))) {
                want.add(r);
            }
        }
        if (want.isEmpty()) {
            return;
        }
        int mine = wordsTurn;
        reading = true;
        ui.background("history-words", () -> {
            Map<Object, String> out = new HashMap<>();
            for (R r : want) {
                if (mine != wordsTurn) {
                    break;
                }
                out.put(id(r), words(base, r));
            }
            return out;
        }, x -> {
            reading = false;
            if (mine == wordsTurn) {
                words.putAll(x);
                table.repaint();
            }
            readWords();
        });
    }

    /** "" = it cannot be read. Not on the EDT. */
    private String words(Exchange base, R r) {
        try {
            Exchange x = read(r);
            if (x == null) {
                return "";
            }
            String s = CallDiff.words(CallDiff.of(Blob.bytesOf(base.request()), Blob.bytesOf(base.response()), Blob.bytesOf(x.request()), Blob.bytesOf(x.response())));
            return s.isEmpty() ? "Giống bản đang dùng" : "Khác " + s;
        } catch (RuntimeException e) {
            return "";                                  // one that cannot be read must not stop the others
        }
    }

    /** What the list says about where this call differs, "" while it is not known. */
    String differs(R r) {
        return words.getOrDefault(id(r), "");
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

    /** Time, code, length and account; below them the path where it is another one, and where the call differs. */
    private final class Cell extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private transient R row;
        private boolean on, over;

        @Override
        public AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public AccessibleRole getAccessibleRole() {
                        return AccessibleRole.LABEL;
                    }
                };
            }
            return accessibleContext;
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            row = r >= 0 && r < model.rows.size() ? model.rows.get(r) : null;
            on = sel;
            over = AuditRenderer.isHovered(t, r);
            String tip = null;
            if (row != null) {
                Card x = card(row);
                tip = Stream.of(x.time() + (x.code() == null ? "" : ", mã " + x.code()) + ", " + x.who(), tip(row), x.note(), differs(row))
                        .filter(s -> s != null && !s.isBlank()).map(s -> Text.shortPath(s, 120)).collect(Collectors.joining(". "));     // no HTML: a path is not ours
            }
            setToolTipText(tip);
            getAccessibleContext().setAccessibleName(tip);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            if (row == null) {
                return;
            }
            Graphics2D g = (Graphics2D) g0.create();
            try {
                draw(g, Theme.current());
            } finally {
                g.dispose();
            }
        }

        private void draw(Graphics2D g, Theme t) {
            CompareTable.quality(g);
            int w = getWidth(), h = getHeight(), edge = t.scaled(12), end = w - t.scaled(10), gap = t.scaled(9), in = t.scaled(4), line = (h - 2 * in) / lines;
            g.setColor(on ? t.rowPick : over ? t.hover : t.surface);
            g.fillRect(0, 0, w, h);
            boolean use = inUse(row);
            if (use) {
                g.setColor(t.warning.base());
                g.fillRect(0, 0, CellPaint.LANE, h);
            }
            CellPaint.rim(g, t, w, h, on, !use);
            Card c = card(row);
            g.translate(0, in);
            int x = CellPaint.text(g, t.fg, t.boldFont, c.time(), edge, line, end - edge) + gap;
            if (c.code() != null) {
                x = CellPaint.text(g, t.statusColor(c.code()), t.boldFont, String.valueOf(c.code()), x, line, end - x) + gap;
            }
            int stop = end;
            if (use) {
                String say = "Đang dùng";
                int wide = g.getFontMetrics(t.smallBoldFont).stringWidth(say) + 2 * t.scaled(CompareTable.CHIP_PAD);
                if (end - wide > x) {
                    CompareTable.chip(g, t.warning, t.smallBoldFont, say, end - wide, line, wide);
                    stop = end - wide - gap;
                }
            }
            int size = g.getFontMetrics(t.baseFont).stringWidth(c.size());
            if (size > 0 && x + size <= stop) {                      // a number that is cut says something else
                x = CellPaint.text(g, t.muted, t.baseFont, c.size(), x, line, stop - x) + gap;
            }
            if (stop - x > t.scaled(30)) {
                CellPaint.text(g, t.muted, t.baseFont, c.who(), x, line, stop - x);
            }
            g.translate(0, line);
            second(g, t, c, use, edge, line, end, gap);
            if (lines > 2) {
                g.translate(0, line);
                CellPaint.text(g, t.muted, t.baseFont, differs(row), edge, line, end - edge);
            }
        }

        /** The path, when it is not the one that is in use, and what is known about the call. */
        private void second(Graphics2D g, Theme t, Card c, boolean use, int x, int line, int end, int gap) {
            String path = path(row), note = c.note(), differs = lines > 2 ? "" : differs(row);
            if (!c.method().isEmpty()) {
                CellPaint.method(g, CellPaint.methodInk(t, c.method()), t, c.method(), x, line, end - x);
                x += g.getFontMetrics(t.smallBoldFont).stringWidth(c.method()) + gap;
            }
            boolean other = !c.method().isEmpty() || against == null || !path.equals(against.path());
            String say = note.isEmpty() ? differs : differs.isEmpty() ? note : note + ". " + differs;
            if (other) {
                say = say.equals("Khác đường dẫn") ? "" : say.replace("Khác đường dẫn, ", "Khác ");         // it stands right there
                int words = g.getFontMetrics(t.baseFont).stringWidth(say), all = end - x, need = g.getFontMetrics(t.monoFont).stringWidth(path) + 1;
                int room = say.isEmpty() ? all : Math.max(all * 45 / 100, Math.min(need, all - gap - words));
                x = PathPaint.line(g, t, path, marked(row), x, line, Math.min(room, need)) + gap;
            }
            CellPaint.text(g, c.notable() ? t.warning.text() : t.muted, t.baseFont, use && say.isEmpty() ? "Bản JCrawl đang giữ" : say, x, line, end - x);
        }
    }
}
