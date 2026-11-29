package rafasconquest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * NeoForge's setPosRaw loads (and generates) the chunk an entity moves into, on the server thread: a Levitite ship at
 * 230 blocks a second dragged everyone aboard it into land not loaded yet and the server waited seconds on each chunk
 * (2026-11-29). Clear above the land ({@link rafasconquest.bridge.Airborne}) nothing waits; the chunk comes in on its
 * own (the player's view) or once they come down.
 */
@Mixin(Entity.class)
public abstract class EntityAirborneChunkMixin {
    @WrapOperation(method = "setPosRaw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private LevelChunk rafasconquest$noWaitAloft(Level level, int x, int z, Operation<LevelChunk> original) {
        if (level instanceof ServerLevel server && server.getServer().isSameThread()
                && server.getChunkSource().getChunkNow(x, z) == null
                && rafasconquest.bridge.Airborne.above(server, ((Entity) (Object) this).getX(), ((Entity) (Object) this).getY(), ((Entity) (Object) this).getZ())) {
            return null; // its result is dropped
        }
        return original.call(level, x, z);
    }
}
