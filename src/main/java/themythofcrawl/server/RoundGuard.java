package themythofcrawl.server;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * V_11.7 "đã lên server chưa?": remembers what was sent through Burp and tells, after a fetch, which of it reached the
 * round. No UI (tested on its own). The old rules that kept test sends off the server are gone: they needed a header in the
 * request, which JCrawl must never add.
 */
public final class RoundGuard {
    private final Set<String> serverUrls = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> esCount = new ConcurrentHashMap<>();
    private volatile boolean known;

    /** A counted send waiting to be seen on the server. */
    public record Pending(String urlKey, String pathKey, int esBefore, long at, String label) {
    }

    private final Map<String, Pending> pending = new ConcurrentHashMap<>();

    public void server(List<ServerItem> items) {
        serverUrls.clear();
        esCount.clear();
        for (ServerItem i : items) {
            serverUrls.add(i.urlKey());
            esCount.merge(i.urlKey(), i.esCount(), Integer::sum);
            esCount.merge("P " + i.pathKey(), i.esCount(), Integer::sum);
        }
        known = true;
    }

    /** Another round: what was sent before says nothing about it. */
    public void forget() {
        serverUrls.clear();
        esCount.clear();
        pending.clear();
        known = false;
    }

    public boolean known() {
        return known;
    }

    public void sent(String method, Service s, String pathWithQuery, boolean counted, long now) {
        if (s == null || !counted) {
            return;
        }
        String url = Reconcile.hostKey(method, s, pathWithQuery, true);
        String path = Reconcile.hostKey(method, s, pathWithQuery, false);
        pending.put(url, new Pending(url, path, esCount.getOrDefault(url, 0), now,
                Text.nz(method).toUpperCase(java.util.Locale.ROOT) + " " + Text.shortPath(pathWithQuery, 80)));
    }

    public boolean hasPending() {
        return !pending.isEmpty();
    }

    /** After a fetch: which pending sends reached the server, and which did not in time (then forgotten). */
    public record Check(List<Pending> arrived, List<Pending> missing) {
    }

    public Check check(long now, long waitMs) {
        List<Pending> ok = new java.util.ArrayList<>();
        List<Pending> late = new java.util.ArrayList<>();
        for (Pending p : List.copyOf(pending.values())) {
            int after = esCount.getOrDefault(p.urlKey(), 0);
            boolean there = after > p.esBefore() || p.esBefore() == 0 && serverUrls.contains(p.urlKey());
            if (there) {
                ok.add(p);
                pending.remove(p.urlKey());
            } else if (now - p.at() > waitMs) {
                late.add(p);
                pending.remove(p.urlKey());
            }
        }
        return new Check(ok, late);
    }
}
