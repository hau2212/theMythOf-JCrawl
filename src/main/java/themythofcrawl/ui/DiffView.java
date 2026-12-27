package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.JComponent;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

import themythofcrawl.core.CallDiff;
import themythofcrawl.core.CallDiff.Message;
import themythofcrawl.core.CallDiff.Row;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: two calls beside each other, line by line: the left side is yellow where it differs, the right one blue, and only the words that
 * differ are strong. Long lines go on below and both sides stay level. Drawn by itself down to the last letter: no look and feel, and no
 * theme Burp puts on what it finds, has a say in where a line stands. Text can be marked with the mouse and copied. EDT.
 */
final class DiffView extends JComponent implements Scrollable {
    private static final long serialVersionUID = 1L;
    /** Lines shown above and below a place that differs; fewer equal lines than {@link #FOLD_LEAST} in a row are never folded away. */
    private static final int AROUND = 2, FOLD_LEAST = 3;
    private static final int LEAD = 6, PAD = 8;
    private static final Pattern NAME = Pattern.compile("^(\\s*\"(?:[^\"\\\\]++|\\\\.)*+\"\\s*:|[!#$%&'*+.^_`|~0-9A-Za-z-]+:)");

    private enum Kind { HEAD, LINE, FOLD }

    /** One band across both sides. */
    private static final class Item {
        final Kind kind;
        final Message of;
        /** The row of the message; for a fold the first one it stands for, and how many. */
        final int row, many;
        int y, h;
        int[] left = {0}, right = {0};

        Item(Kind kind, Message of, int row, int many) {
            this.kind = kind;
            this.of = of;
            this.row = row;
            this.many = many;
        }

        Row line() {
            return of.rows().get(row);
        }
    }

    /** A letter of one side: the band and how many letters are before it. */
    private record Spot(int item, int at) implements Comparable<Spot> {
        @Override
        public int compareTo(Spot o) {
            return item != o.item ? Integer.compare(item, o.item) : Integer.compare(at, o.at);
        }
    }

    private transient CallDiff.Both d;
    private boolean everything;
    private final transient Set<Object> unfolded = new HashSet<>();
    private transient List<Item> items = List.of();
    /** The first and the last band of every place that differs. */
    private transient List<int[]> places = List.of();
    private int place = -1;
    private int laid = -1, high;
    private transient Object fontsOf;
    private int over = -1;
    private transient Spot from, to;
    private boolean rightSide = true;
    private transient Runnable changed = () -> { };

    DiffView() {
        setFocusable(true);
        setOpaque(true);
        setToolTipText("");
        getAccessibleContext().setAccessibleName("So hai bản");
        Mouse m = new Mouse();
        addMouseListener(m);
        addMouseMotionListener(m);
        Ui.key(this, "ctrl C", () -> copy(marked()));
        Ui.key(this, "ctrl INSERT", () -> copy(marked()));
        Ui.key(this, "ctrl A", this::markAll);
        Ui.key(this, "F7", () -> go(1));
        Ui.key(this, "shift F7", () -> go(-1));
        Ui.key(this, "UP", () -> by(-lineHigh()));
        Ui.key(this, "DOWN", () -> by(lineHigh()));
        Ui.key(this, "PAGE_UP", () -> by(-getVisibleRect().height * 9 / 10));
        Ui.key(this, "PAGE_DOWN", () -> by(getVisibleRect().height * 9 / 10));
        Ui.key(this, "HOME", () -> by(-high));
        Ui.key(this, "END", () -> by(high));
    }

    /** What to do when another place is looked at, or other rows are shown. */
    void onChange(Runnable r) {
        changed = r;
    }

    // ------------------------------------------------------------------ what is shown
    /** Null = nothing. {@code all}: equal lines too. */
    void show(CallDiff.Both both, boolean all) {
        d = both;
        everything = all;
        unfolded.clear();
        place = -1;
        build();
        by(-high);
    }

    void everything(boolean all) {
        if (all == everything && unfolded.isEmpty()) {
            return;
        }
        Point keep = where();
        everything = all;
        unfolded.clear();
        build();
        back(keep);
    }

    private boolean folds() {
        return !everything && d != null && d.two() && d.lines() > 0;
    }

