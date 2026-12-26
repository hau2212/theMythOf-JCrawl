package themythofcrawl.ui.kit;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import javax.accessibility.AccessibleRole;

import themythofcrawl.ui.theme.FontManager;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22: a sentence whose important words are bold: "Đang chặn: POST, PUT tới mọi host". On a bar it takes one line and ends with dots, elsewhere it
 * breaks between words ({@link #heightAt}).
 */
public final class Sentence extends Drawn implements OneRow.Elastic {
    private static final long serialVersionUID = 1L;

    private record Word(String s, boolean bold, boolean glued) {
    }

    private final boolean oneLine;
    private transient List<Word> words = List.of();
    private transient Function<Theme, java.awt.Color> ink = t -> t.fg;
    private String all = "";

    public Sentence(boolean oneLine) {
        super(AccessibleRole.LABEL);
        this.oneLine = oneLine;
        if (oneLine) {
            javax.swing.ToolTipManager.sharedInstance().registerComponent(this);
        }
    }

    public Sentence ink(Function<Theme, java.awt.Color> c) {
        ink = c;
        repaint();
        return this;
    }

    /** Plain, bold, plain, bold... */
    public Sentence say(String... parts) {
        List<Word> l = new ArrayList<>();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            for (String w : parts[i].split("(?<= )")) {
                if (!w.isEmpty()) {
                    l.add(new Word(w, i % 2 == 1, !s.isEmpty() && s.charAt(s.length() - 1) != ' '));
                    s.append(w);
                }
            }
        }
        if (!l.equals(words)) {
            words = List.copyOf(l);
            all = s.toString();
            getAccessibleContext().setAccessibleName(all);
            revalidate();
            repaint();
        }
        return this;
    }

    public String text() {
        return all;
    }

    private static Font font(Theme t, Word w) {
        return w.bold ? t.boldFont : t.baseFont;
    }

    private int width(Theme t) {
        int w = 0;
        for (Word x : words) {
            w += getFontMetrics(font(t, x)).stringWidth(x.s);
        }
        return w;
    }

    private int high(Theme t) {
        return Math.max(getFontMetrics(t.baseFont).getHeight(), getFontMetrics(t.boldFont).getHeight());
    }

    /** What stands in one line each: words that are not parted by a space stay together. */
    private List<List<Word>> lines(Theme t, int width) {
        List<List<Word>> out = new ArrayList<>(List.of(new ArrayList<>()));
        int at = 0;
        for (int i = 0; i < words.size();) {
            int end = i + 1, w = 0;
            while (end < words.size() && words.get(end).glued) {
                end++;
            }
            for (int k = i; k < end; k++) {
                w += getFontMetrics(font(t, words.get(k))).stringWidth(k == end - 1 ? words.get(k).s.stripTrailing() : words.get(k).s);
            }
            if (at > 0 && at + w > width) {
                out.add(new ArrayList<>());
                at = 0;
            }
            for (int k = i; k < end; k++) {
                out.get(out.size() - 1).add(words.get(k));
                at += getFontMetrics(font(t, words.get(k))).stringWidth(words.get(k).s);
            }
            i = end;
        }
        return out;
    }

    public int heightAt(int width) {
        Theme t = Theme.current();
        return lines(t, width).size() * high(t);
    }

    @Override
    public Dimension getPreferredSize() {
        Theme t = Theme.current();
        Insets in = getInsets();
        int w = getWidth() - in.left - in.right;
        return new Dimension(width(t) + 1 + in.left + in.right, (oneLine || w <= 0 ? high(t) : heightAt(w)) + in.top + in.bottom);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(leastWidth(), getPreferredSize().height);
    }

    @Override
    public int leastWidth() {
        return Math.min(bestWidth(), Theme.current().scaled(120));
    }

    @Override
    public int bestWidth() {
        Insets in = getInsets();
        return width(Theme.current()) + 1 + in.left + in.right;
    }

    /** All of it when it is cut. */
    @Override
    public String getToolTipText() {
        String tip = super.getToolTipText();
        return tip != null ? tip : oneLine && getWidth() < bestWidth() ? all : null;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Theme t = Theme.current();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            FontManager.applyTextHints(g);
            g.setColor(ink.apply(t));
            Insets in = getInsets();
            int room = getWidth() - in.left - in.right, h = high(t);
            if (oneLine) {
                line(g, t, words, in.left, (getHeight() - h) / 2, room);
                return;
            }
            int y = in.top;
            for (List<Word> l : lines(t, room)) {
                line(g, t, l, in.left, y, room);
                y += h;
            }
        } finally {
            g.dispose();
        }
    }

    private void line(Graphics2D g, Theme t, List<Word> l, int x, int y, int room) {
        int whole = 0;
        for (Word w : l) {
            whole += g.getFontMetrics(font(t, w)).stringWidth(w.s);
        }
        int dots = g.getFontMetrics(t.baseFont).stringWidth("..."), end = x + room;
        boolean cut = oneLine && whole > room + 1;
        for (Word w : l) {
            FontMetrics fm = g.getFontMetrics(font(t, w));
            g.setFont(font(t, w));
            int n = fm.stringWidth(w.s);
            if (cut && x + n > end - dots) {
                g.drawString(BarButton.clip(w.s, fm, Math.max(dots, end - x)), x, y + fm.getAscent());
                return;
            }
            g.drawString(w.s, x, y + fm.getAscent());
            x += n;
        }
    }
}
