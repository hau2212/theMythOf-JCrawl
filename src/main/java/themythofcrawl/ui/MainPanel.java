package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.swing.AbstractAction;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.JTextComponent;

import themythofcrawl.app.Changes;
import themythofcrawl.app.Engine;
import themythofcrawl.app.PlaceMoves;
import themythofcrawl.app.Prefs;
import themythofcrawl.app.Removals;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.export.Reports;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.ToastPane;
import themythofcrawl.ui.theme.Theme;

/**
 * The extension's tab: crisp single-row adaptive header with Live Action Status & Quick Toggle +
 * ToastPane overlay + the tabs. A single Swing timer drains the engine's changes every 200 ms.
 */
public final class MainPanel {
    public static final int TICK_MS = 200;
    public static final String[] REPEATER_MODES = {"Gọn: G01•01_Admin, chép tên nhóm tab",
        "Gọn, chỉ vai trò lỗi hoặc lệch", "Đầy đủ: [G01:METHOD /path] 01_Admin"};

    /** The APIs an action applies to, and how to call them. */
    public record Scope(List<ApiGroup> groups, String label) {
    }

    final Engine engine;
    final Workspaces workspaces;
    final UiHost host;
    final String projectId;
    final Prefs uiPrefs;
    private final java.util.Map<String, PairLook> pairLooks = new java.util.HashMap<>();
    /** V_16.14: what Burp's history knows of every API. Only read. */
    final themythofcrawl.app.BurpHistory burpHistory;
    /** V_16.15: the first row (Bắt, Gửi vai trò, Chặn, Nhánh đích, counts, menu). */
    final TopBar top;
    final java.util.List<CrawlRoleButton> crawlRoles = new java.util.ArrayList<>();
    /** V_16.23: the lines above the messages of a call; the row they open is open or closed in all of them. */
    final java.util.List<CallBar> callBars = new java.util.ArrayList<>();
    private static final java.util.WeakHashMap<Engine, java.lang.ref.WeakReference<MainPanel>> BY_ENGINE =
            new java.util.WeakHashMap<>();

    /** The panel showing {@code engine}, or null (headless / not built yet). */
    static MainPanel forEngine(Engine engine) {
        if (engine == null) {
            return null;
        }
        synchronized (BY_ENGINE) {
            var ref = BY_ENGINE.get(engine);
            return ref != null ? ref.get() : null;
        }
    }

    /** The one that is open; for a window that does not know whose it is. */
    static MainPanel open() {
        synchronized (BY_ENGINE) {
            for (var ref : BY_ENGINE.values()) {
                if (ref.get() != null) {
                    return ref.get();
                }
            }
            return null;
        }
    }

    /** V_16.22: the requests that wait at the Proxy. */
    final QueueWindow queue;
    private Runnable proxyQueueListener;
    private Runnable policyLedgerListener;
    private int lastChromeWidth = 1280;

    private final JPanel main = new JPanel(new BorderLayout());
    final ToastPane toastPane = new ToastPane(main);
    final BackSteps steps = new BackSteps(toastPane);
    /** The old tabs; since V_14.10 its strip is hidden and the {@link Shell} rail + page bar drive it. */
    final JTabbedPane tabs = new Shell.HiddenTabs();
    /** V_7.0 grouped tabs: Báo cáo = Lịch sử + Excel; Cài đặt = Cấu hình + Log. */
    final JTabbedPane reportTabs = new JTabbedPane();   // kept empty for older callers; V_9.3 has no Báo cáo group
    /** V_9.3: the Cây tab shows the branch tree or the same APIs by time (old Lịch sử tab). */
    final JPanel treeViews = new JPanel(new java.awt.CardLayout());
    /** V_16.12: which view of the one Thu thập page is on screen: 0 Theo nhánh, 1 Theo thời gian, 2 Bảng API. */
    private int collectView;
    static final int VIEW_BRANCH = 0;
    static final int VIEW_TIME = 1;
    static final int VIEW_API = 2;
    private static final String[] VIEW_CARDS = {"branch", "time", "api"};
    /** V_16.12 Dự án > Đẩy lên server: the push list and the "Tự đẩy đang hỏi" queue on one page. */
    PushPage pushPage;
    private final Timer timer;
    private JFrame window;
    private Predicate<String> confirmHook;
    private final JPanel root = new JPanel(new BorderLayout()) {
        @Override
        public void updateUI() {
            super.updateUI();
            if (MainPanel.this.engine != null && MainPanel.this.timer != null) {
                syncHeader();
            }
        }
    };
    int repeaterMode;
    /** What was chosen the last time in the window "Gửi"; until Burp is closed. */
    SendForm.Choice sendChoice;
    /** What is being written in "Soạn request", for each API and account; until Burp is closed. */
    final Map<ApiGroup, Map<String, ComposerForm.Desk>> composing = new java.util.WeakHashMap<>();
    Object source;   // the JTable or BranchTree used last (what "selected" means)

    final SpotlightDialog spotlight;
    final ApiTab api;
    final TreeTab treeTab;
    /** V_16.24: "Đi theo nhánh đang bắt". */
    final Follow follow;
    final TimePage history;
    final RolesPage roles;
    final SettingsPage settings;
    /** V_16.17: Dự án > Danh sách API. */
    final OverviewPage overviewPage;
    final ListPage listPage;
    final QaPage qaPage;
    final ClientPage clientPage;
    final ExportPage exportPage;
    private OldTeam oldTeam;
    /** V_11.4: project of the open workspace (list x accounts, team sync, reports). */
    final ProjectService project;
    /** V_16.24: how far every branch is. */
    final Progress progress;
    final PlacesPage places;
    final MatrixPage matrix;
    final BugsPage bugs;
    final TrackingService tracking;

    /** V_14.10 for Burp's right-click menu: is "Đẩy lên server ngay" usable (Elastic configured)? */
    public boolean autoPushReady() {
        return autoPush.ready();
    }

    /**
     * V_15.12 "Thêm vào Danh sách đẩy" (Burp right-click): the exchanges as they happened join the list; nothing is
     * sent. EDT.
     */
    public void addToPushList(List<LoggerExportDialog.Row> rows) {
        pushListPage.follow();
        List<themythofcrawl.core.PushList.Item> in = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (LoggerExportDialog.Row r : rows) {
            in.add(new themythofcrawl.core.PushList.Item(0, r.service(), r.request(), r.response(), r.requestTimeMs(), r.tool(),
                    r.source(), "", now));
        }
        themythofcrawl.core.PushList.Added a = pushList.add(in);
        engine.log("Danh sách đẩy: thêm " + a.added() + " request" + (a.duplicates() > 0 ? ", " + a.duplicates() + " đã có sẵn" : "")
                + (a.overLimit() > 0 ? ", " + a.overLimit() + " vượt giới hạn " + themythofcrawl.core.PushList.MAX : "")
                + " (tổng " + pushList.size() + "). Không gửi gì tới web.", null);
        // V_16.13 (O1.4): the notice opens the page itself, no menu path to remember
        toastPane.showUndoToast((a.added() == 0 ? "Không thêm request nào vào Danh sách đẩy" : "Đã thêm " + a.added() + " request vào Danh sách đẩy")
                + (a.duplicates() > 0 ? ", " + a.duplicates() + " đã có sẵn" : "") + (a.twins() > 0 ? ", " + a.twins() + " trùng nên không chọn" : "")
                + (a.overLimit() > 0 ? ", " + a.overLimit() + " quá tối đa " + themythofcrawl.core.PushList.MAX : ""), "Mở danh sách", this::openPushList);
    }

    public int pushListSize() {
        return pushList.size();
    }

    /** V_16.14 (Burp right-click): highlights what changes in the path of a request of Burp's history. EDT. */
    public void markPath(themythofcrawl.model.Service s, String path) {
        MarkDialog.open(this, themythofcrawl.app.Marking.Where.of(s, path));
    }

    /** V_16.16 (Burp right-click): this request on Dự án > Đối chiếu, in the group its API is in. EDT. */
    public void showInCompare(themythofcrawl.app.Engine.Message m) {
        String[] rl = Text.requestLine(m.request());
        comparePage.reveal(m.service(), rl == null ? "GET" : rl[0], rl == null ? "/" : rl[1], m.request());
    }

    /** V_16.17: opens Dự án > Danh sách API in this view. EDT. */
    void openList(themythofcrawl.project.ApiList.View view) {
        selectTab(listPage.panel);
        listPage.view(view);
    }

    /** V_15.12: opens Dự án > Đẩy lên server. EDT. */
    public void openPushList() {
        selectTab(pushListPage.panel);
    }

    /** V_14.10 "Đẩy lên server ngay (không gửi lại)": asks, then writes the exchanges as they happened. EDT. */
    public void pushToServerNow(List<LoggerExportDialog.Row> rows) {
        PushForm.open(this, rows, PushForm.Want.of(true, r -> true));
    }

    final AutoPushService autoPush;
    /** V_14.10 new shell: rail with 5 areas, page bar, status bar. */
    final Shell shell;
    /** V_14.10 Hộp việc > Đang chờ. */
    final Inbox inbox;
    /** V_14.10 Tự đẩy đang hỏi, on Dự án > Đẩy lên server. */
    final AutoPushQueue autoPushQueue;
    /** V_15.12 "Danh sách đẩy": exchanges picked from Burp history, edited, then exported / pushed. */
    final themythofcrawl.core.PushList pushList = new themythofcrawl.core.PushList();
    final PushListPage pushListPage;
    private long statusBarAt;
    final ServerPage server;
    /** V_15.11 WCrawl web UI (beta): started on demand, stopped in {@link #dispose()}. */
    final WebBridge web = new WebBridge(this);
    /** V_16.13: working on two computers (parent, child, merging, settings of the project). */
    final Carry carry = new Carry(this);
    final themythofcrawl.app.Marking marking;
    /** V_16.16 Dự án > Đối chiếu: Burp history, the extension and the tracking server side by side. */
    final CompareService compare;
    final ComparePage comparePage;

    /** V_15.11 "Mở bản web (beta)": WCrawl in the browser on 127.0.0.1. EDT; the server starts off the EDT. */
    public void openWeb() {
        web.open();
    }

