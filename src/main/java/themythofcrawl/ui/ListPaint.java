package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.List;
import java.util.function.Function;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.table.TableCellRenderer;

import themythofcrawl.project.ApiList;
import themythofcrawl.project.Columns;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.ProjectData.Row;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: how the table of the APIs looks: rows under the coloured row of their group, and a header with the progress of each account. */
final class ListPaint {
    /** White space above a group, the lane along its rows. */
    static final int GAP = 8, LANE = 5, PAD = 8;

    private final ListTable of;

    ListPaint(ListTable of) {
        this.of = of;
    }

    static Theme theme(JTable t) {
        return Theme.of(t.getBackground(), t.getForeground());
    }

    // ------------------------------------------------------------------ pieces to click
    /** Where each piece of a cell is drawn; the drawing and the mouse both ask here. */
    static int[][] lay(List<ListCells.Piece> pieces, FontMetrics words, FontMetrics small, int width) {
        int[][] at = new int[pieces.size()][];
        int links = 0;
        for (ListCells.Piece p : pieces) {
            links += p.look() == ListCells.Look.LINK ? words.stringWidth(p.text()) + 12 : 0;
        }
        int x = PAD, end = width - PAD;
        for (int i = 0; i < at.length; i++) {
            ListCells.Piece p = pieces.get(i);
            int w;
            if (p.look() == ListCells.Look.LINK) {
                w = Math.min(words.stringWidth(p.text()), Math.max(0, end - x));
            } else {
                boolean badge = p.look() == ListCells.Look.BADGE;
                w = Math.min(badge ? small.stringWidth(p.text()) + 12 : words.stringWidth(p.text()), Math.max(0, end - x - links));    // what can be done stays in sight
            }
            at[i] = new int[] {x, w};
            x += w + (w == 0 ? 0 : 12);
            links -= p.look() == ListCells.Look.LINK ? words.stringWidth(p.text()) + 12 : 0;
        }
        return at;
    }

