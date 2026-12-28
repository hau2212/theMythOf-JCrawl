package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JTree;
import javax.swing.UIManager;
import javax.swing.tree.TreeCellRenderer;

import themythofcrawl.app.Engine;
import themythofcrawl.app.TagDesk;
import themythofcrawl.core.BranchProgress;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.Text;
import themythofcrawl.core.TreeSpacing;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/**
 * What stands on a row of a branch tree. V_16.23: two shapes, chosen by {@link BranchColorPainter#sections()}:
 * the list of branches (an icon and a name on each row) and the APIs under headings (on the columns of {@link TreeColumns}).
 * What is behind the words, how tall a row is and what stands at the right edge of the list is the painter's.
 */
public final class TreeRenderer extends JComponent implements TreeCellRenderer, ThemedTree.ExtensionRenderer {
    private static final long serialVersionUID = 1L;
    /** Wider than any screen. */
    private static final int ACROSS = 1 << 15;
    /** V_12.8: a branch name longer than this is shortened in the middle on its row. */
    static final int MAX_NAME_CHARS = 48;
    /** The same for each name when three or more stand on one row. */
    static final int MAX_PART_CHARS = 30;
    /** What is left of each name when the row is wider than the tree. */
    private static final int[] PART_CHARS = {24, 18, 13, 9, 6};
    /** What can be done with an API right on its row, from the left. */
    private static final BranchTree.Chip[] ACTIONS = {BranchTree.Chip.COPY, BranchTree.Chip.SEND, BranchTree.Chip.MOVE, BranchTree.Chip.MENU};
    private static final BranchTree.Chip[] FEW = {BranchTree.Chip.SEND, BranchTree.Chip.MENU};

    private record Word(String text, Font font, Color ink, int x) {
    }

    /** A label with an edge; {@code does}: what a click on it does, null = it only says something. */
    private static final class Chip {
        private final Theme.Token look;
        private final Icon icon;
        private final BranchTree.Chip does;
        private String text;
        private int x;
        private int w;

        Chip(String text, Theme.Token look, Icon icon, BranchTree.Chip does) {
            this.text = text;
            this.look = look;
            this.icon = icon;
            this.does = does;
        }
    }

    /** A place on the row where a click does something. */
    private record Zone(int from, int to, BranchTree.Chip does) {
    }

    /** A chip there was no room for; {@code does}: what a click on it would do, null = it only says something. */
    record Folded(String text, BranchTree.Chip does) {
    }

    /** What a row of an API or a branch says; when it is another one the row is laid out again. */
    private record State(Object a, Object b, int results, boolean pending, int dupTotal, int dupNo, boolean origin, boolean held, int tags,
                         boolean refresh, String note, String stt, int qa, int bugs, boolean lostOk, Object server, String lit) {
        static State kind(String sig) {
            return new State(sig, null, 0, false, 0, 0, false, false, 0, false, null, null, 0, 0, false, null, null);
        }
    }

    private static final class Row {
        private Theme theme;
        private int gen;
        private State state;
        private boolean dim;
        private boolean columns;
        private BranchProgress.Count far = BranchProgress.Count.NONE;
        private TreeColumns.Fit fit;
        private themythofcrawl.core.IconStyle icons;
        private TreeSpacing.Size size;
        private boolean acting;
        private int at;
        private int room;

        private int wide;
        private int tall;
        private int gap;
        private Color under;

        private Icon lead;
        private int leadX;
        /** The name, or several of them with an arrowhead between two; {@code quiet}: so many of the first ones are only the way to the last. */
        private String[] names;
        private int[] nameX;
        private int[] nameW;
        private int quiet;
        private Font font;
        private Color ink;
        private int nameEnd;

        private final List<Word> words = new ArrayList<>();
        private char[] path;
        private Font pathFont;
        private int pathX;
        private ApiGroup squares;
        private int squaresX;
        private int squaresRoom;
        private final List<Chip> chips = new ArrayList<>();
        private final List<Zone> zones = new ArrayList<>();
        private List<Folded> folded = List.of();
        private int actionsX = -1;
        private BranchTree.Chip[] actions = {};
        /** What found no room on the row, for the tooltip. */
        private String more;
        private ApiGroup api;

        void clear() {
            lead = null;
            names = null;
            quiet = 0;
            words.clear();
            path = null;
            squares = null;
            chips.clear();
            zones.clear();
            folded = List.of();
            actionsX = -1;
            actions = new BranchTree.Chip[0];
            more = null;
            api = null;
        }

        void also(String s) {
            if (s != null && !s.isEmpty()) {
                more = more == null || more.isEmpty() ? s : more + " · " + s;
            }
        }
    }

    private final transient Engine engine;
    private transient Row active;
    private transient BranchColorPainter look;
    private transient Theme theme;
    private boolean picked;
    private boolean showsActions;
    private boolean under;
    /** Which name of a chain was clicked; -1 = the row as a whole. */
    private int part = -1;
    private String said = "";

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

    /** What the row is called. */
    public String getText() {
        return said;
    }

