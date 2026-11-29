package themythofcrawl.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_11.7: every fetch of a round is kept (no token inside) in the workspace: server-round/&lt;round&gt;/&lt;time&gt;.json,
 * the newest 20. Used offline and to see what changed since the last fetch.
 */
public final class RoundStore {
    public static final int KEEP = 20;
    static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private RoundStore() {
    }

    public static Path dir(Path workspace, String round) {
        return workspace.resolve("server-round").resolve(Text.nz(round).replaceAll("[^0-9A-Za-z_-]", ""));
    }

    public static Path save(Path workspace, String round, String rawJsonArray) throws IOException {
        Path d = dir(workspace, round);
        Files.createDirectories(d);
        Path f = d.resolve(TS.format(LocalDateTime.now()) + ".json");
        int n = 2;
        while (Files.exists(f)) {
            f = d.resolve(TS.format(LocalDateTime.now()) + "-" + n++ + ".json");
        }
        Files.writeString(f, rawJsonArray, StandardCharsets.UTF_8);
        List<Path> all = list(workspace, round);
        for (int i = KEEP; i < all.size(); i++) {
            Files.deleteIfExists(all.get(i));
        }
        return f;
    }

    /** Snapshots, newest first. */
    public static List<Path> list(Path workspace, String round) {
        List<Path> out = new ArrayList<>();
        Path d = dir(workspace, round);
        if (!Files.isDirectory(d)) {
            return out;
        }
        try (var s = Files.list(d)) {
            s.filter(p -> p.getFileName().toString().endsWith(".json")).forEach(out::add);
        } catch (IOException ignored) {
            // none
        }
        out.sort((a, b) -> b.getFileName().toString().compareTo(a.getFileName().toString()));
        return out;
    }

    @SuppressWarnings("unchecked")
    public static List<ServerItem> read(Path f) {
        List<ServerItem> out = new ArrayList<>();
        try {
            Object o = Json.parse(Files.readString(f, StandardCharsets.UTF_8));
            if (o instanceof List<?> l) {
                for (Object x : l) {
                    if (x instanceof Map<?, ?> m) {
                        out.add(ServerItem.from(new LinkedHashMap<>((Map<String, Object>) m)));
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // unreadable snapshot
        }
        return out;
    }

    /** Items as JSON (only the fields JCrawl reads; no token ever passes here). */
    public static String toJson(List<ServerItem> items) {
        List<Object> out = new ArrayList<>();
        for (ServerItem i : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", i.id());
            m.put("round", i.round());
            m.put("method", i.method());
            m.put("url", i.url());
            m.put("status_code", String.valueOf(i.statusCode()));
            m.put("user", i.user());
            m.put("name", i.name());
            m.put("status", i.status());
            m.put("vulnerable", i.vulnerable() ? Boolean.TRUE : null);
            m.put("es_requests_len", i.esCount());
            m.put("time", i.time());
            m.put("round_order", i.order());
            m.put("updated_at", i.updatedAt());
            m.put("updated_by", i.updatedBy());
            m.put("hash", i.hash());
            m.put("history", i.history());
            m.put("deleted", i.deleted());
            out.add(m);
        }
        return Json.write(out);
    }

    /** What changed between two fetches. */
    public enum ChangeKind {
        NEW("API mới"), NAME("Đổi vị trí (name)"), STATUS("Đổi trạng thái"), VULN("Đánh dấu vulnerable"), MORE("Gửi thêm lần"),
        GONE("Không còn trên server");

        public final String label;

        ChangeKind(String label) {
            this.label = label;
        }
    }

    public record Change(ChangeKind kind, ServerItem item, String before, String after) {
    }

    public static List<Change> diff(List<ServerItem> before, List<ServerItem> after) {
        Map<String, ServerItem> old = new LinkedHashMap<>();
        for (ServerItem i : before) {
            old.put(i.id(), i);
        }
        List<Change> out = new ArrayList<>();
        for (ServerItem n : after) {
            ServerItem o = old.remove(n.id());
            if (o == null) {
                out.add(new Change(ChangeKind.NEW, n, "", n.user()));
                continue;
            }
            if (!Text.nz(o.name()).equals(Text.nz(n.name()))) {
                out.add(new Change(ChangeKind.NAME, n, o.name(), n.name()));
            }
            if (!Text.nz(o.status()).equals(Text.nz(n.status()))) {
                out.add(new Change(ChangeKind.STATUS, n, o.status(), n.status()));
            }
            if (!o.vulnerable() && n.vulnerable()) {
                out.add(new Change(ChangeKind.VULN, n, "", "true"));
            }
            if (n.esCount() > o.esCount()) {
                out.add(new Change(ChangeKind.MORE, n, String.valueOf(o.esCount()), String.valueOf(n.esCount())));
            }
        }
        for (ServerItem gone : old.values()) {
            out.add(new Change(ChangeKind.GONE, gone, gone.name(), ""));
        }
        return out;
    }
}
