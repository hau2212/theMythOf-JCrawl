package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Graphics;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;

import themythofcrawl.app.Prefs;
import themythofcrawl.core.CallDiff;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.14: two exchanges next to each other. V_16.23: drawn by {@link DiffView}: how many places differ, buttons that go from one to the next,
 * only what differs or everything, and nothing hidden. The same in Burp history, Bản cũ, Khác với lúc crawl and Soạn request. Only text,
 * nothing can be sent here.
 */
final class ComparePane extends JPanel {
    private static final long serialVersionUID = 1L;
    static final String KEY = "tmoc.ui.compare.all";

    /** Whose side it is, with the colour its differences have; the whole of it is in the tooltip. */
    private static final class Side extends JPanel {
        private static final long serialVersionUID = 1L;
        final JLabel name;
        final JLabel when = new JLabel(" ") {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(0, super.getMinimumSize().height);
            }

            @Override
            public void updateUI() {
                super.updateUI();
                setFont(Theme.current().baseFont);
                setForeground(Theme.current().muted);
            }
        };

        Side(String title, Function<Theme, Theme.Token> tone) {
            super(new BorderLayout());
            setOpaque(false);
            name = Ui.bold(title);
            JLabel mark = new JLabel(new Mark(tone));
            OneRow row = new OneRow(28);
            row.left(mark, name).middle(when);
            add(row, BorderLayout.CENTER);
        }

