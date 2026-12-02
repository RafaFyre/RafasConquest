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

    /** Body {@code id}'s velocity, blocks a second; null when it is gone. */
    static Vec3 velocity(ServerLevel level, java.util.UUID id) {
        if (!(SubLevelContainer.getContainer(level).getSubLevel(id) instanceof ServerSubLevel sub) || sub.isRemoved()) {
            return null;
        }
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid()) {
            return null;
        }
        Vector3d v = body.getLinearVelocity(new Vector3d());
        return new Vec3(v.x, v.y, v.z);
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
            if (tag != null && (tag.contains(MissileRacks.TAG) || tag.contains(SkyMissiles.TAG))) {
                continue; // a racked or flying missile or fighter beside it: flown as the hull, it was flung and dragged the rest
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
        if (c.passive && CarrierWings.isDeck(c.id)) {
            // A battle's carrier: kept while the battle tells of it, with or without a real ship (never looked for
            // nearby, which would take a fighter or missile for it).
            if (SubLevelContainer.getContainer(level).getSubLevel(c.body) instanceof ServerSubLevel real && !real.isRemoved()) {
                var seen = real.logicalPose().position();
                c.last = new Vec3(seen.x(), seen.y(), seen.z());
                pilot(level, c, real);
            }
            return CarrierWings.fed(c.id, level.getGameTime());
        }
        ServerSubLevel sub = body(level, c);
        if (sub == null) {
            return false;
        }
        var seen = sub.logicalPose().position();
        c.last = new Vec3(seen.x(), seen.y(), seen.z());
        if (pilot(level, c, sub) || c.passive) {
            return true; // its player flies it, or the battle steers it
        }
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
        // A missile boat or a carrier holds well back of the gun line (the user's, 2026-11-26): off its foe, on its own side.
        boolean support = c.card.missiles >= LevititeMissiles.SUPPORT_MISSILES || c.card.kind == AirCard.Kind.CARRIER;
        Vec3 held = support && c.goal == null ? LevititeMissiles.supportFoe(c) : null;
        if (held != null) {
            double off = c.card.kind == AirCard.Kind.CARRIER ? CARRIER_STANDOFF : LevititeMissiles.STANDOFF;
            double dx = at.x - held.x, dz = at.z - held.z, d = Math.max(1, Math.hypot(dx, dz));
            double gx = held.x + dx / d * off - at.x, gz = held.z + dz / d * off - at.z, g = Math.hypot(gx, gz);
            double pace = Math.min(c.card.speed, g * AirHelm.CATCH_UP);
            want[0] = g < 1e-6 ? 0 : gx / g * pace;
            want[2] = g < 1e-6 ? 0 : gz / g * pace;
        }
        // A levitite gunship fights from its foe's weaker side: above a thin-topped foe, under a thin-bellied one.
        if (foe != null && c.goal == null && c.card.duelGap > 0) {
            AirshipLink.Craft enemy = AirshipLink.crafts.get(c.target);
            double height = AirHelm.duelHeight(c.card, enemy == null ? null : enemy.card, foe.y);
            height = Math.min(c.card.ceiling, Math.max(height, ground(level, at.x, at.z) + c.card.clearance));
            want[1] = Math.clamp((height - at.y) * AirHelm.CATCH_UP, -c.card.climb, c.card.climb);
        }
        // A volley dancer, its guns reloading after a full volley, jinks across its foe's line and bobs, HighFleet-style.
        if (foe != null && c.goal == null && c.card.levitite()
                && rafasconquest.battle.Temperament.of(c.card, c.id) == rafasconquest.battle.Temperament.VOLLEY_DANCER && BigGuns.reloading(c.id)) {
            double[] dodge = jink(c.id, c.card.speed, c.card.climb, at.x, at.z, foe.x, foe.z, level.getGameTime());
            want[0] += dodge[0];
            want[1] += dodge[1];
            want[2] += dodge[2];
        }
        // Its momentum: a levitite hull changes its velocity only so fast.
        // From the velocity it was last flown at, not the one measured: gravity (which the low accel of a heavy levitite
        // hull, a carrier's 5, can't make good in a tick) never builds up, so it holds its height (the user's, 2026-11-26).
        double[] had = flown(c, velocity);
        double[] took = AirHelm.steer(c.card, had, want, 1 / 20.0);
        c.flown = took;
        want[0] = took[0];
        want[1] = took[1];
        want[2] = took[2];
        // Its heading: along its course when under way; else bow on to the ship it fires on (a bow gun's); else as it
        // lies; a levitite hull leans to its thrust, others kept level.
        double yaw;
        if (Math.hypot(want[0], want[2]) > UNDER_WAY) {
            yaw = Math.atan2(want[0], want[2]);
        } else if (foe != null) {
            yaw = Math.atan2(foe.x - at.x, foe.z - at.z);
        } else {
            Vector3d bow = new Quaterniond(pose.orientation()).transform(new Vector3d(Math.sin(c.bowYaw), 0, Math.cos(c.bowYaw)));
            yaw = Math.atan2(bow.x, bow.z);
        }
        apply(body, pose, c, had, want, yaw, velocity);
        return true;
    }

    /** How far (blocks) a carrier holds off its foe: behind the missile boats. */
    static final double CARRIER_STANDOFF = 500;

    /** Ticks a dodge holds one way before it breaks the other. */
    private static final int JINK_EVERY = 30;

    /**
     * A dodge, blocks a second: across the line to the foe at most of its speed, the side changed every {@link
     * #JINK_EVERY} ticks (staggered by ship), and up or down at its climb, out of step with the side-step.
     */
    static double[] jink(java.util.UUID id, double speed, double climb, double x, double z, double fx, double fz, long time) {
        double dx = fx - x, dz = fz - z, d = Math.max(1e-6, Math.hypot(dx, dz));
        long phase = (time + (id.hashCode() & 0xFF)) / JINK_EVERY;
        double side = (phase & 1) == 0 ? 1 : -1, up = (phase / 2 & 1) == 0 ? 1 : -1;
        double across = speed * 0.7 * side;
        return new double[]{-dz / d * across, up * climb * 0.8, dx / d * across};
    }

    /** The velocity craft {@code c} was last flown at (its momentum), else the body's own as it is now. */
    private static double[] flown(AirshipLink.Craft c, Vector3d velocity) {
        return c.flown != null ? c.flown.clone() : new double[]{velocity.x, velocity.y, velocity.z};
    }

    /**
     * Sets the body's velocity to {@code want} (from {@code had}) and turns its bow toward {@code yaw} at its card's
     * pace: a levitite hull leaning to the change ({@link AirHelm#lean}), others kept level.
     */
    private static void apply(RigidBodyHandle body, Pose3dc pose, AirshipLink.Craft c, double[] had, double[] want, double yaw, Vector3d velocity) {
        Vector3d spin = body.getAngularVelocity(new Vector3d());
        if (c.card.levitite()) {
            c.lean = AirHelm.lean(c.lean, had, want, 1 / 20.0);
        }
        Vector3d turn = SableShips.spinToward(pose, yaw - c.bowYaw, spin, c.lean).add(spin);
        double most = Math.toRadians(c.card.turn);
        if (turn.length() > most) {
            turn.normalize(most);
        }
        body.addLinearAndAngularVelocity(new Vector3d(want[0], want[1], want[2]).sub(velocity), turn.sub(spin));
    }

    /**
     * A player at its helm flies it, and no AI does, its own or a battle's (the user's, 2026-11-28: BattleShips leaves a
     * piloted ship alone too). False when no one is at its helm, or its pilot has just left it.
     */
    private static boolean pilot(ServerLevel level, AirshipLink.Craft c, ServerSubLevel sub) {
        if (c.pilot == null) {
            return false;
        }
        Pose3dc pose = sub.logicalPose();
        Vector3d at = new Vector3d(pose.position());
        net.minecraft.world.entity.player.Player p = level.getPlayerByUUID(c.pilot);
        if (p == null || p.isRemoved() || p.distanceToSqr(at.x, at.y, at.z) > PILOT_REACH * PILOT_REACH) {
            c.pilot = null; // left the helm (or the ship)
            c.keys = 0;
            c.aim = null;
            return false;
        }
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid()) {
            return true;
        }
        piloted(level, c, body, pose, at, body.getLinearVelocity(new Vector3d()));
        if (c.aim != null) {
            captainGuns(level, c, sub);
        }
        return true;
    }

    /** How far (blocks) a pilot may stray from the ship's middle before letting go of its helm. */
    private static final double PILOT_REACH = 40;
    /** With its engines cut out, a levitite hull floats and slows: this share of its speed lost a second. */
    private static final double DRIFT_LOSS = 0.25;

    /**
     * One tick of a player flying airship {@code c} from its helm ({@link LevititeHelm}): their keys give the velocity
     * and turn it wants, its momentum carries it there; the afterburner heats the engines, and overheated they cut out
     * and it only drifts. Never below half its clearance over the ground, nor above its ceiling.
     */
    private static void piloted(ServerLevel level, AirshipLink.Craft c, RigidBodyHandle body, Pose3dc pose, Vector3d at, Vector3d velocity) {
        Vector3d bow = new Quaterniond(pose.orientation()).transform(new Vector3d(Math.sin(c.bowYaw), 0, Math.cos(c.bowYaw)));
        double yawNow = Math.atan2(bow.x, bow.z);
        c.engine.tick(1 / 20.0, c.engine.burning(c.keys));
        double[] h = rafasconquest.battle.LevititeHelm.want(c.card, yawNow, c.keys, c.engine);
        if (h[1] < 0 && at.y < ground(level, at.x, at.z) + c.card.clearance * 0.5 || h[1] > 0 && at.y > c.card.ceiling) {
            h[1] = 0;
        }
        double[] have = flown(c, velocity);
        double[] want;
        if (c.engine.running()) {
            want = AirHelm.steer(rafasconquest.battle.LevititeHelm.accel(c.card, c.keys, c.engine), have, new double[]{h[0], h[1], h[2]}, 1 / 20.0);
        } else {
            double keep = 1 - DRIFT_LOSS / 20.0;
            want = new double[]{have[0] * keep, have[1] * keep, have[2] * keep};
        }
        c.flown = want;
        apply(body, pose, c, have, want, yawNow + h[3] * 0.25, velocity);
    }

    /**
     * A player at a ship's Helm (in its plot, facing its bow): takes the helm, or lets it go if it is theirs. A body not
     * yet flown is taken as a levitite corvette, its bow the way the Helm faces. A message for the player, or null when
     * the Helm isn't on a Sable body.
     */
    static String helm(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state, java.util.UUID player,
                       rafasconquest.character.Rank rank) {
        if (!(Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel sub) || sub.isRemoved()) {
            return null;
        }
        AirshipLink.Craft c = null;
        for (AirshipLink.Craft each : AirshipLink.crafts.values()) {
            if (each.body.equals(sub.getUniqueId())) {
                c = each;
            }
        }
        if (c == null) {
            net.minecraft.core.Direction front = rafasconquest.content.HelmBlock.front(state);
            c = new AirshipLink.Craft(sub.getUniqueId(), AirCard.LEVITITE_LIGHTNING, Math.atan2(front.getStepX(), front.getStepZ()));
            AirshipLink.crafts.put(sub.getUniqueId(), c);
            SubLevelContainer.getContainer(level).addForceLoadTicket(sub, SubLevelLoadingTicketType.COMMAND_FORCED, net.minecraft.util.Unit.INSTANCE);
        }
        if (!player.equals(c.pilot) && !rafasconquest.battle.AirRanks.mayCaptain(rank, c.card)) {
            return "A " + rank.title() + " serves as " + rafasconquest.battle.AirRanks.role(rank) + ": the " + c.card.name
                    + " needs a " + rafasconquest.battle.AirRanks.captains(c.card).title() + " or above at its helm";
        }
        c.aim = null; // Levitite Captain Mode sends it afresh
        if (player.equals(c.pilot)) {
            c.pilot = null;
            c.keys = 0;
            return "You let go of the helm of the " + c.card.name;
        }
        c.pilot = player;
        c.goal = null;
        return rafasconquest.content.ConquestContent.LEVITITE_HELM.get() == state.getBlock()
                ? "Levitite Captain Mode: W/S ahead and astern, A/D slide, Q/E turn, Space/Ctrl climb and sink, Shift afterburner; "
                + "the guns follow your cursor, hold left-click for the main cannons, right-click for the autocannons; B suppression, G missile, C anti-air, F flares; Esc leaves the helm"
                : "You take the helm of the " + c.card.name + ": W/S ahead and astern, A/D turn, Space/Shift climb and sink, Ctrl afterburner, B fire suppression, G missile, C anti-air, F flares";
    }

    /** How often (ticks) a captain re-reads their ship's own cannon mounts. */
    private static final int MOUNTS_EVERY = 40;
    /** How far (degrees) a captain's own mount is laid a tick: as fast as a crewed gun's. */
    private static final float CAPTAIN_SLEW = 3;

    /**
     * Levitite Captain Mode, the ship's cannon mounts no crew of ours works (a ship its captain built): each laid on
     * their cursor, as Create: Radars lays a mount on its target (the shot solved for the ship it stands on); with no
     * crew each loads itself, in its calibre's reload time; it fires once laid and loaded while its button is held
     * (left-click a main cannon, right-click an autocannon). Crewed guns lay and fire themselves ({@link BigGuns}).
     */
    private static void captainGuns(ServerLevel level, AirshipLink.Craft c, ServerSubLevel sub) {
        long now = level.getGameTime();
        if (now - c.mountsRead >= MOUNTS_EVERY) {
            var box = sub.getPlot().getBoundingBox();
            java.util.List<BlockPos> mounts = new java.util.ArrayList<>(CannonLink.mountsIn(level,
                    new BlockPos(box.minX(), box.minY(), box.minZ()), new BlockPos(box.maxX(), box.maxY(), box.maxZ())));
            mounts.removeIf(BigGuns.guns::containsKey);
            c.mounts = mounts;
            c.autoLeft.keySet().retainAll(mounts); // a mount shot away takes its magazine with it
            c.mountsRead = now;
        }
        for (BlockPos m : c.mounts) {
            CannonLink.Gun gun = CannonLink.gun(level, m);
            if (gun != null && gun.speed() <= 0 && now >= c.loadAt.getOrDefault(m, 0L)) { // empty: it loads itself
                CannonLink.reload(level, m, CannonLink.calibre(level, m).shell);
                c.loadAt.put(m, now + CannonLink.calibre(level, m).reload);
                c.autoLeft.computeIfPresent(m, (k, left) -> left <= 0 ? BigGuns.MAGAZINE : left); // its fresh magazine in
                gun = CannonLink.gun(level, m);
            }
            float[] want = gun == null ? null : CannonLink.aimAt(level, m, c.aim, c.aimMotion, false); // leading a locked ship
            if (want == null && gun != null) {
                want = CannonLink.farthestAt(level, m, c.aim); // past its shot's reach: laid to throw as near as it can
            }
            if (want == null) {
                continue; // gone
            }
            if (gun.auto()) {
                c.autoLeft.putIfAbsent(m, BigGuns.MAGAZINE);
            }
            float pitch = (float) net.minecraft.util.Mth.clamp(want[1], c.card.minElevation, c.card.maxElevation);
            float yaw = gun.yaw() + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(want[0] - gun.yaw()), -CAPTAIN_SLEW, CAPTAIN_SLEW);
            float lay = gun.pitch() + net.minecraft.util.Mth.clamp(pitch - gun.pitch(), -CAPTAIN_SLEW, CAPTAIN_SLEW);
            if (Math.abs(yaw - gun.yaw()) > 0.01f || Math.abs(lay - gun.pitch()) > 0.01f) { // each lay is sent to every player near
                CannonLink.lay(level, m, yaw, lay);
            }
            boolean held = gun.auto() ? c.fireAuto : c.fireMain;
            // Fired while its button is held, laid or not (the user's, 2026-11-28); an autocannon's 48th round empties its magazine.
            if (held && gun.speed() > 0 && CannonLink.fire(level, m)) {
                int left = gun.auto() ? c.autoLeft.merge(m, -1, Integer::sum) : 1;
                c.loadAt.put(m, now + (left > 0 ? CannonLink.calibre(level, m).reload : BigGuns.AUTO_REFILL));
            }
        }
    }

    /** The ground's height at (x, z); far below the world where that chunk isn't loaded, so it never holds a ship up. */
    static double ground(ServerLevel level, double x, double z) {
        BlockPos at = BlockPos.containing(x, 0, z);
        return level.hasChunkAt(at) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) : Double.NEGATIVE_INFINITY;
    }
}
