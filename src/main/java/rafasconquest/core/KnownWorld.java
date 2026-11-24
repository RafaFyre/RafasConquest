package rafasconquest.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * The known world's shape: the first circle only picks landmasses, and each landmass it touches is known whole (out to
 * twice the circle's radius, past which the NightSea will cut it). Then a strip of ordinary sea off the outer coast; the
 * seas closed in by the realm's own land are known too. Surveyed on a coarse grid from the land alone, before any chunk,
 * reading the ground only within the circle and next to land found so far.
 */
public final class KnownWorld {
    /** Finest survey cell, in blocks; a bigger circle gets coarser cells (about the old map's first pass). */
    public static final int MIN_CELL = 512;
    /** Seas narrower than twice this between the realm's lands are filled in, so the known world is one rounded shape. */
    public static final int CLOSE = 6000;
    /** Ordinary sea kept off that shape's outer coast. */
    public static final int SHORE_SEA = 2000;
    /** The NightSea's width past that (drawn on the map; not yet made in the world). */
    public static final int NIGHT_SEA = 2000;

    /** Whether there is land at a spot. */
    public interface Land {
        boolean at(int x, int z);
    }

    private final int cell;
    private final int half;
    private final int width;
    /** Blocks out from the realm's rounded shape at each cell's centre (below 0 inside it). */
    private final float[] distance;

    private KnownWorld(int cell, int half, float[] distance) {
        this.cell = cell;
        this.half = half;
        this.width = 2 * half + 1;
        this.distance = distance;
    }

    /** Surveys the land about the centre (0, 0); {@code land} is read from many threads at once. */
    public static KnownWorld survey(int radius, Land land) {
        int c = MIN_CELL;
        while (c * 32 < radius) {
            c *= 2;
        }
        final int cell = c;
        int edge = SHORE_SEA;
        int half = (2 * radius + CLOSE + NIGHT_SEA) / cell + 2;
        int w = 2 * half + 1;
        // 0 unread, 1 land, 2 sea.
        byte[] ground = new byte[w * w];
        long r2 = (long) radius * radius;
        long cap2 = 4L * r2;
        // Every cell in the circle, then each wave the unread cells beside the realm's land, till no land is new.
        List<Integer> wave = new ArrayList<>();
        for (int k = 0; k < w * w; k++) {
            if (far2(k, half, w, cell) <= r2) {
                wave.add(k);
            }
        }
        boolean[] realm = new boolean[w * w];
        while (!wave.isEmpty()) {
            final List<Integer> reading = wave;
            reading.parallelStream().forEach(k -> ground[k] = land.at((k % w - half) * cell, (k / w - half) * cell) ? (byte) 1 : 2);
            List<Integer> grown = new ArrayList<>();
            for (int k : reading) {
                if (ground[k] == 1 && !realm[k]) {
                    realm[k] = true;
                    grown.add(k);
                }
            }
            wave = new ArrayList<>();
            for (int k : grown) {
                for (int n : neighbours(k, w)) {
                    if (n >= 0 && ground[n] == 0 && far2(n, half, w, cell) <= cap2) {
                        ground[n] = 3; // queued
                        wave.add(n);
                    }
                }
            }
        }
        // Closing: grow the land by CLOSE, then shrink back by CLOSE. d is then about the distance from that rounded shape:
        // CLOSE less the depth inside the grown land, or past it the distance to the land itself (they meet at CLOSE).
        float[] d = chamfer(realm, w, cell);
        boolean[] beyond = new boolean[w * w];
        for (int k = 0; k < w * w; k++) {
            beyond[k] = d[k] >= CLOSE;
        }
        float[] depth = chamfer(beyond, w, cell);
        for (int k = 0; k < w * w; k++) {
            if (!beyond[k]) {
                d[k] = CLOSE - depth[k];
            }
        }
        // Seas closed in by the realm's land (not reached from the survey's border without crossing the known world) are its own.
        boolean[] outer = new boolean[w * w];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int k = 0; k < w * w; k++) {
            int i = k % w;
            int j = k / w;
            if ((i == 0 || j == 0 || i == w - 1 || j == w - 1) && d[k] >= edge) {
                outer[k] = true;
                open.add(k);
            }
        }
        while (!open.isEmpty()) {
            int k = open.poll();
            for (int n : neighbours(k, w)) {
                if (n >= 0 && !outer[n] && d[n] >= edge) {
                    outer[n] = true;
                    open.add(n);
                }
            }
        }
        for (int k = 0; k < w * w; k++) {
            if (d[k] >= edge && !outer[k]) {
                d[k] = -CLOSE;
            }
        }
        return new KnownWorld(cell, half, d);
    }

    /** The known world ends this far out from the realm's rounded shape. */
    public int edge() {
        return SHORE_SEA;
    }

    /** Blocks out from the realm's rounded shape at a spot (below 0 inside it), smoothed between cells; far beyond the survey is very far. */
    public float distance(double x, double z) {
        double gx = x / cell + half;
        double gz = z / cell + half;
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
        return distance(x, z) < edge();
    }

    /** In the NightSea: the band of deep cold ocean just past the known world. */
    public boolean nightSea(double x, double z) {
        float d = distance(x, z);
        return d >= edge() && d < edge() + NIGHT_SEA;
    }

    /** How far the known world and its NightSea reach from the centre along x or z: half the side of a square that holds them. */
    public int extent() {
        int most = 0;
        for (int k = 0; k < distance.length; k++) {
            if (distance[k] < edge() + NIGHT_SEA) {
                most = Math.max(most, Math.max(Math.abs(k % width - half), Math.abs(k / width - half)));
            }
        }
        return (most + 1) * cell;
    }

    private static long far2(int k, int half, int w, int cell) {
        long x = (long) (k % w - half) * cell;
        long z = (long) (k / w - half) * cell;
        return x * x + z * z;
    }

    private static int[] neighbours(int k, int w) {
        int i = k % w;
        return new int[]{i > 0 ? k - 1 : -1, i < w - 1 ? k + 1 : -1, k >= w ? k - w : -1, k + w < w * w ? k + w : -1};
    }

    /** Distance in blocks to the nearest true cell (two-pass chamfer: straight steps one cell, diagonal √2). */
    private static float[] chamfer(boolean[] from, int w, int cell) {
        float far = Float.MAX_VALUE / 4;
        float a = cell;
        float b = (float) (cell * Math.sqrt(2));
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
