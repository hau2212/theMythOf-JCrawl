package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Branch;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.model.Service;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.15: moving APIs to a branch, and taking exactly that back. {@link Engine#revert} goes one step back in the history of
 * each API, so an API that was in the target already, or was moved again since, went to a place it was never moved from.
 */
public final class PlaceMoves {
    /** How one API stood before the move. */
    private record Before(ApiGroup g, String branch, boolean pending, boolean dupPending, PlaceHint hint, String place, boolean confirmed,
                          boolean waits, Integer origin, String originBranch, String originAt, boolean hidden, int no) {
    }

    /** What a move did. {@code added}: the branches that did not exist before it, the deepest last. {@code path} null = each stayed where it was. */
    public static final class Done {
        public final String path;
        public final List<String> added;
        /** APIs that changed their branch (the others were there already). */
        public final int moved;
        private final List<Before> before;
        private final Bundles bundles;
        private boolean undone;
        /** What was hidden before is hidden again. */
        private boolean shows;
        /** The API that became the first one, null = that did not change. */
        private ApiGroup first;

        private Done(String path, List<String> added, int moved, List<Before> before, Bundles bundles) {
            this.path = path;
            this.added = added;
            this.moved = moved;
            this.before = before;
            this.bundles = bundles;
        }
    }

    private final Engine e;

    PlaceMoves(Engine e) {
        this.e = e;
    }

    /** The levels of {@code path} that no branch, API or remembered place has yet, the highest first. */
    public List<String> missing(String path) {
        Collection<String> known = e.knownPaths();
        return Hierarchy.levels(path).stream().filter(p -> !known.contains(p)).toList();
    }

    /** {@code type}: the kind of the new branch, null = as its name says. */
    public Done move(Collection<ApiGroup> gs, String path, String type, String note) {
        String clean = Hierarchy.normalize(path);
        List<String> added = missing(clean);
        Bundles bundles = new Bundles(e);
        List<Before> before = before(gs);
        int n = e.moveToPath(gs, clean, note);
        if (!added.isEmpty() && !Text.blank(type)) {
            e.setPathNodeType(clean, type);
        }
        return new Done(clean, added, n, before, bundles);
    }

    /** V_16.21: their branch is deleted: up into {@code to}. Whoever waits for a decision goes on waiting. */
    Done toParent(Collection<ApiGroup> gs, Branch to, String note) {
        Bundles bundles = new Bundles(e);
        List<Before> before = before(gs);
        return new Done(to.name(), List.of(), e.moveToBranch(gs, to.id(), PlacementBook.Action.MOVE, false, note, true), before, bundles);
    }

    /** V_16.21: they are where they belong; one that waits because it is there twice is kept as well. */
    public Done keep(Collection<ApiGroup> gs, String note) {
        Bundles bundles = new Bundles(e);
        List<Before> before = before(gs);
        return new Done(null, List.of(), e.confirm(gs, note), before, bundles);
    }

    /** V_16.21: out of the crawl, still in the list of what was found twice. */
    public Done hide(Collection<ApiGroup> gs, String note) {
        Bundles bundles = new Bundles(e);
        List<Before> before = before(gs);
        return new Done(null, List.of(), e.hide(gs, note), before, bundles);
    }

    /** V_16.21: back into the crawl. */
    public Done show(Collection<ApiGroup> gs) {
        Bundles bundles = new Bundles(e);
        List<Before> before = before(gs);
        Done d = new Done(null, List.of(), e.show(gs), before, bundles);
        d.shows = true;
        return d;
    }

    /** V_16.21: of every one of these APIs only the first capture stays in sight. {@link Done#moved}: how many others were hidden; null = it was so already. */
    public Done onlyFirst(Collection<String> keys, String note) {
        List<ApiGroup> first = new ArrayList<>(), rest = new ArrayList<>();
        for (String k : keys) {
            ApiGroup o = e.originOf(k);
            if (o == null) {
                continue;
            }
            if (o.hidden() || o.pending() || o.dupPending()) {
                first.add(o);
            }
            e.copiesOf(k).stream().filter(c -> c.gid() != o.gid() && !c.hidden()).forEach(rest::add);
        }
        if (first.isEmpty() && rest.isEmpty()) {
            return null;
        }
        Bundles bundles = new Bundles(e);
        List<ApiGroup> all = new ArrayList<>(first);
        all.addAll(rest);
        List<Before> before = before(all);
        e.show(first.stream().filter(ApiGroup::hidden).toList());
        e.confirm(first.stream().filter(ApiGroup::pending).toList(), "bản gốc");
        Done d = new Done(null, List.of(), rest.isEmpty() ? 0 : e.hide(rest, note), before, bundles);
        d.shows = true;
        return d;
    }

    /** V_16.21: {@code g} is the capture the others are compared with. Null = it is already, or that can not be. */
    public Done first(ApiGroup g) {
        if (g == null || e.isOrigin(g)) {
            return null;
        }
        Bundles bundles = new Bundles(e);
        List<Before> before = before(e.copiesOf(g.bookKey()));
        if (!e.promoteToOrigin(g)) {
            return null;
        }
        Done d = new Done(null, List.of(), 1, before, bundles);
        d.shows = true;
        d.first = g;
        return d;
    }

    private List<Before> before(Collection<ApiGroup> gs) {
        List<Before> before = new ArrayList<>();
        for (ApiGroup g : gs) {
            PlacementBook.Record r = Text.blank(g.bookKey()) ? null : e.book().get(g.bookKey());
            before.add(new Before(g, g.branch(), g.pending(), g.dupPending(), g.placeHint(), r == null ? null : r.place, r != null && r.placeConfirmed,
                    r != null && r.pending, r == null ? null : r.originGid, r == null ? null : r.originBranch, r == null ? null : r.originAt, g.hidden(), g.dupNo()));
        }
        return before;
    }

    /** Puts everything of {@code d} back, once. An API that was moved again or deleted since is left alone. */
    public int undo(Done d) {
        if (d.undone) {
            return 0;
        }
        d.undone = true;
        int n = 0;
        List<ApiGroup> back = new ArrayList<>();
        PlacementBook.Record led = d.first == null ? null : e.book().get(d.first.bookKey());
        boolean leads = led != null && led.originGid != null && led.originGid == d.first.gid();      // nobody chose another one since
        List<ApiGroup> in = d.before.stream().filter(b -> !b.hidden && b.g.foldedInto() == 0 && hidden(b.g)).map(Before::g).toList();
        List<ApiGroup> out = d.before.stream().filter(b -> d.shows && b.hidden && stayed(d, b) && e.group(b.g.gid()) == b.g).map(Before::g).toList();
        n += in.isEmpty() ? 0 : e.show(in);
        n += out.isEmpty() ? 0 : e.hide(out, "hoàn tác hiện lại");
        for (Before b : d.before) {
            ApiGroup g = b.g;
            if (leads && b.g.bookKey().equals(led.key)) {
                led.originGid = b.origin;
                g.setDupNo(b.no);
                n++;
            }
            if (!stayed(d, b) || e.group(g.gid()) != g && !(d.shows && b.hidden && hidden(g))) {
                continue;
            }
            if (!g.branch().equals(b.branch)) {
                e.moveToBranch(List.of(g), e.findOrCreateBranch(b.branch, false).id(), PlacementBook.Action.REVERT, false, "hoàn tác chuyển nhánh", false);
                g.popPlace();
                n++;
            }
            if (b.pending) {
                g.setPlaceHint(b.hint);
                g.setDupPending(b.dupPending);
                g.setPending(true);
            }
            PlacementBook.Record r = Text.blank(g.bookKey()) ? null : e.book().get(g.bookKey());
            if (r != null) {
                e.book().setPlace(g.bookKey(), b.place);
                e.book().setPending(g.bookKey(), b.waits);      // not as the API waits: of one that is there twice only the copy does
                r.placeConfirmed = b.confirmed;
                if (b.origin != null && b.origin.equals(r.originGid)) {
                    r.originBranch = b.originBranch;
                    r.originAt = b.originAt;
                }
            }
            back.add(g);
            e.touch(g);
        }
        d.bundles.back(back);
        for (int i = d.added.size() - 1; i >= 0; i--) {
            e.dropEmptyBranch(d.added.get(i));
        }
        e.changes().structure();
        return n;
    }

    private static boolean stayed(Done d, Before b) {
        return Hierarchy.same(b.g.branch(), d.path == null ? b.branch : d.path);
    }

    private boolean hidden(ApiGroup g) {
        synchronized (e) {
            return e.hidden.get(g.gid()) == g;
        }
    }

    // ------------------------------------------------------------------ remembered places
    /** V_16.21: keeps a place for an API nobody has captured yet. */
    public String remember(String method, Service s, String path, String place) {
        String m = Text.blank(method) ? "GET" : method.toUpperCase(Locale.ROOT), key = e.placeKey(m, s, path), at = Hierarchy.normalize(place);
        e.book().ensure(key, m, s.host(), path);
        e.book().setPlace(key, at);
        e.book().event(PlacementBook.Action.MANUAL, key, null, m, path, null, at, "");
        e.changes().structure();
        return key;
    }

    /** V_16.21: a place that was forgotten is remembered again, with all that was known about it. */
    public boolean back(PlacementBook.Record r) {
        if (!e.book().back(r)) {
            return false;
        }
        e.book().event(PlacementBook.Action.REVERT, r.key, r.gid, r.method, r.path, null, r.place, "hoàn tác quên giữ chỗ");
        e.changes().structure();
        return true;
    }
}
