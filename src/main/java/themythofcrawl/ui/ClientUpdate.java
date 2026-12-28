package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

import themythofcrawl.client.Asks;
import themythofcrawl.client.ClientBook;
import themythofcrawl.client.Shared;
import themythofcrawl.client.SharedFile;
import themythofcrawl.project.ClientBoard;
import themythofcrawl.project.ClientPicture;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.Questions;
import themythofcrawl.project.SharedTake;
import themythofcrawl.project.SyncRecord;
import themythofcrawl.ui.kit.SegmentedToggle;
import themythofcrawl.ui.kit.WrappedText;
import themythofcrawl.ui.theme.Theme;

/**
 * V_16.25 "Cập nhật file gửi khách": says before anything is written what goes into the file, what stays and what the client will find hard to read.
 * EDT; the file is put together and written in the background.
 */
final class ClientUpdate {
    /**
     * What is to be written. The questions themselves are taken when it is written.
     *
     * @param to   null = where the file is
     * @param in   the questions that are to be in it
     * @param back "" or an older one to go back to, see {@link SharedFile#asked}
     */
    record Job(Path to, Set<String> in, ClientBook.Layout layout, String lang, boolean online, boolean each, String back) {
    }

    /** Everything that is needed off the EDT. */
    record Desk(MainPanel ui, SharedFile file, Questions questions, ProjectData data, ClientAlbum album, String project, String me) {
        Asks.Plan plan(Job j, Shared s, BooleanSupplier stop) {
            List<Asks.Ask> all = ClientBoard.asks(questions, data);
            Shared now = SharedTake.ready(s, all);
            return j.back.isEmpty() ? Asks.plan(now, project, all, j.in, j.layout, j.lang, album, stop) : Asks.again(now, j.back, all, album);
        }

        SharedFile.Written write(Job j, boolean anyway, Consumer<String> say, BooleanSupplier stop) throws IOException {
            if (j.to != null) {
                Files.createDirectories(j.to.getParent());                                   // the folder for files by mail comes with the first one
            }
            SharedFile.Written w = file.write(j.to, s -> plan(j, s, stop), me, anyway, say, stop);
            if (!Boolean.valueOf(j.online).equals(file.state().online) || j.each != file.state().each) {
                file.change(s -> {
                    s.online = j.online;
                    s.each = j.each;
                });
            }
            return w;
        }
    }

    private static final long LARGE = 15L * 1024 * 1024;

    private final MainPanel ui;
    private final ClientPage page;
    private final Desk desk;
    private final Path to;
    private final boolean online, each;
    private final Set<String> in;
    /** Questions that wait in a file of their own: which one. */
    private final Map<String, String> elsewhere;
    private final DialogFrame f;
    private final JPanel busy = one(), lines = one(), warns = one();
    private final List<ClientParts.LayoutCard> cards = new ArrayList<>();
    private final SegmentedToggle lang = new SegmentedToggle("Tiếng Việt", "Tiếng Anh");
    private final JCheckBox gather = new JCheckBox();
    private final JButton go, look, review;
    private Asks.Plan plan;
    private boolean opened, anyway;

