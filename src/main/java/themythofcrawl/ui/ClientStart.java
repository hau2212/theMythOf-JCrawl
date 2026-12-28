package themythofcrawl.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.function.BiFunction;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import themythofcrawl.ui.kit.OneRow;
import themythofcrawl.ui.theme.Theme;

/** V_16.25: the first time on the page Khách hàng: one question, two answers. EDT. */
final class ClientStart extends JPanel {
    private static final long serialVersionUID = 1L;
    final JButton share, mail;
    private final JPanel both = new JPanel(new GridBagLayout());
    private boolean below;

    ClientStart(Runnable share, Runnable mail) {
        super(new BorderLayout());
        setOpaque(false);
        this.share = Ui.solidPrimary("Chọn thư mục OneDrive...", t -> Icons.folder(t.accent.onSolid(), 14), share);
        this.mail = Ui.secondaryBtn("Tạo file rồi gửi", t -> Icons.document(t.fg, 14), mail);
        SidePane.Column c = new SidePane.Column();
        SidePane.Stack top = new SidePane.Stack(2);
        top.add(SidePane.text("Khách trả lời bằng cách nào?", t -> t.headingFont, null));
        top.add(ClientSide.small("Cả hai cách dùng cùng một file, đổi lúc nào cũng được."));
        both.setOpaque(false);
        SidePane.Stack all = new SidePane.Stack(Theme.SPACE_4);
        all.add(top);
        all.add(both);
        c.alone(all, Theme.SPACE_6);
        c.end();
        lay(card(Icons::cloud, "Làm chung qua đường dẫn", "Khách mở đường dẫn bằng trình duyệt, ghi thẳng vào ô vàng.",
                new String[] {"Chọn một thư mục trong OneDrive của công ty.", "Bấm Tạo file. JCrawl tạo file ở đó.", "Chuột phải file, chọn Chia sẻ, cho phép sửa, gửi đường dẫn cho khách một lần."},
                "Từ đó về sau chỉ bấm Cập nhật file. Khách ghi gì JCrawl tự thấy trong vài phút.", this.share, true),
                card(Icons::mail, "Gửi file qua mail hay chat", "Khách tải file về, ghi vào ô vàng rồi gửi lại.",
                        new String[] {"Bấm Tạo file, JCrawl tạo file trong dự án.", "Kéo file đó vào mail hay chat gửi khách.", "Khách gửi lại thì kéo file thả vào trang này."},
                        "Khách đổi tên file cũng được, trả lời file cũ cũng được: JCrawl ghép theo từng câu.", this.mail, false));
        JScrollPane s = MainPanel.scroll(c);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(s);
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                boolean now = getWidth() < Theme.current().scaled(720);
                if (now != below) {
                    below = now;
                    lay(both.getComponent(0), both.getComponent(1));
                }
            }
        });
    }

    /** Beside each other, or below when it is narrow. */
    private void lay(java.awt.Component a, java.awt.Component b) {
        both.removeAll();
        for (int i = 0; i < 2; i++) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = below ? 0 : i;
            g.gridy = below ? i : 0;
            g.weightx = 1;
            g.weighty = 1;
            g.fill = GridBagConstraints.BOTH;
            g.insets = new Insets(below && i == 1 ? Theme.SPACE_4 : 0, !below && i == 1 ? Theme.SPACE_4 : 0, 0, 0);
            both.add(i == 0 ? a : b, g);
        }
        both.revalidate();
        both.repaint();
    }

    private static JPanel card(BiFunction<Color, Integer, Icon> icon, String title, String about, String[] steps, String then, JButton go, boolean first) {
        JPanel p = new JPanel(new BorderLayout(0, Theme.SPACE_4)) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                CompareTable.quality(g);
                Theme t = Theme.current();
                g.setColor(t.surface);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g.setColor(first ? t.accent.solidFill() : t.border);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g.dispose();
            }
        };
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(Theme.SPACE_4 + 4, Theme.SPACE_4 + 4, Theme.SPACE_4 + 4, Theme.SPACE_4 + 4));
        SidePane.Stack s = new SidePane.Stack(Theme.SPACE_2);
        OneRow head = new OneRow(24);
        head.setBorder(null);
        JLabel i = new JLabel(Icons.themed(t -> icon.apply(t.accent.text(), 20)));
        JLabel n = new JLabel(title);
        n.setFont(Theme.current().branchFont);
        head.left(i, n);
        s.add(head);
        s.add(ClientSide.small(about));
        for (int k = 0; k < steps.length; k++) {
            JPanel line = new JPanel(new BorderLayout(Theme.SPACE_2, 0));
            line.setOpaque(false);
            JLabel no = new JLabel((k + 1) + ".");
            no.setVerticalAlignment(javax.swing.SwingConstants.TOP);
            line.add(no, BorderLayout.WEST);
            line.add(SidePane.text(steps[k], t -> t.baseFont, null), BorderLayout.CENTER);
            s.add(line);
        }
        s.add(ClientSide.small(then));
        p.add(s, BorderLayout.NORTH);
        p.add(SidePane.row(go), BorderLayout.SOUTH);
        return p;
    }
}
