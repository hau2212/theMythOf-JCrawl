package themythofcrawl.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import themythofcrawl.app.SaveHold;
import themythofcrawl.app.Storage;
import themythofcrawl.core.AppVersion;
import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;

/**
 * A workspace folder: state.json + apis/&lt;gid&gt;/meta.json and the raw messages of each API. Only the
 * APIs that changed are rewritten, and messages are read back only when shown or sent.
 *
 * <p>V_16.13 (P2): state.json has older copies ({@link StateFile}), a list of what the folder holds ({@link Manifest}), and
 * nothing is written while the engine holds saving ({@link #hold}): new messages then wait in memory.
 */
public final class FileStorage implements Storage {
    public static final String META = "workspace.json";
    public static final String STATE = "state.json";
    static final String API_META = "meta.json";
    /** An API document at least {@link #OLD_AGE_MS} older than the last one written, so a power cut never takes both. */
    static final String API_META_OLD = "meta.cu.json";
    static final long OLD_AGE_MS = 60_000L;
    static final String LOCK = ".dang-mo";
    private final Path dir;
    private final String name;
    private final StateFile state;
    private final Manifest manifest;
    private volatile String machineId = "";
    private volatile long saveNo;
    /** Messages written while saving is on hold, not on disk yet. */
    private final Map<Path, byte[]> held = new LinkedHashMap<>();
    private volatile boolean holding;
    /** APIs opened from their older document: the broken one is kept beside it and written again. */
    private final Set<Integer> outdated = ConcurrentHashMap.newKeySet();
    private FileChannel lockChannel;
    private FileLock lock;

    /** A merge that was cut off was taken back before this folder was read, or null. */
    private final String recovered;

