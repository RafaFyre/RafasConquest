package rafasconquest.bridge;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.battle.Missiles;
import rafasconquest.net.LevititeNet;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * The Levitite Age's missiles in the world ({@link Missiles} flies them): our airships launch heat-seekers between their
 * volleys and anti-air missiles at what comes at them; a pilot fires both (G, C) and pops flares (F). Each ship's own
 * guns shoot missiles down, its autocannons best. A hit bursts on the target ship; players near are sent where every
 * missile is, and a pilot whether one is locked on them.
 */
final class LevititeMissiles {
    private static final Missiles MISSILES = new Missiles();
    private static final Random RANDOM = new Random();
    /** Ticks between an AI ship's heat-seekers, and between its anti-air missiles; how near (blocks) an incoming one draws its AA. */
    private static final int HEAT_EVERY = 20 * 15, AA_EVERY = 20 * 4;
    static final double AA_REACH = 320, LAUNCH_REACH = Missiles.RANGE;
    /** A player is sent every missile once one flies this near (blocks): their glows and sprites seen across a battle's whole range. */
    private static final double SEEN_WITHIN = Missiles.RANGE + 1000;
    /** A hit's blast (as TNT is 4). shortcut: a guess; Sable's bodies take world explosions as Big Cannons' shells do. */
    private static final float BLAST = 3.5f;
    /**
     * A Light Missile's blast: twice a Big Cannons HE shell's block-damaging power (its munition_properties' 8), the
     * user's 2026-11-25. Four TNTs' worth.
     */
    static final float MISSILE_BLAST = 16f;
    /** How far (blocks) a missile's blast reaches fighters, and its damage to one at its heart (a fighter has 20). */
    static final double BLAST_REACH = 14, BLAST_DAMAGE = 60;
    /** A missile after a fighter bursts when it passes this near it (blocks): inside its blast's heart. */
    static final double FIGHTER_FUZE = 8;
    /** Seconds a launched missile climbs straight up out of its cell, and its speed leaving it (blocks a second). */
    private static final double CLIMB = 0.6, LEAVE = 12;
    /** A missile boat (a card carrying this many or more) fires through the battle: one every this many ticks, at its target or the nearest foe. */
    static final int SUPPORT_MISSILES = 10, SUPPORT_EVERY = 20 * 6;
    /** Each real missile in flight: its Sable body. */
    private static final java.util.Map<Missiles.Missile, UUID> REAL = new java.util.HashMap<>();

    /** The bodies of every real missile in flight. */
    static java.util.Set<UUID> bodies() {
        return new java.util.HashSet<>(REAL.values());
    }

    private LevititeMissiles() {
    }

