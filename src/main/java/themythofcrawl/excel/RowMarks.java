package themythofcrawl.excel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;

import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Text;

/**
 * V_16.14: what an Excel list says about the paths of a site: {@code /api/users/{id}} is as good as the user marking that piece.
 * A value that is written out in another row ({@code /api/users/export}) stays an API of its own. Built once per list.
 */
public final class RowMarks {
    private static final class Spot {
        String name;
        List<String> pieces;
        /** What may stand there as the user limited it ({num}: digits), "" = anything. */
        String only;
        int rank;
        final Set<String> next = new TreeSet<>();
    }

    private final boolean ids;
    private final Map<String, Map<String, Spot>> spots = new HashMap<>();
    /** The pieces written out at a place, whatever the method. */
    private final Map<String, Set<String>> literal = new HashMap<>();

    public RowMarks(TargetList list, boolean idsAsParams) {
        ids = idsAsParams;
        if (list == null) {
            return;
        }
        for (TargetEntry t : list.entries()) {
            List<String> segs = PathMatch.segments(t.path());
            StringBuilder at = new StringBuilder();
            for (int i = 0; i < segs.size(); i++) {
                String s = segs.get(i), form = form(s);
                if (form == null) {
                    literal.computeIfAbsent(at.toString(), k -> new TreeSet<>()).add(ApiMatch.decode(s));
                } else {
                    Map<String, Spot> here = spots.computeIfAbsent(at.toString(), k -> new HashMap<>());
                    Spot x = here.computeIfAbsent(form + only(s), k -> spot(s, here.size()));
                    x.next.add(i + 1 >= segs.size() ? "$" : form(segs.get(i + 1)) != null ? "*" : ApiMatch.decode(segs.get(i + 1)));
                }
                at.append('/').append(form == null ? s.toLowerCase(Locale.ROOT) : form);
            }
        }
    }

    /** "don-{}.json" of "don-{so}.json", null = no variable in it. */
    private String form(String seg) {
        if (PathMatch.segment(seg, ids).literal()) {
            return null;
        }
        return seg.startsWith(":") || !PathMatch.hasPlaceholder(seg) ? "{}" : PathMatch.PLACEHOLDER.matcher(seg).replaceAll("{}");
    }

    private String only(String seg) {
        String rx = PathMatch.segment(seg, ids).regex();
        return rx.equals(PathMatch.segment(seg, ids, null).regex()) ? "" : rx;
    }

    private Spot spot(String seg, int rank) {
        Spot x = new Spot();
        x.rank = rank;
        x.only = only(seg);
        String form = form(seg);
        x.pieces = List.of(form.split("\\{\\}", -1));
        Matcher m = PathMatch.PLACEHOLDER.matcher(seg);
        String name = PlaceholderCatalog.sanitizeName(seg.startsWith(":") ? seg : m.find() ? m.group() : "id").toLowerCase(Locale.ROOT);
        x.name = name.isEmpty() || !name.matches("[\\w.-]+") ? "id" : name;
        return x;
    }

    /** The marks for a request that falls on row {@code t}. {@code host}: as {@link themythofcrawl.core.ApiIndex#host} writes it. */
    public List<ApiMatch.Rule> of(TargetEntry t, String path, String host) {
        List<String> segs = PathMatch.segments(t.path()), have = ApiMatch.segments(path);
        int base = have.size() - segs.size();
        if (base < 0) {
            return List.of();
        }
        List<ApiMatch.Rule> out = new ArrayList<>();
        StringBuilder front = new StringBuilder(), idFront = new StringBuilder();
        for (int i = 0; i < base; i++) {        // /tenant/55 in front of the row: 55 may have become a variable, or not yet
            front.append('/').append(ApiMatch.literal(have.get(i)));
            idFront.append('/').append(Text.isIdSegment(have.get(i)) ? "{id}" : ApiMatch.literal(have.get(i)));
        }
        rules(t, host, segs, have, base, front.toString(), out);
        if (!idFront.toString().contentEquals(front)) {
            rules(t, host, segs, have, base, idFront.toString(), out);
        }
        return out;
    }

    private void rules(TargetEntry t, String host, List<String> segs, List<String> have, int base, String front, List<ApiMatch.Rule> out) {
        StringBuilder at = new StringBuilder(), real = new StringBuilder(front);
        for (int i = 0; i < segs.size(); i++) {
            String form = form(segs.get(i));
            Spot x = form == null ? null : spots.getOrDefault(at.toString(), Map.of()).get(form + only(segs.get(i)));
            if (x != null) {
                Set<String> next = x.next;
                if (i + 1 < segs.size() && !next.contains("*") && !next.contains(have.get(base + i + 1))) {
                    next = new TreeSet<>(next);
                    next.add(have.get(base + i + 1));       // the file writes /API/, the site /api/
                }
                out.add(new ApiMatch.Rule(t.host() == null ? "*" : host, real.toString(), x.name, x.pieces, Set.of(),
                        literal.getOrDefault(at.toString(), Set.of()), next, false, true, x.only, x.rank));
                real.append('/').append(String.join("{" + x.name + "}", x.pieces));
            } else {
                real.append('/').append(ApiMatch.literal(have.get(base + i)));
            }
            at.append('/').append(form == null ? segs.get(i).toLowerCase(Locale.ROOT) : form);
        }
    }

    /** The places of the request that are a variable in row {@code t}. */
    public List<Integer> variables(TargetEntry t, String path) {
        List<String> segs = PathMatch.segments(t.path());
        int base = ApiMatch.segments(path).size() - segs.size();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; base >= 0 && i < segs.size(); i++) {
            if (form(segs.get(i)) != null) {
                out.add(base + i);
            }
        }
        return out;
    }
}
