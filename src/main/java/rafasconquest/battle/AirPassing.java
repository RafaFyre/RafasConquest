package rafasconquest.battle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Airships passing each other in 3D, without Minecraft (the user's, 2026-11-26). Two ships that would foul each other
 * agree which goes over and which under: the higher one over (the higher id when level), so a crowd of them orders
 * itself by height with no ring of "over" that can't be kept. Both keep to it while they are near, and a while after.
 * A ship never backs away from another: where it can't climb or sink clear before they meet, it only stops closing.
 */
public final class AirPassing {
    /** Seconds ahead a fouling is seen; blocks kept clear across, and above or below. */
    public static final double LOOK = 6, ACROSS = 6, ABOVE = 5;
    /** Ticks an agreement outlives the last time the two would have fouled. */
    public static final long HOLD = 60;

    /** A ship in the air: its middle (x, z) and velocity across (vx, vz), its lowest and highest block, and how far its hull reaches from its middle across. */
    public record Flier(int id, double x, double z, double vx, double vz, double bottom, double top, double radius) {
    }

    /** Where a ship goes this tick: its velocity across (vx, vz), and the band its lowest block must keep to, low to high. */
    public record Way(double vx, double vz, double low, double high) {
    }

    /** Each pair's agreement, by {@link #key}: {the id of the one going over, the tick it lapses}. */
    private final Map<Long, long[]> agreed = new HashMap<>();

    /** Forgets agreements that have lapsed by {@code now}. */
    public void lapse(long now) {
        agreed.values().removeIf(a -> a[1] < now);
    }

    private static long key(int a, int b) {
        return (long) Math.min(a, b) << 32 | Math.max(a, b) & 0xffffffffL;
    }

    /** Which of {@code a} and {@code b} goes over: as agreed, else the higher (the higher id when within a block); kept {@link #HOLD} ticks on. */
    int over(Flier a, Flier b, long now) {
        long[] deal = agreed.computeIfAbsent(key(a.id(), b.id()), k -> {
            double gap = a.bottom() - b.bottom();
            return new long[]{Math.abs(gap) > 1 ? (gap > 0 ? a.id() : b.id()) : Math.max(a.id(), b.id()), 0};
        });
        deal[1] = now + HOLD;
        return (int) deal[0];
    }

    /**
     * Ship {@code me}, wanting velocity (vx, vz) across and climbing at most {@code climb} blocks a second: how it goes past
     * {@code others}. Each it would come within reach of in {@link #LOOK} seconds (both going on as they are) it passes
     * over or under as agreed: its lowest block kept {@link #ABOVE} over their top, or its top as far under their lowest.
     * Where it can't get there before they meet, it stops closing on them. Caught between one it must pass over and one
     * under with no room, it keeps to the middle and stops closing on all it would foul, while they climb and sink apart.
     */
    public Way pass(Flier me, double vx, double vz, double climb, Iterable<Flier> others, long now) {
        double low = Double.NEGATIVE_INFINITY, high = Double.POSITIVE_INFINITY;
        List<double[]> fouling = new ArrayList<>(); // {toX, toZ, blocks still to climb or sink, seconds till they meet}
        for (Flier o : others) {
            if (o.id() == me.id()) {
                continue;
            }
            double px = o.x() - me.x(), pz = o.z() - me.z();
            double rvx = vx - o.vx(), rvz = vz - o.vz(), rv2 = rvx * rvx + rvz * rvz;
            double t = rv2 < 1e-9 ? 0 : Math.clamp((px * rvx + pz * rvz) / rv2, 0, LOOK);
            if (Math.hypot(px - rvx * t, pz - rvz * t) >= me.radius() + o.radius() + ACROSS) {
                continue; // passes clear abeam
            }
            double need;
            if (over(me, o, now) == me.id()) {
                low = Math.max(low, o.top() + ABOVE);
                need = o.top() + ABOVE - me.bottom();
            } else {
                high = Math.min(high, o.bottom() - ABOVE - (me.top() - me.bottom()));
                need = me.top() + ABOVE - o.bottom();
            }
            if (need > 0) {
                fouling.add(new double[]{px, pz, need, t});
            }
        }
        boolean boxed = low > high;
        for (double[] f : fouling) {
            if (boxed || f[2] / Math.max(1e-6, climb) > f[3]) {
                double d = Math.max(1e-6, Math.hypot(f[0], f[1]));
                double closing = (vx * f[0] + vz * f[1]) / d;
                if (closing > 0) {
                    vx -= f[0] / d * closing;
                    vz -= f[1] / d * closing;
                }
            }
        }
        if (boxed) {
            low = high = (low + high) / 2;
        }
        return new Way(vx, vz, low, high);
    }
}
