package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;

import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.RowSorter;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.GroupTable.Cell;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: how the API table looks: the same cells as every other list ({@link CellPaint}), and how wide each of its columns may get. */
final class ApiCells {
    /** {@code most} 0 = as wide as there is room. */
    record Col(int model, int width, int least, int most) {
    }

    /** In the order they stand in. */
    static final List<Col> COLUMNS = List.of(
            new Col(GroupTableModel.GID_COL, 56, 48, 90), new Col(GroupTableModel.EXCEL_COL, 78, 50, 150),
            new Col(GroupTableModel.METHOD_COL, 84, 72, 110), new Col(GroupTableModel.HOST_COL, 170, 90, 320),
            new Col(GroupTableModel.URL_COL, 380, 170, 0), new Col(GroupTableModel.PATH_COL, 230, 110, 420),
            new Col(GroupTableModel.STATUS_COL, 58, 48, 80), new Col(GroupTableModel.LENGTH_COL, 76, 66, 110),
            new Col(GroupTableModel.TIME_COL, 92, 78, 130), new Col(GroupTableModel.AUDIT_COL, 310, 130, 420),
            new Col(GroupTableModel.ROLES_COL, 180, 110, 420), new Col(GroupTableModel.TIMES_COL, 92, 84, 120),
            new Col(GroupTableModel.DUP_COL, 150, 90, 240), new Col(GroupTableModel.RESEND_COL, 200, 110, 420),
            new Col(GroupTableModel.SENT_COL, 76, 66, 110), new Col(GroupTableModel.ROLES_TEXT_COL, 210, 110, 320),
            new Col(GroupTableModel.SOURCE_COL, 100, 80, 200), new Col(GroupTableModel.COPIED_COL, 110, 84, 200),
            new Col(GroupTableModel.COPY_COL, 56, 52, 70), new Col(GroupTableModel.GROUP_COL, 110, 100, 150));
    /** Not shown until asked for; the host, the branch and the number come by themselves when they say something. */
    static final int[] HIDDEN = {GroupTableModel.EXCEL_COL, GroupTableModel.HOST_COL, GroupTableModel.PATH_COL, GroupTableModel.ROLES_COL,
        GroupTableModel.TIMES_COL, GroupTableModel.DUP_COL, GroupTableModel.RESEND_COL, GroupTableModel.SENT_COL, GroupTableModel.ROLES_TEXT_COL,
        GroupTableModel.SOURCE_COL, GroupTableModel.COPIED_COL, GroupTableModel.COPY_COL, GroupTableModel.GROUP_COL};

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss"), DAY = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    private final GroupTableModel model;
    /** The colour of the branch of an API. */
    private final Function<ApiGroup, Function<Theme, Theme.Token>> lane;
    private Function<ApiGroup, String> lights = g -> null;

    ApiCells(GroupTableModel model, Function<ApiGroup, Function<Theme, Theme.Token>> lane) {
        this.model = model;
        this.lane = lane;
    }

    /** V_16.24: what an API says that the browser called just now, see {@link Follow#word}. */
    ApiCells lights(Function<ApiGroup, String> w) {
        lights = w;
        return this;
    }

    Cell cell(int r, int c) {
        ApiGroup g = model.at(r);
        if (g == null) {
            return Cell.of("");
        }
        Object v = model.getValueAt(r, c);
        String s = v == null ? "" : String.valueOf(v);
        return switch (c) {
            case GroupTableModel.GID_COL -> Cell.api(g.gid());
            case GroupTableModel.LENGTH_COL -> Cell.length(g.origLength());
            case GroupTableModel.TIMES_COL -> Cell.number(s, null);
            case GroupTableModel.METHOD_COL -> Cell.method(g.method());
            case GroupTableModel.URL_COL -> Cell.path(g.shownPath());
            case GroupTableModel.STATUS_COL -> Cell.status(g.origStatus());
            case GroupTableModel.TIME_COL -> Cell.of(when(g));
            case GroupTableModel.AUDIT_COL -> lights.apply(g) == null ? verdict(g)
                    : new Cell(lights.apply(g), t -> t.accent, GroupTable.Look.CHIP, ApiLook.words(g), null, roles(g));
            case GroupTableModel.EXCEL_COL -> Cell.in(s, model.ofList(g) ? t -> t.success : t -> t.neutral);
            case GroupTableModel.DUP_COL -> Cell.in(s, t -> t.dup);
            case GroupTableModel.ROLES_COL -> Cell.of("");
            case GroupTableModel.HOST_COL, GroupTableModel.PATH_COL, GroupTableModel.SENT_COL, GroupTableModel.ROLES_TEXT_COL, GroupTableModel.SOURCE_COL,
                    GroupTableModel.COPIED_COL, GroupTableModel.GROUP_COL, GroupTableModel.RESEND_COL -> Cell.in(s, t -> t.neutral);
            default -> Cell.of(s);
        };
    }

    /** Whose words are numbers, see {@link Cell#number}. */
    static final java.util.Set<Integer> NUMBERS = java.util.Set.of(GroupTableModel.GID_COL, GroupTableModel.LENGTH_COL, GroupTableModel.TIMES_COL);

