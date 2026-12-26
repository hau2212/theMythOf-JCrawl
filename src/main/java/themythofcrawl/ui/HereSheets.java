package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import themythofcrawl.app.Compare;
import themythofcrawl.app.Engine;
import themythofcrawl.collab.InventoryCatalog;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.PushList;
import themythofcrawl.excel.TargetList;
import themythofcrawl.export.AccountSheets;
import themythofcrawl.export.Given;
import themythofcrawl.export.Labels;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.project.SheetDef.Type;
import themythofcrawl.server.Reconcile;
import themythofcrawl.server.RoundStore;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingConfig;

/**
 * V_16.20: the sheets of what is open on this computer, for the files. What they are about is taken on the EDT and stays as it was at that moment;
 * the rows are worked out in the background when a file needs them, each sheet once.
 */
final class HereSheets implements Given.Source {
    private final Engine engine;
    private final List<ApiGroup> groups, all;
    private final List<Engine.BugRow> bugs;
    private final List<themythofcrawl.place.PlacementBook.Record> places;
    private final List<themythofcrawl.place.PlacementBook.Event> moves;
    private final TargetList list;
    private final String format;
    private final boolean copied;
    private final TrackingConfig round;
    private final List<ServerItem> items;
    private final Reconcile.Result result;
    private final List<RoundStore.Change> changes;
    private final Compare.View compare;
    private final Map<String, String> branches;
    private final List<PushList.Item> push;
    private final String index;
    private final ListPage.Shown listed;
    private final themythofcrawl.export.DaySheets.About day;
    private final Map<Type, Given> made = new HashMap<>();
    private final Map<Labels, Given> table = new HashMap<>();
    private Map<Type, Given> ofRound;
    private AccessMatrix matrix;
    private List<InventoryCatalog.InventoryRow> inventory;

    HereSheets(MainPanel ui) {
        engine = ui.engine;
        engine.numbers().look();                // an API that was caught a moment ago has its number in the file too
        groups = engine.groups();
        all = new ArrayList<>(groups);
        all.addAll(engine.hiddenGroups());
        bugs = engine.bugRows();
        places = engine.book().records();
        moves = engine.book().log();
        list = engine.targets();
        format = engine.config().copyFormat;
        copied = engine.config().excelPositionCopyFormat;
        round = ui.tracking.config();
        items = ui.tracking.items();
        result = ui.tracking.result();
        changes = ui.tracking.changes();
        compare = ui.compare.view();
        branches = Map.copyOf(ui.comparePage.branches);
        push = ui.pushList.items();
        index = ui.autoPush.index();
        listed = ui.listPage.asShown();
        day = ui.project.ready() ? day(ui) : null;
    }

    /** What the report of a day needs that is not in the project. */
    private themythofcrawl.export.DaySheets.About day(MainPanel ui) {
        java.time.LocalDate of = ui.exportPage.day();
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        long from = of.atStartOfDay(zone).toInstant().toEpochMilli(), to = of.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        java.util.function.LongPredicate in = at -> at >= from && at < to;
        Map<String, Integer> todo = new java.util.LinkedHashMap<>();
        int[] n = ui.inbox.counts();
        for (int i = 0; i < n.length; i++) {
            todo.put(ui.inbox.kinds().get(i).title(), n[i]);
        }
        int marked = (int) bugs.stream().filter(b -> in.test(b.bug().atMs())).count();
        int wrote = ui.tracking.writes.log().all().stream().filter(b -> b.of().isEmpty()).mapToInt(b -> (int) b.lines().stream().filter(l -> l.state() == themythofcrawl.server.WriteLog.State.DONE && in.test(l.at())).count()).sum();
        int came = items.isEmpty() ? -1 : (int) items.stream().filter(i -> in.test(ServerFacts.ms(i.time()))).count();
        return new themythofcrawl.export.DaySheets.About(of, themythofcrawl.export.DayBook.of(ui.project.store().dir()), todo, marked, wrote, came);
    }

    @Override
    public themythofcrawl.export.DaySheets.About day() {
        return day;
    }

    /** What a sheet is made from besides the project: it may be another the next time although the project says the same. */
    private enum From {
        BUGS, TARGETS, SERVER, COMPARE, PUSH, LISTED, DAY;

        static From of(Type t) {
            return switch (t) {
                case BUGS -> BUGS;
                case COVERAGE, HITS, OUTSIDE, R_FILE -> TARGETS;
                case R_OVER, R_LIST, R_PEOPLE, R_BRANCH, R_MISSING, R_ONLY, R_DIFF, R_VULN, R_UNNAMED, R_HISTORY, R_CHANGES -> SERVER;
                case COMPARE -> COMPARE;
                case PUSH -> PUSH;
                case LISTED -> LISTED;
                case DAY, DAY_NEW, DAY_RESULTS, DAY_ASKS, DAY_TODO -> DAY;
                default -> null;
            };
        }

        Object sign(MainPanel ui) {
            return switch (this) {
                case BUGS -> ui.engine.bugRows().hashCode();
                case TARGETS -> System.identityHashCode(ui.engine.targets());
                case SERVER -> List.of(System.identityHashCode(ui.tracking.items()), System.identityHashCode(ui.tracking.result()));
                case COMPARE -> List.of(System.identityHashCode(ui.compare.view()), ui.comparePage.branches.hashCode());
                case PUSH -> ui.pushList.items().hashCode();
                case LISTED -> ui.listPage.sign();
                case DAY -> List.of(ui.exportPage.day(), java.util.Arrays.hashCode(ui.inbox.counts()));
            };
        }
    }

