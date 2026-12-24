package themythofcrawl.excel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * V_16.17: rows of the standard list that cannot be right, with ready answers. What the user answers is kept in the workspace; the file
 * itself is never written. Loaded again, the file gets the same answers where it still says the same.
 */
public final class ListCheck {
    public enum Kind { METHOD, METHOD_IN_PATH, SPACE, STT, SAME }

    /** One answer: {@code field} "method", "stt", "path", "row" (take it out) or "" (it is right). */
    public record Fix(String label, String field, String value) {
        public static final Fix DROP = new Fix("Bỏ dòng này", "row", "");
        public static final Fix KEEP = new Fix("Giữ nguyên", "", "");
    }

    public record Problem(int rowNo, Kind kind, String text, List<Fix> fixes) {
    }

    private ListCheck() {
    }

    /** By row, in the order of the file. One row can have several. */
    public static Map<Integer, List<Problem>> of(TargetList t) {
        Map<Integer, List<Problem>> out = new LinkedHashMap<>();
        if (t == null) {
            return out;
        }
        Map<String, TargetEntry> stt = new HashMap<>();
        Map<Integer, TargetEntry> same = new HashMap<>();
        for (TargetEntry[] d : t.duplicates()) {
            same.put(d[0].rowNo(), d[1]);
        }
        long free = 0;
        for (TargetEntry e : t.entries()) {
            Long n = TargetList.whole(e.sttText());
            free = Math.max(free, n == null ? 0 : n);
        }
        for (TargetEntry e : t.entries()) {
            String wrong = e.wrongMethod();
            if (!wrong.isEmpty()) {
                List<Fix> f = new ArrayList<>();
                for (String m : like(wrong)) {
                    f.add(new Fix("Sửa thành " + m, "method", m));
                }
                add(out, t, e, Kind.METHOD, "Method lạ: " + wrong, f, true);
            }
            String[] split = methodInPath(e.path());
            if (split != null) {
                add(out, t, e, Kind.METHOD_IN_PATH, "Method nằm chung ô với path", List.of(new Fix("Tách thành " + split[0] + " " + split[1], "both", split[0] + " " + split[1])), true);
            } else if (e.path().chars().anyMatch(Character::isWhitespace)) {
                add(out, t, e, Kind.SPACE, "Path có khoảng trắng", List.of(new Fix("Bỏ khoảng trắng", "path", e.path().replaceAll("\\s+", ""))), true);
            }
            String no = e.sttText().trim();
            if (!no.isEmpty()) {
                Long n = TargetList.whole(no);
                TargetEntry first = stt.putIfAbsent(n == null ? no.toLowerCase(Locale.ROOT) : n.toString(), e);
                if (first != null && !same.containsKey(e.rowNo())) {
                    long to = free + 1;
                    if (add(out, t, e, Kind.STT, "STT " + no + " bị trùng", List.of(new Fix("Đổi thành " + to, "stt", String.valueOf(to))), false)) {
                        free++;
                    }
                }
            }
            TargetEntry first = same.get(e.rowNo());
            if (first != null) {
                add(out, t, e, Kind.SAME, "Trùng với dòng " + first.line() + (first.sttText().isEmpty() ? "" : " (STT " + first.sttText() + ")"), List.of(), true);
            }
        }
        return out;
    }

    private static boolean add(Map<Integer, List<Problem>> out, TargetList t, TargetEntry e, Kind k, String text, List<Fix> fixes, boolean drop) {
        if (t.kept().contains(key(e, k))) {
            return false;
        }
        List<Fix> f = new ArrayList<>(fixes);
        if (drop) {
            f.add(Fix.DROP);
        }
        f.add(Fix.KEEP);
        out.computeIfAbsent(e.rowNo(), x -> new ArrayList<>()).add(new Problem(e.rowNo(), k, text, List.copyOf(f)));
        return true;
    }

