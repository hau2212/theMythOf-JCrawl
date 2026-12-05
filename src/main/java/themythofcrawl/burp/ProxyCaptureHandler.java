package themythofcrawl.burp;

import java.util.function.Consumer;

import burp.api.montoya.proxy.http.InterceptedResponse;
import burp.api.montoya.proxy.http.ProxyResponseHandler;
import burp.api.montoya.proxy.http.ProxyResponseReceivedAction;
import burp.api.montoya.proxy.http.ProxyResponseToBeSentAction;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * Captures browser traffic for the tree (hands it to the engine's capture thread; never blocks the Proxy) and
 * tells the gate when a request it handed back to the Proxy got its answer.
 */
final class ProxyCaptureHandler implements ProxyResponseHandler {
    private final Engine engine;
    private final ProxyGateHandler gate;
    private final Consumer<String> errorLog;

    ProxyCaptureHandler(Engine engine, ProxyGateHandler gate, Consumer<String> errorLog) {
        this.engine = engine;
        this.gate = gate;
        this.errorLog = errorLog;
    }

    @Override
    public ProxyResponseReceivedAction handleResponseReceived(InterceptedResponse r) {
        try {
            gate.onProxyResponse(r.messageId());
        } catch (Throwable ignored) {
            // never break the Proxy
        }
        return ProxyResponseReceivedAction.continueWith(r);
    }

    @Override
    public ProxyResponseToBeSentAction handleResponseToBeSent(InterceptedResponse r) {
        try {
            // already captured by JCrawl itself (held request) or a spoofed answer of a kept request
            if ("true".equalsIgnoreCase(r.headerValue("X-JCrawl-Held")) || r.headerValue(ProxyGateHandler.SENT_BY_JCRAWL) != null) {
                return ProxyResponseToBeSentAction.continueWith(r);
            }
            var req = r.initiatingRequest();
            var svc = req.httpService();
            Engine.Message m = new Engine.Message(new Service(svc.host(), svc.port(), svc.secure()),
                    req.toByteArray().getBytes(), r.toByteArray().getBytes(), req.url());
            engine.tapProxy(m);          // V_14.10 "Tự đẩy lên server" (queued, never blocks the Proxy)
            engine.onProxyMessage(m);
        } catch (RuntimeException e) {
            errorLog.accept(Text.EXT_NAME + " capture: " + e);
        }
        return ProxyResponseToBeSentAction.continueWith(r);
    }
}
