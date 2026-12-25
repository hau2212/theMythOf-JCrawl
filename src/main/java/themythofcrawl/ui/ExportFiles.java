package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.swing.JMenuItem;

import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportSet;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.ExportStore.Kept;
import themythofcrawl.export.Given;
import themythofcrawl.export.SharedDesigns;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
import themythofcrawl.project.RowEdits;
import themythofcrawl.project.SheetDef;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.18: the designs of the project that is open, and the way from one to a file. The page "Xuất file" and the review window go through here.
 * Reading and writing runs in the background, one write after another. EDT.
 */
final class ExportFiles {
    /**
     * @param name what the user typed, "" = the usual one
     * @param dir  a folder the user picked, null = the usual one
     * @param each a file for every web account
     */
    record Target(String name, Path dir, boolean each) {
        static final Target USUAL = new Target("", null, false);
    }

    /** @param locked the numbers of the APIs are fixed from now on */
    record Done(ExportOut.Out out, boolean locked) {
    }

    /** How the page or the window that shows a design asks something. */
    interface Asks {
        /** @return which of them, -1 = none; the last one is the one that changes nothing */
        int ask(String title, String body, String... options);

        /** A name, null = none. */
        String name(String question, String now);
    }

    /** @param set null = it is about a design, or a set that goes: then the id begins with "set " */
    private record Write(ExportStore to, ProjectConfig cfg, String id, ExportDraft.State state, boolean used, ExportSet set) {
        Write(ExportStore to, ProjectConfig cfg, String id, ExportDraft.State state, boolean used) {
            this(to, cfg, id, state, used, null);
        }
    }

    /** What was read of the project: its designs, its sets of files, what the team uses. */
    private record All(List<Kept> kept, List<ExportSet> sets, SharedDesigns shared) {
    }

    private final MainPanel ui;
    private ExportStore store;
    private ProjectStore project;
    private List<Kept> kept = List.of();
    private List<ExportSet> sets = List.of();
    private SharedDesigns shared = SharedDesigns.NONE;
    private final Map<String, Write> waiting = new LinkedHashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private boolean writing;
    private String told = "";

    ExportFiles(MainPanel ui) {
        this.ui = ui;
    }

    void onChange(Runnable r) {
        listeners.add(r);
    }

    void forget(Runnable r) {
        listeners.remove(r);
    }

    private void tell() {
        List.copyOf(listeners).forEach(Runnable::run);
    }

    // ------------------------------------------------------------------ the designs
    /** The designs as they were read last, empty = no project, or not yet. */
    List<Kept> kept() {
        return kept;
    }

    Kept get(String id) {
        return kept.stream().filter(k -> k.spec().id().equals(id)).findFirst().orElse(null);
    }

    /** The project they are of is still the one that is open. */
    boolean here() {
        return project != null && ui.project.ready() && ui.project.store() == project;
    }

    void read(Runnable then) {
        ProjectStore now = ui.project.ready() ? ui.project.store() : null;
        if (now != project) {
            project = now;
            store = now == null ? null : ExportStore.of(now);
            kept = List.of();
            sets = List.of();
            shared = SharedDesigns.NONE;
            tell();
        }
        if (now == null) {
            then.run();
            return;
        }
        ExportStore from = store;
        ProjectConfig cfg = now.config();
        readAt = now.revision();
        ui.background("export-designs", () -> all(from, cfg), l -> {
            if (from != store) {
                return;
            }
            if (waiting.isEmpty() && !writing) {                                   // else what is on its way is newer
                take(l);
            }
            themythofcrawl.export.CarriedDesigns.Came came = from.came();
            if (came.taken() + came.both() > 0) {
                ui.flash((came.taken() > 0 ? "Đã nhận " + came.taken() + " mẫu xuất file từ máy kia" : "")
                        + (came.both() > 0 ? (came.taken() > 0 ? ". " : "") + came.both() + " mẫu hai máy cùng sửa, bản của máy kia để riêng" : ""));
            }
            String no = from.broken();
            if (!no.isEmpty() && !no.equals(told)) {
                told = no;
                ui.flash("Không đọc được các mẫu xuất file đã lưu, file cũ để ở " + no);
            }
            then.run();
        });
    }

    private long readAt = -1;

