package themythofcrawl.ui;

import java.util.List;

import themythofcrawl.app.Engine;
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
        long rules = e.actionPolicyLedger().all().stream().filter(p -> p.stops() && !ProxyGate.ID.equals(p.id())).count();
        if (!e.gate().on()) {
            return new String[] {"", "Chặn đang tắt", ", mọi request đi thẳng tới site."};
        }
        if (!s.on()) {
            return new String[] {"Đang chặn theo ", rules + " luật riêng", ", thiết lập chung đang tắt."};
        }
        return new String[] {"Đang chặn ", methods(s), " " + to(s), where(s), GateScope.of(e.config()).active() ? " (đã thu hẹp)" : "", "", ", " + does(s.effect())
                + (rules > 0 ? ", thêm " + rules + " luật riêng." : ".")};
    }

    private static String methods(ProxyGate.Settings s) {
        List<String> l = ProxyGate.ordered(s.methods());
        return l.isEmpty() ? "mọi method" : String.join(", ", l);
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
        return switch (e) {
            case INTERCEPT_WAIT -> "Hỏi tôi trước";
            case HOLD_SPOOF -> "Giữ lại, trả 200 giả";
            case BLOCK_DROP -> "Chặn hẳn";
            case ALLOW_EXPLICIT -> "Cho đi thẳng";
            case PASS_NONE -> "Không chặn";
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
