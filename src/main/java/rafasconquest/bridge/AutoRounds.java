package rafasconquest.bridge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.battle.RoundFlight;
import rafasconquest.net.LevititeNet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Big Cannons' autocannon and machine-gun rounds as our own (the user's, 2026-11-26): each one Big Cannons spawns is
 * taken off it ({@link FarBlasts#onJoin}) and flown here as a point with its numbers (gravity, drag, damage,
 * penetration, flak or not); clients draw it as a tracer streak ({@code client.FarSmoke}), told once when it is fired and
 * once when it ends. A round strikes the first thing on its path each tick: a living thing (its damage), a ship's or the
 * world's block (broken if soft enough for its penetration), or, flak, bursts on its proximity fuze short of either, or
 * at the end of its flight. No entities: hundreds can fly at once.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class AutoRounds {
    /** How far (blocks) round news is sent to players, as far blasts are; how near a ship's middle must be to be looked at. */
    static final double FAR = 10000, SHIP_REACH = 160; // tracers seen from 10,000 blocks (the user's, 2026-11-28)
    /** A fighter's or missile's half size, blocks: a fuze or burst reaches it this much further than its middle. */
    static final double AIR_SIZE = 4;

    private static final class Round {
        final double[] r; // x y z vx vy vz
        final double gravity, drag, damage, penetration;
        final boolean flak;
        @Nullable final UUID shooter;
        /** A fighter's: spent at RoundFlight.FIGHTER_REACH blocks flown, not at RoundFlight.LIFE. */
        final boolean fighter;
        int age;
        double flown;

        Round(double[] r, double[] props, @Nullable UUID shooter, boolean fighter) {
            this.r = r;
            this.fighter = fighter;
            this.gravity = props[0];
            this.drag = props[1];
            this.damage = props[2];
            this.penetration = props[3];
            this.flak = props[4] > 0;
            this.shooter = shooter;
        }
    }

    private static final Map<ServerLevel, List<Round>> rounds = new HashMap<>();
    /** This tick's news for clients, per level: rounds fired {x y z vx vy vz}, rounds ended {x y z kind (0 struck, 1 flak burst, 2 spent)}. */
    private static final Map<ServerLevel, List<float[]>> fired = new HashMap<>(), ended = new HashMap<>();

    private AutoRounds() {
    }

    /**
     * Takes Big Cannons round {@code e} (just spawned, about to be cancelled) as ours: true if it was an autocannon or
     * machine-gun round.
     */
    static boolean take(ServerLevel level, Entity e) {
        double[] props = CannonLink.autoRoundProps(e);
        if (props == null) {
            return false;
        }
        Object[] out = SableLink.roundOut(level, e.position(), e.getDeltaMovement());
        Vec3 at = (Vec3) out[0], v = (Vec3) out[1];
        rounds.computeIfAbsent(level, l -> new ArrayList<>()).add(new Round(new double[]{at.x, at.y, at.z, v.x, v.y, v.z}, props, (UUID) out[2], fighterFiring));
        fired.computeIfAbsent(level, l -> new ArrayList<>()).add(new float[]{(float) at.x, (float) at.y, (float) at.z, (float) v.x, (float) v.y, (float) v.z,
                fighterFiring ? 1 : 0});
        return true;
    }

    /** Set while a fighter's burst is fired (CannonLink.fighterBurst): its rounds are told to clients as a fighter's, to glow as one. */
    static boolean fighterFiring;

    @SubscribeEvent
    public static void onTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        long start = System.nanoTime();
        List<Round> flying = rounds.get(level);
        if (flying != null && !flying.isEmpty()) {
            SystemTimes.roundTicks += flying.size();
            flying.removeIf(r -> fly(level, r));
        }
        send(level);
        SystemTimes.add(SystemTimes.ROUNDS, start);
    }

    /** One tick of round {@code r}: true once it has struck, burst or is spent. */
    private static boolean fly(ServerLevel level, Round r) {
        Vec3 from = new Vec3(r.r[0], r.r[1], r.r[2]);
        RoundFlight.step(r.r, r.gravity, r.drag);
        Vec3 to = new Vec3(r.r[0], r.r[1], r.r[2]);
        r.flown += from.distanceTo(to);
        boolean spent = r.fighter ? r.flown > RoundFlight.FIGHTER_REACH || r.age >= RoundFlight.FIGHTER_LIFE : r.age >= RoundFlight.LIFE;
        r.age++;
        if (spent || to.y < level.getMinBuildHeight()) {
            if (r.flak) {
                burst(level, r, to);
            } else {
                end(level, to, 2);
            }
            return true;
        }
        // A flak round looks a fuze's reach further on, so it bursts short of what it would strike.
        Vec3 dir = to.subtract(from);
        Vec3 reach = r.flak && dir.lengthSqr() > 1e-9 ? to.add(dir.normalize().scale(RoundFlight.FUZE_REACH)) : to;
        // The nearest of: a world block, a ship's block, a living thing.
        double best = Double.MAX_VALUE;
        Vec3 hitAt = null;
        BlockPos block = null;
        Entity victim = null;
        // Over unloaded land it strikes no world block: reading them would load their chunks (far ships' and fighters' rounds).
        BlockHitResult world = !loadedAlong(level, from, reach) ? null
                : level.clip(new ClipContext(from, reach, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (world != null && world.getType() == HitResult.Type.BLOCK) {
            best = world.getLocation().distanceToSqr(from);
            hitAt = world.getLocation();
            block = world.getBlockPos();
        }
        // Its first tick strikes no ship nor anyone: clear of its own gun, its crew and (fired off a ship's plot or not) its hull.
        boolean clear = r.age > 1;
        Object[] ship = clear ? SableLink.clipShips(level, from, reach, r.shooter, SHIP_REACH) : null;
        UUID body = null;
        if (ship != null && ((Vec3) ship[1]).distanceToSqr(from) < best) {
            hitAt = (Vec3) ship[1];
            best = hitAt.distanceToSqr(from);
            block = (BlockPos) ship[0]; // in the ship's plot, where its blocks are
            body = (UUID) ship[2];
        }
        // Flak's proximity fuze also wakes by a fighter or a missile it passes (small, fast: their blocks are easily missed).
        if (clear && r.flak) {
            Vec3 near = AirThreats.nearPath(level, from, reach, RoundFlight.FUZE_REACH + AIR_SIZE, r.shooter);
            if (near != null && near.distanceToSqr(from) < best) {
                hitAt = near;
                best = near.distanceToSqr(from);
                block = null;
            }
        }
        // A far fighter has no body to strike: a round passing within its size hits it.
        boolean farJet = false;
        if (clear && !r.flak) {
            Vec3 near = CarrierWings.farOnPath(from, reach, r.shooter, AIR_SIZE);
            if (near != null && near.distanceToSqr(from) < best) {
                hitAt = near;
                best = near.distanceToSqr(from);
                block = null;
                body = null;
                farJet = true;
            }
        }
        for (Entity e : !clear ? List.<Entity>of() : level.getEntities((Entity) null, new AABB(from, reach).inflate(1),
                e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator())) {
            var on = e.getBoundingBox().inflate(r.flak ? RoundFlight.FUZE_REACH : 0.2).clip(from, reach);
            if (on.isPresent() && on.get().distanceToSqr(from) < best) {
                hitAt = on.get();
                best = hitAt.distanceToSqr(from);
                block = null;
                victim = e;
                farJet = false;
            }
        }
        if (hitAt == null) {
            return false;
        }
        if (r.flak) {
            burst(level, r, hitAt);
            return true;
        }
        if (victim != null) {
            victim.hurt(level.damageSources().generic(), (float) r.damage);
        } else if (farJet) {
            CarrierWings.hurtFar(level, hitAt, r.damage);
        } else if (body != null && AirThreats.struck(level, body, r.damage)) {
            // a fighter (its hits) or a missile (downed): their blocks are left be
        } else if (block != null) {
            var state = level.getBlockState(block);
            if (RoundFlight.breaks(state.getDestroySpeed(level, block), r.penetration)) {
                level.destroyBlock(block, false);
            }
        }
        level.sendParticles(ParticleTypes.CRIT, hitAt.x, hitAt.y, hitAt.z, 4, 0.1, 0.1, 0.1, 0.2);
        end(level, hitAt, 0);
        return true;
    }

    /** A flak round bursts at {@code at}: Big Cannons' flak power on blocks, and its damage on every living thing in reach. */
    private static void burst(ServerLevel level, Round r, Vec3 at) {
        if (level.hasChunkAt(BlockPos.containing(at))) { // a blast over unloaded land would load its chunks
            ShipBlasts.explode(level, at, RoundFlight.BURST_POWER, false); // its harm to the living is just below
        }
        for (Entity e : level.getEntities((Entity) null, new AABB(at, at).inflate(RoundFlight.BURST_REACH),
                e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator())) {
            double hurt = RoundFlight.burstDamage(r.damage, e.position().distanceTo(at));
            if (hurt > 0) {
                e.hurt(level.damageSources().explosion(null, null), (float) hurt);
            }
        }
        AirThreats.burst(level, at, RoundFlight.BURST_REACH + AIR_SIZE, r.damage); // fighters and missiles in it
        end(level, at, 1);
    }

    private static void end(ServerLevel level, Vec3 at, int kind) {
        ended.computeIfAbsent(level, l -> new ArrayList<>()).add(new float[]{(float) at.x, (float) at.y, (float) at.z, kind});
    }

    /** This tick's rounds fired and ended, to every player within {@link #FAR} of any of them, two messages each. */
    private static void send(ServerLevel level) {
        List<float[]> f = fired.remove(level), e = ended.remove(level);
        if ((f == null || f.isEmpty()) && (e == null || e.isEmpty())) {
            return;
        }
        float[] fRows = rows(f, 7), eRows = rows(e, 4); // fired: {x y z vx vy vz fighter}
        for (ServerPlayer p : level.players()) {
            if (near(p, fRows, 7) || near(p, eRows, 4)) {
                LevititeNet.rounds(p, new LevititeNet.Rounds(fRows, eRows));
            }
        }
    }

    private static float[] rows(@Nullable List<float[]> list, int width) {
        if (list == null) {
            return new float[0];
        }
        float[] out = new float[list.size() * width];
        for (int i = 0; i < list.size(); i++) {
            System.arraycopy(list.get(i), 0, out, i * width, width);
        }
        return out;
    }

    // shortcut: samples every 8 blocks, so a path just clipping a chunk corner can slip by; walk the chunk grid if a Spark still shows AutoRounds loading chunks.
    private static boolean loadedAlong(ServerLevel level, Vec3 a, Vec3 b) {
        int steps = (int) Math.ceil(a.distanceTo(b) / 8);
        for (int i = 0; i <= steps; i++) {
            if (!level.hasChunkAt(BlockPos.containing(a.lerp(b, steps == 0 ? 0 : (double) i / steps)))) {
                return false;
            }
        }
        return true;
    }

    private static boolean near(ServerPlayer p, float[] rows, int width) {
        for (int k = 0; k < rows.length; k += width) {
            if (p.distanceToSqr(rows[k], rows[k + 1], rows[k + 2]) < FAR * FAR) {
                return true;
            }
        }
        return false;
    }
}
