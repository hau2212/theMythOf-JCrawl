package themythofcrawl.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import themythofcrawl.app.Prefs;
import themythofcrawl.core.Json;
import themythofcrawl.model.Clock;

/**
 * Workspaces live in &lt;root&gt;/theMythOfCrawl_workspace/&lt;Burp project&gt;/&lt;workspace&gt;/. The root is the
 * folder chosen by the user, else the project folder of the extension jar (build/libs/x.jar -> the
 * repository folder). The last workspace of each Burp project is reopened automatically.
 */
public final class Workspaces {
    public static final String FOLDER = "theMythOfCrawl_workspace";
    public static final String PREF_ROOT = "tmoc.workspaceRoot";
    public static final String PREF_LAST = "tmoc.lastWorkspace.";
    public static final String PREF_LAST_ANY = "tmoc.lastWorkspace";
    public static final String PROJECT_LINK = "tmoc.workspaceDir";

    /** A workspace folder with its name and API count. */
    /** @param parent the workspace this one was created from (V_10.4 next account), or null */
    public record Info(Path dir, String project, String name, String created, int apis, Path parent, String account) {
        public Info(Path dir, String project, String name, String created, int apis) {
            this(dir, project, name, created, apis, null, "");
        }
    }

    private final Prefs prefs;
    private final Prefs project;
    private final String extensionFile;

    public Workspaces(Prefs prefs, Prefs project, String extensionFile) {
        this.prefs = prefs;
        this.project = project;
        this.extensionFile = extensionFile;
    }

    /** Burp's global preferences (this machine). */
    public Prefs prefs() {
        return prefs;
    }

    /** The open Burp project's own store (null when Burp has no project file). */
    public Prefs projectPrefs() {
        return project;
    }

    /** Folder that holds theMythOfCrawl_workspace. */
    public Path root() {
        String chosen = prefs.get(PREF_ROOT);
        if (chosen != null && !chosen.isBlank()) {
            return Paths.get(chosen);
        }
        return defaultRoot(extensionFile);
    }

    public void setRoot(Path dir) {
        prefs.set(PREF_ROOT, dir == null ? null : dir.toAbsolutePath().toString());
    }

    public static Path defaultRoot(String extensionFile) {
        if (extensionFile == null || extensionFile.isBlank()) {
            return Paths.get(System.getProperty("user.home"));
        }
        Path jar = Paths.get(extensionFile).toAbsolutePath();
        Path dir = jar.getParent();
        if (dir != null && dir.getFileName() != null && dir.getFileName().toString().equals("libs")
                && dir.getParent() != null && dir.getParent().getFileName() != null
                && dir.getParent().getFileName().toString().equals("build") && dir.getParent().getParent() != null) {
            return dir.getParent().getParent();
        }
        return dir == null ? Paths.get(System.getProperty("user.home")) : dir;
    }

    public Path base() {
        return root().resolve(FOLDER);
    }

