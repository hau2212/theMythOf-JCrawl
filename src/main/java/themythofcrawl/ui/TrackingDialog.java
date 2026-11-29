package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

import themythofcrawl.server.TokenStore;
import themythofcrawl.server.TrackingConfig;

/** V_11.7 "Cài đặt server tracking": address, token (this machine only), round (= Logger++ Elastic "Index"), guard. */
final class TrackingDialog {
    private TrackingDialog() {
    }

    static void open(MainPanel ui, TrackingService svc) {
        TrackingConfig c = svc.config();
        JTextField base = new JTextField(c.baseUrl(), 30);
        JTextField path = new JTextField(c.pathTemplate(), 30);
        JTextField hName = new JTextField(c.headerName(), 14);
        JTextField hValue = new JTextField(c.headerValue(), 14);
        JPasswordField token = new JPasswordField(28);
        JCheckBox sessionOnly = new JCheckBox("Chỉ giữ token trong phiên này (tắt Burp là mất)", svc.tokens.sessionOnly());
        JComboBox<String> round = new JComboBox<>();
        round.setEditable(true);
        for (String r : TrackingConfig.recentRounds(ui.workspaces == null ? null : ui.workspaces.prefs())) {
            round.addItem(r);
        }
        round.setSelectedItem(c.round());
        JTextField me = new JTextField(c.myServerUser(), 14);
        JSpinner refresh = new JSpinner(new SpinnerNumberModel(c.refreshMinutes(), 0, 60, 1));
        JSpinner delay = new JSpinner(new SpinnerNumberModel(c.loggerDelaySec(), 1, 3600, 5));
        JCheckBox protect = new JCheckBox("Bảo vệ round (khuyên dùng): chỉ API thật được tính lên server", c.protectRound());
        JCheckBox tests = new JCheckBox("Gửi kiểm thử (vai trò khác, đổi ID, gửi hàng loạt) không tính lên server", c.skipTests());
        JCheckBox dup = new JCheckBox("GET trùng path, chỉ khác giá trị tham số, không tạo dòng mới", c.skipDupQuery());
        JTextField proxy = new JTextField(c.proxy(), 14);
        JTextField filter = new JTextField(TrackingConfig.LOGGER_FILTER, 34);
        filter.setEditable(false);

        JPanel f = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.anchor = GridBagConstraints.WEST;
        Object[][] rows = {
            {"Địa chỉ server", base},
            {"Đường dẫn round", path},
            {"Header", Ui.flow(FlowLayout.LEFT, hName, Ui.muted(":"), hValue, Ui.muted("({token} = token)"))},
            {"Token", Ui.flow(FlowLayout.LEFT, token, Ui.muted("đang có: " + TokenStore.mask(svc.tokens.get())))},
            {"", sessionOnly},
            {"Round ID", Ui.flow(FlowLayout.LEFT, round, Ui.muted("= ô Index của Logger++ > Export > Elastic (lưu theo project Burp)"))},
            {"Tên server của tôi", Ui.flow(FlowLayout.LEFT, me, Ui.muted("vd haunt60 (trường user trên server)"))},
            {"Tự lấy lại", Ui.flow(FlowLayout.LEFT, refresh, Ui.muted("phút (0 = tắt)"))},
            {"Logger++ đẩy mỗi", Ui.flow(FlowLayout.LEFT, delay, Ui.muted("giây (ô Delay của Logger++ Elastic); JCrawl chờ thêm 15 giây"))},
            {"", protect},
            {"", tests},
            {"", dup},
            {"Bộ lọc Logger++", Ui.flow(FlowLayout.LEFT, filter, Ui.secondaryBtn("Chép", Icons::copy,
                    () -> Ui.copyToClipboard(TrackingConfig.LOGGER_FILTER)))},
            {"", Ui.muted("Dán vào Logger++ > Export > Elastic > Filter (một lần): request có header X-JCrawl-Skip không lên server")},
            {"Proxy (tùy chọn)", Ui.flow(FlowLayout.LEFT, proxy, Ui.muted("host:port nếu mạng công ty bắt buộc; KHÔNG dùng cổng Burp"))},
        };
        for (int i = 0; i < rows.length; i++) {
            g.gridy = i;
            g.gridx = 0;
            f.add(Ui.muted((String) rows[i][0]), g);
            g.gridx = 1;
            f.add((JComponent) rows[i][1], g);
        }
        JDialog[] ref = new JDialog[1];
        Runnable save = () -> {
            String r = String.valueOf(round.getEditor().getItem()).replaceAll("[^0-9]", "");
            TrackingConfig n = new TrackingConfig(base.getText(), path.getText(), hName.getText(), hValue.getText(), r, me.getText(),
                    (Integer) refresh.getValue(), (Integer) delay.getValue(), protect.isSelected(), tests.isSelected(), dup.isSelected(),
                    proxy.getText());
            String p = proxy.getText().trim();
            if (p.startsWith("127.0.0.1:8080") || p.startsWith("localhost:8080")) {
                ui.info("Không dùng cổng Burp làm proxy: Logger++ sẽ ghi lại (và đẩy lên server) cả token.");
                return;
            }
            char[] t = token.getPassword();
            if (t.length > 0) {
                svc.tokens.set(new String(t), sessionOnly.isSelected());
                java.util.Arrays.fill(t, '\0');
            } else if (sessionOnly.isSelected() != svc.tokens.sessionOnly() && svc.tokens.present()) {
                svc.tokens.set(svc.tokens.get(), sessionOnly.isSelected());
            }
            if (!r.isEmpty() && !r.equals(c.round())) {
                ui.info("Nhớ: ô Index của Logger++ > Export > Elastic phải đúng là " + r + " (cho project Burp này).");
            }
            svc.setConfig(n);
            ref[0].dispose();
            svc.refresh(true);
        };
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.add(f, BorderLayout.CENTER);
        body.add(Ui.flow(FlowLayout.RIGHT, Ui.muted("Token chỉ lưu trên máy này, không đồng bộ, không ghi vào file / log."),
                Ui.secondaryBtn("Đóng", null, () -> ref[0].dispose()),
                Ui.accent("Lưu & lấy round", t -> Icons.check(t.accent.onSolid()), t -> t.accent, save)), BorderLayout.SOUTH);
        ref[0] = ProjectDialogs.dialog(ui, "Server tracking", "Đọc round trên server (nguồn sự thật) để đối chiếu với JCrawl", body, 860, 640);
        ref[0].setVisible(true);
    }
}
