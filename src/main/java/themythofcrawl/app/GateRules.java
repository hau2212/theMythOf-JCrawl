package themythofcrawl.app;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionGateAuditLog;
import themythofcrawl.core.ActionPolicyLedger;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.Config;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.OldRules;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.Text;
import themythofcrawl.excel.PathMatch;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.PathMatchType;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ActionPolicy.ScopeType;
import themythofcrawl.model.ActionPolicy.Stage;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/**
 * V_16.22: what becomes of a request at Burp's Proxy, before it goes to the site. There is one list of rules ({@link ActionPolicyLedger}), read
 * from the top, and the first rule that takes the request decides: "Thử" asks the very same thing as the Proxy does. What the menus change
 * (one API, one branch, all on or off) is a rule of that list too.
 */
public final class GateRules {
    /**
     * What becomes of a request.
     *
     * @param rule     null = no rule takes it
     * @param file     a rule would stop it, but it is a static file and the rule names no path
     * @param losing   how many rules further down take it as well
     * @param passedBy why the general gate leaves it alone though its rule fits; null = it does not
     */
    public record Look(ActionPolicy rule, ProxyEffect effect, boolean file, int losing, String passedBy) {
        public boolean stops() {
            return effect.isBlock();
        }
    }

    private final Engine e;
    private volatile String passedBy = "";

    GateRules(Engine e) {
        this.e = e;
    }

    private ActionPolicyLedger rules() {
        return e.actionPolicyLedger();
    }

    // ------------------------------------------------------------------ what a version before saved
    /** At the start. The new list is written before the old one is emptied: stopped in between, the next start does the rest. */
    void load(Config c, String policies, String old, boolean keep) {
        boolean more = OldRules.load(rules(), policies, old, holds(c));
        if ((more | cleaned(c)) && keep) {
            e.savedOnce();
        }
    }

    /** A setting of a version before (an older project, another computer) becomes the rule it means. */
    void adopt(Config c) {
        boolean hold = holds(c) && !holdsActions(), ask = c.actionMode == ActionEngine.ActionMode.INTERCEPT_WAIT && rules().findById(OldRules.ASK_ID) == null;
        if (hold) {
            rules().upsert(OldRules.hold());
        }
        if (ask) {
            rules().upsert(OldRules.ask());
        }
        if (cleaned(c) && (hold || ask)) {
            e.saveActionPolicies();
        }
    }

    private static boolean holds(Config c) {
        return c.holdActionAtProxy || c.actionMode == ActionEngine.ActionMode.HOLD_AT_PROXY;
    }

    private static boolean cleaned(Config c) {
        boolean stops = c.actionMode == ActionEngine.ActionMode.HOLD_AT_PROXY || c.actionMode == ActionEngine.ActionMode.INTERCEPT_WAIT;
        boolean had = stops || c.holdActionAtProxy;
        c.holdActionAtProxy = false;
        if (stops) {
            c.actionMode = ActionEngine.ActionMode.NONE;
        }
        return had;
    }

    // ------------------------------------------------------------------ asking
    /** What would become of this request; nothing is written down. {@code branch} null = the one being crawled. */
    public Look look(String method, String host, String path, String branch) {
        return look(Text.nz(method).trim().toUpperCase(Locale.ROOT), Text.nz(host), 443, path, Text.blank(host) ? null : "https://" + host + Text.nz(path),
                Text.blank(branch) ? e.activeBranch().name() : branch);
    }

    private Look look(String method, String host, int port, String path, String url, String branch) {
        Config c = e.config();
        List<ActionPolicy> fits = rules().evaluateProxy(branch, host, method, path, null).allMatched();
        String why = null;
        for (int i = 0; i < fits.size(); i++) {
            ActionPolicy p = fits.get(i);
            if (ProxyGate.ID.equals(p.id()) && !host.isEmpty()) {
                why = e.gateScopeCheck(method, host, port, path, url);
                if (why != null) {
                    continue;
                }
            }
            if (p.captured() && !captured(c, method, host, path, url)) {
                continue;
            }
            boolean file = p.proxyEffect().isBlock() && c.ignoreStatic && "GET".equalsIgnoreCase(method) && Text.isStaticPath(path, e.staticExts())
                    && Text.blank(p.pathPattern());
            return new Look(p, file ? ProxyEffect.PASS_NONE : p.proxyEffect(), file, fits.size() - i - 1, why);
        }
        return new Look(null, ProxyEffect.PASS_NONE, false, 0, why);
    }

