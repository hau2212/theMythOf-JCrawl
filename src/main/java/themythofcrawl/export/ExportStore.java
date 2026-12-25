package themythofcrawl.export;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import themythofcrawl.core.Json;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectStore;

/**
 * V_16.18: the designs of files of one project, on this machine: those that are there from the start, as the user left them, and the user's own.
 * What was changed by hand in the last file is kept with them, for the next one. Reading and writing is for a background thread.
 */
public final class ExportStore {
    public static final String FILE = "mau-xuat.json";

    /**
     * @param own  made by the user, it can be deleted
     * @param base what the design of the project was when this one was changed, "" = it does not come from the project, {@link #SAME} = nobody
     *             changed anything about it, so it goes on following the project, the team and the next versions, {@link #EDITS} and what the team
     *             had changed by hand = only rows and cells were changed, sheets and columns go on following
     * @param used when a file was made with it, 0 = never
     */
    public record Kept(ExportSpec spec, ExportEdits edits, boolean own, String base, long used) {
    }

    private static final String SAME = "=", EDITS = "s:";

    private final Path file;
    /** V_16.20: what the team uses, read anew each time. */
    private final Supplier<SharedDesigns> team;
    private SharedDesigns shared;
    private Map<String, Kept> kept;
    /** V_16.20: sets of several files the user changed or made. */
    private final Map<String, ExportSet> sets = new LinkedHashMap<>();
    /** When each was changed last, a set under "set " and its id. */
    private final Map<String, Long> times = new LinkedHashMap<>();
    /** The user's own that were deleted, and what they were like: the same does not come back from another computer. */
    private final Map<String, String> gone = new LinkedHashMap<>();
    private final ProjectStore project;
    private CarriedDesigns.Came came = CarriedDesigns.Came.NOTHING;
    /** The file was there and could not be read: it was put aside under this name. */
    private String broken = "";

    public ExportStore(Path projectDir) {
        this(projectDir, null, () -> SharedDesigns.NONE);
    }

    private ExportStore(Path projectDir, ProjectStore project, Supplier<SharedDesigns> team) {
        file = projectDir.resolve(FILE);
        this.project = project;
        this.team = team;
    }

    /** With the designs of the team. */
    public static ExportStore of(ProjectStore store) {
        return new ExportStore(store.dir(), store, () -> SharedDesigns.of(store.records().values()));
    }

    public static List<ExportSpec> usual(ProjectConfig cfg) {
        List<ExportSpec> l = new ArrayList<>(List.of(ExportSpec.ask(), ExportSpec.report(), ExportSpec.team(cfg), ExportSpec.teamAsk()));
        l.addAll(ExportSpec.ofThisComputer());
        return l;
    }

    /** The way a design is without anything the user did, null = it is the user's own. */
    public static ExportSpec usual(String id, ProjectConfig cfg) {
        return usual(cfg).stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
    }

    /** Those from the start first, then the user's own by name. */
    public synchronized List<Kept> all(ProjectConfig cfg) {
        read();
        if (CarriedDesigns.waits(file.getParent())) {
            CarriedDesigns.Came c = CarriedDesigns.take(file.getParent(), this, project, cfg);
            came = new CarriedDesigns.Came(came.taken() + c.taken(), came.both() + c.both());
        }
        shared = team.get();
        List<Kept> l = new ArrayList<>();
        for (ExportSpec s : usual(cfg)) {
            Kept k = kept.get(s.id());
            SharedDesigns.Version v = shared.now(s.id());
            l.add(v != null ? follow(k, v) : k == null ? new Kept(s, ExportEdits.NONE, false, SAME, 0)
                    : k.base().equals(SAME) || k.base().startsWith(EDITS) ? new Kept(s, k.edits(), false, SAME, k.used()) : k);
        }
        List<Kept> more = new ArrayList<>();
        for (SharedDesigns.Version v : shared.now()) {
            if (usual(v.spec().id(), cfg) == null) {
                more.add(follow(kept.get(v.spec().id()), v));
            }
        }
        for (Kept k : kept.values()) {                                                   // no longer of the team: what the user changed is the user's own now
            if (usual(k.spec().id(), cfg) == null && shared.now(k.spec().id()) == null && (k.own() || !k.base().equals(SAME))) {
                more.add(new Kept(k.spec(), k.edits(), true, "", k.used()));
            }
        }
        more.stream().sorted(java.util.Comparator.comparing(k -> k.spec().name(), String.CASE_INSENSITIVE_ORDER)).forEach(l::add);
        return l;
    }

    /** What the user has of a design of the team. */
    private Kept follow(Kept k, SharedDesigns.Version v) {
        if (k == null || shared.any(k.spec(), k.edits()) || k.base().equals(SAME) && (k.own() || k.edits().none())) {
            return new Kept(v.spec(), v.edits(), k != null && k.own(), SAME, k == null ? 0 : k.used());
        }
        String b = k.base().equals(SAME) ? EDITS + SharedDesigns.mark(null, ExportEdits.NONE) : k.base();        // rows and cells were changed before there was one of the team
        return new Kept(b.startsWith(EDITS) ? v.spec() : k.spec(), k.edits(), k.own(), b, k.used());
    }

