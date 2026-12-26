package themythofcrawl.ui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.swing.SwingUtilities;

import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.WriteLog;
import themythofcrawl.server.WriteLog.Want;
import themythofcrawl.ui.ServerFacts.Row;

/**
 * V_16.21 (W3) "Đặt tên trên server" on the web: many names in a wide table. What is typed there is kept here until it is written or Burp
 * is closed, and can be taken back step by step. Nothing goes to the server before the user has said yes in Burp.
 */
final class WebNameDesk {
    /** Asks in Burp, then writes. {@code closed}: the question is gone, whatever was answered. False = it is not asked. */
    interface Asker {
        boolean ask(String title, String what, String at, List<Want> wants, String takesBack, Runnable closed);
    }

    /** What stands in a line of the page. */
    private enum State {
        WRITE("Sẽ ghi", "or"), CLASH("Người khác vừa sửa", "wa"), LEFT("Chưa chọn", "in"), SAME("Không đổi", "no"), NONE("Chưa gợi ý được", "no");

        final String label, tone;

        State(String label, String tone) {
            this.label = label;
            this.tone = tone;
        }
    }

    /**
     * What the user did to one line. {@code text} null = the name from the branch; {@code on} null = ticked as usual. {@code from}: the name
     * the server had then: when it has another one by now, somebody was faster, and the user is asked instead of writing over it.
     */
    private record Cell(String text, Boolean on, String from) {
    }

    /** {@code style} "" = the usual one. Never changed: every step makes a new one. */
    private record Draft(String style, Map<String, Cell> cells) {
    }

    /** One round: its draft, and those before it. */
    private static final class Kept {
        Draft now = new Draft("", Map.of());
        final Deque<Draft> before = new ArrayDeque<>();
    }

    private static final int STEPS = 100, ROUNDS = 8, LONGEST = 1_000;

