package rafasconquest.content;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Levitite ore, found near bedrock in each province's vein. {@link #PURITY} (1 to 4) is the vein's purity: how much
 * raw levitite mining one block gives (its loot table reads it).
 */
public class LevititeOreBlock extends Block {
    public static final IntegerProperty PURITY = IntegerProperty.create("purity", 1, 4);

    public LevititeOreBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PURITY, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PURITY);
    }
}
