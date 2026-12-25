package themythofcrawl.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.RuleMode;

/**
 * V_16.21: what somebody pastes to log a role in: a token, "Authorization: Bearer ...", header lines, a whole request, "Copy as cURL" of the
 * browser, a cookie line, the JSON a login answered. Pure; nothing of it is ever kept or logged here.
 */
public final class LoginPaste {
    /** One thing found. {@code login} = it is what logs in, not only something else the request carried. */
    public record Item(HeaderRule rule, boolean login) {
    }

    /** {@code what}: in words what was pasted; empty = nothing was recognized. */
    public record Read(String what, List<Item> items) {
        public static final Read NOTHING = new Read("", List.of());

        public List<HeaderRule> login() {
            return items.stream().filter(Item::login).map(Item::rule).toList();
        }

        public boolean cookies() {
            return items.stream().anyMatch(i -> i.rule().mode().cookie());
        }
    }

    private static final Pattern REQUEST = Pattern.compile("^[A-Z]{3,10} \\S+ HTTP/[0-9.]+\\s*$");
    private static final Pattern HEADER = Pattern.compile("^:?([A-Za-z0-9!#$%&'*+.^_`|~-]+):\\s?(.*)$");
    private static final Pattern TOKEN = Pattern.compile("^[A-Za-z0-9._~+/=-]{16,}$");
    private static final Pattern PIECE = Pattern.compile("^[A-Za-z0-9._~+/=-]+$");
    private static final Pattern NAME = Pattern.compile("^:?([A-Za-z0-9_-]+):?$");
    /** In the answer of a login: the first of these names that is there. */
    private static final List<Pattern> JSON_TOKENS = java.util.stream.Stream.of("access_?token", "auth_?token", "token", "jwt", "bearer(?:_?token)?", "session_?token", "id_?token")
            .map(n -> Pattern.compile("\"" + n + "\"\\s*:\\s*\"([^\"\\\\\\s]{12,}|Bearer [^\"\\\\\\s]{12,})\"", Pattern.CASE_INSENSITIVE)).toList();
    /** What a browser or the network adds by itself: no use in a role. */
    private static final List<String> NOISE = List.of("host", "connection", "content-length", "content-type", "user-agent", "accept", "accept-encoding",
            "accept-language", "cache-control", "pragma", "origin", "referer", "upgrade-insecure-requests", "priority", "te", "dnt", "if-none-match",
            "if-modified-since", "transfer-encoding", "method", "path", "scheme", "authority", "purpose", "range");

    private LoginPaste() {
    }

