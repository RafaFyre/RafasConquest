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
}
