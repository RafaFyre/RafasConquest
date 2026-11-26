package rafasconquest.battle;

/**
 * An aircraft's helm, without Minecraft: the velocity (blocks a second) it wants, to fly for a goal at its card's pace,
 * easing in to stop there, at the goal's height but never above its ceiling nor nearer the ground (below or ahead) than
 * its clearance.
 */
public final class AirHelm {
    /** Seconds of travel the ground is looked ahead; and how fast a height or distance off is made up, per second. */
    public static final double LOOK_AHEAD = 3, CATCH_UP = 0.5;

    private AirHelm() {
    }

    /**
     * The velocity {x, y, z} wanted at {@code x, y, z} flying for {@code goal} ({x, y, z}; null to hover where it is):
     * {@code groundBelow} and {@code groundAhead} are the highest ground under it and {@link #LOOK_AHEAD} seconds on.
     */
    /** A broadside ship circles its foe at this share of its gun range. shortcut: a guess, until tuned in game. */
    public static final double CIRCLE_AT = 1.5; // doubled from 0.75 (the user's, 2026-11-25: they closed too near)

    /**
     * The side a foe at ({@code fx}, {@code fz}) lies on for a ship at ({@code x}, {@code z}) heading along ({@code bowX},
     * {@code bowZ}): +1 its left (+x in its own frame, bow to +z), -1 its right.
     */
    public static int sideOf(double x, double z, double bowX, double bowZ, double fx, double fz) {
        return bowZ * (fx - x) - bowX * (fz - z) >= 0 ? 1 : -1;
    }

    /**
     * How a broadside ship at ({@code x}, {@code z}) flies round its foe at ({@code fx}, {@code fz}), as a naval gunship
     * lies off and fires: along the circle {@link #CIRCLE_AT} of its gun range out, so the foe stays on {@code side}
     * (+1 its left, -1 its right), drawn in or out onto the circle. {vx, vz}, blocks a second, at most its speed.
     */
    public static double[] circle(AirCard card, double x, double z, double fx, double fz, int side) {
        double rx = x - fx, rz = z - fz, r = Math.max(1e-6, Math.hypot(rx, rz));
        double ux = rx / r, uz = rz / r;
        // Along the circle with the foe on its left: (uz, -ux); on its right, the other way.
        double tx = side > 0 ? uz : -uz, tz = side > 0 ? -ux : ux;
        double in = (card.gunRange * CIRCLE_AT - r) * CATCH_UP;
        double vx = tx * card.speed + ux * in, vz = tz * card.speed + uz * in;
        double v = Math.hypot(vx, vz);
        return v > card.speed ? new double[]{vx / v * card.speed, vz / v * card.speed} : new double[]{vx, vz};
    }

    /**
     * The height a ship with {@code card} fights {@code foe} (at {@code foeY}) from: its {@link AirCard#duelGap} below
     * the foe when the foe's belly is the weaker armour, else above; the foe's own height when the card has no gap.
     */
    public static double duelHeight(AirCard card, @org.jetbrains.annotations.Nullable AirCard foe, double foeY) {
        if (card.duelGap <= 0 || foe == null) {
            return foeY;
        }
        return foe.armourBelly < foe.armourTop ? foeY - card.duelGap : foeY + card.duelGap;
    }

    /**
     * The velocity a ship actually takes this tick, from {@code have} toward {@code want} ({x, y, z}), changed by at
     * most its card's {@link AirCard#accel} × {@code dt}: a levitite hull's momentum. A card with no accel takes want.
     */
    public static double[] steer(AirCard card, double[] have, double[] want, double dt) {
        return steer(card.accel, have, want, dt);
    }

    /** As above with an acceleration of its own (a player's afterburner raises it); 0 takes want at once. */
    public static double[] steer(double accel, double[] have, double[] want, double dt) {
        if (accel <= 0) {
            return want;
        }
        double dx = want[0] - have[0], dy = want[1] - have[1], dz = want[2] - have[2];
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz), most = accel * dt;
        if (d <= most) {
            return want;
        }
        double k = most / d;
        return new double[]{have[0] + dx * k, have[1] + dy * k, have[2] + dz * k};
    }

    public static double[] want(AirCard card, double x, double y, double z, double[] goal, double groundBelow, double groundAhead) {
        double vx = 0, vz = 0, height = goal == null ? y : goal[1];
        if (goal != null) {
            double dx = goal[0] - x, dz = goal[2] - z, far = Math.hypot(dx, dz);
            if (far > 1e-6) {
                double pace = Math.min(card.speed, far * CATCH_UP);
                vx = dx / far * pace;
                vz = dz / far * pace;
            }
        }
        height = Math.min(card.ceiling, Math.max(height, Math.max(groundBelow, groundAhead) + card.clearance));
        double vy = Math.clamp((height - y) * CATCH_UP, -card.climb, card.climb);
        return new double[]{vx, vy, vz};
    }
}
