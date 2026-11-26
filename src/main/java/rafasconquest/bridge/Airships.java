package rafasconquest.bridge;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.battle.AirCard;
import rafasconquest.battle.AirHelm;

/** {@link AirshipLink}'s side that touches Sable; only called once Sable is known to be installed. */
final class Airships {
    /** Below this (blocks a second) it isn't under way, and keeps its heading rather than turning to its course. */
    private static final double UNDER_WAY = 0.5;

    private Airships() {
    }

    /** Takes over the body holding {@code pos}; what was taken, or null when it isn't on one. */
    static String take(ServerLevel level, BlockPos pos, Vec3 look, AirCard card) {
        if (!(Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel sub) || sub.isRemoved()) {
            return null;
        }
        // The look, flat, into the body's own frame: its bow.
        Vector3d bow = new Quaterniond(sub.logicalPose().orientation()).transformInverse(new Vector3d(look.x, 0, look.z));
        AirshipLink.crafts.put(sub.getUniqueId(), new AirshipLink.Craft(sub.getUniqueId(), card, Math.atan2(bow.x, bow.z)));
        // Else Sable unloads it once it touches a chunk not fully loaded (as with battle ships).
        SubLevelContainer.getContainer(level).addForceLoadTicket(sub, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        return "Flying Sable body " + sub.getUniqueId().toString().substring(0, 8) + " as " + card.name;
    }

    /** Where body {@code id} is now: the middle of its deck, {@code deckAbove} over its lowest blocks; null when it is gone. */
    static Vec3 where(ServerLevel level, java.util.UUID id, int deckAbove) {
        if (!(SubLevelContainer.getContainer(level).getSubLevel(id) instanceof ServerSubLevel sub) || sub.isRemoved()) {
            return null;
        }
        var box = sub.getPlot().getBoundingBox();
        Vector3d p = sub.logicalPose().transformPosition(new Vector3d((box.minX() + box.maxX() + 1) / 2.0,
                box.minY() + deckAbove, (box.minZ() + box.maxZ() + 1) / 2.0));
        return new Vec3(p.x, p.y, p.z);
    }

    /** Which way body {@code id}'s bow points across the ground (unit; built bow to +z); null when it is gone. */
    static Vec3 bow(ServerLevel level, java.util.UUID id) {
        if (!(SubLevelContainer.getContainer(level).getSubLevel(id) instanceof ServerSubLevel sub) || sub.isRemoved()) {
            return null;
        }
        Vector3d b = new Quaterniond(sub.logicalPose().orientation()).transform(new Vector3d(0, 0, 1));
        double flat = Math.max(1e-6, Math.hypot(b.x, b.z));
        return new Vec3(b.x / flat, 0, b.z / flat);
    }

    static void release(ServerLevel level, AirshipLink.Craft c) {
        if (SubLevelContainer.getContainer(level).getSubLevel(c.body) instanceof ServerSubLevel sub && !sub.isRemoved()) {
            SubLevelContainer.getContainer(level).removeForceLoadTicket(sub, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        }
    }

    /** A rebuilt body is looked for this near (blocks) where the old one was last seen, when it carries no tag of ours. */
    private static final double REFOUND = 8;

    /**
     * Airship {@code c}'s body now. Sable rebuilds a body under a new id when blocks taken from it (a cannon assembling)
     * split it: then it is found again, by the tag we gave it, else as the body nearest where it was last seen, and kept.
     * Null when it is truly gone.
     */
    static ServerSubLevel body(ServerLevel level, AirshipLink.Craft c) {
        var container = SubLevelContainer.getContainer(level);
        if (container.getSubLevel(c.body) instanceof ServerSubLevel sub && !sub.isRemoved()) {
            return sub;
        }
        ServerSubLevel found = null;
        double nearest = REFOUND;
        for (var each : container.getAllSubLevels()) {
            if (!(each instanceof ServerSubLevel sub) || sub.isRemoved() || AirshipLink.flown(sub.getUniqueId()) || AirTurrets.isTurret(sub)) {
                continue;
            }
            net.minecraft.nbt.CompoundTag tag = sub.getUserDataTag();
            if (c.tag != null && tag != null && c.key.equals(tag.getString(c.tag))) {
                found = sub;
                break;
            }
            if (c.last != null) {
                var p = sub.logicalPose().position();
                double d = Math.sqrt(c.last.distanceToSqr(p.x(), p.y(), p.z()));
                if (d < nearest) {
                    nearest = d;
                    found = sub;
                }
            }
        }
        if (found == null) {
            rafasconquest.RafasConquest.LOGGER.warn("[airship] #{} lost its Sable body {} and found none to take its place", c.number, c.body);
            return null;
        }
        rafasconquest.RafasConquest.LOGGER.info("[airship] #{}: Sable rebuilt its body as {}; flying that", c.number, found.getUniqueId());
        c.body = found.getUniqueId();
        container.addForceLoadTicket(found, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        return found;
    }

    /** One tick of airship {@code c}'s helm; false once its body is gone. */
    static boolean fly(ServerLevel level, AirshipLink.Craft c) {
        ServerSubLevel sub = body(level, c);
        if (sub == null) {
            return false;
        }
        var seen = sub.logicalPose().position();
        c.last = new Vec3(seen.x(), seen.y(), seen.z());
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid()) {
            return true;
        }
        Pose3dc pose = sub.logicalPose();
        Vector3d at = new Vector3d(pose.position());
        Vector3d velocity = body.getLinearVelocity(new Vector3d());
        double[] want = AirHelm.want(c.card, at.x, at.y, at.z, c.goal, ground(level, at.x, at.z),
                ground(level, at.x + velocity.x * AirHelm.LOOK_AHEAD, at.z + velocity.z * AirHelm.LOOK_AHEAD));
        // A broadside ship with a foe and no other course circles it, one side in, as a naval gunship lies off and fires.
        Vec3 foe = c.target == null ? null : AirshipLink.targetOf(level, c.id);
        if (foe != null && c.goal == null && !c.card.style.isEmpty()) { // a turreted ship too: its turrets bear on the beam
            if (c.side == 0) { // the side it was on when told to fire, kept
                Vector3d bow = new Quaterniond(pose.orientation()).transform(new Vector3d(Math.sin(c.bowYaw), 0, Math.cos(c.bowYaw)));
                c.side = AirHelm.sideOf(at.x, at.z, bow.x, bow.z, foe.x, foe.z);
            }
            double[] round = AirHelm.circle(c.card, at.x, at.z, foe.x, foe.z, c.side);
            want[0] = round[0];
            want[2] = round[1];
        }
        // A levitite gunship fights from its foe's weaker side: above a thin-topped foe, under a thin-bellied one.
        if (foe != null && c.goal == null && c.card.duelGap > 0) {
            AirshipLink.Craft enemy = AirshipLink.crafts.get(c.target);
            double height = AirHelm.duelHeight(c.card, enemy == null ? null : enemy.card, foe.y);
            height = Math.min(c.card.ceiling, Math.max(height, ground(level, at.x, at.z) + c.card.clearance));
            want[1] = Math.clamp((height - at.y) * AirHelm.CATCH_UP, -c.card.climb, c.card.climb);
        }
        // Its momentum: a levitite hull changes its velocity only so fast.
        double[] took = AirHelm.steer(c.card, new double[]{velocity.x, velocity.y, velocity.z}, want, 1 / 20.0);
        want[0] = took[0];
        want[1] = took[1];
        want[2] = took[2];
        // Its heading: along its course when under way; else bow on to the ship it fires on (a bow gun's); else as it
        // lies; kept level.
        double yaw;
        if (Math.hypot(want[0], want[2]) > UNDER_WAY) {
            yaw = Math.atan2(want[0], want[2]);
        } else if (foe != null) {
            yaw = Math.atan2(foe.x - at.x, foe.z - at.z);
        } else {
            Vector3d bow = new Quaterniond(pose.orientation()).transform(new Vector3d(Math.sin(c.bowYaw), 0, Math.cos(c.bowYaw)));
            yaw = Math.atan2(bow.x, bow.z);
        }
        Vector3d spin = body.getAngularVelocity(new Vector3d());
        Vector3d turn = SableShips.spinToward(pose, yaw - c.bowYaw, spin, new double[]{0, 0}).add(spin);
        double most = Math.toRadians(c.card.turn);
        if (turn.length() > most) {
            turn.normalize(most);
        }
        body.addLinearAndAngularVelocity(new Vector3d(want[0], want[1], want[2]).sub(velocity), turn.sub(spin));
        return true;
    }

    /** The ground's height at (x, z); far below the world where that chunk isn't loaded, so it never holds a ship up. */
    private static double ground(ServerLevel level, double x, double z) {
        BlockPos at = BlockPos.containing(x, 0, z);
        return level.hasChunkAt(at) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) : Double.NEGATIVE_INFINITY;
    }
}
