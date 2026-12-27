package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.List;

import javax.swing.Icon;

import themythofcrawl.core.BranchColors;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: the row that says which branch the APIs below it are in. "Theo nhánh" (a tree), "Theo thời gian" and "Danh sách API" (tables)
 * have the same one: a ground a little darker than the rows, a touch of the colour of the branch, a strip of it at the left edge, a line
 * above and one below. Everything is drawn from here so that the pages can not drift apart. EDT.
 */
final class HeadPaint {
    /** A heading is so much higher than the rows, and its arrow, icon and words begin here. */
    static final int MORE = 6, STRIP = 3, ARROW = 15, ICON_AT = 31, ICON = 18, ICON_GAP = 9;
    static final double TINT = 0.09;
    private static BranchColors.Style style = BranchColors.Style.RAIL_TINT;

    private HeadPaint() {
    }

    /** Settings, Màu của nhánh: for the tables; a tree asks its own workspace. */
    static void style(BranchColors.Style s) {
        style = s;
    }

    /** {@code colour} null or the grey one = no colour in it. */
    static Color ground(Theme th, Theme.Token colour, BranchColors.Style how) {
        Color plain = Theme.mix(th.bg, th.fg, th.dark ? 0.07 : 0.045);
        return colour == null || colour == th.slate || how != BranchColors.Style.RAIL_TINT ? plain : Theme.mix(plain, colour.base(), th.dark ? TINT * 1.5 : TINT);
    }

    /** From edge to edge; {@code first} = nothing is above it. */
    static void back(Graphics2D g, Theme th, Color ground, int w, int top, int h, boolean first) {
        g.setColor(ground);
        g.fillRect(0, top, w, h);
        g.setColor(th.grid);
        g.drawLine(0, top + h - 1, w, top + h - 1);
        if (!first) {
            g.drawLine(0, top, w, top);
        }
    }

    static void strip(Graphics2D g, Theme th, Color c, int top, int h) {
        g.setColor(c);
        g.fillRect(0, top, th.scaled(STRIP), h);
    }

    /** What a table draws of a heading. {@code way}: the branches above it, or other words in front of the name. */
    record Head(String way, String name, String more, String chip, Theme.Token chipTone, Theme.Token tone, Icon icon, boolean grey, boolean closed) {
    }

    /**
     * One heading of a table over all its columns. The clip lets only the part of the cell through; {@code x0} is where the cell begins in
     * the table, {@code whole} how wide the table is.
     */
    static void table(Graphics2D g, Theme th, Head d, int x0, int whole, int w, int h, int gap, boolean first) {
        Theme.Token tone = style == BranchColors.Style.OFF ? null : d.tone;
        Color ground = ground(th, d.grey ? null : tone, style), soft = Theme.ensureContrast(th.muted, ground, 4.5, !th.dark);
        g.setColor(th.surface);
        g.fillRect(0, 0, w, gap);
        back(g, th, ground, w, gap, h - gap, first);
        g.translate(-x0, gap);
        int high = h - gap, x = th.scaled(ICON_AT), space = th.scaled(RowSize.gap() / 2 + 1);
        if (tone != null && x0 == 0) {
            strip(g, th, d.grey ? BranchColorPainter.greyLane(th) : tone.base(), 0, high);
        }
        BranchColorPainter.arrow(g, th, th.scaled(ARROW), high / 2, !d.closed, soft);
        if (d.icon != null) {
            Icon i = d.grey ? Icons.grayed(d.icon, th.bg) : d.icon;
            i.paintIcon(null, g, x, (high - i.getIconHeight()) / 2);
            x += i.getIconWidth() + th.scaled(ICON_GAP);
        }
        FontMetrics bold = g.getFontMetrics(th.branchFont), plain = g.getFontMetrics(th.baseFont);
        int chip = d.chip.isEmpty() ? 0 : g.getFontMetrics(th.smallBoldFont).stringWidth(d.chip) + 32;
        int room = whole - 10 - x - plain.stringWidth(d.more) - 10 - chip, own = bold.stringWidth(d.name);
        if (!d.way.isEmpty() && room - own > th.scaled(60)) {          // the branch itself is never cut before the ones above it
            int from = x;
            x = way(g, th, d.way, soft, x, high, room - own, space);
            room -= x - from;
        }
        x = words(g, d.grey ? soft : th.fg, th.branchFont, d.name, x, high, Math.max(th.scaled(60), room)) + th.scaled(10);
        x = words(g, soft, th.baseFont, d.more, x, high, whole - x) + th.scaled(10);
        if (chip > 0) {
            CompareTable.chip(g, d.grey ? th.neutral : d.chipTone, th.smallBoldFont, d.chip, x, high, whole - x);
        }
    }

    /** The part of a heading over the columns that can be scrolled: no words there. */
    static void rest(Graphics2D g, Theme th, Theme.Token tone, int w, int h, int gap, boolean first) {
        g.setColor(th.surface);
        g.fillRect(0, 0, w, gap);
        back(g, th, ground(th, tone, style), w, gap, h - gap, first);
    }

    /** "A > B > " with an arrowhead between the names; the first ones give way when there is no room. */
    private static int way(Graphics2D g, Theme th, String way, Color soft, int x, int h, int room, int space) {
        FontMetrics fm = g.getFontMetrics(th.baseFont);
        if (!way.endsWith(Hierarchy.SEP)) {
            return words(g, soft, th.baseFont, way, x, h, room);
        }
        List<String> names = Hierarchy.split(way.substring(0, way.length() - Hierarchy.SEP.length()));
        int head = th.scaled(8), from = 0;
        while (from < names.size() && wide(names, from, fm, head + 2 * space) > room) {
            from++;
        }
        for (int i = Math.max(0, from - 1); i < names.size(); i++) {
            x = words(g, soft, th.baseFont, i < from ? "..." : names.get(i), x, h, Integer.MAX_VALUE) + space;
            Icon next = Icons.chevronRight(soft, head);
            next.paintIcon(null, g, x, (h - next.getIconHeight()) / 2 + 1);
            x += head + space;
        }
        return x;
    }

    private static int wide(List<String> names, int from, FontMetrics fm, int between) {
        int w = from == 0 ? 0 : fm.stringWidth("...") + between;
        for (int i = from; i < names.size(); i++) {
            w += fm.stringWidth(names.get(i)) + between;
        }
        return w;
    }

    private static int words(Graphics2D g, Color c, Font f, String s, int x, int h, int room) {
        FontMetrics fm = g.getFontMetrics(f);
        String say = room == Integer.MAX_VALUE ? s : BarButton.clip(s, fm, Math.max(0, room));
        g.setFont(f);
        g.setColor(c);
        g.drawString(say, x, (h - fm.getHeight()) / 2 + fm.getAscent());
        return x + fm.stringWidth(say);
    }
}
