package themythofcrawl.app;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.Config;
import themythofcrawl.core.GateScope;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.Text;
import themythofcrawl.excel.PathMatch;
import themythofcrawl.model.ActionPolicy.Known;
import themythofcrawl.model.ActionPolicy.PathMatchType;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ActionPolicy.ScopeType;
import themythofcrawl.model.ActionPolicy.Stage;

/**
 * What the Proxy did with a request up to V_16.21, with its two lists of rules and its switches, word for word. Frozen: V_16.22 has one list,
 * and must come to the same for every rule that was saved and every request ({@link V1622SameGateTest}). Do not tidy up.
 */
final class GateAsItWas {
    static final String DEFAULT_SPOOF_BODY = "{\"status\":\"held_by_jcrawl\",\"ok\":true,\"server_id\":\"kept\"}";
    static final List<String> ALL_METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");

    /** What became of a request: what is done with it, and what the browser is told (its first line and its body). */
    record Outcome(ProxyEffect effect, String spoof) {
        static final Outcome PASS = new Outcome(ProxyEffect.PASS_NONE, null);
    }

    // ------------------------------------------------------------------ the two kinds of rules
    static final class Policy {
        final String id;
        final boolean enabled;
        int priority;
        final ScopeType scopeType;
        final Set<String> targetBranches = new LinkedHashSet<>();
        final boolean includeSubBranches;
        final String hostPattern;
        final PathMatchType pathMatchType;
        final String pathPattern;
        final Integer targetApiGid;
        final Set<String> methods = new LinkedHashSet<>();
        final Stage stage;
        final ProxyEffect proxyEffect;
        final int spoofStatus;
        final String spoofBody;
        final long createdAt;

        Policy(String id, boolean enabled, int priority, ScopeType scopeType, List<String> branches, boolean includeSubBranches, String hostPattern,
                PathMatchType pathMatchType, String pathPattern, Integer gid, Set<String> methods, Stage stage, ProxyEffect effect, int spoofStatus,
                String spoofBody, long createdAt) {
            this.id = id;
            this.enabled = enabled;
            this.priority = priority;
            this.scopeType = scopeType;
            for (String b : branches) {
                if (!Text.blank(b)) {
                    targetBranches.add(Hierarchy.normalize(b));
                }
            }
            this.includeSubBranches = includeSubBranches;
            this.hostPattern = Text.nz(hostPattern).trim();
            this.pathMatchType = pathMatchType;
            this.pathPattern = Text.nz(pathPattern).trim();
            this.targetApiGid = gid;
            for (String m : methods) {
                if (m != null && !m.isBlank()) {
                    this.methods.add(m.trim().toUpperCase(Locale.ROOT));
                }
            }
            this.stage = stage;
            this.proxyEffect = effect;
            this.spoofStatus = spoofStatus >= 100 && spoofStatus <= 599 ? spoofStatus : 200;
            this.spoofBody = spoofBody == null || spoofBody.isBlank() ? DEFAULT_SPOOF_BODY : spoofBody;
            this.createdAt = createdAt;
        }

        static Policy of(Map<String, Object> m) {
            return new Policy(Json.str(m, "id", ""), Json.bool(m, "enabled", true), (int) Json.num(m, "priority", 100), ScopeType.parse(Json.str(m, "scope_type", "")),
                    Json.list(m, "target_branches").stream().map(String::valueOf).toList(), Json.bool(m, "include_sub_branches", true), Json.str(m, "host_pattern", ""),
                    PathMatchType.parse(Json.str(m, "path_match_type", "")), Json.str(m, "path_pattern", ""),
                    m.get("target_api_gid") == null ? null : (int) Json.num(m, "target_api_gid", 0),
                    new LinkedHashSet<>(Json.list(m, "methods").stream().map(String::valueOf).toList()), Stage.parse(Json.str(m, "stage", "")),
                    ProxyEffect.parse(Json.str(m, "proxy_effect", "")), (int) Json.num(m, "spoof_status", 200), Json.str(m, "spoof_body", ""),
                    Json.num(m, "created_at", 0));
        }

