package themythofcrawl;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

/** Tests run in several JVMs at once: each one gets its own recent-workspaces file. */
public final class TestJvm implements LauncherSessionListener {
    @Override
    public void launcherSessionOpened(LauncherSession session) {
        String f = System.getProperty("jcrawl.recentFile");
        String worker = System.getProperty("org.gradle.test.worker");
        if (f != null && worker != null && !f.endsWith("-" + worker + ".txt")) {
            System.setProperty("jcrawl.recentFile", f.replaceAll("\\.txt$", "") + "-" + worker + ".txt");
        }
    }
}
