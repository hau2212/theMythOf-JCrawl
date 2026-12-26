package themythofcrawl.carry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import themythofcrawl.app.GroupCodec;
import themythofcrawl.core.Json;

/** V_16.13 (P3): a workspace as its documents, read from a folder that is not being written. */
public final class WsDoc {
    /** Messages of an API by file name. */
    public interface Messages {
        /** Null = there is no such file. */
        byte[] read(int gid, String name);
    }

    public final TreeMap<Integer, Map<String, Object>> apis = new TreeMap<>();
    /** Every number that has a folder, also of APIs whose document cannot be read. */
    public final TreeSet<Integer> numbers = new TreeSet<>();
    /** APIs whose document cannot be read: a merge never touches them. */
    public final List<Integer> unreadable = new ArrayList<>();
    public Map<String, Object> state = new LinkedHashMap<>();
    public final Messages messages;

    public WsDoc(Messages messages) {
        this.messages = messages;
    }

    public static WsDoc read(Path dir) {
        Path apis = dir.resolve("apis");
        WsDoc d = new WsDoc((gid, name) -> {
            Path p = apis.resolve(String.valueOf(gid)).resolve(name);
            try {
                return Files.isRegularFile(p) ? Files.readAllBytes(p) : null;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        try {
            Path state = dir.resolve("state.json");
            if (Files.isRegularFile(state)) {
                d.state = Json.parseObject(Files.readString(state, StandardCharsets.UTF_8));
            }
            if (Files.isDirectory(apis)) {
                try (DirectoryStream<Path> ds = Files.newDirectoryStream(apis)) {
                    for (Path p : ds) {
                        d.readApi(p);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        d.apis.keySet().removeAll(themythofcrawl.app.Removals.of(d.state));   // deleted a moment before JCrawl ended without closing
        d.state.remove(themythofcrawl.app.Removals.STATE);
        return d;
    }

    private void readApi(Path p) throws IOException {
        int gid;
        try {
            gid = Integer.parseInt(p.getFileName().toString());
        } catch (NumberFormatException e) {
            return;
        }
        numbers.add(gid);
        Path meta = p.resolve("meta.json");
        if (!Files.isRegularFile(meta)) {
            return;                                          // a number taken by a capture that did not finish
        }
        try {
            apis.put(gid, Json.parseObject(Files.readString(meta, StandardCharsets.UTF_8)));
        } catch (RuntimeException e) {
            unreadable.add(gid);
        }
    }

    /** The messages a document says it has, that are really there. */
    public Map<String, byte[]> messagesOf(int gid) {
        Map<String, byte[]> out = new LinkedHashMap<>();
        for (String n : GroupCodec.fileNames(apis.get(gid))) {
            byte[] b = messages.read(gid, n);
            if (b != null) {
                out.put(n, b);
            }
        }
        return out;
    }
}