    private final MainPanel ui;
    private final WebReads reads;
    /** Tests: there is no window to say yes in. */
    Asker asker;
    /** By round and server; one goes back and forth between them. EDT. */
    private final Map<String, Kept> kept = new LinkedHashMap<>(8, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Kept> e) {
            return size() > ROUNDS;
        }
    };
    /** The question that stands open in Burp. */
    private DialogFrame open;
    private String waiting = "";

    WebNameDesk(MainPanel ui, WebReads reads) {
        this.ui = ui;
        this.reads = reads;
        asker = (title, what, at, wants, back, closed) -> {
            open = ServerEditor.ask(ui, title, what, at, wants, back, closed);
            return open != null;
        };
    }

    // ------------------------------------------------------------------ what the page shows
    /** The draft over the round as it is now; worked out away from the EDT. */
    private final class Sheet {
        final NameDraft names;
        final Set<String> on = new HashSet<>();
        final Map<String, State> states = new HashMap<>();
        final NameStyle style;

        Sheet(ServerFacts f, Draft d, List<NameStyle> styles, String usual, java.util.function.Predicate<ServerItem> others) {
            names = new NameDraft(f.rows, ui.engine, others);
            String id = d.style.isEmpty() ? usual : d.style;
            style = styles.stream().filter(s -> s.id().equals(id)).findFirst().orElse(styles.get(0));
            names.style(style, on);
            for (Row r : names.all) {
                Cell c = d.cells.get(r.id());
                boolean old = c != null && !c.from.equals(r.name()), decided = c != null && !old;          // it was looked at as it is now
                String wanted = r.clash() == null || decided ? null : r.clash().of().want().to().get("name");
                if (c != null && c.text != null) {
                    names.typed(r, c.text, on);
                } else if (wanted != null) {
                    names.typed(r, wanted, on);
                }
                State s;
                if (names.name(r).isEmpty()) {
                    s = State.NONE;
                } else if (!names.can(r)) {
                    s = State.SAME;
                } else if (wanted != null || old && (c.text != null || Boolean.TRUE.equals(c.on))) {
                    s = State.CLASH;
                } else {
                    // a page that stays open ticks no name that is there by itself: after a write it would go on with the next ones
                    s = (c != null && c.on != null ? c.on : c != null && c.text != null || r.item().nameEmpty()) ? State.WRITE : State.LEFT;
                }
                if (s == State.WRITE) {
                    on.add(r.id());
                } else {
                    on.remove(r.id());
                }
                states.put(r.id(), s);
            }
        }
    }

    private Sheet sheet(ServerFacts f, Draft[] of) throws Exception {
        List<NameStyle> styles = WebBridge.onEdt(ui.tracking::nameStyles);
        String usual = WebBridge.onEdt(ui.tracking::defaultNameStyle);
        String me = WebBridge.onEdt(() -> ui.tracking.config().myServerUser());
        Draft d = WebBridge.onEdt(() -> of(f.place).now);
        of[0] = d;
        return new Sheet(f, d, styles, usual, i -> ServerEditor.othersItem(me, i));
    }

    private Kept of(String place) {
        return kept.computeIfAbsent(place, p -> new Kept());
    }

    Map<String, Object> read() throws Exception {
        if (!WebBridge.onEdt(() -> ui.tracking.ready())) {
            return WebReads.map("ready", false);
        }
        ServerFacts f = reads.facts();
        Draft[] d = new Draft[1];
        Sheet s = sheet(f, d);
        int[] n = new int[State.values().length];
        List<Object> rows = new ArrayList<>();
        for (Row r : s.names.all) {
            State st = s.states.get(r.id());
            n[st.ordinal()]++;
            ServerItem i = r.item();
            String note = s.names.note(r);
            rows.add(WebReads.map("id", r.id(), "api", r.gid(), "method", r.method(), "path", reads.clean(r.path()), "host", r.host(), "branch", r.branch(), "now", r.name(), "name", s.names.name(r),
                    "who", r.owner(), "user", Text.nz(i.user()), "others", s.names.others(r), "st", st.ordinal(), "hand", s.names.byHand(r), "note", st == State.NONE || st == State.WRITE || st == State.LEFT ? note : ""));
        }
        List<Object> kinds = new ArrayList<>();
        for (State k : State.values()) {
            kinds.add(WebReads.map("label", k.label, "tone", k.tone, "n", n[k.ordinal()]));
        }
        return WebBridge.onEdt(() -> {
            TrackingService tr = ui.tracking;
            Map<String, Object> o = WebReads.map("ready", true, "round", Text.nz(tr.config().round()), "known", tr.result() != null, "fetched", tr.fetchedAt() <= 0 ? "" : CompareLine.when(tr.fetchedAt()),
                    "kinds", kinds, "rows", rows, "steps", of(f.place).before.size(), "style", s.style.id(), "usual", tr.defaultNameStyle(),
                    "styles", tr.nameStyles().stream().map(x -> WebReads.map("id", x.id(), "label", x.label())).collect(Collectors.toList()), "waiting", waiting);
            ServerWrites.Running run = tr.writes.running();
            if (run != null) {
                o.put("running", WebReads.map("what", run.what(), "at", run.at(), "of", run.of(), "there", run.there(), "clash", run.clash(), "failed", run.failed(), "stopping", run.stopping()));
            }
            ServerWrites.Outcome last = ui.server.last();
            if (last != null && run == null) {
                WriteLog.Batch b = last.batch() == null ? null : tr.writes.log().of(last.batch().id());
                o.put("last", WebReads.map("id", b == null ? "" : b.id(), "says", ServerPage.summary(b == null ? last : new ServerWrites.Outcome(b, last.why())), "bad", !last.why().isEmpty() || b == null || b.there() < b.lines().size(),
                        "back", b != null && !tr.writes.log().back(b).isEmpty()));
            }
            return o;
        });
    }

    // ------------------------------------------------------------------ what the page asks for
    Map<String, Object> act(Map<String, Object> body, WebBridge bridge) throws Exception {
        String what = Json.str(body, "do", "");
        if (!WebBridge.onEdt(() -> ui.tracking.ready())) {
            return WebBridge.result(false, "Chưa cài server theo dõi");
        }
        switch (what) {
            case "stop" -> {
                return WebBridge.onEdt(() -> {
                    if (ui.tracking.writes.running() == null) {
                        return WebBridge.result(false, "Không còn lần ghi nào đang chạy");
                    }
                    ui.tracking.writes.stop();
                    return WebBridge.result(true, "Đang dừng, chờ xong dòng đang ghi");
                });
            }
            case "takeBack" -> {
                return WebBridge.onEdt(() -> takeBack(Json.str(body, "id", ""), bridge));
            }
            case "hide" -> {
                return WebBridge.onEdt(() -> {
                    ui.server.putAway();
                    return WebBridge.result(true, "");
                });
            }
            case "back" -> {
                return WebBridge.onEdt(() -> {
                    Kept k = of(ui.tracking.place());
                    if (k.before.isEmpty()) {
                        return WebBridge.result(false, "Không còn gì để hoàn tác");
                    }
                    k.now = k.before.pop();
                    return WebBridge.result(true, "");
                });
            }
            case "usual" -> {
                String id = Json.str(body, "style", "");
                return WebBridge.onEdt(() -> {
                    NameStyle st = ui.tracking.nameStyles().stream().filter(x -> x.id().equals(id)).findFirst().orElse(null);
                    if (st == null) {
                        return WebBridge.result(false, "Không còn kiểu tên này");
                    }
                    String was = ui.tracking.defaultNameStyle();
                    ui.tracking.setDefaultNameStyle(id);
                    return bridge.undoable("Từ nay dùng kiểu " + st.label(), () -> ui.tracking.setDefaultNameStyle(was));
                });
            }
            default -> {
                // the others need the lines as the page saw them
            }
        }
        ServerFacts f = reads.facts();
        Draft[] seen = new Draft[1];
        Sheet s = sheet(f, seen);
        Map<String, Row> by = new HashMap<>();
        s.names.all.forEach(r -> by.put(r.id(), r));
        Map<String, Cell> cells = new HashMap<>(seen[0].cells);
        switch (what) {
            case "style" -> {
                String id = Json.str(body, "style", "");
                return step(f.place, seen[0], new Draft(id, seen[0].cells), "");
            }
            case "type" -> {
                int n = 0;
                for (Object o : Json.list(body, "cells")) {
                    Row r = o instanceof List<?> l && l.size() == 2 ? by.get(String.valueOf(l.get(0))) : null;
                    if (r == null) {
                        continue;
                    }
                    String text = NameDraft.line(Text.cut(String.valueOf(((List<?>) o).get(1)), LONGEST));
                    // emptied: as if it had never been touched
                    if (text.isEmpty()) {
                        cells.remove(r.id());
                    } else {
                        cells.put(r.id(), new Cell(text, null, r.name()));
                    }
                    n++;
                }
                return n == 0 ? WebBridge.result(false, "Dòng này không còn trên server") : step(f.place, seen[0], new Draft(seen[0].style, cells), n > 1 ? "Đã dán " + HistoryPane.number(n) + " tên" : "");
            }
            case "tick" -> {
                boolean on = Json.bool(body, "on", false);
                int n = 0;
                for (Object o : Json.list(body, "ids")) {
                    Row r = by.get(String.valueOf(o));
                    State st = r == null ? null : s.states.get(r.id());
                    if (st == (on ? State.LEFT : State.WRITE)) {
                        Cell c = cells.get(r.id());
                        cells.put(r.id(), new Cell(c == null ? null : c.text, on, r.name()));
                        n++;
                    }
                }
                return n == 0 ? WebBridge.result(true, "") : step(f.place, seen[0], new Draft(seen[0].style, cells), n > 1 ? (on ? "Đã chọn " : "Đã bỏ chọn ") + HistoryPane.number(n) + " dòng" : "");
            }
            case "mine" -> {
                Row r = by.get(Json.str(body, "id", ""));
                if (r == null || s.states.get(r.id()) != State.CLASH) {
                    return WebBridge.result(false, "Dòng này không còn chờ bạn chọn");
                }
                cells.put(r.id(), new Cell(s.names.name(r), true, r.name()));
                return step(f.place, seen[0], new Draft(seen[0].style, cells), "Sẽ ghi tên của bạn");
            }
            case "theirs" -> {
                Row r = by.get(Json.str(body, "id", ""));
                if (r == null || s.states.get(r.id()) != State.CLASH) {
                    return WebBridge.result(false, "Dòng này không còn chờ bạn chọn");
                }
                // the name from the branch would only ask the same question again
                cells.put(r.id(), new Cell(null, false, r.name()));
                Map<String, Object> done = step(f.place, seen[0], new Draft(seen[0].style, cells), "Giữ tên đang có trên server");
                if (r.clash() != null) {
                    WebBridge.onEdt(() -> {
                        ui.server.keep(List.of(r));
                        return null;
                    });
                }
                return done;
            }
            case "write" -> {
                List<Want> l = s.names.wants(s.on);
                return WebBridge.onEdt(() -> write(f.place, l, bridge));
            }
            default -> {
                return null;
            }
        }
    }

    /** The user went on in another window meanwhile: then their newer step stands. EDT inside. */
    private Map<String, Object> step(String place, Draft was, Draft now, String said) throws Exception {
        return WebBridge.onEdt(() -> {
            Kept k = of(place);
            if (k.now != was) {
                return WebBridge.result(false, "Bản nháp vừa đổi ở một cửa sổ khác. Làm lại bước này");
            }
            k.before.push(was);
            if (k.before.size() > STEPS) {
                k.before.removeLast();
            }
            k.now = now;
            return WebBridge.result(true, said);
        });
    }

    // ------------------------------------------------------------------ writing: always asked in Burp. EDT
    private Map<String, Object> write(String at, List<Want> l, WebBridge bridge) {
        if (l.isEmpty()) {
            return WebBridge.result(false, "Chưa chọn dòng nào để ghi");
        }
        return ask("Đặt tên trên server", "Đặt tên theo nhánh", at, l, "", bridge);
    }

    private Map<String, Object> takeBack(String batch, WebBridge bridge) {
        WriteLog.Batch b = ui.tracking.writes.log().of(batch);
        List<Want> l = b == null ? List.of() : ui.tracking.writes.log().back(b);
        if (l.isEmpty()) {
            return WebBridge.result(false, "Lần ghi này không còn gì để hoàn tác");
        }
        return ask("Hoàn tác: " + b.what(), "Hoàn tác lần ghi " + CompareLine.when(b.at()), ui.tracking.place(), l, b.id(), bridge);
    }

    private Map<String, Object> ask(String title, String what, String at, List<Want> l, String takesBack, WebBridge bridge) {
        if (ui.tracking.writes.running() != null) {
            return WebBridge.result(false, "Đang có một lần ghi chưa xong");
        }
        if (!at.equals(ui.tracking.place())) {
            return WebBridge.result(false, TrackingService.MOVED + " nên chưa ghi gì");
        }
        if (!waiting.isEmpty()) {
            if (open != null) {
                open.dialog.toFront();
            }
            bridge.front();
            return WebBridge.result(false, "Hộp hỏi trước vẫn đang mở trong Burp, trả lời hộp đó đã");
        }
        waiting = title;
        // a window that waits for its user must not keep the browser waiting
        SwingUtilities.invokeLater(() -> Ui.runSafe("Bản web", () -> {
            boolean asked = false;
            try {
                asked = asker.ask(title, what, at, l, takesBack, this::closed);
            } finally {
                if (!asked) {
                    closed();
                }
            }
            bridge.front();
        }));
        return WebBridge.result(true, "Xem lại và đồng ý trong cửa sổ Burp");
    }

    private void closed() {
        waiting = "";
        open = null;
        reads.stale();
    }
}
