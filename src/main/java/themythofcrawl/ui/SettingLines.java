package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.core.ConfigWords.Choice;
import themythofcrawl.core.CopyFormat;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.server.NameStyle;
import themythofcrawl.ui.Setting.Part;
import themythofcrawl.ui.theme.FontManager;

/** V_16.21: every line of the page Cài đặt, in the order it stands there. */
final class SettingLines {
    private static final Pattern FIELD = Pattern.compile("\\{([^{}\\s]*)\\}");
    private static final List<String> FIELDS = List.of("stt", "path", "method", "endpoint", "url", "api");
    private static final Map<String, Object> USUAL = new Config().normalized().toMap();

    private final MainPanel ui;
    private final Engine engine;
    private final SettingsPage page;
    private final List<Setting> out = new ArrayList<>();

    private SettingLines(MainPanel ui, SettingsPage page) {
        this.ui = ui;
        this.engine = ui.engine;
        this.page = page;
    }

    static List<Setting> all(MainPanel ui, SettingsPage page) {
        SettingLines l = new SettingLines(ui, page);
        l.catching();
        l.same();
        l.sending();
        l.gate();
        l.excel();
        l.server();
        l.look();
        l.workspace();
        l.support();
        return List.copyOf(l.out);
    }

    private Setting add(Setting s) {
        out.add(s);
        return s;
    }

    /** A setting of {@link Config}. */
    private Setting of(Part part, String key) {
        return add(Setting.of(part, key)).kept(() -> page.value(key), null, USUAL.get(key));
    }

    /** A setting of this machine alone, kept outside {@link Config}. */
    private <T> Setting mine(Setting s, Supplier<T> get, Consumer<T> set, T usual) {
        @SuppressWarnings("unchecked")
        Consumer<Object> put = v -> set.accept((T) v);
        return add(s).kept(get::get, put, usual);
    }

    private Setting act(Part part, String key, String name, String button, Supplier<String> says, Runnable run) {
        return add(Setting.act(part, key, name, button, says, run));
    }

    private Config now() {
        return engine.config();
    }

    // ------------------------------------------------------------------ what is captured
    private void catching() {
        Part p = Part.CATCH;
        of(p, "in_scope_only");
        of(p, "ignore_static");
        of(p, "static_ext").wide().only(() -> now().ignoreStatic, "Chỉ dùng khi đang bật Bỏ qua file tĩnh");
        of(p, "api_regex_enabled");
        of(p, "api_regex").wide().says(page::patternSays);
        of(p, "auto_repeater");
        of(p, "ignore_options_head").seldom();
        add(Setting.info(p, "skipped", "Request đã bỏ qua", () -> HistoryPane.number(engine.skippedCount()),
                () -> engine.skippedCount() == 0 ? "Chưa bỏ request nào" : "Lần gần nhất: " + engine.lastSkipReason())).find("không bắt được thiếu api lọc");
    }

    private void same() {
        Part p = Part.SAME;
        of(p, "dedup");
        of(p, "confirm_new_apis");
        act(p, "marks", "Phần thay đổi trong đường dẫn", "Các mẫu đã đánh dấu...",
                () -> "Chỗ nào là session, tên, mã: /api/users/binh và /api/users/an là một API", () -> MarkDialogs.list(ui)).find("id pattern gộp tách");
        act(p, "tags", "Nhãn của API", "Nhãn và API tải lại...", () -> "Thêm, sửa nhãn và chọn API nào là API tải lại", ui::openTagManager).find("quan ly nhan tag refresh");
        of(p, "dedup_normalize_ids").seldom();
        of(p, "dedup_per_feature").seldom();
        of(p, "restore_known_place").seldom();
        of(p, "dup_new_place").seldom();
        of(p, "show_ghosts").seldom();
        of(p, "refresh_policy").seldom();
        of(p, "auto_detect_refresh").seldom();
    }

    // ------------------------------------------------------------------ sending
    private boolean own() {
        return now().sendProfile == Config.SendProfile.CUSTOM;
    }

    /** A number that comes with the speed: there when the speed is one's own, and no way back of its own. */
    private Setting pace(String key) {
        Setting s = of(Part.SEND, key).seldom(this::own);
        s.usual = null;
        return s;
    }

