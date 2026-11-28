package rafasconquest.client;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.net.FarShipsNet;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Sable bodies of any build the server feeds us ({@code bridge.FarBodies}): their shapes, kept by hash, and where
 * each was last sent, carried on at its velocity till the next feed. {@link DistantShips} draws each as it draws our
 * ships: its blocks as a model out to {@link DistantShips#SPRITE_PAST}, then its own side view. Client thread only.
 */
public final class FarBodies {
    // shortcut: each far shape's model (OarFigures.HULLS) is kept for good, so a far body that keeps changing shape (battle
    // damage, a friend building) leaves old models behind; free them (their VAO and buffer) if memory shows it.

    /** A shape: its blocks, in its frame (x and z off its middle column, y off its foot), and its length (its longer side). */
    record Hull(List<ShipHulls.Part> parts, int length) {
    }

    /** A body as last fed: its id, shape, foot, turn, velocity, and when (milliseconds) it came. */
    private record Fed(UUID id, long shape, double x, double y, double z, Quaterniond turn, double vx, double vy, double vz, long at) {
    }

    /** A body to draw this frame: its id and hull, and {x, z, yaw, fore, port, keel} as {@link SableSeen#ships} gives them. */
    record Body(UUID id, Hull hull, double[] pose, boolean real) {
    }

    /** Past this many shapes, those no body is fed with now are let go. shortcut: one let go is never sent again; resend on request if a rebuilt ship ever shows blank. */
    private static final int KEPT = 256;
    /** A body is carried on at its velocity at most this long after its feed (a few feeds lost). */
    private static final long CARRY_MILLIS = 1000;
    /** With no feed this long (the server sends one every quarter second), every body is gone. */
    private static final long STALE_MILLIS = 5000;

    private static final Map<Long, Hull> SHAPES = new HashMap<>();
    private static List<Fed> fed = List.of();

    private FarBodies() {
    }

    public static void shape(FarShipsNet.ShipShape m) {
        List<ShipHulls.Part> parts = new ArrayList<>(m.states().length);
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE, minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        for (int i = 0; i < m.states().length; i++) {
            BlockState s = Block.stateById(m.states()[i]);
            int z = m.xyz()[i * 3 + 2];
            parts.add(new ShipHulls.Part(m.xyz()[i * 3], m.xyz()[i * 3 + 1], z, s));
            min = Math.min(min, z);
            max = Math.max(max, z);
            minX = Math.min(minX, m.xyz()[i * 3]);
            maxX = Math.max(maxX, m.xyz()[i * 3]);
        }
        if (SHAPES.size() >= KEPT) {
            Set<Long> used = new HashSet<>();
            fed.forEach(f -> used.add(f.shape));
            SHAPES.keySet().retainAll(used);
        }
        SHAPES.put(m.hash(), new Hull(List.copyOf(parts), parts.isEmpty() ? 0 : Math.max(max - min, maxX - minX) + 1));
    }

    public static void feed(FarShipsNet.FarFeed m) {
        double[] r = m.rows();
        long now = net.minecraft.Util.getMillis();
        List<Fed> all = new ArrayList<>(r.length / FarShipsNet.FarFeed.ROW);
        for (int i = 0; i + FarShipsNet.FarFeed.ROW <= r.length; i += FarShipsNet.FarFeed.ROW) {
            UUID id = new UUID(Double.doubleToRawLongBits(r[i]), Double.doubleToRawLongBits(r[i + 1]));
            all.add(new Fed(id, Double.doubleToRawLongBits(r[i + 2]), r[i + 3], r[i + 4], r[i + 5],
                    new Quaterniond(r[i + 6], r[i + 7], r[i + 8], r[i + 9]).normalize(), r[i + 10], r[i + 11], r[i + 12], now));
        }
        fed = all;
    }

    /**
     * Every fed body with its shape, lying as the client's real one does where it has one ({@code real}, by Sable id,
     * from {@link SableSeen#ships}), else as fed and carried on to now.
     */
    static List<Body> now(Map<UUID, double[]> real) {
        long now = net.minecraft.Util.getMillis();
        if (fed.isEmpty() || now - fed.get(0).at > STALE_MILLIS) {
            return List.of(); // none, or no feed for a while: we left that world
        }
        List<Body> bodies = new ArrayList<>(fed.size());
        Vector3d bow = new Vector3d(), side = new Vector3d();
        for (Fed f : fed) {
            Hull hull = SHAPES.get(f.shape);
            if (hull == null || hull.parts.isEmpty()) {
                continue;
            }
            double[] own = real.get(f.id);
            if (own != null) {
                bodies.add(new Body(f.id, hull, own, true));
                continue;
            }
            double t = Math.min(now - f.at, CARRY_MILLIS) / 1000.0;
            f.turn.transform(bow.set(0, 0, 1));
            f.turn.transform(side.set(1, 0, 0));
            bodies.add(new Body(f.id, hull, new double[]{f.x + f.vx * t, f.z + f.vz * t, Math.atan2(bow.x, bow.z),
                    bow.y / Math.max(1e-6, Math.hypot(bow.x, bow.z)), side.y / Math.max(1e-6, Math.hypot(side.x, side.z)), f.y + f.vy * t}, false));
        }
        return bodies;
    }
}