    /** JCrawl puts this request on the tree when the browser sends it. */
    private boolean captured(Config c, String method, String host, String path, String url) {
        return e.quickReject(method, path, host) == null
                && (!c.captureEnabled || e.filterReason(c, url == null ? "https://" + host + path : url, method, path, e.targetMatch(method, path, host)) == null);
    }

    /** The Proxy asks: null = the request goes on as if there was no gate. */
    Engine.ProxyInterceptOutcome decide(Service svc, byte[] request, String url) {
        String[] line = Text.requestLine(request);
        if (line == null) {
            return null;
        }
        String method = line[0], path = line[1], branch = e.activeBranch().name();
        Look l = look(method, svc.host(), svc.port(), path, url == null ? svc.protocol() + "://" + svc.hostLabel() + path : url, branch);
        if (l.passedBy() != null) {
            passedBy = method + " " + Text.stripQuery(path) + ": " + l.passedBy();
        }
        if (l.file()) {
            return null;
        }
        boolean action = ActionEngine.isDestructiveOrMutating(method, path);
        ActionGateAuditLog log = e.actionGateAuditLog();
        ActionPolicy p = l.rule();
        if (p == null) {
            if (action && !(e.config().ignoreStatic && Text.isStaticPath(path, e.staticExts()))) {
                log.record(method, svc.host(), path, branch, true, ProxyEffect.PASS_NONE, "", "(không luật)", "Mặc định",
                        l.passedBy() == null ? "Không luật nào khớp, đi thẳng tới site" : "Thiết lập chung bỏ qua: " + l.passedBy(), null);
            }
            return null;
        }
        rules().recordHit(p.id(), method + " " + path + " (" + branch + ")");
        String why = ProxyGate.ID.equals(p.id()) ? "Thiết lập chặn chung" : "Luật: " + p.name();
        long seq = log.record(method, svc.host(), path, branch, action, l.effect(), p.id(), p.name(), p.scopeType().label, why, null);
        return switch (l.effect()) {
            case PASS_NONE -> null;
            case ALLOW_EXPLICIT -> new Engine.ProxyInterceptOutcome(l.effect(), null, "Cho qua: " + p.name(), p, seq);
            case BLOCK_DROP -> new Engine.ProxyInterceptOutcome(l.effect(), null, why, p, seq);
            case INTERCEPT_WAIT, HOLD_SPOOF -> new Engine.ProxyInterceptOutcome(l.effect(), p.buildSpoofResponse(), why, p, seq);
        };
    }

    /** {@link #look} in one sentence. */
    public String explain(String method, String host, String path, String branch) {
        Look l = look(method, host, path, branch);
        String past = l.passedBy() == null ? "" : ". Thiết lập chung bỏ qua: " + l.passedBy();
        if (l.rule() == null) {
            return "Sẽ đi thẳng tới site" + (past.isEmpty() ? ", không luật nào khớp" : past);
        }
        String by = ProxyGate.ID.equals(l.rule().id()) ? "thiết lập chung" : "luật \"" + l.rule().name() + "\"";
        return "Sẽ " + (l.file() ? "đi thẳng tới site, vì là file tĩnh" : words(l.effect()) + ", vì khớp " + by) + past;
    }

    /** The last request the general gate left alone because of what it is limited to, and why; "" = none yet. */
    public String passedBy() {
        return passedBy;
    }

    // ------------------------------------------------------------------ on and off
    /** Some rule stops requests at the Proxy. */
    public boolean on() {
        return rules().activeBlockingCount() > 0;
    }

    /** Off: every rule that stops requests rests, nothing is lost. On: they work again; with none of them, the general gate does. */
    public void turn(boolean on) {
        rules().pause(!on);
        if (on && !on()) {
            ProxyGate.write(rules(), ProxyGate.read(rules()).withOn(true));
        }
        saved(on ? "Đã bật chặn: " + ProxyGate.read(rules()).sentence() : "Đã tắt chặn, mọi request đi thẳng tới site. Các luật vẫn còn.", null);
    }

    // ------------------------------------------------------------------ one API, one branch
    /** The rule made for this API, alone or with others of the same path; null = it goes by what is meant for more. */
    public ActionPolicy of(ApiGroup g) {
        return g == null ? null : rules().all().stream().filter(p -> p.stage().appliesToProxy() && takes(g, p)).findFirst().orElse(null);
    }

