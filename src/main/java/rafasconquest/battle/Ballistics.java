package rafasconquest.battle;

import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;

/**
 * Gunnery for Create Big Cannons' shells: the elevation that lands a shell on a point, and the lead that meets a moving
 * target from a moving gun. Shells fly as Big Cannons flies them, tick by tick: drag along the shell's path
 * ({@code drag × speed}, or × speed² when quadratic, never more than the speed), gravity down, and the shell moves by its
 * velocity plus half that force. Solved in the world, where up is up, and only then turned into the mount's own frame
 * ({@link #mountAngles}), so a ship's roll and pitch never throw a shot off. Idea and yaw convention after Create: Radars
 * (MIT); the flight is solved by stepping it rather than by its continuous-drag formula.
 * Units: blocks and ticks; gravity is negative (Big Cannons' sign).
 */
public final class Ballistics {
    /** Longest flight looked at (ticks): 30 s. */
    static final int MAX_TICKS = 600;
    /** Elevations scanned for a crossing (degrees), then each crossing is halved down to well under a hundredth. */
    private static final double SCAN_FROM = -60, SCAN_TO = 89, SCAN_STEP = 2.5;
    private static final int HALVINGS = 16; // 2.5° / 2^16: well under a ten-thousandth of a degree
    /** Lead corrections tried, and the miss (blocks) good enough to stop at. */
    private static final int CORRECTIONS = 6;
    private static final double CLOSE_ENOUGH = 0.2;

    /** A shell's flight: muzzle speed, gravity (negative) and drag, blocks a tick. */
    public record Shell(double speed, double gravity, double drag, boolean quadratic) {
    }

    /** A firing solution: the world direction to lay the bore along (unit), its elevation (degrees) and the flight (ticks). */
    public record Solution(Vector3d bore, double elevation, double ticks) {
    }

    private Ballistics() {
    }

    /** One tick of a shell's flight, as Big Cannons moves it: position and velocity {x, y, z}, changed in place. */
    static void step(double[] p, double[] v, Shell s) {
        double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        double drag = s.drag() * speed;
        if (s.quadratic()) {
            drag *= speed;
        }
        drag = speed == 0 ? 0 : Math.min(drag, speed) / speed;
        double fx = -v[0] * drag, fy = -v[1] * drag + s.gravity(), fz = -v[2] * drag;
        p[0] += v[0] + fx / 2;
        p[1] += v[1] + fy / 2;
        p[2] += v[2] + fz / 2;
        v[0] += fx;
        v[1] += fy;
        v[2] += fz;
    }

    /**
     * The height (above the muzzle) at which a shell fired at {@code elevation} degrees, from a still gun, passes
     * {@code horizontal} blocks out; NaN if it never gets there. Once falling below {@code floor} it can't come back up:
     * that height is answered at once, as under the floor it would only be lower (most of a solve's time was shells flown
     * on to the ground, 2026-11-29: 2 ms a solve).
     */
    static double heightAt(Shell s, double elevation, double horizontal, double floor) {
        double a = Math.toRadians(elevation);
        double[] p = {0, 0, 0};
        double[] v = {Math.cos(a) * s.speed(), Math.sin(a) * s.speed(), 0};
        for (int t = 0; t < MAX_TICKS; t++) {
            double x0 = p[0], y0 = p[1];
            step(p, v, s);
            if (p[0] >= horizontal) {
                return y0 + (p[1] - y0) * (horizontal - x0) / (p[0] - x0);
            }
            if (v[1] < 0 && p[1] < floor) {
                return p[1];
            }
            if (v[0] < 1e-4) {
                return Double.NaN; // stalled, falling straight down
            }
        }
        return Double.NaN;
    }

    /** {@link #farthest}'s answers by shell and rise (in steps of {@link #RISE_STEP} blocks): many guns ask each tick. */
    private static final java.util.Map<Object, Double> FARTHEST = new java.util.concurrent.ConcurrentHashMap<>();
    private static final double RISE_STEP = 8;

