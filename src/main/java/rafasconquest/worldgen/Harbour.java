package rafasconquest.worldgen;

import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import rafasconquest.core.CityLayout;
import rafasconquest.core.HarbourCut;
import rafasconquest.core.SeatCities;

/**
 * A port city's harbour ({@link SeatCities.City#harbour}): outside the wall on its harbour side, a wharf
 * {@link #WHARF} blocks wide the length of the side, and from it a pier out over the water at the sea gate's avenue and
 * every second road either side of it. The {@link HarbourCut} clears any land between the wharf and the sea, so the
 * water starts at the wharf and a pier runs {@link #OVER_WATER} blocks out over it, as far as its cell reaches. All at
 * the city's plate height.
 * <p>
 * Each edge cell on that side builds its own stretch, and keeps every pier within the engine's 8-chunk reach of its
 * structure start. The cut is laid by the city's harbour tiles ({@link CityLayout.SlopeTile#harbour}).
 */
public final class Harbour {
    static final int WHARF = HarbourCut.WHARF;
    static final int PIER_WIDTH = 5;
    static final int OVER_WATER = 32;
    /** A pier with less than this over the water is not worth building. */
    static final int MIN_OVER_WATER = 8;
    /** Blocks between the lanes the cut looks for the sea along, and between its looks along each. */
    private static final int LANE = 8;

    private Harbour() {
    }

    /**
     * Adds one harbour tile's {@link HarbourCutPiece}: each column runs out to where the nearer of its two lanes found
     * the sea, a look past it so the cut opens into the water, or the cut's whole reach if neither did.
     */
    static void cut(Structure.GenerationContext ctx, CityLayout.SlopeTile t, int plate, StructurePiecesBuilder pieces) {
        CityLayout.Side side = sideOf(t.city());
        if (side == null) {
            return;
        }
        Frame f = new Frame(t.city(), side);
        boolean alongX = side == CityLayout.Side.NORTH || side == CityLayout.Side.SOUTH;
        int a0 = alongX ? t.minX() : t.minZ();
        int a1 = alongX ? t.maxX() : t.maxZ();
        int start = HarbourCut.start(rafasconquest.style.CityPlan.wallOutset(t.city()));
        int[] ends = new int[a1 - a0 + 1];
        int below = coast(ctx, f, a0, start);
        for (int lane = a0; lane <= a1; lane += LANE) {
            int next = Math.min(a1, lane + LANE);
            int above = coast(ctx, f, next, start);
            for (int a = lane; a <= next; a++) {
                ends[a - a0] = Math.max(below, above);
            }
            below = above;
        }
        int[] line = f.world(a0, start);
        int ox = t.city().originX();
        int oz = t.city().originZ();
        BoundingBox box = new BoundingBox(ox + t.minX(), plate - HarbourCut.DEEPEST, oz + t.minZ(),
                ox + t.maxX(), ctx.heightAccessor().getMaxBuildHeight() - 1, oz + t.maxZ());
        pieces.addPiece(new HarbourCutPiece(box, side, line[0], line[1], plate, ends));
    }

    /** How far out past the wharf the lane at {@code along} must be cut to open into the sea. */
    private static int coast(Structure.GenerationContext ctx, Frame f, int along, int start) {
        return HarbourCut.coast(d -> {
            int[] at = f.world(along, start + d - 1);
            return wet(ctx, at[0], at[1]);
        }, LANE);
    }

