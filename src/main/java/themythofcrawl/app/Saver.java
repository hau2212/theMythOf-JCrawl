package themythofcrawl.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import themythofcrawl.core.Text;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.model.Blob;

/**
 * V_16.13 (P2), split out of {@link Engine}: when the open workspace is written, and when it must not be. Everything that
 * changed is kept until it is on disk; when somebody else changed the folder, saving stops ({@link SaveHold}) and new data waits
 * in memory until the user decides.
 *
 * <p>Locks: {@link #lock} first, then the engine's monitor; never the other way round.
 */
final class Saver {
    private final Engine e;
    /** One save at a time (the 2 s timer, a button, a workspace switch), so an older state never lands last. */
    final Object lock = new Object();
    /** Numbers whose folders the running flush is deleting. */
    private Set<Integer> deleting = Set.of();
    private volatile SaveHold saveHold;
    private volatile String saveError;
    private volatile List<String> openNotes = List.of();
    private long saveNo;

    Saver(Engine e) {
        this.e = e;
    }

    /** Another workspace is open now (called with the engine's monitor held). */
    void opened(long no, List<String> notes) {
        saveHold = null;
        saveError = null;
        deleting = Set.of();
        saveNo = no;
        openNotes = List.copyOf(notes);
    }

    long saveNo() {
        return saveNo;
    }

    /**
     * Save what changed (API documents, workspace state). Runs every 2 s and on close. False = nothing was written because
     * saving is on hold ({@link #saveHold()}). A failed save keeps everything to be saved for the next time.
     */
    boolean flush() {
        synchronized (lock) {
            List<ApiGroup> dirty;
            List<Integer> deleted;
            String state = null;
            Storage st;
            synchronized (e) {
                if (saveHold != null) {
                    return false;
                }
                st = e.storage;
                e.removals().expire(false);
                e.dirtyGroups.removeIf(g -> !alive(g));        // touched by a send that ended after it was deleted
                dirty = new ArrayList<>(e.dirtyGroups);
                e.dirtyGroups.clear();
                deleted = new ArrayList<>(e.deletedGids);
                deleting = new HashSet<>(e.deletedGids);
                e.deletedGids.clear();
                if (e.stateDirty || e.book.dirty() || e.hits.dirty() || e.actionEngine.pool().dirty()) {
                    saveNo++;
                    state = e.stateJson();
                    e.stateDirty = false;
                }
            }
            if (dirty.isEmpty() && deleted.isEmpty() && state == null) {
                return true;
            }
            boolean done = false;
            try {
                SaveHold h = st.check();
                if (h != null) {
                    hold(st, h);
                    return false;
                }
                for (int gid : deleted) {
                    st.deleteGroup(gid);
                }
                if (!dirty.isEmpty()) {
                    st.saveGroups(dirty, GroupCodec::toJson);
                }
                if (state != null) {
                    st.saveState(state);
                }
                st.saved(saveNo);
                done = true;
                if (saveError != null) {
                    saveError = null;
                    e.log("Đã lưu lại được workspace.", null);
                    e.changes.status();
                }
                return true;
            } finally {
                synchronized (e) {
                    deleting = Set.of();
                    if (!done && st == e.storage) {
                        for (ApiGroup g : dirty) {
                            if (alive(g)) {
                                e.dirtyGroups.add(g);
                            }
                        }
                        e.deletedGids.addAll(deleted);
                        e.stateDirty |= state != null;
                    }
                }
            }
        }
    }

    /** Still in the workspace (a send that ends after its API was deleted must not write files for it again). */
    boolean alive(ApiGroup g) {
        synchronized (e) {
            return e.groups.get(g.gid()) == g || e.hidden.get(g.gid()) == g;
        }
    }

    void hold(Storage st, SaveHold h) {
        synchronized (e) {
            if (saveHold != null || st != e.storage) {
                return;
            }
            saveHold = h;
        }
        st.hold(true);
        e.log("Ngừng lưu workspace: " + h.reason() + " Những gì mới vẫn ở trong bộ nhớ, chưa mất.", null);
        e.changes.status();
    }

    /** V_16.13 (P2): why nothing is being written, or null. */
    SaveHold saveHold() {
        return saveHold;
    }

    /** The last save failed (disk full, no permission...): tried again every 2 s. Null = fine. */
    String saveError() {
        return saveError;
    }

    /** What went wrong while opening this workspace, for the user; empty = nothing. */
    List<String> openNotes() {
        return openNotes;
    }

    /** False = this workspace is only in memory. */
    boolean savedOnDisk() {
        return !(e.storage instanceof MemoryStorage);
    }

