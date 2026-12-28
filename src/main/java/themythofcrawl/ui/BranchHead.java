package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.swing.JComponent;
import javax.swing.JLabel;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.PathLine;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: the line above the APIs, the same on "Theo nhánh" and "Bảng API": which branch is shown and how many APIs it has, whether the
 * branches below it count too, and the button that sends all of it. A name before the last one is the way up. Requests that wait in a branch
 * that is not shown are said here too: a browser stands still because of them.
 */
final class BranchHead {
    static final int HEIGHT = 38;

    final JComponent panel;
    final OneRow row = new OneRow(HEIGHT);
    final PathLine path = new PathLine();
    final SegmentedToggle deep = new SegmentedToggle(
            new SegmentedToggle.Option("Chỉ nhánh này", "Chỉ các API nằm ngay trong nhánh này", t -> t.accent, null),
            new SegmentedToggle.Option("Cả nhánh con", "Cả API của các nhánh nằm dưới nhánh này", t -> t.accent, null)).setFixedHeight(28);
    final BarButton send = new BarButton("Gửi cả nhánh").look(BarButton.Look.TINT, t -> t.send).glyph(Icons::send);
    final BarButton waits = new BarButton("").look(BarButton.Look.TINT, t -> t.danger).glyph(Icons::strategyShield);
    /** V_16.24: new APIs the lists did not go to because the user was at work, see {@link Follow}. */
    final BarButton fresh = new BarButton("").look(BarButton.Look.TINT, t -> t.accent).glyph(Icons::aim);
    final LinkButton all = new LinkButton("Xem tất cả", this::everything);
    private final JLabel icon = new JLabel();
    private final MainPanel ui;
    private final Engine engine;
    private final BiConsumer<List<String>, Boolean> show;
    /** Brings the row of a waiting request into sight. */
    private Consumer<PendingRequest> reveal = p -> { };
    private List<String> of = List.of();
    private List<PendingRequest> elsewhere = List.of();

    /** {@code show}: shows these branches (none = all), with the ones below them or without. */
    BranchHead(MainPanel ui, BiConsumer<List<String>, Boolean> show) {
        this.ui = ui;
        this.engine = ui.engine;
        this.show = show;
        deep.setSelectedIndex(1);
        deep.onChange(i -> show.accept(of, i == 1));
        path.onBranch(p -> show.accept(List.of(p), true));
        send.addActionListener(Ui.safe(e -> sendAll()));
        waits.addActionListener(Ui.safe(e -> toWaiting()));
        fresh.addActionListener(Ui.safe(e -> ui.follow.show(this)));
        waits.setToolTipText("Trình duyệt đang đợi các request này. Bấm để xem nhánh của request đầu tiên.");
        all.setToolTipText("Xem mọi nhánh (Esc ở danh sách nhánh)");
        row.left(icon).middle(path).right(fresh, waits, all, deep, send)
                .squeeze("send", send).squeeze("waits", waits).squeeze("fresh", fresh).fold("all", all).fold("deep", deep).fold("send", send);
        row.want(fresh, false);
        panel = ListPage.framed(row, t -> t.surface);
    }

    /** The button for new APIs elsewhere; no words = nothing new. */
    void fresh(String said, String tip) {
        if (!fresh.getText().equals(said) || !said.isEmpty() && !tip.equals(fresh.getToolTipText())) {
            fresh.setText(said);
            fresh.setToolTipText(tip.isEmpty() ? null : tip);
            row.want(fresh, !said.isEmpty());
            row.revalidate();
            row.repaint();
        }
    }

    BranchHead reveal(Consumer<PendingRequest> r) {
        reveal = r;
        return this;
    }

    /** The branches below count too. */
    boolean deep() {
        return deep.selectedIndex() == 1;
    }

    void deep(boolean on) {
        deep.setSelectedIndex(on ? 1 : 0);
    }

    List<String> branches() {
        return of;
    }

    private void everything() {
        show.accept(List.of(), deep());
    }

    /** What is shown now. */
    void show(List<String> branches) {
        of = List.copyOf(branches);
        List<ApiGroup> in = groups();
        String count = in.size() + " API", far = count + ui.progress.now().of(of, deep()).after(in.size());
        if (of.isEmpty()) {
            path.before("").path("Tất cả nhánh").after(far).setToolTipText(null);
            icon.setIcon(Icons.themed(t -> Icons.layers(t.muted, t.scaled(16))));
        } else if (of.size() == 1) {
            String one = of.get(0);
            path.before("").path(one).after(far).setToolTipText(Hierarchy.normalize(one));
            icon.setIcon(Icons.themed(t -> {
                Theme.Token k = ui.treeTab == null || ui.treeTab.tree.look() == null ? t.slate : ui.treeTab.tree.look().iconToken(t, one);
                return Icons.nodeIcon(engine.nodeTypeOf(one), t, t.scaled(16), k);
            }));
        } else {
            path.before(of.size() + " nhánh:").path("").after(String.join(", ", of.stream().map(Hierarchy::leaf).toList()) + ", " + far)
                    .setToolTipText(String.join("\n", of.subList(0, Math.min(12, of.size()))));
            icon.setIcon(Icons.themed(t -> Icons.layers(t.muted, t.scaled(16))));
        }
        row.want(all, !of.isEmpty());
        row.want(deep, !of.isEmpty() && (!deep() || deeper()));
        List<PendingRequest> held = held();
        row.want(send, !of.isEmpty() && (!in.isEmpty() || !held.isEmpty()));
        send.setToolTipText("Gửi " + count + (held.isEmpty() ? "" : " và " + held.size() + " request chờ duyệt") + " của nhánh này tới site, bằng mọi vai trò đang bật");
        elsewhere = of.isEmpty() ? List.of() : engine.proxyQueue().pending().stream().filter(p -> !Hierarchy.within(of, deep(), p.branchName())).toList();
        waits.setText(elsewhere.size() + " chờ duyệt ở nhánh khác");
        row.want(waits, !elsewhere.isEmpty());
        row.revalidate();
        row.repaint();
    }

    /** Again, after something changed. */
    void sync() {
        show(of);
    }

    boolean deeper() {
        for (String b : BranchTree.allBranches(engine, engine.groups())) {
            if (Hierarchy.within(of, true, b) && !Hierarchy.within(of, false, b)) {
                return true;
            }
        }
        return false;
    }

    /** The APIs of what is shown. */
    List<ApiGroup> groups() {
        List<ApiGroup> all = engine.groups();
        return of.isEmpty() ? all : all.stream().filter(g -> Hierarchy.within(of, deep(), g.branch())).toList();
    }

    private List<PendingRequest> held() {
        return engine.proxyQueue().pending().stream().filter(p -> Hierarchy.within(of, deep(), p.branchName())).toList();
    }

    private void sendAll() {
        if (!of.isEmpty()) {
            TreeMenus.sendBranch(ui, groups(), new ArrayList<>(held()));
        }
    }

    private void toWaiting() {
        if (!elsewhere.isEmpty()) {
            PendingRequest first = elsewhere.get(0);
            show.accept(List.of(Hierarchy.normalize(first.branchName())), deep());
            reveal.accept(first);
        }
    }
}
