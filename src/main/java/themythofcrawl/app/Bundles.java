package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.GroupCluster;

/** V_16.21: which APIs each group ("Nhóm") held, so that APIs that come back are in theirs again, in the order they had. */
final class Bundles {
    private final Engine e;
    private final Map<GroupCluster, List<Integer>> was = new LinkedHashMap<>();

    Bundles(Engine e) {
        this.e = e;
        synchronized (e) {
            e.clusters.forEach(c -> was.put(c, List.copyOf(c.gids())));
        }
    }

    /** {@code gs} are in their branches again. */
    void back(Collection<ApiGroup> gs) {
        synchronized (e) {
            Set<Integer> want = new HashSet<>();
            gs.forEach(g -> want.add(g.gid()));
            was.forEach((c, ids) -> back(c, ids, want));
            e.clusters.removeIf(GroupCluster::isEmpty);
            List<GroupCluster> order = new ArrayList<>(was.keySet());
            order.retainAll(e.clusters);
            e.clusters.stream().filter(c -> !was.containsKey(c)).forEach(order::add);
            e.clusters.clear();
            e.clusters.addAll(order);
            e.stateDirty = true;
        }
    }

    private void back(GroupCluster c, List<Integer> ids, Set<Integer> want) {
        Set<Integer> mine = new HashSet<>();
        for (int id : ids) {
            ApiGroup g = want.contains(id) ? e.group(id) : null;
            if (g != null && Hierarchy.key(g.branch()).equals(c.branchKey())) {
                mine.add(id);
            }
        }
        if (mine.isEmpty()) {
            return;
        }
        boolean here = e.clusters.contains(c);
        Set<Integer> now = here ? c.gids() : Set.of();
        c.gids().forEach(c::removeGid);
        ids.stream().filter(id -> mine.contains(id) || now.contains(id)).forEach(c::addGid);
        now.forEach(c::addGid);                              // what came into it since is behind them
        if (!here) {
            e.clusters.add(c);
        }
        e.clusters.stream().filter(o -> o != c).forEach(o -> mine.forEach(o::removeGid));
    }
}
