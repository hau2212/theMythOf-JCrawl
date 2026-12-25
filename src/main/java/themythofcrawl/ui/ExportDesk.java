package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.swing.Timer;

import themythofcrawl.export.ExportDraft;
import themythofcrawl.export.ExportRunner;
import themythofcrawl.export.ExportRunner.Extra;
import themythofcrawl.export.ExportRunner.Look;
import themythofcrawl.export.ExportRunner.Made;
import themythofcrawl.export.ExportSpec;
import themythofcrawl.project.ProjectData;

/**
 * V_16.18: one file on the desk: how it is to look, what was changed in it, and what comes of it with the data of the project. The page "Xuất file"
 * and the review window show the same one. Working it out runs in the background, once at a time; when there were changes meanwhile it runs again,
 * so what is shown last is what was wished last. EDT.
 */
final class ExportDesk {
    /**
     * A sheet the way it will be in the file.
     *
     * @param tab   which one it is
     * @param shape the design it was made with, which can be older than the one of the draft
     * @param look  null = it cannot be changed: words of JCrawl, or pictures
     */
    record Seen(Tab tab, ExportDraft.State shape, Look look, themythofcrawl.project.ProjectWorkbook.Table table) {
    }

    /** @param sheet "" = JCrawl adds it by itself; {@code nth} which one of its kind, {@code name} as in the file */
    record Tab(String sheet, int nth, String name, int rows) {
        boolean same(Tab o) {
            return o != null && sheet.equals(o.sheet) && nth == o.nth && (!sheet.isEmpty() || name.equals(o.name));
        }
    }

    /** The first wait after a change, the longest one. */
    private static final int SOON = 40, LATER = 300;

    final ExportDraft draft;
    private final MainPanel ui;
    private final List<Runnable> listeners = new ArrayList<>();
    private final Timer soon = new Timer(SOON, e -> start());
    /** First it is busy, then it says so: else a page that listens takes the table of before for the one of now. */
    private final Runnable changed = () -> {
        later();
        tell();
    };
    private ProjectData data;
    private Extra extra = Extra.NONE;
    private Tab want;
    private Seen seen;
    private Made made;
    private ExportDraft.State madeOf;
    private List<Tab> tabs = List.of();
    private String wrong = "";
    private boolean running, again, closed;
    /** What was begun before {@link #clear} is of no use any more. */
    private int turn;

