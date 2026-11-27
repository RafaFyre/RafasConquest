package rafasconquest.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game's camera clips everything past 4x the render distance (768 blocks at 12 chunks): Sable's real ships and
 * missiles, and our glows, tracers and smoke drawn with its projection, all vanished there mid-flight in air battles
 * (the user's clip, 2026-11-26). Pushed out to {@link #FAR}. With the near plane at 0.05 a block, depth steps hardly
 * depend on the far plane, so near terrain loses nothing; the chunks drawn are still the render distance's.
 */
@Mixin(GameRenderer.class)
public class GameRendererFarPlaneMixin {
    /** Blocks: past a carrier's reach (7000), so nothing in a battle is cut off. */
    private static final float FAR = 16384;

    @Inject(method = "getDepthFar", at = @At("RETURN"), cancellable = true)
    private void rafasconquest$farther(CallbackInfoReturnable<Float> cir) {
        if (cir.getReturnValueF() < FAR) {
            cir.setReturnValue(FAR);
        }
    }
}
