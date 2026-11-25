package rafasconquest.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CityOutlineTest {
    private static final int BLOCKS = 15;
    private static final int N = BLOCKS + 1;

    /** A shape grown over ground given per lattice point (i, j), each block's corners, no water. */
    private static CityOutline.Shape grown(java.util.function.IntBinaryOperator floor) {
        int[] f = new int[N * N];
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                f[j * N + i] = floor.applyAsInt(i, j);
            }
        }
        return CityOutline.grow(BLOCKS, f, new boolean[N * N], CityOutline.required(BLOCKS, null), CityOutline.WallType.POLYGON);
    }

    /** A mountain over the north-west corner (its first 128 blocks each way): lattice points with i, j < 4 stand 60 up. */
    private static CityOutline.Shape mountain() {
        return grown((i, j) -> i < 4 && j < 4 ? 130 : 70);
    }

    @Test
    void flatLandBuildsTheWholeSquare() {
        assertTrue(grown((i, j) -> 70).full());
    }

    /** The same land's city as it is grown in a world: its wall's line read round the middle and smoothed. */
    private static CityOutline.Shape lined(CityOutline.Shape grownBlocks, CityOutline.WallType walls) {
        return CityOutline.shaped(BLOCKS, grownBlocks.in(), CityOutline.required(BLOCKS, null), walls);
    }

    @Test
    void flatLandGrowsARoundCityInsideTheSquare() {
        CityOutline.Shape s = lined(grown((i, j) -> 70), CityOutline.WallType.CURVED);
        assertFalse(s.full());
        assertFalse(s.has(0, 0), "the square's corner is rounded off");
        assertTrue(s.has(BLOCKS / 2, BLOCKS / 2));
        double half = s.middle();
        for (int k = 0; k < s.radii().length; k++) {
            double a = 2 * Math.PI * k / s.radii().length;
            double r = s.radii()[k];
            assertTrue(r > half * 0.8 && r * Math.max(Math.abs(Math.cos(a)), Math.abs(Math.sin(a))) < half - 4, "a round city in the square: " + r);
        }
    }

    @Test
    void aMountainDentsTheOutlineGentlyWithNoSpurOrNotch() {
        for (CityOutline.WallType walls : CityOutline.WallType.values()) {
            CityOutline.Shape s = lined(mountain(), walls);
            assertFalse(s.has(1, 1), "the mountain");
            assertTrue(s.radius(5 * Math.PI / 4) < s.radius(Math.PI / 4), "it keeps off the mountain to the north-west");
            boolean[] req = CityOutline.required(BLOCKS, null);
            for (int b = 0; b < req.length; b++) {
                assertTrue(!req[b] || s.in()[b], "a required block left out: " + b);
            }
            // Bulbous: between neighbouring rays the line turns smoothly (no step, no kink), and it never dents far.
            float[] r = s.radii();
            int n = r.length;
            for (int k = 0; k < n; k++) {
                float a = r[Math.floorMod(k - 1, n)];
                float b = r[(k + 1) % n];
                assertTrue(Math.abs(b - r[k]) < 12, "a step in the outline at ray " + k);
                assertTrue(Math.abs(a + b - 2 * r[k]) < 6, "a kink in the outline at ray " + k);
            }
        }
    }

    @Test
    void aPolygonWallRunsStraightAtAnyAngleWithATowerAtEachCorner() {
        CityOutline.Shape s = lined(mountain(), CityOutline.WallType.POLYGON);
        assertTrue(s.corners() >= 8 && s.corners() % 4 == 0, s.corners() + " corners");
        for (int k = 0; k < s.corners(); k++) {
            double[] a = s.corner(k);
            double[] b = s.corner(k + 1);
            // Every column on the straight between them is wall: no stepping round a grid.
            for (double t = 0.1; t < 0.9; t += 0.01) {
                int x = (int) Math.floor(a[0] + (b[0] - a[0]) * t);
                int z = (int) Math.floor(a[1] + (b[1] - a[1]) * t);
                assertTrue(CityLayout.inWallBand(s, x, z), "off the wall at " + x + "," + z);
                assertFalse(CityStreets.interior(s, x, z), "the wall counted inside at " + x + "," + z);
            }
            assertFalse(Double.isNaN(CityOutline.towerDistance(s, (int) Math.floor(a[0]), (int) Math.floor(a[1]))), "a tower at corner " + k);
        }
    }

    @Test
    void eachAvenuePassesThroughItsGateWhereverTheWallIs() {
        for (CityOutline.WallType walls : CityOutline.WallType.values()) {
            CityOutline.Shape s = lined(mountain(), walls);
            int g = CityLayout.roadStart(BLOCKS / 2) + 1;
            double m = s.middle();
            for (int q = 0; q < 4; q++) {
                double a = q * Math.PI / 2;
                double r = s.wallRadius(a);
                int x = q % 2 == 0 ? (int) Math.floor(m + Math.cos(a) * r) : g;
                int z = q % 2 == 0 ? g : (int) Math.floor(m + Math.sin(a) * r);
                assertTrue(CityLayout.inWallBand(s, x, z), walls + " gate off the wall at " + x + "," + z);
                assertTrue(CityOutline.gateArch(s, x, z));
            }
        }
    }

    @Test
    void theGroundIsLevelledInsideTheWallAndAlongTheAvenuesOnly() {
        CityOutline.Shape s = lined(mountain(), CityOutline.WallType.CURVED);
        CityLayout.Site site = new CityLayout.Site(0, 0, false, BLOCKS / CityLayout.BLOCKS_PER_CELL);
        CityTerrain.Plan plan = CityTerrain.plan(site, (x, z) -> {
            int lx = x - site.originX();
            int lz = z - site.originZ();
            return lx < 8 * 16 && lz < 8 * 16 ? 130 : 70;
        }, 63, CityLayout.WALL_OUTSET, false, List.of(), s);
        assertEquals(CityTerrain.Kind.PLATE, CityTerrain.column(plan, 300, 300, 70).kind(), "inside the wall");
        assertEquals(CityTerrain.Kind.NONE, CityTerrain.column(plan, 10, 10, 130).kind(), "the mountain's top");
        int g = CityLayout.roadStart(BLOCKS / 2) + 1;
        assertEquals(CityTerrain.Kind.PLATE, CityTerrain.column(plan, g, 1, 70).kind(), "the avenue out to the square's edge");
    }

    @Test
    void aNobleDistrictIsShapedAndItsPlatformFollowsItsWall() {
        int a = NobleAnnex.area(3);
        int blocks = (a + CityLayout.ROAD_WIDTH) / CityLayout.ROAD_PERIOD;
        int n = blocks + 1;
        int[] floor = new int[n * n];
        java.util.Arrays.fill(floor, 70);
        for (CityOutline.WallType walls : CityOutline.WallType.values()) {
            CityOutline.Shape s = CityOutline.annexShape(blocks, floor, new boolean[n * n], CityLayout.Side.SOUTH, walls);
            assertNotNull(s.radii(), "drawn along a line");
            double m = s.middle();
            // The gate toward the city: on the path's middle where it meets the wall.
            int gz = (int) Math.floor(m + s.wallRadius(Math.PI / 2));
            assertTrue(CityOutline.annexGate(s, (int) Math.floor(m), gz));
            int[] box = {0, 0, a, 0};
            CityTerrain.Plan platform = CityTerrain.platform(0, 0, a, 0, 110, (x, z) -> 70).withLine(s);
            int o = CityOutline.ANNEX_OFFSET;
            for (int k = 0; k < 32; k++) {
                double ang = (k + 0.5) * 2 * Math.PI / 32;
                double r = s.wallRadius(ang);
                int ix = (int) Math.floor(m + Math.cos(ang) * (r - 2)) - o;
                int iz = (int) Math.floor(m + Math.sin(ang) * (r - 2)) - o;
                assertEquals(CityTerrain.Kind.PLATE, CityTerrain.column(platform, ix, iz).kind(), walls + " on the platform inside its wall");
                int fx = (int) Math.floor(m + Math.cos(ang) * (r + 20)) - o;
                int fz = (int) Math.floor(m + Math.sin(ang) * (r + 20)) - o;
                CityTerrain.Column c = CityTerrain.column(platform, fx, fz);
                assertEquals(CityTerrain.Kind.SLOPE, c.kind(), walls + " easing past its wall");
                assertTrue(Math.abs(c.low() - (110 - platform.rise(20 - 7))) <= 2, walls + " the same fall all round: " + c.low());
            }
            assertTrue(CityOutline.annexHolds(s, box, a / 2 - 5, a / 2 - 5, a / 2 + 5, a / 2 + 5), "its middle holds a building");
            assertFalse(CityOutline.annexHolds(s, box, 0, 0, 10, 10), "its corner doesn't");
        }
    }

    @Test
    void theSlopeRingsFollowTheWallsLine() {
        for (CityOutline.WallType walls : CityOutline.WallType.values()) {
            CityOutline.Shape s = lined(mountain(), walls);
            CityLayout.Site site = new CityLayout.Site(0, 0, false, BLOCKS / CityLayout.BLOCKS_PER_CELL);
            CityTerrain.Plan plan = CityTerrain.plan(site, (x, z) -> 70, 63, CityLayout.WALL_OUTSET, false, List.of(), s);
            double m = s.middle();
            int out = CityLayout.WALL_OUTSET + CityTerrain.FLAT + 10;
            for (int k = 0; k < 64; k++) {
                double a = (k + 0.5) * 2 * Math.PI / 64;
                if (Math.abs(Math.sin(2 * a)) < 0.5) {
                    continue; // near an avenue, which has flat ground of its own
                }
                double r = s.wallRadius(a);
                int x = (int) Math.floor(m + Math.cos(a) * (r + out));
                int z = (int) Math.floor(m + Math.sin(a) * (r + out));
                CityTerrain.Column c = CityTerrain.column(plan, x, z);
                assertEquals(CityTerrain.Kind.SLOPE, c.kind(), walls + " at " + x + "," + z);
                // 10 blocks out past the flat ground wherever the wall bends: the same rise all round.
                assertTrue(Math.abs(c.high() - 70 - 5) <= 1, walls + " rise " + (c.high() - 70) + " at " + x + "," + z);
                int in = (int) Math.floor(m + Math.cos(a) * (r + CityLayout.WALL_OUTSET + CityTerrain.FLAT - 2));
                int inZ = (int) Math.floor(m + Math.sin(a) * (r + CityLayout.WALL_OUTSET + CityTerrain.FLAT - 2));
                assertEquals(CityTerrain.Kind.PLATE, CityTerrain.column(plan, in, inZ).kind(), walls + " flat just inside the margin");
            }
        }
    }

    @Test
    void aMountainIsLeftOutButTheMiddleAndAvenuesStay() {
        CityOutline.Shape s = mountain();
        assertFalse(s.has(0, 0), "the mountain's corner");
        assertFalse(s.has(2, 2));
        boolean[] req = CityOutline.required(BLOCKS, null);
        for (int b = 0; b < req.length; b++) {
            assertTrue(!req[b] || s.in()[b], "a required block left out: " + b);
        }
        assertTrue(s.has(BLOCKS - 1, BLOCKS - 1), "the flat corner");
    }

    @Test
    void theEdgeIsOneClosedLoopOfAlternatingRuns() {
        CityOutline.Shape s = mountain();
        List<CityOutline.Run> runs = CityOutline.runs(s);
        int edges = 0;
        for (int r = 0; r < runs.size(); r++) {
            CityOutline.Run a = runs.get(r);
            CityOutline.Run b = runs.get((r + 1) % runs.size());
            assertTrue((a.face().ordinal() + b.face().ordinal()) % 2 == 1, "runs turn at every bend");
            assertEquals(a.convexEnd(), b.convexStart());
            edges += a.length();
        }
        // Every block edge between a built block and an unbuilt one (or the square's outside) is on the loop once.
        int expected = 0;
        for (int bz = 0; bz < BLOCKS; bz++) {
            for (int bx = 0; bx < BLOCKS; bx++) {
                if (s.has(bx, bz)) {
                    expected += (s.has(bx - 1, bz) ? 0 : 1) + (s.has(bx + 1, bz) ? 0 : 1) + (s.has(bx, bz - 1) ? 0 : 1) + (s.has(bx, bz + 1) ? 0 : 1);
                }
            }
        }
        assertEquals(expected, edges);
        assertTrue(runs.stream().anyMatch(r -> !r.convexStart()), "the notch makes inward bends");
    }

    @Test
    void wallSegmentsStandOnTheShapesEdgeWithOneGatePerSide() {
        CityOutline.Shape s = mountain();
        List<CityLayout.WallSegment> segs = CityLayout.wallSegments(s);
        for (CityLayout.WallSegment seg : segs) {
            for (int tx = 0; tx < seg.length(); tx++) {
                int[] p = CityLayout.wallBlock(seg, tx, rafasconquest.dev.WallTemplates.WIDTH / 2);
                assertTrue(CityLayout.inWallBand(s, p[0], p[1]), seg + " off the edge at " + p[0] + "," + p[1]);
            }
        }
        for (CityLayout.Side side : CityLayout.Side.values()) {
            assertEquals(1, segs.stream().filter(g -> g.side() == side && g.gate()).count(), side + " gates");
        }
    }

    @Test
    void theCurvedWallKeepsClearOfThePlotsAndHasItsGates() {
        CityOutline.Shape s = new CityOutline.Shape(BLOCKS, mountain().in(), CityOutline.WallType.CURVED);
        List<double[]> line = CityOutline.curve(s);
        for (double[] p : line) {
            int bx = Math.floorDiv((int) Math.floor(p[0]), CityLayout.ROAD_PERIOD);
            int bz = Math.floorDiv((int) Math.floor(p[1]), CityLayout.ROAD_PERIOD);
            if (s.has(bx, bz)) {
                int[] span = CityLayout.blockSpan(s, bx, bz);
                boolean inPlots = p[0] >= span[0] + 1 && p[0] <= span[1] && p[1] >= span[2] + 1 && p[1] <= span[3];
                assertFalse(inPlots, "the wall's middle in a block's plots at " + p[0] + "," + p[1]);
            }
        }
        int size = BLOCKS * CityLayout.ROAD_PERIOD + CityLayout.ROAD_WIDTH;
        int g = CityLayout.roadStart(BLOCKS / 2);
        // Each gate's middle column is on the wall and in its arch.
        int[][] gates = {{g, 0}, {size - 1, g}, {g, size - 1}, {0, g}};
        for (int[] at : gates) {
            assertTrue(CityLayout.inWallBand(s, at[0], at[1]), "gate column off the wall at " + at[0] + "," + at[1]);
            assertTrue(CityOutline.gateArch(s, at[0], at[1]));
        }
    }

    @Test
    void aShapedPlanReadsOnlyTheShapesGridAndFarLessThanTheSquare() {
        CityLayout.Site site = new CityLayout.Site(0, 0, false, BLOCKS / CityLayout.BLOCKS_PER_CELL);
        java.util.Set<Long> shaped = new java.util.HashSet<>();
        java.util.Set<Long> square = new java.util.HashSet<>();
        int first = CityTerrain.firstSample(CityLayout.WALL_OUTSET);
        CityTerrain.plan(site, (x, z) -> {
            int lx = x - site.originX();
            int lz = z - site.originZ();
            shaped.add(((long) x << 32) | (z & 0xffffffffL));
            CityTerrain.Plan box = new CityTerrain.Plan(0, null, null, site.cells(), CityLayout.WALL_OUTSET);
            boolean onGrid = (Math.floorMod(lx - first, 16) == 0 || lx == box.boxMax()) && (Math.floorMod(lz - first, 16) == 0 || lz == box.boxMax());
            assertTrue(onGrid, "a reading off the shape's grid at " + lx + "," + lz);
            return 70;
        }, 63, CityLayout.WALL_OUTSET, false, List.of(), mountain());
        CityTerrain.plan(site, (x, z) -> {
            square.add(((long) x << 32) | (z & 0xffffffffL));
            return 70;
        }, 63, CityLayout.WALL_OUTSET, false, List.of());
        assertTrue(shaped.size() * 2 < square.size(), shaped.size() + " readings shaped, " + square.size() + " square");
    }

    @Test
    void aShapedPlanEasesToTheMountainAndLeavesItsTopAlone() {
        CityOutline.Shape s = mountain();
        CityLayout.Site site = new CityLayout.Site(0, 0, false, BLOCKS / CityLayout.BLOCKS_PER_CELL);
        CityTerrain.Plan plan = CityTerrain.plan(site, (x, z) -> {
            int lx = x - site.originX();
            int lz = z - site.originZ();
            return lx < 8 * 16 && lz < 8 * 16 ? 130 : 70;
        }, 63, CityLayout.WALL_OUTSET, false, List.of(), s);
        assertEquals(CityTerrain.Kind.PLATE, CityTerrain.column(plan, 400, 400, 70).kind(), "the city's own ground");
        assertEquals(70, CityTerrain.column(plan, 400, 400, 70).low());
        assertEquals(CityTerrain.Kind.NONE, CityTerrain.column(plan, 10, 10, 130).kind(), "the mountain's top, far from the city");
        // Out from the built ground, the carve rises to meet the mountain by the end of its reach.
        int previous = Integer.MIN_VALUE;
        int slopes = 0;
        for (int x = 160; x >= 0; x--) {
            CityTerrain.Column c = CityTerrain.column(plan, x, 10, 130);
            if (c.kind() == CityTerrain.Kind.SLOPE) {
                assertTrue(c.high() >= previous, "the carve never falls going out, at " + x);
                assertTrue(c.high() <= 130);
                previous = c.high();
                slopes++;
            }
        }
        assertTrue(slopes > 20, "an easing into the mountain");
        assertEquals(130, previous, "met the mountain");
    }
}
