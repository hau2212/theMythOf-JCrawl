package themythofcrawl.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BranchRule;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;

/**
 * V_16.24: how far each branch is. An API is tested when every role that is on for it was sent and got an answer: 401 and 403 are answers,
 * "Không gửi được" is none. Static files, and APIs no role is on for, are not counted: there is nothing to send. Pure, any thread.
 */
public final class BranchProgress {
    /** {@code partly}: some of the roles were sent, not all of them. {@code files}: static files, on top of {@code total}. */
    public record Count(int total, int tested, int partly, int files) {
        public static final Count NONE = new Count(0, 0, 0, 0);

        Count plus(Count o) {
            return new Count(total + o.total, tested + o.tested, partly + o.partly, files + o.files);
        }

        public boolean done() {
            return total > 0 && tested == total;
        }

        /** "3/6"; "" = there is nothing to test, only the number of APIs is to be said. */
        public String share() {
            return total == 0 ? "" : tested + "/" + total;
        }

        /** What follows "6 API": ", 3 đã test"; with files, or APIs no role is on for, ", 3/6 đã test", the same as in the list. "" = nothing to say. */
        public String after(int apis) {
            return total == 0 ? "" : ", " + (total == apis ? String.valueOf(tested) : share()) + " đã test";
        }

        /** The whole sentence. */
        public String says() {
            if (total == 0) {
                return "";
            }
            StringBuilder b = new StringBuilder(done() ? (total == 1 ? "API này" : "Cả " + total + " API") : tested + " trong " + total + " API")
                    .append(" đã gửi bằng mọi vai trò đang bật");
            if (partly > 0) {
                b.append(", ").append(partly).append(" API mới gửi bằng vài vai trò");
            }
            if (files > 0) {
                b.append(". Không tính ").append(files).append(" file tĩnh");
            }
            return b.toString();
        }
    }

    public static final BranchProgress NOTHING = new BranchProgress(Map.of(), Map.of(), Count.NONE);

    private final Map<String, Count> own;
    private final Map<String, Count> with;
    private final Count all;

    private BranchProgress(Map<String, Count> own, Map<String, Count> with, Count all) {
        this.own = own;
        this.with = with;
        this.all = all;
    }

    /** The APIs right in this branch, by its {@link Hierarchy#key}. */
    public Count own(String key) {
        return own.getOrDefault(key, Count.NONE);
    }

    /** Those of the branches below it too; "" = every branch. */
    public Count with(String key) {
        return key.isEmpty() ? all : with.getOrDefault(key, Count.NONE);
    }

    /** Of the branches that are looked at, none = all of them; nothing is counted twice when one of them lies in another. */
    public Count of(Collection<String> branches, boolean deep) {
        if (branches.isEmpty()) {
            return all;
        }
        Map<String, String> of = new HashMap<>();
        branches.forEach(b -> of.putIfAbsent(Hierarchy.key(b), b));
        Count sum = Count.NONE;
        for (Map.Entry<String, String> b : of.entrySet()) {
            List<String> up = Hierarchy.levels(b.getValue());
            if (!deep) {
                sum = sum.plus(own(b.getKey()));
            } else if (up.subList(0, Math.max(0, up.size() - 1)).stream().noneMatch(x -> of.containsKey(Hierarchy.key(x)))) {
                sum = sum.plus(with(b.getKey()));
            }
        }
        return sum;
    }

    public static BranchProgress count(Collection<ApiGroup> groups, List<Role> roles, List<BranchRule> rules, Predicate<String> file) {
        Map<String, Count> own = new HashMap<>();
        Map<String, String> paths = new HashMap<>();
        Map<String, Set<String>> on = new HashMap<>();
        for (ApiGroup g : groups) {
            String key = Hierarchy.key(g.branch());
            paths.putIfAbsent(key, g.branch());
            Count c = one(g, roles, rules, file, on, key);
            own.merge(key, c, Count::plus);
        }
        Map<String, Count> with = new HashMap<>();
        Count all = Count.NONE;
        for (Map.Entry<String, Count> e : own.entrySet()) {
            for (String up : Hierarchy.levels(paths.get(e.getKey()))) {
                with.merge(Hierarchy.key(up), e.getValue(), Count::plus);
            }
            all = all.plus(e.getValue());
        }
        return new BranchProgress(own, with, all);
    }

    private static Count one(ApiGroup g, List<Role> roles, List<BranchRule> rules, Predicate<String> file, Map<String, Set<String>> on, String key) {
        if ("GET".equalsIgnoreCase(g.method()) && file.test(g.path())) {
            return new Count(0, 0, 0, 1);
        }
        Set<String> need = g.roleOverrides().isEmpty() ? on.computeIfAbsent(key, k -> names(roles, rules, g)) : names(roles, rules, g);
        int got = 0;
        for (RoleResult r : need.isEmpty() ? List.<RoleResult>of() : g.results()) {
            got += r.status() != null && !ResultState.ERROR.equals(r.state()) && need.contains(r.roleKey()) ? 1 : 0;
        }
        return need.isEmpty() ? Count.NONE : new Count(1, got >= need.size() ? 1 : 0, got > 0 && got < need.size() ? 1 : 0, 0);
    }

    private static Set<String> names(List<Role> roles, List<BranchRule> rules, ApiGroup g) {
        Set<String> out = new HashSet<>();
        RoleScopes.effective(roles, g.branch(), rules, g.roleOverrides()).forEach(i -> out.add(i.role().name()));
        return out;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof BranchProgress p && own.equals(p.own) && with.equals(p.with);
    }

    @Override
    public int hashCode() {
        return own.hashCode();
    }
}
