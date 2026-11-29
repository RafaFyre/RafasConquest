package rafasconquest.core;

/**
 * The NightSea in the world: how far each spot lies out from the known world, from the saved map's pixels, so the
 * terrain can be sunk to deep cold ocean across the band ({@link KnownWorld#NIGHT_SEA} wide), easing in at both edges.
 */
public final class NightSea {
    /** Blocks over which the sea floor eases down at the band's inner edge, and back up at its outer one. */
    public static final int EASE = 300;
    /** How far under sea level the NightSea's floor lies. */
    public static final int DEPTH = 30;

    private final int minX;
    private final int minZ;
    private final int cell;
    private final int width;
    /** Blocks from each pixel's centre to the nearest known pixel. */
    private final float[] distance;

    private NightSea(int minX, int minZ, int cell, int width, float[] distance) {
        this.minX = minX;
        this.minZ = minZ;
        this.cell = cell;
        this.width = width;
        this.distance = distance;
    }

    /** From a square map {@code width} pixels a side, {@code cell} blocks each, starting at (minX, minZ). */
    public static NightSea of(int minX, int minZ, int cell, int width, boolean[] known) {
        return new NightSea(minX, minZ, cell, width, KnownWorld.chamfer(known, width, cell));
    }

    /** Blocks out from the known world at a spot (0 inside it), smoothed between pixels; off the map is very far. */
    public float distance(double x, double z) {
        double gx = (x - minX) / cell - 0.5;
        double gz = (z - minZ) / cell - 0.5;
        int i = (int) Math.floor(gx);
        int j = (int) Math.floor(gz);
        if (i < 0 || j < 0 || i >= width - 1 || j >= width - 1) {
            return Float.MAX_VALUE;
        }
        float fx = (float) (gx - i);
        float fz = (float) (gz - j);
        float top = distance[j * width + i] * (1 - fx) + distance[j * width + i + 1] * fx;
        float bottom = distance[(j + 1) * width + i] * (1 - fx) + distance[(j + 1) * width + i + 1] * fx;
        return top * (1 - fz) + bottom * fz;
    }

    /** How fully the ground is sunk at a spot: 0 outside the band, 1 across its middle, easing between. */
    public double sink(double x, double z) {
        float d = distance(x, z);
        if (d <= 0 || d >= KnownWorld.NIGHT_SEA) {
            return 0;
        }
        return smooth(Math.min(d, KnownWorld.NIGHT_SEA - d) / EASE);
    }

    private static double smooth(double t) {
        t = Math.min(1, t);
        return t * t * (3 - 2 * t);
    }
}
