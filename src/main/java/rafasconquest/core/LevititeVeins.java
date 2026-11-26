package rafasconquest.core;

/**
 * Levitite, the Levitite Age's lifting mineral: one mega vein per province, near bedrock. Where it lies, how big and
 * how pure all come from the world seed and the province's centre, so nothing needs saving and the economy, the map
 * and world generation all agree. Pure, so it can be tested without the game.
 * <ul>
 *   <li><b>Where:</b> a little off the province centre, its middle between {@link #MIN_Y} and {@link #MAX_Y}.</li>
 *   <li><b>Size:</b> a flattened ellipsoid, thinned to about {@link #DENSITY} so it reads as a vein, not a ball.</li>
 *   <li><b>Purity:</b> 1 to 4, the raw levitite each ore block gives; rich veins are rare.</li>
 * </ul>
 */
public final class LevititeVeins {
    public static final long SALT_VEIN = 0x4C455649L; // "LEVI"
    /** The vein's middle lies between these heights, just above bedrock. */
    public static final int MIN_Y = -58;
    public static final int MAX_Y = -50;
    /** Ellipsoid radii: across, and up and down. */
    static final int MIN_RADIUS = 7;
    static final int MAX_RADIUS = 16;
    static final int MIN_HEIGHT = 3;
    static final int MAX_HEIGHT = 5;
    /** The share of the ellipsoid that is ore. */
    static final double DENSITY = 0.55;
    /** How far the vein may sit from its province centre, each way. */
    static final int OFFSET = 48;
    /** Purity weights for 1, 2, 3, 4: most veins are poor. */
    private static final double[] PURITY_WEIGHTS = {0.4, 0.3, 0.2, 0.1};

    private LevititeVeins() {
    }

    /** A province's vein: its middle, radii, and purity (raw levitite per ore block). */
    public record Vein(int x, int y, int z, int rx, int ry, int rz, int purity) {
        /** Whether a block is ore: inside the ellipsoid, and kept by the vein's thinning. */
        public boolean ore(long seed, int bx, int by, int bz) {
            double dx = (bx - x) / (double) rx;
            double dy = (by - y) / (double) ry;
            double dz = (bz - z) / (double) rz;
            double d = dx * dx + dy * dy + dz * dz;
            if (d > 1) {
                return false;
            }
            // denser in the middle, patchy at the edge
            double keep = DENSITY * (1.6 - d);
            return SeedHash.unit(SeedHash.hash(seed, SALT_VEIN, bx, by, bz)) < keep;
        }

        /** About how many ore blocks the vein has. */
        public int blocks() {
            return (int) Math.round(4.0 / 3.0 * Math.PI * rx * ry * rz * DENSITY);
        }

        /** About how much raw levitite the whole vein gives: its size times its purity. */
        public int richness() {
            return blocks() * purity;
        }

        public int minX() {
            return x - rx;
        }

        public int maxX() {
            return x + rx;
        }

        public int minZ() {
            return z - rz;
        }

        public int maxZ() {
            return z + rz;
        }
    }

    /** The vein of the province centred at (cx, cz). */
    public static Vein of(long seed, int cx, int cz) {
        long h = SeedHash.hash(seed, SALT_VEIN, cx, cz);
        int x = cx + SeedHash.intInRange(SeedHash.hash(h, 1), -OFFSET, OFFSET);
        int z = cz + SeedHash.intInRange(SeedHash.hash(h, 2), -OFFSET, OFFSET);
        int y = SeedHash.intInRange(SeedHash.hash(h, 3), MIN_Y, MAX_Y);
        int rx = SeedHash.intInRange(SeedHash.hash(h, 4), MIN_RADIUS, MAX_RADIUS);
        int rz = SeedHash.intInRange(SeedHash.hash(h, 5), MIN_RADIUS, MAX_RADIUS);
        int ry = SeedHash.intInRange(SeedHash.hash(h, 6), MIN_HEIGHT, MAX_HEIGHT);
        double roll = SeedHash.unit(SeedHash.hash(h, 7));
        int purity = PURITY_WEIGHTS.length;
        for (int i = 0; i < PURITY_WEIGHTS.length; i++) {
            roll -= PURITY_WEIGHTS[i];
            if (roll < 0) {
                purity = i + 1;
                break;
            }
        }
        return new Vein(x, y, z, rx, ry, rz, purity);
    }
}
