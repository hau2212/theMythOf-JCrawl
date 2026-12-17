package themythofcrawl.app;

import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * V_16.12 (split out of {@link Engine}, behaviour unchanged): requests held at the Proxy gate ("Chờ duyệt") and how
 * they leave it. The one send path of a released request, the Burp Scope question asked before it goes out (Logger++
 * "In scope items only"), the late send of a request whose wait ran out, and the taps that see Proxy traffic and
 * released requests ("Tự đẩy lên server"). {@link Engine} keeps every public method and calls this class; the lock and
 * the state it touches (config, queue, threads) stay on the Engine.
 */
final class HeldGate {
    private final Engine e;
    private volatile Engine.ProxyTap proxyTap;
    /** V_15.12: sees every request released from the gate that got a response (Gửi lên Server / Gửi riêng / gửi muộn). */
    private volatile Engine.ProxyTap releasedTap;
    private volatile java.util.function.Function<String, Engine.ScopeChoice> scopeAsk;
    private final java.util.Set<String> scopeAskSkip = java.util.concurrent.ConcurrentHashMap.newKeySet();

    HeldGate(Engine e) {
        this.e = e;
    }

    void setProxyTap(Engine.ProxyTap t) {
        proxyTap = t;
    }

    void setReleasedTap(Engine.ProxyTap t) {
        releasedTap = t;
    }

    /** V_15.12: the scheme://host[:port]/ part of {@code url} (what goes into Burp's Target Scope); null when unparsable. */
    static String urlOrigin(String url) {
        if (url == null) {
            return null;
        }
        int scheme = url.indexOf("://");
        if (scheme <= 0) {
            return null;
        }
        int slash = url.indexOf('/', scheme + 3);
        String o = slash < 0 ? url : url.substring(0, slash);
        return o.length() <= scheme + 3 ? null : o + "/";
    }

    /**
     * V_15.12: why Logger++ would NOT show a request JCrawl sends through Burp to {@code url}, or null when nothing
     * on JCrawl's side stops it. Logger++ logs tool "Extensions" (tick Extender) and, with "In scope items only",
     * only URLs inside Burp's Target Scope.
     */
    String loggerBlindReason(String url, boolean quiet) {
        if (quiet || e.config.quietSend) {
            return "đang Gửi riêng (ngoài Burp): Logger++ không bao giờ thấy";
        }
        if (url != null && !e.inBurpScope(url)) {
            return "URL ngoài Target Scope của Burp: Logger++ bật \"In scope items only\" sẽ KHÔNG ghi";
        }
        return null;
    }

    /** V_15.12 "Thêm host vào Scope": only on the user's click. True when Burp took it. */
    boolean includeInBurpScope(String url) {
        String o = urlOrigin(url);
        if (o == null) {
            return false;
        }
        boolean ok;
        try {
            ok = e.bridge.includeInScope(o);
        } catch (RuntimeException ex) {
            ok = false;
        }
        e.log(ok ? "Đã thêm " + o + " vào Target Scope của Burp (để Logger++ ghi request gửi qua Burp)."
                : "Không thêm được " + o + " vào Target Scope của Burp.", null);
        return ok;
    }

    /** Called by the Proxy response handler for browser traffic only (never for JCrawl's own sends). Never blocks. */
    void tapProxy(Engine.Message m) {
        Engine.ProxyTap t = proxyTap;
        if (t == null || e.closed || m == null) {
            return;
        }
        try {
            t.exchange(m, System.currentTimeMillis());
        } catch (RuntimeException ignored) {
            // the tap must never break the Proxy
        }
    }

