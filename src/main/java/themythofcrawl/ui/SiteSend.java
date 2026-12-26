package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;

/**
 * V_16.13 (G6): the question before JCrawl sends requests to the tested site. Only POST / PUT / PATCH / DELETE are asked
 * about, they may change real data. "Đẩy" (to the tracking server) never comes here: it sends nothing to the site.
 * V_16.21: the question is the window "Gửi" ({@link SendForm}): what goes out, by whom, how many; anything can be taken out of it there. EDT.
 */
final class SiteSend {
    enum Answer {
        SEND, SEND_AND_REMEMBER, CANCEL
    }

    /** What is about to go out. {@code note}: what is special about this way of sending, "" = nothing. */
    record Plan(Map<ApiGroup, List<RoleResult>> rows, String note) {
        static Plan of(Collection<ApiGroup> gs, Function<ApiGroup, ? extends Collection<RoleResult>> which) {
            Map<ApiGroup, List<RoleResult>> m = new LinkedHashMap<>();
            for (ApiGroup g : gs) {
                List<RoleResult> l = List.copyOf(which.apply(g));
                if (!l.isEmpty()) {
                    m.put(g, l);
                }
            }
            return new Plan(m, "");
        }

        static Plan of(ApiGroup g, Collection<RoleResult> rows) {
            return of(List.of(g), x -> rows);
        }

        Plan note(String s) {
            return new Plan(rows, s);
        }

        int requests() {
            return rows.values().stream().mapToInt(List::size).sum();
        }

        /** The APIs that may create, change or delete data. */
        List<ApiGroup> actions() {
            return rows.keySet().stream().filter(g -> ActionEngine.isActionMethod(g.method())).toList();
        }

        /** Without what is gone since the question was opened; a line that was built again is the new one. */
        Plan still(Engine e) {
            Map<ApiGroup, List<RoleResult>> m = new LinkedHashMap<>();
            rows.forEach((g, l) -> {
                if (e.group(g.gid()) != g) {
                    return;
                }
                List<RoleResult> now = new ArrayList<>();
                for (RoleResult r : l) {
                    if (r.original()) {
                        now.add(g.origResult());
                    } else {
                        g.results().stream().filter(x -> x == r || Text.nz(x.roleKey()).equals(r.roleKey())).findFirst().ifPresent(now::add);
                    }
                }
                if (!now.isEmpty()) {
                    m.put(g, now);
                }
            });
            return new Plan(m, note);
        }
    }

    /** Test seam: null = the window. */
    interface Asker {
        Answer ask(Plan p);
    }

    static volatile Asker asker;
    /** "Không hỏi lại" lasts until Burp is reopened, it is never saved. */
    private static volatile boolean remembered;

    private SiteSend() {
    }

    static void askAgain() {
        remembered = false;
    }

    static void remember() {
        remembered = true;
    }

    /** {@code go} hears what is really to go out: at once when nothing can change data, else after the user pressed the button. Nothing in it: never. */
    static void ask(MainPanel ui, Plan p, Consumer<Plan> go) {
        if (p.rows().isEmpty()) {
            return;
        }
        if (remembered || p.actions().isEmpty()) {
            go.accept(p);
            return;
        }
        Asker a = asker;
        if (a == null) {
            SendForm.confirm(ui, p, go);
            return;
        }
        Answer said = a.ask(p);
        if (said == Answer.SEND_AND_REMEMBER) {
            remember();
        }
        if (said != Answer.CANCEL) {
            go.accept(p);
        }
    }

    /** Asks, then puts all of it into the queue. */
    static void send(MainPanel ui, Plan p) {
        ask(ui, p, q -> {
            q.rows().forEach(ui.engine::replay);
            ui.flash("Đã xếp hàng gửi " + HistoryPane.number(q.requests()) + " request" + (q.rows().size() > 1 ? " của " + HistoryPane.number(q.rows().size()) + " API" : ""));
        });
    }
}