        void say(String s) {
            when.setText(s == null || s.isEmpty() ? " " : s);
            when.setToolTipText(s == null || s.isEmpty() ? null : s);
        }
    }

    private record Mark(Function<Theme, Theme.Token> tone) implements Icon {
        @Override
        public void paintIcon(java.awt.Component c, Graphics g, int x, int y) {
            Theme t = Theme.current();
            Color fill = tone.apply(t).fillStrong(), edge = tone.apply(t).border();
            int s = getIconWidth() - 1;
            g.setColor(fill);
            g.fillRect(x, y, s, s);
            g.setColor(edge);
            g.drawRect(x, y, s, s);
        }

        @Override
        public int getIconWidth() {
            return Theme.current().scaled(12);
        }

        @Override
        public int getIconHeight() {
            return getIconWidth();
        }
    }

    final DiffView view = new DiffView();
    final OneRow bar = new OneRow(Theme.BAR_CALL);
    final JScrollPane scroll = new JScrollPane(view);
    final BarButton up = BarButton.icon(Icons::chevronUp, "Chỗ khác trước đó"), down = BarButton.icon(Icons::chevronDown, "Chỗ khác tiếp theo");
    final SegmentedToggle much = new SegmentedToggle(new SegmentedToggle.Option("Chỉ chỗ khác", "Gom các dòng giống nhau lại, bấm vào để mở", t -> t.accent, null),
            new SegmentedToggle.Option("Tất cả", "Hiện mọi dòng", t -> t.accent, null));
    private final Side left, right;
    private final JLabel count = Ui.bold(" ");
    private final JComponent top;
    private final transient Prefs prefs;
    private transient Exchange a;
    private transient Exchange b;
    private transient CallDiff.Both now;
    private boolean broken;
    private int turn;

    ComparePane(String leftName, String rightName) {
        this(null, leftName, rightName);
    }

    /** @param prefs where "Chỉ chỗ khác" is remembered, for every view of this kind */
    ComparePane(Prefs prefs, String leftName, String rightName) {
        super(new BorderLayout());
        this.prefs = prefs;
        left = new Side(leftName, t -> t.warning);
        right = new Side(rightName, t -> t.accent);
        up.setToolTipText("Chỗ khác trước đó (Shift+F7)");
        down.setToolTipText("Chỗ khác tiếp theo (F7)");
        up.addActionListener(Ui.safe(e -> view.go(-1)));
        down.addActionListener(Ui.safe(e -> view.go(1)));
        for (BarButton x : new BarButton[] {up, down}) {
            x.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        much.setFixedHeight(Theme.CONTROL);
        much.onChange(i -> {
            if (prefs != null) {
                prefs.set(KEY, i == 1 ? "1" : "0");
            }
            view.everything(i == 1);
        });
        view.onChange(this::count);
        bar.left(up, down, count).right(much).fold("much", much);
        JPanel names = new JPanel(new GridLayout(1, 2, 1, 0));
        names.setOpaque(false);
        names.add(left);
        names.add(right);
        JComponent heads = ListPage.framed(names, t -> t.surface);
        scroll.setColumnHeaderView(heads);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        look();
        top = ListPage.framed(bar, t -> t.surfaceAlt);
        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        count();
    }

    private void look() {
        Theme t = Theme.current();
        scroll.getViewport().setBackground(t.surface);
        if (scroll.getColumnHeader() != null) {
            scroll.getColumnHeader().setBackground(t.surface);
        }
    }

    /** V_16.21: the right side is somebody else now. */
    void right(String name) {
        right.name.setText(name);
    }

    /** Null = nothing on that side. EDT. */
    void show(Exchange l, String leftWhen, Exchange r, String rightWhen) {
        a = l;
        b = r;
        left.say(leftWhen);
        right.say(rightWhen);
        much.setSelectedIndex(prefs != null && "1".equals(prefs.get(KEY)) ? 1 : prefs != null ? 0 : much.selectedIndex(), false);
        work();
    }

    private void work() {
        int mine = ++turn;
        Exchange l = a, r = b;
        now = null;                      // what is seen stays until the new one is there
        new SwingWorker<CallDiff.Both, Void>() {
            @Override
            protected CallDiff.Both doInBackground() {
                return CallDiff.of(l == null ? null : Blob.bytesOf(l.request()), l == null ? null : Blob.bytesOf(l.response()),
                        r == null ? null : Blob.bytesOf(r.request()), r == null ? null : Blob.bytesOf(r.response()));
            }

            @Override
            protected void done() {
                if (mine != turn) {
                    return;
                }
                broken = false;
                try {
                    now = get();
                } catch (java.util.concurrent.ExecutionException x) {
                    broken = true;
                    count.setToolTipText(String.valueOf(x.getCause()));
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                }
                view.show(now, much.selectedIndex() == 1);
                count();
            }
        }.execute();
    }

    /** How many places differ, and which of them is looked at. */
    private void count() {
        boolean some = now != null && now.places() > 0;
        count.setText(broken ? "Không so được" : now == null || !now.two() ? " " : !some ? "Hai bản giống nhau"
                : view.place() > 0 ? "Chỗ " + view.place() + " / " + view.places() : now.places() + " chỗ khác" + (now.cut() ? ", chỉ so phần đầu" : ""));
        if (!broken) {
            count.setToolTipText(some ? now.places() + " chỗ khác, " + now.lines() + " dòng" + (now.cut() ? ". Nội dung quá dài nên chỉ so phần đầu" : "") : null);
        }
        top.setVisible(now != null && now.two() || broken);
        for (JComponent c : new JComponent[] {up, down, much}) {
            bar.want(c, some);
        }
        view.getAccessibleContext().setAccessibleDescription(said());
        bar.revalidate();
        bar.repaint();
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (left != null) {
            look();
        }
    }

    // ------------------------------------------------------------------ for tests
    String rightText() {
        return view.whole(true);
    }

    String leftText() {
        return view.whole(false);
    }

    CallDiff.Both shown() {
        return now;
    }

    /** "" while it is compared, and when there is nothing to compare with. */
    String said() {
        return now == null || !now.two() ? "" : now.places() == 0 ? "Hai bản giống nhau" : "Khác " + now.lines() + " dòng, " + now.places() + " chỗ";
    }

    int marks() {
        return now == null ? 0 : now.lines();
    }
}
