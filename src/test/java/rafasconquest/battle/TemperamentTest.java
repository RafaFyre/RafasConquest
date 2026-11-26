package rafasconquest.battle;

import org.junit.jupiter.api.Test;
import rafasconquest.people.Personality;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemperamentTest {
    @Test
    void thePatientDanceAndTheImpatientPace() {
        UUID id = new UUID(0, 0);
        assertEquals(Temperament.VOLLEY_DANCER, Temperament.of(List.of(Personality.PATIENT), id));
        assertEquals(Temperament.PACER, Temperament.of(List.of(Personality.IMPATIENT, Personality.BRAVE), id));
        assertEquals(Temperament.of(id), Temperament.of(List.of(Personality.GREEDY), id), "no lean: by id");
    }

    @Test
    void aDancerWaitsForItsFullVolleyButNotForever() {
        assertFalse(Temperament.VOLLEY_DANCER.opens(2, 4, 0));
        assertTrue(Temperament.VOLLEY_DANCER.opens(4, 4, 0));
        assertTrue(Temperament.VOLLEY_DANCER.opens(2, 4, Temperament.HOLD));
        assertTrue(Temperament.PACER.opens(1, 4, 0));
    }

    @Test
    void shipsWithoutCaptainsAreSplitBetweenTheTwo() {
        java.util.Random random = new java.util.Random(7);
        int pacers = 0;
        for (int i = 0; i < 100; i++) {
            pacers += Temperament.of(new UUID(random.nextLong(), random.nextLong())) == Temperament.PACER ? 1 : 0;
        }
        assertTrue(pacers > 25 && pacers < 75);
    }
}
