package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;

import themythofcrawl.app.BurpHistory;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.14: below the messages of an API: "Request, response", the calls in Burp's history and what was replaced. The same in "Bảng API"
 * and under the tree. The two lists are built when they are opened first.
 */
final class CallTabs extends JPanel {
    private static final long serialVersionUID = 1L;
    static final int MESSAGES = 0, HISTORY = 1, OLD = 2;
    private static final String[] CARDS = {"messages", "history", "old"};

    private final transient MainPanel ui;
    final SegmentedToggle toggle = new SegmentedToggle(
            new SegmentedToggle.Option("Request, response", "Nội dung đang lưu trong JCrawl", t -> t.accent, null),
            new SegmentedToggle.Option("Trong Burp history", "Các lần trình duyệt gọi API này trong Proxy history, chọn một bản để thay", t -> t.accent, null),
            new SegmentedToggle.Option("Bản cũ", "Các bản đã bị thay, dùng lại được", t -> t.accent, null));
    final MarkField.Line template = new MarkField.Line();
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private final JPanel bar = new JPanel(new BorderLayout(Theme.SPACE_2, 0)) {
        private static final long serialVersionUID = 1L;

        @Override
        public void updateUI() {
            super.updateUI();
            Theme t = Theme.current();
            setBackground(t.surfaceAlt);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, t.border), BorderFactory.createEmptyBorder(2, 4, 2, 4)));
        }
    };
    HistoryPane history;
    VersionsPane versions;
    private transient ApiGroup api;
    private int turn;

    CallTabs(MainPanel ui, JComponent messages) {
        super(new BorderLayout());
        this.ui = ui;
        toggle.setFixedHeight(22);
        template.setOpaque(false);
        bar.add(toggle, BorderLayout.WEST);
        bar.add(template, BorderLayout.CENTER);
        javax.swing.JButton mark = Ui.button("Đánh dấu {id}", t -> Icons.edit(t.dup.text()),
                "Bôi phần thay đổi trong đường dẫn (session, tên, mã) để các đường dẫn đó là một API", () -> {
                    if (api != null) {
                        MarkDialog.open(ui, java.util.List.of(api));
                    }
                });
        bar.add(mark, BorderLayout.EAST);
        body.add(messages, CARDS[MESSAGES]);
        add(bar, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        toggle.onChange(this::open);
        bar.setVisible(false);
    }

    /** Null = nothing, or something that is no API (a held request): only the messages. EDT. */
    void show(ApiGroup g) {
        boolean other = g != api;
        api = g;
        bar.setVisible(g != null);
        if (g == null) {
            toggle.setSelectedIndex(MESSAGES, false);
            cards.show(body, CARDS[MESSAGES]);
            return;
        }
        if (other) {
            template.template(themythofcrawl.core.Text.stripQuery(g.path()));
        }
        counts();
        template();
        if (history != null) {
            history.show(g);
        }
        if (versions != null) {
            versions.show(g);
        }
    }

    /** Which part of the path changes. Asked for on another thread: it waits while lines are put together. */
    private void template() {
        ApiGroup g = api;
        int mine = ++turn;
        Thread t = new Thread(() -> {
            String now = ui.engine.sameApi().template(g);
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (mine == turn) {
                    template.template(now);
                    template.setToolTipText(now.contains("{") ? "Phần tô tím là phần thay đổi: mọi giá trị ở đó là cùng một API" : null);
                }
            });
        }, "JCrawl-template");
        t.setDaemon(true);
        t.start();
    }

    private void counts() {
        int n = api == null ? -1 : ui.burpHistory.times(api);
        toggle.setOptionText(HISTORY, n <= 0 ? "Trong Burp history" : "Trong Burp history " + n);
        toggle.setOptionText(OLD, "Bản cũ " + VersionsPane.old(api).size());
    }

    void open(int tab) {
        toggle.setSelectedIndex(tab, false);
        if (tab == HISTORY && history == null) {
            history = new HistoryPane(ui);
            history.show(api);
            body.add(history, CARDS[HISTORY]);
        } else if (tab == OLD && versions == null) {
            versions = new VersionsPane(ui);
            versions.show(api);
            body.add(versions, CARDS[OLD]);
        }
        cards.show(body, CARDS[tab]);
        ui.burpHistory.poke();
    }

    /** Burp's history was read again, or the API changed. EDT. */
    void changed() {
        if (api == null) {
            return;
        }
        counts();
        template();
        if (history != null) {
            history.changed();
        }
        if (versions != null && versions.isShowing()) {
            versions.show(api);
        }
    }

    ApiGroup shown() {
        return api;
    }
}