    static void tick(ServerLevel level) {
        long now = level.getGameTime();
        for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
            if (c.last == null || !c.card.levitite()) {
                continue;
            }
            if (c.pilot == null) {
                ai(level, c, now);
            }
        }
        if (MISSILES.flying().isEmpty()) {
            return;
        }
        // No numbered point defence: ships' autocannons fire real flak at missiles now (BigGuns, AirThreats), 2026-11-26.
        List<Missiles.Defence> defence = List.of();
        for (Missiles.Event e : MISSILES.step(1 / 20.0, LevititeMissiles::where, defence, LevititeMissiles::sameSide, RANDOM)) {
            Missiles.Missile m = e.missile();
            ServerSubLevel real = realBody(level, m);
            Vector3d at = real != null ? nose(real, m) : new Vector3d(m.x, m.y, m.z);
            switch (e.what()) {
                case "hit" -> {
                    if (level.hasChunkAt(BlockPos.containing(at.x, at.y, at.z))) { // a blast over unloaded land would load its chunks
                        ShipBlasts.explode(level, new Vec3(at.x, at.y, at.z), real != null ? MISSILE_BLAST : BLAST, true, own(m));
                    }
                    CarrierWings.burst(level, new Vec3(at.x, at.y, at.z), BLAST_REACH, BLAST_DAMAGE);
                }
                case "shot down", "burst" -> {
                    level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 8, 1, 1, 1, 0.02);
                    level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 2, 1.4f);
                }
                default -> level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 6, 0.5, 0.5, 0.5, 0.02); // spent
            }
            drop(level, m);
        }
        flyReal(level);
        if (now % 2 == 0) {
            send(level);
        }
    }

    /** An AI levitite ship with a foe: a heat-seeker between volleys, an anti-air missile at whatever comes for it. */
    private static void ai(ServerLevel level, AirshipLink.Craft c, long now) {
        // A missile boat fires through the battle in support, at its target or the nearest foe, a ship or a fighter alike
        // (the user's, 2026-11-26); any other between its volleys, at its target.
        if (RecruitsBattle.deploying()) {
            return;
        }
        boolean support = c.card.missiles >= SUPPORT_MISSILES;
        if (c.missilesLeft > 0 && now >= c.nextMissile && (support || c.target != null && BigGuns.reloading(c.id))) {
            UUID foe = c.target != null ? c.target : support ? supportTarget(c) : null;
            double[] at = foe == null ? null : where(foe);
            if (at != null && c.last.distanceToSqr(at[0], at[1], at[2]) < LAUNCH_REACH * LAUNCH_REACH) {
                launch(level, c, Missiles.Kind.HEAT, foe);
                c.nextMissile = now + (support ? SUPPORT_EVERY : HEAT_EVERY);
            }
        }
        if (c.aaLeft > 0 && now >= c.nextAa) {
            Missiles.Missile incoming = incoming(c);
            if (incoming != null) {
                launch(level, c, Missiles.Kind.AA, incoming);
                c.nextAa = now + AA_EVERY;
            }
        }
    }

    /** The nearest heat-seeker coming at {@code c} within its AA's reach, or null. */
    private static Missiles.Missile incoming(AirshipLink.Craft c) {
        Missiles.Missile best = null;
        double near = AA_REACH * AA_REACH;
        for (Missiles.Missile m : MISSILES.flying()) {
            if (m.kind == Missiles.Kind.HEAT && c.id.equals(m.target) && !m.decoyed) {
                double d = c.last.distanceToSqr(m.x, m.y, m.z);
                if (d < near) {
                    near = d;
                    best = m;
                }
            }
        }
        return best;
    }

    /**
     * A heat-seeker from a battle's ship that is only numbers ({@code shooter}, at {@code at}) at fighter {@code jet}'s
     * body: on its numbers alone, fuzed to burst near it as a real one is ({@link #FIGHTER_FUZE}).
     */
    static void atFighter(ServerLevel level, Object shooter, UUID jet, Vec3 at) {
        Missiles.Missile m = MISSILES.launch(Missiles.Kind.HEAT, shooter, jet, at.x, at.y + 2, at.z, 0, LEAVE, 0);
        m.rail = 0;
        m.climb = CLIMB;
        m.fuze = FIGHTER_FUZE;
        level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 4, 0.6f);
    }

    private static void launch(ServerLevel level, AirshipLink.Craft c, Missiles.Kind kind, Object target) {
        Vec3 v = Airships.velocity(level, c.body);
        double vx = v == null ? 0 : v.x, vy = v == null ? 0 : v.y, vz = v == null ? 0 : v.z;
        if (kind == Missiles.Kind.HEAT) {
            // A real Light Missile out of one of its cells: it climbs straight up, then steers. None aboard: none to fire.
            ServerSubLevel body = MissileRacks.take(level, c.id, false);
            c.missilesLeft = MissileRacks.loaded(c.id, false);
            if (body == null) {
                c.missilesLeft = 0;
                return;
            }
            Vector3d at = body.logicalPose().transformPosition(MissileRacks.middle(body), new Vector3d());
            Missiles.Missile m = MISSILES.launch(kind, c.id, target, at.x, at.y, at.z, vx, vy + LEAVE, vz);
            m.rail = 0;
            m.climb = CLIMB;
            REAL.put(m, body.getUniqueId());
        } else {
            MISSILES.launch(kind, c.id, target, c.last.x, c.last.y + 2, c.last.z, vx, vy, vz);
            c.aaLeft--;
        }
        level.playSound(null, c.last.x, c.last.y, c.last.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 4, 0.6f);
    }

    /** A pilot's missile keys: G a heat-seeker at their target (else the nearest ship), C an anti-air missile, F flares. */
    static void keys(ServerLevel level, AirshipLink.Craft c, int keys) {
        if (c.last == null) {
            return;
        }
        if ((keys & rafasconquest.battle.LevititeHelm.MISSILE) != 0 && c.missilesLeft > 0) {
            UUID foe = c.target != null ? c.target : nearest(c);
            if (foe != null) {
                launch(level, c, Missiles.Kind.HEAT, foe);
            }
        }
        if ((keys & rafasconquest.battle.LevititeHelm.AA) != 0 && c.aaLeft > 0) {
            Missiles.Missile incoming = incoming(c);
            if (incoming != null) {
                launch(level, c, Missiles.Kind.AA, incoming);
            }
        }
        if ((keys & rafasconquest.battle.LevititeHelm.FLARE) != 0 && c.flaresLeft > 0) {
            c.flaresLeft--;
            MISSILES.flares(c.id, new double[]{c.last.x, c.last.y, c.last.z});
            level.sendParticles(ParticleTypes.FIREWORK, c.last.x, c.last.y - 2, c.last.z, 40, 3, 2, 3, 0.15);
            level.sendParticles(ParticleTypes.FLAME, c.last.x, c.last.y - 2, c.last.z, 20, 4, 2, 4, 0.05);
            level.playSound(null, c.last.x, c.last.y, c.last.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.NEUTRAL, 3, 0.8f);
        }
    }

    /** A missile boat's target: the nearest enemy, ship or fighter alike, within its missiles' reach; null if none. */
    private static UUID supportTarget(AirshipLink.Craft c) {
        UUID ship = nearest(c);
        UUID jet = CarrierWings.enemyFighterBody(c.id, c.last, LAUNCH_REACH);
        double[] s = ship == null ? null : where(ship), j = jet == null ? null : where(jet);
        if (s == null || j == null) {
            return s != null ? ship : jet;
        }
        return c.last.distanceToSqr(j[0], j[1], j[2]) < c.last.distanceToSqr(s[0], s[1], s[2]) ? jet : ship;
    }

    /** Where a missile boat holds off its foe (blocks), well back of the gun line, and the foe it holds off from: its target or the nearest enemy ship. */
    static final double STANDOFF = 350;

    static Vec3 supportFoe(AirshipLink.Craft c) {
        UUID foe = c.target != null ? c.target : nearest(c);
        double[] at = foe == null ? null : where(foe);
        return at == null ? null : new Vec3(at[0], at[1], at[2]);
    }

    private static UUID nearest(AirshipLink.Craft c) {
        UUID best = null;
        double near = LAUNCH_REACH * LAUNCH_REACH;
        for (AirshipLink.Craft o : AirshipLink.crafts.values()) {
            if (!sameSide(o.id, c.id) && o.last != null && o.last.distanceToSqr(c.last) < near) {
                near = o.last.distanceToSqr(c.last);
                best = o.id;
            }
        }
        return best;
    }

    // ---- real missiles: Sable bodies flown where their numbers fly ----

    /** Missile {@code m}'s Sable body, if it is a real one still about. */
    @org.jetbrains.annotations.Nullable
    private static ServerSubLevel realBody(ServerLevel level, Missiles.Missile m) {
        UUID id = REAL.get(m);
        var container = id == null ? null : SubLevelContainer.getContainer(level);
        return container != null && container.getSubLevel(id) instanceof ServerSubLevel sub && !sub.isRemoved() ? sub : null;
    }

    /** The tip of a real missile's body, a block and a half from its middle along its flight. */
    private static Vector3d nose(ServerSubLevel body, Missiles.Missile m) {
        Vector3d at = body.logicalPose().transformPosition(MissileRacks.middle(body), new Vector3d());
        double s = m.speed();
        return s < 1e-6 ? at.add(0, 1.5, 0) : at.add(m.vx / s * 1.5, m.vy / s * 1.5, m.vz / s * 1.5);
    }

    // ---- missiles shot down by real fire (AirThreats) ----

    /** The nearest heat-seeker within {@code reach} of {@code from} fired by a side other than {@code ship}'s: {where, velocity a tick}; null if none. */
    @org.jetbrains.annotations.Nullable
    static Vec3[] enemyMissile(UUID ship, Vec3 from, double reach) {
        Missiles.Missile best = nearestEnemyMissile(ship, from, reach);
        return best == null ? null : new Vec3[]{new Vec3(best.x, best.y, best.z), new Vec3(best.vx / 20, best.vy / 20, best.vz / 20)};
    }

    /** The nearest heat-seeker within {@code reach} of {@code from} fired by a side other than {@code ship}'s, itself; null if none. */
    @org.jetbrains.annotations.Nullable
    static Missiles.Missile nearestEnemyMissile(UUID ship, Vec3 from, double reach) {
        Missiles.Missile best = null;
        double near = reach * reach;
        for (Missiles.Missile m : MISSILES.flying()) {
            if (m.kind == Missiles.Kind.HEAT && !sameSide(ship, m.shooter)) {
                double d = from.distanceToSqr(m.x, m.y, m.z);
                if (d < near) {
                    near = d;
                    best = m;
                }
            }
        }
        return best;
    }

    /** Whether missile {@code m} still flies. */
    static boolean flying(Missiles.Missile m) {
        return MISSILES.flying().contains(m);
    }

    /** The real missile whose body is {@code body}, shot down by a round; true if it was one. */
    static boolean downBody(ServerLevel level, UUID body) {
        for (java.util.Map.Entry<Missiles.Missile, UUID> e : new ArrayList<>(REAL.entrySet())) {
            if (e.getValue().equals(body)) {
                shotDown(level, e.getKey());
                return true;
            }
        }
        return false;
    }

    /** The bodies of missile {@code m}'s own ship, which its blast spares; none for a battle's numbers ship. */
    private static java.util.Set<UUID> own(Missiles.Missile m) {
        return m.shooter instanceof UUID id ? AirshipLink.shipBodies(id) : java.util.Set.of();
    }

    /** Adds the bodies of ship {@code ship}'s real missiles in flight to {@code into}. */
    static void bodiesOf(UUID ship, java.util.Set<UUID> into) {
        REAL.forEach((m, body) -> {
            if (ship.equals(m.shooter)) {
                into.add(body);
            }
        });
    }

    /** A burst at {@code at}: every heat-seeker within {@code reach} of it shot down. */
    static void burst(ServerLevel level, Vec3 at, double reach) {
        for (Missiles.Missile m : new ArrayList<>(MISSILES.flying())) {
            if (m.kind == Missiles.Kind.HEAT && at.distanceToSqr(m.x, m.y, m.z) <= reach * reach) {
                shotDown(level, m);
            }
        }
    }

    private static void shotDown(ServerLevel level, Missiles.Missile m) {
        level.sendParticles(ParticleTypes.EXPLOSION, m.x, m.y, m.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, m.x, m.y, m.z, 8, 1, 1, 1, 0.02);
        level.playSound(null, m.x, m.y, m.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 2, 1.4f);
        drop(level, m);
    }

    /** Missile {@code m} gone from the sky: its body, if real, taken away too. */
    private static void drop(ServerLevel level, Missiles.Missile m) {
        ServerSubLevel body = realBody(level, m);
        if (body != null) {
            SubLevelContainer.getContainer(level).removeSubLevel(body, SubLevelRemovalReason.REMOVED);
        }
        REAL.remove(m);
        MISSILES.remove(m);
    }

    /**
     * Each real missile's body flown onto its numbers (velocity, and spin turning its nose along its flight), its motor
     * burning bright at its base with smoke behind; one whose nose meets a ship's blocks (any but its own launcher's) or
     * the ground bursts there.
     */
    private static void flyReal(ServerLevel level) {
        for (Missiles.Missile m : new ArrayList<>(REAL.keySet())) {
            ServerSubLevel sub = realBody(level, m);
            RigidBodyHandle body = sub == null ? null : RigidBodyHandle.of(sub);
            if (body == null || !body.isValid()) {
                if (sub == null) {
                    drop(level, m); // lost (unloaded): its numbers go too
                }
                continue;
            }
            Vector3d middle = sub.logicalPose().transformPosition(MissileRacks.middle(sub), new Vector3d());
            if (!level.isPositionEntityTicking(BlockPos.containing(middle.x, middle.y, middle.z))
                    || !level.isPositionEntityTicking(BlockPos.containing(m.x + m.vx * 0.5, m.y, m.z + m.vz * 0.5))) {
                // Leaving the loaded land: its body goes (Sable would load every chunk on its way, ChunkGuard) and it
                // flies on as numbers, as a far missile does (the user's, 2026-11-26).
                SubLevelContainer.getContainer(level).removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
                REAL.remove(m);
                continue;
            }
            double s = Math.max(1e-6, m.speed());
            Vector3d dir = new Vector3d(m.vx / s, m.vy / s, m.vz / s);
            Vector3d tip = new Vector3d(middle).fma(1.5, dir);
            if (m.climb <= 0 && struck(level, m, tip, dir, s / 20)) {
                ShipBlasts.explode(level, new Vec3(tip.x, tip.y, tip.z), MISSILE_BLAST, true, own(m));
                CarrierWings.burst(level, new Vec3(tip.x, tip.y, tip.z), BLAST_REACH, BLAST_DAMAGE); // fighters caught in it
                drop(level, m);
                continue;
            }
            // Onto its numbers: their velocity, plus a pull back to where they are.
            Vector3d want = new Vector3d(m.vx, m.vy, m.vz).add(new Vector3d(m.x, m.y, m.z).sub(middle).mul(8));
            Vector3d up = new Quaterniond(sub.logicalPose().orientation()).transform(new Vector3d(0, 1, 0));
            Vector3d axis = up.cross(dir, new Vector3d());
            double angle = Math.atan2(axis.length(), up.dot(dir));
            Vector3d spin = axis.lengthSquared() < 1e-12 ? new Vector3d() : axis.normalize().mul(angle * 10);
            body.addLinearAndAngularVelocity(want.sub(body.getLinearVelocity(new Vector3d())), spin.sub(body.getAngularVelocity(new Vector3d())));
            SubLevelContainer.getContainer(level).physicsSystem().getPipeline().wakeUp(sub);
            Vector3d base = new Vector3d(middle).fma(-1.6, dir);
            level.sendParticles(ParticleTypes.FLAME, base.x, base.y, base.z, 6, 0.15, 0.15, 0.15, 0.03);
            level.sendParticles(ParticleTypes.END_ROD, base.x, base.y, base.z, 3, 0.1, 0.1, 0.1, 0.02);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, base.x, base.y, base.z, 2, 0.1, 0.1, 0.1, 0.01);
        }
    }

    /** Whether a missile's tip, or anywhere it reaches this tick ({@code ahead} blocks on), is in a ship's blocks or the ground. */
    private static boolean struck(ServerLevel level, Missiles.Missile m, Vector3d tip, Vector3d dir, double ahead) {
        var container = SubLevelContainer.getContainer(level);
        // After a fighter: its proximity fuze bursts it when it passes near enough (a fighter is small and very fast).
        double[] jet = m.target instanceof UUID id && !AirshipLink.crafts.containsKey(id) ? CarrierWings.where(id) : null;
        if (jet != null) {
            Vec3 a = new Vec3(tip.x, tip.y, tip.z), on = AirThreats.closest(a, a.add(dir.x * ahead, dir.y * ahead, dir.z * ahead), new Vec3(jet[0], jet[1], jet[2]));
            if (on.distanceTo(new Vec3(jet[0], jet[1], jet[2])) <= FIGHTER_FUZE) {
                return true;
            }
        }
        for (double d = 0; d <= ahead + 0.01; d += 0.5) {
            Vector3d p = new Vector3d(tip).fma(d, dir);
            BlockPos world = BlockPos.containing(p.x, p.y, p.z);
            if (level.hasChunkAt(world) && !level.getBlockState(world).isAir()) {
                return true; // the ground, or anything standing in the world (unloaded land read as air: reading it would load it)
            }
            for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
                if (c.id.equals(m.shooter) || c.last == null || c.last.distanceToSqr(p.x, p.y, p.z) > 120 * 120) {
                    continue;
                }
                if (container.getSubLevel(c.body) instanceof ServerSubLevel hull && !hull.isRemoved()) {
                    Vector3d in = hull.logicalPose().transformPositionInverse(p, new Vector3d());
                    if (!level.getBlockState(BlockPos.containing(in.x, in.y, in.z)).isAir()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Where a missile's target is: a ship by its id, or another missile; null once gone. */
    private static double[] where(Object target) {
        if (target instanceof UUID id) {
            AirshipLink.Craft c = AirshipLink.crafts.get(id);
            if (c == null) {
                return CarrierWings.where(id); // a fighter
            }
            return c.last == null ? null : new double[]{c.last.x, c.last.y, c.last.z};
        }
        if (target instanceof Missiles.Missile m) {
            return MISSILES.flying().contains(m) ? new double[]{m.x, m.y, m.z} : null;
        }
        return null;
    }

    /**
     * Whether two ships are one side, so neither shoots the other's missiles down (guns or shrapnel): the same ship, or
     * both answering to one Strategy Board (as {@code AirshipLink.enemyNear} tells friend from foe), or one squadron's.
     */
    static boolean sameSide(Object owner, Object shooter) {
        if (owner.equals(shooter)) {
            return true;
        }
        AirshipLink.Craft a = AirshipLink.crafts.get(owner), b = AirshipLink.crafts.get(shooter);
        return a != null && b != null && (a.board != null && a.board.equals(b.board) || a.leader != null && a.leader.equals(b.leader));
    }

    /** Every missile to players near one, and each pilot whether one is locked on them and how near. */
    private static void send(ServerLevel level) {
        List<Missiles.Missile> flying = MISSILES.flying();
        float[] rows = new float[flying.size() * 5];
        int i = 0;
        for (Missiles.Missile m : flying) {
            rows[i++] = (float) m.x;
            rows[i++] = (float) m.y;
            rows[i++] = (float) m.z;
            rows[i++] = m.kind.ordinal();
            rows[i++] = m.decoyed ? 1 : m.rail > 0 ? 2 : 0;
        }
        for (ServerPlayer p : level.players()) {
            AirshipLink.Craft mine = AirshipLink.pilotOf(p.getUUID());
            float nearest = -1;
            if (mine != null && mine.last != null) {
                for (Missiles.Missile m : flying) {
                    if (m.kind == Missiles.Kind.HEAT && mine.id.equals(m.target) && !m.decoyed) {
                        float d = (float) mine.last.distanceTo(new Vec3(m.x, m.y, m.z));
                        nearest = nearest < 0 ? d : Math.min(nearest, d);
                    }
                }
            }
            boolean near = nearest >= 0;
            for (int k = 0; k < rows.length && !near; k += 5) {
                near = p.distanceToSqr(rows[k], rows[k + 1], rows[k + 2]) < SEEN_WITHIN * SEEN_WITHIN;
            }
            if (near) {
                LevititeNet.missiles(p, new LevititeNet.MissileView(rows, nearest,
                        mine == null ? 0 : mine.missilesLeft, mine == null ? 0 : mine.aaLeft, mine == null ? 0 : mine.flaresLeft));
            }
        }
    }
}
