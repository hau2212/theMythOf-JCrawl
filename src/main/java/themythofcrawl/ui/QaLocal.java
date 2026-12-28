package themythofcrawl.ui;

import java.util.function.Supplier;

import javax.swing.SwingUtilities;

import themythofcrawl.app.Engine;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.RoundTake;

/** V_16.17: the questions of the open workspace for work that runs in the background: they are only changed on the EDT. */
final class QaLocal implements RoundTake.Local {
    private final MainPanel ui;

    QaLocal(MainPanel ui) {
        this.ui = ui;
    }

    private <T> T edt(Supplier<T> s) {
        if (SwingUtilities.isEventDispatchThread()) {
            return s.get();
        }
        Object[] r = new Object[1];
        try {
            SwingUtilities.invokeAndWait(() -> r[0] = s.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("bị dừng giữa chừng", e);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        }
        @SuppressWarnings("unchecked")
        T t = (T) r[0];
        return t;
    }

    static Engine.QaRow row(Engine engine, String id) {
        return engine.qaRows().stream().filter(r -> r.item().id().equals(id)).findFirst().orElse(null);
    }

    @Override
    public QaItem get(String id) {
        return edt(() -> {
            Engine.QaRow r = row(ui.engine, id);
            return r == null ? null : r.item();
        });
    }

    @Override
    public void put(QaItem q) {
        edt(() -> {
            Engine.QaRow r = row(ui.engine, q.id());
            return r == null || ui.engine.keepQa(r.group(), q);
        });
    }

    @Override
    public boolean picture(String id, byte[] image) {
        return edt(() -> ProjectService.attachClientImage(ui, id, image));
    }
}
