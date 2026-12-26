package themythofcrawl.ui;

import java.awt.Component;

import themythofcrawl.model.Service;

/** V_16.22: an editor that also remembers what a button changed in it. Burp's own one takes any message it is given for one nobody has typed in. */
final class TypedViewer implements UiHost.Viewer {
    private final UiHost.Viewer in;
    private byte[] put;

    TypedViewer(UiHost.Viewer in) {
        this.in = in;
    }

    @Override
    public Component component() {
        return in.component();
    }

    @Override
    public void show(Service s, byte[] message) {
        put = null;
        in.show(s, message);
    }

    /** Shows it as if the user had typed it. */
    void put(Service s, byte[] message) {
        put = message == null ? null : message.clone();
        in.show(s, message);
    }

    @Override
    public byte[] edited() {
        byte[] b = in.edited();
        return b != null && b.length > 0 ? b : put == null ? null : put.clone();
    }
}