    private ClientUpdate(ClientPage page, Desk desk, Path to, boolean online, boolean each, Set<String> in, Map<String, String> elsewhere) {
        this.page = page;
        this.desk = desk;
        this.to = to;
        this.online = online;
        this.each = each;
        this.in = in;
        this.elsewhere = elsewhere;
        ui = desk.ui;
        Shared s = desk.file.state();
        boolean first = s.turn == 0;
        f = new DialogFrame(ui, first ? "Tạo file gửi khách" : "Cập nhật file gửi khách", each ? "File mới mỗi lần, câu trả lời ở mọi file đều được nhận: " + to.getFileName()
                : first ? "File dùng mãi cho dự án này: " + to : "Ghi vào đúng file đang dùng, đường dẫn khách đang có vẫn mở được.", 760);
        f.add(busy, 0);
        f.add(lines, Theme.SPACE_3);
        if (!elsewhere.isEmpty()) {
            String in2 = elsewhere.values().stream().distinct().collect(Collectors.joining(", "));
            gather.setText("Đưa cả " + elsewhere.size() + " câu đang chờ ở " + in2 + " vào file này");
            gather.setToolTipText("Khách chỉ còn một file để mở. Khách trả lời ở file cũ vẫn được nhận.");
            gather.setSelected(first);
            gather.setOpaque(false);
            gather.addActionListener(e -> replan());
            f.add(gather, Theme.SPACE_3);
        }
        f.add(Ui.bold("Cách sắp xếp trong file"), Theme.SPACE_1);
        cards.add(new ClientParts.LayoutCard(ClientBook.Layout.PAGES, "Ô vàng đứng yên khi cuộn ảnh"));
        cards.add(new ClientParts.LayoutCard(ClientBook.Layout.ONE, "Mọi câu nối nhau, cuộn một mạch"));
        cards.add(new ClientParts.LayoutCard(ClientBook.Layout.TABLE, "Lọc được, ảnh lớn ở sheet riêng"));
        cards.forEach(c -> c.setSelected(c.way() == s.layout));
        f.add(ClientParts.cards(cards), Theme.SPACE_2);
        f.add(WrappedText.muted("Ảnh rộng hết trang và giữ nguyên bản gốc, khách không phải kéo giãn hay kéo ngang.", 500), Theme.SPACE_3);
        JPanel l = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
        l.setOpaque(false);
        l.add(Ui.plain("Ngôn ngữ trong file"), BorderLayout.WEST);
        lang.setSelectedIndex(s.lang.equals("en") ? 1 : 0, false);
        lang.onChange(i -> replan());
        JPanel box = new JPanel(new BorderLayout());
        box.setOpaque(false);
        box.add(lang, BorderLayout.WEST);
        l.add(box, BorderLayout.CENTER);
        f.add(l, Theme.SPACE_3);
        f.add(warns, 0);
        look = Ui.secondaryBtn("Xem thử file", t -> Icons.show(t.fg, 14), this::trial);
        look.setToolTipText("Dựng một bản để bạn mở bằng Excel, chưa ghi gì vào file của khách");
        review = Ui.secondaryBtn("Duyệt từng ô...", t -> Icons.document(t.fg, 14), this::review);
        review.setToolTipText("Sửa từng ô rồi xuất ra một file riêng (một vòng), không ghi vào file dùng chung này");
        go = Ui.solidPrimary(first ? "Tạo file" : "Cập nhật file", t -> Icons.refresh(t.accent.onSolid(), 14), () -> write());
        f.left(look);
        f.right(f.closeButton("Hủy"), review, go);
        f.onClose(() -> gone = true);
    }

    private volatile boolean gone;

    /** @param to null = where the file is. */
    static void open(ClientPage page, Desk desk, Path to, boolean online, boolean each, Set<String> in, Map<String, String> elsewhere) {
        ClientUpdate u = new ClientUpdate(page, desk, to, online, each, in, elsewhere);
        u.replan();
        u.f.show();
    }

    static JPanel one() {
        SidePane.Stack p = new SidePane.Stack(6);
        return p;
    }

    private Job job() {
        Set<String> l = new LinkedHashSet<>(in);
        if (gather.isSelected()) {
            l.addAll(elsewhere.keySet());
        }
        return new Job(to, l, cards.stream().filter(ClientParts.LayoutCard::isSelected).map(ClientParts.LayoutCard::way).findFirst().orElse(ClientBook.Layout.PAGES), lang.selectedIndex() == 1 ? "en" : "vi", online, each, "");
    }

    // ------------------------------------------------------------------ what will happen
    private void replan() {
        Job j = job();
        Desk d = page.desk();                                                                // a picture may have been cut since
        go.setEnabled(true);
        f.look("Đang xem chữ và ảnh sẽ vào file", () -> d.plan(j, d.file.state().copy(), () -> gone), p -> {
            plan = p;
            fill();
            if (j.lang.equals(job().lang) && j.in.equals(job().in)) {
                return;
            }
            javax.swing.SwingUtilities.invokeLater(this::replan);                            // something else was chosen while it was read
        });
    }

