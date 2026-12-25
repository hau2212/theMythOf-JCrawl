package themythofcrawl.project;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import javax.imageio.ImageIO;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.Xlsx.CellTone;
import themythofcrawl.excel.Xlsx.Formula;
import themythofcrawl.excel.Xlsx.StyledCell;
import themythofcrawl.export.Labels;
import themythofcrawl.model.QaItem;

/**
 * V_11.4: the project workbook. The same tables become the .xlsx files (personal copy, reports, client rounds) and the
 * team Google Sheet. The first column of every table sheet is the hidden row code ("Mã") so a sheet that comes back
 * (client answers, sorted / filtered) is matched row by row. "Tổng quan" uses COUNTIFS formulas on "Tổng hợp", so
 * numbers follow any hand edit in Excel / Google Sheets (cached values are written too).
 */
public final class ProjectWorkbook {
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    /** Hidden helper columns of Tổng hợp (after Mã): 1 = in the project list, number of accounts that reached it. */
    public static final String IN_LIST = "IN_LIST", REACHED_N = "REACHED_N";

    /**
     * V_16.18: how the file is to look, thought out by the user (see export.ExportSpec). Every table is made with all the columns it can have
     * and goes through {@link #shape} before anything that counts on it is made.
     */
    public interface Design {
        /** Also told of the sheets that are no table. */
        Table shape(SheetDef def, Table t);

        /** The name of the sheet, "" = as the project calls it. */
        String name(SheetDef def);

        /** Pictures of the questions: on a sheet of their own, in the row, or none. */
        Pictures pictures();

        /** Only what the client is to know: results without the names of the testers and the state of the work. */
        boolean plain();

        /** Only to look at: the pictures themselves stay out, everything else is as it will be. */
        default boolean quick() {
            return false;
        }

        /**
         * V_16.20: a sheet of what the project itself does not have, null = there is nothing for it.
         *
         * @param made the sheets that are there already, in no order: the list of a round before the numbers of it
         */
        default Table given(SheetDef def, String name, List<Table> made) {
            return null;
        }

        /** V_16.20: a sheet about the file itself, when all the others are there in their order. */
        default Table about(SheetDef def, String name, List<Table> all) {
            return null;
        }
    }

    public enum Pictures {
        OWN_SHEET, IN_ROW,
        /** Only a link to the picture in the shared folder of the team ({@link Options#imageLink}). */
        LINK,
        NONE
    }

    /**
     * @param imageLink when set (team sheet), image cells become links to the screenshot instead of embedded pictures
     */
    public record Options(List<String> letters, String profile, boolean images, int maxImagePx, boolean forClient,
                          List<Map<String, Object>> log, BiFunction<ProjectData.QaRef, String, byte[]> remoteImage, String title,
                          BiFunction<ProjectData.QaRef, String, String> imageLink, Set<String> only, Labels labels, Design design) {
        public Options {
            only = only == null ? Set.of() : Set.copyOf(only);
            labels = labels == null ? Labels.VI : labels;
        }

        public Options(List<String> letters, String profile, boolean images, int maxImagePx, boolean forClient, List<Map<String, Object>> log,
                       BiFunction<ProjectData.QaRef, String, byte[]> remoteImage, String title, BiFunction<ProjectData.QaRef, String, String> imageLink, Set<String> only) {
            this(letters, profile, images, maxImagePx, forClient, log, remoteImage, title, imageLink, only, null, null);
        }

        /** V_16.18 */
        public Options as(Labels l, Design d) {
            return new Options(letters, profile, images, maxImagePx, forClient, log, remoteImage, title, imageLink, only, l, d);
        }

        boolean plain() {
            return design != null && design.plain();
        }

        public Options(List<String> letters, String profile, boolean images, int maxImagePx, boolean forClient, List<Map<String, Object>> log,
                       BiFunction<ProjectData.QaRef, String, byte[]> remoteImage, String title, BiFunction<ProjectData.QaRef, String, String> imageLink) {
            this(letters, profile, images, maxImagePx, forClient, log, remoteImage, title, imageLink, Set.of());
        }

        public Options(List<String> letters, String profile, boolean images, int maxImagePx, boolean forClient,
                       List<Map<String, Object>> log, BiFunction<ProjectData.QaRef, String, byte[]> remoteImage, String title) {
            this(letters, profile, images, maxImagePx, forClient, log, remoteImage, title, null);
        }

        public static Options internal(ProjectData d) {
            return new Options(d.letters(), "Nội bộ", true, 320, false, List.of(), null, d.config().name);
        }

        public Options withLog(List<Map<String, Object>> l) {
            return new Options(letters, profile, images, maxImagePx, forClient, l, remoteImage, title, imageLink, only, labels, design);
        }

        public Options withRemote(BiFunction<ProjectData.QaRef, String, byte[]> r) {
            return new Options(letters, profile, images, maxImagePx, forClient, log, r, title, imageLink, only, labels, design);
        }

        /** V_16.17: only these questions (their ids), none = all of them. */
        public Options only(Collection<String> qa) {
            return new Options(letters, profile, images, maxImagePx, forClient, log, remoteImage, title, imageLink, new LinkedHashSet<>(qa), labels, design);
        }

        public Options forSheet(BiFunction<ProjectData.QaRef, String, String> link) {
            return new Options(letters, profile, false, maxImagePx, forClient, log, remoteImage, title, link, only, labels, design);
        }
    }

    /**
     * One sheet, ready for Excel or the team sheet. {@code editable} = column index -> what an edit means.
     *
     * @param cols   V_16.18: what each column is (see {@link Columns}), as many as there are headings; empty = blocks, not a table
     * @param locked only the cells meant for the client can be typed into
     */
    public record Table(String name, SheetDef.Type type, List<String> header, List<List<Object>> rows, int[] widths,
                        Set<Integer> hidden, List<Xlsx.Picture> pictures, Xlsx.Chart chart, boolean headerRow,
                        Map<Integer, Integer> heights, Map<Integer, String> editable, List<String> cols, boolean locked, List<Xlsx.Choice> choices, int frozen) {
        public Table(String name, SheetDef.Type type, List<String> header, List<List<Object>> rows, int[] widths, Set<Integer> hidden, List<Xlsx.Picture> pictures,
                     Xlsx.Chart chart, boolean headerRow, Map<Integer, Integer> heights, Map<Integer, String> editable, List<String> cols, boolean locked, List<Xlsx.Choice> choices) {
            this(name, type, header, rows, widths, hidden, pictures, chart, headerRow, heights, editable, cols, locked, choices, 0);
        }

        public Table(String name, SheetDef.Type type, List<String> header, List<List<Object>> rows, int[] widths, Set<Integer> hidden, List<Xlsx.Picture> pictures,
                     Xlsx.Chart chart, boolean headerRow, Map<Integer, Integer> heights, Map<Integer, String> editable, List<String> cols) {
            this(name, type, header, rows, widths, hidden, pictures, chart, headerRow, heights, editable, cols, false, List.of());
        }

        public Xlsx.OutSheet out() {
            return new Xlsx.OutSheet(name, header, rows, widths, new Xlsx.Layout(headerRow, hidden, heights, chart, locked, choices, frozen));
        }

        /** The code of the API or the question a row is about, "" = it is none. */
        public String key(int row) {
            return cols.isEmpty() || rows.get(row).isEmpty() ? "" : String.valueOf(rows.get(row).get(0));
        }
    }

    private ProjectWorkbook() {
    }

    public static byte[] xlsx(List<Table> tables) throws IOException {
        List<Xlsx.OutSheet> out = new ArrayList<>();
        List<List<Xlsx.Picture>> pics = new ArrayList<>();
        for (Table t : tables) {
            out.add(t.out());
            pics.add(t.pictures());
        }
        return Xlsx.write(out, pics);
    }

    public static byte[] xlsx(ProjectData d, List<SheetDef> defs, Options o) throws IOException {
        return xlsx(tables(d, defs, o));
    }

