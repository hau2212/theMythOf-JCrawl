package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.ui.LoggerExportDialog.Row;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.21 "Đẩy lên server": the one question before past requests go to the server, wherever they were chosen: which way, which of them, one
 * button. Written ones cannot be taken back, so every line is seen first and a copy that is in the round already is not ticked. While they are
 * written each line says how far it is. Nothing is sent to the tested site. EDT.
 */
final class PushForm {
    /**
     * @param way    which way it goes, null = chosen here
     * @param ticked which are ticked at the start
     * @param pushed the caller remembers it went into this round
     * @param there  hears of each one that is in the round now
     */
    record Want(Boolean way, Predicate<Row> ticked, Predicate<Row> pushed, BiConsumer<Row, String> there) {
        static Want of(Boolean way, Predicate<Row> ticked) {
            return new Want(way, ticked, r -> false, (r, round) -> { });
        }
    }

    private static final DateTimeFormatter SHOW = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");

    final JPanel panel = new JPanel(new BorderLayout(0, Theme.SPACE_2));
    final SegmentedToggle way = ways();
    final TickTable<Integer> table = new TickTable<>("Request sẽ đẩy", new String[] {"Method", "Đường dẫn", "Mã", "Giờ", "Nguồn", "Tình trạng"},
            new int[] {74, 270, 44, 116, 262, 170}, () -> told());
    /** What the way means, or what is still missing for it. */
    final WrappedText about = new WrappedText(" ", t -> t.baseFont, t -> this.ready() ? t.fg : t.warning.text(), 700);
    final JLabel count = Ui.muted("");
    final JButton go = Ui.solidSend("Đẩy", t -> Icons.upload(t.send.onSolid()), () -> push());
    final JButton file = Ui.solidPrimary("Tạo file", t -> Icons.save(t.accent.onSolid()), () -> file());
    final JButton connect = Ui.solidPrimary("Nối với server...", null, () -> AutoPushDialog.open(ui()));
    final JButton stop = Ui.secondaryBtn("Dừng", t -> Icons.stop(t.fg), () -> stop());
    private final MainPanel ui;
    private final List<Row> rows;
    private final List<PushLook.Kind> known;
    private final Want want;
    private final boolean hosts;
    /** How it went with a line, by its place; missing = not tried. */
    private final Map<Integer, String> how = new java.util.HashMap<>();
    private final Map<Row, Integer> at = new IdentityHashMap<>();
    private AutoPushService.Job job;
    private int done, of, now = -1;
    /** Other words or other buttons: the window may need another height. */
    private Runnable changed = () -> { };
    private String shape = "";
    private Runnable close = () -> { };
    private BiConsumer<String, Boolean> say = (s, good) -> { };

    PushForm(MainPanel ui, List<Row> rows, List<PushLook.Kind> known, Want want) {
        this.ui = ui;
        this.rows = List.copyOf(rows);
        this.known = known;
        this.want = want;
        hosts = rows.stream().map(PushForm::host).distinct().count() > 1;
        for (int i = 0; i < rows.size(); i++) {
            at.put(rows.get(i), i);
        }
        way.setSelectedIndex(direct() ? 0 : 1, false);
        way.onChange(i -> {
            if (job != null) {
                way.setSelectedIndex(0, false);                         // it is on its way already
                return;
            }
            PushLook.direct(ui, i == 0);
            told();
        });
        build();
        fill();
        table.tick(java.util.stream.IntStream.range(0, rows.size()).filter(i -> want.ticked().test(rows.get(i)) && known.get(i) != PushLook.Kind.HERE).boxed().toList());
    }

    static SegmentedToggle ways() {
        SegmentedToggle s = new SegmentedToggle(
                SegmentedToggle.Option.of("Đẩy thẳng lên server", "JCrawl ghi vào round đang mở, giữ giờ gốc", t -> t.accent, null),
                SegmentedToggle.Option.of("Tạo file cho Logger++", "Tạo file để nhập vào Logger++, rồi Logger++ đẩy", t -> t.accent, null));
        s.setFixedHeight(Theme.CONTROL);
        s.getAccessibleContext().setAccessibleName("Đường đi");
        return s;
    }