    /** A line of a message that stands at the top of what is seen, to find it again after the bands changed: message, row. */
    private Point where() {
        int i = at(getVisibleRect().y + 1);
        for (int k = Math.max(0, i); k < items.size(); k++) {
            Item x = items.get(k);
            if (x.kind == Kind.LINE) {
                return new Point(x.of == d.request() ? 0 : 1, x.row);
            }
        }
        return null;
    }

    private void back(Point keep) {
        if (keep == null) {
            return;
        }
        for (Item x : items) {
            if ((x.of == d.request() ? 0 : 1) == keep.x && x.kind != Kind.HEAD && x.row + Math.max(1, x.many) > keep.y) {
                scrollRectToVisible(new Rectangle(0, x.y, 1, getVisibleRect().height));
                return;
            }
        }
    }

    private void build() {
        List<Item> l = new ArrayList<>();
        List<int[]> p = new ArrayList<>();
        if (d != null) {
            for (Message m : List.of(d.request(), d.response())) {
                if (m.rows().isEmpty()) {
                    continue;
                }
                l.add(new Item(Kind.HEAD, m, 0, 0));
                add(m, l, p);
            }
        }
        items = l;
        places = p;
        place = Math.min(place, p.size() - 1);
        from = to = null;
        over = -1;
        laid = -1;
        lay();
        revalidate();
        repaint();
        changed.run();
    }

    private void add(Message m, List<Item> l, List<int[]> p) {
        List<Row> rows = m.rows();
        int n = rows.size();
        boolean[] seen = new boolean[n];
        if (folds()) {
            seen[0] = true;                             // which request, which status
            for (int i = 0; i < n; i++) {
                if (rows.get(i).differs()) {
                    Arrays.fill(seen, Math.max(0, i - AROUND), Math.min(n, i + AROUND + 1), true);
                }
            }
        } else {
            Arrays.fill(seen, true);
        }
        for (int i = 0; i < n;) {
            int k = i;
            while (k < n && !seen[k]) {
                k++;
            }
            if (k - i >= FOLD_LEAST) {
                l.add(new Item(Kind.FOLD, m, i, k - i));
                if (!unfolded.contains(key(m, i))) {
                    i = k;
                    continue;
                }
            }
            for (k = Math.max(k, i + 1); i < k; i++) {
                if (rows.get(i).differs()) {
                    if (i == 0 || !rows.get(i - 1).differs()) {
                        p.add(new int[] {l.size(), l.size()});
                    }
                    p.get(p.size() - 1)[1] = l.size();
                }
                l.add(new Item(Kind.LINE, m, i, 0));
            }
        }
    }

    private Object key(Message m, int row) {
        return (m == d.request() ? "a" : "b") + row;
    }

    // ------------------------------------------------------------------ where it stands
    private transient FontMetrics fm;
    private final int[] wide = new int[256];

    private int lineHigh() {
        fonts();
        return fm.getHeight() + Theme.current().scaled(LEAD);
    }

    private void fonts() {
        Theme t = Theme.current();
        if (fontsOf == t.monoFont) {
            return;
        }
        fontsOf = t.monoFont;
        fm = getFontMetrics(t.monoFont);
        for (int i = 0; i < wide.length; i++) {
            wide[i] = fm.charWidth(i);
        }
        laid = -1;
    }

    private int wide(int c) {
        return c < wide.length ? wide[c] : fm.charWidth(c);
    }

    private int gutter() {
        int most = 0;
        for (Item x : items) {
            most = Math.max(most, x.of.rows().size());
        }
        return Theme.current().scaled(2 * PAD) + Math.max(2, String.valueOf(most).length()) * wide['0'];
    }

    private int gutter;

    /** Where the right side begins. */
    private int middle() {
        return (getWidth() + 1) / 2;
    }

    private int room(boolean right) {
        return (right ? getWidth() - middle() : middle() - 1) - gutter - Theme.current().scaled(PAD);
    }

    private void lay() {
        fonts();
        int w = getWidth();
        if (w == laid) {
            return;
        }
        laid = w;
        gutter = gutter();
        int line = lineHigh(), l = room(false), r = room(true), y = 0, head = Theme.current().scaled(28);
        for (Item x : items) {
            x.y = y;
            if (x.kind == Kind.LINE) {
                Row q = x.line();
                x.left = breaks(q.left(), l);
                x.right = breaks(q.right(), r);
                x.h = Math.max(x.left.length, x.right.length) * line;
            } else {
                x.h = x.kind == Kind.HEAD ? head : Math.max(line, Theme.current().scaled(26));
            }
            y += x.h;
        }
        high = y;
    }

