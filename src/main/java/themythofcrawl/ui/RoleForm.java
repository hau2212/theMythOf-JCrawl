package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;

import themythofcrawl.core.Jwt;
import themythofcrawl.core.LoginLook;
import themythofcrawl.core.Text;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.model.Role;
import themythofcrawl.model.RuleMode;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.LinkButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.ThemedCombo;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: beside the table of {@link RolesPage}: the role that is picked. Everything typed here is kept at once. EDT. */
final class RoleForm {
    interface Does {
        /** Null = it has that name now, else what is wrong with it. */
        String name(String to);

        /** The role as it is kept now, null = it is gone. */
        Role now(Shown of);

        void tier(Role.Tier t);

        void rules(List<HeaderRule> now, String what);

        void paste();

        void take();

        void check();

        /** The crawl account: the APIs that were captured before send with these lines too. */
        void applyBefore();

        void token();

        ClusterMenu menu();
    }

    /** What is shown of one role. {@code at}: its number; {@code left}: what of the crawl account it does not change; {@code before}: captured APIs that do not follow yet. */
    record Shown(Role role, int at, boolean crawl, LoginLook.Session session, String checked, Function<Theme, Theme.Token> checkedTone, List<String> left, String tenant, int before) {
        Shown of(Role r) {
            return new Shown(r, at, crawl, session, checked, checkedTone, left, tenant, before);
        }
    }

