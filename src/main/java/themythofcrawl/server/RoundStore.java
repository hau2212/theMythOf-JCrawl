package themythofcrawl.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
    private static final java.util.regex.Pattern SAME_SECOND = java.util.regex.Pattern.compile("(\\d{8}-\\d{6})-(\\d{1,6})");

    private RoundStore() {
    }

    public static Path dir(Path workspace, String round) {
        return workspace.resolve("server-round").resolve(Text.nz(round).replaceAll("[^0-9A-Za-z_-]", ""));
    }

    public static Path save(Path workspace, String round, String rawJsonArray) throws IOException {
        Path d = dir(workspace, round);
        Files.createDirectories(d);
        String time = TS.format(LocalDateTime.now());
        // after every other one of this second, also when the first of them were removed already
        int n = 0;
        for (Path p : list(workspace, round)) {
            String o = order(p);
            n = Math.max(n, o.equals(time) ? 1 : o.startsWith(time + "-") ? Integer.parseInt(o.substring(time.length() + 1)) : 0);
        }
        Path f = d.resolve(time + (n == 0 ? "" : "-" + (n + 1)) + ".json");
        Files.writeString(f, rawJsonArray, StandardCharsets.UTF_8);
        List<Path> all = list(workspace, round);
        for (int i = KEEP; i < all.size(); i++) {
            Files.deleteIfExists(all.get(i));
        }
        return f;
    }

    /** "time-2.json" was written after "time.json" in the same second. */
    private static String order(Path f) {
        String n = f.getFileName().toString().replace(".json", "");
        java.util.regex.Matcher m = SAME_SECOND.matcher(n);
        return m.matches() ? m.group(1) + String.format(java.util.Locale.ROOT, "-%06d", Integer.parseInt(m.group(2))) : n;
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
        out.sort(java.util.Comparator.comparing(RoundStore::order).reversed());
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
            m.put("note", i.note());
            m.put("owner", i.owner());
            out.add(m);
        }
        return Json.write(out);
    }

    /** Snapshots of V_16.12 and older do not say the note and the owner: not the same as empty ones. */
    public static boolean hasNotes(Path f) {
        try (var in = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            char[] start = new char[64 * 1024];
            int n = 0;
            for (int k = in.read(start); k > 0; k = in.read(start, n, start.length - n)) {
                n += k;
                if (n == start.length) {
                    break;
                }
            }
            return new String(start, 0, n).contains("\"note\":");
        } catch (IOException e) {
            return false;
        }
    }

    /** What changed between two fetches. */
    public enum ChangeKind {
        NEW("API mới"), NAME("Đổi tên"), STATUS("Đổi tiến độ"), VULN("Đánh dấu có lỗ hổng"), MORE("Gửi thêm lần"),
        GONE("Không còn trên server"), NOTE("Đổi ghi chú"), OWNER("Đổi người làm"), UNVULN("Bỏ đánh dấu lỗ hổng");

        public final String label;

        ChangeKind(String label) {
            this.label = label;
        }
    }

    /**
     * V_16.13 (V6): {@code foundMs} is when JCrawl saw it, {@code seen} whether the user has looked at it since.
     */
    public record Change(ChangeKind kind, ServerItem item, String before, String after, long foundMs, boolean seen) {
        /** Who did it, as far as the server tells: who pushed the line, or who changed it last. "" = it does not tell. */
        public String by() {
            return kind == ChangeKind.GONE ? "" : kind == ChangeKind.NEW || kind == ChangeKind.MORE ? Text.nz(item.user()) : Text.nz(item.updatedBy());
        }

        /** When, in the server's words; "" when it does not tell. */
        public String when() {
            return kind == ChangeKind.GONE ? "" : kind == ChangeKind.NEW || Text.blank(item.updatedAt()) ? item.time() : item.updatedAt();
        }

        public Change asSeen() {
            return seen ? this : new Change(kind, item, before, after, foundMs, true);
        }
    }

    /** Lines kept of what the user has seen already; what they have not seen stays. */
    static final int KEEP_SEEN = 500;
    static final int KEEP_ALL = 5000;

    /**
     * V_16.13 (V6): what is new goes on top of what was not looked at yet, so fetching twice loses nothing. "Sent again"
     * is one line per API. Changes made by {@code me} count as seen.
     */
    public static List<Change> add(List<Change> log, List<Change> fresh, String me) {
        List<Change> out = new ArrayList<>();
        Map<String, Integer> more = new LinkedHashMap<>();
        for (Change c : fresh) {
            Change n = !Text.blank(me) && me.equalsIgnoreCase(c.by()) ? c.asSeen() : c;
            if (n.kind() == ChangeKind.MORE) {
                more.put(n.item().id(), out.size());
            }
            out.add(n);
        }
        int seen = (int) out.stream().filter(Change::seen).count();
        for (Change c : log) {
            Integer at = c.kind() == ChangeKind.MORE && !c.seen() ? more.get(c.item().id()) : null;
            if (at != null) {
                Change n = out.get(at);
                out.set(at, new Change(n.kind(), n.item(), c.before(), n.after(), n.foundMs(), false));
            } else if (out.size() < KEEP_ALL && (!c.seen() || seen++ < KEEP_SEEN)) {
                out.add(c);
            }
        }
        return out;
    }

    private static Path log(Path workspace, String round) {
        return dir(workspace, round).resolve("thay-doi.jsonl");
    }

    /** null when nothing was kept yet. */
    @SuppressWarnings("unchecked")
    public static List<Change> readChanges(Path workspace, String round) {
        Path f = log(workspace, round);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        List<Change> out = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                try {
                    if (Json.parse(line) instanceof Map<?, ?> m && m.get("item") instanceof Map<?, ?> i) {
                        out.add(new Change(ChangeKind.valueOf(String.valueOf(m.get("kind"))), ServerItem.from((Map<String, Object>) i),
                                Text.nz((String) m.get("before")), Text.nz((String) m.get("after")),
                                m.get("found") instanceof Number n ? n.longValue() : 0, Boolean.TRUE.equals(m.get("seen"))));
                    }
                } catch (RuntimeException ignored) {
                    // a cut line
                }
            }
        } catch (IOException e) {
            return null;
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public static void saveChanges(Path workspace, String round, List<Change> log) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (Change c : log) {
            Map<String, Object> i = (Map<String, Object>) ((List<Object>) Json.parse(toJson(List.of(c.item())))).get(0);
            i.remove("history");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", c.kind().name());
            m.put("before", c.before());
            m.put("after", c.after());
            m.put("found", c.foundMs());
            m.put("seen", c.seen());
            m.put("item", i);
            sb.append(Json.write(m)).append('\n');
        }
        Path f = log(workspace, round);
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.writeString(tmp, sb, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static List<Change> diff(List<ServerItem> before, List<ServerItem> after) {
        return diff(before, after, true, 0);
    }

    /** {@code notes}: the lines before know their note and owner (see {@link #hasNotes}). */
    public static List<Change> diff(List<ServerItem> before, List<ServerItem> after, boolean notes, long now) {
        Map<String, ServerItem> old = new LinkedHashMap<>();
        for (ServerItem i : before) {
            old.put(i.id(), i);
        }
        List<Change> out = new ArrayList<>();
        for (ServerItem n : after) {
            ServerItem o = old.remove(n.id());
            if (o == null) {
                out.add(new Change(ChangeKind.NEW, n, "", n.user(), now, false));
                continue;
            }
            if (!Text.nz(o.name()).equals(Text.nz(n.name()))) {
                out.add(new Change(ChangeKind.NAME, n, o.name(), n.name(), now, false));
            }
            if (!Text.nz(o.status()).equals(Text.nz(n.status()))) {
                out.add(new Change(ChangeKind.STATUS, n, o.status(), n.status(), now, false));
            }
            if (notes && !Text.nz(o.note()).equals(Text.nz(n.note()))) {
                out.add(new Change(ChangeKind.NOTE, n, o.note(), n.note(), now, false));
            }
            if (notes && !Text.nz(o.owner()).equals(Text.nz(n.owner()))) {
                out.add(new Change(ChangeKind.OWNER, n, o.owner(), n.owner(), now, false));
            }
            if (o.vulnerable() != n.vulnerable()) {
                out.add(new Change(n.vulnerable() ? ChangeKind.VULN : ChangeKind.UNVULN, n, "", "", now, false));
            }
            if (n.esCount() > o.esCount()) {
                out.add(new Change(ChangeKind.MORE, n, String.valueOf(o.esCount()), String.valueOf(n.esCount()), now, false));
            }
        }
        for (ServerItem gone : old.values()) {
            out.add(new Change(ChangeKind.GONE, gone, gone.name(), "", now, false));
        }
        return out;
    }
}
