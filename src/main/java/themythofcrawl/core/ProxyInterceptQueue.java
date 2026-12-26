package themythofcrawl.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import themythofcrawl.model.Clock;
import themythofcrawl.model.Service;

/**
 * Thread-safe live Proxy interception queue:
 * holds matching browser requests on the Burp Proxy worker thread until the user explicitly decides
 * in the Extension UI to:
 * <ul>
 *   <li>{@link ResolutionKind#FORWARD} — send directly to the Server (optionally with edited raw bytes)</li>
 *   <li>{@link ResolutionKind#HOLD_AND_SPOOF} — keep inside Extension API table (no Server send) + spoof 200 OK / drop</li>
 *   <li>{@link ResolutionKind#DROP_AND_SAVE} — drop at Proxy (no Server send) + save draft into Extension API table</li>
 *   <li>{@link ResolutionKind#DROP} — drop completely without sending to Server</li>
 * </ul>
 */
public final class ProxyInterceptQueue {

    public static final long DEFAULT_TIMEOUT_MS = 10L * 60L * 1000L; // 10 minutes safety cap

    public enum ResolutionKind {
        FORWARD("Gửi tới site"),
        /** V_10.4: JCrawl sends it itself outside Burp (Logger++ does not log the server call); the real response goes back to the browser. */
        FORWARD_QUIET("Gửi riêng (không qua Logger++)"),
        HOLD_AND_SPOOF("Giữ trên cây, trả 200 giả"),
        DROP_AND_SAVE("Hết giờ chờ, giữ trên cây"),
        DROP("Hủy request");

        public final String label;

        ResolutionKind(String label) {
            this.label = label;
        }
    }

    /**
     * How a held request ended. {@code timedOut} is true when nobody decided before the wait ran out
     * (V_12.8: the caller then keeps the request instead of losing it silently).
     */
    public record Resolution(ResolutionKind kind, byte[] editedRequest, String spoofResponse, boolean timedOut) {
        public Resolution(ResolutionKind kind, byte[] editedRequest, String spoofResponse) {
            this(kind, editedRequest, spoofResponse, false);
        }

        public static Resolution of(ResolutionKind kind, byte[] editedRequest, String spoofResponse) {
            return of(kind, editedRequest, spoofResponse, false);
        }

        public static Resolution of(ResolutionKind kind, byte[] editedRequest, String spoofResponse, boolean timedOut) {
            return new Resolution(kind == null ? ResolutionKind.DROP : kind,
                    editedRequest == null ? null : Arrays.copyOf(editedRequest, editedRequest.length),
                    spoofResponse, timedOut);
        }
    }

    public static final class PendingRequest {
        private final long id;
        private final Service service;
        private final String method;
        private final String path;
        private final String url;
        private final String branchName;
        private final String reason;
        private final String spoofResponse;
        private final byte[] originalRequest;
        private final long createdAtMs;
        private final String timeHms;
        private final CompletableFuture<Resolution> future = new CompletableFuture<>();
        private final java.util.concurrent.atomic.AtomicBoolean lateSendClaimed = new java.util.concurrent.atomic.AtomicBoolean();
        /** Until when somebody waits for the answer, 0 = nobody does. */
        private final long waitsUntilMs;
        private volatile byte[] draft;

        PendingRequest(
                long id,
                Service service,
                String method,
                String path,
                String url,
                String branchName,
                String reason,
                String spoofResponse,
                byte[] originalRequest,
                long waitMs) {
            this.id = id;
            this.service = service;
            this.method = method == null ? "GET" : method;
            this.path = path == null ? "/" : path;
            this.url = url != null ? url : (service != null ? service.protocol() + "://" + service.hostLabel() + this.path : this.path);
            this.branchName = branchName == null ? "" : branchName;
            this.reason = reason == null ? "Chặn chờ duyệt" : reason;
            this.spoofResponse = spoofResponse;
            this.originalRequest = originalRequest == null ? new byte[0] : Arrays.copyOf(originalRequest, originalRequest.length);
            this.createdAtMs = System.currentTimeMillis();
            this.waitsUntilMs = waitMs > 0 ? createdAtMs + waitMs : 0;
            this.timeHms = Clock.hms();
        }