    /** V_16.20: something came from the team; it may be a design. */
    void again() {
        if (here() && readAt != project.revision()) {
            read(() -> { });
        }
    }

    private void take(All l) {
        if (!l.equals(new All(kept, sets, shared))) {
            kept = l.kept;
            sets = l.sets;
            shared = l.shared;
            tell();
        }
    }

    private static All all(ExportStore s, ProjectConfig cfg) {
        List<Kept> l = s.all(cfg);
        return new All(l, s.sets(), s.shared());
    }

    /**
     * Goes to the project the designs are of, also when another one has been opened meanwhile.
     *
     * @param used a file was just made with it
     */
    void keep(ExportDraft.State now, boolean used) {
        if (store == null) {
            return;
        }
        ExportDraft.State s = onPage(now.spec()) ? new ExportDraft.State(ExportStore.usual(ExportSpec.LISTED, config(ui)), now.edits()) : now;
        List<Kept> l = new ArrayList<>(kept);
        boolean there = false;
        for (int i = 0; i < l.size(); i++) {
            Kept k = l.get(i);
            if (k.spec().id().equals(s.spec().id())) {
                l.set(i, new Kept(s.spec(), s.edits(), k.own(), k.base(), used ? System.currentTimeMillis() : k.used()));
                there = true;
            }
        }
        if (!there) {
            l.add(new Kept(s.spec(), s.edits(), true, "", used ? System.currentTimeMillis() : 0));
        }
        kept = List.copyOf(l);
        put(new Write(store, project.config(), s.spec().id(), s, used));
        tell();
    }

    void remove(String id) {
        if (here()) {
            kept = kept.stream().filter(k -> !k.spec().id().equals(id)).toList();
            put(new Write(store, project.config(), id, null, false));
            tell();
        }
    }

    // ------------------------------------------------------------------ V_16.20: several files at once
    /** As they were read last, empty = no project, or not yet. */
    List<ExportSet> sets() {
        return sets;
    }

    ExportSet set(String id) {
        return sets.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
    }

    void keep(ExportSet s) {
        if (store == null) {
            return;
        }
        List<ExportSet> l = new ArrayList<>(sets);
        int i = 0;
        while (i < l.size() && !l.get(i).id().equals(s.id())) {
            i++;
        }
        if (i < l.size()) {
            l.set(i, s);
        } else {
            l.add(s);
        }
        sets = List.copyOf(l);
        put(new Write(store, project.config(), "set " + s.id(), null, false, s));
        tell();
    }

    void remove(ExportSet s) {
        if (here() && s.own()) {
            sets = sets.stream().filter(x -> !x.id().equals(s.id())).toList();
            put(new Write(store, project.config(), "set " + s.id(), null, false, null));
            tell();
        }
    }

    /** That name, with a number behind it while another set has it. */
    String freeSet(String n, String of) {
        String s = n;
        for (int i = 2;; i++) {
            String now = s;
            if (sets.stream().noneMatch(x -> !x.id().equals(of) && x.name().equalsIgnoreCase(now))) {
                return s;
            }
            s = n + " " + i;
        }
    }

    /** The settings of the project that is open; without one the ones a new project begins with. */
    static ProjectConfig config(MainPanel ui) {
        return ui.project.ready() ? ui.project.config() : new ProjectConfig();
    }

    /** What {@link #state} said about the table of the page "Danh sách API". */
    private final Set<ExportSpec> asOnPage = new LinkedHashSet<>();
    private static final int LOOKS = 20;

    /** Nobody chose these columns: they are those the page "Danh sách API" had when the file was opened. */
    boolean onPage(ExportSpec s) {
        return asOnPage.contains(s);
    }

    /** A design nobody changed has the columns of the page in their order, and the others to choose from. */
    private ExportSpec listed(ExportSpec s) {
        ListPage.Shown p = ui.listPage.asShown();
        if (p == null) {
            return s;
        }
        List<String> on = p.ids();
        return s.sheet(s.sheets().get(0).id(), x -> x.cols(java.util.stream.Stream.concat(on.stream().map(id -> ExportSpec.Col.of(id, true)),
                x.cols().stream().filter(c -> !on.contains(c.id())).map(c -> c.on(false))).toList()));
    }

