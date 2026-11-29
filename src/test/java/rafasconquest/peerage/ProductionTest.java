package rafasconquest.peerage;

import org.junit.jupiter.api.Test;
import rafasconquest.peerage.Production.Land;
import rafasconquest.peerage.Production.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProductionTest {
    private static int[] goods() {
        return new int[CityStock.Good.values().length];
    }

    @Test
    void rawFollowsStaffAndLand() {
        assertEquals(40, Production.day(Method.FARMS, 2, 200, 100, goods()));
        assertEquals(20, Production.day(Method.FARMS, 2, 100, 100, goods()), "half staffed, half made");
        assertEquals(30, Production.day(Method.FARMS, 1, 100, 150, goods()));
        assertEquals(20, Production.day(Method.FARMS, 1, 500, 100, goods()), "no more than full staff");
        assertEquals(0, Production.day(Method.FARMS, 1, 0, 100, goods()));
    }

    @Test
    void industryUsesItsInputsAndStopsShort() {
        int[] g = goods();
        g[CityStock.Good.IRON.ordinal()] = 100;
        g[CityStock.Good.COAL.ordinal()] = 100;
        assertEquals(10, Production.day(Method.SMITHY, 1, 100, 100, g));
        assertEquals(90, g[CityStock.Good.IRON.ordinal()]);
        assertEquals(95, g[CityStock.Good.COAL.ordinal()]);

        int[] short_ = goods();
        short_[CityStock.Good.IRON.ordinal()] = 5; // half the iron
        short_[CityStock.Good.COAL.ordinal()] = 100;
        assertEquals(5, Production.day(Method.SMITHY, 1, 100, 100, short_));
        assertEquals(0, short_[CityStock.Good.IRON.ordinal()]);
        assertEquals(97, short_[CityStock.Good.COAL.ordinal()]);

        assertEquals(0, Production.day(Method.TAILORS, 1, 100, 100, goods()), "no cloth, no clothes");
    }

    @Test
    void landStaysWithinHalfAndHalfAgain() {
        int[] all = Production.land(1, 1, 1, 1, 0, true);
        assertEquals(150, all[Land.FARM.ordinal()]);
        assertEquals(150, all[Land.FOREST.ordinal()]);
        assertEquals(150, all[Land.MINE.ordinal()]);
        int[] none = Production.land(0, 0, 0, 0, 1, false);
        assertEquals(50, none[Land.FARM.ordinal()]);
        assertEquals(50, none[Land.FISH.ordinal()]);
        assertEquals(50, none[Land.FOREST.ordinal()]);
        assertEquals(75, none[Land.QUARRY.ordinal()]);
        assertEquals(100, none[Land.NONE.ordinal()]);
    }
}