    /** File-system safe folder name (Windows forbidden characters removed, length capped). */
    public static String safe(String name) {
        String s = name == null ? "" : name.replaceAll("[<>:\"/\\\\|?*\\x00-\\x1F]", "_").trim();
        while (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.isEmpty()) {
            s = "Workspace";
        }
        if (s.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")) {
            s = "_" + s;                                     // V_16.21: names Windows keeps for itself
        }
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    public List<Info> list() {
        List<Info> out = new ArrayList<>();
        Path base = base();
        if (!Files.isDirectory(base)) {
            return out;
        }
        try (DirectoryStream<Path> projects = Files.newDirectoryStream(base, Files::isDirectory)) {
            for (Path p : projects) {
                out.addAll(inProject(p));                    // V_16.21: one folder without access does not hide the others
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        out.sort(Comparator.comparing(Info::project).thenComparing(Info::name));
        return out;
    }

    public static Info info(Path dir) {
        Path meta = dir.resolve(FileStorage.META);
        if (!Files.isRegularFile(meta)) {
            return null;
        }
        try {
            Map<String, Object> m = Json.parseObject(Files.readString(meta, StandardCharsets.UTF_8));
            int apis = 0;
            Path a = dir.resolve("apis");
            if (Files.isDirectory(a)) {
                try (Stream<Path> s = Files.list(a)) {
                    apis = (int) s.count();
                }
            }
            String parent = Json.str(m, "parent", "");
            Path parentPath = parent.isBlank() ? null : Paths.get(parent);
            if (parentPath != null && !Files.isRegularFile(parentPath.resolve(FileStorage.META)) && parentPath.getFileName() != null
                    && dir.toAbsolutePath().getParent() != null) {
                // V_11.4: the project folder was moved (e.g. into OneDrive): the parent is the sibling with the same name
                Path sib = dir.toAbsolutePath().getParent().resolve(parentPath.getFileName().toString());
                if (Files.isRegularFile(sib.resolve(FileStorage.META))) {
                    parentPath = sib;
                }
            }
            return new Info(dir, Json.str(m, "project", dir.getParent().getFileName().toString()),
                    Json.str(m, "name", dir.getFileName().toString()), Json.str(m, "created", ""), apis,
                    parentPath, Json.str(m, "account", ""));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** V_11.4: one value of a workspace's meta file (letter, project id...), or "". */
    public static String metaValue(Path dir, String key) {
        try {
            Path meta = dir.resolve(FileStorage.META);
            if (!Files.isRegularFile(meta)) {
                return "";
            }
            return Json.str(Json.parseObject(Files.readString(meta, StandardCharsets.UTF_8)), key, "");
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    public static void setMeta(Path dir, String key, String value) {
        Path meta = dir.resolve(FileStorage.META);
        try {
            Map<String, Object> m = Files.isRegularFile(meta)
                    ? new LinkedHashMap<>(Json.parseObject(Files.readString(meta, StandardCharsets.UTF_8))) : new LinkedHashMap<>();
            if (value == null) {
                m.remove(key);
            } else {
                m.put(key, value);
            }
            FileStorage.writeAtomic(meta, Json.pretty(m).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private FileStorage storage(Path dir, String name) {
        return new FileStorage(dir, name).by(machine());
    }

    /** V_16.13: this computer, for "làm ở máy nào" and the list of what was saved. */
    public Machine machine() {
        return Machine.of(prefs);
    }

    public Machine renameMachine(String name) {
        return Machine.rename(prefs, name);
    }

    /** V_16.13: the id of a workspace, the same on every computer it is copied to; made the first time it is needed. */
    public static String idOf(Path dir) {
        String id = metaValue(dir, "id");
        if (id.isBlank()) {
            byte[] b = new byte[9];
            new java.security.SecureRandom().nextBytes(b);
            id = java.util.HexFormat.of().formatHex(b);
            setMeta(dir, "id", id);
        }
        return id;
    }

    /**
     * V_16.13 (P2): an empty workspace beside {@code of} for a copy that could not be saved in it ("chưa lưu", "bản riêng").
     * It says whose copy it is, so the project does not count it as one more web account. Goes to the usual workspace folder when
     * the folder beside is not there any more.
     */
    public FileStorage copyBeside(Path of, String name, String label) {
        return copyBeside(of, name, label, false);
    }

    /** {@code backup}: the workspace as it was before a big change. Nothing has to be merged back from it. */
    public FileStorage copyBeside(Path of, String name, String label, boolean backup) {
        String shown = name + " (" + label + " " + java.time.LocalDateTime.now().format(COPY_TIME) + ")";
        Path parent = of == null ? null : of.toAbsolutePath().getParent();
        String project = parent == null ? "Default" : parent.getFileName().toString();
        Info i = of == null ? null : info(of);
        if (i != null) {
            project = i.project();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", shown);
        m.put("project", project);
        m.put("created", Clock.stamp());
        m.put("version", 2);
        if (of != null) {
            m.put(COPY_OF, of.toAbsolutePath().normalize().toString());
        }
        if (backup) {
            m.put(BACKUP, "1");
        }
        for (String k : List.of("account", "project_id")) {
            String v = of == null ? "" : metaValue(of, k);
            if (!v.isBlank()) {
                m.put(k, v);
            }
        }
        List<Path> places = new ArrayList<>();
        if (parent != null && Files.isDirectory(parent)) {
            places.add(parent);
        }
        places.add(base().resolve(safe(project)));
        RuntimeException last = null;
        for (Path place : places) {
            Path dir = place.resolve(safe(shown));
            for (int n = 2; Files.exists(dir); n++) {
                dir = place.resolve(safe(shown) + " (" + n + ")");
            }
            try {
                FileStorage.writeAtomic(dir.resolve(FileStorage.META), Json.pretty(m).getBytes(StandardCharsets.UTF_8));
                return storage(dir, shown);
            } catch (RuntimeException e) {
                last = e;
            }
        }
        throw last;
    }

    /** Meta key: the folder this workspace is a copy of ({@link #copyBeside}). */
    public static final String COPY_OF = "copy_of";
    private static final String BACKUP = "backup";
    private static final java.time.format.DateTimeFormatter COPY_TIME = java.time.format.DateTimeFormatter.ofPattern("dd-MM HH.mm.ss");

    /** V_16.21: kept only to go back to, nothing in it waits to be merged. */
    public static boolean isBackup(Path dir) {
        return !metaValue(dir, BACKUP).isEmpty();
    }

    /** When the workspace was saved last, 0 = never. */
    public static long savedAt(Path dir) {
        try {
            Path state = dir.resolve(FileStorage.STATE);
            return Files.getLastModifiedTime(Files.isRegularFile(state) ? state : dir.resolve(FileStorage.META)).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    /** Copies of this workspace beside it that wait to be merged back or deleted. */
    public static List<Info> copiesOf(Path dir) {
        String me = dir.toAbsolutePath().normalize().toString();
        return inProject(dir.toAbsolutePath().getParent()).stream().filter(i -> metaValue(i.dir(), COPY_OF).equals(me) && metaValue(i.dir(), BACKUP).isEmpty()).toList();
    }

    public FileStorage create(String projectName, String name) {
        Path dir = base().resolve(safe(projectName)).resolve(safe(name));
        int n = 2;
        while (Files.exists(dir.resolve(FileStorage.META))) {
            dir = base().resolve(safe(projectName)).resolve(safe(name) + " (" + n++ + ")");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("project", projectName);
        m.put("created", Clock.stamp());
        m.put("version", 2);
        FileStorage.writeAtomic(dir.resolve(FileStorage.META), Json.pretty(m).getBytes(StandardCharsets.UTF_8));
        return storage(dir, name);
    }

    /**
     * V_10.4: a workspace for the next account (crawled from the highest account down). It remembers its parent and
     * starts with the parent's branch tree / Excel list ({@code templateState}), but no API.
     */
    public FileStorage createChild(Path parentDir, String account, String templateState) {
        Info parent = info(parentDir);
        if (parent == null) {
            throw new IllegalArgumentException("Không phải thư mục workspace: " + parentDir);
        }
        String name = safe(account);
        Path dir = parentDir.getParent().resolve(name);
        int n = 2;
        while (Files.exists(dir.resolve(FileStorage.META))) {
            dir = parentDir.getParent().resolve(name + " (" + n++ + ")");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", account);
        m.put("project", parent.project());
        m.put("created", Clock.stamp());
        m.put("version", 2);
        m.put("parent", parentDir.toAbsolutePath().toString());
        m.put("account", account);
        FileStorage.writeAtomic(dir.resolve(FileStorage.META), Json.pretty(m).getBytes(StandardCharsets.UTF_8));
        FileStorage st = storage(dir, account);
        if (templateState != null) {
            st.saveState(templateState);
        }
        return st;
    }

    /** Every workspace of the same family (root first, then children breadth-first), from the project folder. */
    public static List<Info> family(Path anyMember) {
        Info me = info(anyMember);
        if (me == null) {
            return List.of();
        }
        Info root = me;
        java.util.Set<Path> guard = new java.util.HashSet<>();
        while (root.parent() != null && guard.add(root.dir().toAbsolutePath()) && info(root.parent()) != null) {
            root = info(root.parent());
        }
        List<Info> siblings = new ArrayList<>();
        try (DirectoryStream<Path> ws = Files.newDirectoryStream(root.dir().toAbsolutePath().getParent(), Files::isDirectory)) {
            for (Path w : ws) {
                Info i = info(w);
                if (i != null) {
                    siblings.add(i);
                }
            }
        } catch (IOException e) {
            return List.of(me);
        }
        List<Info> out = new ArrayList<>();
        out.add(root);
        for (int k = 0; k < out.size(); k++) {
            Path cur = out.get(k).dir().toAbsolutePath().normalize();
            for (Info i : siblings) {
                if (i.parent() != null && i.parent().toAbsolutePath().normalize().equals(cur) && !out.contains(i)) {
                    out.add(i);
                }
            }
        }
        return out;
    }

    public FileStorage open(Path dir) {
        Info i = info(dir);
        if (i == null) {
            throw new IllegalArgumentException("Không phải thư mục workspace: " + dir);
        }
        return storage(dir, i.name());
    }

    /**
     * For good. V_16.21: all of it or nothing: a workspace that another Burp has open is left alone, and so is one of which a file is in use
     * (its folder can not be moved then).
     */
    public void delete(Path dir) {
        if (info(dir) == null) {
            throw new IllegalArgumentException("Không phải thư mục workspace: " + dir);
        }
        Path lock = dir.resolve(FileStorage.LOCK), gone = dir.resolveSibling(dir.getFileName() + ".xoa-" + Long.toString(System.nanoTime(), 36));
        try {
            if (Files.isRegularFile(lock) && FolderChange.held(lock)) {
                throw new IllegalStateException("Workspace này đang mở ở một cửa sổ Burp khác. Đóng ở đó trước.");
            }
            Files.move(dir, gone);
        } catch (IOException e) {
            throw new UncheckedIOException("Có chương trình khác đang dùng file trong workspace này, chưa xóa gì.", e);
        }
        try (Stream<Path> s = Files.walk(gone)) {
            Files.deleteIfExists(gone.resolve(FileStorage.META));        // whatever happens now, it is no workspace any more
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException | UncheckedIOException e) {
            throw new UncheckedIOException("Đã xóa, còn vài file chưa xóa được ở " + gone, e instanceof IOException io ? io : ((UncheckedIOException) e).getCause());
        }
    }

    public void remember(String projectId, FileStorage st) {
        String d = st.dir().toAbsolutePath().toString();
        prefs.set(PREF_LAST + projectId, d);
        prefs.set(PREF_LAST_ANY, d);
        if (project != null) {
            project.set(PROJECT_LINK, d);
        }
        rememberRecent(st.dir());
    }

    /** V_11.6: how {@link #start} chose the workspace (LAST_ANY = a guess the user is asked to confirm). */
    public enum StartReason { LINKED, LAST_OF_PROJECT, LAST_ANY, NEW }

    private volatile StartReason lastStartReason = StartReason.NEW;

    public StartReason lastStartReason() {
        return lastStartReason;
    }

    /**
     * The project's linked workspace, its last one, the last one at all, (V_12.9) the last one in the file kept outside
     * Burp's settings, else a new 'Default'.
     */
    public FileStorage start(String projectId, String projectName) {
        String[] candidates = {project == null ? null : project.get(PROJECT_LINK), prefs.get(PREF_LAST + projectId),
            prefs.get(PREF_LAST_ANY)};
        StartReason[] why = {StartReason.LINKED, StartReason.LAST_OF_PROJECT, StartReason.LAST_ANY};
        for (int i = 0; i < candidates.length; i++) {
            String c = candidates[i];
            if (c != null && !c.isBlank() && info(Paths.get(c)) != null) {
                lastStartReason = why[i];
                return open(Paths.get(c));
            }
        }
        // Burp's settings lost the link (extension removed and added again, another machine profile...): the
        // recent list JCrawl keeps itself still knows; the user is asked to confirm (LAST_ANY)
        Path def0 = base().resolve(safe(projectName)).resolve("Default");
        if (info(def0) == null) {
            for (Path p : recentWorkspaces()) {
                lastStartReason = StartReason.LAST_ANY;
                return open(p);
            }
        }
        lastStartReason = StartReason.NEW;
        Path def = base().resolve(safe(projectName)).resolve("Default");
        return info(def) != null ? open(def) : create(projectName, "Default");
    }

    /** V_11.6 "Dự án mới": the first workspace of a project in a folder the user chose (the folder = the project). */
    public FileStorage createIn(Path projectDir, String projectName, String name) {
        Path dir = projectDir.resolve(safe(name));
        int n = 2;
        while (Files.exists(dir.resolve(FileStorage.META))) {
            dir = projectDir.resolve(safe(name) + " (" + n++ + ")");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("project", projectName);
        m.put("created", Clock.stamp());
        m.put("version", 2);
        FileStorage.writeAtomic(dir.resolve(FileStorage.META), Json.pretty(m).getBytes(StandardCharsets.UTF_8));
        return storage(dir, name);
    }

    /** Every workspace directly inside a project folder. */
    public static List<Info> inProject(Path projectDir) {
        List<Info> out = new ArrayList<>();
        if (projectDir == null || !Files.isDirectory(projectDir)) {
            return out;
        }
        try (DirectoryStream<Path> ws = Files.newDirectoryStream(projectDir, Files::isDirectory)) {
            for (Path w : ws) {
                Info i = info(w);
                if (i != null) {
                    out.add(i);
                }
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException ignored) {
            // unreadable
        }
        out.sort(java.util.Comparator.comparing(i -> i.name().toLowerCase(java.util.Locale.ROOT)));
        return out;
    }

    static final String PREF_RECENT = "tmoc.recentProjects";

    // ------------------------------------------------------------------ V_12.9 recent list outside Burp's settings
    private volatile Path recentFile;

    /** Also keep the recent workspaces in this file (survives Burp losing the extension's settings). Null = off. */
    public void useRecentFile(Path file) {
        this.recentFile = file;
    }

    /** {@code ~/.theMythOfCrawl/recent-workspaces.txt} (the build's tests point {@code jcrawl.recentFile} elsewhere). */
    public static Path defaultRecentFile() {
        String override = System.getProperty("jcrawl.recentFile");
        if (override != null && !override.isBlank()) {
            return Paths.get(override);
        }
        return Paths.get(System.getProperty("user.home"), ".theMythOfCrawl", "recent-workspaces.txt");
    }

    /** Workspaces opened before, most recent first, that still exist. */
    public List<Path> recentWorkspaces() {
        List<Path> out = new ArrayList<>();
        Path f = recentFile;
        if (f == null || !Files.isRegularFile(f)) {
            return out;
        }
        try {
            for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                String t = l.trim();
                if (!t.isEmpty() && info(Paths.get(t)) != null && out.stream().noneMatch(p -> p.toString().equals(t))) {
                    out.add(Paths.get(t));
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // unreadable: nothing remembered
        }
        return out;
    }

    private void rememberRecent(Path dir) {
        Path f = recentFile;
        if (f == null || dir == null) {
            return;
        }
        String d = dir.toAbsolutePath().normalize().toString();
        List<String> keep = new ArrayList<>();
        keep.add(d);
        for (Path p : recentWorkspaces()) {
            String s = p.toAbsolutePath().normalize().toString();
            if (!s.equals(d) && keep.size() < 30) {
                keep.add(s);
            }
        }
        try {
            Files.createDirectories(f.getParent());
            Files.write(f, keep, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ignored) {
            // best effort: Burp's settings still have the link
        }
    }

    /** Folders in which nobody keeps a workspace and that hold very many files; the second list only right under the root of a drive. */
    private static final java.util.Set<String> SKIPPED = java.util.Set.of("node_modules", "appdata", "library", "$recycle.bin", "system volume information"),
            SYSTEM = java.util.Set.of("windows", "program files", "program files (x86)", "programdata", "system", "proc", "sys", "dev", "run", "snap", "usr", "lib", "lib64", "bin", "sbin", "etc", "boot");

    /**
     * "Tìm trên máy": every workspace in a {@code theMythOfCrawl_workspace} folder under these folders, the near ones first; each is told
     * when it is found. {@code looked} hears how many folders were read. Slow: call it off the EDT.
     */
    public static void search(List<Path> roots, int depth, java.util.function.BooleanSupplier stop, java.util.function.Consumer<Info> found, java.util.function.IntConsumer looked) {
        java.util.Set<Path> seen = new java.util.HashSet<>();
        List<Path> now = new ArrayList<>();
        for (Path r : roots) {
            now.add(r.toAbsolutePath().normalize());
        }
        int n = 0;
        for (int d = 0; d <= depth && !now.isEmpty(); d++) {
            List<Path> next = new ArrayList<>();
            for (Path dir : now) {
                if (stop.getAsBoolean()) {
                    return;
                }
                if (!seen.add(dir)) {
                    continue;
                }
                looked.accept(++n);
                try (DirectoryStream<Path> kids = Files.newDirectoryStream(dir)) {
                    for (Path k : kids) {
                        String name = k.getFileName().toString(), low = name.toLowerCase(java.util.Locale.ROOT);
                        if (name.startsWith(".") || SKIPPED.contains(low) || dir.getParent() == null && SYSTEM.contains(low) || !Files.isDirectory(k)) {
                            continue;
                        }
                        if (name.equals(FOLDER)) {
                            projects(k, stop, found);
                        } else if (!Files.isSymbolicLink(k)) {
                            next.add(k);
                        }
                    }
                } catch (IOException | RuntimeException noAccess) {
                    // the others
                }
            }
            now = next;
        }
    }

    private static void projects(Path base, java.util.function.BooleanSupplier stop, java.util.function.Consumer<Info> found) throws IOException {
        try (DirectoryStream<Path> projects = Files.newDirectoryStream(base, Files::isDirectory)) {
            for (Path p : projects) {
                if (stop.getAsBoolean()) {
                    return;
                }
                inProject(p).forEach(found);
            }
        }
    }

    /** V_11.6: up to 6 project folders opened lately (newest first). */
    public List<Path> recentProjects() {
        List<Path> out = new ArrayList<>();
        for (String l : String.valueOf(prefs.get(PREF_RECENT) == null ? "" : prefs.get(PREF_RECENT)).split("\n")) {
            if (!l.isBlank() && Files.isDirectory(Paths.get(l.trim()))) {
                out.add(Paths.get(l.trim()));
            }
        }
        return out;
    }

    public void rememberProject(Path projectDir) {
        if (projectDir == null) {
            return;
        }
        String d = projectDir.toAbsolutePath().normalize().toString();
        List<String> keep = new ArrayList<>();
        keep.add(d);
        for (Path p : recentProjects()) {
            String s = p.toAbsolutePath().normalize().toString();
            if (!s.equals(d) && keep.size() < 6) {
                keep.add(s);
            }
        }
        prefs.set(PREF_RECENT, String.join("\n", keep));
    }
}
