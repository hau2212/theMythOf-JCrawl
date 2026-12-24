package themythofcrawl.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;

/**
 * V_16.17 "Lịch sử ghi": every line JCrawl wrote on the tracking server, from what to what, kept with the round in the workspace. It is
 * what a write is stopped, continued and taken back from, also after Burp was closed. No token and no address of the server is in it.
 * Only the tracking thread writes; anybody may read.
 */
public final class WriteLog {
    /** What became of one line. */
    public enum State {
        LEFT("Chưa ghi"), SENDING("Không rõ đã vào chưa"), DONE("Đã ghi"), SAME("Đã đúng sẵn"), CLASH("Người khác vừa sửa"), FAILED("Không ghi được"),
        KEPT("Giữ bản trên server");

        public final String label;

        State(String label) {
            this.label = label;
        }

        /** The server has the value now. */
        public boolean there() {
            return this == DONE || this == SAME;
        }
    }

    /** One line to be written: the fields as they were shown, and as they shall be. */
    public record Want(String id, String method, String host, String path, Map<String, String> from, Map<String, String> to) {
        public Want {
            from = Map.copyOf(from);
            to = Map.copyOf(to);
        }

        public static Want of(ServerItem i, Map<String, String> to) {
            Map<String, String> from = new HashMap<>();
            to.keySet().forEach(k -> from.put(k, field(i, k)));
            return new Want(i.id(), i.method(), i.host(), i.pathWithQuery(), from, to);
        }

        /** The same line, to be written over {@code now}. */
        public Want over(Map<String, String> now) {
            return new Want(id, method, host, path, now, to);
        }
    }

    /** {@code now}: what the server says of these fields after it was tried; {@code who}: who changed it before. */
    public record Line(Want want, State state, String why, Map<String, String> now, String who, long at) {
        public static Line left(Want w) {
            return new Line(w, State.LEFT, "", Map.of(), "", 0);
        }
    }

    /** One "Ghi lên server". {@code of}: the write it takes back, "" = none. */
    public record Batch(String id, long at, String by, String what, String place, String round, String of, List<Line> lines) {
        public int count(State... s) {
            Set<State> of = Set.of(s);
            return (int) lines.stream().filter(l -> of.contains(l.state)).count();
        }

        public int there() {
            return count(State.DONE, State.SAME);
        }

        /** Not tried yet, or nobody knows: it can go on with these. */
        public List<Want> rest() {
            return lines.stream().filter(l -> l.state == State.LEFT || l.state == State.SENDING).map(Line::want).toList();
        }

        public List<Want> failed() {
            return lines.stream().filter(l -> l.state == State.FAILED).map(Line::want).toList();
        }
    }

    public static final int KEEP = 200;
    /** The file is written anew when it has grown to this. */
    static final long BIG = 4_000_000;
    private static final String FILE = "ghi.jsonl";
    private final Path file;
    private volatile List<Batch> all = List.of();

    /** {@code file} null = nothing is kept (the workspace is not on the disk). */
    private WriteLog(Path file) {
        this.file = file;
    }

    public static String field(ServerItem i, String k) {
        return Text.nz(switch (k) {
            case "name" -> i.name();
            case "note" -> i.note();
            case "owner" -> i.owner();
            default -> "";
        });
    }

