package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.Collection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.swing.SwingUtilities;

import themythofcrawl.app.ApiNumbers;
import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.AccStatus;
import themythofcrawl.project.CoverageStats;
import themythofcrawl.project.HandEdits;
import themythofcrawl.project.Numbers;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.project.RowEdits;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.store.Workspaces;

/**
 * V_11.4: the project of the open workspace (its folder = the folder holding the account workspaces): settings,
 * team records, the sync loop and the data every project view reads. One per MainPanel; follows workspace switches.
 */
final class ProjectService {
    static final String PREF_SHOW_MISSING = "tmoc.tree.showMissing";

    private final MainPanel ui;
    private ProjectStore store;
    private ProjectSync sync;
    private Path projectDir;
    private volatile ApiGroup doing;
    private volatile long doingAt;
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    /** V_16.18: what was typed into the file of the project, against the project as it is now. */
    private List<HandEdits.Change> hand = List.of();
    private Object handOf;
    private ProjectData handIn;
    private boolean handTold;
    private int handCount;

    /** Asked for often: worked out once for each state of the file and the project. EDT. */
    List<HandEdits.Change> hand() {
        ProjectSync s = sync;
        ProjectData d = s == null ? null : seen();
        themythofcrawl.project.MyExcel.Hand h = s == null ? null : s.myExcel().hand();
        if (h == null || d == null) {
            handOf = null;
            hand = List.of();
        } else if (h != handOf || d != handIn) {
            hand = HandEdits.changes(h.cells(), d, HandDialog.mine(ui));
            handOf = h;
            handIn = d;
        }
        return hand;
    }

    ProjectService(MainPanel ui) {
        this.ui = ui;
        BranchTree.missingSource = this::missingForTree;
    }

    void addListener(Runnable r) {
        listeners.addIfAbsent(r);
    }

    void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private void fire() {
        for (Runnable r : listeners) {
            Ui.runSafe("Dự án", r);
        }
        int n = hand().size();
        if (n != handCount && ui.inbox != null) {
            ui.inbox.recount(true);
        }
        handCount = n;
        if (n > 0 && !handTold) {
            ui.toastPane.showUndoToast("File tổng có " + n + " chỗ bạn sửa tay", "Xem", () -> HandDialog.open(ui));
        }
        handTold = n > 0;
        if (showMissing() && ui.treeTab != null) {
            ui.treeTab.refreshIfVisible();
        }
    }

    // ------------------------------------------------------------------ lifecycle
    /** V_12.8: set once the extension's UI is closed; a late callback must not reopen the project (files, sync thread). */
    private volatile boolean disposed;

    /** Closes the project for good (extension unload / UI disposed), unlike {@link #close()} used on a workspace switch. */
    synchronized void shutdown() {
        disposed = true;
        close();
    }

    synchronized void workspaceChanged() {
        if (disposed) {
            return;
        }
        Path ws;
        try {
            ws = Path.of(ui.engine.workspaceLocation());
        } catch (RuntimeException e) {
            return;
        }
        if (Workspaces.info(ws) == null) {
            close();
            return;
        }
        Path pd = ProjectStore.projectDirOf(ws);
        if (store != null && pd.equals(projectDir)) {
            ui.engine.numbers().workspace();
            sync.syncSoon();
            return;
        }
        close();
        projectDir = pd;
        store = ProjectStore.open(pd);
        try {
            store.ensureLayout();
        } catch (RuntimeException ignored) {
            // read-only folder: views still work
        }
        ProjectConfig c = store.config();
        if (Text.blank(c.me)) {
            c.me = defaultMe();
        }
        ui.engine.numbers().reset(true);
        boolean list = ui.engine.targets() != null && c.baseline != ProjectConfig.BaselineMode.FROM_A;
        ui.engine.numbers().known(book(Numbers.of(store.records().values()), 1, list, c.sttByHand));
        sync = new ProjectSync(store, host);
        ProjectSync mine = sync;
        sync.addListener(() -> {
            takeNumbers(mine);
            SwingUtilities.invokeLater(this::fire);
        });
        sync.start();
        ActivityLog.add(ActivityLog.Kind.ENGINE, "Dự án: " + c.name + " (" + pd.getFileName() + ")", "");
    }

    synchronized void close() {
        if (sync != null) {
            sync.close();
            sync = null;
        }
        if (store != null) {
            try {
                store.save();
                store.saveRecords();
            } catch (RuntimeException ignored) {
                // nothing to lose: settings are saved on change
            }
        }
        store = null;
        projectDir = null;
        ui.engine.numbers().reset(false);
    }

