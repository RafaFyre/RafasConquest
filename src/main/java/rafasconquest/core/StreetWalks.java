package rafasconquest.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a city district's townsfolk walk: its roads (not the edge road under the wall) cut into stretches, one for each
 * townsperson, who walks theirs back and forth. A district has {@link #PER_DISTRICT} on its ordinary roads; the main
 * roads (the avenues through the gates, across the town centre) are twice as busy, their stretches half as long. Each
 * keeping to their own stretch, they stay spread out along the roads.
 */
public final class StreetWalks {
    /** Townsfolk on a district's ordinary roads. */
    public static final int PER_DISTRICT = 40;
    /** How much busier the main roads are. */
    static final int MAIN_ROAD_BUSIER = 2;

    /** One townsperson's stretch of road, from (x0, z0) to (x1, z1), along the road's middle (block centres). */
    public record Walk(double x0, double z0, double x1, double z1, boolean mainRoad) {
        public double length() {
            return Math.hypot(x1 - x0, z1 - z0);
        }
    }

    private StreetWalks() {
    }

    /** Ring points further apart than this start a new path (another arc of the ring, or past a building it stops at). */
    static final double JOIN = 4;

    /**
     * The stretches of district (cellX, cellZ) of a city: along its gate avenues (inside the wall) and along its ring
     * streets, each ring cut into short straight stretches that keep to its curve.
     */
    public static List<Walk> walks(CityLayout.Site city, int cellX, int cellZ) {
        CityOutline.Shape shape = CityOutline.of(city);
        int x0 = CityLayout.cellMin(cellX);
        int x1 = Math.min(CityLayout.cellMax(cellX), city.size() - 1);
        int z0 = CityLayout.cellMin(cellZ);
        int z1 = Math.min(CityLayout.cellMax(cellZ), city.size() - 1);
        // Each path: its points (city-local, along the street's middle), and whether it is an avenue.
        List<List<double[]>> paths = new ArrayList<>();
        List<Boolean> main = new ArrayList<>();
        double at = CityLayout.roadStart(city.blocksPerSide() / 2) + 1 + 0.5;
        for (boolean alongX : new boolean[]{true, false}) {
            if ((alongX ? at < z0 || at > z1 + 1 : at < x0 || at > x1 + 1)) {
                continue;
            }
            List<double[]> run = new ArrayList<>();
            for (int s = alongX ? x0 : z0; s <= (alongX ? x1 : z1); s++) {
                int lx = alongX ? s : (int) at;
                int lz = alongX ? (int) at : s;
                if (CityStreets.interior(shape, lx, lz)) {
                    run.add(alongX ? new double[]{s + 0.5, at} : new double[]{at, s + 0.5});
                } else if (run.size() > 1) {
                    paths.add(run);
                    main.add(true);
                    run = new ArrayList<>();
                } else {
                    run.clear();
                }
            }
            if (run.size() > 1) {
                paths.add(run);
                main.add(true);
            }
        }
        // The rings: their middles, by ring, in order round the city's middle, split where they break off.
        // shortcut: the rings as the field draws them, also where the built street stops short of a big building (the
        // town centre's, the Barracks', the church's); give walks the builder's stops if townsfolk walk through them.
        CityStreets.Field field = CityStreets.of(city);
        double cx = city.size() / 2.0;
        double cz = city.size() / 2.0;
        java.util.Map<Integer, List<int[]>> rings = new java.util.TreeMap<>();
        for (int[] p : CityStreets.ringMiddles(field, x0, z0, x1, z1)) {
            rings.computeIfAbsent(p[2], k -> new ArrayList<>()).add(p);
        }
        for (List<int[]> ring : rings.values()) {
            ring.sort(java.util.Comparator.comparingDouble(p -> Math.atan2(p[1] - cz, p[0] - cx)));
            List<double[]> run = new ArrayList<>();
            for (int[] p : ring) {
                double[] q = {p[0] + 0.5, p[1] + 0.5};
                if (!run.isEmpty() && Math.hypot(q[0] - run.get(run.size() - 1)[0], q[1] - run.get(run.size() - 1)[1]) > JOIN) {
                    if (run.size() > 1) {
                        paths.add(run);
                        main.add(false);
                    }
                    run = new ArrayList<>();
                }
                run.add(q);
            }
            if (run.size() > 1) {
                paths.add(run);
                main.add(false);
            }
        }
        double ordinary = 0;
        for (int i = 0; i < paths.size(); i++) {
            ordinary += main.get(i) ? 0 : length(paths.get(i));
        }
        if (paths.isEmpty()) {
            return List.of();
        }
        double perBlock = (double) PER_DISTRICT / Math.max(ordinary, CityLayout.DISTRICT_SPACING);
        List<Walk> walks = new ArrayList<>();
        int ox = city.originX();
        int oz = city.originZ();
        for (int i = 0; i < paths.size(); i++) {
            List<double[]> path = paths.get(i);
            double len = length(path);
            int count = Math.max(1, (int) Math.round(len * perBlock * (main.get(i) ? MAIN_ROAD_BUSIER : 1)));
            for (int w = 0; w < count; w++) {
                stretch(path, len * w / count + 0.5, len * (w + 1) / count - 0.5, ox, oz, main.get(i), walks);
            }
        }
        return walks;
    }

    /**
     * The walk from {@code sa} to {@code sb} blocks along a path, straight; split in two (and again) where its middle
     * would stray more than a block from the path, round a ring's bend.
     */
    private static void stretch(List<double[]> path, double sa, double sb, int ox, int oz, boolean main, List<Walk> walks) {
        double[] a = along(path, sa);
        double[] b = along(path, sb);
        double[] m = along(path, (sa + sb) / 2);
        if (sb - sa > 2 && Math.hypot(m[0] - (a[0] + b[0]) / 2, m[1] - (a[1] + b[1]) / 2) > 1) {
            stretch(path, sa, (sa + sb) / 2, ox, oz, main, walks);
            stretch(path, (sa + sb) / 2, sb, ox, oz, main, walks);
            return;
        }
        walks.add(new Walk(ox + a[0], oz + a[1], ox + b[0], oz + b[1], main));
    }

    private static double length(List<double[]> path) {
        double len = 0;
        for (int k = 1; k < path.size(); k++) {
            len += Math.hypot(path.get(k)[0] - path.get(k - 1)[0], path.get(k)[1] - path.get(k - 1)[1]);
        }
        return len;
    }

    /** The point {@code s} blocks along a path (held to its ends). */
    private static double[] along(List<double[]> path, double s) {
        for (int k = 1; k < path.size(); k++) {
            double[] a = path.get(k - 1);
            double[] b = path.get(k);
            double seg = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (s <= seg || k == path.size() - 1) {
                double t = seg == 0 ? 0 : Math.max(0, Math.min(1, s / seg));
                return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
            }
            s -= seg;
        }
        return path.get(0);
    }
}
