package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import rafasconquest.RafasConquest;
import rafasconquest.style.ShipHulls;

import java.util.List;

/**
 * Create Big Cannons' own look for the far airships' fire ({@link ArrowVolleys}): its cannon plume where a gun fires,
 * and its solid shot's block model in flight (drawn instanced, {@link OarFigures#figure}). Touches Big Cannons only
 * here, so without it the rest of the client never loads its classes.
 */
final class CbcEffects {
    private static final ResourceLocation SHOT = ResourceLocation.fromNamespaceAndPath("createbigcannons", "solid_shot");
    private static List<ShipHulls.Part> shell;
    private static boolean broken;

    private CbcEffects() {
    }

    /** Whether Big Cannons is here to draw with. */
    static boolean present() {
        return !broken && BuiltInRegistries.BLOCK.containsKey(SHOT);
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

    /** Big Cannons' plume at a muzzle at (x, y, z), blowing along (dx, dy, dz) (unit); false if it couldn't be made. */
    static boolean plume(double x, double y, double z, double dx, double dy, double dz) {
        Minecraft mc = Minecraft.getInstance();
        if (broken || mc.level == null) {
            return false;
        }
        try {
            mc.level.addAlwaysVisibleParticle(new rbasamoyai.createbigcannons.effects.particles.plumes.BigCannonPlumeParticleData(2f, 2f, 10),
                    true, x, y, z, dx, dy, dz);
            return true;
        } catch (LinkageError | RuntimeException e) {
            broken = true;
            RafasConquest.LOGGER.warn("[volleys] Big Cannons' plume can't be made; far airship guns smoke our way", e);
            return false;
        }
    }
}
