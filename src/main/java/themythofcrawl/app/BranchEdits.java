package themythofcrawl.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import themythofcrawl.core.ExpectedAccess;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.model.BranchRule;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.21: renaming and deleting a branch, and taking exactly that back. What hangs on the name of a branch goes along: its
 * APIs (the ones that are put aside too), remembered places, groups, kind, colour, the roles switched off for it, "Quyền mong đợi"
 * and the rules of the Proxy gate. The last two used to stay with the old name, so they no longer held for anything.
 */
public final class BranchEdits {
    /** {@code of} had one value and got another. */
    private record Was<T, V>(T of, V had, V got) {
    }

    /** The branch of an API, the ones it was in before, and what is said while it waits for a decision. */
    private record At(int id, String branch, List<String> earlier, PlaceHint hint) {
        static At of(ApiGroup g) {
            return new At(g.branchId(), g.branch(), g.placeHistory(), g.placeHint());
        }

        void put(ApiGroup g) {
            g.setBranch(id, branch);
            g.setPlaceHistory(earlier);
            g.setPlaceHint(hint);
        }
    }

    /** The branches in what is remembered about an API. */
    private record Known(String place, String origin, String found) {
        static Known of(PlacementBook.Record r) {
            return new Known(r.place, r.originBranch, r.lastFoundAt);
        }

        Known as(UnaryOperator<String> now) {
            return new Known(now.apply(place), now.apply(origin), now.apply(found));
        }

        void put(PlacementBook.Record r) {
            r.place = place;
            r.originBranch = origin;
            r.lastFoundAt = found;
        }
    }

    /** Everything that is kept by the name of a branch, as it stands. */
    private static final class Kept {
        final Map<String, String> types, colours;
        final Map<String, BranchRule> rules;
        final Map<String, ExpectedAccess.Rule> expected;
        final List<String> recent, pins;

        Kept(Engine e) {
            types = new LinkedHashMap<>(e.pathNodeTypes);
            colours = new LinkedHashMap<>(e.pathColors);
            rules = map(e.branchRules().stream().map(BranchRule::copy).toList(), BranchRule::prefix);
            expected = map(e.expectedAccess().rules(), ExpectedAccess.Rule::branchPrefix);
            recent = List.copyOf(e.recentDest);
            pins = e.pins().all();
        }

        private static <V> Map<String, V> map(List<V> l, Function<V, String> key) {
            Map<String, V> m = new LinkedHashMap<>();
            l.forEach(v -> m.put(Hierarchy.key(key.apply(v)), v));
            return m;
        }
    }

    public static final class Done {
        /** The branch before; and where its APIs are now. */
        public final String from, to;
        /** The new name had something already. */
        public final boolean merged;
        /** APIs of the branch that were in the crawl. */
        public final int apis;
        private final boolean deleted;
        private final Map<Branch, Integer> gone = new LinkedHashMap<>();
        private final List<Was<Branch, String>> names = new ArrayList<>();
        private final List<Was<ApiGroup, At>> places = new ArrayList<>();
        private final List<Was<PlacementBook.Record, Known>> remembered = new ArrayList<>();
        private final List<Was<GroupCluster, String>> groups = new ArrayList<>();
        private final List<Was<ActionPolicy, ActionPolicy>> gates = new ArrayList<>();
        private Kept before, after;
        private Bundles bundles;
        private Branch made;
        private int active, activeNow;
        /** Something was once found, or first captured, under the new name. */
        private boolean noted;
        private boolean over;
        private PlaceMoves.Done moved;
        private Removals.Done removed;

        private Done(String from, String to, boolean merged, int apis, boolean deleted) {
            this.from = from;
            this.to = to;
            this.merged = merged;
            this.apis = apis;
            this.deleted = deleted;
        }
    }

    private final Engine e;
    /** Branches that are no more, and the ones that took what was in them. */
    private final Map<Integer, Integer> went = new HashMap<>();

    BranchEdits(Engine e) {
        this.e = e;
    }

    /** Another workspace, or an empty one: the numbers of the branches start again. */
    void forget() {
        synchronized (e) {
            went.clear();
        }
    }