    /** As it is without anything this user did; a design of the user's own that is not shared: as it was kept. */
    public synchronized ExportDraft.State begins(String id, ProjectConfig cfg) {
        SharedDesigns.Version v = shared().now(id);
        ExportSpec s = v != null ? v.spec() : usual(id, cfg);
        return s == null ? null : new ExportDraft.State(s, v == null ? ExportEdits.NONE : v.edits());
    }

    /** As they were when the designs were read last: that is what the user sees. */
    public synchronized SharedDesigns shared() {
        if (shared == null) {
            shared = team.get();
        }
        return shared;
    }

    /** Whatever becomes of the one of the team: this one is the user's own and stays. */
    public synchronized void mine(String id, ProjectConfig cfg) {
        Kept k = get(id, cfg);
        ExportSpec from = usual(id, cfg);
        if (k != null && !(k.spec().equals(from) && k.edits().none())) {
            kept.put(id, new Kept(k.spec(), k.edits(), from == null, from == null ? k.base() : "", k.used()));
            write();
        }
    }

    public synchronized Kept get(String id, ProjectConfig cfg) {
        return all(cfg).stream().filter(k -> k.spec().id().equals(id)).findFirst().orElse(null);
    }

    /** The user changed something about it. */
    public static boolean mine(Kept k) {
        return !k.base().equals(SAME);
    }

    /** The sheets and columns of the project have changed since the user changed this one. */
    public static boolean behind(Kept k, ProjectConfig cfg) {
        return k.spec().id().equals(ExportSpec.TEAM) && !k.base().isEmpty() && !k.base().equals(SAME) && !k.base().equals(base(k.spec().id(), cfg));
    }

    /** The team uses another one than when the user changed this. */
    public static boolean behind(Kept k, SharedDesigns team) {
        SharedDesigns.Version v = team.now(k.spec().id());
        return v != null && !k.base().equals(SAME) && !k.base().equals(k.base().startsWith(EDITS) ? EDITS + SharedDesigns.mark(null, v.edits()) : SharedDesigns.mark(v.spec(), v.edits()));
    }

    private static String base(String id, ProjectConfig cfg) {
        return id.equals(ExportSpec.TEAM) ? Integer.toHexString(Json.write(ExportSpec.team(cfg).toMap()).hashCode()) : "";
    }

    /** Keeps it; one from the start that nobody changed anything about is not written down, so that it follows the project. */
    public synchronized Kept put(ExportSpec s, ExportEdits e, boolean used, ProjectConfig cfg) {
        read();
        Kept was = kept.get(s.id());
        ExportSpec from = usual(s.id(), cfg);
        SharedDesigns.Version v = shared().now(s.id());
        long at = used ? System.currentTimeMillis() : was == null ? 0 : was.used();
        boolean own = from == null && (v == null || was != null && was.own()), mine = was != null && !was.base().equals(SAME) && was.spec().equals(s);
        String base = v != null ? shared.any(s, e) ? SAME
                : shared.any(s, null) ? mine && was.base().startsWith(EDITS) && was.edits().equals(e) ? was.base() : EDITS + SharedDesigns.mark(null, v.edits())
                : mine && was.edits().equals(e) && !was.base().isEmpty() ? was.base() : SharedDesigns.mark(v.spec(), v.edits())
                : from == null ? "" : from.equals(s) ? SAME : mine ? was.base() : base(s.id(), cfg);
        ExportEdits keeps = v != null && !own && base.equals(SAME) ? ExportEdits.NONE : e;                       // those of the team are not the user's
        Kept k = new Kept(s, keeps, own, base, at);
        if (was == null || !CarriedDesigns.mark(was).equals(CarriedDesigns.mark(k))) {
            times.put(s.id(), System.currentTimeMillis());
        }
        gone.remove(s.id());
        if (!own && base.equals(SAME) && keeps.none() && at == 0) {
            kept.remove(s.id());
        } else {
            kept.put(s.id(), k);
        }
        write();
        return k;
    }

    public ExportSpec copy(ExportSpec s, String name) {
        return s.named("mau-" + UUID.randomUUID().toString().substring(0, 8), name);
    }

    public synchronized void remove(String id) {
        read();
        Kept k = kept.remove(id);
        if (k != null) {
            went(id, CarriedDesigns.mark(k));
            write();
        }
    }

    // ------------------------------------------------------------------ V_16.20: several files at once
    /** Those from the start first, then the user's own by name. */
    public synchronized List<ExportSet> sets() {
        read();
        List<ExportSet> l = new ArrayList<>();
        ExportSet.usual().forEach(s -> l.add(sets.getOrDefault(s.id(), s)));
        sets.values().stream().filter(ExportSet::own).sorted(java.util.Comparator.comparing(ExportSet::name, String.CASE_INSENSITIVE_ORDER)).forEach(l::add);
        return l;
    }

