package themythofcrawl.carry;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Json;

/** V_16.13 (P3): whether two workspace states say the same, but for what changes by only opening or looking. */
final class States {
    private static final List<String> VOLATILE = List.of("save", "version", "active_branch", "recent_dest", "machines", "next_gid", "next_branch",
            "next_cluster_id", "skipped", "api_data", "api_look", "pushed_reads");
    private static final List<String> NESTED = List.of("places", "hits", "targets");

    private States() {
    }

    static boolean same(Map<String, Object> a, Map<String, Object> b) {
        return Prints.same(plain(a), plain(b));
    }

    private static Map<String, Object> plain(Map<String, Object> s) {
        Map<String, Object> m = new LinkedHashMap<>(s);
        m.keySet().removeAll(VOLATILE);
        for (String k : NESTED) {
            if (m.get(k) instanceof String j && !j.isBlank()) {
                try {
                    m.put(k, Json.parseObject(j));
                } catch (RuntimeException e) {
                    // compared as text
                }
            }
        }
        return m;
    }
}