    // ------------------------------------------------------------------ the numbers of the APIs (V_16.16)
    private static ApiNumbers.Book book(Map<String, Numbers.Num> all, int next, boolean list, boolean byHand) {
        Map<String, Integer> shown = new java.util.HashMap<>();
        all.forEach((k, n) -> shown.put(k, list ? n.plus() : n.n()));
        return new ApiNumbers.Book(shown, next, list, byHand);
    }

    /** The numbers of {@code project}, when it is the open one, are on the disk as they are shown. Not on the EDT. */
    void keepNumbers(Path project) {
        ProjectSync s = sync;
        Path open = projectDir;
        if (s != null && open != null && project != null && open.toAbsolutePath().normalize().equals(project.toAbsolutePath().normalize())) {
            s.keepNumbers();
        }
    }

    /** On the sync thread. */
    private void takeNumbers(ProjectSync from) {
        ProjectData d = from.data();
        if (d != null && from == sync) {
            takeNumbers(d);
        }
    }

    private void takeNumbers(ProjectData d) {
        // the user may have changed numbers while this was read
        Map<String, Numbers.Num> all = new java.util.HashMap<>(d.numbers().shown());
        Numbers.of(store.records().values()).forEach((k, n) -> {
            if (all.containsKey(k) && !n.equals(d.numbers().have().get(k))) {
                all.put(k, n);
            }
        });
        boolean list = d.hasList();
        int next = Math.max(list ? d.numbers().nextPlus() : d.numbers().next(), 1 + all.values().stream().mapToInt(n -> list ? n.plus() : n.n()).max().orElse(0));
        if (ui.engine.numbers().book(book(all, next, list, d.config().sttByHand))) {
            SwingUtilities.invokeLater(ui::numbersChanged);
        }
    }

    /** Why the numbers cannot be changed now, null = they can. */
    String numbersFixed() {
        if (store == null) {
            return "Workspace này chỉ nằm trong bộ nhớ. Lưu thành workspace rồi đánh STT.";
        }
        ProjectConfig c = store.config();
        if (!c.canManage(me())) {
            return "Chỉ PIC và PIC phụ đổi được STT của dự án.";
        }
        return c.sttLockedAt > 0 ? "STT đang khóa" + (c.sttLockedBy.isEmpty() ? "" : " (" + c.sttLockedBy + ")") + ". Mở khóa ở Danh sách API > Thao tác > Đánh lại STT rồi đổi." : null;
    }

    /** @return true when they were open until now */
    boolean lockNumbers(String why) {
        ProjectConfig c = store == null ? null : store.config();
        if (c == null || c.sttLockedAt > 0 || !c.canManage(me())) {
            return false;
        }
        // a number is stamped with the time of the team sheet, which can be ahead of this computer
        c.sttLockedAt = Math.max(System.currentTimeMillis(), Numbers.of(store.records().values()).values().stream().mapToLong(Numbers.Num::at).max().orElse(0));
        c.sttLockedBy = why;
        saveConfig("Khóa STT: " + why);
        return true;
    }

    void unlockNumbers() {
        ProjectConfig c = config();
        c.sttLockedAt = 0;
        c.sttLockedBy = "";
        saveConfig("Mở khóa STT");
    }

    /**
     * Stores new numbers and shows them.
     *
     * @param all everything was numbered anew
     * @return what was stored before, for {@link #numbersBack}
     */
    List<Numbers.Num> changeNumbers(ProjectData d, List<Numbers.Change> changes, boolean hand, boolean all, String what) {
        Map<String, Numbers.Num> have = Numbers.of(store.records().values());
        List<Numbers.Num> now = Numbers.store(changes, have, d.numbers().shown(), d.hasList(), hand, all, System.currentTimeMillis());
        List<Numbers.Num> before = now.stream().map(n -> have.getOrDefault(n.key(), d.numbers().shown().getOrDefault(n.key(),
                new Numbers.Num(n.key(), 0, 0, false, 0)))).toList();
        put(now, what);
        return before;
    }

    void numbersBack(List<Numbers.Num> before) {
        put(before, "Hoàn tác đổi STT");
    }

