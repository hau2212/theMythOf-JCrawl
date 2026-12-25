package themythofcrawl.export;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import themythofcrawl.collab.InventoryCatalog;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.Audit;
import themythofcrawl.core.CopyFormat;
import themythofcrawl.core.Text;
import themythofcrawl.excel.HitLog;
import themythofcrawl.excel.NearMissIndex;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.place.Decisions;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.project.Columns;
import themythofcrawl.project.SheetDef.Type;

/** V_16.20: the sheets about the account that is open: its APIs, the standard file, the places, the findings, the access of the roles. */
public final class AccountSheets {
    private AccountSheets() {
    }

    /** The same API in every workspace of the project: a change made in the file of one account is not put on another API of the next. */
    public static String key(ApiGroup g) {
        String k = g.bookKey() == null ? g.method() + "|" + g.service().hostLabel() + "|" + Text.stripQuery(g.path()) : g.bookKey();
        return "api:" + k + (g.dupNo() > 1 ? " ~" + g.dupNo() : "");
    }

    private static Given of(Type t, Given.Rows rows, int... widths) {
        return rows.of(Columns.of(t), widths);
    }

    // ------------------------------------------------------------------ the APIs
    public static Given apis(Collection<ApiGroup> groups, Function<ApiGroup, String> label, Function<ApiGroup, String> number) {
        Given.Rows rows = new Given.Rows();
        for (ApiGroup g : Reports.byGid(groups)) {
            long done = g.results().stream().filter(r -> ResultState.finished(r.state())).count();
            rows.add(key(g), Reports.number(number, g), g.method(), Text.stripQuery(g.path()), g.branch(), g.host(), g.url(), g.origStatus(), Audit.summary(g), done + "/" + g.results().size(),
                    g.source(), g.created(), g.target() != null ? g.target().stt() : null, label != null ? label.apply(g) : null, g.copiedLabel() != null ? "Có" : null);
        }
        return of(Type.APIS, rows, 6, 9, 48, 44, 26, 70, 11, 40, 9, 9, 10, 12, 50, 9);
    }

    public static Given roles(Collection<ApiGroup> groups) {
        Given.Rows rows = new Given.Rows();
        for (ApiGroup g : Reports.byGid(groups)) {
            for (RoleResult r : g.results()) {
                Integer delta = r.length() != null && g.baseLength() != null ? r.length() - g.baseLength() : null;
                rows.add(key(g) + " / " + r.roleName(), rows.size() + 1, g.gid(), g.method(), Text.stripQuery(g.path()), g.branch(), r.roleName(), r.state(), r.status(), r.length(), delta,
                        r.elapsedMs(), Audit.badge(g, r));
            }
        }
        return of(Type.ROLE, rows, 6, 7, 9, 44, 40, 22, 12, 8, 10, 14, 14, 40);
    }

    // ------------------------------------------------------------------ the standard file
    private static String key(TargetEntry e) {
        return "file:" + e.methodLabel() + " " + e.path();
    }

    /**
     * Rows mirroring the user's file and what was found for each. The position keeps what the user wrote; when empty it is filled with where the API
     * was found, as 'STT. path' when positionAsCopy is on.
     */
    public static Given coverage(TargetList targets, Collection<ApiGroup> groups, String copyFormat, boolean positionAsCopy, HitLog hits) {
        Given.Rows rows = new Given.Rows();
        NearMissIndex near = new NearMissIndex(groups);
        for (Map.Entry<TargetEntry, List<ApiGroup>> en : Reports.coverage(targets, groups).entrySet()) {
            TargetEntry e = en.getKey();
            List<ApiGroup> found = en.getValue();
            ApiGroup first = found.isEmpty() ? null : found.get(0);
            List<String> positions = found.stream().map(ApiGroup::branch).distinct().toList();
            String copyLine = positions.isEmpty() ? null : CopyFormat.line(copyFormat, e.stt(), positions.get(0));
            String position = !e.position().isEmpty() ? e.position() : positionAsCopy && copyLine != null ? copyLine : positions.isEmpty() ? null : String.join("; ", positions);
            NearMissIndex.Suggestion s = found.isEmpty() ? near.suggest(e) : null;
            rows.add(key(e), e.stt(), e.methodLabel(), e.path(), position, found.isEmpty() ? "Chưa bắt" : "Đã bắt", found.size(),
                    found.isEmpty() ? null : String.join(", ", found.stream().map(g -> Text.apiLabel(g.gid())).toList()), first != null ? Text.stripQuery(first.path()) : null,
                    positions.isEmpty() ? null : String.join("; ", positions), first != null ? Audit.summary(first) : null, copyLine,
                    found.stream().anyMatch(g -> g.copiedLabel() != null) ? "Có" : null, s == null ? null : new Given.Say(Text.apiLabel(s.group().gid()) + " " + s.group().endpoint() + " (" + s.note() + ")"),
                    hits != null ? said(hits.cell(e)) : null, hits != null ? String.join("; ", hits.positions(e)) : null);
        }
        List<String> cols = Columns.of(Type.COVERAGE), heads = new ArrayList<>(targets == null ? List.of() : targets.headers());
        while (heads.size() < cols.size()) {
            heads.add("");
        }
        return rows.of(cols, heads, new int[] {6, 12, 48, 44, 12, 11, 10, 48, 44, 40, 50, 9, 60, 26, 60});
    }

