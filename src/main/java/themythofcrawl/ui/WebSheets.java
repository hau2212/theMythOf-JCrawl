package themythofcrawl.ui;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.swing.Timer;

import themythofcrawl.core.Json;
import themythofcrawl.export.ExportDraft;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.ProjectData;
import themythofcrawl.web.WebGuard;
import themythofcrawl.web.WebModel.WebFile;

/** V_16.19: the files that are open as a table in the browser, one {@link WebSheet} for each, and what the page asks of them. */
final class WebSheets {
    /** What begins so is answered here. */
    static final String NAME = "sheet";
    /** Many cells can be pasted in one go. */
    private static final int MOST = 4 << 20, IDLE = 10 * 60_000;

    private final MainPanel ui;
    private final List<WebSheet> open = new CopyOnWriteArrayList<>();
    private final Timer idle = new Timer(60_000, e -> idle());

    WebSheets(MainPanel ui) {
        this.ui = ui;
    }

    static int most(String what) {
        return what.equals("sheet-do") ? MOST : WebGuard.MAX_BODY;
    }

    // ------------------------------------------------------------------ for the rest of Burp; EDT
    WebSheet get(String design) {
        return open.stream().filter(w -> !w.closed() && w.design().equals(design)).findFirst().orElse(null);
    }

    /** The draft for a review: the one of the page when there is one, so that both show the same. */
    ExportDraft join(ExportDraft.State now, List<String> only) {
        WebSheet w = get(now.spec().id());
        if (w == null) {
            return new ExportDraft(now.spec(), now.edits());
        }
        w.draft.set(now);
        w.about(only, picked(now.spec().id(), only));
        return w.draft;
    }

    /** These are not simply all that have not gone out yet. */
    private boolean picked(String design, List<String> only) {
        return !only.isEmpty() && !only.equals(ui.exportPage.about(design));
    }

    /** Something in the project changed. */
    void changed() {
        open.forEach(WebSheet::changed);
    }

    void made(String design, ExportFiles.Done r) {
        WebSheet w = get(design);
        if (w != null) {
            w.made(r);
        }
        changed();
    }

    /** Another workspace, or JCrawl goes. */
    void leave() {
        open.forEach(w -> w.close("Workspace trong Burp vừa đổi. Đóng trang này, mở lại từ Burp."));
        idle();
    }

    /** A page that was closed asks for nothing any more. What was done in it is kept already. */
    private void idle() {
        long now = System.currentTimeMillis();
        for (WebSheet w : open) {
            if (!w.closed() && now - w.asked > IDLE) {
                w.close("");
            }
        }
        open.removeIf(w -> w.closed() && now - w.asked > 60_000);
        if (open.isEmpty()) {
            idle.stop();
        }
    }

    void stop() {
        open.forEach(w -> w.close("JCrawl trong Burp đã đóng."));
        open.clear();
        idle.stop();
    }

    // ------------------------------------------------------------------ for the page; web threads
    /** @return a {@link WebSheet}, or the answer when there is none (yet) */
    private Object find(String design) throws Exception {
        for (WebSheet w : open) {
            if (!w.closed() && w.design().equals(design)) {
                w.asked = System.currentTimeMillis();
                return w;
            }
        }
        return WebBridge.onEdt(() -> start(design));
    }

    private Object start(String design) {
        WebSheet w = get(design);
        if (w != null) {
            return w;
        }
        ExportFiles files = ui.exportPage.designs;
        if (!ui.project.ready()) {
            return Map.of("no", "Workspace đang mở trong Burp chưa nằm trên đĩa nên chưa có file nào để sửa.");
        }
        if (!files.here() || files.kept().isEmpty()) {
            files.read(() -> { });
            return Map.of("wait", true);
        }
        ReviewDialog r = ui.exportPage.review;
        boolean same = r != null && r.desk.spec().id().equals(design);
        if (!same && files.get(design) == null) {
            return Map.of("no", "Mẫu này không có trong dự án đang mở. Vào Dự án > Xuất file trong Burp, bấm Mở trên web.");
        }
        List<String> only = same ? r.only : ui.exportPage.about(design);
        if (only == null) {
            return Map.of("wait", true);
        }
        ExportDraft.State s = files.state(design);
        w = new WebSheet(ui, files, same ? r.desk.draft : new ExportDraft(s.spec(), s.edits()), only, same && picked(design, only));
        open.add(w);
        idle.start();
        return w;
    }

