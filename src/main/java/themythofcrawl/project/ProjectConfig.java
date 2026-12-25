package themythofcrawl.project;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import themythofcrawl.core.Json;
import themythofcrawl.core.SwapList;
import themythofcrawl.core.Text;

/**
 * V_11.4 "Dự án" (du-an.json, next to the account workspaces): the accounts (A = highest, B, C...), the team and
 * their roles (PIC, PIC phụ, Thành viên), the project list decisions (added / removed APIs), the column templates,
 * the workbook sheets and the sync settings. One copy per person (in their own OneDrive); the shared part travels
 * through the team sheet (record "project"), the PIC's / PIC phụ's version wins.
 */
public final class ProjectConfig {

    public enum Role {
        PIC("PIC", "Toàn quyền"),
        DEPUTY("PIC phụ", "Như PIC, trừ xóa dự án / đổi PIC / đổi PIC phụ"),
        MEMBER("Thành viên", "Crawl tài khoản được giao, tạo Q&A");

        public final String label;
        public final String explain;

        Role(String label, String explain) {
            this.label = label;
            this.explain = explain;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum BaselineMode {
        STANDARD("File Excel chuẩn"),
        FROM_A("Dựng từ API tài khoản A đã crawl"),
        BOTH("File chuẩn + API A bắt được mà file chuẩn không có");

        public final String label;

        BaselineMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /**
     * A web account (the login used on the tested website: system, staff, guest...). One column per account. Several
     * people may crawl with the same web account; they are "Thành viên", not accounts.
     *
     * @param aliases other names people typed for the same web account (sys, sys-tem...)
     * @param mergedInto letter this account was merged into ("" = its own column)
     * @param fps identity fingerprints (hash of the logged-in user found in requests), never the user name itself
     */
    public record Account(String letter, String name, String owner, List<String> aliases, String mergedInto, List<String> fps,
                          String createdBy, long createdAt, String mergedBy) {
        public Account {
            letter = Text.nz(letter).trim().toUpperCase(Locale.ROOT);
            name = Text.nz(name).trim();
            owner = Text.nz(owner).trim();
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            mergedInto = Text.nz(mergedInto).trim().toUpperCase(Locale.ROOT);
            fps = fps == null ? List.of() : List.copyOf(fps);
            createdBy = Text.nz(createdBy).trim();
            mergedBy = Text.nz(mergedBy).trim();
        }

        public Account(String letter, String name, String owner) {
            this(letter, name, owner, List.of(), "", List.of(), "", 0L, "");
        }

        /** "A · admin". */
        public String display() {
            return name.isEmpty() || name.equalsIgnoreCase(letter) ? letter : letter + " · " + name;
        }

        public boolean merged() {
            return !mergedInto.isEmpty() && !mergedInto.equals(letter);
        }

        public Account withName(String n) {
            return new Account(letter, n, owner, aliases, mergedInto, fps, createdBy, createdAt, mergedBy);
        }

        public Account withAliases(List<String> a) {
            return new Account(letter, name, owner, a, mergedInto, fps, createdBy, createdAt, mergedBy);
        }

        public Account withMerged(String into, String by) {
            return new Account(letter, name, owner, aliases, into, fps, createdBy, createdAt, by);
        }

        public Account withFps(List<String> f) {
            return new Account(letter, name, owner, aliases, mergedInto, f, createdBy, createdAt, mergedBy);
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("letter", letter);
            m.put("name", name);
            m.put("owner", owner);
            m.put("aliases", new ArrayList<>(aliases));
            m.put("merged_into", mergedInto);
            m.put("merged_by", mergedBy);
            m.put("fps", new ArrayList<>(fps));
            m.put("created_by", createdBy);
            m.put("created_at", createdAt);
            return m;
        }

        public static Account fromMap(Map<String, Object> a) {
            List<String> al = new ArrayList<>();
            for (Object o : Json.list(a, "aliases")) {
                al.add(String.valueOf(o));
            }
            List<String> fp = new ArrayList<>();
            for (Object o : Json.list(a, "fps")) {
                fp.add(String.valueOf(o));
            }
            return new Account(Json.str(a, "letter", ""), Json.str(a, "name", ""), Json.str(a, "owner", ""), al,
                    Json.str(a, "merged_into", ""), fp, Json.str(a, "created_by", ""), Json.num(a, "created_at", 0),
                    Json.str(a, "merged_by", ""));
        }
    }

    /** Letter an account's data shows under (follows merges, A <- B <- C). */
    public String resolve(String letter) {
        String l = Text.nz(letter).trim().toUpperCase(Locale.ROOT);
        java.util.Set<String> seen = new java.util.HashSet<>();
        Account a = account(l);
        while (a != null && a.merged() && seen.add(l)) {
            l = a.mergedInto();
            a = account(l);
        }
        return l;
    }

    /** Accounts that have their own column (not merged into another). */
    public List<Account> activeAccounts() {
        List<Account> out = new ArrayList<>();
        for (Account a : accounts) {
            if (!a.merged()) {
                out.add(a);
            }
        }
        return out;
    }

    /** Replace / add one account (keeps the A, B, C order). */
    public synchronized void putAccount(Account a) {
        for (int i = 0; i < accounts.size(); i++) {
            if (accounts.get(i).letter().equals(a.letter())) {
                accounts.set(i, a);
                return;
            }
        }
        accounts.add(a);
        accounts.sort((x, y) -> x.letter().length() != y.letter().length()
                ? Integer.compare(x.letter().length(), y.letter().length()) : x.letter().compareTo(y.letter()));
    }

    /** V_11.5: the shared web account list ("acct:<letter>" records, anyone may edit) on top of the settings. */
    public synchronized void applyAccountRecords(Map<String, SyncRecord> records) {
        for (SyncRecord r : records.values()) {
            if (SyncRecord.ACCT.equals(r.type()) && !r.deleted()) {
                Account a = Account.fromMap(new LinkedHashMap<>(r.data()));
                if (!a.letter().isEmpty()) {
                    putAccount(a);
                }
            } else if (SyncRecord.ACCT.equals(r.type()) && r.deleted()) {
                String l = r.id().substring(SyncRecord.ACCT.length() + 1);
                accounts.removeIf(x -> x.letter().equals(l));
            }
        }
    }

    /** Letters with a similar name ("system", "sys", "sys-tem", "System"): merge suggestions. */
    public static String norm(String name) {
        return java.text.Normalizer.normalize(Text.nz(name), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }

    public static boolean similar(String a, String b) {
        String x = norm(a);
        String y = norm(b);
        if (x.length() < 2 || y.length() < 2) {
            return false;
        }
        return x.equals(y) || x.length() >= 3 && y.startsWith(x) || y.length() >= 3 && x.startsWith(y);
    }

    public List<String[]> similarPairs() {
        List<String[]> out = new ArrayList<>();
        List<Account> act = activeAccounts();
        for (int i = 0; i < act.size(); i++) {
            for (int j = i + 1; j < act.size(); j++) {
                Account a = act.get(i);
                Account b = act.get(j);
                boolean sim = similar(a.name(), b.name());
                for (String al : b.aliases()) {
                    sim |= similar(a.name(), al);
                }
                for (String al : a.aliases()) {
                    sim |= similar(al, b.name());
                }
                if (sim) {
                    out.add(new String[] {a.letter(), b.letter()});
                }
            }
        }
        return out;
    }

    public record Member(String name, Role role, List<String> accounts, String note) {
        public Member {
            name = Text.nz(name).trim();
            role = role == null ? Role.MEMBER : role;
            accounts = accounts == null ? List.of() : List.copyOf(accounts);
            note = Text.nz(note);
        }
    }

    /** One column of a template: id (see {@link Columns}), shown header, visible. */
    public record Col(String id, String header, boolean visible) {
    }

    public record Profile(String name, List<Col> cols) {
        public Profile {
            cols = List.copyOf(cols);
        }
    }

    /** One API approved into the project list from a crawl ("Chỉ B có" / "Ngoài danh sách"). */
    public record Added(String id, String method, String path, String branch, String host) {
    }

    public String id = "prj-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    public String name = "Dự án";
    public long created = System.currentTimeMillis();
    /** V_16.20: these are read by the page, the sync and the exports at the same time, see {@link SwapList}. */
    public final SwapList<Account> accounts = new SwapList<>();
    public final SwapList<Member> members = new SwapList<>();
    public BaselineMode baseline = BaselineMode.BOTH;
    /** V_16.17: these two are read by the sync thread while the user changes them. */
    public final List<Added> added = new java.util.concurrent.CopyOnWriteArrayList<>();
    public final Set<String> excluded = new java.util.concurrent.CopyOnWriteArraySet<>();
    public final SwapList<Profile> profiles = new SwapList<>();
    public String activeProfile = "Nội bộ";
    public final SwapList<SheetDef> sheets = new SwapList<>();
    /** Excel list (TargetList json) shared with members who joined from another machine. */
    public String targetsJson;
    /** V_16.17: the list was dropped then: one that an account of this machine still has from before does not count. 0 = never. */
    public long noListUntil;
    /** V_16.17: the highest number of a question that was deleted: "Câu 7" is never said of two questions. */
    public int qaTop;
    public long updatedAt;
    public String updatedBy = "";

    // ---- sync (local only: never sent to the team sheet)
    public String sheetUrl = "";
    public String sheetPass = "";
    public int syncSeconds = 12;
    public boolean syncOn = false;
    public String me = "";
    /**
     * V_11.5 (shared, PIC decides): also send each API's request / response (tokens, cookies, passwords masked), role
     * results and the branch tree, so everyone can open teammates' workspaces read-only. Off by default.
     */
    public boolean shareDetails = false;
    /** V_11.6: only the PIC may change people's names (default: everyone renames themself, the PIC anyone). */
    public boolean renameByPicOnly = false;
    /** V_16.16 (D): numbers are typed by a person; false = a new API takes the next one by itself. */
    public boolean sttByHand = false;
    /** V_16.16 (D): since when the numbers given so far do not change any more (sent to the client), 0 = open. */
    public long sttLockedAt = 0;
    /** V_16.16 (D): who locked them. */
    public String sttLockedBy = "";
    /** V_11.6: old name (lower case) -> new name, from the team's rename records (not saved: rebuilt from them). */
    private volatile Map<String, String> renames = Map.of();

    public ProjectConfig() {
        profiles.addAll(Columns.presets());
        sheets.addAll(SheetDef.defaults());
    }

    // ------------------------------------------------------------------ accounts / members
    public Account account(String letter) {
        for (Account a : accounts) {
            if (a.letter().equalsIgnoreCase(letter)) {
                return a;
            }
        }
        return null;
    }

    public String accountDisplay(String letter) {
        Account a = account(resolve(letter));
        return a == null ? letter : a.display();
    }

    /** Next free letter: A, B, ... Z, then AA... */
    public String nextLetter() {
        return nextLetter(Set.of());
    }

    /** @param taken letters that folders of this computer have */
    public String nextLetter(Set<String> taken) {
        Set<String> used = new LinkedHashSet<>(taken);
        for (Account a : accounts) {
            used.add(a.letter());
        }
        for (int i = 0; i < 26 * 27; i++) {
            String l = i < 26 ? String.valueOf((char) ('A' + i)) : String.valueOf((char) ('A' + i / 26 - 1)) + (char) ('A' + i % 26);
            if (!used.contains(l)) {
                return l;
            }
        }
        return "Z" + accounts.size();
    }

    public synchronized Account ensureAccount(String letter, String name) {
        Account a = account(letter);
        if (a == null) {
            a = new Account(letter, name, "");
            accounts.add(a);
            accounts.sort((x, y) -> x.letter().length() != y.letter().length()
                    ? Integer.compare(x.letter().length(), y.letter().length()) : x.letter().compareTo(y.letter()));
        } else if (a.name().isEmpty() && !Text.blank(name)) {
            accounts.set(accounts.indexOf(a), a.withName(name));
            a = account(letter);
        }
        return a;
    }

    /** An account nobody is named for yet is the one of {@code who}. */
    public synchronized void own(Account a, String who) {
        int i = accounts.indexOf(a);
        if (i >= 0 && a.owner().isEmpty() && !who.isEmpty()) {
            accounts.set(i, new Account(a.letter(), a.name(), who, a.aliases(), a.mergedInto(), a.fps(), a.createdBy().isEmpty() ? who : a.createdBy(), a.createdAt(), a.mergedBy()));
        }
    }

    public Member member(String who) {
        String w = canonical(who);
        for (Member m : members) {
            if (canonical(m.name()).equalsIgnoreCase(w)) {
                return m;
            }
        }
        return null;
    }

    /** V_11.6: the current name of a person (follows renames: an -> An Nguyễn -> An N.). */
    public String canonical(String name) {
        String n = Text.nz(name).trim();
        for (int i = 0; i < 12 && !n.isEmpty(); i++) {
            String to = renames.get(n.toLowerCase(java.util.Locale.ROOT));
            if (to == null || to.equalsIgnoreCase(n)) {
                break;
            }
            n = to;
        }
        return n;
    }

    /** Somebody has another name now. */
    public boolean renamed() {
        return !renames.isEmpty();
    }

    /** V_11.6: rebuilds {@link #renames} from the rename records (oldest first, so the last rename wins). */
    public void applyRenameRecords(Map<String, SyncRecord> records) {
        List<SyncRecord> rs = new ArrayList<>();
        for (SyncRecord r : records.values()) {
            if (SyncRecord.RENAME.equals(r.type()) && !r.deleted()) {
                rs.add(r);
            }
        }
        rs.sort(java.util.Comparator.comparingLong(SyncRecord::at));
        Map<String, String> renames = new LinkedHashMap<>();
        for (SyncRecord r : rs) {
            String from = r.str("from").trim();
            String to = r.str("to").trim();
            if (!from.isEmpty() && !to.isEmpty() && !from.equalsIgnoreCase(to)) {
                renames.remove(to.toLowerCase(java.util.Locale.ROOT));   // a later rename back undoes the loop
                renames.put(from.toLowerCase(java.util.Locale.ROOT), to);
            }
        }
        this.renames = renames;
    }

    /** V_11.6: may {@code who} rename {@code target}? */
    public boolean canRename(String who, String target) {
        if (isPic(who)) {
            return true;
        }
        return !renameByPicOnly && canonical(who).equalsIgnoreCase(canonical(target));
    }

    public Role roleOf(String who) {
        Member m = member(who);
        if (m != null) {
            return m.role();
        }
        // A project nobody manages yet: whoever has it is its PIC.
        return members.stream().noneMatch(x -> x.role() == Role.PIC) ? Role.PIC : Role.MEMBER;
    }

    /** PIC or PIC phụ: project list, columns, sheets, conflicts, publishing, client rounds, restore. */
    public boolean canManage(String who) {
        Role r = roleOf(who);
        return r == Role.PIC || r == Role.DEPUTY;
    }

    public boolean isPic(String who) {
        return roleOf(who) == Role.PIC;
    }

    public String pic() {
        for (Member m : members) {
            if (m.role() == Role.PIC) {
                return m.name();
            }
        }
        return "";
    }

    /** These people and nobody else. Never without a PIC in between: whoever is asked about then would be one. */
    public synchronized void members(List<Member> l) {
        ProjectConfig c = new ProjectConfig();
        l.forEach(c::putMember);
        members.swap(c.members);
    }

    public synchronized void putMember(Member m) {
        Member old = member(m.name());
        if (old != null) {
            members.set(members.indexOf(old), m);
        } else {
            members.add(m);
        }
        if (m.role() == Role.PIC) {
            for (int i = 0; i < members.size(); i++) {
                Member x = members.get(i);
                if (x != m && x.role() == Role.PIC && !x.name().equalsIgnoreCase(m.name())) {
                    members.set(i, new Member(x.name(), Role.DEPUTY, x.accounts(), x.note()));
                }
            }
        }
    }

    /** PIC phụ takes over (the PIC left / is away); the old PIC becomes PIC phụ. */
    public boolean takeOverPic(String deputy) {
        Member d = member(deputy);
        if (d == null || d.role() != Role.DEPUTY) {
            return false;
        }
        putMember(new Member(d.name(), Role.PIC, d.accounts(), d.note()));
        return true;
    }

    public Profile profile(String name) {
        for (Profile p : profiles) {
            if (p.name().equalsIgnoreCase(Text.nz(name))) {
                return p;
            }
        }
        return profiles.isEmpty() ? Columns.presets().get(0) : profiles.get(0);
    }

    public synchronized void putProfile(Profile p) {
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).name().equalsIgnoreCase(p.name())) {
                profiles.set(i, p);
                return;
            }
        }
        profiles.add(p);
    }

