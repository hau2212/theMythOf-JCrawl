package themythofcrawl.ui;

import themythofcrawl.app.Engine;
import themythofcrawl.core.ActivityLog;
import themythofcrawl.core.Json;
import themythofcrawl.core.ProxyInterceptQueue;
import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.web.WebModel;
import themythofcrawl.web.WebNames;
import themythofcrawl.web.WebServer;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * V_15.11 WCrawl web UI (beta): what the browser page reads from and does to the running extension.
 * <p>
 * What is read or done is moved onto the EDT (the same thread the Swing UI uses, so the data is never read half-changed) and the
 * web thread waits at most {@link #WAIT_MS}; what takes longer is worked out in the web thread ({@link WebReads}). Actions reuse the exact paths of the Swing buttons:
 * {@link Engine#releaseHeld} for held requests (original bytes, unchanged), {@link AutoPushService#approve} /
 * {@code reject} for the Chờ đẩy list, and {@code captureEnabled} for "Đang bắt". Secrets (tracking token, Elastic
 * password, role header values, Authorization / Cookie values) never leave this class.
 */
final class WebBridge implements WebModel {
    static final long WAIT_MS = 3000;

    private final MainPanel ui;
    /** V_16.19: the files that are open as a table in the browser. */
    final WebSheets sheets;
    /** V_16.21: what the pages show. */
    final WebReads reads;
    private WebServer server;

    WebBridge(MainPanel ui) {
        this.ui = ui;
        sheets = new WebSheets(ui);
        reads = new WebReads(ui);
    }

    // ------------------------------------------------------------------------------------------------ lifecycle
    /** "Mở bản web (beta)": start the server if needed (off the EDT), then open the browser. */
    void open() {
        open("");
    }

    /** V_16.19: the table of one file, {@code design} as in the project. */
    void openSheet(String design) {
        open(design.isEmpty() ? "" : "&bang=" + design);
    }

    /** V_16.19 (W4): one picture of a question, to be made ready for the client. */
    void openPicture(String design, String question, String picture) {
        open("&bang=" + design + "&anh=" + java.net.URLEncoder.encode(question + "/" + picture, java.nio.charset.StandardCharsets.UTF_8));
    }

    /** @param where what follows the key in the address, "" = the first page */
    private void open(String where) {
        Thread t = new Thread(() -> {
            String url;
            try {
                url = ensureStarted() + where;
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> ui.flash("Không mở được bản web: " + e.getMessage()));
                return;
            }
            boolean opened = false;
            try {
                if (java.awt.Desktop.isDesktopSupported()
                        && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                    java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
                    opened = true;
                }
            } catch (Exception ignored) {
                // fall back to the clipboard
            }
            final boolean ok = opened;
            SwingUtilities.invokeLater(() -> {
                if (!ok) {
                    try {
                        java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                                .setContents(new java.awt.datatransfer.StringSelection(url), null);
                    } catch (RuntimeException ignored) {
                        // headless
                    }
                }
                ui.engine.log("Bản web WCrawl (beta) chạy tại 127.0.0.1:" + port() + (ok ? "" : " (đã chép link, dán vào trình duyệt)"), null);
                ui.flash(ok ? "Đã mở bản web (beta) trong trình duyệt" : "Đã chép link bản web, dán vào trình duyệt");
            });
        }, "JCrawl-web-open");
        t.setDaemon(true);
        t.start();
    }

    synchronized String ensureStarted() throws java.io.IOException {
        if (server == null) {
            server = new WebServer(this);
        }
        server.start();
        return server.url();
    }

    synchronized int port() {
        return server == null ? 0 : server.port();
    }

    synchronized void stop() {
        if (server != null) {
            server.stop();
            server = null;
        }
    }

    // ------------------------------------------------------------------------------------------------ WebModel
    @Override
    public int most(String what) {
        return what.equals("names") ? 2 << 20 : WebSheets.most(what);           // a column of a few thousand names
    }

    @Override
    public Object read(String what, Map<String, String> q) throws Exception {
        if (what.startsWith(WebSheets.NAME)) {
            return sheets.read(what, q);                    // most of it is done here, not on the EDT
        }
        return reads.read(what, q);
    }

    @Override
    public Map<String, Object> act(String what, Map<String, Object> body) throws Exception {
        if (what.startsWith(WebSheets.NAME)) {
            return sheets.act(what, body);
        }
        if (what.equals("names")) {
            Map<String, Object> r = reads.names.act(body, this);
            reads.stale();
            return r;
        }
        Map<String, Object> r = onEdt(() -> switch (what) {
            case "capture" -> capture(Json.bool(body, "on", false));
            case "held" -> held(Json.num(body, "id", -1), Json.str(body, "do", ""));
            case "push" -> push(Json.list(body, "ids"), Json.bool(body, "yes", false), Json.bool(body, "remember", false));
            case "bug" -> reads.compare.bug(body, this);
            case "ask" -> reads.compare.ask(body, this);
            case "undo" -> undo(Json.num(body, "no", -1));
            case "open" -> open(Json.str(body, "what", ""), Json.str(body, "of", ""), Json.str(body, "role", ""));
            default -> null;
        });
        reads.stale();
        return r;
    }

    static <T> T onEdt(Callable<T> c) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return c.call();
        }
        FutureTask<T> f = new FutureTask<>(c);
        SwingUtilities.invokeLater(f);
        try {
            return f.get(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            f.cancel(false);
            throw e;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw cause instanceof Exception x ? x : e;
        }
    }

    // ------------------------------------------------------------------------------------------------ actions
    private Map<String, Object> capture(boolean on) {
        ui.update(x -> x.captureEnabled = on);
        ui.syncHeader();
        ui.engine.log("Bản web: " + (on ? "bật" : "tắt") + " bắt request", null);
        return result(true, on ? "Đang bắt request" : "Đã tắt bắt request");
    }

    private Map<String, Object> held(long id, String what) {
        ProxyInterceptQueue.ResolutionKind kind = WebNames.HELD_ACTIONS.get(what);
        if (kind == null) {
            return result(false, "Không rõ thao tác");
        }
        ProxyInterceptQueue.PendingRequest pr = ui.engine.proxyQueue().find(id);
        if (pr == null) {
            return result(false, "Request này không còn trong hàng chờ");
        }
        HeldSend.keep(ui);      // the web page never edits a held request, but what was typed in Burp is what it shows and sends
        Engine.HeldRelease r = ui.engine.releaseHeld(pr, kind, kind == ProxyInterceptQueue.ResolutionKind.DROP ? null : pr.payload(), false);
        ui.syncHeader();
        String of = pr.method() + " " + ActivityLog.redact(Text.shortPath(pr.path(), 60));
        ui.engine.log("Bản web: " + WebNames.held(kind) + ", " + of, null);
        return result(r == Engine.HeldRelease.RELEASED || r == Engine.HeldRelease.SENT_LATE || r == Engine.HeldRelease.KEPT_ON_TREE,
                r == Engine.HeldRelease.RELEASED ? WebNames.done(kind, of) : Engine.releaseNote(r, kind, pr));
    }

    private Map<String, Object> push(List<Object> ids, boolean yes, boolean remember) {
        List<Long> want = new ArrayList<>();
        for (Object o : ids) {
            if (o instanceof Number n) {
                want.add(n.longValue());
            }
        }
        List<AutoPushService.Pending> pick = new ArrayList<>();
        for (AutoPushService.Pending p : ui.autoPush.pending()) {
            if (want.contains(p.id())) {
                pick.add(p);
            }
        }
        if (pick.isEmpty()) {
            return result(false, "Các request này không còn chờ đẩy nữa");
        }
        if (yes) {
            ui.autoPush.approve(pick, remember);
            return result(true, "Đang đẩy " + pick.size() + " request lên server theo dõi");
        }
        ui.autoPush.reject(pick, remember);
        return undoable("Đã bỏ " + pick.size() + " request", () -> ui.autoPush.askAgain(pick, remember));
    }

    // ------------------------------------------------------------------------------------------------ taking back
    /** What the page can still take back, the newest last. EDT. */
    private final Map<Long, Runnable> backs = new LinkedHashMap<>();
    private long backNo;
    private static final int MOST_BACKS = 30;

    /** It is done already; the page shows "Hoàn tác" with it. EDT. */
    Map<String, Object> undoable(String said, Runnable back) {
        backs.put(++backNo, back);
        if (backs.size() > MOST_BACKS) {
            backs.remove(backs.keySet().iterator().next());
        }
        Map<String, Object> r = result(true, said);
        r.put("undo", backNo);
        return r;
    }

    private Map<String, Object> undo(long no) {
        Runnable back = backs.remove(no);
        if (back == null) {
            return result(false, "Không hoàn tác được nữa");
        }
        back.run();
        return result(true, "Đã hoàn tác");
    }

    /** V_16.21: what the page cannot do is done in Burp: the same thing is opened there and the window comes to the front. */
    private Map<String, Object> open(String what, String of, String role) {
        switch (what) {
            case "api" -> {
                ApiGroup g = ui.engine.group(WebReads.intOf(of));
                if (g == null) {
                    return result(false, "API này không còn trong extension");
                }
                ui.jumpToGroup(g, g.results().stream().filter(r -> r.roleKey().equals(role)).findFirst().orElse(null));
            }
            case "work" -> {
                Inbox.Kind k = ui.inbox.kinds().stream().filter(x -> x.title().equals(of)).findFirst().orElse(null);
                if (k == null) {
                    return result(false, "Không còn việc này");
                }
                SwingUtilities.invokeLater(() -> Ui.runSafe("Bản web", k.open()));          // a window that waits for its user must not keep the browser waiting
            }
            case "expected" -> SwingUtilities.invokeLater(() -> Ui.runSafe("Bản web", () -> ExpectedForm.open(ui)));
            case "styles" -> SwingUtilities.invokeLater(() -> Ui.runSafe("Bản web", () -> ServerEditor.manageStyles(ui)));
            case "settings" -> ui.selectTab(ui.settings.panel);
            case "roles" -> ui.selectTab(ui.roles.panel);
            case "server" -> ui.selectTab(ui.server.panel);
            case "list" -> ui.selectTab(ui.listPage.panel);
            default -> {
                return result(false, "Không rõ thao tác");
            }
        }
        front();
        return result(true, "Đã mở trong Burp");
    }

    /** The window of Burp, or what stands before it. */
    void front() {
        java.awt.Window w = SwingUtilities.getWindowAncestor(ui.root());
        if (w == null) {
            return;
        }
        if (w instanceof java.awt.Frame f && (f.getExtendedState() & java.awt.Frame.ICONIFIED) != 0) {
            f.setExtendedState(f.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        }
        w.toFront();
    }

    static Map<String, Object> result(boolean ok, String note) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", ok);
        m.put("note", note);
        return m;
    }
}
