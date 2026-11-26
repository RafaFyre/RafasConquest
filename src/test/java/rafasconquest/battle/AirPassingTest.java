package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AirPassingTest {
    private static AirPassing.Flier ship(int id, double x, double vx, double bottom) {
        return new AirPassing.Flier(id, x, 0, vx, 0, bottom, bottom + 10, 15);
    }

    @Test
    void headOnShipsAgreeOneOverOneUnderAndNeitherBacks() {
        AirPassing passing = new AirPassing();
        AirPassing.Flier a = ship(1, 0, 10, 102), b = ship(2, 100, -10, 100);
        AirPassing.Way wa = passing.pass(a, 10, 0, 3, List.of(b), 0);
        AirPassing.Way wb = passing.pass(b, -10, 0, 3, List.of(a), 0);
        assertEquals(b.top() + AirPassing.ABOVE, wa.low(), 1e-9); // the higher goes over
        assertEquals(a.bottom() - AirPassing.ABOVE - 10, wb.high(), 1e-9); // the other under
        assertTrue(wa.vx() >= 0 && wb.vx() <= 0, "never backs away");
    }

    @Test
    void levelShipsSplitByIdTheSameWayFromBothSides() {
        AirPassing passing = new AirPassing();
        AirPassing.Flier a = ship(7, 0, 0, 100), b = ship(3, 5, 0, 100);
        assertEquals(7, passing.over(a, b, 0));
        assertEquals(7, passing.over(b, a, 0));
    }

    @Test
    void theMiddleOfAStackIsBoxedAndHolds() {
        AirPassing passing = new AirPassing();
        AirPassing.Flier top = ship(1, 5, 0, 112), mid = ship(2, 0, 10, 100), low = ship(3, 5, 0, 88);
        AirPassing.Way w = passing.pass(mid, 10, 0, 3, List.of(top, low), 0);
        assertEquals(w.low(), w.high(), 1e-9);
        assertEquals(0, w.vx(), 1e-9); // stops closing on both while they open the gap
    }

    @Test
    void shipsPassingClearAbeamAgreeNothing() {
        AirPassing passing = new AirPassing();
        AirPassing.Flier a = ship(1, 0, 10, 100), far = new AirPassing.Flier(2, 0, 200, 0, 0, 100, 110, 15);
        AirPassing.Way w = passing.pass(a, 10, 0, 3, List.of(far), 0);
        assertEquals(Double.NEGATIVE_INFINITY, w.low());
        assertEquals(Double.POSITIVE_INFINITY, w.high());
        assertEquals(10, w.vx(), 1e-9);
    }
}
