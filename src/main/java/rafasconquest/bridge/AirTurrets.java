package rafasconquest.bridge;

import dev.ryanhcode.sable.api.physics.constraint.RotaryConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.RotaryConstraintHandle;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rafasconquest.RafasConquest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Turreted airships' turrets (the user's design, 2026-11-25): each a Sable body of its own on its hull, hinged to it on
 * an upright joint through its middle with no contacts between them, turned by its gunner toward what its ship fires on
 * (its spin set each tick, as the helm sets the hull's) within {@link #ARC} of where it points at rest; unmanned, it
 * stands as it is. Its guns lay themselves the rest of the way ({@link BigGuns}). Only {@link SkyShips} adds them.
 */
final class AirTurrets {
    static final String TAG = RafasConquest.MOD_ID + ":turret";
    private static final Vector3d UP = new Vector3d(0, 1, 0);
    /** How far either side of its rest a turret turns: short of its own ship's superstructure behind it. */
    static final double ARC = Math.toRadians(150);
    /** How hard a turret's turn closes on where it should point (per second, of the angle left). */
    private static final double GAIN = 2;
    /**
     * An autocannon turret's (the user's, 2026-11-28: fast and close enough to track missiles): its card's turn rate
     * times {@link #AUTO_TURN}, closing on its mark {@link #AUTO_GAIN} times a second.
     */
    private static final double AUTO_TURN = 4, AUTO_GAIN = 10;
    /**
     * A turret already turning at its asked rate (within this, radians a second) is left alone and not woken. The joint
     * motor tried 2026-12-01 was too weak for heavy turrets (Anterres asked 88°/s, turned 1°/s), so turrets are nudged
     * again, but only while off their asked turn.
     */
    private static final double SPIN_EPSILON = 1e-3;

    static final class Turret {
        final UUID hull;
        final String key;
        /** Where its guns point at rest, from its ship's bow (radians: 0 forward, pi aft). */
        final double restYaw;
        /** Its turn rate's most (radians a second): its card's {@code turret_turn}. */
        final double turn;
        /** Its joint's point on the hull and on itself, each from its plot's least corner (Sable may move a body's plot). */
        final Vector3d onHull, onSelf;
        UUID body;
        /** Its crew's gun: the gunner there turns it ({@link BigGuns#manned}). */
        @Nullable BlockPos lead;
        @Nullable RotaryConstraintHandle joint;
        /** The hull body its joint holds it to (Sable may rebuild the hull under a new one). */
        @Nullable UUID jointHull;
        /** Diagnostic (2026-11-29): the joint's points in each plot, and each plot's least corner when it was built. */
        Vector3d seatSelf, seatHull, minSelf0, minHull0;
        boolean cornersTold;
        /**
         * A Dorsal or Sponson turret's (the user's, 2026-11-29): how its upright-built body stands on its hull, hung under
         * it or out of its side ({@code ShipHulls.mounting}); it turns about its own up, that way out. Null on a deck.
         */
        @Nullable final Quaterniond base;

        Turret(UUID hull, String key, double restYaw, double turn, Vector3d onHull, Vector3d onSelf, UUID body, @Nullable Quaterniond base) {
            this.hull = hull;
            this.key = key;
            this.restYaw = restYaw;
            this.turn = turn;
            this.onHull = onHull;
            this.onSelf = onSelf;
            this.body = body;
            this.base = base;
        }

        /** Its orientation at rest on a hull turned {@code ship}. */
        Quaterniond rest(Quaterniondc ship) {
            return base == null ? new Quaterniond(ship) : new Quaterniond(ship).mul(base);
        }
    }

    static final List<Turret> turrets = new ArrayList<>();

    private AirTurrets() {
    }

    private static Vector3d min(ServerSubLevel sub) {
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        return new Vector3d(box.minX(), box.minY(), box.minZ());
    }

    /**
     * Where a turret turns, in its plot: under the middle of its Turret Marker (a hand-built one's, of any shape: the user's,
     * 2026-11-27), else the middle of its floor's underside.
     */
    private static Vector3d pivot(ServerLevel level, ServerSubLevel sub) {
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(pos).getBlock() instanceof rafasconquest.content.TurretMarkerBlock) {
                return new Vector3d(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            }
        }
        return floorMiddle(sub);
    }

    /** Diagnostic: whether its body holds its Turret Marker. */
    private static boolean hasMarker(ServerLevel level, ServerSubLevel sub) {
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(pos).getBlock() instanceof rafasconquest.content.TurretMarkerBlock) {
                return true;
            }
        }
        return false;
    }

    /** The middle of its floor's underside, in its plot: a turret is built square about it. */
    private static Vector3d floorMiddle(ServerSubLevel sub) {
        BoundingBox3ic box = sub.getPlot().getBoundingBox();
        return new Vector3d((box.minX() + box.maxX() + 1) / 2.0, box.minY(), (box.minZ() + box.maxZ() + 1) / 2.0);
    }

    /**
     * Turret body {@code body}, just built where it stands on {@code hull} (both as built, unturned), becomes a turret of
     * the airship {@code hull} is, pointing {@code restYaw} from its bow at rest. What it is.
     */
    static Turret add(ServerLevel level, ServerSubLevel hull, ServerSubLevel body, String key, double restYaw, double turnDegrees) {
        return add(level, hull, body, key, restYaw, turnDegrees, null, 0);
    }

    /**
     * As above, for a Dorsal or Sponson turret ({@code base} its mounting, null on a deck): its body built upright about its
     * marker and {@code lift} blocks up ({@code ShipHulls.upright}); its joint where its marker's underside lies as built
     * on its hull, out from the marker's middle the way it is mounted. Seated there on its first hold.
     */
    static Turret add(ServerLevel level, ServerSubLevel hull, ServerSubLevel body, String key, double restYaw, double turnDegrees,
                      @Nullable Quaterniond base, int lift) {
        return add(level, hull, body, key, restYaw, turnDegrees, base, lift, w -> hull.logicalPose().transformPositionInverse(w, new Vector3d()));
    }

    /**
     * As above, for a turret built after its hull has moved off where both were built (BattleShips' turrets a few a tick):
     * {@code inHullPlot} takes a point where it was built (world) to where that lies in its hull's plot, as built.
     */
    static Turret add(ServerLevel level, ServerSubLevel hull, ServerSubLevel body, String key, double restYaw, double turnDegrees,
                      @Nullable Quaterniond base, int lift, java.util.function.UnaryOperator<Vector3d> inHullPlot) {
        Vector3d own = pivot(level, body);
        Vector3d world = body.logicalPose().transformPosition(own, new Vector3d());
        if (base != null) {
            Vector3d marker = world.add(0, 0.5 - lift, 0); // its marker's middle, where it was built on its hull
            world = marker.add(base.transform(new Vector3d(0, -0.5, 0)));
        }
        Vector3d onHull = inHullPlot.apply(world).sub(min(hull));
        Turret t = new Turret(hull.getUniqueId(), key, restYaw, Math.toRadians(turnDegrees), onHull, own.sub(min(body), new Vector3d()), body.getUniqueId(), base);
        t.minSelf0 = min(body);
        t.minHull0 = min(hull);
        RafasConquest.LOGGER.info("[turrets] {} built: pivot {} its marker; at {} in its plot (corner {}), {} in its ship's (corner {})", key,
                hasMarker(level, body) ? "on" : "NOT on (none in its body: floor middle)", own, t.minSelf0, onHull, t.minHull0);
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putString(TAG, key);
        body.setUserDataTag(tag);
        body.setName("Turret " + key);
        SubLevelContainer.getContainer(level).addForceLoadTicket(body, dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        turrets.add(t);
        return t;
    }

    /** Whether a Sable body is one of our turrets (so a lost hull is never taken for one). */
    static boolean isTurret(ServerSubLevel sub) {
        net.minecraft.nbt.CompoundTag tag = sub.getUserDataTag();
        return tag != null && tag.contains(TAG);
    }

    /** Turret {@code t}'s body now: by its id, else (Sable rebuilt it) by its tag. */
    @Nullable
    private static ServerSubLevel body(ServerSubLevelContainer container, Turret t) {
        if (container.getSubLevel(t.body) instanceof ServerSubLevel sub && !sub.isRemoved()) {
            return sub;
        }
        for (var each : container.getAllSubLevels()) {
            if (each instanceof ServerSubLevel sub && !sub.isRemoved() && sub.getUserDataTag() != null
                    && t.key.equals(sub.getUserDataTag().getString(TAG))) {
                t.body = sub.getUniqueId();
                t.joint = null;
                return sub;
            }
        }
        return null;
    }

    /** Each overworld tick, after the helms. */
    static void tick(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        if (level.getGameTime() % SWEEP == 0) {
            sweep(container);
        }
        turrets.removeIf(t -> !turn(level, container, t));
        if (level.getGameTime() % REPORT == 0 && seen > 0) {
            // Diagnostic (2026-11-27: the user saw turrets fire but never turn): what each turret's turn came from.
            RafasConquest.LOGGER.info("[turrets] {} ticked: {} no lead gun or gunner, {} manned with no shot, {} on a shot ({} off by >5°, worst {}°); "
                            + "turn asked up to {}°/s, really turning up to {}°/s", seen, unmanned, noShot, onShot, off, Math.round(worst),
                    Math.round(Math.toDegrees(asked)), Math.round(Math.toDegrees(really)));
            RafasConquest.LOGGER.info("[turrets] worst marker off its seat: {} blocks ({}; the joint's own points {} apart)",
                    String.format("%.2f", worstGap), worstKey, String.format("%.2f", worstJointGap));
            seen = unmanned = noShot = onShot = off = 0;
            worst = asked = really = worstGap = worstJointGap = 0;
        }
    }

    /** Ticks between turret reports, and the tallies since the last one. shortcut: take out once turrets turn in game. */
    private static final int REPORT = 100;
    private static int seen, unmanned, noShot, onShot, off;
    private static double worst, asked, really, worstGap, worstJointGap;
    private static String worstKey = "";

    /** Ticks between looks for turret bodies none of ours: Sable loads them back with their ships after a restart. */
    private static final int SWEEP = 200;

    /** Takes away every turret body that is no turret of ours (its ship's own body went with the game that made it). */
    private static void sweep(ServerSubLevelContainer container) {
        java.util.Set<String> ours = new java.util.HashSet<>();
        turrets.forEach(t -> ours.add(t.key));
        List<ServerSubLevel> strays = new ArrayList<>();
        for (var each : container.getAllSubLevels()) {
            if (each instanceof ServerSubLevel sub && !sub.isRemoved() && isTurret(sub) && !ours.contains(sub.getUserDataTag().getString(TAG))) {
                strays.add(sub);
            }
        }
        strays.forEach(s -> container.removeSubLevel(s, SubLevelRemovalReason.REMOVED));
    }

    /** One tick of turret {@code t}; false once it or its ship is gone (its body taken away with its ship). */
    private static boolean turn(ServerLevel level, ServerSubLevelContainer container, Turret t) {
        // Its ship: a flown airship's body (which Sable may rebuild under a new id), else a battle's ship by its own.
        AirshipLink.Craft craft = AirshipLink.crafts.get(t.hull);
        ServerSubLevel self = body(container, t);
        ServerSubLevel hull = container.getSubLevel(craft != null ? craft.body : t.hull) instanceof ServerSubLevel h && !h.isRemoved() ? h : null;
        if (craft == null && hull == null) {
            if (self != null) {
                container.removeSubLevel(self, SubLevelRemovalReason.REMOVED); // its ship is gone: so is it
            }
            return false;
        }
        if (self == null || hull == null) {
            return true; // not loaded, or being rebuilt: for now
        }
        Vector3d onSelf = min(self).add(t.onSelf);
        if (t.joint != null && t.joint.isValid() && !hull.getUniqueId().equals(t.jointHull)) {
            t.joint.remove(); // its ship was rebuilt under a new body: held to that one from now
            t.joint = null;
        }
        if (t.joint == null || !t.joint.isValid()) {
            Vector3d onHull;
            if (t.jointHull == null) {
                // Its first hold: set back where it was built on its ship. Jointless for a tick it touched its hull, which
                // shoved it blocks aside, and a joint made there held it off its seat for good (the user, 2026-11-29).
                // Since built, its guns made CBC cannons took their blocks out of its plot: a hand-built turret's barrels
                // past its floor moved its least corner (by 4 for a north-facing one), so offsets kept from that corner
                // seated it off by as much. Its points kept where they were in each plot.
                t.onSelf.add(t.minSelf0).sub(min(self));
                t.onHull.add(t.minHull0).sub(min(hull));
                t.minSelf0 = min(self);
                t.minHull0 = min(hull);
                onSelf = min(self).add(t.onSelf);
                onHull = min(hull).add(t.onHull);
                Vector3d was = anchorOn(hull, self, onSelf);
                RigidBodyHandle seat = RigidBodyHandle.of(self);
                if (seat != null && seat.isValid()) {
                    seat(hull, self, seat, t, hull.logicalPose().position(), hull.logicalPose().orientation());
                }
                RafasConquest.LOGGER.info("[turrets] {} seated: had drifted {} blocks", t.key,
                        was == null ? "off its ship" : String.format("%.2f", was.distance(onHull)));
            } else {
                onHull = anchorOn(hull, self, onSelf);
                if (onHull == null) {
                    return false; // came off its ship: wreckage, taken away by the sweep
                }
                t.onHull.set(onHull).sub(min(hull));
                // Diagnostic (2026-11-29, turrets off their seats): a joint made again, where, and why.
                RafasConquest.LOGGER.info("[turrets] {} joint made again ({}): {} blocks from its first seat on its ship; plot corners moved by turret {}, hull {}",
                        t.key, t.jointHull.equals(hull.getUniqueId()) ? "joint lost, or its turret body rebuilt" : "its ship rebuilt",
                        t.seatHull == null ? "?" : String.format("%.2f", t.seatHull.distance(onHull)),
                        min(self).sub(t.minSelf0), min(hull).sub(t.minHull0));
            }
            t.joint = container.physicsSystem().getPipeline().addConstraint(self, hull,
                    new RotaryConstraintConfiguration(onSelf, onHull, UP, t.base == null ? UP : t.base.transform(new Vector3d(UP))));
            t.joint.setContactsEnabled(false);
            t.jointHull = hull.getUniqueId();
            t.seatSelf = new Vector3d(onSelf);
            t.seatHull = new Vector3d(onHull);
        }
        // Diagnostic: how far its marker stands from its seat on its ship (the joint's two points, in the world), and
        // whether either body's plot corner has moved since it was built (offsets are kept from those corners).
        Vector3d markerAt = self.logicalPose().transformPosition(onSelf, new Vector3d());
        double gap = markerAt.distance(hull.logicalPose().transformPosition(t.seatHull, new Vector3d()));
        double jointGap = self.logicalPose().transformPosition(t.seatSelf, new Vector3d())
                .distance(hull.logicalPose().transformPosition(t.seatHull, new Vector3d()));
        if (gap > worstGap) {
            worstGap = gap;
            worstJointGap = jointGap;
            worstKey = t.key;
        }
        if (!t.cornersTold && (!min(self).equals(t.minSelf0) || !min(hull).equals(t.minHull0))) {
            t.cornersTold = true;
            RafasConquest.LOGGER.info("[turrets] {} plot corner moved: turret by {}, hull by {}", t.key, min(self).sub(t.minSelf0), min(hull).sub(t.minHull0));
        }
        RigidBodyHandle body = RigidBodyHandle.of(self), ship = RigidBodyHandle.of(hull);
        if (body == null || !body.isValid() || ship == null || !ship.isValid()) {
            return true;
        }
        double shipYaw = yaw(hull.logicalPose().orientation());
        // A Dorsal or Sponson turret's turns are read and set in its rest frame on its hull, about its own up.
        Quaterniond restFrame = t.base == null ? null : t.rest(hull.logicalPose().orientation());
        double rel = restFrame == null ? wrap(yaw(self.logicalPose().orientation()) - shipYaw)
                : yaw(new Quaterniond(restFrame).conjugate().mul(self.logicalPose().orientation()));
        double want = rel; // unmanned, it stands as it is
        // A captain's turret turns to their aim crewed or not, all the way round on a ship whose guns bear all round.
        boolean captain = AirshipLink.captained(t.hull);
        double arc = captain && craft != null && craft.card.arc >= 360 ? Math.PI : ARC;
        double left = t.lead == null ? Double.NaN : BigGuns.turnLeft(t.lead, self.logicalPose().orientation());
        if (!Double.isNaN(left)) {
            want = clamp(wrap(rel + left), arc); // onto its lead gun's own solved shot, which only lays its elevation
        } else if (captain || t.lead != null && BigGuns.manned(t.lead)) {
            Vec3 mark = BigGuns.airMark(t.lead); // its gun on a fighter or missile: the turret swings to it
            if (mark == null) {
                mark = BigGuns.mark(level, t.hull);
            }
            if (mark == null) {
                mark = BattleShips.foeOf(t.hull); // a battle's airship: the nearest enemy one
            }
            if (mark == null) {
                want = 0; // nothing to fire on: back to rest
            } else {
                Vector3d at = self.logicalPose().transformPosition(onSelf, new Vector3d());
                if (restFrame == null) {
                    want = clamp(wrap(Math.atan2(mark.x - at.x, mark.z - at.z) - t.restYaw - shipYaw), arc);
                } else {
                    Vector3d to = new Quaterniond(restFrame).conjugate().transform(new Vector3d(mark.x - at.x, mark.y - at.y, mark.z - at.z));
                    want = clamp(wrap(Math.atan2(to.x, to.z) - t.restYaw), arc);
                }
            }
        }
        boolean auto = BigGuns.auto(t.lead);
        Vector3d axis = restFrame == null ? new Vector3d(UP) : restFrame.transform(new Vector3d(UP));
        // Fed forward on its aim's own swing, less its ship's turn it is spun with, so it keeps pace and doesn't trail by
        // turn/gain (7° at a ship's 14°/s); not when held at the edge of its arc.
        double ahead = Double.isNaN(left) || want != wrap(rel + left) ? 0
                : BigGuns.boreSpin(t.lead, axis) - ship.getAngularVelocity(new Vector3d()).dot(axis);
        double rate = clamp(wrap(want - rel) * (auto ? AUTO_GAIN : GAIN) + ahead, auto ? t.turn * AUTO_TURN : t.turn);
        if (captain && level.getGameTime() % 100 == 0) { // diagnostic: each of a captain's turrets, every 5 s
            RafasConquest.LOGGER.info("[turret aim] {}: {}, turn left {}, wants {}° from rest at {}°, asked {}°/s (ahead {}); lead gun {}",
                    t.key, t.base == null ? "deck" : "turned", Double.isNaN(left) ? "none" : String.format("%.0f°", Math.toDegrees(left)),
                    String.format("%.0f", Math.toDegrees(want)), String.format("%.0f", Math.toDegrees(rel)),
                    String.format("%.0f", Math.toDegrees(rate)), String.format("%.0f", Math.toDegrees(ahead)), BigGuns.aimReport(t.lead, axis));
        }
        seen++;
        if (!Double.isNaN(left)) {
            onShot++;
            double deg = Math.abs(Math.toDegrees(left));
            off += deg > 5 ? 1 : 0;
            worst = Math.max(worst, deg);
        } else if (t.lead != null && BigGuns.manned(t.lead)) {
            noShot++;
        } else {
            unmanned++;
        }
        asked = Math.max(asked, Math.abs(rate));
        double relSpin = body.getAngularVelocity(new Vector3d()).sub(ship.getAngularVelocity(new Vector3d())).dot(axis);
        really = Math.max(really, Math.abs(relSpin));
        // Spun as its ship spins, and about its own up by its own turn; the joint holds it on its ship. Only while it
        // isn't already turning as asked, so a turret on its mark sleeps.
        if (Math.abs(rate - relSpin) > SPIN_EPSILON) {
            Vector3d spin = ship.getAngularVelocity(new Vector3d()).add(axis.mul(rate));
            body.addLinearAndAngularVelocity(new Vector3d(), spin.sub(body.getAngularVelocity(new Vector3d())));
            container.physicsSystem().getPipeline().wakeUp(self);
        }
        return true;
    }

    /**
     * Before the ship {@code hull} is teleported to ({@code position}, {@code orientation}): each of its turrets moved
     * with it, where it stands on it, turned to rest (else the joint would drag it across the gap, or tear).
     */
    static void follow(ServerLevel level, ServerSubLevel hull, Vector3dc position, Quaterniondc orientation) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        for (Turret t : turrets) {
            if (!t.hull.equals(hull.getUniqueId())) {
                continue;
            }
            ServerSubLevel self = body(container, t);
            RigidBodyHandle body = self == null ? null : RigidBodyHandle.of(self);
            if (body == null || !body.isValid()) {
                continue;
            }
            seat(hull, self, body, t, position, orientation);
        }
    }

    /** Turret {@code t}, just added to {@code hull} wherever that is now, put where it stands on it at rest. */
    static void seat(ServerLevel level, ServerSubLevel hull, Turret t) {
        ServerSubLevel self = body(SubLevelContainer.getContainer(level), t);
        RigidBodyHandle body = self == null ? null : RigidBodyHandle.of(self);
        if (body != null && body.isValid()) {
            seat(hull, self, body, t, hull.logicalPose().position(), hull.logicalPose().orientation());
        }
    }

    /** Turret {@code t} put where it stands on {@code hull} at rest, the hull being at ({@code position}, {@code orientation}). */
    private static void seat(ServerSubLevel hull, ServerSubLevel self, RigidBodyHandle body, Turret t, Vector3dc position, Quaterniondc orientation) {
        // Its joint's point in each body's own frame, carried to where the hull is.
        Vector3d onHull = local(hull.logicalPose(), min(hull).add(t.onHull));
        Vector3d onSelf = local(self.logicalPose(), min(self).add(t.onSelf));
        Vector3d joint = orientation.transform(onHull, new Vector3d()).add(position);
        Quaterniond rest = t.rest(orientation); // a Dorsal or Sponson turret turned onto its mount
        body.teleport(joint.sub(rest.transform(onSelf, new Vector3d())), rest);
    }

    /** How far (blocks) past its ship's blocks a turret's or missile's joint point may lie and still be held on. */
    private static final int OFF = 4;

    /**
     * Where a part's joint point ({@code selfPlot}, in its own plot) lies now in {@code hull}'s plot; null when more than
     * {@link #OFF} past the hull's blocks (it came off). A joint made where the part already is pulls nothing; one made
     * from a stored offset after Sable rebuilt the hull, or shot away its least corner, yanked both together and flung them.
     */
    @Nullable
    static Vector3d anchorOn(ServerSubLevel hull, ServerSubLevel self, Vector3d selfPlot) {
        Vector3d world = self.logicalPose().transformPosition(selfPlot, new Vector3d());
        Vector3d p = hull.logicalPose().transformPositionInverse(world, new Vector3d());
        BoundingBox3ic b = hull.getPlot().getBoundingBox();
        boolean on = p.x >= b.minX() - OFF && p.x <= b.maxX() + 1 + OFF
                && p.y >= b.minY() - OFF && p.y <= b.maxY() + 1 + OFF
                && p.z >= b.minZ() - OFF && p.z <= b.maxZ() + 1 + OFF;
        return on ? p : null;
    }

    /** Plot point {@code plot} as an offset from the body's pose position, in the body's own (unturned) frame. */
    private static Vector3d local(Pose3dc pose, Vector3d plot) {
        Vector3d off = pose.transformPosition(plot, new Vector3d()).sub(pose.position());
        return new Quaterniond(pose.orientation()).conjugate().transform(off);
    }

    /** The heading of a body built bow to +z, about the upright (0 along +z, toward +x as it grows). */
    static double yaw(Quaterniondc q) {
        Vector3d bow = q.transform(new Vector3d(0, 0, 1));
        return Math.atan2(bow.x, bow.z);
    }

    /**
     * Whether the gun on {@code mount} stands in a Dorsal or Sponson turret (turned onto its hull); null when no turret's
     * plot holds it (yet). Found by plot: a battle's turret guns are kept under their hull's id, not the turret's.
     */
    @Nullable
    static Boolean turnedAt(ServerLevel level, BlockPos mount) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        for (Turret t : turrets) {
            ServerSubLevel self = body(container, t);
            BoundingBox3ic b = self == null ? null : self.getPlot().getBoundingBox();
            if (b != null && mount.getX() >= b.minX() && mount.getX() <= b.maxX() && mount.getY() >= b.minY()
                    && mount.getY() <= b.maxY() && mount.getZ() >= b.minZ() && mount.getZ() <= b.maxZ()) {
                return t.base != null;
            }
        }
        return null;
    }

    static double wrap(double a) {
        return Math.atan2(Math.sin(a), Math.cos(a));
    }

    static double clamp(double v, double most) {
        return Math.max(-most, Math.min(most, v));
    }
}
