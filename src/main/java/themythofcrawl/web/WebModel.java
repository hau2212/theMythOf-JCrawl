package themythofcrawl.web;

import java.util.Map;

/**
 * V_15.11 what the web UI reads and does. {@link WebServer} calls it on a {@code JCrawl-web} thread; the Burp side
 * ({@code ui.WebBridge}) moves the work to the EDT. Values are plain Maps / Lists / Strings / Numbers / Booleans, written
 * with {@code core.Json}. Never put a secret (tracking token, Elastic password, role header values) in a value.
 */
public interface WebModel {

    /**
     * V_16.19: an answer that is no JSON.
     *
     * @param name what it is saved as, "" = it is shown in the page
     * @param body the content; when null it is what is in {@code file}
     */
    record WebFile(String name, String type, byte[] body, java.nio.file.Path file) {
    }

    /** Read view {@code what} ("summary", "apis", "api", ...). Null = no such view (404). It may be a {@link WebFile}. */
    Object read(String what, Map<String, String> query) throws Exception;

    /** Run action {@code what} ("capture", "held", "push"). Returns {"ok":bool,"note":text}. Null = no such action. */
    Map<String, Object> act(String what, Map<String, Object> body) throws Exception;

    /** V_16.19: how large the body of this action may be: many cells are pasted in one go. */
    default int most(String what) {
        return WebGuard.MAX_BODY;
    }
}
