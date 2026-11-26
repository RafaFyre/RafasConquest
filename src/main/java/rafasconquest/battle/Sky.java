package rafasconquest.battle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * An air battle as numbers, without Minecraft: every craft a row in plain arrays (as {@link Bodies} keeps soldiers),
 * flown by its squadron's brain once a second and stepped as often as asked. Fighters chase a foe, break away when hit
 * and come round again; airships climb for the height, close to their guns' reach and lie broadside on. Guns fire as
 * their card says, hits by chance. A side far outmatched flees; craft that get clear are out of the battle, alive.
 * Positions in blocks, speeds in blocks a second, time in seconds; side 0 or 1.
 */
public final class Sky {
    /** An air battle starts this far above the ground under its site (the lord's rule). */
    public static final double ABOVE_GROUND = 200;
    /** Squadrons: fighters fly in sixes, airships in threes. */
    static final int FIGHTER_FLIGHT = 6, AIRSHIP_FLIGHT = 3;
    /** Seconds a fighter flies straight on after it is hit, before it comes round again. */
    static final double BREAK_AWAY = 3;
    /** Airship guns hit a fighter this much less often: small and quick. */
    static final double SMALL_TARGET = 0.3;
    /** A side with less than this share of its foe's strength left flees; clear of the fight this far out, it is gone. */
    static final double FLEES_BELOW = 0.25, CLEAR = 1500;
    /** Cells of the grid craft are found by (blocks, across x and z). */
    static final double CELL = 64;

    private int n;
    private byte[] side = new byte[64];
    private AirCard[] card = new AirCard[64];
    private double[] x = new double[64], y = new double[64], z = new double[64];
    private double[] vx = new double[64], vy = new double[64], vz = new double[64];
    private double[] hp = new double[64], reload = new double[64], breakUntil = new double[64];
    /** Its foe (row), its squadron, and whether it is out: 0 fighting, 1 down, 2 fled. */
    private int[] foe = new int[64], squad = new int[64];
    private byte[] out = new byte[64];

    private final List<int[]> squads = new ArrayList<>();
    /** Each squadron's goal (airships' station) and its side's will: fleeing or not. */
    private final List<double[]> goals = new ArrayList<>();
    private final boolean[] fleeing = new boolean[2];
    private final Random random;
    private double time;
    private double nextThink;
    private final double centreX, centreZ;

    /** A battle about (x, z): its craft are added, then {@link #formUp}, then stepped. */
    public Sky(long seed, double centreX, double centreZ) {
        this.random = new Random(seed);
        this.centreX = centreX;
        this.centreZ = centreZ;
    }

    /** The height an air battle starts at over ground at {@code groundY}. */
    public static double altitude(double groundY) {
        return groundY + ABOVE_GROUND;
    }

    /** A craft of {@code card} for {@code side}, at (x, y, z), heading along (dx, dz); its row. */
    public int add(int side, AirCard card, double x, double y, double z, double dx, double dz) {
        if (n == this.side.length) {
            grow();
        }
        int i = n++;
        double len = Math.hypot(dx, dz);
        double speed = card.kind == AirCard.Kind.FIGHTER ? card.speed : card.speed / 2;
        this.side[i] = (byte) side;
        this.card[i] = card;
        this.x[i] = x;
        this.y[i] = y;
        this.z[i] = z;
        this.vx[i] = len == 0 ? speed : dx / len * speed;
        this.vz[i] = len == 0 ? 0 : dz / len * speed;
        this.hp[i] = card.hits;
        this.reload[i] = random.nextDouble() * card.reload; // not all at once
        this.foe[i] = -1;
        return i;
    }

