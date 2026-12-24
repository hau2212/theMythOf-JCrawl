package themythofcrawl.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.app.Prefs;
import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.core.Json;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.TrackingClient;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.server.WriteLog;
import themythofcrawl.store.Workspaces;

/** A tracking server in memory (two rounds, made-up data) and a panel that talks to it. Every call is written down. */
final class FakeTracking implements AutoCloseable {
    final Map<String, List<Map<String, Object>>> rounds = new LinkedHashMap<>();
    final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    /** Status of a read of one line; 200 answers it. */
    volatile int single = 200;
    volatile boolean down;
    /** Runs before a call is answered: something that happens meanwhile. */
    volatile java.util.function.Consumer<String> meanwhile = c -> {
    };
    MainPanel ui;
    Engine engine;
    themythofcrawl.app.Bridge site = new V1613KeepOkTest.Site();

    static TrackingConfig cfg(String round) {
        return new TrackingConfig("https://tracking.example.test", "", "", "", round, "an", 0, 0, "");
    }

    void put(String round, Map<String, Object> line) {
        rounds.computeIfAbsent(round, k -> Collections.synchronizedList(new ArrayList<>())).add(line);
    }

    Map<String, Object> line(String id) {
        return rounds.values().stream().flatMap(List::stream).filter(m -> id.equals(m.get("id"))).findFirst().orElseThrow();
    }

    /** Lines of a page, 0 = the whole round at once. */
    volatile int page;
    /** Answers to a write that never arrive: the line is changed, the caller is told the network is gone. */
    volatile boolean deaf;

    TrackingClient client() {
        return new TrackingClient((url, hn, hv) -> answer("GET", url, null), (url, hn, hv, body) -> answer("PATCH", url, body)).gaps(1, 1, 1);
    }

    @SuppressWarnings("unchecked")
    private TrackingClient.Page answer(String method, String url, String body) throws java.io.IOException {
        String path = url.substring(url.indexOf("/round/") + 7);
        calls.add(method + " " + path);
        meanwhile.accept(method + " " + path);
        if (down) {
            throw new java.io.IOException("mất mạng");
        }
        String[] p = path.split("/");
        List<Map<String, Object>> of = rounds.getOrDefault(p[0], List.of());
        if (p[1].equals("status")) {
            return new TrackingClient.Page(200, Json.write(Map.of("Todo", of.size())), "");
        }
        if (page > 0 && (p.length == 2 || p[2].startsWith("?"))) {
            int at = p.length == 2 ? 1 : Integer.parseInt(p[2].substring(6)), last = Math.max(1, (of.size() + page - 1) / page);
            if (at > last) {
                return new TrackingClient.Page(404, "", "");
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("count", of.size());
            m.put("next", at < last ? url.substring(0, url.indexOf("/path/") + 6) + "?page=" + (at + 1) : null);
            m.put("results", new ArrayList<>(of.subList((at - 1) * page, Math.min(of.size(), at * page))));
            return new TrackingClient.Page(200, Json.write(m), "");
        }
        if (p.length == 2) {
            return new TrackingClient.Page(200, Json.write(of), "");
        }
        if (method.equals("GET") && single != 200) {
            return new TrackingClient.Page(single, "", "");
        }
        for (Map<String, Object> m : of) {
            if (p[2].equals(m.get("id"))) {
                if (body != null) {
                    m.putAll((Map<String, Object>) Json.parse(body));
                    if (deaf) {
                        throw new java.io.IOException("không có trả lời");
                    }
                }
                return new TrackingClient.Page(200, Json.write(m), "");
            }
        }
        return new TrackingClient.Page(404, "", "");
    }

    long writes() {
        return calls.stream().filter(c -> c.startsWith("PATCH")).count();
    }

    /** Opens a panel on {@code dir} and chooses the round. */
    FakeTracking open(Path dir, String round) throws Exception {
        Prefs prefs = Prefs.memory();
        Workspaces ws = new Workspaces(prefs, Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(dir);
        engine = new Engine(site, prefs, null);
        engine.open(ws.start("p", "Project"));
        edt(() -> {
            ui = new MainPanel(engine, ws, new UiSmokeTest.HeadlessHost(), "p");
            ui.tracking.clients = c -> client();
            ui.tracking.writes.gapMs = 1;
            ui.tracking.tokens.set("synthetic-token", true);
            ui.tracking.setConfig(cfg(round));
        });
        settle();
        return this;
    }

    /** "Lấy lại" as the timer does it. */
    void fetch() throws Exception {
        edt(() -> ui.tracking.refresh(false));
        settle();
    }

    /** Until the tracking thread has done what it was given. */
    void settle() throws Exception {
        for (int i = 0; i < 2; i++) {
            java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
            ui.tracking.whenIdle(l::countDown);
            if (!l.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new IllegalStateException("the tracking thread is stuck");
            }
            edt(() -> {
            });
        }
    }

    /** Writes one field and gives the reason it was refused, null when it is there. */
    String write(String at, String id, String field, String value) throws Exception {
        ServerItem i = ui.tracking.items().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
        return why(start(at, List.of(WriteLog.Want.of(i, Map.of(field, value))), ""));
    }

    /** Null = every line is there. */
    static String why(ServerWrites.Outcome o) {
        if (o.batch() == null) {
            return o.why();
        }
        for (WriteLog.Line l : o.batch().lines()) {
            if (!l.state().there()) {
                return !l.why().isEmpty() ? l.why() : l.state() == WriteLog.State.LEFT ? o.why() : l.state().label;
            }
        }
        return null;
    }

    ServerWrites.Outcome start(String at, List<WriteLog.Want> wants, String takesBack) throws Exception {
        return end(e -> ui.tracking.writes.start("Ghi thử", at, wants, takesBack, e));
    }

    /** Takes a write back. */
    ServerWrites.Outcome undo(WriteLog.Batch b) throws Exception {
        return start(ui.tracking.place(), ui.tracking.writes.log().back(b), b.id());
    }

    ServerWrites.Outcome end(java.util.function.Function<java.util.function.Consumer<ServerWrites.Outcome>, Boolean> begin) throws Exception {
        AtomicReference<ServerWrites.Outcome> end = new AtomicReference<>();
        java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
        boolean[] began = new boolean[1];
        edt(() -> began[0] = begin.apply(o -> {
            end.set(o);
            l.countDown();
        }));
        if (!began[0]) {
            throw new IllegalStateException("it did not begin");
        }
        if (!l.await(30, java.util.concurrent.TimeUnit.SECONDS)) {
            throw new IllegalStateException("it did not end");
        }
        return end.get();
    }

    static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    @Override
    public void close() throws Exception {
        edt(ui::dispose);
        engine.close();
    }

    static List<Path> files(Path dir) throws Exception {
        try (var s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile).toList();
        }
    }
}
