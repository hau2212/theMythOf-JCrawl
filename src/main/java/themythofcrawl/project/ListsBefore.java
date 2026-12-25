package themythofcrawl.project;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import themythofcrawl.core.Json;
import themythofcrawl.excel.ListReload;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;

/**
 * V_16.20: the standard lists the project had. What the user says about a row (its status, a note, a row left out of a file) is kept by the number of
 * the row; the first row of another file must never get what was said about the first row of the one before. Not for the EDT.
 */
public final class ListsBefore {
    static final String FILE = "file-chuan-da-dung.json.gz";
    static final int KEEP = 6;

    private ListsBefore() {
    }

    /** This list is not used any more. */
    public static void keep(ProjectStore store, TargetList t) {
        if (t == null || t.size() == 0) {
            return;
        }
        synchronized (ListsBefore.class) {
            List<TargetList> l = new ArrayList<>(List.of(t));
            all(store).stream().filter(x -> !rows(x).equals(rows(t))).forEach(l::add);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("next_row", free(store, l));
            m.put("lists", l.subList(0, Math.min(KEEP, l.size())).stream().map(x -> (Object) Json.parseObject(x.toJson())).toList());
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (GZIPOutputStream z = new GZIPOutputStream(b)) {
                z.write(Json.write(m).getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            ProjectStore.write(store.dir().resolve(FILE), b.toByteArray());
        }
    }

    /**
     * Another file, or the first after there was none: a row that stood in one of the lists of before is known by the number it had there, every
     * other one by a number no row ever had.
     *
     * @param last the list in use until now, null = there is none
     */
    public static TargetList numbered(ProjectStore store, TargetList last, TargetList now) {
        synchronized (ListsBefore.class) {
            List<TargetList> l = new ArrayList<>();
            if (last != null) {
                l.add(last);
            }
            l.addAll(all(store));
            return ListReload.numbered(now, l, free(store, l));
        }
    }

    private static List<String> rows(TargetList t) {
        return t.entries().stream().map(e -> e.rowNo() + " " + e.methodLabel() + " " + e.path()).toList();
    }

    private static Map<String, Object> read(ProjectStore store) {
        Path f = store.dir().resolve(FILE);
        if (!Files.isRegularFile(f)) {
            return Map.of();
        }
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(Files.readAllBytes(f)))) {
            return Json.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return Map.of();                                    // damaged: what the records of the project say about numbers still counts
        }
    }

    /** The last one first. */
    static List<TargetList> all(ProjectStore store) {
        List<TargetList> l = new ArrayList<>();
        for (Object o : Json.list(read(store), "lists")) {
            try {
                l.add(TargetList.fromJson(Json.write(o)));
            } catch (RuntimeException e) {
                // the others
            }
        }
        return l;
    }

    /** The first number no row ever had, as far as anybody knows: 1 = there was never a list and nothing was said about a row. */
    private static int free(ProjectStore store, List<TargetList> lists) {
        int n = Math.max(1, (int) Json.num(read(store), "next_row", 1));
        for (TargetList t : lists) {
            n = Math.max(n, t.nextRow());
            for (TargetEntry e : t.entries()) {
                n = Math.max(n, e.rowNo() + 1);
            }
        }
        for (SyncRecord r : store.records().values()) {
            String row = r.str("row");
            if (row.matches("R\\d{1,8}") && !r.deleted()) {
                n = Math.max(n, Integer.parseInt(row.substring(1)) + 1);
            }
        }
        return n;
    }
}