    private static final int[] ONE = {0};

    /** Where each row of a line begins. */
    private int[] breaks(String s, int room) {
        if (s == null || w0(s) <= room || room < 4 * wide['m']) {
            return ONE;
        }
        int[] out = new int[8];
        int n = 1, x = 0, good = -1, after = 0;                   // the last place where words end, and how wide what follows it is
        for (int i = 0; i < s.length();) {
            int c = s.codePointAt(i), w = wide(c);
            if (x + w > room && x > 0) {
                if (n == out.length) {
                    out = Arrays.copyOf(out, n * 2);
                }
                boolean words = good > out[n - 1] && after <= room / 2;
                out[n++] = words ? good : i;
                x = words ? after : 0;
                good = -1;
                after = 0;
            }
            x += w;
            after += w;
            i += Character.charCount(c);
            if (c == ' ' || c == ';' || c == ',' || c == '&' || c == '/' || c == '?') {
                good = i;
                after = 0;
            }
        }
        return n == 1 ? ONE : Arrays.copyOf(out, n);
    }

    private int w0(String s) {
        return width(s, 0, s.length());
    }

    private int width(String s, int from, int to) {
        int x = 0;
        for (int i = from; i < to;) {
            int c = s.codePointAt(i);
            x += wide(c);
            i += Character.charCount(c);
        }
        return x;
    }

    @Override
    public void setBounds(int x, int y, int w, int h) {
        boolean other = w != getWidth();
        Point keep = other && laid > 0 ? where() : null;
        super.setBounds(x, y, w, h);
        if (other) {
            lay();
            if (h != high) {
                SwingUtilities.invokeLater(() -> {
                    revalidate();
                    SwingUtilities.invokeLater(() -> back(keep));
                });
            }
        }
    }

    @Override
    public Dimension getPreferredSize() {
        fonts();
        lay();
        return new Dimension(Theme.current().scaled(480), Math.max(high, 1));
    }

