package rafasconquest.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NightSeaTest {
    @Test
    void theGroundSinksAcrossTheBandAndEasesAtItsEdges() {
        // A map 200 pixels of 64 blocks a side from (-6400, -6400); the known world is the pixels within 2000 blocks of 0.
        int w = 200;
        int cell = 64;
        boolean[] known = new boolean[w * w];
        for (int j = 0; j < w; j++) {
            for (int i = 0; i < w; i++) {
                known[j * w + i] = Math.hypot(-6400 + (i + 0.5) * cell, -6400 + (j + 0.5) * cell) <= 2000;
            }
        }
        NightSea sea = NightSea.of(-6400, -6400, cell, w, known);
        assertEquals(0, sea.sink(0, 0));
        assertEquals(0, sea.sink(1500, 0));
        assertEquals(1, sea.sink(3000, 0), 1e-9); // 1000 out: the middle of the band
        double easing = sea.sink(2100, 0); // 100 out: on the way down
        assertTrue(easing > 0 && easing < 1, "sink " + easing);
        assertEquals(0, sea.sink(4500, 0)); // 2500 out: past the band, the empty outer world
        assertEquals(0, sea.sink(100_000, 0)); // off the map
    }
}
