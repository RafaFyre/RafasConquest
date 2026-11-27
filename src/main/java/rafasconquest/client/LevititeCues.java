package rafasconquest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.net.LevititeNet;

/**
 * HighFleet's tells, drawn for the player: over each ship near them, its guns' ammo cassette (how many are loaded, and
 * their calibre's letter: L, M, H, S), lit green when the whole volley is ready; and a red beam along each gun the
 * moment before it fires.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID, value = Dist.CLIENT)
public final class LevititeCues {
    private static final String[] CALIBRE = {"L", "M", "H", "S"};
    /** How far (blocks) a ship's cassette can be read: less at night, and less again in rain. */
    private static final double DAY_RANGE = 600, NIGHT_RANGE = 450;
    /** Cues older than this (ms) are dropped: the server stopped sending them. */
    private static final long STALE = 1000;
    private static volatile LevititeNet.GunCues cues = new LevititeNet.GunCues(new float[0], new float[0]);
    private static volatile long at;

    private LevititeCues() {
    }

    public static void cues(LevititeNet.GunCues c) {
        cues = c;
        at = net.minecraft.Util.getMillis();
    }

    /** The last missiles sent, and when. */
    static volatile LevititeNet.MissileView missiles = new LevititeNet.MissileView(new float[0], -1, 0, 0, 0);
    private static volatile long missilesAt;

    /** Missiles near the player: kept to draw their trails, and a lock on the player's own ship raises the alarm. */
    public static void missiles(LevititeNet.MissileView m) {
        missiles = m;
        missilesAt = net.minecraft.Util.getMillis();
        if (m.lockedAt() >= 0) {
            LevititeHud.lock(600);
            LevititeHud.missile(m.lockedAt());
        }
    }

    /** The missiles last flown from, the ticks since, and each missile's velocity (blocks a tick, x y z; NaN: new). */
    private static float[] seen = new float[0];
    private static int sinceSeen;
    private static double[] velocity = new double[0];
    /** Further than this (blocks a tick) from any missile before it, a missile is a new one: no streak back to another. */
    private static final double MAX_STEP = 12;

    /**
     * Each tick, a flying missile lays a white air streak behind it from where it was (the user's, 2026-11-26), and its
     * velocity is kept for its glow ({@link #glowMissiles}).
     */
    @SubscribeEvent
    public static void onTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (level == null || net.minecraft.Util.getMillis() - missilesAt > STALE) {
            seen = new float[0];
            velocity = new double[0];
            return;
        }
        sinceSeen++;
        float[] m = missiles.missiles();
        if (m == seen) {
            return; // the server sends every other tick
        }
        double[] v = new double[m.length / 5 * 3];
        for (int i = 0; i + 4 < m.length; i += 5) {
            int k = i / 5 * 3;
            v[k] = Double.NaN;
            if (m[i + 4] == 2) {
                continue; // still on its rail
            }
            // shortcut: matched to the nearest missile last sent, not by id; send ids if crossing missiles swap streaks.
            int best = -1;
            double near = sq(MAX_STEP * sinceSeen);
            for (int j = 0; j + 4 < seen.length; j += 5) {
                double d = sq(m[i] - seen[j]) + sq(m[i + 1] - seen[j + 1]) + sq(m[i + 2] - seen[j + 2]);
                if (d < near) {
                    near = d;
                    best = j;
                }
            }
            if (best >= 0) {
                v[k] = (m[i] - seen[best]) / (double) sinceSeen;
                v[k + 1] = (m[i + 1] - seen[best + 1]) / (double) sinceSeen;
                v[k + 2] = (m[i + 2] - seen[best + 2]) / (double) sinceSeen;
                FarSmoke.airStreak(seen[best], seen[best + 1], seen[best + 2], m[i], m[i + 1], m[i + 2]);
            }
        }
        seen = m;
        velocity = v;
        sinceSeen = 0;
    }

    /**
     * Each frame, every missile burns white-hot in an orange halo, bigger than a big shell, lighting hulls near it: its
     * glow is its sprite, near and far (the user's, 2026-11-26). One on its rail, or just seen, glows where it is.
     */
    static void glowMissiles(float partialTick) {
        float[] m = seen;
        double[] v = velocity;
        float ahead = sinceSeen + partialTick;
        for (int i = 0, k = 0; i + 4 < m.length && k + 2 < v.length; i += 5, k += 3) {
            if (Double.isNaN(v[k])) {
                FarSmoke.glowMissile(m[i], m[i + 1], m[i + 2], 0, RAIL_GLOW, 0);
            } else {
                FarSmoke.glowMissile(m[i] + v[k] * ahead, m[i + 1] + v[k + 1] * ahead, m[i + 2] + v[k + 2] * ahead, v[k], v[k + 1], v[k + 2]);
            }
        }
    }

    /** A missile not yet seen moving (on its rail, or new) glows with this short tail under it (blocks a tick): rising. */
    private static final double RAIL_GLOW = 0.6;

    private static double sq(double d) {
        return d * d;
    }

    /** The cued ships, five floats each, or none when stale. */
    static float[] ships() {
        return fresh() ? cues.ships() : new float[0];
    }

    private static boolean fresh() {
        return net.minecraft.Util.getMillis() - at < STALE;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || !fresh() || cues.beams().length == 0) {
            return;
        }
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float[] b = cues.beams();
        pose.pushPose();
        var m = pose.last();
        for (int i = 0; i + 5 < b.length; i += 6) {
            float x0 = (float) (b[i] - eye.x), y0 = (float) (b[i + 1] - eye.y), z0 = (float) (b[i + 2] - eye.z);
            float x1 = (float) (b[i + 3] - eye.x), y1 = (float) (b[i + 4] - eye.y), z1 = (float) (b[i + 5] - eye.z);
            float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-3) {
                continue;
            }
            dx /= len;
            dy /= len;
            dz /= len;
            lines.addVertex(m, x0, y0, z0).setColor(1f, 0.1f, 0.05f, 0.9f).setNormal(m, dx, dy, dz);
            lines.addVertex(m, x1, y1, z1).setColor(1f, 0.1f, 0.05f, 0.25f).setNormal(m, dx, dy, dz);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !fresh()) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        float[] s = cues.ships();
        long day = mc.level == null ? 6000 : mc.level.getDayTime() % 24000;
        double seen = day > 13000 && day < 23000 ? NIGHT_RANGE : DAY_RANGE; // HighFleet: 100 km by day, 75 by night
        seen *= 1 - 0.4 * (mc.level == null ? 0 : mc.level.getRainLevel(1));
        for (int i = 0; i + 4 < s.length; i += 5) {
            if (mc.player.distanceToSqr(s[i], s[i + 1], s[i + 2]) > seen * seen) {
                continue;
            }
            double[] p = project(mc, new Vec3(s[i], s[i + 1], s[i + 2]), g.guiWidth(), g.guiHeight());
            if (p == null) {
                continue;
            }
            cassette(g, (int) p[0], (int) p[1], s[i + 3], CALIBRE[Math.max(0, Math.min(3, (int) s[i + 4]))]);
        }
    }

    /** A ship's ammo cassette: a bar of how loaded its guns are, its calibre's letter, and a lamp lit when all are. */
    private static void cassette(GuiGraphics g, int x, int y, float loaded, String calibre) {
        int w = 22;
        int colour = loaded >= 0.999f ? 0xFF60E070 : loaded > 0 ? 0xFFE8B048 : 0xFFE04020;
        g.fill(x - w / 2 - 1, y - 4, x + w / 2 + 1, y + 1, 0x90000000);
        g.fill(x - w / 2, y - 3, x - w / 2 + (int) (w * loaded), y, colour);
        g.drawString(Minecraft.getInstance().font, calibre, x + w / 2 + 3, y - 6, colour);
        if (loaded >= 0.999f) {
            g.fill(x - 2, y - 9, x + 2, y - 5, 0xFF60E070); // the "fully loaded" lamp
        }
    }

    /** Where a point of the world falls on the gui, or null behind the camera. */
    @Nullable
    static double[] project(Minecraft mc, Vec3 at, int width, int height) {
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        org.joml.Vector3f f = camera.getLookVector(), u = camera.getUpVector(), l = camera.getLeftVector();
        double rx = at.x - eye.x, ry = at.y - eye.y, rz = at.z - eye.z;
        double z = rx * f.x() + ry * f.y() + rz * f.z();
        if (z < 0.5) {
            return null;
        }
        double tan = Math.tan(Math.toRadians(mc.options.fov().get()) / 2), aspect = (double) width / height;
        double x = -(rx * l.x() + ry * l.y() + rz * l.z()) / (z * tan * aspect);
        double y = (rx * u.x() + ry * u.y() + rz * u.z()) / (z * tan);
        if (Math.abs(x) > 1.1 || Math.abs(y) > 1.1) {
            return null;
        }
        return new double[]{(x + 1) / 2 * width, (1 - y) / 2 * height};
    }
}
