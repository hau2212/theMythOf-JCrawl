package themythofcrawl.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** V_16.15 (M): finding a branch by a few words of its path: no accents needed, any order, a slip of one letter forgiven. */
public final class BranchSearch {
    /** A branch that was found. {@code near}: not every word is in it. {@code marks}: [from, to) in the path, in order. */
    public record Hit(String path, boolean near, int rank, List<int[]> marks) {
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Pattern NAMED = Pattern.compile("^\\s*[^\"“”]*[\"“](.+)[\"”]\\s*$");

    private BranchSearch() {
    }

    /** Text without case and accents, and where each of its letters stood in the original. */
    private record Plain(String text, int[] at) {
        static Plain of(String s) {
            StringBuilder sb = new StringBuilder();
            int[] at = new int[s.length() * 3 + 1];
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                String n = c < 128 ? String.valueOf(c) : parts(c);
                for (int k = 0; k < n.length() && sb.length() < at.length - 1; k++) {
                    char x = Character.toLowerCase(n.charAt(k));
                    if (Character.getType(x) == Character.NON_SPACING_MARK) {
                        continue;
                    }
                    at[sb.length()] = i;
                    sb.append(x == 'đ' ? 'd' : x);
                }
            }
            at[sb.length()] = s.length();
            return new Plain(sb.toString(), at);
        }

        /** The end of the letter before {@code i}, with the marks written after it. */
        int[] range(int from, int to, String original) {
            int end = at[to - 1] + 1;
            while (end < original.length() && Character.getType(original.charAt(end)) == Character.NON_SPACING_MARK) {
                end++;
            }
            return new int[] {at[from], end};
        }
    }

    private static final String[] PARTS = new String[0x2000];

    /** The letter and its marks; asked for every letter of every branch at every key typed. */
    private static String parts(char c) {
        String p = c < PARTS.length ? PARTS[c] : null;
        if (p == null) {
            p = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
            if (c < PARTS.length) {
                PARTS[c] = p;
            }
        }
        return p;
    }

    public static String fold(String s) {
        return Plain.of(s == null ? "" : s).text();
    }

    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = WORD.matcher(fold(s));
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    /** Best first; those that have every word before those that only come near. */
    public static List<Hit> find(String query, Collection<String> paths) {
        List<String> words = words(query);
        List<Hit> out = new ArrayList<>();
        if (words.isEmpty()) {
            return out;
        }
        for (String p : paths) {
            Hit h = match(words, p);
            if (h != null) {
                out.add(h);
            }
        }
        out.sort(Comparator.comparing(Hit::near).thenComparingInt(Hit::rank).thenComparingInt(h -> h.path().length())
                .thenComparing(h -> Hierarchy.key(h.path())));
        return out;
    }

    private static Hit match(List<String> words, String path) {
        Plain p = Plain.of(path);
        String t = p.text();
        int leafAt = t.length() - fold(Hierarchy.leaf(path)).length();
        int found = 0;
        int slips = 0;
        int inLeaf = 0;
        int rank = 0;
        List<int[]> marks = new ArrayList<>();
        for (String w : words) {
            int[] best = place(t, w, leafAt);
            if (best == null) {
                best = slip(t, w, leafAt);
                if (best == null) {
                    continue;
                }
                slips++;
                rank += 40;
            }
            found++;
            if (best[0] >= leafAt) {
                inLeaf++;
            } else {
                rank += 10;
            }
            boolean atStart = best[0] == 0 || !Character.isLetterOrDigit(t.charAt(best[0] - 1));
            rank += atStart ? 0 : 5;
            for (int i = t.indexOf(w); i >= 0; i = t.indexOf(w, i + w.length())) {
                if (w.length() < 3 && atStart && i > 0 && Character.isLetterOrDigit(t.charAt(i - 1))) {
                    continue;                       // "a" is not marked inside every other word
                }
                marks.add(p.range(i, i + w.length(), path));
            }
            if (t.indexOf(w) < 0) {
                marks.add(p.range(best[0], best[1], path));
            }
        }
        boolean whole = found == words.size() && slips == 0;
        if (!whole && (inLeaf == 0 || found * 3 < words.size())) {
            return null;
        }
        String asked = String.join(" ", words);
        if (String.join(" ", words(Hierarchy.leaf(path))).contains(asked)) {
            rank -= 20;
        } else if (String.join(" ", words(path)).contains(asked)) {
            rank -= 8;
        }
        rank += (words.size() - found) * 100;
        return new Hit(path, !whole, rank, merge(marks));
    }

