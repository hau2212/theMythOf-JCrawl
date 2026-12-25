package themythofcrawl.export;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.SheetDef;

/**
 * V_16.18: how one file is to look: who reads it, in which language, which sheets, which columns in which order under which names. It says nothing
 * about what was changed by hand in it, that is {@link ExportEdits}. Never changed, every {@code with} is a new one.
 *
 * @param lang    "vi" or "en"
 * @param letters the web accounts, empty = all there are
 */
public record ExportSpec(String id, String name, Reader reader, String lang, ProjectWorkbook.Pictures pictures, int px, List<String> letters, List<Sheet> sheets) {
    public enum Reader {
        CLIENT, TEAM
    }

    /**
     * @param vi   its name in a Vietnamese file, "" = the usual one
     * @param cols   all columns the user has seen for it: one that is missing here came with a later version and waits to be looked at
     * @param frozen V_16.19: so many of {@code cols}, those that are not shown among them, stay at the left
     */
    public record Sheet(String id, SheetDef.Type type, String vi, String en, String account, String filter, boolean on, List<Col> cols, int frozen) {
        public Sheet(String id, SheetDef.Type type, String vi, String en, String account, String filter, boolean on, List<Col> cols) {
            this(id, type, vi, en, account, filter, on, cols, 0);
        }

        public Sheet {
            frozen = Math.clamp(frozen, 0, cols.size());
            vi = Text.nz(vi).strip();
            en = Text.nz(en).strip();
            account = Text.nz(account);
            filter = Text.nz(filter);
            cols = List.copyOf(cols);
        }

        public String own(Labels l) {
            return l == Labels.EN ? en : vi;
        }

        public String called(Labels l) {
            return own(l).isEmpty() ? l.t("sheet." + type.name()) : own(l);
        }

        public Col col(String colId) {
            return cols.stream().filter(c -> c.id().equals(colId)).findFirst().orElse(null);
        }

        public Sheet on(boolean yes) {
            return new Sheet(id, type, vi, en, account, filter, yes, cols, frozen);
        }

        public Sheet named(String v, String e) {
            return new Sheet(id, type, v, e, account, filter, on, cols, frozen);
        }

        public Sheet cols(List<Col> c) {
            return new Sheet(id, type, vi, en, account, filter, on, c, frozen);
        }

        /** @param upTo the last column that stays at the left, null = none does */
        public Sheet frozen(String upTo) {
            return new Sheet(id, type, vi, en, account, filter, on, cols, 1 + cols.stream().map(Col::id).toList().indexOf(upTo));
        }

        private Sheet frozen(int n) {
            return new Sheet(id, type, vi, en, account, filter, on, cols, n);
        }

        /** One more column behind {@code after}, null = at the end. */
        public Sheet plus(Col c, String after) {
            List<Col> l = new ArrayList<>(cols);
            int at = after == null ? -1 : l.stream().map(Col::id).toList().indexOf(after);
            l.add(at < 0 ? l.size() : at + 1, c);
            return cols(l).frozen(at >= 0 && at + 1 < frozen ? frozen + 1 : frozen);
        }

        public Sheet minus(String colId) {
            int at = cols.stream().map(Col::id).toList().indexOf(colId);
            return at < 0 ? this : cols(cols.stream().filter(c -> !c.id().equals(colId)).toList()).frozen(at < frozen ? frozen - 1 : frozen);
        }

        /** The same column, changed; one that was not here yet goes to the end. */
        public Sheet col(Col c) {
            List<Col> l = new ArrayList<>(cols);
            for (int i = 0; i < l.size(); i++) {
                if (l.get(i).id().equals(c.id())) {
                    l.set(i, c);
                    return cols(l);
                }
            }
            l.add(c);
            return cols(l);
        }

        SheetDef def(Labels l) {
            return new SheetDef(id, called(l), type, account, filter, "", on);
        }
    }

    /**
     * @param vi    heading in a Vietnamese file, "" = the usual one
     * @param width as Excel counts, 0 = the usual one
     * @param sure  the user has said yes to a column that is not for the client
     * @param text  what stands in every row of a column somebody added
     * @param open  the client can type into it (an added column)
     */
    public record Col(String id, String vi, String en, int width, boolean on, boolean sure, String text, boolean open) {
        public Col {
            vi = Text.nz(vi).strip();
            en = Text.nz(en).strip();
            text = Text.nz(text);
        }

