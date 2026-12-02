package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.peerage.PlayerStats;

/**
 * The player's settings, from the stats window's wheel: each change goes to the server, which keeps it. The sea swell
 * is the world's (a game rule), so only the host or an op can change it.
 */
public class SettingsScreen extends Screen {
    private static final int WIDTH = 260;
    private static final int GOLD = 0xFFE0C060;

    private final StatsScreen parent;

    public SettingsScreen(StatsScreen parent) {
        super(Component.literal("Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        CycleButton<Boolean> teleport = CycleButton.booleanBuilder(Component.literal("Y"), Component.literal("N"))
                .withInitialValue(parent.teleportAtMuster)
                .create(width / 2 - WIDTH / 2, height / 2 - 10, WIDTH, 20, Component.literal("Teleport to position at battle muster"),
                        (button, value) -> {
                            parent.teleportAtMuster = value;
                            ConquestNetwork.setSetting(PlayerStats.TELEPORT_AT_MUSTER, value);
                        });
        teleport.setTooltip(Tooltip.create(Component.literal("At the start of each day of a battle, be brought to your place in the line.")));
        addRenderableWidget(teleport);
        CycleButton<Boolean> swell = CycleButton.onOffBuilder(!rafasconquest.core.Swell.calm())
                .create(width / 2 - WIDTH / 2, height / 2 + 14, WIDTH, 20, Component.literal("Sea swell"),
                        (button, value) -> ConquestNetwork.setSetting(ConquestNetwork.SEA_SWELL, value));
        boolean mayChange = minecraft.hasSingleplayerServer() || minecraft.player.hasPermissions(2);
        swell.active = mayChange;
        swell.setTooltip(Tooltip.create(Component.literal(mayChange
                ? "Waves on the open sea, which ships rise, fall and roll on. For everyone in this world."
                : "Waves on the open sea. Only the world's host or an operator can change this.")));
        addRenderableWidget(swell);
        int span = rafasconquest.MediumBand.MAX - rafasconquest.MediumBand.MIN;
        net.minecraft.client.gui.components.AbstractSliderButton band = new net.minecraft.client.gui.components.AbstractSliderButton(
                width / 2 - WIDTH / 2, height / 2 + 38, WIDTH, 20, Component.empty(),
                (rafasconquest.MediumBand.mine() - rafasconquest.MediumBand.MIN) / (double) span) {
            {
                updateMessage();
            }

            private int blocks() {
                int step = rafasconquest.MediumBand.STEP;
                return rafasconquest.MediumBand.MIN + (int) Math.round(value * span / step) * step;
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal("Medium Band: " + blocks() + " blocks"));
            }

            @Override
            protected void applyValue() {
                if (blocks() != rafasconquest.MediumBand.mine()) {
                    rafasconquest.MediumBand.setMine(blocks());
                    ConquestNetwork.setBand(blocks());
                }
            }
        };
        band.setTooltip(Tooltip.create(Component.literal(
                "How far out a battle's ships are drawn and fire real shells. Wider looks further but costs more.")));
        addRenderableWidget(band);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, height / 2 - 40, GOLD);
        for (net.minecraft.client.gui.components.Renderable widget : renderables) { // the widgets only: 1.21 Screen.render would paint the background over what is drawn above
            widget.render(g, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
