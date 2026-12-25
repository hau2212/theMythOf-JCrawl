package themythofcrawl.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;

import themythofcrawl.model.Service;

/**
 * V_15.12 "Danh sách đẩy": past exchanges picked one by one from Burp (right-click), gathered across clicks, edited
 * (order, notes, removal, duplicates) and only then exported as a Logger++ file or pushed to the server. Nothing in
 * here is ever sent to the tested web site. Thread-safe; listeners run on the caller's thread.
 */
public final class PushList {
    /** At most this many exchanges (each keeps its full request and response). */
    public static final int MAX = 500;

    /**
     * One past exchange as it happened. Times in epoch ms (0 = unknown). {@code included}: ticked, only these are pushed and
     * exported (V_16.15). {@code pushedMs}, {@code pushedTo}: when and into which round it was written last (0 = never).
     */
    public record Item(long id, Service service, byte[] request, byte[] response, long timeMs, String tool, String source,
                       String note, long addedMs, boolean included, long pushedMs, String pushedTo) {
        public Item(long id, Service service, byte[] request, byte[] response, long timeMs, String tool, String source, String note, long addedMs) {
            this(id, service, request, response, timeMs, tool, source, note, addedMs, true, 0, "");
        }

        public Item {
            request = request == null ? new byte[0] : request;
            response = response == null ? new byte[0] : response;
            tool = Text.nz(tool);
            source = Text.nz(source);
            note = Text.nz(note);
            pushedTo = Text.nz(pushedTo);
        }

        public String method() {
            String[] rl = Text.requestLine(request);
            return rl == null ? "?" : rl[0];
        }

        public String pathQuery() {
            String[] rl = Text.requestLine(request);
            return rl == null ? "/" : rl[1];
        }

        public int status() {
            Integer s = HttpBytes.statusCode(response);
            return s == null ? 0 : s;
        }

        public String host() {
            return service == null ? "" : service.host();
        }

        Item withNote(String n) {
            return new Item(id, service, request, response, timeMs, tool, source, n, addedMs, included, pushedMs, pushedTo);
        }

        Item withId(long newId) {
            return new Item(newId, service, request, response, timeMs, tool, source, note, addedMs, included, pushedMs, pushedTo);
        }

        Item ticked(boolean on) {
            return new Item(id, service, request, response, timeMs, tool, source, note, addedMs, on, pushedMs, pushedTo);
        }

        Item written(long at, String round) {
            return new Item(id, service, request, response, timeMs, tool, source, note, addedMs, false, at, round);
        }

        public boolean pushedInto(String round) {
            return pushedMs > 0 && pushedTo.equalsIgnoreCase(Text.nz(round));
        }

        public boolean ok() {
            return status() >= 200 && status() < 300;
        }

        /** Same time, service, request and response bytes: the very same history entry added twice. */
        String exact() {
            return digest((timeMs + "|" + key(service) + "|" + request.length + "\n").getBytes(StandardCharsets.UTF_8), request, response);
        }

        /** Same method + host + path + query + body. V_16.21: the query counts, for it may say what is asked for (?action=...). */
        String sameCall() {
            int off = HttpBytes.bodyOffset(request);
            byte[] body = off < 0 || off >= request.length ? new byte[0] : Arrays.copyOfRange(request, off, request.length);
            return digest((method().toUpperCase(Locale.ROOT) + " " + key(service) + pathQuery() + "\n").getBytes(StandardCharsets.UTF_8), body);
        }
    }

    /**
     * What {@link #add} did. {@code twins}: of the same call only one stays ticked (V_16.21), these are the ones that are not.
     */
    public record Added(int added, int duplicates, int overLimit, int twins) {
    }

    /** By id, for what an item holds never changes: reading all answers again for each click would be slow. */
    private final Map<Long, String> exact = new HashMap<>();
    private final Map<Long, String> calls = new HashMap<>();

    private String exact(Item i) {
        return exact.computeIfAbsent(i.id(), k -> i.exact());
    }

    private String call(Item i) {
        return calls.computeIfAbsent(i.id(), k -> i.sameCall());
    }

    private final List<Item> items = new ArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private long nextId = 1;

    public synchronized List<Item> items() {
        return List.copyOf(items);
    }

    public synchronized int size() {
        return items.size();
    }

    public synchronized Item byId(long id) {
        for (Item i : items) {
            if (i.id() == id) {
                return i;
            }
        }
        return null;
    }

    public void addListener(Runnable r) {
        listeners.add(r);
    }