    ExportDraft.State state(String id) {
        Kept k = get(id);
        if (id.equals(ExportSpec.LISTED) && (k == null || k.spec().equals(ExportStore.usual(id, config(ui))))) {
            ExportSpec s = listed(ExportStore.usual(id, config(ui)));
            asOnPage.remove(s);
            asOnPage.add(s);
            if (asOnPage.size() > LOOKS) {
                asOnPage.remove(asOnPage.iterator().next());
            }
            return new ExportDraft.State(s, k == null ? ExportEdits.NONE : k.edits());
        }
        return k == null ? new ExportDraft.State(ExportStore.usual(id, config(ui)), ExportEdits.NONE) : new ExportDraft.State(k.spec(), k.edits());
    }

    // ------------------------------------------------------------------ V_16.20: the designs of the team
    /** What the team uses, as it was read last. */
    SharedDesigns shared() {
        return shared;
    }

    /** It is in the list because of the user or of the team, not because it comes with JCrawl. */
    boolean more(Kept k) {
        return k.own() || shared.now(k.spec().id()) != null && ExportStore.usual(k.spec().id(), config(ui)) == null;
    }

    /** Whose it is, in a few words. */
    String whose(Kept k) {
        SharedDesigns.Version v = shared.now(k.spec().id());
        return v == null ? k.own() ? "mẫu của bạn" : "có sẵn" : ExportStore.mine(k) ? "của nhóm, bạn đã sửa" : "của nhóm";
    }

    /** The team uses another one by now, or the project has other sheets and columns: the user is asked, nothing is taken away. */
    boolean behind(Kept k) {
        return here() && ExportStore.behind(k, shared);
    }

    /** As it is without anything of the user: what the team uses, else what comes with JCrawl. */
    ExportDraft.State begins(ExportSpec s) {
        SharedDesigns.Version v = shared.now(s.id());
        return v != null ? new ExportDraft.State(v.spec(), v.edits()) : new ExportDraft.State(usual(s), ExportEdits.NONE);
    }

    /** Why the user cannot set what the team uses, "" = it is possible. */
    private String cannotShare() {
        ProjectSync y = ui.project.sync();
        return y == null || !y.hubOn() ? "Dự án chưa bật làm chung" : !ui.project.canManage() ? "Chỉ PIC và PIC phụ" : "";
    }

    private void write(List<SyncRecord> l, String what, Runnable after) {
        if (l.isEmpty()) {
            ui.flash("Nhóm đang dùng đúng bản này rồi");
            return;
        }
        ProjectStore of = project;
        RowEdits.Step step = ui.project.edit(l, what);
        read(after);
        ui.toastPane.showUndoToast(what, "Hoàn tác", () -> {
            if (ui.project.ready() && ui.project.store() == of) {
                int left = ui.project.undo(step);
                read(() -> { });
                ui.flash(left == 0 ? "Đã hoàn tác" : "Người khác đã đổi mẫu này sau đó, giữ bản của họ");
            }
        });
    }

    /** Everybody uses this one from now on. */
    void share(ExportDraft d, Asks ask) {
        ExportSpec s = d.spec();
        ExportEdits e = SharedDesigns.own(s, d.edits());
        int n = e.count();
        boolean secret = n > 0 && SharedDesigns.secret(e);
        String body = "Ai chưa sửa mẫu này thì lần sau mở ra là bản của bạn. Ai đã sửa thì giữ bản của mình và được báo là nhóm có bản mới.";
        if (n > 0) {
            body += secret ? " " + n + " chỗ bạn sửa tay không đi theo, vì có ô giống token hoặc mật khẩu." : " Mẫu này có " + n + " chỗ sửa tay (ô, dòng bỏ, dòng thêm).";
        }
        int a = n > 0 && !secret ? ask.ask("Cho cả nhóm dùng mẫu " + s.name() + "?", body, "Chỉ sheet và cột", "Kèm " + n + " chỗ sửa tay", "Hủy")
                : ask.ask("Cho cả nhóm dùng mẫu " + s.name() + "?", body, "Cho cả nhóm dùng", "Hủy");
        if (a < 0 || a > (n > 0 && !secret ? 1 : 0)) {
            return;
        }
        ExportEdits with = a == 1 ? e : ExportEdits.NONE;
        String no = SharedDesigns.why(s, with);
        if (!no.isEmpty()) {
            ui.error(no + ", không dùng chung được. Chọn chỉ sheet và cột.");
            return;
        }
        write(shared.share(s, with, ui.project.me(), System.currentTimeMillis()), "Cả nhóm dùng mẫu " + s.name(), () -> {
            keep(d.state(), false);
            d.kept();
        });
    }

