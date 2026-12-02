package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AirHelmTest {
    private static final AirCard SHIP = AirCard.AIRSHIP;

    @Test
    void fliesAtItsPaceAndClimbsNoFasterThanItCan() {
        double[] v = AirHelm.want(SHIP, 0, 100, 0, new double[]{300, 160, 400}, 60, 60);
        assertEquals(SHIP.speed, Math.hypot(v[0], v[2]), 1e-9);
        assertEquals(0.6, v[0] / Math.hypot(v[0], v[2]), 1e-9, "along the line to the goal");
        assertEquals(SHIP.climb, v[1], 1e-9);
    }

    @Test
    void leansDownTheWayItsThrustPushesAndNoFurther() {
        double[] lean = {0, 0};
        for (int i = 0; i < 200; i++) { // speeding up along +x at 18 b/s², a corvette's thrust
            lean = AirHelm.lean(lean, new double[]{0, 0, 0}, new double[]{18 / 20.0, 0, 0}, 1 / 20.0);
        }
        assertEquals(-AirHelm.MOST_LEAN, lean[0], 1e-6, "deck falls toward +x (nose down), capped");
        assertEquals(0, lean[1], 1e-9);
        double[] eased = AirHelm.lean(lean, new double[]{1, 0, 1}, new double[]{1, 0, 1}, 1 / 20.0);
        assertTrue(eased[0] > lean[0] && eased[0] < 0, "eases back toward level once the thrust stops");
        double[] turning = AirHelm.lean(new double[]{0, 0}, new double[]{0, 0, 10}, new double[]{-0.2, 0, 10}, 1 / 20.0);
        assertTrue(turning[0] > 0, "turning toward -x, it lists toward -x");
    }

    @Test
    void easesInAndHoversAtTheGoal() {
        double[] near = AirHelm.want(SHIP, 0, 120, 0, new double[]{4, 120, 0}, 60, 60);
        assertEquals(2, near[0], 1e-9, "slows as it comes in");
        double[] there = AirHelm.want(SHIP, 4, 120, 0, new double[]{4, 120, 0}, 60, 60);
        assertEquals(0, Math.hypot(there[0], there[2]), 1e-9);
        assertEquals(0, there[1], 1e-9);
    }

    @Test
    void keepsClearOfRisingGroundAndUnderItsCeiling() {
        double[] hill = AirHelm.want(SHIP, 0, 100, 0, new double[]{500, 90, 0}, 70, 110);
        assertTrue(hill[1] > 0, "climbs for the hill ahead though the goal is lower");
        double[] high = AirHelm.want(SHIP, 0, SHIP.ceiling, 0, new double[]{0, SHIP.ceiling + 100, 0}, 60, 60);
        assertEquals(0, high[1], 1e-9, "never above its ceiling");
        double[] hover = AirHelm.want(SHIP, 0, 75, 0, null, 70, 70);
        assertTrue(hover[1] > 0, "hovering too low, it rises to its clearance");
    }

    @Test
    void aBroadsideCirclesItsFoeWithOneSideIn() {
        AirCard ship = AirCard.LARGE_BROADSIDE;
        double r = ship.gunRange * AirHelm.CIRCLE_AT;
        for (int side : new int[]{1, -1}) {
            double[] v = AirHelm.circle(ship, r, 0, 0, 0, side);
            assertEquals(ship.speed, Math.hypot(v[0], v[1]), 1e-9, "on its circle, at its pace");
            assertEquals(0, v[0], 1e-9, "along the circle, neither in nor out");
            assertEquals(side, AirHelm.sideOf(r, 0, v[0], v[1], 0, 0), "the foe stays on the side it chose");
        }
        double[] far = AirHelm.circle(ship, r * 3, 0, 0, 0, 1);
        assertTrue(far[0] < 0, "drawn in from too far out");
        double[] close = AirHelm.circle(ship, r / 3, 0, 0, 0, 1);
        assertTrue(close[0] > 0, "out from too near");
    }

    @Test
    void aLevititeHullCarriesItsMomentumButABalloonShipDoesNot() {
        AirCard corvette = AirCard.LEVITITE_LIGHTNING;
        assertTrue(corvette.levitite() && corvette.accel > 0);
        double[] took = AirHelm.steer(corvette, new double[]{0, 0, 0}, new double[]{30, 0, 0}, 1 / 20.0);
        assertEquals(corvette.accel / 20, took[0], 1e-9, "only accel × dt faster in one tick");
        double[] at = AirHelm.steer(SHIP, new double[]{0, 0, 0}, new double[]{30, 0, 0}, 1 / 20.0);
        assertEquals(30, at[0], 1e-9);
    }

    @Test
    void itFightsFromTheFoesWeakerSide() {
        AirCard corvette = AirCard.LEVITITE_LIGHTNING;
        // The frigate's top is thin: come over it. The cruiser's belly is thin: come under it.
        assertEquals(200 + corvette.duelGap, AirHelm.duelHeight(corvette, AirCard.LEVITITE_KARVEL, 200), 1e-9);
        assertEquals(200 - corvette.duelGap, AirHelm.duelHeight(corvette, AirCard.LEVITITE_CRUISER, 200), 1e-9);
        assertEquals(200, AirHelm.duelHeight(SHIP, AirCard.LEVITITE_CRUISER, 200), 1e-9, "a balloon ship keeps its foe's height");
    }
}
