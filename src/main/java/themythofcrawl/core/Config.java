package themythofcrawl.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Every option of the extension, with defaults and the same clamping rules as before. Mutable copy. */
public final class Config {
    public static final String DEFAULT_STATIC_EXT = "js,mjs,css,map,png,jpg,jpeg,gif,bmp,ico,svg,webp,avif,tif,tiff,"
            + "woff,woff2,ttf,otf,eot,mp3,mp4,m4a,webm,wav,ogg,avi,mov,flv,swf";
    public static final String DEFAULT_API_REGEX = "(?i)(/api/|/v[0-9]+(/|$)|/graphql|/rest/|/rpc/|/services?/|\\.json$)";

    /** Outgoing pacing presets; CUSTOM keeps the user's numbers. */
    public enum SendProfile {
        HUMAN("Như người dùng thật - an toàn (khuyên dùng)", 700, 40, 1),
        BALANCED("Cân bằng", 250, 30, 2),
        FAST("Nhanh - dễ bị chặn 429", 60, 10, 4),
        CUSTOM("Tùy chỉnh", -1, -1, -1);

        public final String label;
        public final int delayMs;
        public final int jitterPct;
        public final int concurrency;

        SendProfile(String label, int delayMs, int jitterPct, int concurrency) {
            this.label = label;
            this.delayMs = delayMs;
            this.jitterPct = jitterPct;
            this.concurrency = concurrency;
        }
    }

    public enum CopyFallback {
        FOUND("STT của API trong dự án (thứ tự tìm thấy, giống trên cây)"),
        NONE("Không đánh số (chỉ chép path)"),
        COUNTER("Số tăng dần theo lần chép (1, 2, 3...) - dễ đếm"),
        API("Dùng số API # (thứ tự bắt)");

        public final String label;

        CopyFallback(String label) {
            this.label = label;
        }
    }

    public enum QueryModeOption {
        IGNORE("Bỏ qua query trong file (mặc định)"),
        NAMES("Request phải có đúng tên tham số query của dòng"),
        VALUES("Tên + giá trị query phải khớp (app định tuyến kiểu ?action=getUser)");

        public final String label;

        QueryModeOption(String label) {
            this.label = label;
        }
    }

    /** What happens when an API with the tag "Tải lại" is met at another branch. */
    public enum RefreshPolicy {
        TAG_ONLY("Thêm như API khác, chỉ gắn nhãn"),
        AUTO_SKIP_DUP("Bỏ qua, chỉ giữ bản gốc (nên dùng)"),
        AUTO_CLUSTER("Thêm vào, gom chung một nhóm trong nhánh"),
        AUTO_HIDE("Thêm nhưng ẩn, xem lại ở Cần xử lý");

        public final String label;

        RefreshPolicy(String label) {
            this.label = label;
        }
    }

