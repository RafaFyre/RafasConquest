package rafasconquest.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The shape of a city: which of its 32-block city blocks it builds on, grown from its middle over the land, as a
 * medieval town grew: up gentle slopes, but not up cliffs, onto mountains or into lakes. The rest of its square is left
 * as it was, and its wall follows the shape's edge.
 * <p>
 * Always built, whatever the land: the middle (two fifths of the side, where the town centre, the Barracks and a
 * middle noble district stand), the two blocks either side of each gate avenue all the way out to the square's edge (so
 * every gate stays where the roads, the harbour and the outside noble district expect it), and a port's whole harbour
 * side. Blocks reach out from those over land whose ground varies little within a block ({@link #RELIEF}) and steps
 * little from block to block ({@link #STEP}), and is not water. The shape is then tidied: no holes, no one-block spurs
 * or notches, no blocks touching only at a corner, so its edge is one simple loop.
 * <p>
 * Coordinates are city-local, as in {@link CityLayout}; a lattice point (i, j) is the corner of blocks where roads i
 * and j cross, block (bx, bz) lying between lattice points bx..bx + 1 and bz..bz + 1.
 */
public final class CityOutline {
    /** The most a block's ground may vary between its highest and lowest readings and still be built on. */
    static final int RELIEF = 12;
    /** The most two neighbouring blocks' mean ground may differ for the city to grow from one into the other. */
    static final int STEP = 8;
    /** Readings of water (at least 2 deep) that leave a block unbuilt, of its 4. */
    static final int WET = 2;
    /**
     * The ground is read every this many blocks: a block's 4 corners, shared with its neighbours. Each reading is costly
     * (a whole terrain column), and a shape is wanted on the server thread too (a briefing room's city).
     */
    static final int SAMPLE = CityLayout.ROAD_PERIOD;

    public enum WallType {
        /** Straight runs from the style's wall files along the block edges, a tower at every bend. */
        POLYGON,
        /** One smooth wall about the shape, built in code. */
        CURVED
    }

    /** The original ground at world (x, z): its top block (water included) and its top solid block. */
    public interface Ground {
        int surface(int x, int z);

        int floor(int x, int z);
    }

    /**
     * A city's shape: {@code blocks} a side, {@code in[bz * blocks + bx]} for each block it builds; its walls' type.
     */
    public record Shape(int blocks, boolean[] in, WallType walls) {
        public boolean has(int bx, int bz) {
            return bx >= 0 && bz >= 0 && bx < blocks && bz < blocks && in[bz * blocks + bx];
        }

        /** Every block: the square of old. */
        public static Shape full(int blocks, WallType walls) {
            boolean[] in = new boolean[blocks * blocks];
            java.util.Arrays.fill(in, true);
            return new Shape(blocks, in, walls);
        }

        public int count() {
            int n = 0;
            for (boolean b : in) {
                n += b ? 1 : 0;
            }
            return n;
        }

        public boolean full() {
            return count() == in.length;
        }

        public boolean curved() {
            return walls == WallType.CURVED;
        }
    }

    private static volatile Ground ground;
    private static final Map<Long, Shape> SHAPES = new ConcurrentHashMap<>();
    /** Shapes are small (a flag a block): enough for every city of the biggest map, so none is surveyed twice. */
    private static final int MAX_CACHED = 2048;

    private CityOutline() {
    }

    /**
     * The shape survey's threads: half the CPU's (at least 2), apart from the world generation's. A chunk waiting on a
     * city waits on this survey, so it gets plenty; it runs only while a city is first planned.
     */
    private static final java.util.concurrent.ForkJoinPool SURVEY = new java.util.concurrent.ForkJoinPool(
            Math.max(2, Runtime.getRuntime().availableProcessors() / 2));

    private static volatile int seaLevel;

    /**
     * The world's original ground, read from its generator, and its sea level; set when the overworld loads, null when
     * it unloads.
     */
    public static void publish(Ground g, int sea) {
        ground = g;
        seaLevel = sea;
        SHAPES.clear();
        SURFACES.clear();
    }

    /** Water is looked for only where the ground lies below this far above the sea: each reading is costly. */
    static final int WATER_ABOVE_SEA = 8;

    /** The surface readings taken for shapes, by world (x, z), for the city's ground survey to reuse. */
    private static final Map<Long, Integer> SURFACES = new ConcurrentHashMap<>();
    private static final int MAX_SURFACES = 400_000;

    /** A surface reading a shape survey already took at world (x, z) ({@link Ground#surface}), or null. */
    public static Integer knownSurface(int x, int z) {
        return SURFACES.get(key(x, z));
    }

    /** Starts working out a city's shape in the background if it isn't known yet (as a player draws near). */
    public static void prefetch(CityLayout.Site site) {
        if (ground != null && WorldFeatures.shapedCities() && !SHAPES.containsKey(key(site))) {
            SURVEY.execute(() -> of(site));
        }
    }

    private static long key(CityLayout.Site site) {
        return ((long) site.originX() << 32 ^ (site.originZ() & 0xffffffffL)) * 31 + site.cells();
    }

    /** A city's wall type: the one ticked when the world was made, or with both ticked, one or the other by its place. */
    public static WallType type(CityLayout.Site site) {
        return type(site.x(), site.z());
    }

    public static WallType type(int x, int z) {
        boolean polygon = WorldFeatures.polygonWalls();
        boolean curved = WorldFeatures.curvedWalls();
        if (polygon == curved) {
            return (SeedHash.hash(0x57A11L, x, z) & 1) == 0 ? WallType.POLYGON : WallType.CURVED;
        }
        return curved ? WallType.CURVED : WallType.POLYGON;
    }

    /** A city's shape (the full square while the world's ground isn't known, as in tests). */
    public static Shape of(CityLayout.Site site) {
        Ground g = ground;
        if (g == null || !WorldFeatures.shapedCities()) {
            return Shape.full(site.blocksPerSide(), type(site));
        }
        long key = key(site);
        Shape cached = SHAPES.get(key);
        if (cached != null) {
            return cached;
        }
        if (SHAPES.size() >= MAX_CACHED) {
            SHAPES.clear();
        }
        return SHAPES.computeIfAbsent(key, k -> survey(site, g));
    }

    /** The shape of the city whose square starts at world (originX, originZ), {@code cells} districts a side. */
    public static Shape of(int originX, int originZ, int cells) {
        int half = (cells * CityLayout.BLOCKS_PER_CELL * CityLayout.ROAD_PERIOD + CityLayout.ROAD_WIDTH) / 2;
        return of(new CityLayout.Site(originX + half, originZ + half, false, cells));
    }

    private static Shape survey(CityLayout.Site site, Ground g) {
        int blocks = site.blocksPerSide();
        int n = blocks + 1;
        int[] floor = new int[n * n];
        boolean[] wet = new boolean[n * n];
        // On the very points the city's ground survey reads next (it takes these readings from SURFACES): each one is
        // its own column of a heavy terrain generator.
        int first = Math.floorMod(CityTerrain.firstSample(CityLayout.wallOutset(site)), SAMPLE);
        // All at once, on a pool of their own. On the world generation's threads, busy making the chunks that wait for
        // this very shape, they ran nearly one by one.
        SURVEY.submit(() -> java.util.stream.IntStream.range(0, n * n).parallel().forEach(k -> {
            int x = site.originX() + first + (k % n) * SAMPLE;
            int z = site.originZ() + first + (k / n) * SAMPLE;
            int s = g.surface(x, z);
            if (SURFACES.size() > MAX_SURFACES) {
                SURFACES.clear();
            }
            SURFACES.put(key(x, z), s);
            // Water only where it can stand: the ground's floor is read only that low.
            // shortcut: a mountain lake well above the sea isn't seen as water (its flat bed is built on); read every
            // floor if that matters, at nearly twice the cost.
            int f = s < seaLevel + WATER_ABOVE_SEA ? g.floor(x, z) : s;
            floor[k] = f;
            wet[k] = s - f >= 2;
        })).join();
        CityLayout.Side harbour = CityLayout.harbourSide(site);
        return grow(blocks, floor, wet, required(blocks, harbour), type(site));
    }

    /** The blocks always built: the middle, both blocks along each gate avenue out to the edge, a port's harbour side. */
    static boolean[] required(int blocks, CityLayout.Side harbour) {
        boolean[] req = new boolean[blocks * blocks];
        int side = Math.max(1, blocks * 2 / 5);
        int middle = (blocks - side) / 2;
        int gate = blocks / 2;
        for (int bz = 0; bz < blocks; bz++) {
            for (int bx = 0; bx < blocks; bx++) {
                boolean core = bx >= middle && bx < middle + side && bz >= middle && bz < middle + side;
                boolean avenue = bx == gate - 1 || bx == gate || bz == gate - 1 || bz == gate;
                boolean port = harbour != null && switch (harbour) {
                    case NORTH -> bz == 0;
                    case SOUTH -> bz == blocks - 1;
                    case WEST -> bx == 0;
                    case EAST -> bx == blocks - 1;
                };
                req[bz * blocks + bx] = core || avenue || port;
            }
        }
        return req;
    }

    /**
     * The shape grown over the land read on a lattice ({@code blocks + 1} a side, every {@link #SAMPLE} blocks, at
     * each block's corners): {@code floor} the top solid block, {@code wet} where water stands 2 or more deep.
     */
    static Shape grow(int blocks, int[] floor, boolean[] wet, boolean[] required, WallType walls) {
        int n = blocks + 1;
        double[] mean = new double[blocks * blocks];
        boolean[] buildable = new boolean[blocks * blocks];
        for (int bz = 0; bz < blocks; bz++) {
            for (int bx = 0; bx < blocks; bx++) {
                int lo = Integer.MAX_VALUE;
                int hi = Integer.MIN_VALUE;
                int sum = 0;
                int water = 0;
                for (int j = bz; j <= bz + 1; j++) {
                    for (int i = bx; i <= bx + 1; i++) {
                        int f = floor[j * n + i];
                        lo = Math.min(lo, f);
                        hi = Math.max(hi, f);
                        sum += f;
                        water += wet[j * n + i] ? 1 : 0;
                    }
                }
                mean[bz * blocks + bx] = sum / 4.0;
                buildable[bz * blocks + bx] = water < WET && hi - lo <= RELIEF;
            }
        }
        boolean[] in = required.clone();
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int b = 0; b < in.length; b++) {
            if (in[b]) {
                open.add(b);
            }
        }
        while (!open.isEmpty()) {
            int b = open.poll();
            for (int nb : neighbours(blocks, b)) {
                if (!in[nb] && buildable[nb] && Math.abs(mean[nb] - mean[b]) <= STEP) {
                    in[nb] = true;
                    open.add(nb);
                }
            }
        }
        tidy(blocks, in, required);
        return new Shape(blocks, in, walls);
    }

    private static int[] neighbours(int blocks, int b) {
        int bx = b % blocks;
        int bz = b / blocks;
        List<Integer> out = new ArrayList<>(4);
        if (bx > 0) {
            out.add(b - 1);
        }
        if (bx < blocks - 1) {
            out.add(b + 1);
        }
        if (bz > 0) {
            out.add(b - blocks);
        }
        if (bz < blocks - 1) {
            out.add(b + blocks);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Tidies a shape in place until it settles: holes filled, one-block spurs dropped and notches filled, blocks
     * touching only at a corner joined; required blocks always kept. Its edge is then one simple loop.
     */
    static void tidy(int blocks, boolean[] in, boolean[] required) {
        for (int pass = 0; pass < 16; pass++) {
            boolean changed = fillHoles(blocks, in);
            for (int b = 0; b < in.length; b++) {
                int around = 0;
                for (int nb : neighbours(blocks, b)) {
                    around += in[nb] ? 1 : 0;
                }
                if (in[b] && !required[b] && around <= 1) {
                    in[b] = false;
                    changed = true;
                } else if (!in[b] && around >= 3) {
                    in[b] = true;
                    changed = true;
                }
            }
            // Two blocks touching only at a corner: the corner would be on the edge twice. Join them.
            for (int bz = 0; bz + 1 < blocks; bz++) {
                for (int bx = 0; bx + 1 < blocks; bx++) {
                    int a = bz * blocks + bx;
                    int b = a + 1;
                    int c = a + blocks;
                    int d = c + 1;
                    if (in[a] && in[d] && !in[b] && !in[c]) {
                        in[b] = true;
                        changed = true;
                    } else if (in[b] && in[c] && !in[a] && !in[d]) {
                        in[a] = true;
                        changed = true;
                    }
                }
            }
            changed |= keepJoined(blocks, in, required);
            if (!changed) {
                return;
            }
        }
    }

    /** Fills every unbuilt block the square's edge can't reach through unbuilt blocks; true if any was. */
    private static boolean fillHoles(int blocks, boolean[] in) {
        boolean[] outside = new boolean[in.length];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int b = 0; b < in.length; b++) {
            int bx = b % blocks;
            int bz = b / blocks;
            if (!in[b] && (bx == 0 || bz == 0 || bx == blocks - 1 || bz == blocks - 1)) {
                outside[b] = true;
                open.add(b);
            }
        }
        while (!open.isEmpty()) {
            int b = open.poll();
            for (int nb : neighbours(blocks, b)) {
                if (!in[nb] && !outside[nb]) {
                    outside[nb] = true;
                    open.add(nb);
                }
            }
        }
        boolean changed = false;
        for (int b = 0; b < in.length; b++) {
            if (!in[b] && !outside[b]) {
                in[b] = true;
                changed = true;
            }
        }
        return changed;
    }

    /** Drops every block not joined to the required ones; true if any was. */
    private static boolean keepJoined(int blocks, boolean[] in, boolean[] required) {
        boolean[] joined = new boolean[in.length];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int b = 0; b < in.length; b++) {
            if (required[b]) {
                joined[b] = true;
                open.add(b);
            }
        }
        while (!open.isEmpty()) {
            int b = open.poll();
            for (int nb : neighbours(blocks, b)) {
                if (in[nb] && !joined[nb]) {
                    joined[nb] = true;
                    open.add(nb);
                }
            }
        }
        boolean changed = false;
        for (int b = 0; b < in.length; b++) {
            if (in[b] && !joined[b]) {
                in[b] = false;
                changed = true;
            }
        }
        return changed;
    }

    /**
     * One straight stretch of the shape's edge: the way it faces out, the lattice line it lies on (j for north and
     * south, i for east and west), and the lattice points it runs between, walked clockwise (north runs east, east runs
     * south, south runs west, west runs north); whether the bends at its ends turn outward (a convex corner) or inward.
     */
    public record Run(CityLayout.Side face, int line, int from, int to, boolean convexStart, boolean convexEnd) {
        /** Its block edges, in walking order. */
        public int length() {
            return Math.abs(to - from);
        }

        /** The block whose edge is the run's k-th, {bx, bz}. */
        public int[] block(int k) {
            return switch (face) {
                case NORTH -> new int[]{from + k, line};
                case EAST -> new int[]{line - 1, from + k};
                case SOUTH -> new int[]{from - k - 1, line - 1};
                case WEST -> new int[]{line, from - k - 1};
            };
        }
    }

    /** The edge's straight runs, clockwise from the north run of the north-west-most block of the top row. */
    public static List<Run> runs(Shape s) {
        List<int[]> edges = edges(s);
        // Runs: the edges grouped while they face the same way. The loop starts on a run's first edge (the top-left
        // block's north edge starts after a bend), so no run wraps round.
        List<Run> runs = new ArrayList<>();
        int start = 0;
        for (int k = 1; k <= edges.size(); k++) {
            if (k == edges.size() || edges.get(k)[2] != edges.get(start)[2]) {
                int[] a = edges.get(start);
                int[] b = k == edges.size() ? edges.get(0) : edges.get(k);
                CityLayout.Side face = CityLayout.Side.values()[a[2]];
                boolean alongX = face == CityLayout.Side.NORTH || face == CityLayout.Side.SOUTH;
                int line = alongX ? a[1] : a[0];
                int from = alongX ? a[0] : a[1];
                int to = alongX ? b[0] : b[1];
                CityLayout.Side before = CityLayout.Side.values()[edges.get(Math.floorMod(start - 1, edges.size()))[2]];
                CityLayout.Side after = CityLayout.Side.values()[b[2]];
                // Clockwise faces turn north -> east -> south -> west: the next face clockwise is a convex bend.
                runs.add(new Run(face, line, from, to, (before.ordinal() + 1) % 4 == face.ordinal(), (face.ordinal() + 1) % 4 == after.ordinal()));
                start = k;
            }
        }
        return runs;
    }

    /** The edge's block edges, clockwise, each {start i, start j, face}. */
    private static List<int[]> edges(Shape s) {
        int blocks = s.blocks();
        // Each block edge on the shape's edge, keyed by its start lattice point, walked with the city on the right.
        Map<Long, int[]> next = new HashMap<>(); // start -> {end i, end j, face}
        int first = -1;
        for (int bz = 0; bz < blocks; bz++) {
            for (int bx = 0; bx < blocks; bx++) {
                if (!s.has(bx, bz)) {
                    continue;
                }
                if (first < 0) {
                    first = bz * blocks + bx;
                }
                if (!s.has(bx, bz - 1)) {
                    next.put(key(bx, bz), new int[]{bx + 1, bz, CityLayout.Side.NORTH.ordinal()});
                }
                if (!s.has(bx + 1, bz)) {
                    next.put(key(bx + 1, bz), new int[]{bx + 1, bz + 1, CityLayout.Side.EAST.ordinal()});
                }
                if (!s.has(bx, bz + 1)) {
                    next.put(key(bx + 1, bz + 1), new int[]{bx, bz + 1, CityLayout.Side.SOUTH.ordinal()});
                }
                if (!s.has(bx - 1, bz)) {
                    next.put(key(bx, bz + 1), new int[]{bx, bz, CityLayout.Side.WEST.ordinal()});
                }
            }
        }
        List<int[]> edges = new ArrayList<>(); // {start i, start j, face}
        if (first < 0) {
            return List.of();
        }
        int i = first % blocks;
        int j = first / blocks;
        do {
            int[] e = next.get(key(i, j));
            edges.add(new int[]{i, j, e[2]});
            i = e[0];
            j = e[1];
        } while (i != first % blocks || j != first / blocks);
        return edges;
    }

    private static long key(int i, int j) {
        return ((long) i << 32) | (j & 0xffffffffL);
    }

    /** Whether a run lies on the square's own edge, where the gate avenues meet it. */
    public static boolean onSquareEdge(Run r, int blocks) {
        return switch (r.face()) {
            case NORTH, WEST -> r.line() == 0;
            case SOUTH, EAST -> r.line() == blocks;
        };
    }

    /**
     * The curved wall's middle line, city-local, clockwise: the shape's edge along its roads' middles, set
     * {@link #CURVE_OUT} blocks out, and rounded (corner-cut four times, a quadratic B-spline: a corner's bend reaches
     * 4 blocks in from it).
     */
    public static List<double[]> curve(Shape s) {
        List<int[]> edges = edges(s);
        List<double[]> pts = new ArrayList<>(edges.size());
        for (int k = 0; k < edges.size(); k++) {
            int[] e = edges.get(k);
            int face = e[2];
            int before = edges.get(Math.floorMod(k - 1, edges.size()))[2];
            // Set out from the edge starting here, and at a bend from the one ending here too.
            double ox = OUT_X[face] + (before != face ? OUT_X[before] : 0);
            double oz = OUT_Z[face] + (before != face ? OUT_Z[before] : 0);
            pts.add(new double[]{e[0] * CityLayout.ROAD_PERIOD + 1 + ox * CURVE_OUT, e[1] * CityLayout.ROAD_PERIOD + 1 + oz * CURVE_OUT});
        }
        for (int k = 0; k < 4; k++) {
            pts = chaikin(pts);
        }
        return pts;
    }

    /** Each face's outward step: north, east, south, west. */
    private static final int[] OUT_X = {0, 1, 0, -1};
    private static final int[] OUT_Z = {-1, 0, 1, 0};

    /** How far the curved wall's middle line stands out past the middle of the edge road. */
    public static final int CURVE_OUT = 2;
    /** The curved wall's thickness and height above its ground. */
    public static final int CURVE_WIDTH = 5;
    public static final int CURVE_HEIGHT = 8;

    /**
     * Whether city-local (lx, lz) is in a curved wall's gate arch: on a gate avenue (its 5 blocks), near the square's
     * edge, where the avenue, always built out to it, passes out through the wall.
     */
    public static boolean gateArch(Shape s, int lx, int lz) {
        int size = s.blocks() * CityLayout.ROAD_PERIOD + CityLayout.ROAD_WIDTH;
        int g = CityLayout.roadStart(s.blocks() / 2);
        int near = 12;
        boolean onX = lx >= g - CityLayout.AVENUE_EXTRA && lx <= g + CityLayout.ROAD_WIDTH - 1;
        boolean onZ = lz >= g - CityLayout.AVENUE_EXTRA && lz <= g + CityLayout.ROAD_WIDTH - 1;
        return onX && (lz < near || lz >= size - near) || onZ && (lx < near || lx >= size - near);
    }

    private static final Map<Long, Object[]> BANDS = new ConcurrentHashMap<>();

    /**
     * How far city-local column (lx, lz) stands from the curved wall's middle line, outward positive; NaN if it is
     * more than a few blocks from it. Columns are taken at their middles.
     */
    public static float wallDistance(Shape s, int lx, int lz) {
        it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap band = band(s);
        long k = key(lx, lz);
        return band.containsKey(k) ? band.get(k) : Float.NaN;
    }

    private static it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap band(Shape s) {
        long key = java.util.Arrays.hashCode(s.in()) * 31L + s.blocks();
        Object[] cached = BANDS.get(key);
        if (cached != null && java.util.Arrays.equals((boolean[]) cached[0], s.in())) {
            return (it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap) cached[1];
        }
        if (BANDS.size() >= MAX_CACHED) {
            BANDS.clear();
        }
        it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap band = rasterise(curve(s), CURVE_WIDTH / 2 + 2);
        BANDS.put(key, new Object[]{s.in().clone(), band});
        return band;
    }

    /** Every column within {@code reach} of a closed clockwise line, its signed distance (outward, the line's left, positive). */
    static it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap rasterise(List<double[]> line, int reach) {
        it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap band = new it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap();
        for (int k = 0; k < line.size(); k++) {
            double[] a = line.get(k);
            double[] b = line.get((k + 1) % line.size());
            double dx = b[0] - a[0];
            double dz = b[1] - a[1];
            double len2 = dx * dx + dz * dz;
            if (len2 == 0) {
                continue;
            }
            for (int x = (int) Math.floor(Math.min(a[0], b[0])) - reach; x <= (int) Math.ceil(Math.max(a[0], b[0])) + reach; x++) {
                for (int z = (int) Math.floor(Math.min(a[1], b[1])) - reach; z <= (int) Math.ceil(Math.max(a[1], b[1])) + reach; z++) {
                    double px = x + 0.5 - a[0];
                    double pz = z + 0.5 - a[1];
                    double t = Math.max(0, Math.min(1, (px * dx + pz * dz) / len2));
                    double ex = px - t * dx;
                    double ez = pz - t * dz;
                    double d = Math.sqrt(ex * ex + ez * ez);
                    if (d > reach) {
                        continue;
                    }
                    // With x east and z south, walking (dx, dz) the outside (left) lies toward (dz, -dx).
                    float signed = (float) ((px * dz - pz * dx) >= 0 ? d : -d);
                    long key = key(x, z);
                    if (!band.containsKey(key) || Math.abs(signed) < Math.abs(band.get(key))) {
                        band.put(key, signed);
                    }
                }
            }
        }
        return band;
    }

    /** One round of corner cutting on a closed loop: each edge's quarter and three-quarter points. */
    private static List<double[]> chaikin(List<double[]> pts) {
        List<double[]> out = new ArrayList<>(pts.size() * 2);
        for (int k = 0; k < pts.size(); k++) {
            double[] a = pts.get(k);
            double[] b = pts.get((k + 1) % pts.size());
            out.add(new double[]{0.75 * a[0] + 0.25 * b[0], 0.75 * a[1] + 0.25 * b[1]});
            out.add(new double[]{0.25 * a[0] + 0.75 * b[0], 0.25 * a[1] + 0.75 * b[1]});
        }
        return out;
    }
}
