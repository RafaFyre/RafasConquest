package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static rafasconquest.battle.LevititeHelm.*;

class LevititeHelmTest {
    private static final AirCard SHIP = AirCard.LEVITITE_LIGHTNING;

    @Test
    void forwardFliesAlongTheBowAndTheBurnerIsFaster() {
        Engine e = new Engine();
        double[] v = want(SHIP, 0, FORWARD, e);
        assertEquals(SHIP.speed, v[2], 1e-9);
        assertEquals(0, v[0], 1e-9);
        double[] fast = want(SHIP, Math.PI / 2, FORWARD | BURNER, e);
        assertEquals(SHIP.speed * BURNER_SPEED, fast[0], 1e-9, "bow to +x");
        assertEquals(SHIP.climb, want(SHIP, 0, UP, e)[1], 1e-9);
        assertTrue(want(SHIP, 0, LEFT, e)[3] > 0 && want(SHIP, 0, RIGHT, e)[3] < 0);
    }

    @Test
    void captainModeSlidesSidewaysWithoutTurning() {
        Engine e = new Engine();
        double[] left = want(SHIP, 0, SLIDE_LEFT, e);
        assertEquals(SHIP.speed, left[0], 1e-9, "bow +z: its left is +x");
        assertEquals(0, left[2], 1e-9);
        assertEquals(0, left[3], 1e-9);
        double[] right = want(SHIP, Math.PI / 2, SLIDE_RIGHT, e);
        assertEquals(SHIP.speed, right[2], 1e-9, "bow +x: its right is +z");
    }

    @Test
    void theBurnerOverheatsAndCutsTheEnginesUntilCooledOrSuppressed() {
        Engine e = new Engine();
        double t = 0;
        while (e.running() && t < 30) {
            e.tick(0.05, true);
            t += 0.05;
        }
        assertFalse(e.running(), "overheated");
        assertEquals(1 / HEAT_UP, t, 0.1);
        assertEquals(0, want(SHIP, 0, FORWARD | BURNER, e)[2], 1e-9, "only drifting while cut out");
        assertTrue(e.suppress());
        assertTrue(e.running());
        assertEquals(CHARGES - 1, e.charges);
        for (int i = 0; i < CHARGES; i++) {
            e.suppress();
        }
        assertFalse(e.suppress(), "no charges left");
    }

    @Test
    void cutOutEnginesComeBackAfterTheirTime() {
        Engine e = new Engine();
        e.heat = 0.999;
        e.tick(0.05, true);
        assertFalse(e.running());
        for (int i = 0; i < CUTOFF * 20 + 1; i++) {
            e.tick(0.05, true);
        }
        assertTrue(e.running());
    }
}
