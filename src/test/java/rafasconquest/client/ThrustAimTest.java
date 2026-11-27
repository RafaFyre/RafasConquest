package rafasconquest.client;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThrustAimTest {
    private static final Vector3d DOWN = new Vector3d(0, -1, 0), EAST = new Vector3d(1, 0, 0), ZERO = new Vector3d();

    @Test
    void hoveringBottomThrustersBurnStraightDownAtHover() {
        Vector3d push = ThrustAim.push(ZERO, ZERO, 0, 0, ZERO, new Vector3d());
        Vector3d aim = ThrustAim.aim(DOWN, push, new Vector3d());
        assertEquals(-1, aim.y, 1e-9);
        assertEquals(ThrustAim.HOVER, ThrustAim.throttle(DOWN, push), 1e-9);
        assertEquals(0, ThrustAim.throttle(EAST, push), 1e-9); // a side thruster idles
    }

    @Test
    void speedingNorthLeansThePillarsBackSouthWithinTheGimbal() {
        // North is -z: a hard push north tilts the exhaust south (+z), no further than the gimbal.
        Vector3d push = ThrustAim.push(new Vector3d(0, 0, -40), ZERO, 0, 0, ZERO, new Vector3d());
        Vector3d aim = ThrustAim.aim(DOWN, push, new Vector3d());
        assertTrue(aim.z > 0);
        assertEquals(ThrustAim.MAX_GIMBAL, Math.acos(aim.dot(DOWN)), 1e-6);
        assertEquals(1, aim.length(), 1e-9);
    }

    @Test
    void aSideThrusterFiresOnlyWhenThePushIsItsWay() {
        Vector3d west = ThrustAim.push(new Vector3d(-5, 0, 0), ZERO, 0, 0, ZERO, new Vector3d());
        assertTrue(ThrustAim.throttle(EAST, west) > 0.3); // blowing east pushes the ship west
        Vector3d east = ThrustAim.push(new Vector3d(5, 0, 0), ZERO, 0, 0, ZERO, new Vector3d());
        assertEquals(0, ThrustAim.throttle(EAST, east), 1e-9);
    }

    @Test
    void turningSetsOppositeCornersAgainstEachOther() {
        Vector3d bow = ThrustAim.push(ZERO, ZERO, 0, 1, new Vector3d(0, 0, 10), new Vector3d());
        Vector3d stern = ThrustAim.push(ZERO, ZERO, 0, 1, new Vector3d(0, 0, -10), new Vector3d());
        assertTrue(bow.x * stern.x < 0);
    }
}
