package rafasconquest.bridge;

import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintHandle;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rafasconquest.RafasConquest;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A levitite ship's Light Missiles (the user's, 2026-11-25): each a Sable body of its own, 1x1x3 of netherite, standing
 * upright in a deck cell ({@link rafasconquest.battle.MissileCells}), held there by a fixed joint with no contacts until
 * it is launched ({@link #take}); then {@link LevititeMissiles} flies it. A ship's supply is the missiles still aboard.
 */
final class MissileRacks {
    static final String TAG = RafasConquest.MOD_ID + ":missile";
    /** A Light Missile's height (blocks), standing on the deck. */
    static final int HEIGHT = 3;

    static final class Rack {
        /** Its ship's craft id ({@link AirshipLink.Craft#id}). */
        final UUID craft;
        final String key;
        /** A parked fighter on a carrier's deck (CarrierWings), not a missile. */
        final boolean fighter;
        /** Its joint's point on the hull and on itself, each from its plot's least corner (Sable may move a body's plot). */
        final Vector3d onHull, onSelf;
        UUID body;
        @Nullable FixedConstraintHandle joint;
        /** The hull body its joint holds it to (Sable may rebuild the hull under a new one). */
        @Nullable UUID jointHull;
        /**
         * A jet's nose bearing in its body (0: +z; a hand-built one parked another way), and its own blocks, centred, to build
         * it again in flight; null: the stock fighter's.
         */
        double nose;
        @Nullable List<rafasconquest.style.ShipHulls.Part> parts;
        /** Its body as {@link #takeRack} took it. */
        @Nullable ServerSubLevel taken;

        Rack(UUID craft, String key, boolean fighter, Vector3d onHull, Vector3d onSelf, UUID body) {
            this.craft = craft;
            this.fighter = fighter;
            this.key = key;
            this.onHull = onHull;
            this.onSelf = onSelf;
            this.body = body;
        }
    }

    static final List<Rack> racks = new ArrayList<>();

    private MissileRacks() {
    }

    /**
     * Card {@code card}'s missiles, each its own group of blocks (in the hull's frame, standing on its deck), in cells
     * none of {@code hull}'s blocks fill; as many as it carries, or as fit.
     */
    static List<List<ShipHulls.Part>> parts(rafasconquest.battle.AirCard card, List<ShipHulls.Part> hull) {
        rafasconquest.core.SeaLanes.Size size = rafasconquest.core.SeaLanes.Size.byId(card.hull);
        if (size == null || card.missiles <= 0) {
            return List.of();
        }
        Set<Long> taken = new HashSet<>();
        hull.forEach(p -> taken.add(BlockPos.asLong(p.x(), p.y(), p.z())));
        var netherite = Blocks.NETHERITE_BLOCK.defaultBlockState();
        List<List<ShipHulls.Part>> out = new ArrayList<>();
        for (int[] c : rafasconquest.battle.MissileCells.of(size.length, rafasconquest.battle.AirGuns.turrets(card), rafasconquest.battle.AirGuns.of(card))) {
            if (out.size() == card.missiles) {
                break;
            }
            List<ShipHulls.Part> missile = new ArrayList<>();
            boolean clear = taken.contains(BlockPos.asLong(c[0], ShipHulls.DECK, c[1])); // it stands on the deck
            for (int y = ShipHulls.DECK + 1; y <= ShipHulls.DECK + HEIGHT; y++) {
                clear &= !taken.contains(BlockPos.asLong(c[0], y, c[1]));
                missile.add(new ShipHulls.Part(c[0], y, c[1], netherite));
            }
            if (clear) {
                out.add(missile);
            }
        }
        return out;
    }

    private static Vector3d min(ServerSubLevel sub) {
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        return new Vector3d(box.minX(), box.minY(), box.minZ());
    }

    /** The middle of a body's blocks, in its plot. */
    static Vector3d middle(ServerSubLevel sub) {
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        return new Vector3d((box.minX() + box.maxX() + 1) / 2.0, (box.minY() + box.maxY() + 1) / 2.0, (box.minZ() + box.maxZ() + 1) / 2.0);
    }

    /** Missile body {@code body}, just built where it stands on {@code hull} (both as built), racked aboard craft {@code craft}. */
    static void add(ServerLevel level, ServerSubLevel hull, ServerSubLevel body, UUID craft, String key, boolean fighter) {
        add(level, hull, body, craft, key, fighter, 0, null);
    }

    /** As above, a jet with its nose bearing and (hand-built) its own blocks. */
    static void add(ServerLevel level, ServerSubLevel hull, ServerSubLevel body, UUID craft, String key, boolean fighter,
                    double nose, @Nullable List<rafasconquest.style.ShipHulls.Part> parts) {
        add(level, hull, body, craft, key, fighter, nose, parts, w -> hull.logicalPose().transformPositionInverse(w, new Vector3d()));
    }

    /** As above, {@code inHullPlot} taking a world point to the hull's plot (a body built after its hull has moved off). */
    static void add(ServerLevel level, ServerSubLevel hull, ServerSubLevel body, UUID craft, String key, boolean fighter,
                    double nose, @Nullable List<rafasconquest.style.ShipHulls.Part> parts, java.util.function.UnaryOperator<Vector3d> inHullPlot) {
        Vector3d own = middle(body);
        Vector3d world = body.logicalPose().transformPosition(own, new Vector3d());
        Vector3d onHull = inHullPlot.apply(world).sub(min(hull));
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putString(TAG, key);
        body.setUserDataTag(tag);
        body.setName((fighter ? "Fighter " : "Missile ") + key);
        SubLevelContainer.getContainer(level).addForceLoadTicket(body, dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        Rack r = new Rack(craft, key, fighter, onHull, own.sub(min(body), new Vector3d()), body.getUniqueId());
        r.nose = nose;
        r.parts = parts == null ? null : rafasconquest.style.ShipHulls.centred(parts);
        racks.add(r);
    }

    /** Missiles still racked aboard craft {@code craft}. */
    static int loaded(UUID craft, boolean fighters) {
        return (int) racks.stream().filter(r -> r.craft.equals(craft) && r.fighter == fighters).count();
    }

    /** Unracks one of craft {@code craft}'s missiles (its joint let go) and gives its body; null with none left aboard. */
    @Nullable
    static ServerSubLevel take(ServerLevel level, UUID craft, boolean fighter) {
        Rack r = takeRack(level, craft, fighter);
        return r == null ? null : r.taken;
    }

    /** As {@link #take}, the rack itself (a jet's nose and blocks with it), its body in {@link Rack#taken}. */
    @Nullable
    static Rack takeRack(ServerLevel level, UUID craft, boolean fighter) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        for (Rack r : racks) {
            ServerSubLevel self = r.craft.equals(craft) && r.fighter == fighter && container != null ? body(container, r) : null;
            if (self != null) {
                if (r.joint != null && r.joint.isValid()) {
                    r.joint.remove();
                }
                racks.remove(r);
                r.taken = self;
                return r;
            }
        }
        return null;
    }

    @Nullable
    private static ServerSubLevel body(ServerSubLevelContainer container, Rack r) {
        if (container.getSubLevel(r.body) instanceof ServerSubLevel sub && !sub.isRemoved()) {
            return sub;
        }
        for (var each : container.getAllSubLevels()) {
            if (each instanceof ServerSubLevel sub && !sub.isRemoved() && sub.getUserDataTag() != null
                    && r.key.equals(sub.getUserDataTag().getString(TAG))) {
                r.body = sub.getUniqueId();
                r.joint = null;
                return sub;
            }
        }
        return null;
    }

    /** Each overworld tick: every racked missile held to its ship; one whose ship is gone goes with it. */
    static void tick(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        if (level.getGameTime() % 200 == 0) {
            sweep(container);
        }
        racks.removeIf(r -> {
            AirshipLink.Craft craft = AirshipLink.crafts.get(r.craft);
            ServerSubLevel self = body(container, r);
            ServerSubLevel hull = craft != null && container.getSubLevel(craft.body) instanceof ServerSubLevel h && !h.isRemoved() ? h : null;
            if (self != null && hull != null && self.getUniqueId().equals(hull.getUniqueId())) {
                return true; // Sable rebuilt the ship with this missile as part of it: nothing separate left to hold
            }
            if (craft == null || hull == null && CarrierWings.isDeck(r.craft)) { // a battle carrier's real ship taken away: what it held with it
                if (self != null) {
                    container.removeSubLevel(self, SubLevelRemovalReason.REMOVED);
                }
                return true;
            }
            if (self != null && hull != null && r.joint != null && r.joint.isValid() && !hull.getUniqueId().equals(r.jointHull)) {
                r.joint.remove(); // its ship was rebuilt under a new body: held to that one from now
                r.joint = null;
            }
            if (self != null && hull != null && (r.joint == null || !r.joint.isValid())) {
                Vector3d onSelf = min(self).add(r.onSelf);
                Vector3d onHull = AirTurrets.anchorOn(hull, self, onSelf);
                if (onHull == null) {
                    return true; // came off its ship: a stray now, taken away by the sweep
                }
                r.onHull.set(onHull).sub(min(hull));
                Quaterniond rel = new Quaterniond(hull.logicalPose().orientation()).conjugate().mul(self.logicalPose().orientation());
                r.joint = container.physicsSystem().getPipeline().addConstraint(self, hull, new FixedConstraintConfiguration(onSelf, onHull, rel));
                r.joint.setContactsEnabled(false);
                r.jointHull = hull.getUniqueId();
            }
            return false;
        });
    }

    /** Takes away every missile body that is no racked or flying missile of ours (left from a game before a restart). */
    private static void sweep(ServerSubLevelContainer container) {
        Set<String> ours = new HashSet<>();
        racks.forEach(r -> ours.add(r.key));
        Set<UUID> flying = LevititeMissiles.bodies();
        flying.addAll(CarrierWings.bodies());
        List<ServerSubLevel> strays = new ArrayList<>();
        for (var each : container.getAllSubLevels()) {
            if (each instanceof ServerSubLevel sub && !sub.isRemoved() && sub.getUserDataTag() != null && sub.getUserDataTag().contains(TAG)
                    && !ours.contains(sub.getUserDataTag().getString(TAG)) && !flying.contains(sub.getUniqueId())) {
                strays.add(sub);
            } else if (each instanceof ServerSubLevel sub && !sub.isRemoved() && sub.getUserDataTag() != null
                    && sub.getUserDataTag().contains(SkyMissiles.TAG) && !SkyMissiles.flying(sub.getUniqueId())) {
                strays.add(sub); // a sky battle's missile left from before
            }
        }
        strays.forEach(s -> container.removeSubLevel(s, SubLevelRemovalReason.REMOVED));
    }

    /** Before the ship {@code hull} is teleported to ({@code position}, {@code orientation}): its racked missiles with it (as AirTurrets.follow). */
    static void follow(ServerLevel level, ServerSubLevel hull, Vector3dc position, Quaterniondc orientation) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        AirshipLink.Craft craft = null;
        for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
            if (hull.getUniqueId().equals(c.body)) {
                craft = c;
            }
        }
        for (Rack r : racks) {
            if (!r.craft.equals(craft != null ? craft.id : hull.getUniqueId())) {
                continue;
            }
            ServerSubLevel self = body(container, r);
            if (self != null && self.getUniqueId().equals(hull.getUniqueId())) {
                continue; // the hull itself (see tick)
            }
            RigidBodyHandle body = self == null ? null : RigidBodyHandle.of(self);
            if (body == null || !body.isValid()) {
                continue;
            }
            Vector3d onHull = local(hull.logicalPose(), min(hull).add(r.onHull));
            Vector3d onSelf = local(self.logicalPose(), min(self).add(r.onSelf));
            Vector3d joint = orientation.transform(onHull, new Vector3d()).add(position);
            body.teleport(joint.sub(orientation.transform(onSelf, new Vector3d())), new Quaterniond(orientation));
        }
    }

    private static Vector3d local(Pose3dc pose, Vector3d plot) {
        Vector3d off = pose.transformPosition(plot, new Vector3d()).sub(pose.position());
        return new Quaterniond(pose.orientation()).conjugate().transform(off);
    }
}