    public static Given hits(TargetList targets, HitLog hits) {
        Given.Rows rows = new Given.Rows();
        for (TargetEntry e : targets == null || hits == null ? List.<TargetEntry>of() : targets.entries()) {
            for (HitLog.Event ev : hits.events(e)) {
                rows.add(key(e) + " / " + ev.n(), e.stt(), e.methodLabel(), e.path(), ev.n(), ev.time(), ev.result().label, ev.gid() != null ? Text.apiLabel(ev.gid()) : null, ev.method(),
                        ev.path(), ev.host(), ev.branch(), ev.filed(), ev.source(), said(ev.note()));
            }
        }
        return of(Type.HITS, rows, 8, 10, 44, 6, 17, 16, 8, 9, 48, 24, 44, 44, 9, 30);
    }

    /** Captured APIs that match no row of the Excel file. */
    public static Given outside(Collection<ApiGroup> groups, Function<ApiGroup, String> label, Function<ApiGroup, String> number) {
        Given.Rows rows = new Given.Rows();
        for (ApiGroup g : Reports.byGid(groups)) {
            if (g.target() == null) {
                rows.add(key(g), Reports.number(number, g), g.gid(), g.method(), Text.stripQuery(g.path()), g.branch(), g.host(), g.origStatus(), label != null ? label.apply(g) : null);
            }
        }
        return of(Type.OUTSIDE, rows, 6, 8, 9, 48, 44, 26, 11, 50);
    }

    // ------------------------------------------------------------------ the places
    /** Mostly words of JCrawl, in a column where somebody may have written as well. */
    private static Object said(String s) {
        return Text.blank(s) ? null : new Given.Say(s);
    }

    /** @param only those there were when the file was asked for */
    public static Given places(PlacementBook book, List<PlacementBook.Record> only) {
        Given.Rows rows = new Given.Rows();
        Set<PlacementBook.Record> in = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        in.addAll(only);
        Decisions.placeRows(book, 0, "").stream().filter(r -> in.contains(r.payload())).forEach(r -> rows.row("place:" + r.payload().method + " " + r.payload().host + " " + r.payload().path, r.cells()));
        return of(Type.PLACES, rows, 9, 48, 26, 44, 10, 18, 10, 9, 12, 16, 44, 12);
    }

    /** @param only the lines there were when the file was asked for */
    public static Given placeLog(PlacementBook book, List<PlacementBook.Event> only) {
        Given.Rows rows = new Given.Rows();
        int last = only.stream().mapToInt(PlacementBook.Event::id).max().orElse(0);
        Decisions.logRows(book, null, "").stream().filter(r -> r.payload().id() <= last).forEach(r -> {
            List<Object> l = new ArrayList<>(r.cells());
            l.set(l.size() - 1, said(String.valueOf(l.get(l.size() - 1))));
            rows.row("", l);
        });
        return of(Type.PLACE_LOG, rows, 6, 16, 28, 9, 9, 48, 40, 40, 50);
    }

    // ------------------------------------------------------------------ findings and access
    static String when(long ms) {
        return java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM").format(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()));
    }

