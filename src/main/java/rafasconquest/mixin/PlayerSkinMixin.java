package rafasconquest.mixin;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Players are drawn in their character's painted Recruits skin, never their own ({@link rafasconquest.client.CharacterSkins}). */
@Mixin(AbstractClientPlayer.class)
public abstract class PlayerSkinMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void rafasconquest$characterSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        cir.setReturnValue(rafasconquest.client.CharacterSkins.skin(((AbstractClientPlayer) (Object) this).getUUID(), cir.getReturnValue()));
    }
}
