package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionEngine.ActionMode;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.IdSwap;
import themythofcrawl.core.Resend;
import themythofcrawl.core.Text;
import themythofcrawl.core.ValueAt;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.PathMatchType;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.model.ActionPolicy.ScopeType;
import themythofcrawl.model.ActionPolicy.Stage;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;

/**
 * V_16.22: how an API that changes data is sent again when the object it is about may be gone. What was chosen for the API itself goes first, then the
 * rule of its branch, then the setting for all. All of it is saved: the choice with the API, the rules with the others ({@code ActionPolicyLedger}).
 * Also where a new object comes from: the API that makes it, and where its answer names it.
 */
public final class Resends {
    private final Engine e;

    Resends(Engine e) {
        this.e = e;
    }

    /** Another ID may take the place of the one in the request. */
    static boolean swaps(ActionMode m) {
        return m == ActionMode.AUTO_SMART || m == ActionMode.LIVE_ID_POOL || m == ActionMode.PRODUCER_RECREATE;
    }

    /** As it is written down; null = none, or a way that has nothing to do with sending again. */
    public static ActionMode mode(String name) {
        for (Resend r : Resend.values()) {
            if (r.mode.name().equalsIgnoreCase(Text.nz(name).trim())) {
                return r.mode;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ which way
    public ActionMode of(ApiGroup g) {
        ActionMode own = g == null ? null : g.actionModeOverride();
        return own != null ? own : others(g);
    }

    /** What counts for this API when nothing is chosen for itself. */
    public ActionMode others(ApiGroup g) {
        ActionPolicy p = g == null ? null : rule(g);
        return p != null ? p.replayMode() : e.config().actionMode;
    }

    /** The rule that says how this API is sent again; null = none does. */
    public ActionPolicy rule(ApiGroup g) {
        List<ActionPolicy> l = e.actionPolicyLedger().evaluateReplay(g.branch(), g.host(), g.method(), g.path(), g.gid(), e.config().actionMode).allMatched();
        return l.isEmpty() ? null : l.get(0);
    }

    /** The APIs with a way of their own. */
    public List<ApiGroup> own() {
        return e.groups().stream().filter(g -> g.actionModeOverride() != null).toList();
    }

    /** The rules that say how something is sent again, in their order. */
    public List<ActionPolicy> rules() {
        return e.actionPolicyLedger().all().stream().filter(p -> p.stage().appliesToReplay()).toList();
    }

    // ------------------------------------------------------------------ choosing
    /** What one choice changed, for taking it back. */
    public final class Change {
        private final Map<ApiGroup, ActionMode> was = new LinkedHashMap<>(), is = new LinkedHashMap<>();
        private GateRules.Change rules;
        /** What else was changed, each with its way back; false = it was changed again since. */
        private final List<BooleanSupplier> more = new ArrayList<>();

        public boolean none() {
            return was.isEmpty() && more.isEmpty() && (rules == null || rules.none());
        }

        private void to(ApiGroup g, Supplier<String> get, Consumer<String> put, String now) {
            String before = get.get();
            if (before.equals(now)) {
                return;
            }
            put.accept(now);
            e.touch(g);
            more.add(() -> {
                if (e.group(g.gid()) != g || !get.get().equals(now)) {
                    return false;
                }
                put.accept(before);
                e.touch(g);
                return true;
            });
        }

        /** What was changed again since stays; false = there was such a one. */
        public boolean back() {
            boolean all = rules == null || rules.none() || rules.back();
            for (Map.Entry<ApiGroup, ActionMode> x : was.entrySet()) {
                ApiGroup g = x.getKey();
                if (e.group(g.gid()) != g || g.actionModeOverride() != is.get(g)) {
                    all = false;
                    continue;
                }
                put(g, x.getValue());
            }
            for (BooleanSupplier b : more) {
                all &= b.getAsBoolean();
            }
            e.changes.structure();
            return all;
        }
    }

    private void put(ApiGroup g, ActionMode how) {
        g.setActionModeOverride(how);
        g.setActiveIdNote(null);
        e.touch(g);
    }

    /** These APIs go this way from now on; null = as all the others. A rule of a version before for just one of them says nothing any more. */
    public Change set(Collection<ApiGroup> of, ActionMode how) {
        Change c = new Change();
        ActionMode to = how == null || how == ActionMode.HOLD_AT_PROXY || how == ActionMode.INTERCEPT_WAIT ? null : how;
        List<ActionPolicy> theirs = rules().stream().filter(p -> of.stream().anyMatch(g -> e.gate().resendOf(g, p))).toList();
        if (!theirs.isEmpty()) {
            c.rules = drop(theirs);
        }
        for (ApiGroup g : of) {
            if (g.actionModeOverride() != to) {
                c.was.put(g, g.actionModeOverride());
                c.is.put(g, to);
                put(g, to);
            }
        }
        if (!c.none() && !of.isEmpty()) {
            e.changes.structure();
            e.log("Cách gửi lại của " + (of.size() == 1 ? Text.apiLabel(of.iterator().next().gid()) : of.size() + " API") + ": "
                    + (to == null ? "như mọi API" : Resend.of(to).label) + ".", of.size() == 1 ? of.iterator().next().gid() : null);
        }
        return c;
    }

    /**
     * All of one API at once.
     *
     * @param maker what makes a new object for it, chosen by hand; null = JCrawl looks for it
     * @param at    where the answer of {@code maker}, or of the one that is found, names the new object; "" = JCrawl finds it, null = as it is
     */
    public Change set(ApiGroup g, ActionMode how, ApiGroup maker, String at) {
        Change c = set(List.of(g), how);
        c.to(g, g::maker, g::setMaker, maker == null || maker == g ? "" : key(maker));
        ApiGroup used = maker(g);
        if (used != null && at != null) {
            c.to(used, used::newIdAt, used::setNewIdAt, at.trim());
        }
        if (!c.more.isEmpty()) {
            e.changes.structure();
            e.log("API tạo cho " + Text.apiLabel(g.gid()) + ": " + (used == null ? "chưa có" : Text.apiLabel(used.gid()) + " " + used.method() + " " + Text.shortPath(used.path(), 60)
                    + (used.newIdAt().isEmpty() ? "" : ", ID mới nằm ở " + used.newIdAt())) + ".", g.gid());
        }
        return c;
    }

    /** Back to the start: no rule stops anything, no API or branch has a way of its own, all are sent as they are. What makes a new object and the IDs stay. */
    public Change reset() {
        Change c = set(own(), null);
        GateRules.Change all = e.gate().change(themythofcrawl.core.ActionPolicyLedger::resetAllToNone, "Tắt mọi chặn, xóa các luật, mọi API được gửi y nguyên.");
        c.rules = c.rules == null ? all : c.rules.and(all);
        ActionMode had = e.config().actionMode;
        if (had != ActionMode.NONE) {
            mode(ActionMode.NONE);
            c.more.add(() -> {
                if (e.config().actionMode != ActionMode.NONE) {
                    return false;
                }
                mode(had);
                return true;
            });
        }
        return c;
    }

    private void mode(ActionMode m) {
        themythofcrawl.core.Config n = e.config().copy();
        n.actionMode = m;
        e.applyConfig(n);
    }

    /** Every API of this branch and the ones in it; null = as all the others. */
    public Change branch(String branch, ActionMode how) {
        String b = Hierarchy.normalize(branch);
        Change c = new Change();
        c.rules = e.gate().change(r -> {
            List<ActionPolicy> had = r.all().stream().filter(p -> forBranch(p, b)).toList();
            had.forEach(p -> quiet(r, p));
            if (how != null) {
                r.place(new ActionPolicy(null, "", "", true, 0, ScopeType.BRANCH, List.of(b), true, "", PathMatchType.WILDCARD, "", null,
                        List.of("POST", "PUT", "PATCH", "DELETE"), Stage.REPLAY_EXEC, ProxyEffect.PASS_NONE, how, 200, null, null, "", 0, 0, "Cài đặt", 0, "", 0));
            }
        }, "gửi lại API của nhánh " + b + ": " + (how == null ? "như mọi API" : Resend.of(how).label) + ".");
        e.changes.structure();
        return c;
    }

    private static boolean forBranch(ActionPolicy p, String b) {
        return p.stage().appliesToReplay() && p.scopeType() == ScopeType.BRANCH && p.targetBranches().size() == 1 && p.hostPattern().isEmpty() && p.pathPattern().isEmpty()
                && Hierarchy.same(p.targetBranches().iterator().next(), b);
    }

    /** The branch a rule is about, when that is all it is about; "" = something else. */
    public static String branchOf(ActionPolicy p) {
        String b = p.targetBranches().size() == 1 ? p.targetBranches().iterator().next() : "";
        return forBranch(p, b) ? b : "";
    }

    /** These rules say another way from now on. */
    public Change turn(Collection<ActionPolicy> of, ActionMode how) {
        Change c = new Change();
        c.rules = e.gate().change(r -> of.forEach(p -> {
            ActionPolicy now = r.findById(p.id());
            if (now != null) {
                r.upsert(now.resentBy(how));
            }
        }), "gửi lại theo " + of.size() + " luật: " + Resend.of(how).label + ".");
        e.changes.structure();
        return c;
    }

    /** These rules say nothing any more about sending again; what they do at the Proxy stays. */
    public Change remove(Collection<ApiGroup> apis, Collection<ActionPolicy> of) {
        Change c = set(apis, null);
        List<ActionPolicy> left = of.stream().filter(p -> {
            ActionPolicy now = e.actionPolicyLedger().findById(p.id());
            return now != null && now.stage().appliesToReplay();
        }).toList();
        if (!left.isEmpty() && c.rules == null) {
            c.rules = drop(left);
        } else if (!left.isEmpty()) {
            GateRules.Change first = c.rules, then = drop(left);
            c.rules = first.and(then);
        }
        e.changes.structure();
        return c;
    }

    private GateRules.Change drop(List<ActionPolicy> of) {
        return e.gate().change(r -> of.forEach(p -> quiet(r, p)), "");
    }

    private static void quiet(themythofcrawl.core.ActionPolicyLedger r, ActionPolicy p) {
        if (p.stage().appliesToProxy() && p.proxyEffect() != ProxyEffect.PASS_NONE) {
            r.upsert(p.atProxyOnly());
        } else {
            r.delete(p.id(), "Đổi cách gửi lại");
        }
    }

    // ------------------------------------------------------------------ what makes a new one
    /** How the API that makes something is written down with the one that needs it. */
    public static String key(ApiGroup maker) {
        return maker == null ? "" : maker.method().toUpperCase(Locale.ROOT) + " " + maker.host() + " " + Text.stripQuery(maker.path());
    }

    /** The API that was chosen by hand to make what this one uses up; null = none was, or it is not there any more. */
    public ApiGroup chosen(ApiGroup g) {
        String[] k = g.maker().split(" ", 3);
        if (k.length < 3) {
            return null;
        }
        ApiGroup like = null;
        String then = e.sameApi().common(k[1], k[2]);
        for (ApiGroup c : e.groups()) {
            if (c == g || c.bare() || !c.method().equalsIgnoreCase(k[0]) || !c.host().equalsIgnoreCase(k[1])) {
                continue;
            }
            String path = Text.stripQuery(c.path());
            if (path.equals(k[2])) {
                return c;
            }
            if (like == null && e.sameApi().common(c.host(), path).equalsIgnoreCase(then)) {
                like = c;                                                            // captured with another ID in front on this computer
            }
        }
        return like;
    }

    /** Null = JCrawl looks for it. Not itself: what uses an object up does not make one. */
    public void choose(ApiGroup g, ApiGroup maker) {
        String to = maker == g ? "" : key(maker);
        if (g.maker().equals(to)) {
            return;
        }
        g.setMaker(to);
        e.touch(g);
        e.changes.structure();
        e.log("API tạo cho " + Text.apiLabel(g.gid()) + ": " + (to.isEmpty() ? "JCrawl tự tìm." : Text.apiLabel(maker.gid()) + " " + maker.method() + " " + Text.shortPath(maker.path(), 60) + "."), g.gid());
    }

    /** The chosen one, else the one that was seen making such an object, else the only POST there is for its kind; null = none. */
    public ApiGroup maker(ApiGroup g) {
        ApiGroup own = chosen(g);
        return own != null ? own : found(g);
    }

    /** {@link #maker} without what was chosen. */
    public ApiGroup found(ApiGroup g) {
        IdSwap.Place p = e.actsOn(g);
        Integer known = e.actionEngine.producer(p);
        ApiGroup seen = known == null ? null : e.group(known);
        if (seen != null && seen.gid() != g.gid() && !seen.bare() && !Objects.equals(seen.bookKey(), g.bookKey())) {
            return seen;
        }
        if (p == null) {
            return null;
        }
        // seen, but only by its request: the workspace was opened again, or its answer did not name the new object
        Map<String, ApiGroup> makers = new LinkedHashMap<>();
        for (ApiGroup c : e.groups()) {
            String fam = "POST".equalsIgnoreCase(c.method()) && c.gid() != g.gid() && !c.bare() ? e.actionEngine.family(c.path()) : null;
            if (fam != null && e.actionEngine.creates(c.path(), fam)
                    && (p.family().isEmpty() ? p.noun().equals(IdSwap.noun(fam)) : fam.equalsIgnoreCase(p.family()))) {
                makers.putIfAbsent(fam.toLowerCase(Locale.ROOT), c);
            }
        }
        return makers.size() == 1 ? makers.values().iterator().next() : null;
    }

    /** Where the answer of this API names what it made; "" = JCrawl finds it. */
    public void toldAt(ApiGroup maker, String expr) {
        String to = Text.nz(expr).trim();
        if (maker.newIdAt().equals(to)) {
            return;
        }
        maker.setNewIdAt(to);
        e.touch(maker);
        e.changes.structure();
        e.log("ID mới của " + Text.apiLabel(maker.gid()) + " nằm ở: " + (to.isEmpty() ? "JCrawl tự tìm." : to), maker.gid());
    }

    String told(int gid) {
        ApiGroup g = e.group(gid);
        return g == null ? "" : g.newIdAt();
    }

    /**
     * The ID that this answer of {@code maker} has for {@code g}, as the next send will read it; null = it names none. POST /checkout answers
     * {"id":5,"orderId":91}: for /orders/{id} that is 91.
     */
    public String newId(ApiGroup g, ApiGroup maker, byte[] response) {
        return newId(g, maker, response, maker.newIdAt());
    }

    /** The same, if {@code at} were told to be the place; "" = none is. */
    public String newId(ApiGroup g, ApiGroup maker, byte[] response, String at) {
        String own = e.actionEngine.family(maker.path());
        if (!Text.blank(at)) {
            return ValueAt.id(response, at);
        }
        if (g != null) {
            IdSwap.Place p = e.actsOn(g);
            String its = p == null ? "" : p.family();
            if (!its.isEmpty() && !its.equalsIgnoreCase(own)) {
                String id = ActionEngine.namedId(response, its);
                if (id != null) {
                    return id;
                }
            }
        }
        return e.actionEngine.extractCreatedIdForFamily(response, own);
    }

    /** Makes a new object on the site with the crawl account and says its ID; null = nothing was made, or the answer does not say it. Slow. */
    String make(ApiGroup maker, ApiGroup g) {
        int consumerGid = g.gid();
        byte[] was = maker.bare() ? null : Blob.bytesOf(maker.origRequest());
        if (was == null) {
            return null;
        }
        String name = Text.apiLabel(maker.gid()) + " " + maker.method() + " " + maker.path();
        byte[] request = e.actionEngine.refreshUniqueFields(was);
        try {
            byte[] answer = e.bridge.send(maker.service(), request).response();
            Integer status = HttpBytes.statusCode(answer);
            if (answer == null || status == null || status < 200 || status >= 300) {
                e.log("Tạo trước: gọi " + name + " không được, " + (status == null ? "site không trả lời" : "site trả " + status) + ". Không có ID mới.", consumerGid);
                return null;
            }
            String id = newId(g, maker, answer);
            e.actionEngine.harvest(maker.method(), maker.path(), request, answer, status, maker.gid());
            e.log("Tạo trước: gọi " + name + (id != null ? ", site trả ID mới " + id + " cho " + Text.apiLabel(consumerGid)
                    : " được, nhưng " + (maker.newIdAt().isEmpty() ? "response không nói ID của bản ghi mới" : "response không có ID ở " + maker.newIdAt()) + ", nên không đổi ID."), consumerGid);
            return id;
        } catch (RuntimeException x) {
            e.log("Tạo trước: gọi " + Text.apiLabel(maker.gid()) + " bị lỗi: " + x, consumerGid);
            return null;
        }
    }

    /** Every POST and PUT that could make something, the most likely first. */
    public List<ApiGroup> makers(ApiGroup g) {
        ApiGroup likely = found(g);
        List<ApiGroup> out = new ArrayList<>();
        for (ApiGroup c : e.groups()) {
            if (c != g && !c.bare() && ("POST".equalsIgnoreCase(c.method()) || "PUT".equalsIgnoreCase(c.method()))) {
                out.add(c == likely ? 0 : out.size(), c);
            }
        }
        return out;
    }
}