    /** Whether the noise terrain at (x, z) has water on top at sea level (not a lake up in the hills). */
    private static boolean wet(Structure.GenerationContext ctx, int x, int z) {
        var gen = ctx.chunkGenerator();
        int surface = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
        return surface <= gen.getSeaLevel()
                && gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState()) < surface;
    }

    /** The side a built city's harbour faces, or null for an inland city. */
    public static CityLayout.Side sideOf(CityLayout.Site site) {
        for (SeatCities.City c : ConquestRuntime.cities().inBox(site.x(), site.z(), site.x(), site.z())) {
            if (c.x() == site.x() && c.z() == site.z()) {
                return c.port() ? CityLayout.Side.values()[c.harbour()] : null;
            }
        }
        return null;
    }

    /** Adds the harbour's pieces cell (cellX, cellZ) builds, if any. */
    static void build(Structure.GenerationContext ctx, CityLayout.Site site, int cellX, int cellZ, int plate, StructurePiecesBuilder pieces) {
        CityLayout.Side side = sideOf(site);
        if (side == null) {
            return;
        }
        int last = site.cells() - 1;
        int cellAlong = switch (side) {
            case NORTH -> cellZ == 0 ? cellX : -1;
            case SOUTH -> cellZ == last ? cellX : -1;
            case WEST -> cellX == 0 ? cellZ : -1;
            case EAST -> cellX == last ? cellZ : -1;
        };
        if (cellAlong < 0) {
            return;
        }
        Frame f = new Frame(site, side);
        int wall = rafasconquest.style.CityPlan.wallOutset(site);
        // The furthest out (blocks past the square) this cell's start can reach: the edge of its 8th chunk out.
        CityLayout.District start = new CityLayout.District(site, cellX, cellZ);
        int reach = switch (side) {
            case NORTH -> site.originZ() - (((start.z() >> 4) - 8) << 4);
            case SOUTH -> ((((start.z() >> 4) + 8) << 4) + 15) - (site.originZ() + site.size() - 1);
            case WEST -> site.originX() - (((start.x() >> 4) - 8) << 4);
            case EAST -> ((((start.x() >> 4) + 8) << 4) + 15) - (site.originX() + site.size() - 1);
        };
        int wharfIn = wall + 1;
        int wharfOut = wall + WHARF;
        if (wharfOut > reach) {
            return;
        }
        pieces.addPiece(f.piece(CityLayout.cellMin(cellAlong), CityLayout.cellMax(cellAlong), wharfIn, wharfOut, plate, false));
        int blocks = site.blocksPerSide();
        int gate = blocks / 2;
        for (int k : CityLayout.roadsInCell(site.cells(), cellAlong)) {
            if (k <= 0 || k >= blocks || Math.floorMod(k - gate, 2) != 0) {
                continue;
            }
            int middle = CityLayout.roadStart(k) + CityLayout.ROAD_WIDTH / 2;
            int water = wharfOut + 1; // the cut floods right up to the wharf
            if (water + MIN_OVER_WATER > reach) {
                continue;
            }
            int end = Math.min(reach, water + OVER_WATER);
            pieces.addPiece(f.piece(middle - PIER_WIDTH / 2, middle + PIER_WIDTH / 2, wharfOut + 1, end, plate, true));
        }
    }

    /**
     * The end of the pier at the sea gate's avenue, as {@link #build} lays it: world {x, z, outX, outZ} (out: the way
     * along it to sea), or null for an inland city or one whose gate pier is too short to build.
     */
    public static int[] gatePier(CityLayout.Site site) {
        CityLayout.Side side = sideOf(site);
        if (side == null) {
            return null;
        }
        int gate = site.blocksPerSide() / 2;
        int last = site.cells() - 1;
        for (int cellAlong = 0; cellAlong <= last; cellAlong++) {
            boolean here = false;
            for (int k : CityLayout.roadsInCell(site.cells(), cellAlong)) {
                here |= k == gate;
            }
            if (!here) {
                continue;
            }
            int cellX = side == CityLayout.Side.WEST ? 0 : side == CityLayout.Side.EAST ? last : cellAlong;
            int cellZ = side == CityLayout.Side.NORTH ? 0 : side == CityLayout.Side.SOUTH ? last : cellAlong;
            CityLayout.District start = new CityLayout.District(site, cellX, cellZ);
            int reach = switch (side) {
                case NORTH -> site.originZ() - (((start.z() >> 4) - 8) << 4);
                case SOUTH -> ((((start.z() >> 4) + 8) << 4) + 15) - (site.originZ() + site.size() - 1);
                case WEST -> site.originX() - (((start.x() >> 4) - 8) << 4);
                case EAST -> ((((start.x() >> 4) + 8) << 4) + 15) - (site.originX() + site.size() - 1);
            };
            int water = rafasconquest.style.CityPlan.wallOutset(site) + WHARF + 1;
            if (water + MIN_OVER_WATER > reach) {
                return null;
            }
            int[] end = new Frame(site, side).world(CityLayout.roadStart(gate) + CityLayout.ROAD_WIDTH / 2, Math.min(reach, water + OVER_WATER));
            return switch (side) {
                case NORTH -> new int[]{end[0], end[1], 0, -1};
                case SOUTH -> new int[]{end[0], end[1], 0, 1};
                case WEST -> new int[]{end[0], end[1], -1, 0};
                case EAST -> new int[]{end[0], end[1], 1, 0};
            };
        }
        return null;
    }

    /** One harbour side: (along, out) to world, where along is city-local along the side and out is blocks past the square. */
    private record Frame(CityLayout.Site site, CityLayout.Side side) {
        int[] world(int along, int out) {
            int ox = site.originX();
            int oz = site.originZ();
            int far = site.size() - 1;
            return switch (side) {
                case NORTH -> new int[]{ox + along, oz - out};
                case SOUTH -> new int[]{ox + along, oz + far + out};
                case WEST -> new int[]{ox - out, oz + along};
                case EAST -> new int[]{ox + far + out, oz + along};
            };
        }

        HarbourPiece piece(int along0, int along1, int out0, int out1, int deckY, boolean pier) {
            int[] a = world(along0, out0);
            int[] b = world(along1, out1);
            return new HarbourPiece(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1]), deckY, pier);
        }
    }
}