    /** {@code g} comes back while branches were renamed, joined or deleted: into its own under the name it has now, or the one that took it over. */
    void home(ApiGroup g) {
        synchronized (e) {
            Integer id = g.branchId();
            while (e.branch(id) == null && went.containsKey(id)) {
                id = went.get(id);
            }
            Branch b = e.branch(id) != null ? e.branch(id) : e.findOrCreateBranch(g.branch(), false);
            if (b.id() != g.branchId() || !b.name().equals(g.branch())) {
                g.setBranch(b.id(), b.name());
                e.dirtyGroups.add(g);
            }
        }
    }

    // ------------------------------------------------------------------ renaming
    /** True = something is called {@code to} already, besides what is in {@code from}: both become one. */
    public boolean taken(String from, String to) {
        Set<String> names = new LinkedHashSet<>(e.knownPaths());
        synchronized (e) {
            names.addAll(e.pathNodeTypes.keySet());
            names.addAll(e.pathColors.keySet());
        }
        e.hiddenGroups().forEach(g -> names.add(g.branch()));
        e.branchRules().forEach(r -> names.add(r.prefix()));
        e.expectedAccess().rules().forEach(r -> names.add(r.branchPrefix()));
        return names.stream().anyMatch(n -> Hierarchy.matchesPrefix(n, to) && !Hierarchy.matchesPrefix(n, from));
    }

    /** The branch and everything inside it gets another name, or another place in the tree. */
    public Done rename(String from, String to) {
        String o = Hierarchy.normalize(from), n = Hierarchy.normalize(to);
        UnaryOperator<String> now = p -> p != null && Hierarchy.matchesPrefix(p, o) ? Hierarchy.replacePrefix(p, o, n) : p;
        Done d;
        synchronized (e) {
            d = new Done(o, n, taken(o, n), e.groupsUnder(o).size(), false);
            d.before = new Kept(e);
            d.active = e.activeBranchId;
            Map<Integer, Branch> into = new LinkedHashMap<>();
            List<Branch> mine = e.branches.stream().filter(b -> Hierarchy.matchesPrefix(b.name(), o)).toList();
            for (Branch b : mine) {
                String had = b.name(), got = now.apply(had);
                Branch same = e.branches.stream().filter(x -> !mine.contains(x) && Hierarchy.same(x.name(), got)).findFirst().orElse(null);
                if (same == null) {
                    b.rename(got);
                    d.names.add(new Was<>(b, had, b.name()));
                } else {                                     // one branch, not two of one name
                    into.put(b.id(), same);
                    d.gone.put(b, e.branches.indexOf(b));
                }
            }
            e.branches.removeAll(d.gone.keySet());
            into.forEach((id, b) -> went.put(id, b.id()));
            if (into.containsKey(e.activeBranchId)) {
                e.activeBranchId = into.get(e.activeBranchId).id();
            }
            for (ApiGroup g : e.allGroups()) {
                At had = At.of(g);
                Branch there = into.get(had.id);
                PlaceHint h = had.hint;
                At got = new At(there == null ? had.id : there.id(), there == null ? now.apply(had.branch) : there.name(), had.earlier.stream().map(now).toList(),
                        h == null ? null : new PlaceHint(now.apply(h.old()), now.apply(h.found()), h.oldMissing(), h.deleted()));
                if (!got.equals(had)) {
                    d.places.add(new Was<>(g, had, got));
                    got.put(g);
                    e.dirtyGroups.add(g);
                }
            }
            named(d, o, now);
            for (GroupCluster cl : e.clusters) {
                if (Hierarchy.matchesPrefix(cl.branchPath(), o)) {
                    d.groups.add(new Was<>(cl, cl.branchPath(), now.apply(cl.branchPath())));
                    cl.setBranchPath(now.apply(cl.branchPath()));
                }
            }
            d.after = new Kept(e);
            d.activeNow = e.activeBranchId;
            e.stateDirty = true;
        }
        for (PlacementBook.Record r : e.book().records()) {
            Known had = Known.of(r), got = had.as(now);
            d.noted |= inside(d, had.place) || inside(d, had.origin) || inside(d, had.found);
            if (!got.equals(had)) {
                d.remembered.add(new Was<>(r, had, got));
            }
        }
        int places = e.book().renamePrefix(o, n);
        e.book().event(PlacementBook.Action.RENAME, null, null, "", "", o, n, places + " vị trí giữ chỗ cập nhật");
        for (ActionPolicy p : e.actionPolicyLedger().all()) {
            if (p.targetBranches().stream().anyMatch(b -> Hierarchy.matchesPrefix(b, o))) {
                ActionPolicy got = p.renamed(now);
                d.gates.add(new Was<>(p, p, got));
                gate(p, got);
            }
        }
        told();
        e.log("Đổi tên nhánh '" + o + "' thành '" + n + "' (đổi theo cả nhánh con).", null);
        return d;
    }

