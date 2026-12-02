package themythofcrawl.burp;

import burp.api.montoya.core.ByteArray;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.proxy.http.InterceptedRequest;
import burp.api.montoya.proxy.http.ProxyRequestReceivedAction;
import burp.api.montoya.proxy.http.ProxyRequestToBeSentAction;

/** The production binding of {@link ProxyGateHandler.Actions}: Montoya's static factories (need a running Burp). */
final class MontoyaGateActions implements ProxyGateHandler.Actions {

    @Override
    public ProxyRequestReceivedAction continueWith(HttpRequest request) {
        return ProxyRequestReceivedAction.continueWith(request);
    }

    @Override
    public ProxyRequestReceivedAction doNotIntercept(HttpRequest request) {
        return ProxyRequestReceivedAction.doNotIntercept(request);
    }

    @Override
    public ProxyRequestReceivedAction drop() {
        return ProxyRequestReceivedAction.drop();
    }

    @Override
    public ProxyRequestToBeSentAction continueToBeSent(InterceptedRequest request) {
        return ProxyRequestToBeSentAction.continueWith(request);
    }

    @Override
    public HttpRequest rebuild(InterceptedRequest original, byte[] bytes) {
        return HttpRequest.httpRequest(original.httpService(), ByteArray.byteArray(bytes));
    }

    @Override
    public boolean supportsSpoof() {
        return Extension.supportsSpoof();
    }
}