        public static Col of(String id, boolean on) {
            return new Col(id, "", "", 0, on, false, "", false);
        }

        public boolean added() {
            return id.startsWith(Columns.OWN);
        }

        public String own(Labels l) {
            return l == Labels.EN ? en : vi;
        }

        public String called(Labels l) {
            return !own(l).isEmpty() ? own(l) : added() ? !vi.isEmpty() ? vi : en : l.t("col." + id);
        }

        public Col on(boolean yes) {
            return new Col(id, vi, en, width, yes, sure, text, open);
        }

        public Col sure(boolean yes) {
            return new Col(id, vi, en, width, on, yes, text, open);
        }

        public Col named(String v, String e) {
            return new Col(id, v, e, width, on, sure, text, open);
        }

        public Col width(int w) {
            return new Col(id, vi, en, w, on, sure, text, open);
        }

        public Col holds(String all, boolean typed) {
            return new Col(id, vi, en, width, on, sure, all, typed);
        }
    }

    /** What the user has said about a column. */
    public enum Stand {
        IN, NEW, OUT, INTERNAL
    }

    public ExportSpec {
        letters = List.copyOf(letters);
        sheets = List.copyOf(sheets);
        reader = reader == null ? Reader.TEAM : reader;
        pictures = pictures == null ? ProjectWorkbook.Pictures.IN_ROW : pictures;
        if (reader == Reader.CLIENT && pictures == ProjectWorkbook.Pictures.LINK) {
            pictures = ProjectWorkbook.Pictures.OWN_SHEET;       // V_16.19: a link leads to the picture as it was taken, with nothing covered
        }
        px = Math.clamp(px, 80, 1600);
    }

    public Labels labels() {
        return Labels.of(lang);
    }

    public boolean client() {
        return reader == Reader.CLIENT;
    }

    public Sheet sheet(String sheetId) {
        return sheets.stream().filter(s -> s.id().equals(sheetId)).findFirst().orElse(null);
    }

    public Stand stand(Sheet s, String colId) {
        Col c = s.col(colId);
        boolean own = client() && Columns.internal(colId);
        return c != null && c.on() && (!own || c.sure()) ? Stand.IN : own ? Stand.INTERNAL : c == null ? Stand.NEW : Stand.OUT;
    }

    /** All columns of a sheet: those the user has seen in their order, then the new ones. */
    public List<String> all(Sheet s) {
        Set<String> l = new LinkedHashSet<>();
        s.cols().forEach(c -> l.add(c.id()));
        l.addAll(Columns.of(s.type()));
        return List.copyOf(l);
    }

    /** The columns the file has, in their order. */
    public List<Col> shown(Sheet s) {
        return s.cols().stream().filter(c -> stand(s, c.id()) == Stand.IN).toList();
    }

    // ------------------------------------------------------------------ changing
    public ExportSpec named(String newId, String n) {
        return new ExportSpec(newId, n, reader, lang, pictures, px, letters, sheets);
    }

    public ExportSpec lang(String l) {
        return new ExportSpec(id, name, reader, l, pictures, px, letters, sheets);
    }

    public ExportSpec pictures(ProjectWorkbook.Pictures p, int size) {
        return new ExportSpec(id, name, reader, lang, p, size, letters, sheets);
    }

    public ExportSpec letters(List<String> l) {
        return new ExportSpec(id, name, reader, lang, pictures, px, l, sheets);
    }

    public ExportSpec sheets(List<Sheet> s) {
        return new ExportSpec(id, name, reader, lang, pictures, px, letters, s);
    }

    public ExportSpec sheet(String sheetId, UnaryOperator<Sheet> change) {
        return sheets(sheets.stream().map(s -> s.id().equals(sheetId) ? change.apply(s) : s).toList());
    }

    /** Moves a column to just before another one, {@code before} null = to the end. */
    public ExportSpec move(String sheetId, String colId, String before) {
        return sheet(sheetId, s -> {
            Col c = s.col(colId);
            if (c == null || colId.equals(before)) {
                return s;
            }
            List<Col> l = new ArrayList<>(s.cols());
            l.remove(c);
            int at = before == null ? -1 : l.stream().map(Col::id).toList().indexOf(before);
            l.add(at < 0 ? l.size() : at, c);
            return s.cols(l);
        });
    }

