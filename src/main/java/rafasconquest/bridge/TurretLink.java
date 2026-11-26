package rafasconquest.bridge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import rafasconquest.RafasConquest;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Turrets: a Sable body (on whatever bearing holds it to its hull) with a Big Cannons mount inside. The body is turned
 * round its own up by its spin ({@link Turrets} does that); the mount keeps its yaw in the housing and only lays its
 * elevation. Each turret aims at a point or follows a player, its shot solved by {@link rafasconquest.battle.Ballistics}
 * once a second. Needs both Big Cannons and Sable; touches neither's API itself.
 */
public final class TurretLink {
    /** One turret: its mount (a plot position), the mount's yaw that looks out of the housing, and what it aims at. */
    static final class Turret {
        final BlockPos mount;
        final float restYaw;
        Vec3 target;
        UUID follow;
        boolean fire;
        boolean lob;
        Vec3 lastSeen;
        long lastSeenAt;
        Vec3 targetVelocity = Vec3.ZERO;
        org.joml.Vector3d bore;
        float laidPitch = Float.NaN;
        long firedAt = Long.MIN_VALUE;

        Turret(BlockPos mount, float restYaw) {
            this.mount = mount;
            this.restYaw = restYaw;
        }
    }

    static final Map<BlockPos, Turret> turrets = new HashMap<>();
    /** Every turret's fastest turn (radians a second) and its gun's elevation limits (degrees): the air card's once set. */
    // shortcut: one set of limits for all turrets, fine while one airship is flown; per craft once fleets carry many.
    static double maxTurn = Math.toRadians(30), minElevation = -10, maxElevation = 60;

    private TurretLink() {
    }

    /** Whether turrets can work: Big Cannons and Sable are installed. */
    public static boolean available() {
        return CannonLink.available() && SableLink.available();
    }

    /** Makes the mount at {@code pos} a turret, its gun's present yaw the way out of the housing; what was found. */
    public static String add(ServerLevel level, BlockPos pos) {
        CannonLink.Gun gun = CannonLink.gun(level, pos);
        if (gun == null) {
            return "No assembled cannon mount at " + pos.toShortString();
        }
        try {
            String body = Turrets.describe(level, pos);
            if (body == null) {
                return "That mount isn't on a Sable body: a turret must be its own moving structure";
            }
            turrets.put(pos.immutable(), new Turret(pos.immutable(), gun.yaw()));
            return "Turret added (" + body + "), gun out at yaw " + gun.yaw();
        } catch (LinkageError e) {
            return "Sable's API doesn't match";
        }
    }

    /** Aims every turret at a fixed point, or (with {@code follow}) at a player; lob for the high shot. How many. */
    public static int aim(Vec3 target, UUID follow, boolean lob) {
        for (Turret t : turrets.values()) {
            t.target = target;
            t.follow = follow;
            t.lob = lob;
            t.lastSeen = null;
            t.bore = null;
        }
        return turrets.size();
    }

    /** Lets every turret fire once on target (every 2 s, as loaded), or holds their fire. How many. */
    public static int fire(boolean fire) {
        turrets.values().forEach(t -> t.fire = fire);
        return turrets.size();
    }

    /** Sets every turret's fastest turn (degrees a second) and elevation limits (degrees). */
    public static void limits(double turnDegrees, double lowest, double highest) {
        maxTurn = Math.toRadians(turnDegrees);
        minElevation = lowest;
        maxElevation = highest;
    }

    public static void clear() {
        turrets.clear();
    }

    /** Each overworld tick. */
    public static void tick(ServerLevel level) {
        if (turrets.isEmpty() || !available()) {
            return;
        }
        try {
            turrets.values().removeIf(t -> !Turrets.drive(level, t));
        } catch (LinkageError e) {
            turrets.clear();
            RafasConquest.LOGGER.warn("Sable's API doesn't match; turrets stopped", e);
        }
    }
}
