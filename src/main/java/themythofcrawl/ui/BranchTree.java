package themythofcrawl.ui;

import java.awt.Cursor;
import java.awt.Rectangle;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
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
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.model.RoleResult;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.ui.kit.ThemedTree;

/**
 * The branches of the workspace. Rebuilt from the engine when something changed, keeping what was open and selected.
 * Several rows can be selected (Ctrl / Shift + click).
 *
 * <p>V_16.23: the same class shows the list of branches ({@link #side}: left on "Theo nhánh" and "Bảng API", and {@link #forPicking})
 * and the APIs under headings ({@link #sections}: one heading for each branch that holds something of its own, its APIs flat below it,
 * the accounts of an API below the API, read when it is opened).
 */
public final class BranchTree {
    public enum Chip {
        COPY, EXCEL, DUP, QA, BUG, VERDICT, SERVER, MORE,
        /** V_16.23: at the end of the row the mouse is on, or of the one that is picked. */
        SEND, MOVE, MENU,
        /** The squares of the roles: only words about them, nothing happens on a click. */
        ROLES;

        /** Shown only on the row the mouse is on: a click counts when the user could see it. */
        boolean hidden() {
            return this == COPY || this == SEND || this == MOVE || this == MENU;
        }
    }

    /** Clicks on the copy glyph / [Excel #STT] / duplicate badge [#n/m] of an API row. */
    public interface ChipHandler {
        void chip(Chip chip, ApiGroup g, JTree tree, int x, int y);
    }

    static final String ALL = "Tất cả nhánh";

    private final Engine engine;
    /** V_16.15: how the rows look (lanes, tints, greys); null only for a tree without an engine. */
    private final BranchColorPainter look;
    public final JTree tree;
    public final DefaultTreeModel model;
    /** Rows whose key is made of the key of a branch: the branch, its APIs, the deleted ones, the missing ones, those only on the server. */
    private static final List<String> BRANCH_KEYS = List.of("F", "A", "GH", "MS", "SV", "ST");

