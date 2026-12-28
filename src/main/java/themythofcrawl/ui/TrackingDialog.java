package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

import themythofcrawl.server.TokenStore;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.ui.kit.ThemedCombo;

/** V_11.7 "Cài đặt server tracking": address, token (this machine only), round (= Logger++ Elastic "Index"), guard. */
final class TrackingDialog {
    private TrackingDialog() {
    }

    /** As wide as what it scrolls in, so that nothing is cut at the right edge. */
    private static final class TrackWidthPanel extends JPanel implements javax.swing.Scrollable {
        private static final long serialVersionUID = 1L;

        @Override
        public java.awt.Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) {
            return Math.max(48, r.height - 48);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** Label | field (fills the width) with a muted hint under the field; section titles. */
    static final class Form {
        final JPanel panel = new TrackWidthPanel();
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
            // V_16.13 (B3): a narrow window falls back to the minimum sizes; a list of lines must not become a thin line
            field.setMinimumSize(new java.awt.Dimension(Math.min(120, field.getPreferredSize().width), field.getPreferredSize().height));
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
        JCheckBox sessionOnly = new JCheckBox("Chỉ giữ token đến khi tắt Burp", svc.tokens.sessionOnly());
        JComboBox<String> round = new ThemedCombo<>();
        round.setEditable(true);
        for (String r : TrackingConfig.recentRounds(ui.workspaces == null ? null : ui.workspaces.prefs())) {
            round.addItem(r);
        }
        round.setSelectedItem(c.round());
        JTextField me = new JTextField(c.myServerUser(), 14);
        JSpinner refresh = new JSpinner(new SpinnerNumberModel(c.refreshMinutes(), 0, 60, 1));
        JSpinner delay = new JSpinner(new SpinnerNumberModel(c.loggerDelaySec(), 1, 3600, 5));
        JTextField proxy = new JTextField(c.proxy(), 14);

        // V_11.7: one field per line (label left, field fills the width, hint under it), in sections, scrollable
        Form f = new Form();
        f.section("Kết nối server");
        f.row("Địa chỉ server", base, "Ví dụ https://tracking.example.com, chỉ nhận https.");
        f.row("Đường dẫn round", path, "Chỗ ghi {round} được thay bằng số round.");
        JPanel header = new JPanel(new BorderLayout(6, 0));
        hName.setColumns(12);
        header.add(hName, BorderLayout.WEST);
        header.add(hValue, BorderLayout.CENTER);
        hName.getAccessibleContext().setAccessibleName("Tên header");
        hValue.getAccessibleContext().setAccessibleName("Giá trị header");
        f.row("Header", header, "Tên header và giá trị, ví dụ Authorization và Token {token}. Chỗ ghi {token} được thay bằng token.");
        f.row("Token", token, (svc.tokens.present() ? "Đang có " + TokenStore.mask(svc.tokens.get()) + ", để trống là giữ nguyên. " : "Chưa có. ")
                + "Chỉ lưu trên máy này, không đồng bộ, không ghi vào file hay nhật ký.");
        f.row("", sessionOnly, null);
        f.row("Proxy", proxy, "Chỉ điền khi mạng công ty bắt buộc, dạng host:port, giống proxy của trình duyệt. Để trống là đi thẳng. Không dùng cổng của Burp.");
        f.row("", new JPanel(), "Gặp lỗi PKIX (chứng chỉ của công ty) thì thêm dòng -Djavax.net.ssl.trustStoreType=Windows-ROOT vào file .vmoptions của Burp rồi mở lại Burp.");

        f.section("Round");
        f.row("Số round", round, "Phải đúng số ở ô Index của Logger++ > Export > Elastic. Lưu theo project Burp.");
        f.row("Tên của tôi trên server", me, "Ví dụ an01. Dùng để biết dòng nào là của bạn.");
        f.row("Tự lấy lại sau (phút)", refresh, "0 là tắt, chỉ lấy khi bạn bấm Lấy lại.");
        f.row("Logger++ đẩy sau (giây)", delay, "Giống ô Delay của Logger++. JCrawl chờ thêm 15 giây rồi mới báo chưa lên server.");
        f.end();
        DialogFrame d = new DialogFrame(ui, "Server theo dõi", "JCrawl đọc round trên server này để đối chiếu với những gì đã crawl.", 780);
        Runnable save = () -> {
            String r = String.valueOf(round.getEditor().getItem()).replaceAll("[^0-9]", "");
            TrackingConfig n = new TrackingConfig(base.getText(), path.getText(), hName.getText(), hValue.getText(), r, me.getText(),
                    (Integer) refresh.getValue(), (Integer) delay.getValue(), proxy.getText());
            String p = proxy.getText().trim();
            if (p.startsWith("127.0.0.1:8080") || p.startsWith("localhost:8080")) {
                d.wrong("Không dùng cổng của Burp làm proxy: Logger++ sẽ ghi lại cả token rồi đẩy lên server.");
                proxy.requestFocusInWindow();
                return;
            }
            char[] t = token.getPassword();
            if (t.length > 0) {
                svc.tokens.set(new String(t), sessionOnly.isSelected());
                java.util.Arrays.fill(t, '\0');
            } else if (sessionOnly.isSelected() != svc.tokens.sessionOnly() && svc.tokens.present()) {
                svc.tokens.set(svc.tokens.get(), sessionOnly.isSelected());
            }
            svc.setConfig(n);
            d.close();
            if (!r.isEmpty() && !r.equals(c.round())) {
                ui.info("Đã đổi sang round " + r + ".\nNhớ sửa ô Index của Logger++ > Export > Elastic thành " + r + " cho project Burp này.");
            }
            svc.refresh(true);
        };
        d.add(f.panel, 0);
        d.right(d.closeButton("Hủy"), Ui.solidPrimary("Lưu và lấy round", t -> Icons.check(t.accent.onSolid()), save));
        d.show();
    }
}
