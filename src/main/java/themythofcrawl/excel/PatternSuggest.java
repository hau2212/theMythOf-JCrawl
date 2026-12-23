package themythofcrawl.excel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Text;

/**
 * V_11.6, no standard Excel: APIs that differ in exactly ONE path segment ("/api/u/alice/orders", "/api/u/bob/orders")
 * are probably one API with a word ID. Suggests "GET /api/u/{id}/orders" (the user confirms; the pattern then syncs to
 * the team, so both sides' lists merge).
 */
public final class PatternSuggest {
    public record Suggestion(String method, String pattern, List<String> paths) {
        public String line() {
            return method + " " + pattern;
        }
    }

    private PatternSuggest() {
    }

    /** @param apis {method, path} pairs; at least {@code min} paths must share the shape. */
    public static List<Suggestion> suggest(List<String[]> apis, int min, Set<String> already) {
        Map<String, Set<String>> byShape = new LinkedHashMap<>();
        Map<String, String[]> shapeInfo = new LinkedHashMap<>();
        for (String[] a : apis) {
            String m = Text.nz(a[0]).toUpperCase(Locale.ROOT);
            String p = Text.stripQuery(Text.nz(a[1]));
            String[] seg = p.split("/", -1);
            for (int i = 1; i < seg.length; i++) {
                if (seg[i].isEmpty() || seg[i].startsWith("{") || themythofcrawl.core.ApiMatch.routeWord(seg[i]) > 0) {
                    continue;
                }
                String[] t = seg.clone();
                t[i] = "{id}";
                String tpl = String.join("/", t);
                String key = m + " " + tpl;
                byShape.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(p);
                shapeInfo.putIfAbsent(key, new String[] {m, tpl});
            }
        }
        List<Suggestion> out = new ArrayList<>();
        Set<String> covered = new LinkedHashSet<>();
        byShape.entrySet().stream()
                .sorted((x, y) -> Integer.compare(y.getValue().size(), x.getValue().size()))
                .forEach(e -> {
                    Set<String> ps = e.getValue();
                    String[] info = shapeInfo.get(e.getKey());
                    if (ps.size() < Math.max(2, min) || already != null && (already.contains(e.getKey()) || already.contains("* " + info[1]))) {
                        return;
                    }
                    // the varying segment must really vary and the rest must be literal words (not all IDs already)
                    if (covered.containsAll(ps)) {
                        return;
                    }
                    if (info[1].equals("/{id}")) {
                        return;
                    }
                    covered.addAll(ps);
                    out.add(new Suggestion(info[0], info[1], new ArrayList<>(ps)));
                });
        return out;
    }
}
