package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.model.ApiGroup;

/**
 * What changed since the UI last looked. Any thread records here (never blocks); the UI timer drains
 * it once per tick, so a burst of hundreds of captures costs a handful of repaints.
 */
public final class Changes {
    /** {@code met}: see {@link Met}, the one that was called last stands last. */
    public record Batch(List<ApiGroup> added, Set<ApiGroup> dirty, boolean structure, boolean status,
                        List<Logbook.Line> log, List<Met> met) {
        public boolean empty() {
            return added.isEmpty() && dirty.isEmpty() && !structure && !status && log.isEmpty() && met.isEmpty();
        }
    }

    /** V_16.24: the browser called this API just now; {@code fresh}: for the first time. Nothing that comes from a file or from Burp's history. */
    public record Met(ApiGroup api, boolean fresh) {
    }

    /** More of them in one tick are only the last ones: nobody can look at so many rows. */
    static final int MOST_MET = 500;

    private List<ApiGroup> added = new ArrayList<>();
    private Set<ApiGroup> dirty = new LinkedHashSet<>();
    private boolean structure;
    private boolean status;
    private List<Logbook.Line> log = new ArrayList<>();
    private Map<ApiGroup, Boolean> met = new LinkedHashMap<>();

    /** See {@link Met}. Only a note: whoever draws the lists reads it. */
    public synchronized void met(ApiGroup g, boolean fresh) {
        Boolean was = met.remove(g);
        met.put(g, fresh || Boolean.TRUE.equals(was));
        if (met.size() > MOST_MET) {
            Iterator<ApiGroup> i = met.keySet().iterator();
            i.next();
            i.remove();
        }
    }

    public synchronized void added(ApiGroup g) {
        added.add(g);
        structure = true;
    }

    public synchronized void dirty(ApiGroup g) {
        dirty.add(g);
        status = true;
    }

    public synchronized void structure() {
        structure = true;
        status = true;
    }

    public synchronized void status() {
        status = true;
    }

    public synchronized void log(Logbook.Line l) {
        log.add(l);
    }

    public synchronized Batch drain() {
        List<Met> seen = new ArrayList<>(met.size());
        met.forEach((g, fresh) -> seen.add(new Met(g, fresh)));
        Batch b = new Batch(added, dirty, structure, status, log, seen);
        added = new ArrayList<>();
        dirty = new LinkedHashSet<>();
        structure = false;
        status = false;
        log = new ArrayList<>();
        if (!met.isEmpty()) {
            met = new LinkedHashMap<>();
        }
        return b;
    }
}