    /** Kinds, colours, roles switched off, expected roles, recent targets, pins. What the branch that was there already says is kept. */
    private void named(Done d, String o, UnaryOperator<String> now) {
        for (Map<String, String> m : List.of(e.pathNodeTypes, e.pathColors)) {
            Map<String, String> out = moved(m, o, now, UnaryOperator.identity(), (a, b) -> a);
            m.clear();
            m.putAll(out);
        }
        e.branchRules(new ArrayList<>(moved(Kept.map(e.branchRules(), BranchRule::prefix), o, now, r -> new BranchRule(now.apply(r.prefix()), r.roles()), (a, b) -> {
            Map<String, Boolean> roles = new LinkedHashMap<>(b.roles());
            roles.putAll(a.roles());
            return new BranchRule(a.prefix(), roles);
        }).values()));
        Map<String, ExpectedAccess.Rule> expected = moved(d.before.expected, o, now,
                r -> new ExpectedAccess.Rule(now.apply(r.branchPrefix()), r.allowedRoles(), r.note()), (a, b) -> a);
        if (!expected.equals(d.before.expected)) {
            e.expectedAccess().set(List.copyOf(expected.values()));
            e.saveExpectedAccess();
        }
        List<String> recent = e.recentDest.stream().map(now).distinct().toList();
        e.recentDest.clear();
        e.recentDest.addAll(recent);
        e.pins().renamed(now);
    }

    private static <V> Map<String, V> moved(Map<String, V> m, String o, UnaryOperator<String> now, UnaryOperator<V> as, java.util.function.BinaryOperator<V> both) {
        Map<String, V> out = new LinkedHashMap<>();
        m.forEach((k, v) -> {
            if (!Hierarchy.matchesPrefix(k, o)) {
                out.put(k, v);
            }
        });
        m.forEach((k, v) -> {
            if (Hierarchy.matchesPrefix(k, o)) {
                String to = Hierarchy.key(now.apply(k));
                out.put(to, out.containsKey(to) ? both.apply(out.get(to), as.apply(v)) : as.apply(v));
            }
        });
        return out;
    }

    private void told() {
        e.changes().structure();
        e.changes().status();
    }

    // ------------------------------------------------------------------ deleting
    /** The branch goes, with its APIs or with these moved to the branch above; so do the ones that are put aside. */
    public Done delete(String path, boolean withApis) {
        String o = Hierarchy.normalize(path), n = Hierarchy.depth(o) > 1 ? Hierarchy.parent(o) : Hierarchy.ROOT;
        List<ApiGroup> mine;
        Branch parent;
        Done d;
        synchronized (e) {
            mine = e.groupsUnder(o);
            d = new Done(o, n, true, mine.size(), true);
            d.before = new Kept(e);
            d.active = e.activeBranchId;
            d.bundles = new Bundles(e);
            for (Branch b : e.branches) {
                if (Hierarchy.matchesPrefix(b.name(), o)) {
                    d.gone.put(b, e.branches.indexOf(b));
                }
            }
            e.branches.removeAll(d.gone.keySet());
            boolean had = e.branchByName(n) != null;
            parent = e.findOrCreateBranch(n, d.gone.keySet().stream().anyMatch(b -> b.id() == d.active));
            d.made = had ? null : parent;
            d.gone.keySet().forEach(b -> went.put(b.id(), parent.id()));
            e.pathNodeTypes.keySet().removeIf(k -> Hierarchy.matchesPrefix(k, o));
            e.pathColors.keySet().removeIf(k -> Hierarchy.matchesPrefix(k, o));
            e.recentDest.removeIf(p -> Hierarchy.matchesPrefix(p, o));
            e.pins().gone(o);
            d.after = new Kept(e);
            d.activeNow = e.activeBranchId;
            e.stateDirty = true;
        }
        if (withApis) {
            List<ApiGroup> all = new ArrayList<>(mine);
            e.hiddenGroups().stream().filter(g -> Hierarchy.matchesPrefix(g.branch(), o)).forEach(all::add);
            d.removed = all.isEmpty() ? null : e.removals().remove(all, "xóa cả nhánh " + o);
        } else if (!mine.isEmpty()) {
            d.moved = e.moves().toParent(mine, parent, "nhánh " + o + " bị xóa, API chuyển lên nhánh cha");
        }
        synchronized (e) {
            for (ApiGroup g : e.hiddenGroups()) {
                if (Hierarchy.matchesPrefix(g.branch(), o) && g.branchId() != parent.id()) {
                    At got = new At(parent.id(), parent.name(), g.placeHistory(), g.placeHint());
                    d.places.add(new Was<>(g, At.of(g), got));
                    got.put(g);
                    e.dirtyGroups.add(g);
                }
            }
            e.clusters.removeIf(cl -> Hierarchy.matchesPrefix(cl.branchPath(), o));
        }
        told();
        e.log("Đã xóa nhánh '" + o + "'.", null);
        return d;
    }