    private void fill() {
        Shared s = desk.file.state();
        lines.removeAll();
        if (!plan.fresh().isEmpty()) {
            line("+" + plan.fresh().size(), "Thêm " + names(plan.fresh()) + ", đứng đầu file và có nhãn Mới", plan.fresh());
        }
        if (!plan.changed().isEmpty()) {
            line(String.valueOf(plan.changed().size()), "Đổi " + names(plan.changed()) + ": câu hỏi, ảnh hoặc lời nhắn đã khác lần trước", plan.changed());
        }
        List<Asks.Ask> answered = plan.kept().stream().filter(a -> s.talks.containsKey(a.item().id()) && s.talks.get(a.item().id()).news() != Shared.New.NONE).toList();
        List<Asks.Ask> kept = plan.kept().stream().filter(a -> !answered.contains(a)).toList();
        if (!kept.isEmpty()) {
            line(String.valueOf(kept.size()), "Giữ " + names(kept) + " đang hỏi, kể cả chữ khách đang ghi dở", null);
        }
        if (!answered.isEmpty()) {
            line(String.valueOf(answered.size()), names(answered, true) + " khách vừa ghi: JCrawl đã giữ lại, trong file vẫn còn nguyên", null);
        }
        Set<String> over = plan.content().over().stream().map(o -> o.id()).collect(Collectors.toSet());
        List<Asks.Ask> out = plan.leaving().stream().filter(a -> !over.contains(a.item().id())).toList();
        if (!plan.content().over().isEmpty()) {
            line(String.valueOf(plan.content().over().size()), names(plan.content().over().stream().map(o -> o.no()).toList(), true) + " đã xong: nằm ở sheet Đã xong", null);
        }
        if (!out.isEmpty()) {
            line(String.valueOf(out.size()), "Rút " + names(out) + " khỏi file", null);
        }
        if (plan.content().asks().isEmpty()) {
            lines.add(ClientParts.notice(plan.content().over().isEmpty() ? "Chưa chọn câu nào. Tích câu trong bảng rồi mở lại." : "Không còn câu nào chờ khách trả lời, file chỉ còn sheet Đã xong.", t -> t.warning));
        }
        go.setEnabled(!plan.content().asks().isEmpty() || !plan.content().over().isEmpty());
        look.setEnabled(go.isEnabled());
        review.setEnabled(!plan.content().asks().isEmpty());
        warnings();
        redo();
    }

    private void redo() {
        for (JComponent c : List.of(lines, warns, busy)) {
            c.revalidate();
            c.repaint();
        }
        f.fit();
    }

