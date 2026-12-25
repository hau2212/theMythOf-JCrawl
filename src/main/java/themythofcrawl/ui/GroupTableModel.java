package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.swing.table.AbstractTableModel;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.RoleResult;
import themythofcrawl.place.Decisions;

/** The API list: one row per captured API, filtered by branch / audit chips. Rows are added incrementally. */
public final class GroupTableModel extends AbstractTableModel implements AuditRows {
    public static final String[] COLS = {"API #", "Mã Repeater", "Nhánh", "Kết quả",
        "Method", "Host", "Path", "Status", "Length", "Gửi bằng", "Đã gửi", "Nguồn", "Lúc", "Đã chép", "Chép",
        "STT", "Trùng", "Kết quả vai trò", "Cách gửi lại", "Số lần"};
    public static final int PATH_COL = 2;
    public static final int COPY_COL = 14;
    /** V_16.16: the number of the API; that of an Excel row opens the row. */
    public static final int EXCEL_COL = 15;
    public static final int DUP_COL = 16;
    /** V_7.0: per-role heatmap strip (painted by {@link RoleStripRenderer}). */
    public static final int ROLES_COL = 17;
    /** V_7.0: how a POST/PUT/PATCH/DELETE is resent when its ID is gone + what happened last time. */
    public static final int RESEND_COL = 18;
    /** V_16.14: how often the browser called it, from Burp's history. */
    public static final int TIMES_COL = 19;
    public static final int GID_COL = 0;
    public static final int GROUP_COL = 1;
    public static final int AUDIT_COL = 3;
    public static final int METHOD_COL = 4;
    public static final int HOST_COL = 5;
    public static final int URL_COL = 6;
    public static final int STATUS_COL = 7;
    public static final int LENGTH_COL = 8;
    public static final int ROLES_TEXT_COL = 9;
    public static final int SENT_COL = 10;
    public static final int SOURCE_COL = 11;
    public static final int TIME_COL = 12;
    public static final int COPIED_COL = 13;

    public static final String TAG_FILTER_SUSPECTED = "__SUSPECTED_REFRESH__";

    /** Empty = every status; non-empty = match any toggled status (including PENDING). */
    private final EnumSet<AuditLevel> auditFilters = EnumSet.noneOf(AuditLevel.class);
    private transient java.util.function.BiConsumer<ApiGroup, String> editStt;
    private String prefix;
    private boolean exactBranchOnly;
    private String tagFilter;
    /** V_16.13 (R4): id of the computer an API was captured or worked on; null = all. */
    private String machineFilter;
    private String textFilter = "";
    private final Engine engine;
    private final Function<ApiGroup, Integer> hits;
    private java.util.function.ToIntFunction<ApiGroup> times = g -> -1;
    private List<ApiGroup> all = new ArrayList<>();
    private List<ApiGroup> rows = new ArrayList<>();
    private Map<ApiGroup, Integer> rowOf = new HashMap<>();

    public GroupTableModel(Engine engine, Function<ApiGroup, Integer> hits) {
        this.engine = engine;
        this.hits = hits;
    }

    /** Calls of an API in Burp's history, -1 = not known. */
    void times(java.util.function.ToIntFunction<ApiGroup> t) {
        times = t;
    }

    /** The history was read again. */
    void timesChanged() {
        if (!rows.isEmpty()) {
            fireTableRowsUpdated(0, rows.size() - 1);
        }
    }

    private boolean matches(ApiGroup g) {
        if (prefix != null) {
            boolean ok = exactBranchOnly ? Hierarchy.same(g.branch(), prefix) : Hierarchy.matchesPrefix(g.branch(), prefix);
            if (!ok) {
                return false;
            }
        }
        if (tagFilter != null) {
            if (TAG_FILTER_SUSPECTED.equals(tagFilter)) {
                if (!g.suspectedRefresh() && !g.hasTag(themythofcrawl.model.ApiTagCatalog.TAG_REFRESH)) {
                    return false;
                }
            } else if (!g.hasTag(tagFilter)) {
                return false;
            }
        }
        if (machineFilter != null && !g.machines().contains(machineFilter)) {
            return false;
        }
        if (!textFilter.isEmpty() && !matchesText(engine, g, textFilter)) {
            return false;
        }
        if (auditFilters.isEmpty()) {
            return true;
        }
        for (AuditLevel lvl : auditFilters) {
            if (matchesLevel(g, lvl)) {
                return true;
            }
        }
        return false;
    }

