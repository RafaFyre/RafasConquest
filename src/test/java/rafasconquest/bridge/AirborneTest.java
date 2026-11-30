package rafasconquest.bridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AirborneTest {
    @Test
    void highestTakesTheTallestCornerOrMiddle() {
        // a slope rising to the chunk's far corner (x0+15, z0+15)
        assertEquals(100 + 15 + 15, Airborne.highest(32, 48, 15, (x, z) -> 100 + (x - 32) + (z - 48)));
        // a peak in the middle
        assertEquals(200, Airborne.highest(0, 0, 15, (x, z) -> x == 8 && z == 8 ? 200 : 60));
        // a 32-block cell's far corner and middle
        assertEquals(100 + 31 + 31, Airborne.highest(64, 0, 31, (x, z) -> 100 + (x - 64) + z));
        assertEquals(200, Airborne.highest(0, 0, 31, (x, z) -> x == 16 && z == 16 ? 200 : 60));
    }
}
