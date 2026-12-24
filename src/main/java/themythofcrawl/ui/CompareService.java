package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

import themythofcrawl.app.Adopt;
import themythofcrawl.app.BurpHistory;
import themythofcrawl.app.Compare;
import themythofcrawl.app.Compare.Remote;
import themythofcrawl.app.Compare.View;
import themythofcrawl.app.Compare.Want;
import themythofcrawl.app.Marking;
import themythofcrawl.app.SameApi;
import themythofcrawl.core.PushMemory;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.server.ServerItem;

/**
 * V_16.16 "Đối chiếu": works out the comparison for the page and for Hộp việc, so both show one number. It is worked out again when the
 * workspace, the round or Burp's history changed, but only while somebody looks. EDT, except the work itself: that runs one thing after
 * the other on a thread of its own.
 */
final class CompareService {
    /** Before the history was read once, all of it counts. */
    private static final int ALL = Integer.MAX_VALUE;
    /** What was pushed is looked for in the round so often by itself. */
    private static final int LOOKS = 3;

    final BurpHistory history;
    final Compare compare;
    final Adopt adopt;
    final Marking marking;
    private final MainPanel ui;
    private final List<Runnable> listeners = new ArrayList<>();
    /** Who shows something of it now. */
    private final List<BooleanSupplier> watching = new ArrayList<>();
    private final ThreadPoolExecutor exec = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "JCrawl-compare");
        t.setDaemon(true);
        return t;
    });
    /** Several changes at once are one. */
    private final Timer soon = new Timer(250, e -> look());
    private final Timer arrived = new Timer(0, e -> askRound());
    private int asked;
    private View view;
    private String wrong = "";
    private int seen = ALL;
    private boolean looking, reading;
    private boolean stale = true;
    private int turn;
    /** Wait for a look that starts from now on. */
    private final List<Consumer<View>> then = new ArrayList<>();

    CompareService(MainPanel ui) {
        this.ui = ui;
        history = ui.burpHistory;
        compare = new Compare(ui.engine, history);
        adopt = new Adopt(ui.engine, history);
        marking = ui.marking;
        exec.allowCoreThreadTimeOut(true);
        soon.setRepeats(false);
        arrived.setRepeats(false);
        ui.tracking.addListener(this::changed);
        ui.autoPush.addListener(this::changed);
    }

    void close() {
        soon.stop();
        arrived.stop();
        exec.shutdownNow();
        try {
            exec.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    void onChange(Runnable r) {
        listeners.add(r);
    }

    void shownBy(BooleanSupplier s) {
        watching.add(s);
    }

    private void fire() {
        listeners.forEach(r -> Ui.runSafe("Đối chiếu", r));
    }

    // ------------------------------------------------------------------ what there is
    /** Null = not worked out yet. */
    View view() {
        return view;
    }

    /** Why the last look came to nothing. */
    String wrong() {
        return wrong;
    }

    /** Burp's history is being read, or the comparison worked out for the first time. */
    boolean busy() {
        return reading || looking && view == null;
    }

    boolean looking() {
        return looking || reading || stale && watched();
    }

    /** "Còn n việc cần quyết định", the same number wherever it is shown. */
    int todo() {
        return view == null ? 0 : view.todo();
    }

    // ------------------------------------------------------------------ when
    /** Something it is made of is another now. */
    void changed() {
        stale = true;
        if (watched() && !soon.isRunning()) {
            soon.start();
        }
    }

    private boolean watched() {
        return watching.stream().anyMatch(BooleanSupplier::getAsBoolean);
    }

    /** Somebody looks at it from now on. */
    void shown() {
        if (stale) {
            changed();
        }
    }

    /** With every tick of the window. */
    void tick() {
        if (!watched()) {
            return;
        }
        history.poke();                          // only what is new, and not more often than every few seconds
        if (stale && !looking && !reading && !soon.isRunning()) {
            soon.start();
        }
    }

    /** Another workspace: nothing of the old one stays. */
    void follow() {
        turn++;
        view = null;
        wrong = "";
        seen = ALL;
        looking = false;
        reading = false;
        then.clear();
        arrived.stop();
        fire();
        changed();
    }

    /** Works it out now; {@code t} hears the outcome, after {@link #onChange}. */
    void look(Consumer<View> t) {
        then.add(t);
        look();
    }

    /** With the requests that came since the last reading too. */
    void lookAtAll(Consumer<View> t) {
        seen = ALL;
        then.add(t);
        read();
    }

    private void look() {
        soon.stop();
        if (looking || reading) {
            stale = true;
            return;
        }
        if (history.state() == BurpHistory.State.WAITING) {
            read();
            return;
        }
        looking = true;
        stale = false;
        Want w = want();
        int at = turn;
        List<Consumer<View>> told = List.copyOf(then);
        then.clear();
        run(() -> compare.look(w), v -> {
            if (at == turn) {
                looking = false;
                view = v;
                wrong = "";
                if (seen == ALL && v.history() && !reading) {
                    seen = v.seen();
                }
                history.poke();                  // the hosts that count are known now: what the site answered there is read
                fire();
                told.forEach(t -> Ui.runSafe("Đối chiếu", () -> t.accept(v)));
                if (!then.isEmpty()) {
                    soon.restart();
                } else if (stale) {
                    changed();
                }
            }
        }, why -> {
            if (at == turn) {
                looking = false;
                wrong = why;
                if (view != null) {
                    ui.flash("Chưa đối chiếu lại được: " + why);
                }
                fire();
            }
        });
    }

    /** "Đọc phần mới": every request until now counts, and the round is read again too. */
    void readNew(Consumer<View> t) {
        ui.engine.decisions().read(System.currentTimeMillis());
        if (ui.tracking.ready()) {
            ui.tracking.refresh(false);
        }
        lookAtAll(t);
    }

    private void read() {
        if (reading) {
            return;
        }
        reading = true;
        int at = turn;
        fire();
        run(() -> {
            history.soon();
            history.await();
            return null;
        }, x -> {
            if (at == turn) {
                reading = false;
                if (history.state() == BurpHistory.State.WAITING) {
                    wrong = "Burp chưa trả history";
                    fire();
                } else {
                    look();
                }
            }
        }, why -> {
            if (at == turn) {
                reading = false;                 // it goes on reading: the end of that is a change
                wrong = why;
                fire();
            }
        });
    }

    /** What was pushed takes a while to show in the round: looks for it by itself, three times, each time later. */
    void lookForPushed() {
        asked = 0;
        arrived.setInitialDelay((int) Math.min(120_000, ui.autoPush.arriveMs + 1_000));
        arrived.restart();
    }

    private void askRound() {
        ui.tracking.refresh(false);
        if (++asked < LOOKS && !waiting().isEmpty()) {
            arrived.setInitialDelay((int) Math.min(120_000, (ui.autoPush.arriveMs + 1_000) << asked));
            arrived.restart();
        }
    }

    /** Pushed, and not in the round when it was read last. */
    List<Compare.Entry> waiting() {
        return view == null ? List.of() : view.groups().get(Compare.Group.PUSH).stream().filter(x -> x.sent() >= 0).toList();
    }

    // ------------------------------------------------------------------ what it is worked out from
    /** Null = the round is not known. */
    static List<Remote> round(MainPanel ui) {
        List<ServerItem> items = ui.tracking.items();
        if (!ui.tracking.config().ready() || ui.tracking.fetchedAt() == 0 && items.isEmpty()) {
            return null;
        }
        List<Remote> out = new ArrayList<>();
        for (ServerItem i : items) {
            if (!i.deleted() && !i.host().isEmpty()) {
                out.add(new Remote(i, i.method(), new Service(i.host(), i.port(), i.secure()), i.pathWithQuery(), i.name(), i.branchPath(),
                        i.owner() == null || i.owner().isBlank() ? i.user() : i.owner(), i.statusCode()));
            }
        }
        return out;
    }

    /** From now: every request there is and the round as it was read last. */
    Want want() {
        return want(ui, seen);
    }

    static Want want(MainPanel ui, int seen) {
        Map<String, Integer> sent = ui.engine.pushes().sent(ui.autoPush.index());
        ToIntFunction<ApiGroup> of = sent.isEmpty() ? Want.NOTHING : g -> PushMemory.since(sent, addresses(g));
        return new Want(round(ui), of, seen);
    }

    private static Set<String> addresses(ApiGroup g) {
        Set<String> out = new HashSet<>(Set.of(SameApi.exact(g)));
        g.calls().forEach(c -> out.add(c.id()));
        return out;
    }

    // ------------------------------------------------------------------ work
    /** On the thread of the comparison, one thing after the other; the answer comes on the EDT. */
    <T> void run(Callable<T> work, Consumer<T> done, Consumer<String> failed) {
        try {
            exec.execute(() -> {
                T v;
                try {
                    v = work.call();
                } catch (Exception | OutOfMemoryError e) {
                    if (exec.isShutdown()) {
                        return;
                    }
                    String why = DialogFrame.message(e);
                    ui.engine.log("Đối chiếu: " + why, null);
                    SwingUtilities.invokeLater(() -> Ui.runSafe("Đối chiếu", () -> failed.accept(why)));
                    return;
                }
                SwingUtilities.invokeLater(() -> Ui.runSafe("Đối chiếu", () -> done.accept(v)));
            });
        } catch (RejectedExecutionException closing) {
            // the extension is being unloaded
        }
    }
}
