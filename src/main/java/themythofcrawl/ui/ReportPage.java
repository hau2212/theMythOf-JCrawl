package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.SelfCheck;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 Cài đặt > Hỗ trợ > Báo lỗi: write down what went wrong, then hand over one report with everything that is needed to find out why.
 * Nothing is sent anywhere from here. EDT.
 */
final class ReportPage {
    /** So many steps are in the report. */
    private static final int STEPS = 1500;

    final JPanel panel = new JPanel(new BorderLayout());
    final IssueForm form = new IssueForm(false);
    final JButton keep = Ui.tall(Ui.solidPrimary("Lưu vào nhật ký", null, this::keep));
    final JButton copy = Ui.tall(Ui.secondaryBtn("Chép báo cáo", Icons::document, () -> report(this::copied)));
    final JButton save = Ui.tall(Ui.secondaryBtn("Lưu báo cáo ra file...", Icons::download, this::save));
    final JButton look = Ui.tall(Ui.secondaryBtn("Xem trước", Icons::search, () -> report(this::preview)));
    final JLabel said = Ui.muted(" ");
    private final WrappedText had = SidePane.text(" ", t -> t.baseFont, null);
    private final JPanel machine = new JPanel(new BorderLayout());
    private final MainPanel ui;
    private boolean busy;

    ReportPage(MainPanel ui) {
        this.ui = ui;
        SidePane.Column column = new SidePane.Column();
        SidePane.Stack say = new SidePane.Stack(10);
        say.add(title("Gặp gì không ổn", "Lưu trên máy này, kèm 15 bước vừa làm. Ở trang nào cũng mở nhanh được bằng Ctrl+Alt+E."));
        say.add(form.panel);
        say.add(buttons(keep, said));
        SidePane.Stack give = new SidePane.Stack(10);
        give.add(title("Báo cáo để gửi người sửa", "Gồm những gì bạn đã ghi, lỗi gần đây, các bước vừa làm, cài đặt và phiên bản. Token, cookie, mật khẩu đã che, không có nội dung request và response."));
        give.add(had);
        give.add(buttons(copy, save, look));
        SidePane.Stack here = new SidePane.Stack(10);
        here.add(title("Máy và phiên bản", ""));
        machine.setOpaque(false);
        here.add(machine);
        here.add(buttons(Ui.tall(Ui.secondaryBtn("Chép thông tin máy", Icons::document, () -> {
            Ui.copyToClipboard(machine());
            ui.flash("Đã chép thông tin máy và phiên bản");
        }))));
        for (Component c : List.of(say, give, here)) {
            column.section(narrow(c), false);
        }
        column.end();
        JScrollPane s = MainPanel.scroll(column);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        panel.add(s);
        Ui.key(form.text, "ctrl ENTER", keep::doClick);
        keep.setToolTipText("Ctrl+Enter");
    }

    private static Component title(String name, String about) {
        SidePane.Stack p = new SidePane.Stack(2);
        p.add(Ui.bold(name));
        if (!about.isEmpty()) {
            p.add(SidePane.text(about, t -> t.smallFont, t -> t.neutral));
        }
        return p;
    }

