package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.core.Text;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.Questions;
import themythofcrawl.project.SheetDef;
import themythofcrawl.ui.theme.Theme;

/** V_16.17: a question as it stands in the file for the client: read from the same table that is written to the file, so nothing can differ. */
final class QaClientView {
    /** One line of the sheet: the words at the left, those at the right, a picture. */
    record Row(String name, String text, BufferedImage picture) {
    }

    private QaClientView() {
    }

    static List<Row> rows(ProjectData d, String id, java.util.function.BiFunction<ProjectData.QaRef, String, byte[]> remote) {
        ProjectWorkbook.Options o = new ProjectWorkbook.Options(d.letters(), "Khách hàng", true, 320, true, List.of(), remote, d.config().name).only(List.of(id));
        List<Row> out = new ArrayList<>();
        for (ProjectWorkbook.Table t : ProjectWorkbook.tables(d, List.of(SheetDef.of(SheetDef.Type.QA_DETAIL)), o)) {
            for (int i = 0; i < t.rows().size(); i++) {
                int at = i;
                List<Object> r = t.rows().get(i);
                BufferedImage img = t.pictures().stream().filter(p -> p.row() == at).map(p -> QaPictures.decode(p.data())).findFirst().orElse(null);
                String a = r.size() > 1 ? word(r.get(1)) : "", b = r.size() > 2 ? word(r.get(2)) : "";
                if (img != null || !a.isEmpty() || !b.isEmpty()) {
                    out.add(new Row(a, b, img));
                }
            }
        }
        return out;
    }

    private static String word(Object v) {
        return v instanceof Xlsx.StyledCell c ? word(c.value()) : Text.nz(v == null ? "" : String.valueOf(v));
    }

    static void open(MainPanel ui, Questions.Ask a) {
        DialogFrame f = new DialogFrame(ui, a.title() + " trong file gửi khách", "Đúng phần này nằm ở sheet Chi tiết Q&A. Lời nội bộ và ghi chú của nhóm không có trong file.", 760);
        SidePane.Column page = new SidePane.Column();
        JScrollPane s = MainPanel.scroll(page);
        s.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        s.setPreferredSize(new Dimension(10, Theme.current().scaled(440)));
        f.fill(s, 0);
        f.right(f.closeButton("Đóng"));
        f.work("Đang dựng đúng như trong file", () -> {
            ProjectData d = ui.project.buildNow();
            if (d == null) {
                throw new IllegalStateException("Workspace này chưa lưu trên đĩa nên chưa tạo file gửi khách được.");
            }
            var sync = ui.project.sync();
            return rows(d, a.item().id(), sync == null ? null : sync::remoteImage);
        }, l -> {
            f.say("", null);
            page.removeAll();
            for (int i = 0; i < l.size(); i++) {
                page.section(line(l.get(i), i == 0), i == 0);
            }
            page.end();
            page.revalidate();
            page.repaint();
        });
        f.show();
    }

    private static JComponent line(Row r, boolean first) {
        if (first) {
            return SidePane.text(r.name, t -> t.boldFont, null);
        }
        JPanel p = new JPanel(new BorderLayout(Theme.SPACE_3, 0));
        p.setOpaque(false);
        if (r.picture != null) {
            p.add(new Shot(r.picture), BorderLayout.CENTER);
            return p;
        }
        var name = SidePane.text(r.name, t -> t.boldFont, null);
        JPanel left = new JPanel(new BorderLayout());
        left.setOpaque(false);
        left.setPreferredSize(new Dimension(Theme.current().scaled(150), Theme.current().scaled(20)));
        left.add(name);
        p.add(left, BorderLayout.WEST);
        boolean answer = r.name.equals(ProjectWorkbook.ANSWER_HEADER);
        p.add(SidePane.text(answer && r.text.isEmpty() ? "Ô trống để khách ghi câu trả lời" : r.text, t -> t.baseFont, answer && r.text.isEmpty() ? t -> t.neutral : null), BorderLayout.CENTER);
        return p;
    }

    private static final class Shot extends JComponent {
        private static final long serialVersionUID = 1L;
        private final transient BufferedImage img;

        Shot(BufferedImage i) {
            img = i;
            Theme t = Theme.current();
            double f = Math.min(1, Math.min(t.scaled(680) / (double) i.getWidth(), t.scaled(420) / (double) i.getHeight()));
            setPreferredSize(new Dimension((int) (i.getWidth() * f), (int) (i.getHeight() * f)));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            double f = Math.min(1, Math.min(getWidth() / (double) img.getWidth(), getHeight() / (double) img.getHeight()));
            g.drawImage(img, 0, 0, (int) (img.getWidth() * f), (int) (img.getHeight() * f), null);
            g.dispose();
        }
    }
}
