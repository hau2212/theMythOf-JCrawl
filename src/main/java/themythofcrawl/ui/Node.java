package themythofcrawl.ui;

import javax.swing.tree.DefaultMutableTreeNode;

import themythofcrawl.core.AuditLevel;

/** A tree row: what it is, what it points to, its label, colour and a stable key (selection / expansion restore). */
public final class Node extends DefaultMutableTreeNode {
    /**
     * {@code APIS}: collapsible bucket holding the APIs that sit directly in a folder which also has
     * sub-folders (payload = the folder path). Keeps APIs on top and sub-folders below instead of mixing them.
     * {@code STATICS} (V_16.23): the static files of a branch on one row (payload = the folder path).
     */
    public enum Kind { ROOT, FOLDER, APIS, CLUSTER, STATICS, HELD_PENDING, GROUP, ORIG, ROLE, PLACE, GHOSTS, GHOST, MISSINGS, MISSING, LOADING }

    /** Precomputed chip labels for folder / root rows so TreeRenderer allocates nothing while painting. */
    public record FolderMeta(String name, String levelChip, String countChip, String verdictChip, String pendingChip,
                             String ghostChip) {
    }

    public final Kind kind;
    public final Object payload;
    public final String label;
    public final AuditLevel level;
    public final Object key;
    public final int depth;
    public FolderMeta folderMeta;
    /** V_16.23: how many APIs and held requests need a look, right in this branch and with everything below it. */
    int needsOwn;
    int needsAll;
    /** V_16.23: a browser waits for an answer, right in this branch or somewhere below it. */
    boolean waitsOwn;
    boolean waitsAll;
    /** V_16.24: how many APIs lie right in the branch of a heading, also those that are filtered away now. */
    int lying;
    /** V_16.23: the names written in a heading: the way from what is chosen in the list, the branch itself last. */
    java.util.List<String> way = java.util.List.of();
    public Object renderCache;
    public int renderStamp;
    public boolean loaded = true;
    /** V_16.15: the branches this one row stands for, from the top one to {@link #payload}; null = only its own. */
    private java.util.List<String> chain;

    public Node(Kind kind, Object payload, String label, AuditLevel level, Object key, int depth) {
        super(label);
        this.kind = kind;
        this.payload = payload;
        this.label = label;
        this.level = level == null ? AuditLevel.NONE : level;
        this.key = key;
        this.depth = depth;
    }

    public Node(Kind kind, Object payload, String label, AuditLevel level, Object key, int depth, FolderMeta folderMeta) {
        this(kind, payload, label, level, key, depth);
        this.folderMeta = folderMeta;
    }

    /** Paths of the branches shown on this row: one, or a chain of only children written on one row. Empty for other rows. */
    public java.util.List<String> chain() {
        if (chain != null) {
            return chain;
        }
        return kind == Kind.FOLDER && payload instanceof String p ? java.util.List.of(p) : java.util.List.of();
    }

    void setChain(java.util.List<String> paths) {
        chain = java.util.List.copyOf(paths);
        renderCache = null;
    }

    /** The branch of the row the user clicked on, when the row stands for several; null = the last one. */
    private String part;

    /** The branch this row acts on: the clicked one of a chain, else its own (the deepest). */
    public String branch() {
        return part != null ? part : payload instanceof String p && kind == Kind.FOLDER ? p : null;
    }

    /** Chooses a branch of the chain (null = the last one); true when that changed something. */
    boolean pickPart(String path) {
        String want = path == null || path.equals(payload) || !chain().contains(path) ? null : path;
        boolean changed = !java.util.Objects.equals(want, part);
        part = want;
        return changed;
    }

    /** Level of the first branch on this row (1 = a top branch). */
    public int firstLevel() {
        return depth - Math.max(0, chain().size() - 1);
    }

    /** The branch row this row is in (itself for a branch), or null above every branch. */
    public Node folder() {
        Node n = this;
        while (n != null && n.kind != Kind.FOLDER) {
            n = n.getParent() instanceof Node p ? p : null;
        }
        return n;
    }

    public static Node placeholder() {
        return new Node(Kind.LOADING, null, "...", AuditLevel.NONE, null, 0);
    }

    /** Lazy node: a placeholder child until expanded. */
    public Node lazy() {
        loaded = false;
        add(placeholder());
        return this;
    }

    @Override
    public String toString() {
        return label;
    }
}
