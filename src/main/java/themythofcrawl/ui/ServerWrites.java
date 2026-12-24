package themythofcrawl.ui;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.Text;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.server.WriteLog;
import themythofcrawl.server.WriteLog.Batch;
import themythofcrawl.server.WriteLog.Line;
import themythofcrawl.server.WriteLog.State;
import themythofcrawl.server.WriteLog.Want;
import themythofcrawl.server.WriteOne;

/**
 * V_16.17: writes names, notes and owners on the tracking server, one line after the other on the tracking thread, also between two
 * pages of a round that is being read. Can be stopped, goes on later, and is taken back as a whole. What the pages show is worked out
 * once, at the end. The caller has asked the user before.
 */
final class ServerWrites {
    /** How far it is. {@code at}: lines looked at, of {@code of}. */
    record Running(String batch, String what, int at, int of, int there, int clash, int failed, boolean stopping) {
    }

    /** Between two lines, so that the server is not flooded. */
    int gapMs = 100;
    private final MainPanel ui;
    private final TrackingService svc;
    private final List<Runnable> watching = new CopyOnWriteArrayList<>();
    private volatile WriteLog log = WriteLog.open(null, "");
    private volatile Running running;
    private volatile Run run;

    ServerWrites(MainPanel ui, TrackingService svc) {
        this.ui = ui;
        this.svc = svc;
    }

    /** Hears every line that was written, on the EDT. */
    void onProgress(Runnable r) {
        watching.add(r);
    }

    private void tell() {
        SwingUtilities.invokeLater(() -> watching.forEach(r -> Ui.runSafe("Server", r)));
    }

    /** Null = nothing is being written. */
    Running running() {
        return running;
    }

    WriteLog log() {
        return log;
    }

    /** On the tracking thread: the log of the round and the workspace that are open now. */
    void open(java.nio.file.Path workspace, String round) {
        log = WriteLog.open(workspace, round);
        tell();
    }

    // ------------------------------------------------------------------ what can be asked for
    /**
     * EDT. Writes these lines of the round at {@code at}; {@code end} hears the outcome on the EDT. False = something is being written
     * already, or there is nothing to write.
     */
    boolean start(String what, String at, List<Want> wants, String takesBack, Consumer<Outcome> end) {
        if (running != null || wants.isEmpty()) {
            return false;
        }
        TrackingConfig c = svc.config();
        running = new Running("", what, 0, wants.size(), 0, 0, 0, false);
        WriteLog to = log;
        svc.urgent(() -> {
            Batch b;
            try {
                b = to.begin(who(c), what, at, c.round(), takesBack, wants);
            } catch (UncheckedIOException e) {
                running = null;
                ended(end, new Outcome(null, "Không lưu được lịch sử ghi vào workspace, nên chưa ghi gì lên server: " + DialogFrame.message(e.getCause())));
                return;
            }
            go(to, b, all(b), at, end);
        });
        tell();
        return true;
    }

    /** Goes on with what {@code b} has left ({@code failed}: with what failed too). */
    boolean resume(Batch b, boolean failed, Consumer<Outcome> end) {
        List<Integer> todo = new ArrayList<>();
        for (int i = 0; i < b.lines().size(); i++) {
            State s = b.lines().get(i).state();
            if (s == State.LEFT || s == State.SENDING || failed && s == State.FAILED) {
                todo.add(i);
            }
        }
        String at = svc.place();
        if (running != null || todo.isEmpty() || !WriteLog.mark(at).equals(b.place()) || log.of(b.id()) == null) {
            return false;
        }
        running = new Running(b.id(), b.what(), 0, todo.size(), 0, 0, 0, false);
        WriteLog to = log;
        svc.urgent(() -> go(to, to.of(b.id()), todo, at, end));
        tell();
        return true;
    }

    private static List<Integer> all(Batch b) {
        return new ArrayList<>(java.util.stream.IntStream.range(0, b.lines().size()).boxed().toList());
    }

    /** After the line that is being written. */
    void stop() {
        Run r = run;
        Running n = running;
        if (n != null) {
            running = new Running(n.batch, n.what, n.at, n.of, n.there, n.clash, n.failed, true);
        }
        if (r != null) {
            r.stop = true;
        } else {
            early = true;
        }
        tell();
    }

    /** "Dừng" before the first line was reached. */
    private volatile boolean early;

    /** The lines somebody else changed stay as they are on the server. */
    void keep(List<WriteLog.Clash> of, Runnable done) {
        WriteLog to = log;
        svc.urgent(() -> {
            for (WriteLog.Clash x : of) {
                Batch b = to.of(x.batch());
                if (b != null) {
                    Line l = b.lines().get(x.line());
                    set(to, b.id(), x.line(), new Line(l.want(), State.KEPT, "", l.now(), l.who(), System.currentTimeMillis()));
                }
            }
            tell();
            SwingUtilities.invokeLater(() -> Ui.runSafe("Server", done));
        });
    }

    private static String who(TrackingConfig c) {
        return Text.blank(c.myServerUser()) ? "" : c.myServerUser();
    }

