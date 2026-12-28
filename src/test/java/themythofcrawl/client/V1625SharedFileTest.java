package themythofcrawl.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.client.Shared.New;
import themythofcrawl.model.QaItem;

/** V_16.25: one file for the client, written again and again. Whatever happens, no word of the client gets lost. */
class V1625SharedFileTest {
    @TempDir
    Path dir;

    private World world() throws IOException {
        return new World(dir, new SharedFile.Disk());
    }

    @Test
    void whatTheClientWritesIsReadAndStaysWhereItWas() throws Exception {
        for (ClientBook.Layout l : ClientBook.Layout.values()) {
            World w = new World(dir.resolve(l.name()), new SharedFile.Disk());
            w.layout = l;
            String a = w.ask("Có được xóa đơn không?", 2).id(), b = w.ask("Ai xem được báo cáo?", 0).id();
            w.write();
            assertEquals(SharedFile.At.SAME, w.shared.look(true).at(), "nobody has written anything");
            w.client(c -> {
                c.answer(a, "- Có\n=1+1 <b> & \"thử\"", "Chị Hoa");
                c.sharedWords();
            });
            SharedFile.Seen s = w.shared.look(false);
            assertEquals(Set.of(a), s.found().answers(), l + "");
            assertTrue(s.found().strays().isEmpty() && s.found().gifts().isEmpty(), l + " " + s.found());
            assertEquals("- Có\n=1+1 <b> & \"thử\"", w.shared.state().talks.get(a).answer);
            assertEquals("Chị Hoa", w.shared.state().talks.get(a).by);
            assertEquals(New.ANSWER, w.shared.state().talks.get(a).news());
            w.ask("Câu mới", 1);
            SharedFile.Written x = w.write();
            assertEquals(1, x.plan().fresh().size());
            assertEquals("- Có\n=1+1 <b> & \"thử\"", w.cell(a), "letter by letter");
            assertEquals("", w.cell(b));
            assertEquals(SharedFile.At.SAME, w.shared.look(true).at());
        }
    }

