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
        final JTextArea text = new JTextArea();
        final JScrollPane scroll = new JScrollPane(text);
        private transient List<String> lines = List.of();
        private transient BitSet marked = new BitSet();

        Column(String title) {
            super(new BorderLayout());
            setOpaque(false);
            name.setText(title);
            JPanel top = Ui.flow(java.awt.FlowLayout.LEFT, name, when);
            top.setBorder(BorderFactory.createEmptyBorder(2, Theme.SPACE_1, 2, Theme.SPACE_1));
            add(top, BorderLayout.NORTH);
            text.setEditable(false);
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
            text.setText(s.text());
            paintMarks();
            text.setCaretPosition(0);
        }

        void paintMarks() {
            text.getHighlighter().removeAllHighlights();
            DefaultHighlighter.DefaultHighlightPainter p = new DefaultHighlighter.DefaultHighlightPainter(Theme.current().warning.fillStrong());
            int at = 0;
            for (int i = 0; i < lines.size(); i++) {
                int n = lines.get(i).length();
                if (marked.get(i)) {
                    try {
                        text.getHighlighter().addHighlight(at, at + n, p);
                    } catch (BadLocationException tooFar) {
                        return;
                    }
                }
                at += n + 1;
            }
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
        // both sides have the same number of lines, so one bar moves both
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
                    c.paintMarks();
                }
            });
        }
    }

    // ------------------------------------------------------------------ for tests
    String rightText() {
        return right.text.getText();
    }

    String leftText() {
        return left.text.getText();
    }

    String said() {
        return count.getText();
    }

    int marks() {
        return right.text.getHighlighter().getHighlights().length;
    }
}
