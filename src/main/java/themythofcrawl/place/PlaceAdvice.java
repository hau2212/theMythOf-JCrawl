package themythofcrawl.place;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;

/**
 * V_16.21: what is proposed for an API that waits for its place, and why. The branch it was captured into is right unless the APIs that
 * are like it say otherwise with one voice: all that share the longest part of its path are in one other branch, and nothing of the same
 * module is where it is now. Whoever is not sure proposes nothing.
 */
public final class PlaceAdvice {
    public enum What {
        /** It is where it belongs, as far as anyone can tell. */
        STAY,
        /** APIs like it are in another branch. */
        MOVE,
        /** The same API is already somewhere else. */
        TWICE
    }

    /** {@code to}: the branch of {@link What#MOVE}; {@code like} APIs below {@code prefix} are there. {@code first}: of {@link What#TWICE}. */
    public record Advice(What what, String to, int like, String prefix, ApiGroup first) {
    }

    private static final Advice STAY = new Advice(What.STAY, null, 0, "", null);

    /** Host and the beginning of a path: the branches whose APIs begin like that, and how many do. */
    private final Map<String, Map<String, int[]>> near = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();

    /** {@code all}: those that wait themselves prove nothing. */
    public PlaceAdvice(Collection<ApiGroup> all) {
        for (ApiGroup g : all) {
            if (g.pending() || g.hidden() || Text.blank(g.bookKey())) {
                continue;
            }
            String b = Hierarchy.key(g.branch());
            names.putIfAbsent(b, Hierarchy.normalize(g.branch()));
            String host = host(g.bookKey());
            List<String> t = pieces(g.bookKey());
            StringBuilder at = new StringBuilder();
            for (String s : t) {
                at.append('/').append(s);
                near.computeIfAbsent(host + " " + at, k -> new LinkedHashMap<>()).computeIfAbsent(b, k -> new int[1])[0]++;
            }
        }
    }

    /** {@code origin}: the first one of the same API, for one that waits because it is there twice. */
    public Advice of(ApiGroup g, ApiGroup origin) {
        if (g.dupPending()) {
            return new Advice(What.TWICE, null, 0, "", origin == g ? null : origin);
        }
        if (g.placeHint() != null || Text.blank(g.bookKey())) {
            return STAY;                                        // it was there before: nothing says more than that
        }
        String host = host(g.bookKey()), here = Hierarchy.key(g.branch());
        List<String> t = pieces(g.bookKey());
        Map<String, int[]> best = null;
        String prefix = "";
        for (int n = t.size(); n > 0; n--) {
            String p = "/" + String.join("/", t.subList(0, n));
            if (ApiMatch.base(p)) {
                break;
            }
            Map<String, int[]> by = near.get(host + " " + p);
            if (by == null) {
                continue;
            }
            if (best == null) {
                best = by;
                prefix = p;
            }
            for (String b : by.keySet()) {
                if (b.equals(here) || inside(names.get(b), g.branch()) || inside(g.branch(), names.get(b))) {
                    return STAY;                                // something of the same module is here already
                }
            }
        }
        if (best == null || best.size() != 1) {
            return STAY;
        }
        Map.Entry<String, int[]> one = best.entrySet().iterator().next();
        return new Advice(What.MOVE, names.get(one.getKey()), one.getValue()[0], prefix, null);
    }

    private static boolean inside(String branch, String of) {
        return Hierarchy.matchesPrefix(Hierarchy.normalize(branch), Hierarchy.normalize(of));
    }

    private static String host(String key) {
        int a = key.indexOf('|'), b = key.lastIndexOf('|');
        return a < 0 || b <= a ? "" : key.substring(a + 1, b);
    }

    private static List<String> pieces(String key) {
        String t = ApiIndex.common(Text.stripQuery(ApiIndex.template(key)));
        return t.length() < 2 ? List.of() : List.of(t.substring(1).split("/", -1));
    }
}
