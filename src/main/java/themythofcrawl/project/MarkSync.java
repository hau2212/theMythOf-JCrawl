package themythofcrawl.project;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch.Rule;

/**
 * V_16.14: the marks "this part of the path changes" of everybody in the project, one record per mark ({@link TeamMark}). Every
 * workspace remembers for itself what it knows of the team: opening another workspace is not "the user removed them all".
 */
final class MarkSync {
    /** One record has to fit into a cell of the team sheet (50,000 characters). */
    private static final int YES_MAX = 20_000;

    private final ProjectStore store;
    private final ProjectSync.Host host;
    /** Workspace -> record id -> what it knows, removed marks too. */
    private final Map<String, Map<String, TeamMark>> known = new TreeMap<>();
    /** How often the user had changed marks in a workspace the last time. */
    private final Map<String, Long> seen = new TreeMap<>();

    MarkSync(ProjectStore store, ProjectSync.Host host) {
        this.store = store;
        this.host = host;
    }

    static String id(Rule r) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(ApiIndex.id(r).getBytes(StandardCharsets.UTF_8));
            return SyncRecord.APIMARK + ":" + HexFormat.of().formatHex(h, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** "/api/users/{user}": how a mark is written for people. */
    static String text(Map<String, Object> data) {
        TeamMark m = TeamMark.of(data);
        return m.prefix() + "/" + String.join("{" + m.name() + "}", m.pieces());
    }

    void run(String me, Path ws) {
        if (ws == null || ws.getFileName() == null) {
            return;
        }
        String place = ws.getFileName().toString();
        Map<String, TeamMark> team = new TreeMap<>();
        for (SyncRecord r : store.records().values()) {
            if (SyncRecord.APIMARK.equals(r.type()) && !r.data().isEmpty()) {
                team.put(r.id(), TeamMark.of(r.data()));
            }
        }
        long changes = host.marksChanged();                  // first: a mark set meanwhile counts for the next time
        boolean byUser = !Long.valueOf(changes).equals(seen.get(place));
        Map<String, TeamMark> next = new TreeMap<>(known.getOrDefault(place, Map.of()));
        Set<String> odd = new TreeSet<>();
        if (host.marks(ws, mine -> together(mine, team, next, byUser, odd)) == null) {
            return;                                          // another workspace is open by now, or it still compares the old way
        }
        seen.put(place, changes);
        known.put(place, next);
        next.forEach((id, m) -> {
            Map<String, Object> data = m.toMap(YES_MAX);
            TeamMark t = team.get(id), sent = TeamMark.of(data);
            if (t == null ? m.alive() : !t.with(sent).equals(t)) {
                store.putLocal(new SyncRecord(id, SyncRecord.APIMARK, "", "", data, System.currentTimeMillis(), me, !m.alive(), 0L));
            }
        });
        if (!odd.isEmpty()) {
            store.log(me, "apimark", place, "Người khác giữ riêng: " + String.join(", ", odd));
        }
    }

    /** @param next what this workspace knew; what it knows afterwards */
    private static List<Rule> together(List<Rule> mine, Map<String, TeamMark> team, Map<String, TeamMark> next, boolean byUser, Set<String> odd) {
        Map<String, Rule> here = new LinkedHashMap<>();
        mine.forEach(r -> here.put(id(r), r));
        next.replaceAll((id, m) -> m.decided(here.get(id), byUser));
        here.forEach((id, r) -> next.computeIfAbsent(id, k -> TeamMark.blank(r).decided(r, true)));
        Map<String, Long> gen = new TreeMap<>();
        here.keySet().forEach(id -> gen.put(id, next.get(id).gen()));
        team.forEach((id, t) -> next.merge(id, t, TeamMark::with));
        here.replaceAll((id, r) -> next.get(id).gen() == gen.get(id) ? r                  // removed and made anew by the team: starts anew
                : new Rule(r.host(), r.prefix(), r.name(), r.pieces(), Set.of(), r.keep(), r.next(), r.all()));
        oneName(next, here);
        List<Rule> out = new ArrayList<>();
        Set<String> order = new java.util.LinkedHashSet<>(here.keySet());
        order.addAll(next.keySet());
        for (String id : order) {
            TeamMark m = next.get(id);
            if (m.alive()) {
                Rule was = here.get(id), now = m.rule(was == null ? Set.of() : was.yes());
                out.add(now);
                if (was != null) {
                    was.yes().stream().filter(now.keep()::contains).forEach(v -> odd.add(text(m.toMap(0)) + " " + v));
                }
            }
        }
        return out;
    }

    /** The same place under two names with a value in common is one mark, with the name that sorts first on every computer. */
    private static void oneName(Map<String, TeamMark> all, Map<String, Rule> here) {
        Map<String, List<String>> places = new TreeMap<>();
        all.forEach((id, m) -> {
            if (m.alive()) {
                places.computeIfAbsent(m.host() + " " + m.prefix().replaceAll("\\{[^/{}]*\\}", "{}") + "/" + String.join("{}", m.pieces()),
                        k -> new ArrayList<>()).add(id);
            }
        });
        for (List<String> l : places.values()) {
            l.sort(java.util.Comparator.comparing((String id) -> ApiIndex.id(all.get(id).rule(Set.of()))));
            for (int i = 0; i < l.size(); i++) {
                for (int j = i + 1; j < l.size(); j++) {
                    TeamMark a = all.get(l.get(i)), b = all.get(l.get(j));
                    Rule x = a.rule(Set.of()), y = b.rule(Set.of());
                    if (x.yes().stream().noneMatch(y.yes()::contains)) {
                        continue;
                    }
                    Set<String> yes = new TreeSet<>(x.yes()), keep = new TreeSet<>(x.keep()), after = new TreeSet<>(x.next());
                    yes.addAll(y.yes());
                    keep.addAll(y.keep());
                    yes.removeAll(keep);
                    after.addAll(y.next());
                    all.put(l.get(i), a.decided(new Rule(x.host(), x.prefix(), x.name(), x.pieces(), yes, keep, after, x.all() && y.all()), true));
                    all.put(l.get(j), b.decided(null, true));
                    Rule had = here.remove(l.get(j));
                    if (had != null) {                       // values that joined by themselves go along
                        here.merge(l.get(i), had, (p, q) -> {
                            Set<String> v = new TreeSet<>(p.yes());
                            v.addAll(q.yes());
                            return new Rule(p.host(), p.prefix(), p.name(), p.pieces(), v, p.keep(), p.next(), p.all());
                        });
                    }
                    l.remove(j);
                    i = -1;                                  // the mark has more values now: look again from the start
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------ disk
    Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        known.forEach((ws, l) -> {
            Map<String, Object> x = new LinkedHashMap<>();
            l.forEach((id, k) -> x.put(id, k.toMap(Integer.MAX_VALUE)));
            m.put(ws, x);
        });
        return m;
    }

    @SuppressWarnings("unchecked")
    void load(Map<String, Object> m) {
        known.clear();
        m.forEach((ws, l) -> {
            Map<String, TeamMark> x = known.computeIfAbsent(ws, k -> new TreeMap<>());
            if (l instanceof Map<?, ?> raw) {
                raw.forEach((id, k) -> {
                    if (k instanceof Map<?, ?> one) {
                        x.put(String.valueOf(id), TeamMark.of((Map<String, Object>) one));
                    }
                });
            }
        });
    }
}
