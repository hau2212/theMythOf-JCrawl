package themythofcrawl.export;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import themythofcrawl.core.Text;
import themythofcrawl.model.QaItem;
import themythofcrawl.project.ClientRound;
import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectConfig;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.ProjectWorkbook;
import themythofcrawl.project.SheetDef;

/**
 * V_16.18: writes the file of a design. One for the client becomes a round, so that what comes back can be compared with what was sent; one for
 * the team goes to the reports of the project, or where the user wants it. Not for the EDT.
 */
public final class ExportOut {
    /** @param round null = a file for the team */
    public record Out(List<Path> files, ClientRound.Sent round) {
        public Path file() {
            return files.get(0);
        }
    }

    /** The file is not to be written the way it is; the message says why. */
    public static final class Refused extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        Refused(String m) {
            super(m);
        }
    }

    private ExportOut() {
    }

    // ------------------------------------------------------------------ where to
    /**
     * A name for the file, without the ending.
     *
     * @param round  of the client
     * @param server the round of the server, "" = none
     */
    public static String name(ExportSpec s, ProjectConfig cfg, int round, String server) {
        return name(s, cfg, round, server, null);
    }

    /** @param of the day it is about when it is the report of a day, null = today */
    public static String name(ExportSpec s, ProjectConfig cfg, int round, String server, LocalDate of) {
        String project = ProjectStore.safe(cfg.name).replaceAll("\\s+", "_"), day = (of == null || !s.ofDay() ? LocalDate.now() : of).format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        boolean en = s.labels() == Labels.EN, asks = asksOnly(s);
        if (s.client()) {
            return (asks ? en ? "Questions" : "HoiDap" : en ? "Report" : "BaoCao") + "_" + project + (en ? "_round" : "_vong") + round;
        }
        Team t = Team.of(s);
        return t.begins + (Text.blank(server) || t != Team.ROUND && t != Team.COMPARE ? "" : "_" + ProjectStore.safe(server).replaceAll("\\s+", "_")) + "_" + project + "_" + day;
    }

    /** V_16.20: what a file for the team is about: its folder below bao-cao, and how its name begins. */
    private enum Team {
        ASKS("qa", "HoiDap_noi_bo"), REPORT("noi-bo", "BaoCao"), ALL("noi-bo", "TatCaBaoCao"), ROUND("server", "Round"), COMPARE("server", "DoiChieu"), PUSH("server", "DanhSachDay"),
        ACCESS("loi-va-phan-quyen", "PhanQuyen"), BUGS("loi-va-phan-quyen", "Loi"), LISTED("api", "DanhSachAPI"), APIS("api", "API"), DAY("cuoi-ngay", "CuoiNgay");

        final String folder, begins;

        Team(String folder, String begins) {
            this.folder = folder;
            this.begins = begins;
        }

        static Team of(ExportSpec s) {
            if (asksOnly(s)) {
                return ASKS;
            }
            java.util.Set<SheetDef.Type> on = new java.util.HashSet<>();
            java.util.Set<SheetDef.Type.Group> of = new java.util.HashSet<>();
            s.sheets().stream().filter(x -> x.on() && x.type().group != SheetDef.Type.Group.FILE).forEach(x -> {
                on.add(x.type());
                of.add(x.type().group);
            });
            boolean one = on.size() == 1;
            if (of.contains(SheetDef.Type.Group.DAY)) {
                return DAY;
            }
            if (of.size() != 1) {
                return of.contains(SheetDef.Type.Group.PROJECT) && of.size() > 2 ? ALL : of.contains(SheetDef.Type.Group.PROJECT) || of.isEmpty() ? REPORT : APIS;
            }
            return switch (of.iterator().next()) {
                case ACCESS -> one && on.contains(SheetDef.Type.BUGS) ? BUGS : ACCESS;
                case LIST -> one && on.contains(SheetDef.Type.LISTED) ? LISTED : APIS;
                case SERVER -> one && on.contains(SheetDef.Type.COMPARE) ? COMPARE : one && on.contains(SheetDef.Type.PUSH) ? PUSH : ROUND;
                default -> REPORT;
            };
        }
    }

    /** The questions and nothing else. */
    public static boolean asksOnly(ExportSpec s) {
        List<ExportSpec.Sheet> on = s.sheets().stream().filter(x -> x.on() && x.type().group != SheetDef.Type.Group.FILE).toList();
        return !on.isEmpty() && on.stream().allMatch(x -> x.type() == SheetDef.Type.QA || x.type() == SheetDef.Type.QA_DETAIL || x.type() == SheetDef.Type.INFO);
    }

    /** The folder below bao-cao a file for the team goes to. */
    public static String kind(ExportSpec s, boolean each) {
        String folder = Team.of(s).folder;
        return s.client() ? "khach-hang" : folder.equals("noi-bo") && (each || s.letters().size() == 1) ? "tung-tai-khoan" : folder;
    }

    /** "x", "x.xlsx", " x.XLSX " are the same file. */
    public static String fileName(String typed, String or) {
        String n = Text.nz(typed).strip().replaceAll("(?i)(\\.xlsx)+$", "").strip();
        return ProjectStore.safe(n.isEmpty() ? or : n) + ".xlsx";
    }

    private static String named(String fileName, ProjectData d, ExportSpec s, boolean one) {
        return one ? fileName : fileName.replaceFirst("(?i)\\.xlsx$", "") + "_" + ProjectStore.safe(d.config().accountDisplay(s.letters().get(0))) + ".xlsx";
    }

    /** That name in that folder, with a number behind it while there is such a file. */
    public static Path free(Path dir, String base, String end) {
        Path f = dir.resolve(base + end);
        for (int i = 2; Files.exists(f); i++) {
            f = dir.resolve(base + "_" + i + end);
        }
        return f;
    }

    private static List<ExportSpec> parts(ProjectData d, ExportSpec s, boolean each) {
        return each && !s.client() && s.ofAccounts() ? (s.letters().isEmpty() ? d.letters() : s.letters()).stream().map(l -> s.letters(List.of(l))).toList() : List.of(s);
    }

    /** The same name, with a number behind it while there is such a file: one the user may have written in is never replaced. */
    public static String unused(ProjectStore store, ProjectData d, ExportSpec spec, String fileName, Path to, boolean each) {
        Path dir = to != null ? to : spec.client() ? null : store.reportsDir(kind(spec, each));
        List<ExportSpec> l = parts(d, spec, each);
        String n = fileName;
        for (int i = 2; dir != null && i < 1000; i++) {
            String now = n;
            if (l.stream().noneMatch(s -> Files.exists(dir.resolve(named(now, d, s, l.size() == 1))))) {
                break;
            }
            n = fileName.replaceFirst("(?i)\\.xlsx$", "") + "_" + i + ".xlsx";
        }
        return n;
    }

    // ------------------------------------------------------------------ writing
    /**
     * @param to   a folder the user picked, null = the usual one. A file for the client stays in its round, and a copy goes there
     * @param each one file for each web account
     */
    public static Out write(ProjectStore store, ProjectData d, ExportSpec spec, ExportEdits edits, ExportRunner.Extra x, String fileName, Path to, boolean each, String by) {
        List<ExportSpec> specs = parts(d, spec, each);
        Path dir = to != null ? to : spec.client() ? null : store.reportsDir(kind(spec, each));
        List<Path> files = new ArrayList<>();
        ClientRound.Sent round = null;
        for (ExportSpec s : specs) {
            ExportRunner.Made m = ExportRunner.make(d, s, edits, x, true);
            check(s, m);
            byte[] b;
            try {
                b = ProjectWorkbook.xlsx(m.tables());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (s.client()) {
                round = ClientRound.send(store, b, fileName, by, info(d, s, x, m));
                files.add(round.shared());
                if (dir != null) {
                    Path f = dir.resolve(round.shared().getFileName());
                    copy(round.shared(), f);
                    files.add(f);
                }
                keep(x, s, m);
            } else {
                Path f = dir.resolve(named(fileName, d, s, specs.size() == 1));
                pictures(dir, m.beside());
                put(f, b);
                files.add(f);
                keep(x, s, m);
            }
        }
        if (round == null) {
            store.log(by, "export", to == null ? "" : dir.getFileName() == null ? dir.toString() : dir.getFileName().toString(), "Xuất " + (files.size() == 1 ? files.get(0).getFileName() : files.size() + " file"));
        }
        return new Out(files, round);
    }

    /** The next file of this design can say what is new. The file is there already: it does not fail because of this. */
    private static void keep(ExportRunner.Extra x, ExportSpec s, ExportRunner.Made m) {
        if (x.last() != null) {
            try {
                x.last().keep(s, m.said());
            } catch (UncheckedIOException e) {
                // the next one is compared with the one before
            }
        }
    }

    /** The pictures the file links to. The same picture has the same name every time: files in one folder share them. */
    private static void pictures(Path dir, Map<String, byte[]> l) {
        l.forEach((at, b) -> {
            Path f = dir.resolve(at);
            try {
                if (!Files.isRegularFile(f) || Files.size(f) != b.length) {
                    ProjectStore.write(f, b);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static void check(ExportSpec s, ExportRunner.Made m) {
        String no = m.problems().stream().filter(ExportRunner.Problem::stops).map(ExportRunner.Problem::text).findFirst().orElse("");
        if (!no.isEmpty()) {
            throw new Refused(no);
        }
        if (s.client() && !m.secrets().isEmpty()) {
            throw new Refused("File gửi khách còn " + m.secrets().size() + " chỗ giống token, mật khẩu hoặc địa chỉ nội bộ. Che đi hoặc xác nhận từng chỗ rồi xuất lại.");
        }
    }

    /** What has to be known about the file when it comes back. */
    private static Map<String, Object> info(ProjectData d, ExportSpec s, ExportRunner.Extra x, ExportRunner.Made m) {
        Set<String> asked = new LinkedHashSet<>();
        m.tables().stream().filter(t -> t.type() == SheetDef.Type.QA || t.type() == SheetDef.Type.QA_DETAIL).forEach(t -> {
            for (int r = 0; r < t.rows().size(); r++) {
                asked.add(t.cols().isEmpty() ? t.rows().get(r).isEmpty() ? "" : ExportRunner.text(t.rows().get(r).get(0)) : t.key(r));
            }
        });
        List<String> qa = d.allQa().stream().map(ProjectData.QaRef::item).filter(q -> q.kind() == QaItem.Kind.QA && asked.contains(q.id())).map(QaItem::id).distinct().toList();
        Map<String, Object> i = new LinkedHashMap<>();
        i.put("letters", s.letters().isEmpty() ? d.letters() : s.letters());
        i.put("profile", s.name());
        i.put("lang", s.lang());
        i.put("qa", qa);
        i.put("heads", ExportRunner.heads(m.tables()));
        return i;
    }

    /** Whole or not at all; says it when the file cannot be replaced because it is open. */
    public static void put(Path f, byte[] b) {
        try {
            ProjectStore.write(f, b);
        } catch (UncheckedIOException e) {
            throw open(f, e);
        }
    }

    private static void copy(Path from, Path to) {
        try {
            Files.createDirectories(to.getParent());
            Files.copy(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw open(to, new UncheckedIOException(e));
        }
    }

    /** On Windows a file that is open in Excel cannot be written: that is nearly always why. */
    private static RuntimeException open(Path f, UncheckedIOException e) {
        return Files.exists(f) ? new Refused("Không ghi đè được " + f.getFileName() + ". File có thể đang mở trong Excel: đóng file đó hoặc đặt tên khác rồi xuất lại.") : e;
    }

    /** The columns the client is to fill in are there. */
    public static boolean canAnswer(ExportSpec s) {
        return s.sheets().stream().anyMatch(x -> x.on() && (x.type() == SheetDef.Type.QA_DETAIL || x.type() == SheetDef.Type.QA && s.shown(x).stream().anyMatch(c -> c.id().equals(Columns.Q_ANSWER))));
    }
}
