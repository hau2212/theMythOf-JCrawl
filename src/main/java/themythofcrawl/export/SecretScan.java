package themythofcrawl.export;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import themythofcrawl.core.Text;

/**
 * V_16.18: things in the words of a file that nobody outside should get: tokens, cookies, passwords, private keys, email addresses, addresses of the
 * inner network. It reads words only, not what a picture shows.
 */
public final class SecretScan {
    public enum Kind {
        KEY("Khóa riêng"), TOKEN("Token"), COOKIE("Cookie"), PASSWORD("Mật khẩu"), EMAIL("Email"), INNER("Địa chỉ mạng nội bộ");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /**
     * @param masked enough to know which one it is
     * @param mark   the same for the same value, does not say the value
     */
    public record Hit(Kind kind, String masked, String mark, int from, int to) {
    }

    private record Rule(Kind kind, Pattern of, int group) {
    }

    private static final String END = "[^\\s\"'<>;,&|)\\]}]";
    private static final List<Rule> RULES = List.of(
            new Rule(Kind.KEY, Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----[A-Za-z0-9+/=\\s]*(-----END [A-Z ]*PRIVATE KEY-----)?"), 0),
            new Rule(Kind.TOKEN, Pattern.compile("eyJ[A-Za-z0-9_-]{5,4000}+\\.[A-Za-z0-9_-]{5,}+(\\.[A-Za-z0-9_-]*+)?"), 0),
            new Rule(Kind.TOKEN, Pattern.compile("(?i)\\b(?:bearer|basic|negotiate)\\s+([A-Za-z0-9._~+/=-]{8,})"), 1),
            new Rule(Kind.TOKEN, Pattern.compile("\\b(?:AKIA|ASIA)[A-Z0-9]{16}\\b|\\bgh[pousr]_[A-Za-z0-9]{30,}|\\bgithub_pat_[A-Za-z0-9_]{30,}|\\bglpat-[A-Za-z0-9_-]{16,}|\\bxox[abprs]-[A-Za-z0-9-]{10,}"
                    + "|\\bAIza[A-Za-z0-9_-]{30,}|\\bya29\\.[A-Za-z0-9_-]{20,}|\\b[sr]k_(?:live|test)_[A-Za-z0-9]{16,}"), 0),
            new Rule(Kind.COOKIE, Pattern.compile("(?i)\\b(?:set-)?cookie\\s*:\\s*([^\\r\\n]{4,})"), 1),
            new Rule(Kind.COOKIE, Pattern.compile("(?i)\\b(?:jsessionid|phpsessid|asp\\.net_sessionid|connect\\.sid|laravel_session|sessionid|session_id|session|sid|csrftoken|xsrf-token)\\s*=\\s*(" + END + "{6,})"), 1),
            new Rule(Kind.TOKEN, Pattern.compile("(?i)[\"']?\\b(?:authorization|x-api-key|api[-_ ]?key|apikey|x-auth-token|x-csrf-token|access[-_]?token|refresh[-_]?token|id[-_]?token|auth[-_]?token|token"
                    + "|client[-_]?secret|secret)\\b[\"']?\\s*[:=]\\s*[\"']?(?!(?:bearer|basic)\\b)(" + END + "{6,})"), 1),
            new Rule(Kind.PASSWORD, Pattern.compile("(?i)[\"']?\\b(?:password|passwd|pwd|passcode|pass|mật khẩu|mat khau|mk)\\b[\"']?\\s*[:=]\\s*[\"']?(" + END + "{3,})", Pattern.UNICODE_CHARACTER_CLASS), 1),
            new Rule(Kind.EMAIL, Pattern.compile("(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]{1,64}+@[A-Za-z0-9-]{1,63}(?:\\.[A-Za-z0-9-]{1,63}){0,6}\\.[A-Za-z]{2,24}"), 0),
            new Rule(Kind.INNER, Pattern.compile("(?<![\\d.])(?:10(?:\\.(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}|(?:192\\.168|169\\.254|127\\.0)(?:\\.(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){2}"
                    + "|172\\.(?:1[6-9]|2\\d|3[01])(?:\\.(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){2})(?::\\d{2,5})?(?![\\d.]*\\d)"), 0),
            new Rule(Kind.INNER, Pattern.compile("(?i)\\b(?:localhost|[a-z0-9][a-z0-9-]{0,62}(?:\\.[a-z0-9-]{1,63}){0,6}\\.(?:local|internal|intranet|corp|lan))\\b(?::\\d{2,5})?"), 0));
    /** Long, without a word in it, of letters and digits: nobody types that. A UUID is the code of a thing and not meant. */
    private static final Pattern LONG = Pattern.compile("(?<![A-Za-z0-9_+/=-])[A-Za-z0-9_+/-]{32,}={0,2}(?![A-Za-z0-9_+/=-])");
    private static final Pattern UUID = Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"), HEX = Pattern.compile("(?i)(?=.*[0-9])(?=.*[a-f])[0-9a-f]+");
    /** What stands there instead of a real one. */
    private static final Pattern STANDS_FOR = Pattern.compile("(?i)[\\[{<(]?(?:đã che|da che|redacted|masked|hidden|xxx+|\\*{3,}|\\.{3,}|null|none|true|false|undefined|string|token|value)(?![A-Za-z0-9])");

    private SecretScan() {
    }

    /** From left to right, none inside another. */
    public static List<Hit> of(String text) {
        String s = Text.nz(text);
        if (s.length() < 4) {
            return List.of();
        }
        List<Hit> out = new ArrayList<>();
        for (Rule r : RULES) {
            Matcher m = r.of.matcher(s);
            while (m.find()) {
                add(out, r.kind, s, m.start(r.group), m.end(r.group));
            }
        }
        Matcher m = LONG.matcher(s);
        while (m.find()) {
            if (random(m.group(), m.start() > 0 && s.charAt(m.start() - 1) == '.')) {
                add(out, Kind.TOKEN, s, m.start(), m.end());
            }
        }
        out.sort(java.util.Comparator.comparingInt(Hit::from));
        return out;
    }

    private static void add(List<Hit> out, Kind k, String s, int from, int to) {
        String v = s.substring(from, to);
        if (STANDS_FOR.matcher(s.substring(from, Math.min(s.length(), to + 12))).lookingAt() || out.stream().anyMatch(h -> from < h.to && h.from < to)) {
            return;
        }
        out.add(new Hit(k, masked(k, v), mark(k, v), from, to));
    }

    /**
     * A path has names and codes of things in it, those are no secrets; a code that stands alone may be one.
     *
     * @param rest what is before it belongs to it ("example.com/api/...")
     */
    private static boolean random(String v, boolean rest) {
        String[] parts = v.split("/", -1);
        if (parts.length == 1 && !rest) {
            return HEX.matcher(v).matches() || mixed(v);
        }
        if ((v.indexOf('+') >= 0 || v.endsWith("=")) && !v.startsWith("/") && mixed(v)) {
            return true;
        }
        for (String p : parts) {
            if (p.length() >= 24 && !HEX.matcher(p).matches() && mixed(p)) {
                return true;
            }
        }
        return false;
    }

    /** Letters and digits all over the place; words and numbers joined with dashes are not. */
    private static boolean mixed(String v) {
        int digits = 0, letters = 0, changes = 0;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            digits += Character.isDigit(c) ? 1 : 0;
            letters += Character.isLetter(c) ? 1 : 0;
            changes += i > 0 && kind(c) != kind(v.charAt(i - 1)) && kind(c) != 3 && kind(v.charAt(i - 1)) != 3 ? 1 : 0;
        }
        return !UUID.matcher(v).matches() && digits >= 3 && letters >= 8 && changes * 4 >= v.length();
    }

    private static int kind(char c) {
        return Character.isDigit(c) ? 0 : Character.isUpperCase(c) ? 1 : Character.isLowerCase(c) ? 2 : 3;
    }

    private static String masked(Kind k, String v) {
        String one = v.replaceAll("\\s+", " ");
        if (k == Kind.INNER) {
            return one;
        }
        int at = one.indexOf('@');
        if (k == Kind.EMAIL && at > 0) {
            return one.charAt(0) + "***" + one.substring(at);
        }
        return one.length() < 10 ? "***" : one.substring(0, 4) + "..." + " (" + one.length() + " ký tự)";
    }

    private static String mark(Kind k, String v) {
        try {
            return k.name() + ":" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(v.getBytes(StandardCharsets.UTF_8)), 0, 10);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The words with each of these covered. */
    public static String covered(String text, Labels l) {
        StringBuilder x = new StringBuilder(Text.nz(text));
        List<Hit> hits = of(text);
        for (int i = hits.size() - 1; i >= 0; i--) {
            x.replace(hits.get(i).from, hits.get(i).to, l.t("covered"));
        }
        return x.toString();
    }
}
