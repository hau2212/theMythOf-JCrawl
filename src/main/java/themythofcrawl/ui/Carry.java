package themythofcrawl.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.carry.Clones;
import themythofcrawl.carry.Merge;
import themythofcrawl.carry.Pack;
import themythofcrawl.carry.Part;
import themythofcrawl.carry.SharedSettings;
import themythofcrawl.carry.WsDoc;
import themythofcrawl.core.Json;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.store.FolderChange;
import themythofcrawl.store.Machine;
import themythofcrawl.store.Workspaces;

/**
 * V_16.13 (P3 to P5): working on two computers as the user sees it: what the open workspace is (a parent, a child), what a
 * .jcrawl file means on this computer, and the work itself. Nothing here shows anything; what reads or writes files is not for
 * the EDT. The windows are in {@link CarryDialogs}.
 */
final class Carry {
    /** What is known about the open workspace, read off the EDT. */
    record State(Path dir, Clones.Parent parent, Clones.Waiting waiting, List<Clones.Child> children, FolderChange.Done last,
                 List<SharedSettings.Difference> settings) {
        static final State NONE = new State(null, null, Clones.Waiting.NONE, List.of(), null, List.of());

        boolean child() {
            return parent != null;
        }

        /** Children that are still out. */
        List<Clones.Child> out() {
            return children.stream().filter(c -> !c.dropped()).toList();
        }
    }

    static final long LATE_MS = 3L * 24 * 3600 * 1000;
    private static final long AGAIN_MS = 5L * 60 * 1000;

    final MainPanel ui;
    volatile State state = State.NONE;
    private volatile long readAt;
    private volatile boolean reading;
    private volatile boolean again;
    /** The difference that was shown by itself already. */
    private Path askedSettings;

    Carry(MainPanel ui) {
        this.ui = ui;
    }

    private Engine engine() {
        return ui.engine;
    }

    Machine me() {
        return ui.workspaces.machine();
    }

    void renameMachine(String name) {
        Machine m = ui.workspaces.renameMachine(name);
        engine().setMachine(m.id(), m.name());
    }

    /** Where the naming styles of the tracking page are kept. */
    Prefs names() {
        return ui.workspaces.projectPrefs() != null ? ui.workspaces.projectPrefs() : ui.workspaces.prefs();
    }

    SharedSettings settings(boolean tokens) {
        return SharedSettings.of(engine(), names(), me(), tokens);
    }

    Path here() {
        return engine().savedOnDisk() ? Path.of(engine().workspaceLocation()) : null;
    }

    static Path project(Path ws) {
        return ProjectStore.projectDirOf(ws);
    }

