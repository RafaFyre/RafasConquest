package rafasconquest.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import rafasconquest.peerage.FirstStone;

/** The First Stone: right-click to found a city in a county with none, then to manage it ({@link FirstStone}). */
public class FirstStoneBlock extends Block {
    public FirstStoneBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server) {
            FirstStone.use(server, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
