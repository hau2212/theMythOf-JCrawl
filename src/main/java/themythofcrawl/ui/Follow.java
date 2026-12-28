package themythofcrawl.ui;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.HeadlessException;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

import javax.swing.MenuSelectionManager;

import themythofcrawl.app.Changes;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;

/**
 * V_16.24: "Đi theo nhánh đang bắt". What the browser calls lights up on "Theo nhánh" and "Bảng API", and once the browser is quiet the lists
 * go to where the last new API was put, one time for all of them.
 *
 * <p>They never move while the user is at work here ({@link #busy}): a button says instead how many new APIs there are and where, and only a
 * click on it goes there. What is open below the lists is never changed. An API that was there already moves the lists too, but not one that
 * a page calls again and again by itself.
 *
 * <p>EDT only. It has no timer of its own: the tick of {@link MainPanel} drives it.
 */
final class Follow {
    /** After so long without another call the lists go there; not later than {@link #LONGEST} after the first one. */
    static final int QUIET = 600, LONGEST = 10_000;
    /** The user did something here so short a time ago: the lists stand still. */
    static final int HANDS_OFF = 10_000;
    static final int LIT = 6_000;
    /** So many calls within a minute, or within ten: a page asks for it by itself. */
    static final int OFTEN = 3, STEADY = 5;
    private static final int MOST_LIT = 300, MOST_WAITING = 200, MOST_KNOWN = 1_000;
    /** A drag may end without the event that says so. */
    private static final int LONGEST_PRESS = 60_000;

    /** One of the two pages with the list of branches. */
    interface Page {
        boolean showing();

        BranchHead head();

        /** The branches that are shown, none = all. */
        List<String> branches();

        /** No filter hides it; which branch it is in does not matter. */
        boolean passes(ApiGroup g);

        void unfilter();

        /** Shows this branch, as after a click on it, but what is open below the APIs stays. */
        void follow(String branch);

        /** Its row is in sight from now on. */
        void reveal(ApiGroup g);

        /** Its row is on the screen. */
        boolean seen(ApiGroup g);

        /** Something typed here was not sent or saved, or letters are looked for in the list of branches. */
        boolean typing();

        void repaintRows();
    }

    private record Light(long until, boolean fresh) {
    }

    private final MainPanel ui;
    private final Engine engine;
    private final List<Page> pages;
    private final LongSupplier clock;
    private final Map<ApiGroup, Light> lit = new LinkedHashMap<>();
    /** What was called since the lists moved last. */
    private final Set<ApiGroup> fresh = new LinkedHashSet<>();
    private ApiGroup again;
    private long first, last;
    /** New ones the user was too busy to be taken to: the button. */
    private final Set<ApiGroup> waiting = new LinkedHashSet<>();
    /** When an API was called, the last few times. */
    private final Map<ApiGroup, Deque<Long>> calls = new LinkedHashMap<>(64, 0.75f, true);
    private long touched = Long.MIN_VALUE / 2, pressed = Long.MIN_VALUE / 2;
    private AWTEventListener hands;

    Follow(MainPanel ui, LongSupplier clock, Page... pages) {
        this.ui = ui;
        this.engine = ui.engine;
        this.clock = clock;
        this.pages = List.of(pages);
    }

    boolean on() {
        return engine.config().treeFollow;
    }

    void on(boolean on) {
        if (on() != on) {
            ui.update(c -> c.treeFollow = on);
            if (!on) {
                forget();
            }
            ui.flash(on ? "Danh sách sẽ tự mở nhánh vừa bắt được API" : "Danh sách đứng yên, không tự mở nhánh vừa bắt nữa");
        }
    }

    /** What the row of this API says while it is lit; null = it is not. */
    String word(ApiGroup g) {
        Light l = lit.isEmpty() ? null : lit.get(g);
        return l == null ? null : l.fresh ? "Vừa bắt" : "Vừa gọi";
    }

    // =================================================================== the tick
    void tick(List<Changes.Met> met) {
        long now = clock.getAsLong();
        if (!on()) {
            if (!lit.isEmpty() || !waiting.isEmpty() || !fresh.isEmpty() || again != null) {
                forget();
            }
            return;
        }
        boolean paint = false;
        for (Changes.Met m : met) {
            paint = true;
            met(m, now);
        }
        for (Iterator<Light> i = lit.values().iterator(); i.hasNext(); ) {
            if (i.next().until <= now) {
                i.remove();
                paint = true;
            }
        }
        if (paint) {
            pages.forEach(Page::repaintRows);
        }
        if ((!fresh.isEmpty() || again != null) && (now - last >= QUIET || now - first >= LONGEST)) {
            arrive(now);
        }
        waiting();
    }

    private void met(Changes.Met m, long now) {
        ApiGroup g = m.api();
        lit.remove(g);
        lit.put(g, new Light(now + LIT, m.fresh()));
        if (lit.size() > MOST_LIT) {
            lit.remove(lit.keySet().iterator().next());
        }
        boolean moves = !byItself(g, now) || m.fresh();
        if (!moves) {
            return;
        }
        if (fresh.isEmpty() && again == null) {
            first = now;
        }
        last = now;
        if (m.fresh()) {
            fresh.remove(g);
            fresh.add(g);
        } else {
            again = g;
        }
    }

    /** A page that asks for the same thing every few seconds must not pull the lists back every few seconds. */
    private boolean byItself(ApiGroup g, long now) {
        Deque<Long> at = calls.computeIfAbsent(g, k -> new ArrayDeque<>());
        at.addLast(now);
        while (at.size() > STEADY) {
            at.removeFirst();
        }
        if (calls.size() > MOST_KNOWN) {
            calls.remove(calls.keySet().iterator().next());
        }
        return at.stream().filter(t -> now - t < 60_000).count() >= OFTEN || at.stream().filter(t -> now - t < 600_000).count() >= STEADY;
    }

