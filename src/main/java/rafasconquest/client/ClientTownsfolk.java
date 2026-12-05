package rafasconquest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rafasconquest.core.StreetWalks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * The townsfolk of the districts near this player, which the server names ({@link rafasconquest.npc.Townsfolk}): the
 * client alone walks them and draws them instanced as {@link RecruitFigures}. They go about in groups (alone, couples,
 * families with children, workmen), each group at its own pace: from home on its stretch of road, through the streets
 * the server sent, to a destination (mostly the main roads: gates, town centre), where they stop a while, then home
 * again and stop there. All by the game time, so nothing is kept a tick. They are not entities: nothing ticks them on
 * the server, and nothing can touch them.
 */
public final class ClientTownsfolk {
    /** Drawn within this many blocks. */
    private static final double DRAWN_WITHIN = 1000;
    /** Drawn within this many blocks in the city manager. */
    private static final double CITY_VIEW_WITHIN = 1000;
    /** One walk cycle of the game's limb swing ({@code cos(swing * 0.6662)}), kept small for the shader's floats. */
    private static final double CYCLE = 2 * Math.PI / 0.6662;
    /** Groups setting out from each stretch the server sends (about 3 people a stretch, as before). */
    static final int GROUPS = 2;
    /** How far off the road's middle line a townsperson may walk (the roads are 3 wide). */
    private static final double LANE = 0.9;
    /** Stretch ends closer than this are one street corner. */
    private static final double JOIN = 2.5;
    /** A stretch end this close to another stretch's line meets it (a ring street running into an avenue). */
    private static final double MEET = 2.5;
    /** Destinations at most this far by road, and at least {@link #MIN_TRIP}. */
    private static final double MAX_TRIP = 160, MIN_TRIP = 15;
    /** Street corners looked through for a destination (keeps a new batch of streets quick to route). */
    private static final int SEARCHED = 150;
    private static final float CHILD = 0.65F;

    /** Kinds of group: how many, walking speed (blocks a tick), share of groups, children among them. */
    enum Kind {
        STROLLER(1, 1, 0.045, 35, 0), ERRAND(1, 1, 0.075, 20, 0), ELDER(1, 1, 0.03, 10, 0),
        COUPLE(2, 2, 0.04, 15, 0), FAMILY(3, 4, 0.035, 10, 2), WORKMEN(3, 3, 0.05, 10, 0);

        final int min, max, children, weight;
        final double speed;

        Kind(int min, int max, double speed, int weight, int children) {
            this.min = min;
            this.max = max;
            this.speed = speed;
            this.weight = weight;
            this.children = children;
        }

        static Kind pick(Random random) {
            int r = random.nextInt(100);
            for (Kind k : values()) {
                if ((r -= k.weight) < 0) {
                    return k;
                }
            }
            return STROLLER;
        }
    }

    /** A group's way: points along the roads and the distance walked at each; out, a stop, back, a stop. */
    record Trip(double[] xs, double[] zs, double[] at, double speed, double start, double stayThere, double stayHome) {
        double length() {
            return at[at.length - 1];
        }

        double cycle() {
            return 2 * length() / speed + stayThere + stayHome;
        }
    }

    private record Member(Trip trip, int look, float scale, double lane, double lag) {
    }

    private static List<Member> folk = List.of();

    private ClientTownsfolk() {
    }

