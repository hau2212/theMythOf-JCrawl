package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

import themythofcrawl.core.Config;
import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Service;

/**
 * V_16.14: which lines of a merged workspace are one API, worked out by a second engine before anything is written: so that the
 * merge is one change, and taking it back gives exactly what was there. Nothing on the disk is touched and nothing is sent.
 */
public final class LineUp implements Storage {
    /** What decides how APIs are compared, from the engine the user sees. */
    public record Settings(Config config, String placeholders) {
    }

    /** Messages of the workspace as it is going to be. Null = there is none. */
    public interface Messages {
        byte[] read(int gid, String name);
    }

    private final Map<Integer, String> docs = new TreeMap<>();
    private final Map<Integer, Map<String, byte[]>> put = new HashMap<>();
    private final Map<Integer, Map<String, Object>> changed = new TreeMap<>();
    private final Map<Integer, Set<String>> files = new HashMap<>();
    private final Messages messages;
    private final int highest;
    private volatile String state;

    private LineUp(Map<Integer, Map<String, Object>> docs, Map<String, Object> state, Messages messages, int highest) {
        docs.forEach((g, d) -> {
            this.docs.put(g, Json.write(d));
            files.put(g, GroupCodec.fileNames(d));
        });
        this.state = Json.write(state);
        this.messages = messages;
        this.highest = highest;
    }

    /**
     * Not on the EDT.
     *
     * @param docs    every API, by its number
     * @param highest the highest number in use, also of APIs that cannot be read
     */
    public static LineUp run(Map<Integer, Map<String, Object>> docs, Map<String, Object> state, Messages messages, int highest, Settings how) {
        LineUp up = new LineUp(docs, state, messages, highest);
        RuntimeException[] bad = new RuntimeException[1];
        Thread t = new Thread(() -> {
            Prefs p = Prefs.memory();
            p.set(Engine.PREF_EXCEL_PLACEHOLDERS, how.placeholders());
            Engine e = new Engine(NOWHERE, p, null, true);
            try {
                Config c = how.config().copy();
                c.captureEnabled = false;
                c.autoSend = false;
                e.applyConfig(c);
                e.open(up);
                e.sameApi().awaitRead();
                e.sameApi().settleNow();
                if (!e.flush()) {
                    throw new IllegalStateException("Chưa xếp được các dòng sau khi gộp: " + e.saveError());
                }
            } catch (RuntimeException x) {
                bad[0] = x;
            } finally {
                e.close();
            }
        }, "JCrawl-xep-dong");
        t.setDaemon(true);
        t.start();
        boolean interrupted = false;
        while (true) {
            try {
                t.join();
                break;
            } catch (InterruptedException x) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        if (bad[0] != null) {
            throw bad[0];
        }
        return up;
    }

    /** The documents that are another now, also of new lines. */
    public Map<Integer, Map<String, Object>> changed() {
        return changed;
    }

    /** Bytes written for an API, or null: the message is the one it was. */
    public byte[] written(int gid, String name) {
        Map<String, byte[]> m = put.get(gid);
        return m == null ? null : m.get(name);
    }

    public Map<String, Object> state() {
        return Json.parseObject(state);
    }

    private static final Bridge NOWHERE = new Bridge() {
        @Override
        public Sent send(Service s, byte[] request) {
            throw new IllegalStateException("không gửi gì khi gộp");
        }

        @Override
        public void toRepeater(Service s, byte[] request, String tab) {
        }

        @Override
        public void out(String line) {
        }

        @Override
        public void err(String line) {
        }

        @Override
        public boolean inScope(String url) {
            return true;
        }
    };

    // ------------------------------------------------------------------ storage
    @Override
    public String name() {
        return "gộp";
    }

    @Override
    public String location() {
        return "";
    }

    @Override
    public Blob put(int gid, String name, byte[] data) {
        if (data == null) {
            return null;
        }
        synchronized (put) {
            put.computeIfAbsent(gid, k -> new HashMap<>()).put(name, data);
        }
        return Blob.of(data);
    }

    @Override
    public Blob blob(int gid, String name) {
        synchronized (put) {
            Map<String, byte[]> m = put.get(gid);
            if (m != null && m.containsKey(name)) {
                return Blob.of(m.get(name));
            }
        }
        if (!files.getOrDefault(gid, Set.of()).contains(name)) {
            return null;
        }
        return new Blob() {
            @Override
            public byte[] bytes() {
                return messages.read(gid, name);
            }

            @Override
            public int size() {
                byte[] b = bytes();
                return b == null ? 0 : b.length;
            }
        };
    }

    @Override
    public void drop(int gid, String name) {
        synchronized (put) {
            Map<String, byte[]> m = put.get(gid);
            if (m != null) {
                m.remove(name);
            }
        }
    }

    @Override
    public void saveGroups(Collection<ApiGroup> groups, Function<ApiGroup, String> codec) {
        for (ApiGroup g : groups) {
            String doc = codec.apply(g);
            if (!doc.equals(docs.put(g.gid(), doc))) {
                changed.put(g.gid(), new LinkedHashMap<>(Json.parseObject(doc)));
            }
        }
    }

    @Override
    public void deleteGroup(int gid) {
        throw new IllegalStateException("không xóa API khi xếp dòng: " + gid);
    }

    @Override
    public List<String> loadGroupDocs() {
        return new ArrayList<>(docs.values());
    }

    @Override
    public int highestNumber() {
        return docs.keySet().stream().mapToInt(Integer::intValue).reduce(highest, Math::max);
    }

    @Override
    public void saveState(String json) {
        state = json;
    }

    @Override
    public String loadState() {
        return state;
    }

    @Override
    public void close() {
    }
}
