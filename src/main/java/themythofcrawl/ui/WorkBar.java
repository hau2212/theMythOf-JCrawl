package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.WorkScope;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15 "Đang làm": follows the picked rows of a page and says which branches are being worked on. The rest is shown in
 * grey, or hidden (the old "Tập trung"), or left alone, as the user chose. One line above the tree says so and changes it.
 * Only colours change while going from branch to branch: nothing is rebuilt, scrolled, opened or closed.
 */
final class WorkBar {
    /** What the bar needs from its page. */
    interface Page {
        /** Branches of the picked rows; empty = none in particular. */
        List<String> picked();

        void colours(WorkScope work);

        /** The only branch shown now, or null when all of them are. */
        String only();

        boolean onlyWithSubs();

        void showOnly(String branch, boolean withSubs);

        void showEverything();
    }

    /** Going through rows with the arrow keys must not make the tree flicker. */
    static final int DIM_DELAY_MS = 120;
    /** Hiding moves the rows, so it waits until a double click is over. */
    static final int HIDE_DELAY_MS = 450;

    final JPanel panel;
    private final Engine engine;
    private final BranchTree tree;
    private final Page page;
    private final JLabel title = new JLabel();
    private final BarButton heldLink;
    private final SegmentedToggle mode;
    private final JCheckBox subs = new JCheckBox("Kèm nhánh con", true);
    private final BarButton pin;
    private final BarButton all;
    private final Timer later;
    /** Kept by "Ghim"; null = the work follows the picked rows. */
    private WorkScope pinned;
    /** "Hiện màu tất cả" was pressed; the next picked row starts again. */
    private boolean paused;
    private WorkScope work;
    private boolean compact;

