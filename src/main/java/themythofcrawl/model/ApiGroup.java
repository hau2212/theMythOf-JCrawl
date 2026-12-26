package themythofcrawl.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;

/**
 * One captured API: the original request / response of the crawl account plus one virtual row per
 * role, where it sits in the branch tree, and its placement state (pending, duplicate copy, hidden).
 */
public final class ApiGroup {
    private final int gid;
    private volatile Service service;
    private volatile String method;
    private volatile String path;
    private volatile String url;
    private final String source;
    private final String created;
    private final long createdMillis;
    private volatile int branchId;
    private volatile String branch;
    private volatile String capturedAtBranch;
    private volatile Blob origRequest;
    private volatile Blob origResponse;
    private volatile Integer origStatus;
    private volatile Integer origLength;
    /**
     * The first 2xx exchange of this API, never replaced by a later answer (V_16.13: saved in the workspace).
     * {@code firstOkOwnFiles} false = it still is the current request / response, true = it has its own copy.
     */
    private volatile Exchange firstOk;
    private volatile boolean firstOkOwnFiles;
    /** V_16.13: what really produced {@link #origResponse}, when that is not {@link #origRequest} (edited since, ID swapped). */
    private volatile Exchange exchange;
    private final List<ApiVersion> versions = new ArrayList<>();
    private int nextVersionId = 1;
    // Cấu hình xử lý Action riêng cho từng API (có thể đổi bất kỳ lúc nào sau khi bắt)
    private volatile ActionEngine.ActionMode actionModeOverride;
    /** V_16.22: "POST host /path" of the API that makes what this one uses up, when it was chosen by hand; "" = JCrawl looks for it. */
    private volatile String maker = "";
    /** V_16.22: where the answer of this API names what it just made ("$.data.id"); "" = JCrawl finds it. */
    private volatile String newIdAt = "";
    private volatile boolean heldAtProxy;
    private volatile String activeIdNote;
    private final RoleResult origResult;
    private volatile List<RoleResult> results = List.of();
    private volatile TargetEntry target;
    private final Map<String, Boolean> roleOverrides = new LinkedHashMap<>();
    private final LinkedHashSet<String> tags = new LinkedHashSet<>();
    /** V_8.2: bugs marked on this API ("Lỗi"). */
    private final java.util.ArrayList<BugMark> bugs = new java.util.ArrayList<>();
    /** V_7.0: roles whose own UI reached this endpoint while crawling ("Thấy bởi"). */
    private final LinkedHashSet<String> seenBy = new LinkedHashSet<>();
    private volatile boolean suspectedRefresh;
    private volatile String triggeredByAction;
    private volatile Integer copyStt;
    private volatile String copiedLabel;
    private volatile String bookKey;
    private volatile String dedupKey;
    /** V_16.14: what the address is asked to do ("mutation doiTen"), "" for most APIs. */
    private volatile String op = "";
    /** V_16.14: every address of this API that was called, its own first (as long as it was captured by V_16.14 or later). */
    private final java.util.LinkedHashMap<String, CallSeen> calls = new java.util.LinkedHashMap<>();
    private volatile int moreCalls;
    /** V_16.14: the API whose line this one was put into, 0 = it has a line of its own; and what it gave that line. */
    private volatile int foldedInto;
    private volatile List<String> foldedGave = List.of();
    private volatile boolean pending;
    private volatile boolean dupPending;
    private volatile int dupNo = 1;
    private volatile int dupTotal = 1;
    private volatile boolean hidden;
    private volatile boolean bare;
    private volatile PlaceHint placeHint;
    private final List<String> placeHistory = new ArrayList<>();
    private volatile AuditLevel auditLevel;
    private volatile String auditSummary;
    private int nextResultId = 1;

