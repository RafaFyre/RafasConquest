package rafasconquest.mixin;

import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A Sable body shot down to no blocks loses its physics body before Sable deletes its sub-level; Big Cannons' hook on
 * kicking that sub-level's entities out then asks its velocity and Rapier throws ("Body has been removed"), crashing the
 * server (2026-11-25, a turreted air battle). A removed body moves at nothing instead.
 */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle", remap = false)
public abstract class SableRemovedBodyMixin {
    @Shadow
    public abstract boolean isValid();

    @Inject(method = "getLinearVelocity(Lorg/joml/Vector3d;)Lorg/joml/Vector3d;", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$removedLinear(Vector3d dest, CallbackInfoReturnable<Vector3d> cir) {
        if (!isValid()) {
            cir.setReturnValue(dest.zero());
        }
    }

    @Inject(method = "getAngularVelocity(Lorg/joml/Vector3d;)Lorg/joml/Vector3d;", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$removedAngular(Vector3d dest, CallbackInfoReturnable<Vector3d> cir) {
        if (!isValid()) {
            cir.setReturnValue(dest.zero());
        }
    }
}