    private void sending() {
        Part p = Part.SEND;
        of(p, "send_profile").says(() -> {
            Config c = now();
            String say = Setting.of(Part.SEND, "send_profile").choice(c.sendProfile.name()).say();
            return own() ? "" : say + ". Nghỉ " + span(c) + " giữa hai request";
        });
        pace("send_delay_ms").says(() -> perMinute(now()));
        pace("send_jitter_pct").says(() -> now().sendDelayMs == 0 || now().sendJitterPct == 0 ? "" : "Mỗi lần nghỉ từ " + span(now()));
        pace("host_concurrency");
        of(p, "max_retries").seldom();
        of(p, "threads").seldom();
        of(p, "auto_send_original").seldom();
        of(p, "quiet_send");
        act(p, "logger", "Logger++ có thấy request không", "Xem cách kiểm tra", () -> "Cách tìm request vừa gửi trong Logger++", page::checkLogger).find("logger ping thử gửi");
        add(Setting.head(p, "Tên tab trong Repeater"));
        of(p, "number_roles_in_tab");
        of(p, "include_feature_in_tab");
        of(p, "short_path_len");
    }

    /** "420 đến 980 ms". */
    static String span(Config c) {
        int off = Math.round(c.sendDelayMs * c.sendJitterPct / 100f);
        return off == 0 ? HistoryPane.number(c.sendDelayMs) + " ms" : HistoryPane.number(c.sendDelayMs - off) + " đến " + HistoryPane.number(c.sendDelayMs + off) + " ms";
    }

    static String perMinute(Config c) {
        return c.sendDelayMs == 0 ? "Không nghỉ, dễ bị site chặn (429)"
                : "Nhiều nhất khoảng " + HistoryPane.number(Math.max(1, Math.round(60_000f / c.sendDelayMs))) + " request mỗi phút cho mỗi host";
    }

    // ------------------------------------------------------------------ holding back
    private void gate() {
        Part p = Part.GATE;
        act(p, "gate", "Đang chặn gì", "Thiết lập chặn...", () -> engine.proxyGate().sentence(), () -> ProxyGateDialog.show(ui)).find("cổng chặn proxy bật tắt host method");
        act(p, "held", "Hàng chờ duyệt", "Mở hàng chờ...", () -> {
            int n = engine.proxyQueue().pendingCount();
            return n == 0 ? "Không có request nào đang chờ" : n + " request đang chờ bạn quyết định";
        }, () -> ProxyInterceptDialog.showFloating(ui)).find("giữ chờ duyệt");
        of(p, "held_wait_minutes");
        of(p, "held_push_direct");
        act(p, "again", "Cách gửi lại API thao tác", "Chặn và gửi lại...", () -> "Luật cho từng API, kho ID, kiểm tra trước khi gửi",
                () -> ActionWorkbenchDialog.show(page.panel, engine, ui.api.currentGroup(), null, ActionWorkbenchDialog.TAB_STRATEGY, () -> {
                    page.load();
                    ui.syncHeader();
                })).find("chế độ luật kiểm tra kho id workbench");
        of(p, "action_mode").seldom();
        of(p, "lock_2xx_strategy").seldom();
        mine(Setting.of(p, "hold_action_at_proxy"), engine.gate()::holdsActions, engine.gate()::holdActions, false).seldom();
        of(p, "held_forward_via_proxy").seldom();
    }

    // ------------------------------------------------------------------ the file of the client, copying
    private void excel() {
        Part p = Part.EXCEL;
        act(p, "target", "File chuẩn", "Nạp file chuẩn...", () -> engine.targets() == null ? "Chưa nạp file nào, bắt API như bình thường"
                : "Đang dùng " + engine.targets().size() + " API từ " + fileName(engine.targets().source()), () -> ui.listPage.loadFile()).find("excel nạp danh sách api khách");
        String none = "Cần nạp file chuẩn trước";
        of(p, "target_only").only(() -> engine.targets() != null || now().targetOnly, none);
        of(p, "target_use_position");
        of(p, "target_allow_prefix").seldom();
        of(p, "target_ids_as_params").seldom();
        of(p, "target_query_mode").seldom();
        add(Setting.head(p, "Chép số thứ tự và đường dẫn"));
        of(p, "copy_format").wide().says(this::copied);
        of(p, "copy_stt_fallback").seldom();
        act(p, "copy_counter", "Số tăng dần", "Đếm lại từ 1", () -> "Lần chép tới là số " + HistoryPane.number(now().copyCounter), page::countAgain)
                .only(() -> now().copySttFallback == Config.CopyFallback.COUNTER, "Chỉ dùng khi chọn Số tăng dần ở dòng trên").seldom(() -> now().copySttFallback == Config.CopyFallback.COUNTER)
                .find("đặt lại bộ đếm stt");
        of(p, "excel_position_copy_format").seldom();
    }

    private static String fileName(String source) {
        String s = Text.nz(source);
        try {
            Path n = Path.of(s).getFileName();
            return n == null ? s : n.toString();
        } catch (java.nio.file.InvalidPathException e) {
            return s;
        }
    }

