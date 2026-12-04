package rafasconquest.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import rafasconquest.RafasConquest;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Big Cannons' explosions and shell trails seen from afar, in Big Cannons' own smoke frames, drawn instanced: one
 * camera-facing square per puff, all in one call. The game drops Big Cannons' smoke and trail particles past
 * {@link #NEAR} blocks from the camera, so these only start there: nearer, Big Cannons' own show.
 * <p>
 * What makes them: blasts and far shells the server sends ({@code bridge.FarBlasts}), the big shells this client
 * tracks, and the far airships' sprite shells ({@link ArrowVolleys}). Render thread only.
 */
public final class FarSmoke {
    /** Past this the game drops non-forced particles (LevelRenderer's 32 blocks): ours take over. */
    static final double NEAR = 32;
    private static final int MAX_PUFFS = 8000;
    /** A far puff is never drawn smaller than this share of its distance, so smoke stays seen far off. */
    private static final float MIN_SHARE = 0.006F;
    /** A far shell's flight, Big Cannons' usual: gravity and drag a tick. shortcut: one shell's numbers for all; send them if shells differ much. */
    private static final double GRAVITY = -0.05, DRAG = 0.01;
    private static final int SHELL_TICKS = 400;
    /**
     * An autocannon tracer's flight (as BigGuns aims them, CannonMounts' fallback), and how long it burns: a flak round
     * bursts by then, and its blast ends it sooner. shortcut: one round's numbers; send them if tracers drift off their path.
     */
    private static final double TRACER_GRAVITY = -0.025;
    private static final int TRACER_TICKS = 80;
    /** Nearer than this Big Cannons draws a tracked tracer itself; past it, ours. */
    private static final double TRACER_NEAR = 48;
    /** A big shell's glow against a tracer's: HighFleet's shells burn as bigger, brighter heads. */
    private static final float SHELL_GLOW = 2.5F;

    /** Frame sets: Big Cannons' blast, flak and muzzle smoke, plain smoke for trails ({@link Puffs}). */
    private static final int EXPLOSION = Puffs.EXPLOSION, FLAK = Puffs.FLAK, TRAIL = Puffs.SMOKE, MUZZLE = Puffs.CANNON;
    /** A puff's drift slowing, as it did here a tick at a time (0.9 of it kept a tick), a second. */
    private static final float DRIFT_DRAG = (float) (-Math.log(0.9) * 20);
    /** Far shells in flight: x y z, vx vy vz, ticks. */
    private static final List<double[]> SHELLS = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private FarSmoke() {
    }

    // ---- what makes smoke ----

    /** A Big Cannons blast of {@code radius} at (x, y, z), if past where its own shows; kind 1 is flak. Ends any far shell there. */
    public static void blast(double x, double y, double z, float radius, int kind) {
        SHELLS.removeIf(s -> sq(s[0] - x, s[1] - y, s[2] - z) < 144);
        if (far(x, y, z)) {
            blastHere(x, y, z, radius, kind);
        }
    }

    /** A blast's flash and smoke of {@code radius} at (x, y, z), near or far (one of ours: no vanilla particles show it). */
    static void blastHere(double x, double y, double z, float radius, int kind) {
        float r = Math.max(1.5F, radius);
        boolean flak = kind == 1;
        int smokeSet = flak ? FLAK : EXPLOSION;
        for (int i = 0; i < 5; i++) { // the flash
            puff(x, y, z, r * 0.15, smokeSet, r * 0.8F, r * 1.6F, 10 + RANDOM.nextInt(8), 0xFFFFE6A0, 0x00FF7020, 0, true);
        }
        int n = Math.min(30, 8 + (int) (r * 2));
        for (int i = 0; i < n; i++) {
            puff(x, y, z, r * 0.05, smokeSet, r * 0.6F, r * 2F, 50 + RANDOM.nextInt(40),
                    flak ? 0xF0383838 : 0xF0A08868, flak ? 0x00202020 : 0x00404040, 0.01F, false);
        }
    }

    // ---- the server's Levitite effects (bridge.LevititeFx): in place of vanilla particles, on the GPU ----

    /** Effects the server names: {@code bridge.LevititeFx}'s kinds. */
    private static final int FX_BLAST = rafasconquest.bridge.LevititeFx.BLAST, FX_SMOKE = rafasconquest.bridge.LevititeFx.SMOKE,
            FX_FIRE = rafasconquest.bridge.LevititeFx.FIRE, FX_EXHAUST = rafasconquest.bridge.LevititeFx.EXHAUST,
            FX_FLARE = rafasconquest.bridge.LevititeFx.FLARE, FX_SPARKS = rafasconquest.bridge.LevititeFx.SPARKS,
            FX_JET_TAIL = rafasconquest.bridge.LevititeFx.JET_TAIL;

    /** This tick's effects from the server, {kind x y z size} each. */
    public static void effects(float[] rows) {
        for (int k = 0; k + 4 < rows.length; k += 5) {
            effect((int) rows[k], rows[k + 1], rows[k + 2], rows[k + 3], rows[k + 4]);
        }
    }

    private static void effect(int kind, double x, double y, double z, float size) {
        switch (kind) {
            case FX_BLAST -> blastHere(x, y, z, size, 0);
            case FX_SMOKE -> { // a wisp: a hit jet's, a spent missile's
                for (int i = 0; i < 2 + (int) size; i++) {
                    puff(x, y, z, 0.08 * size, TRAIL, 0.8F * size, 2.5F * size, 30 + RANDOM.nextInt(20), 0xC0505050, 0x00404040, 0.01F, false);
                }
            }
            case FX_FIRE -> { // a downed jet burning as it falls: flame and thick smoke
                puff(x, y, z, 0.05, EXPLOSION, 0.8F, 1.6F, 8 + RANDOM.nextInt(6), 0xFFFFB040, 0x00FF4000, 0.03F, true);
                puff(x, y, z, 0.05, TRAIL, 1.2F, 3.5F, 40 + RANDOM.nextInt(20), 0xD0262626, 0x00383838, 0.02F, false);
            }
            case FX_EXHAUST -> { // a missile's motor: flame, a white-hot spark, a little smoke
                puff(x, y, z, 0.04, Puffs.FLAME, 0.5F * size, 0.1F, 4 + RANDOM.nextInt(3), 0xFFFFFFFF, 0x00FF9040, 0, true);
                puff(x, y, z, 0.03, Puffs.SPARK, 0.3F * size, 0.1F, 6 + RANDOM.nextInt(4), 0xFFFFFFFF, 0x00C0E0FF, 0, true);
                puff(x, y, z, 0.03, TRAIL, 0.4F * size, 1.5F * size, 30 + RANDOM.nextInt(20), 0x90C8C8C8, 0x00A0A0A0, 0.005F, false);
            }
            case FX_FLARE -> { // a ship's flares: a shower of sparks and flame below it
                for (int i = 0; i < 30; i++) {
                    puff(x, y, z, 0.5, Puffs.SPARK, 0.4F, 0.15F, 20 + RANDOM.nextInt(20), 0xFFFFFFFF, 0x00FFD080, -0.02F, true);
                }
                for (int i = 0; i < 15; i++) {
                    puff(x, y, z, 0.3, Puffs.FLAME, 0.6F, 0.2F, 10 + RANDOM.nextInt(10), 0xFFFFE0A0, 0x00FF6020, 0, true);
                }
            }
            case FX_SPARKS -> { // a round striking: a few bright sparks
                for (int i = 0; i < 4; i++) {
                    puff(x, y, z, 0.15, Puffs.SPARK, 0.25F, 0.05F, 4 + RANDOM.nextInt(4), 0xFFFFF0C0, 0x00FFA040, -0.01F, true);
                }
            }
            case FX_JET_TAIL -> puff(x, y, z, 0.03, Puffs.FLAME, 0.4F, 0.1F, 3 + RANDOM.nextInt(3), 0xFFFFFFFF, 0x00FF9040, 0, true);
            default -> {
            }
        }
    }

    /**
     * A big shell (its trail) or an autocannon tracer (its streak) fired at (x, y, z), moving (vx, vy, vz) blocks a
     * tick, too far off to be tracked: flown here.
     */
    public static void shell(double x, double y, double z, double vx, double vy, double vz, boolean tracer) {
        // {x y z vx vy vz, age, glow (over 0: a tracer, ended by the server's news), gravity, drag, life}
        SHELLS.add(new double[]{x, y, z, vx, vy, vz, 0, tracer ? 1 : 0, tracer ? TRACER_GRAVITY : GRAVITY, DRAG, tracer ? TRACER_TICKS : SHELL_TICKS});
        muzzle(x, y, z, vx, vy, vz, !tracer);
    }

    /**
     * This tick's autocannon rounds and heavy-cannon shells from the server ({@code bridge.AutoRounds}: ours, not Big
     * Cannons' entities): each fired flown on the GPU as a streak ({@link RoundStreaks}), near or far; each ended taken
     * out by its id, a flak burst drawn as one ({@code fired} {x y z vx vy vz kind id gravity drag life}, {@code ended}
     * {x y z kind id} each). The server strikes far ships and blocks for them: no checks here.
     */
    public static void rounds(float[] fired, float[] ended) {
        int fw = rafasconquest.bridge.AutoRounds.FIRED_WIDTH, ew = rafasconquest.bridge.AutoRounds.ENDED_WIDTH;
        for (int k = 0; k + fw <= fired.length; k += fw) {
            float kind = fired[k + 6]; // bridge.AutoRounds: 1 a fighter's, 2 a big shell, 3 a captain's round
            RoundStreaks.fire((int) fired[k + 7], fired[k], fired[k + 1], fired[k + 2], fired[k + 3], fired[k + 4], fired[k + 5],
                    fired[k + 8], fired[k + 9], (int) fired[k + 10], kind == 2 ? SHELL_GLOW : 1,
                    kind == 2 ? RoundStreaks.HEAVY_WIDTH : RoundStreaks.AUTO_WIDTH, // a fighter's too (the user's, 2026-12-02)
                    kind == 2 ? RoundStreaks.RED_EDGE : RoundStreaks.YELLOW_EDGE);
            muzzle(fired[k], fired[k + 1], fired[k + 2], fired[k + 3], fired[k + 4], fired[k + 5], false);
        }
        for (int k = 0; k + ew <= ended.length; k += ew) {
            double x = ended[k], y = ended[k + 1], z = ended[k + 2];
            boolean burning = RoundStreaks.end((int) ended[k + 4]);
            if (ended[k + 3] == 1) {
                blast(x, y, z, 1.5F, 1); // flak
            } else if (ended[k + 3] == 3) { // a big shell burst on what it struck
                if (burning) {
                    blast(x, y, z, 1.5F, 1);
                }
                LevititeSounds.shellHit(x, y, z);
            } else if (ended[k + 3] == 0) {
                if (burning) {
                    blast(x, y, z, 1.5F, 1); // past Big Cannons' own sparks: the round bursts on what it struck
                }
                LevititeSounds.ricochet(x, y, z); // an autocannon round struck something
            } else if (ended[k + 3] == 4) { // an autocannon round struck a sprite hull: gone, a small GPU burst
                if (burning) {
                    hit(x, y, z);
                }
                LevititeSounds.ricochet(x, y, z);
            } else if (ended[k + 3] == 5) { // a big shell struck a sprite hull
                if (burning) {
                    blastHere(x, y, z, 2.5F, 0);
                }
                LevititeSounds.shellHit(x, y, z);
            }
        }
    }

    /** A round's burst on a hull: one flash and two wisps, three GPU puffs (thousands of hits a second stay cheap). */
    static void hit(double x, double y, double z) {
        puff(x, y, z, 0.2, EXPLOSION, 1.2F, 2.4F, 8 + RANDOM.nextInt(4), 0xFFFFE6A0, 0x00FF7020, 0, true);
        for (int i = 0; i < 2; i++) {
            puff(x, y, z, 0.08, EXPLOSION, 0.9F, 2.2F, 30 + RANDOM.nextInt(20), 0xE0A08868, 0x00404040, 0.01F, false);
        }
    }

    /**
     * A gun's flash and smoke as it fires from (x, y, z) along (dx, dy, dz), if past where Big Cannons' own plume shows:
     * a big gun's (a Big Cannon's), or an autocannon's, smaller.
     */
    static void muzzle(double x, double y, double z, double dx, double dy, double dz, boolean big) {
        if (far(x, y, z)) {
            muzzleHere(x, y, z, dx, dy, dz, big);
        }
    }

    /** A gun's flash and smoke, near or far: a far airship's gun (no Big Cannons plume shows it). */
    static void muzzleHere(double x, double y, double z, double dx, double dy, double dz, boolean big) {
        double length = Math.sqrt(sq(dx, dy, dz));
        if (length < 1e-6) {
            return;
        }
        float r = big ? 1.5F : 0.6F;
        for (int i = 0; i < (big ? 3 : 1); i++) { // the flash
            puff(x, y, z, 0.05, MUZZLE, r, r * 1.8F, 4 + RANDOM.nextInt(3), 0xFFFFFFF0, 0x00FF9040, 0, true); // its plume's white-hot to orange
        }
        for (int i = 0; i < (big ? 8 : 2); i++) { // smoke blown out the muzzle, slowing as it spreads
            double speed = (big ? 0.6 : 0.3) * (0.3 + RANDOM.nextDouble());
            puff(x, y, z, 0.03, dx / length * speed, dy / length * speed, dz / length * speed, MUZZLE, r * 0.6F, r * 2.5F,
                    30 + RANDOM.nextInt(30), 0xD0C8B8A8, 0x00808080, 0.005F, false); // then its grey
        }
    }

    /** One trail puff at (x, y, z), if it is past where Big Cannons' own trail shows. */
    static void trail(double x, double y, double z) {
        if (far(x, y, z)) {
            puff(x, y, z, 0.02, TRAIL, 1.2F, 3F, 40, 0xA0C8C8C8, 0x00A0A0A0, 0.01F, false);
        }
    }

    /** Blocks between a missile's air-streak puffs, and how long (ticks) the streak hangs. */
    private static final double STREAK_STEP = 2;
    private static final int STREAK_TICKS = 50;

    /**
     * A missile's air streak from (x0, y0, z0) to (x1, y1, z1): a thin white vapour line, near or far (our missiles
     * have no vanilla particles), that widens and thins out as it hangs.
     */
    static void airStreak(double x0, double y0, double z0, double x1, double y1, double z1) {
        airStreak(x0, y0, z0, x1, y1, z1, STREAK_STEP, STREAK_TICKS, 1);
    }

    /** {@link #airStreak} with puffs {@code step} blocks apart, hanging {@code ticks}, {@code width} times a missile's. */
    static void airStreak(double x0, double y0, double z0, double x1, double y1, double z1, double step, int ticks, float width) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        int n = Math.max(1, (int) Math.ceil(Math.sqrt(sq(dx, dy, dz)) / step));
        for (int k = 0; k < n; k++) {
            double t = k / (double) n;
            puff(x0 + dx * t, y0 + dy * t, z0 + dz * t, 0.004, TRAIL, 0.5F * width, 2.2F * width, ticks - RANDOM.nextInt(8),
                    0xC0F4F6FA, 0x00E4E8EE, 0.002F, false);
        }
    }

    /** Most fires a damaged ship burns, at its biggest craters. */
    private static final int MAX_FIRES = 4;
    /** About one smoke puff each fire every this many ticks, by damage stage: thicker as it gets worse. */
    private static final int[] SMOKE_EVERY = {0, 6, 4, 2};

    /**
     * Damaged battle ships burn (the user's lightweight damage, 2026-12-02): fire and dark smoke at their biggest craters
     * (one more fire a stage, at most {@link #MAX_FIRES}), real or far, as the ship is drawn this frame. The smoke hangs
     * where it rose, so a ship under way trails it.
     * shortcut: placed by heading only, not the deck's tilt; a few blocks off on a ship rolling hard.
     */
    private static void burning() {
        for (DistantShips.Far ship : DistantArmyRenderer.shipsThisFrame) {
            int stage = Math.min(ship.damage(), SMOKE_EVERY.length - 1);
            if (stage <= 0) {
                continue;
            }
            List<double[]> craters = ship.craters();
            double sin = Math.sin(ship.yaw()), cos = Math.cos(ship.yaw());
            double keel = ship.keelY() + ship.lift();
            int fires = Math.min(Math.min(stage + 1, MAX_FIRES), craters.size());
            for (int k = 0; k < fires; k++) {
                if (RANDOM.nextInt(SMOKE_EVERY[stage]) != 0) {
                    continue;
                }
                double[] c = craters.get(k);
                // Out of its frame as Quaterniond.rotationY turns it: +z toward +x.
                fire(ship.x() + c[0] * cos + c[2] * sin, keel + c[1] + 0.5, ship.z() - c[0] * sin + c[2] * cos, stage);
            }
        }
    }

    /** One flicker of flame and a dark smoke puff at (x, y, z), the smoke the bigger the worse the {@code stage}: a ship's fire, or a wreck's. */
    static void fire(double x, double y, double z, int stage) {
        puff(x, y, z, 0.02, EXPLOSION, 0.8F, 1.6F, 8 + RANDOM.nextInt(6), 0xFFFFB040, 0x00FF4000, 0.03F, true); // flame
        puff(x, y + 0.5, z, 0.03, TRAIL, 1.5F, 4F + stage, 60 + RANDOM.nextInt(30), 0xD0262626, 0x00383838, 0.04F, false); // smoke
    }

    private static void puff(double x, double y, double z, double spread, int s, float from, float to, int ticks, int c0, int c1, float up, boolean glow) {
        puff(x, y, z, spread, 0, 0, 0, s, from, to, ticks, c0, c1, up, glow);
    }

    /**
     * A puff at (x, y, z) blown (vx, vy, vz) blocks a tick plus a random {@code spread}, in frame set {@code s}, growing
     * {@code from} to {@code to} over {@code ticks}, coloured {@code c0} to {@code c1}, rising toward {@code up} blocks a
     * tick a tick as it did here; a {@code glow} is added on, full bright. On the GPU ({@link Puffs}), written once.
     */
    private static void puff(double x, double y, double z, double spread, double vx, double vy, double vz, int s, float from, float to,
                             int ticks, int c0, int c1, float up, boolean glow) {
        double bx = vx + RANDOM.nextGaussian() * spread, by = vy + RANDOM.nextGaussian() * spread, bz = vz + RANDOM.nextGaussian() * spread;
        // Its rise as it was stepped here: added each tick to a drift keeping 0.9 of itself, so it settles at 10x a tick.
        Puffs.puff(x, y, z, bx * 20, by * 20, bz * 20, ticks / 20F, from, to, up * 200, DRIFT_DRAG, s, glow ? Puffs.GLOW : 0, c0, c1);
    }

    private static boolean far(double x, double y, double z) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return sq(x - eye.x, y - eye.y, z - eye.z) > NEAR * NEAR;
    }

    private static double sq(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    /** Each client tick: the GPU's clocks on, far shells fly on, tracked big shells leave their trail. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            if (mc.level == null) {
                Puffs.forget();
                SHELLS.clear();
            }
            return;
        }
        RoundStreaks.tick();
        Puffs.tick();
        burning();
        hulls(mc.gameRenderer.getMainCamera().getPosition());
        List<Vec3> bursts = new ArrayList<>();
        SHELLS.removeIf(s -> {
            boolean tracer = s[7] > 0;
            s[4] += s[8];
            for (int k = 3; k < 6; k++) {
                s[k] *= 1 - s[9];
            }
            double x0 = s[0], y0 = s[1], z0 = s[2];
            s[0] += s[3];
            s[1] += s[4];
            s[2] += s[5];
            if (!tracer) {
                trail(s[0], s[1], s[2]);
            }
            // Bursts on a far ship drawn in its way (the user's, 2026-11-29: they passed straight through); its first tick
            // clear of the ship that fired it, as the server's rounds are (AutoRounds.fly).
            Vec3 struck = s[6] < 1 || hullCount == 0 ? null : farShipOnPath(x0, y0, z0, s[0], s[1], s[2]);
            if (struck != null) {
                bursts.add(struck); // burst after: blast takes shells out of this list
                return true;
            }
            return ++s[6] > s[10] || s[1] < mc.level.getMinBuildHeight()
                    || !mc.level.getBlockState(net.minecraft.core.BlockPos.containing(s[0], s[1], s[2])).isAir();
        });
        bursts.forEach(b -> blast(b.x, b.y, b.z, 1.5F, 1));
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof net.minecraft.world.entity.projectile.Projectile) {
                ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
                if (id.getNamespace().equals("createbigcannons")) {
                    boolean auto = id.getPath().contains("autocannon");
                    if (e.tickCount <= 1) { // just fired, as this client first has it: its gun's flash
                        Vec3 v = e.getDeltaMovement();
                        muzzle(e.getX(), e.getY(), e.getZ(), v.x, v.y, v.z, !auto);
                    }
                    if (!auto) {
                        trail(e.getX(), e.getY(), e.getZ());
                    }
                }
            }
        }
    }

    /** Doubles a far ship's hull box takes in {@link #hulls}: x z reach bottom top sin cos halfLength halfWidth. */
    private static final int HULL = 9;
    /** This tick's far ships a round can burst on, flat, worked out once ({@link #hulls}) so each round tests only numbers. */
    private static double[] hulls = new double[HULL * 64];
    private static int hullCount;

    /**
     * Each tick, before the rounds fly: every ship drawn far off (its sprite's hull box, as the captain's cursor picks it:
     * CaptainMode.eachShip) within the Medium Band; a real one's blocks end rounds by the server's news.
     */
    private static void hulls(Vec3 eye) {
        hullCount = 0;
        if (SHELLS.isEmpty()) {
            return;
        }
        double band = DistantShips.band() * DistantShips.band();
        for (DistantShips.Far f : DistantArmyRenderer.shipsThisFrame) {
            if (f.real() || f.want() == null && f.body() == null
                    || f.want() != null && f.want().battle() != null && sq(f.x() - eye.x, 0, f.z() - eye.z) > band) {
                continue;
            }
            double halfLength = f.length() / 2.0 + 2, halfWidth = (f.size() != null ? f.size().width : f.length() / 3.0) / 2 + 2;
            double keel = f.keelY();
            if (hullCount + HULL > hulls.length) {
                hulls = java.util.Arrays.copyOf(hulls, hulls.length * 2);
            }
            double[] h = hulls;
            int i = hullCount;
            h[i] = f.x();
            h[i + 1] = f.z();
            h[i + 2] = halfLength + halfWidth; // past its corners' reach
            h[i + 3] = keel - 2;
            h[i + 4] = keel + (f.size() != null ? f.size().deck : 8) + 6;
            h[i + 5] = Math.sin(f.yaw());
            h[i + 6] = Math.cos(f.yaw());
            h[i + 7] = halfLength;
            h[i + 8] = halfWidth;
            hullCount += HULL;
        }
    }

    /** Where the path (x0 y0 z0)→(x1 y1 z1) first enters one of this tick's {@link #hulls}; null if none. */
    @org.jetbrains.annotations.Nullable
    private static Vec3 farShipOnPath(double x0, double y0, double z0, double x1, double y1, double z1) {
        Vec3 best = null;
        double nearest = Double.MAX_VALUE, step = Math.sqrt(sq(x1 - x0, y1 - y0, z1 - z0));
        for (int i = 0; i < hullCount; i += HULL) {
            double x = hulls[i], z = hulls[i + 1], r = hulls[i + 2] + step, bottom = hulls[i + 3], top = hulls[i + 4];
            double dx = x1 - x, dz = z1 - z;
            if (dx * dx + dz * dz > r * r || y1 < bottom - step || y1 > top + step) {
                continue; // nowhere near: most ships, most rounds (no root taken)
            }
            double sn = hulls[i + 5], c = hulls[i + 6], halfLength = hulls[i + 7], halfWidth = hulls[i + 8];
            // Into the sprite's frame (z along its bow, x across), clipped there, and back out.
            double ax = x0 - x, az = z0 - z, bx = x1 - x, bz = z1 - z;
            var hit = new net.minecraft.world.phys.AABB(-halfWidth, bottom, -halfLength, halfWidth, top, halfLength)
                    .clip(new Vec3(ax * c - az * sn, y0, ax * sn + az * c), new Vec3(bx * c - bz * sn, y1, bx * sn + bz * c));
            if (hit.isPresent()) {
                Vec3 h = hit.get();
                Vec3 at = new Vec3(x + h.x * c + h.z * sn, h.y, z - h.x * sn + h.z * c);
                double d = sq(at.x - x0, at.y - y0, at.z - z0);
                if (d < nearest) {
                    nearest = d;
                    best = at;
                }
            }
        }
        return best;
    }

    // ---- drawing ----

    public static void render(PoseStack pose, Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 eye = camera.getPosition();
        Puffs.render(pose.last().pose(), camera, partialTick); // every puff: smoke, flashes, flames, sparks
        // The glow (HighFleet's, the user's 2026-11-26): tracers, shells, missiles and jets as white-hot cores in orange
        // halos, added onto what is behind them so they burn; every halo is worked out on the GPU (RoundStreaks). The
        // server's rounds fly there too; the rest are handed over here, one record each.
        for (double[] s : SHELLS) {
            boolean tracer = s[7] > 0;
            RoundStreaks.glow(s[0] + s[3] * partialTick, s[1] + s[4] * partialTick, s[2] + s[5] * partialTick, s[3], s[4], s[5],
                    tracer ? 1 : SHELL_GLOW, tracer ? RoundStreaks.AUTO_WIDTH : RoundStreaks.HEAVY_WIDTH,
                    tracer ? RoundStreaks.YELLOW_EDGE : RoundStreaks.RED_EDGE);
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            boolean tracer = e.distanceToSqr(eye) > TRACER_NEAR * TRACER_NEAR && tracer(e);
            if (tracer || bigShell(e)) {
                Vec3 v = e.getDeltaMovement();
                Vec3 p = e.getPosition(partialTick);
                RoundStreaks.glow(p.x, p.y, p.z, v.x, v.y, v.z, tracer ? 1 : SHELL_GLOW, tracer ? RoundStreaks.AUTO_WIDTH : RoundStreaks.HEAVY_WIDTH,
                        tracer ? RoundStreaks.YELLOW_EDGE : RoundStreaks.RED_EDGE);
            }
        }
        LevititeCues.glowMissiles(partialTick);
        SkyFigures.glowJets(partialTick);
        RoundStreaks.render(pose.last().pose(), camera, partialTick);
    }

    /** A far airship's sprite shell at (x, y, z) moving (vx, vy, vz) a tick: glows as a real one, drawn this frame or the next. */
    static void glowShell(double x, double y, double z, double vx, double vy, double vz) {
        RoundStreaks.glow(x, y, z, vx, vy, vz, SHELL_GLOW, RoundStreaks.HEAVY_WIDTH, RoundStreaks.RED_EDGE);
    }

    /** A missile's glow (the user's, 2026-11-26: its glow is its look): a big shell's, bigger, its sprite near and far. */
    private static final float MISSILE_GLOW = 4.5F;

    /** A missile at (x, y, z) moving (vx, vy, vz) a tick: burns as {@link #glowShell}, at {@link #MISSILE_GLOW}, no edge. */
    static void glowMissile(double x, double y, double z, double vx, double vy, double vz) {
        RoundStreaks.glow(x, y, z, vx, vy, vz, MISSILE_GLOW, 1, RoundStreaks.NO_EDGE);
    }

    /** A jet engine's glow: a missile's, smaller, its streak {@link #JET_TAIL} blocks back. shortcut: guesses, tune in game. */
    private static final float JET_GLOW = 2.5F;
    private static final double JET_TAIL = 6;

    /** A fighter's tail at (x, y, z), its bow along unit (bx, by, bz): its engine burns there, streaking back as a missile's. */
    static void glowJet(double x, double y, double z, double bx, double by, double bz) {
        RoundStreaks.glow(x, y, z, bx * JET_TAIL, by * JET_TAIL, bz * JET_TAIL, JET_GLOW, 1, RoundStreaks.NO_EDGE);
    }

    /** Whether {@code e} is a Big Cannons shell (no autocannon round: those are ours, AutoRounds). */
    private static boolean bigShell(Entity e) {
        if (!(e instanceof net.minecraft.world.entity.projectile.Projectile)) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return id.getNamespace().equals("createbigcannons") && !id.getPath().contains("autocannon");
    }

    private static boolean tracerBroken;

    /** Whether {@code e} is a Big Cannons autocannon round this client has as a tracer. */
    private static boolean tracer(Entity e) {
        if (tracerBroken) {
            return false;
        }
        try {
            return e instanceof rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile p && p.isTracer();
        } catch (LinkageError err) {
            tracerBroken = true; // Big Cannons missing or changed: no tracked tracers drawn
            return false;
        }
    }
}