    // ------------------------------------------------------------------ those that are there from the start
    public static final String ASK = "khach-hoi-dap", REPORT = "khach-bao-cao", TEAM = "noi-bo", TEAM_ASK = "noi-bo-hoi-dap";

    private static Sheet sheet(SheetDef.Type t, boolean on, List<Col> cols) {
        SheetDef d = SheetDef.of(t);
        List<Col> l = new ArrayList<>(cols);
        for (String id : Columns.of(t)) {
            if (l.stream().noneMatch(c -> c.id().equals(id))) {
                l.add(Col.of(id, false));
            }
        }
        return new Sheet(d.id(), t, "", "", d.account(), "", on, l);
    }

    private static List<Col> on(String... ids) {
        List<Col> l = new ArrayList<>();
        for (String id : ids) {
            l.add(Col.of(id, true));
        }
        return l;
    }

    private static final Col FUNCTION = Col.of(Columns.Q_BRANCH, true).named("Chức năng", "Function");

    private static List<Sheet> forClient(Set<SheetDef.Type> on) {
        List<Col> api = on(Columns.STT, Columns.METHOD, Columns.PATH, Columns.BRANCH, Columns.ACCOUNTS, Columns.NOTE);
        List<Col> asked = on(Columns.Q_NO);
        asked.add(FUNCTION);
        asked.addAll(on(Columns.Q_QUESTION, Columns.Q_IMAGES, Columns.Q_ANSWER, Columns.Q_ANSWERED_BY, Columns.Q_ANSWERED_AT));
        List<Sheet> l = new ArrayList<>();
        for (SheetDef.Type t : List.of(SheetDef.Type.OVERVIEW, SheetDef.Type.SUMMARY, SheetDef.Type.ACCOUNT, SheetDef.Type.DIFF, SheetDef.Type.QA, SheetDef.Type.QA_DETAIL, SheetDef.Type.BAC,
                SheetDef.Type.ONLY)) {
            l.add(sheet(t, on.contains(t), switch (t) {
                case QA -> asked;
                case BAC -> on(Columns.STT, Columns.METHOD, Columns.PATH, Columns.BRANCH, Columns.ACCOUNTS, Columns.VERDICT);
                case OVERVIEW, QA_DETAIL -> List.<Col>of();
                default -> api;
            }));
        }
        return l;
    }

    /** One more sheet, with the columns a sheet like it has in this file, or else the usual ones for this reader. */
    public Sheet fresh(SheetDef.Type t, String account, String filter, String vi, String en) {
        List<String> can = Columns.of(t);
        List<Col> cols = sheets.stream().filter(s -> s.type() == t || Columns.of(s.type()) == can && !can.isEmpty() && t != SheetDef.Type.INFO).map(Sheet::cols).findFirst().orElse(null);
        if (cols == null) {
            cols = client() ? forClient(Set.of()).stream().filter(s -> Columns.of(s.type()) == can || s.type() == t).map(Sheet::cols).findFirst().orElse(List.of())
                    : can == Columns.ALL ? of(Columns.presets().get(0)) : t == SheetDef.Type.QA || t == SheetDef.Type.INFO ? questions() : can.stream().map(id -> Col.of(id, true)).toList();
        }
        return new Sheet("sh-" + java.util.UUID.randomUUID().toString().substring(0, 8), t, vi, en, account, filter, true, cols.stream().filter(c -> !c.added()).toList());
    }

    /** What the client reads and answers: the questions and nothing of the team. */
    public static ExportSpec ask() {
        ExportSpec s = new ExportSpec(ASK, "Hỏi đáp", Reader.CLIENT, "vi", ProjectWorkbook.Pictures.OWN_SHEET, 480, List.of(), forClient(Set.of(SheetDef.Type.QA)));
        return s.sheet("qa", q -> q.named("Hỏi đáp", "Questions"));
    }

    public static ExportSpec report() {
        ExportSpec s = new ExportSpec(REPORT, "Báo cáo", Reader.CLIENT, "vi", ProjectWorkbook.Pictures.OWN_SHEET, 480, List.of(),
                forClient(Set.of(SheetDef.Type.OVERVIEW, SheetDef.Type.SUMMARY, SheetDef.Type.ACCOUNT, SheetDef.Type.DIFF, SheetDef.Type.QA)));
        return s.sheet("qa", q -> q.named("Hỏi đáp", "Questions"));
    }

