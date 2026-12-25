package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import themythofcrawl.core.Audit;
import themythofcrawl.core.ExpectedAccess;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiVersion;
import themythofcrawl.model.BranchRule;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;

/**
 * V_16.21: a captured API keeps a line per role. This is what those lines take from the role when it changes: its login of now for the next
 * request, and its new name. EDT or any thread.
 */
final class RoleDesk {
    private final Engine e;

    RoleDesk(Engine e) {
        this.e = e;
    }

    /** The role this line stands for, as it is now; null = there is none any more, or it is the crawl account. */
    Role now(RoleResult r) {
        if (r.original()) {
            return null;
        }
        for (Role x : e.roles().all()) {
            if (x.name().equals(r.roleKey())) {
                return x;
            }
        }
        return null;
    }

    /** What the next request of this line is built with. */
    List<HeaderRule> rules(RoleResult r) {
        Role x = now(r);
        return x == null ? r.rules() : x.rules();
    }

    /** The answer that is kept next was got with these rules. */
    static void sentWith(RoleResult r, Role was, List<HeaderRule> rules) {
        r.setRules(rules);
        r.setEditedSince(false);
        if (was != null) {
            r.setStrippedAuth(was.strippedAuth());
        }
    }

    // ------------------------------------------------------------------ on and off
    int scope(Collection<String> roleNames, boolean enable, RoleScopes.Scope scope, Collection<?> targets, boolean applyExisting) {
        List<ApiGroup> affected = new ArrayList<>();
        if (scope == RoleScopes.Scope.GLOBAL) {
            e.roles().setEnabledByName(roleNames, enable);
            e.saveRoles();
            if (applyExisting) {
                affected.addAll(e.groups());
            }
        } else if (scope == RoleScopes.Scope.BRANCH) {
            List<BranchRule> rs = e.branchRules();
            for (Object t : targets) {
                rs = RoleScopes.withRule(rs, String.valueOf(t), roleNames, enable);
                if (applyExisting) {
                    affected.addAll(e.groupsUnder(String.valueOf(t)));
                }
            }
            e.branchRules(rs);
        } else {
            for (Object t : targets) {
                ApiGroup g = (ApiGroup) t;
                for (String n : roleNames) {
                    g.setRoleOverride(n, enable);
                }
                affected.add(g);
            }
        }
        int changed = 0;
        Set<ApiGroup> done = new HashSet<>();
        for (ApiGroup g : affected) {
            if (done.add(g) && e.syncRoles(g)) {
                changed++;
            }
        }
        String what = switch (scope) {
            case GLOBAL -> "cho mọi API";
            case BRANCH -> "ở nhánh " + String.join(", ", targets.stream().map(String::valueOf).toList());
            case API -> "cho " + targets.size() + " API";
        };
        e.log((enable ? "Bật" : "Tắt") + " vai trò " + String.join(", ", roleNames) + " " + what + ", " + changed + " API đã bắt đổi theo.", null);
        e.changes.structure();
        return changed;
    }

    private record Kept(java.util.Map<String, Boolean> own, List<RoleResult> results) {
    }

    /**
     * The way back to what is switched on now, with the answers of the roles that are switched off from here on. False = there is none any more:
     * another workspace is open, or a role has got another name.
     */
    java.util.function.BooleanSupplier back() {
        java.util.Map<String, Boolean> on = states();
        List<BranchRule> rules = e.branchRules();
        java.util.Map<ApiGroup, Kept> of = new java.util.IdentityHashMap<>();
        for (ApiGroup g : e.allGroups()) {
            of.put(g, new Kept(g.roleOverrides(), g.results()));
        }
        String place = e.workspaceLocation();
        return () -> {
            java.util.Map<String, Boolean> now = states();
            if (!java.util.Objects.equals(place, e.workspaceLocation()) || !now.keySet().equals(on.keySet())) {
                return false;
            }
            for (boolean b : new boolean[] {true, false}) {
                List<String> names = on.entrySet().stream().filter(x -> x.getValue() == b && now.get(x.getKey()) != b).map(java.util.Map.Entry::getKey).toList();
                if (!names.isEmpty()) {
                    e.roles().setEnabledByName(names, b);
                }
            }
            e.saveRoles();
            e.branchRules(rules);
            int n = 0;
            for (ApiGroup g : e.allGroups()) {
                n += back(g, of.get(g)) ? 1 : 0;
            }
            e.log("Hoàn tác bật, tắt vai trò, " + n + " API đổi lại như trước.", null);
            e.changes.structure();
            return true;
        };
    }

