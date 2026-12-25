package themythofcrawl.export;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import themythofcrawl.core.Json;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectWorkbook.Table;

/**
 * V_16.20 (Q2): what the files of a design said when they were made, so that the next one can show what is new in it. A file in English is compared
 * with the English one before it: that is what its reader has. Kept in the folder of the project, never sent to anybody. Not for the EDT, except
 * {@link #pick}.
 */
public final class LastExports {
    public static final String DIR = "xuat-lan-truoc";
    /** So many of each design and language. */
    static final int KEEP = 15;

    /** One table of a file: what each cell said, by the code of its row. */
    public record Sheet(String name, List<String> cols, Map<String, List<String>> rows) {
    }

    /** One file. */
    public record Past(Map<String, Sheet> sheets) {
    }

    /**
     * A table as it goes into the file.
     *
     * @param of   which one it is, whatever it is called
     * @param keys the code of each row
     */
    record Said(String of, Table table, List<String> keys) {
    }

    private final Path dir;
    /** The file the user wants to compare with, by the design. */
    private final Map<String, Long> picked = new ConcurrentHashMap<>();
    private Path read;
    private java.lang.ref.SoftReference<Past> last = new java.lang.ref.SoftReference<>(null);
    private static final Map<Path, LastExports> OF = new ConcurrentHashMap<>();

    /** One for each project: what the user picks is remembered until Burp is closed. */
    public static LastExports of(Path projectDir) {
        return OF.computeIfAbsent(projectDir.toAbsolutePath().normalize(), LastExports::new);
    }

    private LastExports(Path projectDir) {
        dir = projectDir.resolve(DIR);
    }

    /** One file for each account: those of one account are compared with each other. */
    private static String begins(ExportSpec s) {
        return s.lang() + (s.letters().size() == 1 ? "@" + ProjectStore.safe(s.letters().get(0)) : "") + "_";
    }

    private Path folder(ExportSpec s) {
        return dir.resolve(ProjectStore.safe(s.id()));
    }

    /** When there were files of this design in this language, the last one first. */
    public List<Long> list(ExportSpec s) {
        String begins = begins(s);
        if (!Files.isDirectory(folder(s))) {
            return List.of();
        }
        try (Stream<Path> l = Files.list(folder(s))) {
            return l.map(f -> f.getFileName().toString()).filter(n -> n.startsWith(begins) && n.substring(begins.length()).matches("\\d{1,18}\\.json\\.gz"))
                    .map(n -> Long.parseLong(n.substring(begins.length(), n.indexOf('.')))).sorted(java.util.Comparator.reverseOrder()).toList();
        } catch (IOException | UncheckedIOException e) {
            return List.of();
        }
    }

    /** @param at one of {@link #list}, 0 = JCrawl picks it */
    public void pick(String design, long at) {
        if (at == 0) {
            picked.remove(design);
        } else {
            picked.put(design, at);
        }
    }

    /** 0 = JCrawl picks it. */
    public long picked(String design) {
        return picked.getOrDefault(design, 0L);
    }

    /**
     * The file to compare with: the one the user picked, else the last one from before today. A file that is made a second time the same day, because
     * something was wrong with it, is still compared with the one its reader has.
     */
    long which(ExportSpec s, List<Long> all) {
        Long p = picked.get(s.id());
        if (p != null && all.contains(p)) {
            return p;
        }
        long today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        return all.isEmpty() ? 0 : all.stream().filter(t -> t < today).findFirst().orElse(all.get(0));
    }