    private static Theme themeOf(JTree tree) {
        Color bg = tree != null && tree.getBackground() != null ? tree.getBackground() : UIManager.getColor("Tree.background");
        Color fg = UIManager.getColor("Tree.textForeground") != null ? UIManager.getColor("Tree.textForeground") : tree != null ? tree.getForeground() : null;
        return Theme.of(bg, fg);
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded, boolean leaf, int row, boolean hasFocus) {
        theme = themeOf(tree);
        look = BranchColorPainter.of(tree);
        picked = selected;
        under = look != null && row >= 0 && look.hovered() == row;
        showsActions = under || selected && tree != null && tree.getSelectionCount() == 1;
        if (!(value instanceof Node n)) {
            active = null;
            said = value == null ? "" : String.valueOf(value);
            return this;
        }
        active = rowOf(tree, n, showsActions);
        part = selected && n.chain().size() > 1 && !n.branch().equals(n.payload) ? n.chain().indexOf(n.branch()) : -1;
        // V_12.8: the full path on hover (long names are shortened on the row); V_16.21: also what found no room on an API row
        setToolTipText(n.kind == Node.Kind.FOLDER && n.payload instanceof String p ? p : active.more);
        said = active.names != null ? String.join(Hierarchy.SEP, active.names) : Icons.stripLeadingSymbol(n.label);
        return this;
    }

    /** What the place under the mouse does or means; x from the beginning of the row. */
    @Override
    public String getToolTipText(MouseEvent e) {
        Zone z = active == null ? null : zone(active, e.getX());
        String say = z == null ? null : switch (z.does) {
            case COPY -> "Chép STT và đường dẫn";
            case SEND -> "Gửi API này tới site, bằng mọi vai trò đang bật (Ctrl+Enter)";
            case MOVE -> "Chuyển sang nhánh khác";
            case MENU -> "Thêm việc khác với API này";
            case EXCEL -> "Dòng này trong file danh sách, bấm để xem";
            case ROLES -> active.api == null ? null : ApiCells.roles(active.api);
            default -> null;
        };
        return say != null ? say : getToolTipText();
    }

    private static Zone zone(Row r, int x) {
        for (Zone z : r.zones) {
            if (x >= z.from - 2 && x <= z.to + 2) {
                return z;
            }
        }
        return null;
    }

    /** What a click at {@code x} (from the beginning of the row) does, null = it only picks the row. */
    BranchTree.Chip hitTestChip(JTree tree, Node node, int x) {
        Zone z = tree == null || node == null || node.kind != Node.Kind.GROUP ? null : zone(rowOf(tree, node), x);
        return z == null ? null : z.does;
    }

    /** V_16.15: the branch whose name is at {@code x} on a row that stands for several branches; null elsewhere. */
    String partAt(JTree tree, Node node, int x) {
        if (node.kind != Node.Kind.FOLDER || node.chain().size() < 2) {
            return null;
        }
        Row r = rowOf(tree, node);
        for (int i = 0; r.names != null && i < r.names.length; i++) {
            if (x >= r.nameX[i] && x <= r.nameX[i] + r.nameW[i]) {
                return node.chain().get(i);
            }
        }
        return null;
    }

    /** Where the last thing that is written on this row ends, from the beginning of the row. */
    int written(JTree tree, Node node) {
        Row r = rowOf(tree, node);
        int end = r.nameEnd;
        for (Word x : r.words) {
            end = Math.max(end, x.x + getFontMetrics(x.font).stringWidth(x.text));
        }
        for (Chip c : r.chips) {
            end = Math.max(end, c.x + c.w);
        }
        return end;
    }

    /** What stands behind the chip "+n" of this row. */
    List<Folded> folded(JTree tree, Node node) {
        return rowOf(tree, node).folded;
    }

    // =================================================================== laying out
    /** As the row under the mouse is laid out: that is the one that is asked what is where. */
    private Row rowOf(JTree tree, Node n) {
        return rowOf(tree, n, true);
    }

    /** {@code acting}: the row shows what can be done with it at its right end, so there is less room for the rest. */
    private Row rowOf(JTree tree, Node n, boolean acting) {
        Theme th = themeOf(tree);
        int gen = Theme.generation();
        BranchColorPainter p = BranchColorPainter.of(tree);
        boolean dim = p != null && p.dimmed(n), columns = p != null && p.sections();
        BranchProgress.Count far = columns ? p.progressOf(n) : BranchProgress.Count.NONE;
        TreeColumns.Fit fit = TreeColumns.fit(tree, th);
        int at = TreeColumns.nodeX(tree, n.getLevel()), room = tree instanceof ThemedTree t && t.fits() && tree.getWidth() > 0 ? tree.getWidth() : 0;
        State s = state(n);
        if (n.renderCache instanceof Row r && r.theme == th && r.gen == gen && r.dim == dim && r.columns == columns && r.icons == Icons.style() && (r.acting == acting || r.api == null) && size(p).equals(r.size) && r.at == at
                && r.room == room && (!columns || r.fit == fit && r.far.equals(far)) && Objects.equals(r.state, s)) {
            return r;
        }
        Row r = n.renderCache instanceof Row was ? was : new Row();
        r.clear();
        r.theme = th;
        r.gen = gen;
        r.state = s;
        r.far = far;
        r.dim = dim;
        r.columns = columns;
        r.icons = Icons.style();
        r.acting = acting;
        r.size = size(p);
        r.fit = fit;
        r.at = at;
        r.room = room;
        r.under = p == null ? th.bg : p.tint(th, n, dim);
        lay(n, th, r, p);
        r.gap = p == null ? 0 : p.gap(th, n);
        r.tall = p == null ? th.scaled(Theme.ROW_TREE) : p.height(th, n);
        n.renderCache = r;
        return r;
    }

