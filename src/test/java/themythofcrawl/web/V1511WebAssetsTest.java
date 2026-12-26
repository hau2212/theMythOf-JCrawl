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
        for (String p : new String[] {"/web/index.html", "/web/app.css", "/web/app.js", "/web/pages.js", "/web/compare.js", "/web/names.js", "/web/favicon.svg", "/web/sheet.html", "/web/sheet.css", "/web/sheet.js", "/web/picture.js"}) {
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
        for (String p : new String[] {"/web/app.js", "/web/pages.js", "/web/compare.js", "/web/names.js", "/web/sheet.js", "/web/picture.js"}) {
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

    /** V_16.21 (S18): one word for one thing, on the page and in Burp. */
    @Test
    void thePageSpeaksLikeTheExtension() throws Exception {
        String js = res("/web/app.js") + res("/web/pages.js") + res("/web/compare.js") + res("/web/names.js") + res("/web/index.html");
        for (String n : new String[] {"Bảng API", "Theo nhánh", "Ma trận", "Vai trò", "Hộp việc", "Đang chờ", "Lỗi", "Danh sách API", "Nhật ký", "Cài đặt", "Gửi tới site", "Gửi riêng", "Giữ trên cây", "Hủy request", "Mở trong Burp",
            "'Mã'", "'Đường dẫn'", "'Nhánh'", "'Người làm'", "'Tình trạng'"}) {
            assertTrue(js.contains(n), "missing name " + n);
        }
        for (String old : new String[] {"Ghi API", "Chờ xử lý", "Chưa xếp nhánh", "Cho qua", "Để sau", "Thiếu trên server", "Test quyền", "Nghi lỗi", "'Status'", "'Path'", "qua Burp cho", "Đã ghi", "'#'"}) {
            assertFalse(js.contains(old), "old name on the web page: " + old);
        }
    }

    /** Nothing on the pages is smaller than the secondary text of the extension. */
    @Test
    void noTextIsTooSmall() throws Exception {
        for (String p : new String[] {"/web/app.css", "/web/sheet.css"}) {
            java.util.regex.Matcher m = Pattern.compile("(?:font-size:|font:(?:[a-z0-9]+ )*)([0-9.]+)px").matcher(res(p));
            while (m.find()) {
                assertTrue(Double.parseDouble(m.group(1)) >= 12, p + ": " + m.group());
            }
        }
    }
}
