package rafasconquest.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        }, 63, CityLayout.WALL_OUTSET, false, List.of(), mountain().in());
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
        }, 63, CityLayout.WALL_OUTSET, false, List.of(), s.in());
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
