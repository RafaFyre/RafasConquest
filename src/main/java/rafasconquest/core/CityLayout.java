package rafasconquest.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where cities go and how each one is laid out.
 * <p>
 * A city is a planned square: a street grid with a 3-wide road every 32 blocks (including an edge road all round),
 * giving city blocks of 29 × 29, each split into four 14 × 14 plots. The square is cut into N × N cells (districts) of
 * 5 × 5 blocks; each cell is its own structure start (the town centre in the one holding the middle block, a district in
 * each of the others), which keeps every piece inside the engine's 128-block reach from its start. Every cell builds
 * its share of the same grid, so cells meet seamlessly. The constants and size-less methods describe a 3 × 3 city.
 * <p>
 * The cities built are the titles' seat cities ({@link SeatCities}), published from the world map. The old seeded
 * City-state sites ({@link #gridSite}, {@link #cityStateSitesInBox}) only place City-state factions now, with no city.
 */
public final class CityLayout {
    public static final int ROAD_PERIOD = 32;
    public static final int ROAD_WIDTH = 3;
    /** Two plots per block side, with a 1-block gap between them. */
    public static final int PLOT_SIZE = (ROAD_PERIOD - ROAD_WIDTH - 1) / 2;
    public static final int BLOCKS_PER_CELL = 5;
    public static final int CELLS_PER_SIDE = 3;
    /** The cities built, from the world map; set from the server thread when the overworld loads. */
    private static volatile java.util.function.BiFunction<int[], int[], List<SeatCities.City>> builtCities = (min, max) -> List.of();
    public static final int BLOCKS_PER_SIDE = BLOCKS_PER_CELL * CELLS_PER_SIDE;
    /** The block holding the town centre instead of plots. */
    public static final int CENTER_BLOCK = BLOCKS_PER_SIDE / 2;
    /** Side length of the whole city, edge roads included. */
    public static final int SIZE = BLOCKS_PER_SIDE * ROAD_PERIOD + ROAD_WIDTH;
    public static final int HALF_EXTENT = SIZE / 2;
    /** Half the side of the largest city (a 9 × 9 metropolis), for searches that must find any city nearby. */
    public static final int MAX_HALF_EXTENT = (9 * BLOCKS_PER_CELL * ROAD_PERIOD + ROAD_WIDTH) / 2;
    /** Distance between cell centres, and so between district starts. */
    public static final int DISTRICT_SPACING = BLOCKS_PER_CELL * ROAD_PERIOD;
    /** Extra gap kept between a city's edge and a Capital or Farm. */
    public static final int CLEARANCE = 64;
    /** The road that runs out through a gate on every side: the avenue beside the town centre. */
    public static final int GATE_ROAD = BLOCKS_PER_SIDE / 2;
    public static final int WALL_WIDTH = 5;
    /** How far the wall stands out past the city square: it covers the 3-wide edge road and 2 blocks beyond. */
    public static final int WALL_OUTSET = WALL_WIDTH - ROAD_WIDTH;

    /**
     * One wall segment, in city-local coordinates. The wall stands on the edge road band plus {@link #WALL_OUTSET}
     * blocks outside it, and is laid as a pinwheel: each side runs clockwise for 15 segments of 32. The first segment
     * of a side is a corner, {@link #WALL_OUTSET} longer at its start, so it also covers the corner the previous side
     * leaves open: 2 + 15 × 32 + 5 = 487 closes exactly. {@code quarterTurns} rotates the template (whose outer face
     * is template z = 0) clockwise.
     */
    public record WallSegment(Side side, int index, int originX, int originZ, int quarterTurns, boolean gate, boolean corner, int blockX, int blockZ) {
        /** Template length along the wall. */
        public int length() {
            return ROAD_PERIOD + (corner() ? WALL_OUTSET : 0);
        }
    }

    public enum Side {
        NORTH, EAST, SOUTH, WEST
    }

    private CityLayout() {
    }

    /**
     * A city's centre. {@code capital} cities are Empire capitals (at the Capital sites); the rest are City-state
     * homes from the city grid. Both are built the same way.
     */
    public record Site(int x, int z, boolean capital, int cells) {
        /** A 3 × 3 city. */
        public Site(int x, int z, boolean capital) {
            this(x, z, capital, CELLS_PER_SIDE);
        }

        /** City blocks along a side. */
        public int blocksPerSide() {
            return cells * BLOCKS_PER_CELL;
        }

        /** Side length, edge roads included. */
        public int size() {
            return blocksPerSide() * ROAD_PERIOD + ROAD_WIDTH;
        }

        public int halfExtent() {
            return size() / 2;
        }

        /** The block holding the town centre. */
        public int centerBlock() {
            return blocksPerSide() / 2;
        }

        /** The cell holding the town centre: the city's own structure start. */
        public int centerCell() {
            return centerBlock() / BLOCKS_PER_CELL;
        }

        /** World x of the city's west edge (local 0). */
        public int originX() {
            return x - halfExtent();
        }

        /** World z of the city's north edge (local 0). */
        public int originZ() {
            return z - halfExtent();
        }
    }

    /**
     * One of the city's N × N cells, its structure start at the cell's middle. The cell holding the town centre is the
     * city's own start; the others are districts.
     */
    public record District(Site city, int cellX, int cellZ) {
        public int x() {
            return start(city.cells(), cellX, city.originX(), wallOutsets.applyAsInt(city));
        }

        public int z() {
            return start(city.cells(), cellZ, city.originZ(), wallOutsets.applyAsInt(city));
        }
    }

    /** How far each city's wall stands out past its square; set from the style folders when the overworld loads. */
    private static volatile java.util.function.ToIntFunction<Site> wallOutsets = site -> WALL_OUTSET;

    public static void publishWallOutsets(java.util.function.ToIntFunction<Site> outsets) {
        wallOutsets = outsets;
    }

    /** How far a city's wall stands out past its square. */
    public static int wallOutset(Site site) {
        return wallOutsets.applyAsInt(site);
    }

    /**
     * Where each city's outside noble district ({@link NobleAnnex}) shapes the land, city-local {minX, minZ, maxX,
     * maxZ}, or null for none; set from the style folders when the overworld loads.
     */
    private static volatile java.util.function.Function<Site, int[]> annexRegions = site -> null;

    public static void publishAnnexRegions(java.util.function.Function<Site, int[]> regions) {
        annexRegions = regions;
    }

    /** The side each port city's harbour faces, or null for an inland city; set when the overworld loads. */
    private static volatile java.util.function.Function<Site, Side> harbourSides = site -> null;

    public static void publishHarbourSides(java.util.function.Function<Site, Side> sides) {
        harbourSides = sides;
    }

    /** The city-local box a port's {@link HarbourCut} may clear, or null for an inland city. */
    public static int[] harbourCut(Site site) {
        Side side = harbourSides.apply(site);
        return side == null ? null : HarbourCut.box(side, site.size(), wallOutsets.applyAsInt(site));
    }

    /**
     * World coordinate, along one axis, of the start of a cell: its middle, except that an edge cell's start moves
     * outward, by whole chunks, until its terrain's slope is within the engine's 8-chunk reach of it, as long as the
     * cell's own far road stays in reach too.
     */
    static int start(int cells, int cell, int origin, int outset) {
        int middle = origin + cell * DISTRICT_SPACING + DISTRICT_SPACING / 2 + 1;
        int chunk = middle >> 4;
        int reach = 8;
        if (cells >= 2 && cell == 0) {
            int slopeEnd = (origin + CityTerrain.ownedMin(cells, 0, outset)) >> 4;
            int farRoad = (origin + cellMax(0)) >> 4;
            chunk = Math.max(farRoad - reach, Math.min(chunk, slopeEnd + reach));
        } else if (cells >= 2 && cell == cells - 1) {
            int slopeEnd = (origin + CityTerrain.ownedMax(cells, cell, outset)) >> 4;
            int nearRoad = (origin + cellMin(cell)) >> 4;
            chunk = Math.min(nearRoad + reach, Math.max(chunk, slopeEnd - reach));
        }
        return chunk == middle >> 4 ? middle : (chunk << 4) + 8;
    }

    /** Road indices (0 .. BLOCKS_PER_SIDE) a cell builds along one axis. The last cell also builds the far edge road. */
    public static List<Integer> roadsInCell(int cell) {
        return roadsInCell(CELLS_PER_SIDE, cell);
    }

    /** The same, for a city {@code cells} cells a side. */
    public static List<Integer> roadsInCell(int cells, int cell) {
        List<Integer> roads = new ArrayList<>();
        for (int k = cell * BLOCKS_PER_CELL; k < (cell + 1) * BLOCKS_PER_CELL; k++) {
            roads.add(k);
        }
        if (cell == cells - 1) {
            roads.add(cells * BLOCKS_PER_CELL);
        }
        return roads;
    }

    /** Block indices (0 .. BLOCKS_PER_SIDE - 1) a cell builds along one axis. */
    public static List<Integer> blocksInCell(int cell) {
        List<Integer> blocks = new ArrayList<>();
        for (int k = cell * BLOCKS_PER_CELL; k < (cell + 1) * BLOCKS_PER_CELL; k++) {
            blocks.add(k);
        }
        return blocks;
    }

    /** Local coordinate of road k's first block. */
    public static int roadStart(int k) {
        return k * ROAD_PERIOD;
    }

    /** Local coordinate of block k's first block (just past its road). */
    public static int blockStart(int k) {
        return k * ROAD_PERIOD + ROAD_WIDTH;
    }

    /** Width of the ring road running just inside the wall, all the way round. */
    public static final int RING_ROAD_WIDTH = ROAD_WIDTH;
    /**
     * How much wider than the other roads the gate avenue is (5 to their 3). It widens toward the origin, into the block
     * before it, so the town centre's block and the barracks' beside it stay whole.
     */
    public static final int AVENUE_EXTRA = 2;

    /**
     * Local [min, max] along one axis of what block k can build on, in a city {@code blocks} blocks a side: the block
     * less the ring road on the city's edge blocks and the avenue's extra width on the block before it.
     */
    public static int[] blockSpan(int blocks, int k) {
        int min = blockStart(k);
        int max = min + ROAD_PERIOD - ROAD_WIDTH - 1;
        if (k == 0) {
            min += RING_ROAD_WIDTH;
        }
        if (k == blocks - 1) {
            max -= RING_ROAD_WIDTH;
        }
        if (k == blocks / 2 - 1) {
            max -= AVENUE_EXTRA;
        }
        return new int[]{min, max};
    }

    /** Local extent [min, max] of a cell along one axis, including the road on its far side. */
    public static int cellMin(int cell) {
        return roadStart(cell * BLOCKS_PER_CELL);
    }

    public static int cellMax(int cell) {
        return roadStart((cell + 1) * BLOCKS_PER_CELL) + ROAD_WIDTH - 1;
    }

    /** All wall segments, every side, in clockwise order. */
    public static List<WallSegment> wallSegments() {
        return wallSegments(CELLS_PER_SIDE);
    }

    /** All wall segments of a square city {@code cells} cells a side. */
    public static List<WallSegment> wallSegments(int cells) {
        return wallSegments(CityOutline.Shape.full(cells * BLOCKS_PER_CELL, CityOutline.WallType.POLYGON));
    }

    /**
     * All wall segments along a city's shape, clockwise: one on each block edge of its edge, on that edge's road and
     * {@link #WALL_OUTSET} past it. The first after an outward bend is a corner, starting {@link #WALL_OUTSET} early to
     * close it; after an inward bend the segments overlap by as much. The gates stand where the avenues meet the square.
     */
    public static List<WallSegment> wallSegments(CityOutline.Shape shape) {
        List<WallSegment> all = new ArrayList<>();
        int blocks = shape.blocks();
        int gate = blocks / 2;
        int out = WALL_OUTSET;
        for (CityOutline.Run run : CityOutline.runs(shape)) {
            boolean edge = CityOutline.onSquareEdge(run, blocks);
            for (int k = 0; k < run.length(); k++) {
                int[] b = run.block(k);
                boolean corner = k == 0 && run.convexStart();
                int lead = corner ? out : 0;
                int line = run.line() * ROAD_PERIOD;
                all.add(switch (run.face()) {
                    case NORTH -> new WallSegment(run.face(), k, b[0] * ROAD_PERIOD - lead, line - out, 0, edge && b[0] == gate, corner, b[0], b[1]);
                    case EAST -> new WallSegment(run.face(), k, line + ROAD_WIDTH - 1 + out, b[1] * ROAD_PERIOD - lead, 1, edge && b[1] == gate, corner, b[0], b[1]);
                    case SOUTH -> new WallSegment(run.face(), k, (b[0] + 1) * ROAD_PERIOD + ROAD_WIDTH - 1 + lead, line + ROAD_WIDTH - 1 + out, 2,
                            edge && b[0] == gate - 1, corner, b[0], b[1]);
                    case WEST -> new WallSegment(run.face(), k, line - out, (b[1] + 1) * ROAD_PERIOD + ROAD_WIDTH - 1 + lead, 3,
                            edge && b[1] == gate - 1, corner, b[0], b[1]);
                });
            }
        }
        return all;
    }

    /** The wall segments a cell builds, in clockwise order along each side. */
    public static List<WallSegment> wallSegments(int cellX, int cellZ) {
        return wallSegments(CELLS_PER_SIDE, cellX, cellZ);
    }

    public static List<WallSegment> wallSegments(int cells, int cellX, int cellZ) {
        return wallSegments(CityOutline.Shape.full(cells * BLOCKS_PER_CELL, CityOutline.WallType.POLYGON), cellX, cellZ);
    }

    /** The wall segments a cell builds: those on the edges of its own blocks. */
    public static List<WallSegment> wallSegments(CityOutline.Shape shape, int cellX, int cellZ) {
        List<WallSegment> mine = new ArrayList<>();
        for (WallSegment seg : wallSegments(shape)) {
            if (seg.blockX() / BLOCKS_PER_CELL == cellX && seg.blockZ() / BLOCKS_PER_CELL == cellZ) {
                mine.add(seg);
            }
        }
        return mine;
    }

    /** The side a port city's harbour faces, or null for an inland city. */
    public static Side harbourSide(Site site) {
        return harbourSides.apply(site);
    }

    /**
     * City-local {minX, maxX, minZ, maxZ} of what block (bx, bz) of a shaped city can build on: as
     * {@link #blockSpan(int, int)}, less the ring road along each side its shape's edge (the wall) runs.
     */
    public static int[] blockSpan(CityOutline.Shape shape, int bx, int bz) {
        int avenue = shape.blocks() / 2 - 1;
        int x0 = blockStart(bx) + (shape.has(bx - 1, bz) ? 0 : RING_ROAD_WIDTH);
        int x1 = blockStart(bx) + ROAD_PERIOD - ROAD_WIDTH - 1 - (shape.has(bx + 1, bz) ? 0 : RING_ROAD_WIDTH) - (bx == avenue ? AVENUE_EXTRA : 0);
        int z0 = blockStart(bz) + (shape.has(bx, bz - 1) ? 0 : RING_ROAD_WIDTH);
        int z1 = blockStart(bz) + ROAD_PERIOD - ROAD_WIDTH - 1 - (shape.has(bx, bz + 1) ? 0 : RING_ROAD_WIDTH) - (bz == avenue ? AVENUE_EXTRA : 0);
        return new int[]{x0, x1, z0, z1};
    }

    /**
     * City-local (x, z) of template block (tx, tz) for a segment, matching vanilla's clockwise template rotation
     * about the template origin.
     */
    public static int[] wallBlock(WallSegment seg, int tx, int tz) {
        return switch (seg.quarterTurns()) {
            case 0 -> new int[]{seg.originX() + tx, seg.originZ() + tz};
            case 1 -> new int[]{seg.originX() - tz, seg.originZ() + tx};
            case 2 -> new int[]{seg.originX() - tx, seg.originZ() - tz};
            default -> new int[]{seg.originX() + tz, seg.originZ() - tx};
        };
    }

    /** True if city-local (x, z) is on the wall: the outermost road band and the {@link #WALL_OUTSET} blocks past it. */
    public static boolean inWallBand(int localX, int localZ) {
        return inWallBand(SIZE, localX, localZ);
    }

    /** The same, for a city {@code size} blocks a side. */
    public static boolean inWallBand(int size, int localX, int localZ) {
        if (localX < -WALL_OUTSET || localZ < -WALL_OUTSET || localX >= size + WALL_OUTSET || localZ >= size + WALL_OUTSET) {
            return false;
        }
        int inner = size - ROAD_WIDTH;
        return localX < ROAD_WIDTH || localZ < ROAD_WIDTH || localX >= inner || localZ >= inner;
    }

    /**
     * True if city-local (x, z) lies on a shaped city's wall: within the curved wall's thickness, or on an edge road of
     * its shape and {@link #WALL_OUTSET} either side (a little generous at the bends).
     */
    public static boolean inWallBand(CityOutline.Shape shape, int lx, int lz) {
        if (shape.drawn()) {
            return Math.abs(CityOutline.wallDistance(shape, lx, lz)) <= CityOutline.CURVE_WIDTH / 2.0
                    || !Double.isNaN(CityOutline.towerDistance(shape, lx, lz));
        }
        int out = WALL_OUTSET;
        for (int i = Math.floorDiv(lx - ROAD_WIDTH + 1 - out, ROAD_PERIOD); i <= Math.floorDiv(lx + out, ROAD_PERIOD); i++) {
            for (int b = Math.floorDiv(lz - ROAD_WIDTH + 1 - out, ROAD_PERIOD); b <= Math.floorDiv(lz + out, ROAD_PERIOD); b++) {
                // A west/east edge on road line i beside block row b, and a north/south one on road line i beside block column b.
                boolean xs = lx >= i * ROAD_PERIOD - out && lx <= i * ROAD_PERIOD + ROAD_WIDTH - 1 + out;
                boolean zs = lz >= b * ROAD_PERIOD - out && lz <= (b + 1) * ROAD_PERIOD + ROAD_WIDTH - 1 + out;
                if (xs && zs && shape.has(i - 1, b) != shape.has(i, b)) {
                    return true;
                }
            }
        }
        for (int j = Math.floorDiv(lz - ROAD_WIDTH + 1 - out, ROAD_PERIOD); j <= Math.floorDiv(lz + out, ROAD_PERIOD); j++) {
            for (int b = Math.floorDiv(lx - ROAD_WIDTH + 1 - out, ROAD_PERIOD); b <= Math.floorDiv(lx + out, ROAD_PERIOD); b++) {
                boolean zs = lz >= j * ROAD_PERIOD - out && lz <= j * ROAD_PERIOD + ROAD_WIDTH - 1 + out;
                boolean xs = lx >= b * ROAD_PERIOD - out && lx <= (b + 1) * ROAD_PERIOD + ROAD_WIDTH - 1 + out;
                if (xs && zs && shape.has(b, j - 1) != shape.has(b, j)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The city whose wall band contains world (x, z), if any. */
    public static Optional<Site> wallAt(long seed, WorldSettings s, int x, int z) {
        int r = MAX_HALF_EXTENT + WALL_OUTSET + 1 + CityOutline.CURVE_OUT + CityOutline.CURVE_WIDTH;
        for (Site city : allSitesInBox(seed, s, x - r, z - r, x + r, z + r)) {
            if (inWallBand(CityOutline.of(city), x - city.originX(), z - city.originZ())) {
                return Optional.of(city);
            }
        }
        return Optional.empty();
    }

    /** True if any block of the chunk lies on some city's wall. Cheap; safe on any thread. */
    public static boolean chunkTouchesWall(long seed, WorldSettings s, int chunkX, int chunkZ) {
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        int r = MAX_HALF_EXTENT + WALL_OUTSET + 1;
        for (Site city : allSitesInBox(seed, s, minX - r, minZ - r, minX + 15 + r, minZ + 15 + r)) {
            int lx0 = minX - city.originX();
            int lz0 = minZ - city.originZ();
            int lo = -WALL_OUTSET;
            int hi = city.size() + WALL_OUTSET;
            boolean overlapsCity = lx0 + 15 >= lo && lz0 + 15 >= lo && lx0 < hi && lz0 < hi;
            int inner = city.size() - ROAD_WIDTH;
            boolean insideInner = lx0 >= ROAD_WIDTH && lz0 >= ROAD_WIDTH && lx0 + 15 < inner && lz0 + 15 < inner;
            if (overlapsCity && !insideInner) {
                return true;
            }
        }
        return false;
    }

    /** True if any block of the chunk lies inside some city's square (its walls included). Cheap; safe on any thread. */
    public static boolean chunkInCity(long seed, WorldSettings s, int chunkX, int chunkZ) {
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        int r = MAX_HALF_EXTENT + WALL_OUTSET + 1;
        for (Site city : allSitesInBox(seed, s, minX - r, minZ - r, minX + 15 + r, minZ + 15 + r)) {
            int lx0 = minX - city.originX();
            int lz0 = minZ - city.originZ();
            int lo = -WALL_OUTSET;
            int hi = city.size() + WALL_OUTSET;
            if (lx0 + 15 >= lo && lz0 + 15 >= lo && lx0 < hi && lz0 < hi) {
                return true;
            }
        }
        return false;
    }

    public static Optional<Site> gridSite(long seed, WorldSettings s, int cellX, int cellZ) {
        if (!s.citiesEnabled()) {
            return Optional.empty();
        }
        int size = s.cityCellSize();
        int span = Math.max(1, size - 2 * s.cityCellMargin());
        long h = SeedHash.hash(seed, SeedHash.SALT_CITY, cellX, cellZ);
        int x = cellX * size + s.cityCellMargin() + SeedHash.intInRange(h, 0, span - 1);
        int z = cellZ * size + s.cityCellMargin() + SeedHash.intInRange(SeedHash.mix(h), 0, span - 1);
        if (Math.sqrt((double) x * x + (double) z * z) < s.eyeRadius() + HALF_EXTENT) {
            return Optional.empty();
        }
        // Capitals are whole cities too, so keep a full city width (plus clearance) away from them. Their seeded
        // sites: a Capital that moves to land keeps clear of City-states itself.
        int clear = SIZE + CLEARANCE;
        for (CapitalLayout.Site capital : CapitalLayout.rawSitesInBox(seed, s, x - clear, z - clear, x + clear, z + clear)) {
            if (Math.abs(capital.x() - x) <= clear && Math.abs(capital.z() - z) <= clear) {
                return Optional.empty();
            }
        }
        return Optional.of(new Site(x, z, false));
    }

    /** Publishes the world's seat cities: those whose square reaches into a box ({min x, min z}, {max x, max z}). */
    public static void publishBuilt(java.util.function.BiFunction<int[], int[], List<SeatCities.City>> cities) {
        builtCities = cities;
    }

    /**
     * Every city built, whose centre lies in the box: the titles' seat cities. A kingdom's or empire's is built whatever
     * its biome ({@code capital}).
     */
    public static List<Site> allSitesInBox(long seed, WorldSettings s, int minX, int minZ, int maxX, int maxZ) {
        List<Site> sites = new ArrayList<>();
        for (SeatCities.City c : builtCities.apply(new int[]{minX, minZ}, new int[]{maxX, maxZ})) {
            if (c.x() >= minX && c.x() <= maxX && c.z() >= minZ && c.z() <= maxZ) {
                sites.add(new Site(c.x(), c.z(), c.tier().ordinal() >= TitleMap.Tier.KINGDOM.ordinal(), c.districts()));
            }
        }
        return sites;
    }

    /**
     * Every old seeded City-state site with minX <= x <= maxX and minZ <= z <= maxZ: where City-state factions start,
     * with no city built there (cities are the titles' seats now).
     */
    public static List<Site> cityStateSitesInBox(long seed, WorldSettings s, int minX, int minZ, int maxX, int maxZ) {
        List<Site> sites = new ArrayList<>();
        if (!s.citiesEnabled()) {
            return sites;
        }
        int size = s.cityCellSize();
        for (int cx = Math.floorDiv(minX, size); cx <= Math.floorDiv(maxX, size); cx++) {
            for (int cz = Math.floorDiv(minZ, size); cz <= Math.floorDiv(maxZ, size); cz++) {
                gridSite(seed, s, cx, cz)
                        .filter(site -> site.x() >= minX && site.x() <= maxX && site.z() >= minZ && site.z() <= maxZ)
                        .ifPresent(sites::add);
            }
        }
        return sites;
    }

    /** The city (City-state or capital) whose centre block lies in this chunk, if any. */
    public static Optional<Site> siteInChunk(long seed, WorldSettings s, int chunkX, int chunkZ) {
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        int r = MAX_HALF_EXTENT + 8 * 16; // an edge cell's start may stand out past the square
        for (Site city : allSitesInBox(seed, s, minX - r, minZ - r, minX + 15 + r, minZ + 15 + r)) {
            District centre = new District(city, city.centerCell(), city.centerCell());
            if (centre.x() >= minX && centre.x() <= minX + 15 && centre.z() >= minZ && centre.z() <= minZ + 15) {
                return Optional.of(city);
            }
        }
        return Optional.empty();
    }

    /** A city's cells other than the one holding its town centre. */
    public static List<District> districts(Site city) {
        List<District> districts = new ArrayList<>();
        for (int cz = 0; cz < city.cells(); cz++) {
            for (int cx = 0; cx < city.cells(); cx++) {
                if (cx != city.centerCell() || cz != city.centerCell()) {
                    districts.add(new District(city, cx, cz));
                }
            }
        }
        return districts;
    }

    /** The district whose start block lies in this chunk, if any. */
    public static Optional<District> districtInChunk(long seed, WorldSettings s, int chunkX, int chunkZ) {
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        int r = MAX_HALF_EXTENT + 8 * 16; // an edge cell's start may stand out past the square
        for (Site city : allSitesInBox(seed, s, minX - r, minZ - r, minX + 15 + r, minZ + 15 + r)) {
            for (District d : districts(city)) {
                if (d.x() >= minX && d.x() <= minX + 15 && d.z() >= minZ && d.z() <= minZ + 15) {
                    return Optional.of(d);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * A stretch of a city's outer slope ({@link CityTerrain#slopeTiles}), its own structure start at its middle so the
     * slope can run further than an edge cell reaches; or, with {@code annex}, a stretch of its outside noble district
     * and the land about it, which also builds that district's pieces whose middles it holds. {@code minX}..{@code maxZ}
     * are city-local.
     */
    public record SlopeTile(Site city, int minX, int minZ, int maxX, int maxZ, boolean annex, boolean harbour) {
        public boolean holds(int lx, int lz) {
            return lx >= minX && lx <= maxX && lz >= minZ && lz <= maxZ;
        }

        public int x() {
            return city.originX() + Math.floorDiv(minX + maxX, 2);
        }

        public int z() {
            return city.originZ() + Math.floorDiv(minZ + maxZ, 2);
        }
    }

    public static List<SlopeTile> slopeTiles(Site city) {
        List<SlopeTile> tiles = new ArrayList<>();
        for (int[] t : CityTerrain.slopeTiles(city.cells(), wallOutsets.applyAsInt(city))) {
            tiles.add(new SlopeTile(city, t[0], t[1], t[2], t[3], false, false));
        }
        tiles.addAll(annexTiles(city));
        int[] h = harbourCut(city);
        if (h != null) {
            for (int[] t : CityTerrain.tiles(h[0], h[1], h[2], h[3])) {
                tiles.add(new SlopeTile(city, t[0], t[1], t[2], t[3], false, true));
            }
        }
        return tiles;
    }

    /** The tiles of a city's outside noble district and the land about it, none if it has none. */
    public static List<SlopeTile> annexTiles(Site city) {
        int[] r = annexRegions.apply(city);
        List<SlopeTile> tiles = new ArrayList<>();
        if (r != null) {
            for (int[] t : CityTerrain.tiles(r[0], r[1], r[2], r[3])) {
                tiles.add(new SlopeTile(city, t[0], t[1], t[2], t[3], true, false));
            }
        }
        return tiles;
    }

    /** The slope tiles whose start blocks lie in this chunk: a harbour tile's may share one with a slope tile's. */
    public static List<SlopeTile> slopeTilesInChunk(long seed, WorldSettings s, int chunkX, int chunkZ) {
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        // shortcut: assumes no style's wall stands more than ~130 blocks out past the square.
        int r = MAX_HALF_EXTENT + 128 + CityTerrain.BOX_MARGIN + Math.max(CityTerrain.SLOPE_REACH + NobleAnnex.MAX_REACH, HarbourCut.REACH + HarbourCut.WHARF);
        List<SlopeTile> found = new ArrayList<>();
        for (Site city : allSitesInBox(seed, s, minX - r, minZ - r, minX + 15 + r, minZ + 15 + r)) {
            for (SlopeTile t : slopeTiles(city)) {
                if (t.x() >= minX && t.x() <= minX + 15 && t.z() >= minZ && t.z() <= minZ + 15) {
                    found.add(t);
                }
            }
        }
        return found;
    }

    /** True if (x, z) lies within a city's footprint plus {@code margin} blocks. Site-level, so it ignores biome checks. */
    public static boolean nearCity(long seed, WorldSettings s, int x, int z, int margin) {
        int search = MAX_HALF_EXTENT + 1 + margin;
        for (Site city : allSitesInBox(seed, s, x - search, z - search, x + search, z + search)) {
            int r = city.halfExtent() + 1 + margin;
            if (Math.abs(city.x() - x) <= r && Math.abs(city.z() - z) <= r) {
                return true;
            }
        }
        return false;
    }
}
