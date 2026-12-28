package themythofcrawl.ui;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JFileChooser;

import themythofcrawl.client.Shared;
import themythofcrawl.client.SharedFile;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.25: how the shared file gets to the client, where it lies, and what it was before. EDT. */
final class ClientFileDialogs {
    private ClientFileDialogs() {
    }

    // ------------------------------------------------------------------ to the client and back
    static void how(ClientPage page) {
        MainPanel ui = page.ui();
        SharedFile file = page.file();
        Shared s = file.state();
        Path at = Path.of(s.path);
        DialogFrame f = new DialogFrame(ui, "Cách gửi file cho khách", at.toString(), 660);
        SegmentedToggle way = new SegmentedToggle("Qua đường dẫn", "Qua mail hay chat");
        boolean online = !Boolean.FALSE.equals(s.online);
        way.setSelectedIndex(online ? 0 : 1, false);
        SidePane.Stack steps = new SidePane.Stack(Theme.SPACE_2);
        Runnable fill = () -> {
            steps.removeAll();
            String[] l = way.selectedIndex() == 0
                    ? new String[] {"Bấm Mở thư mục có file, chuột phải file, chọn Chia sẻ.", "Chọn \"Người bạn chọn\" (chỉ người được chọn), nhập email khách, cho phép chỉnh sửa.",
                        "Gửi đường dẫn đó cho khách một lần. Các lần sau chỉ cần bấm Cập nhật file, đường dẫn vẫn dùng được.", "Khách ghi vào ô vàng. JCrawl tự đọc mỗi phút khi Burp đang mở."}
                    : new String[] {"Bấm Mở thư mục có file, kéo file vào mail hay chat.", "Khách ghi vào ô vàng rồi gửi lại. Khách đổi tên file cũng được.",
                        "Kéo file khách gửi thả vào trang này, hoặc bấm Chọn file khách gửi lại. Khách trả lời file cũ cũng được: câu nào nhận rồi thì JCrawl bỏ qua."};
            int n = 1;
            for (String x : l) {
                steps.add(SidePane.text(n++ + ". " + x, t -> t.baseFont, null));
            }
            if (way.selectedIndex() == 0) {
                steps.add(ClientParts.notice("Chỉ chia sẻ đúng file này, không chia sẻ cả thư mục dự án. OneDrive giữ các bản cũ của file, nên câu đã rút vẫn xem lại được ở đó.", t -> t.warning));
            }
            steps.revalidate();
            steps.repaint();
            f.fit();
        };
        way.onChange(i -> {
            fill.run();
            page.keep(x -> x.online = i == 0);
        });
        f.add(SidePane.titled("Khách trả lời bằng cách nào", SidePane.row(way)), Theme.SPACE_3);
        f.add(steps, Theme.SPACE_4);
        SegmentedToggle each = new SegmentedToggle("Một file dùng mãi", "Mỗi lần một file mới");
        each.setSelectedIndex(s.each ? 1 : 0, false);
        WrappedText about = WrappedText.muted("", 500);
        Runnable say = () -> about.setText(each.selectedIndex() == 0 ? "Lần nào cũng ghi vào đúng file đang dùng, khách chỉ có một file để mở."
                : "Mỗi lần cập nhật tạo thêm một file có số lần ở cuối tên. Câu trả lời ở mọi file đều được nhận.");
        say.run();
        each.onChange(i -> {
            say.run();
            page.keep(x -> x.each = i == 1);
            f.fit();
        });
        f.add(SidePane.titled("Mỗi lần cập nhật", SidePane.row(each)), Theme.SPACE_1);
        f.add(about, 0);
        fill.run();
        f.left(Ui.secondaryBtn("Mở thư mục có file", t -> Icons.folder(t.fg, 14), () -> Ui.open(ui, at.getParent())), Ui.secondaryBtn("Đổi chỗ để file...", t -> Icons.move(t.fg, 14), () -> {
            f.close();
            page.move();
        }), Ui.secondaryBtn("Chọn file khách gửi lại...", t -> Icons.upload(t.fg, 14), () -> {
            f.close();
            page.choose();
        }));
        f.right(f.closeButton("Đóng"));
        f.show();
    }