    /** {@link #own}, or made from a request before anybody knew more than that there is a number in its path: /orders/{id} for /orders/77. */
    private boolean takes(ApiGroup g, ActionPolicy p) {
        if (own(g, p)) {
            return true;
        }
        if (!forOne(g.method(), g.host(), p) || PathMatch.segments(p.pathPattern()).size() != PathMatch.segments(Text.stripQuery(g.path())).size()) {
            return false;
        }
        ActionPolicy.Known k = rules().known(g.host(), g.path());
        return ActionPolicy.sameApi(g.path(), p.pathPattern(), k) && ActionPolicy.valuesOnly(g.path(), p.pathPattern(), k);
    }

    private static boolean forOne(String method, String host, ActionPolicy p) {
        return p.scopeType() == ScopeType.API_EXACT && p.methods().size() == 1 && p.methods().contains(method.toUpperCase(Locale.ROOT))
                && p.hostPattern().equalsIgnoreCase(host) && !p.pathPattern().isEmpty();
    }

    private boolean own(ApiGroup g, ActionPolicy p) {
        return own(g.method(), g.host(), g.path(), p);
    }

    private boolean own(String method, String host, String path, ActionPolicy p) {
        if (!forOne(method, host, p)) {
            return false;
        }
        ApiIndex.Named k = e.sameApi().known(host, path);
        if (k == null) {
            return ActionEngine.normalizePathTemplate(p.pathPattern()).equalsIgnoreCase(ActionEngine.normalizePathTemplate(path));
        }
        String mine = ApiIndex.common(k.template());
        ApiIndex.Named then = e.sameApi().known(host, p.pathPattern());
        return ApiIndex.common(p.pathPattern()).equalsIgnoreCase(mine) || then != null && ApiIndex.common(then.template()).equalsIgnoreCase(mine);
    }

    /** From now on this API goes this way, whatever the others say; null = by the others again. */
    public void api(ApiGroup g, ProxyEffect effect) {
        if (g == null) {
            return;
        }
        String called = Text.apiLabel(g.gid());
        if (effect != null) {
            own(g.method(), g.host(), g.path(), e.sameApi().template(g), g.gid(), called, effect);
            return;
        }
        List<ActionPolicy> gone = rules().all().stream().filter(p -> p.stage().appliesToProxy() && takes(g, p)).toList();
        List<ActionPolicy> shared = gone.stream().filter(p -> !own(g, p)).toList();
        String also = shared.isEmpty() ? "" : e.groups().stream().filter(x -> x.gid() != g.gid() && shared.stream().anyMatch(p -> takes(x, p)))
                .limit(5).map(x -> Text.apiLabel(x.gid())).collect(Collectors.joining(", "));
        rules().bulkDelete(gone.stream().map(ActionPolicy::id).toList(), "Đổi luật của " + called);
        saved(called + ": theo thiết lập chung" + (also.isEmpty() ? "." : ", cả " + also + " vì cùng một luật."), g.gid());
    }

    /**
     * From now on every request like this one goes this way, on the tree or not yet: /orders/77 and /orders/78 as well. What a number may be
     * the name of something in ({@code /step/1}) stays as it is.
     */
    public void call(String method, String host, String path, ProxyEffect effect) {
        String clean = Text.stripQuery(path), all = e.sameApi().spread(host, clean);
        own(method, host, clean, all, null, method.toUpperCase(Locale.ROOT) + " " + Text.shortPath(all, 60), effect);
    }

    private void own(String method, String host, String path, String template, Integer gid, String called, ProxyEffect effect) {
        List<String> mine = rules().all().stream().filter(p -> p.stage().appliesToProxy()
                && (own(method, host, path, p) || forOne(method, host, p) && p.pathPattern().equalsIgnoreCase(template))).map(ActionPolicy::id).toList();
        rules().bulkDelete(mine, "Đổi luật của " + called);
        if (effect != null) {
            rules().place(rule(id(method, host, template), "", ScopeType.API_EXACT, List.of(), host, PathMatchType.TEMPLATE, template, gid,
                    List.of(method.toUpperCase(Locale.ROOT)), effect));
        }
        saved(called + ": " + (effect == null ? "theo thiết lập chung" : words(effect)) + ".", gid);
    }

