package themythofcrawl.ui;

import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;

import themythofcrawl.project.ClientRound;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.Questions;
import themythofcrawl.project.RoundAnswers;
import themythofcrawl.project.SheetDef;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: the dialogs of the page Khách hàng. EDT. */
final class ClientDialogs {
    private ClientDialogs() {
    }

    // ------------------------------------------------------------------ the file for the client
    static void make(MainPanel ui, int number, List<Questions.Ask> asks, Consumer<ClientRound.Sent> done) {
        ProjectService ps = ui.project;
        DialogFrame f = new DialogFrame(ui, "Tạo file gửi khách, vòng " + number, asks.size() + " câu sẽ nằm trong file. Lời nội bộ và ghi chú của nhóm không có trong file. File chưa được gửi đi đâu cả.", 820);
        ProjectData[] data = new ProjectData[1];
        ProjectDialogs.ExportForm[] form = new ProjectDialogs.ExportForm[1];
        JButton go = Ui.solidPrimary("Tạo file", t -> Icons.document(t.accent.onSolid(), 14), () -> {
            List<SheetDef> sheets = form[0].chosenSheets();
            if (sheets.stream().noneMatch(s -> s.type() == SheetDef.Type.QA || s.type() == SheetDef.Type.QA_DETAIL)) {
                f.wrong("Chọn sheet Q&A hoặc Chi tiết Q&A để khách có chỗ trả lời.");
                return;
            }
            List<String> letters = new ArrayList<>(new LinkedHashSet<>(form[0].chosenLetters(ps, data[0])));
            asks.stream().map(Questions.Ask::letter).filter(l -> !letters.contains(l)).distinct().forEach(letters::add);
            String profile = String.valueOf(form[0].profile().getSelectedItem());
            String typed = form[0].file().getText().strip();
            String name = ProjectStore.safe(typed.isEmpty() ? "HoiDap_vong" + number : typed.replaceAll("(?i)\\.xlsx$", "")) + ".xlsx";
            boolean pictures = form[0].images().isSelected();
            int px = form[0].px();
            List<String> ids = asks.stream().map(a -> a.item().id()).toList();
            f.work("Đang tạo file", () -> {
                var sync = ps.sync();
                ProjectWorkbook.Options o = new ProjectWorkbook.Options(letters, profile, pictures, px, true, List.of(), sync == null ? null : sync::remoteImage, ps.config().name).only(ids);
                ClientRound.Sent s = ClientRound.send(ps.store(), ProjectWorkbook.xlsx(data[0], sheets, o), name, ps.me(), Map.of("letters", letters, "profile", profile, "qa", ids));
                return new Object[] {s, ps.lockNumbers("đã gửi khách hàng")};
            }, r -> {
                f.close();
                ClientRound.Sent s = (ClientRound.Sent) r[0];
                done.accept(s);
                ui.flash("Đã tạo " + s.shared().getFileName() + (Boolean.TRUE.equals(r[1]) ? ". STT đã khóa để số trong file không đổi" : ""));
            });
        });
        go.setEnabled(false);
        f.right(f.closeButton("Hủy"), go);
        f.look("Đang đọc dự án", () -> {
            ProjectData d = ps.buildNow();
            if (d == null) {
                throw new IllegalStateException("Workspace này chưa lưu trên đĩa.");
            }
            return d;
        }, d -> {
            data[0] = d;
            form[0] = ProjectDialogs.exportForm(ui, d, true, "HoiDap_vong" + number + ".xlsx");
            form[0].perAccount().setVisible(false);
            form[0].panel().setOpaque(false);
            f.fill(form[0].panel(), 0);
            f.say("", null);
            go.setEnabled(true);
            f.fit();
        });
        f.show();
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
        javax.swing.JList<RoundAnswers.Line> list = new javax.swing.JList<>(m);
        list.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(8);
        list.setFixedCellHeight(Theme.current().scaled(30));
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
