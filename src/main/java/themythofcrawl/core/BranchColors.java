package themythofcrawl.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * V_12.8 "Màu nhánh": which colour a branch (folder path) paints on the tree. Pure rules, no Swing.
 * <ul>
 *   <li>A colour the user picked for a branch wins (and {@link #NONE} switches it off for that branch).</li>
 *   <li>{@link Source#ICON}: every branch takes the colour of its own icon (node type, or the level colour of a
 *       plain folder: {@code level:N}).</li>
 *   <li>{@link Source#TOP_BRANCH}: each big branch (the level under "Toppage") gets its own palette colour and
 *       everything inside it shares that colour.</li>
 *   <li>{@link Source#CUSTOM}: only branches the user coloured.</li>
 * </ul>
 * A row without an own colour takes the colour of its nearest coloured parent.
 */
public final class BranchColors {
    /** How much colour the tree shows. */
    public enum Style {
        OFF("Tắt"),
        RAIL("Dải màu bên trái"),
        RAIL_TINT("Dải màu bên trái + tô ngang cả hàng");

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
        ICON("Theo màu icon của nhánh"),
        TOP_BRANCH("Mỗi nhánh lớn 1 màu"),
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
            return ICON;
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
     * @param topColor  the palette colour of a big branch ({@link Source#TOP_BRANCH}); null for other paths
     */
    public static String ownColor(String path, Source source, Function<String, String> explicit,
                                  Function<String, String> iconColor, Function<String, String> topColor) {
        String ex = explicit == null ? null : clean(explicit.apply(path));
        if (ex != null) {
            return NONE.equals(ex) ? null : ex;
        }
        return switch (source == null ? Source.ICON : source) {
            case CUSTOM -> null;
            case ICON -> iconColor == null ? null : iconColor.apply(path);
            case TOP_BRANCH -> isTopBranch(path) && topColor != null ? topColor.apply(path) : null;
        };
    }

    /** The level whose branches are "big branches": the one under "Toppage", else the first level. */
    public static boolean isTopBranch(String path) {
        List<String> parts = Hierarchy.split(path);
        if (parts.isEmpty()) {
            return false;
        }
        int top = parts.get(0).equalsIgnoreCase(Hierarchy.ROOT) ? 2 : 1;
        return parts.size() == top;
    }

    /**
     * Palette colours for sibling branches: each prefers the slot of its name's hash, a taken slot moves to the next
     * free one, so siblings differ (up to 12) and a branch keeps its colour when others are added after it.
     */
    public static Map<String, String> assignPalette(List<String> siblingPaths) {
        Map<String, String> out = new LinkedHashMap<>();
        List<String> sorted = new ArrayList<>(siblingPaths);
        sorted.sort(Comparator.comparing(Hierarchy::key));
        boolean[] used = new boolean[PALETTE.size()];
        int usedCount = 0;
        for (String p : sorted) {
            int slot = Math.floorMod(Hierarchy.key(p).hashCode(), PALETTE.size());
            if (usedCount < used.length) {
                while (used[slot]) {
                    slot = (slot + 1) % used.length;
                }
                used[slot] = true;
                usedCount++;
            }
            out.put(Hierarchy.key(p), PALETTE.get(slot));
        }
        return out;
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
