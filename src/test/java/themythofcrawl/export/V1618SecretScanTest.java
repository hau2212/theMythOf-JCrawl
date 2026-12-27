package themythofcrawl.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;
import themythofcrawl.export.SecretScan.Kind;

/** V_16.18 Q5: what looks like a secret in a file for the client. All values here are made up. */
class V1618SecretScanTest {
    private static List<Kind> kinds(String s) {
        return SecretScan.of(s).stream().map(SecretScan.Hit::kind).toList();
    }

    private static final String JWT = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.c2lnbmF0dXJlLXRlc3Q";

    @Test
    void theseAreSeen() {
        String[][] all = {
                {"TOKEN", "Gọi với " + JWT + " thì được"}, {"TOKEN", "Authorization: Bearer abcdefgh12345678"}, {"TOKEN", "header bearer   Zm9vYmFyYmF6cXV4"},
                {"TOKEN", "X-Api-Key: 9f8e7d6c5b"}, {"TOKEN", "{\"access_token\":\"abc123def456\"}"}, {"TOKEN", "?api_key=abcdef123456&x=1"}, {"TOKEN", "client-secret = s3cr3tValue"},
                {"TOKEN", "AKIAIOSFODNN7EXAMPLE"}, {"TOKEN", "ghp_abcdefghijklmnopqrstuvwxyz0123456789"}, {"TOKEN", "token: 5f4dcc3b5aa765d61d8327deb882cf99"},
                {"TOKEN", "mã 5f4dcc3b5aa765d61d8327deb882cf99 dùng lại được"}, {"TOKEN", "aGVsbG8gd29ybGQgMTIzNDU2Nzg5MCBhYmNkZWY5ODc2NTQzMjE="},
                {"COOKIE", "Cookie: a=1; b=2"}, {"COOKIE", "JSESSIONID=0A1B2C3D4E5F"}, {"COOKIE", "Set-Cookie: sid=xyz; Path=/"},
                {"PASSWORD", "password: Abc@123"}, {"PASSWORD", "Mật khẩu: 123456a"}, {"PASSWORD", "\"pwd\":\"qwerty\""}, {"PASSWORD", "mk=Test1234"},
                {"EMAIL", "gửi cho nguyen.van-a+1@mail.example.com nhé"}, {"INNER", "http://10.0.12.7:8080/api"}, {"INNER", "192.168.1.20"}, {"INNER", "172.31.255.1"},
                {"INNER", "http://db01.corp.internal/x"}, {"INNER", "localhost:3000"}, {"INNER", "127.0.0.1"},
                {"KEY", "-----BEGIN RSA PRIVATE KEY-----\nMIIabc\n-----END RSA PRIVATE KEY-----"}};
        for (String[] a : all) {
            assertEquals(List.of(Kind.valueOf(a[0])), kinds(a[1]), a[1]);
        }
    }

    @Test
    void theseAreNothing() {
        for (String s : List.of("", "Đặt hàng khi giỏ trống trả về lỗi 500", "/api/v1/orders/{id}/items/{itemId}", "GET /api/users/550e8400-e29b-41d4-a716-446655440000",
                "/api/sets/4e2444a15a37134ed29844ce/items/550e8400e29b41d4a716446655440000", "https://api.example.com/v2/88ade83ecda18b4b6855afa9/x", "report-2024-01-15-final-version-2-of-3",
                "172.15.0.1", "172.32.0.1", "8.8.8.8", "1.2.3.4", "110.0.0.12", "10.0.0", "phiên bản 10.2.3.4567", "token hết hạn thì sao?",
                "Mật khẩu có cần đổi không?", "password: [đã che]", "Authorization: Bearer ***", "token: null", "/api/very-long-name-of-a-resource/with-many-parts/and-another-one",
                "SCREAMING_SNAKE_CASE_NAME_THAT_IS_LONG_ENOUGH", "abcdefghijklmnopqrstuvwxyzabcdefghijkl", "12345678901234567890123456789012345", "Done (A) · Q&A", "a@b", "user@",
                "sắp xếp theo id=5", "sessionTimeout", "Nhập mã OTP: 6 số", "=1+1 có phải công thức không?")) {
            assertEquals(List.of(), kinds(s), s);
        }
    }

    @Test
    void theSameValueIsTheSameWhereverItStandsAndIsNotSaid() {
        var a = SecretScan.of("password: Abc@123").get(0);
        var b = SecretScan.of("Đăng nhập với password=Abc@123 nhé").get(0);
        assertEquals(a.mark(), b.mark());
        assertNotEquals(a.mark(), SecretScan.of("password: Abc@124").get(0).mark());
        for (String s : List.of("password: Abc@123", "Bearer abcdefgh12345678", JWT, "JSESSIONID=0A1B2C3D4E5F")) {
            var h = SecretScan.of(s).get(0);
            String v = s.substring(h.from(), h.to());
            assertFalse(h.masked().contains(v) || h.mark().contains(v), h.masked());
        }
        assertEquals("n***@mail.example.com", SecretScan.of("nva@mail.example.com").get(0).masked());
    }

    @Test
    void severalInOneCellAreFoundOneByOneAndCanBeCovered() {
        String s = "Đăng nhập a@example.com, password: Abc@123, gọi http://10.1.2.3/x với Bearer " + JWT;
        assertEquals(List.of(Kind.EMAIL, Kind.PASSWORD, Kind.INNER, Kind.TOKEN), kinds(s));
        String c = SecretScan.covered(s, Labels.VI);
        assertEquals("Đăng nhập [đã che], password: [đã che], gọi http://[đã che]/x với Bearer [đã che]", c);
        assertEquals(List.of(), kinds(c));
        assertEquals("password: [hidden]", SecretScan.covered("password: Abc@123", Labels.EN));
        assertEquals(List.of(), kinds("password: [hidden]"));
    }

    @Test
    @Speed
    void aLongTextTakesNoTime() {
        String s = ("Câu hỏi dài với nhiều chữ, đường dẫn /api/v1/orders/{id} và số 123456. ").repeat(4000) + "a".repeat(50_000) + "eyJ".repeat(5000) + "@".repeat(3000) + "10.".repeat(3000);
        long t = System.nanoTime();
        SecretScan.of(s);
        assertTrue(System.nanoTime() - t < 3_000_000_000L, "took " + (System.nanoTime() - t) / 1_000_000 + " ms");
    }

    /** Paths of real public APIs (CC0) have no secrets in them. */
    @Test
    void realPathsAreNotTakenForSecrets() throws Exception {
        List<String> paths;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(getClass().getResourceAsStream("/nhan_dien_that.tsv.gz")), StandardCharsets.UTF_8))) {
            paths = r.lines().flatMap(l -> List.of(l.split("\t")).stream()).filter(x -> x.startsWith("/")).distinct().toList();
        }
        assertTrue(paths.size() > 1000, "paths: " + paths.size());
        List<String> wrong = paths.stream().filter(p -> !SecretScan.of(p).isEmpty()).toList();
        assertTrue(wrong.size() * 200 <= paths.size(), wrong.size() + " of " + paths.size() + ": " + wrong.stream().limit(15).collect(Collectors.joining("\n")));
    }
}
