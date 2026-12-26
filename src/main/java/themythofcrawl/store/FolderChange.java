package themythofcrawl.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Stream;

import themythofcrawl.core.AppVersion;
import themythofcrawl.core.Json;

/**
 * V_16.13 (P3): many APIs and the state of a workspace folder replaced in one go. What is replaced goes to
 * {@code sao-luu-gop/<time>/cu}; a computer that stops half way finds everything as it was before at the next start
 * ({@link #recover}). The last {@link #KEEP} changes can be looked up for "Hoàn tác".
 */
public final class FolderChange {
    public static final String DIR = "sao-luu-gop";
    public static final int KEEP = 3;
    /** {@link Content#info} "kind" of a change that takes another one back: it does not push older ones out. */
    public static final String UNDO = "undo";
    private static final String JOURNAL = "nhat-ky.json";
    private static final String DOING = "dang-ghi";
    private static final String DONE = "xong";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    /** The new content: whole API folders (file name -> bytes), numbers to delete, the state, other files of the folder. */
    public static final class Content {
        public final Map<Integer, Map<String, Supplier<byte[]>>> apis = new LinkedHashMap<>();
        public final TreeSet<Integer> delete = new TreeSet<>();
        public String state;
        /** Path inside the workspace folder -> new bytes, null = delete the file. */
        public final Map<String, byte[]> files = new LinkedHashMap<>();
        /** Kept beside the older content, for the undo. */
        public final Map<String, byte[]> aside = new LinkedHashMap<>();
        /** Shown later in the list of changes. */
        public final Map<String, Object> info = new LinkedHashMap<>();
    }

    /** A finished change. {@code dir} holds the older content in {@code cu}. */
    public record Done(Path dir, String at, Map<String, Object> journal) {
        public Map<String, Object> info() {
            return Json.obj(journal, "info");
        }

        public List<Integer> numbers(String key) {
            return Json.list(journal, key).stream().map(o -> ((Number) o).intValue()).toList();
        }

        public Path old() {
            return dir.resolve("cu");
        }
    }

    private FolderChange() {
    }

