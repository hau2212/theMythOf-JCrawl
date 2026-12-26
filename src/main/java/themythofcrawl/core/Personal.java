package themythofcrawl.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V_16.21 (W2): phone numbers, addresses, mail addresses and numbers of papers and cards in a line of an answer written as "***", for a
 * screen that others look at too. A line is one field of JSON, or one line of any other text. Nothing here is a secret of the login:
 * those are never shown at all ({@link ExchangeDiff}). Pure.
 */
public final class Personal {
    private static final String NAMES = "phone|mobile|telephone|tel|sdt|so_?dien_?thoai|dien_?thoai|e?-?mail|address|addr|street|dia_?chi|so_?nha|cccd|cmnd|passport|ho_?chieu"
            + "|national_?id|identity_?(?:no|number|card)|birth_?(?:day|date)?|date_?of_?birth|dob|ngay_?sinh|account_?(?:no|number)|bank_?account|so_?tai_?khoan|card_?(?:no|number)|iban|tax_?(?:code|id)|ma_?so_?thue";
    /** The name is one of these, or ends with one after a word of its own: "customerPhone", "home_address", "phone2". */
    private static final Pattern NAME = Pattern.compile("(?:.*(?:[_\\-.]|(?<=[a-z])(?=[A-Z])))?(?i:" + NAMES + ")\\d{0,2}");
    private static final Pattern FIELD = Pattern.compile("(\"([^\"\\\\]{1,60})\"\\s*:\\s*)(\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+(?:\"|$)|-?\\d[\\d.eE+-]*)");
    private static final Pattern FORM = Pattern.compile("((?:^|[?&;])([A-Za-z][\\w.\\-\\[\\]]{0,60})=)([^&\\s;]+)");
    private static final Pattern MAIL = Pattern.compile("[\\w.+-]{1,64}@[\\w-]{1,63}(?:\\.[\\w-]{1,63})+");
    /** 0912 345 678, +84 912.345.678, 84912345678; not a part of a longer number or word. */
    private static final Pattern PHONE = Pattern.compile("(?<![\\w.+-])(?:\\+?84|0)(?:[ .-]?\\d){9,10}(?![\\w-]|\\.\\d)");
    private static final String HIDDEN = "***";

    private Personal() {
    }

    static boolean named(String field) {
        return NAME.matcher(field).matches();
    }

    /** The line with what is personal in it hidden. */
    public static String hide(String line) {
        if (line == null || line.length() < 4) {
            return line;
        }
        String s = line;
        if (s.indexOf('"') >= 0 && s.indexOf(':') > 0) {
            Matcher m = FIELD.matcher(s);
            StringBuilder sb = null;
            while (m.find()) {
                if (named(m.group(2)) && m.group(3).length() > 2) {
                    sb = sb == null ? new StringBuilder() : sb;
                    m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + '"' + HIDDEN + '"'));
                }
            }
            s = sb == null ? s : m.appendTail(sb).toString();
        }
        if (s.indexOf('=') > 0) {
            Matcher m = FORM.matcher(s);
            StringBuilder sb = null;
            while (m.find()) {
                if (named(m.group(2))) {
                    sb = sb == null ? new StringBuilder() : sb;
                    m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + HIDDEN));
                }
            }
            s = sb == null ? s : m.appendTail(sb).toString();
        }
        if (s.indexOf('@') > 0) {
            s = MAIL.matcher(s).replaceAll(HIDDEN);
        }
        return digits(s) ? PHONE.matcher(s).replaceAll(HIDDEN) : s;
    }

    private static boolean digits(String s) {
        int n = 0;
        for (int i = 0; i < s.length() && n < 10; i++) {
            char c = s.charAt(i);
            n += c >= '0' && c <= '9' ? 1 : 0;
        }
        return n >= 10;
    }
}
