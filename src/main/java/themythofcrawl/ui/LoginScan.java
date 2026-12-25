package themythofcrawl.ui;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.LoginPaste;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.HeaderRule;

/** V_16.21: every token and session cookie in the captured APIs: what the browser sent, and what the site gave out. Not on the EDT. */
final class LoginScan {
    /** More than one looks through; the newest are kept. */
    static final int MOST = 500;
    private static final int BODY = 64 * 1024;

    record Found(HeaderRule rule, String from) {
    }

    private LoginScan() {
    }

    static List<Found> of(Collection<ApiGroup> groups) {
        List<ApiGroup> l = new ArrayList<>(groups);
        Map<HeaderRule, Found> out = new LinkedHashMap<>();
        for (int i = l.size() - 1; i >= 0 && out.size() < MOST; i--) {
            ApiGroup g = l.get(i);
            if (g.bare()) {
                continue;
            }
            String api = Text.apiLabel(g.gid()) + ", " + g.method() + " " + Text.shortPath(g.path(), 40);
            byte[] resp = Blob.bytesOf(g.origResponse());
            if (resp != null) {
                String s = new String(resp, 0, Math.min(resp.length, Math.max(0, HttpBytes.bodyOffset(resp)) + BODY), StandardCharsets.UTF_8);
                String low = s.toLowerCase(java.util.Locale.ROOT);
                if (low.contains("set-cookie:") || low.contains("token") || low.contains("jwt")) {
                    put(out, LoginPaste.read(s), "Trả về ở " + api);
                }
            }
            byte[] req = Blob.bytesOf(g.origRequest());
            if (req != null) {
                int end = HttpBytes.bodyOffset(req);
                put(out, LoginPaste.read(new String(req, 0, end > 0 ? Math.min(end, req.length) : Math.min(req.length, BODY), StandardCharsets.ISO_8859_1)), "Gửi ở " + api);
            }
        }
        return List.copyOf(out.values());
    }

    private static void put(Map<HeaderRule, Found> out, LoginPaste.Read r, String from) {
        for (LoginPaste.Item i : r.items()) {
            if (i.login() && !i.rule().mode().removes() && out.size() < MOST) {
                out.putIfAbsent(i.rule(), new Found(i.rule(), from));
            }
        }
    }
}
