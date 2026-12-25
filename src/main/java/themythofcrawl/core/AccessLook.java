package themythofcrawl.core;

import java.util.List;
import java.util.Map;

import themythofcrawl.core.AccessMatrix.Cell;
import themythofcrawl.core.AccessMatrix.Verdict;
import themythofcrawl.model.ApiGroup;

/**
 * V_16.21: what the matrix page says about a cell, in words everybody reads the same way. The words of {@link Verdict} stay as they are:
 * they stand in exported files.
 */
public final class AccessLook {
    /** The APIs the page can be narrowed to. */
    public enum Part {
        LOOK("Cần xem", "API có vai trò không nên gọi được mà vẫn gọi được"),
        UNSENT("Chưa gửi", "API còn vai trò chưa gửi, nên chưa biết vai trò đó gọi được không");

        public final String label;
        public final String about;

        Part(String label, String about) {
            this.label = label;
            this.about = about;
        }

        public boolean is(AccessMatrix.Row r) {
            return this == LOOK ? r.hasFinding() : r.cells().values().stream().anyMatch(c -> c.verdict() == Verdict.NOT_SENT);
        }
    }

    private AccessLook() {
    }

    /** What stands in the cell; null = the API is not sent as this role. */
    public static String word(Cell c) {
        if (c == null) {
            return "Đang tắt";
        }
        return switch (c.verdict()) {
            case SEEN_OK -> "Đúng";
            case DENIED_OK -> "Bị chặn";
            case BAC -> "Cần xem";
            case VIOLATION -> "Vi phạm";
            case DIFF -> "Khác";
            case SEEN_DENIED -> "Mất quyền";
            case UNKNOWN_OK -> "Chưa rõ";
            case STALE_ID -> "ID đã dùng";
            case ERROR -> "Lỗi";
            case NOT_SENT -> "Chưa gửi";
        };
    }

    /** The word and the status: "Bị chặn 403". */
    public static String said(Cell c) {
        return word(c) + (c == null || c.status() == null || c.verdict() == Verdict.NOT_SENT ? "" : " " + c.status());
    }

    /** What is worth looking at first stands first. */
    public static int rank(Cell c) {
        return c == null ? 10 : switch (c.verdict()) {
            case VIOLATION -> 0;
            case BAC -> 1;
            case SEEN_DENIED -> 2;
            case DIFF -> 3;
            case UNKNOWN_OK -> 4;
            case ERROR -> 5;
            case STALE_ID -> 6;
            case SEEN_OK -> 7;
            case DENIED_OK -> 8;
            case NOT_SENT -> 9;
        };
    }

    /** One or two sentences: why the cell says that, and what to do about it. {@code ruled}: the branch has a rule of its own. */
    public static String why(Cell c, boolean ruled) {
        if (c == null) {
            return "Vai trò này đang tắt ở API này, nên không gửi.";
        }
        String like = c.similarity() < 0 ? "" : ", nội dung giống lúc crawl " + Math.round(c.similarity() * 100) + "%";
        return switch (c.verdict()) {
            case SEEN_OK -> ruled ? "Quyền mong đợi cho vai trò này dùng, và gọi được." : "Vai trò này thấy chức năng khi crawl, và gọi được.";
            case DENIED_OK -> ruled ? "Quyền mong đợi không cho vai trò này dùng, và server chặn." : "Vai trò này không thấy chức năng khi crawl, và server chặn.";
            case BAC -> "Vai trò này không thấy chức năng khi crawl nhưng vẫn gọi được" + like + ". Nghi lỗi phân quyền.";
            case VIOLATION -> "Quyền mong đợi không cho vai trò này dùng nhưng vẫn gọi được" + like + ". Nghi lỗi phân quyền.";
            case DIFF -> "Gọi được nhưng nội dung khác lúc crawl: có thể là trang báo lỗi, trang đăng nhập hoặc dữ liệu riêng. Mở hai bản cạnh nhau để xem.";
            case SEEN_DENIED -> (ruled ? "Quyền mong đợi cho vai trò này dùng" : "Vai trò này thấy chức năng khi crawl") + " nhưng lại bị chặn. Xem phiên đăng nhập còn hạn không.";
            case UNKNOWN_OK -> "Gọi được, nhưng chưa crawl bằng vai trò này nên chưa biết giao diện có cho dùng không. Crawl bằng vai trò này, hoặc đặt quyền mong đợi cho nhánh.";
            case STALE_ID -> "Chưa kết luận được: dữ liệu mang ID này đã bị lần gửi trước xóa. Gửi lại với ID khác.";
            case ERROR -> c.status() == null ? "Không kết nối được tới site." : "Server báo lỗi khi xử lý.";
            case NOT_SENT -> "Chưa gửi request của vai trò này, nên chưa biết gọi được không.";
        };
    }

    /** "Thấy khi crawl bằng: 01_Admin, 02_NV." */
    public static String seen(ApiGroup g) {
        return g.seenBy().isEmpty() ? "Chưa vai trò nào thấy khi crawl." : "Thấy khi crawl bằng: " + String.join(", ", g.seenBy()) + ".";
    }

    /** "26 API, 6 vai trò, 2 ô cần xem, 4 API chưa gửi đủ." */
    public static String total(AccessMatrix m) {
        long unsent = m.rows().stream().filter(Part.UNSENT::is).count();
        StringBuilder sb = new StringBuilder(m.rows().size() + " API, " + m.roles().size() + " vai trò, ");
        sb.append(m.findings().isEmpty() ? "không ô nào cần xem" : m.findings().size() + " ô cần xem");
        sb.append(unsent == 0 ? "" : ", " + unsent + " API chưa gửi đủ").append('.');
        return sb.append(m.crawledRoles().isEmpty() && !m.rows().isEmpty() ? " Chưa biết vai trò nào thấy API nào, vì chưa crawl bằng vai trò nào." : "").toString();
    }

    /** What goes with a bug that is marked from a cell. */
    public static String evidence(ApiGroup g, Cell c) {
        return c == null || c.status() == null ? "" : "Vai trò " + c.role() + " gọi " + g.method() + " " + g.path() + " được HTTP " + c.status()
                + (c.similarity() >= 0 ? ", giống bản gốc " + Math.round(c.similarity() * 100) + "%" : "")
                + "; thấy trong UI bởi: " + (g.seenBy().isEmpty() ? "(chưa ai)" : String.join(", ", g.seenBy()));
    }

    /** Rows of the picked APIs as they stand on the page, to paste into a sheet. */
    public static String table(List<String> roles, List<AccessMatrix.Row> rows) {
        StringBuilder sb = new StringBuilder("API\tMethod\tĐường dẫn\tNhánh");
        roles.forEach(r -> sb.append('\t').append(r));
        for (AccessMatrix.Row r : rows) {
            ApiGroup g = r.group();
            sb.append('\n').append(g.gid()).append('\t').append(g.method()).append('\t').append(g.path()).append('\t').append(g.branch());
            Map<String, Cell> cells = r.cells();
            roles.forEach(k -> sb.append('\t').append(said(cells.get(k))));
        }
        return sb.toString();
    }
}