    // capture
    public boolean captureEnabled = false;
    public boolean inScopeOnly = true;
    public boolean ignoreStatic = true;
    public String staticExt = DEFAULT_STATIC_EXT;
    public boolean apiRegexEnabled = true;
    public String apiRegex = DEFAULT_API_REGEX;
    public boolean ignoreOptionsHead = true;
    public boolean dedup = true;
    public boolean dedupNormalizeIds = false;
    public boolean dedupPerBranch = false;
    // placement
    public boolean confirmNewApis = true;
    public boolean restoreKnownPlace = true;
    public boolean dupNewPlace = true;
    /** V_10.4: JCrawl's own sends go outside Burp (Logger / Logger++ do not see them). */
    public boolean quietSend = false;
    /** V_11.6: "Gửi tới site" on a held request: false = JCrawl sends it via Burp (always reaches the server and Logger++), true = hand it back to the Proxy. */
    public boolean heldForwardViaProxy = false;
    /** V_15.12: after "Gửi tới site" on a held request, also write that exchange straight to the round's server index. */
    public boolean heldPushDirect = false;
    /** V_12.8: how long a request stays in "Chờ duyệt" before JCrawl keeps it on the tree (unsent) and frees the browser. */
    public int heldWaitMinutes = 10;
    /** V_11.6 Chặn - phạm vi thêm (see GateScope): Scope Burp, host list, exclude list, path patterns, Excel only. */
    public boolean gateBurpScope = false;
    public String gateHosts = "";
    public String gateExclude = "";
    public String gatePaths = "";
    public boolean gateExcelOnly = false;
    public boolean showGhosts = true;
    /** V_12.8 tree: branch colours (BranchColors.Style / Source names) and "only the branch being viewed stays open". */
    public String treeColorStyle = BranchColors.Style.RAIL_TINT.name();
    public String treeColorSource = BranchColors.Source.CLUSTER.name();
    public boolean treeAccordion = false;
    /** V_16.15 tree: level of the feature clusters, row spacing (TreeSpacing), what happens around the branch being worked on
     *  (WorkScope.Mode), one row for a chain of only children, and a row of their own for the APIs of a branch that also has sub-branches. */
    public int treeClusterLevel = BranchColors.DEFAULT_CLUSTER_LEVEL;
    public String treeSpacing = TreeSpacing.NORMAL.name();
    /** V_16.23: the measures the user set by hand; they count when treeSpacing is CUSTOM (see {@link #treeSize()}). */
    public int treeRow = TreeSpacing.CUSTOM.size.row();
    public int treeIndent = TreeSpacing.CUSTOM.size.indent();
    public int treeGap = TreeSpacing.CUSTOM.size.gap();
    /** V_16.23: how the icon of a branch is drawn (IconStyle), and the static files of a branch in one row ("12 file tĩnh"). */
    public String treeIcons = IconStyle.LINE.name();
    public boolean treeStatics = true;
    /** V_16.24: the row of filters above the APIs on "Theo nhánh". */
    public boolean treeChips = true;
    /** V_16.24: the lists of branches go to the branch where the browser is at work, see {@code ui.Follow}. */
    public boolean treeFollow = true;
    public String treeWorkMode = WorkScope.Mode.DIM.name();
    public boolean treeChains = true;
    public boolean treeApiRow = false;
    // sending
    public boolean autoRepeater = false;
    public boolean autoSend = false;
    public boolean autoSendOriginal = false;
    public boolean numberRolesInTab = true;
    public boolean includeBranchInTab = false;
    public int threads = 5;
    public int shortPathLen = 40;
    public SendProfile sendProfile = SendProfile.HUMAN;
    public int sendDelayMs = 700;
    public int sendJitterPct = 40;
    public int hostConcurrency = 1;
    public int maxRetries = 3;
    // Excel list
    public boolean targetOnly = false;
    public boolean targetUsePosition = true;
    public boolean targetAllowPrefix = false;
    public boolean targetIdsAsParams = true;
    public QueryModeOption targetQueryMode = QueryModeOption.IGNORE;
    // copy STT + path
    public String copyFormat = "{stt}. {path}";
    public CopyFallback copySttFallback = CopyFallback.FOUND;
    public int copyCounter = 1;
    public boolean excelPositionCopyFormat = true;
    // Action API (POST/PUT/PATCH/DELETE) crawl protection (V_3.4_beta: default NONE = passthrough until user configures)
    public ActionEngine.ActionMode actionMode = ActionEngine.ActionMode.NONE;
    /** V_16.22: IDs that answers of the site name go into the pool ("Kho ID"). */
    public boolean harvestIds = true;
    /** What the settings of a version before V_16.22 say about sending an API with a 2xx again; null = nothing. Only to read them. */
    public transient String oldLock;
    /** Only read, from a version before V_16.22: it is a rule now ({@link OldRules#HOLD_ID}). */
    public boolean holdActionAtProxy = false;
    // Tag REFRESH (GET-after-Action)
    public RefreshPolicy refreshPolicy = RefreshPolicy.AUTO_SKIP_DUP;
    public boolean autoDetectRefresh = true;

    /** V_16.23: the one measure every tree and table of APIs takes its rows, steps and gaps from. */
    public TreeSpacing.Size treeSize() {
        TreeSpacing s = TreeSpacing.of(treeSpacing);
        return s == TreeSpacing.CUSTOM ? new TreeSpacing.Size(treeRow, treeIndent, treeGap) : s.size;
    }

