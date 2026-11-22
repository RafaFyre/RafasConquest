package rafasconquest.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.talhanation.recruits.entities.AbstractRecruitEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Recruits draws its home biome's villager clothes over every recruit, hats included (swamp, snowy, desert...), so
 * soldiers kept the hat they wore as villagers, even under a helmet. This draws that layer without the head.
 */
@Mixin(targets = {"com.talhanation.recruits.client.render.layer.RecruitVillagerBiomeLayer",
        "com.talhanation.recruits.client.render.layer.RecruitHumanBiomeLayer"}, remap = false)
public class RecruitBiomeHatMixin {
    @Unique
    private boolean rafasconquest$head, rafasconquest$hat;

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/talhanation/recruits/entities/AbstractRecruitEntity;FFFFFF)V",
            at = @At("HEAD"))
    private void rafasconquest$hideHat(PoseStack pose, MultiBufferSource buffers, int light, AbstractRecruitEntity recruit,
                                       float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        HumanoidModel<?> model = rafasconquest$model();
        rafasconquest$head = model.head.visible;
        rafasconquest$hat = model.hat.visible;
        model.head.visible = false;
        model.hat.visible = false;
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/talhanation/recruits/entities/AbstractRecruitEntity;FFFFFF)V",
            at = @At("RETURN"))
    private void rafasconquest$restoreHat(PoseStack pose, MultiBufferSource buffers, int light, AbstractRecruitEntity recruit,
                                          float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        HumanoidModel<?> model = rafasconquest$model();
        model.head.visible = rafasconquest$head;
        model.hat.visible = rafasconquest$hat;
    }

    @Unique
    private HumanoidModel<?> rafasconquest$model() {
        return (HumanoidModel<?>) ((RenderLayer<?, ?>) (Object) this).getParentModel();
    }
}
