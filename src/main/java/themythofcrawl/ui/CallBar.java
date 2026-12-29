package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.23: what stands above the messages of the API that is picked, the same in "Theo nhánh" and in "Bảng API": one line with what can be
 * looked at, the API and "Thao tác", which opens a row with everything that can be done with it. The row is closed until it is asked for;
 * whether it is open is remembered, for both places. EDT.
 */
final class CallBar {
    static final String KEY = "tmoc.ui.call.actions";

    /** One thing to look at: "Request, response", "Burp history"... */
    record Part(String name, String tip) {
    }

    static final Part MESSAGES = new Part("Request, response", "Nội dung đang lưu trong JCrawl"),
            HISTORY = new Part("Burp history", "Các lần trình duyệt gọi API này trong Proxy history, chọn một bản để thay"),
            OLD = new Part("Bản cũ", "Các bản đã bị thay, dùng lại được");

    /** What the buttons do. */
    interface Acts {
        void send();

        void save();

        void json();

        void restore();

        /** The roles the buttons are about, the leading one first; empty = the API as a whole. */
        List<RoleResult> roles();

        /** Something about the API was changed here. */
        void after();

        /** The same list as a right click. */
        JPopupMenu all();

        void close();
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final OneRow line = new OneRow(Theme.BAR_CALL), row = new OneRow(Theme.BAR_CALL);
    final SegmentedToggle toggle;
    /** Stands in for {@link #toggle} on a narrow window. */
    final BarButton see = new BarButton("").glyph(Icons::show).before("Xem:");
    final ApiPathLine path;
    final BarButton actions = new BarButton("Thao tác").opens(), x = BarButton.icon(ListSide::x, "Đóng khung chi tiết");
    final BarButton send = new BarButton("Gửi ngay").glyph(Icons::send).look(BarButton.Look.SOLID, t -> t.send), save = new BarButton("Lưu request").glyph(Icons::save),
            json = new BarButton("Định dạng JSON").glyph(Icons::codeBraces), back = new BarButton("Khôi phục").glyph(Icons::undo),
            mark = new BarButton("Đánh dấu {id}").glyph(Icons::edit), gate = new BarButton("Chặn & gửi lại").glyph(Icons::strategyShield).opens(),
            compose = new BarButton("Soạn request").glyph(Icons::workbench), more = new BarButton("Khác");

    private final MainPanel ui;
    private final Part[] parts;
    private final IntConsumer view;
    private final JLabel number = Ui.bold(" ");
    private final Pill method = Pill.badge("GET", t -> t.method("GET"));
    private final JComponent below;
    private ApiGroup api;

    CallBar(MainPanel ui, Acts acts, IntConsumer view, Part... parts) {
        this.ui = ui;
        this.parts = parts;
        this.view = view;
        toggle = new SegmentedToggle(java.util.Arrays.stream(parts).map(p -> new SegmentedToggle.Option(p.name(), p.tip(), t -> t.accent, null))
                .toArray(SegmentedToggle.Option[]::new));
        toggle.setFixedHeight(Theme.CONTROL);
        toggle.onChange(view::accept);
        see.setToolTipText("Đổi phần đang xem của API này");
        see.opens(this::viewMenu);
        path = new ApiPathLine(ui);
        actions.addActionListener(Ui.safe(e -> open(!open())));
        x.setToolTipText("Đóng khung này. Mở lại: bấm thanh mỏng ở đáy trang, bấm hai lần vào một API, hoặc Ctrl+Alt+2");
        x.addActionListener(Ui.safe(e -> acts.close()));

        does(send, "Gửi nội dung đang hiện ở khung Request tới site, gồm cả phần vừa sửa", acts::send);
        does(save, "Giữ request vừa sửa, chưa gửi. Dòng của tài khoản crawl: sửa request gốc, mọi vai trò dựng lại từ đó. Dòng của một vai trò: chỉ vai trò đó", acts::save);
        does(json, "Xuống dòng, thụt lề body JSON của request và tính lại Content-Length", acts::json);
        does(back, "Bỏ phần đã sửa, dùng lại request ban đầu", acts::restore);
        does(mark, "Bôi phần thay đổi trong đường dẫn (session, tên, mã) để các đường dẫn đó là một API", () -> MarkDialog.open(ui, List.of(api)));
        does(gate, "API này: chờ duyệt, giữ lại hay cho đi thẳng, và gửi lại với ID khác", () -> ActionMenus.forApi(ui, api, acts.roles(), acts::after).below(gate));
        does(compose, "Sửa rồi gửi thử bằng một hay nhiều vai trò, tới địa chỉ khác, so các lần gửi, rồi mới lưu",
                () -> ComposerForm.open(panel, ui.engine, api, acts.roles().isEmpty() ? null : acts.roles().get(0), acts::after));
        more.setToolTipText("Mọi việc khác với API này và vai trò đang chọn, như khi bấm chuột phải");
        more.opens(acts::all);
        more.putClientProperty(Reachable.OPENER, (Runnable) () -> open(true));
        for (BarButton b : List.of(see, actions, x)) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }

