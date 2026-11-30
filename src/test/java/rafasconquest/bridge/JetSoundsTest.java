package rafasconquest.bridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JetSoundsTest {
    @Test
    void theRoarFollowsTheNearestJetsDistance() {
        // client.JetHum's tiers: roar1, roar2, roar3, the distant one
        assertEquals(0, JetSounds.roar(50));
        assertEquals(0, JetSounds.roar(999));
        assertEquals(1, JetSounds.roar(1500));
        assertEquals(2, JetSounds.roar(2999));
        assertEquals(3, JetSounds.roar(3000));
        assertEquals(3, JetSounds.roar(6500));
    }
}
