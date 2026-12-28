package themythofcrawl.client;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import themythofcrawl.model.QaItem;
import themythofcrawl.project.PictureBytes;
import themythofcrawl.project.PictureLook;

/** A project with questions, its file for the client, and what the client and the user do. */
final class World {
    final Map<String, QaItem> items = new LinkedHashMap<>();
    final Map<String, Integer> numbers = new HashMap<>();
    final Map<String, byte[]> pictures = new HashMap<>();
    final Map<String, PictureLook> looks = new HashMap<>();
    final Path folder;
    Path file;
    ClientBook.Layout layout = ClientBook.Layout.PAGES;
    String lang = "vi";
    SharedFile shared;

    World(Path dir, SharedFile.Disk disk) throws IOException {
        java.nio.file.Files.createDirectories(dir.resolve("onedrive"));
        folder = dir.resolve("chung");
        file = dir.resolve("onedrive").resolve("Hỏi đáp.xlsx");
        shared = SharedFile.of(folder, disk);
    }

    static byte[] picture(int seed, int w, int h) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        java.util.Random r = new java.util.Random(seed);
        for (int k = 0; k < 14; k++) {
            g.setColor(new Color(r.nextInt(0xFFFFFF)));
            g.fillRect(r.nextInt(w), r.nextInt(h), 1 + r.nextInt(w / 3 + 1), 1 + r.nextInt(h / 3 + 1));
        }
        g.dispose();
        return PictureBytes.png(i);
    }

    QaItem ask(String question, int pics) {
        String id = "qa-" + (1000 + items.size());
        List<QaItem.QaImage> l = new ArrayList<>();
        for (int k = 0; k < pics; k++) {
            String name = "a" + k + ".png";
            pictures.put(id + "/" + name, picture(items.size() * 100 + k, 300 + 20 * k, 200));
            l.add(QaItem.QaImage.of(name));
        }
        QaItem q = new QaItem(id, QaItem.Kind.QA, question, l, "", QaItem.Status.SENT, "", "An", 1_000L + items.size(), "", 0, null, QaItem.AskTo.CUSTOMER, "", List.of(), 0, "", 0);
        items.put(id, q);
        numbers.put(id, items.size());
        return q;
    }

    final Asks.Album album = new Asks.Album() {
        @Override
        public byte[] picture(String question, String name) {
            return pictures.get(question + "/" + name);
        }

        @Override
        public PictureLook look(String question, String name) {
            return looks.get(question + "/" + name);
        }

        @Override
        public byte[] gift(String f) {
            return shared.gift(f);
        }
    };

    List<Asks.Ask> all() {
        return items.values().stream().map(q -> new Asks.Ask(q, numbers.get(q.id()), "Đơn hàng")).toList();
    }

    Set<String> open() {
        return items.values().stream().filter(Asks::open).map(QaItem::id).collect(Collectors.toSet());
    }

    Asks.Plan plan(Shared s) {
        return Asks.plan(s, "Cửa hàng ABC", all(), open(), layout, lang, album, () -> false);
    }

    SharedFile.Written write() throws IOException {
        return shared.write(file, this::plan, "An", true, x -> { }, () -> false);
    }

    /** The client opens the file, does something and saves it. */
    void client(java.util.function.Consumer<ClientHand> what) throws IOException {
        client(file, what);
    }

    static void client(Path f, java.util.function.Consumer<ClientHand> what) throws IOException {
        ClientHand h = new ClientHand(f);
        what.accept(h);
        h.save(f);
        java.nio.file.Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + (tick += 1000)));
    }

    private static long tick = 5_000;

    void take(String id) throws IOException {
        Shared.Talk t = shared.state().talks.get(id);
        items.put(id, items.get(id).withMessage(new QaItem.Msg(t.by.isEmpty() ? "Khách hàng" : t.by, 0, t.answer, true)));
        shared.change(s -> s.take(id));
    }

    String cell(String id) throws IOException {
        return read().answers.get(id).text();
    }

    ClientRead read() throws IOException {
        themythofcrawl.excel.BookRead b = themythofcrawl.excel.BookRead.of(file);
        return ClientRead.of(b, shared.state().ours(b.pics));
    }
}
