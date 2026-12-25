package themythofcrawl.export;

import themythofcrawl.project.Columns;
import themythofcrawl.project.ProjectData;
import themythofcrawl.project.SheetDef.Type;

/** V_16.20: sheets about the project that need no more than its own records. */
final class ProjectSheets {
    private ProjectSheets() {
    }

    static Given people(ProjectData d) {
        Given.Rows rows = new Given.Rows();
        for (ProjectData.PersonStats p : d.people()) {
            rows.add("who:" + p.person(), p.person(), String.join(", ", p.letters().stream().map(l -> d.config().accountDisplay(l)).toList()), p.apis(), p.done(), p.denied(), p.error(), p.manual(), p.qa());
        }
        return rows.isEmpty() ? null : rows.of(Columns.of(Type.PEOPLE), 24, 40, 12, 10, 12, 10, 12, 14);
    }
}
