package rafasconquest.mixin;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Sable gives every chunk a force-loaded body (or one with a player aboard) touches an entity-ticking ticket and loads
 * it at once, on the server thread: wreckage flung out, a body falling to y -5000 or a fighter past the loaded land
 * dragged chunk loading and world generation after it (the user's, 2026-11-26: 27 s and 48 s freezes). Only chunks
 * already loaded are let through; past them a body flies on with no land under it, as our far fighters and missiles do.
 * Both doors: {@code inhabitChunk} (the ticket) and {@code addTicket} (its terrain collision, which calls
 * {@code Level.getChunk} itself: Spark 2026-11-26 13:14, 35% of the server thread and an 18.9 s tick once the first
 * door was shut).
 */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager", remap = false)
public class SableInhabitChunkMixin {
    @Inject(method = "inhabitChunk", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$onlyLoaded(ServerLevel level, DistanceManager distances, UUID body, long time, long chunk,
                                          int x, int z, CallbackInfo ci) {
        if (level.getChunkSource().getChunkNow(x, z) == null) {
            ci.cancel();
        }
    }

    /** No terrain for a section of a chunk not loaded: Sable keeps the ticket it returns in a local it never reads. */
    @Inject(method = "addTicket", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$onlyLoadedTerrain(Level level, PhysicsPipeline pipeline, SectionPos section, int x, int sectionY, int z,
                                                 int index, long time, CallbackInfoReturnable<?> cir) {
        if (level.getChunkSource().getChunkNow(x, z) == null) {
            cir.setReturnValue(null);
        }
    }
}
