package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoundFlightTest {
    /** A tick: gravity first, then drag on all of it, then the move (as the client's tracer flies it, so both agree). */
    @Test
    void aTickIsGravityThenDragThenTheMove() {
        double[] r = {0, 100, 0, 6, 0, 0};
        RoundFlight.step(r, -0.025, 0.01);
        assertEquals(6 * 0.99, r[3], 1e-12);
        assertEquals(-0.025 * 0.99, r[4], 1e-12);
        assertEquals(6 * 0.99, r[0], 1e-12);
        assertEquals(100 - 0.025 * 0.99, r[1], 1e-12);
    }

    /** A jet's AP round (6 a tick on its jet's 18) flies its 1300 blocks well inside its tick cap: a dive's bursts from 1200 off arrive. */
    @Test
    void aFightersRoundReachesItsRangeBeforeItsCap() {
        double[] r = {0, 0, 0, 24, 0, 0};
        double flown = 0;
        int ticks = 0;
        while (flown <= RoundFlight.FIGHTER_REACH && ticks < RoundFlight.FIGHTER_LIFE) {
            double x = r[0], y = r[1], z = r[2];
            RoundFlight.step(r, -0.025, 0.01);
            flown += Math.sqrt((r[0] - x) * (r[0] - x) + (r[1] - y) * (r[1] - y) + (r[2] - z) * (r[2] - z));
            ticks++;
        }
        assertTrue(ticks < 100, "took " + ticks + " ticks");
    }

    /** AP (2) breaks iron (5) but not obsidian (50); flak and bullets (1) break wood (2), not iron; bedrock (-1) never. */
    @Test
    void penetrationDecidesWhatBreaks() {
        assertTrue(RoundFlight.breaks(5, 2));
        assertFalse(RoundFlight.breaks(50, 2));
        assertTrue(RoundFlight.breaks(2, 1));
        assertFalse(RoundFlight.breaks(5, 1));
        assertFalse(RoundFlight.breaks(-1, 10));
    }

    /** A launch worked out exactly lands its shot, flown tick by tick, on its mark: up, down, near and far; none past reach. */
    @Test
    void anExactLaunchLandsOnItsMark() {
        double fall = 0.05;
        double[][] marks = {{300, 0, 40}, {1500, -200, -900}, {60, 80, 10}, {2400, 50, 0}};
        for (double[] m : marks) {
            double speed = Math.max(4, Math.sqrt(Math.hypot(m[0], m[2]) * fall) * 1.6);
            double[] l = RoundFlight.launch(0, 0, 0, m[0], m[1], m[2], speed, fall);
            assertTrue(l != null, "out of reach: " + java.util.Arrays.toString(m));
            double[] r = {0, 0, 0, l[0], l[1], l[2]};
            int ticks = (int) Math.round(l[3]);
            for (int t = 0; t < ticks; t++) {
                step(r, -fall);
            }
            // within a tick's travel of the mark, as a step lands short or past
            double miss = Math.sqrt(Math.pow(r[0] - m[0], 2) + Math.pow(r[1] - m[1], 2) + Math.pow(r[2] - m[2], 2));
            assertTrue(miss <= speed, "missed by " + miss + " at " + java.util.Arrays.toString(m));
        }
        assertTrue(RoundFlight.launch(0, 0, 0, 5000, 0, 0, 4, fall) == null, "past its reach");
    }

    private static void step(double[] r, double gravity) {
        RoundFlight.step(r, gravity, 0);
    }

    /** A flak burst hurts fully at its middle, half at half its reach, nothing past it. */
    @Test
    void aBurstFadesToItsReach() {
        assertEquals(10, RoundFlight.burstDamage(10, 0), 1e-9);
        assertEquals(5, RoundFlight.burstDamage(10, RoundFlight.BURST_REACH / 2), 1e-9);
        assertEquals(0, RoundFlight.burstDamage(10, RoundFlight.BURST_REACH + 1), 1e-9);
    }

    /**
     * A captain's shot (AutoRounds.captainLaunch): launched half a tick's fall higher, a drag-free round flies tick for
     * tick where Ballistics, which lays the gun, has Big Cannons' shell fly.
     */
    @Test
    void aRoundRaisedHalfATicksFallFliesWhereBallisticsAims() {
        double g = -0.05;
        double[] r = {0, 0, 0, 12, 3 - g / 2, 9};
        double[] p = {0, 0, 0}, v = {12, 3, 9};
        Ballistics.Shell shell = new Ballistics.Shell(15, g, 0, false);
        for (int t = 0; t < 150; t++) {
            RoundFlight.step(r, g, 0);
            Ballistics.step(p, v, shell);
            assertEquals(p[0], r[0], 1e-9);
            assertEquals(p[1], r[1], 1e-9);
            assertEquals(p[2], r[2], 1e-9);
        }
    }

    /**
     * A captain's shot as AutoRounds.captainLaunch launches it: on Ballistics' solution from a moving ship, the ship's
     * motion added, half a tick's fall raised. Flown as a round, it meets a moving ship 1500 blocks off within a block.
     */
    @Test
    void aCaptainsShotOnItsSolutionMeetsAMovingShip() {
        double speed = 16, g = -0.05;
        org.joml.Vector3d muzzle = new org.joml.Vector3d(0, 300, 0), gun = new org.joml.Vector3d(0.6, 0, 0.3);
        org.joml.Vector3d target = new org.joml.Vector3d(1200, 340, 900), moving = new org.joml.Vector3d(-0.5, 0.05, 0.6);
        Ballistics.Solution s = Ballistics.aim(new Ballistics.Shell(speed, g, 0, false), muzzle, gun, target, moving, false);
        assertTrue(s != null);
        double[] r = {muzzle.x, muzzle.y, muzzle.z, s.bore().x * speed + gun.x, s.bore().y * speed + gun.y - g / 2, s.bore().z * speed + gun.z};
        double nearest = Double.MAX_VALUE;
        for (int t = 0; t < 300; t++) {
            double ax = r[0], ay = r[1], az = r[2];
            RoundFlight.step(r, g, 0);
            for (double k = 0; k <= 1; k += 0.01) { // along the tick: the shot moves 16 blocks in one
                double x = ax + (r[0] - ax) * k - (target.x + moving.x * (t + k)), y = ay + (r[1] - ay) * k - (target.y + moving.y * (t + k)),
                        z = az + (r[2] - az) * k - (target.z + moving.z * (t + k));
                nearest = Math.min(nearest, Math.sqrt(x * x + y * y + z * z));
            }
        }
        assertTrue(nearest < 1, "missed by " + nearest);
    }

    /** A round's stretch finds a marked ball within its slack, across cell edges and below zero; open sky finds nothing. */
    @Test
    void cellsFindWhatIsNearAPath() {
        RoundFlight.Cells cells = new RoundFlight.Cells(24);
        cells.mark(-100, 200, -100, 30); // a ship, its blocks 30 round
        assertTrue(cells.any(-150, 200, -100, -130, 200, -100)); // 30 off its middle: in its blocks
        assertTrue(cells.any(-160, 200, -100, -155, 200, -100)); // 55 off: in its slack
        assertFalse(cells.any(1000, 200, 1000, 1020, 200, 1000)); // far off
        assertFalse(cells.any(-100, 500, -100, -100, 520, -100)); // high above it
        cells.clear();
        assertFalse(cells.any(-150, 200, -100, -130, 200, -100));
    }
}