    private State state(Node n) {
        if (n.payload instanceof ApiGroup g) {
            return new State(g.auditSummary(), g.origStatus(), g.results().size(), g.pending(), g.dupTotal(), g.dupNo(), origin(g), g.heldAtProxy(), g.tags().size(),
                    g.suspectedRefresh(), g.activeIdNote(), engine != null ? engine.numbers().of(g) : g.target() != null ? g.target().sttText() : null,
                    g.qa().size(), g.openBugCount(), g.recoverableOk(), TrackingService.stateOf(g.gid()), look == null ? null : look.word(g));
        }
        if (n.kind == Node.Kind.FOLDER && engine != null && n.payload instanceof String) {
            NodeTypeCatalog.NodeType nt = engine.nodeTypeOf(n.chain().get(0));
            return State.kind(nt.id() + "|" + nt.iconKind() + "|" + nt.colorKey() + "|" + nt.monogram() + "|" + nt.imagePath() + "|" + nt.customHex() + nt.boxed());
        }
        return null;
    }

    private boolean origin(ApiGroup g) {
        return engine != null ? engine.isOrigin(g) : g.dupNo() == 1;
    }

    private void lay(Node n, Theme th, Row r, BranchColorPainter p) {
        int x = th.scaled(6), gap = th.scaled(8);
        if (r.columns) {
            switch (n.kind) {
                case FOLDER -> heading(n, th, r, p, x, gap);
                case CLUSTER, STATICS -> bundle(n, th, r, x, gap);
                case GROUP -> api(n, th, r, (ApiGroup) n.payload);
                case ORIG, ROLE -> role(n, th, r, (ApiGroup) ((Object[]) n.payload)[0], (RoleResult) ((Object[]) n.payload)[1]);
                case HELD_PENDING -> held(th, r, (PendingRequest) n.payload, x);
                default -> line(n, th, r, x, gap);
            }
            r.wide = ACROSS;
            return;
        }
        // the list: an icon and a name; the numbers stand at the right edge, see BranchColorPainter
        switch (n.kind) {
            case FOLDER -> {
                Font f = n.firstLevel() <= 1 ? th.boldFont : th.baseFont;
                x = lead(r, branchIcon(n, th, p, th.scaled(16)), x, gap);
                if (n.chain().size() > 1) {
                    r.quiet = 0;
                    names(th, r, n.chain().stream().map(Hierarchy::leaf).toList(), f, th.fg, x, r.room == 0 ? Integer.MAX_VALUE : r.room - r.at - th.scaled(74));
                } else {
                    name(r, n.folderMeta != null ? shortName(n.folderMeta.name()) : Icons.stripLeadingSymbol(n.label), f, th.fg, x);
                }
            }
            case ROOT -> name(r, n.folderMeta != null ? n.folderMeta.name() : Icons.stripLeadingSymbol(n.label), th.boldFont, th.fg,
                    lead(r, Icons.layers(th.muted, th.scaled(16)), x, gap));
            case GROUP -> {
                ApiGroup g = n.payload instanceof ApiGroup a ? a : null;
                x = lead(r, dot(th, n.level), x, th.scaled(5));
                name(r, g == null ? Icons.stripLeadingSymbol(n.label) : g.gid() + "  " + g.method() + " " + g.shownPath(), th.baseFont, th.fg, x);
                r.more = g == null ? null : g.method() + " " + g.shownPath();
            }
            case HELD_PENDING -> {
                x = lead(r, Icons.strategyShield(th.danger.text(), th.scaled(14)), x, gap);
                name(r, n.payload instanceof PendingRequest pr ? pr.method() + " " + Text.shortPath(pr.path(), 48) : n.label, th.boldFont, th.danger.text(), x);
                r.more = n.label;
            }
            case CLUSTER, STATICS -> name(r, n.folderMeta != null ? n.folderMeta.name() : Icons.stripLeadingSymbol(n.label), th.mediumFont, bundleInk(n, th).text(),
                    lead(r, bundleIcon(n, th), x, gap));
            default -> line(n, th, r, x, gap);
        }
        r.wide = r.nameEnd + th.scaled(r.room == 0 ? 90 : 8);
        if (r.room > 0) {
            r.wide = Math.min(r.wide, Math.max(th.scaled(20), r.room - r.at));
        }
    }

    private static Icon dot(Theme th, AuditLevel l) {
        return Icons.dot(l == AuditLevel.NONE ? th.dotNone : th.audit(l).base(), false);
    }

    private static int lead(Row r, Icon i, int x, int gap) {
        r.lead = i;
        r.leadX = x;
        return i == null ? x : x + i.getIconWidth() + gap;
    }

    private void name(Row r, String s, Font f, Color ink, int x) {
        r.names = new String[] {s == null ? "" : s};
        r.nameX = new int[] {x};
        r.nameW = new int[] {getFontMetrics(f).stringWidth(r.names[0])};
        r.font = f;
        r.ink = ink;
        r.nameEnd = x + r.nameW[0];
    }

    /** Several names on one row, each where it can be clicked on its own; they all give way a little when they do not fit. */
    private void names(Theme th, Row r, List<String> all, Font f, Color ink, int x, int room) {
        int n = all.size(), first = n > 2 ? MAX_PART_CHARS : MAX_NAME_CHARS;
        Font way = r.quiet > 0 ? th.baseFont : f;
        FontMetrics strong = getFontMetrics(f), soft = getFontMetrics(way);
        r.names = new String[n];
        r.nameX = new int[n];
        r.nameW = new int[n];
        r.font = f;
        r.ink = ink;
        for (int round = -1; round < PART_CHARS.length; round++) {
            int at = x, most = round < 0 ? first : PART_CHARS[round];
            for (int i = 0; i < n; i++) {
                // the last name is the one that counts: with only a way before it, it keeps its letters the longest
                int may = i == n - 1 && r.quiet > 0 && round >= 0 ? Math.max(most, PART_CHARS[Math.max(0, round - 2)]) : most;
                r.names[i] = shortName(all.get(i), may);
                r.nameX[i] = at;
                r.nameW[i] = (i < r.quiet ? soft : strong).stringWidth(r.names[i]);
                at += r.nameW[i] + (i + 1 < n ? between(th) : 0);
            }
            r.nameEnd = at;
            if (at - x <= room) {
                return;
            }
        }
    }

