package themythofcrawl.core;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;

/** V_16.21: what one can ask for among the APIs, with one meaning on every page of Thu thập: a chip says the same number everywhere. */
public enum ApiLook {
    LOOK("Cần xem", "API có vai trò bị chặn, lỗi, hoặc trả nội dung khác nhau"),
    ACCESS("Nghi sai phân quyền", "Bỏ đăng nhập mà vẫn gọi được, trong khi vai trò khác bị chặn"),
    BROKEN("Lỗi server", "Có lần gửi trả mã 5xx hoặc không kết nối được"),
    UNSENT("Chưa gửi", "Chưa gửi bằng vai trò nào"),
    WAITING("Chờ xác nhận", "Chưa xác nhận chỗ trên cây"),
    TWICE("Trùng", "Cùng một API nằm ở nhiều nhánh"),
    FINE("Đúng hết", "Mọi vai trò đã gửi đều cho kết quả đúng mong đợi");

    public final String label;
    public final String tip;

    ApiLook(String label, String tip) {
        this.label = label;
        this.tip = tip;
    }

    public boolean is(ApiGroup g) {
        return switch (this) {
            case LOOK -> Audit.level(g).flagged();
            case ACCESS -> g.results().stream().anyMatch(r -> Audit.level(g, r) == AuditLevel.WARN);
            case BROKEN -> g.results().stream().anyMatch(ApiLook::broken);
            case UNSENT -> Audit.level(g) == AuditLevel.NONE;
            case WAITING -> g.pending();
            case TWICE -> g.dupTotal() > 1;
            case FINE -> Audit.level(g) == AuditLevel.OK;
        };
    }

    public static boolean broken(RoleResult r) {
        return ResultState.ERROR.equals(r.state()) || r.status() != null && r.status() >= 500;
    }

    /** All of them, 0 too, in the order they stand on the bar. */
    public static Map<ApiLook, Integer> count(Collection<ApiGroup> of) {
        Map<ApiLook, Integer> out = new LinkedHashMap<>();
        for (ApiLook l : values()) {
            int n = 0;
            for (ApiGroup g : of) {
                n += l.is(g) ? 1 : 0;
            }
            out.put(l, n);
        }
        return out;
    }

    /** What one role got, in a word or two; how it is judged is in {@link #why}. */
    public static String verdict(ApiGroup g, RoleResult r) {
        Integer st = r.status();
        if (ResultState.ERROR.equals(r.state())) {
            return "Không gửi được";
        }
        if (st == null) {
            return waits(r) ? "Đang gửi" : r.original() ? "Chưa có response" : "Chưa gửi";
        }
        if (st >= 500) {
            return "Lỗi server";
        }
        if (Audit.level(g, r) == AuditLevel.WARN) {
            return "Cần xem";
        }
        return st >= 200 && st < 300 ? "Gọi được" : st >= 300 && st < 400 ? "Chuyển hướng" : st == 401 || st == 403 ? "Bị chặn" : "Không gọi được";
    }

    private static boolean waits(RoleResult r) {
        return ResultState.SENDING.equals(r.state()) || ResultState.QUEUED.equals(r.state()) || ResultState.RETRY.equals(r.state());
    }

    private static final java.util.regex.Pattern LIKE = java.util.regex.Pattern.compile("(\\d+)% giống");

