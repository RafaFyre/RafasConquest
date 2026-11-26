package rafasconquest.bridge;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.battle.AirCard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A carrier's fighters (the user's, 2026-11-25): parked on its flight deck ({@link rafasconquest.style.CarrierDeck}),
 * racked as its missiles are ({@link MissileRacks}); once it has a foe they launch one by one off its bow, rising off
 * the deck and running ahead, then make attack passes at its foe: in at it, guns firing when it lies ahead, past it and
 * away, then round again. With no foe they circle their carrier. Each a real Sable body flown, as a missile is, on its
 * own numbers here, firing real Big Cannons autocannon rounds. shortcut: nothing aims at them but flak and
 * missiles' shrapnel don't touch them yet; they never land.
 */
final class CarrierWings {
    /** Fighters a carrier carries, ticks between launches, and how near (blocks) a foe must be to launch at it. */
    static final int FIGHTERS = 6, LAUNCH_EVERY = 40;
    static final double FOE_REACH = 700;
    /** Seconds rising off the deck, then running ahead before it turns for anything. */
    private static final double RISE = 0.5, RUN = 2;
    /** Passes: turning away inside {@link #BREAK} of the foe, flying on {@link #OUT} seconds, guns in {@link #GUN_REACH}. */
    private static final double BREAK = 25, OUT = 3, GUN_REACH = 60, GUN_CONE = 0.25;
    /** Ticks between its bursts (a round from each gun): four a second. */
    static final int BURST_EVERY = 5;

    private static final class Jet {
        final UUID carrier;
        UUID body;
        double x, y, z, vx, vy, vz, age, out;

        Jet(UUID carrier, UUID body, double x, double y, double z, double vx, double vy, double vz) {
            this.carrier = carrier;
            this.body = body;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
        }
    }

    private static final List<Jet> jets = new ArrayList<>();
    private static final Map<UUID, Long> nextLaunch = new HashMap<>();

    private CarrierWings() {
    }

    /** Every launched fighter's body (so the racks' sweep leaves them be). */
    static Set<UUID> bodies() {
        Set<UUID> out = new HashSet<>();
        jets.forEach(j -> out.add(j.body));
        return out;
    }