    /** To be kept with a file that is open, for {@link #moved}. EDT. */
    static Map<Object, Object> signs(MainPanel ui) {
        Map<Object, Object> m = new HashMap<>();
        for (From f : From.values()) {
            m.put(f, f.sign(ui));
        }
        return m;
    }

    /** A sheet of this file would have other rows now than when these were taken. EDT. */
    static boolean moved(MainPanel ui, Map<Object, Object> was, themythofcrawl.export.ExportSpec sp) {
        return sp.sheets().stream().filter(themythofcrawl.export.ExportSpec.Sheet::on).map(s -> From.of(s.type())).filter(java.util.Objects::nonNull).distinct()
                .anyMatch(f -> !f.sign(ui).equals(was.get(f)));
    }

    /** What may be different the next time although the project says the same. EDT. */
    static List<Object> state(MainPanel ui) {
        return List.of(System.identityHashCode(ui.tracking.items()), System.identityHashCode(ui.tracking.result()), System.identityHashCode(ui.compare.view()),
                ui.pushList.items().hashCode(), ui.comparePage.branches.hashCode(), System.identityHashCode(ui.engine.targets()), ui.listPage.sign(),
                ui.exportPage.day(), ui.exportPage.form.desk.spec().ofDay() ? java.util.Arrays.hashCode(ui.inbox.counts()) : 0);
    }

    @Override
    public String round() {
        return items.isEmpty() ? "" : round.round();
    }

    @Override
    public String why(Type t) {
        return switch (t) {
            case BUGS -> bugs.isEmpty() ? "Chưa đánh dấu lỗi nào." : "";
            case COVERAGE, HITS, OUTSIDE -> list == null || list.size() == 0 ? "Chưa nạp file chuẩn." : "";
            case PLACES -> places.isEmpty() ? "Chưa có API nào giữ chỗ." : "";
            case PLACE_LOG -> moves.isEmpty() ? "Chưa chuyển hay xóa API nào." : "";
            case R_FILE -> items.isEmpty() ? NO_ROUND : list == null ? "Chưa nạp file chuẩn." : "";
            case R_MISSING, R_ONLY, R_DIFF -> items.isEmpty() ? NO_ROUND : result == null ? "Chưa so round với JCrawl." : "";
            case R_OVER, R_LIST, R_PEOPLE, R_BRANCH, R_VULN, R_UNNAMED, R_HISTORY, R_CHANGES -> items.isEmpty() ? NO_ROUND : "";
            case COMPARE -> compare == null ? "Mở trang Đối chiếu một lần để có số liệu." : "";
            case PUSH -> push.isEmpty() ? "Danh sách đẩy đang trống." : "";
            case LISTED -> listed == null ? "Mở trang Danh sách API một lần để có bảng này." : "";
            default -> "";
        };
    }

    private static final String NO_ROUND = "Chưa lấy round nào từ server.";

    @Override
    public synchronized Given of(Type t, Labels words) {
        if (t == Type.LISTED && listed != null) {
            return table.computeIfAbsent(words, listed::given);
        }
        if (!made.containsKey(t)) {
            made.put(t, why(t).isEmpty() ? make(t) : null);
        }
        return made.get(t);
    }

    private Given make(Type t) {
        return switch (t) {
            case APIS -> AccountSheets.apis(all, g -> engine.copyLabel(g, false), engine.numbers()::of);
            case ROLE -> AccountSheets.roles(all);
            case COVERAGE -> AccountSheets.coverage(list, all, format, copied, engine.hits());
            case HITS -> AccountSheets.hits(list, engine.hits());
            case OUTSIDE -> AccountSheets.outside(all, g -> engine.copyLabel(g, false), engine.numbers()::of);
            case PLACES -> AccountSheets.places(engine.book(), places);
            case PLACE_LOG -> AccountSheets.placeLog(engine.book(), moves);
            case BUGS -> AccountSheets.bugs(bugs);
            case ACCESS -> AccountSheets.access(matrix());
            case MATRIX -> AccountSheets.matrix(matrix());
            case INVENTORY -> AccountSheets.inventory(inventory());
            case CRUD -> AccountSheets.crud(inventory());
            case R_OVER, R_LIST, R_PEOPLE, R_BRANCH, R_FILE, R_MISSING, R_ONLY, R_DIFF, R_VULN, R_UNNAMED, R_HISTORY, R_CHANGES -> roundSheets().get(t);
            case COMPARE -> ServerSheets.compare(compare, branches);
            case PUSH -> ServerSheets.push(push, engine, index);
            default -> null;
        };
    }

    private Map<Type, Given> roundSheets() {
        if (ofRound == null) {
            ofRound = new EnumMap<>(RoundSheets.of(round, items, result, changes, engine));
        }
        return ofRound;
    }

    private AccessMatrix matrix() {
        if (matrix == null) {
            matrix = AccessMatrix.look(engine, groups);
        }
        return matrix;
    }

    private List<InventoryCatalog.InventoryRow> inventory() {
        if (inventory == null) {
            inventory = engine.inventoryCatalog().synthesize(engine, InventoryCatalog.ViewContext.TIMELINE, null, null, null);
        }
        return inventory;
    }
}
