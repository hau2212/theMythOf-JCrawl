package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import themythofcrawl.core.ActionEngine;
import themythofcrawl.core.ActionGateAuditLog;
import themythofcrawl.core.ActionPolicyLedger;
import themythofcrawl.core.Audit;
import themythofcrawl.core.AuditLevel;
import themythofcrawl.core.Config;
import themythofcrawl.core.ConfigWords;
import themythofcrawl.core.GateScope;
import themythofcrawl.core.CopyFormat;
import themythofcrawl.core.Hierarchy;
import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Json;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.Text;
import themythofcrawl.excel.HitLog;
import themythofcrawl.excel.PathMatch;
import themythofcrawl.excel.PlaceholderCatalog;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.model.ActionInterceptRule;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.ApiTagCatalog;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Branch;
import themythofcrawl.model.BranchRule;
import themythofcrawl.model.Clock;
import themythofcrawl.model.GroupCluster;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.NodeTypeCatalog;
import themythofcrawl.model.PlaceHint;
import themythofcrawl.model.ResultState;
import themythofcrawl.model.Role;
import themythofcrawl.model.RoleResult;
import themythofcrawl.model.RoleScopes;
import themythofcrawl.model.Roles;
import themythofcrawl.model.Service;
import themythofcrawl.place.PlacementBook;
import themythofcrawl.rolereq.RoleRequestBuilder;
import themythofcrawl.rolereq.RoleRules;
import themythofcrawl.send.SendDispatcher;

/**
 * The extension without Burp and without Swing: capture pipeline, branches, placement ('giữ chỗ',
 * pending, duplicates, hidden), role scopes, sending, Repeater, Excel list, copy labels, persistence.
 * Every method is thread-safe; state changes are recorded in {@link #changes()} for the UI.
 */
public final class Engine {
    public static final String PREF_CONFIG = "tmoc.config.v2";
    public static final String PREF_ROLES = "tmoc.roles.v1";
    public static final String PREF_ORIGINAL = "tmoc.original_profile.v1";
    public static final String PREF_NODE_TYPES = "tmoc.nodetypes.v1";
    public static final String PREF_TAGS = "tmoc.tags.v1";
    public static final String PREF_INTERCEPT_RULES = "tmoc.intercept_rules.v1";
    public static final String PREF_ACTION_POLICIES = "tmoc.action_policies.v1";
    public static final String PREF_EXCEL_PLACEHOLDERS = "tmoc.excel_placeholders.v1";
    public static final String PREF_COLLAB_MEMBER = "tmoc.collab.member.v1";
    public static final String PREF_COLLAB_TAGS = "tmoc.collab.tags.v1";
    public static final String PREF_GSHEETS_URL = "tmoc.collab.gsheets_url.v1";
    public static final String PREF_CRAWL_ROLE = "tmoc.crawl_role.v1";
    public static final String PREF_TEAM_FOLDER = "tmoc.collab.folder.v7";
    public static final String PREF_EXPECTED_ACCESS = "tmoc.expected_access.v1";
    /** "Thấy bởi" label of requests whose account matches no role (the crawl account / API gốc). */
    public static final String CRAWL_ACCOUNT = "Acc Crawl";

    /** Outcome returned by {@link #evaluateProxyIntercept(Service, byte[], String)} for Montoya Proxy/Http handlers. */
    public record ProxyInterceptOutcome(
            ActionInterceptRule.Effect effect,
            String spoofResponse,
            ActionInterceptRule matchedRule,
            String reason,
            ActionPolicy matchedPolicy,
            long auditSeq) {

        public ProxyInterceptOutcome(
                ActionInterceptRule.Effect effect,
                String spoofResponse,
                ActionInterceptRule matchedRule,
                String reason) {
            this(effect, spoofResponse, matchedRule, reason, null, 0L);
        }

        public ProxyInterceptOutcome(
                ActionInterceptRule.Effect effect,
                String spoofResponse,
                ActionInterceptRule matchedRule) {
            this(effect, spoofResponse, matchedRule,
                    matchedRule != null ? ("Luật: " + matchedRule.name()) : "Chặn tại Proxy", null, 0L);
        }

        public boolean shouldBlock() {
            return effect != null && effect.isBlock();
        }

        public boolean shouldWait() {
            return effect == ActionInterceptRule.Effect.INTERCEPT_WAIT;
        }
    }

    /** Result of a live Ad-Hoc send executed from "Soạn request". */
    public record AdHocSendResult(
            String roleLabel,
            Service service,
            byte[] requestSent,
            byte[] response,
            Integer status,
            int bodyLength,
            long elapsedMs,
            String error) {
    }

    /** A message handed to the capture pipeline. */
    public record Message(Service service, byte[] request, byte[] response, String url) {
    }

    private record RecentAction(long ts, String method, String path, String resourceKey, String label) {
    }

    final Bridge bridge;   // V_16.12: package access for HeldGate
    private final Prefs prefs;
    final RoleRequestBuilder builder;   // V_16.12: package access for RequestComposer
    final Changes changes = new Changes();
    private final Logbook logbook = new Logbook();
    private final Roles roles = new Roles();
    final ActionEngine actionEngine = new ActionEngine();
    private volatile String crawlRoleOverride;
    private final themythofcrawl.core.ExpectedAccess expectedAccess = new themythofcrawl.core.ExpectedAccess();
    final ProxyInterceptQueue proxyQueue = new ProxyInterceptQueue();
    private final NodeTypeCatalog nodeTypes = new NodeTypeCatalog();
    private final ApiTagCatalog tagCatalog = new ApiTagCatalog();
    private final PlaceholderCatalog placeholders = new PlaceholderCatalog();
    private final themythofcrawl.collab.InventoryCatalog inventoryCatalog = new themythofcrawl.collab.InventoryCatalog();
    private final themythofcrawl.collab.TeamSyncService teamSync = new themythofcrawl.collab.TeamSyncService(inventoryCatalog);
    private final themythofcrawl.collab.GoogleSheetsBridge googleSheets = new themythofcrawl.collab.GoogleSheetsBridge(inventoryCatalog);
    final ExecutorService captureExec;
    final ThreadPoolExecutor sendExec;
    private final ScheduledExecutorService scheduler;
    private final SendDispatcher<Work> dispatcher;
    private final AtomicInteger activeSends = new AtomicInteger();

    volatile Config config;
    private volatile Pattern apiRegex;
    private volatile Set<String> staticExts = Set.of();
    private volatile Role originalProfile = new Role(Role.ORIGINAL_PROFILE_NAME, false, List.of());
    private volatile List<BranchRule> branchRules = List.of();
    private volatile TargetList targets;
    final HitLog hits = new HitLog();
    final PlacementBook book = new PlacementBook();

    // ---- workspace state (guarded by this)
    Storage storage = new MemoryStorage();
    private final List<Branch> branches = new ArrayList<>();
    private final Map<String, String> pathNodeTypes = new LinkedHashMap<>();
    /** V_12.8: colour the user picked per branch (key = Hierarchy.key(path), value = BranchColors key). */
    private final Map<String, String> pathColors = new LinkedHashMap<>();
    private final List<GroupCluster> clusters = new ArrayList<>();
    private int nextClusterId = 1;
    private final java.util.Deque<RecentAction> recentActions = new java.util.ArrayDeque<>();
    private int activeBranchId = 1;
    private int nextBranchId = 2;
    int nextGid = 1;
    final LinkedHashMap<Integer, ApiGroup> groups = new LinkedHashMap<>();
    final LinkedHashMap<Integer, ApiGroup> hidden = new LinkedHashMap<>();
    private final Map<String, List<ApiGroup>> copies = new HashMap<>();
    private final Set<String> seenKeys = new HashSet<>();
    private final Map<String, Integer> seenGid = new HashMap<>();
    private final List<String> recentDest = new ArrayList<>();
    private volatile List<ApiGroup> snapshot = List.of();
    private int skipped;
    private String lastSkip = "";
    final Set<ApiGroup> dirtyGroups = new LinkedHashSet<>();
    final Set<Integer> deletedGids = new HashSet<>();
    /** V_16.13 (P2): when and where the workspace is written lives in {@link Saver}. */
    private final Saver saver = new Saver(this);
    private final SameApi same = new SameApi(this);
    private final RoleDesk roleDesk = new RoleDesk(this);
    private final ApiNumbers numbers = new ApiNumbers(this);
    private final PlaceMoves moves = new PlaceMoves(this);
    private final themythofcrawl.core.Decisions decisions = new themythofcrawl.core.Decisions(this::keepState);
    private final themythofcrawl.core.PushMemory pushes = new themythofcrawl.core.PushMemory(this::keepState);
    boolean stateDirty;
    volatile boolean closed;

    private volatile java.util.function.Consumer<String> onSetting = k -> { };

    /** V_16.13: told after a setting was saved, on the thread that saved it. */
    public void onSetting(java.util.function.Consumer<String> told) {
        onSetting = told;
    }

    /** V_16.14: works something out beside the one the user sees ({@link LineUp}): writes in no shared log. */
    private final boolean aside;

    public Engine(Bridge bridge, Prefs prefs, RoleRequestBuilder builder) {
        this(bridge, prefs, builder, false);
    }

    Engine(Bridge bridge, Prefs prefs, RoleRequestBuilder builder, boolean aside) {
        this.aside = aside;
        this.bridge = bridge;
        this.prefs = new Prefs() {
            @Override
            public String get(String key) {
                return prefs.get(key);
            }

            @Override
            public void set(String key, String value) {
                prefs.set(key, value);
                onSetting.accept(key);
            }
        };
        this.builder = builder == null ? RoleRules.INSTANCE : builder;
        this.config = loadConfig();
        compileFilters(config);
        syncActionEngine(config);
        loadRoles();
        nodeTypes.loadJson(prefs.get(PREF_NODE_TYPES));
        tagCatalog.loadJson(prefs.get(PREF_TAGS));
        actionEngine.loadInterceptRulesJson(prefs.get(PREF_INTERCEPT_RULES));
        String savedPolicies = prefs.get(PREF_ACTION_POLICIES);
        if (savedPolicies != null && !savedPolicies.isBlank()) {
            actionEngine.policyLedger().loadJson(savedPolicies);
        } else if (!actionEngine.interceptRules().isEmpty()) {
            actionEngine.policyLedger().migrateFromLegacyRules(actionEngine.interceptRules());
        }
        placeholders.loadJson(prefs.get(PREF_EXCEL_PLACEHOLDERS));
        if (!aside) {
            PathMatch.setActiveCatalog(placeholders);
        }
        actionEngine.setNames(p -> same.common(null, p));
        actionEngine.policyLedger().setNames(same::known);
        inventoryCatalog.setNames(same::common);
        String savedMember = prefs.get(PREF_COLLAB_MEMBER);
        if (savedMember != null && !savedMember.isBlank()) {
            inventoryCatalog.setMemberName(savedMember);
        }
        String folder = prefs.get(PREF_TEAM_FOLDER);
        if (folder != null && !folder.isBlank() && java.nio.file.Files.isDirectory(java.nio.file.Path.of(folder))) {
            try {
                teamSync.startFolder(java.nio.file.Path.of(folder));
            } catch (Exception ignored) {
                // folder unavailable (sync client offline): stay independent
            }
        }
        inventoryCatalog.importTagsJson(prefs.get(PREF_COLLAB_TAGS));
        String savedGSheets = prefs.get(PREF_GSHEETS_URL);
        if (savedGSheets != null && !savedGSheets.isBlank()) {
            googleSheets.configure(savedGSheets, false, this);
        }
        inventoryCatalog.addListener(() -> {
            changes.status();
            googleSheets.markDirty();
        });
        teamSync.addListener(changes::status);
        captureExec = Executors.newSingleThreadExecutor(daemon("JCrawl-capture"));
        sendExec = new ThreadPoolExecutor(config.threads, config.threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                daemon("JCrawl-send"), (r, pool) -> {
                    if (!closed) {            // nothing more is sent once the extension goes away
                        throw new java.util.concurrent.RejectedExecutionException("JCrawl-send: " + pool);
                    }
                });
        scheduler = Executors.newSingleThreadScheduledExecutor(daemon("JCrawl-timer"));
        dispatcher = new SendDispatcher<>(this::runJob, sendExec,
                (task, delayMs) -> scheduler.schedule(task, delayMs, TimeUnit.MILLISECONDS),
                () -> {
                    Config c = config;
                    return new SendDispatcher.Pacing(c.sendDelayMs, c.sendJitterPct, c.hostConcurrency, c.maxRetries);
                }, line -> log(line, null), System::currentTimeMillis, Math::random);
        branches.add(new Branch(1, Hierarchy.DEFAULT_PATH, null));
        proxyQueue.addListener(changes::structure);
        scheduler.scheduleWithFixedDelay(saver::flushQuietly, 2, 2, TimeUnit.SECONDS);
    }

    private volatile ActionEngine.ActionMode lastActiveQuickMode = ActionEngine.ActionMode.INTERCEPT_WAIT;

    /** True when any global Action mode, Proxy Intercept Wait, Proxy Hold, or Ledger policy is active. */
    public boolean isAnyActionControlActive() {
        Config c = config;
        if (c.actionMode != null && c.actionMode != ActionEngine.ActionMode.NONE) {
            return true;
        }
        if (c.holdActionAtProxy || actionEngine.isHoldAllActionAtProxy() || actionEngine.isInterceptWaitEnabled()) {
            return true;
        }
        return actionEngine.policyLedger().activeCount() > 0
                || actionEngine.activeBlockRuleCount() > 0
                || proxyQueue.pendingCount() > 0;
    }

    // =================================================================== V_7.1 Cổng chặn Proxy
    public themythofcrawl.core.ProxyGate.Settings proxyGate() {
        return themythofcrawl.core.ProxyGate.read(actionEngine.policyLedger());
    }

    /** Saves the main Proxy gate (scope + methods + effect + on/off) as one persisted rule. */
    public void setProxyGate(themythofcrawl.core.ProxyGate.Settings s) {
        themythofcrawl.core.ProxyGate.write(actionEngine.policyLedger(), s);
        saveActionPolicies();
        changes.structure();
        log("Chặn: " + s.sentence(), null);
    }

    /** Header pill text: what the Proxy does RIGHT NOW, in two or three words. */
    public String proxyGateHeaderLabel() {
        int pending = proxyQueue.pendingCount();
        if (pending > 0) {
            return "Chặn: " + pending + " chờ duyệt";
        }
        themythofcrawl.core.ProxyGate.Settings g = proxyGate();
        if (g.on()) {
            return switch (g.effect()) {
                case ASK -> "Chặn: Hỏi trước";
                case FAKE_200 -> "Chặn: 200 giả";
                case DROP -> "Chặn: Cắt";
            };
        }
        int blocking = actionEngine.policyLedger().activeBlockingCount();
        if (blocking > 0 || actionEngine.isInterceptWaitEnabled() || config.holdActionAtProxy
                || actionEngine.isHoldAllActionAtProxy()) {
            return "Chặn: " + Math.max(1, blocking) + " luật";
        }
        return "Chặn: Tắt";
    }

    /** Short human-readable label for the Top Bar live Action indicator pill. */
    public String quickActionStatusLabel() {
        int pending = proxyQueue.pendingCount();
        if (pending > 0) {
            return "Chặn (" + pending + ")";
        }
        Config c = config;
        int ledgerActive = actionEngine.policyLedger().activeCount();
        if (actionEngine.isInterceptWaitEnabled()) {
            return ledgerActive > 0 ? "Chặn · " + ledgerActive : "Chặn duyệt";
        }
        if (c.actionMode != null && c.actionMode != ActionEngine.ActionMode.NONE) {
            String shortName = switch (c.actionMode) {
                case AUTO_SMART -> "Tự động";
                case HOLD_AT_PROXY -> "Giữ Proxy";
                case LOCK_2XX -> "Khóa 200";
                case LIVE_ID_POOL -> "Kho ID";
                case PRODUCER_RECREATE -> "Tạo rồi xóa";
                case INTERCEPT_WAIT -> "Chặn duyệt";
                case NONE -> "Tắt";
            };
            return ledgerActive > 0 ? shortName + " · " + ledgerActive : shortName;
        }
        if (c.holdActionAtProxy || actionEngine.isHoldAllActionAtProxy()) {
            return "Giữ Proxy";
        }
        if (ledgerActive > 0) {
            int blocking = actionEngine.policyLedger().activeBlockingCount();
            return blocking > 0 ? "Chặn (" + blocking + ")" : "Action (" + ledgerActive + ")";
        }
        return "Action: Tắt";
    }

    /** One-click ON/OFF toggle from the Top Header Bar. */
    public void toggleQuickActionFromHeader(boolean turnOn) {
        if (!turnOn) {
            if (config.actionMode != null && config.actionMode != ActionEngine.ActionMode.NONE) {
                lastActiveQuickMode = config.actionMode;
            } else if (actionEngine.isInterceptWaitEnabled()) {
                lastActiveQuickMode = ActionEngine.ActionMode.INTERCEPT_WAIT;
            } else if (config.holdActionAtProxy || actionEngine.isHoldAllActionAtProxy()) {
                lastActiveQuickMode = ActionEngine.ActionMode.HOLD_AT_PROXY;
            }
            // Disable active blocking policies (reversible) & reset global flags cleanly to NONE
            List<String> enabledIds = new ArrayList<>();
            for (ActionPolicy p : actionEngine.policyLedger().all()) {
                if (p.enabled()) {
                    enabledIds.add(p.id());
                }
            }
            if (!enabledIds.isEmpty()) {
                actionEngine.policyLedger().bulkSetEnabled(enabledIds, false);
                saveActionPolicies();
            }
            Config next = config.copy();
            next.actionMode = ActionEngine.ActionMode.NONE;
            next.holdActionAtProxy = false;
            applyConfig(next);
            actionEngine.setInterceptWaitEnabled(false);
            actionEngine.clearAllProxyControls();
            changes.structure();
            log("Thanh trên: đã tắt chặn, request đi thẳng.", null);
            return;
        }
        ActionEngine.ActionMode target = lastActiveQuickMode != null && lastActiveQuickMode != ActionEngine.ActionMode.NONE
                ? lastActiveQuickMode : ActionEngine.ActionMode.INTERCEPT_WAIT;
        applyQuickActionMode(target);
    }

    /** Quickly activates a specific global Action mode from Top Bar or Tree menus with atomic cleanup. */
    public void applyQuickActionMode(ActionEngine.ActionMode mode) {
        ActionEngine.ActionMode target = mode == null ? ActionEngine.ActionMode.NONE : mode;
        if (target != ActionEngine.ActionMode.NONE) {
            lastActiveQuickMode = target;
        }
        Config next = config.copy();
        next.actionMode = target;
        next.holdActionAtProxy = (target == ActionEngine.ActionMode.HOLD_AT_PROXY);
        applyConfig(next);
        if (target == ActionEngine.ActionMode.INTERCEPT_WAIT) {
            actionEngine.setInterceptWaitEnabled(true);
            actionEngine.setInterceptWaitAllScope(true);
        } else if (target == ActionEngine.ActionMode.NONE) {
            actionEngine.setInterceptWaitEnabled(false);
            actionEngine.clearAllProxyControls();
        } else {
            actionEngine.setInterceptWaitEnabled(false);
        }
        changes.structure();
        log("Khi gặp API thao tác: " + target.shortTitle(), null);
    }

    /** Human-readable summary of HTTP methods currently intercepted by quick Mode #5. */
    public String interceptMethodsSummary() {
        Set<String> ms = actionEngine.getInterceptWaitMethods();
        if (ms.isEmpty() || ms.size() >= ActionInterceptRule.ALL_METHODS.size()) {
            return "Tất cả Method (kể cả GET)";
        }
        if (ms.equals(ActionEngine.ACTION_METHODS)) {
            return "POST, PUT, PATCH, DELETE (không chặn GET)";
        }
        List<String> ordered = new ArrayList<>();
        for (String m : ActionInterceptRule.ALL_METHODS) {
            if (ms.contains(m)) {
                ordered.add(m);
            }
        }
        return String.join(", ", ordered);
    }

    /** Toggles GET interception from Top Bar; turning GET ON also enables Mode #5 immediately. */
    public void toggleInterceptGetFromHeader(boolean includeGet) {
        actionEngine.toggleInterceptWaitMethod("GET", includeGet);
        if (includeGet && !actionEngine.isInterceptWaitEnabled()) {
            applyQuickActionMode(ActionEngine.ActionMode.INTERCEPT_WAIT);
        } else {
            changes.status();
        }
        log("Chặn chờ duyệt: " + (includeGet ? "Đã bật chặn cả GET" : "Đã bỏ chặn GET")
                + " (" + interceptMethodsSummary() + ").", null);
    }

    /** Sets the quick Mode #5 HTTP methods from Top Bar and activates Mode #5 when requested. */
    public void setInterceptMethodsFromHeader(Collection<String> methods, boolean activateWait) {
        actionEngine.setInterceptWaitMethods(methods);
        if (activateWait) {
            applyQuickActionMode(ActionEngine.ActionMode.INTERCEPT_WAIT);
        } else {
            changes.status();
        }
        log("Chặn chờ duyệt, method: " + interceptMethodsSummary(), null);
    }

    private void syncActionEngine(Config c) {
        actionEngine.setHoldAllActionAtProxy(c.holdActionAtProxy || c.actionMode == ActionEngine.ActionMode.HOLD_AT_PROXY);
        actionEngine.setDefaultLock2xxStrategy(c.lock2xxStrategy);
    }

    public ActionEngine actionEngine() {
        return actionEngine;
    }

    public ActionPolicyLedger actionPolicyLedger() {
        return actionEngine.policyLedger();
    }

    public ActionGateAuditLog actionGateAuditLog() {
        return actionEngine.gateAuditLog();
    }

    public void saveActionPolicies() {
        prefs.set(PREF_ACTION_POLICIES, actionEngine.policyLedger().toJson());
        changes.status();
        changes.structure();
    }

    public void recordGateAuditOutcome(long auditSeq, String finalOutcome) {
        actionEngine.gateAuditLog().updateFinalOutcome(auditSeq, finalOutcome);
    }

    public void saveInterceptRules() {
        prefs.set(PREF_INTERCEPT_RULES, actionEngine.interceptRulesToJson());
        changes.status();
    }

    public PlaceholderCatalog placeholders() {
        return placeholders;
    }

    public void savePlaceholders() {
        prefs.set(PREF_EXCEL_PLACEHOLDERS, placeholders.toJson());
        PathMatch.setActiveCatalog(placeholders);
        PathMatch.notifyCatalogChanged();
        retag();
        changes.status();
    }

    public themythofcrawl.collab.InventoryCatalog inventoryCatalog() {
        return inventoryCatalog;
    }

    public themythofcrawl.collab.TeamSyncService teamSync() {
        return teamSync;
    }

    /** Shared team folder (OneDrive / SharePoint / SMB...) remembered for automatic re-join, or null. */
    public String teamFolder() {
        return prefs.get(PREF_TEAM_FOLDER);
    }

    public void startTeamFolder(java.nio.file.Path folder) throws java.io.IOException {
        teamSync.startFolder(folder);
        prefs.set(PREF_TEAM_FOLDER, folder.toString());
        log("Đồng bộ nhóm qua thư mục chung: " + teamSync.folderDir() + " (không mở cổng mạng)", null);
    }

    public void stopTeamSync() {
        teamSync.stop();
        prefs.set(PREF_TEAM_FOLDER, null);
    }

    public themythofcrawl.collab.GoogleSheetsBridge googleSheets() {
        return googleSheets;
    }

    public void saveCollabPrefs() {
        prefs.set(PREF_COLLAB_MEMBER, inventoryCatalog.memberName());
        prefs.set(PREF_COLLAB_TAGS, inventoryCatalog.exportTagsJson());
        prefs.set(PREF_GSHEETS_URL, googleSheets.webAppUrl());
    }

    static java.util.concurrent.ThreadFactory daemon(String name) {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, name + "-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }

    public Changes changes() {
        return changes;
    }

    public Logbook logbook() {
        return logbook;
    }

    public RoleRequestBuilder builder() {
        return builder;
    }

    public void log(String text, Integer gid) {
        if (aside) {
            return;
        }
        themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.ENGINE,
                (gid != null ? "[" + Text.apiLabel(gid) + "] " : "") + text, "", 0, gid, null);
        Logbook.Line l = logbook.add(text, gid);
        changes.log(l);
        try {
            bridge.out((gid != null ? "[" + Text.apiLabel(gid) + "] " : "") + text);
        } catch (RuntimeException ignored) {
            // the UI log still has it
        }
    }

    // =================================================================== config / roles (global prefs)
    private Config loadConfig() {
        String raw = prefs.get(PREF_CONFIG);
        try {
            return Config.fromMap(raw == null ? null : Json.parseObject(raw));
        } catch (RuntimeException e) {
            return new Config().normalized();
        }
    }

    private void loadRoles() {
        String raw = prefs.get(PREF_ROLES);
        try {
            roles.setAll(raw == null ? Roles.template() : Roles.fromJson(raw));
        } catch (RuntimeException e) {
            roles.setAll(Roles.template());
        }
        String forcedRole = prefs.get(PREF_CRAWL_ROLE);
        crawlRoleOverride = Text.blank(forcedRole) ? null : forcedRole;
        expectedAccess.loadJson(prefs.get(PREF_EXPECTED_ACCESS));
        String op = prefs.get(PREF_ORIGINAL);
        if (op != null) {
            try {
                Role r = Role.fromMap(Json.parse(op), 0);
                originalProfile = new Role(Role.ORIGINAL_PROFILE_NAME, r.enabled(), r.rules());
            } catch (RuntimeException ignored) {
                // keep the empty profile
            }
        }
    }

    public Config config() {
        return config;
    }