    public ApiGroup(int gid, Service service, String method, String path, String url, String source,
                    int branchId, String branch, Blob origRequest, Blob origResponse, String created, long createdMillis) {
        this.gid = gid;
        this.service = service;
        this.method = Text.nz(method);
        this.path = Text.nz(path);
        this.url = Text.nz(url);
        this.source = Text.nz(source);
        this.branchId = branchId;
        this.branch = Text.blank(branch) ? "Chức năng " + branchId : branch.trim();
        this.origRequest = origRequest;
        this.origResponse = origResponse;
        this.created = created == null ? Clock.hms() : created;
        this.createdMillis = createdMillis;
        this.origResult = new RoleResult(Role.ORIGINAL_LABEL, Role.ORIGINAL_PROFILE_NAME, -1, true, false, List.of());
        this.origResult.setState(origResponse != null ? ResultState.ORIGIN : ResultState.NOT_SENT);
    }

    public int gid() { return gid; }
    public Service service() { return service; }
    public void setService(Service svc) { if (svc != null) this.service = svc; }
    public String host() { return service.host(); }
    public int port() { return service.port(); }
    public String protocol() { return service.protocol(); }
    public String method() { return method; }
    public void setMethod(String method) { if (method != null && !method.isBlank()) this.method = method.trim().toUpperCase(java.util.Locale.ROOT); }
    public String path() { return path; }
    public String url() { return url; }

    public void setPathAndUrl(String newPath, String newUrl) {
        if (newPath != null && !newPath.isBlank()) this.path = newPath;
        if (newUrl != null && !newUrl.isBlank()) this.url = newUrl;
    }

    public String source() { return source; }
    public String created() { return created; }
    public long createdMillis() { return createdMillis; }
    public int branchId() { return branchId; }
    public String branch() { return branch; }

    public void setBranch(int id, String name) {
        branchId = id;
        branch = name;
    }

    public Blob origRequest() { return origRequest; }

    // V_9.3.1: the request as first captured, kept the first time the user edits the crawl account's request
    private volatile Blob capturedRequest;
    private volatile Service capturedService;
    public Blob capturedRequest() { return capturedRequest; }
    public Service capturedService() { return capturedService; }
    public void setCaptured(Blob request, Service svc) { capturedRequest = request; capturedService = svc; }
    public boolean originalEdited() { return capturedRequest != null; }
    public Blob origResponse() { return origResponse; }

    public void setOriginal(Blob req, Blob resp) {
        origRequest = req;
        origResponse = resp;
    }

    public Integer origStatus() { return origStatus; }
    public Integer origLength() { return origLength; }

    public void setOrigMeta(Integer status, Integer length) {
        origStatus = status;
        origLength = length;
        if (firstOk == null) {
            Exchange now = exchange();
            if (now.ok()) {
                setFirstOk(now, false);
            }
        }
    }

    public Exchange firstOk() { return firstOk; }
    public boolean firstOkOwnFiles() { return firstOkOwnFiles; }

    public void setFirstOk(Exchange x, boolean ownFiles) {
        if (x == null || x.ok()) {
            firstOk = x;
            firstOkOwnFiles = x != null && ownFiles;
        }
    }

    public boolean hasFirstOkSnapshot() {
        return firstOk != null;
    }

    public Blob firstOkRequest() { Exchange x = firstOk; return x == null ? null : x.request(); }
    public Blob firstOkResponse() { Exchange x = firstOk; return x == null ? null : x.response(); }
    public Integer firstOkStatus() { Exchange x = firstOk; return x == null ? null : x.status(); }
    public Integer firstOkLength() { Exchange x = firstOk; return x == null ? null : x.length(); }
    /** The current exchange: the response shown for this API and the request that got it. */
    public Exchange exchange() {
        Exchange x = exchange;
        return x != null && x.response() == origResponse ? x
                : new Exchange(service, method, path, origRequest, origResponse, origStatus, origLength, createdMillis, null);
    }

    /** Null = the current response was got by {@link #origRequest} at capture time. */
    public Exchange ownExchange() {
        Exchange x = exchange;
        return x != null && x.response() == origResponse ? x : null;
    }

    public void setExchange(Exchange x) { exchange = x; }

    public boolean currentOk() {
        return origResponse != null && origStatus != null && origStatus >= 200 && origStatus < 300;
    }

