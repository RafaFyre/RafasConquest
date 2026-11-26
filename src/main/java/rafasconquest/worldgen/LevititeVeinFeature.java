package rafasconquest.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import rafasconquest.content.ConquestContent;
import rafasconquest.content.LevititeOreBlock;
import rafasconquest.core.Age;
import rafasconquest.core.LevititeVeins;
import rafasconquest.core.ProvinceMap;
import rafasconquest.core.WorldFeatures;
import rafasconquest.map.BaseMap;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds each province's levitite vein ({@link LevititeVeins}) into the chunks it crosses as they generate, in worlds
 * with the Steam or Levitite Age. Only stone, deepslate and tuff turn to ore, never bedrock, air or water.
 */
public class LevititeVeinFeature extends Feature<NoneFeatureConfiguration> {
    private static BaseMap cachedMap;
    private static long cachedSeed;
    private static List<LevititeVeins.Vein> cachedVeins = List.of();

    public LevititeVeinFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    /** Every province's vein on the map, worked out once per map and seed. */
    public static synchronized List<LevititeVeins.Vein> veins(BaseMap map, long seed) {
        if (map != cachedMap || seed != cachedSeed) {
            List<LevititeVeins.Vein> veins = new ArrayList<>();
            for (ProvinceMap.Centre c : map.centres()) {
                veins.add(LevititeVeins.of(seed, c.x(), c.z()));
            }
            cachedVeins = List.copyOf(veins);
            cachedMap = map;
            cachedSeed = seed;
        }
        return cachedVeins;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        if (!WorldFeatures.ages().has(Age.STEAM) && !WorldFeatures.ages().has(Age.LEVITITE) && !WorldFeatures.chosenAges().has(Age.STEAM)) { // a stage set later still finds veins
            return false;
        }
        BaseMap map = ConquestRuntime.map();
        if (map == null) {
            return false;
        }
        WorldGenLevel level = context.level();
        long seed = level.getSeed();
        int x0 = context.origin().getX() & ~15;
        int z0 = context.origin().getZ() & ~15;
        boolean placed = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (LevititeVeins.Vein v : veins(map, seed)) {
            if (v.maxX() < x0 || v.minX() > x0 + 15 || v.maxZ() < z0 || v.minZ() > z0 + 15) {
                continue;
            }
            BlockState ore = ConquestContent.LEVITITE_ORE.get().defaultBlockState().setValue(LevititeOreBlock.PURITY, v.purity());
            for (int x = Math.max(x0, v.minX()); x <= Math.min(x0 + 15, v.maxX()); x++) {
                for (int z = Math.max(z0, v.minZ()); z <= Math.min(z0 + 15, v.maxZ()); z++) {
                    for (int y = v.y() - v.ry(); y <= v.y() + v.ry(); y++) {
                        if (!v.ore(seed, x, y, z)) {
                            continue;
                        }
                        pos.set(x, y, z);
                        BlockState here = level.getBlockState(pos);
                        if (here.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)) { // stone, deepslate, tuff…; never bedrock
                            level.setBlock(pos, ore, 2);
                            placed = true;
                        }
                    }
                }
            }
        }
        return placed;
    }
}