    // ------------------------------------------------------------------ tables
    public static List<Table> tables(ProjectData d, List<SheetDef> defs, Options o) {
        List<String> letters = o.letters() == null || o.letters().isEmpty() ? d.letters()
                : d.letters().stream().filter(l -> o.letters().contains(l)).toList();
        ProjectConfig.Profile prof = d.config().profile(o.profile());
        List<Table> out = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>();
        Table summary = null;
        Table asked = null;
        Album album = null;
        List<SheetDef> enabled = defs.stream().filter(SheetDef::enabled).toList();
        // Tổng hợp first (Tổng quan refers to it), then put everything back in the user's order
        Map<SheetDef, List<Table>> built = new LinkedHashMap<>();
        for (SheetDef def : enabled) {
            if (def.type() == SheetDef.Type.SUMMARY && summary == null) {
                summary = shaped(o, def, summary(d, letters, profileFor(d, def, prof, o), unique(names, name(def, o)), o));
                built.put(def, List.of(summary));
            }
        }
        List<SheetDef> about = new ArrayList<>(), now = new ArrayList<>(enabled);
        now.sort(java.util.Comparator.comparingInt(def -> def.type() == SheetDef.Type.R_LIST ? 0 : 1));       // the numbers of a round point into it
        for (SheetDef def : now) {
            if (built.containsKey(def)) {
                continue;
            }
            if (o.forClient() && def.type().teamOnly()) {
                continue;
            }
            ProjectConfig.Profile p = profileFor(d, def, prof, o);
            String called = name(def, o);
            List<Table> ts = new ArrayList<>();
            switch (def.type()) {
                case OVERVIEW -> ts.add(shaped(o, def, overview(d, letters, summary, unique(names, called), o)));
                case ACCOUNT -> {
                    for (String l : letters) {
                        if (def.account().isEmpty() || def.account().equals("*") || def.account().equalsIgnoreCase(l)) {
                            String nm = def.account().equals("*") || def.account().isEmpty() ? d.config().accountDisplay(l) : called;
                            ts.add(shaped(o, def, rowsTable(d, List.of(l), p, unique(names, nm), SheetDef.Type.ACCOUNT,
                                    d.rows().stream().filter(r -> !r.excluded && (r.source.inList() || hasData(r, l))).toList(), o)));
                        }
                    }
                }
                case DIFF -> ts.add(shaped(o, def, rowsTable(d, letters, p, unique(names, called), def.type(), d.filter("diff"), o)));
                case ONLY -> ts.add(shaped(o, def, rowsTable(d, letters, withSource(p), unique(names, called), def.type(), d.filter("only"), o)));
                case FILTER -> ts.add(shaped(o, def, rowsTable(d, letters, p, unique(names, called), def.type(), d.filter(def.filter()), o)));
                case BAC -> ts.add(shaped(o, def, bac(d, letters, unique(names, called), o)));
                case QA, INFO -> {
                    QaItem.Kind kind = def.type() == SheetDef.Type.QA ? QaItem.Kind.QA : QaItem.Kind.INFO;
                    String nm = unique(names, called);
                    if (album == null && o.design() != null && o.design().pictures() == Pictures.OWN_SHEET) {
                        album = album(d, letters, unique(names, o.labels().t("sheet.images")), o, kind);
                    }
                    Table t = shaped(o, def, qa(d, letters, nm, o, kind, album));
                    if (album != null && album.first == kind) {
                        album = album.back(t, o.labels());
                    }
                    asked = asked == null && kind == QaItem.Kind.QA ? t : asked;
                    ts.add(t);
                    if (album != null && album.first == kind && !album.at.isEmpty()) {
                        ts.add(album.table);
                    }
                }
                case QA_DETAIL -> ts.add(shaped(o, def, qaDetail(d, letters, unique(names, called), o)));
                case LOG -> ts.add(shaped(o, def, log(d, unique(names, called), o)));
                case BLANK -> ts.add(shaped(o, def, new Table(unique(names, called), def.type(), List.of(), List.of(), new int[] {20}, Set.of(),
                        List.of(), null, false, Map.of(), Map.of(), List.of())));
                case CONTENTS, NEWS -> {
                    if (o.design() != null) {
                        about.add(def);
                    }
                }
                default -> {
                    String nm = unique(names, called);
                    Table t = o.design() == null ? null : o.design().given(def, nm, built.values().stream().flatMap(List::stream).toList());
                    if (t == null) {
                        names.remove(nm.toLowerCase(Locale.ROOT));                       // another sheet can have it
                    } else {
                        ts.add(shaped(o, def, t));
                    }
                }
            }
            built.put(def, ts);
        }
        about.sort(java.util.Comparator.comparingInt(def -> def.type() == SheetDef.Type.CONTENTS ? 1 : 0));    // it tells of what is new as well
        for (SheetDef def : about) {
            String nm = unique(names, name(def, o));
            List<Table> all = new ArrayList<>();
            enabled.forEach(x -> all.addAll(built.getOrDefault(x, List.of())));
            Table t = o.design().about(def, nm, all);
            if (t != null) {
                built.put(def, List.of(shaped(o, def, t)));
            }
        }
        for (SheetDef def : enabled) {
            out.addAll(built.getOrDefault(def, List.of()));
        }
        if (o.forClient()) {
            out.add(0, o.design() == null ? clientGuide(unique(names, GUIDE_SHEET)) : guide(unique(names, o.labels().t("sheet.guide")), asked, album, o));
        }
        return out;
    }

    private static String name(SheetDef def, Options o) {
        String n = o.design() == null ? "" : o.design().name(def);
        return n.isBlank() ? def.name() : n;
    }

    private static Table shaped(Options o, SheetDef def, Table t) {
        return o.design() == null ? t : o.design().shape(def, t);
    }

    /** V_16.18: how to answer this very file, in the language of the file. */
    static Table guide(String name, Table asked, Album album, Options o) {
        Labels l = o.labels();
        List<String> says = new ArrayList<>();
        if (asked != null) {
            Pictures how = o.design().pictures();
            int images = asked.cols().indexOf(Columns.Q_IMAGES), answer = asked.cols().indexOf(Columns.Q_ANSWER);
            says.add(l.t("guide.where", asked.name()));
            if (how == Pictures.OWN_SHEET && images >= 0 && album != null && !album.at.isEmpty()) {
                says.add(l.t("guide.images", l.t("image.view"), asked.header().get(images), album.table.name()));
            } else if (how == Pictures.IN_ROW && !asked.pictures().isEmpty()) {
                says.add(l.t("guide.inrow"));
            }
            if (answer >= 0) {
                says.add(l.t("guide.write", asked.header().get(answer)));
            }
            if (asked.locked()) {
                says.add(l.t("guide.locked"));
            }
            says.add(l.t("guide.paste"));
        }
        says.add(l.t("guide.save"));
        List<List<Object>> rows = new ArrayList<>();
        rows.add(List.of(StyledCell.of(l.t("guide.title"), CellTone.TITLE)));
        for (int i = 0; i < says.size(); i++) {
            rows.add(List.of(StyledCell.of(i + 1 + ". " + says.get(i), CellTone.WRAP)));
        }
        rows.add(List.of());
        rows.add(List.of(l.t("guide.thanks")));
        return new Table(name, SheetDef.Type.BLANK, List.of(), rows, new int[] {110}, Set.of(), List.of(), null, false, Map.of(0, 28), Map.of(), List.of());
    }

    /** V_11.6: first sheet of a file sent to the client: how to answer, in plain words. */
    public static final String GUIDE_SHEET = "Hướng dẫn";

    static Table clientGuide(String name) {
        List<List<Object>> rows = new ArrayList<>();
        for (String line : List.of(
                "Cách trả lời",
                "",
                "1. Mở các sheet có cột \"" + ANSWER_HEADER + "\" (sheet Hỏi đáp và các sheet tài khoản).",
                "2. Ghi câu trả lời vào cột \"" + ANSWER_HEADER + "\" trên đúng dòng câu hỏi. Có thể ghi nhiều dòng trong 1 ô (Alt+Enter).",
                "3. Muốn gửi ảnh: dán ảnh (Ctrl+V) vào ngay dòng của câu hỏi đó.",
                "4. Có thể sửa cột trạng thái / ghi chú nếu thấy chưa đúng.",
                "5. Không xóa và không sửa cột \"Mã\" (dùng để ghép câu trả lời với câu hỏi). Không cần xóa dòng.",
                "6. Lưu file. Nếu mở bằng link OneDrive / Excel trên web: file tự lưu, chúng tôi nhận ngay, không cần gửi lại.",
                "   Nếu nhận file qua mail: lưu rồi gửi lại file này (đổi tên file cũng được).",
                "",
                "Cảm ơn quý khách.")) {
            rows.add(List.of(line));
        }
        return new Table(name, SheetDef.Type.BLANK, List.of(), rows, new int[] {120}, Set.of(), List.of(), null, false, Map.of(),
                Map.of(), List.of());
    }

