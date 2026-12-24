package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.server.NameStyle;
import themythofcrawl.server.ServerItem;
import themythofcrawl.server.WriteLog;
import themythofcrawl.server.WriteLog.Want;
import themythofcrawl.ui.ServerFacts.Row;
import themythofcrawl.ui.TickTable.Cell;
import themythofcrawl.ui.kit.SearchField;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: what the page "Server" asks before it writes, and its numbers. Every line that will be written is shown, with a box to leave it out. */
final class ServerDialogs {
    private ServerDialogs() {
    }

    // ------------------------------------------------------------------ before anything is written
    /**
     * Shows each line as it is and as it will be. {@code go} gets the ones that stay ticked. {@code items}: whose they are, by id; a line
     * that is not among them is written all the same.
     */
    static final class Confirm {
        final DialogFrame frame;
        final TickTable<String> table;
        final JButton ok;
        private final JLabel count = Ui.muted("");
        private final Map<String, Want> wants = new LinkedHashMap<>();

        Confirm(MainPanel ui, String title, String more, List<Want> all, Map<String, ServerItem> items, Consumer<List<Want>> go) {
            all.forEach(w -> wants.put(w.id(), w));
            boolean several = all.stream().anyMatch(w -> w.to().size() > 1) || all.stream().map(w -> w.to().keySet()).distinct().count() > 1;
            frame = new DialogFrame(ui, title, more, 900);
            table = new TickTable<String>("Các dòng sẽ ghi", new String[] {"API", "Đang là", "Thành", "Của ai"}, new int[] {250, 210, 250, 110}, this::ticked).tall(6, 32, null);
            List<TickTable.Row<String>> rows = new ArrayList<>();
            int others = 0;
            for (Want w : wants.values()) {
                ServerItem i = items.get(w.id());
                boolean other = i != null && ServerEditor.othersItem(ui, i);
                others += other ? 1 : 0;
                rows.add(new TickTable.Row<>(w.id(), true, List.of(Cell.of(w.method() + " " + w.path()), Cell.in(values(w.from(), several), t -> t.neutral),
                        Cell.of(values(w.to(), several)), i == null ? Cell.of("") : Cell.in(whose(i), other ? t -> t.warning : t -> t.neutral)), other ? t -> t.warning : null));
            }
            if (others > 0) {
                frame.add(DialogFrame.note(others == all.size() ? all.size() == 1 ? "Dòng này là của người khác." : "Mọi dòng dưới đây là của người khác."
                        : others + " dòng là của người khác. Bỏ chọn nếu không muốn đổi của họ.", t -> t.warning), Theme.SPACE_2);
            }
            frame.fill(CompareDialogs.list(table, Math.min(380, 60 + rows.size() * (several ? 60 : 36))), Theme.SPACE_1);
            table.show(rows);
            ok = Ui.solidSend("", t -> Icons.arrowUp(t.send.onSolid()), () -> {
                List<Want> l = wants.values().stream().filter(w -> table.ticked().contains(w.id())).toList();
                frame.close();
                go.accept(l);
            });
            JButton close = frame.closeButton("Chưa ghi");
            frame.beside(count).right(close, ok).enter(close);
            table.tick(wants.keySet());
        }

        private void ticked() {
            int n = table.ticked().size();
            ok.setText("Ghi " + n + " dòng lên server");
            ok.setEnabled(n > 0);
            count.setText("Dòng nào vừa bị người khác đổi thì bỏ qua, không đè lên");
        }
    }

    /** "Tên: Trang chủ > Đơn hàng", one line per field; the bare value when all lines change the same one. */
    static String values(Map<String, String> m, boolean named) {
        List<String> out = new ArrayList<>();
        for (String f : ServerEditor.FIELDS) {
            if (m.containsKey(f)) {
                String v = m.get(f).isBlank() ? "Để trống" : m.get(f);
                out.add(named ? ServerEditor.FIELD_LABEL.get(f) + ": " + v : v);
            }
        }
        return String.join("\n", out);
    }

    private static String whose(ServerItem i) {
        return !Text.blank(i.owner()) ? i.owner() : Text.blank(i.user()) ? "Không rõ" : i.user();
    }

    // ------------------------------------------------------------------ many names at once
    /** "Đặt tên theo nhánh": one window with the names as they are and as they would be; every new one can be typed over. */
    static final class Names {
        final DialogFrame frame;
        final TickTable<String> table;
        final SegmentedToggle which = new SegmentedToggle("", "", "");
        final SearchField search = new SearchField("Tìm path, tên, người làm", 18);
        final JComboBox<String> style = new JComboBox<>();
        final JButton ok;
        private final JButton usual;
        private final JLabel count = Ui.muted("");
        private final MainPanel ui;
        private final List<Row> all;
        private final Map<String, String> next = new HashMap<>();
        /** Typed by hand: another style does not change it. */
        private final Set<String> byHand = new HashSet<>();
        private List<NameStyle> styles;
        private boolean setting;