    /** The questions for the team, with what was said among themselves. */
    public static ExportSpec teamAsk() {
        List<Sheet> l = new ArrayList<>();
        for (SheetDef.Type t : List.of(SheetDef.Type.QA, SheetDef.Type.INFO, SheetDef.Type.QA_DETAIL)) {
            l.add(sheet(t, true, t == SheetDef.Type.QA_DETAIL ? List.of() : questions()));
        }
        l.add(sheet(SheetDef.Type.OVERVIEW, false, List.of()));
        l.add(sheet(SheetDef.Type.SUMMARY, false, of(Columns.presets().get(0))));
        return new ExportSpec(TEAM_ASK, "Hỏi đáp", Reader.TEAM, "vi", ProjectWorkbook.Pictures.IN_ROW, 320, List.of(), l);
    }

    /** As V_16.17 had them. */
    private static List<Col> questions() {
        return Columns.of(SheetDef.Type.QA).stream().map(id -> Col.of(id, !id.equals(Columns.Q_API) && !id.equals(Columns.Q_STATE))).toList();
    }

    private static List<Col> of(ProjectConfig.Profile p) {
        List<Col> l = new ArrayList<>();
        for (ProjectConfig.Col c : p.cols()) {
            l.add(Col.of(c.id(), c.visible()).named(c.header(), ""));
        }
        return l;
    }

    /** The report of the project with the sheets and columns the project says. */
    public static ExportSpec team(ProjectConfig cfg) {
        ProjectConfig.Profile usual = cfg.profile(cfg.activeProfile);
        List<Sheet> l = new ArrayList<>();
        for (SheetDef d : cfg.sheets) {
            if (!d.type().shared()) {
                continue;
            }
            List<Col> cols = switch (d.type()) {
                case SUMMARY, ACCOUNT, DIFF, ONLY, FILTER -> {
                    List<Col> c = new ArrayList<>(of(d.profile().isEmpty() ? usual : cfg.profile(d.profile())));
                    if (d.type() == SheetDef.Type.ONLY) {      // always with where a row is from: that is what the sheet is about
                        c.replaceAll(x -> x.id().equals(Columns.SOURCE) ? x.on(true) : x);
                        if (c.stream().noneMatch(x -> x.id().equals(Columns.SOURCE))) {
                            c.add(Col.of(Columns.SOURCE, true));
                        }
                    }
                    yield c;
                }
                case QA, INFO -> questions();
                case BAC, LOG -> Columns.of(d.type()).stream().map(id -> Col.of(id, true)).toList();
                default -> List.of();
            };
            l.add(new Sheet(d.id(), d.type(), d.name(), d.name().equals(d.type().label) ? "" : d.name(), d.account(), d.filter(), d.enabled(), cols));
        }
        return new ExportSpec(TEAM, "Báo cáo dự án", Reader.TEAM, "vi", ProjectWorkbook.Pictures.IN_ROW, 320, List.of(), l);
    }

    /** The other way: the sheets and columns of this report become those of the project, its shared file and its Google Sheet. */
    public void into(ProjectConfig cfg) {
        Map<String, List<ProjectConfig.Col>> looks = new LinkedHashMap<>();
        Map<String, Integer> often = new LinkedHashMap<>();
        for (Sheet s : sheets) {
            if (s.type().shared() && Columns.of(s.type()) == Columns.ALL) {
                looks.put(s.id(), s.cols().stream().filter(c -> !c.added()).map(c -> new ProjectConfig.Col(c.id(), c.vi(), c.on())).toList());
                often.merge(key(looks.get(s.id()), s.type()), 1, Integer::sum);
            }
        }
        String usual = often.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
        List<SheetDef> defs = new ArrayList<>();
        Map<String, String> named = new LinkedHashMap<>();
        for (Sheet s : sheets) {
            if (!s.type().shared()) {
                continue;                                    // the others have no record of it
            }
            List<ProjectConfig.Col> cols = looks.get(s.id());
            String profile = "";
            if (cols != null) {
                String k = key(cols, s.type());
                if (k.equals(usual)) {
                    put(cfg, cfg.activeProfile, cols);
                } else {
                    profile = named.computeIfAbsent(k, x -> free(cfg, "Cột của " + s.called(Labels.VI), named.values()));
                    put(cfg, profile, cols);
                }
            }
            defs.add(new SheetDef(s.id(), s.called(Labels.VI), s.type(), s.account(), s.filter(), profile, s.on()));
        }
        cfg.sheets.swap(defs);
    }

