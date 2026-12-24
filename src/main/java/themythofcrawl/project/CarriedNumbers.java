package themythofcrawl.project;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_16.16 (D): the numbers of the APIs in a .jcrawl file. What comes in is put down beside the project first
 * ({@code .jcrawl-sync/stt-den}); whoever has the project open takes it from there before anything is numbered, so that it is not lost
 * when the program is closed in between, and not written over by an open project.
 */
public final class CarriedNumbers {
    /** In the file: the numbers as they are on the computer it comes from. */
    public static final String FILE = "stt.json";
    private static final String IN = "stt-den";

    /** What a file with numbers is to the project it comes into. */
    public enum Way {
        /** This project is a copy of the one the file comes from. */
        FROM_PARENT,
        /** A copy comes back. */
        BACK,
        /** Somebody else's work: only what has no number here. */
        OTHER
    }

    private CarriedNumbers() {
    }

    /**
     * What is stored in the project folder.
     *
     * @param only the keys that go along, null = all; {@link Numbers#REST} then holds the highest number of the others
     */
    public static Map<String, Numbers.Num> of(Path project, Collection<String> only) {
        Map<String, Numbers.Num> all = Numbers.of(ProjectStore.stored(project).values());
        if (only == null) {
            return all;
        }
        int n = 0, plus = 0;
        for (Numbers.Num x : all.values()) {
            n = Math.max(n, x.n());
            plus = Math.max(plus, x.plus());
        }
        Map<String, Numbers.Num> out = new LinkedHashMap<>(all);
        out.keySet().retainAll(only);
        if (n > 0 || plus > 0) {
            out.put(Numbers.REST, new Numbers.Num(Numbers.REST, n, plus, false, System.currentTimeMillis()));
        }
        return out;
    }

    public static byte[] bytes(Map<String, Numbers.Num> all) {
        Map<String, Object> m = new LinkedHashMap<>();
        all.values().forEach(n -> m.put(n.key(), List.of((long) n.n(), (long) n.plus(), n.hand() ? 1L : 0L, n.at())));
        return Json.write(Map.of("stt", m)).getBytes(StandardCharsets.UTF_8);
    }

    /** Empty when there is none, or it cannot be read. */
    public static Map<String, Numbers.Num> read(Path file) {
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        try {
            return from(Json.obj(Json.parseObject(Files.readString(file, StandardCharsets.UTF_8)), "stt"));
        } catch (IOException | RuntimeException e) {
            return Map.of();
        }
    }

    private static Map<String, Numbers.Num> from(Map<String, Object> m) {
        Map<String, Numbers.Num> out = new LinkedHashMap<>();
        m.forEach((k, v) -> {
            if (v instanceof List<?> l && l.size() == 4 && l.stream().allMatch(Number.class::isInstance)) {
                long n = ((Number) l.get(0)).longValue(), plus = ((Number) l.get(1)).longValue();
                if (n >= 0 && n <= Numbers.MAX && plus >= 0 && plus <= Numbers.MAX) {
                    out.put(k, new Numbers.Num(k, (int) n, (int) plus, ((Number) l.get(2)).longValue() == 1, ((Number) l.get(3)).longValue()));
                }
            }
        });
        return out;
    }

    /** Numbers of APIs both know are other ones than {@code was}: the user numbered them anew. */
    public static boolean changed(Map<String, Numbers.Num> now, Map<String, Numbers.Num> was) {
        return was.values().stream().anyMatch(n -> !n.key().equals(Numbers.REST) && now.containsKey(n.key())
                && (now.get(n.key()).n() != n.n() || now.get(n.key()).plus() != n.plus()));
    }

    /**
     * Puts numbers down for a project, open or not.
     *
     * @param base what both computers had when they were last the same, see {@link Numbers#join}
     */
    public static void put(Path project, Way way, String from, Map<String, Numbers.Num> theirs, Map<String, Numbers.Num> base) {
        if (theirs.isEmpty()) {
            return;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("way", way.name());
        m.put("from", from);
        m.put("theirs", new String(bytes(theirs), StandardCharsets.UTF_8));
        m.put("base", new String(bytes(base), StandardCharsets.UTF_8));
        ProjectStore.write(project.resolve(ProjectStore.SYNC).resolve(IN).resolve(String.format("%013d-%09d.json", System.currentTimeMillis(), Math.floorMod(System.nanoTime(), 1_000_000_000L))),
                Json.write(m).getBytes(StandardCharsets.UTF_8));
    }

    /** Takes in what was put down. @return what to tell the user, empty = nothing worth it */
    static List<String> take(ProjectStore store, String me) {
        Path dir = store.dir().resolve(ProjectStore.SYNC).resolve(IN);
        List<Path> files = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.json")) {
            ds.forEach(files::add);
        } catch (IOException e) {
            return List.of();
        }
        files.sort(null);
        List<String> said = new ArrayList<>();
        for (Path f : files) {
            String s = one(store, me, f);
            if (!s.isEmpty()) {
                said.add(s);
            }
        }
        if (!files.isEmpty()) {
            store.saveRecords();                             // before they go: taking them a second time changes nothing
            for (Path f : files) {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        return said;
    }

    private static String one(ProjectStore store, String me, Path f) {
        Map<String, Object> m;
        Way way;
        try {
            m = Json.parseObject(Files.readString(f, StandardCharsets.UTF_8));
            way = Way.valueOf(Json.str(m, "way", ""));
        } catch (IOException | RuntimeException e) {
            return "";
        }
        Map<String, Numbers.Num> theirs = from(Json.obj(Json.parseObject(Json.str(m, "theirs", "{}")), "stt"));
        Map<String, Numbers.Num> base = from(Json.obj(Json.parseObject(Json.str(m, "base", "{}")), "stt"));
        Map<String, Numbers.Num> mine = Numbers.of(store.records().values());
        String from = Text.nz(Json.str(m, "from", ""));
        long now = System.currentTimeMillis();
        List<Numbers.Num> write;
        String say = "";
        if (way == Way.FROM_PARENT) {
            write = Numbers.adopt(mine, theirs, now);
        } else {
            Numbers.Joined j = Numbers.join(mine, theirs, base, store.config().sttLockedAt, now);
            write = j.write();
            say = j.kept().isEmpty() || way == Way.OTHER ? "" : j.kept().size() + " API có STT khác với " + from + ", giữ số ở đây";
        }
        if (!write.isEmpty()) {
            store.putAll(write.stream().map(n -> n.record(me)).toList(), me, "Nhận STT từ " + from + " (" + write.size() + " API)");
        }
        if (!say.isEmpty()) {
            store.log(me, SyncRecord.STT, "", say);
        }
        return say;
    }
}
