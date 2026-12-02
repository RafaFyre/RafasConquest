package rafasconquest.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Weapons Console: a blue lectern on a Levitite Age ship's bridge (the user's, 2026-12-02). Each works one of its
 * ship's turrets from afar: the turret's crew stand at it, not in the turning turret. FACING is the way its crewman
 * looks; he stands behind it ({@link #post}).
 */
public class WeaponsConsoleBlock extends HorizontalDirectionalBlock {
    private static final com.mojang.serialization.MapCodec<WeaponsConsoleBlock> CODEC = simpleCodec(WeaponsConsoleBlock::new);

    public WeaponsConsoleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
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
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    /** Where its gunner stands (its loader beside him, clockwise): behind it, at its height. */
    public static BlockPos post(BlockPos console, BlockState state) {
        return console.relative(state.getValue(FACING).getOpposite());
    }

    // The lectern's slope faces its crewman, behind it.
    private static BlockState lectern(BlockState state) {
        return Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, state.getValue(FACING).getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return lectern(state).getShape(level, pos, context);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return lectern(state).getCollisionShape(level, pos, context);
    }
}
