package rafasconquest.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import org.joml.Vector3f;

/**
 * Test for the faction posters ({@code /pveposter}): the player's likeness as a {@link PosterFigure}, whole, shown as the
 * game alone lights it, its normals, and lit by {@link PosterLight}, the key light swinging with the mouse.
 */
final class PosterTestScreen extends Screen {
    /** The pictures' width over height. */
    private static final float ASPECT = 2 / 3F;
    private PosterFigure poster;
    private RemotePlayer figure;

    PosterTestScreen() {
        super(Component.literal("Poster test"));
    }

    @Override
    protected void init() {
        if (poster == null) {
            poster = new PosterFigure();
        }
        Minecraft mc = Minecraft.getInstance();
        if (figure == null && mc.player != null && mc.level != null) {
            figure = new RemotePlayer(mc.level, mc.player.getGameProfile());
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                figure.setItemSlot(slot, mc.player.getItemBySlot(slot).copy());
            }
            figure.setPos(0, -10_000, 0); // no name tag
            Portraits.ownAnimation(figure);
        }
    }

    @Override
    public void removed() {
        if (poster != null) {
            poster.free();
            poster = null;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int pw = Math.min(width / 3 - 12, (int) ((height - 60) * ASPECT));
        int ph = (int) (pw / ASPECT);
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        int lit = -1;
        if (figure != null) {
            float turn = 35 * Mth.sin(0.6F * Util.getMillis() / 1000F); // turning slowly, so the normals change colour
            figure.setYRot(turn);
            figure.yRotO = turn;
            figure.setYBodyRot(turn);
            figure.yBodyRotO = turn;
            figure.setYHeadRot(turn);
            figure.yHeadRotO = turn;
            figure.setXRot(-8);
            figure.xRotO = -8;
            float side = Mth.clamp(mouseX / (float) Math.max(1, width), 0, 1) * 2 - 1;
            lit = poster.draw(g, figure, Math.max(1, (int) Math.round(pw * scale)), Math.max(1, (int) Math.round(ph * scale)),
                    1.0F, 4.6F, new Vector3f(side, 0.45F, 0.7F), new Vector3f(0.25F, 0.4F, 0.5F));
        }
        int y = 40;
        String[] names = {"Vanilla", "Normal", "Lit"};
        int[] textures = {poster.colour(), poster.normal(), lit == poster.colour() ? -1 : lit};
        for (int i = 0; i < 3; i++) {
            int x = width / 2 - (3 * pw + 24) / 2 + i * (pw + 12);
            g.fill(x - 1, y - 1, x + pw + 1, y + ph + 1, 0xFF404040);
            g.fill(x, y, x + pw, y + ph, 0xFF101418);
            g.drawCenteredString(font, names[i] + (textures[i] < 0 ? " (off)" : ""), x + pw / 2, y - 12, 0xFFE0B040);
            if (textures[i] >= 0) {
                g.flush();
                PosterFigure.show(g, textures[i], x, y, pw, ph);
            }
        }
        g.drawCenteredString(font, "Move the mouse left and right to swing the warm key light.", width / 2, 10, 0xFFE4E9EE);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
