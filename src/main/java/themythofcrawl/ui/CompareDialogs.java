package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextField;

import themythofcrawl.app.Compare;
import themythofcrawl.app.Compare.Entry;
import themythofcrawl.app.Compare.Group;
import themythofcrawl.app.Compare.View;
import themythofcrawl.core.Decisions.Look;
import themythofcrawl.core.Decisions.Since;
import themythofcrawl.core.PushMemory;
import themythofcrawl.core.Text;
import themythofcrawl.model.Exchange;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.TickTable.Row;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/** V_16.16: what "Đối chiếu" asks before it goes on: which hosts count, what is passed over and why, what goes to the server. */
final class CompareDialogs {
    private CompareDialogs() {
    }

    static JScrollPane list(TickTable<?> t, int height) {
        return scroll(t.table, height);
    }

    static JScrollPane scroll(javax.swing.JTable t, int height) {
        JScrollPane s = MainPanel.scroll(t);
        s.setPreferredSize(new Dimension(200, Theme.current().scaled(height)));
        s.setMinimumSize(new Dimension(200, Theme.current().scaled(120)));
        return s;
    }

    // ------------------------------------------------------------------ hosts
    /** "Chọn host để đối chiếu". */
    static final class Hosts {
        final DialogFrame frame;
        final SegmentedToggle which = new SegmentedToggle("Tất cả", "Trong scope", "Đang chọn");
        final SearchField search = new SearchField("Tìm host, hoặc gõ mẫu như *.example.test", 24);
        final TickTable<String> table;
        final JButton byScope;
        final JCheckBox noFiles = new JCheckBox("Bỏ ảnh, css, js, font");
        final JCheckBox noOptions = new JCheckBox("Bỏ OPTIONS, HEAD");
        final JCheckBox answered = new JCheckBox("Bỏ request không có trả lời");
        final JComboBox<String> since = new JComboBox<>(new String[] {"Toàn bộ history", "Hôm nay", "Từ lần đối chiếu trước"});
        final JButton ok;
        private final JLabel count = Ui.muted("");
        private final WrappedText mode = WrappedText.muted("", 600);
        private final List<Compare.Host> all;
        private final Set<String> fresh;
        private final boolean listed;
        private boolean scope;
        private boolean setting;

