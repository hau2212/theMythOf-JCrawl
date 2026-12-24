package themythofcrawl;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import themythofcrawl.core.ActivityLog;

/**
 * V_16.17: the windows catch what goes wrong in a click so that Burp goes on, which hid a page that could not be drawn from its own test.
 * A test fails when a click or a thread of its own ended in an exception. Found by JUnit itself, see META-INF/services.
 */
public final class NoHiddenErrors implements BeforeEachCallback, AfterEachCallback {
    /** The test makes something fail on purpose. */
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Expected {
    }

    private static final List<String> THREADS = new CopyOnWriteArrayList<>();
    private List<ActivityLog.Event> was = List.of();

    @Override
    public void beforeEach(ExtensionContext c) {
        THREADS.clear();
        was = ActivityLog.errors(1000);
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> THREADS.add(t.getName() + ": " + stack(e)));
    }

    @Override
    public void afterEach(ExtensionContext c) {
        if (c.getRequiredTestMethod().isAnnotationPresent(Expected.class) || c.getExecutionException().isPresent()) {
            return;
        }
        List<String> bad = new java.util.ArrayList<>(THREADS);
        ActivityLog.errors(1000).stream().filter(e -> !was.contains(e)).filter(e -> e.text().startsWith("Lỗi khi bấm"))
                .filter(e -> !e.detail().startsWith("java.awt.HeadlessException"))        // a dialog came up, there is just no screen to put it on
                .forEach(e -> bad.add(e.text() + "\n" + e.detail()));
        if (!bad.isEmpty()) {
            throw new AssertionError("ended in an exception nobody was told of:\n" + String.join("\n", bad));
        }
    }

    private static String stack(Throwable e) {
        StringWriter w = new StringWriter();
        e.printStackTrace(new PrintWriter(w));
        return w.toString();
    }
}