    /** {@code q} in lower case: number, path, branch, host, tag or STT. */
    static boolean matchesText(Engine engine, ApiGroup g, String q) {
        String gidHash = "#" + g.gid();
        if (String.valueOf(g.gid()).contains(q)
                || gidHash.contains(q)
                || Text.groupId(g.gid()).toLowerCase(java.util.Locale.ROOT).contains(q)) {
            return true;
        }
        if (Text.nz(g.method()).toLowerCase(java.util.Locale.ROOT).contains(q)
                || g.calledAs(q)
                || Text.nz(g.branch()).toLowerCase(java.util.Locale.ROOT).contains(q)
                || Text.nz(g.url()).toLowerCase(java.util.Locale.ROOT).contains(q)) {
            return true;
        }
        for (String tag : g.tags()) {
            if (tag.toLowerCase(java.util.Locale.ROOT).contains(q)) {
                return true;
            }
        }
        String stt = engine.numbers().of(g).toLowerCase(java.util.Locale.ROOT);
        return stt.equals(q) || g.target() != null && stt.contains(q);
    }

    private static boolean matchesLevel(ApiGroup g, AuditLevel lvl) {
        if (lvl == AuditLevel.PENDING) {
            return g.pending();
        }
        if (lvl == AuditLevel.ERROR) {
            return g.results().stream()
                    .anyMatch(r -> ResultState.ERROR.equals(r.state()) || (r.status() != null && r.status() >= 500));
        }
        if (lvl == AuditLevel.WARN) {
            return g.results().stream().anyMatch(r -> Audit.level(g, r) == AuditLevel.WARN);
        }
        return Audit.level(g) == lvl;
    }

    private void rebuildView() {
        rows = new ArrayList<>();
        rowOf = new HashMap<>();
        for (ApiGroup g : all) {
            if (matches(g)) {
                rowOf.put(g, rows.size());
                rows.add(g);
            }
        }
    }

    /** Full reload (structure changed: deletes, moves, filters). */
    public void setAll(List<ApiGroup> groups) {
        all = new ArrayList<>(groups);
        rebuildView();
        fireTableDataChanged();
    }

    /** Append newly captured APIs with ONE table event. */
    public void addAll(Collection<ApiGroup> added) {
        int first = rows.size();
        for (ApiGroup g : added) {
            if (all.contains(g)) {
                continue;
            }
            all.add(g);
            if (matches(g)) {
                rowOf.put(g, rows.size());
                rows.add(g);
            }
        }
        if (rows.size() > first) {
            fireTableRowsInserted(first, rows.size() - 1);
        }
    }

    /** Repaint the rows of APIs that changed (keeps the selection). */
    public void updated(Collection<ApiGroup> changed) {
        int lo = Integer.MAX_VALUE;
        int hi = -1;
        for (ApiGroup g : changed) {
            Integer r = rowOf.get(g);
            if (r != null) {
                lo = Math.min(lo, r);
                hi = Math.max(hi, r);
            }
        }
        if (hi >= 0) {
            fireTableRowsUpdated(lo, hi);
        }
    }

    public void setBranchFilter(String p) {
        setBranchFilter(p, false);
    }

    public void setBranchFilter(String p, boolean exactOnly) {
        String clean = p == null || p.isBlank() ? null : p;
        boolean nextExact = clean != null && exactOnly;
        if (java.util.Objects.equals(clean, prefix) && nextExact == exactBranchOnly) {
            return;
        }
        prefix = clean;
        exactBranchOnly = nextExact;
        rebuildView();
        fireTableDataChanged();
    }

    public String branchFilter() {
        return prefix;
    }

    public boolean exactBranchOnly() {
        return exactBranchOnly;
    }

    public void setTagFilter(String tag) {
        String clean = tag == null || tag.isBlank() ? null : tag;
        if (java.util.Objects.equals(clean, tagFilter)) {
            return;
        }
        tagFilter = clean;
        rebuildView();
        fireTableDataChanged();
    }

