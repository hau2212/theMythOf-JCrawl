package themythofcrawl.ui;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import themythofcrawl.app.Engine;
import themythofcrawl.app.GateRules;
import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.core.ProxyInterceptQueue.ResolutionKind;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy.ProxyEffect;

/**
 * V_16.22: what the user decides on requests that are held at the Proxy, the same from the queue, the tree and the API page: what goes out is what
 * was typed in, wherever that was, and it is said what really happened. EDT.
 */
final class HeldSend {
    /**
     * @param done     how many it was done to, the ones that were sent late with them
     * @param late     sent after the browser had given up
     * @param nothing  handled before, or kept on the tree when their time ran out
     * @param stopped  the user thought better of it: nothing was done to any
     */
    record Result(int done, int late, int nothing, boolean stopped, String said) {
    }

    private HeldSend() {
    }

    static boolean sends(ResolutionKind k) {
        return k == ResolutionKind.FORWARD || k == ResolutionKind.FORWARD_QUIET;
    }

    static Result go(MainPanel ui, Collection<PendingRequest> held, ResolutionKind kind) {
        return go(ui, held, kind, () -> { });
    }

    /**
     * Asks about Burp's scope for each host first: "Thôi" at the second one must not leave the first one sent. Then says it in the main window.
     *
     * @param typed where this was asked for: what was typed there counts before what was typed into the same request elsewhere
     */
    static Result go(MainPanel ui, Collection<PendingRequest> held, ResolutionKind kind, Runnable typed) {
        List<PendingRequest> l = List.copyOf(held);
        keep(ui);
        typed.run();
        Engine e = ui.engine;
        if (kind == ResolutionKind.FORWARD) {
            for (PendingRequest p : l) {
                if (!e.scopeCheckBeforeSend(p.url())) {
                    return said(ui, new Result(0, 0, 0, true, "Chưa gửi, " + (l.size() == 1 ? "request" : l.size() + " request") + " vẫn đang chờ"));
                }
            }
        }
        int done = 0, late = 0, nothing = 0;
        String one = "";
        for (PendingRequest p : l) {
            Engine.HeldRelease r = e.releaseHeld(p, kind, kind == ResolutionKind.DROP ? null : p.payload(), false);
            switch (r) {
                case RELEASED -> done++;
                case SENT_LATE -> {
                    done++;
                    late++;
                }
                default -> nothing++;
            }
            one = r == Engine.HeldRelease.RELEASED ? words(ui, kind, p) : Engine.releaseNote(r, kind, p);
        }
        ui.syncHeader();
        return said(ui, new Result(done, late, nothing, false, l.size() == 1 ? one : l.isEmpty() ? "Không còn request nào đang chờ" : many(ui, kind, done, late, nothing)));
    }

    /** What is being typed into held requests stays with them, wherever it is typed. */
    static void keep(MainPanel ui) {
        ui.treeTab.keepHeld();
        ui.api.pane.keepHeld();
        ui.queue.keepTyped();
    }

    /** "POST /api/orders/{id}/cancel": which requests {@link #always} is about. */
    static String like(MainPanel ui, PendingRequest p) {
        return p.method() + " " + ui.engine.sameApi().spread(p.service() == null ? null : p.service().host(), p.path());
    }

    /**
     * From now on requests like these go this way, on the tree or not yet. Can be taken back.
     *
     * @param now what becomes of the ones that wait, null = they go on waiting; stopped there, nothing is changed for later either
     */
    static void always(MainPanel ui, Collection<PendingRequest> held, ProxyEffect x, Supplier<Result> now) {
        List<PendingRequest> l = held.stream().filter(p -> p.service() != null).toList();
        List<String> like = l.stream().map(p -> like(ui, p)).distinct().toList();
        GateRules.Change c = ui.engine.gate().calls(l.stream().map(p -> new String[] {p.method(), p.service().host(), p.path()}).toList(), x);
        Result r = now == null ? null : now.get();
        if (r != null && r.stopped()) {
            c.back();
            ui.syncHeader();
            return;
        }
        String first = r == null || r.said().isEmpty() ? "" : r.said() + ". ";
        String what = first + "Từ nay " + (like.size() == 1 ? Text.shortPath(like.get(0), 48) : like.size() + " loại request này") + ": " + GateWords.label(x).toLowerCase(Locale.ROOT);
        if (c.none()) {
            ui.flash(what);
        }
        ActionMenus.did(ui, what, c, null);
    }

    private static Result said(MainPanel ui, Result r) {
        ui.flash(r.said());
        return r;
    }

    private static String words(MainPanel ui, ResolutionKind kind, PendingRequest p) {
        String what = p.method() + " " + Text.shortPath(p.path(), 40);
        return switch (kind) {
            case FORWARD -> ui.heldRouteNote(p);
            case FORWARD_QUIET -> "Đã gửi riêng " + what + ", Logger++ không thấy";
            case HOLD_AND_SPOOF, DROP_AND_SAVE -> "Đã giữ " + what + " trên cây, site không nhận gì";
            case DROP -> "Đã hủy " + what + ", site không nhận gì";
        };
    }

    private static String many(MainPanel ui, ResolutionKind kind, int done, int late, int nothing) {
        String n = done + " request";
        return (switch (kind) {
            case FORWARD -> "Đã gửi " + n + (ui.engine.config().quietSend ? " riêng, Logger++ không thấy" : " tới site");
            case FORWARD_QUIET -> "Đã gửi riêng " + n + ", Logger++ không thấy";
            case HOLD_AND_SPOOF, DROP_AND_SAVE -> "Đã giữ " + n + " trên cây, site không nhận gì";
            case DROP -> "Đã hủy " + n + ", site không nhận gì";
        }) + (late == 0 ? "" : ". " + late + " request đã hết giờ chờ nên JCrawl gửi muộn")
                + (nothing == 0 ? "" : ". " + nothing + " request đã được xử lý trước đó, không gửi thêm");
    }
}