    // ------------------------------------------------------------------ what the open workspace is
    /** Reads it again soon (EDT); {@code now} also when it was read a moment ago. */
    void refresh(boolean now) {
        Path dir = here();
        if (dir == null) {
            state = State.NONE;
            return;
        }
        if (reading) {
            again |= now;                                    // perhaps another workspace is open by now
            return;
        }
        if (!now && dir.equals(state.dir()) && System.currentTimeMillis() - readAt < AGAIN_MS) {
            return;
        }
        reading = true;
        SharedSettings mine = settings(false);
        ui.background("carry", () -> {
            try {
                return read(dir, mine);
            } finally {
                readAt = System.currentTimeMillis();
                reading = false;
                if (again) {
                    again = false;
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        if (!stopped) {
                            refresh(true);
                        }
                    });
                }
            }
        }, s -> {
            if (dir.equals(here())) {
                state = s;
                ui.syncCarry();
                if (!s.settings().isEmpty() && !dir.equals(askedSettings) && ui.root().isShowing()) {
                    askedSettings = dir;                     // once per opening, then only from the menu
                    CarryDialogs.settings(ui, project(dir), s.settings(), null, null);
                }
            }
        });
    }

    State read(Path dir, SharedSettings mine) {
        Clones.Parent p = Clones.parent(dir);
        Clones.Waiting w = Clones.Waiting.NONE;
        if (p != null && Workspaces.metaValue(dir, Clones.REPLACED).isBlank()) {
            try {
                w = Clones.waiting(dir, WsDoc.read(dir));
            } catch (RuntimeException e) {
                engine().log("Không đếm được phần chưa trả về bản cha: " + DialogFrame.message(e), null);
            }
        }
        SharedSettings.save(project(dir), mine, me(), ui.workspaces.prefs());
        return new State(dir, p, w, Clones.children(dir), Clones.last(dir), SharedSettings.open(project(dir), mine, me(), ui.workspaces.prefs()));
    }

    /** The dialog about the settings is opened by the caller this time. */
    void askedByHand(Path dir) {
        askedSettings = dir;
    }

    private final javax.swing.Timer soon = new javax.swing.Timer(1500, e -> settingsChanged());

    void start() {
        Machine m = me();
        engine().setMachine(m.id(), m.name());
        soon.setRepeats(false);
        engine().onSetting(k -> javax.swing.SwingUtilities.invokeLater(() -> {
            if (!stopped) {
                soon.restart();                              // several settings are saved one after the other
            }
        }));
    }

    /** They are not saved by the engine. */
    void nameStylesChanged() {
        if (!stopped) {
            soon.restart();
        }
    }

    private volatile boolean stopped;

    void stop() {
        stopped = true;
        soon.stop();
        engine().onSetting(k -> { });
    }

    /** The settings of this computer changed: the project folder follows. */
    private void settingsChanged() {
        Path dir = here();
        if (dir != null && engine().saveHold() == null) {
            SharedSettings mine = settings(false);
            ui.background("settings", () -> SharedSettings.save(project(dir), mine, me(), ui.workspaces.prefs()), x -> { });
        }
    }

    // ------------------------------------------------------------------ what is on this computer
    /** Every workspace folder JCrawl knows here: the usual folder, the open project and those opened lately. */
    List<Path> workspaces() {
        Set<Path> out = new LinkedHashSet<>();
        Path open = here();
        List<Path> projects = new ArrayList<>(ui.workspaces.recentProjects());
        if (open != null) {
            out.add(open.toAbsolutePath().normalize());
            projects.add(0, project(open));
        }
        for (Path p : projects) {
            Workspaces.inProject(p).forEach(i -> out.add(i.dir().toAbsolutePath().normalize()));
        }
        ui.workspaces.list().forEach(i -> out.add(i.dir().toAbsolutePath().normalize()));
        for (Path p : ui.workspaces.recentWorkspaces()) {
            if (Workspaces.info(p) != null) {
                out.add(p.toAbsolutePath().normalize());
            }
        }
        return new ArrayList<>(out);
    }

    /** The other web accounts of the project that can go along: no copies, no children. */
    List<Workspaces.Info> accounts() {
        Path open = here();
        return open == null ? List.of() : Workspaces.inProject(project(open)).stream().filter(i -> !same(i.dir(), open)
                && Workspaces.metaValue(i.dir(), Workspaces.COPY_OF).isEmpty() && Clones.parent(i.dir()) == null).toList();
    }

    /** The open child and the children that came with it for the other web accounts. */
    List<Path> together() {
        Path open = here();
        List<Path> out = new ArrayList<>(List.of(open));
        Clones.Parent p = Clones.parent(open);
        for (Workspaces.Info i : Workspaces.inProject(project(open))) {
            Clones.Parent q = same(i.dir(), open) ? null : Clones.parent(i.dir());
            if (p != null && q != null && q.at() == p.at()) {
                out.add(i.dir());
            }
        }
        return out;
    }

    static boolean same(Path a, Path b) {
        return a != null && b != null && a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize());
    }

    // ------------------------------------------------------------------ taking work along
    /** Null = go on; else why not now. */
    String notNow() {
        if (here() == null) {
            return "Workspace này chỉ có trong bộ nhớ, chưa lưu ra ổ đĩa.";
        }
        if (engine().saveHold() != null) {
            return "JCrawl đang ngừng lưu workspace này. Bấm dòng đỏ ở thanh dưới để xử lý trước.";
        }
        int q = engine().queue().queued() + engine().queue().inFlight();
        return q > 0 ? "Đang gửi lại " + q + " request. Chờ gửi xong hoặc hủy hàng đợi rồi làm lại." : null;
    }

    Clones.Made makeChild(Path file, char[] password, List<Path> list, String machine, boolean images, boolean tokens) {
        return makeChild(file, password, list, machine, images, tokens, Part.ALL);
    }

    Clones.Made makeChild(Path file, char[] password, List<Path> list, String machine, boolean images, boolean tokens, Part part) {
        byte[] set = settings(tokens).bytes();
        ui.project.keepNumbers(project(list.get(0)));
        return engine().whileStill(() -> Clones.carry(file, password, list, me(), new Clones.Options(machine, images, set, part)));
    }

    Clones.Made export(Path file, char[] password, boolean images, Part part) {
        Path ws = here();
        ui.project.keepNumbers(project(ws));
        return engine().whileStill(() -> Clones.export(file, password, ws, me(), new Clones.Options("", images, null, part)));
    }

    /** What the children would give back now, together. */
    Clones.Waiting waiting(boolean all) {
        return engine().whileStill(() -> {
            java.util.TreeSet<Integer> apis = new java.util.TreeSet<>();
            boolean tree = false, files = false;
            int added = 0;
            int deleted = 0;
            int branches = 0;
            int n = 0;
            for (Path p : together()) {
                Clones.Waiting w = all ? Clones.all(p, WsDoc.read(p)) : Clones.waiting(p, WsDoc.read(p));
                int base = n++ * 1_000_000;                  // numbers of two workspaces may be the same
                w.apis().forEach(g -> apis.add(base + g));
                tree |= w.tree();
                files |= w.files();
                added += w.added();
                deleted += w.deleted();
                branches += w.branches();
            }
            return new Clones.Waiting(apis, tree, files, added, deleted, branches);
        });
    }

    /** Null = there is nothing to give back. */
    Clones.Made giveBack(Path file, char[] password, boolean all, boolean images) {
        Path ws = here();
        SharedSettings now = settings(false);
        Set<SharedSettings.Part> open = EnumSet.noneOf(SharedSettings.Part.class);
        SharedSettings.open(project(ws), now, me(), ui.workspaces.prefs()).forEach(d -> open.add(d.part()));
        byte[] set = SharedSettings.changedSince(ws, now, open);
        ui.project.keepNumbers(project(ws));
        Clones.Made m = engine().whileStill(() -> Clones.giveBack(file, password, together(), me(), all, new Clones.Options("", images, set)));
        if (m != null) {
            agree(ws, now, open);
        }
        return m;
    }

    /** What parent and child both know now; parts that are still open stay as they came. */
    private static void agree(Path child, SharedSettings now, Set<SharedSettings.Part> open) {
        SharedSettings was = SharedSettings.agreedOn(child);
        SharedSettings next = new SharedSettings();
        for (SharedSettings.Part p : now.parts()) {
            SharedSettings.Piece keep = open.contains(p) && was != null ? was.get(p) : now.get(p);
            next.put(p, keep == null ? now.get(p) : keep);
        }
        SharedSettings.agreed(child, next);
    }

    // ------------------------------------------------------------------ a file is brought in
    /** What one workspace of a file means on this computer. */
    record Item(Map<String, Object> item, What what, Path dir, List<Path> older) {
        String name() {
            return Json.str(item, "name", "Workspace");
        }

        String project() {
            return Json.str(item, "project", "");
        }

        int apis() {
            return (int) Json.num(item, "apis", 0);
        }
    }

    enum What {
        /** A child for this computer. */
        NEW_CHILD,
        /** This child is here already ({@code dir}). */
        CHILD_HERE,
        /** Its parent is on this very computer ({@code dir}). */
        PARENT_HERE,
        /** Comes back to its parent ({@code dir}). */
        RETURN,
        /** Its parent is not on this computer. */
        RETURN_LOST,
        /** Someone's workspace. */
        WORKSPACE
    }

    Pack.Opened open(Path file, char[] password) throws IOException {
        Path base = ui.workspaces.base();
        Files.createDirectories(base);
        return Pack.open(file, password, base);              // the same disk as where it goes
    }

    List<Item> look(Pack.Opened pack) {
        List<Path> all = workspaces();
        List<Item> out = new ArrayList<>();
        for (Map<String, Object> it : pack.items()) {
            String id = Json.str(it, "id", "");
            String clone = Json.str(it, "clone", "");
            switch (pack.kind()) {
                case CLONE -> {
                    Path here = Clones.local(all, clone);
                    Path parent = all.stream().filter(p -> Workspaces.metaValue(p, "id").equals(id) && Clones.child(p, clone) != null).findFirst().orElse(null);
                    out.add(here != null ? new Item(it, What.CHILD_HERE, here, List.of())
                            : parent != null ? new Item(it, What.PARENT_HERE, parent, List.of())
                            : new Item(it, What.NEW_CHILD, null, Clones.older(all, id, clone)));
                }
                case RETURN -> {
                    String of = Json.str(it, "parent", "");
                    Path parent = all.stream().filter(p -> Clones.child(p, clone) != null).findFirst()
                            .orElse(all.stream().filter(p -> Workspaces.metaValue(p, "id").equals(of)).findFirst().orElse(null));
                    out.add(new Item(it, parent == null ? What.RETURN_LOST : What.RETURN, parent, List.of()));
                }
                default -> out.add(new Item(it, What.WORKSPACE, null, List.of()));
            }
        }
        return out;
    }

    /** Folders of the workspaces that were added; the first one is opened. */
    List<Path> add(Pack.Opened pack, List<Item> items, boolean olderToo) throws IOException {
        List<Path> out = new ArrayList<>();
        for (Item i : items) {
            Path dir = Clones.unpack(pack, i.item(), ui.workspaces.base());
            if (olderToo) {
                for (Path old : i.older()) {
                    if (same(old, here())) {
                        engine().whileStill(() -> Clones.mergeOlder(dir, old, me(), engine().lineUp()));
                    } else {
                        Clones.mergeOlder(dir, old, me(), engine().lineUp());
                    }
                }
            }
            out.add(dir);
        }
        if (!out.isEmpty()) {
            engine().open(ui.workspaces.open(out.get(0)));
        }
        return out;
    }

    /** One workspace of a return into its parent, which is opened for it. */
    Clones.Outcome merge(Pack.Opened pack, Item i) {
        if (!same(i.dir(), here())) {
            engine().open(ui.workspaces.open(i.dir()));
        }
        String no = notNow();
        if (no != null) {
            throw new IllegalStateException(no);
        }
        ui.project.keepNumbers(project(i.dir()));            // what was caught here just now has its number before the others come
        Clones.Outcome o = engine().whileStill(() -> Clones.mergeReturn(i.dir(), pack, i.item(), me(), engine().lineUp()), () -> ui.workspaces.open(i.dir()));
        after(o);
        return o;
    }

    private void after(Clones.Outcome o) {
        if (o.result().otherList) {
            engine().retag();
        }
        engine().log("Đã gộp từ " + o.from() + ": thêm " + o.result().newLines() + " API, cập nhật " + o.result().updated.size()
                + ", xóa " + o.result().delete.size() + ", khác nhau " + o.result().conflicts.size(), null);
    }

    /** What merging another workspace into the open one would do; nothing is written. */
    Clones.Outcome preview(Clones.Source from) {
        Path ws = here();
        return engine().whileStill(() -> Clones.mergeOther(ws, from, null, false, me(), engine().lineUp()));
    }

    Clones.Outcome mergeOther(Clones.Source from, Function<Merge.Conflict, Merge.Take> choose) {
        Path ws = here();
        String no = notNow();
        if (no != null) {
            throw new IllegalStateException(no);
        }
        Clones.Outcome o = engine().whileStill(() -> Clones.mergeOther(ws, from, choose, true, me(), engine().lineUp()), () -> ui.workspaces.open(ws));
        after(o);
        return o;
    }

    /** Null = there is no merge to take back. */
    Clones.Undone undo() {
        Path ws = here();
        String no = notNow();
        if (no != null) {
            throw new IllegalStateException(no);
        }
        return engine().whileStill(() -> Clones.undo(ws, me()), () -> ui.workspaces.open(ws));
    }

    /** The settings that came with a return and are not the same here. */
    List<SharedSettings.Difference> settingsOf(Pack.Opened pack, Path ws) {
        SharedSettings s = SharedSettings.read(pack.dir().resolve(SharedSettings.FILE));
        return s == null ? List.of() : SharedSettings.compare(s, settings(s.tokens())).stream()
                .filter(d -> !SharedSettings.decided(ui.workspaces.prefs(), project(ws), d)).toList();
    }

    /**
     * What the user chose for each part. {@code take} of the project, the rest stays as it is on this computer; both are remembered.
     *
     * @param gids numbers of the APIs there to those here; null = the same
     */
    SharedSettings.Applied decide(Path project, List<SharedSettings.Difference> all, Set<SharedSettings.Part> take, Map<Integer, Integer> gids) {
        SharedSettings from = new SharedSettings();
        all.forEach(d -> from.put(d.part(), d.there()));
        SharedSettings.Applied a = SharedSettings.apply(from, take, engine(), names(), gids);
        all.forEach(d -> SharedSettings.decide(ui.workspaces.prefs(), project, d));
        Path ws = here();
        if (ws != null && Clones.parent(ws) != null) {
            SharedSettings now = settings(false);
            Set<SharedSettings.Part> open = EnumSet.allOf(SharedSettings.Part.class);
            all.forEach(d -> open.remove(d.part()));
            agree(ws, now, open);
        }
        return a;
    }
}
