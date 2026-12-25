package themythofcrawl.ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import themythofcrawl.core.Audit;
import themythofcrawl.core.CopyFormat;
import themythofcrawl.core.Text;
import themythofcrawl.excel.HitLog;
import themythofcrawl.excel.NearMissIndex;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.place.Decisions;
import themythofcrawl.place.PlacementBook;

/** The files of the open account, of the findings and of the access as V_16.19 made them, to the letter. Never changed. */
final class FilesAsTheyWere {
    public static final List<String> API_HEADER = List.of("STT", "Method", "Path", "Vị trí tìm thấy", "Host", "URL đầy đủ",
            "Status gốc", "Đánh giá", "Đã gửi", "Nguồn", "Thời gian", "STT trong file Excel", "Path để chép", "Đã chép");
    static final int[] API_WIDTHS = {6, 9, 48, 44, 26, 70, 11, 40, 9, 9, 10, 12, 50, 9};
    public static final List<String> ROLE_HEADER = List.of("STT", "API #", "Method", "Path", "Vị trí tìm thấy", "Role",
            "Trạng thái", "Status", "Body Len", "Lệch so với gốc", "Thời gian (ms)", "Đánh giá");
    static final int[] ROLE_WIDTHS = {6, 7, 9, 44, 40, 22, 12, 8, 10, 14, 14, 40};
    public static final List<String> COVERAGE_EXTRA = List.of("Trạng thái", "Số lần bắt", "API #", "Path thực tế",
            "Vị trí tìm thấy", "Đánh giá", "Path để chép", "Đã chép", "Gợi ý gần đúng (dòng chưa bắt)", "Lượt gặp",
            "Các vị trí đã gặp");
    static final int[] COVERAGE_WIDTHS = {6, 12, 48, 44, 12, 11, 10, 48, 44, 40, 50, 9, 60, 26, 60};
    public static final List<String> HITS_HEADER = List.of("STT (file)", "Method (file)", "Path (trong file)", "Lần",
            "Thời gian", "Kết quả", "API #", "Method", "Path thực tế", "Host", "Vị trí đang đứng", "Lưu vào nhánh",
            "Nguồn", "Ghi chú");
    static final int[] HITS_WIDTHS = {8, 10, 44, 6, 17, 16, 8, 9, 48, 24, 44, 44, 9, 30};
    public static final List<String> OUTSIDE_HEADER = List.of("STT", "API #", "Method", "Path", "Vị trí tìm thấy", "Host",
            "Status gốc", "Path để chép");
    static final int[] OUTSIDE_WIDTHS = {6, 8, 9, 48, 44, 26, 11, 50};

    private FilesAsTheyWere() {
    }

    private static List<ApiGroup> byGid(Collection<ApiGroup> groups) {
        List<ApiGroup> out = new ArrayList<>(groups);
        out.sort(Comparator.comparingInt(ApiGroup::gid));
        return out;
    }

    /** Excel row -> APIs captured for it (in API order). */
    public static Map<TargetEntry, List<ApiGroup>> coverage(TargetList targets, Collection<ApiGroup> groups) {
        Map<TargetEntry, List<ApiGroup>> found = new IdentityHashMap<>();
        for (ApiGroup g : byGid(groups)) {
            if (g.target() != null) {
                found.computeIfAbsent(g.target(), k -> new ArrayList<>()).add(g);
            }
        }
        Map<TargetEntry, List<ApiGroup>> out = new LinkedHashMap<>();
        if (targets != null) {
            for (TargetEntry e : targets.entries()) {
                out.put(e, found.getOrDefault(e, List.of()));
            }
        }
        return out;
    }

    public static List<List<Object>> apiRows(Collection<ApiGroup> groups, Function<ApiGroup, String> label, Function<ApiGroup, String> number) {
        List<List<Object>> rows = new ArrayList<>();
        for (ApiGroup g : byGid(groups)) {
            long done = g.results().stream().filter(r -> ResultState.finished(r.state())).count();
            rows.add(Arrays.asList(number(number, g), g.method(), Text.stripQuery(g.path()), g.branch(), g.host(), g.url(),
                    g.origStatus(), Audit.summary(g), done + "/" + g.results().size(), g.source(), g.created(),
                    g.target() != null ? g.target().stt() : null, label != null ? label.apply(g) : null,
                    g.copiedLabel() != null ? "Có" : null));
        }
        return rows;
    }

    /** The number of an API as on the screens, a real number in the file where it is one. */
    private static Object number(Function<ApiGroup, String> number, ApiGroup g) {
        String s = Text.nz(number.apply(g));
        return s.matches("\\d{1,9}") ? (Object) Integer.valueOf(s) : s;
    }

