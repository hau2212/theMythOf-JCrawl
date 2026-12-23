package themythofcrawl.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Json;

/**
 * V_16.13 (P2): {@code state.json} and its three older copies. A copy that does not read well is never used and never thrown
 * away; {@link #changed()} tells when somebody else wrote the file since this JCrawl last read or wrote it.
 */
final class StateFile {
    static final String NAME = FileStorage.STATE;
    static final String TMP = NAME + ".tmp";
    /** state.1.json = the save before; .2 at least 10 minutes older; .3 at least a day older. */
    static final int COPIES = 3;
    static final long SECOND_AGE_MS = 10 * 60_000L;
    static final long THIRD_AGE_MS = 24 * 3_600_000L;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    /** What the file was when this JCrawl last read or wrote it. */
    private record Seen(long size, long mtime, String sha) {
    }

    private final Path dir;
    private Seen seen;
    /** The current state.json is damaged: kept under another name at the next save. */
    private boolean damaged;
    private final List<String> notes = new ArrayList<>();
    private Map<String, Object> parsed;

    StateFile(Path dir) {
        this.dir = dir;
    }

    static Path copy(Path dir, int n) {
        return dir.resolve("state." + n + ".json");
    }

    /** What the user should know about the last {@link #read()}. */
    List<String> notes() {
        return List.copyOf(notes);
    }

    /** The parsed document of the last {@link #read()}, handed over once. */
    Map<String, Object> takeParsed() {
        Map<String, Object> m = parsed;
        parsed = null;
        return m;
    }

    /**
     * The newest copy that reads well. Null = this workspace never had one.
     *
     * @throws IllegalStateException there are copies, but none reads well
     */
    synchronized String read() {
        notes.clear();
        damaged = false;
        seen = null;
        parsed = null;
        List<Path> order = new ArrayList<>(List.of(dir.resolve(NAME), dir.resolve(TMP)));
        for (int i = 1; i <= COPIES; i++) {
            order.add(copy(dir, i));
        }
        StringBuilder why = new StringBuilder();
        boolean any = false;
        for (int i = 0; i < order.size(); i++) {
            Path p = order.get(i);
            byte[] data;
            try {
                data = readTwice(p);
            } catch (NoSuchFileException e) {
                if (i == 0) {
                    why.append(NAME).append(": không có file. ");
                }
                continue;
            } catch (IOException e) {
                any = true;
                why.append(p.getFileName()).append(": ").append(e.getMessage() == null ? e.toString() : e.getMessage()).append(". ");
                continue;
            }
            if (i == 0) {
                seen = seen(p, data);
            }
            any = true;
            String text = new String(data, StandardCharsets.UTF_8);
            String bad = problem(text);
            if (bad == null) {
                if (i > 0) {
                    notes.add("state.json không đọc được, đã dùng bản dự phòng lưu lúc " + shown(p) + " (" + p.getFileName() + "). "
                            + "Cây nhánh và vị trí có thể thiếu phần đổi sau giờ đó, request và response của API vẫn đủ.");
                    damaged = Files.exists(dir.resolve(NAME));
                }
                return text;
            }
            why.append(p.getFileName()).append(": ").append(bad).append(". ");
        }
        if (!any) {
            return null;
        }
        damaged = Files.exists(dir.resolve(NAME));
        throw new IllegalStateException(why.toString().trim());
    }

    private String problem(String text) {
        if (text.isBlank()) {
            return "file rỗng";
        }
        try {
            Map<String, Object> m = Json.parseObject(text);
            if (!m.containsKey("branches")) {
                return "thiếu cây nhánh";
            }
            parsed = m;
            return null;
        } catch (RuntimeException e) {
            return "file cụt hoặc sai định dạng";
        }
    }

    /** A sync client or a virus scanner may hold the file for a moment. */
    private static byte[] readTwice(Path p) throws IOException {
        try {
            return Files.readAllBytes(p);
        } catch (NoSuchFileException e) {
            throw e;
        } catch (IOException e) {
            try {
                Thread.sleep(200);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            return Files.readAllBytes(p);
        }
    }

    /** True when the file is not the one this JCrawl last read or wrote. Costs one file stat when nothing changed. */
    synchronized boolean changed() {
        Path p = dir.resolve(NAME);
        try {
            BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
            if (seen != null && a.size() == seen.size() && a.lastModifiedTime().toMillis() == seen.mtime()) {
                return false;
            }
            Seen now = seen(p, readTwice(p));
            if (seen != null && now.sha().equals(seen.sha())) {
                seen = now;                                  // copied or touched, same content
                return false;
            }
            return true;
        } catch (IOException e) {
            return false;                                    // gone or busy: the write itself decides
        }
    }

    synchronized void write(String json) {
        Path p = dir.resolve(NAME);
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve(TMP);
            try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer b = ByteBuffer.wrap(data);
                while (b.hasRemaining()) {
                    ch.write(b);
                }
                ch.force(true);                              // a power cut must not leave an empty file behind the rename
            }
            rotate(p);
            try {
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
            }
            damaged = false;
            seen = seen(p, data);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void rotate(Path p) {
        try {
            if (!Files.exists(p)) {
                return;
            }
            if (damaged) {
                Files.copy(p, dir.resolve("state.hong-" + LocalDateTime.now().format(STAMP) + ".json"), StandardCopyOption.REPLACE_EXISTING);
                return;                                      // the good copies stay where they are
            }
            long now = System.currentTimeMillis();
            Path one = copy(dir, 1);
            Path two = copy(dir, 2);
            Path three = copy(dir, 3);
            if (Files.exists(two) && (!Files.exists(three) || age(three, now) >= THIRD_AGE_MS)) {
                Files.copy(two, three, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
            if (Files.exists(one) && (!Files.exists(two) || age(two, now) >= SECOND_AGE_MS)) {
                Files.copy(one, two, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
            Files.copy(p, one, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (IOException e) {
            // a copy could not be made (file busy): saving the current state matters more
        }
    }

    private static long age(Path p, long now) throws IOException {
        return now - Files.getLastModifiedTime(p).toMillis();
    }

    private static String shown(Path p) {
        try {
            return LocalDateTime.ofInstant(Files.getLastModifiedTime(p).toInstant(), java.time.ZoneId.systemDefault()).format(SHOWN);
        } catch (IOException e) {
            return "không rõ";
        }
    }

    private static Seen seen(Path p, byte[] data) {
        long mtime;
        try {
            mtime = Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            mtime = -1;
        }
        return new Seen(data.length, mtime, sha(data));
    }

    static String sha(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
