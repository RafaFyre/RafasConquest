package rafasconquest.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import rafasconquest.RafasConquest;
import rafasconquest.battle.LevititeHelm;
import rafasconquest.net.LevititeNet;

/**
 * A player at a levitite gunship's helm: their movement keys fly the ship instead of walking them (W/S ahead and astern,
 * A/D turn, Space/Shift climb and sink, Ctrl the afterburner, B a fire-suppression charge), and the helm's readout.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID, value = Dist.CLIENT)
public final class LevititeHud {
    /** The helm's last readout from the server; NONE when not flying. */
    static volatile LevititeNet.HelmState helm = LevititeNet.HelmState.NONE;
    private static int sentKeys = -1;
    private static int sinceSent;
    /** Which once-a-press keys (B, G, F, C) were down last tick. */
    private static final boolean[] HELD = new boolean[4];

    /** {@code bit} the tick key {@code key} goes down, else 0: acted on once a press. */
    static int press(Minecraft mc, int key, int slot, int bit) {
        boolean down = InputConstants.isKeyDown(mc.getWindow().getWindow(), key);
        boolean pressed = down && !HELD[slot];
        HELD[slot] = down;
        return pressed ? bit : 0;
    }

    private LevititeHud() {
    }

    public static void helm(LevititeNet.HelmState state) {
        helm = state;
        if (!state.flying()) {
            sentKeys = -1;
        }
        CaptainMode.helmState(state);
    }

    /** In Levitite Captain Mode the fog stands back past the ship, however far off the camera is. */
    @SubscribeEvent
    public static void onFog(net.neoforged.neoforge.client.event.ViewportEvent.RenderFog event) {
        float off = (float) CaptainMode.radius();
        if (off > 0 && event.getMode() == net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN) {
            event.setNearPlaneDistance(Math.max(event.getNearPlaneDistance(), off + 200));
            event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(), off + 400));
            event.setCanceled(true);
        }
    }

    public static boolean flying() {
        return helm.flying();
    }

    /** Until when (ms) an enemy missile is locked on the player's ship; set by the missile warnings. */
    private static volatile long lockedUntil;

    public static void lock(long millis) {
        lockedUntil = net.minecraft.Util.getMillis() + millis;
    }

    static boolean locked() {
        return net.minecraft.Util.getMillis() < lockedUntil;
    }

    /** The nearest enemy missile coming at the player's ship (blocks), and until when that holds; set by the missile cues. */
    private static volatile double missileDistance = Double.MAX_VALUE;
    private static volatile long missileUntil;

    public static void missile(double distance) {
        missileDistance = distance;
        missileUntil = net.minecraft.Util.getMillis() + 500;
    }

    static double missileDistance() {
        return net.minecraft.Util.getMillis() < missileUntil ? missileDistance : Double.MAX_VALUE;
    }

    /** At the helm the movement keys are the ship's: read them, send them on change (and every second), and stand still. */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!flying() || event.getEntity() != mc.player) {
            return;
        }
        var in = event.getInput();
        int keys = 0;
        if (mc.screen == null) {
            keys |= in.up ? LevititeHelm.FORWARD : 0;
            keys |= in.down ? LevititeHelm.BACK : 0;
            keys |= in.left ? LevititeHelm.LEFT : 0;
            keys |= in.right ? LevititeHelm.RIGHT : 0;
            keys |= in.jumping ? LevititeHelm.UP : 0;
            keys |= in.shiftKeyDown ? LevititeHelm.DOWN : 0;
            keys |= mc.options.keySprint.isDown() ? LevititeHelm.BURNER : 0;
            keys |= press(mc, org.lwjgl.glfw.GLFW.GLFW_KEY_B, 0, LevititeHelm.SUPPRESS);
            keys |= press(mc, org.lwjgl.glfw.GLFW.GLFW_KEY_G, 1, LevititeHelm.MISSILE);
            keys |= press(mc, org.lwjgl.glfw.GLFW.GLFW_KEY_F, 2, LevititeHelm.FLARE);
            keys |= press(mc, org.lwjgl.glfw.GLFW.GLFW_KEY_C, 3, LevititeHelm.AA);
        }
        if (!CaptainMode.active() && (keys != sentKeys || ++sinceSent >= 20)) { // Captain Mode sends its own
            LevititeNet.helmKeys(keys);
            sentKeys = keys & ~LevititeHelm.PRESSES;
            sinceSent = 0;
        }
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        mc.player.setSprinting(false);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null) {
            return;
        }
        if (flying()) {
            LevititeScreens.draw(event.getGuiGraphics(), mc, helm, view);
        }
    }

    /** The corner monitors' last view (null: none yet). */
    static volatile LevititeNet.HelmView view;

    public static void view(LevititeNet.HelmView v) {
        LevititeScreens.seen(v);
        view = v;
    }

    /** The old plain readout, kept for when the monitors can't be drawn. */
    static void readout(GuiGraphics g, Font font, LevititeNet.HelmState h) {
        int amber = 0xFFE8B048, x = 12, y = g.guiHeight() - 78;
        g.drawString(font, h.ship(), x, y, amber);
        g.drawString(font, String.format("ALT %4.0f   M/S %+5.1f   SPD %4.1f", h.y(), h.climb(), h.speed()), x, y + 12, amber);
        int w = 90;
        g.drawString(font, "ENG", x, y + 26, amber);
        g.fill(x + 24, y + 26, x + 24 + w, y + 33, 0x80301808);
        int hot = h.heat() > 0.8f ? 0xFFE04020 : h.heat() > 0.5f ? 0xFFE8A030 : 0xFF80C060;
        g.fill(x + 24, y + 26, x + 24 + (int) (w * h.heat()), y + 33, hot);
        if (h.cutoff() > 0) {
            g.drawString(font, String.format("OVERHEAT — ENGINES OFF %.0fs", h.cutoff()), x, y + 38, 0xFFE04020);
        } else if (h.burner()) {
            g.drawString(font, "AFTERBURNER", x, y + 38, 0xFFF0C040);
        }
        g.drawString(font, "SUPPRESSION ×" + h.charges() + "  [B]", x, y + 50, h.charges() > 0 ? amber : 0xFF805030);
    }
}
