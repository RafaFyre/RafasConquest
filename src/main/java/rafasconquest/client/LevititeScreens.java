package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import rafasconquest.battle.Silhouette;
import rafasconquest.net.LevititeNet;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * The helm's HUD, after HighFleet's: translucent CRT monitors in the corners (the ammo cassette and alarm lamps top
 * left; the ship's cut-away bottom left, damage yellow then red; the target's bottom right, its magazines orange), a thin
 * amber overlay (heading, POW / ETL / ETR, the M/S and ALT tapes), and yellow warnings top centre. The weather gets in
 * (rain and snow haze the glass, storms fill it with static, night dims it) and so does the fight (near hits shake it,
 * hits on the ship glitch it, hard flying blacks the edges out).
 */
final class LevititeScreens {
    static final int AMBER = 0xFFE8B048, AMBER_DIM = 0x80E8B048, YELLOW = 0xFFF0D040, RED = 0xFFE04020, GREEN = 0xFF60E070;
    private static final int GLASS = 0xA8081010;
    /** Each ship's silhouette as first seen, so its damage shows against it. */
    private static final Map<UUID, byte[]> FIRST = new HashMap<>();
    private static final Random NOISE = new Random();
    /** Seconds of shake and of glitch left, and how far the edges are blacked out (0 to 1). */
    private static float shake, glitch, blackout;
    private static int lastBlocks = -1;
    private static float lastSpeed, lastClimb;
    private static long lastFrame;

    private LevititeScreens() {
    }

    /** A new view: a ship that lost blocks since the last one shakes and glitches the monitors. */
    static void seen(LevititeNet.HelmView v) {
        if (v.ownCells().length > 0) {
            FIRST.merge(v.own(), v.ownCells(), (was, now) -> was.length == now.length ? was : now);
            int blocks = 0;
            for (byte c : v.ownCells()) {
                blocks += Silhouette.count(c);
            }
            if (lastBlocks > 0 && blocks < lastBlocks) {
                float lost = (lastBlocks - blocks) / (float) lastBlocks;
                shake = Math.max(shake, 0.6f);
                glitch = Math.max(glitch, Math.min(3, 0.8f + lost * 40));
            }
            lastBlocks = blocks;
        }
        if (v.foeCells().length > 0) {
            FIRST.merge(v.foe(), v.foeCells(), (was, now) -> was.length == now.length ? was : now);
        }
    }

