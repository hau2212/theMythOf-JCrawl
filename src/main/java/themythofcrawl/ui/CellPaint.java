package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.function.Function;

import javax.swing.JTable;

import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: how one cell of a list is drawn. {@link GroupTable} and the API table share it, so every list of the extension looks the same. */
final class CellPaint {
    /** The edge at the left of a line that has a colour, and of a group row. */
    static final int LANE = 4;

    private CellPaint() {
    }

    static Font font(GroupTable.Cell c, Theme t) {
        return switch (c.look()) {
            case MONO, PATH -> t.monoFont;
            case CHIP, METHOD -> t.smallBoldFont;
            case BOLD, STATUS -> t.boldFont;
            default -> t.baseFont;
        };
    }

    /** The words of the cell when they are cut, null when they stand there in full. */
    static String cut(JTable of, GroupTable.Cell x, int r, int c) {
        String s = x.more().isEmpty() ? x.text() : x.text() + " " + x.more();
        return of.getFontMetrics(font(x, Theme.current())).stringWidth(s) > of.getCellRect(r, c, false).width - 14 ? s : null;
    }

    /** {@code lane}: the colour at the left edge of the row, null = none; {@code on} = picked; {@code faint} = not part of what is being worked on. */
    static void cell(Graphics2D g, JTable of, Theme t, int w, int h, GroupTable.Cell x, int row, int column, Function<Theme, Theme.Token> lane,
                     boolean on, boolean faint) {
        cell(g, of, t, w, h, x, row, column, lane, on, faint, false);
    }

    /** {@code lit}: the browser called it just now. */
    static void cell(Graphics2D g, JTable of, Theme t, int w, int h, GroupTable.Cell x, int row, int column, Function<Theme, Theme.Token> lane,
                     boolean on, boolean faint, boolean lit) {
        g.setColor(on ? t.rowPick : AuditRenderer.isHovered(of, row) ? t.hover : lit ? BranchColorPainter.litGround(t, t.surface) : t.surface);
        g.fillRect(0, 0, w, h);
        Theme.Token k = x.tone() == null ? null : faint ? t.neutral : x.tone().apply(t);
        Color ink = k == null ? faint ? t.muted : t.fg : t.words(k);
        if (column == 0 && lane != null) {
            g.setColor((lit ? t.accent : faint ? t.neutral : lane.apply(t)).base());
            g.fillRect(0, 0, LANE, h);
            g.translate(LANE, 0);
            w -= LANE;
        }
        Font f = font(x, t);
        switch (x.look()) {
            case CHIP -> {
                int end = x.text().isEmpty() ? 7 : CompareTable.chip(g, k == null ? t.neutral : k, f, x.text(), 6, h, w - 8);
                int room = w - end - 7;
                if (!x.more().isEmpty() && (room >= t.scaled(48) || g.getFontMetrics(t.baseFont).stringWidth(x.more()) <= room)) {   // no lone "…"
                    text(g, t.muted, t.baseFont, x.more(), end, h, room);
                }
            }
            case PATH -> path(g, t, faint ? PathPaint.Ink.one(t.muted) : PathPaint.Ink.of(t, ink), f, x.text(), h, w - 14);
            case MONO -> text(g, ink, f, CompareTable.clipLeft(x.text(), g.getFontMetrics(f), w - 14), 7, h, w);
            case DOT -> {
                int d = t.scaled(8);
                g.setColor(k == null ? t.muted : k.base());
                g.fillOval(7, (h - d) / 2, d, d);
                int end = text(g, faint ? t.muted : t.fg, f, x.text(), 7 + d + 7, h, w - d - 20);
                if (!x.more().isEmpty()) {
                    text(g, t.muted, f, x.more(), end + 8, h, w - end - 12);
                }
            }
            case METHOD -> method(g, faint ? t.muted : ink, t, x.text(), 7, h, w - 14);
            case NUMBER -> right(g, k == null ? t.muted : ink, f, x.text(), 7, w - 7, h);
            case STATUS -> text(g, faint ? t.muted : k != null ? ink : t.statusColor(code(x.text())), f, x.text(), 7, h, w - 14);
            case GRIP -> {
                g.setColor(t.muted);
                int d = t.scaled(2), step = t.scaled(5), x0 = (w - d - step) / 2, y0 = (h - d - 2 * step) / 2;
                for (int i = 0; i < 6; i++) {
                    g.fillRect(x0 + i % 2 * step, y0 + i / 2 * step, d, d);
                }
            }
            case SWITCH -> {
                if (!x.text().isEmpty()) {
                    themythofcrawl.ui.kit.ModernToggleSwitch.paintSwitch(g, t, 0, 0, t.scaled(30) + 14, h, x.text().equals("Bật"), false, false, true);
                }
            }
            default -> {
                int end = text(g, ink, f, x.text(), 7, h, w - 14);
                if (!x.more().isEmpty()) {
                    text(g, t.muted, t.baseFont, x.more(), end + (x.text().isEmpty() ? 0 : 8), h, w - end - 12);
                }
            }
        }
        rim(g, t, w, h, on, column == 0 && lane == null);
    }

    /** V_16.23 a method, wherever there is one: coloured words. */
    static void method(Graphics2D g, Color ink, Theme t, String m, int x, int h, int room) {
        text(g, ink, t.smallBoldFont, m, x, h, room);
    }

