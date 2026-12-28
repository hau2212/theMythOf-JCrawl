package themythofcrawl.ui;

import java.util.Map;

import themythofcrawl.client.Asks;
import themythofcrawl.client.SharedFile;
import themythofcrawl.project.PictureLook;
import themythofcrawl.project.ProjectStore;
import themythofcrawl.project.Questions;

/** V_16.25: where the pictures of the questions come from, the way they go to the client. Not for the EDT: from the disk, or from the folder of the team. */
final class ClientAlbum implements Asks.Album {
    private final MainPanel ui;
    private final SharedFile file;
    private final Questions questions;
    private final Map<String, PictureLook> looks;

    ClientAlbum(MainPanel ui, ProjectStore store, SharedFile file, Questions questions) {
        this.ui = ui;
        this.file = file;
        this.questions = questions;
        looks = store.looks();
    }

    @Override
    public byte[] picture(String question, String name) {
        Questions.Ask a = questions.byId(question);
        return a == null ? null : ui.qaPage.picture(a, name);
    }

    @Override
    public PictureLook look(String question, String name) {
        return looks.get(PictureLook.key(question, name));
    }

    @Override
    public byte[] gift(String file) {
        return this.file.gift(file);
    }

    /** As the client sees it. */
    byte[] shown(String question, String name) {
        PictureLook l = look(question, name);
        byte[] b = picture(question, name);
        return b == null || l == null ? b : l.paint(b);
    }
}