    static void sync(Path p, byte[] data) throws IOException {
        Files.createDirectories(p.getParent());
        try (FileChannel ch = FileChannel.open(p, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer b = ByteBuffer.wrap(data);
            while (b.hasRemaining()) {
                ch.write(b);
            }
            ch.force(true);
        }
    }

    /** For the tests: called before each step that touches the workspace itself. */
    static volatile Runnable step = () -> { };
    /** Forcing every file to the disk is slow on an old one: thousands of files are not waited for longer than this. */
    private static final long SYNC_FOR = 8_000_000_000L;

    /**
     * Nobody else may write in the folder meanwhile.
     *
     * @throws UncheckedIOException it could not be done; the folder is as it was before
     */
    public static Done apply(Path ws, Content c, String machineId) {
        Path dir = ws.resolve(DIR).resolve(LocalDateTime.now().format(STAMP));
        Map<String, Object> j = new LinkedHashMap<>();
        try {
            long until = System.nanoTime() + SYNC_FOR;
            for (Map.Entry<Integer, Map<String, Supplier<byte[]>>> e : c.apis.entrySet()) {
                Path to = dir.resolve("moi").resolve("apis").resolve(String.valueOf(e.getKey()));
                Files.createDirectories(to);
                for (Map.Entry<String, Supplier<byte[]>> f : e.getValue().entrySet()) {
                    byte[] b = f.getValue().get();
                    if (b == null) {
                        throw new IOException("Thiếu file " + f.getKey() + " của API " + e.getKey());
                    }
                    if (System.nanoTime() < until) {
                        sync(to.resolve(f.getKey()), b);
                    } else {
                        Files.write(to.resolve(f.getKey()), b);
                    }
                }
            }
            Files.createDirectories(dir.resolve("cu").resolve("apis"));
            for (Map.Entry<String, byte[]> f : c.aside.entrySet()) {
                Files.write(dir.resolve(f.getKey()), f.getValue());
            }
            List<Object> write = new ArrayList<>();
            List<Object> added = new ArrayList<>();
            for (int g : c.apis.keySet()) {
                (Files.exists(api(ws, g)) ? write : added).add((long) g);
            }
            j.put("status", DOING);
            j.put("write", write);
            j.put("added", added);
            j.put("delete", new ArrayList<Object>(c.delete.stream().map(Integer::longValue).toList()));
            List<Object> files = new ArrayList<>();
            c.files.forEach((k, v) -> files.add(k));
            j.put("files", files);
            j.put("info", c.info);
            j.put("version", AppVersion.NAME);
            Files.copy(ws.resolve(FileStorage.STATE), dir.resolve("cu").resolve(FileStorage.STATE), StandardCopyOption.REPLACE_EXISTING);
            for (String f : c.files.keySet()) {
                if (Files.isRegularFile(ws.resolve(f))) {
                    Files.createDirectories(dir.resolve("cu").resolve("file").resolve(f).getParent());
                    Files.copy(ws.resolve(f), dir.resolve("cu").resolve("file").resolve(f), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            sync(dir.resolve(JOURNAL), Json.write(j).getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            deleteTree(dir);
            throw e instanceof RuntimeException r ? r : new UncheckedIOException((IOException) e);
        }
        try {
            for (int g : c.delete) {
                step.run();
                moveIfThere(api(ws, g), dir.resolve("cu").resolve("apis").resolve(String.valueOf(g)));
            }
            for (int g : c.apis.keySet()) {
                step.run();
                moveIfThere(api(ws, g), dir.resolve("cu").resolve("apis").resolve(String.valueOf(g)));
                step.run();
                move(dir.resolve("moi").resolve("apis").resolve(String.valueOf(g)), api(ws, g));
            }
            step.run();
            new StateFile(ws).write(c.state);
            for (Map.Entry<String, byte[]> f : c.files.entrySet()) {
                step.run();
                if (f.getValue() == null) {
                    Files.deleteIfExists(ws.resolve(f.getKey()));
                } else {
                    FileStorage.writeAtomic(ws.resolve(f.getKey()), f.getValue());
                }
            }
            step.run();
            recount(ws, c.apis.keySet(), c.delete, Json.num(Json.parseObject(c.state), "save", 0), machineId);
            step.run();
            j.put("status", DONE);
            sync(dir.resolve(JOURNAL + ".tmp"), Json.write(j).getBytes(StandardCharsets.UTF_8));
            Files.move(dir.resolve(JOURNAL + ".tmp"), dir.resolve(JOURNAL), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            rollBack(ws, dir);
            throw e instanceof RuntimeException r ? r : new UncheckedIOException((IOException) e);
        }
        deleteTree(dir.resolve("moi"));
        List<Done> all = done(ws);
        for (int i = UNDO.equals(c.info.get("kind")) ? all.size() : KEEP; i < all.size(); i++) {
            deleteTree(all.get(i).dir());
        }
        return new Done(dir, dir.getFileName().toString(), j);
    }

    private static void recount(Path ws, Collection<Integer> written, Collection<Integer> deleted, long save, String machineId) {
        Manifest m = new Manifest(ws);
        m.read();
        written.forEach(m::touch);
        deleted.forEach(m::remove);
        m.write(save, machineId, AppVersion.NAME);
    }

    private static Path api(Path ws, int gid) {
        return ws.resolve("apis").resolve(String.valueOf(gid));
    }

    private static void moveIfThere(Path from, Path to) throws IOException {
        if (Files.exists(from)) {
            move(from, to);
        }
    }

    /** A virus scanner or a sync client may hold a file of the folder for a moment. */
    private static void move(Path from, Path to) throws IOException {
        for (int i = 0;; i++) {
            try {
                Files.move(from, to);
                return;
            } catch (IOException e) {
                if (i == 4) {
                    throw e;
                }
                try {
                    Thread.sleep(100L << i);
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    /** Puts everything back. May be called again when it was itself cut off. */
    private static void rollBack(Path ws, Path dir) {
        try {
            Map<String, Object> j = Json.parseObject(Files.readString(dir.resolve(JOURNAL), StandardCharsets.UTF_8));
            Path old = dir.resolve("cu");
            List<Integer> all = new ArrayList<>();
            for (Object o : Json.list(j, "added")) {
                int g = ((Number) o).intValue();
                all.add(g);
                if (!Files.exists(dir.resolve("moi").resolve("apis").resolve(String.valueOf(g)))) {
                    deleteTree(api(ws, g));
                }
            }
            for (String k : List.of("write", "delete")) {
                for (Object o : Json.list(j, k)) {
                    int g = ((Number) o).intValue();
                    all.add(g);
                    Path was = old.resolve("apis").resolve(String.valueOf(g));
                    if (Files.exists(was)) {
                        deleteTree(api(ws, g));
                        move(was, api(ws, g));
                    }
                }
            }
            FileStorage.writeAtomic(ws.resolve(FileStorage.STATE), Files.readAllBytes(old.resolve(FileStorage.STATE)));
            for (Object o : Json.list(j, "files")) {
                Path was = old.resolve("file").resolve(String.valueOf(o));
                if (Files.exists(was)) {
                    FileStorage.writeAtomic(ws.resolve(String.valueOf(o)), Files.readAllBytes(was));
                } else {
                    Files.deleteIfExists(ws.resolve(String.valueOf(o)));
                }
            }
            List<Integer> gone = all.stream().filter(g -> !Files.exists(api(ws, g))).toList();
            recount(ws, all.stream().filter(g -> !gone.contains(g)).toList(), gone,
                    Json.num(Json.parseObject(Files.readString(ws.resolve(FileStorage.STATE), StandardCharsets.UTF_8)), "save", 0), "");
        } catch (IOException e) {
            throw new UncheckedIOException("Chưa trả lại được workspace như trước khi gộp, bản cũ vẫn còn đủ trong " + dir, e);
        }
        deleteTree(dir);
    }

    /** Before a workspace is read: a change that was cut off is taken back. Null = there was none. */
    public static String recover(Path ws) {
        Path root = ws.resolve(DIR);
        if (!Files.isDirectory(root)) {
            return null;
        }
        Map<Path, Boolean> cut = new LinkedHashMap<>();      // true = the workspace itself was touched
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(root, Files::isDirectory)) {
            for (Path d : ds) {
                String status;
                try {
                    status = Json.str(Json.parseObject(Files.readString(d.resolve(JOURNAL), StandardCharsets.UTF_8)), "status", "");
                } catch (IOException | RuntimeException e) {
                    status = "";                             // no journal, or half of one: stopped before the workspace was touched
                }
                if (!DONE.equals(status)) {
                    cut.put(d, DOING.equals(status));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (cut.isEmpty()) {
            return null;                                     // the lock file is left alone: closing it here would release it
        }
        String said = null;
        try (FileChannel ch = FileChannel.open(ws.resolve(FileStorage.LOCK), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock mine = tryLock(ch)) {
            if (mine == null) {
                return null;                                 // open in a Burp right now: it is not cut off
            }
            for (Map.Entry<Path, Boolean> d : cut.entrySet()) {
                if (d.getValue()) {
                    rollBack(ws, d.getKey());
                    said = "Lần gộp trước bị ngắt giữa chừng: đã trả workspace về như trước khi gộp, không mất gì. Gộp lại khi cần.";
                } else {
                    deleteTree(d.getKey());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return said;
    }

    /** Another window has this workspace open. Never to be asked about the one that is open here: closing the file would release it. */
    static boolean held(Path lock) throws IOException {
        try (FileChannel ch = FileChannel.open(lock, StandardOpenOption.WRITE); FileLock mine = tryLock(ch)) {
            return mine == null;
        }
    }

    private static FileLock tryLock(FileChannel ch) throws IOException {
        try {
            return ch.tryLock(Long.MAX_VALUE - 1, 1, false);
        } catch (OverlappingFileLockException e) {
            return null;
        }
    }

    /** Finished changes, the newest first. */
    public static List<Done> done(Path ws) {
        List<Done> out = new ArrayList<>();
        Path root = ws.resolve(DIR);
        if (!Files.isDirectory(root)) {
            return out;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(root, Files::isDirectory)) {
            for (Path d : ds) {
                try {
                    Map<String, Object> j = Json.parseObject(Files.readString(d.resolve(JOURNAL), StandardCharsets.UTF_8));
                    if (DONE.equals(Json.str(j, "status", ""))) {
                        out.add(new Done(d, d.getFileName().toString(), j));
                    }
                } catch (IOException | RuntimeException e) {
                    // not a finished change
                }
            }
        } catch (IOException e) {
            return out;
        }
        out.sort(Comparator.comparing(Done::at).reversed());
        return out;
    }

    /** After an undo: this change is not offered again. */
    public static void forget(Done d) {
        deleteTree(d.dir());
    }

    public static void deleteTree(Path d) {
        if (!Files.exists(d)) {
            return;
        }
        try (Stream<Path> s = Files.walk(d)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // left over, harmless
                }
            });
        } catch (IOException ignored) {
            // left over, harmless
        }
    }
}