    private void put(List<Numbers.Num> l, String what) {
        store.putAll(l.stream().map(n -> n.record(me())).toList(), me(), what + " (" + l.size() + " API)");
        Map<String, Numbers.Num> all = Numbers.of(store.records().values());
        boolean list = data().hasList();
        int next = 1 + all.values().stream().mapToInt(n -> list ? n.plus() : n.n()).max().orElse(0);
        ui.engine.numbers().book(book(all, next, list, config().sttByHand));   // shown at once, the next sync reads it all again
        ui.numbersChanged();
        syncSoon();                                          // writes the file too, not on the EDT
    }

    String defaultMe() {
        String m = "";
        try {
            m = ui.engine.inventoryCatalog().memberName();
        } catch (RuntimeException ignored) {
            m = "";
        }
        return Text.blank(m) ? System.getProperty("user.name", "Tôi") : m;
    }

    boolean ready() {
        return store != null;
    }

    ProjectStore store() {
        if (store == null && !disposed) {
            workspaceChanged();
        }
        return store;
    }

    ProjectSync sync() {
        if (sync == null && !disposed) {
            workspaceChanged();
        }
        return sync;
    }

    ProjectConfig config() {
        return store().config();
    }

    String me() {
        ProjectStore s = store();
        return s == null || Text.blank(s.config().me) ? defaultMe() : s.config().me;
    }

    boolean canManage() {
        return store() != null && config().canManage(me());
    }

    private ProjectData counted;
    private CoverageStats stats;

    /** V_16.17: how far the project is, the same numbers for every page, menu and the web; null = not read yet, or no file is loaded. On the EDT. */
    CoverageStats coverage() {
        ProjectSync s = ready() ? sync() : null;
        ProjectData d = s == null ? null : s.data();
        if (d == null || !d.hasList()) {
            return null;
        }
        if (d != counted) {
            stats = CoverageStats.of(d);
            counted = d;
        }
        return stats;
    }

    /** Rows of the file met and all of them, "18 / 26 dòng"; before the project is read by what this account has. "" = there is no file. */
    String metText() {
        int[] n = met();
        return n[1] == 0 ? "" : n[0] + " / " + n[1] + " dòng";
    }

    int[] met() {
        CoverageStats c = coverage();
        if (c != null) {
            return new int[] {c.met(), c.listed()};
        }
        themythofcrawl.excel.TargetList t = ui.engine.targets();
        return t == null ? new int[2] : new int[] {(int) themythofcrawl.export.Reports.coverage(t, ui.engine.groups()).values().stream().filter(l -> !l.isEmpty()).count(), t.size()};
    }

    /** Latest data (built now when the sync has not run yet). */
    ProjectData data() {
        ProjectSync s = sync();
        ProjectData d = s == null ? null : s.data();
        return d != null ? d : buildNow();
    }

    /** V_16.17: what was read last, null = nothing yet. For the EDT: it never reads the disk. */
    ProjectData seen() {
        return ready() && sync() != null ? sync.data() : null;
    }

    ProjectData buildNow() {
        if (store() == null) {
            return null;
        }
        ui.engine.flush();
        ProjectStore from = store;
        themythofcrawl.project.CarriedLooks.take(from, me());
        ProjectData d = ProjectData.build(from.config(), ProjectData.loadLocal(Path.of(ui.engine.workspaceLocation())), from.records(), me()).looks(from::looks);
        if (from == store) {
            takeNumbers(d);                     // what is made from it (a file) says the same numbers as the pages, also right after a capture
        }
        return d;
    }

    void syncSoon() {
        if (sync() != null) {
            sync.syncSoon();
        }
    }

    /** Letter of the open workspace (A, B...). */
    String myLetter() {
        Path ws = Path.of(ui.engine.workspaceLocation()).toAbsolutePath().normalize();
        String kept = seen() != null ? "" : Workspaces.metaValue(ws, "letter");
        if (!kept.isEmpty()) {
            return kept;                        // the project is not read yet: no need to read it only for this
        }
        ProjectData d = data();
        if (d != null) {
            for (ProjectData.LocalAccount l : d.locals()) {
                if (l.dir().toAbsolutePath().normalize().equals(ws)) {
                    return l.letter();
                }
            }
        }
        String m = Workspaces.metaValue(ws, "letter");
        return m.isEmpty() ? "A" : m;
    }

    /** The column the open workspace's results show in (its web account, or the one it was merged into). */
    String myColumn() {
        return ready() ? config().resolve(myLetter()) : myLetter();
    }

