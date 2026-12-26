package themythofcrawl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Json;

/** The list of block rules from before V_3.4, as the versions up to V_16.21 saved it. */
public final class OldList {
    private OldList() {
    }

    /** @param effect INTERCEPT_WAIT, BLOCK_SPOOF, BLOCK_DROP or ALLOW; {@code how} WILDCARD, TEMPLATE, CONTAINS or REGEX */
    public static Map<String, Object> rule(String id, String name, boolean enabled, String effect, String branch, boolean sub, String host, String how, String path,
            Collection<String> methods, int status, String body) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("enabled", enabled);
        m.put("effect", effect);
        m.put("branchScope", branch);
        m.put("includeSubBranches", sub);
        m.put("hostPattern", host);
        m.put("pathMatchType", how);
        m.put("pathPattern", path);
        m.put("methods", new ArrayList<Object>(methods));
        m.put("spoofStatus", status);
        m.put("spoofBody", body);
        return m;
    }

    @SafeVarargs
    public static String json(Map<String, Object>... rules) {
        return json(List.of(rules));
    }

    public static String json(List<Map<String, Object>> rules) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 1);
        m.put("rules", new ArrayList<Object>(rules));
        return Json.write(m);
    }
}
