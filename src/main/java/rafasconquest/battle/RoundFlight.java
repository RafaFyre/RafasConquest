package rafasconquest.battle;

/**
 * An autocannon or machine-gun round flown as a point, as Big Cannons flies its own (the user's, 2026-11-26: our sprites
 * in place of its entities): each tick its gravity, then its drag, then it moves; and whether it breaks the block it
 * strikes. Without Minecraft.
 */
public final class RoundFlight {
    /** Ticks a round flies before it is spent (a flak round bursts then). */
    public static final int LIFE = 60;
    /**
     * A fighter's round flies this far (blocks) before it is spent, so a dive's bursts from 1200 off reach the ship (the
     * user's, 2026-11-28); and at most {@link #FIGHTER_LIFE} ticks, for a round too slow to get there.
     */
    public static final double FIGHTER_REACH = 1300;
    public static final int FIGHTER_LIFE = 200;
    /** A round breaks a block no harder than this times its penetration (AP 2: iron's 5 and under; flak, bullets 1: wood, stone, dirt). */
    public static final double HARDNESS_PER_PENETRATION = 3;
    /** A flak round's proximity fuze: it bursts this far short of a hull or a living thing in its path. */
    public static final double FUZE_REACH = 2.5;
    /** A flak burst's reach (blocks) and its block-breaking power (Big Cannons' flak_autocannon: 1). */
    public static final double BURST_REACH = 4;
    public static final float BURST_POWER = 1;

    private RoundFlight() {
    }

    /** One tick of a round {x, y, z, vx, vy, vz} (blocks, blocks a tick) under {@code gravity} and {@code drag}: moved in place. */
    public static void step(double[] r, double gravity, double drag) {
        r[4] += gravity;
        for (int k = 3; k < 6; k++) {
            r[k] *= 1 - drag;
        }
        r[0] += r[3];
        r[1] += r[4];
        r[2] += r[5];
    }

    /** Whether a round of {@code penetration} breaks a block of {@code hardness} (unbreakable ones, below 0, never). */
    public static boolean breaks(double hardness, double penetration) {
        return hardness >= 0 && hardness <= HARDNESS_PER_PENETRATION * penetration;
    }

    /** A flak burst's damage to a living thing {@code distance} off: full at its middle, nothing at its reach. */
    public static double burstDamage(double damage, double distance) {
        return distance >= BURST_REACH ? 0 : damage * (1 - distance / BURST_REACH);
    }
}
