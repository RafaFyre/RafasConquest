package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import rafasconquest.net.ConquestNetwork;

import java.util.ArrayList;
import java.util.List;

/**
 * The First Stone UI: the county the stone stands in and a Found City button, or why no city can be founded here. A
 * nation's claim on the land, or cities too near, are only told: they come back as events later.
 */
public class FirstStoneScreen extends Screen {
    private static final int TEXT = 0xFFE8E0D0;
    private static final int MUTED = 0xFFA89F90;
    private static final int GOLD = 0xFFE0C060;
    private static final int WARN = 0xFFE08060;

    private final ConquestNetwork.FirstStoneView view;

    public FirstStoneScreen(ConquestNetwork.FirstStoneView view) {
        super(Component.literal("The First Stone"));
        this.view = view;
    }

    private List<String> lines() {
        List<String> lines = new ArrayList<>();
        if (!view.problem().isEmpty()) {
            lines.add(view.problem());
            return lines;
        }
        lines.add("No city stands in this county. Found one here?");
        if (!view.owner().isEmpty()) {
            lines.add("This land is claimed by " + view.owner() + ".");
        }
        if (!view.close().isEmpty()) {
            lines.add("Near: " + String.join(", ", view.close()) + ".");
        }
        return lines;
    }

    private int top() {
        return height / 2 - 50;
    }

    @Override
    protected void init() {
        int y = top() + 30 + lines().size() * 12 + 10;
        Button found = Button.builder(Component.literal("Found City"), b -> {
            ConquestNetwork.foundCity(view.pos());
            onClose();
        }).bounds(width / 2 - 104, y, 100, 20).build();
        found.active = view.problem().isEmpty();
        addRenderableWidget(found);
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(width / 2 + 4, y, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int y = top();
        g.drawCenteredString(font, "The First Stone", width / 2, y, GOLD);
        g.drawCenteredString(font, view.title(), width / 2, y + 14, MUTED);
        y += 30;
        boolean first = true;
        for (String line : lines()) {
            g.drawCenteredString(font, line, width / 2, y, first ? TEXT : WARN);
            first = false;
            y += 12;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