    /** Several methods at once, or none, have no colour of their own. */
    static Color methodInk(Theme t, String m) {
        return m.isEmpty() || m.indexOf(',') >= 0 || m.indexOf(' ') >= 0 ? t.muted : t.method(m).text();
    }

    /** A number, ending at {@code end}. */
    static void right(Graphics2D g, Color ink, Font f, String s, int from, int end, int h) {
        text(g, ink, f, s, Math.max(from, end - g.getFontMetrics(f).stringWidth(s)), h, end - from + 1);
    }

    private static int code(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The lines around a picked row; the one between two rows is drawn by the table itself. */
    static void rim(Graphics2D g, Theme t, int w, int h, boolean on, boolean edge) {
        if (on) {
            g.setColor(t.rowPickEdge);
            g.drawLine(0, 0, w, 0);
            g.drawLine(0, h - 1, w, h - 1);
            if (edge) {
                g.fillRect(0, 0, 3, h);
            }
        }
    }

    /** Without room the query goes first, then the beginning: the end tells the APIs apart. */
    private static void path(Graphics2D g, Theme t, PathPaint.Ink ink, Font f, String s, int h, int room) {
        FontMetrics fm = g.getFontMetrics(f);
        int q = s.indexOf('?');
        if (q >= 0 && fm.stringWidth(s) > room) {
            String cut = BarButton.clip(s, fm, room);
            s = cut.length() > q + 1 ? cut : s.substring(0, q);
        }
        char[] c = CompareTable.clipLeft(s, fm, room).toCharArray();
        PathPaint.draw(g, t, f, c, c.length, -1, 7, (h - fm.getHeight()) / 2 + fm.getAscent(), ink);
    }

    static int text(Graphics2D g, Color c, Font f, String s, int x, int h, int room) {
        if (room < 8) {
            return x;
        }
        FontMetrics fm = g.getFontMetrics(f);
        g.setFont(f);
        g.setColor(c);
        String say = BarButton.clip(s, fm, room);
        g.drawString(say, x, (h - fm.getHeight()) / 2 + fm.getAscent());
        return x + fm.stringWidth(say);
    }

    /** Where a name is best divided in two lines: behind a space or an underscore, so that the wider half is as narrow as it gets; 0 = nowhere. */
    static int half(String name, FontMetrics fm) {
        int best = 0, least = fm.stringWidth(name);
        for (int i = 1; i < name.length(); i++) {
            char before = name.charAt(i - 1);
            if (before == ' ' || before == '_' || before == '-' || Character.isLowerCase(before) && Character.isUpperCase(name.charAt(i))) {
                int wider = Math.max(fm.stringWidth(name.substring(0, i).stripTrailing()), fm.stringWidth(name.substring(i)));
                if (wider < least) {
                    least = wider;
                    best = i;
                }
            }
        }
        return best;
    }

    /** The name of a column; {@code arrow} 0 = the table is not sorted by it, 1 = small ones first, -1 = big ones first. */
    static void head(Graphics2D g, java.awt.Component on, Theme t, int w, int h, String name, int column, int arrow, boolean right) {
        head(g, on, t, w, h, name, null, column, arrow, right);
    }

    /** {@code under}: a grey line below the name. A name that is too long takes that line too. {@code right}: over numbers. */
    static void head(Graphics2D g, java.awt.Component on, Theme t, int w, int h, String name, String under, int column, int arrow, boolean right) {
        g.setColor(t.surfaceAlt);
        g.fillRect(0, 0, w, h);
        FontMetrics fm = g.getFontMetrics(t.boldFont);
        int room = w - 12 - (arrow != 0 ? t.scaled(14) : 0), y = (h - fm.getHeight()) / 2;
        String first = name, second = under;
        int cut = under == null || fm.stringWidth(name) <= room ? 0 : half(name, fm);
        if (cut > 0) {
            first = name.substring(0, cut).stripTrailing();
            second = name.substring(cut).stripLeading();
        }
        g.setFont(t.boldFont);
        g.setColor(t.muted);
        String s = BarButton.clip(first, fm, room);
        if (second != null) {
            FontMetrics low = g.getFontMetrics(cut > 0 ? t.boldFont : t.smallFont);
            y = (h - fm.getHeight() - low.getHeight()) / 2;
            g.setFont(low.getFont());
            g.setColor(t.muted);
            g.drawString(BarButton.clip(second, low, w - 12), 7, y + fm.getHeight() + low.getAscent());
            g.setFont(t.boldFont);
            g.setColor(t.muted);
        }
        int x = right && second == null ? Math.max(7, w - 7 - fm.stringWidth(s) - (arrow != 0 ? t.scaled(11) + 4 : 0)) : 7;
        g.drawString(s, x, y + fm.getAscent());
        if (arrow != 0) {
            var i = arrow < 0 ? Icons.chevronDown(t.accent.text(), t.scaled(11)) : Icons.chevronUp(t.accent.text(), t.scaled(11));
            i.paintIcon(on, g, x + fm.stringWidth(s) + 4, y + (fm.getHeight() - i.getIconHeight()) / 2);
        }
        g.setColor(t.border);
        g.drawLine(0, h - 1, w, h - 1);
        if (column > 0) {
            g.drawLine(0, 6, 0, h - 8);
        }
    }
}