        public long id() { return id; }
        public Service service() { return service; }
        public String method() { return method; }
        public String path() { return path; }
        public String url() { return url; }
        public String branchName() { return branchName; }
        public String reason() { return reason; }
        public String spoofResponse() { return spoofResponse; }
        public byte[] originalRequest() { return Arrays.copyOf(originalRequest, originalRequest.length); }
        public long createdAtMs() { return createdAtMs; }
        public String timeHms() { return timeHms; }
        public boolean isDone() { return future.isDone(); }

        /** V_12.8: how it ended, or null while it is still waiting. */
        public Resolution resolution() {
            return future.isDone() ? future.getNow(null) : null;
        }

        /** V_12.8: true when the wait ran out before anybody pressed Gửi / Hủy. */
        public boolean timedOut() {
            Resolution r = resolution();
            return r != null && r.timedOut();
        }

        /**
         * V_12.8: a "Gửi" pressed on a request whose wait already ran out sends it once, late (the browser connection
         * is gone). True only for the first caller, so a double click never sends twice.
         */
        public boolean claimLateSend() {
            return timedOut() && lateSendClaimed.compareAndSet(false, true);
        }

        /** V_16.22: it was sent late already. */
        public boolean lateSent() {
            return lateSendClaimed.get();
        }

        /** V_16.22: how long the browser still waits; -1 = nobody waits for it. */
        public long leftMs(long now) {
            return waitsUntilMs == 0 ? -1 : Math.max(0, waitsUntilMs - now);
        }

        /** V_16.22: what the user made of the request before deciding, wherever that was; null = it is as the browser sent it. */
        public byte[] draft() {
            byte[] d = draft;
            return d == null ? null : d.clone();
        }

        /** The same bytes as the browser sent, or none: not changed. */
        public void draft(byte[] changed) {
            draft = changed == null || changed.length == 0 || Arrays.equals(changed, originalRequest) ? null : changed.clone();
        }

        /** What goes out when it is sent: the changed one with a right Content-Length, else byte for byte what the browser sent. */
        public byte[] payload() {
            byte[] d = draft;
            return d == null ? originalRequest() : RawHttp.length(d);
        }

        CompletableFuture<Resolution> future() {
            return future;
        }
    }

    private final AtomicLong seq = new AtomicLong(1);
    private final CopyOnWriteArrayList<PendingRequest> items = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    /** Tree-First default: held requests appear live inside their target Branch on the Tree without hijacking focus. */
    private volatile boolean autoOpenWindow = false;

    public boolean isAutoOpenWindow() {
        return autoOpenWindow;
    }

    public void setAutoOpenWindow(boolean autoOpen) {
        this.autoOpenWindow = autoOpen;
    }

    public void addListener(Runnable listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(Runnable listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyListeners() {
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
                // listener errors must never break Proxy worker threads
            }
        }
    }

    /** Enqueues a request without blocking — useful for tests and async flows. */
    public PendingRequest enqueue(
            Service service,
            String method,
            String path,
            String url,
            String branchName,
            String reason,
            String spoofResponse,
            byte[] originalRequest) {
        return enqueue(service, method, path, url, branchName, reason, spoofResponse, originalRequest, 0);
    }

    private PendingRequest enqueue(Service service, String method, String path, String url, String branchName, String reason, String spoofResponse,
            byte[] originalRequest, long waitMs) {
        PendingRequest item = new PendingRequest(
                seq.getAndIncrement(), service, method, path, url, branchName, reason, spoofResponse, originalRequest, waitMs);
        items.add(item);
        notifyListeners();
        return item;
    }

    /** Enqueues a request and blocks the calling Proxy worker thread until resolved or timed out (timeout = DROP). */
    public Resolution enqueueAndAwait(
            Service service,
            String method,
            String path,
            String url,
            String branchName,
            String reason,
            String spoofResponse,
            byte[] originalRequest,
            long timeoutMs) {
        return enqueueAndAwait(service, method, path, url, branchName, reason, spoofResponse, originalRequest,
                timeoutMs, ResolutionKind.DROP);
    }

