package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The Book of Decrees, opened from the Court View.
 * shortcut: an empty book until the Decree GUI (after Frostpunk 2's laws) is designed; Esc goes back to the view.
 */
public class DecreeBookScreen extends Screen {
    private final Screen back;

    public DecreeBookScreen(Screen back) {
        super(Component.literal("The Book of Decrees"));
        this.back = back;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        int w = 260;
        int x = width / 2 - w / 2;
        int y = height / 2 - 40;
        g.fill(x, y, x + w, y + 80, 0xD0000000);
        g.renderOutline(x, y, w, 80, 0xFFE0C060);
        g.drawCenteredString(font, title, width / 2, y + 14, 0xFFE0C060);
        g.drawCenteredString(font, "No decrees have been written yet.", width / 2, y + 38, 0xFFF0EAD8);
        g.drawCenteredString(font, "Esc to close", width / 2, y + 60, 0xFF8A8070);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(back);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