    /** Nobody gets it any more. */
    void stopSharing(ExportDraft d, Asks ask) {
        ExportSpec s = d.spec();
        boolean comes = ExportStore.usual(s.id(), config(ui)) != null;
        if (ask.ask("Thôi dùng chung mẫu " + s.name() + "?", comes ? "Người khác mà chưa sửa mẫu này thì về như có sẵn, ai đã sửa thì giữ bản của mình. Trên máy bạn vẫn như đang có."
                : "Mẫu này không còn ở máy những người chưa sửa nó. Trên máy bạn vẫn còn, thành mẫu của bạn.", "Thôi dùng chung", "Hủy") != 0) {
            return;
        }
        ExportStore to = store;
        ProjectConfig cfg = project.config();
        List<SyncRecord> l = shared.stop(s.id(), ui.project.me(), System.currentTimeMillis());
        ui.background("export-keep", () -> {
            to.mine(s.id(), cfg);
            return null;
        }, x -> {
            if (to == store) {
                write(l, "Thôi dùng chung mẫu " + s.name(), () -> { });
            }
        });
    }

    /** One of before is used again by everybody. */
    private void back(ExportDraft d, SharedDesigns.Version v, Asks ask) {
        String by = v.by().isBlank() ? "" : " của " + v.by();
        if (ask.ask("Dùng lại bản " + OverviewPage.when(v.at()).toLowerCase(java.util.Locale.ROOT) + by + " cho cả nhóm?",
                "Bản đang dùng không mất, nó xuống mục Bản trước của nhóm.", "Dùng lại cho cả nhóm", "Hủy") != 0) {
            return;
        }
        if (v.spec().id().equals(ExportSpec.TEAM)) {
            project(v.spec(), "Lấy lại sheet và cột trước đây của báo cáo dự án");
            d.open(new ExportDraft.State(ExportSpec.team(config(ui)), d.edits()));
            keep(d.state(), false);
            return;
        }
        write(shared.share(v.spec(), v.edits(), ui.project.me(), System.currentTimeMillis()), "Cả nhóm dùng lại bản trước của mẫu " + v.spec().name(), () -> { });
    }

    /** The sheets and columns become those of the project; PIC and PIC phụ keep what it was before for the team. */
    private void project(ExportSpec s, String what) {
        ProjectConfig cfg = config(ui);
        ExportSpec was = ExportSpec.team(cfg);
        s.into(cfg);
        if (ui.project.canManage()) {
            ProjectStore to = ui.project.store();
            to.putAll(SharedDesigns.of(to.records().values()).project(was, ExportSpec.team(cfg), ui.project.me(), System.currentTimeMillis()), ui.project.me(), what);
        }
        ui.project.saveConfig(what);
        ui.project.edited();
        read(() -> { });
    }

    /** The lines of the menu that are about the team. */
    private void team(ClusterMenu m, ExportDraft d, Asks ask) {
        ExportSpec s = d.spec();
        String id = s.id(), no = cannotShare();
        if (id.equals(ExportSpec.LISTED)) {
            return;                                                  // it is the table of the page as this user has it
        }
        SharedDesigns.Version v = shared.now(id);
        List<SharedDesigns.Version> before = id.equals(ExportSpec.TEAM) ? shared.project(ExportSpec.team(config(ui))) : shared.before(id);
        m.cluster(Theme.Cluster.PUSH);
        if (v != null) {
            m.note("Nhóm dùng bản " + (v.by().isBlank() ? "" : "của " + v.by() + ", ") + OverviewPage.when(v.at()).toLowerCase(java.util.Locale.ROOT));
        }
        if (!id.equals(ExportSpec.TEAM)) {
            boolean same = v != null && v.spec().equals(s) && (v.edits().equals(d.edits()) || v.edits().none() && d.edits().none());
            if (!no.isEmpty() || same) {
                m.off("Cho cả nhóm dùng mẫu này...", Icons::users, same ? "đang dùng" : no);
            } else {
                m.item("Cho cả nhóm dùng mẫu này...", Icons::users, () -> share(d, ask));
            }
        }
        if (!before.isEmpty()) {
            ClusterMenu b = m.sub("Bản trước của nhóm", Icons::clock);
            for (SharedDesigns.Version x : before) {
                JMenuItem i = b.item(OverviewPage.when(x.at()) + (x.by().isBlank() ? "" : ", " + x.by()), Icons::undo, no.isEmpty() ? says(x) : no, () -> back(d, x, ask));
                i.setEnabled(no.isEmpty());
            }
        }
        if (v != null && no.isEmpty()) {
            m.item("Thôi dùng chung mẫu này...", Icons::stop, () -> stopSharing(d, ask));
        }
    }

