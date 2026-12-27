package themythofcrawl.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import themythofcrawl.core.Hierarchy;
import themythofcrawl.model.ApiGroup;
import themythofcrawl.core.SiteTraffic;

/** V_16.22: the list of the branches is made again after nearly every click: the number of APIs in them does not matter to it. */
class V1622KnownPathsTest {
    private static final String[] AT = {"Trang chủ", "Kho > Kệ", "kho > KỆ > Hộp", "Đơn hàng > Chi tiết > Lịch sử", " Kho  >  Kệ "};

    @Test
    void theyAreTheOnesOfEveryApiAsTheyWereSpeltFirst() {
        Engine e = V1614LinesTest.engine(new MemoryStorage());
        try {
            for (int i = 0; i < 40; i++) {
                e.setDestination(AT[i * 7 % AT.length]);
                V1614LinesTest.capture(e, SiteTraffic.sent("GET", "shop.test", "/api/a" + i + "/list", 200, null, "{}", null, Map.of(), ""));
            }
            List<ApiGroup> gs = e.groups();
            assertEquals(40, gs.size());
            List<String> raw = new ArrayList<>();
            e.branches().forEach(b -> raw.add(b.name()));
            gs.forEach(g -> raw.add(g.branch()));
            e.book().records().stream().filter(r -> r.place != null).forEach(r -> raw.add(r.place));
            Set<String> each = new TreeSet<>(Comparator.comparing(Hierarchy::key));
            raw.forEach(p -> each.addAll(Hierarchy.levels(p)));
            assertEquals(new ArrayList<>(each), new ArrayList<>(e.knownPaths()));
            assertTrue(e.knownPaths().contains("KHO > kệ"), "found however it is spelt");
        } finally {
            e.close();
        }
    }
}
