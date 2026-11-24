package rafasconquest.core;

import java.util.ArrayDeque;
import java.util.stream.IntStream;

/**
 * The known world's shape: the first circle only picks landmasses, and each landmass it touches is known whole (out to
 * twice the circle's radius, past which the NightSea will cut it). Then a strip of ordinary sea off the outer coast; the
 * seas closed in by the realm's own land are known too. Surveyed on a coarse grid from the land alone, before any chunk.
 */
public final class KnownWorld {
    /** Blocks a survey cell is wide. */
    public static final int CELL = 512;
    /** Ordinary sea kept off the realm's outer coast. */
    public static final int SHORE_SEA = 400;
    /** The NightSea's width past that (not yet drawn or made). */
    public static final int NIGHT_SEA = 2000;
    /** The known world ends this far from the nearest cell of the realm's land (half a cell for a coast between centres). */
    public static final int EDGE = SHORE_SEA + CELL / 2;

    /** Whether there is land at a spot. */
    public interface Land {
        boolean at(int x, int z);
    }

    private final int half;
    private final int width;
    /** Blocks from each cell's centre to the nearest cell of the realm's land; 0 in its closed-in seas. */
    private final float[] distance;

    private KnownWorld(int half, float[] distance) {
        this.half = half;
        this.width = 2 * half + 1;
        this.distance = distance;
    }

    /** Surveys the land about the centre (0, 0); {@code land} is read from many threads at once. */
    public static KnownWorld survey(int radius, Land land) {
        int half = (2 * radius + EDGE + NIGHT_SEA) / CELL + 2;
        int w = 2 * half + 1;
        boolean[] dry = new boolean[w * w];
        IntStream.range(0, w).parallel().forEach(j -> {
            for (int i = 0; i < w; i++) {
                dry[j * w + i] = land.at((i - half) * CELL, (j - half) * CELL);
            }
        });
        // The realm's land: every landmass the circle touches, grown cell by cell, no farther than twice the circle.
        long r2 = (long) radius * radius;
        long cap2 = 4L * r2;
        boolean[] realm = new boolean[w * w];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int k = 0; k < w * w; k++) {
            if (dry[k] && far2(k, half, w) <= r2) {
                realm[k] = true;
                open.add(k);
            }
        }
        while (!open.isEmpty()) {
            int k = open.poll();
            for (int n : neighbours(k, w)) {
                if (n >= 0 && dry[n] && !realm[n] && far2(n, half, w) <= cap2) {
                    realm[n] = true;
                    open.add(n);
                }
            }
        }
        float[] d = chamfer(realm, w);
        // Seas closed in by the realm's land (not reached from the survey's border without crossing the known world) are its own.
        boolean[] outer = new boolean[w * w];
        for (int k = 0; k < w * w; k++) {
            int i = k % w;
            int j = k / w;
            if ((i == 0 || j == 0 || i == w - 1 || j == w - 1) && d[k] >= EDGE) {
                outer[k] = true;
                open.add(k);
            }
        }
        while (!open.isEmpty()) {
            int k = open.poll();
            for (int n : neighbours(k, w)) {
                if (n >= 0 && !outer[n] && d[n] >= EDGE) {
                    outer[n] = true;
                    open.add(n);
                }
            }
        }
        for (int k = 0; k < w * w; k++) {
            if (d[k] >= EDGE && !outer[k]) {
                d[k] = 0;
            }
        }
        return new KnownWorld(half, d);
    }

    /** Blocks from the realm's land at a spot, smoothed between cells; far beyond the survey is very far. */
    public float distance(double x, double z) {
        double gx = x / CELL + half;
        double gz = z / CELL + half;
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

    public boolean inside(double x, double z) {
        return distance(x, z) < EDGE;
    }

    /** How far the known world reaches from the centre along x or z: half the side of a square that holds it all. */
    public int extent() {
        int most = 0;
        for (int k = 0; k < distance.length; k++) {
            if (distance[k] < EDGE) {
                most = Math.max(most, Math.max(Math.abs(k % width - half), Math.abs(k / width - half)));
            }
        }
        return (most + 1) * CELL;
    }

    private static long far2(int k, int half, int w) {
        long x = (long) (k % w - half) * CELL;
        long z = (long) (k / w - half) * CELL;
        return x * x + z * z;
    }

    private static int[] neighbours(int k, int w) {
        int i = k % w;
        return new int[]{i > 0 ? k - 1 : -1, i < w - 1 ? k + 1 : -1, k >= w ? k - w : -1, k + w < w * w ? k + w : -1};
    }

    /** Distance in blocks to the nearest true cell (two-pass chamfer: straight steps one cell, diagonal √2). */
    private static float[] chamfer(boolean[] from, int w) {
        float far = Float.MAX_VALUE / 4;
        float a = CELL;
        float b = (float) (CELL * Math.sqrt(2));
        float[] d = new float[w * w];
        for (int k = 0; k < d.length; k++) {
            d[k] = from[k] ? 0 : far;
        }
        for (int j = 0; j < w; j++) {
            for (int i = 0; i < w; i++) {
                int k = j * w + i;
                if (i > 0) d[k] = Math.min(d[k], d[k - 1] + a);
                if (j > 0) {
                    d[k] = Math.min(d[k], d[k - w] + a);
                    if (i > 0) d[k] = Math.min(d[k], d[k - w - 1] + b);
                    if (i < w - 1) d[k] = Math.min(d[k], d[k - w + 1] + b);
                }
            }
        }
        for (int j = w - 1; j >= 0; j--) {
            for (int i = w - 1; i >= 0; i--) {
                int k = j * w + i;
                if (i < w - 1) d[k] = Math.min(d[k], d[k + 1] + a);
                if (j < w - 1) {
                    d[k] = Math.min(d[k], d[k + w] + a);
                    if (i < w - 1) d[k] = Math.min(d[k], d[k + w + 1] + b);
                    if (i > 0) d[k] = Math.min(d[k], d[k + w - 1] + b);
                }
            }
        }
        return d;
    }
}
