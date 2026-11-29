package rafasconquest.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * An air crewman ({@link rafasconquest.bridge.Airborne#CREW}) carried over a chunk not loaded stays tracked (found by
 * {@code level.getEntity}, kept aboard by the battle) but doesn't tick, where the game would drop him till it loads
 * (2026-11-29). The chunk-status loop starts and stops tracking by {@code isAlwaysTicking} alone, so both are made
 * no-ops for him while he lives: a second start throws "Entity is already tracked!".
 */
@Mixin(PersistentEntitySectionManager.class)
public abstract class EntityTrackedAloftMixin<T extends EntityAccess> {
    @Shadow
    @Final
    private EntityLookup<T> visibleEntityStorage;

    @Unique
    private static boolean rafasconquest$crew(EntityAccess entity) {
        return entity instanceof Entity e && e.getTags().contains(rafasconquest.bridge.Airborne.CREW);
    }

    @Inject(method = "getEffectiveStatus", at = @At("RETURN"), cancellable = true)
    private static void rafasconquest$trackedAloft(EntityAccess entity, Visibility visibility, CallbackInfoReturnable<Visibility> cir) {
        if (cir.getReturnValue() == Visibility.HIDDEN && rafasconquest$crew(entity)) {
            cir.setReturnValue(Visibility.TRACKED);
        }
    }

    @Inject(method = "startTracking", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$onceTracked(T entity, CallbackInfo ci) {
        if (rafasconquest$crew(entity) && visibleEntityStorage.getEntity(entity.getUUID()) != null) {
            ci.cancel();
        }
    }

    /** Only his removal (death, discard, unloading with his chunk) ends his tracking. */
    @Inject(method = "stopTracking", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$trackedTillGone(T entity, CallbackInfo ci) {
        if (rafasconquest$crew(entity) && !((Entity) entity).isRemoved()) {
            ci.cancel();
        }
    }
}
