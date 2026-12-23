package themythofcrawl.app;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import themythofcrawl.core.Json;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;

/** Where a workspace keeps its APIs, messages and state. */
public interface Storage {
    /** Name shown in the UI. */
    String name();

    /** Folder (or a description) shown in the UI. */
    String location();

    /** Store message bytes of one API; the returned blob may read them back lazily. */
    Blob put(int gid, String name, byte[] data);

    /** Removes one stored message of an API (a "Bản cũ" over the limit). */
    default void drop(int gid, String name) {
    }

    void saveGroups(Collection<ApiGroup> groups, java.util.function.Function<ApiGroup, String> codec);

    void deleteGroup(int gid);

    /** Saved group documents (JSON), in any order. */
    List<String> loadGroupDocs();

    /** Re-open a stored message of an API. */
    Blob blob(int gid, String name);

    void saveState(String json);

    String loadState();

    // ------------------------------------------------------------------ V_16.13 (P2) nothing is lost silently
    /**
     * The saved state, parsed; empty for a new workspace.
     *
     * @throws RuntimeException there is one, but no copy of it can be read
     */
    default Map<String, Object> readState() {
        String raw = loadState();
        return raw == null || raw.isBlank() ? Map.of() : Json.parseObject(raw);
    }

    /** What the user should know about the last {@link #readState()} (an older copy was used...). */
    default List<String> stateNotes() {
        return List.of();
    }

    /** Hands every API document to {@code reader}, which throws on one it cannot read. Returns what went wrong. */
    default List<String> loadGroups(Consumer<String> reader) {
        List<String> notes = new ArrayList<>();
        for (String doc : loadGroupDocs()) {
            try {
                reader.accept(doc);
            } catch (RuntimeException e) {
                notes.add("Bỏ qua 1 API không đọc được: " + e.getMessage());
            }
        }
        return notes;
    }

    /** APIs whose document has to be written again (an older copy of it was used). */
    default Set<Integer> outdated() {
        return Set.of();
    }

    /** Highest API number in use, also of APIs that could not be read. */
    default int highestNumber() {
        return 0;
    }

    /** Takes the number for a new API. False = something is stored under it already, take the next one. */
    default boolean reserve(int gid) {
        return true;
    }

    /** This engine becomes the one that writes here. Not null = it must not write yet. */
    default SaveHold attach() {
        return null;
    }

    /** Before each save: not null = stop, somebody else changed what is stored. */
    default SaveHold check() {
        return null;
    }

    /** On: write nothing, keep new messages in memory. Off: write what was kept. */
    default void hold(boolean on) {
    }

    /** Messages wait in memory because of {@link #hold}. */
    default boolean heldMessages() {
        return false;
    }

    /** A save is complete ({@code no} = its number). */
    default void saved(long no) {
    }

    /** What is missing compared with the last save. Slow: never on the EDT. */
    default List<String> verify(long stateSave, BooleanSupplier stop) {
        return List.of();
    }

    void close();

    /** V_16.13 (P3): JCrawl itself replaced the folder's content: this object writes nothing more, also not when it is closed. */
    default void leave() {
    }
}