    public SheetDef sheet(String id) {
        for (SheetDef s : sheets) {
            if (s.id().equals(id)) {
                return s;
            }
        }
        return null;
    }

    public void touch(String who) {
        updatedAt = System.currentTimeMillis();
        updatedBy = Text.nz(who);
    }

    // ------------------------------------------------------------------ json
    /** @param shared true = the part sent to the team (no sheet URL / passcode / local identity) */
    public Map<String, Object> toMap(boolean shared) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 1);
        m.put("id", id);
        m.put("name", name);
        m.put("created", created);
        List<Object> acc = new ArrayList<>();
        for (Account a : accounts) {
            acc.add(a.toMap());
        }
        m.put("accounts", acc);
        List<Object> mem = new ArrayList<>();
        for (Member x : members) {
            mem.add(Map.of("name", x.name(), "role", x.role().name(), "accounts", new ArrayList<>(x.accounts()), "note", x.note()));
        }
        m.put("members", mem);
        m.put("baseline", baseline.name());
        List<Object> add = new ArrayList<>();
        for (Added a : added) {
            add.add(Map.of("id", a.id(), "method", Text.nz(a.method()), "path", Text.nz(a.path()), "branch", Text.nz(a.branch()),
                    "host", Text.nz(a.host())));
        }
        m.put("added", add);
        m.put("excluded", new ArrayList<>(excluded));
        List<Object> pf = new ArrayList<>();
        for (Profile p : profiles) {
            List<Object> cols = new ArrayList<>();
            for (Col c : p.cols()) {
                cols.add(Map.of("id", c.id(), "header", Text.nz(c.header()), "visible", c.visible()));
            }
            pf.add(Map.of("name", p.name(), "cols", cols));
        }
        m.put("profiles", pf);
        m.put("active_profile", activeProfile);
        List<Object> sh = new ArrayList<>();
        for (SheetDef s : sheets) {
            sh.add(s.toMap());
        }
        m.put("sheets", sh);
        if (targetsJson != null) {
            m.put("targets", targetsJson);
        }
        if (noListUntil > 0) {
            m.put("no_list_until", noListUntil);
        }
        if (qaTop > 0) {
            m.put("qa_top", qaTop);
        }
        m.put("share_details", shareDetails);
        m.put("rename_pic_only", renameByPicOnly);
        m.put("stt_by_hand", sttByHand);
        m.put("stt_locked_at", sttLockedAt);
        m.put("stt_locked_by", sttLockedBy);
        m.put("updated_at", updatedAt);
        m.put("updated_by", updatedBy);
        if (!shared) {
            Map<String, Object> sync = new LinkedHashMap<>();
            sync.put("url", sheetUrl);
            sync.put("pass", sheetPass);
            sync.put("seconds", syncSeconds);
            sync.put("on", syncOn);
            sync.put("me", me);
            m.put("sync", sync);
        }
        return m;
    }

    public String toJson() {
        return Json.pretty(toMap(false));
    }

    @SuppressWarnings("unchecked")
    public static ProjectConfig fromMap(Map<String, Object> m) {
        ProjectConfig c = new ProjectConfig();
        c.applyShared(m);
        Map<String, Object> sync = Json.obj(m, "sync");
        c.sheetUrl = Json.str(sync, "url", "");
        c.sheetPass = Json.str(sync, "pass", "");
        c.syncSeconds = (int) Math.max(8, Json.num(sync, "seconds", 12));
        c.syncOn = Json.bool(sync, "on", false);
        c.me = Json.str(sync, "me", "");
        return c;
    }

    /** Replaces the shared part (accounts, members, list decisions, columns, sheets) with the team's version. */
    @SuppressWarnings("unchecked")
    public synchronized void applyShared(Map<String, Object> m) {
        id = Json.str(m, "id", id);
        name = Json.str(m, "name", name);
        created = Json.num(m, "created", created);
        List<Account> accounts = new ArrayList<>();
        for (Object o : Json.list(m, "accounts")) {
            if (o instanceof Map<?, ?> am) {
                accounts.add(Account.fromMap((Map<String, Object>) am));
            }
        }
        this.accounts.swap(accounts);
        List<Member> members = new ArrayList<>();
        for (Object o : Json.list(m, "members")) {
            if (o instanceof Map<?, ?> mm) {
                Map<String, Object> x = (Map<String, Object>) mm;
                Role r;
                try {
                    r = Role.valueOf(Json.str(x, "role", "MEMBER"));
                } catch (RuntimeException e) {
                    r = Role.MEMBER;
                }
                List<String> acc = new ArrayList<>();
                for (Object a : Json.list(x, "accounts")) {
                    acc.add(String.valueOf(a));
                }
                members.add(new Member(Json.str(x, "name", ""), r, acc, Json.str(x, "note", "")));
            }
        }
        this.members.swap(members);
        try {
            baseline = BaselineMode.valueOf(Json.str(m, "baseline", baseline.name()));
        } catch (RuntimeException ignored) {
            baseline = BaselineMode.BOTH;
        }
        added.clear();
        for (Object o : Json.list(m, "added")) {
            if (o instanceof Map<?, ?> am) {
                Map<String, Object> a = (Map<String, Object>) am;
                added.add(new Added(Json.str(a, "id", ""), Json.str(a, "method", ""), Json.str(a, "path", ""),
                        Json.str(a, "branch", ""), Json.str(a, "host", "")));
            }
        }
        excluded.clear();
        for (Object o : Json.list(m, "excluded")) {
            excluded.add(String.valueOf(o));
        }
        List<Object> pf = Json.list(m, "profiles");
        if (!pf.isEmpty()) {
            List<Profile> profiles = new ArrayList<>();
            for (Object o : pf) {
                if (o instanceof Map<?, ?> pm) {
                    Map<String, Object> p = (Map<String, Object>) pm;
                    List<Col> cols = new ArrayList<>();
                    for (Object co : Json.list(p, "cols")) {
                        if (co instanceof Map<?, ?> cm) {
                            Map<String, Object> cc = (Map<String, Object>) cm;
                            cols.add(new Col(Json.str(cc, "id", ""), Json.str(cc, "header", ""), Json.bool(cc, "visible", true)));
                        }
                    }
                    for (String id : Columns.ALL) {
                        if (cols.stream().noneMatch(c -> c.id().equals(id))) {
                            cols.add(new Col(id, "", false));   // columns added in a later version: available, hidden
                        }
                    }
                    profiles.add(new Profile(Json.str(p, "name", "Mẫu"), cols));
                }
            }
            this.profiles.swap(profiles);
        }
        activeProfile = Json.str(m, "active_profile", activeProfile);
        List<Object> sh = Json.list(m, "sheets");
        if (!sh.isEmpty()) {
            List<SheetDef> sheets = new ArrayList<>();
            for (Object o : sh) {
                if (o instanceof Map<?, ?> sm) {
                    SheetDef d = SheetDef.fromMap((Map<String, Object>) sm);
                    if (d != null) {
                        sheets.add(d);
                    }
                }
            }
            this.sheets.swap(sheets);
        }
        Object t = m.get("targets");
        if (t instanceof String ts && !ts.isBlank()) {
            targetsJson = ts;
        }
        noListUntil = Json.num(m, "no_list_until", noListUntil);
        qaTop = Math.max(qaTop, (int) Json.num(m, "qa_top", 0));
        shareDetails = Json.bool(m, "share_details", shareDetails);
        renameByPicOnly = Json.bool(m, "rename_pic_only", renameByPicOnly);
        sttByHand = Json.bool(m, "stt_by_hand", sttByHand);
        sttLockedAt = Json.num(m, "stt_locked_at", sttLockedAt);
        sttLockedBy = Json.str(m, "stt_locked_by", sttLockedBy);
        updatedAt = Json.num(m, "updated_at", updatedAt);
        updatedBy = Json.str(m, "updated_by", updatedBy);
    }

    public static ProjectConfig fromJson(String json) {
        if (json == null || json.isBlank()) {
            return new ProjectConfig();
        }
        try {
            return fromMap(Json.parseObject(json));
        } catch (RuntimeException e) {
            return new ProjectConfig();
        }
    }
}
