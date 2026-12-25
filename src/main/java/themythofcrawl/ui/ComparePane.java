package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.BitSet;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;

import themythofcrawl.core.ExchangeDiff;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.ui.theme.Theme;

/** V_16.14: two exchanges next to each other, what differs in yellow, cookies and tokens hidden. Only text, nothing can be sent here. */
final class ComparePane extends JPanel {
    private static final long serialVersionUID = 1L;

    private static final class Column extends JPanel {
        private static final long serialVersionUID = 1L;
        final JLabel name = Ui.bold("");
        final JLabel when = Ui.muted("");
        final JTextArea text = new JTextArea(new SameHeight());
        final JScrollPane scroll = new JScrollPane(text);
        private transient List<String> lines = List.of();
        private transient BitSet marked = new BitSet();
        private int[] pads = new int[0];

        Column(String title) {
            super(new BorderLayout());
            setOpaque(false);
            name.setText(title);
            JPanel top = Ui.flow(java.awt.FlowLayout.LEFT, name, when);
            top.setBorder(BorderFactory.createEmptyBorder(2, Theme.SPACE_1, 2, Theme.SPACE_1));
            add(top, BorderLayout.NORTH);
            text.setEditable(false);
            text.setLineWrap(true);
            text.getAccessibleContext().setAccessibleName(title);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            Ui.fastScroll(scroll);
            add(scroll, BorderLayout.CENTER);
            look();
        }

