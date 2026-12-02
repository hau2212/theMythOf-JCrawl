package themythofcrawl.burp;

import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import javax.swing.JMenuItem;
import javax.swing.JOptionPane;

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

    CloneMenuProvider(Engine engine, Supplier<Component> dialogParent) {
        this.engine = engine;
        this.dialogParent = dialogParent;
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
        Branch cur = engine.activeBranch();
        List<Component> items = new ArrayList<>();
        JMenuItem a = new JMenuItem(Text.EXT_NAME + ": Clone to '" + cur.name() + "' (" + ms.size() + " message(s))");
        a.addActionListener(e -> engine.submitManual(ms, false, cur.id()));
        JMenuItem b = new JMenuItem(Text.EXT_NAME + ": Clone to NEW Group Path... (" + ms.size() + " message(s))");
        b.addActionListener(e -> {
            Object name = JOptionPane.showInputDialog(dialogParent.get(),
                    "Nhập đường dẫn nhánh (VD: Toppage > menu > button \"Search\"):", cur.name());
            if (name != null && !name.toString().isBlank()) {
                engine.submitManual(ms, false, engine.startNewBranch(name.toString()).id());
            }
        });
        JMenuItem c = new JMenuItem(Text.EXT_NAME + ": Clone to '" + cur.name() + "' (apply capture filters + dedup)");
        c.addActionListener(e -> engine.submitManual(ms, true, cur.id()));
        items.add(a);
        items.add(b);
        items.add(c);
        return items;
    }
}
