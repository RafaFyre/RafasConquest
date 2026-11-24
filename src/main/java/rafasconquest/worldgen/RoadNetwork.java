package rafasconquest.worldgen;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import rafasconquest.core.Roads;
import rafasconquest.map.BaseMap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The world map's roads, ready for building into the world ({@link RoadFeature}): which stretches cross each chunk,
 * and each road's height profile, worked out from the world generator a stretch at a time as chunks along it need them
 * (each from the ground a little past both its ends, so every chunk agrees where the road runs, and no seams show):
 * <ul>
 *   <li>The ground is read every {@link #STEP} blocks along the road.</li>
 *   <li>Where water stands over it (a river), or it falls {@link #RAVINE_DEPTH} or more below the ground on both sides of
 *       it, close by (a ravine), the road is a <b>bridge</b>: its deck flat across, above the water or level with the far banks.
 *       Only where the deck stands {@link #CLEAR} or more above the ground, or over water deeper than {@link #SHALLOW}, is it
 *       built as a bridge; elsewhere the road is raised to the deck on earth. Shallow water alone (a marsh, a ford) is
 *       crossed on a causeway just above it.</li>
 *   <li>The road's height is the ground's (or the deck's) smoothed over {@link #SMOOTH} samples each way, so it rises
 *       and falls gently: half a block at a time, which the slabs make.</li>
 * </ul>
 */
public final class RoadNetwork {
    /** Blocks between the ground's readings along a road. */
    public static final int STEP = 4;
    static final int SMOOTH = 3;
    /** A ravine: ground this much lower than ground on both sides of it, within this many samples each way (a span of up
     * to about 2 × 6 × 4 = 48 blocks). */
    static final int RAVINE_DEPTH = 8;
    static final int RAVINE_WIDTH = 6;
    /** A bridge's deck stands this far above the water. */
    static final int ABOVE_WATER = 2;
    /** Water this deep or shallower is crossed on a causeway, not a bridge. */
    static final int SHALLOW = 2;
    /** A deck at least this far above the ground beneath it is a bridge there; nearer, the road is built up to it instead. */
    static final int CLEAR = 3;

    /** Samples in each stretch of a road worked out at once (256 blocks). */
    static final int WINDOW = 64;
    /** Samples read past each end of a stretch (128 blocks), so neighbouring stretches agree where they meet. */
    static final int HALO = 32;

    /**
     * A road's height along it, every {@link #STEP} blocks, and where it is a bridge: worked out a stretch at a time, as
     * chunks along it ask, each stretch from the ground a little past both its ends, so the stretches meet without seams.
     */
    public final class Profile {
        private final int road;
        private final int samples;
        private final ServerLevel level;

        private Profile(int road, ServerLevel level) {
            this.road = road;
            this.level = level;
            this.samples = (int) Math.ceil(along[road][along[road].length - 1] / STEP) + 1;
        }

        public float heightAt(double along) {
            double f = along / STEP;
            int i = (int) Math.max(0, Math.min(samples - 1, Math.floor(f)));
            int j = Math.min(samples - 1, i + 1);
            float hi = window(i).height()[i % WINDOW];
            float hj = window(j).height()[j % WINDOW];
            return (float) (hi + (hj - hi) * Math.max(0, Math.min(1, f - i)));
        }

        public boolean bridgeAt(double along) {
            int i = (int) Math.max(0, Math.min(samples - 1, Math.round(along / STEP)));
            return window(i).bridge()[i % WINDOW];
        }

        private Stretch window(int sample) {
            int w = sample / WINDOW;
            return stretches.computeIfAbsent(((long) road << 32) | w, k -> stretch(road, w, samples, level));
        }
    }

    /** One stretch of a road's profile: its samples' heights, and where it is a bridge. */
    record Stretch(float[] height, boolean[] bridge) {
    }

    private static volatile RoadNetwork current;

    private final BaseMap map;
    /** For each chunk, the stretches crossing it: {road, segment}. */
    private final Map<Long, List<int[]>> byChunk = new HashMap<>();
    /** Each road's length up to each of its points. */
    private final double[][] along;
    /** The stretches of profile worked out, by road and stretch; and the ground read, by road and block of samples. */
    private final Map<Long, Stretch> stretches = new ConcurrentHashMap<>();
    private final Map<Long, float[][]> readings = new ConcurrentHashMap<>();

    private RoadNetwork(BaseMap map) {
        this.map = map;
        List<Roads.Road> roads = map.roads().roads();
        along = new double[roads.size()][];
        for (int r = 0; r < roads.size(); r++) {
            Roads.Road road = roads.get(r);
            double[] cum = new double[road.points()];
            int reach = road.grade().width() / 2 + 2;
            for (int k = 1; k < road.points(); k++) {
                cum[k] = cum[k - 1] + Math.hypot(road.xs()[k] - road.xs()[k - 1], road.zs()[k] - road.zs()[k - 1]);
                int cx0 = (Math.min(road.xs()[k - 1], road.xs()[k]) - reach) >> 4;
                int cx1 = (Math.max(road.xs()[k - 1], road.xs()[k]) + reach) >> 4;
                int cz0 = (Math.min(road.zs()[k - 1], road.zs()[k]) - reach) >> 4;
                int cz1 = (Math.max(road.zs()[k - 1], road.zs()[k]) + reach) >> 4;
                for (int cx = cx0; cx <= cx1; cx++) {
                    for (int cz = cz0; cz <= cz1; cz++) {
                        byChunk.computeIfAbsent(key(cx, cz), c -> new ArrayList<>()).add(new int[]{r, k - 1});
                    }
                }
            }
            along[r] = cum;
        }
    }

    /** The network for the world's map (made once per map). */
    public static RoadNetwork of(BaseMap map) {
        RoadNetwork network = current;
        if (network == null || network.map != map) {
            synchronized (RoadNetwork.class) {
                network = current;
                if (network == null || network.map != map) {
                    network = new RoadNetwork(map);
                    current = network;
                }
            }
        }
        return network;
    }

    public BaseMap map() {
        return map;
    }

    public List<int[]> inChunk(int chunkX, int chunkZ) {
        return byChunk.getOrDefault(key(chunkX, chunkZ), List.of());
    }

    /** How far along road {@code r} its point {@code k} is. */
    public double along(int r, int k) {
        return along[r][k];
    }

    /** Road {@code r}'s profile (each stretch worked out on first asking). */
    public Profile profile(int r, ServerLevel level) {
        return new Profile(r, level);
    }

    /** Works out stretch {@code w} of road {@code r} from the ground over it and a halo past both its ends. */
    private Stretch stretch(int r, int w, int samples, ServerLevel level) {
        int lo = Math.max(0, w * WINDOW - HALO);
        int hi = Math.min(samples - 1, (w + 1) * WINDOW - 1 + HALO);
        int n = hi - lo + 1;
        float[] ground = new float[n];
        float[] water = new float[n];
        for (int i = 0; i < n; i++) {
            float[][] block = reading(r, (lo + i) / WINDOW, samples, level);
            ground[i] = block[0][(lo + i) % WINDOW];
            water[i] = block[1][(lo + i) % WINDOW];
        }
        Stretch whole = work(ground, water);
        int from = w * WINDOW - lo;
        int count = Math.min(WINDOW, samples - w * WINDOW);
        float[] height = new float[WINDOW];
        boolean[] bridge = new boolean[WINDOW];
        System.arraycopy(whole.height(), from, height, 0, count);
        System.arraycopy(whole.bridge(), from, bridge, 0, count);
        return new Stretch(height, bridge);
    }

    /** The ground (and the water's top) at block {@code b} of road {@code r}'s samples, read once. */
    private float[][] reading(int r, int b, int samples, ServerLevel level) {
        return readings.computeIfAbsent(((long) r << 32) | b, k -> {
            Roads.Road road = map.roads().roads().get(r);
            double[] cum = along[r];
            double length = cum[cum.length - 1];
            ChunkGenerator generator = level.getChunkSource().getGenerator();
            RandomState random = level.getChunkSource().randomState();
            float[] ground = new float[WINDOW];
            float[] water = new float[WINDOW];
            for (int j = 0; j < WINDOW && b * WINDOW + j < samples; j++) {
                double s = Math.min(length, (b * WINDOW + j) * (double) STEP);
                int seg = segment(cum, s);
                double span = cum[seg + 1] - cum[seg];
                double f = span == 0 ? 0 : (s - cum[seg]) / span;
                int x = (int) Math.floor(road.xs()[seg] + (road.xs()[seg + 1] - road.xs()[seg]) * f);
                int z = (int) Math.floor(road.zs()[seg] + (road.zs()[seg + 1] - road.zs()[seg]) * f);
                int[] eased = eased(level, x, z, generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random),
                        generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random));
                ground[j] = eased[0];
                water[j] = eased[1];
            }
            return new float[][]{ground, water};
        });
    }

    /**
     * The ground and the water's top at (x, z) (each the first free block, as the generator reads them) once a city
     * nearby has eased its land, as {@link CityTerrainPiece} does: its plate inside its box, its slope carved down or
     * filled up around it. As generated where no city reaches.
     */
    private static int[] eased(ServerLevel level, int x, int z, int ground, int water) {
        int reach = rafasconquest.core.CityTerrain.SLOPE_REACH;
        for (rafasconquest.core.SeatCities.City c : ConquestRuntime.cities().inBox(x - reach, z - reach, x + reach, z + reach)) {
            rafasconquest.core.CityLayout.Site site = new rafasconquest.core.CityLayout.Site(c.x(), c.z(), false, c.districts());
            var chunks = level.getChunkSource();
            var ctx = new net.minecraft.world.level.levelgen.structure.Structure.GenerationContext(level.registryAccess(),
                    chunks.getGenerator(), chunks.getGenerator().getBiomeSource(), chunks.randomState(), level.getStructureManager(),
                    level.getSeed(), new net.minecraft.world.level.ChunkPos(c.x() >> 4, c.z() >> 4), level, b -> true);
            rafasconquest.core.CityTerrain.Plan plan = CityGridBuilder.terrainPlan(ctx, site);
            rafasconquest.core.CityTerrain.Column col = rafasconquest.core.CityTerrain.column(plan, x - site.originX(), z - site.originZ(), ground - 1);
            // Column heights are top blocks; the generator's are the free block above.
            switch (col.kind()) {
                case NONE -> {
                    continue;
                }
                case SLOPE -> {
                    if (col.fill() && ground - 1 < col.low()) {
                        ground = col.low() + 1;
                    } else if (ground - 1 > col.high() && water <= ground) {
                        ground = col.high() + 1;
                        water = ground;
                    }
                    return new int[]{ground, Math.max(water, ground)};
                }
                default -> {
                    return new int[]{col.low() + 1, col.low() + 1}; // its tile's level
                }
            }
        }
        return new int[]{ground, water};
    }

    /** The segment of a road (its points k, k + 1) that {@code s} blocks along it falls in. */
    static int segment(double[] cum, double s) {
        int lo = 0;
        int hi = cum.length - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (cum[mid] <= s) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return Math.max(0, lo);
    }

    /** The heights and bridges of a run of samples, from the ground and the water's top over them. */
    static Stretch work(float[] ground, float[] water) {
        int n = ground.length;
        // Rivers and ravines: spans to bridge, each with its deck's height.
        boolean[] bridge = new boolean[n];
        for (int i = 0; i < n; i++) {
            bridge[i] = water[i] > ground[i] || ravine(ground, i);
        }
        float[] target = ground.clone();
        for (int i = 0; i < n; ) {
            if (!bridge[i]) {
                i++;
                continue;
            }
            int a = i;
            while (i < n && bridge[i]) {
                i++;
            }
            int b = i - 1;
            // The banks: one sample out each way, at the deck's height.
            int left = Math.max(0, a - 1);
            int right = Math.min(n - 1, b + 1);
            float deepest = 0;
            boolean ravine = false;
            for (int j = a; j <= b; j++) {
                deepest = Math.max(deepest, water[j] - ground[j]);
                ravine |= water[j] <= ground[j];
            }
            if (!ravine && deepest <= SHALLOW) {
                // Shallow water (a marsh, a ford, a puddle): a causeway of earth just above it, not a bridge.
                float top = 0;
                for (int j = a; j <= b; j++) {
                    top = Math.max(top, water[j] + 1);
                }
                for (int j = a; j <= b; j++) {
                    bridge[j] = false;
                    target[j] = top;
                }
                continue;
            }
            float deck = Math.max(ground[left], ground[right]);
            for (int j = a; j <= b; j++) {
                if (water[j] > ground[j]) {
                    deck = Math.max(deck, water[j] + ABOVE_WATER);
                }
            }
            // Only where the deck stands clear of the ground (or over deep water) is it a bridge; the rest is road at its
            // height, on earth, so no stretch of plain land is laid with planks.
            for (int j = left; j <= right; j++) {
                target[j] = deck;
                bridge[j] = water[j] - ground[j] > SHALLOW || deck - ground[j] >= CLEAR;
            }
        }
        float[] height = new float[n];
        for (int i = 0; i < n; i++) {
            height[i] = bridge[i] ? target[i] : average(target, i, SMOOTH);
        }
        return new Stretch(height, bridge);
    }

    /**
     * Whether the ground at sample {@code i} lies in a ravine: {@link #RAVINE_DEPTH} or more below ground on <i>both</i>
     * sides of it, within {@link #RAVINE_WIDTH} samples each way. A slope has higher ground on one side only, so a road
     * down a hillside is never taken for one.
     */
    private static boolean ravine(float[] ground, int i) {
        float before = Float.NEGATIVE_INFINITY;
        float after = Float.NEGATIVE_INFINITY;
        for (int j = Math.max(0, i - RAVINE_WIDTH); j < i; j++) {
            before = Math.max(before, ground[j]);
        }
        for (int j = i + 1; j <= Math.min(ground.length - 1, i + RAVINE_WIDTH); j++) {
            after = Math.max(after, ground[j]);
        }
        return Math.min(before, after) - ground[i] >= RAVINE_DEPTH;
    }

    private static float average(float[] values, int i, int reach) {
        float sum = 0;
        int count = 0;
        for (int j = Math.max(0, i - reach); j <= Math.min(values.length - 1, i + reach); j++) {
            sum += values[j];
            count++;
        }
        return sum / count;
    }

    private static long key(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xffffffffL);
    }
}
