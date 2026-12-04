package rafasconquest.bridge;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;

/**
 * Air-battle blasts without vanilla's explosion. Sable hooks every vanilla blast so that each step of each of its 1,352
 * rays asks Sable's physics which ships are there: a missile's power-16 blast was about 125,000 native calls, and a
 * salvo made the 5–8 s ticks of 2026-11-26's air battles. Here vanilla's own ray rules are walked in each nearby ship's
 * plot, only inside its blocks, and what they break is set to air.
 */
public final class ShipBlasts {
    /** Vanilla's ray step, and what each step through air takes from a ray. */
    static final double STEP = 0.3;
    static final float FADE = 0.22500001f;
    /** How far vanilla's strongest ray (1.3 × power) can go through air, per unit of power. */
    private static final double REACH = 1.3 / FADE * STEP;
    /** Each gate-door block in a blast takes this much from its door, as in a vanilla blast (ConquestEvents). */
    private static final double DOOR_BLOW = 40;

    /** Blasts and the blocks they broke since the battle report last read them. */
    static int blasts, broken;

    /** A block's explosion resistance at plot block (x, y, z); negative for air. */
    interface Resistance {
        float at(int x, int y, int z);
    }

    private ShipBlasts() {
    }

    /**
     * A blast of {@code power} at {@code at} (world): breaks ship blocks as vanilla's would and, when {@code hurtLiving},
     * hurts living things as vanilla's does.
     * shortcut: breaks no world terrain and pushes no ship or body; air-battle blasts are far above the ground. Add both if ground battles use it.
     */
    static void explode(ServerLevel level, Vec3 at, float power, boolean hurtLiving) {
        explode(level, at, power, hurtLiving, Set.of());
    }

    /**
     * As {@link #explode}, sparing the ship bodies in {@code spare}: a ship's own shot or missile never breaks it (the user's, 2026-11-29).
     * Returns the ships the blast struck (blocks broken, or bursting against the hull).
     */
    static List<ServerSubLevel> explode(ServerLevel level, Vec3 at, float power, boolean hurtLiving, Set<java.util.UUID> spare) {
        return explode(level, at, power, hurtLiving, spare, 1);
    }