    // ------------------------------------------------------------------ one line after the other
    /** {@code why}: what stopped it before the end, "" = the user, or nothing did. {@code batch} null = it never began. */
    record Outcome(Batch batch, String why) {
    }

    private void ended(Consumer<Outcome> end, Outcome o) {
        tell();
        SwingUtilities.invokeLater(() -> Ui.runSafe("Server", () -> end.accept(o)));
    }

    /** Never throws: the disk may be full while the server already has the line. */
    private void set(WriteLog to, String id, int i, Line l) {
        try {
            to.set(id, i, l);
        } catch (UncheckedIOException e) {
            ui.engine.log("Không lưu được lịch sử ghi lên server: " + DialogFrame.message(e.getCause()), null);
        }
    }

    private void go(WriteLog to, Batch b, List<Integer> todo, String at, Consumer<Outcome> end) {
        Run r = new Run(to, b.id(), todo, at, end);
        r.stop = early;
        early = false;
        run = r;
        r.next();
    }

    private final class Run implements TrackingClient.Watch {
        private final WriteLog to;
        private final String id;
        private final List<Integer> todo;
        private final String at;
        private final Consumer<Outcome> end;
        private final TrackingConfig c = svc.config();
        private final TrackingClient client = svc.clients.apply(c);
        private final Map<String, ServerItem> got = new LinkedHashMap<>();
        private int k, there, clash, failed;
        private String why = "";
        volatile boolean stop;

        Run(WriteLog to, String id, List<Integer> todo, String at, Consumer<Outcome> end) {
            this.to = to;
            this.id = id;
            this.todo = todo;
            this.at = at;
            this.end = end;
        }

        @Override
        public boolean pause(long ms) {
            try {
                for (long left = ms; left > 0 && !stop; left -= 50) {
                    Thread.sleep(Math.min(50, left));
                }
                return !stop;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        private boolean moved() {
            return !svc.place().equals(at);
        }

        void next() {
            if (k > 0) {
                pause(gapMs);
            }
            if (moved()) {
                why = TrackingService.MOVED;
            } else if (!svc.tokens.present()) {
                why = "Chưa nhập token";
            }
            if (!why.isEmpty() || stop || k >= todo.size()) {
                finish();
                return;
            }
            try {
                one(todo.get(k));
            } catch (RuntimeException e) {
                why = DialogFrame.message(e);
            }
            Batch b = to.of(id);
            running = new Running(id, b == null ? "" : b.what(), k, todo.size(), there, clash, failed, stop);
            tell();
            if (k >= todo.size() || !why.isEmpty() || stop) {
                finish();
            } else {
                svc.urgent(this::next);
            }
        }

        private void one(int i) {
            Batch b = to.of(id);
            Want w = b.lines().get(i).want();
            WriteOne.Done d = WriteOne.run(client, c, svc.tokens.get(), w, this, () -> !moved(),
                    () -> set(to, id, i, new Line(w, State.SENDING, "", Map.of(), "", System.currentTimeMillis())));
            State s = d.line().state();
            if (d.item() != null) {
                got.put(w.id(), d.item());
                svc.seen(d.item());
            }
            if ((d.lost() || d.refused() || stop) && s == State.FAILED) {         // the next one would end the same way
                set(to, id, i, new Line(w, State.LEFT, d.line().why(), d.line().now(), "", d.line().at()));
                why = stop ? "" : d.refused() ? "Token sai hoặc hết hạn" : "Mất kết nối tới server";
                return;
            }
            set(to, id, i, d.line());
            if (s == State.LEFT) {
                why = TrackingService.MOVED;
                return;
            }
            k++;
            there += s.there() ? 1 : 0;
            clash += s == State.CLASH ? 1 : 0;
            failed += s == State.FAILED || s == State.SENDING ? 1 : 0;
            if (d.lost()) {
                why = "Mất kết nối tới server";
            }
            if (s == State.DONE) {
                StringBuilder sb = new StringBuilder();
                w.to().forEach((f, v) -> sb.append(ServerEditor.FIELD_LABEL.get(f)).append(": \"").append(w.from().get(f)).append("\" thành \"").append(v).append("\"  "));
                ui.engine.log("Server theo dõi, round " + c.round() + ": " + w.method() + " " + w.path() + ", " + sb.toString().trim(), null);
            }
        }

        private void finish() {
            Batch b = to.of(id);
            run = null;
            running = null;
            if (!got.isEmpty() && !moved()) {
                Map<String, Map<String, String>> mine = new LinkedHashMap<>();
                if (b != null) {
                    b.lines().stream().filter(l -> l.state().there()).forEach(l -> mine.put(l.want().id(), l.now()));
                }
                svc.wrote(c, got, mine);
            }
            if (b != null) {
                ActivityLog.add(ActivityLog.Kind.ENGINE, "Server theo dõi, " + b.what() + ": " + b.there() + " / " + b.lines().size() + " dòng" + (why.isEmpty() ? "" : ". " + why), "");
            }
            ended(end, new Outcome(b, why));
        }
    }
}
