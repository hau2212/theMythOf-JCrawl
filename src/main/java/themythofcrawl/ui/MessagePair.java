package themythofcrawl.ui;

import java.awt.Dimension;
import java.util.function.Function;

import javax.swing.JLabel;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ApiLook;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.RoleResult;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/** V_16.23: a request that can be changed beside its response, each under a line that says whose it is and what came back. The same everywhere. */
final class MessagePair {
    /** Gives way when there is no room; the whole of it is in the tooltip. */
    private static final class Words extends JLabel implements OneRow.Elastic {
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

        /** Enough of it to say something; with less the buttons beside it do without their words. */
        @Override
        public int leastWidth() {
            return Math.min(getPreferredSize().width, Theme.current().scaled(110));
        }

        @Override
        public int bestWidth() {
            return getPreferredSize().width;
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
    /** V_16.24: which of the two is seen, and how large. */
    final TwoSides panel;
    private final Words asked = new Words(), code = new Words(), got = new Words(), back = new Words();
    private final boolean typed;
    private final OneRow ask = new OneRow(TwoSides.ROW), answer = new OneRow(TwoSides.ROW);

    /** The request can be typed in. */
    MessagePair(MainPanel ui, String look) {
        this(ui, look, true);
    }

    MessagePair(MainPanel ui, String look, boolean typed) {
        this.typed = typed;
        req = new TypedViewer(ui.host.requestViewer(typed));
        resp = ui.host.responseViewer();
        JLabel request = Ui.bold("Request"), response = Ui.bold("Response");
        back.ink(t -> t.muted, false);
        ask.left(request).middle(asked).right(back);
        answer.left(response, code).middle(got);
        panel = new TwoSides(ui.pairLook(look), ask, req.component(), answer, resp.component());
        panel.onSeen(this::code);
        ask.squeeze("tools", panel.which).fold("words", asked, back).fold("name", request).fold("way", panel.turn, panel.zoom);
        answer.squeeze("tools", panel.which).fold("words", got).fold("name", response).fold("way", panel.turn, panel.zoom);
        say("", null, "");
    }

    /** What came back is said above the request too while nothing else says it. */
    private void code() {
        boolean on = panel.shown() == PairLook.Show.REQUEST && !code.getText().isBlank();
        back.say(on ? "Response " + code.getText() : "");
        ask.want(back, on);
    }

    void clear() {
        req.show(null, new byte[0]);
        resp.show(null, new byte[0]);
        say("", null, "");
    }

    /** What this role sent and got back, as it is kept. */
    void about(ApiGroup g, RoleResult r) {
        asked.say(g.bare() && r.original() ? Engine.NO_REQUEST : (r.original() ? "lúc crawl" : "của " + r.roleName()) + (typed ? ", sửa ở đây được" : ""));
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
            back.ink(t -> t.statusColor(status), true);
        }
        got.say(response);
        code();
    }

    String said() {
        return code.getText() + " " + got.getText();
    }
}
