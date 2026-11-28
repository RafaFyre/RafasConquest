package rafasconquest.content;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/**
 * Where a hand-placed Light Missile stands, or a jet parks, in a hull file (the user's, 2026-11-27): the missile's foot,
 * or the jet's bottom middle block, and (a jet) which way it faces. Its placeholder is every block joined to it at or
 * above its height, cut away at spawn for the real missile or fighter in its side's colours ({@code ShipHulls.racksOf}).
 * {@link ShipPartItem} places one with its placeholder.
 */
public final class RackMarkerBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** A jet's marker, not a missile's. */
    public final boolean jet;

    public RackMarkerBlock(Properties properties, boolean jet) {
        super(properties);
        this.jet = jet;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
    }

    @Override
    protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }
}