    /**
     * V_12.8: the ONE send path of a request released from the gate (Gửi lên Server / Gửi riêng, the "qua Proxy"
     * fallback and a late send of a request whose wait ran out). Blocking: never call it on the Proxy thread or the
     * EDT. Through Burp (Logger++ sees it) unless {@code quiet} or the global "Gửi riêng" is on; the "Bảo vệ round"
     * skip header is added as for every JCrawl send; the result is captured like a Proxy message; every step goes
     * to the Nhật ký so a missing request can be traced.
     */
    Engine.ReleasedSend sendReleased(Service s, byte[] request, String method, String path, String url, long auditSeq,
                                     boolean quiet, String trigger) {
        boolean quietAll = quiet || e.config.quietSend;
        byte[] copy = java.util.Arrays.copyOf(request, request.length);
        byte[] bytes = quietAll ? copy : e.guardUpload(copy, method, s, path, false);
        boolean skipped = !quietAll && HttpBytes.header(bytes, Engine.SKIP_HEADER) != null;
        String via = quietAll ? Engine.ROUTE_QUIET : skipped ? Engine.ROUTE_SKIP : Engine.ROUTE_BURP;
        String label = "[" + method + " " + path + "]";
        String why = Text.blank(trigger) ? "" : " (" + trigger + ")";
        e.log("ĐANG GỬI " + label + why + " " + via + " ...", null);
        Bridge.Sent sent;
        try {
            sent = quietAll ? e.bridge.sendQuiet(s, bytes) : e.bridge.send(s, bytes);
        } catch (RuntimeException ex) {
            sent = new Bridge.Sent(null, 0, String.valueOf(ex.getMessage() != null ? ex.getMessage() : ex));
        }
        if (sent == null) {
            sent = new Bridge.Sent(null, 0, "no result");
        }
        byte[] resp = sent.response();
        Integer stc = resp == null ? null : HttpBytes.statusCode(resp);
        int st = stc == null ? 0 : stc;
        Engine.TrackingGuard tg = e.trackingGuard;
        if (tg != null && !quietAll && resp != null) {
            try {
                tg.sent(-1, method, s, path, !skipped);
            } catch (RuntimeException ignored) {
                // never break a send
            }
        }
        String blind = quietAll ? null : loggerBlindReason(url, false);
        if (blind != null) {
            e.log("CẢNH BÁO Logger++ " + label + ": " + blind + ". Thêm host vào Scope (Hàng chờ Chặn hỏi trước khi gửi)"
                    + " hoặc bật \"Gửi lên Server xong thì đẩy luôn lên server theo dõi\".", null);
        }
        String result = resp != null ? "HTTP " + st : "KHÔNG có phản hồi";
        e.recordGateAuditOutcome(auditSeq, (quietAll ? "Gửi riêng" : "Đã gửi lên Server") + why + " " + via + " -> " + result);
        e.log((quietAll ? "ĐÃ GỬI RIÊNG " : "ĐÃ GỬI LÊN SERVER ") + label + why + " " + via + " -> " + result
                + (sent.error() != null ? " (" + sent.error() + ")" : "")
                + (sent.elapsedMs() > 0 ? " · " + sent.elapsedMs() + " ms" : "") + ".", null);
        if (resp != null) {
            Engine.Message done = new Engine.Message(s, bytes, resp, url);
            e.onProxyMessage(done);
            Engine.ProxyTap rt = releasedTap;
            if (rt != null && !e.closed) {
                try {
                    rt.exchange(done, System.currentTimeMillis());
                } catch (RuntimeException ignored) {
                    // the tap must never break a send
                }
            }
        }
        return new Engine.ReleasedSend(sent, bytes, via, st);
    }

    /** V_15.12: the UI's question (EDT, modal; it answers null when it cannot ask); null = never ask. */
    void setScopeAsk(java.util.function.Function<String, Engine.ScopeChoice> ask) {
        scopeAsk = ask;
    }

    /**
     * V_15.12: before a held request goes out through Burp: when its URL is outside Burp's Target Scope, Logger++
     * ("In scope items only") would not log it, so the user decides once per host. False = do not send.
     */
    boolean scopeCheckBeforeSend(String url) {
        java.util.function.Function<String, Engine.ScopeChoice> ask = scopeAsk;
        String origin = urlOrigin(url);
        if (ask == null || origin == null || e.config.quietSend || e.inBurpScope(url) || scopeAskSkip.contains(origin)) {
            return true;
        }
        Engine.ScopeChoice c;
        try {
            c = ask.apply(origin);
        } catch (RuntimeException ex) {
            c = null;
        }
        if (c == null) {
            return true;   // nobody could be asked (not the UI thread): send, and ask again next time
        }
        if (c == Engine.ScopeChoice.CANCEL) {
            e.log("Chưa gửi " + origin + ": bạn chọn Thôi ở câu hỏi Scope (request vẫn đang chờ).", null);
            return false;
        }
        if (c == Engine.ScopeChoice.ADD_AND_SEND) {
            includeInBurpScope(url);
        } else {
            scopeAskSkip.add(origin);
        }
        return true;
    }

