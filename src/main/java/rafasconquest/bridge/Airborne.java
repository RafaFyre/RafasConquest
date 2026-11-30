package rafasconquest.bridge;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/**
 * Whether something over a chunk not loaded yet flies clear above its land (the user's, 2026-11-29): a Sable ship, and
 * all aboard it, then loads nothing under it until it comes down to the ground. The ground is the world generator's own
 * height there, read without loading or generating the chunk (Distant Horizons draws the same land). Server thread only.
 */
public final class Airborne {
    /** Blocks over the generator's land to count as clear of it: trees and most buildings aren't in that height. */
    static final int CLEARANCE = 16;
    /**
     * An air battle's crew (and every gun crewman), tagged before being added and never untagged: over a chunk not loaded
     * they stay tracked, not ticking (EntityTrackedAloftMixin), so the battle can still find them and hold them aboard.
     */
    public static final String CREW = "rafasconquest_air_crew";
    private static final int KEPT = 1 << 16;
    private static final Map<ResourceKey<Level>, Long2IntOpenHashMap> GROUND = new HashMap<>();

    private Airborne() {
    }

    /** Whether (x, y, z) is clear above the land of its chunk. */
    public static boolean above(ServerLevel level, double x, double y, double z) {
        return y > ground(level, Mth.floor(x) >> CELL, Mth.floor(z) >> CELL) + CLEARANCE;
    }

    /**
     * Ground is read per 32-block cell (2x2 chunks), five columns each: the generator's noise per column was 8% of an air
     * battle's first minute (Spark MwgaSpalwC) at five a chunk, as ships and crews swept new land.
     */
    private static final int CELL = 5;

    private static int ground(ServerLevel level, int cx, int cz) {
        Long2IntOpenHashMap known = GROUND.computeIfAbsent(level.dimension(), k -> new Long2IntOpenHashMap());
        long key = ChunkPos.asLong(cx, cz);
        if (known.containsKey(key)) {
            return known.get(key);
        }
        if (known.size() > KEPT) {
            known.clear();
        }
        var chunks = level.getChunkSource();
        int top = highest(cx << CELL, cz << CELL, (1 << CELL) - 1, (x, z) -> chunks.getGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, chunks.randomState()));
        known.put(key, top);
        return top;
    }

    /** The highest of a square's four corners and middle (from block x0, z0, {@code span} across), by {@code height}. */
    static int highest(int x0, int z0, int span, IntBinaryOperator height) {
        int top = height.applyAsInt(x0 + (span + 1) / 2, z0 + (span + 1) / 2);
        for (int dx = 0; dx <= span; dx += span) {
            for (int dz = 0; dz <= span; dz += span) {
                top = Math.max(top, height.applyAsInt(x0 + dx, z0 + dz));
            }
        }
        return top;
    }
}
