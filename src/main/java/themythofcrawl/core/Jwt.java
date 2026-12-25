package themythofcrawl.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Readable preview (header + payload) of the JWTs found in a text, for the role editor. Read-only. */
public final class Jwt {

    private Jwt() {
    }

    private static String decode(String seg) {
        String s = seg.trim().replace('-', '+').replace('_', '/');
        int pad = s.length() % 4;
        if (pad > 0) {
            s += "=".repeat(4 - pad);
        }
        return new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8);
    }

    private static final Pattern WHOLE = Pattern.compile("eyJ[A-Za-z0-9_\\-]+(\\.[A-Za-z0-9_\\-]*){2,4}");

    /** V_16.21: the text is one token and nothing else. */
    public static boolean is(String text) {
        return WHOLE.matcher(Text.nz(text)).matches();
    }

    private static int run(String s, int from, int step) {
        int i = from;
        while (i >= 0 && i < s.length() && (s.charAt(i) < 128 && Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_' || s.charAt(i) == '-')) {
            i += step;
        }
        return i;
    }

    /** V_16.21: every "eyJ....eyJ....signature" of a text. Each part is looked at once, so a text of any length and any content is quick. */
    static List<String> tokens(String text) {
        String s = Text.nz(text);
        List<String> out = new ArrayList<>();
        int done = 0;
        for (int dot = s.indexOf(".eyJ"); dot >= 0; dot = s.indexOf(".eyJ", Math.max(dot + 1, done))) {
            int from = s.indexOf("eyJ", Math.max(done, run(s, dot - 1, -1) + 1)), second = run(s, dot + 1, 1);
            if (from >= 0 && from + 3 < dot && second > dot + 4 && second < s.length() && s.charAt(second) == '.') {
                done = run(s, second + 1, 1);
                out.add(s.substring(from, done));
            }
        }
        return out;
    }

    /** V_16.21: what the tokens of a text say about their owner, the first one that can be read; empty = none can. */
    public static Map<String, Object> claims(String text) {
        for (String t : tokens(text)) {
            try {
                return Json.parseObject(decode(t.split("\\.")[1]));
            } catch (RuntimeException e) {
                continue;                       // only looks like one
            }
        }
        return Map.of();
    }

    /** V_16.21: when a token of this text ends, the first of them; 0 = they do not say. */
    public static long endsMs(String text) {
        long end = 0;
        for (String t : tokens(text)) {
            long x = timeMs(claims(t).get("exp"));
            end = x > 0 && (end == 0 || x < end) ? x : end;
        }
        return end;
    }

    /** Seconds since 1970 as the standard says, or milliseconds as some servers write; 0 = no time. */
    public static long timeMs(Object v) {
        double d;
        try {
            d = v instanceof Number n ? n.doubleValue() : v instanceof String s ? Double.parseDouble(s.trim()) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
        return !(d > 0) || d > 1e16 ? 0 : (long) (d > 1e11 ? d : d * 1000);
    }

    /** Every token in {@code text}, readable: until when it lasts, what it says, and how it is signed. */
    public static String preview(String text) {
        List<String> blocks = new ArrayList<>();
        List<String> all = tokens(text);
        for (String t : all) {
            String[] parts = t.split("\\.");
            String name = all.size() == 1 ? "" : "Token " + (blocks.size() + 1) + "\n";
            try {
                String pay = decode(parts[1]);
                StringBuilder b = new StringBuilder(name);
                Map<String, Object> o = Map.of();
                try {
                    o = Json.parseObject(pay);
                } catch (RuntimeException e) {
                    // shown as it is
                }
                for (String[] k : new String[][] {{"iat", "Cấp lúc "}, {"nbf", "Dùng được từ "}, {"exp", "Hết hạn "}}) {
                    long ms = timeMs(o.get(k[0]));
                    if (ms > 0) {
                        b.append(k[1]).append(new java.text.SimpleDateFormat("HH:mm:ss 'ngày' dd/MM/yyyy").format(new java.util.Date(ms))).append('\n');
                    }
                }
                blocks.add(b.append("Nội dung:\n").append(pretty(pay)).append("\nCách ký:\n").append(pretty(decode(parts[0]))).toString());
            } catch (RuntimeException e) {
                blocks.add(name + "Không đọc được (" + e.getMessage() + ")");
            }
        }
        return blocks.isEmpty() ? "Vai trò này không có token đọc được." : String.join("\n\n", blocks);
    }

    private static String pretty(String json) {
        try {
            return Json.pretty(Json.parse(json));
        } catch (RuntimeException e) {
            return json;
        }
    }
}
