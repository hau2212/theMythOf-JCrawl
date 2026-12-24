package themythofcrawl.project;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Columns a project sheet can show, in any order the user picks ("Cột..."). {@link #ACCOUNTS} expands to one
 * column per account (A · admin, B · staff...), or a single account with "ACC:B". {@link #KEY} (Mã) is always
 * written first and hidden in Excel: it lets JCrawl match rows when a sheet comes back (client answers, sorting).
 */
public final class Columns {
    public static final String KEY = "KEY";
    public static final String STT = "STT";
    /** V_16.16: the order it was found in, also for a row whose STT comes from the Excel list. */
    public static final String FOUND = "FOUND";
    public static final String PATH = "PATH";
    public static final String METHOD = "METHOD";
    public static final String BRANCH = "BRANCH";
    public static final String HOST = "HOST";
    public static final String ACCOUNTS = "ACCOUNTS";
    public static final String REACHED = "REACHED";
    public static final String BAC = "BAC";
    public static final String QA = "QA";
    public static final String INFO = "INFO";
    public static final String NOTE = "NOTE";
    public static final String TESTER = "TESTER";
    public static final String TESTED_AT = "TESTED_AT";
    public static final String SOURCE = "SOURCE";
    public static final String BUGS = "BUGS";
    public static final String TAGS = "TAGS";
    public static final String ROLES = "ROLES";
    /** V_16.17: what the API does, typed by the user. */
    public static final String FN = "FN";
    /** V_16.17: the person it was given to. */
    public static final String WHO = "WHO";
    public static final String ACC_PREFIX = "ACC:";

    public static final List<String> ALL = List.of(STT, PATH, METHOD, BRANCH, HOST, ACCOUNTS, REACHED, BAC, BUGS, TAGS, ROLES, QA, INFO,
            NOTE, TESTER, TESTED_AT, SOURCE, FOUND, FN, WHO);

    // V_16.18: a question on a line of its own; STT, METHOD and PATH are those of the API it is about
    public static final String Q_NO = "Q_NO", Q_CODE = "Q_CODE", Q_KIND = "Q_KIND", Q_ACCOUNT = "Q_ACCOUNT", Q_BRANCH = "Q_BRANCH", Q_API = "Q_API", Q_QUESTION = "Q_QUESTION",
            Q_SEVERITY = "Q_SEVERITY", Q_ASKTO = "Q_ASKTO", Q_DUE = "Q_DUE", Q_STATUS = "Q_STATUS", Q_ANSWER = "Q_ANSWER", Q_ANSWERED_BY = "Q_ANSWERED_BY",
            Q_ANSWERED_AT = "Q_ANSWERED_AT", Q_STATE = "Q_STATE", Q_THREAD = "Q_THREAD", Q_BY = "Q_BY", Q_AT = "Q_AT", Q_OTHERS = "Q_OTHERS";
    /** All pictures of a question: one link to the sheet with them, or {@link #Q_IMG} + 1, 2... when each has its own column. */
    public static final String Q_IMAGES = "Q_IMAGES", Q_IMG = "Q_IMG:";
    public static final String VERDICT = "VERDICT";
    public static final String L_AT = "L_AT", L_BY = "L_BY", L_KIND = "L_KIND", L_ID = "L_ID", L_TEXT = "L_TEXT";
    /** A column somebody added to one file. */
    public static final String OWN = "X:";

    private static final List<String> QUESTIONS = List.of(Q_NO, Q_CODE, Q_KIND, Q_ACCOUNT, STT, METHOD, PATH, Q_API, Q_BRANCH, Q_QUESTION, Q_SEVERITY, Q_ASKTO, Q_DUE, Q_STATUS,
            Q_IMAGES, Q_ANSWER, Q_STATE, Q_ANSWERED_BY, Q_ANSWERED_AT, Q_THREAD, Q_BY, Q_AT, Q_OTHERS);
    /** What the client has no business with. A file for the client has it only when that is confirmed on its own. */
    private static final Set<String> INTERNAL = Set.of(FOUND, REACHED, BAC, INFO, TAGS, ROLES, TESTER, TESTED_AT, SOURCE, WHO, Q_KIND, Q_ACCOUNT, Q_SEVERITY, Q_ASKTO, Q_STATUS,
            Q_THREAD, Q_BY, Q_AT, Q_OTHERS);

    /** V_16.18: every column a sheet of this kind can have, empty = it is not a table. */
    public static List<String> of(SheetDef.Type t) {
        return switch (t) {
            case SUMMARY, ACCOUNT, DIFF, ONLY, FILTER -> ALL;
            case QA, INFO -> QUESTIONS;
            case BAC -> List.of(STT, METHOD, PATH, BRANCH, ACCOUNTS, VERDICT);
            case LOG -> List.of(L_AT, L_BY, L_KIND, L_ID, L_TEXT);
            case OVERVIEW, QA_DETAIL, BLANK -> List.of();
        };
    }

    public static boolean internal(String id) {
        return INTERNAL.contains(id);
    }

    private Columns() {
    }

    public static String defaultHeader(String id) {
        if (id.startsWith(ACC_PREFIX)) {
            return id.substring(ACC_PREFIX.length());
        }
        return switch (id) {
            case KEY -> "Mã";
            case STT -> "STT";
            case FOUND -> "Số tìm thấy";
            case PATH -> "Path";
            case METHOD -> "Method";
            case BRANCH -> "Nhánh / Chức năng";
            case HOST -> "Host";
            case ACCOUNTS -> "Các tài khoản";
            case REACHED -> "Số tài khoản gọi được";
            case BAC -> "Kết luận phân quyền";
            case QA -> "Q&A";
            case INFO -> "Info";
            case NOTE -> "Ghi chú";
            case TESTER -> "Người test";
            case TESTED_AT -> "Ngày test";
            case SOURCE -> "Nguồn";
            case BUGS -> "Lỗi đã đánh dấu";
            case TAGS -> "Tag";
            case ROLES -> "Kết quả theo vai trò";
            case FN -> "Tên chức năng";
            case WHO -> "Người được giao";
            default -> id;
        };
    }

    public static String explain(String id) {
        return switch (id) {
            case ACCOUNTS -> "Mỗi tài khoản 1 cột: Done (A), Denied (B), Missing (C)...";
            case REACHED -> "Bao nhiêu tài khoản gọi được (2xx), ví dụ 2/3";
            case BAC -> "Tài khoản thấp gọi được thứ tài khoản cao bị chặn: cần xem";
            case SOURCE -> "File chuẩn / Từ crawl A / Ngoài danh sách / Chỉ B có";
            case STT -> "Số của danh sách chuẩn; API ngoài danh sách là +1, +2; chưa có danh sách thì là thứ tự tìm thấy";
            case FOUND -> "Thứ tự tìm thấy, có cho cả API trong danh sách chuẩn";
            case TESTER -> "Người cập nhật trạng thái gần nhất";
            case BUGS -> "Lỗi đã đánh dấu ở tab Lỗi (đang mở), theo tài khoản";
            case FN -> "API này làm gì, bạn tự gõ";
            case WHO -> "Người bạn đã giao API này";
            case ROLES -> "Gửi lại theo vai trò: status của từng vai trò, ví dụ 01_Admin 200 · 02_User 403";
            default -> "";
        };
    }

    public static ProjectConfig.Profile profile(String name, String... ids) {
        List<ProjectConfig.Col> cols = new ArrayList<>();
        for (String id : ids) {
            cols.add(new ProjectConfig.Col(id, "", true));
        }
        for (String id : ALL) {
            if (cols.stream().noneMatch(c -> c.id().equals(id))) {
                cols.add(new ProjectConfig.Col(id, "", false));
            }
        }
        return new ProjectConfig.Profile(name, cols);
    }

    public static List<ProjectConfig.Profile> presets() {
        return List.of(
                profile("Nội bộ", STT, METHOD, PATH, BRANCH, ACCOUNTS, REACHED, BAC, BUGS, QA, INFO, NOTE, TESTER, TESTED_AT, SOURCE),
                profile("Nộp khách hàng", STT, PATH, METHOD, BRANCH, ACCOUNTS, QA, NOTE),
                profile("Q&A", STT, PATH, METHOD, QA, ACCOUNTS));
    }

    public static String header(ProjectConfig.Col c) {
        return c.header() == null || c.header().isBlank() ? defaultHeader(c.id()) : c.header();
    }
}
