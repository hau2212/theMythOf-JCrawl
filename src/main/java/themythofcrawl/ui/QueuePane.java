package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSplitPane;
import javax.swing.Timer;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.core.RawHttp;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.Sentence;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.22: the requests that wait at the Proxy. At the left they are chosen, at the right the one that is looked at can be changed, one row of buttons
 * says how many requests it is about. A new request, or one whose time runs out, never changes what a click in the next moment does: the buttons rest
 * for half a second when what they are about changes by itself. EDT.
 */
final class QueuePane {
    static final String AUTO = "tmoc.ui.queue.auto";
    private static final int REST_MS = 500;

    final JPanel panel = new JPanel(new BorderLayout());
    final QueueList list;
    final SearchField find = new SearchField("Lọc nhánh, host, đường dẫn", 16);
    final JCheckBox all = new JCheckBox("Chọn hết");
    final BarButton pin = new BarButton("Ghim trên cùng").glyph(Icons::pin);
    final ModernToggleSwitch auto = new ModernToggleSwitch(false);
    final LinkButton edit = new LinkButton("Sửa thiết lập chặn", this::settings);
    final LinkButton turn = new LinkButton("Bật chặn", this::turn);
    final BarButton pretty = new BarButton("Định dạng JSON").glyph(Icons::codeBraces);
    final BarButton back = new BarButton("Về bản gốc").glyph(Icons::undo);
    final BarButton drop = new BarButton("Hủy request").glyph(Icons::error).look(BarButton.Look.TINT, t -> t.danger);
    final JCheckBox push = new JCheckBox("Gửi xong đẩy lên server theo dõi");
    final BarButton keep = new BarButton("Giữ trên cây").glyph(Icons::strategyShield);
    final BarButton quiet = new BarButton("Gửi riêng");
    final BarButton go = new BarButton("Gửi").glyph(Icons::send).look(BarButton.Look.SOLID, t -> t.send);
    final TypedViewer view;
    final Sentence says = new Sentence(true), note = new Sentence(true);
    final JLabel title = Ui.bold("");
    final EmptyState nothing, filtered;

    private final MainPanel ui;
    private final Engine engine;
    private final ProxyInterceptQueue queue;
    private final CardLayout pages = new CardLayout(), rows = new CardLayout();
    private final JPanel middle = new JPanel(pages), left = new JPanel(rows);
    private final JLabel host = Ui.bold("");
    private final Pill method = Pill.badge("", t -> t.neutral);
    /** The button of the empty page: what it does depends on why it is empty. */
    private final javax.swing.JButton start = Ui.solidPrimary("Bật chặn", null, this::begin);
    private final Timer rest = new Timer(REST_MS, e -> sync()), clock = new Timer(1000, e -> tick());
    /** Their time ran out while the user was at them: they can still be sent. */
    private final Set<PendingRequest> late = new LinkedHashSet<>();
    private List<PendingRequest> seen = List.of();
    private PendingRequest shown;
    private final OneRow who = new OneRow(Theme.BAR_PAGE);
    private JPanel foot;

    /** @param pinned hears whether the window is to stay on top; null = there is no window that could */
    QueuePane(MainPanel ui, Consumer<Boolean> pinned) {
        this.ui = ui;
        engine = ui.engine;
        queue = engine.proxyQueue();
        view = new TypedViewer(ui.host.requestViewer(true));
        list = new QueueList(b -> ui.treeTab.tree.look().tokenOf(Theme.current(), b), this::picked);
        nothing = new EmptyState(t -> Icons.strategyShield(t.muted, 32), "", "", start);
        filtered = new EmptyState(t -> Icons.search(t.muted, 32), "Không request nào khớp ô lọc", "Các request khác vẫn đang chờ.",
                Ui.secondaryBtn("Bỏ lọc", null, () -> find.setText("")));
        rest.setRepeats(false);
        build(pinned);
        wire(pinned);
        refresh();
        rest.stop();
        sync();
    }

