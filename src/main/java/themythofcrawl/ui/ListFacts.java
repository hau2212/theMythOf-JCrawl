package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.excel.HitLog;
import themythofcrawl.excel.NearMissIndex;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.CallSeen;
import themythofcrawl.project.ApiList;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectData.Row;
import themythofcrawl.project.CoverageStats;

/**
 * V_16.17: the list of the APIs with what only this workspace knows about them: how often each was met, and which API is like one nobody
 * met. Made off the EDT, never changed afterwards.
 */
final class ListFacts {
    /** One time an API was met. {@code gid} 0 = of a file row whose API is gone. */
    record Met(long atMs, String time, String path, int times, int gid) {
    }

    final ProjectData data;
    final ApiList list;
    /** The letter of the open workspace. */
    final String mine;
    private final Map<Row, List<ApiGroup>> apis = new IdentityHashMap<>();
    private final Map<Row, Integer> met = new IdentityHashMap<>();
    private final Map<Row, String> near = new IdentityHashMap<>();
    /** The branches of the tree, in its order. */
    final Collection<String> tree;
    /** The list the open account goes by, null = it has none, and whether it is the one of the project. */
    final TargetList own;
    final boolean same;
    private final TargetList targets;
    private final HitLog hits;

    ListFacts(ProjectData d, Collection<String> tree, Engine engine, String mine) {
        data = d;
        this.mine = mine;
        targets = d.list();
        this.tree = tree;
        own = engine.targets();
        same = own == targets || own != null && targets != null && own.size() == targets.size() && own.toJson().equals(targets.toJson());
        hits = engine.hits();
        List<ApiGroup> groups = engine.groups();
        Map<Integer, ApiGroup> byId = new HashMap<>();
        groups.forEach(g -> byId.put(g.gid(), g));
        NearMissIndex index = null;
        for (Row r : d.rows()) {
            List<ApiGroup> mineOf = new ArrayList<>();
            ProjectData.Cell c = r.cells.get(mine);
            for (int gid : c == null ? List.<Integer>of() : c.gids) {
                if (byId.containsKey(gid)) {
                    mineOf.add(byId.get(gid));
                }
            }
            apis.put(r, mineOf);
            int n = entry(r) == null ? 0 : hits.count(entry(r));
            met.put(r, Math.max(n, mineOf.stream().flatMap(g -> g.calls().stream()).mapToInt(CallSeen::times).sum()));
            if (entry(r) != null && CoverageStats.never(r) && !groups.isEmpty()) {
                index = index == null ? new NearMissIndex(groups) : index;
                NearMissIndex.Suggestion s = index.suggest(entry(r));
                if (s != null) {
                    near.put(r, s.group().method() + " " + Text.stripQuery(s.group().shownPath()));
                }
            }
        }
        list = new ApiList(d, tree, this::met);
    }

    /** The row of the file, null = it is not in one. */
    TargetEntry entry(Row r) {
        return data.entry(r);
    }

    /** The APIs of the open workspace that are this row. */
    List<ApiGroup> apis(Row r) {
        return apis.getOrDefault(r, List.of());
    }

    int met(Row r) {
        return met.getOrDefault(r, 0);
    }

    String near(Row r) {
        return near.getOrDefault(r, "");
    }

    /** Where it was met, the last one first. */
    List<Met> last(Row r, int most) {
        List<Met> out = new ArrayList<>();
        for (ApiGroup g : apis(r)) {
            for (CallSeen c : g.calls()) {
                out.add(new Met(c.lastMs(), "", c.path(), c.times(), g.gid()));
            }
        }
        out.sort(java.util.Comparator.comparingLong(Met::atMs).reversed());
        if (out.isEmpty() && entry(r) != null) {       // met before V_16.14, or the API was deleted since
            List<HitLog.Event> ev = hits.events(entry(r));
            for (int i = ev.size() - 1; i >= 0; i--) {
                HitLog.Event e = ev.get(i);
                out.add(new Met(0, e.time(), e.path(), 1, e.gid() == null ? 0 : e.gid()));
            }
        }
        return out.size() > most ? List.copyOf(out.subList(0, most)) : out;
    }
}