    /**
     * The elevation (degrees) that carries a shell from a still gun farthest out before it falls to {@code rise} blocks
     * above the muzzle: a target past its reach is laid on so, its shots falling as near it as they can.
     */
    public static double farthest(Shell s, double rise) {
        long step = Math.round(rise / RISE_STEP);
        return FARTHEST.computeIfAbsent(java.util.List.of(s, step), k -> {
            double best = 0, far = -1;
            for (double at = 0; at <= 60; at += 1) {
                double a = Math.toRadians(at);
                double[] p = {0, 0, 0};
                double[] v = {Math.cos(a) * s.speed(), Math.sin(a) * s.speed(), 0};
                for (int t = 0; t < MAX_TICKS && !(v[1] < 0 && p[1] < step * RISE_STEP); t++) {
                    step(p, v, s);
                }
                if (p[0] > far) {
                    far = p[0];
                    best = at;
                }
            }
            return best;
        });
    }

    /**
     * Every elevation (degrees, lowest first) that lands a shell from a still gun {@code horizontal} blocks out and
     * {@code rise} blocks up: usually a low shot and a high lob; none when out of range.
     */
    public static List<Double> elevations(Shell s, double horizontal, double rise) {
        return elevations(s, horizontal, rise, false);
    }

    /** As {@link #elevations}, stopping at the low shot when {@code lowOnly}: the lob's long flights are most of a scan. */
    static List<Double> elevations(Shell s, double horizontal, double rise, boolean lowOnly) {
        List<Double> found = new ArrayList<>();
        if (s.speed() <= 0 || horizontal <= 0) {
            return found;
        }
        double prevAt = SCAN_FROM, prev = heightAt(s, prevAt, horizontal, rise) - rise;
        for (double at = SCAN_FROM + SCAN_STEP; at <= SCAN_TO; at += SCAN_STEP) {
            double here = heightAt(s, at, horizontal, rise) - rise;
            if (Double.isFinite(prev) && Double.isFinite(here) && (prev <= 0) != (here <= 0)) {
                double lo = prevAt, hi = at, atLo = prev;
                for (int i = 0; i < HALVINGS; i++) {
                    double mid = (lo + hi) / 2, atMid = heightAt(s, mid, horizontal, rise) - rise;
                    if (!Double.isFinite(atMid)) {
                        break;
                    }
                    if ((atMid <= 0) == (atLo <= 0)) {
                        lo = mid;
                        atLo = atMid;
                    } else {
                        hi = mid;
                    }
                }
                found.add((lo + hi) / 2);
                if (lowOnly) {
                    break;
                }
            }
            prevAt = at;
            prev = here;
        }
        return found;
    }

    /**
     * Where to lay a gun at {@code muzzle} moving at {@code gunVelocity} (its shell carries that velocity too, as Big
     * Cannons gives a ship's shots its motion) so its shell meets a target now at {@code target} moving steadily at
     * {@code targetVelocity}; the low shot, or the high lob. Null when out of range.
     */
    public static Solution aim(Shell s, Vector3d muzzle, Vector3d gunVelocity, Vector3d target, Vector3d targetVelocity, boolean lob) {
        Vector3d aimAt = new Vector3d(target);
        Solution best = null;
        for (int i = 0; i < CORRECTIONS; i++) {
            double dx = aimAt.x - muzzle.x, dz = aimAt.z - muzzle.z, horizontal = Math.hypot(dx, dz);
            List<Double> found = elevations(s, horizontal, aimAt.y - muzzle.y, !lob);
            if (found.isEmpty()) {
                return best;
            }
            double elevation = lob ? found.get(found.size() - 1) : found.get(0);
            double a = Math.toRadians(elevation);
            Vector3d bore = new Vector3d(Math.cos(a) * dx / horizontal, Math.sin(a), Math.cos(a) * dz / horizontal);
            double[] meet = closest(s, muzzle, new Vector3d(bore).mul(s.speed()).add(gunVelocity), target, targetVelocity);
            best = new Solution(bore, elevation, meet[3]);
            // Aim off by the miss: where the target was then, less where the shell passed.
            double mx = target.x + targetVelocity.x * meet[3] - meet[0];
            double my = target.y + targetVelocity.y * meet[3] - meet[1];
            double mz = target.z + targetVelocity.z * meet[3] - meet[2];
            if (Math.sqrt(mx * mx + my * my + mz * mz) < CLOSE_ENOUGH) {
                break;
            }
            aimAt.add(mx, my, mz);
        }
        return best;
    }

