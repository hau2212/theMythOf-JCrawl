package themythofcrawl.web;

import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.ProxyInterceptQueue;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * V_15.11 the short WCrawl names (admin-panel style) used only by the web UI. Each label comes with a tone the page
 * turns into a colour: ok, no (neutral), ri (risk), ba (bad), wa (warn), na (nothing yet).
 */
public final class WebNames {
    private WebNames() {
    }

    public record Name(String label, String tone) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("label", label);
            m.put("tone", tone);
            return m;
        }
    }

    /** Phân quyền verdict -> short name. */
    public static Name verdict(AccessMatrix.Verdict v) {
        if (v == null) {
            return new Name("Chưa test", "na");
        }
        return switch (v) {
            case SEEN_OK -> new Name("OK", "ok");
            case DENIED_OK -> new Name("Chặn", "no");
            case BAC -> new Name("Nghi lỗi", "ri");
            case VIOLATION -> new Name("Lỗi quyền", "ba");
            case DIFF -> new Name("Khác", "wa");
            case SEEN_DENIED -> new Name("Thấy mà chặn", "wa");
            case UNKNOWN_OK -> new Name("Chưa crawl", "na");
            case STALE_ID -> new Name("ID cũ", "na");
            case ERROR -> new Name("Lỗi server", "ri");
            case NOT_SENT -> new Name("Chưa test", "na");
        };
    }

    /** The four buttons on a held request (web never offers DROP_AND_SAVE: Burp keeps that one). */
    public static final Map<String, ProxyInterceptQueue.ResolutionKind> HELD_ACTIONS = held();

    private static Map<String, ProxyInterceptQueue.ResolutionKind> held() {
        Map<String, ProxyInterceptQueue.ResolutionKind> m = new LinkedHashMap<>();
        m.put("pass", ProxyInterceptQueue.ResolutionKind.FORWARD);
        m.put("pass-quiet", ProxyInterceptQueue.ResolutionKind.FORWARD_QUIET);
        m.put("later", ProxyInterceptQueue.ResolutionKind.HOLD_AND_SPOOF);
        m.put("cancel", ProxyInterceptQueue.ResolutionKind.DROP);
        return java.util.Collections.unmodifiableMap(m);
    }

    /** Button / toast text for a held decision. */
    public static String held(ProxyInterceptQueue.ResolutionKind k) {
        return switch (k) {
            case FORWARD -> "Cho qua";
            case FORWARD_QUIET -> "Cho qua, không lưu";
            case HOLD_AND_SPOOF -> "Để sau";
            case DROP_AND_SAVE -> "Hủy, giữ bản lưu";
            case DROP -> "Hủy request";
        };
    }

    /** Server reconcile state -> short name. */
    public static Name server(String state) {
        if (state == null) {
            return new Name("Chưa đọc", "na");
        }
        return switch (state.toUpperCase(Locale.ROOT)) {
            case "SYNCED" -> new Name("Đã có", "ok");
            case "MISMATCH" -> new Name("Khác", "wa");
            case "MISSING" -> new Name("Thiếu trên server", "wa");
            default -> new Name("Chưa đọc", "na");
        };
    }
}
