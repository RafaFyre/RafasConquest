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

    /** AP (2) breaks iron (5) but not obsidian (50); flak and bullets (1) break wood (2), not iron; bedrock (-1) never. */
    @Test
    void penetrationDecidesWhatBreaks() {
        assertTrue(RoundFlight.breaks(5, 2));
        assertFalse(RoundFlight.breaks(50, 2));
        assertTrue(RoundFlight.breaks(2, 1));
        assertFalse(RoundFlight.breaks(5, 1));
        assertFalse(RoundFlight.breaks(-1, 10));
    }

    /** A flak burst hurts fully at its middle, half at half its reach, nothing past it. */
    @Test
    void aBurstFadesToItsReach() {
        assertEquals(10, RoundFlight.burstDamage(10, 0), 1e-9);
        assertEquals(5, RoundFlight.burstDamage(10, RoundFlight.BURST_REACH / 2), 1e-9);
        assertEquals(0, RoundFlight.burstDamage(10, RoundFlight.BURST_REACH + 1), 1e-9);
    }
}
