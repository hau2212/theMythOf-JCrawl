package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.Set;

import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: a path of an API on one line, the same in every tree and table. What tells the APIs apart stands out: the last name is
 * bold, a place for a value ({@code {id}}, a number) has a colour of its own, what comes before the last name and the query are quiet.
 */
final class PathPaint {
    private PathPaint() {
    }

    /** {@code quiet}: for the beginning and the query; {@code value}: for places of values. All three the same = one colour for everything. */
    record Ink(Color name, Color quiet, Color value) {
        static Ink one(Color c) {
            return new Ink(c, c, c);
        }

        static Ink of(Theme t, Color name) {
            return new Ink(name, t.muted, t.warning.text());
        }
    }

    /** {@code cut}: from here on the text only says that it was cut, -1 = it is whole. Returns where the next thing can start. */
    static int draw(Graphics2D g, Theme t, Font f, char[] s, int len, int cut, int x, int baseline, Ink ink) {
        FontMetrics fm = g.getFontMetrics(f);
        Font strong = f.equals(t.monoFont) ? t.monoBoldFont : f.isBold() ? f : f.deriveFont(Font.BOLD);
        FontMetrics bold = g.getFontMetrics(strong);
        if (bold.charWidth('m') != fm.charWidth('m')) {        // a bold one that is wider would not fit where the plain one was measured
            strong = f;
            bold = fm;
        }
        int end = cut >= 0 ? Math.min(len, cut) : len, query = end;
        for (int i = 0; i < end; i++) {
            if (s[i] == '?') {
                query = i;
                break;
            }
        }
        int name = lastName(s, query);
        for (int i = 0; i < query; ) {
            int j = i;
            if (s[i] == '/' || s[i] == ' ') {
                j++;
                x = put(g, f, fm, ink.quiet, s, i, j, x, baseline);
            } else {
                while (j < query && s[j] != '/' && s[j] != ' ') {
                    j++;
                }
                boolean slot = value(s, i, j - i);
                x = i == name ? put(g, strong, bold, ink.name, s, i, j, x, baseline) : put(g, f, fm, slot ? ink.value : ink.quiet, s, i, j, x, baseline);
            }
            i = j;
        }
        return put(g, f, fm, ink.quiet, s, query, len, x, baseline);
    }

    /** The same for a path of which it is known which pieces are values ({@code at}, counted from 0); its beginning goes when there is no room. */
    static int line(Graphics2D g, Theme t, String path, Set<Integer> at, int x, int h, int room) {
        Font f = t.monoFont;
        FontMetrics fm = g.getFontMetrics(f);
        if (room < fm.charWidth('m') * 5) {
            return x;
        }
        Ink ink = Ink.of(t, t.fg);
        int q = path.indexOf('?'), whole = q < 0 ? path.length() : q;
        String s = CompareTable.clipLeft(fm.stringWidth(path) > room ? path.substring(0, whole) : path, fm, room);
        if (s.startsWith("...") && s.indexOf('/') > 0 && s.indexOf('/') + 1 < s.length()) {
            s = "..." + s.substring(s.indexOf('/'));                   // whole names only
        }
        char[] c = s.toCharArray();
        int baseline = (h - fm.getHeight()) / 2 + fm.getAscent(), last = pieces(path, whole), cut = s.indexOf('?'), end = cut < 0 ? c.length : cut, first = last - pieces(s, end);
        for (int i = 0, n = -1; i < end; ) {
            int j = i;
            if (c[i] == '/') {
                j++;
                n++;
                x = put(g, f, fm, ink.quiet, c, i, j, x, baseline);
            } else {
                while (j < end && c[j] != '/') {
                    j++;
                }
                x = put(g, f, fm, at.contains(first + n) || value(c, i, j - i) ? ink.value : dots(c, i, j) ? ink.quiet : ink.name, c, i, j, x, baseline);
            }
            i = j;
        }
        return put(g, f, fm, ink.quiet, c, end, c.length, x, baseline);
    }

    private static int pieces(String s, int end) {
        int n = 0;
        for (int i = 0; i < end; i++) {
            n += s.charAt(i) == '/' ? 1 : 0;
        }
        return n;
    }

    /** Where the last name begins that is not the place of a value; -1 = there is none. */
    static int lastName(char[] s, int end) {
        int at = -1;
        for (int i = 0; i < end; ) {
            int j = i;
            while (j < end && s[j] != '/' && s[j] != ' ') {
                j++;
            }
            if (j > i && !value(s, i, j - i) && !dots(s, i, j)) {
                at = i;
            }
            i = j + 1;
        }
        return at;
    }

    /** A name that stands for a value: "{id}", ":id", "*", a number, or something long that is made like an id. */
    static boolean value(char[] s, int from, int len) {
        if (len <= 0) {
            return false;
        }
        char a = s[from], z = s[from + len - 1];
        if (a == '{' && z == '}' || a == '[' && z == ']' || a == '<' && z == '>' || a == '(' && z == ')' || a == ':' || a == '*' && len == 1) {
            return true;
        }
        int digits = 0;
        for (int i = from; i < from + len; i++) {
            char c = s[i];
            if (c >= '0' && c <= '9') {
                digits++;
            } else if (len < 8 || !(c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F' || c == '-')) {
                return false;
            }
        }
        return digits > 0;
    }

    /** The "..." of a path whose beginning found no room. */
    private static boolean dots(char[] s, int from, int to) {
        for (int i = from; i < to; i++) {
            if (s[i] != '.') {
                return false;
            }
        }
        return true;
    }

    private static int put(Graphics2D g, Font f, FontMetrics fm, Color c, char[] s, int from, int to, int x, int baseline) {
        if (to <= from) {
            return x;
        }
        g.setFont(f);
        g.setColor(c);
        g.drawChars(s, from, to - from, x, baseline);
        return x + fm.charsWidth(s, from, to - from);
    }
}
