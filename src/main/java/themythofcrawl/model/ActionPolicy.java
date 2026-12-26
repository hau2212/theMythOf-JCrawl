package themythofcrawl.model;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ApiIndex;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.Json;
import themythofcrawl.core.Text;
import themythofcrawl.excel.PathMatch;

/**
 * Unified Action &amp; Proxy Control Policy (V_3.4_beta).
 * <p>
 * Replaces fragmented state (global hold toggle, per-branch wait, per-endpoint hold/wait,
 * proactive intercept rules, per-API action mode overrides) with a single auditable,
 * deterministic policy entity supporting full CRUD, timestamps, hit tracking, and 5 scopes:
 * {@link ScopeType#GLOBAL}, {@link ScopeType#BRANCH}, {@link ScopeType#PATH_PATTERN},
 * {@link ScopeType#API_EXACT}, and {@link ScopeType#METHOD_MATRIX}.
 */
public final class ActionPolicy {

    public static final List<String> ALL_METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");
    public static final String DEFAULT_SPOOF_BODY = "{\"status\":\"held_by_jcrawl\",\"ok\":true,\"server_id\":\"kept\"}";
    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss dd/MM").withZone(ZoneId.systemDefault());

    public enum ScopeType {
        GLOBAL("Toàn cục", "Áp dụng cho toàn bộ Request / API trong Extension", 4),
        METHOD_MATRIX("Nhóm Method", "Áp dụng theo tổ hợp HTTP Method trên mọi đường dẫn", 3),
        BRANCH("Nhánh cây", "Áp dụng cho 1 hoặc nhiều Nhánh cây (có thể gồm nhánh con)", 2),
        PATH_PATTERN("Đường dẫn / Pattern", "Khớp theo Path (Exact / Prefix / Wildcard / Template {id} / Regex)", 1),
        API_EXACT("API cụ thể", "Chỉ áp dụng cho đúng API / endpoint đã chọn", 0);

        public final String label;
        public final String description;
        /** Lower specificity rank wins when two policies share the same priority. */
        public final int specificityRank;

        ScopeType(String label, String description, int specificityRank) {
            this.label = label;
            this.description = description;
            this.specificityRank = specificityRank;
        }

