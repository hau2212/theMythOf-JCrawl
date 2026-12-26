package themythofcrawl.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.util.List;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JTree;
import javax.swing.UIManager;
import javax.swing.tree.TreeCellRenderer;

import themythofcrawl.app.Engine;
import themythofcrawl.app.TagDesk;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * Rich, HTML-free tree cell renderer drawing Java2D status markers, clickable chips (Copy, Excel,
 * Duplicate/Origin, Tags), NodeType icons, distinct dashed Visual Cluster rows, and dimmed path parameters.
 */
public final class TreeRenderer extends JComponent implements TreeCellRenderer, ThemedTree.ExtensionRenderer {
    private static final Stroke DASHED_STROKE = new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
            10.0f, new float[] {4.0f, 3.0f}, 0.0f);

    /** Wider than any screen. */
    private static final int ACROSS = 1 << 15;

    private static final class Chip {
        String text;
        Font font;
        Color fill;
        Color border;
        Color fg;
        Icon icon;
        int x;
        int w;
    }

    private static final class NodeLayout {
        Theme theme;
        int gen;
        AuditLevel nodeLevel;
        String summaryRef;
        int resCount;
        boolean pendingFlag;
        int dupTotal;
        int dupNo;
        String targetStt;
        boolean heldFlag;
        String actionNoteRef;
        int tagCount;
        boolean suspectedRefresh;
        String nodeTypeSig;
        boolean originFlag;

        int totalW;
        int totalH;
        /** V_16.15, branch trees: space above the row, not part of the work now, colour behind the text. */
        int gapTop;
        boolean dim;
        Color under;
        /** The names of a chain of only children, each with its place on the row (null = one name, {@code primaryText}). */
        String[] parts;
        int[] partX;
        int[] partW;
        Color fill;
        Color edge;
        boolean dashedEdge;

        Icon leadIcon;
        int leadX;
        int leadW;

        Icon copyIcon;
        int copyX0 = -1;
        int copyX1 = -1;

        Icon pinIcon;
        int pinX = -1;

        String primaryText;
        Font primaryFont;
        Color primaryColor;
        int primaryX;

        char[] monoPath;
        int monoPathLen;
        Font monoFont;
        int monoPathX;

        String statusText;
        Font statusFont;
        Color statusColor;
        int statusX;

        String tailText;
        Font tailFont;
        Color tailColor;
        int tailX;
        /** V_16.16: a number that is not a row of the Excel list. */
        String sttText;
        int sttX;

        // V_7.0 tree-table grid
        boolean grid;
        /** V_16.21: the columns this row was laid out for, and what did not find room on it. */
        TreeColumns.Fit fit;
        String more;
        int estNodeX;
        int alignFrom = -1;
        Color[] roleColors;
        int roleCount;
        int roleX = -1;
        int roleW;
        int roleGap;

        Chip[] chips;
        int chipCount;
        int excelX0 = -1;
        int excelX1 = -1;
        int dupX0 = -1;
        int dupX1 = -1;
        int qaX0 = -1;
        int qaX1 = -1;
        int bugX0 = -1;
        int bugX1 = -1;
        int verdictX0 = -1;
        int verdictX1 = -1;
        int serverX0 = -1;
        int serverX1 = -1;

        /** V_16.21: what stands behind the chip "+n", and where that chip is. */
        java.util.List<Folded> folded = java.util.List.of();
        int moreX0 = -1;
        int moreX1 = -1;

        /** What a click on the chip that begins at {@code x} does, null = nothing. */
        BranchTree.Chip does(int x) {
            return x == dupX0 ? BranchTree.Chip.DUP : x == qaX0 ? BranchTree.Chip.QA : x == bugX0 ? BranchTree.Chip.BUG : x == verdictX0 ? BranchTree.Chip.VERDICT
                    : x == serverX0 ? BranchTree.Chip.SERVER : null;
        }

        /** Nothing can be clicked where the chip "+n" is or behind it, only the chip itself. */
        void dropZones(int from) {
            dupX0 = dupX0 >= from ? -1 : dupX0;
            qaX0 = qaX0 >= from ? -1 : qaX0;
            bugX0 = bugX0 >= from ? -1 : bugX0;
            verdictX0 = verdictX0 >= from ? -1 : verdictX0;
            serverX0 = serverX0 >= from ? -1 : serverX0;
        }

        void resetChips() {
            folded = java.util.List.of();
            moreX0 = -1;
            moreX1 = -1;
            if (chips == null) {
                chips = new Chip[12];
                for (int i = 0; i < chips.length; i++) {
                    chips[i] = new Chip();
                }
            }
            chipCount = 0;
            excelX0 = -1;
            excelX1 = -1;
            dupX0 = -1;
            dupX1 = -1;
            qaX0 = -1;
            qaX1 = -1;
            bugX0 = -1;
            bugX1 = -1;
            verdictX0 = -1;
            verdictX1 = -1;
            serverX0 = -1;
            serverX1 = -1;
            copyX0 = -1;
            copyX1 = -1;
            copyIcon = null;
            pinIcon = null;
            pinX = -1;
            leadIcon = null;
            primaryText = null;
            monoPathLen = 0;
            statusText = null;
            tailText = null;
            sttText = null;
            fill = null;
            edge = null;
            dashedEdge = false;
            gapTop = 0;
            under = null;
            parts = null;
            grid = false;
            more = null;
            alignFrom = -1;
            roleCount = 0;
            roleX = -1;
        }
    }

    private final Engine engine;
    private NodeLayout active;
    private boolean activeSelected;
    /** Which name of a chain was clicked; -1 = the row as a whole. */
    private int activePart = -1;
    private BranchColorPainter activeLook;
    private Theme activeTheme;
    private String currentText = "";
    private final char[] plainScratch = new char[256];

    public TreeRenderer() {
        this(null);
    }

    public TreeRenderer(Engine engine) {
        this.engine = engine;
        setOpaque(false);
    }

    @Override
    public void updateUI() {
        super.updateUI();
        setOpaque(false);
    }

    public String getText() {
        return currentText;
    }

    /** Exact hit-test matching the painted Copy / Excel / Dup regions of a GROUP node. */
    public BranchTree.Chip hitTestChip(JTree tree, Node node, int row, int relX) {
        if (tree == null || node == null || node.kind != Node.Kind.GROUP) {
            return null;
        }
        Theme th = treeTheme(tree);
        NodeLayout nl = ensureLayout(tree, node, th);
        if (nl.copyX0 >= 0 && relX >= nl.copyX0 - 2 && relX <= nl.copyX1 + 2) {
            return BranchTree.Chip.COPY;
        }
        if (nl.grid && nl.alignFrom >= 0) {
            java.awt.Rectangle b = tree.getRowBounds(row);
            if (b != null) {
                relX -= nl.estNodeX - b.x;
            }
        }
        if (nl.excelX0 >= 0 && relX >= nl.excelX0 - 2 && relX <= nl.excelX1 + 2) {
            return BranchTree.Chip.EXCEL;
        }
        if (nl.dupX0 >= 0 && relX >= nl.dupX0 - 2 && relX <= nl.dupX1 + 2) {
            return BranchTree.Chip.DUP;
        }
        if (nl.qaX0 >= 0 && relX >= nl.qaX0 - 2 && relX <= nl.qaX1 + 2) {
            return BranchTree.Chip.QA;
        }
        if (nl.bugX0 >= 0 && relX >= nl.bugX0 - 2 && relX <= nl.bugX1 + 2) {
            return BranchTree.Chip.BUG;
        }
        if (nl.verdictX0 >= 0 && relX >= nl.verdictX0 - 2 && relX <= nl.verdictX1 + 2) {
            return BranchTree.Chip.VERDICT;
        }
        if (nl.serverX0 >= 0 && relX >= nl.serverX0 - 2 && relX <= nl.serverX1 + 2) {
            return BranchTree.Chip.SERVER;
        }
        if (nl.moreX0 >= 0 && relX >= nl.moreX0 - 2 && relX <= nl.moreX1 + 2) {
            return BranchTree.Chip.MORE;
        }
        return null;
    }

    /** V_16.15: the branch whose name is under {@code relX} on a row that stands for a chain of branches; null elsewhere. */
    String partAt(JTree tree, Node node, int relX) {
        if (node.kind != Node.Kind.FOLDER || node.chain().size() < 2) {
            return null;
        }
        NodeLayout nl = ensureLayout(tree, node, treeTheme(tree));
        for (int i = 0; nl.parts != null && i < nl.parts.length; i++) {
            if (relX >= nl.partX[i] && relX <= nl.partX[i] + nl.partW[i]) {
                return node.chain().get(i);
            }
        }
        return null;
    }

    private static Theme treeTheme(JTree tree) {
        Color bg = tree != null && tree.getBackground() != null ? tree.getBackground() : UIManager.getColor("Tree.background");
        Color fgc = UIManager.getColor("Tree.textForeground") != null ? UIManager.getColor("Tree.textForeground")
                : (tree != null ? tree.getForeground() : null);
        return Theme.of(bg, fgc);
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded, boolean leaf,
                                                  int row, boolean hasFocus) {
        Theme th = treeTheme(tree);
        this.activeTheme = th;
        this.activeSelected = selected;
        this.activeLook = BranchColorPainter.of(tree);
        if (!(value instanceof Node n)) {
            this.active = null;
            this.currentText = value == null ? "" : String.valueOf(value);
            return this;
        }
        NodeLayout nl = ensureLayout(tree, n, th);
        this.active = nl;
        this.activePart = selected && n.chain().size() > 1 && !n.branch().equals(n.payload) ? n.chain().indexOf(n.branch()) : -1;
        // V_12.8: the full path on hover (long names are shortened on the row); V_16.21: also what found no room on an API row
        setToolTipText(n.kind == Node.Kind.FOLDER && n.payload instanceof String p ? p : nl.more);
        this.currentText = nl.primaryText != null ? nl.primaryText : Icons.stripLeadingSymbol(n.label);
        return this;
    }

    private NodeLayout ensureLayout(JTree tree, Node n, Theme th) {
        int gen = Theme.generation();
        boolean grid = gridKind(n) && TreeColumns.enabled(tree) && !narrow(tree);
        int est = TreeColumns.nodeX(tree, n.getLevel());
        TreeColumns.Fit fit = TreeColumns.fit(tree, th);
        BranchColorPainter look = BranchColorPainter.of(tree);
        boolean dim = look != null && look.dimmed(n);
        if (n.renderCache instanceof NodeLayout cached && cached.theme == th && cached.gen == gen
                && n.renderStamp == gen && cached.nodeLevel == n.level && !groupChanged(n, cached)
                && cached.dim == dim && cached.grid == grid && (cached.fit == fit || !grid && fit.room == cached.fit.room)
                && (!grid && fit.room == 0 || cached.estNodeX == est)) {
            return cached;
        }
        NodeLayout nl = n.renderCache instanceof NodeLayout existing ? existing : new NodeLayout();
        buildLayout(tree, n, th, nl, gen);
        n.renderCache = nl;
        n.renderStamp = gen;
        return nl;
    }

    /** The tree beside the API table has no columns. */
    private static boolean narrow(JTree tree) {
        BranchColorPainter p = BranchColorPainter.of(tree);
        return p != null && p.compact();
    }

    private static boolean gridKind(Node n) {
        return n.kind == Node.Kind.GROUP || n.kind == Node.Kind.ROLE || n.kind == Node.Kind.ORIG
                || n.kind == Node.Kind.HELD_PENDING;
    }

    private String stt(ApiGroup g) {
        return engine != null ? engine.numbers().of(g) : g.target() != null ? g.target().sttText() : null;
    }

    private boolean groupChanged(Node n, NodeLayout nl) {
        if (n.payload instanceof ApiGroup g) {
            String stt = stt(g);
            boolean orig = engine != null ? engine.isOrigin(g) : g.dupNo() == 1;
            return g.auditSummary() != nl.summaryRef || g.results().size() != nl.resCount
                    || g.pending() != nl.pendingFlag || g.dupTotal() != nl.dupTotal || g.dupNo() != nl.dupNo
                    || g.heldAtProxy() != nl.heldFlag
                    || g.tags().size() != nl.tagCount || g.suspectedRefresh() != nl.suspectedRefresh
                    || orig != nl.originFlag
                    || !java.util.Objects.equals(g.activeIdNote(), nl.actionNoteRef)
                    || !java.util.Objects.equals(stt, nl.targetStt);
        }
        if (n.kind == Node.Kind.FOLDER && engine != null && n.payload instanceof String path) {
            NodeTypeCatalog.NodeType nt = engine.nodeTypeOf(path);
            String sig = nt.id() + "|" + nt.iconKind() + "|" + nt.colorKey() + "|" + nt.monogram() + "|" + nt.imagePath();
            return !sig.equals(nl.nodeTypeSig);
        }
        return false;
    }

    private void buildLayout(JTree tree, Node n, Theme th, NodeLayout nl, int gen) {
        nl.resetChips();
        BranchColorPainter look = BranchColorPainter.of(tree);
        nl.dim = look != null && look.dimmed(n);
        nl.theme = th;
        nl.gen = gen;
        nl.nodeLevel = n.level;
        if (n.payload instanceof ApiGroup g) {
            nl.summaryRef = g.auditSummary();
            nl.resCount = g.results().size();
            nl.pendingFlag = g.pending();
            nl.dupTotal = g.dupTotal();
            nl.dupNo = g.dupNo();
            nl.heldFlag = g.heldAtProxy();
            nl.actionNoteRef = g.activeIdNote();
            nl.targetStt = stt(g);
            nl.tagCount = g.tags().size();
            nl.suspectedRefresh = g.suspectedRefresh();
            nl.originFlag = engine != null ? engine.isOrigin(g) : g.dupNo() == 1;
        }
        if (n.kind == Node.Kind.FOLDER && engine != null && n.payload instanceof String path) {
            NodeTypeCatalog.NodeType nt = engine.nodeTypeOf(path);
            nl.nodeTypeSig = nt.id() + "|" + nt.iconKind() + "|" + nt.colorKey() + "|" + nt.monogram() + "|" + nt.imagePath();
        } else {
            nl.nodeTypeSig = null;
        }

        nl.grid = gridKind(n) && TreeColumns.enabled(tree) && !narrow(tree);
        nl.fit = TreeColumns.fit(tree, th);
        nl.estNodeX = TreeColumns.nodeX(tree, n.getLevel());
        int rowH = Math.max(Theme.ROW_TREE, tree != null && tree.getRowHeight() > 0 ? tree.getRowHeight() : th.scaled(Theme.ROW_TREE));
        int padL = th.scaled(6);
        int padR = th.scaled(8);
        int gap = th.scaled(6);
        int x = padL;

        switch (n.kind) {
            case FOLDER -> x = layoutFolder(n, th, nl, x, gap, look);
            case ROOT -> x = layoutRoot(n, th, nl, x, gap);
            case APIS -> x = layoutApis(n, th, nl, x, gap);
            case CLUSTER -> x = layoutCluster(n, th, nl, x, gap);
            case HELD_PENDING -> x = nl.grid ? layoutHeldGrid(n, th, nl, x, gap) : layoutHeldPending(n, th, nl, x, gap);
            case GROUP -> x = nl.grid ? layoutGroupGrid(n, th, nl, x, gap) : layoutGroup(n, th, nl, x, gap);
            case ORIG, ROLE -> x = nl.grid ? layoutRoleGrid(n, th, nl, x, gap) : layoutRole(n, th, nl, x, gap);
            case GHOST, GHOSTS, MISSING, MISSINGS -> x = layoutGhost(n, th, nl, x, gap);
            case PLACE -> x = layoutPlace(n, th, nl, x, gap);
            default -> x = layoutSimple(n, th, nl, x, gap);
        }

        if (nl.fit.room > 0 && !nl.grid && (look == null || !look.compact())) {
            x = squeeze(n, th, nl, x, gap, nl.fit.room - nl.estNodeX - padR);
        }
        nl.totalW = Math.max(th.scaled(40), x + padR);
        nl.totalH = rowH;
        if (look != null) {
            nl.gapTop = look.gap(th, n);
            nl.totalH = look.height(th, n);
            nl.under = n.kind == Node.Kind.FOLDER ? look.tint(th, n, nl.dim) : th.bg;
            if (nl.dim) {
                grey(th, nl, look.readable(th, th.muted, nl.under));
            }
        }
    }

    /**
     * V_16.21: a row without columns that is wider than what is seen: the names give way (a chain: all of them a little),
     * then the counts behind them. The full path is said on hover.
     */
    private int squeeze(Node n, Theme th, NodeLayout nl, int x, int gap, int room) {
        for (int i = 0; i < PART_CHARS.length && x > room && nl.parts != null; i++) {
            int was = nl.partX[nl.parts.length - 1] + nl.partW[nl.parts.length - 1];
            addChain(nl, n.chain(), nl.primaryFont, nl.primaryColor, nl.primaryX, 0, PART_CHARS[i]);
            x -= moveLeft(nl, was, was - nl.partX[nl.parts.length - 1] - nl.partW[nl.parts.length - 1]);
        }
        if (x > room && nl.parts == null && nl.primaryText != null) {
            FontMetrics fm = getFontMetrics(nl.primaryFont);
            int w = fm.stringWidth(nl.primaryText);
            String s = themythofcrawl.ui.kit.BarButton.clip(nl.primaryText, fm, Math.max(th.scaled(60), w - (x - room)));
            if (fm.stringWidth(s) < w) {
                nl.more = n.kind == Node.Kind.FOLDER ? null : nl.primaryText;
                nl.primaryText = s;
                x -= moveLeft(nl, nl.primaryX + w, w - fm.stringWidth(s));
            }
        }
        if (x > room && nl.tailText != null) {
            int was = nl.tailX + getFontMetrics(nl.tailFont).stringWidth(nl.tailText) + gap;
            nl.tailText = null;
            x -= moveLeft(nl, was, was - nl.tailX);
        }
        return x;
    }

    /** Everything that starts at {@code from} or behind goes {@code by} to the left. */
    private static int moveLeft(NodeLayout nl, int from, int by) {
        if (nl.tailText != null && nl.tailX >= from) {
            nl.tailX -= by;
        }
        if (nl.monoPathLen > 0 && nl.monoPathX >= from) {
            nl.monoPathX -= by;
        }
        for (int i = 0; i < nl.chipCount; i++) {
            if (nl.chips[i].x >= from) {
                nl.chips[i].x -= by;
            }
        }
        return by;
    }

    /** The chips from {@code first} on that do not end before {@code limit} become one chip "+n"; what they say is said on hover. */
    private int fold(Theme th, NodeLayout nl, int first, int x, int limit) {
        int gap = th.scaled(4);
        if (nl.fit.room == 0 || x - gap <= limit || nl.chipCount <= first) {
            return x;
        }
        FontMetrics fm = getFontMetrics(th.smallBoldFont);
        int keep = nl.chipCount;
        int plus = 0;
        while (keep > first) {
            Chip c = nl.chips[keep - 1];
            plus = keep == nl.chipCount ? 0 : gap + th.scaled(12) + fm.stringWidth("+" + (nl.chipCount - keep));
            if (c.x + c.w + plus <= limit) {
                break;
            }
            keep--;
        }
        java.util.List<Folded> gone = new java.util.ArrayList<>();
        for (int i = keep; i < nl.chipCount; i++) {
            gone.add(new Folded(nl.chips[i].text, nl.does(nl.chips[i].x)));
        }
        nl.more = join(nl.more, String.join(" · ", gone.stream().map(Folded::text).toList()));
        Chip next = nl.chips[keep];
        int from = next.x, n = nl.chipCount - keep;
        // the first chip of all is the most important one: a part of it is better than only a number
        if (keep == first) {
            int icon = next.icon == null ? 0 : next.icon.getIconWidth() + th.scaled(3);
            int tail = n == 1 ? 0 : gap + th.scaled(12) + fm.stringWidth("+" + (n - 1));
            int text = limit - from - tail - th.scaled(12) - icon;
            if (text >= th.scaled(30)) {
                next.text = themythofcrawl.ui.kit.BarButton.clip(next.text, getFontMetrics(next.font), text);
                next.w = th.scaled(12) + icon + getFontMetrics(next.font).stringWidth(next.text);
                keep++;
                n--;
                from = next.x + next.w + gap;
                gone.remove(0);
            }
        }
        nl.chipCount = keep;
        nl.folded = java.util.List.copyOf(gone);
        int end = from;
        if (n > 0) {
            nl.moreX0 = from;
            end = addChip(th, nl, "+" + n, th.smallBoldFont, th.neutral.fill(), th.neutral.border(), th.neutral.text(), null, from, gap);
        }
        nl.moreX1 = end - gap;
        nl.dropZones(from);
        return end;
    }

    /** A chip there was no room for; {@code does}: what a click on it would do, null = it only says something. */
    record Folded(String text, BranchTree.Chip does) {
    }

    /** What stands behind the chip "+n" of this row. */
    java.util.List<Folded> folded(JTree tree, Node node) {
        return ensureLayout(tree, node, treeTheme(tree)).folded;
    }

    private static String join(String a, String b) {
        return a == null || a.isEmpty() ? b : b.isEmpty() ? a : a + " · " + b;
    }

    /** V_16.15: everything on the row in one quiet grey that can still be read; what it says stays the same. */
    private static void grey(Theme th, NodeLayout nl, Color ink) {
        nl.leadIcon = Icons.grayed(nl.leadIcon, th.bg);
        nl.pinIcon = Icons.grayed(nl.pinIcon, th.bg);
        nl.primaryColor = ink;
        nl.statusColor = ink;
        nl.tailColor = ink;
        if (nl.fill != null) {
            nl.fill = th.bg;
            nl.edge = BranchColorPainter.greyLane(th);
        }
        for (int i = 0; i < nl.chipCount; i++) {
            Chip c = nl.chips[i];
            c.fill = th.bg;
            c.border = BranchColorPainter.greyLane(th);
            c.fg = th.muted;
            c.icon = Icons.grayed(c.icon, th.bg);
        }
        Color square = Theme.mix(th.bg, th.fg, 0.26);
        for (int i = 0; i < nl.roleCount; i++) {
            nl.roleColors[i] = square;
        }
    }

    private int addLeadIcon(NodeLayout nl, Icon ic, int x, int gapAfter) {
        if (ic == null) {
            return x;
        }
        nl.leadIcon = ic;
        nl.leadX = x;
        nl.leadW = ic.getIconWidth();
        return x + nl.leadW + gapAfter;
    }

    private int addPrimary(NodeLayout nl, String text, Font f, Color c, int x, int gapAfter) {
        if (text == null || text.isEmpty()) {
            return x;
        }
        nl.primaryText = text;
        nl.primaryFont = f;
        nl.primaryColor = c;
        nl.primaryX = x;
        int w = getFontMetrics(f).stringWidth(text);
        return x + w + gapAfter;
    }

    private int addChip(Theme th, NodeLayout nl, String text, Font f, Color fill, Color border, Color fg, Icon ic,
                        int x, int gapAfter) {
        if ((text == null || text.isEmpty()) && ic == null) {
            return x;
        }
        if (nl.chipCount >= nl.chips.length) {
            return x;
        }
        Chip ch = nl.chips[nl.chipCount++];
        ch.text = text == null ? "" : text;
        ch.font = f;
        ch.fill = fill;
        ch.border = border;
        ch.fg = fg;
        ch.icon = ic;
        int ip = th.scaled(6);
        int igap = ic != null && !ch.text.isEmpty() ? th.scaled(3) : 0;
        int icW = ic != null ? ic.getIconWidth() + igap : 0;
        int tw = ch.text.isEmpty() ? 0 : getFontMetrics(f).stringWidth(ch.text);
        ch.x = x;
        ch.w = ip * 2 + icW + tw;
        return x + ch.w + gapAfter;
    }

    private int layoutFolder(Node n, Theme th, NodeLayout nl, int x, int gap, BranchColorPainter look) {
        Icon lead;
        Theme.Token colour = look == null ? null : look.iconToken(th, n);
        if (engine != null && n.kind == Node.Kind.FOLDER && n.payload instanceof String) {
            NodeTypeCatalog.NodeType nt = engine.nodeTypeOf(n.chain().get(0));
            if (NodeTypeCatalog.DEFAULT_ID.equals(nt.id()) && nt.monogram().isEmpty() && nt.imagePath().isEmpty()
                    && "folder".equals(nt.iconKind())) {
                lead = Icons.folder(colour != null ? colour.text() : th.level(n.firstLevel()).base(), 14);
            } else {
                lead = Icons.nodeIcon(nt, th, 14, colour);
            }
        } else {
            lead = Icons.folder(th.level(n.depth).base(), 14);
        }
        x = addLeadIcon(nl, lead, x, gap);

        Node.FolderMeta meta = n.folderMeta;
        if (look != null && look.compact() && meta != null && n.kind == Node.Kind.FOLDER) {       // V_16.21: the number stands at the right edge
            Font f = look.rowOf(n) != themythofcrawl.core.TreeSpacing.Row.BRANCH ? th.boldFont : th.baseFont;
            return n.chain().size() > 1 ? addChain(nl, n.chain(), f, th.fg, x, 0) : addPrimary(nl, meta.name(), f, th.fg, x, 0);
        }

        if (meta != null) {
            Font f = look != null && look.rowOf(n) != themythofcrawl.core.TreeSpacing.Row.BRANCH ? th.branchFont : th.boldFont;
            x = n.kind == Node.Kind.FOLDER && n.chain().size() > 1 ? addChain(nl, n.chain(), f, th.fg, x, gap)
                    : addPrimary(nl, shortName(meta.name()), f, th.fg, x, gap);
            // V_15.12: one quiet line of counts ("11 API · 6 chờ · 1 đã xóa"); only work that needs a look is a chip
            boolean hasVerdict = meta.verdictChip() != null && !meta.verdictChip().isEmpty() && !"-".equals(meta.verdictChip());
            boolean needsLook = hasVerdict && n.level.flagged();
            String tail = folderTail(meta, hasVerdict && !needsLook);
            if (!tail.isEmpty()) {
                x = addTail(nl, th, tail, x, gap);
            }
            if (needsLook) {
                Theme.Token at = th.audit(n.level);
                Icon ic = Icons.forAudit(n.level, at.text());
                x = addChip(th, nl, compactVerdict(meta.verdictChip()), th.smallBoldFont,
                        at.fill(), at.border(), at.text(), ic, x, th.scaled(4));
            }
        } else {
            x = addPrimary(nl, Icons.stripLeadingSymbol(n.label), th.boldFont, th.fg, x, th.scaled(4));
        }
        return x;
    }

    /** V_16.15: a chain of only children on one row: "A > B > C", each name where it can be clicked on its own. */
    private int addChain(NodeLayout nl, List<String> paths, Font f, Color c, int x, int gapAfter) {
        return addChain(nl, paths, f, c, x, gapAfter, paths.size() > 2 ? MAX_PART_CHARS : MAX_NAME_CHARS);
    }

    private int addChain(NodeLayout nl, List<String> paths, Font f, Color c, int x, int gapAfter, int most) {
        FontMetrics fm = getFontMetrics(f);
        int n = paths.size();
        nl.parts = new String[n];
        nl.partX = new int[n];
        nl.partW = new int[n];
        nl.primaryX = x;
        int sep = fm.stringWidth(Hierarchy.SEP);
        for (int i = 0; i < n; i++) {
            nl.parts[i] = shortName(Hierarchy.leaf(paths.get(i)), most);
            nl.partX[i] = x;
            nl.partW[i] = fm.stringWidth(nl.parts[i]);
            x += nl.partW[i] + (i + 1 < n ? sep : 0);
        }
        nl.primaryText = String.join(Hierarchy.SEP, nl.parts);
        nl.primaryFont = f;
        nl.primaryColor = c;
        return x + gapAfter;
    }

    /** V_15.12: the muted counts after a branch name: "11 API · 6 chờ · 1 đã xóa" (+ the verdict when all is fine). */
    static String folderTail(Node.FolderMeta meta, boolean withVerdict) {
        StringBuilder sb = new StringBuilder();
        for (String part : new String[] {meta.countChip(), meta.pendingChip(), meta.ghostChip(),
            withVerdict ? compactVerdict(meta.verdictChip()) : null}) {
            if (part != null && !part.isBlank() && !"-".equals(part.trim())) {
                if (sb.length() > 0) {
                    sb.append(" · ");
                }
                sb.append(part.trim());
            }
        }
        return sb.toString();
    }

    /** V_12.8: a branch name longer than this is shortened in the middle on the tree row. */
    static final int MAX_NAME_CHARS = 48;
    /** The same for each name of a chain of three branches or more. */
    static final int MAX_PART_CHARS = 30;
    /** What is left of each name of a chain when the row is wider than the tree. */
    private static final int[] PART_CHARS = {24, 18, 13, 9, 6};

    static String shortName(String name) {
        return shortName(name, MAX_NAME_CHARS);
    }

    private static String shortName(String name, int max) {
        if (name == null || name.length() <= max) {
            return name;
        }
        int head = max * 2 / 3;
        int tail = max - head - 3;
        return name.substring(0, head) + "..." + name.substring(name.length() - tail);
    }

    /** Visual Cluster row: distinct cluster glyph, [CỤM] rectangular badge, and dashed outline (never a folder). */
    private int layoutCluster(Node n, Theme th, NodeLayout nl, int x, int gap) {
        GroupCluster cl = n.payload instanceof GroupCluster c ? c : null;
        Theme.Token tok = Icons.tokenForKey(th, cl != null ? cl.colorKey() : "accent");
        nl.fill = tok.fill();
        nl.edge = tok.border();
        nl.dashedEdge = true;

        x = addLeadIcon(nl, Icons.cluster(tok.text(), 14), x, th.scaled(4));
        if (activeLook != null && activeLook.compact()) {
            return addPrimary(nl, n.folderMeta != null ? n.folderMeta.name() : Icons.stripLeadingSymbol(n.label), th.boldFont, tok.text(), x, 0);
        }
        x = addChip(th, nl, "Nhóm", th.smallBoldFont, tok.fillStrong(), tok.border(), tok.text(), null, x, gap);

        Node.FolderMeta m = n.folderMeta;
        String title = m != null ? m.name() : (cl != null ? cl.name() : Icons.stripLeadingSymbol(n.label));
        x = addPrimary(nl, title, th.boldFont, tok.text(), x, gap);
        if (m != null && m.countChip() != null && !m.countChip().isEmpty()) {
            x = addTail(nl, th, m.countChip(), x, gap);
        }
        if (m != null && m.verdictChip() != null && !m.verdictChip().isEmpty() && !"-".equals(m.verdictChip())) {
            Theme.Token at = th.audit(n.level);
            x = addChip(th, nl, compactVerdict(m.verdictChip()), th.smallBoldFont, at.fill(), at.border(),
                    at.text(), Icons.forAudit(n.level, at.text()), x, th.scaled(4));
        }
        if (m != null && m.pendingChip() != null && !m.pendingChip().isEmpty()) {
            x = addChip(th, nl, m.pendingChip(), th.smallBoldFont, th.pending.fill(), th.pending.border(),
                    th.pending.text(), Icons.hourglass(th.pending.text(), 11), x, th.scaled(4));
        }
        return x;
    }

    /**
     * Short verdict for tree rows: drops the "INFO:" / "OK:" / "WARN:" / "ERROR:" prefix (the chip icon
     * and colour already encode the level) and condenses verbose phrases so tree rows fit without clipping.
     */
    static String compactVerdict(String raw) {
        String s = Icons.stripLeadingSymbol(raw == null ? "" : raw).trim();
        if (s.startsWith("Chưa gửi")) {
            return "Chưa gửi";
        }
        return s.replace("Tài khoản crawl · ", "");
    }

    static String compactPending(ApiGroup g) {
        if (g.dupPending()) {
            return "Giữ lần " + g.dupNo() + "?";
        }
        return g.placeHint() != null ? "Về chỗ cũ?" : "Chờ xác nhận";
    }

    /** Muted plain-text counter after a name (e.g. "5 API"), Burp-style instead of a boxed chip. */
    private int addTail(NodeLayout nl, Theme th, String text, int x, int gap) {
        nl.tailText = text;
        nl.tailFont = th.smallFont;
        nl.tailColor = th.muted;
        nl.tailX = x;
        return x + getFontMetrics(th.smallFont).stringWidth(text) + gap;
    }

    private int layoutRoot(Node n, Theme th, NodeLayout nl, int x, int gap) {
        boolean focused = n.payload instanceof String s && !s.isEmpty();
        x = addLeadIcon(nl, focused ? Icons.focus(th.info.text(), 14) : Icons.folder(th.muted, 14), x, gap);
        Node.FolderMeta m = n.folderMeta;
        if (m != null) {
            x = addPrimary(nl, m.name(), th.boldFont, focused ? th.info.text() : th.fg, x, gap);
            if (m.countChip() != null && !m.countChip().isEmpty()) {
                x = addTail(nl, th, m.countChip(), x, gap);
            }
        } else {
            x = addPrimary(nl, Icons.stripLeadingSymbol(n.label), th.boldFont, th.fg, x, th.scaled(4));
        }
        return x;
    }

    /** "API của nhánh" bucket: flat row (no fill), API glyph, count + verdict + pending chips. */
    private int layoutApis(Node n, Theme th, NodeLayout nl, int x, int gap) {
        x = addLeadIcon(nl, Icons.api(th.muted, 12), x, gap);
        Node.FolderMeta m = n.folderMeta;
        if (m == null) {
            return addPrimary(nl, Icons.stripLeadingSymbol(n.label), th.boldFont, th.muted, x, th.scaled(4));
        }
        x = addPrimary(nl, m.name(), th.italicFont, th.muted, x, gap);
        boolean hasVerdict = m.verdictChip() != null && !m.verdictChip().isEmpty() && !"-".equals(m.verdictChip());
        boolean needsLook = hasVerdict && n.level.flagged();
        String tail = folderTail(m, hasVerdict && !needsLook);
        if (!tail.isEmpty()) {
            x = addTail(nl, th, tail, x, gap);
        }
        if (needsLook) {
            Theme.Token at = th.audit(n.level);
            x = addChip(th, nl, compactVerdict(m.verdictChip()), th.smallBoldFont, at.fill(), at.border(),
                    at.text(), Icons.forAudit(n.level, at.text()), x, th.scaled(4));
        }
        return x;
    }

    /** Live Proxy-held request displayed directly inside its target Branch on the Tree (not yet sent to Server). */
    private int layoutHeldPending(Node n, Theme th, NodeLayout nl, int x, int gap) {
        if (!(n.payload instanceof themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr)) {
            x = addLeadIcon(nl, Icons.strategyShield(th.danger.text(), 13), x, gap);
            return addPrimary(nl, n.label, th.boldFont, th.danger.text(), x, th.scaled(4));
        }
        nl.fill = th.danger.fill();
        nl.edge = th.danger.border();
        nl.dashedEdge = true;

        x = addLeadIcon(nl, Icons.strategyShield(th.danger.text(), 13), x, th.scaled(4));
        if (activeLook != null && activeLook.compact()) {
            return addPrimary(nl, pr.method() + " " + Text.shortPath(pr.path(), 48), th.boldFont, th.danger.text(), x, 0);
        }
        x = addChip(th, nl, "Chờ duyệt · Chưa gửi", th.smallBoldFont,
                th.danger.solidFill(), th.danger.border(), th.danger.onSolid(), null, x, gap);
        Theme.Token mt = th.method(pr.method());
        x = addChip(th, nl, pr.method(), th.smallBoldFont, mt.fill(), mt.border(), mt.text(), null, x, gap);

        String shortP = Text.shortPath(pr.path(), 48);
        if (!shortP.isEmpty()) {
            nl.monoPathX = x;
            nl.monoFont = th.monoBoldFont;
            nl.monoPath = shortP.toCharArray();
            nl.monoPathLen = nl.monoPath.length;
            x += getFontMetrics(th.monoBoldFont).charsWidth(nl.monoPath, 0, nl.monoPathLen) + gap;
        }
        String host = pr.service() != null ? pr.service().hostLabel() : "";
        String meta = (host.isEmpty() ? "" : host + " · ") + pr.timeHms();
        x = addTail(nl, th, meta, x, gap);
        return x;
    }

    // =================================================================== V_7.0 grid (tree-table) layouts
    /** Relative x of grid column {@code c} for this row; never moves left of {@code x}. */
    private static int col(NodeLayout nl, TreeColumns.Col c, int x) {
        int rel = nl.fit.start(c) - nl.estNodeX;
        if (nl.alignFrom < 0) {
            nl.alignFrom = Math.max(x, rel);
        }
        return Math.max(x, rel);
    }

    /** Right edge (relative) of the TREE column: primary text is clipped to stay inside it. */
    private static int treeColEnd(Theme th, NodeLayout nl) {
        return nl.fit.end(TreeColumns.Col.TREE) - nl.estNodeX - th.scaled(6);
    }

    /** Right edge (relative) of the last column: chips that do not fit are folded into one. */
    private static int lastEnd(Theme th, NodeLayout nl) {
        return nl.fit.end(TreeColumns.Col.VERDICT) - nl.estNodeX - th.scaled(4);
    }

    private String clip(String text, Font f, int maxW) {
        if (text == null || maxW <= 0) {
            return "";
        }
        FontMetrics fm = getFontMetrics(f);
        if (fm.stringWidth(text) <= maxW) {
            return text;
        }
        String t = text;
        while (t.length() > 1 && fm.stringWidth(t + "...") > maxW) {
            t = t.substring(0, t.length() - 1);
        }
        return t.length() <= 1 ? "" : t + "...";
    }

    private void putPath(Theme th, NodeLayout nl, String path, Font f, int x) {
        if (path == null || path.isEmpty()) {
            return;
        }
        FontMetrics fm = getFontMetrics(f);
        int cw = Math.max(1, fm.charWidth('m'));
        int maxChars = Math.max(8, (nl.fit.end(TreeColumns.Col.PATH) - nl.estNodeX - x - th.scaled(6)) / cw);
        String shortP = Text.shortPath(path, maxChars);
        if (shortP.startsWith("...") && !path.startsWith("...")) {
            nl.more = join(path, nl.more == null ? "" : nl.more);
        }
        nl.monoPathX = x;
        nl.monoFont = f;
        nl.monoPath = shortP.toCharArray();
        nl.monoPathLen = nl.monoPath.length;
    }

    private int layoutGroupGrid(Node n, Theme th, NodeLayout nl, int x, int gap) {
        if (!(n.payload instanceof ApiGroup g)) {
            return layoutGroup(n, th, nl, x, gap);
        }
        Color dotCol = n.level == AuditLevel.NONE ? th.dotNone : th.audit(n.level).base();
        x = addLeadIcon(nl, Icons.dot(dotCol, false), x, th.scaled(3));
        Icon cp = Icons.copy(th.muted);
        nl.copyIcon = cp;
        nl.copyX0 = x;
        nl.copyX1 = x + cp.getIconWidth();
        x = nl.copyX1 + gap;
        String label = clip(Text.apiLabel(g.gid()), th.boldFont, treeColEnd(th, nl) - x);
        x = addPrimary(nl, label, th.boldFont, th.fg, x, gap);

        x = col(nl, TreeColumns.Col.METHOD, x);
        Theme.Token mt = th.method(g.method());
        addChip(th, nl, g.method(), th.smallBoldFont, mt.fill(), mt.border(), mt.text(), null, x, gap);

        x = col(nl, TreeColumns.Col.PATH, x);
        putPath(th, nl, g.shownPath(), th.monoFont, x);

        x = col(nl, TreeColumns.Col.STATUS, x);
        Integer st = g.origStatus();
        if (st != null) {
            nl.statusText = String.valueOf(st);
            nl.statusFont = th.boldFont;
            nl.statusColor = th.statusColor(st);
        } else {
            nl.statusText = g.heldAtProxy() ? "giữ" : "-";
            nl.statusFont = th.smallFont;
            nl.statusColor = th.muted;
        }
        nl.statusX = x;

        x = col(nl, TreeColumns.Col.LENGTH, x);
        nl.tailText = g.origLength() != null ? String.valueOf(g.origLength()) : "-";
        nl.tailFont = th.monoSmallFont;
        nl.tailColor = th.muted;
        nl.tailX = x;

        // V_15.12: the Excel row number has its own column (was a chip lost among the verdict chips)
        x = col(nl, TreeColumns.Col.EXCEL, x);
        if (nl.targetStt != null && !nl.targetStt.isBlank()) {
            if (engine == null || engine.numbers().ofList(g)) {
                nl.excelX0 = x;
                int ex = addChip(th, nl, nl.targetStt, th.smallBoldFont, th.info.fill(), th.info.border(),
                        th.info.text(), Icons.excel(th.info.text(), 11), x, th.scaled(4));
                nl.excelX1 = ex - th.scaled(4);
            } else {
                nl.sttText = nl.targetStt;
                nl.sttX = x;
            }
        }

        x = col(nl, TreeColumns.Col.ROLES, x);
        List<RoleResult> rs = g.results();
        // all of them are shown: with many roles, or a narrow column, the squares get thinner
        int room = nl.fit.width(TreeColumns.Col.ROLES) - th.scaled(10);
        nl.roleGap = Math.max(2, th.scaled(3));
        nl.roleW = Math.max(8, th.scaled(10));
        if (rs.size() * (nl.roleW + nl.roleGap) > room) {
            nl.roleGap = 1;
            nl.roleW = Math.max(2, room / rs.size() - nl.roleGap);
        }
        int count = Math.min(rs.size(), Math.max(1, room / (nl.roleW + nl.roleGap)));
        if (nl.roleColors == null || nl.roleColors.length < count) {
            nl.roleColors = new Color[Math.max(count, 8)];
        }
        for (int i = 0; i < count; i++) {
            nl.roleColors[i] = RoleStrip.colorOf(th, g, rs.get(i));
        }
        nl.roleCount = count;
        nl.roleX = x;

        x = col(nl, TreeColumns.Col.VERDICT, x);
        // what must be looked at stands first: the last ones are folded into "+n" when the column is narrow
        int vx = x, first = nl.chipCount;
        if (g.pending()) {
            x = addChip(th, nl, compactPending(g), th.smallBoldFont, th.pending.fillStrong(), th.pending.border(),
                    th.pending.text(), Icons.hourglass(th.pending.text(), 11), x, th.scaled(4));
        }
        String summary = Audit.summary(g);
        if (summary != null && !summary.isEmpty()) {
            AuditLevel auditLvl = Audit.level(g);
            Theme.Token at = g.results().isEmpty() ? th.orig : th.audit(auditLvl);
            Icon ic = g.results().isEmpty() ? Icons.pin(at.text(), 11) : Icons.forAudit(auditLvl, at.text());
            nl.verdictX0 = x;
            x = addChip(th, nl, compactVerdict(summary), th.smallBoldFont, at.fill(), at.border(), at.text(), ic, x,
                    th.scaled(4));
            nl.verdictX1 = x - th.scaled(4);
        }
        x = addQaBugChips(th, nl, g, x);
        if (g.recoverableOk()) {
            x = addChip(th, nl, "Còn bản " + g.firstOkStatus(), th.smallBoldFont, th.warning.fill(), th.warning.border(),
                    th.warning.text(), Icons.undo(th.warning.text(), 10), x, th.scaled(4));
        }
        if (g.dupTotal() > 1) {
            nl.dupX0 = x;
            if (nl.originFlag) {
                x = addChip(th, nl, "Gốc · còn " + g.dupTotal() + " bản", th.smallBoldFont, th.orig.fillStrong(), th.orig.border(),
                        th.orig.text(), Icons.star(th.orig.text(), 11), x, th.scaled(4));
            } else {
                x = addChip(th, nl, "#" + g.dupNo() + "/" + g.dupTotal(), th.smallBoldFont, th.dup.fill(), th.dup.border(),
                        th.dup.text(), Icons.dup(th.dup.text(), 11), x, th.scaled(4));
            }
            nl.dupX1 = x - th.scaled(4);
        }
        if (g.activeIdNote() != null && !g.activeIdNote().isBlank()) {
            x = addChip(th, nl, Text.shortPath(g.activeIdNote(), 22), th.smallBoldFont,
                    th.accent.fill(), th.accent.border(), th.accent.text(), null, x, th.scaled(4));
        }
        Boolean inRefGrid = engine != null ? engine.inReference(g) : null;
        if (inRefGrid != null) {
            Theme.Token rt = inRefGrid ? th.neutral : th.accent;
            x = addChip(th, nl, inRefGrid ? "Có ở " + Text.shortPath(engine.referenceLabel(), 14)
                    : "Mới so với " + Text.shortPath(engine.referenceLabel(), 14), th.smallFont, rt.fill(), rt.border(), rt.text(),
                    null, x, th.scaled(4));
        }
        int shownTags = 0;
        for (String tagId : g.tags()) {
            if (shownTags >= 2) {
                break;
            }
            if (saidAlready(g, tagId)) {
                continue;
            }
            ApiTagCatalog.TagDef def = engine != null ? engine.tagCatalog().byId(tagId) : null;
            Theme.Token ttok = Icons.tokenForKey(th, def != null ? def.colorKey() : "warn");
            x = addChip(th, nl, def != null ? def.label() : tagId, th.smallBoldFont, ttok.fill(), ttok.border(), ttok.text(),
                    Icons.tag(ttok.text(), 10), x, th.scaled(4));
            shownTags++;
        }
        x = fold(th, nl, first, x, lastEnd(th, nl));
        return Math.max(x, vx + th.scaled(20));
    }

    /** V_16.21: the chips "Lỗi 2" and "Q&A 1" say it already. */
    private static boolean saidAlready(ApiGroup g, String tag) {
        return TagDesk.needed(g, tag);
    }

    /** V_11.6: clickable Q&A and bug chips (they lead straight to the Q&A / the Lỗi tab). V_11.7: + the server state. */
    private int addQaBugChips(Theme th, NodeLayout nl, ApiGroup g, int x) {
        themythofcrawl.server.Reconcile.GroupState ss = TrackingService.stateOf(g.gid());
        if (ss != null) {
            Theme.Token tk = switch (ss.state()) {
                case SYNCED -> th.success;
                case MISMATCH -> th.warning;
                default -> th.danger;
            };
            nl.serverX0 = x;
            x = addChip(th, nl, ss.chip() + (ss.vulnerable() ? " · VULN" : ""), th.smallBoldFont, tk.fill(), tk.border(), tk.text(),
                    Icons.upload(tk.text(), 10), x, th.scaled(4));
            nl.serverX1 = x - th.scaled(4);
        }
        if (!g.qa().isEmpty()) {
            nl.qaX0 = x;
            x = addChip(th, nl, "Q&A " + g.qa().size(), th.smallBoldFont, th.info.fill(), th.info.border(), th.info.text(),
                    Icons.info(th.info.text(), 10), x, th.scaled(4));
            nl.qaX1 = x - th.scaled(4);
        }
        if (g.openBugCount() > 0) {
            nl.bugX0 = x;
            x = addChip(th, nl, "Lỗi " + g.openBugCount(), th.smallBoldFont, th.danger.fill(), th.danger.border(), th.danger.text(),
                    Icons.alertMark(th.danger.text(), 10), x, th.scaled(4));
            nl.bugX1 = x - th.scaled(4);
        }
        return x;
    }

    private boolean lastGroupEdited;

    /** V_8.2: which ID this row really used ("ID 91"), when it differs from the captured request. */
    private int addSentNoteChip(Theme th, NodeLayout nl, RoleResult r, int x) {
        if (r.original() && lastGroupEdited) {
            Theme.Token ed = th.warning;
            x = addChip(th, nl, "Đã sửa", th.smallBoldFont, ed.fill(), ed.border(), ed.text(),
                    Icons.edit(ed.text(), 10), x, th.scaled(4));
        }
        String note = r.sentNote();
        if (note == null || note.isBlank() || r.status() == null) {
            return x;
        }
        if (note.contains(themythofcrawl.app.Engine.ROUTE_QUIET)) {
            Theme.Token w = th.warning;
            x = addChip(th, nl, "Gửi riêng", th.smallFont, w.fill(), w.border(), w.text(), null, x, th.scaled(4));
        }
        if (note.startsWith(themythofcrawl.app.Engine.ROUTE_BURP) || note.startsWith(themythofcrawl.app.Engine.ROUTE_PROXY)
                || note.startsWith(themythofcrawl.app.Engine.ROUTE_QUIET)) {
            return x;
        }
        int cut = note.indexOf(" · ");
        String shortNote = cut > 0 ? note.substring(0, cut) : note;
        Theme.Token tok = th.info;
        return addChip(th, nl, Text.shortPath(shortNote, 22), th.smallFont, tok.fill(), tok.border(), tok.text(),
                null, x, th.scaled(4));
    }

    private int layoutRoleGrid(Node n, Theme th, NodeLayout nl, int x, int gap) {
        boolean isOrig = n.kind == Node.Kind.ORIG;
        if (!(n.payload instanceof Object[] arr) || arr.length < 2 || !(arr[0] instanceof ApiGroup g)
                || !(arr[1] instanceof RoleResult r)) {
            return layoutRole(n, th, nl, x, gap);
        }
        Color dotCol = isOrig ? th.orig.base() : (n.level == AuditLevel.NONE ? th.dotNone : th.audit(n.level).base());
        x = addLeadIcon(nl, Icons.dot(dotCol, false), x, th.scaled(5));
        if (isOrig) {
            Icon pin = Icons.pin(th.orig.text(), 12);
            nl.pinIcon = pin;
            nl.pinX = x;
            x += pin.getIconWidth() + th.scaled(4);
        }
        Font pf = isOrig ? th.boldFont : th.baseFont;
        x = addPrimary(nl, clip(r.roleName(), pf, treeColEnd(th, nl) - x), pf, isOrig ? th.orig.text() : th.fg, x, gap);

        x = col(nl, TreeColumns.Col.STATUS, x);
        Integer stCode = r.status();
        String st = stCode != null ? String.valueOf(stCode) : Text.nz(r.state());
        nl.statusText = st.isEmpty() ? "-" : st;
        nl.statusFont = stCode != null ? th.boldFont : th.smallFont;
        nl.statusColor = stCode != null ? th.statusColor(stCode) : th.muted;
        nl.statusX = x;

        x = col(nl, TreeColumns.Col.LENGTH, x);
        nl.tailText = r.length() != null ? String.valueOf(r.length()) : "-";
        nl.tailFont = th.monoSmallFont;
        nl.tailColor = th.muted;
        nl.tailX = x;

        x = col(nl, TreeColumns.Col.ROLES, x);
        int first = nl.chipCount;
        String badge = Audit.badge(g, r);
        if (badge != null && !badge.isEmpty()) {
            Theme.Token tok = isOrig ? th.orig : th.audit(n.level);
            Icon ic = isOrig ? Icons.pin(tok.text(), 11)
                    : (n.level != AuditLevel.NONE ? Icons.forAudit(n.level, tok.text()) : null);
            x = addChip(th, nl, Icons.stripLeadingSymbol(badge), th.smallBoldFont, tok.fill(), tok.border(), tok.text(),
                    ic, x, th.scaled(4));
        }
        lastGroupEdited = g.originalEdited();
        return fold(th, nl, first, addSentNoteChip(th, nl, r, x), lastEnd(th, nl));
    }

    private int layoutHeldGrid(Node n, Theme th, NodeLayout nl, int x, int gap) {
        if (!(n.payload instanceof themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr)) {
            return layoutHeldPending(n, th, nl, x, gap);
        }
        nl.fill = th.danger.fill();
        nl.edge = th.danger.border();
        nl.dashedEdge = true;
        x = addLeadIcon(nl, Icons.strategyShield(th.danger.text(), 13), x, th.scaled(4));
        x = addPrimary(nl, clip("Chờ duyệt", th.boldFont, treeColEnd(th, nl) - x), th.boldFont, th.danger.text(), x, gap);
        x = col(nl, TreeColumns.Col.METHOD, x);
        Theme.Token mt = th.method(pr.method());
        addChip(th, nl, pr.method(), th.smallBoldFont, mt.fill(), mt.border(), mt.text(), null, x, gap);
        x = col(nl, TreeColumns.Col.PATH, x);
        putPath(th, nl, pr.path(), th.monoBoldFont, x);
        x = col(nl, TreeColumns.Col.STATUS, x);
        nl.statusText = "chưa gửi";
        nl.statusFont = th.smallBoldFont;
        nl.statusColor = th.danger.text();
        nl.statusX = x;
        x = col(nl, TreeColumns.Col.ROLES, x);
        // V_10.4: is it a new API or another capture of an existing one? (decide before sending)
        String kind = engine != null ? engine.classifyHeld(pr) : "API mới";
        Theme.Token kt = kind.startsWith("API mới") ? th.success : kind.startsWith("Trùng") ? th.dup : th.neutral;
        x = addChip(th, nl, Text.shortPath(kind, 40), th.smallBoldFont, kt.fill(), kt.border(), kt.text(), null, x, gap);
        String host = pr.service() != null ? pr.service().hostLabel() : "";
        String tail = (host.isEmpty() ? "" : host + " · ") + pr.timeHms();
        if (nl.fit.room > 0 && x + getFontMetrics(th.smallFont).stringWidth(tail) > lastEnd(th, nl)) {
            nl.more = join(nl.more, tail);
            tail = x + getFontMetrics(th.smallFont).stringWidth(pr.timeHms()) > lastEnd(th, nl) ? "" : pr.timeHms();
        }
        return tail.isEmpty() ? x : addTail(nl, th, tail, x, gap);
    }

    private int layoutGroup(Node n, Theme th, NodeLayout nl, int x, int gap) {
        if (!(n.payload instanceof ApiGroup g)) {
            x = addLeadIcon(nl, Icons.dot(th.dotNone, false), x, gap);
            return addPrimary(nl, Icons.stripLeadingSymbol(n.label), th.boldFont, th.fg, x, th.scaled(4));
        }
        Color dotCol = n.level == AuditLevel.NONE ? th.dotNone : th.audit(n.level).base();
        x = addLeadIcon(nl, Icons.dot(dotCol, false), x, th.scaled(3));
        if (activeLook != null && activeLook.compact()) {       // V_16.21: beside the table, which says the rest
            return addPrimary(nl, g.gid() + "  " + g.method() + " " + g.shownPath(), th.baseFont, th.fg, x + th.scaled(3), 0);
        }

        // Clickable Copy icon right next to the status dot
        Icon cp = Icons.copy(th.muted);
        nl.copyIcon = cp;
        nl.copyX0 = x;
        nl.copyX1 = x + cp.getIconWidth();
        x = nl.copyX1 + gap;

        // Primary bold "API <gid>"
        x = addPrimary(nl, Text.apiLabel(g.gid()), th.boldFont, th.fg, x, gap);

        // Method pill
        Theme.Token mt = th.method(g.method());
        x = addChip(th, nl, g.method(), th.smallBoldFont, mt.fill(), mt.border(), mt.text(), null, x, gap);

        // Monospace short path (rendered with dimmed {id} / numbers / query)
        String shortP = Text.shortPath(g.shownPath(), 48);
        if (!shortP.isEmpty()) {
            nl.monoPathX = x;
            nl.monoFont = th.monoFont;
            nl.monoPath = shortP.toCharArray();
            nl.monoPathLen = nl.monoPath.length;
            x += getFontMetrics(th.monoFont).charsWidth(nl.monoPath, 0, nl.monoPathLen) + gap;
        }

        // Clickable Excel badge
        if (nl.targetStt != null && !nl.targetStt.isBlank()) {
            boolean row = engine == null || engine.numbers().ofList(g);
            Theme.Token c = row ? th.info : th.neutral;
            int from = x;
            x = addChip(th, nl, (row ? "Excel " : "STT ") + nl.targetStt, th.smallBoldFont, c.fill(), c.border(),
                    c.text(), row ? Icons.excel(c.text(), 11) : null, x, th.scaled(4));
            if (row) {
                nl.excelX0 = from;
                nl.excelX1 = x - th.scaled(4);
            }
        }

        // Clickable Duplicate / Origin lineage badge
        if (g.dupTotal() > 1) {
            nl.dupX0 = x;
            boolean isOrig = nl.originFlag;
            if (isOrig) {
                x = addChip(th, nl, "Gốc · " + g.dupTotal(), th.smallBoldFont, th.orig.fillStrong(), th.orig.border(),
                        th.orig.text(), Icons.star(th.orig.text(), 11), x, th.scaled(4));
            } else {
                ApiGroup orig = engine != null ? engine.originOf(g.bookKey()) : null;
                String dupTxt = orig != null && orig.gid() != g.gid()
                        ? "Lần " + g.dupNo() + " · gốc " + Text.apiLabel(orig.gid())
                        : "Lần " + g.dupNo() + " · gốc đã xóa · còn " + g.dupTotal() + " bản";
                x = addChip(th, nl, dupTxt, th.smallBoldFont, th.dup.fill(), th.dup.border(),
                        th.dup.text(), Icons.dup(th.dup.text(), 11), x, th.scaled(4));
            }
            nl.dupX1 = x - th.scaled(4);
        }

        // Pending chip
        if (g.pending()) {
            x = addChip(th, nl, compactPending(g), th.smallBoldFont,
                    th.pending.fillStrong(), th.pending.border(), th.pending.text(),
                    Icons.hourglass(th.pending.text(), 11), x, th.scaled(4));
        }

        // Verdict pill (audit summary)
        String summary = Audit.summary(g);
        AuditLevel auditLvl = Audit.level(g);
        if (summary != null && !summary.isEmpty()) {
            Theme.Token at = g.results().isEmpty() ? th.orig : th.audit(auditLvl);
            Icon ic = g.results().isEmpty() ? Icons.pin(at.text(), 11) : Icons.forAudit(auditLvl, at.text());
            nl.verdictX0 = x;
            x = addChip(th, nl, compactVerdict(summary), th.smallBoldFont,
                    at.fill(), at.border(), at.text(), ic, x, th.scaled(4));
            nl.verdictX1 = x - th.scaled(4);
        }
        x = addQaBugChips(th, nl, g, x);

        // Action / ID Protection status chip (when proxy-held or ID substituted/restored)
        if (g.activeIdNote() != null && !g.activeIdNote().isBlank()) {
            x = addChip(th, nl, Text.shortPath(g.activeIdNote(), 22), th.smallBoldFont,
                    th.accent.fill(), th.accent.border(), th.accent.text(), null, x, th.scaled(4));
        } else if (g.heldAtProxy()) {
            x = addChip(th, nl, "Chặn Proxy", th.smallBoldFont,
                    th.info.fill(), th.info.border(), th.info.text(), null, x, th.scaled(4));
        }

        // V_10.4: compared with the account above (workspace cha): already reached there, or new for this account
        Boolean inRef = engine != null ? engine.inReference(g) : null;
        if (inRef != null) {
            Theme.Token rt = inRef ? th.neutral : th.accent;
            x = addChip(th, nl, inRef ? "Có ở " + Text.shortPath(engine.referenceLabel(), 14) : "Mới so với " + Text.shortPath(engine.referenceLabel(), 14),
                    th.smallFont, rt.fill(), rt.border(), rt.text(), null, x, th.scaled(4));
        }
        // API Tag chips (REFRESH / INIT / POLLING / custom) + Suspected Refresh hint
        int shownTags = 0;
        for (String tagId : g.tags()) {
            if (shownTags >= 2) {
                break;
            }
            if (saidAlready(g, tagId)) {
                continue;
            }
            ApiTagCatalog.TagDef def = engine != null ? engine.tagCatalog().byId(tagId) : null;
            Theme.Token ttok = Icons.tokenForKey(th, def != null ? def.colorKey() : "warn");
            Icon tic = ApiTagCatalog.TAG_REFRESH.equals(tagId) ? Icons.refresh(ttok.text(), 10) : Icons.tag(ttok.text(), 10);
            x = addChip(th, nl, def != null ? def.label() : tagId, th.smallBoldFont, ttok.fill(), ttok.border(), ttok.text(), tic, x, th.scaled(4));
            shownTags++;
        }
        if (shownTags < 2 && g.suspectedRefresh() && !g.hasTag(ApiTagCatalog.TAG_REFRESH)) {
            x = addChip(th, nl, "Tải lại?", th.smallBoldFont, th.warning.fill(), th.warning.border(),
                    th.warning.text(), Icons.refresh(th.warning.text(), 10), x, th.scaled(4));
        }
        return x;
    }

    private int layoutRole(Node n, Theme th, NodeLayout nl, int x, int gap) {
        boolean isOrig = n.kind == Node.Kind.ORIG;
        if (!(n.payload instanceof Object[] arr) || arr.length < 2 || !(arr[0] instanceof ApiGroup g)
                || !(arr[1] instanceof RoleResult r)) {
            Color dotCol = isOrig ? th.orig.base() : (n.level == AuditLevel.NONE ? th.dotNone : th.audit(n.level).base());
            x = addLeadIcon(nl, Icons.dot(dotCol, false), x, gap);
            return addPrimary(nl, Icons.stripLeadingSymbol(n.label), isOrig ? th.boldFont : th.baseFont,
                    isOrig ? th.orig.text() : th.fg, x, th.scaled(4));
        }

        Color dotCol = isOrig ? th.orig.base() : (n.level == AuditLevel.NONE ? th.dotNone : th.audit(n.level).base());
        x = addLeadIcon(nl, Icons.dot(dotCol, false), x, th.scaled(5));

        if (isOrig) {
            Icon pin = Icons.pin(th.orig.text(), 12);
            nl.pinIcon = pin;
            nl.pinX = x;
            x += pin.getIconWidth() + th.scaled(4);
        }

        x = addPrimary(nl, r.roleName(), isOrig ? th.boldFont : th.baseFont, isOrig ? th.orig.text() : th.fg, x, gap);

        Integer stCode = r.status();
        String st = stCode != null ? String.valueOf(stCode) : Text.nz(r.state());
        if (!st.isEmpty()) {
            nl.statusText = st;
            nl.statusFont = stCode != null ? th.boldFont : th.smallFont;
            nl.statusColor = stCode != null ? th.statusColor(stCode) : th.muted;
            nl.statusX = x;
            x += getFontMetrics(nl.statusFont).stringWidth(st) + gap;
        }

        String lenText = r.length() != null ? r.length() + " B" : "-";
        nl.tailText = lenText;
        nl.tailFont = th.monoSmallFont;
        nl.tailColor = th.muted;
        nl.tailX = x;
        x += getFontMetrics(th.monoSmallFont).stringWidth(lenText) + gap;

        String badge = Audit.badge(g, r);
        if (badge != null && !badge.isEmpty()) {
            Theme.Token tok = isOrig ? th.orig : th.audit(n.level);
            Icon ic = isOrig ? Icons.pin(tok.text(), 11)
                    : (n.level != AuditLevel.NONE ? Icons.forAudit(n.level, tok.text()) : null);
            x = addChip(th, nl, Icons.stripLeadingSymbol(badge), th.smallBoldFont, tok.fill(), tok.border(), tok.text(),
                    ic, x, th.scaled(4));
        }
        lastGroupEdited = g.originalEdited();
        return addSentNoteChip(th, nl, r, x);
    }

    private int layoutGhost(Node n, Theme th, NodeLayout nl, int x, int gap) {
        x = addLeadIcon(nl, Icons.ghost(th.muted, 12), x, gap);
        return addPrimary(nl, Icons.stripLeadingSymbol(n.label), th.italicFont, th.muted, x, th.scaled(4));
    }

    private int layoutPlace(Node n, Theme th, NodeLayout nl, int x, int gap) {
        boolean isOld = n.payload instanceof Object[] arr && arr.length > 2 && "old".equals(arr[2]);
        Icon ic = isOld ? Icons.pin(th.orig.text(), 12) : Icons.plus(th.accent.text(), 12);
        x = addLeadIcon(nl, ic, x, gap);
        return addPrimary(nl, Icons.stripInlineSymbols(n.label), th.baseFont, th.muted, x, th.scaled(4));
    }

    private int layoutSimple(Node n, Theme th, NodeLayout nl, int x, int gap) {
        return addPrimary(nl, Icons.stripLeadingSymbol(n.label), th.baseFont, th.muted, x, gap);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Theme th = activeTheme != null ? activeTheme : Theme.current();
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            NodeLayout nl = active;
            if (nl == null) {
                if (activeSelected) {
                    g2.setColor(th.selectionBg);
                    g2.fillRect(0, 0, w - 1, h - 1);
                }
                g2.setColor(th.grid);
                g2.drawLine(0, h - 1, w - 1, h - 1);
                g2.setFont(th.baseFont);
                g2.setColor(activeSelected ? th.selectionFg : th.fg);
                FontMetrics fm = g2.getFontMetrics(th.baseFont);
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(currentText, th.scaled(6), ty);
                return;
            }

            // V_16.15: in a branch tree the decorator already painted the band of a picked row, across the whole tree;
            // the row keeps its own colours on it
            BranchColorPainter look = activeLook;
            boolean inverted = activeSelected && look == null;
            Color under = look == null ? null : activeSelected ? th.rowPick : nl.under;
            if (nl.gapTop > 0) {
                g2.translate(0, nl.gapTop);
                h -= nl.gapTop;
            }
            Color fill = inverted ? th.selectionBg : activeSelected ? null : nl.fill;
            Color edge = inverted ? Theme.mix(th.selectionBg, th.fg, 0.3) : nl.edge;
            if (fill != null) {
                g2.setColor(fill);
                g2.fillRect(0, 0, w - 1, h - 1);
            }
            if (edge != null) {
                Stroke prev = g2.getStroke();
                if (nl.dashedEdge) {
                    g2.setStroke(DASHED_STROKE);
                }
                g2.setColor(edge);
                g2.drawRect(0, 0, w - 1, h - 2);
                if (nl.dashedEdge) {
                    g2.setStroke(prev);
                }
            }

            // Tree-Table horizontal row border and vertical column cell separators
            g2.setColor(th.grid);
            if (look == null) {
                g2.drawLine(0, h - 1, w - 1, h - 1);
            }
            int divPad = th.scaled(3);
            // V_7.0 grid rows: correct the estimated node x with the real painted x so columns line up exactly
            int shift = nl.grid && nl.alignFrom >= 0 && getParent() instanceof javax.swing.CellRendererPane
                    ? nl.estNodeX - getX() : 0;
            int af = nl.grid ? nl.alignFrom : Integer.MAX_VALUE;
            if (nl.grid) {
                for (TreeColumns.Col c : TreeColumns.Col.values()) {
                    if (c == TreeColumns.Col.TREE) {
                        continue;
                    }
                    int cx = nl.fit.start(c) - nl.estNodeX + shift - 1;
                    if (cx > 0 && cx < w) {
                        g2.drawLine(cx, 2, cx, h - 3);
                    }
                }
            }
            if (look == null) {
                if (!nl.grid && nl.monoPathLen > 0 && nl.monoPathX > divPad) {
                    g2.drawLine(nl.monoPathX - divPad, 2, nl.monoPathX - divPad, h - 3);
                }
                if (nl.statusText != null && !nl.statusText.isEmpty() && nl.statusX > divPad) {
                    g2.drawLine(nl.statusX - divPad, 2, nl.statusX - divPad, h - 3);
                }
                if (nl.tailText != null && !nl.tailText.isEmpty() && nl.tailX > divPad) {
                    g2.drawLine(nl.tailX - divPad, 2, nl.tailX - divPad, h - 3);
                }
                if (nl.chipCount > 0 && nl.chips[0].x > divPad) {
                    g2.drawLine(nl.chips[0].x - divPad, 2, nl.chips[0].x - divPad, h - 3);
                }
            }

            if (nl.leadIcon != null) {
                nl.leadIcon.paintIcon(this, g2, nl.leadX, (h - nl.leadIcon.getIconHeight()) / 2);
            }
            if (nl.copyIcon != null) {
                Icon cp = inverted ? Icons.copy(th.selectionFg) : nl.copyIcon;
                cp.paintIcon(this, g2, nl.copyX0, (h - cp.getIconHeight()) / 2);
            }
            if (nl.pinIcon != null) {
                Icon pin = inverted ? Icons.pin(th.selectionFg, 12) : nl.pinIcon;
                pin.paintIcon(this, g2, nl.pinX, (h - pin.getIconHeight()) / 2);
            }

            if (nl.primaryText != null && !nl.primaryText.isEmpty()) {
                g2.setFont(nl.primaryFont);
                FontMetrics fm = g2.getFontMetrics(nl.primaryFont);
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                Color c = inverted ? th.selectionFg : ink(th, nl.primaryColor, under);
                if (nl.parts != null) {
                    drawChain(g2, th, nl, fm, c, ty, under);
                } else {
                    g2.setColor(c);
                    boolean cut = look != null && look.compact() && fm.stringWidth(nl.primaryText) > w - nl.primaryX;
                    drawStringZeroAlloc(g2, cut ? themythofcrawl.ui.kit.BarButton.clip(nl.primaryText, fm, w - nl.primaryX) : nl.primaryText,
                            nl.primaryX, ty);
                }
            }

            if (nl.monoPathLen > 0) {
                g2.setFont(nl.monoFont);
                FontMetrics fm = g2.getFontMetrics(nl.monoFont);
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                Color quiet = ink(th, th.muted, under);
                Color baseCol = inverted ? th.selectionFg : nl.dim ? quiet : th.fg;
                Color mutedCol = inverted ? th.selectionFg : quiet;
                AuditRenderer.drawPathBuffer(g2, fm, nl.monoPath, nl.monoPathLen, -1,
                        nl.monoPathX + (nl.monoPathX >= af ? shift : 0), ty, baseCol, mutedCol);
            }

            if (nl.statusText != null && !nl.statusText.isEmpty()) {
                g2.setFont(nl.statusFont);
                FontMetrics fm = g2.getFontMetrics(nl.statusFont);
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.setColor(inverted ? th.selectionFg : ink(th, nl.statusColor, under));
                drawStringZeroAlloc(g2, nl.statusText, nl.statusX + (nl.statusX >= af ? shift : 0), ty);
            }

            if (nl.tailText != null && !nl.tailText.isEmpty()) {
                g2.setFont(nl.tailFont);
                FontMetrics fm = g2.getFontMetrics(nl.tailFont);
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.setColor(inverted ? th.selectionFg : ink(th, nl.tailColor, under));
                drawStringZeroAlloc(g2, nl.tailText, nl.tailX + (nl.tailX >= af ? shift : 0), ty);
            }

            if (nl.sttText != null) {
                g2.setFont(th.smallBoldFont);
                FontMetrics fm = g2.getFontMetrics(th.smallBoldFont);
                g2.setColor(inverted ? th.selectionFg : ink(th, nl.dim ? th.muted : th.fg, under));
                drawStringZeroAlloc(g2, nl.sttText, nl.sttX + (nl.sttX >= af ? shift : 0), (h - fm.getHeight()) / 2 + fm.getAscent());
            }

            if (nl.roleCount > 0 && nl.roleX >= 0) {
                int sq = Math.max(8, th.scaled(10));
                int rx = nl.roleX + (nl.roleX >= af ? shift : 0);
                int ry = (h - sq) / 2;
                for (int i = 0; i < nl.roleCount; i++) {
                    g2.setColor(nl.roleColors[i]);
                    g2.fillRect(rx, ry, nl.roleW, sq);
                    if (inverted) {
                        g2.setColor(th.selectionFg);
                        g2.drawRect(rx, ry, nl.roleW - 1, sq - 1);
                    }
                    rx += nl.roleW + nl.roleGap;
                }
            }

            int pillH = look != null ? Math.min(th.scaled(19), h - th.scaled(5)) : Math.max(th.scaled(15), h - th.scaled(7));
            int pillY = (h - pillH) / 2;
            int ip = th.scaled(6);
            for (int i = 0; i < nl.chipCount; i++) {
                Chip ch = nl.chips[i];
                int chx = ch.x + (ch.x >= af ? shift : 0);
                g2.setColor(ch.fill);
                g2.fillRect(chx, pillY, ch.w - 1, pillH - 1);
                g2.setColor(ch.border);
                g2.drawRect(chx, pillY, ch.w - 1, pillH - 1);
                int cx = chx + ip;
                if (ch.icon != null) {
                    ch.icon.paintIcon(this, g2, cx, pillY + (pillH - ch.icon.getIconHeight()) / 2);
                    cx += ch.icon.getIconWidth() + (ch.text.isEmpty() ? 0 : th.scaled(3));
                }
                if (!ch.text.isEmpty()) {
                    g2.setFont(ch.font);
                    FontMetrics fm = g2.getFontMetrics(ch.font);
                    int ty = pillY + (pillH - fm.getHeight()) / 2 + fm.getAscent();
                    g2.setColor(ch.fg);
                    drawStringZeroAlloc(g2, ch.text, cx, ty);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    /** A colour that can be read on the row; unchanged outside a branch tree. */
    private Color ink(Theme th, Color c, Color under) {
        return activeLook == null || under == null || c == null ? c : activeLook.readable(th, c, under);
    }

    private void drawChain(Graphics2D g2, Theme th, NodeLayout nl, FontMetrics fm, Color c, int ty, Color under) {
        Color quiet = ink(th, th.muted, under);
        for (int i = 0; i < nl.parts.length; i++) {
            g2.setColor(activePart < 0 || activePart == i ? c : quiet);
            g2.drawString(nl.parts[i], nl.partX[i], ty);
            if (activePart == i) {
                g2.fillRect(nl.partX[i], ty + Math.max(2, fm.getDescent() - 1), nl.partW[i], th.scaled(2));
            }
            if (i + 1 < nl.parts.length) {
                g2.setColor(quiet);
                g2.drawString(Hierarchy.SEP, nl.partX[i] + nl.partW[i], ty);
            }
        }
    }

    private void drawStringZeroAlloc(Graphics2D g2, String s, int x, int y) {
        int n = s.length();
        if (n <= plainScratch.length) {
            s.getChars(0, n, plainScratch, 0);
            g2.drawChars(plainScratch, 0, n, x, y);
        } else {
            g2.drawString(s, x, y);
        }
    }

    @Override
    public Dimension getPreferredSize() {
        Theme th = activeTheme != null ? activeTheme : Theme.current();
        if (active == null) {
            FontMetrics fm = getFontMetrics(th.baseFont);
            int w = th.scaled(16) + fm.stringWidth(currentText);
            return new Dimension(w + 6 + w / 20, Math.max(Theme.ROW_TREE, th.scaled(Theme.ROW_TREE)));
        }
        if (active.fit.room > 0 && active.grid) {
            // the row reaches to the right edge, wherever that will be: the tree keeps the widths of its rows
            return new Dimension(ACROSS, active.totalH);
        }
        // Preserve HiDPI scaling slack so rightmost chips never clip
        int w = active.totalW;
        return new Dimension(w + 8 + w / 20, active.totalH);
    }
}