    private static boolean hasData(ProjectData.Row r, String l) {
        ProjectData.Cell c = r.cells.get(l);
        return c != null && (c.apis > 0 || c.manual);
    }

    /** With a design: all columns, it picks from them. */
    private static ProjectConfig.Profile profileFor(ProjectData d, SheetDef def, ProjectConfig.Profile fallback, Options o) {
        ProjectConfig.Profile p = def.profile().isEmpty() ? fallback : d.config().profile(def.profile());
        if (o.design() == null) {
            return p;
        }
        List<ProjectConfig.Col> all = new ArrayList<>();
        for (String id : Columns.ALL) {
            String own = p.cols().stream().filter(c -> c.id().equals(id)).map(c -> Text.nz(c.header())).findFirst().orElse("");
            all.add(new ProjectConfig.Col(id, own, true));
        }
        return new ProjectConfig.Profile(p.name(), all);
    }

    private static ProjectConfig.Profile withSource(ProjectConfig.Profile p) {
        List<ProjectConfig.Col> cols = new ArrayList<>(p.cols());
        boolean has = false;
        for (int i = 0; i < cols.size(); i++) {
            if (cols.get(i).id().equals(Columns.SOURCE)) {
                cols.set(i, new ProjectConfig.Col(Columns.SOURCE, cols.get(i).header(), true));
                has = true;
            }
        }
        if (!has) {
            cols.add(new ProjectConfig.Col(Columns.SOURCE, "", true));
        }
        return new ProjectConfig.Profile(p.name(), cols);
    }

    static String unique(Set<String> used, String name) {
        String base = Text.nz(name).replaceAll("\\p{Cntrl}+", " ").replaceAll("[\\\\/?*\\[\\]:]", "_").replaceAll("^['\\s]+|['\\s]+$", "");
        if (base.isEmpty()) {
            base = "Sheet";
        }
        if (base.equalsIgnoreCase("History")) {      // Excel keeps this name for itself
            base = "History_";
        }
        base = cut(base, 31);
        String n = base;
        int k = 2;
        while (used.contains(n.toLowerCase(Locale.ROOT))) {
            String suffix = " (" + k++ + ")";
            n = cut(base, 31 - suffix.length()) + suffix;
        }
        used.add(n.toLowerCase(Locale.ROOT));
        return n;
    }

