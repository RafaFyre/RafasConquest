package rafasconquest.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rafasconquest.bridge.RecruitsBattle;

/**
 * Recruits' lava check walks down from random spots near each soldier until it meets a block: aboard an airship
 * hundreds of blocks of air, every tick (Spark 2026-11-26: 5% of the server thread). In a sea or air battle there is
 * no lava to flee on a deck, so it is skipped (the user's, 2026-11-26).
 */
@Pseudo
@Mixin(targets = "com.talhanation.recruits.entities.ai.FleeFire", remap = false)
public class RecruitsFleeFireMixin {
    @Inject(method = "isNearLava", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$noLavaAboard(CallbackInfoReturnable<Boolean> cir) {
        if (RecruitsBattle.fleetsFighting()) {
            cir.setReturnValue(false);
        }
    }
}
