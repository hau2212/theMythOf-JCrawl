package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JPanel;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Resend;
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
 * The bar at the top. V_16.23: one line that says what is going on (does JCrawl catch, into which branch, how many APIs, what waits) and has the
 * view and the send button of the Thu thập page. Its arrow opens a second row with everything that is set now and then: the switches with their
 * names, the account that crawls, the tools of the view, the project and the menu. While that row is closed, what the user has to know of it stands
 * in the line in a few coloured words. Every part has the same height, the name of the target branch is always readable, and a narrow window moves
 * whole parts into the menu instead of wrapping or cutting them.
 */
final class TopBar {
    private static final String[] VIEWS = {"Theo nhánh", "Theo thời gian", "Bảng API"};

    private final MainPanel ui;
    private final Engine engine;
    final TopMenus menus;

    /** The line that is always there, and the row that opens below it. */
    final OneRow row = new OneRow(Theme.BAR_TOP), full = new OneRow(Theme.BAR_TOP);
    final JPanel panel;

    // the line
    final BarButton pill = new BarButton("").glyph(Icons::statusDot).steady("Đang bắt", "Không bắt");
    final PathLine target = new PathLine();
    final BarGroup targetGroup;
    final SegmentedToggle views;
    /** Stands in for {@link #views} on a narrow window. */
    final BarButton viewList = new BarButton("").steady(VIEWS);
    final BarButton look;
    final BarButton queue = new BarButton("").look(BarButton.Look.TINT, t -> t.info).glyph(Icons::clock);
    final BarButton quiet = new BarButton("Gửi riêng").look(BarButton.Look.TINT, t -> t.warning).glyph(Icons::warn);
    /** These three say what the closed row says, when the user has to know it: the gate is on, roles are sent, the server is not reached. */
    final BarButton gateNow = new BarButton("").glyph(Icons::strategyShield), sendNow = new BarButton("Tự gửi vai trò").look(BarButton.Look.TINT, t -> t.send).glyph(Icons::send),
            roundNow = new BarButton("Lỗi server").look(BarButton.Look.TINT, t -> t.danger).glyph(Icons::upload);
    final BarButton apis = new BarButton("0 API");
    final BarButton todo = new BarButton("");
    /** Stands in for {@link #todo} on a narrow window: only the number. */
    final BarButton todoShort = new BarButton("").glyph(Icons::hourglass);
    final BarButton find = BarButton.icon(Icons::search, "Tìm nhanh");
    final BarButton arrow = BarButton.icon(Icons::chevronDown, "Mở hàng nút");

    // the row that opens
    final SegmentedToggle capture;
    final SegmentedToggle sendMode;
    final ModernToggleSwitch gateSwitch = new ModernToggleSwitch(false, true).onToken(t -> t.warning);
    /** What the gate does while it is on, or how many requests wait. */
    final BarButton gateState = new BarButton("").look(BarButton.Look.BARE, t -> t.warning);
    final CrawlRoleButton role, roleShort;
    final BarButton carry = new BarButton("Bản con").look(BarButton.Look.TINT, t -> t.teal).glyph(Icons::strategySwap);
    final BarButton round = new BarButton("").look(BarButton.Look.TINT, t -> t.info).glyph(Icons::upload);
    final BarButton project = new BarButton("").glyph(Icons::folder).opens();
    final BarButton menu = BarButton.icon(Icons::menu, "Menu");
    /** The buttons of the three views, in the order of {@link #views}. */
    private List<PageTools> pages = List.of();

    private boolean open;
    private boolean syncing;
    private int queuePeak;