        Names(MainPanel ui, List<Row> of, Consumer<List<Want>> go) {
            this.ui = ui;
            all = of.stream().filter(r -> r.item() != null).toList();
            styles = ui.tracking.nameStyles();
            frame = new DialogFrame(ui, "Đặt tên trên server theo nhánh", all.size() + " dòng của round " + ui.tracking.config().round() + ". Bấm vào tên mới để sửa", 1080);
            table = new TickTable<String>("Tên sẽ ghi", new String[] {"API", "Của ai", "Tên đang có", "Tên mới", "Ghi chú"}, new int[] {280, 110, 220, 280, 150}, this::ticked)
                    .types(3, this::typed);
            fillStyles();
            style.addActionListener(Ui.safe(e -> {
                if (!setting && style.getSelectedIndex() >= 0) {
                    suggest();
                }
            }));
            usual = Ui.secondaryBtn("Luôn dùng kiểu này", null, () -> {
                ui.tracking.setDefaultNameStyle(style().id());
                usual();
            });
            JLabel s = new JLabel("Kiểu tên");
            s.setLabelFor(style);
            JPanel top = new JPanel(new WrapLayout(FlowLayout.LEFT, Theme.SPACE_2, Theme.SPACE_1));
            top.setOpaque(false);
            top.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, -Theme.SPACE_2, 0, 0));
            top.add(s);
            top.add(style);
            top.add(usual);
            top.add(Ui.secondaryBtn("Thêm kiểu tên...", null, () -> ServerEditor.manageStyles(ui, () -> {
                styles = ui.tracking.nameStyles();
                String was = String.valueOf(style.getSelectedItem());
                fillStyles();
                setting = true;
                style.setSelectedIndex(Math.max(0, styles.stream().map(NameStyle::label).toList().indexOf(was)));
                setting = false;
                suggest();
            })));
            frame.add(top, Theme.SPACE_2);
            which.setFixedHeight(Theme.CONTROL);
            JPanel see = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
            see.setOpaque(false);
            see.add(which, BorderLayout.WEST);
            see.add(search, BorderLayout.CENTER);
            frame.add(see, Theme.SPACE_2);
            frame.fill(CompareDialogs.list(table, 380), Theme.SPACE_1);
            ok = Ui.solidSend("", t -> Icons.arrowUp(t.send.onSolid()), () -> {
                table.done();
                List<Want> l = wants();
                frame.close();
                go.accept(l);
            });
            JButton close = frame.closeButton("Chưa ghi");
            frame.beside(count).right(close, ok).enter(close);
            which.onChange(i -> fill());
            search.onChange(q -> fill());
            Ui.key(search, "DOWN", () -> {
                table.table.requestFocusInWindow();
                table.table.changeSelection(0, 4, false, false);
            });
            suggest();
            which.setSelectedIndex(all.stream().anyMatch(r -> can(r) && r.item().nameEmpty()) ? 0 : all.stream().anyMatch(r -> can(r)) ? 1 : 2, false);
            fill();
        }

        private void fillStyles() {
            setting = true;
            style.removeAllItems();
            styles.forEach(x -> style.addItem(x.label()));
            style.setSelectedIndex(Math.max(0, styles.stream().map(NameStyle::id).toList().indexOf(ui.tracking.defaultNameStyle())));
            setting = false;
        }

        private NameStyle style() {
            return styles.get(Math.max(0, style.getSelectedIndex()));
        }

        private void usual() {
            boolean is = style().id().equals(ui.tracking.defaultNameStyle());
            usual.setEnabled(!is);
            usual.setText(is ? "Đang luôn dùng kiểu này" : "Luôn dùng kiểu này");
        }

        /** Another name than the server has, and one at all. */
        private boolean can(Row r) {
            String n = next.getOrDefault(r.id(), "");
            return !n.isEmpty() && !(byHand.contains(r.id()) ? n.equals(r.name().trim()) : NameStyle.sameName(n, r.name()));
        }

        /** Ticked from the start: what has no name yet. A name that is there is only changed when nothing else is asked for, and it is the user's own. */
        private void suggest() {
            NameStyle st = style();
            boolean bare = all.stream().anyMatch(r -> r.item().nameEmpty() && r.gid() != 0);
            Set<String> on = table.ticked();
            for (Row r : all) {
                if (byHand.contains(r.id())) {
                    continue;
                }
                var g = r.gid() == 0 ? null : ui.engine.group(r.gid());
                next.put(r.id(), g == null ? "" : ServerFacts.suggest(ui.engine, r.item(), g, st));
                if (can(r) && (r.item().nameEmpty() || !bare && !ServerEditor.othersItem(ui, r.item()))) {
                    on.add(r.id());
                } else {
                    on.remove(r.id());
                }
            }
            usual();
            table.tick(on);
            fill();
        }

        /** Tests: what the user types into the cell "Tên mới". */
        void typed(String id, String name) {
            Row r = all.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
            next.put(id, name.replaceAll("\\s*\\R\\s*", " ").trim());
            byHand.add(id);
            Set<String> on = table.ticked();
            if (can(r)) {
                on.add(id);
            } else {
                on.remove(id);
            }
            table.tick(on);
            fill();
        }

        private void fill() {
            int empty = 0, other = 0;
            List<TickTable.Row<String>> rows = new ArrayList<>();
            String[] words = ServerFacts.search(search.getText());
            for (Row r : all) {
                boolean can = can(r), bare = r.item().nameEmpty();
                empty += bare ? 1 : 0;
                other += can && !bare ? 1 : 0;
                boolean in = which.selectedIndex() == 0 ? bare : which.selectedIndex() == 2 || can && !bare;
                if (!in || !r.has(words)) {
                    continue;
                }
                String n = next.getOrDefault(r.id(), "");
                boolean others = ServerEditor.othersItem(ui, r.item());
                rows.add(new TickTable.Row<>(r.id(), can, List.of(Cell.of(r.method() + " " + r.path()), Cell.in(whose(r.item()), others ? t -> t.warning : t -> t.neutral),
                        bare ? Cell.in("Chưa đặt tên", t -> t.neutral) : Cell.of(r.name()), Cell.of(n),
                        Cell.in(n.isEmpty() ? r.gid() == 0 ? "Chưa có trong extension" : "Chưa vào nhánh nào" : byHand.contains(r.id()) ? "Bạn đã sửa" : !can ? "Đã giống nhánh"
                                : others && !bare ? "Của người khác" : "", t -> t.neutral)), null));
            }
            which.setOptionText(0, "Chưa có tên " + empty);
            which.setOptionText(1, "Khác nhánh " + other);
            which.setOptionText(2, "Tất cả " + all.size());
            table.show(rows);
            ticked();
        }

        private void ticked() {
            if (ok == null) {
                return;
            }
            List<Want> l = wants();
            Set<String> seen = new HashSet<>();
            table.rows().forEach(r -> seen.add(ServerFacts.bareId(r.key())));
            long away = l.stream().filter(w -> !seen.contains(w.id())).count();
            ok.setText("Ghi " + l.size() + " tên lên server");
            ok.setEnabled(!l.isEmpty());
            count.setText(away > 0 ? "Gồm " + away + " dòng không hiện ở đây" : "Dòng nào vừa bị người khác đổi thì bỏ qua");
        }

        List<Want> wants() {
            Set<String> on = table.ticked();
            return all.stream().filter(r -> on.contains(r.id()) && can(r)).map(r -> Want.of(r.item(), Map.of("name", next.get(r.id())))).toList();
        }
    }

    // ------------------------------------------------------------------ lines somebody else changed first
    /** For each line: what the server says now, what the user wanted; ticked ones are written over it. */
    static final class Clashes {
        final DialogFrame frame;
        final TickTable<String> table;
        final JButton keep, mine;

        Clashes(MainPanel ui, List<Row> of, Consumer<List<Row>> toKeep, Consumer<List<Want>> toWrite) {
            frame = new DialogFrame(ui, "Người khác vừa sửa", "Các dòng này bị đổi trước khi bạn ghi nên đã bỏ qua. Chọn dòng rồi quyết định giữ bản nào", 940);
            table = new TickTable<String>("Các dòng người khác vừa sửa", new String[] {"API", "Trên server đang là", "Bạn định ghi", "Người sửa"}, new int[] {260, 230, 230, 130}, this::ticked)
                    .tall(6, 32, null);
            Map<String, Row> by = new LinkedHashMap<>();
            of.stream().filter(r -> r.clash() != null).forEach(r -> by.put(r.id(), r));
            List<TickTable.Row<String>> rows = new ArrayList<>();
            boolean several = by.values().stream().anyMatch(r -> r.clash().of().want().to().size() > 1)
                    || by.values().stream().map(r -> r.clash().of().want().to().keySet()).distinct().count() > 1;
            by.values().forEach(r -> rows.add(new TickTable.Row<>(r.id(), true, List.of(Cell.of(r.method() + " " + r.path()), Cell.in(values(now(r), several), t -> t.orange),
                    Cell.of(values(r.clash().of().want().to(), several)), Cell.of(Text.blank(r.item().updatedBy()) ? "Không rõ" : r.item().updatedBy())))));
            frame.fill(CompareDialogs.list(table, Math.min(380, 60 + rows.size() * 44)), Theme.SPACE_1);
            table.show(rows);
            keep = Ui.secondaryBtn("", null, () -> {
                List<Row> l = picked(by);
                frame.close();
                toKeep.accept(l);
            });
            mine = Ui.solidSend("", t -> Icons.arrowUp(t.send.onSolid()), () -> {
                List<Want> l = picked(by).stream().map(ServerDialogs::over).toList();
                frame.close();
                toWrite.accept(l);
            });
            JButton close = frame.closeButton("Để sau");
            frame.left(keep).right(close, mine).enter(close);
            table.tick(by.keySet());
        }

        private List<Row> picked(Map<String, Row> by) {
            return by.values().stream().filter(r -> table.ticked().contains(r.id())).toList();
        }

        private void ticked() {
            int n = table.ticked().size();
            keep.setText("Giữ " + n + " bản trên server");
            mine.setText("Ghi " + n + " bản của tôi");
            keep.setEnabled(n > 0);
            mine.setEnabled(n > 0);
        }
    }

    private static Map<String, String> now(Row r) {
        Map<String, String> m = new HashMap<>();
        r.clash().of().want().to().keySet().forEach(k -> m.put(k, WriteLog.field(r.item(), k)));
        return m;
    }

    /** What was wanted, over what the server says now. */
    static Want over(Row r) {
        return r.clash().of().want().over(now(r));
    }

    // ------------------------------------------------------------------ the numbers
    /** One line of a table of numbers: how many lines, and what is special about them. */
    record Count(String name, int all, int good, int bad, int unnamed, int vulnerable) {
    }

    private record By(String title, String column, java.util.function.Function<ServerItem, String> of) {
    }

    private static final List<By> BY = List.of(
            new By("Người đẩy", "Người đẩy", i -> Text.blank(i.user()) ? "Không rõ" : i.user()),
            new By("Người làm", "Người làm", i -> Text.blank(i.owner()) ? "Chưa có" : i.owner()),
            new By("Host", "Host", ServerItem::host),
            new By("Mã trả về", "Mã trả về", i -> i.statusCode() == 0 ? "Không rõ" : String.valueOf(i.statusCode())),
            new By("Tiến độ", "Tiến độ", i -> Text.blank(i.status()) ? "Để trống" : i.status()),
            new By("Ngày", "Ngày đẩy", i -> Text.nz(i.time()).length() < 10 ? "Không rõ" : i.time().substring(0, 10)));

    static List<Count> counts(List<ServerItem> items, java.util.function.Function<ServerItem, String> of) {
        Map<String, int[]> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ServerItem i : items) {
            int[] n = m.computeIfAbsent(of.apply(i), k -> new int[5]);
            n[0]++;
            n[1] += i.statusCode() >= 200 && i.statusCode() < 300 ? 1 : 0;
            n[2] += i.statusCode() >= 400 ? 1 : 0;
            n[3] += i.nameEmpty() ? 1 : 0;
            n[4] += i.vulnerable() ? 1 : 0;
        }
        List<Count> out = new ArrayList<>();
        m.forEach((k, n) -> out.add(new Count(k, n[0], n[1], n[2], n[3], n[4])));
        return out;
    }

    /** "Thống kê": the round counted by who, where, what, when, and against the standard file. */
    static final class Stats {
        final DialogFrame frame;
        final SegmentedToggle by;
        final GroupTable table = new GroupTable("Thống kê round", () -> { });
        final JLabel says = Ui.muted(" ");
        final JButton see;
        private final MainPanel ui;
        private final List<ServerItem> items;
        private final Map<String, TargetEntry> lacking = new LinkedHashMap<>();
        private final java.util.function.BiConsumer<String, Predicate<Row>> show;

        /** {@code uncovered} null = there is no standard file. */
        Stats(MainPanel ui, List<ServerItem> all, List<TargetEntry> uncovered, java.util.function.BiConsumer<String, Predicate<Row>> show) {
            this.ui = ui;
            this.show = show;
            items = all.stream().filter(i -> !i.deleted()).toList();
            if (uncovered != null) {
                uncovered.forEach(e -> lacking.put(String.valueOf(e.rowNo()), e));
            }
            List<String> names = new ArrayList<>(BY.stream().map(By::title).toList());
            if (uncovered != null) {
                names.add("File chuẩn");
            }
            by = new SegmentedToggle(names.toArray(new String[0]));
            by.setFixedHeight(Theme.CONTROL);
            long vuln = items.stream().filter(ServerItem::vulnerable).count(), bare = items.stream().filter(ServerItem::nameEmpty).count();
            frame = new DialogFrame(ui, "Thống kê round " + ui.tracking.config().round(),
                    items.size() + " API được tính, " + bare + " chưa đặt tên, " + vuln + " đánh dấu có lỗ hổng", 820);
            JPanel top = Ui.flow(FlowLayout.LEFT, by);
            top.setOpaque(false);
            frame.add(top, Theme.SPACE_2);
            frame.fill(CompareDialogs.scroll(table.table, 340), Theme.SPACE_1);
            see = Ui.solidPrimary("", null, this::open);
            frame.beside(says).right(frame.closeButton("Đóng"), see);
            by.onChange(i -> fill());
            Ui.onDoubleClick(table.table, this::open);
            Ui.key(table.table, "ENTER", this::open);
            fill();
        }

        private void fill() {
            List<GroupTable.Line> l = new ArrayList<>();
            boolean file = by.selectedIndex() >= BY.size();
            if (file) {
                table.columns(List.of(new GroupTable.Column("STT", 60, 40, 90), new GroupTable.Column("Method", 80, 60, 120), new GroupTable.Column("Đường dẫn", 320, 120, 0),
                        new GroupTable.Column("Vị trí", 240, 80, 0)));
                lacking.forEach((id, e) -> l.add(new GroupTable.Line(id, "", List.of(GroupTable.Cell.of(e.sttText()).by(e.rowNo()), GroupTable.Cell.method(String.join(",", e.methods())),
                        GroupTable.Cell.mono(e.path()), GroupTable.Cell.of(Text.nz(e.position()))), null)));
                TargetList t = ui.engine.targets();
                int all = t == null ? lacking.size() : t.size();
                says.setText(all - lacking.size() + " / " + all + " dòng của file chuẩn đã có trên server, còn " + lacking.size() + " dòng dưới đây");
                see.setText("Mở dòng này trong Excel");
            } else {
                By b = BY.get(by.selectedIndex());
                table.columns(List.of(new GroupTable.Column(b.column, 260, 100, 0), new GroupTable.Column("API", 80, 50, 110), new GroupTable.Column("Mã 2xx", 80, 50, 110),
                        new GroupTable.Column("Mã 4xx, 5xx", 110, 60, 140), new GroupTable.Column("Chưa đặt tên", 110, 60, 140), new GroupTable.Column("Có lỗ hổng", 100, 60, 130)));
                String me = ui.tracking.config().myServerUser();
                for (Count c : counts(items, b.of)) {
                    boolean mine = by.selectedIndex() < 2 && !Text.blank(me) && c.name.equalsIgnoreCase(me);
                    l.add(new GroupTable.Line(c.name, "", List.of(new GroupTable.Cell(c.name, null, GroupTable.Look.PLAIN, mine ? "là bạn" : "", null), number(c.all, null),
                            number(c.good, null), number(c.bad, null), number(c.unnamed, t -> t.warning), number(c.vulnerable, t -> t.danger)), null));
                }
                String own = ui.tracking.statusLine();
                says.setText(b.title.equals("Tiến độ") && !own.isEmpty() ? "Server tự đếm: " + own : "Chọn một dòng để xem các API đó ở trang Server");
                see.setText("Xem các API này");
            }
            table.show(l);
            see.setEnabled(!l.isEmpty());
        }

        private static GroupTable.Cell number(int n, java.util.function.Function<Theme, Theme.Token> tone) {
            return new GroupTable.Cell(String.valueOf(n), n == 0 ? t -> t.neutral : tone, GroupTable.Look.PLAIN, "", n);
        }

        void open() {
            String id = table.current();
            if (id == null) {
                return;
            }
            if (by.selectedIndex() >= BY.size()) {
                ExcelJump.open(ui, lacking.get(id));
                return;
            }
            By b = BY.get(by.selectedIndex());
            frame.close();
            show.accept(b.title + ": " + id, r -> r.item() != null && b.of.apply(r.item()).equalsIgnoreCase(id));
        }
    }
}
