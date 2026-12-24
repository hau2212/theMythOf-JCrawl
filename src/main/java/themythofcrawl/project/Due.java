package themythofcrawl.project;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import themythofcrawl.core.Text;

/**
 * V_16.17: until when an answer is needed. Kept as 2026-12-30 (as before), typed and shown as 30/12/2026. What somebody wrote there in an
 * older version and is no date is shown as it stands.
 */
public final class Due {
    private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("dd/MM/yyyy"), SHORT = DateTimeFormatter.ofPattern("dd/MM");
    private static final Pattern DAY_FIRST = Pattern.compile("(\\d{1,2})\\s*[/.\\- ]\\s*(\\d{1,2})(?:\\s*[/.\\- ]\\s*(\\d{4}|\\d{2}))?");
    private static final Pattern YEAR_FIRST = Pattern.compile("(\\d{4})\\s*[/.\\-]\\s*(\\d{1,2})\\s*[/.\\-]\\s*(\\d{1,2})");

    private Due() {
    }

    /** "30/12/2026", "30/12" (the next one there is), "30-12-26", "2026-12-30"; null = no date. */
    public static LocalDate read(String typed, LocalDate today) {
        String s = Text.nz(typed).trim();
        try {
            Matcher m = YEAR_FIRST.matcher(s);
            if (m.matches()) {
                return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            }
            m = DAY_FIRST.matcher(s);
            if (!m.matches()) {
                return null;
            }
            int day = Integer.parseInt(m.group(1)), month = Integer.parseInt(m.group(2));
            if (m.group(3) != null) {
                int y = Integer.parseInt(m.group(3));
                return LocalDate.of(y < 100 ? 2000 + y : y, month, day);
            }
            for (int y = today.getYear(); y <= today.getYear() + 8; y++) {        // 29/02 is there every fourth year, once in eight around 2100
                if (day == 29 && month == 2 && !java.time.Year.isLeap(y)) {
                    continue;
                }
                LocalDate d = LocalDate.of(y, month, day);
                if (ChronoUnit.DAYS.between(d, today) <= 60) {                    // a day of last week was meant as such
                    return d;
                }
            }
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** What is kept: "2026-12-30". */
    public static String kept(LocalDate d) {
        return d == null ? "" : d.toString();
    }

    /** "2026-12-30" as 30/12/2026; anything else as it is. */
    public static String said(String kept) {
        LocalDate d = day(kept);
        return d == null ? Text.nz(kept) : LONG.format(d);
    }

    /** 30/12, with the year when it is another one. */
    public static String brief(String kept, LocalDate today) {
        LocalDate d = day(kept);
        return d == null ? Text.nz(kept) : (d.getYear() == today.getYear() ? SHORT : LONG).format(d);
    }

    public static boolean over(String kept, LocalDate today) {
        LocalDate d = day(kept);
        return d != null && d.isBefore(today);
    }

    /** Null = nothing kept, or no date. */
    public static LocalDate day(String kept) {
        String s = Text.nz(kept).trim();
        return YEAR_FIRST.matcher(s).matches() || DAY_FIRST.matcher(s).matches() && s.matches(".*\\d{4}") ? read(s, LocalDate.EPOCH) : null;
    }
}
