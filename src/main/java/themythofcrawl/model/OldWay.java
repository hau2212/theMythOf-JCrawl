package themythofcrawl.model;

import java.util.Locale;
import java.util.regex.Pattern;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.excel.PathMatch;

/**
 * V_16.22: how a rule of the list before V_3.4 reads a request. It takes a part of a host name for the host, and looks at the path without
 * "//", ";x=y" and %xx. A rule that was saved then goes on holding the same requests, also written in an odd way.
 */
final class OldWay {
    private OldWay() {
    }

    static boolean matches(ActionPolicy rule, String activeBranch, String host, String method, String rawPath, ActionPolicy.Known known) {
        String m = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        return (rule.methods().isEmpty() || rule.methods().contains(m)) && branch(rule, activeBranch) && host(rule.hostPattern(), host)
                && path(rule, rawPath, known);
    }

    private static boolean branch(ActionPolicy rule, String activeBranch) {
        if (rule.targetBranches().isEmpty()) {
            return true;
        }
        String cur = Text.blank(activeBranch) ? "" : Hierarchy.normalize(activeBranch).toLowerCase(Locale.ROOT);
        return !cur.isEmpty() && rule.targetBranches().stream().map(b -> b.toLowerCase(Locale.ROOT))
                .anyMatch(b -> cur.equals(b) || rule.includeSubBranches() && cur.startsWith(b + " > "));
    }

    private static boolean host(String pattern, String host) {
        if (pattern.isEmpty() || pattern.equals("*")) {
            return true;
        }
        String h = host == null ? "" : host.trim().toLowerCase(Locale.ROOT);
        String p = pattern.toLowerCase(Locale.ROOT);
        return p.contains("*") ? stars(p, h) : h.contains(p);
    }

    private static boolean path(ActionPolicy rule, String rawPath, ActionPolicy.Known known) {
        String pat = rule.pathPattern();
        if (pat.isEmpty() || pat.equals("*")) {
            return true;
        }
        String full = rawPath == null ? "/" : rawPath;
        String clean = PathMatch.normalize(full);
        String low = pat.toLowerCase(Locale.ROOT);
        return switch (rule.pathMatchType()) {
            case TEMPLATE -> (PathMatch.template(pat, false).exact().matcher(clean).matches() || ActionPolicy.sameApi(rawPath, pat, known))
                    && (!rule.letsPass() || ActionPolicy.valuesOnly(rawPath, pat, known));
            case CONTAINS -> full.toLowerCase(Locale.ROOT).contains(low) || clean.toLowerCase(Locale.ROOT).contains(low);
            case REGEX -> {
                try {
                    yield Pattern.compile(pat, Pattern.CASE_INSENSITIVE).matcher(full).find();
                } catch (RuntimeException ignored) {
                    yield false;        // cannot be read: it never held anything
                }
            }
            default -> stars(pat, low, clean.toLowerCase(Locale.ROOT), full.toLowerCase(Locale.ROOT));
        };
    }

    private static boolean stars(String pat, String low, String clean, String full) {
        if (pat.contains("*")) {
            return stars(low.startsWith("/") ? low : "/" + low, clean) || stars(low, full);
        }
        String p = PathMatch.normalize(pat).toLowerCase(Locale.ROOT);
        return clean.equals(p) || clean.startsWith(p + "/");
    }

    private static boolean stars(String wildcard, String target) {
        StringBuilder rx = new StringBuilder();
        for (char ch : wildcard.toCharArray()) {
            rx.append(ch == '*' ? ".*" : Pattern.quote(String.valueOf(ch)));
        }
        return Pattern.compile(rx.toString(), Pattern.CASE_INSENSITIVE).matcher(target).matches();
    }
}
