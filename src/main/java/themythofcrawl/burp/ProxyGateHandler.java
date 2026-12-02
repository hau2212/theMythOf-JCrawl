package themythofcrawl.burp;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.proxy.http.InterceptedRequest;
import burp.api.montoya.proxy.http.ProxyRequestHandler;
import burp.api.montoya.proxy.http.ProxyRequestReceivedAction;
import burp.api.montoya.proxy.http.ProxyRequestToBeSentAction;
import themythofcrawl.app.Engine;
import themythofcrawl.core.ForwardDeliveryGuard;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionInterceptRule;
import themythofcrawl.model.Service;

/**
 * The Proxy gate ("Cổng chặn"): decides what happens to every browser request (V_12.8: moved out of
 * {@code Extension.initialize}, which is now only the composition root).
 * <p>
 * Montoya's static action factories need a running Burp, so they come in through {@link Actions}
 * (production: {@link MontoyaGateActions}; tests: plain fakes). Sends go through {@link Engine#sendReleased}.
 * <p>
 * Threading. "Hỏi tôi trước" must hold the browser request until the user decides, so the Proxy thread waits on
 * {@link ProxyInterceptQueue} for at most {@code Config.heldWaitMinutes} (a documented exception to "no blocking in
 * a Proxy handler", see docs/STANDARDS.md). The server call itself never runs on the Proxy thread: it runs on a
 * small bounded pool and the Proxy thread waits at most {@link #SEND_WAIT_MS} for the answer to hand back to the
 * browser; a slower answer is still captured in the background.
 */
public final class ProxyGateHandler implements ProxyRequestHandler, AutoCloseable {

    /** The Montoya calls the gate makes; a seam so the gate is tested without Burp. */
    public interface Actions {
        ProxyRequestReceivedAction continueWith(HttpRequest request);

        ProxyRequestReceivedAction doNotIntercept(HttpRequest request);

        ProxyRequestReceivedAction drop();

        ProxyRequestToBeSentAction continueToBeSent(InterceptedRequest request);

        /** A new request with these bytes on the same service (after the user edited it). */
        HttpRequest rebuild(InterceptedRequest original, byte[] bytes);

        /** True when this Burp has {@code RequestToBeSentAction.spoof} (a ready response can go back to the browser). */
        boolean supportsSpoof();
    }

    /** How long the Proxy thread waits for the server's answer of a released request before freeing the browser. */
    static final long SEND_WAIT_MS = 60_000L;
    /** V_11.6 "qua Proxy" mode: how long to wait for the server's answer before JCrawl sends it itself. */
    static final long HELD_RESPONSE_WAIT_MS = 20_000L;
    /** V_11.6: header on a response JCrawl already captured itself (the Proxy copy handed to the browser is not captured twice). */
    static final String SENT_BY_JCRAWL = "X-JCrawl-Sent";

    private enum Stage { EVALUATING, GATED, RELEASED }

    private final Engine engine;
    private final Actions actions;
    private final Consumer<String> errorLog;
    private final SpoofBridge spoofs;
    private final ForwardDeliveryGuard forwardGuard;
    private final ConcurrentHashMap<Integer, Runnable> heldFallbacks = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor sendPool;
    private final long sendWaitMs;
    private final long holdWaitOverrideMs;
    private volatile boolean closed;

    public ProxyGateHandler(Engine engine, Actions actions, Consumer<String> errorLog) {
        this(engine, actions, errorLog, new ForwardDeliveryGuard(), SEND_WAIT_MS, 0L);
    }

