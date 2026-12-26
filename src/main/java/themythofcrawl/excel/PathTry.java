package themythofcrawl.excel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import themythofcrawl.core.ConfigWords;
import themythofcrawl.core.PatternTry;
import themythofcrawl.core.Text;
import themythofcrawl.excel.PlaceholderCatalog.PlaceholderDef;

/** V_16.21: tries a path of the list out: one part of it changed, a real path that fits, what a changing part takes, whether a Regex can be used. */
public final class PathTry {
    /** Values as they stand in real paths. */
    public static final List<String> EXAMPLES = List.of("48291", "x9k2m8p1", "sess_9f8e7d6c5b4a", "550e8400-e29b-41d4-a716-446655440000", "demo-item-01", "ORD-2024", "2026-12-26", "new", "vi");

    /** What a Regex is tried on: long, of one kind, and wrong at the very end. One that goes round in circles would hold up the Proxy. */
    private static final List<String> HARD = List.of("a".repeat(60) + "!", "1".repeat(60) + "!", "aA1-_".repeat(12) + "!", "a.".repeat(30) + "!", "a ".repeat(30) + "!", "-".repeat(60) + "!");

    private PathTry() {
    }

    /** {@code raw} with part number {@code i} (as {@link PathMatch#segments} counts them) replaced; host, query and the rest stay as they are. */
    public static String replaced(String raw, int i, String with) {
        String s = Text.nz(raw).trim(), low = s.toLowerCase(Locale.ROOT);
        int from = 0;
        if (low.startsWith("http://") || low.startsWith("https://")) {
            from = s.indexOf('/', s.indexOf("://") + 3);
            if (from < 0) {
                return s;
            }
        }
        int to = s.length();
        for (char c : new char[] {'?', '#'}) {
            int at = s.indexOf(c, from);
            to = at >= 0 && at < to ? at : to;
        }
        int n = 0;
        for (int a = from; a < to;) {
            int b = s.indexOf('/', a);
            b = b < 0 || b > to ? to : b;
            String part = s.substring(a, b).trim();
            int semi = part.indexOf(';');
            if (!(semi < 0 ? part : part.substring(0, semi)).isEmpty() && n++ == i) {
                return s.substring(0, a) + with + s.substring(b);
            }
            a = b + 1;
        }
        return s;
    }

    /** The names of the changing parts in one part of a path. */
    public static List<String> names(String part) {
        List<String> out = new ArrayList<>();
        Matcher m = PathMatch.PLACEHOLDER.matcher(part.startsWith(":") ? "{" + part.substring(1) + "}" : part);
        while (m.find()) {
            String n = PlaceholderCatalog.sanitizeName(m.group());
            if (!n.isEmpty()) {
                out.add(n);
            }
        }
        return out;
    }

    /** A real path that fits {@code template}; null when a Regex of one's own takes none of the {@link #EXAMPLES}. */
    public static String sample(String template, PlaceholderCatalog c) {
        List<String> out = new ArrayList<>();
        for (String seg : PathMatch.segments(template)) {
            if (seg.startsWith(":") && seg.length() > 1) {
                seg = "{" + seg.substring(1) + "}";
            }
            Matcher m = PathMatch.PLACEHOLDER.matcher(seg);
            StringBuilder b = new StringBuilder();
            int at = 0;
            while (m.find()) {
                String v = value(c.byName(PlaceholderCatalog.sanitizeName(m.group())));
                if (v == null) {
                    return null;
                }
                b.append(seg, at, m.start()).append(v);
                at = m.end();
            }
            out.add(b.append(seg.substring(at)).toString());
        }
        return "/" + String.join("/", out);
    }

    private static String value(PlaceholderDef d) {
        if (d == null) {
            return "x9k2m8p1";
        }
        String likely = switch (d.kind()) {
            case RANDOM_TOKEN -> "sess_9f8e7d6c5b4a";
            case ALPHANUMERIC -> "demo-item-01";
            case NUMERIC, ID_LIKE -> "48291";
            case UUID -> "550e8400-e29b-41d4-a716-446655440000";
            case ANY_SEGMENT, CUSTOM_REGEX -> "x9k2m8p1";
        };
        return d.fits(likely) ? likely : EXAMPLES.stream().filter(d::fits).findFirst().orElse(null);
    }

    /** Why {@code real} does not fit {@code template}: the first thing that is different. */
    public static String why(String template, String real, boolean longer, boolean ids, PlaceholderCatalog c) {
        List<String> t = PathMatch.segments(template), r = PathMatch.segments(real);
        int more = r.size() - t.size();
        if (more < 0 || more > 0 && !longer) {
            return "Path thật có " + r.size() + " đoạn, mẫu có " + t.size() + " đoạn";
        }
        for (int i = 0; i < t.size(); i++) {
            String is = r.get(more + i), want = t.get(i);
            if (!Pattern.compile("^" + PathMatch.segment(want, ids, c).regex() + "$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(is).matches()) {
                PlaceholderDef d = c.byName(PlaceholderCatalog.sanitizeName(want));
                boolean whole = want.startsWith(":") || PathMatch.PLACEHOLDER.matcher(want).matches();
                return "Đoạn " + (more + i + 1) + " là " + Text.cut(is, 40) + ", mẫu cần " + Text.cut(want, 40) + (whole && d != null ? " (" + low(d.kind().label) + ")" : "");
            }
        }
        return "Hai bên khác nhau";
    }

    private static String low(String s) {
        return s.startsWith("UUID") ? s : s.substring(0, 1).toLowerCase(Locale.ROOT) + s.substring(1);
    }

    /** Null = this Regex can be used, else why not, as the end of "Regex này ...". */
    public static String wrong(String regex) {
        String s = Text.nz(regex).trim();
        if (s.isEmpty()) {
            return "còn trống";
        }
        String why = ConfigWords.wrongPattern(s);
        return why != null ? why : PatternTry.on("(?iu)^(?:" + s + ")$", HARD, 300).slow() ? "chạy quá lâu với giá trị dài, thường do dấu \"+\" hoặc \"*\" lồng nhau" : null;
    }
}
