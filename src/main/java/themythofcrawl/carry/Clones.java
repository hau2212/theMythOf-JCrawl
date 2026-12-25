package themythofcrawl.carry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import themythofcrawl.app.GroupCodec;
import themythofcrawl.app.LineUp;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.export.CarriedDesigns;
import themythofcrawl.project.CarriedLooks;
import themythofcrawl.project.CarriedNumbers;
import themythofcrawl.project.Numbers;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.FolderChange;
import themythofcrawl.store.Machine;
import themythofcrawl.store.Workspaces;

/**
 * V_16.13 (P3): "bản cha / bản con". The parent keeps, per child, what both sides were when they were last the same work
 * ({@code ban-con/}); the child keeps what it was at the split and at each return ({@code ban-cha/}). All methods work on
 * folders: the caller makes sure nothing writes in them meanwhile ({@code Engine.whileStill}).
 */
public final class Clones {
    static final String CHILDREN = "ban-con";
    static final String PARENT = "ban-cha";
    static final String PARENT_FILE = PARENT + "/ban-cha.json";
    /** Meta key of a child's workspace.json: the id of its parent. */
    public static final String CLONE_OF = "clone_of";
    /** Meta key of a child whose work went into a newer child: the folder name of that one. */
    public static final String REPLACED = "replaced_by";
    private static final String QA_IMAGES = "anh-qa";
    private static final String EXCEL = "excel-chuan";
    private static final long MAX_EXTRA = 200L << 20;
    /** V_16.16: beside {@code goc-N}: the numbers (STT) at that time. In a return: those the child had when it was last the same as its parent. */
    private static final String NUMBERS = "stt-", LOOKS = "anh-", DESIGNS = "mau-";

    /** One return that was merged into the parent. */
    public record Merged(String pack, int no, long at, int added, int updated) {
    }

    /**
     * A child as its parent knows it.
     *
     * @param part  V_16.16: the branches it was made of, empty = all
     * @param light V_16.16: made without requests and responses
     */
    public record Child(String id, String workspace, String machine, long at, boolean dropped, List<Merged> merged,
                        Map<Integer, Integer> gids, Map<Long, Long> branches, List<String> part, boolean light) {
        public int lastReturn() {
            return merged.stream().mapToInt(Merged::no).max().orElse(0);
        }

        /** When something last came from it: the split, or the last return. */
        public long heard() {
            return merged.stream().mapToLong(Merged::at).max().orElse(at);
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("workspace", workspace);
            m.put("machine", machine);
            m.put("at", at);
            m.put("dropped", dropped);
            List<Object> l = new ArrayList<>();
            for (Merged x : merged) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("pack", x.pack());
                r.put("no", x.no());
                r.put("at", x.at());
                r.put("added", x.added());
                r.put("updated", x.updated());
                l.add(r);
            }
            m.put("merged", l);
            Map<String, Object> g = new LinkedHashMap<>();
            gids.forEach((k, v) -> g.put(String.valueOf(k), (long) v));
            m.put("gids", g);
            Map<String, Object> b = new LinkedHashMap<>();
            branches.forEach((k, v) -> b.put(String.valueOf(k), v));
            m.put("branches", b);
            if (!part.isEmpty()) {
                m.put("part", new ArrayList<Object>(part));
            }
            if (light) {
                m.put("light", true);
            }
            return m;
        }

        static Child from(Map<String, Object> m) {
            List<Merged> l = new ArrayList<>();
            for (Object o : Json.list(m, "merged")) {
                Map<String, Object> r = Prints.map(o);
                l.add(new Merged(Json.str(r, "pack", ""), (int) Json.num(r, "no", 0), Json.num(r, "at", 0), (int) Json.num(r, "added", 0),
                        (int) Json.num(r, "updated", 0)));
            }
            Map<Integer, Integer> g = new TreeMap<>();
            Json.obj(m, "gids").forEach((k, v) -> g.put(Integer.parseInt(k), ((Number) v).intValue()));
            Map<Long, Long> b = new TreeMap<>();
            Json.obj(m, "branches").forEach((k, v) -> b.put(Long.parseLong(k), ((Number) v).longValue()));
            return new Child(Json.str(m, "id", ""), Json.str(m, "workspace", ""), Json.str(m, "machine", ""), Json.num(m, "at", 0),
                    Json.bool(m, "dropped", false), l, g, b, Json.list(m, "part").stream().map(String::valueOf).toList(), Json.bool(m, "light", false));
        }

