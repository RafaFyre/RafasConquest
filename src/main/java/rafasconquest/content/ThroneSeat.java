package rafasconquest.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** The unseen seat a player rides while sat on a throne; gone as soon as nobody sits on it. Never saved. */
public class ThroneSeat extends Entity {
    public ThroneSeat(EntityType<? extends ThroneSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Sits {@code player} on the throne at {@code pos}, looking the way it faces. */
    public static void sit(ServerPlayer player, BlockPos pos, Direction facing) {
        ThroneSeat seat = new ThroneSeat(rafasconquest.npc.ConquestEntities.THRONE_SEAT.get(), player.level());
        seat.setPos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5); // the cushion's top
        seat.setYRot(facing.toYRot());
        player.level().addFreshEntity(seat);
        player.setYRot(facing.toYRot());
        player.setYHeadRot(facing.toYRot());
        player.startRiding(seat, true);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && getPassengers().isEmpty() && tickCount > 2) {
            discard();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