    /** V_11.6 "Tên của bạn": rename a person (yourself, or anyone when you are the PIC); every machine follows. */
    String rename(String target, String newName) {
        ProjectStore s = store();
        if (s == null) {
            return "Chưa mở dự án";
        }
        ProjectConfig c = s.config();
        String from = c.canonical(Text.blank(target) ? me() : target);
        String to = Text.nz(newName).trim();
        if (to.isEmpty() || to.equalsIgnoreCase(from)) {
            return "Tên mới trống hoặc không đổi";
        }
        if (!c.canRename(me(), from)) {
            return c.renameByPicOnly ? "Chỉ PIC được đổi tên (PIC đã bật khóa tên)" : "Bạn chỉ đổi được tên của chính mình";
        }
        for (ProjectConfig.Member m : c.members) {
            if (c.canonical(m.name()).equalsIgnoreCase(to) && !c.canonical(m.name()).equalsIgnoreCase(from)) {
                return "Đã có người tên " + to + " trong nhóm";
            }
        }
        boolean self = from.equalsIgnoreCase(c.canonical(me()));
        java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("from", from);
        data.put("to", to);
        s.putLocal(themythofcrawl.project.SyncRecord.of(themythofcrawl.project.SyncRecord.RENAME + ":"
                + from.toLowerCase(java.util.Locale.ROOT), from, "", data, me()));
        // the member list (PIC side) and this machine's own name follow at once
        ProjectConfig.Member m = c.member(from);
        if (m != null && c.canManage(me())) {
            c.putMember(new ProjectConfig.Member(to, m.role(), m.accounts(), m.note()));
            c.members.removeIf(x -> x != c.member(to) && x.name().equalsIgnoreCase(from));
        }
        if (self) {
            c.me = to;
        }
        c.applyRenameRecords(s.records());
        s.save();
        s.saveRecords();
        s.log(me(), "rename", from, "Đổi tên " + from + " thành " + to);
        if (c.canManage(me())) {
            c.touch(me());
            s.save();
        }
        syncSoon();
        fire();
        return null;
    }

    // ------------------------------------------------------------------ web accounts of the project (anybody may change them)
    /** A new web account at the end of the list. */
    ProjectConfig.Account addAccount(String name, java.util.Set<String> taken) {
        ProjectConfig.Account a = new ProjectConfig.Account(config().nextLetter(taken), name.trim(), "", List.of(), "", List.of(), me(), System.currentTimeMillis(), "");
        accountIs(a, null);
        return a;
    }

    /** Its name, and what else people call it. */
    void nameAccount(String letter, String name, List<String> others) {
        ProjectConfig.Account a = config().account(letter);
        if (a != null) {
            accountIs(a.withName(name.trim()).withAliases(others.stream().map(String::trim).filter(x -> !x.isEmpty()).distinct().toList()), null);
        }
    }

    /** Both are the same login: from now on one column. False = that would go in a circle, or one of them is not there. */
    boolean mergeAccount(String letter, String into) {
        ProjectConfig c = config();
        ProjectConfig.Account a = c.account(letter), b = c.account(into);
        if (a == null || b == null || a.merged() || c.resolve(into).equals(a.letter())) {
            return false;
        }
        accountIs(a.withMerged(b.letter(), me()), null);
        store.log(me(), "acct", a.letter(), "Gộp " + a.display() + " vào " + b.display());
        return true;
    }

    /** Its own column again; JCrawl does not put these two together by itself any more. */
    boolean splitAccount(String letter) {
        ProjectConfig.Account a = config().account(letter);
        if (a == null || !a.merged()) {
            return false;
        }
        SyncRecord was = store.record(SyncRecord.ACCT + ":" + a.letter());
        List<Object> no = new ArrayList<>();
        if (was != null && was.data().get("no_auto") instanceof List<?> l) {
            no.addAll(l);
        }
        no.add(a.mergedInto());
        accountIs(a.withMerged("", ""), java.util.Map.of("no_auto", no));
        store.log(me(), "acct", a.letter(), "Tách " + a.display() + " khỏi " + config().accountDisplay(a.mergedInto()));
        return true;
    }

    private void accountIs(ProjectConfig.Account a, java.util.Map<String, Object> keep) {
        store().putAccount(a, me(), keep);
        store.saveRecords();
        edited();
    }

    void saveConfig(String what) {
        ProjectConfig c = config();
        c.touch(me());
        store.save();
        store.log(me(), "project", "project", what);
        syncSoon();
    }

    void mark(String rowId, String letter, AccStatus st, String note) {
        store().mark(rowId, letter, st, note, me(), "JCrawl");
        store.saveRecords();
        syncSoon();
    }

