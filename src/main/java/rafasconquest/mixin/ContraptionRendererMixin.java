package rafasconquest.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create's plain contraption renderer (what draws a contraption once Flywheel's visual for it is cleared) leaves Big
 * Cannons alone: {@code client.BigCannonFigures} draws them in our GPU instancing. Applied only where Create is.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer")
public class ContraptionRendererMixin {
    @Inject(method = "shouldRender(Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void rafasconquest$cannonsAreOurs(com.simibubi.create.content.contraptions.AbstractContraptionEntity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (rafasconquest.client.BigCannonFigures.ours(entity)) {
            cir.setReturnValue(false);
        }
    }
}
