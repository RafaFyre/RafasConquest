package rafasconquest.content;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** A treasury counter: right-click for your bank account and to pay the city ({@link rafasconquest.peerage.Treasury}). */
public class TreasuryBlock extends Block {
    public TreasuryBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server) {
            rafasconquest.peerage.Treasury.openAt(server, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
