package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import rafasconquest.core.SeatCities;
import rafasconquest.net.ConquestNetwork;

/**
 * The Court View: out of session, the player looks down the court hall from over its doors (the server holds them
 * there, unseen) while the envoys mill about. On the left, the Book of Decrees and Hold Court, which starts the day's
 * court. Esc goes back to the city manager.
 */
public class CourtViewScreen extends Screen {
    private static final int W = 150;
    private static final int H = 20;
    private static final int GOLD = 0xFFE0C060;
    /** The city whose court this is, for going back to its city manager. */
    @Nullable
    static SeatCities.City city;
    static String cityName = "";

    private boolean hidGui;
    private boolean gone;

    public CourtViewScreen() {
        super(Component.literal("Court"));
    }

    @Override
    protected void init() {
        hidGui = minecraft.options.hideGui;
        minecraft.options.hideGui = true;
    }

    @Override
    public void removed() {
        minecraft.options.hideGui = hidGui;
    }

    private int top(int i) {
        return height / 2 - H - 4 + i * (H + 8);
    }

    private int button(double mx, double my) {
        for (int i = 0; i < 2; i++) {
            if (mx >= 20 && mx < 20 + W && my >= top(i) && my < top(i) + H) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        // No background: the hall is the view.
        int over = button(mx, my);
        String[] labels = {"The Book of Decrees", "Hold Court"};
        for (int i = 0; i < 2; i++) {
            int y = top(i);
            g.fill(20, y, 20 + W, y + H, over == i ? 0xD0302418 : 0xB0000000);
            g.renderOutline(20, y, W, H, over == i ? GOLD : 0x80C8C0B0);
            g.drawCenteredString(font, labels[i], 20 + W / 2, y + 6, over == i ? GOLD : 0xFFF0EAD8);
        }
        if (over == 0) {
            g.renderTooltip(font, Component.literal("Open book of decrees?"), mx, my);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int b) {
        int i = button(mx, my);
        if (i == 0) {
            minecraft.setScreen(new DecreeBookScreen(this));
        } else if (i == 1 && !gone) {
            gone = true;
            ConquestNetwork.courtAct(true); // the server fades, seats the hall and the player on the throne
            minecraft.setScreen(null);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** Back to the city manager: the server takes the player out of the hall and holds them over the city again. */
    @Override
    public void onClose() {
        if (gone) {
            return;
        }
        gone = true;
        ConquestNetwork.courtAct(false); // the server sends the city manager back once the city has loaded
        minecraft.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
