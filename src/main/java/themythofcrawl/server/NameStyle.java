package themythofcrawl.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_13.9 "Kiểu đặt tên": how a JCrawl branch path becomes the NAME of an item on the tracking server.
 * Pure rules (no Swing, no network). Built-in styles plus styles the user makes (saved with the project).
 *
 * @param separator    text between levels (" > ", ">", " / "...)
 * @param rootFrom     first level to rename (e.g. "Toppage"); blank = none
 * @param rootTo       its new text (e.g. "Home Page"); blank with rootFrom set = drop the first level
 * @param lastLevels   keep only the last N levels (0 = all)
 * @param replacements literal "from -> to" replacements applied to each level, in order
 * @param prefix       text before the name; may use {method} {stt} {account} {leaf}
 * @param suffix       text after the name; same variables
 * @param maxLen       shorten in the middle above this length (0 = no limit)
 */
public record NameStyle(String id, String label, String separator, String rootFrom, String rootTo, int lastLevels,
                        List<String[]> replacements, String prefix, String suffix, int maxLen) {

    public static final String JCRAWL = "jcrawl";

    public NameStyle {
        id = Text.blank(id) ? "custom" : id.trim();
        label = Text.blank(label) ? id : label.trim();
        separator = separator == null || separator.isEmpty() ? Hierarchy.SEP : separator;
        rootFrom = Text.nz(rootFrom).trim();
        rootTo = Text.nz(rootTo).trim();
        lastLevels = Math.max(0, Math.min(20, lastLevels));
        replacements = replacements == null ? List.of() : List.copyOf(replacements);
        prefix = Text.nz(prefix);
        suffix = Text.nz(suffix);
        maxLen = Math.max(0, Math.min(2000, maxLen));
    }

    /** The built-in styles, in menu order. */
    public static List<NameStyle> builtIns() {
        return List.of(
                new NameStyle(JCRAWL, "Chuẩn JCrawl (đúng đường dẫn nhánh)", Hierarchy.SEP, "", "", 0, List.of(), "", "", 0),
                new NameStyle("server-like", "Giống server: Toppage -> Home Page", Hierarchy.SEP, Hierarchy.ROOT, "Home Page", 0,
                        List.of(), "", "", 0),
                new NameStyle("no-root", "Bỏ cấp gốc (Toppage)", Hierarchy.SEP, Hierarchy.ROOT, "", 0, List.of(), "", "", 0),
                new NameStyle("leaf", "Chỉ cấp cuối", Hierarchy.SEP, "", "", 1, List.of(), "", "", 0),
                new NameStyle("last2", "2 cấp cuối", Hierarchy.SEP, "", "", 2, List.of(), "", "", 0),
                new NameStyle("stt", "STT Excel + đường dẫn", Hierarchy.SEP, "", "", 0, List.of(), "{stt}. ", "", 0));
    }

    public static NameStyle byId(List<NameStyle> styles, String id) {
        for (NameStyle s : styles) {
            if (s.id().equals(id)) {
                return s;
            }
        }
        return styles.isEmpty() ? builtIns().get(0) : styles.get(0);
    }

    /** The server name for a branch path. {@code vars}: method, stt, account (missing ones become empty). */
    public String apply(String branchPath, Map<String, String> vars) {
        List<String> parts = new ArrayList<>(Hierarchy.split(Text.nz(branchPath)));
        if (!rootFrom.isEmpty() && !parts.isEmpty() && parts.get(0).equalsIgnoreCase(rootFrom)) {
            if (rootTo.isEmpty()) {
                parts.remove(0);
            } else {
                parts.set(0, rootTo);
            }
        }
        if (lastLevels > 0 && parts.size() > lastLevels) {
            parts = new ArrayList<>(parts.subList(parts.size() - lastLevels, parts.size()));
        }
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            String t = p;
            for (String[] r : replacements) {
                if (r != null && r.length == 2 && !Text.blank(r[0])) {
                    t = t.replace(r[0], Text.nz(r[1]));
                }
            }
            out.add(t.trim());
        }
        String leaf = out.isEmpty() ? "" : out.get(out.size() - 1);
        String body = String.join(separator, out);
        String name = vars(prefix, vars, leaf) + body + vars(suffix, vars, leaf);
        name = name.trim();
        if (maxLen > 0 && name.length() > maxLen) {
            int head = maxLen * 2 / 3;
            int tail = Math.max(0, maxLen - head - 3);
            name = name.substring(0, head) + "..." + name.substring(name.length() - tail);
        }
        return name;
    }

    private static String vars(String text, Map<String, String> vars, String leaf) {
        if (text.isEmpty()) {
            return "";
        }
        Map<String, String> v = vars == null ? Map.of() : vars;
        return text.replace("{method}", Text.nz(v.get("method")))
                .replace("{stt}", Text.nz(v.get("stt")))
                .replace("{account}", Text.nz(v.get("account")))
                .replace("{leaf}", leaf);
    }

    /**
     * True when two names say the same path whatever the separator / spacing / case ("A > B" = "A>B" = "a -> b").
     * Used to show whether the server name already matches the tree.
     */
    public static boolean sameName(String a, String b) {
        return levelsKey(a).equals(levelsKey(b));
    }

    static String levelsKey(String name) {
        List<String> out = new ArrayList<>();
        for (String s : Text.nz(name).split("\\s*(?:->|>|/)\\s*")) {
            if (!s.isBlank()) {
                out.add(s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT));
            }
        }
        return String.join("|", out);
    }

    // ------------------------------------------------------------------ persistence (project prefs)
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("label", label);
        m.put("separator", separator);
        m.put("root_from", rootFrom);
        m.put("root_to", rootTo);
        m.put("last_levels", lastLevels);
        List<Object> rs = new ArrayList<>();
        for (String[] r : replacements) {
            rs.add(List.of(Text.nz(r[0]), Text.nz(r[1])));
        }
        m.put("replacements", rs);
        m.put("prefix", prefix);
        m.put("suffix", suffix);
        m.put("max_len", maxLen);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static NameStyle fromMap(Map<String, Object> m) {
        List<String[]> rs = new ArrayList<>();
        for (Object o : Json.list(m, "replacements")) {
            if (o instanceof List<?> l && l.size() == 2) {
                rs.add(new String[] {String.valueOf(l.get(0)), String.valueOf(l.get(1))});
            }
        }
        return new NameStyle(Json.str(m, "id", "custom"), Json.str(m, "label", ""), Json.str(m, "separator", Hierarchy.SEP),
                Json.str(m, "root_from", ""), Json.str(m, "root_to", ""), (int) Json.num(m, "last_levels", 0), rs,
                Json.str(m, "prefix", ""), Json.str(m, "suffix", ""), (int) Json.num(m, "max_len", 0));
    }

    /** Built-ins + the user's styles from JSON (a user style with a built-in id replaces it). */
    @SuppressWarnings("unchecked")
    public static List<NameStyle> load(String json) {
        List<NameStyle> out = new ArrayList<>(builtIns());
        if (Text.blank(json)) {
            return out;
        }
        try {
            Object root = Json.parse(json);
            if (root instanceof List<?> l) {
                for (Object o : l) {
                    if (o instanceof Map<?, ?> om) {
                        NameStyle s = fromMap((Map<String, Object>) om);
                        out.removeIf(x -> x.id().equals(s.id()));
                        out.add(s);
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // bad saved data: built-ins only
        }
        return out;
    }

    /** JSON of the user's own styles only. */
    public static String saveCustom(List<NameStyle> all) {
        List<Object> out = new ArrayList<>();
        List<String> builtIn = builtIns().stream().map(NameStyle::id).toList();
        for (NameStyle s : all) {
            if (!builtIn.contains(s.id())) {
                out.add(s.toMap());
            }
        }
        return Json.write(out);
    }
}
