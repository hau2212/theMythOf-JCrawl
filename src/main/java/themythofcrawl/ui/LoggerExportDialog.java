package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;

import themythofcrawl.core.Text;
import themythofcrawl.export.LoggerPlusPlusJson;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.Service;
import themythofcrawl.server.ServerItem;

/**
 * "Đẩy lên server": the request + response that ALREADY happened (Burp history, or the exchange JCrawl keeps for an API,
 * the 2xx one when there is any) go to the tracking server with their original time: straight into the round when Tự đẩy is
 * set up, else through a Logger++ "Import Json" file (Options > Import Json, then Re Push). Nothing is sent to the tested
 * web site and nothing is added to any request.
 */
public final class LoggerExportDialog {
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter SHOW = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");

    /** One past exchange. Times in epoch ms (0 = unknown). */
    public record Row(Service service, byte[] request, byte[] response, long requestTimeMs, long responseTimeMs, String tool,
                      String source) {
        String method() {
            String[] rl = Text.requestLine(request);
            return rl == null ? "?" : rl[0];
        }

        String pathQuery() {
            String[] rl = Text.requestLine(request);
            return rl == null ? "/" : rl[1];
        }

        int status() {
            return LoggerPlusPlusJson.status(response);
        }

        boolean ok() {
            int s = status();
            return s >= 200 && s < 300;
        }
    }

    private LoggerExportDialog() {
    }

    /** Rows from APIs on the tree: the exchange stored for each ({@link ApiGroup#exchangeToPush()}), nothing is sent. */
    static List<Row> fromGroups(List<ApiGroup> gs) {
        List<Row> out = new ArrayList<>();
        for (ApiGroup g : gs) {
            Exchange x = g.exchangeToPush();
            byte[] req = x == null ? null : Blob.bytesOf(x.request());
            byte[] resp = x == null ? null : Blob.bytesOf(x.response());
            if (req == null || resp == null) {
                continue;
            }
            boolean current = x.response() == g.origResponse();
            String which = current ? "đang dùng" : "bản " + x.status() + " còn giữ, đang hiện " + (g.origStatus() == null ? "lỗi" : g.origStatus());
            String source = Text.apiLabel(g.gid()) + ", " + which + (x.by() == null ? "" : ", vai trò " + x.by());
            long at = x.timeMs() > 0 ? x.timeMs() : g.createdMillis();
            out.add(new Row(x.service() != null ? x.service() : g.service(), req, resp, at, at, "PROXY", source));
        }
        return out;
    }

    /** method + host + port + path of everything on the server (one pass, then each row is a lookup). */
    static Set<String> serverKeys(List<ServerItem> items) {
        Set<String> keys = new HashSet<>();
        if (items != null) {
            for (ServerItem i : items) {
                keys.add(i.pathKey());
            }
        }
        return keys;
    }

    static boolean onServer(Set<String> keys, Row r) {
        if (r.service() == null) {
            return false;
        }
        String pq = r.pathQuery();
        int q = pq.indexOf('?');
        return keys.contains(r.method().toUpperCase(Locale.ROOT) + " " + r.service().host().toLowerCase(Locale.ROOT) + ":"
                + r.service().port() + (q < 0 ? pq : pq.substring(0, q)));
    }

    /** Reads the stored messages off the EDT, then asks which to push. */
    static void openGroups(MainPanel ui, List<ApiGroup> gs) {
        List<ApiGroup> all = List.copyOf(gs);
        ui.background("push-read", () -> fromGroups(all), rows -> {
            if (rows.size() < all.size() && !rows.isEmpty()) {
                ui.flash((all.size() - rows.size()) + " API chưa có response nào nên không đẩy được");
            }
            open(ui, rows);
        });
    }

