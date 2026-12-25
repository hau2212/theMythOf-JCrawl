package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportEdits;
import themythofcrawl.export.ExportOut;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.export.ExportStore;
import themythofcrawl.export.ExportStore.Kept;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectSync;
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

    private record Write(ExportStore to, ProjectConfig cfg, String id, ExportDraft.State state, boolean used) {
    }

    private final MainPanel ui;
    private ExportStore store;
    private ProjectStore project;
    private List<Kept> kept = List.of();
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
            store = now == null ? null : new ExportStore(now.dir());
            kept = List.of();
            tell();
        }
        if (now == null) {
            then.run();
            return;
        }
        ExportStore from = store;
        ProjectConfig cfg = now.config();
        ui.background("export-designs", () -> all(from, cfg), l -> {
            if (from != store) {
                return;
            }
            if (waiting.isEmpty() && !writing && !l.equals(kept)) {                  // else what is on its way is newer
                kept = l;
                tell();
            }
            String no = from.broken();
            if (!no.isEmpty() && !no.equals(told)) {
                told = no;
                ui.flash("Không đọc được các mẫu xuất file đã lưu, file cũ để ở " + no);
            }
            then.run();
        });
    }

    /** The settings of the project can change while they are read. */
    private static List<Kept> all(ExportStore s, ProjectConfig cfg) {
        for (int i = 0;; i++) {
            try {
                return s.all(cfg);
            } catch (java.util.ConcurrentModificationException e) {
                if (i == 5) {
                    throw e;
                }
            }
        }
    }

    /**
     * Goes to the project the designs are of, also when another one has been opened meanwhile.
     *
     * @param used a file was just made with it
     */
    void keep(ExportDraft.State s, boolean used) {
        if (store == null) {
            return;
        }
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

    /** The settings of the project that is open; without one the ones a new project begins with. */
    static ProjectConfig config(MainPanel ui) {
        return ui.project.ready() ? ui.project.config() : new ProjectConfig();
    }

    ExportDraft.State state(String id) {
        Kept k = get(id);
        return k == null ? new ExportDraft.State(ExportStore.usual(id, config(ui)), ExportEdits.NONE) : new ExportDraft.State(k.spec(), k.edits());
    }

    // ------------------------------------------------------------------ what can be done with a design
    /** The way it is without anything of the user: as it comes, for a design of the user's own as it was kept. */
    ExportSpec usual(ExportSpec s) {
        ExportSpec u = ExportStore.usual(s.id(), config(ui));
        Kept k = get(s.id());
        return u != null ? u : k != null ? k.spec() : s;
    }

    /** The design from the start that is for the same reader and the same thing. */
    static String nearest(ExportSpec s) {
        boolean asks = ExportOut.asksOnly(s);
        return s.client() ? asks ? ExportSpec.ASK : ExportSpec.REPORT : asks ? ExportSpec.TEAM_ASK : ExportSpec.TEAM;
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
        d.spec().into(config(ui));
        ui.project.saveConfig("Sheet và cột của báo cáo dự án");
        ui.project.edited();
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
        if (k != null && k.own()) {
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
                if (w.state == null) {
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
                @SuppressWarnings("unchecked")
                List<Kept> l = (List<Kept>) r[0];
                if (!l.equals(kept)) {
                    kept = l;
                    tell();
                }
            }
            write();
        });
    }

    // ------------------------------------------------------------------ what a file is made of
    /** The rest a file needs besides the rows. Not for the EDT: it reads the log. */
    static ExportRunner.Extra extra(ProjectStore store, ProjectSync sync, List<String> only) {
        ExportRunner.Extra x = new ExportRunner.Extra(store.logTail(500), sync == null ? null : sync::remoteImage, sync == null ? null : sync::imageLink, java.util.Set.of());
        return only.isEmpty() ? x : x.only(only);
    }

    /**
     * @param seen  the numbers of the project when it was read, null = there were none yet
     * @param wrong why it could not be read, "" = it could
     */
    record Read(ProjectData d, ExportRunner.Extra x, ProjectData seen, String wrong) {
        /** The project says something else by now. It is read again all the time, mostly with nothing new in it. */
        boolean old(ProjectData now) {
            return now != null && seen != null && now != seen && now.sign() != seen.sign() && (d == null || now.sign() != d.sign());
        }
    }

    /** Reads the project as it is at this moment, in the background. */
    void data(List<String> only, java.util.function.Consumer<Read> then) {
        ProjectService ps = ui.project;
        ProjectStore from = ps.store();
        ProjectSync sync = ps.sync();
        ProjectData seen = ps.seen();
        ui.background("export-read", () -> {
            try {
                ProjectData d = ps.buildNow();
                return d == null ? new Read(null, null, seen, "Workspace này chưa lưu trên đĩa.") : new Read(d, extra(from, sync, only), seen, "");
            } catch (RuntimeException | OutOfMemoryError e) {
                return new Read(null, null, seen, DialogFrame.message(e));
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
        String name = ExportOut.fileName(to.name(), ExportOut.name(sp, store.config(), sp.client() ? store.nextRound() : 0));
        name = ExportOut.unused(store, d, sp, name, to.dir(), to.each());
        ExportOut.Out o = ExportOut.write(store, d, sp, s.edits(), x, name, to.dir(), to.each(), ps.me());
        return new Done(o, sp.client() && ps.ready() && ps.store() == store && ps.lockNumbers("đã gửi khách hàng"));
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
