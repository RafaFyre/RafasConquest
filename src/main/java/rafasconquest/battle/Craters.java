package rafasconquest.battle;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * A hull's pre-baked damage (the user's, 2026-12-02): its sprite at damage stage 1–3 ({@link ShipDamage.Hull#stage}) is
 * its blocks with shell craters blown out of its outside and their rims scorched. The craters come from the hull's own
 * blocks, so every client bakes the same ones, and each stage keeps the last one's craters and adds more: holes never close.
 * They are not where the hits landed; the effects there cover that.
 */
public final class Craters {
    /** Share of a hull's blocks blown out at each stage, whole to badly hurt. */
    static final double[] GONE = {0, 0.05, 0.12, 0.22};
    /** How far past a crater's edge (blocks) its rim is scorched. */
    private static final double RIM = 1.2;

    private Craters() {
    }

    /** Where a hull block is, in the hull's own frame. */
    public interface Place<T> {
        int x(T t);

        int y(T t);

        int z(T t);
    }

    /** A hull baked at a stage: its blocks, and its craters (x, y, z, radius in its frame), biggest first: its fires burn at those. */
    public record Baked<T>(List<T> parts, List<double[]> craters) {
    }

    /**
     * Hull {@code parts} at damage {@code stage}: the craters' blocks gone, about half of each rim's blocks passed through
     * {@code scorch}. Stage 0 (or none to crater) is {@code parts} itself, with no craters.
     */
    public static <T> Baked<T> cratered(List<T> parts, int stage, Place<T> at, UnaryOperator<T> scorch) {
        stage = Math.min(stage, GONE.length - 1);
        if (stage <= 0 || parts.isEmpty()) {
            return new Baked<>(parts, List.of());
        }
        Set<Long> cells = new HashSet<>();
        long seed = parts.size();
        for (T p : parts) {
            long c = ShipDamage.pack(at.x(p), at.y(p), at.z(p));
            cells.add(c);
            seed = seed * 31 + c;
        }
        List<T> outside = new ArrayList<>();
        for (T p : parts) {
            if (open(cells, at.x(p), at.y(p), at.z(p))) {
                outside.add(p);
            }
        }
        if (outside.isEmpty()) {
            return new Baked<>(parts, List.of());
        }
        // The same seed draws the same craters in the same order: a later stage only draws on past an earlier one's.
        Random random = new Random(seed);
        double size = Math.max(1.5, Math.min(4, Math.cbrt(parts.size()) / 4));
        int target = (int) Math.ceil(GONE[stage] * parts.size());
        Set<Long> gone = new HashSet<>();
        List<double[]> craters = new ArrayList<>();
        for (int tries = 0; gone.size() < target && tries < 1000; tries++) {
            T c = outside.get(random.nextInt(outside.size()));
            double r = size * (0.8 + random.nextDouble() * 0.4);
            craters.add(new double[]{at.x(c), at.y(c), at.z(c), r});
            for (T p : parts) {
                if (within(at, p, at.x(c), at.y(c), at.z(c), r)) {
                    gone.add(ShipDamage.pack(at.x(p), at.y(p), at.z(p)));
                }
            }
        }
        List<T> out = new ArrayList<>(parts.size() - gone.size());
        for (T p : parts) {
            long cell = ShipDamage.pack(at.x(p), at.y(p), at.z(p));
            if (gone.contains(cell)) {
                continue;
            }
            boolean rim = false;
            for (double[] c : craters) {
                if (within(at, p, c[0], c[1], c[2], c[3] + RIM)) {
                    rim = true;
                    break;
                }
            }
            out.add(rim && (cell * 0x9E3779B97F4A7C15L) < 0 ? scorch.apply(p) : p); // about half the rim, ragged
        }
        craters.sort((a, b) -> Double.compare(b[3], a[3]));
        return new Baked<>(out, List.copyOf(craters));
    }

    /**
     * Where a lost hull breaks in two (the user's, 2026-12-02): a z across it near its middle (within 15% of its length),
     * the same on every client for the same hull. Blocks at or past it are its bow half, the rest its stern half.
     */
    public static <T> int cut(List<T> parts, Place<T> at) {
        if (parts.isEmpty()) {
            return 0;
        }
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        long seed = parts.size();
        for (T p : parts) {
            lo = Math.min(lo, at.z(p));
            hi = Math.max(hi, at.z(p));
            seed = seed * 31 + ShipDamage.pack(at.x(p), at.y(p), at.z(p));
        }
        double middle = (lo + hi) / 2.0, reach = (hi - lo) * 0.15;
        return (int) Math.round(middle + (new Random(seed).nextDouble() * 2 - 1) * reach);
    }

    /** How far (a block's rise per block) a badly hurt hull leans toward its holes, by stage. */
    private static final double[] LEAN = {0, 0.02, 0.04, 0.07};

    /**
     * Its lean at {@code stage} toward its craters: {port, fore} as a deck's rise per block toward its +x and +z (so
     * negative toward the side the holes are on); a whole hull none.
     */
    public static double[] lean(List<double[]> craters, int stage) {
        if (craters.isEmpty() || stage <= 0) {
            return new double[]{0, 0};
        }
        double x = 0, z = 0;
        for (double[] c : craters) {
            x += c[0];
            z += c[2];
        }
        double lean = LEAN[Math.min(stage, LEAN.length - 1)];
        return new double[]{-Math.signum(x) * lean, -Math.signum(z) * lean * 0.5}; // down by the bow or stern less than over on its side
    }

    private static <T> boolean within(Place<T> at, T p, double x, double y, double z, double r) {
        double dx = at.x(p) - x, dy = at.y(p) - y, dz = at.z(p) - z;
        return dx * dx + dy * dy + dz * dz <= r * r;
    }

    /** Whether a block has open air on any side: part of the hull's outside. */
    private static boolean open(Set<Long> cells, int x, int y, int z) {
        return !cells.contains(ShipDamage.pack(x + 1, y, z)) || !cells.contains(ShipDamage.pack(x - 1, y, z))
                || !cells.contains(ShipDamage.pack(x, y + 1, z)) || !cells.contains(ShipDamage.pack(x, y - 1, z))
                || !cells.contains(ShipDamage.pack(x, y, z + 1)) || !cells.contains(ShipDamage.pack(x, y, z - 1));
    }
}
