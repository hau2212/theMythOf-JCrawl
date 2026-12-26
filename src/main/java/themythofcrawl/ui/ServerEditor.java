package themythofcrawl.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

import themythofcrawl.core.Text;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.WriteLog;
import themythofcrawl.server.WriteLog.Want;

/**
 * V_13.9: changes NAME / NOTE / OWNER of lines on the tracking server. Every write is confirmed first, looked at again on the server just
 * before it is written, logged, and can be undone. Only these three fields; never anything else (see TrackingClient.WRITABLE).
 * V_16.17: {@link ServerWrites} does the writing, {@link ServerDialogs} the asking.
 */
final class ServerEditor {
    static final List<String> FIELDS = List.of("name", "note", "owner");
    static final Map<String, String> FIELD_LABEL = Map.of("name", "Tên", "note", "Ghi chú", "owner", "Người làm");

    private ServerEditor() {
    }

    // ------------------------------------------------------------------ helpers
    /** It is somebody else's: they are named as its owner, or nobody is and they pushed it (the write asks with a warning). */
    static boolean othersItem(MainPanel ui, ServerItem i) {
        return othersItem(ui.tracking.config().myServerUser(), i);
    }

    static boolean othersItem(String me, ServerItem i) {
        if (Text.blank(me)) {
            return false;
        }
        String whose = Text.blank(i.owner()) ? Text.nz(i.user()).trim() : i.owner().trim();
        return !whose.isEmpty() && !whose.equalsIgnoreCase(me.trim());
    }

    // ------------------------------------------------------------------ writing
    /** "Ghi tên", "Sửa ghi chú", "Ghi tên, người làm": what a write is called in the log and while it runs. */
    static String what(List<Want> wants) {
        List<String> f = FIELDS.stream().filter(k -> wants.stream().anyMatch(w -> w.to().containsKey(k))).map(k -> FIELD_LABEL.get(k).toLowerCase(java.util.Locale.ROOT)).toList();
        return (f.equals(List.of("ghi chú")) ? "Sửa " : "Ghi ") + String.join(", ", f);
    }

    /** Shows every line first; the ones that stay ticked are written. {@code at}: the round they were shown from. */
    static void ask(MainPanel ui, String title, String what, String at, List<Want> wants, String takesBack) {
        ask(ui, title, what, at, wants, takesBack, null);
    }

    /** V_16.21: {@code closed} hears that the window is gone, whatever was answered. Null = there is nothing to ask, or something is being written. */
    static DialogFrame ask(MainPanel ui, String title, String what, String at, List<Want> wants, String takesBack, Runnable closed) {
        if (wants.isEmpty() || busy(ui)) {
            return null;
        }
        Map<String, ServerItem> by = new HashMap<>();
        ui.tracking.items().forEach(i -> by.put(i.id(), i));
        DialogFrame f = new ServerDialogs.Confirm(ui, title, "Server theo dõi, round " + ui.tracking.config().round(), wants, by, l -> write(ui, what, at, l, takesBack)).frame;
        f.onClose(closed);
        f.show();
        return f;
    }

    static boolean busy(MainPanel ui) {
        if (ui.tracking.writes.running() == null) {
            return false;
        }
        ui.flash("Đang có một lần ghi chưa xong. Đợi xong hoặc bấm Dừng ở trang Server");
        return true;
    }

    /** After the user said yes. */
    static void write(MainPanel ui, String what, String at, List<Want> wants, String takesBack) {
        if (!at.equals(ui.tracking.place())) {
            ui.flash(TrackingService.MOVED + " nên chưa ghi gì");
        } else if (!ui.tracking.writes.start(what, at, wants, takesBack, ui.server::ended)) {
            busy(ui);
        }
    }

    // ------------------------------------------------------------------ many names at once
    static void nameMany(MainPanel ui, List<ServerItem> items) {
        if (items == null || items.isEmpty()) {
            ui.flash(ui.tracking.items().isEmpty() ? "Chưa lấy round nào từ server" : "Bôi các dòng cần đặt tên trước");
            return;
        }
        if (busy(ui)) {
            return;
        }
        ServerFacts.From all = ServerFacts.from(ui);
        ServerFacts.From from = new ServerFacts.From(all.place(), List.copyOf(items), all.result(), null, Map.of(), all.styles(), all.owners(), all.engine());
        ui.background("server-names", () -> ServerFacts.of(from), f -> names(ui, f.place, f.rows));
    }

    static void names(MainPanel ui, String at, List<ServerFacts.Row> rows) {
        if (!at.equals(ui.tracking.place()) || busy(ui)) {
            return;
        }
        new ServerDialogs.Names(ui, rows, l -> write(ui, "Đặt tên theo nhánh", at, l, "")).frame.show();
    }

