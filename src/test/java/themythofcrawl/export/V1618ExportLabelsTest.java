package themythofcrawl.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import themythofcrawl.model.BugMark;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.SheetDef;

/** V_16.18: a file is in one language, and both languages know every word. */
class V1618ExportLabelsTest {
    @Test
    void bothLanguagesHaveEveryWord() {
        assertEquals(List.of(), Labels.missing());
        for (String k : Labels.VI.keys()) {
            assertFalse(Labels.VI.t(k).isBlank(), k);
            assertFalse(Labels.EN.t(k).isBlank(), k);
            assertEquals(holes(Labels.VI.t(k)), holes(Labels.EN.t(k)), k);
        }
    }

    private static TreeSet<String> holes(String s) {
        TreeSet<String> h = new TreeSet<>();
        Matcher m = Pattern.compile("\\{\\d}").matcher(s);
        while (m.find()) {
            h.add(m.group());
        }
        return h;
    }

    @Test
    void englishIsWithoutVietnameseLetters() {
        for (String k : Labels.EN.keys()) {
            assertTrue(Labels.EN.t(k).chars().allMatch(c -> c < 128 || c == '·'), k + ": " + Labels.EN.t(k));
        }
    }

    @Test
    void theWordsAreThoseOfTheScreen() {
        for (String id : Columns.ALL) {
            assertEquals(Columns.defaultHeader(id), Labels.VI.t("col." + id));
        }
        for (SheetDef.Type t : SheetDef.Type.values()) {
            assertEquals(t.label, Labels.VI.t("sheet." + t.name()));
            for (String id : Columns.of(t)) {
                assertTrue(Labels.VI.keys().contains("col." + id), id);
            }
        }
        for (ProjectData.Source s : ProjectData.Source.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (ProjectConfig.BaselineMode s : ProjectConfig.BaselineMode.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (QaItem.Kind s : QaItem.Kind.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (QaItem.Status s : QaItem.Status.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (QaItem.Severity s : QaItem.Severity.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (QaItem.AskTo s : QaItem.AskTo.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (QaItem.QaImage.Role s : QaItem.QaImage.Role.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (BugMark.Type s : BugMark.Type.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (BugMark.Severity s : BugMark.Severity.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
        for (BugMark.Status s : BugMark.Status.values()) {
            assertEquals(s.label, Labels.VI.of(s));
        }
    }

    @Test
    void aBugKeptByTheTeamIsSaidInTheLanguageOfTheFile() {
        assertEquals("Information disclosure · High · Suspected (role B)", Labels.EN.bug("Lộ thông tin · Cao · Nghi ngờ (role B)"));
        assertEquals("Lộ thông tin · Cao · Nghi ngờ", Labels.VI.bug("Lộ thông tin · Cao · Nghi ngờ"));
        assertEquals("chữ lạ · High", Labels.EN.bug("chữ lạ · Cao"));
    }

    @Test
    void aHeadingIsKnownInBothLanguages() {
        assertTrue(Labels.says("col.KEY", " key ") && Labels.says("col.KEY", "MÃ") && Labels.says("col.Q_ANSWER", "khach hang  tra loi") && Labels.says("col.Q_ANSWER", "Client Answer"));
        assertFalse(Labels.says("col.KEY", "keys"));
    }
}
