package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.core.SelfCheck;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Clock;
import themythofcrawl.model.Service;
import themythofcrawl.server.TrackingConfig;
import themythofcrawl.ui.kit.BarButton;
import themythofcrawl.ui.kit.Pill;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.12, V_16.21 Cài đặt > Hỗ trợ > Tự kiểm tra: what JCrawl can check about itself, what is wrong first in colour, each with a button that leads
 * to where it is put right. What can be read on the EDT is read there ({@link #snapshot}); the disk write test and Burp's scope run on a thread of
 * their own ({@link #finish}). Nothing is sent to any web site and no token is read into the facts. EDT.
 */
final class CheckPage {
    final JPanel panel = new JPanel(new BorderLayout());
    final BarButton again = new BarButton("Kiểm tra lại").glyph(Icons::refresh);
    final BarButton copy = new BarButton("Chép kết quả").glyph(Icons::document);
    final SettingsPage.Lines lines = new SettingsPage.Lines();
    private final MainPanel ui;
    private final WrappedText about = WrappedText.muted("", 500);
    private List<SelfCheck.Item> items = List.of();
    private List<Row> rows = List.of();
    private boolean running, once, asked;

    CheckPage(MainPanel ui) {
        this.ui = ui;
        again.setToolTipText("Kiểm tra lại từ đầu. Không gửi gì tới web đang test");
        again.addActionListener(Ui.safe(e -> {
            asked = true;
            run();
        }));
        copy.setToolTipText("Chép kết quả dạng chữ, không có token");
        copy.addActionListener(Ui.safe(e -> {
            Ui.copyToClipboard(SelfCheck.report(items));
            ui.flash("Đã chép kết quả tự kiểm tra");
        }));
        copy.setEnabled(false);
        JScrollPane s = MainPanel.scroll(lines);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        panel.add(s);
        say("Chưa kiểm tra.");
    }

    Component[] tools() {
        return new Component[] {copy, again};
    }

    List<Row> rows() {
        return rows;
    }

    List<SelfCheck.Item> items() {
        return items;
    }

    boolean running() {
        return running;
    }

    private void say(String s) {
        about.setText(s);
        List<Component> l = new ArrayList<>(List.of(about));
        l.addAll(rows);
        lines.put(l);
        lines.revalidate();
    }

    /** The page is opened: everything may be different by now. */
    void shown() {
        run();
    }

    void run() {
        if (running) {
            once = true;                                              // something changed while it was looking: look again
            return;
        }
        running = true;
        again.setEnabled(false);
        say("Đang kiểm tra...");
        Snapshot snap = snapshot(ui);
        ui.background("check", () -> {
            try {
                SelfCheck.Facts f = finish(snap, ui.engine);
                outside = f.hostsOutOfScope();
                return SelfCheck.run(f);
            } catch (RuntimeException e) {
                return List.of(new SelfCheck.Item("Tự kiểm tra", SelfCheck.Level.ERROR, "Không kiểm tra được: " + DialogFrame.message(e), "Bấm Kiểm tra lại."));
            }
        }, l -> {
            running = false;
            if (once) {
                once = false;
                run();
                return;
            }
            again.setEnabled(true);
            show(l, "Kiểm tra lúc " + Clock.hms() + ": ");
            if (asked) {
                asked = false;
                ui.engine.log("Tự kiểm tra: " + SelfCheck.summary(l), null);
            }
        });
    }

    void show(List<SelfCheck.Item> l, String when) {
        items = l;
        copy.setEnabled(!l.isEmpty());
        rows = l.stream().map(i -> new Row(i, does(i))).toList();
        long bad = l.stream().filter(i -> i.level() != SelfCheck.Level.OK).count();
        say(when + (bad == 0 ? "cả " + l.size() + " mục đều đạt." : bad + " trong " + l.size() + " mục cần xem.") + " Không gửi gì tới web đang test.");
    }

    // ------------------------------------------------------------------ what can be done about it
    private JButton does(SelfCheck.Item i) {
        boolean ok = i.level() == SelfCheck.Level.OK;
        return switch (i.area()) {
            case SelfCheck.STORAGE -> ok ? null : button("Mở dự án...", ui::openProjectDialog);
            case SelfCheck.CAPTURE -> ok ? null : button("Bật Bắt", () -> {
                ui.update(c -> c.captureEnabled = true);
                run();
            });
            case SelfCheck.ROUTE -> ok ? null : button("Mở cài đặt này", () -> ui.settings.show(ui.engine.config().quietSend ? "quiet_send" : "held_forward_via_proxy"));
            case SelfCheck.SCOPE -> ok ? null : button("Chép các host", () -> {
                List<String> out = outside;
                Ui.copyToClipboard(String.join("\n", out));
                ui.flash("Đã chép " + out.size() + " host ngoài Target Scope");
            });
            case SelfCheck.GATE -> ok ? null : button("Mở hàng chờ", () -> ProxyInterceptDialog.showFloating(ui));
            case SelfCheck.ROLES -> ok ? null : button("Mở Vai trò", () -> ui.selectTab(ui.roles.panel));
            case SelfCheck.TRACKING -> ok ? null : button("Kết nối server...", () -> TrackingDialog.open(ui, ui.tracking));
            default -> null;
        };
    }

    private static JButton button(String words, Runnable run) {
        JButton b = Ui.tall(Ui.secondaryBtn(words, null, run));
        b.putClientProperty(Reachable.NOT_LISTED, Boolean.TRUE);
        return b;
    }

    /** One thing that was checked: how it stands, what it is, what was found, how it is put right. */
    static final class Row extends JPanel implements SettingsPage.Fits {
        private static final long serialVersionUID = 1L;
        final transient SelfCheck.Item of;
        final Pill level;
        final JLabel area;
        final WrappedText found, fix;
        final JButton does;

        Row(SelfCheck.Item of, JButton does) {
            super(null);
            this.of = of;
            this.does = does;
            setOpaque(false);
            level = Pill.badge(of.level().label, tone(of.level()));
            area = Ui.bold(of.area());
            found = WrappedText.body(of.message(), 400);
            fix = WrappedText.muted(of.fix(), 400);
            add(level);
            add(area);
            add(found);
            if (!of.fix().isEmpty()) {
                add(fix);
            }
            if (does != null) {
                add(does);
            }
            getAccessibleContext().setAccessibleName(of.level().label + ": " + of.area());
            getAccessibleContext().setAccessibleDescription(of.message() + " " + of.fix());
        }

        static Function<Theme, Theme.Token> tone(SelfCheck.Level l) {
            return switch (l) {
                case OK -> t -> t.success;
                case WARN -> t -> t.warning;
                case ERROR -> t -> t.danger;
            };
        }

        @Override
        public int high(int width, boolean place) {
            Theme t = Theme.current();
            int pad = t.scaled(Theme.SPACE_4), gap = t.scaled(Theme.SPACE_3), y = t.scaled(10), chip = t.scaled(78), name = t.scaled(150);
            int ph = level.getPreferredSize().height, ah = area.getPreferredSize().height, first = Math.max(ph, ah);
            int bw = does == null ? 0 : does.getPreferredSize().width, bh = does == null ? 0 : does.getPreferredSize().height;
            boolean slim = width < t.scaled(640);
            int x = slim ? pad : pad + chip + gap + name + gap;
            int wide = Math.max(60, Math.min(t.scaled(720), width - pad - x - (slim || bw == 0 ? 0 : bw + gap)));
            int at = slim ? y + first + t.scaled(Theme.SPACE_1) : y + Math.max(0, (first - area.getFontMetrics(found.getFont()).getHeight()) / 2);
            int fh = found.heightAt(wide), xh = of.fix().isEmpty() ? 0 : fix.heightAt(wide);
            if (place) {
                level.setBounds(pad, y + (first - ph) / 2, level.getPreferredSize().width, ph);
                area.setBounds(pad + chip + gap, y + (first - ah) / 2, slim ? Math.max(1, width - 2 * pad - chip - gap) : name, ah);
                found.setBounds(x, at, wide, fh);
                fix.setBounds(x, at + fh + t.scaled(2), wide, xh);
            }
            int end = at + fh + (xh == 0 ? 0 : t.scaled(2) + xh);
            if (does != null) {
                int by = slim ? end + t.scaled(Theme.SPACE_2) : y - t.scaled(4);
                if (place) {
                    does.setBounds(slim ? pad : width - pad - bw, by, bw, bh);
                }
                end = Math.max(end, by + bh);
            }
            return Math.max(end, y + first) + t.scaled(10) + 1;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme t = Theme.current();
            if (of.level() != SelfCheck.Level.OK) {
                Theme.Token k = tone(of.level()).apply(t);
                Color was = g.getColor();
                g.setColor(k.solidFill());
                g.fillRect(0, 0, t.scaled(4), getHeight() - 1);
                g.setColor(was);
            }
            g.setColor(t.border);
            g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
        }
    }

    // ------------------------------------------------------------------ the facts
    /** The cheap part, read on the EDT. */
    record Snapshot(String burpVersion, String workspaceLocation, boolean captureEnabled, boolean quietSend,
                    boolean heldForwardViaProxy, List<String> origins, boolean gateOn, String gateSentence, int gatePending,
                    int heldWaitMinutes, int rolesTotal, int rolesEnabled, List<String> rolesExpired,
                    boolean trackingConfigured, String trackingRound, boolean trackingTokenPresent, int webPort) {
    }

    /** The hosts outside Burp's scope, as found the last time. */
    private volatile List<String> outside = List.of();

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
}