    private static long number(Map<String, String> q, String k) {
        try {
            return Long.parseLong(q.getOrDefault(k, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    Object read(String what, Map<String, String> q) throws Exception {
        Object o = find(q.getOrDefault("id", ""));
        if (!(o instanceof WebSheet w)) {
            return what.equals(NAME) ? o : null;
        }
        return switch (what) {
            case "sheet" -> {
                long ver = number(q, "ver"), have = number(q, "have");
                yield WebSheet.news(w.await(ver, have, WebSheet.SHORT), ver, have);
            }
            case "sheet-rows" -> w.rows(number(q, "seq"), (int) number(q, "from"));
            case "sheet-file" -> w.file((int) number(q, "n"));
            case "sheet-pic" -> {
                String n = q.getOrDefault("n", "");
                ProjectData.QaRef a = WebBridge.onEdt(() -> w.question(q.getOrDefault("q", "")));
                PictureLook l = q.containsKey("raw") ? null : WebBridge.onEdt(() -> w.look(q.getOrDefault("q", ""), n));
                yield picture(a, n, l, (int) Math.clamp(number(q, "w"), 0, 4000));
            }
            case "sheet-look" -> {
                yield WebBridge.onEdt(() -> w.lookSaid(q.getOrDefault("q", ""), q.getOrDefault("n", "")));
            }
            default -> null;
        };
    }

    /** @param wide 0 = as it is */
    private WebFile picture(ProjectData.QaRef a, String name, PictureLook look, int wide) throws IOException {
        if (a == null || a.item().imgs().stream().noneMatch(i -> i.name().equals(name))) {
            return null;
        }
        byte[] b = ReviewParts.picture(ui, a, name);
        String type = b == null ? "" : type(b);
        if (b != null && look == null && wide == 0 && !type.isEmpty()) {
            return new WebFile("", type, b, null);
        }
        BufferedImage i = QaPictures.decode(b);
        i = look == null ? i : look.paint(i);
        if (i == null) {
            return null;
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(wide == 0 ? i : QaPictures.shrink(i, wide, 4 * wide), "png", o);
        return new WebFile("", "image/png", o.toByteArray(), null);
    }

    /** Only what a browser shows as a picture and nothing else. */
    private static String type(byte[] b) {
        return b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G' ? "image/png" : b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 ? "image/jpeg" : "";
    }

    Map<String, Object> act(String what, Map<String, Object> b) throws Exception {
        if (!what.equals("sheet-do")) {
            return null;
        }
        Object o = find(Json.str(b, "id", ""));
        if (!(o instanceof WebSheet w)) {
            Map<String, Object> m = new LinkedHashMap<>(WebSheet.answer(false, "Bảng đang mở lại, thử lại sau giây lát"));
            ((Map<?, ?>) o).forEach((k, v) -> m.put("no".equals(k) ? "note" : String.valueOf(k), v));
            return m;
        }
        if (Json.str(b, "do", "").equals(WebSheet.PICTURE) && b.get("look") != null) {
            String no = fits(w, b);
            if (!no.isEmpty()) {
                return WebSheet.answer(false, no);
            }
        }
        return WebBridge.onEdt(() -> w.run(Json.str(b, "do", ""), b));
    }

    /** What was drawn is tried on the picture before it is kept, "" = it can be done. */
    private String fits(WebSheet w, Map<String, Object> b) throws Exception {
        String name = Json.str(b, "name", "");
        ProjectData.QaRef a = WebBridge.onEdt(() -> w.lookSaid(Json.str(b, "q", ""), name).containsKey("no") ? null : w.question(Json.str(b, "q", "")));
        BufferedImage i = a == null ? null : QaPictures.decode(ReviewParts.picture(ui, a, name));
        try {
            return a == null || PictureLook.of(Json.obj(b, "look")).paint(i) != null ? "" : i == null ? "Không mở được ảnh này nên chưa lưu. File ảnh có thể chưa đồng bộ về máy." : "Ảnh này đã khác ảnh lúc mở nên chưa lưu. Đóng lại rồi mở lần nữa.";
        } catch (IllegalArgumentException e) {
            return "Không đọc được phần sửa của ảnh này nên chưa lưu";
        }
    }
}
