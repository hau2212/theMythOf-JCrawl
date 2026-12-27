package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.List;

import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.theme.Theme;

/** V_7.0 "Từng vai trò" of an API: one small square for each role, in the colour of how it fared, so that all of them can be seen on one row. */
final class RoleStrip {
    private RoleStrip() {
    }

    static Color colorOf(Theme th, ApiGroup g, RoleResult r) {
        AuditLevel l = Audit.level(g, r);
        return l == AuditLevel.NONE ? th.dotNone : th.audit(l).base();
    }

    /** V_16.23: the squares, and behind them how many could call it, when there is room for the words. */
    static void paint(Graphics2D g, Theme th, ApiGroup api, int x, int room, int h, boolean dim, String words, Color ink) {
        g.setFont(th.baseFont);
        java.awt.FontMetrics fm = g.getFontMetrics();
        int sq = Math.max(8, th.scaled(10)), step = sq + Math.max(2, th.scaled(3)), all = api.results().size(), gap = all == 0 ? 0 : th.scaled(6), say = fm.stringWidth(words);
        boolean both = !words.isEmpty() && all * step + gap + say <= room;
        if (all == 0 || !both) {
            if (all == 0) {
                CellPaint.text(g, ink, th.baseFont, words, x, h, room);
            } else {
                paint(g, th, api, x, room, h, dim);
            }
            return;
        }
        paint(g, th, api, x, all * step, h, dim);
        CellPaint.text(g, ink, th.baseFont, words, x + all * step + gap, h, say + 2);
    }

    /** When there is no room for all of them, how many are missing is said behind the last one. */
    static void paint(Graphics2D g, Theme th, ApiGroup api, int x, int room, int h, boolean dim) {
        List<RoleResult> all = api.results();
        int sq = Math.max(8, th.scaled(10)), step = sq + Math.max(2, th.scaled(3)), fits = Math.max(0, room / step);
        g.setFont(th.smallFont);
        java.awt.FontMetrics fm = g.getFontMetrics();
        int n = all.size() <= fits ? all.size() : Math.max(0, (room - fm.stringWidth("và 99") - 4) / step);
        for (int i = 0; i < n; i++) {
            g.setColor(dim ? BranchColorPainter.greyLane(th) : colorOf(th, api, all.get(i)));
            g.fillRect(x, (h - sq) / 2, sq, sq);
            x += step;
        }
        if (n < all.size()) {
            g.setColor(th.muted);
            g.drawString("và " + (all.size() - n), x + 4, (h - fm.getHeight()) / 2 + fm.getAscent());
        }
    }
}
