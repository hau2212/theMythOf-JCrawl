package themythofcrawl.ui.kit;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.JComponent;

/** V_16.17: a component that paints itself. A bare {@link JComponent} has no accessible context, so naming it for a screen reader throws. */
public class Drawn extends JComponent {
    private static final long serialVersionUID = 1L;
    private final transient AccessibleRole role;

    public Drawn(AccessibleRole role) {
        this.role = role;
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                private static final long serialVersionUID = 1L;

                @Override
                public AccessibleRole getAccessibleRole() {
                    return role == null ? AccessibleRole.PANEL : role;
                }
            };
        }
        return accessibleContext;
    }
}