    void note(String rowId, String note) {
        store().rowNote(rowId, note, me());
        store.saveRecords();
        syncSoon();
    }

    /** V_16.17: several rows at once: shown right away, then written and sent to the team. */
    RowEdits.Step edit(Collection<SyncRecord> now, String what) {
        RowEdits.Step s = RowEdits.put(store(), now, me(), what);
        edited();
        return s;
    }

    /** @return how many stay as somebody else has set them since */
    int undo(RowEdits.Step s) {
        int left = RowEdits.undo(store(), s, me());
        edited();
        return left;
    }

    /** Something was set in the project: the rows are made again, the file is written, the team gets it. */
    void edited() {
        ProjectSync s = sync();
        ProjectStore to = store;
        ui.background("project-edit", () -> {
            s.again();
            to.saveRecords();
            return null;
        }, x -> s.syncSoon());
    }

    void setDoing(ApiGroup g) {
        doing = g;
        doingAt = System.currentTimeMillis();
    }

    /** Row id of an API of the open workspace. */
    String rowIdOf(ApiGroup g, ProjectData d) {
        if (g == null) {
            return null;
        }
        themythofcrawl.excel.TargetEntry t = g.target(), e = t == null || d == null || d.list() == null ? null : d.list().row(t.rowNo());
        if (e != null && e.path().equals(t.path()) && e.methods().equals(t.methods())) {      // not the row of another list with that number
            return ProjectData.stdRowId(t.rowNo());
        }
        String key = Engine.endpointKey(g);
        return d == null ? ProjectData.keyRowId(key) : d.rowOf(myLetter(), g.gid(), key, g.service().hostLabel());
    }

    // ------------------------------------------------------------------ tree: project APIs not called yet
    boolean showMissing() {
        return ui.uiPrefs != null && "true".equalsIgnoreCase(ui.uiPrefs.get(PREF_SHOW_MISSING));
    }

    void setShowMissing(boolean on) {
        if (ui.uiPrefs != null) {
            ui.uiPrefs.set(PREF_SHOW_MISSING, Boolean.toString(on));
        }
    }

