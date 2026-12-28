package themythofcrawl.ui;

import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;

import themythofcrawl.project.ClientRound;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.RoundAnswers;
import themythofcrawl.ui.kit.ThemedList;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: the dialogs of the page Khách hàng. EDT. */
final class ClientDialogs {
    private ClientDialogs() {
    }

    static void how(MainPanel ui, RoundAnswers r) {
        DialogFrame f = new DialogFrame(ui, "Cách gửi file cho khách", r.title() + ", file nằm trong thư mục " + ClientRound.SHARED + " của vòng.", 620);
        String[][] ways = {
                {"Gửi qua mail hay chat", "Gửi file trong thư mục " + ClientRound.SHARED + ". Khách ghi vào cột \"" + ProjectWorkbook.ANSWER_HEADER
                        + "\" rồi gửi lại. Khách đổi tên file cũng được, JCrawl vẫn nhận ra vòng. Kéo file đó thả vào trang này."},
                {"Chia sẻ qua OneDrive", "Khi thư mục dự án nằm trong OneDrive: chuột phải file, chọn Chia sẻ, nhập email khách, cho phép chỉnh sửa. Khách ghi thẳng vào file, "
                        + "JCrawl tự kiểm mỗi phút và báo khi có trả lời."},
                {"Chỉ chia sẻ đúng file này", "Không chia sẻ cả thư mục dự án. Nên đặt ngày hết hạn cho đường dẫn."}};
        for (String[] w : ways) {
            SidePane.Stack s = new SidePane.Stack();
            s.add(Ui.bold(w[0]));
            s.add(SidePane.text(w[1], t -> t.baseFont, null));
            f.add(s, Theme.SPACE_3);
        }
        f.left(Ui.secondaryBtn("Mở thư mục có file", t -> Icons.folder(t.fg, 14), () -> Ui.open(ui, r.round.resolve(ClientRound.SHARED))));
        f.right(f.closeButton("Đóng"));
        f.show();
    }

    // ------------------------------------------------------------------ answers
    static void askAgain(MainPanel ui, String title, RoundAnswers.Line l, Consumer<String> done) {
        DialogFrame f = new DialogFrame(ui, title + ": khách hỏi lại", "Cả hai lời đều vào phần Trao đổi mà khách thấy. Câu này đi cùng vòng sau.", 620);
        f.add(SidePane.titled("Câu đã hỏi", SidePane.text(l.question(), t -> t.baseFont, null)), Theme.SPACE_3);
        f.add(SidePane.titled("Khách viết", SidePane.text(l.answer(), t -> t.baseFont, null)), Theme.SPACE_3);
        SidePane.Area reply = new SidePane.Area(4);
        reply.getAccessibleContext().setAccessibleName("Trả lời khách");
        WindowHabits.draft(reply, "again:" + l.id());
        f.add(SidePane.titled("Trả lời khách, hỏi lại cho rõ", reply.box()), 0);
        JButton go = Ui.solidPrimary("Đưa vào vòng sau", t -> Icons.check(t.accent.onSolid()), () -> {
            if (reply.getText().isBlank()) {
                f.wrong("Viết câu trả lời cho khách trước đã.");
                reply.requestFocusInWindow();
                return;
            }
            WindowHabits.saved("again:" + l.id());
            f.close();
            done.accept(reply.getText());
        });
        Ui.key(reply, "ctrl ENTER", go::doClick);
        f.right(f.closeButton("Hủy"), go);
        f.show();
    }

    /** Which question an answer belongs to; {@code done} gets null for "none of them". */
    static void which(MainPanel ui, ClientPage page, RoundAnswers r, RoundAnswers.Lost l, String now, Consumer<String> done) {
        DialogFrame f = new DialogFrame(ui, "Câu trả lời này của câu nào", "Dòng " + l.row() + ", sheet " + l.sheet() + (l.question().isEmpty() ? "" : ". Khách để câu hỏi là: " + l.question()), 720);
        f.add(SidePane.titled("Khách viết", SidePane.text(l.answer(), t -> t.baseFont, null)), Theme.SPACE_3);
        javax.swing.DefaultListModel<RoundAnswers.Line> m = new javax.swing.DefaultListModel<>();
        r.lines.stream().sorted(java.util.Comparator.comparingInt((RoundAnswers.Line x) -> x.id().equals(l.near()) ? 0 : x.waits() || x.taken() ? 2 : 1)).forEach(m::addElement);
        ThemedList<RoundAnswers.Line> list = new ThemedList<>(m);
        list.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(8);
        list.rowHeight(Theme.current().scaled(30));
        list.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> of, Object v, int i, boolean on, boolean focus) {
                RoundAnswers.Line x = (RoundAnswers.Line) v;
                super.getListCellRendererComponent(of, page.said(x) + (x.waits() || x.taken() ? " (đã có câu trả lời)" : ""), i, on, focus);
                setBorder(javax.swing.BorderFactory.createEmptyBorder(0, Theme.SPACE_2, 0, Theme.SPACE_2));
                return this;
            }
        });
        String start = now == null ? l.near() : now;
        for (int i = 0; i < m.size(); i++) {
            if (m.get(i).id().equals(start)) {
                list.setSelectedIndex(i);
            }
        }
        f.fill(MainPanel.scroll(list), 0);
        JButton go = Ui.solidPrimary("Chọn câu này", t -> Icons.check(t.accent.onSolid()), () -> {
            if (list.getSelectedValue() == null) {
                f.wrong("Chọn một câu trong danh sách.");
                return;
            }
            f.close();
            done.accept(list.getSelectedValue().id());
        });
        Ui.onDoubleClick(list, go::doClick);
        if (now != null) {
            f.left(Ui.secondaryBtn("Để lại chưa chọn", null, () -> {
                f.close();
                done.accept(null);
            }));
        }
        f.right(f.closeButton("Hủy"), go);
        f.show();
    }

    static void picture(MainPanel ui, byte[] image) {
        DialogFrame f = new DialogFrame(ui, "Ảnh khách dán vào file", "", 860);
        f.right(f.closeButton("Đóng"));
        Theme t = Theme.current();
        f.look("Đang đọc ảnh", () -> java.util.Optional.ofNullable(QaPictures.shrink(QaPictures.decode(image), t.scaled(810), t.scaled(480))), i -> {
            BufferedImage b = i.orElse(null);
            JLabel l = b == null ? new JLabel("Không đọc được ảnh này") : new JLabel(new ImageIcon(b));
            l.setMinimumSize(new Dimension(10, 10));
            f.fill(l, 0);
            f.say("", null);
            f.fit();
        });
        f.show();
    }
}