    /** They begin where the words above them begin, and go to a second row when the page is narrow. */
    private static Component buttons(Component... all) {
        JPanel p = Ui.flow(java.awt.FlowLayout.LEFT, all);
        p.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0));
        return p;
    }

    /** Lines of words stay short on a wide window. */
    private static Component narrow(Component c) {
        JPanel p = new JPanel(null) {
            private static final long serialVersionUID = 1L;

            private int wide(int all) {
                return Math.min(all, Theme.current().scaled(760));
            }

            @Override
            public void doLayout() {
                c.setBounds(0, 0, wide(getWidth()), getHeight());
            }

            @Override
            public java.awt.Dimension getPreferredSize() {
                return c.getPreferredSize();
            }

            @Override
            public java.awt.Dimension getMinimumSize() {
                return new java.awt.Dimension(0, c.getPreferredSize().height);
            }
        };
        p.setOpaque(false);
        p.add(c);
        return p;
    }

    private String machine() {
        return Diagnostics.fullReport(ui.engine.workspaceName(), ui.engine.workspaceLocation());
    }

    void shown() {
        SidePane.Grid g = new SidePane.Grid();
        String at = ui.engine.workspaceLocation();
        g.line("Phiên bản", Diagnostics.VERSION, null);
        g.line("Giao diện Burp", Diagnostics.lafName() + (Diagnostics.isDark() ? ", nền tối" : ", nền sáng"), null);
        g.line("Chữ", Diagnostics.fontSummary(), null);
        g.line("Màn hình phóng to", Diagnostics.screenZoom(), null);
        g.line("Java", System.getProperty("java.version"), null);
        g.line("Hệ điều hành", System.getProperty("os.name") + " " + System.getProperty("os.arch"), null);
        g.line("Workspace", ui.engine.workspaceName(), null);
        if (!themythofcrawl.core.Text.blank(at)) {
            g.line("Lưu ở", at, null);
        }
        machine.removeAll();
        machine.add(g);
        machine.revalidate();
        count();
    }

    private void count() {
        long n = ActivityLog.recent(ActivityLog.ALL).stream().filter(e -> e.kind() == ActivityLog.Kind.REPORT).count();
        int bad = ActivityLog.errors(1000).size();
        had.setText((n == 0 ? "Bạn chưa ghi vấn đề nào" : "Bạn đã ghi " + n + " vấn đề") + (bad == 0 ? ", JCrawl chưa gặp lỗi nào." : ", JCrawl tự ghi được " + bad + " lỗi."));
    }

    private void say(String s, java.util.function.Function<Theme, Theme.Token> tone) {
        said.setText(s);
        said.setForeground(tone.apply(Theme.current()).text());
    }

    void keep() {
        String no = form.keep("trang Báo lỗi");
        if (no != null) {
            say(no, t -> t.warning);
            form.text.requestFocusInWindow();
            return;
        }
        say("Đã lưu lúc " + themythofcrawl.model.Clock.hms() + ". Bấm Chép báo cáo để gửi", t -> t.success);
        count();
    }

    /** Puts the report together off the EDT. */
    private void report(Consumer<String> then) {
        if (busy) {
            return;
        }
        busy = true;
        List<SelfCheck.Item> checks = ui.settings.check.items();
        ui.background("report", () -> {
            try {
                ui.engine.persistActivity();
                return LogReport.build(ui.engine, checks, STEPS);
            } catch (RuntimeException e) {
                return null;
            }
        }, s -> {
            busy = false;
            if (s == null) {
                ui.flash("Không làm được báo cáo, thử lại sau vài giây");
            } else {
                then.accept(s);
            }
        });
    }

    private void copied(String s) {
        Ui.copyToClipboard(s);
        ui.flash("Đã chép báo cáo, " + HistoryPane.number(s.split("\n").length) + " dòng. Dán vào nơi bạn cần gửi");
    }

    private void save() {
        File f = ui.save(LogPage.name(".md"), "Báo cáo (.md)", "md");
        if (f != null) {
            List<SelfCheck.Item> checks = ui.settings.check.items();
            ui.put(f, () -> LogReport.build(ui.engine, checks, STEPS).getBytes(StandardCharsets.UTF_8), "báo cáo, token đã che");
        }
    }

    private void preview(String s) {
        JTextArea area = new JTextArea(s);
        area.setEditable(false);
        area.setFont(Theme.current().monoSmallFont);
        area.setCaretPosition(0);
        area.getAccessibleContext().setAccessibleName("Nội dung báo cáo");
        JScrollPane at = MainPanel.scroll(area);
        at.setPreferredSize(new java.awt.Dimension(10, Theme.current().scaled(460)));
        at.setMinimumSize(new java.awt.Dimension(10, Theme.current().scaled(160)));
        DialogFrame f = new DialogFrame(ui, "Xem trước báo cáo", "Đúng những gì sẽ được chép hoặc lưu ra file.", 900).shrinks();
        f.fill(at, 0);
        f.right(f.closeButton("Đóng"), Ui.solidPrimary("Chép báo cáo", null, () -> {
            copied(s);
            f.close();
        }));
        f.show();
    }
}
