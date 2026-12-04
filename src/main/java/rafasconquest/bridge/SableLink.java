package rafasconquest.bridge;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import rafasconquest.RafasConquest;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.item.DyeColor;
import rafasconquest.core.SeaLanes;
import rafasconquest.style.ShipHulls;

/**
 * Sails real Sable ships: on the sea lanes near players ({@link SableShips}), and in battles at sea ({@link BattleShips}).
 * Sable is optional: this class never touches its API itself, so nothing of it is loaded unless the mod is installed.
 */
public final class SableLink {
    private static boolean enabled = ModList.get() != null && ModList.get().isLoaded("sable");

    /**
     * A battle ship's orders this tick: formation {@code id}'s ship (of {@code side}) sails for (toX, toZ) at up to
     * {@code speed} blocks a second, bow along its course (or along (faceX, faceZ) once there). {@code hull}: its size (the
     * general's a size up, a unit's the biggest); {@code lashed}: the formations whose
     * ships it is grappled to, which it keeps alongside; {@code hooked}: those its grapple lines are in, which haul it
     * toward its place alongside them; {@code sail}, {@code stripe}: its side's banner dyes (base, first
     * mark), which its sail is woven in.
     */
    public record Helm(int id, int side, double x, double z, double toX, double toZ, double faceX, double faceZ, double speed,
                       rafasconquest.core.SeaLanes.Size hull, java.util.Set<Integer> lashed, java.util.Set<Integer> hooked,
                       int sail, int stripe, java.util.UUID nation, double wind, double air, double toAir,
                       /* an airship of a Line combat fleet (battle.AirStyle): steered flat with a turning circle, not in 3D */ boolean line) {
        /** Whether it is an airship, its keel at {@link #air} now and wanted at {@link #toAir}; NaN: a ship on the sea. */
        boolean airship() {
            return !Double.isNaN(air);
        }
    }

    /**
     * Formation {@code rammer}'s ship drove its bow into formation {@code struck}'s, throwing the soldiers aboard it at
     * (knockX, knockZ) blocks a tick (zero for a head-on blow).
     */
    public record Ram(int rammer, int struck, double knockX, double knockZ) {
    }

    /**
     * A sky craft made real ({@link SkyShips}): its key, where its row is and its velocity (blocks a second), its ship
     * card's hull, its side's sail and stripe dyes, and its air card (for its balloon and guns); a fighter parked on a
     * carrier, that carrier's key (it is built only once its carrier is, on its deck), else null.
     */
    public record Flyer(String key, double x, double y, double z, double vx, double vy, double vz, String hull, int sail, int stripe, String card,
                        @org.jetbrains.annotations.Nullable String parent) {
    }

    /** Each tick: a real craft for each of these, flying as its row does; every other sky craft is taken away. */
    /**
     * A fighter flown real in a sky battle fires a burst of real Big Cannons autocannon rounds (CarrierWings.fire), its
     * bow along its course: at (x, y, z) moving (vx, vy, vz) blocks a second.
     */
    public static void fighterFire(ServerLevel level, double x, double y, double z, double vx, double vy, double vz) {
        if (!enabled) {
            return;
        }
        double horiz = Math.hypot(vx, vz);
        org.joml.Quaterniond bow = new org.joml.Quaterniond().rotationY(Math.atan2(vx, vz)).rotateX(-Math.atan2(vy, Math.max(1e-6, horiz)));
        CarrierWings.fire(level, new org.joml.Vector3d(x, y, z), bow, new net.minecraft.world.phys.Vec3(vx, vy, vz));
    }

    /** A sky battle's missiles made real near players (SkyMissiles): each {.., x, y, z at 2..4}, whether its launcher is real, its mark now. */
    public static void skyMissiles(ServerLevel level, List<double[]> missiles, List<Boolean> real, List<double[]> marks) {
        if (!enabled) {
            return;
        }
        try {
            SkyMissiles.tick(level, missiles, real, marks);
        } catch (LinkageError e) {
            enabled = false;
            RafasConquest.LOGGER.warn("Sable found, but its API doesn't match; no real ships will sail", e);
        }
    }

    public static void flySky(ServerLevel level, List<Flyer> flyers) {
        if (!enabled) {
            return;
        }
        try {
            SkyShips.tick(level, flyers);
        } catch (LinkageError e) {
            enabled = false;
            RafasConquest.LOGGER.warn("Sable found, but its API doesn't match; no real ships will sail", e);
        }
    }


    private SableLink() {
    }

    /** Whether real ships can sail: Sable is installed and its API is the one we know. */
    public static boolean available() {
        return enabled;
    }

    /** Each overworld tick. */
    public static void tick(ServerLevel level) {
        if (!enabled) {
            return;
        }
        try {
            SableShips.tick(level);
            FarBodies.tick(level);
            // Not while a battle that is over still sails its ships: they'd be taken away and rebuilt every 5 s, blinking.
            if (!RecruitsBattle.exists() && level.getGameTime() % 100 == 0) {
                BattleShips.tick(level, "", List.of()); // a battle's ships left from a stopped battle, or a crash, are taken away
            }
        } catch (LinkageError e) {
            enabled = false;
            RafasConquest.LOGGER.warn("Sable found, but its API doesn't match; no real ships will sail", e);
        }
    }