    /** What is left ends neither in half a letter nor in what Excel does not take at the end of a name. */
    private static String cut(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max).replaceAll("['\\s]+$", "");
    }

    // ------------------------------------------------------------------ row tables
    /** Expanded visible columns of a profile: ACCOUNTS -> one per letter. */
    public static List<String> columns(ProjectConfig.Profile p, List<String> letters) {
        List<String> out = new ArrayList<>();
        for (ProjectConfig.Col c : p.cols()) {
            if (!c.visible()) {
                continue;
            }
            if (c.id().equals(Columns.ACCOUNTS)) {
                for (String l : letters) {
                    out.add(Columns.ACC_PREFIX + l);
                }
            } else if (c.id().startsWith(Columns.ACC_PREFIX)) {
                if (letters.contains(c.id().substring(Columns.ACC_PREFIX.length()))) {
                    out.add(c.id());
                }
            } else {
                out.add(c.id());
            }
        }
        return out;
    }

    public static String header(ProjectData d, ProjectConfig.Profile p, String id) {
        return header(d, p, id, Labels.VI);
    }

    static String header(ProjectData d, ProjectConfig.Profile p, String id, Labels l) {
        if (id.startsWith(Columns.ACC_PREFIX)) {
            return d.config().accountDisplay(id.substring(Columns.ACC_PREFIX.length()));
        }
        for (ProjectConfig.Col c : p.cols()) {
            if (c.id().equals(id) && !Text.nz(c.header()).isBlank()) {
                return c.header();
            }
        }
        return l.t("col." + id);
    }

    public static CellTone tone(ProjectData.Cell c) {
        if (c.conflict && !c.manual) {
            return CellTone.CONFLICT_ORANGE;
        }
        return switch (c.status) {
            case DONE -> CellTone.DONE_GREEN;
            case DENIED -> CellTone.DENIED_SLATE;
            case ERROR -> CellTone.ERROR_RED;
            case MISSING -> CellTone.MISSING_RED;
            case DOING -> CellTone.DOING_BLUE;
            case OOS -> CellTone.OOS_GRAY;
        };
    }

    public static Object value(ProjectData d, ProjectData.Row r, String id, List<String> letters) {
        return value(d, r, id, letters, Labels.VI, false);
    }

    public static Object value(ProjectData d, ProjectData.Row r, String id, List<String> letters, Labels lb, boolean plain) {
        if (id.startsWith(Columns.ACC_PREFIX)) {
            String l = id.substring(Columns.ACC_PREFIX.length());
            ProjectData.Cell c = r.cell(l);
            String text = c.text(lb, plain);
            return StyledCell.of(text, tone(c));
        }
        return switch (id) {
            case Columns.STT -> r.stt;
            case Columns.FOUND -> r.found > 0 ? (Object) r.found : "";
            case Columns.PATH -> r.path;
            case Columns.METHOD -> r.method;
            case Columns.BRANCH -> r.branch;
            case Columns.HOST -> r.host;
            case Columns.REACHED -> {
                int n = 0;
                for (String l : letters) {
                    n += r.cell(l).status == AccStatus.DONE ? 1 : 0;
                }
                yield n + "/" + letters.size();
            }
            case Columns.BAC -> r.bac.isEmpty() ? "" : StyledCell.of(d.bac(r, lb), CellTone.CONFLICT_ORANGE);
            case Columns.QA -> qaSummary(d, r, QaItem.Kind.QA, letters, lb);
            case Columns.INFO -> qaSummary(d, r, QaItem.Kind.INFO, letters, lb);
            case Columns.NOTE -> r.note;
            case Columns.TESTER -> r.tester();
            case Columns.FN -> r.name;
            case Columns.WHO -> r.who;
            case Columns.TESTED_AT -> ProjectStore.time(r.testedAt());
            case Columns.SOURCE -> r.sourceLabel(lb);
            case Columns.BUGS -> {
                List<String> parts = new ArrayList<>();
                for (String l : letters) {
                    for (String b : r.cell(l).bugs) {
                        parts.add(lb.bug(b) + " [" + l + "]");
                    }
                }
                yield parts.isEmpty() ? "" : StyledCell.of(String.join("; ", parts), CellTone.ERROR_RED);
            }
            case Columns.ROLES -> {
                List<String> parts = new ArrayList<>();
                for (String l : letters) {
                    ProjectData.Cell c = r.cell(l);
                    if (!c.roles.isEmpty()) {
                        StringBuilder sb = new StringBuilder(l).append(": ");
                        c.roles.forEach((k, v) -> sb.append(k).append(' ').append(v).append(" · "));
                        parts.add(sb.substring(0, sb.length() - 3));
                    }
                }
                yield String.join("; ", parts);
            }
            case Columns.TAGS -> {
                java.util.Set<String> t = new java.util.TreeSet<>();
                for (String l : letters) {
                    t.addAll(r.cell(l).tags);
                }
                yield String.join(", ", t);
            }
            default -> "";
        };
    }

    private static Object qaSummary(ProjectData d, ProjectData.Row r, QaItem.Kind kind, List<String> letters, Labels lb) {
        List<String> parts = new ArrayList<>();
        boolean open = false;
        for (ProjectData.QaRef q : d.qaOf(r)) {
            if (q.item().kind() == kind && letters.contains(q.letter())) {
                parts.add(q.item().code() + " (" + q.letter() + ") " + lb.of(q.item().status()));
                open |= q.item().status().waiting();
            }
        }
        if (parts.isEmpty()) {
            return "";
        }
        return StyledCell.of(String.join("; ", parts), kind == QaItem.Kind.INFO ? CellTone.INFO_YELLOW
                : open ? CellTone.QA_PURPLE : CellTone.DONE_GREEN);
    }

    private static int width(String id) {
        if (id.startsWith(Columns.ACC_PREFIX)) {
            return 22;
        }
        return switch (id) {
            case Columns.STT -> 7;
            case Columns.FOUND -> 12;
            case Columns.PATH -> 46;
            case Columns.METHOD -> 9;
            case Columns.BRANCH -> 30;
            case Columns.HOST -> 22;
            case Columns.REACHED -> 12;
            case Columns.BAC -> 34;
            case Columns.QA, Columns.INFO, Columns.BUGS -> 30;
            case Columns.TAGS -> 18;
            case Columns.ROLES -> 40;
            case Columns.NOTE -> 36;
            case Columns.TESTER -> 14;
            case Columns.TESTED_AT -> 20;
            case Columns.SOURCE -> 20;
            default -> 14;
        };
    }

    /** Tổng hợp: Mã + 2 hidden helpers + the profile's columns. */
    static Table summary(ProjectData d, List<String> letters, ProjectConfig.Profile p, String name, Options o) {
        return rowsTable(d, letters, p, name, SheetDef.Type.SUMMARY, d.visibleRows(), true, o);
    }

    static Table rowsTable(ProjectData d, List<String> letters, ProjectConfig.Profile p, String name, SheetDef.Type type,
                           List<ProjectData.Row> rows, Options o) {
        return rowsTable(d, letters, p, name, type, rows, false, o);
    }

    private static Table rowsTable(ProjectData d, List<String> letters, ProjectConfig.Profile p, String name, SheetDef.Type type,
                                   List<ProjectData.Row> rows, boolean helpers, Options o) {
        Labels lb = o.labels();
        List<String> cols = columns(p, letters);
        List<String> ids = new ArrayList<>(helpers ? List.of(Columns.KEY, IN_LIST, REACHED_N) : List.of(Columns.KEY));
        ids.addAll(cols);
        List<String> header = new ArrayList<>();
        header.add(lb.t("col.KEY"));
        Set<Integer> hidden = new LinkedHashSet<>();
        hidden.add(0);
        if (helpers) {
            header.add(lb.t("col." + IN_LIST));
            header.add(lb.t("col." + REACHED_N));
            hidden.add(1);
            hidden.add(2);
        }
        int first = header.size();
        for (String c : cols) {
            header.add(header(d, p, c, lb));
        }
        Map<Integer, String> editable = new LinkedHashMap<>();
        for (int i = 0; i < cols.size(); i++) {
            String c = cols.get(i);
            if (c.startsWith(Columns.ACC_PREFIX)) {
                editable.put(first + i, "mark:" + c.substring(Columns.ACC_PREFIX.length()));
            } else if (c.equals(Columns.NOTE)) {
                editable.put(first + i, "note");
            }
        }
        List<List<Object>> out = new ArrayList<>();
        for (ProjectData.Row r : rows) {
            List<Object> row = new ArrayList<>();
            row.add(r.id);
            if (helpers) {
                row.add(r.source.inList() && !r.excluded ? 1 : 0);
                int n = 0;
                for (String l : letters) {
                    n += r.cell(l).status == AccStatus.DONE ? 1 : 0;
                }
                row.add(n);
            }
            for (String c : cols) {
                row.add(value(d, r, c, letters, lb, o.plain()));
            }
            out.add(row);
        }
        int[] w = new int[header.size()];
        w[0] = 6;
        if (helpers) {
            w[1] = 6;
            w[2] = 6;
        }
        for (int i = 0; i < cols.size(); i++) {
            w[first + i] = width(cols.get(i));
        }
        return new Table(name, type, header, out, w, hidden, List.of(), null, true, Map.of(), editable, ids);
    }

    // ------------------------------------------------------------------ overview
    /** The name of a sheet as a formula or a link has it. */
    public static String q(String sheet) {
        return "'" + sheet.replace("'", "''") + "'";
    }

    /** What a formula of the overview finds in the summary: the value written next to it is the one Excel comes to. */
    private record Counted(Table t, List<Integer> at) {
        static Counted of(Table summary) {
            return new Counted(summary, java.util.stream.IntStream.range(0, summary.rows().size()).boxed().toList());
        }

        String text(int row, int col) {
            return String.valueOf(cell(t.rows().get(row), col));
        }

        /** Of the project list only. */
        int inList() {
            int c = t.cols().indexOf(IN_LIST);
            return (int) at.stream().filter(i -> text(i, c).equals("1")).count();
        }

        Counted where(int col, java.util.function.Predicate<String> is) {
            return new Counted(t, at.stream().filter(i -> is.test(text(i, col))).toList());
        }

        /** COUNTIFS with "Done*": whatever its case. */
        Counted starts(int col, AccStatus st, boolean yes) {
            return where(col, x -> x.regionMatches(true, 0, st.word, 0, st.word.length()) == yes);
        }

        Counted reached(java.util.function.IntPredicate is) {
            return where(t.cols().indexOf(REACHED_N), x -> x.matches("\\d+") && is.test(Integer.parseInt(x)));
        }
    }

    private static Table overview(ProjectData d, List<String> letters, Table summary, String name, Options o) {
        Labels lb = o.labels();
        List<List<Object>> rows = new ArrayList<>();
        Map<Integer, Integer> heights = new LinkedHashMap<>();
        rows.add(List.of(StyledCell.of(lb.t("over.title", Text.nz(o.title())), CellTone.TITLE)));
        heights.put(0, 28);
        rows.add(List.of(StyledCell.of(lb.t(summary == null ? "over.sub.plain" : "over.sub", TS.format(Instant.now()), letters.size(), lb.of(d.config().baseline),
                summary == null ? "" : summary.name()), CellTone.HINT)));
        rows.add(List.of());
        List<Object> head = new ArrayList<>();
        head.add(StyledCell.of(lb.t("over.index"), CellTone.HEADER));
        for (String l : letters) {
            head.add(StyledCell.of(d.config().accountDisplay(l), CellTone.HEADER));
        }
        rows.add(head);
        int headRow = rows.size();   // 1-based excel row of the account names
        // where things are on Tổng hợp
        String sum = summary == null ? null : q(summary.name());
        int last = summary == null ? 0 : Math.max(2, summary.rows().size() + 1);
        Map<String, Integer> at = new LinkedHashMap<>();
        for (String l : letters) {
            int i = summary == null ? -1 : summary.cols().indexOf(Columns.ACC_PREFIX + l);
            if (i >= 0) {
                at.put(l, i);
            }
        }
        java.util.function.IntFunction<String> range = i -> sum + "!$" + col(i) + "$2:$" + col(i) + "$" + last;
        String inList = sum == null ? null : range.apply(summary.cols().indexOf(IN_LIST));
        String reachedN = sum == null ? null : range.apply(summary.cols().indexOf(REACHED_N));
        Counted all = sum == null ? null : Counted.of(summary);
        record Metric(AccStatus st, String kind) {
        }
        List<Metric> metrics = new ArrayList<>();
        metrics.add(new Metric(null, "list"));
        for (AccStatus st : AccStatus.values()) {
            metrics.add(new Metric(st, st.name()));
        }
        for (String k : List.of("pct", "only", "info", "qaopen", "qaans")) {
            if (!(o.plain() && k.equals("info"))) {
                metrics.add(new Metric(null, k));
            }
        }
        int doneRow = 0;
        int listRow = 0;
        int firstMetricRow = rows.size() + 1;
        Map<AccStatus, Integer> rowOf = new java.util.EnumMap<>(AccStatus.class);
        for (Metric m : metrics) {
            List<Object> row = new ArrayList<>();
            row.add(StyledCell.of(lb.t("over." + m.kind()), CellTone.BOLD));
            int excelRow = rows.size() + 1;
            if ("list".equals(m.kind())) {
                listRow = excelRow;
            }
            if (m.st() != null) {
                rowOf.put(m.st(), excelRow);
                doneRow = m.st() == AccStatus.DONE ? excelRow : doneRow;
            }
            for (int k = 0; k < letters.size(); k++) {
                String l = letters.get(k);
                ProjectData.Stats st = d.stats(l);
                Integer c = at.get(l);
                String rng = c == null ? null : range.apply(c);
                Object v;
                if (m.st() != null) {
                    int n = switch (m.st()) {
                        case DONE -> st.done();
                        case DENIED -> st.denied();
                        case ERROR -> st.error();
                        case MISSING -> st.missing();
                        case DOING -> st.doing();
                        case OOS -> st.oos();
                    };
                    v = rng == null ? (Object) n : Formula.of("COUNTIFS(" + rng + ",\"" + m.st().word + "*\"," + inList + ",1)", all.starts(c, m.st(), true).inList());
                } else {
                    v = switch (m.kind()) {
                        case "list" -> sum == null ? (Object) st.list() : Formula.of("COUNTIF(" + inList + ",1)", all.inList());
                        case "pct" -> {
                            String cl = col(k + 1);
                            int of = sum == null ? st.list() : all.inList(), done = rng == null ? st.done() : all.starts(c, AccStatus.DONE, true).inList();
                            yield new Formula("IF(" + cl + listRow + "=0,0," + cl + doneRow + "/" + cl + listRow + ")", of == 0 ? 0.0 : (double) done / of, CellTone.PERCENT);
                        }
                        case "only" -> rng == null ? (Object) st.onlyThis()
                                : Formula.of("COUNTIFS(" + rng + ",\"Done*\"," + reachedN + ",1," + inList + ",1)",
                                        all.starts(c, AccStatus.DONE, true).reached(n -> n == 1).inList());
                        case "info" -> st.info();
                        case "qaopen" -> st.qaOpen();
                        default -> st.qaAnswered();
                    };
                }
                row.add(v);
            }
            rows.add(row);
        }
        rows.add(List.of());
        rows.add(List.of(StyledCell.of(lb.t("over.compare"), CellTone.HEADER)));
        if (sum != null && !letters.isEmpty()) {
            rows.add(List.of(StyledCell.of(lb.t("over.any"), CellTone.BOLD),
                    Formula.of("COUNTIFS(" + reachedN + ",\">0\"," + inList + ",1)", all.reached(n -> n > 0).inList())));
            rows.add(List.of(StyledCell.of(lb.t("over.all"), CellTone.BOLD),
                    Formula.of("COUNTIFS(" + reachedN + "," + letters.size() + "," + inList + ",1)", all.reached(n -> n == letters.size()).inList())));
            String a = letters.get(0);
            for (String x : letters.subList(1, letters.size())) {
                Integer ca = at.get(a), cx = at.get(x);
                int warn = 0;
                for (ProjectData.Row r : d.listRows()) {
                    warn += r.cell(x).status == AccStatus.DONE && r.cell(a).status == AccStatus.DENIED ? 1 : 0;
                }
                boolean there = ca != null && cx != null;       // without the columns of the accounts there is nothing for a formula to count
                String ra = there ? range.apply(ca) : "", rx = there ? range.apply(cx) : "";
                Counted da = there ? all.starts(ca, AccStatus.DONE, true) : null, dx = there ? all.starts(cx, AccStatus.DONE, true) : null;
                rows.add(List.of(StyledCell.of(lb.t("over.both", a, x), CellTone.BOLD), !there ? (Object) d.countDone(List.of(a, x), List.of())
                        : Formula.of("COUNTIFS(" + ra + ",\"Done*\"," + rx + ",\"Done*\"," + inList + ",1)", da.starts(cx, AccStatus.DONE, true).inList())));
                rows.add(List.of(StyledCell.of(lb.t("over.onlyone", a, x), CellTone.BOLD), !there ? (Object) d.countDone(List.of(a), List.of(x))
                        : Formula.of("COUNTIFS(" + ra + ",\"Done*\"," + rx + ",\"<>Done*\"," + inList + ",1)", da.starts(cx, AccStatus.DONE, false).inList())));
                rows.add(List.of(StyledCell.of(lb.t("over.onlyone", x, a), CellTone.BOLD), !there ? (Object) d.countDone(List.of(x), List.of(a))
                        : Formula.of("COUNTIFS(" + rx + ",\"Done*\"," + ra + ",\"<>Done*\"," + inList + ",1)", dx.starts(ca, AccStatus.DONE, false).inList())));
                rows.add(List.of(StyledCell.of(lb.t("over.warn", x, a), CellTone.CONFLICT_ORANGE), !there ? (Object) warn
                        : Formula.of("COUNTIFS(" + rx + ",\"Done*\"," + ra + ",\"Denied*\"," + inList + ",1)", dx.starts(ca, AccStatus.DENIED, true).inList())));
            }
        }
        rows.add(List.of());
        rows.add(List.of(StyledCell.of(lb.t("over.qa"), CellTone.HEADER)));
        Map<String, Set<String>> qaRows = new LinkedHashMap<>();
        for (String l : letters) {
            qaRows.put(l, new LinkedHashSet<>());
        }
        for (ProjectData.Row r : d.visibleRows()) {
            for (ProjectData.QaRef qr : d.qaOf(r)) {
                if (qr.item().kind() == QaItem.Kind.QA && qaRows.containsKey(qr.letter())) {
                    qaRows.get(qr.letter()).add(r.id);
                }
            }
        }
        for (String l : letters) {
            rows.add(List.of(StyledCell.of(lb.t("over.qa.one", l), CellTone.BOLD), qaRows.get(l).size()));
        }
        if (letters.size() > 1) {
            Set<String> both = new LinkedHashSet<>(qaRows.get(letters.get(0)));
            for (String l : letters.subList(1, letters.size())) {
                both.retainAll(qaRows.get(l));
            }
            rows.add(List.of(StyledCell.of(lb.t("over.qa.all"), CellTone.BOLD), both.size()));
        }
        List<ProjectData.PersonStats> people = o.plain() ? List.of() : d.people();
        if (!people.isEmpty()) {
            rows.add(List.of());
            rows.add(List.of(StyledCell.of(lb.t("over.people"), CellTone.HEADER)));
            List<Object> h = new ArrayList<>();
            for (String k : List.of(lb.t("over.person"), lb.t("over.accounts"), lb.t("over.tested"), "Done", "Denied", "Error", lb.t("over.hand"), lb.t("over.asked"))) {
                h.add(StyledCell.of(k, CellTone.BOLD));
            }
            rows.add(h);
            for (ProjectData.PersonStats p : people) {
                List<String> accs = new ArrayList<>();
                for (String l : p.letters()) {
                    accs.add(d.config().accountDisplay(l));
                }
                rows.add(List.of(p.person(), String.join(", ", accs), p.apis(), p.done(), p.denied(), p.error(), p.manual(), p.qa()));
            }
        }
        if (!d.conflicts().isEmpty() && !o.plain()) {
            rows.add(List.of());
            rows.add(List.of(StyledCell.of(lb.t("over.conflicts", d.conflicts().size()), CellTone.CONFLICT_ORANGE)));
        }
        int[] w = new int[Math.max(8, 1 + letters.size())];
        w[0] = 46;
        for (int i = 1; i < w.length; i++) {
            w[i] = 18;
        }
        Xlsx.Chart chart = null;
        if (!letters.isEmpty()) {
            String me = q(name);
            String cats = me + "!$B$" + headRow + ":$" + col(letters.size()) + "$" + headRow;
            List<String[]> series = new ArrayList<>();
            for (AccStatus st : List.of(AccStatus.DONE, AccStatus.DENIED, AccStatus.ERROR, AccStatus.MISSING)) {
                int r = rowOf.get(st);
                series.add(new String[] {me + "!$A$" + r, me + "!$B$" + r + ":$" + col(letters.size()) + "$" + r});
            }
            int anchorCol = letters.size() + 2;
            chart = new Xlsx.Chart(lb.t("over.chart"), cats, series, anchorCol, 3, anchorCol + 8, 22);
        }
        return new Table(name, SheetDef.Type.OVERVIEW, List.of(), rows, w, Set.of(), List.of(), chart, false, heights, Map.of(), List.of());
    }

    private static Object cell(List<Object> row, int i) {
        Object v = row.size() > i ? row.get(i) : "";
        return v instanceof StyledCell sc ? sc.value() : v;
    }

    static String col(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index + 1;
        while (n > 0) {
            int rem = (n - 1) % 26;
            sb.insert(0, (char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ BAC / log
    private static Table bac(ProjectData d, List<String> letters, String name, Options o) {
        Labels lb = o.labels();
        List<String> ids = new ArrayList<>(List.of(Columns.KEY, Columns.STT, Columns.METHOD, Columns.PATH, Columns.BRANCH));
        List<String> header = new ArrayList<>();
        ids.forEach(i -> header.add(lb.t("col." + (i.equals(Columns.BRANCH) ? Columns.Q_BRANCH : i))));
        for (String l : letters) {
            ids.add(Columns.ACC_PREFIX + l);
            header.add(d.config().accountDisplay(l));
        }
        ids.add(Columns.VERDICT);
        header.add(lb.t("col.VERDICT"));
        List<List<Object>> rows = new ArrayList<>();
        for (ProjectData.Row r : d.filter("bac")) {
            List<Object> row = new ArrayList<>(List.of(r.id, r.stt, r.method, r.path, r.branch));
            for (String l : letters) {
                ProjectData.Cell c = r.cell(l);
                row.add(StyledCell.of(c.text(lb, o.plain()), tone(c)));
            }
            row.add(StyledCell.of(d.bac(r, lb), CellTone.CONFLICT_ORANGE));
            rows.add(row);
        }
        int[] w = new int[header.size()];
        int[] base = {6, 7, 9, 46, 30};
        for (int i = 0; i < w.length; i++) {
            w[i] = i < base.length ? base[i] : 22;
        }
        w[w.length - 1] = 40;
        return new Table(name, SheetDef.Type.BAC, header, rows, w, Set.of(0), List.of(), null, true, Map.of(), Map.of(), ids);
    }

    /** V_16.20: in words; the log itself holds what was written as data. */
    private static Table log(ProjectData d, String name, Options o) {
        LogWords words = new LogWords(d, o.labels());
        List<Map<String, Object>> log = o.log();
        List<String> ids = Columns.of(SheetDef.Type.LOG);
        List<List<Object>> rows = new ArrayList<>();
        for (int i = log.size() - 1; i >= 0; i--) {
            Map<String, Object> m = log.get(i);
            LogWords.Said s = words.of(Json.str(m, "k", ""), Json.str(m, "id", ""), Json.str(m, "d", ""));
            rows.add(List.of(Json.str(m, "t", ""), Json.str(m, "by", ""), s.kind(), s.about(), s.text()));
        }
        return new Table(name, SheetDef.Type.LOG, ids.stream().map(i -> o.labels().t("col." + i)).toList(), rows, new int[] {21, 16, 24, 46, 80},
                Set.of(), List.of(), null, true, Map.of(), Map.of(), ids);
    }

    // ------------------------------------------------------------------ Q&A
    /** V_16.17: a note is for the team; the client is only shown what is asked. */
    private static List<ProjectData.QaRef> qaOf(ProjectData d, List<String> letters, QaItem.Kind kind, Options o) {
        List<ProjectData.QaRef> out = new ArrayList<>();
        for (ProjectData.QaRef q : d.allQa()) {
            if ((kind == null || q.item().kind() == kind) && letters.contains(q.letter()) && (o.only().isEmpty() || o.only().contains(q.item().id()))
                    && !(o.forClient() && q.item().kind() == QaItem.Kind.INFO)) {
                ProjectData.Row r = d.row(q.rowId());
                if (r == null || !r.excluded) {
                    out.add(q);
                }
            }
        }
        return out;
    }

    /** A client gets the picture as it was made ready for them, never the one in the project when something is covered in it. */
    static byte[] imageBytes(ProjectData d, ProjectData.QaRef q, String name, Options o) {
        if (o.design() != null && o.design().quick()) {
            return null;
        }
        byte[] b = q.images() != null ? q.images().image(name) : null;
        if (b == null && o.remoteImage() != null) {
            b = o.remoteImage().apply(q, name);
        }
        if (b == null || !o.forClient()) {
            return b;
        }
        PictureLook l = d.look(q.item().id(), name);
        return l == null ? PictureBytes.clean(b) : l.paint(b);
    }

    /** Scales an image to fit maxW x maxH (display size), keeping the bytes unless they are huge (then re-encoded). */
    static Xlsx.Picture picture(byte[] img, int row, int col, int maxW, int maxH, int offY) {
        if (img == null || img.length == 0) {
            return null;
        }
        try {
            if (PictureBytes.orientation(img) != 1 || !PictureBytes.isPng(img) && !PictureBytes.isJpeg(img)) {
                img = PictureBytes.clean(img);               // Excel shows it lying on its side, or knows no such kind
            }
            java.awt.image.BufferedImage bi = img == null ? null : ImageIO.read(new ByteArrayInputStream(img));
            if (bi == null) {
                return null;
            }
            double s = Math.min(1.0, Math.min((double) maxW / bi.getWidth(), (double) maxH / bi.getHeight()));
            int w = Math.max(16, (int) Math.round(bi.getWidth() * s));
            int h = Math.max(16, (int) Math.round(bi.getHeight() * s));
            byte[] data = img;
            String ext = isJpeg(img) ? "jpeg" : "png";
            if (bi.getWidth() > 1600 || bi.getHeight() > 1600 || img.length > 1_500_000) {
                double k = Math.min(1.0, 1600.0 / Math.max(bi.getWidth(), bi.getHeight()));
                java.awt.image.BufferedImage sc = new java.awt.image.BufferedImage(Math.max(1, (int) (bi.getWidth() * k)),
                        Math.max(1, (int) (bi.getHeight() * k)), java.awt.image.BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D g = sc.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(bi, 0, 0, sc.getWidth(), sc.getHeight(), null);
                g.dispose();
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                ImageIO.write(sc, "jpeg", bo);
                data = bo.toByteArray();
                ext = "jpeg";
            }
            return new Xlsx.Picture(row, col, data, ext, w, h, offY);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static boolean isJpeg(byte[] b) {
        return b.length > 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
    }

    private static String others(ProjectData d, ProjectData.QaRef q) {
        ProjectData.Row r = d.row(q.rowId());
        if (r == null) {
            return "";
        }
        List<String> l = new ArrayList<>();
        r.cells.forEach((k, c) -> {
            if (!k.equals(q.letter()) && c.status == AccStatus.DONE) {
                l.add(k);
            }
        });
        return String.join(", ", l);
    }

    /** V_16.17: what the team said among themselves never goes to the client. */
    private static List<QaItem.Msg> said(QaItem it, Options o) {
        return it.thread().stream().filter(m -> !o.forClient() || m.shown()).toList();
    }

    private static String caption(QaItem.QaImage im, Labels l) {
        String head = l.of(im.role()) + (im.role() == QaItem.QaImage.Role.STEP ? " " + Math.max(1, im.step()) : "");
        return im.title().isEmpty() ? head : head + ": " + im.title();
    }

    /** What is asked, in the language of the file when somebody wrote it in it. */
    static StyledCell question(QaItem it, Options o) {
        boolean en = o.labels() == Labels.EN;
        return en && it.english().isEmpty() ? StyledCell.of(it.question(), CellTone.OTHER_LANGUAGE) : StyledCell.of(en ? it.english() : it.question(), CellTone.WRAP);
    }

    private static String thread(QaItem it, Options o) {
        StringBuilder sb = new StringBuilder();
        for (QaItem.Msg m : said(it, o)) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append('[').append(ProjectStore.time(m.atMs())).append("] ").append(m.by()).append(m.fromCustomer() ? " " + o.labels().t("thread.client") : "")
                    .append(": ").append(m.text());
        }
        return sb.toString();
    }

    public static final String ANSWER_HEADER = "Khách hàng trả lời";

    /** The pictures of the questions on a sheet of their own; {@code at}: question -> its line there (as Excel counts). */
    record Album(Table table, Map<String, Integer> at, QaItem.Kind first) {
        /** The way back to each question, wherever its row has ended up. */
        Album back(Table asked, Labels lb) {
            Map<Integer, Object> links = new java.util.HashMap<>();
            for (int r = 0; r < asked.rows().size(); r++) {
                Integer line = at.get(asked.key(r));
                if (line != null) {
                    links.put(line - 1, new Xlsx.Link(lb.t("image.back"), q(asked.name()) + "!B" + (r + 2)));
                }
            }
            List<List<Object>> rows = new ArrayList<>(table.rows());
            links.forEach((r, link) -> rows.set(r, List.of(rows.get(r).get(0), rows.get(r).get(1), link)));
            return new Album(new Table(table.name(), table.type(), table.header(), rows, table.widths(), table.hidden(), table.pictures(), null, false, table.heights(), table.editable(),
                    table.cols()), at, first);
        }
    }

    /** A picture that floats over the table stays behind when the client sorts it, so by default it has its own sheet and the question a link to it. */
    static Album album(ProjectData d, List<String> letters, String name, Options o, QaItem.Kind first) {
        Labels lb = o.labels();
        List<List<Object>> rows = new ArrayList<>();
        List<Xlsx.Picture> pics = new ArrayList<>();
        Map<Integer, Integer> heights = new LinkedHashMap<>();
        Map<String, Integer> at = new LinkedHashMap<>();
        Map<String, Integer> no = Questions.numbers(d);
        int max = Math.max(480, o.maxImagePx() * 2);
        for (ProjectData.QaRef q : qaOf(d, letters, first, o)) {
            QaItem it = q.item();
            if (it.imgs().isEmpty()) {
                continue;
            }
            at.put(it.id(), rows.size() + 1);
            String said = String.valueOf(question(it, o).value()).replaceAll("\\s+", " ");
            rows.add(List.of(it.id(), StyledCell.of(title(it, no, lb) + ": " + (said.length() > 160 ? said.substring(0, 160) + "..." : said), CellTone.BOLD)));
            for (QaItem.QaImage im : it.orderedImages()) {
                String words = caption(im, lb) + (im.desc().isEmpty() ? "" : "\n" + im.desc());
                rows.add(List.of("", StyledCell.of(words, CellTone.WRAP)));
                // said here: a program that works it out itself has already put the picture below in its place
                heights.put(rows.size() - 1, 6 + 20 * words.lines().mapToInt(x -> 1 + x.length() * 7 / max).sum());
                Xlsx.Picture p = o.images() ? picture(imageBytes(d, q, im.name(), o), rows.size(), 1, max, max, 4) : null;
                if (p == null && o.images() && !(o.design() != null && o.design().quick())) {
                    rows.add(List.of("", StyledCell.of(lb.t("image.lost"), CellTone.HINT)));
                } else {
                    rows.add(List.of("", ""));
                }
                if (p != null) {
                    pics.add(p);
                }
            }
            rows.add(List.of());
        }
        return new Album(new Table(name, SheetDef.Type.BLANK, List.of(), rows, new int[] {4, max / 7 + 4, 22}, Set.of(0), pics, null, false, heights, Map.of(), List.of()), at, first);
    }

    private static String title(QaItem it, Map<String, Integer> no, Labels l) {
        int n = no.getOrDefault(it.id(), 0);
        return it.kind() == QaItem.Kind.INFO ? l.t("detail.note") : n > 0 ? l.t("detail.no", n) : l.t("detail.ask");
    }

    private static int widthOf(String id, int px) {
        return switch (id) {
            case Columns.KEY, Columns.Q_NO -> 6;
            case Columns.Q_KIND, Columns.STT -> 7;
            case Columns.METHOD -> 8;
            case Columns.Q_CODE, Columns.Q_SEVERITY, Columns.Q_DUE -> 11;
            case Columns.Q_ASKTO -> 13;
            case Columns.Q_ACCOUNT, Columns.Q_STATUS -> 16;
            case Columns.Q_IMAGES, Columns.Q_STATE -> 18;
            case Columns.Q_BRANCH -> 26;
            case Columns.PATH -> 40;
            case Columns.Q_API -> 46;
            case Columns.Q_QUESTION, Columns.Q_ANSWER, Columns.Q_THREAD -> 50;
            default -> id.startsWith(Columns.Q_IMG) ? Math.max(24, px / 7 + 2) : 22;
        };
    }

    static Table qa(ProjectData d, List<String> letters, String name, Options o, QaItem.Kind kind, Album album) {
        Labels lb = o.labels();
        Pictures how = o.design() != null ? o.design().pictures() : o.images() || o.imageLink() != null ? Pictures.IN_ROW : Pictures.NONE;
        boolean client = o.design() != null && o.forClient();
        List<ProjectData.QaRef> items = qaOf(d, letters, kind, o);
        Map<String, Integer> no = Questions.numbers(d);
        int maxImg = how == Pictures.IN_ROW || how == Pictures.LINK ? items.stream().mapToInt(q -> q.item().imgs().size()).max().orElse(0) : 0;
        List<String> ids = new ArrayList<>(List.of(Columns.KEY));
        for (String id : Columns.of(SheetDef.Type.QA)) {
            if (id.equals(Columns.Q_IMAGES)) {
                for (int k = 1; k <= maxImg; k++) {
                    ids.add(Columns.Q_IMG + k);
                }
                if (how == Pictures.OWN_SHEET) {
                    ids.add(id);
                }
            } else if (o.design() != null || !id.equals(Columns.Q_API) && !id.equals(Columns.Q_STATE)) {
                ids.add(id);
            }
        }
        List<String> header = new ArrayList<>();
        for (String id : ids) {
            header.add(id.startsWith(Columns.Q_IMG) ? lb.t("col.Q_IMAGE", id.substring(Columns.Q_IMG.length()))
                    : lb.t("col." + (id.equals(Columns.Q_QUESTION) && kind == QaItem.Kind.INFO ? "Q_NOTE" : id)));
        }
        int firstImg = ids.indexOf(Columns.Q_IMG + 1);
        List<List<Object>> rows = new ArrayList<>();
        List<Xlsx.Picture> pics = new ArrayList<>();
        for (ProjectData.QaRef q : items) {
            QaItem it = q.item();
            ProjectData.Row r = d.row(q.rowId());
            List<QaItem.QaImage> ims = it.orderedImages();
            List<Object> row = new ArrayList<>();
            for (String id : ids) {
                Object v = switch (id) {
                    case Columns.KEY -> it.id();
                    case Columns.Q_NO -> no.containsKey(it.id()) ? no.get(it.id()) : "";
                    case Columns.Q_CODE -> it.code();
                    case Columns.Q_KIND -> lb.of(it.kind());
                    case Columns.Q_ACCOUNT -> d.config().accountDisplay(q.letter());
                    case Columns.STT -> r == null ? "" : r.stt;
                    case Columns.METHOD -> r == null ? "" : r.method;
                    case Columns.PATH -> r == null ? "" : r.path;
                    case Columns.Q_API -> r == null ? "" : r.method + " " + r.path;
                    case Columns.Q_BRANCH -> r == null ? "" : r.branch;
                    case Columns.Q_QUESTION -> question(it, o);
                    case Columns.Q_SEVERITY -> lb.of(it.severity());
                    case Columns.Q_ASKTO -> lb.of(it.askTo());
                    case Columns.Q_DUE -> client ? day(it.due(), lb) : it.due();
                    case Columns.Q_STATUS -> StyledCell.of(lb.of(it.status()), it.status().waiting() ? CellTone.QA_PURPLE
                            : it.status() == QaItem.Status.ANSWERED ? CellTone.DONE_GREEN : CellTone.OOS_GRAY);
                    case Columns.Q_IMAGES -> album == null || !album.at.containsKey(it.id()) ? ""
                            : new Xlsx.Link(ims.size() == 1 ? lb.t("image.view") : lb.t("image.views", ims.size()), q(album.table.name()) + "!B" + album.at.get(it.id()));
                    case Columns.Q_ANSWER -> StyledCell.of(it.answer(), client ? CellTone.ANSWER : CellTone.WRAP);
                    case Columns.Q_STATE -> client ? StyledCell.of("", CellTone.ANSWER) : "";
                    case Columns.Q_ANSWERED_BY -> client ? StyledCell.of(it.answeredBy(), CellTone.ANSWER) : it.answeredBy();
                    case Columns.Q_ANSWERED_AT -> client ? StyledCell.of(day(it.answeredAtMs(), lb), CellTone.ANSWER) : ProjectStore.time(it.answeredAtMs());
                    case Columns.Q_THREAD -> StyledCell.of(thread(it, o), CellTone.WRAP);
                    case Columns.Q_BY -> it.by();
                    case Columns.Q_AT -> client ? day(it.atMs(), lb) : ProjectStore.time(it.atMs());
                    case Columns.Q_OTHERS -> others(d, q);
                    default -> image(d, q, ims, Integer.parseInt(id.substring(Columns.Q_IMG.length())) - 1, rows.size(), firstImg, o, pics);
                };
                // a long question makes its row high: the other words of the row stand at its top as well
                row.add(client && !id.equals(Columns.KEY) && !(v instanceof StyledCell) && !(v instanceof Xlsx.Link) && !(v instanceof Formula) ? StyledCell.of(v, CellTone.WRAP) : v);
            }
            rows.add(row);
        }
        int answer = ids.indexOf(Columns.Q_ANSWER);
        List<Xlsx.Choice> choices = client ? List.of(new Xlsx.Choice(ids.indexOf(Columns.Q_STATE), List.of(lb.t("state.done"), lb.t("state.ask")))) : List.of();
        return new Table(name, kind == QaItem.Kind.INFO ? SheetDef.Type.INFO : SheetDef.Type.QA, header, rows, ids.stream().mapToInt(i -> widthOf(i, o.maxImagePx())).toArray(),
                Set.of(0), pics, null, true, Map.of(), Map.of(answer, "answer"), ids, client, choices);
    }

    /** For the client, who reads dates the way of the language of the file. */
    static String day(long ms, Labels l) {
        return ms <= 0 ? "" : java.time.format.DateTimeFormatter.ofPattern(l.t("date")).withZone(java.time.ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms));
    }

    static String day(String typed, Labels l) {
        try {
            return java.time.LocalDate.parse(typed).format(java.time.format.DateTimeFormatter.ofPattern(l.t("date")));
        } catch (java.time.format.DateTimeParseException e) {
            return typed;
        }
    }

    /** What stands in the cell of the k-th picture; the picture itself goes to {@code pics}. */
    private static Object image(ProjectData d, ProjectData.QaRef q, List<QaItem.QaImage> ims, int k, int row, int firstImg, Options o, List<Xlsx.Picture> pics) {
        if (k >= ims.size()) {
            return "";
        }
        QaItem.QaImage im = ims.get(k);
        String cap = caption(im, o.labels()) + (im.desc().isEmpty() ? "" : " - " + im.desc());
        String link = o.imageLink() == null ? null : o.imageLink().apply(q, im.name());
        if (link != null && !link.isEmpty()) {
            return new Formula("HYPERLINK(\"" + link.replace("\"", "") + "\",\"" + cap.replace("\"", "'") + "\")", cap, CellTone.LINK);
        }
        Xlsx.Picture p = o.images() ? picture(imageBytes(d, q, im.name(), o), row, firstImg + k, o.maxImagePx(), o.maxImagePx() * 2 / 3, 34) : null;
        if (p != null) {
            pics.add(o.design() == null || !o.forClient() ? p : new Xlsx.Picture(p.row(), p.col(), p.data(), p.ext(), p.widthPx(), p.heightPx(), p.offsetYPx(), true));
        }
        return StyledCell.of(cap, CellTone.WRAP);
    }

    /** One block per Q&A: title, question, details, each step with its caption, description and screenshot, answer box. */
    static Table qaDetail(ProjectData d, List<String> letters, String name, Options o) {
        List<List<Object>> rows = new ArrayList<>();
        List<Xlsx.Picture> pics = new ArrayList<>();
        Map<Integer, Integer> heights = new LinkedHashMap<>();
        int imgW = Math.max(480, o.maxImagePx() * 2);
        Labels lb = o.labels();
        Map<String, Integer> no = Questions.numbers(d);
        for (ProjectData.QaRef q : qaOf(d, letters, null, o)) {
            QaItem it = q.item();
            ProjectData.Row r = d.row(q.rowId());
            String where = r == null ? "" : r.method + " " + r.path + (r.branch.isEmpty() ? "" : " · " + r.branch);
            String head = o.plain() ? r == null || r.branch.isEmpty() ? "" : " · " + r.branch : " · " + d.config().accountDisplay(q.letter()) + " · " + where;
            rows.add(List.of("", StyledCell.of(title(it, no, lb) + " · " + it.code() + head, CellTone.TITLE)));
            heights.put(rows.size() - 1, 26);
            rows.add(List.of("", StyledCell.of(lb.t(it.kind() == QaItem.Kind.INFO ? "detail.note" : "detail.ask"), CellTone.BOLD), question(it, o)));
            if (o.plain()) {
                if (!it.due().isEmpty()) {
                    rows.add(List.of("", StyledCell.of(lb.t("detail.more"), CellTone.BOLD), lb.t("detail.due", day(it.due(), lb))));
                }
            } else {
                rows.add(List.of("", StyledCell.of(lb.t("detail.more"), CellTone.BOLD), lb.t("detail.severity", lb.of(it.severity())) + " · "
                    + lb.t("detail.askto", lb.of(it.askTo())) + (it.due().isEmpty() ? "" : " · " + lb.t("detail.due", it.due())) + " · "
                    + lb.t("detail.status", lb.of(it.status())) + " · " + lb.t("detail.by", it.by(), ProjectStore.time(it.atMs()))));
            }
            if (!o.images() && o.imageLink() != null) {
                for (QaItem.QaImage im : it.orderedImages()) {
                    String link = o.imageLink().apply(q, im.name());
                    rows.add(List.of("", StyledCell.of(caption(im, lb), CellTone.BOLD), link == null || link.isEmpty()
                            ? StyledCell.of(im.desc(), CellTone.WRAP)
                            : new Formula("HYPERLINK(\"" + link.replace("\"", "") + "\",\"" + (im.desc().isEmpty() ? lb.t("detail.view") : im.desc())
                                    .replace("\"", "'") + "\")", im.desc(), CellTone.LINK)));
                }
            }
            if (o.images()) {
                for (QaItem.QaImage im : it.orderedImages()) {
                    rows.add(List.of("", StyledCell.of(caption(im, lb), CellTone.BOLD), StyledCell.of(im.desc(), CellTone.WRAP)));
                    Xlsx.Picture p = picture(imageBytes(d, q, im.name(), o), rows.size(), 2, imgW, imgW * 3 / 4, 4);
                    rows.add(List.of("", ""));
                    if (p != null) {
                        pics.add(new Xlsx.Picture(rows.size() - 1, 2, p.data(), p.ext(), p.widthPx(), p.heightPx(), 4));
                    }
                }
            }
            List<Object> ans = new ArrayList<>(List.of(it.id(), StyledCell.of(lb.t("col.Q_ANSWER"), CellTone.QA_PURPLE),
                    StyledCell.of(it.answer(), CellTone.WRAP)));
            rows.add(ans);
            heights.put(rows.size() - 1, 60);
            if (!said(it, o).isEmpty()) {
                rows.add(List.of("", StyledCell.of(lb.t("col.Q_THREAD"), CellTone.BOLD), StyledCell.of(thread(it, o), CellTone.WRAP)));
            }
            rows.add(List.of());
        }
        if (rows.isEmpty()) {
            rows.add(List.of("", lb.t("detail.none")));
        }
        Map<Integer, String> editable = new LinkedHashMap<>();
        editable.put(2, "answer-detail");
        return new Table(name, SheetDef.Type.QA_DETAIL, List.of(), rows, new int[] {4, 22, Math.max(90, imgW / 7 + 4)}, Set.of(0),
                pics, null, false, heights, editable, List.of());
    }
}
