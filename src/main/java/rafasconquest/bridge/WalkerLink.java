package rafasconquest.bridge;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import rafasconquest.RafasConquest;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Drives Let it Walk! walkers as their pilot's controls do: held keys and a gear ({@link Walkers} does the work).
 * Let it Walk! is optional: this class never touches its API itself, so nothing of it is loaded unless the mod is installed.
 */
public final class WalkerLink {
    /** Let it Walk!'s keys (its WalkerBrain's), to OR together for {@link #drive}. */
    public static final int FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, JUMP = 64, GALLOP = 128, FLIGHT = 32768, CRAB = 262144;

    private static boolean enabled = ModList.get() != null && ModList.get().isLoaded("let_it_walk")
            && ModList.get().isLoaded("sable");
    /** Each driven walker's keys, gear included: a walker stops by itself 10 ticks after its keys were last sent. */
    private static final Map<UUID, Integer> held = new HashMap<>();

    /** A walker: its id, where its body is in the world, and whether its legs are built. */
    public record Walker(UUID id, Vec3 at, boolean assembled) {
    }

    private WalkerLink() {
    }

    /** Whether Let it Walk! (and Sable) are installed and its API is the one we know. */
    public static boolean available() {
        return enabled;
    }

    /** The nearest walker to {@code from} within {@code radius} blocks; null with none. */
    public static Walker nearest(ServerLevel level, Vec3 from, double radius) {
        if (!enabled) {
            return null;
        }
        try {
            return Walkers.nearest(level, from, radius);
        } catch (LinkageError e) {
            disable(e);
            return null;
        }
    }

    /** Holds {@code keys} (gear 1..5) on walker {@code id} until changed; no keys stops it. */
    public static void drive(UUID id, int keys, int gear) {
        if (keys == 0) {
            held.remove(id);
        } else {
            held.put(id, keys | Math.clamp(gear, 1, 5) << 8); // its gear rides in bits 8..10 of the keys
        }
    }

    /** Each overworld tick: sends every driven walker its keys; walkers gone are forgotten. */
    public static void tick(ServerLevel level) {
        if (!enabled || held.isEmpty()) {
            return;
        }
        try {
            held.entrySet().removeIf(e -> !Walkers.press(level, e.getKey(), e.getValue()));
        } catch (LinkageError e) {
            disable(e);
        }
    }

    private static void disable(LinkageError e) {
        enabled = false;
        held.clear();
        RafasConquest.LOGGER.warn("Let it Walk! found, but its API doesn't match; walkers won't be driven", e);
    }
}