        void look() {
            Theme t = Theme.current();
            text.setFont(t.monoSmallFont);
            text.setBackground(t.surface);
            text.setForeground(t.fg);
            text.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_1, Theme.SPACE_2, Theme.SPACE_2, Theme.SPACE_2));
            scroll.getViewport().setBackground(t.surface);
        }

        void set(ExchangeDiff.Side s) {
            lines = s.lines();
            marked = s.marked();
        }

        /** Rows every line takes at this width. The text area says it itself: where it breaks is the business of the look and feel. */
        int[] rows() {
            int[] n = new int[lines.size()];
            java.util.Arrays.fill(n, 1);
            java.awt.Insets in = text.getInsets();
            if (n.length == 0 || text.getWidth() - in.left - in.right < 40) {
                return n;
            }
            write(new int[n.length]);
            double high = text.getFontMetrics(text.getFont()).getHeight();
            try {
                double top = text.modelToView2D(0).getY(), end = top + text.getUI().getRootView(text).getPreferredSpan(javax.swing.text.View.Y_AXIS);
                int at = 0;
                for (int i = 0; i < n.length; i++) {
                    at += lines.get(i).length() + 1;
                    double next = i + 1 < n.length ? text.modelToView2D(at).getY() : end;
                    n[i] = Math.max(1, (int) Math.round((next - top) / high));
                    top = next;
                }
            } catch (BadLocationException never) {
                throw new IllegalStateException(never);
            }
            return n;
        }

        private void write(int[] empty) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < empty.length; i++) {
                b.append(i == 0 ? "" : "\n").append(lines.get(i)).append("\n".repeat(empty[i]));
            }
            String s = b.toString();
            if (!s.equals(text.getText())) {
                text.setText(s);
            }
        }

        /** The lines, each followed by empty ones where it is longer on the other side. */
        void put(int[] mine, int[] all) {
            pads = new int[mine.length];
            for (int i = 0; i < mine.length; i++) {
                pads[i] = all[i] - mine[i];
            }
            write(pads);
            paintMarks();
            text.setCaretPosition(0);
        }

        void paintMarks() {
            text.getHighlighter().removeAllHighlights();
            DefaultHighlighter.DefaultHighlightPainter p = new DefaultHighlighter.DefaultHighlightPainter(Theme.current().warning.fillStrong());
            int at = 0;
            for (int i = 0; i < lines.size() && i < pads.length; i++) {
                int n = lines.get(i).length();
                if (marked.get(i)) {
                    try {
                        text.getHighlighter().addHighlight(at, at + n, p);
                    } catch (BadLocationException tooFar) {
                        return;
                    }
                }
                at += n + 1 + pads[i];
            }
        }
    }

    /**
     * Every row is as high as the next one. By itself a text area changes to another way of drawing as soon as an emoji or a combining letter
     * comes in, and there a row is as high as the font that has the letter: the two sides would drift apart. The letters look the same.
     */
    private static final class SameHeight extends javax.swing.text.PlainDocument {
        private static final long serialVersionUID = 1L;

        SameHeight() {
            java.util.Hashtable<Object, Object> kept = new java.util.Hashtable<>() {
                private static final long serialVersionUID = 1L;

                @Override
                public synchronized Object put(Object key, Object value) {
                    return super.put(key, "i18n".equals(key) ? Boolean.FALSE : value);
                }
            };
            for (Object key : java.util.Collections.list(getDocumentProperties().keys())) {
                kept.put(key, getProperty(key));
            }
            setDocumentProperties(kept);
        }
    }

    private final Column left;
    private final Column right;
    private final JCheckBox open = new JCheckBox("Hiện cookie, token");
    private final JLabel count = Ui.muted("");
    private transient Exchange a;
    private transient Exchange b;
    private int turn;

    ComparePane(String leftName, String rightName) {
        super(new BorderLayout());
        left = new Column(leftName);
        right = new Column(rightName);
        java.awt.event.ComponentAdapter resized = new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (laid != widths()) {
                    float at = right.scroll.getVerticalScrollBar().getValue() / (float) Math.max(1, right.text.getHeight());
                    lay();
                    javax.swing.SwingUtilities.invokeLater(() -> right.scroll.getVerticalScrollBar().setValue(Math.round(at * right.text.getHeight())));
                }
            }
        };
        left.scroll.getViewport().addComponentListener(resized);
        right.scroll.getViewport().addComponentListener(resized);
        // both sides have the same number of rows, so one bar moves both
        left.scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        right.scroll.getVerticalScrollBar().addAdjustmentListener(e -> {
            java.awt.Point at = left.scroll.getViewport().getViewPosition();
            at.y = Math.max(0, Math.min(e.getValue(), left.text.getHeight() - left.scroll.getViewport().getHeight()));
            left.scroll.getViewport().setViewPosition(at);
        });
        left.scroll.addMouseWheelListener(e -> right.scroll.dispatchEvent(javax.swing.SwingUtilities.convertMouseEvent(left.scroll, e, right.scroll)));
        JPanel two = new JPanel(new GridLayout(1, 2, 1, 0));
        two.add(left);
        two.add(right);
        add(two, BorderLayout.CENTER);
        JPanel foot = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        foot.setOpaque(false);
        foot.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_2, 0, Theme.SPACE_2));
        open.setOpaque(false);
        open.setToolTipText("Cookie, token, mật khẩu được che để chụp màn hình cho an toàn");
        foot.add(count, BorderLayout.CENTER);
        foot.add(open, BorderLayout.EAST);
        add(foot, BorderLayout.SOUTH);
        open.addActionListener(Ui.safe(e -> work()));
    }

    private long laid = -1;

    private long widths() {
        return (long) left.scroll.getViewport().getWidth() << 32 | right.scroll.getViewport().getWidth();
    }

    /** V_16.21: long lines go on below, and every line still stands next to its counterpart. */
    private void lay() {
        laid = widths();
        for (Column c : List.of(left, right)) {
            c.text.setSize(c.scroll.getViewport().getWidth(), Math.max(1, c.text.getHeight()));
        }
        int[] l = left.rows(), r = right.rows(), most = new int[Math.max(l.length, r.length)];
        for (int i = 0; i < most.length; i++) {
            most[i] = Math.max(i < l.length ? l[i] : 1, i < r.length ? r[i] : 1);
        }
        left.put(l, most);
        right.put(r, most);
    }

    /** V_16.21: the right side is somebody else now. */
    void right(String name) {
        right.name.setText(name);
        right.text.getAccessibleContext().setAccessibleName(name);
    }

    /** Null = nothing on that side. {@code none}: what to say in place of a missing right side. EDT. */
    void show(Exchange l, String leftWhen, Exchange r, String rightWhen) {
        a = l;
        b = r;
        left.when.setText(leftWhen);
        right.when.setText(rightWhen);
        work();
    }

    private void work() {
        int mine = ++turn;
        Exchange l = a, r = b;
        boolean all = open.isSelected();
        count.setText("");
        new SwingWorker<ExchangeDiff.Both, Void>() {
            @Override
            protected ExchangeDiff.Both doInBackground() {
                return ExchangeDiff.of(l == null ? null : Blob.bytesOf(l.request()), l == null ? null : Blob.bytesOf(l.response()),
                        r == null ? null : Blob.bytesOf(r.request()), r == null ? null : Blob.bytesOf(r.response()), all);
            }

            @Override
            protected void done() {
                if (mine != turn) {
                    return;
                }
                try {
                    ExchangeDiff.Both d = get();
                    left.set(d.left());
                    right.set(d.right());
                    lay();
                    count.setText(l == null || r == null ? "" : d.different() == 0 ? "Hai bản giống nhau" : "Khác " + d.different() + " dòng");
                } catch (java.util.concurrent.ExecutionException x) {
                    count.setText("Không so được: " + x.getCause());
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (left != null) {
            javax.swing.SwingUtilities.invokeLater(() -> {
                for (Column c : List.of(left, right)) {
                    c.look();
                }
                lay();
            });
        }
    }

    // ------------------------------------------------------------------ for tests
    String rightText() {
        return String.join("\n", right.lines);
    }

    String leftText() {
        return String.join("\n", left.lines);
    }

    /** Where every line begins, in pixels from the top: the same on both sides. */
    int[] tops(boolean rightSide) {
        Column c = rightSide ? right : left;
        int[] out = new int[c.lines.size()];
        int at = 0;
        for (int i = 0; i < out.length; i++) {
            try {
                out[i] = (int) c.text.modelToView2D(at).getY();
            } catch (BadLocationException x) {
                throw new IllegalStateException(x);
            }
            at += c.lines.get(i).length() + 1 + c.pads[i];
        }
        return out;
    }

    String said() {
        return count.getText();
    }

    int marks() {
        return right.text.getHighlighter().getHighlights().length;
    }
}