    /**
     * Each tick of a battle: a ship for each of these, sailing as it says; every other battle ship is taken away. Returns
     * the rams this tick between ships not yet grappled.
     */
    public static List<Ram> sailBattle(ServerLevel level, String battle, List<Helm> helms) {
        if (!enabled) {
            return List.of();
        }
        try {
            return BattleShips.tick(level, battle, helms);
        } catch (LinkageError e) {
            enabled = false;
            RafasConquest.LOGGER.warn("Sable found, but its API doesn't match; no real ships will sail", e);
            return List.of();
        }
    }

    /** Each tick of a Gate Block: its doors made ships, hinged and swung ({@link GateDoors}). Without Sable they stay blocks. */
    public static void gate(ServerLevel level, rafasconquest.content.GateBlockEntity gate) {
        if (!enabled) {
            return;
        }
        try {
            GateDoors.tick(level, gate);
        } catch (LinkageError e) {
            enabled = false;
            RafasConquest.LOGGER.warn("Sable found, but its API doesn't match; gate doors stay blocks", e);
        }
    }

    /** A Gate Block's new door boxes; says what was done. */
    public static String saveGate(rafasconquest.content.GateBlockEntity gate, @org.jetbrains.annotations.Nullable int[] left,
                                  @org.jetbrains.annotations.Nullable int[] right) {
        if (enabled) {
            try {
                return GateDoors.save(gate, left, right);
            } catch (LinkageError e) {
                enabled = false;
            }
        }
        gate.setBoxes(left, right);
        return "Gate doors saved (without Sable they stay blocks)";
    }

    /**
     * A blow of {@code amount} to the block at {@code pos}: if it is part of a gate door, the door takes it (and is gone at
     * 0 hit points) and true is returned, for the block not to be broken.
     */
    public static boolean hitDoor(ServerLevel level, net.minecraft.core.BlockPos pos, double amount) {
        if (!enabled) {
            return false;
        }
        try {
            return GateDoors.hit(level, pos, amount);
        } catch (LinkageError e) {
            return false;
        }
    }

    /** A door battered to nothing: its ship, if it has one, is gone. */
    public static void smashDoor(ServerLevel level, rafasconquest.content.GateBlockEntity.Door door) {
        if (!enabled) {
            return;
        }
        try {
            GateDoors.smash(level, door);
        } catch (LinkageError e) {
            // no Sable API: the door is plain blocks, knocked out by the gate itself
        }
    }

    /** Whether the block at {@code pos} is part of a gate door (which can't be mined). */
    public static boolean isDoor(ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (!enabled) {
            return false;
        }
        try {
            return GateDoors.doorAt(level, pos) != null;
        } catch (LinkageError e) {
            return false;
        }
    }

    /** Where formation {@code id}'s battle ship is, which way its bow points and its deck's height: {x, z, dirX, dirZ, deckY}; null with none sailing. */
    @org.jetbrains.annotations.Nullable
    /** The formation whose battle ship is Sable body {@code body}; -1 for none. */
    public static int shipIdOf(@org.jetbrains.annotations.Nullable java.util.UUID body) {
        if (!enabled || body == null) {
            return -1;
        }
        try {
            return BattleShips.shipIdOf(body);
        } catch (LinkageError e) {
            return -1;
        }
    }

    /** Where formation {@code id}'s battle ship's middle is now; null with none built. */
    @org.jetbrains.annotations.Nullable
    public static net.minecraft.world.phys.Vec3 shipMiddle(int id) {
        if (!enabled) {
            return null;
        }
        try {
            return BattleShips.middle(id);
        } catch (LinkageError e) {
            return null;
        }
    }

    /** Whether formation {@code id}'s battle ship has a player at its helm. */
    public static boolean pilotedShip(int id) {
        if (!enabled) {
            return false;
        }
        try {
            return BattleShips.piloted(id);
        } catch (LinkageError e) {
            return false;
        }
    }

    public static double[] shipAt(int id) {
        if (!enabled) {
            return null;
        }
        try {
            return BattleShips.where(id);
        } catch (LinkageError e) {
            return null;
        }
    }

    /**
     * Whether formation {@code id}'s battle ship is built, even this very tick: {@link #shipAt} has a ship just built only
     * from the tick after, so judged by that alone it lost its slack and was taken away at once (the user's Anterres, 2026-12-02).
     */
    public static boolean shipBuilt(int id) {
        if (!enabled) {
            return false;
        }
        try {
            return BattleShips.built(id);
        } catch (LinkageError e) {
            return false;
        }
    }

    /** Whether formation {@code id}'s battle ship is built, its body live, and has stood a moment ({@link BattleShips#settled}): its crew may come aboard. */
    public static boolean shipSettled(int id, long now) {
        if (!enabled) {
            return false;
        }
        try {
            return BattleShips.settled(id, now);
        } catch (LinkageError e) {
            return false;
        }
    }

    /** Formation {@code id}'s battle ship's Sable id, the same on its clients; null with none sailing. */
    @org.jetbrains.annotations.Nullable
    public static java.util.UUID shipUuid(int id) {
        if (!enabled) {
            return null;
        }
        try {
            return BattleShips.id(id);
        } catch (LinkageError e) {
            return null;
        }
    }

    /** Whether Sable ship {@code sub} (a ServerSubLevel, typed loosely so this class loads without Sable) is a battle's. */
    public static boolean battleShip(Object sub) {
        return enabled && BattleShips.battleShip((dev.ryanhcode.sable.sublevel.ServerSubLevel) sub);
    }

