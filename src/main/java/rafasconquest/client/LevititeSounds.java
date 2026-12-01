package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rafasconquest.RafasConquest;
import rafasconquest.net.LevititeNet;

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
    /** Blocks off the player a gun's sound is placed at, toward the gun. */
    private static final double PLACED = 6;
    private static final String[] GUN = {"light", "medium", "heavy", "super_heavy"};
    private static final SoundEvent RUMBLE = event("levitite.gun.rumble");
    static final SoundEvent RELOAD = event("levitite.cockpit.reload"), READY = event("levitite.cockpit.ready"),
            LOCK = event("levitite.cockpit.lock"), ALARM = event("levitite.cockpit.alarm"), MISSILE = event("levitite.cockpit.missile"),
            LOAD_MAGAZINE = event("levitite.load.magazine"), LOAD_AUTO = event("levitite.load.auto"),
            VISUAL_CONTACT = event("levitite.cockpit.visual_contact"), KILL_CONFIRMED = event("levitite.cockpit.kill_confirmed");

    /** A sound waiting to arrive: when (ms), and what. */
    private record Due(long at, SoundEvent sound, double x, double y, double z, float volume, float pitch) {
    }

    private static final List<Due> DUE = new ArrayList<>();

    private LevititeSounds() {
    }

    private static SoundEvent event(String path) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, path));
    }

    /** Each calibre's shot near and its own far sound (levitite.gun.<calibre>[.far]), made once, not each shot. */
    private static final SoundEvent[] SHOT = new SoundEvent[GUN.length], FAR_SHOT = new SoundEvent[GUN.length];

    static {
        for (int c = 0; c < GUN.length; c++) {
            SHOT[c] = event("levitite.gun." + GUN[c]);
            FAR_SHOT[c] = event("levitite.gun." + GUN[c] + ".far");
        }
    }

    /**
     * Fewest ms between two shots of one calibre heard: a volley's guns firing in one tick are one sound, not dozens, so
     * a fleet's fire never fills Minecraft's sound pool (its sounds past that are dropped, and warned of in the log).
     */
    private static final long SHOT_GAP = 30;
    private static final long[] lastShot = new long[GUN.length];
    private static final RandomSource RANDOM = RandomSource.create();

    /** A gun of calibre {@code calibre} (Calibre's ordinal) fired at (x, y, z). */
    public static void fired(double x, double y, double z, int calibre) {
        Minecraft mc = Minecraft.getInstance();
        if ((calibre & rafasconquest.net.LevititeNet.GunFired.NUMBERS) != 0) {
            farShipFired(mc, x, y, z);
            return;
        }
        int c = Math.max(0, Math.min(3, calibre));
        long now = net.minecraft.Util.getMillis();
        ourGunAt = now;
        if (mc.player == null || now - lastShot[c] < SHOT_GAP) {
            return;
        }
        if (CaptainMode.active() && mc.player.distanceToSqr(x, y, z) < OWN_SHIP * OWN_SHIP) {
            // the captain's own guns: at once and full in his headset, not 1.5 s late and faded at the camera 500 blocks off
            lastShot[c] = now;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SHOT[c], 0.95f + RANDOM.nextFloat() * 0.1f, HEADSET));
            return;
        }
        double d = heardFrom(mc).distanceTo(new Vec3(x, y, z));
        if (d > FAR) {
            return;
        }
        lastShot[c] = now;
        long at = now + (long) (d / SPEED * 1000);
        if (d < NEAR) {
            // near: the gun itself, loud enough for the biggest to fill the sky
            DUE.add(new Due(at, SHOT[c], x, y, z, 2 + c * 2f, 1));
        } else {
            // far: the gun's own far sound when it has one (levitite.gun.<calibre>.far, the heavy's long rumble), else a
            // rumble deeper and louder the bigger the gun; carried to the player's ear
            float volume = (float) Math.max(0.15, (1 - (d - NEAR) / (FAR - NEAR)) * (0.6 + c * 0.35));
            if (mc.getSoundManager().getSoundEvent(FAR_SHOT[c].getLocation()) != null) {
                DUE.add(new Due(at, FAR_SHOT[c], x, y, z, volume, 1));
            } else {
                DUE.add(new Due(at, RUMBLE, x, y, z, volume, 1.1f - c * 0.15f));
            }
        }
    }

    /**
     * Fewest ms between two far ships' Medium Band shots heard, and their loudest: a fleet fires ~30 a second, each once
     * played as a full medium gun 6 blocks off (the user found Captain Mode fights deafening, 2026-11-30).
     * shortcut: the gap and volume are guesses, tune in game.
     */
    private static final long FAR_SHIP_GAP = 250;
    private static final float FAR_SHIP_LOUDEST = 0.6f;
    private static long lastFarShip;

    /** A far ship's Medium Band shot at (x, y, z): never the near gun, a far sound fading with its true distance, a few a second. */
    private static void farShipFired(Minecraft mc, double x, double y, double z) {
        long now = net.minecraft.Util.getMillis();
        if (mc.player == null || now - lastFarShip < FAR_SHIP_GAP) {
            return;
        }
        double d = heardFrom(mc).distanceTo(new Vec3(x, y, z));
        if (d > FAR) {
            return;
        }
        lastFarShip = now;
        float volume = (float) Math.max(0.05, (1 - d / FAR) * FAR_SHIP_LOUDEST);
        int c = 1; // medium: what the server sends them as
        long at = now + (long) (d / SPEED * 1000);
        boolean ownFar = mc.getSoundManager().getSoundEvent(FAR_SHOT[c].getLocation()) != null;
        DUE.add(new Due(at, ownFar ? FAR_SHOT[c] : RUMBLE, x, y, z, volume, ownFar ? 1 : 0.95f));
    }

    private static final SoundEvent HULL_HIT = event("levitite.hull.hit");
    /** Fewest ms between hull clangs: a volley rattles the hull, its shells landing in one tick don't stack into one blare. */
    private static final long HULL_GAP = 60;
    private static long lastHullHit;

    /** A big shell struck the hull the player is aboard at (x, y, z): one of the user's clangs (sounds.json), pitched a little apart each time. */
    public static void hullHit(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        long now = net.minecraft.Util.getMillis();
        if (mc.player == null || now - lastHullHit < HULL_GAP) {
            return;
        }
        lastHullHit = now;
        RandomSource r = RANDOM;
        if (CaptainMode.active()) { // the camera is 500 blocks off: the captain hears his hull struck in his headset
            mc.getSoundManager().play(SimpleSoundInstance.forUI(HULL_HIT, 0.9f + r.nextFloat() * 0.2f, HEADSET));
            return;
        }
        mc.getSoundManager().play(new SimpleSoundInstance(HULL_HIT, SoundSource.NEUTRAL, 3, 0.9f + r.nextFloat() * 0.2f, r, x, y, z));
    }

    private static final SoundEvent RICOCHET = event("levitite.round.ricochet");
    /** In Levitite Captain Mode: the own ship's sounds in the captain's headset at this volume, not by distance. */
    static final float HEADSET = 1f;

    /** When (ms) one of our guns' shots was last told: Big Cannons' own fire sounds are muted then, as ours stand for them. */
    private static long ourGunAt = Long.MIN_VALUE / 2;
    /** How long (ms) after one of our guns' shots Big Cannons' own fire sounds stay muted. */
    private static final long CBC_MUTE = 3000;
    private static final ResourceLocation CBC_BIG = ResourceLocation.fromNamespaceAndPath("createbigcannons", "fire_big_cannon"),
            CBC_AUTO = ResourceLocation.fromNamespaceAndPath("createbigcannons", "fire_autocannon");

    /** Big Cannons' fire sounds while our guns are firing: muted, so its blast doesn't drown each calibre's own shot. */
    @SubscribeEvent
    public static void onPlaySound(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event) {
        var sound = event.getOriginalSound();
        if (sound != null && net.minecraft.Util.getMillis() - ourGunAt < CBC_MUTE
                && (sound.getLocation().equals(CBC_BIG) || sound.getLocation().equals(CBC_AUTO))) {
            event.setSound(null);
        }
    }

    /** The loading sounds now playing in the captain's headset, heavy cannons' and autocannons' (null: none yet). */
    private static net.minecraft.client.resources.sounds.SoundInstance loadingMain, loadingAuto;

    /**
     * While a magazine is short, its loading sound in the headset, one cut after another with no gap and no overlap
     * (each round's own sound cut the last one off, the user's, 2026-11-29); once full, the last cut plays out.
     */
    private static void loading(Minecraft mc) {
        LevititeNet.HelmState h = LevititeHud.helm;
        boolean auto = h.flying() && h.autoRounds() < h.autoGuns() * rafasconquest.bridge.BigGuns.MAGAZINE;
        // Headset sounds can't go past volume 1, so the heavy load (cuts twice as long, back to back) is turned down
        // while the autocannons load too, or it buries their clicks (the user's, 2026-11-30).
        loadingMain = loop(mc, loadingMain, LOAD_MAGAZINE, h.flying() && h.mainRounds() < h.mainCap(), auto ? MAIN_UNDER_AUTO : HEADSET);
        loadingAuto = loop(mc, loadingAuto, LOAD_AUTO, auto, HEADSET);
    }

    /** The heavy load's volume while the autocannons load as well. shortcut: a guess, tune in game. */
    private static final float MAIN_UNDER_AUTO = 0.4f;

    private static net.minecraft.client.resources.sounds.SoundInstance loop(Minecraft mc, net.minecraft.client.resources.sounds.SoundInstance now,
                                                                            SoundEvent sound, boolean on, float volume) {
        if (on && (now == null || !mc.getSoundManager().isActive(now))) {
            now = SimpleSoundInstance.forUI(sound, 0.95f + RANDOM.nextFloat() * 0.1f, volume);
            mc.getSoundManager().play(now);
        }
        return now;
    }

    private static final SoundEvent SHELL_HIT = net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value();
    /** A burst's share of volume when it's not the player's own ship struck or striking: a battle's many other blasts
     * drowned out his own (the user's, 2026-11-30). */
    private static final float OTHERS_SHARE = 0.2f;

    /** A big shell burst on what it struck at (x, y, z): a blast heard as far as a gun ({@link #FAR}), loud near, late far. */
    public static void shellHit(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        double d = heardFrom(mc).distanceTo(new Vec3(x, y, z));
        if (d > FAR) {
            return;
        }
        boolean ownShip = mc.player.distanceToSqr(x, y, z) < OWN_SHIP * OWN_SHIP;
        float volume = (float) Math.max(0.5, 4 * (1 - d / FAR)) * (ownShip ? 1 : OTHERS_SHARE);
        DUE.add(new Due(net.minecraft.Util.getMillis() + (long) (d / SPEED * 1000), SHELL_HIT, x, y, z,
                volume, 0.8f + RANDOM.nextFloat() * 0.15f));
    }
    /** A round striking within this of the captain (blocks; he stands at the helm) struck his own ship. */
    private static final double OWN_SHIP = 48;
    /** Fewest ms between ricochets: a burst's rounds landing together don't stack into one blare. */
    private static final long RICOCHET_GAP = 40;
    private static long lastRicochet;

    /** An autocannon round struck something at (x, y, z): one of the user's four light ricochets, heard within {@link #NEAR}. */
    public static void ricochet(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        long now = net.minecraft.Util.getMillis();
        if (mc.player == null || now - lastRicochet < RICOCHET_GAP) {
            return;
        }
        if (CaptainMode.active() && mc.player.distanceToSqr(x, y, z) < OWN_SHIP * OWN_SHIP) { // a round striking the captain's own ship
            lastRicochet = now;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(RICOCHET, 0.9f + RANDOM.nextFloat() * 0.2f, HEADSET));
            return;
        }
        double d = heardFrom(mc).distanceTo(new Vec3(x, y, z));
        if (d > NEAR) {
            return;
        }
        lastRicochet = now;
        DUE.add(new Due(now + (long) (d / SPEED * 1000), RICOCHET, x, y, z, (float) Math.max(0.25, 1 - d / NEAR),
                0.9f + RANDOM.nextFloat() * 0.2f));
    }

    /**
     * Where a sound's distance (how loud, how late, near or a rumble) is reckoned from: the captain aboard his ship in
     * Levitite Captain Mode, else the camera. Measured from the LCM camera, 500 blocks off, every gun and hit fell past
     * {@link #NEAR} and played as the vanilla rumble or not at all (the user's, 2026-11-29). Sounds are still placed
     * near the camera, the listener, so they're heard.
     */
    private static Vec3 heardFrom(Minecraft mc) {
        return CaptainMode.active() ? mc.player.position() : mc.gameRenderer.getMainCamera().getPosition();
    }

    /** A cockpit sound, at the player. */
    static void cockpit(SoundEvent sound, float pitch) {
        // forUI(sound, pitch) alone plays at a quarter volume: hardly heard under the guns
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, HEADSET));
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        loading(mc);
        if (DUE.isEmpty()) {
            return;
        }
        long now = net.minecraft.Util.getMillis();
        DUE.removeIf(d -> {
            if (d.at() > now) {
                return false;
            }
            if (mc.player != null) {
                // the ear is the camera, not the player: in Levitite Captain Mode it is 500 blocks off the ship
                Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
                double far = ear.distanceTo(new Vec3(d.x(), d.y(), d.z()));
                // placed near the ear, the way it comes from: a sound under volume 1 fades out by 16 blocks, so the
                // old 48 left far rumbles and quieter guns past 32 blocks unheard
                double k = far > PLACED ? PLACED / far : 1;
                double px = ear.x + (d.x() - ear.x) * k, py = ear.y + (d.y() - ear.y) * k, pz = ear.z + (d.z() - ear.z) * k;
                mc.getSoundManager().play(new SimpleSoundInstance(d.sound(), SoundSource.NEUTRAL, d.volume(), d.pitch(),
                        RANDOM, px, py, pz));
            }
            return true;
        });
    }
}
