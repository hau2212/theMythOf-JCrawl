package themythofcrawl.carry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import themythofcrawl.carry.TwoMachines.Side;

/** V_16.24: branches that are pinned on two machines. */
class V1624PinCarryTest {
    private static Side parent(Path tmp) {
        Side p = new Side(tmp.resolve("cha"), TwoMachines.PC);
        for (String b : List.of("Kho", "Đơn", "Đơn > Chi tiết", "Khách")) {
            p.e.setDestination(b);
            p.get("/api/" + p.e.groups().size());
        }
        return p;
    }

    private static void back(Side p, Side c, Path tmp, String name) throws IOException {
        try (Pack.Opened b = TwoMachines.giveBack(c, tmp, name, false)) {
            assertNotNull(b, name);
            p.merge(b);
            TwoMachines.sound(p);
        }
    }

    @Test
    void bothMachinesPinnedSomething(@TempDir Path tmp) throws IOException {
        try (Side p = parent(tmp)) {
            List.of("Kho", "Đơn").forEach(p.e.pins()::pin);
            try (Side c = new Side(TwoMachines.carry(p, tmp, "con"), TwoMachines.LAPTOP)) {
                assertEquals(List.of("Kho", "Đơn"), c.e.pins().all(), "carried along");
                c.e.pins().unpin("Kho");
                c.e.pins().pin("Khách");
                p.e.pins().pin("Đơn > Chi tiết");
                back(p, c, tmp, "ve");
                assertEquals(List.of("Đơn", "Đơn > Chi tiết", "Khách"), p.e.pins().all());
                p.undo();
                assertEquals(List.of("Kho", "Đơn", "Đơn > Chi tiết"), p.e.pins().all());
            }
        }
    }

    @Test
    void onlyTheOtherOneChangedTheOrder(@TempDir Path tmp) throws IOException {
        try (Side p = parent(tmp)) {
            List.of("Kho", "Đơn", "Khách").forEach(p.e.pins()::pin);
            try (Side c = new Side(TwoMachines.carry(p, tmp, "con"), TwoMachines.LAPTOP)) {
                c.e.pins().move("Khách", "Kho");
                c.e.edits().rename("Đơn", "Đơn hàng");
                back(p, c, tmp, "ve");
                assertEquals(List.of("Khách", "Kho", "Đơn hàng"), p.e.pins().all(), "the new name as well");
            }
        }
    }

    @Test
    void aBranchThatIsCalledSomethingElseHereByNow(@TempDir Path tmp) throws IOException {
        try (Side p = parent(tmp)) {
            try (Side c = new Side(TwoMachines.carry(p, tmp, "con"), TwoMachines.LAPTOP)) {
                p.e.edits().rename("Đơn", "Đơn hàng");
                c.e.pins().pin("Đơn > Chi tiết");
                back(p, c, tmp, "ve");
                assertEquals(List.of("Đơn hàng > Chi tiết"), p.e.pins().all());
            }
        }
    }

    @Test
    void aPartTellsNothingAboutTheRest(@TempDir Path tmp) throws IOException {
        try (Side p = parent(tmp)) {
            List.of("Kho", "Đơn").forEach(p.e.pins()::pin);
            Path cd = V1616PartTest.carry(p, tmp, "con", V1616PartTest.branches("Kho"));
            try (Side c = new Side(cd, TwoMachines.LAPTOP)) {
                assertEquals(List.of("Kho"), c.e.pins().all());
                assertNull(TwoMachines.giveBack(c, tmp, "khong", false), "opened and closed: nothing to give back");
                c.e.pins().unpin("Kho");
                c.get("/api/moi");
                back(p, c, tmp, "ve");
                assertEquals(List.of("Đơn"), p.e.pins().all(), "the one the other machine never saw stays");
            }
        }
    }
}
