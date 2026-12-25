package themythofcrawl.core;

import java.util.ArrayList;
import java.util.List;

/**
 * V_16.12 "Tự kiểm tra": what JCrawl can check about itself inside Burp, one line per thing, each with a status and how
 * to fix it. Pure: the UI gathers {@link Facts} (off the EDT, it touches the disk and Burp's scope) and this class only
 * turns them into lines, so every rule is tested without Burp.
 *
 * <p>Facts hold no secret on purpose: the tracking token and role tokens are only "present / missing" booleans and role
 * names, so nothing here can leak a token into the dialog or a copied report.
 */
public final class SelfCheck {

    private SelfCheck() {
    }

    /** Đạt / Cần xem / Lỗi. */
    public enum Level {
        OK("Đạt"), WARN("Cần xem"), ERROR("Lỗi");

        public final String label;

        Level(String label) {
            this.label = label;
        }
    }

    /** One line of the result: which part, status, what was found, how to fix it (or a hint when it is fine). */
    public record Item(String area, Level level, String message, String fix) {
        public Item {
            area = area == null ? "" : area;
            level = level == null ? Level.WARN : level;
            message = message == null ? "" : message;
            fix = fix == null ? "" : fix;
        }
    }

    /**
     * What the UI found. {@code burpVersion} is null outside Burp (tests, UI preview); {@code workspaceLocation} null
     * means the workspace keeps nothing on disk.
     */
    public record Facts(String burpVersion, String jcrawlVersion,
                        String workspaceLocation, boolean workspaceWritable,
                        boolean captureEnabled,
                        boolean quietSend, boolean heldForwardViaProxy,
                        int capturedHosts, List<String> hostsOutOfScope,
                        boolean gateOn, String gateSentence, int gatePending, int heldWaitMinutes,
                        int rolesTotal, int rolesEnabled, List<String> rolesExpired,
                        boolean trackingConfigured, String trackingRound, boolean trackingTokenPresent,
                        int webPort) {
        public Facts {
            jcrawlVersion = jcrawlVersion == null ? "" : jcrawlVersion;
            hostsOutOfScope = hostsOutOfScope == null ? List.of() : List.copyOf(hostsOutOfScope);
            rolesExpired = rolesExpired == null ? List.of() : List.copyOf(rolesExpired);
            gateSentence = gateSentence == null ? "" : gateSentence;
            trackingRound = trackingRound == null ? "" : trackingRound;
        }
    }

    public static final String BURP = "Burp";
    public static final String STORAGE = "Lưu trữ";
    public static final String CAPTURE = "Bắt";
    public static final String ROUTE = "Logger++: đường gửi";
    public static final String SCOPE = "Logger++: Scope";
    public static final String GATE = "Chặn Proxy";
    public static final String ROLES = "Vai trò";
    public static final String TRACKING = "Server theo dõi";
    public static final String WEB = "Bản web (beta)";

    public static List<Item> run(Facts f) {
        List<Item> out = new ArrayList<>();
        out.add(burp(f));
        out.add(storage(f));
        out.add(capture(f));
        out.add(route(f));
        out.add(scope(f));
        out.add(gate(f));
        out.add(roles(f));
        out.add(tracking(f));
        out.add(web(f));
        return out;
    }

    private static Item burp(Facts f) {
        if (f.burpVersion() == null || f.burpVersion().isBlank()) {
            return new Item(BURP, Level.WARN, "Không chạy trong Burp (chế độ xem thử): không bắt, không gửi được.",
                    "Nạp file jar trong Burp: Extensions > Add > Java.");
        }
        return new Item(BURP, Level.OK, "Burp " + f.burpVersion() + ", JCrawl " + f.jcrawlVersion() + ".", "");
    }

    private static Item storage(Facts f) {
        if (f.workspaceLocation() == null) {
            return new Item(STORAGE, Level.WARN, "Workspace không lưu ra đĩa: tắt Burp là mất API đã bắt.",
                    "Mở hoặc tạo dự án: workspace của dự án lưu vào thư mục bạn chọn.");
        }
        if (!f.workspaceWritable()) {
            return new Item(STORAGE, Level.ERROR, "Không ghi được vào " + f.workspaceLocation() + ".",
                    "Cấp quyền ghi cho thư mục này hoặc mở workspace ở thư mục khác.");
        }
        return new Item(STORAGE, Level.OK, "Lưu vào " + f.workspaceLocation() + ".", "");
    }

    private static Item capture(Facts f) {
        if (!f.captureEnabled()) {
            return new Item(CAPTURE, Level.WARN, "Bắt đang tắt: duyệt web sẽ không thêm API mới.",
                    "Bật Bắt khi bắt đầu crawl, ở đây hoặc ở thanh đầu trang.");
        }
        return new Item(CAPTURE, Level.OK, "Đang bắt request từ Proxy.", "");
    }

    private static Item route(Facts f) {
        if (f.quietSend()) {
            return new Item(ROUTE, Level.WARN, "Gửi riêng đang bật: mọi request JCrawl gửi đi ngoài Burp, Logger++ không bao giờ thấy.",
                    "Tắt \"Gửi riêng\" ở Cài đặt > Gửi request.");
        }
        if (f.heldForwardViaProxy()) {
            return new Item(ROUTE, Level.WARN,
                    "\"Gửi tới site\" trả request về Proxy: Logger++ chỉ thấy nếu tích ghi Proxy.",
                    "Tắt \"Trả request về Proxy (cách cũ)\" ở Cài đặt > Chặn để JCrawl tự gửi qua Burp.");
        }
        return new Item(ROUTE, Level.OK, "JCrawl gửi qua Burp: Logger++ thấy nếu tích ghi Extensions.",
                "Muốn chắc: gửi lại một API bất kỳ rồi tìm path của nó trong Logger++, cột Tool là Extensions.");
    }