    /** The same rule on two computers has the same number, and a number of an API of another workspace is no other one's. */
    private static String id(String method, String host, String template) {
        try {
            byte[] of = MessageDigest.getInstance("SHA-256").digest((method + " " + host + " " + template)
                    .toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            return "api-" + HexFormat.of().formatHex(of, 0, 6);
        } catch (NoSuchAlgorithmException x) {
            throw new IllegalStateException(x);
        }
    }

    /** The rules of versions before that say how just this API is sent again: what it says itself counts now. */
    void forgetResend(ApiGroup g) {
        boolean any = false;
        for (ActionPolicy p : rules().all()) {
            if (!p.stage().appliesToReplay() || !own(g, p)) {
                continue;
            }
            any = true;
            if (p.stage().appliesToProxy() && p.proxyEffect() != ProxyEffect.PASS_NONE) {
                rules().upsert(p.atProxyOnly());
            } else {
                rules().delete(p.id(), "Đổi cách gửi lại của " + Text.apiLabel(g.gid()));
            }
        }
        if (any) {
            e.saveActionPolicies();
        }
    }

    /** What happens to the requests that change data in this branch and the ones in it, by a rule for just that branch; null = none. */
    public ProxyEffect branch(String branch) {
        ActionPolicy p = Text.blank(branch) ? null : rules().all().stream().filter(x -> x.enabled() && branchOnly(x, branch)).findFirst().orElse(null);
        return p == null ? null : p.proxyEffect();
    }

    private static boolean branchOnly(ActionPolicy p, String branch) {
        return p.scopeType() == ScopeType.BRANCH && p.stage().appliesToProxy() && p.targetBranches().size() == 1 && p.includeSubBranches() && p.pathPattern().isEmpty()
                && p.hostPattern().isEmpty() && !p.oldWay() && p.targetBranches().iterator().next().equalsIgnoreCase(Hierarchy.normalize(branch))
                && p.methods().equals(ActionEngine.ACTION_METHODS);
    }

    public void branch(String branch, ProxyEffect effect) {
        if (Text.blank(branch)) {
            return;
        }
        rules().bulkDelete(rules().all().stream().filter(p -> branchOnly(p, branch)).map(ActionPolicy::id).toList(), "Đổi luật của nhánh " + branch);
        if (effect != null) {
            rules().place(rule(null, "", ScopeType.BRANCH, List.of(branch), "", PathMatchType.WILDCARD, "", null, List.of("POST", "PUT", "PATCH", "DELETE"), effect));
        }
        saved("Nhánh '" + Hierarchy.normalize(branch) + "': " + (effect == null ? "theo thiết lập chung" : words(effect)) + ".", null);
    }

    static String words(ProxyEffect e) {
        return switch (e) {
            case INTERCEPT_WAIT -> "hỏi trước khi gửi";
            case HOLD_SPOOF -> "giữ lại, trình duyệt nhận 200 giả";
            case BLOCK_DROP -> "chặn hẳn";
            case ALLOW_EXPLICIT, PASS_NONE -> "đi thẳng tới site";
        };
    }

    private static ActionPolicy rule(String id, String name, ScopeType scope, Collection<String> branches, String host, PathMatchType how, String path,
            Integer gid, Collection<String> methods, ProxyEffect effect) {
        return new ActionPolicy(id, name, "", true, 0, scope, branches, true, host, how, path, gid, methods, Stage.PROXY_GATE, effect,
                ActionEngine.ActionMode.NONE, 200, null, null, "", 0, 0, "Menu", 0, "", 0);
    }

    // ------------------------------------------------------------------ the whole list
    /** "Giữ lại mọi API thao tác khi crawl" is a rule since V_16.22. */
    public boolean holdsActions() {
        ActionPolicy p = rules().findById(OldRules.HOLD_ID);
        return p != null && p.enabled();
    }

    public void holdActions(boolean on) {
        if (on) {
            rules().upsert(OldRules.hold());
        } else {
            rules().delete(OldRules.HOLD_ID, "Tắt giữ lại mọi API thao tác");
        }
        saved((on ? "Bật" : "Tắt") + " giữ lại mọi API thao tác.", null);
    }

    /** Changes the list and keeps it; {@code said} goes to the log. Returns the list as it was, for {@link #back}. */
    public String change(Consumer<ActionPolicyLedger> how, String said) {
        String was = rules().toJson();
        how.accept(rules());
        saved(said, null);
        return was;
    }

    public void back(String was) {
        rules().restore(was);
        saved("Đã trả các luật chặn về như trước.", null);
    }

    private void saved(String said, Integer gid) {
        e.saveActionPolicies();
        if (!Text.blank(said)) {
            e.log("Chặn: " + said, gid);
        }
    }
}
