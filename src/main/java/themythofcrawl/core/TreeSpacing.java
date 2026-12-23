package themythofcrawl.core;

/**
 * V_16.15 "Khoảng cách dòng": how tall each kind of tree row is and how much air it has above it, so a branch, a
 * sub-branch and an API are told apart before reading a word. Pixels at text size 13; the UI scales them.
 */
public enum TreeSpacing {
    COMPACT("Gọn", new int[] {24, 28, 28, 25, 22}, new int[] {0, 4, 4, 2, 0}),
    NORMAL("Vừa", new int[] {26, 32, 32, 29, 25}, new int[] {0, 8, 8, 4, 0}),
    WIDE("Thoáng", new int[] {30, 38, 38, 34, 30}, new int[] {0, 12, 12, 6, 0});

    /** What a row is, as far as its height goes. */
    public enum Row {
        /** "Tất cả nhánh & API". */
        ROOT,
        /** A branch at the first level: the one with the thick frame. */
        TOP,
        /** A feature cluster ("cụm chức năng"). */
        CLUSTER,
        /** Any branch below a cluster. */
        BRANCH,
        /** An API, a role, a held request and every other row. */
        ITEM
    }

    public final String label;
    private final int[] height;
    private final int[] gap;

    TreeSpacing(String label, int[] height, int[] gap) {
        this.label = label;
        this.height = height;
        this.gap = gap;
    }

    /** Height of the row itself, without the space above it. */
    public int height(Row r) {
        return height[r.ordinal()];
    }

    /** Space above the row. */
    public int gap(Row r) {
        return gap[r.ordinal()];
    }

    public static TreeSpacing of(String name) {
        for (TreeSpacing s : values()) {
            if (s.name().equalsIgnoreCase(Text.nz(name).trim())) {
                return s;
            }
        }
        return NORMAL;
    }
}
