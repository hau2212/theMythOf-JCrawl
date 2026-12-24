package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingWorker;

import themythofcrawl.core.HttpBytes;
import themythofcrawl.core.Text;
import themythofcrawl.server.AutoPush;
import themythofcrawl.server.ElasticPush;
import themythofcrawl.ui.theme.Theme;

/** V_14.10 settings of "Tự đẩy lên server": the switch, the rules, the Elastic connection (as in Logger++). */
final class AutoPushDialog {
    private AutoPushDialog() {
    }

    static void open(MainPanel ui) {
        AutoPushService svc = ui.autoPush;
        AutoPush.Settings s = svc.settings();
        ElasticPush.Config e = svc.elastic();

        JCheckBox enabled = new JCheckBox("Bật tự đẩy lên server (request vừa xảy ra trên Proxy, không gửi lại)", s.enabled());
        JCheckBox scope = new JCheckBox("Chỉ host trong Burp Scope", s.burpScopeOnly());
        JTextArea hosts = area(s.hosts());
        JTextArea excludes = area(s.excludes());
        JTextArea paths = area(s.paths());
        JCheckBox excel = new JCheckBox("Chỉ API có trong file Excel", s.excelOnly());
        JComboBox<String> notInExcel = choices(s.notInExcel());
        JComboBox<String> status = new JComboBox<>();
        for (AutoPush.StatusRule r : AutoPush.StatusRule.values()) {
            status.addItem(r.label);
        }
        status.setSelectedIndex(s.status().ordinal());
        JTextField methods = new JTextField(String.join(", ", s.methods()), 30);
        JCheckBox skipStatic = new JCheckBox("Bỏ file tĩnh, OPTIONS, HEAD", s.skipStatic());
        JComboBox<String> dup = choices(s.duplicate());
        JCheckBox capturing = new JCheckBox("Chỉ khi JCrawl đang Bắt", s.onlyWhenCapturing());

        JComboBox<String> proto = new JComboBox<>(new String[] {"https", "http"});
        proto.setSelectedItem(e.protocol());
        JTextField host = new JTextField(e.host(), 28);
        JSpinner port = new JSpinner(new SpinnerNumberModel(e.port(), 1, 65535, 1));
        JComboBox<String> auth = new JComboBox<>(new String[] {"BASIC", "APIKEY"});
        auth.setSelectedItem(e.auth());
        JTextField user = new JTextField(e.username(), 18);
        JTextField keyId = new JTextField(e.apiKeyId(), 18);
        JPasswordField pass = new JPasswordField(24);
        JCheckBox sessionOnly = new JCheckBox("Chỉ giữ mật khẩu trong phiên này", svc.secret.sessionOnly());
        JTextField proxy = new JTextField(e.proxy().isEmpty() ? ui.tracking.config().proxy() : e.proxy(), 20);

        TrackingDialog.Form f = new TrackingDialog.Form();
        f.section("Công tắc");
        f.row("", enabled, "Mặc định tắt. Bật: request bạn bấm trên trình duyệt (đi qua Proxy) khớp điều kiện dưới đây được JCrawl ghi "
                + "thẳng lên server (Elastic của round " + ui.tracking.config().round() + "), đúng response gốc. Không gửi lại, không đổi request.");
        f.section("Điều kiện");
        f.row("", scope, null);
        f.row("Chỉ host", new JScrollPane(hosts), "Mỗi dòng 1 host: *.shop.vn, api.x.com:8443. Trống = mọi host");
        f.row("Path", new JScrollPane(paths), "Mỗi dòng 1 mẫu: /api/* (1 cấp), /admin/** (mọi cấp), /orders. Trống = mọi path");
        f.row("Trừ", new JScrollPane(excludes), "Host hoặc path không bao giờ đẩy");
        f.row("", excel, null);
        f.row("API không có trong Excel", notInExcel, "Khi bật \"Chỉ API có trong file Excel\"");
        f.row("Status được đẩy", status, null);
        f.row("Method", methods, "Ví dụ: POST, PUT, DELETE. Trống = mọi method");
        f.row("", skipStatic, null);
        f.row("API trùng", dup, "Trùng = server đã có API này / JCrawl đã đẩy / cùng dòng Excel. Hỏi tôi: request vẫn đi bình thường, "
                + "dòng vào danh sách \"Chờ đẩy\" ở tab Server để bạn bấm Đẩy / Bỏ. Bản y hệt đã đẩy thì không bao giờ đẩy lại.");
        f.row("", capturing, null);
        f.section("Kết nối Elastic (giống ô Elastic Exporter của Logger++)");
        f.row("Giao thức", proto, null);
        f.row("Địa chỉ", host, "Vd elastic.example.com");
        f.row("Port", port, null);
        f.row("Đăng nhập", auth, null);
        f.row("Username", user, "Basic: vd an01");
        f.row("API key ID", keyId, "Chỉ khi dùng API key");
        f.row("Mật khẩu / API key", pass, svc.secret.present() ? "Đang có (để trống = giữ nguyên)" : "Chưa có");
        f.row("", sessionOnly, null);
        f.row("Proxy", proxy, "Ví dụ 10.0.0.10:8080 (proxy công ty). Trống = đi thẳng");
        f.row("Index", new javax.swing.JLabel(svc.index().isEmpty() ? "(chưa có round)" : svc.index() + " (= round, đổi ở Cài đặt server)"), null);
        JTextArea result = new JTextArea(2, 60);
        result.setEditable(false);
        result.setLineWrap(true);
        result.setOpaque(false);
        f.row("", result, null);
        f.end();

        Runnable save = () -> {
            List<String> ms = Arrays.stream(methods.getText().split("[,\\s]+")).filter(x -> !x.isBlank()).toList();
            svc.setSettings(new AutoPush.Settings(enabled.isSelected(), scope.isSelected(), lines(hosts), lines(excludes), lines(paths),
                    excel.isSelected(), AutoPush.Choice.values()[notInExcel.getSelectedIndex()],
                    AutoPush.StatusRule.values()[status.getSelectedIndex()], ms, skipStatic.isSelected(),
                    AutoPush.Choice.values()[dup.getSelectedIndex()], capturing.isSelected()));
            svc.setElastic(new ElasticPush.Config((String) proto.getSelectedItem(), host.getText(), (Integer) port.getValue(),
                    (String) auth.getSelectedItem(), user.getText(), keyId.getText(), proxy.getText()));
            String p = new String(pass.getPassword());
            if (!p.isBlank() || sessionOnly.isSelected() != svc.secret.sessionOnly()) {
                svc.secret.set(p.isBlank() ? svc.secret.get() : p, sessionOnly.isSelected());
            }
            pass.setText("");
        };
        JDialog[] ref = new JDialog[1];
        JPanel body = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        JScrollPane sp = new JScrollPane(f.panel);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        body.add(sp, BorderLayout.CENTER);
        body.add(Ui.flow(FlowLayout.RIGHT,
                Ui.secondaryBtn("Kiểm tra kết nối", null, () -> {
                    save.run();
                    result.setText("Đang kiểm tra...");
                    new SwingWorker<String, Void>() {
                        @Override
                        protected String doInBackground() {
                            return svc.check();
                        }

                        @Override
                        protected void done() {
                            try {
                                result.setText(get());
                            } catch (Exception ex) {
                                result.setText("Lỗi: " + ex.getMessage());
                            }
                        }
                    }.execute();
                }),
                Ui.secondaryBtn("Hủy", null, () -> ref[0].dispose()),
                Ui.accent("Lưu", t -> Icons.check(t.accent.onSolid()), t -> t.accent, () -> {
                    save.run();
                    ui.flash(svc.statusLine());
                    ref[0].dispose();
                })), BorderLayout.SOUTH);
        ref[0] = ProjectDialogs.dialog(ui, "Tự đẩy lên server", "Ghi request vừa xảy ra lên server theo dõi, không gửi lại, không đổi request",
                body, 860, 800);
        ref[0].setVisible(true);
    }

