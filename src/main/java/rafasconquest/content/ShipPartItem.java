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
    /**
     * Where a part goes on the block clicked: standing on it; a Dorsal turret hung under it; a Sponson turret out of the
     * side clicked (the user's, 2026-11-29).
     */
    public enum Mounting { DECK, DORSAL, SPONSON }

    /** Its blocks for a facing and the way it stands out (up on a deck), its marker at (0, 0, 0) beside the block clicked. */
    private final java.util.function.BiFunction<Direction, Direction, List<ShipHulls.Part>> shape;
    private final Mounting mounting;

    public ShipPartItem(Properties properties, Function<Direction, List<ShipHulls.Part>> shape) {
        this(properties, Mounting.DECK, (facing, up) -> shape.apply(facing));
    }

    public ShipPartItem(Properties properties, Mounting mounting, java.util.function.BiFunction<Direction, Direction, List<ShipHulls.Part>> shape) {
        super(properties);
        this.mounting = mounting;
        this.shape = shape;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        Direction face = context.getClickedFace();
        Direction up = switch (mounting) {
            case DECK -> Direction.UP;
            case DORSAL -> Direction.DOWN;
            case SPONSON -> face.getAxis().isHorizontal() ? face : null;
        };
        if (up == null) {
            if (!level.isClientSide) {
                context.getPlayer().displayClientMessage(Component.literal("Put it on a hull's side"), true);
            }
            return InteractionResult.FAIL;
        }
        // Its guns the player's way, or (looking along a sponson's axis) clockwise of it.
        Direction facing = context.getPlayer().getDirection();
        if (facing.getAxis() == up.getAxis()) {
            facing = up.getClockWise();
        }
        List<ShipHulls.Part> parts = shape.apply(facing, up);
        BlockPos origin = context.getClickedPos().relative(up);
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

    /**
     * A turret as {@link #turret(boolean, Direction)}, standing out of its hull {@code up}: turned about its guns' bearing,
     * its blocks, guns and marker with it, its Big Cannons mounts made Dorsal (hung) or Sponson (sideways) Cannon Mounts.
     */
    static List<ShipHulls.Part> turret(boolean auto, Direction facing, Direction up) {
        List<ShipHulls.Part> upright = turret(auto, facing);
        var q = ShipHulls.mounting(up, facing);
        if (q == null) {
            return upright;
        }
        List<ShipHulls.Part> out = new ArrayList<>();
        for (ShipHulls.Part p : ShipHulls.turned(upright, q, 0, 0, 0)) {
            var state = p.state();
            if (ShipHulls.mount(state)) {
                Direction gun = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
                state = up == Direction.DOWN
                        ? ConquestContent.DORSAL_MOUNT.get().defaultBlockState().setValue(DorsalMountBlock.FACING, gun)
                        : ConquestContent.SPONSON_MOUNT.get().defaultBlockState().setValue(SponsonMountBlock.FACING, up).setValue(SponsonMountBlock.GUN, gun);
            }
            out.add(new ShipHulls.Part(p.x(), p.y(), p.z(), state));
        }
        return out;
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
