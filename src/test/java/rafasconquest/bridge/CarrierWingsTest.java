package rafasconquest.bridge;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CarrierWingsTest {
    /** A fighter turns toward its aim at most its turn a step, and straight onto it once that is near enough. */
    @Test
    void aFighterTurnsNoFasterThanItMay() {
        Vector3d ahead = new Vector3d(0, 0, 1), right = new Vector3d(1, 0, 0);
        Vector3d step = CarrierWings.turn(ahead, right, Math.toRadians(3));
        assertTrue(step.angle(ahead) <= Math.toRadians(3.5) && step.angle(ahead) > Math.toRadians(1), "a little way round");
        assertEquals(1, step.length(), 1e-9);
        Vector3d done = CarrierWings.turn(ahead, new Vector3d(0.01, 0, 1), Math.toRadians(3));
        assertEquals(0, done.angle(new Vector3d(0.01, 0, 1)), 1e-9);
    }
}