    /** "6 sheet, English, 3 chỗ sửa tay" */
    private static String says(SharedDesigns.Version v) {
        int n = v.edits().count();
        return v.spec().sheets().stream().filter(ExportSpec.Sheet::on).count() + " sheet, " + (v.spec().lang().equals("en") ? "English" : "tiếng Việt") + (n == 0 ? "" : ", " + n + " chỗ sửa tay");
    }

    // ------------------------------------------------------------------ what can be done with a design
    /** The way it is without anything of the user: as it comes, for a design of the user's own as it was kept. */
    ExportSpec usual(ExportSpec s) {
        ExportSpec u = s.id().equals(ExportSpec.LISTED) ? listed(ExportStore.usual(s.id(), config(ui))) : ExportStore.usual(s.id(), config(ui));
        Kept k = get(s.id());
        return u != null ? u : k != null ? k.spec() : s;
    }

    /** The design from the start that is for the same reader and the same thing. */
    static String nearest(ExportSpec s) {
        boolean asks = ExportOut.asksOnly(s);
        if (s.client() || asks) {
            return s.client() ? asks ? ExportSpec.ASK : ExportSpec.REPORT : ExportSpec.TEAM_ASK;
        }
        Set<SheetDef.Type> has = types(s);
        String best = ExportSpec.TEAM;
        double most = like(has, types(ExportSpec.team(new ProjectConfig())));
        for (ExportSpec x : ExportSpec.ofThisComputer()) {
            double n = like(has, types(x));
            if (n > most) {
                best = x.id();
                most = n;
            }
        }
        return best;
    }

    private static Set<SheetDef.Type> types(ExportSpec s) {
        return s.sheets().stream().filter(ExportSpec.Sheet::on).map(ExportSpec.Sheet::type).collect(java.util.stream.Collectors.toSet());
    }

    /** How much two files have in common, 1 = the same sheets. */
    private static double like(Set<SheetDef.Type> a, Set<SheetDef.Type> b) {
        long both = a.stream().filter(b::contains).count();
        return a.isEmpty() ? 0 : (double) both / (a.size() + b.size() - both);
    }

    private String free(String n, ExportSpec of) {
        String s = n;
        for (int i = 2; taken(s, of); i++) {
            s = n + " " + i;
        }
        return s;
    }

    private boolean taken(String n, ExportSpec of) {
        return kept.stream().anyMatch(k -> !k.spec().id().equals(of.id()) && k.spec().name().equalsIgnoreCase(n) && k.spec().reader() == of.reader());
    }

    /** The draft becomes a design of its own; the one it came from stays as it was. */
    void saveAs(ExportDraft d, Asks ask) {
        String n = ask.name("Tên mẫu mới:", d.spec().name() + " của tôi");
        if (n == null || n.isBlank() || !here()) {
            return;
        }
        ExportSpec s = store.copy(d.spec(), n.strip());
        s = s.named(s.id(), free(s.name(), s));
        ExportDraft.State now = new ExportDraft.State(s, d.edits());
        keep(now, false);
        d.open(now);
        ui.flash("Đã lưu mẫu " + s.name());
    }

    void rename(ExportDraft d, Asks ask) {
        String n = ask.name("Tên mới của mẫu này:", d.spec().name());
        if (n != null && !n.isBlank() && !n.strip().equals(d.spec().name())) {
            String s = free(n.strip(), d.spec());
            d.look(x -> x.named(x.id(), s));
            keep(d.state(), false);
            d.kept();
        }
    }

