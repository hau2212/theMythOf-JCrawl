package themythofcrawl.export;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import themythofcrawl.core.Json;

/**
 * V_16.20: several files at once: the designs they are made with, and the language when it is not the one of each design.
 *
 * @param lang    "vi", "en", "" = each file as its own design says
 * @param designs the ids, in the order the files are made; one that is not there any more is passed over
 * @param own     made by the user, it can be deleted
 */
public record ExportSet(String id, String name, String lang, List<String> designs, boolean own) {
    public static final String WEEKLY = "bo-gui-khach", INSIDE = "bo-noi-bo", EACH = "bo-tung-file";

    public ExportSet {
        name = name == null ? "" : name.strip();
        lang = "vi".equals(lang) || "en".equals(lang) ? lang : "";
        designs = List.copyOf(new LinkedHashSet<>(designs));
    }

    /** Those that are there from the start. */
    public static List<ExportSet> usual() {
        return List.of(new ExportSet(WEEKLY, "Gửi khách hằng tuần", "en", List.of(ExportSpec.ASK), false), new ExportSet(INSIDE, "Nội bộ", "", List.of(ExportSpec.ALL), false),
                new ExportSet(EACH, "Mỗi báo cáo một file", "",
                        List.of(ExportSpec.TEAM, ExportSpec.TEAM_ASK, ExportSpec.FILES, ExportSpec.ACCESS, ExportSpec.BUGS, ExportSpec.ROUND, ExportSpec.COMPARE, ExportSpec.PUSH), false));
    }

    /** The way a set is without anything the user did, null = it is the user's own. */
    public static ExportSet usual(String id) {
        return usual().stream().filter(s -> s.id.equals(id)).findFirst().orElse(null);
    }

    public ExportSet lang(String l) {
        return new ExportSet(id, name, l, designs, own);
    }

    public ExportSet designs(List<String> l) {
        return new ExportSet(id, name, lang, l, own);
    }

    public ExportSet named(String n) {
        return new ExportSet(id, n, lang, designs, own);
    }

    /** The same as one of the user's own. */
    public ExportSet copy(String n) {
        return new ExportSet("bo-" + UUID.randomUUID().toString().substring(0, 8), n, lang, designs, true);
    }

    Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("lang", lang);
        m.put("designs", designs);
        m.put("own", own);
        return m;
    }

    /** null = nothing that can be used. */
    static ExportSet fromMap(Map<String, Object> m) {
        String id = Json.str(m, "id", ""), name = Json.str(m, "name", "");
        if (id.isBlank() || name.isBlank()) {
            return null;
        }
        List<String> l = new ArrayList<>();
        for (Object o : Json.list(m, "designs")) {
            if (o != null && !o.toString().isBlank()) {
                l.add(o.toString());
            }
        }
        return new ExportSet(id, name, Json.str(m, "lang", ""), l, usual(id) == null);
    }
}