    // ------------------------------------------------------------------ back
    /** Puts back what {@code d} changed, once; what was changed again since stays. False = too late for the deleted APIs. */
    public boolean undo(Done d) {
        synchronized (e) {
            if (d.over) {
                return true;
            }
            d.over = true;
            d.gone.keySet().forEach(b -> went.remove(b.id()));
            d.gone.forEach((b, i) -> e.branches.add(Math.min(i, e.branches.size()), b));
            d.names.stream().filter(w -> w.of.name().equals(w.got)).forEach(w -> w.of.rename(w.had));
            for (Was<ApiGroup, At> w : d.places) {
                if (e.removals().alive(w.of) && w.of.branch().equals(w.got.branch) && w.of.branchId() == w.got.id) {
                    new At(w.had.id, w.had.branch, At.of(w.of).earlier.equals(w.got.earlier) ? w.had.earlier : w.of.placeHistory(),
                            Objects.equals(w.of.placeHint(), w.got.hint) ? w.had.hint : w.of.placeHint()).put(w.of);
                    e.dirtyGroups.add(w.of);
                }
            }
            d.groups.stream().filter(w -> w.of.branchPath().equals(w.got)).forEach(w -> w.of.setBranchPath(w.had));
            if (e.activeBranchId == d.activeNow) {
                e.activeBranchId = d.active;
            }
            if (!d.deleted && !d.merged) {
                for (Branch b : e.branches) {                // made in the renamed branch since
                    if (d.names.stream().noneMatch(w -> w.of == b) && inside(d, b.name())) {
                        b.rename(home(d, b.name()));
                    }
                }
            }
            kept(d);
            e.stateDirty = true;
        }
        d.gates.stream().filter(w -> w.got.targetBranches().equals(targets(w.of.id()))).forEach(w -> gate(w.got, w.had));
        for (Was<PlacementBook.Record, Known> w : d.remembered) {
            Known at = Known.of(w.of);
            new Known(Objects.equals(at.place, w.got.place) ? w.had.place : at.place, Objects.equals(at.origin, w.got.origin) ? w.had.origin : at.origin,
                    Objects.equals(at.found, w.got.found) ? w.had.found : at.found).put(w.of);
        }
        boolean all = d.removed == null || e.removals().undo(d.removed) > 0;
        if (d.moved != null) {
            e.moves().undo(d.moved);
        }
        synchronized (e) {
            settle(d);
            if (d.bundles != null) {
                d.bundles.back(d.places.stream().map(Was::of).toList());
            }
        }
        e.book().event(PlacementBook.Action.REVERT, null, null, "", "", d.to, d.from, d.deleted ? "hoàn tác xóa nhánh" : "hoàn tác đổi tên nhánh");
        told();
        e.log((d.deleted ? "Đã lấy lại nhánh '" : "Đã trả lại tên nhánh '") + d.from + "'.", null);
        return all;
    }

    private void gate(ActionPolicy from, ActionPolicy to) {
        e.actionPolicyLedger().branches(to.id(), to.targetBranches(), from.rawName(), to.rawName());
    }

    private Set<String> targets(String id) {
        ActionPolicy p = e.actionPolicyLedger().findById(id);
        return p == null ? Set.of() : p.targetBranches();
    }

    /** Only there since the rename: nothing else had that name. */
    private static boolean inside(Done d, String path) {
        return path != null && Hierarchy.matchesPrefix(path, d.to) && !Hierarchy.matchesPrefix(path, d.from);
    }

    private static String home(Done d, String path) {
        return Hierarchy.replacePrefix(path, d.to, d.from);
    }

