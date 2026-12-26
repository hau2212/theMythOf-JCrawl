package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.ApiTagCatalog.TagDef;
import themythofcrawl.model.QaItem;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.21: which API has which tag. All captures of one API have the same ones, and what is remembered about it too, so that a capture that comes
 * back has them. Everything done here can be taken back.
 */
public final class TagDesk {
    /**
     * One API with a tag, or one the page may call again by itself ({@code maybe}). {@code captures}: the ones there are, hidden ones too; none =
     * deleted, only what is remembered is left. {@code first}: the one the others are compared with. {@code after}: the actions it was called after.
     */
    public record Row(String key, String method, String host, String path, Set<String> tags, boolean maybe, List<ApiGroup> captures, ApiGroup first,
                      String branch, List<String> after, int again) {
    }

    private record Was(String key, boolean remembered, Map<ApiGroup, Boolean> maybe, List<ApiGroup> changed) {
    }

    /** What was done, for {@link #undo}. */
    public static final class Done {
        public final String id;
        public final boolean on;
        /** APIs it was done to. */
        public final int apis;
        private final List<Was> was;
        private boolean undone;

        private Done(String id, boolean on, List<Was> was) {
            this.id = id;
            this.on = on;
            this.apis = was.size();
            this.was = was;
        }
    }

    private static final String ALONE = "gid:";
    private final Engine e;

    TagDesk(Engine e) {
        this.e = e;
    }

    // ------------------------------------------------------------------ reading
    /** The key {@link #put} knows this API by. */
    public static String keyOf(ApiGroup g) {
        return Text.blank(g.bookKey()) ? ALONE + g.gid() : g.bookKey();
    }

    private List<ApiGroup> captures(String key) {
        if (key.startsWith(ALONE)) {
            return e.allGroups().stream().filter(g -> keyOf(g).equals(key)).toList();
        }
        return e.copiesOf(key);
    }

    /** Every API that has a tag, or may be one the page calls again by itself. */
    public List<Row> rows() {
        Map<String, List<ApiGroup>> all = new LinkedHashMap<>();
        for (ApiGroup g : e.allGroups()) {
            all.computeIfAbsent(keyOf(g), k -> new ArrayList<>()).add(g);
        }
        List<Row> out = new ArrayList<>();
        for (PlacementBook.Record r : e.book().records()) {
            List<ApiGroup> l = all.remove(r.key);
            row(r.key, r, l == null ? List.of() : l, out);
        }
        all.forEach((k, l) -> row(k, null, l, out));
        return out;
    }

    private void row(String key, PlacementBook.Record r, List<ApiGroup> l, List<Row> out) {
        Set<String> tags = new LinkedHashSet<>(r == null ? Set.of() : r.tags);
        boolean maybe = false;
        for (ApiGroup g : l) {
            tags.addAll(g.tags());
            maybe |= g.suspectedRefresh();
        }
        maybe &= !tags.contains(ApiTagCatalog.TAG_REFRESH);
        if (tags.isEmpty() && !maybe) {
            return;
        }
        ApiGroup o = l.isEmpty() ? null : r == null ? l.get(0) : e.originOf(key);
        ApiGroup g = o == null && !l.isEmpty() ? l.get(0) : o;
        Set<String> after = new LinkedHashSet<>(r == null ? List.of() : r.triggeredByActions);
        l.stream().map(ApiGroup::triggeredByAction).filter(s -> !Text.blank(s)).forEach(after::add);
        out.add(new Row(key, g == null ? Text.nz(r.method) : g.method(), g == null ? Text.nz(r.host) : g.host(), g == null ? Text.nz(r.path) : g.shownPath(), tags, maybe,
                List.copyOf(l), g, g == null ? Text.nz(r.place) : g.branch(), List.copyOf(after), r == null ? 0 : r.refreshCount));
    }

    /** JCrawl put it there for a reason that is still there: an open bug, a question, a note. */
    public static boolean needed(ApiGroup g, String id) {
        String k = ApiTagCatalog.normalizeId(id);
        return k.equals(ApiTagCatalog.TAG_BUG) ? g.openBugCount() > 0
                : k.equals(ApiTagCatalog.TAG_INFO) ? g.hasQa(QaItem.Kind.INFO) : k.equals(ApiTagCatalog.normalizeId(ApiTagCatalog.TAG_QA)) && g.hasQa(QaItem.Kind.QA);
    }

