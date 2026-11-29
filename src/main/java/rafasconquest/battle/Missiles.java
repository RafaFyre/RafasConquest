package rafasconquest.battle;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

/**
 * The Levitite Age's missiles, without Minecraft (HighFleet's, {@code highfleet.fandom.com/wiki/Armament}):
 * <ul>
 *   <li><b>Heat-seekers</b> (anti-ship) sit {@link #RAIL} seconds on their launcher, where they can already be shot
 *   off, then climb to speed and steer for their target. Flares beat them, but only timed right: popped while the
 *   missile is {@link #FLARE_NEAR}–{@link #FLARE_FAR} blocks off, it turns for them; too soon and they burn out first,
 *   too late and it can't turn in time.</li>
 *   <li><b>Anti-air missiles</b> fly themselves at the nearest incoming missile or fighter and burst in a ball of
 *   shrapnel ({@link #SHRAPNEL} blocks) that takes every enemy missile inside it, a fighter formation of three at once.</li>
 *   <li><b>Interception</b>: a ship's point defence and proximity flak each have a chance a second to knock down a
 *   missile within reach (on its rail too), the light guns best.</li>
 * </ul>
 * Targets are anything with an id and a position ({@link #step}'s lookup). shortcut: all numbers are guesses.
 */
public final class Missiles {
    public enum Kind { HEAT, AA }

    /** Seconds on the rail, top speeds (blocks a second), acceleration, turn (radians a second), and fuel (seconds). */
    public static final double RAIL = 1.2, HEAT_SPEED = 117, AA_SPEED = 169, ACCEL = 120, HEAT_TURN = 1.6, AA_TURN = 3.5;
    /** How far (blocks) a ship launches a heat-seeker at its target (the user's, 2026-11-26). */
    public static final double RANGE = 2000;
    /** Fuel enough to fly {@link #RANGE} at a heat-seeker's speed, and some to turn after its target. */
    public static final double FUEL = RANGE / HEAT_SPEED + 4;
    /** A hit: within this of its target. A heat-seeker's warhead's damage (hits, as cards count them). */
    public static final double HIT = 4, DAMAGE = 120;
    /** The flare window, blocks off, and how long a flare burns (seconds). */
    public static final double FLARE_NEAR = 20, FLARE_FAR = 90, FLARE_BURN = 2.5;
    /** An anti-air missile's shrapnel reach. */
    public static final double SHRAPNEL = 9;
    /** Reach of a ship's point defence against missiles, and the chance a second of each light (CIWS) and heavier (flak) gun. */
    public static final double DEFENCE_REACH = 160, CIWS_KILL = 0.35, FLAK_KILL = 0.15;

    public static final class Missile {
        public final int id;
        public final Kind kind;
        public final Object shooter;
        public Object target;
        public double x, y, z, vx, vy, vz, rail, age;
        /** Seconds left climbing straight out of its cell before it steers (a real missile's, launched from a ship's deck). */
        public double climb;
        /** Lured by a flare: it flies on blind, lost. */
        public boolean decoyed;
        /** How near (blocks) a heat-seeker bursts on its target: {@link #HIT}, more on a fighter (a proximity fuze). */
        public double fuze = HIT;

        Missile(int id, Kind kind, Object shooter, Object target, double x, double y, double z, double vx, double vy, double vz) {
            this.id = id;
            this.kind = kind;
            this.shooter = shooter;
            this.target = target;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.rail = kind == Kind.HEAT ? RAIL : 0;
        }

        public double speed() {
            return Math.sqrt(vx * vx + vy * vy + vz * vz);
        }

