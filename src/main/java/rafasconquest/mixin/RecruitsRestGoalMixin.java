package rafasconquest.mixin;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rafasconquest.bridge.RecruitsBattle;

/**
 * Recruits' RestGoal walks its stack of nearby beds whenever a soldier's health or morale dips (Spark 2026-12-01: 3%
 * of the server thread in a Levitite fight, hundreds of soldiers rechecking it). A battle has no beds worth finding,
 * so the search is skipped for its own soldiers while the battle is being fought (the user's, 2026-12-01).
 */
@Pseudo
@Mixin(targets = "com.talhanation.recruits.entities.ai.RestGoal", remap = false)
public class RecruitsRestGoalMixin {
    @Shadow
    @Final
    private AbstractRecruitEntity recruit;

    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$noBedsInBattle(CallbackInfoReturnable<Boolean> cir) {
        if (RecruitsBattle.fighting() && RecruitsBattle.isOurs(recruit)) {
            cir.setReturnValue(false);
        }
    }
}
