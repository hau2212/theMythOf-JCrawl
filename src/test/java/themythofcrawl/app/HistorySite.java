package themythofcrawl.app;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicInteger;

import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.SiteTraffic;
import themythofcrawl.core.Text;
import themythofcrawl.model.Service;

/** A Burp with a Proxy history. Counts what is sent and which rows are read. */
public final class HistorySite implements Bridge {
    public record Item(int id, long timeMs, Service service, byte[] request, byte[] response, boolean held, boolean relayed) {
    }

    public final ConcurrentSkipListMap<Integer, Item> items = new ConcurrentSkipListMap<>();
    public final List<String> sent = Collections.synchronizedList(new ArrayList<>());
    public final List<String> repeater = Collections.synchronizedList(new ArrayList<>());
    public final AtomicInteger read = new AtomicInteger();
    public final AtomicInteger replies = new AtomicInteger();
    public volatile boolean none;
    public volatile RuntimeException broken;
    public volatile Runnable whileReading = () -> { };
    public volatile java.util.function.Predicate<String> scope = u -> true;
    /** How often the whole history was walked through for rows. */
    public final AtomicInteger walks = new AtomicInteger();
    private int last;

    public synchronized int add(long at, String host, byte[] request, byte[] response) {
        return add(at, new Service(host, 443, true), request, response, false, false);
    }

    public synchronized int add(long at, Service s, byte[] request, byte[] response, boolean held, boolean relayed) {
        items.put(++last, new Item(last, at, s, request, response, held, relayed));
        return last;
    }

    public int add(long at, SiteTraffic.Sent c) {
        return add(at, c.host(), c.request(), c.response());
    }

    @Override
    public boolean readHistory(HistoryReader to) {
        if (none) {
            return false;
        }
        for (Item i : items.values()) {
            if (broken != null) {
                throw broken;
            }
            if (!to.want(i.id)) {
                continue;
            }
            read.incrementAndGet();
            whileReading.run();
            String[] rl = Text.requestLine(i.request);
            Integer st = i.response == null ? null : HttpBytes.statusCode(i.response);
            to.row(new Past(i.id, i.timeMs, i.service, rl[0], rl[1], i.request, st == null ? 0 : st,
                    i.response == null ? 0 : HttpBytes.bodyLength(i.response), i.response == null ? "" : HttpBytes.header(i.response, "Content-Type"), i.held, i.relayed, () -> {
                        replies.incrementAndGet();
                        return i.held ? null : i.response;
                    }));
        }
        return true;
    }

    @Override
    public Whole historyRow(int id) {
        Item i = items.get(id);
        return i == null ? null : new Whole(i.service, i.request, i.response, i.timeMs);
    }

    @Override
    public void historyRows(java.util.Set<Integer> ids, java.util.function.BiConsumer<Integer, Whole> to) {
        walks.incrementAndGet();
        ids.forEach(id -> {
            Whole w = historyRow(id);
            if (w != null) {
                to.accept(id, w);
            }
        });
    }

    @Override
    public boolean inScope(String url) {
        return scope.test(url);
    }

    @Override
    public Sent send(Service s, byte[] request) {
        sent.add(new String(request, StandardCharsets.ISO_8859_1));
        return new Sent(answer(200, "{\"again\":true}"), 2, null);
    }

    @Override
    public void toRepeater(Service s, byte[] request, String tabName) {
        repeater.add(tabName);
    }

    @Override
    public void out(String line) {
    }

    @Override
    public void err(String line) {
    }

    // ------------------------------------------------------------------ messages
    public static byte[] ask(String method, String host, String path, Map<String, String> headers, String body) {
        StringBuilder sb = new StringBuilder(method + " " + path + " HTTP/1.1\r\nHost: " + host + "\r\n");
        headers.forEach((k, v) -> sb.append(k).append(": ").append(v).append("\r\n"));
        if (body != null) {
            sb.append("Content-Type: application/json\r\nContent-Length: ").append(body.getBytes(StandardCharsets.UTF_8).length).append("\r\n");
        }
        return sb.append("\r\n").append(body == null ? "" : body).toString().getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] answer(int status, String body) {
        return ("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nSet-Cookie: sid=bi-mat-" + status + "\r\nContent-Length: "
                + body.getBytes(StandardCharsets.UTF_8).length + "\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8);
    }
}
