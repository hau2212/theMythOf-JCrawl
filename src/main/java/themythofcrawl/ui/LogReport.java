package themythofcrawl.ui;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.LogSort;
import themythofcrawl.core.SelfCheck;
import themythofcrawl.core.Text;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;

/**
 * V_8.2, V_10.4, V_16.21: one Markdown text with what is needed to understand a problem: the machine, how things stand, what the user reported,
 * recent errors with stack traces, what was slow, and every step in order. Tokens, cookies and passwords are masked; no request or response is in it.
 */
final class LogReport {
    private LogReport() {
    }

    /** {@code checks}: what Tự kiểm tra found the last time, may be empty. */
    static String build(Engine engine, List<SelfCheck.Item> checks, int maxEvents) {
        StringBuilder sb = new StringBuilder();
        sb.append("# theMythOf-JCrawl - báo cáo\n\n");
        sb.append("> Cách đọc: extension Burp bắt API qua Proxy, gửi lại API bằng nhiều vai trò để tìm lỗi phân quyền, và đẩy API 2xx lên server theo dõi.\n"
                + "> Đọc 'Bạn đã báo', 'Lỗi gần đây', 'Chậm và đứng' rồi tới 'Dòng thời gian' (cũ trước, mới sau) để biết đã bấm gì và app trả lời ra sao.\n"
                + "> Token, cookie, mật khẩu đã được che. Không có nội dung request và response.\n\n");
        sb.append("## Máy và phiên bản\n\n");
        for (String l : Diagnostics.fullReport(engine.workspaceName(), null).split("\n")) {
            sb.append("- ").append(l).append('\n');
        }
        sb.append("- Màn hình: ").append(Diagnostics.screenZoom()).append('\n');
        sb.append("- Lúc làm báo cáo: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append("\n\n");
        now(sb, engine);
        if (!checks.isEmpty()) {
            sb.append("## Tự kiểm tra\n\n").append(SelfCheck.report(checks)).append('\n');
        }

        List<ActivityLog.Event> all = ActivityLog.recent(ActivityLog.ALL);
        List<ActivityLog.Event> reports = new ArrayList<>(), slow = new ArrayList<>();
        int[] n = new int[LogSort.values().length];
        for (ActivityLog.Event e : all) {
            n[LogSort.of(e).ordinal()]++;
            if (e.kind() == ActivityLog.Kind.REPORT) {
                reports.add(e);
            } else if (e.kind() == ActivityLog.Kind.SLOW || e.kind() == ActivityLog.Kind.STALL) {
                slow.add(e);
            }
        }
        sb.append("## Bạn đã báo (").append(reports.size()).append(")\n\n");
        if (reports.isEmpty()) {
            sb.append("(chưa báo gì)\n\n");
        }
        for (ActivityLog.Event e : reports) {
            sb.append("### ").append(e.time()).append(' ').append(e.text()).append("\n\n```\n").append(e.detail()).append("\n```\n\n");
        }
        List<ActivityLog.Event> errs = ActivityLog.errors(15);
        sb.append("## Lỗi gần đây (").append(errs.size()).append(")\n\n");
        if (errs.isEmpty()) {
            sb.append("(không có)\n\n");
        }
        for (ActivityLog.Event e : errs) {
            sb.append("### ").append(e.time()).append(' ').append(e.text()).append("\n\n");
            if (!e.detail().isEmpty()) {
                sb.append("```\n").append(e.detail()).append("\n```\n\n");
            }
        }
        sb.append("## Chậm và đứng (").append(slow.size()).append(")\n\n");
        for (ActivityLog.Event e : slow.subList(Math.max(0, slow.size() - 30), slow.size())) {
            sb.append("- ").append(e.time()).append(' ').append(e.text()).append('\n');
        }
        sb.append("\n## Số dòng theo loại\n\n");
        for (LogSort s : LogSort.values()) {
            sb.append("- ").append(s.label).append(": ").append(n[s.ordinal()]).append('\n');
        }
        sb.append("\n## Tính năng dùng nhiều\n\n");
        List<Map.Entry<String, long[]>> use = new ArrayList<>(ActivityLog.usage().entrySet());
        use.sort((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0]));
        for (Map.Entry<String, long[]> u : use.subList(0, Math.min(25, use.size()))) {
            long[] v = u.getValue();
            sb.append("- ").append(u.getKey()).append(": ").append(v[0]).append(" lần, trung bình ").append(v[0] == 0 ? 0 : v[1] / v[0])
                    .append(" ms, lâu nhất ").append(v[2]).append(" ms\n");
        }
        sb.append("\n## Thói quen (các bước hay làm liền nhau)\n\n");
        for (Map.Entry<String, Integer> h : ActivityLog.habits(15)) {
            sb.append("- ").append(h.getValue()).append(" lần: ").append(h.getKey()).append('\n');
        }

        List<ActivityLog.Event> ev = all.subList(Math.max(0, all.size() - maxEvents), all.size());
        sb.append("\n## Dòng thời gian (").append(ev.size()).append(" dòng gần nhất, cũ trước, mới sau)\n\n```\n");
        for (ActivityLog.Event e : ev) {
            sb.append(line(e)).append('\n');
        }
        sb.append("```\n");
        return ActivityLog.redact(sb.toString());
    }