    // ------------------------------------------------------------------ changing
    /** Puts a tag on these APIs or takes it off. Null = nothing was to change. */
    public Done put(Collection<String> keys, String tag, boolean on) {
        if (Text.blank(tag)) {
            return null;
        }
        String id = ApiTagCatalog.normalizeId(tag);
        boolean again = ApiTagCatalog.TAG_REFRESH.equals(id);
        List<Was> was = new ArrayList<>();
        for (String key : new LinkedHashSet<>(keys)) {
            List<ApiGroup> l = captures(key), changed = new ArrayList<>();
            Map<ApiGroup, Boolean> maybe = new LinkedHashMap<>();
            boolean stays = !on && l.stream().anyMatch(g -> needed(g, id)), kept = !stays && e.book().setTag(key, id, on);
            for (ApiGroup g : l) {
                if (on ? g.addTag(id) : !needed(g, id) && g.removeTag(id)) {
                    changed.add(g);
                }
                if (again && on && g.suspectedRefresh()) {
                    maybe.put(g, true);
                    g.setSuspectedRefresh(false);
                }
            }
            if (kept || !changed.isEmpty() || !maybe.isEmpty()) {
                was.add(new Was(key, kept, maybe, changed));
                changed(key, id, on, l);
            }
        }
        return done(new Done(id, on, was));
    }

    /** These APIs are not called again by the page itself: JCrawl does not propose it any more. Null = it did not. */
    public Done notAgain(Collection<String> keys) {
        List<Was> was = new ArrayList<>();
        for (String key : new LinkedHashSet<>(keys)) {
            Map<ApiGroup, Boolean> maybe = new LinkedHashMap<>();
            for (ApiGroup g : captures(key)) {
                if (g.suspectedRefresh()) {
                    maybe.put(g, true);
                    g.setSuspectedRefresh(false);
                    e.touch(g);
                }
            }
            if (!maybe.isEmpty()) {
                was.add(new Was(key, false, maybe, List.of()));
            }
        }
        return done(new Done("", false, was));
    }

    private Done done(Done d) {
        if (d.was.isEmpty()) {
            return null;
        }
        saved();
        return d;
    }

    private void changed(String key, String id, boolean on, List<ApiGroup> l) {
        l.forEach(e::touch);
        PlacementBook.Record r = ApiTagCatalog.TAG_REFRESH.equals(id) ? e.book().get(key) : null;
        if (r != null) {
            e.book().event(PlacementBook.Action.TAG_REFRESH, key, r.gid, r.method, r.path, null, null, (on ? "Gắn" : "Gỡ") + " nhãn [Tải lại]");
        }
    }

    private void saved() {
        synchronized (e) {
            e.stateDirty = true;
        }
        e.changes().structure();
    }

    /** Puts everything of {@code d} back, once. Returns the APIs it was done to. */
    public int undo(Done d) {
        if (d.undone) {
            return 0;
        }
        d.undone = true;
        for (Was w : d.was) {
            if (w.remembered) {
                e.book().setTag(w.key, d.id, !d.on);
            }
            for (ApiGroup g : w.changed) {
                if (d.on) {
                    g.removeTag(d.id);
                } else {
                    g.addTag(d.id);
                }
            }
            w.maybe.forEach(ApiGroup::setSuspectedRefresh);
            changed(w.key, d.id, !d.on, captures(w.key));
        }
        saved();
        return d.apis;
    }

    // ------------------------------------------------------------------ the tags themselves
    /** A tag that was deleted, with what it was on. */
    public record Dropped(TagDef tag, int at, Done from) {
    }

    /** Deletes a tag and takes it off every API. Null = JCrawl needs this one. */
    public Dropped drop(String tag) {
        String id = ApiTagCatalog.normalizeId(tag);
        if (ApiTagCatalog.TAG_REFRESH.equals(id) || ApiTagCatalog.automatic(id)) {
            return null;
        }
        List<TagDef> all = e.tagCatalog().all();
        TagDef t = e.tagCatalog().byId(id);
        Done from = put(rows().stream().filter(r -> r.tags.contains(id)).map(Row::key).toList(), id, false);
        if (t != null) {
            e.tagCatalog().remove(id);
            e.saveTagCatalog();
        }
        return new Dropped(t, all.indexOf(t), from);
    }

    public void back(Dropped d) {
        if (d.tag != null && e.tagCatalog().byId(d.tag.id()) == null) {
            List<TagDef> all = e.tagCatalog().all();
            all.add(Math.min(Math.max(0, d.at), all.size()), d.tag);
            e.tagCatalog().set(all);
            e.saveTagCatalog();
        }
        if (d.from != null) {
            undo(d.from);
        }
    }
}
