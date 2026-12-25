package themythofcrawl.ui;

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

import themythofcrawl.core.Text;
import themythofcrawl.export.LoggerPlusPlusJson;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.model.Exchange;
import themythofcrawl.model.Service;
import themythofcrawl.server.ServerItem;
import themythofcrawl.ui.kit.WrappedText;

/**
 * The request + response that ALREADY happened (Burp history, or the exchange JCrawl keeps for an API, the 2xx one when there is any) as
 * they go to the tracking server, and the file for Logger++ (Options > Import Json, then Re Push). {@link PushForm} asks. Nothing is sent to the
 * tested web site and nothing is added to any request.
 */
public final class LoggerExportDialog {
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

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

    /** Asks which of them and which way (EDT). What never was 2xx is not ticked at the start. */
    public static void open(MainPanel ui, List<Row> rows) {
        PushForm.open(ui, rows, PushForm.Want.of(null, r -> r.ok() || rows.size() == 1));
    }

    /** Null = written to {@code f}, else why not. */
    static String write(List<Row> chosen, Path f) {
        try {
            List<LoggerPlusPlusJson.Pair> pairs = new ArrayList<>();
            for (Row r : chosen) {
                pairs.add(new LoggerPlusPlusJson.Pair(r.service(), r.request(), r.response(), r.requestTimeMs(), r.responseTimeMs(), r.tool()));
            }
            Files.createDirectories(f.getParent());
            Files.writeString(f, LoggerPlusPlusJson.write(pairs), StandardCharsets.UTF_8);
            return null;
        } catch (Exception e) {
            return DialogFrame.message(e);
        }
    }

    static void write(MainPanel ui, List<Row> chosen) {
        List<Row> all = List.copyOf(chosen);
        Path[] to = {null};
        ui.background("push-file", () -> {
            to[0] = folder(ui).resolve("JCrawl-cho-LoggerPP_" + LocalDateTime.now().format(FILE_STAMP) + ".json");
            return java.util.Optional.ofNullable(write(all, to[0]));
        }, wrong -> {
            if (wrong.isPresent()) {
                ui.error("Không tạo được file cho Logger++: " + wrong.get());
                return;
            }
            Path f = to[0];
            ui.engine.log("Tạo file cho Logger++: " + all.size() + " request, file " + f + ". Không gửi gì tới site.", null);
            showSteps(ui, f, all.size());
        });
    }

    static Path folder(MainPanel ui) {
        if (ui.project != null && ui.project.ready()) {
            return ui.project.store().folder("bao-cao", "logger");
        }
        return ui.outDir().resolve("logger");
    }

    /** What to do with the file. It holds tokens, so it can be thrown away right here once it was read. */
    private static void showSteps(MainPanel ui, Path f, int n) {
        Ui.copyToClipboard(f.toString());
        DialogFrame d = new DialogFrame(ui, "Đã tạo file cho Logger++", n + " request, đường dẫn của file đã chép", 640);
        d.field("File", SidePane.text(f.toString(), t -> t.monoSmallFont, null), "");
        d.field("Bước 1", WrappedText.body("Trong Logger++ mở Options > Import Json, dán đường dẫn này", 480), "");
        d.field("Bước 2", WrappedText.body("Xem cột Exported: chỉ các dòng vừa nhập là chưa tích", 480), "");
        d.field("Bước 3", WrappedText.body("Elastic Exporter > Re Push", 480), "");
        d.field("Bước 4", WrappedText.body("Đọc lại round để biết API đã lên server chưa, rồi xóa file vì file có token và cookie", 480), "");
        JButton read = Ui.solidPrimary("Đọc lại round", t -> Icons.refresh(t.accent.onSolid()), () -> {
            if (ui.tracking != null && ui.tracking.ready()) {
                ui.tracking.refresh(false);
                d.say("Đang đọc lại round", null);
            } else {
                d.say("Chưa nối với server theo dõi, mở Cài đặt > Server để nối", t -> t.warning);
            }
        });
        JButton[] gone = {null};
        gone[0] = Ui.secondaryBtn("Xóa file", t -> Icons.trash(t.danger.text()), () -> ui.background("push-file-gone", () -> Files.deleteIfExists(f), was -> {
            d.say(was ? "Đã xóa file" : "File không còn ở đó", t -> t.success);
            gone[0].setEnabled(false);
        }));
        d.left(Ui.secondaryBtn("Mở thư mục", t -> Icons.folder(t.fg), () -> {
            try {
                java.awt.Desktop.getDesktop().open(f.getParent().toFile());
            } catch (Exception e) {
                d.say("Không mở được thư mục, đường dẫn của file đã chép", t -> t.warning);
            }
        }), gone[0]);
        d.right(d.closeButton("Đóng"), read);
        d.show();
    }
}