    // ------------------------------------------------------------------ what it is made of
    private void build(Consumer<Boolean> pinned) {
        OneRow top = new OneRow(Theme.BAR_TOP).left(title).right(pin);
        top.want(pin, pinned != null);
        JLabel shield = new JLabel(Icons.themed(t -> Icons.strategyShield(engine.gate().on() ? t.warning.text() : t.muted, 16)));
        JLabel autoWords = Ui.plain("Tự mở cửa sổ này");
        auto.getAccessibleContext().setAccessibleName("Tự mở cửa sổ này khi có request mới");
        auto.setToolTipText("Có request mới bị giữ thì cửa sổ này tự hiện ra");
        OneRow gate = new OneRow(Theme.BAR_PAGE).left(shield).middle(says).right(turn, edit, autoWords, auto).fold("auto", autoWords, auto).fold("turn", turn);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(ListPage.framed(top, t -> t.surfaceAlt), BorderLayout.NORTH);
        head.add(ListPage.framed(gate, t -> t.surface), BorderLayout.CENTER);
        panel.add(head, BorderLayout.NORTH);

        all.setOpaque(false);
        all.setToolTipText("Chọn mọi request đang thấy trong danh sách");
        JPanel a = new JPanel(new BorderLayout());
        a.add(ListPage.framed(new OneRow(Theme.BAR_PAGE).left(all).right(find), t -> t.surface), BorderLayout.NORTH);
        javax.swing.JScrollPane sc = MainPanel.scroll(list);
        sc.setBorder(BorderFactory.createEmptyBorder());
        left.add(sc, "rows");
        left.add(filtered, "none");
        a.add(left, BorderLayout.CENTER);
        a.setMinimumSize(new Dimension(Theme.current().scaled(260), 0));

        JPanel b = new JPanel(new BorderLayout());
        who.left(method).middle(host).right(pretty, back).squeeze("words", pretty, back);
        b.add(ListPage.framed(who, t -> t.surface), BorderLayout.NORTH);
        b.add(view.component(), BorderLayout.CENTER);
        note.ink(t -> t.muted);
        b.add(edge(new OneRow(38).middle(note), t -> t.surface), BorderLayout.SOUTH);
        b.setMinimumSize(new Dimension(Theme.current().scaled(320), 0));

        JSplitPane both = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, a, b);
        both.setBorder(BorderFactory.createEmptyBorder());
        both.setResizeWeight(0.36);
        both.setDividerLocation(Theme.current().scaled(400));
        middle.add(both, "work");
        middle.add(nothing, "nothing");
        panel.add(middle, BorderLayout.CENTER);

