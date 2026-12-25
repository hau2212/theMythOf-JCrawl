package themythofcrawl.core;

import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** V_16.21: tries a pattern on the paths that are there, within a limited time. A pattern that takes too long here would hold up the Proxy as well. */
public final class PatternTry {
    /** {@code slow}: it was not ready in time, then the numbers say nothing. */
    public record Result(int hits, int of, boolean slow) {
    }

    private PatternTry() {
    }

    /** Null when the pattern is not one. An empty pattern lets every path through, as in the capture. */
    public static Result on(String pattern, List<String> paths, long millis) {
        if (pattern == null || pattern.isBlank()) {
            return new Result(paths.size(), paths.size(), false);
        }
        long until = System.nanoTime() + millis * 1_000_000L;
        int n = 0;
        try {
            Pattern p = Pattern.compile(pattern);
            for (String s : paths) {
                if (p.matcher(new Timed(Text.stripQuery(s), until)).find()) {
                    n++;
                }
            }
            return new Result(n, paths.size(), false);
        } catch (PatternSyntaxException e) {
            return null;
        } catch (TooLong | StackOverflowError e) {
            return new Result(n, paths.size(), true);
        }
    }

    private static final class TooLong extends RuntimeException {
        private static final long serialVersionUID = 1L;

        TooLong() {
            super(null, null, false, false);
        }
    }

    /** The matcher asks for every character through here, so it can be stopped. */
    private static final class Timed implements CharSequence {
        private final CharSequence of;
        private final long until;
        private int asked;

        Timed(CharSequence of, long until) {
            this.of = of;
            this.until = until;
        }

        @Override
        public char charAt(int i) {
            if ((++asked & 1023) == 0 && System.nanoTime() > until) {
                throw new TooLong();
            }
            return of.charAt(i);
        }

        @Override
        public int length() {
            return of.length();
        }

        @Override
        public CharSequence subSequence(int a, int b) {
            return new Timed(of.subSequence(a, b), until);
        }

        @Override
        public String toString() {
            return of.toString();
        }
    }
}