    /** What a copied line looks like, with the API that is picked or a made up one. */
    private String copied() {
        String f = now().copyFormat;
        Matcher m = FIELD.matcher(f);
        while (m.find()) {
            if (!FIELDS.contains(m.group(1))) {
                return "Không có " + m.group() + ". Dùng được {stt} {path} {method} {endpoint} {url} {api}";
            }
        }
        ApiGroup g = ui.api == null ? null : ui.api.currentGroup();
        String line = g != null ? engine.copyLabel(g, false)
                : CopyFormat.line(f, "12", "Giỏ hàng > Thanh toán", "POST", "https://shop.example/api/orders", "API 18", "POST /api/orders");
        return "Chép ra: " + Text.cut(line, 120) + ". Dùng được {stt} {path} {method} {endpoint} {url} {api}";
    }

    // ------------------------------------------------------------------ the server
    private void server() {
        Part p = Part.SERVER;
        act(p, "tracking", "Server theo dõi", "Thiết lập server...", () -> {
            TrackingService t = ui.tracking;
            return t == null || !t.ready() ? "Chưa thiết lập" : "Đang theo dõi round " + t.config().round() + (t.tokens.present() ? "" : ", chưa có token");
        }, () -> TrackingDialog.open(ui, ui.tracking)).find("round token proxy tracking dia chi");
        act(p, "auto_push", "Tự đẩy lên server", "Thiết lập tự đẩy...", () -> {
            AutoPushService a = ui.autoPush;
            if (a == null || !a.settings().enabled()) {
                return "Đang tắt";
            }
            List<String> no = a.missing();
            return no.isEmpty() ? "Đang bật" + (a.pending().isEmpty() ? "" : ", " + a.pending().size() + " request chờ bạn quyết định") : "Đang bật nhưng còn thiếu " + String.join(", ", no);
        }, () -> AutoPushDialog.open(ui)).find("elastic logger mật khẩu");
        act(p, "names", "Kiểu tên trên server", "Sửa kiểu tên...", () -> {
            TrackingService t = ui.tracking;
            String id = t == null ? "" : t.defaultNameStyle();
            return t == null ? "" : "Đang dùng: " + t.nameStyles().stream().filter(s -> s.id().equals(id)).map(NameStyle::label).findFirst().orElse(id);
        }, () -> ServerEditor.manageStyles(ui)).find("đặt tên name style");
    }