    /**
     * G5: the stored exchange "Đẩy" takes: the current one when it is 2xx, else the kept 2xx, else the current one (then it is
     * not chosen by itself). Null when no response was ever stored.
     */
    public Exchange exchangeToPush() {
        Exchange now = exchange();
        if (now.ok()) {
            return now;
        }
        Exchange ok = firstOk;
        return ok != null ? ok : now.response() != null ? now : null;
    }

    /**
     * "Còn bản 200": what is shown is not 2xx, but the crawl account had a 2xx before it and that one is still kept. A 302
     * counts too (session expired). An API that answered 302 or 403 from the start is not one of these.
     */
    public boolean recoverableOk() {
        Exchange ok = firstOk;
        if (ok == null || ok.by() != null || currentOk()) {
            return false;
        }
        Exchange now = exchange();
        return now.response() == null || now.timeMs() == 0 || ok.timeMs() <= now.timeMs();
    }

    /** Length role answers are compared with: the crawl account's latest good answer. */
    public Integer baseLength() {
        Integer st = origResult.status();
        return origResult.responseBlob() != null && st != null && st >= 200 && st < 300 && origResult.length() != null
                ? origResult.length() : origLength;
    }

    /** Replaced exchanges, oldest first. */
    public synchronized List<ApiVersion> versions() {
        return List.copyOf(versions);
    }

    public synchronized int nextVersionId() {
        return nextVersionId++;
    }

    public synchronized void addVersion(ApiVersion v) {
        versions.add(v);
        nextVersionId = Math.max(nextVersionId, v.id() + 1);
    }

    /** V_16.21: the same ones in the same order, with another name on some of them. */
    public synchronized void setVersions(List<ApiVersion> same) {
        versions.clear();
        versions.addAll(same);
    }

    public synchronized boolean removeVersion(int id) {
        return versions.removeIf(v -> v.id() == id);
    }

    public ActionEngine.ActionMode actionModeOverride() { return actionModeOverride; }
    public void setActionModeOverride(ActionEngine.ActionMode mode) { this.actionModeOverride = mode; }

    public String maker() { return maker; }
    public void setMaker(String key) { this.maker = key == null ? "" : key.trim(); }

    public String newIdAt() { return newIdAt; }
    public void setNewIdAt(String expr) { this.newIdAt = expr == null ? "" : expr.trim(); }

    public boolean heldAtProxy() { return heldAtProxy; }
    public void setHeldAtProxy(boolean held) { this.heldAtProxy = held; }

    public String activeIdNote() { return activeIdNote; }
    public void setActiveIdNote(String note) { this.activeIdNote = note; }

    public RoleResult origResult() { return origResult; }
    public List<RoleResult> results() { return results; }
    public void setResults(List<RoleResult> r) { results = List.copyOf(r); }

    /** [API gốc] + roles. */
    public List<RoleResult> entries() {
        List<RoleResult> out = new ArrayList<>(results.size() + 1);
        out.add(origResult);
        out.addAll(results);
        return out;
    }

    public TargetEntry target() { return target; }
    public void setTarget(TargetEntry t) { target = t; }

    public synchronized Map<String, Boolean> roleOverrides() {
        return new LinkedHashMap<>(roleOverrides);
    }

    public synchronized void setRoleOverride(String role, Boolean on) {
        if (on == null) {
            roleOverrides.remove(role);
        } else {
            roleOverrides.put(role, on);
        }
    }

    public synchronized void clearRoleOverrides() {
        roleOverrides.clear();
    }

    public String capturedAtBranch() {
        return capturedAtBranch != null ? capturedAtBranch : branch;
    }

    public void setCapturedAtBranch(String b) {
        this.capturedAtBranch = b;
    }

    public synchronized java.util.List<BugMark> bugs() {
        return java.util.List.copyOf(bugs);
    }

    public synchronized int openBugCount() {
        int n = 0;
        for (BugMark b : bugs) {
            if (b.status().open()) {
                n++;
            }
        }
        return n;
    }

    /** Adds or replaces (same id) a bug mark. */
    public synchronized void putBug(BugMark b) {
        if (b == null) {
            return;
        }
        for (int i = 0; i < bugs.size(); i++) {
            if (bugs.get(i).id().equals(b.id())) {
                bugs.set(i, b);
                return;
            }
        }
        bugs.add(b);
    }