    /** V_16.15: true when the branch trees look the same with both settings (else they are built again). */
    public boolean sameTree(Config o) {
        return showGhosts == o.showGhosts && treeClusterLevel == o.treeClusterLevel && treeChains == o.treeChains
                && treeApiRow == o.treeApiRow && treeSize().equals(o.treeSize()) && treeStatics == o.treeStatics && treeChips == o.treeChips && treeIcons.equals(o.treeIcons) && treeColorStyle.equals(o.treeColorStyle)
                && treeColorSource.equals(o.treeColorSource) && treeWorkMode.equals(o.treeWorkMode);
    }

    public Config copy() {
        return fromMap(toMap());
    }

    /** Clamp numbers and apply the selected send profile. */
    public Config normalized() {
        threads = clamp(threads, 1, 64);
        if (sendProfile != SendProfile.CUSTOM) {
            sendDelayMs = sendProfile.delayMs;
            sendJitterPct = sendProfile.jitterPct;
            hostConcurrency = sendProfile.concurrency;
        }
        sendDelayMs = clamp(sendDelayMs, 0, 60000);
        sendJitterPct = clamp(sendJitterPct, 0, 100);
        hostConcurrency = clamp(hostConcurrency, 1, 16);
        maxRetries = clamp(maxRetries, 0, 10);
        copyCounter = Math.max(1, copyCounter);
        if (copyFormat == null || copyFormat.isBlank()) {
            copyFormat = "{stt}. {path}";
        }
        shortPathLen = clamp(shortPathLen, 8, 200);
        staticExt = Text.nz(staticExt);
        apiRegex = Text.nz(apiRegex);
        if (actionMode == null) actionMode = ActionEngine.ActionMode.NONE;
        if (refreshPolicy == null) refreshPolicy = RefreshPolicy.AUTO_SKIP_DUP;
        return this;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("capture_enabled", captureEnabled);
        m.put("in_scope_only", inScopeOnly);
        m.put("ignore_static", ignoreStatic);
        m.put("static_ext", staticExt);
        m.put("api_regex_enabled", apiRegexEnabled);
        m.put("api_regex", apiRegex);
        m.put("ignore_options_head", ignoreOptionsHead);
        m.put("dedup", dedup);
        m.put("dedup_normalize_ids", dedupNormalizeIds);
        m.put("dedup_per_feature", dedupPerBranch);
        m.put("confirm_new_apis", confirmNewApis);
        m.put("restore_known_place", restoreKnownPlace);
        m.put("dup_new_place", dupNewPlace);
        m.put("quiet_send", quietSend);
        m.put("held_forward_via_proxy", heldForwardViaProxy);
        m.put("held_push_direct", heldPushDirect);
        m.put("held_wait_minutes", heldWaitMinutes);
        m.put("tree_color_style", treeColorStyle);
        m.put("tree_branch_color", treeColorSource);
        m.put("tree_accordion", treeAccordion);
        m.put("tree_cluster_level", treeClusterLevel);
        m.put("tree_spacing", treeSpacing);
        m.put("tree_row", treeRow);
        m.put("tree_indent", treeIndent);
        m.put("tree_gap", treeGap);
        m.put("tree_icons", treeIcons);
        m.put("tree_statics", treeStatics);
        m.put("tree_chips", treeChips);
        m.put("tree_follow", treeFollow);
        m.put("tree_work_mode", treeWorkMode);
        m.put("tree_chains", treeChains);
        m.put("tree_api_row", treeApiRow);
        m.put("gate_burp_scope", gateBurpScope);
        m.put("gate_hosts", gateHosts);
        m.put("gate_exclude", gateExclude);
        m.put("gate_paths", gatePaths);
        m.put("gate_excel_only", gateExcelOnly);
        m.put("show_ghosts", showGhosts);
        m.put("auto_repeater", autoRepeater);
        m.put("auto_send", autoSend);
        m.put("auto_send_original", autoSendOriginal);
        m.put("number_roles_in_tab", numberRolesInTab);
        m.put("include_feature_in_tab", includeBranchInTab);
        m.put("threads", threads);
        m.put("short_path_len", shortPathLen);
        m.put("send_profile", sendProfile.name());
        m.put("send_delay_ms", sendDelayMs);
        m.put("send_jitter_pct", sendJitterPct);
        m.put("host_concurrency", hostConcurrency);
        m.put("max_retries", maxRetries);
        m.put("target_only", targetOnly);
        m.put("target_use_position", targetUsePosition);
        m.put("target_allow_prefix", targetAllowPrefix);
        m.put("target_ids_as_params", targetIdsAsParams);
        m.put("target_query_mode", targetQueryMode.name().toLowerCase(java.util.Locale.ROOT));
        m.put("copy_format", copyFormat);
        m.put("copy_stt_fallback", copySttFallback.name().toLowerCase(java.util.Locale.ROOT));
        m.put("copy_stt_chosen", true);                 // V_16.16: before it "none" was what nobody had chosen
        m.put("copy_counter", copyCounter);
        m.put("excel_position_copy_format", excelPositionCopyFormat);
        m.put("action_mode", actionMode.name());
        m.put("harvest_ids", harvestIds);
        if (holdActionAtProxy) {
            m.put("hold_action_at_proxy", true);
        }
        m.put("refresh_policy", refreshPolicy.name());
        m.put("auto_detect_refresh", autoDetectRefresh);
        return m;
    }