    /** Where {@code w} is: in the last name first, at the start of a word first. */
    private static int[] place(String t, String w, int leafAt) {
        int[] best = null;
        int bestCost = Integer.MAX_VALUE;
        for (int i = t.indexOf(w); i >= 0; i = t.indexOf(w, i + 1)) {
            boolean start = i == 0 || !Character.isLetterOrDigit(t.charAt(i - 1));
            int cost = (i >= leafAt ? 0 : 2) + (start ? 0 : 1);
            if (cost < bestCost) {
                bestCost = cost;
                best = new int[] {i, i + w.length()};
            }
        }
        return best;
    }

    /** A word of four letters or more that differs from {@code w} by one slip. */
    private static int[] slip(String t, String w, int leafAt) {
        if (w.length() < 4) {
            return null;
        }
        int[] best = null;
        Matcher m = WORD.matcher(t);
        while (m.find()) {
            if (Math.abs(m.group().length() - w.length()) <= 1 && distance(m.group(), w, 1) <= 1 && (best == null || m.start() >= leafAt)) {
                best = new int[] {m.start(), m.end()};
            }
        }
        return best;
    }

    private static List<int[]> merge(List<int[]> in) {
        in.sort(Comparator.comparingInt(r -> r[0]));
        List<int[]> out = new ArrayList<>();
        for (int[] r : in) {
            int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && r[0] <= last[1]) {
                last[1] = Math.max(last[1], r[1]);
            } else {
                out.add(r.clone());
            }
        }
        return out;
    }

    /** Letters to insert, delete, replace or swap to get from one to the other; more than {@code max} is only "more". */
    static int distance(String a, String b, int max) {
        if (Math.abs(a.length() - b.length()) > max) {
            return max + 1;
        }
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            int low = Integer.MAX_VALUE;
            for (int j = 0; j <= b.length(); j++) {
                if (i == 0 || j == 0) {
                    d[i][j] = i + j;
                } else {
                    int same = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                    d[i][j] = Math.min(Math.min(d[i - 1][j], d[i][j - 1]) + 1, d[i - 1][j - 1] + same);
                    if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                        d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                    }
                }
                low = Math.min(low, d[i][j]);
            }
            if (low > max) {
                return max + 1;
            }
        }
        return d[a.length()][b.length()];
    }

    /** What is between the quotes of {@code button "Tìm kiếm"}, or the whole name: the part a person remembers. */
    static String said(String name) {
        Matcher m = NAMED.matcher(name);
        return String.join(" ", words(m.matches() ? m.group(1) : name));
    }

    /**
     * Branches that are probably what was meant by the new {@code path}: next to it (or, when {@code path} is only a name, anywhere)
     * with the same name but for accents, case, quotes, the kind before the name, or a slip.
     */
    public static List<String> alike(String path, Collection<String> paths) {
        String leaf = said(Hierarchy.leaf(path));
        String full = fold(Hierarchy.leaf(path)).toLowerCase(Locale.ROOT);
        boolean only = Hierarchy.depth(path) <= 1;
        if (leaf.isEmpty()) {
            return List.of();
        }
        int max = leaf.length() >= 9 ? 2 : leaf.length() >= 4 ? 1 : 0;
        record Near(String path, int d) {
        }
        List<Near> out = new ArrayList<>();
        for (String p : paths) {
            if (Hierarchy.same(p, path) || !only && !Hierarchy.same(Hierarchy.parent(p), Hierarchy.parent(path))) {
                continue;
            }
            String other = said(Hierarchy.leaf(p));
            int d = distance(leaf, other, max);
            if (d <= max && !digitsDiffer(leaf, other)) {
                out.add(new Near(p, d * 2 + (full.equals(fold(Hierarchy.leaf(p))) ? 0 : 1)));
            }
        }
        out.sort(Comparator.comparingInt(Near::d).thenComparing(n -> Hierarchy.key(n.path())));
        return out.stream().map(Near::path).toList();
    }

    /** "Bước 1" and "Bước 2" are two things, however alike they look. */
    private static boolean digitsDiffer(String a, String b) {
        return !a.replaceAll("\\D+", " ").trim().equals(b.replaceAll("\\D+", " ").trim());
    }
}
