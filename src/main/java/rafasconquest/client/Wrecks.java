package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import rafasconquest.battle.Craters;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lost battle ships breaking apart (the user's lightweight damage, 2026-12-02): when the server says a ship went down
 * (LevititeNet.ShipLost), its far sprite explodes and is drawn as two halves, cut near its middle (Craters#cut), that
 * sag at the break, drift apart and sink, or fall from the sky, burning, then are gone. Render and client thread only.
 */
final class Wrecks {
    /** How long (ticks) a wreck shows. */
    private static final int LIFE = 200;
    /** How near (blocks) a far ship's middle must be to where the server says a ship went down to be that ship. */
    private static final double MATCH = 40;
    /** Most halves' tilt (radians): a sea ship's breaks its back less than a falling airship's. */
    private static final double SEA_SAG = 0.45, AIR_SAG = 0.8;
    /** How fast (blocks a tick) a sea wreck sinks, an air wreck's fall's pull, and the halves' drift apart. */
    private static final double SINK = 0.04, FALL = 0.015, PART = 0.03;
    /** Each smoke puff from a wreck's break comes about every this many ticks. */
    private static final int SMOKE_EVERY = 2;

    /** A wreck: its two halves (each about the break, Craters#cut), where its break was, its heading, and when it went down. */
    private record Wreck(Halves halves, double x, double y, double z, double yaw, boolean air, long born) {
    }

    /** A hull's two halves, each moved so the break is at its z = 0: bow (z ≥ 0) and stern. */
    private record Halves(List<ShipHulls.Part> bow, List<ShipHulls.Part> stern) {
    }

    private static final List<Wreck> WRECKS = new ArrayList<>();
    /** Far ships already wrecked, by their formation's key: no longer drawn whole. */
    private static final Set<Object> GONE = new java.util.HashSet<>();
    /**
     * Each hull's halves, by its drawn parts list: one pair a hull kind and stage, not a ship (their models are never freed,
     * OarFigures). shortcut: cleared past 64 like FAR_OARS; a weak identity map if the card's memory shows.
     */
    private static final Map<List<ShipHulls.Part>, Halves> HALVES = new IdentityHashMap<>();
    private static final Craters.Place<ShipHulls.Part> PLACE = new Craters.Place<>() {
        public int x(ShipHulls.Part p) {
            return p.x();
        }

        public int y(ShipHulls.Part p) {
            return p.y();
        }

        public int z(ShipHulls.Part p) {
            return p.z();
        }
    };

    private Wrecks() {
    }

    /** The server says a battle ship went down with its middle at {@code at}: the far ship there breaks apart. */
    static void lost(Vec3 at) {
        Minecraft mc = Minecraft.getInstance();
        DistantShips.Far ship = null;
        double best = MATCH * MATCH;
        for (DistantShips.Far f : DistantArmyRenderer.shipsThisFrame) {
            double d = at.distanceToSqr(f.x(), f.keelY(), f.z());
            if (f.battle() != null && !f.real() && f.want() != null && d < best) { // shortcut: a real ship's own blocks go down as Sable has them
                best = d;
                ship = f;
            }
        }
        if (ship == null || mc.level == null || !GONE.add(ship.want().key())) {
            return;
        }
        List<ShipHulls.Part> parts = ship.sprite();
        if (HALVES.size() > 64) {
            HALVES.clear();
        }
        int cut = Craters.cut(parts, PLACE);
        Halves halves = HALVES.computeIfAbsent(parts, p -> split(p, cut));
        double sin = Math.sin(ship.yaw()), cos = Math.cos(ship.yaw());
        double x = ship.x() + cut * sin, y = ship.keelY() + ship.lift(), z = ship.z() + cut * cos;
        WRECKS.add(new Wreck(halves, x, y, z, ship.yaw(), ship.want().airship(), mc.level.getGameTime()));
        // The blast that broke it: at the break, and at its worst holes.
        FarSmoke.blast(x, y + 2, z, 4, 0);
        List<double[]> craters = ship.craters();
        for (int k = 0; k < Math.min(4, craters.size()); k++) {
            double[] c = craters.get(k);
            FarSmoke.blast(ship.x() + c[0] * cos + c[2] * sin, y + c[1], ship.z() - c[0] * sin + c[2] * cos, 2.5F, 0);
        }
    }

    private static Halves split(List<ShipHulls.Part> parts, int cut) {
        List<ShipHulls.Part> bow = new ArrayList<>(), stern = new ArrayList<>();
        for (ShipHulls.Part p : parts) {
            ShipHulls.Part moved = new ShipHulls.Part(p.x(), p.y(), p.z() - cut, p.state());
            (p.z() >= cut ? bow : stern).add(moved);
        }
        return new Halves(List.copyOf(bow), List.copyOf(stern));
    }

    /** Whether any wreck is showing. */
    static boolean any() {
        return !WRECKS.isEmpty();
    }

    /** Whether the far ship of formation {@code key} has broken apart: drawn as its wreck, not whole. */
    static boolean gone(Object key) {
        return GONE.contains(key);
    }

    /** Each client tick: wrecks smoke from their break, and go once sunk. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            WRECKS.clear();
            GONE.clear();
            return;
        }
        long now = mc.level.getGameTime();
        WRECKS.removeIf(w -> now - w.born >= LIFE);
        if (WRECKS.isEmpty()) {
            GONE.clear(); // a lost formation's key isn't sent again; none left to hide
        }
        for (Wreck w : WRECKS) {
            if ((now - w.born) % SMOKE_EVERY == 0) {
                double[] at = place(w, now - w.born, 0, true);
                FarSmoke.fire(at[0], at[1] + 1, at[2], 3);
            }
        }
    }

    /**
     * A half's break, {@code t} ticks after it went down (plus {@code partial}): {x, y, z, pitch}. Each half sags about
     * its break (its far end down), drifts away from the other, and sinks or falls.
     */
    private static double[] place(Wreck w, long t, float partial, boolean bow) {
        double s = t + partial;
        double sag = Math.min(w.air ? AIR_SAG : SEA_SAG, s * 0.01);
        double apart = s * PART * (bow ? 1 : -1);
        double down = w.air ? FALL * s * s : SINK * s;
        return new double[]{w.x + apart * Math.sin(w.yaw), w.y - down, w.z + apart * Math.cos(w.yaw), bow ? -sag : sag};
    }

    /** This frame's wrecks, drawn with the far ships ({@link DistantArmyRenderer#renderShips}). */
    static void render(Vec3 eye, double renderBlocks, int light, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (WRECKS.isEmpty() || mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        for (Wreck w : WRECKS) {
            for (boolean bow : new boolean[]{true, false}) {
                List<ShipHulls.Part> half = bow ? w.halves.bow : w.halves.stern;
                if (half.isEmpty()) {
                    continue;
                }
                double[] at = place(w, now - w.born, partialTick, bow);
                double dx = at[0] - eye.x, dy = at[1] - eye.y, dz = at[2] - eye.z;
                float scale = (float) DistantOcclusion.scale(Math.sqrt(dx * dx + dy * dy + dz * dz), renderBlocks);
                OarFigures.skyHull(DistantShips.hullKey(half), half, w.yaw, at[3], (float) dx * scale, (float) dy * scale,
                        (float) dz * scale, scale, light);
            }
        }
    }
}
