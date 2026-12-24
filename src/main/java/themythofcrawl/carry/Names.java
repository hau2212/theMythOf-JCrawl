package themythofcrawl.carry;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;

/**
 * V_16.13 (P3): what the branches of both sides are called after the merge. A branch renamed on one side has its new name
 * everywhere; renamed on both sides, the main side's name stays.
 */
final class Names {
    final Renames mainNow;
    final Renames otherNow;
    private final Renames mainWas;
    private final Renames otherWas;
    /** Branches both had that were deleted since, by the id they have on that side. */
    final Set<Long> goneHere = new HashSet<>();
    /** Deleted on the other side; ids of the main side. */
    final Set<Long> goneThere = new HashSet<>();

    private Names(Renames mainNow, Renames otherNow, Renames mainWas, Renames otherWas) {
        this.mainNow = mainNow;
        this.otherNow = otherNow;
        this.mainWas = mainWas;
        this.otherWas = otherWas;
    }

    /** Names of the branches that are still the same branch: an id is used again after everything was deleted. */
    private static Map<Long, String> still(Map<String, Object> was, Map<String, Object> now) {
        Map<Long, String> made = new HashMap<>();
        for (Object o : Json.list(was, "branches")) {
            made.put(Json.num(Prints.map(o), "id", 0), Json.str(Prints.map(o), "created", ""));
        }
        Map<Long, String> m = new LinkedHashMap<>();
        for (Object o : Json.list(now, "branches")) {
            Map<String, Object> b = Prints.map(o);
            long id = Json.num(b, "id", 0);
            if (Json.str(b, "created", "").equals(made.get(id))) {
                m.put(id, Json.str(b, "name", ""));
            }
        }
        return m;
    }

    /** {@code known} null: two workspaces with no common past, names are taken as they are. */
    static Names of(Map<String, Object> main, Map<String, Object> other, Merge.Known known) {
        if (known == null) {
            return new Names(Renames.none(), Renames.none(), Renames.none(), Renames.none());
        }
        Map<Long, String> mb = Renames.names(known.mainState());
        Map<Long, String> ob = Renames.names(known.otherState());
        Map<Long, String> mn = still(known.mainState(), main);
        Map<Long, String> on = still(known.otherState(), other);
        // names that already differed after the last merge (renamed on both sides then)
        Map<Long, String> obAsMain = new LinkedHashMap<>();
        ob.keySet().forEach(i -> obAsMain.put(i, mb.get(known.branches().get(i))));
        Renames before = Renames.between(ob, obAsMain);
        Map<Long, String> otherTo = new LinkedHashMap<>();
        Map<Long, String> mainTo = new LinkedHashMap<>();
        ob.forEach((i, was) -> {
            Long j = known.branches().get(i);
            String name = on.get(i);
            String mainWas = mb.get(j);
            String mainName = mn.get(j);
            if (name == null || mainWas == null || mainName == null) {
                return;
            }
            boolean renamedHere = !Hierarchy.normalize(mainName).equals(Hierarchy.normalize(mainWas));
            boolean renamedThere = !Hierarchy.normalize(name).equals(Hierarchy.normalize(was));
            String target = renamedThere && !renamedHere ? before.apply(name) : mainName;
            otherTo.put(i, target);
            mainTo.put(j, target);
        });
        // a branch that is gone on one side goes where the other side has it, with the parents renamed
        Renames m0 = Renames.between(mn, mainTo);
        Renames o0 = Renames.between(on, otherTo);
        Renames m1 = Renames.between(mb, mn);
        Set<Long> gh = new HashSet<>();
        Set<Long> gt = new HashSet<>();
        Map<Long, String> otherWas = new LinkedHashMap<>(otherTo);
        Map<Long, String> mainWas = new LinkedHashMap<>(mainTo);
        ob.forEach((i, was) -> {
            Long j = known.branches().get(i);
            if (otherTo.containsKey(i)) {
                return;
            }
            if (!mb.containsKey(j)) {                        // deleted here before the last merge
                gh.add(i);
                return;
            }
            String name = on.get(i);
            String mainName = mn.get(j);
            String target = mainName != null ? m0.apply(mainName) : name != null ? o0.apply(name) : m0.apply(m1.apply(mb.get(j)));
            otherWas.put(i, target);
            mainWas.put(j, target);
            if (name == null) {
                gt.add(j);
            } else {
                otherTo.put(i, target);
            }
            if (mainName == null) {
                gh.add(i);
            } else {
                mainTo.put(j, target);
            }
        });
        Set<Long> unknown = new HashSet<>();
        if (known.part()) {
            unknown.addAll(mb.keySet());
            unknown.addAll(mn.keySet());
            unknown.removeAll(known.branches().values());
        }
        Names n = new Names(Renames.between(mn, mainTo, unknown), Renames.between(on, otherTo), Renames.between(mb, mainWas, unknown),
                Renames.between(ob, otherWas));
        n.goneHere.addAll(gh);
        n.goneThere.addAll(gt);
        return n;
    }

    /** A name of the main side as it was at the last common moment, called what it is called after the merge. */
    String mainWas(String branch) {
        return mainWas.apply(branch);
    }

    String otherWas(String branch) {
        return otherWas.apply(branch);
    }

    void rewriteMainWas(Map<String, Object> state) {
        mainWas.rewriteState(state);
    }

    void rewriteOtherWas(Map<String, Object> state) {
        otherWas.rewriteState(state);
    }
}
