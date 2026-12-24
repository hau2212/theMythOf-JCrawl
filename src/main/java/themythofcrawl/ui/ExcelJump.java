package themythofcrawl.ui;

import java.awt.Desktop;
import java.nio.file.Files;
import java.nio.file.Path;

import themythofcrawl.core.Text;
import themythofcrawl.excel.TargetEntry;
import themythofcrawl.excel.TargetList;
import themythofcrawl.excel.Xlsx;

/**
 * V_11.6: an Excel chip opens the standard Excel file itself, on the API's row. JCrawl writes "this row selected" into a
 * COPY (the original is never changed) and opens it with Excel. Falls back to the row in the Excel tab.
 */
final class ExcelJump {
    private ExcelJump() {
    }

    /** The file to open: the original path, else the copy kept in the project folder. Null when neither exists. */
    static Path source(TargetList tl) {
        if (tl == null) {
            return null;
        }
        for (String p : new String[] {tl.file(), tl.copy()}) {
            if (!Text.blank(p) && Files.isRegularFile(Path.of(p))) {
                return Path.of(p);
            }
        }
        return null;
    }

    /** Writes the copy (".../<name> - dong 57.xlsx") that opens on the row. */
    static Path prepare(TargetList tl, TargetEntry t, Path outDir) throws java.io.IOException {
        Path src = source(tl);
        if (src == null) {
            return null;
        }
        String base = src.getFileName().toString().replaceAll("(?i)\\.xlsx$", "");
        Path out = outDir.resolve(base + " - dong " + t.line() + ".xlsx");
        try {
            Xlsx.copyAtRow(src, tl.sheetIndex(), t.line(), out);
        } catch (java.io.IOException locked) {
            // that copy is still open in Excel (Windows locks it): use a fresh name
            out = outDir.resolve(base + " - dong " + t.line() + " (" + (System.currentTimeMillis() % 100000) + ").xlsx");
            Xlsx.copyAtRow(src, tl.sheetIndex(), t.line(), out);
        }
        return out;
    }

    static String where(TargetList tl, TargetEntry t) {
        String sheet = tl == null || Text.blank(tl.sheet()) ? "" : tl.sheet();
        return (sheet.isEmpty() ? "" : "'" + sheet.replace("'", "''") + "'!") + "A" + t.line();
    }

    static void open(MainPanel ui, TargetEntry t) {
        TargetList tl = ui.engine.targets();
        if (t == null || tl == null) {
            return;
        }
        String where = where(tl, t);
        Ui.copyToClipboard(where);
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            ui.jumpToTarget(t);
            ui.flash("Không mở được Excel (không mở được ứng dụng ngoài). Đang xem dòng " + t.line() + " trên trang Danh sách API.");
            return;
        }
        // V_12.8: the copy is written and opened off the EDT (a big workbook never freezes Burp)
        new javax.swing.SwingWorker<Path, Void>() {
            @Override
            protected Path doInBackground() throws Exception {
                Path dir = Path.of(System.getProperty("java.io.tmpdir"), "JCrawl-excel");
                Files.createDirectories(dir);
                Path out = prepare(tl, t, dir);
                if (out != null) {
                    Desktop.getDesktop().open(out.toFile());
                }
                return out;
            }

            @Override
            protected void done() {
                try {
                    Path out = get();
                    if (out == null) {
                        ui.jumpToTarget(t);
                        ui.flash("Không thấy file Excel " + tl.source() + " trên máy (đã đổi chỗ?). Đang xem dòng " + t.line()
                                + " trên trang Danh sách API; nạp lại file để mở thẳng Excel.");
                        return;
                    }
                    ui.flash("Mở Excel tại dòng " + t.line() + (Text.blank(tl.sheet()) ? "" : ", sheet " + tl.sheet())
                            + " (bản sao, file gốc giữ nguyên). Đã chép " + where + " - nếu Excel không nhảy tới thì bấm Ctrl+G rồi dán.");
                    ui.engine.log("Mở file Excel tại dòng " + t.line() + ": " + out, null);
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    ui.jumpToTarget(t);
                    ui.flash("Không mở được Excel (" + Text.nz(c.getMessage()) + "). Đang xem dòng " + t.line() + " trên trang Danh sách API.");
                }
            }
        }.execute();
    }
}
