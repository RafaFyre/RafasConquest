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

    /**
     * This tick's grid cells ({@link #CELL} blocks) with something a round could strike in or near them: a round whose
     * stretch of path crosses none of them skips every target check (most rounds, in open sky).
     */
    public static final class Cells {
        public static final int CELL = 64;
        /** Marked balls are this much larger: a tick's travel of the fastest thing (a jet, ~15) plus fuze and size. */
        private final double slack;
        private final it.unimi.dsi.fastutil.longs.LongOpenHashSet marked = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

        public Cells(double slack) {
            this.slack = slack;
        }

        public void clear() {
            marked.clear();
        }

        /** Marks the cells a ball at {@code x y z} of radius {@code r} (plus the slack) touches. */
        public void mark(double x, double y, double z, double r) {
            r = Math.min(r, 512) + slack; // shortcut: a body bigger than 512 is marked only 512 round, raise it if ships ever grow that big
            fill(x - r, y - r, z - r, x + r, y + r, z + r, true);
        }

        /** Whether the box of the stretch from {@code a} to {@code b} touches a marked cell. */
        public boolean any(double ax, double ay, double az, double bx, double by, double bz) {
            return fill(Math.min(ax, bx), Math.min(ay, by), Math.min(az, bz), Math.max(ax, bx), Math.max(ay, by), Math.max(az, bz), false);
        }

        private boolean fill(double x0, double y0, double z0, double x1, double y1, double z1, boolean add) {
            for (int x = cell(x0); x <= cell(x1); x++) {
                for (int y = cell(y0); y <= cell(y1); y++) {
                    for (int z = cell(z0); z <= cell(z1); z++) {
                        long key = (x & 0x1FFFFFL) | (y & 0x1FFFFFL) << 21 | (z & 0x1FFFFFL) << 42;
                        if (add) {
                            marked.add(key);
                        } else if (marked.contains(key)) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }

        private static int cell(double v) {
            return Math.floorDiv((int) Math.floor(v), CELL);
        }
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

    /**
     * The launch, without drag and under a fall of {@code fall} blocks a tick a tick, of a shot at {@code speed} from
     * ({@code x0}, {@code y0}, {@code z0}) to ({@code x1}, {@code y1}, {@code z1}): {vx, vy, vz, ticks to get there}, the
     * low shot; null when out of reach. Worked out exactly (a ship's shells are many: no search), for {@link #step}'s
     * tick by tick flight, which falls half a tick's fall less than a smooth one would: its rise is made up by that.
     */
    public static double[] launch(double x0, double y0, double z0, double x1, double y1, double z1, double speed, double fall) {
        double dx = x1 - x0, dz = z1 - z0, d = Math.hypot(dx, dz), h = y1 - y0, v2 = speed * speed;
        double disc = v2 * v2 - fall * (fall * d * d + 2 * h * v2);
        if (disc < 0 || d < 1e-9) {
            return null; // out of reach, or straight up or down
        }
        double tan = (v2 - Math.sqrt(disc)) / (fall * d), cos = 1 / Math.sqrt(1 + tan * tan), across = speed * cos;
        return new double[]{across * dx / d, speed * cos * tan + fall / 2, across * dz / d, d / across};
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