    /** Tells one server and round from another without naming the server. */
    public static String mark(String place) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(place.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(h, 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ the file
    /** The log of a round; what cannot be read is left out. Reads the disk. */
    public static WriteLog open(Path workspace, String round) {
        WriteLog l = new WriteLog(workspace == null ? null : RoundStore.dir(workspace, round).resolve(FILE));
        l.load();
        return l;
    }

    @SuppressWarnings("unchecked")
    private void load() {
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        Map<String, Batch> m = new LinkedHashMap<>();
        Map<String, Line[]> lines = new HashMap<>();
        boolean bad = false;
        // a file that was cut off in the middle of a letter must not lose the rest
        try (BufferedReader r = new BufferedReader(new java.io.InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8))) {
            for (String s = r.readLine(); s != null; s = r.readLine()) {
                try {
                    if (!s.isBlank() && Json.parse(s) instanceof Map<?, ?> o) {
                        take((Map<String, Object>) o, m, lines);
                    }
                } catch (RuntimeException e) {
                    bad = true;                          // Burp was killed while it was written
                }
            }
        } catch (IOException e) {
            return;
        }
        List<Batch> l = new ArrayList<>();
        m.values().forEach(b -> l.add(with(b, List.of(lines.get(b.id)))));
        all = List.copyOf(l.subList(Math.max(0, l.size() - KEEP), l.size()));
        try {
            if (bad || cut() || l.size() > KEEP + 50 || Files.size(file) > BIG) {
                rewrite();
            }
        } catch (IOException | UncheckedIOException e) {
            // the old file is still there
        }
    }

    /** The last line has no end: the next one would be written behind it. */
    private boolean cut() throws IOException {
        try (java.nio.channels.SeekableByteChannel c = Files.newByteChannel(file)) {
            java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(1);
            return c.size() > 0 && c.position(c.size() - 1).read(b) == 1 && b.get(0) != '\n';
        }
    }

    private static Batch with(Batch b, List<Line> l) {
        return new Batch(b.id, b.at, b.by, b.what, b.place, b.round, b.of, List.copyOf(l));
    }

    @SuppressWarnings("unchecked")
    private static void take(Map<String, Object> o, Map<String, Batch> m, Map<String, Line[]> lines) {
        String id = str(o.get("id"));
        if (o.get("lines") instanceof List<?> l) {
            List<Line> of = new ArrayList<>();
            for (Object x : l) {
                Map<String, Object> w = (Map<String, Object>) x;
                of.add(Line.left(new Want(str(w.get("id")), str(w.get("method")), str(w.get("host")), str(w.get("path")), fields(w.get("from")), fields(w.get("to")))));
            }
            m.put(id, new Batch(id, num(o.get("at")), str(o.get("by")), str(o.get("what")), str(o.get("place")), str(o.get("round")), str(o.get("of")), List.of()));
            lines.put(id, of.toArray(new Line[0]));
            return;
        }
        Line[] of = lines.get(id);
        int i = (int) num(o.get("line"));
        if (of != null && i >= 0 && i < of.length) {
            of[i] = new Line(of[i].want, State.valueOf(str(o.get("state"))), str(o.get("why")), fields(o.get("now")), str(o.get("who")), num(o.get("at")));
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static long num(Object o) {
        return o instanceof Number n ? n.longValue() : 0;
    }

    private static Map<String, String> fields(Object o) {
        Map<String, String> out = new HashMap<>();
        if (o instanceof Map<?, ?> m) {
            m.forEach((k, v) -> {
                if (TrackingClient.WRITABLE.contains(String.valueOf(k))) {
                    out.put(String.valueOf(k), str(v));
                }
            });
        }
        return out;
    }

    private static String head(Batch b) {
        List<Object> l = new ArrayList<>();
        for (Line x : b.lines) {
            Map<String, Object> w = new LinkedHashMap<>();
            w.put("id", x.want.id);
            w.put("method", x.want.method);
            w.put("host", x.want.host);
            w.put("path", x.want.path);
            w.put("from", x.want.from);
            w.put("to", x.want.to);
            l.add(w);
        }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("id", b.id);
        o.put("at", b.at);
        o.put("by", b.by);
        o.put("what", b.what);
        o.put("place", b.place);
        o.put("round", b.round);
        o.put("of", b.of);
        o.put("lines", l);
        return Json.write(o);
    }

    private static String line(String id, int i, Line x) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("id", id);
        o.put("line", i);
        o.put("state", x.state.name());
        o.put("why", x.why);
        o.put("now", x.now);
        o.put("who", x.who);
        o.put("at", x.at);
        return Json.write(o);
    }

    private void append(String s) {
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, s + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void rewrite() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (Batch b : all) {
            sb.append(head(b)).append('\n');
            for (int i = 0; i < b.lines.size(); i++) {
                if (b.lines.get(i).state != State.LEFT) {
                    sb.append(line(b.id, i, b.lines.get(i))).append('\n');
                }
            }
        }
        Path t = file.resolveSibling(FILE + ".tmp");
        Files.writeString(t, sb, StandardCharsets.UTF_8);
        try {
            Files.move(t, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(t, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ------------------------------------------------------------------ writing
    /** Newest last. */
    public List<Batch> all() {
        return all;
    }

    public Batch of(String id) {
        return all.stream().filter(b -> b.id.equals(id)).findFirst().orElse(null);
    }

    /** Written down before the first line goes out, so that it can go on after anything that happens. */
    public Batch begin(String by, String what, String place, String round, String of, List<Want> wants) {
        Batch b = new Batch(Long.toString(System.currentTimeMillis(), 36) + "-" + Integer.toString(all.size(), 36) + Integer.toString((int) (Math.random() * 46_656), 36),
                System.currentTimeMillis(), Text.nz(by), what, mark(place), round, Text.nz(of), wants.stream().map(Line::left).toList());
        append(head(b));
        List<Batch> l = new ArrayList<>(all);
        l.add(b);
        all = List.copyOf(l.subList(Math.max(0, l.size() - KEEP), l.size()));
        return b;
    }

    /** What became of line {@code i}. Throws when it cannot be kept on the disk; it is known until Burp is closed all the same. */
    public Batch set(String id, int i, Line x) {
        Batch b = of(id);
        if (b == null || i < 0 || i >= b.lines.size()) {
            return b;
        }
        Line[] l = b.lines.toArray(new Line[0]);
        l[i] = x;
        Batch now = with(b, Arrays.asList(l));
        all = all.stream().map(o -> o.id.equals(id) ? now : o).toList();
        append(line(id, i, x));                          // known here also when the disk is full
        return now;
    }

    // ------------------------------------------------------------------ what can be done with it
    /** The lines of a write that can be taken back: written by it, and not taken back since. */
    public List<Want> back(Batch b) {
        Set<String> gone = new LinkedHashSet<>();
        all.stream().filter(x -> x.of.equals(b.id)).forEach(x -> x.lines.stream().filter(l -> l.state.there()).forEach(l -> gone.add(l.want.id)));
        List<Want> out = new ArrayList<>();
        for (Line l : b.lines) {
            if (l.state == State.DONE && !gone.contains(l.want.id)) {
                Map<String, String> now = new HashMap<>(l.want.to);
                now.putAll(l.now);
                now.keySet().retainAll(l.want.to.keySet());
                out.add(new Want(l.want.id, l.want.method, l.want.host, l.want.path, now, l.want.from));
            }
        }
        return out;
    }

    /** The newest write with something to take back, null = none. */
    public Batch last(String place) {
        String m = mark(place);
        for (int i = all.size() - 1; i >= 0; i--) {
            Batch b = all.get(i);
            if (b.place.equals(m) && b.of.isEmpty() && !back(b).isEmpty()) {
                return b;
            }
        }
        return null;
    }

    /** A line somebody else changed first, still to be decided on. */
    public record Clash(String batch, int line, Line of) {
    }

    /** By the id of the line; a later write of the same line, or a decision, settles it. What a write that takes back passed over is none. */
    public Map<String, Clash> clashes(String place) {
        String m = mark(place);
        Map<String, Clash> out = new LinkedHashMap<>();
        for (Batch b : all) {
            if (!b.place.equals(m)) {
                continue;
            }
            for (int i = 0; i < b.lines.size(); i++) {
                Line l = b.lines.get(i);
                if (l.state == State.CLASH && b.of.isEmpty()) {
                    out.put(l.want.id, new Clash(b.id, i, l));
                } else if (l.state.there() || l.state == State.KEPT) {
                    out.remove(l.want.id);
                }
            }
        }
        return out;
    }
}
