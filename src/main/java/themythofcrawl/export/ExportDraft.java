package themythofcrawl.export;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.UnaryOperator;

import themythofcrawl.project.Columns;

/** V_16.18: a file while the user is at it: how it looks, what was changed in it, every step can be taken back. One thread. */
public final class ExportDraft {
    public record State(ExportSpec spec, ExportEdits edits) {
    }

    private static final int STEPS = 200;

    private final Deque<State> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private State start, now;

    public ExportDraft(ExportSpec spec, ExportEdits edits) {
        start = now = new State(spec, edits);
    }

    public ExportSpec spec() {
        return now.spec;
    }

    public ExportEdits edits() {
        return now.edits;
    }

    public State state() {
        return now;
    }

    public void onChange(Runnable r) {
        listeners.add(r);
    }

    /** @return false = nothing is different */
    public boolean set(State s) {
        if (s.equals(now)) {
            return false;
        }
        undo.push(now);
        while (undo.size() > STEPS) {
            undo.removeLast();
        }
        redo.clear();
        now = s;
        tell();
        return true;
    }

    public boolean look(UnaryOperator<ExportSpec> change) {
        return set(new State(change.apply(now.spec), now.edits));
    }

    public boolean edit(UnaryOperator<ExportEdits> change) {
        return set(new State(now.spec, change.apply(now.edits)));
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public void undo() {
        if (canUndo()) {
            redo.push(now);
            now = undo.pop();
            tell();
        }
    }

    public void redo() {
        if (canRedo()) {
            undo.push(now);
            now = redo.pop();
            tell();
        }
    }

    /** Another design is on the desk; the steps of the one before are none of this one. */
    public void open(State s) {
        undo.clear();
        redo.clear();
        start = now = s;
        tell();
    }

    /** Somebody else changed what this is made on: the user's own steps stay, on top of it, and theirs is none that could be taken back here. */
    public void onto(State s) {
        State was = now;
        UnaryOperator<State> f = t -> new State(t.spec.equals(was.spec) ? s.spec : t.spec, t.edits.equals(was.edits) ? s.edits : t.edits);
        start = f.apply(start);
        now = s;
        for (Deque<State> d : List.of(undo, redo)) {
            List<State> l = new ArrayList<>(d);
            d.clear();
            State next = s;
            for (State t : l) {
                State n = f.apply(t);
                if (!n.equals(next)) {
                    d.addLast(n);
                    next = n;
                }
            }
        }
        tell();
    }

    /** Something here is not kept yet. */
    public boolean changed() {
        return !now.equals(start);
    }

    public void kept() {
        start = now;
    }

    /** Nobody listens there any more. */
    public void forget(Runnable listener) {
        listeners.remove(listener);
    }

    private void tell() {
        List.copyOf(listeners).forEach(Runnable::run);
    }

    // ------------------------------------------------------------------ steps of more than one part
    /** A column of the user's own, right behind {@code after} (null = at the end). */
    public String addColumn(String sheet, String vi, String en, String text, boolean open, String after) {
        return addColumn(sheet, vi, en, text, open, after, "");
    }

    /** @param before "" = where {@code after} says */
    public String addColumn(String sheet, String vi, String en, String text, boolean open, String after, String before) {
        String id = Columns.OWN + next(now.spec.sheets().stream().flatMap(s -> s.cols().stream()).map(ExportSpec.Col::id).filter(c -> c.startsWith(Columns.OWN)).map(c -> c.substring(2)).toList());
        look(sp -> {
            ExportSpec x = sp.sheet(sheet, s -> s.plus(new ExportSpec.Col(id, vi, en, 0, true, false, text, open), after));
            return before.isEmpty() ? x : x.move(sheet, id, before);
        });
        return id;
    }

    /** What was typed into it goes too. */
    public void removeColumn(String sheet, String id) {
        set(new State(now.spec.sheet(sheet, s -> s.minus(id)), now.edits.withoutColumn(id)));
    }

    public String addRow(String sheet) {
        String id = now.edits.nextRow();
        edit(e -> e.add(new ExportEdits.Row(id, sheet)));
        return id;
    }

    private static int next(List<String> used) {
        int n = 0;
        for (String s : used) {
            n = Math.max(n, s.matches("\\d{1,9}") ? Integer.parseInt(s) : 0);
        }
        return n + 1;
    }
}