    /**
     * "Đẩy lên server ngay": asks first, then writes these exchanges as they happened. Nothing is sent to the web site.
     * {@code had}: is in this round already; the server only adds, so those are left out unless the user wants a second copy.
     * {@code there}: hears of each one that arrived.
     */
    static void pushNow(MainPanel ui, List<LoggerExportDialog.Row> rows, Predicate<LoggerExportDialog.Row> had,
                        BiConsumer<LoggerExportDialog.Row, String> there) {
        AutoPushService svc = ui.autoPush;
        if (!svc.ready()) {
            ui.flash("Chưa nối với server, nhập ở đây rồi đẩy lại");
            open(ui);
            return;
        }
        List<LoggerExportDialog.Row> fresh = rows.stream().filter(had.negate()).toList();
        JTextArea t = new JTextArea(question(rows, svc.index(), rows.size() - fresh.size()), Math.min(18, rows.size() + 5), 76);
        t.setEditable(false);
        List<String> o = answers(rows.size(), fresh.size());
        // "Hủy" has the focus: a stray Enter writes nothing
        int r = Ask.showOptionDialog(Ui.ownerWindow(ui.root()), new JScrollPane(t), "Đẩy lên server", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, o.toArray(), Ask.CANCEL);
        if (r < 0 || r == o.size() - 1) {
            return;
        }
        boolean again = r == 1 || fresh.isEmpty();
        List<LoggerExportDialog.Row> go = again ? rows : fresh;
        svc.pushNow(go, again, there);
        ui.flash("Đang đẩy " + go.size() + " request lên server");
    }

    /** The buttons, "Hủy" last; the second one, when there are three, writes the ones the round has already once more. */
    static List<String> answers(int all, int fresh) {
        return fresh == all ? List.of("Đẩy " + all + " request", Ask.CANCEL)
                : fresh == 0 ? List.of("Đẩy lại " + all + " request", Ask.CANCEL)
                : List.of("Đẩy " + fresh + " request chưa đẩy", "Đẩy lại cả " + all, Ask.CANCEL);
    }

    static String question(List<LoggerExportDialog.Row> rows, String round, int twice) {
        StringBuilder sb = new StringBuilder("Ghi lên round " + round + ", đúng bản đã xảy ra. Không gửi lại tới site.\n");
        if (twice > 0) {
            sb.append(twice).append(" request đã đẩy vào round này rồi. Server chỉ thêm bản ghi mới, đẩy lại là có 2 bản.\n");
        }
        sb.append('\n');
        for (LoggerExportDialog.Row r : rows.subList(0, Math.min(15, rows.size()))) {
            String[] rl = Text.requestLine(r.request());
            Integer st = HttpBytes.statusCode(r.response());
            sb.append(rl == null ? "?" : rl[0] + " " + Text.shortPath(rl[1], 80)).append(", trả ").append(st == null ? "?" : st).append('\n');
        }
        if (rows.size() > 15) {
            sb.append("và ").append(rows.size() - 15).append(" request nữa\n");
        }
        return sb.toString();
    }

    private static JComboBox<String> choices(AutoPush.Choice sel) {
        JComboBox<String> b = new JComboBox<>();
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
