package rafasconquest.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import rafasconquest.RafasConquest;
import rafasconquest.net.ConquestNetwork;

/**
 * Black, with "Loading Spawn" and its dots writing themselves over and over, while the server loads the player's new
 * place ({@link rafasconquest.peerage.SpawnHold}) and then while this client's world there comes in; it says so to the
 * server, which lets the player go and lifts this. It stays over the game's own level-loading screen too.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID, value = Dist.CLIENT)
public final class LoadingSpawnScreen extends Screen {
    private static final String[] DOTS = {".", "..", "...", " "};
    /** Ticks the chunks around the player must have been in before the server is told. */
    private static final int SETTLE = 20;
    /** 0: off; 1: the place is loading; 2: the player is there, waiting on this client's world. */
    private static int stage;
    private static int settled;
    private static boolean told;

    private LoadingSpawnScreen() {
        super(Component.literal("Loading Spawn"));
    }

    public static void stage(int now) {
        stage = now;
        settled = 0;
        told = false;
        Minecraft mc = Minecraft.getInstance();
        if (now == 0 && mc.screen instanceof LoadingSpawnScreen) {
            mc.setScreen(null);
        } else if (now > 0 && !(mc.screen instanceof LoadingSpawnScreen)) {
            mc.setScreen(new LoadingSpawnScreen());
        }
    }

    public static boolean active() {
        return stage > 0;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        draw(g, font, width, height);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    static void draw(GuiGraphics g, Font font, int width, int height) {
        g.fill(0, 0, width, height, 0xFF000000);
        String text = "Loading Spawn";
        int x = (width - font.width(text + "...")) / 2; // the words stay put as the dots come and go
        g.drawString(font, text + DOTS[(int) (Util.getMillis() / 400 % DOTS.length)], x, height / 2 - 4, 0xFFE0E0E0);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (stage == 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof LoadingSpawnScreen) && !(mc.screen instanceof ReceivingLevelScreen)) {
            mc.setScreen(new LoadingSpawnScreen());
        }
        if (stage != 2 || told || mc.player == null || mc.level == null) {
            return;
        }
        int cx = mc.player.blockPosition().getX() >> 4, cz = mc.player.blockPosition().getZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!mc.level.getChunkSource().hasChunk(cx + dx, cz + dz)) {
                    settled = 0;
                    return;
                }
            }
        }
        if (++settled >= SETTLE) { // the chunks are in; a second for them to be built to draw
            told = true;
            ConquestNetwork.spawnReady();
        }
    }

    /** Over the game's level-loading screen, black all the same. */
    @SubscribeEvent
    public static void onScreenDrawn(ScreenEvent.Render.Post event) {
        if (stage > 0 && !(event.getScreen() instanceof LoadingSpawnScreen)) {
            draw(event.getGuiGraphics(), Minecraft.getInstance().font, event.getScreen().width, event.getScreen().height);
        }
    }
}
