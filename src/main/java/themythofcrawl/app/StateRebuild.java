package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.13 (P2): a workspace state made again from the APIs themselves, for when no copy of state.json can be read: the
 * branches, what was already captured, and where each endpoint lives. Colours, groups of APIs, hits and the Excel list are
 * only in state.json and cannot be made again.
 */
final class StateRebuild {
    private StateRebuild() {
    }

    static Map<String, Object> from(Collection<ApiGroup> groups) {
        Map<Integer, String> names = new LinkedHashMap<>();
        Map<String, Integer> seen = new LinkedHashMap<>();
        PlacementBook book = new PlacementBook();
        for (ApiGroup g : groups) {
            if (!Text.blank(g.branch())) {
                names.putIfAbsent(g.branchId(), g.branch());
            }
            if (g.dedupKey() != null) {
                seen.putIfAbsent(g.dedupKey(), g.gid());
            }
            String key = g.bookKey();
            if (key == null) {
                continue;
            }
            boolean first = book.get(key) == null;
            book.ensure(key, g.method(), g.host(), g.path());
            if (first) {
                book.live(key, g.gid(), g.pending());
                book.setOrigin(key, g.gid(), g.branch());
                if (!g.pending()) {
                    book.setPlace(key, g.branch());
                }
            }
            while (book.get(key).nextNo < g.dupNo()) {
                book.nextCopyNo(key);
            }
            for (String t : g.tags()) {
                book.setTag(key, t, true);
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> bs = new ArrayList<>();
        names.forEach((id, name) -> bs.add(Map.of("id", (long) id, "name", name, "created", "")));
        m.put("branches", bs);
        m.put("seen", new ArrayList<Object>(seen.keySet()));
        Map<String, Object> sg = new LinkedHashMap<>();
        seen.forEach((k, v) -> sg.put(k, (long) v));
        m.put("seen_gid", sg);
        m.put("places", book.toJson());
        return m;
    }
}