    /** One sentence about what one role got, "" = nothing to add. {@code crawled}: the roles the site was crawled with. */
    public static String why(ApiGroup g, RoleResult r, Collection<String> crawled) {
        Integer st = r.status();
        if (r.original()) {
            return st == null ? "" : g.originalEdited() ? "Bản gốc để so, request đã được sửa" : "Bản gốc để so";
        }
        if (ResultState.ERROR.equals(r.state())) {
            return Text.blank(r.error()) ? "Không kết nối được, hoặc quá thời gian chờ" : r.error();
        }
        if (st == null) {
            return r.customRequest() != null ? "Request đã được sửa, chưa gửi" : "";
        }
        String badge = Text.nz(r.accessBadge());
        java.util.regex.Matcher like = LIKE.matcher(badge);
        String same = like.find() ? ", nội dung giống bản gốc " + like.group(1) + "%" : "";
        if (badge.startsWith("Nghi BAC")) {
            return "Không thấy chức năng này khi crawl nhưng vẫn gọi được" + same;
        }
        if (badge.startsWith("Vi phạm")) {
            return "Không được dùng nhánh này nhưng vẫn gọi được" + same;
        }
        if (badge.startsWith("Chưa kết luận")) {
            return "Chưa kết luận được: ID này đã bị lần gửi trước xóa";
        }
        boolean mine = crawled.contains(Text.nz(r.roleKey())), seen = g.seenBy(r.roleKey());
        if (st >= 200 && st < 300) {
            if (r.strippedAuth()) {
                return Audit.level(g, r) == AuditLevel.WARN ? "Không đăng nhập vẫn gọi được, trong khi vai trò khác bị chặn" : "Không đăng nhập vẫn gọi được";
            }
            Integer base = g.baseLength();
            int more = base == null || r.length() == null ? 0 : r.length() - base;
            return base == null || r.length() == null ? "" : more == 0 ? "Dài bằng lúc crawl" : (more > 0 ? "Dài hơn" : "Ngắn hơn") + " lúc crawl " + Math.abs(more) + " byte";
        }
        if (st == 401 || st == 403) {
            return r.strippedAuth() ? "Không đăng nhập thì bị chặn là đúng" : seen ? "Thấy chức năng này khi crawl nhưng lại bị chặn"
                    : mine ? "Không thấy chức năng này khi crawl, bị chặn là đúng"
                    : st == 401 ? "Phiên đăng nhập có thể đã hết hạn" : "Chưa crawl bằng vai trò này nên chưa biết đúng hay sai";
        }
        return st >= 500 ? "Server báo lỗi khi xử lý" : st >= 400 ? st == 404 || st == 410 ? "Không có dữ liệu này, hoặc nó đã bị xóa" : "Server không nhận request này"
                : st >= 300 ? "Có thể bị đưa về trang đăng nhập" : "";
    }

    /** "03_User: Bị chặn 403, 10 B". */
    public static String roleWords(ApiGroup g, RoleResult r) {
        String how;
        if (ResultState.ERROR.equals(r.state())) {
            how = "Không gửi được" + (Text.blank(r.error()) ? "" : ", " + r.error());
        } else if (r.status() == null) {
            how = ResultState.SENDING.equals(r.state()) || ResultState.QUEUED.equals(r.state()) || ResultState.RETRY.equals(r.state()) ? "Đang gửi" : "Chưa gửi";
        } else {
            String said = Text.nz(Audit.badge(g, r)).replace(" · ", ", ");
            how = (said.contains(String.valueOf(r.status())) ? said : (said + " " + r.status()).trim()) + (r.length() == null ? "" : ", " + r.length() + " B");
        }
        return Text.nz(r.roleName()) + ": " + how;
    }

    /** How the roles fared, in words: "Cả 10 gọi được", "5 gọi được, 5 bị chặn", "Chưa gửi". */
    public static String words(ApiGroup g) {
        List<RoleResult> all = g.results();
        if (all.isEmpty()) {
            Integer st = g.origStatus();
            return st == null ? "Chưa có response" : st >= 200 && st < 300 ? "Lúc crawl gọi được" : "Lúc crawl trả " + st;
        }
        int ok = 0, blocked = 0, bad = 0, moved = 0, other = 0, waits = 0;
        for (RoleResult r : all) {
            Integer st = r.status();
            if (ResultState.ERROR.equals(r.state()) || st != null && st >= 500) {
                bad++;
            } else if (st == null) {
                waits += ResultState.SENDING.equals(r.state()) || ResultState.QUEUED.equals(r.state()) || ResultState.RETRY.equals(r.state()) ? 1 : 0;
            } else if (st >= 200 && st < 300) {
                ok++;
            } else if (st == 401 || st == 403) {
                blocked++;
            } else if (st >= 300 && st < 400) {
                moved++;
            } else {
                other++;
            }
        }
        int done = ok + blocked + bad + moved + other;
        if (done == 0) {
            return waits > 0 ? "Đang gửi" : "Chưa gửi";
        }
        int[] n = {ok, blocked, bad, other, moved};
        String[] says = {"gọi được", "bị chặn", "lỗi", "trả mã 4xx", "chuyển hướng"};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.length; i++) {
            if (n[i] == done) {
                return (done == all.size() ? done == 1 ? "" : "Cả " : "") + done + " " + says[i] + (done == all.size() ? "" : ", " + (all.size() - done) + (waits > 0 ? " đang gửi" : " chưa gửi"));
            }
            if (n[i] > 0) {
                sb.append(sb.isEmpty() ? "" : ", ").append(n[i]).append(' ').append(says[i]);
            }
        }
        return sb.toString();
    }
}
