package themythofcrawl.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * V_16.15 "Đang làm": the branches being worked on. Everything inside them keeps its colour, the branches above them
 * keep theirs too (so the way down stays visible), the rest is shown in grey. Pure rules, no Swing; immutable.
 */
public final class WorkScope {
    /** What happens to the rest of the tree when a branch is picked. */
    public enum Mode {
        /** Also for "HIDE" of older versions: V_16.23 shows only the chosen branch beside the list anyway. */
        DIM("Làm xám"),
        NONE("Để nguyên");

        public final String label;

        Mode(String label) {
            this.label = label;
        }

        public static Mode of(String name) {
            for (Mode m : values()) {
                if (m.name().equalsIgnoreCase(Text.nz(name).trim())) {
                    return m;
                }
            }
            return DIM;
        }
    }

    /** Where a branch stands: {@code INSIDE} the work, {@code ABOVE} it (an ancestor), or {@code OUTSIDE}. */
    public enum Place { INSIDE, ABOVE, OUTSIDE }

    /** A row that was captured less than this long ago is never grey. */
    public static final long FRESH_MILLIS = 60_000;

    private final List<String> paths;
    private final List<String> keys;

    private WorkScope(List<String> paths, List<String> keys) {
        this.paths = paths;
        this.keys = keys;
    }

    /** The scope of these branches (doubles and branches inside another one of them are dropped); null when there is none. */
    public static WorkScope of(Collection<String> branches) {
        List<String> paths = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (String b : branches == null ? List.<String>of() : branches) {
            if (Text.blank(b)) {
                continue;
            }
            String key = Hierarchy.key(b);
            boolean covered = false;
            for (int i = keys.size() - 1; i >= 0; i--) {
                if (within(key, keys.get(i))) {
                    covered = true;
                    break;
                }
                if (within(keys.get(i), key)) {
                    keys.remove(i);
                    paths.remove(i);
                }
            }
            if (!covered) {
                keys.add(key);
                paths.add(Hierarchy.normalize(b));
            }
        }
        return keys.isEmpty() ? null : new WorkScope(List.copyOf(paths), List.copyOf(keys));
    }

    public List<String> paths() {
        return paths;
    }

    public Place placeOf(String path) {
        return placeOfKey(Hierarchy.key(path));
    }

    /** Same as {@link #placeOf} for a ready {@link Hierarchy#key}. */
    public Place placeOfKey(String key) {
        Place p = Place.OUTSIDE;
        for (String w : keys) {
            if (within(key, w)) {
                return Place.INSIDE;
            }
            if (within(w, key)) {
                p = Place.ABOVE;
            }
        }
        return p;
    }

    public boolean contains(String path) {
        return placeOf(path) == Place.INSIDE;
    }

    private static boolean within(String key, String prefix) {
        return key.length() == prefix.length() ? key.equals(prefix)
                : key.length() > prefix.length() && key.startsWith(prefix) && key.startsWith(Hierarchy.SEP, prefix.length());
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof WorkScope w && w.keys.equals(keys);
    }

    @Override
    public int hashCode() {
        return keys.hashCode();
    }
}