    /** One that is again as it was from the start is not written down. */
    public synchronized void put(ExportSet s) {
        read();
        boolean usual = s.equals(ExportSet.usual(s.id()));
        if (usual ? sets.remove(s.id()) != null : !s.equals(sets.put(s.id(), s))) {
            times.put(CarriedDesigns.SET + s.id(), System.currentTimeMillis());
            gone.remove(CarriedDesigns.SET + s.id());
            write();
        }
    }

    public synchronized void removeSet(String id) {
        read();
        ExportSet s = sets.remove(id);
        if (s != null) {
            went(CarriedDesigns.SET + id, CarriedDesigns.mark(s));
            write();
        }
    }

    private void went(String id, String mark) {
        times.remove(id);
        gone.put(id, mark);
        while (gone.size() > 100) {
            gone.remove(gone.keySet().iterator().next());
        }
    }

    // ------------------------------------------------------------------ V_16.20: carried to another computer and back, see CarriedDesigns
    /** What came from another computer since this was asked last. */
    public synchronized CarriedDesigns.Came came() {
        CarriedDesigns.Came c = came;
        came = CarriedDesigns.Came.NOTHING;
        return c;
    }

    static boolean follows(Kept k) {
        return k.base().equals(SAME) || k.base().startsWith(EDITS);
    }

    /** As it is written down, without what comes from the team or the project. */
    synchronized List<Kept> kept() {
        read();
        return List.copyOf(kept.values());
    }

    synchronized List<ExportSet> changedSets() {
        read();
        return List.copyOf(sets.values());
    }

    synchronized Kept raw(String id) {
        read();
        return kept.get(id);
    }

    synchronized ExportSet rawSet(String id) {
        read();
        return sets.get(id);
    }

    synchronized long time(String id) {
        read();
        return times.getOrDefault(id, 0L);
    }

    synchronized boolean gone(String id, String mark) {
        read();
        return mark.equals(gone.get(id));
    }

    /** {@code k} null = as it comes again. */
    synchronized void bring(String id, Kept k, long at) {
        read();
        if (k == null) {
            kept.remove(id);
        } else {
            kept.put(id, k);
        }
        times.put(id, at);
        gone.remove(id);
    }

    synchronized void bring(ExportSet s, long at) {
        read();
        if (s.equals(ExportSet.usual(s.id()))) {
            sets.remove(s.id());
        } else {
            sets.put(s.id(), s);
        }
        times.put(CarriedDesigns.SET + s.id(), at);
        gone.remove(CarriedDesigns.SET + s.id());
    }

    synchronized String free(String name) {
        String s = name;
        for (int i = 2;; i++) {
            String now = s;
            if (kept.values().stream().noneMatch(k -> k.spec().name().equalsIgnoreCase(now))) {
                return s;
            }
            s = name + " " + i;
        }
    }

    static Map<String, Object> map(Kept k) {
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("spec", k.spec().toMap());
        x.put("edits", k.edits().toMap());
        x.put("own", k.own());
        x.put("base", k.base());
        x.put("used", k.used());
        return x;
    }

    /** null = nothing that can be used. */
    static Kept kept(Map<String, Object> x) {
        ExportSpec s = ExportSpec.fromMap(Json.obj(x, "spec"));
        return s == null ? null : new Kept(s, ExportEdits.fromMap(Json.obj(x, "edits")), Json.bool(x, "own", true), Json.str(x, "base", ""), Json.num(x, "used", 0));
    }

    public synchronized String broken() {
        read();
        return broken;
    }

    private void read() {
        if (kept != null) {
            return;
        }
        kept = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            Map<String, Object> m = Json.parseObject(Files.readString(file, StandardCharsets.UTF_8));
            for (Object o : Json.list(m, "designs")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> x = o instanceof Map<?, ?> ? (Map<String, Object>) o : Map.of();
                Kept k = kept(x);
                if (k != null) {
                    kept.put(k.spec().id(), k);
                }
            }
            for (Object o : Json.list(m, "sets")) {
                @SuppressWarnings("unchecked")
                ExportSet s = o instanceof Map<?, ?> ? ExportSet.fromMap((Map<String, Object>) o) : null;
                if (s != null) {
                    sets.put(s.id(), s);
                }
            }
            Json.obj(m, "at").forEach((k, v) -> times.put(k, v instanceof Number n ? n.longValue() : 0L));
            Json.obj(m, "gone").forEach((k, v) -> gone.put(k, String.valueOf(v)));
        } catch (IOException | RuntimeException e) {
            // never written over: the user's own designs may still be in it
            Path aside = file.resolveSibling("mau-xuat.hong-" + System.currentTimeMillis() + ".json");
            try {
                Files.move(file, aside);
                broken = aside.getFileName().toString();
            } catch (IOException again) {
                broken = file.getFileName().toString();
            }
        }
    }

    synchronized void write() {
        if (!Files.isDirectory(file.getParent())) {
            return;                                               // the workspace was deleted meanwhile: it must not come back as a folder with one file
        }
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("designs", kept.values().stream().map(ExportStore::map).toList());
        all.put("sets", sets.values().stream().map(ExportSet::toMap).toList());
        all.put("at", times);
        all.put("gone", gone);
        ProjectStore.write(file, Json.pretty(all).getBytes(StandardCharsets.UTF_8));
    }
}
