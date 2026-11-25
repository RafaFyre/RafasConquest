package rafasconquest.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import rafasconquest.net.ConquestNetwork;

/**
 * A Dock Block: marks a port's docking area, a box ({@link DockBlockEntity}) that ships look for to moor in. The Sea Dock
 * is for Sable ships on the water; the Sky Dock the same for airships. Right-clicked, it opens its box to edit.
 */
public class DockBlock extends BaseEntityBlock {
    private static final MapCodec<DockBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.BOOL.fieldOf("sky").forGetter(b -> b.sky), propertiesCodec()).apply(i, DockBlock::new));

    public final boolean sky;

    public DockBlock(boolean sky, Properties properties) {
        super(properties);
        this.sky = sky;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof DockBlockEntity dock) {
            ConquestNetwork.openDock(server, pos, sky, dock.box());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DockBlockEntity(pos, state);
    }
}
