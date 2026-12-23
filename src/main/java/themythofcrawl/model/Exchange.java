package themythofcrawl.model;

/**
 * V_16.13: one request and the response it really got. {@code by} is the role that sent it, null for the crawl account;
 * {@code timeMs} 0 = unknown.
 */
public record Exchange(Service service, String method, String path, Blob request, Blob response, Integer status, Integer length,
                       long timeMs, String by) {

    public boolean ok() {
        return response != null && status != null && status >= 200 && status < 300;
    }

    public Exchange withBlobs(Blob req, Blob resp) {
        return new Exchange(service, method, path, req, resp, status, length, timeMs, by);
    }
}
