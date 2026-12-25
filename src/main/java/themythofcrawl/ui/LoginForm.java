package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.swing.JCheckBox;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.core.Jwt;
import themythofcrawl.core.LoginLook;
import themythofcrawl.core.LoginPaste;
import themythofcrawl.model.HeaderRule;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.21: a field to paste a login into, whatever it was copied from, and what was recognized in it, to be ticked. EDT. */
final class LoginForm {
    static final String HELP = "Dán token, dòng Authorization hoặc Cookie, cả request, câu trả lời khi đăng nhập, hoặc lệnh cURL chép từ trình duyệt.";
    /** More than a login ever has: a whole file put in by mistake would only be slow to show. */
    private static final int MOST = 400_000;

    final SidePane.Stack panel = new SidePane.Stack(Theme.SPACE_2);
    final SidePane.Area area = new SidePane.Area(4);
    final TickTable<HeaderRule> found = new TickTable<>("Đăng nhập nhận ra được", new String[] {"Loại", "Tên", "Giá trị"}, new int[] {80, 170, 300}, () -> told());
    final JCheckBox only = new JCheckBox("Chỉ gửi các cookie đang chọn, bỏ mọi cookie khác của tài khoản crawl", true);
    private Function<Theme, java.awt.Color> tone = t -> t.muted;
    final WrappedText said = new WrappedText("", t -> t.baseFont, t -> tone.apply(t), 420);
    private final Runnable changed;
    private final JScrollPane list = MainPanel.scroll(found.table);
    private LoginPaste.Read read = LoginPaste.Read.NOTHING;

    LoginForm(Runnable changed) {
        this.changed = changed;
        area.getAccessibleContext().setAccessibleName("Dán đăng nhập");
        area.setLineWrap(true);
        area.setWrapStyleWord(false);
        JScrollPane box = new JScrollPane(area, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        box.setPreferredSize(new Dimension(10, Theme.current().scaled(104)));
        panel.add(box);
        panel.add(said);
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(list);
        panel.add(p);
        only.setOpaque(false);
        only.setToolTipText("Để cookie của tài khoản crawl đi theo thì server vẫn có thể nhận ra tài khoản đó");
        only.addActionListener(Ui.safe(e -> told()));
        panel.add(only);
        Ui.onType(area, this::read);
        read();
    }

    void read() {
        String s = area.getText();
        read = LoginPaste.read(s.length() > MOST ? s.substring(0, MOST) : s);
        List<TickTable.Row<HeaderRule>> rows = new ArrayList<>();
        Set<HeaderRule> on = new LinkedHashSet<>();
        for (LoginPaste.Item i : read.items()) {
            HeaderRule r = i.rule();
            rows.add(new TickTable.Row<>(r, true, List.of(Cell.of(r.mode().cookie() ? "Cookie" : "Header"), Cell.of(r.name()),
                    r.mode().removes() ? Cell.of(RuleRows.word(r.mode())) : Cell.mono(LoginLook.shown(r)))));
            if (i.login()) {
                on.add(r);
            }
        }
        found.show(rows);
        found.tick(on);
        list.getParent().setVisible(!rows.isEmpty());
        list.setPreferredSize(new Dimension(10, Theme.current().scaled(28) * Math.min(6, rows.size() + 1) + 6));
        only.setVisible(read.cookies());
        panel.revalidate();
        told();
    }

    /** Something is in the field, but nothing that could be used. */
    boolean unknown() {
        return read.items().isEmpty() && !area.getText().isBlank();
    }

    /** What the role is to be given; empty = nothing. */
    List<HeaderRule> rules() {
        Set<HeaderRule> on = found.ticked();
        return LoginPaste.rules(read.items().stream().map(LoginPaste.Item::rule).filter(on::contains).toList(), only.isSelected());
    }

    private void told() {
        if (said == null || only == null) {
            return;                                                     // while it is being built
        }
        List<HeaderRule> l = rules();
        LoginLook.Session s = LoginLook.session(l, System.currentTimeMillis());
        if (area.getText().isBlank()) {
            say(HELP, t -> t.muted);
        } else if (unknown()) {
            say("Chưa nhận ra token hay cookie nào. " + HELP, t -> t.warning.text());
        } else if (l.isEmpty()) {
            say("Nhận ra " + read.what() + ". Chọn ít nhất một dòng.", t -> t.warning.text());
        } else {
            String who = who(l);
            say("Nhận ra " + read.what() + (who.isEmpty() ? "" : " của " + who) + switch (s.state()) {
                case OVER -> ". Token này đã hết hạn lúc " + when(s.untilMs()) + ".";
                case SOON, GOOD -> ", dùng được đến " + when(s.untilMs()) + ".";
                default -> ".";
            }, s.state() == LoginLook.State.OVER ? t -> t.danger.text() : t -> t.success.text());
        }
        changed.run();
    }

    private void say(String text, Function<Theme, java.awt.Color> colour) {
        tone = colour;
        said.setText(text);
        said.updateUI();
    }

    static String when(long ms) {
        boolean today = new SimpleDateFormat("yyyyMMdd").format(new Date(ms)).equals(new SimpleDateFormat("yyyyMMdd").format(new Date()));
        return new SimpleDateFormat(today ? "HH:mm" : "HH:mm 'ngày' dd/MM/yyyy").format(new Date(ms));
    }

    /** Whose token it is, as the token says; empty = it does not. */
    static String who(List<HeaderRule> rules) {
        for (HeaderRule r : rules) {
            Map<String, Object> c = r.mode().removes() ? Map.of() : Jwt.claims(r.value());
            for (String k : List.of("preferred_username", "username", "user_name", "user", "email", "upn", "unique_name", "name", "sub")) {
                if (c.get(k) instanceof Object v && !(v instanceof Map<?, ?>) && !(v instanceof List<?>) && !String.valueOf(v).isBlank()) {
                    return themythofcrawl.core.Text.cut(String.valueOf(v), 60);
                }
            }
        }
        return "";
    }
}
