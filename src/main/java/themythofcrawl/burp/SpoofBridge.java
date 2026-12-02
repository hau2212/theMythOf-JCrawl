package themythofcrawl.burp;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * Hands a ready response from the Proxy request handler to the HTTP handler of the same request
 * ({@code ProxyRequestHandler} returns {@code doNotIntercept}, then {@code HttpHandler} answers it with
 * {@code RequestToBeSentAction.spoof}). Pure Java, no Montoya types: the matching is unit-tested on its own.
 * <p>
 * A request is matched by its exact bytes first, then by host + method + path (Burp may re-encode headers on the
 * way). Entries live {@link #TTL_MS} so a request that never reaches the HTTP handler cannot answer a later one.
 */
final class SpoofBridge {
    static final long TTL_MS = 15_000L;
    private static final int SWEEP_ABOVE = 64;

    private record Timed(String rawResponse, long expiresAtMs) {
        boolean alive(long now) {
            return now <= expiresAtMs;
        }
    }

    private final ConcurrentHashMap<String, Timed> exact = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Timed> route = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    SpoofBridge() {
        this(System::currentTimeMillis);
    }

    SpoofBridge(LongSupplier clock) {
        this.clock = clock;
    }

    boolean isEmpty() {
        return exact.isEmpty() && route.isEmpty();
    }

    void record(Service service, byte[] raw, String spoofResponse) {
        long now = clock.getAsLong();
        if (exact.size() > SWEEP_ABOVE) {
            exact.entrySet().removeIf(e -> !e.getValue().alive(now));
            route.entrySet().removeIf(e -> !e.getValue().alive(now));
        }
        Timed entry = new Timed(spoofResponse, now + TTL_MS);
        String ex = exactFingerprint(service, raw);
        if (!ex.isEmpty()) {
            exact.put(ex, entry);
        }
        String rt = routeFingerprint(service, raw);
        if (!rt.isEmpty()) {
            route.put(rt, entry);
        }
    }

    /** The waiting response for this request (removed), or null. */
    String consume(Service service, byte[] raw) {
        long now = clock.getAsLong();
        String ex = exactFingerprint(service, raw);
        String rt = routeFingerprint(service, raw);
        Timed hit = !ex.isEmpty() ? exact.remove(ex) : null;
        if (hit != null) {
            if (!rt.isEmpty()) {
                route.remove(rt);
            }
            return hit.alive(now) ? hit.rawResponse() : null;
        }
        Timed routeHit = !rt.isEmpty() ? route.remove(rt) : null;
        if (routeHit != null && routeHit.alive(now)) {
            return routeHit.rawResponse();
        }
        return null;
    }

    void clear() {
        exact.clear();
        route.clear();
    }

    static String exactFingerprint(Service svc, byte[] raw) {
        if (svc == null || raw == null) {
            return "";
        }
        return svc.host().toLowerCase(Locale.ROOT) + ":" + svc.port() + ":" + svc.secure()
                + "|" + Arrays.hashCode(raw) + "|" + raw.length;
    }

    static String routeFingerprint(Service svc, byte[] raw) {
        if (svc == null || raw == null) {
            return "";
        }
        String[] rl = Text.requestLine(raw);
        if (rl == null) {
            return "";
        }
        return svc.host().toLowerCase(Locale.ROOT) + ":" + svc.port() + ":" + svc.secure()
                + "|" + rl[0].toUpperCase(Locale.ROOT) + "|" + rl[1];
    }
}
