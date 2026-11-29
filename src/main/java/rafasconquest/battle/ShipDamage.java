package rafasconquest.battle;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Each battle ship's destroyed blocks, the same ship near or far (the user's, 2026-11-28: a sprite is the ship at less
 * detail, so damage survives the switch): the blocks of its hull, in its own frame (bow along +z, its middle at x = z = 0,
 * its keel at y = 0, as its parts are), those gone, and its bridge (its helm). A real ship's losses are read off its blocks;
 * a sprite's are carved by the shots that strike it. Its far copy is drawn without them, and a real one is built without them.
 */
public final class ShipDamage {
    /** A ship is lost with this share of its blocks gone. */
    public static final double LOST_BLOCKS = 0.5;

    private static final class Ship {
        final Set<Long> blocks;
        final Set<Long> helms;
        final Set<Long> gone = new HashSet<>();

        Ship(Set<Long> blocks, Set<Long> helms) {
            this.blocks = blocks;
            this.helms = helms;
        }
    }

    private final Map<Integer, Ship> ships = new HashMap<>();

    /** A hull block's place in its frame as one number (each of x, y, z within ±2^20). */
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

    /** Whether ship {@code id}'s hull is known. */
    public boolean knows(int id) {
        return ships.containsKey(id);
    }

    /** Ship {@code id}'s hull: its blocks and its bridge's (helm) blocks, packed ({@link #pack}); once, the first time. */
    public void know(int id, Collection<Long> blocks, Collection<Long> helms) {
        ships.computeIfAbsent(id, k -> new Ship(new HashSet<>(blocks), new HashSet<>(helms)));
    }

    /**
     * A shot strikes ship {@code id} at ({@code x}, {@code y}, {@code z}) in its frame: its blocks within {@code radius}
     * of there are gone (the nearest at least, if none is that near and one is within a block more). Those newly gone.
     */
    public Set<Long> carve(int id, double x, double y, double z, double radius) {
        Ship s = ships.get(id);
        Set<Long> now = new HashSet<>();
        if (s == null) {
            return now;
        }
        long nearest = 0;
        double best = Double.MAX_VALUE;
        for (long b : s.blocks) {
            if (s.gone.contains(b)) {
                continue;
            }
            // a block's middle: centred on its x and z, its y its bottom
            double d = Math.sqrt(sq(x(b) - x) + sq(y(b) + 0.5 - y) + sq(z(b) - z));
            if (d <= radius) {
                now.add(b);
            } else if (d < best) {
                best = d;
                nearest = b;
            }
        }
        if (now.isEmpty() && best <= radius + 1) {
            now.add(nearest);
        }
        s.gone.addAll(now);
        return now;
    }

    /** Blocks of ship {@code id} found gone (a real ship's, read off it); those newly gone. */
    public Set<Long> gone(int id, Collection<Long> blocks) {
        Ship s = ships.get(id);
        Set<Long> now = new HashSet<>();
        if (s != null) {
            for (long b : blocks) {
                if (s.blocks.contains(b) && s.gone.add(b)) {
                    now.add(b);
                }
            }
        }
        return now;
    }

    /** Ship {@code id}'s blocks gone (none if unknown). */
    public Set<Long> goneOf(int id) {
        Ship s = ships.get(id);
        return s == null ? Set.of() : s.gone;
    }

    /** Every damaged ship, by id, with its blocks gone. */
    public Map<Integer, Set<Long>> damaged() {
        Map<Integer, Set<Long>> out = new HashMap<>();
        ships.forEach((id, s) -> {
            if (!s.gone.isEmpty()) {
                out.put(id, s.gone);
            }
        });
        return out;
    }

    /** Whether ship {@code id} is wrecked: {@link #LOST_BLOCKS} of its blocks gone, or its bridge (every helm block it has). */
    public boolean wrecked(int id) {
        Ship s = ships.get(id);
        if (s == null || s.blocks.isEmpty()) {
            return false;
        }
        return s.gone.size() >= LOST_BLOCKS * s.blocks.size() || !s.helms.isEmpty() && s.gone.containsAll(s.helms);
    }

    private static double sq(double v) {
        return v * v;
    }
}