    /** The band at this height, -1 = none. */
    private int at(int y) {
        int lo = 0, hi = items.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            Item x = items.get(mid);
            if (y < x.y) {
                hi = mid - 1;
            } else if (y >= x.y + x.h) {
                lo = mid + 1;
            } else {
                return mid;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------ from place to place
    int places() {
        return places.size();
    }

    /** The place that is looked at, from 1; 0 = none yet. */
    int place() {
        return place + 1;
    }

    void go(int step) {
        if (places.isEmpty()) {
            return;
        }
        place = place < 0 ? step > 0 ? 0 : places.size() - 1 : Math.floorMod(place + step, places.size());
        lay();
        Item first = items.get(places.get(place)[0]), last = items.get(places.get(place)[1]);
        int h = getVisibleRect().height, tall = last.y + last.h - first.y, above = Math.max(0, Math.min((h - tall) / 2, h / 3));
        scrollRectToVisible(new Rectangle(0, Math.max(0, first.y - above), 1, h));
        repaint();
        changed.run();
    }

    private void by(int dy) {
        Rectangle v = getVisibleRect();
        scrollRectToVisible(new Rectangle(v.x, Math.max(0, Math.min(v.y + dy, Math.max(0, high - v.height))), 1, v.height));
    }

    // ------------------------------------------------------------------ painting
    @Override
    protected void paintComponent(Graphics g0) {
        Theme t = Theme.current();
        lay();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            CompareTable.quality(g);
            Rectangle c = g.getClipBounds();
            g.setColor(t.surface);
            g.fillRect(c.x, c.y, c.width, c.height);
            Spot a = from == null || to == null ? null : from.compareTo(to) <= 0 ? from : to, b = a == from ? to : from;
            int[] now = place < 0 || place >= places.size() ? null : places.get(place);
            for (int i = Math.max(0, at(Math.max(0, c.y))); i < items.size() && items.get(i).y < c.y + c.height; i++) {
                Item x = items.get(i);
                switch (x.kind) {
                    case HEAD -> head(g, t, x);
                    case FOLD -> fold(g, t, x, i == over);
                    default -> {
                        side(g, t, x, i, false, rightSide ? null : a, rightSide ? null : b);
                        side(g, t, x, i, true, rightSide ? a : null, rightSide ? b : null);
                        if (now != null && i >= now[0] && i <= now[1]) {
                            g.setColor(t.accent.solidFill());
                            g.fillRect(0, x.y, t.scaled(3), x.h);
                        }
                    }
                }
            }
            g.setColor(t.border);
            int from = Math.max(c.y, 0), to = Math.min(c.y + c.height, high);
            for (int i = Math.max(0, at(from)); i < items.size() && items.get(i).y < to; i++) {
                Item x = items.get(i);
                if (x.kind == Kind.LINE) {
                    g.fillRect(middle() - 1, x.y, 1, x.h);
                }
            }
        } finally {
            g.dispose();
        }
    }

    private static String places(Message m, boolean two) {
        return !two ? "" : m.places() == 0 ? "giống nhau" : m.places() + " chỗ khác";
    }

    private void head(Graphics2D g, Theme t, Item x) {
        g.setColor(t.surfaceAlt);
        g.fillRect(0, x.y, getWidth(), x.h);
        g.setColor(t.border);
        g.fillRect(0, x.y + x.h - 1, getWidth(), 1);
        if (x.y > 0) {
            g.fillRect(0, x.y, getWidth(), 1);
        }
        g.setFont(t.boldFont);
        g.setColor(t.fg);
        FontMetrics f = g.getFontMetrics();
        int base = x.y + (x.h - f.getHeight()) / 2 + f.getAscent(), at = t.scaled(PAD + 4);
        String name = x.of == d.request() ? "Request" : "Response";
        g.drawString(name, at, base);
        at += f.stringWidth(name) + t.scaled(PAD);
        g.setFont(t.baseFont);
        g.setColor(t.muted);
        g.drawString(places(x.of, d.two()), at, base);
    }

    private boolean isOpen(Item x) {
        return unfolded.contains(key(x.of, x.row));
    }

    private void fold(Graphics2D g, Theme t, Item x, boolean hot) {
        g.setColor(hot ? t.hover : t.surfaceAlt);
        g.fillRect(0, x.y, getWidth(), x.h);
        int size = t.scaled(12), at = t.scaled(PAD + 4);
        javax.swing.Icon ic = isOpen(x) ? Icons.chevronDown(t.muted, size) : Icons.chevronRight(t.muted, size);
        ic.paintIcon(this, g, at, x.y + (x.h - ic.getIconHeight()) / 2);
        g.setFont(t.baseFont);
        g.setColor(t.muted);
        FontMetrics f = g.getFontMetrics();
        g.drawString(x.many + " dòng giống nhau", at + size + t.scaled(6), x.y + (x.h - f.getHeight()) / 2 + f.getAscent());
    }

    private void side(Graphics2D g, Theme t, Item x, int index, boolean right, Spot a, Spot b) {
        Row r = x.line();
        String s = right ? r.right() : r.left();
        int x0 = right ? middle() : 0, w = right ? getWidth() - middle() : middle() - 1, line = lineHigh();
        Theme.Token tone = right ? t.accent : t.warning;
        Graphics2D q = (Graphics2D) g.create(x0, x.y, w, x.h);
        try {
            if (s == null) {
                if (r.differs()) {                             // nothing stands here
                    q.setColor(t.surfaceAlt);
                    q.fillRect(0, 0, w, x.h);
                }
                return;
            }
            if (r.differs()) {
                q.setColor(tone.fill());
                q.fillRect(0, 0, w, x.h);
            }
            q.setFont(t.monoFont);
            int up = t.scaled(LEAD) / 2, base = up + fm.getAscent();
            String no = String.valueOf(right ? r.rightNo() : r.leftNo());
            q.setColor(t.muted);
            q.drawString(no, gutter - t.scaled(PAD) - no.length() * wide['0'], base);
            int[] at = right ? x.right : x.left, bits = right ? r.rightBits() : r.leftBits();
            int first = a == null || index < a.item || index > b.item ? -1 : index == a.item ? a.at : 0, last = first < 0 ? -1 : index == b.item ? b.at : s.length();
            Color[] ink = new Color[3];
            int[] ends = inks(t, x, r, right, s, ink);
            Rectangle seen = q.getClipBounds();                // a page in one line is thousands of rows high
            for (int k = Math.max(0, seen.y / line - 1); k < at.length && k * line < seen.y + seen.height; k++) {
                int from = at[k], to = k + 1 < at.length ? at[k + 1] : s.length(), y = k * line;
                for (int i = 0; i < bits.length; i += 2) {
                    int p = Math.max(from, bits[i]), e = Math.min(to, bits[i + 1]);
                    if (p < e) {
                        q.setColor(tone.fillStrong());
                        int at0 = gutter + width(s, from, p) - 1, wide0 = width(s, p, e) + 2;
                        q.fillRect(at0, y + 1, wide0, line - 2);
                        q.setColor(tone.base());                 // seen without its colour too
                        q.fillRect(at0, y + line - 1 - t.scaled(2), wide0, t.scaled(2));
                    }
                }
                int p = Math.max(from, first), e = Math.min(to, last);
                if (first >= 0 && p < e) {
                    q.setColor(t.selectionBg);
                    q.fillRect(gutter + width(s, from, p), y, width(s, p, e), line);
                }
                letters(q, s, from, to, gutter, y + base, ink, ends, first, last, t.selectionFg);
            }
        } finally {
            q.dispose();
        }
    }

    /** In which colour the letters are: up to {@code ends[0]} in the first one, up to {@code ends[1]} in the second one, the rest in the third. */
    private int[] inks(Theme t, Item x, Row r, boolean right, String s, Color[] ink) {
        Arrays.fill(ink, t.fg);
        boolean top = (right ? r.rightNo() : r.leftNo()) == 1;
        int gap = s.indexOf(' ');
        if (top && x.of == d.request() && gap > 0) {
            ink[0] = t.method(s.substring(0, gap)).text();
            return new int[] {gap, gap};
        }
        if (top && gap > 0) {
            int end = s.indexOf(' ', gap + 1), to = end < 0 ? s.length() : end;
            String code = s.substring(gap + 1, to);
            if (code.matches("\\d{3}")) {
                ink[1] = t.statusColor(Integer.parseInt(code));
                return new int[] {gap, to};
            }
            return new int[] {0, 0};
        }
        Matcher m = NAME.matcher(s);
        if (m.find()) {
            ink[0] = t.accent.text();
            return new int[] {m.end(), m.end()};
        }
        return new int[] {0, 0};
    }

    private void letters(Graphics2D g, String s, int from, int to, int x, int y, Color[] ink, int[] ends, int first, int last, Color picked) {
        for (int i = from; i < to;) {
            boolean in = first >= 0 && i >= first && i < last;
            int end = to;
            for (int stop : new int[] {ends[0], ends[1], first, last}) {
                end = stop > i ? Math.min(end, stop) : end;
            }
            g.setColor(in ? picked : i < ends[0] ? ink[0] : i < ends[1] ? ink[1] : ink[2]);
            x = draw(g, s, i, end, x, y);
            i = end;
        }
    }

    /** Letters outside the usual ones each at their own place: that is how the rows were counted. */
    private int draw(Graphics2D g, String s, int from, int to, int x, int y) {
        int plain = from;
        for (int i = from; i < to;) {
            int c = s.codePointAt(i), n = Character.charCount(c);
            if (c >= wide.length) {
                if (plain < i) {
                    g.drawString(s.substring(plain, i), x, y);
                    x += width(s, plain, i);
                }
                int e = i + n;
                while (e < to && Character.getType(s.codePointAt(e)) == Character.NON_SPACING_MARK) {
                    e += Character.charCount(s.codePointAt(e));
                }
                g.drawString(s.substring(i, e), x, y);
                x += width(s, i, e);
                i = e;
                plain = e;
            } else {
                i += n;
            }
        }
        if (plain < to) {
            g.drawString(s.substring(plain, to), x, y);
            x += width(s, plain, to);
        }
        return x;
    }

    // ------------------------------------------------------------------ marking and copying
    private Spot spot(int px, int py) {
        lay();
        if (items.isEmpty()) {
            return null;
        }
        int i = py < 0 ? 0 : at(py);
        if (i < 0) {
            i = items.size() - 1;
        }
        Item x = items.get(i);
        String s = x.kind != Kind.LINE ? null : rightSide ? x.line().right() : x.line().left();
        if (s == null) {
            return new Spot(i, 0);
        }
        int[] at = rightSide ? x.right : x.left;
        int k = Math.max(0, Math.min(at.length - 1, (py - x.y) / lineHigh())), to = k + 1 < at.length ? at[k + 1] : s.length();
        int left = px - (rightSide ? middle() : 0) - gutter, p = at[k];
        while (p < to) {
            int c = s.codePointAt(p), w = wide(c);
            if (left < w / 2) {
                break;
            }
            left -= w;
            p += Character.charCount(c);
        }
        return new Spot(i, p);
    }

    private String said(int item) {
        Item x = items.get(item);
        return x.kind != Kind.LINE ? null : rightSide ? x.line().right() : x.line().left();
    }

    /** What is marked, without the empty places that only keep both sides level. */
    String marked() {
        if (from == null || to == null || from.equals(to)) {
            return "";
        }
        Spot a = from.compareTo(to) <= 0 ? from : to, b = a == from ? to : from;
        StringBuilder out = new StringBuilder();
        boolean any = false;
        for (int i = a.item; i <= b.item && i < items.size(); i++) {
            String s = said(i);
            if (s == null) {
                continue;
            }
            int p = i == a.item ? Math.min(a.at, s.length()) : 0, e = i == b.item ? Math.min(b.at, s.length()) : s.length();
            out.append(any ? "\n" : "").append(s, Math.min(p, e), e);
            any = true;
        }
        return out.toString();
    }

    private void markAll() {
        if (!items.isEmpty()) {
            int last = items.size() - 1;
            from = new Spot(0, 0);
            to = new Spot(last, said(last) == null ? 0 : said(last).length());
            repaint();
        }
    }

    void mark(boolean right, int fromItem, int fromAt, int toItem, int toAt) {
        rightSide = right;
        from = new Spot(fromItem, fromAt);
        to = new Spot(toItem, toAt);
        repaint();
    }

    private static void copy(String s) {
        if (!s.isEmpty()) {
            Ui.copyToClipboard(s);
        }
    }

    /** All of one side, folded or not. */
    String whole(boolean right) {
        List<String> out = new ArrayList<>();
        for (Message m : d == null ? List.<Message>of() : List.of(d.request(), d.response())) {
            if (!out.isEmpty() && !m.rows().isEmpty()) {
                out.add("");
            }
            for (Row r : m.rows()) {
                if ((right ? r.right() : r.left()) != null) {
                    out.add(right ? r.right() : r.left());
                }
            }
        }
        return String.join("\n", out);
    }

    private void menu(MouseEvent e) {
        int i = at(e.getY());
        String line = i < 0 ? null : said(i), some = marked();
        ClusterMenu m = ClusterMenu.popup().cluster(Theme.Cluster.ARRANGE);
        m.item("Chép phần đang chọn", (c, n) -> Icons.copy(c), "Ctrl+C", !some.isEmpty(), () -> copy(some));
        m.item("Chép dòng này", (c, n) -> Icons.copy(c), null, line != null && !line.isEmpty(), () -> copy(line == null ? "" : line));
        m.item(rightSide ? "Chép cả bên phải" : "Chép cả bên trái", (c, n) -> Icons.copy(c), null, d != null, () -> copy(whole(rightSide)));
        m.cluster(Theme.Cluster.VIEW);
        m.item("Chỗ khác tiếp theo", Icons::chevronDown, "F7", places.size() > 0, () -> go(1));
        m.item("Chỗ khác trước đó", Icons::chevronUp, "Shift+F7", places.size() > 0, () -> go(-1));
        m.menu().show(this, e.getX(), e.getY());
    }

    private final class Mouse extends MouseAdapter {
        @Override
        public void mousePressed(MouseEvent e) {
            requestFocusInWindow();
            int i = at(e.getY());
            boolean right = e.getX() >= middle();
            if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                if (right != rightSide) {
                    rightSide = right;
                    from = to = null;
                    repaint();
                }
                popup(e);
                return;
            }
            if (!SwingUtilities.isLeftMouseButton(e)) {
                return;
            }
            if (i >= 0 && items.get(i).kind == Kind.FOLD) {
                turn(items.get(i));
                return;
            }
            if (right != rightSide || !e.isShiftDown() || from == null) {
                rightSide = right;
                from = spot(e.getX(), e.getY());
            }
            to = spot(e.getX(), e.getY());
            if (e.getClickCount() == 2) {
                word();
            } else if (e.getClickCount() >= 3 && to != null && said(to.item) != null) {
                from = new Spot(to.item, 0);
                to = new Spot(to.item, said(to.item).length());
            }
            repaint();
        }

        private void popup(MouseEvent e) {
            if (e.isPopupTrigger()) {
                menu(e);
            }
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            popup(e);
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            if (from == null || !SwingUtilities.isLeftMouseButton(e)) {
                return;
            }
            to = spot(e.getX(), e.getY());
            scrollRectToVisible(new Rectangle(0, e.getY() - lineHigh(), 1, 2 * lineHigh()));
            repaint();
        }

        @Override
        public void mouseMoved(MouseEvent e) {
            hover(at(e.getY()));
        }

        @Override
        public void mouseExited(MouseEvent e) {
            hover(-1);
        }

        private void hover(int i) {
            int now = i >= 0 && items.get(i).kind == Kind.FOLD ? i : -1;
            if (now != over) {
                over = now;
                setCursor(now < 0 ? Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR) : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                repaint();
            }
        }
    }

