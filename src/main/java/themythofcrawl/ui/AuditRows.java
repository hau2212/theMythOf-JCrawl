package themythofcrawl.ui;

import themythofcrawl.core.AuditLevel;

/** A table model whose rows have an audit colour and an optional branch accent. */
public interface AuditRows {
    AuditLevel levelAt(int modelRow);

    default Object accentAt(int modelRow) {
        return null;
    }

    /** V_16.15: colour of the stripe at the start of the row; null = from {@link #accentAt}. */
    default java.awt.Color stripeAt(themythofcrawl.ui.theme.Theme th, int modelRow) {
        return null;
    }

    /** V_16.15: true for a row that is not part of the work right now (see {@link TreeTab}): shown in grey, works as usual. */
    default boolean dimmedAt(int modelRow) {
        return false;
    }
}
