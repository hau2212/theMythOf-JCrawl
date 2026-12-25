package themythofcrawl.export;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.SoftReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import themythofcrawl.core.Json;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;

/**
 * V_16.20 (Q3): which result every account had with every API at the end of each day, so that the report of a day can say what changed in it. The
 * project itself knows only what is so now. Written while the project is read in the background, never sent to anybody. Not for the EDT, except
 * {@link #days}.
 */
public final class DayBook {
    public static final String DIR = "theo-ngay";
    static final int KEEP = 40;
    /** What the project said when it was looked at for the first time. */
    private static final String FIRST = "bat-dau";
    private static final long GAP = 60_000;
    private static final String END = ".json.gz";
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd");
    static final Result NOTHING = new Result(AccStatus.MISSING.word, 0, "");

    /** @param says "Done", "Denied 403"; at: when it was called first or marked, 0 = nobody knows */
    public record Result(String says, long at, String by) {
    }

    /** @param rows the code of a row, then the letter of an account; an account that is not there has called nothing */
    public record State(long at, Map<String, Map<String, Result>> rows) {
    }

    private final Path dir;
    /** Newest first; null = nobody looked yet. */
    private volatile List<LocalDate> known;
    private LocalDate written;
    private long wrote, sign;
    private final Map<String, SoftReference<State>> read = new HashMap<>();
    private static final Map<Path, DayBook> OF = new ConcurrentHashMap<>();

    public static DayBook of(Path projectDir) {
        return OF.computeIfAbsent(projectDir.toAbsolutePath().normalize(), DayBook::new);
    }

    private DayBook(Path projectDir) {
        dir = projectDir.resolve(DIR);
    }

    static LocalDate day(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /** The days something is known of, the last one first; empty as long as nobody read the project. */
    public List<LocalDate> days() {
        List<LocalDate> l = known;
        return l == null ? List.of() : l;
    }

    // ------------------------------------------------------------------ writing
    /** The project was read. @param last it is closed after this: nothing may wait for the next time */
    public synchronized void note(ProjectData d, long now, boolean last) {
        LocalDate day = day(now);
        list();
        boolean today = day.equals(written);
        if (today && (d.sign() == sign || !last && now - wrote < GAP && now >= wrote)) {
            return;
        }
        byte[] b = bytes(state(d, now));
        if (known.isEmpty() && !Files.exists(file(FIRST))) {
            ProjectStore.write(file(FIRST), b);
        }
        ProjectStore.write(file(NAME.format(day)), b);
        read.clear();
        written = day;
        wrote = now;
        sign = d.sign();
        if (!known.contains(day)) {
            List<LocalDate> l = new ArrayList<>(known);
            l.add(day);
            l.sort(Comparator.reverseOrder());
            for (LocalDate old : l.subList(Math.min(KEEP, l.size()), l.size())) {
                try {
                    Files.deleteIfExists(file(NAME.format(old)));
                } catch (IOException e) {
                    // next time
                }
            }
            known = List.copyOf(l.subList(0, Math.min(KEEP, l.size())));
        }
    }

    private void list() {
        if (known != null) {
            return;
        }
        List<LocalDate> l = new ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.list(dir)) {
                s.map(f -> f.getFileName().toString()).filter(n -> n.matches("\\d{8}\\.json\\.gz")).forEach(n -> {
                    try {
                        l.add(LocalDate.parse(n.substring(0, 8), NAME));
                    } catch (java.time.DateTimeException e) {
                        // not one of ours
                    }
                });
            } catch (IOException | UncheckedIOException e) {
                // as if there were none
            }
        }
        l.sort(Comparator.reverseOrder());
        known = List.copyOf(l);
    }

    private Path file(String name) {
        return dir.resolve(name + END);
    }

    static State state(ProjectData d, long now) {
        Map<String, Map<String, Result>> rows = new LinkedHashMap<>();
        d.visibleRows().forEach(r -> rows.put(r.id, results(r)));
        return new State(now, rows);
    }

    static Map<String, Result> results(ProjectData.Row r) {
        Map<String, Result> m = new LinkedHashMap<>();
        r.cells.forEach((letter, c) -> {
            if (c.status != AccStatus.MISSING || c.manual) {
                m.put(letter, new Result(c.text(Labels.VI, true), c.at, c.by == null ? "" : c.by));
            }
        });
        return m;
    }

    private static byte[] bytes(State s) {
        Map<String, Object> rows = new LinkedHashMap<>();
        s.rows.forEach((id, of) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            of.forEach((letter, r) -> m.put(letter, List.of(r.says, r.at, r.by)));
            rows.put(id, m);
        });
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("at", s.at);
        m.put("rows", rows);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(b)) {
            z.write(Json.write(m).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return b.toByteArray();
    }

    // ------------------------------------------------------------------ reading
    /** What was so at the end of that day, null = nobody knows. */
    synchronized State on(LocalDate day) {
        list();
        return known.contains(day) ? read(NAME.format(day)) : null;
    }

    /** What was so when that day began: the end of the last day before it on which the project was open here; null = nobody knows. */
    synchronized State before(LocalDate day) {
        list();
        for (LocalDate d : known) {
            if (d.isBefore(day)) {
                State s = read(NAME.format(d));
                if (s != null) {
                    return s;
                }
            }
        }
        State s = read(FIRST);
        return s != null && day(s.at).equals(day) ? s : null;
    }

    private State read(String name) {
        SoftReference<State> had = read.get(name);
        State s = had == null ? null : had.get();
        if (s != null || !Files.isRegularFile(file(name))) {
            return s;
        }
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(Files.readAllBytes(file(name))))) {
            Map<String, Object> m = Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            Map<String, Map<String, Result>> rows = new LinkedHashMap<>();
            Json.obj(m, "rows").forEach((id, o) -> {
                Map<String, Result> of = new LinkedHashMap<>();
                ((Map<?, ?>) o).forEach((letter, x) -> {
                    List<?> l = (List<?>) x;
                    of.put(String.valueOf(letter), new Result(String.valueOf(l.get(0)), ((Number) l.get(1)).longValue(), String.valueOf(l.get(2))));
                });
                rows.put(id, of);
            });
            s = new State(((Number) m.get("at")).longValue(), rows);
            read.put(name, new SoftReference<>(s));
            return s;
        } catch (IOException | RuntimeException e) {
            return null;                                         // damaged: as if it were not there
        }
    }
}
