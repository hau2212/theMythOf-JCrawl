package themythofcrawl.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.PathMatchType;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ActionPolicy.ScopeType;
import themythofcrawl.model.ActionPolicy.Stage;

/**
 * V_16.22: what the versions before kept beside the one list of rules ({@link ActionPolicyLedger}): a second list, from before V_3.4, and the
 * setting "Giữ lại mọi API thao tác khi crawl". Here they become rules of the list that hold the same requests and let the same ones pass.
 */
public final class OldRules {
    /** The setting as a rule: there is one at the most. */
    public static final String HOLD_ID = "giu-api-thao-tac";
    /** "Chờ duyệt" as the way of all APIs, as another computer with an older version may send it. */
    public static final String ASK_ID = "cho-duyet-api-thao-tac";
    /** Before the number of a rule of the old list. That list may have been copied into the new one once, with the same numbers. */
    static final String ID = "cu-";
    static final String FROM = "Luật của bản trước V_16.22";
    /** What the browser was told then. */
    private static final String HELD = "{\"status\":\"held_by_jcrawl\",\"server_id\":\"kept\"}";

    private OldRules() {
    }

    /** "Giữ lại mọi API thao tác khi crawl": asked last, and only for what JCrawl puts on the tree. */
    public static ActionPolicy hold() {
        return all(HOLD_ID, "Giữ lại mọi API thao tác", ProxyEffect.HOLD_SPOOF, HELD).marked(false, true, true);
    }

    public static ActionPolicy ask() {
        return all(ASK_ID, "Hỏi trước khi gửi API thao tác", ProxyEffect.INTERCEPT_WAIT, HELD).marked(false, true, false);
    }

    private static ActionPolicy all(String id, String name, ProxyEffect effect, String body) {
        return new ActionPolicy(id, name, "", true, 100_000, ScopeType.GLOBAL, List.of(), true, "", PathMatchType.WILDCARD, "", null,
                List.of("POST", "PUT", "PATCH", "DELETE"), Stage.PROXY_GATE, effect, ActionEngine.ActionMode.NONE, 200, body, null, "", 0, 0, FROM, 0, "", 0);
    }

    /** The rules of the old list, in their order. */
    static List<ActionPolicy> read(List<Object> rules, boolean oldWay) {
        List<ActionPolicy> out = new ArrayList<>();
        for (Object o : rules) {
            if (o instanceof Map<?, ?> m) {
                out.add(one(m, out.size(), oldWay));
            }
        }
        return out;
    }

    private static ActionPolicy one(Map<?, ?> raw, int at, boolean oldWay) {
        Map<String, Object> m = new LinkedHashMap<>();
        raw.forEach((k, v) -> m.put(String.valueOf(k), v));
        String branch = Json.str(m, "branchScope", ""), path = Json.str(m, "pathPattern", "");
        List<String> methods = Json.list(m, "methods").stream().map(String::valueOf).filter(x -> !x.isBlank()).toList();
        ScopeType scope = !Text.blank(branch) ? ScopeType.BRANCH : !Text.blank(path) ? ScopeType.PATH_PATTERN
                : !methods.isEmpty() && methods.size() < ActionPolicy.ALL_METHODS.size() ? ScopeType.METHOD_MATRIX : ScopeType.GLOBAL;
        PathMatchType how = PathMatchType.parse(Json.str(m, "pathMatchType", ""));
        String id = Json.str(m, "id", "").trim();
        return new ActionPolicy((oldWay ? ID : "") + (id.isEmpty() ? "luat-" + at : id), Json.str(m, "name", ""), "", Json.bool(m, "enabled", true), 10_000 + at,
                scope, Text.blank(branch) ? List.of() : List.of(branch), Json.bool(m, "includeSubBranches", true), Json.str(m, "hostPattern", ""),
                how == PathMatchType.EXACT || how == PathMatchType.PREFIX ? PathMatchType.WILDCARD : how, path, null, methods, Stage.PROXY_GATE,
                effect(Json.str(m, "effect", "")), ActionEngine.ActionMode.NONE, (int) Json.num(m, "spoofStatus", 200), Json.str(m, "spoofBody", ""),
                null, "", 0, 0, FROM, 0, "", 0).marked(oldWay, oldWay, false);
    }

    private static ProxyEffect effect(String old) {
        return switch (old.trim().toUpperCase(Locale.ROOT)) {
            case "INTERCEPT_WAIT" -> ProxyEffect.INTERCEPT_WAIT;
            case "BLOCK_DROP" -> ProxyEffect.BLOCK_DROP;
            case "ALLOW" -> ProxyEffect.ALLOW_EXPLICIT;
            default -> ProxyEffect.HOLD_SPOOF;
        };
    }

    /**
     * The one list for what a version before saved.
     *
     * @param policies the list as it is, null = there was none yet
     * @param old      the rules of the old list
     */
    static List<ActionPolicy> joined(List<ActionPolicy> policies, List<Object> old, boolean hold, boolean ask) {
        List<ActionPolicy> out = new ArrayList<>();
        if (policies != null) {
            out.addAll(policies);
        } else {
            for (ActionPolicy p : read(old, false)) {           // V_3.4 to V_16.21 read the old list this way first when there was no new one
                if (out.stream().noneMatch(q -> q.id().equals(p.id()))) {
                    out.add(p);
                }
            }
        }
        for (ActionPolicy p : read(old, true)) {
            if (out.stream().noneMatch(q -> q.id().equals(p.id()) || never(p, q))) {
                out.add(p);
            }
        }
        for (ActionPolicy p : List.of(ask(), hold())) {
            if ((p.captured() ? hold : ask) && out.stream().noneMatch(q -> q.id().equals(p.id()))) {
                out.add(p);
            }
        }
        return out;
    }