    public static List<List<Object>> roleRows(Collection<ApiGroup> groups) {
        List<List<Object>> rows = new ArrayList<>();
        for (ApiGroup g : byGid(groups)) {
            for (RoleResult r : g.results()) {
                Integer delta = r.length() != null && g.baseLength() != null ? r.length() - g.baseLength() : null;
                rows.add(Arrays.asList(rows.size() + 1, g.gid(), g.method(), Text.stripQuery(g.path()), g.branch(),
                        r.roleName(), r.state(), r.status(), r.length(), delta, r.elapsedMs(), Audit.badge(g, r)));
            }
        }
        return rows;
    }

    /**
     * Rows mirroring the user's file + what was found for each row. POSITION keeps what the user wrote;
     * when empty it is filled with where the API was found, as 'STT. path' when positionAsCopy is on.
     */
    public static List<List<Object>> coverageRows(TargetList targets, Collection<ApiGroup> groups, String copyFormat,
                                                  boolean positionAsCopy, HitLog hits) {
        List<List<Object>> out = new ArrayList<>();
        NearMissIndex near = new NearMissIndex(groups);
        for (Map.Entry<TargetEntry, List<ApiGroup>> en : coverage(targets, groups).entrySet()) {
            TargetEntry e = en.getKey();
            List<ApiGroup> found = en.getValue();
            ApiGroup first = found.isEmpty() ? null : found.get(0);
            List<String> positions = new ArrayList<>();
            for (ApiGroup g : found) {
                if (!positions.contains(g.branch())) {
                    positions.add(g.branch());
                }
            }
            String copyLine = positions.isEmpty() ? null : CopyFormat.line(copyFormat, e.stt(), positions.get(0));
            String position = !e.position().isEmpty() ? e.position()
                    : positionAsCopy && copyLine != null ? copyLine : (positions.isEmpty() ? null : String.join("; ", positions));
            String hint = null;
            if (found.isEmpty()) {
                NearMissIndex.Suggestion s = near.suggest(e);
                if (s != null) {
                    hint = Text.apiLabel(s.group().gid()) + " " + s.group().endpoint() + " (" + s.note() + ")";
                }
            }
            List<String> labels = new ArrayList<>();
            for (ApiGroup g : found) {
                labels.add(Text.apiLabel(g.gid()));
            }
            out.add(Arrays.asList(e.stt(), e.methodLabel(), e.path(), position, found.isEmpty() ? "Chưa bắt" : "Đã bắt",
                    found.size(), labels.isEmpty() ? null : String.join(", ", labels),
                    first != null ? Text.stripQuery(first.path()) : null,
                    positions.isEmpty() ? null : String.join("; ", positions), first != null ? Audit.summary(first) : null,
                    copyLine, found.stream().anyMatch(g -> g.copiedLabel() != null) ? "Có" : null, hint,
                    hits != null ? hits.cell(e) : null, hits != null ? String.join("; ", hits.positions(e)) : null));
        }
        return out;
    }

    public static List<List<Object>> hitRows(TargetList targets, HitLog hits) {
        List<List<Object>> rows = new ArrayList<>();
        if (targets == null || hits == null) {
            return rows;
        }
        for (TargetEntry e : targets.entries()) {
            for (HitLog.Event ev : hits.events(e)) {
                rows.add(Arrays.asList(e.stt(), e.methodLabel(), e.path(), ev.n(), ev.time(), ev.result().label,
                        ev.gid() != null ? Text.apiLabel(ev.gid()) : null, ev.method(), ev.path(), ev.host(), ev.branch(),
                        ev.filed(), ev.source(), Text.blank(ev.note()) ? null : ev.note()));
            }
        }
        return rows;
    }

    /** Captured APIs that match no row of the Excel file. */
    public static List<List<Object>> outsideRows(Collection<ApiGroup> groups, Function<ApiGroup, String> label, Function<ApiGroup, String> number) {
        List<List<Object>> rows = new ArrayList<>();
        for (ApiGroup g : byGid(groups)) {
            if (g.target() == null) {
                rows.add(Arrays.asList(number(number, g), g.gid(), g.method(), Text.stripQuery(g.path()), g.branch(),
                        g.host(), g.origStatus(), label != null ? label.apply(g) : null));
            }
        }
        return rows;
    }

