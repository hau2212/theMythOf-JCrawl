package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
import themythofcrawl.model.Service;
import themythofcrawl.server.ServerItem;

/**
 * V_13.9 "Đưa bản gốc sang Logger++": the request + response that ALREADY happened (Burp history, or the API as JCrawl
 * captured it) go into a Logger++ "Import Json" file marked not exported; Logger++ > Options > Import Json, then
 * "Re Push", uploads exactly them (original time, original response) to the tracking server. Nothing is sent to the
 * tested web site and nothing is added to any request.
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

    /**
     * Rows from APIs on the tree: the first 2xx snapshot when there is one (the answer you want on the server), else the
     * request / response as first captured.
     */
    static List<Row> fromGroups(List<ApiGroup> gs) {
        List<Row> out = new ArrayList<>();
        for (ApiGroup g : gs) {
            byte[] req;
            byte[] resp;
            String source;
            if (g.hasFirstOkSnapshot() && g.firstOkRequest() != null) {
                req = Blob.bytesOf(g.firstOkRequest());
                resp = Blob.bytesOf(g.firstOkResponse());
                source = "API " + g.gid() + " (bản 2xx đầu tiên)";
            } else {
                byte[] captured = Blob.bytesOf(g.capturedRequest());
                req = captured != null ? captured : Blob.bytesOf(g.origRequest());
                resp = Blob.bytesOf(g.origResponse());
                source = "API " + g.gid() + " (lúc bắt)";
            }
            if (req == null || resp == null) {
                continue;
            }
            Service s = g.capturedService() != null ? g.capturedService() : g.service();
            out.add(new Row(s, req, resp, g.createdMillis(), g.createdMillis(), "PROXY", source));
        }
        return out;
    }

    /** True when the server round already has a line for this method + host + path. */
    static boolean onServer(List<ServerItem> items, Row r) {
        if (items == null || r.service() == null) {
            return false;
        }
        String pq = r.pathQuery();
        int q = pq.indexOf('?');
        String key = r.method().toUpperCase(Locale.ROOT) + " " + r.service().host().toLowerCase(Locale.ROOT) + ":" + r.service().port()
                + (q < 0 ? pq : pq.substring(0, q));
        for (ServerItem i : items) {
            if (i.pathKey().equalsIgnoreCase(key)) {
                return true;
            }
        }
        return false;
    }

    /** Opens the dialog (EDT). */
    public static void open(MainPanel ui, List<Row> rows) {
        if (rows == null || rows.isEmpty()) {
            ui.info("Chưa có request nào có response để đưa sang Logger++ (chọn dòng đã có response).");
            return;
        }
        List<ServerItem> items = ui.tracking != null && ui.tracking.ready() ? ui.tracking.items() : List.of();
        boolean[] pick = new boolean[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            pick[i] = rows.get(i).ok();
        }
        AbstractTableModel model = new AbstractTableModel() {
            final String[] cols = {"Chọn", "Method", "Host + Path", "Status", "Thời gian gốc", "Trên server", "Nguồn"};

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
            }

            @Override
            public Object getValueAt(int r, int c) {
                Row x = rows.get(r);
                return switch (c) {
                    case 0 -> pick[r];
                    case 1 -> x.method();
                    case 2 -> (x.service() == null ? "" : x.service().host()) + x.pathQuery();
                    case 3 -> x.status() == 0 ? "(chưa có)" : x.ok() ? String.valueOf(x.status()) : x.status() + " (không phải 2xx)";
                    case 4 -> x.requestTimeMs() > 0 ? LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(x.requestTimeMs()),
                            java.time.ZoneId.systemDefault()).format(SHOW) : "(không rõ: dùng giờ hiện tại)";
                    case 5 -> items.isEmpty() ? "(chưa lấy round)" : onServer(items, x) ? "Đã có" : "Chưa có";
                    default -> x.source();
                };
            }
        };
        JTable table = new JTable(model);
        Ui.widths(table, 50, 70, 420, 120, 140, 100, 180);
        JPanel body = new JPanel(new BorderLayout(0, themythofcrawl.ui.theme.Theme.SPACE_2));
        JTextArea note = new JTextArea("Không gửi lại request nào tới web và không thêm gì vào request.\n"
                + "JCrawl ghi các dòng đã tích vào 1 file cho Logger++ (đánh dấu CHƯA xuất). Sau đó trong Logger++:\n"
                + "  1. Options > Import Json > chọn file đó\n"
                + "  2. Xem cột Exported: các dòng vừa nhập là chưa tích (nếu còn dòng KHÁC chưa tích, nó cũng sẽ lên server)\n"
                + "  3. Khung Elastic Exporter > Re Push  ->  lên server đúng bản gốc, đúng thời gian gốc.\n"
                + "Dòng không phải 2xx không được tích sẵn. File có token / cookie của request gốc: xóa sau khi nhập.");
        note.setEditable(false);
        note.setOpaque(false);
        note.setLineWrap(true);
        note.setWrapStyleWord(true);
        body.add(note, BorderLayout.NORTH);
        body.add(new JScrollPane(table), BorderLayout.CENTER);
        JDialog[] ref = new JDialog[1];
        body.add(Ui.flow(FlowLayout.RIGHT,
                Ui.secondaryBtn("Hủy", null, () -> ref[0].dispose()),
                Ui.accent("Tạo file cho Logger++", t -> Icons.send(t.accent.onSolid(), 13), t -> t.accent, () -> {
                    List<Row> chosen = new ArrayList<>();
                    for (int i = 0; i < rows.size(); i++) {
                        if (pick[i]) {
                            chosen.add(rows.get(i));
                        }
                    }
                    if (chosen.isEmpty()) {
                        Ui.hint(table, "Tích ít nhất 1 dòng");
                        return;
                    }
                    ref[0].dispose();
                    write(ui, chosen);
                })), BorderLayout.SOUTH);
        ref[0] = ProjectDialogs.dialog(ui, "Đưa bản gốc sang Logger++",
                rows.size() + " request đã xảy ra -> Logger++ -> server tracking (không gửi lại)", body, 980, 520);
        ref[0].setVisible(true);
    }

    private static void write(MainPanel ui, List<Row> chosen) {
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
