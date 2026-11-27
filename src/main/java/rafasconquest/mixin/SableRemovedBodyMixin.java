package rafasconquest.mixin;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A removed body's speed reads as nothing instead of throwing. Sable's "extreme Y coordinate range, removing" drops a
 * body's physics first, then kicks the entities off its plot, and Create Big Cannons' kickEntity wrapper asks that
 * body's velocity: "Body has been removed" crashed the server (2026-11-26, a turret flung to y 2634).
 */
@Mixin(value = RigidBodyHandle.class, remap = false)
public class SableRemovedBodyMixin {
    @Inject(method = "getLinearVelocity(Lorg/joml/Vector3d;)Lorg/joml/Vector3d;", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$linear(Vector3d dest, CallbackInfoReturnable<Vector3d> cir) {
        if (!((RigidBodyHandle) (Object) this).isValid()) {
            cir.setReturnValue(dest.zero());
        }
    }

    @Inject(method = "getAngularVelocity(Lorg/joml/Vector3d;)Lorg/joml/Vector3d;", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$angular(Vector3d dest, CallbackInfoReturnable<Vector3d> cir) {
        if (!((RigidBodyHandle) (Object) this).isValid()) {
            cir.setReturnValue(dest.zero());
        }
    }
}