        Hosts(MainPanel ui, List<Compare.Host> all, Set<String> picked, Collection<String> fresh, Look look, BiConsumer<Set<String>, Look> chosen) {
            this.all = all;
            this.fresh = Set.copyOf(fresh);
            this.listed = look.listed();
            frame = new DialogFrame(ui, "Chọn host để đối chiếu", "Áp dụng cho cả ba nơi: Burp history, extension và server", 880);
            table = new TickTable<>("Các host", new String[] {"Host", "Scope", "Request", "API"}, new int[] {420, 130, 100, 80}, this::ticked);
            byScope = Ui.secondaryBtn("Chọn theo scope", t -> Icons.target(t.fg), this::scope);
            byScope.setToolTipText("Lấy đúng scope trong Burp (Target > Scope), kể cả khi chỉ một phần của host nằm trong scope");
            which.setFixedHeight(Theme.CONTROL);
            JPanel top = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
            top.setOpaque(false);
            top.add(which, BorderLayout.WEST);
            top.add(search, BorderLayout.CENTER);
            top.add(byScope, BorderLayout.EAST);
            frame.add(top, Theme.SPACE_2);
            frame.fill(list(table, 330), Theme.SPACE_1);
            frame.add(mode, Theme.SPACE_2);
            noFiles.setSelected(!look.files());
            noOptions.setSelected(!look.options());
            answered.setSelected(!look.silent());
            since.setSelectedIndex(look.since().ordinal());
            JLabel from = new JLabel("Tính");
            from.setLabelFor(since);
            JPanel more = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_3, Theme.SPACE_1));
            more.setOpaque(false);
            more.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, -Theme.SPACE_3, 0, 0));
            for (JCheckBox b : new JCheckBox[] {noFiles, noOptions, answered}) {
                b.setOpaque(false);
                more.add(b);
            }
            more.add(from);
            more.add(since);
            frame.add(more, Theme.SPACE_1);
            ok = Ui.solidPrimary("Đối chiếu", null, () -> {
                Set<String> hosts = table.ticked();
                Look how = new Look(scope, !noFiles.isSelected(), !noOptions.isSelected(), !answered.isSelected(), Since.values()[since.getSelectedIndex()], listed);
                frame.close();
                chosen.accept(hosts, how);
            });
            frame.beside(count).right(frame.closeButton("Hủy"), ok);
            which.onChange(i -> fill());
            search.onChange(q -> fill());
            Ui.key(search, "DOWN", () -> {
                table.table.requestFocusInWindow();
                table.table.changeSelection(0, 0, false, false);
            });
            scope = look.byScope();
            setting = true;
            table.tick(scope ? inScope() : picked);
            setting = false;
            ticked();
            fill();
        }

        private List<String> inScope() {
            return all.stream().filter(Compare.Host::scope).map(Compare.Host::name).toList();
        }

        void scope() {
            if (inScope().isEmpty()) {
                frame.say("Scope của Burp chưa có host nào trong danh sách này. Thêm ở Target > Scope, hoặc chọn tay.", t -> t.warning);
                return;
            }
            scope = true;
            setting = true;
            table.tick(inScope());
            setting = false;
            ticked();
        }

        private void ticked() {
            if (count == null || ok == null) {
                return;
            }
            Set<String> on = table.ticked();
            scope &= setting || on.equals(Set.copyOf(inScope()));
            int n = on.size();
            count.setText("Đã chọn " + n + " / " + all.size() + " host. Nhớ cho workspace này.");
            ok.setText(n == 0 ? "Chọn ít nhất 1 host" : "Đối chiếu " + n + " host");
            ok.setEnabled(n > 0);
            mode.setText(scope ? "Đang theo scope của Burp: chỉ tính URL nằm trong scope, host mới vào scope thì tự tính thêm."
                    : "Tính cả host đã chọn. Host mới xuất hiện sau này sẽ được báo, không tự thêm.");
            which.setOptionText(0, "Tất cả " + all.size());
            which.setOptionText(1, "Trong scope " + inScope().size());
            which.setOptionText(2, "Đang chọn " + n);
        }

        private void fill() {
            String q = search.getText().trim().toLowerCase(Locale.ROOT);
            Pattern p = !q.contains("*") ? null
                    : Pattern.compile(java.util.Arrays.stream(q.split("\\*", -1)).map(Pattern::quote).collect(java.util.stream.Collectors.joining(".*")));
            Set<String> on = table.ticked();
            NumberFormat f = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi"));
            List<Row<String>> rows = new ArrayList<>();
            for (Compare.Host h : all) {
                boolean shown = which.selectedIndex() == 0 || (which.selectedIndex() == 1 ? h.scope() : on.contains(h.name()));
                if (shown && (q.isEmpty() || (p == null ? h.name().contains(q) : p.matcher(h.name()).matches()))) {
                    rows.add(new Row<>(h.name(), true, List.of(Cell.mono(h.name() + (fresh.contains(h.name()) ? " (mới)" : "")),
                            h.scope() ? Cell.chip("Trong scope", t -> t.success) : Cell.in("Ngoài scope", t -> t.neutral),
                            Cell.of(f.format(h.requests())), Cell.of(f.format(h.apis())))));
                }
            }
            table.show(rows);
            frame.say(rows.isEmpty() ? q.isEmpty() ? "Chưa có host nào ở đây" : "Không có host nào khớp chữ đang tìm" : "", null);
        }
    }

    // ------------------------------------------------------------------ passing over
    /** "Bỏ qua API này": only these, or every API of the same directory, and why. */
    static final class Ignore {
        static final List<String> WHY = List.of("Không phải API cần test", "Ngoài phạm vi", "Người khác làm", "Lý do khác");
        final DialogFrame frame;
        final JRadioButton these;
        final JRadioButton form;
        final SegmentedToggle why = new SegmentedToggle(WHY.toArray(new String[0]));
        final JTextField other = new JTextField(30);
        final JButton ok;

        /** {@code chosen} hears the directory, null = only these, and the reason. */
        Ignore(MainPanel ui, View v, List<Entry> of, BiConsumer<String, String> chosen) {
            Entry one = of.size() == 1 ? of.get(0) : null;
            String dir = one == null ? null : Compare.directory(one);
            frame = new DialogFrame(ui, one == null ? "Bỏ qua " + of.size() + " API" : "Bỏ qua API này", "Chỉ ẩn khỏi trang Đối chiếu, không xóa ở đâu cả", 600);
            these = new JRadioButton(one == null ? "Chỉ các API đã chọn" : "Chỉ API này", true);
            form = new JRadioButton("Mọi API dạng này");
            ButtonGroup g = new ButtonGroup();
            g.add(these);
            g.add(form);
            frame.add(these, 0);
            frame.add(indent(one == null ? "API khác không bị ảnh hưởng" : one.ask() == null ? one.method() + " " + one.template() : String.join("\n", one.forms()), one != null), Theme.SPACE_2);
            if (dir != null) {
                long n = v.groups().values().stream().flatMap(List::stream).filter(x -> Compare.below(x, one.host(), dir)).count();
                frame.add(form, 0);
                frame.add(indent(one.host() + dir + "*, mọi method, " + n + " API đang có và cả API mới sau này", true), Theme.SPACE_3);
            }
            why.setFixedHeight(Theme.CONTROL);
            why.setSelectedIndex(one != null && one.group() == Group.SERVER && one.best() == null ? 2 : 0, false);
            other.setEnabled(false);
            other.getAccessibleContext().setAccessibleName("Lý do khác");
            JLabel l = new JLabel("Lý do");
            l.setFont(Theme.current().boldFont);
            frame.add(l, Theme.SPACE_1);
            JPanel w = new JPanel(new BorderLayout());
            w.setOpaque(false);
            w.add(why, BorderLayout.WEST);
            frame.add(w, Theme.SPACE_2);
            frame.add(other, Theme.SPACE_2);
            other.setVisible(false);
            why.onChange(i -> {
                other.setVisible(i == WHY.size() - 1);
                other.setEnabled(i == WHY.size() - 1);
                if (frame.dialog.isShowing()) {
                    frame.fit();
                }
                other.requestFocusInWindow();
            });
            ok = Ui.solidPrimary("Bỏ qua", null, () -> {
                int i = why.selectedIndex();
                String reason = i == WHY.size() - 1 && !Text.blank(other.getText()) ? other.getText().trim() : WHY.get(i);
                frame.close();
                chosen.accept(form.isSelected() ? dir : null, reason);
            });
            frame.right(frame.closeButton("Hủy"), ok);
        }

        private static JPanel indent(String s, boolean mono) {
            JPanel p = new JPanel(new BorderLayout());
            p.setOpaque(false);
            p.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, Theme.SPACE_6, 0, 0));
            p.add(mono ? SidePane.text(s, t -> t.monoSmallFont, t -> t.neutral) : WrappedText.muted(s, 400));
            return p;
        }
    }

    // ------------------------------------------------------------------ pushing
    /** Reads what is stored for these APIs. Not on the EDT. */
    static Map<Entry, LoggerExportDialog.Row> stored(List<Entry> of) {
        Map<Entry, LoggerExportDialog.Row> out = new LinkedHashMap<>();
        for (Entry x : of) {
            List<LoggerExportDialog.Row> r = x.line() == null ? List.of() : LoggerExportDialog.fromGroups(List.of(x.line()));
            if (!r.isEmpty()) {
                out.put(x, r.get(0));
            }
        }
        return out;
    }

    /** What is pushed. {@code gone}: somebody else pushed these meanwhile. */
    record Push(Map<Entry, LoggerExportDialog.Row> rows, List<Entry> gone, boolean again) {
    }

    /** "Đẩy lên server": every line is seen before it is written, because nothing can be taken back. */
    static final class Send {
        final DialogFrame frame;
        final TickTable<String> table;
        final JButton ok;
        final JButton cancel;
        final JButton setup;
        private final JLabel count = Ui.muted("");
        private final Map<String, Entry> of = new LinkedHashMap<>();
        private final MainPanel ui;
        private final boolean ready;

        Send(MainPanel ui, List<Entry> all, Consumer<Push> go) {
            this.ui = ui;
            all.forEach(x -> of.put(x.key(), x));
            List<String> missing = ui.autoPush.missing();
            ready = missing.isEmpty();
            frame = new DialogFrame(ui, ready ? "Đẩy lên server, round " + ui.autoPush.index() : "Đẩy lên server", all.size() + " API chưa có trong round", 860);
            if (!ready) {
                frame.add(DialogFrame.note("Chưa đẩy thẳng được: chưa có " + String.join(", ", missing)
                        + ". Nhập trong cấu hình, hoặc xuất file rồi nhập vào Logger++ (Options > Import Json, rồi Re Push).", t -> t.warning));
            }
            frame.add(WrappedText.body("Đẩy đúng request và response đã lưu. Không gửi lại tới site. Nội dung đẩy có cả header và cookie, giống Logger++ vẫn đẩy.", 700));
            table = new TickTable<>("API sẽ đẩy", new String[] {"Method", "Đường dẫn", "Mã", "Lưu ý"}, new int[] {86, 380, 60, 240}, this::ticked);
            List<Row<String>> rows = new ArrayList<>();
            Set<String> on = new LinkedHashSet<>();
            for (Entry x : all) {
                Exchange e = x.line() == null ? null : x.line().exchangeToPush();
                int status = e == null || e.status() == null ? 0 : e.status();
                boolean waits = x.sent() >= 0 && x.sent() < PushMemory.LONG;
                Cell note = e == null ? Cell.chip("Chưa có response, không đẩy được", t -> t.danger)
                        : waits ? Cell.in("Đã đẩy, chờ server", t -> t.info)
                        : x.sent() >= 0 ? Cell.chip("Đã đẩy, server chưa hiện", t -> t.warning)
                        : status >= 400 ? Cell.chip("Chỉ có bản bị từ chối", t -> t.warning)
                        : CompareLine.when(e.timeMs()).contains("/") ? Cell.in("Bản lưu " + CompareLine.when(e.timeMs()), t -> t.neutral) : Cell.of("");
                boolean can = e != null && !waits;
                rows.add(new Row<>(x.key(), can, List.of(Cell.chip(x.method(), t -> t.method(x.method())), Cell.mono(x.template()),
                        status >= 400 ? Cell.in(String.valueOf(status), t -> t.danger) : Cell.of(status == 0 ? "" : String.valueOf(status)), note)));
                if (can && status < 400 && (x.sent() < 0 || all.size() == 1)) {
                    on.add(x.key());
                }
            }
            table.show(rows);
            frame.fill(list(table, Math.max(120, Math.min(330, 28 * rows.size() + 40))), Theme.SPACE_2);
            if (ready) {
                frame.add(WrappedText.muted("Trước khi đẩy, JCrawl đọc lại round " + ui.autoPush.index() + ". API nào người khác vừa đẩy thì bỏ ra.", 700), Theme.SPACE_1);
            }
            cancel = frame.closeButton("Hủy");
            setup = Ui.secondaryBtn("Mở cấu hình...", t -> Icons.sliders(t.fg), () -> {
                frame.close();
                AutoPushDialog.open(ui);
            });
            ok = ready ? Ui.solidSend("Đẩy", t -> Icons.upload(t.send.onSolid()), () -> check(go))
                    : Ui.solidPrimary("Xuất file Logger++", t -> Icons.save(t.accent.onSolid()), this::export);
            frame.beside(count);
            if (ready) {
                frame.right(cancel, ok).enter(cancel);       // what is written stays there: a stray Enter writes nothing
            } else {
                frame.right(cancel, setup, ok);
            }
            table.tick(on);
        }

        private void ticked() {
            if (ok == null) {
                return;
            }
            int n = table.ticked().size();
            count.setText(!ready ? n + " API trong file, có token và cookie của request gốc" : "Tạo " + n + " dòng mới trên server, không xóa được từ JCrawl");
            ok.setText(n == 0 ? "Chưa chọn API nào" : ready ? "Đẩy " + n + " API" : "Xuất " + n + " API ra file Logger++");
            ok.setEnabled(n > 0 && !frame.busy());
        }

        private List<Entry> chosen() {
            return table.ticked().stream().map(of::get).toList();
        }

        private void export() {
            List<Entry> l = chosen();
            frame.look("Đang đọc bản đã lưu...", () -> List.copyOf(stored(l).values()), rows -> {
                frame.close();
                LoggerExportDialog.write(ui, rows);
            });
        }

        /** Reads the round once more: what another one pushed meanwhile is left out. */
        void check(Consumer<Push> go) {
            List<Entry> l = chosen();
            CompareService s = ui.compare;
            frame.look("Đang đọc lại round " + ui.autoPush.index() + "...", () -> {
                String why = ui.tracking.readNow();
                if (why != null) {
                    throw new IllegalStateException("Chưa đẩy gì: không đọc lại được round để biết người khác đã đẩy gì (" + why + "). Thử lại sau.");
                }
                View now = s.compare.look(s.want());
                List<Entry> gone = new ArrayList<>(), left = new ArrayList<>();
                for (Entry x : l) {
                    Entry y = now.now(x);
                    (y != null && y.group() == Group.SAME ? gone : left).add(y == null || y.ask() != null ? x : y);
                }
                return new Push(stored(left), gone, l.stream().anyMatch(x -> x.sent() >= 0));
            }, p -> {
                frame.close();
                go.accept(p);
            });
        }
    }
}