    static String word(Role.Tier t) {
        return switch (t) {
            case ADMIN -> "Quản trị";
            case MANAGER -> "Quản lý";
            case STAFF -> "Nhân viên";
            case USER -> "Người dùng";
            case GUEST -> "Chưa đăng nhập";
            case CUSTOM -> "Khác";
        };
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final JLabel title = Ui.bold(" ");
    final JLabel number = Ui.muted("");
    final BarButton act = new BarButton("Thao tác");
    final JTextField name = new JTextField(12);
    final WrappedText wrongName = new WrappedText("", t -> t.baseFont, t -> t.danger.text(), 260);
    final JComboBox<Role.Tier> tier = new ThemedCombo<>(Role.Tier.values());
    final JTextField tenant = new JTextField(12);
    final BarButton paste = new BarButton("Dán đăng nhập...").glyph(Icons::key).look(BarButton.Look.TINT, t -> t.accent);
    final BarButton take = new BarButton("Lấy từ API đã bắt...");
    final BarButton add = new BarButton("Thêm dòng").glyph(Icons::plus);
    final BarButton eye = BarButton.icon((c, s) -> plain() ? Icons.hide(c, s) : Icons.show(c, s), "Che giá trị");
    final RuleRows rows;
    final WrappedText none = WrappedText.muted("", 300);
    final Pill chip = Pill.badge(" ", t -> t.neutral);
    final WrappedText lasts = new WrappedText("", t -> t.baseFont, t -> t.fg, 260);
    final LinkButton check, token, drop, before;
    final WrappedText leftWords = WrappedText.body("", 300), beforeWords = WrappedText.body("", 300);
    private final JPanel fields = new JPanel(new GridBagLayout());
    private final SidePane.Column column = new SidePane.Column();
    private final JScrollPane scroll = MainPanel.scroll(column);
    private final JPanel says = new JPanel(new BorderLayout());
    private final JPanel left, late, session;
    private final List<Component> ownOnly = new ArrayList<>();
    private final Does does;
    private Shown shown;
    private String claimed = "";
    private boolean filling;

    RoleForm(Does does) {
        this.does = does;
        rows = new RuleRows((now, what) -> does.rules(now, what));
        act.setToolTipText("Việc khác với vai trò này");
        act.opens(() -> does.menu().menu());
        OneRow head = new OneRow(Theme.BAR_PAGE);
        title.setMinimumSize(new java.awt.Dimension(60, 1));              // a long name ends in dots, the button stays whole
        head.left(number).middle(title).right(act);
        panel.add(ListPage.framed(head, t -> t.surfaceAlt), BorderLayout.NORTH);

        fields.setOpaque(false);
        field(0, "Tên", name, wrongName, false);
        field(2, "Nhóm quyền", tier, null, true);
        field(4, "Tenant", tenant, null, true);
        tier.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                return super.getListCellRendererComponent(l, v instanceof Role.Tier t ? word(t) : v, i, sel, focus);
            }
        });
        tier.setToolTipText("Dùng để sắp màu và đoán quyền trong Ma trận. Không gửi tới site");
        name.setToolTipText("Đổi tên thì kết quả đã gửi, lỗi và ngoại lệ của vai trò này đi theo tên mới");
        tenant.putClientProperty("JTextField.placeholderText", "Để trống nếu không có");
        tier.addActionListener(Ui.safe(e -> {
            if (!filling && tier.getSelectedItem() instanceof Role.Tier t && t != shown.role.tier()) {
                does.tier(t);
            }
        }));
        leaves(name, this::keepName);
        leaves(tenant, this::keepTenant);
        column.section(fields, false);

        SidePane.Stack login = new SidePane.Stack(Theme.SPACE_2);
        JPanel top = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        top.setOpaque(false);
        top.add(Ui.bold("Đổi gì trước khi gửi"), BorderLayout.CENTER);
        eye.addActionListener(Ui.safe(e -> {
            rows.plain(!rows.plain());
            eye.setToolTipText(rows.plain() ? "Che giá trị" : "Hiện giá trị");
            eye.repaint();
        }));
        top.add(eye, BorderLayout.EAST);
        login.add(top);
        paste.setToolTipText("Dán token, cookie, cả request hoặc lệnh cURL của vai trò này");
        paste.addActionListener(Ui.safe(e -> does.paste()));
        take.setToolTipText("Chọn token, cookie có sẵn trong các API đã bắt");
        take.addActionListener(Ui.safe(e -> does.take()));
        add.setToolTipText("Tự gõ một header hoặc cookie");
        add.addActionListener(Ui.safe(e -> rows.add()));
        JPanel bs = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_2, Theme.SPACE_1));
        bs.setOpaque(false);
        bs.setBorder(BorderFactory.createEmptyBorder(0, -Theme.SPACE_2, 0, 0));
        bs.add(paste);
        bs.add(take);
        bs.add(add);
        login.add(bs);
        login.add(none);
        login.add(rows);
        column.section(login, false);

        drop = new LinkButton("Bỏ các thứ đó", this::dropLeft);
        left = note(leftWords, drop, t -> t.warning);
        column.section(left, false);
        before = new LinkButton("Áp cho cả các API đó", does::applyBefore);
        late = note(beforeWords, before, t -> t.info);
        column.section(late, false);

        SidePane.Stack s = new SidePane.Stack(Theme.SPACE_2);
        JPanel l1 = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
        l1.setOpaque(false);
        JPanel w = new JPanel(new GridBagLayout());
        w.setOpaque(false);
        w.add(chip);
        l1.add(w, BorderLayout.WEST);
        JPanel mid = new JPanel(new GridBagLayout());
        mid.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        mid.add(lasts, g);
        l1.add(mid, BorderLayout.CENTER);
        check = new LinkButton("Kiểm tra phiên...", does::check);
        l1.add(check, BorderLayout.EAST);
        s.add(Ui.bold("Phiên đăng nhập"));
        s.add(l1);
        says.setOpaque(false);
        s.add(says);
        token = new LinkButton("Xem cả nội dung token", does::token);
        s.add(flush(token));
        session = new JPanel(new BorderLayout());
        session.setOpaque(false);
        session.add(s);
        column.section(session, false);
        column.section(WrappedText.muted("Tự lưu. Chỉ áp dụng khi gửi lại theo vai trò, không đụng tới request trình duyệt đang gửi.", 300), false);
        column.end();
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        panel.add(scroll, BorderLayout.CENTER);
        panel.setMinimumSize(new Dimension(Theme.current().scaled(260), 0));
        for (JComponent c : List.of(eye, act)) {
            c.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
    }

    /** The words of the link stand under the words above it. */
    private static JComponent flush(LinkButton link) {
        JComponent p = SidePane.row(link);
        p.setBorder(BorderFactory.createEmptyBorder(0, -3, 0, 0));
        return p;
    }

    private boolean plain() {
        return rows != null && rows.plain();
    }

    /** A sentence with a coloured edge and what can be done about it. */
    private static JPanel note(WrappedText words, LinkButton link, Function<Theme, Theme.Token> tone) {
        SidePane.Stack s = new SidePane.Stack(Theme.SPACE_1);
        s.add(words);
        s.add(flush(link));
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(java.awt.Graphics g) {
                Theme.Token t = tone.apply(Theme.current());
                g.setColor(t.fill());
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(t.solidFill());
                g.fillRect(0, 0, 4, getHeight());
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_4, Theme.SPACE_1, Theme.SPACE_3));
        p.add(s);
        return p;
    }

    private void field(int row, String label, JComponent c, WrappedText below, boolean own) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = row;
        g.anchor = GridBagConstraints.WEST;
        g.insets = new Insets(row == 0 ? 0 : Theme.SPACE_2, 0, 0, Theme.SPACE_3);
        JLabel l = new JLabel(label);
        l.setLabelFor(c);
        c.getAccessibleContext().setAccessibleName(label);
        fields.add(l, g);
        g.gridx = 1;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.insets = new Insets(row == 0 ? 0 : Theme.SPACE_2, 0, 0, 0);
        fields.add(Ui.high(c), g);
        if (own) {
            ownOnly.add(l);
            ownOnly.add(c);
        }
        if (below != null) {
            g.gridy = row + 1;
            g.insets = new Insets(2, 0, 0, 0);
            below.setVisible(false);
            fields.add(below, g);
        }
    }

    private static void leaves(JTextField f, Runnable keep) {
        f.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                if (!e.isTemporary()) {
                    Ui.runSafe(f, keep);
                }
            }
        });
        Ui.key(f, "ENTER", keep);
    }

    Shown shown() {
        return shown;
    }

    /** Before another role is shown, or the page is left: nothing that was typed is lost. */
    void keep() {
        if (shown == null) {
            return;
        }
        rows.keep();
        fresh();
        keepTenant();
        fresh();
        keepName();
    }

    /** What was just kept counts for what is kept next. */
    private void fresh() {
        Role r = does.now(shown);
        if (r != null) {
            shown = shown.of(r);
        }
    }

    /** What could not be kept, in words; empty = all is kept. */
    String unkept() {
        return shown == null || shown.crawl && rows.wrong.getText().isEmpty() ? "" : wrongName.isVisible() ? "Chưa đổi tên " + shown.role.name() + ". " + wrongName.getText() : rows.wrong.getText();
    }

    /** Puts back what is typed and not kept yet; false = there is nothing of the kind. */
    boolean back() {
        if (shown == null) {
            return false;
        }
        HeaderRule t = tenant(shown.role.rules());
        String te = t == null ? "" : t.value();
        boolean any = rows.back();
        if (!shown.crawl && !tenant.getText().equals(te)) {
            tenant.setText(te);
            any = true;
        }
        if (!shown.crawl && !name.getText().equals(shown.role.name())) {
            name.setText(shown.role.name());
            wrongName.setVisible(false);
            any = true;
        }
        return any;
    }

    void keepName() {
        if (shown == null || shown.crawl || filling) {
            return;
        }
        String to = name.getText().strip();
        Shown was = shown;
        String bad = to.equals(was.role.name()) ? null : does.name(to);
        if (bad == null && !to.equals(was.role.name()) && shown == was) {
            shown = was.of(was.role.withName(to));
        }
        if (shown != was && bad == null) {
            return;                                                    // it was shown again meanwhile
        }
        wrongName.setText(bad == null ? "" : bad + " Tên vẫn là " + shown.role.name() + ".");
        wrongName.setVisible(bad != null);
        fields.revalidate();
    }

    /** The line of the tenant among those of the role, null = none. */
    static HeaderRule tenant(List<HeaderRule> rules) {
        return rules.stream().filter(r -> !r.mode().cookie() && !r.mode().removes() && r.name().toLowerCase(Locale.ROOT).contains("tenant")).findFirst().orElse(null);
    }

    void keepTenant() {
        if (shown == null || shown.crawl || filling) {
            return;
        }
        String v = HeaderRule.cleanValue(tenant.getText());
        HeaderRule was = tenant(shown.role.rules());
        if (v.equals(was == null ? "" : was.value())) {
            return;
        }
        List<HeaderRule> l = new ArrayList<>(shown.role.rules());
        HeaderRule now = new HeaderRule(was == null ? shown.tenant : was.name(), v, was == null ? RuleMode.REPLACE : was.mode());
        if (was == null) {
            l = themythofcrawl.core.LoginPaste.into(l, List.of(now));
        } else if (v.isEmpty()) {
            l.remove(was);
        } else {
            l.set(l.indexOf(was), now);
        }
        does.rules(l, v.isEmpty() ? "Đã bỏ tenant" : "Đã đổi tenant thành " + Text.cut(v, 40));
    }

    /** What of the crawl account still goes along is taken out. */
    void dropLeft() {
        List<HeaderRule> give = new ArrayList<>();
        for (String s : shown.left) {
            boolean cookie = s.startsWith("cookie ");
            give.add(new HeaderRule(cookie ? s.substring(7) : s, "", cookie ? RuleMode.COOKIE_REMOVE : RuleMode.REMOVE));
        }
        does.rules(themythofcrawl.core.LoginPaste.into(shown.role.rules(), give), "Đã bỏ " + names(shown.left) + " của tài khoản crawl");
    }

    private static String names(List<String> l) {
        return l.size() > 3 ? String.join(", ", l.subList(0, 3)) + " và " + (l.size() - 3) + " thứ nữa"
                : l.size() > 1 ? String.join(", ", l.subList(0, l.size() - 1)) + " và " + l.get(l.size() - 1) : String.join("", l);
    }

    void show(Shown now) {
        boolean other = shown == null || shown.crawl != now.crawl || !shown.role.name().equals(now.role.name()) || shown.at != now.at;
        Role r = now.role;
        Role was = shown == null ? null : shown.role;
        shown = now;
        filling = true;
        try {
            title.setText(now.crawl ? Role.ORIGINAL_LABEL : r.name());
            title.setToolTipText(title.getText());
            number.setText(String.format("%02d", now.at));
            if (other || !r.name().equals(was.name())) {
                name.setText(title.getText());
                name.setCaretPosition(0);
                wrongName.setVisible(false);
            }
            name.setEditable(!now.crawl);
            tier.setSelectedItem(r.tier());
            HeaderRule te = tenant(r.rules());
            String t = te == null ? "" : te.value();
            HeaderRule wasTe = was == null ? null : tenant(was.rules());
            if (other || !t.equals(wasTe == null ? "" : wasTe.value())) {
                tenant.setText(t);
            }
            ownOnly.forEach(c -> c.setVisible(!now.crawl));
        } finally {
            filling = false;
        }
        rows.show(r.rules(), other);
        none.setText(now.crawl ? "Chưa có dòng nào: request của tài khoản này gửi đúng như lúc bắt. Chỉ cần thêm khi token lúc bắt đã hết hạn."
                : "Chưa có dòng nào: request gửi bằng vai trò này sẽ giống hệt tài khoản crawl.");
        none.setVisible(r.rules().isEmpty());
        List<String> l = now.crawl || r.rules().isEmpty() && now.left.isEmpty() ? List.of() : now.left;
        leftWords.setText(l.isEmpty() ? "" : "Request vẫn mang " + names(l) + " của tài khoản crawl, nên server có thể trả lời như với tài khoản đó.");
        left.getParent().setVisible(!l.isEmpty());
        beforeWords.setText(now.before == 0 ? "" : now.before + " API đã bắt vẫn gửi như cũ. Các dòng ở trên mới áp cho API bắt từ giờ.");
        late.getParent().setVisible(now.crawl && now.before > 0);
        look(now);
        if (other) {
            javax.swing.SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
        }
        column.revalidate();
        column.repaint();
    }

    private void look(Shown now) {
        LoginLook.Session s = now.session;
        boolean any = s.state() != LoginLook.State.NONE;
        session.getParent().setVisible(any || !now.checked.isEmpty());
        chip.setText(any ? s.words() : now.checked);
        chip.setToken(any ? RolesPage.tone(s.state()) : now.checkedTone);
        String until = switch (s.state()) {
            case OVER -> "Hết lúc " + LoginForm.when(s.untilMs()) + ". Dán đăng nhập mới.";
            case SOON, GOOD -> "Đến " + LoginForm.when(s.untilMs()) + ".";
            case SAMPLE -> "Đây là giá trị mẫu, thay bằng token thật của vai trò này.";
            case UNKNOWN -> "Không đọc được hạn từ token hay cookie này.";
            case NONE -> "";
        };
        lasts.setText((until + (any && !now.checked.isEmpty() ? " " + now.checked + "." : "")).strip());
        String values = String.join("\n", now.role.rules().stream().filter(r -> !r.mode().removes()).map(HeaderRule::value).toList());
        if (!values.equals(claimed) || says.getComponentCount() == 0) {
            claimed = values;
            says.removeAll();
            SidePane.Grid g = new SidePane.Grid();
            Map<String, String> l = claims(values);
            l.forEach((k, v) -> g.line(k, v, null));
            says.add(g);
            says.setVisible(!l.isEmpty());
            token.getParent().setVisible(!Jwt.claims(values).isEmpty());
        }
    }

    /** What a token says about its owner, in the words of this page. */
    static Map<String, String> claims(String values) {
        Map<String, Object> c = Jwt.claims(values);
        Map<String, String> out = new LinkedHashMap<>();
        for (String[] k : new String[][] {{"Tài khoản", "preferred_username", "username", "user_name", "user", "email", "upn", "unique_name", "name", "sub"},
            {"Quyền", "roles", "role", "authorities", "groups", "scope", "scp"}, {"Tenant", "tenant_id", "tenantId", "tenant", "tid", "org_id", "org"}}) {
            for (int i = 1; i < k.length && !out.containsKey(k[0]); i++) {
                Object v = c.get(k[i]);
                String s = v instanceof List<?> l ? String.join(", ", l.stream().map(String::valueOf).toList()) : v == null || v instanceof Map<?, ?> ? "" : String.valueOf(v);
                if (!s.isBlank()) {
                    out.put(k[0], Text.cut(s.replaceAll("\\s+", " "), 120));
                }
            }
        }
        return out;
    }
}
