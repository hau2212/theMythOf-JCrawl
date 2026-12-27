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
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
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
import themythofcrawl.ui.kit.Pill;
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
    private static final String CARD_API = "api";
    private static final String CARD_HELD = "held";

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
    final PageRow bar;
    private final JButton windowBtn;
    final JButton more;
    private final JPanel topHeaderStack;
    private final CardLayout cards = new CardLayout();
    private final JPanel middle = new JPanel(cards);

    private static final String NOTHING = " Request: chọn một API, một vai trò hoặc một request đang chờ duyệt ở trên";
    private final JLabel reqLabel = Ui.bold(NOTHING);
    private final JLabel respLabel = Ui.bold(" Response");
    private final TypedViewer req;
    private final UiHost.Viewer resp;

    // Contextual inline action bar right above the Request/Response editors
    private final CardLayout inlineCardLayout = new CardLayout();
    private final JPanel inlineActionBar = new JPanel(inlineCardLayout);
    private final Pill heldBadge = new Pill("Chờ duyệt · Chưa gửi", t -> t.danger, t -> Icons.strategyShield(t.danger.text(), 12));
    private final JLabel heldMeta = Ui.muted("");
    private final JButton quickSendBtn;
    private final JButton quickSaveBtn;
    private final JButton quickActionBtn;
    private final JButton quickComposerBtn;

    final MarkDialogs.Strip markStrip;
    final CallTabs callTabs;
    private JFrame window;
    private final SideSplit lower;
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
        tree.tree.getAccessibleContext().setAccessibleName("Các API theo nhánh");
        blank = new ApiBlank(ui);
        head = new BranchHead(ui, this::look).reveal(p -> tree.selectHeld(p.id()));

        bar = new PageRow(ui, this::sendSelectedItems,
                "Gửi tới site các mục đang chọn, bằng mọi vai trò đang bật (gồm cả request chờ duyệt)", this::menu);
        more = bar.more;
        // V_16.15: the view tools are icons (their names are in the tooltips); the picked path is in the status bar
        BarButton open = PageRow.tool(Icons::chevronsDown, "Mở hết", "mở mọi nhánh và nhóm ở bên phải", () -> tree.expandFolders(true));
        BarButton close = PageRow.tool(Icons::chevronsUp, "Thu hết", "thu gọn mọi nhánh ở bên phải", () -> tree.expandFolders(false));
        windowBtn = PageRow.tool(Icons::window, "Mở cửa sổ riêng", "tách trang này ra một cửa sổ, kéo sang màn hình thứ 2 được", this::toggleWindow);
        CrawlRoleButton role = new CrawlRoleButton(ui, true);
        CrawlRoleButton roleShort = new CrawlRoleButton(ui, false);
        bar.row.left(open, close, windowBtn).right(role, roleShort, bar.send, more)
                .foldInto("role", roleShort, role).fold("window", windowBtn).fold("roleShort", roleShort).fold("open", open, close);

        JPanel topStack = new JPanel(new BorderLayout());
        topStack.setOpaque(false);
        topStack.add(bar.panel, BorderLayout.NORTH);
        markStrip = new MarkDialogs.Strip(ui);
        topStack.add(markStrip, BorderLayout.CENTER);
        this.topHeaderStack = topStack;

        // Editable Request viewer right inside TreeTab (Tree-First inline quick edit!)
        req = new TypedViewer(ui.host.requestViewer(true));
        resp = ui.host.responseViewer();

        // ---- Card 1: Normal API / Role inline quick-edit & quick-send bar
        quickSendBtn = Ui.solidSend("Gửi ngay", t -> Icons.send(t.send.onSolid(), 12), null);
        quickSendBtn.setToolTipText("Gửi trực tiếp nội dung Request đang hiển thị (kể cả phần bạn vừa sửa tại chỗ)");
        quickSendBtn.addActionListener(Ui.safe(e -> quickSendCurrent()));

        quickSaveBtn = Ui.tonalBtn("Lưu request", t -> Icons.check(t.success.text(), 12), t -> t.success);
        quickSaveBtn.setToolTipText("Lưu request vừa sửa (thêm / xóa / sửa header, body, path). Dòng Tài khoản crawl: sửa request gốc,"
                + " mọi vai trò dựng lại từ đó; bản lúc bắt được giữ để khôi phục. Dòng vai trò: chỉ sửa request của vai trò đó.");
        quickSaveBtn.addActionListener(Ui.safe(e -> quickSaveEdit()));

        JButton fmtJsonApiBtn = Ui.secondaryBtn("Định dạng JSON", null);
        fmtJsonApiBtn.setToolTipText("Định dạng đẹp JSON Body và cập nhật Content-Length");
        fmtJsonApiBtn.addActionListener(Ui.safe(e -> formatCurrentRequestJson()));

        JButton resetApiBtn = Ui.secondaryBtn("Khôi phục", t -> Icons.undo(t.muted, 12));
        resetApiBtn.setToolTipText("Dòng Tài khoản crawl đã sửa: đưa về đúng request lúc bắt. Dòng khác: bỏ thay đổi chưa lưu.");
        resetApiBtn.addActionListener(Ui.safe(e -> restoreOriginalRequest()));

        JButton[] qaRef = new JButton[1];
        quickActionBtn = Ui.secondaryBtn("Chặn & gửi lại", t -> Icons.withChevron(Icons.strategyShield(t.accent.text(), 12), t.fg));
        quickActionBtn.setToolTipText("API này: chờ duyệt, giữ lại hay cho đi thẳng, và gửi lại với ID khác");
        quickActionBtn.addActionListener(Ui.safe(e -> {
            if (shownGroup != null) {
                ActionMenus.forApi(ui, shownGroup, shown != null ? List.of(shown) : List.of(), this::onSelected).below(qaRef[0]);
            } else {
                ClusterMenu m = ClusterMenu.popup();
                ActionMenus.general(m, ui, qaRef[0], null);
                m.below(qaRef[0]);
            }
        }));
        qaRef[0] = quickActionBtn;

        quickComposerBtn = Ui.secondaryBtn("Soạn request...", t -> Icons.edit(t.info.text(), 12));
        quickComposerBtn.setToolTipText("Sửa rồi gửi thử bằng một hay nhiều vai trò, tới địa chỉ khác, so các lần gửi, rồi mới lưu");
        quickComposerBtn.addActionListener(Ui.safe(e -> {
            if (shownGroup != null) {
                ComposerForm.open(panel, engine, shownGroup, shown, () -> {
                    ui.syncHeader();
                    if (shownGroup != null && shown != null) {
                        showEntry(shownGroup, shown);
                    }
                });
            }
        }));

        JPanel apiQuickCard = new JPanel(new BorderLayout(6, 0)) {
            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(t.surfaceAlt);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(1, 0, 1, 0, t.border),
                        BorderFactory.createEmptyBorder(3, 6, 3, 6)));
            }
        };
        apiQuickCard.setOpaque(true);
        apiQuickCard.setBackground(Theme.current().surfaceAlt);
        apiQuickCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 1, 0, Theme.current().border),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));
        apiQuickCard.add(Ui.flow(FlowLayout.LEFT, quickSendBtn, quickSaveBtn, fmtJsonApiBtn, resetApiBtn), BorderLayout.WEST);
        apiQuickCard.add(Ui.flow(FlowLayout.RIGHT, quickActionBtn, quickComposerBtn), BorderLayout.EAST);

        // ---- Card 2: Live HELD_PENDING inline quick-resolve bar (NO popup needed!)
        JButton heldForwardBtn = Ui.solidSend("Gửi tới site", t -> Icons.send(t.send.onSolid(), 12), null);
        heldForwardBtn.setToolTipText("Gửi ngay request này tới site, kèm mọi chỉnh sửa bên dưới");
        heldForwardBtn.addActionListener(Ui.safe(e -> resolveShownHeld(ResolutionKind.FORWARD)));

        JButton heldSaveDraftBtn = Ui.tonalBtn("Giữ trên cây",
                t -> Icons.strategyShield(t.warning.text(), 12), t -> t.warning);
        heldSaveDraftBtn.setToolTipText("Lưu request vào Cây để xem/gửi sau, không gửi tới site ngay");
        heldSaveDraftBtn.addActionListener(Ui.safe(e -> resolveShownHeld(ResolutionKind.HOLD_AND_SPOOF)));

        JButton heldDropBtn = Ui.dangerBtn("Hủy request", t -> Icons.stop(t.danger.text(), 12));
        heldDropBtn.setToolTipText("Hủy request tại Proxy: không gửi tới site và không lưu");
        heldDropBtn.addActionListener(Ui.safe(e -> resolveShownHeld(ResolutionKind.DROP)));

        JButton heldFmtBtn = Ui.secondaryBtn("JSON", null);
        heldFmtBtn.setToolTipText("Định dạng đẹp JSON Body và cập nhật Content-Length");
        heldFmtBtn.addActionListener(Ui.safe(e -> formatCurrentRequestJson()));

        JButton heldQueueBtn = Ui.secondaryBtn("Hàng chờ...", t -> Icons.strategyShield(t.muted, 12));
        heldQueueBtn.setToolTipText("Mở cửa sổ Hàng chờ");
        heldQueueBtn.addActionListener(Ui.safe(e -> ui.queue.show()));

        JPanel heldQuickCard = new JPanel(new BorderLayout(8, 0)) {
            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(t.danger.fill());
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(1, 0, 1, 0, t.danger.border()),
                        BorderFactory.createEmptyBorder(3, 6, 3, 6)));
            }
        };
        heldQuickCard.setOpaque(true);
        heldQuickCard.setBackground(Theme.current().danger.fill());
        heldQuickCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 1, 0, Theme.current().danger.border()),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));

        heldMeta.setMinimumSize(new Dimension(0, 18));
        JPanel heldLeft = new JPanel(new BorderLayout(6, 0));
        heldLeft.setOpaque(false);
        heldLeft.setMinimumSize(new Dimension(0, 22));
        heldLeft.add(heldBadge, BorderLayout.WEST);
        heldLeft.add(heldMeta, BorderLayout.CENTER);

        heldQuickCard.add(heldLeft, BorderLayout.CENTER);
        heldQuickCard.add(Ui.flow(FlowLayout.RIGHT, heldForwardBtn, heldSaveDraftBtn, heldDropBtn, heldFmtBtn, heldQueueBtn),
                BorderLayout.EAST);

        inlineActionBar.add(apiQuickCard, CARD_API);
        inlineActionBar.add(heldQuickCard, CARD_HELD);
        inlineCardLayout.show(inlineActionBar, CARD_API);

        JPanel rq = new JPanel(new BorderLayout());
        rq.add(reqLabel, BorderLayout.NORTH);
        rq.add(req.component(), BorderLayout.CENTER);
        JPanel rs = new JPanel(new BorderLayout());
        rs.add(respLabel, BorderLayout.NORTH);
        rs.add(resp.component(), BorderLayout.CENTER);
        JSplitPane viewers = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, rq, rs);
        viewers.setResizeWeight(0.5);


        JPanel bottomPane = new JPanel(new BorderLayout(0, 0));
        bottomPane.add(inlineActionBar, BorderLayout.NORTH);
        callTabs = new CallTabs(ui, viewers);
        bottomPane.add(callTabs, BorderLayout.CENTER);

        tree.sections();
        tree.onRebuilt(this::work);                 // a branch that is worked on may have another name now
        JScrollPane scroll = MainPanel.scroll(tree.tree);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        TreeColumns.installHeader(tree.tree, scroll);
        middle.add(scroll, "apis");
        middle.add(blank.panel, "empty");
        JPanel main = new JPanel(new BorderLayout());
        main.add(head.panel, BorderLayout.NORTH);
        main.add(middle, BorderLayout.CENTER);
        main.setMinimumSize(new Dimension(Theme.current().scaled(200), Theme.current().scaled(90)));
        bottomPane.setMinimumSize(new Dimension(0, 120));
        viewers.setPreferredSize(new Dimension(600, 200));
        lower = new SideSplit(ui.uiPrefs, KEY_DETAIL, main, bottomPane, true);
        side = new BranchSide(ui, false, false, lower.split).onPick(this::picked).onEverything(() -> look(List.of(), head.deep())).onGone(left -> look(left, head.deep()));
        if ("0".equals(ui.uiPrefs.get(KEY_DETAIL_BEFORE)) && ui.uiPrefs.get(KEY_DETAIL + "side") == null) {
            lower.open(false);                       // closed in an older version
        }
        if ("0".equals(ui.uiPrefs.get(KEY_SIDE))) {
            side.show(false);
        }
        content.add(topHeaderStack, BorderLayout.NORTH);
        content.add(side.split, BorderLayout.CENTER);
        placeholder.add(new JLabel("Trang này đang mở ở cửa sổ riêng."));
        placeholder.add(Ui.secondaryBtn("Gắn lại vào tab", null));
        ((JButton) placeholder.getComponent(1)).addActionListener(Ui.safe(e -> closeWindow()));
        panel.add(content, BorderLayout.CENTER);
        syncPicked();
        syncQuickButtons();
    }

    // =================================================================== which branch is shown
    /** The user clicked a branch in the list. */
    private void picked() {
        ui.useSource(side.tree);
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
        head.show(side.chosen());
        boolean none = tree.empty();
        int all = engine.groups().size();
        if (none && all > 0) {
            blank.branch(side.chosen().size(), !head.deep() && head.deeper(), all, this::clearFocusBranch);
        } else if (none) {
            blank.nothing();
        }
        cards.show(middle, none ? "empty" : "apis");
        lower.filled(all > 0 || engine.proxyQueue().pendingCount() > 0);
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
            tree.selectGroup(g);
            showEntry(g, g.origResult());
        }
        syncPicked();
    }

    private void syncQuickButtons() {
        boolean hasApi = shownGroup != null && shownHeld == null;
        quickSendBtn.setEnabled(hasApi);
        quickSaveBtn.setEnabled(hasApi);
        quickComposerBtn.setEnabled(hasApi);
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
                heldGone(r.done() > 0);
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
            heldGone(r.done() > 0 && HeldSend.sends(kind));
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

    private void heldGone(boolean sent) {
        shownHeld = null;
        inlineCardLayout.show(inlineActionBar, CARD_API);
        respLabel.setText(sent ? " Response: đang gửi tới site..." : " Response");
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
        quickSendBtn.setEnabled(false);
        respLabel.setText(" Response: đang gửi tới site...");
        Thread t = new Thread(() -> {
            Engine.AdHocSendResult res = engine.sendAdHocRequest(g.service(), payload, null, g, ActionEngine.ActionMode.NONE);
            SwingUtilities.invokeLater(() -> {
                quickSendBtn.setEnabled(shownGroup != null);
                if (res.error() != null && !res.error().isEmpty()) {
                    respLabel.setText(" Response: không gửi được, " + res.error());
                    resp.show(g.service(), ("Loi gui request: " + asciiSafe(res.error()))
                            .getBytes(StandardCharsets.ISO_8859_1));
                } else {
                    respLabel.setText(" Response vừa gửi: mã " + res.status() + ", "
                            + HistoryPane.number(res.response() != null ? res.response().length : 0) + " byte, " + HistoryPane.number((int) Math.min(Integer.MAX_VALUE, res.elapsedMs())) + " ms");
                    resp.show(g.service(), res.response());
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
        ClusterMenu m = TreeMenus.menu(ui, of, more, 16, 16);
        if (m == null) {
            m = ClusterMenu.popup();
        }
        m.cluster(Theme.Cluster.VIEW);
        ClusterMenu all = m.sub("Cả trang", Icons::branch);
        all.item("Mở hết", Icons::chevronsDown, "bên phải", () -> tree.expandFolders(true));
        all.item("Thu hết", Icons::chevronsUp, "bên phải", () -> tree.expandFolders(false));
        all.check("Danh sách nhánh bên trái", "Ctrl+Alt+1", side.shown(), on -> toggleSide());
        all.check("Khung chi tiết", "Ctrl+Alt+2", detailVisible(), on -> toggleDetail());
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
                () -> Ui.popover(more, "Chặn và gửi lại", Help.GATE));
        all.item("Hướng dẫn chọn nhiều...", Icons::info, () -> Ui.popover(more, "Chọn nhiều", Help.SELECT));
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
        callTabs.show(null);
        String host = pr.service() != null ? pr.service().hostLabel() : "";
        String meta = pr.method() + " " + Text.shortPath(pr.path(), 34)
                + (host.isEmpty() ? "" : " · " + host) + " · " + pr.reason();
        heldMeta.setText(meta);
        heldMeta.setToolTipText(meta);
        inlineCardLayout.show(inlineActionBar, CARD_HELD);
        reqLabel.setText(" Request đang giữ, sửa ở đây được rồi bấm Gửi tới site: " + pr.url());
        respLabel.setText(" Response: chưa có, request chưa được gửi tới site");
        req.show(pr.service(), pr.originalRequest());
        if (pr.draft() != null) {
            req.put(pr.service(), pr.draft());
        }
        resp.show(pr.service(), heldPreviewBytes(pr));
        syncQuickButtons();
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
                + "  3. Bam 'Luu nhap' de giu lai tren Cay (khong gui)\n"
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
        inlineCardLayout.show(inlineActionBar, CARD_API);
        Object st = r.status() != null ? r.status() : r.state();
        reqLabel.setText(g.bare() ? " Request: " + Engine.NO_REQUEST
                : " Request của " + r.roleName() + ", sửa ở đây được: " + Text.apiLabel(g.gid()) + ", " + g.endpoint());
        respLabel.setText(" Response của " + r.roleName() + ": " + (r.status() != null ? "mã " + st : st) + (r.length() != null ? ", độ dài " + HistoryPane.number(r.length()) : ""));
        req.show(g.service(), engine.editedRequestOf(g, r));
        resp.show(g.service(), engine.responseOf(g, r));
        shownState = r.state() + "/" + r.responseBlob();
        syncQuickButtons();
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
                inlineCardLayout.show(inlineActionBar, CARD_API);
                if (shownGroup != null && shown != null) {
                    showEntry(shownGroup, shown);
                } else {
                    reqLabel.setText(NOTHING);
                    respLabel.setText(" Response");
                    syncQuickButtons();
                }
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
        onTop.addActionListener(Ui.safe(e -> window.setAlwaysOnTop(onTop.isSelected())));
        JPanel rootPanel = new JPanel(new BorderLayout());
        rootPanel.add(Ui.flow(FlowLayout.LEFT, onTop), BorderLayout.NORTH);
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
        windowBtn.setToolTipText("Gắn lại vào tab: đưa cây về tab Burp");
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
        windowBtn.setToolTipText("Mở cửa sổ riêng: tách cây ra một cửa sổ (kéo sang màn hình thứ 2)");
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

    void toggleDetail() {
        setDetailVisible(!detailVisible());
    }

    /** V_16.23: the list of branches (Ctrl+Alt+1). */
    void setSideVisible(boolean on) {
        side.show(on);
        ui.uiPrefs.set(KEY_SIDE, on ? "1" : "0");
    }

    void toggleSide() {
        setSideVisible(!side.shown());
    }

    boolean toolbarVisible() {
        return topHeaderStack.isVisible();
    }

    void setToolbarVisible(boolean on) {
        topHeaderStack.setVisible(on);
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
