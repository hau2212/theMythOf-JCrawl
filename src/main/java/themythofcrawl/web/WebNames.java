package themythofcrawl.web;

import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** V_15.11: what the page in the browser may do with a held request. V_16.21: with the words of the buttons in Burp. */
public final class WebNames {
    private WebNames() {
    }

    /** The four buttons on a held request (web never offers DROP_AND_SAVE: Burp keeps that one). */
    public static final Map<String, ResolutionKind> HELD_ACTIONS = held();

    private static Map<String, ResolutionKind> held() {
        Map<String, ResolutionKind> m = new LinkedHashMap<>();
        m.put("pass", ResolutionKind.FORWARD);
        m.put("pass-quiet", ResolutionKind.FORWARD_QUIET);
        m.put("later", ResolutionKind.HOLD_AND_SPOOF);
        m.put("cancel", ResolutionKind.DROP);
        return Collections.unmodifiableMap(m);
    }

    /** The button. */
    public static String held(ResolutionKind k) {
        return switch (k) {
            case FORWARD -> "Gửi tới site";
            case FORWARD_QUIET -> "Gửi riêng";
            case HOLD_AND_SPOOF, DROP_AND_SAVE -> "Giữ trên cây";
            case DROP -> "Hủy request";
        };
    }

    /** What is said when it is done. {@code what}: "GET /api/users". */
    public static String done(ResolutionKind k, String what) {
        return switch (k) {
            case FORWARD -> "Đã gửi " + what + " tới site";
            case FORWARD_QUIET -> "Đã gửi riêng " + what + ", Logger++ không thấy";
            case HOLD_AND_SPOOF, DROP_AND_SAVE -> "Đã giữ " + what + " trên cây, không gửi đi";
            case DROP -> "Đã hủy " + what;
        };
    }
}