    /** Tests: shorter waits. {@code holdWaitOverrideMs <= 0} uses {@code Config.heldWaitMinutes}. */
    ProxyGateHandler(Engine engine, Actions actions, Consumer<String> errorLog, ForwardDeliveryGuard guard,
                     long sendWaitMs, long holdWaitOverrideMs) {
        this.engine = engine;
        this.actions = actions;
        this.errorLog = errorLog != null ? errorLog : line -> { };
        this.spoofs = new SpoofBridge();
        this.forwardGuard = guard;
        this.sendWaitMs = Math.max(50L, sendWaitMs);
        this.holdWaitOverrideMs = holdWaitOverrideMs;
        AtomicInteger n = new AtomicInteger();
        this.sendPool = new ThreadPoolExecutor(2, 8, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), r -> {
            Thread t = new Thread(r, "JCrawl-held-send-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }, (task, pool) -> task.run()); // saturated: the caller sends it itself (the pre-V_12.8 behaviour)
        this.sendPool.allowCoreThreadTimeOut(true);
    }

    // ------------------------------------------------------------------ Proxy: request received

    @Override
    public ProxyRequestReceivedAction handleRequestReceived(InterceptedRequest req) {
        Stage[] stage = {Stage.EVALUATING};
        Service service = null;
        byte[] raw = null;
        String url = null;
        try {
            var svc = req.httpService();
            service = new Service(svc.host(), svc.port(), svc.secure());
            raw = req.toByteArray().getBytes();
            url = req.url();
            Engine.ProxyInterceptOutcome outcome = engine.evaluateProxyIntercept(service, raw, url);
            if (outcome == null || outcome.effect() == ActionInterceptRule.Effect.ALLOW) {
                return allow(req, service, raw);
            }
            if (outcome.shouldWait()) {
                stage[0] = Stage.GATED;
                return awaitDecision(req, service, raw, url, outcome, stage);
            }
            // Proactive BLOCK_DROP or Strategy #1 HOLD_AT_PROXY / BLOCK_SPOOF
            if (outcome.shouldBlock()) {
                stage[0] = Stage.GATED;
                engine.onProxyHeldRequest(service, raw, url, outcome.matchedRule());
                stage[0] = Stage.RELEASED;
                if (outcome.effect() == ActionInterceptRule.Effect.BLOCK_DROP) {
                    return actions.drop();
                }
                if (actions.supportsSpoof() && outcome.spoofResponse() != null) {
                    spoofs.record(service, raw, outcome.spoofResponse());
                    return actions.doNotIntercept(req);
                }
                // Older Burp without RequestToBeSentAction.spoof(): dropping at the Proxy guarantees the server never
                // executes the request while it stays in the extension
                return actions.drop();
            }
        } catch (Throwable e) {
            errorLog.accept(Text.EXT_NAME + " proxy-request-handler: " + e);
            if (stage[0] != Stage.EVALUATING) {
                // V_12.8 fail-safe: a gated (action) request never reaches the server because of a JCrawl error
                if (stage[0] == Stage.GATED && service != null && raw != null) {
                    keepOnTree(service, raw, url, null, "Lỗi cổng chặn");
                }
                safeLog("Lỗi cổng chặn (" + e + "): request KHÔNG được gửi lên server"
                        + (stage[0] == Stage.GATED ? ", đã giữ lại trên cây." : "."));
                return actions.drop();
            }
        }
        return actions.continueWith(req);
    }

    private ProxyRequestReceivedAction allow(InterceptedRequest req, Service service, byte[] raw) {
        // V_11.7 "Bảo vệ round": a browser request that would only add a duplicate line on the tracking server
        // (same path, other parameter values) carries the skip header
        String[] rl = Text.requestLine(raw);
        Engine.TrackingGuard tg = engine.trackingGuard();
        if (rl != null && tg != null) {
            byte[] marked = engine.guardUpload(raw, rl[0], service, rl[1], false);
            if (marked != raw) {
                return actions.continueWith(req.withAddedHeader(Engine.SKIP_HEADER, "1"));
            }
            tg.seen(rl[0], service, rl[1]);
        }
        return actions.continueWith(req);
    }

    /** Mode #5 "Hỏi tôi trước": hold the Proxy thread until the user decides (bounded). */
    private ProxyRequestReceivedAction awaitDecision(InterceptedRequest req, Service service, byte[] raw, String url,
                                                     Engine.ProxyInterceptOutcome outcome, Stage[] stage) {
        String[] rl = Text.requestLine(raw);
        String method = rl != null ? rl[0] : req.method();
        String path = rl != null ? rl[1] : req.path();
        String branchName = engine.activeBranch().name();
        long waitMs = holdWaitMs();
        engine.log("CHẶN CHỜ DUYỆT [" + method + " " + path + "] (" + outcome.reason()
                + ") — mở Hàng chờ Chặn để bấm Gửi lên Server hoặc Hủy (chờ tối đa " + minutes(waitMs) + ").", null);
        ProxyInterceptQueue.Resolution res = engine.proxyQueue().enqueueAndAwait(
                service, method, path, url, branchName, outcome.reason(),
                outcome.spoofResponse(), raw, waitMs, ProxyInterceptQueue.ResolutionKind.DROP_AND_SAVE);
        boolean wasEdited = res.editedRequest() != null
                && res.editedRequest().length > 0
                && !Arrays.equals(res.editedRequest(), raw);
        byte[] finalBytes = wasEdited ? res.editedRequest() : raw;
        String label = "[" + method + " " + path + "]";

        switch (res.kind()) {
            case FORWARD -> {
                return release(req, service, raw, finalBytes, wasEdited, method, path, url, outcome, false, stage);
            }
            case FORWARD_QUIET -> {
                return release(req, service, raw, finalBytes, wasEdited, method, path, url, outcome, true, stage);
            }
            case HOLD_AND_SPOOF -> {
                engine.recordGateAuditOutcome(outcome.auditSeq(), "Giữ lại + trả 200 ảo");
                keepOnTree(service, finalBytes, url, outcome.matchedRule(), "Proxy-Wait[" + outcome.reason() + "]");
                stage[0] = Stage.RELEASED;
                if (actions.supportsSpoof() && res.spoofResponse() != null) {
                    spoofs.record(service, raw, res.spoofResponse());
                    return actions.doNotIntercept(req);
                }
                return actions.drop();
            }
            case DROP_AND_SAVE -> {
                if (res.timedOut()) {
                    engine.recordGateAuditOutcome(outcome.auditSeq(), "Hết giờ chờ " + minutes(waitMs)
                            + " -> giữ lại trên cây (chưa gửi)");
                    engine.log("HẾT GIỜ CHỜ " + label + " sau " + minutes(waitMs) + ": KHÔNG gửi lên server, JCrawl giữ"
                            + " request trên cây. Chọn nó trên cây rồi bấm Gửi để gửi (Logger++ sẽ thấy).", null);
                    keepOnTree(service, finalBytes, url, outcome.matchedRule(), "Hết giờ chờ[" + outcome.reason() + "]");
                } else {
                    engine.recordGateAuditOutcome(outcome.auditSeq(), "Đã Drop & Lưu Extension");
                    keepOnTree(service, finalBytes, url, outcome.matchedRule(), "Proxy-Wait[" + outcome.reason() + "]");
                }
                stage[0] = Stage.RELEASED;
                return actions.drop();
            }
            case DROP -> {
                engine.recordGateAuditOutcome(outcome.auditSeq(), "Đã Hủy (Drop)");
                engine.log("ĐÃ HỦY (DROP) " + label + " từ Hàng chờ Chặn.", null);
                stage[0] = Stage.RELEASED;
                return actions.drop();
            }
        }
        stage[0] = Stage.RELEASED;
        return actions.drop();
    }

    /** "Gửi lên Server" / "Gửi riêng" pressed on a held request. */
    private ProxyRequestReceivedAction release(InterceptedRequest req, Service service, byte[] raw, byte[] finalBytes,
                                               boolean wasEdited, String method, String path, String url,
                                               Engine.ProxyInterceptOutcome outcome, boolean quiet, Stage[] stage) {
        long seq = outcome.auditSeq();
        engine.recordGateAuditOutcome(seq, quiet ? "Đã bấm Gửi riêng" : "Đã bấm Gửi lên Server");
        if (!quiet && engine.config().heldForwardViaProxy) {
            ProxyRequestReceivedAction back = releaseThroughProxy(req, service, finalBytes, wasEdited, method, path, url, seq);
            stage[0] = Stage.RELEASED;
            return back;
        }
        // V_11.6: JCrawl sends it itself through Burp's HTTP client (like a re-send of a finished API): it always
        // reaches the server and Logger++ (tool Extensions), even when the browser already gave up on the held
        // connection. V_12.8: on a JCrawl thread, never on the Proxy thread.
        byte[] toSend = Arrays.copyOf(finalBytes, finalBytes.length);
        String trigger = "từ Hàng chờ Chặn" + (wasEdited ? ", đã sửa" : "");
        Future<Engine.ReleasedSend> job = sendPool.submit(
                () -> engine.sendReleased(service, toSend, method, path, url, seq, quiet, trigger));
        stage[0] = Stage.RELEASED; // from here on the request is on its way: an error must not keep a second copy
        Engine.ReleasedSend done;
        try {
            done = job.get(sendWaitMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException slow) {
            engine.log("Server chưa trả lời [" + method + " " + path + "] sau " + (sendWaitMs / 1000) + " giây: request ĐÃ"
                    + " gửi, JCrawl vẫn chờ ở nền và lưu kết quả khi có; trình duyệt nhận lỗi kết nối.", null);
            return actions.drop();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return actions.drop();
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
            errorLog.accept(Text.EXT_NAME + " held-send: " + cause);
            engine.log("Lỗi gửi [" + method + " " + path + "]: " + cause, null);
            return actions.drop();
        }
        byte[] resp = done.response();
        if (resp != null && actions.supportsSpoof()) {
            // the browser gets the REAL answer; the Proxy copy is not captured twice (marker header)
            spoofs.record(service, raw, new String(markSentByJCrawl(resp), StandardCharsets.ISO_8859_1));
            return actions.doNotIntercept(req);
        }
        return actions.drop();
    }

    /** Old "trả về Proxy" mode: the Proxy sends it; JCrawl only sends it itself when the Proxy never does. */
    private ProxyRequestReceivedAction releaseThroughProxy(InterceptedRequest req, Service service, byte[] finalBytes,
                                                           boolean wasEdited, String method, String path, String url,
                                                           long seq) {
        // Preserve the original InterceptedRequest when unedited (keeps HTTP/2 framing intact)
        HttpRequest finalReq = wasEdited ? actions.rebuild(req, finalBytes) : req;
        Engine.TrackingGuard tg = engine.trackingGuard();
        if (!engine.config().quietSend && tg != null) {
            // V_12.8: same "Bảo vệ round" marker as a browser request going straight through
            byte[] marked = engine.guardUpload(finalBytes, method, service, path, false);
            if (marked != finalBytes) {
                finalReq = finalReq.withAddedHeader(Engine.SKIP_HEADER, "1");
            } else {
                tg.seen(method, service, path);
            }
        }
        int msgId = req.messageId();
        byte[] fallbackBytes = Arrays.copyOf(finalBytes, finalBytes.length);
        Runnable fallback = () -> {
            heldFallbacks.remove(msgId);
            try {
                engine.sendReleased(service, fallbackBytes, method, path, url, seq, false,
                        "Proxy không đưa tới server, trình duyệt đã đóng kết nối -> JCrawl gửi bù");
            } catch (Throwable ex) {
                errorLog.accept(Text.EXT_NAME + " forward-fallback: " + ex);
                safeLog("Lỗi gửi bù [" + method + " " + path + "]: " + ex.getMessage());
            }
        };
        heldFallbacks.put(msgId, fallback);
        forwardGuard.arm(msgId, fallback);
        engine.log("ĐÃ TRẢ VỀ PROXY [" + method + " " + path + "] " + Engine.ROUTE_PROXY
                + " (JCrawl gửi bù nếu Proxy không đưa tới server).", null);
        return actions.doNotIntercept(finalReq);
    }

    // ------------------------------------------------------------------ Proxy: request to be sent

    @Override
    public ProxyRequestToBeSentAction handleRequestToBeSent(InterceptedRequest req) {
        try {
            Runnable fb = heldFallbacks.get(req.messageId());
            if (fb == null || !forwardGuard.markSent(req.messageId(), HELD_RESPONSE_WAIT_MS, fb)) {
                forwardGuard.markProxyDispatched(req.messageId());
            }
        } catch (Throwable ignored) {
            // never break Proxy request sending
        }
        return actions.continueToBeSent(req);
    }

    // ------------------------------------------------------------------ used by the HTTP / response handlers

    /** True when a ready response may be waiting for a Proxy request (cheap check before fingerprinting). */
    boolean hasPendingSpoof() {
        return !spoofs.isEmpty();
    }

    /** The ready response for this Proxy request (removed), or null. */
    String takeSpoof(Service service, byte[] raw) {
        return spoofs.consume(service, raw);
    }

    /** The server answered a request the "qua Proxy" mode handed back: its fallback is no longer needed. */
    void onProxyResponse(int messageId) {
        if (heldFallbacks.remove(messageId) != null) {
            forwardGuard.markResponse(messageId);
        }
    }

    @Override
    public void close() {
        closed = true;
        forwardGuard.close();
        heldFallbacks.clear();
        spoofs.clear();
        sendPool.shutdownNow();
        try {
            sendPool.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    boolean isClosed() {
        return closed;
    }

    // ------------------------------------------------------------------ helpers

    private long holdWaitMs() {
        if (holdWaitOverrideMs > 0) {
            return holdWaitOverrideMs;
        }
        int min = Math.max(1, Math.min(120, engine.config().heldWaitMinutes));
        return min * 60_000L;
    }

    private static String minutes(long ms) {
        return ms >= 60_000L ? (ms / 60_000L) + " phút" : Math.max(1, ms / 1000) + " giây";
    }

    private void keepOnTree(Service service, byte[] request, String url, ActionInterceptRule rule, String source) {
        try {
            engine.onProxyHeldRequest(service, request, url, rule, source);
        } catch (RuntimeException e) {
            errorLog.accept(Text.EXT_NAME + " keep-on-tree: " + e);
        }
    }

    private void safeLog(String line) {
        try {
            engine.log(line, null);
        } catch (RuntimeException ignored) {
            // logging must never break the Proxy
        }
    }

    static byte[] markSentByJCrawl(byte[] resp) {
        int end = -1;
        for (int i = 0; i + 1 < resp.length; i++) {
            if (resp[i] == '\r' && resp[i + 1] == '\n') {
                end = i;
                break;
            }
        }
        if (end < 0) {
            return resp;
        }
        byte[] h = ("\r\n" + SENT_BY_JCRAWL + ": 1").getBytes(StandardCharsets.ISO_8859_1);
        byte[] out = new byte[resp.length + h.length];
        System.arraycopy(resp, 0, out, 0, end);
        System.arraycopy(h, 0, out, end, h.length);
        System.arraycopy(resp, end, out, end + h.length, resp.length - end);
        return out;
    }
}
