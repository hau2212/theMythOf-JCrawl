package themythofcrawl.core;

/**
 * V_16.23 "Khoảng cách": how tall a row is, how far a branch is pushed in for each level, and how much air there is between the
 * names. One set of measures for the list of branches and for the tables beside it. Pixels at text size 13; the UI scales them.
 */
public enum TreeSpacing {
    COMPACT("Khít", new Size(26, 18, 5)),
    NORMAL("Vừa", new Size(32, 24, 8)),
    WIDE("Thoáng", new Size(40, 32, 12)),
    /** The three numbers the user dragged ({@link Config#treeRow}, {@link Config#treeIndent}, {@link Config#treeGap}). */
    CUSTOM("Tự chỉnh", new Size(32, 24, 8));

    public static final int ROW_LEAST = 24;
    public static final int ROW_MOST = 46;
    public static final int INDENT_LEAST = 12;
    public static final int INDENT_MOST = 44;
    public static final int GAP_LEAST = 2;
    public static final int GAP_MOST = 20;

    /** Height of a row, indentation of one level, space between two names. Always inside the limits above. */
    public record Size(int row, int indent, int gap) {
        public Size {
            row = Math.max(ROW_LEAST, Math.min(ROW_MOST, row));
            indent = Math.max(INDENT_LEAST, Math.min(INDENT_MOST, indent));
            gap = Math.max(GAP_LEAST, Math.min(GAP_MOST, gap));
        }

        /** The ready made choice with exactly these numbers, else {@link TreeSpacing#CUSTOM}. */
        public TreeSpacing preset() {
            for (TreeSpacing s : values()) {
                if (s != CUSTOM && s.size.equals(this)) {
                    return s;
                }
            }
            return CUSTOM;
        }
    }

    public final String label;
    public final Size size;

    TreeSpacing(String label, Size size) {
        this.label = label;
        this.size = size;
    }

    /** Also reads what a version before V_16.23 wrote: its three choices have the same names. */
    public static TreeSpacing of(String name) {
        for (TreeSpacing s : values()) {
            if (s.name().equalsIgnoreCase(Text.nz(name).trim())) {
                return s;
            }
        }
        return NORMAL;
    }
}
