package themythofcrawl.export;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import themythofcrawl.core.Json;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.SyncRecord;

/**
 * V_16.20 (A4): the designs of files, the sets of files and what was filled into the files of the client go along when a project is carried to
 * another computer. Nothing is lost: when both computers changed the same design the other one comes in beside the one that is here.
 * <p>
 * Every state of a design has a mark. A computer remembers the marks that left it or came to it; so one that was carried and then changed is newer
 * than the one it was, whatever the clocks say.
 */
public final class CarriedDesigns {
    /** In a .jcrawl file. */
    public static final String FILE = "mau-mang-theo.json";
    private static final String IN = "mau-den", SEEN = "mau-da-mang.json";
    private static final int REMEMBERED = 40;
    private static final String OTHER = " (máy kia)";
    private static final Object LOCK = new Object();

    enum Way { KEEP, TAKE, BOTH }

    private CarriedDesigns() {
    }

    /**
     * Which of two states counts.
     *
     * @param usual the mark of one that nobody changed
     * @param iSaw  the marks that came to or left this computer, {@code theySaw} the same of the other one
     */
    static Way way(String mine, String theirs, String usual, List<String> iSaw, List<String> theySaw, long myTime, long theirTime) {
        if (mine.equals(theirs)) {
            return Way.KEEP;
        }
        boolean i = iSaw.contains(theirs), they = theySaw.contains(mine);
        if (i && they) {
            return theirTime > myTime ? Way.TAKE : Way.KEEP;                              // back to one of before, on one of the two
        }
        if (i || they) {
            return i ? Way.KEEP : Way.TAKE;
        }
        return mine.equals(usual) ? Way.TAKE : theirs.equals(usual) ? Way.KEEP : Way.BOTH;
    }

    // ------------------------------------------------------------------ marks
    private static final String USUAL = SharedDesigns.mark(null, ExportEdits.NONE);

    static String mark(ExportStore.Kept k) {
        return SharedDesigns.mark(ExportStore.follows(k) ? null : k.spec(), k.edits());
    }

    static String mark(ExportSet s) {
        return SharedDesigns.mark(Json.write(SharedDesigns.sorted(s.toMap())));
    }

    private static String usual(ExportSet s) {
        ExportSet u = ExportSet.usual(s.id());
        return u == null ? "" : mark(u);
    }

    private static Path in(Path project, String name) {
        return project.resolve(ProjectStore.SYNC).resolve(name);
    }

    private static Map<String, List<String>> seen(Path project) {
        Map<String, List<String>> m = new TreeMap<>();
        Map<String, Object> f = read(in(project, SEEN));
        f.keySet().forEach(k -> m.put(k, Json.list(f, k).stream().map(String::valueOf).toList()));
        return m;
    }

    private static void saw(Map<String, List<String>> seen, String id, List<String> marks) {
        Set<String> s = new LinkedHashSet<>(seen.getOrDefault(id, List.of()));
        s.removeAll(marks);
        s.addAll(marks);
        List<String> l = new ArrayList<>(s);
        seen.put(id, l.subList(Math.max(0, l.size() - REMEMBERED), l.size()));
    }

    private static Map<String, Object> read(Path f) {
        try {
            return Files.isRegularFile(f) ? Json.parseObject(Files.readString(f, StandardCharsets.UTF_8)) : Map.of();
        } catch (IOException | RuntimeException e) {
            return Map.of();
        }
    }