    /** Null = there is none, or it cannot be read. */
    synchronized Past read(ExportSpec s, long at) {
        Path f = folder(s).resolve(begins(s) + at + ".json.gz");
        Past p = f.equals(read) ? last.get() : null;
        if (at == 0 || p != null) {
            return at == 0 ? null : p;
        }
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(Files.readAllBytes(f)))) {
            p = past(Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
            last = new java.lang.ref.SoftReference<>(p);
            read = f;
            return p;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static Past past(Map<String, Object> m) {
        Map<String, Sheet> sheets = new LinkedHashMap<>();
        Json.obj(m, "sheets").forEach((of, o) -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> x = (Map<String, Object>) o;
            Map<String, List<String>> rows = new LinkedHashMap<>();
            Json.obj(x, "rows").forEach((k, v) -> rows.put(k, words((List<?>) v)));
            sheets.put(of, new Sheet(Json.str(x, "name", ""), words(Json.list(x, "cols")), rows));
        });
        return new Past(sheets);
    }

    private static List<String> words(List<?> l) {
        return l.stream().map(String::valueOf).toList();
    }

    // ------------------------------------------------------------------ keeping
    /** The file is written: this is what it said. */
    void keep(ExportSpec s, List<Said> said) {
        Map<String, Object> sheets = new LinkedHashMap<>();
        for (Said t : said) {
            Map<String, Object> x = new LinkedHashMap<>(), rows = new LinkedHashMap<>();
            List<Integer> cols = cols(t.table());
            for (int r = 0; r < t.table().rows().size(); r++) {
                List<Object> cells = t.table().rows().get(r);
                rows.putIfAbsent(t.keys().get(r), cols.stream().map(c -> c < cells.size() ? ExportRunner.text(cells.get(c)) : "").toList());
            }
            x.put("name", t.table().name());
            x.put("cols", cols.stream().map(c -> t.table().cols().get(c)).toList());
            x.put("rows", rows);
            sheets.put(t.of(), x);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sheets", sheets);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(b)) {
            z.write(Json.write(m).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ProjectStore.write(folder(s).resolve(begins(s) + System.currentTimeMillis() + ".json.gz"), b.toByteArray());
        List<Long> all = list(s);
        for (long old : all.subList(Math.min(KEEP, all.size()), all.size())) {
            try {
                Files.deleteIfExists(folder(s).resolve(begins(s) + old + ".json.gz"));
            } catch (IOException e) {
                // the next time
            }
        }
    }

    /** What can be compared: what the reader sees and does not change by itself. */
    static List<Integer> cols(Table t) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < t.cols().size(); i++) {
            if (!t.hidden().contains(i)) {
                l.add(i);
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ what a row is about
    private static final List<String> METHOD = List.of(Columns.METHOD, "F_METHOD", "M_FILE"), PATH = List.of(Columns.PATH, "F_PATH", "P_FILE", "P_EXCEL", "REAL_PATH"), HOST = List.of(Columns.HOST);

    /** "GET /api/orders/{id}", with the question about it; else the first thing the row says. */
    static String title(List<String> cols, List<String> cells) {
        String path = first(PATH, cols, cells);
        String q = first(List.of(Columns.Q_QUESTION, "QUESTION"), cols, cells);
        if (!path.isEmpty()) {
            path = (first(METHOD, cols, cells) + " " + path).strip();
            q = q.isEmpty() ? path : path + ": " + q;
        }
        for (int i = 0; q.isEmpty() && i < Math.min(cols.size(), cells.size()); i++) {
            q = Columns.passing(cols.get(i)) ? "" : cells.get(i);
        }
        q = q.replaceAll("\\s+", " ").strip();
        return q.length() > 160 ? q.substring(0, 159) + "…" : q;
    }

    static String host(List<String> cols, List<String> cells) {
        return first(HOST, cols, cells);
    }

    private static String first(List<String> which, List<String> cols, List<String> cells) {
        for (String w : which) {
            int i = cols.indexOf(w);
            if (i >= 0 && i < cells.size() && !cells.get(i).isBlank()) {
                return cells.get(i).strip();
            }
        }
        return "";
    }

    /** Rows with one title are told apart by their host. */
    static Map<String, Integer> often(List<String> titles) {
        Map<String, Integer> m = new HashMap<>();
        titles.forEach(t -> m.merge(t, 1, Integer::sum));
        return m;
    }

    static String day(long at) {
        return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
    }
}
