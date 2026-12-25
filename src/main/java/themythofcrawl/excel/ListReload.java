package themythofcrawl.excel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * V_16.17: the standard list is loaded again. A row stays the row it was, whatever its line in the file is now, so that its status set by
 * hand, its note and its counters stay with the same API. What was put right in JCrawl is put right again.
 */
public final class ListReload {
    /** A row that says something else now. {@code what}: "path", "method", "STT", "vị trí", several with ", ". */
    public record Changed(TargetEntry was, TargetEntry now, String what) {
    }

    /**
     * @param list    what to use: the rows of the new file, known by the numbers they had
     * @param again   how many rows were put right again as before
     */
    public record Result(TargetList list, List<TargetEntry> added, List<TargetEntry> removed, List<Changed> changed, int again) {
        public boolean same() {
            return added.isEmpty() && removed.isEmpty() && changed.isEmpty();
        }
    }

    private ListReload() {
    }

    public static Result of(TargetList was, TargetList now) {
        if (was == null) {
            return new Result(now, List.copyOf(now.entries()), List.of(), List.of(), 0);
        }
        List<TargetList.Edit> used = new ArrayList<>();
        List<TargetEntry> rows = ListCheck.again(now.entries(), was.edits(), used);
        TargetEntry[] of = new TargetEntry[rows.size()];
        Set<TargetEntry> left = new java.util.LinkedHashSet<>(was.entries());
        // the surest first: written the same, then the same API, then the same number and method, then the same path
        pair(rows, of, left, e -> e.methodLabel() + " " + e.path() + "|" + e.sttText());
        pair(rows, of, left, e -> e.methodLabel() + " " + e.path());                         // "/#a" and "/#b" are one address and two rows
        pair(rows, of, left, e -> api(e) + "|" + e.sttText());
        pair(rows, of, left, ListReload::api);
        pair(rows, of, left, e -> e.sttText().isBlank() ? null : e.methodLabel() + "|" + e.sttText() + "|" + e.segments().size());
        pair(rows, of, left, e -> e.host() + "|" + e.norm().toLowerCase(Locale.ROOT));
        List<TargetEntry> out = new ArrayList<>(), added = new ArrayList<>();
        List<Changed> changed = new ArrayList<>();
        int next = was.nextRow();
        for (int i = 0; i < rows.size(); i++) {
            TargetEntry e = rows.get(i);
            if (of[i] == null) {
                e = e.knownBy(next++);
                added.add(e);
            } else {
                e = e.knownBy(of[i].rowNo());
                String what = what(of[i], e, now.auto().contains(e.line()));
                if (!what.isEmpty()) {
                    changed.add(new Changed(of[i], e, what));
                }
            }
            out.add(e);
        }
        return new Result(now.after(was, out, was.kept(), used), added, List.copyOf(left), changed, used.size());
    }

    /**
     * V_16.20: another list: a row that stood in one of those of before is known by the number it had there, every other one by a number that was
     * never used.
     *
     * @param before the last one first
     * @param free   the first number that was never used, 1 = there was no list yet: then the numbers stay as they are in the file
     */
    public static TargetList numbered(TargetList now, List<TargetList> before, int free) {
        if (free <= 1) {
            return now;
        }
        TargetEntry[] of = new TargetEntry[now.entries().size()];
        Set<Integer> used = new HashSet<>();
        String sign = "";
        for (TargetList was : before) {
            TargetEntry[] had = of.clone();
            Set<TargetEntry> left = new java.util.LinkedHashSet<>(was.entries());
            left.removeIf(e -> used.contains(e.rowNo()));
            pair(now.entries(), of, left, e -> e.methodLabel() + " " + e.path() + "|" + e.sttText());
            pair(now.entries(), of, left, e -> e.methodLabel() + " " + e.path());
            pair(now.entries(), of, left, ListReload::api);
            for (int i = 0; i < of.length; i++) {
                if (of[i] != had[i]) {
                    used.add(of[i].rowNo());
                    sign = sign.isEmpty() ? was.signature() : sign;
                }
            }
        }
        List<TargetEntry> out = new ArrayList<>();
        Map<Integer, Integer> to = new HashMap<>();
        int next = free;
        for (int i = 0; i < of.length; i++) {
            TargetEntry e = now.entries().get(i);
            int no = of[i] != null ? of[i].rowNo() : next++;
            to.put(e.rowNo(), no);
            out.add(e.knownBy(no));
        }
        return now.numbered(out, to, next, sign.isEmpty() ? now.signature() + "#" + free : sign);
    }

    private static String api(TargetEntry e) {
        StringBuilder sb = new StringBuilder(e.methodLabel()).append(' ').append(e.host()).append(e.norm().toLowerCase(Locale.ROOT));
        e.query().forEach(q -> sb.append('&').append(q[0]).append('=').append(q[1]));
        return sb.toString();
    }

    /** Only one to one: several rows with one key are paired in the order of the file. */
    private static void pair(List<TargetEntry> rows, TargetEntry[] of, Set<TargetEntry> left, Function<TargetEntry, String> key) {
        Map<String, Deque<TargetEntry>> by = new HashMap<>();
        for (TargetEntry e : left) {
            String k = key.apply(e);
            if (k != null) {
                by.computeIfAbsent(k, x -> new ArrayDeque<>()).add(e);
            }
        }
        for (int i = 0; i < of.length; i++) {
            Deque<TargetEntry> d = of[i] == null ? by.get(key.apply(rows.get(i))) : null;
            if (d != null && !d.isEmpty()) {
                of[i] = d.poll();
                left.remove(of[i]);
            }
        }
    }

    private static String what(TargetEntry a, TargetEntry b, boolean auto) {
        List<String> l = new ArrayList<>();
        if (!a.path().equals(b.path())) {
            l.add("path");
        }
        if (!new HashSet<>(a.methods()).equals(new HashSet<>(b.methods())) || !a.wrongMethod().equals(b.wrongMethod())) {
            l.add("method");
        }
        if (!auto && !a.sttText().equals(b.sttText())) {
            l.add("STT");
        }
        if (!a.position().equals(b.position())) {
            l.add("vị trí");
        }
        return String.join(", ", l);
    }
}
