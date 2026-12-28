package themythofcrawl.ui;

import java.awt.Component;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import themythofcrawl.V1613KeepOkTest;
import themythofcrawl.app.Engine;
import themythofcrawl.core.Config;
import themythofcrawl.app.Prefs;
import themythofcrawl.excel.ListFile;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.QaItem;
import themythofcrawl.model.Service;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.store.FileStorage;
import themythofcrawl.store.Workspaces;

/** The made-up project of docs/mockups/giao_dien/excel.html with the real window on it: two web accounts, a standard file with mistakes in it. */
final class ListWorld implements AutoCloseable {
    static final Service SHOP = new Service("shop.example.test", 443, true);
    static final String CART = "Cửa hàng > Giỏ hàng", ORDER = "Cửa hàng > Đơn hàng", USER = "Quản trị > Người dùng", PROD = "Cửa hàng > Sản phẩm", SHIFT = "Ca làm";

    /** Threads that read for a page, or write what was done on it. */
    private static final List<String> PAGES = List.of("JCrawl-list", "JCrawl-qa", "JCrawl-client", "JCrawl-overview", "JCrawl-export", "JCrawl-snapshot", "JCrawl-account", "JCrawl-dialog",
            "JCrawl-project-edit", "JCrawl-client-file", "JCrawl-client-take", "JCrawl-save", "JCrawl-odd", "JCrawl-merge", "JCrawl-export-read", "JCrawl-client-read");

    final FakeTracking t = new FakeTracking();
    Path dir;
    /** The standard file as the customer sent it. */
    Path file;

    static List<List<Object>> rows() {
        List<List<Object>> l = new ArrayList<>();
        l.add(List.of(1, "POST", "/api/v1/login", "Đăng nhập"));
        l.add(List.of(2, "GET", "/api/v1/products", PROD));
        l.add(List.of(3, "GET", "/api/v1/products/{id}", PROD));
        l.add(List.of(4, "GET", "/api/v1/categories", PROD));
        l.add(List.of(5, "GET", "/api/v1/cart", CART));
        l.add(List.of(6, "POST", "/api/v1/cart/items", CART));
        l.add(List.of(7, "DELETE", "/api/v1/cart/items/{id}", CART));
        l.add(List.of(8, "POST", "/api/v1/cart/voucher", CART));
        l.add(List.of(9, "GET", "/api/v1/orders", ORDER));
        l.add(List.of(10, "GET", "/api/v1/orders/{id}", ORDER));
        l.add(List.of(11, "POST", "/api/v1/orders", ORDER));
        l.add(List.of(12, "POST", "/api/v1/orders/{id}/cancel", ORDER));
        l.add(List.of(13, "GET", "/api/v1/users", USER));
        l.add(List.of(14, "GET", "/api/v1/users/{id}", USER));
        l.add(List.of(15, "PUT", "/api/v1/users/{id}/role", USER));
        l.add(List.of(16, "DELETE", "/api/v1/users/{id}", USER));
        l.add(List.of(17, "GET", "/api/v1/admin/stats", USER));
        l.add(List.of(5, "GET", "/api/v1/banners", ""));
        l.add(List.of(19, "GETT", "/api/v1/typo", ""));
        l.add(List.of(20, "GET", "/api/v1/cart", CART));
        return l;
    }

    static Path write(Path to, List<Object> head, List<List<Object>> rows) throws Exception {
        List<String> h = head.stream().map(String::valueOf).toList();
        Files.write(to, Xlsx.write(List.of(new Xlsx.OutSheet("Danh sách", h, rows, h.stream().mapToInt(x -> 20).toArray()))));
        return to;
    }

    static Engine.Message msg(String method, String path, int status) {
        String req = method + " " + path + " HTTP/1.1\r\nHost: " + SHOP.host() + "\r\nAuthorization: Bearer synthetic\r\n\r\n";
        return new Engine.Message(SHOP, req.getBytes(StandardCharsets.ISO_8859_1), ("HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\n\r\n{}").getBytes(StandardCharsets.ISO_8859_1),
                "https://" + SHOP.host() + path);
    }

    static ApiGroup cap(Engine e, String branch, String method, String path, int status) {
        return e.process(msg(method, path, status), "Proxy", true, e.findOrCreateBranch(branch, false).id());
    }

