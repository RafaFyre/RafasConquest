package rafasconquest.peerage;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.net.ConquestNetwork;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sending a player somewhere far without dropping them through a world not yet there: their screen goes black
 * ("Loading Spawn...") while the server loads the place; then they are put there, held a block above the ground,
 * until their client says the world around them has come in; only then the black lifts and they are let go.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class SpawnHold {
    /** A place's y on the ground, found once it has loaded. */
    public static final int GROUND = Integer.MIN_VALUE;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("rafasconquest_spawn", Comparator.comparingLong(ChunkPos::toLong), 20 * 120);
    /** Ticks a client may take to say its world is in, before the hold lets go anyway. */
    private static final int GIVE_UP = 20 * 30;

    /** A trip: where to, and once there, where they are held (null while the place loads) and since when. */
    private static final class Trip {
        final ServerLevel level;
        final double x, z;
        final int y;
        @Nullable
        final Runnable there;
        Vec3 held;
        int heldFor;

        Trip(ServerLevel level, double x, int y, double z, @Nullable Runnable there) {
            this.level = level;
            this.x = x;
            this.y = y;
            this.z = z;
            this.there = there;
        }

        ChunkPos chunk() {
            return new ChunkPos((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        }
    }

    private static final Map<UUID, Trip> TRIPS = new HashMap<>();

    private SpawnHold() {
    }

    /** Sends the player to x, z (y: feet, or {@link #GROUND}); {@code there} runs once they are put there. */
    public static void travel(ServerPlayer player, ServerLevel level, double x, int y, double z, @Nullable Runnable there) {
        end(player);
        Trip trip = new Trip(level, x, y, z, there);
        level.getChunkSource().addRegionTicket(TICKET, trip.chunk(), 3, trip.chunk());
        TRIPS.put(player.getUUID(), trip);
        ConquestNetwork.spawnLoading(player, 1);
    }

    public static boolean holding(ServerPlayer player) {
        return TRIPS.containsKey(player.getUUID());
    }

    /** The client has the world around them: let them go. */
    public static void ready(ServerPlayer player) {
        Trip trip = TRIPS.get(player.getUUID());
        if (trip != null && trip.held != null) {
            end(player);
            ConquestNetwork.spawnLoading(player, 0);
        }
    }

    private static void end(ServerPlayer player) {
        Trip trip = TRIPS.remove(player.getUUID());
        if (trip != null) {
            trip.level.getChunkSource().removeRegionTicket(TICKET, trip.chunk(), 3, trip.chunk());
        }
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Trip trip = TRIPS.get(player.getUUID());
        if (trip == null) {
            return;
        }
        if (trip.held == null) {
            ChunkPos c = trip.chunk();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!trip.level.getChunkSource().hasChunk(c.x + dx, c.z + dz)) {
                        return; // still loading
                    }
                }
            }
            int y = trip.y != GROUND ? trip.y : trip.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(trip.x), (int) Math.floor(trip.z)) + 1;
            trip.held = new Vec3(trip.x, y, trip.z);
            player.teleportTo(trip.level, trip.x, y, trip.z, player.getYRot(), player.getXRot());
            if (trip.there != null) {
                trip.there.run();
            }
            ConquestNetwork.spawnLoading(player, 2);
            return;
        }
        if (player.level() == trip.level && player.position().distanceToSqr(trip.held) > 0.01) {
            player.teleportTo(trip.held.x, trip.held.y, trip.held.z);
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        if (++trip.heldFor > GIVE_UP) {
            end(player);
            ConquestNetwork.spawnLoading(player, 0);
        }
    }

    @SubscribeEvent
    public static void onHurt(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && holding(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            end(player);
        }
    }
}
