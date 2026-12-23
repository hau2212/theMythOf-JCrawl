package themythofcrawl.store;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import themythofcrawl.core.Json;

/**
 * V_16.13 (P2): {@code ban-ke.json}, what the workspace folder held at the last save: how many files and bytes each API has.
 * Compared when the workspace is opened, so a folder that was copied or synced only in part is noticed.
 */
final class Manifest {
    static final String NAME = "ban-ke.json";
    /** At most this many APIs are named in a message. */
    static final int SHOWN = 8;
    private final Path dir;
    private final Map<Integer, long[]> apis = new TreeMap<>();
    private final Set<Integer> touched = ConcurrentHashMap.newKeySet();
    private volatile boolean removed;
    private long save;
    private String machine = "";
    private boolean known;
    private long writtenAt;

    Manifest(Path dir) {
        this.dir = dir;
    }

    synchronized void read() {
        apis.clear();
        touched.clear();
        removed = false;
        known = false;
        save = 0;
        machine = "";
        try {
            Path p = dir.resolve(NAME);
            if (!Files.isRegularFile(p)) {
                return;
            }
            Map<String, Object> m = Json.parseObject(Files.readString(p, StandardCharsets.UTF_8));
            save = Json.num(m, "save", 0);
            machine = Json.str(m, "machine", "");
            Json.obj(m, "apis").forEach((k, v) -> {
                if (v instanceof List<?> l && l.size() == 2 && l.get(0) instanceof Number a && l.get(1) instanceof Number b) {
                    apis.put(Integer.parseInt(k), new long[] {a.longValue(), b.longValue()});
                }
            });
            known = true;
        } catch (IOException | RuntimeException e) {
            apis.clear();                                    // it only helps to notice problems: without it nothing is lost
        }
    }

    synchronized long save() {
        return save;
    }

    synchronized String machine() {
        return machine;
    }

    void touch(int gid) {
        touched.add(gid);
    }

    void remove(int gid) {
        touched.remove(gid);
        synchronized (this) {
            apis.remove(gid);
        }
        removed = true;
    }

    /** Due: something was deleted (never list what is gone), or the last one is a minute old. */
    boolean due(long now) {
        return removed || !touched.isEmpty() && now - writtenAt >= 60_000L;
    }

    synchronized void write(long saveNo, String machineId, String version) {
        for (Integer gid : List.copyOf(touched)) {
            touched.remove(gid);
            long[] c = count(dir.resolve("apis").resolve(String.valueOf(gid)));
            if (c == null) {
                apis.remove(gid);
            } else {
                apis.put(gid, c);
            }
        }
        removed = false;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("save", saveNo);
        m.put("machine", machineId);
        m.put("version", version);
        m.put("time", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        Map<String, Object> a = new LinkedHashMap<>();
        apis.forEach((k, v) -> a.put(String.valueOf(k), List.of(v[0], v[1])));
        m.put("apis", a);
        FileStorage.writeAtomic(dir.resolve(NAME), Json.write(m).getBytes(StandardCharsets.UTF_8));
        save = saveNo;
        machine = machineId;
        writtenAt = System.currentTimeMillis();
    }

    private static long[] count(Path d) {
        long files = 0;
        long bytes = 0;
        long empty = 0;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
            for (Path p : ds) {
                if (!p.getFileName().toString().endsWith(".tmp")) {
                    long size = Files.size(p);
                    files++;
                    bytes += size;
                    empty += size == 0 ? 1 : 0;              // JCrawl never writes an empty file
                }
            }
        } catch (IOException e) {
            return null;
        }
        return new long[] {files, bytes, empty};
    }

    /** What is missing on disk compared with this list. Reads every API folder: never on the EDT. */
    List<String> verify(long stateSave, BooleanSupplier stop) {
        List<Integer> gone = new ArrayList<>();
        List<Integer> less = new ArrayList<>();
        Map<Integer, long[]> want;
        long wantSave;
        synchronized (this) {
            if (!known) {
                return List.of();
            }
            want = new TreeMap<>(apis);
            wantSave = save;
        }
        for (Map.Entry<Integer, long[]> e : want.entrySet()) {
            if (stop.getAsBoolean()) {
                return List.of();
            }
            if (touched.contains(e.getKey())) {
                continue;
            }
            long[] now = count(dir.resolve("apis").resolve(String.valueOf(e.getKey())));
            synchronized (this) {
                if (!apis.containsKey(e.getKey()) || touched.contains(e.getKey())) {
                    continue;                                // changed by this JCrawl meanwhile
                }
            }
            if (now == null) {
                gone.add(e.getKey());
            } else if (now[0] < e.getValue()[0] || now[2] > 0) {
                less.add(e.getKey());
            }
        }
        List<String> out = new ArrayList<>();
        if (stateSave > 0 && stateSave < wantSave) {
            out.add("state.json cũ hơn bản kê (lần lưu " + stateSave + ", bản kê " + wantSave + "): thư mục có thể chưa chép xong.");
        }
        if (!gone.isEmpty()) {
            out.add("Thiếu hẳn thư mục của " + gone.size() + " API: " + names(gone) + ".");
        }
        if (!less.isEmpty()) {
            out.add("Thiếu file hoặc có file rỗng ở " + less.size() + " API: " + names(less) + ".");
        }
        return out;
    }

    static String names(List<Integer> gids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(SHOWN, gids.size()); i++) {
            sb.append(i == 0 ? "" : ", ").append(gids.get(i));
        }
        return gids.size() > SHOWN ? sb.append(" và ").append(gids.size() - SHOWN).append(" API nữa").toString() : sb.toString();
    }
}
