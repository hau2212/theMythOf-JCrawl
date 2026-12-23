package themythofcrawl.store;

/** Lets the carry tests stop a change at each step. */
public final class FolderSteps {
    private FolderSteps() {
    }

    public static void at(Runnable r) {
        FolderChange.step = r == null ? () -> { } : r;
    }
}