    /** Rule {@code first}, asked before {@code old}, takes every request {@code old} could take: the old one decides nothing. */
    private static boolean never(ActionPolicy old, ActionPolicy first) {
        if (first.oldWay()) {
            return false;
        }
        if (!old.enabled()) {
            return (ID + first.id()).equals(old.id());       // off, and its copy is there
        }
        return first.enabled() && !ProxyGate.ID.equals(first.id()) && !first.afterGate() && first.stage().appliesToProxy()
                && (first.methods().isEmpty() || !old.methods().isEmpty() && first.methods().containsAll(old.methods()))
                && (first.hostPattern().isEmpty() || first.hostPattern().equals("*") || first.hostPattern().contains("*")
                        && first.hostPattern().equalsIgnoreCase(old.hostPattern()))
                && (first.pathPattern().isEmpty() || first.pathPattern().equals("*") && (first.pathMatchType() != PathMatchType.TEMPLATE || first.proxyEffect().isBlock())
                        || first.pathMatchType() == PathMatchType.REGEX
                        && old.pathMatchType() == PathMatchType.REGEX && first.pathPattern().equals(old.pathPattern()))
                && (first.targetBranches().isEmpty() || first.targetBranches().equals(old.targetBranches())
                        && (first.includeSubBranches() || !old.includeSubBranches()))
                && first.scopeType() != ScopeType.API_EXACT;
    }

    // ------------------------------------------------------------------ at the start, and from another computer
    /** Puts what was saved into {@code ledger}. True = there was something of a version before. */
    public static boolean load(ActionPolicyLedger ledger, String policies, String rules, boolean hold) {
        List<Object> old = List.of();
        try {
            old = Text.blank(rules) ? List.of() : Json.list(Json.parseObject(rules), "rules");
        } catch (RuntimeException unreadable) {
            // as before: a list that cannot be read is an empty one
        }
        boolean none = Text.blank(policies);
        List<ActionPolicy> all = joined(none ? null : ActionPolicy.listFromJson(policies), old, hold, false);
        ledger.loadJson(ActionPolicy.listToJson(all));
        return hold || !old.isEmpty();
    }

    /** See {@link Resend#meant}: for the rules that say how a branch or an API is sent again. */
    public static boolean meant(ActionPolicyLedger ledger, String lock) {
        List<ActionPolicy> now = new java.util.ArrayList<>();
        boolean any = false;
        for (ActionPolicy p : ledger.all()) {
            ActionEngine.ActionMode m = Resend.meant(p.replayMode(), lock);
            any |= m != p.replayMode();
            now.add(m == p.replayMode() ? p : p.resentBy(m));
        }
        if (any) {
            ledger.put(now);
        }
        return any;
    }

    private static Object meant(Object rule, String lock) {
        if (!(rule instanceof Map<?, ?> m) || !ActionEngine.ActionMode.LOCK_2XX.name().equals(m.get("replay_mode"))) {
            return rule;
        }
        String now = Resend.meant(ActionEngine.ActionMode.LOCK_2XX, lock).name();
        if (now.equals(m.get("replay_mode"))) {
            return rule;
        }
        Map<Object, Object> out = new LinkedHashMap<>(m);
        out.put("replay_mode", now);
        return out;
    }

    /** The settings about blocking as another computer or an older file has them, with the one list. {@code data} itself stays as it is. */
    public static Map<String, Object> upgraded(Map<String, Object> data) {
        String mode = Json.str(data, "action_mode", "");
        boolean ask = "INTERCEPT_WAIT".equalsIgnoreCase(mode), held = "HOLD_AT_PROXY".equalsIgnoreCase(mode);
        boolean hold = held || Json.bool(data, "hold_action_at_proxy", false);
        List<Object> old = Json.list(data, "rules");
        String lock = Json.str(data, "lock_2xx_strategy", null);
        if (lock != null && Json.list(data, "policies").stream().anyMatch(p -> meant(p, lock) != p)) {
            Map<String, Object> now = new LinkedHashMap<>(data);
            now.put("policies", Json.list(data, "policies").stream().map(p -> meant(p, lock)).toList());
            data = now;
        }
        if (!ask && !hold && !data.containsKey("rules") && !data.containsKey("hold_action_at_proxy")) {
            return data;
        }
        Map<String, Object> out = new LinkedHashMap<>(data);
        out.remove("rules");
        out.remove("hold_action_at_proxy");
        if (ask || held) {
            out.put("action_mode", ActionEngine.ActionMode.NONE.name());
        }
        if (data.containsKey("policies") || !old.isEmpty() || hold || ask) {
            List<ActionPolicy> had = ActionPolicy.listFromJson(Json.write(Json.list(data, "policies")));
            List<ActionPolicy> all = joined(had, old, hold, ask);
            out.put("policies", all.size() == had.size() ? data.get("policies") : Json.parse(ActionPolicy.listToJson(all)));
        }
        return out;
    }
}