        /** Done once, when there was no list of the new kind yet. */
        static Policy of(Rule r, int priority) {
            ScopeType scope = !Text.blank(r.branchScope) ? ScopeType.BRANCH : !Text.blank(r.pathPattern) ? ScopeType.PATH_PATTERN
                    : !r.methods.isEmpty() && r.methods.size() < ALL_METHODS.size() ? ScopeType.METHOD_MATRIX : ScopeType.GLOBAL;
            return new Policy(r.id, r.enabled, priority, scope, Text.blank(r.branchScope) ? List.of() : List.of(r.branchScope), r.includeSubBranches,
                    r.hostPattern, PathMatchType.parse(r.pathMatchType.name()), r.pathPattern, null, r.methods, Stage.PROXY_GATE, switch (r.effect) {
                        case INTERCEPT_WAIT -> ProxyEffect.INTERCEPT_WAIT;
                        case BLOCK_SPOOF -> ProxyEffect.HOLD_SPOOF;
                        case BLOCK_DROP -> ProxyEffect.BLOCK_DROP;
                        case ALLOW -> ProxyEffect.ALLOW_EXPLICIT;
                    }, r.spoofStatus, r.spoofBody, 1);
        }

        public boolean matches(String activeBranch, String host, String method, String rawPath, Integer apiGid, Known known) {
            if (!enabled) {
                return false;
            }
            // 1. Method filter
            String m = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
            if (!methods.isEmpty() && !methods.contains(m)) {
                return false;
            }
            // 2. Host filter (if specified)
            // The one thing that is meant to be other than it was: what let one API of a host pass did so for every host below it too.
            boolean oneHost = scopeType == ScopeType.API_EXACT && letsPass() && !hostPattern.contains("*");
            if (!hostPattern.isEmpty() && !(oneHost ? hostPattern.trim().equalsIgnoreCase(Text.nz(host).trim()) : matchesHost(host, hostPattern))) {
                return false;
            }
            // 3. Scope-specific filter
            return switch (scopeType) {
                case GLOBAL, METHOD_MATRIX -> pathPattern.isEmpty() || pathOk(rawPath, known);
                case BRANCH -> {
                    if (!matchesAnyBranch(activeBranch)) {
                        yield false;
                    }
                    yield pathPattern.isEmpty() || pathOk(rawPath, known);
                }
                case PATH_PATTERN -> {
                    if (!targetBranches.isEmpty() && !matchesAnyBranch(activeBranch)) {
                        yield false;
                    }
                    yield pathPattern.isEmpty() || pathOk(rawPath, known);
                }
                case API_EXACT -> {
                    if (apiGid != null && targetApiGid != null && apiGid.equals(targetApiGid)) {
                        yield true;
                    }
                    if (!pathPattern.isEmpty()) {
                        yield sameApi(rawPath, pathPattern, known) && (!letsPass() || valuesOnly(rawPath, pathPattern, known));
                    }
                    yield false;
                }
            };
        }

        private boolean letsPass() {
            return stage.appliesToProxy() && (proxyEffect == ProxyEffect.ALLOW_EXPLICIT || proxyEffect == ProxyEffect.PASS_NONE);
        }

        private boolean pathOk(String rawPath, Known known) {
            if (pathMatchType != PathMatchType.TEMPLATE) {
                return matchesPath(rawPath, pathMatchType, pathPattern);
            }
            return (matchesPath(rawPath, pathMatchType, pathPattern) || sameApi(rawPath, pathPattern, known))
                    && (!letsPass() || valuesOnly(rawPath, pathPattern, known));
        }

        public static boolean sameApi(String rawPath, String pattern, Known known) {
            String want = ApiIndex.common(ActionEngine.normalizePathTemplate(pattern));
            if (ActionEngine.normalizePathTemplate(rawPath).equalsIgnoreCase(want)) {
                return true;
            }
            ApiIndex.Named k = known.path();
            if (k == null) {
                return false;
            }
            String have = ActionEngine.normalizePathTemplate(ApiIndex.common(k.template()));
            ApiIndex.Named of = have.equalsIgnoreCase(want) ? k : known.of(want);
            return of != null && ActionEngine.normalizePathTemplate(ApiIndex.common(of.template())).equalsIgnoreCase(have);
        }

        static boolean valuesOnly(String rawPath, String pattern, Known known) {
            List<String> want = PathMatch.segments(pattern), have = PathMatch.segments(Text.stripQuery(Text.nz(rawPath)));
            if (want.size() != have.size()) {
                return true;    // not compared piece by piece
            }
            ApiIndex.Named k = known.path();
            for (int i = 0; i < want.size(); i++) {
                if (want.get(i).equalsIgnoreCase(have.get(i))) {
                    continue;
                }
                if (PathMatch.segment(want.get(i), false).literal()) {
                    return false;       // made for /orders/5 only
                }
                boolean code = !ActionEngine.normalizePathTemplate("/" + have.get(i)).equals("/" + have.get(i));
                if (code ? k != null && k.fixed(i) : k == null || !k.value(i)) {
                    return false;
                }
            }
            return true;
        }