    public static Read read(String pasted) {
        String s = Text.nz(pasted).replace("\uFEFF", "").replace("\u200B", "").strip();
        if (s.isEmpty()) {
            return Read.NOTHING;
        }
        if (s.regionMatches(true, 0, "curl ", 0, 5) || s.regionMatches(true, 0, "curl.exe ", 0, 9)) {
            return headers("Lệnh cURL", curl(s));
        }
        String[] lines = s.split("\\R");
        if (REQUEST.matcher(lines[0].strip()).matches()) {
            List<String[]> h = new ArrayList<>();
            for (int i = 1; i < lines.length && !lines[i].isBlank(); i++) {
                add(h, lines[i]);
            }
            return headers("Request", h);
        }
        if (s.startsWith("fetch(") || s.contains("Invoke-WebRequest") || s.startsWith("{") && s.contains("\"headers\"")) {
            Read code = headers("Lệnh gửi request", code(s));
            if (!code.items.isEmpty()) {
                return code;
            }
        }
        if (s.startsWith("{") || s.startsWith("[") || s.startsWith("HTTP/")) {
            List<String[]> set = new ArrayList<>();
            for (int i = 0; i < lines.length && !lines[i].isBlank(); i++) {
                String c = lines[i].regionMatches(true, 0, "Set-Cookie:", 0, 11) ? lines[i].substring(11).split(";", 2)[0].strip() : "";
                if (c.indexOf('=') > 0 && !c.endsWith("=") && !c.endsWith("=\"\"") && !c.endsWith("=deleted")) {       // an empty one takes a cookie away
                    set.add(new String[] {"Cookie", c});
                }
            }
            Read jar = headers("Câu trả lời đăng nhập", set);
            for (Pattern p : JSON_TOKENS) {
                Matcher json = p.matcher(s);
                if (json.find()) {
                    List<Item> both = new ArrayList<>(bearer("", json.group(1)).items);
                    both.addAll(jar.items);
                    return new Read("Câu trả lời đăng nhập", both);
                }
            }
            return jar;
        }
        if (s.regionMatches(true, 0, "Bearer ", 0, 7) && s.length() > 8 && lines.length == 1) {
            return bearer("Token", s.substring(7).strip());
        }
        if (s.regionMatches(true, 0, "Basic ", 0, 6) && lines.length == 1) {
            return new Read("Mật khẩu (Basic)", List.of(new Item(HeaderRule.of("Authorization", s, null), true)));
        }
        List<String[]> h = new ArrayList<>();
        boolean all = true;
        for (String l : lines) {
            if (l.isBlank() || add(h, l)) {
                continue;
            }
            if (!h.isEmpty() && LoginLook.login(h.get(h.size() - 1)[0]) && PIECE.matcher(l.strip()).matches()) {
                h.get(h.size() - 1)[1] += l.strip();                     // a long value a terminal has broken into lines
            } else {
                all = false;
            }
        }
        List<String[]> below = below(lines);
        if (!below.isEmpty()) {
            return headers("Header", below);
        }
        if (all && !h.isEmpty()) {
            return headers("Header", h);
        }
        String one = lines.length == 1 ? unquoted(s) : String.join("", lines).replaceAll("\\s+", "");     // a token a terminal has broken into lines
        if (Jwt.is(one) || lines.length == 1 && TOKEN.matcher(one).matches() && one.replaceAll("=+$", "").indexOf('=') < 0) {
            return bearer("Token", one);
        }
        if (onlyCookies(String.join(";", lines))) {
            return headers("Cookie", List.<String[]>of(new String[] {"Cookie", String.join(";", lines)}));
        }
        return Read.NOTHING;
    }

    /** As the browser gives them when several are picked with the mouse: a line with the name, below it the value. */
    private static List<String[]> below(String[] lines) {
        List<String> l = java.util.Arrays.stream(lines).map(String::strip).filter(x -> !x.isEmpty()).toList();
        List<String[]> out = new ArrayList<>();
        if (l.size() < 2 || l.size() % 2 != 0) {
            return out;
        }
        boolean login = false;
        for (int i = 0; i < l.size(); i += 2) {
            Matcher m = NAME.matcher(l.get(i));
            if (!m.matches()) {
                return List.of();
            }
            login |= LoginLook.login(m.group(1));
            out.add(new String[] {m.group(1), l.get(i + 1)});
        }
        return login ? out : List.of();
    }

    private static boolean onlyCookies(String s) {
        boolean any = false;
        for (String part : s.split(";")) {
            String p = part.strip();
            int eq = p.indexOf('=');
            if (p.isEmpty()) {
                continue;
            }
            if (eq <= 0 || p.substring(0, eq).chars().anyMatch(c -> Character.isWhitespace(c) || ",:{}\"'<>()[]\\/".indexOf(c) >= 0)) {
                return false;
            }
            any = true;
        }
        return any;
    }

