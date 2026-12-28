package themythofcrawl.client;

import java.util.List;

import themythofcrawl.core.Text;
import themythofcrawl.excel.Book;

/**
 * V_16.25: one question as it stands in the file of the client, without anything of the team.
 *
 * @param no     the number everybody says, 0 = none
 * @param topic  the function it is about, "" = not said
 * @param due    "" = not said
 * @param pics   ours, in reading order
 * @param talk   what was said before, oldest first
 * @param answer what stands in the yellow cell, letter by letter
 * @param theirs pictures the client has put into the file
 */
public record Quest(String id, int no, String topic, String question, String due, Flag flag, List<Shot> pics, List<Turn> talk, String answer, String by, List<Shot> theirs) {
    public enum Flag {
        NONE, NEW, CHANGED,
        /** What the client had asked back was answered. */
        TOLD
    }

    /**
     * @param w     of the picture in points of its own
     * @param whole before it was cut, null = it was not
     */
    public record Shot(String caption, Book.Image image, int w, int h, Shot whole) {
    }

    public record Turn(String who, String text) {
    }

    /** A question that is over. {@code at} 0 = not known. */
    public record Over(String id, int no, String topic, String question, String answer, String by, long at) {
    }

    public Quest {
        topic = Text.nz(topic);
        question = Text.nz(question);
        due = Text.nz(due);
        flag = flag == null ? Flag.NONE : flag;
        pics = List.copyOf(pics);
        talk = List.copyOf(talk);
        answer = Text.nz(answer);
        by = Text.nz(by);
        theirs = List.copyOf(theirs);
    }

    public boolean answered() {
        return !answer.isBlank();
    }
}