    WorkBar(Engine engine, BranchTree tree, Page page) {
        this.engine = engine;
        this.tree = tree;
        this.page = page;
        later = new Timer(DIM_DELAY_MS, Ui.safe(e -> apply()));
        later.setRepeats(false);

        title.setIcon(Icons.themed(t -> Icons.focus(t.info.text(), 14)));
        title.setIconTextGap(8);
        heldLink = new BarButton("").look(BarButton.Look.TINT, t -> t.danger).glyph(Icons::strategyShield);
        heldLink.addActionListener(Ui.safe(e -> revealHeld()));
        heldLink.setVisible(false);
        mode = new SegmentedToggle(
                new SegmentedToggle.Option("Làm xám phần còn lại", "Vẫn thấy cả cây, chỉ nhánh đang làm có màu", t -> t.info, null),
                new SegmentedToggle.Option("Ẩn phần còn lại", "Chỉ hiện nhánh đang làm", t -> t.info, null))
                .setFixedHeight(Theme.CONTROL).onChange(i -> choose(i == 1 ? WorkScope.Mode.HIDE : WorkScope.Mode.DIM));
        subs.setOpaque(false);
        subs.setToolTipText("Hiện cả các nhánh con; bỏ chọn thì chỉ hiện API nằm ngay trong nhánh này");
        subs.addActionListener(Ui.safe(e -> {
            if (page.only() != null) {
                page.showOnly(page.only(), subs.isSelected());
            }
        }));
        pin = new BarButton("Ghim");
        pin.addActionListener(Ui.safe(e -> togglePin()));
        all = new BarButton("Hiện màu tất cả");
        all.addActionListener(Ui.safe(e -> showAll()));
        all.setToolTipText("Bỏ làm xám / ẩn cho tới khi bạn chọn dòng khác (Esc trong cây)");

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        for (java.awt.Component c : new java.awt.Component[] {heldLink, subs, mode, pin, all}) {
            right.add(c);
        }
        Box middle = Box.createVerticalBox();
        middle.add(Box.createVerticalGlue());
        middle.add(right);
        middle.add(Box.createVerticalGlue());
        panel = new JPanel(new BorderLayout(8, 0)) {
            @Override
            public void updateUI() {
                super.updateUI();
                paintAs(Theme.current());
            }

            @Override
            public Dimension getPreferredSize() {
                return new Dimension(super.getPreferredSize().width, Theme.current().scaled(38));
            }

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(0, getPreferredSize().height);
            }

            private void paintAs(Theme t) {
                setBackground(t.info.fill());
                setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, t.border),
                        BorderFactory.createEmptyBorder(0, 10, 0, 4)));
                if (title != null) {
                    title.setFont(t.boldFont);
                    title.setForeground(t.fg);
                }
            }
        };
        panel.updateUI();
        panel.add(title, BorderLayout.CENTER);
        panel.add(middle, BorderLayout.EAST);
        panel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                fit(panel.getWidth());
            }
        });
        Ui.key(tree.tree, "ESCAPE", this::showAll);
        tree.onRebuilt(this::treeChanged);
        sync();
    }

    private WorkScope.Mode chosen() {
        return WorkScope.Mode.of(engine.config().treeWorkMode);
    }

    /** The picked rows changed because of the user. */
    void selectionChanged() {
        paused = false;
        later.setInitialDelay(chosen() == WorkScope.Mode.HIDE && page.only() == null ? HIDE_DELAY_MS : DIM_DELAY_MS);
        later.restart();
    }

    /** Works out the branches being worked on and shows them. */
    void apply() {
        later.stop();
        WorkScope.Mode m = chosen();
        String only = page.only();
        WorkScope next = pinned != null ? pinned : paused ? null : WorkScope.of(page.picked());
        if (only == null && m == WorkScope.Mode.HIDE && next != null) {
            String one = common(next.paths());
            if (one != null) {
                page.showOnly(one, true);
                only = page.only();
            }
        }
        work = only != null ? WorkScope.of(List.of(only)) : m == WorkScope.Mode.NONE ? null : next;
        page.colours(only != null ? null : work);
        sync();
    }

    /** The deepest branch that contains all of these; null when they have none in common. */
    static String common(List<String> paths) {
        List<String> parts = Hierarchy.split(paths.get(0));
        for (String p : paths) {
            List<String> other = Hierarchy.split(p);
            int n = 0;
            while (n < parts.size() && n < other.size() && parts.get(n).equalsIgnoreCase(other.get(n))) {
                n++;
            }
            parts = parts.subList(0, n);
        }
        return parts.isEmpty() ? null : Hierarchy.join(parts);
    }

    private void choose(WorkScope.Mode m) {
        if (chosen() != m) {
            Config c = engine.config().copy();
            c.treeWorkMode = m.name();
            engine.applyConfig(c);
        }
        paused = false;
        if (m != WorkScope.Mode.HIDE && page.only() != null) {
            page.showEverything();
        }
        apply();
    }

    private void togglePin() {
        if (pinned != null) {
            pinned = null;
        } else {
            pinned = work != null ? work : WorkScope.of(page.picked());
        }
        apply();
    }

    /** Every row in its own colours again, until another row is picked. */
    void showAll() {
        pinned = null;
        paused = true;
        if (page.only() != null) {
            page.showEverything();
        }
        apply();
    }

    private List<PendingRequest> heldElsewhere() {
        WorkScope w = work;
        return w == null ? List.of() : engine.proxyQueue().pending().stream().filter(p -> !w.contains(p.branchName())).toList();
    }

    private void revealHeld() {
        List<PendingRequest> out = heldElsewhere();
        if (out.isEmpty()) {
            return;
        }
        if (page.only() != null) {
            page.showEverything();
            paused = true;
            apply();
        }
        tree.revealHeldNode(out.get(0).id());
    }

    WorkScope work() {
        return work;
    }

    boolean pinned() {
        return pinned != null;
    }

    /** After a rebuild: a branch that is gone (deleted, renamed) can not be worked on any more. */
    private void treeChanged() {
        if (work != null && page.only() == null && work.paths().stream().allMatch(p -> tree.rowOfBranch(Hierarchy.key(p)) == null)) {
            pinned = null;
            apply();
        } else {
            sync();
        }
    }

    /** Puts the current state on the line; also after the tree changed (a request may be waiting somewhere else now). */
    void sync() {
        String only = page.only();
        boolean shown = only != null || chosen() != WorkScope.Mode.NONE;
        if (panel.isVisible() != shown) {
            panel.setVisible(shown);
        }
        if (only != null && (work == null || !work.paths().equals(List.of(only)))) {
            work = WorkScope.of(List.of(only));
        }
        if (work == null) {
            title.setText("Đang làm: tất cả nhánh");
            title.setToolTipText("Chọn một nhánh hoặc một API trong cây: phần còn lại thành xám để dễ tập trung");
        } else {
            List<String> paths = work.paths();
            title.setText("Đang làm: " + (paths.size() == 1 ? Hierarchy.leaf(paths.get(0)) : paths.size() + " nhánh"));
            title.setToolTipText(String.join(" | ", paths));
        }
        int held = heldElsewhere().size();
        heldLink.setVisible(held > 0);
        heldLink.setText(held + (compact ? " chờ duyệt" : " request chờ duyệt ở nhánh khác"));
        heldLink.setToolTipText("Trình duyệt đang đợi các request này. Bấm để tới request đầu tiên.");
        mode.setSelectedIndex(only != null || chosen() == WorkScope.Mode.HIDE ? 1 : 0, false);
        subs.setVisible(only != null);
        subs.setSelected(only == null || page.onlyWithSubs());
        pin.setText(pinned != null ? "Bỏ ghim" : "Ghim");
        pin.setEnabled(pinned != null || work != null);
        pin.setToolTipText(pinned != null ? "Đang giữ nguyên nhánh này; bấm để lại đổi theo dòng bạn chọn"
                : "Giữ nguyên nhánh đang làm khi bấm xem dòng ở nhánh khác");
        all.setEnabled(work != null);
        all.setText(only != null ? "Hiện tất cả" : "Hiện màu tất cả");
    }

    private void fit(int width) {
        boolean narrow = width < Theme.current().scaled(860);
        if (narrow != compact) {
            compact = narrow;
            mode.setOptionText(0, narrow ? "Làm xám" : "Làm xám phần còn lại");
            mode.setOptionText(1, narrow ? "Ẩn" : "Ẩn phần còn lại");
            sync();
        }
    }
}