    private static String key(List<ProjectConfig.Col> cols, SheetDef.Type t) {
        StringBuilder x = new StringBuilder();
        cols.stream().filter(c -> t != SheetDef.Type.ONLY || !c.id().equals(Columns.SOURCE)).forEach(c -> x.append(c.id()).append('|').append(c.header()).append('|').append(c.visible()).append('\n'));
        return x.toString();
    }

    private static String free(ProjectConfig cfg, String name, java.util.Collection<String> now) {
        List<String> given = cfg.profiles.stream().map(ProjectConfig.Profile::name).toList();
        String n = name;
        for (int i = 2; now.contains(n) || n.equals(cfg.activeProfile) || given.contains(n) && Columns.presets().stream().map(ProjectConfig.Profile::name).toList().contains(n); i++) {
            n = name + " " + i;
        }
        return n;
    }

    private static void put(ProjectConfig cfg, String name, List<ProjectConfig.Col> cols) {
        ProjectConfig.Profile p = new ProjectConfig.Profile(name, cols);
        List<ProjectConfig.Profile> l = new ArrayList<>(cfg.profiles);
        int i = 0;
        while (i < l.size() && !l.get(i).name().equals(name)) {
            i++;
        }
        if (i < l.size()) {
            l.set(i, p);
        } else {
            l.add(p);
        }
        cfg.profiles.swap(l);
    }

    // ------------------------------------------------------------------ V_16.20: a design for every other file, all for the team
    public static final String FILES = "api-va-file-chuan", ACCESS = "phan-quyen", BUGS = "loi", ROUND = "round-server", COMPARE = "doi-chieu", PUSH = "danh-sach-day", LISTED = "danh-sach-dang-xem",
            ALL = "tat-ca", DAY = "cuoi-ngay";

    private static ExportSpec own(String id, String name, List<Sheet> sheets) {
        return new ExportSpec(id, name, Reader.TEAM, "vi", ProjectWorkbook.Pictures.IN_ROW, 320, List.of(), sheets);
    }

    private static Sheet whole(SheetDef.Type t, boolean on) {
        return sheet(t, on, t == SheetDef.Type.QA || t == SheetDef.Type.INFO ? questions() : Columns.of(t) == Columns.ALL ? of(Columns.presets().get(0)) : Columns.of(t).stream().map(c -> Col.of(c, true)).toList());
    }

    private static List<Sheet> whole(SheetDef.Type... of) {
        return java.util.Arrays.stream(of).map(t -> whole(t, true)).toList();
    }

