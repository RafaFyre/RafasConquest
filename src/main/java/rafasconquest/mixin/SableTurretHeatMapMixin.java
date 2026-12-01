package rafasconquest.mixin;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rafasconquest.RafasConquest;

/**
 * A turret's own heatmap (fire and damage spread through its small hull) ticks body for body the same as its ship's
 * (Spark 2026-12-01: up to 16 turrets a ship, their own heatmap managers a real share of the server thread). A turret
 * carries nothing worth spreading heat through on its own, so its heatmap is skipped; its hull's is untouched
 * (the user's, 2026-12-01). The turret tag is {@link rafasconquest.bridge.AirTurrets}'s own.
 */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.sublevel.plot.heat.SubLevelHeatMapManager", remap = false)
public class SableTurretHeatMapMixin {
    private static final String TURRET_TAG = RafasConquest.MOD_ID + ":turret";

    @Shadow
    @Final
    private ServerSubLevel subLevel;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void rafasconquest$skipTurretHeat(CallbackInfo ci) {
        CompoundTag tag = subLevel.getUserDataTag();
        if (tag != null && tag.contains(TURRET_TAG)) {
            ci.cancel();
        }
    }
}