    /** Each overworld tick, after the missiles. */
    static void tick(ServerLevel level) {
        long now = level.getGameTime();
        for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
            if (c.card.kind == AirCard.Kind.CARRIER && c.last != null && foe(c) != null && now >= nextLaunch.getOrDefault(c.id, 0L)) {
                launch(level, c);
                nextLaunch.put(c.id, now + LAUNCH_EVERY);
            }
        }
        var container = SubLevelContainer.getContainer(level);
        for (Jet j : new ArrayList<>(jets)) {
            ServerSubLevel sub = container != null && container.getSubLevel(j.body) instanceof ServerSubLevel s && !s.isRemoved() ? s : null;
            AirshipLink.Craft carrier = AirshipLink.crafts.get(j.carrier);
            if (sub == null || carrier == null) {
                if (sub != null) {
                    container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED); // shortcut: with its carrier gone, it is too (no landing yet)
                }
                jets.remove(j);
                continue;
            }
            fly(level, j, sub, carrier, 1 / 20.0);
        }
    }

    /** The carrier's foe: its ordered target, else the nearest ship of another side within {@link #FOE_REACH}. */
    @Nullable
    private static AirshipLink.Craft foe(AirshipLink.Craft c) {
        AirshipLink.Craft t = c.target == null ? null : AirshipLink.crafts.get(c.target);
        if (t != null && t.last != null) {
            return t;
        }
        AirshipLink.Craft best = null;
        double near = FOE_REACH * FOE_REACH;
        for (AirshipLink.Craft o : AirshipLink.crafts.values()) {
            if (o.last != null && !LevititeMissiles.sameSide(o.id, c.id) && o.last.distanceToSqr(c.last) < near) {
                near = o.last.distanceToSqr(c.last);
                best = o;
            }
        }
        return best;
    }

    private static void launch(ServerLevel level, AirshipLink.Craft c) {
        ServerSubLevel body = MissileRacks.take(level, c.id, true);
        if (body == null) {
            return;
        }
        Vector3d at = body.logicalPose().transformPosition(MissileRacks.middle(body), new Vector3d());
        Vec3 v = Airships.velocity(level, c.body);
        jets.add(new Jet(c.id, body.getUniqueId(), at.x, at.y, at.z, v == null ? 0 : v.x, v == null ? 0 : v.y, v == null ? 0 : v.z));
        level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 3, 0.5f);
    }

    /** One step of a fighter: its numbers steered as its phase says, its body flown onto them, its guns fired when they bear. */
    private static void fly(ServerLevel level, Jet j, ServerSubLevel sub, AirshipLink.Craft carrier, double dt) {
        AirCard card = AirCard.FIGHTER;
        j.age += dt;
        Vector3d heading = new Quaterniond(sub.logicalPose().orientation()).transform(new Vector3d(0, 0, 1)); // its bow
        double speed = Math.min(card.speed, Math.sqrt(j.vx * j.vx + j.vy * j.vy + j.vz * j.vz) + card.speed * dt);
        Vector3d dir;
        AirshipLink.Craft foe = foe(carrier);
        if (j.age < RISE) {
            dir = new Vector3d(0, 1, 0); // up off the deck
            speed = 6;
        } else if (j.age < RISE + RUN) {
            dir = new Vector3d(heading.x, 0.1, heading.z).normalize(); // ahead, as it was parked: along its carrier's bow run
        } else {
            Vector3d aim;
            if (foe != null) {
                aim = new Vector3d(foe.last.x, foe.last.y + 6, foe.last.z);
                double d = aim.distance(j.x, j.y, j.z);
                if (j.out > 0) {
                    j.out -= dt; // past it: flying on before coming round
                    aim = new Vector3d(j.x + j.vx, j.y + 2, j.z + j.vz);
                } else if (d < BREAK) {
                    j.out = OUT;
                }
            } else { // no foe: circling its carrier
                double t = j.age * 0.25 + j.body.hashCode();
                aim = new Vector3d(carrier.last.x + Math.cos(t) * 60, carrier.last.y + 20, carrier.last.z + Math.sin(t) * 60);
            }
            if (aim.y < groundY(level, j) + 15) {
                aim.y = groundY(level, j) + 25; // never into the ground
            }
            dir = turn(new Vector3d(j.vx, j.vy, j.vz), aim.sub(j.x, j.y, j.z), Math.toRadians(card.turn) * dt);
            if (foe != null && j.out <= 0 && level.getGameTime() % BURST_EVERY == 0) {
                guns(level, j, sub, heading, foe);
            }
        }
        j.vx = dir.x * speed;
        j.vy = dir.y * speed;
        j.vz = dir.z * speed;
        j.x += j.vx * dt;
        j.y += j.vy * dt;
        j.z += j.vz * dt;
        steer(level, sub, j);
    }

    private static double groundY(ServerLevel level, Jet j) {
        return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(j.x), (int) Math.floor(j.z));
    }

    /** {@code from}'s direction turned toward {@code to} by at most {@code most} radians (straight on if it has none). */
    static Vector3d turn(Vector3d from, Vector3d to, double most) {
        Vector3d a = from.lengthSquared() < 1e-9 ? new Vector3d(to).normalize() : new Vector3d(from).normalize();
        Vector3d b = new Vector3d(to).normalize();
        double angle = Math.acos(Math.max(-1, Math.min(1, a.dot(b))));
        if (angle <= most || angle < 1e-9) {
            return b;
        }
        return a.add(b.sub(a, new Vector3d()).mul(most / angle)).normalize();
    }

    /** Its body flown onto its numbers: their velocity plus a pull back to them, its bow turned along them, level but for climb or dive. */
    private static void steer(ServerLevel level, ServerSubLevel sub, Jet j) {
        RigidBodyHandle body = RigidBodyHandle.of(sub);
        if (body == null || !body.isValid()) {
            return;
        }
        Vector3d middle = sub.logicalPose().transformPosition(MissileRacks.middle(sub), new Vector3d());
        if (!level.getBlockState(BlockPos.containing(middle.x, middle.y - 1, middle.z)).isAir() && j.age > RISE + RUN) {
            level.explode(null, middle.x, middle.y, middle.z, 2f, Level.ExplosionInteraction.BLOCK); // flown into the ground
            SubLevelContainer.getContainer(level).removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
            return;
        }
        Vector3d want = new Vector3d(j.vx, j.vy, j.vz).add(new Vector3d(j.x, j.y, j.z).sub(middle).mul(6));
        double horiz = Math.hypot(j.vx, j.vz);
        Quaterniond goal = horiz < 1e-6 ? new Quaterniond(sub.logicalPose().orientation())
                : new Quaterniond().rotationY(Math.atan2(j.vx, j.vz)).rotateX(-Math.atan2(j.vy, horiz));
        Quaterniond turn = goal.mul(new Quaterniond(sub.logicalPose().orientation()).invert()).normalize();
        double s = turn.w < 0 ? -1 : 1;
        Vector3d axis = new Vector3d(turn.x * s, turn.y * s, turn.z * s);
        double sin = axis.length();
        Vector3d spin = axis.mul(sin < 1e-12 ? 0 : 2 * Math.atan2(sin, turn.w * s) / sin * 8);
        body.addLinearAndAngularVelocity(want.sub(body.getLinearVelocity(new Vector3d())), spin.sub(body.getAngularVelocity(new Vector3d())));
        SubLevelContainer.getContainer(level).physicsSystem().getPipeline().wakeUp(sub);
        Vector3d tail = new Vector3d(middle).fma(-6, new Vector3d(j.vx, j.vy, j.vz).normalize());
        level.sendParticles(ParticleTypes.SMALL_FLAME, tail.x, tail.y, tail.z, 2, 0.1, 0.1, 0.1, 0.01);
    }

    /** A burst, if its foe lies ahead within reach: a Big Cannons AP autocannon round from each of its guns (fire). */
    private static void guns(ServerLevel level, Jet j, ServerSubLevel sub, Vector3d heading, AirshipLink.Craft foe) {
        Vector3d to = new Vector3d(foe.last.x - j.x, foe.last.y - j.y, foe.last.z - j.z);
        if (to.length() > GUN_REACH + 40 || heading.angle(to) > GUN_CONE) {
            return;
        }
        fire(level, sub.logicalPose().transformPosition(MissileRacks.middle(sub), new Vector3d()), sub.logicalPose().orientation(),
                new Vec3(j.vx, j.vy, j.vz));
    }

    /** Its two guns' muzzles in a fighter's frame from its middle: at the wing roots, out past its nose. */
    private static final double GUN_SIDE = 2, GUN_AHEAD = 8;

    /**
     * A fighter's burst (the user's, 2026-11-26): one real AP autocannon round, a tracer, from each wing-root gun along
     * its bow, with its own way on; a fighter in the middle {@code middle}, turned {@code orientation}, moving {@code
     * velocity} (blocks a second). Fired out past its nose, so they never strike it.
     */
    static void fire(ServerLevel level, Vector3d middle, org.joml.Quaterniondc orientation, Vec3 velocity) {
        Quaterniond q = new Quaterniond(orientation);
        Vector3d bow = q.transform(new Vector3d(0, 0, 1)), across = q.transform(new Vector3d(1, 0, 0));
        List<Vec3> muzzles = new ArrayList<>();
        for (int s : new int[]{-1, 1}) {
            Vector3d m = new Vector3d(middle).fma(GUN_AHEAD, bow).fma(s * GUN_SIDE, across);
            muzzles.add(new Vec3(m.x, m.y, m.z));
        }
        CannonLink.fighterBurst(level, muzzles, new Vec3(bow.x, bow.y, bow.z), velocity);
        level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 0.5f, 2f);
    }
}