    ExportDesk(MainPanel ui, ExportDraft draft) {
        this.ui = ui;
        this.draft = draft;
        soon.setRepeats(false);
        draft.onChange(changed);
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

    /** Nothing is worked out any more. */
    void close() {
        closed = true;
        draft.forget(changed);                            // it may be open on the web as well
        soon.stop();
        listeners.clear();
    }

    // ------------------------------------------------------------------ what it is made of
    void with(ProjectData d, Extra x) {
        data = d;
        extra = x;
        later();
    }

    /** The project is another one. */
    void clear() {
        data = null;
        extra = Extra.NONE;
        seen = null;
        made = null;
        madeOf = null;
        tabs = List.of();
        wrong = "";
        turn++;
        soon.stop();
        tell();
    }

    ProjectData data() {
        return data;
    }

    Extra extra() {
        return extra;
    }

    /** The sheet to show. */
    void show(Tab t) {
        if (t != null && !t.same(want)) {
            want = t;
            later();
            tell();
        }
    }

    void show(String sheet) {
        show(new Tab(sheet, 0, "", 0));
    }

    /** It has rows of the project, it is not about the file. */
    private static boolean rows(ExportSpec.Sheet s) {
        return !themythofcrawl.project.Columns.of(s.type()).isEmpty() && s.type().group != themythofcrawl.project.SheetDef.Type.Group.FILE;
    }

    /** The sheet with rows is what the user wants to see, not the one with words of ours. */
    void showFirst() {
        ExportSpec s = draft.spec();
        s.sheets().stream().filter(x -> x.on() && rows(x)).findFirst().or(() -> s.sheets().stream().findFirst()).ifPresent(x -> show(x.id()));
    }

    // ------------------------------------------------------------------ what comes of it
    /** Null = nothing yet. */
    Seen seen() {
        return seen;
    }

    /** The numbers of the file, null = nothing yet. */
    Made made() {
        return made;
    }

    /** The numbers are those of the file as it is now. */
    boolean current() {
        return !running && !soon.isRunning() && madeOf == draft.state() && made != null;
    }

    boolean busy() {
        return running || soon.isRunning();
    }

    /** Why it could not be worked out, "" = it could. */
    String wrong() {
        return wrong;
    }

    /** The sheets of the file, in their order. */
    List<Tab> tabs() {
        return tabs;
    }

    /** The one that is shown or was asked for. */
    Tab tab() {
        return want == null ? null : tabs.stream().filter(t -> t.same(want)).findFirst().orElse(want);    // asked for by its id it has no name yet
    }

    void later() {
        if (closed || data == null) {
            return;
        }
        if (running) {
            again = true;
        } else {
            soon.restart();
        }
    }

    /** What a turn found: the sheet first, the whole file after it. */
    private record Got(Seen seen, Made made, String wrong, long took) {
    }

    private void start() {
        if (closed || data == null) {
            return;
        }
        if (running) {
            again = true;
            return;
        }
        running = true;
        again = false;
        ProjectData d = data;
        Extra x = extra;
        ExportDraft.State s = draft.state();
        Tab t = want;
        long at = System.nanoTime();
        int of = turn;
        ui.background("export-look", () -> {
            try {
                return new Got(t == null || t.sheet.isEmpty() ? null : look(d, s, x, t), null, "", (System.nanoTime() - at) / 1_000_000);
            } catch (RuntimeException | OutOfMemoryError e) {
                return new Got(null, null, DialogFrame.message(e), 0);
            }
        }, g -> {
            if (closed || gone(of)) {
                return;
            }
            if (g.seen != null && g.seen.tab.same(want)) {
                seen = g.seen;
            }
            if (!g.wrong.isEmpty() || again) {
                end(g);
                return;
            }
            try {
                tell();
            } finally {
                make(d, x, s, g.took, of);                       // whoever listens and fails must not leave the numbers at "Đang tính"
            }
        });
    }

    private void make(ProjectData d, Extra x, ExportDraft.State s, long took, int of) {
        ui.background("export-count", () -> {
            try {
                return new Got(null, ExportRunner.make(d, s.spec(), s.edits(), x, false), "", took);
            } catch (RuntimeException | OutOfMemoryError e) {
                return new Got(null, null, DialogFrame.message(e), 0);
            }
        }, m -> {
            if (closed || gone(of)) {
                return;
            }
            if (m.made != null) {
                made = m.made;
                madeOf = s;
                count(s);
            }
            end(m);
        });
    }

    private boolean gone(int of) {
        if (of == turn) {
            return false;
        }
        running = again = false;
        later();
        return true;
    }

    private void end(Got g) {
        running = false;
        wrong = g.wrong;
        soon.setInitialDelay((int) Math.clamp(g.took, SOON, LATER));
        if (again) {
            again = false;
            soon.restart();
        }
        tell();
    }

    private static Seen look(ProjectData d, ExportDraft.State s, Extra x, Tab t) {
        Look l = ExportRunner.look(d, s.spec(), s.edits(), x, t.sheet, t.nth);
        return l == null ? null : new Seen(t, s, l, l.table());
    }

    private void count(ExportDraft.State s) {
        List<Tab> l = new ArrayList<>();
        for (ExportRunner.Size z : made.sizes()) {
            int nth = (int) l.stream().filter(t -> !t.sheet.isEmpty() && t.sheet.equals(z.sheet())).count();
            l.add(new Tab(z.sheet(), nth, z.name(), z.rows()));
        }
        tabs = List.copyOf(l);
        Tab now = want;
        if (tabs.stream().noneMatch(t -> t.same(now)) && !tabs.isEmpty()) {      // the sheet that was shown is not in the file any more
            want = tabs.stream().filter(t -> !t.sheet.isEmpty() && !Objects.requireNonNull(s.spec().sheet(t.sheet)).cols().isEmpty() && s.spec().sheet(t.sheet).type().group != themythofcrawl.project.SheetDef.Type.Group.FILE).findFirst().orElse(tabs.get(0));
            again = !want.sheet.isEmpty();
        }
        if (want != null && want.sheet.isEmpty()) {
            made.tables().stream().filter(t -> t.name().equals(want.name)).findFirst().ifPresent(t -> seen = new Seen(want, s, null, t));
        }
    }

    /** What the size of the shown sheet is, null = not known. */
    ExportRunner.Size size() {
        if (made == null || want == null) {
            return null;
        }
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).same(want)) {
                return made.sizes().get(i);
            }
        }
        return null;
    }

    ExportSpec spec() {
        return draft.spec();
    }
}