    /** "GET /api/x" typed in the path column. */
    private static String[] methodInPath(String path) {
        String[] p = path.trim().split("\\s+", 2);
        return p.length == 2 && PathMatch.HTTP_METHODS.contains(p[0].toUpperCase(Locale.ROOT)) && !p[1].isBlank() && p[1].contains("/")
                ? new String[] {p[0].toUpperCase(Locale.ROOT), p[1].trim()} : null;
    }

    /** The methods somebody can have meant, the closest first. */
    static List<String> like(String said) {
        String s = said.trim().toUpperCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        int best = 3;
        for (String m : PathMatch.HTTP_METHODS) {
            int d = apart(s, m);
            if (d < best) {
                best = d;
                out.clear();
            }
            if (d == best && d < 3 && d < m.length() - 1) {
                out.add(m);
            }
        }
        return out;
    }

    private static int apart(String a, String b) {
        int[] was = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            was[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int[] now = new int[b.length() + 1];
            now[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                now[j] = Math.min(Math.min(now[j - 1], was[j]) + 1, was[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
            was = now;
        }
        return was[b.length()];
    }

    private static String key(TargetEntry e, Kind k) {
        return k + "|" + e.methodLabel() + " " + e.path() + "|" + e.sttText();
    }

    // ------------------------------------------------------------------ answers
    public static TargetList fix(TargetList t, Problem p, Fix f) {
        TargetEntry e = t.row(p.rowNo());
        if (e == null) {
            return t;
        }
        Set<String> kept = new TreeSet<>(t.kept());
        List<TargetList.Edit> edits = new ArrayList<>(t.edits());
        List<TargetEntry> rows = new ArrayList<>(t.entries());
        int at = rows.indexOf(e);
        if (f.field().isEmpty()) {
            kept.add(key(e, p.kind()));
            return t.with(rows, kept, edits);
        }
        edits.add(new TargetList.Edit(e.rowNo(), f.field(), e.path(), said(e, f.field()), f.value()));
        TargetEntry now = change(e, f.field(), f.value());
        if (now == null) {
            rows.remove(at);
        } else {
            rows.set(at, now);
        }
        return t.with(rows, kept, edits);
    }

    private static String said(TargetEntry e, String field) {
        return switch (field) {
            case "method", "row", "both" -> e.methodLabel();
            case "stt" -> e.sttText();
            default -> e.path();
        };
    }

    /** Null = the row is taken out. */
    private static TargetEntry change(TargetEntry e, String field, String value) {
        return switch (field) {
            case "method" -> e.withMethods(PathMatch.methods(value));
            case "stt" -> e.withStt(value.matches("\\d{1,9}") ? (Object) Long.parseLong(value) : value);
            case "path" -> e.withPath(value);
            case "both" -> e.withMethods(PathMatch.methods(value.substring(0, value.indexOf(' ')))).withPath(value.substring(value.indexOf(' ') + 1));
            default -> null;
        };
    }

    /** The file was loaded again: what was answered before holds for the rows that still say the same. */
    static List<TargetEntry> again(List<TargetEntry> rows, List<TargetList.Edit> edits, List<TargetList.Edit> used) {
        List<TargetEntry> out = new ArrayList<>(rows);
        Set<Integer> gone = new HashSet<>();
        for (TargetList.Edit x : edits) {
            int at = -1;
            for (int i = 0; i < out.size(); i++) {
                TargetEntry e = out.get(i);
                if (!gone.contains(i) && e.path().equals(x.path()) && said(e, x.field()).equals(x.was()) && (at < 0 || e.rowNo() == x.row())) {
                    at = i;
                }
            }
            if (at < 0) {
                continue;
            }
            TargetEntry now = change(out.get(at), x.field(), x.now());
            if (now == null) {
                gone.add(at);
            } else {
                out.set(at, now);
            }
            used.add(x);
        }
        List<TargetEntry> left = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            if (!gone.contains(i)) {
                left.add(out.get(i));
            }
        }
        return left;
    }
}
