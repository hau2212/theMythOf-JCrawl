package themythofcrawl.web;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V_15.11 the static web page: present, self-contained, and never builds HTML from data. */
class V1511WebAssetsTest {

    private static String res(String path) throws Exception {
        try (InputStream in = V1511WebAssetsTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing resource " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void everyServedFileExists() throws Exception {
        for (String p : WebServer.FILES.values()) {
            try (InputStream in = V1511WebAssetsTest.class.getResourceAsStream(p)) {
                assertNotNull(in, "served file missing from the jar: " + p);
            }
        }
    }

    @Test
    void nothingIsLoadedFromTheInternet() throws Exception {
        Pattern url = Pattern.compile("https?://(?!www\\.w3\\.org/2000/svg)");
        for (String p : new String[] {"/web/index.html", "/web/app.css", "/web/app.js", "/web/favicon.svg", "/web/sheet.html", "/web/sheet.css", "/web/sheet.js", "/web/picture.js"}) {
            String s = res(p).replace("xmlns=\"http://www.w3.org/2000/svg\"", "");
            assertFalse(url.matcher(s).find(), p + " must not reference an outside URL");
        }
    }

    @Test
    void noInlineScriptStyleOrHandlersInThePage() throws Exception {
        for (String p : new String[] {"/web/index.html", "/web/sheet.html"}) {
            String html = res(p);
            assertFalse(html.contains(" style="), "inline style is blocked by the CSP");
            assertFalse(Pattern.compile("<script(?![^>]*\\bsrc=)").matcher(html).find(), "inline script is blocked by the CSP");
            assertFalse(Pattern.compile("\\son[a-z]+=").matcher(html).find(), "inline event handlers are blocked by the CSP");
        }
    }

    @Test
    void scriptNeverWritesHtmlFromStrings() throws Exception {
        for (String p : new String[] {"/web/app.js", "/web/sheet.js", "/web/picture.js"}) {
            String js = res(p);
            assertFalse(js.contains(".innerHTML"), "data from the tested site must go through textContent");
            assertFalse(js.contains(".outerHTML"));
            assertFalse(js.contains("insertAdjacentHTML"));
            assertFalse(js.contains("document.write"));
            assertFalse(Pattern.compile("\\beval\\(|new Function\\(").matcher(js).find());
            assertFalse(js.contains("setAttribute('style'"), "style attributes are blocked by the CSP");
            assertTrue(js.contains("'X-WCrawl': '1'") || !js.contains("fetch("), "every POST carries the WCrawl header");
        }
    }

    @Test
    void newNamesAreUsedOnThePage() throws Exception {
        String js = res("/web/app.js") + res("/web/index.html");
        for (String n : new String[] {"Ghi API", "Chờ xử lý", "Chưa xếp nhánh", "Cho qua", "Để sau", "Hủy request", "Thiếu trên server",
            "Test quyền", "Nghi lỗi"}) {
            assertTrue(js.contains(n), "missing name " + n);
        }
        for (String old : new String[] {"Bắt request", "Hộp việc", "Gửi lên Server", "Lần bắt trùng", "API mới chờ xếp chỗ"}) {
            assertFalse(js.contains(old), "old name on the web page: " + old);
        }
    }
}
