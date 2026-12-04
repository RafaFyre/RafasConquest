package rafasconquest.client;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import rafasconquest.style.ShipHulls;

import java.util.List;

/**
 * Create Big Cannons' own look for the far airships' fire ({@link ArrowVolleys}): its solid shot's block model in
 * flight (drawn instanced, {@link OarFigures#figure}); its plume is ours now (FarSmoke.muzzleHere). Touches Big Cannons only
 * here, so without it the rest of the client never loads its classes.
 */
final class CbcEffects {
    private static final ResourceLocation SHOT = ResourceLocation.fromNamespaceAndPath("createbigcannons", "solid_shot");
    private static List<ShipHulls.Part> shell;

    private CbcEffects() {
    }

    /** Whether Big Cannons is here to draw with. */
    static boolean present() {
        return BuiltInRegistries.BLOCK.containsKey(SHOT);
    }

    /** A solid shot standing nose up, as one hull part (its model shared by every shell in flight). */
    static List<ShipHulls.Part> shell() {
        if (shell == null) {
            BlockState state = BuiltInRegistries.BLOCK.get(SHOT).defaultBlockState();
            if (state.hasProperty(BlockStateProperties.FACING)) {
                state = state.setValue(BlockStateProperties.FACING, Direction.UP);
            }
            shell = List.of(new ShipHulls.Part(0, 0, 0, state.isAir() ? Blocks.IRON_BLOCK.defaultBlockState() : state));
        }
        return shell;
    }
}