    private volatile java.util.function.Supplier<Storage> rescueTarget;

    /** V_16.13 (P2): makes the empty workspace that takes what could not be saved, when JCrawl closes or opens another one. */
    void setRescue(java.util.function.Supplier<Storage> target) {
        rescueTarget = target;
    }

    /** Null = nothing had to be rescued. */
    String rescue() {
        java.util.function.Supplier<Storage> target = rescueTarget;
        boolean onlyInMemory = e.storage instanceof MemoryStorage && !e.allGroups().isEmpty();
        if (target == null || moved || !unsaved() && !onlyInMemory) {
            return null;
        }
        String line;
        try {
            Storage to = target.get();
            copyTo(to);
            to.close();
            line = "Phần chưa lưu được của workspace " + e.workspaceName() + " đã ghi thành bản riêng: " + to.location();
        } catch (RuntimeException x) {
            line = "Không ghi được phần chưa lưu của workspace " + e.workspaceName() + ": " + x;
        }
        e.bridge.err(Text.EXT_NAME + ": " + line);
        e.log(line, null);
        return line;
    }

    /** Something is not on disk because saving is on hold or keeps failing. */
    boolean unsaved() {
        synchronized (e) {
            return (saveHold != null || saveError != null) && (!e.dirtyGroups.isEmpty() || !e.deletedGids.isEmpty() || e.stateDirty
                    || e.storage.heldMessages());
        }
    }

    /**
     * Goes on saving into the open folder. After {@link SaveHold.Kind#UNREADABLE} the tree made again from the APIs becomes the
     * state (the broken file is kept beside it). Refused (false) while somebody else has the folder or changed it.
     */
    boolean resumeSaving() {
        synchronized (lock) {
            SaveHold h = saveHold;
            Storage st = e.storage;
            if (h == null) {
                return true;
            }
            if (h.kind() == SaveHold.Kind.CHANGED) {
                return false;
            }
            if (h.kind() == SaveHold.Kind.LOCKED && st.attach() != null) {
                return false;
            }
            SaveHold now = h.kind() == SaveHold.Kind.UNREADABLE ? null : st.check();
            if (now != null) {
                saveHold = now;
                e.changes.status();
                return false;
            }
            st.hold(false);
            synchronized (e) {
                saveHold = null;
                e.stateDirty = true;
            }
            e.log("Lưu workspace trở lại bình thường.", null);
            e.changes.status();
        }
        return flush();
    }

    /**
     * Writes the whole workspace as it is in memory now into an empty one: every API with its messages, and the state.
     * Slow: never on the EDT.
     */
    void copyTo(Storage target) {
        List<ApiGroup> all = e.allGroups();
        for (ApiGroup g : all) {
            GroupCodec.files(g).forEach((name, blob) -> {
                byte[] data;
                try {
                    data = Blob.bytesOf(blob);
                } catch (RuntimeException x) {
                    data = null;                             // its file is not there any more
                }
                if (data != null) {
                    target.put(g.gid(), name, data);
                }
            });
        }
        target.saveGroups(all, GroupCodec::toJson);
        String state;
        synchronized (e) {
            state = e.stateJson();
        }
        target.saveState(state);
        target.saved(saveNo);
    }

    /**
     * The number of a new API. V_16.13: never one whose folder still holds something: a deleted API that was not cleaned up
     * yet (numbers start again after "Xóa toàn bộ") is cleaned up first, one used by another JCrawl is passed over.
     */
    int newGid() {
        SaveHold h = saveHold == null ? e.storage.check() : null;
        if (h != null) {
            hold(e.storage, h);
        }
        while (true) {
            int gid;
            boolean old;
            synchronized (e) {
                gid = e.nextGid++;
                e.stateDirty = true;
                old = e.deletedGids.contains(gid) || deleting.contains(gid);
            }
            if (old) {
                synchronized (lock) {
                    boolean mine;
                    synchronized (e) {
                        mine = saveHold == null && e.deletedGids.remove(gid);
                    }
                    if (mine) {
                        e.storage.deleteGroup(gid);
                    }
                }
            }
            if (e.storage.reserve(gid)) {
                return gid;
            }
        }
    }

    void flushQuietly() {
        try {
            flush();
        } catch (RuntimeException x) {
            Throwable c = x.getCause() != null ? x.getCause() : x;
            String why = c.getClass().getSimpleName() + (c.getMessage() == null ? "" : ": " + c.getMessage());
            if (saveError == null) {
                e.bridge.err(Text.EXT_NAME + ": không lưu được workspace: " + x);
                e.log("Chưa lưu được workspace (" + why + "). Dữ liệu vẫn ở trong bộ nhớ, JCrawl thử lại mỗi 2 giây.", null);
                e.changes.status();
            }
            saveError = why;
        }
    }