    /** V_15.12: {@code askScope} false = never show the Scope question (the web page cannot answer a Burp dialog). */
    Engine.HeldRelease releaseHeld(ProxyInterceptQueue.PendingRequest pr, ProxyInterceptQueue.ResolutionKind kind,
                                   byte[] payload, boolean askScope) {
        if (pr == null || kind == null) {
            return Engine.HeldRelease.ALREADY_HANDLED;
        }
        if (askScope && kind == ProxyInterceptQueue.ResolutionKind.FORWARD && pr.resolution() == null
                && !scopeCheckBeforeSend(pr.url())) {
            return Engine.HeldRelease.CANCELLED;
        }
        if (e.proxyQueue.resolve(pr.id(), kind, payload)) {
            return Engine.HeldRelease.RELEASED;
        }
        if (pr.timedOut()) {
            if (kind == ProxyInterceptQueue.ResolutionKind.FORWARD || kind == ProxyInterceptQueue.ResolutionKind.FORWARD_QUIET) {
                return sendLateHeld(pr, payload, kind == ProxyInterceptQueue.ResolutionKind.FORWARD_QUIET)
                        ? Engine.HeldRelease.SENT_LATE : Engine.HeldRelease.ALREADY_HANDLED;
            }
            return Engine.HeldRelease.KEPT_ON_TREE;
        }
        return Engine.HeldRelease.ALREADY_HANDLED;
    }

    /** V_12.8: the sentence shown after {@link #releaseHeld}. */
    static String releaseNote(Engine.HeldRelease r, ProxyInterceptQueue.ResolutionKind kind,
                                     ProxyInterceptQueue.PendingRequest pr) {
        String what = "#" + pr.id() + " " + pr.method() + " " + Text.shortPath(pr.path(), 42);
        return switch (r) {
            case RELEASED -> kind.label + ": " + what;
            case SENT_LATE -> "Request " + what + " đã hết giờ chờ (trình duyệt đã bỏ kết nối) -> JCrawl gửi muộn"
                    + (kind == ProxyInterceptQueue.ResolutionKind.FORWARD_QUIET ? " (gửi riêng)." : " qua Burp (Logger++ thấy).")
                    + " Xem kết quả trong Nhật ký.";
            case KEPT_ON_TREE -> "Request " + what + " đã hết giờ chờ trước đó: nó đang được giữ trên cây (chưa gửi), không cần làm gì thêm.";
            case CANCELLED -> "Chưa gửi " + what + ": vẫn đang chờ trong Hàng chờ Chặn.";
            case ALREADY_HANDLED -> {
                ProxyInterceptQueue.Resolution done = pr.resolution();
                yield "Request " + what + " đã được xử lý trước đó"
                        + (done != null ? " (" + done.kind().label + (done.timedOut() ? ", gửi muộn rồi" : "") + ")" : "")
                        + ": không gửi thêm lần nữa.";
            }
        };
    }

    /**
     * V_12.8: "Gửi" pressed on a request whose wait ran out (the browser connection is gone, JCrawl already kept it on
     * the tree): send it once, late, on a JCrawl send thread. False when it was not timed out or was already sent.
     */
    boolean sendLateHeld(ProxyInterceptQueue.PendingRequest pr, byte[] payload, boolean quiet) {
        if (pr == null || e.closed || !pr.claimLateSend()) {
            return false;
        }
        byte[] bytes = payload != null && payload.length > 0 ? payload : pr.originalRequest();
        e.log("Request #" + pr.id() + " [" + pr.method() + " " + pr.path() + "] đã hết giờ chờ trước khi bấm Gửi -> JCrawl gửi muộn.",
                null);
        try {
            e.sendExec.execute(() -> e.safely(() -> sendReleased(pr.service(), bytes, pr.method(), pr.path(), pr.url(), 0L,
                    quiet, "gửi muộn sau khi hết giờ chờ")));
            return true;
        } catch (RuntimeException rejected) {
            e.log("Không xếp được lượt gửi muộn #" + pr.id() + ": " + rejected, null);
            return false;
        }
    }
}
