package themythofcrawl.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import themythofcrawl.model.HeaderRule;

/** V_16.21: what a role logs in with, and how long that still lasts, in a few words. Values are never part of the words. Pure. */
public final class LoginLook {
    /** From here on a session is about to end. */
    private static final long SOON_MS = 10 * 60_000L;
    private static final int KEPT = 4;

    /** SAMPLE: still the made-up value of the starter roles. */
    public enum State { NONE, SAMPLE, UNKNOWN, GOOD, SOON, OVER }

    private static final java.util.regex.Pattern MADE_UP = java.util.regex.Pattern.compile("(?:Bearer )?(?!EXPIRED)[A-Z]+(?:_[A-Z])?_(?:TOKEN|SESSION)");

    /** {@code untilMs} 0 = not known. */
    public record Session(State state, long untilMs, String words) {
    }

    private LoginLook() {
    }

    /** A header that carries a login, by its name. */
    public static boolean login(String header) {
        String n = Text.nz(header).toLowerCase(Locale.ROOT);
        return n.equals("authorization") || n.equals("cookie") || n.equals("proxy-authorization") || n.contains("token") || n.contains("api-key")
                || n.contains("apikey") || n.contains("session") || n.contains("auth");
    }

    /** "Token, X-Tenant-ID", "Cookie JSESSIONID", "Bỏ token và cookie"; empty = nothing is changed. */
    public static String with(List<HeaderRule> rules) {
        Set<String> gives = new LinkedHashSet<>(), takes = new LinkedHashSet<>();
        List<String> cookies = new ArrayList<>();
        boolean noToken = false, noCookie = false;
        for (HeaderRule r : rules) {
            boolean auth = r.name().equalsIgnoreCase("Authorization"), jar = r.name().equalsIgnoreCase("Cookie") && !r.mode().cookie();
            if (r.mode().removes()) {
                noToken |= auth;
                noCookie |= jar;
                if (!auth && !jar) {
                    takes.add((r.mode().cookie() ? "cookie " : "") + r.name());
                }
            } else if (r.mode().cookie()) {
                cookies.add(r.name());
            } else if (auth) {
                gives.add(r.value().regionMatches(true, 0, "Basic ", 0, 6) ? "Mật khẩu (Basic)" : "Token");
            } else {
                gives.add(jar ? "Cookie" : r.name());
            }
        }
        if (cookies.size() == 1) {
            gives.add("Cookie " + cookies.get(0));
        } else if (cookies.size() > 1) {
            gives.add(cookies.size() + " cookie");
        }
        if (!gives.isEmpty()) {
            return String.join(", ", gives);
        }
        if (noToken || noCookie) {
            return "Bỏ " + (noToken ? "token" : "") + (noToken && noCookie ? " và " : "") + (noCookie ? "cookie" : "");
        }
        return takes.isEmpty() ? "" : "Bỏ " + String.join(", ", takes);
    }

    /** Whether these rules give a login at all, not only a language or a tenant. */
    public static boolean logsIn(List<HeaderRule> rules) {
        return rules.stream().anyMatch(r -> !r.mode().removes() && (r.mode().cookie() || login(r.name())));
    }

