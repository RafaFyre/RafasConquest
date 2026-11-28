package rafasconquest.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import rafasconquest.battle.AirGuns;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Places a ship part on a hull being built (the user's, 2026-11-27): a Main or Autocannon Turret, a Light Missile or a
 * parked Jet, standing on the block clicked, facing the way the player faces, with its marker in it (its floor middle,
 * its foot, its bottom middle) saying so in the hull file. Nothing is placed unless all its room is clear.
 */
public final class ShipPartItem extends Item {
    /** Its blocks for a facing, its marker at (0, 0, 0) standing on the block clicked. */
    private final Function<Direction, List<ShipHulls.Part>> shape;

    public ShipPartItem(Properties properties, Function<Direction, List<ShipHulls.Part>> shape) {
        super(properties);
        this.shape = shape;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        List<ShipHulls.Part> parts = shape.apply(context.getPlayer().getDirection());
        BlockPos origin = context.getClickedPos().above();
        for (ShipHulls.Part p : parts) {
            if (!level.getBlockState(origin.offset(p.x(), p.y(), p.z())).canBeReplaced()) {
                if (!level.isClientSide) {
                    context.getPlayer().displayClientMessage(Component.literal("No room for it here"), true);
                }
                return InteractionResult.FAIL;
            }
        }
        if (!level.isClientSide) {
            for (ShipHulls.Part p : parts) {
                level.setBlock(origin.offset(p.x(), p.y(), p.z()), p.state(), 3);
            }
            if (!context.getPlayer().getAbilities().instabuild) {
                context.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A turret as {@code SableLink.turret} builds a turreted airship's, its floor's middle the marker, guns {@code facing}. */
    static List<ShipHulls.Part> turret(boolean auto, Direction facing) {
        int floor = ShipHulls.DECK + 1;
        List<ShipHulls.Part> out = new ArrayList<>();
        for (ShipHulls.Part p : rafasconquest.bridge.SableLink.turret(new AirGuns.Turret(0, 0, AirGuns.Facing.BOW, auto))) {
            var state = p.x() == 0 && p.y() == floor && p.z() == 0
                    ? ConquestContent.TURRET_MARKER.get().defaultBlockState().setValue(TurretMarkerBlock.AUTO, auto)
                    : p.state();
            out.add(new ShipHulls.Part(p.x(), p.y() - floor, p.z(), state));
        }
        return ShipHulls.turned(out, facing);
    }

    /** A Light Missile: its marker the foot, netherite up to its height (the real one is built there at spawn). */
    static List<ShipHulls.Part> missile(Direction facing) {
        List<ShipHulls.Part> out = new ArrayList<>(ShipHulls.missileParts(new ShipHulls.Rack(0, 0, 0, facing, false, java.util.Set.of())));
        out.set(0, new ShipHulls.Part(0, 0, 0, ConquestContent.MISSILE_MARKER.get().defaultBlockState().setValue(RackMarkerBlock.FACING, facing)));
        return out;
    }

    /** A parked fighter facing {@code facing}, white and red as a placeholder (it is built in its side's colours at spawn). */
    static List<ShipHulls.Part> jet(Direction facing) {
        List<ShipHulls.Part> out = new ArrayList<>();
        for (ShipHulls.Part p : ShipHulls.jetParts(facing, DyeColor.WHITE, DyeColor.RED)) {
            out.add(p.x() == 0 && p.y() == 0 && p.z() == 0
                    ? new ShipHulls.Part(0, 0, 0, ConquestContent.JET_MARKER.get().defaultBlockState().setValue(RackMarkerBlock.FACING, facing)) : p);
        }
        return out;
    }
}