    /** From the end of a name to the next one on the same row: the arrowhead with the chosen distance on both sides. */
    private int between(Theme th) {
        return th.scaled(8) + 2 * th.scaled(space());
    }

    private int space() {
        return look != null ? look.size().gap() / 2 + 1 : engine != null ? engine.config().treeSize().gap() / 2 + 1 : 5;
    }

    private static TreeSpacing.Size size(BranchColorPainter p) {
        return p == null ? TreeSpacing.NORMAL.size : p.size();
    }

    static String shortName(String name) {
        return shortName(name, MAX_NAME_CHARS);
    }

    private static String shortName(String name, int max) {
        if (name == null || name.length() <= max) {
            return name;
        }
        int dots = max > 8 ? 3 : 2, head = (max - dots) * 2 / 3;
        return name.substring(0, head).stripTrailing() + "...".substring(0, dots) + name.substring(name.length() - (max - head - dots)).stripLeading();
    }

    /** V_12.8: the picture of a branch in the colour of its cluster, the same one on every page. */
    private Icon branchIcon(Node n, Theme th, BranchColorPainter p, int size) {
        String at = n.chain().isEmpty() ? null : n.chain().get(0);
        Theme.Token colour = p == null ? null : p.iconToken(th, at);
        return Icons.nodeIcon(engine == null || at == null ? null : engine.nodeTypeOf(at), th, size, colour);
    }

    private static Theme.Token bundleInk(Node n, Theme th) {
        return n.payload instanceof GroupCluster c ? Icons.tokenForKey(th, c.colorKey()) : th.slate;
    }

    private static Icon bundleIcon(Node n, Theme th) {
        return n.kind == Node.Kind.STATICS ? Icons.vectorIcon("file", th.muted, th.scaled(16)) : Icons.cluster(bundleInk(n, th).text(), th.scaled(16));
    }

    /** V_15.12: short words of a verdict; the colour says how bad it is. */
    static String compactVerdict(String raw) {
        String s = Icons.stripLeadingSymbol(raw == null ? "" : raw).trim();
        // V_16.23: "2 cần xem", as on the other pages; how many APIs there are stands beside it
        return s.startsWith("Chưa gửi") ? "Chưa gửi" : s.replace("Tài khoản crawl · ", "").replaceFirst("^(\\d+)/\\d+ (?=cần xem)", "$1 ");
    }

    static String compactPending(ApiGroup g) {
        if (g.dupPending()) {
            return "Giữ lần " + g.dupNo() + "?";
        }
        return g.placeHint() != null ? "Về chỗ cũ?" : "Chờ xác nhận";
    }

    // ------------------------------------------------------------------- the APIs under headings
    /** A heading: the picture, the way to the branch in grey, its name, how many APIs lie right in it and what is wrong with them. */
    private void heading(Node n, Theme th, Row r, BranchColorPainter p, int x, int gap) {
        x = lead(r, branchIcon(n, th, p, th.scaled(18)), x, th.scaled(9));
        List<String> all = n.way.isEmpty() ? List.of(Hierarchy.leaf((String) n.payload)) : n.way;
        Node.FolderMeta m = n.folderMeta;
        List<Chip> chips = new ArrayList<>();
        if (m != null && m.pendingChip() != null) {
            chips.add(new Chip(m.pendingChip(), th.warning, null, null));
        }
        if (m != null && n.level.flagged()) {
            chips.add(new Chip(compactVerdict(m.verdictChip()), th.audit(n.level), null, null));
        }
        String count = m == null || m.countChip() == null ? "" : m.countChip().replaceFirst("^\\d+ API", "$0" + r.far.after(n.lying));
        int after = getFontMetrics(th.baseFont).stringWidth(count) + gap + chips.stream().mapToInt(c -> chipWidth(th, c) + gap).sum();
        int room = r.room == 0 ? Integer.MAX_VALUE : r.room - r.at - x - after - gap;
        r.quiet = all.size() - 1;
        names(th, r, all, th.branchFont, th.fg, x, room);
        x = r.nameEnd + th.scaled(10);
        r.words.add(new Word(count, th.baseFont, th.muted, x));
        x += getFontMetrics(th.baseFont).stringWidth(count) + th.scaled(12);
        for (Chip c : chips) {
            x = put(th, r, c, x) + gap;
        }
    }

    /** "Nhóm" of the user, or the static files of a branch: one row for all of them, open or closed. */
    private void bundle(Node n, Theme th, Row r, int x, int gap) {
        x = lead(r, bundleIcon(n, th), x, gap);
        Node.FolderMeta m = n.folderMeta;
        name(r, m != null ? m.name() : Icons.stripLeadingSymbol(n.label), n.kind == Node.Kind.STATICS ? th.baseFont : th.boldFont,
                n.kind == Node.Kind.STATICS ? th.muted : bundleInk(n, th).text(), x);
        x = r.nameEnd + th.scaled(10);
        if (m == null) {
            return;
        }
        if (m.countChip() != null && !m.countChip().isEmpty()) {
            r.words.add(new Word(m.countChip(), th.baseFont, th.muted, x));
            x += getFontMetrics(th.baseFont).stringWidth(m.countChip()) + th.scaled(12);
        }
        if (m.pendingChip() != null) {
            x = put(th, r, new Chip(m.pendingChip(), th.warning, null, null), x) + gap;
        }
        if (n.level.flagged()) {
            put(th, r, new Chip(compactVerdict(m.verdictChip()), th.audit(n.level), null, null), x);
        }
    }

