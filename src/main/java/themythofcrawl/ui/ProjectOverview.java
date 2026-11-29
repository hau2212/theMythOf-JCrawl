package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;

import themythofcrawl.core.Text;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.TeamLog;
import themythofcrawl.ui.theme.Theme;

/**
 * V_11.6 tab "Tổng quan" of Excel / Dự án: who you are, what is left to set up (one line each, one button each),
 * a few numbers and the team change log ("Nhật ký nhóm") with what changed since you last looked.
 */
final class ProjectOverview {
    static final String PREF_SEEN = "tmoc.team.seen.";

    final JPanel panel = new ProjectGateDialogPanel();
    private final MainPanel ui;
    private final JPanel body = new JPanel();

    /** Scrolls vertically only. */
    static final class ProjectGateDialogPanel extends JPanel {
        ProjectGateDialogPanel() {
            super(new BorderLayout());
        }
    }

    ProjectOverview(MainPanel ui) {
        this.ui = ui;
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(BorderFactory.createEmptyBorder(10, 14, 12, 14));
        ProxyGateDialog.TrackWidthPanel track = new ProxyGateDialog.TrackWidthPanel();
        track.setLayout(new BorderLayout());
        track.add(body, BorderLayout.NORTH);
        panel.add(MainPanel.scroll(track), BorderLayout.CENTER);
        ui.project.addListener(() -> reload(false));
        // the project opens when the user first sees this tab
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && panel.isShowing() && !ui.project.ready()) {
                javax.swing.SwingUtilities.invokeLater(() -> reload(true));
            }
        });
        reload(false);
    }

    // ------------------------------------------------------------------ seen marker
    long seenAt() {
        ProjectService ps = ui.project;
        if (!ps.ready() || ui.uiPrefs == null) {
            return 0L;
        }
        String v = ui.uiPrefs.get(PREF_SEEN + ps.config().id);
        try {
            return v == null ? 0L : Long.parseLong(v);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    void markSeen() {
        if (ui.project.ready() && ui.uiPrefs != null) {
            ui.uiPrefs.set(PREF_SEEN + ui.project.config().id, Long.toString(System.currentTimeMillis()));
        }
        reload();
    }

    private volatile int lastUnseen;

    /** Count of the last reload (cheap: read by the header every tick). */
    int lastUnseen() {
        return lastUnseen;
    }

    /** Changes others made since you last looked (the dot on the tab / menu). */
    int unseen() {
        ProjectService ps = ui.project;
        if (!ps.ready()) {
            return 0;
        }
        return TeamLog.unseen(TeamLog.of(ps.store().records(), ps.config()), seenAt(), ps.me(), ps.config()).size();
    }

    // ------------------------------------------------------------------ view
    void reload() {
        reload(true);
    }

    /** {@code open}: open the project now if it is not yet (only when the user looks at the tab, never while building the UI). */
    void reload(boolean open) {
        body.removeAll();
        ProjectService ps = ui.project;
        if (!ps.ready() && (!open || ps.store() == null)) {
            body.add(Ui.muted("Đang tải dự án... (nếu không thấy gì: mở hoặc tạo dự án ở nút Dự án trên thanh trên cùng)."));
            body.revalidate();
            return;
        }
        ProjectStore st = ps.store();
        ProjectConfig c = st.config();
        ProjectData d = ps.data();
        Theme th = Theme.current();

        JLabel title = Ui.bold("Dự án: " + c.name);
        title.setFont(th.boldFont.deriveFont(th.boldFont.getSize2D() + 2f));
        add(title);
        add(Ui.muted("Thư mục dự án: " + st.dir() + "   ·   " + (ps.sync() != null && ps.sync().hubOn() ? "Làm chung: bật" : "Làm chung: chưa bật")));

        // ---- you
        String me = ps.me();
        ProjectConfig.Role role = c.roleOf(me);
        JButton rename = Ui.secondaryBtn("Đổi tên...", t -> Icons.edit(t.fg, 12), () -> renameDialog(null));
        add(section("Bạn", Ui.flow(FlowLayout.LEFT, Ui.bold(me), Ui.muted("(" + roleLabel(role) + ")"), rename,
                Ui.muted("Tên này hiện trong ô: Done (" + me + ")"))));

        // ---- checklist
        JPanel todo = new JPanel();
        todo.setLayout(new BoxLayout(todo, BoxLayout.Y_AXIS));
        boolean named = !Text.blank(c.me);
        boolean excel = ui.engine.targets() != null || c.targetsJson != null;
        long webAccounts = c.activeAccounts().stream().filter(a -> !a.name().isEmpty() && !a.name().equalsIgnoreCase(a.letter())).count();
        boolean team = ps.sync() != null && ps.sync().hubOn();
        boolean rounds = !st.rounds().isEmpty();
        todo.add(step(named, "1. Đặt tên của bạn (người làm: hau, an, bình...)", "Đổi tên...", () -> renameDialog(null)));
        todo.add(step(excel, "2. Tải file Excel chuẩn (danh sách API của dự án)", excel ? "Đổi file..." : "Tải file...",
                () -> ui.excel.load()));
        todo.add(step(webAccounts > 0, "3. Đặt tên tài khoản web (system, staff, guest...) - " + webAccounts + " tài khoản",
                "Tài khoản web...", () -> ProjectDialogs.accounts(ui)));
        todo.add(step(team, "4. Làm chung với nhóm (tùy chọn): Google Sheet + mã mời", "Làm chung...", () -> TeamWizard.open(ui)));
        todo.add(step(rounds, "5. Gửi khách hàng hỏi (tùy chọn): xuất file, khách trả lời, nhận lại", "Gửi khách...",
                () -> ui.excel.showClient()));
        add(section("Việc cần làm", todo));

        // ---- numbers
        if (d != null) {
            int rows = d.listRows().size();
            int ppl = d.people().size();
            add(section("Số liệu", Ui.flow(FlowLayout.LEFT,
                    Ui.muted(rows + " API trong danh sách"), Ui.muted("·"), Ui.muted(c.activeAccounts().size() + " tài khoản web"),
                    Ui.muted("·"), Ui.muted(ppl + " người làm"), Ui.muted("·"), Ui.muted(st.rounds().size() + " vòng gửi khách"),
                    Ui.secondaryBtn("Danh sách API", null, () -> ui.excel.showProject()))));
        }

        // ---- team log
        List<TeamLog.Entry> log = TeamLog.of(st.records(), c);
        List<TeamLog.Entry> fresh = TeamLog.unseen(log, seenAt(), me, c);
        lastUnseen = fresh.size();
        JPanel lp = new JPanel();
        lp.setLayout(new BoxLayout(lp, BoxLayout.Y_AXIS));
        if (log.isEmpty()) {
            lp.add(leftAligned(Ui.muted("Chưa có thay đổi nào của nhóm (thêm / đổi tên / gộp tài khoản web, đổi tên người, mẫu Cùng 1 API...).")));
        }
        int shown = 0;
        for (TeamLog.Entry e : log) {
            if (shown++ >= 10) {
                break;
            }
            boolean isNew = fresh.contains(e);
            JLabel l = new JLabel((isNew ? "MỚI  " : "") + ProjectStore.time(e.at()) + "  ·  " + e.by() + " " + e.text()
                    + "   [" + e.kind().label + "]");
            if (isNew) {
                l.setForeground(th.warning.text());
                l.setFont(th.boldFont);
            }
            l.setAlignmentX(Component.LEFT_ALIGNMENT);
            lp.add(l);
        }
        JButton seen = Ui.secondaryBtn(fresh.isEmpty() ? "Không có gì mới" : "Đã xem " + fresh.size() + " thay đổi mới",
                t -> Icons.check(t.success.text(), 12), this::markSeen);
        seen.setEnabled(!fresh.isEmpty());
        JButton all = Ui.secondaryBtn("Xem tất cả...", null, () -> showAll(log));
        JPanel btns = Ui.flow(FlowLayout.LEFT, seen, all);
        btns.setAlignmentX(Component.LEFT_ALIGNMENT);
        lp.add(btns);
        add(section("Nhật ký nhóm" + (fresh.isEmpty() ? "" : " (" + fresh.size() + " mới)"), lp));

        add(Ui.muted("Gợi ý: Người làm (hau, an, bình) khác Tài khoản web (system, staff). Ô Excel ghi \"Done (an)\" = an đã crawl bằng tài khoản web của cột đó."));
        body.revalidate();
        body.repaint();
    }

    private static javax.swing.JComponent leftAligned(javax.swing.JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    private static String roleLabel(ProjectConfig.Role r) {
        return switch (r) {
            case PIC -> "PIC";
            case DEPUTY -> "PIC phụ";
            default -> "Thành viên";
        };
    }

    private void add(Component c) {
        if (c instanceof javax.swing.JComponent jc) {
            jc.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        body.add(c);
        body.add(Box.createVerticalStrut(8));
    }

    private static JPanel section(String title, Component content) {
        Theme th = Theme.current();
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(th.border),
                BorderFactory.createEmptyBorder(6, 10, 8, 10)));
        p.add(Ui.bold(title), BorderLayout.NORTH);
        p.add(content, BorderLayout.CENTER);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private static JPanel step(boolean done, String text, String action, Runnable run) {
        Theme th = Theme.current();
        JLabel l = new JLabel((done ? "Xong  " : "Chưa  ") + text);
        l.setIcon(done ? Icons.check(th.success.text(), 12) : Icons.clock(th.muted, 12));
        l.setForeground(done ? th.muted : th.fg);
        JPanel row = Ui.flow(FlowLayout.LEFT, l, Ui.secondaryBtn(action, null, run));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        return row;
    }

    void showAll(List<TeamLog.Entry> log) {
        StringBuilder sb = new StringBuilder();
        for (TeamLog.Entry e : log) {
            sb.append(ProjectStore.time(e.at())).append("  ·  ").append(e.by()).append(" ").append(e.text())
                    .append("   [").append(e.kind().label).append("]\n");
        }
        javax.swing.JTextArea ta = new javax.swing.JTextArea(sb.length() == 0 ? "(trống)" : sb.toString(), 22, 90);
        ta.setEditable(false);
        JOptionPane.showMessageDialog(ui.root(), new javax.swing.JScrollPane(ta), "Nhật ký nhóm", JOptionPane.PLAIN_MESSAGE);
        markSeen();
    }

    /** "Tên của bạn" (or a member's name, for the PIC). */
    void renameDialog(String target) {
        ProjectService ps = ui.project;
        String who = Text.blank(target) ? ps.me() : target;
        Object v = JOptionPane.showInputDialog(ui.root(), (Text.blank(target) ? "Tên của bạn" : "Tên mới cho " + who)
                + " (người làm, hiện trong ô Done (...) và thống kê; mọi máy trong nhóm tự đổi theo):",
                "Đổi tên", JOptionPane.QUESTION_MESSAGE, null, null, who);
        if (v == null) {
            return;
        }
        String err = ps.rename(who, v.toString());
        if (err != null) {
            ui.flash(err);
        } else {
            ui.flash("Đã đổi tên " + who + " -> " + v.toString().trim() + " (nhóm nhận ở lần đồng bộ tới)");
        }
        reload();
    }
}