    /** Cookies that tell a server who is there, by the names servers give them. */
    private static final java.util.regex.Pattern WHO = java.util.regex.Pattern.compile("sess|sid$|^sid|token|auth|jwt|login|identity|remember|aspnet|aspx|ticket",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern NO_LOGIN = java.util.regex.Pattern.compile("csrf|xsrf|consent|^_ga|^_gid", java.util.regex.Pattern.CASE_INSENSITIVE);

    private static final java.util.regex.Pattern COUNTS = java.util.regex.Pattern.compile("^(_ga|_gid|_gat|_gcl|_fbp|_fbc|_hj|_ym|_clck|_clsk|__utm|ajs_|amplitude|optanon|mp_)|consent",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    /** A cookie that only counts visitors or remembers what they agreed to. */
    static boolean counts(String cookie) {
        return COUNTS.matcher(cookie).find();
    }

    /** What logs in a request: "Authorization", "cookie JSESSIONID". {@code head}: its first line and headers. */
    public static Set<String> carried(String head) {
        Set<String> out = new LinkedHashSet<>();
        String[] lines = Text.nz(head).split("\\r?\\n");
        for (int i = 1; i < lines.length && !lines[i].isEmpty(); i++) {
            int c = lines[i].indexOf(':');
            String n = c <= 0 ? "" : lines[i].substring(0, c).trim();
            if (n.equalsIgnoreCase("Cookie")) {
                LoginPaste.cookies(lines[i].substring(c + 1)).forEach((k, v) -> {
                    if (WHO.matcher(k).find() && !NO_LOGIN.matcher(k).find()) {
                        out.add("cookie " + k);
                    }
                });
            } else if (login(n) && !NO_LOGIN.matcher(n).find() && !lines[i].substring(c + 1).isBlank()) {
                out.add(n);
            }
        }
        return out;
    }

    /** Of what the crawl account logs in with, what a request built with these rules still carries: the server may go on seeing that account. */
    public static List<String> left(java.util.Collection<String> crawl, List<HeaderRule> rules) {
        Set<String> covered = new java.util.HashSet<>();
        boolean jar = false;
        for (HeaderRule r : rules) {
            jar |= !r.mode().cookie() && r.name().equalsIgnoreCase("Cookie") && r.mode() != themythofcrawl.model.RuleMode.ADD;
            covered.add(r.mode().cookie() ? "cookie " + r.name() : r.mode() == themythofcrawl.model.RuleMode.ADD ? "" : r.name().toLowerCase(Locale.ROOT));
        }
        List<String> out = new ArrayList<>();
        for (String c : crawl) {
            boolean cookie = c.startsWith("cookie ");
            if (!(cookie ? jar || covered.contains(c) : covered.contains(c.toLowerCase(Locale.ROOT)))) {
                out.add(c);
            }
        }
        return out;
    }

    /** Read from the end the tokens themselves carry; the one that ends first counts. */
    public static Session session(List<HeaderRule> rules, long nowMs) {
        if (!logsIn(rules)) {
            return new Session(State.NONE, 0, "");
        }
        long end = 0;
        if (rules.stream().anyMatch(r -> !r.mode().removes() && MADE_UP.matcher(r.value()).matches())) {
            return new Session(State.SAMPLE, 0, "Token mẫu");
        }
        for (HeaderRule r : rules) {
            long x = r.mode().removes() ? 0 : Jwt.endsMs(r.value());
            end = x > 0 && (end == 0 || x < end) ? x : end;
        }
        return end == 0 ? new Session(State.UNKNOWN, 0, "Không rõ hạn") : session(end, nowMs);
    }

    static Session session(long endMs, long nowMs) {
        long left = endMs - nowMs;
        return left <= 0 ? new Session(State.OVER, endMs, "Hết hạn")
                : new Session(left < SOON_MS ? State.SOON : State.GOOD, endMs, "Còn " + span(left));
    }

    /** "40 giây", "42 phút", "3 giờ", "2 ngày": never more than is really left. */
    public static String span(long ms) {
        long s = Math.max(0, ms / 1000);
        return s < 60 ? Math.max(1, s) + " giây" : s < 3600 ? s / 60 + " phút" : s < 86_400 ? s / 3600 + " giờ" : s / 86_400 + " ngày";
    }

    /** Enough of a value to tell two apart, not enough to log in with. */
    public static String mask(String value) {
        String v = Text.nz(value);
        String head = v.regionMatches(true, 0, "Bearer ", 0, 7) || v.regionMatches(true, 0, "Basic ", 0, 6) ? v.substring(0, v.indexOf(' ') + 1) : "";
        String rest = v.substring(head.length());
        int n = rest.codePointCount(0, rest.length());
        if (n == 0) {
            return head;
        }
        if (n < KEPT * 3) {
            return head + "•".repeat(8);
        }
        return head + rest.substring(0, rest.offsetByCodePoints(0, KEPT)) + "•".repeat(8) + rest.substring(rest.offsetByCodePoints(rest.length(), -KEPT));
    }

    /** Values that are no secret stand there as they are. */
    public static String shown(HeaderRule r) {
        return r.mode().removes() ? "" : r.mode().cookie() || login(r.name()) ? mask(r.value()) : r.value();
    }
}