    private String compileFilters(Config c) {
        staticExts = Text.parseStaticExtensions(c.staticExt);
        if (c.apiRegex.isBlank()) {
            apiRegex = null;
            return null;
        }
        try {
            apiRegex = Pattern.compile(c.apiRegex);
            return null;
        } catch (PatternSyntaxException e) {
            apiRegex = null;
            return e.getDescription();
        }
    }

    /** Store a new configuration; returns the API regex error, if any. */
    private static void logConfigDiff(Config before, Config after) {
        if (before == null || after == null) {
            return;
        }
        Map<String, Object> a = before.toMap();
        Map<String, Object> b = after.toMap();
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> e : b.entrySet()) {
            if (!java.util.Objects.equals(String.valueOf(a.get(e.getKey())), String.valueOf(e.getValue()))) {
                String k = e.getKey();
                sb.append(sb.length() == 0 ? "" : "; ").append(ConfigWords.name(k)).append(": ").append(Text.shortPath(ConfigWords.value(k, a.get(k)), 40))
                        .append(" thành ").append(Text.shortPath(ConfigWords.value(k, e.getValue()), 40));
            }
        }
        if (sb.length() > 0) {
            themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.CONFIG, "Đổi cài đặt: " + sb, "");
        }
    }

    public String applyConfig(Config next) {
        Config c = next.copy();
        Config old = config;
        logConfigDiff(old, c);
        String err = compileFilters(c);
        config = c;
        syncActionEngine(c);
        prefs.set(PREF_CONFIG, Json.write(c.toMap()));
        if (targets != null && (old.targetAllowPrefix != c.targetAllowPrefix || old.targetIdsAsParams != c.targetIdsAsParams
                || old.targetQueryMode != c.targetQueryMode)) {
            retag();
        }
        if (old.autoSend && !c.autoSend) {
            cancelPending("Đã dừng gửi");
        }
        if (c.threads != sendExec.getMaximumPoolSize()) {
            if (c.threads > sendExec.getMaximumPoolSize()) {
                sendExec.setMaximumPoolSize(c.threads);
                sendExec.setCorePoolSize(c.threads);
            } else {
                sendExec.setCorePoolSize(c.threads);
                sendExec.setMaximumPoolSize(c.threads);
            }
        }
        if (!old.sameTree(c)) {
            changes.structure();
        }
        changes.status();
        return err;
    }

    public Roles roles() {
        return roles;
    }

    public void saveRoles() {
        prefs.set(PREF_ROLES, Roles.toJson(roles.all()));
        changes.status();
    }

    public Role originalProfile() {
        return originalProfile;
    }

    public void saveOriginalProfile(Role profile) {
        originalProfile = new Role(Role.ORIGINAL_PROFILE_NAME, profile.enabled(), profile.rules());
        prefs.set(PREF_ORIGINAL, Json.write(originalProfile.toMap()));
        changes.status();
    }

    /** V_9.3.1: apply the crawl account's header rules to every API already captured (like editing a role). */
    public int applyOriginalProfileToAll() {
        int n = 0;
        for (ApiGroup g : groups()) {
            synchronized (g) {
                applyOriginalProfile(g);
            }
            Audit.recalc(g);
            touch(g);
            n++;
        }
        changes.structure();
        log("Đã áp luật của tài khoản crawl cho " + n + " API đã bắt.", null);
        return n;
    }

    // =================================================================== branches
    public synchronized List<Branch> branches() {
        return new ArrayList<>(branches);
    }

    public synchronized Branch activeBranch() {
        for (Branch b : branches) {
            if (b.id() == activeBranchId) {
                return b;
            }
        }
        return branches.get(branches.size() - 1);
    }

    public synchronized Branch branch(int id) {
        for (Branch b : branches) {
            if (b.id() == id) {
                return b;
            }
        }
        return null;
    }

    public synchronized Branch branchByName(String name) {
        for (Branch b : branches) {
            if (Hierarchy.same(b.name(), name)) {
                return b;
            }
        }
        return null;
    }

    public synchronized Branch findOrCreateBranch(String path, boolean makeActive) {
        String raw = Text.nz(path).trim();
        String clean = raw.contains(">") ? Hierarchy.normalize(raw) : (raw.isEmpty() ? Hierarchy.DEFAULT_PATH : raw);
        Branch b = branchByName(clean);
        if (b == null) {
            b = new Branch(nextBranchId++, clean, null);
            branches.add(b);
            stateDirty = true;
            changes.structure();
        }
        if (makeActive) {
            activeBranchId = b.id();
            stateDirty = true;
            changes.status();
        }
        return b;
    }

    public synchronized void setActiveBranch(int id) {
        if (branch(id) != null) {
            activeBranchId = id;
            stateDirty = true;
            changes.status();
        }
    }

    /** The fixed destination of every new request; only changes when chosen again. */
    public Branch setDestination(String path) {
        Branch b = findOrCreateBranch(path, true);
        synchronized (this) {
            recentDest.remove(b.name());
            recentDest.add(0, b.name());
            while (recentDest.size() > 12) {
                recentDest.remove(recentDest.size() - 1);
            }
        }
        log("Nhánh đích của request mới: " + b.name(), null);
        return b;
    }

    public synchronized List<String> recentDestinations() {
        return new ArrayList<>(recentDest);
    }

    public Branch startNewBranch(String name) {
        Branch b;
        synchronized (this) {
            String raw = Text.nz(name).trim();
            b = new Branch(nextBranchId++, raw.contains(">") ? Hierarchy.normalize(raw) : (raw.isEmpty() ? null : raw), null);
            branches.add(b);
            activeBranchId = b.id();
            stateDirty = true;
        }
        changes.structure();
        log("Chuyển sang " + b.label() + " - các API tiếp theo sẽ được gom vào chức năng này.", null);
        return b;
    }

    /** Rename one branch (its APIs follow). */
    public void renameBranch(int id, String name) {
        Branch b = branch(id);
        if (b == null) {
            return;
        }
        synchronized (this) {
            b.rename(name);
            for (ApiGroup g : allGroups()) {
                if (g.branchId() == id) {
                    g.setBranch(id, b.name());
                    dirtyGroups.add(g);
                }
            }
            stateDirty = true;
        }
        changes.structure();
        log("Đổi tên nhánh thành " + b.label(), null);
    }

    /** Rename a folder prefix everywhere (branches, APIs, remembered places), deeper levels kept. */
    public void renamePrefix(String oldPrefix, String newPrefix) {
        String o = Hierarchy.normalize(oldPrefix);
        String n = Hierarchy.normalize(newPrefix);
        synchronized (this) {
            for (Branch b : branches) {
                if (Hierarchy.matchesPrefix(b.name(), o)) {
                    b.rename(Hierarchy.replacePrefix(b.name(), o, n));
                }
            }
            for (ApiGroup g : allGroups()) {
                if (Hierarchy.matchesPrefix(g.branch(), o)) {
                    g.setBranch(g.branchId(), Hierarchy.replacePrefix(g.branch(), o, n));
                    dirtyGroups.add(g);
                }
            }
            List<BranchRule> rs = new ArrayList<>();
            for (BranchRule r : branchRules) {
                rs.add(Hierarchy.matchesPrefix(r.prefix(), o) ? new BranchRule(Hierarchy.replacePrefix(r.prefix(), o, n), r.roles()) : r);
            }
            branchRules = rs;
            Map<String, String> updatedTypes = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : pathNodeTypes.entrySet()) {
                String k = e.getKey();
                if (Hierarchy.matchesPrefix(k, o)) {
                    updatedTypes.put(Hierarchy.key(Hierarchy.replacePrefix(k, o, n)), e.getValue());
                } else {
                    updatedTypes.put(k, e.getValue());
                }
            }
            pathNodeTypes.clear();
            pathNodeTypes.putAll(updatedTypes);
            Map<String, String> updatedColors = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : pathColors.entrySet()) {
                String k = e.getKey();
                updatedColors.put(Hierarchy.matchesPrefix(k, o) ? Hierarchy.key(Hierarchy.replacePrefix(k, o, n)) : k, e.getValue());
            }
            pathColors.clear();
            pathColors.putAll(updatedColors);
            for (GroupCluster cl : clusters) {
                if (Hierarchy.matchesPrefix(cl.branchPath(), o)) {
                    cl.setBranchPath(Hierarchy.replacePrefix(cl.branchPath(), o, n));
                }
            }
            stateDirty = true;
        }
        int places = book.renamePrefix(o, n);
        book.event(PlacementBook.Action.RENAME, null, null, "", "", o, n, places + " vị trí giữ chỗ cập nhật");
        changes.structure();
        log("Đổi tên nhánh '" + o + "' thành '" + n + "' (đổi theo cả nhánh con).", null);
    }

    /** Delete a branch: its APIs too, or they move up to the parent branch. */
    public void deletePrefix(String prefix, boolean deleteApis) {
        String clean = Hierarchy.normalize(prefix);
        String parent = Hierarchy.depth(clean) > 1 ? Hierarchy.parent(clean) : Hierarchy.ROOT;
        if (parent.equalsIgnoreCase(clean)) {
            parent = Hierarchy.ROOT;
        }
        List<ApiGroup> matched;
        synchronized (this) {
            branches.removeIf(b -> Hierarchy.matchesPrefix(b.name(), clean));
            clusters.removeIf(cl -> Hierarchy.matchesPrefix(cl.branchPath(), clean));
            pathNodeTypes.entrySet().removeIf(e -> Hierarchy.matchesPrefix(e.getKey(), clean));
            pathColors.entrySet().removeIf(e -> Hierarchy.matchesPrefix(e.getKey(), clean));
            if (branches.isEmpty()) {
                branches.add(new Branch(nextBranchId++, parent, null));
            }
            if (branch(activeBranchId) == null) {
                activeBranchId = branches.get(branches.size() - 1).id();
            }
            matched = groupsUnder(clean);
            stateDirty = true;
        }
        Branch fallback = findOrCreateBranch(parent, false);
        if (deleteApis && !matched.isEmpty()) {
            remove(matched, "xóa cả nhánh " + clean);
        } else if (!matched.isEmpty()) {
            moveToBranch(matched, fallback.id(), PlacementBook.Action.MOVE, false,
                    "nhánh " + clean + " bị xóa, API chuyển lên nhánh cha", true);
        }
        changes.structure();
        log("Đã xóa nhánh '" + clean + "'.", null);
    }

    /** Takes a branch away that holds nothing and leads to nothing; the branch new requests go to stays. */
    synchronized boolean dropEmptyBranch(String path) {
        if (!groupsUnder(path).isEmpty() || hidden.values().stream().anyMatch(g -> Hierarchy.matchesPrefix(g.branch(), path))
                || Hierarchy.matchesPrefix(activeBranch().name(), path)
                || branches.stream().anyMatch(b -> Hierarchy.matchesPrefix(b.name(), path) && !Hierarchy.same(b.name(), path))
                || !branches.removeIf(b -> Hierarchy.same(b.name(), path))) {
            return false;
        }
        pathNodeTypes.remove(Hierarchy.key(path));
        pathColors.remove(Hierarchy.key(path));
        stateDirty = true;
        return true;
    }

    /** V_16.15: moving APIs so that it can be taken back exactly. */
    public PlaceMoves moves() {
        return moves;
    }

    /** Every path that exists: branches, APIs, remembered places (with all their levels). */
    public Set<String> knownPaths() {
        Set<String> paths = new java.util.TreeSet<>(Comparator.comparing(Hierarchy::key));
        List<String> raw = new ArrayList<>();
        for (Branch b : branches()) {
            raw.add(b.name());
        }
        for (ApiGroup g : groups()) {
            raw.add(g.branch());
        }
        for (PlacementBook.Record r : book.records()) {
            if (r.place != null) {
                raw.add(r.place);
            }
        }
        for (String p : raw) {
            paths.addAll(Hierarchy.levels(p));
        }
        return paths;
    }

    // =================================================================== node types (Folder / Link / Button / Icon ...)
    public NodeTypeCatalog nodeTypes() {
        return nodeTypes;
    }

    public void saveNodeTypes() {
        prefs.set(PREF_NODE_TYPES, nodeTypes.toJson());
        changes.structure();
    }

    public synchronized String explicitNodeTypeId(String path) {
        if (Text.blank(path)) {
            return null;
        }
        return pathNodeTypes.get(Hierarchy.key(path));
    }

    public NodeTypeCatalog.NodeType nodeTypeOf(String path) {
        String explicit = explicitNodeTypeId(path);
        return nodeTypes.resolveForPath(explicit, Hierarchy.leaf(path));
    }

    public void setPathNodeType(String path, String nodeTypeId) {
        if (Text.blank(path)) {
            return;
        }
        String key = Hierarchy.key(path);
        synchronized (this) {
            if (Text.blank(nodeTypeId)) {
                pathNodeTypes.remove(key);
            } else {
                pathNodeTypes.put(key, nodeTypeId.trim().toLowerCase(java.util.Locale.ROOT));
            }
            stateDirty = true;
        }
        changes.structure();
        changes.status();
    }

    // =================================================================== V_12.8 branch colours
    /** The colour the user picked for exactly this branch (palette key, #hex or "none"), or null. */
    public synchronized String explicitBranchColor(String path) {
        if (Text.blank(path)) {
            return null;
        }
        return pathColors.get(Hierarchy.key(path));
    }

    /** Picks a colour for a branch and everything inside it; null / blank = back to automatic. */
    public void setBranchColor(String path, String colorKey) {
        if (Text.blank(path)) {
            return;
        }
        String key = Hierarchy.key(path);
        String c = themythofcrawl.core.BranchColors.clean(colorKey);
        synchronized (this) {
            if (c == null) {
                pathColors.remove(key);
            } else {
                pathColors.put(key, c);
            }
            stateDirty = true;
        }
        changes.structure();
    }

    /** The colour of a branch's icon: the node type colour, or {@code level:N} for a plain folder. */
    public String iconColorKey(String path) {
        NodeTypeCatalog.NodeType nt = nodeTypeOf(path);
        if (NodeTypeCatalog.DEFAULT_ID.equals(nt.id()) && nt.monogram().isEmpty() && nt.imagePath().isEmpty()
                && "folder".equals(nt.iconKind())) {
            return themythofcrawl.core.BranchColors.LEVEL_PREFIX + Math.max(1, Hierarchy.depth(path));
        }
        String hex = nt.customHex();
        return hex != null && !hex.isBlank() ? hex.toLowerCase(java.util.Locale.ROOT) : nt.colorKey();
    }

    // =================================================================== visual clusters (GroupCluster — zero path mutation)
    public synchronized List<GroupCluster> clusters() {
        return new ArrayList<>(clusters);
    }

    public synchronized List<GroupCluster> clustersInBranch(String branchPath) {
        String key = Hierarchy.key(branchPath);
        List<GroupCluster> out = new ArrayList<>();
        for (GroupCluster cl : clusters) {
            if (cl.branchKey().equals(key)) {
                out.add(cl);
            }
        }
        return out;
    }

    public synchronized GroupCluster clusterById(String clusterId) {
        if (clusterId == null) {
            return null;
        }
        for (GroupCluster cl : clusters) {
            if (clusterId.equals(cl.id())) {
                return cl;
            }
        }
        return null;
    }

    public synchronized GroupCluster clusterOf(int gid) {
        for (GroupCluster cl : clusters) {
            if (cl.contains(gid)) {
                return cl;
            }
        }
        return null;
    }

    /** Gom một nhóm API trong cùng nhánh vào một Cụm hiển thị (KHÔNG đổi branch/path của API). */
    public GroupCluster createCluster(String branchPath, String name, String colorKey, Collection<ApiGroup> gs) {
        if (gs == null || gs.isEmpty()) {
            return null;
        }
        String targetBranch = Text.blank(branchPath) ? gs.iterator().next().branch() : Hierarchy.normalize(branchPath);
        String targetKey = Hierarchy.key(targetBranch);
        List<Integer> memberGids = new ArrayList<>();
        for (ApiGroup g : gs) {
            if (g != null && Hierarchy.key(g.branch()).equals(targetKey)) {
                memberGids.add(g.gid());
            }
        }
        if (memberGids.isEmpty()) {
            return null;
        }
        GroupCluster created;
        synchronized (this) {
            for (GroupCluster existing : clusters) {
                for (int gid : memberGids) {
                    existing.removeGid(gid);
                }
            }
            clusters.removeIf(GroupCluster::isEmpty);
            created = new GroupCluster("CL-" + (nextClusterId++), targetBranch, name, colorKey, false, memberGids);
            clusters.add(created);
            stateDirty = true;
        }
        changes.structure();
        log("Đã gom " + memberGids.size() + " API vào cụm " + created.name() + " ở " + targetBranch
                + ", đường dẫn nhánh giữ nguyên.", null);
        return created;
    }

    public boolean addToCluster(String clusterId, Collection<ApiGroup> gs) {
        if (Text.blank(clusterId) || gs == null || gs.isEmpty()) {
            return false;
        }
        int added = 0;
        synchronized (this) {
            GroupCluster target = clusterById(clusterId);
            if (target == null) {
                return false;
            }
            for (ApiGroup g : gs) {
                if (g == null || !Hierarchy.key(g.branch()).equals(target.branchKey())) {
                    continue;
                }
                for (GroupCluster other : clusters) {
                    if (other != target) {
                        other.removeGid(g.gid());
                    }
                }
                if (target.addGid(g.gid())) {
                    added++;
                }
            }
            clusters.removeIf(GroupCluster::isEmpty);
            if (added > 0) {
                stateDirty = true;
            }
        }
        if (added > 0) {
            changes.structure();
        }
        return added > 0;
    }

    public int removeFromCluster(Collection<ApiGroup> gs) {
        if (gs == null || gs.isEmpty()) {
            return 0;
        }
        int removed = 0;
        synchronized (this) {
            for (ApiGroup g : gs) {
                if (g == null) continue;
                for (GroupCluster cl : clusters) {
                    if (cl.removeGid(g.gid())) {
                        removed++;
                    }
                }
            }
            clusters.removeIf(GroupCluster::isEmpty);
            if (removed > 0) {
                stateDirty = true;
            }
        }
        if (removed > 0) {
            changes.structure();
        }
        return removed;
    }

    public boolean renameCluster(String clusterId, String newName, String newColorKey) {
        synchronized (this) {
            GroupCluster cl = clusterById(clusterId);
            if (cl == null) {
                return false;
            }
            if (!Text.blank(newName)) {
                cl.setName(newName);
            }
            if (!Text.blank(newColorKey)) {
                cl.setColorKey(newColorKey);
            }
            stateDirty = true;
        }
        changes.structure();
        return true;
    }

    public boolean toggleClusterCollapsed(String clusterId) {
        synchronized (this) {
            GroupCluster cl = clusterById(clusterId);
            if (cl == null) {
                return false;
            }
            cl.setCollapsed(!cl.collapsed());
            stateDirty = true;
        }
        changes.structure();
        return true;
    }

    public void setAllClustersCollapsed(boolean collapsed) {
        synchronized (this) {
            for (GroupCluster cl : clusters) {
                cl.setCollapsed(collapsed);
            }
            stateDirty = true;
        }
        changes.structure();
    }

    /** Gỡ Cụm hiển thị: toàn bộ API bên trong trở lại hiển thị trực tiếp trong nhánh (không mất API). */
    public boolean dissolveCluster(String clusterId) {
        GroupCluster removed = null;
        synchronized (this) {
            for (int i = 0; i < clusters.size(); i++) {
                if (clusterId.equals(clusters.get(i).id())) {
                    removed = clusters.remove(i);
                    stateDirty = true;
                    break;
                }
            }
        }
        if (removed != null) {
            changes.structure();
            log("Đã gỡ cụm " + removed.name() + ", các API vẫn ở nhánh " + removed.branchPath(), null);
        }
        return removed != null;
    }

    private synchronized void detachFromClusters(int gid) {
        boolean changed = false;
        for (GroupCluster cl : clusters) {
            if (cl.removeGid(gid)) {
                changed = true;
            }
        }
        if (changed) {
            clusters.removeIf(GroupCluster::isEmpty);
            stateDirty = true;
        }
    }

    // =================================================================== API tags & REFRESH policy
    public ApiTagCatalog tagCatalog() {
        return tagCatalog;
    }

    public void saveTagCatalog() {
        prefs.set(PREF_TAGS, tagCatalog.toJson());
        changes.structure();
    }

    /** Gắn hoặc gỡ tag cho một nhóm API (đồng bộ xuống PlacementBook cho endpoint tương ứng). */
    // =================================================================== V_8.2 bug marks ("Lỗi")
    /** One row of the Lỗi tab: the API and one of its bug marks. */
    public record BugRow(ApiGroup group, themythofcrawl.model.BugMark bug) {
    }

    /** Adds or updates a bug mark; keeps the BUG tag in sync so the API shows it everywhere (tree, table, filters). */
    public void putBug(ApiGroup g, themythofcrawl.model.BugMark b) {
        if (g == null || b == null) {
            return;
        }
        if (tagCatalog.byId(ApiTagCatalog.TAG_BUG) == null) {
            for (ApiTagCatalog.TagDef d : ApiTagCatalog.defaults()) {
                if (ApiTagCatalog.TAG_BUG.equals(d.id())) {
                    tagCatalog.upsert(d);
                    saveTagCatalog();
                }
            }
        }
        g.putBug(b);
        syncBugTag(g);
        log("Đánh dấu lỗi: " + b.shortText() + (b.role().isEmpty() ? "" : " (vai trò " + b.role() + ")") + ", " + g.method() + " "
                + g.path(), g.gid());
    }

    public boolean removeBug(ApiGroup g, String bugId) {
        if (g == null || !g.removeBug(bugId)) {
            return false;
        }
        syncBugTag(g);
        return true;
    }

    void syncBugTag(ApiGroup g) {
        if (g.openBugCount() > 0) {
            g.addTag(ApiTagCatalog.TAG_BUG);
        } else {
            g.removeTag(ApiTagCatalog.TAG_BUG);
        }
        synchronized (this) {
            stateDirty = true;
            dirtyGroups.add(g);
        }
        changes.dirty(g);
        changes.structure();
    }

    // =================================================================== V_10.4 Q&A / Info
    public record QaRow(ApiGroup group, themythofcrawl.model.QaItem item) {
    }

    /** Adds or updates a Q&A / Info item; keeps the Q&A / INFO tags in sync. */
    public void putQa(ApiGroup g, themythofcrawl.model.QaItem q) {
        if (keepQa(g, q)) {
            log(q.kind().label + ": " + Text.shortPath(q.question(), 60) + ", " + g.method() + " " + g.path(), g.gid());
        }
    }

    /** V_16.17: the same without a line in the log: every field is saved on its own while a question is written. */
    public boolean keepQa(ApiGroup g, themythofcrawl.model.QaItem q) {
        if (g == null || q == null) {
            return false;
        }
        for (ApiTagCatalog.TagDef d : ApiTagCatalog.defaults()) {
            if ((ApiTagCatalog.TAG_QA.equals(d.id()) || ApiTagCatalog.TAG_INFO.equals(d.id())) && tagCatalog.byId(d.id()) == null) {
                tagCatalog.upsert(d);
                saveTagCatalog();
            }
        }
        g.putQa(q);
        syncQaTags(g);
        return true;
    }

    public boolean removeQa(ApiGroup g, String id) {
        if (g == null || !g.removeQa(id)) {
            return false;
        }
        syncQaTags(g);
        return true;
    }

    void syncQaTags(ApiGroup g) {
        if (g.hasQa(themythofcrawl.model.QaItem.Kind.QA)) {
            g.addTag(ApiTagCatalog.TAG_QA);
        } else {
            g.removeTag(ApiTagCatalog.TAG_QA);
        }
        if (g.hasQa(themythofcrawl.model.QaItem.Kind.INFO)) {
            g.addTag(ApiTagCatalog.TAG_INFO);
        } else {
            g.removeTag(ApiTagCatalog.TAG_INFO);
        }
        synchronized (this) {
            stateDirty = true;
            dirtyGroups.add(g);
        }
        changes.dirty(g);
        changes.structure();
    }

    public List<QaRow> qaRows() {
        List<QaRow> out = new ArrayList<>();
        List<ApiGroup> all = new ArrayList<>(groups());
        all.addAll(hiddenGroups());
        for (ApiGroup g : all) {
            for (themythofcrawl.model.QaItem q : g.qa()) {
                out.add(new QaRow(g, q));
            }
        }
        out.sort(Comparator.comparingLong((QaRow r) -> r.item().atMs()));
        return out;
    }

    /** Stores a screenshot with the API (converted to PNG unless it already is PNG / JPEG); returns its stored name. */
    public String addQaImage(ApiGroup g, byte[] image) {
        if (g == null || image == null || image.length == 0) {
            return null;
        }
        byte[] data = image;
        String ext = "png";
        boolean png = image.length > 4 && (image[0] & 0xFF) == 0x89 && image[1] == 'P';
        boolean jpg = image.length > 3 && (image[0] & 0xFF) == 0xFF && (image[1] & 0xFF) == 0xD8;
        if (jpg) {
            ext = "jpeg";
        } else if (!png) {
            try {
                java.awt.image.BufferedImage bi = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(image));
                if (bi == null) {
                    return null;
                }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                javax.imageio.ImageIO.write(bi, "png", bo);
                data = bo.toByteArray();
            } catch (java.io.IOException e) {
                return null;
            }
        }
        String name = "qa-img-" + java.util.UUID.randomUUID().toString().substring(0, 8) + "." + ext;
        storage.put(g.gid(), name, data);
        return name;
    }

    /** V_16.14: a question goes to another line of the same API, its pictures with it. */
    void moveQa(ApiGroup from, ApiGroup to, themythofcrawl.model.QaItem q) {
        for (String n : q.images()) {
            byte[] b = qaImage(from, n);
            if (b != null && qaImage(to, n) == null) {
                storage.put(to.gid(), n, b);
            }
        }
        to.putQa(q);
        from.removeQa(q.id());
    }

    public byte[] qaImage(ApiGroup g, String name) {
        if (g == null || Text.blank(name)) {
            return null;
        }
        try {
            Blob b = storage.blob(g.gid(), name);
            return b == null ? null : b.bytes();
        } catch (RuntimeException e) {
            return null;
        }
    }

    // =================================================================== V_10.4 workspace for the next account
    /**
     * State for a child workspace (next account, crawled from the highest account down): the branch tree, branch
     * rules, node types and the Excel list are kept; APIs, dedup memory, places, groups and hits start empty.
     */
    public String templateStateJson() {
        Map<String, Object> m;
        synchronized (this) {
            m = Json.parseObject(stateJson());
        }
        for (String k : List.of("seen", "seen_gid", "clusters", "skipped", "hits", "places")) {
            m.remove(k);
        }
        m.put("next_gid", 1);
        m.put("next_cluster_id", 1);
        m.remove("save");
        return Json.write(m);
    }

    /** Endpoint keys of a reference (parent) workspace, to mark APIs "có ở <tài khoản cha>" / "mới" in this one. */
    private volatile Set<String> referenceKeys = Set.of();
    private volatile String referenceLabel;

    public void setReference(String label, Set<String> keys) {
        referenceLabel = Text.blank(label) ? null : label;
        referenceKeys = keys == null ? Set.of() : Set.copyOf(keys);
        changes.structure();
    }

    public String referenceLabel() {
        return referenceLabel;
    }

    /** null = no reference workspace; true = the parent account also reached this endpoint. */
    public Boolean inReference(ApiGroup g) {
        if (referenceLabel == null || g == null) {
            return null;
        }
        return referenceKeys.contains(endpointKey(g.method(), g.path())) || referenceKeys.contains(endpointKey(g));
    }

    /** Host-independent endpoint identity used to compare accounts: METHOD + path with IDs as {id}, no query. */
    public static String endpointKey(String method, String path) {
        return Text.nz(method).toUpperCase(java.util.Locale.ROOT) + " " + Text.normalizePathIds(themythofcrawl.core.ApiIndex.common(path));
    }

    /** The same, by the API it was found to be. */
    public static String endpointKey(ApiGroup g) {
        return endpointKey(g.method(), keyPath(g.bookKey(), g.path()));
    }

    /** The path part of a "same API" key. */
    public static String keyPath(String bookKey, String path) {
        return bookKey != null && bookKey.lastIndexOf('|') >= 0 ? bookKey.substring(bookKey.lastIndexOf('|') + 1) : path;
    }

    /** Every bug mark of every API (hidden ones included), newest first. */
    public List<BugRow> bugRows() {
        List<BugRow> out = new ArrayList<>();
        List<ApiGroup> all = new ArrayList<>(groups());
        all.addAll(hiddenGroups());
        for (ApiGroup g : all) {
            for (themythofcrawl.model.BugMark b : g.bugs()) {
                out.add(new BugRow(g, b));
            }
        }
        out.sort(Comparator.comparingLong((BugRow r) -> r.bug().atMs()).reversed());
        return out;
    }

    /** Bug list as JSON for the test-management server. */
    public String bugsJson() {
        List<Object> out = new ArrayList<>();
        for (BugRow r : bugRows()) {
            Map<String, Object> m = new LinkedHashMap<>(r.bug().toMap());
            m.put("type_label", r.bug().type().label);
            m.put("owasp", r.bug().type().code);
            m.put("severity_label", r.bug().severity().label);
            m.put("status_label", r.bug().status().label);
            m.put("api", r.group().gid());
            m.put("method", r.group().method());
            m.put("host", r.group().service().hostLabel());
            m.put("path", r.group().path());
            m.put("branch", r.group().branch());
            out.add(m);
        }
        return Json.write(out);
    }

    public int setApiTag(Collection<ApiGroup> gs, String tagId, boolean present) {
        if (gs == null || gs.isEmpty() || Text.blank(tagId)) {
            return 0;
        }
        String norm = ApiTagCatalog.normalizeId(tagId);
        int changed = 0;
        Set<String> touchedKeys = new LinkedHashSet<>();
        for (ApiGroup g : gs) {
            if (g == null) continue;
            boolean c = present ? g.addTag(norm) : g.removeTag(norm);
            if (ApiTagCatalog.TAG_REFRESH.equals(norm) && present) {
                g.setSuspectedRefresh(false);
            }
            if (c) {
                touch(g);
                changed++;
            }
            if (g.bookKey() != null) {
                touchedKeys.add(g.bookKey());
            }
        }
        for (String bk : touchedKeys) {
            if (book.get(bk) != null) {
                book.setTag(bk, norm, present);
                if (ApiTagCatalog.TAG_REFRESH.equals(norm)) {
                    PlacementBook.Record rec = book.get(bk);
                    book.event(PlacementBook.Action.TAG_REFRESH, bk, rec.gid, rec.method, rec.path, null, null,
                            (present ? "Gắn" : "Gỡ") + " nhãn [" + norm + "]");
                }
            }
            // Đồng bộ tag REFRESH cho mọi bản sao cùng endpoint
            if (ApiTagCatalog.TAG_REFRESH.equals(norm)) {
                for (ApiGroup cp : copiesOf(bk)) {
                    if (present ? cp.addTag(norm) : cp.removeTag(norm)) {
                        cp.setSuspectedRefresh(false);
                        touch(cp);
                    }
                }
            }
        }
        if (changed > 0 || !touchedKeys.isEmpty()) {
            synchronized (this) {
                stateDirty = true;
            }
            changes.structure();
        }
        return changed;
    }

    public boolean toggleEndpointTag(String bookKey, String tagId, boolean present) {
        if (Text.blank(bookKey) || Text.blank(tagId)) {
            return false;
        }
        String norm = ApiTagCatalog.normalizeId(tagId);
        boolean changed = book.setTag(bookKey, norm, present);
        for (ApiGroup cp : copiesOf(bookKey)) {
            if (present ? cp.addTag(norm) : cp.removeTag(norm)) {
                if (ApiTagCatalog.TAG_REFRESH.equals(norm) && present) {
                    cp.setSuspectedRefresh(false);
                }
                touch(cp);
                changed = true;
            }
        }
        if (changed) {
            PlacementBook.Record rec = book.get(bookKey);
            if (rec != null && ApiTagCatalog.TAG_REFRESH.equals(norm)) {
                book.event(PlacementBook.Action.TAG_REFRESH, bookKey, rec.gid, rec.method, rec.path, null, null,
                        (present ? "Gắn" : "Gỡ") + " nhãn [Tải lại]");
            }
            synchronized (this) {
                stateDirty = true;
            }
            changes.structure();
        }
        return changed;
    }

    public List<PlacementBook.Record> taggedRecords(String tagId) {
        String norm = Text.blank(tagId) ? null : ApiTagCatalog.normalizeId(tagId);
        List<PlacementBook.Record> out = new ArrayList<>();
        for (PlacementBook.Record r : book.records()) {
            if (norm == null ? !r.tags.isEmpty() : r.tags.contains(norm)) {
                out.add(r);
            }
        }
        return out;
    }

    public Set<String> allUsedTags() {
        Set<String> out = new LinkedHashSet<>();
        for (ApiTagCatalog.TagDef t : tagCatalog.all()) {
            out.add(t.id());
        }
        for (ApiGroup g : groups()) {
            out.addAll(g.tags());
        }
        for (PlacementBook.Record r : book.records()) {
            out.addAll(r.tags);
        }
        return out;
    }

    // =================================================================== groups
    public List<ApiGroup> groups() {
        return snapshot;
    }

    private void refreshSnapshot() {
        snapshot = List.copyOf(groups.values());
    }

    synchronized List<ApiGroup> allGroups() {
        List<ApiGroup> out = new ArrayList<>(groups.values());
        out.addAll(hidden.values());
        return out;
    }

    public synchronized List<ApiGroup> hiddenGroups() {
        return new ArrayList<>(hidden.values());
    }

    public synchronized ApiGroup group(int gid) {
        ApiGroup g = groups.get(gid);
        return g != null ? g : hidden.get(gid);
    }

    public List<ApiGroup> groupsUnder(String prefix) {
        List<ApiGroup> out = new ArrayList<>();
        for (ApiGroup g : groups()) {
            if (Hierarchy.matchesPrefix(g.branch(), prefix)) {
                out.add(g);
            }
        }
        return out;
    }

    public List<ApiGroup> pendingGroups() {
        return groups().stream().filter(ApiGroup::pending).toList();
    }

    public synchronized List<ApiGroup> copiesOf(String key) {
        List<ApiGroup> l = key == null ? null : copies.get(key);
        return l == null ? List.of() : new ArrayList<>(l);
    }

    public synchronized Map<String, List<ApiGroup>> copies() {
        Map<String, List<ApiGroup>> out = new LinkedHashMap<>();
        copies.forEach((k, v) -> out.put(k, new ArrayList<>(v)));
        return out;
    }

    private synchronized void addCopy(ApiGroup g) {
        copies.computeIfAbsent(g.bookKey(), k -> new ArrayList<>()).add(g);
        refreshDupTotals(g.bookKey());
    }

    private synchronized void dropCopy(ApiGroup g) {
        List<ApiGroup> l = copies.get(g.bookKey());
        if (l != null) {
            l.remove(g);
            if (l.isEmpty()) {
                copies.remove(g.bookKey());
            } else {
                refreshDupTotals(g.bookKey());
            }
        }
    }

    private synchronized void refreshDupTotals(String key) {
        List<ApiGroup> l = copies.getOrDefault(key, List.of());
        for (ApiGroup c : l) {
            if (c.dupTotal() != l.size()) {
                c.setDupTotal(l.size());
                changes.dirty(c);
            }
        }
    }

    public synchronized int skippedCount() {
        return skipped;
    }

    public synchronized String lastSkipReason() {
        return lastSkip;
    }

    private synchronized void skip(String reason) {
        skipped++;
        lastSkip = reason;
        changes.status();
    }

    public void touch(ApiGroup g) {
        synchronized (this) {
            dirtyGroups.add(g);
        }
        changes.dirty(g);
    }

    // =================================================================== V_7.0 multi-role crawl
    /** Role forced for the crawl ("Đang crawl bằng"), or null = auto-detect from the request's token / cookie. */
    public String crawlRoleOverride() {
        return crawlRoleOverride;
    }

    public void setCrawlRoleOverride(String roleName) {
        crawlRoleOverride = Text.blank(roleName) ? null : roleName.trim();
        prefs.set(PREF_CRAWL_ROLE, crawlRoleOverride);
        changes.status();
        log("Đang crawl bằng: " + (crawlRoleOverride == null ? "Tự nhận diện theo token/cookie" : crawlRoleOverride), null);
    }

    /** Which role's account sent {@code request}: the override, the detected role, or {@link #CRAWL_ACCOUNT}. */
    public String resolveCrawlRole(byte[] request) {
        String forced = crawlRoleOverride;
        if (forced != null) {
            return forced;
        }
        String found = themythofcrawl.rolereq.CrawlRoleDetector.detect(request, roles.all());
        return found != null ? found : CRAWL_ACCOUNT;
    }

    /** Every role that has crawled at least one API (union of "Thấy bởi"). */
    public Set<String> crawledRoles() {
        Set<String> out = new LinkedHashSet<>();
        for (ApiGroup g : groups()) {
            out.addAll(g.seenBy());
        }
        return out;
    }

    public themythofcrawl.core.ExpectedAccess expectedAccess() {
        return expectedAccess;
    }

    public void saveExpectedAccess() {
        prefs.set(PREF_EXPECTED_ACCESS, expectedAccess.toJson());
        changes.structure();
    }

    /** Builds the role access matrix (Thấy bởi × Gọi được) and BAC findings for {@code gs}. */
    public themythofcrawl.core.AccessMatrix accessMatrix(Collection<ApiGroup> gs) {
        return themythofcrawl.core.AccessMatrix.build(this, gs);
    }

    /** V_10.4: what a held request is, before the user decides: new API, another capture of API n, or a deleted place. */
    public String classifyHeld(themythofcrawl.core.ProxyInterceptQueue.PendingRequest pr) {
        if (pr == null || pr.service() == null) {
            return "API mới";
        }
        String key = same.key(pr.method(), pr.service(), pr.path(), pr.originalRequest());
        List<ApiGroup> cps = copiesOf(key);
        if (!cps.isEmpty()) {
            ApiGroup o = originOf(key);
            return "Trùng " + Text.apiLabel(o != null ? o.gid() : cps.get(0).gid()) + " · " + cps.size() + " lần bắt"
                    + (o != null && !Text.blank(o.branch()) ? " · " + o.branch() : "");
        }
        themythofcrawl.place.PlacementBook.Record rec = book.get(key);
        if (rec != null && !Text.blank(rec.place)) {
            return "Đã xóa trước đây · chỗ cũ " + rec.place;
        }
        return "API mới";
    }

    // =================================================================== capture
    /** V_16.14: which captures are the same API. */
    /** V_16.16: what the user decided on "Đối chiếu". */
    public themythofcrawl.core.Decisions decisions() {
        return decisions;
    }

    /** V_16.16: what was written to the tracking server. */
    public themythofcrawl.core.PushMemory pushes() {
        return pushes;
    }

    private static void put(Map<String, Object> m, String key, Object v) {
        if (v != null) {
            m.put(key, v);
        }
    }

    private synchronized void keepState() {
        stateDirty = true;
    }

    public SameApi sameApi() {
        return same;
    }

    /** V_16.16: the number (STT) of each API. */
    public ApiNumbers numbers() {
        return numbers;
    }

    /** The "same API" key of a request of which only the first line is known (a line of the server). */
    public String placeKey(String method, Service s, String path) {
        return same.key(method, s, path, (String) null);
    }

    public String explainSameApi(ApiGroup g) {
        return same.explain(g);
    }

    /** See {@link SameApi#canonicalPath}. */
    public String canonicalPath(String method, String path, String host) {
        return same.canonicalPath(method, path, host);
    }

    public List<String> pathPatterns() {
        return same.patterns();
    }

    public int addPathPattern(String method, String template) {
        return same.addPattern(method, template);
    }

    public int removePathPattern(String pp) {
        return same.removePattern(pp);
    }

    /** See {@link SameApi#regroup}. */
    public int regroup() {
        return same.regroup();
    }

    void markState() {
        synchronized (this) {
            stateDirty = true;
        }
    }

    /** The line gets another "same API" key; what was remembered for the old one goes along when no other line has it. */
    void rekey(ApiGroup g, String nk) {
        String old = g.bookKey();
        boolean last;
        synchronized (this) {
            dropCopy(g);
            last = copiesOf(old).isEmpty();
            g.setBookKey(nk);
            addCopy(g);
            if (last) {
                for (String k : new ArrayList<>(seenKeys)) {
                    if (k.equals(old) || k.endsWith("|" + old)) {   // else a later request of that key would be skipped unseen
                        seenKeys.remove(k);
                        seenGid.remove(k);
                    }
                }
            }
            if (g.dedupKey() != null) {
                remember(g);
            }
            stateDirty = true;
        }
        book.follow(old, nk, last && !same.old(), g.method(), g.host(), g.path());
        touch(g);
    }

    /** The next request of this API is a known one. */
    synchronized void remember(ApiGroup g) {
        String k = config.dedupPerBranch ? "F" + g.branchId() + "|" + g.bookKey() : g.bookKey();
        g.setDedupKey(k);
        seenKeys.add(k);
        seenGid.putIfAbsent(k, g.gid());
        stateDirty = true;
    }

    /** Keys nothing is captured for any more, written another way ({@link SameApi#upgrade}). */
    void renameKeys(java.util.function.UnaryOperator<String> to) {
        for (PlacementBook.Record r : book.records()) {
            if (copiesOf(r.key).isEmpty()) {
                String k = to.apply(r.key);
                if (!k.equals(r.key)) {
                    book.follow(r.key, k, true, r.method, r.host, r.path);
                }
            }
        }
    }

    public TargetEntry targetMatch(String method, String path, String host) {
        return targetMatch(targets, method, path, host);
    }

    /** V_16.17: also for a list that is only looked at. */
    public TargetEntry targetMatch(TargetList t, String method, String path, String host) {
        if (t == null) {
            return null;
        }
        Config c = config;
        return t.match(method, path, c.targetAllowPrefix, host, c.targetIdsAsParams,
                TargetList.QueryMode.valueOf(c.targetQueryMode.name()));
    }

    /**
     * Cheap checks on the proxy thread before copying anything: OPTIONS/HEAD, static files, and either
     * the Excel list (list-only mode) or the API regex. Returns the skip reason, or null to go on.
     */
    public String quickReject(String method, String path, String host) {
        Config c = config;
        if (c.ignoreOptionsHead && ("OPTIONS".equals(method) || "HEAD".equals(method))) {
            return "không bắt " + method;
        }
        if (c.ignoreStatic && Text.isStaticPath(path, staticExts)) {
            return "file tĩnh";
        }
        if (c.targetOnly && targets != null) {
            return targetMatch(method, path, host) == null ? "không có trong danh sách Excel" : null;
        }
        Pattern rx = apiRegex;
        if (c.apiRegexEnabled && rx != null && !rx.matcher(Text.stripQuery(path)).find()) {
            return "đường dẫn không khớp mẫu";
        }
        return null;
    }

    /** Proxy capture: a cheap check here, the rest on the single capture thread (stable API numbers). */
    public void onProxyMessage(Message msg) {
        Message m = msg;
        Config c = config;
        if (!c.captureEnabled || closed) {
            return;
        }
        if (m.request() != null && HttpBytes.header(m.request(), SKIP_HEADER) != null) {
            // V_11.7: JCrawl's own upload marker is not part of the captured API
            m = new Message(m.service(), HttpBytes.withoutHeader(m.request(), SKIP_HEADER), m.response(), m.url());
        }
        if (m.response() != null && "true".equalsIgnoreCase(HttpBytes.header(m.response(), "X-JCrawl-Held"))) {
            // Đã được bắt bởi onProxyHeldRequest (Phương pháp 1: HOLD_AT_PROXY)
            return;
        }
        String[] rl = Text.requestLine(m.request());
        if (rl == null) {
            return;
        }
        String reason = quickReject(rl[0], rl[1], m.service().host());
        if (reason != null) {
            skip(reason);
            return;
        }
        int dest = activeBranch().id();
        Message mm = m;
        captureExec.execute(() -> safely(() -> process(mm, "Proxy", true, dest)));
    }

    private static final String DEFAULT_HOLD_SPOOF_RESPONSE =
            "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: application/json\r\n"
                    + "X-JCrawl-Held: true\r\n"
                    + "Content-Length: 45\r\n\r\n"
                    + "{\"status\":\"held_by_jcrawl\",\"server_id\":\"kept\"}";

    public ProxyInterceptQueue proxyQueue() {
        return proxyQueue;
    }

    /**
     * Đánh giá toàn diện việc chặn request tại Burp Proxy TRƯỚC khi gửi tới site (V_3.4_beta):
     * <ol>
     *   <li>Ưu tiên số 1: Sổ cái Chính sách Hợp nhất ({@link ActionPolicyLedger}) theo thứ tự ưu tiên từ trên xuống
     *       (hỗ trợ 5 phạm vi Toàn cục / Method / Nhánh / Path / API cụ thể, cả ALLOW lẫn Chặn).</li>
     *   <li>Ưu tiên số 2: Luật Chặn Proxy tương thích ngược ({@link ActionInterceptRule}).</li>
     *   <li>Ưu tiên số 3: Chế độ Chặn Chờ Duyệt trực tiếp ({@code INTERCEPT_WAIT}) theo API/Nhánh/Toàn bộ.</li>
     *   <li>Ưu tiên số 4: Chế độ giữ tại Proxy ({@code HOLD_AT_PROXY}) toàn cục / từng endpoint.</li>
     * </ol>
     * Đồng thời mọi request thuộc giao thức Action (hoặc khớp chính sách) đều được ghi vào
     * {@link ActionGateAuditLog} (cả Bị Chặn lẫn Cho Qua) để người dùng dò &amp; căn chỉnh chính xác.
     */
    private volatile String lastGateSkip = "";

    /** V_11.6: the last request the Chặn gate let through because of its extra scope, and why. */
    public String lastGateSkip() {
        return lastGateSkip;
    }

    /** V_11.6: would the gate's extra scope hold this request? Null = yes, else the reason it passes. */
    public String gateScopeCheck(String method, String host, int port, String path, String url) {
        return GateScope.of(config).rejects(host, port, path, new GateScope.Facts() {
            @Override
            public boolean inBurpScope() {
                return url != null && bridge.inScope(url);
            }

            @Override
            public boolean inExcel() {
                return targetMatch(method, path, host) != null;
            }
        });
    }

    public ProxyInterceptOutcome evaluateProxyIntercept(Service svc, byte[] request, String url) {
        Config c = config;
        if (closed || svc == null || request == null) {
            return null;
        }
        String[] rl = Text.requestLine(request);
        if (rl == null) {
            return null;
        }
        String method = rl[0];
        String path = rl[1];
        String activeBranchName = activeBranch().name();
        boolean isActionProto = ActionEngine.isDestructiveOrMutating(method, path);
        ActionGateAuditLog auditLog = actionEngine.gateAuditLog();

        // 1. Evaluate Unified ActionPolicyLedger FIRST (deterministic priority + explicit ALLOW cuts off all lower rules)
        GateScope gs = GateScope.of(c);
        java.util.function.Predicate<ActionPolicy> skipGate = null;
        if (gs.active()) {
            String why = gs.rejects(svc.host(), svc.port(), path, new GateScope.Facts() {
                @Override
                public boolean inBurpScope() {
                    return url != null && bridge.inScope(url);
                }

                @Override
                public boolean inExcel() {
                    return targetMatch(method, path, svc.host()) != null;
                }
            });
            if (why != null) {
                lastGateSkip = method + " " + Text.stripQuery(path) + ": " + why;
                skipGate = p -> themythofcrawl.core.ProxyGate.ID.equals(p.id());
            }
        }
        ActionPolicyLedger.EvaluationResult ledgerEval = actionEngine.policyLedger()
                .evaluateProxy(activeBranchName, svc.host(), method, path, null, skipGate);
        if (ledgerEval.matched()) {
            ActionPolicy win = ledgerEval.winningPolicy();
            if (c.ignoreStatic && "GET".equalsIgnoreCase(method) && Text.isStaticPath(path, staticExts)
                    && Text.blank(win.pathPattern()) && win.scopeType() != ActionPolicy.ScopeType.API_EXACT) {
                return null;
            }
            actionEngine.policyLedger().recordHit(win.id(), method + " " + path + " (" + activeBranchName + ")");
            ActionPolicy.ProxyEffect eff = win.proxyEffect();
            long seq = auditLog.record(method, svc.host(), path, activeBranchName, isActionProto,
                    eff, win.id(), win.name(), win.scopeType().label, ledgerEval.reasonVi(), null);
            if (eff == ActionPolicy.ProxyEffect.ALLOW_EXPLICIT) {
                return new ProxyInterceptOutcome(ActionInterceptRule.Effect.ALLOW, null, win.toLegacyRule(),
                        "Cho qua: " + win.name(), win, seq);
            }
            if (eff == ActionPolicy.ProxyEffect.PASS_NONE) {
                return null;
            }
            String spoof = (eff == ActionPolicy.ProxyEffect.HOLD_SPOOF || eff == ActionPolicy.ProxyEffect.INTERCEPT_WAIT)
                    ? win.buildSpoofResponse() : null;
            return new ProxyInterceptOutcome(eff.toLegacyEffect(), spoof, win.toLegacyRule(),
                    ledgerEval.reasonVi(), win, seq);
        }

        // 2. Evaluate legacy proactive Proxy Interception Rules (100% compatibility)
        ActionEngine.InterceptDecision decision = actionEngine.evaluateInterceptRules(activeBranchName, svc.host(), method, path);
        if (decision.matched()) {
            ActionInterceptRule rule = decision.rule();
            if (decision.effect() == ActionInterceptRule.Effect.ALLOW) {
                rule.incrementHit();
                long seq = auditLog.record(method, svc.host(), path, activeBranchName, isActionProto,
                        ActionPolicy.ProxyEffect.ALLOW_EXPLICIT, rule.id(), rule.name(), "Luật Proxy",
                        "Cho qua: " + rule.name(), null);
                return new ProxyInterceptOutcome(ActionInterceptRule.Effect.ALLOW, null, rule,
                        "Cho qua: " + rule.name(), null, seq);
            }
            if (c.ignoreStatic && "GET".equalsIgnoreCase(method) && Text.isStaticPath(path, staticExts)
                    && Text.blank(rule.pathPattern())) {
                return null;
            }
            rule.incrementHit();
            ActionPolicy.ProxyEffect pe = ActionPolicy.ProxyEffect.fromLegacy(decision.effect());
            long seq = auditLog.record(method, svc.host(), path, activeBranchName, isActionProto,
                    pe, rule.id(), rule.name(), "Luật Proxy", "Luật: " + rule.name(), null);
            String spoof = (decision.effect() == ActionInterceptRule.Effect.BLOCK_SPOOF
                    || decision.effect() == ActionInterceptRule.Effect.INTERCEPT_WAIT)
                    ? rule.buildSpoofResponse() : null;
            return new ProxyInterceptOutcome(decision.effect(), spoof, rule, "Luật: " + rule.name(), null, seq);
        }

        // 3. Live Interactive Intercept Wait (Mode #5): pause request in Extension queue & wait for user Forward/Drop
        String waitReason = actionEngine.matchInterceptWaitReason(activeBranchName, method, path);
        if (waitReason != null) {
            boolean explicitEndpoint = actionEngine.isEndpointInterceptWait(method, path);
            if (!explicitEndpoint && c.ignoreStatic && "GET".equalsIgnoreCase(method)
                    && Text.isStaticPath(path, staticExts)) {
                return null;
            }
            long seq = auditLog.record(method, svc.host(), path, activeBranchName, isActionProto,
                    ActionPolicy.ProxyEffect.INTERCEPT_WAIT, "", "Chặn chờ duyệt nhanh", "Chặn trực tiếp",
                    waitReason, null);
            return new ProxyInterceptOutcome(ActionInterceptRule.Effect.INTERCEPT_WAIT,
                    DEFAULT_HOLD_SPOOF_RESPONSE, null, waitReason, null, seq);
        }

        // 4. Fallback: global or per-endpoint HOLD_AT_PROXY for Action methods
        if (ActionEngine.isActionMethod(method)) {
            boolean endpointHold = actionEngine.isEndpointProxyHold(method, path);
            boolean holdMode = c.holdActionAtProxy
                    || c.actionMode == ActionEngine.ActionMode.HOLD_AT_PROXY
                    || actionEngine.isHoldAllActionAtProxy()
                    || endpointHold;
            if (holdMode && quickReject(method, path, svc.host()) == null) {
                boolean allowedByFilter = true;
                if (!endpointHold && c.captureEnabled) {
                    String fullUrl = url != null ? url : svc.protocol() + "://" + svc.hostLabel() + path;
                    TargetEntry target = targetMatch(method, path, svc.host());
                    if (filterReason(c, fullUrl, method, path, target) != null) {
                        allowedByFilter = false;
                    }
                }
                if (allowedByFilter) {
                    String holdReason = endpointHold
                            ? ("Giữ ở Proxy: " + method + " " + actionEngine.template(path))
                            : "Giữ ở Proxy (Action API)";
                    long seq = auditLog.record(method, svc.host(), path, activeBranchName, true,
                            ActionPolicy.ProxyEffect.HOLD_SPOOF, "", holdReason,
                            endpointHold ? "API cụ thể" : "Toàn cục", holdReason, null);
                    return new ProxyInterceptOutcome(ActionInterceptRule.Effect.BLOCK_SPOOF,
                            DEFAULT_HOLD_SPOOF_RESPONSE, null, holdReason, null, seq);
                }
            }
        }

        // 5. No blocking policy matched: record Action protocol requests as PASSED (Nguyên bản) so user can probe & calibrate!
        if (isActionProto && !(c.ignoreStatic && Text.isStaticPath(path, staticExts))) {
            auditLog.record(method, svc.host(), path, activeBranchName, true,
                    ActionPolicy.ProxyEffect.PASS_NONE, "", "(không luật)", "Mặc định",
                    "Không luật chặn nào khớp, đi thẳng tới site", null);
        }
        return null;
    }

    /**
     * Phương pháp 1 (HOLD_AT_PROXY): Kiểm tra xem request từ trình duyệt đi qua Proxy có cần được
     * chặn lại trước khi tới Server (để giữ nguyên trạng thái ID trên Server) hay không.
     */
    /**
     * V_7.0 "Thử luật": what the Proxy gate WOULD do with this request, in one Vietnamese sentence.
     * Dry run — records no hit, no audit line, sends nothing.
     */
    public String explainProtection(String method, String host, String path, String branch) {
        Config c = config;
        String m = Text.nz(method).trim().toUpperCase(java.util.Locale.ROOT);
        String b = Text.blank(branch) ? activeBranch().name() : branch;
        String scopeWhy = Text.blank(host) ? null : gateScopeCheck(m, host, 443, path, "https://" + host + Text.nz(path));
        ActionPolicyLedger.EvaluationResult ev = actionEngine.policyLedger().evaluateProxy(b, Text.nz(host), m, path, null,
                scopeWhy == null ? null : p -> themythofcrawl.core.ProxyGate.ID.equals(p.id()));
        String scopeNote = scopeWhy == null ? "" : " (Cổng chặn chung bỏ qua: " + scopeWhy + ")";
        if (!ev.matched() && scopeWhy != null) {
            return "Cho đi bình thường" + scopeNote;
        }
        if (ev.matched()) {
            ActionPolicy win = ev.winningPolicy();
            return themythofcrawl.core.DataProtection.Choice.of(win.proxyEffect()).label + scopeNote + ", theo luật \""
                    + themythofcrawl.core.DataProtection.sentence(win) + "\""
                    + (ev.allMatched().size() > 1 ? " (thắng " + (ev.allMatched().size() - 1) + " luật khác khớp nhưng ưu tiên thấp hơn)" : "");
        }
        ActionEngine.InterceptDecision d = actionEngine.evaluateInterceptRules(b, Text.nz(host), m, path);
        if (d.matched()) {
            return (d.effect() == ActionInterceptRule.Effect.ALLOW ? "Cho đi" : "Chặn") + ", theo luật Proxy kiểu cũ \""
                    + d.rule().name() + "\" (nên bấm Gộp cấu hình cũ)";
        }
        String wait = actionEngine.matchInterceptWaitReason(b, m, path);
        if (wait != null) {
            return "Hỏi tôi trước (cấu hình chặn chờ kiểu cũ): " + wait + " (nên bấm Gộp cấu hình cũ)";
        }
        if (ActionEngine.isActionMethod(m) && (c.holdActionAtProxy || c.actionMode == ActionEngine.ActionMode.HOLD_AT_PROXY
                || actionEngine.isHoldAllActionAtProxy() || actionEngine.isEndpointProxyHold(m, path))) {
            return "Giữ lại, không gửi (công tắc giữ ở Proxy kiểu cũ, nên bấm Gộp cấu hình cũ)";
        }
        return "Cho đi bình thường, không luật nào khớp " + m + " " + path + " ở nhánh " + b;
    }

    public boolean shouldHoldAtProxy(Service svc, byte[] request, String url) {
        ProxyInterceptOutcome outcome = evaluateProxyIntercept(svc, request, url);
        return outcome != null && outcome.shouldBlock();
    }

    /**
     * Phương pháp 1 (HOLD_AT_PROXY): Thu nhận Action request đã được giữ tại Proxy (chưa thực thi trên Server).
     */
    public void onProxyHeldRequest(Service svc, byte[] request, String url) {
        onProxyHeldRequest(svc, request, url, null, null);
    }

    public void onProxyHeldRequest(Service svc, byte[] request, String url, ActionInterceptRule matchedRule) {
        onProxyHeldRequest(svc, request, url, matchedRule, null);
    }

    public void onProxyHeldRequest(Service svc, byte[] request, String url, ActionInterceptRule matchedRule, String customSource) {
        if (closed) {
            return;
        }
        int dest = activeBranch().id();
        String source = !Text.blank(customSource) ? customSource
                : (matchedRule != null ? ("Proxy-Rule[" + matchedRule.name() + "]") : "Proxy-Held");
        Message m = new Message(svc, request, null, url);
        captureExec.execute(() -> safely(() -> process(m, source, false, dest)));
    }

    /** Manual capture from the context menu. */
    public void submitManual(List<Message> ms, boolean applyFilters, int branchId) {
        for (Message m : ms) {
            captureExec.execute(() -> safely(() -> process(m, "Manual", applyFilters, branchId)));
        }
        Branch b = branch(branchId);
        log("Thêm từ Burp: " + ms.size() + " request vào " + (b == null ? "một nhánh" : b.name())
                + (applyFilters ? ", lọc như khi bắt" : "") + ". Không gửi lại.", null);
    }

    void safely(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            bridge.err(Text.EXT_NAME + ": " + e);
            log("Lỗi xử lý: " + e, null);
        }
    }

    /** Wait until queued captures are processed (tests, export). */
    public void awaitCaptures() {
        try {
            captureExec.submit(() -> { }).get(30, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // best effort
        }
    }

    private String filterReason(Config c, String url, String method, String path, TargetEntry target) {
        boolean targetMode = c.targetOnly && targets != null;
        if (c.ignoreOptionsHead && ("OPTIONS".equals(method) || "HEAD".equals(method))) {
            return "không bắt " + method;
        }
        if (c.inScopeOnly && !bridge.inScope(url)) {
            return "out of scope";
        }
        if (c.ignoreStatic && Text.isStaticPath(path, staticExts)) {
            return "file tĩnh";
        }
        if (targetMode) {
            if (target == null) {
                return "không có trong danh sách Excel";
            }
        } else {
            Pattern rx = apiRegex;
            if (c.apiRegexEnabled && rx != null && !rx.matcher(Text.stripQuery(path)).find()) {
                return "đường dẫn không khớp mẫu";
            }
        }
        return null;
    }

    /** The capture pipeline (capture thread). Returns the new API, or null when skipped. */
    public ApiGroup process(Message m, String source, boolean applyFilters, Integer branchId) {
        return process(m, source, applyFilters, branchId, 0, false);
    }

    /**
     * {@code calledAt}: 0 = now. A call of the past ({@link Adopt}) says nothing about what happens now, and nothing is sent or opened
     * for it. {@code once}: when its API turns out to have a line, the call goes to that line.
     */
    ApiGroup process(Message m, String source, boolean applyFilters, Integer branchId, long calledAt, boolean once) {
        boolean past = Adopt.past(source);
        Config c = config;
        String[] rl = Text.requestLine(m.request());
        if (rl == null) {
            return null;
        }
        String method = rl[0];
        String path = rl[1];
        Service svc = m.service();
        String url = m.url() != null ? m.url() : svc.protocol() + "://" + svc.hostLabel() + path;
        Branch feat = branchId != null && branch(branchId) != null ? branch(branchId) : activeBranch();
        String standing = feat.name();
        final String crawlRole = resolveCrawlRole(m.request());
        TargetEntry listed = targetMatch(method, path, svc.host());
        SameApi.Arrival arrival = null;
        String reason = applyFilters ? filterReason(c, url, method, path, listed) : null;
        if (reason == null) {
            arrival = same.arrive(method, svc, path, m.request(), m.response());
        }
        TargetEntry target = same.row(method, path, svc);       // after its reply was looked at: it may not be what the row means
        if (target != null && !target.position().isEmpty() && c.targetUsePosition) {
            feat = findOrCreateBranch(target.position(), false);
        }
        final Branch[] filed = {feat};
        java.util.function.BiConsumer<HitLog.Result, Object[]> hit = (result, extra) -> {
            if (target != null) {
                hits.record(target, result, (Integer) extra[0], method, path.length() > 400 ? path.substring(0, 400) : path,
                        svc.host(), standing, filed[0].name(), source, (String) extra[1]);
                changes.structure();
                synchronized (this) {
                    stateDirty = true;
                }
            }
        };
        String key = null;
        String pkey = reason == null ? arrival.key() : null;
        ApiGroup waiting = reason != null ? null : once ? Adopt.shown(copiesOf(pkey)) : past || m.response() == null ? null : Adopt.waiting(copiesOf(pkey));
        if (waiting != null) {
            same.keep(waiting, arrival.seen(), m.request(), m.response());
            waiting.addSeenBy(crawlRole);
            book.seen(pkey, standing, true);
            hit.accept(HitLog.Result.DUP, new Object[] {waiting.gid(), ""});
            log((once ? "Đã có " + Text.apiLabel(waiting.gid()) + ", ghi thêm lần gọi: " : "Đã có request cho " + Text.apiLabel(waiting.gid())
                    + ", dòng tạo từ server: ") + method + " " + Text.shortPath(path, 60), waiting.gid());
            changes.structure();
            return null;
        }
        if (applyFilters) {
            if (reason != null) {
                skip(reason);
                hit.accept(HitLog.Result.FILTERED, new Object[] {null, reason});
                if ("Manual".equals(source)) {
                    log("Bỏ qua " + method + " " + url + " (" + reason + ")", null);
                }
                return null;
            }
            if (c.dedup) {
                String base = pkey;
                key = c.dedupPerBranch ? "F" + feat.id() + "|" + base : base;
                boolean seen;
                Integer earlier;
                synchronized (this) {
                    seen = seenKeys.contains(key);
                    if (!seen) {
                        seenKeys.add(key);
                        stateDirty = true;
                    }
                    earlier = seenGid.get(key);
                }
                if (seen) {
                    // Same endpoint again: skipped, unless it shows up at a NEW place (another branch than
                    // every copy so far) - then it becomes a duplicate copy to decide on.
                    List<ApiGroup> cps = copiesOf(pkey);
                    boolean newPlace = false;
                    if (c.dupNewPlace && !cps.isEmpty()) {
                        newPlace = true;
                        for (ApiGroup cp : cps) {
                            if (Hierarchy.same(cp.branch(), feat.name())) {
                                newPlace = false;
                                break;
                            }
                        }
                    }
                    if (!newPlace) {
                        // V_7.0: the same endpoint reached by ANOTHER role's UI is not a new API — just "Thấy bởi" +1
                        ApiGroup known = earlier != null ? group(earlier) : null;
                        if (known == null) {
                            known = originOf(pkey);
                        }
                        if (known != null && known.addSeenBy(crawlRole)) {
                            synchronized (this) {
                                stateDirty = true;
                            }
                            touch(known);
                            log("Vai trò " + crawlRole + " cũng gọi " + method + " " + Text.shortPath(path, 60)
                                    + " (" + Text.apiLabel(known.gid()) + "), không tạo bản trùng.", known.gid());
                        }
                        same.keep(known, arrival.seen(), m.request(), m.response());
                        skip("đã có API này");
                        hit.accept(HitLog.Result.DUP, new Object[] {earlier, ""});
                        book.ensure(pkey, method, svc.host(), path);
                        book.seen(pkey, standing, true);
                        if (book.hasTag(pkey, ApiTagCatalog.TAG_REFRESH)) {
                            RecentAction ra = findRecentAction(path, System.currentTimeMillis());
                            book.noteRefresh(pkey, ra != null ? ra.label() : null, standing);
                        }
                        if ("Manual".equals(source)) {
                            log("Bỏ qua " + method + " " + url + " (đã có API này)", null);
                        }
                        return null;
                    }
                }
            }
        }

        // RefreshDetector: ghi nhận các Action API (POST/PUT/PATCH/DELETE) trong cửa sổ 6 giây
        long nowMs = calledAt > 0 ? calledAt : System.currentTimeMillis();
        if (!past && ActionEngine.isActionMethod(method)) {
            recordRecentAction(nowMs, method, path);
        }
        RecentAction recentAct = !past && "GET".equalsIgnoreCase(method) ? findRecentAction(path, nowMs) : null;

        // Placement: a deleted API that comes back returns to its remembered place ('giữ chỗ'); a duplicate
        // met at a new place asks whether to keep it there; new APIs wait (grey) for a confirmation.
        PlacementBook.Record rec = book.get(pkey);
        List<ApiGroup> cps = copiesOf(pkey);
        boolean isTaggedRefresh = rec != null && rec.tags.contains(ApiTagCatalog.TAG_REFRESH);

        // Chính sách REFRESH M2 (AUTO_SKIP_DUP): đã có API GỐC #1 -> bỏ qua bản lặp ở nhánh mới
        if (isTaggedRefresh && !cps.isEmpty() && c.refreshPolicy == Config.RefreshPolicy.AUTO_SKIP_DUP) {
            same.keep(originOf(pkey), arrival.seen(), m.request(), m.response());
            skip("API tải lại, đã có");
            book.noteRefresh(pkey, recentAct != null ? recentAct.label() : null, standing);
            book.seen(pkey, standing, true);
            ApiGroup origin = originOf(pkey);
            book.event(PlacementBook.Action.REFRESH_SKIP, pkey, origin != null ? origin.gid() : null, method, path,
                    standing, origin != null ? origin.branch() : rec.place,
                    "Bỏ qua lần tải lại" + (recentAct != null ? " sau " + recentAct.label() : ""));
            hit.accept(HitLog.Result.DUP, new Object[] {origin != null ? origin.gid() : null, "Bỏ qua tải lại"});
            changes.structure();
            return null;
        }

        boolean pending = c.confirmNewApis;
        PlacementBook.Action action = pending ? PlacementBook.Action.PENDING : PlacementBook.Action.CAPTURE;
        PlaceHint hint = null;
        if (!cps.isEmpty()) {
            pending = true;
            action = PlacementBook.Action.DUP;
        } else if (rec != null && rec.place != null && c.restoreKnownPlace && !Hierarchy.same(rec.place, feat.name())) {
            boolean oldExists = branchByName(rec.place) != null;
            String foundAt = feat.name();
            feat = findOrCreateBranch(rec.place, false);
            hint = new PlaceHint(feat.name(), foundAt, !oldExists, rec.deleted);
            pending = true;
            action = PlacementBook.Action.RETURN;
        }
        filed[0] = feat;
        List<RoleScopes.Indexed> eff = RoleScopes.effective(roles.all(), feat.name(), branchRules, null);

        int gid = saver.newGid();
        Blob req = storage.put(gid, GroupCodec.ORIG_REQ, m.request());
        Blob resp = m.response() != null ? storage.put(gid, GroupCodec.ORIG_RESP, m.response()) : null;
        ApiGroup g = new ApiGroup(gid, svc, method, path, url, source, feat.id(), feat.name(), req, resp, Clock.hms(nowMs),
                nowMs);
        g.setBare(Adopt.FROM_SERVER.equals(source));
        g.setCapturedAtBranch(standing);
        g.addMachine(machine);
        g.addSeenBy(crawlRole);
        g.setTarget(target);
        g.setBookKey(pkey);
        if (arrival.seen() != null) {
            g.setOp(arrival.seen().op());
            g.addCall(arrival.seen());
        }
        g.setPending(pending);
        g.setPlaceHint(hint);
        boolean isHeld = "Proxy-Held".equals(source)
                || (source != null && (source.startsWith("Proxy-Rule[") || source.startsWith("Proxy-Wait[") || source.contains("Chặn")))
                || (m.response() != null && "true".equalsIgnoreCase(HttpBytes.header(m.response(), "X-JCrawl-Held")));
        if (isHeld) {
            g.setHeldAtProxy(true);
            g.setActiveIdNote("Đã chặn ở Proxy (Chưa gửi, bấm Gửi để gửi)");
        } else if (m.response() != null) {
            g.setOrigMeta(HttpBytes.statusCode(m.response()), HttpBytes.bodyLength(m.response()));
            actionEngine.harvest(method, path, m.request(), m.response(),
                    g.origStatus() != null ? g.origStatus() : 0, gid);
        }
        Integer autoProd = actionEngine.findProducerGid(path);
        if (autoProd != null && autoProd != gid) {
            g.setProducerGid(autoProd);
        }
        PlacementBook.Record ensured = book.ensure(pkey, method, svc.host(), path);
        // Kế thừa tag đã gắn cho endpoint
        for (String t : ensured.tags) {
            g.addTag(t);
        }
        // Tự phát hiện GET chạy ngay sau hành động (suspected REFRESH)
        if ("GET".equalsIgnoreCase(method) && recentAct != null) {
            String resKey = actionEngine.resource(path);
            boolean sameResource = !Text.blank(resKey) && resKey.equalsIgnoreCase(recentAct.resourceKey());
            if (isTaggedRefresh) {
                g.setTriggeredByAction(recentAct.label());
                book.noteRefresh(pkey, recentAct.label(), standing);
            } else if (c.autoDetectRefresh && (!cps.isEmpty() || sameResource)) {
                g.setSuspectedRefresh(true);
                g.setTriggeredByAction(recentAct.label());
                book.noteRefresh(pkey, recentAct.label(), standing);
            }
        }
        g.setDupNo(book.nextCopyNo(pkey));
        g.setDupPending(!cps.isEmpty());
        if (cps.isEmpty()) {
            book.live(pkey, gid, pending);
            book.setOrigin(pkey, gid, feat.name());
        }
        book.seen(pkey, standing, false);
        if (!pending) {
            book.setPlace(pkey, feat.name());
        }
        if (!cps.isEmpty()) {
            ApiGroup first = originOf(pkey);
            if (first == null) {
                first = cps.stream().min(Comparator.comparingInt(ApiGroup::dupNo)).orElse(cps.get(0));
            }
            book.event(action, pkey, gid, method, path, first.branch(), feat.name(),
                    "bản #" + g.dupNo() + "; gốc #" + first.dupNo() + " (API #" + first.gid() + ") đang ở " + first.branch());
        } else if (hint != null) {
            book.event(action, pkey, gid, method, path, hint.found(), feat.name(), "từng ở đây (đã xóa " + hint.deleted()
                    + " lần); vừa gặp tại " + hint.found() + (hint.oldMissing() ? "; nhánh cũ đã bị xóa nên được tạo lại" : ""));
        } else {
            book.event(action, pkey, gid, method, path, Hierarchy.same(standing, feat.name()) ? null : standing, feat.name(),
                    target != null && !target.position().isEmpty() ? "theo dòng Excel" : "");
        }
        if (key != null) {
            g.setDedupKey(key);
            synchronized (this) {
                seenGid.put(key, gid);
            }
        } else if (c.dedup && ("Manual".equals(source) || past)) {
            // V_16.15: added by hand, and known from now on: the browser asking for it again is no new API
            String k = c.dedupPerBranch ? "F" + feat.id() + "|" + pkey : pkey;
            synchronized (this) {
                if (seenKeys.add(k)) {
                    seenGid.put(k, gid);
                    g.setDedupKey(k);
                    stateDirty = true;
                }
            }
        }
        hit.accept(HitLog.Result.NEW, new Object[] {gid, cps.isEmpty() ? "" : "bản trùng #" + g.dupNo()});
        g.origResult().setTabName(Text.repeaterTabName(gid, method, path, "00_Original_Crawl", c.shortPathLen, feat.id(),
                c.includeBranchInTab));
        g.setResults(makeResults(g, eff, c));
        applyOriginalProfile(g);
        g.origResult().setStatus(g.origStatus());
        g.origResult().setLength(g.origLength());
        Audit.recalc(g);

        boolean autoHideRefresh = isTaggedRefresh && !cps.isEmpty() && c.refreshPolicy == Config.RefreshPolicy.AUTO_HIDE;
        synchronized (this) {
            if (autoHideRefresh) {
                g.setHidden(true);
                g.setDupPending(false);
                g.setPending(false);
                hidden.put(gid, g);
            } else {
                groups.put(gid, g);
            }
            refreshSnapshot();
            dirtyGroups.add(g);
        }
        addCopy(g);
        if (autoHideRefresh) {
            book.event(PlacementBook.Action.HIDE, pkey, gid, method, path, feat.name(), null,
                    "Tự ẩn vì là lần tải lại");
            changes.structure();
        } else {
            // Chính sách REFRESH M3 (AUTO_CLUSTER): tự gom vào Cụm [Auto-Refresh] trong nhánh
            if (isTaggedRefresh && c.refreshPolicy == Config.RefreshPolicy.AUTO_CLUSTER) {
                autoClusterRefresh(g);
            }
            changes.added(g);
            var recordedMeta = inventoryCatalog.recordLocalCapture(g);
            if (recordedMeta != null) {
                teamSync.broadcastEndpoint(recordedMeta);
            }
        }
        String note = "";
        if (g.results().isEmpty()) {
            note += " (không có role nào bật - chỉ lưu API gốc)";
        }
        if (!g.origResult().rules().isEmpty()) {
            note += " (API gốc áp profile: " + g.origResult().rules().size() + " luật)";
        }
        if (target != null) {
            note += " (khớp dòng STT " + target.sttText() + " trong file Excel)";
        }
        if (g.heldAtProxy()) {
            note += " [Đã chặn ở Proxy - site giữ nguyên cho tới khi bấm Gửi]";
        }
        if (isTaggedRefresh) {
            note += " [nhãn Tải lại]";
        } else if (g.suspectedRefresh()) {
            note += " [có thể là tải lại sau " + g.triggeredByAction() + "]";
        }
        log("Bắt từ " + source + " [" + crawlRole + "]: " + method + " " + url + ", có " + g.results().size()
                + " vai trò" + note, gid);
        if (!autoHideRefresh && c.autoRepeater && !past) {
            toRepeater(g, defaultTargets(g, false), false);
        }
        if (!autoHideRefresh && c.autoSend && !g.heldAtProxy() && !past) {
            List<RoleResult> t = new ArrayList<>(g.results());
            if (c.autoSendOriginal) {
                t.add(0, g.origResult());
            }
            if (!t.isEmpty()) {
                replay(g, t);
            }
        }
        return g;
    }

    private synchronized void recordRecentAction(long nowMs, String method, String path) {
        String cleanPath = Text.stripQuery(path);
        recentActions.addFirst(new RecentAction(nowMs, method, cleanPath, actionEngine.resource(path),
                method + " " + Text.shortPath(cleanPath, 36)));
        while (recentActions.size() > 16) {
            recentActions.removeLast();
        }
    }

    private synchronized RecentAction findRecentAction(String getPath, long nowMs) {
        String resKey = actionEngine.resource(getPath);
        RecentAction fallback = null;
        var it = recentActions.iterator();
        while (it.hasNext()) {
            RecentAction ra = it.next();
            if (nowMs - ra.ts() > 6000L) {
                it.remove();
                continue;
            }
            if (!Text.blank(resKey) && resKey.equalsIgnoreCase(ra.resourceKey())) {
                return ra;
            }
            if (fallback == null) {
                fallback = ra;
            }
        }
        return fallback;
    }

    private void autoClusterRefresh(ApiGroup g) {
        String branchPath = g.branch();
        GroupCluster existing = null;
        for (GroupCluster cl : clustersInBranch(branchPath)) {
            if ("Auto-Refresh".equalsIgnoreCase(cl.name())) {
                existing = cl;
                break;
            }
        }
        if (existing != null) {
            addToCluster(existing.id(), List.of(g));
        } else {
            createCluster(branchPath, "Auto-Refresh", "warn", List.of(g));
        }
    }

    private List<RoleResult> makeResults(ApiGroup g, List<RoleScopes.Indexed> eff, Config c) {
        List<RoleResult> out = new ArrayList<>();
        for (RoleScopes.Indexed ir : eff) {
            Role role = ir.role();
            String display = Text.displayRoleName(role.name(), ir.index(), c.numberRolesInTab);
            RoleResult r = new RoleResult(display, role.name(), ir.index(), false, role.strippedAuth(), role.rules());
            r.setId(g.nextResultId());
            r.setTabName(Text.repeaterTabName(g.gid(), g.method(), g.path(), display, c.shortPathLen, g.branchId(),
                    c.includeBranchInTab));
            out.add(r);
        }
        return out;
    }

    /** Snapshot the API gốc profile's rules onto the original row (like role rules at capture time). */
    private void applyOriginalProfile(ApiGroup g) {
        Role prof = originalProfile;
        List<HeaderRule> rules = prof.enabled() ? prof.rules() : List.of();
        g.origResult().setRules(rules);
        g.origResult().setRoleName(Role.ORIGINAL_LABEL + (rules.isEmpty() ? "" : " + " + rules.size() + " luật"));
    }

    // =================================================================== requests
    /** Bytes a row sends: hand-edited request, the original, or the variant of the role as it is now (V_16.21), built on demand. */
    public byte[] requestOf(ApiGroup g, RoleResult r) {
        return requestOf(g, r, roleDesk.rules(r));
    }

    private byte[] requestOf(ApiGroup g, RoleResult r, List<HeaderRule> rules) {
        if (r.customRequest() != null) {
            return r.customRequest().bytes();
        }
        byte[] orig = g.bare() ? null : Blob.bytesOf(g.origRequest());
        if (orig == null) {
            return null;
        }
        if (r.original() && rules.isEmpty()) {
            return orig;
        }
        return builder.build(orig, rules);
    }

    /** V_16.21: what the next request of this row is built with (the login of the role as it is now). */
    public List<HeaderRule> rulesNow(RoleResult r) {
        return roleDesk.rules(r);
    }

    /** V_16.21: null = a role can get this name; {@code but} = the role that is to get it. */
    public String wrongRoleName(String name, String but) {
        return roleDesk.wrongName(name, but);
    }

    /** V_16.21: the role and everything that was kept under its old name. */
    public boolean renameRole(String from, String to) {
        return roleDesk.rename(from, to);
    }

    /** V_16.21: what is left of a deleted role called {@code name} is kept under another name, which is returned; null = nothing is left. */
    public String setRoleAside(String name) {
        return roleDesk.setAside(name);
    }

    /** V_16.21: and back again. */
    public void renameLeftRole(String from, String to) {
        roleDesk.move(from, to);
        changes.structure();
    }

    /** The request that produced the shown response: the one really sent if it differed, else the built one. */
    public byte[] shownRequestOf(ApiGroup g, RoleResult r) {
        if (r.sentRequest() != null && r.responseBlob() != null) {
            byte[] b = r.sentRequest().bytes();
            if (b != null) {
                return b;
            }
        }
        return r.responseBlob() != null ? requestOf(g, r, r.rules()) : requestOf(g, r);
    }

    /** V_16.21: what a request editor shows: what was typed since the last answer, else the request of that answer. */
    public byte[] editedRequestOf(ApiGroup g, RoleResult r) {
        return r.editedSince() && r.customRequest() != null ? r.customRequest().bytes() : shownRequestOf(g, r);
    }

    public byte[] responseOf(ApiGroup g, RoleResult r) {
        if (r.responseBlob() != null) {
            return r.responseBlob().bytes();
        }
        return r.original() ? Blob.bytesOf(g.origResponse()) : null;
    }

    public void setCustomRequest(ApiGroup g, RoleResult r, byte[] request) {
        exchanges.custom(g, r, request);
        touch(g);
    }

    /** What a plain Send / Push acts on: every role, or the original when the API has no role. */
    public List<RoleResult> defaultTargets(ApiGroup g, boolean includeOriginal) {
        if (g.results().isEmpty()) {
            return List.of(g.origResult());
        }
        List<RoleResult> out = new ArrayList<>();
        if (includeOriginal) {
            out.add(g.origResult());
        }
        out.addAll(g.results());
        return out;
    }

    /** Entries of one API to push / send: optionally the original, then the chosen roles. */
    public static List<RoleResult> selectTargets(ApiGroup g, boolean includeOriginal, Collection<String> roleNames,
                                                 boolean onlyFlagged) {
        List<RoleResult> out = new ArrayList<>();
        if (includeOriginal) {
            out.add(g.origResult());
        }
        for (RoleResult r : g.results()) {
            if (!roleNames.contains(r.roleName())) {
                continue;
            }
            if (onlyFlagged && !Audit.level(g, r).flagged()) {
                continue;
            }
            out.add(r);
        }
        return out;
    }

    /** [(role display name, number of APIs having it)] in role order. */
    public static List<Map.Entry<String, Integer>> roleNamesIn(Collection<ApiGroup> gs) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, int[]> order = new HashMap<>();
        for (ApiGroup g : gs) {
            for (RoleResult r : g.results()) {
                counts.computeIfAbsent(r.roleName(), k -> {
                    order.put(k, new int[] {r.roleIndex(), order.size()});
                    return new int[1];
                })[0]++;
            }
        }
        List<Map.Entry<String, Integer>> out = new ArrayList<>();
        counts.keySet().stream().sorted(Comparator.comparingInt((String k) -> order.get(k)[0]).thenComparingInt(k -> order.get(k)[1]))
                .forEach(k -> out.add(Map.entry(k, counts.get(k)[0])));
        return out;
    }
    // =================================================================== sending
    /** A request waiting in / running from the send queue. */
    public record Work(ApiGroup group, RoleResult result, byte[] override, String note, boolean forceRaw, boolean quiet) {
        public Work(ApiGroup group, RoleResult result) {
            this(group, result, null, "", false, false);
        }

        public Work(ApiGroup group, RoleResult result, byte[] override, String note, boolean forceRaw) {
            this(group, result, override, note, forceRaw, false);
        }
    }

    private static final Set<String> BUSY = Set.of(ResultState.QUEUED, ResultState.SENDING, ResultState.RETRY);

    public ActionEngine.ActionMode effectiveActionMode(ApiGroup g) {
        ActionEngine.ActionMode fallback = (g != null && g.actionModeOverride() != null)
                ? g.actionModeOverride()
                : (config.actionMode != null ? config.actionMode : ActionEngine.ActionMode.NONE);
        if (g == null) {
            return fallback;
        }
        ActionPolicyLedger.EvaluationResult ev = actionEngine.policyLedger().evaluateReplay(
                g.branch(), g.host(), g.method(), g.path(), g.gid(), fallback);
        return ev.effectiveReplayMode() != null ? ev.effectiveReplayMode() : fallback;
    }

    /**
     * Đặt hoặc nhả chế độ xử lý Action cho một API cụ thể một cách nguyên tử (V_3.4_beta):
     * luôn dọn sạch cờ HOLD_AT_PROXY / INTERCEPT_WAIT cũ khi chuyển chế độ hoặc nhả về NONE/null,
     * đồng thời đồng bộ vào Sổ cái Chính sách Hợp nhất để người dùng luôn kiểm soát được.
     */
    public void setApiActionMode(ApiGroup g, ActionEngine.ActionMode mode) {
        if (g == null) return;
        g.setActionModeOverride(mode);

        // Atomic cleanup of stale per-endpoint flags first so switching/unselecting ALWAYS releases cleanly!
        if (mode != ActionEngine.ActionMode.HOLD_AT_PROXY) {
            actionEngine.setEndpointProxyHold(g.method(), g.path(), false);
        }
        if (mode != ActionEngine.ActionMode.INTERCEPT_WAIT) {
            actionEngine.setEndpointInterceptWait(g.method(), g.path(), false);
        }

        // Remove any previously auto-synced API_EXACT quick-strategy policy for this API before adding the new one
        String quickPolId = "pol-api-" + g.gid();
        if (actionEngine.policyLedger().findById(quickPolId) != null) {
            actionEngine.policyLedger().delete(quickPolId, "Đổi chiến lược API #" + g.gid());
        }

        if (mode == ActionEngine.ActionMode.HOLD_AT_PROXY) {
            actionEngine.setEndpointProxyHold(g.method(), g.path(), true);
            long now = System.currentTimeMillis();
            actionEngine.policyLedger().upsert(new ActionPolicy(
                    quickPolId, "Giữ ở Proxy cho " + Text.apiLabel(g.gid()) + " " + g.method() + " " + Text.shortPath(g.path(), 32),
                    "Tạo từ Chiến lược riêng của API #" + g.gid(), true, 0,
                    ActionPolicy.ScopeType.API_EXACT, List.of(), true, g.host(),
                    ActionPolicy.PathMatchType.TEMPLATE, actionEngine.template(g.path()), g.gid(),
                    List.of(g.method()), ActionPolicy.Stage.BOTH, ActionPolicy.ProxyEffect.HOLD_SPOOF,
                    ActionEngine.ActionMode.HOLD_AT_PROXY, 200, null, null, "",
                    now, now, "Chiến lược API #" + g.gid(), 0L, "", 0));
            saveActionPolicies();
        } else if (mode == ActionEngine.ActionMode.INTERCEPT_WAIT) {
            actionEngine.setEndpointInterceptWait(g.method(), g.path(), true);
            actionEngine.setInterceptWaitEnabled(true);
            long now = System.currentTimeMillis();
            actionEngine.policyLedger().upsert(new ActionPolicy(
                    quickPolId, "Chặn chờ duyệt " + Text.apiLabel(g.gid()) + " " + g.method() + " " + Text.shortPath(g.path(), 32),
                    "Tạo từ Chiến lược riêng của API #" + g.gid(), true, 0,
                    ActionPolicy.ScopeType.API_EXACT, List.of(), true, g.host(),
                    ActionPolicy.PathMatchType.TEMPLATE, actionEngine.template(g.path()), g.gid(),
                    List.of(g.method()), ActionPolicy.Stage.BOTH, ActionPolicy.ProxyEffect.INTERCEPT_WAIT,
                    ActionEngine.ActionMode.INTERCEPT_WAIT, 200, null, null, "",
                    now, now, "Chiến lược API #" + g.gid(), 0L, "", 0));
            saveActionPolicies();
        } else if (mode == ActionEngine.ActionMode.NONE) {
            // Explicitly pin passthrough if needed and persist cleanup
            saveActionPolicies();
        } else if (mode != null) {
            long now = System.currentTimeMillis();
            actionEngine.policyLedger().upsert(new ActionPolicy(
                    quickPolId, mode.shortTitle() + " cho " + Text.apiLabel(g.gid()) + " " + g.method() + " " + Text.shortPath(g.path(), 28),
                    "Tạo từ Chiến lược riêng của API #" + g.gid(), true, 0,
                    ActionPolicy.ScopeType.API_EXACT, List.of(), true, g.host(),
                    ActionPolicy.PathMatchType.TEMPLATE, actionEngine.template(g.path()), g.gid(),
                    List.of(g.method()), ActionPolicy.Stage.REPLAY_EXEC, ActionPolicy.ProxyEffect.PASS_NONE,
                    mode, 200, null, g.producerGid(), "",
                    now, now, "Chiến lược API #" + g.gid(), 0L, "", 0));
            saveActionPolicies();
        } else {
            saveActionPolicies();
        }

        g.setActiveIdNote(mode == null
                ? "Theo mặc định (" + config.actionMode.shortTitle() + ")"
                : (mode == ActionEngine.ActionMode.NONE ? null : mode.shortTitle()));
        touch(g);
        changes.structure();
        log("Cách xử lý của " + Text.apiLabel(g.gid()) + ": " + (mode == null ? "Theo mặc định" : mode.label), g.gid());
    }

    /**
     * Nhả hoàn toàn 1 API về trạng thái Nguyên bản (NONE): gỡ toàn bộ chặn Proxy, bỏ override cũ,
     * và tùy chọn chèn ngoại lệ ALLOW ở độ ưu tiên cao nhất nếu đang có luật toàn cục/nhánh chặn nó.
     */
    public void releaseApiToNone(ApiGroup g, boolean addExplicitAllowOverride) {
        if (g == null) return;
        actionEngine.setEndpointProxyHold(g.method(), g.path(), false);
        actionEngine.setEndpointInterceptWait(g.method(), g.path(), false);
        actionEngine.policyLedger().clearScope(ActionPolicy.ScopeType.API_EXACT, g.path(), g.gid());
        g.setActionModeOverride(ActionEngine.ActionMode.NONE);
        g.setActiveIdNote(null);
        if (addExplicitAllowOverride) {
            long now = System.currentTimeMillis();
            actionEngine.policyLedger().createAtTop(new ActionPolicy(
                    null, "Cho qua nguyên bản " + Text.apiLabel(g.gid()) + " " + g.method() + " " + Text.shortPath(g.path(), 32),
                    "API này đi thẳng (bỏ qua các luật chặn khác)", true, 0,
                    ActionPolicy.ScopeType.API_EXACT, List.of(), true, g.host(),
                    ActionPolicy.PathMatchType.TEMPLATE, same.template(g), g.gid(),
                    List.of(g.method()), ActionPolicy.Stage.BOTH, ActionPolicy.ProxyEffect.ALLOW_EXPLICIT,
                    ActionEngine.ActionMode.NONE, 200, null, null, "",
                    now, now, "Đi thẳng API #" + g.gid(), 0L, "", 0));
        }
        saveActionPolicies();
        touch(g);
        changes.structure();
        log(Text.apiLabel(g.gid()) + " đi thẳng tới site"
                + (addExplicitAllowOverride ? ", đã thêm luật Cho qua." : "."), g.gid());
    }

    /**
     * Nút Nhả khẩn cấp toàn hệ thống (Reset All to NONE):
     * tắt toàn bộ chặn Proxy, đưa mọi chính sách vào Thùng rác Undo, đặt chế độ toàn cục về NONE,
     * và xóa mọi actionModeOverride trên tất cả các API đã bắt.
     */
    public int resetAllActionControls() {
        int clearedPolicies = actionEngine.policyLedger().size();
        actionEngine.clearAllProxyControls();
        Config next = config.copy();
        next.actionMode = ActionEngine.ActionMode.NONE;
        next.holdActionAtProxy = false;
        applyConfig(next);
        for (ApiGroup g : allGroups()) {
            if (g.actionModeOverride() != null || g.activeIdNote() != null) {
                g.setActionModeOverride(null);
                g.setActiveIdNote(null);
                touch(g);
            }
        }
        saveInterceptRules();
        saveActionPolicies();
        changes.structure();
        log("Đã đặt lại: tắt mọi chặn; đã đưa " + clearedPolicies
                + " chính sách vào Thùng rác Undo và tắt sạch mọi chặn Proxy.", null);
        return clearedPolicies;
    }

    // =================================================================== Live Request Composer (V_3.4_beta)
    /** V_16.12: the composer (edit / send a request by hand) lives in {@link RequestComposer}. */
    private final RequestComposer composer = new RequestComposer(this);


    /** V_16.13: keeps the 2xx of every API and what gets replaced ("Bản cũ"). */
    final ExchangeKeeper exchanges = new ExchangeKeeper(this);

    /** V_16.13 "Dùng bản này": see {@link ExchangeKeeper#use}. Sends nothing. */
    public boolean useExchange(ApiGroup g, RoleResult row, themythofcrawl.model.Exchange x, String why) {
        if (!exchanges.use(g, row, x, why)) {
            return false;
        }
        same.shows(g);   // it may have another address now
        return true;
    }

    /** V_16.13 "Dùng lại" a "Bản cũ": see {@link ExchangeKeeper#useVersion}. Sends nothing. */
    public boolean useVersion(ApiGroup g, int versionId) {
        if (!exchanges.useVersion(g, versionId)) {
            return false;
        }
        same.shows(g);
        return true;
    }

    /** V_16.13: the crawl account's best answer, which role answers are compared with (never the error of a resend). */
    public byte[] baselineOf(ApiGroup g) {
        return Blob.bytesOf(themythofcrawl.core.AccessMatrix.baseline(g));
    }

    /** V_16.12: see {@link RequestComposer#sendAdHocRequest}. */
    public AdHocSendResult sendAdHocRequest(
            Service svc,
            byte[] rawRequest,
            Role applyRole,
            ApiGroup sourceApi,
            ActionEngine.ActionMode sendActionMode) {
        return composer.sendAdHocRequest(svc, rawRequest, applyRole, sourceApi, sendActionMode);
    }

    /** V_16.12: see {@link RequestComposer#updateApiRequestFromComposer}. */
    public boolean updateApiRequestFromComposer(
            ApiGroup g,
            RoleResult targetRow,
            Service newService,
            byte[] editedRequest,
            byte[] latestResponse) {
        return composer.updateApiRequestFromComposer(g, targetRow, newService, editedRequest, latestResponse);
    }

    /** V_16.21: see {@link RequestComposer#save}. */
    public Runnable saveComposed(ApiGroup g, RoleResult row, Service to, byte[] request, byte[] answer) {
        return composer.save(g, row, to, request, answer);
    }

    /** V_16.12: see {@link RequestComposer#restoreCapturedRequest}. */
    public boolean restoreCapturedRequest(ApiGroup g) {
        return composer.restoreCapturedRequest(g);
    }

    /** V_16.12: see {@link RequestComposer#cloneApiFromComposer}. */
    public ApiGroup cloneApiFromComposer(
            Service svc,
            byte[] editedRequest,
            byte[] latestResponse,
            Integer targetBranchId,
            String note) {
        return composer.cloneApiFromComposer(svc, editedRequest, latestResponse, targetBranchId, note);
    }

    /** V_16.12: see {@link RequestComposer#pushRawToRepeater}. */
    public void pushRawToRepeater(Service svc, byte[] rawRequest, String tabName) {
        composer.pushRawToRepeater(svc, rawRequest, tabName);
    }

    public void toggleEndpointProxyHold(ApiGroup g, boolean hold) {
        if (g == null) return;
        actionEngine.setEndpointProxyHold(g.method(), g.path(), hold);
        g.setActiveIdNote(hold ? "Chặn ở Proxy (giữ ID trên site)" : null);
        touch(g);
        log((hold ? "Bật" : "Tắt") + " giữ lại ở Proxy cho " + g.method() + " "
                + actionEngine.template(g.path()), g.gid());
    }

    public void toggleEndpointInterceptWait(ApiGroup g, boolean on) {
        if (g == null) return;
        actionEngine.setEndpointInterceptWait(g.method(), g.path(), on);
        if (on) {
            actionEngine.setInterceptWaitEnabled(true);
        }
        g.setActiveIdNote(on ? "Chặn chờ duyệt (Đợi tôi bấm Gửi)" : null);
        touch(g);
        changes.structure();
        log((on ? "Bật" : "Tắt") + " Chặn chờ duyệt (Đợi tôi bấm Gửi) cho endpoint " + g.method() + " "
                + actionEngine.template(g.path()), g.gid());
    }

    public void toggleBranchInterceptWait(String branchPath, boolean on) {
        if (Text.blank(branchPath)) return;
        String norm = Hierarchy.normalize(branchPath);
        actionEngine.setBranchInterceptWait(norm, on);
        if (on) {
            actionEngine.setInterceptWaitEnabled(true);
        }
        changes.structure();
        log((on ? "Bật" : "Tắt") + " Chặn chờ duyệt (Đợi tôi bấm Gửi) cho nhánh '" + norm + "'", null);
    }

    public void setInterceptWaitEnabled(boolean on) {
        actionEngine.setInterceptWaitEnabled(on);
        changes.structure();
        log((on ? "Bật" : "Tắt") + " chế độ Chặn chờ duyệt trực tiếp tại Proxy", null);
    }

    /**
     * Phương pháp 2 - Cách 1A (INHERIT_200): Kế thừa kết quả 200 OK ban đầu mà không gửi lại ID đã xóa.
     */
    public boolean inheritInitial2xx(ApiGroup g, Collection<RoleResult> targets) {
        if (g == null || !g.hasFirstOkSnapshot()) {
            return false;
        }
        Collection<RoleResult> rows = (targets == null || targets.isEmpty()) ? defaultTargets(g, true) : targets;
        synchronized (g) {
            for (RoleResult r : rows) {
                if (r.original()) {
                    if (!g.currentOk()) {
                        exchanges.restoreFirstOk(g);
                    } else {
                        ExchangeKeeper.showCurrent(g, "Bản " + g.origStatus() + " đang giữ");
                    }
                    continue;
                }
                byte[] ok = Blob.bytesOf(g.firstOkResponse());
                exchanges.beforeOverwrite(g, r, 0, "Trước khi chép bản " + g.firstOkStatus() + " của tài khoản crawl");
                r.setSentNote("Chép bản " + g.firstOkStatus() + " của tài khoản crawl, không gửi");
                r.setResponse(ok == null ? null : storage.put(g.gid(), GroupCodec.respName(r), ok));
                r.setStatus(g.firstOkStatus());
                r.setLength(g.firstOkLength());
                r.setState(ResultState.DONE);
                r.setError("");
            }
            g.setActiveIdNote("Đã kế thừa Snapshot " + g.firstOkStatus() + " OK");
        }
        Audit.recalc(g);
        touch(g);
        log("Dùng lại bản " + g.firstOkStatus() + " OK ban đầu cho " + rows.size()
                + " dòng, không gửi lại.", g.gid());
        return true;
    }

    /**
     * Phương pháp 2 - Khôi phục lại Snapshot Response 200 OK gốc sau khi người dùng cưỡng bức gửi lại bị lỗi 4xx.
     */
    public boolean restoreInitial2xx(ApiGroup g) {
        if (g == null || !g.hasFirstOkSnapshot()) {
            return false;
        }
        if (!exchanges.restoreFirstOk(g)) {
            return false;
        }
        log("Đã lấy lại response " + g.firstOkStatus() + " ban đầu cho " + Text.apiLabel(g.gid()), g.gid());
        return true;
    }

    /**
     * Phương pháp 2 - Cách 2 (FORCE_RAW_SEND): Cưỡng bức gửi lại request nguyên bản lên Server (chấp nhận rủi ro 4xx).
     */
    public void forceRawReplay(ApiGroup g, Collection<RoleResult> targets) {
        if (g == null) return;
        g.setActiveIdNote("Gửi y nguyên");
        Collection<RoleResult> rows = (targets == null || targets.isEmpty()) ? defaultTargets(g, true) : targets;
        log("Gửi y nguyên " + Text.apiLabel(g.gid()) + ", bản 200 cũ vẫn được giữ.", g.gid());
        replayInternal(g, rows, true);
    }

    /**
     * Phương pháp 3 (LIVE_ID_POOL): Đổi sang một ID cụ thể (từ Giỏ ID sống hoặc do người dùng nhập) rồi Gửi tới site.
     */
    public boolean replaceIdAndSend(ApiGroup g, String oldId, String newId, boolean updateApiGroup, Collection<RoleResult> targets) {
        if (g == null || newId == null || newId.isBlank()) {
            return false;
        }
        byte[] origBytes = Blob.bytesOf(g.origRequest());
        if (origBytes == null) {
            return false;
        }
        String targetOldId = oldId;
        if (targetOldId == null || targetOldId.isBlank()) {
            List<String> detected = actionEngine.detectIds(g.path(), origBytes);
            if (!detected.isEmpty()) {
                targetOldId = detected.get(0);
            }
        }
        if (targetOldId == null || targetOldId.isBlank()) {
            return false;
        }
        byte[] replacedReq = ActionEngine.replaceIdInRequest(origBytes, targetOldId, newId.trim());
        String replacedPath = ActionEngine.replaceIdInPath(g.path(), targetOldId, newId.trim());
        if (updateApiGroup) {
            exchanges.writeOriginal(g, replacedReq, null);
            String newUrl = g.service().protocol() + "://" + g.service().hostLabel() + replacedPath;
            g.setPathAndUrl(replacedPath, newUrl);
            for (RoleResult r : g.entries()) {
                if (r.customRequest() != null) {
                    byte[] cBytes = r.customRequest().bytes();
                    if (cBytes != null) {
                        byte[] newCustom = ActionEngine.replaceIdInRequest(cBytes, targetOldId, newId.trim());
                        exchanges.custom(g, r, newCustom);
                    }
                }
            }
        }
        g.setActiveIdNote("Đổi ID: " + targetOldId + " thành " + newId.trim());
        touch(g);
        log("Đổi ID: thay " + targetOldId + " thành " + newId.trim() + " cho " + Text.apiLabel(g.gid()) + " và gửi tới site.", g.gid());
        Collection<RoleResult> rows = (targets == null || targets.isEmpty()) ? defaultTargets(g, true) : targets;
        replayInternal(g, rows, true);
        return true;
    }

    /**
     * Phương pháp 3 (LIVE_ID_POOL - Tự động): Tự lấy ID sống tiếp theo trong Giỏ ID và Gửi.
     */
    public boolean sendWithNextLiveId(ApiGroup g, Collection<RoleResult> targets) {
        if (g == null) return false;
        byte[] origBytes = Blob.bytesOf(g.origRequest());
        List<String> ids = actionEngine.detectIds(g.path(), origBytes);
        String oldId = ids.isEmpty() ? null : ids.get(0);
        String nextId = actionEngine.nextLiveId(g.path(), oldId);
        if (nextId == null || oldId == null) {
            log("Giỏ ID sống chưa có ID dự phòng khả dụng cho tài nguyên '" + actionEngine.resource(g.path()) + "'.", g.gid());
            return false;
        }
        return replaceIdAndSend(g, oldId, nextId, true, targets);
    }

    /**
     * Phương pháp 4 (PRODUCER_RECREATE): Gọi API Tạo mới (Producer POST) lên Server để sinh ID mới,
     * trích xuất ID vừa tạo, thay vào API hiện tại rồi Gửi tới site.
     */
    public void sendWithProducer(ApiGroup g, Integer explicitProducerGid, Collection<RoleResult> targets) {
        if (g == null || nothingToSend(g)) return;
        Integer prodGid = explicitProducerGid != null ? explicitProducerGid
                : (g.producerGid() != null ? g.producerGid() : actionEngine.findProducerGid(g.path()));
        ApiGroup producer = prodGid != null ? group(prodGid) : null;
        if (producer == null) {
            // Tìm API POST cùng tài nguyên trong danh sách groups
            String res = actionEngine.resource(g.path());
            for (ApiGroup cand : groups()) {
                if (cand.gid() != g.gid() && "POST".equalsIgnoreCase(cand.method())
                        && res.equalsIgnoreCase(actionEngine.resource(cand.path()))) {
                    producer = cand;
                    break;
                }
            }
        }
        if (producer == null) {
            log("Tạo trước: không thấy API tạo (POST cùng họ) cho '"
                    + actionEngine.resource(g.path()) + "'. Đổi giá trị các trường không được trùng rồi gửi.", g.gid());
            sendWithUniqueRefresh(g, targets);
            return;
        }
        final ApiGroup prodGroup = producer;
        g.setProducerGid(prodGroup.gid());
        Collection<RoleResult> rows = (targets == null || targets.isEmpty()) ? defaultTargets(g, true) : targets;
        sendExec.execute(() -> {
            String newId = executeProducerForNewId(prodGroup, g.gid());
            if (newId != null && !newId.isBlank()) {
                List<String> oldIds = actionEngine.detectIds(g.path(), Blob.bytesOf(g.origRequest()));
                String oldId = oldIds.isEmpty() ? null : oldIds.get(0);
                if (oldId != null) {
                    replaceIdAndSend(g, oldId, newId, true, rows);
                    return;
                }
            }
            replayInternal(g, rows);
        });
    }

    // =================================================================== V_8.2: one object per role
    /** Where the per-role IDs will come from, for the menu / dialog (no network). */
    public record PerRolePlan(boolean hasId, String currentId, ApiGroup producer, int poolIds, int needed) {
        public boolean enough() {
            return producer != null || poolIds >= needed;
        }

        public String sentence() {
            if (!hasId) {
                return "API không có ID trên path / body: gửi bình thường.";
            }
            if (producer != null) {
                return "Mỗi vai trò nhận 1 bản ghi mới: tài khoản crawl gọi API #" + producer.gid() + " " + producer.method() + " "
                        + producer.path() + " để tạo trước (" + needed + " lần).";
            }
            if (poolIds >= needed) {
                return "Mỗi vai trò nhận 1 ID khác nhau từ Kho ID cùng họ API (" + poolIds + " ID, cần " + needed + ").";
            }
            return "Chỉ đủ ID riêng cho " + (poolIds + 1) + "/" + needed + " lần gửi: thêm ID vào Kho ID (crawl thêm POST / GET"
                    + " danh sách cùng họ API) hoặc chỉ định API tạo.";
        }
    }

    public PerRolePlan perRolePlan(ApiGroup g, int needed) {
        byte[] base = Blob.bytesOf(g.origRequest());
        List<String> ids = base == null ? List.of() : actionEngine.detectIds(g.path(), base);
        String cur = ids.isEmpty() ? null : ids.get(0);
        if (cur == null) {
            return new PerRolePlan(false, null, null, 0, needed);
        }
        int pool = 0;
        for (String id : actionEngine.getAvailableLiveIds(g.path(), cur)) {
            if (!actionEngine.isConsumed(id)) {
                pool++;
            }
        }
        return new PerRolePlan(true, cur, resolveProducer(g), pool, needed);
    }

    private ApiGroup resolveProducer(ApiGroup g) {
        Integer prodGid = g.producerGid() != null ? g.producerGid() : actionEngine.findProducerGid(g.path());
        ApiGroup producer = prodGid != null ? group(prodGid) : null;
        if (producer != null && producer.gid() != g.gid() && !producer.bare()) {
            return producer;
        }
        String fam = actionEngine.family(g.path());
        for (ApiGroup cand : groups()) {
            if (cand.gid() != g.gid() && !cand.bare() && "POST".equalsIgnoreCase(cand.method())
                    && fam.equalsIgnoreCase(actionEngine.family(cand.path()))) {
                return cand;
            }
        }
        return null;
    }

    /**
     * V_8.2 "Mỗi vai trò 1 bản ghi": sending DELETE / PUT to N roles with the SAME ID only works once (the
     * first role deletes it; every other role gets 404, which hides real access-control bugs). Here each role
     * gets its OWN object, owned by the crawl account: created just before (API tạo cùng họ, sent with the crawl
     * account's session) or a distinct live ID from Kho ID. Roles are sent first, the crawl account last as the
     * control row (its own fresh object, expected 2xx). Every row records which ID it used.
     */
    public void sendEachRoleOwnObject(ApiGroup g, Collection<RoleResult> targets) {
        if (g == null || nothingToSend(g)) {
            return;
        }
        List<RoleResult> rows = new ArrayList<>(targets == null || targets.isEmpty() ? defaultTargets(g, true) : targets);
        rows.sort(Comparator.comparing(RoleResult::original)); // roles first, crawl account (control) last
        PerRolePlan plan = perRolePlan(g, rows.size());
        if (!plan.hasId()) {
            log("Mỗi vai trò một bản ghi: " + Text.apiLabel(g.gid()) + " không có ID, gửi bình thường.", g.gid());
            replayInternal(g, rows, false);
            return;
        }
        for (RoleResult r : rows) {
            r.setState(ResultState.QUEUED);
        }
        changes.dirty(g);
        activeSends.incrementAndGet();   // the ID preparation counts as work in flight (header / waiters see it)
        sendExec.execute(() -> {
          try {
            String cur = plan.currentId();
            Set<String> used = new HashSet<>();
            List<String> pool = new ArrayList<>();
            for (String id : actionEngine.getAvailableLiveIds(g.path(), cur)) {
                if (!actionEngine.isConsumed(id)) {
                    pool.add(id);
                }
            }
            List<Work> works = new ArrayList<>();
            StringBuilder summary = new StringBuilder();
            for (RoleResult r : rows) {
                String id = null;
                String how;
                if (plan.producer() != null) {
                    id = executeProducerForNewId(plan.producer(), g.gid());
                }
                if (id != null) {
                    how = "tạo mới (API #" + plan.producer().gid() + ")";
                } else {
                    id = pool.stream().filter(x -> !used.contains(x)).findFirst().orElse(null);
                    how = "Kho ID";
                }
                if (id == null && !used.contains(cur)) {
                    id = cur;
                    how = "ID gốc";
                }
                String who = r.original() ? CRAWL_ACCOUNT + " (đối chứng)" : r.roleName();
                if (id == null) {
                    id = cur;
                    how = "thiếu ID riêng, dùng lại";
                }
                used.add(id);
                byte[] base = requestOf(g, r);
                byte[] req = base == null ? null : ActionEngine.replaceIdInRequest(base, cur, id);
                String note = "ID " + id + " · " + how;
                works.add(new Work(g, r, req, note, true));
                summary.append(summary.length() == 0 ? "" : " · ").append(who).append(": ").append(id);
            }
            for (RoleResult r : rows) {
                r.setState(r.status() != null ? ResultState.DONE : ResultState.NOT_SENT);
            }
            g.setActiveIdNote("Mỗi vai trò 1 bản ghi");
            log("Mỗi vai trò một bản ghi: " + Text.apiLabel(g.gid()) + " " + g.method() + " " + g.path() + ": " + summary, g.gid());
            submitWorks(g, works);
          } finally {
            if (activeSends.updateAndGet(n -> Math.max(0, n - 1)) == 0) {
                changes.structure();
            }
          }
        });
    }

    /**
     * Phương pháp 4B: Làm mới các trường Unique (email, username, code, phone, nonce...) trong body rồi Gửi.
     */
    public boolean sendWithUniqueRefresh(ApiGroup g, Collection<RoleResult> targets) {
        if (g == null || nothingToSend(g)) return false;
        byte[] orig = Blob.bytesOf(g.origRequest());
        if (orig == null) return false;
        byte[] refreshed = actionEngine.refreshUniqueFields(orig);
        exchanges.writeOriginal(g, refreshed, null);
        g.setActiveIdNote("Đã đổi các trường không được trùng");
        touch(g);
        log("Tạo trước: đã sinh giá trị mới cho các trường không được trùng (email, code, nonce...) của " + Text.apiLabel(g.gid()) + " và gửi.", g.gid());
        Collection<RoleResult> rows = (targets == null || targets.isEmpty()) ? defaultTargets(g, true) : targets;
        replayInternal(g, rows, true);
        return true;
    }

    private String executeProducerForNewId(ApiGroup producer, int consumerGid) {
        byte[] prodReq = producer.bare() ? null : Blob.bytesOf(producer.origRequest());
        if (prodReq == null) return null;
        byte[] freshProdReq = actionEngine.refreshUniqueFields(prodReq);
        try {
            Bridge.Sent sent = bridge.send(producer.service(), freshProdReq);
            byte[] resp = sent.response();
            Integer st = HttpBytes.statusCode(resp);
            if (resp != null && st != null && st >= 200 && st < 300) {
                String createdId = actionEngine.extractCreatedIdForFamily(resp, actionEngine.family(producer.path()));
                if (createdId == null) {
                    createdId = actionEngine.extractCreatedId(resp);
                }
                actionEngine.harvest(producer.method(), producer.path(), freshProdReq, resp, st, producer.gid());
                if (createdId != null) {
                    log("Tạo trước: gọi " + Text.apiLabel(producer.gid()) + " " + producer.method() + " " + producer.path()
                            + ", site trả ID mới [" + createdId + "] cho API #" + consumerGid, consumerGid);
                    return createdId;
                }
            }
        } catch (RuntimeException e) {
            log("Tạo trước: gọi " + Text.apiLabel(producer.gid()) + " bị lỗi: " + e, consumerGid);
        }
        return null;
    }

    /** V_16.16: said when an API is to be sent whose request stayed on the other computer. */
    public static final String NO_REQUEST = "Chưa có request ở máy này. Mở trang có API này trên trình duyệt để JCrawl bắt.";

    private boolean nothingToSend(ApiGroup g) {
        if (g != null && g.bare()) {
            log(g.method() + " " + Text.shortPath(g.path(), 60) + ": " + NO_REQUEST, g.gid());
            return true;
        }
        return false;
    }

    /** Queue requests on the paced dispatcher; never blocks. */
    public void replay(ApiGroup g, Collection<RoleResult> results) {
        if (nothingToSend(g)) {
            return;
        }
        if (g != null && ActionEngine.isActionMethod(g.method())) {
            ActionEngine.ActionMode mode = effectiveActionMode(g);
            if (mode == ActionEngine.ActionMode.LOCK_2XX
                    && config.lock2xxStrategy == ActionEngine.Lock2xxStrategy.INHERIT_200
                    && g.hasFirstOkSnapshot()) {
                inheritInitial2xx(g, results);
                return;
            }
            // V_8.2: modes that promise a fresh ID give EACH role its own ID when several rows are sent at once
            // (otherwise the first role consumes the ID and every other role only sees 404).
            long idle = results.stream().filter(r -> !BUSY.contains(r.state())).count();
            if (idle > 1 && (mode == ActionEngine.ActionMode.AUTO_SMART || mode == ActionEngine.ActionMode.LIVE_ID_POOL
                    || mode == ActionEngine.ActionMode.PRODUCER_RECREATE)) {
                sendEachRoleOwnObject(g, results);
                return;
            }
        }
        replayInternal(g, results, false);
    }

    private void replayInternal(ApiGroup g, Collection<RoleResult> results) {
        replayInternal(g, results, false);
    }

    /** V_10.4 "Gửi riêng": like a normal send but outside Burp, so Logger / Logger++ do not log it. */
    public void replayQuiet(ApiGroup g, Collection<RoleResult> results) {
        if (nothingToSend(g)) {
            return;
        }
        List<Work> works = new ArrayList<>();
        for (RoleResult r : results) {
            works.add(new Work(g, r, null, "", false, true));
        }
        submitWorks(g, works);
    }

    /** forceRaw: send exactly the built request (the ID was already chosen), no automatic ID change / retry. */
    private void replayInternal(ApiGroup g, Collection<RoleResult> results, boolean forceRaw) {
        List<Work> works = new ArrayList<>();
        for (RoleResult r : results) {
            works.add(new Work(g, r, null, "", forceRaw));
        }
        submitWorks(g, works);
    }

    private void submitWorks(ApiGroup g, List<Work> works) {
        List<Work> todo = works.stream().filter(w -> !BUSY.contains(w.result().state())).toList();
        if (todo.isEmpty() || nothingToSend(g)) {
            return;
        }
        activeSends.addAndGet(todo.size());
        for (Work w : todo) {
            w.result().setState(ResultState.QUEUED);
            w.result().setError("");
        }
        Audit.recalc(g);
        changes.dirty(g);
        List<SendDispatcher.Job<Work>> jobs = new ArrayList<>();
        for (Work w : todo) {
            jobs.add(new SendDispatcher.Job<>(w, g.service().key()));
        }
        dispatcher.submit(jobs);
    }

    public int activeSends() {
        return activeSends.get();
    }

    public SendDispatcher.Snapshot queue() {
        return dispatcher.snapshot();
    }

    /** Take every not-yet-sent request off the queue; already received results are kept. */
    public int cancelPending(String reason) {
        List<SendDispatcher.Job<Work>> dropped = dispatcher.cancelAll();
        if (dropped.isEmpty()) {
            return 0;
        }
        Set<ApiGroup> gs = new LinkedHashSet<>();
        for (SendDispatcher.Job<Work> j : dropped) {
            RoleResult r = j.payload.result();
            r.setState(r.status() != null ? ResultState.DONE : ResultState.NOT_SENT);
            r.setError("");
            gs.add(j.payload.group());
        }
        activeSends.updateAndGet(n -> Math.max(0, n - dropped.size()));
        for (ApiGroup g : gs) {
            Audit.recalc(g);
            touch(g);
        }
        changes.structure();
        log(reason + ": " + dropped.size() + " request trong hàng đợi không được gửi.", null);
        return dropped.size();
    }

    /** Every request never sent (captured while crawling only). */
    public int sendAllUnsent() {
        int n = 0;
        for (ApiGroup g : groups()) {
            List<RoleResult> t = new ArrayList<>();
            for (RoleResult r : defaultTargets(g, false)) {
                if (ResultState.NOT_SENT.equals(r.state())) {
                    t.add(r);
                }
            }
            if (!t.isEmpty()) {
                replay(g, t);
                n += t.size();
            }
        }
        return n;
    }

    byte[] prepareActionRequestBeforeSend(ApiGroup g, byte[] request, ActionEngine.ActionMode mode) {
        if (!ActionEngine.isActionMethod(g.method()) || request == null) {
            return request;
        }
        if (mode == null || mode == ActionEngine.ActionMode.NONE || mode == ActionEngine.ActionMode.INTERCEPT_WAIT) {
            return request;
        }
        if (mode == ActionEngine.ActionMode.LOCK_2XX && config.lock2xxStrategy == ActionEngine.Lock2xxStrategy.FORCE_RAW_SEND) {
            return request;
        }
        List<String> ids = actionEngine.detectIds(g.path(), request);
        String currentId = ids.isEmpty() ? null : ids.get(0);
        if (mode == ActionEngine.ActionMode.PRODUCER_RECREATE) {
            Integer pGid = g.producerGid() != null ? g.producerGid() : actionEngine.findProducerGid(g.path());
            ApiGroup prod = pGid != null ? group(pGid) : null;
            if (prod != null && currentId != null) {
                String newId = executeProducerForNewId(prod, g.gid());
                if (newId != null) {
                    g.setActiveIdNote("Tạo trước: " + currentId + " thành " + newId);
                    return ActionEngine.replaceIdInRequest(request, currentId, newId);
                }
            }
            return actionEngine.refreshUniqueFields(request);
        }
        if ((mode == ActionEngine.ActionMode.LIVE_ID_POOL || mode == ActionEngine.ActionMode.AUTO_SMART
                || (mode == ActionEngine.ActionMode.LOCK_2XX && config.lock2xxStrategy == ActionEngine.Lock2xxStrategy.REAL_SEND_FRESH_ID))
                && currentId != null && actionEngine.isConsumed(currentId)) {
            String liveId = actionEngine.nextLiveId(g.path(), currentId);
            if (liveId != null) {
                g.setActiveIdNote("Tự đổi ID sống: " + currentId + " thành " + liveId);
                return ActionEngine.replaceIdInRequest(request, currentId, liveId);
            }
        }
        return request;
    }

    private byte[] autoHealActionRequestOn4xx(ApiGroup g, byte[] sentRequest, int statusCode, ActionEngine.ActionMode mode) {
        if (!ActionEngine.isActionMethod(g.method()) || sentRequest == null) {
            return null;
        }
        if (statusCode != 400 && statusCode != 404 && statusCode != 409 && statusCode != 410 && statusCode != 422) {
            return null;
        }
        if (mode == null || mode == ActionEngine.ActionMode.NONE
                || mode == ActionEngine.ActionMode.HOLD_AT_PROXY
                || mode == ActionEngine.ActionMode.INTERCEPT_WAIT) {
            return null;
        }
        if (mode == ActionEngine.ActionMode.LOCK_2XX && config.lock2xxStrategy == ActionEngine.Lock2xxStrategy.FORCE_RAW_SEND) {
            return null;
        }
        List<String> ids = actionEngine.detectIds(g.path(), sentRequest);
        String deadId = ids.isEmpty() ? null : ids.get(0);
        if (deadId != null) {
            actionEngine.markConsumed(deadId);
        }
        // Bước 1: Thử thay bằng ID sống trong Giỏ ID (Phương pháp 3)
        if (deadId != null && mode != ActionEngine.ActionMode.PRODUCER_RECREATE) {
            String nextId = actionEngine.nextLiveId(g.path(), deadId);
            if (nextId != null) {
                g.setActiveIdNote("Auto-ID (" + statusCode + "): " + deadId + " thành " + nextId);
                log("Đổi ID: gặp " + statusCode + " do ID [" + deadId
                        + "] đã bị xóa hoặc đã dùng, tự thay bằng ID còn sống [" + nextId + "] và gửi lại.", g.gid());
                return ActionEngine.replaceIdInRequest(sentRequest, deadId, nextId);
            }
        }
        // Bước 2: Thử gọi Producer POST để sinh ID mới (Phương pháp 4)
        if (deadId != null && (mode == ActionEngine.ActionMode.AUTO_SMART || mode == ActionEngine.ActionMode.PRODUCER_RECREATE
                || mode == ActionEngine.ActionMode.LOCK_2XX)) {
            Integer pGid = g.producerGid() != null ? g.producerGid() : actionEngine.findProducerGid(g.path());
            ApiGroup prod = pGid != null ? group(pGid) : null;
            if (prod != null) {
                String createdId = executeProducerForNewId(prod, g.gid());
                if (createdId != null) {
                    g.setActiveIdNote("Tạo trước (" + statusCode + "): " + deadId + " thành " + createdId);
                    return ActionEngine.replaceIdInRequest(sentRequest, deadId, createdId);
                }
            }
        }
        // Bước 3: Thử làm mới các trường Unique nếu là POST tạo mới bị trùng (400/409/422)
        if ("POST".equalsIgnoreCase(g.method())) {
            byte[] refreshed = actionEngine.refreshUniqueFields(sentRequest);
            if (refreshed != sentRequest) {
                g.setActiveIdNote("Auto-Unique (" + statusCode + ")");
                log("Tự sửa trường không được trùng: gặp HTTP " + statusCode + ", tự đổi giá trị các trường không được trùng rồi gửi lại.", g.gid());
                return refreshed;
            }
        }
        return null;
    }

    /**
     * V_11.7: told what JCrawl and the browser send, so the Server page can confirm that it reached the round. JCrawl adds
     * nothing to a request (V_13.9 rule), so every send through Burp may be counted by Logger++.
     */
    public interface TrackingGuard {
        void sent(int gid, String method, Service s, String pathWithQuery, boolean counted);
    }

    /** Header V_11.7 to V_13.8 added to some requests; only ever taken OUT of what is captured from an old history. */
    public static final String SKIP_HEADER = "X-JCrawl-Skip";
    volatile TrackingGuard trackingGuard;

    public void setTrackingGuard(TrackingGuard g) {
        trackingGuard = g;
    }

    public TrackingGuard trackingGuard() {
        return trackingGuard;
    }

    /** V_11.6: which way a request went out (shown next to every send, so a missing Logger++ line is explained). */
    public static final String ROUTE_BURP = "qua Burp (Logger++ thấy)";
    public static final String ROUTE_PROXY = "qua Proxy";
    public static final String ROUTE_QUIET = "gửi riêng (Logger++ không thấy)";

    // =================================================================== V_14.10 "Tự đẩy lên server" tap
    /** V_16.12: the held-request gate and the taps live in {@link HeldGate}. */
    private final HeldGate held = new HeldGate(this);

    /** Sees every browser exchange that went through the Proxy (request + response as they happened). */
    public interface ProxyTap {
        void exchange(Message m, long atMs);
    }


    public void setProxyTap(ProxyTap t) {
        held.setProxyTap(t);
    }

    public void setReleasedTap(ProxyTap t) {
        held.setReleasedTap(t);
    }

    /** V_15.12: the scheme://host[:port]/ part of {@code url} (what goes into Burp's Target Scope); null when unparsable. */
    public static String urlOrigin(String url) {
        return HeldGate.urlOrigin(url);
    }

    /** V_15.12: why Logger++ would NOT show a request JCrawl sends through Burp to {@code url}, or null. */
    public String loggerBlindReason(String url, boolean quiet) {
        return held.loggerBlindReason(url, quiet);
    }

    /** V_15.12 "Thêm host vào Scope": only on the user's click. True when Burp took it. */
    public boolean includeInBurpScope(String url) {
        return held.includeInBurpScope(url);
    }

    /** Called by the Proxy response handler for browser traffic only (never for JCrawl's own sends). Never blocks. */
    public void tapProxy(Message m) {
        held.tapProxy(m);
    }

    public boolean inBurpScope(String url) {
        try {
            return url != null && bridge.inScope(url);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public boolean isStaticPath(String path) {
        return Text.isStaticPath(path, staticExts);
    }

    /** V_11.7: one raw send through Burp (Logger++ sees it), used by the Logger++ filter self-check. */
    public Bridge.Sent sendRaw(Service s, byte[] request) {
        return bridge.send(s, request);
    }

    /** V_12.8: what happened to a request released from the gate ("Chờ duyệt"). */
    public record ReleasedSend(Bridge.Sent sent, byte[] sentRequest, String via, int status) {
        public byte[] response() {
            return sent == null ? null : sent.response();
        }
    }

    /** V_12.8: the ONE send path of a request released from the gate (see {@link HeldGate}). Blocking. */
    public ReleasedSend sendReleased(Service s, byte[] request, String method, String path, String url, long auditSeq,
                                     boolean quiet, String trigger) {
        return held.sendReleased(s, request, method, path, url, auditSeq, quiet, trigger);
    }

    /** V_12.8: what a button press on a held request really did (the UI never reports a send that did not happen). */
    public enum HeldRelease {
        /** The waiting Proxy thread got the decision. */
        RELEASED,
        /** Its wait had run out: JCrawl sends it now, late. */
        SENT_LATE,
        /** Its wait had run out: it is kept on the tree, unsent (Hủy / Lưu nháp on an expired request). */
        KEPT_ON_TREE,
        /** Somebody already decided (or it was already sent late): nothing was done. */
        ALREADY_HANDLED,
        /** V_15.12: the user chose "Thôi" at the Scope question: still waiting, nothing sent. */
        CANCELLED
    }

    /** V_15.12: the answer to "this URL is outside Burp's Scope, Logger++ will miss it". */
    public enum ScopeChoice {
        /** Add the host to Burp's Target Scope, then send. */
        ADD_AND_SEND,
        /** Send anyway (not asked again for this host in this session). */
        SEND,
        /** Do not send now. */
        CANCEL
    }


    /** V_15.12: the UI's question (EDT, modal; it answers null when it cannot ask); null = never ask. */
    public void setScopeAsk(java.util.function.Function<String, ScopeChoice> ask) {
        held.setScopeAsk(ask);
    }

    /** V_15.12: asks once per host when a held request's URL is outside Burp's Scope. False = do not send. */
    public boolean scopeCheckBeforeSend(String url) {
        return held.scopeCheckBeforeSend(url);
    }

    /** V_12.8: the one way every button releases a held request. */
    public HeldRelease releaseHeld(ProxyInterceptQueue.PendingRequest pr, ProxyInterceptQueue.ResolutionKind kind,
                                   byte[] payload) {
        return releaseHeld(pr, kind, payload, true);
    }

    /** V_15.12: {@code askScope} false = never show the Scope question (the web page cannot answer a Burp dialog). */
    public HeldRelease releaseHeld(ProxyInterceptQueue.PendingRequest pr, ProxyInterceptQueue.ResolutionKind kind,
                                   byte[] payload, boolean askScope) {
        return held.releaseHeld(pr, kind, payload, askScope);
    }

    /** V_12.8: the sentence shown after {@link #releaseHeld}. */
    public static String releaseNote(HeldRelease r, ProxyInterceptQueue.ResolutionKind kind,
                                     ProxyInterceptQueue.PendingRequest pr) {
        return HeldGate.releaseNote(r, kind, pr);
    }

    /** V_12.8: "Gửi" on a request whose wait ran out: send it once, late, on a JCrawl send thread. */
    public boolean sendLateHeld(ProxyInterceptQueue.PendingRequest pr, byte[] payload, boolean quiet) {
        return held.sendLateHeld(pr, payload, quiet);
    }

    static String withRoute(String note, String via) {
        String n = Text.nz(note).trim();
        return n.isEmpty() ? via : n + " · " + via;
    }

    private void runJob(SendDispatcher.Job<Work> job) {
        ApiGroup g = job.payload.group();
        RoleResult r = job.payload.result();
        if (closed) {
            return;
        }
        synchronized (g) {
            r.setState(ResultState.SENDING);
            Audit.evaluate(g, r);
        }
        changes.dirty(g);
        Double retryAfter = null;
        long started = System.currentTimeMillis();
        Work work = job.payload;
        boolean forceRaw = work.forceRaw() || work.override() != null;
        ActionEngine.ActionMode mode = effectiveActionMode(g);
        try {
            Role role = roleDesk.now(r);
            List<HeaderRule> rules = role == null ? r.rules() : role.rules();
            byte[] baseReq = requestOf(g, r, rules);
            if (baseReq == null || g.bare()) {
                throw new IllegalStateException(g.bare() ? NO_REQUEST : "request could not be built");
            }
            byte[] request = work.override() != null ? work.override()
                    : forceRaw ? baseReq : prepareActionRequestBeforeSend(g, baseReq, mode);
            boolean quiet = work.quiet() || config.quietSend;
            Bridge.Sent sent = quiet ? bridge.sendQuiet(g.service(), request) : bridge.send(g.service(), request);
            TrackingGuard tg = trackingGuard;
            if (tg != null && !quiet) {
                try {
                    tg.sent(g.gid(), g.method(), g.service(), g.path(), true);
                } catch (RuntimeException ignored) {
                    // never break a send
                }
            }
            byte[] resp = sent.response();
            Integer firstSt = HttpBytes.statusCode(resp);
            if (!forceRaw && firstSt != null) {
                byte[] healedReq = autoHealActionRequestOn4xx(g, request, firstSt, mode);
                if (healedReq != null) {
                    Bridge.Sent retrySent = quiet ? bridge.sendQuiet(g.service(), healedReq) : bridge.send(g.service(), healedReq);
                    if (retrySent.response() != null && retrySent.response().length > 0) {
                        request = healedReq;
                        sent = retrySent;
                        resp = retrySent.response();
                    }
                }
            }
            if (!saver.alive(g)) {
                // its number may belong to another API (or another workspace) now: nothing of it may be written
                throw new IllegalStateException("API đã bị xóa hoặc đã mở workspace khác");
            }
            r.setElapsedMs(sent.elapsedMs() > 0 ? sent.elapsedMs() : System.currentTimeMillis() - started);
            r.incSent();
            r.setAt(System.currentTimeMillis());
            g.addMachine(machine);
            // V_8.2: keep what was REALLY sent when it differs from the built request (ID swapped, unique refresh...),
            // so the viewer, HAR and Repeater show the request that produced this response.
            String via = quiet ? ROUTE_QUIET : ROUTE_BURP;
            Integer answer = resp == null || resp.length == 0 ? null : HttpBytes.statusCode(resp);
            exchanges.beforeOverwrite(g, r, answer == null ? 0 : answer, null);   // before its files are written over
            RoleDesk.sentWith(r, role, rules);
            if (java.util.Arrays.equals(request, baseReq)) {
                r.setSentRequest(null);
                r.setSentNote(withRoute(work.note(), via));
            } else {
                r.setSentRequest(storage.put(g.gid(), GroupCodec.sentReqName(r), request));
                r.setSentNote(withRoute(!Text.blank(work.note()) ? work.note() : Text.nz(g.activeIdNote()), via));
            }
            if (r.original()) {
                r.setSentNote(withRoute(r.sentNote(), ExchangeKeeper.NOTE_RESENT));
            }
            Blob stored = resp == null || resp.length == 0 ? null : storage.put(g.gid(), GroupCodec.respName(r), resp);
            synchronized (g) {   // a result is written whole before anyone evaluates it (see Audit.recalc)
                if (resp == null || resp.length == 0) {
                    r.setResponse(null);
                    r.setStatus(null);
                    r.setLength(null);
                    r.setState(ResultState.ERROR);
                    r.setError(sent.error() != null ? sent.error() : "No response (timeout / connection failure)");
                } else {
                    Integer st = HttpBytes.statusCode(resp);
                    int len = HttpBytes.bodyLength(resp);
                    r.setResponse(stored);
                    r.setStatus(st);
                    r.setLength(len);
                    r.setState(ResultState.DONE);
                    r.setError("");
                    if (st != null) {
                        actionEngine.harvest(g.method(), g.path(), request, resp, st, g.gid());
                    }
                    if (st != null) {
                        exchanges.answered(g, r, g.service(), request, resp, st, len, started);
                    }
                    if (st != null && SendDispatcher.retryable(st)) {
                        retryAfter = SendDispatcher.parseRetryAfter(HttpBytes.header(resp, "Retry-After"), System.currentTimeMillis());
                    }
                    if (g.heldAtProxy() && st != null && st >= 200 && st < 300) {
                        g.setHeldAtProxy(false);
                        g.setActiveIdNote("Đã thực thi thật (" + st + " OK)");
                    }
                }
            }
        } catch (RuntimeException e) {
            synchronized (g) {
                r.setElapsedMs(System.currentTimeMillis() - started);
                r.setState(ResultState.ERROR);
                r.setError(String.valueOf(e.getMessage() != null ? e.getMessage() : e));
            }
        }
        int status = ResultState.DONE.equals(r.state()) && r.status() != null ? r.status() : -1;
        if (dispatcher.willRetry(job, status)) {
            synchronized (g) {
                r.setState(ResultState.RETRY);
                r.setError("HTTP " + status + " - site giới hạn tốc độ, sẽ tự gửi lại (lần " + (job.retries() + 1) + "/"
                        + config.maxRetries + ")");
            }
        }
        try {
            synchronized (g) {
                themythofcrawl.core.AccessMatrix.refreshBadges(this, g, r);
            }
        } catch (RuntimeException ignored) {
            // colours fall back to plain HTTP status
        }
        themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.SEND,
                Text.apiLabel(g.gid()) + " " + g.method() + " " + g.path() + ", " + (r.original() ? CRAWL_ACCOUNT : r.roleName())
                        + " thành " + (r.status() != null ? r.status() + " (" + r.length() + " B, " + r.elapsedMs() + " ms)" : r.state())
                        + (Text.blank(r.sentNote()) ? "" : ", " + r.sentNote()) + (Text.blank(r.error()) ? "" : ", lỗi: " + r.error())
                        + ", chế độ " + mode.label + (work.quiet() || config.quietSend ? ", gửi riêng" : ""),
                "", r.elapsedMs() == null ? 0 : r.elapsedMs(), g.gid(), r.original() ? CRAWL_ACCOUNT : r.roleName());
        Audit.recalc(g);   // before done(): a retry of this row can only start after these colours are set
        boolean finished = dispatcher.done(job, status, retryAfter);
        if (finished && activeSends.updateAndGet(n -> Math.max(0, n - 1)) == 0) {
            changes.structure();
        }
        touch(g);
    }

    // =================================================================== Repeater
    /** Push rows to Burp Repeater (off the caller's thread, in order). Returns the group title. */
    public String toRepeater(ApiGroup g, List<RoleResult> results, boolean compact) {
        if (nothingToSend(g)) {
            return "";
        }
        Config c = config;
        List<RoleResult> rs = List.copyOf(results);
        captureExec.execute(() -> {
            for (RoleResult r : rs) {
                String name = compact ? Text.compactRepeaterTabName(g.gid(), r.original() ? "00_GOC" : r.roleName(),
                        g.branchId(), c.includeBranchInTab) : r.tabName();
                try {
                    bridge.toRepeater(g.service(), requestOf(g, r), name);
                } catch (RuntimeException e) {
                    log("Đẩy Repeater lỗi (" + r.tabName() + "): " + e, g.gid());
                }
            }
            log("Đã đẩy " + rs.size() + " request sang Burp Repeater" + (compact ? " (tên tab gọn)" : "") + ".", g.gid());
        });
        return Text.groupId(g.gid()) + " " + g.method() + " " + Text.shortPath(g.path(), 28);
    }

    // =================================================================== roles per scope
    /** Bring an API's role rows in line with its effective roles; results of kept roles stay. */
    public boolean syncRoles(ApiGroup g) {
        Config c = config;
        List<RoleScopes.Indexed> wanted = RoleScopes.effective(roles.all(), g.branch(), branchRules, g.roleOverrides());
        Set<String> names = new HashSet<>();
        for (RoleScopes.Indexed i : wanted) {
            names.add(i.role().name());
        }
        List<RoleResult> keep = new ArrayList<>();
        Set<String> have = new HashSet<>();
        for (RoleResult r : g.results()) {
            if (names.contains(r.roleKey())) {
                keep.add(r);
                have.add(r.roleKey());
            }
        }
        List<RoleScopes.Indexed> missing = wanted.stream().filter(i -> !have.contains(i.role().name())).toList();
        if (missing.isEmpty() && keep.size() == g.results().size()) {
            return false;
        }
        keep.addAll(makeResults(g, missing, c));
        keep.sort(Comparator.comparingInt(RoleResult::roleIndex));
        g.setResults(keep);
        Audit.recalc(g);
        touch(g);
        changes.structure();
        return true;
    }

    /** V_16.16: rows that came without what their role adds to a request. */
    void rowsFollowRoles(ApiGroup g) {
        for (RoleResult r : g.results()) {
            r.setRules(roleDesk.rules(r));
        }
        syncRoles(g);
        applyOriginalProfile(g);
    }

    public List<BranchRule> branchRules() {
        return branchRules;
    }

    synchronized void branchRules(List<BranchRule> now) {
        branchRules = now;
        stateDirty = true;
    }

    /** After everything that is being captured now. */
    void later(Runnable r) {
        captureExec.execute(() -> safely(r));
    }

    /**
     * Switch roles on / off: GLOBAL (the roles' own flag), BRANCH (targets = branch paths, also for later
     * captures) or API (targets = APIs). Returns how many captured APIs changed.
     */
    public int applyRoleScope(Collection<String> roleNames, boolean enable, RoleScopes.Scope scope, Collection<?> targets,
                              boolean applyExisting) {
        return roleDesk.scope(roleNames, enable, scope, targets, applyExisting);
    }

    /** V_16.21: takes back what is switched on or off from now on, see {@link RoleDesk#back}. */
    public java.util.function.BooleanSupplier rolesBack() {
        return roleDesk.back();
    }

    public int removeBranchRule(String prefix, boolean applyExisting) {
        String clean = Hierarchy.normalize(prefix);
        branchRules = branchRules.stream().filter(r -> !r.prefix().equalsIgnoreCase(clean)).toList();
        synchronized (this) {
            stateDirty = true;
        }
        int changed = 0;
        if (applyExisting) {
            for (ApiGroup g : groupsUnder(clean)) {
                changed += syncRoles(g) ? 1 : 0;
            }
        }
        log("Bỏ phần bật, tắt vai trò đặt riêng của nhánh " + clean + ", " + changed + " API đã bắt đổi theo.", null);
        return changed;
    }

    public void clearOverrides(ApiGroup g) {
        g.clearRoleOverrides();
        syncRoles(g);
    }

    /** Re-clone an API with the current roles (results of the old rows are dropped). */
    public void rebuild(ApiGroup g) {
        captureExec.execute(() -> safely(() -> {
            List<RoleScopes.Indexed> eff = RoleScopes.effective(roles.all(), g.branch(), branchRules, g.roleOverrides());
            g.setResults(makeResults(g, eff, config));
            applyOriginalProfile(g);
            Audit.recalc(g);
            touch(g);
            changes.structure();
            log("Dựng lại request của " + g.results().size() + " vai trò đang bật.", g.gid());
        }));
    }

    public void applyOriginalProfileTo(ApiGroup g) {
        applyOriginalProfile(g);
        touch(g);
    }

    // =================================================================== placement
    public PlacementBook book() {
        return book;
    }

    /** Move APIs to a branch; an explicit move confirms them. Returns how many changed branch. */
    public int moveToBranch(Collection<ApiGroup> gs, int branchId, PlacementBook.Action action, boolean confirm, String note,
                            boolean pushHistory) {
        Branch b = branch(branchId);
        if (b == null || gs.isEmpty()) {
            return 0;
        }
        Config c = config;
        int moved = 0;
        for (ApiGroup g : gs) {
            String old = g.branch();
            boolean changed = !old.equals(b.name());
            if (changed) {
                moved++;
                if (pushHistory) {
                    g.pushPlace(old);
                }
                detachFromClusters(g.gid());
            }
            if (confirm && g.pending()) {
                g.setPending(false);
                g.setDupPending(false);
                g.setPlaceHint(null);
                book.setPending(g.bookKey(), false);
            }
            if (changed || confirm) {
                if (g.bookKey() != null && !g.pending()) {
                    book.setPlace(g.bookKey(), b.name());
                    PlacementBook.Record rec = book.get(g.bookKey());
                    if (rec != null && Integer.valueOf(g.gid()).equals(rec.originGid)) {
                        book.setOrigin(g.bookKey(), g.gid(), b.name());
                    }
                }
                book.event(action, g.bookKey(), g.gid(), g.method(), g.path(), old, b.name(),
                        Text.nz(note) + (confirm && !changed ? " (đã xác nhận)" : ""));
            }
            g.setBranch(b.id(), b.name());
            g.origResult().setTabName(Text.repeaterTabName(g.gid(), g.method(), g.path(), "00_Original_Crawl", c.shortPathLen,
                    b.id(), c.includeBranchInTab));
            for (RoleResult r : g.results()) {
                r.setTabName(Text.repeaterTabName(g.gid(), g.method(), g.path(), r.roleName(), c.shortPathLen, b.id(),
                        c.includeBranchInTab));
            }
            touch(g);
        }
        changes.structure();
        return moved;
    }

    public int moveToPath(Collection<ApiGroup> gs, String path, String note) {
        return moveToBranch(gs, findOrCreateBranch(path, false).id(), PlacementBook.Action.MOVE, true, note, true);
    }

    /** Trả về API GỐC định hình (#1) của một endpoint (ưu tiên originGid trong PlacementBook, sau đó bản có dupNo nhỏ nhất). */
    public ApiGroup originOf(String bookKey) {
        if (Text.blank(bookKey)) {
            return null;
        }
        List<ApiGroup> cps = copiesOf(bookKey);
        if (cps.isEmpty()) {
            return null;
        }
        PlacementBook.Record rec = book.get(bookKey);
        if (rec != null && rec.originGid != null) {
            for (ApiGroup c : cps) {
                if (c.gid() == rec.originGid) {
                    return same.lineOf(c);
                }
            }
        }
        return cps.stream()
                .min(Comparator.comparingInt(ApiGroup::dupNo).thenComparingInt(ApiGroup::gid))
                .orElse(cps.get(0));
    }

    /** Kiểm tra xem một API Group có phải là API GỐC định hình (#1) của endpoint đó hay không. */
    public boolean isOrigin(ApiGroup g) {
        if (g == null || Text.blank(g.bookKey())) {
            return true;
        }
        ApiGroup origin = originOf(g.bookKey());
        return origin == null || origin.gid() == g.gid();
    }

    /** Nâng một bản sao bất kỳ lên làm API GỐC định hình (#1), cập nhật PlacementBook và đánh số lại #1, #2, #3... */
    public boolean promoteToOrigin(ApiGroup newOrigin) {
        if (newOrigin == null || Text.blank(newOrigin.bookKey())) {
            return false;
        }
        String key = newOrigin.bookKey();
        List<ApiGroup> cps = copiesOf(key);
        if (cps.isEmpty()) {
            return false;
        }
        if (newOrigin.hidden()) {
            show(List.of(newOrigin));
        }
        ApiGroup oldOrigin = originOf(key);
        List<ApiGroup> ordered = new ArrayList<>();
        ordered.add(newOrigin);
        cps.stream()
                .filter(c -> c.gid() != newOrigin.gid())
                .sorted(Comparator.comparingInt(ApiGroup::dupNo).thenComparingInt(ApiGroup::gid))
                .forEach(ordered::add);
        for (int i = 0; i < ordered.size(); i++) {
            ApiGroup c = ordered.get(i);
            c.setDupNo(i + 1);
            c.setDupTotal(ordered.size());
            if (i == 0) {
                c.setPending(false);
                c.setDupPending(false);
                c.setPlaceHint(null);
            }
            touch(c);
        }
        book.setOrigin(key, newOrigin.gid(), newOrigin.branch());
        book.setPlace(key, newOrigin.branch());
        book.setPending(key, false);
        book.event(PlacementBook.Action.PROMOTE_ORIGIN, key, newOrigin.gid(), newOrigin.method(), newOrigin.path(),
                oldOrigin != null ? oldOrigin.branch() : null, newOrigin.branch(),
                "Đặt API #" + newOrigin.gid() + " làm bản gốc"
                        + (oldOrigin != null && oldOrigin.gid() != newOrigin.gid() ? " (thay API #" + oldOrigin.gid() + ")" : ""));
        changes.structure();
        log("Đã đặt " + Text.apiLabel(newOrigin.gid()) + " (" + newOrigin.branch() + ") làm bản gốc.", newOrigin.gid());
        return true;
    }

    /** Sửa trực tiếp STT Copy của một API Group. */
    public void setApiCopyStt(ApiGroup g, Integer stt) {
        if (g == null) {
            return;
        }
        g.setCopyStt(stt);
        if (g.copiedLabel() != null) {
            g.setCopiedLabel(copyLabel(g, false));
        }
        touch(g);
        changes.structure();
    }

    /** Chỉ giữ lại API GỐC #1 (xác nhận nếu đang chờ) và ẩn tất cả các bản trùng #2..#N. */
    public int keepOnlyOriginAndHideOthers(String bookKey) {
        if (Text.blank(bookKey)) {
            return 0;
        }
        ApiGroup origin = originOf(bookKey);
        if (origin == null) {
            return 0;
        }
        if (origin.hidden()) {
            show(List.of(origin));
        }
        if (origin.pending() || origin.dupPending()) {
            confirm(List.of(origin), "Xác nhận bản gốc");
        }
        List<ApiGroup> others = copiesOf(bookKey).stream()
                .filter(c -> c.gid() != origin.gid() && !c.hidden())
                .toList();
        return others.isEmpty() ? 0 : hide(others, "Chỉ giữ bản gốc (" + Text.apiLabel(origin.gid()) + ")");
    }

    /** Di chuyển một bản sao về đúng nhánh của API GỐC định hình (hoặc vị trí giữ chỗ). */
    public boolean moveCopyToOrigin(ApiGroup copy) {
        if (copy == null || Text.blank(copy.bookKey())) {
            return false;
        }
        ApiGroup origin = originOf(copy.bookKey());
        PlacementBook.Record rec = book.get(copy.bookKey());
        String dst = origin != null && origin.gid() != copy.gid()
                ? origin.branch()
                : (rec != null && rec.place != null ? rec.place : null);
        if (Text.blank(dst)) {
            return false;
        }
        moveToPath(List.of(copy), dst, "Đưa về nhánh của bản gốc");
        return true;
    }

    /** Each API goes back to the branch it was in before its last move. */
    public int revert(Collection<ApiGroup> gs) {
        int n = 0;
        for (ApiGroup g : gs) {
            String prev = g.popPlace();
            if (prev == null) {
                continue;
            }
            moveToBranch(List.of(g), findOrCreateBranch(prev, false).id(), PlacementBook.Action.REVERT, !g.pending(),
                    "về vị trí trước", false);
            n++;
        }
        return n;
    }

    /** Undo one line of the placement log; returns a message for the user. */
    public String revertEvent(PlacementBook.Event ev) {
        switch (ev.action()) {
            case EDIT:
                if (ev.key() != null && book.get(ev.key()) != null) {
                    book.setPlace(ev.key(), ev.src());
                    book.event(PlacementBook.Action.REVERT, ev.key(), null, ev.method(), ev.path(), ev.dst(), ev.src(),
                            "hoàn tác sửa giữ chỗ #" + ev.id());
                    changes.structure();
                    return "Đã trả vị trí giữ chỗ về: " + (ev.src() == null ? "(trống)" : ev.src());
                }
                return "Endpoint của dòng này không còn trong bộ nhớ giữ chỗ.";
            case MANUAL, FORGET, RENAME, DELETE, RECAPTURE, PROMOTE_ORIGIN, TAG_REFRESH, REFRESH_SKIP:
                return "Thao tác '" + ev.action().label + "' không hoàn tác tự động được.";
            default:
                break;
        }
        ApiGroup g = ev.gid() == null ? null : group(ev.gid());
        if (g == null || (ev.key() != null && !ev.key().equals(g.bookKey()))) {
            return "API của dòng này không còn (đã xóa) - hãy sửa vị trí giữ chỗ ở bảng Giữ chỗ.";
        }
        if (ev.src() == null) {
            return "Dòng này không có vị trí trước để quay về.";
        }
        moveToBranch(List.of(g), findOrCreateBranch(ev.src(), false).id(), PlacementBook.Action.REVERT, !g.pending(),
                "hoàn tác dòng nhật ký #" + ev.id(), true);
        return Text.apiLabel(g.gid()) + " đã về: " + ev.src();
    }

    /** Confirm the place of waiting APIs (a waiting duplicate is kept at its new place). */
    public int confirm(Collection<ApiGroup> gs, String note) {
        int n = keepDuplicates(gs.stream().filter(ApiGroup::dupPending).toList());
        for (ApiGroup g : gs) {
            if (!g.pending()) {
                continue;
            }
            g.setPending(false);
            g.setPlaceHint(null);
            if (g.bookKey() != null) {
                book.setPlace(g.bookKey(), g.branch());
                book.setPending(g.bookKey(), false);
            }
            book.event(PlacementBook.Action.CONFIRM, g.bookKey(), g.gid(), g.method(), g.path(), null, g.branch(), note);
            touch(g);
            n++;
        }
        if (n > 0) {
            log("Đã xác nhận vị trí của " + n + " API.", null);
            changes.structure();
        }
        return n;
    }

    public int keepDuplicates(Collection<ApiGroup> gs) {
        int n = 0;
        for (ApiGroup g : gs) {
            if (g.dupPending()) {
                g.setDupPending(false);
                g.setPending(false);
                book.event(PlacementBook.Action.DUP_KEEP, g.bookKey(), g.gid(), g.method(), g.path(), null, g.branch(),
                        "bản trùng #" + g.dupNo());
                touch(g);
                n++;
            }
        }
        if (n > 0) {
            changes.structure();
        }
        return n;
    }

    /** 'Không giữ': leave the crawl screens, stay in the audit (can be shown again). */
    public int hide(Collection<ApiGroup> gs, String note) {
        int n = 0;
        synchronized (this) {
            for (ApiGroup g : gs) {
                if (groups.remove(g.gid()) != null) {
                    g.setHidden(true);
                    if (g.pending() && !g.dupPending() && g.bookKey() != null) {
                        book.setPending(g.bookKey(), false);
                    }
                    g.setDupPending(false);
                    g.setPending(false);
                    hidden.put(g.gid(), g);
                    dirtyGroups.add(g);
                    book.event(PlacementBook.Action.HIDE, g.bookKey(), g.gid(), g.method(), g.path(), g.branch(), null,
                            Text.blank(note) ? "vẫn lưu trong Audit, bấm Hiện để đưa lại" : note);
                    n++;
                }
            }
            refreshSnapshot();
        }
        changes.structure();
        return n;
    }

    public int show(Collection<ApiGroup> gs) {
        int n = 0;
        synchronized (this) {
            for (ApiGroup g : gs) {
                if (hidden.remove(g.gid()) != null) {
                    g.setHidden(false);
                    g.setFolded(0, List.of());
                    groups.put(g.gid(), g);
                    dirtyGroups.add(g);
                    book.event(PlacementBook.Action.SHOW, g.bookKey(), g.gid(), g.method(), g.path(), null, g.branch(), "");
                    n++;
                }
            }
            List<ApiGroup> sorted = new ArrayList<>(groups.values());
            sorted.sort(Comparator.comparingInt(ApiGroup::gid));
            groups.clear();
            for (ApiGroup g : sorted) {
                groups.put(g.gid(), g);
            }
            refreshSnapshot();
        }
        changes.structure();
        return n;
    }

    /**
     * Delete APIs. They keep their place ('giữ chỗ': the confirmed one, else where they were) and are
     * captured again next time; copies left of the same endpoint keep its dedup memory.
     */
    public void remove(Collection<ApiGroup> gs, String note) {
        List<ApiGroup> list = new ArrayList<>(gs);
        synchronized (this) {
            for (ApiGroup g : list) {
                groups.remove(g.gid());
                hidden.remove(g.gid());
                dirtyGroups.remove(g);
                deletedGids.add(g.gid());
                detachFromClusters(g.gid());
            }
            refreshSnapshot();
        }
        for (ApiGroup g : list) {
            dropCopy(g);
        }
        forgetDedup(list);
        for (ApiGroup g : list) {
            logbook.forget(g.gid());
            if (g.bookKey() == null) {
                continue;
            }
            List<ApiGroup> left = copiesOf(g.bookKey());
            if (book.deleted(g.bookKey(), g.branch(), left.isEmpty() ? null : left.get(0).gid()) != null) {
                PlacementBook.Record rec = book.get(g.bookKey());
                book.event(PlacementBook.Action.DELETE, g.bookKey(), g.gid(), g.method(), g.path(), g.branch(), null,
                        Text.blank(note) ? "giữ chỗ: " + rec.place : note);
            }
        }
        synchronized (this) {
            stateDirty = true;
        }
        changes.structure();
    }

    /** V_10.4: what deleting these APIs means, for the confirm text. */
    public record DeletePlan(List<ApiGroup> duplicates, List<ApiGroup> originsWithCopies, List<ApiGroup> onlyCopies) {
        public boolean needsConfirm() {
            return !originsWithCopies.isEmpty() || !onlyCopies.isEmpty();
        }
    }

    public DeletePlan deletePlan(Collection<ApiGroup> gs) {
        Set<Integer> ids = new HashSet<>();
        for (ApiGroup g : gs) {
            ids.add(g.gid());
        }
        List<ApiGroup> dups = new ArrayList<>();
        List<ApiGroup> origins = new ArrayList<>();
        List<ApiGroup> single = new ArrayList<>();
        for (ApiGroup g : gs) {
            if (!isOrigin(g)) {
                dups.add(g);
                continue;
            }
            boolean othersLeft = g.bookKey() != null
                    && copiesOf(g.bookKey()).stream().anyMatch(c -> !ids.contains(c.gid()));
            (othersLeft ? origins : single).add(g);
        }
        return new DeletePlan(dups, origins, single);
    }

    /**
     * V_10.4 "Xóa API": a duplicate capture is simply removed; when a bản gốc is removed and other captures of the
     * same endpoint remain, the earliest one left becomes the new bản gốc (numbering 1, 2, 3 again).
     */
    public int removeSmart(Collection<ApiGroup> gs, String note) {
        List<ApiGroup> list = new ArrayList<>(gs);
        Set<Integer> ids = new HashSet<>();
        Set<String> originKeys = new LinkedHashSet<>();
        for (ApiGroup g : list) {
            ids.add(g.gid());
            if (g.bookKey() != null && isOrigin(g)) {
                originKeys.add(g.bookKey());
            }
        }
        for (ApiGroup g : hiddenGroups()) {
            if (g.foldedInto() != 0 && ids.contains(same.lineOf(g).gid()) && ids.add(g.gid())) {
                list.add(g);        // V_16.14: the lines inside it are the same API
            }
        }
        remove(list, note);
        for (String key : originKeys) {
            List<ApiGroup> left = copiesOf(key).stream().filter(c -> !ids.contains(c.gid()))
                    .sorted(Comparator.comparingInt(ApiGroup::dupNo).thenComparingInt(ApiGroup::gid)).toList();
            if (!left.isEmpty()) {
                promoteToOrigin(left.get(0));
            }
        }
        return list.size();
    }

    /** Deleted APIs are captured again the next time (their dedup keys are dropped). */
    public int forgetDedup(Collection<ApiGroup> gs) {
        int n = 0;
        synchronized (this) {
            for (ApiGroup g : gs) {
                String key = g.dedupKey();
                if (key == null || !Integer.valueOf(g.gid()).equals(seenGid.get(key))) {
                    continue;
                }
                List<ApiGroup> left = copies.getOrDefault(g.bookKey(), List.of()).stream().filter(c -> c != g).toList();
                if (!left.isEmpty()) {
                    seenGid.put(key, left.get(0).gid());
                    continue;
                }
                seenKeys.remove(key);
                seenGid.remove(key);
                n++;
            }
            stateDirty = true;
        }
        if (n > 0) {
            log("Đã xóa " + n + " API: lần sau đi qua chúng sẽ được bắt lại.", null);
        }
        return n;
    }

    public boolean editPlace(String key, String place) {
        PlacementBook.Record r = book.get(key);
        if (r == null) {
            return false;
        }
        String old = r.place;
        String clean = Text.blank(place) ? null : Hierarchy.normalize(place);
        book.setPlace(key, clean);
        book.event(PlacementBook.Action.EDIT, key, r.gid, r.method, r.path, old, clean, "");
        changes.structure();
        return true;
    }

    public boolean forgetPlace(String key) {
        PlacementBook.Record r = book.forget(key);
        if (r != null) {
            book.event(PlacementBook.Action.FORGET, key, r.gid, r.method, r.path, r.place, null, "");
            changes.structure();
        }
        return r != null;
    }

    public String addManualPlace(String method, String host, String path, String place, boolean secure) {
        return moves.remember(method, new Service(host, secure ? 443 : 80, secure), path, place);
    }

    /** Drop the dedup memory of one endpoint so its next request is captured again. */
    public int allowRecapture(String key) {
        int n = 0;
        synchronized (this) {
            for (String k : new ArrayList<>(seenKeys)) {
                if (k.equals(key) || k.endsWith("|" + key)) {
                    seenKeys.remove(k);
                    seenGid.remove(k);
                    n++;
                }
            }
            stateDirty = true;
        }
        PlacementBook.Record r = book.get(key);
        book.event(PlacementBook.Action.RECAPTURE, key, r != null ? r.gid : null, r != null ? r.method : "",
                r != null ? r.path : "", null, null, n + " khóa chống trùng đã xóa");
        changes.structure();
        return n;
    }

    public synchronized int resetDedup() {
        int n = seenKeys.size();
        seenKeys.clear();
        seenGid.clear();
        skipped = 0;
        lastSkip = "";
        stateDirty = true;
        log("Cho phép bắt lại " + n + " API đã bắt.", null);
        changes.status();
        return n;
    }

    /** Delete every API and branch; remembered places ('giữ chỗ') stay. */
    public void clearAll() {
        cancelPending("Xóa toàn bộ");
        remove(allGroups(), "Xóa toàn bộ");
        synchronized (this) {
            seenKeys.clear();
            seenGid.clear();
            skipped = 0;
            lastSkip = "";
            nextGid = 1;
            nextBranchId = 2;
            activeBranchId = 1;
            branches.clear();
            branches.add(new Branch(1, Hierarchy.DEFAULT_PATH, null));
            clusters.clear();
            nextClusterId = 1;
            pathNodeTypes.clear();
            pathColors.clear();
            recentActions.clear();
            stateDirty = true;
        }
        logbook.clearAll();
        changes.structure();
        log("Đã xóa mọi API và lịch sử chỗ của workspace.", null);
    }

    // =================================================================== Excel list
    public TargetList targets() {
        return targets;
    }

    public HitLog hits() {
        return hits;
    }

    public void setTargets(TargetList t) {
        targets = t;
        String sig = t == null ? null : t.signature();
        if (!java.util.Objects.equals(sig, hits.signature())) {
            hits.reset(sig);
        }
        synchronized (this) {
            stateDirty = true;
        }
        // V_11.6: a new / changed Excel list always re-decides "same API" for what is already captured
        int moved = retag();
        if (moved > 0) {
            log("Excel chuẩn: đã gộp lại " + moved + " API theo dòng Excel (cùng host = cùng 1 API).", null);
        }
    }

    /** Cập nhật đường dẫn mẫu (gắn thêm {placeholder}) của một dòng Excel rồi khớp lại toàn bộ API. */
    public boolean updateTargetRowPath(int rowNo, String newPath) {
        TargetList cur = targets;
        if (cur == null || newPath == null || newPath.isBlank()) {
            return false;
        }
        TargetList updated = cur.withReplacedPath(rowNo, newPath.trim());
        if (updated == cur) {
            return false;
        }
        targets = updated;
        synchronized (this) {
            stateDirty = true;
        }
        retag();
        log("Đã sửa mẫu đường dẫn của file chuẩn, dòng " + rowNo + " thành " + newPath.trim(), null);
        return true;
    }

    /** Match every captured API against the current list (after load / option change). */
    public int retag() {
        int moved = regroup();
        changes.structure();
        return moved;
    }

    /** The Excel row of one API. */
    void target(ApiGroup g, TargetEntry t) {
        if (t != g.target()) {
            g.setTarget(t);
            touch(g);
        }
    }

    /** V_16.14: how this JCrawl looks through the lines of a workspace that is being merged. */
    public LineUp.Settings lineUp() {
        return new LineUp.Settings(config.copy(), placeholders.toJson());
    }

    /** See {@link Saver#betweenCaptures}. */
    void betweenCaptures(Runnable job) {
        saver.betweenCaptures(job);
    }

    public void resetHits() {
        hits.reset(targets == null ? null : targets.signature());
        synchronized (this) {
            stateDirty = true;
        }
        changes.structure();
    }

    // =================================================================== copy STT + path
    /**
     * 'STT. path' of an API: STT from its Excel row, else the chosen fallback (its number in the project, a counter assigned on the
     * first copy and kept, or the API number); path = its branch.
     */
    public String copyLabel(ApiGroup g, boolean assign) {
        Config c = config;
        Object stt = c.copySttFallback == Config.CopyFallback.FOUND ? numbers.of(g) : g.target() != null ? g.target().stt() : null;
        if (Text.blank(stt) && g.copyStt() != null && c.copySttFallback != Config.CopyFallback.FOUND) {
            stt = g.copyStt();
        }
        if (Text.blank(stt)) {
            if (c.copySttFallback == Config.CopyFallback.API) {
                stt = g.gid();
            } else if (c.copySttFallback == Config.CopyFallback.COUNTER) {
                if (g.copyStt() == null && assign) {
                    synchronized (this) {
                        Config next = config.copy();
                        g.setCopyStt(next.copyCounter);
                        next.copyCounter++;
                        config = next;
                        prefs.set(PREF_CONFIG, Json.write(next.toMap()));
                    }
                    touch(g);
                }
                stt = g.copyStt();
            }
        }
        return CopyFormat.line(c.copyFormat, stt, g.branch(), g.method(), g.url(), Text.apiLabel(g.gid()), g.endpoint());
    }

    /** Lines for the clipboard (one per API, in API order); the APIs are marked as copied. */
    public String copy(Collection<ApiGroup> gs) {
        List<ApiGroup> sorted = new ArrayList<>(gs);
        sorted.sort(Comparator.comparingInt(ApiGroup::gid));
        List<String> lines = new ArrayList<>();
        for (ApiGroup g : sorted) {
            String line = copyLabel(g, true);
            g.setCopiedLabel(line);
            lines.add(line);
            touch(g);
            log("Đã chép: " + line, g.gid());
        }
        changes.structure();
        return String.join("\n", lines);
    }

    public void resetCopyCounter() {
        for (ApiGroup g : allGroups()) {
            if (g.copyStt() != null) {
                g.setCopyStt(null);
                touch(g);
            }
        }
        Config c = config.copy();
        c.copyCounter = 1;
        applyConfig(c);
    }

    // =================================================================== status
    /** Counters for the status line. */
    public record Stats(int apis, int branches, int pending, int dupWaiting, int hidden, int info, int queued) {
    }

    public Stats stats() {
        List<ApiGroup> gs = groups();
        int pending = 0;
        int dups = 0;
        int info = 0;
        for (ApiGroup g : gs) {
            if (g.pending()) {
                pending++;
            }
            if (g.dupPending()) {
                dups++;
            }
            if (Audit.level(g) == AuditLevel.INFO) {
                info++;
            }
        }
        int nb;
        int nh;
        synchronized (this) {
            nb = branches.size();
            nh = hidden.size();
        }
        return new Stats(gs.size(), nb, pending, dups, nh, info, dispatcher.snapshot().queued());
    }

    // =================================================================== persistence
    public synchronized String workspaceName() {
        return storage.name();
    }

    public synchronized String workspaceLocation() {
        return storage.location();
    }

    /** Save what changed. False = saving is on hold; throws when it failed (it is tried again). See {@link Saver#flush}. */
    public boolean flush() {
        return saver.flush();
    }

    /** V_16.13 (P2): why nothing is being written, or null. */
    public SaveHold saveHold() {
        return saver.saveHold();
    }

    /** The last save failed (disk full, no permission...): tried again every 2 s. Null = fine. */
    public String saveError() {
        return saver.saveError();
    }

    /** What went wrong while opening this workspace, for the user; empty = nothing. */
    public List<String> openNotes() {
        return saver.openNotes();
    }

    /** False = this workspace is only in memory. */
    public boolean savedOnDisk() {
        return saver.savedOnDisk();
    }

    public boolean unsaved() {
        return saver.unsaved();
    }

    /** See {@link Saver#setRescue}. */
    public void setRescue(java.util.function.Supplier<Storage> target) {
        saver.setRescue(target);
    }

    /** See {@link Saver#resumeSaving}. */
    public boolean resumeSaving() {
        return saver.resumeSaving();
    }

    /** See {@link Saver#copyTo}. */
    public void copyTo(Storage target) {
        saver.copyTo(target);
    }

    /** Append the activity log to the open workspace folder (on close / workspace switch / export). */
    public void persistActivity() {
        if (aside || saver.saveHold() != null) {
            return;   // V_16.13: nothing goes into the folder while saving is on hold
        }
        try {
            Storage st;
            synchronized (this) {
                st = storage;
            }
            if (st != null && st.location() != null) {
                java.nio.file.Path dir = java.nio.file.Path.of(st.location());
                themythofcrawl.core.ActivityLog.persistTo(java.nio.file.Files.isDirectory(dir) ? dir : null);
            }
        } catch (RuntimeException ignored) {
            // memory-only workspace or bad path: the in-memory log still has everything
        }
    }

    /** V_16.13 (R4): this computer's id, and every computer that worked in the open workspace: id -> name. */
    private volatile String machine = "";
    private volatile String machineName = "";
    private final Map<String, String> machines = new java.util.concurrent.ConcurrentHashMap<>();

    public void setMachine(String id, String name) {
        machine = Text.nz(id);
        machineName = Text.nz(name);
        changes.structure();
    }

    public String machine() {
        return machine;
    }

    /** Name of a computer of {@link ApiGroup#machines()}. */
    public String machineName(String id) {
        return machine.equals(id) ? machineName : machines.getOrDefault(id, "Máy khác");
    }

    String stateJson() {
        // writing them down clears their own marks: whoever asked may not be saving, so the next save must still see them
        stateDirty |= book.dirty() || hits.dirty();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 3);
        m.put("save", saver.saveNo());
        List<Object> bs = new ArrayList<>();
        for (Branch b : branches) {
            bs.add(Map.of("id", b.id(), "name", b.name(), "created", b.created()));
        }
        m.put("branches", bs);
        m.put("active_branch", activeBranchId);
        m.put("next_branch", nextBranchId);
        m.put("next_gid", nextGid);
        m.put("recent_dest", new ArrayList<>(recentDest));
        m.put("seen", new ArrayList<>(seenKeys));
        same.write(m);
        put(m, "compare", decisions.toMap());
        put(m, "pushed", pushes.toMap());
        put(m, "pushed_reads", pushes.readsToMap());
        Map<String, Object> sg = new LinkedHashMap<>(seenGid);
        m.put("seen_gid", sg);
        List<Object> rules = new ArrayList<>();
        for (BranchRule r : branchRules) {
            rules.add(Map.of("prefix", r.prefix(), "roles", r.roles()));
        }
        m.put("branch_rules", rules);
        m.put("path_node_types", new LinkedHashMap<>(pathNodeTypes));
        m.put("path_colors", new LinkedHashMap<>(pathColors));
        List<Object> cls = new ArrayList<>();
        for (GroupCluster cl : clusters) {
            cls.add(cl.toMap());
        }
        m.put("clusters", cls);
        m.put("next_cluster_id", nextClusterId);
        Map<String, Object> pcs = new java.util.TreeMap<>(machines);
        if (!machine.isEmpty()) {
            pcs.put(machine, machineName);
        }
        m.put("machines", pcs);
        m.put("skipped", skipped);
        m.put("targets", targets == null ? null : targets.toJson());
        m.put("hits", hits.toJson());
        m.put("places", book.toJson());
        return Json.write(m);
    }

    /** Close the current workspace (saving it) and open another one. */
    public void open(Storage next) {
        saver.betweenCaptures(() -> openNow(next));
    }

    /** See {@link Saver#moveTo}. */
    public void moveTo(Storage target) {
        saver.moveTo(target);
    }

    /** See {@link Saver#still}: {@code job} gets the folder of the open workspace. */
    public <T> T whileStill(java.util.concurrent.Callable<T> job) {
        return saver.still(d -> call(job), null);
    }

    /** The same, and the workspace is read again from disk when the job changed it (its result is not null). */
    public <T> T whileStill(java.util.concurrent.Callable<T> job, java.util.function.Supplier<Storage> reopen) {
        return saver.still(d -> call(job), reopen);
    }

    private static <T> T call(java.util.concurrent.Callable<T> job) throws java.io.IOException {
        try {
            return job.call();
        } catch (java.io.IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    void openNow(Storage next) {
        cancelPending("Đổi workspace");
        synchronized (saver.lock) {
            openLocked(next);
        }
        if (saver.saveHold() == null) {
            saver.verify(next, next.stateNotes().isEmpty() ? saver.saveNo() : 0);   // an older copy was used: said already
        }
    }

    @SuppressWarnings("unchecked")
    private void openLocked(Storage next) {
        saver.flushQuietly();
        List<String> notes = new ArrayList<>();
        String rescued = saver.rescue();
        if (rescued != null) {
            notes.add(rescued);
        }
        persistActivity();
        if (!aside) {
            themythofcrawl.core.ActivityLog.persistTo(null);     // the lines left belong to the workspace being closed
        }
        Map<String, Object> m;
        SaveHold broken = null;
        try {
            m = next.readState();
            notes.addAll(next.stateNotes());
        } catch (RuntimeException e) {
            m = null;
            broken = new SaveHold(SaveHold.Kind.UNREADABLE, e.getMessage() == null ? e.toString() : e.getMessage());
            bridge.err(Text.EXT_NAME + ": không đọc được state.json: " + e);
        }
        TargetList t = null;
        String tj = m == null ? null : Json.str(m, "targets", null);
        if (tj != null) {
            try {
                t = TargetList.fromJson(tj);
            } catch (RuntimeException e) {
                notes.add("Danh sách Excel chuẩn trong workspace bị lỗi, không đọc được: nạp lại file Excel chuẩn.");
            }
        }
        Map<Integer, TargetEntry> byRow = new HashMap<>();
        if (t != null) {
            for (TargetEntry e : t.entries()) {
                byRow.put(e.rowNo(), e);
            }
        }
        List<ApiGroup> loaded = new ArrayList<>();
        for (String bad : next.loadGroups(doc -> loaded.add(GroupCodec.fromJson(doc, next, byRow::get)))) {
            notes.add(bad);
            bridge.err(Text.EXT_NAME + ": " + bad);
        }
        loaded.sort(Comparator.comparingInt(ApiGroup::gid));
        boolean fresh = m == null && loaded.isEmpty();
        if (m == null) {
            m = StateRebuild.from(loaded);
        }
        Storage old;
        synchronized (this) {
            old = storage;
            storage = next;
            saver.opened(Json.num(m, "save", 0), notes);
            if (!aside) {
                themythofcrawl.core.ActivityLog.opened();
                themythofcrawl.core.ActivityLog.add(themythofcrawl.core.ActivityLog.Kind.ENGINE, "Mở workspace: " + next.name(), "");
            }
            groups.clear();
            hidden.clear();
            copies.clear();
            branches.clear();
            pathNodeTypes.clear();
            pathColors.clear();
            clusters.clear();
            recentActions.clear();
            seenKeys.clear();
            seenGid.clear();
            recentDest.clear();
            dirtyGroups.clear();
            deletedGids.clear();
            for (Object o : Json.list(m, "branches")) {
                Map<String, Object> bm = (Map<String, Object>) o;
                branches.add(new Branch((int) Json.num(bm, "id", 1), Json.str(bm, "name", Hierarchy.DEFAULT_PATH),
                        Json.str(bm, "created", null)));
            }
            if (branches.isEmpty()) {
                branches.add(new Branch(1, Hierarchy.DEFAULT_PATH, null));
            }
            activeBranchId = (int) Json.num(m, "active_branch", branches.get(0).id());
            nextBranchId = (int) Json.num(m, "next_branch", branches.stream().mapToInt(Branch::id).max().orElse(1) + 1);
            int maxGid = Math.max(next.highestNumber(), loaded.stream().mapToInt(ApiGroup::gid).max().orElse(0));
            nextGid = Math.max((int) Json.num(m, "next_gid", 1), maxGid + 1);
            for (Object o : Json.list(m, "recent_dest")) {
                recentDest.add(String.valueOf(o));
            }
            for (Object o : Json.list(m, "seen")) {
                seenKeys.add(String.valueOf(o));
            }
            Json.obj(m, "seen_gid").forEach((k, v) -> {
                if (v instanceof Number n) {
                    seenGid.put(k, n.intValue());
                }
            });
            Json.obj(m, "path_node_types").forEach((k, v) -> {
                if (v != null && !String.valueOf(v).isBlank()) {
                    pathNodeTypes.put(k, String.valueOf(v));
                }
            });
            Json.obj(m, "path_colors").forEach((k, v) -> {
                String c = themythofcrawl.core.BranchColors.clean(v == null ? null : String.valueOf(v));
                if (c != null) {
                    pathColors.put(k, c);
                }
            });
            machines.clear();
            Json.obj(m, "machines").forEach((k, v) -> machines.put(k, String.valueOf(v)));
            for (Object o : Json.list(m, "clusters")) {
                if (o instanceof Map<?, ?> cm) {
                    GroupCluster cl = GroupCluster.fromMap((Map<String, Object>) cm);
                    if (!cl.isEmpty()) {
                        clusters.add(cl);
                    }
                }
            }
            nextClusterId = Math.max((int) Json.num(m, "next_cluster_id", clusters.size() + 1), clusters.size() + 1);
            skipped = (int) Json.num(m, "skipped", 0);
            for (ApiGroup g : loaded) {
                if (g.hidden()) {
                    hidden.put(g.gid(), g);
                } else {
                    groups.put(g.gid(), g);
                }
                if (g.bookKey() != null) {
                    copies.computeIfAbsent(g.bookKey(), k -> new ArrayList<>()).add(g);
                }
            }
            copies.keySet().forEach(this::refreshDupTotals);
            refreshSnapshot();
            stateDirty = false;
        }
        List<BranchRule> rules = new ArrayList<>();
        for (Object o : Json.list(m, "branch_rules")) {
            Map<String, Object> rm = (Map<String, Object>) o;
            Map<String, Boolean> rr = new LinkedHashMap<>();
            Json.obj(rm, "roles").forEach((k, v) -> rr.put(k, Boolean.TRUE.equals(v)));
            rules.add(new BranchRule(Json.str(rm, "prefix", ""), rr));
        }
        branchRules = rules;
        targets = t;
        hits.load(Json.str(m, "hits", null), t == null ? null : t.signature());
        List<Integer> live = loaded.stream().map(ApiGroup::gid).toList();
        book.load(Json.str(m, "places", null), live);
        for (ApiGroup g : loaded) {
            Audit.recalc(g);
        }
        same.open(m, loaded, fresh);
        decisions.open(Json.obj(m, "compare"));
        pushes.open(Json.obj(m, "pushed"), Json.obj(m, "pushed_reads"));
        if (same.old()) {
            regroup();
        }
        if (old != next) {
            old.close();
        }
        SaveHold first = next.attach();
        if (broken != null || first != null) {
            saver.hold(next, broken != null ? broken : first);
        }
        Set<Integer> again = next.outdated();
        if (!again.isEmpty()) {
            synchronized (this) {
                for (ApiGroup g : loaded) {
                    if (again.contains(g.gid())) {
                        dirtyGroups.add(g);
                    }
                }
            }
        }
        for (String n : notes) {
            log(n, null);
        }
        changes.structure();
        log("Đang dùng workspace " + next.name() + ", " + loaded.size() + " API, lưu ở " + next.location(), null);
    }

    /** Kết quả Ping kiểm tra Session còn sống hay đã hết hạn cho 1 Role. */
    public record ProbeResult(String roleName, Integer status, long elapsedMs, String error) {
        public boolean alive() {
            return error == null && status != null && status >= 200 && status < 400;
        }

        public boolean dead() {
            return error != null || (status != null && (status == 401 || status == 403));
        }

        public String badge() {
            if (error != null && !error.isBlank()) {
                return "Lỗi kết nối";
            }
            if (status == null) {
                return "Lỗi kết nối";
            }
            if (status >= 200 && status < 400) {
                return "Còn hạn " + status;
            }
            if (status == 401) {
                return "Hết hạn 401";
            }
            if (status == 403) {
                return "Bị chặn 403";
            }
            return "Mã " + status;
        }
    }

    /** Sends a lightweight one-off probe request for {@code role} using {@code sample} API without mutating group results. */
    public ProbeResult probeRole(ApiGroup sample, Role role) {
        if (sample == null || role == null) {
            return new ProbeResult(role == null ? "" : role.name(), null, 0, "Thiếu API mẫu hoặc Role");
        }
        byte[] orig = requestOf(sample, sample.origResult());
        if (orig == null || orig.length == 0 || sample.bare()) {
            return new ProbeResult(role.name(), null, 0, "Không có dữ liệu request gốc");
        }
        try {
            byte[] req = builder.build(orig, role.rules());
            Bridge.Sent sent = bridge.send(sample.service(), req);
            if (sent == null) {
                return new ProbeResult(role.name(), null, 0, "Không nhận được phản hồi");
            }
            Integer status = sent.response() == null ? null : HttpBytes.statusCode(sent.response());
            return new ProbeResult(role.name(), status, sent.elapsedMs(), sent.error());
        } catch (Exception e) {
            return new ProbeResult(role.name(), null, 0, e.getMessage());
        }
    }

    /** Asynchronous wrapper over {@link #probeRole(ApiGroup, Role)} running on {@code sendExec}. */
    public void probeRoleAsync(ApiGroup sample, Role role, java.util.function.Consumer<ProbeResult> onDone) {
        if (closed) {
            return;
        }
        sendExec.execute(() -> {
            ProbeResult res = probeRole(sample, role);
            if (onDone != null) {
                onDone.accept(res);
            }
        });
    }

    public void close() {
        closed = true;
        teamSync.close();
        googleSheets.close();
        proxyQueue.releaseAll(ProxyInterceptQueue.ResolutionKind.DROP);
        dispatcher.stop();
        // V_12.8: stop AND wait for the background threads first (a periodic flush or a capture still running used to
        // write into the workspace after close returned), then the last flush, then close the storage
        captureExec.shutdownNow();
        sendExec.shutdownNow();
        scheduler.shutdownNow();
        same.exec().shutdownNow();
        awaitStopped(4_000L, scheduler, captureExec, sendExec, same.exec());
        saver.stop();
        saver.flushQuietly();
        saver.rescue();
        persistActivity();
        synchronized (this) {
            storage.close();
        }
    }

    private static void awaitStopped(long budgetMs, ExecutorService... pools) {
        String me = Thread.currentThread().getName();
        if (me.startsWith("JCrawl-capture") || me.startsWith("JCrawl-send") || me.startsWith("JCrawl-timer")
                || me.startsWith("JCrawl-logger-push")) {
            return; // closing from one of these threads: it cannot wait for itself
        }
        long deadline = System.currentTimeMillis() + budgetMs;
        for (ExecutorService p : pools) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) {
                return;
            }
            try {
                p.awaitTermination(left, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
