package themythofcrawl.server;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * V_11.7 "Bảo vệ round" rules + "đã lên server chưa?" confirmations, without any UI (tested on its own).
 * <ul>
 * <li>test sends (another role, swapped ID, a bulk re-send) never count when {@code skipTests};</li>
 * <li>a GET whose path is already on the server (or was just sent) but with other parameter values would only add a
 * duplicate line: it does not count when {@code skipDupQuery};</li>
 * <li>everything else counts (first time a path is sent, a re-send of the exact same URL).</li>
 * </ul>
 */
public final class RoundGuard {
    private volatile TrackingConfig cfg = TrackingConfig.defaults();
    private final Set<String> serverPaths = ConcurrentHashMap.newKeySet();
    private final Set<String> serverUrls = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> esCount = new ConcurrentHashMap<>();
    private final Set<String> sessionPaths = ConcurrentHashMap.newKeySet();
    private volatile boolean known;

    /** A counted send waiting to be seen on the server. */
    public record Pending(String urlKey, String pathKey, int esBefore, long at, String label) {
    }

    private final Map<String, Pending> pending = new ConcurrentHashMap<>();

    public void config(TrackingConfig c) {
        cfg = c;
    }

    public TrackingConfig config() {
        return cfg;
    }

    public void server(List<ServerItem> items) {
        serverPaths.clear();
        serverUrls.clear();
        esCount.clear();
        for (ServerItem i : items) {
            serverPaths.add(i.pathKey());
            serverUrls.add(i.urlKey());
            esCount.merge(i.urlKey(), i.esCount(), Integer::sum);
            esCount.merge("P " + i.pathKey(), i.esCount(), Integer::sum);
        }
        known = true;
    }

    public boolean known() {
        return known;
    }

    public boolean skip(String method, Service s, String pathWithQuery, boolean test) {
        TrackingConfig c = cfg;
        if (!c.protectRound() || !c.ready() || !known || s == null) {
            return false;
        }
        if (test) {
            return c.skipTests();
        }
        if (!c.skipDupQuery() || !"GET".equalsIgnoreCase(method) || !Text.nz(pathWithQuery).contains("?")) {
            return false;
        }
        String url = Reconcile.hostKey(method, s, pathWithQuery, true);
        if (serverUrls.contains(url)) {
            return false;                                     // same line: just one more capture of it
        }
        String path = Reconcile.hostKey(method, s, pathWithQuery, false);
        return serverPaths.contains(path) || sessionPaths.contains(path);
    }

    public void sent(String method, Service s, String pathWithQuery, boolean counted, long now) {
        if (s == null || !counted) {
            return;
        }
        String url = Reconcile.hostKey(method, s, pathWithQuery, true);
        String path = Reconcile.hostKey(method, s, pathWithQuery, false);
        sessionPaths.add(path);
        pending.put(url, new Pending(url, path, esCount.getOrDefault(url, 0), now,
                Text.nz(method).toUpperCase(java.util.Locale.ROOT) + " " + Text.shortPath(pathWithQuery, 80)));
    }

    /** A request that will be uploaded (browser traffic): later GETs to the same path with other values are duplicates. */
    public void seen(String method, Service s, String pathWithQuery) {
        if (s != null && known) {
            sessionPaths.add(Reconcile.hostKey(method, s, pathWithQuery, false));
        }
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
