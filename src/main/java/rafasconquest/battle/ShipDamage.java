package rafasconquest.battle;

/** A hull block's place in its ship's own frame (bow along +z, middle at x = z = 0, keel at y = 0) packed as one number. */
public final class ShipDamage {
    private ShipDamage() {
    }

    /** Packs (x, y, z), each within ±2^20. */
    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }

    public static int x(long p) {
        return (int) (p << 1 >> 43);
    }

    public static int y(long p) {
        return (int) (p << 22 >> 43);
    }

    public static int z(long p) {
        return (int) (p << 43 >> 43);
    }

    /** A ship is wrecked with this share of its hull's toughness lost (the user's, 2026-12-02). */
    public static final double HULL_LOST = 0.5;
    /** Damage stages a sprite is drawn at, whole (0) to badly hurt (3), before it is wrecked. */
    public static final int STAGES = 4;

    /** A block's toughness, from its blast resistance: planks 3, iron and our armour 6, obsidian and the like capped. */
    public static double toughness(float resistance) {
        return Math.max(1, Math.min(12, resistance));
    }

    /**
     * A ship's hull as one number (the user's lightweight damage, 2026-12-02): its blocks' toughness when whole, and how
     * much of it is lost. No block is tracked: a sprite shows its stage as a pre-baked damaged model.
     */
    public static final class Hull {
        public final double max;
        private double lost;

        public Hull(double max) {
            this.max = max;
        }

        public void hit(double amount) {
            lost = Math.min(max, lost + Math.max(0, amount));
        }

        public double lost() {
            return lost;
        }

        public boolean wrecked() {
            return max > 0 && lost >= HULL_LOST * max;
        }

        /** Its stage, 0 (whole) to {@code STAGES - 1}, by how near it is to wrecked. */
        public int stage() {
            return max <= 0 ? 0 : (int) Math.min(STAGES - 1, lost / (HULL_LOST * max) * STAGES);
        }
    }
}
