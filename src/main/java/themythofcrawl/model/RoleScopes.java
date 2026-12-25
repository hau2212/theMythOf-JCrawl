package themythofcrawl.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Hierarchy;

/**
 * Which roles an API gets: the role's global Enabled flag, overridden by branch rules (a deeper
 * branch wins over its parents), overridden by the API's own overrides.
 */
public final class RoleScopes {
    public enum Scope { GLOBAL, BRANCH, API }

    /** A role enabled for one API, with its position in the global list. */
    public record Indexed(Role role, int index) {
    }

    private RoleScopes() {
    }

    public static Map<String, Boolean> states(List<Role> all, String branch, List<BranchRule> rules,
                                              Map<String, Boolean> overrides) {
        Map<String, Boolean> state = new LinkedHashMap<>();
        for (Role r : all) {
            state.put(r.name(), r.enabled());
        }
        List<BranchRule> matching = new ArrayList<>();
        for (BranchRule r : rules == null ? List.<BranchRule>of() : rules) {
            if (Hierarchy.matchesPrefix(branch, r.prefix())) {
                matching.add(r);
            }
        }
        matching.sort(Comparator.comparingInt(r -> Hierarchy.depth(r.prefix())));
        for (BranchRule rule : matching) {
            rule.roles().forEach((name, on) -> {
                if (state.containsKey(name)) {
                    state.put(name, on);
                }
            });
        }
        if (overrides != null) {
            overrides.forEach((name, on) -> {
                if (state.containsKey(name)) {
                    state.put(name, on);
                }
            });
        }
        return state;
    }

    public static List<Indexed> effective(List<Role> all, String branch, List<BranchRule> rules,
                                          Map<String, Boolean> overrides) {
        Map<String, Boolean> state = states(all, branch, rules, overrides);
        List<Indexed> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            if (Boolean.TRUE.equals(state.get(all.get(i).name()))) {
                out.add(new Indexed(all.get(i), i));
            }
        }
        return out;
    }

    /** Upsert a branch rule (copy-on-write list). */
    public static List<BranchRule> withRule(List<BranchRule> rules, String prefix, Collection<String> roleNames,
                                            boolean enable) {
        List<BranchRule> out = new ArrayList<>();
        BranchRule target = null;
        String clean = Hierarchy.normalize(prefix);
        for (BranchRule r : rules) {
            BranchRule c = r.copy();
            if (c.prefix().equalsIgnoreCase(clean)) {
                target = c;
            }
            out.add(c);
        }
        if (target == null) {
            target = new BranchRule(clean, Map.of());
            out.add(target);
        }
        for (String n : roleNames) {
            target.roles().put(n, enable);
        }
        return out;
    }

    /** Of the chosen branches those that say something: one inside another chosen branch follows it already, unless a rule of its own is against it. */
    public static List<String> needed(List<Role> all, List<BranchRule> rules, Collection<String> roleNames, boolean enable, Collection<?> branches) {
        List<String> paths = new ArrayList<>();
        branches.forEach(b -> paths.add(Hierarchy.normalize(String.valueOf(b))));
        paths.sort(Comparator.comparingInt((String b) -> Hierarchy.depth(b)));
        List<BranchRule> rs = rules;
        Set<String> chosen = new HashSet<>();
        List<String> out = new ArrayList<>();
        for (String b : paths) {
            List<String> up = Hierarchy.levels(b);
            boolean inside = up.subList(0, Math.max(0, up.size() - 1)).stream().anyMatch(x -> chosen.contains(Hierarchy.key(x)));
            if (!chosen.add(Hierarchy.key(b))) {
                continue;
            }
            if (inside) {
                Map<String, Boolean> now = states(all, b, rs, null);
                if (roleNames.stream().allMatch(n -> now.get(n) == null || now.get(n) == enable)) {
                    continue;
                }
            }
            rs = withRule(rs, b, roleNames, enable);
            out.add(b);
        }
        return out;
    }

    /** {@code answered}: of the lines that go, those the site has answered already. */
    public record Preview(int changed, int added, int removed, int answered) {
    }

    /** What applying a scope rule would change on the captured APIs (shown before applying). */
    public static Preview preview(List<Role> all, Collection<ApiGroup> groups, List<BranchRule> rules,
                                  Collection<String> roleNames, boolean enable, Scope scope,
                                  Collection<?> targets) {
        Set<String> names = new HashSet<>(roleNames);
        List<Role> roles = new ArrayList<>();
        for (Role r : all) {
            roles.add(scope == Scope.GLOBAL && names.contains(r.name()) ? r.withEnabled(enable) : r);
        }
        List<BranchRule> rs = new ArrayList<>(rules);
        Collection<ApiGroup> affected = groups;
        if (scope == Scope.BRANCH) {
            Set<String> in = new HashSet<>();
            for (Object t : targets) {
                rs = withRule(rs, String.valueOf(t), names, enable);
                in.add(Hierarchy.key(String.valueOf(t)));
            }
            Map<String, Boolean> inside = new HashMap<>();
            affected = groups.stream().filter(g -> inside.computeIfAbsent(g.branch(),
                    b -> Hierarchy.levels(b).stream().anyMatch(l -> in.contains(Hierarchy.key(l))))).toList();
        } else if (scope == Scope.API) {
            affected = targets.stream().map(t -> (ApiGroup) t).toList();
        }
        int changed = 0;
        int added = 0;
        int removed = 0;
        int answered = 0;
        Map<String, Map<String, Boolean>> at = new HashMap<>();
        for (ApiGroup g : affected) {
            Map<String, Boolean> state = at.get(g.branch());
            if (state == null) {
                state = states(roles, g.branch(), rs, null);
                at.put(g.branch(), state);
            }
            Map<String, Boolean> own = g.roleOverrides();
            if (scope == Scope.API) {
                names.forEach(n -> own.put(n, enable));
            }
            Set<String> after = new HashSet<>();
            for (Map.Entry<String, Boolean> e : state.entrySet()) {
                if (own.getOrDefault(e.getKey(), e.getValue())) {
                    after.add(e.getKey());
                }
            }
            Set<String> before = new HashSet<>();
            boolean other = false;
            for (RoleResult r : g.results()) {
                before.add(r.roleKey());
                if (!after.contains(r.roleKey())) {
                    other = true;
                    removed++;
                    answered += r.status() != null ? 1 : 0;
                }
            }
            for (String n : after) {
                if (!before.contains(n)) {
                    other = true;
                    added++;
                }
            }
            changed += other ? 1 : 0;
        }
        return new Preview(changed, added, removed, answered);
    }

    /** [(branch, APIs inside)] for every branch level holding captured APIs, in tree order. */
    public static List<Map.Entry<String, Integer>> branchCounts(Collection<ApiGroup> groups) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ApiGroup g : groups) {
            for (String level : Hierarchy.levels(g.branch())) {
                counts.merge(level, 1, Integer::sum);
            }
        }
        List<Map.Entry<String, Integer>> out = new ArrayList<>(counts.entrySet());
        out.sort((x, y) -> Hierarchy.key(x.getKey()).compareTo(Hierarchy.key(y.getKey())));
        return out;
    }
}
