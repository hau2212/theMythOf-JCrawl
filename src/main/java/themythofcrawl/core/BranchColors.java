package themythofcrawl.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * V_12.8 "Màu nhánh": which colour a branch (folder path) paints on the tree. Pure rules, no Swing.
 * <ul>
 *   <li>A colour the user picked for a branch wins (and {@link #NONE} switches it off for that branch).</li>
 *   <li>{@link Source#CLUSTER} (V_16.15, the default): each feature cluster ("cụm chức năng", the level right below the
 *       top branch unless the user picks another one) gets its own colour and everything inside it shares that colour.</li>
 *   <li>{@link Source#ICON}: every branch takes the colour of its own icon (node type, or the level colour of a
 *       plain folder: {@code level:N}).</li>
 *   <li>{@link Source#CUSTOM}: only branches the user coloured.</li>
 * </ul>
 * A row without an own colour takes the colour of its nearest coloured parent.
 */
public final class BranchColors {
    /** How much colour the tree shows. */
    public enum Style {
        OFF("Không màu"),
        RAIL("Chỉ vạch dọc"),
        RAIL_TINT("Vạch dọc và tô ngang dòng nhánh");

        public final String label;

        Style(String label) {
            this.label = label;
        }

        public static Style of(String name) {
            for (Style s : values()) {
                if (s.name().equalsIgnoreCase(Text.nz(name).trim())) {
                    return s;
                }
            }
            return RAIL_TINT;
        }
    }

    /** Where a branch's colour comes from when the user did not pick one. */
    public enum Source {
        CLUSTER("Mỗi cụm chức năng một màu"),
        ICON("Theo màu icon của nhánh"),
        CUSTOM("Chỉ nhánh tôi chọn màu");

        public final String label;

        Source(String label) {
            this.label = label;
        }

        public static Source of(String name) {
            for (Source s : values()) {
                if (s.name().equalsIgnoreCase(Text.nz(name).trim())) {
                    return s;
                }
            }
            // also "TOP_BRANCH" (V_12.8 "Mỗi nhánh lớn 1 màu"): the same idea, done better
            return CLUSTER;
        }
    }

    /** Stored for a branch the user switched off ("Không tô"). */
    public static final String NONE = "none";
    /** Plain folders use the level colour of the tree: {@code level:2}. */
    public static final String LEVEL_PREFIX = "level:";
    /** 12 colours that stay readable on light and dark themes (Theme colour keys). */
    public static final List<String> PALETTE = List.of("info", "accent", "success", "dup", "pink", "teal",
            "amber", "indigo", "danger", "cyan", "emerald", "slate");
    /** Names shown in the menu, same order as {@link #PALETTE}. */
    public static final List<String> PALETTE_NAMES = List.of("Xanh dương", "Cam", "Xanh lá", "Tím", "Hồng", "Xanh ngọc",
            "Vàng", "Chàm", "Đỏ", "Xanh lơ", "Lục bảo", "Xám");

    /**
     * V_16.15: colours given to clusters by themselves. Never orange, yellow or red: those mean "needs a look" and
     * "error". The first {@link #CLUSTER_MAIN} are far apart from each other; the others are used once those are taken.
     */
    public static final List<String> CLUSTER_PALETTE = List.of("info", "dup", "teal", "pink", "success", "indigo", "cyan",
            "emerald");
    static final int CLUSTER_MAIN = 5;
    /** Level of the clusters: 2 = right below the top branch. */
    public static final int DEFAULT_CLUSTER_LEVEL = 2;
    public static final int MAX_CLUSTER_LEVEL = 4;

    private BranchColors() {
    }

    /** A stored value is valid when it is a palette key, {@link #NONE} or {@code #RRGGBB}. */
    public static String clean(String value) {
        String v = Text.nz(value).trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return null;
        }
        if (NONE.equals(v) || PALETTE.contains(v)) {
            return v;
        }
        if (v.matches("#[0-9a-f]{6}")) {
            return v;
        }
        return null;
    }

    /**
     * The branch's own colour key, or null when it has none (its rows then take the parent's colour).
     *
     * @param explicit  the colour the user picked for exactly this path (or null)
     * @param iconColor the colour of the path's icon ({@link Source#ICON})
     * @param cluster   the colour of a cluster ({@link Source#CLUSTER}); null for every other path
     */
    public static String ownColor(String path, Source source, Function<String, String> explicit,
                                  Function<String, String> iconColor, Function<String, String> cluster) {
        String ex = explicit == null ? null : clean(explicit.apply(path));
        if (ex != null) {
            return NONE.equals(ex) ? null : ex;
        }
        return switch (source == null ? Source.CLUSTER : source) {
            case CUSTOM -> null;
            case ICON -> iconColor == null ? null : iconColor.apply(path);
            case CLUSTER -> cluster == null ? null : cluster.apply(path);
        };
    }

    /**
     * The colour of every cluster, by {@link Hierarchy#key}. Clusters under the same parent never share a colour until
     * the palette is used up, and never stand next to one of their own colour. A cluster prefers the colour its name
     * asks for, so it looks the same on another machine and stays the same when others are added after it.
     *
     * @param paths every branch, in the order of the tree
     * @param level level of the clusters (1 = the top branches)
     */
    public static Map<String, String> clusterColors(Collection<String> paths, int level) {
        Map<String, LinkedHashSet<String>> byParent = new LinkedHashMap<>();
        for (String p : paths) {
            List<String> parts = Hierarchy.split(p);
            if (parts.size() >= level) {
                byParent.computeIfAbsent(Hierarchy.key(parts.subList(0, level - 1)), k -> new LinkedHashSet<>())
                        .add(Hierarchy.key(parts.subList(0, level)));
            }
        }
        Map<String, String> out = new HashMap<>();
        int n = CLUSTER_PALETTE.size();
        for (LinkedHashSet<String> siblings : byParent.values()) {
            boolean[] used = new boolean[n];
            int taken = 0;
            int before = -1;
            for (String key : siblings) {
                int slot;
                if (taken < CLUSTER_MAIN) {
                    slot = free(used, 0, CLUSTER_MAIN, key);
                } else if (taken < n) {
                    slot = free(used, CLUSTER_MAIN, n, key);
                } else {
                    slot = Math.floorMod(key.hashCode(), n);
                    if (slot == before) {
                        slot = (slot + 1) % n;
                    }
                }
                used[slot] = true;
                taken++;
                before = slot;
                out.put(key, CLUSTER_PALETTE.get(slot));
            }
        }
        return out;
    }

    private static int free(boolean[] used, int from, int to, String key) {
        int slot = from + Math.floorMod(key.hashCode(), to - from);
        while (used[slot]) {
            slot = slot + 1 == to ? from : slot + 1;
        }
        return slot;
    }

    /** Level number of a {@code level:N} key, or -1. */
    public static int levelOf(String key) {
        if (key == null || !key.startsWith(LEVEL_PREFIX)) {
            return -1;
        }
        try {
            return Integer.parseInt(key.substring(LEVEL_PREFIX.length()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