        public static ScopeType parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return PATH_PATTERN;
            }
            for (ScopeType s : values()) {
                if (s.name().equalsIgnoreCase(raw.trim())) {
                    return s;
                }
            }
            return PATH_PATTERN;
        }
    }

    public enum Stage {
        PROXY_GATE("Cổng Proxy", "Đánh giá trước khi request rời Burp Proxy lên Server"),
        REPLAY_EXEC("Gửi / Replay", "Áp dụng khi bấm Gửi hoặc Gửi lại trong Extension"),
        BOTH("Cả Proxy & Replay", "Áp dụng đồng thời tại Cổng Proxy và lúc Gửi lại");

        public final String label;
        public final String description;

        Stage(String label, String description) {
            this.label = label;
            this.description = description;
        }

        public boolean appliesToProxy() {
            return this == PROXY_GATE || this == BOTH;
        }

        public boolean appliesToReplay() {
            return this == REPLAY_EXEC || this == BOTH;
        }

        public static Stage parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return PROXY_GATE;
            }
            for (Stage s : values()) {
                if (s.name().equalsIgnoreCase(raw.trim())) {
                    return s;
                }
            }
            return PROXY_GATE;
        }
    }

    public enum ProxyEffect {
        PASS_NONE("Không chặn", "Request đi tới site như bình thường."),
        ALLOW_EXPLICIT("Cho đi thẳng", "Request đi tới site, dù luật ở dưới hay thiết lập chung có chặn."),
        INTERCEPT_WAIT("Hỏi tôi trước", "Request đứng ở Burp, bạn bấm Gửi hoặc Hủy."),
        HOLD_SPOOF("Giữ lại, trả 200 giả", "Site không nhận gì, trình duyệt chạy tiếp như đã gửi xong, request nằm lại trên cây."),
        BLOCK_DROP("Chặn hẳn", "Site không nhận gì, trang báo lỗi mạng, request nằm lại trên cây.");

        public final String label;
        public final String description;

        ProxyEffect(String label, String description) {
            this.label = label;
            this.description = description;
        }

        public boolean isBlock() {
            return this == INTERCEPT_WAIT || this == HOLD_SPOOF || this == BLOCK_DROP;
        }

        public boolean isWait() {
            return this == INTERCEPT_WAIT;
        }

        public static ProxyEffect parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return PASS_NONE;
            }
            for (ProxyEffect p : values()) {
                if (p.name().equalsIgnoreCase(raw.trim())) {
                    return p;
                }
            }
            return PASS_NONE;
        }
    }

    public enum PathMatchType {
        EXACT("Đúng đường dẫn này"),
        PREFIX("Bắt đầu bằng"),
        WILDCARD("Có dấu * ở chỗ bất kỳ"),
        TEMPLATE("Có {id} ở chỗ thay đổi"),
        CONTAINS("Có chứa chữ này"),
        REGEX("Khớp regex");

        public final String label;

        PathMatchType(String label) {
            this.label = label;
        }

        public static PathMatchType parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return WILDCARD;
            }
            for (PathMatchType p : values()) {
                if (p.name().equalsIgnoreCase(raw.trim())) {
                    return p;
                }
            }
            return WILDCARD;
        }
    }

    private final String id;
    private String name;
    private String description;
    private boolean enabled;
    private int priority;

    private ScopeType scopeType;
    private final Set<String> targetBranches;
    private boolean includeSubBranches;
    private String hostPattern;
    private PathMatchType pathMatchType;
    private String pathPattern;
    private Integer targetApiGid;
    private final Set<String> methods;

    private Stage stage;
    private ProxyEffect proxyEffect;
    private ActionEngine.ActionMode replayMode;
    private int spoofStatus;
    private String spoofBody;
    private Integer producerGid;
    private String producerJsonPath;

    // Audit metadata
    private long createdAt;
    private long updatedAt;
    private String createdFrom;
    private long lastHitAt;
    private String lastHitSummary;
    private int hitCount;

    // V_16.22: what a rule of a version before keeps of its ways, so that it holds what it held
    /** Reads a request the way of the list before V_3.4 ({@link OldWay}). */
    private boolean oldWay;
    /** Asked after the general gate; any other rule is asked before it. */
    private boolean afterGate;
    /** Only a request JCrawl would put on the tree. */
    private boolean captured;
    /** Turned off by the switch of the whole gate, and on again by it. */
    private boolean paused;

    public ActionPolicy(
            String id,
            String name,
            String description,
            boolean enabled,
            int priority,
            ScopeType scopeType,
            Collection<String> targetBranches,
            boolean includeSubBranches,
            String hostPattern,
            PathMatchType pathMatchType,
            String pathPattern,
            Integer targetApiGid,
            Collection<String> methods,
            Stage stage,
            ProxyEffect proxyEffect,
            ActionEngine.ActionMode replayMode,
            int spoofStatus,
            String spoofBody,
            Integer producerGid,
            String producerJsonPath,
            long createdAt,
            long updatedAt,
            String createdFrom,
            long lastHitAt,
            String lastHitSummary,
            int hitCount) {
        long now = System.currentTimeMillis();
        this.id = (id == null || id.isBlank()) ? "pol-" + UUID.randomUUID().toString().substring(0, 8) : id.trim();
        this.name = Text.nz(name).trim();
        this.description = Text.nz(description).trim();
        this.enabled = enabled;
        this.priority = priority;
        this.scopeType = scopeType == null ? ScopeType.PATH_PATTERN : scopeType;
        this.targetBranches = new LinkedHashSet<>();
        if (targetBranches != null) {
            for (String b : targetBranches) {
                if (!Text.blank(b)) {
                    this.targetBranches.add(Hierarchy.normalize(b));
                }
            }
        }
        this.includeSubBranches = includeSubBranches;
        this.hostPattern = Text.nz(hostPattern).trim();
        this.pathMatchType = pathMatchType == null ? PathMatchType.WILDCARD : pathMatchType;
        this.pathPattern = Text.nz(pathPattern).trim();
        this.targetApiGid = targetApiGid;
        this.methods = new LinkedHashSet<>();
        if (methods != null) {
            for (String m : methods) {
                if (m != null && !m.isBlank()) {
                    this.methods.add(m.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        this.stage = stage == null ? Stage.PROXY_GATE : stage;
        this.proxyEffect = proxyEffect == null ? ProxyEffect.PASS_NONE : proxyEffect;
        this.replayMode = replayMode == null ? ActionEngine.ActionMode.NONE : replayMode;
        this.spoofStatus = (spoofStatus >= 100 && spoofStatus <= 599) ? spoofStatus : 200;
        this.spoofBody = (spoofBody == null || spoofBody.isBlank()) ? DEFAULT_SPOOF_BODY : spoofBody;
        this.producerGid = producerGid;
        this.producerJsonPath = Text.nz(producerJsonPath).trim();
        this.createdAt = createdAt > 0 ? createdAt : now;
        this.updatedAt = updatedAt > 0 ? updatedAt : this.createdAt;
        this.createdFrom = Text.blank(createdFrom) ? "Thủ công" : createdFrom.trim();
        this.lastHitAt = Math.max(0L, lastHitAt);
        this.lastHitSummary = Text.nz(lastHitSummary).trim();
        this.hitCount = Math.max(0, hitCount);
    }

    public ActionPolicy copy() {
        return new ActionPolicy(
                id, name, description, enabled, priority,
                scopeType, targetBranches, includeSubBranches, hostPattern,
                pathMatchType, pathPattern, targetApiGid, methods,
                stage, proxyEffect, replayMode, spoofStatus, spoofBody,
                producerGid, producerJsonPath,
                createdAt, updatedAt, createdFrom, lastHitAt, lastHitSummary, hitCount).marks(this);
    }

    /** V_16.21: the same rule for branches that have other names now; a name made from the branch follows. */
    public ActionPolicy renamed(java.util.function.UnaryOperator<String> now) {
        String called = name;
        for (String b : targetBranches) {
            called = called.endsWith(" " + b) ? called.substring(0, called.length() - b.length()) + now.apply(b) : called;
        }
        return on(targetBranches.stream().map(now).toList(), called);
    }

    /** The same rule for these branches, under this name. */
    public ActionPolicy on(Collection<String> branches, String called) {
        return new ActionPolicy(
                id, called, description, enabled, priority,
                scopeType, branches, includeSubBranches, hostPattern,
                pathMatchType, pathPattern, targetApiGid, methods,
                stage, proxyEffect, replayMode, spoofStatus, spoofBody,
                producerGid, producerJsonPath,
                createdAt, updatedAt, createdFrom, lastHitAt, lastHitSummary, hitCount).marks(this);
    }

    public ActionPolicy duplicateWithNewId() {
        long now = System.currentTimeMillis();
        String baseName = name();
        String dupName = baseName.endsWith("(Bản sao)") ? baseName : baseName + " (Bản sao)";
        return new ActionPolicy(
                null, dupName, description, enabled, priority + 1,
                scopeType, targetBranches, includeSubBranches, hostPattern,
                pathMatchType, pathPattern, targetApiGid, methods,
                stage, proxyEffect, replayMode, spoofStatus, spoofBody,
                producerGid, producerJsonPath,
                now, now, "Nhân bản", 0L, "", 0).marks(this);
    }

    private ActionPolicy marks(ActionPolicy from) {
        oldWay = from.oldWay;
        afterGate = from.afterGate;
        captured = from.captured;
        paused = from.paused;
        return this;
    }

    /** The same, but it says nothing any more about how an API is sent again. */
    public ActionPolicy atProxyOnly() {
        Map<String, Object> m = toMap();
        m.put("stage", Stage.PROXY_GATE.name());
        m.put("replay_mode", ActionEngine.ActionMode.NONE.name());
        return fromMap(m);
    }

    /** The same, but what it takes is sent again in another way. */
    public ActionPolicy resentBy(ActionEngine.ActionMode mode) {
        Map<String, Object> m = toMap();
        m.put("replay_mode", mode.name());
        return fromMap(m).hits(this);
    }

    /** Off because the whole gate is: comes on again with it. */
    public ActionPolicy resting(boolean paused) {
        this.paused = paused && !enabled;
        return this;
    }

    /** The same rule, whatever it took so far, wherever it stands and whether it rests with the whole gate. */
    public boolean same(ActionPolicy o) {
        return o != null && says().equals(o.says());
    }

    private Map<String, Object> says() {
        Map<String, Object> m = toMap();
        m.keySet().removeAll(List.of("priority", "created_at", "updated_at", "last_hit_at", "last_hit_summary", "hit_count", "paused"));
        m.put("enabled", enabled || paused);
        m.put("methods", methods.stream().sorted().toList());
        return m;
    }

    /** What it took so far is what {@code o} took. */
    public ActionPolicy hits(ActionPolicy o) {
        hitCount = o.hitCount;
        lastHitAt = o.lastHitAt;
        lastHitSummary = o.lastHitSummary;
        return this;
    }

    /** See the fields of these names. */
    public ActionPolicy marked(boolean oldWay, boolean afterGate, boolean captured) {
        this.oldWay = oldWay;
        this.afterGate = afterGate;
        this.captured = captured;
        return this;
    }

    public static ActionPolicy quickBranchWait(String branchPath, Collection<String> methods, String createdFrom) {
        long now = System.currentTimeMillis();
        String normBranch = Hierarchy.normalize(Text.nz(branchPath));
        Collection<String> ms = (methods == null || methods.isEmpty()) ? ActionEngine.ACTION_METHODS : methods;
        return new ActionPolicy(
                null,
                "Chặn chờ duyệt nhánh " + (normBranch.isEmpty() ? "(Mọi nhánh)" : normBranch),
                "Tạo nhanh từ thao tác 1-click",
                true,
                15,
                normBranch.isEmpty() ? ScopeType.GLOBAL : ScopeType.BRANCH,
                normBranch.isEmpty() ? List.of() : List.of(normBranch),
                true,
                "",
                PathMatchType.WILDCARD,
                "*",
                null,
                ms,
                Stage.PROXY_GATE,
                ProxyEffect.INTERCEPT_WAIT,
                ActionEngine.ActionMode.NONE,
                200,
                DEFAULT_SPOOF_BODY,
                null,
                "",
                now, now,
                createdFrom,
                0L, "", 0);
    }

    // ---- Getters & Mutators
    public String id() { return id; }
    public String name() { return name.isEmpty() ? defaultDisplayName() : name; }
    public String rawName() { return name; }
    public String description() { return description; }
    public boolean enabled() { return enabled; }
    public int priority() { return priority; }
    public ScopeType scopeType() { return scopeType; }
    public Set<String> targetBranches() { return Collections.unmodifiableSet(targetBranches); }
    public boolean includeSubBranches() { return includeSubBranches; }
    public String hostPattern() { return hostPattern; }
    public PathMatchType pathMatchType() { return pathMatchType; }
    public String pathPattern() { return pathPattern; }
    public Integer targetApiGid() { return targetApiGid; }
    public Set<String> methods() { return Collections.unmodifiableSet(methods); }
    public Stage stage() { return stage; }
    public ProxyEffect proxyEffect() { return proxyEffect; }
    public ActionEngine.ActionMode replayMode() { return replayMode; }
    public int spoofStatus() { return spoofStatus; }
    public String spoofBody() { return spoofBody; }
    public Integer producerGid() { return producerGid; }
    public String producerJsonPath() { return producerJsonPath; }
    public long createdAt() { return createdAt; }
    public long updatedAt() { return updatedAt; }
    public String createdFrom() { return createdFrom; }
    public long lastHitAt() { return lastHitAt; }
    public String lastHitSummary() { return lastHitSummary; }
    public int hitCount() { return hitCount; }
    public boolean oldWay() { return oldWay; }
    public boolean afterGate() { return afterGate; }
    public boolean captured() { return captured; }
    public boolean paused() { return paused; }

    /** It takes part in what becomes of a request at the Proxy, and stops it. */
    public boolean stops() {
        return enabled && stage.appliesToProxy() && proxyEffect.isBlock();
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        this.paused = false;
        this.updatedAt = System.currentTimeMillis();
    }

    /** The switch of the whole gate: off, and on again if that is what turned it off. */
    public void pause(boolean pause) {
        if (pause ? enabled : paused) {
            enabled = !pause;
            paused = pause;
        }
    }

    public void setPriority(int priority) {
        this.priority = Math.max(0, priority);
    }

    public void setProxyEffect(ProxyEffect effect) {
        if (effect != null) {
            this.proxyEffect = effect;
            this.updatedAt = System.currentTimeMillis();
        }
    }

    public void setReplayMode(ActionEngine.ActionMode mode) {
        if (mode != null) {
            this.replayMode = mode;
            this.updatedAt = System.currentTimeMillis();
        }
    }

    public void setTimestamps(long createdAt, long updatedAt) {
        if (createdAt > 0) this.createdAt = createdAt;
        if (updatedAt > 0) this.updatedAt = updatedAt;
    }

    public void recordHit(String summary) {
        this.hitCount++;
        this.lastHitAt = System.currentTimeMillis();
        this.lastHitSummary = Text.nz(summary).trim();
    }

    public void resetHit() {
        this.hitCount = 0;
        this.lastHitAt = 0L;
        this.lastHitSummary = "";
    }

    public static String formatTimestamp(long epochMs) {
        if (epochMs <= 0L) {
            return "-";
        }
        return TS_FMT.format(Instant.ofEpochMilli(epochMs));
    }

    /** The name of a rule that was given none: what it does, and to what. */
    public String defaultDisplayName() {
        String does = stage == Stage.REPLAY_EXEC ? "Gửi lại bằng cách " + replayMode.shortTitle() : proxyEffect.label;
        return does + ": " + methodsLabel() + " " + targetSummary();
    }

    public String methodsLabel() {
        if (methods.isEmpty() || methods.size() == ALL_METHODS.size()) {
            return "mọi method";
        }
        return String.join(", ", methods);
    }

    /** Where it counts: "shop.vn/api/orders/{id}", "ở nhánh Orders", "ở mọi nơi". */
    /** The branches that count: a rule for everything or for one API is asked whatever is being crawled, even with a branch noted in it. */
    public List<String> onlyIn() {
        return scopeType == ScopeType.BRANCH || scopeType == ScopeType.PATH_PATTERN ? List.copyOf(targetBranches) : List.of();
    }

    public String targetSummary() {
        String path = pathPattern.isEmpty() || "*".equals(pathPattern) ? "" : pathPattern, host = "*".equals(hostPattern) ? "" : hostPattern;
        String at = switch (path.isEmpty() ? PathMatchType.EXACT : pathMatchType) {
            case PREFIX -> host + path + (path.endsWith("/") ? "" : "/") + "...";
            case CONTAINS -> host + (host.isEmpty() ? "" : " ") + "có chứa " + path;
            case REGEX -> host + (host.isEmpty() ? "" : " ") + "khớp " + path;
            default -> host + path;
        };
        if (scopeType == ScopeType.API_EXACT && at.isEmpty()) {
            return targetApiGid == null ? "(chưa rõ API nào)" : Text.apiLabel(targetApiGid);
        }
        if (scopeType == ScopeType.BRANCH && targetBranches.isEmpty()) {
            return at + (at.isEmpty() ? "" : " ") + "(chưa chọn nhánh)";
        }
        List<String> under = onlyIn();
        if (under.isEmpty()) {
            return at.isEmpty() ? "ở mọi nơi" : at;
        }
        int more = under.size() - 1;
        String in = "ở nhánh " + under.get(0) + (more > 0 ? " và " + more + " nhánh khác" : "") + (includeSubBranches ? "" : ", không kể nhánh con");
        return at.isEmpty() ? in : at + " " + in;
    }

    public String behaviorSummary() {
        if (stage == Stage.PROXY_GATE) {
            return proxyEffect.label;
        }
        if (stage == Stage.REPLAY_EXEC) {
            return "Replay: " + replayMode.shortTitle();
        }
        return proxyEffect.label + " | Replay: " + replayMode.shortTitle();
    }

    /**
     * Evaluates whether this policy matches the given request/API context.
     */
    public boolean matches(String activeBranch, String host, String method, String rawPath, Integer apiGid) {
        return matches(activeBranch, host, method, rawPath, apiGid, Known.NOTHING);
    }

    /** V_16.14: paths with their variables as the workspace knows them; null = nothing captured there. */
    public interface Known {
        Known NOTHING = new Known() {
            @Override
            public ApiIndex.Named path() {
                return null;
            }

            @Override
            public ApiIndex.Named of(String pattern) {
                return null;
            }
        };

        /** Of the request in hand. */
        ApiIndex.Named path();

        /** Of a path a rule was made with, before it was known what changes in it. */
        ApiIndex.Named of(String pattern);
    }

    /**
     * V_16.14: a rule that holds a request also holds the other values of its API; a rule that lets one pass takes a word for a
     * value only when that is known.
     */
    public boolean matches(String activeBranch, String host, String method, String rawPath, Integer apiGid, Known known) {
        if (!enabled) {
            return false;
        }
        if (oldWay) {
            return OldWay.matches(this, activeBranch, host, method, rawPath, known);
        }
        // 1. Method filter
        String m = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        if (!methods.isEmpty() && !methods.contains(m)) {
            return false;
        }
        // 2. Host filter (if specified). What lets one API of a host pass does not do so for the hosts below it.
        if (!hostPattern.isEmpty() && !(scopeType == ScopeType.API_EXACT && letsPass() && !hostPattern.contains("*")
                ? hostPattern.trim().equalsIgnoreCase(Text.nz(host).trim()) : matchesHost(host, hostPattern))) {
            return false;
        }
        // 3. Scope-specific filter
        return switch (scopeType) {
            case GLOBAL, METHOD_MATRIX -> pathPattern.isEmpty() || pathOk(rawPath, known);
            case BRANCH -> {
                if (!matchesAnyBranch(activeBranch)) {
                    yield false;
                }
                yield pathPattern.isEmpty() || pathOk(rawPath, known);
            }
            case PATH_PATTERN -> {
                if (!targetBranches.isEmpty() && !matchesAnyBranch(activeBranch)) {
                    yield false;
                }
                yield pathPattern.isEmpty() || pathOk(rawPath, known);
            }
            case API_EXACT -> {
                if (!pathPattern.isEmpty()) {
                    yield sameApi(rawPath, pathPattern, known) && (!letsPass() || valuesOnly(rawPath, pathPattern, known));
                }
                yield apiGid != null && apiGid.equals(targetApiGid);        // V_16.22: another workspace has another API of that number
            }
        };
    }

    boolean letsPass() {
        return stage.appliesToProxy() && (proxyEffect == ProxyEffect.ALLOW_EXPLICIT || proxyEffect == ProxyEffect.PASS_NONE);
    }

    private boolean pathOk(String rawPath, Known known) {
        if (pathMatchType != PathMatchType.TEMPLATE) {
            return matchesPath(rawPath, pathMatchType, pathPattern);
        }
        return (matchesPath(rawPath, pathMatchType, pathPattern) || sameApi(rawPath, pathPattern, known))
                && (!letsPass() || valuesOnly(rawPath, pathPattern, known));
    }

    /** The path is the one of the pattern but for the values, by their looks or by what the workspace knows. */
    public static boolean sameApi(String rawPath, String pattern, Known known) {
        String want = ApiIndex.common(ActionEngine.normalizePathTemplate(pattern));
        if (ActionEngine.normalizePathTemplate(rawPath).equalsIgnoreCase(want)) {
            return true;
        }
        ApiIndex.Named k = known.path();
        if (k == null) {
            return false;
        }
        String have = ActionEngine.normalizePathTemplate(ApiIndex.common(k.template()));
        ApiIndex.Named of = have.equalsIgnoreCase(want) ? k : known.of(want);
        return of != null && ActionEngine.normalizePathTemplate(ApiIndex.common(of.template())).equalsIgnoreCase(have);
    }

    /**
     * At each variable of the pattern the request has a word known to be a value, or a number or a code that is not known to be the
     * name of something: /users/{id} is not /users/export.
     */
    public static boolean valuesOnly(String rawPath, String pattern, Known known) {
        List<String> want = PathMatch.segments(pattern), have = PathMatch.segments(Text.stripQuery(Text.nz(rawPath)));
        if (want.size() != have.size()) {
            return true;    // not compared piece by piece
        }
        ApiIndex.Named k = known.path();
        for (int i = 0; i < want.size(); i++) {
            if (want.get(i).equalsIgnoreCase(have.get(i))) {
                continue;
            }
            if (PathMatch.segment(want.get(i), false).literal()) {
                return false;       // made for /orders/5 only
            }
            boolean code = !ActionEngine.normalizePathTemplate("/" + have.get(i)).equals("/" + have.get(i));
            if (code ? k != null && k.fixed(i) : k == null || !k.value(i)) {
                return false;
            }
        }
        return true;
    }

    private boolean matchesAnyBranch(String activeBranch) {
        if (targetBranches.isEmpty()) {
            return true;
        }
        String cur = Text.blank(activeBranch) ? "" : Hierarchy.normalize(activeBranch);
        if (cur.isEmpty()) {
            return false;
        }
        String curLow = cur.toLowerCase(Locale.ROOT);
        for (String b : targetBranches) {
            String bLow = b.toLowerCase(Locale.ROOT);
            if (curLow.equals(bLow)) {
                return true;
            }
            if (includeSubBranches && curLow.startsWith(bLow + " > ")) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesHost(String host, String pattern) {
        String h = Text.nz(host).trim().toLowerCase(Locale.ROOT);
        String p = pattern.trim().toLowerCase(Locale.ROOT);
        if (p.equals("*") || p.isEmpty()) {
            return true;
        }
        if (p.contains("*")) {
            return wildcardToRegex(p).matcher(h).matches();
        }
        return h.equals(p) || h.endsWith("." + p);
    }

    public static boolean matchesPath(String rawPath, PathMatchType type, String pattern) {
        if (pattern == null || pattern.isBlank() || "*".equals(pattern.trim())) {
            return true;
        }
        String cleanPath = Text.stripQuery(Text.nz(rawPath));
        String fullPath = Text.nz(rawPath);
        String pat = pattern.trim();
        return switch (type) {
            case EXACT -> cleanPath.equalsIgnoreCase(Text.stripQuery(pat)) || fullPath.equalsIgnoreCase(pat);
            case PREFIX -> {
                String cleanPat = Text.stripQuery(pat).toLowerCase(Locale.ROOT);
                String cp = cleanPath.toLowerCase(Locale.ROOT);
                yield cp.equals(cleanPat) || cp.startsWith(cleanPat.endsWith("/") ? cleanPat : cleanPat + "/");
            }
            case CONTAINS -> fullPath.toLowerCase(Locale.ROOT).contains(pat.toLowerCase(Locale.ROOT));
            case REGEX -> {
                try {
                    yield Pattern.compile(pat, Pattern.CASE_INSENSITIVE).matcher(fullPath).find();
                } catch (RuntimeException ignored) {
                    yield false;
                }
            }
            case TEMPLATE -> {
                String normPath = PathMatch.normalize(cleanPath);
                PathMatch.Template tpl = PathMatch.template(pat, false);
                if (tpl.exact().matcher(normPath).matches()) {
                    yield true;
                }
                yield ActionEngine.normalizePathTemplate(cleanPath)
                        .equalsIgnoreCase(ActionEngine.normalizePathTemplate(pat));
            }
            case WILDCARD -> {
                if (!pat.contains("*")) {
                    String cp = cleanPath.toLowerCase(Locale.ROOT);
                    String lp = pat.toLowerCase(Locale.ROOT);
                    yield cp.equals(lp) || cp.startsWith(lp.endsWith("/") ? lp : lp + "/");
                }
                yield wildcardToRegex(pat.toLowerCase(Locale.ROOT)).matcher(cleanPath.toLowerCase(Locale.ROOT)).matches()
                        || wildcardToRegex(pat.toLowerCase(Locale.ROOT)).matcher(fullPath.toLowerCase(Locale.ROOT)).matches();
            }
        };
    }

    private static Pattern wildcardToRegex(String glob) {
        StringBuilder sb = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char ch = glob.charAt(i);
            if (ch == '*') {
                sb.append(".*");
            } else if ("\\.[]{}()+-?^$|".indexOf(ch) >= 0) {
                sb.append('\\').append(ch);
            } else {
                sb.append(ch);
            }
        }
        sb.append('$');
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE);
    }

    public String buildSpoofResponse() {
        String body = (spoofBody == null || spoofBody.isBlank()) ? DEFAULT_SPOOF_BODY : spoofBody;
        int len = body.getBytes(StandardCharsets.UTF_8).length;
        String reason = switch (spoofStatus) {
            case 200 -> "OK";
            case 201 -> "Created";
            case 202 -> "Accepted";
            case 204 -> "No Content";
            case 403 -> "Forbidden";
            default -> "OK";
        };
        if (spoofStatus == 204) {
            return "HTTP/1.1 204 No Content\r\n"
                    + "X-JCrawl-Held: true\r\n"
                    + "X-JCrawl-Policy: " + id + "\r\n"
                    + "Content-Length: 0\r\n\r\n";
        }
        return "HTTP/1.1 " + spoofStatus + " " + reason + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "X-JCrawl-Held: true\r\n"
                + "X-JCrawl-Policy: " + id + "\r\n"
                + "Content-Length: " + len + "\r\n\r\n"
                + body;
    }

    /** Only written when it is so: a rule without marks is the text it was in the versions before. */
    private static void mark(Map<String, Object> m, String key, boolean is) {
        if (is) {
            m.put(key, true);
        }
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("description", description);
        m.put("enabled", enabled);
        m.put("priority", priority);
        m.put("scope_type", scopeType.name());
        m.put("target_branches", new ArrayList<>(targetBranches));
        m.put("include_sub_branches", includeSubBranches);
        m.put("host_pattern", hostPattern);
        m.put("path_match_type", pathMatchType.name());
        m.put("path_pattern", pathPattern);
        if (targetApiGid != null) {
            m.put("target_api_gid", targetApiGid);
        }
        m.put("methods", new ArrayList<>(methods));
        m.put("stage", stage.name());
        m.put("proxy_effect", proxyEffect.name());
        m.put("replay_mode", replayMode.name());
        m.put("spoof_status", spoofStatus);
        m.put("spoof_body", spoofBody);
        if (producerGid != null) {
            m.put("producer_gid", producerGid);
        }
        if (!producerJsonPath.isEmpty()) {
            m.put("producer_json_path", producerJsonPath);
        }
        m.put("created_at", createdAt);
        m.put("updated_at", updatedAt);
        m.put("created_from", createdFrom);
        m.put("last_hit_at", lastHitAt);
        m.put("last_hit_summary", lastHitSummary);
        m.put("hit_count", hitCount);
        mark(m, "old_way", oldWay);
        mark(m, "after_gate", afterGate);
        mark(m, "captured_only", captured);
        mark(m, "paused", paused);
        return m;
    }

    public static ActionPolicy fromMap(Map<?, ?> map) {
        if (map == null) {
            return null;
        }
        Set<String> branches = new LinkedHashSet<>();
        Object tb = map.get("target_branches");
        if (tb instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    branches.add(String.valueOf(item));
                }
            }
        }
        Set<String> meths = new LinkedHashSet<>();
        Object mo = map.get("methods");
        if (mo instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    meths.add(String.valueOf(item));
                }
            }
        }
        ActionEngine.ActionMode rm = ActionEngine.ActionMode.NONE;
        String rmRaw = str(map.get("replay_mode"));
        if (!rmRaw.isEmpty()) {
            try {
                rm = ActionEngine.ActionMode.valueOf(rmRaw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                rm = ActionEngine.ActionMode.NONE;
            }
        }
        ActionPolicy p = new ActionPolicy(
                str(map.get("id")),
                str(map.get("name")),
                str(map.get("description")),
                bool(map.get("enabled"), true),
                numInt(map.get("priority"), 100),
                ScopeType.parse(str(map.get("scope_type"))),
                branches,
                bool(map.get("include_sub_branches"), true),
                str(map.get("host_pattern")),
                PathMatchType.parse(str(map.get("path_match_type"))),
                str(map.get("path_pattern")),
                nullableInt(map.get("target_api_gid")),
                meths,
                Stage.parse(str(map.get("stage"))),
                ProxyEffect.parse(str(map.get("proxy_effect"))),
                rm,
                numInt(map.get("spoof_status"), 200),
                str(map.get("spoof_body")),
                nullableInt(map.get("producer_gid")),
                str(map.get("producer_json_path")),
                numLong(map.get("created_at"), 0L),
                numLong(map.get("updated_at"), 0L),
                str(map.get("created_from")),
                numLong(map.get("last_hit_at"), 0L),
                str(map.get("last_hit_summary")),
                numInt(map.get("hit_count"), 0))
                .marked(bool(map.get("old_way"), false), bool(map.get("after_gate"), false), bool(map.get("captured_only"), false));
        p.paused = !p.enabled && bool(map.get("paused"), false);
        return p;
    }

    public static String listToJson(List<ActionPolicy> policies) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (policies != null) {
            for (ActionPolicy p : policies) {
                if (p != null) {
                    out.add(p.toMap());
                }
            }
        }
        return Json.pretty(out);
    }

    public static List<ActionPolicy> listFromJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            Object parsed = Json.parse(json);
            if (!(parsed instanceof List<?> list)) {
                return List.of();
            }
            List<ActionPolicy> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    ActionPolicy p = fromMap(m);
                    if (p != null) {
                        out.add(p);
                    }
                }
            }
            return out;
        } catch (RuntimeException ignored) {
            return List.of();
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static boolean bool(Object o, boolean fallback) {
        if (o instanceof Boolean b) return b;
        if (o != null) return Boolean.parseBoolean(String.valueOf(o));
        return fallback;
    }

    private static int numInt(Object o, int fallback) {
        if (o instanceof Number n) return n.intValue();
        if (o != null) {
            try {
                return Integer.parseInt(String.valueOf(o).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static Integer nullableInt(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        try {
            String s = String.valueOf(o).trim();
            return s.isEmpty() ? null : Integer.parseInt(s);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static long numLong(Object o, long fallback) {
        if (o instanceof Number n) return n.longValue();
        if (o != null) {
            try {
                return Long.parseLong(String.valueOf(o).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
