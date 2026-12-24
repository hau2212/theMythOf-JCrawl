package themythofcrawl.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * V_16.15 (GIAO_DIEN_PLAN 2.3): how the words of the extension are written. Reads every string of the sources (not the
 * comments), so a new text that breaks a rule fails here with its file and line.
 */
class V1615WordingTest {
    record Said(Path file, int line, String text) {
        @Override
        public String toString() {
            return file.getFileName() + ":" + line + " \"" + text + "\"";
        }
    }

    private static final Pattern VIETNAMESE = Pattern.compile("[àáảãạăằắẳẵặâầấẩẫậđèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵ]", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final String L = "\\p{L}\\p{N}";
    /** Said twice on purpose. */
    private static final Set<String> TWICE = Set.of("dần", "luôn", "từ", "mãi", "đều", "lần", "ngày", "song", "hay");
    /** Upper case because that is their name. */
    private static final Set<String> NAMES = Set.of("API", "APIS", "ID", "IDS", "JSON", "JS", "HTML", "CSS", "CSV", "PDF", "PNG", "HTTP", "HTTPS", "URL", "URI", "DNS", "IP", "TCP",
            "TLS", "SSL", "PKIX", "GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "TRACE", "CONNECT", "HAR", "JWT", "SQL", "XML", "UTF", "BOM", "AES", "GCM",
            "PIN", "QA", "BAC", "IDOR", "BOLA", "BFLA", "CORS", "CSRF", "XSS", "SSRF", "GZIP", "ZIP", "TTL", "EDT", "OK", "PC", "USB", "KB", "MB", "GB", "TB", "MS", "UI", "UX", "UTC", "VPN",
            "VN", "EN", "AI", "SSO", "OTP", "UUID", "GUID", "MD", "TXT", "JAR", "CWE", "OWASP", "CVE", "CVSS", "WAF", "SPA", "CLI", "NTFS", "RBAC", "NFC", "ACL", "MIME", "PEM", "RCE", "LFI",
            "RAM", "CPU", "NTP", "SMB", "LAN", "XLSX", "TSV", "WS", "SID", "PHPSESSID", "JSESSIONID", "STT", "BE", "BH", "TMOC", "FAQ", "HMAC", "SHA", "RS", "HS", "PII", "FTP", "SOAP", "SSE", "PIC", "CRUD", "KPI", "SOC",
            "EDR", "IBM", "JSONL", "ADM", "MGR", "STF", "USR", "GST", "CUS", "BTN", "LNK", "PAY", "RRGGBB", "GIF", "JPG", "HH", "OOS", "TK",
            // columns, words of a file and tags, written exactly so
            "METHOD", "PROTOCOL", "PATH", "POSITION", "CONTAINS", "REMOVE", "AUTH", "PAYMENT", "NOISE", "INIT", "POLLING", "ACTION", "CORE",
            "TAB", "SEND", "CAPTURE", "CONFIG", "ENGINE", "ERROR");

    static List<Said> strings(Path root) throws IOException {
        List<Said> out = new ArrayList<>();
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : s.filter(f -> f.toString().endsWith(".java")).sorted().toList()) {
                read(p, Files.readString(p, StandardCharsets.UTF_8), out);
            }
        }
        return out;
    }

    /** The strings of one source file; escapes are resolved as far as the rules need them. */
    static void read(Path file, String s, List<Said> out) {
        int line = 1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') {
                line++;
            } else if (c == '/' && s.startsWith("//", i)) {
                i = Math.max(i, s.indexOf('\n', i) - 1);
            } else if (c == '/' && s.startsWith("/*", i)) {
                int e = s.indexOf("*/", i + 2);
                line += (int) s.substring(i, e).chars().filter(x -> x == '\n').count();
                i = e + 1;
            } else if (c == '\'') {
                i = s.indexOf('\'', i + (s.charAt(i + 1) == '\\' ? 3 : 2));
            } else if (c == '"' && s.startsWith("\"\"\"", i)) {
                int e = s.indexOf("\"\"\"", i + 3);
                String[] lines = s.substring(i + 3, e).split("\n", -1);
                for (int k = 1; k < lines.length; k++) {
                    out.add(new Said(file, line + k, lines[k].strip()));
                }
                line += lines.length - 1;
                i = e + 2;
            } else if (c == '"') {
                StringBuilder b = new StringBuilder();
                for (i++; s.charAt(i) != '"'; i++) {
                    if (s.charAt(i) == '\\') {
                        i++;
                        b.append(switch (s.charAt(i)) {
                            case 'n', 'r' -> '\n';
                            case 't' -> '\t';
                            default -> s.charAt(i);
                        });
                    } else {
                        b.append(s.charAt(i));
                    }
                }
                out.add(new Said(file, line, b.toString()));
            }
        }
    }

    /** Not a sentence for the user: names kept in old workspaces, and the signs of a drawing or of a typed rule. */
    private static final Set<String> AS_IT_IS = Set.of("[API GỐC]", "^\\[API GỐC\\][^+]*", "00_API GỐC (Acc Crawl)", "Đổi chữ (mỗi dòng ghi: từ => đến)",
            "         v\n", "[Trình duyệt]  bạn bấm Lưu / Xóa / Duyệt trên web\n", "         v   (API đã lưu vào Cây)\n", "button => Click button\n", "=>");
    /** Signs that are wrong next to any word, also in a piece of a sentence that has no accent. */
    private static final Set<String> ALWAYS = Set.of("gạch dài", "mũi tên gõ", "cách quanh dấu ngăn");

    interface Rule {
        boolean broken(String text);
    }

    private static Rule has(String regex) {
        Pattern p = Pattern.compile(regex, Pattern.UNICODE_CASE);
        return t -> p.matcher(t).find();
    }

    private static Rule word(String w) {
        return has("(?i)(?<![" + L + "./{_-])" + w + "(?![" + L + ".=_}-])");
    }

    private static boolean twice(String t) {
        Matcher m = Pattern.compile("(?<![" + L + "])(\\p{L}{2,}) \\1(?![" + L + "])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(t);
        while (m.find()) {
            if (!TWICE.contains(m.group(1).toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    private static boolean shouts(String t) {
        Matcher m = Pattern.compile("(?<![" + L + "_./{$-])\\p{Lu}{2,}(?![" + L + "_/}=])").matcher(t);
        while (m.find()) {
            if (!NAMES.contains(m.group())) {
                return true;
            }
        }
        return false;
    }

    static final Map<String, Rule> RULES = new LinkedHashMap<>();

    static {
        RULES.put("lặp từ", V1615WordingTest::twice);
        RULES.put("cách trước dấu câu", has("[" + L + ")\"] +[,;!?](?!\\S)|[" + L + ")\"] +[:.](?=\\s|$)"));
        RULES.put("dấu cộng gõ tay", has("^\\+ ?\\p{L}"));
        RULES.put("hai dấu cách", has("\\S {2,}\\S|^ {2,}[(\\[]"));
        RULES.put("cách quanh dấu ngăn", has(" {2,}[·|]|[·|] {2,}"));
        RULES.put("dấu chấm than", has("[" + L + "\")]!(?=\\s|$)|^\"?!$"));
        RULES.put("gạch dài", has("[—–]"));
        RULES.put("mũi tên gõ", has("->|=>|→"));
        RULES.put("viết hoa để nhấn", V1615WordingTest::shouts);
        RULES.put("viết tắt ví dụ", has("(?i)(?<![" + L + "])vd(?![" + L + "])"));
        // GIAO_DIEN_PLAN 3.5: one name for one thing. "Done", "Missing"... of the Dự án pages go with those pages (V_16.17).
        RULES.put("Copy, dùng: chép", word("copy"));
        RULES.put("Rule, dùng: luật", word("rules?"));
        RULES.put("Tag, dùng: nhãn", has("(?i)(?<![" + L + "./{_-])(?<!cột )tags?(?![" + L + ".=_}-])"));
        RULES.put("Session, dùng: phiên đăng nhập", has("(?<![" + L + "])Session(?![" + L + "])"));
        RULES.put("Refresh, dùng: tải lại", has("(?i)(?<![" + L + "./{_-])(?<!login, )refresh(?![" + L + ".=_}-])"));
        RULES.put("Drop, dùng: hủy", word("drop"));
        RULES.put("tracking, dùng: server theo dõi", word("tracking"));
        RULES.put("đồng đội, dùng: người khác, nhóm", word("đồng đội"));
        RULES.put("đúp, dùng: trùng", has("(?i)(?<!nhấp )(?<![" + L + "])đúp"));
    }

    static Map<String, List<Said>> broken(List<Said> all) {
        Map<String, List<Said>> out = new LinkedHashMap<>();
        RULES.keySet().forEach(k -> out.put(k, new ArrayList<>()));
        for (Said s : all) {
            boolean ours = VIETNAMESE.matcher(s.text()).find();
            if (AS_IT_IS.contains(s.text()) || s.text().contains("\\s") || s.file().endsWith("GoogleSheetsBridge.java")) {
                continue;
            }
            RULES.forEach((name, r) -> {
                if ((ours || ALWAYS.contains(name)) && r.broken(s.text())) {
                    out.get(name).add(s);
                }
            });
        }
        return out;
    }

    public static void main(String[] a) throws IOException {
        broken(strings(Path.of("src/main/java"))).forEach((k, v) -> {
            System.out.println("== " + k + ": " + v.size());
            v.forEach(s -> System.out.println(s.file() + ":" + s.line() + "\t" + s.text().replace("\n", "\\n")));
        });
    }

    @Test
    void theRulesSeeWhatTheyShould() {
        Map<String, String> bad = Map.of("lặp từ", "Xóa nhánh nhánh này", "cách trước dấu câu", "Thành viên : ", "dấu cộng gõ tay", "+ Thêm vai trò", "hai dấu cách",
                "đã sửa  xong", "dấu chấm than", "Đã xong!", "gạch dài", "Cây — nhánh", "mũi tên gõ", "Dự án -> Mở", "viết hoa để nhấn", "KHÔNG gửi lại", "viết tắt ví dụ", "Vd: mở");
        assertTrue(RULES.get("Copy, dùng: chép").broken("Copy đường dẫn"));
        assertTrue(RULES.get("đúp, dùng: trùng").broken("API đúp"));
        bad.forEach((rule, text) -> assertTrue(RULES.get(rule).broken(text), rule));
        for (String fine : List.of("Gửi GET tới API, trả JSON", "File .jcrawl của bạn", "Gom dần dần...", "Đang chờ... xong", "Mở Dự án > Excel", "không dùng != ở đây", "Nhấp đúp để mở", "xuất cột Tags", "ID {API_KEY}")) {
            RULES.forEach((name, r) -> assertFalse(r.broken(fine), name + ": " + fine));
        }
        List<Said> read = new ArrayList<>();
        read(Path.of("x"), "// \"không\"\n/* \"thấy\" */ a('\"', \"có \\\"này\\\"\"); b(\"\"\"\n  khối\n  chữ\"\"\");", read);
        assertEquals(List.of("có \"này\"", "khối", "chữ"), read.stream().map(Said::text).toList());
        assertEquals(List.of(2, 3, 4), read.stream().map(Said::line).toList());
    }

    @Test
    void everyTextFollowsTheRules() throws IOException {
        List<Said> all = strings(Path.of("src/main/java"));
        assertTrue(all.stream().filter(s -> VIETNAMESE.matcher(s.text()).find()).count() > 5000, "the texts are read");
        Map<String, List<Said>> b = broken(all);
        StringBuilder sb = new StringBuilder();
        b.forEach((k, v) -> v.forEach(s -> sb.append('\n').append(k).append(": ").append(s)));
        assertEquals("", sb.toString());
    }
}