    private static byte[] bytes(Object o) {
        return Json.write(o).getBytes(StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ going
    /** What the user changed or made here, null = nothing. */
    public static byte[] of(Path project) {
        ExportStore s = new ExportStore(project);
        Map<String, List<String>> seen = seen(project);
        List<Object> designs = new ArrayList<>(), sets = new ArrayList<>(), team = new ArrayList<>();
        Set<String> there = new LinkedHashSet<>();
        for (ExportStore.Kept k : s.kept()) {
            if (k.own() || !mark(k).equals(USUAL) || seen.containsKey(k.spec().id())) {
                there.add(k.spec().id());
                designs.add(entry(k.spec().id(), ExportStore.map(k), mark(k), s.time(k.spec().id()), seen));
            }
        }
        for (ExportSet x : s.changedSets()) {
            there.add(SET + x.id());
            sets.add(entry(SET + x.id(), x.toMap(), mark(x), s.time(SET + x.id()), seen));
        }
        for (String id : seen.keySet()) {                                                // changed once, and now as it comes again
            if (there.contains(id)) {
                continue;
            }
            ExportSet u = id.startsWith(SET) ? ExportSet.usual(id.substring(SET.length())) : null;
            if (u != null) {
                sets.add(entry(id, u.toMap(), mark(u), s.time(id), seen));
            } else if (!id.startsWith(SET) && ExportStore.usual(id, new ProjectConfig()) != null) {
                designs.add(entry(id, Map.of(), USUAL, s.time(id), seen));
            }
        }
        SharedDesigns.of(ProjectStore.stored(project).values()).last().forEach(r -> team.add(r.toMap()));
        Map<String, Object> fills = read(project.resolve(ClientFill.FILE));
        if (designs.isEmpty() && sets.isEmpty() && team.isEmpty() && fills.isEmpty()) {
            return null;
        }
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("designs", designs);
        all.put("sets", sets);
        all.put("fills", fills);
        all.put("team", team);
        return bytes(all);
    }

    static final String SET = "set ";

    private static Map<String, Object> entry(String id, Map<String, Object> what, String mark, long at, Map<String, List<String>> seen) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("mark", mark);
        m.put("at", at);
        m.put("was", seen.getOrDefault(id, List.of()));
        m.put("is", what);
        return m;
    }

    /** This goes to another computer now. */
    public static void went(Path project, byte[] file) {
        if (file == null) {
            return;
        }
        synchronized (LOCK) {
            Map<String, List<String>> seen = seen(project);
            marks(parse(file)).forEach((id, m) -> saw(seen, id, List.of(m)));
            if (Files.isDirectory(project)) {
                ProjectStore.write(in(project, SEEN), bytes(seen));
            }
        }
    }

    private static Map<String, Object> parse(byte[] file) {
        try {
            return file == null ? Map.of() : Json.parseObject(new String(file, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    private static List<Map<String, Object>> entries(Map<String, Object> file, String part) {
        List<Map<String, Object>> l = new ArrayList<>();
        for (Object o : Json.list(file, part)) {
            if (o instanceof Map<?, ?> m) {
                Map<String, Object> x = new LinkedHashMap<>();
                m.forEach((k, v) -> x.put(String.valueOf(k), v));
                l.add(x);
            }
        }
        return l;
    }

    private static Map<String, String> marks(Map<String, Object> file) {
        Map<String, String> m = new TreeMap<>();
        for (String part : List.of("designs", "sets")) {
            entries(file, part).forEach(e -> m.put(Json.str(e, "id", ""), Json.str(e, "mark", "")));
        }
        return m;
    }

    /** What both computers have after a file came in, to be compared with later. */
    public static byte[] with(byte[] file, Path project) {
        Map<String, String> m = marks(parse(of(project)));
        m.putAll(marks(parse(file)));
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("designs", m.entrySet().stream().map(e -> Map.of("id", e.getKey(), "mark", e.getValue())).toList());
        Map<String, Object> f = new LinkedHashMap<>(Json.obj(parse(of(project)), "fills"));
        f.putAll(Json.obj(parse(file), "fills"));
        all.put("fills", f);
        return bytes(all);
    }

    /** Something was changed here since {@code was} was written. */
    public static boolean changed(Path project, Path was) {
        Map<String, Object> now = parse(of(project)), had = read(was);
        Map<String, String> before = marks(had);
        return marks(now).entrySet().stream().anyMatch(e -> !e.getValue().equals(before.get(e.getKey())) && !(e.getValue().equals(USUAL) && !before.containsKey(e.getKey())))
                || !same(Json.obj(now, "fills"), Json.obj(had, "fills"));
    }

    /** Also after one of them went through a file. */
    private static boolean same(Map<String, Object> a, Map<String, Object> b) {
        return a.entrySet().stream().allMatch(e -> Json.write(SharedDesigns.sorted(e.getValue())).equals(Json.write(SharedDesigns.sorted(b.get(e.getKey())))));
    }

    // ------------------------------------------------------------------ coming
    /**
     * Puts down what is in this file for a project, open or not.
     *
     * @param own it is the same project of the same user; else only what is not there yet is taken
     */
    public static void put(Path project, byte[] file, boolean own) {
        ProjectStore.write(in(project, IN).resolve(String.format("%013d-%09d%s.json", System.currentTimeMillis(), Math.floorMod(System.nanoTime(), 1_000_000_000L), own ? "" : "-khac")), file);
    }

    static boolean waits(Path project) {
        return Files.isDirectory(in(project, IN));
    }

    /** What came: {@code taken} designs and sets are new or newer, of {@code both} there are two now. */
    public record Came(int taken, int both) {
        public static final Came NOTHING = new Came(0, 0);
    }

    /** Takes in what was put down. */
    static Came take(Path project, ExportStore to, ProjectStore records, ProjectConfig cfg) {
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(in(project, IN), "*.json")) {
            ds.forEach(files::add);
        } catch (IOException e) {
            return Came.NOTHING;
        }
        files.sort(null);
        int[] n = new int[2];
        synchronized (LOCK) {
            Map<String, List<String>> seen = seen(project);
            for (Path f : files) {
                Map<String, Object> in = read(f);
                boolean own = !f.getFileName().toString().endsWith("-khac.json");
                entries(in, "designs").forEach(e -> design(e, own, to, cfg, seen, n));
                entries(in, "sets").forEach(e -> set(e, own, to, seen, n));
                fills(project, Json.obj(in, "fills"));
                team(records, entries(in, "team"));
            }
            if (!files.isEmpty()) {
                to.write();                                       // before they go: taking them a second time changes nothing
                ProjectStore.write(in(project, SEEN), bytes(seen));
            }
        }
        for (Path f : files) {
            try {
                Files.deleteIfExists(f);
            } catch (IOException e) {
                return new Came(n[0], n[1]);                      // the next time then
            }
        }
        return new Came(n[0], n[1]);
    }

    private static List<String> was(Map<String, Object> e) {
        List<String> l = new ArrayList<>(Json.list(e, "was").stream().map(String::valueOf).toList());
        l.remove(Json.str(e, "mark", ""));
        l.add(Json.str(e, "mark", ""));
        return l;
    }

    private static void design(Map<String, Object> e, boolean own, ExportStore to, ProjectConfig cfg, Map<String, List<String>> seen, int[] n) {
        String id = Json.str(e, "id", ""), theirs = Json.str(e, "mark", "");
        boolean comes = ExportStore.usual(id, cfg) != null;
        ExportStore.Kept t = theirs.equals(USUAL) && Json.obj(e, "is").isEmpty() ? null : ExportStore.kept(Json.obj(e, "is")), m = to.raw(id);
        if (id.isEmpty() || t == null && !comes || t != null && !t.spec().id().equals(id)) {
            return;
        }
        List<String> iSaw = seen.getOrDefault(id, List.of());
        String mine = m == null ? comes ? USUAL : "" : mark(m);
        Way w = m == null && !comes ? to.gone(id, theirs) ? Way.KEEP : Way.TAKE : way(mine, theirs, comes ? USUAL : "", iSaw, was(e), to.time(id), Json.num(e, "at", 0));
        if (w == Way.TAKE) {
            to.bring(id, t == null ? null : new ExportStore.Kept(t.spec(), t.edits(), t.own(), t.base(), m == null ? 0 : m.used()), Json.num(e, "at", 0));
            n[0]++;
        } else if (w == Way.BOTH && own) {
            ExportSpec s = to.copy(t.spec(), to.free(t.spec().name().endsWith(OTHER) ? t.spec().name() : t.spec().name() + OTHER));
            to.bring(s.id(), new ExportStore.Kept(s, t.edits(), true, "", 0), Json.num(e, "at", 0));
            n[1]++;
        }
        if (own || w == Way.TAKE) {
            saw(seen, id, was(e));
        }
    }

    private static void set(Map<String, Object> e, boolean own, ExportStore to, Map<String, List<String>> seen, int[] n) {
        ExportSet t = ExportSet.fromMap(Json.obj(e, "is"));
        String id = Json.str(e, "id", ""), theirs = Json.str(e, "mark", "");
        if (t == null || !id.equals(SET + t.id())) {
            return;
        }
        ExportSet m = to.rawSet(t.id()), u = ExportSet.usual(t.id());
        String mine = m != null ? mark(m) : u != null ? mark(u) : "";
        Way w = m == null && u == null ? to.gone(id, theirs) ? Way.KEEP : Way.TAKE : way(mine, theirs, usual(t), seen.getOrDefault(id, List.of()), was(e), to.time(id), Json.num(e, "at", 0));
        if (w == Way.TAKE) {
            to.bring(t, Json.num(e, "at", 0));
            n[0]++;
        } else if (w == Way.BOTH && own) {
            to.bring(t.copy(t.name().endsWith(OTHER) ? t.name() : t.name() + OTHER), Json.num(e, "at", 0));
            n[1]++;
        }
        if (own || w == Way.TAKE) {
            saw(seen, id, was(e));
        }
    }

    /** Which columns were filled with what: of two the one used later. */
    @SuppressWarnings("unchecked")
    private static void fills(Path project, Map<String, Object> theirs) {
        Map<String, Object> mine = new LinkedHashMap<>(read(project.resolve(ClientFill.FILE)));
        boolean other = false;
        for (Map.Entry<String, Object> e : theirs.entrySet()) {
            Object m = mine.get(e.getKey());
            long at = e.getValue() instanceof Map<?, ?> x ? Json.num((Map<String, Object>) x, "at", 0) : -1;
            if (at >= 0 && (!(m instanceof Map<?, ?> y) || at > Json.num((Map<String, Object>) y, "at", 0))) {
                mine.put(e.getKey(), e.getValue());
                other = true;
            }
        }
        if (other) {
            ProjectStore.write(project.resolve(ClientFill.FILE), Json.pretty(mine).getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void team(ProjectStore to, List<Map<String, Object>> records) {
        if (to == null) {
            return;
        }
        Map<String, SyncRecord> here = to.records();
        List<SyncRecord> now = records.stream().map(SyncRecord::fromMap).filter(r -> r.type().equals(SyncRecord.DESIGN) && r.id().startsWith(SyncRecord.DESIGN + ":") && !here.containsKey(r.id())).toList();
        if (!now.isEmpty()) {
            to.putAll(now, now.get(0).by(), "Nhận " + now.size() + " mẫu xuất file của nhóm từ máy khác");
            to.saveRecords();
        }
    }
}