    /**
     * Whether {@code e} stands on (or last stood on) a Sable ship.
     * shortcut: an engine that once rode a ship counts as on one after, so ashore it collides as plain Minecraft does;
     * check distance to that ship if engines landed off ships should get Siegeworks' terrain collision back.
     */
    public static boolean onShip(net.minecraft.world.entity.Entity e) {
        if (!enabled) {
            return false;
        }
        try {
            return dev.ryanhcode.sable.Sable.HELPER.getTrackingSubLevel(e) != null
                    || dev.ryanhcode.sable.Sable.HELPER.getLastTrackingSubLevel(e) != null;
        } catch (LinkageError err) {
            return false;
        }
    }

    /**
     * Whether {@code e} stands within a ship's world box. Unlike {@link #onShip} it holds on a client from an entity's
     * first tick: Sable tracks an entity as aboard only once it has stood there, and an entity's tags aren't sent.
     */
    public static boolean overShip(net.minecraft.world.entity.Entity e) {
        if (!enabled) {
            return false;
        }
        try {
            dev.ryanhcode.sable.api.sublevel.SubLevelContainer container =
                    dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(e.level());
            if (container == null) {
                return false;
            }
            for (dev.ryanhcode.sable.sublevel.SubLevel sub : container.getAllSubLevels()) {
                var box = sub.boundingBox();
                if (!sub.isRemoved() && e.getX() >= box.minX() && e.getX() <= box.maxX() && e.getZ() >= box.minZ() && e.getZ() <= box.maxZ()
                        && e.getY() >= box.minY() - 2 && e.getY() <= box.maxY() + 2) {
                    return true;
                }
            }
            return false;
        } catch (LinkageError err) {
            return false;
        }
    }