    public static Given bugs(List<themythofcrawl.app.Engine.BugRow> all) {
        Given.Rows rows = new Given.Rows();
        for (themythofcrawl.app.Engine.BugRow r : all) {
            ApiGroup g = r.group();
            BugMark b = r.bug();
            rows.add("bug:" + b.id(), g.gid(), g.method(), g.service().hostLabel(), g.path(), g.branch(), b.type().label, b.type().code, b.severity().label, b.status().label, b.role(), b.note(),
                    b.by(), when(b.atMs()));
        }
        return of(Type.BUGS, rows, 8, 8, 22, 44, 30, 20, 26, 14, 14, 16, 50, 10, 18);
    }

    public static Given access(AccessMatrix m) {
        Given.Rows rows = new Given.Rows();
        List<List<Object>> cells = m.findingRows();
        for (int i = 0; i < cells.size(); i++) {
            AccessMatrix.Finding f = m.findings().get(i);
            rows.row("bac:" + f.method() + " " + f.host() + f.path() + " / " + f.role(), cells.get(i));
        }
        return of(Type.ACCESS, rows, 22, 18, 8, 8, 22, 44, 30, 18, 24, 8, 10, 60, 12, 14);
    }

    /** One column for each role. */
    public static Given matrix(AccessMatrix m) {
        Given.Rows rows = new Given.Rows();
        List<List<Object>> cells = m.matrixRows();
        for (int i = 0; i < cells.size(); i++) {
            rows.row(key(m.rows().get(i).group()), cells.get(i));
        }
        List<String> cols = new ArrayList<>(Columns.of(Type.MATRIX));
        cols.remove(Columns.BY_ROLE);
        List<String> heads = new ArrayList<>(cols.stream().map(c -> "").toList());
        for (String r : m.roles()) {
            cols.add(Columns.ROLE_PREFIX + r);
            heads.add(r);
        }
        int[] w = new int[cols.size()], first = {8, 8, 22, 44, 30, 24};
        for (int i = 0; i < w.length; i++) {
            w[i] = i < first.length ? first[i] : 22;
        }
        return rows.of(cols, heads, w);
    }

    // ------------------------------------------------------------------ the list by its patterns
    public static Given inventory(List<InventoryCatalog.InventoryRow> all) {
        Given.Rows rows = new Given.Rows();
        for (InventoryCatalog.InventoryRow r : all) {
            rows.add("inv:" + r.key(), r.stt(), Xlsx.StyledCell.of(r.statusDisplay(), r.status().xlsxTone), r.method(), r.host(), r.path(), r.pathTemplate(), r.crudResource(), r.branchSummary().matches("\\(.*\\)|.* \\(\\+\\d+ nhánh\\)") ? new Given.Say(r.branchSummary()) : r.branchSummary(),
                    r.httpStatus() > 0 ? r.httpStatus() : null, r.variantCount(), r.tagsDisplay(), r.ownersDisplay(), r.note());
        }
        return of(Type.INVENTORY, rows, 10, 20, 10, 24, 38, 34, 16, 30, 8, 10, 22, 16, 28);
    }

    /** Which of the usual methods were seen for each kind of data. */
    public static Given crud(List<InventoryCatalog.InventoryRow> all) {
        Map<String, Set<String>> methods = new LinkedHashMap<>();
        Map<String, Integer> many = new LinkedHashMap<>();
        for (InventoryCatalog.InventoryRow r : all) {
            methods.computeIfAbsent(r.crudResource(), k -> new LinkedHashSet<>()).add(r.method());
            many.merge(r.crudResource(), 1, Integer::sum);
        }
        Given.Rows rows = new Given.Rows();
        methods.forEach((what, ms) -> {
            List<Object> l = new ArrayList<>(List.of(what, many.get(what)));
            for (String m : List.of("GET", "POST", "PUT", "PATCH", "DELETE")) {
                l.add(ms.contains(m) ? Xlsx.StyledCell.of("OK", Xlsx.CellTone.DONE_GREEN) : null);
            }
            l.add(String.join(", ", List.of("GET", "POST", "PUT", "DELETE").stream().filter(m -> !ms.contains(m)).toList()));
            rows.row("crud:" + what, l);
        });
        return of(Type.CRUD, rows, 24, 10, 10, 10, 10, 10, 10, 34);
    }
}
