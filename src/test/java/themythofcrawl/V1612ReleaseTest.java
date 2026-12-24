package themythofcrawl;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

/**
 * V_16.12 phát hành: a beta release shows as Latest (only alpha / rc are pre-releases), the old-release guard stays, the
 * README is a short guide that points to the changelog and the in-Burp checklist.
 */
class V1612ReleaseTest {

    private static String read(String p) throws Exception {
        return Files.readString(Path.of(p), StandardCharsets.UTF_8);
    }

    private static String tag() throws Exception {
        java.util.Properties p = new java.util.Properties();
        p.load(new java.io.StringReader(read("version.properties")));
        return p.getProperty("releaseTag");
    }

    @Test
    void betaIsLatestOnlyAlphaAndRcArePreReleases() throws Exception {
        String wf = read(".github/workflows/build.yml");
        assertTrue(wf.contains("IMMUTABLE GUARD"), "never overwrite an old release");
        assertTrue(wf.contains("PRERELEASE_FLAG=\"--latest\""), "default: a full release shown as Latest");
        assertTrue(wf.contains("if [ \"$CHANNEL\" = \"alpha\" ] || [ \"$CHANNEL\" = \"rc\" ]; then"));
        assertFalse(wf.contains("\"$CHANNEL\" = \"beta\""), "beta is no longer marked pre-release");
        for (String line : wf.lines().toList()) {
            String t = line.trim();
            if (t.startsWith("#") || t.startsWith("echo ")) {
                continue;   // the guard's own comments and messages name what it forbids
            }
            assertFalse(t.contains("--clobber") || t.contains("release edit") || t.contains("tag -f"), "forbidden: " + t);
        }
        assertTrue(wf.contains("docs/CHANGELOG.md"), "release notes are this version's part of the changelog");
        String v = read("VERSIONING.md");
        assertTrue(v.contains("V_16.12_beta") && v.contains("Latest"), "VERSIONING.md says beta shows as Latest from 16.12");
    }

    @Test
    void readmeIsAShortGuide() throws Exception {
        String r = read("README.md");
        long lines = r.lines().count();
        assertTrue(lines < 150, "README has " + lines + " lines; history goes to docs/CHANGELOG.md");
        assertTrue(r.startsWith("# theMythOf-JCrawl - " + tag()));
        for (String must : new String[] {"docs/CHANGELOG.md", "docs/BURP_CHECKLIST.md", "Tự kiểm tra", "Logger++ không thấy",
            "In scope items only", "releases/latest"}) {
            assertTrue(r.contains(must), "README mentions " + must);
        }
        assertFalse(r.contains("## Điểm mới"), "per-version notes live in the changelog");
        for (String img : new String[] {"v16_12_thu_thap.png", "v16_12_cai_dat.png", "v16_12_tu_kiem_tra.png"}) {
            assertTrue(Files.exists(Path.of("docs/images", img)), img);
        }
        String c = read("docs/CHANGELOG.md");
        assertTrue(c.contains("## Điểm mới " + tag()) && c.contains("## Điểm mới V_16.12_beta") && c.contains("## Điểm mới V_15.12_beta") && c.contains("## Điểm mới V_7.0_beta"),
                "every old version section moved, none lost");
        assertFalse(c.contains("](docs/"), "links are relative to docs/");
        String k = read("docs/BURP_CHECKLIST.md");
        assertTrue(k.contains("Logger++") && k.contains("Extender") && k.contains("Hủy request") && k.contains("JCrawl-"));
    }
}