    /** The files that were there before one could choose their columns, with the same sheets and columns as then; and the one with everything. */
    public static List<ExportSpec> ofThisComputer() {
        List<Sheet> round = new ArrayList<>(whole(SheetDef.Type.R_OVER, SheetDef.Type.R_LIST, SheetDef.Type.R_PEOPLE, SheetDef.Type.R_BRANCH, SheetDef.Type.R_FILE, SheetDef.Type.R_MISSING, SheetDef.Type.R_ONLY,
                SheetDef.Type.R_DIFF, SheetDef.Type.R_VULN, SheetDef.Type.R_UNNAMED, SheetDef.Type.R_HISTORY, SheetDef.Type.R_CHANGES));
        round.set(0, round.get(0).named("Tổng quan", "Overview"));
        List<Sheet> all = new ArrayList<>();
        Set<SheetDef.Type> off = Set.of(SheetDef.Type.BAC, SheetDef.Type.QA_DETAIL, SheetDef.Type.ROLE, SheetDef.Type.HITS, SheetDef.Type.OUTSIDE, SheetDef.Type.APIS, SheetDef.Type.PLACES, SheetDef.Type.PLACE_LOG,
                SheetDef.Type.CRUD, SheetDef.Type.R_PEOPLE, SheetDef.Type.R_BRANCH, SheetDef.Type.R_FILE, SheetDef.Type.R_VULN, SheetDef.Type.R_UNNAMED, SheetDef.Type.R_HISTORY, SheetDef.Type.R_CHANGES);
        for (SheetDef.Type t : List.of(SheetDef.Type.CONTENTS, SheetDef.Type.OVERVIEW, SheetDef.Type.SUMMARY, SheetDef.Type.ACCOUNT, SheetDef.Type.DIFF, SheetDef.Type.ONLY, SheetDef.Type.BAC, SheetDef.Type.ACCESS,
                SheetDef.Type.MATRIX, SheetDef.Type.ROLE, SheetDef.Type.BUGS, SheetDef.Type.QA, SheetDef.Type.QA_DETAIL, SheetDef.Type.INFO, SheetDef.Type.COVERAGE, SheetDef.Type.HITS, SheetDef.Type.OUTSIDE,
                SheetDef.Type.APIS, SheetDef.Type.PLACES, SheetDef.Type.PLACE_LOG, SheetDef.Type.INVENTORY, SheetDef.Type.CRUD, SheetDef.Type.R_OVER, SheetDef.Type.R_LIST, SheetDef.Type.R_MISSING,
                SheetDef.Type.R_ONLY, SheetDef.Type.R_DIFF, SheetDef.Type.R_PEOPLE, SheetDef.Type.R_BRANCH, SheetDef.Type.R_FILE, SheetDef.Type.R_VULN, SheetDef.Type.R_UNNAMED, SheetDef.Type.R_HISTORY,
                SheetDef.Type.R_CHANGES, SheetDef.Type.COMPARE, SheetDef.Type.PUSH, SheetDef.Type.PEOPLE, SheetDef.Type.LOG)) {
            all.add(whole(t, !off.contains(t)));
        }
        return List.of(own(ALL, "Tất cả báo cáo", all),
                own(FILES, "API và file chuẩn", whole(SheetDef.Type.PLACES, SheetDef.Type.PLACE_LOG, SheetDef.Type.COVERAGE, SheetDef.Type.HITS, SheetDef.Type.OUTSIDE, SheetDef.Type.APIS, SheetDef.Type.ROLE)),
                own(ACCESS, "Phân quyền", whole(SheetDef.Type.ACCESS, SheetDef.Type.MATRIX)), own(BUGS, "Lỗi đã đánh dấu", whole(SheetDef.Type.BUGS)), own(ROUND, "Round trên server", round),
                own(COMPARE, "Đối chiếu", whole(SheetDef.Type.COMPARE)), own(PUSH, "Danh sách đẩy", whole(SheetDef.Type.PUSH)), own(LISTED, "Danh sách API đang xem", whole(SheetDef.Type.LISTED)),
                own(DAY, "Báo cáo cuối ngày", whole(SheetDef.Type.DAY, SheetDef.Type.DAY_NEW, SheetDef.Type.DAY_RESULTS, SheetDef.Type.DAY_ASKS, SheetDef.Type.DAY_TODO)));
    }

    /** V_16.20: what is not as it was in the last file is shown. */
    public boolean news() {
        return sheets.stream().anyMatch(s -> s.on() && s.type() == SheetDef.Type.NEWS);
    }

    public ExportSpec news(boolean yes) {
        Sheet own = whole(SheetDef.Type.NEWS, true);
        if (yes && sheets.stream().noneMatch(s -> s.type() == SheetDef.Type.NEWS)) {
            List<Sheet> l = new ArrayList<>(sheets);
            l.add(!l.isEmpty() && l.get(0).type() == SheetDef.Type.CONTENTS ? 1 : 0, own);
            return sheets(l);
        }
        return sheets(sheets.stream().filter(s -> yes || !s.on(true).equals(own)).map(s -> s.type() == SheetDef.Type.NEWS ? s.on(yes) : s).toList());
    }

    /** The web accounts one picks change something in it. */
    public boolean ofAccounts() {
        return sheets.stream().anyMatch(s -> s.on() && (s.type().shared() || s.type().group == SheetDef.Type.Group.DAY));
    }

    /** V_16.20: it is the report of a day, see {@link DaySheets}. */
    public boolean ofDay() {
        return sheets.stream().anyMatch(s -> s.on() && s.type().group == SheetDef.Type.Group.DAY);
    }

    /** V_16.20: it has a sheet that says something else each time it is made, so that one can ask what is new in it. */
    public boolean canHaveNews() {
        return sheets.stream().anyMatch(s -> s.on() && ExportNews.compared(s.type()));
    }