    public static Config fromMap(Map<String, Object> m) {
        Config c = new Config();
        if (m == null) {
            return c.normalized();
        }
        c.captureEnabled = b(m, "capture_enabled", c.captureEnabled);
        c.inScopeOnly = b(m, "in_scope_only", c.inScopeOnly);
        c.ignoreStatic = b(m, "ignore_static", c.ignoreStatic);
        c.staticExt = s(m, "static_ext", c.staticExt);
        c.apiRegexEnabled = b(m, "api_regex_enabled", c.apiRegexEnabled);
        c.apiRegex = s(m, "api_regex", c.apiRegex);
        c.ignoreOptionsHead = b(m, "ignore_options_head", c.ignoreOptionsHead);
        c.dedup = b(m, "dedup", c.dedup);
        c.dedupNormalizeIds = b(m, "dedup_normalize_ids", c.dedupNormalizeIds);
        c.dedupPerBranch = b(m, "dedup_per_feature", c.dedupPerBranch);
        c.confirmNewApis = b(m, "confirm_new_apis", c.confirmNewApis);
        c.restoreKnownPlace = b(m, "restore_known_place", c.restoreKnownPlace);
        c.dupNewPlace = b(m, "dup_new_place", c.dupNewPlace);
        c.quietSend = b(m, "quiet_send", c.quietSend);
        c.heldForwardViaProxy = b(m, "held_forward_via_proxy", c.heldForwardViaProxy);
        c.heldPushDirect = b(m, "held_push_direct", c.heldPushDirect);
        c.heldWaitMinutes = Math.max(1, Math.min(120, i(m, "held_wait_minutes", c.heldWaitMinutes)));
        c.treeColorStyle = BranchColors.Style.of(s(m, "tree_color_style", c.treeColorStyle)).name();
        // V_16.15: a new key. Every older version wrote "ICON" (its default) whether or not the user had picked it,
        // so only the choices that were not the default are taken over
        String old = s(m, "tree_color_source", "");
        c.treeColorSource = BranchColors.Source.of(s(m, "tree_branch_color",
                "ICON".equalsIgnoreCase(old) ? c.treeColorSource : old)).name();
        c.treeAccordion = b(m, "tree_accordion", c.treeAccordion);
        c.treeClusterLevel = Math.max(1, Math.min(BranchColors.MAX_CLUSTER_LEVEL, i(m, "tree_cluster_level", c.treeClusterLevel)));
        c.treeSpacing = TreeSpacing.of(s(m, "tree_spacing", c.treeSpacing)).name();
        TreeSpacing.Size own = new TreeSpacing.Size(i(m, "tree_row", c.treeRow), i(m, "tree_indent", c.treeIndent), i(m, "tree_gap", c.treeGap));
        c.treeRow = own.row();
        c.treeIndent = own.indent();
        c.treeGap = own.gap();
        c.treeIcons = IconStyle.of(s(m, "tree_icons", c.treeIcons)).name();
        c.treeStatics = b(m, "tree_statics", c.treeStatics);
        c.treeChips = b(m, "tree_chips", c.treeChips);
        c.treeFollow = b(m, "tree_follow", c.treeFollow);
        c.treeWorkMode = WorkScope.Mode.of(s(m, "tree_work_mode", c.treeWorkMode)).name();
        c.treeChains = b(m, "tree_chains", c.treeChains);
        c.treeApiRow = b(m, "tree_api_row", c.treeApiRow);
        c.gateBurpScope = b(m, "gate_burp_scope", c.gateBurpScope);
        c.gateHosts = s(m, "gate_hosts", c.gateHosts);
        c.gateExclude = s(m, "gate_exclude", c.gateExclude);
        c.gatePaths = s(m, "gate_paths", c.gatePaths);
        c.gateExcelOnly = b(m, "gate_excel_only", c.gateExcelOnly);
        c.showGhosts = b(m, "show_ghosts", c.showGhosts);
        c.autoRepeater = b(m, "auto_repeater", c.autoRepeater);
        c.autoSend = b(m, "auto_send", c.autoSend);
        c.autoSendOriginal = b(m, "auto_send_original", c.autoSendOriginal);
        c.numberRolesInTab = b(m, "number_roles_in_tab", c.numberRolesInTab);
        c.includeBranchInTab = b(m, "include_feature_in_tab", c.includeBranchInTab);
        c.threads = i(m, "threads", c.threads);
        c.shortPathLen = i(m, "short_path_len", c.shortPathLen);
        c.sendProfile = e(SendProfile.class, m.get("send_profile"), c.sendProfile);
        c.sendDelayMs = i(m, "send_delay_ms", c.sendDelayMs);
        c.sendJitterPct = i(m, "send_jitter_pct", c.sendJitterPct);
        c.hostConcurrency = i(m, "host_concurrency", c.hostConcurrency);
        c.maxRetries = i(m, "max_retries", c.maxRetries);
        c.targetOnly = b(m, "target_only", c.targetOnly);
        c.targetUsePosition = b(m, "target_use_position", c.targetUsePosition);
        c.targetAllowPrefix = b(m, "target_allow_prefix", c.targetAllowPrefix);
        c.targetIdsAsParams = b(m, "target_ids_as_params", c.targetIdsAsParams);
        c.targetQueryMode = e(QueryModeOption.class, m.get("target_query_mode"), c.targetQueryMode);
        c.copyFormat = s(m, "copy_format", c.copyFormat);
        c.copySttFallback = e(CopyFallback.class, m.get("copy_stt_fallback"), c.copySttFallback);
        if (c.copySttFallback == CopyFallback.NONE && !b(m, "copy_stt_chosen", false)) {
            c.copySttFallback = CopyFallback.FOUND;
        }
        c.copyCounter = i(m, "copy_counter", c.copyCounter);
        c.excelPositionCopyFormat = b(m, "excel_position_copy_format", c.excelPositionCopyFormat);
        c.oldLock = m.get("lock_2xx_strategy") == null ? null : String.valueOf(m.get("lock_2xx_strategy"));
        c.actionMode = Resend.meant(e(ActionEngine.ActionMode.class, m.get("action_mode"), c.actionMode), c.oldLock);
        c.harvestIds = b(m, "harvest_ids", c.harvestIds);
        c.holdActionAtProxy = b(m, "hold_action_at_proxy", c.holdActionAtProxy);
        c.refreshPolicy = e(RefreshPolicy.class, m.get("refresh_policy"), c.refreshPolicy);
        c.autoDetectRefresh = b(m, "auto_detect_refresh", c.autoDetectRefresh);
        return c.normalized();
    }

    private static boolean b(Map<String, Object> m, String k, boolean def) {
        return m.containsKey(k) ? Text.asBool(m.get(k), def) : def;
    }

    private static String s(Map<String, Object> m, String k, String def) {
        Object v = m.get(k);
        return v == null ? def : String.valueOf(v);
    }

    private static int i(Map<String, Object> m, String k, int def) {
        Object v = m.get(k);
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return v == null ? def : Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static <E extends Enum<E>> E e(Class<E> type, Object v, E def) {
        if (v == null) {
            return def;
        }
        try {
            return Enum.valueOf(type, String.valueOf(v).trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return def;
        }
    }
}