    private void line(Node n, Theme th, Row r, int x, int gap) {
        boolean gone = n.kind == Node.Kind.GHOST || n.kind == Node.Kind.GHOSTS || n.kind == Node.Kind.MISSING || n.kind == Node.Kind.MISSINGS;
        Icon i = switch (n.kind) {
            case GHOST, GHOSTS, MISSING, MISSINGS -> Icons.ghost(th.muted, th.scaled(13));
            case PLACE -> n.payload instanceof Object[] a && a.length > 2 && "old".equals(a[2]) ? Icons.pin(th.orig.text(), th.scaled(13)) : Icons.plus(th.accent.text(), th.scaled(13));
            case APIS -> Icons.api(th.muted, th.scaled(13));
            case ORIG, ROLE -> dot(th, n.level);
            default -> null;
        };
        x = lead(r, i, x, gap);
        String s = n.kind == Node.Kind.APIS && n.folderMeta != null ? n.folderMeta.name() + ", " + n.folderMeta.countChip() : Icons.stripInlineSymbols(Icons.stripLeadingSymbol(n.label));
        if (r.room > 0) {
            String cut = BarButton.clip(s, getFontMetrics(th.baseFont), r.room - r.at - x - th.scaled(8));
            r.more = cut.equals(s) ? null : s;
            s = cut;
        }
        name(r, s, gone ? th.italicFont : th.baseFont, th.muted, x);
    }

    /** Where a column begins, from the beginning of the row. */
    private static int col(Theme th, Row r, TreeColumns.Col c) {
        return r.fit.start(c) - r.at + th.scaled(TreeColumns.PAD);
    }

    private static int end(Theme th, Row r, TreeColumns.Col c) {
        return r.fit.end(c) - r.at - th.scaled(TreeColumns.PAD);
    }

    private void right(Theme th, Row r, TreeColumns.Col c, String s, Font f, Color ink) {
        r.words.add(new Word(s, f, ink, Math.max(col(th, r, c), end(th, r, c) - getFontMetrics(f).stringWidth(s))));
    }

    private void path(Theme th, Row r, String path, Font f, int x, int end) {
        if (path == null || path.isEmpty()) {
            return;
        }
        FontMetrics fm = getFontMetrics(f);
        int most = Math.max(8, (end - x) / Math.max(1, fm.charWidth('m')));
        String s = path;
        int q = s.indexOf('?');
        if (q >= 0 && s.length() > most) {
            s = most > q + 4 ? s.substring(0, most - 3) + "..." : s.substring(0, q);
        }
        s = s.length() > most ? "..." + s.substring(s.length() - most + 3) : s;
        if (!s.equals(path)) {
            r.also(path);
        }
        r.path = s.toCharArray();
        r.pathFont = f;
        r.pathX = x;
    }

    private void api(Node n, Theme th, Row r, ApiGroup g) {
        r.api = g;
        lead(r, dot(th, n.level), th.scaled(6), 0);
        String no = String.valueOf(g.gid());
        int width = getFontMetrics(th.baseFont).stringWidth(no);
        name(r, no, th.baseFont, th.muted, Math.max(th.scaled(20), end(th, r, TreeColumns.Col.TREE) - width));
        if (r.fit.width(TreeColumns.Col.EXCEL) > 0 && !Text.blank(r.state.stt)) {
            boolean listed = engine == null || engine.numbers().ofList(g);
            int x = col(th, r, TreeColumns.Col.EXCEL);
            r.words.add(new Word(r.state.stt, th.baseFont, listed ? th.success.text() : th.muted, x));
            if (listed) {
                r.zones.add(new Zone(x, x + getFontMetrics(th.baseFont).stringWidth(r.state.stt), BranchTree.Chip.EXCEL));
            }
        }
        r.words.add(new Word(g.method(), th.smallBoldFont, th.method(g.method()).text(), col(th, r, TreeColumns.Col.METHOD)));
        path(th, r, g.shownPath(), th.monoFont, col(th, r, TreeColumns.Col.PATH), end(th, r, TreeColumns.Col.PATH));
        Integer st = g.origStatus();
        if (st != null || g.heldAtProxy()) {
            r.words.add(st == null ? new Word("giữ", th.baseFont, th.muted, col(th, r, TreeColumns.Col.STATUS))
                    : new Word(String.valueOf(st), th.boldFont, th.statusColor(st), col(th, r, TreeColumns.Col.STATUS)));
        }
        if (g.origLength() != null) {
            right(th, r, TreeColumns.Col.LENGTH, HistoryPane.number(g.origLength()), th.baseFont, th.muted);
        }
        r.squares = g;
        r.squaresX = col(th, r, TreeColumns.Col.ROLES);
        r.squaresRoom = r.fit.width(TreeColumns.Col.ROLES) - 2 * th.scaled(TreeColumns.PAD);
        r.zones.add(new Zone(r.squaresX, r.squaresX + r.squaresRoom, BranchTree.Chip.ROLES));

        int last = r.fit.width(TreeColumns.Col.VERDICT), one = th.scaled(24);
        r.actions = !r.acting ? new BranchTree.Chip[0] : last >= th.scaled(230) ? ACTIONS : last >= th.scaled(150) ? FEW : new BranchTree.Chip[0];
        r.actionsX = r.fit.end(TreeColumns.Col.VERDICT) - r.at - th.scaled(4) - one * r.actions.length;
        for (int i = 0; i < r.actions.length; i++) {
            r.zones.add(new Zone(r.actionsX + i * one + 2, r.actionsX + (i + 1) * one - 3, r.actions[i]));
        }
        List<Chip> chips = new ArrayList<>();
        if (r.state.lit != null) {
            chips.add(new Chip(r.state.lit, th.accent, null, null));
        }
        notes(th, g, chips);
        int x = col(th, r, TreeColumns.Col.VERDICT), limit = r.actionsX - th.scaled(4);
        if (!Audit.level(g).flagged()) {                 // nothing to look at: plain words, not a chip
            FontMetrics fm = getFontMetrics(th.baseFont);
            String said = ApiLook.words(g);
            int wide = fm.stringWidth(said) + th.scaled(10);
            int next = chips.isEmpty() ? 0 : chipWidth(th, chips.get(0)) + (chips.size() == 1 ? 0 : th.scaled(5) + plus(th, getFontMetrics(th.smallBoldFont), chips.size() - 1));
            if (r.room == 0 || chips.isEmpty() || x + wide + next <= limit) {
                r.words.add(new Word(r.room == 0 ? said : BarButton.clip(said, fm, limit - x), th.baseFont, th.words(ApiCells.ink(th, g)), x));
                x += wide;
            } else {
                r.also(said);                            // what was said about it matters more than that all is well
            }
        }
        chips(th, r, chips, x, limit);
    }

