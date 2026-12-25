package themythofcrawl.project;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
            case OVERVIEW, QA_DETAIL, BLANK, R_OVER, CONTENTS -> List.of();
            default -> HERE.get(t);
        };
    }

    // ------------------------------------------------------------------ V_16.20: sheets of what is open on this computer
    /** One column for each role, {@link #ROLE_PREFIX} and its name. */
    public static final String BY_ROLE = "BY_ROLE", ROLE_PREFIX = "ROLE:";
    /** What only the table of the page "Danh sách API" has beside {@link #ALL}. */
    private static final List<String> OF_PAGE = List.of("F_PLACE", "STATE_FILE", "MET", "APIS_HERE");
    private static final Map<SheetDef.Type, List<String>> HERE = here();

    private static Map<SheetDef.Type, List<String>> here() {
        Map<SheetDef.Type, List<String>> m = new java.util.EnumMap<>(SheetDef.Type.class);
        for (String line : """
                BUGS: API_NO METHOD HOST PATH BR KIND OWASP SEVERITY STATE ROLE_OF NOTE BY AT
                ACCESS: CASE KIND API_NO METHOD HOST PATH BR ATTACKER SEEN_BY HTTP ALIKE PROOF STATE TESTER
                MATRIX: API_NO METHOD HOST PATH BR SEEN_BY BY_ROLE
                ROLE: STT API_NO METHOD PATH PLACE ROLE STATE CODE LEN DELTA MS JUDGED
                COVERAGE: F_STT F_METHOD F_PATH F_PLACE STATE FOUND_N API_NO REAL_PATH PLACE JUDGED COPY COPIED HINT MEETS MET_AT
                HITS: N_FILE M_FILE P_FILE NTH TIME RESULT API_NO METHOD REAL_PATH HOST STOOD FILED SOURCE NOTE
                OUTSIDE: STT API_NO METHOD PATH PLACE HOST CODE0 COPY
                APIS: STT METHOD PATH PLACE HOST URL CODE0 JUDGED SENT_N SOURCE TIME FILE_NO COPY COPIED
                PLACES: METHOD PATH HOST HELD API_NOW STATE DELETED_N SEEN_N SKIPPED LAST_AT LAST_IN MOVED_N
                PLACE_LOG: NO TIME DID API METHOD PATH FROM TO NOTE
                INVENTORY: NO STATE METHOD HOST PATH TEMPLATE RESOURCE BR HTTP VARIANTS LABELS FOUND_BY NOTE
                CRUD: RESOURCE N_API N_GET N_POST N_PUT N_PATCH N_DELETE NOT_SEEN
                PEOPLE: PERSON WEB_ACCOUNTS N_TESTED N_DONE N_DENIED N_ERROR N_HAND N_ASKED
                R_LIST: NO METHOD HOST PATH CODE PUSHED_BY SRV_NAME STATE VULN SENDS IN_JC TIME LINK SRV_ID
                R_PEOPLE: PUSHED_BY N_API N_2XX N_4XX N_VULN N_UNNAMED
                R_BRANCH: SRV_BRANCH N_BRANCH METHOD PATH CODE PUSHED_BY
                R_FILE: STT METHOD P_EXCEL ON_SRV PUSHED_BY SRV_ROWS POSITION
                R_MISSING: API METHOD HOST PATH JC_BRANCH
                R_ONLY: METHOD HOST PATH CODE PUSHED_BY SRV_NAME
                R_DIFF: API METHOD PATH DIFFERS SRV_N
                R_VULN: METHOD PATH CODE PUSHED_BY SET_BY POSITION
                R_UNNAMED: METHOD PATH PUSHED_BY SUGGEST
                R_HISTORY: AT WHO_DID METHOD PATH FIELD OLD NEW
                R_CHANGES: CHANGE METHOD PATH WHO_DID AT BEFORE AFTER
                COMPARE: GROUP METHOD HOST PATH IN_HISTORY LAST_AT LAST_CODE IN_EXT ON_SRV TO_BRANCH SRV_NAME PUSHED_BY FILE_NO REMARKS
                PUSH: PICKED NO STT METHOD HOST PATH CODE LEN SENT_AT SOURCE ON_SRV NOTE
                DAY: WHAT MANY
                DAY_NEW: AT ACCOUNT STT METHOD PATH BR CODE BY
                DAY_RESULTS: AT ACCOUNT STT METHOD PATH BEFORE AFTER BY
                DAY_ASKS: AT ACCOUNT KIND STT METHOD PATH QUESTION ANSWER BY
                DAY_TODO: WHAT MANY
                NEWS: SHEET CHANGE ROW_OF COLUMN BEFORE AFTER
                """.strip().split("\n")) {
            String[] x = line.split(": ");
            m.put(SheetDef.Type.valueOf(x[0]), List.of(x[1].split(" ")));
        }
        List<String> l = new ArrayList<>(ALL);
        l.addAll(OF_PAGE);
        m.put(SheetDef.Type.LISTED, List.copyOf(l));
        return m;
    }

    /** Several columns stand in the file for this one of the design: one for each account, each role, each picture. */
    public static boolean covers(String col, String inFile) {
        return inFile.equals(col) || col.equals(ACCOUNTS) && inFile.startsWith(ACC_PREFIX) || col.equals(BY_ROLE) && inFile.startsWith(ROLE_PREFIX) || col.equals(Q_IMAGES) && inFile.startsWith(Q_IMG);
    }

    /** Of the sheets of what is open here: a client may see these without a word of the user. */
    private static final Set<String> HARMLESS = Set.of("API_NO", "BR", "KIND", "OWASP", "SEVERITY", "CASE", "HTTP", "PROOF", "F_STT", "F_METHOD", "F_PATH", "F_PLACE", "STATE", "PLACE", "REAL_PATH",
            "SHEET", "CHANGE", "ROW_OF", "COLUMN", "BEFORE", "AFTER");
    private static final Set<String> OF_TEAM = teamOnly();

    private static Set<String> teamOnly() {
        Set<String> s = new java.util.HashSet<>();
        HERE.values().forEach(s::addAll);
        s.removeAll(ALL);
        s.removeAll(HARMLESS);
        return Set.copyOf(s);
    }

    /** V_16.18: what JCrawl itself says there, or somebody wrote twice, is another text in a file of the other language. */
    private static final Set<String> SPOKEN = Set.of(Q_QUESTION, Q_KIND, Q_ACCOUNT, Q_SEVERITY, Q_ASKTO, Q_DUE, Q_STATUS, Q_ANSWERED_AT, Q_STATE, Q_THREAD, Q_AT, VERDICT, REACHED, BAC, QA, INFO, SOURCE,
            BUGS, ROLES, TESTED_AT,
            "JUDGED", "COPIED", "STATE", "RESULT", "KIND", "SEVERITY", "PROOF", "BY_ROLE", "DID", "VULN", "IN_JC", "SRV_BRANCH", "ON_SRV", "CHANGE", "BEFORE", "AFTER", "GROUP", "IN_EXT", "PICKED", "WHAT", "REMARKS", "PUSHED_BY", "STATE_FILE");
    /** Words of JCrawl stand among names somebody typed: only those marked as {@link themythofcrawl.export.Given.Say} are put into the language of the file. */
    private static final Set<String> MIXED = Set.of("SRV_BRANCH", "ON_SRV", "BEFORE", "AFTER", "IN_EXT", "REMARKS", "PUSHED_BY", "STATE_FILE", QA, BAC, INFO, BUGS, ROLES);

    /** V_16.20: times and running numbers. They change by themselves, so a new one is no news. */
    private static final Set<String> PASSING = Set.of(TESTED_AT, FOUND, Q_NO, Q_AT, L_AT, "NO", "TIME", "MET", "MET_AT", "LAST_AT", "SENT_AT", "SEEN_N", "SENT_N", "FOUND_N", "SENDS", "MS", "LEN", "DELTA", "COPIED", "NTH");

    public static boolean passing(String id) {
        return PASSING.contains(id);
    }

    public static boolean spoken(String id) {
        return SPOKEN.contains(id) || id.startsWith(ROLE_PREFIX);
    }

    public static boolean mixed(String id) {
        return MIXED.contains(id);
    }

    public static boolean internal(String id) {
        return INTERNAL.contains(id) || OF_TEAM.contains(id);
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
