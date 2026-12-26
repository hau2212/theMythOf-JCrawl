package themythofcrawl.app;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
        boolean more = OldRules.load(rules(), policies, old, holds(c)) | OldRules.meant(rules(), c.oldLock);
        if ((more | cleaned(c) | c.oldLock != null) && keep) {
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
    /** What would become of this request; nothing is written down. {@code host} may have a port, {@code branch} null = the one being crawled. */
    public Look look(String method, String host, String path, String branch) {
        String h = Text.nz(host).trim();
        int colon = h.lastIndexOf(':'), port = colon > 0 && h.substring(colon + 1).matches("\\d{1,5}") ? Integer.parseInt(h.substring(colon + 1)) : 443;
        return look(Text.nz(method).trim().toUpperCase(Locale.ROOT), colon > 0 && !h.endsWith("]") ? h.substring(0, colon) : h, port, path,
                h.isEmpty() ? null : (port == 80 ? "http://" : "https://") + h + Text.nz(path), Text.blank(branch) ? e.activeBranch().name() : branch);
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
    public Change turn(boolean on) {
        List<ActionPolicy> was = rules().all();
        boolean had = on();
        rules().pause(!on);
        if (on && !on()) {
            ProxyGate.write(rules(), ProxyGate.read(rules()).withOn(true));
        }
        saved(on ? "Đã bật chặn: " + ProxyGate.read(rules()).sentence() : "Đã tắt chặn, mọi request đi thẳng tới site. Các luật vẫn còn.", null);
        return new Change(was, rules().all(), had);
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
        if (ApiIndex.common(p.pathPattern()).equalsIgnoreCase(mine) || then != null && ApiIndex.common(then.template()).equalsIgnoreCase(mine)) {
            return true;
        }
        if (!e.sameApi().common(host, path).equalsIgnoreCase(ActionEngine.normalizePathTemplate(p.pathPattern()))) {
            return false;
        }
        ActionPolicy on = p.copy();                       // "/orders/{id}" of a version before, and only /orders/78 is captured: not sure yet that 78 is a value
        on.setEnabled(true);
        return on.matches(null, host, method, path, null, rules().known(host, path));
    }

    /** From now on this API goes this way, whatever the others say; null = by the others again. */
    public Change api(ApiGroup g, ProxyEffect effect) {
        List<ActionPolicy> was = rules().all();
        if (g != null) {
            put(g, effect);
        }
        return new Change(was, rules().all(), null);
    }

    private void put(ApiGroup g, ProxyEffect effect) {
        String called = Text.apiLabel(g.gid());
        if (effect != null) {
            own(g.method(), g.host(), g.path(), e.sameApi().template(g), g.gid(), called, effect);
            saved(called + ": " + words(effect) + ".", g.gid());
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
     * From now on every request like these goes this way, on the tree or not yet: /orders/77 and /orders/78 as well. What a number may be the
     * name of something in ({@code /step/1}) stays as it is.
     *
     * @param of each with method, host and path
     */
    public Change calls(List<String[]> of, ProxyEffect effect) {
        List<String> named = new ArrayList<>();
        List<ActionPolicy> was = rules().all();
        for (String[] c : of) {
            String clean = Text.stripQuery(c[2]), all = e.sameApi().spread(c[1], clean), called = c[0].toUpperCase(Locale.ROOT) + " " + Text.shortPath(all, 60);
            own(c[0], c[1], clean, all, null, called, effect);
            named.add(called);
        }
        if (!named.isEmpty()) {
            saved((named.size() == 1 ? named.get(0) : named.size() + " request") + ": " + (effect == null ? "theo thiết lập chung" : words(effect)) + ".", null);
        }
        return new Change(was, rules().all(), null);
    }

    /** {@link #api} for many at once. */
    public Change apis(List<ApiGroup> of, ProxyEffect effect) {
        return change(r -> {
            Map<String, List<ActionPolicy>> single = r.all().stream().filter(p -> p.stage().appliesToProxy() && p.scopeType() == ScopeType.API_EXACT && p.methods().size() == 1)
                    .collect(Collectors.groupingBy(p -> key(p.methods().iterator().next(), p.hostPattern())));
            Set<String> gone = new LinkedHashSet<>();
            Map<String, ActionPolicy> fresh = new LinkedHashMap<>();
            for (ApiGroup g : of) {
                ActionPolicy p = effect == null ? null : made(g, effect);
                single.getOrDefault(key(g.method(), g.host()), List.of()).stream()
                        .filter(x -> p == null ? takes(g, x) : own(g, x) || x.pathPattern().equalsIgnoreCase(p.pathPattern())).forEach(x -> gone.add(x.id()));
                if (p != null) {
                    fresh.put(p.id(), p);
                }
            }
            r.bulkDelete(gone, "Đổi luật của " + of.size() + " API");
            if (!fresh.isEmpty()) {
                List<ActionPolicy> next = new ArrayList<>(fresh.values());
                r.all().stream().filter(p -> !fresh.containsKey(p.id())).forEach(next::add);
                r.put(next);
            }
        }, (of.size() == 1 ? Text.apiLabel(of.get(0).gid()) : of.size() + " API") + ": " + (effect == null ? "theo thiết lập chung" : words(effect)) + ".");
    }

    private static String key(String method, String host) {
        return (method + " " + host).toLowerCase(Locale.ROOT);
    }

    private void own(String method, String host, String path, String template, Integer gid, String called, ProxyEffect effect) {
        List<String> mine = rules().all().stream().filter(p -> p.stage().appliesToProxy()
                && (own(method, host, path, p) || forOne(method, host, p) && p.pathPattern().equalsIgnoreCase(template))).map(ActionPolicy::id).toList();
        rules().bulkDelete(mine, "Đổi luật của " + called);
        if (effect != null) {
            rules().place(rule(id(method, host, template), "", ScopeType.API_EXACT, List.of(), host, PathMatchType.TEMPLATE, template, gid,
                    List.of(method.toUpperCase(Locale.ROOT)), effect));
        }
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

    /** A rule that says how just this API is sent again. */
    boolean resendOf(ApiGroup g, ActionPolicy p) {
        return p.stage().appliesToReplay() && own(g, p);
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

    public Change branch(String branch, ProxyEffect effect) {
        List<ActionPolicy> was = rules().all();
        if (Text.blank(branch)) {
            return new Change(was, was, null);
        }
        rules().bulkDelete(rules().all().stream().filter(p -> branchOnly(p, branch)).map(ActionPolicy::id).toList(), "Đổi luật của nhánh " + branch);
        if (effect != null) {
            rules().place(rule(null, "", ScopeType.BRANCH, List.of(branch), "", PathMatchType.WILDCARD, "", null, List.of("POST", "PUT", "PATCH", "DELETE"), effect));
        }
        saved("Nhánh '" + Hierarchy.normalize(branch) + "': " + (effect == null ? "theo thiết lập chung" : words(effect)) + ".", null);
        return new Change(was, rules().all(), null);
    }

    /** The rule for just this branch and the ones in it, on or off; null = none. */
    public ActionPolicy ofBranch(String branch) {
        return rules().all().stream().filter(x -> branchOnly(x, branch)).findFirst().orElse(null);
    }

    static String words(ProxyEffect e) {
        return switch (e) {
            case INTERCEPT_WAIT -> "hỏi trước khi gửi";
            case HOLD_SPOOF -> "giữ lại, trình duyệt nhận 200 giả";
            case BLOCK_DROP -> "chặn hẳn";
            case ALLOW_EXPLICIT, PASS_NONE -> "đi thẳng tới site";
        };
    }

    /** The rule {@link #api} would make for this API. */
    public ActionPolicy made(ApiGroup g, ProxyEffect effect) {
        String t = e.sameApi().template(g);
        return rule(id(g.method(), g.host(), t), "", ScopeType.API_EXACT, List.of(), g.host(), PathMatchType.TEMPLATE, t, g.gid(),
                List.of(g.method().toUpperCase(Locale.ROOT)), effect);
    }

    /** The APIs on the tree this rule takes, as if each were called in the branch it is in. */
    public List<ApiGroup> fits(ActionPolicy p) {
        ActionPolicy on = p.copy();
        on.setEnabled(true);
        return e.groups().stream().filter(g -> on.matches(g.branch(), g.host(), g.method(), g.path(), g.gid(), rules().known(g.host(), g.path()))).toList();
    }

    /** No rule but the general setting stops anything, or would with the gate on: then the two are the same switch. */
    public boolean mainAlone() {
        return rules().all().stream().noneMatch(p -> !p.id().equals(ProxyGate.ID) && (p.stops() || p.paused()));
    }

    /** The general setting counts beside the rules; while the whole gate is off: it would. */
    public boolean mainOn() {
        ActionPolicy p = rules().findById(ProxyGate.ID);
        return p != null && (p.enabled() || p.paused() && !on()) || mainAlone();
    }

    public Change mainOn(boolean v) {
        boolean off = !on();
        return change(r -> {
            ProxyGate.write(r, ProxyGate.read(r).withOn(v && !off));
            if (off) {                                                             // comes on, or stays off, with the switch of all
                r.upsert(r.findById(ProxyGate.ID).resting(v));
            }
        }, "Thiết lập chặn chung: " + (v ? "bật" : "tắt") + ".");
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

    public Change holdActions(boolean on) {
        List<ActionPolicy> was = rules().all();
        if (on) {
            rules().upsert(OldRules.hold());
        } else {
            rules().delete(OldRules.HOLD_ID, "Tắt giữ lại mọi API thao tác");
        }
        saved((on ? "Bật" : "Tắt") + " giữ lại mọi API thao tác.", null);
        return new Change(was, rules().all(), null);
    }

    /** Changes the list and keeps it; {@code said} goes to the log. */
    public Change change(Consumer<ActionPolicyLedger> how, String said) {
        List<ActionPolicy> was = rules().all();
        how.accept(rules());
        Change c = new Change(was, rules().all(), null);
        if (!c.none()) {
            saved(said, null);
        }
        return c;
    }

    /** What one change did to the list, for taking it back. */
    public final class Change {
        private final Map<String, ActionPolicy> was, is;
        /** Not null: the whole gate was switched, and it was on or off before. */
        private final Boolean hadOn;

        private Change(List<ActionPolicy> was, List<ActionPolicy> is, Boolean hadOn) {
            this.was = byId(was);
            this.is = byId(is);
            this.hadOn = hadOn;
        }

        /** Nothing is other than before. */
        public boolean none() {
            return alike(was, is);
        }

        /** This change and the one made right after it, as one. */
        Change and(Change next) {
            return new Change(List.copyOf(was.values()), List.copyOf(next.is.values()), hadOn);
        }

        /** Takes back what this change did and nothing else; a rule that was changed again since then stays as it is, and false says so. */
        public boolean back() {
            Map<String, ActionPolicy> now = byId(rules().all()), then = new LinkedHashMap<>(now);
            if (alike(is, now)) {                                        // nothing happened in between
                rules().put(was.values().stream().map(p -> now.containsKey(p.id()) ? p.copy().hits(now.get(p.id())) : p.copy()).toList());
                saved("Đã trả các luật chặn về như trước.", null);
                return true;
            }
            boolean rest = now.values().stream().anyMatch(ActionPolicy::paused), all = true, asLeft = List.copyOf(now.keySet()).equals(List.copyOf(is.keySet()));
            Set<String> ids = new LinkedHashSet<>(was.keySet());
            ids.addAll(is.keySet());
            for (String id : ids) {
                ActionPolicy a = was.get(id), b = is.get(id), c = now.get(id);
                if (exact(a, b)) {
                    continue;
                }
                if (!same(b, c)) {
                    all = false;
                } else if (a == null) {
                    then.remove(id);
                } else {
                    ActionPolicy p = a.copy();
                    if (c != null) {
                        p.hits(c);
                    }
                    if (rest ? p.stops() : p.paused()) {              // on and off with the whole gate, as it is now
                        p.pause(rest);
                    }
                    then.put(id, p);
                }
            }
            if (hadOn != null) {
                then.replaceAll((id, p) -> {                             // all rest as before; what came since then goes with the gate
                    ActionPolicy a = was.get(id), copy = p.copy();
                    boolean pause = a != null && (a.stops() || a.paused()) ? a.paused() : !hadOn;
                    if (pause ? copy.stops() : copy.paused()) {
                        copy.pause(pause);
                    }
                    return copy.hits(p);
                });
            }
            List<String> before = List.copyOf(was.keySet());
            List<String> order = new ArrayList<>();
            if (asLeft) {
                before.stream().filter(then::containsKey).forEach(order::add);
                then.keySet().stream().filter(id -> !order.contains(id)).forEach(order::add);
            } else {
                now.keySet().stream().filter(then::containsKey).forEach(order::add);
                for (String id : then.keySet()) {
                    if (!order.contains(id)) {
                        int at = before.indexOf(id) - 1;
                        while (at >= 0 && !order.contains(before.get(at))) {
                            at--;
                        }
                        order.add(at < 0 ? 0 : order.indexOf(before.get(at)) + 1, id);
                    }
                }
            }
            rules().put(order.stream().map(then::get).toList());
            saved("Đã trả các luật chặn về như trước.", null);
            return all;
        }
    }

    private static boolean same(ActionPolicy a, ActionPolicy b) {
        return a == null ? b == null : a.same(b);
    }

    /** {@link #same}, and both rest with the gate or neither does. */
    private static boolean exact(ActionPolicy a, ActionPolicy b) {
        return same(a, b) && (a == null || a.paused() == b.paused());
    }

    private static boolean alike(Map<String, ActionPolicy> a, Map<String, ActionPolicy> b) {
        return List.copyOf(a.keySet()).equals(List.copyOf(b.keySet())) && a.values().stream().allMatch(p -> exact(p, b.get(p.id())));
    }

    private static Map<String, ActionPolicy> byId(List<ActionPolicy> l) {
        Map<String, ActionPolicy> m = new LinkedHashMap<>();
        l.forEach(p -> m.put(p.id(), p));
        return m;
    }

    private void saved(String said, Integer gid) {
        e.saveActionPolicies();
        if (!Text.blank(said)) {
            e.log("Chặn: " + said, gid);
        }
    }
}
