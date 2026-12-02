package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SupportShipsTest {
    /** A missile boat holds well back of a gunship it fights, and fires its missiles at it. */
    @Test
    void aMissileBoatHoldsBackAndFires() {
        Sky sky = new Sky(4, 0, 0);
        double y = Sky.altitude(64, true);
        sky.add(0, AirCard.LEVITITE_MISSILE_BOAT, -100, y, 0, 1, 0);
        sky.add(1, AirCard.LEVITITE_LIGHTNING, 100, y, 0, -1, 0);
        sky.formUp();
        int fired = 0;
        for (int t = 0; t < 240 && !sky.over(); t++) {
            sky.step(0.25);
            fired = Math.max(fired, sky.missiles().size());
        }
        double d = Math.hypot(sky.x(0) - sky.x(1), sky.z(0) - sky.z(1));
        assertTrue(fired > 0, "missiles flew");
        assertTrue(sky.over() || d > 200, "held back of the gunship: " + d);
    }

    /** A missile chasing a fighter that outruns it burns out instead of chasing it for ever. */
    @Test
    void aMissileAfterAFasterFighterBurnsOut() {
        Sky sky = new Sky(5, 0, 0);
        double y = Sky.altitude(64, true);
        sky.add(0, AirCard.LEVITITE_MISSILE_BOAT, 0, y, 0, 1, 0);
        sky.add(1, AirCard.FIGHTER, 600, y, 0, 1, 0);
        sky.formUp();
        for (int t = 0; t < 400; t++) {
            sky.step(0.25);
        }
        assertTrue(sky.missiles().stream().allMatch(m -> sky.time() - m[5] <= Missiles.FUEL + 0.5), "none older than its fuel");
    }
}
