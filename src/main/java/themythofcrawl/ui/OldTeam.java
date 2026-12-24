package themythofcrawl.ui;

import javax.swing.JDialog;

/** The way of working together from before the project (a shared folder, a LAN room, its own board). Kept for teams that still use it. */
final class OldTeam {
    private final InventoryBoardPanel board;
    private final MainPanel ui;
    private JDialog window;

    OldTeam(MainPanel ui) {
        this.ui = ui;
        board = new InventoryBoardPanel(ui);
    }

    /** APIs came or changed. */
    void changed() {
        board.changed();
    }

    void open() {
        if (window == null || !window.isDisplayable()) {
            window = new JDialog(Ui.ownerWindow(ui.root()), "Làm chung kiểu cũ, phòng LAN", java.awt.Dialog.ModalityType.MODELESS);
            window.getContentPane().add(board);
            window.setSize(1100, 720);
            window.setLocationRelativeTo(ui.root());
            WindowHabits.on(window, "old-team");
        }
        window.setVisible(true);
        window.toFront();
    }

    void close() {
        if (window != null) {
            window.dispose();
        }
    }
}
