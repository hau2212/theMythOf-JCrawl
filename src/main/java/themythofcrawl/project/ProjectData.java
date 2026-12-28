package themythofcrawl.project;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import themythofcrawl.app.Engine;
import themythofcrawl.carry.Clones;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.export.Labels;
import themythofcrawl.model.Blob;
import themythofcrawl.model.QaItem;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/**
 * V_11.4: the project list ("danh sách chuẩn") x accounts, built from the account workspaces on this machine plus the
 * team's records (other people's accounts), with manual marks on top. Every view, sheet and report reads this.
 * <ul>
 * <li>Rows: the standard Excel file, and / or the APIs account A crawled; APIs other accounts found beyond that are
 * "Chỉ B có" until the PIC approves them.</li>
 * <li>Cells: Done / Denied / Error from the account's own request, Missing when never called, Doing while being
 * tested, OOS / anything else when someone set it by hand (hand-set always wins).</li>
 * </ul>
 */
public final class ProjectData {

    public enum Source {
        STANDARD("File chuẩn"),
        CRAWL("Từ crawl A"),
        ADDED("Đã thêm vào danh sách"),
        OUTSIDE("Ngoài danh sách"),
        ONLY("Chỉ một số tài khoản có");

        public final String label;

        Source(String label) {
            this.label = label;
        }

        public boolean inList() {
            return this == STANDARD || this == CRAWL || this == ADDED;
        }
    }

    /** One API seen in an account workspace on this machine. */
    public record ApiFact(int gid, String method, String path, String host, String branch, Integer http, Integer targetRow,
                          String key, List<QaItem> qa, long createdMs, List<String> tags, List<String> bugs, List<Map<String, Object>> roles,
                          boolean hidden) {
        public ApiFact(int gid, String method, String path, String host, String branch, Integer http, Integer targetRow, String key,
                       List<QaItem> qa, long createdMs) {
            this(gid, method, path, host, branch, http, targetRow, key, qa, createdMs, List.of(), List.of(), List.of(), false);
        }
    }

    /** "Dữ liệu người khác · Cao · Đã xác nhận (role B)". */
    static String bugLabel(Map<String, Object> m) {
        themythofcrawl.model.BugMark b = themythofcrawl.model.BugMark.fromMap(m);
        return b.type().label + " · " + b.severity().label + " · " + b.status().label + (b.role().isEmpty() ? "" : " (" + b.role() + ")");
    }

    /**
     * V_16.17: which row of the list in use an API stands for. An account keeps the row of the list it was matched with; when that is another
     * list, an older one or none, its row number means nothing here and the API is matched anew.
     */
    private static final class RowOf {
        private static final Map<TargetList, Map<String, Integer>> KNOWN = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

        private final TargetList list;
        private final boolean same;
        private final Map<Integer, TargetEntry> now = new HashMap<>();
        private final Map<Integer, TargetEntry> own = new HashMap<>();
        private final Map<String, Integer> known;

        RowOf(TargetList list, LocalAccount l) {
            this.list = list;
            same = l.targets() == list;
            list.entries().forEach(e -> now.put(e.rowNo(), e));
            if (!same && l.targets() != null) {
                l.targets().entries().forEach(e -> own.put(e.rowNo(), e));
            }
            known = KNOWN.computeIfAbsent(list, k -> new java.util.concurrent.ConcurrentHashMap<>());
        }

        Integer row(ApiFact a) {
            if (a.targetRow() != null) {
                TargetEntry e = now.get(a.targetRow()), o = own.get(a.targetRow());
                if (same) {
                    return e == null ? null : a.targetRow();
                }
                if (e != null && o != null && o.path().equals(e.path()) && o.methods().equals(e.methods())) {
                    return a.targetRow();
                }
            } else if (same) {
                return null;
            }
            int r = known.computeIfAbsent(a.method() + " " + Text.nz(a.host()) + " " + a.path(), k -> {
                TargetEntry e = list.match(a.method(), a.path(), false, a.host(), true, TargetList.QueryMode.IGNORE);
                return e == null ? -1 : e.rowNo();
            });
            return r < 0 ? null : r;
        }
    }