    /** Puts every craft added into squadrons: each side's fighters in sixes, its airships in threes, in the order added. */
    public void formUp() {
        squads.clear();
        goals.clear();
        for (int s = 0; s < 2; s++) {
            for (boolean fighters : new boolean[]{true, false}) {
                List<Integer> flight = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    if (side[i] == s && fighter(i) == fighters) {
                        flight.add(i);
                        if (flight.size() == (fighters ? FIGHTER_FLIGHT : AIRSHIP_FLIGHT)) {
                            squadron(flight);
                        }
                    }
                }
                if (!flight.isEmpty()) {
                    squadron(flight);
                }
            }
        }
        nextThink = time;
    }

    private void squadron(List<Integer> flight) {
        int[] members = flight.stream().mapToInt(Integer::intValue).toArray();
        for (int i : members) {
            squad[i] = squads.size();
        }
        squads.add(members);
        goals.add(new double[3]);
        flight.clear();
    }

    private boolean fighter(int i) {
        return card[i].kind == AirCard.Kind.FIGHTER;
    }

    private boolean in(int i) {
        return out[i] == 0;
    }

    /** Whether craft {@code j} may be fought: in the fight, its side not fleeing (the winners let a fleeing side go: the user's rule, 2026-11-25). */
    private boolean prey(int j) {
        return in(j) && !fleeing[side[j]];
    }

    /** One step of {@code dt} seconds: brains once a second, then every craft flies and fires. */
    public void step(double dt) {
        if (time >= nextThink) {
            think();
            nextThink = time + 1;
        }
        buildGrid();
        for (int i = 0; i < n; i++) {
            if (in(i)) {
                fly(i, dt);
            }
        }
        for (int i = 0; i < n; i++) {
            if (in(i)) {
                fire(i, dt);
            }
        }
        time += dt;
    }

    /** Whether it is over: a side has no craft left fighting. */
    public boolean over() {
        return fighting(0) == 0 || fighting(1) == 0;
    }

    public double time() {
        return time;
    }

    /** A side's craft still fighting. */
    public int fighting(int s) {
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (side[i] == s && in(i)) {
                count++;
            }
        }
        return count;
    }

    /** A side's craft of {@code card} still flying: fighting, or fled clear. */
    public int alive(int s, AirCard c) {
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (side[i] == s && card[i] == c && out[i] != 1) {
                count++;
            }
        }
        return count;
    }

    /** A side's strength left: its craft's hits times their guns' weight. */
    public double strength(int s) {
        double sum = 0;
        for (int i = 0; i < n; i++) {
            if (side[i] == s && in(i)) {
                sum += hp[i] * (1 + card[i].guns * card[i].gunDamage / Math.max(0.05, card[i].reload));
            }
        }
        return sum;
    }

    public int size() {
        return n;
    }

    /** Craft {@code i}'s side, card, and whether it is still in the fight (not down, not fled). */
    public int side(int i) {
        return side[i];
    }

    public AirCard card(int i) {
        return card[i];
    }

    public boolean inFight(int i) {
        return in(i);
    }

    public double x(int i) {
        return x[i];
    }

    public double y(int i) {
        return y[i];
    }

    public double z(int i) {
        return z[i];
    }

    /** Its velocity, blocks a second. */
    public double vx(int i) {
        return vx[i];
    }

    public double vy(int i) {
        return vy[i];
    }

    public double vz(int i) {
        return vz[i];
    }

    /** Radius (blocks) of the circle a wing over a battle flies, and the most the craft spread out from it. */
    static final double ORBIT = 120, ORBIT_SPREAD = 80;

    /**
     * A wing over a battle on the ground, with no foe in the sky: instead of {@link #step}, each craft circles (cx, cz)
     * at half its speed, each on its own ring, at {@code altitude} and a little above, eased onto it.
     */
    public void orbit(double cx, double cz, double altitude, double dt) {
        time += dt;
        for (int i = 0; i < n; i++) {
            if (!in(i)) {
                continue;
            }
            double ring = ORBIT + (i % 5) * ORBIT_SPREAD / 4, speed = card[i].speed / 2;
            double angle = Math.atan2(z[i] - cz, x[i] - cx) + speed / ring * dt;
            double r = Math.hypot(x[i] - cx, z[i] - cz);
            r += (ring - r) * Math.min(1, dt / 5); // eased onto its ring over about five seconds
            double nx = cx + Math.cos(angle) * r, nz = cz + Math.sin(angle) * r;
            double ny = y[i] + (altitude + (i % 5) * 8 - y[i]) * Math.min(1, dt / 5);
            vx[i] = (nx - x[i]) / dt;
            vy[i] = (ny - y[i]) / dt;
            vz[i] = (nz - z[i]) / dt;
            x[i] = nx;
            y[i] = ny;
            z[i] = nz;
        }
    }

    /** Craft {@code i} is shot down from the ground. */
    public void down(int i) {
        out[i] = 1;
    }

    // ---- brains ----

    /** Once a second: each side decides to fight on or flee; each squadron picks its foes and its station. */
    private void think() {
        double[] strength = {strength(0), strength(1)};
        for (int s = 0; s < 2; s++) {
            fleeing[s] = fleeing[s] || strength[s] < strength[1 - s] * FLEES_BELOW;
        }
        for (int q = 0; q < squads.size(); q++) {
            int[] members = squads.get(q);
            int lead = -1;
            for (int i : members) {
                if (in(i)) {
                    lead = i;
                    break;
                }
            }
            if (lead < 0) {
                continue;
            }
            boolean fighters = fighter(lead);
            for (int i : members) {
                if (in(i) && (foe[i] < 0 || !prey(foe[i]))) {
                    foe[i] = nearestFoe(i, fighters);
                }
            }
            if (!fighters && foe[lead] >= 0) {
                // Airships: a station at three quarters of their guns' reach from their foe, off its beam, above it.
                int f = foe[lead];
                double dx = x[lead] - x[f], dz = z[lead] - z[f], d = Math.max(1, Math.hypot(dx, dz));
                double reach = card[lead].gunRange * 0.75;
                double[] goal = goals.get(q);
                goal[0] = x[f] + dx / d * reach;
                goal[2] = z[f] + dz / d * reach;
                goal[1] = Math.min(card[lead].ceiling, Math.max(y[lead], y[f] + 10));
            }
        }
    }

    /** The nearest foe in the fight: fighters go for fighters first, airships for airships first. */
    private int nearestFoe(int i, boolean fighters) {
        int best = -1, bestAny = -1;
        double bestD = Double.MAX_VALUE, bestAnyD = Double.MAX_VALUE;
        for (int j = 0; j < n; j++) {
            if (side[j] == side[i] || !prey(j)) {
                continue;
            }
            double d = sq(x[j] - x[i], y[j] - y[i], z[j] - z[i]);
            if (fighter(j) == fighters && d < bestD) {
                bestD = d;
                best = j;
            }
            if (d < bestAnyD) {
                bestAnyD = d;
                bestAny = j;
            }
        }
        return best >= 0 ? best : bestAny;
    }

    // ---- flying ----

    private void fly(int i, double dt) {
        AirCard c = card[i];
        double wx, wy, wz, speed;
        if (fleeing[side[i]]) {
            // Away from the fight, flat out.
            double dx = x[i] - centreX, dz = z[i] - centreZ, d = Math.max(1, Math.hypot(dx, dz));
            wx = dx / d;
            wy = 0;
            wz = dz / d;
            speed = c.speed;
            if (d > CLEAR) {
                out[i] = 2;
                return;
            }
        } else if (fighter(i)) {
            int f = foe[i] >= 0 && prey(foe[i]) ? foe[i] : -1;
            if (f < 0) {
                // No foe to chase: back over the fight.
                double dx = centreX - x[i], dz = centreZ - z[i], d = Math.max(1e-6, Math.hypot(dx, dz));
                wx = dx / d;
                wy = 0;
                wz = dz / d;
            } else if (time < breakUntil[i]) {
                double v = Math.max(1e-6, Math.sqrt(sq(vx[i], vy[i], vz[i])));
                wx = vx[i] / v;
                wy = Math.max(0, vy[i] / v);
                wz = vz[i] / v;
            } else {
                double dx = x[f] - x[i], dy = y[f] - y[i], dz = z[f] - z[i], d = Math.max(1e-6, Math.sqrt(sq(dx, dy, dz)));
                wx = dx / d;
                wy = dy / d;
                wz = dz / d;
            }
            speed = c.speed; // a fighter never slows: it would fall
        } else {
            double[] goal = goals.get(squad[i]);
            double dx = goal[0] - x[i], dz = goal[2] - z[i], d = Math.hypot(dx, dz);
            if (foe[i] < 0 || d < 20) {
                // On station: broadside on to its foe, slow.
                int f = foe[i] < 0 ? i : foe[i];
                double bx = x[f] - x[i], bz = z[f] - z[i], b = Math.max(1e-6, Math.hypot(bx, bz));
                wx = -bz / b;
                wz = bx / b;
                speed = c.speed * 0.25;
            } else {
                wx = dx / d;
                wz = dz / d;
                speed = c.speed;
            }
            wy = 0;
            vy[i] = Math.clamp((goal[1] - y[i]) * AirHelm.CATCH_UP, -c.climb, c.climb);
        }
        turn(i, wx, wy, wz, speed, Math.toRadians(c.turn) * dt, fighter(i));
        x[i] += vx[i] * dt;
        y[i] += vy[i] * dt;
        z[i] += vz[i] * dt;
    }

    /** Turns a craft's course toward (wx, wy, wz) by at most {@code most} radians, at {@code speed}; airships level. */
    private void turn(int i, double wx, double wy, double wz, double speed, double most, boolean climbs) {
        double v = Math.sqrt(sq(vx[i], climbs ? vy[i] : 0, vz[i]));
        double cx = v < 1e-6 ? wx : vx[i] / v, cy = v < 1e-6 ? wy : (climbs ? vy[i] / v : 0), cz = v < 1e-6 ? wz : vz[i] / v;
        double w = Math.sqrt(sq(wx, wy, wz));
        if (w < 1e-6) {
            wx = cx;
            wy = cy;
            wz = cz;
        } else {
            wx /= w;
            wy /= w;
            wz /= w;
        }
        double angle = Math.acos(Math.clamp(cx * wx + cy * wy + cz * wz, -1, 1));
        double t = angle <= most ? 1 : most / angle;
        double nx = cx + (wx - cx) * t, ny = cy + (wy - cy) * t, nz = cz + (wz - cz) * t;
        double len = Math.max(1e-6, Math.sqrt(sq(nx, ny, nz)));
        vx[i] = nx / len * speed;
        vz[i] = nz / len * speed;
        if (climbs) {
            vy[i] = Math.clamp(ny / len * speed, -card[i].climb, card[i].climb);
        }
    }

    // ---- guns ----

    private void fire(int i, double dt) {
        reload[i] -= dt;
        if (reload[i] > 0 || fleeing[side[i]]) {
            return;
        }
        AirCard c = card[i];
        int f = fighter(i) ? foe[i] : nearestInReach(i);
        if (f < 0 || !prey(f)) {
            return;
        }
        double dx = x[f] - x[i], dy = y[f] - y[i], dz = z[f] - z[i], d = Math.sqrt(sq(dx, dy, dz));
        if (d > c.gunRange || c.arc < 360 && !bears(i, dx, dy, dz, d)) {
            return;
        }
        reload[i] = c.reload;
        double chance = c.accuracy * (1 - 0.5 * d / c.gunRange) * (fighter(f) && !fighter(i) ? SMALL_TARGET : 1);
        int hits = 0;
        for (int g = 0; g < c.guns; g++) {
            if (random.nextDouble() < chance) {
                hits++;
            }
        }
        if (hits > 0) {
            hp[f] -= hits * Calibre.through(c.gunDamage, armour(card[f], dy));
            breakUntil[f] = time + BREAK_AWAY;
            if (hp[f] <= 0) {
                out[f] = 1;
            }
        }
    }

    /** Whether a foe at (dx, dy, dz), {@code d} off, is within the craft's guns' arc about its course. */
    private boolean bears(int i, double dx, double dy, double dz, double d) {
        double v = Math.sqrt(sq(vx[i], vy[i], vz[i]));
        double cos = v < 1e-6 ? 1 : (vx[i] * dx + vy[i] * dy + vz[i] * dz) / (v * d);
        return cos >= Math.cos(Math.toRadians(card[i].arc / 2));
    }

    /** The nearest foe within its guns' reach, by the grid; -1 if none. */
    private int nearestInReach(int i) {
        double reach = card[i].gunRange;
        int cx = cell(x[i]), cz = cell(z[i]), r = (int) Math.ceil(reach / CELL);
        int best = -1;
        double bestD = reach * reach;
        for (int gx = cx - r; gx <= cx + r; gx++) {
            for (int gz = cz - r; gz <= cz + r; gz++) {
                int key = slot(gx, gz);
                for (int k = start[key]; k < start[key + 1]; k++) {
                    int j = order[k];
                    if (side[j] != side[i] && cellX[j] == gx && cellZ[j] == gz) {
                        double d = sq(x[j] - x[i], y[j] - y[i], z[j] - z[i]);
                        if (d < bestD) {
                            bestD = d;
                            best = j;
                        }
                    }
                }
            }
        }
        return best;
    }

    // ---- the grid: craft in the fight sorted by cell (a counting sort into hashed slots) ----

    private static final int SLOTS = 4096;
    private final int[] start = new int[SLOTS + 1];
    private int[] order = new int[64], cellX = new int[64], cellZ = new int[64];

    private void buildGrid() {
        Arrays.fill(start, 0);
        for (int i = 0; i < n; i++) {
            cellX[i] = cell(x[i]);
            cellZ[i] = cell(z[i]);
            if (in(i)) {
                start[slot(cellX[i], cellZ[i]) + 1]++;
            }
        }
        for (int s = 0; s < SLOTS; s++) {
            start[s + 1] += start[s];
        }
        int[] fill = Arrays.copyOf(start, SLOTS);
        for (int i = 0; i < n; i++) {
            if (in(i)) {
                order[fill[slot(cellX[i], cellZ[i])]++] = i;
            }
        }
    }

    private static int cell(double v) {
        return (int) Math.floor(v / CELL);
    }

    private static int slot(int gx, int gz) {
        return ((gx * 73856093) ^ (gz * 19349663)) & (SLOTS - 1);
    }

    private static double sq(double a, double b, double c) {
        return a * a + b * b + c * c;
    }

    private void grow() {
        int size = side.length * 2;
        side = Arrays.copyOf(side, size);
        card = Arrays.copyOf(card, size);
        x = Arrays.copyOf(x, size);
        y = Arrays.copyOf(y, size);
        z = Arrays.copyOf(z, size);
        vx = Arrays.copyOf(vx, size);
        vy = Arrays.copyOf(vy, size);
        vz = Arrays.copyOf(vz, size);
        hp = Arrays.copyOf(hp, size);
        reload = Arrays.copyOf(reload, size);
        breakUntil = Arrays.copyOf(breakUntil, size);
        foe = Arrays.copyOf(foe, size);
        squad = Arrays.copyOf(squad, size);
        out = Arrays.copyOf(out, size);
        order = Arrays.copyOf(order, size);
        cellX = Arrays.copyOf(cellX, size);
        cellZ = Arrays.copyOf(cellZ, size);
    }

    /** A levitite hull's armour, in damage taken off each hit, times its card's armour value. shortcut: a guess. */
    static final double ARMOUR_POINTS = 4;

    /**
     * The armour a shot from {@code dy} below the target ({@code dy} the target's height less the shooter's) meets: its
     * top when fired on from above, its belly from below. Only levitite hulls carry rated armour; others none (as before).
     */
    static double armour(AirCard target, double dy) {
        return target.levitite() ? ARMOUR_POINTS * (dy < 0 ? target.armourTop : target.armourBelly) : 0;
    }
}
