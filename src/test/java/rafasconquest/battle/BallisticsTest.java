package rafasconquest.battle;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BallisticsTest {
    private static final Ballistics.Shell NO_DRAG = new Ballistics.Shell(4, -0.05, 0, false);
    private static final Ballistics.Shell SHELL = new Ballistics.Shell(4, -0.05, 0.01, false);
    private static final Ballistics.Shell QUADRATIC = new Ballistics.Shell(4, -0.05, 0.002, true);
    private static final Vector3d STILL = new Vector3d();

    @Test
    void withoutDragTheLowShotIsTheTextbookOne() {
        double v = 4, g = 0.05, x = 150, y = 10;
        double textbook = Math.toDegrees(Math.atan((v * v - Math.sqrt(v * v * v * v - g * (g * x * x + 2 * y * v * v))) / (g * x)));
        List<Double> found = Ballistics.elevations(NO_DRAG, x, y);
        assertEquals(2, found.size(), "a low shot and a lob: " + found);
        assertEquals(textbook, found.get(0), 0.3);
    }

    @Test
    void bothShotsLandWithDrag() {
        for (Ballistics.Shell s : List.of(SHELL, QUADRATIC)) {
            for (boolean lob : new boolean[]{false, true}) {
                Vector3d muzzle = new Vector3d(0, 70, 0), target = new Vector3d(120, 64, -90);
                Ballistics.Solution aim = Ballistics.aim(s, muzzle, STILL, target, STILL, lob);
                assertNotNull(aim, (lob ? "lob" : "low") + " with " + s);
                double miss = Ballistics.closest(s, muzzle, new Vector3d(aim.bore()).mul(s.speed()), target, STILL)[4];
                assertTrue(miss < 0.5, (lob ? "lob" : "low") + " with " + s + " missed by " + miss);
            }
        }
    }

    @Test
    void outOfRangeHasNoShot() {
        assertTrue(Ballistics.elevations(SHELL, 5000, 0).isEmpty());
        assertEquals(null, Ballistics.aim(SHELL, new Vector3d(), STILL, new Vector3d(5000, 0, 0), STILL, false));
    }

    /** Past its reach a gun is laid to throw farthest: 45° with no drag, lower with it, and never on the flat line. */
    @Test
    void outOfRangeIsLaidToThrowFarthest() {
        assertEquals(45, Ballistics.farthest(NO_DRAG, 0), 1);
        double dragged = Ballistics.farthest(SHELL, 0);
        assertTrue(dragged > 5 && dragged < 45, "with drag: " + dragged);
    }

    @Test
    void leadsAMovingTargetFromAMovingShip() {
        Vector3d muzzle = new Vector3d(0, 80, 0), gun = new Vector3d(0.3, 0, 0.1); // a ship under way, 6 blocks a second
        Vector3d target = new Vector3d(-60, 75, 140), crossing = new Vector3d(0.4, 0, -0.15);
        Ballistics.Solution aim = Ballistics.aim(SHELL, muzzle, gun, target, crossing, false);
        assertNotNull(aim);
        double miss = Ballistics.closest(SHELL, muzzle, new Vector3d(aim.bore()).mul(SHELL.speed()).add(gun), target, crossing)[4];
        assertTrue(miss < 0.5, "missed the crossing target by " + miss);
        // Fired as if all were still, it misses by a lot.
        Ballistics.Solution naive = Ballistics.aim(SHELL, muzzle, STILL, target, STILL, false);
        double naiveMiss = Ballistics.closest(SHELL, muzzle, new Vector3d(naive.bore()).mul(SHELL.speed()).add(gun), target, crossing)[4];
        assertTrue(naiveMiss > 5, "unled shot should miss, missed by only " + naiveMiss);
    }

    @Test
    void aRollingShipStillLaysTheBoreWhereTheWorldWantsIt() {
        Vector3d bore = new Vector3d(0.6, 0.3, -0.74).normalize();
        for (double roll : new double[]{0, 15, 30}) {
            Quaterniond ship = new Quaterniond().rotationY(Math.toRadians(40)).rotateZ(Math.toRadians(roll)).rotateX(Math.toRadians(roll / 2));
            float[] lay = Ballistics.mountAngles(ship, bore);
            Vector3d back = Ballistics.mountBore(ship, lay[0], lay[1]);
            assertTrue(back.distance(bore) < 1e-4, "roll " + roll + ": laid along " + back + ", wanted " + bore);
        }
    }

    @Test
    void aTurretKnowsHowFarToTurnOnATiltedHull() {
        for (double roll : new double[]{0, 20}) {
            Quaterniond turret = new Quaterniond().rotationY(Math.toRadians(70)).rotateZ(Math.toRadians(roll));
            // Its gun laid at yaw 90 in it, wanted 30 degrees round its own up, pitched up a little.
            Quaterniond turned = new Quaterniond(turret).rotateY(Math.toRadians(30));
            Vector3d bore = Ballistics.mountBore(turned, 90, 12);
            assertEquals(30, Math.toDegrees(Ballistics.turretError(turret, 90, bore)), 1e-6, "roll " + roll);
            assertEquals(-30, Math.toDegrees(Ballistics.turretError(turned, 90, Ballistics.mountBore(turret, 90, 0))), 1e-6);
        }
    }

    @Test
    void aSponsonHoldsItsTurnWhenAimedStraightOutOfItsSide() {
        // A Sponson's up lies out of the hull's side (+x): an aim just either side of it would flip the turret half round.
        Quaterniond sponson = new Quaterniond().rotationTo(0, 1, 0, 1, 0, 0);
        assertEquals(0, Ballistics.turretError(sponson, 90, new Vector3d(1, 0.02, 0.03)), 1e-9);
        assertEquals(0, Ballistics.turretError(sponson, 90, new Vector3d(1, -0.02, -0.03)), 1e-9);
        // Well off its side it turns as any turret does.
        Quaterniond turned = new Quaterniond(sponson).rotateY(Math.toRadians(40));
        assertEquals(40, Math.toDegrees(Ballistics.turretError(sponson, 90, Ballistics.mountBore(turned, 90, 50))), 1e-6);
    }

    @Test
    void yawFollowsBigCannonsCount() {
        // Due east (+x) is 270, due south (+z) 0, as Create: Radars lays Big Cannons' mounts.
        assertEquals(270, Ballistics.mountAngles(null, new Vector3d(1, 0, 0))[0], 1e-3);
        assertEquals(0, Ballistics.mountAngles(null, new Vector3d(0, 0, 1))[0], 1e-3);
        assertEquals(45, Ballistics.mountAngles(null, new Vector3d(0, 1, 1))[1], 1e-3);
    }
}