    private MainPanel ui() {
        return ui;
    }

    private boolean direct() {
        return want.way() != null ? want.way() : PushLook.direct(ui);
    }

    private boolean ready() {
        return ui == null || !direct() || ui.autoPush.ready();
    }

    private static String host(Row r) {
        return r.service() == null ? "" : r.service().hostLabel();
    }

    private void build() {
        panel.setOpaque(false);
        SidePane.Stack top = new SidePane.Stack(Theme.SPACE_2);
        if (want.way() == null) {
            JPanel line = Ui.flow(FlowLayout.LEFT, new JLabel("Đường đi"), way);
            line.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, -4, 0, 0));
            top.add(line);
        }
        top.add(about);
        panel.add(top, BorderLayout.NORTH);
        JScrollPane s = MainPanel.scroll(table.table);
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(Math.max(150, Math.min(400, 34 + 28 * rows.size())))));
        panel.add(s, BorderLayout.CENTER);
        stop.setToolTipText("Dừng sau request đang ghi. Request đã ghi thì vẫn nằm trên server");
    }

    private void fill() {
        List<TickTable.Row<Integer>> l = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            String h = how.get(i);
            int st = r.status();
            Cell state = i == now ? Cell.chip("Đang đẩy", t -> t.info)
                    : h != null ? h.isEmpty() ? Cell.chip("Đã đẩy", t -> t.success) : Cell.chip(h, t -> t.danger)
                    : known.get(i).ordinal() >= PushLook.Kind.MISSING.ordinal() ? Cell.in(PushLook.words(known.get(i)), t -> t.neutral)
                    : Cell.chip(PushLook.words(known.get(i)), PushLook.tone(known.get(i)));
            Function<Theme, Theme.Token> edge = h != null ? h.isEmpty() ? t -> t.success : t -> t.danger : null;
            l.add(new TickTable.Row<>(i, job == null && (h == null || !h.isEmpty()), List.of(Cell.chip(r.method(), t -> t.method(r.method())),
                    Cell.mono((hosts ? host(r) : "") + r.pathQuery()), st == 0 ? Cell.of("") : Cell.in(String.valueOf(st), r.ok() ? t -> t.success : t -> t.danger),
                    Cell.of(r.requestTimeMs() > 0 ? SHOW.format(Instant.ofEpochMilli(r.requestTimeMs()).atZone(ZoneId.systemDefault())) : "không rõ"),
                    Cell.in(r.source() == null ? "" : r.source(), t -> t.neutral), state), edge));
        }
        table.show(l);
    }

    /** The ticked ones, in order. */
    private List<Integer> chosen() {
        return table.ticked().stream().sorted().toList();
    }

    private void told() {
        if (count == null || stop == null) {
            return;                                                     // still being built
        }
        boolean direct = direct(), ready = ready(), run = job != null;
        List<Integer> l = chosen();
        int n = l.size();
        long twice = l.stream().filter(i -> known.get(i) == PushLook.Kind.HERE).count();
        about.setText(!direct ? PushLook.FILE_WAY + ". File có token và cookie của request gốc, nhập xong thì xóa. Không gửi gì tới site."
                : !ready ? PushLook.notReady(ui) + ". Nối xong thì đẩy được ngay ở đây."
                : PushLook.into(ui) + ". Ghi đúng bản đã xảy ra, giữ giờ gốc. Không gửi lại tới site.");
        go.setVisible(direct && ready && !run);
        file.setVisible(!direct && !run);
        connect.setVisible(direct && !ready && !run);
        stop.setVisible(run);
        String what = HistoryPane.number(n) + " request";
        go.setText(n == 0 ? "Đẩy" : "Đẩy " + what);
        go.setEnabled(n > 0);
        file.setText(n == 0 ? "Tạo file" : "Tạo file " + what);
        file.setEnabled(n > 0);
        count.setText(run ? "Đang đẩy " + Math.min(done + 1, of) + " trên " + of
                : n == 0 ? "Chưa chọn request nào"
                : !direct ? ""
                : twice > 0 ? twice + " bản đã có trong round, đẩy nữa là có 2 bản" : "Server chỉ thêm, JCrawl không xóa lại được");
        String now = about.getText() + run + direct + ready;
        if (!now.equals(shape)) {
            shape = now;
            changed.run();
        }
    }

    private void file() {
        List<Row> l = chosen().stream().map(rows::get).toList();
        close.run();
        LoggerExportDialog.write(ui, l);
    }

    private void stop() {
        if (job != null) {
            job.stop();
            stop.setEnabled(false);
            count.setText("Đang dừng...");
        }
    }

    /** Writes the ticked ones, one after the other. What did not arrive stays ticked; it is tried again only when the user presses the button. */
    private void push() {
        List<Integer> l = chosen();
        if (l.isEmpty() || job != null || !ready()) {
            return;
        }
        boolean again = l.stream().anyMatch(i -> known.get(i) == PushLook.Kind.HERE);
        l.forEach(how::remove);
        done = 0;
        of = l.size();
        stop.setEnabled(true);
        job = ui.autoPush.push(l.stream().map(rows::get).toList(), again, new AutoPushService.Steps() {
            @Override
            public void there(Row r, String round) {
                how.put(at.get(r), "");
                done++;
                Set<Integer> on = table.ticked();
                on.remove(at.get(r));
                want.there().accept(r, round);
                table.tick(on);
            }

            @Override
            public void not(Row r, String why) {
                how.put(at.get(r), why == null || why.isBlank() ? "Chưa đẩy được" : why);
                done++;
            }

            @Override
            public void at(int n, Row r) {
                now = r == null ? -1 : at.get(r);
                fill();
                told();
                if (now >= 0) {
                    table.table.scrollRectToVisible(table.table.getCellRect(now, 0, true));
                } else {
                    count.setText("Đang đọc lại round để biết request nào đã tới");
                }
            }

            @Override
            public void end(AutoPushService.Sum s) {
                job = null;
                now = -1;
                fill();
                told();
                say.accept(s.say(), s.left() == 0);
            }
        });
        fill();
        told();
    }

    /** The states are looked up first, off the EDT: there can be thousands of rows. */
    static void open(MainPanel ui, List<Row> rows, Want want) {
        if (rows == null || rows.isEmpty()) {
            ui.info("Chưa có request nào có response để đẩy. Chọn dòng đã có response.");
            return;
        }
        List<Row> all = List.copyOf(rows);
        ui.background("push-look", () -> {
            PushLook look = new PushLook(ui);
            return all.stream().map(r -> want.pushed().test(r) ? PushLook.Kind.HERE : look.of(r)).toList();
        }, known -> show(ui, all, known, want));
    }

    private static void show(MainPanel ui, List<Row> rows, List<PushLook.Kind> known, Want want) {
        PushForm form = new PushForm(ui, rows, known, want);
        String host = form.hosts ? "" : host(rows.get(0));
        DialogFrame f = new DialogFrame(ui, "Đẩy lên server", HistoryPane.number(rows.size()) + " request đã xảy ra" + (host.isEmpty() ? "" : " ở " + host), 1020);
        f.fill(form.panel, 0);
        JButton cancel = f.closeButton("Đóng");
        f.beside(form.count);
        f.right(cancel, form.connect, form.file, form.stop, form.go);
        form.close = f::close;
        form.changed = () -> {
            f.enter(form.file.isVisible() ? form.file : form.connect.isVisible() ? form.connect : cancel);       // what is written stays: a stray Enter writes nothing
            f.fit();
        };
        form.shape = "";
        form.say = (s, good) -> f.say(s, good ? t -> t.success : t -> t.warning);
        Runnable follow = form::told;
        ui.autoPush.addListener(follow);
        f.onClose(() -> ui.autoPush.removeListener(follow));
        form.told();
        f.show();
    }
}
