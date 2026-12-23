package themythofcrawl.model;

import java.util.LinkedHashMap;
import java.util.Map;

import themythofcrawl.core.Json;

/**
 * V_16.13 (P3): one difference a merge of two workspaces had to decide by itself.
 *
 * @param from name of the computer the other version came from
 */
public record MergeNote(long atMs, String from, String text) {
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("at", atMs);
        m.put("from", from);
        m.put("text", text);
        return m;
    }

    public static MergeNote fromMap(Map<String, Object> m) {
        return new MergeNote(Json.num(m, "at", 0), Json.str(m, "from", ""), Json.str(m, "text", ""));
    }
}
