package themythofcrawl.ui;

import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

import themythofcrawl.ui.theme.Theme;

/** The way of working together from before the project: a shared folder, a room in the network, its own Google Sheet. Kept for teams that still use it. */
final class OldTeam {
    private final MainPanel ui;
    private OldTeamForm form;
    private DialogFrame frame;

    OldTeam(MainPanel ui) {
        this.ui = ui;
    }

    /** APIs came or changed; a form that was closed does nothing. */
    void changed() {
        if (form != null) {
            form.changed();
        }
    }

    OldTeamForm open() {
        if (form != null && frame.dialog.isShowing()) {
            frame.dialog.toFront();
            return form;
        }
        close();
        DialogFrame f = new DialogFrame(ui, "Làm chung kiểu cũ", "Cách nối các máy từ trước khi có dự án. Nhóm mới nên dùng Làm chung.", 1160);
        OldTeamForm t = new OldTeamForm(ui, new TeamForm.Frame() {
            @Override
            public void say(String text, Function<Theme, Theme.Token> tone) {
                f.say(text, tone);
            }

            @Override
            public <T> void work(String doing, Callable<T> work, Consumer<T> done) {
                f.work(doing, work, done);
            }

            @Override
            public void close() {
                f.close();
            }
        });
        f.fill(t.panel, 0);
        f.left(t.undo).right(f.closeButton("Đóng"));
        f.onClose(t::close);
        form = t;
        frame = f;
        f.begin(t.search).show();
        return t;
    }

    void close() {
        if (form != null) {
            form.close();
            form = null;
        }
    }
}
