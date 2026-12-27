package themythofcrawl;

import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import themythofcrawl.ui.theme.Theme;

/** V_16.23: a class of tests that changes the theme or the size of the letters does not change them for the classes after it. */
public final class SameLookForAll implements BeforeAllCallback, AfterAllCallback {
    private static final ExtensionContext.Namespace MINE = ExtensionContext.Namespace.create(SameLookForAll.class);

    @Override
    public void beforeAll(ExtensionContext c) throws Exception {
        if (swing(c)) {
            SwingUtilities.invokeAndWait(() -> c.getStore(MINE).put("look", UIManager.getLookAndFeel()));
        }
    }

    @Override
    public void afterAll(ExtensionContext c) throws Exception {
        if (c.getStore(MINE).get("look") instanceof LookAndFeel was) {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    if (UIManager.getLookAndFeel() != was) {
                        UIManager.setLookAndFeel(was);
                    }
                    Theme.setFontScaleMultiplier(1f);
                } catch (javax.swing.UnsupportedLookAndFeelException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }

    /** The classes about the core start no window system. */
    private static boolean swing(ExtensionContext c) {
        return c.getRequiredTestClass().getName().startsWith("themythofcrawl.ui.");
    }
}