    /** The stretches the server sent: each sends out the same groups, the same way, every time it is sent. */
    public static void set(List<StreetWalks.Walk> walks) {
        List<Member> next = new ArrayList<>();
        Streets streets = new Streets(walks);
        for (int i = 0; i < walks.size(); i++) {
            StreetWalks.Walk w = walks.get(i);
            Random random = new Random(Double.hashCode(w.x0()) * 31L + Double.hashCode(w.z0()) * 961L + Double.hashCode(w.x1()));
            for (int g = 0; g < GROUPS; g++) {
                Kind kind = Kind.pick(random);
                Trip trip = streets.trip(i, random, kind.speed * (0.85 + random.nextDouble() * 0.3));
                int size = kind.min + random.nextInt(kind.max - kind.min + 1);
                double lane = (random.nextDouble() * 2 - 1) * LANE * 0.5;
                for (int m = 0; m < size; m++) {
                    boolean child = m >= size - kind.children && m >= 2;
                    int cloth = random.nextInt(RecruitFigures.TOWNSFOLK_CLOTH.length + 3) - 3; // some without a tunic
                    int look = RecruitFigures.townsfolkLook(random.nextInt(RecruitFigures.TOWNSFOLK_SKINS), Math.max(-1, cloth));
                    // Side by side across the road, a step or so apart along it.
                    double side = Math.max(-LANE, Math.min(LANE, lane + (m - (size - 1) / 2.0) * 0.6));
                    next.add(new Member(trip, look, child ? CHILD : 1, side, (m / 2) * 1.2 + random.nextDouble() * 0.4));
                }
            }
        }
        next.sort(java.util.Comparator.comparingInt(Member::look)); // one run per look
        folk = next;
    }

    public static void clear() {
        folk = List.of();
    }

    /**
     * How far along its way a group is after {@code ticks}: out, a stop at the end, back, a stop at home. Negative
     * while walking back; NaN while stopped (with {@link #stoppedAt} saying where).
     */
    static double along(Trip t, double ticks) {
        double length = t.length();
        double walk = length / t.speed;
        double p = ((t.start + ticks) % t.cycle() + t.cycle()) % t.cycle();
        if (p < walk) {
            return p * t.speed;
        }
        if ((p -= walk) < t.stayThere) {
            return Double.NaN;
        }
        if ((p -= t.stayThere) < walk) {
            return -(length - p * t.speed);
        }
        return Double.NaN;
    }

    /** Where a stopped group stands: at its destination or at home. */
    static double stoppedAt(Trip t, double ticks) {
        double p = ((t.start + ticks) % t.cycle() + t.cycle()) % t.cycle();
        return p < t.length() / t.speed + t.stayThere ? t.length() : 0;
    }

    /** The streets the server sent, joined at their corners and where they run into each other, to route groups along. */
    static final class Streets {
        private final List<StreetWalks.Walk> walks;
        private final List<double[]> corners = new ArrayList<>();
        private final List<List<double[]>> roads = new ArrayList<>(); // per corner: {other corner, length}
        private final List<Boolean> main = new ArrayList<>();
        private final int[][] ends;

        Streets(List<StreetWalks.Walk> walks) {
            this.walks = walks;
            ends = new int[walks.size()][2];
            Map<Long, List<Integer>> grid = new HashMap<>();
            for (int i = 0; i < walks.size(); i++) {
                StreetWalks.Walk w = walks.get(i);
                ends[i][0] = corner(grid, w.x0(), w.z0(), w.mainRoad());
                ends[i][1] = corner(grid, w.x1(), w.z1(), w.mainRoad());
                road(ends[i][0], ends[i][1], w.length());
            }
            // A corner near another stretch's line (not its ends) meets that street: a road to each of its ends.
            Map<Long, List<Integer>> lines = new HashMap<>();
            for (int i = 0; i < walks.size(); i++) {
                StreetWalks.Walk w = walks.get(i);
                for (int cx = cell(Math.min(w.x0(), w.x1()) - MEET); cx <= cell(Math.max(w.x0(), w.x1()) + MEET); cx++) {
                    for (int cz = cell(Math.min(w.z0(), w.z1()) - MEET); cz <= cell(Math.max(w.z0(), w.z1()) + MEET); cz++) {
                        lines.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(i);
                    }
                }
            }
            for (int c = 0; c < corners.size(); c++) {
                double[] p = corners.get(c);
                for (int i : lines.getOrDefault(key(cell(p[0]), cell(p[1])), List.of())) {
                    if (ends[i][0] == c || ends[i][1] == c) {
                        continue;
                    }
                    StreetWalks.Walk w = walks.get(i);
                    double len = w.length();
                    double t = len == 0 ? 0 : ((p[0] - w.x0()) * (w.x1() - w.x0()) + (p[1] - w.z0()) * (w.z1() - w.z0())) / (len * len);
                    if (t > 0 && t < 1 && Math.hypot(w.x0() + (w.x1() - w.x0()) * t - p[0], w.z0() + (w.z1() - w.z0()) * t - p[1]) <= MEET) {
                        road(c, ends[i][0], t * len);
                        road(c, ends[i][1], (1 - t) * len);
                    }
                }
            }
        }

