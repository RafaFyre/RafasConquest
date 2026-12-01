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
    /** An air battle starts this far above the ground under its site (the lord's rule); a Levitite one much higher,
     * clear of the land it fights in 3D over (the user's, 2026-12-01). */
    public static final double ABOVE_GROUND = 200, LEVITITE_ABOVE_GROUND = 1500;
    /** Squadrons: fighters and airships both fly in threes. */
    static final int FIGHTER_FLIGHT = 3, AIRSHIP_FLIGHT = 3; // fighters in threes: the user's, 2026-11-26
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
    /** A fighter's job ({@link Job}); until when a craft is rattled (its engines overheated dodging a rocket run); its missiles, AA and when it may fire each next. */
    private byte[] job = new byte[64];
    private double[] rattled = new double[64], nextMissile = new double[64], nextAa = new double[64];
    private int[] missilesLeft = new int[64], aaLeft = new int[64];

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

    /** The height an air battle starts at over ground at {@code groundY}; {@code levitite} its own, much higher. */
    public static double altitude(double groundY, boolean levitite) {
        return groundY + (levitite ? LEVITITE_ABOVE_GROUND : ABOVE_GROUND);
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
        this.missilesLeft[i] = card.missiles;
        this.aaLeft[i] = card.aaMissiles;
        this.nextMissile[i] = random.nextDouble() * MISSILE_EVERY;
        this.parkedOn[i] = -1;
        return i;
    }

    // ---- fighters parked on their carriers until they launch (the user's, 2026-11-26: the carrier first, then its fighters on top) ----

    private int[] parkedOn = new int[64];
    private double[] launchAt = new double[64], offX = new double[64], offY = new double[64], offZ = new double[64];

    /** Craft {@code i} (a fighter) rides parked on carrier {@code carrier} where it is now, until {@code at} seconds in, then launches. */
    public void park(int i, int carrier, double at) {
        parkedOn[i] = carrier;
        launchAt[i] = at;
        offX[i] = x[i] - x[carrier];
        offY[i] = y[i] - y[carrier];
        offZ[i] = z[i] - z[carrier];
    }

    /** The carrier craft {@code i} is parked on now, or -1 (launched, or never parked). */
    public int parkedOn(int i) {
        return parkedOn[i] >= 0 && time < launchAt[i] ? parkedOn[i] : -1;
    }

    /** A parked fighter this step: on its carrier's deck, moving with it; gone with it if it falls first; true while parked. */
    private boolean parked(int i) {
        int c = parkedOn(i);
        if (c < 0) {
            parkedOn[i] = -1;
            return false;
        }
        if (!in(c)) {
            out[i] = 1; // lost with its carrier
            return true;
        }
        x[i] = x[c] + offX[i];
        y[i] = y[c] + offY[i];
        z[i] = z[c] + offZ[i];
        vx[i] = vx[c];
        vy[i] = vy[c];
        vz[i] = vz[c];
        return true;
    }

    /** Puts every craft added into squadrons: each side's fighters and its airships in threes, in the order added. */
    public void formUp() {
        squads.clear();
        goals.clear();
        floor = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            floor = Math.min(floor, y[i] - FLOOR_BELOW);
        }
        fighterSquads[0] = fighterSquads[1] = 0;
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
        // Fighter squadrons take turns at the jobs, side by side: escort, rocket strike (its leader the bait), interception, screen.
        Job fighterJob = Job.values()[fighterSquads[side[members[0]]]++ % 4];
        for (int i : members) {
            squad[i] = squads.size();
            job[i] = (byte) (fighter(i) ? fighterJob.ordinal() : Job.ESCORT.ordinal());
        }
        if (fighter(members[0]) && fighterJob == Job.STRIKE) {
            job[members[0]] = (byte) Job.BAIT.ordinal();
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
            if (in(i) && !parked(i)) {
                fly(i, dt);
            }
        }
        for (int i = 0; i < n; i++) {
            if (in(i) && parkedOn(i) < 0) {
                fire(i, dt);
                missilesAndAa(i);
            }
        }
        flyMissiles(dt);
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
        for (int s = 0; s < 2; s++) {
            flagship[s] = biggest(s);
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
                    foe[i] = fighters ? jobFoe(i) : nearestFoe(i, false);
                }
            }
            if (!fighters && foe[lead] >= 0) {
                // Airships: a station at three quarters of their guns' reach from their foe, off its beam, above it.
                int f = foe[lead];
                double dx = x[lead] - x[f], dz = z[lead] - z[f], d = Math.max(1, Math.hypot(dx, dz));
                // A missile boat or a carrier holds well back of the gun line (the user's, 2026-11-26); others at three quarters of their guns' reach.
                double reach = card[lead].kind == AirCard.Kind.CARRIER ? CARRIER_STANDOFF
                        : card[lead].missiles >= SUPPORT_MISSILES ? SUPPORT_STANDOFF : card[lead].gunRange * 0.75;
                double[] goal = goals.get(q);
                if (card[lead].levitite()) {
                    // A Levitite squadron holds its station in three dimensions (the user's, 2026-11-26): its bearing off
                    // the foe turned by its place among its side's squadrons, and its own height tier above or below it.
                    double[] s = station(q);
                    double turn = Math.atan2(dz, dx) + s[0];
                    goal[0] = x[f] + Math.cos(turn) * reach;
                    goal[2] = z[f] + Math.sin(turn) * reach;
                    goal[1] = Math.min(card[lead].ceiling, Math.max(floor, y[f] + s[1]));
                    continue;
                }
                goal[0] = x[f] + dx / d * reach;
                goal[2] = z[f] + dz / d * reach;
                goal[1] = Math.min(card[lead].ceiling, Math.max(y[lead], y[f] + 10));
            }
        }
    }

    /** Bearings off the foe (radians either side of straight at it) and height tiers (blocks over it) Levitite squadrons take in turn. */
    static final double[] STATION_TURN = {0, 0.45, -0.45, 0.9, -0.9};
    static final double[] STATION_TIER = {10, 45, -25, 70, -45};
    /** The lowest a station may be: this far under the lowest craft as the battle formed up. */
    static final double FLOOR_BELOW = 60;
    private double floor = Double.NEGATIVE_INFINITY;

    /** Squadron {@code q}'s station: {its turn off the line to its foe, its height over the foe}, in turn round the tables. */
    static double[] station(int q) {
        return new double[]{STATION_TURN[q % STATION_TURN.length], STATION_TIER[(q / 2 + q) % STATION_TIER.length]};
    }

    /** The nearest enemy in the fight, of any kind; -1 if none. */
    private int nearestAny(int i) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int j = 0; j < n; j++) {
            double d = sq(x[j] - x[i], y[j] - y[i], z[j] - z[i]);
            if (side[j] != side[i] && prey(j) && d < bestD) {
                bestD = d;
                best = j;
            }
        }
        return best;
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
            } else if (guards(i) && sq(x[f] - x[guarded(i)], 0, z[f] - z[guarded(i)]) > GUARD * GUARD) {
                // an interceptor or screen keeps by its flagship, between it and the foe, until a foe comes near
                int g = guarded(i);
                double ex = x[f] - x[g], ez = z[f] - z[g], e = Math.max(1, Math.hypot(ex, ez));
                double gx = x[g] + ex / e * GUARD * 0.5 - x[i], gy = y[g] + 20 - y[i], gz = z[g] + ez / e * GUARD * 0.5 - z[i];
                double d = Math.max(1e-6, Math.sqrt(sq(gx, gy, gz)));
                wx = gx / d;
                wy = gy / d;
                wz = gz / d;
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
            speed = c.speed * (job[i] == Job.BAIT.ordinal() ? BAIT_LEAD : 1); // a fighter never slows: it would fall; the bait runs ahead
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
        double chance = c.accuracy * (1 - 0.5 * d / c.gunRange) * (fighter(f) && !fighter(i) ? SMALL_TARGET : 1)
                * (time < rattled[f] ? RATTLED : 1);
        int hits = 0;
        for (int g = 0; g < c.guns; g++) {
            if (random.nextDouble() < chance) {
                hits++;
            }
        }
        if (hits > 0) {
            hp[f] -= hits * Calibre.through(c.gunDamage, armour(card[f], dy) / c.heavyClass); // a class N heavy pierces N times the armour
            breakUntil[f] = time + BREAK_AWAY;
            if (fighter(i) && !fighter(f) && (job[i] == Job.STRIKE.ordinal() || job[i] == Job.BAIT.ordinal())) {
                rattled[f] = time + RATTLE; // a rocket run: it overheats its engines dodging, a sitting duck for the next
            }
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

    // ---- fighters' jobs, missiles and anti-air (the Levitite Age, HighFleet-style) ----

    /**
     * A fighter's job (HighFleet's): ESCORT hunts the foe's fighters; STRIKE makes rocket runs on the foe's lightest
     * ships, overheating them dodging; its leader, the BAIT, runs ahead to draw the anti-air onto itself alone;
     * INTERCEPT keeps by its flagship and shoots down missiles and the fighters that come; SCREEN stands between its
     * flagship and the foe.
     */
    public enum Job { ESCORT, STRIKE, INTERCEPT, SCREEN, BAIT }

    /** Seconds between a ship's missiles; a missile's speed and damage (Missiles'). */
    static final double MISSILE_EVERY = 15, MISSILE_REACH = Missiles.RANGE;
    /** A missile boat (a card carrying this many or more): seconds between its missiles, as LevititeMissiles fires a real one's. */
    static final int SUPPORT_MISSILES = 10;
    static final double SUPPORT_EVERY = 6;
    /** How far off its foe a missile boat and a carrier hold their stations; a missile's burst on a fighter it passes this near. */
    static final double SUPPORT_STANDOFF = 350, CARRIER_STANDOFF = 500, FIGHTER_FUZE = 8;
    /** How long a rocket run rattles a ship, and how much likelier it is hit meanwhile. */
    static final double RATTLE = 6, RATTLED = 1.5;
    /** How much faster the bait runs ahead of its squadron. */
    static final double BAIT_LEAD = 1.15;
    /** How far an interceptor or screen strays from its flagship before it goes back. */
    static final double GUARD = 220;
    /** Anti-air: its reach, seconds between shots, and an interceptor's chance a second to down a missile near it. */
    static final double AA_REACH = 300, AA_EVERY = 4, INTERCEPT_KILL = 0.3, INTERCEPT_REACH = 200;
    /** A ship's guns' chance a second, each, to down a missile closing on it. */
    static final double GUN_KILL = 0.04, GUN_REACH = 160;

    private final int[] fighterSquads = new int[2];
    private final int[] flagship = {-1, -1};
    /** Missiles in flight: shooter, target, and where it is (x, y, z). */
    private final List<double[]> missiles = new ArrayList<>();

    public Job job(int i) {
        return Job.values()[job[i]];
    }

    /** Craft {@code i}'s foe now (its row), or -1 with none. */
    public int foe(int i) {
        return foe[i];
    }

    /** Missiles in flight, for drawing or tests: {shooter, target, x, y, z} each. */
    public List<double[]> missiles() {
        return missiles;
    }

    /** Side {@code s}'s biggest airship in the fight (the one its interceptors and screens keep by), or -1. */
    private int biggest(int s) {
        int best = -1;
        for (int i = 0; i < n; i++) {
            if (side[i] == s && in(i) && !fighter(i) && (best < 0 || card[i].hits > card[best].hits)) {
                best = i;
            }
        }
        return best;
    }

    private boolean guards(int i) {
        return (job[i] == Job.INTERCEPT.ordinal() || job[i] == Job.SCREEN.ordinal()) && guarded(i) >= 0;
    }

    private int guarded(int i) {
        return flagship[side[i]];
    }

    /** A fighter's foe by its job: a striker the foe's lightest airship; any other the nearest fighter, then anything. */
    private int jobFoe(int i) {
        if (job[i] == Job.STRIKE.ordinal() || job[i] == Job.BAIT.ordinal()) {
            int best = -1;
            for (int j = 0; j < n; j++) {
                if (side[j] != side[i] && prey(j) && !fighter(j) && (best < 0 || card[j].hits < card[best].hits)) {
                    best = j;
                }
            }
            if (best >= 0) {
                return best;
            }
        }
        return nearestFoe(i, true);
    }

    /** A levitite ship's missile at its foe when ready, and its anti-air at the nearest enemy fighter or missile. */
    private void missilesAndAa(int i) {
        if (fighter(i) || fleeing[side[i]]) {
            return;
        }
        // A missile boat fires at the nearest enemy, ship or fighter alike (the user's, 2026-11-26); any other at its foe.
        int f = card[i].missiles >= SUPPORT_MISSILES ? nearestAny(i) : foe[i];
        if (missilesLeft[i] > 0 && time >= nextMissile[i] && f >= 0 && prey(f) && Math.sqrt(sq(x[f] - x[i], y[f] - y[i], z[f] - z[i])) < MISSILE_REACH) {
            missiles.add(new double[]{i, f, x[i], y[i] + 2, z[i], time});
            missilesLeft[i]--;
            nextMissile[i] = time + (card[i].missiles >= SUPPORT_MISSILES ? SUPPORT_EVERY : MISSILE_EVERY); // a missile boat fires through the battle
        }
        if (aaLeft[i] <= 0 || time < nextAa[i]) {
            return;
        }
        // an incoming missile first, else the nearest enemy fighter: its shrapnel takes all small things near it
        double[] mark = null;
        double near = AA_REACH * AA_REACH;
        for (double[] m : missiles) {
            double d = sq(m[2] - x[i], m[3] - y[i], m[4] - z[i]);
            if ((int) m[1] == i && d < near) {
                near = d;
                mark = new double[]{m[2], m[3], m[4]};
            }
        }
        if (mark == null) {
            for (int j = 0; j < n; j++) {
                double d = sq(x[j] - x[i], y[j] - y[i], z[j] - z[i]);
                if (side[j] != side[i] && prey(j) && fighter(j) && d < near) {
                    near = d;
                    mark = new double[]{x[j], y[j], z[j]};
                }
            }
        }
        if (mark == null) {
            return;
        }
        aaLeft[i]--;
        nextAa[i] = time + AA_EVERY;
        double r2 = Missiles.SHRAPNEL * Missiles.SHRAPNEL;
        for (int j = 0; j < n; j++) {
            if (side[j] != side[i] && in(j) && fighter(j) && sq(x[j] - mark[0], y[j] - mark[1], z[j] - mark[2]) <= r2) {
                out[j] = 1;
            }
        }
        final double[] at = mark;
        missiles.removeIf(m -> side[(int) m[0]] != side[i] && sq(m[2] - at[0], m[3] - at[1], m[4] - at[2]) <= r2);
    }

    /** Missiles fly straight for their targets; interceptors and the target's guns may down them; a hit does a warhead's damage. */
    private void flyMissiles(double dt) {
        for (java.util.Iterator<double[]> it = missiles.iterator(); it.hasNext(); ) {
            double[] m = it.next();
            int t = (int) m[1];
            if (!in(t)) {
                it.remove();
                continue;
            }
            double dx = x[t] - m[2], dy = y[t] - m[3], dz = z[t] - m[4], d = Math.sqrt(sq(dx, dy, dz));
            double survive = 1;
            for (int j = 0; j < n; j++) {
                if (side[j] != side[t] || !in(j)) {
                    continue;
                }
                double dj = sq(x[j] - m[2], y[j] - m[3], z[j] - m[4]);
                if (fighter(j) && job[j] == Job.INTERCEPT.ordinal() && dj < INTERCEPT_REACH * INTERCEPT_REACH) {
                    survive *= 1 - INTERCEPT_KILL * dt;
                } else if (!fighter(j) && dj < GUN_REACH * GUN_REACH) {
                    survive *= Math.pow(1 - GUN_KILL * dt, card[j].guns);
                }
            }
            if (random.nextDouble() > survive) {
                it.remove();
                continue;
            }
            if (time - m[5] > Missiles.FUEL) {
                it.remove(); // burnt out (a fighter it chased outran it)
                continue;
            }
            double step = Missiles.HEAT_SPEED * dt;
            if (d <= Math.max(step, fighter(t) ? FIGHTER_FUZE : Missiles.HIT)) {
                hp[t] -= Calibre.through(Missiles.DAMAGE, armour(card[t], -dy));
                if (hp[t] <= 0) {
                    out[t] = 1;
                }
                it.remove();
                continue;
            }
            m[2] += dx / d * step;
            m[3] += dy / d * step;
            m[4] += dz / d * step;
        }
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
        job = Arrays.copyOf(job, size);
        rattled = Arrays.copyOf(rattled, size);
        nextMissile = Arrays.copyOf(nextMissile, size);
        nextAa = Arrays.copyOf(nextAa, size);
        missilesLeft = Arrays.copyOf(missilesLeft, size);
        aaLeft = Arrays.copyOf(aaLeft, size);
        order = Arrays.copyOf(order, size);
        cellX = Arrays.copyOf(cellX, size);
        cellZ = Arrays.copyOf(cellZ, size);
        parkedOn = Arrays.copyOf(parkedOn, size);
        launchAt = Arrays.copyOf(launchAt, size);
        offX = Arrays.copyOf(offX, size);
        offY = Arrays.copyOf(offY, size);
        offZ = Arrays.copyOf(offZ, size);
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