    /** The value or the word that was clicked twice. */
    private void word() {
        String s = to == null ? null : said(to.item);
        if (s == null || s.isEmpty()) {
            return;
        }
        int p = Math.min(to.at, s.length() - 1), a = p, b = p;
        while (a > 0 && part(s.charAt(a - 1)) && part(s.charAt(p))) {
            a--;
        }
        while (b < s.length() && part(s.charAt(b))) {
            b++;
        }
        from = new Spot(to.item, a);
        to = new Spot(to.item, Math.max(b, Math.min(s.length(), p + 1)));
    }

    private static boolean part(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || Character.isSurrogate(c);
    }

    private void turn(Item x) {
        Object k = key(x.of, x.row);
        if (!unfolded.remove(k)) {
            unfolded.add(k);
        }
        Rectangle v = getVisibleRect();
        int off = x.y - v.y;
        build();
        for (Item y : items) {
            if (y.kind == Kind.FOLD && y.of == x.of && y.row == x.row) {
                scrollRectToVisible(new Rectangle(0, Math.max(0, y.y - off), 1, v.height));
            }
        }
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = at(e.getY());
        return i >= 0 && items.get(i).kind == Kind.FOLD ? isOpen(items.get(i)) ? "Bấm để thu lại" : "Bấm để xem" : null;
    }

