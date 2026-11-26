package rafasconquest.bridge;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.core.SeaLanes;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A sky battle's missiles made real near players (the user's, 2026-11-26): each one a missile boat (or any levitite
 * ship) flown real launches becomes a Light Missile, a Sable body of three netherite blocks, flown onto the battle's
 * numbers for it until they end it, then taken away with a blast's flash (on its mark) or a puff of smoke (shot down,
 * burnt out). The numbers still decide what it does: its blast here is flash and sound, not damage.
 */
final class SkyMissiles {
    /** Real missiles at most in the air at once (each a Sable body). */
    static final int MOST = 24;
    /** How near (blocks) its mark a missile's end counts as a hit. */
    private static final double HIT_NEAR = 15;
    static final String TAG = rafasconquest.RafasConquest.MOD_ID + ":sky_missile";

    /** Whether Sable body {@code id} is one of ours in flight now. */
    static boolean flying(UUID id) {
        return bodies.containsValue(id);
    }

    private static final Map<double[], UUID> bodies = new IdentityHashMap<>();
    private static final Map<double[], double[]> marks = new IdentityHashMap<>();
    /** Ticks each has flown real: it starts {@link #CLEAR} over its launcher's deck and eases down onto its numbers over {@link #EASE}. */
    private static final Map<double[], Integer> ages = new IdentityHashMap<>();
    private static final double CLEAR = 8;
    private static final int EASE = 20;
    private static int made;

    private SkyMissiles() {
    }

    /**
     * Each tick, every sky battle's missiles in flight ({x, y, z} at 2..4 of each, as Sky keeps them), with whether its
     * launcher flies real ({@code real}) and where its mark is now ({@code mark}): new ones from real launchers made
     * real, each real one flown onto its numbers, ended ones taken away.
     */
    static void tick(ServerLevel level, List<double[]> missiles, List<Boolean> real, List<double[]> mark) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        java.util.Set<double[]> live = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < missiles.size(); i++) {
            double[] m = missiles.get(i);
            live.add(m);
            marks.put(m, mark.get(i));
            if (!bodies.containsKey(m) && real.get(i) && bodies.size() < MOST) {
                UUID body = build(level, m);
                if (body != null) {
                    bodies.put(m, body);
                }
            }
        }
        for (Map.Entry<double[], UUID> e : new ArrayList<>(bodies.entrySet())) {
            double[] m = e.getKey();
            ServerSubLevel sub = container.getSubLevel(e.getValue()) instanceof ServerSubLevel s && !s.isRemoved() ? s : null;
            if (!live.contains(m) || sub == null) {
                if (sub != null) {
                    end(level, m, sub);
                    container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
                }
                bodies.remove(m);
                marks.remove(m);
                continue;
            }
            fly(level, m, sub);
        }
        marks.keySet().retainAll(bodies.keySet());
        ages.keySet().retainAll(bodies.keySet());
    }

    /** A Light Missile standing at the missile's place, as a Sable body; null if it couldn't be built there. */
    private static UUID build(ServerLevel level, double[] m) {
        List<ShipHulls.Part> parts = new ArrayList<>();
        for (int y = 0; y < MissileRacks.HEIGHT; y++) {
            parts.add(new ShipHulls.Part(0, y, 0, Blocks.NETHERITE_BLOCK.defaultBlockState()));
        }
        SeaLanes.Ship ship = new SeaLanes.Ship("sky-missile-" + ++made, m[2], m[4], 0, 1, 0, 0, true, SeaLanes.Size.FIGHTER, "", "");
        ServerSubLevel sub = SableShips.assemble(level, ship, TAG, parts, null, m[3] + CLEAR); // clear of its launcher's hull
        if (sub == null) {
            return null;
        }
        sub.setName("Missile " + made);
        return sub.getUniqueId();
    }

    /** Its body onto the numbers: velocity to where they are now, its nose (its top) turned along its way; flame and smoke behind. */
    private static void fly(ServerLevel level, double[] m, ServerSubLevel sub) {
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid()) {
            return;
        }
        Vector3d middle = sub.logicalPose().transformPosition(MissileRacks.middle(sub), new Vector3d());
        int age = ages.merge(m, 1, Integer::sum);
        double lift = CLEAR * Math.max(0, 1 - age / (double) EASE);
        Vector3d want = new Vector3d(m[2], m[3] + lift, m[4]).sub(middle).mul(20); // there by next tick
        Vector3d dir = want.lengthSquared() < 1e-9 ? new Vector3d(0, 1, 0) : new Vector3d(want).normalize();
        Vector3d up = new Quaterniond(sub.logicalPose().orientation()).transform(new Vector3d(0, 1, 0));
        Vector3d axis = up.cross(dir, new Vector3d());
        double angle = Math.atan2(axis.length(), up.dot(dir));
        Vector3d spin = axis.lengthSquared() < 1e-12 ? new Vector3d() : axis.normalize().mul(angle * 10);
        body.addLinearAndAngularVelocity(want.sub(body.getLinearVelocity(new Vector3d())), spin.sub(body.getAngularVelocity(new Vector3d())));
        SubLevelContainer.getContainer(level).physicsSystem().getPipeline().wakeUp(sub);
        Vector3d base = new Vector3d(middle).fma(-1.6, dir);
        level.sendParticles(ParticleTypes.FLAME, base.x, base.y, base.z, 4, 0.15, 0.15, 0.15, 0.03);
        level.sendParticles(ParticleTypes.END_ROD, base.x, base.y, base.z, 2, 0.1, 0.1, 0.1, 0.02);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, base.x, base.y, base.z, 1, 0.1, 0.1, 0.1, 0.01);
    }

    /** Its end: a blast's flash and sound on its mark (the numbers did the damage), else a puff of smoke. */
    private static void end(ServerLevel level, double[] m, ServerSubLevel sub) {
        Vector3d at = sub.logicalPose().transformPosition(MissileRacks.middle(sub), new Vector3d());
        double[] mark = marks.get(m);
        if (mark != null && at.distance(mark[0], mark[1], mark[2]) < HIT_NEAR) {
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 6, 0.8f);
        } else {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 8, 0.6, 0.6, 0.6, 0.02);
        }
    }
}