    /** Everything about an API that asks for something, or that was said about it; what matters most first. */
    private void notes(Theme th, ApiGroup g, List<Chip> to) {
        AuditLevel l = Audit.level(g);
        if (l.flagged()) {
            to.add(new Chip(ApiLook.words(g), th.audit(l), null, BranchTree.Chip.VERDICT));
        }
        if (g.pending()) {
            to.add(new Chip(compactPending(g), th.warning, null, null));
        }
        // V_11.6, V_11.7: what the server says, questions and bugs lead straight to their pages
        if (TrackingService.stateOf(g.gid()) instanceof themythofcrawl.server.Reconcile.GroupState s) {
            to.add(new Chip(s.chip() + (s.vulnerable() ? " · VULN" : ""), switch (s.state()) {
                case SYNCED -> th.success;
                case MISMATCH -> th.warning;
                default -> th.danger;
            }, null, BranchTree.Chip.SERVER));
        }
        if (!g.qa().isEmpty()) {
            to.add(new Chip("Q&A " + g.qa().size(), th.info, null, BranchTree.Chip.QA));
        }
        if (g.openBugCount() > 0) {
            to.add(new Chip("Lỗi " + g.openBugCount(), th.danger, null, BranchTree.Chip.BUG));
        }
        if (g.recoverableOk()) {
            to.add(new Chip("Còn bản " + g.firstOkStatus(), th.warning, null, null));
        }
        if (g.dupTotal() > 1) {
            boolean first = origin(g);
            to.add(new Chip(first ? "Gốc, còn " + g.dupTotal() + " bản" : "Lần " + g.dupNo() + "/" + g.dupTotal(), first ? th.orig : th.dup, null, BranchTree.Chip.DUP));
        }
        if (!Text.blank(g.activeIdNote())) {
            to.add(new Chip(Text.shortPath(g.activeIdNote(), 22), th.accent, null, null));
        }
        Boolean above = engine != null ? engine.inReference(g) : null;
        if (above != null) {
            to.add(new Chip((above ? "Có ở " : "Mới so với ") + Text.shortPath(engine.referenceLabel(), 14), above ? th.neutral : th.accent, null, null));
        }
        int shown = 0;
        for (String id : g.tags()) {
            if (shown < 2 && !TagDesk.needed(g, id)) {          // V_16.21: the chips "Lỗi 2" and "Q&A 1" say it already
                ApiTagCatalog.TagDef d = engine != null ? engine.tagCatalog().byId(id) : null;
                to.add(new Chip(d != null ? d.label() : id, Icons.tokenForKey(th, d != null ? d.colorKey() : "warn"), null, null));
                shown++;
            }
        }
        if (shown < 2 && g.suspectedRefresh() && !g.hasTag(ApiTagCatalog.TAG_REFRESH)) {
            to.add(new Chip("Tải lại?", th.warning, null, null));
        }
    }

    private int chipWidth(Theme th, Chip c) {
        return getFontMetrics(th.smallBoldFont).stringWidth(c.text) + th.scaled(CompareTable.CHIP_PAD) * 2;
    }

    private int put(Theme th, Row r, Chip c, int x) {
        c.x = x;
        c.w = chipWidth(th, c);
        r.chips.add(c);
        if (c.does != null) {
            r.zones.add(new Zone(x, x + c.w, c.does));
        }
        return x + c.w;
    }

