package themythofcrawl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import themythofcrawl.app.Engine;
import themythofcrawl.app.MemoryStorage;
import themythofcrawl.app.SaveHold;
import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;
import themythofcrawl.store.FileStorage;

/** V_16.13 (P2): nothing on disk is lost by a broken, missing or half-copied file, or by a second JCrawl. */
class V1613StateSafetyTest {
    static final byte[] OK = V1613KeepOkTest.resp(200, "{\"moi\":true}");

    static Engine open(Path dir) {
        return V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), dir);
    }

    static ApiGroup get(Engine e, String path) {
        return V1613KeepOkTest.capture(e, "GET", path, V1613KeepOkTest.resp(200, "{\"p\":\"" + path + "\"}"));
    }

    /** Every file of the folder with its content, to prove that nothing was touched. */
    static Map<String, String> snapshot(Path dir) throws IOException {
        Map<String, String> m = new HashMap<>();
        try (Stream<Path> w = Files.walk(dir)) {
            for (Path p : w.filter(Files::isRegularFile).toList()) {
                m.put(dir.relativize(p).toString(), new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1));
            }
        }
        m.remove(".dang-mo");
        return m;
    }

    /** A workspace with a coloured branch and 3 APIs on 2 branches, saved several times. */
    static void make(Path dir) {
        Engine e = open(dir);
        e.setDestination("Toppage > A");
        get(e, "/api/a/1");
        e.flush();
        get(e, "/api/b");
        e.setBranchColor("Toppage > A", "#1D4ED8");
        e.flush();
        e.setDestination("Toppage > B");
        get(e, "/api/c");
        e.flush();
        e.close();
    }

    static List<String> tree(Engine e) {
        return e.groups().stream().map(g -> g.gid() + " " + g.method() + " " + g.path() + " @" + g.branch() + " "
                + (Blob.bytesOf(g.origRequest()) == null ? "MAT REQUEST" : "") + (Blob.bytesOf(g.origResponse()) == null ? "MAT RESPONSE" : ""))
                .sorted().toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"cut", "empty", "zeros", "missing", "text", "other-object"})
    void aBrokenStateFileFallsBackToTheCopyAndIsKept(String how, @TempDir Path dir) throws Exception {
        make(dir);
        Engine e = open(dir);
        List<String> before = tree(e);
        e.close();
        Path state = dir.resolve("state.json");
        byte[] good = Files.readAllBytes(state);
        byte[] broken = switch (how) {
            case "cut" -> java.util.Arrays.copyOf(good, good.length / 2);
            case "empty" -> new byte[0];
            case "zeros" -> new byte[good.length];
            case "text" -> "conflict".getBytes();
            case "other-object" -> "{\"a\":1}".getBytes();
            default -> null;
        };
        if (broken == null) {
            Files.delete(state);
        } else {
            Files.write(state, broken);
        }
        e = open(dir);
        assertNull(e.saveHold(), "a good copy was there: goes on working");
        assertEquals(before, tree(e));
        assertEquals("#1d4ed8", e.explicitBranchColor("Toppage > A"), "the colour is in state.json only");
        assertTrue(e.openNotes().stream().anyMatch(n -> n.contains("bản dự phòng")), e.openNotes().toString());
        ApiGroup g = get(e, "/api/d");
        assertEquals(4, g.gid(), "no number is used twice");
        e.close();
        if (broken != null) {
            try (Stream<Path> l = Files.list(dir)) {
                Path kept = l.filter(p -> p.getFileName().toString().startsWith("state.hong-")).findFirst().orElseThrow();
                assertArrayEquals(broken, Files.readAllBytes(kept), "the broken file is kept beside it");
            }
        }
        e = open(dir);
        assertTrue(e.openNotes().isEmpty(), e.openNotes().toString());
        assertEquals(before.size() + 1, tree(e).size());
        e.close();
    }

    static void breakAll(Path dir) throws IOException {
        for (String f : List.of("state.json", "state.1.json", "state.2.json", "state.3.json")) {
            Files.writeString(dir.resolve(f), "{\"branches\":[");
        }
    }

    @Test
    void whenNoCopyReadsNothingIsWrittenUntilTheUserDecides(@TempDir Path dir) throws Exception {
        make(dir);
        breakAll(dir);
        Map<String, String> disk = snapshot(dir);
        Engine e = open(dir);
        assertEquals(SaveHold.Kind.UNREADABLE, e.saveHold().kind());
        assertEquals(3, tree(e).size(), "the APIs are shown, each on its branch");
        assertEquals(List.of("Toppage > A", "Toppage > A", "Toppage > B"), e.groups().stream().map(ApiGroup::branch).sorted().toList());
        assertNotNull(e.branchByName("Toppage > B"));
        ApiGroup g = get(e, "/api/moi");
        assertArrayEquals(V1613KeepOkTest.resp(200, "{\"p\":\"/api/moi\"}"), Blob.bytesOf(g.origResponse()), "kept in memory");
        assertFalse(e.flush());
        assertTrue(e.unsaved());
        assertEquals(disk, snapshot(dir), "not one byte on disk changed");

        assertTrue(e.resumeSaving(), "Dùng cây dựng lại");
        assertNull(e.saveHold());
        assertFalse(e.unsaved());
        e.close();
        e = open(dir);
        assertNull(e.saveHold());
        assertEquals(4, tree(e).size());
        assertTrue(tree(e).stream().noneMatch(l -> l.contains("MAT")), tree(e).toString());
        assertEquals(0, count(e, "/api/a/1"), "already captured APIs are still known as captured");
        e.close();
    }

    /** New APIs made by meeting this path again. */
    static int count(Engine e, String path) {
        int before = e.groups().size();
        e.process(new Engine.Message(V1613KeepOkTest.SVC, V1613KeepOkTest.req("GET", path), OK, "https://api.example.test" + path),
                "Proxy", true, e.branchByName("Toppage > A").id());
        return e.groups().size() - before;
    }

    @Test
    void closingWithoutDecidingLeavesTheDiskAsItWas(@TempDir Path dir) throws Exception {
        make(dir);
        breakAll(dir);
        Map<String, String> disk = snapshot(dir);
        Engine e = open(dir);
        e.close();
        assertEquals(disk, snapshot(dir));
    }

    @Test
    void theOlderCopiesAreSpreadOverTime(@TempDir Path dir) throws Exception {
        Engine e = open(dir);
        for (int i = 0; i < 6; i++) {
            get(e, "/api/kho" + (char) ('a' + i));
            e.flush();
        }
        long day = System.currentTimeMillis() - 25 * 3_600_000L;
        long hour = System.currentTimeMillis() - 3_600_000L;
        String two = Files.readString(dir.resolve("state.2.json"));
        Files.setLastModifiedTime(dir.resolve("state.2.json"), FileTime.fromMillis(hour));
        Files.setLastModifiedTime(dir.resolve("state.3.json"), FileTime.fromMillis(day));
        String one = Files.readString(dir.resolve("state.1.json"));
        String now = Files.readString(dir.resolve("state.json"));
        get(e, "/api/khoz");
        e.flush();
        assertEquals(now, Files.readString(dir.resolve("state.1.json")), "the save before");
        assertEquals(one, Files.readString(dir.resolve("state.2.json")), "older than 10 minutes: replaced");
        assertEquals(two, Files.readString(dir.resolve("state.3.json")), "older than a day: replaced");
        get(e, "/api/khoy");
        e.flush();
        assertEquals(one, Files.readString(dir.resolve("state.2.json")), "young enough: stays");
        assertEquals(two, Files.readString(dir.resolve("state.3.json")));
        e.close();
    }

    @Test
    void aSecondWriterIsNoticedAndNothingOfItIsOverwritten(@TempDir Path dir) throws Exception {
        make(dir);
        Engine a = open(dir);
        Engine b = open(dir);
        get(a, "/api/tu-a");
        a.flush();
        Map<String, String> disk = snapshot(dir);
        ApiGroup mine = get(b, "/api/tu-b");
        assertEquals(SaveHold.Kind.CHANGED, b.saveHold().kind());
        assertFalse(b.flush());
        assertEquals(disk, snapshot(dir), "what A saved is untouched");
        assertFalse(b.resumeSaving(), "going on would overwrite A");
        assertNotNull(Blob.bytesOf(mine.origRequest()));
        // Giữ cả hai
        FileStorage own = new FileStorage(dir.resolveSibling(dir.getFileName() + "-rieng"), "rieng");
        b.copyTo(own);
        List<String> bTree = tree(b);
        a.close();
        b.close();
        assertTrue(tree(open(dir)).stream().anyMatch(l -> l.contains("/api/tu-a")));
        Engine c = open(own.dir());
        assertNull(c.saveHold());
        assertEquals(bTree, tree(c));
        assertTrue(bTree.stream().anyMatch(l -> l.contains("/api/tu-b")));
        c.close();
    }

    @Test
    void theSameContentWrittenAgainIsNotAChange(@TempDir Path dir) throws Exception {
        make(dir);
        Engine e = open(dir);
        byte[] same = Files.readAllBytes(dir.resolve("state.json"));
        Files.write(dir.resolve("state.json"), same);
        Files.setLastModifiedTime(dir.resolve("state.json"), FileTime.fromMillis(System.currentTimeMillis() + 5000));
        get(e, "/api/x");
        assertTrue(e.flush());
        assertNull(e.saveHold());
        e.close();
    }

    @Test
    void theFolderDisappearing(@TempDir Path root) throws Exception {
        Path dir = root.resolve("ws");
        make(dir);
        Engine e = open(dir);
        Path away = root.resolve("moved");
        Files.move(dir, away);
        ApiGroup g = get(e, "/api/x");
        assertEquals(SaveHold.Kind.GONE, e.saveHold().kind());
        assertFalse(e.flush());
        assertFalse(Files.exists(dir), "no half workspace is made at the old place");
        assertFalse(e.resumeSaving());
        Files.move(away, dir);
        assertTrue(e.resumeSaving(), "the drive is back");
        assertArrayEquals(Blob.bytesOf(g.origRequest()), Files.readAllBytes(dir.resolve("apis/" + g.gid() + "/orig.req")));
        e.close();
        e = open(dir);
        assertEquals(4, tree(e).size());
        e.close();
    }

    @Test
    void anotherBurpHoldsTheWorkspace(@TempDir Path dir) throws Exception {
        make(dir);
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process other = new ProcessBuilder(java, "-Xmx64m", "-cp", System.getProperty("java.class.path"), Holder.class.getName(), dir.toString())
                .redirectErrorStream(true).start();
        try (var in = new java.io.BufferedReader(new java.io.InputStreamReader(other.getInputStream()))) {
            String line;
            do {
                line = in.readLine();
            } while (line != null && !line.equals("HELD"));
            assertEquals("HELD", line);
            Map<String, String> disk = snapshot(dir);
            Engine e = open(dir);
            assertEquals(SaveHold.Kind.LOCKED, e.saveHold().kind());
            assertEquals(3, tree(e).size());
            get(e, "/api/x");
            assertFalse(e.flush());
            assertFalse(e.resumeSaving());
            assertEquals(disk, snapshot(dir));
            other.getOutputStream().close();
            assertTrue(other.waitFor(20, TimeUnit.SECONDS));
            assertTrue(e.resumeSaving(), "the other window is closed and changed nothing");
            e.close();
            e = open(dir);
            assertEquals(4, tree(e).size());
            e.close();
        } finally {
            other.destroyForcibly();
        }
    }

    /** Another Burp: takes the workspace until its input ends. */
    public static final class Holder {
        public static void main(String[] a) throws Exception {
            FileStorage st = new FileStorage(Path.of(a[0]), "ws");
            System.out.println(st.attach() == null ? "HELD" : "REFUSED");
            while (System.in.read() >= 0) {
                // wait
            }
            st.close();
        }
    }

    @Test
    void aFailedSaveIsTriedAgainWithEverythingInIt() throws Exception {
        class Flaky extends java.util.concurrent.atomic.AtomicInteger {
        }
        Flaky fail = new Flaky();
        MemoryStorage real = new MemoryStorage();
        themythofcrawl.app.Storage st = (themythofcrawl.app.Storage) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {themythofcrawl.app.Storage.class}, (p, m, args) -> {
                    if (fail.get() > 0 && (m.getName().equals("saveGroups") || m.getName().equals("saveState"))) {
                        fail.decrementAndGet();
                        throw new java.io.UncheckedIOException(new IOException("No space left on device"));
                    }
                    return m.isDefault() ? java.lang.reflect.InvocationHandler.invokeDefault(p, m, args) : m.invoke(real, args);
                });
        Engine e = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        e.open(st);
        get(e, "/api/a");
        ApiGroup b = get(e, "/api/b");
        e.flush();
        fail.set(2);
        get(e, "/api/c");
        e.remove(List.of(b), "");
        for (int i = 0; i < 2; i++) {
            try {
                e.flush();
                org.junit.jupiter.api.Assertions.fail("must report the failure");
            } catch (java.io.UncheckedIOException x) {
                // tried again below
            }
        }
        assertTrue(e.flush());
        List<String> want = tree(e);
        e.close();
        Engine again = V1613KeepOkTest.engine(new V1613KeepOkTest.Site(), null);
        again.open(real);
        assertEquals(want, tree(again));
        assertEquals(2, want.size());
        again.close();
    }

    @Test
    void anApiDocumentThatIsBrokenUsesItsOlderCopyAndOneWithoutIsReportedNotDeleted(@TempDir Path dir) throws Exception {
        make(dir);
        Engine e = open(dir);
        for (ApiGroup g : e.groups()) {
            e.setApiTag(List.of(g), "X", true);
        }
        e.close();
        Files.write(dir.resolve("apis/1/meta.json"), new byte[0]);
        Files.write(dir.resolve("apis/3/meta.json"), new byte[40]);
        Files.write(dir.resolve("apis/3/meta.cu.json"), new byte[40]);
        e = open(dir);
        assertEquals(List.of(1, 2), e.groups().stream().map(ApiGroup::gid).sorted().toList());
        assertTrue(e.openNotes().stream().anyMatch(n -> n.contains("đã dùng bản lưu trước")), e.openNotes().toString());
        assertTrue(e.openNotes().stream().anyMatch(n -> n.contains("Không đọc được 1 API: 3")), e.openNotes().toString());
        assertEquals(4, get(e, "/api/z").gid(), "number 3 is not given to another API");
        e.close();
        assertTrue(Files.size(dir.resolve("apis/3/orig.req")) > 0);
    }

    @Test
    void aFolderCopiedOnlyInPartIsReported(@TempDir Path dir) throws Exception {
        make(dir);
        Map<String, Object> list = Json.parseObject(Files.readString(dir.resolve("ban-ke.json")));
        assertEquals(3, Json.obj(list, "apis").size());
        Files.delete(dir.resolve("apis/2/orig.resp"));
        try (Stream<Path> w = Files.walk(dir.resolve("apis/3"))) {
            for (Path p : w.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
        Engine e = open(dir);
        long end = System.currentTimeMillis() + 5000;
        while (e.openNotes().size() < 2 && System.currentTimeMillis() < end) {
            Thread.sleep(10);
        }
        String notes = e.openNotes().toString();
        assertTrue(notes.contains("thư mục của 1 API: 3"), notes);
        assertTrue(notes.contains("ở 1 API: 2"), notes);
        e.close();
    }

    /** Making the next account's workspace reads the whole state; places changed just before must still be saved. */
    @Test
    void readingTheStateForAnotherWorkspaceDoesNotSkipTheNextSave(@TempDir Path dir) throws Exception {
        make(dir);
        Engine e = open(dir);
        String key = e.groups().get(0).bookKey();
        e.book().setPlace(key, "Toppage > Moi");
        e.templateStateJson();
        e.close();
        e = open(dir);
        assertEquals("Toppage > Moi", e.book().get(key).place);
        e.close();
    }

    @Test
    void anApiCapturedRightAfterXoaToanBoKeepsItsFiles(@TempDir Path dir) throws Exception {
        Engine e = open(dir);
        get(e, "/api/cu/1");
        e.flush();
        e.clearAll();
        ApiGroup g = V1613KeepOkTest.capture(e, "GET", "/api/moi/1", OK);
        assertEquals(1, g.gid(), "numbers start again");
        e.close();
        e = open(dir);
        g = e.group(1);
        assertNotNull(Blob.bytesOf(g.origRequest()), "its request is still on disk");
        assertArrayEquals(OK, Blob.bytesOf(g.origResponse()));
        e.close();
    }

    /** The answer of a send that ends after its API was deleted / another workspace was opened goes nowhere. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anAnswerThatComesTooLateIsNotWrittenUnderAnotherApi(boolean switchWorkspace, @TempDir Path root) throws Exception {
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        V1613KeepOkTest.Site site = new V1613KeepOkTest.Site();
        site.answer = r -> {
            sending.countDown();
            try {
                go.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            return V1613KeepOkTest.resp(500, "{\"cu\":1}");
        };
        Path dir = root.resolve("a");
        Engine e = V1613KeepOkTest.engine(site, dir);
        ApiGroup old = get(e, "/api/cu/1");
        e.flush();
        e.forceRawReplay(old, List.of(old.origResult(), old.results().get(0)));
        assertTrue(sending.await(10, TimeUnit.SECONDS));
        if (switchWorkspace) {
            e.open(new FileStorage(root.resolve("b"), "b"));
        } else {
            e.clearAll();
        }
        ApiGroup g = V1613KeepOkTest.capture(e, "GET", "/api/moi/1", OK);
        assertEquals(old.gid(), g.gid());
        go.countDown();
        V1613KeepOkTest.waitSends(e);
        Thread.sleep(50);
        e.flush();
        Path now = switchWorkspace ? root.resolve("b") : dir;
        e.close();
        List<String> files = new ArrayList<>();
        try (Stream<Path> l = Files.list(now.resolve("apis/1"))) {
            l.forEach(p -> files.add(p.getFileName().toString()));
        }
        assertFalse(files.stream().anyMatch(f -> f.contains("sent") || f.startsWith("r1.")), files.toString());
        e = open(now);
        assertEquals(List.of("/api/moi/1"), e.groups().stream().map(ApiGroup::path).toList());
        assertArrayEquals(OK, Blob.bytesOf(e.group(1).origResponse()));
        e.close();
    }

    /** JCrawl killed at any moment (power cut, Burp crash): what was saved before is still there, whole. */
    @Test
    void killedWhileSaving(@TempDir Path root) throws Exception {
        killed(root, Integer.getInteger("jcrawl.kills", 4));
    }

    static void killed(Path root, int rounds) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        java.util.Random rnd = new java.util.Random(16_13);
        Path dir = root.resolve("ws");
        int saved = 0;
        for (int round = 0; round < rounds; round++) {
            Process p = new ProcessBuilder(java, "-Xmx128m", "-XX:TieredStopAtLevel=1", "-cp", System.getProperty("java.class.path"),
                    Writer.class.getName(), dir.toString(), String.valueOf(round)).redirectErrorStream(true).start();
            try (var in = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                String line;
                long end = Long.MAX_VALUE;
                while ((line = in.readLine()) != null) {
                    if (line.startsWith("SAVED ")) {
                        saved = Integer.parseInt(line.substring(6));
                        end = end == Long.MAX_VALUE ? System.nanoTime() + rnd.nextInt(400_000_000) : end;
                    }
                    if (System.nanoTime() > end) {
                        p.destroyForcibly();
                        end = Long.MAX_VALUE - 1;
                    }
                }
            } catch (IOException e) {
                // its output ended with it
            } finally {
                p.destroyForcibly().waitFor();
            }
            assertTrue(saved > 0, "round " + round);
            Engine e = open(dir);
            assertNull(e.saveHold(), "round " + round);
            assertTrue(e.openNotes().isEmpty(), "round " + round + ": " + e.openNotes());
            List<String> all = tree(e);
            assertTrue(all.size() >= saved, "round " + round + ": saved " + saved + ", found " + all.size());
            assertTrue(all.stream().noneMatch(l -> l.contains("MAT")), "round " + round + ": " + all);
            for (ApiGroup g : e.groups()) {
                assertTrue(new String(Blob.bytesOf(g.origRequest())).contains(" " + g.path() + " "), g.path());
                assertTrue(new String(Blob.bytesOf(g.origResponse())).contains("\"" + g.path() + "\""), g.path());
            }
            e.close();
        }
    }

    /** Captures and saves as fast as it can until it is killed. */
    public static final class Writer {
        public static void main(String[] a) {
            Engine e = open(Path.of(a[0]));
            for (int i = 0; i < 100_000; i++) {
                get(e, "/api/v" + a[1] + "/k" + i);
                e.flush();
                System.out.println("SAVED " + e.groups().size());
            }
        }
    }
}
