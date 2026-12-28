package themythofcrawl.ui.kit;

import java.awt.Component;

import javax.swing.ComboBoxModel;
import javax.swing.JComboBox;
import javax.swing.ListCellRenderer;
import javax.swing.SwingUtilities;

/** V_16.24: a {@link JComboBox} that keeps the extension's own renderer, see {@link ThemedList}: otherwise a choice reads like the name of a constant. */
public class ThemedCombo<E> extends JComboBox<E> {
    private static final long serialVersionUID = 1L;

    private final boolean ready;
    private transient ListCellRenderer<? super E> own;

    public ThemedCombo() {
        super();
        ready = true;
    }

    public ThemedCombo(E[] values) {
        super(values);
        ready = true;
    }

    public ThemedCombo(ComboBoxModel<E> model) {
        super(model);
        ready = true;
    }

    /** Only a renderer of the extension is taken once there is one. */
    @Override
    public void setRenderer(ListCellRenderer<? super E> x) {
        if (ready && ThemedTree.isExtensionRenderer(x)) {
            own = x;
        }
        super.setRenderer(own == null ? x : own);
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (ready && own != null) {
            if (own instanceof Component c) {
                SwingUtilities.updateComponentTreeUI(c);
            }
            super.setRenderer(own);
        }
    }
}
