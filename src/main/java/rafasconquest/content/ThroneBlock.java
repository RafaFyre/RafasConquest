package rafasconquest.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Throne Seat: where court is held. FACING is the way the seated look, towards the room; a right-click sits there
 * ({@link ThroneSeat}), shift gets up.
 */
public class ThroneBlock extends HorizontalDirectionalBlock {
    private static final com.mojang.serialization.MapCodec<ThroneBlock> CODEC = simpleCodec(ThroneBlock::new);
    /** The seat, then the back along the north edge (the model faces south), rotated per facing. */
    private static final VoxelShape SEAT = Block.box(1, 0, 1, 15, 8, 15);

    public ThroneBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    @Override
    protected com.mojang.serialization.MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()); // faces whoever put it down
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction back = state.getValue(FACING).getOpposite();
        int x0 = back == Direction.WEST ? 1 : back == Direction.EAST ? 12 : 1;
        int x1 = back == Direction.WEST ? 4 : back == Direction.EAST ? 15 : 15;
        int z0 = back == Direction.NORTH ? 1 : back == Direction.SOUTH ? 12 : 1;
        int z1 = back == Direction.NORTH ? 4 : back == Direction.SOUTH ? 15 : 15;
        return Shapes.or(SEAT, Block.box(x0, 8, z0, x1, 16, z1));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && !server.isPassenger()) {
            ThroneSeat.sit(server, pos, state.getValue(FACING));
            if (level.dimension() == rafasconquest.peerage.Court.DIMENSION) {
                rafasconquest.peerage.Court.resume(server);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
