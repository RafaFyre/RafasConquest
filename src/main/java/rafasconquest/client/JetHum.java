package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rafasconquest.RafasConquest;

/**
 * Levitite jets' roar as a player hears it (the user's, 2026-11-27: looped, fading in and out, never twice alike). The
 * server says every half second where the nearest jet is heard from and which roar its distance calls for
 * ({@code bridge.JetSounds}); here that roar runs on unbroken as overlapping clips, each fading in over its first
 * quarter and out over its last, the next started before the last fades, each a little higher or lower and louder or
 * softer than the one before. Once the server stops telling of it, or another roar takes over, the clips fade out.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID, value = Dist.CLIENT)
public final class JetHum {
    /** The roars by tier, nearest first (as JetSounds.roar picks them), and each clip's length in ticks, as the files are. */
    private static final String[] ROARS = {"jet.roar1", "jet.roar2", "jet.roar3", "jet.distant"};
    private static final int[] LENGTH = {52, 64, 50, 52};
    /** Ticks without word of the roar before it fades out (the server tells every 10). */
    private static final int GONE_AFTER = 25;
    /** Share of a clip faded in at its start and out at its end; share of it played before the next starts. */
    private static final float FADE = 0.25f, NEXT_AT = 0.6f;
    /** Ticks a clip takes to fade out once its roar is gone or another took over. */
    private static final float FADE_OUT_TICKS = 15;
    private static final RandomSource RANDOM = RandomSource.create();

    private static double x, y, z;
    private static int tier = -1;
    private static float loud;
    private static long heard = Long.MIN_VALUE / 2, nextClip;

    private JetHum() {
    }

    /** The server's word: the roar of tier {@code tier} ({@link #ROARS}) heard from (x, y, z) at {@code volume}. */
    public static void heard(float x, float y, float z, int tier, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || tier < 0 || tier >= ROARS.length) {
            return;
        }
        JetHum.x = x;
        JetHum.y = y;
        JetHum.z = z;
        if (tier != JetHum.tier) {
            nextClip = 0; // the new roar starts now, crossfading with the old
        }
        JetHum.tier = tier;
        loud = volume;
        heard = mc.level.getGameTime();
    }

    private static boolean playing(long now) {
        return tier >= 0 && now - heard <= GONE_AFTER;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        long now = mc.level.getGameTime();
        if (!playing(now) || now < nextClip) {
            return;
        }
        float pitch = 0.9f + RANDOM.nextFloat() * 0.2f;
        float length = LENGTH[tier] / pitch; // played higher, it runs shorter
        mc.getSoundManager().play(new Clip(tier, loud * (0.8f + RANDOM.nextFloat() * 0.2f), pitch, length));
        nextClip = now + Math.max(1, Math.round(length * NEXT_AT));
    }

    /** One clip of the roar: its loudness rising and falling over its length, following where the roar is heard from. */
    private static final class Clip extends AbstractTickableSoundInstance {
        private final int roar;
        private final float peak, length;
        private float age, fading = 1;

        Clip(int roar, float peak, float pitch, float length) {
            super(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, ROARS[roar])),
                    SoundSource.NEUTRAL, RANDOM);
            this.roar = roar;
            this.peak = peak;
            this.length = length;
            this.pitch = pitch;
            this.volume = 0.001f; // a sound starting at 0 is never started
            this.x = JetHum.x;
            this.y = JetHum.y;
            this.z = JetHum.z;
        }

        @Override
        public void tick() {
            age++;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || age >= length) {
                stop();
                return;
            }
            if (roar != tier || !playing(mc.level.getGameTime())) {
                fading = Math.max(0, fading - 1 / FADE_OUT_TICKS);
            }
            float u = age / length;
            float shape = Math.max(0, Math.min(1, Math.min(u / FADE, (1 - u) / FADE)));
            volume = Math.max(0.001f, peak * shape * fading);
            x = JetHum.x;
            y = JetHum.y;
            z = JetHum.z;
            if (fading <= 0) {
                stop();
            }
        }
    }
}