        line.left(toggle, see, number, method).middle(path).right(actions, x)
                .fold("path", path).foldInto("views", see, toggle).again(path).fold("path again", path).fold("method", method, number)
                .squeeze("see", see);
        row.left(send, save, json, back).right(mark, gate, compose, more)
                .squeeze("right", mark, gate, compose).squeeze("left", save, json, back).squeeze("send", send)
                .fold("in the list", mark, gate, compose);             // the list "Khác" has them
        below = ListPage.framed(row, t -> t.surface);
        panel.add(ListPage.framed(line, t -> t.surfaceAlt), BorderLayout.NORTH);
        panel.add(below, BorderLayout.CENTER);
        ui.callBars.add(this);
        show(null);
    }

    private void does(BarButton b, String tip, Runnable run) {
        b.setToolTipText(tip);
        b.addActionListener(Ui.safe(e -> {
            if (api != null) {
                run.run();
            }
        }));
        b.putClientProperty(Reachable.OPENER, (Runnable) () -> open(true));
    }

    /** The quick search has the buttons of the other place already. */
    CallBar unlisted() {
        for (BarButton b : List.of(send, save, json, back, mark, gate, compose, more)) {
            b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        }
        return this;
    }

    /** Null = nothing is picked. */
    void show(ApiGroup g) {
        api = g;
        number.setText(g == null ? "Chưa chọn API" : Text.apiLabel(g.gid()));
        number.setToolTipText(g == null ? null : g.branch());
        if (g != null) {
            method.setText(g.method());
            method.setToken(t -> t.method(g.method()));
        }
        for (Component c : List.of(toggle, see, method, path, actions)) {
            line.want(c, g != null);
        }
        path.show(g);
        opened();
    }

    /** @param n how many there are of it, 0 = do not say */
    void count(int part, int n) {
        toggle.setOptionText(part, n <= 0 ? parts[part].name() : parts[part].name() + " " + n);
        line.revalidate();
    }

    /** This part is looked at; the buttons about what is typed belong to the messages alone. */
    void look(int part) {
        toggle.setSelectedIndex(part, false);
        see.setText(toggle.optionText(part));
        for (Component c : List.of(save, json, back)) {
            row.want(c, parts[part] == MESSAGES);
        }
        line.revalidate();
    }

    private JPopupMenu viewMenu() {
        ClusterMenu m = ClusterMenu.popup();
        for (int i = 0; i < parts.length; i++) {
            int n = i;
            m.pick(toggle.optionText(i), null, i == toggle.selectedIndex(), () -> view.accept(n)).setToolTipText(parts[i].tip());
        }
        return m.menu();
    }

    // ------------------------------------------------------------------ the row that opens
    boolean open() {
        return "1".equals(ui.uiPrefs.get(KEY));
    }

    void open(boolean on) {
        ui.uiPrefs.set(KEY, on ? "1" : "0");
        new ArrayList<>(ui.callBars).forEach(CallBar::opened);
    }

    private void opened() {
        boolean on = open();
        below.setVisible(on && api != null);
        actions.look(on ? BarButton.Look.TINT : BarButton.Look.PLAIN, on ? t -> t.accent : null);
        actions.setToolTipText((on ? "Đóng" : "Mở") + " hàng nút: gửi, lưu, định dạng JSON, khôi phục, đánh dấu {id}, chặn, soạn request");
        panel.revalidate();
        panel.repaint();
    }
}
