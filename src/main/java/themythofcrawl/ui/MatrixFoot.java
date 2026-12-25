package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.core.AccessLook;
import themythofcrawl.core.AccessMatrix;
import themythofcrawl.core.AccessMatrix.Verdict;
import themythofcrawl.core.ApiLook;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.21, below the matrix: why the picked cell says what it says, what to do about it, and the numbers of the whole. EDT. */
final class MatrixFoot {
    interface Does {
        void compare();

        void open();

        void mark();

        void send();
    }

    final JPanel panel = new JPanel(new BorderLayout());
    final Pill chip = Pill.badge(" ", t -> t.neutral);
    final JLabel who = Ui.bold(" ");
    final Pill method = Pill.badge(" ", t -> t.neutral);
    final ApiPathLine path;
    final WrappedText why = new WrappedText("", t -> t.baseFont, t -> t.fg, 700);
    final JLabel total = Ui.muted(" ");
    final BarButton open = new BarButton("So với lúc crawl").glyph(Icons::compare);
    final BarButton mark = new BarButton("Đánh dấu lỗi...").glyph(Icons::alertMark);
    final BarButton send = new BarButton("Gửi lại").glyph(Icons::send).look(BarButton.Look.TINT, t -> t.send);
    private final OneRow head = new OneRow(40);
    private final JPanel said = new JPanel(new BorderLayout());
    private boolean compares;

    MatrixFoot(MainPanel ui, Does does) {
        path = new ApiPathLine(ui);
        open.addActionListener(Ui.safe(e -> {
            if (compares) {
                does.compare();
            } else {
                does.open();
            }
        }));
        mark.setToolTipText("Ghi lỗi cho API và vai trò này, loại lỗi và bằng chứng điền sẵn");
        mark.addActionListener(Ui.safe(e -> does.mark()));
        send.addActionListener(Ui.safe(e -> does.send()));
        head.left(chip, who, method).middle(path).right(open, mark, send).squeeze("open", open, mark).squeeze("send", send);
        JPanel words = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getPreferredSize() {                    // always two lines, so the table does not move from cell to cell
                return new Dimension(100, why.getFontMetrics(why.getFont()).getHeight() * 2 + Theme.SPACE_2);
            }
        };
        words.setOpaque(false);
        words.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_3, 0, Theme.SPACE_3));
        words.add(why);
        said.setOpaque(false);
        said.add(head, BorderLayout.NORTH);
        said.add(words, BorderLayout.CENTER);
        JPanel low = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getPreferredSize() {
                return new Dimension(100, Theme.current().scaled(30));
            }
        };
        low.setOpaque(false);
        low.setBorder(BorderFactory.createEmptyBorder(0, Theme.SPACE_3, 0, Theme.SPACE_3));
        low.add(total);
        panel.add(edged(said, t -> t.surfaceAlt), BorderLayout.CENTER);
        panel.add(edged(low, t -> t.surface), BorderLayout.SOUTH);
        none();
    }

    /** A line above it. */
    private static JPanel edged(JPanel in, java.util.function.Function<Theme, java.awt.Color> ground) {
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                Theme t = Theme.current();
                setBackground(ground.apply(t));
                setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, t.border));
            }
        };
        p.add(in);
        return p;
    }

    void total(String text) {
        total.setText(text.isEmpty() ? " " : text);
        total.setToolTipText(text.isEmpty() ? null : text);
    }

    void wrong(String text) {
        total("Không tính được ma trận: " + text);
    }

    void none() {
        said.getParent().setVisible(false);
    }

    void many(int n) {
        said.getParent().setVisible(true);
        chip.setVisible(false);
        head.want(chip, false);
        head.want(method, false);
        head.want(send, false);
        head.want(mark, false);
        head.want(open, false);
        path.show(null);
        who.setText("Đang chọn " + n + " API");
        why.setText("Bấm Thao tác hoặc chuột phải để gửi, đẩy lên server hoặc chuyển nhánh cả " + n + " API.");
    }

    /** {@code role} null = the row as a whole; {@code ruled}: its branch has a rule about who may use it. */
    void show(AccessMatrix.Row r, String role, boolean ruled) {
        ApiGroup g = r.group();
        AccessMatrix.Cell c = role == null ? null : r.cells().get(role);
        said.getParent().setVisible(true);
        head.want(chip, true);
        head.want(method, true);
        head.want(open, true);
        head.want(mark, true);
        chip.setVisible(true);
        method.setText(g.method());
        method.setToken(t -> t.method(g.method()));
        path.show(g);
        if (role == null) {
            chip.setText(Text.apiLabel(g.gid()));
            chip.setToken(t -> t.neutral);
            head.want(who, false);
            why.setText(ApiLook.words(g) + ". " + AccessLook.seen(g));
        } else {
            var tone = MatrixPage.tone(c);
            chip.setText(AccessLook.said(c));
            chip.setToken(tone == null ? t -> t.neutral : tone);
            head.want(who, true);
            who.setText(role);
            why.setText(AccessLook.why(c, ruled) + " " + AccessLook.seen(g));
        }
        compares = c != null && c.status() != null && c.verdict() != Verdict.ERROR;
        open.setText(compares ? "So với lúc crawl" : "Mở API");
        open.glyph(compares ? Icons::compare : Icons::api);
        open.setToolTipText(compares ? "Mở API này, hai response nằm cạnh nhau" : "Mở API này trong Bảng API (Enter)");
        head.want(send, c != null);
        send.setText((c != null && c.verdict() == Verdict.NOT_SENT ? "Gửi bằng " : "Gửi lại bằng ") + Text.cut(Text.nz(role), 24));
        send.setToolTipText("Gửi API này tới site bằng vai trò " + role);
        head.revalidate();
        head.repaint();
    }

    boolean shown() {
        return said.getParent().isVisible();
    }
}