    @Test
    void theAnswerGoesWithTheQuestionThroughEveryLayout() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 1).id();
        w.write();
        w.client(c -> {
            c.answer(a, "Trả lời", "Anh Minh");
            c.paste(a, World.picture(77, 640, 400), "Picture 3");
        });
        for (ClientBook.Layout l : List.of(ClientBook.Layout.ONE, ClientBook.Layout.TABLE, ClientBook.Layout.PAGES, ClientBook.Layout.TABLE, ClientBook.Layout.ONE)) {
            w.layout = l;
            w.write();
            ClientRead r = w.read();
            assertEquals("Trả lời", r.answers.get(a).text(), l + "");
            assertEquals("Anh Minh", r.answers.get(a).by());
            assertTrue(r.pictures.contains(a + ":khach:1"), l + " " + r.pictures);
            assertEquals(1, w.shared.state().gifts.size(), "the picture is known, it is not a new one");
        }
    }

    @Test
    void anAnswerThatWasTakenGoesToTheOthersThatAreOver() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 1).id(), b = w.ask("Câu hai", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Được", "Chị Hoa"));
        w.shared.look(false);
        w.take(a);
        assertEquals(New.NONE, w.shared.state().talks.get(a).news());
        SharedFile.Written x = w.write();
        assertEquals(1, x.plan().leaving().size());
        assertFalse(w.read().answers.containsKey(a));
        assertTrue(w.read().answers.containsKey(b));
        assertEquals("Được", x.plan().content().over().get(0).answer());
    }

    @Test
    void anotherAnswerAfterItWasTakenIsShownWithBoth() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Được", ""));
        w.shared.look(false);
        w.take(a);
        w.client(c -> c.answer(a, "Không được", ""));
        w.shared.look(false);
        Shared.Talk t = w.shared.state().talks.get(a);
        assertEquals(New.CHANGED, t.news());
        assertEquals("Được", t.taken);
        assertEquals("Không được", t.answer);
        w.client(c -> c.answer(a, "", ""));
        w.shared.look(false);
        t = w.shared.state().talks.get(a);
        assertEquals(New.ERASED, t.news());
        assertEquals("Không được", t.erased);
        assertTrue(t.was.contains("Được") && t.was.contains("Không được"));
    }

    @Test
    void theClientAsksBackAndGetsAnEmptyCellBelowTheTalk() throws Exception {
        World w = world();
        String a = w.ask("Có cần khóa không?", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Khóa cái gì?", "Chị Hoa"));
        w.shared.look(false);
        assertEquals(New.ASKS_BACK, w.shared.state().talks.get(a).news());
        w.items.put(a, w.items.get(a).edit().say(new QaItem.Msg("Chị Hoa", 1, "Khóa cái gì?", true)).say(new QaItem.Msg("An", 2, "Khóa tài khoản.", false, true)).done());
        w.shared.change(s -> s.moved(a));
        assertEquals(New.NONE, w.shared.state().talks.get(a).news());
        SharedFile.Written x = w.write();
        assertEquals("", w.cell(a));
        assertEquals(List.of("Khóa cái gì?", "Khóa tài khoản."), x.plan().content().asks().get(0).talk().stream().map(Quest.Turn::text).toList());
        assertEquals(SharedFile.At.SAME, w.shared.look(true).at());
        assertEquals(New.NONE, w.shared.state().talks.get(a).news(), "nobody has emptied the cell but JCrawl");
        w.client(c -> c.answer(a, "Có", "Chị Hoa"));
        w.shared.look(false);
        assertEquals("Có", w.shared.state().talks.get(a).answer);
    }

    @Test
    void whatIsWrittenElsewhereIsFound() throws Exception {
        for (ClientBook.Layout l : ClientBook.Layout.values()) {
            World w = new World(dir.resolve(l.name()), new SharedFile.Disk());
            w.layout = l;
            String a = w.ask("Câu một có ảnh", 2).id(), b = w.ask("Câu hai", 0).id();
            w.write();
            w.client(c -> {
                c.rename(b, "Trang của tôi");
                c.down(b, 3);
                c.outside(b, "Ghi nhầm ra đây");
                c.note(a, "Ghi chú của khách");
                c.paste(b, World.picture(5, 300, 200), "Picture 9");
            });
            SharedFile.Seen s = w.shared.look(false);
            assertEquals(Map.of("Ghi nhầm ra đây", b, "Ghi chú của khách", a), strays(s.found()), l + "");
            assertEquals(List.of(b), s.found().gifts().stream().map(g -> g.id).toList());
            SharedFile.Written x = w.write();
            assertTrue(x.plan().content().asks().stream().anyMatch(q -> q.talk().stream().anyMatch(t -> t.text().equals("Ghi nhầm ra đây"))), "it stays in the file, where it belongs");
            assertTrue(w.shared.look(true).found() == null, "and is not found a second time");
            w.shared.change(k -> k.belongs(k.strays.stream().filter(y -> y.text.equals("Ghi nhầm ra đây")).findFirst().orElseThrow().key, b, 9));
            assertEquals("Ghi nhầm ra đây", w.shared.state().talks.get(b).answer);
        }
    }

    private static Map<String, String> strays(Shared.Found f) {
        Map<String, String> m = new LinkedHashMap<>();
        f.strays().forEach(x -> m.put(x.text, x.id));
        return m;
    }

    @Test
    void picturesPackedAnewAreStillOurs() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 3).id();
        w.write();
        w.client(c -> {
            c.answer(a, "ok", "");
            c.pack(b -> {
                java.awt.image.BufferedImage i = themythofcrawl.project.PictureBytes.decode(b), s = new java.awt.image.BufferedImage(i.getWidth() / 2, i.getHeight() / 2, 1);
                java.awt.Graphics2D g = s.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(i, 0, 0, s.getWidth(), s.getHeight(), null);
                g.dispose();
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                try {
                    javax.imageio.ImageIO.write(s, "jpeg", o);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
                return o.toByteArray();
            });
        });
        assertTrue(w.shared.look(false).found().gifts().isEmpty());
        w.client(ClientHand::nameless);
        assertTrue(w.shared.look(true).at() == SharedFile.At.SAME, "another program has thrown the names away");
        w.client(c -> c.pack(b -> World.picture(4321, 300, 200)));
        assertEquals(1, w.shared.look(true).found().gifts().size(), "one that is really another one is of the client");
    }

    @Test
    void aPictureTheClientTakesOutAgainIsNotPutBack() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 1).id();
        w.write();
        w.client(c -> c.paste(a, World.picture(5, 300, 200), "Picture 9"));
        w.shared.look(false);
        w.write();
        assertTrue(w.read().pictures.contains(a + ":khach:1"));
        w.client(c -> c.takeOut(a + ":khach:1"));
        w.shared.look(false);
        w.write();
        assertFalse(w.read().pictures.contains(a + ":khach:1"));
        assertEquals(1, w.shared.state().gifts.size(), "but it is kept");
        assertNotNull(w.shared.gift(w.shared.state().gifts.get(0).file()));
    }

    @Test
    void aPageThrownAwayComesBackWithItsWords() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id(), b = w.ask("Câu hai", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Trả lời một", ""));
        w.shared.look(false);
        w.client(c -> c.delete(a));
        assertEquals(Set.of(a), w.shared.look(false).found().missing());
        assertEquals("Trả lời một", w.shared.state().talks.get(a).answer);
        w.write();
        assertEquals("Trả lời một", w.cell(a));
        assertEquals("", w.cell(b));
    }

    @Test
    void anOldFileByMailAddsAndNeverTakesAway() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id(), b = w.ask("Câu hai", 0).id();
        w.write();
        Path mail = Files.copy(w.file, dir.resolve("gui lai.xlsx"));
        w.client(c -> c.answer(a, "Bản mới", "Chị Hoa"));
        w.shared.look(false);
        w.write();
        World.client(mail, c -> {
            c.answer(a, "", "");
            c.answer(b, "Từ mail", "Anh Minh");
        });
        assertEquals(Set.of(b), w.shared.copy(mail).answers());
        assertEquals("Bản mới", w.shared.state().talks.get(a).answer, "the empty cell of an old file says nothing");
        assertNull(w.shared.copy(mail), "the same file twice");
        w.write();
        assertEquals("Từ mail", w.cell(b), "now it is in the file of all");
        Path other = Files.copy(mail, dir.resolve("khac.xlsx"));
        World.client(other, c -> c.answer(a, "Nói khác", "Anh Minh"));
        w.shared.copy(other);
        assertEquals(New.TWO, w.shared.state().talks.get(a).news());
        w.shared.change(s -> s.choose(a, "Nói khác"));
        assertEquals("Nói khác", w.shared.state().talks.get(a).answer);
        assertTrue(w.shared.state().talks.get(a).was.contains("Bản mới"));
    }

    @Test
    void whatOneDriveSplitsIsPutTogether() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id(), b = w.ask("Câu hai", 0).id();
        w.write();
        Path twin = w.file.resolveSibling("Hỏi đáp-MAY-KHACH.xlsx");
        Files.copy(w.file, twin);
        World.client(twin, c -> c.answer(a, "Ở bản kia", ""));
        w.client(c -> c.answer(b, "Ở bản này", ""));
        assertEquals(Set.of(a, b), w.shared.look(false).found().answers());
        w.write();
        assertEquals("Ở bản kia", w.cell(a));
        assertEquals("Ở bản này", w.cell(b));
        assertTrue(Files.exists(twin), "a file somebody else has made is not thrown away");
        assertEquals(SharedFile.At.SAME, w.shared.look(false).at());
    }

    @Test
    void writtenWhileTheNewOneIsBuiltIsReadBeforeItIsOverwritten() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        int[] n = {0};
        SharedFile.Written x = w.shared.write(w.file, s -> {
            if (n[0]++ < 2) {
                try {
                    w.client(c -> c.answer(a, "Lần " + n[0], ""));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
            return w.plan(s);
        }, "An", true, y -> { }, () -> false);
        assertEquals(2, x.again());
        assertEquals("Lần 2", w.cell(a));
        assertEquals("Lần 2", w.shared.state().talks.get(a).answer);
        assertEquals(Set.of(a), w.shared.look(false).found().answers(), "what was read on the way is still said");
    }

    @Test
    void oneWhoWritesNowIsNotDisturbed() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        Files.write(w.file.resolveSibling("~$" + w.file.getFileName()), new byte[] {7, 'C', 'h', 'i', ' ', 'L', 'a', 'n', 0, 0});
        SharedFile.Busy e = assertThrows(SharedFile.Busy.class, () -> w.shared.write(w.file, w::plan, "An", false, y -> { }, () -> false));
        assertEquals("Chi Lan", e.who);
        assertFalse(e.locked);
        assertEquals("Chi Lan", w.shared.look(true).open());
        Files.delete(w.file.resolveSibling("~$" + w.file.getFileName()));
        w.shared.write(w.file, w::plan, "An", false, y -> { }, () -> false);
        w.client(c -> c.answer(a, "x", ""));
        Files.setLastModifiedTime(w.file, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
        w.shared.change(s -> s.wroteAt = System.currentTimeMillis() - 60_000);
        assertThrows(SharedFile.Busy.class, () -> w.shared.write(w.file, w::plan, "An", false, y -> { }, () -> false));
        w.write();
        assertEquals("x", w.cell(a));
    }

    @Test
    void twoOfTheTeamWriteOneAfterTheOther() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id(), b = w.ask("Câu hai", 0).id();
        w.write();
        World v = new World(dir.resolve("may hai"), new SharedFile.Disk());
        v.items.putAll(w.items);
        v.numbers.putAll(w.numbers);
        v.file = w.file;
        v.shared.adopt(w.file);
        w.client(c -> c.answer(a, "Được", "Chị Hoa"));
        String n = v.ask("Câu của máy hai", 0).id();
        v.write();
        assertEquals("Được", v.shared.state().talks.get(a).answer);
        SharedFile.Unknown e = assertThrows(SharedFile.Unknown.class, w::write);
        assertEquals(1, e.count);
        w.items.put(n, v.items.get(n));
        w.numbers.put(n, 3);
        w.write();
        assertEquals("Được", w.cell(a));
        assertTrue(w.read().answers.keySet().containsAll(Set.of(a, b, n)));
        assertEquals(3, w.shared.state().turn, "it goes on from what the other one had");
        assertTrue(v.shared.look(false).team());
        assertEquals(New.ANSWER, v.shared.state().talks.get(a).news(), "nobody has emptied it");
    }

    @Test
    void aFileThatIsGoneOrStrangeIsNotWrittenOver() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Được", ""));
        w.shared.look(false);
        Files.delete(w.file);
        assertEquals(SharedFile.At.GONE, w.shared.look(false).at());
        w.write();
        assertEquals("Được", w.cell(a), "made again from what is known");
        World v = new World(dir.resolve("khac"), new SharedFile.Disk());
        v.ask("Dự án khác", 0);
        v.write();
        byte[] theirs = Files.readAllBytes(v.file);
        assertThrows(SharedFile.Stranger.class, () -> w.shared.write(v.file, w::plan, "An", true, y -> { }, () -> false));
        assertThrows(SharedFile.Stranger.class, () -> w.shared.adopt(v.file));
        assertThrows(SharedFile.Stranger.class, () -> w.shared.copy(v.file));
        org.junit.jupiter.api.Assertions.assertArrayEquals(theirs, Files.readAllBytes(v.file));
        Files.write(w.file, new byte[] {1, 2, 3});
        assertEquals(SharedFile.At.BROKEN, w.shared.look(true).at());
        assertThrows(IOException.class, w::write);
        assertEquals(3, Files.size(w.file));
    }

    /** Whatever fails, and wherever: the file is the one before or the new one, and every word is there. */
    @Test
    void brokenOffAtEveryStep() throws Exception {
        int steps = 0;
        for (int at = 0; at < 60; at++) {
            for (int kind = 0; kind < 3; kind++) {
                Breaks d = new Breaks();
                World w = new World(dir.resolve("b" + at + "_" + kind), d);
                String a = w.ask("Câu một", 1).id(), b = w.ask("Câu hai", 0).id();
                w.write();
                w.client(c -> c.answer(a, "Được", "Chị Hoa"));
                w.ask("Câu ba", 0);
                d.left = at;
                d.kind = kind;
                boolean failed = false;
                try {
                    w.write();
                } catch (IOException | IllegalStateException e) {
                    failed = true;
                }
                d.left = -1;
                w.shared = SharedFile.of(w.folder, new SharedFile.Disk());                     // Burp was started again
                w.shared.look(true);
                assertEquals("Được", w.shared.state().talks.get(a).answer, at + " " + kind);
                assertEquals("Được", w.cell(a), at + " " + kind);
                assertEquals("", w.cell(b));
                w.write();
                assertEquals(3, w.read().answers.size());
                assertEquals("Được", w.cell(a));
                assertFalse(Files.exists(w.folder.resolve("dang-ghi.json")));
                steps = failed ? Math.max(steps, at + 1) : steps;
            }
            if (at > steps + 1) {
                break;
            }
        }
        assertTrue(steps > 4, "it was broken off at " + steps + " steps");
    }

    /** Fails once: throws, writes half and throws, or stops as if the machine was switched off. */
    private static final class Breaks extends SharedFile.Disk {
        int left = -1, kind;
        boolean dead;

        private boolean now() {
            return left >= 0 && left-- == 0;
        }

        private void alive() throws IOException {
            if (dead) {
                throw new IllegalStateException("tắt máy");
            }
        }

        @Override
        public String stamp(Path f) throws IOException {
            alive();
            if (now()) {
                fail();
            }
            return super.stamp(f);
        }

        @Override
        public void get(Path f, Path local) throws IOException {
            alive();
            if (now()) {
                fail();
            }
            super.get(f, local);
        }

        private void fail() throws IOException {
            if (kind == 2) {
                dead = true;
                throw new IllegalStateException("tắt máy");
            }
            throw new IOException("hỏng");
        }

        @Override
        public void put(Path local, Path f) throws IOException {
            alive();
            if (now()) {
                if (kind != 0) {
                    byte[] b = Files.readAllBytes(local);
                    try (java.nio.channels.FileChannel c = java.nio.channels.FileChannel.open(f, java.nio.file.StandardOpenOption.WRITE)) {
                        c.write(java.nio.ByteBuffer.wrap(b, 0, b.length / 2));
                    }
                }
                fail();
            }
            super.put(local, f);
        }
    }

    @Test
    void goingBackKeepsWhatWasWrittenSince() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 1).id();
        w.write();
        w.items.put(a, w.items.get(a).edit().question("Câu một, sửa lại").done());
        w.ask("Thêm nhầm", 0);
        SharedFile.Written x = w.write();
        assertEquals(1, x.plan().changed().size());
        w.client(c -> c.answer(a, "Được", ""));
        String kept = w.shared.asked(1);
        w.shared.write(null, s -> Asks.again(s, kept, w.all(), w.album), "An", true, y -> { }, () -> false);
        ClientRead r = w.read();
        assertEquals(Set.of(a), r.answers.keySet());
        assertEquals("Được", r.answers.get(a).text());
        assertEquals("Câu một", w.shared.state().talks.get(a).question);
        assertTrue(r.pictures.contains(a + ":1"));
        w.write();
        assertEquals(2, w.read().answers.size(), "the next update puts it right again");
    }

    @Test
    void oldCopiesAreThrownAwayButNotOnesWithSomethingInThem() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id();
        w.write();
        w.client(c -> c.answer(a, "Chưa ai nhận", ""));
        for (int i = 0; i < 24; i++) {
            w.write();
        }
        try (java.util.stream.Stream<Path> s = Files.list(w.folder.resolve("ban-luu"))) {
            assertEquals(24, s.filter(p -> p.toString().endsWith(".xlsx")).count(), "an answer is waiting in each");
        }
        w.take(a);
        w.write();
        try (java.util.stream.Stream<Path> s = Files.list(w.folder.resolve("ban-luu"))) {
            assertEquals(20, s.filter(p -> p.toString().endsWith(".xlsx")).count());
        }
    }

    @Test
    void whatIsNewIsMarkedUntilTheClientHasSeenIt() throws Exception {
        World w = world();
        String a = w.ask("Câu một", 0).id();
        assertEquals(Quest.Flag.NEW, w.write().plan().content().asks().get(0).flag());
        assertEquals(Quest.Flag.NEW, w.write().plan().content().asks().get(0).flag(), "he has not looked yet");
        w.client(c -> c.answer(a, "", "x"));
        assertEquals(Quest.Flag.NONE, w.write().plan().content().asks().get(0).flag());
        w.items.put(a, w.items.get(a).edit().question("Câu một, sửa").done());
        assertEquals(Quest.Flag.CHANGED, w.write().plan().content().asks().get(0).flag());
        assertEquals(Quest.Flag.CHANGED, w.write().plan().content().asks().get(0).flag());
    }

    /** Thousands of steps in any order. What the client has written and JCrawl has read once is known for ever. */
    @Test
    void anyOrderOfStepsKeepsEveryWord() throws Exception {
        int rounds = Integer.getInteger("rounds", 60), steps = 0;
        for (int seed = 0; seed < rounds; seed++) {
            Random r = new Random(seed);
            World w = new World(dir.resolve("r" + seed), new SharedFile.Disk());
            Map<String, String> cell = new LinkedHashMap<>();                                   // what stands in the yellow cell as the client sees it
            Map<String, Set<String>> said = new LinkedHashMap<>();
            for (int i = 0; i < 2 + r.nextInt(3); i++) {
                w.ask("Câu số " + i, r.nextInt(3));
            }
            w.write();
            w.read().answers.forEach((id, x) -> cell.put(id, x.text()));
            Map<String, String> aside = new LinkedHashMap<>();
            List<Path> mails = new ArrayList<>();
            List<String> log = new ArrayList<>();
            for (int k = 0; k < 22; k++, steps++) {
                String id = List.copyOf(w.items.keySet()).get(r.nextInt(w.items.size()));
                int what = r.nextInt(13);
                log.add(what + " " + id);
                switch (what) {
                    case 0, 1, 2 -> {
                        if (cell.containsKey(id)) {
                            String t = r.nextInt(5) == 0 ? "" : "Chữ " + seed + "." + k + (r.nextInt(4) == 0 ? "?" : "") + (r.nextInt(6) == 0 ? "\n" + "dài ".repeat(90) : "");
                            w.client(c -> {
                                c.answer(id, t.isEmpty() ? null : t, "K" + r.nextInt(3));
                                if (r.nextInt(3) == 0) {
                                    c.sharedWords();
                                }
                            });
                            cell.put(id, t);
                        }
                    }
                    case 3 -> w.ask("Câu thêm " + k, r.nextInt(2));
                    case 4 -> {
                        w.layout = ClientBook.Layout.values()[r.nextInt(3)];
                        w.write();
                    }
                    case 5, 6 -> w.write();
                    case 7 -> {
                        Shared.Talk t = w.shared.state().talks.get(id);
                        if (t != null && !t.answer.isBlank()) {
                            w.take(id);
                        }
                    }
                    case 8 -> {
                        Shared.Talk t = w.shared.state().talks.get(id);
                        if (t != null && !t.answer.isBlank()) {
                            w.items.put(id, w.items.get(id).edit().say(new QaItem.Msg("K", k, t.answer, true)).status(QaItem.Status.SENT).done());
                            w.shared.change(s -> s.moved(id));
                        }
                    }
                    case 9 -> w.items.put(id, w.items.get(id).withStatus(r.nextBoolean() ? QaItem.Status.CLOSED : QaItem.Status.SENT));
                    case 10 -> mails.add(Files.copy(w.file, dir.resolve("m" + seed + "_" + k + ".xlsx")));
                    case 11 -> {
                        if (!mails.isEmpty()) {
                            Path m = mails.get(r.nextInt(mails.size()));
                            String t = "Mail " + seed + "." + k;
                            ClientHand h = new ClientHand(m);
                            if (h.has(id)) {
                                World.client(m, c -> c.answer(id, t, "M"));
                                w.shared.copy(m);
                                said.computeIfAbsent(id, x -> new HashSet<>()).add(t);
                            }
                        }
                    }
                    default -> {
                        if (cell.containsKey(id) && r.nextBoolean()) {
                            String t = "Ngoài ô " + seed + "." + k;
                            w.client(c -> c.outside(id, t));
                            aside.put(id, t);
                        }
                    }
                }
                if (r.nextInt(3) > 0 || what >= 4 && what <= 6) {
                    w.shared.look(r.nextBoolean());
                    aside.values().forEach(t -> said.computeIfAbsent("", x -> new HashSet<>()).add(t));
                    aside.clear();
                    cell.forEach((q, t) -> {
                        if (!t.isEmpty()) {
                            said.computeIfAbsent(q, x -> new HashSet<>()).add(t);
                        }
                    });
                }
                if (r.nextInt(6) == 0) {
                    w.shared = SharedFile.of(w.folder, new SharedFile.Disk());
                }
                if (what >= 4 && what <= 6) {
                    ClientRead now = w.read();
                    Set<String> open = w.open();
                    assertEquals(open, now.answers.keySet(), seed + " " + log);
                    for (String q : open) {
                        String is = now.answers.get(q).text(), was = cell.getOrDefault(q, "");
                        Shared.Talk t = w.shared.state().talks.get(q);
                        boolean stays = !was.isEmpty() && !ClientRead.same(t.moved, was) && !is.equals(was);
                        assertFalse(stays && !t.was.contains(was) && t.others.stream().noneMatch(x -> x.text().equals(was)), seed + " " + q + ": " + was + " became " + is + " " + log);
                    }
                    cell.clear();
                    now.answers.forEach((q, x) -> cell.put(q, x.text()));
                }
                Shared s = w.shared.state();
                String all = s.toJson();
                for (Map.Entry<String, Set<String>> e : said.entrySet()) {
                    for (String t : e.getValue()) {
                        String j = themythofcrawl.core.Json.write(t);
                        assertTrue(all.contains(j), seed + " step " + k + ": lost \"" + t + "\" of " + e.getKey() + " " + log);
                    }
                }
            }
        }
        assertTrue(steps >= rounds * 22);
    }
}