        double distanceTo(double[] p) {
            double dx = p[0] - x, dy = p[1] - y, dz = p[2] - z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    /** What happened to a missile this step: it hit, was shot down, was decoyed by flares, or ran out of fuel. */
    public record Event(Missile missile, String what, Object victim) {
    }

    private final List<Missile> flying = new ArrayList<>();
    private int nextId;

    public List<Missile> flying() {
        return flying;
    }

    /** Launches a missile from (x, y, z) moving at the launcher's velocity (vx, vy, vz). */
    public Missile launch(Kind kind, Object shooter, Object target, double x, double y, double z, double vx, double vy, double vz) {
        Missile m = new Missile(nextId++, kind, shooter, target, x, y, z, vx, vy, vz);
        flying.add(m);
        return m;
    }

    /** Takes missile {@code m} out of the sky (a real one that struck something itself); false if it wasn't flying. */
    public boolean remove(Missile m) {
        return flying.remove(m);
    }

    /** {@code who} pops flares at {@code at}: each heat-seeker on them within the window turns for the flares. How many lured. */
    public int flares(Object who, double[] at) {
        int lured = 0;
        for (Missile m : flying) {
            if (m.kind == Kind.HEAT && !m.decoyed && who.equals(m.target) && m.rail <= 0) {
                double d = m.distanceTo(at);
                if (d >= FLARE_NEAR && d <= FLARE_FAR) {
                    m.decoyed = true;
                    lured++;
                }
            }
        }
        return lured;
    }

    /**
     * One step of {@code dt} seconds. {@code where} gives a target's position {x, y, z} (null once gone). {@code defence}
     * lists each ship's point defence: its position, how many light and heavier guns, and whose side (a missile isn't
     * shot at by its own shooter's side, {@code sameSide}). What happened, for the caller to act on.
     */
    public List<Event> step(double dt, Function<Object, double[]> where, List<Defence> defence,
                            java.util.function.BiPredicate<Object, Object> sameSide, Random random) {
        List<Event> events = new ArrayList<>();
        List<Missile> burst = new ArrayList<>();
        for (Iterator<Missile> it = flying.iterator(); it.hasNext(); ) {
            Missile m = it.next();
            m.age += dt;
            // shot down by a ship's guns, on its rail or in flight
            Defence killer = null;
            for (Defence d : defence) {
                if (sameSide.test(d.owner, m.shooter)) {
                    continue;
                }
                double dx = d.x - m.x, dy = d.y - m.y, dz = d.z - m.z;
                if (dx * dx + dy * dy + dz * dz > DEFENCE_REACH * DEFENCE_REACH) {
                    continue;
                }
                double survive = Math.pow(1 - CIWS_KILL * dt, d.light) * Math.pow(1 - FLAK_KILL * dt, d.heavy);
                if (random.nextDouble() > survive) {
                    killer = d;
                    break;
                }
            }
            if (killer != null) {
                events.add(new Event(m, "shot down", killer.owner));
                it.remove();
                continue;
            }
            if (m.rail > 0) {
                m.rail -= dt;
                double[] on = where.apply(m.shooter); // still on its launcher, going where it goes
                if (on != null) {
                    m.x = on[0];
                    m.y = on[1] + 2;
                    m.z = on[2];
                }
                continue;
            }
            if (m.age > FUEL + RAIL) {
                events.add(new Event(m, "spent", null));
                it.remove();
                continue;
            }
            m.climb -= dt;
            double[] aim = m.decoyed || m.climb > 0 || m.target == null ? null : where.apply(m.target); // climbing: straight on, speeding up
            double top = m.kind == Kind.AA ? AA_SPEED : HEAT_SPEED, turn = m.kind == Kind.AA ? AA_TURN : HEAT_TURN;
            steer(m, aim, top, turn, dt);
            m.x += m.vx * dt;
            m.y += m.vy * dt;
            m.z += m.vz * dt;
            if (aim != null && m.distanceTo(aim) <= (m.kind == Kind.AA ? SHRAPNEL * 0.5 : m.fuze)) {
                if (m.kind == Kind.AA) {
                    burst.add(m);
                } else {
                    events.add(new Event(m, "hit", m.target));
                }
                it.remove();
            }
        }
        // an anti-air missile's shrapnel takes every enemy missile near its burst; its own side's fly through
        for (Missile aa : burst) {
            events.add(new Event(aa, "burst", aa.target));
            for (Iterator<Missile> it = flying.iterator(); it.hasNext(); ) {
                Missile m = it.next();
                if (!sameSide.test(aa.shooter, m.shooter) && m.distanceTo(new double[]{aa.x, aa.y, aa.z}) <= SHRAPNEL) {
                    events.add(new Event(m, "shot down", aa.shooter));
                    it.remove();
                }
            }
        }
        return events;
    }

    /** Turns a missile toward {@code aim} at most {@code turn} radians a second and speeds it toward {@code top}. */
    static void steer(Missile m, double[] aim, double top, double turn, double dt) {
        double speed = Math.min(top, m.speed() + ACCEL * dt);
        double hx, hy, hz;
        double s = m.speed();
        if (s < 1e-6) {
            hx = 0;
            hy = 1;
            hz = 0; // straight up off the rail
        } else {
            hx = m.vx / s;
            hy = m.vy / s;
            hz = m.vz / s;
        }
        if (aim != null) {
            double dx = aim[0] - m.x, dy = aim[1] - m.y, dz = aim[2] - m.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > 1e-6) {
                dx /= d;
                dy /= d;
                dz /= d;
                double dot = Math.max(-1, Math.min(1, hx * dx + hy * dy + hz * dz)), angle = Math.acos(dot), most = turn * dt;
                double k = angle <= most ? 1 : most / angle;
                hx += (dx - hx) * k;
                hy += (dy - hy) * k;
                hz += (dz - hz) * k;
                double n = Math.sqrt(hx * hx + hy * hy + hz * hz);
                hx /= n;
                hy /= n;
                hz /= n;
            }
        }
        m.vx = hx * speed;
        m.vy = hy * speed;
        m.vz = hz * speed;
    }

    /** A ship's point defence: where it is, its light (CIWS) and heavier (flak) guns, and whose it is. */
    public record Defence(Object owner, double x, double y, double z, int light, int heavy) {
    }
}
