package themythofcrawl.core;

import java.util.ArrayList;
import java.util.List;

/** V_16.18: cells as spreadsheets put them on the clipboard: tabs between, a line for each row, quotes around a cell with a line break in it. */
public final class Tsv {
    private Tsv() {
    }

    /** Lines need not be equally long. The empty line at the end, which Excel always adds, is no row. */
    public static List<List<String>> read(String text) {
        String s = Text.nz(text).replace("\r\n", "\n").replace('\r', '\n');
        if (s.endsWith("\n")) {
            s = s.substring(0, s.length() - 1);
        }
        List<List<String>> out = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        int n = s.length();
        for (int i = 0; i <= n; i++) {
            char c = i == n ? '\n' : s.charAt(i);
            if (c == '"' && cell.isEmpty() && (i == 0 || s.charAt(i - 1) == '\t' || s.charAt(i - 1) == '\n')) {
                int end = quoted(s, i, cell);
                if (end > 0) {
                    i = end;
                    continue;
                }
                cell.append(c);
            } else if (c == '\t' || c == '\n') {
                row.add(cell.toString());
                cell.setLength(0);
                if (c == '\n') {
                    out.add(row);
                    row = new ArrayList<>();
                }
            } else {
                cell.append(c);
            }
        }
        return out;
    }

    /** Takes a cell in quotes that starts at {@code from}; where its last quote is, -1 = it is only a word that starts with a quote. */
    private static int quoted(String s, int from, StringBuilder cell) {
        StringBuilder x = new StringBuilder();
        for (int i = from + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '"') {
                x.append(c);
            } else if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                x.append(c);
                i++;
            } else if (i + 1 == s.length() || s.charAt(i + 1) == '\t' || s.charAt(i + 1) == '\n') {
                cell.append(x);
                return i;
            } else {
                return -1;
            }
        }
        return -1;
    }

    public static String write(List<List<String>> rows) {
        StringBuilder b = new StringBuilder();
        for (List<String> r : rows) {
            for (int i = 0; i < r.size(); i++) {
                String c = Text.nz(r.get(i)).replace("\r\n", "\n").replace('\r', '\n');
                b.append(i == 0 ? "" : "\t");
                if (c.indexOf('\n') >= 0 || c.indexOf('\t') >= 0 || c.startsWith("\"")) {
                    b.append('"').append(c.replace("\"", "\"\"")).append('"');
                } else {
                    b.append(c);
                }
            }
            b.append('\n');
        }
        return b.toString();
    }
}