    private static Item scope(Facts f) {
        List<String> out = f.hostsOutOfScope();
        if (f.capturedHosts() == 0) {
            return new Item(SCOPE, Level.OK, "Chưa bắt host nào.", "");
        }
        if (out.isEmpty()) {
            return new Item(SCOPE, Level.OK, (f.capturedHosts() == 1 ? "Host đã bắt nằm" : "Cả " + f.capturedHosts() + " host đã bắt đều nằm")
                    + " trong Target Scope của Burp.", "");
        }
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < out.size() && i < 3; i++) {
            names.append(i == 0 ? "" : ", ").append(out.get(i));
        }
        if (out.size() > 3) {
            names.append(" và ").append(out.size() - 3).append(" host khác");
        }
        return new Item(SCOPE, Level.WARN, out.size() + "/" + f.capturedHosts() + " host ngoài Target Scope: " + names + ".",
                "Nếu Logger++ bật \"In scope items only\" thì nó bỏ qua các host này. Thêm vào Target > Scope, hoặc tắt tùy chọn đó trong Logger++.");
    }

    private static Item gate(Facts f) {
        if (f.gatePending() > 0) {
            return new Item(GATE, Level.WARN, f.gatePending() + " request đang chờ duyệt; trình duyệt đợi tối đa "
                    + f.heldWaitMinutes() + " phút rồi JCrawl giữ request lại, không gửi.",
                    "Mở Hàng chờ duyệt rồi bấm Gửi tới site hoặc Hủy request.");
        }
        if (f.gateOn()) {
            return new Item(GATE, Level.OK, f.gateSentence(), "Chờ duyệt tối đa " + f.heldWaitMinutes() + " phút.");
        }
        return new Item(GATE, Level.OK, "Chặn đang tắt: request đi thẳng tới site.", "");
    }

    private static Item roles(Facts f) {
        if (!f.rolesExpired().isEmpty()) {
            return new Item(ROLES, Level.ERROR, "Token hết hạn: " + String.join(", ", f.rolesExpired())
                    + ". Gửi lại bằng vai trò này sẽ nhận 401, ma trận sai.",
                    "Đăng nhập lại rồi dán token mới ở trang Vai trò.");
        }
        if (f.rolesTotal() == 0) {
            return new Item(ROLES, Level.WARN, "Chưa có vai trò: chỉ gửi được bằng tài khoản đang crawl.",
                    "Thêm tài khoản test ở trang Vai trò.");
        }
        if (f.rolesEnabled() == 0) {
            return new Item(ROLES, Level.WARN, "Có " + f.rolesTotal() + " vai trò nhưng không bật vai trò nào.",
                    "Bật vai trò cần gửi lại ở trang Vai trò.");
        }
        return new Item(ROLES, Level.OK, f.rolesEnabled() + "/" + f.rolesTotal() + " vai trò đang bật, không token nào hết hạn.",
                "Token không ghi hạn thì chỉ có Kiểm tra phiên ở trang Vai trò mới biết còn dùng được không.");
    }

    private static Item tracking(Facts f) {
        if (!f.trackingConfigured()) {
            return new Item(TRACKING, Level.OK, "Chưa cấu hình (không bắt buộc).", "");
        }
        if (!f.trackingTokenPresent()) {
            return new Item(TRACKING, Level.WARN, "Đã chọn round " + f.trackingRound() + " nhưng chưa nhập token.",
                    "Nhập token ở phần kết nối server. Token chỉ giữ trong máy, không ghi ra file.");
        }
        return new Item(TRACKING, Level.OK, "Round " + f.trackingRound() + ", đã có token.", "");
    }

    private static Item web(Facts f) {
        if (f.webPort() > 0) {
            return new Item(WEB, Level.OK, "Đang chạy trên 127.0.0.1:" + f.webPort() + " (chỉ máy này mở được).", "");
        }
        return new Item(WEB, Level.OK, "Đang tắt.", "");
    }

    /** The worst status of the list (OK for an empty list). */
    public static Level worst(List<Item> items) {
        Level w = Level.OK;
        for (Item i : items) {
            if (i.level().ordinal() > w.ordinal()) {
                w = i.level();
            }
        }
        return w;
    }

    /** One-line summary: "Đạt 7, Cần xem 2, Lỗi 0". */
    public static String summary(List<Item> items) {
        int[] n = new int[Level.values().length];
        for (Item i : items) {
            n[i.level().ordinal()]++;
        }
        return Level.OK.label + " " + n[0] + ", " + Level.WARN.label + " " + n[1] + ", " + Level.ERROR.label + " " + n[2];
    }

    /** Plain text for "Chép kết quả" (pasted into a chat or a ticket). */
    public static String report(List<Item> items) {
        StringBuilder sb = new StringBuilder("JCrawl tự kiểm tra: ").append(summary(items)).append('\n');
        for (Item i : items) {
            sb.append("- [").append(i.level().label).append("] ").append(i.area()).append(": ").append(i.message());
            if (!i.fix().isEmpty()) {
                sb.append(". Cách sửa: ").append(i.fix());
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
