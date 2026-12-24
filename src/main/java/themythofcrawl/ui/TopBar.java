package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JPanel;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.send.SendDispatcher;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.BarGroup;
import themythofcrawl.ui.kit.ModernToggleSwitch;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.PathLine;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.15: the first row of JCrawl. Four boxes with their name and colour at the front (Bắt, Gửi vai trò, Chặn, Nhánh đích),
 * then the counts, the search, the project and the menu. Every part has the same height, the name of the target branch is
 * always readable, and a narrow window moves whole parts into the menu instead of wrapping or cutting them.
 */
final class TopBar {
    static final String F_PROJECT = "project";
    static final String F_APIS = "apis";
    static final String F_TARGET = "target";

    private final MainPanel ui;
    private final Engine engine;
    final TopMenus menus;

    final SegmentedToggle capture;
    final SegmentedToggle sendMode;
    final ModernToggleSwitch gateSwitch = new ModernToggleSwitch(false, true).onToken(t -> t.warning);
    /** What the gate does while it is on, or how many requests wait. */
    final BarButton gateState = new BarButton("").look(BarButton.Look.BARE, t -> t.warning);
    final PathLine target = new PathLine();
    final BarGroup targetGroup;
    final BarButton queue = new BarButton("").look(BarButton.Look.TINT, t -> t.info).glyph(Icons::clock);
    final BarButton carry = new BarButton("Bản con").look(BarButton.Look.TINT, t -> t.teal).glyph(Icons::strategySwap);
    final BarButton round = new BarButton("").look(BarButton.Look.TINT, t -> t.info).glyph(Icons::upload);
    final BarButton quiet = new BarButton("Gửi riêng").look(BarButton.Look.TINT, t -> t.warning).glyph(Icons::warn);
    final BarButton apis = new BarButton("0 API");
    final BarButton todo = new BarButton("");
    /** Stands in for {@link #todo} on a narrow window: only the number. */
    final BarButton todoShort = new BarButton("").glyph(Icons::hourglass);
    final BarButton find = BarButton.icon(Icons::search, "Tìm nhanh");
    final BarButton project = new BarButton("").glyph(Icons::folder).opens();
    final BarButton menu = BarButton.icon(Icons::menu, "Menu");
    final OneRow row = new OneRow(Theme.BAR_TOP);
    final JPanel panel;

    private boolean collapsed;
    private boolean syncing;
    private int queuePeak;

