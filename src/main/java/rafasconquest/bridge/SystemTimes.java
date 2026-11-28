package rafasconquest.bridge;

import java.util.Locale;

/**
 * Server time of the systems that run outside the battle's own tick, for the battle report: in 2026-11-26's air battles
 * the battle and Sable's steps were 18 ms of a 114 ms tick, and nothing said where the rest went. Server thread only.
 */
public final class SystemTimes {
    public static final int SHIPS = 0, AIRSHIPS = 1, ROUNDS = 2, GUNS = 3, SHOTS = 4;
    private static final String[] NAMES = {"ship AI", "airships (turrets, racks, missiles, fighters)", "rounds", "big guns", "cannon shots"};
    private static final long[] nanos = new long[NAMES.length];
    /** Rounds in flight, summed over ticks. */
    static long roundTicks;
    /** Explosions that were not ours (Big Cannons' shells and vanilla's), counted at detonation. */
    public static int otherBlasts;

    private SystemTimes() {
    }

    /** Adds the time since {@code start} (System.nanoTime) to system {@code which}. */
    public static void add(int which, long start) {
        nanos[which] += System.nanoTime() - start;
    }

    /** "ship AI 3.1, ... ms/tick, the rest R; N rounds flying; blasts ..." over {@code ticks}, {@code rest} ms left unnamed. Clears. */
    static String report(int ticks, double rest) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < NAMES.length; i++) {
            double ms = ticks == 0 ? 0 : nanos[i] / 1e6 / ticks;
            rest -= ms;
            out.append(String.format(Locale.ROOT, "%s %.1f, ", NAMES[i], ms));
        }
        out.append(String.format(Locale.ROOT, "the rest (entities, chunks, Big Cannons' shells, sending) %.1f ms/tick; %.0f rounds flying; "
                        + "blasts: %d ours breaking %d ship blocks, %d others", Math.max(0, rest), ticks == 0 ? 0 : (double) roundTicks / ticks,
                ShipBlasts.blasts, ShipBlasts.broken, otherBlasts));
        clear();
        return out.toString();
    }

    static void clear() {
        java.util.Arrays.fill(nanos, 0);
        roundTicks = 0;
        ShipBlasts.blasts = 0;
        ShipBlasts.broken = 0;
        otherBlasts = 0;
    }
}
