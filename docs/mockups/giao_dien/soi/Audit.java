package themythofcrawl.ui;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.atomic.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import themythofcrawl.app.*;
import themythofcrawl.core.*;
import themythofcrawl.excel.*;
import themythofcrawl.model.*;
import themythofcrawl.project.*;
import themythofcrawl.store.*;

/** Scratch only: opens every screen, dialog and menu with made-up data, saves a picture and lints what is on screen. */
public class Audit {
    static Path out; static PrintWriter issues, texts; static JFrame fr; static MainPanel ui; static Engine e; static Workspaces ws; static String cur = ""; static Set<String> want;
    static final Service SVC = new Service("shop.example.test", 443, true);

    static Engine.Message msg(String m, String p, int st) {
        String rq = m + " " + p + " HTTP/1.1\r\nHost: shop.example.test\r\nAuthorization: Bearer ADMIN_TOKEN\r\nContent-Type: application/json\r\n\r\n" + (m.equals("GET") ? "" : "{\"qty\":1}");
        return new Engine.Message(SVC, rq.getBytes(StandardCharsets.ISO_8859_1), ("HTTP/1.1 " + st + " OK\r\nContent-Type: application/json\r\n\r\n{\"id\":7,\"name\":\"demo\"}").getBytes(StandardCharsets.ISO_8859_1), "https://shop.example.test" + p);
    }
    static Object call(Object o, String name, Object... a) {
        try { for (Class<?> c = o instanceof Class<?> k ? k : o.getClass(); c != null; c = c.getSuperclass()) for (Method m : c.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == a.length) { m.setAccessible(true); return m.invoke(o instanceof Class<?> ? null : o, a); }
            throw new NoSuchMethodException(name);
        } catch (Exception ex) { throw new RuntimeException(name + ": " + (ex.getCause() != null ? ex.getCause() : ex), ex); }
    }
    static void edt(Runnable r) throws Exception { SwingUtilities.invokeAndWait(() -> { try { r.run(); } catch (Throwable t) { issues.println(cur + "\tEXCEPTION\t" + t + (t.getCause() != null ? " / " + t.getCause() : "")); System.out.println("EX " + cur + " " + t); } }); }
    static boolean skip(String n) { return want != null && want.stream().noneMatch(n::startsWith); }