    /** One step as one line: when, what kind, what. */
    static String line(ActivityLog.Event e) {
        return e.time() + "  " + String.format("%-10s", LogSort.of(e).label) + " " + e.text().replace('\n', ' ') + (e.ms() > 0 ? " [" + e.ms() + " ms]" : "");
    }

    private static void now(StringBuilder sb, Engine engine) {
        sb.append("## Đang thế nào\n\n");
        Engine.Stats st = engine.stats();
        var cfg = engine.config();
        sb.append("- API: ").append(st.apis()).append(", nhánh: ").append(st.branches()).append(", chờ xử lý: ").append(st.pending())
                .append(", đang gửi hoặc chờ gửi: ").append(engine.activeSends()).append('\n');
        sb.append("- Bắt: ").append(cfg.captureEnabled ? "bật" : "tắt").append(", bắt xong ").append(cfg.autoSend ? "gửi luôn" : "chưa gửi")
                .append(", đã bỏ qua ").append(engine.skippedCount()).append(" request\n");
        sb.append("- Chế độ thao tác: ").append(cfg.actionMode.label).append(", gửi lại khi có 200: ").append(cfg.lock2xxStrategy.label).append('\n');
        try {
            sb.append("- Chặn: ").append(engine.proxyGate().sentence()).append('\n');
        } catch (RuntimeException e) {
            sb.append("- Chặn: không đọc được, ").append(e.getMessage()).append('\n');
        }
        sb.append("- Luật chặn đang bật: ").append(engine.actionEngine().policyLedger().activeCount()).append('/')
                .append(engine.actionEngine().policyLedger().size()).append('\n');
        sb.append("- Lỗi đã đánh dấu: ").append(engine.bugRows().size()).append('\n');
        sb.append("- Gửi: ").append(cfg.sendProfile.label).append(", nghỉ ").append(cfg.sendDelayMs).append(" ms, cùng lúc mỗi host ")
                .append(cfg.hostConcurrency).append('\n');
        List<Role> roles = engine.roles().all();
        sb.append("- Vai trò: ").append(roles.size()).append('\n');
        for (Role r : roles) {
            sb.append("  - ").append(r.name()).append(" (").append(r.tier()).append("), ").append(r.enabled() ? "bật" : "tắt")
                    .append(", đăng nhập bằng ").append(login(r)).append('\n');
        }
        sb.append('\n');
    }

    /** What a role logs in with; never the values. */
    static String login(Role r) {
        if (r.rules().isEmpty()) {
            return "chính tài khoản crawl";
        }
        StringBuilder sb = new StringBuilder();
        for (HeaderRule h : r.rules()) {
            String k = Text.nz(h.name());
            String part = switch (h.mode() == null ? RuleMode.REPLACE : h.mode()) {
                case COOKIE_SET -> "cookie " + k;
                case COOKIE_REMOVE -> "bỏ cookie " + k;
                case REMOVE -> "bỏ " + k;
                default -> k.equalsIgnoreCase("authorization") ? "token" : k;
            };
            sb.append(sb.length() == 0 ? "" : ", ").append(part);
        }
        return sb.toString();
    }
}