        private boolean matchesAnyBranch(String activeBranch) {
            if (targetBranches.isEmpty()) {
                return true;
            }
            String cur = Text.blank(activeBranch) ? "" : Hierarchy.normalize(activeBranch);
            if (cur.isEmpty()) {
                return false;
            }
            String curLow = cur.toLowerCase(Locale.ROOT);
            for (String b : targetBranches) {
                String bLow = b.toLowerCase(Locale.ROOT);
                if (curLow.equals(bLow)) {
                    return true;
                }
                if (includeSubBranches && curLow.startsWith(bLow + " > ")) {
                    return true;
                }
            }
            return false;
        }

        private static boolean matchesHost(String host, String pattern) {
            String h = Text.nz(host).trim().toLowerCase(Locale.ROOT);
            String p = pattern.trim().toLowerCase(Locale.ROOT);
            if (p.equals("*") || p.isEmpty()) {
                return true;
            }
            if (p.contains("*")) {
                return wildcardToRegex(p).matcher(h).matches();
            }
            return h.equals(p) || h.endsWith("." + p);
        }

        public static boolean matchesPath(String rawPath, PathMatchType type, String pattern) {
            if (pattern == null || pattern.isBlank() || "*".equals(pattern.trim())) {
                return true;
            }
            String cleanPath = Text.stripQuery(Text.nz(rawPath));
            String fullPath = Text.nz(rawPath);
            String pat = pattern.trim();
            return switch (type) {
                case EXACT -> cleanPath.equalsIgnoreCase(Text.stripQuery(pat)) || fullPath.equalsIgnoreCase(pat);
                case PREFIX -> {
                    String cleanPat = Text.stripQuery(pat).toLowerCase(Locale.ROOT);
                    String cp = cleanPath.toLowerCase(Locale.ROOT);
                    yield cp.equals(cleanPat) || cp.startsWith(cleanPat.endsWith("/") ? cleanPat : cleanPat + "/");
                }
                case CONTAINS -> fullPath.toLowerCase(Locale.ROOT).contains(pat.toLowerCase(Locale.ROOT));
                case REGEX -> {
                    try {
                        yield Pattern.compile(pat, Pattern.CASE_INSENSITIVE).matcher(fullPath).find();
                    } catch (RuntimeException ignored) {
                        yield false;
                    }
                }
                case TEMPLATE -> {
                    String normPath = PathMatch.normalize(cleanPath);
                    PathMatch.Template tpl = PathMatch.template(pat, false);
                    if (tpl.exact().matcher(normPath).matches()) {
                        yield true;
                    }
                    yield ActionEngine.normalizePathTemplate(cleanPath)
                            .equalsIgnoreCase(ActionEngine.normalizePathTemplate(pat));
                }
                case WILDCARD -> {
                    if (!pat.contains("*")) {
                        String cp = cleanPath.toLowerCase(Locale.ROOT);
                        String lp = pat.toLowerCase(Locale.ROOT);
                        yield cp.equals(lp) || cp.startsWith(lp.endsWith("/") ? lp : lp + "/");
                    }
                    yield wildcardToRegex(pat.toLowerCase(Locale.ROOT)).matcher(cleanPath.toLowerCase(Locale.ROOT)).matches()
                            || wildcardToRegex(pat.toLowerCase(Locale.ROOT)).matcher(fullPath.toLowerCase(Locale.ROOT)).matches();
                }
            };
        }

        private static Pattern wildcardToRegex(String glob) {
            StringBuilder sb = new StringBuilder("^");
            for (int i = 0; i < glob.length(); i++) {
                char ch = glob.charAt(i);
                if (ch == '*') {
                    sb.append(".*");
                } else if ("\\.[]{}()+-?^$|".indexOf(ch) >= 0) {
                    sb.append('\\').append(ch);
                } else {
                    sb.append(ch);
                }
            }
            sb.append('$');
            return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE);
        }