    private Set<Object> collapsed = new HashSet<>();
    private Set<Object> expanded = new HashSet<>();
    /** V_16.23: the two sets above are those of another tree, which looks after them. */
    private boolean borrowed;
    private boolean restoring;
    private ChipHandler chips;
    private BiConsumer<List<ApiGroup>, String> moveHandler;
    /** Only these branches; empty = all of them. */
    private List<String> focus = List.of();
    /** Branches that got another name since the last {@link #rebuild}: old and new, one after the other. */
    private final List<String[]> renames = new ArrayList<>();
    private boolean focusRecursive;
    private boolean showApis = true;
    /** V_16.23: rows for the requests that wait at the proxy; without them the number of the branch says so. */
    private boolean showHeld = true;
    /** V_16.23: only branches with these letters in their name, "" = all; without accents, in lower case. */
    private String wanted = "";
    /** What the user opened (true) and closed while letters are looked for: forgotten together with them. */
    private final Map<Object, Boolean> meanwhile = new HashMap<>();
    /** Every branch there is, also the ones that are not shown now. */
    private Set<String> known = Set.of();
    /** Branches that hold nothing but one other branch stand on the row of that one. */
    private boolean chains = true;
    /** V_16.15: only branches, to pick one of them: their number of APIs, and what {@link #said} says about some. */
    private boolean picking;
    private Map<String, String> said = Map.of();
    private Runnable rebuilt = () -> { };
    /** V_16.24: only APIs of this kind, null = all of them. */
    private ApiLook kind;
    /** The next {@link #rebuild} asks the filter anew: what was picked does not stay because of that. */
    private boolean anew;
    /** V_16.24: while something is filtered, every API that lies right in a branch; a heading speaks for all of them. */
    private Map<Object, List<ApiGroup>> lying = Map.of();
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
        Node root = new Node(Node.Kind.ROOT, "", ALL, AuditLevel.NONE, "ROOT", 0);
        model = new DefaultTreeModel(root);
        tree = new Rows(model, new TreeRenderer(engine));
        ((ThemedTree) tree).rowHeight(themythofcrawl.ui.theme.Theme.ROW_TREE);
        tree.setLargeModel(true);
        look = engine == null ? null : new BranchColorPainter(engine);
        if (look != null) {
            // V_16.15: lanes, frames and row heights, see BranchColorPainter
            tree.setShowsRootHandles(false);
            tree.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 8, 8, 0));
            look.install((ThemedTree) tree);
            RowSize.follow(tree, ((ThemedTree) tree)::remeasure);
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
                if (!restoring && wants()) {
                    meanwhile.put(((Node) e.getPath().getLastPathComponent()).key, true);
                } else if (!restoring) {
                    Node n = (Node) e.getPath().getLastPathComponent();
                    collapsed.remove(n.key);
                    for (String part : n.chain()) {
                        collapsed.remove("F" + Hierarchy.key(part));
                    }
                    expanded.add(n.key);
                    if (n.kind == Node.Kind.CLUSTER && n.payload instanceof themythofcrawl.model.GroupCluster cl && cl.collapsed()) {
                        cl.setCollapsed(false);
                    }
                    if (engine != null && engine.config().treeAccordion && n.kind == Node.Kind.FOLDER && !look.sections()) {
                        TreePath opened = e.getPath();
                        SwingUtilities.invokeLater(() -> collapseSiblings(opened));
                    }
                }
            }

            @Override
            public void treeCollapsed(TreeExpansionEvent e) {
                if (!restoring && wants()) {
                    meanwhile.put(((Node) e.getPath().getLastPathComponent()).key, false);
                } else if (!restoring) {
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
                if (z != null && (seen || !((Chip) z[0]).hidden())) {
                    chips.chip((Chip) z[0], (ApiGroup) z[1], tree, e.getX(), e.getY());
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                hover(e.getX(), e.getY());
                tree.setCursor(Cursor.getPredefinedCursor(chipAt(e.getX(), e.getY()) != null ? Cursor.HAND_CURSOR
                        : Cursor.DEFAULT_CURSOR));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover(-1, -1);
            }
        };
        tree.addMouseListener(chipMouse);
        tree.addMouseMotionListener(chipMouse);
        // the wheel moves the rows under a mouse that stands still
        tree.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentMoved(java.awt.event.ComponentEvent e) {
                hover(-1, -1);
            }
        });
    }

    /** True when what stands at the end of the row could be seen before the button of the mouse went down. */
    private boolean seen;

    /** The row at this place is the one under the mouse from now on; outside every row = none is. */
    private void hover(int x, int y) {
        int row = y < 0 ? -1 : rowAt(y), was = look == null ? row : look.hovered();
        if (look == null || !look.hover(row)) {
            return;
        }
        for (int r : new int[] {was, row}) {
            if (r >= 0) {
                ((ThemedTree) tree).repaintRow(tree.getPathForRow(r));
            }
        }
    }

    private int rowAt(int y) {
        int row = tree.getClosestRowForLocation(0, y);
        Rectangle b = row < 0 ? null : tree.getRowBounds(row);
        return b != null && y >= b.y && y < b.y + b.height ? row : -1;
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
     * The list of branches beside the APIs: every branch on a row of its own with its number of APIs at the right, "Tất cả nhánh" on top,
     * nothing to scroll sideways. {@code apis}: every API on one row of its own too; {@code held}: every request that waits. The caller
     * rebuilds.
     */
    void side(boolean apis, boolean held) {
        showApis = apis;
        showHeld = held;
        look.whole(true);
        chains = false;
        tree.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 0, 8, 0));
        tree.setRootVisible(true);
        ((ThemedTree) tree).setFits(true);
        ((ThemedTree) tree).remeasure();
    }

    /** V_16.23: what is open here is open in the other list too: the two pages show the same list. */
    void opensWith(BranchTree other) {
        collapsed = other.collapsed;
        expanded = other.expanded;
        borrowed = true;
    }

    /** V_16.23: only the branches with this in their name, and the way to them. */
    void want(String letters) {
        String now = Commands.fold(Text.nz(letters).trim());
        if (!now.equals(wanted)) {
            wanted = now;
            meanwhile.clear();
            rebuild(engine.config().showGhosts);
        }
    }

    boolean wants() {
        return !wanted.isEmpty();
    }

    /** V_16.23: there is such a branch, whether it has a row now or not. */
    boolean knows(String path) {
        return known.contains(Hierarchy.key(path));
    }

    /** V_16.24: the branches on the same level as this one, itself among them, in the order of the list; "" = the uppermost ones. */
    List<String> beside(String path) {
        Node n = path.isEmpty() ? null : rowOfBranch(Hierarchy.key(path)), in = n == null || !(n.getParent() instanceof Node p) ? (Node) model.getRoot() : p;
        List<String> l = new ArrayList<>();
        for (int i = 0; i < in.getChildCount(); i++) {
            if (in.getChildAt(i) instanceof Node c && c.kind == Node.Kind.FOLDER) {
                l.add(c.branch());
            }
        }
        return l;
    }

    /** The first branch with the letters that are looked for in its name; null = none. */
    String firstWanted() {
        for (int i = 0; wants() && i < tree.getRowCount(); i++) {
            if (tree.getPathForRow(i).getLastPathComponent() instanceof Node n && n.kind == Node.Kind.FOLDER && isWanted(Hierarchy.leaf(n.branch()))) {
                return n.branch();
            }
        }
        return null;
    }

    private boolean isWanted(String name) {
        return Commands.fold(name).contains(wanted);
    }

    /** V_16.23: the heading of this branch is open from now on. The caller rebuilds. */
    void openHeading(String path) {
        collapsed.remove("F" + Hierarchy.key(path));
    }

    /** The APIs under headings, on the columns of {@link TreeColumns}. The caller rebuilds. */
    void sections() {
        look.sections(true);
        chains = false;
        tree.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 8, 0));
        tree.setRootVisible(false);
        ((ThemedTree) tree).setFits(true);
        TreeColumns.enable(tree);
        ((ThemedTree) tree).remeasure();
    }

    /** The accounts of an API are read when it is opened; in the list of branches they are not shown, they stand beside it. */
    private void later(Node api) {
        if (look.sections()) {
            api.lazy();
        } else {
            api.loaded = true;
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
            int row = rowAt(e.getY());
            seen = look == null || row >= 0 && (look.hovered() == row || getSelectionCount() == 1 && isRowSelected(row));
            hover(e.getX(), e.getY());
            TreePath p = getPathForLocation(e.getX(), e.getY());
            Node n = p != null && p.getLastPathComponent() instanceof Node x && x.chain().size() > 1 ? x : null;
            boolean was = n != null && isPathSelected(p);
            boolean changed = n != null && n.pickPart(partAt(e.getX(), e.getY()));
            super.processMouseEvent(e);
            if (changed && was && isPathSelected(p)) {
                otherPart(p);
            }
        }

        /** V_16.24: on the number at the right, how far the branch is; elsewhere its whole path. */
        @Override
        public String getToolTipText(MouseEvent e) {
            int row = look == null ? -1 : rowAt(e.getY());
            return row >= 0 && getPathForRow(row).getLastPathComponent() instanceof Node n && look.onProgress(this, n, e.getX()) ? look.progressOf(n).says() : super.getToolTipText(e);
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

    /** Only this branch, with the ones below it or without; null = every branch. */
    public void setFocus(String path, boolean recursive) {
        setFocus(path == null || path.isBlank() ? List.of() : List.of(path), recursive);
    }

    /** V_16.23: only these branches; none = all of them. */
    void setFocus(List<String> paths, boolean recursive) {
        focus = paths.stream().map(Hierarchy::normalize).distinct().toList();
        focusRecursive = recursive;
        anew = true;
        rebuild(engine.config().showGhosts);
    }

    /** V_16.24: only the APIs of this kind, null = every one. Requests that wait for an answer always stay: a browser stands still because of them. */
    void setKind(ApiLook k) {
        if (kind != k) {
            kind = k;
            anew = true;
            rebuild(engine.config().showGhosts);
        }
    }

    ApiLook kind() {
        return kind;
    }

    /** There is a row for this API, in an open branch or in a closed one. */
    boolean has(ApiGroup g) {
        return branchRows.get("G" + g.gid()) instanceof Node n && n.payload == g;
    }

    public void clearFocus() {
        if (!focus.isEmpty()) {
            focusRecursive = false;
            setFocus(List.of(), false);
        }
    }

    /** The one branch that is shown; null when it is all of them, or several. */
    public String focusPath() {
        return focus.size() == 1 ? focus.get(0) : null;
    }

    List<String> focus() {
        return focus;
    }

    /** V_16.21: a branch has another name now: what is open, picked or looked at in it stays so when the tree is built again. */
    void renamed(String from, String to) {
        String[] r = {Hierarchy.key(from), Hierarchy.key(to)};
        for (Set<Object> keys : borrowed ? List.<Set<Object>>of() : List.of(collapsed, expanded)) {
            List<Object> was = List.copyOf(keys);
            keys.clear();
            was.forEach(k -> keys.add(renamedKey(k, r)));
        }
        focus = focus.stream().map(p -> Hierarchy.replacePrefix(p, from, to)).toList();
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

    /** The APIs that are being dragged; none = something else is. */
    static List<ApiGroup> dragged(Transferable t) {
        try {
            return t.getTransferData(DragPayload.FLAVOR) instanceof DragPayload dp ? dp.groups : List.of();
        } catch (UnsupportedFlavorException | java.io.IOException | RuntimeException e) {
            return List.of();
        }
    }

    /** At least one of them is in another branch now. */
    static boolean moves(List<ApiGroup> groups, String target) {
        String to = Hierarchy.key(target);
        return groups.stream().anyMatch(g -> !Hierarchy.key(g.branch()).equals(to));
    }

    /** Dropped on a branch, in this list or on its pin. */
    void take(List<ApiGroup> groups, String target) {
        if (moveHandler != null) {
            moveHandler.accept(groups, target);
        } else {
            engine.moveToPath(groups, target, "kéo thả");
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
            List<ApiGroup> groups = dragged(support.getTransferable());
            return moves(groups, target);
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) {
                return false;
            }
            String target = resolveTargetBranch(support);
            List<ApiGroup> groups = dragged(support.getTransferable());
            if (target == null || groups.isEmpty()) {
                return false;
            }
            take(groups, target);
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
            if ((n.kind == Node.Kind.FOLDER || n.kind == Node.Kind.APIS || n.kind == Node.Kind.STATICS) && n.payload instanceof String s) {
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

    public static String resultLabel(ApiGroup g, RoleResult r) {
        Object st = r.status() != null ? r.status() : r.state();
        String len = r.length() != null ? r.length() + " B" : "-";
        return r.roleName() + " · " + st + " · " + len + " · " + Audit.badge(g, r);
    }

    private boolean matchesFocus(String branchPath) {
        return Hierarchy.within(focus, focusRecursive, branchPath);
    }

    /** True when a name of this path is looked for; {@code ways} gets the branches above that name. */
    private boolean leadsToWanted(String path, Set<String> ways) {
        List<String> parts = Hierarchy.split(path);
        boolean any = false;
        for (int i = 0; i < parts.size(); i++) {
            if (isWanted(parts.get(i))) {
                any = true;
                for (int up = 1; up <= i; up++) {
                    ways.add(Hierarchy.key(parts.subList(0, up)));
                }
            }
        }
        return any;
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
        // nobody wants a row to go away while he works on it: it was sent, and is no longer "Chưa gửi"
        Set<ApiGroup> kept = kind == null || anew ? Set.of() : Set.copyOf(selectedGroups());
        anew = false;
        List<ApiGroup> allGroups = engine.groups();
        List<ApiGroup> groups = focus.isEmpty() ? allGroups
                : allGroups.stream().filter(g -> matchesFocus(g.branch())).toList();
        List<ApiGroup> shown = kind == null ? groups : groups.stream().filter(g -> kind.is(g) || kept.contains(g)).toList();
        lying = kind == null ? Map.of() : groups.stream().collect(java.util.stream.Collectors.groupingBy(g -> "F" + Hierarchy.key(g.branch())));
        List<Branch> branches = engine.branches();
        Map<String, int[]> counts = Audit.prefixCounts(groups);
        Map<String, Integer> pend = new HashMap<>(), needsAll = new HashMap<>(), needsOwn = new HashMap<>();
        for (ApiGroup g : groups) {
            boolean needs = g.pending() || Audit.level(g).flagged();
            if (!needs) {
                continue;
            }
            List<String> parts = Hierarchy.split(g.branch());
            for (int i = 1; i <= parts.size(); i++) {
                String k = Hierarchy.key(parts.subList(0, i));
                needsAll.merge(k, 1, Integer::sum);
                if (g.pending()) {
                    pend.merge(k, 1, Integer::sum);
                }
            }
            needsOwn.merge(Hierarchy.key(g.branch()), 1, Integer::sum);
        }
        List<themythofcrawl.core.ProxyInterceptQueue.PendingRequest> heldPending = picking ? List.of() : engine.proxyQueue().pending();
        Set<String> heldFolderKeys = new HashSet<>(), waitsHere = new HashSet<>();
        for (themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr : heldPending) {
            String bPath = Hierarchy.normalize(pr.branchName());
            if (!matchesFocus(bPath)) {
                continue;
            }
            List<String> parts = Hierarchy.split(bPath);
            for (int i = 1; i <= parts.size(); i++) {
                String k = Hierarchy.key(parts.subList(0, i));
                pend.merge(k, 1, Integer::sum);
                needsAll.merge(k, 1, Integer::sum);
                heldFolderKeys.add("F" + k);
            }
            needsOwn.merge(Hierarchy.key(bPath), 1, Integer::sum);
            waitsHere.add(Hierarchy.key(bPath));
        }
        Map<String, List<PlacementBook.Record>> ghosts = new LinkedHashMap<>();
        Map<String, Integer> ghostCount = new HashMap<>();
        if (showGhosts && showHeld && kind == null) {          // beside the headings they stand there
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
        Node root = new Node(Node.Kind.ROOT, "", ALL, AuditLevel.NONE, "ROOT", 0,
                new Node.FolderMeta(ALL, null, String.valueOf(groups.size()), null, null, null));
        Map<Object, Node> nodes = new HashMap<>();
        nodes.put(root.key, root);
        List<Node> expand = new ArrayList<>();
        // every branch of the workspace, in the order of the tree: the colours of the clusters come from all of them,
        // so a branch keeps its colour when only a part of the tree is shown
        Set<String> all = allBranches(engine, allGroups);
        if (picking) {
            all.addAll(engine.knownPaths());
        }
        Set<String> there = new HashSet<>();
        all.forEach(p -> Hierarchy.levels(p).forEach(l -> there.add(Hierarchy.key(l))));
        known = there;
        // branches that hold something of their own (an API, a held request...): never written on the row of another one
        Set<String> own = new HashSet<>();
        for (ApiGroup g : allGroups) {
            own.add(Hierarchy.key(g.branch()));
        }
        for (themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr : heldPending) {
            own.add(Hierarchy.key(pr.branchName()));
        }
        Set<String> paths = new LinkedHashSet<>();
        Set<String> ways = new HashSet<>();                  // the branches above the ones that are looked for
        for (String p : all) {
            if (matchesFocus(p) && (wanted.isEmpty() || leadsToWanted(p, ways))) {
                paths.add(p);
            }
        }
        paths.addAll(focus);
        own.addAll(said.keySet());
        for (String p : paths) {
            ensureFolder(root, Hierarchy.split(p), nodes, counts, pend, ghostCount);
        }
        // A folder's own live HELD_PENDING items come FIRST, then regular APIs (and Visual Clusters), then ghosts, then sub-folders.
        Map<Node, List<Node>> ownApis = new LinkedHashMap<>();
        Map<Node, Node> ghostRows = new HashMap<>();
        for (themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr : showHeld ? heldPending : List.<themythofcrawl.core.ProxyInterceptQueue.PendingRequest>of()) {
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
                    "Chờ duyệt: " + pr.method() + " " + Text.shortPath(pr.path(), 48)
                            + (hostLbl.isEmpty() ? "" : ", " + hostLbl),
                    AuditLevel.WARN, "H" + pr.id(), 0);
            nodes.put(hn.key, hn);
            ownApis.computeIfAbsent(leaf, k -> new ArrayList<>()).add(hn);
        }
        for (ApiGroup g : showApis ? shown : List.<ApiGroup>of()) {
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
        Map<String, List<themythofcrawl.project.ProjectData.Row>> missing = ms == null || picking || kind != null ? Map.of() : ms.get();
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
        Map<String, List<themythofcrawl.project.ProjectData.Row>> srv = so == null || picking || kind != null ? null : so.get();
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
        for (Map.Entry<Object, Node> en : nodes.entrySet()) {
            Node n = en.getValue();
            if (n.kind == Node.Kind.FOLDER) {
                String k = String.valueOf(en.getKey()).substring(1), word = picking ? said.get(k) : null;
                n.needsOwn = picking ? 0 : needsOwn.getOrDefault(k, 0);
                n.needsAll = picking ? 0 : needsAll.getOrDefault(k, 0);
                n.waitsOwn = waitsHere.contains(k);
                n.waitsAll = heldFolderKeys.contains("F" + k);
                if (picking || !chains) {
                    // beside the APIs a number is enough: it is the same for every row
                    n.folderMeta = new Node.FolderMeta(n.folderMeta.name(), null, word != null ? word : picking ? n.folderMeta.countChip() : String.valueOf(counts.getOrDefault(k, new int[3])[0]),
                            null, null, null);
                }
            }
        }
        if (look != null && look.sections()) {
            flat(root, nodes, ownApis, ghostRows);
        } else if (chains && engine.config().treeChains) {
            for (Map<Node, ?> rows : List.of(ghostRows, missingRows, serverRows)) {
                rows.keySet().forEach(n -> own.add(String.valueOf(n.key).substring(1)));
            }
            for (int i = 0; i < root.getChildCount(); i++) {
                joinChains((Node) root.getChildAt(i), own, nodes);
            }
        }
        for (int i = 0; i < root.getChildCount(); i++) {
            layoutFolder((Node) root.getChildAt(i), true, nodes, ownApis, ghostRows, showHeld ? heldFolderKeys : Set.of(), expand, wanted.isEmpty() ? null : ways);
        }
        branchRows = nodes;
        if (look != null) {
            look.colours(all);
        }
        if (TreeColumns.enabled(tree)) {
            TreeColumns.listed(tree, engine.targets() != null && engine.targets().size() > 0);
            int deep = 0;
            for (Node n : nodes.values()) {
                deep = n.kind == Node.Kind.GROUP ? Math.max(deep, n.getLevel()) : deep;
            }
            TreeColumns.deepest(tree, deep);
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

    /** V_16.23: as if its row was clicked. */
    boolean selectHeld(long heldId) {
        if (!revealHeldNode(heldId)) {
            return false;
        }
        tree.setSelectionPath(new TreePath(findByKey((Node) model.getRoot(), "H" + heldId).getPath()));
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
                              Map<Node, Node> ghostRows, Set<String> heldFolderKeys, List<Node> expand, Set<String> ways) {
        boolean closed = collapsed.contains(folder.key);
        for (String part : folder.chain()) {
            closed |= collapsed.contains("F" + Hierarchy.key(part));
        }
        if (ways != null) {                                   // something is looked for: open as far as it is, and no further
            closed = !meanwhile.getOrDefault(folder.key, ways.contains(String.valueOf(folder.key).substring(1)));
        }
        if (closed && heldFolderKeys.contains(folder.key)) {
            // a browser is waiting for an answer in here
            closed = false;
            collapsed.remove(folder.key);
            folder.chain().forEach(part -> collapsed.remove("F" + Hierarchy.key(part)));
        }
        boolean folderOpen = parentOpen && !closed;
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
        if (engine.config().treeApiRow && !apis.isEmpty() && !subfolders.isEmpty() && !look.sections()) {
            Node bucket = apisBucket(folder, apis, null);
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
                    Node clNode = clusterNode(folder, cl, lying.containsKey(folder.key) ? lying.get(folder.key).stream().filter(g -> cl.gids().contains(g.gid())).toList()
                            : members.stream().map(n -> (ApiGroup) n.payload).toList());
                    nodes.put(clNode.key, clNode);
                    apiParent.add(clNode);
                    boolean clOpen = apisOpen && !cl.collapsed();
                    if (clOpen) {
                        expand.add(clNode);
                    }
                    for (Node m : members) {
                        if (clOpen && expanded.contains(m.key) && look.sections()) {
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

        List<Node> files = statics(apis, clusteredGids);
        Node bundle = files.isEmpty() ? null : staticsNode(folder, files);
        boolean filesOpen = bundle != null && apisOpen && expanded.contains(bundle.key);
        for (Node n : apis) {
            if (n.payload instanceof ApiGroup g && clusteredGids.contains(g.gid())) {
                continue;
            }
            boolean file = files.contains(n);
            if (n.kind == Node.Kind.GROUP) {
                if ((file ? filesOpen : apisOpen) && expanded.contains(n.key) && look.sections()) {
                    fillGroup(n, nodes);
                    expand.add(n);
                } else {
                    later(n);
                }
            }
            (file ? bundle : apiParent).add(n);
        }
        if (bundle != null) {
            nodes.put(bundle.key, bundle);
            apiParent.add(bundle);
            if (filesOpen) {
                expand.add(bundle);
            }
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
            layoutFolder(sub, folderOpen, nodes, ownApis, ghostRows, heldFolderKeys, expand, ways);
        }
    }

    /** V_16.23: under a heading the static files stand on one row, when there are several of them and none of them asks for something. */
    private List<Node> statics(List<Node> apis, Set<Integer> clustered) {
        if (!look.sections() || !engine.config().treeStatics) {
            return List.of();
        }
        List<Node> out = new ArrayList<>();
        for (Node n : apis) {
            if (n.payload instanceof ApiGroup g && !clustered.contains(g.gid()) && !g.pending() && !g.heldAtProxy() && !Audit.level(g).flagged()
                    && g.tags().isEmpty() && g.qa().isEmpty() && g.openBugCount() == 0 && "GET".equalsIgnoreCase(g.method()) && engine.isStaticPath(g.path())) {
                out.add(n);
            }
        }
        return out.size() < 2 ? List.of() : out;
    }

    private static Node staticsNode(Node folder, List<Node> files) {
        String name = files.size() + " file tĩnh";
        return new Node(Node.Kind.STATICS, folder.payload, name, AuditLevel.NONE, "ST" + String.valueOf(folder.key).substring(1), folder.depth,
                new Node.FolderMeta(name, null, "", null, null, null));
    }

    /** V_16.23: every branch with something of its own becomes a heading of the page, in the order of the list; the others are not shown. */
    private void flat(Node root, Map<Object, Node> nodes, Map<Node, List<Node>> ownApis, Map<Node, Node> ghostRows) {
        List<Node> all = new ArrayList<>();
        for (var walk = root.preorderEnumeration(); walk.hasMoreElements();) {
            if (walk.nextElement() instanceof Node n && n.kind == Node.Kind.FOLDER) {
                all.add(n);
            }
        }
        for (Node n : all) {
            n.removeFromParent();
        }
        for (Node n : all) {
            List<Node> has = ownApis.getOrDefault(n, List.of());
            if (has.isEmpty() && !ghostRows.containsKey(n) && !missingRows.containsKey(n) && !serverRows.containsKey(n)) {
                nodes.remove(n.key);
                continue;
            }
            root.add(heading(n, has));
            Node h = (Node) root.getLastChild();
            nodes.put(h.key, h);
            for (Map<Node, Node> rows : List.of(ghostRows, missingRows, serverRows)) {
                Node row = rows.remove(n);
                if (row != null) {
                    rows.put(h, row);
                }
            }
            ownApis.put(h, has);
        }
    }

    /** What stands in a heading is about the APIs right below it. */
    private Node heading(Node folder, List<Node> has) {
        Node about = apisBucket(folder, has, lying.get(folder.key));
        String path = (String) folder.payload;
        Node h = new Node(Node.Kind.FOLDER, path, folder.label, about.level, folder.key, folder.depth, new Node.FolderMeta(folder.folderMeta.name(), null,
                about.folderMeta.countChip(), about.folderMeta.verdictChip(), about.folderMeta.pendingChip(), null));
        h.lying = lying.containsKey(folder.key) ? lying.get(folder.key).size() : (int) has.stream().filter(n -> n.kind == Node.Kind.GROUP).count();
        List<String> parts = Hierarchy.split(path);
        int above = focus.size() == 1 && Hierarchy.matchesPrefix(path, focus.get(0)) ? Hierarchy.depth(focus.get(0)) : 0;
        h.way = List.copyOf(parts.subList(Math.min(above, parts.size() - 1), parts.size()));
        return h;
    }

    private static Node clusterNode(Node folder, themythofcrawl.model.GroupCluster cl, List<ApiGroup> gs) {
        int pending = (int) gs.stream().filter(ApiGroup::pending).count();
        Audit.Verdict v = Audit.branch(gs);
        String count = gs.size() + " API";
        Node.FolderMeta meta = new Node.FolderMeta(cl.name(), "Nhóm", count, v.summary(),
                pending > 0 ? pending + " chờ" : null, null);
        return new Node(Node.Kind.CLUSTER, cl, "[Nhóm] " + cl.name() + " · " + count, v.level(),
                "C" + cl.id(), folder.depth, meta);
    }

    /** {@code every}: all that lies there, also what is filtered away; null = {@code apis} is everything. */
    private static Node apisBucket(Node folder, List<Node> apis, List<ApiGroup> every) {
        List<ApiGroup> gs = every != null ? every : apis.stream().map(n -> n.payload).filter(ApiGroup.class::isInstance).map(ApiGroup.class::cast).toList();
        int held = (int) apis.stream().filter(n -> n.kind == Node.Kind.HELD_PENDING).count(), pending = held + (int) gs.stream().filter(ApiGroup::pending).count();
        Audit.Verdict v = Audit.branch(gs);
        String count = gs.size() + " API" + (held > 0 ? " · " + held + " chờ duyệt" : "");
        Node.FolderMeta meta = new Node.FolderMeta("API của nhánh", null, count, v.summary(),
                pending > 0 ? pending + " chờ" : null, null);
        return new Node(Node.Kind.APIS, folder.payload, "API của nhánh · " + count + " · " + v.summary(), v.level(),
                bucketKey(folder.key), folder.depth, meta);
    }

    /** The APIs held by an {@link Node.Kind#APIS} bucket, a {@link Node.Kind#CLUSTER}, the static files or a heading. */
    public static List<ApiGroup> directGroups(Node bucket) {
        List<ApiGroup> out = new ArrayList<>();
        if (bucket != null) {
            for (int i = 0; i < bucket.getChildCount(); i++) {
                if (bucket.getChildAt(i) instanceof Node c) {
                    if (c.payload instanceof ApiGroup g) {
                        out.add(g);
                    } else if (c.kind == Node.Kind.CLUSTER || c.kind == Node.Kind.STATICS) {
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

    /** V_16.23: there is not a single row below the first one. */
    boolean empty() {
        return ((Node) model.getRoot()).isLeaf();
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

    /** APIs of every selected row: a branch of the list brings everything in it, a heading what stands below it, a cluster its members. */
    public List<ApiGroup> selectedGroups() {
        Set<ApiGroup> out = new LinkedHashSet<>();
        TreePath[] paths = tree.getSelectionPaths();
        if (paths != null) {
            for (TreePath p : paths) {
                Node n = (Node) p.getLastPathComponent();
                if (n.kind == Node.Kind.ROOT) {
                    for (ApiGroup g : engine.groups()) {
                        if (matchesFocus(g.branch())) {
                            out.add(g);
                        }
                    }
                } else if (n.kind == Node.Kind.FOLDER && !look.sections()) {
                    out.addAll(engine.groupsUnder(n.branch()));
                } else if (n.kind == Node.Kind.FOLDER || n.kind == Node.Kind.APIS || n.kind == Node.Kind.CLUSTER || n.kind == Node.Kind.STATICS) {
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
                    if (look.sections() ? Hierarchy.same(bn, normPref) : Hierarchy.matchesPrefix(bn, normPref)) {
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
        if (n.kind == Node.Kind.APIS || n.kind == Node.Kind.STATICS) {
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

    /** V_16.24: the row of an API is in sight, in an open branch; what is picked stays picked. */
    void reveal(ApiGroup g) {
        TreePath p = pathOf(g);
        if (p != null) {
            if (p.getParentPath() != null && !tree.isExpanded(p.getParentPath())) {
                tree.expandPath(p.getParentPath());
            }
            tree.scrollPathToVisible(p);
        }
    }

    /** The row of an API is on the screen, all of it or a part. */
    boolean seen(ApiGroup g) {
        TreePath p = tree.isShowing() ? pathOf(g) : null;
        java.awt.Rectangle b = p == null ? null : tree.getPathBounds(p);          // null = in a closed branch
        return b != null && tree.getVisibleRect().intersects(b);
    }

    private TreePath pathOf(ApiGroup g) {
        return branchRows.get("G" + g.gid()) instanceof Node n && n.payload == g && n.getRoot() == model.getRoot() ? new TreePath(n.getPath()) : null;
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

    /** Open (true) or close every branch, and every group in it. */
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
            for (int i = tree.getRowCount() - 1; i >= 0; i--) {
                if (((Node) tree.getPathForRow(i).getLastPathComponent()).kind != Node.Kind.ROOT) {
                    tree.collapseRow(i);
                }
            }
        }
    }

    /** True when at least one branch is open. */
    boolean anyOpen() {
        for (int i = 0; i < tree.getRowCount(); i++) {
            if (tree.isExpanded(i) && ((Node) tree.getPathForRow(i).getLastPathComponent()).kind == Node.Kind.FOLDER) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ chips
    /** V_16.24: how far each branch is, see {@link BranchProgress}. */
    void progress(java.util.function.Supplier<themythofcrawl.core.BranchProgress> p) {
        look.progress(p);
    }

    /** V_16.21: the chips behind "+n" of the row at this place. */
    List<TreeRenderer.Folded> foldedAt(int x, int y) {
        TreePath path = tree.getPathForLocation(x, y);
        return path != null && path.getLastPathComponent() instanceof Node n && tree.getCellRenderer() instanceof TreeRenderer r ? r.folded(tree, n) : List.of();
    }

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
            Chip c = r.hitTestChip(tree, n, x - b.x);
            return c != null && c != Chip.ROLES ? new Object[] {c, g} : null;
        }
        return null;
    }
}
