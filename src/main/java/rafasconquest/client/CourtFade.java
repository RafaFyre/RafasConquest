package rafasconquest.client;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import rafasconquest.RafasConquest;

/**
 * The fade over a teleport into or out of court: to black while the server waits (half a second), black while the
 * new place loads, then back. Drawn over the game and over any screen, the loading one included.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID, value = Dist.CLIENT)
public final class CourtFade {
    private static final long IN = 500;
    private static final long HOLD = 1500;
    private static final long OUT = 2500;
    private static long startedAt = -OUT;

    private CourtFade() {
    }

    public static void start() {
        startedAt = Util.getMillis();
    }

    private static float alpha() {
        long t = Util.getMillis() - startedAt;
        return t < 0 || t >= OUT ? 0 : t < IN ? (float) t / IN : t < HOLD ? 1 : 1 - (float) (t - HOLD) / (OUT - HOLD);
    }

    private static void draw(GuiGraphics g) {
        float a = alpha();
        if (a > 0) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 1000);
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (a * 255) << 24);
            g.pose().popPose();
        }
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        draw(event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void onScreen(ScreenEvent.Render.Post event) {
        draw(event.getGuiGraphics());
    }
}
