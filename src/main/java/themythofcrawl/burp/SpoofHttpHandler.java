package themythofcrawl.burp;

import java.util.function.Consumer;

import burp.api.montoya.core.ByteArray;
import burp.api.montoya.core.ToolType;
import burp.api.montoya.http.handler.HttpHandler;
import burp.api.montoya.http.handler.HttpRequestToBeSent;
import burp.api.montoya.http.handler.HttpResponseReceived;
import burp.api.montoya.http.handler.RequestToBeSentAction;
import burp.api.montoya.http.handler.ResponseReceivedAction;
import burp.api.montoya.http.message.responses.HttpResponse;
import themythofcrawl.core.ActionEngine;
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
    private final Actions actions;

    SpoofHttpHandler(ProxyGateHandler gate, Consumer<String> errorLog) {
        this(gate, errorLog, BURP);
    }

    SpoofHttpHandler(ProxyGateHandler gate, Consumer<String> errorLog, Actions actions) {
        this.gate = gate;
        this.errorLog = errorLog;
        this.actions = actions;
    }

    /** What Burp is told in place of sending: a seam, the static factories of Montoya need a running Burp. Each is null when it cannot. */
    interface Actions {
        /** Byte for byte: a picture or a letter with an accent stays what the site sent. */
        RequestToBeSentAction answer(byte[] response);

        RequestToBeSentAction drop();

        RequestToBeSentAction send(HttpRequestToBeSent req);
    }

    private static final Actions BURP = new Actions() {
        @Override
        public RequestToBeSentAction answer(byte[] response) {
            return Extension.invokeSpoof(HttpResponse.httpResponse(ByteArray.byteArray(response)));
        }

        @Override
        public RequestToBeSentAction drop() {
            return Extension.invokeDrop();
        }

        @Override
        public RequestToBeSentAction send(HttpRequestToBeSent req) {
            return RequestToBeSentAction.continueWith(req);
        }
    };

    @Override
    public RequestToBeSentAction handleHttpRequestToBeSent(HttpRequestToBeSent req) {
        boolean stop = false;       // V_16.22: from here on an error does not send it
        try {
            if (gate.hasPendingSpoof() && req.toolSource() != null && req.toolSource().isFromTool(ToolType.PROXY)) {
                stop = ActionEngine.isActionMethod(req.method());
                var svc = req.httpService();
                Service service = new Service(svc.host(), svc.port(), svc.secure());
                byte[] spoof = gate.takeSpoof(service, req.toByteArray().getBytes());
                stop = spoof != null;
                if (stop) {
                    RequestToBeSentAction spoofed = actions.answer(spoof);
                    if (spoofed != null) {
                        return spoofed;
                    }
                }
            }
        } catch (Throwable e) {
            errorLog.accept(Text.EXT_NAME + " proxy-spoof: " + e);
        }
        if (stop) {
            RequestToBeSentAction dropped = actions.drop();
            if (dropped != null) {
                return dropped;
            }
            errorLog.accept(Text.EXT_NAME + " proxy-spoof: Burp này không cho dừng request ở đây, request đã đi tiếp");
        }
        return actions.send(req);
    }

    @Override
    public ResponseReceivedAction handleHttpResponseReceived(HttpResponseReceived resp) {
        return ResponseReceivedAction.continueWith(resp);
    }
}