    /**
     * V_16.13 (P2): goes on in the empty workspace {@code target} with everything as it is in memory, because the open one cannot
     * be saved. Slow: never on the EDT.
     */
    void moveTo(Storage target) {
        betweenCaptures(() -> {
            synchronized (lock) {
                synchronized (e) {
                    e.removals().drop();
                    e.dirtyGroups.clear();
                    e.deletedGids.clear();
                    e.stateDirty = false;
                }
                copyTo(target);
                List<ApiGroup> late;                         // edited while the copy was written
                String state;
                synchronized (e) {
                    late = new ArrayList<>(e.dirtyGroups);
                    state = e.stateJson();
                    moved = true;
                }
                target.saveGroups(late, GroupCodec::toJson);
                target.saveState(state);
                try {
                    e.openNow(target);
                } finally {
                    moved = false;
                }
            }
        });
    }

    /** What {@link #still} runs while nothing is written in the folder of the open workspace. */
    interface Job<T> {
        T run(java.nio.file.Path dir) throws java.io.IOException;
    }

    /**
     * V_16.13 (P3): runs {@code job} while the open workspace is wholly on disk and nothing writes in it (captures wait in
     * their queue). With {@code reopen} the job replaced files of the folder: it is read again from disk. Never on the EDT.
     *
     * @throws IllegalStateException the workspace is only in memory, or could not be saved
     */
    <T> T still(Job<T> job, java.util.function.Supplier<Storage> reopen) {
        Object[] out = new Object[1];
        betweenCaptures(() -> {
            synchronized (lock) {
                if (!savedOnDisk()) {
                    throw new IllegalStateException("Workspace này chỉ có trong bộ nhớ, chưa lưu ra ổ đĩa.");
                }
                e.removals().expire(true);
                if (!flush()) {
                    throw new IllegalStateException("Workspace đang ngừng lưu (" + saveHold.reason() + ") Xử lý việc đó trước.");
                }
                Storage st = e.storage;
                try {
                    out[0] = job.run(java.nio.file.Path.of(st.location()));
                } catch (java.io.IOException x) {
                    throw new java.io.UncheckedIOException(x);
                }
                if (reopen != null && out[0] != null) {
                    st.leave();
                    e.openNow(reopen.get());
                }
            }
        });
        @SuppressWarnings("unchecked")
        T t = (T) out[0];
        return t;
    }

    /** True while {@link #moveTo} opens the copy: what was not saved is in it already. */
    private volatile boolean moved;

    /** Captures are handled one by one on their own thread: running there means none of them ends up half in each workspace. */
    void betweenCaptures(Runnable job) {
        if (e.closed || Thread.currentThread().getName().startsWith("JCrawl-capture")) {
            job.run();
            return;
        }
        java.util.concurrent.Future<?> f;
        try {
            f = e.captureExec.submit(job);
        } catch (java.util.concurrent.RejectedExecutionException x) {
            job.run();
            return;
        }
        boolean interrupted = false;
        while (true) {
            try {
                f.get();
                break;
            } catch (InterruptedException x) {
                interrupted = true;
            } catch (java.util.concurrent.CancellationException x) {
                break;
            } catch (java.util.concurrent.ExecutionException x) {
                if (x.getCause() instanceof RuntimeException r) {
                    throw r;
                }
                throw new IllegalStateException(x.getCause());
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Compares the folder with what the last save wrote down, on its own thread (a big workspace takes a while). */
    void verify(Storage st, long stateSave) {
        Runnable job = () -> {
            List<String> missing = st.verify(stateSave, () -> e.closed || st != e.storage);
            if (missing.isEmpty() || e.closed || st != e.storage) {
                return;
            }
            List<String> all = new ArrayList<>(openNotes);
            all.addAll(missing);
            openNotes = List.copyOf(all);
            for (String n : missing) {
                e.log(n, null);
            }
            e.changes.status();
        };
        Thread t = new Thread(job, "JCrawl-verify");
        t.setDaemon(true);
        verifier = t;
        t.start();
    }

    private volatile Thread verifier;

    /** Waits for the folder check that {@link #verify} started (JCrawl is closing). */
    void stop() {
        Thread v = verifier;
        if (v != null && v != Thread.currentThread()) {
            try {
                v.join(2_000L);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
