package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.GridBagLayout;

import javax.swing.JComponent;
import javax.swing.JPanel;

import themythofcrawl.core.ProxyInterceptQueue.PendingRequest;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.EmptyState;
import themythofcrawl.ui.kit.SegmentedToggle;

/**
 * V_16.14: under the APIs of "Theo nhánh", the API that is picked: its messages, its calls in Burp's history and what was replaced. The two
 * lists are built when they are opened first. V_16.23: the lines above them are the ones of "Bảng API" ({@link CallBar}, {@link HeldBar}).
 */
final class CallTabs extends JPanel {
    private static final long serialVersionUID = 1L;
    static final int MESSAGES = 0, HISTORY = 1, OLD = 2;
    private static final String[] CARDS = {"messages", "history", "old"};
    private static final String NONE = "none";

    private final transient MainPanel ui;
    final transient CallBar bar;
    final transient HeldBar heldBar;
    final SegmentedToggle toggle;
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    HistoryPane history;
    VersionsPane versions;
    private transient ApiGroup api;
    private transient java.util.function.IntConsumer onTab = i -> { };

    CallTabs(MainPanel ui, JComponent messages, CallBar.Acts acts, HeldBar heldBar) {
        super(new BorderLayout());
        this.ui = ui;
        this.heldBar = heldBar;
        bar = new CallBar(ui, acts, this::open, CallBar.MESSAGES, CallBar.HISTORY, CallBar.OLD);
        toggle = bar.toggle;
        bar.look(MESSAGES);
        JPanel none = new JPanel(new GridBagLayout());
        none.add(new EmptyState(t -> Icons.api(t.muted, 26), "Bấm một API ở trên",
                "Ở đây hiện request, response của API hoặc của từng vai trò, và các lần gọi trong Burp history. Sửa và gửi lại được ngay tại chỗ."));
        body.add(none, NONE);
        body.add(messages, CARDS[MESSAGES]);
        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(bar.panel, BorderLayout.NORTH);
        north.add(heldBar.panel, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        heldBar.panel.setVisible(false);
    }

    /** V_16.24: told which part is looked at now. */
    void onTab(java.util.function.IntConsumer c) {
        onTab = c;
    }

    /** Null = nothing is picked. EDT. */
    void show(ApiGroup g) {
        api = g;
        heldBar.panel.setVisible(false);
        bar.panel.setVisible(true);
        bar.show(g);
        if (g == null) {
            bar.look(MESSAGES);
            cards.show(body, NONE);
            return;
        }
        counts();
        cards.show(body, CARDS[toggle.selectedIndex()]);
        if (history != null) {
            history.show(g);
        }
        if (versions != null) {
            versions.show(g);
        }
    }

    /** A request that is held is no API yet: only its messages, and what is decided about it. */
    void held(PendingRequest pr) {
        api = null;
        bar.look(MESSAGES);
        bar.panel.setVisible(false);
        heldBar.show(pr);
        heldBar.panel.setVisible(true);
        cards.show(body, CARDS[MESSAGES]);
    }

    private void counts() {
        bar.count(HISTORY, api == null ? -1 : ui.burpHistory.times(api));
        bar.count(OLD, api == null ? 0 : VersionsPane.old(api).size());
    }

    void open(int tab) {
        bar.look(tab);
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
        onTab.accept(tab);
        ui.burpHistory.poke();
    }

    /** Burp's history was read again, or the API changed. EDT. */
    void changed() {
        if (api == null) {
            return;
        }
        counts();
        bar.path.changed();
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