    /**
     * Where {@code at} lies in the world: a point in a ship's plot (Sable's far-off home for a ship's blocks) as that ship
     * lies now; any other point is {@code at} itself, the same object.
     */
    /**
     * A round fired at {@code at} moving {@code v} (blocks a tick), as it lies in the world: out of a ship's plot if it was
     * fired there (turned as the ship is, with the ship's way on), else as it is. {pos, velocity}, and the ship whose plot
     * it was fired in (its own guns never hit it), or null.
     */
    /** The Sable body whose plot holds block {@code pos}, or null (the world's own, or Sable away). */
    @org.jetbrains.annotations.Nullable
    public static java.util.UUID bodyAt(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        if (!enabled) {
            return null;
        }
        try {
            return dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos) instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel sub
                    ? sub.getUniqueId() : null;
        } catch (LinkageError err) {
            return null;
        }
    }

    public static Object[] roundOut(net.minecraft.world.level.Level level, net.minecraft.world.phys.Vec3 at, net.minecraft.world.phys.Vec3 v) {
        if (!enabled) {
            return new Object[]{at, v, null};
        }
        try {
            if (!(dev.ryanhcode.sable.Sable.HELPER.getContaining(level, at) instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel sub)) {
                return new Object[]{at, v, null};
            }
            var pose = sub.logicalPose();
            org.joml.Vector3d turned = new org.joml.Quaterniond(pose.orientation()).transform(new org.joml.Vector3d(v.x, v.y, v.z));
            var handle = dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(sub);
            if (handle != null && handle.isValid()) {
                turned.add(handle.getLinearVelocity(new org.joml.Vector3d()).mul(1 / 20.0));
            }
            return new Object[]{pose.transformPosition(at), new net.minecraft.world.phys.Vec3(turned.x, turned.y, turned.z), sub.getUniqueId()};
        } catch (LinkageError err) {
            return new Object[]{at, v, null};
        }
    }

    /**
     * {@code ctx} traced through {@code level}'s own blocks only. Sable's clip otherwise also traces every ship the path
     * crosses (and, from inside a plot, the world and every ship again): AutoRounds traces ships itself (clipShips).
     */
    public static net.minecraft.world.phys.BlockHitResult plainClip(net.minecraft.world.level.Level level, net.minecraft.world.level.ClipContext ctx) {
        if (enabled) {
            try {
                ((dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension) (Object) ctx).sable$setDoNotProject(true);
            } catch (LinkageError err) {
                // traced the projected way
            }
        }
        return level.clip(ctx);
    }

    /** Ship body {@code sub}'s plot blocks as a ball in the world: {x, y, z, radius}. */
    private static double[] ball(dev.ryanhcode.sable.sublevel.ServerSubLevel sub) {
        var pb = sub.getPlot().getBoundingBox();
        double dx = pb.maxX() + 1.0 - pb.minX(), dy = pb.maxY() + 1.0 - pb.minY(), dz = pb.maxZ() + 1.0 - pb.minZ();
        net.minecraft.world.phys.Vec3 mid = sub.logicalPose().transformPosition(
                new net.minecraft.world.phys.Vec3(pb.minX() + dx / 2, pb.minY() + dy / 2, pb.minZ() + dz / 2));
        return new double[]{mid.x, mid.y, mid.z, Math.sqrt(dx * dx + dy * dy + dz * dz) / 2};
    }

    /** This tick's ship balls (markBodies), so a round near ships doesn't work out every body's again (close fighting: most rounds). */
    private static final java.util.IdentityHashMap<Object, double[]> BALLS = new java.util.IdentityHashMap<>();
    private static long ballsTick = Long.MIN_VALUE;

    /** Marks every ship body (hulls, turrets, fighters, missiles) in {@code cells}. */
    public static void markBodies(net.minecraft.server.level.ServerLevel level, rafasconquest.battle.RoundFlight.Cells cells) {
        if (!enabled) {
            return;
        }
        try {
            var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
            if (container == null) {
                return;
            }
            BALLS.clear();
            for (var each : container.getAllSubLevels()) {
                if (each instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel sub && !sub.isRemoved()) {
                    double[] b = ball(sub);
                    cells.mark(b[0], b[1], b[2], b[3]);
                    BALLS.put(sub, b);
                }
            }
            ballsTick = level.getGameTime();
        } catch (LinkageError err) {
            // no ships to mark
        }
    }

    /**
     * The first ship block a straight flight from {@code from} to {@code to} (world points) meets, ship {@code skip}'s
     * bodies (AirshipLink.shipBodies) aside: {its plot's block pos, the world point, the ship's body}; null if none.
     */
    @org.jetbrains.annotations.Nullable
    public static Object[] clipShips(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to,
                                     @org.jetbrains.annotations.Nullable java.util.UUID skip) {
        if (!enabled) {
            return null;
        }
        try {
            var container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
            if (container == null) {
                return null;
            }
            Object[] best = null;
            double bestD = Double.MAX_VALUE;
            java.util.Set<java.util.UUID> own = AirshipLink.shipBodies(skip); // its hull, turrets and missiles alike
            for (var each : container.getAllSubLevels()) {
                if (!(each instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel sub) || sub.isRemoved() || own.contains(sub.getUniqueId())) {
                    continue;
                }
                double[] ball = ballsTick == level.getGameTime() ? BALLS.get(sub) : null;
                if (ball == null) {
                    ball = ball(sub); // a body come since this tick's balls (markBodies) were worked out
                }
                double reach = ball[3] + from.distanceTo(to); // its blocks out of the flight's reach
                if (from.distanceToSqr(ball[0], ball[1], ball[2]) > reach * reach) {
                    continue;
                }
                var pose = sub.logicalPose();
                net.minecraft.world.phys.Vec3 a = pose.transformPositionInverse(from), b = pose.transformPositionInverse(to);
                // Trace only inside the ship's own blocks: past them lie unloaded plot chunks, and reading those loads them
                // on the server thread (12.9 s of a two-minute air battle on 2026-11-26).
                var pb = sub.getPlot().getBoundingBox();
                var box = new net.minecraft.world.phys.AABB(pb.minX(), pb.minY(), pb.minZ(), pb.maxX() + 1, pb.maxY() + 1, pb.maxZ() + 1);
                net.minecraft.world.phys.Vec3 in = box.contains(a) ? a : box.clip(a, b).orElse(null);
                if (in == null) {
                    continue;
                }
                net.minecraft.world.phys.Vec3 out = box.contains(b) ? b : box.clip(b, a).orElse(b);
                net.minecraft.world.phys.BlockHitResult hit = plainClip(level, new net.minecraft.world.level.ClipContext(in, out,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
                        net.minecraft.world.phys.shapes.CollisionContext.empty()));
                if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                    double d = hit.getLocation().distanceToSqr(a);
                    if (d < bestD) {
                        bestD = d;
                        best = new Object[]{hit.getBlockPos(), pose.transformPosition(hit.getLocation()), sub.getUniqueId()};
                    }
                }
            }
            return best;
        } catch (LinkageError err) {
            return null;
        }
    }

    public static net.minecraft.world.phys.Vec3 outOfPlot(net.minecraft.world.level.Level level, net.minecraft.world.phys.Vec3 at) {
        if (!enabled) {
            return at;
        }
        try {
            dev.ryanhcode.sable.sublevel.SubLevel sub = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, at);
            return sub == null ? at : sub.logicalPose().transformPosition(at);
        } catch (LinkageError err) {
            return at;
        }
    }

    /** How the ship whose plot holds {@code pos} is turned now (its logical pose); null on land. */
    @org.jetbrains.annotations.Nullable
    public static org.joml.Quaterniond turnAt(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        if (!enabled) {
            return null;
        }
        try {
            dev.ryanhcode.sable.sublevel.SubLevel sub = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos);
            return sub == null || sub.isRemoved() ? null : new org.joml.Quaterniond(sub.logicalPose().orientation());
        } catch (LinkageError err) {
            return null;
        }
    }

    /** How fast the ship whose plot holds {@code pos} moves, blocks a tick; null on land. */
    @org.jetbrains.annotations.Nullable
    public static org.joml.Vector3d velocityAt(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        if (!enabled) {
            return null;
        }
        try {
            if (!(dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos) instanceof dev.ryanhcode.sable.sublevel.ServerSubLevel sub)
                    || sub.isRemoved()) {
                return null;
            }
            dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle body = dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(sub);
            return body == null || !body.isValid() ? null : body.getLinearVelocity(new org.joml.Vector3d()).div(20); // Sable's is a second's
        } catch (LinkageError err) {
            return null;
        }
    }

    /** A spot on formation {@code id}'s deck in the world, {right, back} of its hull's middle: {x, y, z}; null with none sailing. */
    @org.jetbrains.annotations.Nullable
    public static double[] onDeck(int id, double right, double back) {
        if (!enabled) {
            return null;
        }
        try {
            return BattleShips.onDeck(id, right, back);
        } catch (LinkageError e) {
            return null;
        }
    }

    /**
     * A sky battle craft's blocks: as {@link SkyShips} builds the real one near players, and as the client draws it
     * (instanced) further off. Its card's hull and balloon in its side's dyes, and its guns as blocks only (a battle's
     * craft aren't crewed): a broadside's all, any other its Big Cannons. Empty if its card has no hull.
     */
    public static List<ShipHulls.Part> skyCraft(rafasconquest.battle.AirCard card, DyeColor sail, DyeColor stripe) {
        SeaLanes.Size size = SeaLanes.Size.byId(card.hull);
        if (size == null) {
            return List.of();
        }
        if (card.kind == rafasconquest.battle.AirCard.Kind.FIGHTER) {
            return rafasconquest.style.FighterHull.of(sail, stripe);
        }
        List<rafasconquest.battle.AirGuns.Gun> guns = rafasconquest.battle.AirGuns.of(card);
        if (card.style.isEmpty()) {
            guns = guns.stream().filter(rafasconquest.battle.AirGuns.Gun::big).toList();
        }
        List<rafasconquest.battle.AirGuns.Turret> turrets = rafasconquest.battle.AirGuns.turrets(card);
        List<ShipHulls.Part> parts = new java.util.ArrayList<>(outfit(size, guns, turrets, card.balloon, sail, stripe));
        turrets.forEach(t -> parts.addAll(turret(t))); // a battle's craft's turrets stand fast, part of it
        boolean handBuilt = ShipHulls.handBuilt(card.hull);
        List<ShipHulls.Part> laid = card.kind == rafasconquest.battle.AirCard.Kind.CARRIER && !handBuilt
                ? new java.util.ArrayList<>(rafasconquest.style.CarrierDeck.lay(parts)) : parts;
        ShipHulls.dressRacks(laid, size, Integer.MAX_VALUE);
        if (rafasconquest.style.AirBalloons.style(card.balloon) == rafasconquest.style.AirBalloons.Style.LEVITITE) {
            encase(laid, sail);
        }
        return ShipHulls.handBuilt(card.hull) ? laid : refit(laid, card.bigCalibre); // a builder's guns are the calibre built
    }

    /**
     * A levitite gunship's armour (the user's, 2026-11-25): every wooden hull block on its outside (a face open to air)
     * made Ship Armor in its nation's colour {@code colour} (iron where that block isn't registered); its guns, glass, rails
     * and side-colour wool stay as they are. Then its HighFleet thrusters ({@link #thrusters}).
     */
    public static void encase(List<ShipHulls.Part> parts, DyeColor colour) {
        // A Levitite ship is flown from the green Levitite Helm: a made hull's red one swapped for it (the user's, 2026-11-28).
        // By id, as armour() does: unit tests have no mod blocks registered.
        var red = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(rafasconquest.RafasConquest.MOD_ID, "helm");
        net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(rafasconquest.RafasConquest.MOD_ID, "levitite_helm")).ifPresent(green ->
                parts.replaceAll(p -> red.equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.state().getBlock()))
                        ? new ShipHulls.Part(p.x(), p.y(), p.z(), green.withPropertiesOf(p.state())) : p));
        armour(parts, colour);
        thrusters(parts);
    }

    /**
     * A levitite hull's thrusters (the user's layout, 2026-11-26), measured off the hull so every size gets its own:
     * four clusters under it beside the keel at its fore and aft quarters, firing down (one block on a small hull, two
     * across on a medium one, 2×2 on a large one); a pair on each side near the bow and near the stern, firing outward
     * (two along on a large hull); and a pair at the stern tip firing aft and at the bow tip firing ahead (two pairs on
     * a large hull). Each takes the place of what stood there. None without the Thruster block (unregistered).
     */
    static void thrusters(List<ShipHulls.Part> parts) {
        var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(rafasconquest.RafasConquest.MOD_ID, "thruster"));
        if (block.isEmpty() || !(block.get() instanceof rafasconquest.content.ThrusterBlock)
                || parts.stream().anyMatch(p -> p.state().is(block.get()))) {
            return; // a hand-built hull's builder placed its own
        }
        final int row = 2; // the side wall's row the side and end thrusters sit in
        Set<Long> at = new HashSet<>();
        int half = 0, bow = 0, stern = 0;
        for (ShipHulls.Part p : parts) {
            at.add(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z()));
            if (p.y() == row) {
                half = Math.max(half, Math.abs(p.x()));
                if (p.x() == 0) {
                    bow = Math.max(bow, p.z());
                    stern = Math.min(stern, p.z());
                }
            }
        }
        int flat = 0; // how far fore and aft the hull keeps its full width
        while (flat + 1 <= Math.min(bow, -stern)
                && at.contains(net.minecraft.core.BlockPos.asLong(half, row, flat + 1)) && at.contains(net.minecraft.core.BlockPos.asLong(-half, row, flat + 1))
                && at.contains(net.minecraft.core.BlockPos.asLong(half, row, -flat - 1)) && at.contains(net.minecraft.core.BlockPos.asLong(-half, row, -flat - 1))) {
            flat++;
        }
        if (half < 3 || flat < 4) {
            return; // no hull to speak of
        }
        boolean large = half > 11, medium = half > 8;
        var facing = rafasconquest.content.ThrusterBlock.FACING;
        var state = block.get().defaultBlockState();
        java.util.Map<Long, ShipHulls.Part> fitted = new java.util.LinkedHashMap<>();
        java.util.function.BiConsumer<int[], net.minecraft.core.Direction> fit = (p, d) ->
                fitted.put(net.minecraft.core.BlockPos.asLong(p[0], p[1], p[2]), new ShipHulls.Part(p[0], p[1], p[2], state.setValue(facing, d)));
        int quarter = (int) Math.round(flat * 0.53), out = (half + 2) / 2;
        for (int sx : new int[]{1, -1}) {
            for (int sz : new int[]{1, -1}) {
                // Under it, level with the keel's cores (y -1), firing down.
                for (int dx = 0; dx < (medium ? 2 : 1); dx++) {
                    for (int dz = 0; dz < (large ? 2 : 1); dz++) {
                        int x = medium && !large ? out - dx : out + dx;
                        fit.accept(new int[]{sx * x, -1, sz * (quarter + dz)}, net.minecraft.core.Direction.DOWN);
                    }
                }
                // In its side wall near the bow or stern, firing outward.
                for (int dz = 0; dz < (large ? 2 : 1); dz++) {
                    fit.accept(new int[]{sx * half, row, sz * (flat - 2 - dz)}, sx > 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST);
                }
            }
        }
        // At the bow tip firing ahead (+z) and the stern tip firing aft: beside the tip block, then one further back on a large hull.
        for (int[] end : new int[][]{{bow, 1}, {stern, -1}}) {
            for (int k = 1; k <= (large ? 2 : 1); k++) {
                for (int sx : new int[]{k, -k}) {
                    fit.accept(new int[]{sx, row, end[0] - end[1] * k}, end[1] > 0 ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH);
                }
            }
        }
        parts.removeIf(p -> fitted.containsKey(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z())));
        parts.addAll(fitted.values());
    }

    private static void armour(List<ShipHulls.Part> parts, DyeColor colour) {
        Set<Long> at = new HashSet<>();
        parts.forEach(p -> at.add(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z())));
        // By id, not ConquestContent's holder: unit tests have no mod blocks registered, and get iron.
        var iron = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation
                        .fromNamespaceAndPath(rafasconquest.RafasConquest.MOD_ID, colour.getName() + "_ship_armor_block"))
                .orElse(net.minecraft.world.level.block.Blocks.IRON_BLOCK).defaultBlockState();
        // A hull armoured by its builder keeps its own: only its yellow Ship Armor is the nation's (the user's, 2026-11-27).
        boolean builder = parts.stream().anyMatch(p -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.state().getBlock()).getPath().contains("_ship_armor_"));
        parts.replaceAll(p -> {
            var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.state().getBlock());
            String id = key.getPath();
            int armour = id.indexOf("_ship_armor_");
            if (builder) {
                if (!id.startsWith("yellow_ship_armor_") || !key.getNamespace().equals(rafasconquest.RafasConquest.MOD_ID)) {
                    return p;
                }
                // A builder's yellow Ship Armor, any shape, made its nation's colour.
                var own = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation
                        .fromNamespaceAndPath(rafasconquest.RafasConquest.MOD_ID, colour.getName() + id.substring(armour)));
                return own.isEmpty() ? p : new ShipHulls.Part(p.x(), p.y(), p.z(), own.get().withPropertiesOf(p.state()));
            }
            boolean wood = id.endsWith("_planks") || id.endsWith("_log"); // by name, not tag: tags aren't bound in unit tests
            if (!wood) {
                return p;
            }
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                if (!at.contains(net.minecraft.core.BlockPos.asLong(p.x() + d.getStepX(), p.y() + d.getStepY(), p.z() + d.getStepZ()))) {
                    return new ShipHulls.Part(p.x(), p.y(), p.z(), iron);
                }
            }
            return p;
        });
    }

    /**
     * Its Big Cannons made {@code calibre} (the user's mapping): a heavy gun's chamber Big Cannons' built-up one, a
     * super-heavy's the thick one, and their barrels built-up; medium and light stay as they are.
     */
    public static List<ShipHulls.Part> refit(List<ShipHulls.Part> parts, rafasconquest.battle.Calibre calibre) {
        if (calibre != rafasconquest.battle.Calibre.HEAVY && calibre != rafasconquest.battle.Calibre.SUPER_HEAVY) {
            return parts;
        }
        String chamber = calibre == rafasconquest.battle.Calibre.HEAVY ? "built_up_steel_cannon_chamber" : "thick_steel_cannon_chamber";
        List<ShipHulls.Part> out = new java.util.ArrayList<>(parts.size());
        for (ShipHulls.Part p : parts) {
            var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.state().getBlock());
            String to = !"createbigcannons".equals(key.getNamespace()) ? null
                    : key.getPath().equals("steel_cannon_chamber") ? chamber
                    : key.getPath().equals("steel_cannon_barrel") ? "built_up_steel_cannon_barrel" : null;
            var swap = to == null ? java.util.Optional.<net.minecraft.world.level.block.Block>empty()
                    : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createbigcannons", to));
            if (swap.isEmpty()) {
                out.add(p);
                continue;
            }
            var state = swap.get().defaultBlockState();
            var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
            if (p.state().hasProperty(facing) && state.hasProperty(facing)) {
                state = state.setValue(facing, p.state().getValue(facing));
            }
            out.add(new ShipHulls.Part(p.x(), p.y(), p.z(), state));
        }
        return out;
    }

    /**
     * An airship as built:its sea hull unmasted and unoared ({@link #unmasted}), each of {@code guns} as a Big Cannon's
     * blocks in place of what stood there, and its balloon in {@code balloon} style, {@code sail} with a {@code stripe}
     * band, its chains clear of the guns.
     */
    /**
     * A battle airship's every block as its far copy shows it, in its own frame: hull, balloon or levitite case, deck guns
     * and turrets at rest, a builder's racks, a carrier's deck and its {@code parked} fighters. Clients draw its sprite from
     * it, and the server finds its gun cells in it, so the two agree.
     */
    public static java.util.ArrayList<ShipHulls.Part> farAirship(SeaLanes.Size size, int sail, int stripe, boolean riding, int parked) {
        rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(size.id);
        List<rafasconquest.battle.AirGuns.Gun> guns = card == null ? List.of()
                : rafasconquest.battle.AirGuns.of(card).stream().filter(g -> g.big() || !card.style.isEmpty()).toList();
        List<rafasconquest.battle.AirGuns.Turret> turrets = card == null ? List.of() : rafasconquest.battle.AirGuns.turrets(card);
        boolean levitite = card != null && card.levitite();
        net.minecraft.world.item.DyeColor sailDye = net.minecraft.world.item.DyeColor.byId(sail), stripeDye = net.minecraft.world.item.DyeColor.byId(stripe);
        java.util.ArrayList<ShipHulls.Part> parts = new java.util.ArrayList<>(outfit(size, guns, turrets,
                levitite ? "levitite" : riding ? "riding" : "hanging", sailDye, stripeDye));
        turrets.forEach(t -> parts.addAll(turret(t))); // shortcut: far off, turrets stay at rest; turn them as deck guns are if missed
        boolean handBuilt = card != null && ShipHulls.handBuilt(card.hull); // its deck, missiles and jets its builder's
        if (handBuilt) {
            // shortcut: the server sends a carrier's parked count only; another ship's jets show till it is near.
            ShipHulls.dressRacks(parts, size, card.kind == rafasconquest.battle.AirCard.Kind.CARRIER ? parked : Integer.MAX_VALUE);
        }
        if (card != null && card.kind == rafasconquest.battle.AirCard.Kind.CARRIER && !handBuilt) { // as the real one is built (BattleShips)
            List<ShipHulls.Part> laid = rafasconquest.style.CarrierDeck.lay(parts);
            parts.clear();
            parts.addAll(laid);
        }
        if (levitite) {
            encase(parts, sailDye);
        }
        if (card != null && card.kind == rafasconquest.battle.AirCard.Kind.CARRIER && !handBuilt) {
            // Its fighters still parked on its deck, as the real one's are, not iron cased (the user's, 2026-11-26): the
            // server's count (FormationSnapshot.Ship.parked), so those launched are gone from it.
            rafasconquest.style.CarrierDeck.fighters(parked, sailDye, stripeDye).forEach(parts::addAll);
        }
        return parts;
    }

    public static List<ShipHulls.Part> outfit(SeaLanes.Size size, List<rafasconquest.battle.AirGuns.Gun> guns, String balloon,
                                       DyeColor sail, DyeColor stripe) {
        return outfit(size, guns, List.of(), balloon, sail, stripe);
    }

    /** As above, with a barbette of the hull's under each raised turret of {@code turrets} (the turrets themselves are {@link #turret}). */
    public static List<ShipHulls.Part> outfit(SeaLanes.Size size, List<rafasconquest.battle.AirGuns.Gun> guns,
                                       List<rafasconquest.battle.AirGuns.Turret> turrets, String balloon, DyeColor sail, DyeColor stripe) {
        List<ShipHulls.Part> cannons = new java.util.ArrayList<>();
        for (rafasconquest.battle.AirGuns.Turret t : turrets) {
            int w = t.halfWidth(), d = rafasconquest.battle.AirGuns.Turret.DEPTH;
            for (int y = ShipHulls.DECK + 1; y <= ShipHulls.DECK + t.raise(); y++) {
                for (int x = -w; x <= w; x++) {
                    for (int z = t.z() - d; z <= t.z() + d; z++) {
                        cannons.add(new ShipHulls.Part(x, y, z, net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState()));
                    }
                }
            }
        }
        Set<Long> gunsAt = new HashSet<>();
        Set<Long> gallery = new HashSet<>();
        for (rafasconquest.battle.AirGuns.Gun gun : guns) {
            net.minecraft.core.Direction along = gun.facing() == rafasconquest.battle.AirGuns.Facing.BOW ? net.minecraft.core.Direction.SOUTH
                    : gun.x() > 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST;
            int y = ShipHulls.DECK + 1 + gun.up();
            cannons.addAll(gun.big() ? CannonLink.bigCannon(gun.x(), y, gun.z(), along) : CannonLink.autocannon(gun.x(), y, gun.z(), along));
            gunsAt.add(net.minecraft.core.BlockPos.asLong(gun.x(), 0, gun.z()));
            if (gun.up() > 0) {
                // The raised deck under it: from its mount inboard, half a gun's gap fore and aft, so the gallery runs unbroken.
                int in = -Integer.signum(gun.x()), half = rafasconquest.battle.AirGuns.BROADSIDE_GAP / 2;
                for (int i = 0; i < rafasconquest.battle.AirGuns.GALLERY; i++) {
                    for (int dz = -half; dz <= half; dz++) {
                        gallery.add(net.minecraft.core.BlockPos.asLong(gun.x() + in * i, y - 1, gun.z() + dz));
                    }
                }
            }
        }
        if (!cannons.isEmpty()) { // no Big Cannons installed: no guns, and no deck for them
            for (long g : gallery) {
                cannons.add(new ShipHulls.Part(net.minecraft.core.BlockPos.getX(g), net.minecraft.core.BlockPos.getY(g), net.minecraft.core.BlockPos.getZ(g),
                        net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()));
            }
            cannons.addAll(galleryWalls(gallery));
        }
        Set<Long> taken = new HashSet<>();
        cannons.forEach(p -> taken.add(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z())));
        List<ShipHulls.Part> parts = new java.util.ArrayList<>(unmasted(ShipHulls.battle(size, sail, stripe)).stream()
                .filter(p -> !taken.contains(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z()))).toList());
        parts.addAll(cannons);
        if (ShipHulls.handBuilt(size.id)) {
            return parts; // its builder's hull as built: no balloon or levitite keel strip added (flight doesn't need it: Airships flies it)
        }
        parts.addAll(rafasconquest.style.AirBalloons.of(rafasconquest.style.AirBalloons.style(balloon), size.length, size.width,
                wool(sail), wool(stripe), gunsAt));
        return parts;
    }

    /**
     * Under each raised gallery's inboard edge, a plank wall from the main deck up to it (so it is one body with the hull,
     * not left floating for Sable to split off), and at the aft end of each run, oak stairs inboard of the wall rising
     * toward the bow to the gallery's height, for its crews to climb (the user's, 2026-11-25).
     */
    static List<ShipHulls.Part> galleryWalls(Set<Long> gallery) {
        var planks = net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState();
        var stair = net.minecraft.world.level.block.Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(net.minecraft.world.level.block.StairBlock.FACING, net.minecraft.core.Direction.SOUTH);
        List<ShipHulls.Part> parts = new java.util.ArrayList<>();
        java.util.TreeSet<Long> edge = new java.util.TreeSet<>(); // (x, y, z) of the gallery's inboard edge
        for (long g : gallery) {
            int x = net.minecraft.core.BlockPos.getX(g), y = net.minecraft.core.BlockPos.getY(g), z = net.minecraft.core.BlockPos.getZ(g);
            int in = -Integer.signum(x);
            if (!gallery.contains(net.minecraft.core.BlockPos.asLong(x + in, y, z))) {
                edge.add(g);
                for (int wy = ShipHulls.DECK + 1; wy < y; wy++) {
                    parts.add(new ShipHulls.Part(x, wy, z, planks));
                }
            }
        }
        for (long g : edge) {
            int x = net.minecraft.core.BlockPos.getX(g), y = net.minecraft.core.BlockPos.getY(g), z = net.minecraft.core.BlockPos.getZ(g);
            if (edge.contains(net.minecraft.core.BlockPos.asLong(x, y, z - 1))) {
                continue; // not a run's aft end
            }
            int sx = x - Integer.signum(x); // inboard of the wall
            for (int k = 0; ShipHulls.DECK + 1 + k <= y; k++) { // the top step level with the gallery, beside it
                for (int under = ShipHulls.DECK + 1; under < ShipHulls.DECK + 1 + k; under++) {
                    parts.add(new ShipHulls.Part(sx, under, z + k, planks));
                }
                parts.add(new ShipHulls.Part(sx, ShipHulls.DECK + 1 + k, z + k, stair));
            }
        }
        return parts;
    }

    /**
     * Turret {@code t}'s blocks, in its hull's frame (built with it, then made a body of its own, {@link AirTurrets}): a
     * plank floor on the deck (or its barbette), iron walls two high down its sides and across its front, open at the back
     * for its crew, and its guns on it pointing its way, their muzzles over the front wall.
     */
    public static List<ShipHulls.Part> turret(rafasconquest.battle.AirGuns.Turret t) {
        int floor = ShipHulls.DECK + 1 + t.raise(), w = t.halfWidth(), d = rafasconquest.battle.AirGuns.Turret.DEPTH;
        int front = t.facing() == rafasconquest.battle.AirGuns.Facing.AFT ? -1 : 1;
        net.minecraft.core.Direction along = front > 0 ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH;
        List<ShipHulls.Part> parts = new java.util.ArrayList<>();
        var planks = net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS.defaultBlockState();
        var iron = net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState();
        for (int x = -w; x <= w; x++) {
            for (int dz = -d; dz <= d; dz++) {
                parts.add(new ShipHulls.Part(x, floor, t.z() + dz, planks));
                if (Math.abs(x) == w || dz == front * d) {
                    for (int y = floor + 1; y <= floor + 2; y++) {
                        parts.add(new ShipHulls.Part(x, y, t.z() + dz, iron));
                    }
                }
            }
        }
        for (int x : t.gunXs()) {
            parts.addAll(t.auto() ? CannonLink.autocannon(x, floor + 1, t.z(), along) : CannonLink.bigCannon(x, floor + 1, t.z(), along));
        }
        return parts;
    }

    private static net.minecraft.world.level.block.state.BlockState wool(DyeColor dye) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.withDefaultNamespace(dye.getName() + "_wool")).defaultBlockState();
    }

    /** A sea hull made an airship's: no sails, and no mast (its logs standing on the deck); the sea ships keep theirs. */
    public static java.util.List<ShipHulls.Part> unmasted(java.util.List<ShipHulls.Part> hull) {
        return hull.stream().filter(p -> !(p.state().getBlock() instanceof rafasconquest.content.SailBlock)
                        && !(p.y() > ShipHulls.DECK && p.state().is(net.minecraft.world.level.block.Blocks.SPRUCE_LOG))
                        // Big Cannons only: a made gunship hull's gunners' markers go with its Medium Cannons.
                        && !p.state().is(rafasconquest.content.ConquestContent.MARKER.get()))
                // No oars either (the user's rule, 2026-11-25), nor Medium Cannons: the side planked where each stood.
                .map(p -> p.state().getBlock() instanceof rafasconquest.content.OarBlock || ShipHulls.gunOf(p.state()) != null
                        ? new ShipHulls.Part(p.x(), p.y(), p.z(), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState()) : p)
                .toList();
    }

}
