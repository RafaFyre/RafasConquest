package rafasconquest.client.map;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rafasconquest.map.PoliticalStyle;

import java.util.List;

/**
 * Layer 1, the bottom: the world from the server, washed to parchment, ringed by the dark NightSea; beyond it is
 * unexplored.
 */
public class BaseMapLayer implements MapLayer {
    public static final int UNEXPLORED = 0xFF1E2126;

    @Override
    public void render(GuiGraphics g, MapView view, MapContext map, int mouseX, int mouseY) {
        g.fill(view.left, view.top, view.right, view.bottom, UNEXPLORED);
        drawAligned(g, view, map, MapContext.BASE_TEXTURE);
    }

    /** Draws a texture that covers the base map pixel for pixel (the base map itself, or the territory layer). */
    static void drawAligned(GuiGraphics g, MapView view, MapContext map, ResourceLocation texture) {
        var base = map.base;
        g.pose().pushPose();
        g.pose().translate(view.screenX(base.minX()), view.screenY(base.minZ()), 0);
        float s = (float) (view.scale * base.blocksPerPixel());
        g.pose().scale(s, s, 1);
        g.blit(texture, 0, 0, 0F, 0F, base.width(), base.height(), base.width(), base.height());
        g.pose().popPose();
    }

    @Override
    public List<LegendEntry> legend() {
        return List.of(
                new LegendEntry((g, x, y) -> {
                    g.fill(x, y, x + 10, y + 10, 0xFF000000 | PoliticalStyle.PARCHMENT_LAND);
                    g.fill(x + 5, y, x + 10, y + 10, 0xFF000000 | PoliticalStyle.PARCHMENT_SEA);
                }, Component.translatable("gui.rafasconquest.map.legend.terrain")),
                new LegendEntry((g, x, y) -> g.fill(x, y, x + 10, y + 10, 0xFF000000 | rafasconquest.map.BaseMap.NIGHT_SEA),
                        Component.translatable("gui.rafasconquest.map.legend.night_sea")),
                new LegendEntry((g, x, y) -> g.fill(x, y, x + 10, y + 10, UNEXPLORED),
                        Component.translatable("gui.rafasconquest.map.legend.unexplored")));
    }
}