    /** An account workspace on this machine. */
    public record LocalAccount(String letter, String name, Path dir, FileStorage storage, List<ApiFact> apis, TargetList targets) {
        public byte[] image(int gid, String name) {
            try {
                Blob b = storage.blob(gid, name);
                return b == null ? null : b.bytes();
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    public interface Images {
        byte[] image(String name);
    }

    /** What the calls say about a cell somebody set by hand. */
    public record Found(AccStatus status, String by, long at) {
    }

    public static final class Cell {
        public AccStatus status = AccStatus.MISSING;
        /** V_16.17: before it was set by hand, null = it was not. */
        public Found found;
        public Integer http;
        public int apis;
        public boolean manual;
        public String manualVia = "";
        public String note = "";
        public String by = "";
        public long at;
        public boolean info;
        public boolean qaOpen;
        public String doingBy = "";
        public boolean conflict;
        public final List<Integer> gids = new ArrayList<>();
        public final Map<String, AccStatus> byMember = new LinkedHashMap<>();
        public final java.util.Set<String> tags = new java.util.LinkedHashSet<>();
        public final java.util.Set<String> bugs = new java.util.LinkedHashSet<>();
        /** HTTP of each member's best result on this cell. */
        public final Map<String, Integer> httpBy = new LinkedHashMap<>();
        /** Role replay summary: role name -> HTTP status (V_11.5). */
        public final Map<String, Long> roles = new java.util.TreeMap<>();

        private void back() {
            status = found.status;
            by = found.by;
            at = found.at;
            found = null;
            manual = false;
            manualVia = "";
        }

        /**
         * V_11.5: the column is the web account, the parentheses name the people: "Done (an)", "Done (ha, an)",
         * "Denied (an) 403", "Done (ha) · Xung đột: Denied (an) 403", "Doing (an)", "OOS (ha, đặt tay)",
         * "Done (khách hàng)", "Missing". Always starts with the status word (Excel COUNTIFS count it).
         */
        public String text(String letter) {
            return text(Labels.VI, false);
        }

        /** @param plain only the result, without who found it and what is still open about it */
        public String text(Labels l, boolean plain) {
            if (plain) {
                return status.word + (http != null && !manual && (status == AccStatus.DENIED || status == AccStatus.ERROR) ? " " + http : "");
            }
            StringBuilder sb = new StringBuilder();
            if (manual) {
                String via = manualVia == null ? "" : manualVia;
                String who = via.startsWith("Khách hàng") ? l.t("cell.client")
                        : (by.isEmpty() ? "" : by + ", ") + l.t(via.equals("Google Sheet") ? "cell.sheet" : "cell.hand");
                sb.append(status.word).append(" (").append(who).append(')');
            } else if (status == AccStatus.MISSING) {
                sb.append(status.word);
            } else if (status == AccStatus.DOING && !doingBy.isEmpty() && byMember.isEmpty()) {
                sb.append(status.word).append(" (").append(doingBy).append(')');
            } else {
                List<String> same = new ArrayList<>();
                byMember.forEach((m, st) -> {
                    if (st == status) {
                        same.add(m);
                    }
                });
                if (same.isEmpty() && !by.isEmpty()) {
                    same.add(by);
                }
                sb.append(status.word);
                if (!same.isEmpty()) {
                    sb.append(" (").append(String.join(", ", same)).append(')');
                }
                if (http != null && status != AccStatus.DONE && status != AccStatus.DOING) {
                    sb.append(' ').append(http);
                }
                if (conflict) {
                    List<String> other = new ArrayList<>();
                    byMember.forEach((m, st) -> {
                        if (st != status && st != AccStatus.DOING) {
                            Integer h = httpBy.get(m);
                            other.add(st.word + " (" + m + ")" + (h != null && st != AccStatus.DONE ? " " + h : ""));
                        }
                    });
                    if (!other.isEmpty()) {
                        sb.append(" · ").append(l.t("cell.conflict")).append(": ").append(String.join(" · ", other));
                    }
                }
                if (!doingBy.isEmpty()) {
                    sb.append(" · ").append(l.t("cell.doing")).append(": ").append(doingBy);
                }
            }
            if (info) {
                sb.append(" · ").append(l.t("cell.info"));
            }
            if (qaOpen) {
                sb.append(" · ").append(l.t("cell.qa"));
            }
            return sb.toString();
        }
    }

    public static final class Row {
        public final String id;
        /** V_16.16: "GET /api/users/{id}", what the number belongs to. */
        public String key = "";
        /** What everybody sees: the number of the Excel list, else {@link #found}, "+n" for what is not in the list. */
        public String stt = "";
        /** V_16.16 (D): its place in the order the APIs of the project were found, given once; 0 = not found yet. */
        public int found;
        /** When it was found first, see {@link Numbers#when}. */
        public long foundAt = Long.MAX_VALUE;
        /** Another API has this number too, and both were typed by hand. */
        public boolean sttTwice;
        public String method = "";
        public String path = "";
        public String host = "";
        /** V_16.17: every host the call was seen on. More than one is left for a row of the Excel list and for one site at two addresses. */
        public final Set<String> hosts = new java.util.TreeSet<>();
        public String branch = "";
        public Source source;
        public boolean excluded;
        public String note = "";
        /** V_16.17: what it does, typed by the user, and the person it was given to. */
        public String name = "";
        public String who = "";
        public long firstSeen = Long.MAX_VALUE;
        public final Map<String, Cell> cells = new LinkedHashMap<>();
        public final List<QaRef> qa = new ArrayList<>();
        public String bac = "";
        /** V_16.17: the accounts that reach what a higher one is blocked from. */
        public final Set<String> look = new java.util.TreeSet<>();
        /** V_16.17: every branch it was found on, the first found first. */
        public final Set<String> places = new LinkedHashSet<>();

        Row(String id, Source source) {
            this.id = id;
            this.source = source;
        }

        /** V_11.7: a line that exists only on the tracking server (shown dimmed on the tree, id "srv:..."). */
        public static Row serverOnly(String serverId, String method, String path, String host, String branch, String note) {
            Row r = new Row("srv:" + serverId, Source.OUTSIDE);
            r.method = method;
            r.path = path;
            r.host = host;
            r.branch = branch;
            r.note = note;
            return r;
        }

        public boolean fromServer() {
            return id.startsWith("srv:");
        }

        public Cell cell(String letter) {
            return cells.computeIfAbsent(letter, k -> new Cell());
        }

        public int reached() {
            int n = 0;
            for (Cell c : cells.values()) {
                n += c.status == AccStatus.DONE ? 1 : 0;
            }
            return n;
        }

        public String onlyLetters() {
            List<String> l = new ArrayList<>();
            cells.forEach((k, c) -> {
                if (c.apis > 0 || c.status == AccStatus.DONE) {
                    l.add(k);
                }
            });
            return String.join(", ", l);
        }

        public String sourceLabel() {
            return sourceLabel(Labels.VI);
        }

        public String sourceLabel(Labels l) {
            return source == Source.ONLY ? l.t("row.only", onlyLetters()) : l.of(source);
        }

        public String tester() {
            Cell best = null;
            for (Cell c : cells.values()) {
                if (!c.by.isEmpty() && (best == null || c.at > best.at)) {
                    best = c;
                }
            }
            return best == null ? "" : best.by;
        }

        public long testedAt() {
            long t = 0;
            for (Cell c : cells.values()) {
                t = Math.max(t, c.at);
            }
            return t;
        }
    }

    /** A Q&A / Info item on a row, with where its images come from. */
    public record QaRef(String rowId, String letter, String member, QaItem item, Images images, boolean local, int gid, String raw) {
    }

    private final ProjectConfig cfg;
    private final List<ProjectConfig.Account> accounts;
    private final List<Row> rows;
    private final Map<String, Row> byId;
    private final List<LocalAccount> locals;
    private final List<SyncRecord> conflicts;

    private ProjectData(ProjectConfig cfg, List<ProjectConfig.Account> accounts, List<Row> rows, List<LocalAccount> locals,
                        List<SyncRecord> conflicts) {
        this.cfg = cfg;
        this.accounts = accounts;
        this.rows = rows;
        this.locals = locals;
        this.conflicts = conflicts;
        this.byId = new LinkedHashMap<>();
        for (Row r : rows) {
            byId.put(r.id, r);
        }
    }

    private java.util.function.Supplier<Map<String, PictureLook>> looks = Map::of;

    /** V_16.19: how a picture goes to the client, null = as it is. */
    public PictureLook look(String question, String picture) {
        return looks.get().get(PictureLook.key(question, picture));
    }

    public Map<String, PictureLook> looks() {
        return looks.get();
    }

    /** What is covered while a file is being looked through counts for it at once, though its rows were read before. */
    public ProjectData looks(java.util.function.Supplier<Map<String, PictureLook>> now) {
        looks = now;
        return this;
    }

    public ProjectConfig config() {
        return cfg;
    }

    public List<ProjectConfig.Account> accounts() {
        return accounts;
    }

    public List<String> letters() {
        return accounts.stream().map(ProjectConfig.Account::letter).toList();
    }

    public List<Row> rows() {
        return rows;
    }

    public Row row(String id) {
        return byId.get(id);
    }

    public List<LocalAccount> locals() {
        return locals;
    }

    /** What this machine's own account workspaces found, per row and letter (what gets pushed to the team). */
    public record LocalCell(String rowId, String letter, AccStatus status, Integer http, int apis, String method, String path,
                            String host, String branch, long at, java.util.Set<String> tags, java.util.Set<String> bugs,
                            Map<String, Long> roles) {
    }

    private final List<LocalCell> localCells = new ArrayList<>();
    private Numbers.Given numbers = new Numbers.Given(Map.of(), List.of(), Set.of(), 1, 1, Map.of());
    private boolean hasList;
    private TargetList list;
    private Map<String, String> inList = Map.of();

    /** The numbers of the rows, and those that still have to be stored. */
    public Numbers.Given numbers() {
        return numbers;
    }

    /** The standard list the rows are of, null = there is none. */
    public TargetList list() {
        return list;
    }

    /** There is a standard Excel list: its rows show the number of the file. */
    public boolean hasList() {
        return hasList;
    }

    public List<LocalCell> localCells() {
        return localCells;
    }

    public List<SyncRecord> conflicts() {
        return conflicts;
    }

    /** Rows of the project list (not excluded), in order. */
    public List<Row> listRows() {
        return rows.stream().filter(r -> !r.excluded && r.source.inList()).toList();
    }

    /** Every row not excluded (list + outside + only). */
    public List<Row> visibleRows() {
        return rows.stream().filter(r -> !r.excluded).toList();
    }

    /** V_16.18: the questions as the file has them, by row; null = as they are. */
    private Map<String, List<QaRef>> told;
    private List<QaRef> toldAll;
    /** A question keeps its number when another one is left out. */
    Map<String, Integer> numbersKept;

    /** The questions of a row, see {@link #shown}. */
    public List<QaRef> qaOf(Row r) {
        return told == null ? r.qa : told.getOrDefault(r.id, List.of());
    }

    /**
     * V_16.18: the project as one file shows it: some APIs and questions left out ({@code dropped}: their codes), the words of others changed.
     * A question stays when only its API is left out, and still knows which API it is about. Nothing of the project itself is changed.
     */
    public ProjectData shown(Set<String> dropped, java.util.function.UnaryOperator<QaItem> as) {
        ProjectData d = new ProjectData(cfg, accounts, rows.stream().filter(r -> !dropped.contains(r.id)).toList(), locals, conflicts);
        byId.forEach(d.byId::putIfAbsent);
        d.localCells.addAll(localCells);
        d.numbers = numbers;
        d.hasList = hasList;
        d.looks = looks;
        d.list = list;
        d.inList = inList;
        d.numbersKept = Questions.numbers(this);
        d.told = new LinkedHashMap<>();
        d.toldAll = new ArrayList<>();
        for (QaRef q : allQa()) {
            if (!dropped.contains(q.item().id())) {
                QaRef n = new QaRef(q.rowId(), q.letter(), q.member(), as.apply(q.item()), q.images(), q.local(), q.gid(), q.raw());
                d.toldAll.add(n);
                d.told.computeIfAbsent(q.rowId(), k -> new ArrayList<>()).add(n);
            }
        }
        return d;
    }

    /** "Cần xem: B gọi được, A bị chặn", "" = nothing odd. */
    public String bac(Row r, Labels l) {
        return bac(r, accounts, l, new HashSet<>());
    }

    /** @param look gets the accounts that reach what a higher one is blocked from */
    private static String bac(Row r, List<ProjectConfig.Account> accounts, Labels l, Set<String> look) {
        List<String> notes = new ArrayList<>();
        for (int i = 0; i < accounts.size(); i++) {
            Cell hi = r.cells.get(accounts.get(i).letter());
            for (int j = i + 1; hi != null && hi.status == AccStatus.DENIED && j < accounts.size(); j++) {
                Cell lo = r.cells.get(accounts.get(j).letter());
                if (lo != null && lo.status == AccStatus.DONE) {
                    notes.add(l.t("bac.one", accounts.get(j).letter(), accounts.get(i).letter()));
                    look.add(accounts.get(j).letter());
                }
            }
        }
        return notes.isEmpty() ? "" : l.t("bac.check", String.join("; ", notes));
    }

    public List<QaRef> allQa() {
        if (toldAll != null) {
            return toldAll;
        }
        List<QaRef> out = new ArrayList<>();
        for (Row r : rows) {
            out.addAll(r.qa);
        }
        out.sort(Comparator.comparingLong(q -> q.item().atMs()));
        return out;
    }

    // ------------------------------------------------------------------ local accounts from disk
    /** Account workspaces on this machine: the family of {@code anyWorkspace} (A = root unless the meta says otherwise). */
    public static List<LocalAccount> loadLocal(Path anyWorkspace) {
        List<LocalAccount> out = new ArrayList<>();
        List<Workspaces.Info> fam = new ArrayList<>(Workspaces.family(anyWorkspace));
        // V_11.7: every workspace of the project folder counts, also one created empty (no parent link)
        java.util.Set<Path> seen = new java.util.HashSet<>();
        for (Workspaces.Info i : fam) {
            seen.add(i.dir().toAbsolutePath().normalize());
        }
        Path pd = anyWorkspace == null ? null : anyWorkspace.toAbsolutePath().normalize().getParent();
        for (Workspaces.Info i : Workspaces.inProject(pd)) {
            if (seen.add(i.dir().toAbsolutePath().normalize())) {
                fam.add(i);
            }
        }
        // V_16.13: a copy made because the workspace could not be saved is not one more web account
        fam.removeIf(i -> !Workspaces.metaValue(i.dir(), Workspaces.COPY_OF).isEmpty()
                && !i.dir().toAbsolutePath().normalize().equals(anyWorkspace.toAbsolutePath().normalize()));
        // V_16.13 (P3): nor is a child that stands beside its parent, or beside a newer child of the same parent
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Workspaces.Info i : fam) {
            ids.add(Workspaces.metaValue(i.dir(), "id"));
        }
        ids.remove("");
        String mine = Workspaces.metaValue(anyWorkspace, Clones.CLONE_OF);   // a child is open: its parent beside it is the one left out
        fam.removeIf(i -> !mine.isEmpty() && mine.equals(Workspaces.metaValue(i.dir(), "id")));
        fam.removeIf(i -> (ids.contains(Workspaces.metaValue(i.dir(), Clones.CLONE_OF)) || !Workspaces.metaValue(i.dir(), Clones.REPLACED).isEmpty())
                && !i.dir().toAbsolutePath().normalize().equals(anyWorkspace.toAbsolutePath().normalize()));
        Set<String> used = new LinkedHashSet<>();
        for (Workspaces.Info i : fam) {
            String l = Workspaces.metaValue(i.dir(), "letter").trim().toUpperCase(Locale.ROOT);
            if (!l.isEmpty()) {
                used.add(l);
            }
        }
        char next = 'A';
        for (Workspaces.Info i : fam) {
            String letter = Workspaces.metaValue(i.dir(), "letter").trim().toUpperCase(Locale.ROOT);
            if (letter.isEmpty()) {
                while (used.contains(String.valueOf(next)) && next < 'Z') {
                    next++;
                }
                letter = String.valueOf(next);
                used.add(letter);
            }
            out.add(loadAccount(i, letter));
        }
        forgetFolders(System.currentTimeMillis() - FORGET_MS);
        return out;
    }

    public static LocalAccount loadAccount(Workspaces.Info i, String letter) {
        FileStorage st = new FileStorage(i.dir(), i.name());
        TargetList tl = null;
        try {
            String state = st.loadState();
            if (state != null && !state.isBlank()) {
                Object t = Json.parseObject(state).get("targets");
                tl = t instanceof String ts && !ts.isBlank() ? TargetList.parsed(ts) : null;
            }
        } catch (RuntimeException ignored) {
            tl = null;
        }
        List<ApiFact> apis = new ArrayList<>();
        java.nio.file.Path apiRoot = i.dir().resolve("apis");
        Folder was = READ.get(apiRoot);
        Map<java.nio.file.Path, Cached> files = new java.util.HashMap<>();
        if (java.nio.file.Files.isDirectory(apiRoot)) {
            try (java.nio.file.DirectoryStream<java.nio.file.Path> ds = java.nio.file.Files.newDirectoryStream(apiRoot)) {
                for (java.nio.file.Path d : ds) {
                    java.nio.file.Path meta = d.resolve("meta.json");
                    Cached c = was == null ? null : was.files.get(meta);
                    try {
                        if (!java.nio.file.Files.isRegularFile(meta)) {
                            continue;
                        }
                        long mt = java.nio.file.Files.getLastModifiedTime(meta).toMillis();
                        long sz = java.nio.file.Files.size(meta);
                        if (c == null || c.mtime != mt || c.size != sz) {
                            c = new Cached(mt, sz, parse(java.nio.file.Files.readString(meta, java.nio.charset.StandardCharsets.UTF_8)));
                        }
                        files.put(meta, c);
                        if (c.fact != null) {
                            apis.add(c.fact);
                        }
                    } catch (java.io.IOException | RuntimeException ignored) {
                        // a file being written: next cycle
                    }
                }
            } catch (java.io.IOException ignored) {
                // no API yet
            }
        }
        READ.put(apiRoot, new Folder(files, System.currentTimeMillis()));
        apis.sort(Comparator.comparingInt(ApiFact::gid));
        String name = Text.blank(i.account()) ? i.name() : i.account();
        return new LocalAccount(letter, name, i.dir(), st, apis, tl);
    }

    /** Parsed API files by path + time + size: each cycle only re-reads what changed. */
    private record Cached(long mtime, long size, ApiFact fact) {
    }

    /** What one workspace held when it was last read. V_16.22: the APIs it no longer has are not kept, nor are workspaces of another project. */
    private record Folder(Map<java.nio.file.Path, Cached> files, long at) {
    }

    private static final long FORGET_MS = 10 * 60_000L;
    private static final Map<java.nio.file.Path, Folder> READ = new java.util.concurrent.ConcurrentHashMap<>();

    static void forgetFolders(long before) {
        READ.values().removeIf(f -> f.at < before);
    }

    /** API files known of this workspace, -1 = nothing is kept of it. */
    static int remembered(Path workspace) {
        Folder f = READ.get(workspace.resolve("apis"));
        return f == null ? -1 : f.files.size();
    }

    static ApiFact parse(String doc) {
        Map<String, Object> g;
        try {
            g = Json.parseObject(doc);
        } catch (RuntimeException e) {
            return null;
        }
        String method = Json.str(g, "method", "GET");
        String path = Json.str(g, "path", "/");
        String bk = Json.str(g, "book_key", null);
        String keyPath = bk != null && bk.lastIndexOf('|') >= 0 ? bk.substring(bk.lastIndexOf('|') + 1) : path;
        Object row = g.get("target_row");
        Object os = g.get("orig_status");
        List<QaItem> qa = new ArrayList<>();
        for (Object o : Json.list(g, "qa")) {
            if (o instanceof Map<?, ?> qm) {
                @SuppressWarnings("unchecked")
                Map<String, Object> mm = (Map<String, Object>) qm;
                qa.add(QaItem.fromMap(mm));
            }
        }
        List<String> tags = new ArrayList<>();
        for (Object o : Json.list(g, "tags")) {
            tags.add(String.valueOf(o));
        }
        List<String> bugs = new ArrayList<>();
        for (Object o : Json.list(g, "bugs")) {
            if (o instanceof Map<?, ?> bm) {
                @SuppressWarnings("unchecked")
                Map<String, Object> b = (Map<String, Object>) bm;
                themythofcrawl.model.BugMark mark = themythofcrawl.model.BugMark.fromMap(b);
                if (mark.status().open()) {
                    bugs.add(bugLabel(b));
                }
            }
        }
        List<Map<String, Object>> roles = new ArrayList<>();
        for (Object o : Json.list(g, "results")) {
            if (o instanceof Map<?, ?> rm) {
                @SuppressWarnings("unchecked")
                Map<String, Object> r = (Map<String, Object>) rm;
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("role", Json.str(r, "name", ""));
                x.put("status", Json.num(r, "status", 0));
                x.put("length", Json.num(r, "length", 0));
                x.put("state", Json.str(r, "state", ""));
                roles.add(x);
            }
        }
        long port = Json.num(g, "port", 0);
        String at = Json.str(g, "host", "") + (port <= 0 || port == (Json.bool(g, "secure", true) ? 443 : 80) ? "" : ":" + port);
        return new ApiFact((int) Json.num(g, "gid", 0), method, path, at, Json.str(g, "branch", ""),
                os instanceof Number n ? n.intValue() : null, row instanceof Number n ? n.intValue() : null,
                Engine.endpointKey(method, keyPath), qa, Json.num(g, "created_ms", 0), tags, bugs, roles, Json.bool(g, "hidden", false));
    }

    // ------------------------------------------------------------------ build
    /** @param letter the column it shows in (after merges); {@code raw} the workspace's own letter (what is sent) */
    private record Obs(String letter, String member, Integer http, AccStatus status, int gid, long at, String method, String path,
                       String host, String branch, boolean remote, List<String> tags, List<String> bugs, Map<String, Long> roles,
                       String raw) {
    }

    static Map<String, Long> roleSummary(List<Map<String, Object>> results) {
        Map<String, Long> out = new java.util.TreeMap<>();
        for (Map<String, Object> r : results) {
            long st = Json.num(r, "status", 0);
            String name = Json.str(r, "role", "");
            if (!name.isEmpty() && st > 0) {
                out.put(name, st);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Long> longs(Object o) {
        Map<String, Long> out = new java.util.TreeMap<>();
        if (o instanceof Map<?, ?> m) {
            m.forEach((k, v) -> {
                if (v instanceof Number n) {
                    out.put(String.valueOf(k), n.longValue());
                }
            });
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            for (Object x : l) {
                out.add(String.valueOf(x));
            }
        }
        return out;
    }

    public static String keyRowId(String key) {
        return "K:" + key;
    }

    public static String stdRowId(int rowNo) {
        return "R" + rowNo;
    }

    // ------------------------------------------------------------------ one call on two hosts (V_16.17)
    private static final String AT = " @";

    /** "K:GET /cart @b.example" is the line of one host: "K:GET /cart" without it. */
    static String withoutHost(String rowId) {
        int i = rowId.startsWith("K:") ? rowId.lastIndexOf(AT) : -1;
        return i < 0 ? rowId : rowId.substring(0, i);
    }

    private static String hostOf(String rowId) {
        String all = withoutHost(rowId);
        return all.length() == rowId.length() ? "" : rowId.substring(all.length() + AT.length());
    }

    /**
     * One account called "GET /cart" on two hosts: those are two APIs, and in one line the second one would never be seen. Two accounts that
     * each know one host are one API: they are compared with each other, and a site can have an address for each of them.
     */
    private static Map<String, List<Obs>> byHost(Map<String, List<Obs>> obs) {
        Map<String, List<Obs>> out = new LinkedHashMap<>();
        obs.forEach((id, l) -> {
            Map<String, Set<String>> hosts = new LinkedHashMap<>();
            if (id.startsWith("K:")) {
                for (Obs o : l) {
                    if (!Text.blank(o.host())) {
                        hosts.computeIfAbsent(o.raw() + "|" + o.member(), k -> new java.util.TreeSet<>()).add(o.host().toLowerCase(Locale.ROOT));
                    }
                }
            }
            if (hosts.values().stream().noneMatch(h -> h.size() > 1)) {
                out.put(id, l);
                return;
            }
            String first = l.stream().filter(o -> !Text.blank(o.host())).min(Comparator.comparingLong((Obs o) -> Numbers.when(o.at(), o.gid()))
                    .thenComparing(Obs::host)).orElseThrow().host();
            for (Obs o : l) {
                String h = (Text.blank(o.host()) ? first : o.host()).toLowerCase(Locale.ROOT);
                out.computeIfAbsent(id + AT + h, k -> new ArrayList<>()).add(o);
            }
        });
        return out;
    }

    /**
     * Where what was said about a row belongs. {@code hosts}: the lines of one call on several hosts, by the id without the host.
     * {@code list}: APIs that were lines of their own before the Excel list was loaded, and the row they are now.
     */
    private record Meant(Map<String, Row> rows, Map<String, List<Row>> hosts, Map<String, String> list) {
        /** The row itself, or its host: said about nothing else. */
        List<Row> just(String id) {
            Row r = rows.get(id);
            if (r != null) {
                return List.of(r);
            }
            String host = hostOf(id);
            r = host.isEmpty() ? null : rows.get(withoutHost(id));       // it is one line again: only what was said about its host counts
            return r != null && r.hosts.contains(host) ? List.of(r) : List.of();
        }

        List<Row> of(String id) {
            List<Row> l = just(id);
            if (l.isEmpty()) {
                l = hosts.getOrDefault(id, List.of());
            }
            Row r = l.isEmpty() ? rows.get(list.getOrDefault(withoutHost(id), "")) : null;
            return r == null ? l : List.of(r);
        }
    }

    /** The ids an API found for a row of the Excel list has when there is no list, by row. */
    public Map<String, List<String>> withoutList() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (LocalAccount l : list == null ? List.<LocalAccount>of() : locals) {
            RowOf rowOf = new RowOf(list, l);
            for (ApiFact a : l.apis()) {
                Integer no = rowOf.row(a);
                String row = no == null ? "" : stdRowId(no);
                if (byId.containsKey(row)) {
                    List<String> ids = out.computeIfAbsent(row, k -> new ArrayList<>());
                    if (!ids.contains(keyRowId(a.key()))) {
                        ids.add(keyRowId(a.key()));
                    }
                }
            }
        }
        return out;
    }

    /** The line of this call, "" = none. {@code host} as in {@link ApiFact#host()}. */
    public String rowId(String key, String host) {
        String all = keyRowId(key), one = all + AT + Text.nz(host).toLowerCase(Locale.ROOT);
        return byId.containsKey(one) ? one : all;
    }

    /** V_16.17: the row of the file a line is, null = it is not from the file. */
    public TargetEntry entry(Row r) {
        return list == null || r.source != Source.STANDARD ? null : list.row(Integer.parseInt(r.id.substring(1)));
    }

    /** V_16.17: the line of an API of an account of this machine; {@code letter} as the workspace has it, before accounts were merged. */
    public String rowOf(String letter, int gid, String key, String host) {
        String rid = inList.get(letter + "/" + gid);
        return rid != null ? rid : rowId(key, host);
    }

    /** The other lines of the same call, on other hosts. */
    public List<Row> otherHosts(Row r) {
        String all = withoutHost(r.id);
        return all.length() == r.id.length() ? List.of() : rows.stream().filter(x -> x != r && withoutHost(x.id).equals(all)).toList();
    }

    /**
     * @param me this person's name (owner of the local accounts' data)
     * @param records every team record known here (may be empty)
     */
    public static ProjectData build(ProjectConfig cfg, List<LocalAccount> locals, Map<String, SyncRecord> records, String me) {
        Map<String, SyncRecord> recs = records == null ? Map.of() : records;
        // V_11.6: people who renamed themselves show under their current name everywhere (cells, stats, filters)
        cfg.applyRenameRecords(recs);
        String who = cfg.canonical(Text.nz(me));
        if (cfg.renamed()) {
            Map<String, SyncRecord> mapped = new LinkedHashMap<>();
            for (Map.Entry<String, SyncRecord> e : recs.entrySet()) {
                SyncRecord r = e.getValue();
                String o = cfg.canonical(r.owner());
                String b = cfg.canonical(r.by());
                mapped.put(e.getKey(), o.equals(r.owner()) && b.equals(r.by()) ? r
                        : new SyncRecord(r.id(), r.type(), o, r.account(), r.data(), r.at(), b, r.deleted(), r.base()));
            }
            recs = mapped;
        }
        // accounts: configured + local + seen in records (registered in the project settings)
        for (LocalAccount l : locals) {
            ProjectConfig.Account a = cfg.ensureAccount(l.letter(), l.name());
            cfg.own(a, who);
        }
        for (SyncRecord r : recs.values()) {
            if (SyncRecord.CELL.equals(r.type()) && !r.account().isEmpty()) {
                cfg.ensureAccount(r.account(), r.str("account_name"));
            }
        }
        // merged web accounts (B "sys" merged into A "system") show under the account they were merged into
        List<ProjectConfig.Account> accounts = new ArrayList<>(cfg.activeAccounts());
        String first = accounts.isEmpty() ? "A" : accounts.get(0).letter();

        // standard rows
        TargetList targets = null;
        for (LocalAccount l : locals) {                 // V_16.17: one list for the whole project: the one loaded last, whichever account was open then
            TargetList t = l.targets();
            if (t == null || cfg.noListUntil > 0 && t.loadedAt() <= cfg.noListUntil) {
                continue;
            }
            if (targets == null || t.loadedAt() > targets.loadedAt() || t.loadedAt() == targets.loadedAt() && l.letter().equalsIgnoreCase(first)) {
                targets = t;
            }
        }
        if (cfg.targetsJson != null) {
            try {
                TargetList t = TargetList.parsed(cfg.targetsJson);
                if (!(cfg.noListUntil > 0 && t.loadedAt() <= cfg.noListUntil) && (targets == null || t.loadedAt() > targets.loadedAt())) {
                    targets = t;
                }
            } catch (RuntimeException ignored) {
                // a list that cannot be read: the ones of the accounts are used
            }
        }
        boolean useStd = targets != null && cfg.baseline != ProjectConfig.BaselineMode.FROM_A;
        Map<String, Row> rows = new LinkedHashMap<>();
        if (useStd) {
            for (TargetEntry e : targets.entries()) {
                Row r = new Row(stdRowId(e.rowNo()), Source.STANDARD);
                r.stt = e.sttText();
                r.method = e.methodLabel();
                r.path = e.path();
                r.branch = e.position();
                r.host = Text.nz(e.host());
                rows.put(r.id, r);
            }
        }

        // observations
        Map<String, List<Obs>> obs = new LinkedHashMap<>();
        Set<String> localLetters = new LinkedHashSet<>();
        List<QaRef> qaRefs = new ArrayList<>();
        Map<String, String> nowListed = new LinkedHashMap<>(), inList = new HashMap<>();
        for (LocalAccount l : locals) {
            localLetters.add(l.letter());
            RowOf rowOf = useStd ? new RowOf(targets, l) : null;
            for (ApiFact a : l.apis()) {
                Integer listed = rowOf == null ? null : rowOf.row(a);
                String rid = listed != null ? stdRowId(listed) : keyRowId(a.key());
                if (listed != null) {
                    nowListed.putIfAbsent(keyRowId(a.key()), rid);
                    inList.put(l.letter() + "/" + a.gid(), rid);
                }
                obs.computeIfAbsent(rid, k -> new ArrayList<>()).add(new Obs(cfg.resolve(l.letter()), who, a.http(), AccStatus.ofHttp(a.http()), a.gid(), a.createdMs(),
                        a.method(), a.path(), a.host(), a.branch(), false, a.tags(), a.bugs(), roleSummary(a.roles()), l.letter()));
                for (QaItem q : a.qa()) {
                    qaRefs.add(new QaRef(rid, cfg.resolve(l.letter()), q.by().isEmpty() ? who : q.by(), q, n -> l.image(a.gid(), n), true, a.gid(),
                            l.letter()));
                }
            }
        }
        // remote cells (other people's accounts, or the same account tested by someone else)
        for (SyncRecord r : recs.values()) {
            if (!SyncRecord.CELL.equals(r.type()) || r.deleted()) {
                continue;
            }
            if (localLetters.contains(r.account()) && r.owner().equalsIgnoreCase(who)) {
                continue;   // our own data: computed fresh above
            }
            String rid = withoutHost(r.str("row"));
            if (rid.isEmpty()) {
                continue;
            }
            if (rid.startsWith("R") && !rows.containsKey(rid)) {
                continue;   // a standard row of an Excel list this machine does not use
            }
            String host = r.str("host").isEmpty() ? hostOf(r.str("row")) : r.str("host");
            long http = r.num("http");
            AccStatus st = r.str("status").isEmpty() ? AccStatus.ofHttp(http > 0 ? (int) http : null) : parseName(r.str("status"));
            obs.computeIfAbsent(rid, k -> new ArrayList<>()).add(new Obs(cfg.resolve(r.account()), r.owner(), http > 0 ? (int) http : null,
                    st == null ? AccStatus.DOING : st, (int) r.num("gid"), r.at(), r.str("method"), r.str("path"), host,
                    r.str("branch"), true, strings(r.data().get("tags")), strings(r.data().get("bugs")), longs(r.data().get("roles")),
                    r.account()));
        }
        // remote Q&A
        Set<String> localQaIds = new LinkedHashSet<>();
        for (QaRef q : qaRefs) {
            localQaIds.add(q.item().id());
        }
        for (SyncRecord r : recs.values()) {
            if (!SyncRecord.QA.equals(r.type()) || r.deleted()) {
                continue;
            }
            Object im = r.data().get("item");
            if (!(im instanceof Map<?, ?> m)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            QaItem item = QaItem.fromMap((Map<String, Object>) m);
            if (localQaIds.contains(item.id())) {
                continue;
            }
            qaRefs.add(new QaRef(r.str("row"), cfg.resolve(r.account()), r.owner(), item, null, false, (int) r.num("gid"), r.account()));
        }

        obs = byHost(obs);
        // key rows
        for (Map.Entry<String, List<Obs>> e : obs.entrySet()) {
            String rid = e.getKey();
            Row r = rows.get(rid);
            if (r == null) {
                boolean byFirst = e.getValue().stream().anyMatch(o -> o.letter().equalsIgnoreCase(first));
                Source src;
                if (cfg.added.stream().anyMatch(a -> a.id().equals(rid) || a.id().equals(withoutHost(rid)))) {
                    src = Source.ADDED;
                } else if (byFirst && cfg.baseline == ProjectConfig.BaselineMode.FROM_A) {
                    src = Source.CRAWL;
                } else if (byFirst && cfg.baseline == ProjectConfig.BaselineMode.BOTH) {
                    src = useStd ? Source.OUTSIDE : Source.CRAWL;
                } else if (byFirst) {
                    src = Source.OUTSIDE;
                } else {
                    src = Source.ONLY;
                }
                r = new Row(rid, src);
                rows.put(rid, r);
            }
            for (Obs o : e.getValue()) {
                if (r.method.isEmpty()) {
                    r.method = Text.nz(o.method());
                }
                if (r.path.isEmpty()) {
                    r.path = Text.stripQuery(Text.nz(o.path()));
                }
                if (r.host.isEmpty()) {
                    r.host = Text.nz(o.host());
                }
                if (r.branch.isEmpty() || o.letter().equalsIgnoreCase(first) && !Text.blank(o.branch())) {
                    r.branch = Text.nz(o.branch());
                }
                if (o.at() > 0) {
                    r.firstSeen = Math.min(r.firstSeen, o.at());
                }
                if (!Text.blank(o.host())) {
                    r.hosts.add(o.host().toLowerCase(Locale.ROOT));
                }
                if (!Text.blank(o.branch())) {
                    r.places.add(o.branch());
                }
            }
        }
        Map<String, List<Row>> hosts = new LinkedHashMap<>();
        for (Row r : rows.values()) {
            if (!hostOf(r.id).isEmpty()) {
                hosts.computeIfAbsent(withoutHost(r.id), k -> new ArrayList<>()).add(r);
            }
        }
        Meant meant = new Meant(rows, hosts, nowListed);
        // approved rows nobody has seen yet still show
        for (ProjectConfig.Added a : cfg.added) {
            if (meant.of(a.id()).isEmpty()) {
                Row r = new Row(a.id(), Source.ADDED);
                r.method = a.method();
                r.path = a.path();
                r.branch = a.branch();
                r.host = a.host();
                rows.put(r.id, r);
            }
        }
        // ROW records fill the meta of rows only known remotely
        for (SyncRecord rr : recs.values()) {
            if (SyncRecord.ROW.equals(rr.type()) && !rr.deleted()) {
                Row r = rows.get(rr.str("row").isEmpty() ? rr.id().substring(4) : rr.str("row"));
                if (r != null) {
                    if (r.method.isEmpty()) {
                        r.method = rr.str("method");
                    }
                    if (r.path.isEmpty()) {
                        r.path = rr.str("path");
                    }
                    if (r.branch.isEmpty()) {
                        r.branch = rr.str("branch");
                    }
                }
            }
        }

        // cells
        for (Row r : rows.values()) {
            for (ProjectConfig.Account a : accounts) {
                r.cell(a.letter());
            }
            r.excluded = cfg.excluded.contains(r.id) || cfg.excluded.contains(withoutHost(r.id));
        }
        for (Map.Entry<String, List<Obs>> e : obs.entrySet()) {
            Row r = rows.get(e.getKey());
            Map<String, Map<String, AccStatus>> perLetterMember = new LinkedHashMap<>();
            for (Obs o : e.getValue()) {
                Cell c = r.cell(o.letter());
                c.apis++;
                c.tags.addAll(o.tags());
                c.bugs.addAll(o.bugs());
                c.roles.putAll(o.roles());
                if (o.gid() > 0 && !o.remote()) {
                    c.gids.add(o.gid());
                }
                AccStatus st = o.status();
                Map<String, AccStatus> pm = perLetterMember.computeIfAbsent(o.letter(), k -> new LinkedHashMap<>());
                AccStatus prev = pm.get(o.member());
                if (prev == null || rank(st) > rank(prev)) {
                    pm.put(o.member(), st);
                    c.httpBy.put(o.member(), o.http());
                }
                if (rank(st) > rank(c.status)) {
                    c.status = st;
                    c.http = o.http();
                }
                if (o.at() >= c.at) {
                    c.at = o.at();
                    c.by = o.member();
                }
            }
            perLetterMember.forEach((letter, pm) -> {
                Cell c = r.cell(letter);
                c.byMember.putAll(pm);
                Set<AccStatus> finals = new LinkedHashSet<>();
                for (AccStatus s : pm.values()) {
                    if (s == AccStatus.DONE || s == AccStatus.DENIED || s == AccStatus.ERROR) {
                        finals.add(s == AccStatus.ERROR ? AccStatus.DENIED : s);
                    }
                }
                c.conflict = finals.size() > 1;
            });
        }
        // presence: Doing
        long now = System.currentTimeMillis();
        for (SyncRecord p : recs.values()) {
            if (SyncRecord.PRESENCE.equals(p.type()) && !p.deleted() && now - p.at() < 120_000) {
                for (Row r : p.account().isEmpty() ? List.<Row>of() : meant.of(p.str("row"))) {
                    Cell c = r.cell(cfg.resolve(p.account()));
                    c.doingBy = p.owner();
                    if (c.status == AccStatus.MISSING) {
                        c.status = AccStatus.DOING;
                    }
                }
            }
        }
        // marks (hand-set wins) + notes; what was said about one host goes before what was said about all of them
        List<SyncRecord> conflicts = new ArrayList<>();
        List<SyncRecord> said = new ArrayList<>();
        for (SyncRecord m : recs.values()) {
            if (SyncRecord.MARK.equals(m.type()) || SyncRecord.NOTE.equals(m.type()) || SyncRecord.WHO.equals(m.type()) || SyncRecord.FN.equals(m.type())) {
                said.add(m);
            } else if (SyncRecord.CONFLICT.equals(m.type()) && !m.deleted()) {
                conflicts.add(m);
            }
        }
        said.sort(Comparator.comparing((SyncRecord m) -> !meant.just(m.str("row")).isEmpty()));
        Set<Cell> general = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (SyncRecord m : said) {
            boolean one = !meant.just(m.str("row")).isEmpty();
            if (m.deleted() && (!one || m.str(RowEdits.NEVER).equals("true"))) {
                continue;
            }
            for (Row r : meant.of(m.str("row"))) {
                switch (m.type()) {
                    case SyncRecord.NOTE -> r.note = m.deleted() ? "" : m.str("note");
                    case SyncRecord.WHO -> r.who = m.deleted() ? "" : cfg.canonical(m.str("who"));
                    case SyncRecord.FN -> r.name = m.deleted() ? "" : m.str("name");
                    default -> {
                    }
                }
                if (!SyncRecord.MARK.equals(m.type())) {
                    continue;
                }
                Cell c = r.cell(cfg.resolve(m.account()));
                if (one && general.remove(c)) {
                    c.back();
                } else if (m.deleted()) {
                    continue;
                }
                AccStatus st = m.deleted() || m.str("status").isEmpty() ? null : parseName(m.str("status"));
                if (st != null) {
                    c.found = c.manual ? c.found : new Found(c.status, c.by, c.at);
                    c.status = st;
                    c.manual = true;
                    c.manualVia = m.str("via");
                    c.by = m.by();
                    c.at = Math.max(c.at, m.at());
                    if (!one) {
                        general.add(c);
                    }
                }
                c.note = m.deleted() ? "" : m.str("note");
            }
        }
        // Q&A on rows; answers written in the sheet / client files
        Map<String, SyncRecord> answers = new LinkedHashMap<>();
        for (SyncRecord a : recs.values()) {
            if (SyncRecord.QANS.equals(a.type()) && !a.deleted()) {
                answers.put(a.id().substring(SyncRecord.QANS.length() + 1), a);
            }
        }
        for (QaRef q : qaRefs) {
            List<Row> of = meant.of(q.rowId());
            if (of.isEmpty()) {
                continue;
            }
            Row r = of.size() == 1 ? of.get(0) : asked(q, of, obs);
            QaItem it = q.item();
            SyncRecord ans = answers.get(it.id());
            // the same words again are an answer too when it was asked again since
            if (ans != null && ans.at() > it.updatedAtMs() && (!ans.str("answer").equals(it.answer()) || it.kind() == QaItem.Kind.QA && it.status().waiting())) {
                it = it.withMessage(new QaItem.Msg(!ans.str("who").isEmpty() ? ans.str("who") : ans.by().isEmpty() ? "Khách hàng" : ans.by(), ans.at(), ans.str("answer"), true));
            }
            QaRef ref = new QaRef(r.id, q.letter(), q.member(), it, q.images(), q.local(), q.gid(), q.raw());
            r.qa.add(ref);
            Cell c = r.cell(q.letter());
            if (it.kind() == QaItem.Kind.INFO && it.status() != QaItem.Status.CLOSED) {
                c.info = true;
            }
            if (it.kind() == QaItem.Kind.QA) {
                c.qaOpen |= it.status().waiting();
            }
        }
        // BAC hint: a lower account reaches what a higher one is blocked from
        for (Row r : rows.values()) {
            r.bac = bac(r, accounts, Labels.VI, r.look);
        }

        // order + STT (V_16.16: given once, in the order found, see Numbers)
        List<Row> std = rows.values().stream().filter(r -> r.source == Source.STANDARD).toList();
        List<Row> rest = new ArrayList<>(rows.values().stream().filter(r -> r.source != Source.STANDARD).toList());
        Numbers.Given given = number(rows.values(), obs, recs, cfg, who, !std.isEmpty());
        rest.sort(Comparator.comparingInt((Row r) -> no(given, r, !std.isEmpty())).thenComparingLong(r -> r.firstSeen).thenComparing(r -> r.path));
        List<Row> ordered = new ArrayList<>(std);
        ordered.addAll(rest);
        ProjectData built = new ProjectData(cfg, accounts, ordered, locals, conflicts);
        built.numbers = given;
        built.hasList = !std.isEmpty();
        built.list = useStd ? targets : null;
        built.inList = inList;
        Map<String, LocalCell> lc = new LinkedHashMap<>();
        for (Map.Entry<String, List<Obs>> e : obs.entrySet()) {
            for (Obs o : e.getValue()) {
                if (o.remote()) {
                    continue;
                }
                String k = e.getKey() + "|" + o.raw();
                LocalCell cur = lc.get(k);
                Row r = rows.get(e.getKey());
                if (cur == null) {
                    lc.put(k, new LocalCell(e.getKey(), o.raw(), o.status(), o.http(), 1, r.method, r.path, Text.blank(o.host()) ? r.host : o.host(), r.branch, o.at(),
                            new java.util.TreeSet<>(o.tags()), new java.util.TreeSet<>(o.bugs()), new java.util.TreeMap<>(o.roles())));
                } else {
                    boolean better = rank(o.status()) > rank(cur.status());
                    cur.tags().addAll(o.tags());
                    cur.bugs().addAll(o.bugs());
                    cur.roles().putAll(o.roles());
                    lc.put(k, new LocalCell(e.getKey(), o.raw(), better ? o.status() : cur.status(), better ? o.http() : cur.http(),
                            cur.apis() + 1, cur.method(), cur.path(), cur.host(), cur.branch(), Math.max(cur.at(), o.at()), cur.tags(),
                            cur.bugs(), cur.roles()));
                }
            }
        }
        built.localCells.addAll(lc.values());
        built.sign = built.signed();
        Map<String, PictureLook> seen = PictureLook.of(recs.values());
        built.looks = () -> seen;
        return built;
    }

    private long sign;

    /** V_16.19: the project is read again and again; two readings with the same sign say the same. */
    public long sign() {
        return sign;
    }

    private long signed() {
        long h = java.util.Objects.hash(cfg.name, accounts, hasList);
        for (Row r : rows) {
            h = 31 * h + java.util.Objects.hash(r.id, r.stt, r.found, r.method, r.path, r.host, r.hosts, r.branch, r.places, r.source, r.excluded, r.note, r.name, r.who, r.bac, r.look);
            for (Map.Entry<String, Cell> e : r.cells.entrySet()) {
                Cell c = e.getValue();
                h = 31 * h + java.util.Objects.hash(e.getKey(), c.status, c.http, c.apis, c.manual, c.manualVia, c.note, c.by, c.at, c.doingBy, c.conflict, c.byMember, c.httpBy, c.tags, c.bugs, c.roles);
            }
        }
        for (QaRef q : allQa()) {
            h = 31 * h + java.util.Objects.hash(q.rowId(), q.letter(), q.member(), q.item());
        }
        return 31 * h + conflicts.size();
    }

    /** The line of the API a question was asked about. */
    private static Row asked(QaRef q, List<Row> of, Map<String, List<Obs>> obs) {
        for (Row r : of) {
            for (Obs o : obs.getOrDefault(r.id, List.of())) {
                if (o.gid() == q.gid() && o.raw().equals(q.raw()) && o.remote() != q.local()) {
                    return r;
                }
            }
        }
        return of.get(0);
    }

    private static int no(Numbers.Given given, Row r, boolean list) {
        Numbers.Num n = given.shown().get(r.key);
        int v = n == null ? 0 : list ? n.plus() : n.n();
        return v == 0 ? Integer.MAX_VALUE : v;
    }

    private static Numbers.Given number(Collection<Row> rows, Map<String, List<Obs>> obs, Map<String, SyncRecord> recs, ProjectConfig cfg,
                                        String who, boolean list) {
        List<Numbers.Api> apis = new ArrayList<>();
        for (Row r : rows) {
            r.key = r.id.startsWith("K:") ? withoutHost(r.id).substring(2) : Engine.endpointKey(r.method, r.path);
            boolean mine = false;
            long seen = 0, first = Long.MAX_VALUE;
            for (Obs o : obs.getOrDefault(r.id, List.of())) {
                mine |= !o.remote();
                first = Math.min(first, Numbers.when(o.at(), o.gid()));
                seen = Math.max(seen, o.remote() ? o.at() : 0);
            }
            r.foundAt = first;
            apis.add(new Numbers.Api(r.key, first, r.source == Source.STANDARD, mine, seen));
        }
        Numbers.Given given = Numbers.give(apis, Numbers.of(recs.values()), new Numbers.How(cfg.sttByHand, cfg.sttLockedAt, list,
                cfg.syncOn, cfg.canManage(who), System.currentTimeMillis()));
        for (Row r : rows) {
            Numbers.Num n = given.shown().get(r.key);
            if (n == null) {
                continue;
            }
            r.found = n.n();
            r.sttTwice = given.twice().contains(r.key);
            if (r.source != Source.STANDARD) {
                r.stt = Numbers.text(n, list);
            }
        }
        return given;
    }

    static AccStatus parseName(String s) {
        try {
            return AccStatus.valueOf(s);
        } catch (RuntimeException e) {
            return AccStatus.parse(s);
        }
    }

    static int rank(AccStatus s) {
        return switch (s) {
            case DONE -> 5;
            case DENIED -> 4;
            case ERROR -> 3;
            case DOING -> 2;
            case OOS -> 1;
            case MISSING -> 0;
        };
    }

    // ------------------------------------------------------------------ filters & stats
    /** missing:B / done:A / denied:B / error:C / oos:A / diff / only / outside / qa / info / bac / text:abc / list / all. */
    public boolean matches(Row r, String spec) {
        String s = Text.nz(spec).trim();
        if (s.isEmpty() || s.equals("all")) {
            return !r.excluded;
        }
        int c = s.indexOf(':');
        String k = (c < 0 ? s : s.substring(0, c)).toLowerCase(Locale.ROOT);
        String v = c < 0 ? "" : s.substring(c + 1).trim();
        if (r.excluded && !k.equals("excluded")) {
            return false;
        }
        return switch (k) {
            case "missing", "done", "denied", "error", "oos", "doing" -> {
                Cell cell = r.cells.get(v.toUpperCase(Locale.ROOT));
                yield cell != null && cell.status.name().equalsIgnoreCase(k);
            }
            case "diff" -> {
                int reached = r.reached();
                yield reached < accounts.size() && r.cells.values().stream().anyMatch(x -> x.status != AccStatus.MISSING);
            }
            case "only" -> !r.source.inList();
            case "list" -> r.source.inList();
            case "qa" -> qaOf(r).stream().anyMatch(q -> q.item().kind() == QaItem.Kind.QA);
            case "info" -> qaOf(r).stream().anyMatch(q -> q.item().kind() == QaItem.Kind.INFO);
            case "bac" -> !r.bac.isEmpty();
            case "bug" -> r.cells.values().stream().anyMatch(x -> !x.bugs.isEmpty());
            case "person" -> r.cells.values().stream().anyMatch(x -> x.byMember.containsKey(v) || x.manual && x.by.equalsIgnoreCase(v)
                    || x.doingBy.equalsIgnoreCase(v)) || r.qa.stream().anyMatch(q -> q.item().by().equalsIgnoreCase(v));
            case "conflict" -> r.cells.values().stream().anyMatch(x -> x.conflict);
            case "excluded" -> r.excluded;
            case "who" -> r.who.equalsIgnoreCase(v);
            case "text" -> (r.path + " " + r.branch + " " + r.stt + " " + r.note).toLowerCase(Locale.ROOT)
                    .contains(v.toLowerCase(Locale.ROOT));
            default -> true;
        };
    }

    public List<Row> filter(String spec) {
        return rows.stream().filter(r -> matches(r, spec)).toList();
    }

    public record Stats(String letter, int list, int done, int denied, int error, int missing, int doing, int oos, int info,
                        int qaOpen, int qaAnswered, int onlyThis) {
        public double coverage() {
            return list == 0 ? 0 : (double) done / list;
        }
    }

    public Stats stats(String letter) {
        int list = 0;
        int done = 0;
        int denied = 0;
        int error = 0;
        int missing = 0;
        int doing = 0;
        int oos = 0;
        int info = 0;
        int qaOpen = 0;
        int qaAns = 0;
        int only = 0;
        for (Row r : listRows()) {
            list++;
            Cell c = r.cells.get(letter);
            AccStatus s = c == null ? AccStatus.MISSING : c.status;
            switch (s) {
                case DONE -> done++;
                case DENIED -> denied++;
                case ERROR -> error++;
                case MISSING -> missing++;
                case DOING -> doing++;
                case OOS -> oos++;
                default -> {
                }
            }
            if (s == AccStatus.DONE && r.reached() == 1) {
                only++;
            }
        }
        for (Row r : visibleRows()) {
            for (QaRef q : qaOf(r)) {
                if (!q.letter().equalsIgnoreCase(letter)) {
                    continue;
                }
                if (q.item().kind() == QaItem.Kind.INFO) {
                    info++;
                } else if (q.item().status().waiting()) {
                    qaOpen++;
                } else if (q.item().status() == QaItem.Status.ANSWERED) {
                    qaAns++;
                }
            }
        }
        return new Stats(letter, list, done, denied, error, missing, doing, oos, info, qaOpen, qaAns, only);
    }

    /** V_11.5: what one person (team member) did: web accounts, APIs tested, results, hand marks, questions. */
    public record PersonStats(String person, java.util.Set<String> letters, int apis, int done, int denied, int error, int manual,
                              int qa) {
    }

    public List<PersonStats> people() {
        Map<String, int[]> n = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, java.util.Set<String>> acc = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Row r : visibleRows()) {
            r.cells.forEach((letter, c) -> {
                c.byMember.forEach((person, st) -> {
                    int[] x = n.computeIfAbsent(person, k -> new int[6]);
                    acc.computeIfAbsent(person, k -> new java.util.TreeSet<>()).add(letter);
                    x[0]++;
                    x[1] += st == AccStatus.DONE ? 1 : 0;
                    x[2] += st == AccStatus.DENIED ? 1 : 0;
                    x[3] += st == AccStatus.ERROR ? 1 : 0;
                });
                if (c.manual && !c.by.isEmpty() && !c.manualVia.startsWith("Khách hàng")) {
                    n.computeIfAbsent(c.by, k -> new int[6])[4]++;
                }
            });
            for (QaRef q : qaOf(r)) {
                if (!q.item().by().isEmpty()) {
                    n.computeIfAbsent(q.item().by(), k -> new int[6])[5]++;
                }
            }
        }
        List<PersonStats> out = new ArrayList<>();
        n.forEach((p, x) -> out.add(new PersonStats(p, acc.getOrDefault(p, java.util.Set.of()), x[0], x[1], x[2], x[3], x[4], x[5])));
        return out;
    }

    /** Rows where every account in {@code all} is Done and none in {@code none} is. */
    public int countDone(List<String> all, List<String> none) {
        int n = 0;
        for (Row r : listRows()) {
            boolean ok = true;
            for (String l : all) {
                Cell c = r.cells.get(l);
                ok &= c != null && c.status == AccStatus.DONE;
            }
            for (String l : none) {
                Cell c = r.cells.get(l);
                ok &= c == null || c.status != AccStatus.DONE;
            }
            n += ok ? 1 : 0;
        }
        return n;
    }
}
