package themythofcrawl.ui;

import java.util.List;

import themythofcrawl.app.Engine;
import themythofcrawl.app.GateRules;
import themythofcrawl.core.GateScope;
import themythofcrawl.core.ProxyGate;
import themythofcrawl.core.Text;
import themythofcrawl.model.ActionPolicy;
import themythofcrawl.model.ActionPolicy.ProxyEffect;
import themythofcrawl.ui.theme.Theme;

/** V_16.22: what is held at the Proxy, in the same words wherever it is said. */
final class GateWords {
    private GateWords() {
    }

    /** For a {@link themythofcrawl.ui.kit.Sentence}: plain, bold, plain... */
    static String[] now(Engine e) {
        ProxyGate.Settings s = e.proxyGate();
        List<ActionPolicy> own = GateList.rules(e).stream().filter(ActionPolicy::enabled).toList();
        if (!e.gate().on()) {
            return new String[] {"", "Chặn đang tắt", ", mọi request đi thẳng tới site."};
        }
        if (!s.on()) {
            return new String[] {"Đang chặn theo ", own.stream().filter(ActionPolicy::stops).count() + " luật riêng", ", thiết lập chung đang tắt."};
        }
        return new String[] {"Đang chặn ", methods(s), " " + to(s), where(s), GateScope.of(e.config()).active() ? " (đã thu hẹp)" : "", "", ", " + does(s.effect())
                + (own.isEmpty() ? "." : ", thêm " + own.size() + " luật riêng.")};
    }

    private static String methods(ProxyGate.Settings s) {
        List<String> l = ProxyGate.ordered(s.methods());
        return l.isEmpty() || l.containsAll(ActionPolicy.ALL_METHODS) ? "mọi method" : String.join(", ", l);
    }

    private static String to(ProxyGate.Settings s) {
        return s.scope() == ProxyGate.Scope.BRANCH ? "khi đang crawl ở " : "tới ";
    }

    private static String where(ProxyGate.Settings s) {
        return switch (s.scope()) {
            case ALL_HOSTS -> "mọi host";
            case HOST -> Text.blank(s.host()) ? "(chưa chọn host)" : s.host();
            case HOST_PATH -> (Text.blank(s.host()) ? "(chưa chọn host)" : s.host()) + s.path();
            case BRANCH -> Text.blank(s.branch()) ? "(chưa chọn nhánh)" : s.branch();
        };
    }

    static String does(ProxyGate.Effect e) {
        return switch (e) {
            case ASK -> "hỏi bạn trước khi gửi";
            case FAKE_200 -> "giữ lại và trả 200 giả";
            case DROP -> "cắt kết nối";
        };
    }

    /** What a rule does, for a table. */
    static String label(ProxyEffect e) {
        return e.label;
    }

    /** What becomes of a request, for a {@link themythofcrawl.ui.kit.Sentence}. */
    static String[] look(Engine e, GateRules.Look l) {
        String past = l.passedBy() == null ? "" : " Thiết lập chung bỏ qua request này: " + l.passedBy() + ".";
        if (!e.gate().on()) {
            return new String[] {"Sẽ ", "đi thẳng tới site", " vì Chặn đang tắt."};
        }
        if (l.rule() == null) {
            return new String[] {"Sẽ ", "đi thẳng tới site", (past.isEmpty() ? ", không luật nào khớp." : ".") + past};
        }
        int no = GateList.number(e, l.rule().id());
        String by = ProxyGate.ID.equals(l.rule().id()) ? "thiết lập chung" : "luật " + (no > 0 ? no : "\"" + l.rule().name() + "\"");
        return l.file() ? new String[] {"Sẽ ", "đi thẳng tới site", " vì là file tĩnh, dù khớp ", by, "." + past}
                : new String[] {"Sẽ ", will(l.effect()), " vì khớp ", by, "." + past};
    }

    private static String will(ProxyEffect e) {
        return switch (e) {
            case INTERCEPT_WAIT -> "đứng lại hỏi bạn trước";
            case HOLD_SPOOF -> "bị giữ lại, trình duyệt nhận 200 giả";
            case BLOCK_DROP -> "bị cắt kết nối";
            case ALLOW_EXPLICIT, PASS_NONE -> "đi thẳng tới site";
        };
    }

    static Theme.Token tone(Theme t, ProxyEffect e) {
        return switch (e) {
            case INTERCEPT_WAIT -> t.warning;
            case HOLD_SPOOF -> t.info;
            case BLOCK_DROP -> t.danger;
            case ALLOW_EXPLICIT -> t.success;
            case PASS_NONE -> t.neutral;
        };
    }

    static ActionPolicy main(Engine e) {
        return e.actionPolicyLedger().findById(ProxyGate.ID);
    }
}
