package rafasconquest.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rafasconquest.client.CourtEntrance;

/**
 * The game moves the local player, and tells the server where they are, only while the camera is the player. During Hold
 * Court's entrance the camera is our own, so the player walking up the rug is let move (and be seen moving) all the same.
 */
@Mixin(LocalPlayer.class)
public class LocalPlayerCameraMixin {
    @Inject(method = "isControlledCamera", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$walkingIn(CallbackInfoReturnable<Boolean> cir) {
        // In Levitite Captain Mode the player must keep riding their ship's deck (and telling the server so), or they lose its helm.
        if (CourtEntrance.active() || rafasconquest.client.CaptainMode.active()) {
            cir.setReturnValue(true);
        }
    }
}
