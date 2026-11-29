package rafasconquest.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import rafasconquest.core.NightSea;

import java.util.EnumSet;

/**
 * Sinks a freshly shaped chunk into the NightSea: across the band the ground is cut down to {@link NightSea#DEPTH}
 * under sea level (easing at its edges, never raised) and filled with water, and the biome is deep cold ocean. Runs
 * after the noise step, before the surface, so the sea floor gets the ocean's own gravel and sand.
 */
public final class NightSeaCarver {
    private static final EnumSet<Heightmap.Types> HEIGHTMAPS = EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG);

    private NightSeaCarver() {
    }

    public static void carve(ChunkAccess chunk, int sea, RegistryAccess registries) {
        NightSea night = ConquestRuntime.nightSea();
        if (night == null) {
            return;
        }
        int x0 = chunk.getPos().getMinBlockX();
        int z0 = chunk.getPos().getMinBlockZ();
        // Most chunks are nowhere near the band: look at the corners and middle first.
        if (night.sink(x0, z0) == 0 && night.sink(x0 + 15, z0) == 0 && night.sink(x0, z0 + 15) == 0
                && night.sink(x0 + 15, z0 + 15) == 0 && night.sink(x0 + 8, z0 + 8) == 0) {
            return;
        }
        BlockState water = Blocks.WATER.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int deep = sea - NightSea.DEPTH;
        boolean any = false;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                double sink = night.sink(x0 + dx, z0 + dz);
                if (sink <= 0) {
                    continue;
                }
                any = true;
                int ground = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, dx, dz); // the top solid block
                int floor = (int) Math.round(ground + (deep - ground) * sink);
                for (int y = floor + 1; y <= ground; y++) {
                    chunk.setBlockState(at.set(x0 + dx, y, z0 + dz), y < sea ? water : air, false);
                }
            }
        }
        if (!any) {
            return;
        }
        Heightmap.primeHeightmaps(chunk, HEIGHTMAPS);
        Holder<Biome> deepCold = registries.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.DEEP_COLD_OCEAN);
        chunk.fillBiomesFromNoise((qx, qy, qz, sampler) -> night.sink(QuartPos.toBlock(qx) + 2, QuartPos.toBlock(qz) + 2) > 0.5
                ? deepCold : chunk.getNoiseBiome(qx, qy, qz), null);
    }
}
