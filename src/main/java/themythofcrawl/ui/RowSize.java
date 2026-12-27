package themythofcrawl.ui;

import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.JTree;
import javax.swing.JViewport;
import javax.swing.Timer;

import themythofcrawl.core.TreeSpacing;
import themythofcrawl.ui.kit.ThemedTable;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: how high a row is, in the list of branches and in every table: one measure ("Hiển thị", Khoảng cách), so that no page
 * looks tighter than the one next to it. A table asks for it with {@link #follow} and hears of it again when the user changes it. EDT.
 */
final class RowSize {
    private static final String KEY = "tmoc.rowSize";
    /** Who follows. Weak: a dialog that was closed takes its table with it; what is to be done lies on the table itself. */
    private static final Set<JComponent> FOLLOWERS = Collections.newSetFromMap(new WeakHashMap<>());
    private static TreeSpacing.Size now = TreeSpacing.NORMAL.size;
    /** What the user is trying out with a slider or with Ctrl and the wheel; saved a moment after the last change. */
    private static TreeSpacing.Size trying;
    private static boolean wheel;
    private static Keeper keeper;
    private static final Timer QUIET = new Timer(350, e -> keep());

    static {
        QUIET.setRepeats(false);
    }

    /** Who saves what the user settled on. */
    interface Keeper {
        void keep(TreeSpacing.Size size, boolean byWheel);
    }

    private RowSize() {
    }

    /** The height of one row, in the pixels of this screen. */
    static int row() {
        return Theme.current().scaled(now.row());
    }

    /** A heading over rows is a little higher than they are. */
    static int head() {
        return Theme.current().scaled(now.row() + HeadPaint.MORE);
    }

    /** The air above a heading, and between the names on it. */
    static int gapPx() {
        return Theme.current().scaled(now.gap());
    }

    static int gap() {
        return now.gap();
    }

    /** All rows of this table are as high as everywhere else, now and when that changes. */
    static void follow(ThemedTable t) {
        follow(t, () -> t.rowHeight(row()));
    }

    /** Like {@link #follow(ThemedTable)} for a table whose rows are not all of one height. */
    static void follow(JComponent c, Runnable apply) {
        c.putClientProperty(KEY, apply);
        synchronized (FOLLOWERS) {
            FOLLOWERS.add(c);
        }
        apply.run();
    }

    /** What the workspace that is open says; every table follows at once, also those that are not on the screen now. */
    static void use(TreeSpacing.Size size) {
        if (trying == null) {
            apply(size);
        }
    }

    /** The size the trees and tables have on the screen; {@code saved} is what the setting says. */
    static TreeSpacing.Size shown(TreeSpacing.Size saved) {
        return trying == null ? saved : trying;
    }

    static void keeper(Keeper k) {
        keeper = k;
        trying = null;
        QUIET.stop();
    }

    /** Shows it everywhere now, and saves it when nothing changes any more. */
    static void attempt(TreeSpacing.Size size, boolean byWheel) {
        if (keeper == null) {
            return;
        }
        trying = size;
        wheel = byWheel;
        apply(size);
        QUIET.restart();
    }

    /** Saves what is being tried out, without waiting for the moment of rest. */
    static void keep() {
        QUIET.stop();
        TreeSpacing.Size s = trying;
        trying = null;
        if (s != null && keeper != null) {
            keeper.keep(s, wheel);
        }
    }

    /** Ctrl and the wheel over rows: higher or lower rows, on every page. False when {@code view} has no such rows. */
    static boolean turn(Component view, double notches) {
        if (!(view instanceof JComponent c) || !(c.getClientProperty(KEY) instanceof Runnable) || keeper == null) {
            return false;
        }
        int by = notches < 0 ? 2 : -2;
        attempt(new TreeSpacing.Size(now.row() + by, now.indent(), now.gap()), true);
        return true;
    }

    private static void apply(TreeSpacing.Size size) {
        if (size.equals(now)) {
            return;
        }
        now = size;
        List<JComponent> all;
        synchronized (FOLLOWERS) {
            all = new ArrayList<>(FOLLOWERS);
        }
        for (JComponent c : all) {
            if (c.getClientProperty(KEY) instanceof Runnable r) {
                staying(c, r);
            }
        }
    }

    /** The row at the top of the view is still there afterwards. */
    private static void staying(JComponent c, Runnable change) {
        JViewport v = c.isShowing() && c.getParent() instanceof JViewport p ? p : null;
        int y = v == null ? 0 : v.getViewPosition().y, row = v == null || y == 0 ? -1 : rowAt(c, y);
        int off = row < 0 ? 0 : y - top(c, row);
        change.run();
        if (row >= 0) {
            v.validate();
            int most = Math.max(0, v.getViewSize().height - v.getExtentSize().height);
            v.setViewPosition(new Point(v.getViewPosition().x, Math.max(0, Math.min(most, top(c, row) + off))));
        }
    }

    private static int rowAt(JComponent c, int y) {
        return c instanceof JTree t ? t.getClosestRowForLocation(0, y) : c instanceof JTable t ? t.rowAtPoint(new Point(0, y)) : -1;
    }

    private static int top(JComponent c, int row) {
        Rectangle r = c instanceof JTree t ? t.getRowBounds(row) : ((JTable) c).getCellRect(row, 0, true);
        return r == null ? 0 : r.y;
    }
}