        public String buildSpoofResponse() {
            String body = (spoofBody == null || spoofBody.isBlank()) ? DEFAULT_SPOOF_BODY : spoofBody;
            int len = body.getBytes(StandardCharsets.UTF_8).length;
            String reason = switch (spoofStatus) {
                case 200 -> "OK";
                case 201 -> "Created";
                case 202 -> "Accepted";
                case 204 -> "No Content";
                case 403 -> "Forbidden";
                default -> "OK";
            };
            if (spoofStatus == 204) {
                return "HTTP/1.1 204 No Content\r\n"
                        + "X-JCrawl-Held: true\r\n"
                        + "X-JCrawl-Policy: " + id + "\r\n"
                        + "Content-Length: 0\r\n\r\n";
            }
            return "HTTP/1.1 " + spoofStatus + " " + reason + "\r\n"
                    + "Content-Type: application/json; charset=utf-8\r\n"
                    + "X-JCrawl-Held: true\r\n"
                    + "X-JCrawl-Policy: " + id + "\r\n"
                    + "Content-Length: " + len + "\r\n\r\n"
                    + body;
        }
    }

    enum Effect {
        INTERCEPT_WAIT, BLOCK_SPOOF, BLOCK_DROP, ALLOW;

        static Effect parse(String raw) {
            for (Effect e : values()) {
                if (raw != null && e.name().equalsIgnoreCase(raw.trim())) {
                    return e;
                }
            }
            return BLOCK_SPOOF;
        }
    }

    enum How {
        WILDCARD, TEMPLATE, CONTAINS, REGEX;

        static How parse(String raw) {
            for (How e : values()) {
                if (raw != null && e.name().equalsIgnoreCase(raw.trim())) {
                    return e;
                }
            }
            return WILDCARD;
        }
    }

    static final class Rule {
        final String id;
        final String name;
        final boolean enabled;
        final Effect effect;
        final String branchScope;
        final boolean includeSubBranches;
        final String hostPattern;
        final How pathMatchType;
        final String pathPattern;
        final Set<String> methods = new LinkedHashSet<>();
        final int spoofStatus;
        final String spoofBody;

        Rule(Map<String, Object> m) {
            id = Text.blank(Json.str(m, "id", "")) ? "ir-" + java.util.UUID.randomUUID() : Json.str(m, "id", "").trim();
            name = Json.str(m, "name", "").trim();
            enabled = Json.bool(m, "enabled", true);
            effect = Effect.parse(Json.str(m, "effect", "BLOCK_SPOOF"));
            String b = Json.str(m, "branchScope", "");
            branchScope = Text.blank(b) ? "" : Hierarchy.normalize(b);
            includeSubBranches = Json.bool(m, "includeSubBranches", true);
            hostPattern = Json.str(m, "hostPattern", "").trim();
            pathMatchType = How.parse(Json.str(m, "pathMatchType", "WILDCARD"));
            pathPattern = Json.str(m, "pathPattern", "").trim();
            for (Object o : Json.list(m, "methods")) {
                if (o != null && !String.valueOf(o).isBlank()) {
                    methods.add(String.valueOf(o).trim().toUpperCase(Locale.ROOT));
                }
            }
            int st = (int) Json.num(m, "spoofStatus", 200);
            spoofStatus = st >= 100 && st <= 599 ? st : 200;
            String body = Json.str(m, "spoofBody", DEFAULT_SPOOF_BODY);
            spoofBody = body == null || body.isBlank() ? DEFAULT_SPOOF_BODY : body;
        }

        String name() {
            return name.isEmpty() ? id : name;
        }

        public boolean matches(String activeBranch, String host, String method, String rawPath, Known known) {
            if (!enabled) {
                return false;
            }
            // 1. Method filter
            String m = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
            if (!methods.isEmpty() && !methods.contains(m)) {
                return false;
            }
            // 2. Branch scope filter
            if (!branchScope.isEmpty()) {
                String cur = Text.blank(activeBranch) ? "" : Hierarchy.normalize(activeBranch);
                if (cur.isEmpty()) {
                    return false;
                }
                if (includeSubBranches) {
                    if (!cur.equalsIgnoreCase(branchScope)
                            && !cur.toLowerCase(Locale.ROOT).startsWith((branchScope + " > ").toLowerCase(Locale.ROOT))) {
                        return false;
                    }
                } else if (!cur.equalsIgnoreCase(branchScope)) {
                    return false;
                }
            }
            // 3. Host filter
            if (!hostPattern.isEmpty() && !hostPattern.equals("*")) {
                String h = host == null ? "" : host.trim().toLowerCase(Locale.ROOT);
                String hp = hostPattern.toLowerCase(Locale.ROOT);
                if (hp.contains("*")) {
                    if (!wildcardMatches(hp, h)) {
                        return false;
                    }
                } else if (!h.contains(hp)) {
                    return false;
                }
            }
            // 4. Path pattern filter
            String pat = pathPattern == null ? "" : pathPattern.trim();
            if (pat.isEmpty() || pat.equals("*")) {
                return true;
            }
            String fullPath = rawPath == null ? "/" : rawPath;
            String cleanPath = PathMatch.normalize(fullPath);
            return switch (pathMatchType) {
                case WILDCARD -> matchWildcardPath(pat, cleanPath, fullPath);
                case TEMPLATE -> {
                    PathMatch.Template tpl = PathMatch.template(pat, false);
                    yield (tpl.exact().matcher(cleanPath).matches() || Policy.sameApi(rawPath, pat, known))
                            && (effect != Effect.ALLOW || Policy.valuesOnly(rawPath, pat, known));
                }
                case CONTAINS -> fullPath.toLowerCase(Locale.ROOT).contains(pat.toLowerCase(Locale.ROOT))
                        || cleanPath.toLowerCase(Locale.ROOT).contains(pat.toLowerCase(Locale.ROOT));
                case REGEX -> {
                    try {
                        yield Pattern.compile(pat, Pattern.CASE_INSENSITIVE).matcher(fullPath).find();
                    } catch (RuntimeException ignored) {
                        yield false;
                    }
                }
            };
        }

        private static boolean matchWildcardPath(String pattern, String cleanPath, String fullPath) {
            String p = pattern.trim();
            if (p.contains("*")) {
                String normPat = p.startsWith("/") ? p : "/" + p;
                return wildcardMatches(normPat.toLowerCase(Locale.ROOT), cleanPath.toLowerCase(Locale.ROOT))
                        || wildcardMatches(p.toLowerCase(Locale.ROOT), fullPath.toLowerCase(Locale.ROOT));
            }
            String normPat = PathMatch.normalize(p).toLowerCase(Locale.ROOT);
            String cp = cleanPath.toLowerCase(Locale.ROOT);
            return cp.equals(normPat) || cp.startsWith(normPat + "/");
        }

        private static boolean wildcardMatches(String wildcard, String target) {
            StringBuilder rx = new StringBuilder("^");
            for (int i = 0; i < wildcard.length(); i++) {
                char ch = wildcard.charAt(i);
                if (ch == '*') {
                    rx.append(".*");
                } else {
                    rx.append(Pattern.quote(String.valueOf(ch)));
                }
            }
            rx.append("$");
            try {
                return Pattern.compile(rx.toString(), Pattern.CASE_INSENSITIVE).matcher(target).matches();
            } catch (RuntimeException ignored) {
                return false;
            }
        }

        public String buildSpoofResponse() {
            String reason = switch (spoofStatus) {
                case 200 -> "OK";
                case 201 -> "Created";
                case 202 -> "Accepted";
                case 204 -> "No Content";
                case 403 -> "Forbidden";
                default -> "OK";
            };
            byte[] bodyBytes = spoofStatus == 204
                    ? new byte[0]
                    : (spoofBody == null ? DEFAULT_SPOOF_BODY : spoofBody).getBytes(StandardCharsets.UTF_8);
            String safeRuleName = name().replaceAll("[\\r\\n]+", " ").trim();
            if (safeRuleName.length() > 64) {
                safeRuleName = safeRuleName.substring(0, 64);
            }
            StringBuilder sb = new StringBuilder();
            sb.append("HTTP/1.1 ").append(spoofStatus).append(' ').append(reason).append("\r\n");
            if (spoofStatus != 204) {
                sb.append("Content-Type: application/json; charset=utf-8\r\n");
            }
            sb.append("X-JCrawl-Held: true\r\n");
            sb.append("X-JCrawl-Rule: ").append(safeRuleName).append("\r\n");
            sb.append("Content-Length: ").append(bodyBytes.length).append("\r\n\r\n");
            if (bodyBytes.length > 0) {
                sb.append(new String(bodyBytes, StandardCharsets.UTF_8));
            }
            return sb.toString();
        }
    }

    // ------------------------------------------------------------------ what was saved
    private static final Comparator<Policy> ORDER = Comparator
            .comparing((Policy p) -> ProxyGate.ID.equals(p.id))
            .thenComparingInt((Policy p) -> p.priority)
            .thenComparingInt(p -> p.scopeType.specificityRank)
            .thenComparingLong(p -> p.createdAt);

    private Engine engine;
    private final boolean holdActions;
    private final List<Policy> policies = new ArrayList<>();
    private final List<Rule> rules = new ArrayList<>();

    /** The same rules after one more start. */
    GateAsItWas with(Engine again) {
        engine = again;
        return this;
    }

    /** As at the start of Burp: the two lists as they were saved, and the switch of the settings. */
    @SuppressWarnings("unchecked")
    GateAsItWas(Engine engine, String savedPolicies, String savedRules, boolean holdActions) {
        this.engine = engine;
        this.holdActions = holdActions;
        if (!Text.blank(savedRules)) {
            for (Object o : Json.list(Json.parseObject(savedRules), "rules")) {
                rules.add(new Rule((Map<String, Object>) o));
            }
        }
        if (!Text.blank(savedPolicies)) {
            for (Object o : (List<Object>) Json.parse(savedPolicies)) {
                policies.add(Policy.of((Map<String, Object>) o));
            }
        } else {
            for (Rule r : rules) {
                if (policies.stream().noneMatch(p -> p.id.equals(r.id))) {
                    policies.add(Policy.of(r, policies.size()));
                }
            }
        }
        policies.sort(ORDER);
    }

    private Policy first(String branch, String host, String method, String path, Known known, Predicate<Policy> skip) {
        for (Policy p : policies) {
            if (!p.enabled || !p.stage.appliesToProxy() || skip != null && skip.test(p)) {
                continue;
            }
            if (p.matches(branch, host, method, path, null, known)) {
                return p;
            }
        }
        return null;
    }

    static Outcome seen(ProxyEffect e, String spoof) {
        String line = spoof == null ? null : spoof.substring(0, spoof.indexOf("\r\n"));
        return new Outcome(e, spoof == null ? null : line + "|" + spoof.substring(spoof.indexOf("\r\n\r\n") + 4));
    }

    Outcome decide(themythofcrawl.model.Service svc, String method, String path, String url, Known known) {
        Config c = engine.config();
        String branch = engine.activeBranch().name();
        boolean fileOnly = c.ignoreStatic && "GET".equalsIgnoreCase(method) && Text.isStaticPath(path, engine.staticExts());
        GateScope gs = GateScope.of(c);
        Predicate<Policy> skipGate = null;
        if (gs.active() && engine.gateScopeCheck(method, svc.host(), svc.port(), path, url) != null) {
            skipGate = p -> ProxyGate.ID.equals(p.id);
        }
        // 1. the list since V_3.4
        Policy win = first(branch, svc.host(), method, path, known, skipGate);
        if (win != null) {
            if (fileOnly && Text.blank(win.pathPattern) && win.scopeType != ScopeType.API_EXACT) {
                return Outcome.PASS;
            }
            return switch (win.proxyEffect) {
                case ALLOW_EXPLICIT, PASS_NONE -> Outcome.PASS;
                case HOLD_SPOOF, INTERCEPT_WAIT -> seen(win.proxyEffect, win.buildSpoofResponse());
                case BLOCK_DROP -> new Outcome(ProxyEffect.BLOCK_DROP, null);
            };
        }
        // 2. the list before V_3.4
        for (Rule r : rules) {
            if (!r.matches(branch, svc.host(), method, path, known)) {
                continue;
            }
            if (r.effect == Effect.ALLOW || fileOnly && Text.blank(r.pathPattern)) {
                return Outcome.PASS;
            }
            return switch (r.effect) {
                case INTERCEPT_WAIT -> seen(ProxyEffect.INTERCEPT_WAIT, r.buildSpoofResponse());
                case BLOCK_SPOOF -> seen(ProxyEffect.HOLD_SPOOF, r.buildSpoofResponse());
                default -> new Outcome(ProxyEffect.BLOCK_DROP, null);
            };
        }
        // 3. the switches "chặn chờ" were never saved: all off after a start
        // 4. "Giữ lại mọi API thao tác khi crawl"
        if (ActionEngine.isActionMethod(method) && holdActions && engine.quickReject(method, path, svc.host()) == null) {
            boolean allowed = true;
            if (c.captureEnabled) {
                String full = url != null ? url : svc.protocol() + "://" + svc.hostLabel() + path;
                allowed = engine.filterReason(c, full, method, path, engine.targetMatch(method, path, svc.host())) == null;
            }
            if (allowed) {
                return new Outcome(ProxyEffect.HOLD_SPOOF, "HTTP/1.1 200 OK|{\"status\":\"held_by_jcrawl\",\"server_id\":\"kept\"}");
            }
        }
        return Outcome.PASS;
    }
}
