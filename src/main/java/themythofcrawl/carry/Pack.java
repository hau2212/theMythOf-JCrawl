package themythofcrawl.carry;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import themythofcrawl.core.AppVersion;
import themythofcrawl.core.Json;
import themythofcrawl.store.FolderChange;

/**
 * V_16.13 (P3): the {@code .jcrawl} file carried between two computers: a zip inside {@link Sealed}. The first entry says what it
 * is; every other name must be one of the few known forms, so a file can never write outside its own folder.
 */
public final class Pack {
    public static final String EXT = ".jcrawl";
    public static final String INFO = "goi.json";
    /** Raised when an older JCrawl could not read the file correctly. */
    public static final int FORMAT = 1;
    public static final String TEMP = ".tam-";

    /** What a file is for. */
    public enum Kind { CLONE, RETURN, WORKSPACE }

    private static final String NAME = "[^/\\\\:*?\"<>|\\x00-\\x1F]{1,120}";
    private static final Pattern KNOWN = Pattern.compile("ws\\d{1,3}/(state\\.json|stt\\.json|nay\\.json\\.gz|apis/\\d{1,9}/[a-z0-9.]{1,40}"
            + "|ban-cha/goc-0\\.json\\.gz|ban-con/[0-9a-f]{8,40}\\.(json|cha\\.json\\.gz|con\\.json\\.gz))"
            + "|anh-qa/" + NAME + "/" + NAME + "|excel-chuan/" + NAME + "|du-an\\.json|cau-hinh-may\\.json|stt\\.json|anh-gui-khach\\.json|mau-mang-theo\\.json");

    private Pack() {
    }

    /** Writes the entries of a file. */
    public interface Content {
        void write(Entries to) throws IOException;
    }

    public interface Entries {
        void add(String name, byte[] data) throws IOException;
    }

    /**
     * Writes the whole file and reads it back once: a full or failing USB stick is noticed now, not at home. A file that was there
     * is only replaced by a complete one.
     */
    public static void write(Path file, char[] password, Map<String, Object> info, Content content) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            try (OutputStream out = Sealed.write(new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16), password);
                 ZipOutputStream zip = new ZipOutputStream(out)) {
                Map<String, Object> i = new LinkedHashMap<>();
                i.put("format", FORMAT);
                i.put("app", AppVersion.NAME);
                i.putAll(info);
                put(zip, INFO, Json.write(i).getBytes(StandardCharsets.UTF_8));
                content.write((name, data) -> {
                    if (!safe(name)) {
                        throw new IOException("Tên file không dùng được: " + name);
                    }
                    put(zip, name, data);
                });
            }
            try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                ch.force(true);
            }
            try (InputStream in = Sealed.read(new BufferedInputStream(Files.newInputStream(tmp), 1 << 16), password)) {
                Sealed.drain(in);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setLastModifiedTime(FileTime.fromMillis(0));
        zip.putNextEntry(e);
        zip.write(data);
        zip.closeEntry();
    }

    static boolean safe(String name) {
        if (!KNOWN.matcher(name).matches()) {
            return false;
        }
        for (String part : name.split("/")) {
            if (part.isBlank() || part.endsWith(".") || part.endsWith(" ") || part.equals("..")) {
                return false;
            }
        }
        return true;
    }

    /** A file whose content was checked wholly and lies in a folder of its own until it is closed. */
    public record Opened(Map<String, Object> info, Path dir, Path file) implements Closeable {
        public Kind kind() {
            return Kind.valueOf(Json.str(info, "kind", ""));
        }

        public String id() {
            return Json.str(info, "pack", "");
        }

        public List<Map<String, Object>> items() {
            return Json.list(info, "items").stream().map(Prints::map).toList();
        }

        public Path itemDir(Map<String, Object> item) {
            return dir.resolve(Json.str(item, "dir", ""));
        }

        /** Name of the computer that made it. */
        public String machine() {
            return Json.str(Json.obj(info, "machine"), "name", "");
        }

        public String machineId() {
            return Json.str(Json.obj(info, "machine"), "id", "");
        }

        public long at() {
            return Json.num(info, "at", 0);
        }

        @Override
        public void close() {
            FolderChange.deleteTree(dir);
        }
    }

    /**
     * Reads and checks the whole file. Nothing of the workspaces is touched.
     *
     * @param tempIn the folder the content is laid out in, on the disk of the workspaces
     * @throws IOException wrong password, damaged file, or made by a newer JCrawl; the message is for the user
     */
    public static Opened open(Path file, char[] password, Path tempIn) throws IOException {
        Files.createDirectories(tempIn);
        cleanUp(tempIn);
        Path dir = Files.createTempDirectory(tempIn, TEMP);
        boolean done = false;
        try (InputStream in = Sealed.read(new BufferedInputStream(Files.newInputStream(file), 1 << 16), password);
             ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry first = zip.getNextEntry();
            if (first == null || !first.getName().equals(INFO)) {
                throw new Sealed.Damaged("File không có phần mô tả, không dùng được.");
            }
            Map<String, Object> info;
            try {
                info = Json.parseObject(new String(zip.readNBytes(16 << 20), StandardCharsets.UTF_8));
                Kind.valueOf(Json.str(info, "kind", ""));
            } catch (RuntimeException e) {
                info = Map.of("format", Long.MAX_VALUE);
            }
            if (Json.num(info, "format", 0) > FORMAT) {
                throw new IOException("File này do JCrawl mới hơn tạo ra" + (Json.str(info, "app", "").isEmpty() ? "" : " (V_" + Json.str(info, "app", "")
                        + ")") + ". Cập nhật JCrawl ở máy này (đang là V_" + AppVersion.NAME + ") rồi thêm lại.");
            }
            for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                if (!safe(e.getName())) {
                    throw new Sealed.Damaged("File có thành phần lạ, không dùng: " + e.getName());
                }
                Path to = dir.resolve(e.getName()).normalize();
                if (!to.startsWith(dir)) {
                    throw new Sealed.Damaged("File có thành phần lạ, không dùng: " + e.getName());
                }
                Files.createDirectories(to.getParent());
                Files.copy(zip, to);
            }
            Sealed.drain(in);
            done = true;
            return new Opened(info, dir, file);
        } finally {
            if (!done) {
                FolderChange.deleteTree(dir);
            }
        }
    }

    /** What a computer that stopped left behind (a day old: another Burp may be reading a file right now). */
    static void cleanUp(Path in) {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(in, TEMP + "*")) {
            for (Path p : ds) {
                if (System.currentTimeMillis() - Files.getLastModifiedTime(p).toMillis() > 24 * 3_600_000L) {
                    FolderChange.deleteTree(p);
                }
            }
        } catch (IOException e) {
            // next time
        }
    }
}
