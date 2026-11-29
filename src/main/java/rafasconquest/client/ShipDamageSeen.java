package rafasconquest.client;

import rafasconquest.battle.ShipDamage;
import rafasconquest.style.ShipHulls;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The battle ships' destroyed blocks, as the server tells them ({@link ShipDamage}): a ship drawn far off is drawn
 * without them, so the holes a real one took stay when it goes far, and the shots that strike its far copy show.
 * Client thread only.
 */
public final class ShipDamageSeen {
    private static final Map<Integer, Set<Long>> GONE = new HashMap<>();

    /** A ship's parts as last drawn from one list (its block model's, its side-on sprite's): how many were gone, the list less them, and when (ms). */
    private record Drawn(int gone, List<ShipHulls.Part> parts, long at) {
    }

    /** A ship under fire is given a new shape (a new model, built on the render thread) at most this often, ms. */
    private static final long RESHAPE_EVERY = 2000;

    private static final Map<Integer, Map<List<ShipHulls.Part>, Drawn>> DRAWN = new HashMap<>();

    private ShipDamageSeen() {
    }

    /** The server's word on ship {@code ship} (-1: a new battle, none damaged). */
    public static void heard(int ship, long[] gone) {
        if (ship < 0) {
            GONE.clear();
            DRAWN.values().forEach(m -> m.values().forEach(d -> forget(d.parts())));
            DRAWN.clear();
            return;
        }
        Set<Long> set = new HashSet<>();
        for (long g : gone) {
            set.add(g);
        }
        GONE.put(ship, set);
    }

    /**
     * Ship {@code ship}'s {@code parts} as it now stands, its destroyed blocks left out: the very same list while nothing
     * changes, so its model is built once ({@link DistantShips#hullKey} keys models by the list).
     */
    static List<ShipHulls.Part> standing(int ship, List<ShipHulls.Part> parts) {
        Set<Long> gone = GONE.get(ship);
        if (gone == null || gone.isEmpty()) {
            return parts;
        }
        // by the list itself: a lane's or formation's list is made anew now and then, and the old one is let go here
        Map<List<ShipHulls.Part>, Drawn> mine = DRAWN.computeIfAbsent(ship, k -> new java.util.IdentityHashMap<>());
        Drawn d = mine.get(parts);
        long now = net.minecraft.Util.getMillis();
        // a ship's damage only grows: the same count is the same blocks; a new shape no oftener than RESHAPE_EVERY
        if (d == null || d.gone() != gone.size() && now - d.at() >= RESHAPE_EVERY) {
            if (d != null) {
                forget(d.parts()); // its old shape's model and sprite, never needed again
            }
            if (mine.size() > 4) {
                mine.values().forEach(o -> forget(o.parts()));
                mine.clear();
            }
            d = new Drawn(gone.size(), parts.stream().filter(p -> !gone.contains(ShipDamage.pack(p.x(), p.y(), p.z()))).toList(), now);
            mine.put(parts, d);
        }
        return d.parts();
    }

    /** Frees a damaged shape's far model and side-on sprite. */
    private static void forget(List<ShipHulls.Part> parts) {
        OarFigures.forget(DistantShips.hullKey(parts));
        HullSprite.forget(parts);
    }
}
