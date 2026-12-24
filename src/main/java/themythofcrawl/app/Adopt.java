package themythofcrawl.app;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.ApiMatch;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.CallSeen;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.Service;
import themythofcrawl.place.PlacementBook;

/**
 * V_16.16: APIs that come into the workspace without being captured now: from Burp's history with what the site answered then, or from a
 * line of the tracking server, which has no request at all. Nothing is ever sent for them, no Repeater tab is opened, and an API that is
 * there is not made twice.
 */
public final class Adopt {
    /** Source of a line made from the tracking server. */
    public static final String FROM_SERVER = "Server";
    /** So many rows of the history are read at once: a walk through all of it for each one would take too long. */
    private static final int BATCH = 40;

    /** {@code addresses}: every address of the API in the history, {@link ApiIndex#exact}; the line knows them from now on. */
    public record Take(int id, Collection<String> addresses, String branch) {
    }

    /** A line of the server. */
    public record Line(String method, Service service, String path, String branch) {
    }

    /**
     * @param added new lines
     * @param had   how many were there already
     * @param gone  how many rows Burp does not have any more
     * @param fresh lines of APIs nothing was known of before: forgotten again by {@link #undo}
     */
    public record Done(List<ApiGroup> added, int had, int gone, Set<Integer> fresh) {
    }

    private final Engine e;
    private final SameApi same;
    private final BurpHistory history;

    public Adopt(Engine e, BurpHistory history) {
        this.e = e;
        this.same = e.sameApi();
        this.history = history;
    }

    /** A call that is not happening now. */
    static boolean past(String source) {
        return BurpHistory.SOURCE.equals(source) || FROM_SERVER.equals(source);
    }

    /** The line made from the server that waits for its first request. */
    static ApiGroup waiting(List<ApiGroup> copies) {
        for (ApiGroup g : copies) {
            if (g.bare() && !g.hidden() && FROM_SERVER.equals(g.source())) {
                return g;
            }
        }
        return null;
    }

    /** Slow, not on the EDT. {@code stop}: leave the rest. {@code step} hears how many are done. */
    public Done take(List<Take> wanted, BooleanSupplier stop, IntConsumer step) {
        List<ApiGroup> added = new ArrayList<>();
        Set<Integer> fresh = new HashSet<>();
        int had = 0, gone = 0, done = 0;
        Map<Integer, BurpHistory.Row> rows = new HashMap<>();
        history.rows().forEach(r -> rows.put(r.call().id(), r));
        for (int from = 0; from < wanted.size(); from += BATCH) {
            Map<Integer, Take> part = new LinkedHashMap<>();
            wanted.subList(from, Math.min(wanted.size(), from + BATCH)).forEach(t -> part.put(t.id, t));
            if (stop.getAsBoolean() || e.closed) {
                break;
            }
            Map<Integer, Bridge.Whole> whole = new HashMap<>();
            e.bridge.historyRows(part.keySet(), whole::put);
            for (Take t : part.values()) {
                if (stop.getAsBoolean() || e.closed) {
                    break;
                }
                BurpHistory.Row r = rows.get(t.id);
                Bridge.Whole w = whole.get(t.id);
                if (r == null || w == null || w.request() == null || w.request().length == 0) {
                    gone++;
                } else {
                    ApiGroup g = one(t, r.call(), w, fresh);
                    if (g == null) {
                        had++;
                    } else {
                        added.add(g);
                    }
                }
                step.accept(++done);
            }
        }
        history.soon();
        return new Done(List.copyOf(added), had, gone, fresh);
    }

    private ApiGroup one(Take t, BurpHistory.Call c, Bridge.Whole w, Set<Integer> fresh) {
        Exchange x = BurpHistory.exchange(c, w);
        Service s = c.service();
        List<CallSeen> more = calls(t, c);
        ApiGroup[] made = new ApiGroup[1], there = new ApiGroup[1];
        e.betweenCaptures(() -> {
            there[0] = shown(same.key(c.method(), s, c.path(), w.request()));
            if (there[0] != null) {
                if (there[0].bare() && x != null) {
                    e.useExchange(there[0], null, x, "Lấy từ Burp history #" + c.id());
                }
                return;
            }
            made[0] = make(new Engine.Message(s, w.request(), x == null ? null : Blob.bytesOf(x.response()), url(s, c.path())), BurpHistory.SOURCE,
                    t.branch, c.timeMs(), fresh);
            if (made[0] == null) {               // its reply told that it is another value of an API that is there
                there[0] = shown(same.key(c.method(), s, c.path(), w.request()));
            }
        });
        ApiGroup g = made[0] != null ? made[0] : there[0];
        if (g != null && !more.isEmpty()) {
            same.learn(g, more, history.shownValues());
        }
        return made[0];
    }

