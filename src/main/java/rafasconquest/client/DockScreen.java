package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import rafasconquest.net.ConquestNetwork;

/**
 * A Dock Block's docking box: its position (near corner, from the Dock Block) and size, x y z each. The box is outlined
 * in the world as it is typed ({@link DockRenderer}); Save sends it to the server, Esc leaves it as it was.
 */
public class DockScreen extends Screen {
    private static final int W = 240;
    private static final int LABEL = 0xFFB8A888;
    private static final String[] AXES = {"x", "y", "z"};

    /** The box being typed, outlined instead of the saved one; null when no dock is open. */
    @Nullable
    static BlockPos previewPos;
    @Nullable
    static int[] preview;

    private final BlockPos pos;
    private final boolean sky;
    private final int[] box;

    public DockScreen(BlockPos pos, boolean sky, int[] box) {
        super(Component.literal(sky ? "Sky Dock Block" : "Sea Dock Block"));
        this.pos = pos;
        this.sky = sky;
        this.box = box.clone();
        previewPos = pos;
        preview = this.box;
    }

    @Override
    protected void init() {
        int x = width / 2 - W / 2;
        int y = 56;
        for (int i = 0; i < 6; i++) {
            int col = i % 3;
            int row = i / 3;
            EditBox field = new EditBox(font, x + 40 + col * 68, y + row * 28, 60, 18, Component.literal(AXES[col]));
            field.setFilter(s -> s.matches(row == 0 ? "-?\\d{0,3}" : "\\d{0,3}"));
            field.setValue(String.valueOf(box[i]));
            int k = i;
            field.setResponder(s -> {
                try {
                    box[k] = Integer.parseInt(s);
                } catch (NumberFormatException ignored) {
                    // half typed ("-" or blank): keep the last number
                }
            });
            addRenderableWidget(field);
        }
        addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
            ConquestNetwork.setDock(pos, box);
            onClose();
        }).bounds(x, y + 64, W, 20).build());
    }

    @Override
    public void removed() {
        previewPos = null;
        preview = null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = width / 2 - W / 2;
        g.drawCenteredString(font, title, width / 2, 16, 0xFFFFFFFF);
        g.drawString(font, (sky ? "Where airships dock" : "Where ships dock") + ", from the Dock Block (x y z):", x, 40, LABEL);
        g.drawString(font, "Position", x - 8, 61, LABEL);
        g.drawString(font, "Size", x, 89, LABEL);
        g.drawString(font, sky ? "Outlined in the world in white." : "Outlined in the world in cyan. Ships lie along its long side.",
                x, 150, LABEL);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
