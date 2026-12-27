package themythofcrawl.burp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * Hands a ready response from the Proxy request handler to the HTTP handler of the same request
 * ({@code ProxyRequestHandler} returns {@code doNotIntercept}, then {@code HttpHandler} answers it with
 * {@code RequestToBeSentAction.spoof}). Pure Java, no Montoya types: the matching is unit-tested on its own.
 * <p>
 * A request is matched by its exact bytes first, then by host + method + path (Burp may re-encode headers on the
 * way). V_16.22: every request has an entry of its own, so the second of two equal ones (Delete pressed twice) is answered as well
 * and does not reach the site. Entries live {@link #TTL_MS}, so that a request that never comes to the HTTP handler does not answer a
 * later one.
 */
final class SpoofBridge {
    static final long TTL_MS = 60_000L;

    private static final class Entry {
        final String exact, route;
        final byte[] response;
        final long until;
        /** Another request with the same address took the response: the request itself may still come, and must find it. */
        boolean lent;

        Entry(String exact, String route, byte[] response, long until) {
            this.exact = exact;
            this.route = route;
            this.response = response;
            this.until = until;
        }
    }

    private final List<Entry> waiting = new ArrayList<>();     // guarded by this
    private final LongSupplier clock;
    private volatile boolean empty = true;                     // asked for every request Burp sends

    SpoofBridge() {
        this(System::currentTimeMillis);
    }

    SpoofBridge(LongSupplier clock) {
        this.clock = clock;
    }

    boolean isEmpty() {
        return empty;
    }

    synchronized void record(Service service, byte[] raw, byte[] spoofResponse) {
        long now = clock.getAsLong();
        waiting.removeIf(e -> now > e.until);
        waiting.add(new Entry(exactFingerprint(service, raw), routeFingerprint(service, raw), spoofResponse, now + TTL_MS));
        empty = false;
    }

    /** The waiting response for this request (removed), or null. */
    synchronized byte[] consume(Service service, byte[] raw) {
        long now = clock.getAsLong();
        waiting.removeIf(e -> now > e.until);
        String ex = exactFingerprint(service, raw), rt = routeFingerprint(service, raw);
        Entry hit = first(e -> !ex.isEmpty() && e.exact.equals(ex));
        if (hit != null) {
            waiting.remove(hit);
        } else {
            hit = first(e -> !rt.isEmpty() && !e.lent && e.route.equals(rt));
            if (hit != null) {
                hit.lent = true;
            }
        }
        empty = waiting.isEmpty();
        return hit == null ? null : hit.response;
    }

    private Entry first(java.util.function.Predicate<Entry> fits) {
        return waiting.stream().filter(fits).min(java.util.Comparator.comparing(e -> e.lent)).orElse(null);
    }

    synchronized void clear() {
        waiting.clear();
        empty = true;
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