    private static String url(Service s, String path) {
        return s.protocol() + "://" + s.hostLabel() + path;
    }

    private ApiGroup shown(String key) {
        return shown(e.copiesOf(key).stream().map(same::lineOf).toList());
    }

    static ApiGroup shown(List<ApiGroup> copies) {
        return copies.stream().filter(g -> !g.hidden()).min(java.util.Comparator.comparingInt(ApiGroup::dupNo)).orElse(null);
    }

    /** On the capture thread. The user chose the branch: no other place counts and nothing is left to confirm. */
    private ApiGroup make(Engine.Message m, String source, String branch, long at, Set<Integer> fresh) {
        String[] rl = Text.requestLine(m.request());
        String key = rl == null ? null : same.key(rl[0], m.service(), rl[1], m.request());
        boolean known = key != null && e.book().get(key) != null;
        int to = e.findOrCreateBranch(branch, false).id();
        ApiGroup g = e.process(m, source, false, to, at, true);
        if (g != null) {
            e.moveToBranch(List.of(g), to, PlacementBook.Action.CAPTURE, true, source, false);
            if (!known) {
                fresh.add(g.gid());
            }
        }
        return g;
    }

    /** Every address of the API, also the ones nobody captured: its line knows them, as if they had been. */
    private List<CallSeen> calls(Take t, BurpHistory.Call own) {
        Map<String, ApiMatch.Call> known = history.uncaptured();
        Set<String> want = new HashSet<>(t.addresses);
        want.add(ApiIndex.exact(own.method(), ApiIndex.host(own.service().protocol(), own.service().host(), own.service().port()), own.path(), own.op()));
        Map<String, CallSeen> out = new LinkedHashMap<>();
        for (BurpHistory.Row r : history.rows()) {
            if (!want.contains(r.address()) || out.size() >= ApiGroup.MAX_CALLS / 2 && !out.containsKey(r.address())) {
                continue;
            }
            ApiMatch.Call c = known.get(r.address());    // null = the site never answered it
            out.merge(r.address(), new CallSeen(r.address(), Text.stripQuery(r.call().path()), r.call().op(), r.call().status(),
                    c == null ? ApiMatch.Shape.NONE : c.shape(), c == null ? Set.of() : Set.copyOf(c.echoes()), r.call().timeMs(), 1), CallSeen::again);
        }
        return List.copyOf(out.values());
    }

    /**
     * Lines "Chưa gọi" for APIs only the server knows: method, address and branch, no request. The first time the browser calls one of
     * them, its line gets the request and the reply. Not on the EDT.
     */
    public Done lines(List<Line> wanted) {
        List<ApiGroup> added = new ArrayList<>();
        Set<Integer> fresh = new HashSet<>();
        int[] had = {0};
        long now = System.currentTimeMillis();
        for (Line l : wanted) {
            byte[] none = (l.method + " " + l.path + " HTTP/1.1\r\nHost: " + l.service.hostLabel() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
            e.betweenCaptures(() -> {
                ApiGroup g = shown(same.key(l.method, l.service, l.path, none)) != null ? null
                        : make(new Engine.Message(l.service, none, null, url(l.service, l.path)), FROM_SERVER, l.branch, now, fresh);
                if (g == null) {
                    had[0]++;
                } else {
                    added.add(g);
                }
            });
        }
        return new Done(List.copyOf(added), had[0], 0, fresh);
    }

    /** Takes the new lines away again, and what was remembered only because of them. */
    public void undo(Done d) {
        e.betweenCaptures(() -> {
            List<ApiGroup> still = d.added.stream().filter(g -> e.group(g.gid()) == g).toList();
            e.removeSmart(still, "Hoàn tác thêm API");
            still.stream().filter(g -> d.fresh.contains(g.gid()) && e.copiesOf(g.bookKey()).isEmpty()).forEach(g -> e.book().forget(g.bookKey()));
        });
        history.soon();
    }
}
