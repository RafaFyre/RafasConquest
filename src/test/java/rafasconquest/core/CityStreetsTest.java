package rafasconquest.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CityStreetsTest {
    private static final int BLOCKS = 15;
    private static final int SIZE = BLOCKS * CityLayout.ROAD_PERIOD + CityLayout.ROAD_WIDTH;
    private static final CityOutline.Shape SQUARE = CityOutline.Shape.full(BLOCKS, CityOutline.WallType.POLYGON);

    /** Rings met walking in from the west wall along the middle row: {ring, x} where each one's band starts. */
    private static java.util.List<int[]> ringsInFromWest(CityStreets.Field f) {
        java.util.List<int[]> met = new java.util.ArrayList<>();
        int last = -1;
        for (int x = 0; x < SIZE / 2; x++) {
            int k = f.ring(x, SIZE / 2 + 40);
            if (k >= 0 && k != last) {
                met.add(new int[]{k, x});
            }
            last = k;
        }
        return met;
    }

    @Test
    void theFirstRingRunsWhereTheOldRingRoadDid() {
        CityStreets.Field f = CityStreets.field(SQUARE, (x, z) -> 70, SIZE);
        for (int x = 0; x < CityLayout.ROAD_WIDTH; x++) {
            assertEquals(-1, f.ring(x, SIZE / 2), "the edge road under the wall, at " + x);
        }
        // The old ring road: the block's first 3 columns past the edge road.
        for (int x = CityLayout.ROAD_WIDTH; x < 2 * CityLayout.ROAD_WIDTH; x++) {
            assertEquals(0, f.ring(x, SIZE / 2 + 40), "the first ring at " + x);
        }
        assertEquals(-1, f.ring(2 * CityLayout.ROAD_WIDTH + 2, SIZE / 2 + 40), "past it");
    }

    @Test
    void onFlatGroundRingsRunAGapApart() {
        java.util.List<int[]> met = ringsInFromWest(CityStreets.field(SQUARE, (x, z) -> 70, SIZE));
        assertTrue(met.size() >= 3, met.size() + " rings");
        int gap = met.get(2)[1] - met.get(1)[1];
        assertTrue(Math.abs(gap - CityStreets.GAP) <= 4, "rings " + gap + " apart");
    }

    @Test
    void uphillTheRingsDrawCloser() {
        // The ground climbs a level every 8 blocks going east: walking in from the west wall is uphill.
        java.util.List<int[]> flat = ringsInFromWest(CityStreets.field(SQUARE, (x, z) -> 70, SIZE));
        java.util.List<int[]> hill = ringsInFromWest(CityStreets.field(SQUARE, (x, z) -> 70 + x / 8, SIZE));
        assertTrue(hill.get(1)[1] < flat.get(1)[1] - 10, "the second ring at " + hill.get(1)[1] + " uphill, " + flat.get(1)[1] + " on the flat");
    }

    @Test
    void ringsFollowAShapedCitysWall() {
        boolean[] in = SQUARE.in().clone();
        for (int bz = 0; bz < 4; bz++) {
            for (int bx = 0; bx < 4; bx++) {
                in[bz * BLOCKS + bx] = false; // the north-west corner left to the land
            }
        }
        CityOutline.Shape shape = new CityOutline.Shape(BLOCKS, in, CityOutline.WallType.POLYGON);
        CityStreets.Field f = CityStreets.field(shape, (x, z) -> 70, SIZE);
        assertFalse(CityStreets.interior(shape, 40, 40), "the land left alone");
        assertEquals(-1, f.ring(40, 40));
        // Just inside the notch's inner corner, on both its sides, runs the first ring.
        assertEquals(0, f.ring(4 * CityLayout.ROAD_PERIOD + CityLayout.ROAD_WIDTH + 1, 40));
        assertEquals(0, f.ring(40, 4 * CityLayout.ROAD_PERIOD + CityLayout.ROAD_WIDTH + 1));
    }
}
