package themythofcrawl.burp;

import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.ui.contextmenu.ContextMenuEvent;
import burp.api.montoya.ui.contextmenu.ContextMenuItemsProvider;
import themythofcrawl.app.Engine;
import themythofcrawl.model.Service;
import themythofcrawl.ui.BurpMenu;

/** Burp's right-click menu: tells {@link BurpMenu} what is selected, and reads it when a line is clicked. */
final class CloneMenuProvider implements ContextMenuItemsProvider {
    private final Supplier<themythofcrawl.ui.MainPanel> panel;

    CloneMenuProvider(Supplier<themythofcrawl.ui.MainPanel> panel) {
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

    /** Only looks at what is there: the messages are read after a click, off the EDT. */
    @Override
    public List<Component> provideMenuItems(ContextMenuEvent event) {
        themythofcrawl.ui.MainPanel ui = panel.get();
        List<HttpRequestResponse> sel = new ArrayList<>(event.selectedRequestResponses());
        event.messageEditorRequestResponse().ifPresent(m -> sel.add(m.requestResponse()));
        sel.removeIf(rr -> rr == null || rr.request() == null);
        if (ui == null || sel.isEmpty()) {
            return List.of();
        }
        String tool = tool(event);
        int answered = (int) sel.stream().filter(HttpRequestResponse::hasResponse).count();
        return BurpMenu.lines(ui, new BurpMenu.Picked(sel.size(), answered, () -> requests(sel), () -> originals(sel, tool)));
    }

    private static String tool(ContextMenuEvent event) {
        try {
            return event.toolType() == null ? "PROXY" : event.toolType().name();
        } catch (RuntimeException e) {
            return "PROXY";
        }
    }

    static List<Engine.Message> requests(List<HttpRequestResponse> sel) {
        List<Engine.Message> out = new ArrayList<>();
        for (HttpRequestResponse rr : sel) {
            var svc = rr.httpService();
            out.add(new Engine.Message(new Service(svc.host(), svc.port(), svc.secure()), rr.request().toByteArray().getBytes(),
                    rr.hasResponse() ? rr.response().toByteArray().getBytes() : null, rr.request().url()));
        }
        return out;
    }
}
