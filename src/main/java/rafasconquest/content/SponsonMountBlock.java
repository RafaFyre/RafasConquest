package rafasconquest.content;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/**
 * A Sponson Cannon Mount (the user's, 2026-11-29): a Big Cannons mount on its side, standing out of a hull's side
 * {@link #FACING}, its gun two out from it pointing {@link #GUN}. Big Cannons has no sideways mount, so this one works only
 * in a Sponson turret: at spawn the turret's body is built upright, with Big Cannons' own mount in its place
 * ({@code ShipHulls.upright}), and turned onto the hull's side.
 */
public final class SponsonMountBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final DirectionProperty GUN = DirectionProperty.create("gun");

    public SponsonMountBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.EAST).setValue(GUN, Direction.SOUTH));
    }

    /** Out of the side clicked (else toward the placer), its gun the placer's way if that lies across it, else clockwise of it. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction out = context.getClickedFace().getAxis().isHorizontal() ? context.getClickedFace() : context.getHorizontalDirection().getOpposite();
        Direction gun = context.getHorizontalDirection();
        return defaultBlockState().setValue(FACING, out).setValue(GUN, gun.getAxis() == out.getAxis() ? out.getClockWise() : gun);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING))).setValue(GUN, rotation.rotate(state.getValue(GUN)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(GUN, mirror.mirror(state.getValue(GUN)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, GUN);
    }
}