    /** It needs nothing of a project: such a file can also be made of a workspace that is only in memory. */
    public boolean ofMemory() {
        return sheets.stream().noneMatch(s -> s.on() && (s.type().shared() || s.type() == SheetDef.Type.PEOPLE || s.type().group == SheetDef.Type.Group.DAY));
    }

    // ------------------------------------------------------------------ kept
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("reader", reader.name());
        m.put("lang", lang);
        m.put("pictures", pictures.name());
        m.put("px", px);
        m.put("letters", letters);
        List<Object> ss = new ArrayList<>();
        for (Sheet s : sheets) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", s.id());
            x.put("type", s.type().name());
            put(x, "vi", s.vi());
            put(x, "en", s.en());
            put(x, "account", s.account());
            put(x, "filter", s.filter());
            x.put("on", s.on());
            List<Object> cs = new ArrayList<>();
            for (Col c : s.cols()) {
                Map<String, Object> y = new LinkedHashMap<>();
                y.put("id", c.id());
                y.put("on", c.on());
                put(y, "vi", c.vi());
                put(y, "en", c.en());
                put(y, "text", c.text());
                if (c.width() > 0) {
                    y.put("width", c.width());
                }
                if (c.sure()) {
                    y.put("sure", true);
                }
                if (c.open()) {
                    y.put("open", true);
                }
                cs.add(y);
            }
            x.put("cols", cs);
            if (s.frozen() > 0) {
                x.put("frozen", s.frozen());
            }
            ss.add(x);
        }
        m.put("sheets", ss);
        return m;
    }

    private static void put(Map<String, Object> m, String k, String v) {
        if (!v.isEmpty()) {
            m.put(k, v);
        }
    }

    /** Null = it cannot be read; a sheet of a kind this version does not know is left out. */
    @SuppressWarnings("unchecked")
    public static ExportSpec fromMap(Map<String, Object> m) {
        String id = Json.str(m, "id", "");
        if (id.isBlank()) {
            return null;
        }
        List<Sheet> sheets = new ArrayList<>();
        for (Object o : Json.list(m, "sheets")) {
            if (!(o instanceof Map<?, ?> raw)) {
                continue;
            }
            Map<String, Object> x = (Map<String, Object>) raw;
            SheetDef.Type t = pick(SheetDef.Type.class, Json.str(x, "type", ""), null);
            if (t == null || Json.str(x, "id", "").isEmpty()) {
                continue;
            }
            List<Col> cols = new ArrayList<>();
            for (Object c : Json.list(x, "cols")) {
                if (c instanceof Map<?, ?> r) {
                    Map<String, Object> y = (Map<String, Object>) r;
                    String col = Json.str(y, "id", "");
                    if (!col.isEmpty() && cols.stream().noneMatch(k -> k.id().equals(col)) && (col.startsWith(Columns.OWN) || col.startsWith(Columns.ACC_PREFIX) || Columns.of(t).contains(col))) {
                        cols.add(new Col(col, Json.str(y, "vi", ""), Json.str(y, "en", ""), (int) Json.num(y, "width", 0), Json.bool(y, "on", false), Json.bool(y, "sure", false),
                                Json.str(y, "text", ""), Json.bool(y, "open", false)));
                    }
                }
            }
            sheets.add(new Sheet(Json.str(x, "id", ""), t, Json.str(x, "vi", ""), Json.str(x, "en", ""), Json.str(x, "account", ""), Json.str(x, "filter", ""), Json.bool(x, "on", true), cols,
                    (int) Json.num(x, "frozen", 0)));
        }
        List<String> letters = new ArrayList<>();
        Json.list(m, "letters").forEach(l -> letters.add(String.valueOf(l)));
        return new ExportSpec(id, Json.str(m, "name", id), pick(Reader.class, Json.str(m, "reader", ""), Reader.CLIENT), Json.str(m, "lang", "vi").toLowerCase(Locale.ROOT),
                pick(ProjectWorkbook.Pictures.class, Json.str(m, "pictures", ""), ProjectWorkbook.Pictures.OWN_SHEET), (int) Json.num(m, "px", 320), letters, sheets);
    }

    private static <E extends Enum<E>> E pick(Class<E> of, String name, E other) {
        for (E e : of.getEnumConstants()) {
            if (e.name().equals(name)) {
                return e;
            }
        }
        return other;
    }
}
