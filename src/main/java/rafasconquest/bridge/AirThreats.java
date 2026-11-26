package rafasconquest.bridge;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * The small fast things in the air that guns and rounds deal with (the user's, 2026-11-26): fighters ({@link
 * CarrierWings}) and missiles ({@link LevititeMissiles}). What a ship's autocannons lay on, what wakes a flak round's
 * fuze, and what a round or a burst does to them.
 */
final class AirThreats {
    private AirThreats() {
    }

    /**
     * For ship {@code ship}'s autocannons: the nearest enemy missile within {@code reach} of {@code from} (they come
     * first: one coming at its side would sink a ship), else the nearest enemy fighter; {its middle, its velocity in
     * blocks a tick}, or null.
     */
    @Nullable
    static Vec3[] target(UUID ship, Vec3 from, double reach) {
        Vec3[] missile = LevititeMissiles.enemyMissile(ship, from, reach);
        return missile != null ? missile : CarrierWings.enemyFighter(ship, from, reach);
    }

    /** Where on the flight from {@code from} to {@code to} it passes within {@code reach} of an enemy fighter or missile of {@code shooter}'s; null if nowhere. */
    @Nullable
    static Vec3 nearPath(ServerLevel level, Vec3 from, Vec3 to, double reach, @Nullable UUID shooter) {
        Vec3 best = null;
        double bestD = Double.MAX_VALUE;
        for (Vec3[] t : new Vec3[][]{
                shooter == null ? null : LevititeMissiles.enemyMissile(shooter, from, from.distanceTo(to) + reach),
                shooter == null ? null : CarrierWings.enemyFighter(shooter, from, from.distanceTo(to) + reach)}) {
            if (t == null) {
                continue;
            }
            Vec3 on = closest(from, to, t[0]);
            if (on.distanceTo(t[0]) <= reach && on.distanceToSqr(from) < bestD) {
                bestD = on.distanceToSqr(from);
                best = on;
            }
        }
        return best;
    }

    /** The point of the segment {@code a}–{@code b} nearest {@code p}. */
    static Vec3 closest(Vec3 a, Vec3 b, Vec3 p) {
        Vec3 ab = b.subtract(a);
        double len = ab.lengthSqr();
        if (len < 1e-12) {
            return a;
        }
        double t = Math.max(0, Math.min(1, p.subtract(a).dot(ab) / len));
        return a.add(ab.scale(t));
    }

    /** A round of {@code damage} into Sable body {@code body}: true if it was a fighter (hurt) or a missile (downed). */
    static boolean struck(ServerLevel level, UUID body, double damage) {
        return CarrierWings.damage(level, body, damage) || LevititeMissiles.downBody(level, body);
    }

    /** A burst at {@code at} of {@code damage}: fighters within {@code reach} hurt, missiles within it downed. */
    static void burst(ServerLevel level, Vec3 at, double reach, double damage) {
        CarrierWings.burst(level, at, reach, damage);
        LevititeMissiles.burst(level, at, reach);
    }
}
