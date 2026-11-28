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
 * {@link TurretItem} places one with its turret; it stays in the turret's body, marking its pivot.
 */
public final class TurretMarkerBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty AUTO = BooleanProperty.create("auto");

    public TurretMarkerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(AUTO, false));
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
        builder.add(FACING, AUTO);
    }
}