    private void line(String n, String says, List<Asks.Ask> show) {
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
        p.setOpaque(false);
        JLabel b = new JLabel(n, javax.swing.SwingConstants.CENTER) {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(Math.max(Theme.current().scaled(28), d.width + 10), Math.max(Theme.current().scaled(22), d.height));
            }

            @Override
            protected void paintComponent(java.awt.Graphics g0) {
                java.awt.Graphics2D g = (java.awt.Graphics2D) g0.create();
                CompareTable.quality(g);
                g.setColor(Theme.current().accent.fillStrong());
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g.dispose();
                super.paintComponent(g0);
            }
        };
        b.setFont(Theme.current().boldFont);
        JPanel west = new JPanel(new java.awt.GridBagLayout());
        west.setOpaque(false);
        west.add(b);
        p.add(west, BorderLayout.WEST);
        SidePane.Stack mid = new SidePane.Stack(4);
        mid.add(WrappedText.body(says, 420));
        p.add(mid, BorderLayout.CENTER);
        if (show != null) {
            JButton x = Ui.secondaryBtn("Xem", null, () -> { });
            x.addActionListener(e -> {
                if (mid.getComponentCount() > 1) {
                    mid.remove(1);
                    x.setText("Xem");
                } else {
                    mid.add(WrappedText.muted(show.stream().map(a -> name(a.no()) + ": " + a.item().question()).collect(Collectors.joining("\n")), 420));
                    x.setText("Thu lại");
                }
                redo();
            });
            JPanel east = new JPanel(new BorderLayout());
            east.setOpaque(false);
            east.add(Ui.tall(x), BorderLayout.NORTH);
            p.add(east, BorderLayout.EAST);
        }
        lines.add(p);
    }

    private void warnings() {
        warns.removeAll();
        Map<String, List<Asks.Hit>> hits = new LinkedHashMap<>();
        plan.hits().forEach(h -> hits.computeIfAbsent(name(h.no()), k -> new ArrayList<>()).add(h));
        hits.forEach((n, l) -> warns.add(ClientParts.notice(n + " có " + l.stream().map(h -> h.what().kind().label.toLowerCase(java.util.Locale.ROOT)).distinct().collect(Collectors.joining(", ")) + " trong chữ gửi khách. Xem lại câu này trước khi ghi.", t -> t.danger,
                Ui.secondaryBtn("Mở câu hỏi", null, () -> {
                    f.close();
                    page.openQuestion(l.get(0).question());
                }))));
        int shown = 0;
        for (Asks.Pic p : plan.small()) {
            if (++shown > 4) {
                break;
            }
            warns.add(ClientParts.notice(name(p.no()) + ", ảnh " + p.at() + ": chữ sẽ nhỏ, còn " + Math.round(p.letters() * 100) + "% cỡ gốc.", t -> t.warning,
                    Ui.secondaryBtn("Cắt lấy phần chính...", t -> Icons.crop(t.fg, 14), () -> crop(p))));
        }
        if (plan.small().size() > 4) {
            warns.add(ClientParts.notice("Còn " + (plan.small().size() - 4) + " ảnh nữa có chữ nhỏ. Trong file, khách bấm vào ảnh để phóng to được.", t -> t.warning));
        }
        if (!plan.lost().isEmpty()) {
            warns.add(ClientParts.notice(plan.lost().size() + " ảnh không đọc được nên không có trong file: "
                    + plan.lost().stream().map(p -> name(p.no()).toLowerCase(java.util.Locale.ROOT) + " ảnh " + p.at()).limit(6).collect(Collectors.joining(", ")) + ".", t -> t.danger));
        }
        if (!plan.english().isEmpty()) {
            warns.add(ClientParts.notice(names(plan.english(), true) + " chưa có bản tiếng Anh, trong file vẫn là tiếng Việt.", t -> t.warning));
        }
        if (plan.bytes() > LARGE) {
            warns.add(ClientParts.notice("File nặng khoảng " + plan.bytes() / 1024 / 1024 + " MB vì có nhiều ảnh. " + (online ? "Mở trên web có thể chậm." : "Nhiều hộp thư không nhận file trên 20 MB."), t -> t.warning));
        }
        long pics = plan.content().asks().stream().mapToLong(q -> q.pics().size()).sum();
        if (pics > 0) {
            warns.add(WrappedText.muted("File có " + pics + " ảnh. JCrawl không đọc được chữ trong ảnh: bấm Xem thử file để tự kiểm ảnh có lộ thông tin không.", 500));
        }
    }

    // ------------------------------------------------------------------ a picture whose letters are small
    private void crop(Asks.Pic p) {
        DialogFrame c = new DialogFrame(ui, "Cắt lấy phần chính", name(p.no()) + ", ảnh " + p.at() + ". Chỉ ảnh gửi khách bị cắt, ảnh gốc trong dự án còn nguyên.", 860);
        JButton cut = Ui.solidPrimary("Dùng ảnh đã cắt", t -> Icons.crop(t.accent.onSolid(), 14));
        Theme th = Theme.current();
        c.right(c.closeButton("Để nguyên"), cut);
        cut.setEnabled(false);
        ClientAlbum album = desk.album;
        record Cut(PictureLook look, java.awt.image.BufferedImage small, double before, double after) {
        }
        c.look("Đang xem ảnh", () -> {
            byte[] b = album.picture(p.question(), p.name());
            PictureLook is = album.look(p.question(), p.name());
            java.awt.image.BufferedImage i = QaPictures.decode(b);
            PictureLook.Box box = i == null || is == PictureLook.UNREADABLE ? null : ClientPicture.part(i, is);
            if (box == null) {
                return java.util.Optional.<Cut>empty();
            }
            PictureLook now = new PictureLook(i.getWidth(), i.getHeight(), box, is == null ? List.of() : is.marks());
            java.awt.image.BufferedImage out = now.paint(i);
            return out == null ? java.util.Optional.<Cut>empty() : java.util.Optional.of(new Cut(now, QaPictures.shrink(out, th.scaled(810), th.scaled(440)), p.letters(), ClientPicture.letters(box.w(), box.h())));
        }, o -> {
            if (o.isEmpty()) {
                c.add(ClientParts.notice("Ảnh này đã kín nội dung nên JCrawl không đoán được phần nào bỏ được. Bạn tự cắt ở Xuất file > Duyệt trên web > Sửa ảnh, hoặc chụp lại vùng nhỏ hơn.", t -> t.warning), 0);
                cut.setEnabled(false);
                c.fit();
                return;
            }
            Cut x = o.get();
            c.add(WrappedText.body("Chữ to từ " + Math.round(x.before * 100) + "% lên " + Math.round(x.after * 100) + "%. Khách sẽ thấy đúng phần này:", 500), Theme.SPACE_2);
            c.fill(new JLabel(new javax.swing.ImageIcon(x.small)), 0);
            cut.setEnabled(true);
            cut.addActionListener(e -> {
                String me = ui.project.me();
                ui.project.edit(List.of(new SyncRecord(PictureLook.id(p.question(), p.name()), SyncRecord.PICTURE, me, "", x.look.toMap(), System.currentTimeMillis(), me, false, 0L)),
                        "Cắt ảnh gửi khách của " + name(p.no()).toLowerCase(java.util.Locale.ROOT));
                c.close();
                page.fill();
                replan();
            });
            c.fit();
        });
        c.show();
    }

    // ------------------------------------------------------------------ doing
    /** The same file beside the real one, to be opened here. */
    private void trial() {
        Job j = job();
        Desk d = page.desk();
        f.work("Đang dựng bản xem thử", () -> {
            Path t = d.file.dir.resolve("xem-thu").resolve("Xem_thu_" + System.currentTimeMillis() + ".xlsx");
            clean(Files.createDirectories(t.getParent()));
            Asks.Plan p = d.plan(j, d.file.state().copy(), () -> gone);
            try (OutputStream o = Files.newOutputStream(t)) {
                ClientBook.of(p.content()).write(o, p.content().project(), "JCrawl", null);     // without the mark: it is never taken for the real one
            }
            return t;
        }, t -> {
            Ui.open(ui, t);
            f.say("Đã mở bản xem thử. File của khách chưa đổi gì.", null);
        });
    }

    private static void clean(Path dir) throws IOException {
        try (java.util.stream.Stream<Path> l = Files.list(dir)) {
            for (Path p : l.toList()) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    // still open in Excel
                }
            }
        }
    }

    private void review() {
        Set<String> want = job().in;
        List<Questions.Ask> l = desk.questions.all.stream().filter(a -> want.contains(a.item().id())).toList();
        f.close();
        ui.exportPage.ask(l);
    }

    private void write() {
        Job j = job();
        Desk d = page.desk();
        boolean force = anyway;
        anyway = false;
        f.work("Đang ghi file", () -> {
            try {
                return new Object[] {d.write(j, force, x -> javax.swing.SwingUtilities.invokeLater(() -> {
                    if (f.busy()) {
                        f.say(x, null);
                    }
                }), () -> gone), null};
            } catch (SharedFile.Busy e) {
                return new Object[] {null, e};
            }
        }, r -> {
            if (r[1] instanceof SharedFile.Busy e) {
                occupied(j, e);
                return;
            }
            f.close();
            page.written(j, (SharedFile.Written) r[0]);
        });
    }

    /** Somebody has it open, or has just saved. */
    private void occupied(Job j, SharedFile.Busy e) {
        busy.removeAll();
        JButton wait = Ui.secondaryBtn("Đợi rồi tự ghi", t -> Icons.clock(t.fg, 14), () -> {
            f.close();
            page.later(j);
        });
        wait.setToolTipText("JCrawl thử lại mỗi phút, ghi ngay khi khách nghỉ tay");
        List<JButton> b = new ArrayList<>(List.of(wait));
        if (!e.locked) {
            b.add(Ui.secondaryBtn("Vẫn ghi ngay", null, () -> {
                anyway = true;
                write();
            }));
        }
        busy.add(ClientParts.notice(e.getMessage() + ". Chữ khách đã lưu thì không mất, nhưng chữ đang gõ dở có thể phải ghi lại. Đợi khách nghỉ tay 5 phút thì an toàn hơn.", t -> t.warning, b.toArray(JButton[]::new)));
        busy.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, Theme.SPACE_3, 0));
        redo();
    }

    // ------------------------------------------------------------------ words
    static String name(int no) {
        return no > 0 ? "Câu " + no : "Câu chưa có số";
    }

    static String names(Collection<Asks.Ask> l) {
        return names(l, false);
    }

    private static String names(Collection<Asks.Ask> l, boolean begins) {
        return names(l.stream().map(Asks.Ask::no).toList(), begins);
    }

    /** "câu 3, câu 4", "12 câu" when there are many. */
    static String names(List<Integer> l, boolean begins) {
        if (l.size() > 5 || l.stream().anyMatch(n -> n <= 0)) {
            return l.size() + " câu";
        }
        String s = l.stream().map(n -> "câu " + n).collect(Collectors.joining(", "));
        return begins && !s.isEmpty() ? "C" + s.substring(1) : s;
    }
}