        private static int cell(double v) {
            return (int) Math.floor(v / 8);
        }

        private static long key(int cx, int cz) {
            return (long) cx << 32 | (cz & 0xFFFFFFFFL);
        }

        private int corner(Map<Long, List<Integer>> grid, double x, double z, boolean onMain) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int c : grid.getOrDefault(key(cell(x) + dx, cell(z) + dz), List.of())) {
                        if (Math.hypot(corners.get(c)[0] - x, corners.get(c)[1] - z) <= JOIN) {
                            main.set(c, main.get(c) || onMain);
                            return c;
                        }
                    }
                }
            }
            corners.add(new double[]{x, z});
            roads.add(new ArrayList<>());
            main.add(onMain);
            grid.computeIfAbsent(key(cell(x), cell(z)), k -> new ArrayList<>()).add(corners.size() - 1);
            return corners.size() - 1;
        }

        private void road(int a, int b, double length) {
            if (a != b) {
                roads.get(a).add(new double[]{b, length});
                roads.get(b).add(new double[]{a, length});
            }
        }

        /** A group's way from somewhere on stretch {@code home} to a destination it chooses within {@link #MAX_TRIP} by road. */
        Trip trip(int home, Random random, double speed) {
            StreetWalks.Walk w = walks.get(home);
            double t = random.nextDouble();
            double hx = w.x0() + (w.x1() - w.x0()) * t;
            double hz = w.z0() + (w.z1() - w.z0()) * t;
            int from = ends[home][random.nextInt(2)];
            // The nearest corners by road, the way back to each kept.
            Map<Integer, Double> dist = new HashMap<>();
            Map<Integer, Integer> back = new HashMap<>();
            List<Integer> settled = new ArrayList<>();
            PriorityQueue<double[]> open = new PriorityQueue<>((p, q) -> Double.compare(p[1], q[1]));
            dist.put(from, 0.0);
            open.add(new double[]{from, 0});
            while (!open.isEmpty() && settled.size() < SEARCHED) {
                double[] o = open.poll();
                int c = (int) o[0];
                if (o[1] > dist.get(c) || o[1] > MAX_TRIP) {
                    continue;
                }
                settled.add(c);
                for (double[] r : roads.get(c)) {
                    int n = (int) r[0];
                    double d = o[1] + r[1];
                    if (d < dist.getOrDefault(n, Double.MAX_VALUE)) {
                        dist.put(n, d);
                        back.put(n, c);
                        open.add(new double[]{n, d});
                    }
                }
            }
            // Mostly somewhere on a main road; else anywhere far enough; else as far as the streets go.
            List<Integer> far = settled.stream().filter(c -> dist.get(c) >= MIN_TRIP).toList();
            List<Integer> onMain = far.stream().filter(main::get).toList();
            List<Integer> choice = !onMain.isEmpty() && random.nextInt(10) < 6 ? onMain : far;
            int to = choice.isEmpty() ? settled.stream().max(java.util.Comparator.comparingDouble(dist::get)).orElse(from)
                    : choice.get(random.nextInt(choice.size()));
            List<double[]> way = new ArrayList<>();
            for (int c = to; ; c = back.get(c)) {
                way.add(corners.get(c));
                if (c == from) {
                    break;
                }
            }
            way.add(new double[]{hx, hz});
            java.util.Collections.reverse(way);
            double[] xs = new double[way.size()], zs = new double[way.size()], at = new double[way.size()];
            for (int k = 0; k < way.size(); k++) {
                xs[k] = way.get(k)[0];
                zs[k] = way.get(k)[1];
                at[k] = k == 0 ? 0 : at[k - 1] + Math.hypot(xs[k] - xs[k - 1], zs[k] - zs[k - 1]);
            }
            double length = at[at.length - 1];
            return new Trip(xs, zs, at, speed, random.nextDouble() * (2 * length / speed + 800),
                    100 + random.nextInt(500), 40 + random.nextInt(160));
        }
    }

    static void render(PoseStack pose, Camera camera, Frustum frustum, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (folk.isEmpty() || mc.level == null || mc.level.dimension() != Level.OVERWORLD) {
            return;
        }
        Vec3 eye = camera.getPosition();
        double ticks = mc.level.getGameTime() + partialTick;
        // The city manager's camera circles the whole city from far out.
        double within = DistantHorizonsLink.lodOnly() ? CITY_VIEW_WITHIN : DRAWN_WITHIN;
        RecruitFigures.begin();
        int look = -1;
        for (Member f : folk) {
            Trip trip = f.trip();
            double when = ticks - f.lag() / trip.speed();
            double a = along(trip, when);
            boolean walking = !Double.isNaN(a);
            double d = walking ? Math.abs(a) : stoppedAt(trip, when);
            int k = Arrays.binarySearch(trip.at(), d);
            k = Math.max(1, Math.min(trip.at().length - 1, k < 0 ? -k - 1 : k));
            double seg = trip.at()[k] - trip.at()[k - 1];
            double t = seg <= 0 ? 0 : (d - trip.at()[k - 1]) / seg;
            double ux = seg <= 0 ? 1 : (trip.xs()[k] - trip.xs()[k - 1]) / seg;
            double uz = seg <= 0 ? 0 : (trip.zs()[k] - trip.zs()[k - 1]) / seg;
            double heading = a < 0 ? -1 : 1;
            // Sideways off the middle line: (-uz, ux) is across the road; the same spot both ways, so no jump on turning.
            double x = trip.xs()[k - 1] + (trip.xs()[k] - trip.xs()[k - 1]) * t - uz * f.lane();
            double z = trip.zs()[k - 1] + (trip.zs()[k] - trip.zs()[k - 1]) * t + ux * f.lane();
            double dx = x - eye.x;
            double dz = z - eye.z;
            if (dx * dx + dz * dz > within * within) {
                continue;
            }
            // The chunks' ground, or Distant Horizons' where only its terrain is drawn (the city manager).
            double y = DistantArmyRenderer.ground(x, z, 0);
            if (Double.isNaN(y)) {
                continue;
            }
            if (!frustum.isVisible(new AABB(x - 0.5, y, z - 0.5, x + 0.5, y + 2, z + 0.5))) {
                continue;
            }
            if (f.look() != look) {
                if (!RecruitFigures.townsfolk(f.look())) {
                    return;
                }
                look = f.look();
            }
            // As the game animates a walk: 4 times the blocks a tick walked, at most 1; still while stopped.
            float amount = walking ? (float) Math.min(4 * trip.speed() / f.scale(), 1) : 0;
            float swing = (float) ((amount * ticks) % CYCLE);
            RecruitFigures.add((float) dx, (float) (y - eye.y), (float) dz, f.scale(), (float) (heading * ux), (float) (heading * uz),
                    swing, amount, FigureBatches.lightColour(DistantArmyRenderer.lightAt(mc, x, y, z)), 0, 0);
        }
        RecruitFigures.draw(pose.last().pose(), false);
    }
}