    public static byte[] workbook(Collection<ApiGroup> groups, TargetList targets, String copyFormat,
                                  boolean positionAsCopy, Function<ApiGroup, String> label, HitLog hits,
                                  PlacementBook places, Function<ApiGroup, String> number) throws IOException {
        return Xlsx.write(sheets(groups, targets, copyFormat, positionAsCopy, label, hits, places, number));
    }

    /** What the workbook holds, read at once; writing it can then be done elsewhere. */
    public static List<Xlsx.OutSheet> sheets(Collection<ApiGroup> groups, TargetList targets, String copyFormat,
                                             boolean positionAsCopy, Function<ApiGroup, String> label, HitLog hits,
                                             PlacementBook places, Function<ApiGroup, String> number) {
        List<Xlsx.OutSheet> sheets = new ArrayList<>();
        if (places != null && places.size() > 0) {
            List<List<Object>> rows = new ArrayList<>();
            for (Decisions.Row<PlacementBook.Record> r : Decisions.placeRows(places, 0, "")) {
                rows.add(r.cells());
            }
            sheets.add(new Xlsx.OutSheet("Vị trí API (giữ chỗ)", Decisions.PLACE_COLS, rows,
                    new int[] {9, 48, 26, 44, 10, 18, 10, 9, 12, 16, 44, 12}));
        }
        if (places != null && !places.log().isEmpty()) {
            List<List<Object>> rows = new ArrayList<>();
            for (Decisions.Row<PlacementBook.Event> r : Decisions.logRows(places, null, "")) {
                rows.add(r.cells());
            }
            sheets.add(new Xlsx.OutSheet("Nhật ký vị trí", Decisions.LOG_COLS, rows, new int[] {6, 16, 28, 9, 9, 48, 40, 40, 50}));
        }
        if (targets != null && targets.size() > 0) {
            List<String> header = new ArrayList<>(targets.headers());
            header.addAll(COVERAGE_EXTRA);
            sheets.add(new Xlsx.OutSheet("Độ phủ", header, coverageRows(targets, groups, copyFormat, positionAsCopy, hits),
                    COVERAGE_WIDTHS));
            if (hits != null) {
                sheets.add(new Xlsx.OutSheet("Nhật ký lượt gặp", HITS_HEADER, hitRows(targets, hits), HITS_WIDTHS));
            }
            sheets.add(new Xlsx.OutSheet("API ngoài danh sách", OUTSIDE_HEADER, outsideRows(groups, label, number), OUTSIDE_WIDTHS));
        }
        sheets.add(new Xlsx.OutSheet("API", API_HEADER, apiRows(groups, label, number), API_WIDTHS));
        sheets.add(new Xlsx.OutSheet("Kết quả Role", ROLE_HEADER, roleRows(groups), ROLE_WIDTHS));
        return sheets;
    }

    static List<Xlsx.OutSheet> bugs(themythofcrawl.app.Engine engine) {
        List<List<Object>> rows = new ArrayList<>();
        for (themythofcrawl.app.Engine.BugRow r : engine.bugRows()) {
            themythofcrawl.model.BugMark b = r.bug();
            rows.add(List.of(r.group().gid(), r.group().method(), r.group().service().hostLabel(), r.group().path(),
                    r.group().branch(), b.type().label, b.type().code, b.severity().label, b.status().label, b.role(),
                    b.note(), b.by(), java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM")
                            .format(java.time.Instant.ofEpochMilli(b.atMs()).atZone(java.time.ZoneId.systemDefault()))));
        }
        return List.of(new Xlsx.OutSheet("Lỗi", List.of("API #", "Method", "Host", "Path",
                "Nhánh", "Loại", "OWASP", "Mức độ", "Trạng thái", "Vai trò", "Ghi chú", "Người", "Lúc"), rows,
                new int[] {8, 8, 22, 44, 30, 20, 26, 14, 14, 16, 50, 10, 18}));
    }

    static List<Xlsx.OutSheet> access(themythofcrawl.core.AccessMatrix m) {
        int[] w = new int[m.matrixHeader().size()];
        for (int i = 0; i < w.length; i++) {
            w[i] = switch (i) {
                case 0, 1 -> 8;
                case 3 -> 44;
                case 4 -> 30;
                case 5 -> 24;
                default -> 22;
            };
        }
        return List.of(new Xlsx.OutSheet("Test case BAC", themythofcrawl.core.AccessMatrix.findingHeader(), m.findingRows(),
                new int[] {22, 18, 8, 8, 22, 44, 30, 18, 24, 8, 10, 60, 12, 14}), new Xlsx.OutSheet("Ma trận vai trò", m.matrixHeader(), m.matrixRows(), w));
    }
}
