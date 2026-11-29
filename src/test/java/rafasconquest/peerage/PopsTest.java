package rafasconquest.peerage;

import org.junit.jupiter.api.Test;
import rafasconquest.peerage.CityStock.Good;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PopsTest {
    private static int[] stocked(int each) {
        int[] g = new int[Good.values().length];
        Arrays.fill(g, each);
        return g;
    }

    @Test
    void richAndStockedLiveWell() {
        int[] g = stocked(1000);
        Pops.Shop s = Pops.shop(Pops.PEASANTRY, 100, 1_000_000, g);
        assertEquals(100, s.sol());
        assertEquals(990, g[Good.GRAIN.ordinal()], "the cheapest food first");
        assertEquals(999, g[Good.CLOTHES.ordinal()]);
        assertEquals(10 * 5 + 20 + 15, s.paid());
    }

    @Test
    void foodBeforeComfortAndPoorEatOnly() {
        int[] g = stocked(1000);
        Pops.Shop s = Pops.shop(Pops.PEASANTRY, 100, 50, g); // food money only
        assertEquals(50, s.sol());
        assertEquals(1.0, s.fed());
        assertEquals(1000, g[Good.CLOTHES.ordinal()]);
    }

    @Test
    void emptyStoresStarve() {
        Pops.Shop s = Pops.shop(Pops.ARTIFICERS, 200, 1_000_000, stocked(0));
        assertEquals(0, s.sol());
        assertEquals(0, s.paid());
    }

    @Test
    void factionsFollowTheirCommunities() {
        int[] sol = {80, -1, 10, -1, -1, -1}; // peasantry content, great houses miserable
        int[] n = Pops.nudges(sol, CourtIssues.KEYS.size());
        assertEquals(1, n[Pops.PEASANTRY]);
        assertEquals(-3, n[Pops.GREAT_HOUSES]);
        assertEquals(0, n[Pops.ARTIFICERS], "no one: no change");
        int culture = CourtIssues.KEYS.indexOf("culture_roots"); // land, commonweal, custom
        assertEquals(-1, n[culture]); // (+1 - 3) / 2
        assertTrue(Pops.sol(culture, sol) == 45);
    }
}