    public void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private void fire() {
        synchronized (this) {
            if (exact.size() > 2 * MAX || calls.size() > 2 * MAX) {                  // what is long gone
                Set<Long> now = new HashSet<>();
                items.forEach(i -> now.add(i.id()));
                exact.keySet().retainAll(now);
                calls.keySet().retainAll(now);
            }
        }
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
                // a listener must never break the list
            }
        }
    }

    /**
     * Adds exchanges at the end; the very same exchange already in the list is skipped. V_16.21: the same call a second time comes in
     * without its tick, unless it is the first one that was answered with 2xx: then that one is ticked and the one before is not.
     */
    public Added add(Collection<Item> in) {
        int added = 0;
        int dup = 0;
        int over = 0;
        int twins = 0;
        synchronized (this) {
            Set<String> have = new HashSet<>();
            Map<String, Integer> ticked = new HashMap<>();
            for (int k = 0; k < items.size(); k++) {
                have.add(exact(items.get(k)));
                if (items.get(k).included()) {
                    ticked.putIfAbsent(call(items.get(k)), k);
                }
            }
            for (Item i : in) {
                if (i == null) {
                    continue;
                }
                if (!have.add(i.exact())) {
                    dup++;
                    continue;
                }
                if (items.size() >= MAX) {
                    over++;
                    continue;
                }
                Item mine = i.withId(nextId++);
                if (mine.included()) {
                    Integer other = ticked.get(call(mine));
                    if (other != null && mine.ok() && !items.get(other).ok()) {
                        items.set(other, items.get(other).ticked(false));
                        other = null;
                        twins++;
                    } else if (other != null) {
                        mine = mine.ticked(false);
                        twins++;
                    }
                    if (other == null) {
                        ticked.put(call(mine), items.size());
                    }
                }
                items.add(mine);
                added++;
            }
        }
        if (added > 0) {
            fire();
        }
        return new Added(added, dup, over, twins);
    }

    /** Removes the given rows; returns how many went. */
    public int remove(Collection<Long> ids) {
        int n;
        synchronized (this) {
            int before = items.size();
            Set<Long> s = new HashSet<>(ids);
            items.removeIf(i -> s.contains(i.id()));
            n = before - items.size();
        }
        if (n > 0) {
            fire();
        }
        return n;
    }

    /**
     * Moves the given rows up ({@code delta} &lt; 0) or down by one place, keeping their order; rows already at the
     * edge stay. Returns true when anything moved.
     */
    public boolean move(Collection<Long> ids, int delta) {
        if (delta == 0 || ids.isEmpty()) {
            return false;
        }
        boolean moved = false;
        synchronized (this) {
            Set<Long> s = new HashSet<>(ids);
            if (delta < 0) {
                for (int i = 1; i < items.size(); i++) {
                    if (s.contains(items.get(i).id()) && !s.contains(items.get(i - 1).id())) {
                        swap(i, i - 1);
                        moved = true;
                    }
                }
            } else {
                for (int i = items.size() - 2; i >= 0; i--) {
                    if (s.contains(items.get(i).id()) && !s.contains(items.get(i + 1).id())) {
                        swap(i, i + 1);
                        moved = true;
                    }
                }
            }
        }
        if (moved) {
            fire();
        }
        return moved;
    }

    private void swap(int a, int b) {
        Item t = items.get(a);
        items.set(a, items.get(b));
        items.set(b, t);
    }

    public boolean setNote(long id, String note) {
        boolean changed = false;
        synchronized (this) {
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                if (it.id() == id && !it.note().equals(Text.nz(note).trim())) {
                    items.set(i, it.withNote(Text.nz(note).trim()));
                    changed = true;
                    break;
                }
            }
        }
        if (changed) {
            fire();
        }
        return changed;
    }

    /** The ticked ones, in order: what is pushed or exported. */
    public synchronized List<Item> included() {
        return items.stream().filter(Item::included).toList();
    }

    /** Ticks or unticks the given rows; returns how many changed. */
    public int include(Collection<Long> ids, boolean on) {
        Set<Long> s = new HashSet<>(ids);
        return change(i -> s.contains(i.id()) && i.included() != on ? i.ticked(on) : i);
    }

    public int includeAll(boolean on) {
        return change(i -> i.included() != on ? i.ticked(on) : i);
    }

    /** It is on the server now: said on its row, and no longer ticked, so the next push does not write it a second time. */
    public boolean pushed(long id, String round, long at) {
        return change(i -> i.id() == id ? i.written(at, round) : i) > 0;
    }

    private int change(UnaryOperator<Item> to) {
        int n = 0;
        synchronized (this) {
            for (int k = 0; k < items.size(); k++) {
                Item was = items.get(k);
                Item now = to.apply(was);
                if (now != was) {
                    items.set(k, now);
                    n++;
                }
            }
        }
        if (n > 0) {
            fire();
        }
        return n;
    }

    /**
     * "Bỏ trùng": keeps one of each same method + host + path + body: the first that is ticked, else the first. So what would
     * have been pushed is still pushed. Returns how many went.
     */
    public int dedupe() {
        int n;
        synchronized (this) {
            Set<Long> stay = new HashSet<>(keep().values());
            int before = items.size();
            items.removeIf(i -> !stay.contains(i.id()));
            n = before - items.size();
        }
        if (n > 0) {
            fire();
        }
        return n;
    }

    /** Of each call the one that stays: the first that is ticked, else the first. */
    private Map<String, Long> keep() {
        Map<String, Long> keep = new HashMap<>();
        for (boolean ticked : new boolean[] {true, false}) {
            for (Item i : items) {
                if (i.included() == ticked) {
                    keep.putIfAbsent(call(i), i.id());
                }
            }
        }
        return keep;
    }

    /** V_16.21: the ones "Bỏ trùng" would take away, each with the one that stays. */
    public synchronized Map<Long, Long> twins() {
        Map<Long, Long> out = new HashMap<>();
        if (items.size() > 1) {
            Map<String, Long> keep = keep();
            for (Item i : items) {
                Long k = keep.get(call(i));
                if (k != i.id()) {
                    out.put(i.id(), k);
                }
            }
        }
        return out;
    }

    /** Undo of a removal: the list as it was, and at the end what has come in since. */
    public void restore(List<Item> before) {
        synchronized (this) {
            Set<Long> had = new HashSet<>();
            before.forEach(i -> had.add(i.id()));
            List<Item> since = items.stream().filter(i -> !had.contains(i.id())).toList();
            Map<Long, Item> now = new HashMap<>();
            items.forEach(i -> now.put(i.id(), i));
            items.clear();
            before.forEach(i -> items.add(now.getOrDefault(i.id(), i)));
            items.addAll(since.subList(0, Math.min(since.size(), Math.max(0, MAX - items.size()))));
        }
        fire();
    }

    public void clear() {
        boolean had;
        synchronized (this) {
            had = !items.isEmpty();
            items.clear();
        }
        if (had) {
            fire();
        }
    }

    // ------------------------------------------------------------------ JSON (workspace file push-list.json)
    public String toJson() {
        return toJson(items());
    }

    /** Slow with big answers (all bytes as text): not on the EDT. */
    public static String toJson(List<Item> items) {
        List<Object> arr = new ArrayList<>();
        for (Item i : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("host", i.service() == null ? "" : i.service().host());
            m.put("port", i.service() == null ? 0 : i.service().port());
            m.put("secure", i.service() != null && i.service().secure());
            m.put("request", Base64.getEncoder().encodeToString(i.request()));
            m.put("response", Base64.getEncoder().encodeToString(i.response()));
            m.put("time", i.timeMs());
            m.put("tool", i.tool());
            m.put("source", i.source());
            m.put("note", i.note());
            m.put("added", i.addedMs());
            m.put("on", i.included());
            if (i.pushedMs() > 0) {
                m.put("pushed", i.pushedMs());
                m.put("round", i.pushedTo());
            }
            arr.add(m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 1);
        root.put("items", arr);
        return Json.write(root);
    }

    /** Replaces the list with what {@code json} holds (bad entries are skipped). */
    public void loadJson(String json) {
        List<Item> in = parse(json);
        synchronized (this) {
            items.clear();
        }
        putFirst(in);
    }

    /** What a file holds, in front of what has been added while it was being read. */
    public void putFirst(List<Item> stored) {
        synchronized (this) {
            List<Item> early = List.copyOf(items);
            Set<String> have = new HashSet<>();
            items.clear();
            for (Item i : stored) {
                if (items.size() < MAX) {
                    items.add(i.withId(nextId++));
                    have.add(exact(items.get(items.size() - 1)));
                }
            }
            for (Item i : early) {
                if (items.size() < MAX && have.add(i.exact())) {
                    items.add(i);
                }
            }
        }
        fire();
    }

    /** Bad entries are skipped; throws when the whole text is not one of ours. */
    public static List<Item> parse(String json) {
        List<Item> in = new ArrayList<>();
        if (json != null && !json.isBlank()) {
            Map<String, Object> root = Json.parseObject(json);
            for (Object o : Json.list(root, "items")) {
                if (!(o instanceof Map<?, ?> raw)) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) raw;
                try {
                    String host = Json.str(m, "host", "");
                    Service s = host.isEmpty() ? null
                            : new Service(host, (int) Json.num(m, "port", 443), Json.bool(m, "secure", true));
                    in.add(new Item(0, s, Base64.getDecoder().decode(Json.str(m, "request", "")),
                            Base64.getDecoder().decode(Json.str(m, "response", "")), Json.num(m, "time", 0),
                            Json.str(m, "tool", ""), Json.str(m, "source", ""), Json.str(m, "note", ""), Json.num(m, "added", 0),
                            Json.bool(m, "on", true), Json.num(m, "pushed", 0), Json.str(m, "round", "")));
                } catch (RuntimeException ignored) {
                    // a broken entry is skipped, the rest still loads
                }
            }
        }
        return in;
    }

    private static String key(Service s) {
        return s == null ? "" : s.host().toLowerCase(Locale.ROOT) + ":" + s.port();
    }

    private static String digest(byte[]... parts) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            for (byte[] p : parts) {
                d.update(p);
            }
            return Base64.getEncoder().encodeToString(Arrays.copyOf(d.digest(), 18));
        } catch (NoSuchAlgorithmException e) {
            int h = 7;
            for (byte[] p : parts) {
                h = h * 31 + Arrays.hashCode(p);
            }
            return Integer.toHexString(h);
        }
    }
}
