package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rafasconquest.client.map.ClientMapCache;
import rafasconquest.map.BaseMap;

import java.util.List;

/**
 * A city's court, opened from the city manager: a hall ({@link NationInformationView}) with the holder on top and the city's factions
 * (the peasantry, the merchant guilds, the great houses) standing below, as the same figures as on the city manager's
 * rail. No votes: the holder decides. Clicking a faction's figure opens its Court scene ({@link FactionPoster}).
 */
public class CityCourtScreen extends Screen {
    private static final int GOLD = 0xFFE0B040;
    private static final int TEXT = 0xFFE4E9EE;
    private static final int MUTED = 0xFF000000 | CityHud.MUTED_RGB;
    private final Screen parent;
    private final int province;
    private final List<? extends LivingEntity> council;
    @Nullable
    private NationInformationView court;
    private final CityFactions.Lineup lineup;
    private final FactionPoster poster;

    public CityCourtScreen(Screen parent, String city, int province, CityFactions.Lineup lineup, List<? extends LivingEntity> council) {
        super(Component.literal("The Court of " + city));
        this.parent = parent;
        this.province = province;
        this.council = council;
        this.lineup = lineup;
        this.poster = new FactionPoster(lineup);
    }

    @Override
    protected void init() {
        BaseMap base = ClientMapCache.map();
        if (court == null && base != null) {
            court = NationInformationView.ofCity(base, province, council);
            court.showWhole(0.5F, 0.62F);
            court.arrive();
        }
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(width / 2 - 40, height - 30, 80, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (court == null) {
            super.render(g, mouseX, mouseY, partialTick);
        } else {
            court.render(g, width, height, mouseX, mouseY, partialTick);
            for (net.minecraft.client.gui.components.Renderable widget : renderables) { // 1.21 Screen.render would paint the background over the court
                widget.render(g, mouseX, mouseY, partialTick);
            }
        }
        int cx = width / 2;
        g.drawCenteredString(font, title, cx, 20, GOLD);
        g.drawCenteredString(font, holder(), cx, 36, TEXT);
        g.drawCenteredString(font, "No votes here: the factions bring their requests, and your word is final.", cx, 50, MUTED);
        if (poster.shown()) {
            int f = poster.faction();
            poster.draw(g, font, width, height, mouseX, mouseY, f < council.size() ? council.get(f) : null);
            return;
        }
        int picked = court == null ? -1 : court.pick(mouseX, mouseY);
        if (picked < -1 && NationInformationView.faction(picked) < lineup.size()) {
            g.renderComponentTooltip(font, List.of(Component.literal(lineup.names()[NationInformationView.faction(picked)]),
                    Component.literal("Click to hear them").withStyle(net.minecraft.ChatFormatting.GRAY)), mouseX, mouseY);
        } else if (picked >= 0) {
            g.renderTooltip(font, Component.literal(ClientMapCache.map().realm().people().get(picked).name()), mouseX, mouseY);
        }
    }

    /** Who holds the city, from the realm the map carries. */
    private String holder() {
        BaseMap base = ClientMapCache.map();
        int h = base == null ? -1 : base.realm().holderOf(province);
        return h < 0 ? "No holder" : "Held by " + base.realm().people().get(h).name();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (poster.shown()) {
            poster.click(mouseX, mouseY, button);
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        int picked = button == 0 && court != null ? court.pick(mouseX, mouseY) : -1;
        if (picked < -1 && NationInformationView.faction(picked) < lineup.size()) {
            poster.show(NationInformationView.faction(picked), true);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (poster.shown() && key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            poster.hide();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        poster.free();
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false; // the city manager beneath must go on receiving its chunks
    }
}
