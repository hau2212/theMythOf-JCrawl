package themythofcrawl.app;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.21: deleting APIs so that it can be taken back exactly. Their files stay in the workspace for {@link #KEEP_MS}, or until
 * the workspace is closed; the state says that they are deleted, so they do not come back when JCrawl did not end normally.
 */
public final class Removals {
    public static final long KEEP_MS = 120_000;
    /** In the state of a workspace: numbers of deleted APIs whose files are still there. */
    public static final String STATE = "going";

    /** How one capture stands among the others of the same API. */
    private record Stand(boolean hidden, int foldedInto, List<String> foldedGave, int no, boolean pending, boolean dupPending, PlaceHint hint) {
        static Stand of(ApiGroup g) {
            return new Stand(g.hidden(), g.foldedInto(), g.foldedGave(), g.dupNo(), g.pending(), g.dupPending(), g.placeHint());
        }

        void put(ApiGroup g) {
            g.setHidden(hidden);
            g.setFolded(foldedInto, foldedGave);
            g.setDupNo(no);
            g.setPlaceHint(hint);
            g.setPending(pending);
            g.setDupPending(dupPending);
        }
    }

    /** {@code now} null = it was deleted; else it is left, and this is what the deletion made of it. */
    private record Was(ApiGroup g, Stand had, Stand now, Integer seenAs, List<Logbook.Line> log) {
    }

    /** What was remembered about the place of an API. */
    private record Place(String method, String host, String path, String place, boolean confirmed, Integer gid, Integer originGid, String originBranch,
                         String originAt, boolean pending, int deleted, String deletedAt) {
        static Place of(PlacementBook.Record r) {
            return new Place(r.method, r.host, r.path, r.place, r.placeConfirmed, r.gid, r.originGid, r.originBranch, r.originAt, r.pending, r.deleted,
                    r.deletedAt);
        }

        void put(PlacementBook.Record r, Place now) {
            if (now == null || Objects.equals(r.place, now.place)) {
                r.place = place;
                r.placeConfirmed = confirmed;
            }                                                // else it was edited since
            r.gid = gid;
            r.originGid = originGid;
            r.originBranch = originBranch;
            r.originAt = originAt;
            r.pending = pending;
            r.deleted = deleted;
            r.deletedAt = deletedAt;
        }
    }

    public static final class Done {
        private final List<Was> was = new ArrayList<>();
        private final Map<String, Place> places = new LinkedHashMap<>(), placesNow = new LinkedHashMap<>();
        private final Bundles bundles;
        private final long at;
        private boolean over;

        private Done(long at, Bundles bundles) {
            this.at = at;
            this.bundles = bundles;
        }

        /** How many captures went, the ones inside another line too. */
        public int size() {
            return gids().size();
        }

        private List<Integer> gids() {
            return was.stream().filter(w -> w.now == null).map(w -> w.g.gid()).toList();
        }
    }

    public static Set<Integer> of(Map<String, Object> state) {
        Set<Integer> out = new HashSet<>();
        for (Object o : state == null ? List.of() : Json.list(state, STATE)) {
            if (o instanceof Number n) {
                out.add(n.intValue());
            }
        }
        return out;
    }

    private final Engine e;
    private final Deque<Done> held = new ArrayDeque<>();
    java.util.function.LongSupplier clock = System::currentTimeMillis;

    Removals(Engine e) {
        this.e = e;
    }

    boolean alive(ApiGroup g) {
        synchronized (e) {
            return e.groups.get(g.gid()) == g || e.hidden.get(g.gid()) == g;
        }
    }

    /** V_16.14: the lines that were put into one of {@code gs} are the same API. */
    private List<ApiGroup> withLines(Collection<ApiGroup> gs) {
        Set<ApiGroup> all = new LinkedHashSet<>(gs);
        for (ApiGroup g : e.hiddenGroups()) {
            if (g.foldedInto() != 0 && all.contains(e.sameApi().lineOf(g))) {
                all.add(g);
            }
        }
        return new ArrayList<>(all);
    }

    /**
     * V_10.4 "Xóa API": a duplicate capture is simply removed; when a bản gốc is removed and other captures of the
     * same endpoint remain, the earliest one left becomes the new bản gốc (numbering 1, 2, 3 again).
     */
    int forGood(Collection<ApiGroup> gs, String note) {
        List<ApiGroup> all = withLines(gs);
        smart(all, note, false);
        return all.size();
    }

    private void smart(List<ApiGroup> all, String note, boolean keep) {
        Set<String> originKeys = new LinkedHashSet<>();
        for (ApiGroup g : all) {
            if (g.bookKey() != null && e.isOrigin(g)) {
                originKeys.add(g.bookKey());
            }
        }
        e.remove(all, note, keep);
        for (String key : originKeys) {
            e.copiesOf(key).stream().filter(c -> !all.contains(c)).min(Comparator.comparingInt(ApiGroup::dupNo).thenComparingInt(ApiGroup::gid))
                    .ifPresent(e::promoteToOrigin);
        }
    }

    /** The same, and {@link #undo} takes it back. */
    public Done remove(Collection<ApiGroup> gs, String note) {
        List<ApiGroup> all = withLines(gs).stream().filter(this::alive).toList();
        Done d = new Done(clock.getAsLong(), new Bundles(e));
        Map<ApiGroup, Was> was = new LinkedHashMap<>();
        synchronized (e) {
            Set<String> keys = new LinkedHashSet<>();
            all.forEach(g -> {
                was.put(g, new Was(g, Stand.of(g), null, e.seenGid.get(g.dedupKey()), e.logbook().of(g.gid())));
                if (g.bookKey() != null) {
                    keys.add(g.bookKey());
                }
            });
            keys.forEach(k -> {
                e.copiesOf(k).forEach(c -> was.putIfAbsent(c, new Was(c, Stand.of(c), Stand.of(c), null, List.of())));
                PlacementBook.Record r = e.book().get(k);
                if (r != null) {
                    d.places.put(k, Place.of(r));
                }
            });
            d.was.addAll(was.values().stream().filter(w -> w.now == null).toList());
            held.addLast(d);                                 // before they go: a save in between must know them
        }
        smart(all, note, true);
        synchronized (e) {
            was.values().stream().filter(w -> w.now != null).forEach(w -> d.was.add(new Was(w.g, w.had, Stand.of(w.g), null, List.of())));
            d.places.keySet().forEach(k -> d.placesNow.put(k, Place.of(e.book().get(k))));
        }
        return d;
    }

    /** Puts the APIs back as they were. 0 = too late, they are gone. */
    public int undo(Done d) {
        List<ApiGroup> back = new ArrayList<>();
        synchronized (e) {
            if (d.over || !held.remove(d)) {
                return 0;
            }
            d.over = true;
            for (Was w : d.was) {
                if (w.now == null) {
                    w.had.put(w.g);
                    e.edits().home(w.g);
                    e.putBack(w.g, w.seenAs);
                    e.logbook().restore(w.g.gid(), w.log);
                    back.add(w.g);
                } else if (alive(w.g) && Stand.of(w.g).equals(w.now)) {
                    w.had.put(w.g);                          // the next one was made the first for the time being
                    if (w.had.hidden != w.now.hidden) {
                        e.putBack(w.g, null);
                    }
                }
                e.touch(w.g);
            }
            d.bundles.back(back);
        }
        d.places.forEach((k, p) -> {
            p.put(e.book().ensure(k, p.method, p.host, p.path), d.placesNow.get(k));
            e.book().setPending(k, p.pending);
            Set<ApiGroup> known = new HashSet<>();
            d.was.forEach(w -> known.add(w.g));
            int no = e.copiesOf(k).stream().filter(known::contains).mapToInt(ApiGroup::dupNo).max().orElse(0);
            for (ApiGroup late : e.copiesOf(k).stream().filter(c -> !known.contains(c)).sorted(Comparator.comparingInt(ApiGroup::gid)).toList()) {
                late.setDupNo(++no);                         // captured while they were gone: one more of the same
                e.touch(late);
            }
        });
        e.book().event(PlacementBook.Action.REVERT, null, null, "", "", null, null, "hoàn tác xóa " + back.size() + " API");
        e.changes().structure();
        e.changes().status();
        e.log("Đã lấy lại " + back.size() + " API vừa xóa.", null);
        return back.size();
    }

    /** Whose time is over: their files go with the next save. {@code all}: the workspace is closed, emptied or read by somebody else now. */
    void expire(boolean all) {
        synchronized (e) {
            long now = clock.getAsLong();
            while (!held.isEmpty() && (all || Math.abs(now - held.peekFirst().at) >= KEEP_MS)) {
                Done d = held.removeFirst();
                d.over = true;
                e.deletedGids.addAll(d.gids());
            }
        }
    }

    /** The numbers of what can still be taken back. */
    List<Integer> gids() {
        synchronized (e) {
            return held.stream().flatMap(d -> d.gids().stream()).toList();
        }
    }

    /** Another workspace is open: nothing of this one can be taken back. */
    void drop() {
        synchronized (e) {
            held.forEach(d -> d.over = true);
            held.clear();
            e.edits().forget();
        }
    }
}
