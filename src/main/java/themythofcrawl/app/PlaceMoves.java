package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.15: moving APIs to a branch, and taking exactly that back. {@link Engine#revert} goes one step back in the history of
 * each API, so an API that was in the target already, or was moved again since, went to a place it was never moved from.
 */
public final class PlaceMoves {
    /** How one API stood before the move. */
    private record Before(ApiGroup g, String branch, boolean pending, boolean dupPending, PlaceHint hint, String place, boolean confirmed,
                          Integer origin, String originBranch, String cluster) {
    }

    private record Bundle(String branch, String name, String colour) {
    }

    /** What a move did. {@code added}: the branches that did not exist before it, the deepest last. */
    public static final class Done {
        public final String path;
        public final List<String> added;
        /** APIs that changed their branch (the others were there already). */
        public final int moved;
        private final List<Before> before;
        private final Map<String, Bundle> bundles;
        private boolean undone;

        private Done(String path, List<String> added, int moved, List<Before> before, Map<String, Bundle> bundles) {
            this.path = path;
            this.added = added;
            this.moved = moved;
            this.before = before;
            this.bundles = bundles;
        }
    }

    private final Engine e;

    PlaceMoves(Engine e) {
        this.e = e;
    }

    /** The levels of {@code path} that no branch, API or remembered place has yet, the highest first. */
    public List<String> missing(String path) {
        Collection<String> known = e.knownPaths();
        return Hierarchy.levels(path).stream().filter(p -> !known.contains(p)).toList();
    }

    /** {@code type}: the kind of the new branch, null = as its name says. */
    public Done move(Collection<ApiGroup> gs, String path, String type, String note) {
        String clean = Hierarchy.normalize(path);
        List<String> added = missing(clean);
        List<Before> before = new ArrayList<>();
        Map<String, Bundle> bundles = new LinkedHashMap<>();
        for (ApiGroup g : gs) {
            PlacementBook.Record r = Text.blank(g.bookKey()) ? null : e.book().get(g.bookKey());
            GroupCluster cl = e.clusterOf(g.gid());
            if (cl != null) {
                bundles.putIfAbsent(cl.id(), new Bundle(cl.branchPath(), cl.name(), cl.colorKey()));
            }
            before.add(new Before(g, g.branch(), g.pending(), g.dupPending(), g.placeHint(), r == null ? null : r.place, r != null && r.placeConfirmed,
                    r == null ? null : r.originGid, r == null ? null : r.originBranch, cl == null ? null : cl.id()));
        }
        int n = e.moveToPath(gs, clean, note);
        if (!added.isEmpty() && !Text.blank(type)) {
            e.setPathNodeType(clean, type);
        }
        return new Done(clean, added, n, before, bundles);
    }

    /** Puts everything of {@code d} back, once. An API that was moved again or deleted since is left alone. */
    public int undo(Done d) {
        if (d.undone) {
            return 0;
        }
        d.undone = true;
        int n = 0;
        Map<String, List<ApiGroup>> back = new LinkedHashMap<>();
        for (Before b : d.before) {
            ApiGroup g = b.g;
            if (e.group(g.gid()) != g || !Hierarchy.same(g.branch(), d.path)) {
                continue;
            }
            if (!g.branch().equals(b.branch)) {
                e.moveToBranch(List.of(g), e.findOrCreateBranch(b.branch, false).id(), PlacementBook.Action.REVERT, false, "hoàn tác chuyển nhánh", false);
                g.popPlace();
                n++;
            }
            if (b.pending) {
                g.setPlaceHint(b.hint);
                g.setDupPending(b.dupPending);
                g.setPending(true);
                e.book().setPending(g.bookKey(), true);
            }
            PlacementBook.Record r = Text.blank(g.bookKey()) ? null : e.book().get(g.bookKey());
            if (r != null) {
                e.book().setPlace(g.bookKey(), b.place);
                r.placeConfirmed = b.confirmed;
                if (b.origin != null && b.origin.equals(r.originGid)) {
                    r.originBranch = b.originBranch;
                }
            }
            if (b.cluster != null) {
                back.computeIfAbsent(b.cluster, k -> new ArrayList<>()).add(g);
            }
            e.touch(g);
        }
        back.forEach((id, gs) -> {
            if (e.clusterById(id) != null) {
                e.addToCluster(id, gs);
            } else {                                        // the last one that left took the group with it
                Bundle b = d.bundles.get(id);
                e.createCluster(b.branch, b.name, b.colour, gs);
            }
        });
        for (int i = d.added.size() - 1; i >= 0; i--) {
            e.dropEmptyBranch(d.added.get(i));
        }
        e.changes().structure();
        return n;
    }
}
