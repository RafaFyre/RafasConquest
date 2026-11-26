package rafasconquest.style;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * A fighter as a real Sable craft (sky battles near players), in a hull's frame (x across, y up, z to the bow): a
 * three-wide fuselage in its side's base dye, swept wings and tail with tips of the band's, a glass canopy, two guns
 * (lightning rods) at the wing roots, and levitite cores under it. shortcut: its shape is ours, the user gave none.
 */
public final class FighterHull {
    /** Its card's size ({@code units/ships/fighter.json}): bow to tail, and wing tip to wing tip. */
    public static final int LENGTH = 12, SPAN = 11;

    private FighterHull() {
    }

    public static List<ShipHulls.Part> of(DyeColor sail, DyeColor stripe) {
        BlockState body = concrete(sail), band = concrete(stripe);
        List<ShipHulls.Part> parts = new ArrayList<>();
        for (int z = -5; z <= 6; z++) { // the fuselage: one wide at nose and tail, three in between
            parts.add(new ShipHulls.Part(0, 0, z, body));
            if (z >= -4 && z <= 4) {
                parts.add(new ShipHulls.Part(-1, 0, z, body));
                parts.add(new ShipHulls.Part(1, 0, z, body));
            }
        }
        for (int z = -4; z <= 0; z++) {
            parts.add(new ShipHulls.Part(0, 1, z, body)); // the spine
        }
        for (int z = 1; z <= 3; z++) {
            parts.add(new ShipHulls.Part(0, 1, z, Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState())); // the canopy
        }
        for (int s : new int[]{-1, 1}) {
            for (int a = 2; a <= 5; a++) { // the wings, swept: shorter toward the tip, the tip the band's
                int front = a <= 3 ? 1 : a == 4 ? 0 : -1;
                for (int z = -1; z <= front; z++) {
                    parts.add(new ShipHulls.Part(s * a, 0, z, a == 5 ? band : body));
                }
            }
            for (int a = 2; a <= 3; a++) {
                parts.add(new ShipHulls.Part(s * a, 0, -5, a == 3 ? band : body)); // the tailplanes
            }
            parts.add(new ShipHulls.Part(s * 2, 0, 2, Blocks.LIGHTNING_ROD.defaultBlockState()
                    .setValue(LightningRodBlock.FACING, Direction.SOUTH))); // a gun, laid to the bow
        }
        parts.add(new ShipHulls.Part(0, 1, -5, body)); // the fin
        parts.add(new ShipHulls.Part(0, 2, -5, band));
        parts.add(new ShipHulls.Part(0, 2, -4, band));
        parts.addAll(AirBalloons.keel(3)); // 3x3 levitite cores under the fuselage
        return parts;
    }

    private static BlockState concrete(DyeColor dye) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.withDefaultNamespace(dye.getName() + "_concrete")).defaultBlockState();
    }
}
