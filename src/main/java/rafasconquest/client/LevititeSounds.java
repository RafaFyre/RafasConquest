package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rafasconquest.RafasConquest;

import java.util.ArrayList;
import java.util.List;

/**
 * The Levitite Age's sounds: each calibre's own gunshot near, and far off a low rumble that arrives late (sound covers
 * {@link #SPEED} blocks a second); and the helm's cockpit sounds: a reload clank, the chime of a full cassette, the lock
 * tone, the fire alarm, and an incoming missile's beep that quickens as it closes. The sounds are stand-ins in
 * sounds.json until the user's own file replaces them (levitite.gun.*, levitite.cockpit.*).
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID, value = Dist.CLIENT)
public final class LevititeSounds {
    /** Blocks a second sound travels (a block a metre). */
    static final double SPEED = 343;
    /** Within this a gun is heard as itself; beyond it, as a rumble; beyond {@link #FAR}, not at all. */
    static final double NEAR = 140, FAR = 1500;
    private static final String[] GUN = {"light", "medium", "heavy", "super_heavy"};
    private static final SoundEvent RUMBLE = event("levitite.gun.rumble");
    static final SoundEvent RELOAD = event("levitite.cockpit.reload"), READY = event("levitite.cockpit.ready"),
            LOCK = event("levitite.cockpit.lock"), ALARM = event("levitite.cockpit.alarm"), MISSILE = event("levitite.cockpit.missile");

    /** A sound waiting to arrive: when (ms), and what. */
    private record Due(long at, SoundEvent sound, double x, double y, double z, float volume, float pitch) {
    }

    private static final List<Due> DUE = new ArrayList<>();

    private LevititeSounds() {
    }

    private static SoundEvent event(String path) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, path));
    }

    /** A gun of calibre {@code calibre} (Calibre's ordinal) fired at (x, y, z). */
    public static void fired(double x, double y, double z, int calibre) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        double d = Math.sqrt(mc.player.distanceToSqr(x, y, z));
        if (d > FAR) {
            return;
        }
        int c = Math.max(0, Math.min(3, calibre));
        long at = net.minecraft.Util.getMillis() + (long) (d / SPEED * 1000);
        if (d < NEAR) {
            // near: the gun itself, loud enough for the biggest to fill the sky
            DUE.add(new Due(at, event("levitite.gun." + GUN[c]), x, y, z, 2 + c * 2f, 1));
        } else {
            // far: a rumble, deeper and louder the bigger the gun, carried to the player's ear
            float volume = (float) Math.max(0.15, (1 - (d - NEAR) / (FAR - NEAR)) * (0.6 + c * 0.35));
            DUE.add(new Due(at, RUMBLE, x, y, z, volume, 1.1f - c * 0.15f));
        }
    }

    /** A cockpit sound, at the player. */
    static void cockpit(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (DUE.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        long now = net.minecraft.Util.getMillis();
        DUE.removeIf(d -> {
            if (d.at() > now) {
                return false;
            }
            if (mc.player != null) {
                double far = Math.sqrt(mc.player.distanceToSqr(d.x(), d.y(), d.z()));
                // a far rumble is placed near the player, the way it comes from, so the engine doesn't fade it out
                double k = far > 48 ? 48 / far : 1;
                double px = mc.player.getX() + (d.x() - mc.player.getX()) * k, py = mc.player.getY() + (d.y() - mc.player.getY()) * k,
                        pz = mc.player.getZ() + (d.z() - mc.player.getZ()) * k;
                mc.getSoundManager().play(new SimpleSoundInstance(d.sound(), SoundSource.NEUTRAL, d.volume(), d.pitch(),
                        RandomSource.create(), px, py, pz));
            }
            return true;
        });
    }
}