        push.setOpaque(false);
        push.setToolTipText("Bản request và response thật vừa gửi được ghi thẳng vào round, kể cả khi Logger++ không thấy. Mỗi bản chỉ đẩy một lần.");
        quiet.setToolTipText("JCrawl tự gửi ngoài Burp, Logger++ không thấy. Trình duyệt vẫn nhận response thật.");
        keep.setToolTipText("Site không nhận gì. Request nằm lại trên cây, trình duyệt nhận 200 giả và chạy tiếp.");
        drop.setToolTipText("Site không nhận gì. Trình duyệt báo lỗi mạng.");
        go.setToolTipText("Gửi tới site qua Burp, bản đang sửa thì gửi bản đã sửa (Ctrl+Enter)");
        foot = edge(new OneRow(52).left(drop).right(push, keep, quiet, go).fold("push", push), t -> t.surfaceAlt);
        panel.add(foot, BorderLayout.SOUTH);
    }

    /** A bar with its line above it. */
    private static JPanel edge(JComponent row, java.util.function.Function<Theme, java.awt.Color> ground) {
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                setBackground(ground.apply(Theme.current()));
                setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.current().border));
            }
        };
        p.add(row, BorderLayout.CENTER);
        return p;
    }

    private void wire(Consumer<Boolean> pinned) {
        all.addActionListener(Ui.safe(e -> {
            boolean on = list.getSelectedIndices().length < list.model.size();
            list.all(on);
            sync();
        }));
        find.onChange(s -> refresh());
        pin.addActionListener(Ui.safe(e -> {
            boolean on = pin.look() != BarButton.Look.TINT;
            pinned(on);
            pinned.accept(on);
        }));
        auto.setOn("on".equals(ui.uiPrefs.get(AUTO)), false);
        auto.onChange(on -> {
            ui.uiPrefs.set(AUTO, on ? "on" : "off");
            queue.setAutoOpenWindow(on);
        });
        pretty.addActionListener(Ui.safe(e -> json()));
        back.addActionListener(Ui.safe(e -> {
            if (shown != null) {
                shown.draft(null);
                view.show(shown.service(), shown.originalRequest());
                sync();
            }
        }));
        push.addActionListener(Ui.safe(e -> ui.update(c -> c.heldPushDirect = push.isSelected())));
        drop.addActionListener(Ui.safe(e -> does(ResolutionKind.DROP)));
        keep.addActionListener(Ui.safe(e -> does(ResolutionKind.HOLD_AND_SPOOF)));
        quiet.addActionListener(Ui.safe(e -> does(ResolutionKind.FORWARD_QUIET)));
        go.addActionListener(Ui.safe(e -> does(ResolutionKind.FORWARD)));
        Ui.key(find, "DOWN", list::requestFocusInWindow);
        Ui.key(list, "ENTER", () -> view.component().requestFocusInWindow());
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(java.awt.event.MouseEvent e) {
                popup(e);
            }
        });
        for (JComponent c : List.of(all, pin, turn, edit, pretty, back, drop, push, keep, quiet, go, start, auto)) {
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
    }

    void pinned(boolean on) {
        pin.setText(on ? "Bỏ ghim" : "Ghim trên cùng");
        pin.look(on ? BarButton.Look.TINT : BarButton.Look.PLAIN, t -> t.accent);
    }

    /** While the window is open: the time that is left is said anew each second. */
    void running(boolean on) {
        if (on) {
            clock.start();
        } else {
            keepTyped();
            clock.stop();
            rest.stop();
        }
    }

    // ------------------------------------------------------------------ what is there
    /** The queue, the rules or the filter changed. */
    void refresh() {
        keepTyped();
        List<PendingRequest> now = queue.pending();
        for (PendingRequest p : seen) {
            if (!now.contains(p) && p.timedOut() && !p.lateSent() && (p == shown || p.draft() != null)) {
                late.add(p);
            }
        }
        late.removeIf(PendingRequest::lateSent);
        seen = now;
        List<PendingRequest> there = new ArrayList<>(late);
        there.addAll(now);
        there.sort(Comparator.comparingLong(PendingRequest::id));
        boolean hosts = there.stream().map(QueuePane::hostOf).distinct().count() > 1;
        String q = Commands.fold(find.getText()).trim();
        List<QueueList.Row> l = new ArrayList<>();
        for (PendingRequest p : there) {
            String where = (Text.blank(p.branchName()) ? "Chưa vào nhánh nào" : p.branchName()) + (hosts ? ", " + hostOf(p) : "");
            if (q.isEmpty() || List.of(q.split("\\s+")).stream().allMatch(Commands.fold(p.method() + " " + hostOf(p) + p.path() + " " + p.branchName())::contains)) {
                l.add(new QueueList.Row(p, where, known(p)));
            }
        }
        Set<Long> before = chosen();
        list.put(l);
        if (!before.equals(chosen()) && !chosen().isEmpty()) {
            rest.restart();
        }
        foot.setVisible(!there.isEmpty());
        pages.show(middle, there.isEmpty() ? "nothing" : "work");
        rows.show(left, l.isEmpty() ? "none" : "rows");
        sync();
    }

    private static String hostOf(PendingRequest p) {
        return p.service() == null ? "" : p.service().hostLabel();
    }

    private String known(PendingRequest p) {
        Engine.HeldKnown k = engine.heldKnown(p);
        return k.api() != null ? "trùng " + Text.apiLabel(k.api().gid()) : k.was().isEmpty() ? "" : "đã xóa trước đây";
    }

    private Set<Long> chosen() {
        Set<Long> s = new HashSet<>();
        list.getSelectedValuesList().forEach(r -> s.add(r.pr().id()));
        return s;
    }

    private List<PendingRequest> picks() {
        return list.getSelectedValuesList().stream().map(QueueList.Row::pr).toList();
    }

    /** Another choice, or another one to look at. */
    private void picked() {
        PendingRequest p = list.looked() == null ? null : list.looked().pr();
        if (p != shown) {
            keepTyped();
            shown = p;
            byte[] d = p == null ? null : p.draft();
            if (d != null) {
                view.put(p.service(), d);
            } else {
                view.show(p == null ? null : p.service(), p == null ? new byte[0] : p.originalRequest());
            }
        }
        sync();
    }

    /** What stands in the editor belongs to the request, whatever is looked at next. */
    void keepTyped() {
        byte[] b = shown == null ? null : view.edited();
        if (b != null) {
            shown.draft(b);
        }
    }

    private void tick() {
        list.tick();
        if (shown != null && shown.leftMs(System.currentTimeMillis()) == 0) {
            sync();
        }
    }

    boolean resting() {
        return rest.isRunning();
    }

    /** For tests: as if half a second had gone by. */
    void rested() {
        rest.stop();
        sync();
    }

    private void sync() {
        int waits = queue.pendingCount(), n = list.getSelectedIndices().length;
        title.setText(waits == 0 ? "Không có request nào đang chờ" : waits + " request đang chờ bạn");
        boolean on = engine.gate().on(), asks = engine.actionPolicyLedger().all().stream().anyMatch(p -> p.stops() && p.proxyEffect() == ProxyEffect.INTERCEPT_WAIT);
        String[] s = GateWords.now(engine);
        if (asks) {
            s[s.length - 1] += " Trình duyệt chờ tối đa " + Math.max(1, engine.config().heldWaitMinutes) + " phút.";
        }
        says.say(s);
        turn.setText(on ? "Tắt chặn" : "Bật chặn");
        nothing.setMessage(on ? "Chưa có request nào chờ" : "Chặn đang tắt",
                !on ? "Mọi request đi thẳng tới site. Bật chặn thì request thay đổi dữ liệu dừng lại ở đây, bạn xem rồi mới gửi."
                        : asks ? "Request bị chặn sẽ hiện ở đây để bạn xem, sửa rồi quyết: gửi, giữ trên cây hay hủy."
                                : "Các luật đang bật không hỏi trước, nên không request nào dừng ở đây. Request bị giữ nằm trên cây.");
        start.setText(on ? "Sửa thiết lập chặn" : "Bật chặn");

        boolean some = n > 0, free = some && !rest.isRunning();
        String many = " " + n + " request";
        drop.setText("Hủy" + (some ? many : " request"));
        keep.setText("Giữ" + (some ? many : "") + " trên cây");
        quiet.setText("Gửi riêng" + (some ? many : ""));
        go.setText("Gửi" + (some ? many : ""));
        for (BarButton b : List.of(drop, keep, quiet, go)) {
            b.setEnabled(free);
        }
        boolean over = some && picks().stream().allMatch(PendingRequest::timedOut);
        if (over) {                                                     // the browser is gone, the request is on the tree already
            drop.setText("Bỏ" + many + " khỏi danh sách");
            keep.setEnabled(false);
        }
        push.setSelected(engine.config().heldPushDirect);
        all.setEnabled(!list.model.isEmpty());
        all.setSelected(some);
        all.putClientProperty("JButton.selectedState", some && n < list.model.size() ? "indeterminate" : null);
        all.repaint();
        pretty.setEnabled(shown != null);
        back.setEnabled(shown != null);
        method.setText(shown == null ? "" : shown.method());
        PendingRequest p = shown;
        method.setToken(t -> p == null ? t.neutral : t.method(p.method()));
        who.want(method, p != null);
        host.setText(p == null ? "Chưa chọn request nào" : hostOf(p));
        host.setToolTipText(p == null ? null : p.url());
        note.say(p == null ? new String[] {"Chọn một request ở bên trái để xem và sửa."} : told(p, n));
    }

    private String[] told(PendingRequest p, int n) {
        if (p.timedOut()) {
            return new String[] {"", "Hết giờ chờ", ", trình duyệt đã bỏ kết nối. Request được giữ trên cây, chưa gửi. Bấm Gửi thì JCrawl tự gửi muộn."};
        }
        Engine.HeldKnown k = engine.heldKnown(p);
        String changed = p.draft() != null ? " Bạn đã sửa request này." : "";
        if (n > 1) {
            changed += " Các nút bên dưới làm với cả " + n + " request, mỗi request theo bản của nó.";
        }
        if (k.api() != null) {
            return new String[] {"API này đã có trên cây: ", Text.apiLabel(k.api().gid()), (Text.blank(k.api().branch()) ? "" : ", " + k.api().branch())
                    + (k.times() > 1 ? ", đã bắt " + k.times() + " lần" : "") + "." + changed};
        }
        return new String[] {(k.was().isEmpty() ? "API này chưa có trên cây." : "API này bạn đã xóa trước đây, chỗ cũ là " + k.was() + ".") + changed};
    }

    // ------------------------------------------------------------------ what can be done
    void does(ResolutionKind kind) {
        List<PendingRequest> l = picks();
        if (l.isEmpty() || rest.isRunning()) {
            return;
        }
        HeldSend.Result r = HeldSend.go(ui, l, kind, this::keepTyped);
        if (r.stopped()) {
            return;
        }
        late.removeAll(l);
        seen = List.of();
        shown = null;
        refresh();
    }

    private void json() {
        if (shown == null) {
            return;
        }
        keepTyped();
        byte[] out = RawHttp.pretty(shown.draft() != null ? shown.draft() : shown.originalRequest());
        if (out == null) {
            ui.flash("Request này không có body JSON");
            return;
        }
        shown.draft(out);
        view.put(shown.service(), out);
        sync();
    }

    private void begin() {
        if (engine.gate().on()) {
            settings();
        } else {
            turn();
        }
    }

    private void turn() {
        engine.gate().turn(!engine.gate().on());
        ui.syncHeader();
        refresh();
    }

    private void settings() {
        ui.settings.go(Setting.Part.GATE);
        java.awt.Window w = javax.swing.SwingUtilities.getWindowAncestor(ui.root());
        if (w != null) {
            w.toFront();
        }
    }

    private void popup(java.awt.event.MouseEvent e) {
        int i = list.locationToIndex(e.getPoint());
        if (e.isPopupTrigger() && i >= 0 && list.getCellBounds(i, i).contains(e.getPoint())) {
            if (!list.isSelectedIndex(i)) {
                list.setSelectedIndex(i);
            }
            menu(list.model.get(i).pr()).show(list, e.getX(), e.getY());
        }
    }

    JPopupMenu menu(PendingRequest p) {
        int n = picks().size();
        ClusterMenu m = ClusterMenu.popup();
        m.head(p.method() + " " + Text.shortPath(p.path(), 44), Text.blank(p.branchName()) ? hostOf(p) : p.branchName()).full(p.method() + " " + p.url());
        String all = n > 1 ? n + " request" : null;
        m.cluster(Theme.Cluster.SEND);
        m.item("Gửi", Icons::send, all, () -> does(ResolutionKind.FORWARD));
        m.item("Gửi riêng, không qua Burp", Icons::send, all, () -> does(ResolutionKind.FORWARD_QUIET));
        m.item("Gửi và từ nay cho đi thẳng", Icons::check, all, () -> {
            picks().forEach(x -> HeldSend.always(ui, x, ProxyEffect.ALLOW_EXPLICIT));
            does(ResolutionKind.FORWARD);
        });
        m.cluster(Theme.Cluster.ROLE);
        m.item("Giữ trên cây", Icons::strategyShield, all, () -> does(ResolutionKind.HOLD_AND_SPOOF));
        String like = HeldSend.like(ui, p);
        ClusterMenu later = m.sub("Từ nay với " + Text.shortPath(like, 44), Icons::sliders);
        for (ProxyEffect x : List.of(ProxyEffect.INTERCEPT_WAIT, ProxyEffect.HOLD_SPOOF, ProxyEffect.BLOCK_DROP, ProxyEffect.ALLOW_EXPLICIT)) {
            later.item(GateWords.label(x), Icons::strategyShield, () -> {
                HeldSend.always(ui, p, x);
                ui.flash("Từ nay " + Text.shortPath(like, 48) + ": " + GateWords.label(x).toLowerCase(java.util.Locale.ROOT));
            });
        }
        m.cluster(Theme.Cluster.VIEW);
        ApiGroup g = engine.heldKnown(p).api();
        if (g != null) {
            m.item("Mở " + Text.apiLabel(g.gid()) + " trên cây", Icons::api, () -> ui.jumpToGroup(g));
        }
        m.item("Chép URL", (c, s) -> Icons.copy(c), () -> {
            Ui.copyToClipboard(p.url());
            ui.flash("Đã chép URL");
        });
        m.cluster(Theme.Cluster.DANGER);
        m.item("Hủy request", Icons::error, all, () -> does(ResolutionKind.DROP));
        return m.menu();
    }
}