    TopBar(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        this.menus = new TopMenus(ui);
        Config c = engine.config();

        capture = new SegmentedToggle(
                new SegmentedToggle.Option("Tắt", "Không ghi lại request đi qua Proxy", t -> t.slate, null),
                new SegmentedToggle.Option("Đang bắt", "Ghi mọi request API đi qua Proxy vào cây", t -> t.danger, null)).inGroup();
        capture.setSelectedIndex(c.captureEnabled ? 1 : 0);
        capture.onChange(i -> ui.update(x -> x.captureEnabled = i == 1));
        BarGroup captureGroup = new BarGroup("Bắt", Icons::aim, t -> t.cluster(Theme.Cluster.DANGER), null, capture);

        sendMode = new SegmentedToggle(
                new SegmentedToggle.Option("Không gửi", "Chỉ ghi lại API, không tự gửi bằng vai trò", t -> t.slate, null),
                new SegmentedToggle.Option("Tự gửi", "Bắt xong thì gửi tới site bằng mọi vai trò đang bật", t -> t.cluster(Theme.Cluster.SEND),
                        null)).inGroup();
        sendMode.setSelectedIndex(c.autoSend ? 1 : 0);
        sendMode.onChange(i -> ui.setSendMode(i == 1));
        BarGroup sendGroup = new BarGroup("Gửi vai trò", Icons::send, t -> t.cluster(Theme.Cluster.SEND), null, sendMode);

        gateSwitch.setToolTipText("Bật: chặn theo thiết lập đã lưu. Tắt: mọi request đi thẳng tới site");
        gateSwitch.getAccessibleContext().setAccessibleName("Bật hoặc tắt chặn");
        gateSwitch.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        gateSwitch.onChange(this::gate);
        gateState.addActionListener(Ui.safe(e -> {
            if (engine.proxyQueue().pendingCount() > 0) {
                ProxyInterceptDialog.showFloating(ui);
            } else {
                ProxyGateDialog.show(ui);
            }
        }));
        BarGroup gateGroup = new BarGroup("Chặn", Icons::strategyShield, t -> t.cluster(Theme.Cluster.ROLE), null, gateSwitch, gateState)
                .onHead(() -> ProxyGateDialog.show(ui), "Thiết lập chặn: request nào, và làm gì với nó");

        target.onBranch(ui::setDestination).onOpen(this::targetMenu);
        BarButton add = BarButton.icon(Icons::plus, "Thêm mục con").look(BarButton.Look.BARE, t -> t.cluster(Theme.Cluster.VIEW));
        add.setToolTipText("Thêm mục con vào nhánh đích");
        add.addActionListener(Ui.safe(e -> ui.addSubfolder(engine.activeBranch().name())));
        targetGroup = new BarGroup("Nhánh đích", Icons::folder, t -> t.cluster(Theme.Cluster.VIEW), target, add)
                .onHead(this::targetMenu, "Request mới vào nhánh này. Bấm để đổi").roomy(420);

        queue.addActionListener(Ui.safe(e -> engine.cancelPending("Đã hủy")));
        carry.addActionListener(Ui.safe(e -> show(menus.carry(), carry)));
        round.addActionListener(Ui.safe(e -> ui.selectTab(ui.server.panel)));
        quiet.setToolTipText("JCrawl đang gửi thẳng tới site, ngoài Burp, nên Logger++ không thấy. Bấm để tắt Gửi riêng");
        quiet.addActionListener(Ui.safe(e -> {
            Config n = engine.config().copy();
            n.quietSend = false;
            engine.applyConfig(n);
            ui.syncHeader();
            ui.flash("Đã tắt Gửi riêng, từ giờ JCrawl gửi qua Burp");
        }));
        apis.addActionListener(Ui.safe(e -> show(menus.status(), apis)));
        todo.addActionListener(Ui.safe(e -> todoMenu()));
        todoShort.addActionListener(Ui.safe(e -> todoMenu()));
        find.setToolTipText("Tìm API, nhánh, vai trò hoặc lệnh (Ctrl+K)");
        find.addActionListener(Ui.safe(e -> ui.spotlight.open()));
        project.addActionListener(Ui.safe(e -> show(menus.project(), project)));
        menu.setToolTipText("Menu: tùy chọn, dự án, hướng dẫn");
        menu.addActionListener(Ui.safe(e -> menu().below(menu)));

        row.left(captureGroup, sendGroup, gateGroup).middle(targetGroup)
                .right(queue, carry, round, quiet, apis, todo, todoShort, find, project, menu);
        // first what can also be read in the status bar, then what the menu has too; the switches stay to the end
        row.fold("round", round).fold("carry", carry).fold(F_PROJECT, project).fold(F_APIS, apis)
                .foldInto("todo", todoShort, todo).fold("find", find).fold("todoShort", todoShort).fold("quiet", quiet)
                .squeeze("names", captureGroup, sendGroup, gateGroup).squeeze("target name", targetGroup).fold(F_TARGET, targetGroup).fold("queue", queue);
        panel = new JPanel(new BorderLayout()) {
            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(t.surfaceAlt);
                setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, t.border));
            }

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(0, getPreferredSize().height);
            }
        };
        panel.add(row, BorderLayout.CENTER);
        for (BarButton b : new BarButton[] {queue, carry, round, quiet}) {
            row.want(b, false);
        }
        gateState.setVisible(false);
    }

    private void gate(boolean on) {
        if (syncing) {
            return;
        }
        if (on) {
            engine.setProxyGate(engine.proxyGate().withOn(true));
        } else {
            engine.toggleQuickActionFromHeader(false);
        }
        ui.syncHeader();
        if (ui.settings != null) {
            ui.settings.load();
        }
        ui.flash(on ? "Đã bật chặn: " + engine.proxyGate().sentence() : "Đã tắt chặn, mọi request đi thẳng tới site");
    }

    // =================================================================== narrow windows
    /** The user wants only the three switches and the menu. */
    void collapse(boolean on) {
        collapsed = on;
        for (Component c : new Component[] {targetGroup, apis, todo, todoShort, find, project}) {
            row.want(c, !on);
        }
        sync();
    }

    boolean collapsed() {
        return collapsed;
    }

    void fit(int width) {
        row.fit(width);
        row.revalidate();
        row.repaint();
    }

    /** True when the target branch is not on the bar, by choice or for lack of room. */
    boolean compact() {
        return !row.has(targetGroup);
    }

    /** Opens a menu about {@code c}: at the thing itself, or at the menu button when it is not on the bar. */
    private void show(ClusterMenu m, Component c) {
        Component at = c.isShowing() && c.getWidth() > 0 ? c : menu;
        if (at.isShowing()) {
            m.below(at);
        } else {
            m.menu().show(ui.root(), 0, 0);
        }
    }

    void todoMenu() {
        show(menus.todo(), todo.isVisible() ? todo : todoShort);
    }

    void targetMenu() {
        show(menus.destination(), targetGroup);
    }

    // =================================================================== what is on the bar
    void sync() {
        Config c = engine.config();
        capture.setSelectedIndex(c.captureEnabled ? 1 : 0);
        sendMode.setSelectedIndex(c.autoSend ? 1 : 0);
        syncGate();

        String branch = engine.activeBranch().name();
        target.path(branch);
        target.setToolTipText("Request mới vào: " + branch);

        Engine.Stats st = engine.stats();
        apis.setText(st.apis() + " API");
        apis.setToolTipText(st.apis() + " API trong " + st.branches() + " nhánh. Bấm để xem thống kê");
        int n = ui.inbox == null ? st.pending() : ui.inbox.total();
        todo.setText(n + " cần xử lý");
        todoShort.setText(String.valueOf(n));
        for (BarButton b : new BarButton[] {todo, todoShort}) {
            b.look(n > 0 ? BarButton.Look.TINT : BarButton.Look.PLAIN, n > 0 ? t -> t.warning : null);
            b.setToolTipText(n > 0 ? "Tổng số việc trong Hộp việc. Bấm để xem từng loại" : "Hộp việc đang trống");
        }
        syncQueue();

        row.want(quiet, c.quietSend);
        TrackingService tr = ui.tracking;
        String rc = tr == null ? "" : tr.chip();
        row.want(round, !rc.isEmpty());
        if (!rc.isEmpty()) {
            round.setText(rc.length() > 34 ? "Round " + tr.config().round() : rc);
            round.look(BarButton.Look.TINT, tr.error() ? t -> t.danger : t -> t.info);
            round.setToolTipText(rc + ". " + tr.status() + ". Bấm để mở trang Server");
        }

        String ws = engine.workspaceName();
        // V_11.6: the button is the project, and says when teammates changed something you have not seen
        String name = ui.project != null && ui.project.ready() ? ui.project.config().name : ws;
        int unseen = ui.excel != null && ui.excel.overview != null ? ui.excel.overview.lastUnseen() : 0;
        project.setText(BarButton.clip(name, project.getFontMetrics(Theme.current().baseFont), Theme.current().scaled(150))
                + (unseen > 0 ? " (" + unseen + " mới)" : ""));
        project.setToolTipText("Dự án " + name + ", workspace " + ws + (unseen > 0 ? ", nhóm có " + unseen + " thay đổi mới" : ""));
    }

    void syncGate() {
        int waiting = engine.proxyQueue().pendingCount();
        boolean on = engine.isAnyActionControlActive();
        String label = engine.proxyGateHeaderLabel();
        String says = label.substring(label.indexOf(':') + 1).trim();
        boolean show = waiting > 0 || on;
        gateState.setText(show ? says : "");
        gateState.look(BarButton.Look.BARE, waiting > 0 ? t -> t.danger : t -> t.warning);
        gateState.setToolTipText(waiting > 0 ? "Bấm để mở hàng chờ duyệt" : engine.proxyGate().sentence());
        if (gateState.isVisible() != show) {
            gateState.setVisible(show);
        }
        syncing = true;
        try {
            gateSwitch.setSelected(on);
            gateSwitch.onToken(waiting > 0 ? t -> t.danger : t -> t.warning);
        } finally {
            syncing = false;
        }
        row.revalidate();
    }

    private void syncQueue() {
        SendDispatcher.Snapshot q = engine.queue();
        int waiting = q.queued() + q.inFlight();
        queuePeak = waiting == 0 ? 0 : Math.max(queuePeak, waiting);
        row.want(queue, waiting > 0);
        if (waiting > 0) {
            boolean paused = q.waitSeconds() > 0.5;
            queue.setText(paused ? String.format("Chờ gửi %d (%.0f giây)", waiting, q.waitSeconds()) : "Chờ gửi " + waiting);
            queue.look(BarButton.Look.TINT, paused ? t -> t.warning : t -> t.info);
            queue.progress(Math.max(0.08, Math.min(1.0, (double) Math.max(1, queuePeak - q.queued()) / queuePeak)));
            queue.setToolTipText("Đang gửi " + q.inFlight() + ", chờ " + q.queued() + ". Bấm để hủy hàng đợi");
        }
    }

    /** Something is being sent, or was at the last look. */
    boolean sending() {
        return queuePeak > 0;
    }

    void carry(boolean child, String tip) {
        row.want(carry, child);
        carry.setToolTipText(tip);
    }

    // =================================================================== the menu
    /** Everything that is not on the bar: what had no room, and what is not needed all the time. */
    ClusterMenu menu() {
        ClusterMenu m = ClusterMenu.popup().head(Text.EXT_NAME, ui.versionLine());
        m.cluster(Theme.Cluster.VIEW);
        if (!row.has(targetGroup)) {
            m.item("Nhánh đích: " + Hierarchy.leaf(engine.activeBranch().name()), Icons::folder, "đổi", this::targetMenu);
        }
        if (!row.has(apis)) {
            m.item(apis.getText(), Icons::api, "thống kê", () -> show(menus.status(), apis));
        }
        if (!row.has(todo) && !row.has(todoShort)) {
            m.item(todo.getText(), Icons::hourglass, this::todoMenu);
        }
        if (!row.has(find)) {
            m.item("Tìm nhanh", Icons::search, "Ctrl+K", ui.spotlight::open);
        }
        m.item("Dự án và workspace...", Icons::folder, row.has(project) ? null : engine.workspaceName(), () -> show(menus.project(), project));
        m.item(ui.detached() ? "Gắn lại vào tab của Burp" : "Tách ra cửa sổ riêng", Icons::window, ui::toggleDetach);
        m.item(collapsed ? "Mở rộng thanh trên" : "Thu gọn thanh trên", collapsed ? Icons::chevronDown : Icons::chevronUp,
                () -> ui.setTopCompact(!collapsed));

        int held = engine.proxyQueue().pendingCount();
        SendDispatcher.Snapshot q = engine.queue();
        int waiting = q.queued() + q.inFlight();
        if (waiting > 0 && !row.has(queue)) {
            m.cluster(Theme.Cluster.SEND).item("Hủy hàng đợi gửi", Icons::stop, waiting + " request", () -> engine.cancelPending("Đã hủy"));
        }
        m.cluster(Theme.Cluster.ROLE);
        m.item("Thiết lập chặn...", Icons::strategyShield, engine.isAnyActionControlActive() ? "đang bật" : "đang tắt", () -> ProxyGateDialog.show(ui));
        m.item("Hàng chờ duyệt...", Icons::hourglass, held > 0 ? held + " request" : "trống", () -> ProxyInterceptDialog.showFloating(ui));
        int rules = engine.actionEngine().activeBlockRuleCount();
        m.item("Chặn và gửi lại...", Icons::workbench, rules > 0 ? rules + " luật đang bật" : null,
                () -> ActionWorkbenchDialog.show(ui.root(), engine, ui.api != null ? ui.api.currentGroup() : null, null,
                        ActionWorkbenchDialog.TAB_STRATEGY, () -> {
                            ui.syncHeader();
                            if (ui.settings != null) {
                                ui.settings.load();
                            }
                        }));

        m.cluster(Theme.Cluster.MINOR);
        Config c = engine.config();
        ClusterMenu catching = m.sub("Khi bắt request", Icons::filter);
        catching.check("Chỉ bắt API trong Target scope của Burp", c.inScopeOnly, v -> ui.update(x -> x.inScopeOnly = v));
        catching.check("Chỉ bắt URL khớp Regex API", c.apiRegexEnabled, v -> ui.update(x -> x.apiRegexEnabled = v));
        catching.check("Mở luôn trong Repeater", c.autoRepeater, v -> ui.update(x -> x.autoRepeater = v));
        catching.cluster(Theme.Cluster.MINOR);
        catching.check("Hỏi xác nhận vị trí API mới", c.confirmNewApis, v -> ui.update(x -> x.confirmNewApis = v));
        catching.check("API đã xóa quay về chỗ cũ", c.restoreKnownPlace, v -> ui.update(x -> x.restoreKnownPlace = v));
        catching.check("Gặp API trùng ở chỗ mới thì hỏi", c.dupNewPlace, v -> ui.update(x -> x.dupNewPlace = v));
        catching.check("Hiện API đã xóa trong cây", c.showGhosts, v -> ui.update(x -> x.showGhosts = v));
        catching.check("Tự nhận ra API tải lại sau hành động", c.autoDetectRefresh, v -> ui.update(x -> x.autoDetectRefresh = v));
        catching.cluster(Theme.Cluster.MINOR);
        catching.item("Cho phép bắt lại API đã bắt", Icons::refresh, engine::resetDedup);
        ClusterMenu look = m.sub("Kiểu hiện nút", Icons::displayMode);
        for (UiDisplayMode d : UiDisplayMode.values()) {
            look.pick(d.shortLabel, null, UiDisplayMode.current() == d, () -> ui.setDisplayMode(d));
        }
        m.item("Loại node và icon...", Icons::sliders, ui::openNodeTypeManager);
        m.item("Nhãn và API tải lại...", Icons::tag, ui::openTagManager);
        m.item("Cài đặt", Icons::gear, "Ctrl+5", () -> ui.selectTab(ui.settings.panel));

        m.cluster(Theme.Cluster.MINOR);
        ClusterMenu help = m.sub("Hướng dẫn", Icons::info);
        for (String[] h : new String[][] {{"Bắt và gửi", Help.CAPTURE}, {"Nhánh đích của request mới", Help.DEST},
                {"Cần xử lý và giữ chỗ", Help.TODO}, {"Màu và nhãn", Help.COLORS}, {"Workspace và nơi lưu", Help.WORKSPACE}}) {
            help.item(h[0], Icons::info, () -> Ui.popover(menu, h[0], h[1]));
        }
        m.item("Nhật ký...", (c1, s1) -> Icons.document(c1, s1), ui::openClaudeLog);
        m.item("Báo lỗi...", Icons::alertMark, "Ctrl+Alt+E", () -> ReportIssueDialog.open(ui.root(), "trang " + ui.selectedTabTitle()));
        return m;
    }

    /** All parts of the bar that can be on screen, for the checks. */
    List<Component> parts() {
        return List.of(row.getComponents());
    }
}
