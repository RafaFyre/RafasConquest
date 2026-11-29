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

    /** Top thrusters (blowing up) sit idle in a hover and fire as the ship is driven down; bottom ones are as before. */
    @Test
    void topThrustersFireOnlyWhenDrivenDown() {
        Vector3d up = new Vector3d(0, 1, 0);
        Vector3d hover = ThrustAim.forNozzle(up, ThrustAim.push(ZERO, ZERO, 0, 0, ZERO, new Vector3d()));
        assertEquals(0, ThrustAim.throttle(up, hover), 1e-9);
        Vector3d diving = ThrustAim.forNozzle(up, ThrustAim.push(new Vector3d(0, -5, 0), ZERO, 0, 0, ZERO, new Vector3d()));
        assertEquals(0.5 * ThrustAim.HOVER, ThrustAim.throttle(up, diving), 1e-9);
        Vector3d below = ThrustAim.forNozzle(DOWN, ThrustAim.push(ZERO, ZERO, 0, 0, ZERO, new Vector3d()));
        assertEquals(ThrustAim.HOVER, ThrustAim.throttle(DOWN, below), 1e-9);
    }

    /** Thrusters side by side blowing one way are one grid; one behind another, or blowing another way, is not. */
    @Test
    void sideBySideThrustersMakeOneGrid() {
        java.util.List<int[]> blocks = java.util.List.of(
                new int[]{0, 0, 0, 0, -1, 0, 0}, new int[]{1, 0, 0, 0, -1, 0, 0}, new int[]{0, 0, 1, 0, -1, 0, 0}, new int[]{1, 0, 1, 0, -1, 0, 0},
                new int[]{0, -1, 0, 0, -1, 0, 0}, // under the grid, blowing the same way: its own
                new int[]{2, 0, 0, 1, 0, 0, 5}); // beside it, blowing east: its own
        java.util.List<int[]> grids = ThrustAim.grids(blocks);
        assertEquals(3, grids.size());
        assertEquals(4, grids.get(0).length);
    }
}
