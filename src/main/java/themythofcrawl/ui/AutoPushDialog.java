package themythofcrawl.ui;

import java.util.Arrays;
import java.util.List;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

import themythofcrawl.server.AutoPush;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.ui.kit.ThemedCombo;

/** V_14.10 settings of "Tự đẩy lên server": the switch, the rules, the Elastic connection (as in Logger++). */
final class AutoPushDialog {
    private AutoPushDialog() {
    }

    static void open(MainPanel ui) {
        AutoPushService svc = ui.autoPush;
        AutoPush.Settings s = svc.settings();
        ElasticPush.Config e = svc.elastic();

        JCheckBox enabled = new JCheckBox("Tự đẩy lên server", s.enabled());
        JCheckBox scope = new JCheckBox("Chỉ host trong Burp Scope", s.burpScopeOnly());
        JTextArea hosts = area(s.hosts());
        JTextArea excludes = area(s.excludes());
        JTextArea paths = area(s.paths());
        JCheckBox excel = new JCheckBox("Chỉ API có trong file chuẩn", s.excelOnly());
        JComboBox<String> notInExcel = choices(s.notInExcel());
        JComboBox<String> status = new ThemedCombo<>();
        for (AutoPush.StatusRule r : AutoPush.StatusRule.values()) {
            status.addItem(r.label);
        }
        status.setSelectedIndex(s.status().ordinal());
        JTextField methods = new JTextField(String.join(", ", s.methods()), 30);
        JCheckBox skipStatic = new JCheckBox("Bỏ file tĩnh, OPTIONS, HEAD", s.skipStatic());
        JComboBox<String> dup = choices(s.duplicate());
        JTextArea always = area(List.copyOf(svc.always(true)));
        JTextArea never = area(List.copyOf(svc.always(false)));
        JCheckBox capturing = new JCheckBox("Chỉ khi JCrawl đang Bắt", s.onlyWhenCapturing());

        JComboBox<String> proto = new ThemedCombo<>(new String[] {"https", "http"});
        proto.setSelectedItem(e.protocol());
        JTextField host = new JTextField(e.host(), 28);
        JSpinner port = new JSpinner(new SpinnerNumberModel(e.port(), 1, 65535, 1));
        JComboBox<String> auth = new ThemedCombo<>(new String[] {"BASIC", "APIKEY"});
        auth.setSelectedItem(e.auth());
        JTextField user = new JTextField(e.username(), 18);
        JTextField keyId = new JTextField(e.apiKeyId(), 18);
        JPasswordField pass = new JPasswordField(24);
        JCheckBox sessionOnly = new JCheckBox("Chỉ giữ mật khẩu đến khi tắt Burp", svc.secret.sessionOnly());
        JTextField proxy = new JTextField(e.proxy().isEmpty() ? ui.tracking.config().proxy() : e.proxy(), 20);

        TrackingDialog.Form f = new TrackingDialog.Form();
        f.section("Công tắc");
        f.row("", enabled, "Request bạn bấm trên trình duyệt mà khớp điều kiện dưới đây thì JCrawl ghi luôn lên round " + ui.tracking.config().round()
                + ", đúng bản vừa xảy ra. Không gửi lại tới trang web, không đổi request.");
        f.section("Điều kiện");
        f.row("", scope, null);
        f.row("Chỉ host", new JScrollPane(hosts), "Mỗi dòng một host, ví dụ *.shop.example hoặc api.shop.example:8443. Để trống là mọi host.");
        f.row("Path", new JScrollPane(paths), "Mỗi dòng một mẫu: /api/* là một cấp, /admin/** là mọi cấp. Để trống là mọi path.");
        f.row("Trừ", new JScrollPane(excludes), "Host hoặc path không bao giờ đẩy.");
        f.row("", excel, null);
        f.row("API ngoài file chuẩn", notInExcel, "Dùng khi đã chọn Chỉ API có trong file chuẩn.");
        f.row("Mã trả về", status, null);
        f.row("Method", methods, "Ví dụ POST, PUT, DELETE. Để trống là mọi method.");
        f.row("", skipStatic, null);
        f.row("API trùng", dup, "Trùng là server đã có API này, JCrawl đã đẩy, hoặc cùng một dòng của file chuẩn. Chọn Hỏi tôi thì request vẫn đi bình thường, "
                + "còn dòng đó chờ bạn ở trang Dự án > Đẩy lên server. Bản y hệt đã đẩy thì không đẩy lại.");
        f.row("", capturing, null);
        f.row("Luôn đẩy", new JScrollPane(always), "Các API bạn đã chọn Luôn đẩy, mỗi dòng một API, ví dụ GET api.shop.example:443/api/cart. Xóa dòng là hỏi lại.");
        f.row("Không bao giờ đẩy", new JScrollPane(never), "Các API bạn đã chọn Không bao giờ đẩy. Xóa dòng là xét lại như API khác.");
        f.section("Kết nối Elastic, giống ô Elastic Exporter của Logger++");
        f.row("Giao thức", proto, null);
        f.row("Địa chỉ", host, "Ví dụ elastic.example.com.");
        f.row("Cổng", port, null);
        f.row("Đăng nhập", auth, null);
        f.row("Tên đăng nhập", user, "Dùng khi đăng nhập kiểu Basic, ví dụ an01.");
        f.row("Mã API key", keyId, "Dùng khi đăng nhập bằng API key.");
        f.row("Mật khẩu hoặc API key", pass, svc.secret.present() ? "Đang có, để trống là giữ nguyên." : "Chưa có.");
        f.row("", sessionOnly, null);
        f.row("Proxy", proxy, "Proxy của công ty, ví dụ 10.0.0.10:8080. Để trống là đi thẳng.");
        f.row("Index", new javax.swing.JLabel(svc.index().isEmpty() ? "Chưa có round" : svc.index()), "Là số round, đổi ở Server theo dõi.");
        f.end();

        Runnable save = () -> {
            List<String> ms = Arrays.stream(methods.getText().split("[,\\s]+")).filter(x -> !x.isBlank()).toList();
            svc.setSettings(new AutoPush.Settings(enabled.isSelected(), scope.isSelected(), lines(hosts), lines(excludes), lines(paths),
                    excel.isSelected(), AutoPush.Choice.values()[notInExcel.getSelectedIndex()],
                    AutoPush.StatusRule.values()[status.getSelectedIndex()], ms, skipStatic.isSelected(),
                    AutoPush.Choice.values()[dup.getSelectedIndex()], capturing.isSelected()));
            svc.setAlways(true, lines(always));
            svc.setAlways(false, lines(never));
            svc.setElastic(new ElasticPush.Config((String) proto.getSelectedItem(), host.getText(), (Integer) port.getValue(),
                    (String) auth.getSelectedItem(), user.getText(), keyId.getText(), proxy.getText()));
            String p = new String(pass.getPassword());
            if (!p.isBlank() || sessionOnly.isSelected() != svc.secret.sessionOnly()) {
                svc.setSecret(p.isBlank() ? svc.secret.get() : p, sessionOnly.isSelected());
            }
            pass.setText("");
        };
        DialogFrame d = new DialogFrame(ui, "Tự đẩy lên server", "Ghi request vừa xảy ra lên server theo dõi, không gửi lại tới trang web.", 780);
        d.add(f.panel, 0);
        d.left(Ui.button("Kiểm tra kết nối", Icons::refresh, "Lưu rồi thử nối, chỉ đọc, không ghi gì", () -> {
            save.run();
            d.work("Đang kiểm tra...", svc::check, x -> d.say(x, null));
        }));
        d.right(d.closeButton("Hủy"), Ui.solidPrimary("Lưu", t -> Icons.check(t.accent.onSolid()), () -> {
            save.run();
            ui.flash(svc.statusLine());
            d.close();
        }));
        d.show();
    }

    private static JComboBox<String> choices(AutoPush.Choice sel) {
        JComboBox<String> b = new ThemedCombo<>();
        for (AutoPush.Choice c : AutoPush.Choice.values()) {
            b.addItem(c.label);
        }
        b.setSelectedIndex(sel.ordinal());
        return b;
    }

    private static JTextArea area(List<String> v) {
        JTextArea a = new JTextArea(String.join("\n", v), 3, 40);
        a.setLineWrap(false);
        return a;
    }

    private static List<String> lines(JTextArea a) {
        return Arrays.stream(a.getText().split("\n")).map(String::trim).filter(x -> !x.isEmpty()).toList();
    }
}
