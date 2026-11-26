package rafasconquest.bridge;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.battle.Ballistics;

/** {@link TurretLink}'s side that touches Sable; only called once Sable and Big Cannons are known to be installed. */
final class Turrets {
    /** How hard a turret turns toward its bearing (per second of error); its fastest turn is {@link TurretLink#maxTurn}. */
    private static final double GAIN = 4;
    /** Fires only this close on its bearing, and no oftener than every 2 s. */
    private static final double ON_TARGET = Math.toRadians(1);
    private static final int RELOAD_TICKS = 40;

    private Turrets() {
    }

    /** The Sable body holding the mount at {@code pos}, said shortly; null when it isn't on one. */
    static String describe(ServerLevel level, BlockPos pos) {
        ServerSubLevel sub = body(level, pos);
        return sub == null ? null : "Sable body " + sub.getUniqueId().toString().substring(0, 8);
    }

    /** One tick of turret {@code t}: re-solves its shot each second, turns its body, lays its gun, fires; false once gone. */
    static boolean drive(ServerLevel level, TurretLink.Turret t) {
        ServerSubLevel sub = body(level, t.mount);
        if (sub == null || CannonLink.gun(level, t.mount) == null) {
            return false;
        }
        long now = level.getGameTime();
        if (t.bore == null || now % 20 == 0) {
            solve(level, t);
        }
        if (t.bore == null) {
            return true;
        }
        Quaterniond turn = new Quaterniond(sub.logicalPose().orientation());
        double error = Ballistics.turretError(turn, t.restYaw, t.bore);
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body != null && body.isValid()) {
            // Only the spin about its own up is set; the bearing and the hull have the rest.
            Vector3d up = turn.transform(new Vector3d(0, 1, 0));
            double want = Math.clamp(error * GAIN, -TurretLink.maxTurn, TurretLink.maxTurn);
            double has = body.getAngularVelocity(new Vector3d()).dot(up);
            body.addLinearAndAngularVelocity(new Vector3d(), up.mul(want - has));
        }
        float wanted = Ballistics.mountAngles(turn, t.bore)[1];
        float pitch = (float) Math.clamp(wanted, TurretLink.minElevation, TurretLink.maxElevation);
        if (!(Math.abs(pitch - t.laidPitch) < 0.1f)) { // NaN at first
            CannonLink.lay(level, t.mount, t.restYaw, pitch);
            t.laidPitch = pitch;
        }
        if (t.fire && pitch == wanted && Math.abs(error) < ON_TARGET && now - t.firedAt >= RELOAD_TICKS) {
            CannonLink.fire(level, t.mount);
            t.firedAt = now;
        }
        return true;
    }

    /** Where the turret's target is now and how it moves (a followed player's from a second ago), and the bore to hit it. */
    private static void solve(ServerLevel level, TurretLink.Turret t) {
        Vec3 target = t.target;
        if (t.follow != null) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(t.follow);
            if (player == null || player.level() != level) {
                t.bore = null;
                return;
            }
            target = player.position().add(0, 1, 0);
            long ticks = level.getGameTime() - t.lastSeenAt;
            t.targetVelocity = t.lastSeen == null || ticks <= 0 ? Vec3.ZERO : target.subtract(t.lastSeen).scale(1.0 / ticks);
            t.lastSeen = target;
            t.lastSeenAt = level.getGameTime();
        }
        t.bore = target == null ? null : CannonLink.boreFor(level, t.mount, target, t.targetVelocity, t.lob);
    }

    private static ServerSubLevel body(ServerLevel level, BlockPos pos) {
        return Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel sub && !sub.isRemoved() ? sub : null;
    }
}
