package rafasconquest.bridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JetSoundsTest {
    @Test
    void theRoarFollowsTheNearestJetsDistance() {
        assertEquals("jet.roar1", JetSounds.roar(50));
        assertEquals("jet.roar1", JetSounds.roar(999));
        assertEquals("jet.roar2", JetSounds.roar(1500));
        assertEquals("jet.roar3", JetSounds.roar(2999));
        assertEquals("jet.distant", JetSounds.roar(3000));
        assertEquals("jet.distant", JetSounds.roar(6500));
    }
}