    // ------------------------------------------------------------------ cells
    final class Cell extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private transient JTable table;
        private int row, column;
        private boolean on, focus;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            table = t;
            row = r;
            column = c;
            on = sel && of.row(r) != null;
            focus = focused && on;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, 20);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                CompareTable.quality(g);
                Theme t = theme(table);
                boolean frozen = table == of.fixed;
                ApiList.Group head = of.group(row);
                if (head != null) {
                    group(g, t, head, frozen);
                    return;
                }
                Row r = of.row(row);
                if (r == null) {
                    return;
                }
                int w = getWidth(), h = getHeight();
                g.setColor(on ? t.rowPick : of.hovered(row) ? t.hover : t.surface);
                g.fillRect(0, 0, w, h);
                String col = of.column(table, column);
                int left = frozen && column == 0 ? LANE : 0;
                if (left > 0) {
                    g.setColor(lane(t, r));
                    g.fillRect(0, 0, of.view() == ApiList.View.FILE ? 3 : LANE, h);
                }
                cell(g, t, r, col, left);
                if (on) {
                    g.setColor(t.rowPickEdge);
                    g.drawLine(left, 0, w, 0);
                    g.drawLine(left, h - 1, w, h - 1);
                }
                if (focus && table.isFocusOwner() && of.settable(r, col)) {      // F2 is about this one
                    g.drawRect(1, 1, w - 3, h - 3);
                }
            } finally {
                g.dispose();
            }
        }

        private Color lane(Theme t, Row r) {
            if (of.view() != ApiList.View.FILE) {
                return of.lane(t, row);
            }
            return !of.facts().list.wrong(r).isEmpty() ? t.danger.base() : !r.source.inList() ? t.dup.base() : CoverageStats.never(r) ? t.neutral.base() : t.success.base();
        }

        private void group(Graphics2D g, Theme t, ApiList.Group k, boolean frozen) {
            int gap = row == 0 ? 0 : t.scaled(GAP), w = getWidth(), h = getHeight();
            Theme.Token tone = of.tone(t, k);
            g.setColor(t.surface);
            g.fillRect(0, 0, w, h);
            g.setColor(of.hovered(row) ? tone.fillStrong() : tone.fill());
            g.fillRect(0, gap, w, h - gap);
            g.setColor(tone.base());
            g.fillRect(0, gap, w, 2);
            if (!frozen) {
                return;
            }
            if (column == 0) {
                g.fillRect(0, gap, LANE, h - gap);
            }
            Rectangle me = table.getCellRect(row, column, true);
            g.translate(-me.x, gap);
            int x = LANE + PAD, high = h - gap;
            Icon open = of.closed(k) ? Icons.chevronRight(t.muted, t.scaled(12)) : Icons.chevronDown(t.muted, t.scaled(12));
            open.paintIcon(this, g, x, (high - open.getIconHeight()) / 2 + 1);
            x += t.scaled(20);
            if (!k.branch().isEmpty()) {
                Icon i = of.icon(t, k, t.scaled(14));
                i.paintIcon(this, g, x, (high - i.getIconHeight()) / 2 + 1);
                x += t.scaled(20);
            }
            int end = table.getWidth() - PAD;
            String count = k.rows().size() + " API", look = k.look() == 0 ? "" : k.look() + " cần xem";
            int need = g.getFontMetrics(t.baseFont).stringWidth(count) + 20 + (look.isEmpty() ? 0 : g.getFontMetrics(t.smallFont).stringWidth(look) + 22);
            x = words(g, t.fg, t.boldFont, k.title(), x, high + 2, Math.max(40, end - x - need)) + 10;
            x = words(g, t.muted, t.baseFont, count, x, high + 2, end - x) + 10;
            if (!look.isEmpty()) {
                CompareTable.chip(g, t.danger, t.smallFont, look, x, high + 2, end - x);
            }
        }

        private void cell(Graphics2D g, Theme t, Row r, String col, int left) {
            int w = getWidth(), h = getHeight(), room = w - 2 * PAD;
            String l = ListCells.letter(col);
            if (l != null) {
                account(g, t, ListCells.said(r, l), room);
                return;
            }
            switch (col) {
                case Columns.STT -> words(g, r.sttTwice ? t.warning.text() : r.source.inList() ? t.fg : t.dup.text(), t.baseFont, r.stt, left + PAD, h, room - left);
                case Columns.METHOD -> CompareTable.chip(g, r.method.contains(",") || r.method.isEmpty() ? t.neutral : t.method(r.method), t.smallBoldFont,
                        r.method.isEmpty() ? "mọi" : r.method, 4, h, w - 4);
                case Columns.PATH -> path(g, t, r.path, r.hosts.size() > 1 || !of.oneHost() ? r.host : "");
                case Columns.QA -> asked(g, t, ListCells.asked(r), room);
                case Columns.BUGS -> {
                    int n = ListCells.bugs(r);
                    if (n > 0) {
                        icon(g, t, Icons::warn, t.danger, String.valueOf(n), room);
                    }
                }
                case ListCells.STATE -> state(g, t, r);
                case Columns.BAC -> words(g, t.danger.text(), t.baseFont, ListCells.text(r, col, of.facts()), PAD, h, room);
                case ListCells.APIS, ApiList.MET, Columns.HOST, Columns.TESTER, Columns.TESTED_AT, Columns.FOUND, Columns.SOURCE ->
                    words(g, t.muted, t.baseFont, ListCells.text(r, col, of.facts()), PAD, h, room);
                default -> words(g, t.fg, t.baseFont, ListCells.text(r, col, of.facts()).replace('\n', ' '), PAD, h, room);
            }
        }

        private void account(Graphics2D g, Theme t, ListCells.Said s, int room) {
            int d = t.scaled(9), y = (getHeight() - d) / 2, x = PAD;
            Theme.Token k = s.tone().apply(t);
            g.setColor(s.ring() ? t.muted : k.base());
            if (s.ring()) {
                g.drawOval(x, y, d - 1, d - 1);
            } else {
                g.fillOval(x, y, d, d);
            }
            x += d + 7;
            x = words(g, s.loud() ? k.text() : s.ring() ? t.muted : t.fg, t.baseFont, s.word(), x, getHeight(), room - d - 7);
            int hand = s.hand() ? t.scaled(12) : 0, end = PAD + room - hand;
            if (!s.detail().isEmpty() && end - x > 24) {
                x = words(g, t.muted, t.baseFont, s.detail(), x + 6, getHeight(), end - x - 6);
            }
            if (hand > 0) {
                Icons.edit(t.muted, hand).paintIcon(this, g, Math.min(x + 6, end), (getHeight() - hand) / 2);
            }
        }

        private void asked(Graphics2D g, Theme t, int[] n, int room) {
            if (n[0] > 0) {
                icon(g, t, Icons::chat, t.warning, String.valueOf(n[0]), room);
            } else if (n[1] > 0) {
                icon(g, t, Icons::chat, t.success, "Đã trả lời", room);
            } else if (n[2] > 0) {
                icon(g, t, Icons::document, t.neutral, String.valueOf(n[2]), room);
            }
        }

        private void icon(Graphics2D g, Theme t, java.util.function.BiFunction<Color, Integer, Icon> glyph, Theme.Token k, String s, int room) {
            int size = t.scaled(14);
            Color c = k == t.neutral ? t.muted : k.text();
            Icon i = glyph.apply(c, size);
            i.paintIcon(this, g, PAD, (getHeight() - i.getIconHeight()) / 2);
            words(g, k == t.danger ? c : t.fg, t.baseFont, s, PAD + size + 6, getHeight(), room - size - 6);
        }

        private void state(Graphics2D g, Theme t, Row r) {
            List<ListCells.Piece> ps = of.state(r);
            FontMetrics words = g.getFontMetrics(t.baseFont);
            int[][] at = lay(ps, words, g.getFontMetrics(t.smallFont), getWidth());
            for (int i = 0; i < at.length; i++) {
                ListCells.Piece p = ps.get(i);
                if (at[i][1] < 14) {
                    continue;
                }
                switch (p.look()) {
                    case BADGE -> CompareTable.chip(g, t.danger, t.smallFont, p.text(), at[i][0], getHeight(), at[i][1] + 1);
                    case LINK -> {
                        words(g, t.accent.text(), t.baseFont, p.text(), at[i][0], getHeight(), at[i][1] + 1);
                        if (of.pointed(row, i)) {
                            g.drawLine(at[i][0], (getHeight() + words.getAscent()) / 2 + 1, at[i][0] + at[i][1], (getHeight() + words.getAscent()) / 2 + 1);
                        }
                    }
                    default -> words(g, p.look() == ListCells.Look.QUIET ? t.muted : t.fg, t.baseFont, p.text(), at[i][0], getHeight(), at[i][1] + 1);
                }
            }
        }

        /** The path with its variables in violet; the host in grey when there are several. */
        private void path(Graphics2D g, Theme t, String path, String host) {
            FontMetrics fm = g.getFontMetrics(t.monoFont), sm = g.getFontMetrics(t.smallFont);
            int room = getWidth() - 2 * PAD, need = host.isEmpty() ? 0 : Math.min(sm.stringWidth(host) + 10, room / 2);
            String s = CompareTable.clipLeft(path, fm, room - need);
            int x = PAD, y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g.setFont(t.monoFont);
            for (int i = 0; i < s.length();) {
                boolean var = s.charAt(i) == '{';
                int z = var ? s.indexOf('}', i) + 1 : s.indexOf('{', i);
                z = z <= i ? s.length() : z;
                String part = s.substring(i, z);
                g.setColor(var ? t.dup.text() : t.fg);
                g.drawString(part, x, y);
                x += fm.stringWidth(part);
                i = z;
            }
            if (need > 0) {
                words(g, t.muted, t.smallFont, host, x + 10, getHeight(), PAD + room - x - 10);
            }
        }
    }

    static int words(Graphics2D g, Color c, Font f, String s, int x, int h, int room) {
        FontMetrics fm = g.getFontMetrics(f);
        String say = room < 8 ? "" : BarButton.clip(s, fm, room);
        g.setFont(f);
        g.setColor(c);
        g.drawString(say, x, (h - fm.getHeight()) / 2 + fm.getAscent());
        return x + fm.stringWidth(say);
    }

    // ------------------------------------------------------------------ header
    final class Head extends JComponent implements TableCellRenderer, ThemedTree.ExtensionRenderer {
        private static final long serialVersionUID = 1L;
        private transient JTable table;
        private int column;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean focused, int r, int c) {
            table = t;
            column = c;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, Theme.current().scaled(of.progress() ? 44 : 32));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            CompareTable.quality(g);
            Theme t = theme(table);
            int w = getWidth(), h = getHeight();
            g.setColor(t.surfaceAlt);
            g.fillRect(0, 0, w, h);
            g.setColor(t.border);
            g.drawLine(0, h - 1, w, h - 1);
            if (column > 0 || table != of.fixed) {
                g.drawLine(0, 7, 0, h - 8);
            }
            String col = of.column(table, column);
            if (col != null) {
                String l = ListCells.letter(col), name = ListCells.header(col, of.facts() == null ? null : of.facts().data, of.view());
                int x = PAD + (table == of.fixed && column == 0 ? LANE : 0), end = w - PAD;
                if (col.equals(of.sortedBy())) {
                    Icon i = of.sortedDown() ? Icons.chevronDown(t.accent.text(), t.scaled(11)) : Icons.chevronUp(t.accent.text(), t.scaled(11));
                    i.paintIcon(this, g, end - i.getIconWidth(), ((l != null ? h / 2 + 2 : h) - i.getIconHeight()) / 2);
                    end -= i.getIconWidth() + 4;
                }
                if (l != null && of.facts() != null) {
                    account(g, t, of.facts().list.stats().account(l), name, x, end, w, h);
                } else {
                    words(g, t.fg, t.boldFont, name, x, h, end - x);
                }
            }
            g.dispose();
        }

        /** "A Quản lý" over a bar and "20/26". */
        private void account(Graphics2D g, Theme t, CoverageStats.Account a, String name, int x, int end, int w, int h) {
            int top = h / 2 + 2, dot = name.indexOf(" · ");
            String letter = dot < 0 ? name : name.substring(0, dot);
            int at = words(g, t.fg, t.boldFont, letter, x, top + 2, end - x);
            if (dot > 0) {
                words(g, t.fg, t.baseFont, name.substring(dot + 3), at + 6, top + 2, end - at - 6);
            }
            String n = a.text();
            FontMetrics fm = g.getFontMetrics(t.smallFont);
            int bar = Math.max(0, w - PAD - x - fm.stringWidth(n) - 8), y = top + (h - top) / 2 - t.scaled(4), thick = t.scaled(5);
            g.setFont(t.smallFont);
            g.setColor(t.muted);
            g.drawString(n, w - PAD - fm.stringWidth(n), y + thick / 2 + fm.getAscent() / 2 - 1);
            if (bar > 20) {
                g.setColor(t.neutral.border());
                g.fillRoundRect(x, y, bar, thick, thick, thick);
                g.setColor(t.success.base());
                g.fillRoundRect(x, y, a.of() == 0 ? 0 : Math.max(a.called() == 0 ? 0 : thick, bar * a.called() / a.of()), thick, thick, thick);
            }
        }
    }

    /** Chip colours: the dot in front of the words. */
    static Function<Theme, Theme.Token> tone(String chip) {
        return switch (chip) {
            case ApiList.LOOK, ApiList.WRONG -> t -> t.danger;
            case ApiList.ASKED, ApiList.DIFF -> t -> t.warning;
            case ApiList.OUTSIDE -> t -> t.dup;
            case ApiList.DENIED -> t -> t.slate;
            default -> t -> t.neutral;
        };
    }
}
