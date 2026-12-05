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

    /** Label | field (fills the width) with a muted hint under the field; section titles. */
    static final class Form {
        final JPanel panel = new ProxyGateDialog.TrackWidthPanel();
        private final GridBagConstraints g = new GridBagConstraints();
        private int y;

        Form() {
            panel.setLayout(new GridBagLayout());
            panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 8, 8, 12));
        }

        void section(String title) {
            g.gridx = 0;
            g.gridy = y++;
            g.gridwidth = 2;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.anchor = GridBagConstraints.WEST;
            g.insets = new Insets(y == 1 ? 2 : 14, 0, 4, 0);
            javax.swing.JLabel l = Ui.bold(title);
            l.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, themythofcrawl.ui.theme.Theme.current().border));
            panel.add(l, g);
            g.gridwidth = 1;
        }

        void row(String label, JComponent field, String hint) {
            g.gridy = y++;
            g.gridx = 0;
            g.weightx = 0;
            g.fill = GridBagConstraints.NONE;
            g.anchor = GridBagConstraints.NORTHWEST;
            g.insets = new Insets(6, 0, 0, 12);
            panel.add(Ui.muted(label), g);
            g.gridx = 1;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.insets = new Insets(3, 0, 0, 0);
            panel.add(field, g);
            if (hint != null && !hint.isEmpty()) {
                g.gridy = y++;
                g.insets = new Insets(1, 0, 2, 0);
                themythofcrawl.ui.kit.WrappedText h = themythofcrawl.ui.kit.WrappedText.muted(hint, 560);
                panel.add(h, g);
            }
        }

        void end() {
            g.gridy = y++;
            g.gridx = 0;
            g.weighty = 1;
            g.gridwidth = 2;
            panel.add(javax.swing.Box.createVerticalGlue(), g);
        }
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

        // V_11.7: one field per line (label left, field fills the width, hint under it), in sections, scrollable
        Form f = new Form();
        f.section("Kết nối server");
        f.row("Địa chỉ server", base, "vd https://tracking.night-wolf.io (chỉ HTTPS)");
        f.row("Đường dẫn round", path, "{round} được thay bằng Round ID");
        JPanel header = new JPanel(new BorderLayout(6, 0));
        hName.setColumns(12);
        header.add(hName, BorderLayout.WEST);
        header.add(Ui.muted(":"), BorderLayout.CENTER);
        JPanel hv = new JPanel(new BorderLayout());
        hv.add(hValue, BorderLayout.CENTER);
        header.add(hv, BorderLayout.EAST);
        hValue.setColumns(16);
        f.row("Header", header, "Tên header : giá trị. {token} được thay bằng token (vd Authorization : Token {token})");
        f.row("Token", token, "Đang có: " + TokenStore.mask(svc.tokens.get()) + ". Để trống = giữ token cũ. Chỉ lưu trên máy này.");
        f.row("", sessionOnly, null);
        f.row("Proxy (tùy chọn)", proxy, "host:port nếu mạng công ty bắt buộc; để trống = đi thẳng. KHÔNG dùng cổng Burp");

        f.section("Round");
        f.row("Round ID", round, "Đúng số ở ô Index của Logger++ > Export > Elastic (lưu theo project Burp)");
        f.row("Tên server của tôi", me, "Trường user trên server, vd haunt60");
        f.row("Tự lấy lại (phút)", refresh, "0 = tắt, chỉ lấy khi bấm \"Lấy round ngay\"");
        f.row("Logger++ đẩy mỗi (giây)", delay, "Ô Delay của Logger++ Elastic; JCrawl chờ thêm 15 giây trước khi báo \"chưa lên server\"");

        // V_13.9 rule "JCrawl never adds anything to a request": the X-JCrawl-Skip header of "Bảo vệ round" is gone
        protect.setSelected(false);
        tests.setSelected(false);
        dup.setSelected(false);
        f.section("Bảo vệ round (đã tắt)");
        f.row("", Ui.muted("Đã tắt theo quy tắc: JCrawl không thêm bất cứ thứ gì vào request gửi tới web. "
                + "Nếu Logger++ của bạn còn bộ lọc X-JCrawl-Skip thì để nguyên cũng không sao."), null);
        f.row("Proxy công ty", Ui.muted("Trình duyệt vào tracking qua proxy (vd 10.16.32.14:8080)? Điền vào ô Proxy ở trên; "
                + "còn lỗi PKIX thì thêm -Djavax.net.ssl.trustStoreType=Windows-ROOT vào file .vmoptions của Burp."), null);
        f.end();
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
        javax.swing.JScrollPane sp = new javax.swing.JScrollPane(f.panel);
        sp.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        sp.getVerticalScrollBar().setUnitIncrement(16);
        body.add(sp, BorderLayout.CENTER);
        body.add(Ui.flow(FlowLayout.RIGHT, Ui.muted("Token chỉ lưu trên máy này, không đồng bộ, không ghi vào file / log."),
                Ui.secondaryBtn("Đóng", null, () -> ref[0].dispose()),
                Ui.accent("Lưu & lấy round", t -> Icons.check(t.accent.onSolid()), t -> t.accent, save)), BorderLayout.SOUTH);
        ref[0] = ProjectDialogs.dialog(ui, "Server tracking", "Đọc round trên server (nguồn sự thật) để đối chiếu với JCrawl", body, 860, 780);
        ref[0].setVisible(true);
    }
}