    void remove(ExportDraft d, Asks ask) {
        ExportSpec s = d.spec();
        if (ask.ask("Xóa mẫu " + s.name() + "?", "Các file đã xuất bằng mẫu này còn nguyên.", "Xóa", "Hủy") != 0) {
            return;
        }
        d.open(state(nearest(s)));
        remove(s.id());
        ui.flash("Đã xóa mẫu " + s.name());
    }

    /** The sheets and columns of this file become those of the project: the file of the whole team follows them. */
    boolean forProject(ExportDraft d, Asks ask) {
        String who = ui.project.canManage() ? "File tổng của nhóm và Google Sheet cũng theo sheet và cột này, mọi người trong dự án đều thấy."
                : "Chỉ PIC và PIC phụ đổi được cho cả nhóm. Trên máy bạn thì file tổng theo sheet và cột này.";
        if (ask.ask("Dùng sheet và cột này cho cả dự án?", who + " Cột bạn tự thêm, dòng đã bỏ và ô đã sửa không đi theo.", "Dùng cho dự án", "Hủy") != 0) {
            return false;
        }
        project(d.spec(), "Sheet và cột của báo cáo dự án");
        keep(d.state(), false);
        d.kept();
        ui.flash("Báo cáo dự án và file tổng theo sheet và cột này");
        return true;
    }

    /** What can be done with the design as a whole. */
    void items(ClusterMenu m, ExportDraft d, Asks ask) {
        ExportSpec s = d.spec();
        Kept k = get(s.id());
        m.cluster(Theme.Cluster.ARRANGE);
        m.item("Lưu thành mẫu mới...", Icons::save, () -> saveAs(d, ask));
        if (k != null && k.own()) {
            m.item("Đổi tên mẫu này...", Icons::edit, () -> rename(d, ask));
        }
        if (s.reader() == ExportSpec.Reader.TEAM && !ExportOut.asksOnly(s)) {
            m.item("Dùng sheet và cột này cho cả dự án...", Icons::check, () -> forProject(d, ask));
        }
        team(m, d, ask);
        if (k != null && k.own() && shared.now(s.id()) == null) {
            m.cluster(Theme.Cluster.DANGER);
            m.item("Xóa mẫu này...", Icons::trash, () -> remove(d, ask));
        }
    }

    private void put(Write w) {
        Write was = waiting.get(w.id);
        waiting.put(w.id, was != null && was.used && w.state != null ? new Write(w.to, w.cfg, w.id, w.state, true) : w);
        write();
    }

    private void write() {
        if (writing || waiting.isEmpty()) {
            return;
        }
        Write w = waiting.remove(waiting.keySet().iterator().next());
        writing = true;
        ui.background("export-keep", () -> {
            try {
                if (w.set != null) {
                    w.to.put(w.set);
                } else if (w.id.startsWith("set ")) {
                    w.to.removeSet(w.id.substring(4));
                } else if (w.state == null) {
                    w.to.remove(w.id);
                } else {
                    w.to.put(w.state.spec(), w.state.edits(), w.used, w.cfg);
                }
                return new Object[] {all(w.to, w.cfg), ""};
            } catch (RuntimeException e) {
                return new Object[] {null, DialogFrame.message(e)};
            }
        }, r -> {
            writing = false;
            if (!((String) r[1]).isEmpty()) {
                ui.flash("Không lưu được mẫu xuất file: " + r[1]);
            } else if (w.to == store && waiting.isEmpty()) {
                take((All) r[0]);
            }
            write();
        });
    }

    // ------------------------------------------------------------------ what a file is made of
    /**
     * The rest a file needs besides the rows. Not for the EDT: it reads the log.
     *
     * @param here the sheets of what is open on this computer; that is to be looked at on the EDT, before
     */
    static ExportRunner.Extra extra(ProjectStore store, ProjectSync sync, List<String> only, Given.Source here) {
        ExportRunner.Extra x = new ExportRunner.Extra(store.logTail(500), sync == null ? null : sync::remoteImage, sync == null ? null : sync::imageLink, java.util.Set.of()).here(here)
                .last(themythofcrawl.export.LastExports.of(store.dir()));
        return only.isEmpty() ? x : x.only(only);
    }

