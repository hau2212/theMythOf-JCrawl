package themythofcrawl.ui;

import java.awt.Image;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** V_16.18: small pictures for a table: asked for while it is painted, read one after another in the background. EDT. */
final class Thumbs {
    private static final int KEPT = 400, AT_ONCE = 12;

    private final MainPanel ui;
    private final Runnable come;
    private final int width, height;
    /** {@code null} value = it could not be read. */
    private final Map<String, Image> small = new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Image> e) {
            return size() > KEPT;
        }
    };
    private final Map<String, Supplier<byte[]>> wanted = new LinkedHashMap<>();
    private final Set<String> reading = new HashSet<>();

    /** @param come one or more are there now */
    Thumbs(MainPanel ui, int width, int height, Runnable come) {
        this.ui = ui;
        this.width = width;
        this.height = height;
        this.come = come;
    }

    /** Null = not there yet, or never; see {@link #lost}. */
    Image of(String key, Supplier<byte[]> read) {
        if (small.containsKey(key)) {
            return small.get(key);
        }
        if (!reading.contains(key)) {
            wanted.put(key, read);
            next();
        }
        return null;
    }

    boolean lost(String key) {
        return small.containsKey(key) && small.get(key) == null;
    }

    private void next() {
        if (!reading.isEmpty() || wanted.isEmpty()) {
            return;
        }
        Map<String, Supplier<byte[]>> now = new LinkedHashMap<>();
        List<String> last = new ArrayList<>(wanted.keySet());          // what was asked for last is what is looked at
        for (int i = last.size() - 1; i >= 0 && now.size() < AT_ONCE; i--) {
            now.put(last.get(i), wanted.remove(last.get(i)));
        }
        reading.addAll(now.keySet());
        ui.background("export-thumbs", () -> {
            Map<String, Image> got = new LinkedHashMap<>();
            now.forEach((k, r) -> {
                Image i;
                try {
                    i = QaPictures.shrink(QaPictures.decode(r.get()), width, height);
                } catch (RuntimeException | OutOfMemoryError e) {
                    i = null;
                }
                got.put(k, i);
            });
            return got;
        }, got -> {
            reading.clear();
            small.putAll(got);
            come.run();
            next();
        });
    }
}
