package rafasconquest.bridge;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import rafasconquest.RafasConquest;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Levitite jets' sounds (the user's, 2026-11-26): roar1 on take-off, the fly-by as one passes a player, and else a
 * roar by how far the nearest is: roar1 inside 1 km, roar2 inside 2, roar3 inside 3, the distant one past that. Each is
 * sent to the one player, placed a little way off toward the jet, so it is heard kilometres out. The roar is told every
 * half second and runs on in client.JetHum, looped, fading in and out, and varied (the user's, 2026-11-27); take-offs
 * and fly-bys are each pitched a little apart.
 */
final class JetSounds {
    /** Blocks a jet must pass within for its fly-by; past this again it may fly by once more. */
    static final double FLYBY = 200, FLYBY_RESET = 400;
    /** No jet sounds for a player with none nearer than this (the carriers' reach). */
    static final double HEARD = CarrierWings.FOE_REACH;
    /** Blocks off the player the sound is placed at, toward the jet. */
    private static final double PLACED = 16;

    /** By player: the tick its fly-by ends (its roar told quieter till then); by player + jet: its last distance, and whether it has flown by. */
    private static final Map<UUID, Long> nextRoar = new HashMap<>();
    private static final Map<String, Double> lastDist = new HashMap<>();
    private static final Set<String> flown = new HashSet<>();

    private JetSounds() {
    }

    static Holder<SoundEvent> sound(String name) {
        return Holder.direct(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, name)));
    }

    /** The roar a player hears, its nearest jet {@code d} blocks off, as client.JetHum's tier: roar1, roar2, roar3, the distant one. */
    static int roar(double d) {
        return d < 1000 ? 0 : d < 2000 ? 1 : d < 3000 ? 2 : 3;
    }

    /** Ticks between telling a player of the roar (client.JetHum keeps it running, and fades it out once untold). */
    private static final int HUM_EVERY = 10;
    /** Ticks the fly-by runs: the roar is told quieter meanwhile, so the fly-by stands out. */
    private static final int FLYBY_TICKS = 132;

    /** A jet taking off at {@code at}: roar1 to those about it. */
    static void takeOff(ServerLevel level, Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, sound("jet.roar1").value(), SoundSource.NEUTRAL, 4, 0.9f + level.getRandom().nextFloat() * 0.2f);
    }

    /** Each tick, with every jet in flight by body. */
    static void tick(ServerLevel level, Map<UUID, Vec3> jets) {
        long now = level.getGameTime();
        Map<String, Double> seen = new HashMap<>();
        for (ServerPlayer p : level.players()) {
            Vec3 me = p.getEyePosition();
            Vec3 nearest = null;
            double best = Double.MAX_VALUE;
            for (Map.Entry<UUID, Vec3> e : jets.entrySet()) {
                double d = me.distanceTo(e.getValue());
                String key = p.getUUID() + "/" + e.getKey();
                Double was = lastDist.get(key);
                seen.put(key, d);
                if (d > FLYBY_RESET) {
                    flown.remove(key);
                } else if (was != null && d > was && was < FLYBY && flown.add(key)) { // closest now past: it went by
                    send(p, "jet.flyby", me, e.getValue(), 1);
                    nextRoar.put(p.getUUID(), now + FLYBY_TICKS);
                }
                if (d < best) {
                    best = d;
                    nearest = e.getValue();
                }
            }
            if (nearest != null && best < HEARD && now % HUM_EVERY == 0) {
                int tier = roar(best);
                Vec3 at = placed(me, nearest);
                float volume = (tier == 3 ? 0.7f : 1) * (now < nextRoar.getOrDefault(p.getUUID(), 0L) ? 0.5f : 1);
                rafasconquest.net.LevititeNet.jetHum(p, new rafasconquest.net.LevititeNet.JetHumHeard((float) at.x, (float) at.y, (float) at.z, tier, volume));
            }
        }
        lastDist.clear();
        lastDist.putAll(seen);
        flown.retainAll(seen.keySet());
    }

    private static void send(ServerPlayer p, String name, Vec3 me, Vec3 jet, float volume) {
        Vec3 at = placed(me, jet);
        p.connection.send(new ClientboundSoundPacket(sound(name), SoundSource.NEUTRAL, at.x, at.y, at.z, volume,
                0.9f + p.getRandom().nextFloat() * 0.2f, p.getRandom().nextLong()));
    }

    /** Where a jet's sound is placed for a player at {@code me}: {@link #PLACED} toward it, or at it when nearer. */
    private static Vec3 placed(Vec3 me, Vec3 jet) {
        Vec3 way = jet.subtract(me);
        return way.lengthSqr() > PLACED * PLACED ? me.add(way.normalize().scale(PLACED)) : jet;
    }
}