    /** Opens the dialog (EDT). */
    public static void open(MainPanel ui, List<Row> rows) {
        if (rows == null || rows.isEmpty()) {
            ui.info("Chưa có bản nào có response để đẩy. Chọn dòng đã có response.");
            return;
        }
        boolean known = ui.tracking != null && !ui.tracking.items().isEmpty();
        Set<String> keys = serverKeys(known ? ui.tracking.items() : List.of());
        boolean direct = ui.autoPush.ready();
        boolean[] pick = new boolean[rows.size()];
        String[][] cells = new String[rows.size()][];
        int bad = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row x = rows.get(i);
            pick[i] = x.ok();
            bad += x.ok() ? 0 : 1;
            cells[i] = new String[] {x.method(), (x.service() == null ? "" : x.service().host()) + x.pathQuery(),
                    x.status() == 0 ? "chưa có" : x.ok() ? String.valueOf(x.status()) : x.status() + " (lỗi)",
                    x.requestTimeMs() > 0 ? LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(x.requestTimeMs()),
                            java.time.ZoneId.systemDefault()).format(SHOW) : "không rõ, dùng giờ hiện tại",
                    !known ? "chưa lấy round" : onServer(keys, x) ? "Đã có" : "Chưa có", x.source()};
        }
        JButton[] go = new JButton[2];
        Runnable count = () -> {
            int n = 0;
            for (boolean p : pick) {
                n += p ? 1 : 0;
            }
            if (go[0] != null) {
                go[0].setText("Đẩy " + n + " bản lên server");
                go[0].setEnabled(n > 0);
            }
            go[1].setText(direct ? "Xuất file" : "Xuất file " + n + " bản cho Logger++");
            go[1].setEnabled(n > 0);
        };
        AbstractTableModel model = new AbstractTableModel() {
            final String[] cols = {"Đẩy", "Method", "Host và đường dẫn", "Mã", "Giờ gốc", "Trên server", "Bản nào"};

            @Override
            public int getRowCount() {
                return rows.size();
            }

            @Override
            public int getColumnCount() {
                return cols.length;
            }

            @Override
            public String getColumnName(int c) {
                return cols[c];
            }

            @Override
            public Class<?> getColumnClass(int c) {
                return c == 0 ? Boolean.class : String.class;
            }

            @Override
            public boolean isCellEditable(int r, int c) {
                return c == 0;
            }

            @Override
            public void setValueAt(Object v, int r, int c) {
                pick[r] = Boolean.TRUE.equals(v);
                count.run();
            }

            @Override
            public Object getValueAt(int r, int c) {
                return c == 0 ? pick[r] : cells[r][c - 1];
            }
        };
        JTable table = new JTable(model);
        table.setFillsViewportHeight(true);
        Ui.widths(table, 44, 70, 400, 130, 120, 100, 260);
        JPanel body = new JPanel(new BorderLayout(0, themythofcrawl.ui.theme.Theme.SPACE_2));
        JTextArea note = new JTextArea((direct ? "Đẩy đúng request và response đã lưu lên round " + ui.autoPush.index() + ", giữ giờ gốc."
                : "Máy này chưa nối thẳng với server, nên xuất file: Logger++ > Options > Import Json, rồi Re Push.")
                + " Không gửi gì tới site đang test, nên bản 200 vẫn là 200."
                + (bad > 0 ? "\n" + bad + " dòng chưa từng có 2xx nên không tích sẵn." : "")
                + "\nFile xuất có token và cookie của request gốc, nhập xong thì xóa.");
        note.setEditable(false);
        note.setOpaque(false);
        note.setLineWrap(true);
        note.setWrapStyleWord(true);
        note.setFocusable(false);
        body.add(note, BorderLayout.NORTH);
        body.add(new JScrollPane(table), BorderLayout.CENTER);
        JDialog[] ref = new JDialog[1];
        java.util.function.Consumer<java.util.function.Consumer<List<Row>>> withChosen = use -> {
            List<Row> chosen = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                if (pick[i]) {
                    chosen.add(rows.get(i));
                }
            }
            ref[0].dispose();
            use.accept(chosen);
        };
        Runnable toFile = () -> withChosen.accept(chosen -> write(ui, chosen));
        JPanel buttons = Ui.flow(FlowLayout.RIGHT, Ui.secondaryBtn("Hủy", null, () -> ref[0].dispose()));
        if (direct) {
            go[1] = Ui.secondaryBtn("Xuất file", t -> Icons.save(t.fg), toFile);
            go[0] = Ui.accent("Đẩy", t -> Icons.upload(t.accent.onSolid(), 13), t -> t.accent, () -> withChosen.accept(chosen -> {
                ui.autoPush.pushNow(chosen);
                ui.flash("Đang đẩy " + chosen.size() + " bản lên server, xem kết quả ở Nhật ký");
            }));
            buttons.add(go[1]);
            buttons.add(go[0]);
        } else {
            buttons.add(Ui.secondaryBtn("Nối thẳng với server...", Icons::sliders, () -> {
                ref[0].dispose();
                AutoPushDialog.open(ui);
            }));
            go[1] = Ui.accent("Xuất file", t -> Icons.save(t.accent.onSolid()), t -> t.accent, toFile);
            buttons.add(go[1]);
        }
        count.run();
        body.add(buttons, BorderLayout.SOUTH);
        ref[0] = ProjectDialogs.dialog(ui, "Đẩy lên server", rows.size() + " bản đã lưu, không gửi lại tới site", body, 1080, 520);
        ref[0].setVisible(true);
    }

    static void write(MainPanel ui, List<Row> chosen) {
        new SwingWorker<Path, Void>() {
            @Override
            protected Path doInBackground() throws Exception {
                List<LoggerPlusPlusJson.Pair> pairs = new ArrayList<>();
                for (Row r : chosen) {
                    pairs.add(new LoggerPlusPlusJson.Pair(r.service(), r.request(), r.response(), r.requestTimeMs(),
                            r.responseTimeMs(), r.tool()));
                }
                Path dir = folder(ui);
                Files.createDirectories(dir);
                Path f = dir.resolve("JCrawl-cho-LoggerPP_" + LocalDateTime.now().format(FILE_STAMP) + ".json");
                Files.writeString(f, LoggerPlusPlusJson.write(pairs), StandardCharsets.UTF_8);
                return f;
            }

            @Override
            protected void done() {
                Path f;
                try {
                    f = get();
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    ui.info("Không ghi được file: " + c.getMessage());
                    return;
                }
                ui.engine.log("Đưa bản gốc sang Logger++: " + chosen.size() + " request -> " + f
                        + " (Logger++ > Options > Import Json, rồi Re Push). Không gửi gì tới web.", null);
                showSteps(ui, f, chosen.size());
            }
        }.execute();
    }

    static Path folder(MainPanel ui) {
        if (ui.project != null && ui.project.ready()) {
            return ui.project.store().folder("bao-cao", "logger");
        }
        return Path.of(ui.engine.workspaceLocation()).resolve("logger");
    }

    private static void showSteps(MainPanel ui, Path f, int n) {
        Ui.copyToClipboard(f.toString());
        JPanel body = new JPanel(new BorderLayout(0, themythofcrawl.ui.theme.Theme.SPACE_2));
        JTextArea t = new JTextArea("Đã tạo file (" + n + " request), đường dẫn đã chép:\n" + f + "\n\n"
                + "Trong Logger++:\n"
                + "  1. Options > Import Json > dán đường dẫn / chọn file trên\n"
                + "  2. Kiểm tra cột Exported: chỉ các dòng vừa nhập là chưa tích\n"
                + "  3. Elastic Exporter > Re Push\n\n"
                + "Xong bấm \"Lấy round\" để JCrawl kiểm tra API đã lên server chưa. Nhớ xóa file sau khi nhập (có token / cookie).");
        t.setEditable(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setOpaque(false);
        body.add(t, BorderLayout.CENTER);
        JDialog[] ref = new JDialog[1];
        body.add(Ui.flow(FlowLayout.RIGHT,
                Ui.secondaryBtn("Mở thư mục", Icons::folder, () -> {
                    try {
                        java.awt.Desktop.getDesktop().open(f.getParent().toFile());
                    } catch (Exception e) {
                        ui.flash("Không mở được thư mục, đường dẫn đã chép.");
                    }
                }),
                Ui.secondaryBtn("Lấy round", null, () -> {
                    if (ui.tracking != null && ui.tracking.ready()) {
                        ui.tracking.refresh(false);
                        ui.flash("Đang lấy lại round...");
                    } else {
                        ui.flash("Chưa cấu hình server tracking.");
                    }
                }),
                Ui.accent("Xong", t2 -> Icons.check(t2.accent.onSolid()), t2 -> t2.accent, () -> ref[0].dispose())),
                BorderLayout.SOUTH);
        ref[0] = ProjectDialogs.dialog(ui, "Bước tiếp theo trong Logger++", "Import Json rồi Re Push", body, 720, 380);
        ref[0].setVisible(true);
    }
}