    static void draw(GuiGraphics g, Minecraft mc, LevititeNet.HelmState h, LevititeNet.HelmView v) {
        long now = net.minecraft.Util.getMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.25f, (now - lastFrame) / 1000f);
        lastFrame = now;
        // Hard flying: a sharp change of speed or climb blacks the edges, as in HighFleet; it fades as it eases.
        float g2 = Math.abs(h.speed() - lastSpeed) + Math.abs(h.climb() - lastClimb);
        lastSpeed = h.speed();
        lastClimb = h.climb();
        blackout = Mth.clamp(blackout + (g2 > 1.2f ? g2 * 0.04f : -dt * 0.5f) + (h.burner() ? dt * 0.05f : 0), 0, 0.85f);
        shake = Math.max(0, shake - dt);
        glitch = Math.max(0, glitch - dt);
        Font font = mc.font;
        int w = g.guiWidth(), ht = g.guiHeight();
        int sx = shake > 0 ? NOISE.nextInt(5) - 2 : 0, sy = shake > 0 ? NOISE.nextInt(5) - 2 : 0;
        var level = mc.level;
        float rain = level == null ? 0 : level.getRainLevel(1), storm = level == null ? 0 : level.getThunderLevel(1);
        long day = level == null ? 6000 : level.getDayTime() % 24000;
        boolean night = day > 13000 && day < 23000;
        // The weather on the glass: haze over everything in rain or snow, sandy in a desert.
        if (rain > 0.05f) {
            boolean sand = level != null && mc.player != null && level.getBiome(mc.player.blockPosition()).value().getBaseTemperature() > 1.5f;
            int haze = (int) (rain * 70) << 24 | (sand ? 0xB08850 : 0x8090A0);
            g.fill(0, 0, w, ht, haze);
        }
        g.pose().pushPose();
        g.pose().translate(sx, sy, 0);
        int dim = night ? 0x60000000 : 0;
        cassette(g, font, 8, 8, h, v, dim);
        monitor(g, font, 8, ht - 86, 160, 78, "OWN  " + h.ship(), v == null ? null : v.own(), v == null ? 0 : v.ownLength(),
                v == null ? 0 : v.ownHeight(), v == null ? null : v.ownCells(), dim);
        // a far (drawn) ship locked has no body for the server to send: its side comes from its sprite
        CaptainMode.Side far = v != null && v.foeCells().length > 0 ? null : CaptainMode.lockedSide();
        if (far != null) {
            FIRST.merge(far.id(), far.cells(), (was, now2) -> was.length == now2.length ? was : now2);
            monitor(g, font, w - 168, ht - 86, 160, 78, "TARGET", far.id(), far.length(), far.height(), far.cells(), dim);
        } else {
            monitor(g, font, w - 168, ht - 86, 160, 78, "TARGET", v == null ? null : v.foe(), v == null ? 0 : v.foeLength(),
                    v == null ? 0 : v.foeHeight(), v == null ? null : v.foeCells(), dim);
        }
        overlay(g, font, w, ht, h, mc);
        warnings(g, font, w, h, v, now);
        cockpitSounds(now, ownLoaded(), v);
        g.pose().popPose();
        // Storms and hits: static and torn lines across the screens.
        float tear = storm * 0.6f + glitch;
        if (tear > 0.02f) {
            for (int i = 0; i < (int) (tear * 40); i++) {
                int y = NOISE.nextInt(ht), x = NOISE.nextInt(w);
                g.fill(x, y, x + NOISE.nextInt(40) + 2, y + 1, (NOISE.nextInt(0x50) + 0x20) << 24 | 0xD0D0C0);
            }
        }
        if (blackout > 0.02f) {
            vignette(g, w, ht, blackout);
        }
    }

    private static float heardLoaded = -1;
    private static long nextAlarm, nextLock, nextMissile;

    /**
     * The cockpit's sounds: a clank as a gun is reloaded and a chime when the cassette is full; while locked on, the
     * lock tone; a missile's beep quickening as it closes; and the fire alarm while fires burn aboard.
     */
    private static void cockpitSounds(long now, float loaded, LevititeNet.HelmView v) {
        if (heardLoaded >= 0 && loaded > heardLoaded + 1e-3) {
            LevititeSounds.cockpit(loaded >= 0.999f ? LevititeSounds.READY : LevititeSounds.RELOAD, 1);
        }
        heardLoaded = loaded;
        if (LevititeHud.locked() && now >= nextLock) {
            LevititeSounds.cockpit(LevititeSounds.LOCK, 1);
            nextLock = now + 600;
        }
        double missile = LevititeHud.missileDistance();
        if (missile < Double.MAX_VALUE && now >= nextMissile) {
            LevititeSounds.cockpit(LevititeSounds.MISSILE, 1.2f);
            nextMissile = now + (long) Math.max(80, Math.min(900, missile * 4)); // quicker as it closes
        }
        if (v != null && v.fires() > 0 && now >= nextAlarm) {
            LevititeSounds.cockpit(LevititeSounds.ALARM, 1);
            nextAlarm = now + 900;
        }
    }

    /** The cassette's width, gui pixels: the overlay's heading circle and readout stand just right of it. */
    private static final int CASSETTE_W = 190;

    /**
     * Top left, after HighFleet's: the two magazine tracks side by side, heavy cannons and autocannons, each filling from
     * the top down as rounds go in; beside them the lamps (LOCK, FIRE, ENG), the suppression charges and the counts.
     */
    private static void cassette(GuiGraphics g, Font font, int x, int y, LevititeNet.HelmState h, LevititeNet.HelmView v, int dim) {
        glass(g, x, y, CASSETTE_W, 96, dim);
        int autoCap = h.autoGuns() * rafasconquest.bridge.BigGuns.MAGAZINE;
        g.drawString(font, "HC", x + 8, y + 4, AMBER_DIM, false);
        g.drawString(font, "AC", x + 29, y + 4, AMBER_DIM, false);
        track(g, x + 6, y + 15, 18, 76, h.mainRounds(), h.mainCap(), 5);
        track(g, x + 29, y + 15, 12, 76, h.autoRounds(), autoCap, 3);
        int tx = x + 48;
        g.drawString(font, "CASSETTE", tx, y + 4, AMBER, false);
        boolean lock = LevititeHud.locked(), fire = v != null && v.fires() > 0, eng = h.cutoff() > 0;
        lamp(g, font, tx, y + 20, "LOCK", lock);
        lamp(g, font, tx + 44, y + 20, "FIRE", fire);
        lamp(g, font, tx + 88, y + 20, "ENG", eng);
        g.drawString(font, "SUPP " + h.charges() + " [B]", tx, y + 32, h.charges() > 0 ? AMBER_DIM : RED, false);
        LevititeNet.MissileView m = LevititeCues.missiles;
        g.drawString(font, "MSL " + m.left() + "[G] AA " + m.aaLeft() + "[C]", tx, y + 44, AMBER_DIM, false);
        g.drawString(font, "FLR " + m.flaresLeft() + "[F]", tx, y + 56, AMBER_DIM, false);
        g.drawString(font, "HC " + h.mainRounds() + "/" + h.mainCap() + " [LMB]", tx, y + 70, h.mainRounds() > 0 ? AMBER_DIM : RED, false);
        g.drawString(font, "AC " + h.autoRounds() + "/" + autoCap + " [RMB]", tx, y + 82, h.autoRounds() > 0 ? AMBER_DIM : RED, false);
    }

    /**
     * One magazine track: slots stacked down a column, as many as the magazine holds (fewer, each a share, when that many
     * won't fit at {@code minPitch} pixels a slot); the top ones lit for the rounds in it, so it fills going down. Green full.
     */
    private static void track(GuiGraphics g, int x, int y, int w, int h, int rounds, int cap, int minPitch) {
        g.renderOutline(x - 1, y - 1, w + 2, h + 2, AMBER_DIM);
        if (cap <= 0) {
            return;
        }
        int n = Math.min(cap, h / minPitch), pitch = h / n;
        int lit = rounds >= cap ? n : Math.max(rounds > 0 ? 1 : 0, rounds * n / cap);
        for (int i = 0; i < n; i++) {
            int sy = y + i * pitch;
            g.fill(x + 1, sy + 1, x + w - 1, sy + Math.max(2, pitch - 1), i < lit ? (rounds >= cap ? GREEN : AMBER) : 0x30E8B048);
        }
    }

    /** The share of the player's own ship's guns loaded: the cued ship nearest them. */
    private static float ownLoaded() {
        var mc = Minecraft.getInstance();
        float[] s = LevititeCues.ships();
        float best = Float.MAX_VALUE, loaded = 0;
        for (int i = 0; i + 4 < s.length && mc.player != null; i += 5) {
            float d = (float) mc.player.distanceToSqr(s[i], s[i + 1], s[i + 2]);
            if (d < best) {
                best = d;
                loaded = s[i + 3];
            }
        }
        return loaded;
    }

    private static void lamp(GuiGraphics g, Font font, int x, int y, String name, boolean on) {
        boolean blink = on && (net.minecraft.Util.getMillis() / 250) % 2 == 0;
        g.fill(x, y, x + 6, y + 6, on ? (blink ? RED : 0xFF801808) : 0x40404040);
        g.drawString(font, name, x + 9, y - 1, on ? RED : AMBER_DIM, false);
    }

    /** A cut-away monitor: the ship from its side, scaled to fit, damaged cells yellow and red, magazines orange. */
    private static void monitor(GuiGraphics g, Font font, int x, int y, int w, int h, String title, UUID id, int length, int height,
                                byte[] cells, int dim) {
        glass(g, x, y, w, h, dim);
        g.drawString(font, title, x + 5, y + 4, AMBER, false);
        if (cells == null || cells.length == 0 || length <= 0 || height <= 0 || cells.length < length * height) {
            g.drawString(font, "NO SIGNAL", x + w / 2 - 24, y + h / 2, AMBER_DIM, false);
            return;
        }
        byte[] first = FIRST.get(id);
        int areaW = w - 10, areaH = h - 18;
        float scale = Math.min(areaW / (float) length, areaH / (float) height);
        int px = Math.max(1, (int) scale), ox = x + 5 + (areaW - (int) (length * scale)) / 2, oy = y + 14 + (areaH - (int) (height * scale)) / 2;
        for (int r = 0; r < height; r++) {
            for (int c = 0; c < length; c++) {
                int i = r * length + c;
                byte cell = cells[i];
                int damage = first != null && first.length == cells.length ? Silhouette.damage(first[i], cell) : 0;
                if (Silhouette.count(cell) == 0 && damage == 0) {
                    continue;
                }
                int colour = damage == 2 ? RED : damage == 1 ? YELLOW : switch (Silhouette.kind(cell)) {
                    case Silhouette.MAGAZINE -> 0xFFF08020;
                    case Silhouette.CORE -> 0xFF80D0F0;
                    case Silhouette.ARMOUR -> 0xFFB0B8B0;
                    default -> 0xFF708070;
                };
                int cx = ox + (int) (c * scale), cy = oy + (int) (r * scale);
                g.fill(cx, cy, cx + px, cy + px, colour);
            }
        }
    }

    /** The CRT glass: dark, see-through, scanlined, dimmer at night. */
    private static void glass(GuiGraphics g, int x, int y, int w, int h, int dim) {
        g.fill(x, y, x + w, y + h, GLASS);
        for (int sy = y; sy < y + h; sy += 2) {
            g.fill(x, sy, x + w, sy + 1, 0x18000000);
        }
        g.renderOutline(x, y, w, h, 0x90E8B048);
        if (dim != 0) {
            g.fill(x, y, x + w, y + h, dim);
        }
    }

    /** The thin amber overlay: heading circle, POW / ETL / ETR, and the M/S and ALT tapes either side of the sights. */
    private static void overlay(GuiGraphics g, Font font, int w, int ht, LevititeNet.HelmState h, Minecraft mc) {
        int cx = CASSETTE_W, cy = 34;
        float yaw = mc.player == null ? 0 : (float) Math.toRadians(mc.player.getYRot());
        for (int a = 0; a < 32; a++) {
            double t0 = a * Math.PI / 16, t1 = (a + 1) * Math.PI / 16;
            line(g, cx + (int) (Math.cos(t0) * 14), cy + (int) (Math.sin(t0) * 14), cx + (int) (Math.cos(t1) * 14), cy + (int) (Math.sin(t1) * 14), AMBER);
        }
        line(g, cx, cy, cx + (int) (-Math.sin(yaw) * 12), cy + (int) (-Math.cos(yaw) * 12), AMBER);
        int x = CASSETTE_W + 22, y = 22;
        g.drawString(font, String.format("POW %3d", h.cutoff() > 0 ? 0 : 100), x, y, AMBER, false);
        g.drawString(font, String.format("ETL %3d", (int) (h.heat() * 100)), x, y + 10, h.heat() > 0.8f ? RED : AMBER, false);
        g.drawString(font, String.format("ETR %3d", (int) (h.heat() * 100)), x, y + 20, h.heat() > 0.8f ? RED : AMBER, false);
        g.drawString(font, String.format("SPD %3.0f", h.speed()), x, y + 30, AMBER, false);
        int mid = ht / 2;
        tape(g, font, w / 2 - 90, mid, "M/S", String.format("%+.0f", h.climb()), true);
        tape(g, font, w / 2 + 62, mid, "ALT", String.format("%.0f", h.y()), false);
        // the engine heat bar over the sights, red as it overheats
        g.fill(w / 2 - 30, mid - 26, w / 2 + 30, mid - 24, 0x40E8B048);
        g.fill(w / 2 - 30, mid - 26, w / 2 - 30 + (int) (60 * h.heat()), mid - 24, h.heat() > 0.8f ? RED : h.heat() > 0.5f ? YELLOW : GREEN);
    }

    private static void tape(GuiGraphics g, Font font, int x, int y, String name, String value, boolean left) {
        g.drawString(font, name, x + 4, y - 14, AMBER, false);
        g.renderOutline(x, y - 4, 28, 12, AMBER);
        g.drawString(font, value, x + 3, y - 2, AMBER, false);
        int tip = left ? x + 28 : x;
        line(g, tip, y - 4, left ? tip + 5 : tip - 5, y + 2, AMBER);
        line(g, tip, y + 8, left ? tip + 5 : tip - 5, y + 2, AMBER);
    }

    /** Yellow warnings top centre, the most urgent one, blinking. */
    private static void warnings(GuiGraphics g, Font font, int w, LevititeNet.HelmState h, LevititeNet.HelmView v, long now) {
        String say = h.cutoff() > 0 ? String.format("OVERHEAT  ENGINES OFF %.0f", h.cutoff())
                : LevititeHud.locked() ? "MISSILE LOCK  FLARES [F]"
                : v != null && v.fires() > 0 ? "FIRE ON BOARD  SUPPRESS [B]"
                : h.heat() > 0.8f ? "ENGINES HOT" : h.burner() ? "AFTERBURNER" : null;
        if (say != null && (now / 400) % 3 != 0) {
            g.drawCenteredString(font, say, w / 2, 14, YELLOW);
        }
    }

    /** A one-pixel line in gui space. */
    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int colour) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= n; i++) {
            int x = x0 + (n == 0 ? 0 : (x1 - x0) * i / n), y = y0 + (n == 0 ? 0 : (y1 - y0) * i / n);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    /** The edges darkening inward, as blood leaves the head in a hard turn. */
    private static void vignette(GuiGraphics g, int w, int h, float k) {
        int steps = 12;
        for (int i = 0; i < steps; i++) {
            int inset = (int) (i * Math.min(w, h) * 0.035f);
            int a = (int) (k * 255 * (1 - i / (float) steps) * 0.35f);
            int c = a << 24;
            g.fill(inset, inset, w - inset, inset + 6, c);
            g.fill(inset, h - inset - 6, w - inset, h - inset, c);
            g.fill(inset, inset, inset + 6, h - inset, c);
            g.fill(w - inset - 6, inset, w - inset, h - inset, c);
        }
    }
}