    // ------------------------------------------------------------------ in a scroll pane
    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(Theme.current().scaled(480), Theme.current().scaled(240));
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle v, int orientation, int direction) {
        return lineHigh();
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle v, int orientation, int direction) {
        return Math.max(lineHigh(), v.height * 9 / 10);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() > getPreferredSize().height;
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                private static final long serialVersionUID = 1L;

                @Override
                public AccessibleRole getAccessibleRole() {
                    return AccessibleRole.TEXT;
                }
            };
        }
        return accessibleContext;
    }

    // ------------------------------------------------------------------ for tests
    /** Every band that is shown: "Request|1 chỗ khác", "5 dòng giống nhau", or both sides of a line. */
    List<String> bands() {
        lay();
        return items.stream().map(x -> x.kind == Kind.HEAD ? (x.of == d.request() ? "Request|" : "Response|") + places(x.of, d.two()) : x.kind == Kind.FOLD ? x.many + " dòng giống nhau"
                : x.line().left() + "|" + x.line().right()).toList();
    }

    Rectangle band(int i) {
        lay();
        Item x = items.get(i);
        return new Rectangle(0, x.y, getWidth(), x.h);
    }

    /** Is every row of every line inside its half? */
    boolean inside() {
        lay();
        for (Item x : items) {
            for (boolean right : new boolean[] {false, true}) {
                String s = x.kind != Kind.LINE ? null : right ? x.line().right() : x.line().left();
                int[] at = right ? x.right : x.left;
                for (int k = 0; s != null && k < at.length; k++) {
                    int e = k + 1 < at.length ? at[k + 1] : s.length();
                    if (width(s, at[k], e) > room(right) && s.codePointCount(at[k], e) > 1 && room(right) >= 4 * wide['m']) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
