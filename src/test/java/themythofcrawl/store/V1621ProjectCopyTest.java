package themythofcrawl.store;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Prefs;

/** V_16.21: a project folder copied to another place, whole or not at all. */
class V1621ProjectCopyTest {
    private static final ProjectCopy.Steps GO = new ProjectCopy.Steps() {
        @Override
        public void at(int done, int of) {
            // not looked at
        }

        @Override
        public boolean stopped() {
            return false;
        }
    };

    @TempDir
    Path dir;
    private Workspaces ws;
    private Path project, first, root;

    @BeforeEach
    void make() throws Exception {
        ws = new Workspaces(Prefs.memory(), Prefs.memory(), dir.resolve("x.jar").toString());
        ws.setRoot(Files.createDirectories(dir.resolve("cu")));
        first = ws.create("Dự án A", "admin").dir();
        project = first.getParent();
        Files.write(project.resolve("anh.png"), new byte[] {1, 2, 3});
        Files.createDirectories(project.resolve("sao-luu/trong"));
        Files.createDirectories(first.resolve("apis/1"));
        Files.writeString(first.resolve("apis/1/orig.req"), "GET /a HTTP/1.1\r\n\r\n");
        root = Files.createDirectories(dir.resolve("moi"));
    }

    private static TreeMap<String, List<Byte>> all(Path d) throws IOException {
        TreeMap<String, List<Byte>> m = new TreeMap<>();
        try (Stream<Path> s = Files.walk(d)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                List<Byte> b = new java.util.ArrayList<>();
                if (Files.isRegularFile(p)) {
                    for (byte x : Files.readAllBytes(p)) {
                        b.add(x);
                    }
                }
                m.put(d.relativize(p).toString() + (Files.isDirectory(p) ? "/" : ""), b);
            }
        }
        return m;
    }

    private ProjectCopy copy() throws IOException {
        ProjectCopy c = new ProjectCopy(project, root);
        c.take(GO);
        c.finish();
        return c;
    }

    @Test
    void everythingIsThereAndTheOldOneIsAsItWas() throws Exception {
        TreeMap<String, List<Byte>> was = all(project);
        ProjectCopy c = copy();
        assertEquals(root.resolve(Workspaces.FOLDER).resolve("Dự án A"), c.to());
        assertEquals(was, all(c.to()));
        assertEquals(was, all(project));
        assertEquals("admin", Workspaces.info(c.to().resolve("admin")).name());
        try (Stream<Path> l = Files.list(c.to().getParent())) {
            assertEquals(1, l.count(), "nothing half done beside it");
        }
    }

    @Test
    void whyItCannotGoThere() throws Exception {
        assertNull(ProjectCopy.wrong(project, root));
        assertEquals("Chưa có thư mục này.", ProjectCopy.wrong(project, dir.resolve("khong-co")));
        assertEquals("Dự án đang nằm ở đây rồi.", ProjectCopy.wrong(project, dir.resolve("cu")));
        assertEquals("Dự án đang nằm ở đây rồi.", ProjectCopy.wrong(project, project.getParent()));
        for (Path in : List.of(project, first, project.resolve("sao-luu/trong"))) {
            assertTrue(ProjectCopy.wrong(project, in).contains("nằm trong chính dự án"), in.toString());
        }
        copy();
        assertTrue(ProjectCopy.wrong(project, root).startsWith("Ở đây đã có dự án cùng tên"));
        Path link = dir.resolve("loi-tat");
        try {
            Files.createSymbolicLink(link, project);
        } catch (IOException | UnsupportedOperationException e) {
            return;                                              // no links here
        }
        assertTrue(ProjectCopy.wrong(project, link).contains("nằm trong chính dự án"), "through a link too");
    }

    /** The folder the user points at may be the one that holds the projects already. */
    @Test
    void intoAFolderOfProjects() throws Exception {
        Path f = Files.createDirectories(root.resolve(Workspaces.FOLDER));
        assertEquals(f.resolve("Dự án A"), ProjectCopy.target(project, f));
        assertEquals(ProjectCopy.target(project, root), ProjectCopy.target(project, f));
    }

    @Test
    void whatPointsIntoTheOldFolderPointsIntoTheNewOne() throws Exception {
        Path child = ws.createChild(first, "staff", null).dir();
        Path beside = ws.copyBeside(first, "admin", "chưa lưu").dir();
        Path outside = Files.createDirectories(dir.resolve("noi-khac/goc"));
        Path stranger = ws.createIn(project, "Dự án A", "la").dir();
        Workspaces.setMeta(stranger, "parent", outside.toString());
        assertEquals(1, Workspaces.copiesOf(first).size());
        ProjectCopy c = copy();
        Path to = c.to();
        assertEquals(to.resolve("admin"), Workspaces.info(to.resolve(child.getFileName())).parent());
        assertEquals(to.resolve("admin").toString(), Workspaces.metaValue(to.resolve(beside.getFileName()), Workspaces.COPY_OF));
        assertEquals(1, Workspaces.copiesOf(to.resolve("admin")).size());
        assertEquals(outside.toString(), Workspaces.metaValue(to.resolve(stranger.getFileName()), "parent"), "a place outside is not touched");
        assertEquals(first.toString(), Workspaces.metaValue(child, "parent"), "nor is the old project");
    }

    @Test
    void theSecondTimeOnlyWhatChanged() throws Exception {
        ProjectCopy c = new ProjectCopy(project, root);
        c.take(GO);
        Path grows = root.resolve(Workspaces.FOLDER).resolve("Dự án A.dang-chep");
        assertTrue(Files.isDirectory(grows));
        assertNull(Workspaces.info(root.resolve(Workspaces.FOLDER).resolve("Dự án A")), "not to be seen before it is whole");
        Path same = grows.resolve("anh.png");
        Object key = Files.readAttributes(same, "unix:ino").get("ino");
        Files.delete(first.resolve("apis/1/orig.req"));
        Files.createDirectories(first.resolve("apis/2"));
        Files.writeString(first.resolve("apis/2/orig.req"), "GET /b HTTP/1.1\r\n\r\n");
        Files.write(project.resolve("chi-tiet.txt"), new byte[] {9});
        c.take(GO);
        c.finish();
        assertEquals(key, Files.readAttributes(c.to().resolve("anh.png"), "unix:ino").get("ino"), "not written again");
        assertFalse(Files.exists(c.to().resolve("admin/apis/1/orig.req")));
        assertEquals("GET /b HTTP/1.1\r\n\r\n", Files.readString(c.to().resolve("admin/apis/2/orig.req")));
        assertArrayEquals(new byte[] {9}, Files.readAllBytes(c.to().resolve("chi-tiet.txt")));
    }

    @Test
    void stoppedLeavesNothing() throws Exception {
        for (int i = 0; i < 50; i++) {
            Files.writeString(project.resolve("f" + i), "x");
        }
        ProjectCopy c = new ProjectCopy(project, root);
        int[] n = {0};
        assertThrows(ProjectCopy.Stopped.class, () -> c.take(new ProjectCopy.Steps() {
            @Override
            public void at(int done, int of) {
                n[0] = done;
            }

            @Override
            public boolean stopped() {
                return n[0] >= 20;
            }
        }));
        assertEquals(20, n[0]);
        c.drop();
        try (Stream<Path> l = Files.list(root.resolve(Workspaces.FOLDER))) {
            assertEquals(0, l.count());
        }
        assertNull(ProjectCopy.wrong(project, root), "it can be tried again");
        copy();
    }

    /** An earlier try that was cut off (Burp closed) is gone on with, whatever it left. */
    @Test
    void whatACutOffTryLeftIsPutRight() throws Exception {
        Path grows = Files.createDirectories(root.resolve(Workspaces.FOLDER).resolve("Dự án A.dang-chep"));
        Files.writeString(grows.resolve("anh.png"), "nua chung");
        Files.writeString(grows.resolve("la.txt"), "x");
        assertEquals(all(project), all(copy().to()));
    }

    @Test
    void theLockAndHalfWrittenFilesStay() throws Exception {
        Files.writeString(first.resolve(FileStorage.LOCK), "");
        Files.writeString(first.resolve("state.json.tmp"), "nua");
        ProjectCopy c = copy();
        assertFalse(Files.exists(c.to().resolve("admin").resolve(FileStorage.LOCK)));
        assertFalse(Files.exists(c.to().resolve("admin/state.json.tmp")));
    }

    @Test
    void openInAnotherBurpIsSeen() throws Exception {
        FileStorage two = ws.createIn(project, "Dự án A", "staff");
        assertEquals(List.of(), ProjectCopy.openElsewhere(project, first));
        assertNull(two.attach());
        assertEquals(List.of("staff"), ProjectCopy.openElsewhere(project, first));
        assertEquals(List.of(), ProjectCopy.openElsewhere(project, two.dir()), "the one that is open here does not count");
        two.close();
        assertEquals(List.of(), ProjectCopy.openElsewhere(project, first));
        try (FileChannel ch = FileChannel.open(first.resolve(FileStorage.LOCK), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            assertTrue(ch.isOpen());
            assertEquals(List.of(), ProjectCopy.openElsewhere(project, two.dir()), "a lock file that nobody holds is only a file");
        }
    }

    /** Changes at random between the two times: at the end it is what the project is. */
    @Test
    void anyChangesInBetween() throws Exception {
        for (int seed = 0; seed < Integer.getInteger("seeds", 30); seed++) {
            Random r = new Random(seed);
            Path from = Files.createDirectories(dir.resolve("p" + seed + "/Du an")), at = Files.createDirectories(dir.resolve("q" + seed));
            change(from, r, 40);
            ProjectCopy c = new ProjectCopy(from, at);
            for (int k = r.nextInt(3); k >= 0; k--) {
                c.take(GO);
                change(from, r, 15);
            }
            c.take(GO);
            c.finish();
            assertEquals(all(from), all(c.to()), "seed " + seed);
        }
    }

    private static void change(Path in, Random r, int n) throws IOException {
        for (int i = 0; i < n; i++) {
            Path p = in.resolve("d" + r.nextInt(4)).resolve("e" + r.nextInt(3)).resolve("f" + r.nextInt(6));
            if (r.nextInt(4) == 0) {
                Files.deleteIfExists(p);
            } else {
                Files.createDirectories(p.getParent());
                Files.writeString(p, "x".repeat(r.nextInt(2000)) + i + "." + r.nextLong());
            }
        }
    }
}
