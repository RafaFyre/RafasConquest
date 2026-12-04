package rafasconquest.bridge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import rafasconquest.RafasConquest;

/**
 * Aims and fires Create Big Cannons' Cannon Mounts, on land or on a Sable ship ({@link CannonMounts} does the work).
 * Big Cannons is optional: this class never touches its API itself, so nothing of it is loaded unless the mod is installed.
 * Angles are the mount's own: yaw in degrees as the ship lies (0..360), pitch in degrees up from level.
 */
public final class CannonLink {
    private static boolean enabled = ModList.get() != null && ModList.get().isLoaded("createbigcannons");

    /**
     * A mount with its cannon assembled: where it is (in the world, off any ship's plot), how it is laid, and its shot's
     * flight, blocks a tick (speed 0 when unloaded; gravity, drag and whether it grows with speed², as Big Cannons flies
     * the loaded shell), and whether it is an autocannon.
     */
    public record Gun(Vec3 at, float yaw, float pitch, double speed, double gravity, double drag, boolean quadratic, boolean auto) {
    }

    private CannonLink() {
    }

    /** Whether Big Cannons is installed and its API is the one we know. */
    public static boolean available() {
        return enabled;
    }

    /** The calibre class of the cannon on the mount at {@code pos}, from its blocks; medium when it can't be read. */
    public static rafasconquest.battle.Calibre calibre(ServerLevel level, BlockPos pos) {
        if (!enabled) {
            return rafasconquest.battle.Calibre.MEDIUM;
        }
        try {
            return CannonMounts.calibre(level, pos);
        } catch (LinkageError e) {
            return rafasconquest.battle.Calibre.MEDIUM;
        }
    }

    /** The mount at {@code pos} (a ship's plot position for a mount aboard); null when none is there or it has no cannon. */
    public static Gun gun(ServerLevel level, BlockPos pos) {
        if (!enabled) {
            return null;
        }
        try {
            Gun g = CannonMounts.gun(level, pos);
            // a captain's shots fly as AutoRounds flies them, not as Big Cannons' charges would throw them
            return g == null || g.speed() <= 0 || !AirshipLink.captainedBody(SableLink.bodyAt(level, pos)) ? g : AutoRounds.captainGun(g);
        } catch (LinkageError e) {
            disable(e);
            return null;
        }
    }

    /** Every cannon mount with its cannon assembled between {@code min} and {@code max} (a ship's plot); none without Big Cannons. */
    public static java.util.List<BlockPos> mountsIn(ServerLevel level, BlockPos min, BlockPos max) {
        if (!enabled) {
            return java.util.List.of();
        }
        try {
            return CannonMounts.mountsIn(level, min, max);
        } catch (LinkageError e) {
            disable(e);
            return java.util.List.of();
        }
    }

    /** Lays the mount's cannon at once; false with no cannon there. */
    public static boolean lay(ServerLevel level, BlockPos pos, float yaw, float pitch) {
        if (!enabled) {
            return false;
        }
        try {
            return CannonMounts.lay(level, pos, yaw, pitch);
        } catch (LinkageError e) {
            disable(e);
            return false;
        }
    }

    /** The highest the mount's cannon may be laid (degrees), as Big Cannons allows it; NaN with no cannon. */
    public static float maxElevation(ServerLevel level, BlockPos pos) {
        if (!enabled) {
            return Float.NaN;
        }
        try {
            return CannonMounts.maxElevation(level, pos);
        } catch (LinkageError e) {
            disable(e);
            return Float.NaN;
        }
    }

    /** Diagnostic: the mount's standing, its cannon's kind and Big Cannons' pitch range for it. */
    public static String describe(ServerLevel level, BlockPos pos) {
        if (!enabled) {
            return "Big Cannons off";
        }
        try {
            return CannonMounts.describe(level, pos);
        } catch (LinkageError e) {
            disable(e);
            return "Big Cannons off";
        }
    }

    /** Fires the mount's cannon (a loaded one shoots, as with a redstone pulse); false with no cannon there. */
    public static boolean fire(ServerLevel level, BlockPos pos) {
        if (!enabled) {
            return false;
        }
        firing = pos;
        try {
            return CannonMounts.fire(level, pos);
        } catch (LinkageError e) {
            disable(e);
            return false;
        } finally {
            firing = null;
        }
    }

    /**
     * The mount (in its ship's plot) {@link #fire} is firing right now, else null. Big Cannons' shot joins the level
     * inside that call already moved out into the world (2026-11-29 logs: every shell joined at world coordinates), so
     * its plot no longer says which ship fired it: this does ({@link AutoRounds#shotOut}).
     */
    @org.jetbrains.annotations.Nullable
    static BlockPos firing;