        Child with(boolean drop) {
            return new Child(id, workspace, machine, at, drop, merged, gids, branches, part, light);
        }
    }

    /** One file a child gave back. */
    public record Return(int no, long at, int apis) {
    }

    /** The parent as its child knows it. */
    public record Parent(String cloneId, String workspaceId, String name, String project, String machine, long at, List<Return> returns) {
        public int lastReturn() {
            return returns.stream().mapToInt(Return::no).max().orElse(0);
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("clone", cloneId);
            m.put("workspace", workspaceId);
            m.put("name", name);
            m.put("project", project);
            m.put("machine", machine);
            m.put("at", at);
            List<Object> l = new ArrayList<>();
            for (Return r : returns) {
                l.add(new LinkedHashMap<>(Map.of("no", (long) r.no(), "at", r.at(), "apis", (long) r.apis())));
            }
            m.put("returns", l);
            return m;
        }

        static Parent from(Map<String, Object> m) {
            List<Return> l = new ArrayList<>();
            for (Object o : Json.list(m, "returns")) {
                Map<String, Object> r = Prints.map(o);
                l.add(new Return((int) Json.num(r, "no", 0), Json.num(r, "at", 0), (int) Json.num(r, "apis", 0)));
            }
            return new Parent(Json.str(m, "clone", ""), Json.str(m, "workspace", ""), Json.str(m, "name", ""), Json.str(m, "project", ""),
                    Json.str(m, "machine", ""), Json.num(m, "at", 0), l);
        }
    }

    private Clones() {
    }

    static String newId() {
        byte[] b = new byte[9];
        new SecureRandom().nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    private static <T> Map<T, T> same(Set<T> keys) {
        Map<T, T> m = new TreeMap<>();
        keys.forEach(k -> m.put(k, k));
        return m;
    }

    private static Map<String, Object> readMap(Path p) {
        try {
            return Files.isRegularFile(p) ? Json.parseObject(Files.readString(p, StandardCharsets.UTF_8)) : null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] json(Map<String, Object> m) {
        return Json.pretty(m).getBytes(StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ who belongs to whom
    public static List<Child> children(Path ws) {
        List<Child> out = new ArrayList<>();
        Path d = ws.resolve(CHILDREN);
        if (!Files.isDirectory(d)) {
            return out;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d, "*.json")) {
            for (Path p : ds) {
                try {
                    out.add(Child.from(readMap(p)));
                } catch (RuntimeException e) {
                    // not one of ours
                }
            }
        } catch (IOException e) {
            return out;
        }
        out.sort(Comparator.comparingLong(Child::at));
        return out;
    }

    public static Child child(Path ws, String id) {
        return children(ws).stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
    }

    /** "Bỏ bản con này": the child is not waited for any more; the parent itself does not change. */
    public static void drop(Path ws, String id) {
        Child c = child(ws, id);
        if (c != null) {
            ProjectStore.write(ws.resolve(CHILDREN).resolve(id + ".json"), json(c.with(true).toMap()));
        }
    }

    /** Null = this workspace is nobody's child. */
    public static Parent parent(Path ws) {
        Map<String, Object> m = readMap(ws.resolve(PARENT_FILE));
        return m == null ? null : Parent.from(m);
    }

    /**
     * What a child changed since it last gave something back.
     *
     * @param apis    every API that is new, changed or deleted
     * @param tree    also the tree itself: branches, colours, groups, rules
     * @param files   V_16.20: designs of files, sets of files
     * @param branches new branches
     */
    public record Waiting(TreeSet<Integer> apis, boolean tree, boolean files, int added, int deleted, int branches) {
        public static final Waiting NONE = new Waiting(new TreeSet<>(), false, false, 0, 0, 0);

        public int changed() {
            return apis.size() - added - deleted;
        }

        public boolean nothing() {
            return apis.isEmpty() && !tree && !files;
        }
    }

    public static Waiting waiting(Path child, WsDoc now) {
        Parent p = parent(child);
        return p == null ? Waiting.NONE : waiting(child, p.lastReturn(), Snapshot.of(now));
    }

    /** Everything since the split. */
    public static Waiting all(Path child, WsDoc now) {
        return parent(child) == null ? Waiting.NONE : waiting(child, 0, Snapshot.of(now));
    }

    private static Waiting waiting(Path child, int since, Snapshot now) {
        Snapshot was = base(child, since);
        TreeSet<Integer> apis = changed(was, now);
        apis.removeIf(g -> Prints.sameButTimes(now.prints().get(g), was.prints().get(g))
                || !was.prints().containsKey(g) && Json.num(now.prints().get(g), Prints.FOLD, 0) != 0);   // shown inside another line
        int added = (int) apis.stream().filter(g -> !was.prints().containsKey(g)).count();
        int deleted = 0;
        for (Integer g : was.prints().keySet()) {
            if (!now.prints().containsKey(g)) {
                apis.add(g);
                deleted++;
            }
        }
        Set<Long> branches = new TreeSet<>(Renames.names(now.state()).keySet());
        branches.removeAll(Renames.names(was.state()).keySet());
        boolean tree = !States.same(was.state(), now.state())
                || CarriedNumbers.changed(CarriedNumbers.of(ProjectStore.projectDirOf(child), null), numbers(child, since))
                || CarriedLooks.changed(ProjectStore.projectDirOf(child), child.resolve(PARENT).resolve(LOOKS + since + ".json"));
        boolean files = CarriedDesigns.changed(ProjectStore.projectDirOf(child), child.resolve(PARENT).resolve(DESIGNS + since + ".json"));
        return new Waiting(apis, tree, files, added, deleted, branches.size());
    }

    private static TreeSet<Integer> changed(Snapshot was, Snapshot now) {
        TreeSet<Integer> s = new TreeSet<>();
        now.prints().forEach((g, p) -> {
            if (!Prints.same(p, was.prints().get(g))) {
                s.add(g);
            }
        });
        return s;
    }

    private static Snapshot base(Path child, int no) {
        return snapshot(child.resolve(PARENT).resolve("goc-" + no + ".json.gz"));
    }

    private static Map<String, Numbers.Num> numbers(Path child, int no) {
        return CarriedNumbers.read(child.resolve(PARENT).resolve(NUMBERS + no + ".json"));
    }

    static Snapshot snapshot(Path p) {
        try {
            return Snapshot.from(Files.readAllBytes(p));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------ making files
    /**
     * @param images   also the pictures of the questions
     * @param settings {@code cau-hinh-may.json} to take along, or null
     * @param part     what of the workspaces goes along
     */
    public record Options(String childMachine, boolean images, byte[] settings, Part part) {
        public Options(String childMachine, boolean images, byte[] settings) {
            this(childMachine, images, settings, Part.ALL);
        }
    }

    /** What went into a file. */
    public record Made(Path file, int apis, List<String> children, long size) {
    }

    private static Map<String, Object> head(Pack.Kind kind, Machine me, List<Object> items) {
        Map<String, Object> i = new LinkedHashMap<>();
        i.put("kind", kind.name());
        i.put("pack", newId());
        i.put("at", System.currentTimeMillis());
        i.put("machine", new LinkedHashMap<>(Map.of("id", me.id(), "name", me.name())));
        i.put("items", items);
        return i;
    }

    private static void apis(WsDoc d, String at, Iterable<Integer> gids, Pack.Entries out) throws IOException {
        for (int g : gids) {
            out.add(at + "apis/" + g + "/meta.json", Json.write(d.apis.get(g)).getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, byte[]> f : d.messagesOf(g).entrySet()) {
                out.add(at + "apis/" + g + "/" + f.getKey(), f.getValue());
            }
        }
    }

    /**
     * "Tạo bản con mang đi": every workspace of {@code list} as a child, in one file. The parents write down their child only
     * when the file is complete.
     */
    public static Made carry(Path file, char[] password, List<Path> list, Machine me, Options o) throws IOException {
        List<Object> items = new ArrayList<>();
        List<WsDoc> docs = new ArrayList<>();
        List<byte[]> bases = new ArrayList<>();
        List<byte[]> wholes = new ArrayList<>();
        List<Child> children = new ArrayList<>();
        long now = System.currentTimeMillis();
        int apis = 0;
        for (int i = 0; i < list.size(); i++) {
            Path ws = list.get(i);
            if (parent(ws) != null) {
                throw new IOException("Workspace này là bản con, trả về bản cha trước rồi tạo bản con từ bản cha.");
            }
            WsDoc whole = readable(ws);
            WsDoc d = o.part().of(whole);
            if (d.apis.isEmpty() && !whole.apis.isEmpty()) {
                throw new IOException("Workspace " + ProjectStore.safe(Json.str(item(ws, i), "name", "")) + " không có API trong các nhánh đã chọn.");
            }
            docs.add(d);
            bases.add(Snapshot.of(d).bytes());
            wholes.add(d == whole ? bases.get(i) : Snapshot.of(whole).bytes());
            String id = newId();
            Map<String, Object> it = item(ws, i);
            it.put("clone", id);
            it.put("apis", d.apis.size());
            items.add(it);
            children.add(new Child(id, Json.str(it, "name", ""), o.childMachine(), now, false, List.of(), same(d.apis.keySet()),
                    same(Renames.names(d.state).keySet()), o.part().names(), !o.part().messages()));
            apis += d.apis.size();
        }
        Set<String> keys = o.part().keys(docs);
        Pack.write(file, password, head(Pack.Kind.CLONE, me, items), out -> {
            for (int i = 0; i < list.size(); i++) {
                String at = "ws" + i + "/";
                out.add(at + "state.json", Json.write(docs.get(i).state).getBytes(StandardCharsets.UTF_8));
                out.add(at + PARENT + "/goc-0.json.gz", bases.get(i));
                apis(docs.get(i), at, docs.get(i).apis.keySet(), out);
                Path kids = list.get(i).resolve(CHILDREN);   // lets the other computer join the work of an older child to this one
                for (Child c : o.part().all() ? children(list.get(i)) : List.<Child>of()) {   // they tell all of the parent
                    if (!c.dropped()) {
                        for (String f : List.of(".json", ".cha.json.gz", ".con.json.gz")) {
                            out.add(at + CHILDREN + "/" + c.id() + f, Files.readAllBytes(kids.resolve(c.id() + f)));
                        }
                    }
                }
            }
            extras(ProjectStore.projectDirOf(list.get(0)), docs, o, out);
            out.add(CarriedNumbers.FILE, CarriedNumbers.bytes(CarriedNumbers.of(ProjectStore.projectDirOf(list.get(0)), keys)));
        });
        for (int i = 0; i < list.size(); i++) {
            Path kids = list.get(i).resolve(CHILDREN);
            String id = children.get(i).id();
            ProjectStore.write(kids.resolve(id + ".cha.json.gz"), wholes.get(i));
            ProjectStore.write(kids.resolve(id + ".con.json.gz"), bases.get(i));
            ProjectStore.write(kids.resolve(id + ".json"), json(children.get(i).toMap()));
        }
        return new Made(file, apis, children.stream().map(Child::id).toList(), Files.size(file));
    }

    /** "Xuất workspace ra file": for a colleague, no tie is kept. */
    public static Made export(Path file, char[] password, Path ws, Machine me, Options o) throws IOException {
        WsDoc whole = readable(ws);
        WsDoc d = o.part().of(whole);
        if (d.apis.isEmpty() && !whole.apis.isEmpty()) {
            throw new IOException("Không có API trong các nhánh đã chọn.");
        }
        Set<String> keys = o.part().keys(List.of(d));
        Map<String, Object> it = item(ws, 0);
        it.put("apis", d.apis.size());
        Pack.write(file, password, head(Pack.Kind.WORKSPACE, me, List.of(it)), out -> {
            out.add("ws0/state.json", Json.write(d.state).getBytes(StandardCharsets.UTF_8));
            apis(d, "ws0/", d.apis.keySet(), out);
            extras(ProjectStore.projectDirOf(ws), List.of(d), o, out);
            out.add(CarriedNumbers.FILE, CarriedNumbers.bytes(CarriedNumbers.of(ProjectStore.projectDirOf(ws), keys)));
        });
        return new Made(file, d.apis.size(), List.of(), Files.size(file));
    }

    /**
     * "Trả về bản cha": what each child changed since its last return, or since the split with {@code all}.
     *
     * @return null when nothing changed; no file is written then
     */
    public static Made giveBack(Path file, char[] password, List<Path> list, Machine me, boolean all, Options o) throws IOException {
        List<Object> items = new ArrayList<>();
        List<WsDoc> docs = new ArrayList<>();
        List<Snapshot> nows = new ArrayList<>();
        List<TreeSet<Integer>> sent = new ArrayList<>();
        List<Path> from = new ArrayList<>();
        int apis = 0;
        for (Path ws : list) {
            Parent p = parent(ws);
            if (p == null) {
                throw new IOException("Workspace này không phải bản con.");
            }
            WsDoc d = readable(ws);
            Snapshot now = Snapshot.of(d);
            int since = all ? 0 : p.lastReturn();
            if (waiting(ws, since, now).nothing()) {
                continue;
            }
            // also what changed and changed back: the parent may have merged a return in between
            Set<Integer> gids = new TreeSet<>();
            for (int n = since; n <= p.lastReturn(); n++) {
                gids.addAll(changed(base(ws, n), now));
            }
            Map<String, Object> it = item(ws, from.size());
            it.put("clone", p.cloneId());
            it.put("parent", p.workspaceId());
            it.put("parent_name", p.name());
            it.put("parent_project", p.project());
            it.put("no", (long) p.lastReturn() + 1);
            it.put("since", (long) since);
            it.put("apis", gids.size());
            items.add(it);
            docs.add(d);
            nows.add(now);
            sent.add(new TreeSet<>(gids));
            from.add(ws);
            apis += gids.size();
        }
        if (from.isEmpty()) {
            return null;
        }
        Map<String, Numbers.Num> stt = CarriedNumbers.of(ProjectStore.projectDirOf(from.get(0)), null);
        Pack.write(file, password, head(Pack.Kind.RETURN, me, items), out -> {
            out.add(CarriedNumbers.FILE, CarriedNumbers.bytes(stt));
            for (int i = 0; i < from.size(); i++) {
                out.add("ws" + i + "/" + CarriedNumbers.FILE, CarriedNumbers.bytes(numbers(from.get(i), (int) Json.num(Prints.map(items.get(i)), "since", 0))));
                out.add("ws" + i + "/nay.json.gz", nows.get(i).bytes());
                apis(docs.get(i), "ws" + i + "/", sent.get(i), out);
            }
            extras(ProjectStore.projectDirOf(from.get(0)), docs, new Options("", o.images(), o.settings()), out);
        });
        for (int i = 0; i < from.size(); i++) {
            Path ws = from.get(i);
            Parent p = parent(ws);
            int no = p.lastReturn() + 1;
            ProjectStore.write(ws.resolve(PARENT).resolve("goc-" + no + ".json.gz"), nows.get(i).bytes());
            ProjectStore.write(ws.resolve(PARENT).resolve(NUMBERS + no + ".json"), CarriedNumbers.bytes(stt));
            ProjectStore.write(ws.resolve(PARENT).resolve(LOOKS + no + ".json"), CarriedLooks.with(null, ProjectStore.projectDirOf(ws)));
            ProjectStore.write(ws.resolve(PARENT).resolve(DESIGNS + no + ".json"), CarriedDesigns.with(null, ProjectStore.projectDirOf(ws)));
            List<Return> l = new ArrayList<>(p.returns());
            l.add(new Return(no, System.currentTimeMillis(), sent.get(i).size()));
            ProjectStore.write(ws.resolve(PARENT_FILE), json(new Parent(p.cloneId(), p.workspaceId(), p.name(), p.project(), p.machine(), p.at(), l)
                    .toMap()));
        }
        return new Made(file, apis, List.of(), Files.size(file));
    }

    /** An API that cannot be read would look deleted on the other side. */
    private static WsDoc readable(Path ws) throws IOException {
        WsDoc d = WsDoc.read(ws);
        if (!d.unreadable.isEmpty()) {
            throw new IOException("Có " + d.unreadable.size() + " API không đọc được trong workspace " + Workspaces.metaValue(ws, "name")
                    + " (số " + String.join(", ", d.unreadable.stream().sorted().limit(8).map(String::valueOf).toList()) + "). Mở lại workspace để JCrawl dùng bản lưu trước đó, rồi thử lại.");
        }
        if (d.state.isEmpty()) {
            throw new IOException("Workspace " + Workspaces.metaValue(ws, "name") + " chưa có gì để mang đi.");
        }
        return d;
    }

    private static Map<String, Object> item(Path ws, int i) {
        Map<String, Object> it = new LinkedHashMap<>();
        it.put("dir", "ws" + i);
        it.put("id", Workspaces.idOf(ws));
        Workspaces.Info info = Workspaces.info(ws);
        it.put("name", info == null ? ws.getFileName().toString() : info.name());
        it.put("project", info == null ? "" : info.project());
        for (String k : List.of("account", "project_id", "letter")) {
            String v = Workspaces.metaValue(ws, k);
            if (!v.isBlank()) {
                it.put(k, v);
            }
        }
        return it;
    }

    /** Files of the project folder that belong to these workspaces. The Google Sheet link and its password never go along. */
    private static void extras(Path project, List<WsDoc> docs, Options o, Pack.Entries out) throws IOException {
        Set<String> asked = new LinkedHashSet<>();
        for (WsDoc d : docs) {
            for (Map<String, Object> a : d.apis.values()) {
                for (Object q : Json.list(a, "qa")) {
                    asked.add(Json.str(Prints.map(q), "id", ""));
                }
            }
        }
        byte[] looks = CarriedLooks.of(project, asked);
        if (looks != null) {                                 // a JCrawl before V_16.19 does not open a file with this in it
            out.add(CarriedLooks.FILE, looks);
        }
        byte[] designs = CarriedDesigns.of(project);
        if (designs != null) {                               // nor one before V_16.20 with this
            out.add(CarriedDesigns.FILE, designs);
            CarriedDesigns.went(project, designs);
        }
        if (o.images()) {
            for (String id : asked.stream().map(ProjectStore::safe).distinct().toList()) {
                files(project.resolve(QA_IMAGES).resolve(id), QA_IMAGES + "/" + id + "/", out);
            }
        }
        if (o.settings() != null) {
            out.add(SharedSettings.FILE, o.settings());
        }
        if (!Text.blank(o.childMachine())) {
            if (o.part().excel()) {
                files(project.resolve(EXCEL), EXCEL + "/", out);
            }
            Map<String, Object> cfg = readMap(project.resolve(ProjectStore.CONFIG));
            if (cfg != null) {
                cfg = o.part().config(cfg);
                cfg.remove("sync");
                out.add(ProjectStore.CONFIG, json(cfg));
            }
        }
    }

    private static void files(Path dir, String at, Pack.Entries out) throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        long left = MAX_EXTRA;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, Files::isRegularFile)) {
            for (Path p : ds) {
                String name = at + p.getFileName();
                left -= Files.size(p);
                if (left >= 0 && Pack.safe(name)) {
                    out.add(name, Files.readAllBytes(p));
                }
            }
        }
    }

    // ------------------------------------------------------------------ taking files in
    /** A workspace on this computer that is the child {@code cloneId}, or null. */
    public static Path local(List<Path> workspaces, String cloneId) {
        for (Path w : workspaces) {
            Parent p = Files.isRegularFile(w.resolve(PARENT_FILE)) ? parent(w) : null;
            if (p != null && p.cloneId().equals(cloneId)) {
                return w;
            }
        }
        return null;
    }

    /** Other children of the same parent on this computer that still have work to give back. */
    public static List<Path> older(List<Path> workspaces, String parentId, String cloneId) {
        List<Path> out = new ArrayList<>();
        for (Path w : workspaces) {
            Parent p = Files.isRegularFile(w.resolve(PARENT_FILE)) ? parent(w) : null;
            if (p != null && p.workspaceId().equals(parentId) && !p.cloneId().equals(cloneId) && Workspaces.metaValue(w, REPLACED).isBlank()
                    && !waiting(w, WsDoc.read(w)).nothing()) {
                out.add(w);
            }
        }
        return out;
    }

    /** One workspace of a file as a workspace folder of its own, beside those already there. */
    public static Path unpack(Pack.Opened pack, Map<String, Object> item, Path base) throws IOException {
        Path from = pack.itemDir(item);
        String name = Json.str(item, "name", "Workspace");
        String project = Json.str(item, "project", "");
        project = project.isBlank() ? "Default" : project;
        Path proj = base.resolve(Workspaces.safe(project));
        Path to = proj.resolve(Workspaces.safe(name));
        for (int n = 2; Files.exists(to); n++) {
            to = proj.resolve(Workspaces.safe(name) + " (" + n + ")");
        }
        boolean clone = pack.kind() == Pack.Kind.CLONE;
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("name", name);
        meta.put("project", project);
        meta.put("created", themythofcrawl.model.Clock.stamp());
        meta.put("version", 2);
        meta.put("id", newId());
        for (String k : List.of("account", "project_id", "letter")) {
            if (item.get(k) != null) {
                meta.put(k, item.get(k));
            }
        }
        if (clone) {
            meta.put(CLONE_OF, Json.str(item, "id", ""));
        }
        Files.createDirectories(proj);
        Files.createDirectories(from.resolve("apis"));
        if (clone) {
            ProjectStore.write(from.resolve(PARENT_FILE), json(new Parent(Json.str(item, "clone", ""), Json.str(item, "id", ""), name, project,
                    pack.machine(), pack.at(), List.of()).toMap()));
        }
        Map<String, Numbers.Num> stt = CarriedNumbers.read(pack.dir().resolve(CarriedNumbers.FILE));
        if (clone) {
            ProjectStore.write(from.resolve(PARENT).resolve(NUMBERS + "0.json"), CarriedNumbers.bytes(stt));
            Path looks = pack.dir().resolve(CarriedLooks.FILE);
            ProjectStore.write(from.resolve(PARENT).resolve(LOOKS + "0.json"), CarriedLooks.with(Files.isRegularFile(looks) ? Files.readAllBytes(looks) : null, proj));
            Path designs = pack.dir().resolve(CarriedDesigns.FILE);
            ProjectStore.write(from.resolve(PARENT).resolve(DESIGNS + "0.json"), CarriedDesigns.with(Files.isRegularFile(designs) ? Files.readAllBytes(designs) : null, proj));
        }
        if (pack.kind() != Pack.Kind.RETURN) {
            CarriedNumbers.put(proj, clone ? CarriedNumbers.Way.FROM_PARENT : CarriedNumbers.Way.OTHER, pack.machine(), stt, Map.of());
        }
        ProjectStore.write(from.resolve(FileStorage.META), json(meta));
        SharedSettings set = SharedSettings.read(pack.dir().resolve(SharedSettings.FILE));
        if (set != null) {                                   // with their login tokens they stay in the .jcrawl file
            if (clone) {
                SharedSettings.agreed(from, set);
            }
            if (!Files.exists(proj.resolve(SharedSettings.FILE))) {
                ProjectStore.write(proj.resolve(SharedSettings.FILE), set.withoutTokens().bytes());
            }
        }
        Files.move(from, to);                                // the same disk: all of it or nothing
        projectFiles(pack, proj);
        return to;
    }

    /** Pictures, the Excel file and the project's own file: only what is not there yet. */
    static void projectFiles(Pack.Opened pack, Path project) throws IOException {
        for (String d : List.of(QA_IMAGES, EXCEL)) {
            Path src = pack.dir().resolve(d);
            if (!Files.isDirectory(src)) {
                continue;
            }
            List<Path> all;
            try (java.util.stream.Stream<Path> s = Files.walk(src)) {
                all = s.filter(Files::isRegularFile).toList();
            }
            for (Path p : all) {
                copyNew(p, project.resolve(pack.dir().relativize(p).toString()));
            }
        }
        copyNew(pack.dir().resolve(ProjectStore.CONFIG), project.resolve(ProjectStore.CONFIG));
        Path looks = pack.dir().resolve(CarriedLooks.FILE);
        if (Files.isRegularFile(looks)) {
            CarriedLooks.put(project, Files.readAllBytes(looks));
        }
        Path designs = pack.dir().resolve(CarriedDesigns.FILE);
        if (Files.isRegularFile(designs)) {
            CarriedDesigns.put(project, Files.readAllBytes(designs), pack.kind() != Pack.Kind.WORKSPACE);
        }
    }

    /** V_16.19: what is covered in the pictures of another project on this computer. */
    private static void looks(Path from, Path to) {
        Path a = ProjectStore.projectDirOf(from), b = ProjectStore.projectDirOf(to), came = a.resolve(CarriedLooks.FILE);
        if (Files.isRegularFile(came)) {                     // a file that was brought and only unpacked
            try {
                CarriedLooks.put(b, Files.readAllBytes(came));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        } else if (!a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize()) && Files.isDirectory(a)) {
            byte[] l = CarriedLooks.of(a, null);
            if (l != null) {
                CarriedLooks.put(b, l);
            }
            byte[] designs = CarriedDesigns.of(a);
            if (designs != null) {
                CarriedDesigns.put(b, designs, false);
            }
        }
    }

    private static void copyNew(Path from, Path to) throws IOException {
        if (Files.isRegularFile(from) && !Files.exists(to)) {
            Files.createDirectories(to.getParent());
            Files.copy(from, to);
        }
    }

    // ------------------------------------------------------------------ merging
    /** What a merge did, or would do. */
    public record Outcome(Merge.Result result, FolderChange.Done done, String from) {
    }

    /** This file was already merged. */
    public static final class Already extends IOException {
        private static final long serialVersionUID = 1L;
        public final long at;

        Already(long at) {
            super("File này đã gộp rồi.");
            this.at = at;
        }
    }

    /**
     * The child's file into its parent, compared with what both were when they last were the same work.
     *
     * @throws Already     it was merged before
     * @throws IOException not possible, the message says what to do; nothing was changed
     */
    public static Outcome mergeReturn(Path ws, Pack.Opened pack, Map<String, Object> item, Machine me, LineUp.Settings how) throws IOException {
        Child c = child(ws, Json.str(item, "clone", ""));
        if (c == null) {
            throw new IOException("Bản cha không còn thông tin của bản con này.");
        }
        for (Merged m : c.merged()) {
            if (m.pack().equals(pack.id())) {
                throw new Already(m.at());
            }
        }
        int since = (int) Json.num(item, "since", 0);
        if (since > c.lastReturn()) {
            throw new IOException("Thiếu file trả về lần " + (c.lastReturn() + 1) + (since > c.lastReturn() + 1 ? " đến " + since : "")
                    + " của " + pack.machine() + ". Thêm file đó trước, hoặc ở máy kia bấm \"Trả về bản cha\" và chọn \"Gửi lại tất cả\".");
        }
        Path kids = ws.resolve(CHILDREN);
        Snapshot cha = snapshot(kids.resolve(c.id() + ".cha.json.gz"));
        Snapshot con = snapshot(kids.resolve(c.id() + ".con.json.gz"));
        Path from = pack.itemDir(item);
        Snapshot now = snapshot(from.resolve("nay.json.gz"));
        WsDoc other = WsDoc.read(from);
        other.state = now.state();
        WsDoc main = WsDoc.read(ws);
        long at = System.currentTimeMillis();
        Merge.Result r = Merge.run(main, other, now.prints(), new Merge.Known(cha.prints(), cha.state(), con.prints(), con.state(), c.gids(),
                c.branches(), !c.part().isEmpty()), pack.machine(), pack.machineId(), at, null);
        List<Merged> merged = new ArrayList<>(c.merged());
        merged.add(new Merged(pack.id(), (int) Json.num(item, "no", 0), at, r.newLines(), r.updated.size()));
        Child next = new Child(c.id(), c.workspace(), pack.machine(), c.at(), false, merged, new TreeMap<>(r.gids), new TreeMap<>(r.branches),
                c.part(), c.light());
        lineUp(main, r, how);
        Snapshot after = after(main, r);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put(CHILDREN + "/" + c.id() + ".cha.json.gz", after.bytes());
        files.put(CHILDREN + "/" + c.id() + ".con.json.gz", now.bytes());
        files.put(CHILDREN + "/" + c.id() + ".json", json(next.toMap()));
        projectFiles(pack, ProjectStore.projectDirOf(ws));
        CarriedNumbers.put(ProjectStore.projectDirOf(ws), CarriedNumbers.Way.BACK, pack.machine(), CarriedNumbers.read(pack.dir().resolve(CarriedNumbers.FILE)),
                CarriedNumbers.read(from.resolve(CarriedNumbers.FILE)));
        return new Outcome(r, write(ws, r, after, files, "return", pack.machine(), me), pack.machine());
    }

    /** The other workspace of {@link #mergeOther}. */
    public record Source(Path dir, String name, String machineId) {
    }

    /**
     * Two workspaces with no common past into the first one (P5). With {@code write} false only what would happen is computed.
     *
     * @param choose the user's choice per difference
     */
    public static Outcome mergeOther(Path ws, Source from, java.util.function.Function<Merge.Conflict, Merge.Take> choose, boolean write,
                                     Machine me, LineUp.Settings how) {
        WsDoc main = WsDoc.read(ws);
        WsDoc other = source(from.dir());
        Merge.Result r = Merge.run(main, other, Prints.of(other), null, from.name(), from.machineId(), System.currentTimeMillis(), choose);
        lineUp(main, r, how);
        if (write) {
            looks(from.dir(), ws);
        }
        return new Outcome(r, write ? write(ws, r, after(main, r), Map.of(), "other", from.name(), me) : null, from.name());
    }

    private static WsDoc source(Path dir) {
        WsDoc d = WsDoc.read(dir);
        Path now = dir.resolve("nay.json.gz");               // a return whose parent is not on this computer
        if (d.state.isEmpty() && Files.isRegularFile(now)) {
            d.state = snapshot(now).state();
        }
        return d;
    }

    /**
     * A new child was brought while an older child of the same parent still has work: that work goes into the new one, compared
     * with what the parent wrote down about the older child.
     *
     * @param fresh the new child, just unpacked
     */
    public static Outcome mergeOlder(Path fresh, Path old, Machine me, LineUp.Settings how) {
        Parent p = parent(old);
        Child c = p == null ? null : child(fresh, p.cloneId());
        String name = "bản con cũ";
        if (c == null) {
            Outcome o = mergeOther(fresh, new Source(old, name, me.id()), null, true, me, how);
            Workspaces.setMeta(old, REPLACED, fresh.getFileName().toString());
            return o;
        }
        Path kids = fresh.resolve(CHILDREN);
        Snapshot cha = snapshot(kids.resolve(c.id() + ".cha.json.gz"));
        Snapshot con = snapshot(kids.resolve(c.id() + ".con.json.gz"));
        WsDoc main = WsDoc.read(fresh);
        WsDoc other = WsDoc.read(old);
        Merge.Result r = Merge.run(main, other, Prints.of(other), new Merge.Known(cha.prints(), cha.state(), con.prints(), con.state(),
                c.gids(), c.branches(), !c.part().isEmpty()), name, me.id(), System.currentTimeMillis(), null);
        lineUp(main, r, how);
        looks(old, fresh);
        Outcome o = new Outcome(r, write(fresh, r, after(main, r), Map.of(), "older", name, me), name);
        Workspaces.setMeta(old, REPLACED, fresh.getFileName().toString());
        return o;
    }

    /** The lines put together as the workspace does it when it is open, so that it is part of the merge and taken back with it. */
    private static void lineUp(WsDoc main, Merge.Result r, LineUp.Settings how) {
        if (how == null || Json.num(r.state, "api_identity", 1) < 2) {
            return;
        }
        Map<Integer, Map<String, Object>> docs = new TreeMap<>(main.apis);
        docs.keySet().removeAll(r.delete);
        r.write.forEach((g, a) -> docs.put(g, a.doc()));
        LineUp up = LineUp.run(docs, r.state, (g, n) -> {
            Merge.Api a = r.write.get(g);
            Merge.Src s = a == null ? null : a.files().get(n);
            return a == null ? main.messages.read(g, n) : s == null ? null : s.bytes();
        }, main.numbers.isEmpty() ? 0 : main.numbers.last(), how);
        up.changed().forEach((g, doc) -> {
            Merge.Api was = r.write.get(g);
            Map<String, Merge.Src> files = new LinkedHashMap<>();
            for (String n : GroupCodec.fileNames(doc)) {
                byte[] b = up.written(g, n);
                files.put(n, b != null ? () -> b : was != null && was.files().containsKey(n) ? was.files().get(n) : () -> main.messages.read(g, n));
            }
            r.write.put(g, new Merge.Api(doc, files));
        });
        Map<String, Object> state = new LinkedHashMap<>(up.state());
        state.put("save", r.state.get("save"));
        r.state = state;
        r.inside.clear();
        r.added.stream().filter(a -> Json.num(r.write.get(a.gid()).doc(), "folded_into", 0) != 0).forEach(a -> r.inside.add(a.gid()));
    }

    /** What the workspace is once the result is written. */
    static Snapshot after(WsDoc main, Merge.Result r) {
        WsDoc d = new WsDoc((gid, name) -> {
            Merge.Src s = r.write.get(gid).files().get(name);
            return s == null ? null : s.bytes();
        });
        r.write.forEach((g, a) -> d.apis.put(g, a.doc()));
        Map<Integer, Map<String, Object>> p = new TreeMap<>(r.prints);
        r.delete.forEach(p::remove);
        p.putAll(Prints.of(d));
        return new Snapshot(p, r.state);
    }

    private static FolderChange.Done write(Path ws, Merge.Result r, Snapshot after, Map<String, byte[]> files, String kind, String from,
                                           Machine me) {
        FolderChange.Content c = new FolderChange.Content();
        r.write.forEach((g, a) -> c.apis.put(g, folder(a)));
        c.delete.addAll(r.delete);
        c.state = Json.write(r.state);
        c.files.putAll(files);
        c.aside.put(AFTER, after.bytes());
        c.info.put("kind", kind);
        c.info.put("from", from);
        c.info.put("at", System.currentTimeMillis());
        c.info.put("added", (long) r.newLines());
        c.info.put("updated", (long) r.updated.size());
        c.info.put("deleted", (long) r.delete.size());
        return FolderChange.apply(ws, c, me.id());
    }

    private static final String AFTER = "sau.json.gz";

    private static Map<String, java.util.function.Supplier<byte[]>> folder(Merge.Api a) {
        Map<String, java.util.function.Supplier<byte[]>> m = new LinkedHashMap<>();
        a.files().forEach((n, s) -> m.put(n, s::bytes));
        m.put("meta.json", () -> Json.write(a.doc()).getBytes(StandardCharsets.UTF_8));
        return m;
    }

    // ------------------------------------------------------------------ Hoàn tác
    /** The merge that "Hoàn tác" would take back: the last one. Null = none. */
    public static FolderChange.Done last(Path ws) {
        List<FolderChange.Done> l = FolderChange.done(ws);
        return l.isEmpty() ? null : l.get(0);
    }

    /** @param kept APIs the merge brought or changed that were worked on since: they stay as they are now */
    public record Undone(int back, List<Integer> kept) {
    }

    /**
     * Takes the last merge back. Work done since stays: an API that was changed after the merge is not touched, new ones stay.
     */
    public static Undone undo(Path ws, Machine me) {
        FolderChange.Done d = last(ws);
        if (d == null) {
            return null;
        }
        Snapshot after = snapshot(d.dir().resolve(AFTER));
        WsDoc main = WsDoc.read(ws);
        WsDoc before = WsDoc.read(d.old());
        Map<Integer, Map<String, Object>> then = new TreeMap<>(after.prints());
        d.numbers("added").forEach(then::remove);
        then.putAll(Prints.of(before));
        Map<Integer, Map<String, Object>> now = Prints.of(main);
        Merge.Known k = new Merge.Known(after.prints(), after.state(), after.prints(), after.state(), same(after.prints().keySet()),
                same(Renames.names(after.state()).keySet()));
        Merge.Result r = Merge.run(main, before, then, k, "Hoàn tác", null, System.currentTimeMillis(), q -> Merge.Take.MAIN);
        List<Integer> kept = new ArrayList<>();
        List<Integer> asWas = new ArrayList<>();             // not touched since: exactly as they were
        for (int g : d.numbers("write")) {
            if (now.containsKey(g) && before.apis.containsKey(g) && Prints.sameWork(now.get(g), after.prints().get(g))) {
                asWas.add(g);
            } else if (now.containsKey(g) && !r.delete.contains(g)) {
                kept.add(g);
            }
        }
        for (int g : d.numbers("added")) {
            if (now.containsKey(g) && !r.delete.contains(g)) {
                kept.add(g);
            }
        }
        for (int g : d.numbers("delete")) {
            if (!now.containsKey(g) && before.apis.containsKey(g) && Integer.valueOf(g).equals(r.gids.get(g))) {
                asWas.add(g);
            }
        }
        boolean nothingSince = kept.isEmpty() && States.same(main.state, after.state());
        if (nothingSince) {
            Map<String, Object> s = new LinkedHashMap<>(before.state);
            for (String n : List.of("save", "next_gid")) {   // a number is never given twice
                s.put(n, Math.max(Json.num(main.state, n, 1), Json.num(s, n, 1)) + (n.equals("save") ? 1 : 0));
            }
            r.state = s;
            Set<Integer> those = new TreeSet<>(asWas);
            r.write.keySet().removeIf(g -> !those.contains(g));
        }
        for (int g : asWas) {
            Map<String, Object> doc = new LinkedHashMap<>(before.apis.get(g));
            if (main.apis.containsKey(g)) {                  // called again since: that stays known
                Map<String, Object> did = Json.obj(after.prints().get(g), Prints.CALLS);
                Map<String, Object> calls = Prints.same(Json.obj(now.get(g), Prints.CALLS), did) ? null
                        : MergeApis.calls(doc, null, main.apis.get(g), null, Map.of(), did);
                doc.putAll(calls == null ? Map.of() : calls);
            }
            Merge.Api merged = r.write.get(g);
            if (!nothingSince) {
                if (merged == null) {
                    continue;
                }
                doc.put("branch", merged.doc().get("branch"));
                doc.put("branch_id", merged.doc().get("branch_id"));
            }
            Map<String, Merge.Src> files = new LinkedHashMap<>();
            for (String n : GroupCodec.fileNames(doc)) {
                files.put(n, () -> before.messages.read(g, n));
            }
            r.write.put(g, new Merge.Api(doc, files));
        }
        int back = r.delete.size() + asWas.size();
        FolderChange.Content c = new FolderChange.Content();
        r.write.forEach((g, a) -> c.apis.put(g, folder(a)));
        c.delete.addAll(r.delete);
        c.state = Json.write(r.state);
        for (Object f : Json.list(d.journal(), "files")) {
            Path was = d.old().resolve("file").resolve(String.valueOf(f));
            try {
                c.files.put(String.valueOf(f), Files.isRegularFile(was) ? Files.readAllBytes(was) : null);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        c.info.put("kind", FolderChange.UNDO);
        FolderChange.forget(FolderChange.apply(ws, c, me.id()));
        FolderChange.forget(d);
        return new Undone(back, kept);
    }
}
