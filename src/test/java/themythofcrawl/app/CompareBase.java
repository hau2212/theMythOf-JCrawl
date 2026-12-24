package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;

import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.Remote;
import themythofcrawl.app.Compare.View;
import themythofcrawl.app.Compare.Want;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** Burp's history, a workspace and a round for the V_16.16 "Đối chiếu" tests. Nothing may ever be sent. */
abstract class CompareBase {
    static final String HOST = "shop.test";
    static final Service S = new Service(HOST, 443, true);
    static final long T = System.currentTimeMillis() - 3_600_000;

    final HistorySite site = new HistorySite();
    Engine e;
    BurpHistory h;
    Compare c;
    List<Remote> server = new ArrayList<>();

    void open() {
        e = V1614LinesTest.engine(site, new MemoryStorage());
        h = new BurpHistory(e);
        c = new Compare(e, h);
    }

    @AfterEach
    void close() {
        if (h != null) {
            h.close();
        }
        if (e != null) {
            assertEquals(List.of(), site.sent, "không gửi gì tới site");
            assertEquals(List.of(), site.repeater, "không mở Repeater");
            e.close();
        }
    }

    View look() {
        return look(server);
    }

    /** Twice: the hosts that count are known only after the first look, and their replies are read then. */
    View look(List<Remote> round) {
        h.again();
        h.await();
        c.look(new Want(round, Want.NOTHING, Integer.MAX_VALUE));
        h.again();
        h.await();
        return whole(c.look(new Want(round, Want.NOTHING, Integer.MAX_VALUE)));
    }

    /** Nothing is in two groups and nothing got lost. */
    static View whole(View v) {
        Set<String> keys = new HashSet<>(), at = new HashSet<>();
        int apis = 0;
        for (Group g : Group.values()) {
            for (Entry x : v.groups().get(g)) {
                assertEquals(g, x.group());
                assertTrue(keys.add(x.key()), "hai lần: " + x);
                for (Entry one : x.ask() == null ? List.of(x) : x.members()) {
                    apis++;
                    // a line of the server without an operation counts for each of them
                    one.addresses().stream().filter(id -> one.op().isEmpty() || !id.endsWith("]")).forEach(id -> {
                        if (one.op().isEmpty()) {
                            assertTrue(at.add(id), "ở hai nhóm: " + id);
                        }
                    });
                }
                assertEquals(x.ask() != null, x.group() == Group.UNSURE);
            }
        }
        assertEquals(v.apis(), apis);
        return v;
    }

    static List<String> says(View v, Group g) {
        return v.groups().get(g).stream().map(x -> x.method() + " " + x.template() + (x.op().isEmpty() ? "" : " " + x.op())).toList();
    }

    static String counts(View v) {
        return v.groups().entrySet().stream().map(x -> x.getKey() + " " + x.getValue().size()).collect(Collectors.joining(", "));
    }

    static byte[] ask(String method, String host, String path) {
        return HistorySite.ask(method, host, path, Map.of(), "GET".equals(method) || "OPTIONS".equals(method) ? null : "{\"a\":1}");
    }

    int past(int minute, String method, String path, int status, String body) {
        return past(minute, HOST, method, path, status, body);
    }

    int past(int minute, String host, String method, String path, int status, String body) {
        return site.add(T + minute * 60_000L, host, ask(method, host, path), status == 0 ? null : HistorySite.answer(status, body));
    }

    ApiGroup browse(int minute, String method, String path, int status, String body) {
        return browse(minute, S, method, path, status, body);
    }

    ApiGroup browse(int minute, Service s, String method, String path, int status, String body) {
        site.add(T + minute * 60_000L, s, ask(method, s.host(), path), HistorySite.answer(status, body), false, false);
        return e.process(new Engine.Message(s, ask(method, s.host(), path), HistorySite.answer(status, body), null), "Proxy", true, e.activeBranch().id());
    }

    void onServer(String method, String path) {
        onServer(S, method, path, "");
    }

    void onServer(Service s, String method, String path, String branch) {
        server.add(new Remote(server.size(), method, s, path, "", branch, "An", 200));
    }

    static List<Entry> members(View v) {
        return v.groups().values().stream().flatMap(Collection::stream).flatMap(x -> x.ask() == null ? java.util.stream.Stream.of(x) : x.members().stream()).toList();
    }
}
