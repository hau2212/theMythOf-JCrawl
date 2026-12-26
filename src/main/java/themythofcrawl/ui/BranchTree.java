package themythofcrawl.ui;

import java.awt.Cursor;
import java.awt.Rectangle;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import javax.swing.DropMode;
import javax.swing.JComponent;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeExpansionListener;
import javax.swing.event.TreeWillExpandListener;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.model.RoleResult;
import themythofcrawl.place.Decisions;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.ui.kit.ThemedTree;

/**
 * The branch tree (Toppage > menu > button "Search" > API > API gốc / roles). Rebuilt from the engine
 * when something changed, keeping what was open and selected; API rows load their children only when
 * opened. Several rows can be selected (Ctrl / Shift + click).
 */
public final class BranchTree {
    public enum Chip { COPY, EXCEL, DUP, QA, BUG, VERDICT, SERVER }

    /** Clicks on the copy glyph / [Excel #STT] / duplicate badge [#n/m] of an API row. */
    public interface ChipHandler {
        void chip(Chip chip, ApiGroup g, JTree tree, int x, int y);
    }

    private final Engine engine;
    /** V_16.15: how the rows look (lanes, tints, greys); null only for a tree without an engine. */
    private final BranchColorPainter look;
    public final JTree tree;
    public final DefaultTreeModel model;
    /** Rows whose key is made of the key of a branch: the branch, its APIs, the deleted ones, the missing ones, those only on the server. */
    private static final List<String> BRANCH_KEYS = List.of("F", "A", "GH", "MS", "SV");

    private final Set<Object> collapsed = new HashSet<>();
    private final Set<Object> expanded = new HashSet<>();
    private boolean restoring;
    private ChipHandler chips;
    private BiConsumer<List<ApiGroup>, String> moveHandler;
    private String focusPath;
    /** Branches that got another name since the last {@link #rebuild}: old and new, one after the other. */
    private final List<String[]> renames = new ArrayList<>();
    private boolean focusRecursive;
    private boolean showApis = true;
    /** V_16.15: only branches, to pick one of them: their number of APIs, and what {@link #said} says about some. */
    private boolean picking;
    private Map<String, String> said = Map.of();
    private Runnable rebuilt = () -> { };
    /** Every row of the tree by key; a branch written on the row of a chain is found by its own key too. */
    private Map<Object, Node> branchRows = Map.of();

    /**
     * V_11.4: project rows this account has not called yet, by branch key (shown when "Hiện API tài khoản trên chưa gọi"
     * is on). Null = off.
     */
    public static volatile java.util.function.Supplier<Map<String, List<themythofcrawl.project.ProjectData.Row>>> missingSource;
    private final Map<Node, Node> missingRows = new HashMap<>();
    /** V_11.7: lines only the tracking server has, by branch key (from the server "name"). */
    public static volatile java.util.function.Supplier<Map<String, List<themythofcrawl.project.ProjectData.Row>>> serverOnlySource;
    private final Map<Node, Node> serverRows = new HashMap<>();

