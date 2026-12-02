package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParkedFightersTest {
    private static Sky carrierWithFighter(double launch) {
        Sky sky = new Sky(6, 0, 0);
        double y = Sky.altitude(64, true);
        int carrier = sky.add(0, AirCard.LEVITITE_CARRIER, -900, y, 0, 1, 0);
        int fighter = sky.add(0, AirCard.FIGHTER, -900, y + 7, 6, 1, 0);
        sky.add(1, AirCard.LEVITITE_LIGHTNING, 900, y, 0, -1, 0);
        sky.park(fighter, carrier, launch);
        sky.formUp();
        return sky;
    }

    /** Parked, it rides its carrier's deck, the same place on it, until its launch; then it flies off on its own. */
    @Test
    void aParkedFighterRidesItsCarrierUntilItLaunches() {
        Sky sky = carrierWithFighter(3);
        for (int t = 0; t < 10; t++) { // 2.5 s
            sky.step(0.25);
            assertEquals(sky.x(0), sky.x(1), 1e-9);
            assertEquals(sky.y(0) + 7, sky.y(1), 1e-9);
            assertEquals(0, sky.parkedOn(1));
        }
        for (int t = 0; t < 8; t++) {
            sky.step(0.25);
        }
        assertEquals(-1, sky.parkedOn(1), "launched");
        assertTrue(Math.abs(sky.x(1) - sky.x(0)) > 50, "flown off its deck");
    }

    /** A carrier shot down with its fighters still aboard takes them with it. */
    @Test
    void aCarrierLostTakesItsParkedFighters() {
        Sky sky = carrierWithFighter(100);
        sky.down(0);
        sky.step(0.25);
        assertTrue(!sky.inFight(1), "lost with its carrier");
    }
}