    static void ready(Engine e) {
        Config c = e.config().copy();
        c.captureEnabled = true;
        c.autoSend = false;
        c.confirmNewApis = false;
        c.ignoreStatic = false;
        c.apiRegexEnabled = false;
        e.applyConfig(c);
    }

    /** With the file loaded. */
    ListWorld open(Path in) throws Exception {
        bare(in);
        t.engine.setTargets(ListFile.open(file, null).plan(ListFile.open(file, null).guess, null).list().loadedAt(System.currentTimeMillis()));
        ApiGroup users = t.engine.groups().stream().filter(g -> g.path().equals("/api/v1/users")).findFirst().orElseThrow();
        t.engine.putQa(users, QaItem.create(QaItem.Kind.QA, "Nhân viên xem được danh sách người dùng. Có đúng thiết kế không?", List.of(), "A", "An"));
        read();
        return this;
    }

    /** Before any file: two accounts have called some APIs. */
    ListWorld bare(Path in) throws Exception {
        dir = in;
        file = write(in.resolve("danh_sach_api.xlsx"), List.of("STT", "PROTOCOL", "PATH", "POSITION"), rows());
        t.open(in, "3");
        Engine a = t.engine;
        ready(a);
        cap(a, PROD, "GET", "/api/v1/products", 200);
        cap(a, PROD, "GET", "/api/v1/products/41", 200);
        cap(a, CART, "GET", "/api/v1/cart", 200);
        cap(a, CART, "POST", "/api/v1/cart/items", 200);
        cap(a, CART, "DELETE", "/api/v1/cart/items/7", 500);
        cap(a, ORDER, "GET", "/api/v1/orders", 200);
        cap(a, ORDER, "GET", "/api/v1/orders/88", 200);
        cap(a, USER, "GET", "/api/v1/users", 200);
        cap(a, USER, "GET", "/api/v1/users/12", 200);
        cap(a, USER, "GET", "/api/v1/admin/stats", 200);
        cap(a, ORDER, "GET", "/api/v1/orders/88/invoice", 200);
        a.awaitCaptures();
        a.flush();
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), in.resolve("x.jar").toString());
        ws.setRoot(in);
        Workspaces.setMeta(Path.of(a.workspaceLocation()), "account", "Quản lý");
        FileStorage child = ws.createChild(Path.of(a.workspaceLocation()), "staff", a.templateStateJson());
        Workspaces.setMeta(child.dir(), "account", "Nhân viên");
        Workspaces.setMeta(child.dir(), "letter", "B");
        Engine b = new Engine(new V1613KeepOkTest.Site(), Prefs.memory(), null);
        b.open(child);
        ready(b);
        cap(b, PROD, "GET", "/api/v1/products", 200);
        cap(b, CART, "GET", "/api/v1/cart", 200);
        cap(b, USER, "GET", "/api/v1/users", 200);
        cap(b, USER, "GET", "/api/v1/admin/stats", 403);
        cap(b, SHIFT, "GET", "/api/v1/shift/today", 200);
        b.awaitCaptures();
        b.flush();
        b.close();
        FakeTracking.edt(() -> {
            t.ui.project.workspaceChanged();
            ProjectConfig c = t.ui.project.config();
            c.name = "Cửa hàng ABC";
            c.me = "An";
            c.putMember(new ProjectConfig.Member("An", ProjectConfig.Role.PIC, List.of("A"), ""));
            c.putMember(new ProjectConfig.Member("Bình", ProjectConfig.Role.MEMBER, List.of("B"), ""));
            t.ui.project.saveConfig("Đặt tên dự án");
        });
        read();
        return this;
    }

    /** A name of letters for a number: no name of an API that looks like an id. */
    static String word(int i) {
        String[] a = {"kho", "don", "gia", "thu", "chi", "ban", "mua", "hang", "nhan", "vien", "luong", "phieu", "bang", "tuyen", "xuat"};
        return a[i / 225 % 15] + "-" + a[i / 15 % 15] + "-" + a[i % 15];
    }

    /** {@code n} rows in the file and {@code accounts} web accounts that called a third of them each. */
    ListWorld large(Path in, int n, int accounts) throws Exception {
        dir = in;
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            rows.add(List.of(i + 1, i % 3 == 0 ? "POST" : "GET", "/api/v1/" + word(i % 40) + "/" + word(i) + (i % 5 == 0 ? "/{id}" : ""), "Khu " + i % 40 + " > Mục " + i % 7));
        }
        file = write(in.resolve("lon.xlsx"), List.of("STT", "Method", "Path", "Vị trí"), rows);
        t.open(in, "3");
        ready(t.engine);
        Workspaces ws = new Workspaces(Prefs.memory(), Prefs.memory(), in.resolve("x.jar").toString());
        ws.setRoot(in);
        for (int k = 0; k < accounts; k++) {
            Engine e = t.engine;
            FileStorage child = null;
            if (k > 0) {
                child = ws.createChild(Path.of(t.engine.workspaceLocation()), "tk" + k, t.engine.templateStateJson());
                Workspaces.setMeta(child.dir(), "letter", String.valueOf((char) ('A' + k)));
                e = new Engine(new V1613KeepOkTest.Site(), Prefs.memory(), null);
                e.open(child);
                ready(e);
            }
            List<Engine.Message> ms = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (i % 3 == k % 3) {
                    ms.add(msg(String.valueOf(rows.get(i).get(1)), String.valueOf(rows.get(i).get(2)).replace("{id}", "" + (i + 7)), i % 11 == k ? 403 : 200));
                }
            }
            e.submitManual(ms, false, e.findOrCreateBranch("Chưa xếp " + k, false).id());
            e.awaitCaptures();
            e.flush();
            if (child != null) {
                e.close();
            }
        }
        FakeTracking.edt(() -> t.ui.project.workspaceChanged());
        read();
        return this;
    }

    ListPage page() {
        return t.ui.listPage;
    }

    /** The project and the page as they are after everything that runs has ended. */
    void read() throws Exception {
        t.ui.project.sync().cycle();
        idle();
        FakeTracking.edt(() -> page().read());
        idle();
    }

    void act(Runnable r) throws Exception {
        FakeTracking.edt(r);
        idle();
    }

    static <T> T get(Supplier<T> s) throws Exception {
        AtomicReference<T> r = new AtomicReference<>();
        FakeTracking.edt(() -> r.set(s.get()));
        return r.get();
    }

    /** No background thread of the page or the project is running, and the EDT has nothing left. */
    void idle() throws Exception {
        long end = System.currentTimeMillis() + 20_000;
        int quiet = 0;
        // Swing hands over the result of a worker up to 33 ms after its thread has finished
        int enough = Thread.getAllStackTraces().keySet().stream().anyMatch(x -> x.getName().startsWith("SwingWorker")) ? 15 : 3;
        while (quiet < enough) {
            boolean busy = Thread.getAllStackTraces().keySet().stream().anyMatch(x -> x.isAlive() && (PAGES.stream().anyMatch(x.getName()::startsWith)
                    || (x.getName().startsWith("SwingWorker") || x.getName().startsWith("jcrawl-project-sync")) && x.getState() != Thread.State.WAITING
                            && x.getState() != Thread.State.TIMED_WAITING));
            FakeTracking.edt(() -> { });
            quiet = busy ? 0 : quiet + 1;
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("vẫn còn chạy: " + Thread.getAllStackTraces().keySet().stream().map(Thread::getName).filter(x -> x.startsWith("JCrawl") || x.startsWith("Swing")).toList());
            }
            Thread.sleep(busy ? 10 : 3);
        }
    }

    TargetList list() {
        return t.engine.targets();
    }

    static List<String> texts(java.awt.Container c) {
        List<String> l = new ArrayList<>();
        for (Component k : c.getComponents()) {
            if (k.isVisible()) {
                if (k instanceof javax.swing.AbstractButton b) {
                    l.add(b.getText());
                } else if (k instanceof javax.swing.JLabel b) {
                    l.add(b.getText());
                } else if (k instanceof javax.swing.text.JTextComponent b) {
                    l.add(b.getText());
                } else if (k instanceof themythofcrawl.ui.kit.Pill b) {
                    l.add(b.getText());
                }
                if (k instanceof java.awt.Container x) {
                    l.addAll(texts(x));
                }
            }
        }
        return l;
    }

    @Override
    public void close() throws Exception {
        t.close();
    }
}
