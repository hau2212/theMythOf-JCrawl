package themythofcrawl.project;

import java.io.IOException;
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

/**
 * V_16.19 (W4): what is covered in the pictures for the client goes along in a .jcrawl file: a file for the client made on the other
 * computer must not show it. As with {@link CarriedNumbers} it is put down beside the project first and taken in by whoever has it open.
 */
public final class CarriedLooks {
    public static final String FILE = "anh-gui-khach.json";
    private static final String IN = "anh-den";

    private CarriedLooks() {
    }

    /** What was done to the pictures of these questions, also that something was taken back; null = nothing ever. {@code questions} null = all. */
    public static byte[] of(Path project, Collection<String> questions) {
        List<Object> l = new ArrayList<>();
        for (SyncRecord r : ProjectStore.stored(project).values()) {
            if (r.type().equals(SyncRecord.PICTURE) && (questions == null || questions.contains(question(r)))) {
                l.add(r.toMap());
            }
        }
        return l.isEmpty() ? null : Json.write(Map.of("anh", l)).getBytes(StandardCharsets.UTF_8);
    }

    private static String question(SyncRecord r) {
        String s = r.id().substring(SyncRecord.PICTURE.length() + 1);
        return s.contains("/") ? s.substring(0, s.indexOf('/')) : s;
    }

    private static List<SyncRecord> read(Path f) {
        try {
            return Files.isRegularFile(f) ? read(Files.readAllBytes(f)) : List.of();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static List<SyncRecord> read(byte[] b) {
        List<SyncRecord> l = new ArrayList<>();
        if (b == null) {
            return l;
        }
        try {
            for (Object o : Json.list(Json.parseObject(new String(b, StandardCharsets.UTF_8)), "anh")) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> x = new LinkedHashMap<>();
                    m.forEach((k, v) -> x.put(String.valueOf(k), v));
                    SyncRecord r = SyncRecord.fromMap(x);
                    if (r.type().equals(SyncRecord.PICTURE) && r.id().startsWith(SyncRecord.PICTURE + ":")) {
                        l.add(r);
                    }
                }
            }
        } catch (RuntimeException e) {
            return l;
        }
        return l;
    }

    /** What both computers have after a file came in, null = there was nothing in it, and what was here. */
    public static byte[] with(byte[] file, Path project) {
        List<Object> l = new ArrayList<>();
        for (byte[] b : new byte[][] {file, of(project, null)}) {
            read(b).forEach(r -> l.add(r.toMap()));
        }
        return Json.write(Map.of("anh", l)).getBytes(StandardCharsets.UTF_8);
    }

    /** Something was covered or uncovered here since {@code was} was written. */
    public static boolean changed(Path project, Path was) {
        List<SyncRecord> had = read(was);
        return read(of(project, null)).stream().anyMatch(r -> had.stream().noneMatch(r::sameContent) && !(r.deleted() && had.stream().noneMatch(h -> h.id().equals(r.id()))));
    }

    /** Puts down what is in this file for a project, open or not. */
    public static void put(Path project, byte[] looks) {
        ProjectStore.write(project.resolve(ProjectStore.SYNC).resolve(IN).resolve(String.format("%013d-%09d.json", System.currentTimeMillis(), Math.floorMod(System.nanoTime(), 1_000_000_000L))), looks);
    }

    /** Takes in what was put down: of two the later one counts, as in a team. */
    public static void take(ProjectStore store, String me) {
        Path dir = store.dir().resolve(ProjectStore.SYNC).resolve(IN);
        if (!Files.isDirectory(dir)) {
            return;
        }
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.json")) {
            ds.forEach(files::add);
        } catch (IOException e) {
            return;
        }
        files.sort(null);
        for (Path f : files) {
            Map<String, SyncRecord> here = store.records();
            List<SyncRecord> now = read(f).stream().filter(r -> {
                SyncRecord is = here.get(r.id());
                return is == null ? !r.deleted() : r.at() > is.at() && !r.sameContent(is);
            }).toList();
            store.putAll(now, me, "Nhận " + now.size() + " ảnh đã sửa để gửi khách");
        }
        if (!files.isEmpty()) {
            store.saveRecords();                             // before they go: taking them a second time changes nothing
            for (Path f : files) {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException e) {
                    return;                                  // the next time then
                }
            }
        }
    }
}
