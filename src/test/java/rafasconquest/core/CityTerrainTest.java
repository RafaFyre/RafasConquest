package rafasconquest.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CityTerrainTest {
    private static final CityLayout.Site SITE = new CityLayout.Site(5000, -3000, false);
    private static final int SEA = 63;
    private static final int MID = 200;

    /** Local-coordinate terrain, wrapped as world heights for the site. */
    private static CityTerrain.Heights local(java.util.function.IntBinaryOperator f) {
        return (x, z) -> f.applyAsInt(x - SITE.originX(), z - SITE.originZ());
    }

    /** Plate at 80; land north of the box at {@code north}, everywhere else level with the plate. */
    private static CityTerrain.Plan northAt(int north) {
        return CityTerrain.plan(SITE, local((x, z) -> z < CityTerrain.BOX_MIN ? north : 80), SEA);
    }

    @Test
    void fieldClimbsFromTheCityToTheLand() {
        int off = CityTerrain.OFF;
        int n = 6;
        int[] land = new int[n * n];
        int[] fixed = new int[n * n];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                land[j * n + i] = i == 0 || i == n - 1 ? off : 70; // the last column is left out
                fixed[j * n + i] = i == 0 ? 64 : off; // the city's edge
            }
        }
        int[] out = CityTerrain.field(land, fixed, n);
        for (int j = 0; j < n; j++) {
            assertEquals(64, out[j * n], "the city keeps its level");
            for (int i = 1; i < n - 1; i++) {
                assertEquals(64 + i, out[j * n + i], "one up a tile from the city");
            }
            assertEquals(off, out[j * n + n - 1], "left out stays out");
        }
    }

    @Test
    void easingStartsThirtyBlocksPastTheWall() {
        int outset = 12;
        for (int cells : new int[]{4, 9}) {
            CityLayout.Site site = new CityLayout.Site(5000, -3000, false, cells);
            CityTerrain.Plan plan = CityTerrain.plan(site, (x, z) -> 80, SEA, outset);
            int lastFlat = -outset - 30;
            assertEquals(CityTerrain.Kind.PLATE, CityTerrain.column(plan, MID, lastFlat).kind(), cells + ": flat out to the margin");
            assertEquals(CityTerrain.Kind.SLOPE, CityTerrain.column(plan, MID, lastFlat - 1).kind(), cells + ": easing starts past it");
            assertEquals(CityTerrain.Kind.NONE, CityTerrain.column(plan, MID, lastFlat - CityTerrain.SLOPE_REACH - 1).kind(),
                    cells + ": the slope keeps its length");
        }
    }

    @Test
    void plateIsTheMedianOfTheWholeBox() {
        CityTerrain.Plan plan = CityTerrain.plan(SITE, local((x, z) -> x < 200 ? 70 : 100), SEA);
        assertEquals(100, plan.plateY());
    }

    @Test
    void plateNeverSinksBelowTheSea() {
        assertEquals(SEA - 1, CityTerrain.plan(SITE, local((x, z) -> 40), SEA).plateY());
    }

    @Test
    void portPlateSitsAtSeaLevelEvenOnAHill() {
        assertEquals(SEA - 1, CityTerrain.plan(SITE, local((x, z) -> 120), SEA, 12, true).plateY());
        assertEquals(120, CityTerrain.plan(SITE, local((x, z) -> 120), SEA, 12, false).plateY());
    }

    @Test
    void levelOrRisingLandIsCarvedNeverFilled() {
        for (int north : new int[]{80, 95, 140}) {
            CityTerrain.Plan plan = northAt(north);
            assertEquals(CityTerrain.Edge.CARVE, plan.edge(CityTerrain.Side.NORTH, 6), "land at " + north);
            for (int d = 1; d <= CityTerrain.SLOPE_REACH; d++) {
                assertFalse(CityTerrain.column(plan, MID, CityTerrain.BOX_MIN - d).fill(), "fill on rising land, " + d + " out");
            }
        }
    }

    @Test
    void fallingLandIsFilledAtOneUpTwoOut() {
        CityTerrain.Plan plan = northAt(65);
        assertEquals(CityTerrain.Edge.FILL, plan.edge(CityTerrain.Side.NORTH, 6));
        for (int d = 1; d <= CityTerrain.SLOPE_REACH; d++) {
            CityTerrain.Column c = CityTerrain.column(plan, MID, CityTerrain.BOX_MIN - d);
            assertTrue(c.fill());
            assertEquals(80 - (d + 1) / 2, c.low(), "fill height " + d + " out");
        }
    }

    @Test
    void gentleCarveIsOneUpTwoOut() {
        CityTerrain.Plan plan = northAt(95); // 15 above the plate: 1:2 reaches it well within 44 blocks
        for (int d = 1; d <= CityTerrain.SLOPE_REACH; d++) {
            assertEquals(80 + (d + 1) / 2, CityTerrain.column(plan, MID, CityTerrain.BOX_MIN - d).high());
        }
    }

    @Test
    void steepLandIsCarvedSteeperSoTheCarveNeverEndsInAWall() {
        CityTerrain.Plan plan = northAt(140); // 60 above the plate; 1:2 would only reach +22
        assertEquals(60, plan.carveTo()[CityTerrain.Side.NORTH.ordinal()][6]);
        CityTerrain.Column atReach = CityTerrain.column(plan, MID, CityTerrain.BOX_MIN - CityTerrain.SLOPE_REACH);
        assertTrue(atReach.high() >= 140, "carve ends at " + atReach.high() + ", below the land at 140");
        int previous = 80;
        for (int d = 1; d <= CityTerrain.SLOPE_REACH; d++) {
            int high = CityTerrain.column(plan, MID, CityTerrain.BOX_MIN - d).high();
            assertTrue(high >= previous && high - previous <= 2, "carve jumps from " + previous + " to " + high + " at " + d);
            previous = high;
        }
    }

    @Test
    void carveBlendsBetweenStretches() {
        // A mountain rising only in front of the west half of the north edge.
        CityTerrain.Plan plan = CityTerrain.plan(SITE, local((x, z) -> z < CityTerrain.BOX_MIN && x < 240 ? 150 : 80), SEA);
        int z = CityTerrain.BOX_MIN - CityTerrain.SLOPE_REACH;
        int previous = CityTerrain.column(plan, CityTerrain.BOX_MIN, z).high();
        for (int x = CityTerrain.BOX_MIN + 1; x <= CityTerrain.BOX_MAX; x++) {
            int high = CityTerrain.column(plan, x, z).high();
            assertTrue(Math.abs(high - previous) <= 3, "carve steps from " + previous + " to " + high + " at x " + x);
            previous = high;
        }
    }

    @Test
    void cornersTakeTheSteeperSide() {
        CityTerrain.Plan plan = CityTerrain.plan(SITE, local((x, z) -> z < CityTerrain.BOX_MIN ? 140 : 80), SEA);
        CityTerrain.Column corner = CityTerrain.column(plan, CityTerrain.BOX_MIN - CityTerrain.SLOPE_REACH, CityTerrain.BOX_MIN - CityTerrain.SLOPE_REACH);
        assertTrue(corner.high() >= 140);
    }

    @Test
    void deepValleyIsFilledSteeperSoTheFillMeetsItsFloor() {
        // 70 below the plate; 1:2 would only come down 42 by the end of the reach.
        CityTerrain.Plan plan = CityTerrain.plan(SITE, local((x, z) -> z > CityTerrain.BOX_MAX ? 10 : 80), SEA);
        assertEquals(CityTerrain.Edge.FILL, plan.edge(CityTerrain.Side.SOUTH, 6));
        // The flat zone runs out over it to the box's edge.
        assertEquals(CityTerrain.Kind.PLATE, CityTerrain.column(plan, MID, CityTerrain.BOX_MAX).kind());
        CityTerrain.Column atReach = CityTerrain.column(plan, MID, CityTerrain.BOX_MAX + CityTerrain.SLOPE_REACH);
        assertTrue(atReach.fill() && atReach.low() <= 10, "fill ends at " + atReach.low() + ", above the valley floor at 10");
        int previous = 80;
        for (int d = 1; d <= CityTerrain.SLOPE_REACH; d++) {
            CityTerrain.Column c = CityTerrain.column(plan, MID, CityTerrain.BOX_MAX + d);
            assertTrue(c.fill());
            assertTrue(c.low() <= previous && previous - c.low() <= 2, "fill drops from " + previous + " to " + c.low() + " at " + d);
            previous = c.low();
        }
    }

    @Test
    void lowestAboveMatchesTheBruteForceField() {
        java.util.Random r = new java.util.Random(7);
        int n = 13;
        for (int round = 0; round < 20; round++) {
            int[] a = new int[n * n];
            for (int k = 0; k < a.length; k++) {
                a[k] = 60 + r.nextInt(40);
            }
            int[] fast = a.clone();
            CityTerrain.lowestAbove(fast, n);
            for (int k = 0; k < a.length; k++) {
                int best = Integer.MAX_VALUE;
                for (int m = 0; m < a.length; m++) {
                    best = Math.min(best, a[m] + Math.max(Math.abs(k % n - m % n), Math.abs(k / n - m / n)));
                }
                assertEquals(best, fast[k], "tile " + k);
            }
        }
    }

    @Test
    void tilesFollowAHillOneBlockApartAndPinsStayFlat() {
        // A hill rising 1 block every 2 east: steeper than the field may climb.
        CityTerrain.Pin square = new CityTerrain.Pin(200, 200, 260, 260, false);
        CityTerrain.Plan plan = CityTerrain.plan(SITE, local((x, z) -> 70 + Math.max(0, x) / 2), SEA, CityLayout.WALL_OUTSET, false, List.of(square));
        assertTrue(plan.level(CityTerrain.BOX_MAX, MID) - plan.level(CityTerrain.BOX_MIN, MID) > 30, "the city climbs the hill");
        for (int x = CityTerrain.BOX_MIN; x < CityTerrain.BOX_MAX; x++) {
            for (int z = CityTerrain.BOX_MIN; z < CityTerrain.BOX_MAX; z += 7) {
                assertTrue(Math.abs(plan.level(x + 1, z) - plan.level(x, z)) <= 1, "step at " + x + ", " + z);
                assertTrue(Math.abs(plan.level(x, z + 1) - plan.level(x, z)) <= 1, "step at " + x + ", " + z);
            }
        }
        int pinned = plan.level(200, 200);
        for (int x = 200; x <= 260; x++) {
            assertEquals(pinned, plan.level(x, 260 - (x - 200)), "the pinned square is flat");
        }
        assertEquals(plan.plateY(), CityTerrain.plan(SITE, local((x, z) -> 70 + Math.max(0, x) / 2), SEA, CityLayout.WALL_OUTSET, false,
                List.of(new CityTerrain.Pin(0, 0, 40, 40, true))).level(20, 20), "a pin at the plate keeps the plate");
    }

    @Test
    void sameTerrainSamePlan() {
        CityTerrain.Heights h = local((x, z) -> 70 + Math.floorMod(x * 31 + z * 17, 25));
        assertEquals(CityTerrain.plan(SITE, h, SEA), CityTerrain.plan(SITE, h, SEA));
    }

    @Test
    void everyColumnIsOwnedByExactlyOneCellWithinReachOfItsStart() {
        Set<Long> seen = new HashSet<>();
        for (int cx = 0; cx < CityLayout.CELLS_PER_SIDE; cx++) {
            for (int cz = 0; cz < CityLayout.CELLS_PER_SIDE; cz++) {
                int startX = CityLayout.start(CityLayout.CELLS_PER_SIDE, cx, 0, CityLayout.WALL_OUTSET) >> 4;
                int startZ = CityLayout.start(CityLayout.CELLS_PER_SIDE, cz, 0, CityLayout.WALL_OUTSET) >> 4;
                for (int lx = CityTerrain.ownedMin(cx); lx <= CityTerrain.ownedMax(cx); lx += 3) {
                    for (int lz = CityTerrain.ownedMin(cz); lz <= CityTerrain.ownedMax(cz); lz += 3) {
                        assertEquals(cx, CityTerrain.cellOf(lx));
                        assertEquals(cz, CityTerrain.cellOf(lz));
                        assertTrue(seen.add(((long) lx << 32) | (lz & 0xFFFFFFFFL)));
                        assertTrue(Math.abs((lx >> 4) - startX) <= 8 && Math.abs((lz >> 4) - startZ) <= 8,
                                "column " + lx + "," + lz + " out of reach of cell " + cx + "," + cz);
                    }
                }
            }
        }
        assertEquals(CityTerrain.BOX_MIN - CityTerrain.CELL_REACH, CityTerrain.ownedMin(0));
        assertEquals(CityTerrain.BOX_MAX + CityTerrain.CELL_REACH, CityTerrain.ownedMax(CityLayout.CELLS_PER_SIDE - 1));
    }

    @Test
    void slopeTilesCoverTheRingPastTheCellsOnceAndInReach() {
        for (int cells : new int[]{2, 3, 9}) {
            int outset = 12;
            int in0 = CityTerrain.ownedMin(cells, 0, outset);
            int in1 = CityTerrain.ownedMax(cells, cells - 1, outset);
            int out0 = CityTerrain.boxMin(cells, outset) - CityTerrain.SLOPE_REACH;
            int out1 = CityTerrain.boxMax(cells, outset) + CityTerrain.SLOPE_REACH;
            int side = out1 - out0 + 1;
            int[] hits = new int[side * side];
            for (int[] t : CityTerrain.slopeTiles(cells, outset)) {
                int startX = Math.floorDiv(t[0] + t[2], 2) >> 4;
                int startZ = Math.floorDiv(t[1] + t[3], 2) >> 4;
                for (int x = t[0]; x <= t[2]; x++) {
                    for (int z = t[1]; z <= t[3]; z++) {
                        hits[(x - out0) * side + (z - out0)]++;
                        assertTrue(Math.abs((x >> 4) - startX) <= 8 && Math.abs((z >> 4) - startZ) <= 8, cells + ": out of reach");
                    }
                }
            }
            for (int x = out0; x <= out1; x++) {
                for (int z = out0; z <= out1; z++) {
                    boolean cell = x >= in0 && x <= in1 && z >= in0 && z <= in1;
                    assertEquals(cell ? 0 : 1, hits[(x - out0) * side + (z - out0)], cells + ": column " + x + "," + z);
                }
            }
        }
    }
}