    // ------------------------------------------------------------------ how it looks
    private void look() {
        Part p = Part.LOOK;
        of(p, "tree_spacing");
        of(p, "tree_color_style");
        of(p, "tree_branch_color").seldom();
        of(p, "tree_cluster_level").seldom();
        of(p, "tree_work_mode");
        of(p, "tree_chains");
        of(p, "tree_api_row").seldom();
        of(p, "tree_accordion").seldom();
        mine(Setting.flip(p, "look:start_closed", "Mở JCrawl thì thu hết cây", "Tắt thì cây mở như lần trước", "cây thu gọn đóng"),
                () -> UiPrefs.treeStartCollapsed(ui.uiPrefs), v -> UiPrefs.setTreeStartCollapsed(ui.uiPrefs, v), false).seldom();
        add(Setting.head(p, "Chữ và nút"));
        mine(Setting.pick(p, "look:scale", "Cỡ chữ", "Của riêng JCrawl, không đổi chữ của Burp", "zoom to nhỏ font",
                java.util.Arrays.stream(UiPrefs.FONT_SCALE_CHOICES).mapToObj(n -> new Choice(String.valueOf(n), n + "%", "")).toList()),
                () -> String.valueOf(UiPrefs.fontScalePercent(ui.uiPrefs)), v -> UiPrefs.setFontScalePercent(ui.uiPrefs, Integer.parseInt(v)), "100");
        mine(Setting.pick(p, "look:buttons", "Nút hiện thế nào", "", "kiểu nút icon chữ hiển thị", List.of(
                new Choice(UiDisplayMode.ICON_AND_TEXT.id, "Icon và chữ", "Nên dùng: đọc được ngay nút làm gì"),
                new Choice(UiDisplayMode.ICON_ONLY.id, "Chỉ icon", "Rê chuột vào nút để xem tên"),
                new Choice(UiDisplayMode.TEXT_ONLY.id, "Chỉ chữ", "Nút không có icon"))),
                () -> UiPrefs.displayMode(ui.uiPrefs).id, v -> UiPrefs.setDisplayMode(ui.uiPrefs, UiDisplayMode.fromId(v)), UiDisplayMode.ICON_AND_TEXT.id);
        mine(Setting.flip(p, "look:rail", "Menu trái chỉ còn icon", "Thêm chỗ cho bảng. Phím tắt Ctrl+Alt+M", "thu gọn mở rộng rail"),
                () -> ui.shell != null && ui.shell.railCollapsed(), v -> ui.shell.setRailCollapsed(v), false);
        mine(Setting.pick(p, "look:font", "Font của giao diện", "", "phông chữ", List.of(
                new Choice(FontManager.UiFontChoice.BE_VIETNAM_PRO.id, "Be Vietnam Pro", "Có sẵn trong JCrawl, dấu tiếng Việt rõ"),
                new Choice(FontManager.UiFontChoice.IBM_PLEX_SANS.id, "IBM Plex Sans", "Có sẵn trong JCrawl, gọn hơn"),
                new Choice(FontManager.UiFontChoice.SYSTEM.id, "Theo Burp", "Font Burp đang dùng"))),
                () -> UiPrefs.uiFontChoice(ui.uiPrefs).id, v -> UiPrefs.setUiFontChoice(ui.uiPrefs, FontManager.UiFontChoice.fromId(v)), FontManager.UiFontChoice.BE_VIETNAM_PRO.id).seldom();
        mine(Setting.pick(p, "look:mono", "Font của request và đường dẫn", "", "phông chữ mono url json", List.of(
                new Choice(FontManager.MonoFontChoice.JETBRAINS_MONO.id, "JetBrains Mono", "Có sẵn trong JCrawl, dễ phân biệt 0 và O"),
                new Choice(FontManager.MonoFontChoice.SYSTEM.id, "Theo máy", ""))),
                () -> UiPrefs.monoFontChoice(ui.uiPrefs).id, v -> UiPrefs.setMonoFontChoice(ui.uiPrefs, FontManager.MonoFontChoice.fromId(v)), FontManager.MonoFontChoice.JETBRAINS_MONO.id).seldom();
        mine(Setting.flip(p, "look:motion", "Hiệu ứng chuyển động", "Thông báo trượt vào, khung mở ra từ từ", "animation toast"),
                () -> UiPrefs.animationsEnabled(ui.uiPrefs), v -> UiPrefs.setAnimationsEnabled(ui.uiPrefs, v), true).seldom();
        add(Setting.info(p, "look:dark", "Sáng hay tối", () -> Diagnostics.isDark() ? "Tối" : "Sáng",
                () -> "Theo Burp. Đổi trong Burp ở Settings, mục User interface, Appearance")).find("dark light theme màu nền chủ đề");
        act(p, "web", "Bản web (beta)", "Mở bản web", () -> ui.web != null && ui.web.port() > 0 ? "Đang chạy, chỉ mở được trên máy này" : "Xem JCrawl trong trình duyệt, chỉ mở được trên máy này", ui::openWeb)
                .find("trình duyệt browser wcrawl");
    }

    // ------------------------------------------------------------------ the workspace
    private void workspace() {
        Part p = Part.WORKSPACE;
        act(p, "place", "Thư mục của workspace", "Mở thư mục", () -> engine.workspaceName() + ", ở " + engine.workspaceLocation(), page::openFolder).find("đường dẫn lưu ở đâu");
        act(p, "saves", "Bản lưu", "Xem các bản lưu...", () -> "JCrawl tự giữ các bản cũ để quay lại khi cần", () -> SavesDialog.open(ui)).find("sao lưu khôi phục backup");
        act(p, "carry", "Mang sang máy khác", "Xuất workspace ra file...", () -> "Một file .jcrawl, có thể đặt mật khẩu", () -> CarryDialogs.export(ui)).find("hai máy chép clone");
        act(p, "shared", "Cài đặt chung của dự án", "So cài đặt với dự án...", () -> "Vai trò, bộ lọc, luật chặn của dự án và của máy này", () -> CarryDialogs.settingsAgain(ui)).find("nhóm máy khác");
        act(p, "types", "Loại nhánh và icon", "Sửa loại nhánh...", () -> "Trang, tab, nút, hộp thoại: tên, icon và màu của từng loại", ui::openNodeTypeManager).find("node type");
    }

    /** The search leads to the pages below as well. */
    private void support() {
        act(Part.CHECK, "to:check", "Tự kiểm tra", "Mở", () -> "Xem JCrawl đang chạy đúng trong Burp chưa, chỗ nào cần sửa", () -> page.open(Part.CHECK)).find("chẩn đoán self check logger scope").sought();
        act(Part.LOG, "to:log", "Nhật ký", "Mở", () -> "Mọi thao tác, lần gửi, lỗi. Token và cookie đã che", () -> page.open(Part.LOG)).find("hoạt động log lịch sử lỗi").sought();
        act(Part.REPORT, "to:report", "Báo lỗi", "Mở", () -> "Viết mô tả, chép báo cáo và thông tin máy để gửi", () -> page.open(Part.REPORT)).find("chẩn đoán phiên bản version report bug").sought();
    }
}
