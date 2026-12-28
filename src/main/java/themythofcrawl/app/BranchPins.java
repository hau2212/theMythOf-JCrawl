package themythofcrawl.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;

/**
 * V_16.24 "Ghim lên đầu": the branches the user wants at hand, in the order they chose. A pin is only a second way to a branch: nothing
 * about the branch itself changes. Kept with the workspace; it follows the branch to another name, goes with it when it is deleted and
 * comes back when that is taken back ({@link BranchEdits}). A pin of a branch that is not there (yet, or no more) is kept and not shown.
 */
public final class BranchPins {
    static final String STATE = "pins";
    /** More than anybody can use; a broken file must not make the list endless. */
    private static final int MOST = 200;

    private final Engine e;
    private final List<String> pins = new ArrayList<>();

    BranchPins(Engine e) {
        this.e = e;
    }

    public List<String> all() {
        synchronized (e) {
            return List.copyOf(pins);
        }
    }

    public boolean has(String path) {
        return at(path) >= 0;
    }

    private int at(String path) {
        synchronized (e) {
            for (int i = 0; i < pins.size(); i++) {
                if (Hierarchy.same(pins.get(i), path)) {
                    return i;
                }
            }
            return -1;
        }
    }

    /** At the end of the pinned ones; false = it is one already. */
    public boolean pin(String path) {
        synchronized (e) {
            if (Text.blank(path) || has(path) || pins.size() >= MOST) {
                return false;
            }
            pins.add(Hierarchy.normalize(path));
        }
        changed();
        return true;
    }

    public boolean unpin(String path) {
        synchronized (e) {
            int i = at(path);
            if (i < 0) {
                return false;
            }
            pins.remove(i);
        }
        changed();
        return true;
    }

    /** Before the pin {@code before}, null = to the end. */
    public boolean move(String path, String before) {
        synchronized (e) {
            int i = at(path);
            if (i < 0 || before != null && (at(before) < 0 || Hierarchy.same(path, before))) {
                return false;
            }
            List<String> was = List.copyOf(pins);
            String p = pins.remove(i);
            pins.add(before == null ? pins.size() : at(before), p);
            if (was.equals(pins)) {
                return false;
            }
        }
        changed();
        return true;
    }

    /** The whole list as it was: what was pinned, taken away or moved is taken back. */
    public void set(List<String> paths) {
        synchronized (e) {
            read(paths);
        }
        changed();
    }

    private void changed() {
        synchronized (e) {
            e.stateDirty = true;
        }
        e.changes().structure();
    }

    // ------------------------------------------------------------------ with the workspace; the caller holds the engine
    void read(List<?> l) {
        pins.clear();
        for (Object o : l) {
            if (o instanceof String s && !s.isBlank() && at(s) < 0 && pins.size() < MOST) {
                pins.add(Hierarchy.normalize(s));
            }
        }
    }

    void clear() {
        pins.clear();
    }

    /** The branches have other names now; of two that became one the first counts. */
    void renamed(UnaryOperator<String> now) {
        read(pins.stream().map(now).toList());
    }

    void gone(String path) {
        pins.removeIf(p -> Hierarchy.matchesPrefix(p, path));
    }

    /** Takes back what an edit made of {@code before}: {@code after}. What the user did with the pins since then stays. */
    void back(List<String> before, List<String> after, UnaryOperator<String> home) {
        if (pins.equals(after)) {
            read(before);
            return;
        }
        Map<String, String> was = new LinkedHashMap<>();
        before.forEach(p -> was.put(Hierarchy.key(p), p));
        after.forEach(p -> was.remove(Hierarchy.key(home.apply(p))));             // what is left went with the edit
        renamed(home);
        for (String p : was.values()) {
            if (at(p) < 0) {
                pins.add(Math.min(before.indexOf(p), pins.size()), p);
            }
        }
    }
}
