package themythofcrawl.store;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * V_16.21: a project folder (its workspaces, pictures, Excel files, backups) copied to another place. It grows beside its place under another
 * name and gets its own only when it is whole; the folder it is copied from is never touched. Not on the EDT.
 */
public final class ProjectCopy {
    /** Told while it goes on. */
    public interface Steps {
        void at(int done, int of);

        boolean stopped();
    }

    /** Stopped by the user: nothing is left at the new place. */
    public static final class Stopped extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Stopped() {
            super("Đã dừng, chưa đổi gì");
        }
    }

    private record Of(long size, long time) {
    }

    private final Path from, to, grows;
    /** How each file was just before it was copied: looked at here and not at the copy, whose times another disk may round. */
    private final Map<Path, Of> taken = new HashMap<>();

    /** {@code root}: the folder the user chose; the project goes to {@link #to}. */
    public ProjectCopy(Path from, Path root) {
        this.from = from.toAbsolutePath().normalize();
        to = target(from, root);
        grows = to.resolveSibling(to.getFileName() + ".dang-chep");
    }

    public static Path target(Path from, Path root) {
        Path r = root.toAbsolutePath().normalize();
        return (r.endsWith(Workspaces.FOLDER) ? r : r.resolve(Workspaces.FOLDER)).resolve(from.toAbsolutePath().normalize().getFileName().toString());
    }

    public Path to() {
        return to;
    }

    /** Why it cannot go there, null = it can. */
    public static String wrong(Path from, Path root) {
        Path f = from.toAbsolutePath().normalize(), t = target(from, root), r = root.toAbsolutePath().normalize();
        if (!Files.isDirectory(r)) {
            return "Chưa có thư mục này.";
        }
        if (t.equals(f)) {
            return "Dự án đang nằm ở đây rồi.";
        }
        if (t.startsWith(f) || real(r).startsWith(real(f))) {
            return "Thư mục này nằm trong chính dự án. Chọn chỗ khác.";
        }
        if (Files.exists(t)) {
            return "Ở đây đã có dự án cùng tên: " + t + ".";
        }
        return Files.isWritable(r) ? null : "Không có quyền ghi vào thư mục này.";
    }

    private static Path real(Path p) {
        try {
            return p.toRealPath();
        } catch (IOException e) {
            return p;
        }
    }

    /** Names of the workspaces of the project that a Burp has open, besides {@code mine}: what is written there from now on would stay in the old folder. */
    public static List<String> openElsewhere(Path from, Path mine) {
        List<String> l = new ArrayList<>();
        try (Stream<Path> d = Files.list(from)) {
            for (Path w : (Iterable<Path>) d.sorted()::iterator) {
                Path lock = w.resolve(FileStorage.LOCK);
                if (!w.toAbsolutePath().normalize().equals(mine.toAbsolutePath().normalize()) && Files.isRegularFile(lock) && FolderChange.held(lock)) {
                    l.add(Workspaces.info(w) == null ? w.getFileName().toString() : Workspaces.info(w).name());
                }
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return l;
    }

    /** How many files there are and how large they are together. */
    public record Size(int files, long bytes) {
    }

    public static Size size(Path from) throws IOException {
        Map<Path, Of> l = files(from);
        return new Size(l.size(), l.values().stream().mapToLong(Of::size).sum());
    }

    /** What can be made again or belongs to a Burp that is open stays. */
    private static boolean left(Path p) {
        String n = p.getFileName().toString();
        return n.endsWith(".tmp") || n.equals(FileStorage.LOCK);
    }

    private static Map<Path, Of> files(Path in) throws IOException {
        Map<Path, Of> l = new LinkedHashMap<>();
        Files.walkFileTree(in, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path p, BasicFileAttributes a) {
                if (a.isRegularFile() && !left(p)) {
                    l.put(in.relativize(p), new Of(a.size(), a.lastModifiedTime().to(TimeUnit.NANOSECONDS)));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path p, IOException e) throws IOException {
                if (e instanceof NoSuchFileException) {
                    return FileVisitResult.CONTINUE;         // replaced this very moment: seen the next time
                }
                throw e;
            }
        });
        return l;
    }

    /** Copies what is new or different since the last time and takes away what is gone: the second time is quick. */
    public void take(Steps s) throws IOException {
        Map<Path, Of> want = files(from);
        Set<Path> have = Files.isDirectory(grows) ? files(grows).keySet() : Set.of();
        long need = 0;
        for (Map.Entry<Path, Of> e : want.entrySet()) {
            need += e.getValue().equals(taken.get(e.getKey())) ? 0 : e.getValue().size;
        }
        Files.createDirectories(grows);
        long room = Files.getFileStore(grows).getUsableSpace();
        if (room > 0 && need > room) {
            throw new IOException("Chỗ mới không đủ trống: cần " + mb(need) + ", còn " + mb(room) + ".");
        }
        for (Path p : have) {
            if (!want.containsKey(p)) {
                Files.deleteIfExists(grows.resolve(p.toString()));
            }
        }
        taken.keySet().retainAll(want.keySet());
        int n = 0;
        for (Map.Entry<Path, Of> e : want.entrySet()) {
            if (s.stopped()) {
                throw new Stopped();
            }
            if (!e.getValue().equals(taken.get(e.getKey()))) {
                one(e.getKey());
                taken.put(e.getKey(), e.getValue());
            }
            s.at(++n, want.size());
        }
        try (Stream<Path> d = Files.walk(from)) {                // folders that are empty now are looked for later
            for (Path p : (Iterable<Path>) d.filter(x -> Files.isDirectory(x, LinkOption.NOFOLLOW_LINKS))::iterator) {
                Files.createDirectories(grows.resolve(from.relativize(p).toString()));
            }
        }
    }

    private void one(Path p) throws IOException {
        Path a = from.resolve(p), b = grows.resolve(p.toString());
        Files.createDirectories(b.getParent());
        try {
            Files.copy(a, b, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (NoSuchFileException e) {
            Files.deleteIfExists(b);                             // gone since it was listed
        }
    }

    private static String mb(long bytes) {
        return Math.max(1, Math.round(bytes / 1048576.0)) + " MB";
    }

    /** It is whole: what points into the old folder points into the new one, and it gets its name. */
    public void finish() throws IOException {
        try (Stream<Path> d = Files.list(grows)) {
            for (Path w : (Iterable<Path>) d.filter(x -> Files.isRegularFile(x.resolve(FileStorage.META)))::iterator) {
                for (String key : List.of("parent", Workspaces.COPY_OF)) {
                    String v = Workspaces.metaValue(w, key);
                    Path at = v.isBlank() ? null : place(v);
                    if (at != null && at.startsWith(from)) {
                        Workspaces.setMeta(w, key, to.resolve(from.relativize(at).toString()).toString());
                    }
                }
            }
        }
        if (Files.exists(to)) {
            throw new IOException("Vừa có thư mục khác cùng tên ở " + to + ".");
        }
        try {
            Files.move(grows, to, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(grows, to);
        }
    }

    private static Path place(String s) {
        try {
            return Path.of(s).toAbsolutePath().normalize();
        } catch (java.nio.file.InvalidPathException e) {
            return null;
        }
    }

    /** The copy that is not finished is taken away; the project itself is where it was. */
    public void drop() {
        if (!Files.isDirectory(grows)) {
            return;
        }
        try (Stream<Path> s = Files.walk(grows)) {
            for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            // what cannot be deleted is an unfinished copy with a name that says so
        }
    }
}