    // ------------------------------------------------------------------ undo
    /** The newest write on this round that is still there. */
    static void undoLast(MainPanel ui) {
        WriteLog.Batch b = ui.tracking.writes.log().last(ui.tracking.place());
        if (b == null) {
            ui.flash("Chưa ghi gì lên round này để hoàn tác");
            return;
        }
        undo(ui, b);
    }

    /** All of it at once; lines somebody else changed since stay as they are. */
    static void undo(MainPanel ui, WriteLog.Batch b) {
        List<Want> l = ui.tracking.writes.log().back(b);
        String when = CompareLine.when(b.at());
        ask(ui, "Hoàn tác: " + b.what(), "Hoàn tác lần ghi " + when, ui.tracking.place(), l, b.id());
    }

    // ------------------------------------------------------------------ name styles
    static void manageStyles(MainPanel ui) {
        manageStyles(ui, () -> { });
    }

    static void manageStyles(MainPanel ui, Runnable saved) {
        List<NameStyle> all = new ArrayList<>(ui.tracking.nameStyles());
        String sample = "Toppage > Knowledge Base > button \"Copy to bid\"";
        JTextField label = new JTextField("Kiểu của tôi", 24);
        JTextField sep = new JTextField(" > ", 6);
        JTextField rootFrom = new JTextField("Toppage", 12);
        JTextField rootTo = new JTextField("Home Page", 12);
        JTextField last = new JTextField("0", 4);
        JTextArea repl = new JTextArea("button => Click button\n", 4, 30);
        JTextField prefix = new JTextField("", 14);
        JTextField suffix = new JTextField("", 14);
        JTextField max = new JTextField("0", 5);
        JLabel preview = Ui.bold(" ");
        Runnable[] build = new Runnable[1];
        NameStyle[] cur = new NameStyle[1];
        build[0] = () -> {
            List<String[]> rs = new ArrayList<>();
            for (String line : repl.getText().split("\n")) {
                int at = line.indexOf("=>");
                if (at > 0) {
                    rs.add(new String[] {line.substring(0, at).trim(), line.substring(at + 2).trim()});
                }
            }
            cur[0] = new NameStyle("custom-" + Math.abs(label.getText().trim().hashCode()), label.getText(), sep.getText(),
                    rootFrom.getText(), rootTo.getText(), num(last), rs, prefix.getText(), suffix.getText(), num(max));
            preview.setText(cur[0].apply(sample, Map.of("method", "GET", "stt", "17", "account", "staff")));
        };
        javax.swing.event.DocumentListener dl = new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                build[0].run();
            }

            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                build[0].run();
            }

            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                build[0].run();
            }
        };
        for (javax.swing.text.JTextComponent c : new javax.swing.text.JTextComponent[] {label, sep, rootFrom, rootTo, last, repl, prefix, suffix, max}) {
            c.getDocument().addDocumentListener(dl);
        }
        build[0].run();
        TrackingDialog.Form f = new TrackingDialog.Form();
        f.row("Tên kiểu", label, null);
        f.row("Dấu nối giữa các cấp", sep, null);
        f.row("Đổi cấp đầu từ", rootFrom, null);
        f.row("Thành", rootTo, "Để trống là bỏ cấp đầu.");
        f.row("Chỉ giữ mấy cấp cuối", last, "0 là giữ hết.");
        f.row("Đổi chữ", new JScrollPane(repl), "Mỗi dòng một cách đổi, viết như dòng mẫu.");
        f.row("Chữ phía trước", prefix, "Dùng được {method}, {stt}, {account}, {leaf}.");
        f.row("Chữ phía sau", suffix, null);
        f.row("Dài nhiều nhất", max, "0 là không giới hạn.");
        f.section("Xem thử");
        f.row("Nhánh", new JLabel(sample), null);
        f.row("Tên trên server", preview, null);
        f.end();
        DialogFrame d = new DialogFrame(ui, "Thêm kiểu tên", "Kiểu tên quyết định tên của API trên server được ghép từ nhánh ra sao.", 620);
        d.add(themythofcrawl.ui.kit.WrappedText.muted("Đang có: " + String.join(", ", all.stream().map(NameStyle::label).toList()) + ".", 540));
        d.add(f.panel, 0);
        d.right(d.closeButton("Hủy"), Ui.solidPrimary("Lưu kiểu này", t -> Icons.check(t.accent.onSolid()), () -> {
            if (Text.blank(label.getText())) {
                d.wrong("Kiểu này chưa có tên.");
                label.requestFocusInWindow();
                return;
            }
            all.removeIf(x -> x.id().equals(cur[0].id()));
            all.add(cur[0]);
            ui.tracking.saveNameStyles(all);
            d.close();
            ui.flash("Đã thêm kiểu tên " + cur[0].label());
            saved.run();
        }));
        d.show();
    }

    private static int num(JTextField f) {
        try {
            return Integer.parseInt(f.getText().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
