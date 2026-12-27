package themythofcrawl.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;

import javax.swing.SwingUtilities;
import javax.swing.tree.TreePath;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.Prefs;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.ThemedTree;
import themythofcrawl.ui.theme.Theme;

/** A made-up workspace and its branch tree, painted into a picture (V_16.15 tree tests). */
final class TreeSite implements AutoCloseable {
    final Engine e = new Engine(UiSmokeTest.BRIDGE, Prefs.memory(), null);
    BranchTree bt;
    ThemedTree tree;

    TreeSite() {
        e.open(new MemoryStorage());
        set(c -> {
            c.captureEnabled = true;
            c.confirmNewApis = false;
        });
    }

    void set(java.util.function.Consumer<Config> change) {
        Config c = e.config().copy();
        change.accept(c);
        e.applyConfig(c);
    }

    ApiGroup api(String branch, String method, String path) {
        e.setDestination(branch);
        return e.process(UiSmokeTest.msg(method, path), "Proxy", true, e.activeBranch().id());
    }

    /** Two top branches; clusters with sub-branches, APIs of their own, and chains of only children. */
    TreeSite shop() {
        api("Toppage > Users", "GET", "/api/users");
        api("Toppage > Users > Edit", "PUT", "/api/users/edit");
        api("Toppage > Users > Detail > Tab > Save", "POST", "/api/users/save");
        api("Toppage > Orders", "GET", "/api/orders");
        api("Toppage > Orders > List", "GET", "/api/orders/list");
        api("Toppage > Orders > List > Row", "GET", "/api/orders/row");
        api("Toppage > Cart > Button > Pay", "POST", "/api/cart/pay");
        api("Admin > Settings > Roles", "GET", "/api/admin/roles");
        api("Admin", "GET", "/api/admin");
        return this;
    }

    /** The list of branches with chains on one row: where a branch is picked. */
    void build() {
        build(b -> { });
    }

    /** V_16.23: the APIs under headings, as on the right of "Theo nhánh". */
    void page() {
        build(b -> {
            b.sections();
            BranchColorPainter.of(b.tree).colours(BranchTree.allBranches(e, e.groups()));
        });
    }

    void build(java.util.function.Consumer<BranchTree> shape) {
        bt = new BranchTree(e);
        shape.accept(bt);
        tree = (ThemedTree) bt.tree;
        tree.setBackground(Color.WHITE);
        tree.setForeground(new Color(30, 30, 30));
        bt.rebuild(false);
        size();
    }

    void size() {
        Dimension d = tree.getPreferredSize();
        tree.setSize(Math.max(900, d.width), d.height);
        tree.doLayout();
    }

    Theme th() {
        return Theme.of(tree.getBackground(), tree.getForeground());
    }

    BufferedImage paint() {
        BufferedImage img = new BufferedImage(tree.getWidth(), tree.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        tree.paint(g);
        g.dispose();
        return img;
    }

    Node row(String branch) {
        return bt.rowOfBranch(Hierarchy.key(branch));
    }

    Node node(int row) {
        return (Node) tree.getPathForRow(row).getLastPathComponent();
    }

    int rowNo(Node n) {
        return tree.getRowForPath(new TreePath(n.getPath()));
    }

    Rectangle bounds(Node n) {
        return tree.getRowBounds(rowNo(n));
    }

    Node api(String path) {
        for (int r = 0; r < tree.getRowCount(); r++) {
            if (node(r).kind == Node.Kind.GROUP && ((ApiGroup) node(r).payload).path().equals(path)) {
                return node(r);
            }
        }
        throw new AssertionError("no row for " + path);
    }

    void pick(Node... rows) {
        tree.setSelectionPaths(java.util.Arrays.stream(rows).map(n -> new TreePath(n.getPath())).toArray(TreePath[]::new));
    }

    /** What is behind the words at the right edge of a row. */
    int ground(BufferedImage img, int row) {
        Rectangle b = tree.getRowBounds(row);
        int gap = bt.look().gap(th(), node(row));
        return img.getRGB(img.getWidth() - 3, b.y + gap + (b.height - gap) / 2) & 0xffffff;
    }

    /** The strip at the left edge of a row. */
    int strip(BufferedImage img, int row) {
        Rectangle b = tree.getRowBounds(row);
        int gap = bt.look().gap(th(), node(row));
        return img.getRGB(1, b.y + gap + (b.height - gap) / 2) & 0xffffff;
    }

    static int rgb(Color c) {
        return c.getRGB() & 0xffffff;
    }

    static void onEdt(ThrowingRunnable r) throws Exception {
        Throwable[] err = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                r.run();
            } catch (Throwable t) {
                err[0] = t;
            }
        });
        if (err[0] instanceof Error x) {
            throw x;
        }
        if (err[0] != null) {
            throw new AssertionError(err[0]);
        }
    }

    interface ThrowingRunnable {
        void run() throws Exception;
    }

    static List<String> names(Node parent) {
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < parent.getChildCount(); i++) {
            Node n = (Node) parent.getChildAt(i);
            out.add(n.kind == Node.Kind.FOLDER ? String.join("|", n.chain()) : n.kind.name());
        }
        return out;
    }

    @Override
    public void close() {
        e.close();
    }
}