    public MainPanel(Engine engine, Workspaces workspaces, UiHost host, String projectId) {
        this.engine = engine;
        this.marking = new themythofcrawl.app.Marking(engine);
        this.burpHistory = new themythofcrawl.app.BurpHistory(engine);
        this.burpHistory.onChange(() -> javax.swing.SwingUtilities.invokeLater(this::historyRead));
        this.workspaces = workspaces;
        this.host = host;
        this.projectId = projectId;
        this.uiPrefs = UiPrefs.resolve(workspaces, engine);
        queue = new QueueWindow(this);
        WindowHabits.sizes(uiPrefs::get, uiPrefs::set);
        Ask.folder(() -> uiPrefs.get("tmoc.folder"), x -> uiPrefs.set("tmoc.folder", x));
        UiPrefs.applyStartup(this.uiPrefs);
        TreeColumns.load(this.uiPrefs);
        Ui.errorSink = msg -> engine.log("Lỗi giao diện: " + msg, null);
        top = new TopBar(this);
        main.add(top.panel, BorderLayout.NORTH);
        spotlight = new SpotlightDialog(this);
        toastPane.setModalOverlay(spotlight);
        project = new ProjectService(this);
        progress = new Progress(engine, p -> counted());
        api = new ApiTab(this);
        String savedLayout = uiPrefs.get(ApiTab.KEY_LAYOUT);
        if (savedLayout != null && savedLayout.contains("header=0")) {
            top.panel.setVisible(false);
        }
        history = new TimePage(this);
        roles = new RolesPage(this);
        settings = new SettingsPage(this);
        treeTab = new TreeTab(this);
        treeTab.side.like(api.side);
        follow = new Follow(this, System::currentTimeMillis, treeTab.following(), api.following());
        follow.install();
        places = new PlacesPage(this);
        matrix = new MatrixPage(this);
        top.pages(treeTab.bar, history.bar, api.barRow);
        bugs = new BugsPage(this);
        tracking = new TrackingService(this);
        autoPush = new AutoPushService(this);
        engine.setScopeAsk(this::askScope);
        shell = new Shell(this);
        compare = new CompareService(this);
        autoPushQueue = new AutoPushQueue(this);
        pushListPage = new PushListPage(this, pushList);
        inbox = new Inbox(this);
        // V_7.0 tab groups: Cây first (where most of the work happens), reports and settings grouped
        treeViews.add(treeTab.panel, VIEW_CARDS[VIEW_BRANCH]);
        treeViews.add(history.panel, VIEW_CARDS[VIEW_TIME]);
        treeViews.add(api.panel, VIEW_CARDS[VIEW_API]);
        pushPage = new PushPage(this);
        comparePage = new ComparePage(this);
        server = new ServerPage(this, tracking);
        overviewPage = new OverviewPage(this);
        listPage = new ListPage(this);
        qaPage = new QaPage(this);
        clientPage = new ClientPage(this);
        exportPage = new ExportPage(this);
        // V_16.12: the pages in rail order (Alt+1..9 follow this order; V_16.16: Đối chiếu is Alt+0, the others keep theirs). Cây, Theo thời gian and the API table are one
        // page (Thu thập) with one view switch; Danh sách đẩy and Chờ đẩy lên server are one page (Đẩy lên server).
        Object[][] t = {
            {"Thu thập", treeViews, "Mọi API: theo nhánh, theo thời gian hoặc bảng API; kết quả từng vai trò (Alt+1)"},
            {"Ma trận", matrix.panel, "Vai trò nào thấy / gọi được API nào: tìm lỗi phân quyền (Alt+2)"},
            {"Vai trò", roles.panel, "Các tài khoản để thử quyền: đăng nhập bằng gì, phiên còn hạn không (Alt+3)"},
            {"Đang chờ", inbox.panel, "Mọi việc đang chờ bạn, việc gấp ở trên (Alt+4)"},
            {"Cần xử lý", places.panel, "API chờ xếp chỗ, bắt trùng, chỗ đang giữ và lịch sử chỗ (Alt+5)"},
            {"Lỗi", bugs.panel, "Lỗi đã đánh dấu, bằng chứng của từng lỗi, xuất báo cáo (Alt+6)"},
            {"Danh sách API", listPage.panel, "Mọi API của dự án: tiến độ từng tài khoản, so với file chuẩn, phân quyền (Alt+7)"},
            {"Server", server.panel, "Round trên server theo dõi: việc cần làm, danh sách, thay đổi, tên và ghi chú (Alt+8)"},
            {"Đẩy lên server", pushPage.panel,
                "Request đã gom từ Burp history: đẩy thẳng lên server hoặc tạo file cho Logger++, và Tự đẩy đang hỏi (Alt+9)"},
            {"Đối chiếu", comparePage.panel, "API nào chỉ có trong Burp history, chỉ có ở JCrawl hoặc chỉ có trên server, và xử lý từng nhóm (Alt+0)"},
            {"Hỏi đáp", qaPage.panel, "Câu hỏi và ghi chú của từng API: viết, đính ảnh, xem như khách sẽ thấy"},
            {"Khách hàng", clientPage.panel, "File dùng chung với khách: đưa câu hỏi vào, đọc câu trả lời; các vòng gửi file riêng"},
            {"Cài đặt", settings.panel, "Mọi tùy chọn của JCrawl, và Hỗ trợ: Tự kiểm tra, Nhật ký, Báo lỗi (Ctrl+5)"},
            {"Tổng quan", overviewPage.panel, "Cả dự án trên một trang: tài khoản web, file chuẩn, nhóm, máy khác, vừa thay đổi"},
            {"Xuất file", exportPage.panel, "Mọi loại file: gửi khách, nội bộ, cho công cụ khác; các file đã xuất gần đây"}};
        for (Object[] x : t) {
            tabs.addTab((String) x[0], null, (Component) x[1], (String) x[2]);
        }
        shell.place(Shell.Area.COLLECT, treeViews);
        shell.place(Shell.Area.ACCESS, matrix.panel);
        shell.place(Shell.Area.ACCESS, roles.panel);
        shell.place(Shell.Area.INBOX, inbox.panel);
        shell.place(Shell.Area.INBOX, places.panel);
        shell.place(Shell.Area.INBOX, bugs.panel);
        shell.place(Shell.Area.PROJECT, overviewPage.panel);
        shell.place(Shell.Area.PROJECT, listPage.panel);
        shell.place(Shell.Area.PROJECT, qaPage.panel);
        shell.place(Shell.Area.PROJECT, clientPage.panel);
        shell.place(Shell.Area.PROJECT, exportPage.panel);
        shell.place(Shell.Area.PROJECT, server.panel);
        shell.place(Shell.Area.PROJECT, comparePage.panel);
        shell.place(Shell.Area.PROJECT, pushPage.panel);
        shell.place(Shell.Area.SETTINGS, settings.panel);
        shell.badge(Shell.Area.INBOX, inbox::total);
        shell.tools(comparePage.panel, comparePage.readNew, comparePage.undo);
        shell.tools(pushPage.panel, pushListPage.tools());
        shell.tools(server.panel, server.tools());
        shell.tools(matrix.panel, matrix.tools());
        shell.tools(roles.panel, roles.tools());
        shell.tools(bugs.panel, bugs.tools());
        shell.tools(places.panel, places.tools());
        shell.tools(overviewPage.panel, overviewPage.tools());
        shell.tools(listPage.panel, listPage.tools());
        shell.tools(qaPage.panel, qaPage.tools());
        shell.tools(clientPage.panel, clientPage.tools());
        shell.tools(exportPage.panel, exportPage.tools());
        shell.pageBar.fold("file", listPage.fileSays).squeeze("undo", listPage.undo, listPage.load).squeeze("folder", overviewPage.folder, exportPage.design, exportPage.quick);
        shell.foldPages();
        tracking.addListener(pushListPage::serverChanged);
        compare.onChange(shell::sync);
        tabs.addChangeListener(e -> {
            shell.sync();
            top.page();
        });
        tabs.addChangeListener(e -> {
            int i = tabs.getSelectedIndex();
            if (i >= 0) {
                themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.TAB, "Mở tab " + tabs.getTitleAt(i), "");
            }
            tick(true);
        });
        installClickLog();
        installStallWatch();
        AccountAbove.read(this);
        project.workspaceChanged();
        reportTabs.addChangeListener(e -> tick(true));
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.add(shell.pageBar, BorderLayout.NORTH);
        content.add(tabs, BorderLayout.CENTER);
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.add(shell.rail, BorderLayout.WEST);
        body.add(content, BorderLayout.CENTER);
        main.add(body, BorderLayout.CENTER);
        main.add(shell.statusBar, BorderLayout.SOUTH);
        shell.sync();
        top.page();
        root.add(toastPane, BorderLayout.CENTER);
        Ui.fastScroll(root);
        root.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                updateResponsiveChrome(root.getWidth());
            }
        });
        root.addHierarchyListener(new java.awt.event.HierarchyListener() {
            @Override
            public void hierarchyChanged(java.awt.event.HierarchyEvent e) {
                if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && root.isShowing()) {
                    root.removeHierarchyListener(this);
                    inbox.resume.say("");                    // V_16.15 (Q4): once, the first time the tab is looked at
                }
            }
        });
        installShortcuts();
        Theme.track(root);
        try {
            host.applyTheme(root);
        } catch (RuntimeException ignored) {
            // outside Burp
        }
        settings.load();
        updateResponsiveChrome(lastChromeWidth);
        synchronized (BY_ENGINE) {
            BY_ENGINE.put(engine, new java.lang.ref.WeakReference<>(this));
        }
        proxyQueueListener = () -> javax.swing.SwingUtilities.invokeLater(() -> {
            top.syncGate();
            boolean treeActive = selectedTab() == treeTab.panel;
            boolean apiActive = selectedTab() == api.panel;
            treeTab.onProxyQueueChanged(treeActive);
            api.onProxyQueueChanged(apiActive);
            queue.changed();
            settings.gateChanged();
            inbox.soon();
            statusBarAt = 0;
        });
        engine.proxyQueue().addListener(proxyQueueListener);

        policyLedgerListener = () -> javax.swing.SwingUtilities.invokeLater(() -> {
            top.syncGate();
            treeTab.syncPicked();
            queue.changed();
            settings.gateChanged();
        });
        engine.actionEngine().policyLedger().addListener(policyLedgerListener);

        carry.start();
        RowSize.keeper((size, wheel) -> LookPanel.keep(this, size, wheel));
        syncHeader();
        api.reloadAll();
        timer = new Timer(TICK_MS, e -> tick(false));
        timer.setCoalesce(true);
        timer.start();
    }

    public JPanel root() {
        return root;
    }

    JPanel headerPanel() {
        return top.panel;
    }

    /** V_7.0: hide / show the whole extension header to give the tables more room (Ctrl+Alt+H). */
    void setHeaderVisible(boolean on) {
        if (top.panel.isVisible() == on) {
            return;
        }
        top.panel.setVisible(on);
        main.revalidate();
        main.repaint();
        switches();
    }

    /** V_16.24: how requests and responses are shown, one for the pages that name the same {@code key}. */
    PairLook pairLook(String key) {
        return pairLooks.computeIfAbsent(key, k -> new PairLook(uiPrefs, k));
    }

    /** The request and response on the screen, null = this page shows none now. */
    TwoSides pair() {
        TwoSides p = isShowing(treeTab.panel) ? treeTab.pair() : isShowing(api.panel) ? api.pane.pair() : isShowing(bugs.panel) ? bugs.pair()
                : pushPage != null && isShowing(pushPage.panel) ? pushListPage.pair() : null;
        return p != null && p.isVisible() ? p : null;
    }

    /** Ctrl+Alt+2: the request and response on the page that is on the screen; V_16.25: never on one that is not. */
    void toggleDetail() {
        if (isTreeTabActive()) {
            treeTab.toggleDetail();
        } else if (isShowing(api.panel)) {
            api.togglePane(ApiTab.Pane.DETAIL);
        } else if (isShowing(bugs.panel)) {
            bugs.openBelow(!bugs.split.on());
        } else if (pushPage != null && isShowing(pushPage.panel)) {
            pushListPage.openBelow(!pushListPage.split.on());
        } else {
            flash("Trang này không có khung Request / Response");
        }
    }

    boolean isTreeTabActive() {
        return treeTab != null && isShowing(treeTab.panel);
    }

    /** True when {@code c} is the selected tab (directly or inside a grouped tab). */
    boolean isShowing(Component c) {
        return c != null && selectedTab() == c;
    }

    /** The leaf tab on screen: the selected top tab, or the selected page of a grouped tab. */
    Component selectedTab() {
        Component sel = tabs.getSelectedComponent();
        if (sel instanceof JTabbedPane sub && sub == reportTabs) {
            return sub.getSelectedComponent();
        }
        if (sel == treeViews) {
            return collectView == VIEW_TIME ? history.panel : collectView == VIEW_API ? api.panel : treeTab.panel;
        }
        return sel;
    }

    /** Older callers: tree by branch ({@code false}) or by time ({@code true}). */
    void showTreeView(boolean time) {
        showView(time ? VIEW_TIME : VIEW_BRANCH);
    }

    int collectView() {
        return collectView;
    }

    /** Shows one view of the Thu thập page (does not change the page). */
    void showView(int view) {
        int v = Math.max(VIEW_BRANCH, Math.min(VIEW_API, view));
        if (collectView != v) {
            themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.TAB,
                    "Thu thập: xem " + (v == VIEW_TIME ? "theo thời gian" : v == VIEW_API ? "bảng API" : "theo nhánh"), "");
        }
        boolean list = collectView != v && treeTab != null && api != null;
        if (list && v == VIEW_API && collectView == VIEW_BRANCH) {        // V_16.23: both have the same list, and the same branch is chosen in it
            boolean itself = treeTab.side.itself();
            api.look(treeTab.side.chosen(), treeTab.head.deep());
            api.side.itself(itself);
            if (treeTab.filters()) {
                api.setKind(treeTab.chips.on());
            }
        } else if (list && v == VIEW_BRANCH && collectView == VIEW_API) {
            boolean itself = api.side.itself();
            treeTab.look(api.branches(), api.head.deep(), api.chips.on());
            treeTab.side.itself(itself);
        }
        collectView = v;
        ((java.awt.CardLayout) treeViews.getLayout()).show(treeViews, VIEW_CARDS[v]);
        if (shell != null) {
            shell.sync();
        }
        top.page();
        tick(true);
    }

    /**
     * Selects the page showing {@code c}: a page, a view of the Thu thập page, a page inside a grouped page (Cài đặt) or a
     * part of a combined page (Đẩy lên server). V_16.12: walks up the parents, so every older "open X" still lands.
     */
    void selectTab(Component c) {
        if (c == null) {
            return;
        }
        if (c == treeTab.panel || c == history.panel || c == api.panel) {
            showView(c == history.panel ? VIEW_TIME : c == api.panel ? VIEW_API : VIEW_BRANCH);
            tabs.setSelectedComponent(treeViews);
            return;
        }
        if (pushPage != null && (c == pushListPage.panel || c == autoPushQueue.panel)) {
            pushPage.reveal(c);
        }
        for (Component x = c; x != null; x = x.getParent()) {
            if (tabs.indexOfComponent(x) >= 0) {
                tabs.setSelectedComponent(x);
                return;
            }
            if (x.getParent() instanceof JTabbedPane sub && sub != tabs) {
                sub.setSelectedComponent(x);
            }
        }
    }

    boolean headerVisible() {
        return top.panel.isVisible();
    }

    /**
     * V_8.2: record every button / menu click inside JCrawl (main panel and its dialogs) in the activity log,
     * including buttons wired without Ui.safe. Only the label is recorded, never field contents.
     */
    private java.awt.event.AWTEventListener clickLog;

    /** V_10.4: notices when the UI thread does not answer for a while (the extension "lag"), cheaply, off the UI thread. */
    private volatile boolean watching;

    private void installStallWatch() {
        watching = true;
        Thread t = new Thread(() -> {
            long lastReport = 0;
            while (watching) {
                long t0 = System.currentTimeMillis();
                java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
                javax.swing.SwingUtilities.invokeLater(done::countDown);
                try {
                    if (!done.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                        done.await();
                    }
                    long lag = System.currentTimeMillis() - t0;
                    if (lag >= 800 && System.currentTimeMillis() - lastReport > 2000) {
                        lastReport = System.currentTimeMillis();
                        themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.STALL,
                                "Giao diện không phản hồi " + lag + " ms (tab " + selectedTabTitle() + ")", "", lag);
                    }
                    Thread.sleep(1000);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }, "jcrawl-ui-watch");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private void installClickLog() {
        clickLog = ev -> {
            if (!(ev instanceof java.awt.event.MouseEvent me) || me.getID() != java.awt.event.MouseEvent.MOUSE_RELEASED
                    || !(me.getComponent() instanceof javax.swing.AbstractButton b) || !b.isEnabled()
                    || !b.contains(me.getPoint())) {
                return;
            }
            java.awt.Component anchor = b;
            while (anchor != null) {   // a popup menu item belongs to whoever opened the popup
                java.awt.Container parent = anchor.getParent();
                if (parent instanceof javax.swing.JPopupMenu pm) {
                    anchor = pm.getInvoker();
                } else if (parent == null) {
                    break;
                } else {
                    anchor = parent;
                    if (javax.swing.SwingUtilities.isDescendingFrom(anchor, root)) {
                        break;
                    }
                }
            }
            java.awt.Window w = javax.swing.SwingUtilities.getWindowAncestor(b);
            java.awt.Window rootWin = javax.swing.SwingUtilities.getWindowAncestor(root);
            boolean ours = (anchor != null && javax.swing.SwingUtilities.isDescendingFrom(anchor, root))
                    || (w instanceof javax.swing.JDialog d && w != rootWin && d.getOwner() == rootWin && rootWin != null);
            if (!ours) {
                return;
            }
            String where = w instanceof javax.swing.JDialog d && d.getTitle() != null && !d.getTitle().isBlank()
                    ? " [" + d.getTitle() + "]" : (javax.swing.SwingUtilities.isDescendingFrom(b, root) ? " [tab " + selectedTabTitle() + "]" : "");
            String kind = b instanceof javax.swing.JMenuItem ? "Menu: " : b instanceof javax.swing.JToggleButton || b instanceof javax.swing.JCheckBox
                    ? "Bật/tắt: " : "Bấm: ";
            String state = b instanceof javax.swing.JToggleButton || b instanceof javax.swing.JCheckBoxMenuItem
                    ? (b.isSelected() ? " (bật)" : " (tắt)") : "";
            themythofcrawl.core.ActivityLog.ui(kind + Ui.describe(b) + state + where);
        };
        try {
            java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(clickLog, java.awt.AWTEvent.MOUSE_EVENT_MASK);
        } catch (SecurityException | java.awt.HeadlessException ignored) {
            clickLog = null;
        }
    }

    String selectedTabTitle() {
        int i = tabs.getSelectedIndex();
        return i >= 0 ? tabs.getTitleAt(i) : "";
    }

    // =================================================================== V_14.10 shell
    /** Something the shell shows changed (counts, pending pushes): refresh rail + page bar now. EDT. */
    void shellChanged() {
        if (shell != null && inbox != null) {
            inbox.recount(true);
            shell.sync();
            top.syncTodo();
            statusBarAt = 0;
        }
    }

    private void shellTick(boolean force) {
        if (shell == null || inbox == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && now - statusBarAt < Inbox.RECOUNT_MS) {
            return;
        }
        statusBarAt = now;
        inbox.recount(false);
        shell.sync();
        top.syncTodo();
        syncStatusBar();
    }

    /** V_16.23: what is set in the row of the top bar that is closed most of the time; at once when it changes. */
    void switches() {
        if (shell == null) {
            return;
        }
        shell.status(Shell.Slot.TOP, headerVisible() ? null : "Hiện thanh trên", "Thanh trên cùng đang ẩn: bắt, gửi, đổi kiểu xem (Ctrl+Alt+H)", () -> {
            setHeaderVisible(true);
            api.saveLayout();
        });
        shell.status(Shell.Slot.SENDS, engine.config().autoSend ? "Tự gửi vai trò" : "Không tự gửi vai trò", "Bấm để mở hàng nút có công tắc này", () -> {
            setHeaderVisible(true);
            top.open(true);
        });
        shell.status(Shell.Slot.GATE, engine.proxyGateHeaderLabel(), engine.proxyQueue().pendingCount() > 0 ? "Bấm để mở Hàng chờ" : "Bấm để mở thiết lập chặn", top::toGate);
    }

    /** What is going on beside the picked path; the counts and the switches are on the top bar. */
    void syncStatusBar() {
        Config c = engine.config();
        int q = engine.queue().queued() + engine.queue().inFlight();
        shell.status(Shell.Slot.QUEUE, q > 0 ? "Chờ gửi: " + q : null, "Bấm để hủy hàng đợi", () -> engine.cancelPending("Đã hủy"));
        shell.status(Shell.Slot.ROUTE, c.quietSend ? "Gửi riêng, Logger++ không thấy" : "Gửi qua Burp",
                "Bấm để đổi đường gửi trong Cài đặt", () -> settings.show("quiet_send"));
        TrackingService tr = tracking;
        String sl = tr != null && tr.ready() ? tr.statusLine() : null;
        shell.status(Shell.Slot.ROUND, sl == null ? null : "Server round " + tr.config().round() + (sl.isEmpty() ? "" : ": " + sl),
                "Bấm để mở trang Server", () -> selectTab(server.panel));
        shell.status(Shell.Slot.AUTO_PUSH, autoPush == null ? null : autoPush.statusLine(), "Bấm để đổi cách tự đẩy",
                () -> AutoPushDialog.open(this));
        shell.status(Shell.Slot.CARRY, carryLine(), "Bấm để xem", () -> {
            if (carry.state.child()) {
                CarryDialogs.giveBack(this);
            } else {
                CarryDialogs.children(this);
            }
        });
        shell.status(Shell.Slot.WEB, web.port() > 0 ? "Bản web (beta): đang chạy" : "Mở bản web (beta)", "Mở JCrawl trong trình duyệt",
                this::openWeb);
        shell.status(Shell.Slot.VERSION, Diagnostics.VERSION, "Bấm để mở nhật ký", () -> settings.go(Setting.Part.LOG));
        syncSaveAlert();
    }

    /** V_16.13 (P2): copies of the open workspace that wait beside it (read off the EDT when it is opened). */
    volatile List<Workspaces.Info> unmergedCopies = List.of();

    /** R2: what is not back yet; null = nothing to remind of. */
    String carryLine() {
        Carry.State s = carry.state;
        if (s.child()) {
            return s.waiting().nothing() ? null : "Chưa trả về " + s.parent().machine() + ": " + CarryDialogs.left(s.waiting());
        }
        List<themythofcrawl.carry.Clones.Child> late = s.out().stream().filter(CarryDialogs::late).toList();
        return late.isEmpty() ? null : late.size() == 1 ? late.get(0).machine() + " " + (System.currentTimeMillis() - late.get(0).heard()) / 86_400_000L
                + " ngày chưa trả" : late.size() + " bản con lâu chưa trả";
    }

    /** What {@link Carry} read about the open workspace is shown. */
    void syncCarry() {
        Carry.State s = carry.state;
        overviewPage.machinesChanged();
        top.carry(s.child(), !s.child() ? null : "Bản con của " + s.parent().name() + " ở " + s.parent().machine() + ", tách lúc "
                + CarryDialogs.when(s.parent().at())
                + (s.waiting().nothing() ? ". Chưa có gì mới để trả" : ". Chưa trả: " + CarryDialogs.left(s.waiting())));
        syncStatusBar();
    }

    List<String> notesSeen = List.of();
    private themythofcrawl.app.SaveHold holdShown;

    private void syncSaveAlert() {
        String mark = SaveHoldDialog.mark(engine);
        if (mark != null) {
            shell.setAlert(mark, true, () -> SaveHoldDialog.open(this));
        } else {
            List<String> notes = SaveHoldDialog.notes(this);
            boolean show = !notes.isEmpty() && !notes.equals(notesSeen);
            shell.setAlert(show ? "Lưu ý khi mở workspace (" + notes.size() + ")" : null, false, () -> SaveHoldDialog.openNotes(this));
        }
        themythofcrawl.app.SaveHold h = engine.saveHold();
        if (h == null) {
            holdShown = null;
        } else if (h != holdShown && root.isShowing()) {
            holdShown = h;                                   // once by itself, then only from the status bar
            javax.swing.SwingUtilities.invokeLater(() -> SaveHoldDialog.open(this));
        }
    }

    public void dispose() {
        watching = false;
        RowSize.keeper(null);
        carry.stop();
        engine.setScopeAsk(null);
        web.sheets.stop();
        web.stop();
        project.shutdown();
        autoPush.close();
        pushListPage.close();
        qaPage.close();
        clientPage.stop();
        if (oldTeam != null) {
            oldTeam.close();
        }
        compare.close();
        tracking.close();
        timer.stop();
        burpHistory.close();
        follow.dispose();
        if (clickLog != null) {
            try {
                java.awt.Toolkit.getDefaultToolkit().removeAWTEventListener(clickLog);
            } catch (RuntimeException ignored) {
                // headless
            }
            clickLog = null;
        }
        if (proxyQueueListener != null) {
            engine.proxyQueue().removeListener(proxyQueueListener);
            proxyQueueListener = null;
        }
        if (policyLedgerListener != null) {
            engine.actionEngine().policyLedger().removeListener(policyLedgerListener);
            policyLedgerListener = null;
        }
        DialogFrame.closeFor(this);
        WindowHabits.closeAll();
        queue.close();
        synchronized (BY_ENGINE) {
            var ref = BY_ENGINE.get(engine);
            if (ref != null && ref.get() == this) {
                BY_ENGINE.remove(engine);
            }
        }
        toastPane.dispose();
        ColumnMemory.disposeIn(root);
        if (window != null) {
            window.dispose();
        }
        treeTab.dispose();
        progress.dispose();
    }

    // =================================================================== header
    /** The bars always are one row: at this width, what has no room goes into the menus. */
    void updateResponsiveChrome(int width) {
        if (width > 0) {
            lastChromeWidth = width;
        }
        top.fit(lastChromeWidth);
    }

    void setDisplayMode(UiDisplayMode m) {
        UiPrefs.setDisplayMode(uiPrefs, m);
        if (settings != null) {
            settings.load();
        }
    }

    String versionLine() {
        return Diagnostics.VERSION + ", " + Diagnostics.lafName() + (Theme.current().dark ? " (tối)" : "");
    }

    void update(java.util.function.Consumer<Config> f) {
        Config c = engine.config().copy();
        f.accept(c);
        String err = engine.applyConfig(c);
        if (err != null && c.apiRegexEnabled) {
            flash("Regex API lỗi: " + err);
        }
        syncHeader();
        settings.load();
    }

    void setSendMode(boolean on) {
        if (on == engine.config().autoSend) {
            return;
        }
        update(c -> c.autoSend = on);
        if (on) {
            engine.log("Bật gửi: bắt xong gửi luôn.", null);
            if (!unsent().rows().isEmpty()) {
                sendUnsent();
            }
        } else {
            engine.log("Chỉ crawl: chỉ ghi lại API, không gửi.", null);
        }
    }

    void syncHeader() {
        RowSize.use(engine.config().treeSize());
        Icons.style(themythofcrawl.core.IconStyle.of(engine.config().treeIcons));
        HeadPaint.style(themythofcrawl.core.BranchColors.Style.of(engine.config().treeColorStyle));
        top.sync();
        syncPicked();
        queue.changed();
        if (treeTab != null && api != null) {
            treeTab.side.repaint();                   // the red dot stands at another branch
            api.side.repaint();
        }
    }

    /** V_16.15: the full path of what is picked stands in the status bar, not cut in the toolbar. */
    void syncPicked() {
        if (shell == null || treeTab == null || history == null || api == null) {
            return;
        }
        crawlRoles.forEach(CrawlRoleButton::sync);
        if (shell.current() != Shell.Area.COLLECT) {
            shell.picked(shell.words(), "");
            return;
        }
        if (collectView == VIEW_API) {
            List<ApiGroup> gs = api.selectedGroups();
            showPicked(gs.isEmpty() ? null : gs.size() == 1 ? "API " + gs.get(0).gid() : gs.size() + " API",
                    gs.stream().map(ApiGroup::branch).toList());
            return;
        }
        if (collectView == VIEW_TIME) {
            List<ApiGroup> gs = history.pickedApis();
            showPicked(gs.isEmpty() ? null : gs.size() == 1 ? "API " + gs.get(0).gid() : gs.size() + " API", gs.stream().map(ApiGroup::branch).toList());
            return;
        }
        BranchTree t = treeTab.used();
        int n = t.selectionCount();
        Node one = n == 1 ? t.selectedNode() : null;
        ApiGroup g = BranchTree.groupOf(one);
        String what = n == 0 ? null : n > 1 ? n + " mục" : one.kind == Node.Kind.ROOT ? "tất cả API"
                : BranchTree.heldOf(one) != null ? "request chờ duyệt" : g != null ? "API " + g.gid() : "";
        showPicked(what, t.selectedBranches());
    }

    private void showPicked(String what, List<String> branches) {
        if (what == null) {
            shell.picked("Chưa chọn mục nào", "");
            return;
        }
        String at = branches.isEmpty() ? null : Hierarchy.common(branches);
        shell.picked(what.isEmpty() ? "Đang chọn:" : at == null ? "Đang chọn " + what : "Đang chọn " + what + " trong:",
                at == null ? "" : at);
    }

    public void flash(String text) {
        toastPane.showToast(text);
    }

    void setDestination(String path) {
        if (path == null || path.isBlank()) {
            return;
        }
        engine.setDestination(path);
        engine.teamSync().updateLocalPresence(engine.activeBranch().name(), "");
        syncHeader();
        flash("Request mới sẽ vào: " + engine.activeBranch().name());
    }

    void pickDestination() {
        BranchPicker.Ask ask = new BranchPicker.Ask("Chọn nhánh đích", "Request mới bắt được sẽ vào nhánh này, cho tới khi bạn chọn lại", "Đặt làm nhánh đích")
                .now(Hierarchy.normalize(engine.activeBranch().name()), "đang là đích", "Nhánh này đang là nhánh đích.");
        BranchPicker.open(this, ask, p -> {
            setDestination(p.path());
            typeOfNew(p);
        });
    }

    /** The kind chosen for a branch that was just made. */
    void typeOfNew(BranchPicker.Pick p) {
        if (p.type() != null) {
            engine.setPathNodeType(p.path(), p.type());
            tick(true);
        }
    }

    /** Branches picked in this session, the last first: offered again by the next {@link BranchPicker}. */
    final java.util.Deque<String> pickedBranches = new java.util.ArrayDeque<>();

    void pickedBranch(String path) {
        pickedBranches.removeIf(p -> Hierarchy.same(p, path));
        pickedBranches.addFirst(path);
        while (pickedBranches.size() > 12) {
            pickedBranches.removeLast();
        }
    }

    void destinationFromTree() {
        String p = selectedBranch();
        if (p == null) {
            info("Chọn 1 nhánh trong cây trước.");
            return;
        }
        setDestination(p);
    }

    /** A new branch beside the one new requests go to. */
    void nextSibling() {
        BranchForm.add(this, BranchForm.above(Hierarchy.normalize(engine.activeBranch().name())));
    }

    // =================================================================== workspace
    /** The folder new workspaces are made in. */
    void changeRootFolder() {
        JFileChooser fc = Ask.fileChooser(workspaces.root().toFile());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(root) == JFileChooser.APPROVE_OPTION) {
            workspaces.setRoot(fc.getSelectedFile().toPath());
            openWorkspace(workspaces.start(projectId, host.projectName()));
        }
    }

    void newProject() {
        NewProjectForm.open(this);
    }

    /** Why a folder cannot hold a new project (it is / is inside the open project, or already a project). */
    static String newProjectProblem(java.nio.file.Path dir, java.nio.file.Path openWorkspace) {
        java.nio.file.Path d = dir.toAbsolutePath().normalize();
        java.nio.file.Path cur = themythofcrawl.project.ProjectStore.projectDirOf(openWorkspace).toAbsolutePath().normalize();
        if (d.equals(cur) || d.startsWith(cur) && !d.equals(cur.getRoot())) {
            return "Thư mục này là của dự án đang mở. Chọn thư mục khác để hai dự án không trộn vào nhau.";
        }
        if (java.nio.file.Files.isRegularFile(d.resolve("du-an.json")) || !Workspaces.inProject(d).isEmpty()) {
            return "Thư mục này đã là một dự án. Muốn mở nó thì dùng Mở dự án.";
        }
        if (Workspaces.info(d) != null) {
            return "Đây là thư mục của một workspace. Chọn thư mục khác.";
        }
        return null;
    }

    void openProjectDialog() {
        WorkspacesForm.open(this);
    }

    /** Opens a project folder: its last used workspace (or the first one). A workspace folder opens its own project. */
    void openProject(java.nio.file.Path dir) {
        java.nio.file.Path d = Workspaces.info(dir) != null ? dir.toAbsolutePath().getParent() : dir;
        List<Workspaces.Info> ws = Workspaces.inProject(d);
        if (ws.isEmpty()) {
            info("Không thấy workspace nào trong " + d + ".\nMuốn tạo dự án ở đây thì dùng Dự án mới.");
            return;
        }
        Workspaces.Info pick = ws.get(0);
        String last = uiPrefs == null ? null : uiPrefs.get("tmoc.project.last." + d.toAbsolutePath().normalize());
        for (Workspaces.Info i : ws) {
            if (last != null && i.dir().toAbsolutePath().normalize().toString().equals(last)) {
                pick = i;
            }
        }
        openWorkspace(workspaces.open(pick.dir()));
        workspaces.rememberProject(d);
    }

    /** V_11.6: Burp opened a workspace of ANOTHER Burp project (a guess): ask instead of silently reusing it. */
    public void askAboutGuessedProject() {
        if (workspaces.lastStartReason() != Workspaces.StartReason.LAST_ANY || java.awt.GraphicsEnvironment.isHeadless()) {
            return;
        }
        String cur = engine.workspaceName() + " (" + themythofcrawl.project.ProjectStore.projectDirOf(
                java.nio.file.Path.of(engine.workspaceLocation())) + ")";
        Object[] opts = {"Tiếp tục dự án này", "Dự án mới...", "Mở dự án khác..."};
        int r = Ask.showOptionDialog(root, "Project Burp này chưa gắn với dự án JCrawl nào.\nĐang mở tạm workspace lần trước: " + cur
                + "\n\nĐây có phải dự án bạn muốn làm tiếp?", Text.EXT_NAME, JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, opts, opts[0]);
        if (r == 1) {
            newProject();
        } else if (r == 2) {
            openProjectDialog();
        } else {
            workspaces.remember(projectId, workspaces.open(java.nio.file.Path.of(engine.workspaceLocation())));
        }
    }

    void openWorkspace(FileStorage st) {
        qaPage.keepTyped();
        engine.open(st);
        workspaceOpened(st);
    }

    /** Everything around the engine follows the workspace it has just opened. */
    void workspaceOpened(FileStorage st) {
        workspaces.remember(projectId, st);
        findCopies();
        java.nio.file.Path pd = themythofcrawl.project.ProjectStore.projectDirOf(st.dir());
        workspaces.rememberProject(pd);
        if (uiPrefs != null) {
            uiPrefs.set("tmoc.project.last." + pd.toAbsolutePath().normalize(), st.dir().toAbsolutePath().normalize().toString());
        }
        steps.forget();
        AccountAbove.read(this);
        project.workspaceChanged();
        pushListPage.follow();
        tracking.follow();
        compare.follow();
        comparePage.follow();
        overviewPage.reload();
        qaPage.reload();
        clientPage.reload();
        exportPage.follow();
        api.reloadAll();
        tick(true);
        inbox.resume.say("Đang dùng workspace " + st.name() + " (" + engine.groups().size() + " API)");
    }

    /** Where files for the user go when there is no project: the workspace, or a folder at home when it is only in memory. */
    java.nio.file.Path outDir() {
        return engine.savedOnDisk() ? java.nio.file.Path.of(engine.workspaceLocation()) : java.nio.file.Path.of(System.getProperty("user.home"), Text.EXT_NAME);
    }

    /** Looks for copies left beside the open workspace ("chưa lưu", "bản riêng"), off the EDT. */
    public void findCopies() {
        unmergedCopies = List.of();
        carry.refresh(true);
        if (!engine.savedOnDisk()) {
            return;
        }
        java.nio.file.Path dir = java.nio.file.Path.of(engine.workspaceLocation());
        background("find-copies", () -> Workspaces.copiesOf(dir), found -> {
            if (engine.savedOnDisk() && java.nio.file.Path.of(engine.workspaceLocation()).equals(dir)) {
                unmergedCopies = found;
                syncStatusBar();
            }
        });
    }

    /** V_11.4: open the workspace in this folder (after joining a project / moving it to OneDrive). */
    void openWorkspaceAt(java.nio.file.Path dir) {
        openWorkspace(workspaces.open(dir));
    }

    /** V_10.4: switch to another account's workspace of the same family. */
    void openWorkspaceFromFamily(FileStorage st) {
        openWorkspace(st);
    }

    // =================================================================== detach
    void toggleDetach() {
        if (window != null) {
            attach();
            return;
        }
        window = new JFrame(Text.EXT_NAME);
        window.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                attach();
            }
        });
        Dimension size = root.getSize();
        root.remove(toastPane);
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 60));
        holder.add(new JLabel(Text.EXT_NAME + " đang mở ở cửa sổ riêng."));
        holder.add(Ui.button("Đưa cửa sổ lên trước", () -> {
            window.setState(JFrame.NORMAL);
            window.toFront();
        }));
        holder.add(Ui.button("Gắn lại vào tab", this::attach));
        root.add(holder, BorderLayout.CENTER);
        root.revalidate();
        root.repaint();
        window.getContentPane().add(toastPane);
        Theme.track(window);
        window.setSize(new Dimension(Math.max(1100, size.width), Math.max(760, size.height)));
        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }

    void attach() {
        if (window == null) {
            return;
        }
        JFrame w = window;
        window = null;
        w.getContentPane().removeAll();
        w.dispose();
        root.removeAll();
        root.add(toastPane, BorderLayout.CENTER);
        root.revalidate();
        root.repaint();
    }

    public boolean detached() {
        return window != null;
    }

    /** V_16.24: what the row of an API says because the browser called it just now; null = nothing. */
    String justCalled(ApiGroup g) {
        return follow == null ? null : follow.word(g);
    }

    /** This stands on our page, in a menu that was opened there, in one of our dialogs or in the window the page was put in. */
    boolean ours(Component of) {
        Component at = of;
        while (at != null && at != root) {
            at = at instanceof javax.swing.JPopupMenu pm ? pm.getInvoker() : at.getParent();
        }
        java.awt.Window mine = javax.swing.SwingUtilities.getWindowAncestor(root), w = at == root ? null : javax.swing.SwingUtilities.getWindowAncestor(of);
        return at == root || w != null && (w == treeTab.detachedWindow() || w instanceof javax.swing.JDialog d && w != mine && mine != null && d.getOwner() == mine);
    }

    /** A dialog asks for something. */
    boolean dialogOpen() {
        java.awt.Window mine = javax.swing.SwingUtilities.getWindowAncestor(root);
        for (java.awt.Window w : mine == null ? new java.awt.Window[0] : mine.getOwnedWindows()) {
            if (w instanceof java.awt.Dialog d && d.isShowing() && d.isModal()) {
                return true;
            }
        }
        return false;
    }

    // =================================================================== the UI tick
    void tick(boolean force) {
        Changes.Batch b = engine.changes().drain();
        if (!b.added().isEmpty() || b.structure()) {
            engine.numbers().look();
        }
        if (!b.added().isEmpty() || !b.dirty().isEmpty() || b.structure()) {
            api.apply(b);
        }
        if ((b.structure() || !b.added().isEmpty()) && tracking != null && tracking.result() != null) {
            tracking.reconcileSoon();       // V_11.7: new / moved APIs get their server state
        }
        if (b.structure() || !b.added().isEmpty()) {
            treeTab.stale = true;
            history.stale = true;
            qaPage.stale = true;
            places.stale = true;
            matrix.stale = true;
            bugs.stale = true;
        }
        if (!b.dirty().isEmpty()) {
            treeTab.stale = true;
            history.stale = true;
            treeTab.dirty(b.dirty());
            qaPage.stale = true;
            places.stale = true;
            matrix.stale = true;
            bugs.stale = true;
        }
        if (force || b.structure() || b.status() || !b.added().isEmpty() || !b.dirty().isEmpty()) {
            progress.changed();
        }
        if (carry.state.child() && (b.structure() || !b.dirty().isEmpty())) {
            carry.refresh(false);
        }
        if (b.structure() || !b.added().isEmpty() || !b.dirty().isEmpty()) {
            compare.changed();
            if (oldTeam != null) {
                oldTeam.changed();
            }
        }
        compare.tick();
        api.refreshVisible(force);
        treeTab.refreshIfVisible();
        history.refreshIfVisible();
        overviewPage.refreshIfVisible();
        exportPage.refreshIfVisible();
        qaPage.refreshIfVisible();
        places.refreshIfVisible();
        settings.log.refreshIfVisible();
        matrix.refreshIfVisible();
        bugs.refreshIfVisible();
        follow.tick(b.met());
        if (api.table.isShowing() || treeTab.callTabs.isShowing()) {
            burpHistory.poke();             // reads only what is new, and not more often than every few seconds
        }
        shellTick(force);
        boolean queueActive = top.sending() || engine.queue().queued() + engine.queue().inFlight() > 0;
        if (b.status() || b.structure() || force || !b.added().isEmpty()) {
            api.markStrip.refresh();
            treeTab.markStrip.refresh();
            syncHeader();
            roles.refreshIfVisible();
        } else if (queueActive) {
            syncHeader();
        }
    }

    /** V_16.24: branches are further than before, or not as far. */
    private void counted() {
        treeTab.counted();
        api.head.sync();
        api.side.repaint();
    }

    /** V_16.16: the project gave other numbers. */
    void numbersChanged() {
        api.numbersChanged();
        treeTab.tree.tree.repaint();
        treeTab.stale = true;
        treeTab.refreshIfVisible();
        pushListPage.numbersChanged();
    }

    // =================================================================== scope (what "selected" means)
    void useSource(Object src) {
        source = src;
    }

    /** The tree that "selected" is about: the one used last; on "Theo nhánh" the APIs, or the list of branches while no API is picked. */
    private BranchTree sourceTree() {
        BranchTree t = source instanceof BranchTree bt ? bt : api.tree;
        return t == treeTab.tree || t == treeTab.side.tree ? treeTab.used() : t;
    }

    Scope scope() {
        List<ApiGroup> fromTable = api.selectedGroups();
        if (!fromTable.isEmpty() && source == api.table) {
            return new Scope(fromTable, fromTable.size() > 1 ? fromTable.size() + " API đang chọn" : Text.apiLabel(fromTable.get(0).gid()));
        }
        if (source == history.table.table) {
            List<ApiGroup> gs = history.pickedApis();
            return new Scope(gs, gs.isEmpty() ? "" : gs.size() > 1 ? gs.size() + " API đang chọn" : Text.apiLabel(gs.get(0).gid()));
        }
        BranchTree t = sourceTree();
        if (t.selectionCount() > 1) {
            List<ApiGroup> many = t.selectedGroups();
            return new Scope(many, t.selectionCount() + " mục chọn trong cây (" + many.size() + " API)");
        }
        Node n = t.selectedNode();
        if (n != null) {
            switch (n.kind) {
                case ROOT:
                    return new Scope(engine.groups(), "Tất cả API");
                case FOLDER:
                    return new Scope(t.selectedGroups(), "Nhánh \"" + n.branch() + "\"");
                case STATICS:
                    return new Scope(t.selectedGroups(), "File tĩnh của nhánh \"" + n.payload + "\"");
                case APIS:
                    return new Scope(BranchTree.directGroups(n), "API trực tiếp của nhánh \"" + n.payload + "\"");
                case CLUSTER: {
                    String cname = n.payload instanceof themythofcrawl.model.GroupCluster cl ? cl.name() : "Nhóm";
                    return new Scope(BranchTree.directGroups(n), "Nhóm \"" + cname + "\"");
                }
                default:
                    ApiGroup g = BranchTree.groupOf(n);
                    if (g != null) {
                        return new Scope(List.of(g), Text.apiLabel(g.gid()));
                    }
            }
        }
        if (!fromTable.isEmpty() && (t == api.tree || source == null)) {           // V_16.23: what is picked on another page is not on screen
            return new Scope(fromTable, fromTable.size() + " API đang chọn");
        }
        return new Scope(List.of(), "");
    }

    String selectedBranch() {
        if (source == history.table.table) {
            List<String> of = history.pickedApis().stream().map(ApiGroup::branch).distinct().limit(2).toList();
            return of.size() == 1 ? of.get(0) : null;
        }
        BranchTree t = sourceTree();
        String b = t.selectedBranch();
        if (b == null && t == api.tree) {
            List<String> of = api.selectedGroups().stream().map(ApiGroup::branch).distinct().limit(2).toList();
            return of.size() == 1 ? of.get(0) : null;
        }
        return b;
    }

    // =================================================================== shared actions
    void send(Collection<ApiGroup> gs) {
        if (gs.isEmpty()) {
            flash("Không có API nào để gửi. Chọn API (bảng / cây) hoặc 1 nhánh trước.");
            return;
        }
        SiteSend.send(this, SiteSend.Plan.of(gs, g -> engine.defaultTargets(g, false)));
    }

    /**
     * V_15.12: the Scope question shown before a held request goes out through Burp (Engine#scopeCheckBeforeSend).
     * EDT, modal, owned by the Burp window.
     */
    Engine.ScopeChoice askScope(String origin) {
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            return null;   // no dialog off the EDT: sent as before, asked again next time
        }
        Object[] opts = {"Thêm vào Scope rồi gửi", "Gửi luôn", "Thôi"};
        int c = Ask.showOptionDialog(Ui.ownerWindow(root),
                "Host " + origin + " không nằm trong Target Scope của Burp.\n\n"
                        + "Logger++ đang tích \"In scope items only\" sẽ không ghi request này, nên nó cũng không lên server"
                        + " theo dõi qua Logger++.\n\n"
                        + "Thêm vào Scope rồi gửi: JCrawl thêm " + origin + " vào Target Scope, Logger++ sẽ ghi.\n"
                        + "Gửi luôn: gửi như cũ, không hỏi lại host này tới khi mở lại Burp.",
                "Logger++ sẽ không thấy request này", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, opts, opts[0]);
        return switch (c) {
            case 0 -> Engine.ScopeChoice.ADD_AND_SEND;
            case 1 -> Engine.ScopeChoice.SEND;
            default -> Engine.ScopeChoice.CANCEL;
        };
    }

    /** V_15.12: what the user is told after "Gửi tới site": which way it went and whether Logger++ can see it. */
    String heldRouteNote(themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr) {
        String what = pr.method() + " " + Text.shortPath(pr.path(), 40);
        Config c = engine.config();
        if (c.quietSend) {
            return "Đã gửi " + what + " riêng (ngoài Burp): Logger++ không thấy. Tắt Gửi riêng ở Cài đặt nếu cần Logger++.";
        }
        String via = c.heldForwardViaProxy ? "qua Proxy (Logger++ chỉ thấy nếu tích Proxy)"
                : "qua Burp, tool Extensions (Logger++ thấy nếu tích Extender)";
        String blind = engine.loggerBlindReason(pr.url(), false);
        return "Đã gửi " + what + " " + via + (blind != null ? ". Lưu ý: " + blind : "")
                + (c.heldPushDirect ? ". Đẩy luôn lên server theo dõi: bật" : "") + ".";
    }

    private SiteSend.Plan unsent() {
        return SiteSend.Plan.of(engine.groups(), g -> engine.defaultTargets(g, false).stream().filter(r -> themythofcrawl.model.ResultState.NOT_SENT.equals(r.state())).toList());
    }

    /** Every role row never sent; asks first when some may change data. */
    void sendUnsent() {
        SiteSend.Plan p = unsent();
        if (p.rows().isEmpty()) {
            flash("Mọi vai trò đều đã gửi");
            return;
        }
        SiteSend.send(this, p);
    }

    /** "Lấy lại bản 200": the kept 2xx back as the current one, off the EDT. Sends nothing. */
    void restoreOk(Collection<ApiGroup> gs) {
        List<ApiGroup> todo = gs.stream().filter(ApiGroup::recoverableOk).toList();
        if (todo.isEmpty()) {
            flash("Không có API nào còn bản 200 để lấy lại");
            return;
        }
        background("restore-ok", () -> {
            int n = 0;
            for (ApiGroup g : todo) {
                n += engine.restoreInitial2xx(g) ? 1 : 0;
            }
            return n;
        }, n -> flash("Đã lấy lại bản 200 của " + n + " API, không gửi gì. Bản lỗi nằm ở Bản cũ."));
    }

    /** Burp's history was read again. */
    private void historyRead() {
        api.timesChanged();
        treeTab.callTabs.changed();
        compare.changed();
    }

    /** Another exchange took the place of the one in use: what is open for this API shows the new one. */
    void shownAgain(ApiGroup g) {
        burpHistory.soon();
        engine.changes().dirty(g);
        tick(true);
    }

    /** Runs {@code work} on a thread named JCrawl-{@code name}, {@code done} on the EDT. */
    <T> void background(String name, java.util.concurrent.Callable<T> work, java.util.function.Consumer<T> done) {
        Runnable job = () -> {
            try {
                T v = work.call();
                javax.swing.SwingUtilities.invokeLater(() -> {
                    done.accept(v);
                    tick(true);
                });
            } catch (Exception ex) {
                engine.log("Lỗi khi chạy " + name + ": " + ex, null);
                javax.swing.SwingUtilities.invokeLater(() -> flash("Lỗi: " + ex.getMessage()));
            }
        };
        Thread t = new Thread(job, "JCrawl-" + name);
        t.setDaemon(true);
        t.start();
    }

    /** Push with the Repeater mode chosen in the 'Burp Repeater' menu. */
    void push(ApiGroup g) {
        if (g == null) {
            return;
        }
        String title;
        if (repeaterMode == 1) {
            List<RoleResult> flagged = g.results().stream().filter(r -> themythofcrawl.core.Audit.level(g, r).flagged()).toList();
            title = engine.toRepeater(g, flagged.isEmpty() ? engine.defaultTargets(g, false) : flagged, true);
            Ui.copyToClipboard(title);
        } else if (repeaterMode == 0) {
            title = engine.toRepeater(g, engine.defaultTargets(g, false), true);
            Ui.copyToClipboard(title);
            flash("Đã mở trong Repeater (đã chép tên nhóm tab '" + title + "')");
        } else {
            engine.toRepeater(g, engine.defaultTargets(g, false), false);
        }
    }

    void push(Collection<ApiGroup> gs) {
        if (gs == null || gs.isEmpty()) {
            flash("Không có API nào để mở trong Repeater. Chọn API (bảng / cây) hoặc 1 nhánh trước.");
            return;
        }
        for (ApiGroup g : gs) {
            push(g);
        }
    }

    void pushDialog(boolean send, List<ApiGroup> gs, String label) {
        if (gs == null) {
            Scope s = scope();
            gs = s.groups();
            label = s.label();
        }
        if (gs.isEmpty()) {
            info("Chọn API (bảng) hoặc nhánh / API (cây) trước.");
            return;
        }
        SendForm.choose(this, gs, label, send);
    }

    void copy(Collection<ApiGroup> gs) {
        if (gs.isEmpty()) {
            info("Chọn API (bảng) hoặc nhánh / API (cây) trước.");
            return;
        }
        String text = engine.copy(gs);
        Ui.copyToClipboard(text);
        flash("Đã chép " + gs.size() + " dòng: " + text.split("\n")[0]);
    }

    void moveDialog(Collection<ApiGroup> gs) {
        moveDialog(gs, () -> { });
    }

    /** {@code after}: once something was moved, before the pages are drawn again. */
    void moveDialog(Collection<ApiGroup> gs, Runnable after) {
        if (gs.isEmpty()) {
            info("Chọn API (bảng hoặc cây) trước.");
            return;
        }
        List<ApiGroup> all = List.copyOf(gs);
        BranchPicker.open(this, BranchPicker.move(this, all), p -> {
            List<ApiGroup> still = all.stream().filter(g -> engine.group(g.gid()) == g).toList();    // the window can stay open for long
            PlaceMoves.Done d = engine.moves().move(still, p.path(), p.type(), "");
            after.run();
            moved(d);
        });
    }

    /** Says what a move did, with the way back and the way there. */
    private void moved(PlaceMoves.Done d) {
        tick(true);
        String leaf = Hierarchy.leaf(d.path);
        String text = (d.moved > 0 ? "Đã chuyển " + d.moved + " API sang " + leaf : "API đã ở " + leaf + " từ trước, đã xác nhận vị trí")
                + (d.added.isEmpty() ? "" : ", đã tạo " + d.added.size() + " nhánh mới");
        steps.did(text, () -> {
            int n = engine.moves().undo(d);
            tick(true);
            flash(n > 0 ? "Đã đưa " + n + " API về chỗ cũ" : "Đã hoàn tác");
        }, "Mở nhánh", () -> jumpToTreeBranchOrApi(null, d.path, false));
    }

    void revert(Collection<ApiGroup> gs) {
        int n = engine.revert(gs);
        flash(n > 0 ? n + " API đã về vị trí trước" : "Không có vị trí trước để quay về");
    }

    /**
     * V_10.4: duplicates (lần bắt lại) go at once; a bản gốc asks first and the next capture left becomes the
     * bản gốc; an API with no other capture asks first too. Deleted places are kept ('giữ chỗ').
     */
    void delete(Collection<ApiGroup> gs) {
        if (gs == null || gs.isEmpty()) {
            return;
        }
        Engine.DeletePlan plan = engine.deletePlan(gs);
        if (plan.needsConfirm()) {
            StringBuilder q = new StringBuilder("Xóa " + gs.size() + " API?\n");
            if (!plan.duplicates().isEmpty()) {
                q.append("\n").append(plan.duplicates().size()).append(" lần bắt trùng: xóa luôn.");
            }
            if (!plan.originsWithCopies().isEmpty()) {
                q.append("\n").append(plan.originsWithCopies().size()).append(" bản gốc: lần bắt kế tiếp còn lại sẽ thành bản gốc.");
            }
            if (!plan.onlyCopies().isEmpty()) {
                q.append("\n").append(plan.onlyCopies().size()).append(" API không còn lần bắt nào khác. Chỗ của API vẫn được nhớ, bắt lại sẽ về đúng nhánh.");
            }
            if (!confirmDialog(q.toString())) {
                return;
            }
        }
        removed(engine.removals().remove(gs, ""), plan.originsWithCopies().size());
    }

    /** Says what was deleted, with the way back. */
    void removed(Removals.Done d, int newOrigins) {
        api.showGroup(null);
        tick(true);
        undoable("Đã xóa " + d.size() + " API" + (newOrigins == 0 ? "" : ", " + newOrigins + " API có bản gốc mới"), () -> {
            int n = engine.removals().undo(d);
            tick(true);
            flash(n > 0 ? "Đã lấy lại " + n + " API" : "Đã xóa quá hai phút, không lấy lại được nữa");
        });
    }

    void rebuild(Collection<ApiGroup> gs) {
        for (ApiGroup g : gs) {
            engine.rebuild(g);
        }
    }

    void roleScopeDialog(boolean enable, RoleScopes.Scope scope, List<String> branches, List<ApiGroup> apis, List<String> roleNames) {
        ScopeForm.open(this, enable, scope, branches, apis, roleNames);
    }

    void addSubfolder(String base) {
        BranchForm.add(this, Hierarchy.normalize(base != null ? base : engine.activeBranch().name()));
    }

    void editNodeTypeDialog(String path) {
        if (!Text.blank(path)) {
            BranchForm.edit(this, path, true);
        }
    }

    void openNodeTypeManager() {
        KindsForm.open(this);
    }

    void openTagManager() {
        TagForm.open(this);
    }

    /** The window with the captures of one API, null = never opened. */
    CopiesForm.Open captures;

    void createClusterDialog(List<ApiGroup> gs) {
        if (gs == null || gs.isEmpty()) {
            info("Chọn ít nhất 1 API trước khi gom Nhóm.");
            return;
        }
        String branch = gs.get(0).branch();
        String name = ask("Tên Nhóm mới trong nhánh '" + branch + "'\n"
                + "(Nhóm chỉ gom gọn để dễ nhìn, không đổi đường dẫn nhánh, STT khi chép hay Excel):",
                "Nhóm " + (engine.clustersInBranch(branch).size() + 1));
        if (name == null || name.isBlank()) {
            return;
        }
        themythofcrawl.model.GroupCluster cl = engine.createCluster(branch, name.trim(), "accent", gs);
        if (cl != null) {
            tick(true);
            flash("Đã gom " + cl.size() + " API vào Nhóm [" + cl.name() + "] (giữ nguyên đường dẫn nhánh)");
        } else {
            info("Các API cần thuộc cùng một nhánh để gom vào cùng Nhóm.");
        }
    }

    void editClusterDialog(themythofcrawl.model.GroupCluster cl) {
        if (cl == null) {
            return;
        }
        String name = ask("Đổi tên Nhóm (nhánh " + cl.branchPath() + "):", cl.name());
        if (name != null && !name.isBlank()) {
            engine.renameCluster(cl.id(), name.trim(), null);
            tick(true);
            flash("Đã đổi tên Nhóm thành [" + name.trim() + "]");
        }
    }

    void renameBranchDialog(String prefix) {
        if (!Text.blank(prefix)) {
            BranchForm.edit(this, prefix, false);
        }
    }

    void deleteBranchDialog(String prefix) {
        if (!Text.blank(prefix)) {
            BranchDelete.ask(this, prefix);
        }
    }

    /** What is open, picked or looked at in a branch stays so under its new name. Before the trees are built again. */
    void branchRenamed(String from, String to) {
        treeTab.renamed(from, to);
        api.renamed(from, to);
        List<String> picked = pickedBranches.stream().map(p -> Hierarchy.matchesPrefix(p, from) ? Hierarchy.replacePrefix(p, from, to) : p).distinct().toList();
        pickedBranches.clear();
        pickedBranches.addAll(picked);
    }

    /** Only this branch was looked at, and it is no more. */
    void branchGone(String path) {
        List<String> of = treeTab.side.chosen(), left = of.stream().filter(b -> !Hierarchy.matchesPrefix(b, path)).toList();
        if (left.size() < of.size()) {
            treeTab.look(left, treeTab.head.deep());
        }
    }

    /** V_16.24 "Ghim lên đầu", "Bỏ ghim": the branch itself stays where it is. */
    void pin(String path, boolean on) {
        List<String> was = engine.pins().all();
        if (on ? engine.pins().pin(path) : engine.pins().unpin(path)) {
            String leaf = Text.cut(Hierarchy.leaf(path), 50);
            pinsChanged(on ? "Đã ghim " + leaf + " lên đầu danh sách nhánh" : "Đã bỏ ghim " + leaf, was);
        }
    }

    void pinsChanged(String said, List<String> was) {
        tick(true);
        undoable(said, () -> {
            engine.pins().set(was);
            tick(true);
            flash("Đã trả lại các nhánh ghim");
        });
    }

    /** V_16.24: how much room the branches take, on "Theo nhánh" and on "Bảng API" alike. */
    void branchLook(BranchSide.Look look) {
        boolean on = look != BranchSide.Look.HIDDEN;
        if (on) {
            treeTab.side.narrow(look == BranchSide.Look.STRIP);
        }
        treeTab.setSideVisible(on);
        api.setPaneVisible(ApiTab.Pane.TREE, on);
    }

    /** Ctrl+Alt+1: the list or its strip; hidden it comes back as it was. */
    void nextBranchLook() {
        BranchSide s = isShowing(api.panel) ? api.side : treeTab.side;
        branchLook(s.shown() != s.narrow() ? BranchSide.Look.STRIP : BranchSide.Look.FULL);
    }

    BranchSide.Look branchLook() {
        BranchSide s = isShowing(api.panel) ? api.side : treeTab.side;
        return !s.shown() ? BranchSide.Look.HIDDEN : s.narrow() ? BranchSide.Look.STRIP : BranchSide.Look.FULL;
    }

    void branchLooks(ClusterMenu m) {
        BranchSide.Look now = branchLook();
        m.cluster(Theme.Cluster.VIEW).note("Danh sách nhánh bên trái");
        for (BranchSide.Look l : BranchSide.Look.values()) {
            m.pick(l.label, l == now || l == BranchSide.Look.HIDDEN ? null : "Ctrl+Alt+1", l == now, () -> branchLook(l));
        }
        m.cluster(Theme.Cluster.VIEW);
    }

    /** Says what was done, with the way back; Ctrl+Z takes it back as well. */
    void undoable(String said, Runnable back) {
        steps.did(said, back, null, null);
    }

    void undoLast() {
        if (!steps.back()) {
            flash("Không còn gì để hoàn tác");
        }
    }

    void moveViaDragDrop(List<ApiGroup> gs, String targetPath) {
        if (gs == null || gs.isEmpty() || targetPath == null || targetPath.isBlank()) {
            return;
        }
        moved(engine.moves().move(List.copyOf(gs), targetPath, null, "kéo thả"));
    }

    void jumpToTreeBranchOrApi(ApiGroup g, String branchPath, boolean focusOnBranch) {
        if (g != null && g.hidden()) {
            engine.show(List.of(g));
            tick(true);
        }
        selectTab(treeTab.panel);
        treeTab.jumpTo(g, branchPath, focusOnBranch);
        String dest = g != null ? g.branch() : branchPath;
        if (!Text.blank(dest)) {
            flash("Đã đi tới nhánh: " + dest + (focusOnBranch ? " (chỉ hiện nhánh này)" : ""));
        }
    }

    void jumpToGroup(ApiGroup g) {
        jumpToGroup(g, null);
    }

    void jumpToGroup(ApiGroup g, RoleResult r) {
        if (g == null) {
            return;
        }
        if (g.hidden()) {
            engine.show(List.of(g));
            tick(true);
        }
        selectTab(api.panel);
        api.select(g, r);
    }

    void jumpToBranch(String branchPath) {
        if (branchPath == null || branchPath.isBlank()) {
            return;
        }
        selectTab(api.panel);
        api.selectBranch(branchPath);
    }

    void jumpToRole(int roleIndex) {
        selectTab(roles.panel);
        if (roleIndex < 0) {
            roles.selectOriginal();
        } else {
            roles.selectRole(roleIndex);
        }
    }

    // =================================================================== V_11.6: Quay lại / Tiến (Alt+Left / Alt+Right)
    private record NavPoint(Component tab, ApiGroup group) {
    }

    private final java.util.ArrayDeque<NavPoint> navBack = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<NavPoint> navFwd = new java.util.ArrayDeque<>();

    /** Remember where the user is before a chip takes them elsewhere. */
    void pushNav(ApiGroup g) {
        NavPoint p = new NavPoint(selectedTab(), g != null ? g : api == null ? null : api.currentGroup());
        if (!navBack.isEmpty() && navBack.peekFirst().equals(p)) {
            return;
        }
        navBack.addFirst(p);
        while (navBack.size() > 50) {
            navBack.removeLast();
        }
        navFwd.clear();
    }

    boolean navBack() {
        return nav(navBack, navFwd, "Quay lại");
    }

    boolean navForward() {
        return nav(navFwd, navBack, "Tiến");
    }

    private boolean nav(java.util.ArrayDeque<NavPoint> from, java.util.ArrayDeque<NavPoint> to, String what) {
        NavPoint p = from.pollFirst();
        if (p == null) {
            flash(what + ": không còn chỗ nào");
            return false;
        }
        to.addFirst(new NavPoint(selectedTab(), api == null ? null : api.currentGroup()));
        if (p.tab() != null) {
            selectTab(p.tab());
        }
        if (p.group() != null && p.tab() == api.panel) {
            api.showGroup(p.group());
        }
        return true;
    }

    /** This row of the standard file, on Dự án > Danh sách API. */
    void jumpToTarget(TargetEntry e) {
        pushNav(null);
        listPage.reveal(themythofcrawl.project.ProjectData.stdRowId(e.rowNo()));
    }

    /** The way of working together from before the project. */
    OldTeamForm openOldTeam() {
        if (oldTeam == null) {
            oldTeam = new OldTeam(this);
        }
        return oldTeam.open();
    }

    /** {@code kind} null = everything of that part. */
    void showPlaces(PlacesPage.Part part, Enum<?> kind) {
        selectTab(places.panel);
        places.show(part, kind);
    }

    void showPlaceOf(String key) {
        selectTab(places.panel);
        places.kept(key);
    }

    // =================================================================== global shortcuts
    private void installShortcuts() {
        registerRootShortcut("ctrl K", "tmoc.spotlight", () -> spotlight.toggle());
        registerRootShortcut("alt LEFT", "tmoc.nav.back", () -> {
            if (!isTextEditingFocus()) {
                navBack();
            }
        });
        registerRootShortcut("alt RIGHT", "tmoc.nav.fwd", () -> {
            if (!isTextEditingFocus()) {
                navForward();
            }
        });
        registerRootShortcut("ctrl F", "tmoc.find", () -> {
            if (spotlight.isVisible()) {
                spotlight.close();
            }
            focusActiveSearch();
        });
        registerRootShortcut("ctrl shift C", "tmoc.copy", () -> {
            List<ApiGroup> gs = shortcutTargetGroups();
            if (!gs.isEmpty()) {
                copy(gs);
            }
        });
        registerRootShortcut("ctrl ENTER", "tmoc.send", () -> {
            if (spotlight.isVisible()) {
                return;
            }
            List<ApiGroup> gs = shortcutTargetGroups();
            if (!gs.isEmpty()) {
                send(gs);
            }
        });
        registerRootShortcut("ctrl R", "tmoc.repeater", () -> {
            if (spotlight.isVisible()) {
                return;
            }
            List<ApiGroup> gs = shortcutTargetGroups();
            if (!gs.isEmpty()) {
                push(gs);
            }
        });
        registerRootShortcut("ctrl alt E", "tmoc.report", () -> IssueForm.open(this, root, "trang " + selectedTabTitle()));
        registerRootShortcut("DELETE", "tmoc.delete", () -> {
            if (spotlight.isVisible() || isTextEditingFocus()) {
                return;
            }
            delete(shortcutTargetGroups());
        });
        registerRootShortcut("ctrl Z", "tmoc.undo", () -> {
            if (!spotlight.isVisible() && !isTextEditingFocus() && shell.current() == Shell.Area.COLLECT) {
                undoLast();
            }
        });
        // V_7.0 hideable layout
        registerRootShortcut("ctrl alt 1", "tmoc.layout.tree", () -> {
            nextBranchLook();
        });
        registerRootShortcut("ctrl alt 2", "tmoc.layout.detail", this::toggleDetail);
        registerRootShortcut("ctrl alt 3", "tmoc.layout.toolbar", () -> {
            if (isTreeTabActive()) {
                treeTab.setToolbarVisible(!treeTab.toolbarVisible());
            } else if (isShowing(history.panel)) {
                history.setFiltersVisible(!history.filtersVisible());
            } else {
                api.togglePane(ApiTab.Pane.TOOLBAR);
            }
        });
        registerRootShortcut(TwoSides.KEY_NEXT, "tmoc.pair.next", () -> {
            if (pair() != null) {
                pair().next();
            }
        });
        registerRootShortcut(TwoSides.KEY_GROW, "tmoc.pair.grow", () -> {
            if (pair() != null) {
                pair().grow();
            }
        });
        registerRootShortcut("ctrl alt H", "tmoc.layout.header", () -> {
            setHeaderVisible(!headerVisible());
            api.saveLayout();
        });
        registerRootShortcut("ctrl alt B", "tmoc.layout.top", () -> {
            setHeaderVisible(true);
            top.open(!top.open());
        });
        registerRootShortcut("ctrl alt M", "tmoc.layout.rail", () -> shell.setRailCollapsed(!shell.railCollapsed()));
        registerRootShortcut("ctrl alt 0", "tmoc.layout.max", () -> {
            if (isTreeTabActive()) {
                treeTab.toggleMaximized();
            } else {
                api.toggleMaximized();
            }
        });
        for (Shell.Area a : Shell.Area.values()) {
            registerRootShortcut("ctrl " + (a.ordinal() + 1), "tmoc.area." + (a.ordinal() + 1), () -> {
                if (spotlight.isVisible()) {
                    spotlight.close();
                }
                shell.select(a);
            });
        }
        for (int i = 0; i < tabs.getTabCount() && i < 10; i++) {
            int idx = i;
            registerRootShortcut("alt " + (i + 1) % 10, "tmoc.tab." + (i + 1), () -> {
                if (spotlight.isVisible()) {
                    spotlight.close();
                }
                tabs.setSelectedIndex(idx);
            });
        }
    }

    private void registerRootShortcut(String stroke, String key, Runnable action) {
        KeyStroke ks = KeyStroke.getKeyStroke(stroke);
        if (ks == null) {
            return;
        }
        root.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(ks, key);
        root.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    SearchField activeSearchField() {
        Component sel = selectedTab();
        if (sel == api.panel) {
            return api.searchField();
        }
        if (sel == history.panel) {
            return history.search;
        }
        if (sel == settings.panel) {
            return settings.searchField();
        }
        if (sel == places.panel) {
            return places.search;
        }
        if (sel == bugs.panel) {
            return bugs.search;
        }
        if (sel == comparePage.panel) {
            return comparePage.search;
        }
        if (sel == server.panel) {
            return server.search;
        }
        return null;
    }

    boolean focusActiveSearch() {
        SearchField sf = activeSearchField();
        if (sf != null) {
            sf.focusField();
            return true;
        }
        spotlight.open();
        return false;
    }

    List<ApiGroup> shortcutTargetGroups() {
        Component sel = selectedTab();
        if (tabs.getSelectedComponent() != treeViews) {
            return List.of();                    // V_16.16: what is picked on another page is not on screen: no key deletes or sends it
        }
        if (sel == api.panel) {
            List<ApiGroup> fromTable = api.selectedGroups();
            if (!fromTable.isEmpty()) {
                return fromTable;
            }
            if (api.side.itself()) {
                return List.of();                // V_16.24: nobody picked this branch, the list went there by itself
            }
            return scope().groups();
        }
        if (sel == history.panel) {
            return history.pickedApis();
        }
        if (sel == treeTab.panel) {
            if (treeTab.tree.selectionCount() == 0 && treeTab.side.itself()) {
                return List.of();
            }
            useSource(treeTab.used());
            return scope().groups();
        }
        return scope().groups();
    }

    private static boolean isTextEditingFocus() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus instanceof JTextComponent tc && tc.isEditable()) {
            return true;
        }
        if (focus instanceof JTable t && t.isEditing()) {
            return true;
        }
        return false;
    }

    /** Invokes a registered root shortcut by KeyStroke string (for tests). */
    boolean dispatchShortcut(String stroke) {
        KeyStroke ks = KeyStroke.getKeyStroke(stroke);
        if (ks == null) {
            return false;
        }
        Object actionKey = root.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(ks);
        if (actionKey == null) {
            return false;
        }
        javax.swing.Action act = root.getActionMap().get(actionKey);
        if (act == null || !act.isEnabled()) {
            return false;
        }
        act.actionPerformed(new ActionEvent(root, ActionEvent.ACTION_PERFORMED, String.valueOf(actionKey)));
        return true;
    }

    /** Click on a copy glyph / Excel badge / duplicate badge (table or tree). */
    void chip(BranchTree.Chip c, ApiGroup g, Component anchor, int x, int y) {
        switch (c) {
            case COPY -> copy(List.of(g));
            case EXCEL -> {
                if (g.target() != null) {
                    pushNav(g);
                    ExcelJump.open(this, g.target());
                }
            }
            case DUP -> {
                if (g.dupTotal() > 1) {
                    pushNav(g);
                    CopiesForm.open(this, g);
                }
            }
            case QA -> {
                pushNav(g);
                qaPage.of(g);
            }
            case BUG -> {
                pushNav(g);
                selectTab(bugs.panel);
                bugs.showFor(g);
            }
            case SERVER -> {
                pushNav(g);
                selectTab(server.panel);
            }
            case VERDICT -> {
                pushNav(g);
                selectTab(api.panel);
                api.select(g, null);
            }
            case SEND -> send(List.of(g));
            case MOVE -> moveDialog(List.of(g));
            case MENU -> TreeMenus.show(this, treeTab.tree, anchor, x, y);
            case MORE -> {
                ClusterMenu m = ClusterMenu.popup();
                m.head("Còn lại trên dòng này");
                for (TreeRenderer.Folded f : treeTab.tree.foldedAt(x, y)) {
                    if (f.does() == null) {
                        m.note(f.text());
                    } else {
                        m.item(f.text(), null, () -> chip(f.does(), g, anchor, x, y));
                    }
                }
                m.menu().show(anchor, x, y);
            }
            default -> { }
        }
    }

    // =================================================================== exports
    void exportExcel() {
        exportPage.export(themythofcrawl.export.ExportSpec.FILES);
    }

    void exportMatrix() {
        File f = save(Text.EXT_NAME + "_matrix.json", "JSON", "json");
        if (f != null) {
            exportMatrix(f);
        }
    }

    void exportMatrix(File f) {
        List<ApiGroup> all = engine.groups();
        List<Branch> bs = engine.branches();
        put(f, () -> Reports.matrixJson(all, bs).getBytes(StandardCharsets.UTF_8), f.getName());
    }

    void exportHistory() {
        File f = save(Text.EXT_NAME + "_history.md", "Text / Markdown", "md", "txt");
        if (f != null) {
            exportHistory(f);
        }
    }

    void exportHistory(File f) {
        List<ApiGroup> all = engine.groups();
        List<Branch> bs = engine.branches();
        put(f, () -> Reports.history(bs, all).getBytes(StandardCharsets.UTF_8), f.getName());
    }

    /** What goes into a file, and how the message calls it ("12 lỗi ra x.xlsx"); {@code to} = the place, when it is found out while the file is made. */
    record Made(byte[] bytes, String what, File to) {
        Made(byte[] bytes, String what) {
            this(bytes, what, null);
        }
    }

    void put(File f, java.util.concurrent.Callable<byte[]> make, String what) {
        put(f, () -> new Made(make.call(), what));
    }

    /**
     * Makes and writes one file the user asked for, away from the EDT; it is then in the list of the page Xuất file and opens from the message.
     * The file is whole or as it was before, never half.
     */
    void put(File f, java.util.concurrent.Callable<Made> make) {
        flash("Đang xuất " + f.getName() + "...");
        background("export-file", () -> {
            try {
                Made m = make.call();
                File to = m.to() == null ? f.getAbsoluteFile() : m.to();
                themythofcrawl.export.ExportOut.put(to.toPath(), m.bytes());
                return new Made(null, m.what(), to);
            } catch (Exception | OutOfMemoryError e) {
                engine.log("Xuất " + f.getAbsolutePath() + " lỗi: " + e, null);
                return new Made(null, DialogFrame.message(e));
            }
        }, m -> {
            if (m.to() != null) {
                exportPage.wrote(m.to());
                exportPage.done(m.to(), m.what());
            } else {
                error("Không xuất được " + f.getName() + ": " + m.what());
            }
        });
    }

    File save(String name, String desc, String... ext) {
        JFileChooser fc = Ask.fileChooser();
        fc.setFileFilter(new FileNameExtensionFilter(desc, ext));
        fc.setSelectedFile(new File(name));
        if (fc.showSaveDialog(root) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        return fc.getSelectedFile();                         // Ask gave it its ending and asked before writing over another
    }

    // =================================================================== dialogs
    String ask(String question, String initial) {
        Object v = Ask.showInputDialog(Ui.ownerWindow(root), question, initial);
        return v == null ? null : v.toString();
    }

    void setConfirmHook(Predicate<String> hook) {
        this.confirmHook = hook;
    }

    boolean confirmDialog(String q) {
        if (confirmHook != null) {
            return confirmHook.test(q);
        }
        return Ask.showConfirmDialog(Ui.ownerWindow(root), q, Text.EXT_NAME, JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    void info(String msg) {
        Ask.showMessageDialog(Ui.ownerWindow(root), msg, Text.EXT_NAME, JOptionPane.INFORMATION_MESSAGE);
    }

    void error(String msg) {
        Ask.showMessageDialog(Ui.ownerWindow(root), msg, Text.EXT_NAME, JOptionPane.ERROR_MESSAGE);
    }

    static JScrollPane scroll(JComponent c) {
        JScrollPane s = new JScrollPane(c) {
            @Override
            protected void processMouseWheelEvent(java.awt.event.MouseWheelEvent e) {
                if (e.isControlDown() && e.getPreciseWheelRotation() != 0 && RowSize.turn(c, e.getPreciseWheelRotation())) {
                    e.consume();
                } else {
                    super.processMouseWheelEvent(e);
                }
            }
        };
        s.getVerticalScrollBar().setUnitIncrement(16);
        return s;
    }

    static void selectRow(JTable t, int modelRow) {
        if (modelRow < 0) {
            return;
        }
        int v = t.convertRowIndexToView(modelRow);
        if (v >= 0) {
            t.setRowSelectionInterval(v, v);
            t.scrollRectToVisible(t.getCellRect(v, 0, true));
        }
    }
}
