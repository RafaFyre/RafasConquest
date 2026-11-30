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
    /** Glow records a frame (a tracer is 2 x TRACER_DOTS): 3000 tracers, as jets now fire over a thousand at once (2026-11-28). */
    private static final int MAX_GLOW = 60000;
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
    /** Glowing dots along a tracer's last tick of flight, which read as one streak: a white-hot core in an orange halo. */
    private static final int TRACER_DOTS = 10;
    private static final int CORE_HEAD = 0xFFFFF6D0, CORE_TAIL = 0x60FFA040, HALO_HEAD = 0x80FF8A30, HALO_TAIL = 0x00FF3010;
    /** A big shell's glow against a tracer's: HighFleet's shells burn as bigger, brighter heads. */
    private static final float SHELL_GLOW = 2.5F;
    /**
     * A fighter's tracer's glow (the user's, 2026-11-26: never seen before): twice an autocannon tracer's, so its bursts,
     * gone in a dozen ticks at its speed, still show as bright dashes, near and far.
     */
    private static final float FIGHTER_TRACER = 2F;

    private static final int EXPLOSION = 0, FLAK = 1, TRAIL = 2, TRACER = 3, MUZZLE = 4;
    private static final String[][] SETS = {
            frames("createbigcannons:explosion_smoke", 11),
            frames("createbigcannons:flak_smoke", 8),
            frames("minecraft:big_smoke_", 12),
            {"minecraft:glow"},
            frames("createbigcannons:cannon_smoke_", 11)}; // Big Cannons' muzzle plume

    private static String[] frames(String prefix, int n) {
        String[] out = new String[n];
        for (int i = 0; i < n; i++) {
            out[i] = prefix + i;
        }
        return out;
    }

    // Puffs, as plain arrays: thousands of them, no object each.
    private static final float[] px = new float[MAX_PUFFS], py = new float[MAX_PUFFS], pz = new float[MAX_PUFFS];
    private static final double[] wx = new double[MAX_PUFFS], wy = new double[MAX_PUFFS], wz = new double[MAX_PUFFS];
    private static final float[] size0 = new float[MAX_PUFFS], size1 = new float[MAX_PUFFS], rise = new float[MAX_PUFFS];
    private static final int[] age = new int[MAX_PUFFS], life = new int[MAX_PUFFS], set = new int[MAX_PUFFS],
            colour0 = new int[MAX_PUFFS], colour1 = new int[MAX_PUFFS];
    private static int puffs;
    /** Far shells in flight: x y z, vx vy vz, ticks. */
    private static final List<double[]> SHELLS = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private FarSmoke() {
    }

    // ---- what makes smoke ----

    /** A Big Cannons blast of {@code radius} at (x, y, z); kind 1 is flak. Ends any far shell there. */
    public static void blast(double x, double y, double z, float radius, int kind) {
        SHELLS.removeIf(s -> sq(s[0] - x, s[1] - y, s[2] - z) < 144);
        if (!far(x, y, z)) {
            return;
        }
        float r = Math.max(1.5F, radius);
        boolean flak = kind == 1;
        int smokeSet = flak ? FLAK : EXPLOSION;
        for (int i = 0; i < 5; i++) { // the flash
            puff(x, y, z, r * 0.15, smokeSet, r * 0.8F, r * 1.6F, 10 + RANDOM.nextInt(8), 0xFFFFE6A0, 0x00FF7020, 0);
        }
        int n = Math.min(30, 8 + (int) (r * 2));
        for (int i = 0; i < n; i++) {
            puff(x, y, z, r * 0.05, smokeSet, r * 0.6F, r * 2F, 50 + RANDOM.nextInt(40),
                    flak ? 0xF0383838 : 0xF0A08868, flak ? 0x00202020 : 0x00404040, 0.01F);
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
     * This tick's autocannon and machine-gun rounds from the server ({@code bridge.AutoRounds}: ours, not Big Cannons'
     * entities): each fired flown here as a tracer streak, near or far; each ended taken out where it ended, a flak burst
     * drawn as one ({@code fired} {x y z vx vy vz}, {@code ended} {x y z kind} each).
     */
    public static void rounds(float[] fired, float[] ended) {
        for (int k = 0; k + 6 < fired.length; k += 7) {
            shell(fired[k], fired[k + 1], fired[k + 2], fired[k + 3], fired[k + 4], fired[k + 5], true);
            double[] s = SHELLS.get(SHELLS.size() - 1);
            float kind = fired[k + 6]; // bridge.AutoRounds: 1 a fighter's, 2 a big shell, 3 a captain's round
            if (kind == 1) {
                s[7] = FIGHTER_TRACER; // a fighter's: its own, bigger glow
                s[10] = rafasconquest.battle.RoundFlight.FIGHTER_LIFE; // it burns as long as the server flies it
            } else if (kind >= 2) { // flown without drag, as far as the server flies it: its end news takes it out
                s[7] = kind == 2 ? SHELL_GLOW : 1;
                s[8] = kind == 2 ? GRAVITY : TRACER_GRAVITY;
                s[9] = 0;
                s[10] = SHELL_TICKS;
            }
        }
        for (int k = 0; k + 3 < ended.length; k += 4) {
            double x = ended[k], y = ended[k + 1], z = ended[k + 2];
            double[] nearest = null;
            double best = Double.MAX_VALUE;
            for (double[] s : SHELLS) {
                // Within a tick and a half of its flight: a 20 b/t captain's round is a tick off the server's by 20 blocks.
                double d = sq(s[0] - x, s[1] - y, s[2] - z), reach = Math.max(ROUND_END_REACH, 1.5 * Math.sqrt(sq(s[3], s[4], s[5])));
                if (s[7] > 0 && d < best && d < reach * reach) {
                    best = d;
                    nearest = s;
                }
            }
            SHELLS.remove(nearest);
            if (ended[k + 3] == 1) {
                blast(x, y, z, 1.5F, 1); // flak
            } else if (ended[k + 3] == 3) { // a big shell burst on what it struck
                if (nearest != null) { // none: its copy already burst on a far ship drawn in its way
                    blast(x, y, z, 1.5F, 1);
                }
                LevititeSounds.shellHit(x, y, z);
            } else if (ended[k + 3] == 0) {
                if (nearest != null) {
                    blast(x, y, z, 1.5F, 1); // past Big Cannons' own sparks: the round bursts on what it struck
                }
                LevititeSounds.ricochet(x, y, z); // an autocannon round struck something
            }
        }
    }

    /** How far (blocks) from where the server says a round ended this client's copy of it may be, to be taken out. */
    private static final double ROUND_END_REACH = 8;

    /**
     * A gun's flash and smoke as it fires from (x, y, z) along (dx, dy, dz), if past where Big Cannons' own plume shows:
     * a big gun's (a Big Cannon's), or an autocannon's, smaller.
     */
    static void muzzle(double x, double y, double z, double dx, double dy, double dz, boolean big) {
        double length = Math.sqrt(sq(dx, dy, dz));
        if (length < 1e-6 || !far(x, y, z)) {
            return;
        }
        float r = big ? 1.5F : 0.6F;
        for (int i = 0; i < (big ? 3 : 1); i++) { // the flash
            puff(x, y, z, 0.05, MUZZLE, r, r * 1.8F, 4 + RANDOM.nextInt(3), 0xFFFFFFF0, 0x00FF9040, 0); // its plume's white-hot to orange
        }
        for (int i = 0; i < (big ? 8 : 2); i++) { // smoke blown out the muzzle, slowing as it spreads
            double speed = (big ? 0.6 : 0.3) * (0.3 + RANDOM.nextDouble());
            puff(x, y, z, 0.03, MUZZLE, r * 0.6F, r * 2.5F, 30 + RANDOM.nextInt(30), 0xD0C8B8A8, 0x00808080, 0.005F); // then its grey
            int last = puffs - 1;
            if (last >= 0 && age[last] == 0 && set[last] == MUZZLE) {
                px[last] += (float) (dx / length * speed);
                py[last] += (float) (dy / length * speed);
                pz[last] += (float) (dz / length * speed);
            }
        }
    }

    /** One trail puff at (x, y, z), if it is past where Big Cannons' own trail shows. */
    static void trail(double x, double y, double z) {
        if (far(x, y, z)) {
            puff(x, y, z, 0.02, TRAIL, 1.2F, 3F, 40, 0xA0C8C8C8, 0x00A0A0A0, 0.01F);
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
                    0xC0F4F6FA, 0x00E4E8EE, 0.002F);
        }
    }

    private static void puff(double x, double y, double z, double spread, int s, float from, float to, int ticks, int c0, int c1, float up) {
        if (puffs >= MAX_PUFFS) {
            return;
        }
        int i = puffs++;
        wx[i] = x;
        wy[i] = y;
        wz[i] = z;
        // Its drift a tick, kept in px/py/pz until it moves (see tick).
        px[i] = (float) (RANDOM.nextGaussian() * spread);
        py[i] = (float) (RANDOM.nextGaussian() * spread);
        pz[i] = (float) (RANDOM.nextGaussian() * spread);
        size0[i] = from;
        size1[i] = to;
        rise[i] = up;
        age[i] = 0;
        life[i] = ticks;
        set[i] = s;
        colour0[i] = c0;
        colour1[i] = c1;
    }

    private static boolean far(double x, double y, double z) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return sq(x - eye.x, y - eye.y, z - eye.z) > NEAR * NEAR;
    }

    private static double sq(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    /** Each client tick: puffs drift and fade, far shells fly on, tracked big shells leave their trail. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            if (mc.level == null) {
                puffs = 0;
                SHELLS.clear();
            }
            return;
        }
        for (int i = 0; i < puffs; i++) {
            if (++age[i] >= life[i]) {
                swapOut(i--);
                continue;
            }
            wx[i] += px[i];
            wy[i] += py[i];
            wz[i] += pz[i];
            px[i] *= 0.9F;
            py[i] = py[i] * 0.9F + rise[i];
            pz[i] *= 0.9F;
        }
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
        double band = DistantShips.MEDIUM_BAND * DistantShips.MEDIUM_BAND;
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

    private static void swapOut(int i) {
        int last = --puffs;
        px[i] = px[last];
        py[i] = py[last];
        pz[i] = pz[last];
        wx[i] = wx[last];
        wy[i] = wy[last];
        wz[i] = wz[last];
        size0[i] = size0[last];
        size1[i] = size1[last];
        rise[i] = rise[last];
        age[i] = age[last];
        life[i] = life[last];
        set[i] = set[last];
        colour0[i] = colour0[last];
        colour1[i] = colour1[last];
    }

    // ---- drawing ----

    /** A puff's record: x y z from the camera, size, its frame's u0 v0 u1 v1, colour (r g b a, a byte each). */
    private static final int INSTANCE_BYTES = 40;
    private static ByteBuffer instances;
    private static int program = -1, vao, instanceBuffer, mvp, right, up, atlasUniform, soft;
    private static boolean usable = true;

    public static void render(PoseStack pose, Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !ready()) {
            return;
        }
        TextureAtlas atlas = (TextureAtlas) mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
        TextureAtlasSprite[][] sprites = new TextureAtlasSprite[SETS.length][];
        for (int s = 0; s < SETS.length; s++) { // looked up each frame: a resource reload moves them
            List<TextureAtlasSprite> found = new ArrayList<>();
            for (String name : SETS[s]) {
                TextureAtlasSprite sprite = atlas.getSprite(ResourceLocation.parse(name));
                if (!sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
                    found.add(sprite);
                }
            }
            sprites[s] = found.toArray(new TextureAtlasSprite[0]);
        }
        Vec3 eye = camera.getPosition();
        if (instances == null) {
            instances = MemoryUtil.memAlloc(Math.max(MAX_PUFFS, MAX_GLOW) * INSTANCE_BYTES);
        }
        int n = 0;
        for (int i = 0; i < puffs; i++) {
            TextureAtlasSprite[] frames = sprites[set[i]];
            if (frames.length == 0) {
                continue;
            }
            float t = Math.min(1, (age[i] + partialTick) / life[i]);
            float x = (float) (wx[i] + px[i] * partialTick - eye.x);
            float y = (float) (wy[i] + py[i] * partialTick - eye.y);
            float z = (float) (wz[i] + pz[i] * partialTick - eye.z);
            float size = Math.max(size0[i] + (size1[i] - size0[i]) * t, (float) Math.sqrt(x * x + y * y + z * z) * MIN_SHARE);
            TextureAtlasSprite f = frames[Math.min(frames.length - 1, (int) (t * frames.length))];
            int at = n * INSTANCE_BYTES;
            instances.putFloat(at, x).putFloat(at + 4, y).putFloat(at + 8, z).putFloat(at + 12, size);
            instances.putFloat(at + 16, f.getU0()).putFloat(at + 20, f.getV0()).putFloat(at + 24, f.getU1()).putFloat(at + 28, f.getV1());
            instances.putInt(at + 32, rgba(colour0[i], colour1[i], t));
            n++;
        }
        if (n > 0) {
            draw(pose.last().pose(), camera, atlas.getId(), n, false);
        }
        // The glow (HighFleet's, the user's 2026-11-26): tracers and big shells as white-hot cores in orange halos, added
        // onto what is behind them so they burn, and the nearest light the hulls about them (RoundLights, Veil).
        int g = 0;
        List<double[]> heads = new ArrayList<>();
        for (int k = SHELLS.size() - 1; k >= 0; k--) { // newest first: past the budget, the oldest go unseen, not fresh bursts
            double[] s = SHELLS.get(k);
            if (g + 2 * TRACER_DOTS <= MAX_GLOW) {
                double x = s[0] + s[3] * partialTick, y = s[1] + s[4] * partialTick, z = s[2] + s[5] * partialTick;
                float scale = s[7] > 0 ? (float) s[7] : SHELL_GLOW; // a tracer's own scale (1, a fighter's bigger)
                g = streak(g, eye, x, y, z, s[3], s[4], s[5], scale);
                heads.add(new double[]{x, y, z, scale});
            }
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            boolean tracer = e.distanceToSqr(eye) > TRACER_NEAR * TRACER_NEAR && tracer(e);
            if (g + 2 * TRACER_DOTS <= MAX_GLOW && (tracer || bigShell(e))) {
                Vec3 v = e.getDeltaMovement();
                Vec3 p = e.getPosition(partialTick);
                float scale = tracer ? 1 : SHELL_GLOW;
                g = streak(g, eye, p.x, p.y, p.z, v.x, v.y, v.z, scale);
                heads.add(new double[]{p.x, p.y, p.z, scale});
            }
        }
        LevititeCues.glowMissiles(partialTick);
        SkyFigures.glowJets(partialTick);
        for (double[] s : SPRITE_SHELLS) {
            if (g + 2 * TRACER_DOTS <= MAX_GLOW) {
                g = streak(g, eye, s[0], s[1], s[2], s[3], s[4], s[5], (float) s[6]);
                heads.add(new double[]{s[0], s[1], s[2], s[6]});
            }
        }
        SPRITE_SHELLS.clear();
        if (g > 0) {
            draw(pose.last().pose(), camera, atlas.getId(), g, true);
        }
        heads.addAll(Thrusters.takeLights());
        RoundLights.update(eye, heads);
    }

    /** Far airships' sprite shells this frame ({@link ArrowVolleys#shells}), {x y z vx vy vz} each, glowing with the rest. */
    private static final List<double[]> SPRITE_SHELLS = new ArrayList<>();

    /** A far airship's sprite shell at (x, y, z) moving (vx, vy, vz) a tick: glows as a real one, drawn this frame or the next. */
    static void glowShell(double x, double y, double z, double vx, double vy, double vz) {
        glow(x, y, z, vx, vy, vz, SHELL_GLOW);
    }

    /** A missile's glow (the user's, 2026-11-26: its glow is its look): a big shell's, bigger, its sprite near and far. */
    private static final float MISSILE_GLOW = 4.5F;

    /** A missile at (x, y, z) moving (vx, vy, vz) a tick: burns as {@link #glowShell}, at {@link #MISSILE_GLOW}. */
    static void glowMissile(double x, double y, double z, double vx, double vy, double vz) {
        glow(x, y, z, vx, vy, vz, MISSILE_GLOW);
    }

    /** A jet engine's glow: a missile's, smaller, its streak {@link #JET_TAIL} blocks back. shortcut: guesses, tune in game. */
    private static final float JET_GLOW = 2.5F;
    private static final double JET_TAIL = 6;

    /** A fighter's tail at (x, y, z), its bow along unit (bx, by, bz): its engine burns there, streaking back as a missile's. */
    static void glowJet(double x, double y, double z, double bx, double by, double bz) {
        glow(x, y, z, bx * JET_TAIL, by * JET_TAIL, bz * JET_TAIL, JET_GLOW);
    }

    private static void glow(double x, double y, double z, double vx, double vy, double vz, float scale) {
        if (SPRITE_SHELLS.size() < MAX_GLOW / (2 * TRACER_DOTS)) {
            SPRITE_SHELLS.add(new double[]{x, y, z, vx, vy, vz, scale});
        }
    }

    /** Whether {@code e} is a Big Cannons shell (no autocannon round: those are ours, AutoRounds). */
    private static boolean bigShell(Entity e) {
        if (!(e instanceof net.minecraft.world.entity.projectile.Projectile)) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return id.getNamespace().equals("createbigcannons") && !id.getPath().contains("autocannon");
    }

    /**
     * A tracer (a shell at {@code scale}) at (x, y, z) moving (vx, vy, vz) a tick, as {@link #TRACER_DOTS} soft dots
     * back along its last tick, each a halo and a core, bright at its head and fading to its tail, put in from glow
     * record {@code n}; the next free record.
     */
    private static int streak(int n, Vec3 eye, double x, double y, double z, double vx, double vy, double vz, float scale) {
        for (int d = 0; d < TRACER_DOTS; d++) {
            float t = d / (float) TRACER_DOTS;
            float dx = (float) (x - vx * t - eye.x), dy = (float) (y - vy * t - eye.y), dz = (float) (z - vz * t - eye.z);
            float far = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * MIN_SHARE;
            n = glowDot(n, dx, dy, dz, Math.max(1.4F * scale * (1 - t * 0.6F), far * 1.5F), rgba(HALO_HEAD, HALO_TAIL, t));
            n = glowDot(n, dx, dy, dz, Math.max(0.3F * scale * (1 - t * 0.5F), far * 0.5F), rgba(CORE_HEAD, CORE_TAIL, t));
        }
        return n;
    }

    private static int glowDot(int n, float x, float y, float z, float size, int colour) {
        int at = n * INSTANCE_BYTES;
        instances.putFloat(at, x).putFloat(at + 4, y).putFloat(at + 8, z).putFloat(at + 12, size);
        instances.putFloat(at + 16, 0).putFloat(at + 20, 0).putFloat(at + 24, 0).putFloat(at + 28, 0); // soft: no frame
        instances.putInt(at + 32, colour);
        return n + 1;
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

    /** {@code a} to {@code b} (both ARGB) at {@code t}, as r g b a bytes for the shader. */
    static int rgba(int a, int b, float t) {
        int out = 0;
        for (int shift : new int[]{16, 8, 0, 24}) { // r, g, b, a
            int ca = a >>> shift & 255, cb = b >>> shift & 255;
            out = out << 8 | Math.round(ca + (cb - ca) * t);
        }
        return out;
    }

    /** Draws {@code count} records: smoke over what is behind it, or {@code glow}, soft round dots added onto it. */
    private static void draw(Matrix4f pose, Camera camera, int texture, int count, boolean glow) {
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int oldActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int oldTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int oldSampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
        GL33.glBindSampler(0, 0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        if (glow) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE); // added: light, not paint
        } else {
            RenderSystem.defaultBlendFunc();
        }
        RenderSystem.depthMask(false); // smoke is see-through: it mustn't hide what is drawn after it
        GlStateManager._glUseProgram(program);
        GL20.glUniform1i(soft, glow ? 1 : 0);
        Matrix4f m = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer values = stack.mallocFloat(16);
            m.get(values);
            GL20.glUniformMatrix4fv(mvp, false, values);
        }
        Vector3f left = camera.getLeftVector(), upward = camera.getUpVector();
        GL20.glUniform3f(right, -left.x, -left.y, -left.z);
        GL20.glUniform3f(up, upward.x, upward.y, upward.z);
        GL20.glUniform1i(atlasUniform, 0);
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instanceBuffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, instances.limit(count * INSTANCE_BYTES), GL15.GL_STREAM_DRAW);
        instances.clear();
        GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 6, count);
        GlStateManager._glUseProgram(oldProgram);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTexture);
        GL33.glBindSampler(0, oldSampler);
        GL13.glActiveTexture(oldActive);
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
    }

    private static boolean ready() {
        if (program >= 0) {
            return true;
        }
        if (!usable || !FigureBatches.ready()) { // it checks the card can instance
            usable = false;
            return false;
        }
        int vs = FigureBatches.shader(GL20.GL_VERTEX_SHADER, VERTEX);
        int fs = FigureBatches.shader(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
        if (vs < 0 || fs < 0) {
            usable = false;
            return false;
        }
        int p = GL20.glCreateProgram();
        GL20.glAttachShader(p, vs);
        GL20.glAttachShader(p, fs);
        String[] names = {"Corner", "PosSize", "Uv", "Colour"};
        for (int a = 0; a < names.length; a++) {
            GL20.glBindAttribLocation(p, a, names[a]);
        }
        GL20.glLinkProgram(p);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            RafasConquest.LOGGER.error("[smoke] shader didn't link: {}", GL20.glGetProgramInfoLog(p));
            GL20.glDeleteProgram(p);
            usable = false;
            return false;
        }
        mvp = GL20.glGetUniformLocation(p, "Mvp");
        right = GL20.glGetUniformLocation(p, "Right");
        up = GL20.glGetUniformLocation(p, "Up");
        atlasUniform = GL20.glGetUniformLocation(p, "Atlas");
        soft = GL20.glGetUniformLocation(p, "Soft");
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        vao = GlStateManager._glGenVertexArrays();
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, GlStateManager._glGenBuffers());
        float[] corners = {-0.5F, -0.5F, 0.5F, -0.5F, 0.5F, 0.5F, -0.5F, -0.5F, 0.5F, 0.5F, -0.5F, 0.5F};
        ByteBuffer data = MemoryUtil.memAlloc(corners.length * 4);
        data.asFloatBuffer().put(corners);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(data);
        FigureBatches.floats(0, 2, 8, 0, false);
        instanceBuffer = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instanceBuffer);
        FigureBatches.floats(1, 4, INSTANCE_BYTES, 0, true);
        FigureBatches.floats(2, 4, INSTANCE_BYTES, 16, true);
        FigureBatches.ints(3, 1, INSTANCE_BYTES, 32, true);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
        program = p;
        RafasConquest.LOGGER.info("[smoke] drawing far Big Cannons smoke instanced");
        return true;
    }

    // shortcut: unlit and unfogged; tint by the sky's light if far smoke glows at night.
    private static final String VERTEX = """
            #version 150
            in vec2 Corner;
            in vec4 PosSize;
            in vec4 Uv;
            in uint Colour;
            uniform mat4 Mvp;
            uniform vec3 Right;
            uniform vec3 Up;
            out vec2 uv;
            out vec4 tint;
            out vec2 corner;
            void main() {
                corner = Corner;
                vec3 p = PosSize.xyz + (Right * Corner.x + Up * Corner.y) * PosSize.w;
                gl_Position = Mvp * vec4(p, 1.0);
                uv = vec2(mix(Uv.x, Uv.z, Corner.x + 0.5), mix(Uv.w, Uv.y, Corner.y + 0.5));
                tint = vec4(float((Colour >> 24) & 255u), float((Colour >> 16) & 255u), float((Colour >> 8) & 255u), float(Colour & 255u)) / 255.0;
            }
            """;
    private static final String FRAGMENT = """
            #version 150
            uniform sampler2D Atlas;
            uniform int Soft;
            in vec2 uv;
            in vec4 tint;
            in vec2 corner;
            out vec4 fragColor;
            void main() {
                // A glow dot: no frame, a round falloff, brightest at its middle (a bloom's halo).
                vec4 c = Soft == 1 ? vec4(tint.rgb, tint.a * exp(-dot(corner, corner) * 16.0)) : texture(Atlas, uv) * tint;
                if (c.a < 0.01) {
                    discard;
                }
                fragColor = c;
            }
            """;
}