    private java.util.Map<String, Boolean> states() {
        java.util.Map<String, Boolean> m = new java.util.LinkedHashMap<>();
        e.roles().all().forEach(r -> m.put(r.name(), r.enabled()));
        return m;
    }

    /** What it had before comes back beside what it got since; {@code was} null = it was captured since. */
    private boolean back(ApiGroup g, Kept was) {
        boolean other = false;
        if (was != null) {
            synchronized (g) {
                if (!g.roleOverrides().equals(was.own)) {
                    g.clearRoleOverrides();
                    was.own.forEach(g::setRoleOverride);
                    other = true;
                }
                List<RoleResult> l = new ArrayList<>(g.results());
                Set<String> have = new HashSet<>();
                l.forEach(r -> have.add(r.roleKey()));
                for (RoleResult r : was.results) {
                    if (have.add(r.roleKey())) {
                        l.add(r);
                        other = true;
                    }
                }
                if (other) {
                    l.sort(java.util.Comparator.comparingInt(RoleResult::roleIndex));
                    g.setResults(l);
                }
            }
        }
        if (!e.syncRoles(g) && other) {
            Audit.recalc(g);
            e.touch(g);
        }
        return other;
    }

    // ------------------------------------------------------------------ another name
    /** Why a role cannot get this name, null = it can. {@code but} = the role that is to get it. */
    String wrongName(String name, String but) {
        String n = Text.nz(name).trim();
        if (n.isEmpty()) {
            return "Hãy đặt tên cho vai trò.";
        }
        if (n.equalsIgnoreCase(Role.ORIGINAL_LABEL) || n.equalsIgnoreCase(Role.ORIGINAL_PROFILE_NAME) || n.equalsIgnoreCase(Engine.CRAWL_ACCOUNT)) {
            return "Tên này dành cho tài khoản đang crawl.";
        }
        for (Role x : e.roles().all()) {
            if (x.name().equalsIgnoreCase(n) && !x.name().equals(but)) {
                return "Đã có vai trò tên " + x.name() + ".";
            }
        }
        return null;
    }

    /** Everything that was kept under the old name goes with the role. False = the name cannot be given. */
    boolean rename(String from, String name) {
        String to = Text.nz(name).trim();
        List<Role> all = e.roles().all();
        int at = -1;
        for (int i = 0; i < all.size(); i++) {
            at = all.get(i).name().equals(from) ? i : at;
        }
        if (at < 0 || to.equals(from) || wrongName(to, from) != null) {
            return false;
        }
        setAside(to);
        e.roles().update(at, all.get(at).withName(to));
        e.saveRoles();
        Set<ApiGroup> known = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        known.addAll(e.allGroups());
        int n = move(from, to);
        // an API that was being captured meanwhile may still have come with the old name; what the known ones have under it by then is somebody else's
        e.later(() -> {
            if (e.roles().all().stream().noneMatch(r -> r.name().equals(from))) {
                groups(e.allGroups().stream().filter(g -> !known.contains(g)).toList(), from, to);
            }
        });
        e.log("Đổi tên vai trò " + from + " thành " + to + ", " + n + " API đã bắt đi theo tên mới.", null);
        e.changes.structure();
        return true;
    }

    /**
     * What is still there of a role that was deleted gets another name before a role takes the name: two accounts never share their results.
     * Null = there is nothing of the kind.
     */
    String setAside(String name) {
        if (e.roles().all().stream().anyMatch(r -> r.name().equals(name)) || e.allGroups().stream().noneMatch(g -> has(g, name))) {
            return null;
        }
        String old = name + " (cũ)";
        for (int n = 2; wrongName(old, null) != null || left(old); n++) {
            old = name + " (cũ " + n + ")";
        }
        move(name, old);
        return old;
    }

