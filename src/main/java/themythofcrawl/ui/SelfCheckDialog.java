package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.core.SelfCheck;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.12 "Tự kiểm tra" window (Cài đặt, Ctrl+K). What can be read on the EDT is read there ({@link #snapshot}); the
 * disk write test and Burp's scope lookups run in a SwingWorker ({@link #finish}); {@link SelfCheck} turns the facts
 * into lines. Nothing is sent to any web site and no token is read into the facts.
 */
final class SelfCheckDialog {
    private SelfCheckDialog() {
    }

    /** The cheap part, read on the EDT. */
    record Snapshot(String burpVersion, String workspaceLocation, boolean captureEnabled, boolean quietSend,
                    boolean heldForwardViaProxy, List<String> origins, boolean gateOn, String gateSentence, int gatePending,
                    int heldWaitMinutes, int rolesTotal, int rolesEnabled, List<String> rolesExpired,
                    boolean trackingConfigured, String trackingRound, boolean trackingTokenPresent, int webPort) {
    }

    static Snapshot snapshot(MainPanel ui) {
        Engine e = ui.engine;
        Config c = e.config();
        themythofcrawl.core.ProxyGate.Settings g = e.proxyGate();
        TrackingService tr = ui.tracking;
        TrackingConfig tc = tr == null ? null : tr.config();
        String burp = null;
        try {
            burp = ui.host == null ? null : ui.host.burpVersion();
        } catch (RuntimeException ex) {
            burp = "(không đọc được phiên bản)";
        }
        return new Snapshot(burp, e.workspaceLocation(), c.captureEnabled, c.quietSend, c.heldForwardViaProxy,
                origins(e.groups()), g.on(), g.sentence(), e.proxyQueue().pendingCount(), c.heldWaitMinutes,
                e.roles().count(), e.roles().enabledCount(),
                ui.roles == null ? List.of() : ui.roles.expiredEnabledRoles(),
                tc != null && tc.ready(), tc == null ? "" : tc.round(), tr != null && tr.tokens.present(),
                ui.web.port());
    }

    /** Distinct "scheme://host[:port]" of the captured APIs, in capture order. */
    static List<String> origins(List<ApiGroup> groups) {
        Set<String> out = new LinkedHashSet<>();
        for (ApiGroup g : groups) {
            Service s = g.service();
            if (s == null || s.host() == null || s.host().isBlank()) {
                continue;
            }
            boolean def = s.port() == (s.secure() ? 443 : 80);
            out.add((s.secure() ? "https://" : "http://") + s.host() + (def ? "" : ":" + s.port()));
        }
        return new ArrayList<>(out);
    }

    /** The slow part (disk, Burp scope): off the EDT. */
    static SelfCheck.Facts finish(Snapshot s, Engine e) {
        String loc = s.workspaceLocation();
        Path dir = null;
        try {
            if (loc != null && !loc.isBlank()) {
                Path p = Path.of(loc);
                dir = p.isAbsolute() ? p : null;
            }
        } catch (InvalidPathException ex) {
            dir = null;
        }
        boolean writable = dir != null && writable(dir);
        List<String> out = new ArrayList<>();
        for (String o : s.origins()) {
            if (!e.inBurpScope(o + "/")) {
                out.add(o);
            }
        }
        return new SelfCheck.Facts(s.burpVersion(), Diagnostics.VERSION, dir == null ? null : dir.toString(), writable,
                s.captureEnabled(), s.quietSend(), s.heldForwardViaProxy(), s.origins().size(), out,
                s.gateOn(), s.gateSentence(), s.gatePending(), s.heldWaitMinutes(),
                s.rolesTotal(), s.rolesEnabled(), s.rolesExpired(),
                s.trackingConfigured(), s.trackingRound(), s.trackingTokenPresent(), s.webPort());
    }

    /** Creates and deletes one empty file: the only sure way to know the folder takes writes. */
    static boolean writable(Path dir) {
        if (!Files.isDirectory(dir)) {
            return false;
        }
        try {
            Path t = Files.createTempFile(dir, ".jcrawl-selfcheck-", ".tmp");
            Files.deleteIfExists(t);
            return true;
        } catch (java.io.IOException | RuntimeException ex) {
            return false;
        }
    }

    static void open(MainPanel ui) {
        ui.engine.log("Tự kiểm tra: bắt đầu", null);
        Snapshot snap = snapshot(ui);
        JPanel body = new JPanel(new BorderLayout(0, Theme.SPACE_2));
        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        JLabel wait = Ui.muted("Đang kiểm tra...");
        list.add(wait);
        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getVerticalScrollBar().setUnitIncrement(16);
        body.add(sp, BorderLayout.CENTER);
        java.util.concurrent.atomic.AtomicReference<List<SelfCheck.Item>> result = new java.util.concurrent.atomic.AtomicReference<>();
        JDialog[] ref = new JDialog[1];
        body.add(Ui.flow(FlowLayout.RIGHT,
                Ui.secondaryBtn("Chép kết quả", Icons::copy, () -> {
                    if (result.get() != null) {
                        Ui.copyToClipboard(SelfCheck.report(result.get()));
                        ui.flash("Đã chép kết quả tự kiểm tra");
                    }
                }),
                Ui.secondaryBtn("Kiểm tra lại", null, () -> {
                    ref[0].dispose();
                    open(ui);
                }),
                Ui.accent("Đóng", t -> Icons.check(t.accent.onSolid()), t -> t.accent, () -> ref[0].dispose())),
                BorderLayout.SOUTH);
        ref[0] = ProjectDialogs.dialog(ui, "Tự kiểm tra",
                "Những gì JCrawl tự kiểm được trong Burp. Không gửi gì tới web đang test.", body, 820, 620);
        new SwingWorker<List<SelfCheck.Item>, Void>() {
            @Override
            protected List<SelfCheck.Item> doInBackground() {
                return SelfCheck.run(finish(snap, ui.engine));
            }

            @Override
            protected void done() {
                list.removeAll();
                try {
                    List<SelfCheck.Item> items = get();
                    result.set(items);
                    fill(list, items);
                    ui.engine.log("Tự kiểm tra: " + SelfCheck.summary(items), null);
                } catch (Exception ex) {
                    list.add(Ui.muted("Không kiểm tra được: " + ex.getMessage()));
                }
                list.revalidate();
                list.repaint();
            }
        }.execute();
        ref[0].setVisible(true);
    }

    static void fill(JPanel list, List<SelfCheck.Item> items) {
        Theme t = Theme.current();
        for (SelfCheck.Item it : items) {
            list.add(row(t, it));
        }
    }

    private static JPanel row(Theme t, SelfCheck.Item it) {
        Theme.Token tok = switch (it.level()) {
            case OK -> t.success;
            case WARN -> t.warning;
            case ERROR -> t.danger;
        };
        JPanel r = new JPanel(new GridBagLayout());
        r.setOpaque(false);
        r.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, t.border),
                BorderFactory.createEmptyBorder(Theme.SPACE_2, Theme.SPACE_1, Theme.SPACE_2, Theme.SPACE_1)));
        JLabel pill = new JLabel(it.level().label, SwingConstants.CENTER);
        pill.setOpaque(true);
        pill.setFont(t.smallBoldFont);
        pill.setBackground(tok.fill());
        pill.setForeground(tok.text());
        pill.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(tok.border()),
                BorderFactory.createEmptyBorder(2, 6, 2, 6)));
        pill.setPreferredSize(new Dimension(t.scaled(72), pill.getPreferredSize().height));
        JLabel area = Ui.bold(it.area());
        area.setPreferredSize(new Dimension(t.scaled(150), area.getPreferredSize().height));
        JTextArea msg = text(it.message(), t.baseFont, t.fg);
        GridBagConstraints g = new GridBagConstraints();
        g.anchor = GridBagConstraints.FIRST_LINE_START;
        g.insets = new Insets(0, 0, 0, Theme.SPACE_2);
        g.gridx = 0;
        g.gridy = 0;
        g.gridheight = 2;
        r.add(pill, g);
        g.gridx = 1;
        r.add(area, g);
        g.gridheight = 1;
        g.gridx = 2;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        r.add(msg, g);
        if (!it.fix().isEmpty()) {
            g.gridy = 1;
            r.add(text(it.fix(), t.smallFont, t.muted), g);
        }
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        r.setAlignmentX(0f);
        return r;
    }

    private static JTextArea text(String s, java.awt.Font f, java.awt.Color fg) {
        JTextArea a = new JTextArea(s);
        a.setEditable(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setOpaque(false);
        a.setBorder(BorderFactory.createEmptyBorder());
        a.setFont(f);
        a.setForeground(fg);
        a.setFocusable(false);
        return a;
    }
}
