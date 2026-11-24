package rafasconquest.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnownWorldTest {
    private static boolean disc(int x, int z, int cx, int cz, int r) {
        return Math.hypot(x - cx, z - cz) <= r;
    }

    @Test
    void aLandmassTheCircleTouchesIsKnownWhole() {
        // Circle of 4000; a continent from x 2000 to 8000 crosses its edge; an island at (0, -7000) lies wholly outside.
        KnownWorld w = KnownWorld.survey(4000, (x, z) -> disc(x, z, 5000, 0, 3000) || disc(x, z, 0, -7000, 600));
        assertTrue(w.inside(7500, 0));
        assertTrue(w.inside(8300, 0)); // the strip of ordinary sea off its coast
        assertFalse(w.inside(0, -7000));
        assertFalse(w.inside(-3000, 0)); // open sea within the circle, near no land
        assertTrue(w.extent() >= 8000);
    }

    @Test
    void endlessLandIsCutAtTwiceTheCircle() {
        KnownWorld w = KnownWorld.survey(4000, (x, z) -> Math.abs(z) <= 1000);
        assertTrue(w.inside(7000, 0));
        assertFalse(w.inside(11_000, 0));
    }

    @Test
    void theSeaBetweenTheRealmsLandsIsKnown() {
        // Two islands 5000 apart, both in the circle: the strait between them is one known world with them.
        KnownWorld w = KnownWorld.survey(4000, (x, z) -> disc(x, z, -3500, 0, 1000) || disc(x, z, 3500, 0, 1000));
        assertTrue(w.inside(0, 0));
        assertTrue(w.inside(0, 1500));
    }

    @Test
    void theNightSeaRingsTheKnownWorld() {
        KnownWorld w = KnownWorld.survey(4000, (x, z) -> disc(x, z, 0, 0, 3000));
        assertTrue(w.inside(4500, 0));
        assertFalse(w.nightSea(4500, 0));
        assertTrue(w.nightSea(6500, 0)); // 3500 off the coast: past the 2000 of ordinary sea
        assertFalse(w.inside(6500, 0));
        assertFalse(w.nightSea(10_000, 0)); // beyond it: the empty outer world
        assertTrue(w.extent() >= 7000);
    }

    @Test
    void theGroundIsReadOnlyInTheCircleAndBesideLand() {
        java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        KnownWorld w = KnownWorld.survey(4000, (x, z) -> {
            reads.incrementAndGet();
            return disc(x, z, 5000, 0, 3000);
        });
        assertTrue(w.inside(7500, 0));
        // About 190 cells in the circle and 100 more along the continent, not the ~1,800 of the whole square.
        assertTrue(reads.get() < 400, "read " + reads.get());
    }

    @Test
    void aSeaClosedInByTheRealmIsKnown() {
        // A ring of land about a lake-like sea 6000 across.
        KnownWorld w = KnownWorld.survey(4000, (x, z) -> {
            double r = Math.hypot(x, z);
            return r >= 3000 && r <= 4500;
        });
        assertTrue(w.inside(0, 0));
        assertFalse(w.inside(9000, 0));
    }
}