    private boolean left(String name) {
        return e.allGroups().stream().anyMatch(g -> has(g, name));
    }

    private static boolean has(ApiGroup g, String role) {
        return g.results().stream().anyMatch(r -> role.equals(r.roleKey())) || g.seenBy(role) || g.roleOverrides().containsKey(role) || g.bugs().stream().anyMatch(b -> role.equals(b.role()));
    }

    /** Everything that is kept under one name goes under another. The APIs that had something of it. */
    int move(String from, String to) {
        e.branchRules(e.branchRules().stream().map(b -> new BranchRule(b.prefix(), renamed(b.roles(), from, to))).toList());
        ExpectedAccess right = e.expectedAccess();
        boolean told = false;
        for (ExpectedAccess.Rule x : right.rules()) {
            if (x.allowedRoles().contains(from)) {
                right.put(new ExpectedAccess.Rule(x.branchPrefix(), renamed(x.allowedRoles(), from, to), x.note()));
                told = true;
            }
        }
        if (told) {
            e.saveExpectedAccess();
        }
        if (from.equals(e.crawlRoleOverride())) {
            e.setCrawlRoleOverride(to);
        }
        return groups(e.allGroups(), from, to);
    }

    private int groups(java.util.Collection<ApiGroup> all, String from, String to) {
        boolean numbered = e.config().numberRolesInTab;
        int n = 0;
        for (ApiGroup g : all) {
            boolean other = false;
            synchronized (g) {
                for (RoleResult r : g.results()) {
                    if (from.equals(r.roleKey())) {
                        String shown = Text.displayRoleName(to, r.roleIndex(), numbered);
                        r.setTabName(tab(r.tabName(), r.roleName(), shown));
                        r.rename(to, shown);
                        other = true;
                    }
                }
                if (g.seenBy(from)) {
                    g.setSeenBy(renamed(g.seenBy(), from, to));
                    other = true;
                }
                Boolean own = g.roleOverrides().get(from);
                if (own != null) {
                    g.setRoleOverride(from, null);
                    g.setRoleOverride(to, own);
                    other = true;
                }
                for (BugMark b : g.bugs()) {
                    if (b.role().equals(from)) {
                        g.putBug(b.with(b.type(), b.severity(), b.status(), to, b.note()));
                        other = true;
                    }
                }
                List<ApiVersion> versions = new ArrayList<>();
                boolean old = false;
                for (ApiVersion v : g.versions()) {
                    boolean mine = from.equals(v.row()), sent = v.exchange() != null && from.equals(v.exchange().by());
                    versions.add(!mine && !sent ? v : new ApiVersion(v.id(), mine ? to : v.row(), v.why(), v.replacedMs(),
                            sent ? by(v.exchange(), to) : v.exchange()));
                    old |= mine || sent;
                }
                if (old) {
                    g.setVersions(versions);
                    other = true;
                }
                if (g.exchange() != null && from.equals(g.exchange().by())) {
                    g.setExchange(by(g.exchange(), to));
                    other = true;
                }
            }
            if (other) {
                Audit.recalc(g);
                e.touch(g);
                n++;
            }
        }
        return n;
    }

    private static String tab(String tab, String was, String shown) {
        String t = Text.nz(tab);
        return !Text.blank(was) && t.endsWith(was) ? t.substring(0, t.length() - was.length()) + shown : t;
    }

    private static Exchange by(Exchange x, String who) {
        return new Exchange(x.service(), x.method(), x.path(), x.request(), x.response(), x.status(), x.length(), x.timeMs(), who);
    }

    private static Set<String> renamed(Set<String> names, String from, String to) {
        Set<String> out = new LinkedHashSet<>();
        names.forEach(x -> out.add(Objects.equals(x, from) ? to : x));
        return out;
    }

    private static Map<String, Boolean> renamed(Map<String, Boolean> names, String from, String to) {
        Map<String, Boolean> out = new java.util.LinkedHashMap<>();
        names.forEach((k, v) -> out.put(k.equals(from) ? to : k, v));
        return out;
    }
}
