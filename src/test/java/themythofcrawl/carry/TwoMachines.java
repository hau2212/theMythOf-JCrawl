package themythofcrawl.carry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.BugMark;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.RoleResult;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Machine;
import themythofcrawl.store.Workspaces;

/** Two computers with a JCrawl each: helpers of the V_16.13 carry tests. */
final class TwoMachines {
    static final char[] PASS = "mat khau 123".toCharArray();
    static final Machine PC = new Machine("aaaaaaaaaaaa", "PC công ty");
    static final Machine LAPTOP = new Machine("bbbbbbbbbbbb", "Laptop");

    private TwoMachines() {
    }

    /** One computer's JCrawl on one workspace folder. */
    static final class Side implements AutoCloseable {
        final V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        final Path dir;
        final Machine me;
        final Engine e;
        int bodies;

        Side(Path dir, Machine me) {
            this.dir = dir;
            this.me = me;
            if (!Files.isRegularFile(dir.resolve(FileStorage.META))) {
                Workspaces.setMeta(dir, "name", dir.getFileName().toString());
                Workspaces.setMeta(dir, "project", "Du an thu");
            }
            e = V1613KeepOkTest.engine(site, dir);
            e.setMachine(me.id(), me.name());
        }

        ApiGroup get(String path) {
            return capture("GET", path, 200);
        }

        ApiGroup capture(String method, String path, int status) {
            return V1613KeepOkTest.capture(e, method, path, V1613KeepOkTest.resp(status, "{\"tu\":\"" + me.id().charAt(0) + bodies++ + path + "\"}"));
        }

        void send(ApiGroup g, int status) {
            site.answer = r -> V1613KeepOkTest.resp(status, "{\"vai\":\"" + me.id().charAt(0) + bodies++ + "\"}");
            e.forceRawReplay(g, List.of(g.results().get(0)));
            wait(e);
        }

        void resend(ApiGroup g, int status) {
            site.answer = r -> V1613KeepOkTest.resp(status, "{\"goc\":\"" + me.id().charAt(0) + bodies++ + "\"}");
            e.forceRawReplay(g, List.of(g.origResult()));
            wait(e);
        }

        private static void wait(Engine e) {
            try {
                V1613KeepOkTest.waitSends(e);
            } catch (Exception x) {
                throw new IllegalStateException(x);
            }
        }

        FileStorage reopen() {
            return new FileStorage(dir, "ws").by(me);
        }

        Clones.Outcome merge(Pack.Opened pack) {
            return e.whileStill(() -> Clones.mergeReturn(dir, pack, pack.items().get(0), me, e.lineUp()), this::reopen);
        }

        /** The files right after {@link #undo}, before the workspace is read again: reading it may work something out and save it. */
        Map<String, String> undone;

        Clones.Undone undo() {
            return e.whileStill(() -> {
                Clones.Undone u = Clones.undo(dir, me);
                undone = files(dir);
                return u;
            }, this::reopen);
        }

        Snapshot now() {
            return e.whileStill(() -> Snapshot.of(WsDoc.read(dir)));
        }

        @Override
        public void close() {
            e.close();
        }
    }