    /** As above, piercing {@code ap} times the armour: every block resists the blast {@code ap} times less (a class N heavy shell's, AirCard.heavyClass). */
    static List<ServerSubLevel> explode(ServerLevel level, Vec3 at, float power, boolean hurtLiving, Set<java.util.UUID> spare, float ap) {
        blasts++;
        List<ServerSubLevel> struck = new ArrayList<>();
        try {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container != null) {
                // a copy: breaking blocks may split a ship into new bodies
                List<ServerSubLevel> ships = new ArrayList<>();
                for (var each : container.getAllSubLevels()) {
                    if (each instanceof ServerSubLevel sub && !sub.isRemoved()) {
                        ships.add(sub);
                    }
                }
                for (ServerSubLevel sub : ships) {
                    if (!sub.isRemoved() && !spare.contains(sub.getUniqueId()) && blastIn(level, sub, at, power, ap)) {
                        struck.add(sub);
                    }
                }
            }
        } catch (LinkageError e) {
            if (level.hasChunkAt(BlockPos.containing(at))) {
                level.explode(null, at.x, at.y, at.z, power, Level.ExplosionInteraction.BLOCK); // Sable gone or changed
            }
            return struck;
        }
        float pitch = (1 + (level.random.nextFloat() - level.random.nextFloat()) * 0.2f) * 0.7f;
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4, pitch);
        LevititeFx.add(level, LevititeFx.BLAST, at.x, at.y, at.z, power);
        if (hurtLiving) {
            hurt(level, at, power);
        }
        return struck;
    }

    /** Within this (blocks) of a ship's blocks' box, a blast is against its hull, though its armour holds. */
    private static final double AGAINST = 1.5;

    /** Whether the blast struck {@code sub}: broke any of its blocks, or burst against it. */
    private static boolean blastIn(ServerLevel level, ServerSubLevel sub, Vec3 at, float power, float ap) {
        Vec3 c = sub.logicalPose().transformPositionInverse(at);
        BoundingBox3ic b = sub.getPlot().getBoundingBox();
        double dx = Math.max(0, Math.max(b.minX() - c.x, c.x - (b.maxX() + 1)));
        double dy = Math.max(0, Math.max(b.minY() - c.y, c.y - (b.maxY() + 1)));
        double dz = Math.max(0, Math.max(b.minZ() - c.z, c.z - (b.maxZ() + 1)));
        double off = dx * dx + dy * dy + dz * dz;
        if (off > REACH * power * REACH * power) {
            return false;
        }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Set<Long> hit = blown(c.x, c.y, c.z, power, b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(),
                (x, y, z) -> resistance(level.getBlockState(m.set(x, y, z))) / ap, level.random::nextDouble); // air's -1 stays below 0
        double toughness = 0;
        for (long p : hit) {
            BlockPos pos = BlockPos.of(p);
            if (!SableLink.hitDoor(level, pos, DOOR_BLOW)) {
                toughness += rafasconquest.battle.ShipDamage.toughness(level.getBlockState(pos).getBlock().getExplosionResistance());
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                broken++;
            }
        }
        if (toughness > 0) {
            RecruitsBattle.realHullHit(sub.getUniqueId(), toughness);
        }
        return !hit.isEmpty() || off <= AGAINST * AGAINST;
    }

    /**
     * A big shell struck ship {@code sub} at {@code at} (world): everyone aboard (inside its box) hears its hull ring
     * (levitite.hull.hit, the user's clangs, 2026-11-29).
     */
    static void hullStruck(ServerLevel level, ServerSubLevel sub, Vec3 at) {
        var b = sub.boundingBox();
        AABB aboard = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()).inflate(2);
        for (var p : level.players()) {
            if (aboard.contains(p.position())) {
                rafasconquest.net.LevititeNet.hullHit(p, at);
            }
        }
    }

    /** A Big Cannons shell's blast struck these plot blocks: the hulls they are of ring ({@link #hullStruck}) once each. */
    static void hullStruck(ServerLevel level, java.util.Collection<BlockPos> blocks, Vec3 at) {
        Set<ServerSubLevel> hulls = new HashSet<>();
        try {
            for (BlockPos pos : blocks) {
                if (dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel sub && !sub.isRemoved()) {
                    hulls.add(sub);
                }
            }
        } catch (LinkageError e) {
            return; // Sable gone or changed
        }
        hulls.forEach(sub -> hullStruck(level, sub, at));
    }

    private static float resistance(BlockState s) {
        FluidState f = s.getFluidState();
        return s.isAir() && f.isEmpty() ? -1 : Math.max(s.getBlock().getExplosionResistance(), f.getExplosionResistance());
    }

    /** Vanilla's harm to living things within twice the power, each by how much of it the blast sees. */
    private static void hurt(ServerLevel level, Vec3 at, float power) {
        double reach = power * 2;
        for (Entity e : level.getEntities((Entity) null, new AABB(at, at).inflate(reach),
                e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator())) {
            double d = Math.sqrt(e.distanceToSqr(at)) / reach;
            if (d > 1) {
                continue;
            }
            double impact = (1 - d) * Explosion.getSeenPercent(at, e);
            float damage = (float) ((impact * impact + impact) / 2 * 7 * reach + 1);
            e.hurt(level.damageSources().explosion(null, null), damage);
        }
    }

    /**
     * The blocks vanilla's blast rays from (cx, cy, cz) would break inside the box of blocks (x0..x1, y0..y1, z0..z1):
     * its 16×16×16 shell of rays, each of power × 0.7–1.3, stepping 0.3 and losing 0.225 a step and (resistance + 0.3) × 0.3
     * a step in a block. Steps outside the box are air (a ship has no blocks there) and are only counted, not read.
     */
    static Set<Long> blown(double cx, double cy, double cz, float power, int x0, int y0, int z0, int x1, int y1, int z1,
                           Resistance res, DoubleSupplier random) {
        Set<Long> out = new HashSet<>();
        for (int i = 0; i < 16; i++) {
            for (int j = 0; j < 16; j++) {
                for (int k = 0; k < 16; k++) {
                    if (i != 0 && i != 15 && j != 0 && j != 15 && k != 0 && k != 15) {
                        continue;
                    }
                    double dx = i / 15.0 * 2 - 1, dy = j / 15.0 * 2 - 1, dz = k / 15.0 * 2 - 1;
                    double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    dx /= len;
                    dy /= len;
                    dz /= len;
                    float f = power * (0.7f + (float) random.getAsDouble() * 0.6f);
                    double[] span = span(cx, cy, cz, dx, dy, dz, x0, y0, z0, x1 + 1, y1 + 1, z1 + 1);
                    if (span == null) {
                        continue;
                    }
                    int step = (int) Math.ceil(span[0] / STEP);
                    f -= step * FADE;
                    for (; f > 0 && step * STEP <= span[1]; step++, f -= FADE) {
                        double t = step * STEP;
                        int x = (int) Math.floor(cx + dx * t), y = (int) Math.floor(cy + dy * t), z = (int) Math.floor(cz + dz * t);
                        float r = res.at(x, y, z);
                        if (r >= 0) {
                            f -= (r + 0.3f) * 0.3f;
                            if (f > 0) {
                                out.add(BlockPos.asLong(x, y, z));
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Where along the ray (from c, unit d) it is inside the box [lo, hi): {t in, t out}, t ≥ 0; null if it never is. */
    private static double[] span(double cx, double cy, double cz, double dx, double dy, double dz,
                                 double lx, double ly, double lz, double hx, double hy, double hz) {
        double in = 0, out = Double.MAX_VALUE;
        double[] c = {cx, cy, cz}, d = {dx, dy, dz}, lo = {lx, ly, lz}, hi = {hx, hy, hz};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (c[a] < lo[a] || c[a] >= hi[a]) {
                    return null;
                }
                continue;
            }
            double t0 = (lo[a] - c[a]) / d[a], t1 = (hi[a] - c[a]) / d[a];
            in = Math.max(in, Math.min(t0, t1));
            out = Math.min(out, Math.max(t0, t1));
        }
        return out < in ? null : new double[]{in, out};
    }
}
