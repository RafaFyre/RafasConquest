package rafasconquest.mixin;

import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rafasconquest.worldgen.NightSeaCarver;

import java.util.concurrent.CompletableFuture;

/**
 * Sinks each chunk's terrain into the NightSea once the noise has shaped it. ReTerraForged shapes its land through this
 * same generator, and Distant Horizons generates its far terrain through it, so all three see the NightSea.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public class NightSeaNoiseMixin {
    @Inject(method = "fillFromNoise", at = @At("RETURN"), cancellable = true)
    private void rafasconquest$nightSea(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk,
                                        CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        int sea = ((NoiseBasedChunkGenerator) (Object) this).getSeaLevel();
        cir.setReturnValue(cir.getReturnValue().thenApply(done -> {
            NightSeaCarver.carve(done, sea, structures.registryAccess());
            return done;
        }));
    }
}