    private Map<String, List<ProjectData.Row>> missingForTree() {
        if (!showMissing() || store == null || sync == null || sync.data() == null) {
            return null;
        }
        ProjectData d = sync.data();
        String me = myColumn();
        Map<String, List<ProjectData.Row>> out = new LinkedHashMap<>();
        for (ProjectData.Row r : d.listRows()) {
            ProjectData.Cell c = r.cells.get(me);
            if (c == null || c.status == AccStatus.MISSING && !c.manual) {
                String key = Hierarchy.key(Text.blank(r.branch) ? Hierarchy.DEFAULT_PATH : r.branch);
                out.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ sync host
    private final ProjectSync.Host host = new ProjectSync.Host() {
        @Override
        public Path workspaceDir() {
            try {
                return Path.of(ui.engine.workspaceLocation());
            } catch (RuntimeException e) {
                return null;
            }
        }

        @Override
        public void flush() {
            ui.engine.flush();
        }

        @Override
        public void say(String text) {
            ui.engine.log(text, null);
            SwingUtilities.invokeLater(() -> ui.flash(text));
        }

        @Override
        public boolean applyAnswer(String qaId, QaItem.Msg msg) {
            AtomicBoolean done = new AtomicBoolean(false);
            Runnable r = () -> {
                for (ApiGroup g : ui.engine.groups()) {
                    for (QaItem q : g.qa()) {
                        if (q.id().equals(qaId)) {
                            if (!msg.text().equals(q.answer()) || q.status().waiting() && msg.atMs() > q.updatedAtMs()) {
                                ui.engine.putQa(g, q.withMessage(msg));
                                ui.flash("Khách hàng trả lời " + q.code() + ": " + Text.shortPath(msg.text(), 60));
                            }
                            done.set(true);
                            return;
                        }
                    }
                }
            };
            try {
                if (SwingUtilities.isEventDispatchThread()) {
                    r.run();
                } else {
                    SwingUtilities.invokeAndWait(r);
                }
            } catch (Exception e) {
                return false;
            }
            return done.get();
        }

        @Override
        public boolean applyImage(String qaId, byte[] image) {
            AtomicBoolean done = new AtomicBoolean(false);
            Runnable r = () -> done.set(attachClientImage(ui, qaId, image));
            try {
                if (SwingUtilities.isEventDispatchThread()) {
                    r.run();
                } else {
                    SwingUtilities.invokeAndWait(r);
                }
            } catch (Exception e) {
                return false;
            }
            if (done.get()) {
                ui.flash("Đã gắn ảnh khách hàng vào Q&A");
            }
            return done.get();
        }

        @Override
        public String[] doing() {
            ApiGroup g = doing;
            if (g == null || System.currentTimeMillis() - doingAt > 180_000) {
                return null;
            }
            ProjectSync s = sync;
            String rid = rowIdOf(g, s == null ? null : s.data());
            return rid == null ? null : new String[] {rid, myLetter()};
        }

        @Override
        public void changed(ProjectData d, ProjectSync.Status s) {
            // listeners fire on the EDT
        }

        @Override
        public void targetsChanged(String targetsJson) {
            Object of = store;
            ui.background("list-team", () -> {           // V_16.17: matching everything again takes a while: not on the EDT
                themythofcrawl.excel.TargetList t = themythofcrawl.excel.TargetList.fromJson(targetsJson), cur = ui.engine.targets();
                if (store != of || cur != null && cur.toJson().equals(t.toJson()) || t.loadedAt() <= config().noListUntil && config().noListUntil > 0) {
                    return "";
                }
                ui.engine.setTargets(t);
                return "Nhóm: PIC đã đổi file chuẩn (" + t.size() + " API, " + t.source() + ")";
            }, say -> {
                if (!say.isEmpty()) {
                    ui.flash(say);
                    ui.tick(true);
                }
            });
        }

        @Override
        public List<String> patterns() {
            return ui.engine.pathPatterns();
        }

        @Override
        public void patternsChanged(java.util.Set<String> add, java.util.Set<String> remove) {
            // on the sync thread: working out the lines again takes a while, and the next sync has to find them done
            int merged = ui.engine.sameApi().teamPatterns(add, remove);
            String said = "Nhóm: " + (add.isEmpty() ? "" : "nhận " + add.size() + " mẫu Cùng 1 API" + (merged > 0 ? " (gộp " + merged + " API)" : ""))
                    + (remove.isEmpty() ? "" : (add.isEmpty() ? "" : ", ") + "bỏ " + remove.size() + " mẫu");
            SwingUtilities.invokeLater(() -> {
                ui.flash(said);
                ui.tick(true);
            });
        }

        @Override
        public List<ApiMatch.Rule> marks(Path ws, java.util.function.UnaryOperator<List<ApiMatch.Rule>> change) {
            int[] n = new int[2];
            List<ApiMatch.Rule> now = ui.engine.sameApi().changeMarks(() -> ws.equals(workspaceDir()), mine -> {
                List<ApiMatch.Rule> next = change.apply(mine);
                n[0] = (int) next.stream().filter(r -> !mine.contains(r)).count();
                n[1] = (int) mine.stream().filter(r -> next.stream().noneMatch(x -> ApiIndex.id(x).equals(ApiIndex.id(r)))).count();
                return next;
            });
            if (n[0] + n[1] > 0) {
                SwingUtilities.invokeLater(() -> {
                    ui.flash("Nhóm: " + (n[0] > 0 ? "nhận " + n[0] + " chỗ đã đánh dấu trong path" : "") + (n[0] > 0 && n[1] > 0 ? ", " : "")
                            + (n[1] > 0 ? "bỏ " + n[1] + " chỗ đánh dấu" : ""));
                    ui.tick(true);
                });
            }
            return now;
        }

        @Override
        public long marksChanged() {
            return ui.engine.sameApi().marksChanged();
        }
    };

    /** A screenshot the client pasted next to a Q&A of the open workspace: added to that Q&A as "Ảnh khách hàng". EDT. */
    static boolean attachClientImage(MainPanel ui, String qaId, byte[] img) {
        for (ApiGroup g : ui.engine.groups()) {
            for (QaItem q : g.qa()) {
                if (q.id().equals(qaId)) {
                    String name = ui.engine.addQaImage(g, img);
                    if (name == null) {
                        return false;
                    }
                    List<QaItem.QaImage> ims = new ArrayList<>(q.imgs());
                    ims.add(new QaItem.QaImage(name, QaItem.QaImage.Role.CUSTOMER, 0, "Ảnh khách hàng gửi", "", ""));
                    ui.engine.putQa(g, q.withImages(ims));
                    return true;
                }
            }
        }
        return false;
    }
}