    /**
     * @param seen  the numbers of the project when it was read, null = there were none yet
     * @param wrong why it could not be read, "" = it could
     * @param here  what was open on this computer then
     */
    record Read(ProjectData d, ExportRunner.Extra x, ProjectData seen, String wrong, Map<Object, Object> here) {
        /** The rows of this file would be others by now. */
        boolean old(MainPanel ui, ExportSpec s) {
            return old(ui.project.seen()) || HereSheets.moved(ui, here, s);
        }

        /** The project says something else by now. It is read again all the time, mostly with nothing new in it. */
        private boolean old(ProjectData now) {
            return now != null && seen != null && now != seen && now.sign() != seen.sign() && (d == null || now.sign() != d.sign());
        }
    }

    /** Reads the project as it is at this moment, in the background. */
    void data(List<String> only, java.util.function.Consumer<Read> then) {
        ProjectService ps = ui.project;
        ProjectStore from = ps.store();
        ProjectSync sync = ps.sync();
        ProjectData seen = ps.seen();
        HereSheets here = new HereSheets(ui);
        Map<Object, Object> signs = HereSheets.signs(ui);
        ui.background("export-read", () -> {
            try {
                ProjectData d = ps.buildNow();
                return d == null ? new Read(null, null, seen, "Workspace này chưa lưu trên đĩa.", signs) : new Read(d, extra(from, sync, only, here), seen, "", signs);
            } catch (RuntimeException | OutOfMemoryError e) {
                return new Read(null, null, seen, DialogFrame.message(e), signs);
            }
        }, then);
    }

    // ------------------------------------------------------------------ the file
    /** Not for the EDT; a text = why there is no file. */
    static Object tryWrite(ProjectService ps, ProjectStore store, ExportDraft.State s, ProjectData d, ExportRunner.Extra x, Target to) {
        try {
            return write(ps, store, s, d, x, to);
        } catch (ExportOut.Refused e) {
            return e.getMessage();
        } catch (RuntimeException | OutOfMemoryError e) {
            return "Không tạo được file: " + DialogFrame.message(e);
        }
    }

    /** Not for the EDT. */
    static Done write(ProjectService ps, ProjectStore store, ExportDraft.State s, ProjectData d, ExportRunner.Extra x, Target to) {
        ExportSpec sp = s.spec();
        String name = ExportOut.fileName(to.name(), ExportOut.name(sp, store.config(), sp.client() ? store.nextRound() : 0, x.here().round(), x.here().day() == null ? null : x.here().day().day()));
        name = ExportOut.unused(store, d, sp, name, to.dir(), to.each());
        ExportOut.Out o = ExportOut.write(store, d, sp, s.edits(), x, name, to.dir(), to.each(), ps.me());
        return new Done(o, sp.client() && ps.ready() && ps.store() == store && ps.lockNumbers("đã gửi khách hàng"));
    }

    /** Not for the EDT. The file of a design that needs no project, see {@link ExportSpec#ofMemory}. */
    static byte[] ofMemory(ExportDraft.State s, Given.Source here) throws java.io.IOException {
        ProjectData none = ProjectData.build(new ProjectConfig(), List.of(), Map.of(), "");
        return themythofcrawl.project.ProjectWorkbook.xlsx(ExportRunner.make(none, s.spec(), s.edits(), ExportRunner.Extra.NONE.here(here), true).tables());
    }

    /** The file is there: what was used is kept, and the user is shown what comes next. */
    void made(ExportDraft.State s, Done r) {
        ExportSpec sp = s.spec();
        ExportEdits e = sp.client() && ExportOut.asksOnly(sp) ? s.edits().nextRound() : s.edits();
        keep(new ExportDraft.State(sp, e), true);
        ui.web.sheets.made(sp.id(), r);
        Path f = r.out.file();
        if (sp.client()) {
            ui.clientPage.made(r.out.round().dir().getFileName().toString());
            ui.exportPage.reload();
            ui.toastPane.showUndoToast("Đã tạo " + f.getFileName() + ", chưa gửi đi đâu" + (r.locked ? ". STT đã khóa để số trong file không đổi" : ""), "Mở file", () -> Ui.open(ui, f));
            return;
        }
        r.out.files().forEach(x -> ui.exportPage.wrote(x.toFile(), sp.id()));
        ui.exportPage.done(f.toFile(), r.out.files().size() == 1 ? f.getFileName().toString() : r.out.files().size() + " file vào " + Objects.toString(f.getParent().getFileName(), ""));
    }
}
