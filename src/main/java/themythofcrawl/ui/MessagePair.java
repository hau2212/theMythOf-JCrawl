package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/** V_16.23: a request that can be changed beside its response, each under a line that says whose it is and what came back. The same everywhere. */
final class MessagePair {
    private static final int LINE = 28;

    /** Gives way when there is no room; the whole of it is in the tooltip. */
    private static final class Words extends JLabel {
        private static final long serialVersionUID = 1L;
        private transient Function<Theme, java.awt.Color> ink = t -> t.muted;
        private boolean bold;

        Words() {
            super(" ");
            updateUI();
        }

        void ink(Function<Theme, java.awt.Color> colour, boolean strong) {
            ink = colour;
            bold = strong;
            updateUI();
        }

        void say(String s) {
            setText(s == null || s.isEmpty() ? " " : s);
            setToolTipText(s == null || s.isBlank() ? null : s);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(0, super.getMinimumSize().height);
        }

        @Override
        public void updateUI() {
            super.updateUI();
            if (ink != null) {
                setFont(bold ? Theme.current().boldFont : Theme.current().baseFont);
                setForeground(ink.apply(Theme.current()));
            }
        }
    }

    final TypedViewer req;
    final UiHost.Viewer resp;
    final JSplitPane panel;
    private final Words asked = new Words(), code = new Words(), got = new Words();
    private final OneRow answer = new OneRow(LINE);

    MessagePair(MainPanel ui) {
        req = new TypedViewer(ui.host.requestViewer(true));
        resp = ui.host.responseViewer();
        OneRow ask = new OneRow(LINE);
        ask.left(Ui.bold("Request")).middle(asked);
        answer.left(Ui.bold("Response"), code).middle(got);
        panel = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, side(ask, req.component()), side(answer, resp.component()));
        panel.setResizeWeight(0.5);
        panel.setBorder(BorderFactory.createEmptyBorder());
        say("", null, "");
    }

    private static JComponent side(OneRow bar, Component viewer) {
        JPanel p = new JPanel(new BorderLayout());
        p.add(ListPage.framed(bar, t -> t.surface), BorderLayout.NORTH);
        p.add(viewer, BorderLayout.CENTER);
        p.setMinimumSize(new Dimension(Theme.current().scaled(120), 0));
        p.setPreferredSize(new Dimension(Theme.current().scaled(300), 0));
        return p;
    }

    void clear() {
        req.show(null, new byte[0]);
        resp.show(null, new byte[0]);
        say("", null, "");
    }

    /** What this role sent and got back, as it is kept. */
    void about(ApiGroup g, RoleResult r) {
        asked.say(g.bare() && r.original() ? Engine.NO_REQUEST : (r.original() ? "lúc crawl" : "của " + r.roleName()) + ", sửa ở đây được");
        answer(r.status(), (r.editedSince() ? "Request vừa sửa, chưa gửi. Lần gửi trước: " : "") + ApiLook.verdict(g, r)
                + (r.length() == null ? "" : ", " + HistoryPane.number(r.length()) + " byte")
                + (r.elapsedMs() == null || r.elapsedMs() <= 0 ? "" : ", " + HistoryPane.number((int) Math.min(Integer.MAX_VALUE, r.elapsedMs())) + " ms"));
    }

    void say(String request, Integer status, String response) {
        asked.say(request);
        answer(status, response);
    }

    void answer(Integer status, String response) {
        answer.want(code, status != null);
        code.setText(status == null ? "" : String.valueOf(status));
        if (status != null) {
            code.ink(t -> t.statusColor(status), true);
        }
        got.say(response);
    }

    String said() {
        return code.getText() + " " + got.getText();
    }
}
