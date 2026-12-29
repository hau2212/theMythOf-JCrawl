package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.core.RawHttp;
import themythofcrawl.core.Text;
import themythofcrawl.core.WorkScope;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/**
 * "Theo nhánh". V_16.23: the branches on the left ({@link BranchSide}), the APIs of the chosen branch on the right under the heading of
 * their branch, with the columns every table has; below them the request and the response of the row that is picked.
 * <ul>
 *   <li>A held request stands under the heading of the branch it goes to, and is answered below the list.</li>
 *   <li>The request can be edited and sent right there; the full form is only for more than that.</li>
 * </ul>
 */
final class TreeTab {
    final JPanel panel = new JPanel(new BorderLayout());
    private final JPanel content = new JPanel(new BorderLayout());
    private final JPanel placeholder = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 40));
    private final MainPanel ui;
    private final Engine engine;
    /** The APIs under the headings of their branches. */
    final BranchTree tree;
    /** V_16.23: the branches on the left, the same list as on "Bảng API". */
    final BranchSide side;
    final BranchHead head;
    final ApiBlank blank;
    /** V_16.24: the same filters as on "Bảng API", counted in the branch that is looked at. */
    final ApiChips chips = new ApiChips(() -> setKind(this.chips.on()));
    final OneRow filters = new OneRow(34);
    private final JPanel filterRow = ListPage.framed(filters, t -> t.bg);
    final PageTools bar;
    private final BarButton windowBtn;
    private final JPanel top = new JPanel(new BorderLayout());
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);

    private final MessagePair pair;
    private final TypedViewer req;
    private final UiHost.Viewer resp;

    final MarkDialogs.Strip markStrip;
    final CallTabs callTabs;
    private JFrame window;
    final SideSplit lower;
    boolean stale = true;
    private ApiGroup shownGroup;
    private RoleResult shown;
    private PendingRequest shownHeld;
    private Object shownState;
    private int lastKnownHeldCount;

    TreeTab(MainPanel ui) {
        this.ui = ui;
        this.engine = ui.engine;
        tree = new BranchTree(engine);
        tree.onMove(ui::moveViaDragDrop);
        tree.onChip((c, g, t, x, y) -> ui.chip(c, g, t, x, y));
        tree.tree.addTreeSelectionListener(e -> onSelected());
        tree.tree.addMouseListener(ApiTab.treePopup(tree.tree, e -> {
            ui.useSource(tree);
            TreeMenus.show(ui, tree, e.getComponent(), e.getX(), e.getY());
        }));
        Ui.key(tree.tree, "ctrl shift C", () -> {
            ui.useSource(tree);
            ui.copy(ui.scope().groups());
        });
        Ui.key(tree.tree, "ESCAPE", this::less);
        tree.tree.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e) && tree.tree.getPathForLocation(e.getX(), e.getY()) != null && tree.chipAt(e.getX(), e.getY()) == null) {
                    Ui.runSafe(tree.tree, () -> openPicked());
                }
            }
        });
        Ui.key(tree.tree, "ENTER", this::openPicked);
        tree.tree.getAccessibleContext().setAccessibleName("Các API theo nhánh");
        blank = new ApiBlank(ui);
        head = new BranchHead(ui, this::look).reveal(p -> tree.selectHeld(p.id()));

        bar = new PageTools(ui, this::sendSelectedItems,
                "Gửi tới site các mục đang chọn, bằng mọi vai trò đang bật (gồm cả request chờ duyệt)", this::menu);
        windowBtn = window();
        bar.with(open(), close(), windowBtn);
        markStrip = new MarkDialogs.Strip(ui);
        top.setOpaque(false);
        top.add(markStrip, BorderLayout.CENTER);

        pair = new MessagePair(ui, PairLook.CALLS);
        req = pair.req;
        resp = pair.resp;
        callTabs = new CallTabs(ui, pair.panel, new Acts(), new HeldBar(ui, this::resolveShownHeld, this::formatCurrentRequestJson, this::closeHeld));

        tree.sections();
        tree.progress(() -> ui.progress.now());
        chips.put(filters);
        tree.look().lights(ui::justCalled);
        tree.onRebuilt(this::work);                 // a branch that is worked on may have another name now
        JScrollPane scroll = MainPanel.scroll(tree.tree);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        TreeColumns.installHeader(tree.tree, scroll);
        middle.add(scroll, "apis");
        middle.add(blank.panel, "empty");
        JPanel main = new JPanel(new BorderLayout());
        main.add(filterRow, BorderLayout.NORTH);
        main.add(middle, BorderLayout.CENTER);
        main.setMinimumSize(new Dimension(Theme.current().scaled(200), Theme.current().scaled(110)));
        callTabs.setMinimumSize(new Dimension(0, Theme.current().scaled(120)));
        pair.panel.setPreferredSize(new Dimension(600, 200));
        lower = new SideSplit(ui.uiPrefs, KEY_DETAIL, main, callTabs, true).reopen("Request / Response", "Ctrl+Alt+2", () -> setDetailVisible(true));
        pair.panel.grows(lower::grown, lower::grow);
        callTabs.onTab(i -> pairSeen(i == CallTabs.MESSAGES));
        JPanel right = new JPanel(new BorderLayout());
        right.add(head.panel, BorderLayout.NORTH);
        right.add(lower.split, BorderLayout.CENTER);
        side = new BranchSide(ui, false, false, right).onPick(this::picked).onEverything(() -> look(List.of(), head.deep())).onGone(left -> look(left, head.deep()));
        if ("0".equals(ui.uiPrefs.get(KEY_DETAIL_BEFORE)) && ui.uiPrefs.get(KEY_DETAIL + "side") == null) {
            lower.open(false);                       // closed in an older version
        }
        if ("0".equals(ui.uiPrefs.get(KEY_SIDE))) {
            side.show(false);
        }
        content.add(top, BorderLayout.NORTH);
        content.add(side.split, BorderLayout.CENTER);
        placeholder.add(new JLabel("Trang này đang mở ở cửa sổ riêng."));
        placeholder.add(Ui.secondaryBtn("Gắn lại vào tab", null));
        ((JButton) placeholder.getComponent(1)).addActionListener(Ui.safe(e -> closeWindow()));
        panel.add(content, BorderLayout.CENTER);
        syncPicked();
        callTabs.show(null);
    }

    // V_16.15: the view tools are icons (their names are in the tooltips); the picked path is in the status bar
    private BarButton open() {
        return PageTools.tool(Icons::chevronsDown, "Mở hết", "mở mọi nhánh và nhóm ở bên phải", () -> tree.expandFolders(true));
    }

    private BarButton close() {
        return PageTools.tool(Icons::chevronsUp, "Thu hết", "thu gọn mọi nhánh ở bên phải", () -> tree.expandFolders(false));
    }

    private BarButton window() {
        return PageTools.tool(Icons::window, "Mở cửa sổ riêng", "tách trang này ra một cửa sổ, kéo sang màn hình thứ 2 được", this::toggleWindow);
    }

    /** V_16.24: the request and response of this page, for the keys; null = they are not on the screen. */
    TwoSides pair() {
        return lower.open() && callTabs.toggle.selectedIndex() == CallTabs.MESSAGES ? pair.panel : null;
    }

    /** Without the messages there is no button to take the room back with. */
    private void pairSeen(boolean on) {
        if (!on && lower.grown()) {
            lower.grow(false);
            pair.panel.follow();
        }
    }

    // =================================================================== which branch is shown
    /** The user clicked a branch in the list. */
    private void picked() {
        ui.useSource(side.tree);
        pairSeen(false);                            // another branch is asked for: its APIs are to be seen
        side.shows(side.tree.selectedBranches());
        focus(side.chosen(), head.deep());
    }

    /** These branches, none = all, with the ones below them or without: the same as a click on them in the list. */
    void look(List<String> branches, boolean deep) {
        head.deep(deep);
        side.choose(branches);
        ui.useSource(branches.isEmpty() ? tree : side.tree);
        focus(side.chosen(), deep);
    }

    /** V_16.24: as on "Bảng API", where the user comes from. */
    void look(List<String> branches, boolean deep, ApiLook kind) {
        if (filters()) {
            chips.set(kind);
            tree.setKind(kind);
        }
        look(branches, deep);
    }

    /** The row of filters is there: it can be switched off in "Hiển thị". */
    boolean filters() {
        return engine.config().treeChips;
    }

    /** Only the APIs of this kind, null = all of them. */
    void setKind(ApiLook k) {
        if (chips.on() != k) {
            chips.choose(k);                        // comes back here
            return;
        }
        tree.setKind(k);
        tree.tree.scrollRectToVisible(new Rectangle(0, 0, 1, 1));
        words();
        syncPicked();
    }

    private void focus(List<String> of, boolean deep) {
        boolean same = of.equals(tree.focus()) && (of.isEmpty() || deep == tree.focusRecursive());
        of.forEach(tree::openHeading);
        tree.setFocus(of, deep);
        if (!same) {
            tree.tree.scrollRectToVisible(new Rectangle(0, 0, 1, 1));
        }
        words();
        syncPicked();
    }

    /** V_16.24, see {@link Follow}. */
    Follow.Page following() {
        return new Follow.Page() {
            @Override
            public boolean showing() {
                return side.split.isShowing();
            }

            @Override
            public BranchHead head() {
                return head;
            }

            @Override
            public List<String> branches() {
                return side.chosen();
            }

            @Override
            public boolean passes(ApiGroup g) {
                return tree.kind() == null || tree.kind().is(g);
            }

            @Override
            public void unfilter() {
                setKind(null);
            }

            @Override
            public void follow(String branch) {
                side.follow(branch);
                focus(side.chosen(), head.deep());
            }

            @Override
            public void reveal(ApiGroup g) {
                tree.reveal(g);
            }

            @Override
            public boolean seen(ApiGroup g) {
                return tree.seen(g);
            }

            @Override
            public boolean typing() {
                return req.edited() != null || side.tree.wants();
            }

            @Override
            public void repaintRows() {
                tree.tree.repaint();
            }
        };
    }

    void setFocusBranch(String path, boolean deep) {
        look(Text.blank(path) ? List.of() : List.of(path), deep);
    }

    void clearFocusBranch() {
        look(List.of(), head.deep());
    }

    /** This branch and nothing else, as if it was clicked in the list. */
    void selectBranch(String path) {
        if (!Text.blank(path)) {
            setFocusBranch(path, head.deep());
        }
    }

    /** Esc: first nothing is picked any more, then every branch is shown again. */
    private void less() {
        if (tree.selectionCount() > 0) {
            tree.tree.clearSelection();
        } else {
            clearFocusBranch();
        }
    }

    /** V_16.21: a branch has another name now: what is open, picked and looked at in it stays so. */
    void renamed(String from, String to) {
        tree.renamed(from, to);
        side.renamed(from, to);
    }

    /** Where what is picked stands: the APIs, or the list when none of them is picked. */
    BranchTree used() {
        return tree.selectionCount() > 0 ? tree : side.tree;
    }

    /** Both sides again, after something changed. */
    private void build() {
        stale = false;
        side.rebuild();
        tree.rebuild(engine.config().showGhosts);
        words();
    }

    /** The line above the APIs, and what stands there when there are none. */
    private void words() {
        if (!filters() && chips.on() != null) {
            chips.set(null);                        // nobody could see why something is missing
            tree.setKind(null);
        }
        head.show(side.chosen());
        boolean none = tree.empty();
        int all = engine.groups().size();
        filterRow.setVisible(filters() && all > 0);
        if (filterRow.isVisible()) {
            chips.show(filters, head.groups());
            filters.revalidate();
        }
        if (none && all > 0 && chips.on() != null) {
            blank.filtered(List.of(chips.on().label), side.chosen(), () -> setKind(null));
        } else if (none && all > 0) {
            blank.branch(side.chosen().size(), !head.deep() && head.deeper(), all, this::clearFocusBranch);
        } else if (none) {
            blank.nothing();
        }
        cards.show(middle, none ? "empty" : "apis");
        lower.filled(all > 0 || engine.proxyQueue().pendingCount() > 0);
    }

    /** V_16.24: the branches are counted again. */
    void counted() {
        head.sync();
        side.repaint();
        tree.tree.repaint();
    }

    /** Like on "Bảng API": while an API is picked, the other branches step back. */
    private void work() {
        List<String> of = tree.selectedBranches();
        tree.setWork(of.isEmpty() || WorkScope.Mode.of(engine.config().treeWorkMode) == WorkScope.Mode.NONE ? null : WorkScope.of(of));
    }

    /** Goes to an API, or to a branch, from another page. */
    void jumpTo(ApiGroup g, String branchPath, boolean only) {
        String to = g != null && !Text.blank(g.branch()) ? g.branch() : branchPath;
        if (!Text.blank(to) && (only || g == null)) {
            look(List.of(to), true);
        } else if (!Text.blank(to) && !Hierarchy.within(side.chosen(), head.deep(), to)) {
            clearFocusBranch();
        }
        build();
        if (g != null) {
            tree.openHeading(g.branch());
            tree.rebuild(engine.config().showGhosts);
            if (!tree.has(g)) {
                setKind(null);                      // it is asked for, whatever is filtered
            }
            tree.selectGroup(g);
            showEntry(g, g.origResult());
        }
        syncPicked();
    }

    /** The buttons above the messages. */
    private final class Acts implements CallBar.Acts {
        @Override
        public void send() {
            quickSendCurrent();
        }

        @Override
        public void save() {
            quickSaveEdit();
        }

        @Override
        public void json() {
            formatCurrentRequestJson();
        }

        @Override
        public void restore() {
            restoreOriginalRequest();
        }

        @Override
        public List<RoleResult> roles() {
            return shown == null ? List.of() : List.of(shown);
        }

        @Override
        public void after() {
            ui.syncHeader();
            if (shownGroup != null && shown != null) {
                showEntry(shownGroup, shown);
            }
        }

        @Override
        public JPopupMenu all() {
            ui.useSource(tree);
            return ApiMenus.forApis(ui, ApiTab.listOf(shownGroup), new ApiMenus.At(callTabs.bar.more, 16, 16, shown == null || shown.original() ? List.of() : roles(), this::after)).menu();
        }

        @Override
        public void close() {
            setDetailVisible(false);
        }
    }

    private byte[] currentEditorBytes(byte[] fallback) {
        byte[] ed = req.edited();
        if (ed != null && ed.length > 0) {
            return RawHttp.length(ed);
        }
        return fallback;
    }

    /**
     * Unified Send handler for the "Theo nhánh" header "Gửi mục chọn" button and menu item:
     * forwards any selected {@code [CHỜ DUYỆT]} requests (preserving inline edits for the currently shown item)
     * AND replays any selected saved API groups.
     */
    void sendSelectedItems() {
        ui.useSource(tree);
        List<PendingRequest> heldSel = tree.selectedHeld();
        List<ApiGroup> groupSel = tree.selectedGroups();
        if (!heldSel.isEmpty()) {
            HeldSend.Result r = HeldSend.go(ui, heldSel, ResolutionKind.FORWARD, this::keepHeld);
            if (r.stopped()) {
                return;
            }
            if (shownHeld != null && heldSel.contains(shownHeld)) {
                heldGone();
            }
            build();
        }
        if (!groupSel.isEmpty()) {
            ui.send(groupSel);
        } else if (heldSel.isEmpty()) {
            ui.flash("Chọn ít nhất một API hoặc một request đang chờ duyệt rồi bấm Gửi. Gửi hết nhánh đang xem: bấm Gửi cả nhánh");
        }
    }

    private void resolveShownHeld(ResolutionKind kind) {
        PendingRequest pr = shownHeld;
        if (pr == null) {
            return;
        }
        HeldSend.Result r = HeldSend.go(ui, List.of(pr), kind, this::keepHeld);
        if (!r.stopped()) {
            heldGone();
            build();
        }
    }

    /** What was typed into a held request stays with it, whatever is looked at next. */
    void keepHeld() {
        byte[] b = shownHeld == null ? null : req.edited();
        if (b != null) {
            shownHeld.draft(b);
        }
    }

    private void heldGone() {
        shownHeld = null;
        nothing();
    }

    /** Nothing is picked: what was in the viewers belongs to nothing any more. */
    private void nothing() {
        shownGroup = null;
        shown = null;
        pair.panel.asking(false);
        pair.clear();
        callTabs.show(null);
        pairSeen(false);
    }

    /** The user looks away from a held request; it goes on waiting. */
    private void closeHeld() {
        keepHeld();
        shownHeld = null;
        nothing();
        tree.tree.clearSelection();
    }

    private void quickSendCurrent() {
        ApiGroup g = shownGroup;
        RoleResult r = shown;
        if (g == null) {
            return;
        }
        byte[] edited = req.edited();
        boolean typed = edited != null && edited.length > 0;
        if (!typed && r != null && !r.original()) {
            ui.send(List.of(g));                                     // asks by itself
            return;
        }
        SiteSend.ask(ui, SiteSend.Plan.of(g, List.of(r != null ? r : g.origResult())).note(typed ? "Gửi request vừa sửa" : ""),
                p -> sendAdHocAsync(g, r, typed ? RawHttp.length(edited) : engine.requestOf(g, r != null ? r : g.origResult())));
    }

    private void sendAdHocAsync(ApiGroup g, RoleResult r, byte[] payload) {
        callTabs.bar.send.setEnabled(false);
        pair.answer(null, "đang gửi tới site...");
        Thread t = new Thread(() -> {
            Engine.AdHocSendResult res = engine.sendAdHocRequest(g.service(), payload, null, g, ActionEngine.ActionMode.NONE);
            SwingUtilities.invokeLater(() -> {
                callTabs.bar.send.setEnabled(true);
                if (shownGroup == g && shown == r) {                 // something else may be looked at by now
                    if (res.error() != null && !res.error().isEmpty()) {
                        pair.answer(null, "không gửi được: " + res.error());
                        resp.show(g.service(), ("Loi gui request: " + asciiSafe(res.error())).getBytes(StandardCharsets.ISO_8859_1));
                    } else {
                        pair.answer(res.status(), "vừa gửi, " + HistoryPane.number(res.response() != null ? res.response().length : 0) + " byte, "
                                + HistoryPane.number((int) Math.min(Integer.MAX_VALUE, res.elapsedMs())) + " ms");
                        resp.show(g.service(), res.response());
                    }
                }
                ui.flash("Đã gửi nhanh " + g.method() + " " + Text.shortPath(g.path(), 36)
                        + ": HTTP " + res.status());
            });
        }, "JCrawl-tree-quick-send");
        t.setDaemon(true);
        t.start();
    }

    private void quickSaveEdit() {
        ApiGroup g = shownGroup;
        if (g == null) {
            return;
        }
        byte[] edited = req.edited();
        if (edited == null || edited.length == 0) {
            ui.flash("Chưa có thay đổi nào trong khung Request để lưu.");
            return;
        }
        byte[] fixed = RawHttp.length(edited);
        boolean ok = engine.updateApiRequestFromComposer(g, shown, g.service(), fixed, null);
        if (ok) {
            req.show(g.service(), fixed);
            ui.flash(shown == null || shown.original()
                    ? "Đã lưu request gốc của " + Text.apiLabel(g.gid()) + " (khôi phục được bản lúc bắt)."
                    : "Đã lưu request của " + shown.roleName() + ".");
        }
    }

    private void pretty(themythofcrawl.model.Service to, byte[] cur) {
        byte[] out = RawHttp.pretty(cur);
        if (out == null) {
            ui.flash("Request này không có body JSON");
            return;
        }
        req.put(to, out);
    }

    private void formatCurrentRequestJson() {
        if (shownHeld != null) {
            byte[] cur = currentEditorBytes(shownHeld.originalRequest());
            pretty(shownHeld.service(), cur);
        } else if (shownGroup != null) {
            byte[] base = engine.requestOf(shownGroup, shown != null ? shown : shownGroup.origResult());
            byte[] cur = currentEditorBytes(base);
            pretty(shownGroup.service(), cur);
        } else {
            ui.flash("Chọn một API, một vai trò hoặc một request đang chờ duyệt trước.");
        }
    }

    private void restoreOriginalRequest() {
        if (shownHeld != null) {
            shownHeld.draft(null);
            req.show(shownHeld.service(), shownHeld.originalRequest());
            ui.flash("Đã khôi phục Request gốc đang chờ duyệt.");
        } else if (shownGroup != null) {
            RoleResult r = shown != null ? shown : shownGroup.origResult();
            if (r.original() && shownGroup.originalEdited()) {
                if (ui.confirmDialog("Khôi phục request lúc bắt cho " + Text.apiLabel(shownGroup.gid())
                        + "?\nBản đã sửa của tài khoản crawl sẽ bị thay bằng bản lúc bắt.")) {
                    engine.restoreCapturedRequest(shownGroup);
                    req.show(shownGroup.service(), engine.editedRequestOf(shownGroup, r));
                    ui.flash("Đã khôi phục request lúc bắt của " + Text.apiLabel(shownGroup.gid()) + ".");
                }
                return;
            }
            if (!r.original() && r.customRequest() != null) {
                engine.setCustomRequest(shownGroup, r, null);
                req.show(shownGroup.service(), engine.editedRequestOf(shownGroup, r));
                ui.flash("Đã bỏ request sửa tay của " + r.roleName() + ".");
                return;
            }
            req.show(shownGroup.service(), engine.editedRequestOf(shownGroup, r));
            ui.flash("Đã bỏ thay đổi chưa lưu.");
        } else {
            ui.flash("Chọn một API hoặc một vai trò trước.");
        }
    }

    /** "Thao tác": the right-click menu of what is picked, then what is about the whole tree. */
    private JPopupMenu menu() {
        BranchTree of = used();
        ui.useSource(of);
        ClusterMenu m = TreeMenus.menu(ui, of, bar.at(), 16, 16);
        if (m == null) {
            m = ClusterMenu.popup();
        }
        m.cluster(Theme.Cluster.VIEW);
        ClusterMenu all = m.sub("Cả trang", Icons::branch);
        all.item("Mở hết", Icons::chevronsDown, "bên phải", () -> tree.expandFolders(true));
        all.item("Thu hết", Icons::chevronsUp, "bên phải", () -> tree.expandFolders(false));
        ui.branchLooks(all);
        all.check("Khung chi tiết", "Ctrl+Alt+2", detailVisible(), on -> toggleDetail());
        ui.top.lines(all);
        all.item(window == null ? "Mở trang này ở cửa sổ riêng" : "Gắn lại vào tab", Icons::window, this::toggleWindow);
        side.lines(all.sub("Danh sách nhánh", Icons::layers));
        all.cluster(Theme.Cluster.MINOR);
        all.check("Hiện API tài khoản này chưa gọi", ui.project.showMissing(), on -> {
            ui.project.setShowMissing(on);
            ui.project.syncSoon();
            build();
        }).setToolTipText("Mỗi nhánh có thêm 1 dòng mờ: API trong danh sách chuẩn mà tài khoản đang mở chưa gọi");
        all.cluster(Theme.Cluster.MINOR);
        all.item("Hướng dẫn chặn và gửi lại...", Icons::info,
                () -> Ui.popover(bar.at(), "Chặn và gửi lại", Help.GATE));
        all.item("Hướng dẫn chọn nhiều...", Icons::info, () -> Ui.popover(bar.at(), "Chọn nhiều", Help.SELECT));
        return m.menu();
    }

    private void onSelected() {
        if (tree.restoring()) {
            return;
        }
        ui.useSource(tree.selectionCount() > 0 ? tree : side.tree);
        work();
        if (tree.selectionCount() > 1) {
            ui.flash("Đang chọn " + tree.selectionCount() + " mục = " + tree.selectedGroups().size() + " API");
        }
        Node n = tree.selectedNode();
        syncPicked();
        if (n == null) {
            return;
        }
        PendingRequest pr = BranchTree.heldOf(n);
        if (pr != null) {
            showHeldEntry(pr);
            return;
        }
        ApiGroup g = BranchTree.groupOf(n);
        if (g == null) {
            return;
        }
        RoleResult r = n.payload instanceof Object[] arr && arr.length > 1 && arr[1] instanceof RoleResult x ? x : g.origResult();
        showEntry(g, r);
    }

    private void showHeldEntry(PendingRequest pr) {
        keepHeld();
        shownHeld = pr;
        shownGroup = null;
        shown = null;
        callTabs.held(pr);
        pair.panel.asking(true);
        pair.say("đang giữ, sửa ở đây được rồi bấm Gửi tới site", null, "Chưa gửi tới site");
        req.show(pr.service(), pr.originalRequest());
        if (pr.draft() != null) {
            req.put(pr.service(), pr.draft());
        }
        resp.show(pr.service(), heldPreviewBytes(pr));
    }

    /**
     * Builds an ISO-8859-1-safe synthetic HTTP preview for held-at-proxy requests so both Burp's
     * {@code HttpResponseEditor} and headless test viewers render cleanly without UTF-8 mojibake.
     */
    static byte[] heldPreviewBytes(PendingRequest pr) {
        String host = pr.service() != null ? pr.service().hostLabel() : "";
        String branch = asciiSafe(pr.branchName());
        String reason = asciiSafe(pr.reason());
        String preview = "HTTP/1.1 000 HELD AT PROXY\r\n"
                + "X-JCrawl-Status: HELD_PENDING (CHUA GUI TOI site)\r\n"
                + "X-JCrawl-Branch: " + branch + "\r\n"
                + (host.isEmpty() ? "" : "X-JCrawl-Host: " + asciiSafe(host) + "\r\n")
                + "X-JCrawl-Rule: " + reason + "\r\n"
                + "\r\n"
                + "[REQUEST DANG DUOC GIU TAI PROXY - CHUA GUI TOI site]\n"
                + "Nhanh dich : " + branch + "\n"
                + (host.isEmpty() ? "" : "Host       : " + asciiSafe(host) + "\n")
                + "Ly do chan : " + reason + "\n"
                + "Thoi diem  : " + pr.timeHms() + "\n\n"
                + "Thao tac nhanh ngay phia tren:\n"
                + "  1. Sua truc tiep Raw HTTP ben trai (neu can)\n"
                + "  2. Bam 'Gui toi site' de gui that\n"
                + "  3. Bam 'Giu tren cay' de giu lai, khong gui\n"
                + "  4. Bam 'Huy request' de huy han\n";
        return preview.getBytes(StandardCharsets.ISO_8859_1);
    }

    static String asciiSafe(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        String norm = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(norm.length());
        for (int i = 0; i < norm.length(); i++) {
            char c = norm.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) {
                continue;
            }
            if (c == 'đ') {
                sb.append('d');
            } else if (c == 'Đ') {
                sb.append('D');
            } else if (c == '\u2014' || c == '\u2013') {
                sb.append('-');
            } else if (c == '\u00B7') {
                sb.append('|');
            } else if (c <= 0x7E) {
                sb.append(c);
            } else {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    /** What is picked changed: the number on the send button, the path in the status bar, the title of the own window. */
    void syncPicked() {
        bar.count(tree.selectedHeld().size() + tree.selectedGroups().size());
        ui.syncPicked();
        if (window != null) {
            window.setTitle(detachedTitle());
        }
    }

    String detachedTitle() {
        return Text.EXT_NAME + " - " + currentBreadcrumbPath();
    }

    String currentBreadcrumbPath() {
        Node n = used().selectedNode();
        if (n != null) {
            if (n.kind == Node.Kind.FOLDER || n.kind == Node.Kind.APIS) {
                return BranchTree.branchOf(n);
            }
            PendingRequest pr = BranchTree.heldOf(n);
            if (pr != null) {
                return pr.branchName() + " > Chờ duyệt: " + pr.method() + " " + Text.shortPath(pr.path(), 32);
            }
            ApiGroup g = BranchTree.groupOf(n);
            if (g != null) {
                return g.branch() + " > " + Text.apiLabel(g.gid()) + " " + g.method() + " " + Text.shortPath(g.path(), 32);
            }
        }
        return engine.activeBranch().name();
    }

    private void showEntry(ApiGroup g, RoleResult r) {
        shownHeld = null;
        shownGroup = g;
        ui.project.setDoing(g);
        shown = r;
        callTabs.show(g);
        pair.panel.asking(false);
        pair.about(g, r);
        req.show(g.service(), engine.editedRequestOf(g, r));
        resp.show(g.service(), engine.responseOf(g, r));
        shownState = r.state() + "/" + r.responseBlob();
    }

    /** A response that arrives for the entry below the tree is shown without re-selecting it. */
    void dirty(Set<ApiGroup> gs) {
        if (shownHeld == null && shownGroup != null && gs.contains(shownGroup) && shown != null
                && !(shown.state() + "/" + shown.responseBlob()).equals(shownState)) {
            showEntry(shownGroup, shown);
        } else if (shownHeld == null && shownGroup != null && gs.contains(shownGroup)) {
            callTabs.changed();
        }
    }

    /**
     * Real-time push callback fired directly on the EDT whenever {@link ProxyInterceptQueue} changes
     * (new request intercepted, resolved externally, or released). Rebuilds the visible Tree immediately
     * without waiting for timer polling or tab switching.
     */
    void onProxyQueueChanged(boolean activeTab) {
        List<PendingRequest> pending = engine.proxyQueue().pending();
        int curCount = pending.size();
        boolean grew = curCount > lastKnownHeldCount;
        lastKnownHeldCount = curCount;

        // If currently displayed held request was resolved externally (from the queue), clear it live
        if (shownHeld != null) {
            long id = shownHeld.id();
            boolean stillPending = pending.stream().anyMatch(p -> p.id() == id);
            if (!stillPending) {
                shownHeld = null;
                nothing();
            }
        }

        stale = true;
        if (side.split.isShowing() || activeTab || window != null) {
            build();
            if (grew && shownHeld == null && !pending.isEmpty()) {
                tree.revealHeldNode(pending.get(pending.size() - 1).id());
            }
            syncPicked();
            tree.tree.revalidate();
            tree.tree.repaint();
        }
    }

    void refreshIfVisible() {
        if (stale && side.split.isShowing()) {
            build();
            syncPicked();
        }
    }

    void toggleWindow() {
        if (window != null) {
            closeWindow();
            return;
        }
        window = new JFrame(detachedTitle());
        window.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                closeWindow();
            }
        });
        panel.remove(content);
        panel.add(placeholder, BorderLayout.CENTER);
        panel.revalidate();
        panel.repaint();
        JCheckBox onTop = new JCheckBox("Luôn nằm trên các cửa sổ khác");
        onTop.setOpaque(false);
        onTop.addActionListener(Ui.safe(e -> window.setAlwaysOnTop(onTop.isSelected())));
        BarButton back = PageTools.tool(Icons::window, "Gắn lại vào tab", "đưa trang này về tab Burp", this::closeWindow);
        JPanel rootPanel = new JPanel(new BorderLayout());
        rootPanel.add(bar.window(open(), close(), back, onTop), BorderLayout.NORTH);
        rootPanel.add(content, BorderLayout.CENTER);
        window.getContentPane().add(rootPanel);
        Theme.track(rootPanel);
        try {
            ui.host.applyTheme(rootPanel);
        } catch (RuntimeException ignored) {
            // outside Burp
        }
        window.setSize(new Dimension(980, 900));
        window.setLocationRelativeTo(panel);
        window.setVisible(true);
        words(windowBtn, "Gắn lại vào tab", "đưa trang này về tab Burp");
    }

    void closeWindow() {
        if (window == null) {
            return;
        }
        JFrame w = window;
        window = null;
        w.dispose();
        panel.remove(placeholder);
        panel.add(content, BorderLayout.CENTER);
        panel.revalidate();
        panel.repaint();
        bar.windowClosed();
        words(windowBtn, "Mở cửa sổ riêng", "tách trang này ra một cửa sổ, kéo sang màn hình thứ 2 được");
    }

    private static void words(BarButton b, String name, String tip) {
        b.setToolTipText(name + ": " + tip);
        b.getAccessibleContext().setAccessibleName(name);
    }

    void dispose() {
        closeWindow();
    }

    PendingRequest shownHeld() {
        return shownHeld;
    }

    JFrame detachedWindow() {
        return window;
    }

    // =================================================================== V_7.0 hideable layout
    boolean detailVisible() {
        return lower.on();
    }

    /** Hide / show the Request / Response pane under the APIs (Ctrl+Alt+2 while this view is open). */
    void setDetailVisible(boolean on) {
        if (lower.on() != on) {
            lower.open(on);
        }
    }

    /** V_16.25: Enter, a double click on an API, one of its roles or a held request: what is known about it, also when that part is closed. */
    private void openPicked() {
        Node n = tree.selectedNode();
        if (n != null && (BranchTree.heldOf(n) != null || BranchTree.groupOf(n) != null)) {
            setDetailVisible(true);
        }
    }

    void toggleDetail() {
        setDetailVisible(!detailVisible());
    }

    /** V_16.23: the list of branches, on this page. */
    void setSideVisible(boolean on) {
        side.show(on);
        ui.uiPrefs.set(KEY_SIDE, on ? "1" : "0");
    }

    /** The line above the APIs: the branch, with or without what is below it, send all of it (Ctrl+Alt+3). */
    boolean toolbarVisible() {
        return head.panel.isVisible();
    }

    void setToolbarVisible(boolean on) {
        head.panel.setVisible(on);
        panel.revalidate();
    }

    boolean maximized() {
        return !side.shown() && !detailVisible() && !toolbarVisible() && !ui.headerVisible();
    }

    /** Ctrl+Alt+0: only the APIs (with their column header) stay on screen. */
    void toggleMaximized() {
        boolean max = !maximized();
        setSideVisible(!max);
        setDetailVisible(!max);
        setToolbarVisible(!max);
        ui.setHeaderVisible(!max);
    }

    static final String KEY_DETAIL = "tmoc.ui.tree.", KEY_SIDE = "tmoc.ui.tree.branches", KEY_DETAIL_BEFORE = "tmoc.ui.tree.detail.v7";
}
