package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.app.Engine;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Service;

/** V_16.15 (J) "Thay cho API đang lỗi...": the API of the request stands first and is picked; any other one is only offered. */
class V1615ReplaceDialogTest {
    private static final Service SHOP = new Service("shop.test", 443, true);

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static LoggerExportDialog.Row row(String method, String path, int status) {
        return new LoggerExportDialog.Row(SHOP, b(method + " " + path + " HTTP/1.1\r\nHost: shop.test\r\n\r\n"), b("HTTP/1.1 " + status + " X\r\n\r\n{}"), 1, 2, "PROXY", "");
    }

    private static ApiGroup add(Engine e, String method, String path, int status) {
        LoggerExportDialog.Row r = row(method, path, status);
        return e.process(new Engine.Message(SHOP, r.request(), r.response(), "https://shop.test" + path), "Proxy", true, e.activeBranch().id());
    }

    @Test
    void theRightApiIsOfferedFirst(@TempDir Path dir) throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless(), "cần màn hình");
        V1615MenuTest.withUi(dir, (ui, e) -> {
            ApiGroup mine = add(e, "GET", "/api/bill/7", 400);
            ApiGroup near = add(e, "GET", "/api/bills/7", 404);
            ApiGroup far = add(e, "POST", "/api/pay", 500);

            ReplaceDialog d = new ReplaceDialog(ui, ReplaceDialog.read(ui, List.of(row("GET", "/api/bill/7", 200))));
            assertEquals(List.of(mine, near, far), d.model.rows);
            assertSame(mine, d.selected());
            assertTrue(d.use.isEnabled());
            assertTrue(d.target.getItemCount() > 1, "the crawl account or a role");

            d.search.setText("pay");
            assertEquals(List.of(far), d.model.rows);
            assertFalse(d.same(far));
            assertEquals(1, d.target.getItemCount(), "another API: only the whole of it");
            d.search.setText("khong co gi");
            assertNull(d.selected());
            assertFalse(d.use.isEnabled());
            d.search.setText("");
            d.which.setSelectedIndex(1, true);
            assertTrue(d.model.rows.size() > 3);
            assertSame(mine, d.model.rows.get(0));

            ReplaceDialog other = new ReplaceDialog(ui, ReplaceDialog.read(ui, List.of(row("GET", "/api/none/of/them", 200))));
            assertNull(other.selected(), "nothing is picked for the user when it is a guess");
            assertFalse(other.use.isEnabled());
            assertNull(ReplaceDialog.read(ui, List.of()));
        });
    }
}
