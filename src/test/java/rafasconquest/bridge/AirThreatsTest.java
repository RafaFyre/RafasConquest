package rafasconquest.bridge;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AirThreatsTest {
    /** The point of a round's flight nearest a fighter: across from it mid-flight, else the nearer end. */
    @Test
    void theNearestPointOfAFlight() {
        Vec3 a = new Vec3(0, 0, 0), b = new Vec3(10, 0, 0);
        assertEquals(new Vec3(4, 0, 0), AirThreats.closest(a, b, new Vec3(4, 3, 0)));
        assertEquals(a, AirThreats.closest(a, b, new Vec3(-5, 1, 0)));
        assertEquals(b, AirThreats.closest(a, b, new Vec3(20, 0, 0)));
    }
}