    public synchronized boolean removeBug(String bugId) {
        return bugs.removeIf(b -> b.id().equals(bugId));
    }

    // V_10.4: questions / notes (Q&A, Info) with screenshots
    private final java.util.ArrayList<QaItem> qa = new java.util.ArrayList<>();

    public synchronized java.util.List<QaItem> qa() {
        return java.util.List.copyOf(qa);
    }

    public synchronized void putQa(QaItem q) {
        if (q == null) {
            return;
        }
        for (int i = 0; i < qa.size(); i++) {
            if (qa.get(i).id().equals(q.id())) {
                qa.set(i, q);
                return;
            }
        }
        qa.add(q);
    }

    public synchronized boolean removeQa(String id) {
        return qa.removeIf(q -> q.id().equals(id));
    }

    public synchronized boolean hasQa(QaItem.Kind kind) {
        return qa.stream().anyMatch(q -> q.kind() == kind && q.status() != QaItem.Status.CLOSED);
    }

    public synchronized Set<String> seenBy() {
        return new LinkedHashSet<>(seenBy);
    }

    public synchronized boolean seenBy(String role) {
        return role != null && seenBy.contains(role);
    }

    /** Records that {@code role} reached this endpoint through its own UI; true when new. */
    public synchronized boolean addSeenBy(String role) {
        return !Text.blank(role) && seenBy.add(role.trim());
    }

    public synchronized void setSeenBy(Collection<String> roles) {
        seenBy.clear();
        if (roles != null) {
            for (String r : roles) {
                if (!Text.blank(r)) {
                    seenBy.add(r.trim());
                }
            }
        }
    }

    public synchronized Set<String> tags() {
        return new LinkedHashSet<>(tags);
    }

    public synchronized boolean hasTag(String tagId) {
        return tagId != null && tags.contains(ApiTagCatalog.normalizeId(tagId));
    }

    public synchronized boolean addTag(String tagId) {
        if (Text.blank(tagId)) {
            return false;
        }
        return tags.add(ApiTagCatalog.normalizeId(tagId));
    }

    public synchronized boolean removeTag(String tagId) {
        if (Text.blank(tagId)) {
            return false;
        }
        return tags.remove(ApiTagCatalog.normalizeId(tagId));
    }

    /** V_16.13 (R4): ids of the computers that captured this API or worked on it, the capturing one first. */
    private final LinkedHashSet<String> machines = new LinkedHashSet<>();

    public synchronized Set<String> machines() {
        return new LinkedHashSet<>(machines);
    }

    public synchronized void addMachine(String id) {
        if (!Text.blank(id)) {
            machines.add(id);
        }
    }

    /** V_16.13 (P3): what a merge decided for the user and should be looked at ("Khác nhau khi gộp"). */
    private volatile List<MergeNote> mergeNotes = List.of();

    public List<MergeNote> mergeNotes() { return mergeNotes; }
    public void setMergeNotes(List<MergeNote> notes) { mergeNotes = notes == null ? List.of() : List.copyOf(notes); }

    public boolean suspectedRefresh() { return suspectedRefresh; }
    public void setSuspectedRefresh(boolean s) { suspectedRefresh = s; }
    public String triggeredByAction() { return triggeredByAction; }
    public void setTriggeredByAction(String a) { triggeredByAction = a; }

    public Integer copyStt() { return copyStt; }
    public void setCopyStt(Integer n) { copyStt = n; }
    public String copiedLabel() { return copiedLabel; }
    public void setCopiedLabel(String s) { copiedLabel = s; }
    public String bookKey() { return bookKey; }
    public void setBookKey(String k) { bookKey = k; }
    public String op() { return op; }
    public void setOp(String o) { op = Text.nz(o); }

    public List<CallSeen> calls() {
        synchronized (calls) {
            return List.copyOf(calls.values());
        }
    }

