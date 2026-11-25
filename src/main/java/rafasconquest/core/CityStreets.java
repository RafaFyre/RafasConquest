package rafasconquest.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A city's streets, as a medieval town's grew: the straight avenues from each gate to the middle (built as before), and
 * ring streets, one just inside the wall and more inward about every {@link #GAP} blocks, each following the wall and
 * bending with the land. They take the place of the old 32-block grid; houses fill the ground between them.
 * <p>
 * The rings are the contour lines of a <b>walking distance</b> in from the wall, measured over the city's levelled
 * ground on a {@link #CELL}-block raster: going up or down a level costs {@link #CLIMB} blocks more than the flat, so on
 * a hillside the rings draw closer together and swing along the slope, as streets do. It is worked out from the city's
 * shape and ground alone, so every cell of a city, and the server later, agree on it. Coordinates are city-local.
 */
public final class CityStreets {
    /** The raster's cell, in blocks. */
    static final int CELL = 2;

    /**
     * Where the first ring runs (its middle), in walking distance: the first column inside the wall stands a cell
     * ({@link #CELL}) in, so the ring takes the 3 columns at 2, 3 and 4, the old ring road's place.
     */
    static final double FIRST = 3;
    /** How far apart the rings run, in walking distance. */
    public static final double GAP = 96;
    /** A ring's width in blocks. */
    static final double WIDTH = 3;
    /** Extra walking distance for each level climbed or dropped. */
    static final double CLIMB = 4;

    /** The city's ground level at city-local (x, z), as its terrain plan levelled it. */
    @FunctionalInterface
    public interface Levels {
        int at(int lx, int lz);
    }

    /** The walking distance in from the wall, every {@link #CELL} blocks over the city's square ({@code n} a side). */
    public record Field(int n, float[] dist, CityOutline.Shape shape) {
        /** The distance at a column's middle, between the raster's cell middles. */
        double at(double lx, double lz) {
            // Cell i was read at column i * CELL + CELL / 2.
            double fx = Math.max(0, Math.min(n - 1, (lx - CELL / 2) / (double) CELL));
            double fz = Math.max(0, Math.min(n - 1, (lz - CELL / 2) / (double) CELL));
            int i = Math.min(n - 2, (int) fx);
            int j = Math.min(n - 2, (int) fz);
            double tx = fx - i;
            double tz = fz - j;
            double a = dist[j * n + i] * (1 - tx) + dist[j * n + i + 1] * tx;
            double b = dist[(j + 1) * n + i] * (1 - tx) + dist[(j + 1) * n + i + 1] * tx;
            return a * (1 - tz) + b * tz;
        }

        /** The ring city-local column (lx, lz) lies on (0 the first, just inside the wall), or -1 if none. */
        public int ring(int lx, int lz) {
            if (!interior(shape, lx, lz)) {
                return -1;
            }
            double d = at(lx, lz);
            // The distance rises faster on a slope: the band is held to the ring's width in blocks, not distance.
            double g = Math.hypot(at(lx + 1, lz) - at(lx - 1, lz), at(lx, lz + 1) - at(lx, lz - 1)) / 2;
            g = Math.max(0.5, Math.min(1 + CLIMB, g));
            int k = (int) Math.max(0, Math.round((d - FIRST) / GAP));
            double c = FIRST + k * GAP;
            return Math.abs(d - c) <= WIDTH / 2 * g ? k : -1;
        }
    }

    private static final Map<Long, Field> FIELDS = new ConcurrentHashMap<>();
    private static final int MAX_CACHED = 256;
    private static volatile java.util.function.Function<CityLayout.Site, Levels> levels = site -> null;

    private CityStreets() {
    }

    /** Where a city's ground levels come from outside world generation (its terrain plan); set when the overworld loads. */
    public static void publish(java.util.function.Function<CityLayout.Site, Levels> source) {
        levels = source;
        FIELDS.clear();
    }

    /** A city's streets field: from {@code ground} (world generation hands its plan's), else the published source. */
    public static Field of(CityLayout.Site site, Levels ground) {
        long key = ((long) site.originX() << 32 ^ (site.originZ() & 0xffffffffL)) * 31 + site.cells();
        Field cached = FIELDS.get(key);
        if (cached != null) {
            return cached;
        }
        Levels l = ground != null ? ground : levels.apply(site);
        if (l == null) {
            l = (x, z) -> 0;
        }
        if (FIELDS.size() >= MAX_CACHED) {
            FIELDS.clear();
        }
        Levels use = l;
        return FIELDS.computeIfAbsent(key, k -> field(CityOutline.of(site), use, site.size()));
    }

    public static Field of(CityLayout.Site site) {
        return of(site, null);
    }

    /**
     * Whether city-local (lx, lz) lies inside the city's wall: on a block it builds, or a road between two it builds;
     * clear of a curved wall's thickness by a block.
     */
    public static boolean interior(CityOutline.Shape shape, int lx, int lz) {
        if (shape.radii() != null) {
            double wall = shape.walls() == CityOutline.WallType.POLYGON ? CityOutline.TOWER_RADIUS : CityOutline.CURVE_WIDTH / 2.0;
            return shape.inside(lx + 0.5, lz + 0.5, wall + 1);
        }
        int p = CityLayout.ROAD_PERIOD;
        int bx = Math.floorDiv(lx, p);
        int bz = Math.floorDiv(lz, p);
        boolean roadX = lx - bx * p < CityLayout.ROAD_WIDTH; // on road bx, west of block bx
        boolean roadZ = lz - bz * p < CityLayout.ROAD_WIDTH;
        boolean in = shape.has(bx, bz) && (!roadX || shape.has(bx - 1, bz)) && (!roadZ || shape.has(bx, bz - 1))
                && (!roadX || !roadZ || shape.has(bx - 1, bz - 1));
        if (in && shape.curved()) {
            float d = CityOutline.wallDistance(shape, lx, lz);
            return Float.isNaN(d) || d < -(CityOutline.CURVE_WIDTH / 2.0 + 1);
        }
        return in;
    }

    /** The walking distance field: from every cell outside the wall (0), in over the ground, climbs costing more. */
    static Field field(CityOutline.Shape shape, Levels levels, int size) {
        int n = (size + CELL - 1) / CELL + 1;
        float[] dist = new float[n * n];
        int[] level = new int[n * n];
        Arrays.fill(dist, Float.MAX_VALUE);
        PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int lx = i * CELL + CELL / 2;
                int lz = j * CELL + CELL / 2;
                level[j * n + i] = levels.at(lx, lz);
                if (!interior(shape, lx, lz)) {
                    dist[j * n + i] = 0;
                    open.add(new long[]{0, j * n + i});
                }
            }
        }
        double diag = Math.sqrt(2) * CELL;
        while (!open.isEmpty()) {
            long[] top = open.poll();
            int k = (int) top[1];
            float d = dist[k];
            if (Float.floatToIntBits(d) != top[0]) {
                continue; // a stale entry: the cell was reached shorter since
            }
            int i = k % n;
            int j = k / n;
            for (int dj = -1; dj <= 1; dj++) {
                for (int di = -1; di <= 1; di++) {
                    int a = i + di;
                    int b = j + dj;
                    if ((di == 0 && dj == 0) || a < 0 || b < 0 || a >= n || b >= n) {
                        continue;
                    }
                    int m = b * n + a;
                    float step = (float) ((di != 0 && dj != 0 ? diag : CELL) + CLIMB * Math.abs(level[m] - level[k]));
                    if (d + step < dist[m]) {
                        dist[m] = d + step;
                        open.add(new long[]{Float.floatToIntBits(dist[m]), m});
                    }
                }
            }
        }
        return new Field(n, dist, shape);
    }

    /**
     * Points along the middles of the rings in a box (city-local, inclusive), every {@link #CELL} blocks: {lx, lz, ring}.
     * For walks along them.
     */
    public static List<int[]> ringMiddles(Field f, int minX, int minZ, int maxX, int maxZ) {
        List<int[]> out = new ArrayList<>();
        for (int lz = minZ; lz <= maxZ; lz += CELL) {
            for (int lx = minX; lx <= maxX; lx += CELL) {
                int k = f.ring(lx, lz);
                if (k >= 0 && Math.abs(f.at(lx, lz) - (FIRST + k * GAP)) <= CELL / 2.0) {
                    out.add(new int[]{lx, lz, k});
                }
            }
        }
        return out;
    }
}