    static void save(Component c, String name) throws Exception {
        BufferedImage[] img = new BufferedImage[1];
        double z = Double.parseDouble(System.getProperty("sun.java2d.uiScale", "1"));
        edt(() -> { BufferedImage b = new BufferedImage((int) Math.max(1, c.getWidth() * z), (int) Math.max(1, c.getHeight() * z), BufferedImage.TYPE_INT_RGB); Graphics2D g = b.createGraphics(); g.scale(z, z); g.setColor(Color.WHITE); g.fillRect(0, 0, b.getWidth(), b.getHeight()); c.paint(g); g.dispose(); img[0] = b; });
        ImageIO.write(img[0], "png", out.resolve(name + ".png").toFile());
    }
    static void page(String name, Runnable r) throws Exception { if (skip(name)) return; cur = name; edt(r); Thread.sleep(900); edt(() -> { fr.validate(); lint(fr.getContentPane()); }); save(fr.getRootPane(), name); closeAll(); }
    static void closeAll() throws Exception { edt(() -> { MenuSelectionManager.defaultManager().clearSelectedPath(); for (Window w : Window.getWindows()) if (w != fr && w.isShowing() && !(w instanceof JFrame)) { w.setVisible(false); w.dispose(); } }); Thread.sleep(120); }
    static void dlg(String name, Runnable r) throws Exception {
        if (skip(name)) return; cur = name;
        SwingUtilities.invokeLater(() -> { try { r.run(); } catch (Throwable t) { issues.println(name + "\tEXCEPTION\t" + t + (t.getCause() != null ? " / " + t.getCause() : "")); System.out.println("EX " + name + " " + t); } });
        Thread.sleep(1500); List<Window> ds = new ArrayList<>();
        edt(() -> { for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isShowing()) ds.add(d); });
        if (ds.isEmpty()) { System.out.println("NO DIALOG " + name); issues.println(name + "\tNO-DIALOG\t"); return; }
        int i = 0; for (Window w : ds) { JDialog d = (JDialog) w; String nn = name + (i++ == 0 ? "" : "_" + i);
            edt(() -> { texts.println(nn + "\tTITLE\t" + d.getTitle() + "\t" + d.getWidth() + "x" + d.getHeight() + "\tresizable=" + d.isResizable() + "\tmodal=" + d.isModal() + "\tesc=" + (d.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke("ESCAPE")) != null || d.getRootPane().getActionForKeyStroke(KeyStroke.getKeyStroke("ESCAPE")) != null) + "\tdefault=" + (d.getRootPane().getDefaultButton() == null ? "-" : d.getRootPane().getDefaultButton().getText())); lint(d.getContentPane()); });
            save(d.getContentPane(), nn);
            // each tab of the dialog
            List<JTabbedPane> tp = new ArrayList<>(); edt(() -> all(d.getContentPane(), JTabbedPane.class, tp));
            if (!tp.isEmpty()) { JTabbedPane t = tp.get(0); for (int k = 1; k < t.getTabCount(); k++) { int kk = k; cur = nn + "_tab" + k; edt(() -> t.setSelectedIndex(kk)); Thread.sleep(400); edt(() -> lint(d.getContentPane())); save(d.getContentPane(), nn + "_tab" + k); } }
        }
        closeAll(); closeAll();
    }
    static void menu(String name, java.util.function.Supplier<Object> s) throws Exception {
        if (skip(name)) return; cur = name; Object[] m = new Object[1]; edt(() -> m[0] = s.get()); Thread.sleep(300);
        JPopupMenu[] pm = new JPopupMenu[1];
        edt(() -> { if (m[0] instanceof ClusterMenu c) m[0] = c.menu(); if (m[0] instanceof JPopupMenu p) pm[0] = p; else for (MenuElement x : MenuSelectionManager.defaultManager().getSelectedPath()) if (x instanceof JPopupMenu p) { pm[0] = p; break; }
            if (pm[0] == null) for (Window w : Window.getWindows()) if (w.isShowing()) { List<JPopupMenu> l = new ArrayList<>(); all(w, JPopupMenu.class, l); if (!l.isEmpty()) pm[0] = l.get(0); }
            if (pm[0] != null && !pm[0].isShowing()) pm[0].show(fr.getContentPane(), 300, 60); });
        if (pm[0] == null) { System.out.println("NO MENU " + name); issues.println(name + "\tNO-MENU\t"); return; }
        edt(() -> dumpMenu(pm[0], 0)); Thread.sleep(200); save(pm[0], name); closeAll();
    }
    static void dumpMenu(MenuElement m, int depth) {
        for (Component c : m instanceof JMenu j ? j.getMenuComponents() : ((JPopupMenu) m).getComponents()) {
            if (c instanceof JMenu j) { texts.println(cur + "\tMENU\t" + "  ".repeat(depth) + "> " + j.getText()); dumpMenu(j, depth + 1); }
            else if (c instanceof JMenuItem i) texts.println(cur + "\tMENU\t" + "  ".repeat(depth) + i.getText() + (i.isEnabled() ? "" : " [mờ]") + (i.getToolTipText() == null ? "" : "\ttip=" + i.getToolTipText()));
            else if (c instanceof JSeparator) texts.println(cur + "\tMENU\t" + "  ".repeat(depth) + "----"); else texts.println(cur + "\tMENU\t" + "  ".repeat(depth) + "(" + c.getClass().getSimpleName() + ")"); }
    }
    static <T> void all(Component c, Class<T> t, List<T> l) { if (t.isInstance(c)) l.add(t.cast(c)); if (c instanceof Container k) for (Component x : k.getComponents()) all(x, t, l); }

    // ------------------------------------------------------------------ lint
    static String txt(Component c) { return c instanceof JLabel l ? l.getText() : c instanceof AbstractButton b ? b.getText() : null; }
    static String at(Component c) { Point p = SwingUtilities.convertPoint(c, 0, 0, SwingUtilities.getRoot(c)); return p.x + "," + p.y + " " + c.getWidth() + "x" + c.getHeight(); }
    static double lum(Color c) { double[] v = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0}; for (int i = 0; i < 3; i++) v[i] = v[i] <= .03928 ? v[i] / 12.92 : Math.pow((v[i] + .055) / 1.055, 2.4); return .2126 * v[0] + .7152 * v[1] + .0722 * v[2]; }
    static Color bg(Component c) { for (Component k = c; k != null; k = k.getParent()) if (k.isOpaque() && k.getBackground() != null && !(k instanceof AbstractButton)) return k.getBackground(); return Color.WHITE; }
    static void lint(Component c) {
        if (!c.isShowing() || c.getWidth() <= 0) return;
        String t = txt(c); String tip = c instanceof JComponent j ? j.getToolTipText() : null;
        if (t != null && !t.isBlank()) texts.println(cur + "\t" + c.getClass().getSimpleName() + "\t" + t.replace("\n", "\\n") + (tip == null ? "" : "\ttip=" + tip.replace("\n", "\\n")));
        else if (tip != null) texts.println(cur + "\t" + c.getClass().getSimpleName() + "\t(không chữ)\ttip=" + tip.replace("\n", "\\n"));
        if (t != null && !t.isBlank() && !t.startsWith("<html") && !(c instanceof themythofcrawl.ui.kit.OneRow.Slim s && c.getWidth() <= s.slimWidth())) {
            Insets in = ((JComponent) c).getInsets(); FontMetrics fm = c.getFontMetrics(c.getFont()); Icon ic = c instanceof JLabel l ? l.getIcon() : ((AbstractButton) c).getIcon();
            int gap = c instanceof JLabel l ? l.getIconTextGap() : ((AbstractButton) c).getIconTextGap(), need = fm.stringWidth(t) + (ic == null ? 0 : ic.getIconWidth() + gap) + in.left + in.right;
            if (need > c.getWidth() && c.getHeight() < 2 * fm.getHeight() && !(c instanceof JRadioButton) && !(c instanceof JCheckBox)) issues.println(cur + "\tCHU-BI-CAT\t" + t + "\tcần " + need + " có " + c.getWidth() + "\t" + at(c));
            if (c.getFont().getSize() < 11) issues.println(cur + "\tCHU-NHO\t" + t + "\t" + c.getFont().getSize() + "px\t" + at(c));
            if (c instanceof JLabel && c.isEnabled()) { double a = lum(c.getForeground()), b = lum(bg(c)); double k = (Math.max(a, b) + .05) / (Math.min(a, b) + .05); if (k < 4.5) issues.println(cur + "\tTUONG-PHAN\t" + t + "\t" + String.format("%.1f", k) + "\t" + at(c)); }
        }
        if (c instanceof AbstractButton b && !(c instanceof JMenuItem) && (t == null || t.isBlank()) && tip == null && !c.getClass().getName().contains("Basic") && !c.getClass().getName().contains("Metal") && !c.getClass().getName().contains("Flat") && (b.getAccessibleContext().getAccessibleName() == null)) issues.println(cur + "\tNUT-KHONG-TEN\t" + c.getClass().getSimpleName() + "\t" + at(c));
        Container p = c.getParent();
        if (p != null && !(p instanceof JViewport) && !(p instanceof JTabbedPane) && !(p instanceof CellRendererPane) && !(p instanceof JTable) && (t != null || c instanceof JTextField || c instanceof JComboBox)) if (c.getX() + c.getWidth() > p.getWidth() + 2 || c.getY() + c.getHeight() > p.getHeight() + 2) issues.println(cur + "\tTRAN-RA-NGOAI\t" + (t == null ? c.getClass().getSimpleName() : t) + "\t" + at(c) + "\tkhung " + p.getWidth() + "x" + p.getHeight());
        if ((c instanceof JLabel || c instanceof AbstractButton || c instanceof JTextField || c instanceof JTextArea) && !(c.getParent() instanceof JTable) && !(c instanceof JMenuItem)) { int fh = c.getFontMetrics(c.getFont()).getAscent(); Rectangle v = ((JComponent) c).getVisibleRect(); boolean words = c instanceof javax.swing.text.JTextComponent x ? !(x instanceof themythofcrawl.ui.kit.WrappedText) || !x.getText().isEmpty() : t != null && !t.isBlank(); boolean clippedByScroll = SwingUtilities.getAncestorOfClass(JViewport.class, c) != null;
            if (words && (c.getHeight() < fh || (!clippedByScroll && v.height < fh)))issues.println(cur + "\tBI-BEP\t" + (t == null ? c.getClass().getSimpleName() : t) + "\tcao " + Math.min(c.getHeight(), v.height) + ", chữ cần " + fh + "\t" + at(c));
            if (c instanceof JTextField && c.getWidth() < 40) issues.println(cur + "\tO-NHAP-BEP\t" + c.getClass().getSimpleName() + "\trộng " + c.getWidth() + "\t" + at(c)); }
        if (c instanceof Container k && !(c instanceof JLayeredPane) && !(c instanceof JTable) && !(c.getParent() instanceof JTabbedPane && c instanceof JTabbedPane)) { Component[] kids = k.getComponents(); for (int i = 0; i < kids.length; i++) for (int j = i + 1; j < kids.length; j++) if (kids[i].isShowing() && kids[j].isShowing() && !(kids[i] instanceof CellRendererPane) && !(kids[j] instanceof CellRendererPane)) { Rectangle x = kids[i].getBounds().intersection(kids[j].getBounds()); if (x.width > 4 && x.height > 4 && (!(k instanceof JComponent jk) || jk.isOptimizedDrawingEnabled())) issues.println(cur + "\tDE-LEN-NHAU\t" + name(kids[i]) + " + " + name(kids[j]) + "\t" + x.width + "x" + x.height + "\t" + at(kids[j])); } }
        if (c instanceof JTable tb && tb.getTableHeader() != null && tb.getTableHeader().isShowing()) { FontMetrics fm = tb.getFontMetrics(tb.getTableHeader().getFont()); StringBuilder cols = new StringBuilder(); for (int i = 0; i < tb.getColumnCount(); i++) { String h = String.valueOf(tb.getColumnModel().getColumn(i).getHeaderValue()); int w = tb.getColumnModel().getColumn(i).getWidth(); cols.append(h).append('(').append(w).append(") | "); int need = fm.stringWidth(h), cutAt = tb.getTableHeader().getHeight() >= 40 && need + 8 > w ? CellPaint.half(h, fm) : 0; if (cutAt > 0) need = Math.max(fm.stringWidth(h.substring(0, cutAt)), fm.stringWidth(h.substring(cutAt))); if (!h.isBlank() && need + 8 > w && !(i == 0 && (tb.getClass().getSimpleName().equals("Grid") || h.equals("Chọn"))) /* a tick stands there */) issues.println(cur + "\tTIEU-DE-COT-CAT\t" + h + "\tcần " + (need + 8) + " có " + w); }
            texts.println(cur + "\tTABLE\t" + cols + "\trows=" + tb.getRowCount() + " rowH=" + tb.getRowHeight() + " cls=" + tb.getClass().getSimpleName());
            int cut = 0, tot = 0; for (int r = 0; r < Math.min(30, tb.getRowCount()); r++) for (int i = 0; i < tb.getColumnCount(); i++) { Component rc = tb.prepareRenderer(tb.getCellRenderer(r, i), r, i); String s = txt(rc); if (s == null || s.isBlank() || s.startsWith("<html")) continue; tot++; if (rc.getPreferredSize().width > tb.getColumnModel().getColumn(i).getWidth() + 3) cut++; } if (tot > 0 && cut * 4 > tot) issues.println(cur + "\tO-BANG-BI-CAT\t" + cut + "/" + tot + " ô"); }
        if (c instanceof Container k) { Map<Integer,String> hs = new TreeMap<>(); for (Component x : k.getComponents()) if (x instanceof AbstractButton b && x.isShowing() && !(x instanceof JCheckBox) && !(x instanceof JRadioButton) && !(x instanceof themythofcrawl.ui.kit.LinkButton) && b.getText() != null && !b.getText().isBlank()) hs.putIfAbsent(x.getHeight(), b.getText()); if (hs.size() > 1) issues.println(cur + "\tNUT-CAO-THAP\t" + hs); }
        if (c instanceof JScrollPane sp && sp.getHorizontalScrollBar() != null && sp.getHorizontalScrollBar().isShowing() && !(sp.getRowHeader() != null && sp.getRowHeader().getView() instanceof JTable) && !(sp.getViewport().getView() != null && sp.getViewport().getView().getClass().getSimpleName().equals("Grid")) /* the file as it will be: its own widths */) issues.println(cur + "\tCUON-NGANG\t" + (sp.getViewport().getView() == null ? "" : sp.getViewport().getView().getClass().getSimpleName()) + "\t" + at(c));
        if (c instanceof JTextArea ta && !ta.getText().isBlank()) texts.println(cur + "\tJTextArea\t" + ta.getText().replace("\n", "\\n").substring(0, Math.min(1500, ta.getText().replace("\n", "\\n").length())));
        if (c instanceof JTextField tf) { Object ph = tf.getClientProperty("JTextField.placeholderText"); if (ph != null) texts.println(cur + "\tPLACEHOLDER\t" + ph); }
        if (c instanceof JComboBox<?> cb) { StringBuilder sb = new StringBuilder(); for (int i = 0; i < Math.min(12, cb.getItemCount()); i++) sb.append(cb.getItemAt(i)).append(" / "); texts.println(cur + "\tCOMBO\t" + sb); }
        if (c instanceof Container k && !(c instanceof JTable)) for (Component x : k.getComponents()) lint(x);
    }

    static String name(Component c) { String t = txt(c); if (t != null) return t; List<AbstractButton> b = new ArrayList<>(); all(c, AbstractButton.class, b); return b.isEmpty() ? c.getClass().getSimpleName() : "[" + b.get(b.size() - 1).getText() + "]"; }

    // ------------------------------------------------------------------ made-up data
    static void data() throws Exception {
        List<List<Object>> rows = new ArrayList<>(); rows.add(List.of("STT", "PROTOCOL", "PATH", "POSITION"));
        String[] ps = {"POST /api/v1/login", "GET /api/v1/profile", "PUT /api/v1/profile", "GET /api/v1/products", "GET /api/v1/products/{id}", "GET /api/v1/search", "GET /api/v1/cart", "POST /api/v1/cart/items", "DELETE /api/v1/cart/items/{id}", "POST /api/v1/checkout", "GET /api/v1/shipping/fee", "GET /api/v1/orders", "GET /api/v1/orders/{id}", "POST /api/v1/orders/{id}/cancel", "GET /api/v1/payments/cards", "POST /api/v1/payments/cards", "GET /api/v1/users", "GET /api/v1/users/{id}", "PATCH /api/v1/users/{id}/role", "GET /api/v1/admin/stats", "GET /api/v1/admin/audit-log", "POST /api/v1/export/report", "GET /api/v1/notifications", "POST /api/v1/coupons/apply"};
        for (int i = 0; i < ps.length; i++) { String[] mp = ps[i].split(" "); rows.add(List.of(String.valueOf(i + 1), mp[0], mp[1], i == 7 ? "Cửa hàng > Giỏ hàng" : "")); }
        rows.add(List.of("5", "GET", "/api/v1/banners", "")); rows.add(List.of("26", "GETT", "/api/v1/typo", ""));
        e.setTargets(TargetList.fromRows(rows, "danh_sach_api.xlsx", "Sheet1"));
        String[][] flow = {{"Cửa hàng > button \"Đăng nhập\"", "POST /api/v1/login", "GET /api/v1/profile"}, {"Cửa hàng > icon \"Giỏ hàng\"", "GET /api/v1/cart", "POST /api/v1/cart/items", "DELETE /api/v1/cart/items/12"},
            {"Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\"", "POST /api/v1/checkout", "GET /api/v1/shipping/fee?city=1"}, {"Cửa hàng > icon \"Giỏ hàng\" > button \"Thanh toán\" > \"Thẻ quốc tế\"", "GET /api/v1/payments/cards", "POST /api/v1/payments/cards"},
            {"Cửa hàng > icon \"Đơn đã mua\"", "GET /api/v1/orders", "GET /api/v1/orders/77", "GET /api/v1/orders/77/invoice"}, {"Cửa hàng > icon \"Đơn đã mua\" > button \"Hủy đơn\"", "POST /api/v1/orders/77/cancel"},
            {"Cửa hàng > ô tìm kiếm", "GET /api/v1/search?q=giay", "GET /api/v1/products", "GET /api/v1/products/9"}, {"Quản trị > Người dùng", "GET /api/v1/users", "GET /api/v1/users/15", "PATCH /api/v1/users/15/role"}, {"Quản trị > Thống kê", "GET /api/v1/admin/stats", "GET /api/v1/admin/audit-log?page=1", "GET /api/v1/reports/daily"}};
        for (String[] f : flow) { e.setDestination(f[0]); for (int i = 1; i < f.length; i++) { String[] mp = f[i].split(" "); e.process(msg(mp[0], mp[1], 200), "Proxy", true, e.activeBranch().id()); } }
        e.awaitCaptures(); List<ApiGroup> g = e.groups(); e.confirm(g.subList(0, Math.max(0, g.size() - 5)), "");
        for (int i = 0; i < g.size() - 2; i++) if (g.get(i).method().equals("GET")) e.replay(g.get(i), e.defaultTargets(g.get(i), true));
        for (int w = 0; w < 120 && e.queue().queued() + e.queue().inFlight() > 0; w++) Thread.sleep(100);
        e.setDestination("Cửa hàng > icon \"Đơn đã mua\""); e.process(msg("GET", "/api/v1/profile", 200), "Proxy", true, e.activeBranch().id()); e.process(msg("GET", "/api/v1/cart", 200), "Proxy", true, e.activeBranch().id()); e.awaitCaptures();
        ApiGroup u = find("/api/v1/users/15"), o = find("/api/v1/orders/77"), c = find("/api/v1/payments/cards");
        e.putBug(u, BugMark.create(BugMark.Type.IDOR, BugMark.Severity.HIGH, BugMark.Status.CONFIRMED, "03_UserA", "Đổi id thấy hồ sơ người khác", "An")); e.putBug(find("/api/v1/admin/stats"), BugMark.create(BugMark.Type.PRIVILEGE, BugMark.Severity.CRITICAL, BugMark.Status.SUSPECT, "03_UserA", "User thường xem được thống kê", "An"));
        e.putBug(o, BugMark.create(BugMark.Type.IDOR, BugMark.Severity.MEDIUM, BugMark.Status.FIXED, "04_UserB", "", "Bình"));
        BufferedImage bi = new BufferedImage(640, 400, BufferedImage.TYPE_INT_RGB); Graphics2D gg = bi.createGraphics(); gg.setColor(new Color(230, 240, 255)); gg.fillRect(0, 0, 640, 400); gg.setColor(Color.DARK_GRAY); gg.drawString("Ảnh minh họa (dữ liệu giả)", 40, 60); gg.dispose(); ByteArrayOutputStream bo = new ByteArrayOutputStream(); ImageIO.write(bi, "png", bo);
        String im = e.addQaImage(u, bo.toByteArray());
        e.putQa(u, QaItem.create(QaItem.Kind.QA, "Nhân viên có được xem hồ sơ của người dùng khác không?", List.of(im), "A", "An").edit().images(List.of(new QaItem.QaImage(im, QaItem.QaImage.Role.STEP, 1, "Đăng nhập bằng nhân viên", "Mở trang Người dùng", ""))).severity(QaItem.Severity.HIGH).askTo(QaItem.AskTo.values()[0]).due("30/12/2026").done());
        e.putQa(o, QaItem.create(QaItem.Kind.QA, "Đơn đã giao có được hủy không?", List.of(), "A", "Bình").withAnswer("Không, chỉ hủy khi chưa giao.", "Khách hàng", QaItem.Status.ANSWERED)); e.putQa(c, QaItem.create(QaItem.Kind.INFO, "Môi trường test dùng thẻ giả.", List.of(), "A", "An"));
    }
    static ApiGroup find(String p) { return e.groups().stream().filter(x -> x.path().startsWith(p)).findFirst().orElse(e.groups().get(0)); }

    static void tab(String t) { for (int i = 0; i < ui.tabs.getTabCount(); i++) if (ui.tabs.getTitleAt(i).equals(t)) ui.tabs.setSelectedIndex(i); }

    public static void main(String[] a) throws Exception {
        out = Path.of(a[0]); Files.createDirectories(out); if (a.length > 1) want = new HashSet<>(List.of(a[1].split(",")));
        issues = new PrintWriter(new OutputStreamWriter(new FileOutputStream(out.resolve("_issues.tsv").toFile()), StandardCharsets.UTF_8), true); texts = new PrintWriter(new OutputStreamWriter(new FileOutputStream(out.resolve("_texts.tsv").toFile()), StandardCharsets.UTF_8), true);
        String laf = System.getProperty("laf", "com.formdev.flatlaf.FlatLightLaf"); UIManager.setLookAndFeel(laf); themythofcrawl.ui.theme.Theme.onThemeChanged();
        Path root = Files.createTempDirectory("tmoc-audit"); Prefs prefs = Prefs.memory(), up = Prefs.memory(); ws = new Workspaces(prefs, up, root.resolve("x.jar").toString()); ws.setRoot(root);
        e = new Engine(new UiPreview.DemoBridge(), prefs, null); e.open(ws.start("demo", "Cửa hàng")); Config c = e.config().copy(); c.captureEnabled = true; c.sendProfile = Config.SendProfile.CUSTOM; c.sendDelayMs = 0; c.sendJitterPct = 0; e.applyConfig(c);
        int W = Integer.getInteger("w", 1440), H = Integer.getInteger("h", 860); boolean empty = Boolean.getBoolean("empty"); if (!empty) data();
        SwingUtilities.invokeAndWait(() -> { ui = new MainPanel(e, ws, new UiPreview.PlainHost(), "demo"); fr = new JFrame("audit"); fr.getContentPane().add(ui.root(), BorderLayout.CENTER); fr.setSize(W, H); fr.setVisible(true); });
        Thread.sleep(800);
        if (!empty) { e.flush(); FileStorage child = ws.createChild(Path.of(e.workspaceLocation()), "staff", e.templateStateJson()); Workspaces.setMeta(child.dir(), "letter", "B"); Engine eb = new Engine(new UiPreview.DemoBridge(), Prefs.memory(), null); eb.open(child); Config cc = eb.config().copy(); cc.captureEnabled = true; cc.confirmNewApis = false; eb.applyConfig(cc); eb.setDestination("Cửa hàng > icon \"Giỏ hàng\"");
            for (String p : List.of("GET /api/v1/users/99 200", "GET /api/v1/profile 200", "GET /api/v1/cart 200", "GET /api/v1/admin/stats 403", "GET /api/v1/orders 200", "GET /api/v1/staff/tasks 200")) { String[] x = p.split(" "); eb.process(msg(x[0], x[1], Integer.parseInt(x[2])), "Proxy", true, eb.activeBranch().id()); } eb.awaitCaptures(); eb.flush(); eb.close();
            edt(() -> { ui.project.workspaceChanged(); ui.project.config().name = "Cửa hàng"; ui.project.config().me = "An"; ui.project.config().putMember(new ProjectConfig.Member("An", ProjectConfig.Role.PIC, List.of("A"), "")); ui.project.config().putMember(new ProjectConfig.Member("Bình", ProjectConfig.Role.values()[Math.min(2, ProjectConfig.Role.values().length - 1)], List.of("B"), "")); }); Thread.sleep(700);
            try { ProjectData d = ui.project.buildNow(); byte[] x = ProjectWorkbook.xlsx(d, SheetDef.defaults(), new ProjectWorkbook.Options(List.of("A", "B"), "Nộp khách hàng", true, 480, true, List.of(), null, "Cửa hàng")); ClientRound.send(ui.project.store(), x, "BaoCao.xlsx", "An", Map.of()); } catch (Throwable t) { System.out.println("round: " + t); }
            edt(() -> { ui.tracking.setConfig(themythofcrawl.server.TrackingConfig.defaults().withRound("100")); List<themythofcrawl.server.ServerItem> its = new ArrayList<>(); int k = 0; for (ApiGroup g : e.groups()) { if (k++ % 3 == 2) continue; its.add(themythofcrawl.server.ServerItem.from(V117ServerTest.line("s" + k, "100", g.method(), "https://" + g.host() + g.path(), 200, k % 2 == 0 ? "an" : "binh", k % 4 == 0 ? "" : "Home -> " + g.branch().replace(" > ", " -> "), 1 + k % 3))); } its.add(themythofcrawl.server.ServerItem.from(V117ServerTest.line("s90", "100", "POST", "https://shop.example.test/api/v1/export/report", 200, "binh", "Home -> Xuất", 2))); ui.tracking.loadItems(its); }); }
        fr.toFront(); AuditList.run(); edt(() -> { ui.dispose(); fr.dispose(); }); e.close(); System.out.println("done " + out); System.exit(0);
    }
}