    TopBar(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        this.menus = new TopMenus(ui);
        Config c = engine.config();

        pill.addActionListener(Ui.safe(e -> {
            boolean on = !engine.config().captureEnabled;
            ui.update(x -> x.captureEnabled = on);
            ui.flash(on ? "Đang bắt, request mới vào " + Hierarchy.leaf(engine.activeBranch().name()) : "Đã tắt bắt, request đi qua Proxy không được ghi lại");
        }));
        target.onBranch(ui::setDestination).onOpen(this::targetMenu);
        targetGroup = new BarGroup("Nhánh đích", Icons::folder, t -> t.cluster(Theme.Cluster.VIEW), target)
                .onHead(this::targetMenu, "Request mới vào nhánh này. Bấm để đổi, thêm mục con").steady(340);
        views = new SegmentedToggle(
                new SegmentedToggle.Option(VIEWS[MainPanel.VIEW_BRANCH], "Cây nhánh: API xếp theo nơi bạn crawl (Alt+1)", t -> t.accent, null),
                new SegmentedToggle.Option(VIEWS[MainPanel.VIEW_TIME], "Mọi API theo thứ tự bắt được, mới nhất ở trên", t -> t.accent, null),
                new SegmentedToggle.Option(VIEWS[MainPanel.VIEW_API], "Bảng API kiểu Burp HTTP history: lọc, gửi, Repeater, kết quả từng vai trò", t -> t.accent, null))
                .setFixedHeight(Theme.CONTROL);
        views.onChange(ui::showView);
        viewList.setToolTipText("Đổi cách xem các API");
        viewList.opens(() -> {
            ClusterMenu m = ClusterMenu.popup();
            for (int i = 0; i < VIEWS.length; i++) {
                int v = i;
                m.pick(VIEWS[i], null, ui.collectView() == i, () -> ui.showView(v));
            }
            return m.menu();
        });
        look = LookPanel.button(ui);
        queue.addActionListener(Ui.safe(e -> engine.cancelPending("Đã hủy")));
        quiet.setToolTipText("JCrawl đang gửi thẳng tới site, ngoài Burp, nên Logger++ không thấy. Bấm để tắt Gửi riêng");
        quiet.addActionListener(Ui.safe(e -> {
            Config n = engine.config().copy();
            n.quietSend = false;
            engine.applyConfig(n);
            ui.syncHeader();
            ui.flash("Đã tắt Gửi riêng, từ giờ JCrawl gửi qua Burp");
        }));
        gateNow.addActionListener(Ui.safe(e -> toGate()));
        sendNow.setToolTipText("Bắt xong thì gửi tới site bằng mọi vai trò đang bật. Bấm để mở nút tắt");
        sendNow.addActionListener(Ui.safe(e -> open(true)));
        roundNow.addActionListener(Ui.safe(e -> ui.selectTab(ui.server.panel)));
        apis.addActionListener(Ui.safe(e -> show(menus.status(), apis)));
        todo.addActionListener(Ui.safe(e -> todoMenu()));
        todoShort.addActionListener(Ui.safe(e -> todoMenu()));
        find.setToolTipText("Tìm API, nhánh, vai trò hoặc lệnh (Ctrl+K)");
        find.addActionListener(Ui.safe(e -> ui.spotlight.open()));
        arrow.addActionListener(Ui.safe(e -> open(!open)));

        capture = new SegmentedToggle(
                new SegmentedToggle.Option("Tắt", "Không ghi lại request đi qua Proxy", t -> t.slate, null),
                new SegmentedToggle.Option("Đang bắt", "Ghi mọi request API đi qua Proxy vào cây", t -> t.danger, null)).setFixedHeight(Theme.CONTROL);
        capture.setSelectedIndex(c.captureEnabled ? 1 : 0);
        capture.onChange(i -> ui.update(x -> x.captureEnabled = i == 1));
        BarGroup captureGroup = new BarGroup("Bắt request", Icons::aim, t -> t.cluster(Theme.Cluster.DANGER), null, capture).plain();

        sendMode = new SegmentedToggle(
                new SegmentedToggle.Option("Không gửi", "Chỉ ghi lại API, không tự gửi bằng vai trò", t -> t.slate, null),
                new SegmentedToggle.Option("Tự gửi", "Bắt xong thì gửi tới site bằng mọi vai trò đang bật", t -> t.cluster(Theme.Cluster.SEND),
                        null)).setFixedHeight(Theme.CONTROL);
        sendMode.setSelectedIndex(c.autoSend ? 1 : 0);
        sendMode.onChange(i -> ui.setSendMode(i == 1));
        BarGroup sendGroup = new BarGroup("Gửi vai trò", Icons::send, t -> t.cluster(Theme.Cluster.SEND), null, sendMode).plain();

        gateSwitch.setToolTipText("Bật: chặn theo thiết lập đã lưu. Tắt: mọi request đi thẳng tới site");
        gateSwitch.getAccessibleContext().setAccessibleName("Bật hoặc tắt chặn");
        gateSwitch.onChange(this::gate);
        gateState.addActionListener(Ui.safe(e -> toGate()));
        BarGroup gateGroup = new BarGroup("Chặn", Icons::strategyShield, t -> t.cluster(Theme.Cluster.ROLE), null, gateSwitch, gateState).plain()
                .onHead(() -> ui.settings.go(Setting.Part.GATE), "Thiết lập chặn: request nào, và làm gì với nó");
        role = new CrawlRoleButton(ui, true);
        roleShort = new CrawlRoleButton(ui, false);
        carry.addActionListener(Ui.safe(e -> show(menus.carry(), carry)));
        round.addActionListener(Ui.safe(e -> ui.selectTab(ui.server.panel)));
        project.addActionListener(Ui.safe(e -> show(menus.project(), project)));
        menu.setToolTipText("Menu: tùy chọn, dự án, hướng dẫn");
        menu.addActionListener(Ui.safe(e -> menu().below(menu)));

        row.left(pill, targetGroup, views, viewList, look).right(queue, gateNow, sendNow, quiet, roundNow, apis, todo, todoShort, find);
        full.left(captureGroup, sendGroup, gateGroup, role, roleShort).right(round, carry);
        names = List.of(captureGroup, sendGroup, gateGroup);
        JPanel below = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(t.surface);
                setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, t.grid));
            }
        };
        below.add(full, BorderLayout.CENTER);
        panel = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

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
        panel.add(row, BorderLayout.NORTH);
        panel.add(below, BorderLayout.CENTER);
        for (BarButton b : new BarButton[] {queue, quiet, gateNow, sendNow, roundNow}) {
            row.want(b, false);
        }
        full.want(carry, false);
        full.want(round, false);
        gateState.setVisible(false);
        open = UiPrefs.topOpen(ui.uiPrefs);
        opened();
    }

    private final List<Component> names;

    /** The views are made after the bar. What goes first on a narrow window: what can be read or done elsewhere; what is switched stays to the end. */
    void pages(PageTools... of) {
        pages = List.of(of);
        Component[] sends = pages.stream().map(p -> p.send).toArray(Component[]::new);
        row.right(sends).right(arrow);
        row.squeeze("target name", targetGroup).fold("apis", apis).foldInto("todo", todoShort, todo).squeeze("words", roundNow, quiet, sendNow, gateNow).squeeze("look", look)
                .foldInto("views", viewList, views).fold("find", find).fold("todoShort", todoShort).squeeze("send", sends).fold("target", targetGroup)
                .fold("look too", look).fold("now", roundNow, quiet, sendNow).fold("queue", queue);
        List<Component> tools = new ArrayList<>(), icons = new ArrayList<>(), worded = new ArrayList<>();
        for (PageTools p : pages) {
            tools.addAll(p.tools);
            p.tools.forEach(b -> (Text.blank(b.getText()) ? icons : worded).add(b));
        }
        full.right(tools.toArray(Component[]::new)).right(project).right(pages.stream().map(p -> p.more).toArray(Component[]::new)).right(menu);
        full.fold("round", round).fold("carry", carry).foldInto("role", roleShort, role).fold("tools", worded.toArray(Component[]::new)).fold("project", project)
                .fold("icons", icons.toArray(Component[]::new)).squeeze("names", names.toArray(Component[]::new)).fold("roleShort", roleShort).fold("capture", names.get(0));       // the line above has it too
        page();
    }

    /** The buttons a view has here; empty for any other page. */
    List<BarButton> buttonsOf(Component page) {
        Component[] of = {ui.treeTab.panel, ui.history.panel, ui.api.panel};
        List<BarButton> out = new ArrayList<>();
        for (int i = 0; i < of.length && i < pages.size(); i++) {
            if (of[i] == page) {
                out.addAll(pages.get(i).tools);
                out.add(pages.get(i).send);
                out.add(pages.get(i).more);
            }
        }
        return out;
    }

    /** V_16.23: another page or view is shown: it has buttons of its own in the bar. */
    void page() {
        boolean here = ui.shell == null || ui.shell.current() == null || ui.shell.current() == Shell.Area.COLLECT;
        int v = ui.collectView();
        if (views.selectedIndex() != v) {
            views.setSelectedIndex(v, false);
        }
        viewList.setText(VIEWS[v]);
        for (Component c : new Component[] {views, viewList, look}) {
            row.want(c, here);
        }
        for (int i = 0; i < pages.size(); i++) {
            PageTools p = pages.get(i);
            boolean on = here && i == v;
            row.want(p.send, on);
            full.want(p.more, on);
            p.tools.forEach(b -> full.want(b, on));
        }
        boolean other = ui.matrix == null || !ui.isShowing(ui.matrix.panel);       // that page has the same button
        full.want(role, other);
        full.want(roleShort, other);
    }

    // =================================================================== the row that opens
    boolean open() {
        return open;
    }

    /** Opens or closes the row with the switches; remembered. */
    void open(boolean on) {
        if (open == on) {
            return;
        }
        open = on;
        UiPrefs.setTopOpen(ui.uiPrefs, on);
        opened();
        sync();
    }

    private void opened() {
        full.getParent().setVisible(open);
        arrow.glyph(open ? Icons::chevronUp : Icons::chevronDown);
        String name = open ? "Đóng hàng nút" : "Mở hàng nút";
        arrow.getAccessibleContext().setAccessibleName(name);
        arrow.setToolTipText(name + ": bắt, gửi vai trò, chặn, crawl bằng, dự án, thao tác, menu (" + KEYS + ")");
        panel.revalidate();
        panel.repaint();
    }

    /** V_16.23: the same two lines in the menu of every view. */
    void lines(ClusterMenu m) {
        m.check("Thanh trên cùng", "Ctrl+Alt+H", ui.headerVisible(), on -> {
            ui.setHeaderVisible(on);
            ui.api.saveLayout();
        });
        m.check("Hàng nút của thanh trên", KEYS, open && ui.headerVisible(), on -> {
            ui.setHeaderVisible(true);
            open(on);
        });
    }

    static final String KEYS = "Ctrl+Alt+B";

    /** Where something about {@code c} opens: at the thing itself, else at the button that stands for the closed row; null = the bar is hidden. */
    Component at(Component c) {
        for (Component x : new Component[] {c, menu, arrow}) {
            if (x != null && x.isShowing() && x.getWidth() > 0) {
                return x;
            }
        }
        return null;
    }

    void toGate() {
        if (engine.proxyQueue().pendingCount() > 0) {
            ui.queue.show();
        } else {
            ui.settings.go(Setting.Part.GATE);
        }
    }

    private void gate(boolean on) {
        if (syncing) {
            return;
        }
        engine.gate().turn(on);
        ui.syncHeader();
        if (ui.settings != null) {
            ui.settings.load();
        }
        ui.flash(on ? "Đã bật chặn: " + engine.proxyGate().sentence() : "Đã tắt chặn, mọi request đi thẳng tới site. Các luật vẫn còn");
    }

    // =================================================================== narrow windows
    void fit(int width) {
        for (OneRow r : new OneRow[] {row, full}) {
            r.fit(width);
            r.revalidate();
            r.repaint();
        }
    }

    /** Opens a menu about {@code c}: at the thing itself, or at the button it is behind. */
    private void show(ClusterMenu m, Component c) {
        Component at = at(c);
        if (at != null) {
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
    /** V_16.22: the same number as on the rail, and at the same moment: a request that starts to wait changes nothing else. */
    void syncTodo() {
        int n = ui.inbox == null ? engine.stats().pending() : ui.inbox.total();
        String said = n + " cần xử lý";
        if (said.equals(todo.getText())) {
            return;
        }
        todo.setText(said);
        todoShort.setText(String.valueOf(n));
        for (BarButton b : new BarButton[] {todo, todoShort}) {
            b.look(n > 0 ? BarButton.Look.TINT : BarButton.Look.PLAIN, n > 0 ? t -> t.warning : null);
            b.setToolTipText(n > 0 ? "Tổng số việc trong Hộp việc. Bấm để xem từng loại" : "Hộp việc đang trống");
        }
    }

    void sync() {
        Config c = engine.config();
        capture.setSelectedIndex(c.captureEnabled ? 1 : 0);
        sendMode.setSelectedIndex(c.autoSend ? 1 : 0);
        pill.setText(c.captureEnabled ? "Đang bắt" : "Không bắt");
        pill.look(c.captureEnabled ? BarButton.Look.TINT : BarButton.Look.PLAIN, c.captureEnabled ? t -> t.danger : null);
        pill.setToolTipText(c.captureEnabled ? "Mọi request API đi qua Proxy được ghi vào cây. Bấm để tắt" : "Request đi qua Proxy không được ghi lại. Bấm để bắt");
        row.want(sendNow, c.autoSend && !open);
        syncGate();

        String branch = engine.activeBranch().name();
        target.path(branch);
        target.setToolTipText("Request mới vào: " + branch);

        Engine.Stats st = engine.stats();
        apis.setText(st.apis() + " API");
        apis.setToolTipText(st.apis() + " API trong " + st.branches() + " nhánh. Bấm để xem thống kê");
        syncTodo();
        syncQueue();

        row.want(quiet, c.quietSend);
        TrackingService tr = ui.tracking;
        String rc = tr == null ? "" : tr.chip();
        full.want(round, !rc.isEmpty());
        row.want(roundNow, !rc.isEmpty() && tr.error() && !open);
        if (!rc.isEmpty()) {
            roundNow.setToolTipText(rc + ". " + tr.status() + ". Bấm để mở trang Server");
            round.setText(rc.length() > 34 ? "Round " + tr.config().round() : rc);
            round.look(BarButton.Look.TINT, tr.error() ? t -> t.danger : t -> t.info);
            round.setToolTipText(rc + ". " + tr.status() + ". Bấm để mở trang Server");
        }

        String ws = engine.workspaceName();
        // V_11.6: the button is the project, and says when teammates changed something you have not seen
        String name = ui.project != null && ui.project.ready() ? ui.project.config().name : ws;
        int unseen = ui.overviewPage == null ? 0 : ui.overviewPage.unseen();
        project.setText(BarButton.clip(name, project.getFontMetrics(Theme.current().baseFont), Theme.current().scaled(150))
                + (unseen > 0 ? " (" + unseen + " mới)" : ""));
        project.setToolTipText("Dự án " + name + ", workspace " + ws + (unseen > 0 ? ", nhóm có " + unseen + " thay đổi mới" : ""));
    }

    void syncGate() {
        int waiting = engine.proxyQueue().pendingCount();
        boolean on = engine.gate().on();
        String label = engine.proxyGateHeaderLabel();
        String says = label.substring(label.indexOf(':') + 1).trim();
        boolean show = waiting > 0 || on;
        gateState.setText(show ? says : "");
        gateState.look(BarButton.Look.BARE, waiting > 0 ? t -> t.danger : t -> t.warning);
        gateState.setToolTipText(waiting > 0 ? "Bấm để mở Hàng chờ" : engine.proxyGate().sentence());
        if (gateState.isVisible() != show) {
            gateState.setVisible(show);
        }
        gateNow.setText(waiting > 0 ? says : "Chặn: " + says);
        gateNow.look(BarButton.Look.TINT, waiting > 0 ? t -> t.danger : t -> t.warning);
        gateNow.setToolTipText(gateState.getToolTipText());
        row.want(gateNow, show && !open);
        ui.switches();
        syncing = true;
        try {
            gateSwitch.setSelected(on);
            gateSwitch.onToken(waiting > 0 ? t -> t.danger : t -> t.warning);
        } finally {
            syncing = false;
        }
        full.revalidate();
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
        full.want(carry, child);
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
        if (row.wanted(look) && !row.has(look)) {
            m.item("Hiển thị...", Icons::sliders, "khoảng cách, icon, màu", () -> new LookPanel(ui).under(at(look)));
        }
        if (!row.has(find)) {
            m.item("Tìm nhanh", Icons::search, "Ctrl+K", ui.spotlight::open);
        }
        m.item("Dự án và workspace...", Icons::folder, full.has(project) ? null : engine.workspaceName(), () -> show(menus.project(), project));
        m.item(ui.detached() ? "Gắn lại vào tab của Burp" : "Tách ra cửa sổ riêng", Icons::window, ui::toggleDetach);
        if (!full.has(role) && !full.has(roleShort)) {
            CrawlRoleButton.fill(m.sub("Crawl bằng", Icons::role), ui);
        }

        int held = engine.proxyQueue().pendingCount();
        SendDispatcher.Snapshot q = engine.queue();
        int waiting = q.queued() + q.inFlight();
        if (waiting > 0 && !row.has(queue)) {
            m.cluster(Theme.Cluster.SEND).item("Hủy hàng đợi gửi", Icons::stop, waiting + " request", () -> engine.cancelPending("Đã hủy"));
        }
        m.cluster(Theme.Cluster.ROLE);
        m.item("Thiết lập chặn...", Icons::strategyShield, engine.gate().on() ? "đang bật" : "đang tắt", () -> ui.settings.go(Setting.Part.GATE));
        m.item("Hàng chờ...", Icons::hourglass, held > 0 ? held + " request" : "trống", () -> ui.queue.show());
        m.item("Cách gửi lại...", Icons::strategySwap, Resend.of(engine.config().actionMode).label, () -> ui.settings.show(ResendList.Ways.KEY));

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
        m.item("Loại nhánh và icon...", Icons::sliders, ui::openNodeTypeManager);
        m.item("Nhãn và API tải lại...", Icons::tag, ui::openTagManager);
        m.item("Cài đặt", Icons::gear, "Ctrl+5", () -> ui.selectTab(ui.settings.panel));

        m.cluster(Theme.Cluster.MINOR);
        ClusterMenu help = m.sub("Hướng dẫn", Icons::info);
        for (String[] h : new String[][] {{"Bắt và gửi", Help.CAPTURE}, {"Nhánh đích của request mới", Help.DEST},
                {"Cần xử lý và giữ chỗ", Help.TODO}, {"Màu và nhãn", Help.COLORS}, {"Workspace và nơi lưu", Help.WORKSPACE}}) {
            help.item(h[0], Icons::info, () -> Ui.popover(at(menu), h[0], h[1]));
        }
        m.item("Nhật ký...", (c1, s1) -> Icons.document(c1, s1), () -> ui.settings.go(Setting.Part.LOG));
        m.item("Báo lỗi...", Icons::alertMark, "Ctrl+Alt+E", () -> IssueForm.open(ui, ui.root(), "trang " + ui.selectedTabTitle()));
        return m;
    }
}