    /**
     * Enqueues a request and blocks the calling Proxy worker thread until resolved or timed out.
     * On timeout the result is {@code onTimeout} with {@link Resolution#timedOut()} set; a timeout never sends to the
     * Server, so only {@link ResolutionKind#DROP} or {@link ResolutionKind#DROP_AND_SAVE} are accepted (anything else
     * falls back to DROP).
     */
    public Resolution enqueueAndAwait(
            Service service,
            String method,
            String path,
            String url,
            String branchName,
            String reason,
            String spoofResponse,
            byte[] originalRequest,
            long timeoutMs,
            ResolutionKind onTimeout) {
        long wait = timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS;
        PendingRequest item = enqueue(service, method, path, url, branchName, reason, spoofResponse, originalRequest, wait);
        ResolutionKind expired = onTimeout == ResolutionKind.DROP_AND_SAVE ? ResolutionKind.DROP_AND_SAVE : ResolutionKind.DROP;
        try {
            Resolution res = item.future().get(wait, TimeUnit.MILLISECONDS);
            return res != null ? res : Resolution.of(ResolutionKind.DROP, null, spoofResponse);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return expire(item, expired, spoofResponse);
        } catch (Exception timeoutOrCancel) {
            // Fail-safe on timeout: never silently reaches the Server
            return expire(item, expired, spoofResponse);
        }
    }

    private Resolution expire(PendingRequest item, ResolutionKind kind, String spoofResponse) {
        items.remove(item);
        Resolution timedOut = Resolution.of(kind, item.originalRequest(), spoofResponse, true);
        // a user decision that landed at the very same moment wins
        Resolution res = item.future().complete(timedOut) ? timedOut : item.future().getNow(timedOut);
        notifyListeners();
        return res;
    }

    /** Resolves a specific pending request by ID and wakes its Proxy worker thread immediately. */
    public boolean resolve(long id, ResolutionKind kind, byte[] editedRequest) {
        for (PendingRequest item : items) {
            if (item.id() == id) {
                items.remove(item);
                byte[] payload = (editedRequest != null && editedRequest.length > 0)
                        ? editedRequest
                        : item.originalRequest();
                boolean ok = item.future().complete(Resolution.of(kind, payload, item.spoofResponse()));
                notifyListeners();
                return ok;
            }
        }
        return false;
    }

    /** Resolves and releases all currently held requests (e.g., Forward All, Drop All, or Extension unload). */
    public int releaseAll(ResolutionKind kind) {
        List<PendingRequest> snap = new ArrayList<>(items);
        if (snap.isEmpty()) {
            return 0;
        }
        items.removeAll(snap);
        int count = 0;
        for (PendingRequest item : snap) {
            if (item.future().complete(Resolution.of(kind, item.originalRequest(), item.spoofResponse()))) {
                count++;
            }
        }
        notifyListeners();
        return count;
    }

    public List<PendingRequest> pending() {
        return new ArrayList<>(items);
    }

    public int pendingCount() {
        return items.size();
    }

    public PendingRequest find(long id) {
        for (PendingRequest item : items) {
            if (item.id() == id) {
                return item;
            }
        }
        return null;
    }

    /** Returns all currently held requests targeting the exact normalized branch path. */
    public List<PendingRequest> pendingForBranch(String branchPath) {
        String norm = Hierarchy.normalize(branchPath);
        List<PendingRequest> out = new ArrayList<>();
        for (PendingRequest item : items) {
            if (Hierarchy.normalize(item.branchName()).equalsIgnoreCase(norm)) {
                out.add(item);
            }
        }
        return out;
    }

    /** Returns all distinct hosts among currently pending held requests. */
    public List<String> pendingHosts() {
        java.util.LinkedHashSet<String> hosts = new java.util.LinkedHashSet<>();
        for (PendingRequest item : items) {
            String h = item.service() != null ? item.service().hostLabel() : "";
            if (!h.isBlank()) {
                hosts.add(h);
            }
        }
        return new ArrayList<>(hosts);
    }

    /** Returns all distinct normalized branch paths among currently pending held requests. */
    public List<String> pendingBranches() {
        java.util.LinkedHashSet<String> branches = new java.util.LinkedHashSet<>();
        for (PendingRequest item : items) {
            String b = Hierarchy.normalize(item.branchName());
            if (!b.isBlank()) {
                branches.add(b);
            }
        }
        return new ArrayList<>(branches);
    }
}
