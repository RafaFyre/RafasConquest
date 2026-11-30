package rafasconquest.content;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/**
 * Where a turret stands in a hull file (the user's, 2026-11-27): the point it turns about, in its floor; which way its guns
 * point at rest ({@link #FACING}); and whether it is an Autocannon Turret ({@link #AUTO}) or a Main Turret. A Create
 * schematic holds only blocks, never Sable bodies, so this is how a hand-built hull says which blocks turn as a turret:
 * every block joined to it at or above its height ({@code ShipHulls.turretsOf}), so it needs a block of air round it.
 * {@link ShipPartItem} places one with its turret; it stays in the turret's body, marking its pivot. {@link #UP} is the way
 * the turret stands out of its hull, the axis it turns about: up on a deck, down for a Dorsal turret hung under the hull,
 * out of the side for a Sponson turret (the user's, 2026-11-29); its blocks are those joined to it on that side of it.
 */
public final class TurretMarkerBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty AUTO = BooleanProperty.create("auto");
    public static final DirectionProperty UP = DirectionProperty.create("up");

    public TurretMarkerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(AUTO, false).setValue(UP, Direction.UP));
    }

    @Override
    protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING))).setValue(UP, rotation.rotate(state.getValue(UP)));
    }

    @Override
    protected BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(UP, mirror.mirror(state.getValue(UP)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, AUTO, UP);
    }
}