    /** How its roles fared; what else there is to know about it stands grey beside it. */
    static Cell verdict(ApiGroup g) {
        Cell c = fared(g);
        return new Cell(c.text(), c.tone(), c.look(), GroupTableModel.beside(g), null, c.tip());
    }

    /** V_16.23, on every page: only what asks for a look is a chip, everything else plain words. */
    static Cell fared(ApiGroup g) {
        return new Cell(ApiLook.words(g), t -> ink(t, g), Audit.level(g).flagged() ? GroupTable.Look.CHIP : GroupTable.Look.PLAIN, "", null, roles(g));
    }

    static Theme.Token ink(Theme t, ApiGroup g) {
        return Audit.level(g) == AuditLevel.NONE ? t.neutral : t.audit(Audit.level(g));
    }

    /** One line for each role, as the tooltip of what is said about the API. */
    static String roles(ApiGroup g) {
        StringBuilder sb = new StringBuilder(Text.apiLabel(g.gid())).append(' ').append(g.method()).append(' ').append(Text.shortPath(g.path(), 70));
        int n = 0;
        for (RoleResult r : g.results()) {
            if (n++ == 14) {
                sb.append("\nvà ").append(g.results().size() - 14).append(" vai trò nữa");
                break;
            }
            sb.append('\n').append(ApiLook.roleWords(g, r));
        }
        return sb.toString();
    }

    /** The time of a call of today, the day and the time of an older one. */
    private static String when(ApiGroup g) {
        if (g.createdMillis() <= 0) {
            return Text.nz(g.created());
        }
        LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(g.createdMillis()), ZoneId.systemDefault());
        return (at.toLocalDate().equals(LocalDate.now()) ? CLOCK : DAY).format(at);
    }

    String tip(JTable t, MouseEvent e) {
        int v = t.rowAtPoint(e.getPoint()), c = t.columnAtPoint(e.getPoint());
        ApiGroup g = v < 0 || c < 0 ? null : model.at(t.convertRowIndexToModel(v));
        if (g == null) {
            return null;
        }
        int col = t.convertColumnIndexToModel(c);
        if (col == GroupTableModel.AUDIT_COL || col == GroupTableModel.ROLES_COL) {
            String more = col == GroupTableModel.AUDIT_COL ? GroupTableModel.beside(g) : "";
            return more.isEmpty() ? roles(g) : roles(g) + "\n" + Character.toUpperCase(more.charAt(0)) + more.substring(1);
        }
        if (col == GroupTableModel.COPY_COL) {
            return "Chép STT và đường dẫn";
        }
        if (col == GroupTableModel.EXCEL_COL && model.ofList(g)) {
            int met = model.met(g);
            return "STT " + g.target().sttText() + " trong file danh sách, dòng " + g.target().line() + (met > 1 ? "\nCó " + met + " API khớp dòng này" : "") + "\nBấm để xem dòng đó";
        }
        String cut = CellPaint.cut(t, cell(t.convertRowIndexToModel(v), col), v, c);
        return cut == null && col == GroupTableModel.DUP_COL && g.dupTotal() > 1 ? "Bấm để xem các lần bắt" : cut;
    }

    // ------------------------------------------------------------------ painting
    final class Paint extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private transient JTable of;
        private int row;
        private int column;
        private boolean on;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            of = t;
            row = r;
            column = c;
            on = sel;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, 20);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            int r = of.convertRowIndexToModel(row), c = of.convertColumnIndexToModel(column);
            ApiGroup g = model.at(r);
            if (g == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g0.create();
            try {
                CompareTable.quality(g2);
                Theme t = Theme.of(of.getBackground(), of.getForeground());
                int h = getHeight();
                CellPaint.cell(g2, of, t, getWidth(), h, cell(r, c), row, column, lane.apply(g), on, !on && model.dimmedAt(r), lights.apply(g) != null);
                if (c == GroupTableModel.COPY_COL) {
                    var i = Icons.copy(t.muted);
                    i.paintIcon(this, g2, 8, (h - i.getIconHeight()) / 2);
                } else if (c == GroupTableModel.ROLES_COL) {
                    RoleStrip.paint(g2, t, g, 7, getWidth() - 14, h, !on && model.dimmedAt(r));
                }
            } finally {
                g2.dispose();
            }
        }
    }

    /** The names of the columns, with the direction on the one it is sorted by. */
    static final class Top extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private final transient java.util.function.IntPredicate numbers;
        private transient JTable of;
        private int column;
        private String name = "";

        /** {@code numbers}: this column, as it stands now, holds numbers. */
        Top(java.util.function.IntPredicate numbers) {
            this.numbers = numbers;
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            of = t;
            column = c;
            name = String.valueOf(v);
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, Theme.current().scaled(28));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            List<? extends RowSorter.SortKey> keys = of.getRowSorter() == null ? List.of() : of.getRowSorter().getSortKeys();
            boolean mine = !keys.isEmpty() && of.convertColumnIndexToView(keys.get(0).getColumn()) == column;
            int arrow = !mine ? 0 : switch (keys.get(0).getSortOrder()) {
                case ASCENDING -> 1;
                case DESCENDING -> -1;
                default -> 0;
            };
            CellPaint.head(g, this, Theme.of(of.getBackground(), of.getForeground()), getWidth(), getHeight(), name, column, arrow, numbers.test(column));
            g.dispose();
        }
    }
}
