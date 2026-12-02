package themythofcrawl.burp;

import java.util.function.Consumer;

import burp.api.montoya.core.ToolType;
import burp.api.montoya.http.handler.HttpHandler;
import burp.api.montoya.http.handler.HttpRequestToBeSent;
import burp.api.montoya.http.handler.HttpResponseReceived;
import burp.api.montoya.http.handler.RequestToBeSentAction;
import burp.api.montoya.http.handler.ResponseReceivedAction;
import burp.api.montoya.http.message.responses.HttpResponse;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * Completes what {@link ProxyGateHandler} prepared: a Proxy request it let through with {@code doNotIntercept}
 * is answered here with the ready response (a held request's real answer, or the "200 ảo" of a blocked one)
 * instead of reaching the server. Only Proxy traffic is touched; cheap when nothing is waiting.
 */
final class SpoofHttpHandler implements HttpHandler {
    private final ProxyGateHandler gate;
    private final Consumer<String> errorLog;

    SpoofHttpHandler(ProxyGateHandler gate, Consumer<String> errorLog) {
        this.gate = gate;
        this.errorLog = errorLog;
    }

    @Override
    public RequestToBeSentAction handleHttpRequestToBeSent(HttpRequestToBeSent req) {
        try {
            if (gate.hasPendingSpoof() && req.toolSource() != null && req.toolSource().isFromTool(ToolType.PROXY)) {
                var svc = req.httpService();
                Service service = new Service(svc.host(), svc.port(), svc.secure());
                String spoof = gate.takeSpoof(service, req.toByteArray().getBytes());
                if (spoof != null) {
                    RequestToBeSentAction spoofed = Extension.invokeSpoof(HttpResponse.httpResponse(spoof));
                    if (spoofed != null) {
                        return spoofed;
                    }
                    RequestToBeSentAction dropped = Extension.invokeDrop();
                    if (dropped != null) {
                        return dropped;
                    }
                }
            }
        } catch (Throwable e) {
            errorLog.accept(Text.EXT_NAME + " proxy-spoof: " + e);
        }
        return RequestToBeSentAction.continueWith(req);
    }

    @Override
    public ResponseReceivedAction handleHttpResponseReceived(HttpResponseReceived resp) {
        return ResponseReceivedAction.continueWith(resp);
    }
}
