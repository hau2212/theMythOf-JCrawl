package themythofcrawl.ui.kit;

import java.util.ArrayList;
import java.util.List;

/** What stands on a {@link PathLine} at the width it has now, for the tests of the bars. */
public final class BarAccess {
    private BarAccess() {
    }

    public static List<String> words(PathLine p) {
        List<String> out = new ArrayList<>();
        p.bits(p.getWidth()).forEach(b -> out.add(b.text()));
        return out;
    }

    public static boolean inside(PathLine p) {
        return p.bits(p.getWidth()).stream().allMatch(b -> b.x() >= 0 && b.x() + b.w() <= p.getWidth());
    }
}