    /** V_16.21: what does not end before {@code limit} is behind one chip "+n": a click there or the mouse on the row says what it is. */
    private int chips(Theme th, Row r, List<Chip> all, int x, int limit) {
        int gap = th.scaled(5);
        FontMetrics fm = getFontMetrics(th.smallBoldFont);
        int i = 0;
        for (; i < all.size(); i++) {
            int left = all.size() - i - 1, need = chipWidth(th, all.get(i)) + (left == 0 ? 0 : gap + plus(th, fm, left));
            if (r.room > 0 && x + need > limit) {
                break;
            }
            x = put(th, r, all.get(i), x) + gap;
        }
        if (i == all.size()) {
            return x;
        }
        List<Folded> gone = new ArrayList<>();
        all.subList(i, all.size()).forEach(c -> gone.add(new Folded(c.text, c.does)));
        r.also(String.join(" · ", gone.stream().map(Folded::text).toList()));
        if (i == 0) {
            // the first of all matters most: a part of it is better than only a number
            Chip c = all.get(0);
            int text = limit - x - (gone.size() == 1 ? 0 : gap + plus(th, fm, gone.size() - 1)) - 2 * th.scaled(CompareTable.CHIP_PAD);
            if (text >= th.scaled(30)) {
                c.text = BarButton.clip(c.text, fm, text);
                x = put(th, r, c, x) + gap;
                gone.remove(0);
            }
        }
        r.folded = List.copyOf(gone);
        return gone.isEmpty() ? x : put(th, r, new Chip("+" + gone.size(), th.neutral, null, BranchTree.Chip.MORE), x) + gap;
    }

    private static int plus(Theme th, FontMetrics fm, int n) {
        return fm.stringWidth("+" + n) + 2 * th.scaled(CompareTable.CHIP_PAD);
    }

    /** What one account got: its name where the path of the API is, its numbers below those of the API. */
    private void role(Node n, Theme th, Row r, ApiGroup g, RoleResult x) {
        boolean crawl = n.kind == Node.Kind.ORIG;
        int at = lead(r, crawl ? Icons.pin(th.orig.text(), th.scaled(12)) : dot(th, n.level), col(th, r, TreeColumns.Col.METHOD), th.scaled(7));
        Font f = crawl ? th.boldFont : th.baseFont;
        String cut = BarButton.clip(Text.nz(x.roleName()), getFontMetrics(f), end(th, r, TreeColumns.Col.PATH) - at);
        if (!cut.equals(x.roleName())) {
            r.also(x.roleName());
        }
        name(r, cut, f, crawl ? th.orig.text() : th.fg, at);
        Integer st = x.status();
        String how = st != null ? String.valueOf(st) : Text.nz(x.state());
        if (!how.isEmpty()) {
            r.words.add(new Word(st != null ? how : BarButton.clip(how, getFontMetrics(th.smallFont), r.fit.width(TreeColumns.Col.STATUS) + r.fit.width(TreeColumns.Col.LENGTH) - th.scaled(12)),
                    st != null ? th.boldFont : th.smallFont, st != null ? th.statusColor(st) : th.muted, col(th, r, TreeColumns.Col.STATUS)));
        }
        if (x.length() != null) {
            right(th, r, TreeColumns.Col.LENGTH, HistoryPane.number(x.length()), th.baseFont, th.muted);
        }
        List<Chip> chips = new ArrayList<>();
        String badge = Icons.stripLeadingSymbol(Text.nz(Audit.badge(g, x)));
        if (!badge.isEmpty()) {
            chips.add(new Chip(badge, crawl ? th.orig : th.audit(n.level), null, null));
        }
        if (crawl && g.originalEdited()) {
            chips.add(new Chip("Đã sửa", th.warning, null, null));
        }
        sentNote(th, x, chips);
        chips(th, r, chips, col(th, r, TreeColumns.Col.ROLES), end(th, r, TreeColumns.Col.VERDICT));
    }

    /** V_8.2: which ID was really sent ("ID 91") when it is not the captured one, and by which way it went out. */
    private static void sentNote(Theme th, RoleResult r, List<Chip> to) {
        String note = r.sentNote();
        if (Text.blank(note) || r.status() == null) {
            return;
        }
        if (note.contains(Engine.ROUTE_QUIET)) {
            to.add(new Chip("Gửi riêng", th.warning, null, null));
        }
        if (!note.startsWith(Engine.ROUTE_BURP) && !note.startsWith(Engine.ROUTE_PROXY) && !note.startsWith(Engine.ROUTE_QUIET)) {
            int cut = note.indexOf(" · ");
            to.add(new Chip(Text.shortPath(cut > 0 ? note.substring(0, cut) : note, 22), th.info, null, null));
        }
    }

    /** A request a browser waits for: nothing of it has reached the site yet. */
    private void held(Theme th, Row r, PendingRequest pr, int x) {
        lead(r, Icons.strategyShield(th.danger.text(), th.scaled(14)), x, 0);
        name(r, "", th.baseFont, th.fg, x);
        r.words.add(new Word(pr.method(), th.smallBoldFont, th.method(pr.method()).text(), col(th, r, TreeColumns.Col.METHOD)));
        path(th, r, pr.path(), th.monoFont, col(th, r, TreeColumns.Col.PATH), end(th, r, TreeColumns.Col.PATH));
        r.words.add(new Word("Chưa gửi", th.smallBoldFont, th.danger.text(), col(th, r, TreeColumns.Col.STATUS)));
        // V_10.4: is it a new API or another capture of one that is there? (decide before sending)
        String kind = engine != null ? engine.classifyHeld(pr) : "API mới";
        List<Chip> chips = new ArrayList<>();
        chips.add(new Chip("Chờ duyệt", th.danger, null, null));
        chips.add(new Chip(Text.shortPath(kind, 40), kind.startsWith("API mới") ? th.success : kind.startsWith("Trùng") ? th.dup : th.neutral, null, null));
        int limit = end(th, r, TreeColumns.Col.VERDICT);
        x = chips(th, r, chips, col(th, r, TreeColumns.Col.ROLES), limit);
        String host = pr.service() != null ? pr.service().hostLabel() : "", tail = (host.isEmpty() ? "" : host + " · ") + pr.timeHms();
        FontMetrics fm = getFontMetrics(th.smallFont);
        if (r.room > 0 && x + fm.stringWidth(tail) > limit) {
            r.also(tail);
            tail = x + fm.stringWidth(pr.timeHms()) > limit ? "" : pr.timeHms();
        }
        if (!tail.isEmpty()) {
            r.words.add(new Word(tail, th.smallFont, th.muted, x + th.scaled(3)));
        }
    }

