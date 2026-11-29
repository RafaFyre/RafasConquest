package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.peerage.CityStock;

/**
 * The city's goods, by the group each feeds (food, raw materials, high grade, luxury): each one's stock, a button to
 * convert it all into its group now, and one to convert it by itself each morning.
 */
public class GoodsScreen extends Screen {
    private static final CityStock.Resource[] GROUPS = {CityStock.Resource.FOOD, CityStock.Resource.RAW, CityStock.Resource.HIGH_GRADE, CityStock.Resource.LUXURY};
    private static final int COL = 270;
    private static final int ROW = 22;

    private final CityManagerScreen parent;
    @Nullable
    private ConquestNetwork.CityState seen;

    public GoodsScreen(CityManagerScreen parent) {
        super(Component.literal("Goods"));
        this.parent = parent;
    }

    private int left(int col) {
        return width / 2 - COL - 6 + col * (COL + 12);
    }

    private int top(int row) {
        return Math.max(30, height / 2 - 120) + row * (5 * ROW + 16);
    }

    @Override
    protected void init() {
        seen = parent.own();
        ConquestNetwork.CityState st = seen;
        if (st != null) {
            for (int gi = 0; gi < GROUPS.length; gi++) {
                int x = left(gi % 2);
                int y = top(gi / 2) + 14;
                for (CityStock.Good gd : CityStock.Good.values()) {
                    if (gd.group != GROUPS[gi]) {
                        continue;
                    }
                    boolean auto = (st.auto() >> gd.ordinal() & 1) != 0;
                    addRenderableWidget(Button.builder(Component.literal("Convert"),
                            b -> ConquestNetwork.cityGoods(st.province(), gd.ordinal(), CityStock.CONVERT)).bounds(x + 150, y, 56, 20).build());
                    addRenderableWidget(Button.builder(Component.literal(auto ? "Auto: on" : "Auto: off"),
                            b -> ConquestNetwork.cityGoods(st.province(), gd.ordinal(), CityStock.AUTO)).bounds(x + 208, y, 60, 20).build());
                    y += ROW;
                }
            }
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds((width - 80) / 2, height - 30, 80, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (parent.own() != seen) { // the server's word changed
            rebuildWidgets();
        }
        super.render(g, mouseX, mouseY, partialTick);
        ConquestNetwork.CityState st = seen;
        g.drawCenteredString(font, "The city's goods: convert them into their stores, now or each morning", width / 2, top(0) - 18, 0xE0B040);
        if (st == null) {
            return;
        }
        for (int gi = 0; gi < GROUPS.length; gi++) {
            int x = left(gi % 2);
            int y = top(gi / 2);
            g.drawString(font, GROUPS[gi].label + ": " + st.res()[GROUPS[gi].ordinal()] + "/" + st.capacity(), x, y, 0xE0B040);
            y += 14;
            for (CityStock.Good gd : CityStock.Good.values()) {
                if (gd.group == GROUPS[gi]) {
                    int d = gd.ordinal() < st.daily().length ? st.daily()[gd.ordinal()] : 0;
                    g.drawString(font, gd.label + "  " + st.goods()[gd.ordinal()] + (d == 0 ? "" : (d > 0 ? "  +" : "  ") + d + "/day"), x, y + 6, d < 0 ? 0xE08060 : 0xFFFFFF);
                    y += ROW;
                }
            }
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