    public FileStorage(Path dir, String name) {
        this.recovered = FolderChange.recover(dir);
        this.dir = dir;
        this.name = name;
        this.state = new StateFile(dir);
        this.manifest = new Manifest(dir);
        try {
            Files.createDirectories(dir.resolve("apis"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Path dir() {
        return dir;
    }

    /** This computer's id, written next to every save. */
    public FileStorage by(Machine m) {
        machineId = m == null ? "" : m.id();
        return this;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String location() {
        return dir.toAbsolutePath().toString();
    }

    private Path apiDir(int gid) {
        return dir.resolve("apis").resolve(String.valueOf(gid));
    }

    static void writeAtomic(Path target, byte[] data) {
        try {
            Files.createDirectories(target.getParent());
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.write(tmp, data);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Blob put(int gid, String file, byte[] data) {
        if (data == null) {
            return null;
        }
        Path p = apiDir(gid).resolve(file);
        synchronized (held) {
            if (holding) {
                held.put(p, data);
                return new Blob.Mem(data);
            }
        }
        writeAtomic(p, data);
        manifest.touch(gid);
        return new FileBlob(p, data.length);
    }

    @Override
    public Blob blob(int gid, String file) {
        Path p = apiDir(gid).resolve(file);
        synchronized (held) {
            byte[] h = held.get(p);
            if (h != null) {
                return new Blob.Mem(h);
            }
        }
        try {
            return Files.isRegularFile(p) ? new FileBlob(p, (int) Files.size(p)) : null;
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public void drop(int gid, String file) {
        synchronized (held) {
            held.remove(apiDir(gid).resolve(file));
            if (holding) {
                return;
            }
        }
        manifest.touch(gid);
        try {
            Files.deleteIfExists(apiDir(gid).resolve(file));
        } catch (IOException ignored) {
            // left over, harmless
        }
    }

    /** Every document is tried, also after one failed (a file that is busy must not keep the others from being saved). */
    @Override
    public void saveGroups(Collection<ApiGroup> groups, Function<ApiGroup, String> codec) {
        RuntimeException first = null;
        for (ApiGroup g : groups) {
            try {
                Path d = apiDir(g.gid());
                if (Files.isDirectory(d) || g.origRequest() != null) {
                    Path meta = d.resolve(API_META);
                    byte[] doc = codec.apply(g).getBytes(StandardCharsets.UTF_8);
                    keepOld(g.gid(), meta);
                    writeAtomic(meta, doc);
                    manifest.touch(g.gid());
                }
            } catch (RuntimeException e) {
                first = first == null ? e : first;
            }
        }
        if (first != null) {
            throw first;
        }
    }

    private void keepOld(int gid, Path meta) {
        try {
            if (!Files.isRegularFile(meta)) {
                return;
            }
            Path old = meta.resolveSibling(API_META_OLD);
            if (outdated.remove(gid)) {
                Files.copy(meta, meta.resolveSibling("meta.hong.json"), StandardCopyOption.REPLACE_EXISTING);
            } else if (!Files.exists(old) || System.currentTimeMillis() - Files.getLastModifiedTime(old).toMillis() >= OLD_AGE_MS) {
                Files.copy(meta, old, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            // no older copy this time
        }
    }

    @Override
    public void deleteGroup(int gid) {
        synchronized (held) {
            held.keySet().removeIf(p -> p.startsWith(apiDir(gid)));
            if (holding) {
                return;
            }
        }
        manifest.remove(gid);
        Path d = apiDir(gid);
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
            // nothing else to do
        }
    }

    @Override
    public boolean reserve(int gid) {
        Path d = apiDir(gid);
        if (holding) {
            return !Files.exists(d);
        }
        try {
            Files.createDirectory(d);
            return true;
        } catch (FileAlreadyExistsException e) {
            return false;
        } catch (IOException e) {
            return true;                                     // the write that follows reports it
        }
    }

    @Override
    public List<String> loadGroupDocs() {
        List<String> out = new ArrayList<>();
        loadGroups(out::add);
        return out;
    }

    @Override
    public List<String> loadGroups(Consumer<String> reader) {
        List<Path> dirs = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir.resolve("apis"))) {
            ds.forEach(dirs::add);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<String> notes = new ArrayList<>();
        List<Integer> bad = new ArrayList<>();
        outdated.clear();
        for (Path d : dirs) {
            boolean any = false;
            boolean read = false;
            for (String f : List.of(API_META, API_META_OLD)) {
                Path meta = d.resolve(f);
                if (!Files.isRegularFile(meta)) {
                    continue;
                }
                any = true;
                try {
                    reader.accept(Files.readString(meta, StandardCharsets.UTF_8));
                    read = true;
                    if (f.equals(API_META_OLD)) {
                        outdated.add(Integer.parseInt(d.getFileName().toString()));
                    }
                    break;
                } catch (IOException | RuntimeException e) {
                    // the older copy is next
                }
            }
            if (any && !read) {
                try {
                    bad.add(Integer.parseInt(d.getFileName().toString()));
                } catch (NumberFormatException e) {
                    // not an API folder
                }
            }
        }
        if (!outdated.isEmpty()) {
            notes.add(outdated.size() + " API có file thông tin bị hỏng, đã dùng bản lưu trước đó.");
        }
        if (!bad.isEmpty()) {
            bad.sort(null);
            notes.add("Không đọc được " + bad.size() + " API: " + Manifest.names(bad) + ". File vẫn còn trong thư mục apis, không bị xóa.");
        }
        return notes;
    }

    @Override
    public Set<Integer> outdated() {
        return Set.copyOf(outdated);
    }

    /** Highest number in use on disk, also of APIs that cannot be read. */
    @Override
    public int highestNumber() {
        int max = 0;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir.resolve("apis"))) {
            for (Path d : ds) {
                try {
                    max = Math.max(max, Integer.parseInt(d.getFileName().toString()));
                } catch (NumberFormatException e) {
                    // not an API folder
                }
            }
        } catch (IOException e) {
            return max;
        }
        return max;
    }

    @Override
    public void saveState(String json) {
        state.write(json);
    }

    @Override
    public void saved(long no) {
        saveNo = no;
        if (manifest.due(System.currentTimeMillis())) {
            manifest.write(no, machineId, AppVersion.NAME);
        }
    }

    @Override
    public String loadState() {
        String s = state.read();
        if (s == null && hasApis()) {
            throw new IllegalStateException("state.json: không có file, trong khi thư mục apis vẫn có API.");
        }
        return s;
    }

    @Override
    public Map<String, Object> readState() {
        String s = loadState();
        Map<String, Object> m = state.takeParsed();
        return s == null ? Map.of() : m != null ? m : Json.parseObject(s);
    }

    @Override
    public List<String> stateNotes() {
        if (recovered == null) {
            return state.notes();
        }
        List<String> l = new ArrayList<>(state.notes());
        l.add(recovered);
        return l;
    }

    private boolean hasApis() {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir.resolve("apis"))) {
            for (Path d : ds) {
                if (Files.isRegularFile(d.resolve(API_META))) {
                    return true;
                }
            }
        } catch (IOException e) {
            return false;
        }
        return false;
    }

    // ------------------------------------------------------------------ V_16.13: one writer at a time
    @Override
    public SaveHold attach() {
        manifest.read();
        try {
            lockChannel = FileChannel.open(dir.resolve(LOCK), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            // the locked byte is far behind the end of the empty file, so a sync client can still read the file
            lock = lockChannel.tryLock(Long.MAX_VALUE - 1, 1, false);
            if (lock == null) {
                lockChannel.close();
                lockChannel = null;
                return new SaveHold(SaveHold.Kind.LOCKED, "Workspace này đang mở ở một cửa sổ Burp khác trên máy này.");
            }
        } catch (OverlappingFileLockException e) {
            closeLock();                                     // this very Burp (extension loaded again): not another one
        } catch (IOException | UnsupportedOperationException e) {
            closeLock();                                     // a drive without locks: changes are still noticed at each save
        }
        return null;
    }

    private void closeLock() {
        try {
            if (lock != null && lock.isValid()) {
                lock.release();
            }
            if (lockChannel != null) {
                lockChannel.close();
            }
        } catch (IOException e) {
            // released with the process
        }
        lock = null;
        lockChannel = null;
    }

    @Override
    public SaveHold check() {
        if (!Files.isDirectory(dir.resolve("apis"))) {
            return new SaveHold(SaveHold.Kind.GONE, "Không thấy thư mục workspace: " + dir);
        }
        return state.changed() ? new SaveHold(SaveHold.Kind.CHANGED,
                "state.json trên đĩa vừa bị một nơi khác ghi (một cửa sổ Burp khác, máy khác qua thư mục đồng bộ, hoặc chép đè).") : null;
    }

    @Override
    public void hold(boolean on) {
        if (on) {
            synchronized (held) {
                holding = true;
            }
            return;
        }
        while (true) {                                       // one by one: a write that fails leaves the rest waiting
            Map.Entry<Path, byte[]> next;
            synchronized (held) {
                if (held.isEmpty()) {
                    holding = false;
                    return;
                }
                next = Map.entry(held.keySet().iterator().next(), held.values().iterator().next());
            }
            writeAtomic(next.getKey(), next.getValue());
            manifest.touch(Integer.parseInt(next.getKey().getParent().getFileName().toString()));
            synchronized (held) {
                held.remove(next.getKey(), next.getValue());
            }
        }
    }

    @Override
    public boolean heldMessages() {
        synchronized (held) {
            return !held.isEmpty();
        }
    }

    @Override
    public List<String> verify(long stateSave, BooleanSupplier stop) {
        return manifest.verify(stateSave, stop);
    }

    /** The computer that saved this workspace last ("" = unknown). */
    public String savedBy() {
        return manifest.machine();
    }

    private volatile boolean left;

    @Override
    public void leave() {
        left = true;
    }

    @Override
    public void close() {
        if (!left && !holding && saveNo > 0 && Files.isDirectory(dir.resolve("apis"))) {
            try {
                manifest.write(saveNo, machineId, AppVersion.NAME);
            } catch (RuntimeException e) {
                // only used to notice problems
            }
        }
        closeLock();
    }

    /** Message bytes in a file, read when needed. */
    record FileBlob(Path path, int size) implements Blob {
        @Override
        public byte[] bytes() {
            try {
                return Files.readAllBytes(path);
            } catch (IOException e) {
                return null;
            }
        }
    }
}