    /** A folder; null = none was chosen. */
    static Path folder(ClientPage page, String title) {
        JFileChooser c = Ask.fileChooser();
        c.setDialogTitle(title);
        c.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        c.setAcceptAllFileFilterUsed(false);
        return c.showDialog(Ui.ownerWindow(page.panel), "Dùng thư mục này") == JFileChooser.APPROVE_OPTION ? c.getSelectedFile().toPath() : null;
    }

    // ------------------------------------------------------------------ what it was before
    static void versions(ClientPage page) {
        MainPanel ui = page.ui();
        SharedFile file = page.file();
        List<Shared.Update> l = new ArrayList<>(file.state().updates);
        java.util.Collections.reverse(l);
        DialogFrame f = new DialogFrame(ui, "Các lần đã cập nhật file", "Trước mỗi lần ghi, JCrawl cất một bản của file. Chữ khách đã ghi không mất khi quay về bản cũ.", 760);
        TickTable<Integer> t = new TickTable<>("Các lần cập nhật", new String[] {"Lần", "Lúc", "Người ghi", "Trong file"}, new int[] {60, 130, 140, 330}, () -> { });
        t.plain(() -> { });
        t.table.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        java.util.Map<Integer, Shared.Update> by = new java.util.HashMap<>();
        l.forEach(u -> by.put(u.turn(), u));
        t.show(l.stream().map(u -> new TickTable.Row<>(u.turn(), true, List.of(TickTable.Cell.number(String.valueOf(u.turn())), TickTable.Cell.of(when(u.at())), TickTable.Cell.of(u.by()),
                TickTable.Cell.of(u.asked() + " câu đang hỏi" + (u.fresh() > 0 ? ", " + u.fresh() + " câu mới" : "") + (u.over() > 0 ? ", " + u.over() + " câu đã xong" : "")
                        + (u.turn() == file.state().turn ? " (đang dùng)" : ""))))).toList());
        f.fill(MainPanel.scroll(t.table), 0);
        java.util.function.Supplier<Shared.Update> picked = () -> t.picked().isEmpty() ? null : by.get(t.picked().get(0));
        JButton open = Ui.secondaryBtn("Mở file trước lần này", x -> Icons.excel(x.fg, 14), () -> {
            Shared.Update u = picked.get();
            if (u == null) {
                f.wrong("Chọn một dòng trong bảng trước.");
                return;
            }
            Path p = file.kept(u);
            if (p == null) {
                f.wrong(u.turn() == 1 ? "Lần đầu tiên thì trước đó chưa có file." : "Bản này không còn được cất nữa.");
            } else {
                Ui.open(ui, p);
            }
        });
        JButton back = Ui.solidPrimary("Quay về bản này...", x -> Icons.undo(x.accent.onSolid(), 14), () -> {
            Shared.Update u = picked.get();
            if (u == null) {
                f.wrong("Chọn một dòng trong bảng trước.");
                return;
            }
            String asked = file.asked(u.turn());
            if (asked == null) {
                f.wrong("Bản này không còn được cất nữa.");
                return;
            }
            if (u.turn() == file.state().turn) {
                f.wrong("Đây là bản đang dùng.");
                return;
            }
            f.close();
            page.goBack(u, asked);
        });
        if (!l.isEmpty()) {
            t.table.setRowSelectionInterval(0, 0);
        }
        f.left(open);
        f.right(f.closeButton("Đóng"), back);
        f.show();
    }

    /** "hôm nay 14:05", "27/12 09:10". */
    static String when(long ms) {
        if (ms <= 0) {
            return "chưa có";
        }
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault());
        boolean today = t.toLocalDate().equals(java.time.LocalDate.now());
        return (today ? "hôm nay " : "") + java.time.format.DateTimeFormatter.ofPattern(today ? "HH:mm" : "dd/MM HH:mm").format(t);
    }
}
