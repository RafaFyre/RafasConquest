package rafasconquest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A Big Cannons shell passes through the ship that fired it (its hull, turrets and missiles): its trace meeting one of
 * that ship's blocks is a miss (the user's, 2026-11-29). shortcut: whatever lies past that block in the same tick's
 * trace is missed too; fine, a tick of flight past a ship's own side is rarely anything.
 */
@Mixin(targets = "rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile", remap = false)
public abstract class ShellOwnShipMixin {
    @WrapOperation(method = "clipAndDamage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"))
    private BlockHitResult rafasconquest$spareOwnShip(Level level, ClipContext ctx, Operation<BlockHitResult> original) {
        BlockHitResult hit = original.call(level, ctx);
        if (hit.getType() == HitResult.Type.BLOCK && level instanceof ServerLevel server
                && rafasconquest.bridge.FarBlasts.ownShipAt((Entity) (Object) this, server, hit.getBlockPos())) {
            return BlockHitResult.miss(ctx.getTo(), hit.getDirection(), BlockPos.containing(ctx.getTo()));
        }
        return hit;
    }
}