    /**
     * Flies a shell from {@code from} at {@code velocity} and finds where it comes closest to a target at {@code target}
     * moving at {@code targetVelocity}: {x, y, z of the shell then, the time in ticks, the distance}. Within a tick both
     * are taken to move straight, so the closest point isn't missed between ticks.
     */
    static double[] closest(Shell s, Vector3d from, Vector3d velocity, Vector3d target, Vector3d targetVelocity) {
        double[] p = {from.x, from.y, from.z};
        double[] v = {velocity.x, velocity.y, velocity.z};
        double[] best = {p[0], p[1], p[2], 0, Double.MAX_VALUE};
        for (int t = 0; t < MAX_TICKS; t++) {
            double ax = p[0], ay = p[1], az = p[2];
            step(p, v, s);
            // Target less shell, at the start of this tick and its change over the tick; closest at k in 0..1.
            double rx = target.x + targetVelocity.x * t - ax, ry = target.y + targetVelocity.y * t - ay, rz = target.z + targetVelocity.z * t - az;
            double cx = targetVelocity.x - (p[0] - ax), cy = targetVelocity.y - (p[1] - ay), cz = targetVelocity.z - (p[2] - az);
            double cc = cx * cx + cy * cy + cz * cz;
            double k = cc == 0 ? 0 : Math.clamp(-(rx * cx + ry * cy + rz * cz) / cc, 0, 1);
            double gx = rx + cx * k, gy = ry + cy * k, gz = rz + cz * k, gap = Math.sqrt(gx * gx + gy * gy + gz * gz);
            if (gap < best[4]) {
                best = new double[]{ax + (p[0] - ax) * k, ay + (p[1] - ay) * k, az + (p[2] - az) * k, t + k, gap};
            } else if (gap > best[4] + 64) {
                break; // well past and drawing away
            }
        }
        return best;
    }

    /**
     * A Big Cannons mount's yaw and pitch (degrees, its own frame) to lay its bore along world direction {@code bore},
     * on a ship turned {@code ship} (null on land). Yaw as Big Cannons counts it: a quarter turn and a half from
     * atan2(z, x).
     */
    public static float[] mountAngles(Quaterniondc ship, Vector3d bore) {
        Vector3d d = new Vector3d(bore).normalize();
        if (ship != null) {
            ship.transformInverse(d);
        }
        double yaw = (Math.toDegrees(Math.atan2(d.z, d.x)) + 270) % 360; // atan2 is above -180, so never negative
        double pitch = Math.toDegrees(Math.asin(Math.clamp(d.y, -1, 1)));
        return new float[]{(float) yaw, (float) pitch};
    }

    /**
     * How far (radians) a turret turned {@code turret} must still turn about its own up to bring its gun, laid at
     * {@code restYaw} in it, round to {@code bore}: positive the way a right-handed turn about its up goes.
     */
    public static double turretError(Quaterniondc turret, double restYaw, Vector3d bore) {
        return turnAbout(turret.transform(new Vector3d(0, 1, 0)), mountBore(turret, restYaw, 0), bore);
    }

    /**
     * A bore this near a turret's own up (a Sponson's: straight out of the side) has no bearing worth turning to: any turn
     * lays its barrel there by elevation alone, and chasing it would flip the turret half round as the aim crosses it.
     */
    public static final double TURRET_HOLD = Math.sin(Math.toRadians(5));

    /**
     * How far (radians, right-handed about unit {@code up}) direction {@code from} must turn about {@code up} to come over
     * {@code to}, both laid flat across {@code up}; 0 when either lies within {@link #TURRET_HOLD} of it.
     */
    public static double turnAbout(Vector3dc up, Vector3dc from, Vector3dc to) {
        Vector3d f = new Vector3d(from).normalize(), b = new Vector3d(to).normalize();
        f.fma(-f.dot(up), up);
        b.fma(-b.dot(up), up);
        if (f.length() < TURRET_HOLD || b.length() < TURRET_HOLD) {
            return 0;
        }
        return Math.atan2(up.dot(new Vector3d(f).cross(b)), f.dot(b));
    }

    /** The world direction a mount laid at {@code yaw}, {@code pitch} ({@link #mountAngles}' terms) points along. */
    public static Vector3d mountBore(Quaterniondc ship, double yaw, double pitch) {
        double a = Math.toRadians(yaw - 270), p = Math.toRadians(pitch);
        Vector3d d = new Vector3d(Math.cos(a) * Math.cos(p), Math.sin(p), Math.sin(a) * Math.cos(p));
        return ship == null ? d : ship.transform(d);
    }
}