    /** One branch for each name, every API in one that exists and under its name; what came in since goes back with the branch. */
    private void settle(Done d) {
        Map<String, Branch> first = new LinkedHashMap<>();
        d.gone.keySet().forEach(b -> first.put(Hierarchy.key(b.name()), b));
        d.names.stream().map(Was::of).filter(e.branches::contains).forEach(b -> first.putIfAbsent(Hierarchy.key(b.name()), b));
        e.branches.forEach(b -> first.putIfAbsent(Hierarchy.key(b.name()), b));
        Map<Integer, Branch> into = new LinkedHashMap<>();
        e.branches.forEach(b -> into.put(b.id(), first.get(Hierarchy.key(b.name()))));
        for (ApiGroup g : e.allGroups()) {
            Branch b = into.containsKey(g.branchId()) ? into.get(g.branchId()) : first.get(Hierarchy.key(g.branch()));
            if (b == null) {
                b = e.findOrCreateBranch(g.branch(), false);
                first.put(Hierarchy.key(b.name()), b);
            }
            if (b.id() == g.branchId() && b.name().equals(g.branch())) {
                continue;
            }
            String old = g.branch();
            g.setBranch(b.id(), b.name());
            e.dirtyGroups.add(g);
            PlacementBook.Record r = g.bookKey() == null ? null : e.book().get(g.bookKey());
            if (r != null && !Hierarchy.same(old, b.name())) {
                String now = b.name();
                Known.of(r).as(p -> old.equals(p) ? now : p).put(r);
            }
        }
        if (!d.deleted && !d.merged && !d.noted) {
            e.book().records().forEach(r -> Known.of(r).as(p -> inside(d, p) ? home(d, p) : p).put(r));
        }
        Branch at = into.get(e.activeBranchId);
        e.activeBranchId = at == null ? e.branches.get(0).id() : at.id();
        e.branches.removeIf(b -> first.get(Hierarchy.key(b.name())) != b);
        if (d.made != null && e.activeBranchId != d.made.id() && e.allGroups().stream().noneMatch(g -> g.branchId() == d.made.id())) {
            e.branches.remove(d.made);
        }
    }

    private void kept(Done d) {
        UnaryOperator<String> home = k -> !d.deleted && !d.merged && inside(d, k) ? Hierarchy.key(home(d, k)) : k;
        back(e.pathNodeTypes, d.before.types, d.after.types, home, v -> v);
        back(e.pathColors, d.before.colours, d.after.colours, home, v -> v);
        Map<String, BranchRule> rules = Kept.map(e.branchRules(), BranchRule::prefix);
        back(rules, d.before.rules, d.after.rules, home, r -> inside(d, r.prefix()) ? new BranchRule(home(d, r.prefix()), r.roles()) : r);
        e.branchRules(new ArrayList<>(rules.values()));
        if (!d.before.expected.equals(d.after.expected)) {
            Map<String, ExpectedAccess.Rule> expected = Kept.map(e.expectedAccess().rules(), ExpectedAccess.Rule::branchPrefix);
            back(expected, d.before.expected, d.after.expected, home,
                    r -> inside(d, r.branchPrefix()) ? new ExpectedAccess.Rule(home(d, r.branchPrefix()), r.allowedRoles(), r.note()) : r);
            e.expectedAccess().set(List.copyOf(expected.values()));
            e.saveExpectedAccess();
        }
        if (e.recentDest.equals(d.after.recent)) {
            e.recentDest.clear();
            e.recentDest.addAll(d.before.recent);
        }
        e.pins().back(d.before.pins, d.after.pins, p -> !d.deleted && !d.merged && inside(d, p) ? home(d, p) : p);
    }

    /** {@code now} was {@code before}, became {@code after}, and may have been changed since: the later word counts. */
    private static <V> void back(Map<String, V> now, Map<String, V> before, Map<String, V> after, UnaryOperator<String> home, UnaryOperator<V> as) {
        Map<String, V> out = new LinkedHashMap<>(), since = new LinkedHashMap<>(now);
        since.entrySet().removeIf(x -> x.getValue().equals(after.get(x.getKey())));
        before.forEach((k, v) -> {
            if (now.containsKey(k) || !after.containsKey(k)) {
                out.put(k, v);
            }
        });
        since.forEach((k, v) -> {
            String to = home.apply(k);
            out.put(to, to.equals(k) ? v : as.apply(v));
        });
        now.clear();
        now.putAll(out);
    }
}