    /** The parent as a child workspace on the other computer: file written, read, unpacked. */
    static Path carry(Side parent, Path tmp, String name) {
        try {
            Path file = tmp.resolve(name + Pack.EXT);
            parent.e.whileStill(() -> Clones.carry(file, PASS, List.of(parent.dir), PC, new Clones.Options("Laptop", true, null)));
            try (Pack.Opened o = Pack.open(file, PASS, tmp.resolve("may-kia"))) {
                return Clones.unpack(o, o.items().get(0), tmp.resolve("may-kia"));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Null when nothing changed. */
    static Pack.Opened giveBack(Side child, Path tmp, String name, boolean all) {
        try {
            Path file = tmp.resolve(name + Pack.EXT);
            Clones.Made m = child.e.whileStill(() -> Clones.giveBack(file, PASS, List.of(child.dir), LAPTOP, all,
                    new Clones.Options("", true, null)));
            return m == null ? null : Pack.open(file, PASS, tmp.resolve("mo"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------ random work
    static final List<String> BRANCHES = List.of("Toppage > Khách", "Toppage > Khách > Sửa", "Toppage > Đơn", "Toppage > Đơn > Hủy", "Kho", "Kho > Nhập");
    static final List<String> PATHS = List.of("/api/khach", "/api/khach/1", "/api/don", "/api/don/huy", "/api/kho", "/api/kho/nhap", "/api/tim",
            "/api/bao-cao", "/api/tep", "/api/quyen", "/api/nhat-ky", "/api/cau-hinh");
    static final List<String> METHODS = List.of("GET", "POST", "DELETE");
    static final int[] STATUS = {200, 200, 200, 201, 302, 400, 403, 404, 500};

    static void work(Side s, Random r, int steps) {
        work(s, r, steps, true);
    }

    /** @param names also rename and delete whole branches */
    static void work(Side s, Random r, int steps, boolean names) {
        for (int i = 0; i < steps; i++) {
            step(s, r, names);
        }
    }

    private static <T> T any(List<T> l, Random r) {
        return l.get(r.nextInt(l.size()));
    }

    static String step(Side s, Random r, boolean names) {
        Engine e = s.e;
        List<ApiGroup> gs = new ArrayList<>(e.groups());
        int k = gs.isEmpty() ? 0 : r.nextInt(24);
        ApiGroup g = gs.isEmpty() ? null : any(gs, r);
        switch (k) {
            case 0, 1, 2, 3, 4 -> {
                e.setDestination(any(BRANCHES, r));
                try {
                    s.capture(any(METHODS, r), any(PATHS, r) + (r.nextInt(3) == 0 ? "/" + (char) ('a' + r.nextInt(6)) : ""), STATUS[r.nextInt(STATUS.length)]);
                } catch (AssertionError x) {
                    // the same API again: not a new one
                }
            }
            case 5, 6, 7 -> s.send(g, STATUS[r.nextInt(STATUS.length)]);
            case 8 -> s.resend(g, STATUS[r.nextInt(STATUS.length)]);
            case 9, 10 -> e.moveToPath(List.of(g), any(BRANCHES, r), "");
            case 11 -> e.setApiTag(List.of(g), any(List.of("NEW", "BUG", "CHECK"), r), r.nextBoolean());
            case 12 -> e.putBug(g, BugMark.create(BugMark.Type.OTHER, null, null, "USER", "loi " + r.nextInt(1000), s.me.name()));
            case 13 -> {
                if (!g.bugs().isEmpty()) {
                    BugMark b = any(g.bugs(), r);
                    e.putBug(g, b.with(b.type(), BugMark.Severity.HIGH, b.status(), b.role(), "sua " + s.me.name() + r.nextInt(1000)));
                }
            }
            case 14 -> {
                if (!g.bugs().isEmpty()) {
                    e.removeBug(g, any(g.bugs(), r).id());
                }
            }
            case 15 -> e.putQa(g, QaItem.create(QaItem.Kind.QA, "hoi " + r.nextInt(1000), List.of(), "A", s.me.name()));
            case 16 -> {
                if (!g.qa().isEmpty()) {
                    e.putQa(g, any(g.qa(), r).withMessage(new QaItem.Msg(s.me.name(), System.currentTimeMillis(), "tra loi " + r.nextInt(1000), r.nextBoolean())));
                }
            }
            case 17 -> e.remove(List.of(g), "");
            case 18 -> {
                if (names && r.nextInt(3) == 0) {
                    String from = any(e.branches(), r).name();
                    e.renamePrefix(from, from + " " + (char) ('A' + r.nextInt(26)));
                }
            }
            case 19 -> e.setBranchColor(any(BRANCHES, r), String.format("#%06X", r.nextInt(0xFFFFFF)));
            case 20 -> {
                List<ApiGroup> same = gs.stream().filter(x -> x.branch().equals(g.branch())).limit(3).toList();
                e.createCluster(g.branch(), "Cum " + r.nextInt(4), "BLUE", same);
            }
            case 21 -> {
                if (!e.clusters().isEmpty()) {
                    if (r.nextBoolean()) {
                        e.dissolveCluster(any(e.clusters(), r).id());
                    } else {
                        e.renameCluster(any(e.clusters(), r).id(), "Doi " + r.nextInt(9), "GREEN");
                    }
                }
            }
            case 22 -> e.confirm(List.of(g), "");
            default -> {
                if (names && r.nextInt(4) == 0) {
                    e.deletePrefix(any(e.branches(), r).name(), r.nextBoolean());
                } else {
                    g.setRoleOverride("USER", r.nextInt(3) == 0 ? null : (Boolean) r.nextBoolean());
                    e.touch(g);
                }
            }
        }
        return k + " " + (g == null ? "" : g.gid());
    }

    // ------------------------------------------------------------------ what a side has, read without the code under test
    static String text(Blob b) {
        byte[] x = Blob.bytesOf(b);
        return x == null ? "" : new String(x, StandardCharsets.ISO_8859_1);
    }

    /** Says only what differs. */
    static void same(Map<?, ?> want, Map<?, ?> got, String what) {
        List<String> out = new ArrayList<>();
        java.util.Set<Object> keys = new java.util.LinkedHashSet<>(want.keySet());
        keys.addAll(got.keySet());
        for (Object k : keys) {
            Object a = want.get(k);
            Object b = got.get(k);
            if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) {
                java.util.Set<Object> in = new java.util.LinkedHashSet<>(x.keySet());
                in.addAll(y.keySet());
                for (Object i : in) {
                    diff(k + "." + i, x.get(i), y.get(i), out);
                }
            } else {
                diff(String.valueOf(k), a, b, out);
            }
        }
        if (!out.isEmpty()) {
            throw new AssertionError(what + ":\n" + String.join("\n", out));
        }
    }

    private static void diff(String k, Object a, Object b, List<String> out) {
        if (!java.util.Objects.equals(a, b)) {
            String x = String.valueOf(a);
            String y = String.valueOf(b);
            int i = 0;
            while (i < Math.min(x.length(), y.length()) && x.charAt(i) == y.charAt(i)) {
                i++;
            }
            int from = Math.max(0, i - 60);
            out.add("  Error " + k + ": want ..." + x.substring(from, Math.min(x.length(), i + 120)).replace('\r', ' ').replace('\n', ' ')
                    + "\n  Error " + " ".repeat(k.length()) + "  got ..." + y.substring(from, Math.min(y.length(), i + 120)).replace('\r', ' ').replace('\n', ' '));
        }
    }

    /** The workspace fits together: what is on the disk is what is open, every API has its branch, groups and book name living APIs. */
    static void sound(Side s) {
        List<String> bad = new ArrayList<>(s.e.openNotes());
        if (s.e.saveHold() != null) {
            bad.add("hold " + s.e.saveHold());
        }
        s.e.flush();
        Map<Integer, Map<String, String>> open = seen(s.e);
        WsDoc d = WsDoc.read(s.dir);
        if (!d.unreadable.isEmpty() || !d.apis.keySet().equals(open.keySet())) {
            bad.add("on disk " + d.apis.keySet() + ", open " + open.keySet());
        }
        java.util.Set<Long> branches = Renames.names(d.state).keySet();
        java.util.Set<String> keys = new java.util.HashSet<>();
        java.util.Set<String> copies = new java.util.HashSet<>();
        d.apis.forEach((g, doc) -> {
            if (!branches.contains(themythofcrawl.core.Json.num(doc, "branch_id", -1))) {
                bad.add(g + " has no branch");
            }
            keys.add(themythofcrawl.core.Json.str(doc, "book_key", ""));
            if (!copies.add(themythofcrawl.core.Json.str(doc, "book_key", "") + themythofcrawl.core.Json.num(doc, "dup_no", 1))) {
                bad.add(g + " is a copy with a number already used");
            }
        });
        for (var c : s.e.clusters()) {
            for (int g : c.gids()) {
                if (!open.containsKey(g)) {
                    bad.add("group " + c.name() + " has " + g);
                }
            }
        }
        for (var r : s.e.book().records()) {
            if (r.gid != null && !open.containsKey(r.gid)) {
                bad.add("book " + r.key + " names " + r.gid);
            }
            if (r.gid == null && keys.contains(r.key)) {
                bad.add("book " + r.key + " names nobody");
            }
        }
        for (int g : open.keySet()) {
            if (g >= themythofcrawl.core.Json.num(d.state, "next_gid", 0)) {
                bad.add("next number would be used twice");
            }
        }
        if (!bad.isEmpty()) {
            throw new AssertionError("not sound: " + bad.subList(0, Math.min(6, bad.size())));
        }
    }

    /** Everything a user sees of an API, as text; the branch apart. */
    static Map<String, String> seen(ApiGroup g) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("api", g.method() + " " + g.path() + " " + g.host());
        m.put("msg", g.origStatus() + " " + text(g.origRequest()) + "|" + text(g.origResponse()));
        m.put("ok", text(g.firstOkRequest()) + "|" + text(g.firstOkResponse()));
        m.put("goc", g.origResult().status() + " " + text(g.origResult().responseBlob()));
        for (RoleResult r : g.results()) {
            m.put("vai " + r.roleKey(), r.status() + " " + text(r.responseBlob()) + " " + r.error());
        }
        m.put("cu", g.versions().stream().map(v -> v.row() + " " + v.exchange().status() + " " + text(v.exchange().request()) + text(v.exchange().response()))
                .sorted().toList().toString());
        m.put("tag", g.tags().stream().sorted().toList().toString());
        m.put("loi", g.bugs().stream().map(b -> b.id() + b.shortText() + b.note()).sorted().toList().toString());
        m.put("hoi", g.qa().stream().map(q -> q.id() + q.question() + q.answer() + q.thread().size()).sorted().toList().toString());
        m.put("quyen", g.roleOverrides().toString());
        m.put("ghi", g.mergeNotes().stream().map(n -> n.text()).toList().toString());
        m.put("nhanh", g.branch());
        m.put("cho", g.pending() + " " + g.hidden());
        return m;
    }

    static Map<Integer, Map<String, String>> seen(Engine e) {
        Map<Integer, Map<String, String>> m = new TreeMap<>();
        List<ApiGroup> all = new ArrayList<>(e.groups());
        all.addAll(e.hiddenGroups());
        for (ApiGroup g : all) {
            m.put(g.gid(), seen(g));
        }
        return m;
    }

    /** What is outside the APIs. */
    static Map<String, String> tree(Engine e) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("nhanh", e.branches().stream().map(b -> b.name()).distinct().sorted().toList().toString());
        Map<String, String> colors = new TreeMap<>();
        for (var b : e.branches()) {
            colors.put(b.name(), String.valueOf(e.explicitBranchColor(b.name())));
        }
        m.put("mau", colors.toString());
        m.put("cum", e.clusters().stream().map(c -> c.branchPath() + "/" + c.name() + "/" + c.colorKey() + new java.util.TreeSet<>(c.gids())).sorted()
                .toList().toString());
        m.put("cho", e.book().records().stream().filter(r -> r.gid != null || r.place != null)
                .map((PlacementBook.Record r) -> r.key + "=" + r.place + "," + r.gid + "," + r.pending + "," + r.nextNo + "," + r.seen).sorted().toList().toString());
        return m;
    }

    /** Every file of the APIs and the tree, to prove that two folders hold the same. */
    static Map<String, String> files(Path ws) {
        Map<String, String> m = new TreeMap<>();
        try (var s = Files.walk(ws.resolve("apis"))) {
            for (Path p : s.filter(Files::isRegularFile).toList()) {
                String n = ws.relativize(p).toString();
                if (!n.endsWith("meta.cu.json")) {
                    byte[] b = Files.readAllBytes(p);
                    m.put(n, n.endsWith(".json") ? new String(b, StandardCharsets.UTF_8) : Arrays.hashCode(b) + "/" + b.length);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return m;
    }
}