    public void setMachineFilter(String id) {
        String clean = id == null || id.isBlank() ? null : id;
        if (java.util.Objects.equals(clean, machineFilter)) {
            return;
        }
        machineFilter = clean;
        rebuildView();
        fireTableDataChanged();
    }

    public String machineFilter() {
        return machineFilter;
    }

    /** Computers of the APIs in the open workspace, in the order they came. */
    public List<String> machines() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        all.forEach(g -> out.addAll(g.machines()));
        return new ArrayList<>(out);
    }

    public String tagFilter() {
        return tagFilter;
    }

    public void setTextFilter(String query) {
        String clean = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
        if (clean.equals(textFilter)) {
            return;
        }
        textFilter = clean;
        rebuildView();
        fireTableDataChanged();
    }

    public String textFilter() {
        return textFilter;
    }

    /** null = all colours. */
    public void setAuditFilter(AuditLevel level, boolean any) {
        if (any || level == null) {
            setAuditFilters(Set.of());
        } else {
            setAuditFilters(Set.of(level));
        }
    }

    /** Empty collection shows every API; non-empty shows APIs matching any selected level. */
    public void setAuditFilters(Collection<AuditLevel> levels) {
        EnumSet<AuditLevel> next = EnumSet.noneOf(AuditLevel.class);
        if (levels != null) {
            next.addAll(levels);
        }
        if (next.equals(auditFilters)) {
            return;
        }
        auditFilters.clear();
        auditFilters.addAll(next);
        rebuildView();
        fireTableDataChanged();
    }

    public Set<AuditLevel> auditFilters() {
        return Collections.unmodifiableSet(EnumSet.copyOf(auditFilters));
    }

    public ApiGroup at(int r) {
        return r >= 0 && r < rows.size() ? rows.get(r) : null;
    }

    public int rowOf(ApiGroup g) {
        Integer r = rowOf.get(g);
        return r == null ? -1 : r;
    }

    public int total() {
        return all.size();
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return COLS.length;
    }

    @Override
    public String getColumnName(int c) {
        return COLS[c];
    }

    @Override
    public Class<?> getColumnClass(int c) {
        return c == 0 || c == 7 || c == 8 || c == TIMES_COL ? Integer.class : String.class;
    }

    @Override
    public boolean isCellEditable(int r, int c) {
        return c == PATH_COL || c == EXCEL_COL && editStt != null && !engine.numbers().ofList(at(r));
    }

    /** V_16.16: what is done with a number typed into the table, null = it cannot be typed here. */
    public void editStt(java.util.function.BiConsumer<ApiGroup, String> to) {
        editStt = to;
    }

    @Override
    public void setValueAt(Object v, int r, int c) {
        ApiGroup g = at(r);
        if (g != null && c == EXCEL_COL && editStt != null && v != null && !v.toString().strip().equals(engine.numbers().of(g))) {
            editStt.accept(g, v.toString());
        }
        if (g != null && c == PATH_COL && v != null && !String.valueOf(v).isBlank()
                && !Hierarchy.same(String.valueOf(v), g.branch())) {
            engine.moveToPath(List.of(g), String.valueOf(v), "sửa ô Nhánh");
        }
    }

    @Override
    public AuditLevel levelAt(int r) {
        ApiGroup g = at(r);
        return g == null ? AuditLevel.NONE : Audit.display(g);
    }

    @Override
    public Object accentAt(int r) {
        ApiGroup g = at(r);
        return g == null ? null : g.branchId();
    }

    private BranchColorPainter look;
    private themythofcrawl.core.WorkScope work;

    /** V_16.15: rows take the colour of their feature cluster from the tree next to the table. */
    void setLook(BranchColorPainter painter) {
        look = painter;
    }

    /** V_16.15: rows outside these branches are grey; null = none. */
    void setWork(themythofcrawl.core.WorkScope scope) {
        work = scope;
    }

    @Override
    public java.awt.Color stripeAt(themythofcrawl.ui.theme.Theme th, int r) {
        ApiGroup g = at(r);
        themythofcrawl.ui.theme.Theme.Token t = look == null || g == null ? null : look.tokenOf(th, g.branch());
        return t == null ? null : t.base();
    }

    @Override
    public boolean dimmedAt(int r) {
        ApiGroup g = work == null ? null : at(r);
        return g != null && !work.contains(g.branch()) && !BranchColorPainter.lively(g);
    }

    @Override
    public Object getValueAt(int r, int c) {
        ApiGroup g = rows.get(r);
        return switch (c) {
            case 0 -> g.gid();
            case 1 -> Text.groupId(g.gid());   // Repeater group name (G01), header "Mã Repeater"
            case 2 -> g.branch();
            case 3 -> {
                String base = g.pending() ? Decisions.pendingLabel(g) + " · " + Audit.summary(g) : Audit.summary(g);
                if (!g.tags().isEmpty()) {
                    base = "[" + String.join("][", g.tags()) + "] " + base;
                } else if (g.suspectedRefresh()) {
                    base = "[Tải lại?] " + base;
                }
                yield g.recoverableOk() ? "Còn bản " + g.firstOkStatus() + " · " + base : base;
            }
            case 4 -> g.method();
            case 5 -> g.service().hostLabel();
            case 6 -> g.shownPath();
            case 7 -> g.origStatus();
            case 8 -> g.origLength();
            case 9 -> BranchTree.rolesLabel(g);
            case 10 -> {
                long done = g.results().stream().filter(x -> ResultState.finished(x.state())).count();
                yield done + "/" + g.results().size();
            }
            case 11 -> g.source();
            case 12 -> g.created();
            case 13 -> Text.nz(g.copiedLabel());
            case 14 -> "";
            case 15 -> {
                String stt = engine.numbers().of(g);
                int n = engine.numbers().ofList(g) ? hits.apply(g) : 0;
                yield n > 0 ? stt + " · gặp " + n : stt;
            }
            case 16 -> {
                if (g.dupTotal() <= 1) {
                    yield "";
                }
                if (engine.isOrigin(g)) {
                    yield "Gốc · " + g.dupTotal();
                }
                ApiGroup orig = engine.originOf(g.bookKey());
                yield orig != null && orig.gid() != g.gid()
                        ? "#" + g.dupNo() + " <- " + Text.groupId(orig.gid())
                        : "#" + g.dupNo() + "/" + g.dupTotal();
            }
            case 17 -> roleStripText(g);
            case TIMES_COL -> {
                int n = times.applyAsInt(g);
                yield n < 0 ? null : n;
            }
            case 18 -> {
                if (!themythofcrawl.core.ActionEngine.isActionMethod(g.method())) {
                    yield "";
                }
                String how = themythofcrawl.core.DataProtection.Resend.of(engine.effectiveActionMode(g)).label;
                String note = g.activeIdNote();
                yield note == null || note.isBlank() ? how : how + " · " + note;
            }
            default -> "";
        };
    }

    /** Sortable / copyable text of the role heatmap: worst verdicts first. */
    static String roleStripText(ApiGroup g) {
        int ok = 0;
        int blocked = 0;
        int bypass = 0;
        int err = 0;
        int unsent = 0;
        for (RoleResult r : g.results()) {
            switch (Audit.level(g, r)) {
                case OK -> ok++;
                case WARN -> bypass++;
                case ERROR -> err++;
                case NONE, PENDING -> unsent++;
                default -> blocked++;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (bypass > 0) {
            sb.append("Bypass ").append(bypass).append(' ');
        }
        if (err > 0) {
            sb.append("Lỗi ").append(err).append(' ');
        }
        if (blocked > 0) {
            sb.append("Chặn/Lệch ").append(blocked).append(' ');
        }
        if (ok > 0) {
            sb.append("OK ").append(ok).append(' ');
        }
        if (unsent > 0) {
            sb.append("Chưa gửi ").append(unsent);
        }
        return sb.toString().trim();
    }

    public static String apiTitle(ApiGroup g) {
        return Text.apiLabel(g.gid()) + " " + g.endpoint();
    }

    /** Rows of the API: [API gốc] + roles. */
    public static List<RoleResult> entries(ApiGroup g) {
        return g == null ? List.of() : g.entries();
    }
}
