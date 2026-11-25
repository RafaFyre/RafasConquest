package rafasconquest.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class StreetWalksTest {
    private static final CityLayout.Site CITY = new CityLayout.Site(1000, -2000, false, 3);

    @Test
    void aboutFortyOnADistrictsRings() {
        for (int[] d : new int[][]{{0, 0}, {1, 0}, {0, 1}}) {
            long ordinary = StreetWalks.walks(CITY, d[0], d[1]).stream().filter(w -> !w.mainRoad()).count();
            assertTrue(Math.abs(ordinary - StreetWalks.PER_DISTRICT) <= 6, ordinary + " in district " + d[0] + ", " + d[1]);
        }
    }

    @Test
    void mainRoadsAreBusier() {
        List<StreetWalks.Walk> walks = StreetWalks.walks(CITY, 1, 0);
        double ordinary = walks.stream().filter(w -> !w.mainRoad()).mapToDouble(StreetWalks.Walk::length).average().orElseThrow();
        double main = walks.stream().filter(StreetWalks.Walk::mainRoad).mapToDouble(StreetWalks.Walk::length).average().orElseThrow();
        assertTrue(main < ordinary, "stretches " + ordinary + " on ordinary roads, " + main + " on main roads");
        assertTrue(StreetWalks.walks(CITY, 0, 0).stream().noneMatch(StreetWalks.Walk::mainRoad), "a main road in a corner district");
    }

    @Test
    void everyStretchKeepsToAStreetInsideTheWalls() {
        CityStreets.Field field = CityStreets.of(CITY);
        int g = CityLayout.roadStart(CITY.blocksPerSide() / 2);
        for (int cx = 0; cx < 3; cx++) {
            for (int cz = 0; cz < 3; cz++) {
                for (StreetWalks.Walk w : StreetWalks.walks(CITY, cx, cz)) {
                    for (double f : new double[]{0, 0.5, 1}) {
                        int lx = (int) Math.floor(w.x0() + (w.x1() - w.x0()) * f - CITY.originX());
                        int lz = (int) Math.floor(w.z0() + (w.z1() - w.z0()) * f - CITY.originZ());
                        boolean avenue = lx >= g && lx < g + CityLayout.ROAD_WIDTH || lz >= g && lz < g + CityLayout.ROAD_WIDTH;
                        boolean ring = false;
                        for (int dx = -1; dx <= 1 && !ring; dx++) {
                            for (int dz = -1; dz <= 1 && !ring; dz++) {
                                ring = field.ring(lx + dx, lz + dz) >= 0;
                            }
                        }
                        assertTrue(avenue || ring, "off the streets at " + lx + ", " + lz);
                        assertTrue(CityStreets.interior(CityOutline.of(CITY), lx, lz), "outside the walls at " + lx + ", " + lz);
                    }
                }
            }
        }
    }
}
