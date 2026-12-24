package themythofcrawl.project;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import themythofcrawl.excel.Xlsx;
import themythofcrawl.excel.XlsxText;

/** A workbook as another program sees it: changed there and saved. */
public final class HandBook {
    private static final AtomicLong SAVES = new AtomicLong();
    public final List<String> names = new ArrayList<>();
    public final List<List<List<Object>>> pages = new ArrayList<>();
    public final String tag;
    public final Path file;

    public HandBook(Path file) throws Exception {
        this.file = file;
        tag = Xlsx.readTag(file);
        try (XlsxText x = new XlsxText(file)) {
            names.addAll(x.names());
            for (int i = 0; i < names.size(); i++) {
                pages.add(x.rows(i));
            }
        }
    }

    public List<List<Object>> page(String name) {
        return pages.get(names.indexOf(name));
    }

    public int col(String page, String head) {
        return page(page).get(0).stream().map(XlsxText::say).toList().indexOf(head);
    }

    public List<Object> row(String page, String method, String path) {
        int m = col(page, "Method"), p = col(page, "Path");
        return page(page).stream().filter(r -> r.size() > Math.max(m, p) && method.equals(r.get(m)) && path.equals(r.get(p))).findFirst().orElseThrow();
    }

    public void type(String page, String method, String path, String head, Object v) {
        set(row(page, method, path), col(page, head), v);
    }

    public static void set(List<Object> row, int c, Object v) {
        while (row.size() <= c) {
            row.add(null);
        }
        row.set(c, v);
    }

    public void save() throws Exception {
        List<Xlsx.OutSheet> out = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            List<List<Object>> rows = new ArrayList<>();
            for (List<Object> r : pages.get(i)) {
                rows.add(new ArrayList<>(r.stream().map(v -> v instanceof XlsxText.Calc c ? (Object) Xlsx.Formula.of(c.expr(), c.value()) : v).toList()));
            }
            out.add(new Xlsx.OutSheet(names.get(i), List.of(), rows, new int[] {10}));
        }
        byte[] b = Xlsx.write(out);
        Files.write(file, tag.isEmpty() ? b : Xlsx.withTag(b, tag));
        Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + SAVES.incrementAndGet() * 1000L));
    }
}
