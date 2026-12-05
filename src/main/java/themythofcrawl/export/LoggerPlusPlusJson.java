package themythofcrawl.export;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/**
 * V_13.9 "Đưa bản gốc sang Logger++": writes past request / response pairs as a Logger++ "Import Json" file, marked
 * NOT exported, so Logger++ > Options > Import Json followed by "Re Push" uploads exactly those pairs (original time,
 * original response) to the tracking server. Nothing is sent to the tested web site.
 * <p>
 * Format read from the Logger++ jar the team uses ({@code LoggerImport.importJson}): a JSON array of
 * {@code {Entry: {Tool, Exported...}, Request: {AsBase64, URL, Time...}, Response: {AsBase64, Time, Status...}}};
 * times use Logger++'s {@code JSON_DATE_FORMAT} {@code "MMM d, yyyy, h:mm:ss a"} in the default locale of the JVM
 * (JCrawl runs in the same Burp JVM as Logger++, so the format matches what it parses).
 */
public final class LoggerPlusPlusJson {
    /** Logger++ LogProcessor.JSON_DATE_FORMAT. */
    public static final String DATE_FORMAT = "MMM d, yyyy, h:mm:ss a";

    /** One original exchange. {@code requestTimeMs} / {@code responseTimeMs}: when it happened (0 = unknown, now). */
    public record Pair(Service service, byte[] request, byte[] response, long requestTimeMs, long responseTimeMs, String tool) {
    }

    private LoggerPlusPlusJson() {
    }

    public static String write(List<Pair> pairs) {
        SimpleDateFormat fmt = new SimpleDateFormat(DATE_FORMAT, Locale.getDefault());
        List<Object> out = new ArrayList<>();
        for (Pair p : pairs) {
            out.add(entry(p, fmt));
        }
        return oneAsciiLine(Json.write(out));
    }

    /**
     * V_14.11: Logger++ Import Json reads ONLY THE FIRST LINE of the file ({@code readFile(path).get(0)}), so the
     * whole array must sit on one line (a pretty-printed file imports 0 entries). Non-ASCII characters are written as
     * {@code \\uXXXX} so the file reads the same whatever charset Logger++'s FileReader uses.
     */
    static String oneAsciiLine(String json) {
        StringBuilder sb = new StringBuilder(json.length() + 16);
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\n' || c == '\r') {
                continue;   // structural whitespace only: line breaks inside strings are already escaped
            }
            if (c > 0x7E) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    static Map<String, Object> entry(Pair p, SimpleDateFormat fmt) {
        byte[] req = p.request() == null ? new byte[0] : p.request();
        byte[] resp = p.response() == null ? new byte[0] : p.response();
        String[] rl = Text.requestLine(req);
        String method = rl != null ? rl[0] : "GET";
        String pathQuery = rl != null ? rl[1] : "/";
        int q = pathQuery.indexOf('?');
        String path = q < 0 ? pathQuery : pathQuery.substring(0, q);
        Service s = p.service();
        boolean def = s == null || s.port() == (s.secure() ? 443 : 80);
        String host = s == null ? "" : s.host();
        String url = s == null ? pathQuery : s.protocol() + "://" + host + (def ? "" : ":" + s.port()) + pathQuery;
        long now = System.currentTimeMillis();
        long reqT = p.requestTimeMs() > 0 ? p.requestTimeMs() : now;
        long respT = p.responseTimeMs() > 0 ? p.responseTimeMs() : reqT;
        String tool = Text.blank(p.tool()) ? "PROXY" : p.tool().toUpperCase(Locale.ROOT);

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("Tool", tool);
        entry.put("Tags", List.of());
        entry.put("InScope", true);
        entry.put("Exported", false); // Re Push uploads entries that are not exported yet
        entry.put("ListenInterface", "");
        entry.put("ClientIP", "");

        int reqBodyLen = Math.max(0, req.length - HttpBytes.bodyOffset(req));
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("AsBase64", Base64.getEncoder().encodeToString(req));
        request.put("Time", fmt.format(new Date(reqT)));
        request.put("Tool", tool);
        request.put("Complete", true);
        request.put("URL", url);
        request.put("Method", method);
        request.put("Path", path);
        request.put("PathQuery", pathQuery);
        request.put("Protocol", s == null ? "https" : s.protocol());
        request.put("IsSSL", s == null || s.secure());
        request.put("Hostname", host);
        request.put("Port", s == null ? 443 : s.port());
        request.put("BodyLength", reqBodyLen);
        request.put("Length", reqBodyLen);

        Integer st = HttpBytes.statusCode(resp);
        int respBodyLen = resp.length == 0 ? 0 : Math.max(0, resp.length - HttpBytes.bodyOffset(resp));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("AsBase64", Base64.getEncoder().encodeToString(resp));
        response.put("Time", fmt.format(new Date(respT)));
        response.put("Status", st == null ? 0 : st);
        response.put("BodyLength", respBodyLen);
        response.put("Length", respBodyLen);
        response.put("RTT", (int) Math.max(0, Math.min(Integer.MAX_VALUE, respT - reqT)));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Entry", entry);
        m.put("Request", request);
        m.put("Response", response);
        return m;
    }

    /** Status of a response, 0 when unknown (shown before writing: non-2xx gets a warning). */
    public static int status(byte[] response) {
        Integer st = HttpBytes.statusCode(response);
        return st == null ? 0 : st;
    }

    static String text(byte[] b) {
        return new String(b, StandardCharsets.ISO_8859_1);
    }
}
