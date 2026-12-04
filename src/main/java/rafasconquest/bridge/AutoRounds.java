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
    /** How far (blocks) round news is sent to players, as far blasts are. */
    static final double FAR = 10000; // tracers seen from 10,000 blocks (the user's, 2026-11-28)
    /** This tick's cells with a ship, a living thing, a fighter or a missile in or near them ({@link #markTargets}). */
    private static final RoundFlight.Cells targets = new RoundFlight.Cells(24);
    /** A fighter's or missile's half size, blocks: a fuze or burst reaches it this much further than its middle. */
    static final double AIR_SIZE = 4;

    private static final class Round {
        final double[] r; // x y z vx vy vz
        final double gravity, drag, damage, penetration;
        final boolean flak;
        @Nullable final UUID shooter;
        /** A fighter's: spent at RoundFlight.FIGHTER_REACH blocks flown, not at RoundFlight.LIFE. */
        final boolean fighter;
        final int id = nextId++ & 0xFFFFFF;
        int age;
        double flown;
        /**
         * A battle ship's shell ({@link #shell}), not a round: the formation that fired it (from its sprite; -1 none), its
         * damage to a struck sprite's crew, and the ticks it flies before it is spent. It bursts on whatever it strikes.
         */
        int fromShip = -1;
        double fieldDamage = -1;
        int life = RoundFlight.LIFE;
        boolean big;
        /** A big shell's heavy-cannon class (AirCard.heavyClass): its blast reaches and pierces this many times a class 1's. */
        int heavyClass = 1;
        /** Diagnostic, a captain's big shell: what was aimed at when fired and its motion (blocks a tick), its nearest pass, and how it ended. */
        @Nullable Vec3 aimAt;
        Vec3 aimMotion = Vec3.ZERO;
        double closest = Double.MAX_VALUE;
        String how = "spent";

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
    /** Diagnostic lines logged so far ({@code [captain shell]}): capped so a long fight doesn't flood the log. */
    private static int shellsLogged;
    /** This tick's news for clients, per level: rounds fired {x y z vx vy vz}, rounds ended {x y z kind (0 struck, 1 flak burst, 2 spent, 3 a big shell burst on what it struck)}. */
    private static final Map<ServerLevel, List<float[]>> fired = new HashMap<>(), ended = new HashMap<>();
    /** Floats a fired row ({@link #tell}) and an ended row ({x y z kind id}) take. */
    public static final int FIRED_WIDTH = 11, ENDED_WIDTH = 5;
    /** The next round's id: 24 bits, so a float carries it exactly; clients key their copy of it by this. */
    private static int nextId;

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
        Object[] out = shotOut(level, e);
        Vec3 at = (Vec3) out[0], v = (Vec3) out[1];
        boolean captain = !fighterFiring && AirshipLink.captainedBody((UUID) out[2]);
        if (captain) {
            v = captainLaunch((Vec3) out[3], at, v, CAPTAIN_ROUND_SPEED, CAPTAIN_ROUND_GRAVITY, (UUID) out[2]);
            props = props.clone();
            props[0] = CAPTAIN_ROUND_GRAVITY;
            props[1] = 0;
        } else {
            v = v.scale(AUTO_SPEED);
        }
        Round r = new Round(new double[]{at.x, at.y, at.z, v.x, v.y, v.z}, props, (UUID) out[2], fighterFiring);
        if (captain) {
            r.life = (int) Math.ceil(captainReach(level) / CAPTAIN_ROUND_SPEED);
        }
        tell(level, r, fighterFiring ? 1 : captain ? CAPTAIN_ROUND_KIND : 0);
        return true;
    }

    /**
     * A captain's guns in Levitite Captain Mode (the user's, 2026-11-29: their shots must fly on into the Medium Band and
     * reach the ship aimed at): Big Cannons' charges throw a shell some 300 blocks, so a captain's big shells and
     * autocannon rounds fly as ours at these muzzle speeds (blocks a tick), with Big Cannons' gravity and no drag, out to
     * {@link #captainReach}. {@link CannonLink#gun} gives the aim the same numbers. shortcut: speeds are guesses (a shell
     * reaches 2000 blocks laid some 11° up in 6 s, a round 4° up in 5 s); every calibre flies alike; tune in game.
     */
    public static final double CAPTAIN_SHELL_SPEED = 14.4, CAPTAIN_ROUND_SPEED = 24; // 16 and 20 until the user's 2026-12-02: shells 10% slower, rounds 20% faster
    /** Autocannon rounds fly this much faster than Big Cannons fires them (the user's, 2026-12-02); turrets aim with it (CannonMounts.autoGun). */
    static final double AUTO_SPEED = 1.2;
    public static final double CAPTAIN_SHELL_GRAVITY = -0.05, CAPTAIN_ROUND_GRAVITY = -0.025;
    static double captainReach(ServerLevel level) { return rafasconquest.MediumBand.widest(level) * 1.2; }
    /** How a fired row names a captain's round and a big shell to clients (FarSmoke flies them without drag); 1 is a fighter's. */
    static final float CAPTAIN_ROUND_KIND = 3, BIG_SHELL_KIND = 2;

    /** A captain's gun's {@link CannonLink.Gun}, as {@link #CAPTAIN_SHELL_SPEED} has it. */
    static CannonLink.Gun captainGun(CannonLink.Gun g) {
        return new CannonLink.Gun(g.at(), g.yaw(), g.pitch(), g.auto() ? CAPTAIN_ROUND_SPEED : CAPTAIN_SHELL_SPEED,
                g.auto() ? CAPTAIN_ROUND_GRAVITY : CAPTAIN_SHELL_GRAVITY, 0, false, g.auto());
    }

    /** A captain's shot leaves on its firing solution if its barrel is laid within this of it (cosine of 10°), else along the barrel. */
    private static final double ON_SOLUTION = Math.cos(Math.toRadians(10));

    /**
     * World velocity {@code v} of a shot fired in ship {@code shooter}'s plot at {@code inPlot} (in the world: {@code at}),
     * re-launched at {@code speed}, the ship's motion kept. Not along its barrel but on the exact firing solution from
     * where it left to the captain's aim, led for its motion (the user's, 2026-11-29: aim was far off): a turret a few
     * degrees behind its aim, or Big Cannons' spread, missed by tens of blocks at a thousand. A barrel laid far off (still
     * turning) fires along itself. Half a tick's fall raised, as {@link RoundFlight#step} falls that much more than the
     * Big Cannons flight {@link rafasconquest.battle.Ballistics} solves.
     */
    private static Vec3 captainLaunch(Vec3 ship, Vec3 at, Vec3 v, double speed, double gravity, UUID shooter) {
        Vec3 bore = v.subtract(ship);
        if (bore.lengthSqr() < 1e-12) {
            return v;
        }
        bore = bore.normalize();
        Vec3[] aim = AirshipLink.captainAim(shooter);
        var solved = aim == null ? null : rafasconquest.battle.Ballistics.aim(new rafasconquest.battle.Ballistics.Shell(speed, gravity, 0, false),
                new org.joml.Vector3d(at.x, at.y, at.z), new org.joml.Vector3d(ship.x, ship.y, ship.z),
                new org.joml.Vector3d(aim[0].x, aim[0].y, aim[0].z), new org.joml.Vector3d(aim[1].x, aim[1].y, aim[1].z), false);
        if (solved != null) {
            Vec3 exact = new Vec3(solved.bore().x, solved.bore().y, solved.bore().z);
            if (exact.dot(bore) >= ON_SOLUTION) {
                bore = exact;
            }
        }
        return bore.scale(speed).add(ship).add(0, -gravity / 2, 0);
    }

    /**
     * Where Big Cannons shot {@code e} (just joining) left: {world point, world motion, the body that fired it (null: none
     * known), that body's motion}. Read out of its ship's plot if it is still in it; else (Big Cannons on Sable spawns it
     * already in the world) the ship is the one whose mount {@link CannonLink#fire} is firing.
     */
    static Object[] shotOut(ServerLevel level, Entity e) {
        Object[] out = SableLink.roundOut(level, e.position(), e.getDeltaMovement());
        BlockPos mount = CannonLink.firing;
        Vec3 inPlot = out[2] != null ? e.position() : mount != null ? Vec3.atCenterOf(mount) : null;
        Object[] gun = inPlot == null ? null : SableLink.roundOut(level, inPlot, Vec3.ZERO);
        return new Object[]{out[0], out[1], gun == null ? null : gun[2], gun == null ? Vec3.ZERO : gun[1]};
    }

    /** A captain's big shell (Big Cannons' {@code shell}, just spawned in ship {@code shooter}'s plot, about to be cancelled), flown as ours. */
    static void captainShell(ServerLevel level, Entity shell, UUID shooter) {
        Object[] out = shotOut(level, shell);
        Vec3 at = (Vec3) out[0], v = captainLaunch((Vec3) out[3], at, (Vec3) out[1], CAPTAIN_SHELL_SPEED, CAPTAIN_SHELL_GRAVITY, shooter);
        Round r = new Round(new double[]{at.x, at.y, at.z, v.x, v.y, v.z}, new double[]{CAPTAIN_SHELL_GRAVITY, 0, SHELL_HURT, 0, 0}, shooter, false);
        r.life = (int) Math.ceil(captainReach(level) / CAPTAIN_SHELL_SPEED);
        r.big = true;
        r.heavyClass = AirshipLink.heavyClass(shooter);
        Vec3[] aim = AirshipLink.captainAim(shooter);
        if (aim != null) {
            r.aimAt = aim[0];
            r.aimMotion = aim[1];
        }
        tell(level, r, BIG_SHELL_KIND);
    }

    /** A battle ship's shell's blast on what it strikes (a Big Cannons HE shell's, near enough), and its hurt to anyone hit square. */
    static final float SHELL_POWER = 2.5f;
    private static final double SHELL_HURT = 20;

    /**
     * A battle ship's shell (the user's, 2026-11-28: its guns' fire, from where its sprite is drawn, really flies):
     * fired from {@code at} at {@code v} (blocks a tick) by formation {@code fromShip}, dealing {@code fieldDamage} to a
     * sprite's crew it strikes, spent after {@code life} ticks. It flies over unloaded land as rounds do, and bursts on a
     * real ship ({@link ShipBlasts}), a sprite (carved: {@link RecruitsBattle#strikeFar}), anyone, or the loaded ground.
     */
    static void shell(ServerLevel level, Vec3 at, Vec3 v, int fromShip, double fieldDamage, int life, int heavyClass) {
        Round r = new Round(new double[]{at.x, at.y, at.z, v.x, v.y, v.z},
                new double[]{-RecruitsBattle.SHELL_GRAVITY, 0, SHELL_HURT, 0, 0}, null, false);
        r.heavyClass = heavyClass;
        r.fromShip = fromShip;
        r.fieldDamage = fieldDamage;
        r.life = life;
        r.big = true;
        tell(level, r, BIG_SHELL_KIND);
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
            markTargets(level);
            flying.removeIf(r -> {
                boolean ended = fly(level, r);
                if (r.aimAt != null) {
                    // diagnostic (the user's far misses, 2026-11-29): how near a captain's shell came to what was aimed at
                    Vec3 target = r.aimAt.add(r.aimMotion.scale(r.age)), now = new Vec3(r.r[0], r.r[1], r.r[2]);
                    r.closest = Math.min(r.closest, now.distanceTo(target));
                    if (ended && shellsLogged++ < 300) {
                        rafasconquest.RafasConquest.LOGGER.info("[captain shell] {} after {} blocks, {} ticks: nearest {} blocks to the aim ({} off it now); aim {} moving {}",
                                r.how, (int) r.flown, r.age, (int) r.closest, (int) now.distanceTo(target), target.toString(), r.aimMotion.toString());
                    }
                }
                return ended;
            });
        }
        send(level);
        SystemTimes.add(SystemTimes.ROUNDS, start);
    }

    /** Fills {@link #targets} with this tick's ship bodies, living things, fighters and missiles. */
    private static void markTargets(ServerLevel level) {
        targets.clear();
        SableLink.markBodies(level, targets);
        for (Entity e : level.getAllEntities()) {
            if (e instanceof LivingEntity l && l.isAlive() && !e.isSpectator()) {
                AABB box = e.getBoundingBox();
                Vec3 mid = box.getCenter();
                targets.mark(mid.x, mid.y, mid.z, box.getSize());
            }
        }
        CarrierWings.mark(targets);
        LevititeMissiles.mark(targets);
    }

    /** One tick of round {@code r}: true once it has struck, burst or is spent. */
    private static boolean fly(ServerLevel level, Round r) {
        Vec3 from = new Vec3(r.r[0], r.r[1], r.r[2]);
        RoundFlight.step(r.r, r.gravity, r.drag);
        Vec3 to = new Vec3(r.r[0], r.r[1], r.r[2]);
        r.flown += from.distanceTo(to);
        boolean spent = r.fighter ? r.flown > RoundFlight.FIGHTER_REACH || r.age >= RoundFlight.FIGHTER_LIFE : r.age >= r.life;
        r.age++;
        if (spent || to.y < level.getMinBuildHeight()) {
            if (r.flak) {
                burst(level, r, to);
            } else {
                end(level, r, to, 2);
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
        // Only the world's own blocks here (ships are clipShips' below), and only when it flies low enough to meet one.
        BlockHitResult world = !worldAlong(level, from, reach) ? null
                : SableLink.plainClip(level, new ClipContext(from, reach, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (world != null && world.getType() == HitResult.Type.BLOCK) {
            best = world.getLocation().distanceToSqr(from);
            hitAt = world.getLocation();
            block = world.getBlockPos();
        }
        // Its first tick strikes no ship nor anyone: clear of its own gun, its crew and (fired off a ship's plot or not) its hull.
        boolean clear = r.age > 1;
        // Nothing near this stretch (no ship, living thing, fighter or missile in its cells): none of those checks.
        boolean anyNear = clear && targets.any(from.x, from.y, from.z, reach.x, reach.y, reach.z);
        Object[] ship = anyNear ? SableLink.clipShips(level, from, reach, r.shooter) : null;
        UUID body = null;
        if (ship != null && ((Vec3) ship[1]).distanceToSqr(from) < best) {
            hitAt = (Vec3) ship[1];
            best = hitAt.distanceToSqr(from);
            block = (BlockPos) ship[0]; // in the ship's plot, where its blocks are
            body = (UUID) ship[2];
        }
        // Flak's proximity fuze also wakes by a fighter or a missile it passes (small, fast: their blocks are easily missed).
        if (anyNear && r.flak) {
            Vec3 near = AirThreats.nearPath(level, from, reach, RoundFlight.FUZE_REACH + AIR_SIZE, r.shooter);
            if (near != null && near.distanceToSqr(from) < best) {
                hitAt = near;
                best = near.distanceToSqr(from);
                block = null;
            }
        }
        // A far fighter has no body to strike: a round passing within its size hits it.
        boolean farJet = false;
        if (anyNear && !r.flak) {
            Vec3 near = CarrierWings.farOnPath(from, reach, r.shooter, AIR_SIZE);
            if (near != null && near.distanceToSqr(from) < best) {
                hitAt = near;
                best = near.distanceToSqr(from);
                block = null;
                body = null;
                farJet = true;
            }
        }
        for (Entity e : !anyNear ? List.<Entity>of() : level.getEntities((Entity) null, new AABB(from, reach).inflate(1),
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
        // A ship drawn as its sprite has no body either: a battle's shot passing through it strikes it (carved, its crew hit).
        Object[] farShip = clear ? RecruitsBattle.farShipOnPath(from, reach, r.shooter, r.fromShip) : null;
        if (farShip != null && ((Vec3) farShip[0]).distanceToSqr(from) < best) {
            hitAt = (Vec3) farShip[0];
            r.how = "STRUCK a far ship (sprite " + farShip[1] + ")";
            RecruitsBattle.strikeFar((Integer) farShip[1], r.shooter, r.fromShip, r.big ? r.fieldDamage : -1, !r.big, r.heavyClass, hitAt);
            if (r.flak) {
                burst(level, r, hitAt);
            } else {
                end(level, r, hitAt, r.big ? 5 : 4); // struck a sprite hull: clients burst it, near or far (no blocks show it)
            }
            return true;
        }
        if (hitAt == null) {
            return false;
        }
        if (r.big) { // a ship's shell bursts on whatever it strikes: a real hull, anyone, the ground
            r.how = body != null ? "STRUCK a real ship" : victim != null ? "struck someone" : farJet ? "struck a far jet" : "burst on blocks (ground or a hull's)";
            if (farJet) {
                CarrierWings.hurtFar(level, hitAt, r.damage);
            } else {
                for (var sub : ShipBlasts.explode(level, hitAt, SHELL_POWER * r.heavyClass, true, AirshipLink.shipBodies(r.shooter), r.heavyClass)) { // a captain's shell spares the ship it was fired from
                    ShipBlasts.hullStruck(level, sub, hitAt);
                }
            }
            end(level, r, hitAt, 3);
            return true;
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
        LevititeFx.add(level, LevititeFx.SPARKS, hitAt.x, hitAt.y, hitAt.z, 1);
        end(level, r, hitAt, 0);
        return true;
    }

    /** A flak round bursts at {@code at}: Big Cannons' flak power on blocks, and its damage on every living thing in reach. */
    private static void burst(ServerLevel level, Round r, Vec3 at) {
        if (level.getChunkSource().getChunkNow(net.minecraft.util.Mth.floor(at.x) >> 4, net.minecraft.util.Mth.floor(at.z) >> 4) != null) { // a blast over unloaded land would load its chunks
            ShipBlasts.explode(level, at, RoundFlight.BURST_POWER, false, AirshipLink.shipBodies(r.shooter)); // its harm to the living is just below
        }
        for (Entity e : level.getEntities((Entity) null, new AABB(at, at).inflate(RoundFlight.BURST_REACH),
                e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator())) {
            double hurt = RoundFlight.burstDamage(r.damage, e.position().distanceTo(at));
            if (hurt > 0) {
                e.hurt(level.damageSources().explosion(null, null), (float) hurt);
            }
        }
        AirThreats.burst(level, at, RoundFlight.BURST_REACH + AIR_SIZE, r.damage); // fighters and missiles in it
        end(level, r, at, 1);
    }

    private static void end(ServerLevel level, Round r, Vec3 at, int kind) {
        ended.computeIfAbsent(level, l -> new ArrayList<>()).add(new float[]{(float) at.x, (float) at.y, (float) at.z, kind, r.id});
    }

    /**
     * Round {@code r} flies from now, and clients are told it, as {@code kind}: {x y z vx vy vz kind id gravity drag life}.
     * Its own flight numbers, so clients fly it on the GPU exactly as {@link RoundFlight#step} does here (client.RoundStreaks).
     */
    private static void tell(ServerLevel level, Round r, float kind) {
        rounds.computeIfAbsent(level, l -> new ArrayList<>()).add(r);
        double[] p = r.r;
        int life = (r.fighter ? RoundFlight.FIGHTER_LIFE : r.life) + 1; // spent after its life's last step
        fired.computeIfAbsent(level, l -> new ArrayList<>()).add(new float[]{(float) p[0], (float) p[1], (float) p[2],
                (float) p[3], (float) p[4], (float) p[5], kind, r.id, (float) r.gravity, (float) r.drag, life});
    }

    /** This tick's rounds fired and ended, to every player within {@link #FAR} of any of them, two messages each. */
    private static void send(ServerLevel level) {
        List<float[]> f = fired.remove(level), e = ended.remove(level);
        if ((f == null || f.isEmpty()) && (e == null || e.isEmpty())) {
            return;
        }
        float[] fRows = rows(f, FIRED_WIDTH), eRows = rows(e, ENDED_WIDTH);
        for (ServerPlayer p : level.players()) {
            if (near(p, fRows, FIRED_WIDTH) || near(p, eRows, ENDED_WIDTH)) {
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

    /**
     * Whether the path from {@code a} to {@code b} needs a world-block trace: false over unloaded land (reading it would
     * load its chunks: far ships' and fighters' rounds) or wholly above every block of the chunks under it (most of an air battle).
     */
    private static boolean worldAlong(ServerLevel level, Vec3 a, Vec3 b) {
        // Every chunk under the path's box, not points along it: a point every 8 blocks skipped a corner it clipped, and
        // the clip loaded that chunk on the server thread (Spark 2026-11-28: a 24 s freeze in Captain Mode, rounds fired far).
        int x0 = net.minecraft.util.Mth.floor(Math.min(a.x, b.x)) >> 4, x1 = net.minecraft.util.Mth.floor(Math.max(a.x, b.x)) >> 4;
        int z0 = net.minecraft.util.Mth.floor(Math.min(a.z, b.z)) >> 4, z1 = net.minecraft.util.Mth.floor(Math.max(a.z, b.z)) >> 4;
        int low = net.minecraft.util.Mth.floor(Math.min(a.y, b.y));
        boolean blocks = false;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z); // ready now: one only queued would still be waited on
                if (chunk == null) {
                    return false;
                }
                int top = chunk.getHighestFilledSectionIndex(); // its highest section with any block, -1 if none
                blocks |= top >= 0 && net.minecraft.core.SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(top)) + 16 > low;
            }
        }
        return blocks;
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