    /** "Copy as fetch", "Copy as PowerShell": the words in quotes one after the other, two of them with a colon or an = between are a header. */
    private static List<String[]> code(String s) {
        List<String[]> out = new ArrayList<>();
        char escape = s.contains("Invoke-WebRequest") ? '`' : '\\';
        String name = null;                      // the one before, when only a : or = stands behind it
        String jar = null;                       // the name of a cookie that is being made
        int from = 0;
        for (int i = 0; i < s.length(); i++) {
            char q = s.charAt(i);
            if (q != '"' && q != '\'') {
                continue;
            }
            String gap = s.substring(from, i).strip();
            StringBuilder b = new StringBuilder();
            for (i++; i < s.length() && s.charAt(i) != q; i++) {
                b.append(s.charAt(i) == escape && i + 1 < s.length() ? s.charAt(++i) : s.charAt(i));
            }
            String word = b.toString();
            from = Math.min(s.length(), i + 1);
            if (jar != null && gap.equals(",")) {
                out.add(new String[] {"Cookie", jar + "=" + word});
            } else if (name != null && (gap.equals(":") || gap.equals("="))) {
                if (LoginLook.login(name) || name.indexOf('-') > 0) {
                    out.add(new String[] {name, word});
                }
                word = null;
            }
            jar = gap.endsWith("System.Net.Cookie(") ? word : null;
            name = word;
        }
        return out;
    }

    private static String unquoted(String s) {
        return s.length() > 2 && (s.startsWith("\"") && s.endsWith("\"") || s.startsWith("'") && s.endsWith("'")) ? s.substring(1, s.length() - 1) : s;
    }

    private static Read bearer(String what, String token) {
        String t = HeaderRule.cleanValue(token);
        return new Read(what, List.of(new Item(new HeaderRule("Authorization", t.regionMatches(true, 0, "Bearer ", 0, 7) ? t : "Bearer " + t,
                RuleMode.REPLACE), true)));
    }

    private static boolean add(List<String[]> to, String line) {
        Matcher m = HEADER.matcher(line.strip());
        if (!m.matches() || m.group(2).startsWith("//")) {                   // "https://..." is no header
            return false;
        }
        to.add(new String[] {m.group(1), m.group(2).strip()});
        return true;
    }

    /** The login first, then what else might matter (a tenant, a language), without what the browser adds. */
    private static Read headers(String what, List<String[]> found) {
        Map<String, Item> login = new LinkedHashMap<>(), jar = new LinkedHashMap<>(), rest = new LinkedHashMap<>();
        for (String[] h : found) {
            String low = h[0].toLowerCase(Locale.ROOT);
            HeaderRule r = HeaderRule.of(h[0], h[1], null);
            if (r == null || r.value().isEmpty() || NOISE.contains(low) || low.startsWith("sec-") || low.startsWith("access-control-")) {
                continue;
            }
            if (low.equals("cookie")) {                               // HTTP/2 may send one line per cookie
                cookies(r.value()).forEach((k, v) -> jar.put(k, new Item(new HeaderRule(k, v, RuleMode.COOKIE_SET), !LoginLook.counts(k))));
                continue;
            }
            boolean is = LoginLook.login(h[0]) || low.contains("tenant");
            (is ? login : rest).put(low, new Item(r, is));
        }
        List<Item> out = new ArrayList<>(login.values());
        out.addAll(jar.values());
        out.addAll(rest.values());
        return out.isEmpty() ? Read.NOTHING : new Read(what, out);
    }

    /**
     * What a role is given of the picked ones. {@code only}: the request carries these cookies and no other one, so nothing is left of the
     * account the request was captured with.
     */
    public static List<HeaderRule> rules(List<HeaderRule> picked, boolean only) {
        List<HeaderRule> out = new ArrayList<>(picked.stream().filter(r -> !r.mode().cookie()).toList());
        List<HeaderRule> jar = picked.stream().filter(r -> r.mode().cookie()).toList();
        if (only && !jar.isEmpty()) {
            out.add(new HeaderRule("Cookie", String.join("; ", jar.stream().map(r -> r.name() + "=" + r.value()).toList()), RuleMode.REPLACE));
        } else {
            out.addAll(jar);
        }
        return out;
    }

