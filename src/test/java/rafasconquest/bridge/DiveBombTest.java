package rafasconquest.bridge;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiveBombTest {
    /** The dive starts 1500 blocks up a 70 degree line from the ship, on the fighter's side: steep, but not straight down. */
    @Test
    void theDiveIsSteepButAngled() {
        Vector3d ship = new Vector3d(0, 300, 0);
        Vector3d entry = CarrierWings.diveEntry(ship, 2000, 0, -360, 0, 5000);
        Vector3d down = new Vector3d(ship).sub(entry);
        assertEquals(1500, down.length(), 1e-6);
        double angle = Math.toDegrees(Math.atan2(-down.y, Math.hypot(down.x, down.z)));
        assertEquals(70, angle, 1e-6);
        assertTrue(entry.x > 0, "on the side it comes from");
    }

    /** Never over its card's ceiling. */
    @Test
    void underTheCeiling() {
        assertEquals(1000, CarrierWings.diveEntry(new Vector3d(0, 300, 0), 0, 0, 0, 360, 1000).y, 1e-6);
    }
}
