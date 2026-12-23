package themythofcrawl.burp;

import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import javax.swing.JMenuItem;

import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.ui.contextmenu.ContextMenuEvent;
import burp.api.montoya.ui.contextmenu.ContextMenuItemsProvider;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Text;
import themythofcrawl.model.Branch;
import themythofcrawl.model.Service;

/** Burp's right-click menu: clone the selected messages into a JCrawl branch (work goes to the capture thread). */
final class CloneMenuProvider implements ContextMenuItemsProvider {
    private final Engine engine;
    private final Supplier<Component> dialogParent;
    private final Supplier<themythofcrawl.ui.MainPanel> panel;

    CloneMenuProvider(Engine engine, Supplier<Component> dialogParent) {
        this(engine, dialogParent, () -> null);
    }

    CloneMenuProvider(Engine engine, Supplier<Component> dialogParent, Supplier<themythofcrawl.ui.MainPanel> panel) {
        this.engine = engine;
        this.dialogParent = dialogParent;
        this.panel = panel;
    }

    /**
     * V_13.9 "Đưa bản gốc sang Logger++": the selected messages AS THEY HAPPENED (original request, original response,
     * original time from Burp's timing data). Nothing is sent again.
     */
    static List<themythofcrawl.ui.LoggerExportDialog.Row> originals(List<HttpRequestResponse> sel, String tool) {
        List<themythofcrawl.ui.LoggerExportDialog.Row> out = new ArrayList<>();
        for (HttpRequestResponse rr : sel) {
            if (rr == null || rr.request() == null || !rr.hasResponse() || rr.response() == null) {
                continue;
            }
            var svc = rr.httpService();
            long sent = 0;
            long done = 0;
            try {
                var td = rr.timingData();
                if (td != null && td.isPresent()) {
                    sent = td.get().timeRequestSent().toInstant().toEpochMilli();
                    var end = td.get().timeBetweenRequestSentAndEndOfResponse();
                    done = end == null ? sent : sent + end.toMillis();
                }
            } catch (RuntimeException ignored) {
                // no timing in this Burp: the time of the click is used
            }
            out.add(new themythofcrawl.ui.LoggerExportDialog.Row(new Service(svc.host(), svc.port(), svc.secure()),
                    rr.request().toByteArray().getBytes(), rr.response().toByteArray().getBytes(), sent, done, tool,
                    "Burp " + tool.toLowerCase(java.util.Locale.ROOT)));
        }
        return out;
    }

    @Override
    public List<Component> provideMenuItems(ContextMenuEvent event) {
        List<HttpRequestResponse> sel = new ArrayList<>(event.selectedRequestResponses());
        event.messageEditorRequestResponse().ifPresent(m -> sel.add(m.requestResponse()));
        List<Engine.Message> ms = new ArrayList<>();
        for (HttpRequestResponse rr : sel) {
            if (rr.request() == null) {
                continue;
            }
            var svc = rr.httpService();
            ms.add(new Engine.Message(new Service(svc.host(), svc.port(), svc.secure()),
                    rr.request().toByteArray().getBytes(),
                    rr.hasResponse() ? rr.response().toByteArray().getBytes() : null, rr.request().url()));
        }
        if (ms.isEmpty()) {
            return List.of();
        }
        String tool;
        try {
            tool = event.toolType() == null ? "PROXY" : event.toolType().name();
        } catch (RuntimeException e) {
            tool = "PROXY";
        }
        String toolName = tool;
        long withResponse = sel.stream().filter(rr -> rr != null && rr.hasResponse()).count();
        Branch cur = engine.activeBranch();
        List<Component> items = new ArrayList<>();
        JMenuItem a = new JMenuItem(Text.EXT_NAME + ": Clone to '" + cur.name() + "' (" + ms.size() + " message(s))");
        a.addActionListener(e -> engine.submitManual(ms, false, cur.id()));
        JMenuItem b = new JMenuItem(Text.EXT_NAME + ": Clone to NEW Group Path... (" + ms.size() + " message(s))");
        b.addActionListener(e -> {
            Object name = themythofcrawl.ui.Ask.showInputDialog(dialogParent.get(),
                    "Nhập đường dẫn nhánh (VD: Toppage > menu > button \"Search\"):", cur.name());
            if (name != null && !name.toString().isBlank()) {
                engine.submitManual(ms, false, engine.startNewBranch(name.toString()).id());
            }
        });
        JMenuItem c = new JMenuItem(Text.EXT_NAME + ": Clone to '" + cur.name() + "' (apply capture filters + dedup)");
        c.addActionListener(e -> engine.submitManual(ms, true, cur.id()));
        if (withResponse > 0 && panel.get() != null) {
            // V_15.12: gather past exchanges one click at a time, edit the list in JCrawl, export / push when ready
            JMenuItem pl = new JMenuItem(Text.EXT_NAME + ": Thêm vào Danh sách đẩy (" + withResponse + " request, KHÔNG gửi lại)"
                    + (panel.get().pushListSize() > 0 ? " - đang có " + panel.get().pushListSize() : ""));
            pl.addActionListener(e -> panel.get().addToPushList(originals(sel, toolName)));
            items.add(pl);
            JMenuItem lp = new JMenuItem(Text.EXT_NAME + ": Đưa bản gốc sang Logger++ (lên server, KHÔNG gửi lại) ("
                    + withResponse + " request)");
            lp.addActionListener(e -> themythofcrawl.ui.LoggerExportDialog.open(panel.get(), originals(sel, toolName)));
            items.add(lp);
            // V_14.10: straight to the round's Elastic index (as Logger++ writes), no resend, no Logger++ step
            JMenuItem sv = new JMenuItem(Text.EXT_NAME + ": Đẩy lên server ngay (KHÔNG gửi lại) (" + withResponse + " request)"
                    + (panel.get().autoPushReady() ? "" : " - cần cấu hình"));
            sv.addActionListener(e -> panel.get().pushToServerNow(originals(sel, toolName)));
            items.add(sv);
        }
        if (ms.size() == 1 && panel.get() != null) {
            // V_16.14: the part of this path that changes; nothing is sent, nothing is captured
            JMenuItem mk = new JMenuItem(Text.EXT_NAME + ": Đánh dấu {id} trong đường dẫn...");
            Engine.Message one = ms.get(0);
            String path = sel.stream().filter(rr -> rr != null && rr.request() != null).findFirst().map(rr -> rr.request().path()).orElse("/");
            mk.addActionListener(e -> panel.get().markPath(one.service(), path));
            items.add(mk);
        }
        items.add(a);
        items.add(b);
        items.add(c);
        return items;
    }
}
