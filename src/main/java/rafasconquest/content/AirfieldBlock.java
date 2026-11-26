package rafasconquest.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import rafasconquest.politics.Airfields;

/** The Airfield: set in a city you hold, in the Steam age, it lets that city raise an air fleet ({@link Airfields}). */
public class AirfieldBlock extends Block {
    public AirfieldBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (placer instanceof ServerPlayer player) {
            Airfields.placed(player, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel server) {
            Airfields.broken(server.getServer(), pos);
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