    // =================================================================== painting
    @Override
    protected void paintComponent(Graphics g0) {
        Theme th = theme != null ? theme : Theme.current();
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        Graphics2D g = (Graphics2D) g0.create();
        try {
            CompareTable.quality(g);
            Row r = active;
            if (look == null && picked) {
                g.setColor(th.rowPick);
                g.fillRect(0, 0, w, h);
            }
            if (r == null) {
                text(g, th.baseFont, picked ? readable(th, th.fg, th.rowPick) : th.fg, said, th.scaled(6), h);
                return;
            }
            if (r.gap > 0) {
                g.translate(0, r.gap);
                h -= r.gap;
            }
            Color ground = picked ? th.rowPick : under && !(look != null && r.squares == null && r.quiet > 0) ? th.hover : r.under;
            Color soft = readable(th, th.muted, ground);
            if (r.lead != null) {
                Icon i = r.dim ? Icons.grayed(r.lead, th.bg) : r.lead;
                i.paintIcon(this, g, r.leadX, (h - i.getIconHeight()) / 2);
            }
            if (r.names != null) {
                names(g, th, r, w, h, r.dim ? soft : readable(th, r.ink, ground), soft);
            }
            for (Word x : r.words) {
                text(g, x.font, r.dim ? soft : readable(th, x.ink, ground), x.text, x.x, h);
            }
            if (r.path != null) {
                FontMetrics fm = g.getFontMetrics(r.pathFont);
                PathPaint.draw(g, th, r.pathFont, r.path, r.path.length, -1, r.pathX, (h - fm.getHeight()) / 2 + fm.getAscent(), r.dim ? PathPaint.Ink.one(soft)
                        : new PathPaint.Ink(readable(th, th.fg, ground), soft, readable(th, th.warning.text(), ground)));
            }
            if (r.squares != null) {
                RoleStrip.paint(g, th, r.squares, r.squaresX, r.squaresRoom, h, r.dim);
            }
            for (Chip c : r.chips) {
                CompareTable.chip(g, r.dim ? th.neutral : c.look, th.smallBoldFont, c.text, c.x, h, c.w + 2);
            }
            if (showsActions && !r.dim) {
                for (int i = 0, one = th.scaled(24); i < r.actions.length; i++) {
                    Icon glyph = glyph(r.actions[i], r.actions[i] == BranchTree.Chip.SEND ? readable(th, th.send.text(), ground) : readable(th, th.fg, ground), th.scaled(14));
                    glyph.paintIcon(this, g, r.actionsX + i * one + (one - glyph.getIconWidth()) / 2, (h - glyph.getIconHeight()) / 2);
                }
            }
        } finally {
            g.dispose();
        }
    }

    private static Icon glyph(BranchTree.Chip c, Color ink, int size) {
        return switch (c) {
            case COPY -> Icons.copy(ink);
            case SEND -> Icons.send(ink, size);
            case MOVE -> Icons.move(ink, size);
            default -> Icons.more(ink, size);
        };
    }

    private void names(Graphics2D g, Theme th, Row r, int w, int h, Color ink, Color soft) {
        if (r.names.length == 1) {
            FontMetrics fm = g.getFontMetrics(r.font);
            // the list keeps the right edge for its numbers: a name that is longer than what is left ends in "..."
            String s = !r.columns && r.nameX[0] + r.nameW[0] > w ? BarButton.clip(r.names[0], fm, w - r.nameX[0]) : r.names[0];
            text(g, r.font, ink, s, r.nameX[0], h);
            return;
        }
        for (int i = 0; i < r.names.length; i++) {
            boolean way = i < r.quiet, on = part < 0 || part == i;
            text(g, way ? th.baseFont : r.font, way || !on ? soft : ink, r.names[i], r.nameX[i], h);
            if (part == i) {
                FontMetrics fm = g.getFontMetrics(r.font);
                g.fillRect(r.nameX[i], (h - fm.getHeight()) / 2 + fm.getAscent() + Math.max(2, fm.getDescent() - 1), r.nameW[i], th.scaled(2));
            }
            if (i + 1 < r.names.length) {
                Icon next = Icons.chevronRight(soft, th.scaled(8));
                next.paintIcon(this, g, r.nameX[i] + r.nameW[i] + th.scaled(space()), (h - next.getIconHeight()) / 2 + 1);
            }
        }
    }

    private static void text(Graphics2D g, Font f, Color c, String s, int x, int h) {
        FontMetrics fm = g.getFontMetrics(f);
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, x, (h - fm.getHeight()) / 2 + fm.getAscent());
    }

    /** A colour that can be read on the row; without a branch tree around it stays as it is. */
    private Color readable(Theme th, Color c, Color under) {
        return look == null || under == null || c == null ? c : look.readable(th, c, under);
    }

    @Override
    public Dimension getPreferredSize() {
        Theme th = theme != null ? theme : Theme.current();
        if (active == null) {
            return new Dimension(th.scaled(20) + getFontMetrics(th.baseFont).stringWidth(said), th.scaled(Theme.ROW_TREE));
        }
        return new Dimension(active.wide, active.tall);
    }
}
