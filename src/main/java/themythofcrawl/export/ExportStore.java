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
     *             changed anything about it, so it goes on following the project and the next versions
     * @param used when a file was made with it, 0 = never
     */
    public record Kept(ExportSpec spec, ExportEdits edits, boolean own, String base, long used) {
    }

    private static final String SAME = "=";

    private final Path file;
    private Map<String, Kept> kept;
    /** V_16.20: sets of several files the user changed or made. */
    private final Map<String, ExportSet> sets = new LinkedHashMap<>();
    /** The file was there and could not be read: it was put aside under this name. */
    private String broken = "";

    public ExportStore(Path projectDir) {
        file = projectDir.resolve(FILE);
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
        List<Kept> l = new ArrayList<>();
        for (ExportSpec s : usual(cfg)) {
            Kept k = kept.get(s.id());
            l.add(k == null ? new Kept(s, ExportEdits.NONE, false, SAME, 0) : k.base().equals(SAME) ? new Kept(s, k.edits(), false, SAME, k.used()) : k);
        }
        kept.values().stream().filter(Kept::own).sorted(java.util.Comparator.comparing(k -> k.spec().name(), String.CASE_INSENSITIVE_ORDER)).forEach(l::add);
        return l;
    }

    public synchronized Kept get(String id, ProjectConfig cfg) {
        return all(cfg).stream().filter(k -> k.spec().id().equals(id)).findFirst().orElse(null);
    }

    /** The sheets and columns of the project have changed since the user changed this one. */
    public static boolean behind(Kept k, ProjectConfig cfg) {
        return !k.base().isEmpty() && !k.base().equals(SAME) && !k.base().equals(base(k.spec().id(), cfg));
    }

    private static String base(String id, ProjectConfig cfg) {
        return id.equals(ExportSpec.TEAM) ? Integer.toHexString(Json.write(ExportSpec.team(cfg).toMap()).hashCode()) : "";
    }

    /** Keeps it; one from the start that nobody changed anything about is not written down, so that it follows the project. */
    public synchronized Kept put(ExportSpec s, ExportEdits e, boolean used, ProjectConfig cfg) {
        read();
        Kept was = kept.get(s.id());
        ExportSpec from = usual(s.id(), cfg);
        long at = used ? System.currentTimeMillis() : was == null ? 0 : was.used();
        String base = from == null ? "" : from.equals(s) ? SAME : was != null && !was.base().equals(SAME) && was.spec().equals(s) ? was.base() : base(s.id(), cfg);
        Kept k = new Kept(s, e, from == null, base, at);
        if (base.equals(SAME) && e.none() && at == 0) {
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
        if (kept.remove(id) != null) {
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
            write();
        }
    }

    public synchronized void removeSet(String id) {
        read();
        if (sets.remove(id) != null) {
            write();
        }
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
                ExportSpec s = ExportSpec.fromMap(Json.obj(x, "spec"));
                if (s != null) {
                    kept.put(s.id(), new Kept(s, ExportEdits.fromMap(Json.obj(x, "edits")), Json.bool(x, "own", true), Json.str(x, "base", ""), Json.num(x, "used", 0)));
                }
            }
            for (Object o : Json.list(m, "sets")) {
                @SuppressWarnings("unchecked")
                ExportSet s = o instanceof Map<?, ?> ? ExportSet.fromMap((Map<String, Object>) o) : null;
                if (s != null) {
                    sets.put(s.id(), s);
                }
            }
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

    private void write() {
        if (!Files.isDirectory(file.getParent())) {
            return;                                               // the workspace was deleted meanwhile: it must not come back as a folder with one file
        }
        List<Object> l = new ArrayList<>();
        for (Kept k : kept.values()) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("spec", k.spec().toMap());
            x.put("edits", k.edits().toMap());
            x.put("own", k.own());
            x.put("base", k.base());
            x.put("used", k.used());
            l.add(x);
        }
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("designs", l);
        all.put("sets", sets.values().stream().map(ExportSet::toMap).toList());
        ProjectStore.write(file, Json.pretty(all).getBytes(StandardCharsets.UTF_8));
    }
}