    /**
     * The mount's yaw and pitch (as {@link #lay} takes them) to land its loaded shell on {@code target}, moving at
     * {@code targetVelocity} blocks a tick, allowing for the ship it stands on (its turn and its motion); the low shot,
     * or the high lob. Straight at the target when the shell's flight is unknown (unloaded); null when out of range.
     */
    public static float[] aimAt(ServerLevel level, BlockPos pos, Vec3 target, Vec3 targetVelocity, boolean lob) {
        org.joml.Vector3d bore = boreFor(level, pos, target, targetVelocity, lob);
        return bore == null ? null : rafasconquest.battle.Ballistics.mountAngles(SableLink.turnAt(level, pos), bore);
    }

    /**
     * The mount's angles toward a {@code target} past its reach: on its bearing, at the elevation its shell flies farthest
     * (its drop allowed for, so shots fall as near as they can); null with no cannon.
     */
    public static float[] farthestAt(ServerLevel level, BlockPos pos, Vec3 target) {
        Gun gun = gun(level, pos);
        if (gun == null) {
            return null;
        }
        double dx = target.x - gun.at().x, dy = target.y - gun.at().y, dz = target.z - gun.at().z, h = Math.hypot(dx, dz);
        org.joml.Vector3d bore = new org.joml.Vector3d(dx, dy, dz);
        if (gun.speed() > 0 && h > 1e-6) {
            double a = Math.toRadians(rafasconquest.battle.Ballistics.farthest(
                    new rafasconquest.battle.Ballistics.Shell(gun.speed(), gun.gravity(), gun.drag(), gun.quadratic()), dy));
            bore.set(Math.cos(a) * dx / h, Math.sin(a), Math.cos(a) * dz / h);
        }
        return rafasconquest.battle.Ballistics.mountAngles(SableLink.turnAt(level, pos), bore);
    }

    /** {@link #aimAt}'s answer as the world direction to lay the bore along (unit); null when out of range or no cannon. */
    public static org.joml.Vector3d boreFor(ServerLevel level, BlockPos pos, Vec3 target, Vec3 targetVelocity, boolean lob) {
        Gun gun = gun(level, pos);
        if (gun == null) {
            return null;
        }
        // shortcut: fired from the mount's middle, not its muzzle, and the ship's spin isn't added; fine at range.
        org.joml.Vector3d muzzle = new org.joml.Vector3d(gun.at().x, gun.at().y, gun.at().z);
        org.joml.Vector3d at = new org.joml.Vector3d(target.x, target.y, target.z);
        if (gun.speed() <= 0) {
            return at.sub(muzzle).normalize();
        }
        org.joml.Vector3d moving = SableLink.velocityAt(level, pos);
        rafasconquest.battle.Ballistics.Solution aim = rafasconquest.battle.Ballistics.aim(
                new rafasconquest.battle.Ballistics.Shell(gun.speed(), gun.gravity(), gun.drag(), gun.quadratic()),
                muzzle, moving == null ? new org.joml.Vector3d() : moving, at,
                new org.joml.Vector3d(targetVelocity.x, targetVelocity.y, targetVelocity.z), lob);
        return aim == null ? null : aim.bore();
    }

    /**
     * A fighter's burst (the user's, 2026-11-26): one Big Cannons AP autocannon round, a tracer, from each gun at
     * {@code guns} along {@code dir}, moving at the fighter's {@code velocity} (blocks a second) plus its muzzle speed.
     * Nothing without Big Cannons.
     */
    public static void fighterBurst(ServerLevel level, java.util.List<Vec3> guns, Vec3 dir, Vec3 velocity) {
        if (!enabled) {
            return;
        }
        try {
            AutoRounds.fighterFiring = true; // its rounds glow as a fighter's (FarSmoke.rounds)
            for (Vec3 at : guns) {
                CannonMounts.autocannonRound(level, at, dir.scale(CannonMounts.FIGHTER_MUZZLE).add(velocity.scale(1 / 20.0)));
            }
        } catch (LinkageError e) {
            disable(e);
        } finally {
            AutoRounds.fighterFiring = false;
        }
    }

