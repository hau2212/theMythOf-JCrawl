package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import themythofcrawl.app.Engine;
import themythofcrawl.app.GateRules;
import themythofcrawl.core.Config;
import themythofcrawl.core.ConfigWords.Choice;
import themythofcrawl.core.CopyFormat;
import themythofcrawl.core.GateScope;
import themythofcrawl.core.ProxyGate;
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

    /** Something the rules of the gate say. */
    private <T> Setting rule(Setting s, Supplier<T> get, Function<T, GateRules.Change> set) {
        @SuppressWarnings("unchecked")
        Function<Object, Runnable> how = v -> back(ui, set.apply((T) v));
        return add(s).kept(get::get, how);
    }

    /** Takes a change of the rules back; null when it changed nothing. */
    static Runnable back(MainPanel ui, GateRules.Change c) {
        return c.none() ? null : () -> {
            if (!c.back()) {
                ui.flash("Luật nào đã đổi lại ở nơi khác thì giữ nguyên");
            }
        };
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
        var way = themythofcrawl.core.ConfigWords.of(ResendList.Ways.KEY);
        add(Setting.head(p, "Gửi lại API thao tác"));
        add(Setting.own(p, way.key(), way.name(), way.hint() + " " + way.old(), () -> new ResendList.Ways(page)))
                .kept(() -> page.value(way.key()), null, USUAL.get(way.key())).says(way::hint).choices = way.choices();
        of(p, "harvest_ids");
        act(p, "ids", "Kho ID", "Mở Kho ID...", this::ids, () -> IdsForm.open(ui, null)).find("live id pool thêm nhập xuất csv đã dùng đã xóa");
        add(Setting.own(p, ResendList.KEY, "Cách gửi lại riêng", "từng api nhánh cách gửi lại khác api tạo producer tạo trước", () -> new ResendList(ui, page)).whole());
        add(Setting.head(p, "Tên tab trong Repeater"));
        of(p, "number_roles_in_tab");
        of(p, "include_feature_in_tab");
        of(p, "short_path_len");
    }

    private String ids() {
        var n = engine.actionEngine().pool().count();
        return n.ids() + n.gone() == 0 ? "Chưa có ID nào" : HistoryPane.number(n.ids()) + " ID thuộc " + n.kinds() + " loại" + (n.gone() == 0 ? "" : ", " + HistoryPane.number(n.gone()) + " ID đã dùng");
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
        var g = engine.gate();
        rule(Setting.own(p, GateLines.ON, "Chặn", "cổng chặn proxy bật tắt mở hàng chờ duyệt đang chặn gì", () -> new GateLines.Strip(ui, page)).whole(), g::on, g::turn);
        rule(Setting.flip(p, "gate_main", "Dùng thiết lập chung", "Tắt thì chỉ còn các luật riêng ở dưới được dùng", "thiết lập chặn chung"), g::mainOn, g::mainOn)
                .only(() -> !g.mainAlone(), "Chỉ tắt được khi có luật riêng").seldom(() -> !g.mainOn());
        rule(Setting.own(p, GateLines.WHERE, "Request nào", "chặn host đường dẫn path nhánh phạm vi", () -> new GateLines.Wheres(ui, page)), () -> GateLines.Where.of(engine.proxyGate()),
                w -> engine.setProxyGate(GateLines.with(engine.proxyGate(), w))).says(this::narrowed);
        listed(p, "gate_exclude").like("/health, *.css, cdn.shop.vn").says(() -> g.passedBy().isEmpty() ? null : "Vừa bỏ qua " + Text.cut(g.passedBy(), 160));
        of(p, "gate_burp_scope");
        of(p, "gate_excel_only").only(() -> engine.targets() != null || now().gateExcelOnly, "Cần nạp file chuẩn trước");
        listed(p, "gate_hosts").seldom(() -> !now().gateHosts.isBlank());
        add(Setting.act(p, "gate_hosts_add", "Chỉ chặn các host đã bắt", "Thêm các host đã bắt", () -> {
            int n = missing().size();
            return n == 0 ? "Mọi host đã bắt đều có ở dòng trên" : HistoryPane.number(n) + " host đã bắt chưa có ở dòng trên";
        }, () -> page.keep(page.setting("gate_hosts"), String.join(", ", Stream.concat(GateScope.lines(now().gateHosts).stream(), missing().stream()).toList()))))
                .only(() -> !missing().isEmpty(), "Chưa có host nào để thêm").seldom(() -> !now().gateHosts.isBlank());
        listed(p, "gate_paths").seldom(() -> !now().gatePaths.isBlank());
        rule(Setting.own(p, GateLines.METHODS, "Method", "chặn GET POST PUT PATCH DELETE HEAD OPTIONS", () -> new GateLines.Methods(ui, page)),
                () -> GateLines.Methods.value(engine.proxyGate().methods()), v -> {
                    var s = engine.proxyGate();
                    return engine.setProxyGate(new ProxyGate.Settings(s.on(), s.scope(), s.host(), s.path(), s.branch(), Set.of(v.split(", ")), s.effect()));
                }).says(() -> engine.proxyGate().methods().isEmpty() || engine.proxyGate().methods().contains("GET")
                        ? "GET cũng bị giữ, trang mới có thể không tải được" : "Nên để GET không bị giữ, trang mới tải được");
        rule(Setting.own(p, GateLines.EFFECT, "Khi chặn thì", "hỏi trước giữ lại 200 giả cắt kết nối chặn hẳn", () -> new GateLines.Effects(ui, page)), () -> engine.proxyGate().effect(), e -> {
            var s = engine.proxyGate();
            return engine.setProxyGate(new ProxyGate.Settings(s.on(), s.scope(), s.host(), s.path(), s.branch(), s.methods(), e));
        });
        add(Setting.own(p, GateList.KEY, "Luật riêng", "luật cho nhánh api đường dẫn thêm luật thứ tự mẫu nhập xuất", () -> new GateList(ui, page)).whole());
        add(Setting.own(p, GateLines.TRY, "Thử một request", "thử luật kiểm tra mô phỏng", () -> new GateLines.Trial(ui, page)));
        act(p, "gate_log", "Nhật ký chặn", "Mở nhật ký chặn...", () -> {
            int n = engine.actionGateAuditLog().size();
            return n == 0 ? "Chưa có request nào từ lúc mở Burp" : HistoryPane.number(n) + " request từ lúc mở Burp";
        }, () -> GateLogForm.open(ui)).find("lịch sử chặn đi thẳng");
        add(Setting.head(p, "Khi hỏi bạn trước"));
        mine(Setting.flip(p, "queue_auto", "Tự mở hàng chờ", "Có request đứng lại thì cửa sổ Hàng chờ tự hiện", "tự bật cửa sổ hàng chờ"), ui.queue::auto, ui.queue::auto, false);
        of(p, "held_wait_minutes");
        of(p, "held_push_direct");
        of(p, "held_forward_via_proxy").seldom();
    }

    /** A list kept in {@link Config}, one entry after the other in one field. */
    private Setting listed(Part p, String key) {
        return add(Setting.of(p, key)).kept(() -> String.join(", ", GateScope.lines(String.valueOf(page.value(key)))), null, "").wide();
    }

    /** Hosts of captured APIs the gate is not limited to yet. */
    private List<String> missing() {
        List<String> had = GateScope.lines(now().gateHosts);
        return engine.groups().stream().map(ApiGroup::host).distinct().sorted().filter(h -> had.stream().noneMatch(h::equalsIgnoreCase)).toList();
    }

    /** What else a request must be, when one of the lines below says so. */
    private String narrowed() {
        Config c = now();
        List<String> l = new ArrayList<>();
        if (c.gateBurpScope) {
            l.add(c.gateHosts.isBlank() ? "trong Scope của Burp" : "trong Scope của Burp hoặc host đã ghi");
        } else if (!c.gateHosts.isBlank()) {
            l.add("host đã ghi");
        }
        if (!c.gatePaths.isBlank()) {
            l.add("đường dẫn đã ghi");
        }
        if (c.gateExcelOnly) {
            l.add("API có trong file chuẩn");
        }
        return l.isEmpty() ? null : "Và chỉ khi là " + String.join(", ", l);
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
        of(p, "tree_icons");
        of(p, "tree_color_style");
        of(p, "tree_branch_color").seldom();
        of(p, "tree_cluster_level").seldom();
        of(p, "tree_work_mode");
        of(p, "tree_statics");
        of(p, "tree_chips");
        of(p, "tree_follow");
        of(p, "tree_chains").seldom();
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
