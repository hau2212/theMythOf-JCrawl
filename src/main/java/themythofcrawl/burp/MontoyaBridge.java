package themythofcrawl.burp;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.core.ByteArray;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.http.message.responses.HttpResponse;
import burp.api.montoya.proxy.ProxyHttpRequestResponse;
import themythofcrawl.app.Bridge;
import themythofcrawl.model.Service;

/** Engine -> Burp through the Montoya API. */
final class MontoyaBridge implements Bridge {
    private final MontoyaApi api;

    MontoyaBridge(MontoyaApi api) {
        this.api = api;
    }

    static HttpService service(Service s) {
        return HttpService.httpService(s.host(), s.port(), s.secure());
    }

    static HttpRequest request(Service s, byte[] bytes) {
        return HttpRequest.httpRequest(service(s), ByteArray.byteArray(bytes));
    }

    @Override
    public boolean inScope(String url) {
        try {
            return api.scope().isInScope(url);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean includeInScope(String url) {
        try {
            api.scope().includeInScope(url);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public Sent send(Service s, byte[] req) {
        long t0 = System.currentTimeMillis();
        try {
            HttpRequestResponse rr = api.http().sendRequest(request(s, req));
            long ms = System.currentTimeMillis() - t0;
            if (rr == null || !rr.hasResponse()) {
                return new Sent(null, ms, "No response (timeout / connection failure)");
            }
            return new Sent(rr.response().toByteArray().getBytes(), ms, null);
        } catch (RuntimeException e) {
            return new Sent(null, System.currentTimeMillis() - t0, String.valueOf(e.getMessage() != null ? e.getMessage() : e));
        }
    }

    @Override
    public Sent sendQuiet(Service s, byte[] req) {
        return themythofcrawl.app.DirectHttp.send(s, req);
    }

    @Override
    public void toRepeater(Service s, byte[] req, String tabName) {
        api.repeater().sendToRepeater(request(s, req), tabName);
    }

    /** Longer requests are uploads: the start says which API it is. */
    private static final int READ_MAX = 256 * 1024;

    @Override
    public boolean readHistory(HistoryReader to) {
        // the filter does the reading, so that no list of a big project is built
        api.proxy().history(rr -> {
            try {
                if (to.want(rr.id())) {
                    to.row(past(rr));
                }
            } catch (RuntimeException broken) {
                // one row that cannot be read does not hide the others
            }
            return false;
        });
        return true;
    }

    private static Past past(ProxyHttpRequestResponse rr) {
        HttpRequest q = rr.finalRequest() != null ? rr.finalRequest() : rr.request();
        HttpService s = rr.httpService();
        ByteArray all = q.toByteArray();
        HttpResponse a = rr.hasResponse() ? rr.response() : null;
        boolean held = a != null && "true".equalsIgnoreCase(a.headerValue("X-JCrawl-Held"));
        return new Past(rr.id(), millis(rr), new Service(s.host(), s.port(), s.secure()), q.method(), q.path(),
                (all.length() > READ_MAX ? all.subArray(0, READ_MAX) : all).getBytes(), a == null || held ? 0 : a.statusCode(),
                a == null || held ? 0 : Math.max(0, a.toByteArray().length() - a.bodyOffset()), a == null || held ? "" : a.mimeType().name(),
                held, a != null && a.headerValue(ProxyGateHandler.SENT_BY_JCRAWL) != null, () -> a == null || held ? null : a.toByteArray().getBytes());
    }

    private static long millis(ProxyHttpRequestResponse rr) {
        return rr.time() == null ? 0 : rr.time().toInstant().toEpochMilli();
    }

    @Override
    public Whole historyRow(int id) {
        for (ProxyHttpRequestResponse rr : api.proxy().history(x -> x.id() == id)) {
            return whole(rr);
        }
        return null;
    }

    @Override
    public void historyRows(java.util.Set<Integer> ids, java.util.function.BiConsumer<Integer, Whole> to) {
        for (ProxyHttpRequestResponse rr : api.proxy().history(x -> ids.contains(x.id()))) {
            to.accept(rr.id(), whole(rr));
        }
    }

    private static Whole whole(ProxyHttpRequestResponse rr) {
        HttpRequest q = rr.finalRequest() != null ? rr.finalRequest() : rr.request();
        HttpService s = rr.httpService();
        return new Whole(new Service(s.host(), s.port(), s.secure()), q.toByteArray().getBytes(),
                rr.hasResponse() ? rr.response().toByteArray().getBytes() : null, millis(rr));
    }

    @Override
    public void out(String line) {
        api.logging().logToOutput(line);
    }

    @Override
    public void err(String line) {
        api.logging().logToError(line);
    }
}