    /**
     * An air strike's real shells: {@code shells} HE shells from a craft at {@code from} moving at {@code velocity}
     * (blocks a second), dropped ({@code drop}, a bomber's) or fired at {@code target}. Nothing without Big Cannons.
     */
    public static void strike(ServerLevel level, Vec3 from, Vec3 velocity, Vec3 target, boolean drop, int shells) {
        if (!enabled) {
            return;
        }
        try {
            Vec3 perTick = velocity.scale(1 / 20.0);
            for (int s = 0; s < shells; s++) {
                // A stick of bombs strung out along the course, one a block and a half behind the last.
                Vec3 at = drop ? from.subtract(perTick.normalize().scale(s * 1.5)) : from;
                CannonMounts.shell(level, at, perTick, target, drop);
            }
        } catch (LinkageError e) {
            disable(e);
        }
    }

    /** Diagnostic: whether {@code e} is a Big Cannons autocannon round made a tracer ("?" for anything else). */
    static String tracer(net.minecraft.world.entity.Entity e) {
        try {
            return e instanceof rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile p ? String.valueOf(p.isTracer()) : "? (not a round)";
        } catch (LinkageError err) {
            return "?";
        }
    }

    /** Diagnostic: {@link CannonMounts#state}. */
    static String state(ServerLevel level, BlockPos pos) {
        try {
            return CannonMounts.state(level, pos);
        } catch (LinkageError | RuntimeException e) {
            return "? (" + e + ")";
        }
    }

    /** Whether {@code e} is a Big Cannons autocannon round made a tracer. */
    /** An autocannon or machine-gun round's numbers (CannonMounts.autoRoundProps); null for anything else, or without Big Cannons. */
    static double[] autoRoundProps(net.minecraft.world.entity.Entity e) {
        if (!enabled) {
            return null;
        }
        try {
            return CannonMounts.autoRoundProps(e);
        } catch (LinkageError err) {
            disable(err);
            return null;
        }
    }

    static boolean isTracer(net.minecraft.world.entity.Entity e) {
        return "true".equals(tracer(e));
    }


    /** A Big Cannon's blocks for a hull ({@link CannonMounts#bigCannon}); none without Big Cannons. */
    public static java.util.List<rafasconquest.style.ShipHulls.Part> bigCannon(int x, int y, int z, net.minecraft.core.Direction along) {
        if (!enabled) {
            return java.util.List.of();
        }
        try {
            return CannonMounts.bigCannon(x, y, z, along);
        } catch (LinkageError | IllegalArgumentException e) {
            RafasConquest.LOGGER.warn("Couldn't make a Big Cannon's blocks", e);
            return java.util.List.of();
        }
    }

    /** An autocannon's blocks for a hull ({@link CannonMounts#autocannon}); none without Big Cannons. */
    public static java.util.List<rafasconquest.style.ShipHulls.Part> autocannon(int x, int y, int z, net.minecraft.core.Direction along) {
        if (!enabled) {
            return java.util.List.of();
        }
        try {
            return CannonMounts.autocannon(x, y, z, along);
        } catch (LinkageError | IllegalArgumentException e) {
            RafasConquest.LOGGER.warn("Couldn't make an autocannon's blocks", e);
            return java.util.List.of();
        }
    }

    /** Reloads the assembled cannon on the mount at {@code pos} ({@link CannonMounts#reload}); false with none, or already loaded. */
    public static boolean reload(ServerLevel level, BlockPos pos) {
        return reload(level, pos, "createbigcannons:solid_shot");
    }

    /** As above, with {@code shell} (a Big Cannons shell block id, fuzed to burst on impact) before the cartridge. */
    public static boolean reload(ServerLevel level, BlockPos pos, String shell) {
        if (!enabled) {
            return false;
        }
        try {
            return CannonMounts.reload(level, pos, shell);
        } catch (LinkageError | IllegalArgumentException e) {
            RafasConquest.LOGGER.warn("Couldn't reload a Big Cannon", e);
            return false;
        }
    }

    /** Loads and assembles every mount in a ship's plot ({@link CannonMounts#fit}); what happened. */
    public static java.util.List<String> fit(ServerLevel level, BlockPos min, BlockPos max, java.util.List<BlockPos> assembled) {
        if (!enabled) {
            return java.util.List.of("Create Big Cannons isn't installed");
        }
        try {
            return CannonMounts.fit(level, min, max, assembled);
        } catch (LinkageError e) {
            disable(e);
            return java.util.List.of("Big Cannons' API doesn't match");
        }
    }

    private static void disable(LinkageError e) {
        enabled = false;
        RafasConquest.LOGGER.warn("Create Big Cannons found, but its API doesn't match; cannons won't be aimed", e);
    }
}