    /** The browser is quiet. */
    private void arrive(long now) {
        List<Page> on = pages.stream().filter(Page::showing).toList();
        if (on.isEmpty()) {
            return;                                     // as soon as one of them is on the screen again
        }
        fresh.removeIf(this::gone);
        if (again != null && gone(again)) {
            again = null;
        }
        Page p = on.get(0);
        boolean busy = busy(now, on);
        List<ApiGroup> in = fresh.stream().filter(p::passes).toList(), hidden = fresh.stream().filter(g -> !p.passes(g)).toList();
        ApiGroup to = !in.isEmpty() ? in.get(in.size() - 1) : fresh.isEmpty() && again != null && p.passes(again) ? again : null;
        fresh.clear();
        again = null;
        if (busy) {
            in.forEach(this::later);
        } else if (to != null) {
            waiting.clear();
            for (Page each : on) {
                go(each, to);
            }
        }
        hidden.forEach(this::later);
    }

    private void later(ApiGroup g) {
        waiting.remove(g);
        waiting.add(g);
        if (waiting.size() > MOST_WAITING) {
            waiting.remove(waiting.iterator().next());
        }
    }

    private void go(Page p, ApiGroup g) {
        if (!shows(p, g)) {
            p.follow(g.branch());
        }
        p.reveal(g);
    }

    private static boolean shows(Page p, ApiGroup g) {
        return p.branches().isEmpty() || Hierarchy.within(p.branches(), p.head().deep(), g.branch());
    }

    private boolean gone(ApiGroup g) {
        return engine.group(g.gid()) != g;
    }

    // =================================================================== the button
    private void waiting() {
        if (!waiting.isEmpty()) {
            List<Page> on = pages.stream().filter(Page::showing).toList();
            waiting.removeIf(g -> gone(g) || on.stream().anyMatch(p -> p.seen(g)));
        }
        for (Page p : pages) {
            say(p);
        }
    }

    private void say(Page p) {
        List<ApiGroup> in = waiting.stream().filter(p::passes).toList();
        if (waiting.isEmpty()) {
            p.head().fresh("", "");
        } else if (in.isEmpty()) {
            p.head().fresh(waiting.size() + " API mới đang bị lọc", "Bấm để bỏ lọc và xem các API này");
        } else {
            List<String> of = in.stream().map(g -> Hierarchy.normalize(g.branch())).distinct().toList();
            String where = of.size() > 1 ? of.size() + " nhánh" : Text.cut(Hierarchy.leaf(of.get(0)), 26);
            p.head().fresh(in.size() + " API mới ở " + where, "Danh sách đứng yên vì bạn đang làm việc ở đây. Bấm để xem:\n"
                    + String.join("\n", of.subList(0, Math.min(10, of.size()))));
        }
    }

    /** The user clicked the button of this page. */
    void show(BranchHead head) {
        waiting.removeIf(this::gone);
        for (Page p : pages) {
            if (p.head() != head || waiting.isEmpty()) {
                continue;
            }
            List<ApiGroup> in = waiting.stream().filter(p::passes).toList();
            if (in.isEmpty()) {
                p.unfilter();
                in = List.copyOf(waiting);
            }
            ApiGroup to = in.get(in.size() - 1);
            go(p, to);
            waiting.removeIf(g -> Hierarchy.same(g.branch(), to.branch()));
        }
        waiting();
    }

    private void forget() {
        lit.clear();
        fresh.clear();
        waiting.clear();
        again = null;
        waiting();
        pages.forEach(Page::repaintRows);
    }

    // =================================================================== is the user at work here
    /** Nothing may move under the hands of the user. */
    boolean busy(long now, List<Page> on) {
        return now - touched < HANDS_OFF || now - pressed < LONGEST_PRESS || MenuSelectionManager.defaultManager().getSelectedPath().length > 0
                || ui.dialogOpen() || on.stream().anyMatch(Page::typing);
    }

    /** A click, a key, the wheel or a drag on something of ours. */
    void touched() {
        touched = clock.getAsLong();
    }

    /** {@code down}: a button of the mouse is held from now on, or no longer. */
    void pressed(boolean down) {
        touched();
        pressed = down ? touched : Long.MIN_VALUE / 2;
    }

    void install() {
        hands = e -> {
            try {
                saw(e);
            } catch (RuntimeException ignored) {
                // every event of Burp passes here: whatever happens, it goes on
            }
        };
        try {
            Toolkit.getDefaultToolkit().addAWTEventListener(hands, AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_WHEEL_EVENT_MASK | AWTEvent.KEY_EVENT_MASK);
        } catch (SecurityException | HeadlessException none) {
            hands = null;
        }
    }

    private void saw(AWTEvent e) {
        int id = e.getID();
        if (id == MouseEvent.MOUSE_RELEASED) {
            if (pressed > 0) {                          // wherever it is let go
                pressed(false);
            }
            return;
        }
        if ((id == MouseEvent.MOUSE_PRESSED || id == MouseEvent.MOUSE_WHEEL || id == KeyEvent.KEY_PRESSED)
                && e.getSource() instanceof Component c && ui.ours(c)) {
            if (id == MouseEvent.MOUSE_PRESSED) {
                pressed(true);
            } else {
                touched();
            }
        }
    }

    void dispose() {
        if (hands != null) {
            try {
                Toolkit.getDefaultToolkit().removeAWTEventListener(hands);
            } catch (RuntimeException ignored) {
                // headless
            }
            hands = null;
        }
        lit.clear();
        waiting.clear();
        fresh.clear();
        calls.clear();
    }
}