    /** V_16.14: what a list shows: the template when this line stands for several addresses, else the path as it was called. */
    public String shownPath() {
        String k = bookKey;
        synchronized (calls) {
            java.util.Iterator<CallSeen> it = calls.values().iterator();
            String first = it.hasNext() ? Text.stripQuery(it.next().path()) : null;
            boolean many = false;
            while (!many && it.hasNext()) {
                many = !Text.stripQuery(it.next().path()).equals(first);
            }
            if (!many || k == null) {
                return path();
            }
        }
        String t = Text.stripQuery(themythofcrawl.core.ApiIndex.template(k));
        return t.contains("{") ? t : path();
    }

    /** The text (lower case) is in the path, in the template or in another address this line stands for. */
    public boolean calledAs(String text) {
        if (Text.nz(path()).toLowerCase(java.util.Locale.ROOT).contains(text) || shownPath().toLowerCase(java.util.Locale.ROOT).contains(text)) {
            return true;
        }
        synchronized (calls) {
            return calls.values().stream().anyMatch(c -> c.path().toLowerCase(java.util.Locale.ROOT).contains(text));
        }
    }

    public CallSeen callOf(String id) {
        synchronized (calls) {
            return calls.get(id);
        }
    }

    /** Remembers a call. False when it was known, or when there are too many to keep each one ({@link #moreCalls}). */
    public boolean addCall(CallSeen c) {
        synchronized (calls) {
            CallSeen had = calls.get(c.id());
            if (had == null && calls.size() >= MAX_CALLS) {
                moreCalls++;
                return false;
            }
            calls.put(c.id(), had == null ? c : had.again(c));
            return had == null;
        }
    }

    public CallSeen removeCall(String id) {
        synchronized (calls) {
            return calls.remove(id);
        }
    }

    public static final int MAX_CALLS = 200;

    /** Calls with a value of their own that found no room. */
    public int moreCalls() { return moreCalls; }
    public void setMoreCalls(int n) { moreCalls = n; }

    public int foldedInto() { return foldedInto; }
    public List<String> foldedGave() { return foldedGave; }

    public void setFolded(int into, List<String> gave) {
        foldedInto = into;
        foldedGave = into == 0 ? List.of() : List.copyOf(gave);
    }

    public String dedupKey() { return dedupKey; }
    public void setDedupKey(String k) { dedupKey = k; }
    public boolean pending() { return pending; }
    public void setPending(boolean p) { pending = p; }
    public boolean dupPending() { return dupPending; }
    public void setDupPending(boolean p) { dupPending = p; }
    public int dupNo() { return dupNo; }
    public void setDupNo(int n) { dupNo = n; }
    public int dupTotal() { return dupTotal; }
    public void setDupTotal(int n) { dupTotal = n; }
    /**
     * V_16.16 (R5): the messages stayed on the other computer ("gói nhẹ"). {@link #origRequest} is only the request line then: it is
     * never sent and never given to anyone, until this computer has a request of its own.
     */
    public boolean bare() { return bare; }

    public void setBare(boolean b) { bare = b; }

    public boolean hidden() { return hidden; }
    public void setHidden(boolean h) { hidden = h; }
    public PlaceHint placeHint() { return placeHint; }
    public void setPlaceHint(PlaceHint h) { placeHint = h; }

    public synchronized List<String> placeHistory() {
        return new ArrayList<>(placeHistory);
    }

    public synchronized void pushPlace(String previous) {
        placeHistory.add(previous);
        while (placeHistory.size() > 30) {
            placeHistory.remove(0);
        }
    }

    public synchronized void setPlaceHistory(List<String> now) {
        placeHistory.clear();
        placeHistory.addAll(now);
    }

    public synchronized String popPlace() {
        return placeHistory.isEmpty() ? null : placeHistory.remove(placeHistory.size() - 1);
    }

    public synchronized int nextResultId() {
        return nextResultId++;
    }

    public synchronized void seenResultId(int id) {
        nextResultId = Math.max(nextResultId, id + 1);
    }

    public AuditLevel auditLevel() { return auditLevel; }
    public String auditSummary() { return auditSummary; }

    public void setAudit(AuditLevel level, String summary) {
        auditLevel = level;
        auditSummary = summary;
    }

    public String endpoint() {
        return method + " " + Text.stripQuery(path);
    }
}
