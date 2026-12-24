package themythofcrawl.core;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * V_16.16: what the user decided on "Đối chiếu": the hosts that count, what waits for later, what is passed over and why. Part of the
 * workspace, so it goes along to another computer and comes back. Nothing here is a secret or the content of a message.
 */
public final class Decisions {
    public enum Since { ALL, TODAY, LAST }

    /**
     * Which calls of the browser count.
     *
     * @param byScope what Burp's Target Scope takes, not whole hosts
     * @param files   images, styles, scripts and fonts too
     * @param options OPTIONS and HEAD too
     * @param silent  calls the site never answered too
     * @param listed  only what the Excel list has
     */
    public record Look(boolean byScope, boolean files, boolean options, boolean silent, Since since, boolean listed) {
        public static final Look FIRST = new Look(false, false, false, true, Since.ALL, false);
    }

    /**
     * One API that was put aside.
     *
     * @param why null = for later, else the reason it is passed over
     * @param key the API it was then: its address may be one of another API since
     */
    public record Mark(String why, long at, String key) {
        public boolean later() {
            return why == null;
        }
    }

    /** Everything below one directory of a host, every method. */
    public record Form(String host, String dir, String why, long at) {
        public String id() {
            return host + " " + dir;
        }

        public boolean takes(String site, String path) {
            return host.equalsIgnoreCase(site) && path.startsWith(dir);
        }
    }

    private final Runnable changed;
    private Look look = Look.FIRST;
    /** Every host the user has seen in the list, true = it counts. Empty = nothing was chosen yet. */
    private final Map<String, Boolean> hosts = new TreeMap<>();
    /** By the address of a call: see {@link ApiIndex#exact}. */
    private final Map<String, Mark> marks = new TreeMap<>();
    private final Map<String, Form> forms = new TreeMap<>();
    private long readAt;
    private long readBefore;

    /** {@code changed}: there is something to save. */
    public Decisions(Runnable changed) {
        this.changed = changed;
    }

    // ------------------------------------------------------------------ hosts and options
    public synchronized Look look() {
        return look;
    }

    public synchronized boolean chosen() {
        return !hosts.isEmpty();
    }

    public synchronized Map<String, Boolean> hosts() {
        return new LinkedHashMap<>(hosts);
    }

    public synchronized Set<String> picked() {
        Set<String> out = new LinkedHashSet<>();
        hosts.forEach((h, on) -> {
            if (on) {
                out.add(h);
            }
        });
        return out;
    }

    /** {@code all}: every host that was in the list. One that turns up later is reported, not added. */
    public void choose(Collection<String> picked, Collection<String> all, Look how) {
        Map<String, Boolean> now = new TreeMap<>();
        all.forEach(h -> now.put(h, false));
        picked.forEach(h -> now.put(h, true));
        restore(now, how);
    }

    /** As it was before {@link #choose}. */
    public void restore(Map<String, Boolean> was, Look how) {
        synchronized (this) {
            hosts.clear();
            hosts.putAll(was);
            look = how;
        }
        changed.run();
    }

    public void look(Look how) {
        synchronized (this) {
            if (how.equals(look)) {
                return;
            }
            look = how;
        }
        changed.run();
    }

    // ------------------------------------------------------------------ reading
    /** The history was read now: "từ lần trước" starts at the reading before this one. */
    public void read(long at) {
        synchronized (this) {
            readBefore = readAt;
            readAt = at;
        }
        changed.run();
    }

    public synchronized long readBefore() {
        return readBefore;
    }

    // ------------------------------------------------------------------ single APIs and whole directories
    public synchronized Map<String, Mark> marks() {
        return new LinkedHashMap<>(marks);
    }

    /** By address; null takes the decision back. Returns what stood there, to be given back by "Hoàn tác". */
    public Map<String, Mark> mark(Map<String, Mark> now) {
        return change(marks, now);
    }

    public synchronized Map<String, Form> forms() {
        return new LinkedHashMap<>(forms);
    }

    /** By {@link Form#id}; the same as {@link #mark}. */
    public Map<String, Form> form(Map<String, Form> now) {
        return change(forms, now);
    }

    private <T> Map<String, T> change(Map<String, T> in, Map<String, T> now) {
        Map<String, T> was = new LinkedHashMap<>();
        synchronized (this) {
            now.forEach((k, v) -> was.put(k, v == null ? in.remove(k) : in.put(k, v)));
        }
        if (!was.equals(now)) {
            changed.run();
        }
        return was;
    }

    // ------------------------------------------------------------------ on disk
    /** Null = nothing was decided: nothing is written. */
    public synchronized Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        if (look.byScope) {
            m.put("by_scope", true);
        }
        if (look.files) {
            m.put("files", true);
        }
        if (look.options) {
            m.put("options", true);
        }
        if (!look.silent) {
            m.put("answered_only", true);
        }
        if (look.since != Since.ALL) {
            m.put("since", look.since.name());
        }
        if (look.listed) {
            m.put("listed_only", true);
        }
        if (readAt > 0) {
            m.put("read_at", readAt);
        }
        if (readBefore > 0) {
            m.put("read_before", readBefore);
        }
        if (!hosts.isEmpty()) {
            m.put("hosts", new LinkedHashMap<String, Object>(hosts));
        }
        Map<String, Object> apis = new LinkedHashMap<>();
        marks.forEach((k, d) -> {
            Map<String, Object> x = new LinkedHashMap<>();
            if (d.why != null) {
                x.put("why", d.why);
            }
            x.put("at", d.at);
            x.put("key", d.key);
            apis.put(k, x);
        });
        if (!apis.isEmpty()) {
            m.put("apis", apis);
        }
        Map<String, Object> dirs = new LinkedHashMap<>();
        forms.forEach((k, f) -> dirs.put(k, new LinkedHashMap<String, Object>(Map.of("host", f.host, "dir", f.dir, "why", f.why, "at", f.at))));
        if (!dirs.isEmpty()) {
            m.put("dirs", dirs);
        }
        return m.isEmpty() ? null : m;
    }

    /** What another workspace, or the same one on another computer, had. Not reported as a change. */
    @SuppressWarnings("unchecked")
    public synchronized void open(Map<String, Object> m) {
        hosts.clear();
        marks.clear();
        forms.clear();
        Since since = Since.ALL;
        for (Since s : Since.values()) {
            since = s.name().equals(Json.str(m, "since", "")) ? s : since;
        }
        look = new Look(Json.bool(m, "by_scope", false), Json.bool(m, "files", false), Json.bool(m, "options", false),
                !Json.bool(m, "answered_only", false), since, Json.bool(m, "listed_only", false));
        readAt = Json.num(m, "read_at", 0);
        readBefore = Json.num(m, "read_before", 0);
        Json.obj(m, "hosts").forEach((h, on) -> hosts.put(h, Boolean.TRUE.equals(on)));
        Json.obj(m, "apis").forEach((k, v) -> {
            if (v instanceof Map<?, ?> x) {
                Map<String, Object> d = (Map<String, Object>) x;
                marks.put(k, new Mark(Json.str(d, "why", null), Json.num(d, "at", 0), Json.str(d, "key", k)));
            }
        });
        Json.obj(m, "dirs").forEach((k, v) -> {
            if (v instanceof Map<?, ?> x) {
                Map<String, Object> d = (Map<String, Object>) x;
                Form f = new Form(Json.str(d, "host", ""), Json.str(d, "dir", "/"), Json.str(d, "why", ""), Json.num(d, "at", 0));
                forms.put(f.id(), f);
            }
        });
    }
}