    /** The rules of a role with new ones in it: each takes the place of the one it replaces, the others are added behind. */
    public static List<HeaderRule> into(List<HeaderRule> had, List<HeaderRule> give) {
        List<HeaderRule> out = new ArrayList<>(had);
        for (HeaderRule g : give) {
            boolean whole = g.name().equalsIgnoreCase("Cookie") && !g.mode().cookie();
            int at = -1;
            for (int i = 0; i < out.size(); i++) {
                HeaderRule r = out.get(i);
                boolean same = r.mode().cookie() == g.mode().cookie() && (g.mode().cookie() ? r.name().equals(g.name()) : r.name().equalsIgnoreCase(g.name()));
                if (same || whole && r.mode().cookie()) {              // single cookies mean nothing any more beside the whole line
                    at = at < 0 ? i : at;
                    out.set(i, null);
                }
            }
            if (at < 0) {
                out.add(g);
            } else {
                out.set(at, g);
                out.removeIf(java.util.Objects::isNull);
            }
        }
        return out;
    }

    /** "a=1; b=2" in order; the last one of a name counts. */
    public static Map<String, String> cookies(String line) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String part : Text.nz(line).split(";")) {
            int eq = part.indexOf('=');
            String k = eq <= 0 ? "" : HeaderRule.cleanName(part.substring(0, eq));
            if (!k.isEmpty()) {
                out.put(k, HeaderRule.cleanValue(part.substring(eq + 1)));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ cURL
    /** The headers and cookies of a command as Chrome, Edge and Firefox copy it, for bash and for cmd. */
    private static List<String[]> curl(String s) {
        List<String[]> out = new ArrayList<>();
        List<String> w = words(s);
        for (int i = 1; i < w.size(); i++) {
            String k = w.get(i), next = i + 1 < w.size() ? w.get(i + 1) : "";
            if (k.equals("-H") || k.equals("--header")) {
                add(out, next);
                i++;
            } else if (k.startsWith("-H") && !k.startsWith("--")) {
                add(out, k.substring(2));
            } else if (k.equals("-b") || k.equals("--cookie")) {
                if (next.contains("=")) {
                    out.add(new String[] {"Cookie", next});
                }
                i++;
            } else if (k.equals("-u") || k.equals("--user")) {
                out.add(new String[] {"Authorization", "Basic " + java.util.Base64.getEncoder().encodeToString(next.getBytes(java.nio.charset.StandardCharsets.UTF_8))});
                i++;
            }
        }
        return out;
    }

    static List<String> words(String s) {
        boolean cmd = s.contains("^\"") || s.contains("^\n") || s.contains("^\r");
        if (cmd) {                                                    // ^ is the escape sign of cmd, also before the end of a line
            s = s.replaceAll("\\^\\r?\\n", " ").replaceAll("\\^(.)", "$1");
        } else {
            s = s.replaceAll("\\\\\\r?\\n", " ");
        }
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean in = false;
        char q = 0;
        boolean ansi = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i), n = i + 1 < s.length() ? s.charAt(i + 1) : 0;
            if (q != 0) {
                if (c == q) {
                    q = 0;
                    ansi = false;
                } else if (c == '\\' && (q == '"' && (n == '"' || n == '\\') || ansi && n != 0)) {
                    i++;
                    b.append(ansi && n == 'n' ? '\n' : ansi && n == 't' ? '\t' : n);
                } else {
                    b.append(c);
                }
            } else if (c == '$' && n == '\'') {
                ansi = true;
                in = true;
                q = '\'';
                i++;
            } else if (c == '"' || c == '\'') {
                q = c;
                in = true;
            } else if (Character.isWhitespace(c)) {
                if (in) {
                    out.add(b.toString());
                    b.setLength(0);
                    in = false;
                }
            } else if (c == '\\' && n != 0) {
                b.append(n);
                in = true;
                i++;
            } else {
                b.append(c);
                in = true;
            }
        }
        if (in) {
            out.add(b.toString());
        }
        return out;
    }
}