    public BranchTree(Engine engine) {
        this.engine = engine;
        Node root = new Node(Node.Kind.ROOT, "", "Tất cả nhánh & API", AuditLevel.NONE, "ROOT", 0);
        model = new DefaultTreeModel(root);
        tree = new Rows(model, new TreeRenderer(engine));
        tree.setRowHeight(themythofcrawl.ui.theme.Theme.ROW_TREE);
        tree.setLargeModel(true);
        look = engine == null ? null : new BranchColorPainter(engine);
        if (look != null) {
            // V_16.15: lanes, frames and row heights, see BranchColorPainter
            tree.setShowsRootHandles(false);
            tree.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 8, 8, 0));
            look.install((ThemedTree) tree);
        }
        tree.addTreeSelectionListener(e -> {
            for (TreePath p : e.getPaths()) {
                if (!e.isAddedPath(p) && p.getLastPathComponent() instanceof Node n) {
                    n.pickPart(null);
                }
            }
        });
        javax.swing.ToolTipManager.sharedInstance().registerComponent(tree);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.DISCONTIGUOUS_TREE_SELECTION);
        tree.setToggleClickCount(2);
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            tree.setDragEnabled(true);
        }
        tree.setDropMode(DropMode.ON);
        tree.setTransferHandler(new BranchTransferHandler());
        tree.addTreeWillExpandListener(new TreeWillExpandListener() {
            @Override
            public void treeWillExpand(TreeExpansionEvent e) {
                Node n = (Node) e.getPath().getLastPathComponent();
                if (!n.loaded) {
                    loadChildren(n);
                }
            }

            @Override
            public void treeWillCollapse(TreeExpansionEvent e) throws javax.swing.tree.ExpandVetoException {
                if (look != null && e.getPath().getPathCount() == 1 && !restoring) {
                    // the root row has no arrow: closing it would hide everything with no way back
                    throw new javax.swing.tree.ExpandVetoException(e);
                }
            }
        });
        tree.addTreeExpansionListener(new TreeExpansionListener() {
            @Override
            public void treeExpanded(TreeExpansionEvent e) {
                if (!restoring) {
                    Node n = (Node) e.getPath().getLastPathComponent();
                    collapsed.remove(n.key);
                    for (String part : n.chain()) {
                        collapsed.remove("F" + Hierarchy.key(part));
                    }
                    expanded.add(n.key);
                    if (n.kind == Node.Kind.CLUSTER && n.payload instanceof themythofcrawl.model.GroupCluster cl && cl.collapsed()) {
                        cl.setCollapsed(false);
                    }
                    if (engine != null && engine.config().treeAccordion && n.kind == Node.Kind.FOLDER) {
                        TreePath opened = e.getPath();
                        SwingUtilities.invokeLater(() -> collapseSiblings(opened));
                    }
                }
            }

            @Override
            public void treeCollapsed(TreeExpansionEvent e) {
                if (!restoring) {
                    Node n = (Node) e.getPath().getLastPathComponent();
                    expanded.remove(n.key);
                    collapsed.add(n.key);
                    if (n.kind == Node.Kind.CLUSTER && n.payload instanceof themythofcrawl.model.GroupCluster cl && !cl.collapsed()) {
                        cl.setCollapsed(true);
                    }
                }
            }
        });
        MouseAdapter chipMouse = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() != 1 || !SwingUtilities.isLeftMouseButton(e) || chips == null) {
                    return;
                }
                Object[] z = chipAt(e.getX(), e.getY());
                if (z != null) {
                    chips.chip((Chip) z[0], (ApiGroup) z[1], tree, e.getX(), e.getY());
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                tree.setCursor(Cursor.getPredefinedCursor(chipAt(e.getX(), e.getY()) != null ? Cursor.HAND_CURSOR
                        : Cursor.DEFAULT_CURSOR));
            }
        };
        tree.addMouseListener(chipMouse);
        tree.addMouseMotionListener(chipMouse);
    }

    /** A tree of nothing but branches, every known one, to pick one. {@code said}: {@link Hierarchy#key} to the words at the end of its row. */
    static BranchTree forPicking(Engine engine, Map<String, String> said) {
        BranchTree t = new BranchTree(engine);
        t.picking = true;
        t.showApis = false;
        t.said = said;
        t.look.quiet(said.keySet());
        t.tree.setRootVisible(false);
        t.tree.setShowsRootHandles(true);
        t.tree.setDragEnabled(false);
        t.tree.setTransferHandler(null);
        t.tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        return t;
    }

    /**
     * V_16.21: the tree beside the API table, which only says what the table shows: every branch on a low row of its own with its number
     * of APIs at the right, nothing to scroll sideways. {@code apis}: every API on one row of its own too. The caller rebuilds.
     */
    void filterLook(boolean apis) {
        look.compact(true);
        showApis = apis;
        tree.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 8, 0));
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        ((ThemedTree) tree).setFits(true);
        ((ThemedTree) tree).remeasure();
    }

    /** The accounts of an API are read when it is opened; beside the API table they stand below the table instead. */
    private void later(Node api) {
        if (look.compact()) {
            api.loaded = true;
        } else {
            api.lazy();
        }
    }

    /** The tree component: knows which name was clicked on a row that stands for a chain of branches. */
    private final class Rows extends ThemedTree {
        Rows(DefaultTreeModel m, TreeRenderer r) {
            super(m, r);
        }

        @Override
        protected void processMouseEvent(MouseEvent e) {
            if (e.getID() != MouseEvent.MOUSE_PRESSED || !isEnabled()) {
                super.processMouseEvent(e);
                return;
            }
            TreePath p = getPathForLocation(e.getX(), e.getY());
            Node n = p != null && p.getLastPathComponent() instanceof Node x && x.chain().size() > 1 ? x : null;
            boolean was = n != null && isPathSelected(p);
            boolean changed = n != null && n.pickPart(partAt(e.getX(), e.getY()));
            super.processMouseEvent(e);
            if (changed && was && isPathSelected(p)) {
                otherPart(p);
            }
        }

        /** The row was picked already: the selection is the same, the branch it means is not. */
        void otherPart(TreePath p) {
            repaintRow(p);
            fireValueChanged(new javax.swing.event.TreeSelectionEvent(this, p, true, p, p));
        }
    }

    /** The branch whose name is at this point of a row that stands for a chain of branches; null anywhere else. */
    String partAt(int x, int y) {
        TreePath p = tree.getPathForLocation(x, y);
        Rectangle b = p == null ? null : tree.getPathBounds(p);
        return b != null && p.getLastPathComponent() instanceof Node n && tree.getCellRenderer() instanceof TreeRenderer r
                ? r.partAt(tree, n, x - b.x) : null;
    }

    /** Called after every rebuild, when the rows and the selection are in place. */
    void onRebuilt(Runnable r) {
        rebuilt = r;
    }

    BranchColorPainter look() {
        return look;
    }

    /** V_16.15: grey for everything outside these branches; null = every row in its own colours. */
    void setWork(themythofcrawl.core.WorkScope scope) {
        if (look != null && !java.util.Objects.equals(scope, look.work())) {
            look.setWork(scope);
            tree.repaint();
        }
    }

    public void onChip(ChipHandler h) {
        chips = h;
    }

    public void onMove(BiConsumer<List<ApiGroup>, String> handler) {
        this.moveHandler = handler;
    }

    public boolean restoring() {
        return restoring;
    }

    /** Isolates the tree on a single branch (exact or including sub-folders). Pass null to exit Focus Mode. */
    public void setFocus(String path, boolean recursive) {
        this.focusPath = path == null || path.isBlank() ? null : Hierarchy.normalize(path);
        this.focusRecursive = recursive;
        rebuild(engine.config().showGhosts);
    }

    public void clearFocus() {
        if (this.focusPath != null) {
            this.focusPath = null;
            this.focusRecursive = false;
            rebuild(engine.config().showGhosts);
        }
    }

    public String focusPath() {
        return focusPath;
    }

    /** V_16.21: a branch has another name now: what is open, picked or looked at in it stays so when the tree is built again. */
    void renamed(String from, String to) {
        String[] r = {Hierarchy.key(from), Hierarchy.key(to)};
        for (Set<Object> keys : List.of(collapsed, expanded)) {
            List<Object> was = List.copyOf(keys);
            keys.clear();
            was.forEach(k -> keys.add(renamedKey(k, r)));
        }
        if (focusPath != null) {
            focusPath = Hierarchy.replacePrefix(focusPath, from, to);
        }
        renames.add(r);
    }

    /** The key of a row that stands for a branch or for something of a branch, after one renaming. */
    private static Object renamedKey(Object key, String[] r) {
        if (key instanceof String s) {
            for (String mark : BRANCH_KEYS) {
                String of = mark + r[0];
                if (s.startsWith(of) && (s.length() == of.length() || s.startsWith(Hierarchy.SEP, of.length()))) {
                    return mark + r[1] + s.substring(of.length());
                }
            }
        }
        return key;
    }

    public boolean focusRecursive() {
        return focusRecursive;
    }

    /** Keep an API open in this tree (a returning API shows its 'vị trí cũ / vừa gặp tại' rows). */
    public void expandApi(int gid) {
        expanded.add("G" + gid);
    }

    Transferable createTransferableForSelection() {
        return tree.getTransferHandler() instanceof BranchTransferHandler bth ? bth.createTransferable(tree) : null;
    }

    /**
     * V_7.0: when false the tree shows only branches (with counts), like Burp's Site map; the API rows
     * live in the flat table. Live held requests ([CHỜ DUYỆT]) are always shown.
     */
    public boolean showApis() {
        return showApis;
    }

    public void setShowApis(boolean on) {
        showApis = on;
    }

    /** Drag payload for API rows dragged from another component (the flat API table) onto a branch. */
    public static Transferable transferableFor(List<ApiGroup> groups) {
        if (groups == null || groups.isEmpty()) {
            return null;
        }
        DragPayload payload = new DragPayload(groups);
        return new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[] {DragPayload.FLAVOR};
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor flavor) {
                return DragPayload.FLAVOR.equals(flavor);
            }

            @Override
            public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                if (!isDataFlavorSupported(flavor)) {
                    throw new UnsupportedFlavorException(flavor);
                }
                return payload;
            }
        };
    }

    static final class DragPayload {
        static final DataFlavor FLAVOR = createFlavor();
        final List<ApiGroup> groups;

        DragPayload(List<ApiGroup> groups) {
            this.groups = List.copyOf(groups);
        }

        private static DataFlavor createFlavor() {
            return new DataFlavor(DragPayload.class, "theMythOfCrawl APIs");
        }
    }

    private final class BranchTransferHandler extends TransferHandler {
        @Override
        public int getSourceActions(JComponent c) {
            return MOVE;
        }

        @Override
        protected Transferable createTransferable(JComponent c) {
            List<ApiGroup> picked = collectDraggableGroups();
            if (picked.isEmpty()) {
                return null;
            }
            DragPayload payload = new DragPayload(picked);
            return new Transferable() {
                @Override
                public DataFlavor[] getTransferDataFlavors() {
                    return new DataFlavor[] {DragPayload.FLAVOR};
                }

                @Override
                public boolean isDataFlavorSupported(DataFlavor flavor) {
                    return DragPayload.FLAVOR.equals(flavor);
                }

                @Override
                public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                    if (!isDataFlavorSupported(flavor)) {
                        throw new UnsupportedFlavorException(flavor);
                    }
                    return payload;
                }
            };
        }

        @Override
        public boolean canImport(TransferSupport support) {
            if (!support.isDataFlavorSupported(DragPayload.FLAVOR)) {
                return false;
            }
            String target = resolveTargetBranch(support);
            if (target == null || target.isBlank()) {
                return false;
            }
            List<ApiGroup> groups = extractGroups(support.getTransferable());
            if (groups.isEmpty()) {
                return false;
            }
            String targetKey = Hierarchy.key(target);
            for (ApiGroup g : groups) {
                if (!Hierarchy.key(g.branch()).equals(targetKey)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) {
                return false;
            }
            String target = resolveTargetBranch(support);
            List<ApiGroup> groups = extractGroups(support.getTransferable());
            if (target == null || groups.isEmpty()) {
                return false;
            }
            if (moveHandler != null) {
                moveHandler.accept(groups, target);
            } else {
                engine.moveToPath(groups, target, "kéo thả");
            }
            return true;
        }

        private List<ApiGroup> collectDraggableGroups() {
            Set<ApiGroup> out = new LinkedHashSet<>();
            TreePath[] paths = tree.getSelectionPaths();
            if (paths != null) {
                for (TreePath p : paths) {
                    Node n = (Node) p.getLastPathComponent();
                    if (n.kind == Node.Kind.GROUP && n.payload instanceof ApiGroup g) {
                        out.add(g);
                    }
                }
            }
            return new ArrayList<>(out);
        }

        private List<ApiGroup> extractGroups(Transferable t) {
            try {
                Object data = t.getTransferData(DragPayload.FLAVOR);
                if (data instanceof DragPayload dp) {
                    return dp.groups;
                }
            } catch (Exception ignored) {
                // Unsupported or unavailable transferable
            }
            return List.of();
        }

        private String resolveTargetBranch(TransferSupport support) {
            TreePath path = null;
            String part = null;
            if (support.isDrop() && support.getDropLocation() instanceof JTree.DropLocation dl) {
                path = dl.getPath();
                part = partAt(dl.getDropPoint().x, dl.getDropPoint().y);
            } else {
                path = tree.getSelectionPath();
            }
            if (path == null || !(path.getLastPathComponent() instanceof Node n)) {
                return null;
            }
            if ((n.kind == Node.Kind.FOLDER || n.kind == Node.Kind.APIS) && n.payload instanceof String s) {
                return part != null ? part : support.isDrop() || n.branch() == null ? s : n.branch();
            }
            if (n.kind == Node.Kind.CLUSTER && n.payload instanceof themythofcrawl.model.GroupCluster cl) {
                return cl.branchPath();
            }
            ApiGroup g = groupOf(n);
            return g != null ? g.branch() : null;
        }
    }

    // ------------------------------------------------------------------ labels
    public static String rolesLabel(ApiGroup g) {
        return g.results().isEmpty() ? "Tài khoản crawl" : "Tài khoản crawl + " + g.results().size() + " vai trò";
    }

    public static String excelBadge(ApiGroup g) {
        return g.target() == null || g.target().sttText().isBlank() ? "" : "[Excel " + g.target().sttText() + "]";
    }

    public static String dupBadge(ApiGroup g) {
        return g.dupTotal() <= 1 ? "" : "[#" + g.dupNo() + "/" + g.dupTotal() + "]";
    }

    public static String groupLabel(ApiGroup g) {
        String badge = excelBadge(g);
        String dup = dupBadge(g);
        String summary = Audit.summary(g);
        String text = Text.apiLabel(g.gid()) + (dup.isEmpty() ? "" : " " + dup) + " · " + g.method() + " "
                + (badge.isEmpty() ? "" : badge + " ") + Text.shortPath(g.shownPath(), 48) + " · " + rolesLabel(g);
        if (g.pending()) {
            text = text + " · " + Icons.stripLeadingSymbol(Decisions.pendingLabel(g));
        }
        if (summary != null && !summary.startsWith("Tài khoản crawl")) {
            text += " · " + summary;
        } else if (summary != null && g.results().isEmpty() && summary.contains("(")) {
            text += " · " + summary.substring(summary.indexOf('('));
        }
        return text;
    }

    public static String resultLabel(ApiGroup g, RoleResult r) {
        Object st = r.status() != null ? r.status() : r.state();
        String len = r.length() != null ? r.length() + " B" : "-";
        return r.roleName() + " · " + st + " · " + len + " · " + Audit.badge(g, r);
    }

    private boolean matchesFocus(String branchPath) {
        if (focusPath == null) {
            return true;
        }
        return focusRecursive ? Hierarchy.matchesPrefix(branchPath, focusPath) : Hierarchy.same(branchPath, focusPath);
    }

    // ------------------------------------------------------------------ build
    /** V_12.8 "Chỉ mở nhánh đang xem": opening a branch closes the other open branches next to it. */
    void collapseSiblings(TreePath opened) {
        TreePath parentPath = opened == null ? null : opened.getParentPath();
        if (parentPath == null || !(parentPath.getLastPathComponent() instanceof Node parent)) {
            return;
        }
        Object me = opened.getLastPathComponent();
        for (int i = 0; i < parent.getChildCount(); i++) {
            if (parent.getChildAt(i) instanceof Node sib && sib != me && sib.kind == Node.Kind.FOLDER) {
                TreePath sp = parentPath.pathByAddingChild(sib);
                if (tree.isExpanded(sp)) {
                    tree.collapsePath(sp);
                }
            }
        }
    }

    /** Rebuild from the engine, keeping open folders / APIs and the selection. */
    public void rebuild(boolean showGhosts) {
        List<Object> selected = new ArrayList<>();
        TreePath[] sel = tree.getSelectionPaths();
        if (sel != null) {
            for (TreePath p : sel) {
                Node n = (Node) p.getLastPathComponent();
                Object key = n.kind == Node.Kind.FOLDER ? "F" + Hierarchy.key(n.branch()) : n.key;
                for (String[] r : renames) {
                    key = renamedKey(key, r);
                }
                selected.add(key);
            }
        }
        renames.clear();
        List<ApiGroup> allGroups = engine.groups();
        List<ApiGroup> groups = focusPath == null ? allGroups
                : allGroups.stream().filter(g -> matchesFocus(g.branch())).toList();
        List<Branch> branches = engine.branches();
        Map<String, int[]> counts = Audit.prefixCounts(groups);
        Map<String, Integer> pend = new HashMap<>();
        for (ApiGroup g : groups) {
            if (g.pending()) {
                List<String> parts = Hierarchy.split(g.branch());
                for (int i = 1; i <= parts.size(); i++) {
                    pend.merge(Hierarchy.key(parts.subList(0, i)), 1, Integer::sum);
                }
            }
        }
        List<themythofcrawl.core.ProxyInterceptQueue.PendingRequest> heldPending = picking ? List.of() : engine.proxyQueue().pending();
        Set<String> heldFolderKeys = new HashSet<>();
        for (themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr : heldPending) {
            String bPath = Hierarchy.normalize(pr.branchName());
            if (!matchesFocus(bPath)) {
                continue;
            }
            List<String> parts = Hierarchy.split(bPath);
            for (int i = 1; i <= parts.size(); i++) {
                String k = Hierarchy.key(parts.subList(0, i));
                pend.merge(k, 1, Integer::sum);
                heldFolderKeys.add("F" + k);
            }
        }
        Map<String, List<PlacementBook.Record>> ghosts = new LinkedHashMap<>();
        Map<String, Integer> ghostCount = new HashMap<>();
        if (showGhosts) {
            for (PlacementBook.Record r : engine.book().records()) {
                if (r.gid == null && r.place != null && matchesFocus(r.place)) {
                    ghosts.computeIfAbsent(Hierarchy.key(r.place), k -> new ArrayList<>()).add(r);
                    List<String> parts = Hierarchy.split(r.place);
                    for (int i = 1; i <= parts.size(); i++) {
                        ghostCount.merge(Hierarchy.key(parts.subList(0, i)), 1, Integer::sum);
                    }
                }
            }
        }
        String heldNote = heldPending.isEmpty() ? "" : " · " + heldPending.size() + " chờ duyệt";
        Node.FolderMeta rootMeta = focusPath == null
                ? new Node.FolderMeta("Tất cả nhánh & API", null,
                        branches.size() + " nhánh · " + groups.size() + " API" + heldNote, null, null, null)
                : new Node.FolderMeta("Chỉ hiện: " + focusPath, null,
                        groups.size() + " API" + heldNote + (focusRecursive ? " (kèm nhánh con)" : " (chỉ nhánh này)"),
                        null, null, null);
        Node root = new Node(Node.Kind.ROOT, focusPath == null ? "" : focusPath,
                focusPath == null
                        ? "Tất cả nhánh & API (" + branches.size() + " Nhánh | " + groups.size() + " API" + heldNote + ")"
                        : "Chỉ hiện: " + focusPath + " (" + groups.size() + " API" + heldNote + ")",
                AuditLevel.NONE, "ROOT", 0, rootMeta);
        Map<Object, Node> nodes = new HashMap<>();
        nodes.put(root.key, root);
        List<Node> expand = new ArrayList<>();
        // every branch of the workspace, in the order of the tree: the colours of the clusters come from all of them,
        // so a branch keeps its colour when only a part of the tree is shown
        Set<String> all = allBranches(engine, allGroups);
        if (picking) {
            all.addAll(engine.knownPaths());
        }
        // branches that hold something of their own (an API, a held request...): never written on the row of another one
        Set<String> own = new HashSet<>();
        for (ApiGroup g : allGroups) {
            own.add(Hierarchy.key(g.branch()));
        }
        for (themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr : heldPending) {
            own.add(Hierarchy.key(pr.branchName()));
        }
        Set<String> paths = new LinkedHashSet<>();
        if (focusPath != null) {
            paths.add(focusPath);
        }
        for (String p : all) {
            if (matchesFocus(p)) {
                paths.add(p);
            }
        }
        own.addAll(said.keySet());
        for (String p : paths) {
            ensureFolder(root, Hierarchy.split(p), nodes, counts, pend, ghostCount);
        }
        // A folder's own live HELD_PENDING items come FIRST, then regular APIs (and Visual Clusters), then ghosts, then sub-folders.
        Map<Node, List<Node>> ownApis = new LinkedHashMap<>();
        Map<Node, Node> ghostRows = new HashMap<>();
        for (themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr : heldPending) {
            String bPath = Hierarchy.normalize(pr.branchName());
            if (!matchesFocus(bPath)) {
                continue;
            }
            Node leaf = nodes.get("F" + Hierarchy.key(bPath));
            if (leaf == null) {
                continue;
            }
            String hostLbl = pr.service() != null ? pr.service().hostLabel() : "";
            Node hn = new Node(Node.Kind.HELD_PENDING, pr,
                    "[Chờ duyệt] " + pr.method() + " " + Text.shortPath(pr.path(), 48)
                            + (hostLbl.isEmpty() ? "" : " · " + hostLbl),
                    AuditLevel.WARN, "H" + pr.id(), 0);
            nodes.put(hn.key, hn);
            ownApis.computeIfAbsent(leaf, k -> new ArrayList<>()).add(hn);
        }
        for (ApiGroup g : showApis ? groups : List.<ApiGroup>of()) {
            Node leaf = nodes.get("F" + Hierarchy.key(g.branch()));
            if (leaf == null) {
                continue;
            }
            Node n = new Node(Node.Kind.GROUP, g, Text.apiLabel(g.gid()) + " " + g.method() + " " + Text.shortPath(g.shownPath(), 48),
                    Audit.display(g), "G" + g.gid(), 0);
            nodes.put(n.key, n);
            ownApis.computeIfAbsent(leaf, k -> new ArrayList<>()).add(n);
        }
        Node firstBranch = root.getChildCount() == 0 ? null : (Node) root.getChildAt(0);
        ghosts.forEach((fkey, recs) -> {
            Node folder = nodes.get("F" + fkey);
            if (folder == null) {
                return;
            }
            Node gn = new Node(Node.Kind.GHOSTS, recs, recs.size()
                    + " API đã xóa từng nằm ở đây (giữ chỗ - bắt lại sẽ về đây)", AuditLevel.NONE, "GH" + fkey, 0);
            nodes.put(gn.key, gn);
            ghostRows.put(folder, gn);
        });
        missingRows.clear();
        var ms = missingSource;
        Map<String, List<themythofcrawl.project.ProjectData.Row>> missing = ms == null || picking ? Map.of() : ms.get();
        if (missing != null) {
            missing.forEach((fkey, rows) -> {
                Node folder = nodes.get("F" + fkey);
                if (folder == null) {
                    folder = firstBranch;
                }
                if (folder == null || rows.isEmpty()) {
                    return;
                }
                Node prev = missingRows.get(folder);
                List<themythofcrawl.project.ProjectData.Row> lines = new ArrayList<>(rows);
                if (prev != null) {
                    @SuppressWarnings("unchecked")
                    List<themythofcrawl.project.ProjectData.Row> p0 = (List<themythofcrawl.project.ProjectData.Row>) prev.payload;
                    lines.addAll(p0);
                }
                Node mn = new Node(Node.Kind.MISSINGS, lines, lines.size() + " API tài khoản trên có mà tài khoản này chưa gọi",
                        AuditLevel.NONE, "MS" + fkey, 0);
                nodes.put(mn.key, mn);
                missingRows.put(folder, mn);
            });
        }
        serverRows.clear();
        var so = serverOnlySource;
        Map<String, List<themythofcrawl.project.ProjectData.Row>> srv = so == null || picking ? null : so.get();
        if (srv != null) {
            srv.forEach((fkey, rows) -> {
                Node folder = null;
                String k = fkey;
                while (folder == null && k != null && !k.isEmpty()) {
                    folder = nodes.get("F" + k);
                    int cut = k.lastIndexOf(Hierarchy.SEP);
                    k = cut > 0 ? k.substring(0, cut) : null;
                }
                if (folder == null) {
                    folder = firstBranch;
                }
                if (folder == null || rows.isEmpty()) {
                    return;
                }
                Node prev = serverRows.get(folder);
                List<themythofcrawl.project.ProjectData.Row> lines = new ArrayList<>(rows);
                if (prev != null) {
                    @SuppressWarnings("unchecked")
                    List<themythofcrawl.project.ProjectData.Row> p0 = (List<themythofcrawl.project.ProjectData.Row>) prev.payload;
                    lines.addAll(p0);
                }
                Node sn = new Node(Node.Kind.MISSINGS, lines, lines.size() + " API chỉ có trên server (người khác đẩy, JCrawl chưa có)",
                        AuditLevel.NONE, "SV" + fkey, 0);
                nodes.put(sn.key, sn);
                serverRows.put(folder, sn);
            });
        }
        if (picking) {
            for (Map.Entry<Object, Node> en : nodes.entrySet()) {
                Node n = en.getValue();
                if (n.kind == Node.Kind.FOLDER) {
                    String word = said.get(String.valueOf(en.getKey()).substring(1));
                    n.folderMeta = new Node.FolderMeta(n.folderMeta.name(), null, word != null ? word : n.folderMeta.countChip(), null, null, null);
                }
            }
        }
        if (engine.config().treeChains && !(look != null && look.compact())) {
            for (Map<Node, ?> rows : List.of(ghostRows, missingRows, serverRows)) {
                rows.keySet().forEach(n -> own.add(String.valueOf(n.key).substring(1)));
            }
            for (int i = 0; i < root.getChildCount(); i++) {
                joinChains((Node) root.getChildAt(i), own, nodes);
            }
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            layoutFolder((Node) root.getChildAt(i), true, nodes, ownApis, ghostRows, heldFolderKeys, expand);
        }
        branchRows = nodes;
        if (look != null) {
            look.colours(all);
            look.rows(this::rowOfBranch);
        }
        restoring = true;
        try {
            model.setRoot(root);
            for (Node n : expand) {
                tree.expandPath(new TreePath(n.getPath()));
            }
            List<TreePath> again = new ArrayList<>();
            for (Object k : selected) {
                Node n = nodes.get(k);
                if (n != null) {
                    for (String part : n.chain()) {
                        if (("F" + Hierarchy.key(part)).equals(k)) {
                            n.pickPart(part);
                        }
                    }
                    again.add(new TreePath(n.getPath()));
                }
            }
            if (!again.isEmpty()) {
                tree.setSelectionPaths(again.toArray(new TreePath[0]));
            }
        } finally {
            restoring = false;
        }
        rebuilt.run();
    }

    /** Expands ancestors and scrolls the live {@code HELD_PENDING} node into view without stealing focus. */
    public boolean revealHeldNode(long heldId) {
        if (!(model.getRoot() instanceof Node root)) {
            return false;
        }
        Node found = findByKey(root, "H" + heldId);
        if (found == null) {
            return false;
        }
        TreePath path = new TreePath(found.getPath());
        if (path.getParentPath() != null) {
            tree.expandPath(path.getParentPath());
        }
        tree.scrollPathToVisible(path);
        return true;
    }

    private static Node findByKey(Node parent, Object key) {
        if (key.equals(parent.key)) {
            return parent;
        }
        for (int i = 0; i < parent.getChildCount(); i++) {
            if (parent.getChildAt(i) instanceof Node ch) {
                Node hit = findByKey(ch, key);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    /** Every branch of the workspace, in the order of the tree. */
    static Set<String> allBranches(Engine engine, List<ApiGroup> groups) {
        Set<String> all = new LinkedHashSet<>();
        for (Branch b : engine.branches()) {
            all.add(Hierarchy.normalize(b.name()));
        }
        for (ApiGroup g : groups) {
            all.add(Hierarchy.normalize(g.branch()));
        }
        for (themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr : engine.proxyQueue().pending()) {
            all.add(Hierarchy.normalize(pr.branchName()));
        }
        return all;
    }

    private static void ensureFolder(Node root, List<String> parts, Map<Object, Node> nodes, Map<String, int[]> counts,
                                     Map<String, Integer> pend, Map<String, Integer> ghostCount) {
        Node parent = root;
        for (int i = 0; i < parts.size(); i++) {
            String k = Hierarchy.key(parts.subList(0, i + 1));
            Node n = nodes.get("F" + k);
            if (n == null) {
                int[] c = counts.getOrDefault(k, new int[3]);
                Audit.Verdict v = Audit.fromCounts(c[0], c[1], c[2]);
                Integer pCount = pend.get(k);
                Integer gCount = ghostCount.get(k);
                String name = parts.get(i);
                Node.FolderMeta meta = new Node.FolderMeta(name, "Cấp " + (i + 1), c[0] + " API", v.summary(),
                        pCount != null && pCount > 0 ? pCount + " chờ" : null,
                        gCount != null && gCount > 0 ? gCount + " đã xóa" : null);
                n = new Node(Node.Kind.FOLDER, Hierarchy.join(parts.subList(0, i + 1)),
                        name + " · " + c[0] + " API · " + v.summary(), v.level(), "F" + k, i + 1, meta);
                nodes.put(n.key, n);
                parent.add(n);
            }
            parent = n;
        }
    }

    /**
     * V_16.15: branches that hold nothing but one other branch are written on the row of that branch ("A > B > C"). A top
     * branch keeps its own row (it carries the frame). The row is the deepest branch; the names before it stay clickable.
     */
    private static void joinChains(Node top, Set<String> own, Map<Object, Node> nodes) {
        for (int i = 0; i < top.getChildCount(); i++) {
            Node first = (Node) top.getChildAt(i);
            Node last = first;
            List<String> chain = new ArrayList<>();
            while (last.getChildCount() == 1 && !own.contains(String.valueOf(last.key).substring(1))) {
                chain.add((String) last.payload);
                last = (Node) last.getChildAt(0);
            }
            if (last != first) {
                chain.add((String) last.payload);
                last.removeFromParent();
                top.remove(i);
                top.insert(last, i);
                last.setChain(chain);
                for (String part : chain) {
                    nodes.put("F" + Hierarchy.key(part), last);
                }
            }
            joinChains(last, own, nodes);
        }
    }

    /** Key of the APIS bucket of a folder key ("F..." -> "A..."). */
    static String bucketKey(Object folderKey) {
        return "A" + String.valueOf(folderKey).substring(1);
    }

    /**
     * Puts the rows of a branch in order, top down: its own APIs (and "Nhóm" rows) first, in a row of their own
     * ("API của nhánh") when the user wants that and the branch also has sub-branches, then the rows about missing and
     * deleted APIs, then the sub-branches. Collects the rows to open.
     */
    private void layoutFolder(Node folder, boolean parentOpen, Map<Object, Node> nodes, Map<Node, List<Node>> ownApis,
                              Map<Node, Node> ghostRows, Set<String> heldFolderKeys, List<Node> expand) {
        boolean closed = collapsed.contains(folder.key);
        for (String part : folder.chain()) {
            closed |= collapsed.contains("F" + Hierarchy.key(part));
        }
        if (closed && heldFolderKeys.contains(folder.key)) {
            // a browser is waiting for an answer in here
            closed = false;
            collapsed.remove(folder.key);
            folder.chain().forEach(part -> collapsed.remove("F" + Hierarchy.key(part)));
        }
        boolean folderOpen = parentOpen && (focusPath != null || !closed);
        if (folderOpen) {
            expand.add(folder);
        }
        List<Node> apis = ownApis.getOrDefault(folder, List.of());
        Node ghostRow = ghostRows.get(folder);
        List<Node> subfolders = new ArrayList<>();
        for (int i = 0; i < folder.getChildCount(); i++) {
            subfolders.add((Node) folder.getChildAt(i));
        }
        folder.removeAllChildren();
        Node apiParent = folder;
        boolean apisOpen = folderOpen;
        if (engine.config().treeApiRow && !apis.isEmpty() && !subfolders.isEmpty()) {
            Node bucket = apisBucket(folder, apis);
            nodes.put(bucket.key, bucket);
            folder.add(bucket);
            boolean hasDirectHeld = apis.stream().anyMatch(x -> x.kind == Node.Kind.HELD_PENDING);
            if (hasDirectHeld) {
                collapsed.remove(bucket.key);
            }
            apisOpen = folderOpen && (hasDirectHeld || !collapsed.contains(bucket.key));
            if (apisOpen) {
                expand.add(bucket);
            }
            apiParent = bucket;
        }

        // Group visual clusters inside this branch's API area (never modifying branch paths)
        String branchPath = folder.payload instanceof String s ? s : "";
        List<themythofcrawl.model.GroupCluster> branchClusters = engine.clustersInBranch(branchPath);
        Set<Integer> clusteredGids = new HashSet<>();
        if (!branchClusters.isEmpty() && !apis.isEmpty()) {
            Map<Integer, Node> byGid = new LinkedHashMap<>();
            for (Node n : apis) {
                if (n.payload instanceof ApiGroup g) {
                    byGid.put(g.gid(), n);
                }
            }
            for (themythofcrawl.model.GroupCluster cl : branchClusters) {
                List<Node> members = new ArrayList<>();
                for (int gid : cl.gids()) {
                    Node member = byGid.get(gid);
                    if (member != null && clusteredGids.add(gid)) {
                        members.add(member);
                    }
                }
                if (!members.isEmpty()) {
                    Node clNode = clusterNode(folder, cl, members);
                    nodes.put(clNode.key, clNode);
                    apiParent.add(clNode);
                    boolean clOpen = apisOpen && !cl.collapsed();
                    if (clOpen) {
                        expand.add(clNode);
                    }
                    for (Node m : members) {
                        if (clOpen && expanded.contains(m.key) && !look.compact()) {
                            fillGroup(m, nodes);
                            expand.add(m);
                        } else {
                            later(m);
                        }
                        clNode.add(m);
                    }
                }
            }
        }

        for (Node n : apis) {
            if (n.payload instanceof ApiGroup g && clusteredGids.contains(g.gid())) {
                continue;
            }
            if (n.kind == Node.Kind.GROUP) {
                if (apisOpen && expanded.contains(n.key) && !look.compact()) {
                    fillGroup(n, nodes);
                    expand.add(n);
                } else {
                    later(n);
                }
            }
            apiParent.add(n);
        }
        for (Node missRow : new Node[] {missingRows.get(folder), serverRows.get(folder)}) {
            if (missRow == null) {
                continue;
            }
            if (folderOpen && expanded.contains(missRow.key)) {
                fillMissing(missRow, nodes);
                expand.add(missRow);
            } else {
                missRow.lazy();
            }
            folder.add(missRow);
        }
        if (ghostRow != null) {
            if (folderOpen && expanded.contains(ghostRow.key)) {
                fillGhosts(ghostRow, nodes);
                expand.add(ghostRow);
            } else {
                ghostRow.lazy();
            }
            folder.add(ghostRow);
        }
        for (Node sub : subfolders) {
            folder.add(sub);
            layoutFolder(sub, folderOpen, nodes, ownApis, ghostRows, heldFolderKeys, expand);
        }
    }

    private static Node clusterNode(Node folder, themythofcrawl.model.GroupCluster cl, List<Node> members) {
        List<ApiGroup> gs = new ArrayList<>(members.size());
        int pending = 0;
        for (Node n : members) {
            ApiGroup g = (ApiGroup) n.payload;
            gs.add(g);
            if (g.pending()) {
                pending++;
            }
        }
        Audit.Verdict v = Audit.branch(gs);
        String count = gs.size() + " API";
        Node.FolderMeta meta = new Node.FolderMeta(cl.name(), "Nhóm", count, v.summary(),
                pending > 0 ? pending + " chờ" : null, null);
        return new Node(Node.Kind.CLUSTER, cl, "[Nhóm] " + cl.name() + " · " + count, v.level(),
                "C" + cl.id(), folder.depth, meta);
    }

    private static Node apisBucket(Node folder, List<Node> apis) {
        List<ApiGroup> gs = new ArrayList<>(apis.size());
        int pending = 0;
        int held = 0;
        for (Node n : apis) {
            if (n.payload instanceof ApiGroup g) {
                gs.add(g);
                if (g.pending()) {
                    pending++;
                }
            } else if (n.kind == Node.Kind.HELD_PENDING) {
                held++;
                pending++;
            }
        }
        Audit.Verdict v = Audit.branch(gs);
        String count = gs.size() + " API" + (held > 0 ? " · " + held + " chờ duyệt" : "");
        Node.FolderMeta meta = new Node.FolderMeta("API của nhánh", null, count, v.summary(),
                pending > 0 ? pending + " chờ" : null, null);
        return new Node(Node.Kind.APIS, folder.payload, "API của nhánh · " + count + " · " + v.summary(), v.level(),
                bucketKey(folder.key), folder.depth, meta);
    }

    /** The APIs held by an {@link Node.Kind#APIS} bucket or {@link Node.Kind#CLUSTER} node. */
    public static List<ApiGroup> directGroups(Node bucket) {
        List<ApiGroup> out = new ArrayList<>();
        if (bucket != null) {
            for (int i = 0; i < bucket.getChildCount(); i++) {
                if (bucket.getChildAt(i) instanceof Node c) {
                    if (c.payload instanceof ApiGroup g) {
                        out.add(g);
                    } else if (c.kind == Node.Kind.CLUSTER) {
                        out.addAll(directGroups(c));
                    }
                }
            }
        }
        return out;
    }

    private void loadChildren(Node n) {
        if (n.kind == Node.Kind.GROUP) {
            fillGroup(n, null);
        } else if (n.kind == Node.Kind.GHOSTS) {
            fillGhosts(n, null);
        } else if (n.kind == Node.Kind.MISSINGS) {
            fillMissing(n, null);
        }
        model.nodeStructureChanged(n);
    }

    @SuppressWarnings("unchecked")
    private void fillMissing(Node n, Map<Object, Node> nodes) {
        n.removeAllChildren();
        for (themythofcrawl.project.ProjectData.Row r : (List<themythofcrawl.project.ProjectData.Row>) n.payload) {
            String label = r.fromServer() ? r.method + " " + Text.shortPath(r.path, 70) + " · " + r.note
                    : (r.stt.isEmpty() ? "" : r.stt + ". ") + r.method + " " + Text.shortPath(r.path, 60) + " · chưa gọi";
            Node c = new Node(Node.Kind.MISSING, r, label, AuditLevel.NONE, "MI" + r.id, 0);
            n.add(c);
            if (nodes != null) {
                nodes.put(c.key, c);
            }
        }
        n.loaded = true;
    }

    @SuppressWarnings("unchecked")
    private void fillGhosts(Node n, Map<Object, Node> nodes) {
        n.removeAllChildren();
        List<PlacementBook.Record> recs = new ArrayList<>((List<PlacementBook.Record>) n.payload);
        recs.sort(Comparator.comparing((PlacementBook.Record r) -> Text.nz(r.path)).thenComparing(r -> Text.nz(r.method)));
        for (PlacementBook.Record r : recs) {
            String label = r.method + " " + Text.shortPath(Text.nz(r.path), 60) + " · xóa " + r.deleted
                    + " lần (lần cuối " + (r.deletedAt == null ? "-" : r.deletedAt) + ") · gặp " + r.seen + " lần"
                    + (r.lastFoundAt != null ? " · lần cuối gặp tại " + r.lastFoundAt : "");
            Node c = new Node(Node.Kind.GHOST, r, label, AuditLevel.NONE, "GHO" + r.key, 0);
            n.add(c);
            if (nodes != null) {
                nodes.put(c.key, c);
            }
        }
        n.loaded = true;
    }

    private void fillGroup(Node n, Map<Object, Node> nodes) {
        ApiGroup g = (ApiGroup) n.payload;
        n.removeAllChildren();
        PlaceHint h = g.placeHint();
        List<Node> kids = new ArrayList<>();
        if (h != null) {
            kids.add(new Node(Node.Kind.PLACE, new Object[] {g, h.old(), "old"}, "Vị trí cũ (giữ chỗ): " + h.old()
                    + " · đang đặt ở đây" + (h.oldMissing() ? " · nhánh cũ đã bị xóa nên được tạo lại" : ""),
                    AuditLevel.NONE, "P" + g.gid() + "old", 0));
            kids.add(new Node(Node.Kind.PLACE, new Object[] {g, h.found(), "found"}, "Vừa gặp tại: " + h.found()
                    + " · chuột phải để chuyển sang đây", AuditLevel.NONE, "P" + g.gid() + "found", 0));
        }
        kids.add(new Node(Node.Kind.ORIG, new Object[] {g, g.origResult()}, resultLabel(g, g.origResult()),
                Audit.level(g, g.origResult()), "O" + g.gid(), 0));
        for (RoleResult r : g.results()) {
            kids.add(new Node(Node.Kind.ROLE, new Object[] {g, r}, resultLabel(g, r), Audit.level(g, r),
                    "R" + g.gid() + "/" + r.roleKey(), 0));
        }
        for (Node k : kids) {
            n.add(k);
            if (nodes != null) {
                nodes.put(k.key, k);
            }
        }
        n.loaded = true;
    }

    // ------------------------------------------------------------------ selection
    public Node selectedNode() {
        TreePath p = tree.getSelectionPath();
        return p == null ? null : (Node) p.getLastPathComponent();
    }

    public int selectionCount() {
        return tree.getSelectionCount();
    }

    /** The API of a GROUP / ORIG / ROLE / PLACE row. */
    public static themythofcrawl.core.ProxyInterceptQueue.PendingRequest heldOf(Node n) {
        if (n == null || n.kind != Node.Kind.HELD_PENDING) {
            return null;
        }
        return n.payload instanceof themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr ? pr : null;
    }

    public static ApiGroup groupOf(Node n) {
        if (n == null) {
            return null;
        }
        if (n.payload instanceof ApiGroup g) {
            return g;
        }
        if (n.payload instanceof Object[] arr && arr.length > 0 && arr[0] instanceof ApiGroup g) {
            return g;
        }
        return null;
    }

    /** APIs of every selected row (a folder brings all its APIs; a cluster brings its member APIs). */
    public List<ApiGroup> selectedGroups() {
        Set<ApiGroup> out = new LinkedHashSet<>();
        TreePath[] paths = tree.getSelectionPaths();
        if (paths != null) {
            for (TreePath p : paths) {
                Node n = (Node) p.getLastPathComponent();
                if (n.kind == Node.Kind.ROOT) {
                    if (focusPath == null) {
                        out.addAll(engine.groups());
                    } else {
                        for (ApiGroup g : engine.groups()) {
                            if (matchesFocus(g.branch())) {
                                out.add(g);
                            }
                        }
                    }
                } else if (n.kind == Node.Kind.FOLDER) {
                    out.addAll(engine.groupsUnder(n.branch()));
                } else if (n.kind == Node.Kind.APIS || n.kind == Node.Kind.CLUSTER) {
                    out.addAll(directGroups(n));
                } else {
                    ApiGroup g = groupOf(n);
                    if (g != null) {
                        out.add(g);
                    }
                }
            }
        }
        return new ArrayList<>(out);
    }

    /**
     * Live Proxy-held {@code [CHỜ DUYỆT]} requests matching the current tree selection
     * (direct HELD_PENDING rows, or all held requests inside selected FOLDER / APIS / ROOT nodes).
     */
    public List<themythofcrawl.core.ProxyInterceptQueue.PendingRequest> selectedHeld() {
        Map<Long, themythofcrawl.core.ProxyInterceptQueue.PendingRequest> out = new LinkedHashMap<>();
        TreePath[] paths = tree.getSelectionPaths();
        if (paths == null || paths.length == 0) {
            return List.of();
        }
        List<themythofcrawl.core.ProxyInterceptQueue.PendingRequest> allPending = engine.proxyQueue().pending();
        if (allPending.isEmpty()) {
            return List.of();
        }
        for (TreePath p : paths) {
            Node n = (Node) p.getLastPathComponent();
            if (n.kind == Node.Kind.HELD_PENDING) {
                themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr = heldOf(n);
                if (pr != null) {
                    out.put(pr.id(), pr);
                }
            } else if (n.kind == Node.Kind.ROOT) {
                for (var pr : allPending) {
                    if (matchesFocus(Hierarchy.normalize(pr.branchName()))) {
                        out.put(pr.id(), pr);
                    }
                }
            } else if (n.kind == Node.Kind.FOLDER) {
                String normPref = Hierarchy.normalize(n.branch());
                for (var pr : allPending) {
                    String bn = Hierarchy.normalize(pr.branchName());
                    if (Hierarchy.matchesPrefix(bn, normPref)) {
                        out.put(pr.id(), pr);
                    }
                }
            } else if (n.kind == Node.Kind.APIS && n.payload instanceof String exact) {
                String normExact = Hierarchy.normalize(exact);
                for (var pr : allPending) {
                    if (Hierarchy.same(Hierarchy.normalize(pr.branchName()), normExact)) {
                        out.put(pr.id(), pr);
                    }
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Branch of the selected row (a folder / its API bucket / cluster, held request, or the branch of the selected API). */
    public String selectedBranch() {
        Node n = selectedNode();
        if (n == null) {
            return null;
        }
        return branchOf(n);
    }

    /** The branch a row belongs to (a branch row: the branch it stands for); null for the root row. */
    static String branchOf(Node n) {
        if (n.kind == Node.Kind.FOLDER) {
            return n.branch();
        }
        if (n.kind == Node.Kind.APIS) {
            return (String) n.payload;
        }
        if (n.kind == Node.Kind.HELD_PENDING) {
            var pr = heldOf(n);
            return pr != null ? pr.branchName() : null;
        }
        if (n.kind == Node.Kind.CLUSTER && n.payload instanceof themythofcrawl.model.GroupCluster cl) {
            return cl.branchPath();
        }
        ApiGroup g = groupOf(n);
        if (g != null) {
            return g.branch();
        }
        Node f = n.folder();
        return f == null ? null : f.branch();
    }

    /** The branches of every picked row, for "Đang làm"; empty when the root row is picked or nothing is. */
    List<String> selectedBranches() {
        List<String> out = new ArrayList<>();
        TreePath[] paths = tree.getSelectionPaths();
        for (TreePath p : paths == null ? new TreePath[0] : paths) {
            String b = p.getLastPathComponent() instanceof Node n && n.kind != Node.Kind.ROOT ? branchOf(n) : null;
            if (b == null) {
                return List.of();
            }
            out.add(b);
        }
        return out;
    }

    public void selectGroup(ApiGroup g) {
        Node n = g == null ? null : branchRows.get("G" + g.gid());
        if (n != null && n.payload == g && n.getRoot() == model.getRoot()) {
            TreePath p = new TreePath(n.getPath());
            tree.setSelectionPath(p);
            tree.scrollPathToVisible(p);
        }
    }

    /** Selects and scrolls to a folder node matching {@code branchPath}, returning true if found. */
    public boolean selectBranchPath(String branchPath) {
        if (branchPath == null || branchPath.isBlank()) {
            return false;
        }
        Node n = rowOfBranch(Hierarchy.key(branchPath));
        if (n == null) {
            return false;
        }
        boolean changed = n.pickPart(partOf(n, branchPath));
        TreePath p = new TreePath(n.getPath());
        boolean was = tree.isPathSelected(p);
        tree.setSelectionPath(p);
        if (changed && was && tree instanceof Rows r) {
            r.otherPart(p);
        }
        tree.scrollPathToVisible(p);
        return true;
    }

    /** The row of a branch, by its {@link Hierarchy#key}: its own row, or the row of the chain it is written on. */
    Node rowOfBranch(String key) {
        return branchRows.get("F" + key);
    }

    private static String partOf(Node n, String branchPath) {
        for (String part : n.chain()) {
            if (Hierarchy.same(part, branchPath)) {
                return part;
            }
        }
        return null;
    }

    /** Open (true) or close every folder (and every "API của nhánh" bucket and cluster). */
    public void expandFolders(boolean open) {
        if (open) {
            collapsed.clear();
            for (int i = 0; i < tree.getRowCount(); i++) {
                Node n = (Node) tree.getPathForRow(i).getLastPathComponent();
                if (n.kind == Node.Kind.ROOT || n.kind == Node.Kind.FOLDER
                        || n.kind == Node.Kind.APIS || n.kind == Node.Kind.CLUSTER) {
                    tree.expandRow(i);
                }
            }
        } else {
            expanded.clear();
            for (int i = tree.getRowCount() - 1; i > 0; i--) {
                tree.collapseRow(i);
            }
        }
    }

    // ------------------------------------------------------------------ chips
    /** {Chip, ApiGroup} under the mouse on an API row, else null. */
    public Object[] chipAt(int x, int y) {
        TreePath path = tree.getPathForLocation(x, y);
        if (path == null || !(path.getLastPathComponent() instanceof Node n) || n.kind != Node.Kind.GROUP) {
            return null;
        }
        ApiGroup g = (ApiGroup) n.payload;
        Rectangle b = tree.getPathBounds(path);
        if (b == null) {
            return null;
        }
        if (tree.getCellRenderer() instanceof TreeRenderer r) {
            Chip c = r.hitTestChip(tree, n, tree.getRowForPath(path), x - b.x);
            return c != null ? new Object[] {c, g} : null;
        }
        return null;
    }

    public static Collection<ApiGroup> none() {
        return List.of();
    }
}
